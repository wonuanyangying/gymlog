package app.gymlog.system

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Uri
import app.gymlog.data.*
import app.gymlog.system.LookStep.What.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import java.io.IOException
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject

/** 一条发到哪一步了。[part] 是这一步做完了几成，说不准的没有。 */
data class LookStep(val what: What, val part: Float? = null) {
    enum class What { CAPTURING, PREPARING, QUEUED, SENDING }
}

/** 挂在当前用户上，离开动作页还会接着做。训练记录始终在主线程更新。没发完的一直算“正在发送”，回来自动接着发。 */
class LookWork(private val app: Context, private val store: Store, private val coach: Coach, scope: CoroutineScope) {
    private val sending = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
    private val files get() = store.lookFiles
    private var watching: Job? = null
    private var visible by mutableStateOf(false)
    /** 回来一次只自动接一次。手机空间满、状态存不下来时，才不会没完没了。 */
    private val resumed = HashSet<String>()
    val progress: Map<String, LookStep> get() = transfers

    /** 离开过几次前台。 */
    private var left = 0

    val online: Boolean get() = app.getSystemService(ConnectivityManager::class.java)?.activeNetwork != null

    /** 取消时马上断开，不等它超时，否则下一段也发不出去。[sending] 是正在往外传的那一条，界面上要看得见传了几成。 */
    private suspend fun <T> connected(sending: String? = null, request: (CoachCall) -> T): T {
        while (!visible && LookService.running && !online) delay(2000) // 在后台断了网，等它回来，不算没发成
        if (!online) throw CoachError("手机还没联网。连上 Wi-Fi 或移动网络后再试。")
        val call = CoachCall()
        try {
            return withContext(Dispatchers.IO) {
                val guard = launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        while (!call.stuck()) {
                            if (sending != null) withContext(Dispatchers.Main.immediate) { transfers[sending] = LookStep(SENDING, call.sent) }
                            delay(500)
                        }
                    } finally { call.cut() }
                }
                try { request(call) } finally { guard.cancel() }
            }
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive() // 自己断开的，不算连不上
            throw e
        }
    }

    fun send(exercise: Exercise, date: LocalDate, uri: Uri, span: Span, note: String): Boolean {
        if (exercise.isCardio || span.length < 1000 || uri.scheme != "content") return false
        val look = Look(UUID.randomUUID().toString(), date.toString(), exercise.id, exercise.name, System.currentTimeMillis(),
            note.trim().lookNote(), span.start, frameTimes(span.length).size)
        return add(look) {
            files.create(look.id, uri.toString(), lookGuide(exercise))
            app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /**
     * 体测单的照片，[photo] 是已经转正、缩好的。存图要一会儿，放在后台线程；先记上一条再存，这时锁屏、切走，也算正在发。
     * 没存上就当没发过，抛 [VideoProblem]。
     */
    suspend fun sendBody(photo: Bitmap, date: LocalDate): Boolean {
        val look = Look(UUID.randomUUID().toString(), date.toString(), "", "体测单", System.currentTimeMillis(), frameCount = 1, kind = LookKind.BODY)
        // 以前没读成、也不能再发的，又拍了新的就用不着了，别一条条堆在最上面等他删
        val stale = store.data.looks.filter { it.kind == LookKind.BODY && it.state == LookState.FAILED && !it.retryable }.mapTo(HashSet()) { it.id }
        transfers[look.id] = LookStep(PREPARING)
        if (store.closed || !store.update { it.copy(looks = listOf(look) + it.looks.filterNot { old -> old.id in stale }) }) { transfers.remove(look.id); return false }
        stale.forEach(files::remove)
        try {
            withContext(Dispatchers.IO) {
                files.create(look.id, null, "")
                files.frame(look.id, 0).outputStream().use { if (!photo.compress(Bitmap.CompressFormat.JPEG, 90, it)) throw IOException() }
                files.ready(look.id).writeSafely(byteArrayOf())
            }
        } catch (_: IOException) {
            transfers.remove(look.id)
            // 存到一半点了“不看了”，文件夹跟着没了，不是没存上
            if (!store.hasLook(look)) return true
            store.removeLook(look.id)
            throw VideoProblem("照片没存上。清理一点手机空间再发。")
        }
        upload(look)
        return true
    }

    /** 出一份健身报告。材料当时就写好存下，重发时发的是同一份。 */
    fun sendAdvice(request: String, date: LocalDate, muscles: Muscles?): Boolean {
        val look = Look(UUID.randomUUID().toString(), date.toString(), "", "健身报告", System.currentTimeMillis(), request.trim().lookNote(), kind = LookKind.ADVICE)
        return add(look) {
            files.create(look.id, null, store.data.adviceMaterial(look.note, date, muscles))
            files.ready(look.id).writeSafely(byteArrayOf())
        }
    }

    private fun add(look: Look, save: () -> Unit): Boolean {
        if (store.closed) return false
        try {
            save()
        } catch (_: IOException) {
            files.remove(look.id)
            throw VideoProblem("${if (look.kind == LookKind.MOVE) "画面" else "材料"}没存上。清理一点手机空间再发。")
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
        else store.replaceLook(look, look.failed(when (look.kind) {
            LookKind.MOVE -> "手机里没有这段画面了，请重新选视频。"
            LookKind.BODY -> "手机里没有这张照片了，请重新选一张。"
            LookKind.ADVICE -> "手机里没有要发的材料了，请重新出一份。"
        }))
    }

    private fun upload(look: Look) {
        transfers[look.id] = if (look.kind == LookKind.MOVE) LookStep(CAPTURING, 0f) else LookStep(PREPARING)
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
                    captureClip(app, files, look) { n -> withContext(Dispatchers.Main.immediate) { transfers[look.id] = LookStep(CAPTURING, n.toFloat() / look.frameCount) } }
                }
                if (!store.hasLook(look)) return@launch
                files.releaseSource(look.id)
                transfers[look.id] = LookStep(PREPARING)
                val prepared = withContext(Dispatchers.IO) { prepareLook(files, look) }
                // 在 POST 之前存好裁切范围，发完就退出也能用同一个框看结论。
                if (prepared.crop != look.crop) {
                    val framed = look.copy(crop = prepared.crop)
                    if (!store.replaceLook(look, framed)) return@launch
                    current = framed
                }
                do {
                    // 机器一次只看一段，看着的时候收不下大图。前一段有了结果再发；前一段还在传，也要等它传完。
                    if (changes.isLocked || store.data.looks.any { it.polling }) transfers[look.id] = LookStep(QUEUED)
                    snapshotFlow { store.data.looks }.first { rows -> rows.none { it.polling } }
                } while (!deliver(current, prepared.body))
            } catch (e: IOException) {
                // 中途离开过，断线多半是手机把 app 冻住了。照旧算正在发，回来接着发。
                if ((left != leftBefore || !visible) && (e as? CoachError)?.status == 0) {
                    // 在后台就隔一会儿再试，网回来自己发完；他回来了就马上接着来
                    if (!visible) { withTimeoutOrNull(15_000) { snapshotFlow { visible }.first { it } }; resumed.remove(look.id) }
                    return@launch
                }
                val message = when (e) {
                    is CoachError -> e.why
                    is VideoProblem -> e.hint
                    else -> if (look.kind == LookKind.MOVE) "手机没能读写这段画面。确认视频还在，清理一点空间再试。" else "手机没能读写要发的东西。清理一点空间再试。"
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
        transfers[look.id] = LookStep(SENDING)
        val sentBefore = look.id in files.owed()
        files.oweDelete(look.id)
        val next = look.withReply(connected(look.id) { coach.send(look.id, body, sentBefore, it) })
        if (next == look) throw CoachError("机器没确认收到，可以再发一次。")
        if (store.replaceLook(look, next)) files.keepResult(next)
        return true
    }

    fun enterForeground(scope: CoroutineScope) {
        visible = true
        LookService.stop(app)
        resumed.clear()
        if (watching?.isActive != true) watching = scope.launch { watch() }
    }

    /**
     * 发完就锁屏是常事。安卓 15 起，app 退到后台几秒就断网，所以还有没发完、没看完的，就挂一个前台服务接着做，出了结果发通知。
     * 系统没让做完也不要紧，回来自动接着发。
     */
    fun leaveForeground() {
        visible = false
        left++
        transfers.keys.forEach(files::stop)
        val doing = store.data.looks.lastOrNull { it.busy } // 新的在前，正在看的是最早那段
        if (doing == null || !LookService.start(app, doing)) watching?.cancel()
    }

    private val busy get() = store.data.looks.any { it.busy }

    /** 没有待看的记录和待删的编号，就不连机器。在后台时，都有了结果就收工。 */
    private suspend fun watch() {
        files.reconcile(store.data.looks)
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
            if (!visible && !busy) return LookService.done(app, store.data.looks.filter { it.isNews(now) }.maxByOrNull { it.sentAt }?.let(store.data::newsText))
            if (!visible && !LookService.running) return // 系统把服务叫停了，连不上网，不空转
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
        /** 切用户时，旧连接可能还在收尾。先发完再删，同一编号也只能有一次发送。 */
        private val changes = Mutex()
        private val transfers = mutableStateMapOf<String, LookStep>()
    }
}
