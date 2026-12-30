package app.gymlog.ui

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import app.gymlog.data.AppData
import app.gymlog.data.Store
import app.gymlog.data.formatClock
import app.gymlog.data.formatDuration
import app.gymlog.data.secondsOn
import app.gymlog.system.phone
import java.time.LocalDate
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val BallSize = 64.dp
private val RingWidth = 3.5.dp
/** 离屏幕左右两边、离面板上沿都留一点。 */
private val Edge = 6.dp

/** 上面让出标题和返回按钮，下面让出底部导航和“加 3 个动作”这类大按钮：停在哪都压不到它们，换页面也不用挪。 */
private val TopRoom = 60.dp
private val BottomRoom = 78.dp

/** 松手时往旁边甩了一下的，算它还会再滑这么久。 */
private const val GLIDE_SECONDS = 0.12f

/** 点了球以后这么久以内，再点同一个地方都算手快多点的，和计时条上连点两下的算法一样。 */
private const val TAP_AGAIN_MS = 800L

/** 球停在哪：靠左还是靠右，[down] 是从上到下几分之几。不记像素，分屏、改了显示大小也还是那个位置。没拖过就在左下角，计时条上写时间的地方。 */
data class BallSpot(val right: Boolean = false, val down: Float = 1f)

/** 球能待的范围，量的都是球的左上角。[lowest] 是现在最低能到哪，键盘、面板弹出来时比 [bottom] 高。 */
class BallArea(private val left: Float, private val right: Float, private val top: Float, private val bottom: Float, private val lowest: Float = bottom) {
    fun at(spot: BallSpot) = Offset(if (spot.right) right else left, top + (bottom - top) * spot.down)
    fun keep(at: Offset) = Offset(at.x.coerceIn(left, right), at.y.coerceIn(top, lowest))

    /** 松手以后靠到近的一边，不留在中间挡内容；高低就是松手的地方。[flick] 是松手那一刻左右的快慢，每秒多少像素。 */
    fun land(at: Offset, flick: Float) = BallSpot(
        right = at.x + flick * GLIDE_SECONDS > (left + right) / 2,
        down = if (bottom > top) (keep(at).y - top) / (bottom - top) else 1f,
    )
}

/**
 * 按屏幕大小算出球能待的范围。[keyboard]、[sheet] 是键盘、面板的上沿，没弹出来就是 [height]。
 * 它们会盖住球，让到上面才一直看得到；键盘上面还顶着“加 3 个动作”这类大按钮，照样让开。
 */
fun Density.ballArea(width: Float, height: Float, keyboard: Float = height, sheet: Float = height): BallArea {
    val top = TopRoom.toPx()
    fun above(line: Float) = (line - BallSize.toPx()).coerceAtLeast(top)
    val bottom = above(height - BottomRoom.toPx())
    return BallArea(Edge.toPx(), width - (BallSize + Edge).toPx(), top, bottom, minOf(bottom, above(minOf(keyboard - BottomRoom.toPx(), sheet - Edge.toPx()))))
}

/** 拖到哪就一直在哪，下次练也是。 */
private var Context.ballSpot: BallSpot
    get() = BallSpot().let { BallSpot(phone.getBoolean("ballRight", it.right), phone.getFloat("ballDown", it.down).takeIf { down -> down in 0f..1f } ?: it.down) }
    set(value) = phone.edit().putBoolean("ballRight", value.right).putFloat("ballDown", value.down).apply()

/** 球上写的数从哪来：练了多久、有氧还剩多少看 [data] 里 [day] 这天的，歇到 [endsAt]。 */
private data class Face(val data: AppData, val day: LocalDate, val endsAt: Long?)

/** 有球的时候，“我的”“计划”这些有底栏的页面底下多留一截，最后一行才滚得到球上面。 */
fun AppData.ballRoom() = if (timer != null || cardio != null) 60.dp else 0.dp

