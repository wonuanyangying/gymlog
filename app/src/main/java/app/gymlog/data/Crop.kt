package app.gymlog.data

import kotlin.math.min

/** 头像裁图片上的哪一块。left、top 是左上角，都按图片的像素算；zoom 为 1 时正好装下短的那条边。 */
data class Crop(
    val width: Int, val height: Int, val zoom: Float = 1f,
    val left: Float = (width - min(width, height)) / 2f, val top: Float = (height - min(width, height)) / 2f,
) {
    val side: Float get() = min(width, height) / zoom

    /**
     * 在边长 box 的方框里动了一下：以 (x, y) 为中心放大 by 倍，再拖动 (dx, dy)。
     * 手指底下的那一点始终跟着手指走；拖到图片边上就停，方框里不会露出空白。
     */
    fun moved(box: Float, x: Float, y: Float, dx: Float, dy: Float, by: Float): Crop {
        val next = copy(zoom = (zoom * by).coerceIn(1f, MAX_ZOOM))
        return next.copy(
            left = (left + x / box * side - (x + dx) / box * next.side).coerceIn(0f, width - next.side),
            top = (top + y / box * side - (y + dy) / box * next.side).coerceIn(0f, height - next.side),
        )
    }

    private companion object {
        const val MAX_ZOOM = 6f
    }
}
