package app.gymlog.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gymlog.data.*
import java.time.LocalDate
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

// ---------- 记录 ----------

/** 今天页的补剂卡片：吃了点一下就记上，休息日也在。 */
@Composable
fun SupplementCard(store: Store, today: LocalDate, manage: () -> Unit) = Block(padding = PaddingValues(start = Inset, end = Inset, top = 8.dp, bottom = 14.dp)) {
    val data = store.data
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("补剂", Modifier.weight(1f), style = Type.heading)
        if (data.supplements.isEmpty()) Link("加补剂", onClick = manage)
        else Link("管理", Modifier.semantics { contentDescription = "管理补剂" }, manage)
    }
    SupplementChips(store, today)
    // 记过一次就懂了，不用一直占地方
    if (data.supplements.isNotEmpty() && data.taken.isEmpty()) Hint("吃了点一下就记上，再点一下取消。以后在日历里能看到哪天吃了什么。", Modifier.padding(top = 10.dp))
}

/** 每种补剂一个按钮，点亮就是这天吃了。 */
@Composable
fun SupplementChips(store: Store, date: LocalDate) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val taken = store.data.takenOn(date)
    store.data.supplements.forEach { s -> SupplementChip(s.name, s in taken) { on -> store.update { it.withTaken(date, s.id, on) } } }
}

