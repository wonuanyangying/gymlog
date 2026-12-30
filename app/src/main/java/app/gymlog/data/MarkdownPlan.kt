package app.gymlog.data

import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * AI 直接用文字写的计划：Markdown，或者从聊天软件里复制出来、格式丢了一半的文字。
 *
 * 这里只管认字：哪些行是同一天，哪一行是动作，数字说的是组数还是重量。读出来的 json 和 AI 按格式写的一样，
 * 名字对目录、漏写的补默认值、数字合不合理，都还是 readPlan 来管。
 * 拿不准的不硬读：像动作却没读懂的行放进 skipped，让用户自己看。
 */
internal class MarkdownPlan(val json: JsonObject, val skipped: List<String>)

/** 计划再长也就几千字。再长多半是别的文件，读它只会卡住界面。 */
private const val MAX_PLAN_CHARS = 60_000
private const val MAX_LINE = 1_500

/** 一个动作都没认出来就返回 null。 */
internal fun readMarkdown(text: String, known: Known): MarkdownPlan? {
    if (text.length > MAX_PLAN_CHARS) return null
    val lines = linesOf(text)
    // 先只认写明了周几、第几天的标题；一天都没有，再把“推日”“胸部训练日”这种小标题当成一天
    return PlanReader(known, lines, loose = false).plan() ?: PlanReader(known, lines, loose = true).plan()
}

// ---------- 整理文字 ----------

private const val CJK = "\\u4e00-\\u9fff"
private const val HAN = "一二两三四五六七八九十"
/** 表格格子里的换行。 */
private const val BR = '\u0002'
/** 读过的数字换成它，同一个数字不会当两样用。 */
private const val USED = '\u0001'
/** 表格的次数一栏常常只写数字，补上这个当单位；是次还是秒，要看是什么动作。 */
private const val BARE = '\uE000'

private val REPAIRS = listOf(
    "([0-9])\\uFE0F?\\u20E3" to "$1. ", // 1️⃣
    "[\\u200B-\\u200F\\u2060\\uFE0E\\uFE0F\\uFEFF]" to "", // 看不见的字符
    "[\\u00A0\\u2000-\\u200A\\u202F\\u205F\\u3000]" to " ",
    "[✕✖╳⨯]|\\\\times(?![a-zA-Z])" to "×", "(?<=[^\\s|])[ \\t]*(?:➡|⇒|[-=]>)[ \\t]*(?=[^\\s|])" to "→",
    "<[bB][rR] ?/?>" to "$BR", "(?m)(?<=[$CJK)）])$BR(?=[(（]?[A-Za-z][A-Za-z '’-]+[)）]?\\s*(?:$BR|\\||$))" to " ", // 名字下面另起一行写的英文，还是同一个名字
    "</?[a-zA-Z][^<>\\n]{0,100}>" to "",
    "&nbsp;" to " ", "&times;" to "×", "&amp;" to "&", "&[gl]t;" to "",
    "!?\\[([^\\[\\]\\n]{0,200})\\]\\([^()\\n]{0,500}\\)" to "$1", // 链接只留文字
    "https?://[^\\s)）]{1,500}" to "",
    "\\[\\^?[0-9]{1,3}\\^?\\]|【[0-9]+†[^】\\n]{0,80}】" to "", // 引用角标
    "~~[^~\\n]{1,80}~~" to "", // 划掉的
    "\\\\\\|" to "/", "\\\\(?=[-~*_#.+()\\[\\]])" to "",
    "(?m)^([ \\t]*(?:[-*+•·●○▪◦]|[0-9]{1,2}[.、)]))\\t+(?=[^\\t\\n]*$)" to "$1 ", // 从文档里复制时，编号后面是制表符
    "半\\s*个?小时" to "30分钟", "半\\s*分钟" to "30秒",
).map { (from, to) -> Regex(from) to to }

private val ENGLISH_DAYS = listOf("sun", "mon", "tue", "wed", "thu", "fri", "sat")
/** 缩写后面跟着小写单词的，例如“Sun exposure”，不是周几。 */
private val ENGLISH_DAY = Regex("(?<![A-Za-z])(?:(?i:(?:sun|mon|tues|wednes|thurs|fri|satur)days?)|(?:SUN|MON|TUE|WED|THU|FRI|SAT|Sun|Mon|Tues?|Wed|Thu(?:rs?)?|Fri|Sat)(?= *(?:[^a-z ]|$)))(?![A-Za-z])", RegexOption.MULTILINE)

/** 汉字的数只在“组、次、分钟”前面才换成数字，不然“三头下压”“周二”“一、”都会被改坏；“第三组”“最后一组”说的是第几组，也不换。 */
private val HAN_COUNT = Regex("(?<![第后前每上下首末$HAN])([$HAN]{1,3})(?:(\\s*[-–—~～至到]\\s*)([$HAN]{1,3}))?(?=\\s*(?:组|轮|次(?![数性])|遍|分(?:钟|半|[0-9$HAN])|秒|小时|公斤|千克))")
private val HAN_TENS = Regex("(?<![第$HAN])([$HAN]?十[$HAN]?)(?=\\s*(?:个|下|步)(?![$CJK]))")
private val HALF_MINUTE = Regex("([0-9]{1,2})\\s*分钟?半钟?")
private val MINUTE_SECOND = Regex("([0-9]{1,2})\\s*(?:分钟?|min|['′])\\s*([0-9]{1,2})\\s*(?:秒钟?|s(?:ec)?(?![a-zA-Z])|[\"″])")
private val REST_CLOCK = Regex("((?:休息|间歇|间隔|[Rr]est)[^0-9\\n]{0,4})([0-9])[:：]([0-9]{2})(?![0-9])")

private fun han(text: String): String {
    fun digit(c: Char) = if (c == '两') 2 else "零一二三四五六七八九".indexOf(c)
    val ten = text.indexOf('十')
    if (ten < 0) return text.map(::digit).joinToString("-") // “三四组”是 3 到 4 组
    return ((if (ten == 0) 1 else digit(text[0])) * 10 + if (ten == text.lastIndex) 0 else digit(text.last())).toString()
}

private fun digit(text: String) = (if (text[0] in HAN) han(text) else text).toInt()

private fun tidy(text: String): String {
    val half = text.replace("\r\n", "\n").replace('\r', '\n').map { if (it in '０'..'９' || it in 'Ａ'..'Ｚ' || it in 'ａ'..'ｚ') it - 0xFEE0 else it }.joinToString("")
    fun MatchResult.seconds(at: Int) = "${groupValues[at].toInt() * 60 + groupValues[at + 1].toInt()}秒"
    return REPAIRS.fold(half) { t, (from, to) -> t.replace(from, to) }
        .replace(ENGLISH_DAY) { WEEKDAY_NAMES[ENGLISH_DAYS.indexOf(it.value.take(3).lowercase())] }
        .replace(HAN_COUNT) { m -> han(m.groupValues[1]) + m.groupValues[2] + m.groupValues[3].let { if (it.isEmpty()) "" else han(it) } }
        .replace(HAN_TENS) { han(it.value) }
        // 1分半、1分30秒、1:30，都写成 90 秒
        .replace(HALF_MINUTE) { "${it.groupValues[1].toInt() * 60 + 30}秒" }.replace(MINUTE_SECOND) { it.seconds(1) }.replace(REST_CLOCK) { it.groupValues[1] + it.seconds(2) }
}

private val TIMES = Regex("(?<=[0-9组次轮个下斤)]|sets?|reps?|kg)\\s*[x*]\\s*(?=[0-9(每各左单])")

/** 全角变半角，各种横线变成一种，乘号都写成 ×。一个字换一个字，位置不变：在换过的文字上找，回原文里取。 */
internal fun String.key(): String = String(CharArray(length) { i ->
    when (val c = if (this[i] in '！'..'～') this[i] - 0xFEE0 else this[i]) {
        '–', '—', '−', '‐', '‑', '‒', '―', '〜', '~' -> '-'
        '【', '〔', '「', '『' -> '['
        '】', '〕', '」', '』' -> ']'
        else -> c.lowercaseChar()
    }
}).replace(TIMES) { it.value.replace('x', '×').replace('*', '×') }

/** 配成对的最外层括号，和落单的括号。 */
private fun brackets(key: String): Pair<List<IntRange>, Set<Int>> {
    val pairs = mutableListOf<IntRange>()
    val open = ArrayDeque<Int>()
    val alone = mutableSetOf<Int>()
    key.forEachIndexed { i, c ->
        if (c == '(' || c == '[') open.addLast(i)
        else if (c == ')' || c == ']') { if (open.isEmpty()) alone += i else open.removeLast().let { from -> pairs.removeAll { it.first > from }; pairs += from..i } }
    }
    return pairs to alone + open
}

/** 用括号外面的分隔符切成几段。 */
private fun String.topRanges(separator: Regex): List<IntRange> {
    val key = key()
    val (inside, _) = brackets(key)
    val out = mutableListOf<IntRange>()
    var from = 0
    for (m in separator.findAll(key)) if (inside.none { m.range.first in it }) { out += from until m.range.first; from = m.range.last + 1 }
    return out.apply { add(from until length) }
}

private fun String.topSplit(separator: Regex): List<String> = topRanges(separator).map { substring(it).trim() }

/** 抹掉一段文字，位置留着空格。 */
private fun String.erase(pattern: Regex): String {
    val chars = toCharArray()
    pattern.findAll(key()).forEach { m -> chars.fill(' ', m.range.first, m.range.last + 1) }
    return String(chars)
}

private const val EDGES = " \t:：,，、;；|｜·•-–—~～=→>/+×_.。@"
private val SPACES = Regex(" {2,}")
private fun String.tight() = trim { it in EDGES }.replace(SPACES, " ")
private fun String.letters() = count { it.isLetter() }

/** 去掉落单的括号；整段都在一对括号里，这对括号也不要。“【周二 胸】”读掉周二剩下“胸】”，“（22 lb）”就是“22 lb”。 */
private fun String.bare(): String {
    val t = tight().let { s -> val (_, alone) = brackets(s.key()); s.filterIndexed { i, _ -> i !in alone } }.tight()
    return if (t.length > 2 && brackets(t.key()).first.singleOrNull() == t.indices) t.substring(1, t.lastIndex).tight() else t
}

// ---------- 一行一行 ----------

private const val BOLD = 10
private const val PLAIN = 20
/** 大表里的一天，和表格里的一行。 */
private const val ROW = 30

/**
 * 一行字。rank 是第几层：# 标题 1 到 6，整行加粗 10，普通行从 20 起，缩进越多越大，带小点或编号的又深一层。
 * 后面的行 rank 比动作大，说的就还是这个动作。mark：'-' 小点，'1' 编号，'a' 字母，'|' 表格，' ' 没有。row 是表格里这一行原来的样子。
 */
private class Line(val text: String, val rank: Int, val indent: Int = 0, val mark: Char = ' ', val cells: List<String>? = null, val row: String? = null) {
    val key = text.key()
    val head get() = rank <= BOLD
}

private val QUOTE = Regex("^(?:\\s*>)+ ?")
private val RULE = Regex("^[-*_=—–·.~\\s]{3,}$|^(?:```|~~~).*")
private val SECTION_NUMBER = Regex("^(\\**)[0-9]{1,2}(?:\\.[0-9]{1,2})+[.、]?\\s*") // “### 2.1 周二”
private val BULLET = Regex("^(?:[-+*](?=\\s)|[-+](?=[$CJK*])|[•●○◦▪▫■□◆◇‣⁃·∙★☆►▶➤➢✓✔✅☑☐✦✧√❌❎❗⚠⭐]|\\[[ xX✓√]?\\](?=\\s))\\s*")
private val LETTER_ONLY = Regex("[A-Ha-h][.、)）]\\s*") // “B. 主项”下面才是编了号的动作
private val NUMBERED = Regex("^(?:[(（](?:[0-9]{1,2}|[$HAN]{1,3})[)）]|[0-9]{1,2}\\s*(?:[.、．](?![0-9])|[)）])|[$HAN]{1,3}\\s*[、.．]|[①-⑳❶-❿➀-➉]|[A-Ha-h][0-9]?[.、)）](?=\\s|[$CJK])|[A-Ca-c][0-9]\\s+(?=[$CJK]))\\s*")

/** 写在一行中间的编号：“1. 哑铃卧推 4×10 2. 绳索夹胸 3×12”“①…②…”。 */
private const val NUMBER_LEAD = "(?:([①-⑳])|([0-9]{1,2})\\s*[.、)）](?![0-9]))\\s*"
private val INLINE_NUMBER = Regex("(?:^|(?<=[\\s:：;；])|(?=[①-⑳]))$NUMBER_LEAD(?=\\p{L})")

/** 编号换成分号，好按分号拆开。要接着往下数的才算，“RPE 8. 休息 90 秒”不是编号。第一个编号可能已经当成行首的记号去掉了。 */
private fun String.unnumbered(): String {
    val numbers = INLINE_NUMBER.findAll(this).map { m -> m.groupValues[1].firstOrNull()?.let { it - '①' + 1 } ?: m.groupValues[2].toInt() }.toList()
    return if (numbers.isNotEmpty() && numbers[0] in 1..2 && numbers.last() > 1 && numbers.zipWithNext().all { (a, b) -> b == a + 1 }) replace(INLINE_NUMBER, "；") else this
}

private fun linesOf(text: String): List<Line> = tidy(text).lines().flatMap { raw ->
    val line = raw.replace(QUOTE, "")
    val indent = line.takeWhile { it == ' ' || it == '\t' }.fold(0) { n, c -> n + if (c == '\t') 4 else 1 }
    val cells = if (line.length > MAX_LINE) null else cellsOf(line)
    if (line.length > MAX_LINE) listOf(Line("", PLAIN)) // 这么长的一行是文章，不是计划
    else if (cells != null) listOf(Line(cells.filter { it.isNotEmpty() }.joinToString(" | ") { it.replace(BR, '，') }, PLAIN + 1, indent, if ('\t' in line || line.trim().startsWith("|")) '|' else ' ', cells))
    else line.split(BR).map { lineOf(it, indent) }
}

private fun cellsOf(line: String): List<String>? {
    val t = line.trim()
    if (t.startsWith("#")) return null
    if ('\t' in t) return line.trimEnd().split('\t').map { it.unmarked() }.takeIf { cells -> cells.count { it.isNotEmpty() } > 1 }
    if (!t.startsWith("|") && t.count { it == '|' } < 2 || t.length < 2) return null
    return t.removePrefix("|").removeSuffix("|").split('|').map { it.unmarked() }
}

private fun lineOf(part: String, indent: Int = 0): Line {
    var s = part.trim()
    val level = s.takeWhile { it == '#' }.length
    s = s.drop(level).trim()
    if (level > 0) s = s.replace(SECTION_NUMBER, "$1")
    if (RULE.matches(s)) return Line("", PLAIN)
    var mark = ' '
    // 记号可能叠着写：“- [ ] 哑铃卧推”“**1. 哑铃卧推**”“🔸 1. 热身”
    repeat(4) {
        s = s.trim { it.isWhitespace() || it.isSurrogate() }
        val star = if (s.startsWith("**")) "**" else ""
        val inner = s.removePrefix("**")
        val (kind, hit) = BULLET.find(inner)?.let { '-' to it } ?: NUMBERED.find(inner)?.let { '1' to it } ?: return@repeat
        if (mark == ' ') mark = if (kind == '1' && LETTER_ONLY.matches(hit.value)) 'a' else kind
        s = star + inner.substring(hit.value.length)
    }
    val t = s.trimEnd(' ', ':', '：')
    val bold = mark == ' ' && t.length > 4 && t.startsWith("**") && t.endsWith("**") && t.indexOf("**", 2) == t.length - 2
    return Line(s.unmarked(), if (level in 1..6) level else if (bold) BOLD else PLAIN + minOf(indent, 40) * 2 + if (mark == ' ') 0 else 1, indent, mark)
}

private val STAR_TIMES = Regex("(?<=[0-9组次gG斤克])( *)\\*( *)(?=[0-9每])")
private val STYLE_MARKS = Regex("\\*+|__|~~|`+")
private fun Char.isSymbol() = isSurrogate() || this in '\u2600'..'\u27BF' || this in '\u2B00'..'\u2BFF' || this in '\u2300'..'\u23FF' || this in '\u25A0'..'\u25FF'

/** 去掉加粗、斜体、代码的记号和表情符号。数字中间的星号是乘号，要留着。 */
private fun String.unmarked(): String = replace(STAR_TIMES, "$1×$2").replace(STYLE_MARKS, "").map { if (it.isSymbol()) ' ' else it }.joinToString("").replace(SPACES, " ").trim()

// ---------- 哪一天 ----------

/** 一天的标题：“周二：胸”“Day 1 - 推（周二）”“【周二】胸”。rest 是去掉周几、第几天以后剩下的文字。 */
private class Head(val weekdays: List<Int>, val tags: List<String>, val rest: String)

private const val WEEK = "(?:周|星期|礼拜)"
private const val DAY = "[一二三四五六日天]"
private val ONE_DAY = Regex("$WEEK\\s?($DAY|[1-7](?![0-9]))")
/** “周二、周五”“周一三五”“周一至周五”。只写一个字的，后面不能再跟别的字，不然“周一、三头”会认成周一和周三。 */
private val MORE_DAYS = Regex("\\s*(-|至|到|[/、,&+和与及]|或)?\\s*(?:$WEEK($DAY)|($DAY)(?=$DAY*(?![$CJK])))")
private const val NOT_COUNT = "(?!\\s*(?:组|轮|次|个|天|周|分|秒|小时|公斤|kg|×))"
private val TAGS = listOf(
    "(?:day|session|workout)\\s*([0-9]{1,2}|[a-g])(?![0-9a-z$CJK])", "第\\s*([0-9]{1,2}|[$HAN]{1,3})\\s*(?:天|日|练|次训练|个?训练日|次课|节课?)",
    "(?:训练日?|课程?)\\s*([a-g]|[0-9]{1,2}|[一二三四五六七])(?![0-9a-z$CJK])$NOT_COUNT", "([a-g])\\s*日(?![$CJK])",
).map(::Regex)
private val SHORT_TAG = Regex("d([0-9])(?![0-9a-z$CJK])") // 正文里的“D3”是维生素
private val MORE_TAGS = Regex("\\s*[/&、,+和]\\s*(?:day|第|训练日?)?\\s*([0-9]{1,2}|[a-g])(?:天|日)?(?![0-9a-z$CJK])$NOT_COUNT")
/** “2026-12-29”“12月29日”“12/29”“29号”“Dec 29”。 */
private const val DATE = "(?:[0-9]{4}\\s*[-/.年]\\s*[0-9]{1,2}\\s*[-/.月]\\s*[0-9]{1,2}|[0-9]{1,2}\\s*[/月]\\s*[0-9]{1,2}|[0-9]{1,2}(?=\\s*[日号])|(?:jan|feb|mar|apr|may|june?|july?|aug|sept?|oct|nov|dec)(?:r?uary|ch|il|ust|ember|ober)?\\.?\\s*[0-9]{1,2}(?:st|nd|rd|th)?(?:,?\\s*[0-9]{4})?)" +
    "(?![0-9])\\s*[日号]?"