/**
 * 离开今天页以后，计时收成一个球，挂在所有页面上面。平时写练了多久，组间休息、有氧倒数时写还剩多少。
 * 点一下回到今天；能拖，松手靠到近的一边。[away] 是现在不在今天页。
 */
@Composable
fun TimerBall(store: Store, today: LocalDate, rest: RestClock, away: Boolean, onClick: () -> Unit) {
    // 前几天忘了停的不算，那个由今天页来问
    val timer = store.data.timer?.takeIf { it.date == today.toString() }
    val cardio = store.data.cardio?.takeIf { it.date == today.toString() }
    val show = away && (timer != null || rest.endsAt != null || cardio != null)
    val out = animateFloatAsState(if (show) 1f else 0f, tween(PAGE_MS, easing = PageEasing), label = "ball")
    val gone by remember { derivedStateOf { out.value == 0f } }
    // 收走的那一下还在画，内容要留着，不能先变成 00:00
    var face by remember { mutableStateOf(Face(store.data, today, rest.endsAt)) }
    if (show) face = Face(store.data, today, rest.endsAt)
    // 点了球以后手快多点的一下，会落到球底下刚露出来的“停止”上：球刚才待的那一块，过一会儿再收点击
    var tapped by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(tapped) { if (tapped != null) { delay(TAP_AGAIN_MS); tapped = null } }
    if (!show && gone && tapped == null) return

    val context = LocalContext.current
    val density = LocalDensity.current
    var spot by remember { mutableStateOf(context.ballSpot) }
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(bars)) {
        val height = constraints.maxHeight.toFloat()
        val keyboard = height - (WindowInsets.ime.getBottom(density) - bars.getBottom(density)).coerceAtLeast(0)
        val sheet by animateFloatAsState(coveredFrom?.minus(bars.getTop(density)) ?: height, spring(0.9f, 350f), label = "ball sheet")
        val area = density.ballArea(constraints.maxWidth.toFloat(), height, keyboard, sheet)
        val home = area.at(spot)
        var here by remember { mutableStateOf(home) }
        var held by remember { mutableStateOf(false) }
        // 松了几次手。滑一点就抬起时，held 会在一帧里变过去又变回来，靠它才会贴回边上
        var drops by remember { mutableIntStateOf(0) }
        var placed by remember { mutableStateOf<LayoutCoordinates?>(null) }
        val room by rememberUpdatedState(area)
        // 还没长好就碰到的，是刚才点别处多出来的一下，不理
        fun grown() = out.value == 1f
        LaunchedEffect(home, held, drops) { if (!held) animate(Offset.VectorConverter, here, home, animationSpec = spring(0.8f, 380f)) { to, _ -> if (!held) here = to } }

        tapped?.let { Box(Modifier.offset { it.round() }.size(BallSize).ignoreTouches(true)) }
        if (show || !gone) Box(
            Modifier
                // 从计时条写时间的地方长出来，回去时也收到那里
                .offset { lerp(area.at(BallSpot()), area.keep(here), out.value).round() }
                .graphicsLayer { scaleX = out.value; scaleY = out.value }
                .size(BallSize)
                // 贴着屏幕边，从球上开始划的不算系统的“返回”
                .systemGestureExclusion()
                .shadow(6.dp, CircleShape)
                .onPlaced { placed = it }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (!grown()) return@awaitEachGesture
                        // 手指的位置一律换算到整屏上。球跟着手指走，手指在球里几乎不动，有的移动系统会当成没动、不通知；draggable 给的快慢也会把球走的算进去
                        fun PointerInputChange.onScreen() = placed!!.localToRoot(position)
                        val grip = down.onScreen() - room.keep(here)
                        val speed = VelocityTracker()
                        var finger = Offset.Zero
                        fun follow(change: PointerInputChange) {
                            change.consume()
                            finger = change.onScreen()
                            speed.addPosition(change.uptimeMillis, finger)
                            here = room.keep(finger - grip)
                        }
                        val moved = awaitTouchSlopOrCancellation(down.id) { change, _ -> held = true; follow(change) } ?: return@awaitEachGesture
                        val lifted = drag(moved.id, ::follow)
                        // 抬手也算一下：拖到位、停稳了才松手的，不是甩
                        currentEvent.changes.firstOrNull()?.let { speed.addPosition(it.uptimeMillis, finger) }
                        spot = room.land(here, if (lifted) speed.calculateVelocity().x else 0f)
                        context.ballSpot = spot
                        held = false
                        drops++
                    }
                },
        ) { BallFace(face, rest) { if (grown()) { tapped = area.keep(here); onClick() } } }
    }
}

