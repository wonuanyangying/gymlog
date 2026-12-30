package app.gymlog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.gymlog.data.*
import java.time.LocalDate
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val WeightTypes = listOf(Exercise.PER_HAND to "每只哑铃", Exercise.TOTAL to "总重量", Exercise.BODYWEIGHT to "自重")

/** 改计划里的一个动作。每一项改了就存，没有另外的保存按钮。 */
@Composable
fun ExerciseEditor(store: Store, today: LocalDate, day: PlanDay, e: Exercise, edit: ((Plan) -> Plan) -> Unit, onSwap: () -> Unit, onDismiss: () -> Unit) = Sheet(e.name, onDismiss) { close ->
    fun change(by: (Exercise) -> Exercise) = edit { plan -> plan.editDay(day.weekday) { it.edit(e.id, by) } }
    if (e.isCardio) {
        SavedNumber("时间", "分钟", (e.minutes ?: 10).toDouble(), 5.0, 1..300) { v -> change { it.copy(minutes = v.toInt()) } }
        e.startIncline?.let { up -> SavedNumber("坡度", "%", up, 1.0, INCLINES, decimal = true) { v -> change { it.copy(incline = v) } } }
        e.startSpeed?.let { fast -> SavedNumber("速度", "km/h", fast, 0.5, SPEEDS, decimal = true) { v -> change { it.copy(speed = v) } } }
    } else StrengthFields(store, today, e, edit, ::change)
    Hint("改完这天约 ${day.estimatedMinutes()} 分钟" + (day.offText()?.let { "，$it" } ?: "") + "。")
    SecondaryButton("换成别的动作", Modifier.align(Alignment.CenterHorizontally), onSwap)
    PrimaryButton("改好了", onClick = close)
}