private const val GAP = "[\\s\\[(|·•:,/)\\]-]*"
/** 周几前面可能还有“训练日：”“2.1”“第 1 周”和日期。“12-29”容易和“3-4 组”混，紧接着写了周几才当日期。 */
private val HEAD_OPEN = Regex("(?:(?:训练日|日期|星期|时间|训练时间)\\s*[:|]\\s*|[今明后]天\\s*)?(?:[0-9]{1,2}(?:\\.[0-9]{1,2})+\\s+)?(?:(?:第\\s*(?:[0-9]{1,2}|[$HAN]{1,3})(?:\\s*-\\s*[0-9]{1,2})?\\s*周|week\\s*[0-9]{1,2})[\\s:|·•,/-]*)?" +
    "[\\s\\[(]*(?:(?:$DATE|[0-9]{1,2}[.-][0-9]{1,2}(?![0-9]))$GAP)?")
private val HEAD_GAP = Regex("$GAP(?:($DATE)$GAP)?")
private val ASIDE = Regex("[(\\[|·•:/-]\\s*(?:$DATE$GAP)?(?=$WEEK)")
private val ASIDE_END = Regex("\\s*(?:[)\\]|·•:,/-]|$)")

private const val BODY = "胸|背|肩|腿|臀|手臂|臂|腹|核心|腰|上肢|下肢|上半身|下半身|上身|下身|全身|三头|二头|肱|推|拉"
private val BODY_WORD = Regex(BODY)
private val ABOUT = Regex("$BODY|有氧|恢复|放松")
/** 周几后面没有空格、冒号时，剩下的都得是“练胸”“腿部训练”“休息”这类字，不然多半是一句话：“周一开始……”。 */
private val BODY_ONLY = Regex("^[\\s,]*(?:练|做|主练)?(?:$BODY|三角|股|有氧|无氧|力量|耐力|训练|锻炼|休息|恢复|主动|完全|放松|循环|综合|日|天|部|肌|群|大|小|前|后|侧|中|可选|选练|选做|早上?|晚上?|上午|下午|中午|轻|重|强度|低|高|[+、/&和与,\\s])+(?:$|[:(|;。-])")
private val SENTENCE = Regex("^[\\s,]*(?:我|你|他|她|之间|到|开始|不|别|就|也|都|再|才|要|应该|请|去|会|想|可以|因为|如果|所以)")

private fun dayIndex(c: Char) = if (c == '天' || c == '7') 0 else if (c in '1'..'6') c - '0' else "日一二三四五六".indexOf(c)

private fun weekdaysAt(key: String, from: Int): Pair<List<Int>, Int>? {
    if (key.startsWith("周末", from)) return listOf(6, 0) to from + 2
    val first = ONE_DAY.matchAt(key, from) ?: return null
    val found = mutableListOf(dayIndex(first.groupValues[1][0]))
    var at = first.range.last + 1
    while (true) {
        val more = MORE_DAYS.matchAt(key, at) ?: break
        val day = dayIndex((more.groupValues[2] + more.groupValues[3])[0])
        when (more.groupValues[1]) {
            "-", "至", "到" -> while (found.last() != day) found += (found.last() + 1) % 7
            "或" -> Unit // 二选一，按前一个
            else -> found += day
        }
        at = more.range.last + 1
    }
    return found.distinct() to at
}

/** “第一天”“训练日 A”“Day 1 / Day 4”，统一成 1、a 这样的记号，总览和后面的详细安排才对得上。 */
private fun tagsAt(key: String, from: Int, strong: Boolean): Pair<List<String>, Int>? {
    fun tag(text: String) = if (text[0] in HAN) han(text) else text
    val first = TAGS.firstNotNullOfOrNull { it.matchAt(key, from) } ?: SHORT_TAG.matchAt(key, from)?.takeIf { strong } ?: return null
    val found = mutableListOf(tag(first.groupValues[1]))
    var at = first.range.last + 1
    while (true) {
        val more = MORE_TAGS.matchAt(key, at) ?: break
        found += tag(more.groupValues[1])
        at = more.range.last + 1
    }
    return found.distinct() to at
}

/** strong：本来就是标题或表格的格子，周几写在后面的括号里也算。 */
private fun headOf(text: String, strong: Boolean): Head? {
    val key = text.key()
    var weekdays = emptyList<Int>()
    var tags = emptyList<String>()
    var end = 0
    var at = HEAD_OPEN.matchAt(key, 0)!!.range.last + 1
    while (true) {
        val next = (if (weekdays.isEmpty()) weekdaysAt(key, at)?.also { weekdays = it.first } else null)
            ?: (if (tags.isEmpty()) tagsAt(key, at, strong)?.also { tags = it.first } else null) ?: break
        end = next.second
        val gap = HEAD_GAP.matchAt(key, end)!!
        gap.groups[1]?.let { end = it.range.last + 1 } // “周二，12月29日：胸”
        at = gap.range.last + 1
    }
    val tail = key.substring(end)
    // “第一天（周二，约60分钟）”，括号里的逗号不是一句话的停顿
    val aside = tail.startsWith(",") && brackets(key.substring(0, end)).second.isNotEmpty()
    if (end > 0 && tail.isNotEmpty() && !aside && tail[0] !in " :)]|·•-/([>=_.→" && BODY_ONLY !in tail || end > 0 && !strong && SENTENCE in tail) return null
    if (weekdays.isEmpty() && (tags.isNotEmpty() || strong)) for (m in ASIDE.findAll(key, end)) {
        val from = m.range.last + 1
        val (days, to) = weekdaysAt(key, from) ?: continue
        if (ASIDE_END.matchAt(key, to) != null) return Head(days, tags, text.substring(end, from) + text.substring(to))
    }
    return if (weekdays.isEmpty() && tags.isEmpty()) null else Head(weekdays, tags, text.substring(end))
}

/** 一份计划按周分成好几段：“第 2 周”“第 3-4 周”“第二阶段”。numbers 是第几周到第几周，没写的是空的；rank 是分段标题的层级。 */
private class Week(val name: String, val numbers: List<Int>, val rank: Int)

private const val NTH = "([0-9]{1,2}|[$HAN]{1,3})"
private const val WEEK_NAME = "第\\s*$NTH\\s*(?:周\\s*)?(?:[-至到、和]\\s*第?\\s*$NTH\\s*)?周(?![期末]|$DAY)|weeks?\\s*([0-9]{1,2})(?:\\s*-\\s*([0-9]{1,2}))?(?![0-9])"
private const val PHASE_NAME = "第\\s*$NTH\\s*个?(?:阶段|月)|阶段\\s*$NTH|(?:phase|month)\\s*[0-9]"
private val WEEK_NO = Regex(WEEK_NAME)
private val PHASE = Regex(PHASE_NAME)
/** 整行只写了第几周、或者哪个阶段练几周：“第一周（适应期）”“第二阶段：增肌期”。“第2周：每组多做 2 次”是说怎么加量，“第一阶段：热身”是一天里面的。 */
private val WEEK_LINE = Regex("^(?:(?:$WEEK_NAME)(?:训练|计划|安排)*(?:\\s*\\([^()]*\\)|[\\s:·|-]*[$CJK]{1,8}(?:期|阶段|周))?|(?:$PHASE_NAME)(?:[\\s:·|-]*[$CJK]{1,8}期|\\s*\\([^()]*(?:周|week)[^()]*\\)))\\s*:?$")

private fun weekName(numbers: List<Int>) = if (numbers.min() == numbers.max()) "第 ${numbers.min()} 周" else "第 ${numbers.min()}–${numbers.max()} 周"

private fun weekOf(text: String, rank: Int): Week? {
    val key = text.key()
    val numbers = WEEK_NO.find(key)?.let { m -> m.groupValues.drop(1).filter { it.isNotEmpty() }.flatMap { (if (it[0] in HAN) han(it) else it).split('-') }.map { it.toInt() } }
    return if (numbers != null) Week(weekName(numbers), numbers, rank) else PHASE.find(key)?.let { Week(text.substring(it.range), emptyList(), rank) }
}

private val OPTIONAL = Regex("可练可不练|可选|选做|选练|机动|optional")
private val REST_DAY = Regex("^(?:(?:完全|彻底|全天|元旦|节日|假期)?休息(?!\\s*:?\\s*约?\\s*[0-9])|放假|全休|rest(?![a-z]|\\s*:?\\s*[0-9])|off(?![a-z]))") // “休息 90 秒”是组间休息
/** 练不练都行的日子：有内容就标成可选，没内容就是休息。 */
private val EASY_DAY = Regex("(?:主动|积极|动态)恢复|恢复日|放松日|(?:或者?|/)\\s*(?:完全)?休息")
private val TITLE_NOISE = listOf(
    "(?:约|大约|共|总时长|时长|预计|用时|训练时间|时间)?\\s*:?\\s*约?\\s*[0-9]{1,3}(?:\\s*-\\s*[0-9]{1,3})?\\s*(?:分钟|小时|min(?:ute)?s?(?![a-z])|h(?![a-z]))\\s*(?:左右|以内)?",
    "(?<![0-9a-z])$DATE", "[0-9]{4}\\s*[-/.年]\\s*[0-9]{1,2}\\s*月?", "[0-9]{1,2}:[0-9]{2}(?:\\s*-\\s*[0-9]{1,2}:[0-9]{2})?", OPTIONAL.pattern, "\\([^()]*[0-9]\\s*(?:组|次|轮|秒|个动作)[^()]*\\)",
    "[(\\[][\\s,、|·/:-]*[)\\]]",
).map(::Regex)
private val BRACKET_EDGE = Regex("(?<=[(（\\[【])[\\s,，、|·/:：;；]+|[\\s,，、|·/:：;；]+(?=[)）\\]】])")
private val TITLE_LEAD = Regex("^(?:训练日|训练内容|训练重点|今日训练|训练)\\s*(?=[:：（(])|^训练日(?=\\s)|^练(?=$BODY)")
private val CLAUSE = Regex("[,;。!?]")
private val CLAUSE_OR_LIST = Regex("[、,;。]")
private const val MAX_TITLE = 16

/** 标题里只留练什么，去掉日期、时长和“可选”。整句话不适合当标题，只取前半句。 */
private fun titleOf(text: String): String {
    val t = TITLE_NOISE.fold(text) { acc, noise -> acc.erase(noise) }.replace(BRACKET_EDGE, "").bare().replace(TITLE_LEAD, "").bare()
    val title = if (t.length > MAX_TITLE) t.topSplit(CLAUSE).first() else t
    return if (title.letters() > 0 && title.length <= 40) title else ""
}

// ---------- 小标题 ----------

private enum class Part { MAIN, WARM, CARDIO, STRETCH, TIPS }

/** extra 是括号里的和时长，例如“正式训练（每个动作 3 组）”“有氧 20 分钟”；inline 是冒号后面直接写的内容。 */
private class Label(val part: Part, val name: String, val extra: String, val inline: String)

private const val WARM_WORDS = "(?:(?:(?:训练|运动|练)?前|开始前|全身|动态|基础|充分|关节|肩部?|[上下]肢|先)\\s*)?(?:热身(?![组后完不])|激活|准备活动|动态拉伸|关节活动|warm[\\s-]?ups?)(?:活动|运动|部分|环节|阶段|激活|动作|准备|训练|拉伸|操)*" +
    "(?:\\s*[+&/与和及、]\\s*(?:激活|动态拉伸|拉伸|关节活动|活动度|动员|活动|准备)[^\\s:(,;。]{0,6})*"
private const val STRETCH_WORDS = "(?:(?:(?:训练|运动|练)(?:后|完|结束后?)|结束后?|最后|全身|收尾)\\s*)?(?:(?:静态)?拉伸|放松|冷身|冷却|整理(?:运动|活动)|舒缓|泡沫轴|cool[\\s-]?down|stretch(?:ing|es)?)(?:放松|拉伸|活动|运动|部分|" +
    "环节|阶段|整理|动作|训练|恢复|滚动)*" +
    "(?:\\s*[+&/与和及、]\\s*(?:放松|拉伸|冷身|整理|恢复)[^\\s:(,;。]{0,6})*"
private const val CARDIO_WORDS = "(?:(?:(?:训练|练|力量)(?:后|完)|最后|收尾|低强度|中低?强度|可选)\\s*)?(?:有氧|心肺|cardio|hiit)(?:训练|运动|部分|环节|收尾|结束|练习)*"
private const val MAIN_WORDS = "(?:正式|主要?|力量|核心|辅助|孤立|复合|重点|抗阻|器械|徒手|今日|当天|腹部|单关节|多关节)?(?:训练|动作|部分|内容|环节|阶段|项目?|安排|计划)+|主项|辅项|辅助|正式组|收尾|(?:超级组|巨人组|循环组?)\\s*[0-9a-g$HAN]?|main(?:\\s*(?:workout|" +
    "lifts?|work|sets?))?|strength(?:\\s*(?:training|work))?|workout|accessor(?:y|ies)(?:\\s*work)?|exercises?|" +
    "(?:$BODY)(?:部|肌)?(?:训练|动作|部分)?(?:\\s*[+/、&和与]\\s*(?:$BODY)(?:部|肌)?(?:训练)?)*"
/** 小标题后面只能是括号、时长、冒号；“放松肩膀，不要耸肩”是一句话。 */
private const val LABEL_END = "\\s*((?:\\([^()]*\\))?\\s*(?:约|共)?\\s*(?:[0-9]{1,3}(?:\\s*-\\s*[0-9]{1,3})?\\s*(?:分钟|min(?:ute)?s?))?\\s*(?:\\([^()]*\\))?)\\s*(?:$|[:|]\\s*|-\\s+)"
private val LABELS = listOf(Part.WARM to WARM_WORDS, Part.STRETCH to STRETCH_WORDS, Part.CARDIO to CARDIO_WORDS, Part.MAIN to MAIN_WORDS).map { (part, words) -> part to Regex("^($words)$LABEL_END") }
private val WARM_START = Regex("^(?:$WARM_WORDS)")
private val STRETCH = Regex("拉伸|放松|泡沫轴|冷身|stretch|foam roll|cool[\\s-]?down")
private val FOAM_ROLL = Regex("泡沫轴|foam roll")
/** 标题里有这些字，下面讲的就不是动作了。 */
private val TIPS_HEAD = Regex("注意|提示|贴士|提醒|建议|饮食|营养|进阶|渐进|原则|说明|总结|小结|须知|规则|要求|补充|睡眠|替代|替换|备选|常见|问题|为什么|如何|怎么|理由|原因|记录|目标|效果|周期|安全|要点|要领|技巧|装备|清单|下一步|频率|强度(?:控制|说明|安排)|恢复(?:建议|安排)?$|" +
    "tips?(?![a-z])|notes?(?![a-z])|faq|nutrition|diet|progress")
private val TIPS_LINE = Regex("^(?:训练)?(?:注意(?:事项|要点)?|温馨提示|友情提示|提示|小?贴士|提醒|建议|饮食(?:建议|搭配|安排)?|营养(?:建议|补充)?|进阶(?:建议|方式|规则)?|(?:补充)?说明|总结|其[他它]|原则|要求|tips?|notes?)\\s*:?$")
private val HOW_TO = Regex("要点|要领|技巧")

private fun isLabel(key: String) = LABELS.any { it.second.matches(key) }

private fun labelOf(line: Line): Label? {
    for ((part, pattern) in LABELS) {
        val m = pattern.find(line.key) ?: continue
        return Label(part, line.text.substring(m.groups[1]!!.range), line.text.substring(m.groups[2]!!.range), line.text.substring(m.range.last + 1).trim())
    }
    // “热身 快走 5 分钟”“热身5分钟快走”，没有冒号也算
    val warm = WARM_START.find(line.key) ?: return null
    return Label(Part.WARM, warm.value, "", line.text.substring(warm.range.last + 1).trim())
}

// ---------- 数字 ----------

private const val NUM = "[0-9]{1,4}(?:\\.[0-9]{1,2})?"
private const val TO = "\\s*(?:-|至|到)\\s*"
private const val RANGE = "$NUM(?:$TO$NUM)?"
private const val SEC = "秒钟?|s(?:ec(?:ond)?s?)?(?![a-z])"
private const val MIN = "分钟|分(?![$CJK])|min(?:ute)?s?(?![a-z])|个?小时|h(?:ours?|rs?)?(?![a-z])"
private const val TIME = "(?<![0-9.])($NUM)\\s*($SEC|$MIN)?(?:$TO($NUM)\\s*)?($SEC|$MIN)"
private const val KG = "kgs?(?![a-z])|公斤|千克|㎏"
private const val SETS = "组(?![合成数])|轮(?![$CJK])|回合|sets?(?![a-z])"
private const val REPS = "次(?![数序])|下(?![放降蹲压拉落肢斜背])|个(?!\\s*[a-wyz])(?=$|[^$CJK]|[每左以为])|遍|步(?![骤伐频])|rm(?![a-z])|reps?(?![a-z])|$BARE"
private const val SIDE = "每侧|每边|单侧|单边|左右(?:两?[侧边])?各|两[侧边]各|每条?腿|每只?(?:手臂|手|脚)|每臂|/\\s*(?:侧|边|腿|手|臂|side|leg|arm)(?![${CJK}a-z])|(?:each|per)\\s*(?:side|leg|arm)"
private const val COUNT = "[0-9]{1,3}"
private const val COUNTS = "($COUNT)(?:$TO($COUNT))?\\+?"
/** “组数×次数”的后一半。按时间做的动作写成“组数×时间”。 */
private const val AMOUNT = "(?:每组|单组|单次|持续|坚持|保持)?(?:次数?|时间|时长|秒数?)"
private const val WITH = "[×x*/&+、和与及]"
private const val NOT_UNIT = "(?!\\s*(?:-|至|到)?\\s*[0-9.])(?!\\s*(?:$SEC|$MIN|$KG|%|度|°|[瓶盒袋包箱罐块片根条张件杯碗天周月年]))"
private val DIGIT = Regex("[0-9]")
private val NUMBER = Regex(NUM)
private val TIME_SPAN = Regex(TIME)

