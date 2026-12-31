package app.gymlog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gymlog.data.*
import java.time.LocalDate
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 列表默认只露出这么多条，其余收起来，底下的设置才好找。 */
private const val SHORT_LIST = 6

@Composable
fun MeScreen(
    users: Users, store: Store, today: LocalDate, padding: PaddingValues, nav: Nav, editBody: (Body) -> Unit, onImported: (Imported) -> Unit,
    switchTo: (Int) -> Unit,
) {
    val data = store.data
    val trained = remember(data) { data.trainedDates() }
    Column(
        Modifier.padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState())
            .padding(horizontal = Margin).padding(top = 6.dp, bottom = padding.calculateBottomPadding() + 20.dp + data.ballRoom()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ProfileCard(users, nav, switchTo)
        TotalCard(data, today, trained, { nav.open(Page.Advices) }.takeIf { LocalCoach.current != null || data.advices().isNotEmpty() }) { nav.open(Page.Report()) }
        CalendarCard(store, today, trained, nav)
        WorkedCard(data, today)
        BodyCard(data, editBody, { nav.open(Page.BodyLog(it)) }, { nav.open(Page.BodyTests) }) { nav.open(Page.BodyTest(it)) }
        TimeCard(store, today)
        RecordCard(data) { nav.detail(it, records = true) }
        LookCard(store)
        SettingsCard(store)
        DataCard(store, today, users.who, onImported)
    }
}

// ---------- 日历 ----------

/** 日历：看哪天练了，或者哪天吃了哪种补剂。点一天看详情；要补好几天的，点右下角的按钮再挨个点。 */
@Composable
private fun CalendarCard(store: Store, today: LocalDate, trained: Set<LocalDate>, nav: Nav) = Block {
    val data = store.data
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val view = data.calendarView(picked)
    var opened by remember { mutableStateOf<LocalDate?>(null) }
    // 离开这一页、换一样看，补记就结束，不然下次想点开看，会不小心改掉
    var marking by remember(view) { mutableStateOf(false) }
    val marks = if (view == null) DayMarks(trained) { "练过" } else supplementMarks(data, view)

    CalendarFilter(data.supplements, view) { picked = it }
    // 只有这一个日历，切换着看时才会停在同一个月
    MonthCalendar(today, marks.days, Modifier.padding(top = 6.dp), hue = if (view == null) LocalHues.current.training else LocalHues.current.body, label = marks.label, spoken = marks.spoken, count = marks.count) { date ->
        when {
            // 记过动作的日子不能一点就取消，点开看
            !marking || (view == null && data.hasRecord(date)) -> opened = date
            view == null -> store.update { it.withMark(date, date.toString() !in it.marks) }
            else -> store.update { it.withTaken(date, view, date !in marks.days) }
        }
    }
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Hint(
            when {
                view == null -> if (marking) "练过哪天就点哪天，再点一下取消。" else "实心圆是练过的日子。点一天能打卡，也能看记录。"
                data.supplements.isEmpty() -> "还没有补剂，先加一种。"
                view == ALL_SUPPLEMENTS -> "圆下面的字是那天吃了哪几种。点一天能看全名，也能改。"
                marking -> "哪天吃了就点哪天，再点一下取消。"
                else -> "实心圆是吃了${data.supplements.first { it.id == view }.name}的日子，所有月份加起来 ${marks.days.size} 天。"
            },
            Modifier.weight(1f),
        )
        when {
            marking -> PrimaryButton("好了", Modifier.width(84.dp)) { marking = false }
            view == ALL_SUPPLEMENTS -> SecondaryButton(if (data.supplements.isEmpty()) "加补剂" else "管理") { nav.open(Page.Supplements(store.data.supplements.isEmpty())) }
            else -> SecondaryButton(if (view == null) "补打卡" else "补以前的") { marking = true }
        }
    }
    opened?.let { if (view == null) DaySheet(store, today, it, nav) { opened = null } else TakenSheet(store, it, nav) { opened = null } }
}

// ---------- 累计 ----------

