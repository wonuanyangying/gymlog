package app.gymlog.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.LineHeightStyle
import app.gymlog.R
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.defaultTextStyles
import top.yukonga.miuix.kmp.theme.lightColorScheme

/**
 * 一套颜色。3D 里橙红表示“正在发力的肌肉”，所以主色都避开红橙。
 * page 页面底，card 卡片，picked 几选一时选中的那格（不写就是深色用 outline、浅色用 card），field 输入框和次要按钮，soft 浅色主色块，ink 三级文字；stage、thumb、gear 给 3D 示范和小图用。
 */
private class Tones(
    val primary: Long, val onPrimary: Long, val soft: Long, val onSoft: Long, val page: Long, val card: Long, val field: Long,
    val ink: Long, val ink2: Long, val ink3: Long, val outline: Long, val divider: Long, val stage: Long, val thumb: Long, val gear: Long,
    val off: Long, val onOff: Long, val picked: Long? = null,
)

private fun c(rgb: Long) = Color(0xFF000000 or rgb)

/**
 * 一种颜色的几个用法：[fill] 实心块，[on] 压在上面的字和勾，[soft] 浅色块，[onSoft] 浅色块上的字，写在卡片上也看得清。
 * [mark] 是不垫底、直接画在卡片上的小点和图标；[ring] 是轮到做这个时，圈的外边有多浓。
 */
@Immutable
data class Hue(val fill: Color, val on: Color, val soft: Color, val onSoft: Color, val mark: Color = fill, val ring: Float = 0.40f)

/**
 * 每类内容用什么颜色。平常的主题只有一个主色，各类都一样；谷歌主题分成几色。用的地方只问“热身用什么颜色”，不用管现在是哪个主题。
 * 按钮、链接、选中的标签一直用主色，不在这里。红色只用来说“这样不对”：做完了打红勾会像出错，放在动作小图旁边又会和 3D 里发力的肌肉混在一起。
 */
@Immutable
data class Hues(
    /** 训练，力量和有氧都算：打卡的圈、训练日历、动作的成绩。和主色一样。 */
    val training: Hue,
    val warmUp: Hue,
    /** 身体：体重、腰围、补剂。 */
    val body: Hue,
    /** 刷新了纪录。 */
    val record: Hue,
    /** 动作说明里的“做对了吗”“常见错误”“新手提示”。 */
    val right: Hue,
    val wrong: Hue,
    val tip: Hue,
    /** 已练天数的每一位数字依次用这几个颜色，用完从头来。 */
    val digits: List<Color>,
    /** 休息倒数的进度条从左到右分成这几段。 */
    val bar: List<Color>,
)

/** 谷歌主题主色以外的颜色。[logo] 是标志上的蓝、红、黄、绿，比较鲜亮，只用在不压字的地方。 */
private class Extra(val yellow: Hue, val green: Hue, val red: Hue, val logo: List<Color>, val record: Hue = yellow)

private fun hue(fill: Long, on: Long, soft: Long, onSoft: Long) = Hue(c(fill), c(on), c(soft), c(onSoft))

