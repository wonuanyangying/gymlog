package app.gymlog.data

import java.io.File
import java.io.IOException
import java.util.UUID

internal fun isLookId(id: String) = id.length == 36 && runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)

/** 每个人各有一份。只有创建记录时建目录，已经删除的记录不能被迟到的解码线程建回来。 */
class LookFiles(private val userDir: File) {
    private val images = File(userDir, "looks")
    private val deletes = File(userDir, "look-deletes")
    internal var onRelease: (String) -> Unit = {}

    fun directory(id: String): File {
        require(isLookId(id))
        return File(images, id)
    }

    fun frame(id: String, index: Int) = File(directory(id), "frame-$index.jpg")
    fun source(id: String) = File(directory(id), "source")
    fun guide(id: String) = File(directory(id), "guide")
    fun ready(id: String) = File(directory(id), "ready")

    /** [uri] 是还要去读的原视频；体测单的照片马上就存好，健身报告没有图，都不用。 */
    fun create(id: String, uri: String?, text: String) {
        if (!directory(id).mkdirs()) throw IOException()
        if (uri != null) source(id).writeSafely(uri.toByteArray())
        guide(id).writeSafely(text.toByteArray())
    }

    fun releaseSource(id: String) {
        val file = source(id)
        if (!file.isFile) return
        val uri = runCatching { file.readText() }.getOrNull()
        if (file.delete() && uri != null) onRelease(uri)
    }

    fun remove(id: String) {
        if (!isLookId(id)) return
        releaseSource(id)
        directory(id).deleteRecursively()
    }

    fun clear() {
        images.listFiles().orEmpty().forEach { remove(it.name) }
        images.deleteRecursively()
    }

    fun forgetUser() { clear(); deletes.deleteRecursively() }

    /** 在 POST 以前记下编号。即使收好结论后立刻关掉 app，下次也记得请服务端删除。 */
    fun oweDelete(id: String) {
        if (!directory(id).isDirectory) throw IOException()
        deletes.mkdirs()
        File(deletes, id).writeSafely(byteArrayOf())
    }

    /** 动手前记一笔，好好停下就擦掉。连着两次没擦，多半是一处理这段就崩，不能一打开又自动处理。 */
    private fun started(id: String) = File(directory(id), "started")
    private fun starts(id: String) = runCatching { started(id).readText().toInt() }.getOrDefault(0)
    fun start(id: String) { val n = starts(id) + 1; runCatching { started(id).writeText("$n") } }
    fun stop(id: String) { started(id).delete() }
    fun keepsCrashing(id: String) = starts(id) >= 2

    fun owed() = deletes.list().orEmpty().filter(::isLookId)
    fun deleted(id: String) { if (isLookId(id)) File(deletes, id).delete() }

    /** 第 0 张兼作封面。一条纠正意见指向离它最近的那一帧。 */
    fun keepResult(look: Look) {
        if (look.needsFrames || !isLookId(look.id)) return
        releaseSource(look.id)
        val keep = (look.result?.fix.orEmpty().mapNotNull { it.frame(look.frameCount) } + 0).map { frame(look.id, it).name }.toSet()
        directory(look.id).listFiles().orEmpty().filterNot { it.name in keep }.forEach(File::delete)
    }

    fun reconcile(looks: List<Look>) {
        val byId = looks.associateBy { it.id }
        images.listFiles().orEmpty().forEach { dir ->
            val look = byId[dir.name]
            if (look == null) remove(dir.name) else keepResult(look)
        }
    }

    companion object {
        /** 两个用户可能恰好选了同一段录像。最后一个人截好画面，再还给系统读取权限。 */
        fun stillUses(root: File, uri: String): Boolean =
            (listOf(root) + File(root, "users").listFiles().orEmpty()).any { user ->
                File(user, "looks").listFiles().orEmpty().any { File(it, "source").let { f -> f.isFile && runCatching { f.readText() == uri }.getOrDefault(true) } }
            }
    }
}
