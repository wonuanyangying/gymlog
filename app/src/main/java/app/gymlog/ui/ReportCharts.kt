package app.gymlog.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.gymlog.data.*
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.ceil
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ReportDays(report: Report, today: LocalDate) = Block {
    val months = remember(report, today) { report.calendarMonths(today) }
    val trained = remember(report) { report.trained.toSet() }
    val hue = LocalHues.current.training
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("练了哪几天", style = Type.heading)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (months.size == 1 && report.period.month == null) Hint("${months.first().monthValue} 月")
            Dot(hue.fill); Hint("锻炼")
            if (months.size > 1) { Dot(hue.soft); Hint("休息") }
        }
    }
    Spacer(Modifier.height(10.dp))
    if (months.size == 1) MonthDays(months.first(), trained, report.from, report.to)
    else months.forEach { YearRow(it, trained, report.from, report.to) }
    val kinds = listOfNotNull(
        "力量 ${report.strengthDays} 天".takeIf { report.strengthDays > 0 },
        "有氧 ${report.cardioDays} 天".takeIf { report.cardioDays > 0 },
    )
    val frequency = report.frequency
    val unmapped = if (report.worked.hasMappedParts) emptyList() else report.worked.notes(listDates = false, bodyShown = false)
    if (frequency.isNotEmpty() || kinds.isNotEmpty() || unmapped.isNotEmpty()) {
        Line(Modifier.padding(vertical = 10.dp))
        if (frequency.isNotEmpty()) Text(frequency, style = Type.body)
        if (kinds.isNotEmpty()) Text(kinds.joinToString("　·　"), style = Type.body, color = hue.onSoft)
        unmapped.forEach { Hint(it) }
    }
}

@Composable
internal fun Dot(color: Color) = Spacer(Modifier.size(8.dp).background(color, CircleShape))

