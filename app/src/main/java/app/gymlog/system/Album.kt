package app.gymlog.system

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.MediaStore.Images.Media
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import androidx.annotation.WorkerThread
import app.gymlog.data.Period
import app.gymlog.data.User
import app.gymlog.data.albumFileName
import java.io.IOException

@get:ChecksSdkIntAtLeast(api = 29)
val canSaveToAlbum: Boolean get() = Build.VERSION.SDK_INT >= 29

private val albumFolder = "${Environment.DIRECTORY_PICTURES}/健身打卡/"
private val copyNumber = Regex(""" \([0-9]+\)$""")

internal fun sameReportPhoto(id: Long, name: String, previousId: Long?, stem: String): Boolean {
    if (previousId != null && previousId != id) return false
    val base = name.removeSuffix(".png").replace(copyNumber, "")
    return base == stem || (previousId != null && base == stem.replace(copyNumber, ""))
}

private val Context.shots get() = getSharedPreferences("album_shot", Context.MODE_PRIVATE)
private const val SHOT = "uri"

/** 拍照以前，先在相册里占好一个位置，相机直接写进去。没拍就回来的，要用 [dropPhoto] 收掉，不然相册里多一张空的。两个都很快，点的时候直接调。 */
@RequiresApi(29)
fun Context.newAlbumPhoto(name: String): Uri? = try {
    // 不标“还没写完”（IS_PENDING）：标了以后，别的 app 就写不进去
    contentResolver.insert(Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentValues().apply {
        put(Media.DISPLAY_NAME, "$name.jpg")
        put(Media.MIME_TYPE, "image/jpeg")
        put(Media.RELATIVE_PATH, albumFolder)
    })?.also { shots.edit().putString(SHOT, it.toString()).apply() }
} catch (_: RuntimeException) { null }

fun Context.dropPhoto(uri: Uri) { try { contentResolver.delete(uri, null, null) } catch (_: RuntimeException) { } }

/** 从相机回来了，照片交到手上了，不用再替他记着。 */
fun Context.forgetShot() = shots.edit().clear().apply()

/** 开着相机时 app 被系统清掉，拍好的那张就没人接。有的话返回它；没拍成的，把占的空位置收掉。 */
fun Context.lostShot(): Uri? {
    val uri = shots.getString(SHOT, null)?.let(Uri::parse) ?: return null
    val size = try { contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } } catch (_: IOException) { null } catch (_: RuntimeException) { null }
    if (size != null && size > 0) return uri
    dropPhoto(uri)
    forgetShot()
    return null
}

@WorkerThread
fun Context.saveToAlbum(bitmap: Bitmap, period: Period, user: User): Boolean =
    saveToAlbum(bitmap, period.albumFileName(user), "${user.id}/${period.year}/${period.month ?: 0}")

@WorkerThread
fun Context.saveToAlbum(bitmap: Bitmap, name: String): Boolean = saveToAlbum(bitmap, name, null)

/** 从 Dispatchers.IO 调用。相册里同一份报告只留最新的，系统加的“ (1)”也算同一份。 */
@WorkerThread
@Synchronized
private fun Context.saveToAlbum(bitmap: Bitmap, name: String, reportKey: String?): Boolean {
    if (!canSaveToAlbum || bitmap.isRecycled) return false
    val raw = name.trim().let { if (it.endsWith(".png", ignoreCase = true)) it.dropLast(4) else it }
    // 用户的昵称本身也可能以“ (1)”结尾。
    val stem = (if (reportKey == null) raw.replace(copyNumber, "") else raw).trim()
    if (stem.isEmpty() || stem.startsWith('.') || stem.any { it < ' ' || it in "/\\:*?\"<>|" } || stem.toByteArray().size > 240) return false
    val filename = "$stem.png"
    val resolver = contentResolver
    var pending: Uri? = null
    return try {
        val images = Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        // 两个昵称去掉斜杠后可能一样。记住各自上次存的图片编号，换图时才不会删掉对方那张。
        val saved = reportKey?.let { getSharedPreferences("report_photos", Context.MODE_PRIVATE) }
        val previousId = saved?.getLong(reportKey, -1L)
        // 只替换本 app 放在这个相册里的 PNG，用户自己存进来的同名图要保留。
        val old = mutableListOf<Uri>()
        if (previousId != -1L) {
            resolver.query(
                images, arrayOf(Media._ID, Media.DISPLAY_NAME),
                "${Media.RELATIVE_PATH} = ? AND ${Media.OWNER_PACKAGE_NAME} = ? AND ${Media.MIME_TYPE} = ? AND ${Media.IS_PENDING} = 0",
                arrayOf(albumFolder, packageName, "image/png"), null,
            )?.use { rows ->
                while (rows.moveToNext()) {
                    val id = rows.getLong(0)
                    if (sameReportPhoto(id, rows.getString(1), previousId, stem)) old += ContentUris.withAppendedId(images, id)
                }
            } ?: return false
        }
        val values = ContentValues().apply {
            put(Media.DISPLAY_NAME, filename)
            put(Media.MIME_TYPE, "image/png")
            put(Media.RELATIVE_PATH, albumFolder)
            put(Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(images, values) ?: return false
        pending = uri
        val written = resolver.openOutputStream(uri, "w")?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (written != true) return false
        values.clear()
        values.put(Media.IS_PENDING, 0)
        if (resolver.update(uri, values, null, null) != 1) return false
        pending = null
        try {
            // 新图已存好。记不住它的编号就保留两张，下次不会换错图。
            if (saved != null && !saved.edit().putLong(reportKey, ContentUris.parseId(uri)).commit()) return true
            if (old.isNotEmpty()) {
                old.forEach { resolver.delete(it, null, null) }
                // 旧图让出原名；还有其他同名图时，系统会保留序号。
                values.clear()
                values.put(Media.DISPLAY_NAME, filename)
                resolver.update(uri, values, null, null)
            }
        } catch (_: RuntimeException) { /* 新图已经在相册里了。 */ }
        true
    } catch (_: IOException) {
        false
    } catch (_: RuntimeException) {
        false
    } catch (_: OutOfMemoryError) {
        false
    } finally {
        pending?.let { try { resolver.delete(it, null, null) } catch (_: RuntimeException) { } }
    }
}
