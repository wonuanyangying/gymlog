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

/** 挂在当前用户上，离开动作页还会接着做。训练记录始终在主线程更新。 */
class LookWork(private val app: Context, private val store: Store, private val coach: Coach, scope: CoroutineScope) {
    private val sending = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
    private val files get() = store.lookFiles
    val progress: Map<String, Int> get() = transfers

    private suspend fun <T> connected(request: () -> T) = runInterruptible(Dispatchers.IO) {
        if (app.getSystemService(ConnectivityManager::class.java)?.activeNetwork == null)
            throw CoachError("手机还没联网。连上 Wi-Fi 或移动网络后再试。")
        request()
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
        val next = look.onForeground(System.currentTimeMillis(), false)
        if (!next.retryable) {
            if (store.replaceLook(look, next)) files.keepResult(next)
            return
        }
        if (!files.ready(look.id).isFile && !files.source(look.id).isFile) {
            store.replaceLook(look, look.failed("手机里没有这段画面了，请重新选视频。"))
            return
        }
        val sending = look.retry()
        if (store.replaceLook(look, sending)) upload(sending)
    }

    private fun upload(look: Look) {
        transfers[look.id] = 0
        sending.launch(start = CoroutineStart.UNDISPATCHED) {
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
                transfers[look.id] = -1
                val reply = changes.withLock {
                    if (!store.hasLook(current)) return@launch
                    files.oweDelete(look.id)
                    connected { coach.post(prepared.body) }
                }
                val next = current.withReply(reply)
                if (next == current) throw CoachError("机器没确认收到，可以再发一次。")
                if (store.replaceLook(current, next)) files.keepResult(next)
            } catch (e: CancellationException) {
                store.replaceLook(current, current.failed("上次发送中断了，可以接着发。", retry = true))
                throw e
            } catch (e: IOException) {
                val message = when (e) {
                    is CoachError -> e.why
                    is VideoProblem -> e.hint
                    else -> "手机没能读写这段画面。确认视频还在，清理一点空间再试。"
                }
                store.replaceLook(current, current.failed(message, retry = true))
            } finally {
                transfers.remove(look.id)
                store.data.looks.find { it.id == look.id }?.let(files::keepResult)
            }
        }
    }

    /** 有些手机一锁屏就冻结进程。趁离开时记下没发完的，回来仍用原编号重发。 */
    fun leaveForeground() {
        sending.coroutineContext.cancelChildren()
        val now = System.currentTimeMillis()
        store.data.looks.filter { it.state == LookState.SENDING && it.id in transfers }.forEach { look ->
            store.replaceLook(look, look.onForeground(now, sending = false))
        }
    }

    /** 只有前台有这个循环；没有待看的记录和待删的编号，就不连机器。 */
    suspend fun watch() {
        files.reconcile(store.data.looks)
        while (currentCoroutineContext().isActive) {
            val now = System.currentTimeMillis()
            coroutineScope {
                for (look in store.data.looks) {
                    val next = look.onForeground(now, look.id in transfers)
                    if (next != look) {
                        if (store.replaceLook(look, next)) files.keepResult(next)
                    } else if (look.polling && isLookId(look.id)) launch { poll(look) }
                }
            }
            for (id in files.owed()) {
                if (id in transfers || store.data.looks.any { it.id == id && it.needsFrames }) continue
                try {
                    changes.withLock { connected { coach.delete(id) } }
                    files.deleted(id)
                } catch (_: IOException) {
                    // 只留编号，下次前台再请机器删，不影响已经存好的结论。
                }
            }
            if (store.data.looks.none { it.needsFrames } && files.owed().isEmpty()) {
                snapshotFlow { store.data.looks }.first { rows -> rows.any { it.needsFrames } }
            } else delay(5000)
        }
    }

    private suspend fun poll(look: Look) {
        val next = try {
            val reply = connected { coach.poll(look.id) }
            look.withReply(reply)
        } catch (e: CoachError) {
            look.onPollError(e.status, e.why)
        }
        if (next != look && store.replaceLook(look, next)) files.keepResult(next)
    }

    companion object {
        const val PREPARING = -2
        /** 切用户时，旧连接可能还在收尾。先发完再删，同一编号也只能有一次发送。 */
        private val changes = Mutex()
        private val transfers = mutableStateMapOf<String, Int>()
    }
}
