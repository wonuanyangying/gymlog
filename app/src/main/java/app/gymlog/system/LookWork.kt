package app.gymlog.system

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import app.gymlog.data.*
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshotFlow
import java.io.IOException
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject

/** 挂在当前用户上，离开动作页还会接着做。训练记录始终在主线程更新。没发完的一直算“正在发送”，回来自动接着发。 */
class LookWork(private val app: Context, private val store: Store, private val coach: Coach, scope: CoroutineScope) {
    private val sending = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
    private val files get() = store.lookFiles
    val progress: Map<String, Int> get() = transfers

    /** 离开过几次前台。 */
    private var left = 0

    /** 取消时马上断开，不等它超时，否则下一段也发不出去。 */
    private suspend fun <T> connected(request: (CoachCall) -> T): T {
        if (app.getSystemService(ConnectivityManager::class.java)?.activeNetwork == null)
            throw CoachError("手机还没联网。连上 Wi-Fi 或移动网络后再试。")
        val call = CoachCall()
        try {
            return withContext(Dispatchers.IO) {
                val guard = launch(start = CoroutineStart.UNDISPATCHED) {
                    try { while (!call.stuck()) delay(5000) } finally { call.cut() }
                }
                try { request(call) } finally { guard.cancel() }
            }
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive() // 自己断开的，不算连不上
            throw e
        }
    }

    fun send(exercise: Exercise, date: LocalDate, uri: Uri, duration: Long, start: Long, note: String): Boolean {
        if (store.closed || exercise.isCardio || duration < 1000 || uri.scheme != "content") return false
        val look = Look(UUID.randomUUID().toString(), date.toString(), exercise.id, exercise.name, System.currentTimeMillis(),
            note.trim().lookNote(), start.coerceIn(0, (duration - LOOK_WINDOW_MS).coerceAtLeast(0)), frameTimes(duration).size)
        try {
            files.create(look.id, uri.toString(), lookGuide(exercise))
            app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: IOException) {
            files.remove(look.id)
            throw VideoProblem("画面没存上。清理一点手机空间再发。")
        } catch (_: SecurityException) {
            files.remove(look.id)
            throw VideoProblem("手机没能保留这段视频的读取权限。请从系统相册再选一次。")
        }
        if (!store.update { it.copy(looks = listOf(look) + it.looks) }) { files.remove(look.id); return false }
        upload(look)
        return true
    }

    fun retry(look: Look) {
        if (!look.retryable || look.id in transfers) return
        val next = look.onForeground(System.currentTimeMillis())
        if (next != look) {
            if (store.replaceLook(look, next)) files.keepResult(next)
            return
        }
        val again = look.retry()
        if (store.replaceLook(look, again)) begin(again)
    }

    private fun begin(look: Look) {
        if (files.ready(look.id).isFile || files.source(look.id).isFile) upload(look)
        else store.replaceLook(look, look.failed("手机里没有这段画面了，请重新选视频。"))
    }

    private fun upload(look: Look) {
        transfers[look.id] = 0
        files.start(look.id)
        val leftBefore = left
        sending.launch(start = CoroutineStart.UNDISPATCHED) {
            val whole = currentCoroutineContext().job
            val removed = launch {
                snapshotFlow { store.data.looks }.first { rows -> rows.none { it.id == look.id } }
                whole.cancel()
            }
            var current = look
            try {
                withContext(Dispatchers.IO) {
                    captureClip(app, files, look) { n -> withContext(Dispatchers.Main.immediate) { transfers[look.id] = n } }
                }
                if (!store.hasLook(look)) return@launch
                files.releaseSource(look.id)
                transfers[look.id] = PREPARING
                val prepared = withContext(Dispatchers.IO) { prepareLook(files, look) }
                // 在 POST 之前存好裁切范围，发完就退出也能用同一个框看结论。
                if (prepared.crop != look.crop) {
                    val framed = look.copy(crop = prepared.crop)
                    if (!store.replaceLook(look, framed)) return@launch
                    current = framed
                }
                do {
                    // 机器一次只看一段，看着的时候收不下大图。前一段有了结果再发。
                    if (store.data.looks.any { it.polling }) transfers[look.id] = QUEUED
                    snapshotFlow { store.data.looks }.first { rows -> rows.none { it.polling } }
                } while (!deliver(current, prepared.body))
            } catch (e: IOException) {
                // 中途离开过，断线多半是手机把 app 冻住了。照旧算正在发，回来接着发。
                if (left != leftBefore && (e as? CoachError)?.status == 0) return@launch
                val message = when (e) {
                    is CoachError -> e.why
                    is VideoProblem -> e.hint
                    else -> "手机没能读写这段画面。确认视频还在，清理一点空间再试。"
                }
                store.replaceLook(current, current.failed(message, retry = true))
            } finally {
                removed.cancel()
                transfers.remove(look.id)
                files.stop(look.id)
                store.data.looks.find { it.id == look.id }?.let(files::keepResult)
            }
        }
    }

