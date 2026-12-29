package app.gymlog.ui

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.pressable

/** 打上、取消时震一下。安卓 14 以前没有专门的震法，用长按的代替。 */
fun HapticFeedback.toggled(on: Boolean) = performHapticFeedback(
    when {
        Build.VERSION.SDK_INT < 34 -> HapticFeedbackType.LongPress
        on -> HapticFeedbackType.ToggleOn
        else -> HapticFeedbackType.ToggleOff
    },
)

/** 从抬手到勾画完。做完最后一组时，卡片至少等这么久再收起。 */
const val DONE_MS = 480

private val Sweep = CubicBezierEasing(0.45f, 0.05f, 0.15f, 1f)
private val Draw = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

/**
 * 做完了点一下：圈合上、填满、画出勾。点击区 68×60。
 * mark 是没做完时圈里的字：第几组、第几步，有氧只有一组就是 1，挑动作时是“+”。next 是接下来该做的那一个。
 * idle 是没轮到时的底色；hue 是哪类内容的颜色。
 */
@Composable
fun DoneMark(
    done: Boolean, label: String, mark: String?, next: Boolean, idle: Color,
    hue: Hue = LocalHues.current.training, onToggle: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.92f else 1f, if (pressed) tween(80) else spring(0.6f, 800f), label = "press")
    val focus by animateFloatAsState(if (next) 1f else 0f, tween(200, if (next) 220 else 0), label = "focus")

    val t = updateTransition(done, label = "done")
    val sweep by t.animateFloat({ if (targetState) tween(220, 0, Sweep) else snap(210) }, label = "sweep") { if (it) 1f else 0f }
    val fill by t.animateFloat({ if (targetState) tween(150, 140, FastOutSlowInEasing) else tween(170, 30, FastOutSlowInEasing) }, label = "fill") { if (it) 1f else 0f }
    val tint by t.animateFloat({ if (targetState) snap() else tween(140, 70, FastOutSlowInEasing) }, label = "tint") { if (it) 1f else 0f }
    val tick by t.animateFloat({ if (targetState) tween(170, 250, Draw) else snap(210) }, label = "tick") { if (it) 1f else 0f }
    val tickAlpha by t.animateFloat({ if (targetState) snap() else tween(80, 0, FastOutSlowInEasing) }, label = "tickAlpha") { if (it) 1f else 0f }
    val text by t.animateFloat({ if (targetState) tween(110, 0, FastOutSlowInEasing) else tween(120, 110, FastOutSlowInEasing) }, label = "text") { if (it) 0f else 1f }
    // 只在手点的那一下弹，滚回来、重新进页面都不弹
    val bump = remember { Animatable(0f) }
    val halo = remember { Animatable(0f) }

    Box(
        Modifier.size(68.dp, 60.dp)
            // 列表里的点击默认要等一会儿才算按下，轻点就看不到反馈；pressable 立刻算
            .pressable(source, delay = null)
            .toggleable(done, interactionSource = null, indication = null, role = Role.Checkbox) { on ->
                haptic.toggled(on)
                if (on) {
                    scope.launch {
                        bump.snapTo(0f)
                        bump.animateTo(0f, keyframes { delayMillis = 200; durationMillis = 300; 0f at 0 using LinearOutSlowInEasing; 1f at 110 using FastOutSlowInEasing })
                    }
                    scope.launch { halo.snapTo(0f); halo.animateTo(1f, tween(320, 230, LinearOutSlowInEasing)); halo.snapTo(0f) }
                }
                onToggle()
            }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.CenterEnd,
    ) {
        Box(
            Modifier.padding(end = 6.dp).size(40.dp)
                .graphicsLayer { val s = press * (1f + 0.08f * bump.value); scaleX = s; scaleY = s }
                .drawWithCache {
                    val r = size.width / 2
                    val mid = size.center
                    val ring = 3.5.dp.toPx()
                    val u = 1.06.dp.toPx()
                    val whole = Path().apply {
                        moveTo(mid.x - 7.4f * u, mid.y + 0.5f * u)
                        lineTo(mid.x - 2.2f * u, mid.y + 5.5f * u)
                        lineTo(mid.x + 7.6f * u, mid.y - 5.4f * u)
                    }
                    val measure = PathMeasure().apply { setPath(whole, false) }
                    val part = Path()
                    val pen = Stroke(3.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    onDrawBehind {
                        val accent = hue.fill
                        val h = halo.value
                        if (h > 0f && h < 1f) drawCircle(accent, r + 8.dp.toPx() * h, alpha = 0.30f * (1 - h), style = Stroke(lerp(3f, 1f, h).dp.toPx()))
                        // 没做完的底：有字就是一个浅色圆，没字就只画圈，不留一块光秃秃的灰
                        if (mark != null || next) drawCircle(lerp(idle, hue.soft, focus), r - 0.4.dp.toPx())
                        else drawCircle(colors.outline, r - ring / 2, style = Stroke(ring))
                        if (focus > 0f) drawCircle(accent, r - ring / 2, alpha = hue.ring * focus, style = Stroke(ring))
                        // 圈从 12 点合上，再往里长满
                        if (fill > 0.95f && sweep > 0.99f) drawCircle(accent, r, alpha = tint)
                        else if (sweep > 0f) {
                            val w = lerp(ring, r, fill)
                            val inset = w / 2
                            drawArc(accent, -90f, 360f * sweep, false, Offset(inset, inset), Size(size.width - w, size.height - w), tint, Stroke(w, cap = StrokeCap.Round))
                        }
                        if (tick > 0f && tickAlpha > 0f) {
                            part.rewind()
                            measure.getSegment(0f, measure.length * tick, part, true)
                            drawPath(part, hue.on, tickAlpha, pen)
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (mark != null) Text(
                mark, Modifier.clearAndSetSemantics {}.graphicsLayer { alpha = text; val s = lerp(0.72f, 1f, text); scaleX = s; scaleY = s },
                style = Type.heading, color = lerp(colors.onSurfaceVariantSummary, hue.onSoft, focus),
            )
        }
    }
}
