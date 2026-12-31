package app.gymlog.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import app.gymlog.data.*
import app.gymlog.system.Counting
import app.gymlog.system.RestService
import app.gymlog.system.askedBackground
import app.gymlog.system.backgroundTip
import app.gymlog.system.getsFrozen
import app.gymlog.system.openAppSettings
import app.gymlog.system.vibrateRestOver
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val DOUBLE_TAP_MS = 800L

/** 自动开表时按钮刚变成“停止”，留一点时间防误点。 */
private const val JUST_STARTED_MS = 1500L

internal class TimerButtonTaps {
    private var changedAt = 0L

    fun accept(now: Long, stopping: RunningTimer? = null): Boolean {
        if (stopping?.auto == true && now - stopping.startedAt in 0..JUST_STARTED_MS) return false
        // 只记真的按下去的那一下。手机时间往回调时也不能一直拦着。
        if (now - changedAt in 0..DOUBLE_TAP_MS) return false
        changedAt = now
        return true
    }
}

/** 固定在“今天”底部，拇指够得着，滚动时也一直在。忘了停时调 askForgotten，由 App 统一问，免得问两遍；休息日调 pickDay 挑练什么。 */
@Composable
fun TimerBar(store: Store, today: LocalDate, rest: RestClock, askForgotten: () -> Unit, pickDay: () -> Unit) {
    val data = store.data
    val running = data.timer != null
    val now by rememberNow(data.timer)
    val seconds = data.secondsOn(today.toString(), now)
    var editing by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // 停止、继续、开始在同一个位置，连点两下不能刚停又开始
    val taps = remember { TimerButtonTaps() }
    fun act(stopping: RunningTimer? = null, change: (Long) -> Unit) {
        val time = System.currentTimeMillis()
        if (taps.accept(time, stopping)) change(time)
    }
    Column(Modifier.padding(horizontal = Margin)) {
        val cardio = data.cardio?.takeIf { it.date == today.toString() }
        BackgroundNotice(counting = rest.endsAt != null || cardio != null)
        rest.endsAt?.let { RestBar(rest, it) } ?: cardio?.let { CardioBar(store, it) }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 66.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when {
                // 前几天忘了停、又没理会面板：不能摆一个不走的 00:00
                running && data.timer!!.date != today.toString() -> {
                    Text("${data.timer.date.asMonthDay()}忘了点停止", Modifier.weight(1f), style = Type.item)
                    SecondaryButton("补上时长", onClick = askForgotten)
                }
                running -> {
                    // 上面可能还有一个休息的倒计时，写清这个是什么
                    Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = "已经练了 ${formatDuration(seconds)}" }) {
                        Hint("已经练了")
                        Text(formatClock(seconds), style = Type.clock, maxLines = 1)
                    }
                    PrimaryButton("停止", Modifier.width(120.dp)) {
                        // 忘了停的，先问练了多久，不能把中间的时间都算进去
                        act(store.data.timer ?: return@PrimaryButton) { time ->
                            // 不练了，组间休息不用再数，走到一半的有氧按走了多久记下来
                            rest.stop()
                            store.update { it.endCardio(time) }
                            if (store.data.run { timerForgotten(today, time) || stoppedLate(time) }) askForgotten()
                            else {
                                store.update { it.stopTimer(time) }
                                if (today.toString() !in store.data.durations) context.toast("不到 1 分钟，没有记")
                            }
                        }
                    }
                }
                seconds > 0 -> {
                    Column(Modifier.weight(1f).clip(FieldShape).clickable(onClickLabel = "改时长", role = Role.Button) { editing = true }.padding(vertical = 8.dp)) {
                        Text("今天练了 ${formatDuration(seconds)}", style = Type.item)
                        Hint("记错了点这里改")
                    }
                    SecondaryButton("继续计时") { act { time -> store.update { it.startTimer(today, time) } } }
                }
                // 没点开始就练上了：说一声，也能练完再补
                data.hasRecord(today) -> {
                    Column(Modifier.weight(1f)) {
                        Text("还没计时", style = Type.item)
                        Hint("练完再填也行")
                    }
                    SecondaryButton("开始计时") { act { time -> store.update { it.startTimer(today, time) } } }
                    SecondaryButton("填用时") { editing = true }
                }
                // 休息日没有动作，光走表没有意义，先挑练什么
                data.dayFor(today) == null -> PrimaryButton("今天想练？挑一天的内容", onClick = pickDay)
                else -> PrimaryButton("开始锻炼") { act { time -> store.update { it.startTimer(today, time) } } }
            }
        }
    }
    if (editing) TodayMinutesSheet(store, today) { editing = false }
}

