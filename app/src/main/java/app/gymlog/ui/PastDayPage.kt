package app.gymlog.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.gymlog.data.*
import java.time.LocalDate
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 补打卡，或者修改过去某一天的重量、次数和组数。 */
@Composable
fun PastDayPage(store: Store, today: LocalDate, date: LocalDate, nav: Nav) = SubPage("${date.monthDay()} ${date.weekdayName()}", nav::back) {
    var editTime by remember { mutableStateOf(false) }
    // 中途换过内容、换完又没练的，打开时先给看真练了的那份。只在刚进来时做一次，之后在这一页上换的不动
    var opened by rememberSaveable(date) { mutableStateOf(false) }
    if (!opened) SideEffect { opened = true; store.showDone(date) }
    val seconds = store.data.durations[date.toString()] ?: 0
    // 不同日期的滚动位置和展开状态要分开记
    key(date) {
        DayList(
            store, date, nav, rest = null, Modifier,
            restHint = "这天本来是休息日。练过的话，点“选练了什么”，挑当时练的内容。",
        ) { day, _ -> PastHead(store, date, day, seconds) { editTime = true } }
    }
    if (editTime) PastMinutesSheet(store, date) { editTime = false }
}

/** 填以前某天练了多久。填了就是练过，天数也要算上。 */
@Composable
internal fun PastMinutesSheet(store: Store, date: LocalDate, onDismiss: () -> Unit) {
    val minutes = remember { ((store.data.durations[date.toString()] ?: 0) / 60).toInt() }
    MinutesSheet("${date.monthDay()}练了多久", "记不清就填个大概。", if (minutes > 0) minutes else SESSION_MINUTES, if (minutes > 0) "删掉时长" else "不记时长", onDismiss) { typed ->
        store.update { d -> d.withDuration(date.toString(), typed, today = null).let { if (typed > 0 && date !in it.trainedDates()) it.withMark(date, true) else it } }
    }
}

@Composable
private fun PastHead(store: Store, date: LocalDate, day: PlanDay?, seconds: Long, onTime: () -> Unit) = Block {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Hint(if (store.data.hasRecord(date)) "这天练了" else "在补这天的记录")
            Text(day?.name ?: "休息日", style = Type.title)
        }
        DayPicker(store, date, day)
    }
    // 中途换过内容的，两份都练了：打开的是一份，另一份也要找得到
    store.data.doneDays(date).filter { it.id != day?.id }.forEach { other -> Link("这天还练了${other.name}，点这里看") { store.chooseDay(date, other.id) } }
    Line(Modifier.padding(top = 14.dp, bottom = 4.dp))
    Row(
        Modifier.fillMaxWidth().clip(FieldShape).clickable(onClickLabel = "修改时长", role = Role.Button, onClick = onTime).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("练了多久", Modifier.weight(1f), style = Type.body)
        Text(if (seconds > 0) formatDuration(seconds) else "填时长", style = Type.item, color = MiuixTheme.colorScheme.onTertiaryContainer)
    }
}

/** 这天选着的内容没有记录、另一份有，就改成看有记录的那份。 */
private fun Store.showDone(date: LocalDate) {
    val done = data.doneDay(date) ?: return
    val now = data.dayFor(date)
    if (now == null || now.id == done.id || data.sessions.any { it.date == date.toString() && it.dayId == now.id && it.hasDone }) return
    update { it.copy(dayChoices = it.dayChoices - date.toString()) }
}

/** 那天练的不是计划里的内容时，换成当时练的。 */
@Composable
private fun DayPicker(store: Store, date: LocalDate, current: PlanDay?) {
    val days = store.data.plan.days
    if (days.isEmpty()) return
    var menu by remember { mutableStateOf(false) }
    val rest = store.backToRest(date)
    Box {
        SecondaryButton(if (current == null) "选练了什么" else "换内容") { menu = true }
        // 正看着的这份用当时的叫法，计划后来可能改过名字
        val names = days.map { "${(if (it.id == current?.id) current else it).name}（${WEEKDAY_NAMES[it.weekday]}）" } + listOfNotNull(rest?.let { "还是休息" })
        Menu(menu, names, days.indexOfFirst { it.id == current?.id }, { menu = false }) { i -> if (i < days.size) store.chooseDay(date, days[i].id) else rest?.invoke() }
    }
}
