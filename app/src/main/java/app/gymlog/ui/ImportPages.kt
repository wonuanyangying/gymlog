package app.gymlog.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gymlog.data.*
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 让 AI 改计划：写要求 → 复制给 AI → 把回复拿回来。 */
@Composable
fun AiPage(store: Store, today: LocalDate, nav: Nav) = SubPage("交给 AI 调整", nav::back) {
    val context = LocalContext.current
    var request by rememberSaveable { mutableStateOf("") }
    var copied by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Margin).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Step(1, "写下想怎么改") {
            TextArea(request, { request = it; copied = false }, "想怎么改", "例如：肩膀有点不舒服，换掉推举。不写就让 AI 先分析合不合理，再调一版。", 104.dp)
        }
        Step(2, "发给 AI") {
            Hint("会一起带上现在的计划、最近一个多月每次练了什么、身高体重。豆包、Claude、ChatGPT 都行。")
            PrimaryButton(if (copied) "已复制，去 AI 里粘贴发送" else "复制内容") {
                context.clipboard.setPrimaryClip(ClipData.newPlainText("健身计划", store.data.aiPrompt(request, today)))
                copied = true
            }
        }
        Step(3, "把回复拿回来") {
            Hint("在 AI 里复制整段回复，回到这里点导入。")
            PrimaryButton("导入 AI 的回复") { nav.open(Page.Import()) }
        }
    }
}

private val Context.clipboard get() = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
private fun Context.clipboardText() = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()

/** 停下来这么久没再改字，才去认计划。 */
private const val TYPING_PAUSE_MS = 300L

/** 粘贴 AI 的回复，普通的 Markdown、表格、列表都行。边改边告诉用户认出了什么。 */
@Composable
fun ImportPage(store: Store, shared: String, nav: Nav, onImported: (Imported) -> Unit) = SubPage("导入计划", nav::back) {
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf(shared) }
    var result by remember { mutableStateOf<Result<Imported>?>(null) }
    var fromClipboard by rememberSaveable { mutableStateOf(false) }
    suspend fun read(content: String) = withContext(Dispatchers.Default) { runCatching { parseImport(content, store.data) } }

    // 进来先看剪贴板：里面正好是计划就直接填上，省得再点一次粘贴。不是计划就不动
    LaunchedEffect(Unit) {
        if (text.isEmpty()) context.clipboardText().let { clip -> if (clip.isNotBlank() && read(clip).isSuccess) { text = clip; fromClipboard = true } }
    }
    LaunchedEffect(text) {
        if (text.isBlank()) { result = null; return@LaunchedEffect }
        delay(TYPING_PAUSE_MS)
        result = read(text)
    }
    val pickFile = rememberPicker(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { fromClipboard = false; context.readText(uri)?.let { text = it } ?: context.toast("这个文件读不出来。") }
    }

    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Margin), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Block {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("把 AI 给的计划粘贴到这里", style = Type.heading)
                Hint("整段回复直接粘贴就行，标题、列表、表格都认得。要写清周几、动作、几组几次。")
                TextArea(text, { text = it; fromClipboard = false }, "计划内容", "例如：\n周二 胸\n哑铃卧推 3组 8-12次 10kg\n上斜哑铃卧推 3组 8-12次", 200.dp, 340.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("粘贴", Modifier.weight(1f)) { text = context.clipboardText().ifBlank { context.toast("还没复制内容"); text }; fromClipboard = false }
                    if (text.isEmpty()) SecondaryButton("从文件选", Modifier.weight(1f)) { pickFile(arrayOf("application/json", "text/*", "application/octet-stream")) }
                    else SecondaryButton("清空", Modifier.weight(1f)) { text = ""; fromClipboard = false }
                }
            }
        }
        if (text.isEmpty() || result?.isFailure == true) Link("交给 AI 调整", Modifier.padding(horizontal = 8.dp)) { nav.open(Page.Ai) }
    }
    // 放在按钮上面、不跟着滚：键盘弹出来也看得到认没认出来
    result?.let { Box(Modifier.covering(true).padding(horizontal = Margin).padding(top = 10.dp)) { Found(it, fromClipboard) } }
    PrimaryButton(
        if (result?.getOrNull() is Imported.Backup) "恢复这份备份" else "看看新计划", Modifier.padding(horizontal = Margin, vertical = 12.dp), enabled = result?.isSuccess == true,
    ) { result?.getOrNull()?.let(onImported) }
}

