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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
import androidx.compose.ui.platform.LocalContext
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

/** 有氧能做的事。[start] 开始倒数，只有今天才有；[end] 是正在倒数时点了圈；[always] 把现在填的写进计划，写完给一句话说改成了什么；不用写时（补以前的、计划里没有它、已经一样了）是空的。 */
class CardioActions(val start: (() -> Unit)?, val end: () -> Unit, val always: Pair<String, () -> String>?)

/** 一个动作里能做的事。word 是“今天”或“这天”；换掉和去掉只对计划里还有的动作有意义。 */
class MoveActions(
    val word: String, val onDetail: () -> Unit, val onNew: (Boolean) -> Unit, val onSwap: () -> Unit, val onRemove: () -> Unit,
    val cardio: CardioActions, val edit: ((ExerciseLog) -> ExerciseLog) -> Unit,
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
            CardioBlock(log, exercise, data, date, actions)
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

/** 有氧：点数字改时间、坡度和速度。今天的在这里开始倒数，倒数本身在最下面，翻到哪都看得到。 */
@Composable
private fun CardioBlock(log: ExerciseLog, exercise: Exercise?, data: AppData, date: LocalDate, actions: MoveActions) {
    val colors = MiuixTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    var editing by rememberSaveable(log.exerciseId) { mutableStateOf(false) }
    val running = data.cardio?.takeIf { it.date == date.toString() }
    val mine = running?.takeIf { it.exerciseId == log.exerciseId }
    val bring = remember { BringIntoViewRequester() }
    val demo = demoOf(log.exerciseId, log.name)
    Row(Modifier.fillMaxWidth().heightIn(min = 82.dp).padding(start = Inset, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        demo?.let { MoveThumb(it, log.name, actions.onDetail) }
        Column(
            Modifier.weight(1f).padding(start = if (demo != null) 12.dp else 0.dp).clip(FieldShape)
                .clickable(onClickLabel = "修改") { editing = !editing }.padding(vertical = 10.dp),
        ) {
            Text(log.name, style = Type.heading, color = if (log.isDone) colors.onSurfaceVariantSummary else colors.onSurface)
            // 做完了写做了多少；没做的时候数字就在下面，这里只写怎么走
            if (log.isDone) Hint(log.summary().unbroken()) else exercise?.note?.let { Hint(it.wholeUnits()) }
        }
        if (exercise != null && !log.isDone && mine == null) Box {
            IconButton({ menu = true }, minWidth = 48.dp, minHeight = 48.dp) {
                Icon(Icons.Filled.MoreVert, "${log.name} 更多", tint = colors.onSurfaceVariantActions)
            }
            val changes = actions.changes(log)
            Menu(menu, changes.map { it.first }, -1, { menu = false }) { changes[it].second() }
        }
        DoneMark(log.isDone, log.name, null, next = false, colors.secondaryContainer) { if (mine != null && !log.isDone) actions.cardio.end() else actions.edit { it.toggle(0) } }
    }
    if (log.isDone && !editing) return
    Column(Modifier.bringIntoViewRequester(bring).padding(start = Inset, end = Inset, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(FieldShape).background(if (mine != null) colors.tertiaryContainer else colors.secondaryContainer)
                .clickable(onClickLabel = "修改") { editing = !editing }.semantics(mergeDescendants = true) { contentDescription = "改${log.name}" }.padding(start = 14.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Fact("时间", "${mine?.let { it.seconds / 60 } ?: log.minutes ?: 10}", "分钟", Modifier.weight(1f), null)
            log.incline?.let { Fact("坡度", formatNumber(it), "%", Modifier.weight(1f), null) }
            log.speed?.let { Fact("速度", formatNumber(it), "km/h", Modifier.weight(1.1f), null) }
            Icon(if (editing) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, Modifier.size(24.dp), tint = colors.onSurfaceVariantSummary)
        }
        if (editing) {
            // 卡片靠下时点开，要滚上来才看得到速度和下面的按钮
            LaunchedEffect(Unit) { bring.bringIntoView() }
            CardioEditor(log, exercise, data, date, counting = mine != null, actions) { editing = false }
        }
        if (mine != null) Hint("倒计时在最下面。")
        else if (!log.isDone && running == null) actions.cardio.start?.let { start -> SecondaryButton("开始 ${log.minutes ?: 10} 分钟倒计时", Modifier.fillMaxWidth()) { editing = false; start() } }
    }
}

/** 原地展开，改了立刻生效，不用另外保存。[counting] 是正在倒数：倒计时照开始时的时间走，记的也是真走了多久，这时改时间没用，要加就点最下面的“+1 分”。 */
@Composable
private fun CardioEditor(log: ExerciseLog, exercise: Exercise?, data: AppData, date: LocalDate, counting: Boolean, actions: MoveActions, onClose: () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val context = LocalContext.current
    val last = remember(data.sessions, date) { data.history(log.exerciseId, before = date).firstOrNull() }
    last?.let { (day, was) -> Hint("上次（${day.asMonthDay()}）${was.summary()}".unbroken()) }
    if (!counting) SavedNumber("时间", "分钟", (log.minutes ?: 10).toDouble(), 5.0, 1..300) { v -> actions.edit { it.copy(minutes = v.toInt()) } }
    // 旧版记下的没有这两样，空着，想起来了可以填
    if (onTreadmill(log.name)) {
        SavedNumber("坡度", "%", log.incline, 1.0, INCLINES, decimal = true, exercise?.startIncline ?: 5.0, onClear = { actions.edit { it.copy(incline = null) } }) { v -> actions.edit { it.copy(incline = v) } }
        SavedNumber("速度", "km/h", log.speed, 0.5, SPEEDS, decimal = true, exercise?.startSpeed ?: 5.0, onClear = { actions.edit { it.copy(speed = null) } }) { v -> actions.edit { it.copy(speed = v) } }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { actions.cardio.always?.let { (label, save) -> Link(label) { context.toast(save()) } } }
        SecondaryButton("改好了", onClick = onClose)
    }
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
