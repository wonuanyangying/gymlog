package app.gymlog.data

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeParseException
import kotlin.math.roundToLong
import kotlin.math.sqrt

/** 只提醒刚过完的那个月。看正在进行的报告，不会提前关掉下月的提醒。 */
fun AppData.reportNotice(today: LocalDate): Period? {
    val last = YearMonth.from(today).minusMonths(1)
    val seen = try { seenReportMonth?.let(YearMonth::parse) } catch (_: DateTimeParseException) { null }
    if (seen != null && seen >= last) return null
    if (trainedDates().none { YearMonth.from(it) == last }) return null
    return Period(last.year, last.monthValue.takeUnless { it == 12 })
}

fun AppData.seenReport(period: Period, today: LocalDate): AppData =
    if (reportNotice(today) == period) copy(seenReportMonth = YearMonth.from(today).minusMonths(1).toString()) else this

val Period.label: String get() = "$year 年" + (month?.let { " $it 月" } ?: "")
val Period.noticeTitle: String get() = (month?.let { "$it 月" } ?: "$year 年") + "的报告出来了"

fun Period.albumFileName(user: User): String {
    val suffix = if (user.id == Users.FIRST) "" else " " + user.name.fileNamePart().ifBlank { user.id.toString() }
    return "健身打卡 ${label.replace(" ", "")}$suffix.png"
}

/** 默认看最近练过的。以前停过的空月也有位置，超出能翻的范围才回到边上。 */
fun List<Period>.reportAt(yearly: Boolean, at: YearMonth?, latest: LocalDate): Period {
    val date = at?.atDay(1) ?: latest
    val target = if (yearly) Period.yearOf(date) else Period.monthOf(date)
    return when {
        isEmpty() -> target
        date < first().first -> first()
        date > last().last -> last()
        else -> target
    }
}

/** 从年报换回月报时，优先看这一年最近练过的月份。空年也能翻过去。 */
fun Period.monthIn(trained: Set<LocalDate>, today: LocalDate): YearMonth =
    YearMonth.from(if (month != null) first else trained.filter { it in this && it <= today }.maxOrNull() ?: minOf(last, today))

private fun LocalDate.inChinese() = "${monthValue} 月 ${dayOfMonth} 日"

private val Period.currentName: String get() = if (month == null) "今年" else "这个月"
fun Period.emptyReportText(ongoing: Boolean): String = when {
    ongoing -> "${currentName}还没练"
    month == null -> "这一年没有练"
    else -> "这个月没有练"
}

val Report.dateRange: String get() = "${from.year}.${from.monthValue}.${from.dayOfMonth} – ${to.monthValue}.${to.dayOfMonth}"
val Report.spokenRange: String get() = "${from.year} 年 ${from.inChinese()}至${to.inChinese()}"
val Report.dateNote: String get() = listOfNotNull(
    "从 ${from.inChinese()}开始算".takeIf { from > period.first },
    "${period.currentName}还没过完".takeIf { ongoing },
).joinToString("，")

fun Report.calendarMonths(today: LocalDate): List<YearMonth> {
    val months = trained.map { YearMonth.from(it) }.distinct()
    if (months.size == 1) return months
    val last = YearMonth.from(minOf(period.last, today))
    return generateSequence(YearMonth.from(from)) { it.plusMonths(1) }.takeWhile { it <= last }.toList()
}

val Report.frequency: String get() {
    val previous = if (period.month == null) "去年" else "上个月"
    return listOfNotNull(
        perWeek?.let { "每 7 天平均练 ${formatNumber(it)} 天" },
        previousPerWeek?.let { "${previous}是 ${formatNumber(it)} 天" },
    ).joinToString("，")
}

fun reportTons(kg: Double): String? {
    if (!kg.isFinite() || kg <= 0) return null
    val decimals = when { kg >= 100_000 -> 0; kg >= 10_000 -> 1; else -> 2 }
    val tons = BigDecimal.valueOf(kg).movePointLeft(3).setScale(decimals, RoundingMode.HALF_UP)
    return if (tons.signum() == 0) "不到 0.01 吨" else "${tons.stripTrailingZeros().toPlainString()} 吨"
}

fun reportCars(kg: Double): Long? = if (kg.isFinite() && kg >= 1500) (kg / 1500).roundToLong() else null

fun reportTime(seconds: Long): String = if (seconds in 1..59) "$seconds 秒" else formatDuration(seconds)

// 只补过时长的日子也算进总时长，但不能抵掉打过卡、没计时的日子。
private fun Report.timedTrainingDays(durations: Map<String, Long>) =
    trained.count { (durations[it.toString()] ?: 0L) > 0 }

internal fun Report.timeTotalLabel(durations: Map<String, Long>): String =
    if (timedTrainingDays(durations) == trained.size) "一共练了" else "$timedDays 天计了时"

fun Report.timingNote(durations: Map<String, Long>): String? {
    if (seconds == 0L) return null
    val counted = timedTrainingDays(durations)
    return listOfNotNull(
        when (counted) {
            trained.size -> null
            0 -> "打卡的 ${trained.size} 天都没计时"
            else -> "${trained.size} 天里有 $counted 天计了时"
        },
        "另有 ${timedDays - counted} 天只计了时，也算进了总时长".takeIf { timedDays > counted },
    ).joinToString("。").ifEmpty { null }
}

