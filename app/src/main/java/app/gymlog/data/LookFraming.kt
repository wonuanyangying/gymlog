package app.gymlog.data

import kotlinx.serialization.Serializable
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

const val MOTION_WIDTH = 90
const val SHEET_WIDTH = 1440
const val MAX_SHEET_HEIGHT = 1960
const val MAX_SHEETS = 6
const val MAX_CELLS = 48
const val MAX_LOOK_JPEG_BYTES = 900 * 1024
const val MAX_LOOK_VIDEO_BYTES = 5 * 1024 * 1024
const val MAX_LOOK_BODY_BYTES = 8 * 1024 * 1024

/** 存占整帧的比例，拼图和结论页就能取到同一块。右边和下边不包含在框内。 */
@Serializable
data class LookCrop(val left: Double, val top: Double, val right: Double, val bottom: Double)

data class FrameBox(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
}

fun LookCrop?.inFrame(width: Int, height: Int): FrameBox {
    require(width > 0 && height > 0)
    if (this == null || !(left >= 0 && left < right && right <= 1 && top >= 0 && top < bottom && bottom <= 1))
        return FrameBox(0, 0, width, height)
    val x = floor(left * width).toInt().coerceIn(0, width - 1)
    val y = floor(top * height).toInt().coerceIn(0, height - 1)
    return FrameBox(x, y, ceil(right * width).toInt().coerceIn(x + 1, width), ceil(bottom * height).toInt().coerceIn(y + 1, height))
}

/** 编码器要宽高都是 16 的倍数，太小的也不收。不够就往四周多留一点，碰到边就往里让，画面不拉伸。 */
fun FrameBox.forEncoder(frameWidth: Int, frameHeight: Int): FrameBox {
    fun fit(from: Int, size: Int, limit: Int): IntRange {
        val whole = ((maxOf(size, 320) + 15) / 16 * 16).coerceAtMost(limit / 16 * 16)
        val start = (from - (whole - size) / 2).coerceIn(0, limit - whole)
        return start until start + whole
    }
    val x = fit(left, width, frameWidth)
    val y = fit(top, height, frameHeight)
    return FrameBox(x.first, y.first, x.last + 1, y.last + 1)
}

/** 每次只拿一张灰度小图。整段都看过才定范围，人移动到两头的位置都要留。 */
fun motionCrop(width: Int, height: Int, frames: Sequence<ByteArray>): LookCrop? {
    require(width > 0 && height > 0)
    val pixels = width * height
    val input = frames.iterator()
    if (!input.hasNext()) return null
    val first = input.next()
    require(first.size == pixels)
    val low = first.copyOf()
    val high = first.copyOf()
    for (frame in input) {
        require(frame.size == pixels)
        for (i in frame.indices) {
            val value = frame[i].toInt() and 255
            if (value < (low[i].toInt() and 255)) low[i] = frame[i]
            if (value > (high[i].toInt() and 255)) high[i] = frame[i]
        }
    }
    val moving = BooleanArray(pixels) { (high[it].toInt() and 255) - (low[it].toInt() and 255) >= 26 }
    var left = width
    var top = height
    var right = 0
    var bottom = 0
    var points = 0
    for (y in 0 until height) for (x in 0 until width) {
        if (!moving[y * width + x]) continue
        // 周围至少还有两个点也在动。孤点和成对的噪点不能把外框拉到角落去。
        var nearby = 0
        for (j in maxOf(0, y - 1)..minOf(height - 1, y + 1)) {
            for (i in maxOf(0, x - 1)..minOf(width - 1, x + 1)) {
                if (moving[j * width + i]) nearby++
            }
        }
        if (nearby < 3) continue
        points++
        left = minOf(left, x)
        top = minOf(top, y)
        right = maxOf(right, x + 1)
        bottom = maxOf(bottom, y + 1)
    }
    if (points < 8 || points * 100L < pixels) return null
    val pad = ceil(maxOf(right - left, bottom - top) * .16).toInt()
    left = (left - pad).coerceAtLeast(0)
    right = (right + pad).coerceAtMost(width)
    top = (top - pad).coerceAtLeast(0)
    bottom = (bottom + pad).coerceAtMost(height)
    if ((right - left).toLong() * (bottom - top) * 4 >= pixels * 3L) return null
    return LookCrop(left.toDouble() / width, top.toDouble() / height, right.toDouble() / width, bottom.toDouble() / height)
}

data class LookGrid(val columns: Int, val rows: Int, val cellHeight: Int) {
    val cellWidth get() = SHEET_WIDTH / columns
    val capacity get() = columns * rows
    val label get() = "${columns}x$rows"
}

/** 宫格里放哪几帧：最多四十八格，再长就从头到尾均匀地挑。 */
fun cellFrames(count: Int): List<Int> = minOf(count, MAX_CELLS).let { cells -> List(cells) { it * count / cells } }

/** 每张大图装哪几帧。最后一张只放剩下的，单张模式每次放一帧。 */
fun LookGrid?.frameGroups(count: Int): List<IntRange> {
    val step = this?.capacity ?: 1
    return (0 until count step step).map { first -> first until minOf(first + step, count) }
}

/** 先试大格子。特别细长的画面即使排四列也放不下时，左右留边，保住原比例和全部帧。 */
fun lookGrid(width: Int, height: Int, count: Int): LookGrid {
    require(width > 0 && height > 0 && count in 0..MAX_CELLS)
    for (columns in 2..4) {
        val scaledHeight = (SHEET_WIDTH / columns).toLong() * height
        val rows = (MAX_SHEET_HEIGHT.toLong() * width / scaledHeight).coerceAtMost(6).toInt()
        if (rows > 0 && columns * rows * MAX_SHEETS >= count) {
            // 极宽的画面上下留边，格子至少能放下左上角的秒数。
            val cellHeight = (scaledHeight.toDouble() / width).roundToInt().coerceIn(34, MAX_SHEET_HEIGHT / rows)
            return LookGrid(columns, rows, cellHeight)
        }
    }
    val rows = maxOf(1, (count + 4 * MAX_SHEETS - 1) / (4 * MAX_SHEETS))
    return LookGrid(4, rows, MAX_SHEET_HEIGHT / rows)
}
