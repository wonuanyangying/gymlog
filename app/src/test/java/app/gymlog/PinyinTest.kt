package app.gymlog

import app.gymlog.data.*
import org.junit.Assert.*
import org.junit.Test

/** 动作库按拼音排。电脑上的中文次序和手机的差一点：不常用的字（髋、踝、蚌）电脑排在最后，这几个只能在手机上看。 */
class PinyinTest {
    private val rare = setOf('髋', '踝', '蚌')

    @Test fun 每个动作归到对的字母() {
        // 首字 → 字母，照《新华字典》的音；弹力带念 tán
        val right = mapOf(
            'A' to "阿", 'B' to "保背波抱", 'C' to "侧超锤", 'D' to "大单地凳登低动", 'E' to "俄", 'F' to "反俯辅", 'G' to "杠高鸽弓跪", 'H' to "哈后壶户蝴划", 'J' to "集健肩颈卷", 'K' to "开抗靠空",
            'L' to "两六罗", 'M' to "毛猫牧木", 'N' to "鸟农", 'P' to "爬泡跑平", 'Q' to "骑前曲轻", 'S' to "山上绳史手双死", 'T' to "弹提跳腿臀T", 'W' to "腕握", 'X' to "下相箱小行胸悬斜", 'Y' to "哑眼仰引婴硬原", 'Z' to "早窄战站掌直自钻最坐左",
        ).flatMap { (letter, firsts) -> firsts.map { it to letter } }.toMap()
        val names = Catalog.library.map { it.exercise.name }
        assertEquals("有没列到的首字，补上再看归得对不对", emptySet<Char>(), names.map { it.first() }.toSet() - right.keys - rare)
        names.filter { it.first() !in rare }.forEach { assertEquals(it, right[it.first()], Pinyin.letterOf(it)) }
    }

    @Test fun 按字母排_同一个字母里再按拼音() {
        val names = listOf("坐姿划船", "90/90 拉伸", "哑铃卧推", "弹力带拉开", "T 杠划船", "阿诺德推举", "提踵", "哑铃耸肩", " 臀桥", "保加利亚分腿蹲", "自己起的名字", "plank")
        val sorted = Pinyin.sort(names) { it }
        assertEquals("A B P T T T T Y Y Z Z #", sorted.joinToString(" ") { "${Pinyin.letterOf(it)}" })
        assertEquals(listOf("哑铃耸肩", "哑铃卧推"), sorted.filter { it.startsWith("哑铃") })
        assertEquals("数字开头的放最后", "90/90 拉伸", sorted.last()); assertEquals('#', Pinyin.letterOf("")); assertEquals('#', Pinyin.letterOf("★ 收藏"))
    }

    @Test fun 排完一个不少_字母是连着的() {
        val sorted = Pinyin.sort(Catalog.library) { it.exercise.name }
        assertEquals(Catalog.library.toSet(), sorted.toSet()); assertEquals(Catalog.library.size, sorted.size)
        val letters = sorted.map { Pinyin.letterOf(it.exercise.name) }
        assertEquals("同一个字母的都挨着，点字母才跳得准", letters.distinct().size, letters.zipWithNext().count { it.first != it.second } + 1)
    }
}
