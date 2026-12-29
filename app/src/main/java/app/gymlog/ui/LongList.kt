package app.gymlog.ui

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 很长的列表上面那块（搜索、筛选）：列表往上滑，它跟着手指收起来，列表就高一截；往下滑一点又出来。
 * [hidden] 是收起了多少像素，[canScroll] 是列表滑不滑得动——滑不动的短列表不用收。
 */
@Stable
class Folding(folded: Boolean = false) : NestedScrollConnection {
    var hidden by mutableFloatStateOf(if (folded) Float.MAX_VALUE else 0f)
        private set
    private var height by mutableIntStateOf(0)
    private val folded get() = hidden > 0f && hidden >= height
    var canScroll: () -> Boolean = { true }

    /** 每次动一下就加 1。收放的动画发现不是最新的一次，就不再往下写，不然会把手指刚拖的、刚放出来的又改回去。 */
    private var turn = 0

    fun show() { turn++; hidden = 0f }
    suspend fun fold() = moveTo(height.toFloat())
    private suspend fun moveTo(to: Float) {
        val mine = ++turn
        animate(hidden, to) { v, _ -> if (turn == mine) hidden = v }
    }

    /** 上面那块变高变矮时（例如键盘收了，筛选又展开），原来收好的还是收好的。 */
    internal fun measured(new: Int) {
        if (folded) hidden = new.toFloat()
        height = new
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (hidden == 0f && !canScroll()) return Offset.Zero
        if (source == NestedScrollSource.UserInput) turn++
        val before = hidden
        hidden = (hidden - available.y).coerceIn(0f, height.toFloat())
        return Offset(0f, before - hidden)
    }

    /** 松手时停在半截的，就近收好或放全。 */
    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        val all = height.toFloat()
        if (hidden > 0f && hidden < all) moveTo(if (hidden > all / 2) all else 0f)
        return Velocity.Zero
    }

    companion object {
        val Saver = Saver<Folding, Boolean>({ it.folded }, { Folding(it) })
    }
}

@Composable
fun rememberFolding(): Folding = rememberSaveable(saver = Folding.Saver) { Folding() }

@Composable
fun FoldingTop(folding: Folding, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.clipToBounds().layout { measurable, constraints ->
        val placed = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        folding.measured(placed.height)
        val shown = (placed.height - folding.hidden.toInt()).coerceIn(0, placed.height)
        layout(placed.width, shown) { placed.place(0, shown - placed.height) }
    },
    content = content,
)

/** 滑下去一段以后才出现，点一下回到最上面。 */
@Composable
fun ToTopButton(visible: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) = AnimatedVisibility(visible, modifier, fadeIn() + scaleIn(initialScale = .8f), fadeOut() + scaleOut(targetScale = .8f)) {
    val colors = MiuixTheme.colorScheme
    Box(
        Modifier.size(46.dp).shadow(3.dp, CircleShape).background(colors.tertiaryContainer, CircleShape).clip(CircleShape).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Filled.KeyboardArrowUp, "回到顶部", Modifier.size(26.dp), colors.onTertiaryContainer) }
}

val LetterBarWidth = 28.dp

/**
 * 右边那条字母，和手机通讯录一样：点一下跳到这个字母，按住上下划就一路跳过去。只列有动作的字母，点了不会没反应。
 * 手指按着的时候别让这条挪地方，不然手底下就变成了别的字母；要收起上面的筛选，等 [onRelease]。
 */
@Composable
fun LetterBar(letters: List<Char>, modifier: Modifier = Modifier, onRelease: () -> Unit = {}, onPick: (Char) -> Unit) = BoxWithConstraints(modifier.width(LetterBarWidth), contentAlignment = Alignment.Center) {
    val colors = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val pick by rememberUpdatedState(onPick)
    val release by rememberUpdatedState(onRelease)
    var held by remember(letters) { mutableStateOf<Char?>(null) }
    val each = minOf(maxHeight / letters.size, 24.dp)
    // 一共就这么高，字要跟着格子走，不跟系统字号
    val size = with(LocalDensity.current) { minOf(each * .62f, 12.dp).toSp() }
    Column(
        Modifier.fillMaxWidth().pointerInput(letters) {
            awaitEachGesture {
                fun under(y: Float) = letters[(y / this.size.height * letters.size).toInt().coerceIn(letters.indices)]
                fun go(letter: Char) {
                    if (letter == held) return
                    if (held != null) haptic.performHapticFeedback(if (Build.VERSION.SDK_INT < 34) HapticFeedbackType.TextHandleMove else HapticFeedbackType.SegmentTick)
                    held = letter
                    pick(letter)
                }
                val down = awaitFirstDown()
                down.consume()
                go(under(down.position.y))
                while (true) {
                    val change = awaitPointerEvent().changes.find { it.id == down.id } ?: break
                    if (!change.pressed) break
                    change.consume()
                    go(under(change.position.y))
                }
                held = null
                release()
            }
        },
    ) {
        letters.forEach { letter ->
            val on = letter == held
            Box(
                Modifier.fillMaxWidth().height(each).clearAndSetSemantics { contentDescription = "跳到 $letter"; role = Role.Button; onClick { pick(letter); release(); true } },
                contentAlignment = Alignment.Center,
            ) { Text("$letter", style = Type.tiny.copy(fontSize = size, fontWeight = Type.item.fontWeight), color = if (on) colors.onTertiaryContainer else colors.onSurfaceVariantSummary, maxLines = 1) }
        }
    }
    // 手指挡住了字母，旁边放大写一个
    held?.let { letter ->
        Box(
            Modifier.offset(x = -(LetterBarWidth + 22.dp), y = each * (letters.indexOf(letter) - (letters.size - 1) / 2f)).requiredSize(52.dp)
                .shadow(3.dp, RoundedCornerShape(16.dp)).background(colors.tertiaryContainer, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) { Text("$letter", style = Type.title, color = colors.onTertiaryContainer) }
    }
}