/** “8-12次”“60秒-90秒”“10kg”：一个数或者一个范围，带着单位。 */
private fun span(unit: String) = "(?<![0-9.])($NUM)\\+?\\s*(?:(?:$unit)?$TO($NUM)\\+?)?\\s*(?:$unit)"

/** 热身组的重量和次数不能算进正式组。 */
private val WARM_SETS = Regex("(?:第\\s*)?[0-9]\\s*组(?:[^0-9,;()|。]{0,4}热身组?(?:(?!正式|工作)[^,;|。、+])*|[^,;|。、]*?\\(\\s*热身[^()]*\\))|热身(?:[^()]|\\([^()]*\\))*?[0-9](?:[^()]|\\([^()]*\\))*?(?=正式|工作组|[,;|。)]|$)")
private val BETWEEN_MOVES = Regex("(?:动作(?:与动作)?之?间|换动作|超级组之?间|循环之?间|部位之?间)[^0-9,;。|]{0,8}$TIME")
/** 几点几分、第几周、强度、节奏、角度、距离、营养……都带数字，但都不是组数、次数或重量。 */
private val NOISE = listOf(
    "[0-9]{4}\\s*[-/.年]\\s*[0-9]{1,2}(?:\\s*[-/.月]\\s*[0-9]{1,2}\\s*[日号]?)?", "[0-9]{1,2}\\s*月(?:\\s*[0-9]{1,2}\\s*[日号]?)?", "[0-9]{1,2}:[0-9]{2}(?:\\s*-\\s*[0-9]{1,2}:[0-9]{2})?",
    "(?:每|一|1)\\s*(?:周|天|日|星期|月|晚)[^0-9,;。|]{0,6}[0-9]{1,2}(?:$TO[0-9]{1,2})?\\s*(?:次|天|练|遍)", "第?\\s*[0-9]{1,2}(?:\\s*-\\s*[0-9]{1,2})?\\s*周(?:后|内|起)?",
    "(?:第|最后|前|后|末)\\s*[0-9$HAN](?:\\s*-\\s*[0-9])?\\s*(?:组|轮|次|遍|天|个(?!动作))", "[0-9]+\\s*(?:个|种|项|套)\\s*(?:动作|练习|训练|部位|循环|肌群)",
    // 要排在单独的百分号前面，不然“坡度 8%”只剩“坡度”两个字
    "(?:坡度|阻力)\\s*[:为约调到]{0,2}\\s*$RANGE\\s*%",
    "@?\\s*(?:rpe|rir)\\s*[:=]?\\s*$RANGE", "$RANGE\\s*(?:rir|rpe)", "@\\s*[0-9](?:\\.5)?(?:\\s*-\\s*[0-9](?:\\.5)?)?(?![0-9.]|\\s*(?:$KG|lb|磅))",
    "(?:保留|预留|留|剩余?|还能做)\\s*[0-9](?:$TO[0-9])?\\s*(?:次|个|下)(?:左右)?的?(?:余力|力)?", "$RANGE\\s*%(?:\\s*的?\\s*1?\\s*rm)?", "(?<![0-9])1\\s*rm",
    "(?:节奏|tempo)[^0-9,;。|]{0,4}(?:[0-9]{3,4}(?![0-9])|[0-9x](?:\\s*[-/:]\\s*[0-9x]){1,3})", "(?<![0-9.-])[0-9](?:\\s*-\\s*[0-9]){2,3}(?![0-9.-]|\\s*(?:$REPS))",
    "(?:离心|向心|顶峰|顶端|底部|最低点|最高点|下放|下降|下落|放下|慢放|还原|上推|推起|起身|停留|停顿|停|挤压|收缩)[^0-9,;。|]{0,6}$TIME", "$TIME\\s*(?:离心|向心|下放|下降|放下|慢放|停顿|停留|顶峰|还原|推起|起身)",
    "$RANGE\\s*(?:度|°)角?", "(?:速度|坡度|阻力|档位|配速|步频)\\s*[:为约调到]{0,2}\\s*$RANGE(?:\\s*(?:km/h|公里/小时|档|%))?",
    "(?:心率|bpm|hr(?![a-z]))[^0-9,;。|]{0,8}$RANGE(?:\\s*(?:次/分钟?|bpm))?", "$RANGE\\s*(?:bpm|(?:次|步|下)\\s*/\\s*(?:分钟?|min))", "每分钟[^0-9]{0,4}$RANGE\\s*(?:次|步|下)",
    "$RANGE\\s*(?:公里|千米|km|米|m(?![a-z0-9])|cm|厘米|公分|毫米|寸|克|g(?![a-z])|毫克|mg|千卡|大卡|卡(?![$CJK])|kcal|毫升|ml|升(?![$CJK])|l(?![a-z])|岁|元)",
).map(::Regex)
private val DISTANCE = Regex("$RANGE\\s*(?:公里|千米|km|米|m(?![a-z0-9]))")

private const val REST = "(?:组间|每组)?\\s*(?:休息|间歇(?![跑训性])|间隔|(?<!间)歇|rest)(?:时间|时长)?"
private val RESTS = listOf("$REST[^0-9,;。|$USED]{0,6}$TIME", "组间\\s*:?\\s*$TIME", "$TIME\\s*的?\\s*$REST", "休\\s*$TIME").map(::Regex)
private val REST_NUMBER = Regex("$REST[^0-9,;。|$USED]{0,4}([0-9]{2,3})(?:$TO([0-9]{2,3}))?(?![0-9.])")

private val LATER_WEIGHT = Regex("(?:每周|每次|每两周|下次|下周|以后|之后|逐步|逐渐|再|可以?|适当|\\s)*(?:加重|增加|递增|提升|提高|(?<!附)加到?|增至|上调|减轻?|降低?|\\+)[^0-9,;。|]{0,6}${span(KG)}")
private const val LB = "lbs?(?![a-z])|磅|pounds?|斤"
private val OTHER_WEIGHT = Regex(span(LB))
private val WEIGHT = Regex(span(KG))
/** “第 1 组”“第 3-4 组”“后 2 组”“2 组”。 */
private const val WHICH = "(第|前|后|最后)?\\s*([0-9$HAN])(?:\\s*[-、和]\\s*([0-9$HAN]))?\\s*组"
private const val BY_EACH = "(?:\\s*[/每单]\\s*[只手边侧])?"
private const val LOAD = "$NUM\\s*(?:$KG)$BY_EACH"
private const val ANY_LOAD = "(?:$NUM\\s*(?:$KG|$LB)$BY_EACH|自重)"
/** 一组：“第 1 组：10kg×12”“12次（10kg）”“10kg×12×2组”。 */
private const val ONE_SET = "(?:$WHICH\\s*[:,×]?\\s*)?(?:每[只手边侧]|单只|加)?\\s*(?<![0-9.])(?:$ANY_LOAD(?:\\s*×\\s*$COUNTS|\\s*[/,(]?\\s*做?$COUNTS(?=\\s*(?:$REPS)))(?![0-9.])(?:\\s*(?:$REPS))?\\)?(?:\\s*×\\s*[1-9]\\s*组)?|" +
    "$COUNTS\\s*(?:(?:$REPS)\\s*[×/,(@]?|×)\\s*(?:每[只手边侧]|单只)?\\s*$ANY_LOAD\\)?)"
/** 每组的重量不一样，一组一组写的。 */
private val SET_BY_SET = Regex("$ONE_SET(?:[\\s、,;/→+|()]+$ONE_SET)+|(?=第[^组]*[-、和])$ONE_SET")
/** “8/10/12kg”“40kg→45kg→50kg”，一组比一组重。只写了两个的，“40kg，每边10kg”“10kg、12kg”说不准，只认箭头和斜杠；斜杠两边有空格的是分隔符：“3 × 12 / 10kg”。 */
private val STEPS_WEIGHT = "$NUM(?:\\s*(?:$KG)$BY_EACH)?".let { step ->
    Regex("(?<![0-9.×-])(?:(?:$step(?:/|\\s*→\\s*))+|(?:$step\\s*、\\s*){2,}|(?:$step\\s*-\\s*){2,}|(?:$LOAD\\s*[,;]\\s*){2,})$LOAD|(?:$WHICH\\s*[:,]?\\s*用?\\s*$LOAD[\\s、,;/→]*){2,}")
}
private val WHICH_SETS = Regex(WHICH)
private val LOADS = Regex(ANY_LOAD)
private val REPS_BEFORE = Regex("(?:^|[^0-9×.\\s])\\s*[0-9]{1,2}(?:-[0-9]{1,2})?\\s*×\\s*$")
private const val HOLDER = "(?:hand|side|dumbbell|db|arm)"
private val EACH_BEFORE = Regex("(?:(?:in\\s*)?(?:each|per)\\s*(?:hand|arm|side)|每只|单只|每个|单个|每支|每只?手|单手|双手各|两手各|每边|单边|每侧|单侧|左右各|两[侧边]各|两只各|各|(?<![0-9.×-])(?:2\\s*[×只个支]|两[只个]|一对)\\s*×?)\\s*(?:手?持|拿|用)?\\s*(?:哑铃|壶铃)?\\s*(?:约|" +
    "大约|大概|从|为|是|:)?\\s*$")
private val EACH_AFTER = Regex("^\\s*(?:(?:/|每|一|单|各|\\(\\s*(?:每|单|一))\\s*(?:只手|只|支|手|边|侧|个)(?:哑铃)?\\s*\\)?|的?\\s*(?:哑铃|壶铃)?\\s*\\(?\\s*(?:×\\s*2(?![0-9.]|\\s*(?:×|-|组|次|下|个))只?|一对|" +
    "两[只个]|2只|双只)\\s*\\)?|\\(?(?:in\\s*)?(?:(?:each|ea(?![a-z]))(?:\\s*$HOLDER)?|(?:per|/)\\s*(?:$HOLDER|ea)|dumbbells?)\\)?)")
private val EACH_WORD = Regex("每[只手边侧]|单只|/\\s*[只手边侧]")
private val ONE_SIDE = Regex("[边侧]|side")
private val TOTAL_BEFORE = Regex("(?:杠铃|哑铃|两[只侧边手]|双手)?\\s*(?:总重量?|合计|总共|共)\\s*:?\\s*约?\\s*$")
private val BODYWEIGHT = Regex("(?<![${CJK}a-z])(?:纯?自重|徒手|无负重|不负重|自身体重|无器械|bodyweight|bw)(?![${CJK}a-z])")

private val SETS_SPAN = Regex(span(SETS))
private val REPS_SPAN = Regex(span(REPS))
private val SIDE_REPS = Regex("(?:$SIDE)\\s*[各做]?\\s*${span(REPS)}")
private val SIDE_WORD = Regex(SIDE)
/** “12/10/8/6次”“12次、10次、8次”：每组次数不一样，取最少和最多。 */
private val LADDER = Regex("(?<![0-9./-])(?:$COUNT(?:\\s*/\\s*$COUNT){2,7}(?:\\s*(?:$REPS))?|$COUNT(?:\\s*-\\s*$COUNT){2,7}(?:\\s*(?:$REPS))?|$COUNT(?:\\s*[,、]\\s*$COUNT){2,7}\\s*(?:次|" +
    "下|reps?)|$COUNT\\s*次(?:\\s*[/、,→]\\s*$COUNT\\s*次)+|(?:(?<=×)\\s*$COUNT(?:\\s*[/、,]\\s*$COUNT)+|$COUNT(?:\\s*→\\s*$COUNT)+)(?:\\s*(?:$REPS))?)(?![0-9./-]|\\s*×)$NOT_UNIT")
private val SLASHED = Regex("(?<![0-9./])($COUNT)\\s*/\\s*($COUNT)(?:$TO($COUNT))?\\s*(?:次|下|reps?)")
private val CROSS = Regex("(?<![0-9.])$COUNTS\\s*\\)?\\s*×\\s*\\(?\\s*$COUNTS$NOT_UNIT")
/** “哑铃卧推 3 8-12”，表格复制出来只剩空格。 */
private val SPACED = Regex("(?<=\\s)([1-9])()\\s+$COUNTS(?=\\s|$|$USED)$NOT_UNIT")
private val STEP = Regex("第\\s*([0-9$HAN])\\s*组")
/** “组数×次数：3×10”的 3 不是次数。 */
private val NAMED_SETS = Regex("组数\\s*[:为是]?\\s*$COUNTS(?!\\s*×)$NOT_UNIT")
private val NAMED_REPS = Regex("次数\\s*[:为是]?\\s*$COUNTS(?!\\s*×)$NOT_UNIT")
/** 组数认出来了，次数就是紧挨着的那个数：“3组，每组 8-12”“10×3组”。 */
private val LONE_REPS = listOf("$USED[\\s×,/|:(]*(?:每组|每轮|各)?[\\s:]*$COUNTS$NOT_UNIT", "(?<![0-9.])$COUNTS\\s*×\\s*$USED").map(::Regex)
private val EACH_SET = Regex("每组\\s*$COUNTS$NOT_UNIT")
/** 重量后面乘的是次数：“10kg×12”。一位数的可能是“×3 组”。 */
private val WEIGHED = Regex("$USED\\s*×\\s*(?![0-4](?![0-9]))$COUNTS$NOT_UNIT(?!\\s*(?:$SETS))")
/** 反过来，次数认出来了，乘号另一边就是组数。“12kg×10”里的 10 是另一种重量的次数。 */
private val LONE_SETS = listOf("(?<![0-9.])([0-9]{1,2})(?:$TO([0-9]{1,2}))?\\s*×", "(?<![g克斤]\\s{0,2})×\\s*([0-9]{1,2})(?:$TO([0-9]{1,2}))?$NOT_UNIT").map(::Regex)
private val TO_FAILURE = Regex("(?<![0-9.])([1-9])()\\s*[×x]\\s*(?=力竭|到力竭|做到力竭|最大次数|尽力|amrap|max)")
private val HOLDING = Regex("(?:保持|坚持|持续|hold)[^0-9,;。|]{0,3}$TIME")
/** 数字读走以后落下的乘号。没读的“12kg 3×8”要整个留在备注里，不能只删乘号。 */
private val DANGLING = Regex("(?<=$USED)\\s*×|×(?=\\s*$USED)")
private val TIED = Regex("(?:×|每组|每次|各|坚持|保持|持续|做|hold)\\s*$")
private val WHOLE_TIME = Regex("(?:约|共|用时|总)\\s*$")

/** 重量说的是每只、每边、一共，还是自重。没说的按动作来。 */
private enum class Load { EACH, SIDE, TOTAL, BODY }

/** 读到的数字，没写的是 null。 */
private open class Found {
    var sets: List<Int>? = null
    var reps: List<Int>? = null
    /** 秒数。minutes：原文写的是分钟，20 分钟是有氧，30 秒是坚持。tied：和组数连着写的，例如 3×30 秒；没连着的可能是休息。 */
    var time: List<Int>? = null
    var minutes = false
    var tied = false
    /** 次数没写单位，平板支撑这种动作就是秒。 */
    var bare = false
    var rest: Int? = null
    var weight: List<Double>? = null
    var load: Load? = null
    var side = false

    val counted get() = sets != null || reps != null || time != null
    val strong get() = sets != null && (reps != null || time != null)

    /** 只补没写的，先写的算数。shared：说的是每个动作，里面只有组数、次数和休息有用。 */
    fun fill(o: Found, shared: Boolean = false) {
        if (sets == null) sets = o.sets
        if (reps == null && time == null && (!shared || o.reps != null || o.tied)) { reps = o.reps; time = o.time; minutes = o.minutes; tied = o.tied; bare = o.bare }
        if (rest == null) rest = o.rest
        if (!shared) { fillWeight(o); side = side || o.side }
    }

    fun fillWeight(o: Found) { if (weight == null && load == null) { weight = o.weight; load = o.load } }
}

private fun <T : Comparable<T>> ends(values: List<T>): List<T> = listOf(values.min(), values.max()).distinct()

/** 从一行里挑出数字和动作名。从最不会认错的数字开始，认过的抹掉，最后才轮到光秃秃的“3×10”。 */
private class Scan(known: Known, val raw: String) : Found() {
    private val odd = known.oddNames.firstOrNull { raw.startsWith(it) }
    private val plain = raw.key()
    private var key: String = plain.replaceRange(0, odd?.length ?: 0, USED.toString().repeat(odd?.length ?: 0))
    /** ' ' 没动过，'n' 读成数字了，'-' 看懂了但不是要的数字。 */
    private val state = CharArray(raw.length) { ' ' }

    private fun mark(range: IntRange, how: Char, fill: Char = USED) {
        state.fill(how, range.first, range.last + 1)
        key = key.replaceRange(range, fill.toString().repeat(range.count()))
    }
    private fun take(pattern: Regex): List<String>? = pattern.find(key)?.let { m -> m.groupValues.also { mark(m.range, 'n') } }
    private fun hide(pattern: Regex) { while (true) mark((pattern.find(key) ?: return).range, '-') }