/** 认出了什么；认不出来就说缺什么。 */
@Composable
private fun Found(result: Result<Imported>, fromClipboard: Boolean) = Block {
    val problem = result.exceptionOrNull()
    if (problem != null) {
        Warn((problem as? ImportException)?.message ?: "这段内容读不出来，换个格式再试。")
        return@Block
    }
    when (val found = result.getOrThrow()) {
        is Imported.Backup -> Text("这是一份备份，能恢复全部记录。", style = Type.item)
        is Imported.NewPlan -> {
            val days = found.plan.days
            if (fromClipboard) Hint("已经读了你刚复制的内容")
            Text("认出 ${days.size} 天训练，${days.sumOf { it.exercises.size }} 个动作", style = Type.item)
            Hint(days.joinToString("；") { "${WEEKDAY_NAMES[it.weekday]} ${it.name}" }, Modifier.padding(top = 2.dp))
            if (found.skipped.isNotEmpty()) Warn("有 ${found.skipped.size} 行没有导入，下一步会列出来。", Modifier.padding(top = 6.dp))
        }
    }
}

/** 多行输入框。内容太长时在框里滚，不把下面的按钮顶走。 */
@Composable
private fun TextArea(text: String, onChange: (String) -> Unit, label: String, hint: String, min: Dp, max: Dp = Dp.Unspecified) = BasicTextField(
    text, onChange,
    Modifier.fillMaxWidth().heightIn(min, max).background(MiuixTheme.colorScheme.secondaryContainer, FieldShape).padding(14.dp).semantics { contentDescription = label },
    textStyle = Type.body.copy(color = MiuixTheme.colorScheme.onBackground), cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
    decorationBox = { field ->
        if (text.isEmpty()) Hint(hint)
        field()
    },
)

@Composable
private fun Step(number: Int, title: String, content: @Composable ColumnScope.() -> Unit) = Block {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("$number. $title", style = Type.heading)
        content()
    }
}

/** 同一个动作可能在好几天出现。有氧每天的 id 不一样，按名字认。 */
private fun Plan.moves() = days.flatMap { it.exercises }.groupBy { if (it.isCardio) it.name else it.id }

/**
 * 两份计划都有、但组数、次数或起始重量不一样的动作，例如“哑铃卧推：3 组 8–12 次 → 4 组 6–10 次”。
 * [practiced] 是练过的动作：重量接着上次的来，计划里写多少都用不上，就不列重量，免得以为已经改了。
 */
fun planChanges(old: Plan, new: Plan, practiced: Set<String> = emptySet()): List<String> {
    fun List<Exercise>.targets() = map { it.targetText().replace(" · ", " ") }.toSet()
    fun List<Exercise>.weights() = map { if (it.weight.isEmpty() && it.weightType != Exercise.BODYWEIGHT) "重量自己定" else formatWeight(it.weight.firstOrNull(), it.weightType) }.toSet()
    val before = old.moves()
    return cardioChanges(old, new) + new.moves().filterValues { !it.first().isCardio }.mapNotNull { (key, now) ->
        val was = before[key] ?: return@mapNotNull null
        val weights = (was.weights() to now.weights()).takeIf { now.none { it.id in practiced } }
        val changed = listOfNotNull(was.targets() to now.targets(), weights).filter { (a, b) -> a != b }
        if (changed.isEmpty()) return@mapNotNull null
        "${now.first().name}：${changed.joinToString("，") { it.first.joinToString("、") }} → ${changed.joinToString("，") { it.second.joinToString("、") }}"
    }
}

/** 有氧每天走法不一样，一天一天比，只说变了的，例如“周二、周四的跑步机爬坡走：坡度 6% → 8%”“周五的跑步机爬坡走：去掉了”。 */
private fun cardioChanges(old: Plan, new: Plan): List<String> {
    fun Plan.names() = days.flatMap { it.exercises }.filter { it.isCardio }.map { it.name }.toSet()
    fun Plan.on(day: Int, name: String) = dayOn(day)?.exercises.orEmpty().filter { it.isCardio && it.name == name }.map { it.fullText() }
    // 整份计划里新增和去掉的，预览里另外有一行
    return (old.names() intersect new.names()).flatMap { name ->
        val days = WEEK_ORDER.map { Triple(it, old.on(it, name), new.on(it, name)) }
        val changed = days.flatMap { (day, was, now) -> was.zip(now).filter { (a, b) -> a != b }.map { (a, b) -> day to a.changedTo(b) } }
        val gone = days.flatMap { (day, was, now) -> was.drop(now.size).map { day to it } }
        val added = days.flatMap { (day, was, now) -> now.drop(was.size).map { day to it } }.toMutableList()
        // 走法一样、只是挪了一天的不算
        val removed = gone.filterNot { (_, text) -> added.remove(added.find { it.second == text }) }
        (changed + removed.map { it.first to "去掉了" } + added.map { it.first to "新加的，${it.second}" })
            .groupBy({ it.second }, { it.first }).map { (change, on) -> "${on.joinToString("、") { WEEKDAY_NAMES[it] }}的$name：$change" }
    }
}

