package app.gymlog.data

import java.text.CollationKey
import java.text.Collator
import java.util.Locale

/** 按拼音排名字，和手机通讯录一样。系统自带的中文次序就是拼音次序，拿每个字母排最前的那个字当分界，就知道一个字归哪个字母。 */
object Pinyin {
    private val collator = Collator.getInstance(Locale.CHINA)

    /** 没有字以 I、U、V 开头。 */
    private const val LETTERS = "ABCDEFGHJKLMNOPQRSTWXYZ"

    /** 每个字母排最前的字。手机和电脑（跑单元测试）的次序差一点，各写一个，用排得更前的那个。 */
    private val FIRSTS = "阿啊 八芭 嚓擦 哒搭 妸蛾 发 旮噶 哈 讥击 咔喀 垃 妈 拿 噢哦 趴啪 七期 然 撒 他塌 挖 夕昔 压 匝".split(" ")
        .map { pair -> pair.map(Char::toString).minWith { a, b -> collator.compare(a, b) } }

    /** 数字、符号开头的，排在最后。 */
    const val OTHER = '#'

    /** 多音字：系统按另一个音排的，换成同音的字再排。“弹力带”的弹念 tán，不是子弹的弹。 */
    private val SAME_SOUND = mapOf('弹' to '谈')

    fun letterOf(name: String): Char {
        val first = name.trimStart().firstOrNull() ?: return OTHER
        val c = SAME_SOUND[first] ?: first
        if (c in 'a'..'z' || c in 'A'..'Z') return c.uppercaseChar()
        if (!Character.isIdeographic(c.code)) return OTHER
        return LETTERS[FIRSTS.indexOfLast { collator.compare(it, c.toString()) <= 0 }.coerceAtLeast(0)]
    }

    /** 先按字母，同一个字母的再按拼音。 */
    fun <T> sort(items: List<T>, nameOf: (T) -> String): List<T> {
        class Row(val item: T, val letter: Char, val key: CollationKey)
        return items.map { item -> nameOf(item).trimStart().let { name -> Row(item, letterOf(name), collator.getCollationKey(name.map { SAME_SOUND[it] ?: it }.joinToString(""))) } }
            .sortedWith(compareBy<Row> { it.letter == OTHER }.thenBy { it.letter }.thenBy { it.key }).map { it.item }
    }
}
