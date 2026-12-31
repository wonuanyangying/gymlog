package app.gymlog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gymlog.data.Guide
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 一排能选的标签，例如动作库的部位。 */
@Composable
fun Choice(
    text: String, selected: Boolean, modifier: Modifier = Modifier, idle: Color = MiuixTheme.colorScheme.surfaceContainer, inset: Dp = 16.dp, onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier.clip(FieldShape).background(if (selected) colors.primary else idle)
            .selectable(selected, role = Role.Tab, onClick = onClick).heightIn(min = 46.dp).padding(horizontal = inset),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.item, color = if (selected) colors.onPrimary else colors.onSurface, textAlign = TextAlign.Center) }
}

/** 示范下面的一行小标签，例如“部位 胸”。值为空的不显示。 */
@Composable
fun Tags(tags: List<Pair<String, String?>>) {
    val shown = tags.filter { !it.second.isNullOrBlank() }
    if (shown.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        shown.forEach { (label, value) ->
            Row(
                Modifier.background(MiuixTheme.colorScheme.surfaceContainer, FieldShape).padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Hint(label)
                Text(value!!, style = Type.small)
            }
        }
    }
}

fun Guide.hasText() = listOf(primary, secondary, feel, tip).any { it.isNotBlank() } ||
    listOf(setup, steps, force, standard, mistakes).any { it.isNotEmpty() }

/** 完整的动作说明，一个话题一张卡片，没写的不显示。 */
@Composable
fun GuideSections(guide: Guide, hasMove: Boolean) {
    val colors = MiuixTheme.colorScheme
    // 拉伸是把肌肉拉开，泡沫轴是压着肌肉滚，都不是用力，叫法要换
    val stretch = guide.part == "拉伸" || guide.id == "slant-calf" // 斜板拉小腿归在热身里，做的也是拉伸
    val roll = "泡沫轴" in guide.gear
    val main = if (stretch) "主要拉开" else if (roll) "主要滚到" else "主要发力"
    // 不写“顺带练到”：里面有只是绷着、搭把手的，“练了哪里”那边不算练到
    val also = if (stretch) "顺带拉到" else "顺带用力"
    if (guide.primary.isNotBlank() || guide.secondary.isNotBlank()) Section(if (stretch) "拉哪里" else if (roll) "滚哪里" else "练哪里") {
        if (guide.primary.isNotBlank()) Muscle(main, guide.primary, WorkingMuscle, Type.heading)
        if (guide.secondary.isNotBlank()) Muscle(also, guide.secondary, HelpingMuscle)
        if (hasMove && guide.primary.isNotBlank()) {
            Line(Modifier.padding(top = 8.dp, bottom = 10.dp))
            Hint(if (guide.secondary.isBlank()) "3D 里橙红色的，就是${main}的地方。" else "3D 里橙红色的是${main}的地方，浅橙色的是${also}的。")
        }
    }
    Points("先准备好", guide.setup, colors.onSurfaceVariantActions)
    if (guide.steps.isNotEmpty()) Section("标准动作") {
        guide.steps.forEachIndexed { i, step -> Step(i + 1, step, isLast = i == guide.steps.lastIndex) }
    }
    Points(if (stretch || roll) "怎么用力" else "怎么发力", guide.force, colors.primary)
    if (guide.standard.isNotEmpty()) Section("做对了吗") {
        guide.standard.forEach { IconLine(Icons.Filled.Check, it, LocalHues.current.right) }
    }
    if (guide.feel.isNotBlank()) Section("哪里该有感觉") { Text(guide.feel, style = Type.body) }
    if (guide.mistakes.isNotEmpty()) Section("常见错误") {
        guide.mistakes.forEach { IconLine(Icons.Filled.Close, it, LocalHues.current.wrong) }
    }
    if (guide.tip.isNotBlank()) Section("新手提示") { IconLine(Icons.Filled.Info, guide.tip, LocalHues.current.tip) }
}

/** 一行一个要点。列表为空就整块不显示。 */
@Composable
fun Points(title: String, lines: List<String>, dot: Color = MiuixTheme.colorScheme.primary) {
    if (lines.isEmpty()) return
    Section(title) {
        lines.forEach { line ->
            Leading({ Box(Modifier.size(7.dp).background(dot, CircleShape)) }, Modifier.padding(vertical = 5.dp)) { Text(line, style = Type.body) }
        }
    }
}

/** 3D 里主要发力的橙红和顺带用力的浅橙，说明里、“练了哪里”里的圆点用同样的颜色。 */
internal val WorkingMuscle = Color(0xFFE2571F)
internal val HelpingMuscle = Color(0xFFF0B48C)

/** 一行：圆点、小标题和是哪几块肌肉。 */
@Composable
internal fun Muscle(label: String, text: String, dot: Color, style: TextStyle = Type.body) =
    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(12.dp).background(dot, CircleShape))
        Column(Modifier.weight(1f)) {
            Hint(label)
            Text(text, style = style)
        }
    }

/** 编号徽章，步骤之间用细线连起来。 */
@Composable
private fun Step(number: Int, text: String, isLast: Boolean) {
    val colors = MiuixTheme.colorScheme
    Leading(
        {
            Box(Modifier.size(scaled(BADGE)).background(colors.primary, CircleShape), contentAlignment = Alignment.Center) {
                Text("$number", style = Type.small, color = colors.onPrimary)
            }
        },
        Modifier.fillMaxWidth().drawBehind {
            val x = BADGE.sp.toPx() / 2
            if (!isLast) drawLine(colors.outline, Offset(x, BADGE.sp.toPx() + 6.dp.toPx()), Offset(x, size.height), 1.5.dp.toPx())
        }.padding(top = 4.dp, bottom = if (isLast) 2.dp else 12.dp),
    ) { Text(text, style = Type.body) }
}

@Composable
internal fun IconLine(icon: ImageVector, text: String, hue: Hue) = Leading(
    {
        Box(Modifier.size(scaled(BADGE)).background(hue.soft, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(scaled(15)), hue.onSoft)
        }
    },
    Modifier.padding(vertical = 6.dp),
) { Text(text, style = Type.body) }

/** 徽章的大小按 sp 算，跟着系统字体一起放大，始终和第一行字对齐。 */
private const val BADGE = 24

@Composable
internal fun scaled(sp: Int) = with(LocalDensity.current) { sp.sp.toDp() }

/** 左边一个标记，右边一段文字。各张卡片的标记一样宽，文字上下对齐成一条线。 */
@Composable
private fun Leading(mark: @Composable () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(scaled(BADGE)), contentAlignment = Alignment.Center) { mark() }
        Box(Modifier.weight(1f)) { content() }
    }