/** 能选的主题色。名字存进数据里，不要改；加新的往后加。 */
enum class Accent(val label: String, private val light: Tones, private val dark: Tones, private val lightExtra: Extra? = null, private val darkExtra: Extra? = null) {
    BLUE("晴蓝",
        Tones(
            primary = 0x2468F2, onPrimary = 0xFFFFFF, soft = 0xE6EFFF, onSoft = 0x1D57CF, page = 0xF2F5F9,
            card = 0xFFFFFF, field = 0xEEF2F7, ink = 0x1A2332, ink2 = 0x5C6779, ink3 = 0x8590A2,
            outline = 0xD9E0EA, divider = 0xE8ECF2, stage = 0xEAEFF6, thumb = 0xEFF3F8, gear = 0x2B2E33,
            off = 0xC3D6FB, onOff = 0x5A78A8,
        ),
        Tones(
            primary = 0x7FACFF, onPrimary = 0x0A1C3E, soft = 0x1F3052, onSoft = 0xA9C8FF, page = 0x0F131A,
            card = 0x181D26, field = 0x252C38, ink = 0xE8ECF3, ink2 = 0xA5AFBF, ink3 = 0x76818F,
            outline = 0x343D4C, divider = 0x262D39, stage = 0x222936, thumb = 0x262E3B, gear = 0x7A869D,
            off = 0x2B3B57, onOff = 0x8496B6,
        )),
    PURPLE("葡萄",
        Tones(
            primary = 0x8453B8, onPrimary = 0xFFFFFF, soft = 0xF3EAFB, onSoft = 0x6E419E, page = 0xF7F4F9,
            card = 0xFFFFFF, field = 0xF3EFF6, ink = 0x2A2132, ink2 = 0x6C6177, ink3 = 0x968BA1,
            outline = 0xE3DBE9, divider = 0xEFEAF3, stage = 0xF0EBF4, thumb = 0xF4F0F7, gear = 0x2B2E33,
            off = 0xDFCDEF, onOff = 0x8A6BA8,
        ),
        Tones(
            primary = 0xC9A5EC, onPrimary = 0x2C1640, soft = 0x3A2A4B, onSoft = 0xDCC4F5, page = 0x141017,
            card = 0x1F1A24, field = 0x2D2634, ink = 0xEFEBF4, ink2 = 0xB4AABD, ink3 = 0x877A91,
            outline = 0x40364A, divider = 0x2D2634, stage = 0x2B2432, thumb = 0x2F2837, gear = 0x89829C,
            off = 0x433353, onOff = 0xA08BB5,
        )),
    TEAL("湖青",
        Tones(
            primary = 0x0B7C86, onPrimary = 0xFFFFFF, soft = 0xDEF1F1, onSoft = 0x0A636C, page = 0xF5F4F1,
            card = 0xFFFFFF, field = 0xF2F0EC, ink = 0x24231F, ink2 = 0x67645C, ink3 = 0x928E84,
            outline = 0xE1DDD5, divider = 0xEDEAE4, stage = 0xEDEBE6, thumb = 0xF2F0EC, gear = 0x2B2E33,
            off = 0xBCDFE0, onOff = 0x4F878C,
        ),
        Tones(
            primary = 0x74BFC6, onPrimary = 0x062A2F, soft = 0x1D3B3E, onSoft = 0x9AD6DB, page = 0x131210,
            card = 0x1F1E1B, field = 0x2D2B27, ink = 0xF0EEE9, ink2 = 0xB2AEA5, ink3 = 0x837F76,
            outline = 0x3E3B35, divider = 0x2D2B27, stage = 0x2A2825, thumb = 0x2F2D29, gear = 0x858889,
            off = 0x264649, onOff = 0x82A9AC,
        )),
    /** 颜色取自谷歌自家的网页：浅色照翻译和旅行，深色照字体。底色是纯灰，不带蓝。深色的浅蓝块谷歌用 #004A77，铺一整行太青太重，换成和主色同一个色相的。 */
    GOOGLE("谷歌",
        Tones(
            primary = 0x0B57D0, onPrimary = 0xFFFFFF, soft = 0xD3E3FD, onSoft = 0x0B57D0, page = 0xF0F4F9,
            card = 0xFFFFFF, field = 0xF0F4F9, ink = 0x1F1F1F, ink2 = 0x5F6368, ink3 = 0x80868B,
            outline = 0xDADCE0, divider = 0xE8EAED, stage = 0xE9EEF6, thumb = 0xF0F4F9, gear = 0x2B2E33,
            off = 0xC2D5F6, onOff = 0x5B77A8,
        ),
        Tones(
            primary = 0xA8C7FA, onPrimary = 0x062E6F, soft = 0x1F3B5C, onSoft = 0xA8C7FA, page = 0x131314,
            card = 0x1E1F20, field = 0x2D2F31, ink = 0xE3E3E3, ink2 = 0xC4C7C5, ink3 = 0x8E918F,
            outline = 0x444746, divider = 0x303234, stage = 0x282A2C, thumb = 0x2D2F31, gear = 0x8E949E,
            off = 0x2F3B4F, onOff = 0x8AA0C4, picked = 0x1F3B5C,
        ),
        Extra(
            // 小点和星星比实心的黄深一点点；再深就发橙，和打完勾的黄圆不像一回事了
            yellow = hue(0xFBBC04, 0x3C2A00, 0xFEF0C3, 0x7A4E00).copy(mark = c(0xF9AB00)), green = hue(0x188038, 0xFFFFFF, 0xCEEAD6, 0x0D652D), red = hue(0xD93025, 0xFFFFFF, 0xFCE8E6, 0xB3261E),
            logo = listOf(c(0x4285F4), c(0xEA4335), c(0xFBBC04), c(0x34A853)),
            record = hue(0xFBBC04, 0x3C2A00, 0xFEF0C3, 0xB06000).copy(mark = c(0xF9AB00)),
        ),
        Extra(
            // 深色里把黄色压暗会变成脏兮兮的褐色：浅色块就用灰的，圈也要够浓，靠黄圈和黄字认
            yellow = hue(0xFDD663, 0x3F2E00, 0x2D2F31, 0xFDE293).copy(ring = 0.8f), green = hue(0x81C995, 0x013A00, 0x1C4A2B, 0xC4EED0), red = hue(0xF28B82, 0x5C1410, 0x5C2B29, 0xFFDAD6),
            logo = listOf(c(0x8AB4F8), c(0xF28B82), c(0xFDD663), c(0x81C995)),
        ));

