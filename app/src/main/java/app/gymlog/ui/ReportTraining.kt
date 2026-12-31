package app.gymlog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import app.gymlog.data.*
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ReportBody(worked: Worked, groups: List<String>, ongoing: Boolean) = Block {
    val heat = remember(worked, groups, ongoing) { ReportMuscles(worked, groups, ongoing) }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("练了哪里", style = Type.heading)
        Row(Modifier.clearAndSetSemantics { contentDescription = "颜色越深，练的组数越多" },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Hint("少")
            Spacer(Modifier.size(44.dp, 6.dp).background(Brush.horizontalGradient(listOf(HelpingMuscle, WorkingMuscle)), CircleShape))
            Hint("多")
        }
    }
    StillBody(heat.lit, "正面和背面的肌肉图，橙红色标出练到的部位，灰色是没有记录的部位", Modifier.padding(vertical = 10.dp))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < 285.dp * LocalDensity.current.fontScale
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            heat.parts.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { part ->
                        Row(Modifier.weight(1f).clearAndSetSemantics { contentDescription = "${part.name}，${part.count}" },
                            horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Dot(if (part.light == 0f) RestingMuscle else lerp(HelpingMuscle, WorkingMuscle, part.tint))
                            if (stacked) Column { Text(part.name, style = Type.item); Hint(part.count) }
                            else { Text(part.name, Modifier.weight(1f), style = Type.small); Hint(part.count) }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
    heat.summary.takeIf { it.isNotEmpty() }?.let { Text(it, Modifier.padding(top = 12.dp), style = Type.body) }
    worked.notes(listDates = false).forEach { Hint(it, Modifier.padding(top = 4.dp)) }
}

@Composable
internal fun ReportGains(gains: List<Gain>, open: (String) -> Unit) = Section("进步了多少") {
    gains.take(REPORT_GAIN_LIMIT).forEach { gain ->
        val text = remember(gain) { GainText(gain) }
        val hue = LocalHues.current.training
        val shape = RoundedCornerShape(14.dp)
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp).clip(shape).background(MiuixTheme.colorScheme.secondaryContainer)
            .clickable(role = Role.Button, onClickLabel = "看这个动作的记录") { open(gain.id) }
            .clearAndSetSemantics { contentDescription = listOf(gain.name, text.each, "从 ${text.before} ${text.unit} 到 ${text.after} ${text.unit}", "增加 ${text.change.removePrefix("+")}")
                .filter(String::isNotEmpty).joinToString("，").replace("kg", "公斤") }
            .padding(8.dp)) {
            val stacked = maxWidth < 260.dp * LocalDensity.current.fontScale
            val result = buildAnnotatedString {
                append("${text.before} → ")
                withStyle(SpanStyle(fontSize = 1.25.em, fontWeight = FontWeight.Bold)) { append(text.after) }
                append(" ${text.unit}")
            }
            val width = maxWidth
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MoveThumb(demoOf(gain.id, gain.name) ?: gain.id, gain.name, Modifier.size(44.dp).clip(CircleShape))
                Column(Modifier.weight(1f)) {
                    Text(gain.name, style = Type.item)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (text.each.isNotEmpty()) Hint(text.each)
                        Text(text.change, Modifier.background(hue.soft, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp), style = Type.small, color = hue.onSoft)
                    }
                    if (stacked) Text(result, style = Type.body)
                }
                if (!stacked) Text(result, Modifier.widthIn(max = width * .42f), style = Type.body)
            }
        }
    }
    moreGainsText(gains.size)?.let { Hint(it, Modifier.padding(top = 8.dp)) }
}