/** [openAdvice] 为空就不列出来：没配置自己的机器，以前也没出过。 */
@Composable
private fun TotalCard(data: AppData, today: LocalDate, trained: Set<LocalDate>, openAdvice: (() -> Unit)?, openReport: () -> Unit) = Block {
    val week = trained.count { it >= today.monday() && it <= today }
    val weekSeconds = data.durations.filterKeys { it >= today.monday().toString() && it <= today.toString() }.values.sum()
    Text("已经练了", style = Type.body)
    Row {
        Text(dayCount(data.totalDays()), Modifier.alignByBaseline(), style = Type.hero.copy(fontSize = 64.sp))
        Text(" 天", Modifier.alignByBaseline(), style = Type.heading)
    }
    Hint("这周 $week 天" + if (weekSeconds > 0) "，共 ${formatDuration(weekSeconds)}" else "")
    if (trained.isNotEmpty()) {
        Line(Modifier.padding(vertical = 14.dp))
        WeekBars(today, trained)
    }
    Line(Modifier.padding(top = 8.dp))
    if (openAdvice == null) Link("看月报、年报", Modifier.fillMaxWidth(), openReport)
    else FlowRow(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        Link("看月报、年报", onClick = openReport)
        Link("AI 健身报告", onClick = openAdvice)
    }
}

/** 最近 8 周每周练了几天，最右边是这周。 */
@Composable
private fun WeekBars(today: LocalDate, trained: Set<LocalDate>) {
    val colors = MiuixTheme.colorScheme
    val weeks = (7L downTo 0L).map { today.monday().minusWeeks(it) }
    val counts = weeks.map { week -> trained.count { it.monday() == week && it <= today } }
    Hint("最近 8 周，每周练了几天", Modifier.padding(bottom = 10.dp))
    Column(Modifier.clearAndSetSemantics { contentDescription = "最近 8 周每周练的天数：${counts.joinToString("、")}，最后一个是这周" }) {
        Row(verticalAlignment = Alignment.Bottom) {
            counts.forEachIndexed { i, count ->
                val current = i == counts.lastIndex
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("$count", style = Type.small, color = if (current) colors.onTertiaryContainer else colors.onSurfaceVariantSummary)
                    Box(
                        Modifier.size(18.dp, if (count == 0) 3.dp else (count * 8).dp)
                            .background(if (count == 0) colors.outline else if (current) LocalHues.current.training.fill else colors.onSurfaceVariantActions, RoundedCornerShape(3.dp)),
                    )
                }
            }
        }
        Row(Modifier.padding(top = 6.dp)) {
            Hint("${weeks.first().monthDay()}起", Modifier.weight(1f))
            Hint("这周")
        }
    }
}

// ---------- 锻炼时间和动作记录 ----------

@Composable
private fun TimeCard(store: Store, today: LocalDate) = LongSection("锻炼时间", store.data.durations.size, SHORT_LIST, "天") { shown ->
    val durations = store.data.durations
    var editing by remember { mutableStateOf<String?>(null) }
    if (durations.isEmpty()) Hint("在“今天”底部点开始和停止，每天练了多久会记在这里。")
    durations.entries.sortedByDescending { it.key }.take(shown).forEach { (date, seconds) ->
        Line()
        // 还在走的这时改，会把正在计的弄丢；停了再改
        val counting = store.data.timer?.date == date
        Row(
            Modifier.fillMaxWidth().clickable(enabled = !counting, onClickLabel = "修改时长") { editing = date }.heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val day = LocalDate.parse(date)
            Text("${day.monthDay()} ${day.weekdayName()}", Modifier.weight(1f), style = Type.body)
            if (counting) Hint("正在计时") else Text(formatDuration(seconds), style = Type.item)
        }
    }

    editing?.let { date ->
        MinutesSheet("${date.asMonthDay()}练了多久", "", ((durations[date] ?: 0) / 60).toInt(), "删掉这条", { editing = null }) { minutes ->
            store.update { it.withDuration(date, minutes, today) }
        }
    }
}

@Composable
private fun RecordCard(data: AppData, openDetail: (String) -> Unit) {
    val records = remember(data.sessions) {
        data.sessions.asReversed().flatMap { it.items }.filter { !it.isCardio && it.doneCount > 0 }.distinctBy { it.exerciseId }
            .map { it to data.best(it.exerciseId)!!.text() }
    }
    LongSection("动作记录", records.size, SHORT_LIST, "个动作") { shown ->
        if (records.isEmpty()) Hint("力量动作打过卡以后，会出现在这里。")
        records.take(shown).forEach { (log, best) ->
            Line()
            Column(Modifier.fillMaxWidth().clickable(onClickLabel = "看这个动作的记录") { openDetail(log.exerciseId) }.padding(vertical = 10.dp)) {
                Text(log.name, style = Type.item)
                Hint("上次 ${log.summary()}".unbroken())
                Text("最好 $best".unbroken(), style = Type.small, color = MiuixTheme.colorScheme.onSurface)
            }
        }
    }
}

/** 最好的一组，写法和 summary() 一致，例如“每只 12 kg × 10 次”。 */
private fun Best.text(): String = log.copy(sets = listOf(set)).summary()
