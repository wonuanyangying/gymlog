package app.gymlog.system

import android.content.Context
import android.graphics.*
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import app.gymlog.data.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.Base64
import java.util.Locale
import kotlinx.serialization.json.JsonObject
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class ClipPreview(val duration: Long, val strip: List<Bitmap>)
class VideoProblem(val hint: String) : IOException(hint)
private const val UNREADABLE = "这段视频读不了。换一段手机相册里能播放的视频试试。"

private suspend fun <T> withVideo(context: Context, uri: Uri, read: suspend (MediaMetadataRetriever) -> T): T {
    if (uri.scheme != "content") throw VideoProblem(UNREADABLE)
    val video = MediaMetadataRetriever()
    try {
        video.setDataSource(context, uri)
        return read(video)
    } catch (e: CancellationException) {
        throw e
    } catch (e: VideoProblem) {
        throw e
    } catch (_: RuntimeException) {
        throw VideoProblem(UNREADABLE)
    } finally {
        runCatching { video.release() }
    }
}

suspend fun previewClip(context: Context, uri: Uri): ClipPreview = withVideo(context, uri) { video ->
    val duration = video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: throw VideoProblem(UNREADABLE)
    if (duration < 1000) throw VideoProblem("这段不到 1 秒，看不清动作。重新拍两三下再来。")
    val rotation = CameraRotation(video)
    ClipPreview(duration, List(STRIP_PICTURES) { i ->
        currentCoroutineContext().ensureActive()
        video.picture(duration * (2 * i + 1) / (STRIP_PICTURES * 2), 144, rotation)
    })
}

private const val STRIP_PICTURES = 9

/** 第 [ms] 毫秒的那一张，给他看选中的那段从哪开始、到哪结束。 */
suspend fun pictureAt(context: Context, uri: Uri, ms: Long): Bitmap? =
    try { withVideo(context, uri) { it.picture(ms, 480, CameraRotation(it)) } } catch (_: IOException) { null }

/** 安卓会按视频的旋转标记输出正向画面。取正方形的最大边界，竖拍就不会被挤扁。 */
private fun MediaMetadataRetriever.picture(ms: Long, side: Int, rotation: CameraRotation): Bitmap {
    val decoded = if (Build.VERSION.SDK_INT >= 27) getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST, side, side)
        else getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
    val frame = rotation.upright(decoded ?: throw VideoProblem(UNREADABLE))
    val scale = side.toDouble() / maxOf(frame.width, frame.height)
    if (scale == 1.0) return frame
    return Bitmap.createScaledBitmap(frame, (frame.width * scale).roundToInt().coerceAtLeast(1),
        (frame.height * scale).roundToInt().coerceAtLeast(1), true).also { if (it !== frame) frame.recycle() }
}

/** 有的解码器返回相机横着存的原图。只有宽高仍是原方向才转，已经正过来的不能再转一次。 */
private class CameraRotation(video: MediaMetadataRetriever) {
    private fun MediaMetadataRetriever.number(key: Int) = extractMetadata(key)?.toIntOrNull() ?: 0
    private val degrees = video.number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
    private val width = video.number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
    private val height = video.number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)

    fun upright(frame: Bitmap): Bitmap {
        if (degrees !in listOf(90, 270) || minOf(width, height) <= 0 || width == height ||
            frame.width.compareTo(frame.height) != width.compareTo(height)) return frame
        val turn = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(frame, 0, 0, frame.width, frame.height, turn, true).also { if (it !== frame) frame.recycle() }
    }
}

/** 全段几乎都是黑屏才拦下；暗一些但能看清人的健身房也可以发。 */
private fun Bitmap.hasLight(): Boolean {
    var lit = 0
    for (y in 0 until 10) for (x in 0 until 10) {
        val pixel = getPixel((2 * x + 1) * width / 20, (2 * y + 1) * height / 20)
        if ((Color.red(pixel) * 3 + Color.green(pixel) * 6 + Color.blue(pixel)) / 10 > 22) lit++
    }
    return lit >= 5
}