/** 球面：外面一圈是还剩多少，没在倒数的时候是满的；到点了整个球变色。 */
@Composable
private fun BallFace(face: Face, rest: RestClock, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val bar = LocalHues.current.bar
    val now by rememberNow(face.data.timer)
    val seconds = face.data.secondsOn(face.day.toString(), now)
    val cardio = face.data.cardio?.takeIf { face.endsAt == null && it.date == face.day.toString() }
    val left = (face.endsAt ?: cardio?.endsAt)?.let { restLeft(it) } ?: cardio?.left
    val over = left != null && left <= 0
    val part by animateFloatAsState(if (left == null) 1f else (left / ((cardio?.seconds ?: rest.totalSeconds) * 1000f)).coerceIn(0f, 1f), tween(1000, easing = LinearEasing), label = "ball ring")
    val fill by animateColorAsState(if (over) colors.primary else colors.surfaceContainer, label = "ball fill")
    val says = when {
        left == null -> "已经练了 ${formatDuration(seconds)}"
        over -> if (cardio != null) "${cardio.name}，时间到" else "休息好了，开始下一组"
        cardio != null -> cardio.says(restSeconds(left))
        else -> "组间休息，还剩 ${restSeconds(left)} 秒"
    }
    Box(
        Modifier.fillMaxSize().background(fill)
            .clickable(role = Role.Button, onClickLabel = "回到今天", onClick = onClick).clearAndSetSemantics { contentDescription = says }
            .drawBehind { if (!over) { ring(listOf(colors.secondary), 1f); ring(bar, part) } },
        contentAlignment = Alignment.Center,
    ) {
        if (over) Text(if (cardio != null) "时间\n到了" else "休息\n好了", style = Type.item.sized(15.dp), color = colors.onPrimary, textAlign = TextAlign.Center)
        else Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val time = formatClock(left?.let(::restSeconds) ?: seconds)
            Text(if (left == null) "已练" else if (cardio == null) "休息" else if (cardio.endsAt == null) "暂停" else "有氧", style = Type.tiny.sized(11.dp), color = colors.onSurfaceVariantSummary, maxLines = 1)
            // 过了一小时是 1:02:05，要小一号才放得下
            Text(time, style = Type.clock.sized(if (time.length > 5) 13.dp else 17.dp), color = colors.onSurface, maxLines = 1, softWrap = false)
        }
    }
}

/** 球就这么大，字跟着球走，不跟系统字号。 */
@Composable
private fun TextStyle.sized(size: Dp) = copy(fontSize = with(LocalDensity.current) { size.toSp() })

/** 从 12 点起顺时针画 [part] 这么多。几种颜色就平分整圈，剩得越少，露出来的颜色越少。 */
private fun DrawScope.ring(colors: List<Color>, part: Float) {
    val width = RingWidth.toPx()
    val each = 360f / colors.size
    colors.forEachIndexed { i, color ->
        val sweep = (360f * part - each * i).coerceIn(0f, each)
        if (sweep > 0f) drawArc(
            color, each * i - 90f, sweep, false, Offset(width / 2, width / 2), Size(size.width - width, size.height - width),
            style = Stroke(width, cap = if (colors.size == 1) StrokeCap.Round else StrokeCap.Butt),
        )
    }
}