/** 改今天练了多久。 */
@Composable
internal fun TodayMinutesSheet(store: Store, today: LocalDate, onDismiss: () -> Unit) {
    val minutes = remember { ((store.data.durations[today.toString()] ?: 0) / 60).toInt() }
    MinutesSheet("今天练了多久", "", if (minutes > 0) minutes else SESSION_MINUTES, if (minutes > 0) "删掉时长" else "不记时长", onDismiss) { minutes ->
        store.update { it.withDuration(today.toString(), minutes, today) }
    }
}

/** 计时的时候每秒走一次的当前时间；没在计时就停在刚才。 */
@Composable
internal fun rememberNow(timer: RunningTimer?): State<Long> = produceState(System.currentTimeMillis(), timer) {
    while (true) {
        value = System.currentTimeMillis()
        if (timer == null) break
        delay(1000 - value % 1000)
    }
}

/** 会冻住后台 app 的手机，头一次歇的时候先说清楚去哪里允许，只主动说这一次；后来真的没震，再说一次。 */
@Composable
private fun BackgroundNotice(counting: Boolean) {
    val context = LocalContext.current
    var asked by remember { mutableStateOf(context.askedBackground) }
    val again = RestService.wasFrozen
    if (!again && !(counting && !asked && context.getsFrozen())) return
    fun close() { asked = true; context.askedBackground = true; RestService.wasFrozen = false }
    Box(Modifier.padding(top = 10.dp)) {
        Notice((if (again) "刚才到点没震，是手机把 app 冻住了。" else "锁屏或切走几秒后，手机会冻住这个 app，到点了不会震。") + "去设置里${context.backgroundTip()}，就好了。") {
            PageButton("去设置") { close(); context.openAppSettings() }
            PageButton(if (again) "知道了" else "不用了") { close() }
        }
    }
}

/** 到点以后，“休息好了”再显示这么久。 */
private const val REST_OVER_MS = 6000L

private const val SKIP_MS = 350L

/** 还要歇多少毫秒，每秒走一次；到点以后不再走，是 0 或负数。 */
@Composable
internal fun restLeft(endsAt: Long): Long {
    val now by produceState(System.currentTimeMillis(), endsAt) {
        value = System.currentTimeMillis()
        while (value < endsAt) {
            delay((endsAt - value - 1) % 1000 + 1)
            value = System.currentTimeMillis()
        }
    }
    return endsAt - now
}

/** 不满一秒的算一秒，到点那一刻才是 0。 */
internal fun restSeconds(left: Long) = (left + 999) / 1000

/** 组间休息：剩余时间和进度；到点后换成一句提醒。 */
@Composable
private fun RestBar(rest: RestClock, endsAt: Long) {
    var skipping by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val left = restLeft(endsAt)
    if (left <= 0) return OverBar("休息好了，开始下一组")
    val seconds = restSeconds(left)
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = "组间休息，还剩 $seconds 秒" }) {
                Hint("歇一会儿")
                Text(formatClock(seconds), style = Type.clock, maxLines = 1)
            }
            SecondaryButton("+30 秒") { rest.add(30) }
            // 停一下再收：马上收的话，手快多点的一下会点到后面的列表，把别的动作勾上
            SecondaryButton("跳过") { if (!skipping) { skipping = true; scope.launch { delay(SKIP_MS); rest.stop() } } }
        }
        LeftBar(left / (rest.totalSeconds * 1000f))
    }
}