/** 裁到人动的那一块以后还要够清楚，所以比一开始的 720 截得大。 */
private const val FRAME_SIDE = 1280

suspend fun captureClip(context: Context, files: LookFiles, look: Look, progress: suspend (Int) -> Unit) {
    if (files.ready(look.id).exists()) return
    val uri = files.source(look.id).takeIf { it.isFile }?.readText() ?: throw VideoProblem(UNREADABLE)
    withVideo(context, Uri.parse(uri)) { video ->
        val rotation = CameraRotation(video)
        var lit = false
        for (i in 0 until look.frameCount) {
            currentCoroutineContext().ensureActive()
            val frame = video.picture(look.startMs + i * FRAME_STEP_MS, FRAME_SIDE, rotation)
            try {
                lit = lit || frame.hasLight()
                files.frame(look.id, i).outputStream().use {
                    if (!frame.compress(Bitmap.CompressFormat.JPEG, 80, it)) throw IOException()
                }
            } finally { frame.recycle() }
            progress(i + 1)
        }
        if (!lit) throw VideoProblem("这段画面太暗了。换到亮一点的地方，拍清全身和器械再发。")
        // 最后一张也写完了，才可以脱离原视频重发。
        files.ready(look.id).writeSafely(byteArrayOf())
    }
}

class PreparedLook(val crop: LookCrop?, val body: JsonObject)

suspend fun prepareLook(files: LookFiles, look: Look, grids: Boolean = USE_GRIDS): PreparedLook = when (look.kind) {
    LookKind.MOVE -> prepareMove(files, look, grids)
    LookKind.BODY -> PreparedLook(null, bodyRequest(look, files.frame(look.id, 0).sheetPictures().mapIndexed { i, jpg -> LookFrame(i.toDouble(), Base64.getEncoder().encodeToString(jpg)) }))
    LookKind.ADVICE -> PreparedLook(null, adviceRequest(look, files.guide(look.id).readText()))
}

/** 体测单照片存这么大，切成两半发时，小字还能比整张里大出三分之一。 */
const val SHEET_PHOTO = 2700
/** 考过：长边 2000 比 1400 少读错。 */
private const val SHEET_SENT = 2000

/** 选好的照片：转正、缩到合适大小。 */
fun readPhoto(context: Context, uri: Uri): Bitmap = try {
    if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        val scale = SHEET_PHOTO.toDouble() / maxOf(info.size.width, info.size.height)
        if (scale < 1) decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1), (info.size.height * scale).roundToInt().coerceAtLeast(1))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    } else oldPhoto(context, uri)
} catch (_: IOException) {
    throw VideoProblem("这张照片读不了，换一张试试。")
} catch (_: RuntimeException) {
    throw VideoProblem("这张照片读不了，换一张试试。")
}

/** 安卓 8 没有会自己转正的读图方法。 */
private fun oldPhoto(context: Context, uri: Uri): Bitmap {
    fun <T> open(read: (java.io.InputStream) -> T) = context.contentResolver.openInputStream(uri)?.use(read) ?: throw IOException()
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { o -> open { BitmapFactory.decodeStream(it, null, o) } }
    val sample = generateSequence(1) { it * 2 }.first { maxOf(size.outWidth, size.outHeight) / (it * 2) < SHEET_PHOTO }
    val photo = open { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: throw IOException()
    val turn = when (open { android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 0) }) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
    return if (turn == 0f) photo else Bitmap.createBitmap(photo, 0, 0, photo.width, photo.height, Matrix().apply { postRotate(turn) }, true)
}

