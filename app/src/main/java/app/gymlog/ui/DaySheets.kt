package app.gymlog.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.gymlog.data.*
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import top.yukonga.miuix.kmp.basic.Text

/** 往后能翻到的天数：排练计划看四周足够。 */
private const val DAYS_AHEAD = 28L
/** 手快多点的那一下，都在这段时间以内。 */
private const val DOUBLE_TAP_MS = 500L

/** 今天页右上角打开的日历：每天练哪里、哪些天练过，点一天看详情、换到今天练；也能换成看补剂。 */
@Composable
fun CalendarSheet(store: Store, today: LocalDate, nav: Nav, pick: Boolean, onDismiss: () -> Unit) = Sheet("日历", onDismiss) { close ->
    val data = store.data
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val view = data.calendarView(picked)
    // 休息日点着“挑一天的内容”进来的，先选中最近的训练日，下面直接就有“今天就练这个”
    var chosen by rememberSaveable { mutableStateOf(if (pick) (1L..7L).map(today::plusDays).firstOrNull { data.dayFor(it)?.exercises.orEmpty().any { e -> !e.isCardio } } ?: today else today) }
    // 补剂只记到今天，训练能往后看几周
    val selected = if (view == null) chosen else minOf(chosen, today)
    val trained = remember(data) { data.trainedDates() }
    // 过去的只写真练了的，没练的写上计划会以为练过
    fun part(date: LocalDate) =
        if (date < today) data.doneDay(date)?.shortName().orEmpty()
        else data.dayFor(date)?.takeIf { it.exercises.isNotEmpty() }?.shortName() ?: if (date in trained) "" else "休"
    val marks = if (view != null) supplementMarks(data, view)
    else DayMarks(trained, { date, _ -> part(date) }) { date -> listOf("练过", part(date)).filter { it.isNotEmpty() }.joinToString("，") }
    CalendarFilter(data.supplements, view) { picked = it }
    MonthCalendar(
        today, marks.days, selected = selected, hue = if (view == null) LocalHues.current.training else LocalHues.current.body, last = if (view == null) today.plusDays(DAYS_AHEAD) else today, label = marks.label, spoken = marks.spoken, count = marks.count,
    ) { chosen = it }
    Line()
    // 下面这块留够最多内容时的高度：点不同的日子，上面的日历才不会跟着上下跳
    if (view == null) DayPanel(store, today, selected, nav, close, toToday = close, Modifier.heightIn(min = 212.dp))
    else {
        Hint(relative(today, selected) + "${selected.monthDay()} ${selected.weekdayName()}")
        TakenPanel(store, selected) { close(); nav.open(Page.Supplements(store.data.supplements.isEmpty())) }
    }
}

/** 某一天吃了哪几种补剂，点一下就能改。 */
@Composable
private fun TakenPanel(store: Store, date: LocalDate, manage: () -> Unit) {
    if (store.data.supplements.isEmpty()) SecondaryButton("加补剂", Modifier.fillMaxWidth(), manage)
    else {
        SupplementChips(store, date)
        Hint("亮着的是这天吃了的，点一下能改。")
    }
}

/** 在“我的”日历上看补剂时点了一天。 */
@Composable
fun TakenSheet(store: Store, date: LocalDate, nav: Nav, onDismiss: () -> Unit) = Sheet("${date.monthDay()} ${date.weekdayName()}", onDismiss) { close ->
    TakenPanel(store, date) { close(); nav.open(Page.Supplements(store.data.supplements.isEmpty())) }
}

/** 在“我的”日历上点了一天。 */
@Composable
fun DaySheet(store: Store, today: LocalDate, date: LocalDate, nav: Nav, onDismiss: () -> Unit) {
    // 等面板收完再切到“今天”：标签页一换，这个面板会跟着旧页面一下子消失
    var toToday by remember { mutableStateOf(false) }
    Sheet("${date.monthDay()} ${date.weekdayName()}", { onDismiss(); if (toToday) nav.home(Nav.TODAY) }) { close ->
        DayPanel(store, today, date, nav, close, toToday = { toToday = true; close() }, showDate = false)
    }
}

