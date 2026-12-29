package app.gymlog

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.gymlog.ui.Accent
import app.gymlog.ui.Hue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/** 主题色：名字不能改，每个主题浅色深色都要看得清。 */
class ThemeTest {
    /** WCAG 的对比度，1 到 21。正文要 4.5，大字、图标、线条要 3。 */
    private fun contrast(a: Color, b: Color): Double {
        val (x, y) = listOf(a.luminance() + 0.05, b.luminance() + 0.05)
        return maxOf(x, y) / minOf(x, y)
    }

    private fun each(check: (name: String, accent: Accent, night: Boolean) -> Unit) =
        Accent.entries.forEach { a -> listOf(false, true).forEach { check("${a.label}${if (it) "深色" else "浅色"}", a, it) } }

    private fun readable(what: String, ink: Color, back: Color, least: Double) = contrast(ink, back).let { assertTrue("$what 只有 %.2f，要 $least".format(it), it >= least) }

    @Test fun 名字存在数据里_只能往后加() {
        assertEquals(listOf("BLUE", "PURPLE", "TEAL", "GOOGLE"), Accent.entries.map { it.name })
        Accent.entries.forEach { assertEquals(it, Accent.of(it.name)) }
        assertEquals("没选过，或者从更新的版本恢复来的", listOf(Accent.BLUE, Accent.BLUE), listOf(Accent.of(null), Accent.of("以后才有的主题")))
    }

    @Test fun 选了谷歌主题_重开还在() {
        val dir = Files.createTempDirectory("gymlog").toFile()
        newStore(dir).update { it.copy(accent = Accent.GOOGLE.name) }
        assertEquals(Accent.GOOGLE, Accent.of(newStore(dir).data.accent))
    }

    @Test fun 每个主题的字都看得清() = each { name, accent, night ->
        val c = accent.colors(night)
        readable("$name 按钮上的字", c.onPrimary, c.primary, 4.5)
        readable("$name 浅色块上的字", c.onTertiaryContainer, c.tertiaryContainer, 4.5)
        readable("$name 卡片上的链接", c.onTertiaryContainer, c.surfaceContainer, 4.5)
        for ((where, back) in listOf("卡片" to c.surfaceContainer, "页面" to c.surface, "输入框" to c.secondaryContainer)) {
            readable("$name ${where}上的正文", c.onSurface, back, 7.0)
            readable("$name ${where}上的次要文字", c.onSurfaceVariantSummary, back, 4.5)
        }
        readable("$name 几选一里选中的字", c.onTertiaryContainer, c.surfaceContainerHighest, 4.5)
    }

    @Test fun 每类内容的颜色都看得清() = each { name, accent, night ->
        val h = accent.hues(night)
        val card = accent.colors(night).surfaceContainer
        // 日历和补剂按钮里有字
        for ((what, hue) in listOf("训练" to h.training, "身体" to h.body)) {
            readable("$name $what 上的字", hue.on, hue.fill, 4.5)
            readable("$name $what 的曲线", hue.fill, card, 3.0)
        }
        readable("$name 热身的勾", h.warmUp.on, h.warmUp.fill, 3.0)
        for ((what, hue) in listOf("训练" to h.training, "热身" to h.warmUp, "身体" to h.body, "对" to h.right, "错" to h.wrong, "提示" to h.tip)) {
            readable("$name $what 浅色块上的字", hue.onSoft, hue.soft, 4.5)
        }
        // 收起来的卡片上，做完几个就亮几个小点，纪录旁边有颗星：要么比卡片深得多，要么颜色鲜亮，和没做的灰点一眼分得开
        fun vivid(c: Color) = maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue)
        for ((what, hue) in listOf("训练" to h.training, "热身" to h.warmUp, "纪录" to h.record)) {
            val idle = accent.colors(night).secondary
            assertTrue("$name $what 的小点看不清", contrast(hue.mark, card) >= 3 || vivid(hue.mark) - vivid(idle) > 0.6f)
        }
        readable("$name 纪录两个字", h.record.onSoft, card, 4.5)
        h.digits.forEach { readable("$name 已练天数", it, card, 3.0) }
    }

    @Test fun 原来的主题只有一个主色_谷歌分成几色() {
        for (accent in Accent.entries - Accent.GOOGLE) for (night in listOf(false, true)) {
            val c = accent.colors(night)
            val h = accent.hues(night)
            val main = Hue(c.primary, c.onPrimary, c.tertiaryContainer, c.onTertiaryContainer)
            listOf(h.training, h.warmUp, h.body, h.record, h.wrong).forEach { assertEquals(accent.label, main, it) }
            listOf(h.right, h.tip).forEach { assertEquals(accent.label, c.onSurface to c.secondaryContainer, it.onSoft to it.soft) }
            assertEquals(listOf(listOf(c.primary)), listOf(h.digits, h.bar, accent.swatch(night)).distinct())
        }
        for (night in listOf(false, true)) {
            val h = Accent.GOOGLE.hues(night)
            assertEquals("训练、热身、身体、做错了，各一种颜色", 4, setOf(h.training, h.warmUp, h.body, h.wrong).size)
            assertEquals("训练和按钮是同一种蓝", Accent.GOOGLE.colors(night).primary, h.training.fill)
            assertEquals(4, h.bar.toSet().size)
            assertEquals(h.bar.toSet(), Accent.GOOGLE.swatch(night).toSet())
        }
    }
}