/** 两句“10 分钟，坡度 6%，速度 5 km/h”只写不一样的那几样。 */
private fun String.changedTo(now: String) = split("，").zip(now.split("，")).filter { (a, b) -> a != b }.joinToString("，") { (a, b) -> "$a → ${b.substringAfter("度 ")}" }

private const val SHOWN_CHANGES = 4

/** 导入前先看清楚改了什么，确认才替换。 */
@Composable
fun PreviewPage(store: Store, page: Page.Preview, onBack: () -> Unit, onUse: () -> Unit) = SubPage("看一下新计划", onBack) {
    val plan = page.plan
    // 点了“用这个计划”以后这一页还在往外滑，不能马上变成“和现在的计划一样”
    val old = remember { store.data.plan }
    val added = (plan.moves() - old.moves().keys).values.map { it.first().name }
    val removed = (old.moves() - plan.moves().keys).values.map { it.first().name }
    val changes = planChanges(old, plan, remember { store.data.sessions.flatMap { it.items }.filter { it.doneCount > 0 }.map { it.exerciseId }.toSet() })
    val lost = WEEK_ORDER.filter { old.dayOn(it) != null && plan.dayOn(it) == null }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Margin).padding(bottom = store.data.ballRoom()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Block {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(plan.planName, style = Type.title)
                // 追问时 AI 常常只回改过的那一天
                if (lost.isNotEmpty()) Warn("这份里没有${lost.joinToString("、") { WEEKDAY_NAMES[it] }}，用了以后${if (lost.size == 1) "这天" else "这几天"}会变成休息。只想改某一天的话，去“编辑计划”里改。")
                if (added.isEmpty() && removed.isEmpty() && changes.isEmpty()) {
                    Text(if (plan.days == old.days) "和现在的计划一样。" else "动作和组数都没变，只调了日子、顺序、休息、热身或起始重量。", style = Type.body)
                }
                if (added.isNotEmpty()) Text("新增：${added.joinToString("、")}", style = Type.body)
                if (removed.isNotEmpty()) Text("去掉：${removed.joinToString("、")}", style = Type.body)
                if (changes.isNotEmpty()) Changes(changes)
                Hint("训练记录都会保留。练过的动作，重量接着上次的来。")
            }
        }
        if (page.skipped.isNotEmpty()) Block {
            Text("这几行没有导入", Modifier.padding(bottom = 6.dp), style = Type.item)
            page.skipped.forEach { Hint(it, Modifier.padding(vertical = 2.dp)) }
            Hint("要的话，导入以后在“编辑计划”里加上。", Modifier.padding(top = 6.dp))
        }
        plan.days.forEach { PreviewDay(it) }
    }
    PrimaryButton("用这个计划", Modifier.padding(horizontal = Margin, vertical = 12.dp), onClick = onUse)
}

/** 改动太多时先列几条，剩下的点开再看。 */
@Composable
private fun Changes(changes: List<String>) {
    var all by rememberSaveable { mutableStateOf(false) }
    val foldable = changes.size > SHOWN_CHANGES + 1
    Text("调整了 ${changes.size} 处", Modifier.padding(top = 4.dp), style = Type.item)
    (if (foldable && !all) changes.take(SHOWN_CHANGES) else changes).forEach { Text(it.wholeUnits(), style = Type.body) }
    if (foldable) Link(if (all) "收起" else "再看 ${changes.size - SHOWN_CHANGES} 处", Modifier.fillMaxWidth()) { all = !all }
}

@Composable
private fun PreviewDay(day: PlanDay) = Block {
    val off = day.offBy()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("${WEEKDAY_NAMES[day.weekday]}  ${day.name}", Modifier.weight(1f), style = Type.heading)
        Hint(if (day.optional) "可练可不练" else "约 ${day.estimatedMinutes()} 分钟")
    }
    if (off != 0) Text(
        if (off > 0) "比 $MAX_MINUTES 分钟多 $off 分钟，可能练不完" else "还空 ${-off} 分钟",
        Modifier.padding(top = 2.dp), style = Type.small, color = MiuixTheme.colorScheme.onTertiaryContainer,
    )
    if (day.warmUp.isNotEmpty()) {
        val names = day.warmUp.filter { !it.id.startsWith("warm-") }.ifEmpty { day.warmUp }.joinToString("、") { it.name }
        Hint("热身：$names", Modifier.padding(vertical = 8.dp))
    }
    day.exercises.forEachIndexed { i, e ->
        if (i > 0 || day.warmUp.isNotEmpty()) Line()
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(e.name, style = Type.body)
                if (!e.isCardio && !has3D(e.id)) Hint(if (e.guide == null && e.cues.isEmpty()) "没有 3D 示范，也没有说明" else "没有 3D 示范，有文字说明")
            }
            Hint(e.fullText().replace(" · ", "，"))
        }
    }
}