/** 按天看只摆计过时的日子，按周或月看保留中间没计时的空档。 */
val Report.timeBars: List<TimeBar> get() = bars.filter { it.from <= to && (unit != BarUnit.DAY || it.seconds > 0) }

fun TimeBar.axisLabel(unit: BarUnit): String = when (unit) {
    BarUnit.DAY -> "${from.dayOfMonth}日"
    BarUnit.WEEK -> "${from.monthValue}/${from.dayOfMonth}"
    BarUnit.MONTH -> "${from.monthValue}月"
}

fun TimeBar.timeLabel(unit: BarUnit): String {
    val whenText = if (unit == BarUnit.WEEK) "${from.inChinese()}至${to.inChinese()}" else axisLabel(unit)
    return "$whenText，" + if (seconds > 0) reportTime(seconds) else "没记时长"
}

internal val Worked.hasMappedParts: Boolean get() = main.isNotEmpty() || side.isNotEmpty()

/** 没画进人体的记录也要交代。年报可能有很多只打卡的日子，合起来说。 */
fun Worked.notes(listDates: Boolean = true, bodyShown: Boolean = true): List<String> = listOfNotNull(
    when {
        "有氧" !in aside -> null
        bodyShown -> "有氧${if (cardioMinutes > 0) " $cardioMinutes 分钟" else ""}没画上去，它主要练心肺。"
        cardioMinutes > 0 -> "有氧一共 $cardioMinutes 分钟，主要练心肺。"
        else -> "有氧主要练心肺。"
    },
    (aside - "有氧").joinToString("、").ifEmpty { null }?.let {
        "$it${if (bodyShown) "没画上去，那是" else "是为了"}活动和放松，不专门练哪个部位。"
    },
    unknown.joinToString("、") { "“$it”" }.ifEmpty { null }?.let {
        "${it}看不出练的是哪里${if (bodyShown) "，没画上去" else ""}。"
    },
    guessed.joinToString("、") { "“$it”" }.ifEmpty { null }?.let { "${it}练哪里是猜的，可能不准。" },
    if (blank.isEmpty()) null else if (listDates) blank.joinToString("、") { "${it.monthValue}月${it.dayOfMonth}日" } + "只打了卡、没记动作，不知道练了哪里。"
    else "有 ${blank.size} 天只打了卡，没记动作，不知道练了哪里。",
)

/** 组数按主练部位算。只帮着用力的留在浅橙，不当成专门练了一组。 */
class ReportMuscles(private val worked: Worked, groups: List<String>, ongoing: Boolean = false) {
    private val peak = worked.main.firstOrNull()?.second ?: 0
    private val maybe = if (worked.unsure) "可能" else ""
    private val missed = maybe + if (ongoing) "还没练到" else "没练到"
    private fun level(sets: Int): Float = if (sets <= 0 || peak == 0) 0f else .55f + .4f * sqrt(sets.toFloat() / peak)

    private val levels = worked.main.flatMap { (part, count) -> part.muscles.map { it to level(count) } }.toMap()
    // 同属肩的前束和后束未必都用过。只给真的用过的肌肉上色，左右半身共用一份组数。
    val lit = worked.lit(groups).also { lights ->
        for (i in lights.indices) if (lights[i] == 1f) lights[i] = levels.getValue(groups[i % groups.size])
    }

    class Part(val name: String, val count: String, val light: Float) {
        // 人体着色器在这两个深浅之间用平滑曲线过渡，清单里的圆点也照它算。
        val tint = ((light - .55f) / .4f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    }
    val parts = worked.main.map { (part, n) -> Part(part.label, "$n 组", level(n)) } +
        worked.side.map { it to worked.assistingSets(it) }.sortedByDescending { it.second }.map { (part, n) -> Part(part.label, "顺带 $n 组", .5f) } +
        worked.none.map { Part(it.label, missed, 0f) }

    val summary: String get() {
        val least = worked.main.lastOrNull()?.second ?: return ""
        fun names(n: Int) = worked.main.filter { it.second == n }.joinToString("、") { it.first.label }
        val most = if (least == peak) "主练的${names(peak)}${if (worked.main.size > 1) "各" else ""}记了 $peak 组。"
            else "主练部位里，${names(peak)}${maybe}练得最多，$peak 组。"
        return most + when {
            worked.none.size in 1..2 -> worked.none.joinToString("、") { it.label } + "$missed。"
            worked.none.isEmpty() && least != peak -> "${names(least)}${maybe}最少，$least 组。"
            else -> ""
        }
    }
}

internal const val REPORT_GAIN_LIMIT = 5

internal fun moreGainsText(total: Int): String? =
    if (total > REPORT_GAIN_LIMIT) "另外 ${total - REPORT_GAIN_LIMIT} 个动作也有进步" else null

class GainText(private val gain: Gain) {
    val unit = when { gain.byWeight -> "kg"; gain.log.hold -> "秒"; else -> "次" }
    val each = when {
        gain.log.weightType == Exercise.PER_HAND && gain.byWeight -> "每只"
        gain.log.weightType == Exercise.PER_HAND && gain.new.weight != null -> "每只 ${formatNumber(gain.new.weight)} kg"
        !gain.byWeight && gain.log.perSide -> "每侧"
        else -> ""
    }
    private fun value(set: SetLog) = if (gain.byWeight) set.weight ?: 0.0 else set.reps.toDouble()
    val before = formatNumber(value(gain.old))
    val after = formatNumber(value(gain.new))
    val change = "+${formatNumber(value(gain.new) - value(gain.old))} $unit"
}
