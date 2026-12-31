package app.gymlog.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gymlog.data.WEEKDAY_NAMES
import app.gymlog.data.weekdayIndex
import java.time.LocalDate
import java.time.YearMonth
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 月历，一行从周日到周六。[marked] 是实心圆，读屏时念 [spoken]；今天有描边，选中的那天有浅色底。
 * [label] 是写在日期下面的小字，例如“胸肩”，fit 是一格里最多放得下几个字。[last] 是最晚能点的日子。[count] 是写在月份下面的，例如“练了 9 天”。
 */
@Composable
fun MonthCalendar(
    today: LocalDate, marked: Set<LocalDate>, modifier: Modifier = Modifier, selected: LocalDate? = null, hue: Hue = LocalHues.current.training, last: LocalDate = today,
    label: ((date: LocalDate, fit: Int) -> String)? = null, spoken: (LocalDate) -> String = { "练过" }, count: ((Int) -> String)? = null, onPick: (LocalDate) -> Unit,
) = Column(modifier) {
    // 补完卡回来还停在刚才那个月；第二天再打开回到今天这个月，要套 key，光写 rememberSaveable(today) 管不到切走再回来
    var picked by key(today) { rememberSaveable { mutableStateOf(YearMonth.from(selected ?: today)) } }
    // 从看训练换成看补剂时，正停在下个月的话要退回来，不然整月都是灰的
    val month = minOf(picked, YearMonth.from(last))
    val colors = MiuixTheme.colorScheme
    val canGoOn = month < YearMonth.from(last)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("${month.year}年${month.monthValue}月", style = Type.heading)
            count?.let { Hint(it(marked.count { day -> YearMonth.from(day) == month })) }
        }
        IconButton({ picked = month.minusMonths(1) }, minWidth = 48.dp, minHeight = 48.dp) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "上个月", tint = colors.onSurface)
        }
        IconButton({ picked = month.plusMonths(1) }, enabled = canGoOn, minWidth = 48.dp, minHeight = 48.dp) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "下个月", tint = if (canGoOn) colors.onSurface else colors.outline)
        }
    }
    Row(Modifier.padding(bottom = 4.dp).clearAndSetSemantics {}) {
        WEEKDAY_NAMES.forEach {
            Text(it.drop(1), Modifier.weight(1f), style = Type.small, color = colors.onSurfaceVariantSummary, textAlign = TextAlign.Center)
        }
    }
    // 不管这个月占几行，都按五行的高度排：换月份、点不同的日子，日历不能在手指底下挪来挪去。占六行的月份排紧一点
    val circle = if (label != null) 32.dp else 38.dp
    val small = with(LocalDensity.current) { if (label != null) (Type.tiny.fontSize * TINY_LINE).toDp() else 0.dp }
    val rowHeight = maxOf(circle + small + 6.dp, 50.dp)
    BoxWithConstraints(Modifier.height(rowHeight * 5)) {
        // 每格两边留一点空，挨着的两天才不会连成一串
        val fit = with(LocalDensity.current) { ((maxWidth / 7 - 4.dp) / Type.tiny.fontSize.toDp()).toInt() }
        AnimatedContent(
            month, label = "month",
            transitionSpec = {
                val side = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(240)) { it / 4 * side } + fadeIn(tween(240))) togetherWith (slideOutHorizontally(tween(180)) { -it / 4 * side } + fadeOut(tween(120)))
            },
        ) { shown ->
            val cells = List(shown.atDay(1).weekdayIndex()) { null } + (1..shown.lengthOfMonth()).map { shown.atDay(it) }
            val weeks = cells.chunked(7)
            val each = minOf(rowHeight, rowHeight * 5 / weeks.size)
            Column(Modifier.fillMaxWidth()) {
                weeks.forEach { week ->
                    Row(Modifier.height(each)) {
                        repeat(7) { i ->
                            val date = week.getOrNull(i)
                            if (date == null) Box(Modifier.weight(1f))
                            else DayCell(
                                date, if (date in marked) spoken(date) else null, date == today, date == selected, date <= last, label?.invoke(date, fit), hue,
                                minOf(circle, each - small - 2.dp), Modifier.weight(1f).fillMaxHeight(),
                            ) { onPick(date) }
                        }
                    }
                }
            }
        }
    }
}

/** 小字的行高，和 Type.tiny 一致。 */
private const val TINY_LINE = 1.35f

/** 整格都能点，圆只是画出来的样子。done 不为空就是实心圆，读屏念它，不念小字；label 为空表示这个日历不写小字。 */
@Composable
private fun DayCell(
    date: LocalDate, done: String?, isToday: Boolean, selected: Boolean, enabled: Boolean, label: String?, hue: Hue, circle: Dp, modifier: Modifier, onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val description = listOfNotNull(date.monthDay(), "今天".takeIf { isToday }, done ?: label?.ifEmpty { null }, "已选中".takeIf { selected }).joinToString("，")
    Column(
        modifier.clip(FieldShape).then(if (selected) Modifier.background(hue.soft) else Modifier)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(circle).then(
                when {
                    done != null -> Modifier.background(hue.fill, CircleShape)
                    isToday -> Modifier.border(1.5.dp, hue.fill, CircleShape)
                    else -> Modifier
                },
            ).clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "${date.dayOfMonth}", style = Type.body, maxLines = 1,
                color = if (done != null) hue.on else if (enabled) colors.onSurface else colors.onSurfaceVariantActions,
            )
        }
        if (label != null) Text(
            label, Modifier.clearAndSetSemantics {}, style = Type.tiny, maxLines = 1,
            color = if (label == "休") colors.onSurfaceVariantActions else colors.onSurfaceVariantSummary,
        )
    }
}
