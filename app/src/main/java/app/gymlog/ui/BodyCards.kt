package app.gymlog.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.gymlog.data.*
import java.time.LocalDate
import kotlin.math.abs
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 能记的身体数据。身高不分日期。 */
enum class Body(val label: String, val unit: String, val range: ClosedFloatingPointRange<Double>, val step: Double, /** 一次都没填过时，加减从这里算起。 */ val usual: Double) {
    WEIGHT("体重", "kg", 20.0..300.0, 0.5, 65.0), HEIGHT("身高", "cm", 100.0..250.0, 1.0, 170.0), WAIST("腰围", "cm", 40.0..200.0, 0.5, 80.0)
}

private fun AppData.points(kind: Body): List<ChartPoint> = when (kind) {
    Body.WEIGHT -> weights.map { ChartPoint(LocalDate.parse(it.date), it.kg) }
    Body.WAIST -> waists.map { ChartPoint(LocalDate.parse(it.date), it.cm) }
    Body.HEIGHT -> emptyList()
}

private fun AppData.with(kind: Body, date: LocalDate, value: Double?) = when (kind) {
    Body.WEIGHT -> withWeight(date, value)
    Body.WAIST -> withWaist(date, value)
    Body.HEIGHT -> copy(heightCm = value)
}

@Composable
fun BodyCard(data: AppData, edit: (Body) -> Unit, openLog: (Body) -> Unit, openTests: () -> Unit, openTest: (String) -> Unit) = Section("身体") {
    val weights = data.points(Body.WEIGHT)
    val waists = data.points(Body.WAIST)
    val values: @Composable (Modifier) -> Unit = { modifier ->
        BodyValue(Body.WEIGHT, weights.lastOrNull()?.value, changeNote(weights, Body.WEIGHT), modifier, edit)
        BodyValue(Body.HEIGHT, data.heightCm, null, modifier, edit)
        BodyValue(Body.WAIST, waists.lastOrNull()?.value, changeNote(waists, Body.WAIST), modifier, edit)
    }
    // 字体放大后三个并排放不下，改成上下排
    if (LocalDensity.current.fontScale > 1.1f) Column { values(Modifier.fillMaxWidth()) }
    else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { values(Modifier.weight(1f)) }

    Line(Modifier.padding(top = 8.dp, bottom = 12.dp))
    Text("体重曲线", Modifier.padding(bottom = 8.dp), style = Type.item)
    if (weights.isEmpty()) Hint("记下第一次体重，曲线就从那天开始画。以前称过的也能补，选对应的日期就行。", Modifier.padding(bottom = 12.dp))
    else {
        RangedChart(weights, "kg")
        if (weights.size == 1) Hint("再记一次，就能连成线。", Modifier.padding(top = 6.dp))
    }
    LogButtons(Body.WEIGHT, weights, edit, openLog)

    if (waists.size >= 2) {
        Line(Modifier.padding(vertical = 14.dp))
        Text("腰围曲线", Modifier.padding(bottom = 8.dp), style = Type.item)
        RangedChart(waists, "cm")
        LogButtons(Body.WAIST, waists, edit, openLog)
    }
    LatestTest(data, openTests, openTest)
}

/** 曲线下面：再记一次，或者看全部、改以前的。 */
@Composable
private fun LogButtons(kind: Body, points: List<ChartPoint>, edit: (Body) -> Unit, openLog: (Body) -> Unit) = Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    SecondaryButton("记${kind.label}", Modifier.weight(1f)) { edit(kind) }
    if (points.isNotEmpty()) SecondaryButton("全部记录", Modifier.weight(1f)) { openLog(kind) }
}

private val RANGES = listOf("近 1 月" to 1L, "近 3 月" to 3L, "全部" to null)

/** 记了超过一个月，就能选看多久的。范围从最近一次往前算，隔了很久没记也不会是空的。 */
@Composable
private fun RangedChart(points: List<ChartPoint>, unit: String) {
    var range by rememberSaveable { mutableStateOf(RANGES.lastIndex) }
    val last = points.last().date
    val long = points.first().date < last.minusMonths(1)
    val from = RANGES[range].second?.takeIf { long }?.let(last::minusMonths)
    LineChart(if (from == null) points else points.filter { it.date >= from }, unit, LocalHues.current.body)
    if (long) Segmented(RANGES.map { it.first }, range, Modifier.padding(top = 10.dp)) { range = it }
}