    /** 从第 at 组开始是一个数或一个范围。 */
    private fun List<String>.ints(at: Int = 1): List<Int> = subList(at, at + 2).mapNotNull { it.toDoubleOrNull()?.toInt() }.sorted().distinct()
    /** 从第 at 组开始是：数、单位、数、单位。前一个没写单位的，和后一个一样。 */
    private fun List<String>.seconds(): List<Int> {
        fun scale(unit: String) = when (unit[0]) { '秒', 's' -> 1; '分', 'm' -> 60; else -> 3600 }
        val (from, fromUnit, to, unit) = subList(1, 5)
        return listOfNotNull(from.toDouble() * scale(fromUnit.ifEmpty { unit }), to.toDoubleOrNull()?.times(scale(unit))).map { it.roundToInt() }.sorted().distinct()
    }

    init {
        hide(WARM_SETS)
        hide(BETWEEN_MOVES)
        rest = RESTS.firstNotNullOfOrNull(::take)?.seconds()?.last() ?: take(REST_NUMBER)?.ints()?.last()
        val varied = readVaried()
        NOISE.forEach(::hide)
        readWeight()
        if (!varied && STEP.findAll(plain).count() > 1) readSteps() else readCounts()
        while (take(DANGLING) != null) Unit
    }

    /** 一组一组写的，写了几组。别处没写组数时用它。 */
    private var steps: Int? = null

    /** 每组的重量不一样：“10kg×12、12kg×10、14kg×8”“40kg→45kg→50kg”。重量、次数取最小到最大，原话整段留在备注里。 */
    private fun readVaried(): Boolean {
        val pairs = SET_BY_SET.find(key)
        val m = pairs ?: STEPS_WEIGHT.find(key) ?: return false
        val which = WHICH_SETS.findAll(m.value).toList()
        val text = m.value.replace(WHICH_SETS, " ")
        val loads = (if (pairs == null) NUMBER else LOADS).findAll(text).map { it.value }.toList()
        val counts = if (pairs == null) emptyList() else NUMBER.findAll(text.replace(LOADS, " ")).map { it.value.toInt() }.toList()
        if (counts.isNotEmpty() && counts.max() < 5) return false // “10kg×2、12kg×2”是一对一对的哑铃
        // “3组：10kg×12、12kg×10、14kg×8”，前面的 3 组说的是一共几组，照平常的读
        val whole = which.singleOrNull()?.takeIf { it.range.first == 0 && it.groupValues[1].isEmpty() }
        val range = m.range.first + (whole?.value?.length ?: 0)..m.range.last
        if (whole == null && (loads.size > 2 || which.isNotEmpty() || pairs != null)) steps = loads.size - which.size + which.sumOf { val (_, kind, from, to) = it.groupValues; if (to.isNotEmpty()) digit(to) - digit(from) + 1 else if (kind == "第") 1 else digit(from) }
        if (counts.isNotEmpty()) { reps = ends(counts); bare = REPS_SPAN !in m.value }
        val kilos = loads.filter { pairs == null || WEIGHT in it }.map { NUMBER.find(it)!!.value.toDouble() }
        weigh(range, kilos, EACH_WORD.find(m.value)?.value.orEmpty(), '-')
        return true
    }

    private fun readWeight() {
        hide(LATER_WEIGHT)
        var m = WEIGHT.find(key)?.takeIf { weight == null }
        // “3×12 - 10kg”是 12 次、10 公斤，不是 10 到 12 公斤
        if (m != null && m.groupValues[2].isNotEmpty() && REPS_BEFORE in key.substring(0, m.range.first)) m = WEIGHT.find(key, m.groups[2]!!.range.first)
        if (m != null) weigh(m.range, NUMBER.findAll(m.value).map { it.value.toDouble() }.toList(), "", 'n')
        hide(OTHER_WEIGHT)
        while (take(BODYWEIGHT) != null) if (weight == null) load = Load.BODY
    }

    /** 记下重量。是每只还是一共，写在前面、中间（said）或者后面，连着数字一起标上。 */
    private fun weigh(range: IntRange, kilos: List<Double>, said: String, how: Char) {
        val before = key.substring(0, range.first)
        val each = EACH_BEFORE.find(before)?.value.orEmpty()
        val total = TOTAL_BEFORE.find(before.dropLast(each.length))?.value.orEmpty()
        val after = EACH_AFTER.find(key.substring(range.last + 1))?.value.orEmpty()
        val words = each + said + after
        if (kilos.isNotEmpty()) weight = ends(kilos)
        load = if (total.isNotEmpty()) Load.TOTAL else if (words.isBlank()) null else if (ONE_SIDE in words && "哑铃" !in words) Load.SIDE else Load.EACH
        mark(range.first - each.length - total.length..range.last + after.length, how)
    }

    /** “第一组 12 次，第二组 10 次，第三组 8 次”。 */
    private fun readSteps() {
        val each = REPS_SPAN.findAll(key).flatMap { it.groupValues.ints() }.toList()
        sets = listOf(STEP.findAll(plain).count())
        if (each.isNotEmpty()) reps = ends(each)
        hide(REPS_SPAN)
    }

    private fun readCounts() {
        sets = (take(SETS_SPAN) ?: take(NAMED_SETS))?.ints()
        if (reps != null) take(REPS_SPAN) // “8-12次（10kg×12、12kg×10、14kg×8）”
        if (reps == null) LADDER.find(key)?.let { m ->
            val steps = NUMBER.findAll(m.value).map { it.value.toInt() }.toList()
            if (steps.max() < 5) return@let // 3-1-1 是节奏
            reps = ends(steps)
            sets = sets ?: listOf(steps.size)
            mark(m.range, '-') // 每组几次的原话留在备注里
        }
        if (reps == null) take(SIDE_REPS)?.let { reps = it.ints(); side = true }
        while (true) { mark((SIDE_WORD.find(key) ?: break).range, 'n', ' '); side = true }
        if (reps == null) take(SLASHED)?.let { (_, a, b, c) ->
            // “3/10次”是 3 组 10 次，“8/10次”是 8 到 10 次
            val paired = sets == null && a.toInt() <= 6 && b.toInt() >= 6
            if (paired) sets = listOf(a.toInt())
            reps = ends(listOfNotNull(a.toInt().takeIf { !paired }, b.toInt(), c.toIntOrNull()))
        }
        if (reps == null) take(REPS_SPAN)?.let { reps = it.ints(); bare = BARE in it[0] }
        if (reps == null) { reps = take(NAMED_REPS)?.ints(); bare = reps != null }
        if (sets == null && reps == null) (take(CROSS) ?: take(SPACED))?.let { m ->
            val a = m.ints(1); val b = m.ints(3)
            // “10×3”多半是 3 组 10 次，组数很少超过 6
            val swapped = a.last() > 6 && b.last() <= 6
            sets = if (swapped) b else a; reps = if (swapped) a else b; bare = true
        }
        if (reps == null) { reps = (LONE_REPS.takeIf { sets != null }?.firstNotNullOfOrNull(::take) ?: take(EACH_SET) ?: take(WEIGHED))?.ints(); bare = reps != null }
        if (reps != null) hide(HOLDING)
        readTime()
        if (sets == null) sets = (if (reps != null || time != null) LONE_SETS.firstNotNullOfOrNull(::take) else take(TO_FAILURE))?.ints() ?: steps?.let(::listOf)
    }

    private fun readTime() {
        val m = TIME_SPAN.find(key) ?: return
        val value = m.groupValues.seconds()
        val before = key.substring(0, m.range.first)
        if (reps == null) { time = value; minutes = m.groupValues[4][0] !in "秒s"; tied = TIED in before }
        // “卧推 4×10 60s”，次数已经有了，剩下的时间就是休息
        else if (rest == null && value.last() in 15..300 && WHOLE_TIME !in before) rest = value.last()
        else return
        mark(m.range, 'n')
    }

    private val nameRun: IntRange? = run {
        val runs = mutableListOf<IntRange>()
        var from = 0
        for (i in 0..raw.length) if (i == raw.length || state[i] != ' ') { if (i > from) runs += from until i; from = i + 1 }
        runs.firstOrNull { r -> cleanName(raw.substring(r)).let { it.letters() >= 2 && !FILLER.matches(it.key()) } }
    }

    /** 第一个数字前面的文字，动作名就在里面；数字写在最前面的，取后面那段。 */
    val name: String = nameRun?.let(raw::substring).orEmpty()
    /** 除了读懂的数字，还写了什么。强度、节奏这些不是要的数字，但用户要看，原样留着。 */
    private fun left(named: IntRange?) = raw.indices.joinToString("") { i -> if (named != null && i in named) " " else if (state[i] == 'n' || raw[i] == BARE) "，" else raw[i].toString() }.asNote()
    val extra: String = left(nameRun)
    /** “组数×次数：3×力竭”这样的栏目里没有动作名，写的都是要留的话。 */
    val words: String get() = left(null)
    val distance = DISTANCE in plain
    /** 一个数字也没看到。 */
    val untouched get() = state.all { it == ' ' }
    val named: Named? by lazy(LazyThreadSafetyMode.NONE) { if (odd != null) Named(listOf(odd), known = true, like = true) else known.namesIn(this) }
}

private val FILLER = Regex("(?:空杆|空杠铃?|起步?|起始|左右|大约|约|建议|推荐|参考|目标|工作|配重片?|每组|每侧|共|各|哑铃|杠铃|壶铃|绳索|器械|自重|徒手|重量|负重|节奏|组数|次数|休息|组间|间歇|正式组?|工作组|有效组|主项|辅项|可选|选做|开始|以上|以内|即可|就行|之间|或|和|与|加|再|做|用|的|为|是|至|到|" +
    "从|每只|单只|每|次|组|[^\\p{L}])+")

/** 去掉读数字以后剩下的边角，只留成句的话；“RPE 8”“20 lb”带着数字，也留着。 */
private fun String.asNote(): String = replace(BRACKET_EDGE, "").topSplit(NOTE_BREAK).map { it.bare() }
    .filter { it.isNotEmpty() && (DIGIT in it && (it.letters() > 0 || '×' in it) || !FILLER.matches(it.key()) || OPTIONAL.matches(it)) }.joinToString("，")
private val NOTE_BREAK = Regex("[,;。|]|→(?!\\s*[0-9])")

// ---------- 动作名 ----------

private const val CARDIO = "有氧|(?<!农夫行)走(?!箭步)|(?<!登山)跑(?!者)|骑|单车|自行车(?!卷腹)|椭圆|划船机|跳绳|游泳|爬楼|爬坡|爬山|登山(?![跑者步])|楼梯|徒步|hiit|tabata|心肺|cardio|walk(?!ing lunge)|(?<![a-z])run|jog|bike|" +
    "cycling|elliptical|treadmill|swim|jump rope|[篮足羽网排]毛?球|乒乓|瑜伽|普拉提|太极|跳舞|舞蹈|健身操|动感|拳击|搏击|踏步|冲刺"
private val CARDIO_WORD = Regex(CARDIO)
private val PLAIN_CARDIO = Regex("(?:$CARDIO|户外|室内|轻松|匀速|快速|慢速|[低中高]等?强度|长距离|间歇|坡度|稳态|交替|任选|[快慢健步行机车操课或和与/、+\\s]|brisk|easy|light|outdoor|indoor|steady|slow|fast|incline|or)+")
private val MOVE_WORD = Regex("$CARDIO|推|拉|蹲|举|划船|卷腹|飞鸟|夹胸|夹背|蝴蝶|提踵|桥|支撑|平板|弯举|屈伸|下压|硬拉|耸肩|跳|登山|波比|转体|挺身|挺髋|踢|抬|蹬|悬垂|走|俯卧|仰卧|引体|虫|鸟狗|超人|伐木|臀冲|外展|内收|[内外]旋|伸展|收腹|爬|press|row|squat|" +
    "curl|raise|pull|push|bench|plank|deadlift|lunge|extension|fl(?:y|ies)|crunch|bridge|thrust|dips?(?![a-z])|shrug|swing|carry|climber|burpee|jump|twist|kick|hold|walk|sit-?up|" +
    "clean|snatch|dead\\s*bug|bird\\s*dog")
/** 有这些字的多半是一句话或别的栏目，不是动作名。 */
private val NOT_NAME = Regex("^(?:我|你|每|组间|共|总|约|第|在|将|当|与|和|或|以|按|请|若|如|可|要|能|本|该|这|那|其|有(?!氧)|没|不|别|勿|越|更|很|太|由)|注意|避免|保持|控制|尽量|感受|收紧|发力|[呼吸]气|呼吸|建议|可以|应该|需要|如果|时候|之后|以后|因为|所以|" +
    "能够|完成|增加|减少|提高|降低|循序|根据|选择|确保|保证|适当|适合|坚持|为主|为止|目标|时长|时间|频率|强度|心率|间隔|休息|间歇(?![跑骑训])|蛋白|碳水|脂肪|热量|饮食|睡眠|喝水|补水|[早午晚加]餐|体重|体脂|周期|组数|次数|训练量|记得|记录|推荐|跳过|替代|替换|备选|不适|疼|教练|视频|单位|说明|" +
    "备注|慢慢|缓慢|推起|举起|放下|回到|还原|重复|双手[握持扶撑放各]|双脚|手肘|膝盖|肩胛|目视|[躺坐站]在|握住|之前|计划|安排|达到|能做|做满|[合总小共]计|总共|次时|组都|[。!?,;]")

private val NAME_LEAD = Regex("^(?:$NUMBER_LEAD|(?:动作|练习|项目)\\s*[0-9$HAN]*\\s*[:.、]\\s*|第\\s*[0-9$HAN]+\\s*个?动作\\s*:?\\s*|动作\\s+(?=[$CJK]{2})|每(?:天|次|晚)\\s*(?=[$CJK]{2})|(?:超级组|巨人组|循环组?)\\s*[a-z0-9]?\\s*:\\s*|" +
    "[0-9]{1,2}\\s+(?=[$CJK])|(?:(?:练|训练|力量|运动)(?:完|后|结束)后?|最后|收尾|然后|接着|先|再|另外|加上|进行|完成|做)\\s*(?=[$CJK]{2}))")
private val NAME_TAIL = Regex("(?<=..)(?:每组|各|共|约|大约|做|(?<![训锻])练|每侧|左右|坚持|保持|持续|正式组?|工作组|重量|组数|次数|休息|组间|进行|完成|重复|动作|从|用|建议)$")
private val NAME_BREAK = Regex("\\s-+\\s|--|[:,。;|]")
private val NAME_JOIN = Regex("[、+,]")
private val CHOICE = Regex("或者?|/")
private val ANGLE = Regex("\\(?\\s*$RANGE\\s*(?:度|°)角?\\s*\\)?")
private val REMARK_TEXT = Regex("[(\\[]([^()\\[\\]]*)[)\\]]")
private val LATIN_WORD = Regex("[A-Za-z][A-Za-z'’-]+")
private val ENGLISH_TAIL = Regex("[$CJK)）]\\s*[(（/\\s]\\s*[A-Za-z][A-Za-z'’ -]+[)）]?$|^[A-Za-z][A-Za-z'’-]+(?: [A-Za-z'’-]+)+\\s*[(（/\\s]")
private val EMPTY_PAIR = Regex("[(（]\\s*[)）]")
private val CHINESE = Regex("[$CJK]")
/** 括号里说的是另一种做法，不能去掉。 */
private val VARIANT = Regex("上斜|下斜|[坐站跪]姿|俯身|仰卧|俯卧|单[臂腿手]|[反正对]握|[窄宽][距握]|史密斯|杠铃|哑铃|绳索|器械|壶铃|弹力带|地面|钻石|澳式|自行车|侧|罗马尼亚|相扑|直腿|行走|交替|辅助|助力|退阶|进阶|或|/|[a-z]")
private val ENGLISH_VARIANT = Regex("(?<![a-z])(?:incline|decline|seated|lying|reverse|close|wide|single|one|smith|sumo|side|hanging|kettlebell|machine|ez|trx|bulgarian|romanian|" +
    "walking|front|assisted|landmine|bent|barbell|dumbbell|db|pendlay|hack)(?![a-z])")
/** 括号里说的是怎么做、怎么换，动作还是这个动作。 */
private val ADVICE = Regex("^(?:可|如|若|没有)|控制|感受|注意|慢|力竭|收紧|发力|建议|目标|练|主要|刺激|针对|激活|每|休息|组|次|秒|度|顶峰|停|标准|重量|中等|热身|收尾|主项|重点|为主|空杆|起步")
private val TAG_REMARK = Regex("主项|重点|可选|选做|推荐|新动作|新增|每[侧边只]")
private val GEAR = Regex("哑铃|杠铃|绳索|器械")

private fun cleanName(text: String): String {
    var t = text.tight()
    while (true) {
        val key = t.key()
        val from = NAME_LEAD.find(key)?.value?.length ?: 0
        val next = t.substring(from, maxOf(from, NAME_TAIL.find(key)?.range?.first ?: t.length)).trimEnd { it in EDGES || it in "(（[【" }.trimStart { it in EDGES || it in ")）]】" }
        if (next == t) break
        t = next
    }
    // “哑铃卧推（上斜，”后半个括号在读数字时切掉了，补上
    return if (brackets(t.key()).second.isNotEmpty() && t.key().lastIndexOf('(') > t.key().lastIndexOf(')')) "$t）" else t
}

private fun chineseOf(name: String) = name.replace(LATIN_WORD, " ").replace(EMPTY_PAIR, " ").replace(SPACES, " ").bare()

/** 一行里的动作名。known：目录或者现在的计划里有；like：目录里没有，但看着像动作。 */
private class Named(val names: List<String>, val known: Boolean, val like: Boolean)

private fun plausible(name: String) = name.letters() >= 2 && name.length <= (if (CHINESE in name) 24 else 45) && NOT_NAME !in name.key()