/** 整张一份，沿长边切开的两半各一份，中间重叠一截，免得正好切在一行字上。横着拍就切成左右两半。 */
private fun File.sheetPictures(): List<ByteArray> {
    val photo = readLookBitmap() ?: throw VideoProblem("这张照片读不了，请重新选一张。")
    try {
        val w = photo.width
        val h = photo.height
        val tall = h >= w
        val long = maxOf(w, h)
        val half = (long * 11 / 20).coerceAtLeast(1)
        return listOf(0 to long, 0 to half, long - half to half).map { (from, size) ->
            val part = if (tall) Bitmap.createBitmap(photo, 0, from, w, size) else Bitmap.createBitmap(photo, from, 0, size, h)
            val scale = minOf(1.0, SHEET_SENT.toDouble() / maxOf(part.width, part.height))
            val small = Bitmap.createScaledBitmap(part, (part.width * scale).roundToInt().coerceAtLeast(1), (part.height * scale).roundToInt().coerceAtLeast(1), true)
            try { small.jpeg(MAX_LOOK_JPEG_BYTES) } finally { if (small !== part && small !== photo) small.recycle(); if (part !== photo) part.recycle() }
        }
    } finally { photo.recycle() }
}

private suspend fun prepareMove(files: LookFiles, look: Look, grids: Boolean): PreparedLook {
    if (look.frameCount !in 1..MAX_FRAMES) throw VideoProblem(UNREADABLE)
    val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    files.frame(look.id, 0).readLookBitmap(info)
    val w = info.outWidth
    val h = info.outHeight
    if (minOf(w, h) <= 0) throw VideoProblem(UNREADABLE)
    val grayHeight = (MOTION_WIDTH.toDouble() * h / w).roundToInt().coerceAtLeast(1)
    val job = currentCoroutineContext()
    val crop = motionCrop(MOTION_WIDTH, grayHeight, (0 until look.frameCount).asSequence().map { i ->
        job.ensureActive()
        files.frame(look.id, i).gray(grayHeight)
    })
    val area = crop.inFrame(w, h)
    val video = smallVideo(files, look, crop)
    val cells = cellFrames(look.frameCount)
    val grid = if (grids) lookGrid(area.width, area.height, cells.size) else null
    val groups = grid.frameGroups(cells.size).map(cells::slice)
    val guide = files.guide(look.id).readText()
    // 先给视频、文字和每张图的时间留位置。三个 JPEG 字节写进 JSON 占四个字节，单张模式也要算。
    val header = lookRequest(look, guide, groups.map { LookFrame(frameSeconds(it.first()), "") }, grid?.label, video)
    val room = MAX_LOOK_BODY_BYTES - header.toString().toByteArray(Charsets.UTF_8).size
    val limit = minOf(MAX_LOOK_JPEG_BYTES, room / groups.size / 4 * 3)
    if (limit <= 0) throw VideoProblem("这次的说明太长，装不下画面，请缩短说明再试。")
    val frames = groups.map { indices ->
        job.ensureActive()
        val first = indices.first()
        val bytes = if (grid == null) files.frame(look.id, first).singlePicture(crop, limit)
            else sheet(files, look, crop, grid, indices, limit)
        LookFrame(frameSeconds(first), Base64.getEncoder().encodeToString(bytes))
    }
    return PreparedLook(crop, lookRequest(look, guide, frames, grid?.label, video))
}

/** 他手机上三十秒大约 1 MB，慢一点的网也传得动，AI 看着也够清楚。模拟器的编码器要大三四倍。 */
private const val CLIP_BITS = 600_000