private fun changeNote(points: List<ChartPoint>, kind: Body): String? {
    val (more, less) = if (kind == Body.WAIST) "粗" to "细" else "重" to "轻"
    val last = points.lastOrNull() ?: return null
    val previous = points.dropLast(1).lastOrNull() ?: return "${last.date.monthDay()}记录"
    val diff = last.value - previous.value
    return if (abs(diff) < 0.005) "和上次一样" else "${if (diff > 0) more else less}了 ${formatNumber(abs(diff))} ${kind.unit}"
}

@Composable
private fun BodyValue(kind: Body, value: Double?, note: String?, modifier: Modifier, edit: (Body) -> Unit) = Column(
    modifier.clip(FieldShape).clickable(onClickLabel = "修改${kind.label}") { edit(kind) }.heightIn(min = 46.dp).padding(vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp),
) {
    Hint(kind.label)
    if (value == null) Text("填${kind.label}", style = Type.item, color = MiuixTheme.colorScheme.onTertiaryContainer) else Figure(formatNumber(value), kind.unit)
    note?.let { Hint(it) }
}

/** 记一次体重、腰围，或者填身高。体重和腰围能选日期，以前的也能补、能改、能删。 */
@Composable
fun BodySheet(store: Store, today: LocalDate, kind: Body, on: LocalDate = today, onDismiss: () -> Unit) =
    Sheet(if (kind == Body.HEIGHT) "身高" else "记${kind.label}", onDismiss) { close ->
        val points = store.data.points(kind)
        fun saved(date: LocalDate) = if (kind == Body.HEIGHT) store.data.heightCm else points.find { it.date == date }?.value
        // 那天没记过，就先填上离它最近的一次，加减几下就行
        fun start(date: LocalDate) = (saved(date) ?: points.lastOrNull { it.date <= date }?.value ?: points.firstOrNull()?.value)?.let(::formatNumber).orEmpty()
        var date by rememberSaveable { mutableStateOf(on) }
        var text by rememberSaveable { mutableStateOf(start(on)) }
        var choosing by rememberSaveable { mutableStateOf(false) }
        val value = text.toDoubleOrNull()
        val valid = value != null && value in kind.range

        if (kind != Body.HEIGHT) {
            PickRow("哪天称的".takeIf { kind == Body.WEIGHT } ?: "哪天量的", (if (date == today) "今天，" else "") + "${date.monthDay()} ${date.weekdayName()}", choosing) { choosing = !choosing }
            if (choosing) MonthCalendar(today, points.map { it.date }.toSet(), selected = date, hue = LocalHues.current.body, spoken = { if (kind == Body.WEIGHT) "称过" else "量过" }) { picked ->
                // 已经改过数字的，换日期时要留着
                if (text == start(date)) text = start(picked)
                date = picked
                choosing = false
            }
        }
        NumberField(kind.label, kind.unit, text, kind.step, { text = it }, from = kind.usual)
        if (text.isNotEmpty() && !valid) Warn("${kind.label}填 ${formatNumber(kind.range.start)} 到 ${formatNumber(kind.range.endInclusive)} ${kind.unit}。")
        else if (kind == Body.WAIST) Hint("放松站着，绕肚脐一圈量。")
        PrimaryButton("保存", enabled = valid) { store.update { it.with(kind, date, value) }; close() }
        if (saved(date) != null) SecondaryButton(if (kind == Body.HEIGHT) "清空" else "删掉这天的", Modifier.fillMaxWidth()) { store.update { it.with(kind, date, null) }; close() }
    }

/** 每次称的体重、量的腰围，最近的在前，点一条能改能删。 */
@Composable
fun BodyLogPage(store: Store, today: LocalDate, kind: Body, onBack: () -> Unit) = SubPage("${kind.label}记录", onBack) {
    val points = store.data.points(kind)
    var editing by remember { mutableStateOf<LocalDate?>(null) }
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Margin).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Block {
            if (points.isEmpty()) Hint("还没有记录。") else RangedChart(points, kind.unit)
            PrimaryButton("记${kind.label}", Modifier.padding(top = 12.dp)) { editing = today }
        }
        if (points.isNotEmpty()) Block(padding = PaddingValues(horizontal = Inset, vertical = 4.dp)) {
            points.indices.reversed().forEach { i ->
                if (i < points.lastIndex) Line()
                val (date, value) = points[i]
                Row(
                    Modifier.fillMaxWidth().clip(FieldShape).clickable(onClickLabel = "修改") { editing = date }.heightIn(min = 56.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text((if (date.year == today.year) "" else "${date.year}年") + date.monthDay(), style = Type.item)
                        Hint(date.weekdayName())
                    }
                    if (i > 0) Hint(changeNote(points.take(i + 1), kind).orEmpty())
                    Figure(formatNumber(value), kind.unit)
                }
            }
        }
    }
    editing?.let { date -> BodySheet(store, today, kind, date) { editing = null } }
}