    /** 轮到自己时又有一段在看，就返回 false，接着排队。 */
    private suspend fun deliver(look: Look, body: JsonObject): Boolean = changes.withLock {
        if (store.data.looks.any { it.polling }) return false
        if (!store.hasLook(look)) return true
        transfers[look.id] = POSTING
        val sentBefore = look.id in files.owed()
        files.oweDelete(look.id)
        val next = look.withReply(connected { coach.send(look.id, body, sentBefore, it) })
        if (next == look) throw CoachError("机器没确认收到，可以再发一次。")
        if (store.replaceLook(look, next)) files.keepResult(next)
        return true
    }

    /** 离开了也不停手，手机让跑多久就跑多久。发到一半锁屏是常事，回来时机器多半已经在看了。 */
    fun leaveForeground() {
        left++
        transfers.keys.forEach(files::stop)
    }

    /** 只有前台有这个循环；没有待看的记录和待删的编号，就不连机器。 */
    suspend fun watch() {
        files.reconcile(store.data.looks)
        val resumed = HashSet<String>() // 回来一次只自动接一次。手机空间满、状态存不下来时，才不会没完没了
        while (currentCoroutineContext().isActive) {
            val now = System.currentTimeMillis()
            coroutineScope {
                for (look in store.data.looks) {
                    val next = look.onForeground(now)
                    if (next != look) {
                        if (store.replaceLook(look, next)) files.keepResult(next)
                    } else if (!isLookId(look.id)) continue
                    else if (look.polling) launch { poll(look) }
                    else if (look.state == LookState.SENDING && look.id !in transfers && resumed.add(look.id)) {
                        if (files.keepsCrashing(look.id)) store.replaceLook(look, look.failed("上次发送中断了，可以接着发。", retry = true))
                        else begin(look)
                    }
                }
            }
            for (id in files.owed()) {
                if (id in transfers || store.data.looks.any { it.id == id && it.needsFrames }) continue
                try {
                    changes.withLock { connected { coach.delete(id, it) } }
                    files.deleted(id)
                } catch (_: IOException) {
                    // 只留编号，下次前台再请机器删，不影响已经存好的结论。
                }
            }
            if (store.data.looks.none { it.needsFrames } && files.owed().isEmpty()) {
                snapshotFlow { store.data.looks }.first { rows -> rows.any { it.needsFrames } }
            } else withTimeoutOrNull(5000) {
                snapshotFlow { store.data.looks.any { it.state == LookState.SENDING && it.id !in transfers && it.id !in resumed } }.first { it }
            }
        }
    }

    private suspend fun poll(look: Look) {
        val next = try {
            val reply = connected { coach.poll(look.id, it) }
            look.withReply(reply)
        } catch (e: CoachError) {
            look.onPollError(e.status, e.why)
        }
        if (next != look && store.replaceLook(look, next)) files.keepResult(next)
    }

    companion object {
        const val POSTING = -1
        const val PREPARING = -2
        const val QUEUED = -3
        /** 切用户时，旧连接可能还在收尾。先发完再删，同一编号也只能有一次发送。 */
        private val changes = Mutex()
        private val transfers = mutableStateMapOf<String, Int>()
    }
}