    private fun tones(night: Boolean) = if (night) dark else light

    fun hues(night: Boolean): Hues = tones(night).run {
        val main = hue(primary, onPrimary, soft, onSoft)
        (if (night) darkExtra else lightExtra)?.run {
            // 天数不用黄色：浅色模式里黄字在白卡片上看不清
            Hues(main, yellow, green, record = record, right = green, wrong = red, tip = yellow, digits = logo - logo[2], bar = logo)
        } ?: hue(primary, onPrimary, field, ink).let { plain ->
            Hues(main, main, main, record = main, right = plain, wrong = main, tip = plain, digits = listOf(main.fill), bar = listOf(main.fill))
        }
    }

    /** 选主题时的小圆点，几种颜色就分几瓣。四瓣从上面开始顺时针是红、蓝、绿、黄。 */
    fun swatch(night: Boolean): List<Color> = hues(night).bar.let { if (it.size == 4) listOf(it[1], it[0], it[3], it[2]) else it }

    fun colors(night: Boolean): Colors = tones(night).run {
        val base = if (night) darkColorScheme() else lightColorScheme()
        base.copy(
            primary = c(primary), onPrimary = c(onPrimary), primaryVariant = c(primary), error = c(if (night) 0xF29AA0 else 0xC7353F),
            disabledPrimary = c(off), disabledPrimaryButton = c(off), disabledOnPrimaryButton = c(onOff),
            secondary = c(outline), secondaryVariant = c(field), onSecondaryVariant = c(ink), secondaryContainer = c(field), onSecondaryContainer = c(ink3),
            tertiaryContainer = c(soft), onTertiaryContainer = c(onSoft), background = c(card), onBackground = c(ink), surface = c(page), onSurface = c(ink),
            onSurfaceSecondary = c(ink2), onSurfaceVariantSummary = c(ink2), onSurfaceVariantActions = c(ink3),
            surfaceContainer = c(card), onSurfaceContainer = c(ink), onSurfaceContainerVariant = c(ink2),
            surfaceContainerHighest = c(picked ?: if (night) outline else card), outline = c(outline), dividerLine = c(divider),
        )
    }

    fun look(night: Boolean) = tones(night).run { Look(c(stage), c(thumb), c(ink2), c(gear), night) }