@Composable
private fun MonthDays(month: YearMonth, trained: Set<LocalDate>, from: LocalDate, to: LocalDate) {
    val hue = LocalHues.current.training
    val colors = MiuixTheme.colorScheme
    Row(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
        "日一二三四五六".forEach { Text(it.toString(), Modifier.weight(1f), style = Type.small, textAlign = TextAlign.Center, color = colors.onSurfaceVariantSummary) }
    }
    val first = month.atDay(1)
    val offset = first.weekdayIndex()
    val weeks = (offset + month.lengthOfMonth() + 6) / 7
    repeat(weeks) { week ->
        val dates = List(7) { first.plusDays((week * 7 + it - offset).toLong()).takeIf { d -> YearMonth.from(d) == month } }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp).drawBehind {
            val cell = size.width / 7
            val diameter = minOf(size.height, cell - 2.dp.toPx())
            var col = 0
            while (col < 7) {
                val start = col++
                if (dates[start] !in trained) continue
                while (col < 7 && dates[col] in trained) col++
                val left = (start + .5f) * cell - diameter / 2
                drawRoundRect(hue.fill, Offset(left, (size.height - diameter) / 2),
                    Size((col - 1 - start) * cell + diameter, diameter), CornerRadius(diameter / 2))
            }
        }, verticalAlignment = Alignment.CenterVertically) {
            dates.forEach { day ->
                if (day == null) Spacer(Modifier.weight(1f)) else {
                    val on = day in trained
                    val state = when { on -> "锻炼"; day < from -> "还没开始练"; day > to -> "尚未统计"; else -> "休息" }
                    Box(Modifier.weight(1f).heightIn(min = 34.dp).clearAndSetSemantics { contentDescription = "${day.monthDay()}，${day.weekdayName()}，$state" }, contentAlignment = Alignment.Center) {
                        Text("${day.dayOfMonth}", style = Type.body, color = when {
                            on -> hue.on
                            day !in from..to -> colors.onSurfaceVariantActions
                            else -> colors.onSurface
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun YearRow(month: YearMonth, trained: Set<LocalDate>, from: LocalDate, to: LocalDate) {
    val hue = LocalHues.current.training
    val outside = MiuixTheme.colorScheme.dividerLine
    val rest = lerp(hue.soft, hue.fill, .10f)
    val days = (1..month.lengthOfMonth()).map(month::atDay)
    val on = days.filter(trained::contains)
    val scale = LocalDensity.current.fontScale
    Row(Modifier.fillMaxWidth().clearAndSetSemantics {
        contentDescription = "${month.monthValue} 月练了 ${on.size} 天" + if (on.isEmpty()) "" else on.joinToString("、", "，") { "${it.dayOfMonth}日" }
    }, verticalAlignment = Alignment.CenterVertically) {
        Text("${month.monthValue}月", Modifier.width(30.dp * scale), style = Type.tiny)
        Canvas(Modifier.weight(1f).height(17.dp)) {
            val step = size.width / 31
            days.forEachIndexed { i, day ->
                drawCircle(when { day in trained -> hue.fill; day in from..to -> rest; else -> outside },
                    minOf(3.dp.toPx(), step * .38f), Offset((i + .5f) * step, center.y))
            }
        }
        Text("${on.size} 天", Modifier.width(39.dp * scale), style = Type.small, color = hue.onSoft, textAlign = TextAlign.End)
    }
}

@Composable
internal fun ReportTimes(report: Report, timing: String?) = Section("练了多久") {
    val bars = remember(report) { report.timeBars }
    val best = report.best ?: return@Section
    val bestAt = bars.indexOf(best)
    val hue = LocalHues.current.training
    val colors = MiuixTheme.colorScheme
    val unit = report.unit
    Spacer(Modifier.height(8.dp))
    Text(best.timeLabel(unit), Modifier.centerOn((bestAt + .5f) / bars.size)
        .background(hue.soft, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp)
        .clearAndSetSemantics { contentDescription = "计时最长，${best.timeLabel(unit)}" },
        style = Type.small, color = hue.onSoft)
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth()) {
        bars.forEach { bar ->
            Box(Modifier.weight(1f).height(108.dp).clearAndSetSemantics { contentDescription = bar.timeLabel(unit) }, contentAlignment = Alignment.BottomCenter) {
                Box(Modifier.widthIn(max = 34.dp).fillMaxWidth(.7f).fillMaxHeight().background(colors.secondaryContainer, RoundedCornerShape(6.dp)), contentAlignment = Alignment.BottomCenter) {
                    if (bar.seconds > 0) Spacer(Modifier.fillMaxWidth().fillMaxHeight((bar.seconds.toDouble() / best.seconds).toFloat())
                        .background(if (bar === best) hue.fill else lerp(hue.soft, hue.fill, .30f), RoundedCornerShape(6.dp)))
                }
            }
        }
    }
    TimeAxis(bars, unit)
    Text("加起来 ${reportTime(report.seconds)}", Modifier.padding(top = 10.dp), style = Type.body)
    timing?.let { Hint(it) }
}

/** 标签尽量正对那根柱子，靠近左右边缘时才往里挪。 */
private fun Modifier.centerOn(fraction: Float) = layout { measurable, constraints ->
    val label = measurable.measure(constraints.copy(minWidth = 0))
    val width = constraints.maxWidth
    layout(width, label.height) { label.placeRelative((width * fraction - label.width / 2).roundToInt().coerceIn(0, width - label.width), 0) }
}

@Composable
private fun TimeAxis(bars: List<TimeBar>, unit: BarUnit) {
    val measure = rememberTextMeasurer()
    val style = Type.small.copy(color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    val density = LocalDensity.current
    val labels = remember(measure, style, bars, unit) { bars.map { measure.measure(it.axisLabel(unit), style) } }
    val height = with(density) { labels.maxOf { it.size.height }.toDp() }
    Canvas(Modifier.fillMaxWidth().padding(top = 4.dp).height(height)) {
        val each = size.width / bars.size
        val step = ceil((labels.maxOf { it.size.width } + 4.dp.toPx()) / each).toInt().coerceAtLeast(1)
        for (i in labels.indices step step) {
            val label = labels[i]
            val left = ((i + .5f) * each - label.size.width / 2).coerceIn(0f, (size.width - label.size.width).coerceAtLeast(0f))
            drawText(label, topLeft = Offset(left, 0f))
        }
    }
}
