package app.gymlog.ui

import android.os.SystemClock
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.gymlog.data.*
import java.time.LocalDate
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 点得比这还慢，就是看清楚了才点的。 */
private const val SAME_MOVE_MS = 1200L

/** 刚删掉的一项和它原来的位置，用来撤销。 */
private class Removed<T>(val index: Int, val item: T)

private fun <T> List<T>.putBack(removed: Removed<T>): List<T> = toMutableList().apply { add(minOf(removed.index, size), removed.item) }

/** 打开这一页期间的界面状态。 */
private class DayVisit(val page: Page?) {
    val scroll = ScrollState(0)
    var exercise by mutableStateOf<Removed<Exercise>?>(null)
    var warmUp by mutableStateOf<Removed<WarmUpMove>?>(null)
}

// 放在页面外面：动作库和说明页盖上来再回来，滚动位置和“撤销”都还在；重新打开一天会换成新的
private var visit = DayVisit(null)

/** 点了“加训练”又什么都没加就走了，还是休息；不然那天打开是“约 0 分钟”的空训练。 */
internal fun Store.dropBlank(weekday: Int, today: LocalDate) {
    if (data.plan.dayOn(weekday)?.isBlank() == true) editPlanIn(today) { it.withoutDay(weekday) }
}

/** 编辑一天：标题、热身、动作、组数、次数、重量、休息。 */
@Composable
fun EditDayPage(store: Store, today: LocalDate, weekday: Int, nav: Nav) = SubPage("编辑${WEEKDAY_NAMES[weekday]}", nav::back) {
    DisposableEffect(nav) { onDispose { if (nav.stack.none { it.value is Page.EditDay }) store.dropBlank(weekday, today) } }
    val state = remember {
        val page = nav.stack.last().value
        if (visit.page !== page) visit = DayVisit(page)
        visit
    }
    fun edit(change: (Plan) -> Plan) = store.editPlanIn(today, change)
    fun editDay(change: (PlanDay) -> PlanDay) = edit { it.editDay(weekday, change) }

    val day = store.data.plan.dayOn(weekday)
    if (day == null) {
        Column(Modifier.padding(horizontal = Margin)) {
            Block {
                Text("这天休息", Modifier.padding(bottom = 14.dp), style = Type.heading)
                PrimaryButton("加训练") { edit { it.newDay(weekday) } }
            }
        }
        return@SubPage
    }

    var editing by remember { mutableStateOf<String?>(null) }
    val ids = day.exercises.map { it.id }.toSet()
    // 挪完一位，手指底下换成了别的动作。紧接着又点一下的，还是想挪刚才那个
    val move = remember(state) {
        var last: String? = null
        var at = 0L
        { id: String, by: Int ->
            val now = SystemClock.uptimeMillis()
            if (last == null || now - at > SAME_MOVE_MS) last = id
            at = now
            editDay { it.move(last!!, by) }
        }
    }

    TimeBar(day)
    Column(
        Modifier.verticalScroll(state.scroll).padding(horizontal = Margin).padding(top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Block {
            NameField("这天叫什么", day.name) { title -> editDay { it.copy(title = title) } }
            Column(Modifier.padding(top = 8.dp)) { Toggle("可练可不练，不练也不算漏", day.optional) { on -> editDay { it.copy(optional = on) } } }
        }
        Section("动作") {
            val removed = state.exercise?.takeIf { it.item.id !in ids }
            for (i in 0..day.exercises.size) {
                if (removed != null && i == minOf(removed.index, day.exercises.size)) RemovedRow(removed.item.name) {
                    editDay { it.copy(exercises = it.exercises.putBack(removed)) }
                    state.exercise = null
                }
                val e = day.exercises.getOrNull(i) ?: continue
                key(e.id) {
                    if (i > 0) Line()
                    ExerciseRow(
                        e, first = i == 0, last = i == day.exercises.lastIndex, onDetail = { nav.detail(e.id) }, onEdit = { editing = e.id },
                        onMove = { by -> move(e.id, by) },
                        onDelete = { state.exercise = Removed(i, e); editDay { it.minus(e.id) } },
                    )
                }
            }
            if (day.exercises.isEmpty()) Hint("还没有动作。先加两三个大动作，再加小动作。")
            PrimaryButton("加动作", Modifier.padding(top = 10.dp)) {
                nav.open(Page.Pick("给${WEEKDAY_NAMES[weekday]}加动作", ids, single = false) { picked -> editDay { it.plus(picked) } })
            }
        }
        WarmUpSection(day, state, ::editDay)
    }

    day.exercises.find { it.id == editing }?.let { e ->
        key(e.id) {
            ExerciseEditor(store, today, day, e, ::edit, onSwap = {
                editing = null
                nav.open(Page.Pick("把${e.name}换成", ids, single = true, part = Catalog.partOf(e.id)) { picked -> picked.firstOrNull()?.let { new -> editDay { it.replace(e.id, new) } } })
            }) { editing = null }
        }
    }
}

/** 预计时长一直停在顶部，一边改一边看。 */
@Composable
private fun TimeBar(day: PlanDay) {
    val colors = MiuixTheme.colorScheme
    val off = day.offText()
    val ink = if (off != null) colors.onTertiaryContainer else colors.onSurface
    Row(
        Modifier.padding(horizontal = Margin).fillMaxWidth().background(if (off != null) colors.tertiaryContainer else colors.surfaceContainer, RoundedCornerShape(18.dp))
            .padding(horizontal = Inset, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(if (day.exercises.isEmpty()) "还没有动作" else "约 ${day.estimatedMinutes()} 分钟", style = Type.heading, color = ink)
        off?.let { Text(it, Modifier.weight(1f), style = Type.body, color = ink, textAlign = TextAlign.End) }
    }
}

@Composable
private fun ExerciseRow(
    e: Exercise, first: Boolean, last: Boolean, onDetail: () -> Unit, onEdit: () -> Unit, onMove: (Int) -> Unit, onDelete: () -> Unit,
) = Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    if (!e.isCardio || demoOf(e.id, e.name) != null) MoveThumb(ExerciseLibrary.find(e.id, e.name)?.id ?: e.id, e.name, onDetail)
    Column(Modifier.weight(1f)) {
        Column(Modifier.fillMaxWidth().heightIn(min = 46.dp).clip(FieldShape).clickable(onClickLabel = "编辑", onClick = onEdit)) {
            Text(e.name, style = Type.item)
            Hint(e.planText())
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Link("编辑", Modifier.weight(1f).semantics { contentDescription = "编辑${e.name}" }, onEdit)
            RowIcon(Icons.Filled.KeyboardArrowUp, "上移${e.name}", !first) { onMove(-1) }
            RowIcon(Icons.Filled.KeyboardArrowDown, "下移${e.name}", !last) { onMove(1) }
            RowIcon(Icons.Filled.Delete, "删除${e.name}", onClick = onDelete)
        }
    }
}

/** 一行摘要，例如“3 组 · 8–12 次 · 起始每只 10 kg · 歇 120 秒”。 */
private fun Exercise.planText(): String {
    if (isCardio) return fullText().replace("，", " · ")
    val first = weight.firstOrNull()
    val start = when {
        weightType == Exercise.BODYWEIGHT -> formatWeight(first, weightType)
        first == null -> "起始重量没填"
        else -> "起始" + formatWeight(first, weightType).let { if (weightType == Exercise.PER_HAND) it else " $it" }
    }
    return "${targetText()} · $start · 歇 $rest 秒"
}

/** 一行右边的小图标按钮。 */
@Composable
fun RowIcon(icon: ImageVector, description: String, enabled: Boolean = true, onClick: () -> Unit) =
    IconButton(onClick, enabled = enabled, minWidth = 46.dp, minHeight = 46.dp) {
        Icon(icon, description, tint = if (enabled) MiuixTheme.colorScheme.onSurfaceSecondary else MiuixTheme.colorScheme.outline)
    }

@Composable
private fun RemovedRow(name: String, onUndo: () -> Unit) = Row(
    Modifier.padding(vertical = 4.dp).fillMaxWidth().background(MiuixTheme.colorScheme.secondaryContainer, FieldShape).padding(horizontal = 14.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    Hint("已删除$name", Modifier.weight(1f))
    Link("撤销", Modifier.semantics { contentDescription = "撤销删除$name" }, onUndo)
}

// ---------- 热身 ----------

@Composable
private fun WarmUpSection(day: PlanDay, state: DayVisit, editDay: ((PlanDay) -> PlanDay) -> Unit) = Section("热身") {
    var adding by remember { mutableStateOf(false) }
    var resetting by remember { mutableStateOf(false) }
    val ids = day.warmUp.map { it.id }.toSet()
    val standard = Catalog.warmUpFor(day)
    fun useStandard() { state.warmUp = null; editDay { it.copy(warmUp = standard) } }

    val removed = state.warmUp?.takeIf { it.item.id !in ids }
    for (i in 0..day.warmUp.size) {
        if (removed != null && i == minOf(removed.index, day.warmUp.size)) RemovedRow(removed.item.name) {
            editDay { it.copy(warmUp = it.warmUp.putBack(removed)) }
            state.warmUp = null
        }
        val move = day.warmUp.getOrNull(i) ?: continue
        if (i > 0) Line()
        Row(Modifier.heightIn(min = 56.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(move.name, style = Type.body)
                if (move.amount.isNotEmpty()) Hint(move.amount)
            }
            RowIcon(Icons.Filled.Delete, "删除热身${move.name}") { state.warmUp = Removed(i, move); editDay { d -> d.copy(warmUp = d.warmUp.filter { it.id != move.id }) } }
        }
    }
    if (day.warmUp.isEmpty()) Hint("没安排热身。练力量前最好热一热。")

    val rest = Catalog.warmUps.filter { it.id !in ids }
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        if (rest.isNotEmpty()) Link("加热身动作") { adding = true }
        if (day.warmUp != standard) Link("用默认热身") { if (day.warmUp.isEmpty()) useStandard() else resetting = true }
    }
    if (adding) WarmUpSheet(rest, { adding = false }) { added ->
        // 拿轻重量试做的那步要接着正式训练，始终放最后
        // 泡沫轴放最前面，轻重量试做放最后
        editDay { d -> d.copy(warmUp = (d.warmUp + added).sortedBy { if (it.id.startsWith("foam-roll-")) 0 else if (it.id.startsWith("warm-")) 2 else 1 }) }
    }
    if (resetting) Confirm("用默认热身？", "现在的 ${day.warmUp.size} 步会换成：${standard.joinToString("、") { it.name }}。", "替换", { resetting = false }) {
        resetting = false
        useStandard()
    }
}

@Composable
private fun WarmUpSheet(moves: List<WarmUpMove>, onDismiss: () -> Unit, onAdd: (List<WarmUpMove>) -> Unit) {
    var picked by remember { mutableStateOf(emptySet<String>()) }
    Sheet("加热身动作", onDismiss, bottom = { close ->
        PrimaryButton(if (picked.isEmpty()) "选几个再加" else "加这 ${picked.size} 个", enabled = picked.isNotEmpty()) { onAdd(moves.filter { it.id in picked }); close() }
    }) {
        Column {
            moves.forEachIndexed { i, move ->
                if (i > 0) Line()
                val on = move.id in picked
                fun toggle() { picked = if (on) picked - move.id else picked + move.id }
                Row(
                    Modifier.fillMaxWidth().clip(FieldShape).clickable(onClick = ::toggle).heightIn(min = 60.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(move.name, style = Type.body)
                        Hint(move.amount)
                    }
                    DoneMark(on, "选 ${move.name}", "+", next = false, MiuixTheme.colorScheme.secondaryContainer, onToggle = ::toggle)
                }
            }
        }
    }
}