/** 某一天的情况和能做的事：过去的能打卡、补记录、今天补练；以后的能换到今天练。toToday 收起面板并回到今天页。 */
@Composable
private fun DayPanel(
    store: Store, today: LocalDate, date: LocalDate, nav: Nav, close: () -> Unit, toToday: () -> Unit, modifier: Modifier = Modifier, showDate: Boolean = true,
) = Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val context = LocalContext.current
    val data = store.data
    val recorded = data.hasRecord(date)
    val marked = date.toString() in data.marks
    val day = data.dayFor(date)?.let { data.effectiveDay(date, it) }?.takeIf { it.exercises.isNotEmpty() }
    val summary = remember(data, date) { data.summary(date, System.currentTimeMillis()) }
    val time = if (summary.seconds >= 60) "计了 ${formatDuration(summary.seconds)}。" else ""
    val content = day?.let { "约 ${it.estimatedMinutes()} 分钟：${it.exercises.joinToString("、") { e -> e.name }}" }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (showDate) Hint(relative(today, date) + "${date.monthDay()} ${date.weekdayName()}")
        Text(
            when {
                date >= today -> day?.name ?: if (marked || recorded) "今天练过了" else "休息日"
                recorded -> "练了${data.doneDays(date).joinToString("、") { it.name }}"
                marked -> "练过，没记动作"
                else -> "没有打卡"
            },
            style = Type.title,
        )
        when {
            recorded -> Hint(summary.text())
            date < today && marked -> Hint(time + "想起来做了什么，可以再补上。")
            date < today -> Hint(time + data.plannedDay(date)?.let { "本来安排：${it.name}。" }.orEmpty() + "练过的话补上，累计天数会跟着变。")
            marked -> Hint("已打卡，没记动作。" + content.orEmpty())
            else -> Hint(content ?: "好好休息，让肌肉恢复。")
        }
    }
    // 打卡和取消在同一个位置，手快多点的一下不能刚打上又取消
    var changedAt by remember(date) { mutableLongStateOf(0L) }
    val mark = { on: Boolean ->
        val now = SystemClock.uptimeMillis()
        if (now - changedAt > DOUBLE_TAP_MS) { changedAt = now; store.update { it.withMark(date, on) } }
    }
    /** 今天改练这一天的内容。 */
    fun trainNow(day: PlanDay) {
        if (data.hasRecord(today)) context.toast("前面做的都留着。想换回去，在日历里点今天。")
        store.chooseDay(today, day.id)
        toToday()
    }
    /** 只走了跑步机、只打了卡的，没有哪个部位可看。 */
    @Composable
    fun WorkedButton() {
        if (summary.sets > 0) SecondaryButton(if (date == today) "看今天练了哪里" else "看这天练了哪里", Modifier.fillMaxWidth()) { close(); nav.open(Page.Worked(date)) }
    }
    // 和今天本来就是同一份内容的，换过来等于没换
    val another = day?.takeIf { it.id != data.dayFor(today)?.id }
    when {
        date > today -> if (another != null) PrimaryButton("今天就练这个") { trainNow(another) }
        date == today -> {
            store.backToPlan(today)?.let { (label, undo) -> SecondaryButton(label, Modifier.fillMaxWidth()) { undo(); close() } }
            if (!recorded) SecondaryButton(if (marked) "取消今天的打卡" else "只打卡，不记动作", Modifier.fillMaxWidth()) { mark(!marked) }
            WorkedButton()
            if (nav.tab != Nav.TODAY) PrimaryButton("去今天的训练", onClick = toToday)
        }
        recorded -> {
            PrimaryButton("看记录，或者改") { close(); nav.open(Page.Past(date)) }
            WorkedButton()
        }
        else -> {
            if (marked) SecondaryButton("取消打卡", Modifier.fillMaxWidth()) { mark(false) }
            else PrimaryButton("打卡，这天练了") { mark(true) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("补记动作和重量", Modifier.weight(1f)) { close(); nav.open(Page.Past(date)) }
                // 漏了哪天，最常见的就是第二天补上
                if (another != null && !marked) SecondaryButton("今天补练这个", Modifier.weight(1f)) { trainNow(another) }
            }
        }
    }
}

internal fun relative(today: LocalDate, date: LocalDate) = when (ChronoUnit.DAYS.between(today, date)) {
    0L -> "今天，"
    1L -> "明天，"
    -1L -> "昨天，"
    else -> ""
}
