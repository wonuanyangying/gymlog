package app.gymlog.system

import android.graphics.Bitmap
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
import android.media.MediaFormat
import android.media.MediaMuxer
import app.gymlog.data.FRAME_STEP_MS
import app.gymlog.data.FrameBox
import java.io.File
import java.io.IOException

private const val WAIT_US = 10_000L
private const val STUCK_NS = 15_000_000_000L

/**
 * 把截好的画面连成一段小视频：没有声音，一秒四张，只留 [box] 那一块。
 * 是拿画面重新做的，不是从原视频里剪的，所以原视频的声音、地点、拍摄时间都带不出去。
 * 宽高要是 16 的倍数，见 [app.gymlog.data.forEncoder]。编码器不干活时抛 [IOException] 或 [IllegalStateException]。
 */
internal fun encodeClip(out: File, count: Int, box: FrameBox, bits: Int, check: () -> Unit, picture: (Int) -> Bitmap) {
    val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, box.width, box.height).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, COLOR_FormatYUV420Flexible)
        setInteger(MediaFormat.KEY_BIT_RATE, bits)
        setInteger(MediaFormat.KEY_FRAME_RATE, (1000 / FRAME_STEP_MS).toInt())
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
        // 写明按哪套标准换的颜色，见 [paint]，不然有的播放器会把红的放成橙的
        setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
        setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
        setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
    }
    val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    try {
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            codec.feed(muxer, count, box, check, picture)
            muxer.stop()
        } finally { muxer.release() }
    } finally { codec.release() }
}

private fun MediaCodec.feed(muxer: MediaMuxer, count: Int, box: FrameBox, check: () -> Unit, picture: (Int) -> Bitmap) {
    val info = MediaCodec.BufferInfo()
    val pixels = IntArray(box.width * box.height)
    var next = 0
    var track = -1
    var moved = System.nanoTime()
    while (true) {
        check()
        val slot = if (next <= count) dequeueInputBuffer(WAIT_US) else -1
        if (slot >= 0) {
            val time = next * FRAME_STEP_MS * 1000
            if (next == count) queueInputBuffer(slot, 0, 0, time, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            else {
                val size = getInputBuffer(slot)!!.capacity() // 要在取 Image 以前问，取了以后这块缓冲就不能再碰
                picture(next).run {
                    getPixels(pixels, 0, box.width, box.left, box.top, box.width, box.height)
                    recycle()
                }
                (getInputImage(slot) ?: throw IOException()).paint(pixels)
                queueInputBuffer(slot, 0, size, time, 0)
            }
            next++
            moved = System.nanoTime()
        }
        val done = dequeueOutputBuffer(info, WAIT_US)
        if (done == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            track = muxer.addTrack(outputFormat)
            muxer.start()
        } else if (done >= 0) {
            // 开头那份参数已经跟着 outputFormat 进了文件
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) muxer.writeSampleData(track, getOutputBuffer(done)!!, info)
            releaseOutputBuffer(done, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            moved = System.nanoTime()
        }
        if (System.nanoTime() - moved > STUCK_NS) throw IOException()
    }
}

/** 按 BT.709 换成编码器要的亮度和颜色：亮度一点一个，颜色四点合一个。 */
private fun Image.paint(rgb: IntArray) {
    val w = width
    val (luma, blue, red) = planes
    val row = ByteArray(w)
    for (y in 0 until height) {
        for (x in 0 until w) {
            val c = rgb[y * w + x]
            row[x] = ((47 * (c shr 16 and 255) + 157 * (c shr 8 and 255) + 16 * (c and 255) + 128 shr 8) + 16).toByte()
        }
        luma.buffer.position(y * luma.rowStride)
        luma.buffer.put(row)
    }
    for (y in 0 until height step 2) for (x in 0 until w step 2) {
        val r = rgb.four(y * w + x, w, 16)
        val g = rgb.four(y * w + x, w, 8)
        val b = rgb.four(y * w + x, w, 0)
        blue.buffer.put(y / 2 * blue.rowStride + x / 2 * blue.pixelStride, ((-26 * r - 86 * g + 112 * b + 512 shr 10) + 128).toByte())
        red.buffer.put(y / 2 * red.rowStride + x / 2 * red.pixelStride, ((112 * r - 102 * g - 10 * b + 512 shr 10) + 128).toByte())
    }
}

/** 田字格四点里红、绿或蓝的和。 */
private fun IntArray.four(i: Int, width: Int, shift: Int) =
    (this[i] shr shift and 255) + (this[i + 1] shr shift and 255) + (this[i + width] shr shift and 255) + (this[i + width + 1] shr shift and 255)
