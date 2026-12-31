package app.gymlog.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.gymlog.data.*
import java.time.LocalDate
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text

@Composable
fun PlanScreen(store: Store, today: LocalDate, padding: PaddingValues, nav: Nav) {
    val data = store.data
    val plan = data.plan
    var confirmBack by remember { mutableStateOf(false) }
    var undoing by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val edited = data.editedOn?.let { if (it == today.toString()) "今天" else it.asMonthDay() }

    LazyColumn(
        Modifier.padding(top = padding.calculateTopPadding()), list,
        contentPadding = PaddingValues(start = Margin, end = Margin, top = 6.dp, bottom = padding.calculateBottomPadding() + 20.dp + data.ballRoom()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Block(padding = PaddingValues(start = Inset, end = Inset, top = Inset, bottom = 6.dp)) {
                Text(plan.planName, style = Type.title)
                Hint(data.weekText(today))
                Row(Modifier.padding(top = 14.dp, bottom = 8.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton("编辑计划", Modifier.weight(1f)) { nav.open(Page.EditPlan) }
                    SecondaryButton("导入计划", Modifier.weight(1f).fillMaxHeight()) { nav.open(Page.Import()) }
                }
                Hint("AI 给的计划，复制整段回复就能导入。")
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Link("交给 AI 调整") { nav.open(Page.Ai()) }
                    Link("动作库") { nav.open(Page.Library) }
                }
            }
        }
        if (plan.days.isEmpty()) item { Block { Hint("计划还是空的。点“编辑计划”，挑几天加上训练。") } }
        items(plan.days, key = { it.id }) { day -> DayTable(day, nav::detail) { nav.open(Page.EditDay(day.weekday)) } }
        if (data.beforeEdit != null) item { Link("撤销${edited}的修改", Modifier.padding(horizontal = 8.dp)) { undoing = true } }
        if (data.previousPlan != null) item { Link("换回「${data.previousPlan.planName}」", Modifier.padding(horizontal = 8.dp)) { confirmBack = true } }
    }
    // 换完停在最底下的话，看不出换了没有
    val changed = { said: String -> context.toast(said); scope.launch { list.animateScrollToItem(0) } }
    if (undoing && data.beforeEdit != null) Confirm(
        "撤销${edited}的修改？", "计划回到${edited}改之前的样子，训练记录不受影响。", "撤销", { undoing = false },
    ) { undoing = false; if (store.undoEdit(today)) changed("已撤销") }
    if (confirmBack && data.previousPlan != null) Confirm(
        "换回上一个计划？", "换回「${data.previousPlan.planName}」，训练记录不受影响。现在的「${plan.planName}」会留着，还能再换回来。", "换回", { confirmBack = false },
    ) { confirmBack = false; if (store.usePlan(data.previousPlan, today, back = true)) changed("已换回「${data.previousPlan.planName}」") }
}

/** 现在是第几周；还没开始就写哪天开始。 */
internal fun AppData.weekText(today: LocalDate): String {
    val week = trainedWeek(today)
    return when {
        week != null && week > plan.cycleWeeks -> "${plan.cycleWeeks} 周已经练完"
        week != null -> "第 $week 周，共 ${plan.cycleWeeks} 周"
        plan.cycleStart != null -> "${plan.cycleStart.asMonthDay()}开始，共 ${plan.cycleWeeks} 周"
        else -> "共 ${plan.cycleWeeks} 周"
    }
}

/** 计划里的一天：星期、时长、热身和动作。 */
@Composable
private fun DayTable(day: PlanDay, openDetail: (String) -> Unit, onEdit: () -> Unit) = Block {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("${WEEKDAY_NAMES[day.weekday]}  ${day.name}", Modifier.weight(1f), style = Type.heading)
        if (day.exercises.isNotEmpty()) Hint(if (day.optional) "可练可不练" else "约 ${day.estimatedMinutes()} 分钟")
        Link("编辑", Modifier.semantics { contentDescription = "编辑${WEEKDAY_NAMES[day.weekday]}" }, onEdit)
    }
    if (day.warmUp.isNotEmpty()) {
        val names = day.warmUp.filter { !it.id.startsWith("warm-") }.ifEmpty { day.warmUp }.joinToString("、") { it.name }
        Hint("热身：$names", Modifier.padding(top = 8.dp, bottom = 8.dp))
    }
    if (day.exercises.isEmpty()) Hint("还没有动作。")
    day.exercises.forEachIndexed { i, e ->
        if (i > 0 || day.warmUp.isNotEmpty()) Line()
        // 有氧里没有示范的（户外快走这类），不放小图，也不用点进去
        val shown = !e.isCardio || demoOf(e.id, e.name) != null
        Row(
            Modifier.fillMaxWidth().heightIn(min = if (shown) 66.dp else 48.dp).then(if (shown) Modifier.clickable { openDetail(e.id) } else Modifier),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (shown) MoveThumb(ExerciseLibrary.find(e.id, e.name)?.id ?: e.id, e.name) { openDetail(e.id) }
            Column(Modifier.weight(1f)) {
                Text(e.name, style = Type.body)
                // 坡度和速度写在名字下面：都放右边的话，名字会被挤成一列
                if (e.startIncline != null) Hint(e.fullText().substringAfter("，").unbroken())
            }
            Hint(e.targetText().replace(" · ", "，"))
        }
    }
}