@Composable
private fun SupplementChip(name: String, on: Boolean, onToggle: (Boolean) -> Unit) {
    val colors = MiuixTheme.colorScheme
    val hue = LocalHues.current.body
    val haptic = LocalHapticFeedback.current
    val fill by animateColorAsState(if (on) hue.fill else colors.secondaryContainer, label = "supplement")
    val ink by animateColorAsState(if (on) hue.on else colors.onSurface, label = "supplement ink")
    Row(
        Modifier.clip(FieldShape).background(fill).toggleable(on, role = Role.Checkbox) { haptic.toggled(it); onToggle(it) }
            .heightIn(min = 46.dp).padding(start = 10.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(if (on) Icons.Filled.Check else Icons.Filled.Add, null, Modifier.size(18.dp), tint = ink)
        Text(name, style = Type.item, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------- 在日历上看 ----------

/** 日历上看什么：null 是训练，这个是全部补剂，其余是某一种补剂的 id。 */
const val ALL_SUPPLEMENTS = "all"

/** 正看着的那种补剂被删掉了，就回到看全部。 */
fun AppData.calendarView(picked: String?): String? = if (picked == null || supplements.any { it.id == picked }) picked else ALL_SUPPLEMENTS

/** 日历上面的筛选：先选看训练还是补剂，看补剂时再选哪一种。 */
@Composable
fun CalendarFilter(supplements: List<Supplement>, view: String?, onPick: (String?) -> Unit) = Column {
    Segmented(listOf("训练", "补剂"), if (view == null) 0 else 1) { onPick(if (it == 0) null else ALL_SUPPLEMENTS) }
    AnimatedVisibility(view != null && supplements.isNotEmpty()) {
        FlowRow(Modifier.padding(top = 10.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val idle = MiuixTheme.colorScheme.secondaryContainer
            Choice("全部", view == ALL_SUPPLEMENTS, idle = idle, inset = 12.dp) { onPick(ALL_SUPPLEMENTS) }
            supplements.forEach { Choice(it.name, view == it.id, idle = idle, inset = 12.dp) { onPick(it.id) } }
        }
    }
}

/** 日历上画什么：哪些天是实心圆，圆下面写什么，读屏时念什么。verb 是“练了”还是“吃了”，用在“这个月练了 9 天”。 */
class DayMarks(val days: Set<LocalDate>, val label: ((date: LocalDate, fit: Int) -> String)? = null, val verb: String = "练了", val spoken: (LocalDate) -> String) {
    val count = { days: Int -> if (days > 0) "这个月$verb $days 天" else "这个月还没有记录" }
}

/** 看全部时，圆下面写吃了哪几种，一种一个字；写不下就写几种。只看一种时，实心圆就是吃了它。 */
@Composable
fun supplementMarks(data: AppData, view: String): DayMarks = remember(data.supplements, data.taken, view) {
    if (view != ALL_SUPPLEMENTS) return@remember DayMarks(data.takenDates(view), verb = "吃了") { "吃了" + data.supplements.first { it.id == view }.name }
    val letters = data.supplements.initials()
    DayMarks(
        data.takenDates(),
        label = { date, fit -> data.takenOn(date).let { if (it.size > fit) "${it.size}种" else it.joinToString("") { s -> letters.getValue(s.id) } } }, verb = "吃了",
    ) { date -> "吃了" + data.takenOn(date).joinToString("、") { it.name } }
}

// ---------- 增删改 ----------

/** 加、改名、删除补剂。[add] 是一种都没有、点着“加补剂”进来的，直接让他填名字。 */
@Composable
fun SupplementPage(store: Store, add: Boolean, onBack: () -> Unit) = SubPage("管理补剂", onBack) {
    val data = store.data
    var adding by rememberSaveable { mutableStateOf(add) }
    var renaming by remember { mutableStateOf<Supplement?>(null) }
    var deleting by remember { mutableStateOf<Supplement?>(null) }
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Margin).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Block(padding = PaddingValues(start = Inset, end = 8.dp, top = 4.dp, bottom = 4.dp)) {
            if (data.supplements.isEmpty()) Hint("还没有补剂。加了以后，今天页点一下就能记。", Modifier.padding(vertical = 14.dp))
            data.supplements.forEachIndexed { i, s ->
                val days = data.takenDates(s.id).size
                if (i > 0) Line(Modifier.padding(end = 8.dp))
                Row(Modifier.heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(s.name, style = Type.item)
                        Hint(if (days > 0) "记了 $days 天" else "还没记过")
                    }
                    RowIcon(Icons.Filled.Edit, "给${s.name}改名") { renaming = s }
                    RowIcon(Icons.Filled.Delete, "删除${s.name}") { deleting = s }
                }
            }
        }
        PrimaryButton("加补剂") { adding = true }
    }
    if (adding) SupplementNameSheet(data, null, { adding = false }) { name -> store.update { it.addSupplement(name) } }
    renaming?.let { s -> SupplementNameSheet(data, s, { renaming = null }) { name -> store.update { it.renameSupplement(s.id, name) } } }
    deleting?.let { s ->
        val days = data.takenDates(s.id).size
        Confirm("删除${s.name}？", if (days > 0) "记过的 $days 天也会一起删掉。" else "还没记过，以后想记可以再加。", "删除", { deleting = null }) {
            deleting = null
            store.update { it.withoutSupplement(s.id) }
        }
    }
}

/** 填名字。old 是正在改名的那一种，新加时为 null。 */
@Composable
private fun SupplementNameSheet(data: AppData, old: Supplement?, onDismiss: () -> Unit, onSave: (String) -> Boolean) =
    Sheet(if (old == null) "加补剂" else "改名字", onDismiss) { close ->
        var text by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
        // 按打开时的名单查重：刚加好、面板还在收起时，不能说“已经有了”
        val before = remember { data }
        val name = text.trim()
        val problem = when {
            before.hasSupplement(name, except = old?.id) -> "已经有「$name」了。"
            // 不在输入时拦：拼音打到一半会比最后的字长
            name.length > MAX_SUPPLEMENT_NAME -> "最多 $MAX_SUPPLEMENT_NAME 个字，短一点日历上才放得下。"
            else -> null
        }
        val valid = name.isNotEmpty() && problem == null
        // 不要写成 fun 再把 ::save 传给按钮：试过，按钮一直用刚打开时的那份，名字还是空的，点了没反应
        val save = { if (valid && onSave(name)) close() }
        TextBox("补剂名字", text, placeholder = "例如：鱼油", onDone = save, ready = true) { text = it }
        if (problem != null) Warn(problem) else if (old != null) Hint("只改名字，以前的记录都还在。")
        PrimaryButton("保存", enabled = valid, onClick = save)
    }
