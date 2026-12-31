package app.gymlog.ui

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.Ref
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.gymlog.data.WEEKDAY_NAMES
import app.gymlog.data.formatNumber
import app.gymlog.data.weekdayIndex
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonColors
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.extra.WindowBottomSheet
import top.yukonga.miuix.kmp.extra.WindowDialog
import top.yukonga.miuix.kmp.extra.WindowListPopup
import top.yukonga.miuix.kmp.theme.MiuixTheme

val Margin = 14.dp
val Inset = 16.dp
val FieldShape = RoundedCornerShape(12.dp)

fun LocalDate.monthDay() = "${monthValue}月${dayOfMonth}日"
fun LocalDate.weekdayName() = WEEKDAY_NAMES[weekdayIndex()]
fun String.asMonthDay() = LocalDate.parse(this).monthDay()

/** “30 kg × 12，35 kg × 9”换行时只在逗号后面断开，不能把最后的“9”甩到下一行。“km/h”也不能从斜杠那里断开。 */
fun String.unbroken() = replace(' ', '\u00A0').wholeUnits()

/** 整句话随便在哪换行，只是“4 km/h”“2 分钟”这样的数和单位、“坡度”“速度”这两个词不拆开。 */
fun String.wholeUnits() = replace(Regex("(?<=[0-9]) "), "\u00A0").replace("km/h", "km\u2060/\u2060h").replace("坡度", "坡\u2060度").replace("速度", "速\u2060度")

/** 页面里的一块白卡片。 */
@Composable
fun Block(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(Inset), content: @Composable ColumnScope.() -> Unit) =
    Card(modifier.fillMaxWidth(), cornerRadius = 18.dp, insideMargin = padding, content = content)

@Composable
fun Line(modifier: Modifier = Modifier) = HorizontalDivider(modifier)

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = Type.small, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)

/** 一行最右边的小箭头，表示点了会打开另一页。 */
@Composable
fun Chevron() = Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(22.dp), MiuixTheme.colorScheme.onSurfaceVariantActions)

/** 大数字配小单位。 */
@Composable
fun Figure(value: String, unit: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified) = Row(modifier) {
    Text(value, Modifier.alignByBaseline(), style = Type.number, color = color, maxLines = 1)
    Text(unit, Modifier.alignByBaseline().padding(start = 2.dp), style = Type.small, color = if (color == Color.Unspecified) MiuixTheme.colorScheme.onSurfaceVariantSummary else color, maxLines = 1)
}

/** 已练天数。谷歌主题里每一位数字换一种颜色，别的主题都是主色。 */
@Composable
fun dayCount(days: Int): AnnotatedString {
    val colors = LocalHues.current.digits
    return buildAnnotatedString { "$days".forEachIndexed { i, digit -> withStyle(SpanStyle(colors[i % colors.size])) { append(digit) } } }
}

@Composable
fun Section(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Block(modifier) {
    Text(title, Modifier.padding(bottom = 6.dp), style = Type.heading)
    content()
}

/** 内容可能很长的一张卡片：先露 short 条，点了再全列出来。收起时翻回卡片开头，不然底下的内容顶上来，人就不知道翻到哪了。 */
@Composable
fun LongSection(title: String, size: Int, short: Int, unit: String, content: @Composable ColumnScope.(shown: Int) -> Unit) {
    var all by rememberSaveable { mutableStateOf(false) }
    val card = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    Section(title, Modifier.bringIntoViewRequester(card)) {
        content(if (all) size else short)
        if (size > short) Link(if (all) "收起" else "看全部 $size $unit") {
            all = !all
            // 等卡片变短了再翻
            if (!all) scope.launch { repeat(2) { withFrameNanos {} }; card.bringIntoView() }
        }
    }
}

// ---------- 按钮 ----------

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) = Button(
    onClick, modifier.fillMaxWidth(), enabled, cornerRadius = 14.dp, minHeight = 50.dp, colors = ButtonDefaults.buttonColorsPrimary(),
) { Text(text, style = Type.item, color = if (enabled) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.disabledOnPrimaryButton) }

@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = SideButton(text, modifier, ButtonDefaults.buttonColors(), onClick)

/** 直接放在页面底、浅蓝提醒上的次要按钮：平常的灰和底色几乎一样，要换成白的才看得出是按钮。 */
@Composable
fun PageButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = SideButton(text, modifier, ButtonDefaults.buttonColors(MiuixTheme.colorScheme.surfaceContainer), onClick)

@Composable
private fun SideButton(text: String, modifier: Modifier, colors: ButtonColors, onClick: () -> Unit) = Button(
    onClick, modifier, cornerRadius = 12.dp, minHeight = 46.dp, insideMargin = PaddingValues(horizontal = 10.dp), colors = colors,
) { Text(text, style = Type.item, color = MiuixTheme.colorScheme.onSecondaryVariant, textAlign = TextAlign.Center) }

