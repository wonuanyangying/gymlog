package app.gymlog.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.gymlog.data.*
import java.time.LocalDate
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 过去的记录先显示这么多条，其余点开再看。 */
private const val RECENT = 10

/** 一个动作的说明页：3D 示范、完整说明，以及这个动作的成绩和记录。 */
@Composable
fun DetailPage(store: Store, today: LocalDate, exerciseId: String, onBack: () -> Unit, records: Boolean = false, openLooks: (() -> Unit)? = null, openPast: (LocalDate) -> Unit = {}) = key(exerciseId) {
    // 页面状态是按层数存的，加上 key 才不会把上一个动作的滚动位置和选中的标签带过来
    val data = store.data
    val history = remember(data) { data.history(exerciseId) }
    val trained = data.trainedExercise(exerciseId)
    // 臀桥这类动作既能热身也能正式练，计划里没拿它热身时按正式动作算
    val warmUp = data.detailWarmUp(exerciseId)
    val exercise = trained ?: untrainedExercise(exerciseId, warmUp, history.firstOrNull()?.second)
    val builtIn = ExerciseLibrary.find(exercise.id, exercise.name)
    val move = rememberMove(builtIn?.id ?: exercise.id)
    val hasRecords = history.isNotEmpty() || trained != null || warmUp == null
    var showRecords by rememberSaveable { mutableStateOf(records) }

    SubPage(exercise.name, onBack) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Margin).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val guide = builtIn ?: exercise.guide
            move?.let { Stage(it, builtIn?.id ?: exercise.id, exercise.name) }
            val part = guide?.part?.ifBlank { null } ?: Catalog.partOf(exercise.id) ?: "有氧".takeIf { exercise.isCardio }
            Tags(listOf("部位" to part, "器械" to guide?.gear, "难度" to (guide?.knownLevel() ?: Catalog.levelOf(exercise.id))))
            if (openLooks != null && !exercise.isCardio && part != "有氧") {
                PageButton("让 AI 看看我的动作", Modifier.fillMaxWidth(), openLooks)
                data.looks.filter { it.exerciseId == exerciseId && it.state == LookState.DONE && !it.result?.summary.isNullOrBlank() }
                    .maxByOrNull { it.sentAt }?.let { Hint("${it.date.lookDate(today)}：${it.result?.summary.orEmpty()}") }
            }
            if (hasRecords) Segmented(listOf("动作说明", "我的记录"), if (showRecords) 1 else 0) { showRecords = it == 1 }
            if (hasRecords && showRecords) Records(store, today, exercise, history, openPast)
            else {
                guide?.let { GuideSections(it, hasMove = move != null) }
                if (guide?.steps.isNullOrEmpty()) Points("动作要领", exercise.cues)
                if (guide?.hasText() != true && exercise.cues.isEmpty()) Block { Hint("这个动作还没有文字说明。") }
            }
        }
    }
}

internal fun AppData.detailExercise(id: String): Exercise = trainedExercise(id)
    ?: untrainedExercise(id, detailWarmUp(id), history(id).firstOrNull()?.second)

private fun AppData.detailWarmUp(id: String) = plan.days.flatMap { it.warmUp }.find { it.id == id }
    ?: Catalog.warmUps.find { it.id == id && Catalog.find(id) == null }

/** 计划里的动作，或者某天临时加的、换上的动作。 */
private fun AppData.trainedExercise(id: String): Exercise? =
    plan.days.flatMap { it.exercises }.find { it.id == id }
        ?: sessions.asReversed().flatMap { it.extra + it.swaps.values }.find { it.id == id }

/** 热身、动作库里的动作，以及已经从计划里去掉、只剩历史记录的动作。 */
private fun untrainedExercise(id: String, warmUp: WarmUpMove?, last: ExerciseLog?): Exercise {
    val known = Catalog.find(id) ?: last?.run {
        Exercise(id = exerciseId, name = name, type = type, minutes = minutes, weightType = weightType, perSide = perSide, hold = hold)
    }
    if (warmUp == null) return known ?: Exercise(id = id, name = id.removePrefix(CUSTOM_ID))
    return (known ?: Exercise(id = id, name = warmUp.name)).copy(name = warmUp.name, cues = listOfNotNull(warmUp.cue))
}

@Composable
private fun Records(store: Store, today: LocalDate, exercise: Exercise, history: List<Pair<String, ExerciseLog>>, openPast: (LocalDate) -> Unit) {
    val data = store.data
    if (history.isEmpty()) Block {
        Text("还没有记录", style = Type.heading)
        Hint(if (exercise.isCardio) "练完点一下右边的圈，就会记在这里。" else "做完一组就点右边的圈，重量和次数会记在这里。", Modifier.padding(top = 4.dp))
    }
    if (!exercise.isCardio) {
        data.best(exercise.id)?.let { best ->
            Section("最好成绩") {
                Text(best.text().unbroken(), style = Type.title)
                Hint(best.date.asMonthDay())
            }
        }
        val trend = remember(history) { trendOf(history.sameKindAsLast()) }
        if (trend != null && trend.points.size >= 2) Section(trend.title) {
            Hint(trend.note, Modifier.padding(bottom = 14.dp))
            LineChart(trend.points, trend.unit)
        }
        data.incrementOf(exercise)?.let { IncrementBlock(store, exercise, it) }
    }
    if (history.isNotEmpty()) RecordList(data, today, history, openPast)
}

