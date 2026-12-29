package app.gymlog.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.gymlog.data.*
import java.time.LocalDate
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 做完几组就亮几个点。 */
@Composable
internal fun Dots(done: List<Boolean>, hue: Hue = LocalHues.current.training) = Row(
    Modifier.clearAndSetSemantics { contentDescription = "${done.count { it }} / ${done.size}" }, horizontalArrangement = Arrangement.spacedBy(5.dp),
) {
    done.forEach { Box(Modifier.size(8.dp).background(if (it) hue.mark else MiuixTheme.colorScheme.secondary, CircleShape)) }
}

@Composable
internal fun BlockHeader(
    title: String, subtitle: String?, quiet: Boolean, onClick: () -> Unit,
    leading: @Composable () -> Unit = {}, trailing: @Composable () -> Unit,
) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 60.dp).padding(horizontal = Inset, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    leading()
    Column(Modifier.weight(1f)) {
        Text(title, style = Type.heading, color = if (quiet) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.onSurface)
        subtitle?.let { Hint(it) }
    }
    trailing()
}

/** 一个动作里能做的事。word 是“今天”或“这天”；换掉和去掉只对计划里还有的动作有意义。 */
class MoveActions(
    val word: String, val onDetail: () -> Unit, val onNew: (Boolean) -> Unit, val onSwap: () -> Unit, val onRemove: () -> Unit,
    val edit: ((ExerciseLog) -> ExerciseLog) -> Unit,
) {
    /** 做过几组的不能再换掉、去掉：记录还得留着，只会变成两份。 */
    fun changes(log: ExerciseLog): List<Pair<String, () -> Unit>> = when {
        log.skipped -> listOf("${word}还是做" to { edit { it.copy(skipped = false) } })
        log.doneCount == 0 -> listOf("换成别的动作（只改$word）" to onSwap, "${word}不做这个" to onRemove)
        log.isDone -> emptyList()
        else -> listOf("剩下的组不做了" to { edit { it.dropUndone() } })
    }
}

/** exercise 为空：这个动作已经不在这天的安排里，只剩做过的记录。 */
@Composable
fun ExerciseBlock(log: ExerciseLog, exercise: Exercise?, data: AppData, date: LocalDate, expanded: Boolean, onExpand: () -> Unit, actions: MoveActions) =
    Block(padding = PaddingValues(0.dp)) {
        if (log.isCardio) {
            CardioRow(log, exercise, actions)
            return@Block
        }
        val subtitle = when {
            log.isDone -> log.summary()
            exercise == null && log.doneCount > 0 -> "做过的留着，${log.summary()}"
            exercise != null -> exercise.targetText(log.sets.size).replace(" · ", "，") + "，歇 ${exercise.rest} 秒"
            else -> null
        }
        BlockHeader(
            log.name, subtitle?.unbroken(), log.isDone || log.skipped || exercise == null, onExpand,
            leading = { MoveThumb(ExerciseLibrary.find(log.exerciseId, log.name)?.id ?: log.exerciseId, log.name, actions.onDetail) },
        ) { if (log.skipped) Hint("${actions.word}跳过") else Dots(log.sets.map { it.done }) }
        if (expanded) OpenSets(log, exercise, data, date, actions)
    }