/** 给 AI 看的整段视频。手机压不出来就是 null，那就只发截图，AI 也能看，只是没那么准。 */
private suspend fun smallVideo(files: LookFiles, look: Look, crop: LookCrop?): String? {
    val file = File(files.directory(look.id), "clip.mp4")
    val job = currentCoroutineContext()
    return try {
        // 灯光暗、满屏噪点的压不小，宽高各减一半再来一次
        listOf(1, 2).firstNotNullOfOrNull { shrink ->
            val box = files.frame(look.id, 0).picture(shrink).run { crop.inFrame(width, height).forEncoder(width, height).also { recycle() } }
            encodeClip(file, look.frameCount, box, CLIP_BITS / shrink, job::ensureActive) { files.frame(look.id, it).picture(shrink) }
            file.takeIf { it.length() in 1..MAX_LOOK_VIDEO_BYTES }?.let { Base64.getEncoder().encodeToString(it.readBytes()) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: IOException) {
        null
    } catch (_: RuntimeException) {
        null
    } finally { file.delete() }
}

internal fun File.readLookBitmap(options: BitmapFactory.Options? = null): Bitmap? = try {
    inputStream().buffered().use { BitmapFactory.decodeStream(it, null, options) }
} catch (_: IOException) { null }

private fun File.picture(shrink: Int = 1) = readLookBitmap(BitmapFactory.Options().apply { inSampleSize = shrink }) ?: throw VideoProblem("这次的画面读不了，请重新选视频。")

private fun File.gray(height: Int): ByteArray {
    val frame = picture()
    try {
        val small = Bitmap.createScaledBitmap(frame, MOTION_WIDTH, height, true)
        try {
            val values = ByteArray(MOTION_WIDTH * height)
            val row = IntArray(MOTION_WIDTH)
            for (y in 0 until height) {
                small.getPixels(row, 0, row.size, 0, y, row.size, 1)
                row.forEachIndexed { x, rgb ->
                    values[y * row.size + x] = ((77 * Color.red(rgb) + 150 * Color.green(rgb) + 29 * Color.blue(rgb) + 128) shr 8).toByte()
                }
            }
            return values
        } finally { if (small !== frame) small.recycle() }
    } finally { frame.recycle() }
}

private fun Bitmap.jpeg(limit: Int): ByteArray = ByteArrayOutputStream().use { out ->
    for (quality in 80 downTo 0 step 5) {
        out.reset()
        if (!compress(Bitmap.CompressFormat.JPEG, quality, out)) throw IOException()
        if (out.size() <= limit) return@use out.toByteArray()
    }
    throw VideoProblem("这次画面太大了，请选一段短一点的视频再试。")
}

private fun File.singlePicture(crop: LookCrop?, limit: Int): ByteArray {
    if (crop == null && length() in 1L..limit.toLong()) return readBytes()
    val frame = picture()
    try {
        val area = crop.inFrame(frame.width, frame.height)
        val part = Bitmap.createBitmap(frame, area.left, area.top, area.width, area.height)
        try { return part.jpeg(limit) } finally { if (part !== frame) part.recycle() }
    } finally { frame.recycle() }
}

private suspend fun sheet(files: LookFiles, look: Look, crop: LookCrop?, grid: LookGrid, indices: List<Int>, limit: Int): ByteArray {
    val width = grid.cellWidth
    val height = grid.cellHeight
    val sheet = Bitmap.createBitmap(SHEET_WIDTH, height * grid.rows, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.BLACK)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
            textSize = minOf(24f, height * .65f)
        }
        indices.forEachIndexed { cell, i ->
            currentCoroutineContext().ensureActive()
            val x = cell % grid.columns * width
            val y = cell / grid.columns * height
            val frame = files.frame(look.id, i).picture()
            try {
                val area = crop.inFrame(frame.width, frame.height)
                val scale = minOf(width.toDouble() / area.width, height.toDouble() / area.height)
                val dw = (area.width * scale).roundToInt().coerceIn(1, width)
                val dh = (area.height * scale).roundToInt().coerceIn(1, height)
                val left = x + (width - dw) / 2
                val top = y + (height - dh) / 2
                paint.color = Color.WHITE
                canvas.drawBitmap(frame, Rect(area.left, area.top, area.right, area.bottom), Rect(left, top, left + dw, top + dh), paint)
            } finally { frame.recycle() }
            val time = String.format(Locale.ROOT, "%.2f 秒", frameSeconds(i))
            paint.color = Color.argb(205, 0, 0, 0)
            canvas.drawRect(x.toFloat(), y.toFloat(), x + paint.measureText(time) + 12f, y + minOf(34f, height.toFloat()), paint)
            paint.color = Color.WHITE
            canvas.drawText(time, x + 6f, y + minOf(26f, height * .8f), paint)
        }
        return sheet.jpeg(limit)
    } finally { sheet.recycle() }
}