private class Trend(val title: String, val note: String, val unit: String, val points: List<ChartPoint>)

/** 有重量就看重量，自重看次数，坚持类看秒数。一天练了两回只取最好的。 */
private fun trendOf(history: List<Pair<String, ExerciseLog>>): Trend? {
    fun points(value: (ExerciseLog) -> Double?) = history
        .mapNotNull { (date, log) -> value(log)?.let { ChartPoint(LocalDate.parse(date), it) } }
        .groupBy { it.date }.map { (date, same) -> ChartPoint(date, same.maxOf { it.value }) }.sortedBy { it.date }
    fun ExerciseLog.mostReps() = sets.filter { it.done }.maxOf { it.reps }.toDouble()

    val last = history.firstOrNull()?.second ?: return null
    val weighted = history.any { (_, log) -> (log.bestSet()?.weight ?: 0.0) > 0 }
    return when {
        last.hold -> Trend("时长变化", "每次坚持最久的一组", "秒", points { it.mostReps() })
        !weighted -> Trend("次数变化", "每次做得最多的一组", "次", points { it.mostReps() })
        // 自重动作没填重量就是没加重；其他动作没填是漏了，不能当成 0 画出来
        else -> Trend("重量变化", if (last.weightType == Exercise.PER_HAND) "每只的重量，取每次最重的一组" else "每次最重的一组", "kg", points { log ->
            log.bestSet()?.weight ?: 0.0.takeIf { log.weightType == Exercise.BODYWEIGHT }
        })
    }
}

/** 没填重量、或坚持类没加重时，只写次数或秒数。 */
private fun Best.text(): String {
    val reps = "${set.reps} ${repsUnit(log.perSide, log.hold)}"
    val noLoad = (set.weight ?: 0.0) == 0.0
    return if (noLoad && (log.hold || log.weightType != Exercise.BODYWEIGHT)) reps else "${formatWeight(set.weight, log.weightType)} × $reps"
}

@Composable
private fun IncrementBlock(store: Store, exercise: Exercise, step: Double) {
    var editing by remember { mutableStateOf(false) }
    Section("每次加重多少") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(if (step == 0.0) "不加重量" else (if (exercise.weightType == Exercise.PER_HAND) "每只 " else "") + "${formatNumber(step)} kg", style = Type.number)
                Hint(if (step == 0.0) "连续两次都做满，就提醒你每组多做几次。" else "连续两次都做满，就提醒你加这么多。")
            }
            SecondaryButton("改加重") { editing = true }
        }
    }
    if (!editing) return
    var text by remember { mutableStateOf(formatNumber(step)) }
    val value = text.toDoubleOrNull()?.takeIf { it <= 50 }
    Sheet("每次加重多少", { editing = false }) { close ->
        NumberField("加重", "kg", text, 0.5, { text = it }, from = step)
        Hint(if (value == null) "填 0 到 50 之间的数字。" else "看健身房最小能加多少。填 0 就不加重量，改成每组多做几次。")
        PrimaryButton("保存", enabled = value != null) {
            store.update { it.copy(increments = it.increments + (exercise.id to value!!)) }
            close()
        }
    }
}

@Composable
private fun RecordList(data: AppData, today: LocalDate, history: List<Pair<String, ExerciseLog>>, openPast: (LocalDate) -> Unit) = LongSection("过去的记录", history.size, RECENT, "次") { shown ->
    val colors = MiuixTheme.colorScheme
    history.take(shown).forEach { (day, log) ->
        val date = LocalDate.parse(day)
        val isRecord = remember(data, day, log) { data.isRecord(date, log) }
        Line()
        Row(
            Modifier.fillMaxWidth().clickable(enabled = date != today, onClickLabel = "看这一天") { openPast(date) }.heightIn(min = 60.dp).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text((if (date == today) "今天，" else "") + "${date.monthDay()} ${date.weekdayName()}", style = Type.item)
                Hint(log.summary().unbroken())
            }
            if (isRecord) {
                Icon(Icons.Filled.Star, null, Modifier.padding(start = 8.dp).size(16.dp), LocalHues.current.record.mark)
                Text("纪录", Modifier.padding(start = 3.dp), style = Type.small, color = LocalHues.current.record.onSoft)
            }
            if (date != today) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.padding(start = 4.dp).size(22.dp), colors.onSurfaceVariantActions)
        }
    }
}