/** 到点以后换成的一句话，和倒数时一样高，下面的列表才不会跳。 */
@Composable
private fun OverBar(text: String) {
    val colors = MiuixTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 75.dp).background(colors.tertiaryContainer, FieldShape).padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) { Text(text, style = Type.heading, color = colors.onTertiaryContainer) }
}

/** 还剩几成。颜色按整条的长度分段，剩得越少，露出来的颜色越少。 */
@Composable
private fun LeftBar(left: Float) {
    val part by animateFloatAsState(left.coerceIn(0f, 1f), tween(1000, easing = LinearEasing), label = "left")
    val bar = LocalHues.current.bar
    Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(4.dp).background(MiuixTheme.colorScheme.secondary, CircleShape)) {
        Box(Modifier.fillMaxWidth(part).fillMaxHeight().clip(CircleShape).drawBehind {
            val each = size.width / part.coerceAtLeast(0.001f) / bar.size
            bar.forEachIndexed { i, color -> drawRect(color, Offset(each * i, 0f), Size(each, size.height)) }
        })
    }
}

/** 有氧倒计时：能暂停、多走一会儿、提前结束。到点自动打上勾，换成一句提醒。 */
@Composable
private fun CardioBar(store: Store, cardio: CardioTimer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ending by remember { mutableStateOf(false) }
    var changedAt by remember { mutableLongStateOf(0L) }
    val paused = cardio.endsAt == null
    val left = cardio.endsAt?.let { restLeft(it) } ?: cardio.left
    if (left <= 0) return OverBar("时间到，${cardio.name}记上了")
    val seconds = restSeconds(left)
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = cardio.says(seconds) }) {
                Hint(if (paused) "有氧暂停" else "有氧还剩")
                Text(formatClock(seconds), style = Type.clock, maxLines = 1)
            }
            SecondaryButton("+1 分") { store.update { it.addCardio(60) } }
            SecondaryButton(if (paused) "继续" else "暂停") {
                // 走着的时候手不稳，连点两下不能刚停又走
                val now = System.currentTimeMillis()
                if (now - changedAt !in 0..DOUBLE_TAP_MS) { changedAt = now; store.update { if (paused) it.resumeCardio(now) else it.pauseCardio(now) } }
            }
            // 停一下再收，道理和上面的“跳过”一样
            SecondaryButton("结束") {
                if (!ending) {
                    ending = true
                    scope.launch {
                        delay(SKIP_MS)
                        val now = System.currentTimeMillis()
                        val minutes = store.data.cardio?.minutesAt(now) ?: 0
                        store.update { it.endCardio(now) }
                        context.toast(if (minutes > 0) "${cardio.name}记了 $minutes 分钟" else "不到 1 分钟，没有记")
                    }
                }
            }
        }
        LeftBar(left / (cardio.seconds * 1000f))
    }
}

/** 念给读屏听的，例如“跑步机爬坡走，还剩 8 分 12 秒”。 */
internal fun CardioTimer.says(seconds: Long) = "$name${if (endsAt == null) "暂停了" else ""}，还剩 ${seconds / 60} 分 ${seconds % 60} 秒"

/** 休息时屏幕常亮，到点震动，过几秒收起。[here] 是还停在这个用户：点别人的提醒换走以后，不用再替他震。 */
@Composable
fun RestAlarm(rest: RestClock, here: () -> Boolean) {
    val endsAt = rest.endsAt ?: return
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    CountAlarm(Counting(endsAt, "歇一会儿", rest.next?.let { "接下来：$it" }, "休息好了，开始下一组", rest.next), { here() && rest.endsAt == endsAt }, onGone = rest::stop)
}