private fun Known.namesIn(s: Scan): Named? {
    // “胸部：哑铃卧推”“哑铃卧推：平躺在凳子上”，冒号两边都看，先认得的就是名字
    val text = cleanName(s.name)
    // “俯卧撑、臀桥各 3 组”“哑铃卧推，绳索下压 各 4 组”
    val several = text.topSplit(NAME_JOIN).map(::cleanName).filter { it.isNotEmpty() }
    if (several.size > 1 && CARDIO_WORD !in text.key()) several.map { recognize(it, s) }.let { found ->
        if (null !in found) return Named(found.filterNotNull(), known = true, like = true)
        val names = several.mapIndexed { i, it -> found[i] ?: it.takeIf { plausible(it) && MOVE_WORD in it.key() } }
        if (s.strong && null !in names) return Named(names.filterNotNull(), known = false, like = true)
    }
    val parts = text.topSplit(NAME_BREAK).map(::cleanName).filter { it.letters() >= 2 }
    parts.forEachIndexed { i, part ->
        // 后半句里提到的动作名不算：“肩膀不舒服时，俯卧撑也行”
        if (s.counted || parts.take(i).all { isLabel(it.key()) }) recognize(part, s)?.let { return Named(listOf(it), known = true, like = true) }
    }
    val names = parts.map(::short).filter(::plausible)
    val name = names.firstOrNull { !isLabel(it.key()) } ?: names.firstOrNull() ?: return null
    return Named(listOf(name), known = false, like = MOVE_WORD in name.key())
}

/** 认动作名。原样认不出，再试着去掉角度、拆开中英文、去掉括号里的提醒、二选一取第一个。 */
private fun Known.recognize(written: String, s: Scan? = null): String? {
    nameOf(written)?.let { return it }
    var name = written.erase(ANGLE).replace(SPACES, " ").trim()
    nameOf(name)?.let { return it }
    val latin = LATIN_WORD.findAll(name).joinToString(" ") { it.value }
    if (latin.length > 2) {
        val chinese = chineseOf(name)
        val english = nameOf(latin)
        if (chinese.letters() < 2) return english
        // 中文认得、英文说的又不是另一个动作，才算数
        return (nameOf(chinese) ?: firstChoice(chinese))?.takeIf { english == it || english == null && (nameOf("$chinese ($latin)") != null || ENGLISH_VARIANT !in latin.lowercase()) }
    }
    // “哑铃卧推（控制离心）”
    if (REMARK_TEXT.findAll(name.key()).all { m -> ADVICE in m.groupValues[1] && (m.groupValues[1][0] in "可如若没" || VARIANT !in m.groupValues[1]) }) name = name.erase(REMARK_TEXT).trim()
    nameOf(name)?.let { return it }
    if (CARDIO_WORD in name.key()) return null
    firstChoice(name)?.let { return it }
    // “哑铃卧推 主项”“哑铃卧推 上斜”，中间只隔了空格
    if (' ' in name) {
        val first = name.substringBefore(' '); val more = name.substringAfter(' ')
        nameOf("$first（$more）")?.let { return it }
        if (ADVICE in more && VARIANT !in more) nameOf(first)?.let { return it }
    }
    // “深蹲（自重）”“卧推 每只10kg”“卧推 杠铃40kg”：器械写在别处，补上再认
    if (s == null || GEAR in name) return null
    if (s.load == Load.BODY) nameOf("自重$name")?.let { return it }
    val gear = GEAR.find(s.raw)?.value ?: if ("空杆" in s.raw) "杠铃" else if (s.load == Load.EACH) "哑铃" else return null
    return nameOf(gear + name)
}

/** “高位下拉或引体向上”取第一个；“哑铃/杠铃卧推”“卧推（杠铃或哑铃）”先把后半截补上，也取第一个。 */
private fun Known.firstChoice(name: String): String? {
    REMARK_TEXT.find(name.key())?.let { m ->
        val inside = name.substring(m.groups[1]!!.range).split(CHOICE)
        val outside = name.removeRange(m.range).trim()
        if (inside.size > 1) inside.firstNotNullOfOrNull { nameOf("$outside（${it.trim()}）") }?.let { return it }
    }
    val choices = name.split(CHOICE).map { it.trim() }.filter { it.isNotEmpty() }
    if (choices.size < 2) return null
    val last = choices.last()
    return nameOf(choices[0]) ?: last.indices.firstNotNullOfOrNull { nameOf(choices[0] + last.substring(it)) } ?: choices.firstNotNullOfOrNull(::nameOf)
}

/** 目录外的动作，后面跟着的英文名和“主项”这类备注不用留；“TRX 划船”的 TRX 是名字的一部分。去掉以后反而认成别的动作的，也照原样写。 */
private fun Known.short(name: String): String {
    val chinese = chineseOf(name)
    val bare = if (chinese.letters() > 1 && ENGLISH_TAIL in name) chinese
    else REMARK_TEXT.findAll(name.key()).toList().asReversed().fold(name) { acc, m -> if (TAG_REMARK.matches(m.groupValues[1])) acc.removeRange(m.range) else acc }.trim()
    return if (bare.letters() < 2 || nameOf(bare) != null) name else bare
}

// ---------- 一栏一栏写的 ----------

/** 表头，或者“组数：”“要点：”这样的前缀。 */
private enum class Col { NAME, SETS, REPS, BOTH, SWAPPED, WEIGHT, REST, TIME, CUE, NOTE, TITLE, DAY, PART, CONTENT, OTHER }

private val COLS = listOf(
    Col.NAME to "动作.*[×x*/&+、和与及].*组", // “动作与组数”
    Col.CUE to "要点|要领|技巧|关键|细节|感受|呼吸|发力|cue", Col.NOTE to "备注|说明|注意|提示|替代|替换|note|tip",
    Col.SWAPPED to "^[^组]*$AMOUNT[×x*/]组", Col.BOTH to "组数?$WITH+$AMOUNT|^组数?$AMOUNT|^sets?[×x*/&]|训练量|组次", Col.REPS to "次数|^次$|^reps?$|每组|重复|秒数", Col.SETS to "组数|^组$|^sets?$",
    Col.REST to "休息|间歇|组间|rest", Col.WEIGHT to "重量|负重|负荷|weight|load", Col.DAY to "星期|周几|日期|训练日|^天数?$|^日$|^day", Col.TIME to "时长|时间|分钟|duration|time",
    Col.NAME to "动作|练习|项目|exercise|movement|名称", Col.PART to "环节|阶段|部分|模块|板块|类别|分类|步骤|流程|类型", Col.TITLE to "部位|主题|重点|focus", Col.CONTENT to "内容|安排|计划",
    Col.OTHER to "序号|编号|^#$|^no\\.?$|顺序|rpe|rir|强度|节奏|器械|视频|消耗|tempo|肌|目标|目的|muscle",
).map { (col, words) -> col to Regex(words) }
private val HEAD_JUNK = Regex("\\s|\\([^()]*\\)")
/** “原来｜现在”“现在｜调整后”，挨着的两栏是改动前后。 */
private val OLD = Regex("^[原旧]|^(?:之|以)前|^[目当]前|^现[在状]|(?:调整|修改|改动|优化|变更|改)前|^(?:before|old|previous|current)")
private val NEW = Regex("^新|^之后|^现在|^改[为成]|^调整[为成到]|^建议|(?:调整|修改|改动|优化|变更|改)后|^(?:after|new)")
private val MOVE_COLS = setOf(null, Col.NAME, Col.CONTENT, Col.PART)
private val COUNT_COLS = setOf(Col.SETS, Col.REPS, Col.BOTH, Col.SWAPPED)
private val NUMBER_COLS = COUNT_COLS + setOf(Col.WEIGHT, Col.REST, Col.TIME)

private fun colOf(cell: String): Col? = cell.key().replace(HEAD_JUNK, "").let { head -> COLS.firstOrNull { it.second in head }?.first }

private val FIELDS = listOf(
    Col.SWAPPED to "$AMOUNT\\s*[×x*/]\\s*组数?", Col.BOTH to "组数?\\s*$WITH*\\s*$AMOUNT(?:\\s*[/或]\\s*$AMOUNT)?|训练量|组次|sets?\\s*[×x*/&]\\s*(?:reps?|time|duration|secs?)",
    Col.SETS to "(?:正式|总|训练)?组数|sets?", Col.REPS to "(?:每组|重复)?次数(?:\\s*[/或]\\s*$AMOUNT)?|每组|reps?",
    Col.WEIGHT to "(?:建议|参考|起始|初始|推荐|使用|训练)?(?:重量|负重|负荷)|weight|load", Col.REST to "(?:组间)?(?:休息|间歇|间隔)(?:时间|时长)?|组间|rest(?:\\s*time)?", Col.TIME to "(?:每组|单组|单次|持续|坚持|保持|训练)?(?:时间|时长)|坚持|保持|duration|time",
    Col.CUE to "(?:动作|训练|关键|发力)?(?:要点|要领|技巧|细节)|做法|动作(?:描述|说明|步骤|标准|过程)|步骤|呼吸|发力(?:感受?)?|感受|cues?|form", Col.NOTE to "备注|说明|注意(?:事项|点)?|提示|提醒|建议|notes?|tips?",
    Col.OTHER to "替代(?:动作|方案)?|替换(?:动作)?|备选(?:动作)?|可替换(?:为|成)?|进阶|退阶|节奏|速度|tempo|rpe|rir|强度|热身组?|alternatives?",
    Col.TITLE to "(?:训练|锻炼|主练|目标|主要)?(?:部位|重点|主题|肌群|肌肉)|目标|主练|目的|作用|器械|focus|muscles?", Col.NAME to "动作(?:名称)?|练习|项目|exercise",
).map { (col, words) -> col to Regex("^($words)\\s*(?:\\([^()]*\\))?\\s*:\\s*") }

private fun fieldOf(key: String): Pair<Col, MatchResult>? = FIELDS.firstNotNullOfOrNull { (col, pattern) -> pattern.find(key)?.let { col to it } }

private val NUMBERS = Regex("[0-9]+(?:\\.[0-9]+)?(?:\\s*(?:-|至|到|/|→)\\s*[0-9]+(?:\\.[0-9]+)?)*")
private val HAS_UNIT = Regex("$SETS|$REPS|$SEC|$MIN|$KG|lb|磅|斤|%|rm|rpe")
private val POUNDS = Regex("磅|lb")
private val MINUTES = Regex("分|min")
private val EFFORT = Regex("rpe|rir|强度|节奏|tempo")
private val PAIR_SEPARATOR = Regex("(?<=[0-9])\\s*[/,]\\s*(?=[0-9])|(?<=组)\\s*[/,、+]\\s*(?=[0-9])")
private val BY_TIME = Regex("^[^次]*(?:秒|时间|时长|time|duration|secs?)[^次]*$")
private val SET_TIME = Regex("秒|组|坚持|保持")
private val TIMED = Regex("$SEC|$MIN|$REPS")
private val LAST_DIGIT = Regex("[0-9](?=[^0-9]*$)")
private val SWAPPED_PAIR = Regex("($RANGE)\\s*(?:$REPS)?\\s*[×/]\\s*($RANGE)")

/** 单位常常写在表头或者前缀里，格子里只有数字。补上单位，后面就和普通的一行一样读。 */
private fun withUnit(cell: String, col: Col?, header: String): String {
    val key = cell.key()
    fun unit(unit: Any) = NUMBERS.find(key)?.takeIf { HAS_UNIT !in key }?.let { cell.substring(0, it.range.last + 1) + unit + cell.substring(it.range.last + 1) } ?: cell
    return when (col) {
        Col.SETS -> unit("组")
        Col.REPS -> unit(if (BY_TIME in header) "秒" else BARE)
        Col.WEIGHT -> unit(if (POUNDS in header) "磅" else "kg")
        Col.REST -> if (DIGIT in key) "休息" + unit(if (MINUTES in header) "分钟" else "秒") else ""
        Col.TIME -> unit(if (SET_TIME in header) "秒" else "分钟")
        Col.BOTH -> (if ('×' in key) key else key.replace(PAIR_SEPARATOR, "×")).let { if ('×' in it && BY_TIME in header && TIMED !in it) it.replace(LAST_DIGIT, "$0秒") else it }
        // 格子里自己写了“60秒”的，哪个是组数不会弄混
        Col.SWAPPED -> SWAPPED_PAIR.find(key)?.takeIf { TIME_SPAN !in key }?.let { "${it.groupValues[2]}组×${it.groupValues[1]}${if (BY_TIME in header) "秒" else "次"}" } ?: cell
        Col.OTHER -> if (EFFORT in header && DIGIT in key) (if (EFFORT in key || '%' in key) cell else "$header $cell") else ""
        else -> cell
    }
}

// ---------- 一天一天读 ----------

/** 读到的一个动作。组数、次数可能分好几行写，先攒着，读完这一天再定。text 是原话，没读懂时给用户看。 */
private class Move(val text: String, val name: String, val known: Boolean, val like: Boolean, val line: Line) : Found() {
    /** 强度、节奏、替代动作这类备注，和怎么做的要领，分开放：目录外的动作没有说明，要领要单独显示。 */
    val notes = mutableListOf<String>()
    val cues = mutableListOf<String>()
    var distance = false
    /** 写在“有氧”下面的。 */
    var cardio = false
    /** 小标题上写的“每个动作 3 组”，管它下面的每个动作。 */
    var common: Found? = null
    /** 组数、次数是一行一行写的，后面的“休息：90秒”也只说它。 */
    var listed = false
    /** 一组写一行的原话：“第 2 组：10kg × 10次”。 */
    val steps = mutableListOf<String>()
    /** 隔了空行写在后面的话。再往后还有动作，说的才是它；没有了，多半是整天的结语。 */
    val loose = mutableListOf<String>()
    /** 下面还列着别的动作，说明这一行只是小标题，例如“胸部（3 个动作）”。 */
    var group = false
    val real get() = !group && (known || strong)

    /** “第 2 组：10kg × 10次”，一组写一行：组数取最后一组，次数和重量取最少到最多。 */
    fun step(number: Int, s: Found) {
        sets = listOf(number)
        reps = (reps.orEmpty() + s.reps.orEmpty()).ifEmpty { null }?.let(::ends)
        weight = (weight.orEmpty() + s.weight.orEmpty()).ifEmpty { null }?.let(::ends)
        load = load ?: s.load
        rest = rest ?: s.rest
    }

    /** 表格复制出来一格占一行，只剩一个数：先是组数，再是次数，最后是休息。 */
    fun lone(number: List<Int>) {
        if (sets == null && number.size == 1 && number[0] <= 10) sets = number
        else if (reps == null && time == null) { reps = number; bare = true }
        else if (sets == null) sets = number
        else if (rest == null && number.last() >= 30) rest = number.last()
    }
}

/** 热身的一行。读完再拆成动作：有时热身后面忘了写“正式训练”，要能退回去重读。 */
private class Warm(var text: String, val line: Line)

private class Day(val head: Head, val line: Line, var week: Week? = null) {
    var optional = OPTIONAL in head.rest.key() || EASY_DAY in head.rest.key()
    var title = titleOf(head.rest)
    var rest = REST_DAY in title.key()
    /** 在表格里占了几行。只有一行的多半是总览，后面还有详细安排。 */
    var rows = 0
    val moves = mutableListOf<Move>()
    val warmUps = mutableListOf<Warm>()
    val missed = mutableListOf<String>()
    /** 对这一天每个动作都算数的组数、次数和休息。 */
    val shared = Found()
    /** 没缩进、单独一行写的休息。 */
    val rests = mutableListOf<Int>()
    val fresh get() = moves.isEmpty() && warmUps.isEmpty()
}

private val ALL_DAYS = Regex("以上|所有|全部")
private val WARM_MOVE = Regex("热身(?![组后完])")
private val EVERY_MOVE = Regex("(?:每|各|所有|全部|以下)(?:个|项)?(?:的)?(?:动作|练习)|每个(?=\\s*[0-9]+\\s*[组轮×x*])")
/** “第一周每个动作少做 1 组”说的不是平时做几组。 */
private val SOMETIMES = Regex("第\\s*[0-9$HAN]|减|少做|多做|如果|(?<!适)当")
/** 紧跟在动作后面、却在说别的：“本日总组数：16 组”“以上就是周二的安排，加油！”。 */
private val TALK = Regex("^以上|总(?:组数|时长|时间|量|计)|合计|预计|加油|需要我|要不要|祝你|希望|随时|欢迎|" +
    "^(?:训练[前后]|每[日天])?(?:营养|饮食|蛋白|碳水|脂肪|热量|补剂|补水|喝水|水分|睡眠|[加早午晚]餐|nutrition|diet|protein|carbs?|calories|sleep|hydration)[^:]{0,8}:")
private val DAY_NAME = Regex("^(?:(?:$BODY|有氧|力量|push|pull|legs?|upper(?:\\s*body)?|lower(?:\\s*body)?|full\\s*body|chest|back|shoulders?|arms?)(?:部|肌|力)?[\\s+、/&和与,·]*)+(?:(?:训练)?[日天]|" +
    "训练日|day|workout|(?:训练)?\\s*[a-d1-4](?![0-9a-z]))(?=$|[\\s:(|-])")
private val LETTER_DAY = Regex("^([a-g])\\s*[套组]?\\s*(?=$|[(:-])")
private val TITLE_LINE = Regex("^(?:(?:$BODY|有氧|力量|训练|部|肌|大|小|前|后|侧|中|束|头|[\\s+、/&和与,]))+$")
private val TITLE_JUNK = Regex("[^\\p{L}0-9]|训练|[日天部]$")
private val PIECES = Regex("[、,;+]")
private val FIELD_BREAK = Regex("[|,;]")
private val COLON = Regex("(?<![0-9]):|:(?![0-9])") // “18:30”里的不算
private val LONE_NUMBER = Regex(COUNTS)
private val STEP_LINE = Regex("^${STEP.pattern}")
private val NO_UNIT_HEAD = Regex("[^\\p{L}]*")
private val BARE_CELL = Regex("[0-9.\\s-]+")
private val NO_WORDS = Regex("^[^\\p{L}]*[0-9][^\\p{L}]*$")
private val DASH = Regex("[-—–/无]+")
private val RULE_CELL = Regex("\\s*:?[-—–=]+:?\\s*")
private val WARM_BREAK = Regex("[、,;+→]|然后|接着")
private val WARM_WORD = Regex("拉伸|放松|激活|呼吸|绕环")
private val WARM_AMOUNT = Regex("(?:(?:往|向)?[前后左右上下][、,]?(?=[往向前后左右上下各0-9 ])|正反|[顺逆]时针|每[侧边]|单侧|每条?腿|每个方向|各|约|\\s)*[0-9]")
private val WARM_COUNT = Regex("^[^0-9]{0,3}(?:$TIME|${span(REPS)}|${span(SETS)})")