/** 文字按钮。 */
@Composable
fun Link(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.heightIn(min = 46.dp).clip(FieldShape).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.CenterStart,
) { Text(text, style = Type.item, color = MiuixTheme.colorScheme.onTertiaryContainer) }

/** 一行文字加开关。 */
@Composable
fun Toggle(text: String, checked: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.heightIn(min = 46.dp).clip(FieldShape).toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(end = 6.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
) {
    Switch(checked, onChange)
    Text(text, style = Type.body)
}

/** 抬手以后，系统要过一会儿才把光标放好。 */
private const val SELECT_DELAY_MS = 60L

/** 加减按钮，中间的数字也能直接输入。text 由外部保存，允许输入到一半的状态；空着时按加减，从 [from] 算起。 */
@Composable
fun NumberField(label: String, unit: String, text: String, step: Double, onChange: (String) -> Unit, decimal: Boolean = true, from: Double = 0.0) {
    fun shift(by: Double) = onChange(formatNumber(((text.toDoubleOrNull() ?: from) + by).coerceAtLeast(0.0)))
    val colors = MiuixTheme.colorScheme
    var field by remember { mutableStateOf(TextFieldValue(text)) }
    if (field.text != text) field = TextFieldValue(text, TextRange(text.length))
    var typing by remember { mutableStateOf(false) }
    // 点进来就全选，直接打新的数字；不然会接在旧的后面，10 变成 1012。等点击把光标放好了再选
    LaunchedEffect(typing) { if (typing) { delay(SELECT_DELAY_MS); field = field.copy(selection = TextRange(0, field.text.length)) } }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.width(44.dp), style = Type.item)
        StepButton("−", "$label 减 ${formatNumber(step)}") { shift(-step) }
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp).background(colors.secondaryContainer, FieldShape).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                field,
                { new ->
                    if (new.text.length <= 6 && new.text.all { it.isDigit() || (decimal && it == '.') }) {
                        field = new
                        if (new.text != text) onChange(new.text)
                    }
                },
                Modifier.weight(1f).onFocusChanged { typing = it.isFocused }.semantics { contentDescription = label },
                textStyle = Type.number.copy(color = colors.onBackground, textAlign = TextAlign.Center),
                keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
                singleLine = true, cursorBrush = SolidColor(colors.primary),
            )
            if (unit.isNotEmpty()) Hint(unit)
        }
        StepButton("+", "$label 加 ${formatNumber(step)}") { shift(step) }
    }
}

@Composable
private fun StepButton(symbol: String, description: String, onClick: () -> Unit) = Button(
    onClick, Modifier.semantics { contentDescription = description },
    cornerRadius = 12.dp, minWidth = 56.dp, minHeight = 48.dp, insideMargin = PaddingValues(0.dp),
) { Text(symbol, style = Type.number, color = MiuixTheme.colorScheme.onSecondaryVariant) }

/** 面板滑到位以后再弹键盘，两个动画才不会打架。 */
private const val SHEET_MS = 350L

/** 单行文字输入框。label 只念给读屏听，onDone 是按了键盘上的“完成”，没给就只收起键盘。[ready] 是面板里只有这一格，打开就能直接打字。 */
@Composable
fun TextBox(label: String, text: String, placeholder: String = "", onDone: (() -> Unit)? = null, ready: Boolean = false, onChange: (String) -> Unit) {
    val colors = MiuixTheme.colorScheme
    val focus = remember { FocusRequester() }
    if (ready) LaunchedEffect(Unit) { delay(SHEET_MS); focus.requestFocus() }
    BasicTextField(
        text, onChange,
        Modifier.fillMaxWidth().focusRequester(focus).heightIn(min = 48.dp).background(colors.secondaryContainer, FieldShape).padding(horizontal = 14.dp, vertical = 12.dp).semantics { contentDescription = label },
        textStyle = Type.item.copy(color = colors.onBackground), singleLine = true, cursorBrush = SolidColor(colors.primary),
        keyboardOptions = if (onDone == null) KeyboardOptions.Default else KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = if (onDone == null) KeyboardActions.Default else KeyboardActions(onDone = { onDone() }),
        decorationBox = { field ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, style = Type.item, color = colors.onSurfaceVariantSummary, maxLines = 1)
                field()
            }
        },
    )
}

