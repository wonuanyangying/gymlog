package app.gymlog.system

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore.Downloads
import android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY
import app.gymlog.data.AppData
import app.gymlog.data.FIRST_SUPPLEMENTS
import app.gymlog.data.Store
import app.gymlog.data.toBackupText
import app.gymlog.data.trainedDates
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

/** 备份放在手机的“下载”里，自己建一个文件夹。不用授权，卸载 app 也还在。 */
const val BACKUP_FOLDER = "健身打卡备份"
/** 某个用户的备份在“下载”里的哪个文件夹。第一个用户的直接放在外面，和以前一样。 */
fun backupFolder(user: String) = if (user.isEmpty()) BACKUP_FOLDER else "$BACKUP_FOLDER/$user"
private const val PREFIX = "健身打卡自动备份-"
/** 一天一个文件，留最近这么多份；清空、恢复以前另存的单独算，不把平常的挤掉。 */
private const val KEEP = 30
private const val KEEP_COPIES = 10
private val COPY_TIME = DateTimeFormatter.ofPattern("HH点mm分ss秒")

/** 值得备份的内容。设置、计时和今天还没打勾的部分变了，不用专门存一次。 */
internal fun AppData.kept(): Any = listOf(sessions.filter { it.hasDone }, marks, weights, waists, heightCm ?: 0.0, plan, supplements, taken, looks)

/** 用户还什么都没做过。刚装好时自带的那几天不算，不然重装后第一份备份是空的，还排在真的前面。换过、改过计划的，会留着以前那份。 */
private fun AppData.isUntouched() = sessions.none { it.hasDone } && (marks.isEmpty() || marks == Store.EARLIER_DAYS) &&
    weights.isEmpty() && waists.isEmpty() && heightCm == null && previousPlan == null && beforeEdit == null && durations.isEmpty() && taken.isEmpty() && looks.isEmpty() && (supplements.isEmpty() || supplements == FIRST_SUPPLEMENTS)

/** 清空、恢复别的备份、删除用户以前，会不会先另存一份。没开自动备份，或者还什么都没记过，就不存。 */
fun AppData.getsCopy(): Boolean = autoBackup && !isUntouched()

/**
 * 今天练过，每次离开都存，练到一半锁屏也不会漏掉后面的。没练时，内容和 known 不一样、从没存过、或上次没存成才存。
 * 什么都没做过的时候不存：刚清空完，不能用空的盖掉今天的好备份。
 */
fun needsBackup(data: AppData, today: LocalDate, known: Any?): Boolean =
    data.autoBackup && !data.isUntouched() && (data.backupFailed || data.lastBackup == null || today in data.trainedDates() || data.kept() != known)

/** 一份自动备份。note 是文件名里日期后面的部分，例如“14点32分05秒 恢复前”，平常的没有。 */
class BackupFile(val date: LocalDate, val note: String, val uri: Uri) {
    /** 给人看的说明，例如“恢复前，14:32”。 */
    val label get() = Regex("(\\d\\d)点(\\d\\d)分\\d\\d秒 (.+)").matchEntire(note)?.destructured?.let { (h, m, why) -> "$why，$h:$m" } ?: note
}

/** 从文件名认出日期和说明；不是自动备份就返回 null。同一天有重名时，系统会给后一份加上“ (1)”，不用给人看。 */
internal fun backupName(file: String): Pair<LocalDate, String>? {
    val rest = file.removePrefix(PREFIX).takeIf { it != file }?.removeSuffix(".json") ?: return null
    val date = runCatching { LocalDate.parse(rest.take(10)) }.getOrNull() ?: return null
    return date to rest.drop(10).replace(Regex("\\(\\d+\\)"), "").trim()
}

object AutoBackup {
    /** 单线程：连着离开两次也不会同时写一个文件。 */
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    /** 每个用户刚打开时的内容，用来判断有没有变过。 */
    private val known = mutableMapOf<String, Any>()

    fun watch(store: Store) { known[store.folder] = store.data.kept() }

    fun onLeave(context: Context, store: Store, today: LocalDate) {
        val data = store.data
        if (!needsBackup(data, today, known[store.folder])) return
        val app = context.applicationContext
        val text = data.toBackupText()
        worker.execute {
            val saved = app.write(store.folder, "$PREFIX$today.json", text)
            main.post {
                if (saved) known[store.folder] = data.kept()
                store.update { it.copy(lastBackup = if (saved) today.toString() else it.lastBackup, backupFailed = !saved) }
            }
        }
    }