private class PlanReader(private val known: Known, private val lines: List<Line>, private val loose: Boolean) {
    private val days = mutableListOf<Day>()
    /** 标题和训练日同级，却看不出是哪天。下面的动作照样读，最后告诉用户没有导入。 */
    private val strays = mutableListOf<Day>()
    private val everyDay = Found()
    private var day: Day? = null
    /** 前一节是按标题对上总览的，后面几节多半也是。 */
    private var matched = false
    private var part = Part.MAIN
    /** 现在在哪个小标题下面。内容就写在小标题后面的（oneLine），只管这一行。 */
    private var label: Line? = null
    private var oneLine = false
    /** “有氧 20 分钟”“核心训练 10 分钟”先当成一个动作记着；下面写了具体做什么，就不用它了。 */
    private var stand: Move? = null
    private var last: Move? = null
    /** 现在这个小标题上写的“每个动作 3 组”。 */
    private var common: Found? = null
    /** 和上一行之间隔了空行。 */
    private var gap = false
    /** 和上面那个动作之间隔了空行。后面没缩进的话，说的就不是它了。 */
    private var apart = false
    /** 现在读到第几周。later：前面几周已经读到动作了，这里的不再读，只在 unread 里记下是第几周。 */
    private var week: Week? = null
    private var later = false
    private val unread = mutableListOf<Week>()
    /** 后面几周的标题。有的只写了“每个动作加 1 组”，也是没导入的。 */
    private val passed = mutableListOf<Week>()

    fun plan(): MarkdownPlan? {
        var i = 0
        while (i < lines.size) {
            val l = lines[i]
            if (l.cells == null) {
                if (l.text.isEmpty()) { gap = true; apart = true } else { val e = last; read(l); gap = false; if (last !== e) apart = false }
                i++
                continue
            }
            val from = i
            // 有的软件复制出来，表格每行之间会多一个空行
            while (i < lines.size && (lines[i].cells != null || lines[i].text.isEmpty() && lines.getOrNull(i + 1)?.cells?.size == l.cells.size)) i++
            table(lines.subList(from, i).filter { it.cells != null })
            gap = false; apart = false
        }
        return build()
    }

    /** 同一行会从好几个角度看，读过的不用再读。 */
    private val scans = HashMap<String, Scan>()
    private fun scan(text: String) = scans.getOrPut(text) { Scan(known, text) }

    // ---------- 哪一天 ----------

    private fun headAt(l: Line): Head? {
        headOf(l.text, l.head)?.let { return it }
        // 总览里写着“周二 / 周五：A”，后面的“A（胸 + 肩）”就是 A 的标题
        LETTER_DAY.find(l.key)?.let { m ->
            val tag = m.groupValues[1]
            if (days.any { it.head.weekdays.isNotEmpty() && it.title.key() == tag }) return Head(emptyList(), listOf(tag), l.text.substring(m.range.last + 1))
        }
        // 总览写了“周二：胸”，后面只写“【胸】”，按总览对上周几。总览刚写完、或者前一节就是这么对上的才行，
        // 不然“全身”那天下面的小标题“胸部：”也会对上
        val title = titleOf(l.text)
        val overview = day?.line?.rank != ROW && (matched || loose || days.size > 1 && days.takeLast(2).let { (a, b) -> a.fresh && b.fresh && a.line.rank == b.line.rank && b === day })
        val same = if (!overview || l.mark == '-' || !l.head && !TITLE_LINE.matches(title.key())) emptyList()
        else days.filter { it !== day && it.head.weekdays.isNotEmpty() && it.fresh && !it.rest && sameTitle(it.title, title) }
        if (same.isNotEmpty()) { matched = true; return Head(same.flatMap { it.head.weekdays }.distinct(), emptyList(), l.text) }
        // 没有周几、也没有第几天，只有“推日”
        return if (loose && l.mark == ' ' && DAY_NAME in l.key) Head(emptyList(), listOf(plain(l.text)), l.text) else null
    }

    private fun plain(title: String) = title.key().replace(TITLE_JUNK, "")
    private fun sameTitle(a: String, b: String) = plain(a).isNotEmpty() && plain(a) == plain(b)

    private fun open(head: Head, l: Line): Day {
        val d = Day(head, l, week)
        days += d
        day = d
        later = false
        leave()
        // “周二：全身循环（3 轮）”“周二：胸（每个动作 4 组）”，对下面每个动作都算数
        REMARK_TEXT.findAll(head.rest.key()).forEach { d.shared.fill(scan(it.groupValues[1]), shared = true) }
        if (d.rest || l.rank == ROW) return d
        // “周二（胸）：哑铃卧推 3×10，……”：冒号前面是标题，后面是动作；没有动作，或者前面只写了时长，后面的就是标题
        val text = head.rest.trimStart { it in EDGES || it in ")）]】" }
        val colon = text.topRanges(COLON).first().last + 1
        val title = text.substring(0, if (colon < text.length) colon else 0)
        val content = split(text.substring(if (colon < text.length) colon + 1 else 0))
        d.title = titleOf(title).ifEmpty { titleOf(content.lead) }
        if (content.moves.isEmpty() && REST_DAY in content.lead.key()) d.rest = true // “周五（元旦）：休息”
        content.moves.forEach { add(l, it) }
        last = null
        return d
    }

    /** 离开小标题，回到正式训练。 */
    private fun leave() { part = Part.MAIN; label = null; oneLine = false; stand = null; last = null; common = null }

    // ---------- 一行 ----------

    private class Split(val lead: String, val moves: List<String>)

    /** 把写在一行里的几个动作拆开，lead 是第一个动作前面的文字。没有名字的片段（“每只 10kg”“休息 90 秒”）跟着前面的动作。 */
    private fun split(written: String): Split {
        val text = written.unnumbered()
        val ranges = text.topRanges(PIECES)
        // “哑铃卧推：平躺在凳子上，慢慢推起，3 组 10 次”，冒号后面是说明，不再找别的动作
        val explained = text.substring(ranges[0]).topSplit(COLON).let { it.size > 1 && known.recognize(cleanName(it[0])) != null }
        val starts = mutableListOf<IntRange>()
        var names = 0 // 紧挨着的前几段只写了名字
        ranges.forEachIndexed { i, r ->
            val s = scan(text.substring(r).trim())
            val n = s.named
            val start = n != null && if (n.known) s.counted || i == 0 || s.untouched else !(explained && i > 0) && n.like && (s.counted || s.distance)
            if (start && s.counted && names > 0) repeat(names - 1) { starts.removeAt(starts.lastIndex) } // “俯卧撑、臀桥各 3 组”，一起算
            else if (start) starts += r
            names = if (start && !s.counted && n!!.known) names + 1 else 0
        }
        if (starts.isEmpty()) return Split(text, emptyList())
        return Split(text.substring(0, starts[0].first), starts.mapIndexed { i, r -> text.substring(r.first, starts.getOrNull(i + 1)?.first ?: text.length).tight() })
    }

    /** “安排：周二练胸，周三练背，周五练腿”，一句话排了好几天。 */
    private fun openSeveral(l: Line): Boolean {
        val text = l.text.topSplit(COLON).let { if (it.size > 1 && headOf(it[0], l.head) == null) it.drop(1).joinToString("：") else l.text }
        val pieces = text.topSplit(CLAUSE_OR_LIST).filter { it.isNotEmpty() }
        val heads = pieces.map { headOf(it, strong = false)?.takeIf { h -> titleOf(h.rest).isNotEmpty() } }
        if (heads.size < 2 || null in heads) return false
        heads.zip(pieces) { h, piece -> open(h!!, Line(piece, l.rank)) }
        day = null
        return true
    }

    /** “第 2 周”单独一行是分段，读完就算；“第 2 周 周二：胸”记下第几周，还要接着当标题读。 */
    private fun readWeek(l: Line): Boolean {
        val now = weekOf(l.text, l.rank) ?: return false
        val d = day
        val titled = headOf(l.text, l.head) != null
        val top = l.rank < BOLD && (d == null || l.rank <= d.line.rank)
        if (if (titled) WEEK_NO.matchAt(l.key, 0) == null else !top && !WEEK_LINE.matches(l.key)) return false
        week = now
        if (titled) return false
        later = days.any { it.moves.isNotEmpty() && it.week?.name != now.name }
        if (later) passed += now
        if (top) day = null else if (d != null && d.moves.isEmpty()) d.week = now // “周二”下面再分“第 1-2 周”“第 3-4 周”
        return true
    }

    /** 后面几周的动作不读，只记下是第几周。“第一周注意事项”里提到动作的一句话不算。 */
    private fun skip(l: Line) {
        val s = scan(l.text)
        if (s.named?.known == true && (s.strong || l.cells.orEmpty().count { DIGIT in it } > 1 || known.recognize(cleanName(l.text)) != null)) unread += listOfNotNull(week)
    }

    private fun read(l: Line) {
        if (readWeek(l) || openSeveral(l)) return
        headAt(l)?.let { open(it, l); return }
        if (later && l.head && l.rank <= (week?.rank ?: BOLD)) later = false // 和“第 2 周”同级的标题，那一周写完了
        if (later) return skip(l)
        val d = day
        if (d == null) {
            if (EVERY_MOVE in l.key && SOMETIMES !in l.key) everyDay.fill(scan(l.text), shared = true)
            return
        }
        if (d.rest) return
        if (d.title.isEmpty() && d.fresh && label == null && TITLE_LINE.matches(l.key)) { d.title = titleOf(l.text); return }
        val e = last
        val deep = e != null && (e.real || e.like) && l.rank > e.line.rank
        if (!deep || l.head) {
            // 总览写完了，“### 胸 + 三头”是下一节的标题，不是总览最后那天的小标题
            if (l.rank < BOLD && d.line.rank >= PLAIN && d.fresh && d.title.isNotEmpty() && TITLE_LINE.matches(l.key)) { day = null; return }
            // 表格里叫“核心训练”的一行是动作，不是小标题；热身下面写的“泡沫轴放松 3 分钟”是热身的一步，也不是
            labelOf(l)?.takeIf { (l.row == null || it.part != Part.MAIN) && (part != Part.WARM || l.head || FOAM_ROLL !in it.name.key()) }?.let { enter(it, l); return }
            if (l.head && TIPS_HEAD in l.key || TIPS_LINE.matches(l.key)) {
                // “#### 哑铃卧推”下面的“**动作要点**”，后面几行还是在说这个动作
                if (deep && HOW_TO in l.key) return
                leave(); part = Part.TIPS; label = l
                if (l.rank <= d.line.rank) day = null
                return
            }
            // 和这一天同级的标题，又不是动作，说明这一天写完了
            if (l.rank < BOLD && l.rank <= d.line.rank && !isMoveTitle(d, l)) {
                day = if (l.rank < d.line.rank) null else Day(Head(emptyList(), emptyList(), l.text), l).also { strays += it }
                leave()
                return
            }
            val from = label
            if (from != null && l.indent <= from.indent && (oneLine || from.mark != ' ' && l.mark == from.mark)) { part = Part.MAIN; label = null }
        }
        when (part) {
            Part.TIPS -> Unit
            Part.WARM -> warm(l, l.text)
            Part.STRETCH -> {
                // 拉伸后面忘了写小标题，又接着练：写了几组几次的正式动作才算
                val s = scan(l.text)
                if (s.strong && s.named?.known == true && STRETCH !in l.key && !isWarmUp(s.named!!.names[0])) { leave(); item(l, l.text) }
            }
            else -> item(l, l.text)
        }
    }

    /** “### 1. 史密斯卧推”，动作也能写成标题。目录外的要有编号、有组数，或者前面的动作也是这么写的，不然“### 推日”也像动作。 */
    private fun isMoveTitle(d: Day, l: Line): Boolean {
        val s = scan(l.text)
        return s.named?.let { it.known || it.like && (s.counted || l.mark == '1' || d.moves.any { m -> m.line.rank == l.rank }) } == true
    }

    private fun enter(h: Label, l: Line) {
        val d = day!!
        leave()
        part = h.part; label = l
        // “热身：5-8 分钟”，冒号后面只有时长，具体做什么在下面
        oneLine = h.inline.erase(TIME_SPAN).let { it.letters() > 0 && !FILLER.matches(it.key()) }
        val extra = scan(h.extra + " " + if (oneLine) "" else h.inline)
        if (h.part == Part.WARM && oneLine) warm(l, h.inline)
        if (h.part == Part.CARDIO && extra.time != null || h.part == Part.MAIN && !oneLine && l.mark != ' ') {
            stand = Move(l.text, if (h.part == Part.CARDIO) h.name else l.text, known = false, like = h.part == Part.CARDIO, l).also { if (h.part == Part.CARDIO) it.fill(extra) }
            if (!oneLine) { d.moves += stand!!; if (h.part == Part.CARDIO) last = stand }
        }
        if (h.part == Part.MAIN) common = extra
        if ((h.part == Part.MAIN || h.part == Part.CARDIO) && oneLine) item(l, h.inline)
    }

    private fun item(l: Line, text: String) {
        if (field(l, text)) return
        val moves = split(text).moves
        if (moves.size > 1) moves.forEach { add(l, it) } else add(l, text)
    }

    /** 这一行说的是哪个动作：缩进在它下面，或者紧跟着它。 */
    private fun near(l: Line): Move? = last?.takeIf { l.rank > it.line.rank || !apart }
    private fun under(l: Line): Boolean = last.let { it != null && (l.rank > it.line.rank || !gap && it.line.mark != ' ' && l.mark == ' ' && !l.head) }

    /** “组数：3 组”“要点：肩胛收紧”这样一栏一栏写的。 */
    private fun field(l: Line, text: String): Boolean {
        val d = day!!
        val (col, found) = fieldOf(text.key()) ?: return false
        val value = text.substring(found.range.last + 1).trim()
        when (col) {
            Col.NAME -> item(l, value)
            Col.TITLE -> if (split(value).moves.isNotEmpty()) item(l, value) else if (d.title.isEmpty() && d.moves.isEmpty() && BODY_WORD in value) d.title = titleOf(value)
            Col.CUE -> (near(l)?.cues ?: last?.loose)?.add(value)
            Col.NOTE -> near(l)?.let { e -> e.notes += value; if ("建议" in found.value) e.fillWeight(scan(value)) }
            Col.OTHER -> near(l)?.notes?.add(text)
            else -> {
                // 几栏写在一行：“组数：3 | 次数：8-12 | 休息：90秒”
                val numbers = text.topSplit(FIELD_BREAK).map { p ->
                    val (c, f) = fieldOf(p.key()) ?: return@map p
                    val cell = withUnit(p.substring(f.range.last + 1), c, f.value)
                    val s = scan(cell)
                    // “重量：选能做 12 次的”不是次数，“时长：约 55 分钟”说的是一整天
                    if (c == Col.WEIGHT && s.weight == null && s.load == null) { near(l)?.notes?.add(p); "" } else if (c == Col.TIME && s.minutes && s.time!!.last() > 900) "" else cell
                }
                if (col != Col.REST) near(l)?.listed = true
                attach(l, scan(numbers.filter { it.isNotEmpty() }.joinToString("，")), nameless = true)
            }
        }
        return true
    }

    /** 不是新动作的一行，补充上面那个动作。 */
    private fun attach(l: Line, s: Scan, nameless: Boolean = s.name.isEmpty()) {
        val d = day!!
        if (EVERY_MOVE in s.raw.key()) {
            if (SOMETIMES !in s.raw.key()) (if (ALL_DAYS in s.raw || d in strays) everyDay else d.shared).fill(s, shared = true)
            return
        }
        // “**1. 哑铃卧推**”下面空一行才写组数。前面的动作也没写的，说的是每个动作都这么做
        val e = near(l) ?: last?.takeIf { nameless && (s.counted || s.weight != null) && !it.counted && d.moves.all { m -> m === it || m.counted } }?.also { apart = false }
        if (e == null) {
            if (nameless) d.shared.fill(s, shared = true) else if (TALK !in s.raw.key() && !s.raw.key().endsWith(":")) last?.loose?.add(s.raw.tight())
            return
        }
        LONE_NUMBER.matchEntire(s.raw.key().trim())?.let { m -> return e.lone(ends(m.groupValues.drop(1).mapNotNull { it.toIntOrNull() })) }
        val step = STEP_LINE.find(s.raw.key())?.let { digit(it.groupValues[1]) }
        if (step != null || nameless && s.sets == null && s.weight != null && s.reps != null) {
            e.steps += s.raw.tight()
            // 没写第几组的“10kg × 12”，写到第二行才看得出是一组一行
            if (step != null || e.steps.size > 1) return e.step(step ?: maxOf(e.steps.size, e.sets?.last() ?: 0), s)
        }
        if (nameless) {
            if (e.rest == null && s.rest == null && e.reps != null && !s.minutes) e.rest = s.time?.last()
            if (s.counted || s.weight != null) e.listed = true
            if (s.rest != null && l.rank <= e.line.rank && !e.listed) d.rests += s.rest!!
            e.fill(s)
            if (s.words.isNotEmpty()) e.notes += s.words
        } else if (under(l) && (l.rank > e.line.rank || TALK !in s.raw.key())) {
            // “建议从每只 8 kg 开始”是一句话，里面的重量和休息有用，别的数字不一定是这个动作的
            e.fillWeight(s)
            if (e.rest == null) e.rest = s.rest
            e.cues += s.raw.tight()
        }
    }

    private fun isWarmUp(name: String) = Catalog.idOf(name).let { it != null && Catalog.find(it) == null }

