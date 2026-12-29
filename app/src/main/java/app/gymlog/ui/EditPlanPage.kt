package app.gymlog.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.gymlog.data.*
import java.time.LocalDate
import kotlin.math.abs
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 编辑整周：哪天练、哪天休息、复制和对调。 */
@Composable
fun EditPlanPage(store: Store, today: LocalDate, nav: Nav) = SubPage("编辑计划", nav::back) {
    val plan = store.data.plan
    fun edit(change: (Plan) -> Plan) = store.editPlanIn(today, change)
    var target by remember { mutableStateOf<Target?>(null) }
    var replacing by remember { mutableStateOf<Target?>(null) }
    var resting by remember { mutableStateOf<PlanDay?>(null) }

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Margin).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Block {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                NameField("计划名", plan.planName) { name -> edit { it.copy(planName = name) } }
                StartDate(plan.cycleStart?.let(LocalDate::parse), today) { date -> edit { it.copy(cycleStart = date.toString()) } }
                SavedNumber("周数", "周", plan.cycleWeeks.toDouble(), 1.0, 1..52) { weeks -> edit { it.copy(cycleWeeks = weeks.toInt()) } }
                Hint(store.data.weekText(today))
            }
        }
        Block(padding = PaddingValues(start = Inset, end = 6.dp, top = 6.dp, bottom = 6.dp)) {
            WEEK_ORDER.forEachIndexed { i, weekday ->
                if (i > 0) Line(Modifier.padding(end = 10.dp))
                val day = plan.dayOn(weekday)
                if (day == null) RestRow(weekday) { edit { it.newDay(weekday) }; nav.open(Page.EditDay(weekday)) }
                else DayRow(
                    day, onOpen = { nav.open(Page.EditDay(weekday)) }, onCopy = { target = Target(day, null) }, onSwap = { target = Target(day, null, swap = true) },
                    onRest = { if (day.exercises.isEmpty()) edit { it.withoutDay(weekday) } else resting = day },
                )
            }
        }
        Hint("改了马上生效。改乱了也不怕，计划页最下面能撤销今天的修改。", Modifier.padding(horizontal = 8.dp))
    }

    target?.let { t ->
        val name = WEEKDAY_NAMES[t.day.weekday]
        Sheet(if (t.swap) "${name}和哪天对调" else "把${name}复制到", { target = null }) { close ->
            Column {
                WEEK_ORDER.filter { it != t.day.weekday }.forEachIndexed { i, to ->
                    if (i > 0) Line()
                    val there = plan.dayOn(to)
                    TargetRow(to, there, if (t.swap) "和${WEEKDAY_NAMES[to]}对调" else "复制到${WEEKDAY_NAMES[to]}") {
                        close()
                        when {
                            t.swap -> edit { it.swapDays(t.day.weekday, to) }
                            there == null -> edit { it.copyDay(t.day.weekday, to) }
                            else -> replacing = Target(t.day, there)
                        }
                    }
                }
            }
        }
    }
    replacing?.let { (from, there) ->
        val to = WEEKDAY_NAMES[there!!.weekday]
        Confirm("替换${to}？", "${to}的「${there.name}」会换成${WEEKDAY_NAMES[from.weekday]}的「${from.name}」。", "替换", { replacing = null }) {
            replacing = null
            edit { it.copyDay(from.weekday, there.weekday) }
        }
    }
    resting?.let { day ->
        val name = WEEKDAY_NAMES[day.weekday]
        Confirm("${name}改成休息？", "「${day.name}」的 ${day.exercises.size} 个动作会从计划里去掉，训练记录还在。", "改成休息", { resting = null }) {
            resting = null
            edit { it.withoutDay(day.weekday) }
        }
    }
}

/** 正要复制或对调的一天。there 是会被替换掉的内容。 */
private data class Target(val day: PlanDay, val there: PlanDay?, val swap: Boolean = false)

