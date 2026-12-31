package app.gymlog.ui

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gymlog.data.*
import app.gymlog.data.Look as ExerciseLook
import app.gymlog.system.LookWork
import app.gymlog.system.VideoProblem
import java.time.LocalDate
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 以前的报告先露这么多份。 */
private const val RECENT_ADVICES = 8

/** 发出去了就说一声 [said]，页面上看得到进度的不用说；没存上也说清楚。 */
private fun LookWork.askAdvice(context: Context, today: LocalDate, request: String = "", said: String? = null): Boolean = try {
    sendAdvice(request, today, muscles(context)).also { if (it && said != null) context.toast(said) }
} catch (e: VideoProblem) {
    context.toast(e.hint)
    false
}

/** 今天页：该出一份了。点了直接发，不用再去别的页面。 */
@Composable
internal fun AdviceNotice(store: Store, today: LocalDate, work: LookWork) {
    val context = LocalContext.current
    Notice("该出一份新的健身报告了", trailing = {
        // 手快点两下，第二下时已经在写了
        PageButton("出一份") { if (store.data.asksAdvice(today)) work.askAdvice(context, today, said = "正在写，好了告诉你") }
    }) {
        Column {
            // 点了就直接发，头一次要先说清楚带上什么、交给谁
            if (store.data.looks.none { it.kind == LookKind.ADVICE })
                Text("会带上训练、计划、身体数据和补剂，经过你自己的谷歌机器，交给谷歌的 AI 写，" + "写完就删。".whole(), style = Type.small, color = MiuixTheme.colorScheme.onTertiaryContainer)
            Link("这次不用") { store.update { it.copy(adviceSkipped = today.toString()) } }
        }
    }
}

/** 开了“每 4 周自动出一份”的，到了日子，一打开 app 就发。没联网就等下次打开，不然白白算一次没写成。 */
@Composable
internal fun AutoAdvice(store: Store, today: LocalDate, openedAt: Long) {
    val work = LocalCoach.current ?: return
    val context = LocalContext.current
    LaunchedEffect(today, openedAt) {
        if (store.data.sendsAdvice(today) && work.online) work.askAdvice(context, today, said = "该出新的健身报告了，AI 正在写，好了告诉你")
    }
}

/** 出一份新的，看以前的每一份。 */
@Composable
fun AdvicesPage(store: Store, today: LocalDate, nav: Nav) {
    val data = store.data
    val work = LocalCoach.current
    val past = remember(data.looks) { data.advices() }
    val sent = data.looks.filter { it.kind == LookKind.ADVICE }
    val busy = sent.any { it.busy }
    val scroll = rememberScrollState()
    LaunchedEffect(busy) { if (busy) scroll.scrollTo(0) }
    var deleting by remember { mutableStateOf<ExerciseLook?>(null) }
    SubPage("AI 健身报告", nav::back) {
        Column(Modifier.steadyAfter(busy).verticalScroll(scroll).padding(horizontal = Margin).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (work != null) {
                PendingLooks(store, work, sent, today) { deleting = it }
                FreshLooks(data, sent, nav)
                if (!busy) AdviceForm(store, today, work)
                AutoSwitch(data.autoAdvice) { on -> store.update { it.copy(autoAdvice = on) } }
            }
            if (past.isNotEmpty()) LongSection("以前的报告", past.size, RECENT_ADVICES, "份") { shown ->
                past.take(shown).forEach { look ->
                    Line()
                    Row(Modifier.fillMaxWidth().clip(FieldShape).clickable(onClickLabel = "看这一份") { nav.open(Page.Advice(look.id)) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Hint(look.date.lookDate(today))
                            Text(look.advice!!.headline, style = Type.item, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Chevron()
                    }
                }
            } else if (work == null) Block { Hint("还没有健身报告。") }
        }
    }
    deleting?.let { look -> ConfirmDelete(look, { deleting = null }) { deleting = null; store.removeLook(look.id) } }
}

@Composable
private fun AdviceForm(store: Store, today: LocalDate, work: LookWork) = Section("出一份新的") {
    val context = LocalContext.current
    var request by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("会带上最近 5 周每次练了什么、现在的计划、身高体重和腰围、体测的数字、吃了哪些补剂，还有上一份报告里定的目标。", style = Type.body)
        Text("想让 AI 特别看什么", style = Type.item)
        TextArea(request, { request = it.lookNote() }, "想让 AI 特别看什么", "可以不填，最多 200 字。例如：最近肩膀酸，是不是练多了", 76.dp)
        Hint("经过你自己的谷歌机器，交给谷歌的 AI 写，" + "写完就删。".whole())
        PrimaryButton("出一份新的报告") {
            if (store.data.looks.none { it.kind == LookKind.ADVICE && it.busy } && work.askAdvice(context, today, request)) request = ""
        }
    }
}

@Composable
private fun AutoSwitch(on: Boolean, onChange: (Boolean) -> Unit) = Block(Modifier.clip(RoundedCornerShape(18.dp)).toggleable(on, role = Role.Switch, onValueChange = onChange)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text("每 4 周自动出一份", style = Type.item)
            Hint("满 4 周，或者又录了新的体测，一打开 app 就自动发，带的东西和自己出的一样。写好告诉你。")
        }
        Switch(on, onChange)
    }
}