    private fun add(l: Line, text: String) {
        val d = day!!
        val s = scan(text)
        val n = s.named
        val e = last
        if (n?.known != true && STRETCH in s.name.key()) return // 没写在“拉伸”下面的拉伸
        // 认得的泡沫轴动作：还没开始练，是热身；练过了再滚，是放松，和别的放松一样不读。写了几组也不是力量动作
        if (FOAM_ROLL in s.name.key()) { if (d.moves.isEmpty()) warm(l, text) else last = null; return }
        if (d.moves.isEmpty() && !s.strong && WARM_MOVE in text) { d.warmUps += Warm(text.replace(WARM_MOVE, ""), l); return } // “快走热身 5 分钟”
        val under = e != null && (e.real || e.like) && under(l)
        // 缩进在动作下面的，写全了组数次数才是另一个动作，不然是补充说明；单独一行的，像动作就先记着
        val makes = n != null && if (under) n.known && s.counted && e!!.name !in n.names || n.like && s.strong else n.known || n.like || s.sets != null || l.row != null || l.mark != ' ' && s.untouched
        if (!makes) {
            // 写了组数次数，名字却读不出来
            if (!under && s.strong && MOVE_WORD in s.name.key() && EVERY_MOVE !in text.key() && l.mark != ' ') d.missed += l.row ?: text else attach(l, s)
            return
        }
        // “热身”两个字没写，直接写了猫牛式 8 次
        if (n!!.known && n.names.all(::isWarmUp) && (s.sets == null && d.moves.isEmpty() || n.names[0] in known.oddNames)) { d.warmUps += Warm(text, l); return }
        if (e != null && !e.counted && !e.known && l.rank > e.line.rank) e.group = true
        // “高位下拉或引体向上”只取第一个，原话留在备注里
        val choice = cleanName(s.name).takeIf { n.known && n.names.size == 1 && it.split(CHOICE).count { part -> CHINESE in part } > 1 }
        val moves = n.names.map { name -> Move(l.row ?: text, name, n.known, n.like, l).also { it.fill(s); it.distance = s.distance; it.common = common; it.cardio = part == Part.CARDIO; it.notes += listOfNotNull(choice, s.extra.ifEmpty { null }) } }
        stand?.let { st ->
            if (part != Part.CARDIO) st.group = true
            else if (moves.all { it.sets == null && it.reps == null }) { d.moves -= st; moves.filter { it.time == null }.forEach { it.fill(st) }; stand = null }
        }
        if (e != null && l.mark != ' ' && l.mark == e.line.mark) e.cues += e.loose
        d.moves += moves
        last = moves.last()
    }

    // ---------- 热身 ----------

    private fun warm(l: Line, text: String) {
        val d = day!!
        val s = scan(text)
        val n = s.named
        val before = d.warmUps.lastOrNull()
        // 热身后面没写“正式训练”就接着练了：换了一种编号，或者写了组数次数、又有重量或休息，或者一做就是三组
        val renumbered = before != null && before.line.mark != l.mark && l.rank <= before.line.rank + 1 && (s.strong || l.mark == '1')
        val formal = s.strong && (s.weight != null || s.rest != null || s.sets!!.last() > 2)
        if (!oneLine && (renumbered || formal) && n != null && n.names.none(::isWarmUp)) { leave(); return item(l, text) }
        val nested = before != null && l.rank > before.line.rank && n?.known != true
        if (nested) before!!.text += (if (DIGIT in before.text) "，" else "：") + text
        else d.warmUps += Warm(text.replaceFirst(" | ", "：").replace(" | ", "，").replace(BARE, '次'), l)
    }

    /** “猫牛式：8 次，慢慢做”是一个动作，“猫牛式 8 次、手臂绕环 10 次”是两个。 */
    private fun warmMoves(text: String): List<JsonObject> {
        val ranges = text.topRanges(WARM_BREAK).filter { text.substring(it).isNotBlank() }
        val knows = { piece: String -> warmMove(piece)?.let { known.recognize(it.first) } != null }
        val whole = ranges.size < 2 || known.oddNames.any { text.startsWith(it) } || ':' in text.substring(ranges[0]).key() && ranges.drop(1).none { knows(text.substring(it)) }
        val out = mutableListOf<Pair<String, String>>()
        for (r in if (whole) listOf(text.indices) else ranges) {
            val piece = text.substring(r)
            // “手臂绕环 10 次，幅度慢慢加大”“手臂绕环，前后各 10 次”：逗号后面没有名字、没有数字的，说的还是前一个
            val detail = out.isNotEmpty() && text[r.first - 1] in "，," && DIGIT !in piece && WARM_WORD !in piece && !knows(piece)
            val move = if (detail) null else warmMove(piece)
            if (move != null) out += move
            else if (out.isNotEmpty()) out[out.lastIndex] = out.last().let { (name, more) -> name to listOf(more, piece.tight()).filter { it.isNotEmpty() }.joinToString("，") }
        }
        // 没有数字的不是“做多少”，是怎么做
        return out.map { (name, more) -> JsonObject(listOfNotNull("name" to JsonPrimitive(name), ((if (DIGIT in more) "amount" else "cue") to JsonPrimitive(more)).takeIf { more.isNotEmpty() }).toMap()) }
    }

    /** 拆成名字和做多少；只有“前后各 10 次”、没有名字的返回 null。 */
    private fun warmMove(text: String): Pair<String, String>? {
        val t = text.tight()
        known.oddNames.firstOrNull { t.startsWith(it) }?.let { return it to t.substring(it.length).tight() }
        val key = t.key()
        val colon = key.indexOf(':')
        val amount = WARM_AMOUNT.find(key)?.range?.first
        val (name, detail) = when {
            colon > 0 -> t.substring(0, colon) to t.substring(colon + 1)
            amount == null -> t to ""
            amount > 0 -> t.substring(0, amount) to t.substring(amount)
            else -> WARM_COUNT.find(key)?.let { t.substring(it.value.length) to it.value } ?: return null // “5 分钟快走”
        }
        val clean = cleanName(name)
        if (clean.letters() < 2 || FILLER.matches(clean.key())) return null
        val found = known.recognize(clean) ?: clean.takeIf { plausible(it.replace("呼吸", "推举")) }?.let { known.short(it) } ?: return null
        return found to detail.bare()
    }

    // ---------- 表格 ----------

    /** 表格的每一行改写成普通的一行再读：周几当标题，动作那行把单位补上。 */
    private fun table(rows: List<Line>) {
        if (rows.size == 1) headOf(rows[0].text, strong = true)?.let { open(it, rows[0]); return }
        // “3组 × 8-12次 | 10kg/只 | 休息90秒”只是拿竖线当逗号用，不是表格
        if (rows.none { r -> r.mark == '|' || r.cells!!.any { BARE_CELL.matches(it.key()) } || isRule(r.cells) || isHeader(r.cells) }) return rows.forEach { read(lineOf(it.text, it.indent)) }
        if (oneLine) leave()
        var heads = emptyList<String>()
        var cols = emptyList<Col?>()
        var columns = emptyMap<Int, Day>()
        var dayCol = dayColumn(rows)
        val outer = week
        var first: Week? = null
        rows.forEachIndexed { i, row ->
            val cells = row.cells!!
            if (isRule(cells)) return@forEachIndexed
            if (rows.getOrNull(i + 1)?.cells?.let(::isRule) == true || isHeader(cells)) {
                heads = cells.map { it.key() }
                // 改动前的那一栏不读，不然会把原来的又导进去
                cols = cells.mapIndexed { c, cell -> if (OLD in heads[c] && heads.getOrNull(c + 1)?.let { NEW in it } == true) Col.OTHER else colOf(cell) }
                dayCol = dayColumn(rows.drop(i + 1))
                // 横着排的周计划，一列是一天
                val across = cells.withIndex().mapNotNull { (c, cell) -> headOf(cell, strong = true)?.takeIf { cell.length <= 24 }?.let { Triple(c, it, cell) } }
                columns = if (across.size < 2 && across.size < cells.size) emptyMap() else across.associate { (c, head, cell) -> c to open(head, Line(cell, ROW)) }
                return@forEachIndexed
            }
            // “周次”一栏，只读第一周的几行；只写一次的，下面空着的几行也是
            cells.firstOrNull { WEEK_LINE.matches(it.key()) }?.let { week = weekOf(it, ROW); first = first ?: week; columns.values.forEach { d -> d.week = first } }
            if (first != null && week?.name != first?.name) return@forEachIndexed skip(row)
            for ((c, d) in columns) if (cells.getOrElse(c) { "" }.isNotEmpty() && !d.rest) { day = d; leave(); cells[c].split(BR).forEach { read(lineOf(it)) } }
            if (columns.isNotEmpty()) return@forEachIndexed
            val head = headOf((if (dayCol < 0) row.text else cells.getOrElse(dayCol) { "" }).replace(BR, ' '), strong = true)
            // 同一天的格子，有的每行都写，有的只写第一行
            if (head != null && day.let { it == null || it.line.rank != ROW || it.head.weekdays != head.weekdays || it.head.tags != head.tags }) open(head, Line(row.text, ROW))
            day?.let { if (it.line.rank == ROW) it.rows++ }
            // 少了几格、和表头对不上的行，当成没有表头
            val named = cols.indexOf(Col.NAME)
            val fits = named < 0 || cells.size >= cols.size || cells.getOrNull(named)?.let { scan(it).name.isNotEmpty() } == true
            val rest = cells.mapIndexed { c, cell -> if (c == dayCol || WEEK_LINE.matches(cell.key()) || head != null && dayCol < 0 && (colOf(cell) == Col.DAY || headOf(cell, strong = true) != null)) "" else cell }
            val kinds = if (fits) cols else emptyList()
            unfold(rest, kinds).forEach { readRow(row, it, kinds, heads) }
        }
        week = outer
        // 每行一天的大表读完，后面的说明不属于最后那天
        if (day?.line?.rank == ROW) { day = null; leave() }
    }

    private fun isRule(cells: List<String>) = cells.all { RULE_CELL.matches(it) }
    private fun isHeader(cells: List<String>) = cells.none { DIGIT in it } && cells.count { colOf(it).let { col -> col != null && col != Col.OTHER } } > 1

    /** 哪一列写的是周几。表头叫什么都有，所以看内容：这一列写了字的格子，个个都是周几。 */
    private fun dayColumn(rows: List<Line>): Int = (0..1).firstOrNull { c ->
        val cells = rows.mapNotNull { r -> r.cells!!.takeUnless(::isRule)?.getOrNull(c)?.replace(BR, ' ')?.ifEmpty { null } }
        cells.isNotEmpty() && cells.all { it.length <= 24 && headOf(it, strong = true) != null }
    } ?: -1

    /** 名字那一格里用 <br> 写了好几行的，拆开；别的格子也是这么多行，就一行对一行。 */
    private fun unfold(cells: List<String>, cols: List<Col?>): List<List<String>> {
        val main = cells.indices.firstOrNull { cols.getOrNull(it) == Col.NAME } ?: cells.indices.firstOrNull { cols.getOrNull(it) == Col.CONTENT } ?: -1
        val count = if (main < 0) 1 else cells[main].count { it == BR } + 1
        val flat = cells.map { it.replace(BR, '，') }
        if (count == 1 || moveCells(flat, cols).size > 1) return listOf(flat)
        return List(count) { i -> cells.map { c -> c.split(BR).let { if (it.size == count) it[i] else c.replace(BR, '，') } } }
    }

    /** 写着动作、又写了组数或时间的是哪几栏。一行一天的大表，动作可能分在“热身｜主训练｜有氧”“动作1｜动作2”几栏里。 */
    private fun moveCells(cells: List<String>, cols: List<Col?>): List<Int> = cells.indices.filter { c -> cols.getOrNull(c) in MOVE_COLS && split(cells[c]).moves.any { scan(it).counted } }

    private fun readRow(row: Line, cells: List<String>, cols: List<Col?>, heads: List<String>) {
        if (later) return skip(row)
        val d = day ?: return
        if (d.line.rank == ROW && d.fresh && cells.any { REST_DAY in it.key() }) d.rest = true
        if (d.rest) return
        fun cell(col: Col?) = cells.filterIndexed { c, text -> cols.getOrNull(c) == col && text.isNotEmpty() && !DASH.matches(text) }
        // 没有表头，或者表头认不出来：写着动作的那一格是内容，都没有就取第一个有字的
        val texts = cell(Col.CONTENT) + cell(null) + cell(Col.TITLE)
        val name = cell(Col.NAME).firstOrNull { scan(it).name.isNotEmpty() } ?: texts.firstOrNull { split(it).moves.isNotEmpty() } ?: texts.firstOrNull { scan(it).name.isNotEmpty() }
        val several = name != null && split(name).moves.size > 1
        // “训练内容｜具体动作”，只写了部位的那一格是标题；“目标肌群”可能说的是一个动作，一行好几个动作的才算
        val about = cell(Col.TITLE).firstOrNull() ?: (cell(Col.CONTENT) + cell(null) + if (several) cell(Col.OTHER) + cell(Col.PART) else emptyList()).firstOrNull { it != name && ABOUT in it && BODY_ONLY in it.key() }
        if (d.line.rank == ROW && about != null) {
            if (d.fresh && (EASY_DAY in about || OPTIONAL in about)) d.optional = true
            // 同一天的几行，部位分开写的连起来：“胸 + 三头”
            val title = titleOf(about)
            if (title !in d.title && d.title.length + title.length <= MAX_TITLE) d.title = listOf(d.title, title).filter { it.isNotEmpty() }.joinToString(" + ")
        }
        cell(Col.PART).firstOrNull()?.let { p -> labelOf(lineOf(p))?.let { enter(it, Line(p, ROW)) } ?: leave() }
        // 热身已经一条条列过了，后面这张有组数的表是正式训练
        if (part == Part.WARM && d.warmUps.any { it.line.row == null } && cols.any { it in COUNT_COLS || it == Col.WEIGHT || it == Col.REST }) leave()
        if ((part == Part.STRETCH || part == Part.TIPS) && Col.NAME in cols && cols.any { it in COUNT_COLS }) leave()

        val whole = cell(Col.NAME).isEmpty()
        val typed = cols.any { it in COUNT_COLS }
        if (name == null) { if (typed && DIGIT in row.text) d.missed += row.text; return }
        val spread = moveCells(cells, cols).takeIf { several || it.size > 1 }.orEmpty()
        var extra = 0
        // 没有表头时，光秃秃的数字按“组数、次数、重量、休息”的顺序
        val order = ArrayDeque(listOf(Col.SETS, Col.REPS, Col.WEIGHT, Col.REST))
        val numbers = cells.mapIndexedNotNull { c, text ->
            val col = cols.getOrNull(c)
            if (text.isEmpty() || text == name || text == about || c in spread || DASH.matches(text)) null
            // 总览里的“60 分钟”是一整天的时长，不是哪个动作的
            else if (col in NUMBER_COLS || col == Col.OTHER) withUnit(text, col, heads[c]).takeUnless { col == Col.TIME && (several || whole && DIGIT in name) }
            // “第1周 | 第2周”“新手 | 进阶”：按第一栏练，后面几栏写进备注，要看得出是哪一栏
            else if (col == null && DIGIT in text && !NO_UNIT_HEAD.matches(heads.getOrElse(c) { "" }) && extra++ > 0) "${heads[c]} $text"
            else if (col == null || col == Col.CONTENT) withUnit(text, if (!typed && NO_WORDS.matches(text)) order.removeFirstOrNull() else null, "") else null
        }.filter { it.isNotBlank() } + if (part == Part.WARM) cell(Col.NOTE) + cell(Col.CUE) else emptyList()
        val line = Line((listOf(lineOf(name).text) + numbers).joinToString(" | "), ROW + 1, mark = '-', row = row.text)
        // “胸+三头<br>哑铃卧推 3×10<br>……”，第一行是标题
        if (whole && d.title.isEmpty() && (TITLE_LINE.matches(name.key()) || cell(Col.CONTENT).isNotEmpty()) && split(name).moves.isEmpty()) {
            d.title = titleOf(name)
            if (CARDIO_WORD !in name.key()) return
        }
        val from = d.moves.size
        if (spread.isEmpty()) read(if (whole) Line(line.text, ROW + 1, mark = '-') else line)
        for (c in spread) {
            val head = Line(heads.getOrElse(c) { "" }, ROW)
            labelOf(head)?.let { enter(it, head) } ?: leave()
            read(Line(cells[c], ROW + 1, mark = '-'))
        }
        val shared = scan(numbers.joinToString(" | "))
        val noted = scan(cell(Col.NOTE).joinToString("，"))
        d.moves.drop(from).forEach { m ->
            m.fill(shared)
            if (m.rest == null) m.rest = noted.rest
            if (noted.load == Load.EACH) m.fillWeight(noted)
            if (spread.isNotEmpty()) m.notes += shared.extra
            m.notes += if (noted.rest == null) noted.raw else noted.extra
            m.cues += cell(Col.CUE)
        }
    }

    // ---------- 拼成计划 ----------

    private fun idOf(m: Move) = known.identify(m.name, "").second
    private fun isCardio(m: Move): Boolean {
        Catalog.find(idOf(m))?.let { return it.isCardio }
        // 表格里组数一栏给有氧填个 1，不算分组做
        if (m.sets != null && m.sets != listOf(1) || m.reps != null) return false
        // 沙袋、踏板只在热身目录里。写在“有氧”下面的，或者一做就是 5 分钟以上的，是有氧，不是“3 组，每组 600 秒”；猫牛式 1 分钟这种短的照旧
        return if (m.known) isWarmUp(m.name) && (m.cardio && m.minutes || m.time.orEmpty().any { it >= 300 }) else CARDIO_WORD in m.name.key() && (m.time == null || m.minutes)
    }

    /** 数字说得通才算读懂。readPlan 遇到不对的数字会整份拒绝，这里先挑出来，只跳过这一行。 */
    private fun understood(m: Move): Boolean {
        if (isCardio(m)) return m.time?.let { it.last() * rounds(m) in 60..18_000 } ?: m.known
        // “有氧”下面只写了打沙袋，没写多久
        if (m.cardio && m.known && !m.counted && isWarmUp(m.name)) return false
        if (m.sets.orEmpty().any { it !in 1..10 } || m.reps.orEmpty().any { it !in 1..200 } || m.time.orEmpty().any { it !in 1..600 }) return false
        // “核心训练 10 分钟”不知道练什么；“高抬腿 1 分钟”是坚持一分钟
        if (!m.known && m.sets == null && m.minutes && m.time!!.last() > 300) return false
        return m.known || m.strong || m.counted && m.like
    }