@Composable
private fun StartDate(start: LocalDate?, today: LocalDate, onChange: (LocalDate) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Hint("开始日期")
    if (start == null) {
        Link("从今天开始") { onChange(today) }
        return@Column
    }
    val year = if (start.year == today.year) "" else "${start.year}年"
    Text("$year${start.monthDay()}  ${start.weekdayName()}", style = Type.heading)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(-7L to "−1 周", -1L to "−1 天", 1L to "+1 天", 7L to "+1 周").forEach { (days, label) ->
            val description = "开始日期往${if (days < 0) "前" else "后"} ${if (abs(days) == 7L) "1 周" else "1 天"}"
            Button(
                { onChange(start.plusDays(days)) }, Modifier.weight(1f).semantics { contentDescription = description },
                cornerRadius = 12.dp, minHeight = 46.dp, insideMargin = PaddingValues(0.dp),
            ) { Text(label, style = Type.item, color = MiuixTheme.colorScheme.onSecondaryVariant) }
        }
    }
}

@Composable
private fun DayRow(day: PlanDay, onOpen: () -> Unit, onCopy: () -> Unit, onSwap: () -> Unit, onRest: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val name = WEEKDAY_NAMES[day.weekday]
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).heightIn(min = 64.dp).clip(FieldShape).clickable(onClickLabel = "编辑$name", onClick = onOpen).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WeekdayLabel(day.weekday)
            Column(Modifier.weight(1f)) {
                Text(day.name, style = Type.item)
                if (day.exercises.isEmpty()) Warn("还没加动作")
                else {
                    Hint("约 ${day.estimatedMinutes()} 分钟，${day.exercises.size} 个动作" + if (day.optional) "，可练可不练" else "")
                    day.offText()?.let { Warn(it) }
                }
            }
        }
        Box {
            IconButton({ menu = true }, minWidth = 48.dp, minHeight = 48.dp) {
                Icon(Icons.Filled.MoreVert, "${name}更多", tint = MiuixTheme.colorScheme.onSurfaceSecondary)
            }
            val actions = listOf("复制到哪天" to onCopy, "和哪天对调" to onSwap, "改成休息" to onRest)
            Menu(menu, actions.map { it.first }, -1, { menu = false }) { actions[it].second() }
        }
    }
}

@Composable
private fun RestRow(weekday: Int, onAdd: () -> Unit) = Row(Modifier.heightIn(min = 64.dp).padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    WeekdayLabel(weekday)
    Text("休息", Modifier.weight(1f), style = Type.body, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    Link("加训练", Modifier.semantics { contentDescription = "${WEEKDAY_NAMES[weekday]}加训练" }, onAdd)
}

@Composable
private fun TargetRow(weekday: Int, day: PlanDay?, description: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable(onClick = onClick).semantics { contentDescription = description }.padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    WeekdayLabel(weekday)
    Text(day?.name ?: "休息", Modifier.weight(1f), style = Type.body, color = if (day == null) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.onSurface)
}

@Composable
private fun WeekdayLabel(weekday: Int) = Text(WEEKDAY_NAMES[weekday], Modifier.widthIn(min = 52.dp).padding(end = 12.dp), style = Type.item)

/** 名字输入框，改了就存。清空时还原成原来的名字，免得计划里留下没名字的东西。 */
@Composable
internal fun NameField(label: String, saved: String, onSave: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    val opened = remember { saved }
    var text by remember { mutableStateOf(saved) }
    Hint(label)
    TextBox(label, text) { text = it; onSave(it.trim().ifEmpty { opened }) }
    if (text.isBlank()) Warn("没写名字，先还叫「$saved」。")
}

@Composable
internal fun Warn(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = Type.small, color = MiuixTheme.colorScheme.onTertiaryContainer)

/** 太长或者太空时的提醒，差不多就返回 null。 */
internal fun PlanDay.offText(): String? {
    val off = offBy()
    return when {
        off > 0 -> "比 $MAX_MINUTES 分钟多 $off 分钟"
        off < 0 -> "还空 ${-off} 分钟"
        else -> null
    }
}

// ---------- 整次编辑能一起撤销 ----------

/** 改计划，同时留着今天第一次改以前的样子：同一天里分几次改，也能一起撤销。改回原样就当没改过。 */
internal fun Store.editPlanIn(today: LocalDate, change: (Plan) -> Plan) {
    val start = data.beforeEdit.takeIf { data.editedOn == today.toString() } ?: run {
        // 撤销回这一份时，单独改过的加重幅度也要在
        update { it.mergeIncrements() }
        data.plan
    }
    editPlan(today, change)
    update { if (it.plan == start) it.copy(beforeEdit = null, editedOn = null) else it.copy(beforeEdit = start, editedOn = today.toString()) }
}