    companion object {
        fun of(name: String?) = entries.find { it.name == name } ?: BLUE
    }
}

/**
 * 圆体：汉字用 975 圆体，数字和字母用 Google Sans Flex 的圆角版，合成一份并去掉了生僻字，缺的字系统会补上。
 * 都是 OFL 授权，许可在 assets/licenses。
 */
private val Round = FontFamily(
    Font(R.font.gymlog_round_regular, FontWeight.Normal), Font(R.font.gymlog_round_medium, FontWeight.Medium),
    Font(R.font.gymlog_round_bold, FontWeight.SemiBold), Font(R.font.gymlog_round_bold, FontWeight.Bold),
)

/** Miuix 自带的文字（底部导航、菜单、弹窗标题）也换成圆体。 */
private val RoundStyles = defaultTextStyles().run {
    fun TextStyle.round() = copy(fontFamily = Round)
    copy(
        main.round(), paragraph.round(), body1.round(), body2.round(), button.round(), footnote1.round(), footnote2.round(),
        headline1.round(), headline2.round(), subtitle.round(), title1.round(), title2.round(), title3.round(), title4.round(),
    )
}

/** 字号和粗细。计时用 clock，数字等宽，跳动时不会左右晃。 */
object Type {
    val hero = style(52.sp, FontWeight.SemiBold, 1.1f)
    val clock = style(32.sp, FontWeight.SemiBold, 1.2f).copy(fontFeatureSettings = "tnum")
    val title = style(24.sp, FontWeight.SemiBold, 1.3f)
    val number = style(22.sp, FontWeight.SemiBold, 1.2f)
    val heading = style(18.sp, FontWeight.SemiBold, 1.35f)
    val item = style(16.sp, FontWeight.Medium, 1.35f)
    val body = style(15.sp, FontWeight.Normal, 1.55f)
    val small = style(13.sp, FontWeight.Normal, 1.45f)
    val tiny = style(11.sp, FontWeight.Normal, 1.35f)

    /** 圆体的字面比系统字体矮，每行都按行高留足，上下两行才不会挨在一起。 */
    private fun style(size: TextUnit, weight: FontWeight, line: Float) = TextStyle(
        fontFamily = Round, fontSize = size, fontWeight = weight, lineHeight = line.em,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
}

/** 3D 示范和动作小图的颜色，不在 Miuix 的配色表里。 */
@Immutable
data class Look(val stage: Color, val thumb: Color, val onStage: Color, val gear: Color, val night: Boolean)

val LocalLook = staticCompositionLocalOf { Accent.BLUE.look(false) }

val LocalHues = staticCompositionLocalOf { Accent.BLUE.hues(false) }

@Composable
fun GymTheme(accent: Accent, night: Boolean, content: @Composable () -> Unit) {
    val colors = remember(accent, night) { accent.colors(night) }
    CompositionLocalProvider(
        LocalLook provides remember(accent, night) { accent.look(night) }, LocalHues provides remember(accent, night) { accent.hues(night) },
    ) { MiuixTheme(colors, RoundStyles, content) }
}

/** Google Material Icons 里的 FitnessCenter（Apache 2.0，全文见 app/src/miuix/LICENSE）。只用这一个，不为它引入整套扩展图标库。 */
val Dumbbell: ImageVector = ImageVector.Builder("Dumbbell", 24.dp, 24.dp, 24f, 24f).addPath(
    addPathNodes("M20.57,14.86L22,13.43 20.57,12 17,15.57 8.43,7 12,3.43 10.57,2 9.14,3.43 7.71,2 5.57,4.14 4.14,2.71 2.71,4.14l1.43,1.43L2,7.71l1.43,1.43L2,10.57 3.43,12 7,8.43 15.57,17 12,20.57 13.43,22l1.43,-1.43L16.29,22l2.14,-2.14 1.43,1.43 1.43,-1.43 -1.43,-1.43L22,16.29z"),
    fill = SolidColor(Color.Black),
).build()