    /** 有氧也有按组写的，例如“跳绳 5 组 × 1 分钟”。 */
    private fun rounds(m: Move): Int = m.sets?.last()?.takeIf { it in 1..60 } ?: 1

    /** 热身把正式动作也吃掉了：从第一个写了组数次数的正式动作开始，都算正式的。 */
    private fun giveBack(d: Day) {
        if (d.moves.any { !isCardio(it) && it.real }) return
        val from = d.warmUps.indexOfFirst { w -> w.line.row == null && scan(w.text).let { s -> s.strong && s.sets!!.last() > 1 && s.named?.let { n -> n.like && !n.names.any(::isWarmUp) } == true } }
        if (from < 0) return
        val eaten = d.warmUps.drop(from)
        val cardio = d.moves.toList()
        d.warmUps.subList(from, d.warmUps.size).clear()
        d.moves.clear()
        day = d
        leave()
        eaten.forEach { item(it.line, it.text) }
        d.moves += cardio
    }

    private fun exercises(d: Day): List<Move> {
        giveBack(d)
        // 写在一天最后的“组间休息：90 秒”，别的动作都没写休息，说的就是全天
        val lifts = d.moves.filter { !isCardio(it) }
        if (d.rests.size == 1 && d.shared.rest == null && lifts.count { it.rest != null } == 1 && lifts.last().rest != null) d.shared.rest = d.rests[0]
        val out = LinkedHashMap<String, Move>()
        val unsure = mutableListOf<Move>()
        for (m in d.moves) if (!m.group) {
            val written = m.counted
            if (!isCardio(m) && (m.known || m.like || written)) listOfNotNull(m.common, d.shared, everyDay).forEach { m.fill(it, shared = true) }
            val base = known.find(idOf(m)) ?: Catalog.find(idOf(m))
            // “哑铃卧推 3 组 90 秒”：不是按秒坚持的动作，90 秒是休息
            if (m.sets != null && m.time != null && !m.tied && base != null && !base.isCardio && !base.hold) { m.rest = m.rest ?: m.time!!.last(); m.time = null }
            if (!understood(m)) { if (written || m.weight != null || m.distance) d.missed += m.text else unsure += m; continue }
            val id = if (isCardio(m)) "有氧 ${m.name}" else idOf(m)
            val same = out[id]
            when {
                same == null -> out[id] = m
                // 标题里提过一句、或者先只写了名字的，以后面写清楚的为准
                same.line === d.line && m.line !== d.line || !same.counted && written -> { m.fill(same); out[id] = m }
                written && m.line !== d.line -> d.missed += m.text
            }
        }
        val moves = out.values.toList()
        // 和别的动作排在一起、却认不出来的，要告诉用户；单独一行的多半是小标题
        d.missed += unsure.filter { m -> m.line.row != null || m.line.mark != ' ' && moves.any { it.line.mark == m.line.mark && it.line.indent == m.line.indent } }.map { it.text }
        // 标题里的“有氧 20 分钟”，下面写了具体做什么就不重复；没写就排在最后
        val (head, body) = moves.partition { it.line === d.line && isCardio(it) && moves.any { m -> m.line !== d.line } }
        return if (body.any(::isCardio)) body else body + head
    }

    /** 有一个认得的力量动作就算计划。只有“跳绳 3 组”“骑车 1 小时”的，要一半以上的日子都在练才算，不然行程、作业、球赛也成了计划。 */
    private fun isPlan(ready: Map<Day, List<Move>>): Boolean {
        if (ready.values.any { moves -> moves.any { it.known && !isCardio(it) } }) return true
        val training = ready.filterValues { moves -> moves.any { if (isCardio(it)) it.known || PLAIN_CARDIO.matches(it.name.key()) else it.like && it.strong } }.keys
        // “周二：训练 A”和后面的“训练 A”是同一天，只数一次
        val tagged = training.any { it.head.weekdays.isEmpty() }
        fun keys(days: Collection<Day>) = days.flatMap { d -> if (tagged) d.head.tags else d.head.weekdays }.toSet()
        return training.isNotEmpty() && keys(training).size * 2 >= keys(days.filter { !it.rest && !it.optional && (it.title.isNotEmpty() || it in ready) }).size
    }

    /** 一周只能有一份安排：好几周都写了同样的几天，只留第一段。各周写的日子都不重，就不是一周一周分的。 */
    private fun keepFirstWeek(ready: Collection<Day>) {
        val first = ready.firstOrNull()?.week
        val others = ready.filter { it.week != null && it.week?.name != first?.name }
        fun keys(d: Day) = d.head.weekdays.map { "$it" }.ifEmpty { d.head.tags }
        val kept = (ready - others.toSet()).flatMap(::keys)
        // “第 1 周 Day 1-4，第 2 周 Day 5-8”，天数接着往后数，也是一周一周的
        val numbered = first != null && ready.all { it.head.weekdays.isEmpty() }
        if (others.isEmpty() || !numbered && others.none { d -> keys(d).any { it in kept } }) return
        unread += others.map { it.week!! }
        days.removeAll { it.week != null && it.week?.name != first?.name }
    }

    private fun build(): MarkdownPlan? {
        val written = days.associateWith(::exercises).filterValues { it.isNotEmpty() }
        keepFirstWeek(written.keys)
        val ready = written.filterKeys { it in days }
        if (!isPlan(ready)) return null
        val placed = mutableListOf<Pair<Int, Day>>()
        fun place(weekday: Int, same: List<Day>) = same.distinctBy { dayJson(it, ready.getValue(it), weekday) }.forEach { placed += weekday to it }

        // 写明了周几的。总览里也可能写着动作，以后面逐个写的为准
        for (w in WEEK_ORDER) ready.keys.filter { w in it.head.weekdays }.let { here -> place(w, here.filter { d -> d.rows != 1 && ready.getValue(d).any { it.line !== d.line } }.ifEmpty { here }) }
        // 只写了第几天的。总览里说了“周二：训练 A”就放周二；没说就先排现在练的那几天，再从周一开始补
        val late = mutableListOf<Day>()
        val told = mutableSetOf<Day>()
        val slots = known.current.plan.days.filter { !it.optional && it.exercises.isNotEmpty() }.map { it.weekday }.sortedBy(WEEK_ORDER::indexOf) + WEEK_ORDER
        val tagged = ready.keys.filter { it.head.weekdays.isEmpty() }.flatMap { d -> d.head.tags.map { it to d } }.groupBy({ it.first }, { it.second })
        for ((tag, same) in tagged) {
            fun free(weekday: Int) = placed.none { it.first == weekday }
            val overview = days.filter { d ->
                d.head.weekdays.isNotEmpty() && d !in ready &&
                    (tag in d.head.tags || d.title.key() == tag || tag.length > 1 && tag in plain(d.title) || same.any { sameTitle(it.title, d.title) })
            }
            told += overview
            val target = overview.flatMap { it.head.weekdays }.distinct().filter(::free).ifEmpty { listOfNotNull(slots.firstOrNull(::free)) }
            if (target.isEmpty()) late += same.first()
            target.forEach { place(it, same) }
        }

        val first = ready.keys.firstOrNull()?.week?.name
        val notice = unread.firstOrNull { it.name != first }?.let { next ->
            val weeks = (passed + unread).filter { it.name != first }.distinctBy { it.name }
            val all = if (weeks.all { it.numbers.isNotEmpty() }) weekName(weeks.flatMap { it.numbers }) else weeks.joinToString("、") { it.name }
            "${all}的安排没有导入。练完${first ?: "这一份"}，再单独复制${next.name}的内容来导入"
        }
        val skipped = listOfNotNull(notice) + days.flatMap { d ->
            val used = placed.any { it.second === d }
            // 写了练什么、却一个动作都没读出来的日子，也要告诉用户。只读出热身的也算
            val free = if (d.head.weekdays.isEmpty()) d.head.tags.none { it in tagged } else d.head.weekdays.any { w -> placed.none { it.first == w } }
            val empty = free && d !in ready && d !in told && !d.rest && !d.optional && (d.title.isNotEmpty() || d.warmUps.isNotEmpty())
            if (used) d.missed else if (d in late) listOf(d.line.text) else if (empty) d.missed.ifEmpty { listOf(d.line.text) } else emptyList()
        } + strays.flatMap { d ->
            val moves = exercises(d).filter { it.real && it.counted && !isCardio(it) && STRETCH !in it.name.key() }
            if (moves.isEmpty()) emptyList() else listOf(d.line.text) + moves.map { it.text }
        }
        return MarkdownPlan(
            JsonObject(listOfNotNull(
                planName()?.let { "planName" to JsonPrimitive(it) }, weeks()?.let { "cycleWeeks" to JsonPrimitive(it) },
                "days" to JsonArray(placed.map { (w, d) -> dayJson(d, ready.getValue(d), w) }),
            ).toMap()),
            skipped.map { it.replace(BARE.toString(), "").tight() }.distinct().take(MAX_SKIPPED).map { if (it.length > MAX_SKIPPED_TEXT) it.take(MAX_SKIPPED_TEXT) + "…" else it },
        )
    }

    /** 一级标题当计划名；一整句话、或者标题本身就是某一天的，不算。 */
    private fun planName(): String? = lines.firstOrNull { it.rank == 1 }?.takeIf {
        it.text.letters() > 1 && it.text.length <= 40 && NOT_TITLE !in it.key && headOf(it.text, strong = true) == null && labelOf(it) == null
    }?.text

    /** 只认说清楚是计划有多长的：“周期：8 周”“12 周增肌计划”。“每 4 周减载”“坚持 8 周后”都不是。 */
    private fun weeks(): Int? = lines.firstNotNullOfOrNull { l ->
        val m = WEEKS.firstNotNullOfOrNull { it.find(l.key) } ?: if (l.rank == 1) TITLE_WEEKS.find(l.key) else null
        m?.groupValues?.drop(1)?.lastOrNull { it.isNotEmpty() }?.toInt()?.takeIf { it in 1..52 }
    }

    private fun dayJson(d: Day, moves: List<Move>, weekday: Int): JsonObject {
        val ids = moves.filterNot(::isCardio).map(::idOf).toMutableSet()
        val exercises = moves.map { m ->
            if (!isCardio(m)) return@map lift(m)
            // 一天两段有氧，id 不能一样
            val id = known.cardioId(weekday, m.name) ?: Catalog.idOf(m.name)?.takeIf { Catalog.find(it) != null } ?: "cardio-${DAY_IDS[weekday]}"
            val other = if (ids.add(id)) null else generateSequence(2) { it + 1 }.map { "cardio-${DAY_IDS[weekday]}-$it" }.first { ids.add(it) }
            // 分组做的合成总时长，怎么分的写进备注。只写了次数的（跳绳 100 下）按一分钟一百下估
            val rounds = rounds(m)
            val each = m.time?.last()
            val minutes = each?.let { it * rounds / 60.0 } ?: m.reps?.let { it.last() * rounds / 100.0 }
            val split = when {
                m.reps != null -> "$rounds 组，每组 ${m.reps!!.last()} 次"
                each != null && rounds > 1 -> "$rounds 组，每组 " + if (each % 60 == 0) "${each / 60} 分钟" else "$each 秒"
                else -> null
            }
            JsonObject(listOfNotNull(
                other?.let { "id" to JsonPrimitive(it) }, "name" to JsonPrimitive(m.name), "type" to JsonPrimitive(Exercise.CARDIO),
                minutes?.let { "minutes" to JsonPrimitive(it.roundToInt().coerceAtLeast(1)) }, note(listOfNotNull(split) + m.notes + m.cues),
            ).toMap())
        }
        return JsonObject(mapOf(
            // 标题只写在前面的总览里，也用得上
            "weekday" to JsonPrimitive(weekday), "title" to JsonPrimitive(d.title.ifEmpty { days.firstOrNull { weekday in it.head.weekdays && it.title.isNotEmpty() }?.title.orEmpty() }), "optional" to JsonPrimitive(d.optional),
            "warmUp" to JsonArray(d.warmUps.flatMap { warmMoves(it.text) }), "exercises" to JsonArray(exercises),
        ))
    }

    /** 数字读走以后，“力竭（休息60秒）”会剩下一对空括号。 */
    private val emptyBrackets = Regex("[(（\\[【]\\s*[)）\\]】]")
    private fun note(texts: List<String>) = texts.map { it.replace(emptyBrackets, "").tight() }.filter { it.isNotEmpty() }.distinct().joinToString("；").ifEmpty { null }?.let { "note" to JsonPrimitive(it) }
    private fun list(values: List<Number>) = JsonArray(values.map { JsonPrimitive(it) })

    private fun lift(m: Move): JsonObject {
        val id = idOf(m)
        val base = Catalog.find(id) ?: known.find(id)
        val hold = if (m.reps != null) m.bare && base?.hold == true else m.time != null
        val (type, weight) = load(m, id, base, hold)
        val fields: List<Pair<String, JsonElement>?> = listOf(
            "name" to JsonPrimitive(m.name),
            m.sets?.let { "sets" to list(it) },
            (m.reps ?: m.time)?.let { "reps" to list(it) },
            // 平板支撑写了“10 次”，就真的是次数
            if (hold || base?.hold == true && m.reps != null) "hold" to JsonPrimitive(hold) else null,
            if (m.side) "perSide" to JsonPrimitive(true) else null,
            m.rest?.takeIf { it <= 900 }?.let { "restSeconds" to JsonPrimitive(it) },
            type?.let { "weightType" to JsonPrimitive(it) },
            weight?.let { "weight" to list(it) },
            // 目录外的动作、换了算法的重量，没有现成的加重幅度，和自己加动作时给一样的
            if (type != null && type != Exercise.BODYWEIGHT && type != base?.weightType) "increment" to JsonPrimitive(if (type == Exercise.PER_HAND) 2.0 else 2.5) else null,
            // 内置动作有自己的说明，要领放进备注才看得到
            note(listOfNotNull(m.weight?.takeIf { weight == null && m.load == Load.SIDE }?.let { "每边 ${it.joinToString("–", transform = ::formatNumber)} kg" }) + m.steps.takeIf { it.size > 1 }.orEmpty() + m.notes + if (has3D(id)) m.cues else emptyList()),
            if (has3D(id) || m.cues.isEmpty()) null else "cues" to JsonArray(m.cues.map { JsonPrimitive(it.tight()) }),
        )
        return JsonObject(fields.filterNotNull().toMap())
    }

    /** 重量怎么算、是多少。返回 null 的部分按目录来。 */
    private fun load(m: Move, id: String, base: Exercise?, hold: Boolean): Pair<String?, List<Double>?> {
        if (m.load == Load.BODY) return Exercise.BODYWEIGHT to emptyList()
        val pair = if (PAIR in m.name) Exercise.PER_HAND else Exercise.TOTAL
        val hands = BY_HAND in m.text.key() || BY_HAND in m.name
        // 杠铃“每边 10 kg”说的是片，不知道杠多重，就不填
        val weight = m.weight?.takeIf { w -> w.last() <= 1000 && (m.load != Load.SIDE || hands || base?.weightType == Exercise.PER_HAND) }
        if (weight == null) return (if (base != null) null else if (hold || NO_GEAR in m.name) Exercise.BODYWEIGHT else pair) to null
        return when {
            m.load == Load.TOTAL -> Exercise.TOTAL
            // 高脚杯深蹲、颈后臂屈伸只用一只哑铃，“单只 12 kg”就是总重
            m.load != null -> if (id in ONE_DUMBBELL) null else Exercise.PER_HAND
            // “罗马尼亚硬拉 30 kg”没说哑铃也没说每只，当成每只 30 就重了一倍
            base != null -> if (id in LOOSE_LOAD && !hands) Exercise.TOTAL else null
            else -> pair
        } to weight
    }
}

private const val MAX_SKIPPED = 8
private const val MAX_SKIPPED_TEXT = 60
private val ONE_DUMBBELL = setOf("goblet-squat", "overhead-triceps-extension", "sumo-squat", "db-pullover", "side-bend", "kettlebell-swing", "kettlebell-deadlift")
private val LOOSE_LOAD = setOf("romanian-deadlift", "seated-calf-raise")
private val BY_HAND = Regex("哑铃|壶铃|绳索|龙门架|dumbbell|cable|kettlebell")
private val NO_GEAR = Regex("自重|徒手|俯卧撑|卷腹|支撑|桥|登山|波比|开合跳|高抬腿|仰卧起坐|超人|举腿|抬腿|触踵|触脚|静蹲|深蹲跳|跳跃|爬行|悬垂|引体")
/** 两手各拿一只的哑铃动作。体侧屈、上拉、臀推这些只用一只。 */
private val PAIR = Regex("哑铃(?!.*(?:侧屈|上拉|臀|转体|高脚杯|颈后|臂屈伸|卷腹))")
private val NOT_TITLE = Regex("[,。!?;:]|^(?:好的|当然|以下|这是|下面)")
private val WEEKS = listOf(
    "(?:周期|为期|持续|计划时长|计划长度|全程|总共|共)\\s*(?:为|是|约|:)?\\s*([0-9]{1,2})(?:$TO([0-9]{1,2}))?\\s*周(?![后内一二三四五六日天])",
    "(?<![0-9每第前后过-])(?<![每第前后过] )([0-9]{1,2})(?:$TO([0-9]{1,2}))?\\s*周\\s*[^\\s,。;:调整更换修改重新后内]{0,10}(?:计划|方案|课程|周期)", "([0-9]{1,2})[- ]?weeks?\\s*(?:[a-z]+\\s*){0,3}(?:plan|program|cycle)",
).map(::Regex)
private val TITLE_WEEKS = Regex("(?<![0-9每第前后-])([0-9]{1,2})(?:$TO([0-9]{1,2}))?\\s*周(?!$DAY)")