// ---------- 一份报告 ----------

@Composable
fun AdvicePage(store: Store, id: String, today: LocalDate, nav: Nav) {
    val look = rememberLast(store.data.looks.firstOrNull { it.id == id && it.advice != null })
    val advice = look?.advice
    var deleting by remember { mutableStateOf(false) }
    LaunchedEffect(id) { store.data.looks.firstOrNull { it.id == id }?.let { store.replaceLook(it, it.copy(read = true)) } }
    SubPage("AI 健身报告", nav::back) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Margin).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (look == null || advice == null) { Block { Hint("这份报告已经没有了。") }; return@Column }
            AdviceHead(LocalDate.parse(look.date), today, advice.headline)
            if (advice.changes.isNotEmpty()) Section("这段时间的变化") {
                advice.changes.forEachIndexed { i, change -> if (i > 0) Line(); ChangeRow(change) }
            }
            if (advice.good.isNotEmpty()) Section("练得好的") { advice.good.forEach { IconLine(Icons.Filled.Check, it, LocalHues.current.right) } }
            if (advice.fix.isNotEmpty()) Section("要调整的") {
                advice.fix.forEachIndexed { i, fix -> if (i > 0) Line(Modifier.padding(vertical = 14.dp)); FixRow(i + 1, fix) }
            }
            if (advice.goals.isNotEmpty()) Section("接下来 4 周的目标") {
                Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { advice.goals.forEach { GoalCard(it) } }
            }
            Points("吃的方面", advice.eat, LocalHues.current.body.fill)
            if (advice.nextTest.isNotBlank()) Section("下次体测") { Text(advice.nextTest, style = Type.body) }
            if (advice.unsure.isNotEmpty()) Section("说不准的") { advice.unsure.forEach { Text(it, style = Type.body) } }
            // 调计划的 AI 看不到这份报告，带过去的就是“要调整的”那几条；没有要调的，就不用去
            if (advice.fix.isNotEmpty()) Block {
                PrimaryButton("拿这份去调计划") { nav.open(Page.Ai(advice.planRequest())) }
                Hint("会打开“交给 AI 调整”，要调整的几条已经替你写好。计划不会自己变。", Modifier.padding(top = 10.dp))
            }
            Hint("AI 也会看错，拿不准就问教练；哪里疼先停下来，去看医生。", Modifier.padding(horizontal = 8.dp))
            Link("删除这份", Modifier.padding(horizontal = 8.dp)) { deleting = true }
        }
    }
    if (deleting) Confirm("删除这份报告？", "删了就找不回来，训练记录和体测都不动。", "删除", { deleting = false }) {
        deleting = false
        nav.back()
        store.removeLook(id)
    }
}

/** 封面：哪天写的、一句话总评，配上那个月的微笑壶铃，和月报是一家。 */
@Composable
private fun AdviceHead(date: LocalDate, today: LocalDate, headline: String) = Block {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Hint((if (date.year == today.year) "" else "${date.year}年") + date.monthDay())
            Text(headline, style = Type.number)
        }
        Image(painterResource(Covers[date.monthValue - 1]), null, Modifier.size(88.dp))
    }
}

/** 箭头说涨了还是降了，颜色和右边的字说这样好不好。 */
@Composable
private fun ChangeRow(change: Advice.Change) {
    val hue = if (change.good) LocalHues.current.body else LocalHues.current.tip
    val (turn, said) = when (change.trend) { "up" -> -45f to "涨了"; "down" -> 45f to "降了"; else -> 0f to "没怎么变" }
    Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(scaled(32)).background(hue.soft, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Filled.ArrowForward, said, Modifier.size(scaled(18)).rotate(turn), hue.onSoft)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(change.title, Modifier.weight(1f), style = Type.item)
                Text(change.verdict, Modifier.background(hue.soft, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp), style = Type.small, color = hue.onSoft, maxLines = 1)
            }
            if (change.text.isNotBlank()) Text(change.text.wholeUnits(), style = Type.body)
        }
    }
}

/** 哪里要调、为什么，下面的浅色块是照着做就行的那句。 */
@Composable
private fun FixRow(number: Int, fix: Advice.Fix) {
    val training = LocalHues.current.training
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(scaled(24)).background(training.fill, CircleShape), contentAlignment = Alignment.Center) { Text("$number", style = Type.small, color = training.on) }
            Text(fix.title, Modifier.weight(1f), style = Type.item)
        }
        if (fix.why.isNotBlank()) Text(fix.why.wholeUnits(), style = Type.body)
        if (fix.how.isNotBlank()) Column(Modifier.fillMaxWidth().background(training.soft, FieldShape).padding(12.dp)) {
            Text("这样做", style = Type.small, color = training.onSoft)
            Text(fix.how.wholeUnits(), style = Type.item, color = training.onSoft)
        }
    }
}

@Composable
private fun GoalCard(goal: Advice.Goal) = Column(Modifier.fillMaxWidth().background(MiuixTheme.colorScheme.secondaryContainer, RoundedCornerShape(14.dp)).heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(goal.title, style = Type.heading)
    if (goal.text.isNotBlank()) Text(goal.text.wholeUnits(), style = Type.body)
}