@Composable
private fun CardioRow(log: ExerciseLog, exercise: Exercise?, actions: MoveActions) =
    Row(Modifier.fillMaxWidth().padding(start = Inset, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        var menu by remember { mutableStateOf(false) }
        demoOf(log.exerciseId, log.name)?.let { MoveThumb(it, log.name, actions.onDetail) }
        Column(Modifier.weight(1f).padding(start = if (demoOf(log.exerciseId, log.name) != null) 12.dp else 0.dp).padding(vertical = 10.dp)) {
            Text(log.name, style = Type.heading, color = if (log.isDone) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.onSurface)
            Hint("${log.minutes ?: 10} 分钟" + (exercise?.note?.let { "，$it" } ?: ""))
        }
        if (exercise != null && !log.isDone) Box {
            IconButton({ menu = true }, minWidth = 48.dp, minHeight = 48.dp) {
                Icon(Icons.Filled.MoreVert, "${log.name} 更多", tint = MiuixTheme.colorScheme.onSurfaceVariantActions)
            }
            val changes = actions.changes(log)
            Menu(menu, changes.map { it.first }, -1, { menu = false }) { changes[it].second() }
        }
        DoneMark(log.isDone, log.name, null, next = false, MiuixTheme.colorScheme.secondaryContainer) { actions.edit { it.toggle(0) } }
    }

@Composable
private fun OpenSets(log: ExerciseLog, exercise: Exercise?, data: AppData, date: LocalDate, actions: MoveActions) =
    Column(Modifier.padding(start = Inset, end = 10.dp, bottom = 12.dp)) {
        var editing by rememberSaveable(log.exerciseId) { mutableStateOf<Int?>(null) }
        val edit = actions.edit
        val isNew = exercise != null && data.isNewThisWeek(exercise, date)

        // 填好的数就是照上次的来，改过以后还能看到上次是多少
        val last = remember(data.sessions, date) { data.history(log.exerciseId, before = date).firstOrNull() }
        listOfNotNull(
            last?.let { (day, was) -> "上次（${day.asMonthDay()}）${was.summary()}".unbroken() },
            if (log.hold) "快撑不住、姿势要变形时就停，正常呼吸，不憋气。" else "每组留 2–3 次余力，发力时呼气，不憋气。", exercise?.note,
            "新动作，第一周只做 2 组，先把姿势练熟。".takeIf { isNew && !log.isDone },
        ).forEach { Hint(it, Modifier.padding(bottom = 4.dp)) }
        val suggestion = exercise?.let { data.progression(it, date) }
        val offered = suggestion != null && log.doneCount == 0 && log != log.withProgression(suggestion)
        // 正在改数字时，这条提示不能忽有忽无，不然加减按钮会在手指底下跑掉
        val wasOffered = remember(editing != null) { offered }
        if (suggestion != null && (if (editing == null) offered else wasOffered)) Box(Modifier.padding(top = 6.dp, end = 6.dp, bottom = 6.dp)) {
            Notice(suggestion.text.unbroken()) { PageButton("就这么练") { editing = null; edit { it.withProgression(suggestion) } } }
        }

        val next = log.sets.indexOfFirst { !it.done }
        log.sets.forEachIndexed { i, set ->
            SetLine(i, set, log, isNext = i == next, onEdit = { editing = if (editing == i) null else i }) {
                if (editing == i) editing = null
                edit { it.toggle(i) }
            }
            if (editing == i) SetEditor(log, i, exercise?.let(data::incrementOf) ?: 1.0, edit) { editing = null }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, end = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // 只剩一组、或者最后一组打过勾了，就不能再减：减掉的记录找不回来。位置留着，“+ 一组”不会跳
            Box(Modifier.weight(1f)) {
                if (log.sets.size > 1 && !log.sets.last().done) SecondaryButton("− 一组", Modifier.fillMaxWidth()) {
                    if (editing == log.sets.lastIndex) editing = null
                    edit { it.removeLastSet() }
                }
            }
            SecondaryButton("+ 一组", Modifier.weight(1f)) { edit { it.addSet() } }
        }
        Line(Modifier.padding(top = 10.dp, end = 6.dp))
        Row(Modifier.fillMaxWidth().padding(top = 10.dp, end = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("动作说明", Modifier.weight(1.2f), actions.onDetail)
            // 手滑点了整个做完，点开这张卡再点一下就能撤回来
            SecondaryButton(if (log.isDone) "取消打勾" else "整个做完", Modifier.weight(1.2f)) { editing = null; edit { it.setAll(!it.isDone) } }
            if (exercise != null && !log.isDone) MoreButton(log, isNew, seen = data.history(exercise.id).isNotEmpty(), actions, Modifier.weight(0.8f))
        }
    }

@Composable
private fun MoreButton(log: ExerciseLog, isNew: Boolean, seen: Boolean, actions: MoveActions, modifier: Modifier) = Box(modifier) {
    var menu by remember { mutableStateOf(false) }
    SecondaryButton("更多", Modifier.fillMaxWidth()) { menu = true }
    val entries = actions.changes(log) + listOfNotNull(
        ("我练过，按正常组数" to { actions.onNew(false) }).takeIf { log.doneCount == 0 && isNew },
        ("没练过，先做 2 组" to { actions.onNew(true) }).takeIf { log.doneCount == 0 && !isNew && !seen },
    )
    Menu(menu, entries.map { it.first }, -1, { menu = false }) { entries[it].second() }
}

/** 一组一行：点数字改重量和次数，点右边的圈打卡，圈里写着第几组。正在做的那组是浅色主色底。 */
@Composable
private fun SetLine(index: Int, set: SetLog, log: ExerciseLog, isNext: Boolean, onEdit: () -> Unit, onToggle: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val ink = if (isNext) colors.onTertiaryContainer else colors.onSurface
    val fill by animateColorAsState(if (isNext) colors.tertiaryContainer else colors.secondaryContainer, label = "set")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).heightIn(min = 50.dp).clip(FieldShape).background(fill)
                .clickable(onClickLabel = "修改重量和次数", onClick = onEdit).semantics { contentDescription = "改第 ${index + 1} 组" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val bodyweight = log.weightType == Exercise.BODYWEIGHT
            Box(Modifier.weight(1.2f).padding(start = 16.dp)) {
                when {
                    bodyweight && (set.weight ?: 0.0) == 0.0 -> Text("自重", style = Type.heading, color = ink)
                    set.weight == null -> Text("填重量", style = Type.item, color = ink)
                    else -> Figure((if (bodyweight) "+" else "") + formatNumber(set.weight), if (log.weightType == Exercise.PER_HAND) "kg/只" else "kg", color = ink)
                }
            }
            Figure("${set.reps}", repsUnit(log.perSide, log.hold), Modifier.weight(1f), color = ink)
        }
        DoneMark(set.done, "${log.name}第 ${index + 1} 组", "${index + 1}", isNext, colors.secondaryContainer, onToggle = onToggle)
    }
}

