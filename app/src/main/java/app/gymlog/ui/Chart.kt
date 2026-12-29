package app.gymlog.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.gymlog.data.formatNumber
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import top.yukonga.miuix.kmp.theme.MiuixTheme

data class ChartPoint(val date: LocalDate, val value: Double)

/** 点再多就挤在一起了，只画线，点在选中时才出现。 */
private const val MAX_DOTS = 20
private const val DATE_LABELS = 4
private val STEPS = listOf(0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 50.0, 100.0, 200.0, 500.0)

/** 纵轴的整数刻度：上下都留一点，变化很小时也不会显得大起大落。 */
internal fun axisTicks(low: Double, high: Double): List<Double> {
    val span = maxOf(high - low, 2.0) * 1.2
    val step = STEPS.firstOrNull { span / it <= 4 } ?: (span / 4)
    val middle = (low + high) / 2
    val from = floor((middle - span / 2) / step).coerceAtLeast(0.0)
    val to = ceil((middle + span / 2) / step)
    return (from.toInt()..to.toInt()).map { it * step }
}

/** 折线图：横轴日期，纵轴数值。按住左右滑，上面显示那天的数。点按日期从早到晚排好，至少一个。 */
@Composable
fun LineChart(points: List<ChartPoint>, unit: String, hue: Hue = LocalHues.current.training, modifier: Modifier = Modifier) {
    val colors = MiuixTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val axisStyle = Type.tiny.copy(color = colors.onSurfaceVariantSummary)
    var picked by remember(points) { mutableIntStateOf(points.lastIndex) }
    val point = points[picked.coerceIn(points.indices)]
    val first = points.first()
    val last = points.last()
    val days = ChronoUnit.DAYS.between(first.date, last.date)
    val ticks = remember(points) { axisTicks(points.minOf { it.value }, points.maxOf { it.value }) }
    val sameYear = first.date.year == last.date.year
    fun LocalDate.short() = if (sameYear) "$monthValue.$dayOfMonth" else "${year % 100}.$monthValue.$dayOfMonth"

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Figure(formatNumber(point.value), unit)
            Hint((if (sameYear) "" else "${point.date.year}年") + point.date.monthDay() + if (picked == points.lastIndex) "，最近一次" else "", Modifier.padding(start = 10.dp))
        }
        Canvas(
            Modifier.fillMaxWidth().height(172.dp)
                .semantics { contentDescription = "折线图，${first.date.monthDay()}到${last.date.monthDay()}，${trend(points, unit)}" }
                .pointerInput(points) {
                    // 上下滑还是翻页面，左右滑或点一下才是看数
                    val left = AXIS_WIDTH.toPx()
                    val right = size.width - EDGE.toPx()
                    fun pick(x: Float) {
                        val day = if (days == 0L) 0f else ((x - left) / (right - left)).coerceIn(0f, 1f) * days
                        picked = points.indices.minBy { abs(ChronoUnit.DAYS.between(first.date, points[it].date) - day) }
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                        if (drag == null) {
                            // 手指没滑远就抬起来，算点一下
                            if (currentEvent.changes.none { it.pressed || it.isConsumed }) pick(down.position.x)
                        } else {
                            pick(drag.position.x)
                            horizontalDrag(drag.id) { it.consume(); pick(it.position.x) }
                        }
                    }
                },
        ) {
            val left = AXIS_WIDTH.toPx()
            val right = size.width - EDGE.toPx()
            val dateHeight = measurer.measure("0", axisStyle).size.height
            val top = dateHeight / 2f + 2.dp.toPx()
            val bottom = size.height - dateHeight - 10.dp.toPx()
            fun x(date: LocalDate) = if (days == 0L) (left + right) / 2 else left + (right - left) * ChronoUnit.DAYS.between(first.date, date) / days
            fun y(value: Double) = bottom - (bottom - top) * ((value - ticks.first()) / (ticks.last() - ticks.first())).toFloat()

            ticks.forEach { tick ->
                val label = measurer.measure(formatNumber(tick), axisStyle)
                drawLine(colors.dividerLine, Offset(left, y(tick)), Offset(size.width, y(tick)), 1.dp.toPx())
                drawText(label, topLeft = Offset(0f, y(tick) - label.size.height / 2f))
            }
            val marks = if (days == 0L) listOf(first.date) else (0 until DATE_LABELS).map { first.date.plusDays(days * it / (DATE_LABELS - 1)) }.distinct()
            marks.forEach { date ->
                val label = measurer.measure(date.short(), axisStyle)
                drawText(label, topLeft = Offset((x(date) - label.size.width / 2f).coerceIn(left - 6.dp.toPx(), size.width - label.size.width), size.height - label.size.height))
            }

            val spots = points.map { Offset(x(it.date), y(it.value)) }
            if (spots.size > 1) {
                val line = Path().apply {
                    moveTo(spots.first().x, spots.first().y)
                    spots.drop(1).forEach { lineTo(it.x, it.y) }
                }
                val area = Path().apply {
                    addPath(line)
                    lineTo(spots.last().x, bottom)
                    lineTo(spots.first().x, bottom)
                    close()
                }
                drawPath(area, Brush.verticalGradient(listOf(hue.fill.copy(alpha = 0.20f), hue.fill.copy(alpha = 0f)), top, bottom))
                drawPath(line, hue.fill, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            if (spots.size <= MAX_DOTS) spots.forEach {
                drawCircle(colors.surfaceContainer, 4.dp.toPx(), it)
                drawCircle(hue.fill, 4.dp.toPx(), it, style = Stroke(2.dp.toPx()))
            }
            val spot = spots[picked.coerceIn(spots.indices)]
            if (picked != points.lastIndex) drawLine(colors.outline, Offset(spot.x, top), Offset(spot.x, bottom), 1.5.dp.toPx())
            drawCircle(colors.surfaceContainer, 8.dp.toPx(), spot)
            drawCircle(hue.fill, 5.5.dp.toPx(), spot)
        }
    }
}

private val AXIS_WIDTH = 38.dp
private val EDGE = 14.dp

/** 读屏用，说清楚涨了还是降了。 */
private fun trend(points: List<ChartPoint>, unit: String): String {
    val from = points.first()
    val to = points.last()
    fun text(value: Double) = "${formatNumber(value)} $unit"
    val change = when {
        points.size == 1 -> "记了一次，${text(to.value)}"
        to.value > from.value -> "从 ${text(from.value)} 涨到 ${text(to.value)}"
        to.value < from.value -> "从 ${text(from.value)} 降到 ${text(to.value)}"
        else -> "开始和最近都是 ${text(to.value)}"
    }
    return "$change，最高 ${text(points.maxOf { it.value })}，最低 ${text(points.minOf { it.value })}"
}