/** 横着排的几选一，选中的那块会滑过去。 */
@Composable
fun Segmented(options: List<String>, selected: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    val colors = MiuixTheme.colorScheme
    BoxWithConstraints(modifier.fillMaxWidth().clip(FieldShape).background(colors.secondaryContainer).padding(4.dp).selectableGroup()) {
        val each = maxWidth / options.size
        val left by animateDpAsState(each * selected, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow), label = "segment")
        Box(Modifier.offset { IntOffset(left.roundToPx(), 0) }.size(each, 40.dp).shadow(1.dp, SegmentShape).background(colors.surfaceContainerHighest, SegmentShape))
        Row {
            options.forEachIndexed { i, text ->
                val ink by animateColorAsState(if (i == selected) colors.onTertiaryContainer else colors.onSurfaceVariantSummary, label = "segment ink")
                Box(
                    Modifier.size(each, 40.dp).clip(SegmentShape).selectable(i == selected, interactionSource = null, indication = null, role = Role.RadioButton) { onPick(i) },
                    contentAlignment = Alignment.Center,
                ) { Text(text, style = Type.item, color = ink, maxLines = 1) }
            }
        }
    }
}

private val SegmentShape = RoundedCornerShape(9.dp)

/** 点开选择的一行，例如选日期。 */
@Composable
fun PickRow(label: String, value: String, open: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(FieldShape).background(MiuixTheme.colorScheme.secondaryContainer).clickable(role = Role.Button, onClickLabel = "改日期", onClick = onClick)
        .heightIn(min = 50.dp).padding(horizontal = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Hint(label, Modifier.weight(1f))
    Text(value, style = Type.item)
    Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, Modifier.padding(start = 4.dp).size(20.dp), tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
}

// ---------- 弹出层 ----------

/** 打开系统的选择界面，例如相册、文件。它还没弹出来时手快又点的，不再打开第二个。 */
@Composable
fun <I, O> rememberPicker(contract: ActivityResultContract<I, O>, onResult: (O) -> Unit): (I) -> Unit {
    var open by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(contract) { open = false; onResult(it) }
    // 打不开会抛出来，那就不算开着，下次点还能再试
    return { input -> if (!open) { launcher.launch(input); open = true } }
}

/** 从底下盖上来的面板、确认框，还有固定在页面底部的一块，各自的上沿在屏幕上多高。 */
private val covers = mutableStateMapOf<Any, Float>()

/** 从屏幕上多高往下被盖住了，没有就是空的。计时的悬浮球靠它让到上面。 */
val coveredFrom: Float? get() = covers.values.minOrNull()

/** 给盖在底下的东西用：[on] 的时候记下它的上沿。 */
@Composable
internal fun Modifier.covering(on: Boolean): Modifier {
    val me = remember { Any() }
    DisposableEffect(on) { onDispose { covers -= me } }
    return if (on) onGloballyPositioned { covers[me] = it.positionInWindow().y } else this
}

/**
 * 底部弹出的面板。面板里的按钮要关掉它时调 close，会先滑下去再消失；[onDismiss] 在滑完以后才来。
 * [bottom] 是内容很长时也一直看得到的那个按钮，不跟着内容滚。
 */
@Composable
fun Sheet(title: String, onDismiss: () -> Unit, bottom: (@Composable (close: () -> Unit) -> Unit)? = null, content: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    var show by remember { mutableStateOf(true) }
    val close = { show = false }
    WindowBottomSheet(show = show, Modifier.covering(show), title = title, onDismissRequest = close, onDismissFinished = onDismiss) {
        Column(Modifier.ignoreTouches(!show).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) { content(close) }
            bottom?.invoke(close)
        }
    }
}

/** 确认框。点了以后先收起来，收完才办事：马上消失的话，手快多点的一下会点到后面的页面。 */
@Composable
fun Confirm(title: String, text: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    var show by remember { mutableStateOf(true) }
    var agreed by remember { mutableStateOf(false) }
    WindowDialog(show, Modifier.covering(show), title = title, summary = text, onDismissRequest = { show = false }, onDismissFinished = { if (agreed) onConfirm() else onDismiss() }) {
        Row(Modifier.ignoreTouches(!show).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton("取消", Modifier.weight(1f).fillMaxHeight()) { show = false }
            PrimaryButton(action, Modifier.weight(1f)) { agreed = true; show = false }
        }
    }
}

/** 弹出菜单。selected 为 -1 时不打勾。 */
@Composable
fun Menu(show: Boolean, entries: List<String>, selected: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) =
    WindowListPopup(show = show, alignment = PopupPositionProvider.Align.End, onDismissRequest = onDismiss) {
        ListPopupColumn {
            entries.forEachIndexed { i, text ->
                DropdownImpl(text, entries.size, i == selected, i) { onDismiss(); onPick(it) }
            }
        }
    }

/** 盖在主界面上的二级页面。 */
@Composable
fun SubPage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack, minWidth = 48.dp, minHeight = 48.dp) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = MiuixTheme.colorScheme.onSurface)
            }
            Text(title, Modifier.padding(start = 4.dp), style = Type.heading)
        }
        content()
    }
}

/** 东西没了以后还照旧画最后一次的样子：点了删除，这一页还在往外滑。 */
@Composable
internal fun <T : Any> rememberLast(value: T?): T? {
    val last = remember { Ref<T>() }
    if (value != null) last.value = value
    return last.value
}

fun Context.toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