/** 有氧到点震动、打勾，过几秒收起。走的时候不用让屏幕常亮：揣在兜里会误触，锁屏上也看得到还剩多少。 */
@Composable
fun CardioAlarm(store: Store, today: LocalDate, here: () -> Boolean) {
    val cardio = store.data.cardio ?: return
    // 昨天停在半路没管的，按走过的记下来
    LaunchedEffect(cardio, today) { if (cardio.endsAt == null && cardio.date != today.toString()) store.update { it.endCardio(System.currentTimeMillis()) } }
    val endsAt = cardio.endsAt ?: return
    CountAlarm(
        Counting(endsAt, cardio.name, cardio.log.copy(minutes = cardio.seconds / 60).summary(), "${cardio.name}，时间到", "${cardio.seconds / 60} 分钟做完了"), { here() && store.data.cardio?.endsAt == endsAt },
        onOver = { store.update { it.tickCardio(System.currentTimeMillis()) } }, onGone = { store.update { if (it.cardio?.endsAt == endsAt) it.clearCardio() else it } },
    )
}

/** 到点震动，过几秒收起。[here] 是还在数这一个；[onOver] 到点时来，[onGone] 过几秒以后来。 */
@Composable
private fun CountAlarm(counting: Counting, here: () -> Boolean, onOver: () -> Unit = {}, onGone: () -> Unit) {
    val endsAt = counting.endsAt
    val view = LocalView.current
    val now by rememberUpdatedState(counting)
    // 切到别的 app 或锁屏后，换到通知栏和锁屏上数，由它来震
    var away by remember { mutableStateOf(false) }
    LifecycleStartEffect(endsAt) {
        away = false
        onStopOrDispose {
            away = true
            if (here() && endsAt > System.currentTimeMillis()) RestService.start(view.context, now)
        }
    }
    LaunchedEffect(endsAt) {
        fun left() = endsAt - System.currentTimeMillis()
        val waiting = left() > 0
        // 手机休眠时 delay 会停，所以每秒对一次时间
        while (left() > 0) delay(left().coerceIn(1, 1000))
        if (waiting && !away && left() > -REST_OVER_MS) view.context.vibrateRestOver()
        onOver()
        delay((left() + REST_OVER_MS).coerceAtLeast(0))
        onGone()
    }
}

/** 忘了点停止，或者练完好久才想起来点：给出估算的时长，用户改完再记。 */
@Composable
fun ForgottenTimerSheet(store: Store, today: LocalDate, onDismiss: () -> Unit) {
    // 记完以后计时就没了，面板还要留着滑下去
    val timer = remember { store.data.timer } ?: return
    val now = remember { System.currentTimeMillis() }
    val live = timer.date == today.toString()
    val last = timer.lastTickAt?.let { "最后一次打勾是 ${it.clockTime()}，先按那时候算。" }.orEmpty()
    MinutesSheet(
        if (live) "今天练了多久" else "${timer.date.asMonthDay()}忘了点停止",
        if (live) last + "算到现在是 ${formatDuration((now - timer.startedAt) / 1000)}。" else "那天练了多久？$last", store.data.guessedMinutes(), "不记这次", onDismiss,
    ) { minutes -> store.update { it.finishTimer(minutes) } }
}

private fun Long.clockTime() = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).run { "%d:%02d".format(hour, minute) }

/** 填分钟数。zeroLabel 是“记成 0”的说法，例如“删掉”。 */
@Composable
fun MinutesSheet(title: String, hint: String, minutes: Int, zeroLabel: String, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var text by remember { mutableStateOf("$minutes") }
    val value = text.toIntOrNull()?.takeIf { it in 1..600 }
    Sheet(title, onDismiss) { close ->
        if (hint.isNotEmpty()) Hint(hint)
        NumberField("时长", "分", text, 5.0, { text = it }, decimal = false, from = minutes.toDouble())
        if (value == null) Warn("填 1 到 600 分钟。")
        PrimaryButton("记下来", enabled = value != null) { onSave(value!!); close() }
        Link(zeroLabel) { onSave(0); close() }
    }
}