@Composable
private fun StrengthFields(store: Store, today: LocalDate, e: Exercise, edit: ((Plan) -> Plan) -> Unit, change: ((Exercise) -> Exercise) -> Unit) {
    val data = store.data
    val bodyweight = e.weightType == Exercise.BODYWEIGHT
    // 误点“自重”再点回来时，把原来的重量还回去
    val opened = remember { e }

    SavedNumber("组数", "组", e.sets.toDouble(), 1.0, 1..10) { v -> change { it.copy(sets = v.toInt()) } }
    RepsFields(e) { reps -> change { it.copy(reps = reps) } }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Hint("重量怎么算")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WeightTypes.forEach { (type, label) ->
                WeightChoice(label, e.weightType == type, Modifier.weight(1f)) {
                    change {
                        when {
                            type == Exercise.BODYWEIGHT -> it.copy(weightType = type, weight = emptyList())
                            it.weight.isEmpty() && opened.weightType != Exercise.BODYWEIGHT -> it.copy(weightType = type, weight = opened.weight)
                            else -> it.copy(weightType = type)
                        }
                    }
                }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        key(e.weightType) {
            SavedNumber(
                if (bodyweight) "负重" else "起始", "kg", e.weight.firstOrNull() ?: if (bodyweight) 0.0 else null,
                data.incrementOf(e)?.takeIf { it > 0 } ?: 1.0, 0..1000, decimal = true,
                onClear = { change { it.copy(weight = emptyList()) } },
            ) { v -> change { it.copy(weight = listOf(v)) } }
        }
        val last = data.lastLog(e)
        Hint(
            if (last != null) "你做过这个动作，上次是 ${last.summary()}。打卡时直接带出上次的重量，这里的起始重量用不上。"
            else "只在第一次做时用。做过一次以后，打卡时会带出上次的重量。",
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SavedNumber("加重", "kg", data.incrementOf(e) ?: 0.0, 0.5, 0..100, decimal = true) { v ->
            change { it.copy(increment = v) }
            // 单独记过的加重幅度优先于计划，不去掉的话这里改了没用
            store.update { it.copy(increments = it.increments - e.id) }
        }
        Hint("连续两次都做满，就提示加这么多。填 0 就改成提示多做几${if (e.hold) "秒" else "次"}。")
    }
    SavedNumber("休息", "秒", e.rest.toDouble(), 15.0, 0..600) { v -> change { it.copy(restSeconds = v.toInt()) } }

    Column {
        Toggle("左右分开做", e.perSide) { on -> change { it.copy(perSide = on) } }
        // 上周以前就做过的，开了也不会减组，不用摆着
        if (data.history(e.id, before = today.monday()).isEmpty()) Toggle("我没练过，第一周只做 2 组", data.newFlags[e.id] ?: e.isNew) { on ->
            // 没练过说的是动作，不是某一天，所以每天的都一起改；在今天页标过的也以这里为准
            edit { plan -> plan.copy(days = plan.days.map { d -> d.edit(e.id) { it.copy(isNew = on) } }) }
            store.update { it.copy(newFlags = it.newFlags - e.id).dropUntouched(today, e.id) }
        }
    }
}

/** 次数的下限和上限一起检查，凑成合理的一对才存。 */
@Composable
private fun RepsFields(e: Exercise, onSave: (List<Int>) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    var low by remember { mutableStateOf("${e.lower}") }
    var high by remember { mutableStateOf("${e.upper}") }
    val opened = remember { e }
    fun reps(from: String = low, to: String = high): List<Int>? =
        listOfNotNull(from.toIntOrNull(), to.toIntOrNull()).takeIf { it.size == 2 && it[0] >= 1 && it[1] <= 200 && it[0] <= it[1] }
    // 清空的那格先按打开时的算；和另一格凑不成对、或者超了范围，就整对还原，不留打到一半的数
    fun save() = onSave(reps(low.ifEmpty { "${opened.lower}" }, high.ifEmpty { "${opened.upper}" }) ?: opened.reps)
    val unit = repsUnit(e.perSide, e.hold)
    val step = if (e.hold) 5.0 else 1.0
    Hint(if (e.hold) "每组坚持多少秒" else "每组做几次")
    NumberField("最少", unit, low, step, { low = it; save() }, decimal = false, from = e.lower.toDouble())
    NumberField("最多", unit, high, step, { high = it; save() }, decimal = false, from = e.upper.toDouble())
    if (reps() == null) {
        val reversed = (low.toIntOrNull() ?: 0) > (high.toIntOrNull() ?: Int.MAX_VALUE)
        Warn((if (reversed) "最少比最多还大" else "填 1 到 200") + "，现在还按 ${e.lower}–${e.upper} 算。")
    }
}

/** 改了就存的数字。清空或超出范围时，还原成打开时的数，不能停在打到一半的那一位上。[start] 是空着时加减从几算起。 */
@Composable
internal fun SavedNumber(label: String, unit: String, saved: Double?, step: Double, range: IntRange, decimal: Boolean = false, start: Double = 0.0, onClear: () -> Unit = {}, onSave: (Double) -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        var text by remember { mutableStateOf(saved?.let(::formatNumber).orEmpty()) }
        val opened = remember { saved }
        fun value() = text.toDoubleOrNull()?.takeIf { it >= range.first && it <= range.last }
        NumberField(label, unit, text, step, {
            text = it
            (value() ?: opened)?.let(onSave) ?: onClear()
        }, decimal, from = saved ?: start)
        if (value() == null && (saved != null || text.isNotEmpty())) Warn("填 ${range.first} 到 ${range.last}" + (saved?.let { "，现在还按 ${formatNumber(it)} 算" } ?: "") + "。")
    }

@Composable
private fun WeightChoice(text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) = Box(
    modifier.clip(FieldShape).background(if (on) MiuixTheme.colorScheme.onBackground else MiuixTheme.colorScheme.secondaryContainer)
        .selectable(on, enabled = !on, role = Role.RadioButton, onClick = onClick).heightIn(min = 46.dp).padding(horizontal = 4.dp),
    contentAlignment = Alignment.Center,
) { Text(text, style = Type.body, textAlign = TextAlign.Center, color = if (on) MiuixTheme.colorScheme.background else MiuixTheme.colorScheme.onBackground) }