/** 一组最多填这么重，多出来的多半是手滑。 */
private const val MAX_KG = 500.0

/** 在这一组下面原地展开，改了立刻生效，不用另外保存。 */
@Composable
private fun SetEditor(log: ExerciseLog, index: Int, step: Double, edit: ((ExerciseLog) -> ExerciseLog) -> Unit, onClose: () -> Unit) {
    val set = log.sets[index]
    // 清空、超范围时都还原成打开时的数，不能停在打到一半的那一位上
    val was = remember(index) { log.sets }
    val bodyweight = log.weightType == Exercise.BODYWEIGHT
    var weight by remember(index) { mutableStateOf(set.weight?.let(::formatNumber) ?: "") }
    var reps by remember(index) { mutableStateOf("${set.reps}") }
    // 本来就一组比一组重的，先不跟着改，不然改第一组就把后面的都抹平了
    var later by rememberSaveable(index) { mutableStateOf(was.drop(index + 1).filter { !it.done }.all { it.weight == set.weight && it.reps == set.reps }) }
    val hasLater = log.sets.drop(index + 1).any { !it.done }

    val maxReps = if (log.hold) 600 else 200

    // 改靠下的组时，把面板滚进屏幕里
    val bring = remember { BringIntoViewRequester() }
    LaunchedEffect(index) { bring.bringIntoView() }

    Column(Modifier.bringIntoViewRequester(bring).padding(top = 4.dp, end = 6.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberField(if (bodyweight) "负重" else "重量", "kg", weight, step.takeIf { it > 0 } ?: 1.0, { text ->
            weight = text
            val value = text.toDoubleOrNull()
            // 自重动作清空就是不加重
            if (value != null && value <= MAX_KG || text.isEmpty() && bodyweight) edit { it.withWeight(index, value, later) }
            else edit { it.restoreWeight(index, was, later) }
        }, from = set.weight ?: 0.0)
        val typed = weight.toDoubleOrNull()
        if (typed == null && set.weight != null) Warn("重量没填，现在还按 ${formatNumber(set.weight)} kg 算。")
        else if (typed != null && typed > MAX_KG) Warn("最多填 ${formatNumber(MAX_KG)} kg" + (set.weight?.let { "，现在还按 ${formatNumber(it)} kg 算" } ?: "") + "。")
        NumberField(if (log.hold) "时长" else "次数", if (log.hold) repsUnit(log.perSide, true) else "", reps, if (log.hold) 5.0 else 1.0, { text ->
            reps = text
            val value = text.toIntOrNull()?.takeIf { it in 1..maxReps }
            edit { if (value != null) it.withReps(index, value, later) else it.restoreReps(index, was, later) }
        }, decimal = false, from = set.reps.toDouble())
        if (reps.toIntOrNull()?.takeIf { it in 1..maxReps } == null) Warn("填 1 到 $maxReps，现在还按 ${set.reps} 算。")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                // 打开就马上跟这一组一样，关掉就还原成打开面板时的数
                if (hasLater) Toggle("后面的组一起改", later) { on -> later = on; edit { if (on) it.alignLater(index) else it.restoreLater(index, was) } }
            }
            SecondaryButton("改好了", onClick = onClose)
        }
    }
}