    /**
     * 清空、恢复别的备份、删除用户以前，把现在的另存一份：今天的自动备份随后会被新内容盖掉。
     * 写完才调 [after]，说存上了没有，没存上就不能接着删。不用存的马上当作存上了。
     */
    fun keepCopy(context: Context, store: Store, today: LocalDate, note: String, after: (kept: Boolean) -> Unit) {
        val data = store.data
        if (!data.getsCopy()) return after(true)
        val app = context.applicationContext
        val text = data.toBackupText()
        // 名字里带时间：一天里恢复或清空两次，前一次另存的好数据不能被盖掉
        val name = "$PREFIX$today ${LocalTime.now().format(COPY_TIME)} $note.json"
        worker.execute { app.write(store.folder, name, text).let { kept -> main.post { after(kept) } } }
    }

    /** 这个用户现有的自动备份，最近的在前，同一天里平常的那份排第一。重装 app 以后系统不让看以前的，那时要从文件里选。 */
    fun list(context: Context, store: Store): List<BackupFile> = try {
        context.files(store.folder).mapNotNull { (name, uri) -> backupName(name)?.let { (date, note) -> BackupFile(date, note, uri) } }
            .sortedWith(compareByDescending<BackupFile> { it.date }.thenBy { it.note.isNotEmpty() }.thenByDescending { it.note })
    } catch (_: RuntimeException) {
        emptyList()
    }

    private fun Context.write(user: String, name: String, text: String): Boolean = try {
        val files = files(user)
        val bytes = text.toByteArray()
        fun put(uri: Uri) = (contentResolver.openOutputStream(uri, "wt") ?: throw FileNotFoundException()).use { it.write(bytes) }
        // 同一天重装过的话，系统给这份加了“ (1)”，要认出来接着写，不然每次离开都多一个文件
        val old = files[name] ?: files.entries.find { backupName(it.key) == backupName(name) }?.value
        // 用户可能在文件管理里把它删了，那就重新建一个
        if (old == null || runCatching { put(old) }.isFailure) put(create(user, name))
        val (daily, copies) = files.keys.filter { backupName(it) != null }.sortedDescending().partition { backupName(it)!!.second.isEmpty() }
        (daily.drop(KEEP) + copies.drop(KEEP_COPIES)).forEach { extra -> runCatching { remove(files.getValue(extra)) } }
        true
    } catch (_: IOException) {
        false
    } catch (_: RuntimeException) {
        // 存储空间满、存储没挂上时，不同手机抛的异常不一样
        false
    }

    // 安卓 10 起，自己放进“下载”的文件不用授权就能读写；更早的手机只能放在 app 自己的目录里

    private fun folder(user: String) = "${Environment.DIRECTORY_DOWNLOADS}/${backupFolder(user)}/"
    private fun Context.ownFolder(user: String) = File(getExternalFilesDir(null) ?: filesDir, backupFolder(user))

    private fun Context.files(user: String): Map<String, Uri> {
        if (Build.VERSION.SDK_INT < 29) return ownFolder(user).listFiles().orEmpty().filter { it.isFile }.associate { it.name to Uri.fromFile(it) }
        val all = Downloads.getContentUri(VOLUME_EXTERNAL_PRIMARY)
        return buildMap {
            contentResolver.query(all, arrayOf(Downloads._ID, Downloads.DISPLAY_NAME), "${Downloads.RELATIVE_PATH} = ?", arrayOf(folder(user)), null)
                ?.use { rows -> while (rows.moveToNext()) put(rows.getString(1), ContentUris.withAppendedId(all, rows.getLong(0))) }
        }
    }

    private fun Context.create(user: String, name: String): Uri {
        if (Build.VERSION.SDK_INT < 29) return Uri.fromFile(File(ownFolder(user).apply { mkdirs() }, name))
        val values = ContentValues().apply {
            put(Downloads.DISPLAY_NAME, name)
            put(Downloads.MIME_TYPE, "application/json")
            put(Downloads.RELATIVE_PATH, folder(user))
        }
        return contentResolver.insert(Downloads.getContentUri(VOLUME_EXTERNAL_PRIMARY), values) ?: throw FileNotFoundException()
    }

    private fun Context.remove(uri: Uri) {
        if (Build.VERSION.SDK_INT < 29) File(uri.path!!).delete() else contentResolver.delete(uri, null, null)
    }
}
