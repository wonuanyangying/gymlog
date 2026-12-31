package app.gymlog.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** [month] 留空时看一整年。 */
data class Period(val year: Int, val month: Int? = null) {
    val first: LocalDate = LocalDate.of(year, month ?: 1, 1)
    val last: LocalDate = if (month == null) LocalDate.of(year, 12, 31) else first.withDayOfMonth(first.lengthOfMonth())

    fun previous(): Period = if (month == null) Period(year - 1) else monthOf(first.minusMonths(1))
    fun next(): Period = if (month == null) Period(year + 1) else monthOf(first.plusMonths(1))
    operator fun contains(date: LocalDate): Boolean = date in first..last

    companion object {
        fun monthOf(date: LocalDate): Period = Period(date.year, date.monthValue)
        fun yearOf(date: LocalDate): Period = Period(date.year)
    }
}

enum class BarUnit { DAY, WEEK, MONTH }

/** [from] 和 [to] 是柱子的两端，[days] 只数里面练过的日子。 */
class TimeBar(val from: LocalDate, val to: LocalDate, val days: Int, val seconds: Long)

/** [log] 留着最近一次的叫法和单位，最好的一组可能是在另一天做的。 */
class Gain(val id: String, val name: String, val log: ExerciseLog, val old: SetLog, val new: SetLog, val byWeight: Boolean)

class Report(
    val period: Period,
    val from: LocalDate, val to: LocalDate, val ongoing: Boolean,
    val trained: List<LocalDate>, val days: Int, val rest: Int,
    val streak: Int, val gap: Int, val perWeek: Double?,
    val sets: Int, val kg: Double,
    val seconds: Long, val timedDays: Int,
    val strengthDays: Int, val cardioDays: Int, val cardioMinutes: Int,
    val unit: BarUnit, val bars: List<TimeBar>, val best: TimeBar?,
    val worked: Worked, val gains: List<Gain>, val previousPerWeek: Double?,
)

/** 两次打卡之间即使空了一整个月或一整年，翻报告时也能停在那里。 */
fun AppData.reportPeriods(today: LocalDate, yearly: Boolean): List<Period> {
    val first = trainedDates().filter { it <= today }.minOrNull() ?: return emptyList()
    val start = if (yearly) Period.yearOf(first) else Period.monthOf(first)
    return generateSequence(start) { if (today in it) null else it.next() }.toList()
}

/** 这段时间里一次都没练过，就没有报告。 */
fun AppData.report(period: Period, today: LocalDate, muscles: Muscles): Report? {
    val allTrained = trainedDates().filterTo(mutableSetOf()) { it <= today }
    val trained = allTrained.filter { it in period }.sorted()
    if (trained.isEmpty()) return null
    val firstEver = allTrained.min()
    val from = maxOf(period.first, firstEver)
    val ongoing = today in period
    val to = when {
        !ongoing -> period.last
        today in allTrained -> today
        else -> today.minusDays(1)
    }

    // 图要画到月底或年底，休息天数只算到已经过完的那天，今天练过也算。
    val calendar = List(ChronoUnit.DAYS.between(from, period.last).toInt() + 1) { from.plusDays(it.toLong()) }
    val elapsed = calendar.takeWhile { it <= to }
    val unit = when {
        calendar.size <= 31 -> BarUnit.DAY
        calendar.size <= 91 -> BarUnit.WEEK
        else -> BarUnit.MONTH
    }
    val range = from.toString()..to.toString()
    val times = durations.filterKeys { it in range }
    val bars = timeBars(calendar, unit, allTrained, times)

    val checked = sessions.filter { it.date in range }.flatMap { session ->
        session.items.filter { if (it.isCardio) it.isDone else it.doneCount > 0 }.map { session.date to it }
    }
    val (cardio, lifts) = checked.partition { it.second.isCardio }
    val dayKinds = checked.map { (date, log) -> date to asideKind(log) }.toSet()
    val worked = worked(from, to, muscles)
    val gains = lifts.groupBy { it.second.exerciseId }.mapNotNull { (id, logs) -> gain(id, logs, from) }
        .sortedWith(compareByDescending<Gain> { it.byWeight }.thenByDescending { it.ratio() }.thenBy { it.name }.thenBy { it.id })
    val previousPerWeek = if (ongoing || firstEver >= period.first) null else {
        val previous = period.previous()
        val days = ChronoUnit.DAYS.between(previous.first, previous.last).toInt() + 1
        if (firstEver <= previous.first) daysPerWeek(allTrained.count { it in previous }, days) else null
    }

    return Report(
        period = period, from = from, to = to, ongoing = ongoing,
        trained = trained, days = elapsed.size, rest = elapsed.size - trained.size,
        streak = longestRun(elapsed) { it in allTrained }, gap = longestRun(elapsed) { it !in allTrained },
        perWeek = daysPerWeek(trained.size, elapsed.size),
        sets = worked.sets, kg = lifts.sumOf { it.second.volume() },
        seconds = bars.sumOf { it.seconds }, timedDays = times.values.count { it > 0 },
        strengthDays = dayKinds.count { it.second == null }, cardioDays = dayKinds.count { it.second == "有氧" },
        cardioMinutes = cardio.sumOf { it.second.minutes ?: 0 },
        unit = unit, bars = bars, best = bars.maxByOrNull { it.seconds }?.takeIf { it.seconds > 0 },
        worked = worked, gains = gains, previousPerWeek = previousPerWeek,
    )
}

private fun daysPerWeek(trained: Int, days: Int): Double? =
    if (days < 7) null else (trained * 70.0 / days).roundToInt() / 10.0

private fun longestRun(dates: List<LocalDate>, matches: (LocalDate) -> Boolean): Int {
    var run = 0
    var longest = 0
    for (date in dates) {
        run = if (matches(date)) run + 1 else 0
        longest = maxOf(longest, run)
    }
    return longest
}

private fun timeBars(
    calendar: List<LocalDate>, unit: BarUnit, trained: Set<LocalDate>, times: Map<String, Long>,
): List<TimeBar> = calendar.groupBy { date ->
    when (unit) {
        BarUnit.DAY -> date
        BarUnit.WEEK -> date.monday()
        BarUnit.MONTH -> date.withDayOfMonth(1)
    }
}.values.map { dates ->
    TimeBar(dates.first(), dates.last(), dates.count { it in trained }, dates.sumOf { times[it.toString()] ?: 0L })
}

private fun List<Pair<String, SetLog>>.bestLoggedSet(): SetLog? =
    maxWithOrNull(compareBy({ it.second.weight ?: 0.0 }, { it.second.reps }))?.second

private fun AppData.gain(id: String, logs: List<Pair<String, ExerciseLog>>, from: LocalDate): Gain? {
    val current = logs.sortedByDescending { it.first }.sameKindAsLast()
    val latest = current.first().second
    val earlier = history(id, before = from).filter { (_, log) -> !log.isCardio && log.sameKind(latest.weightType, latest.hold) }
    val sets = (current + earlier).flatMap { (date, log) -> log.sets.filter { it.done }.map { date to it } }
    // 自重留空就是没加负重。其他动作只要填过重量，就只比填过的组。
    val comparable = if (latest.weightType == Exercise.BODYWEIGHT) sets else sets.filter { it.second.weight != null }.ifEmpty { sets }
    val start = from.toString()
    val (past, inPeriod) = comparable.partition { it.first < start }
    val new = inPeriod.bestLoggedSet() ?: return null
    // 第一次有可比记录的那天可能换过训练内容，两份里最好的一组才是那天的成绩。
    val firstDay = inPeriod.last().first
    val old = past.bestLoggedSet() ?: inPeriod.filter { it.first == firstDay }.bestLoggedSet() ?: return null
    val newWeight = new.weight ?: 0.0
    val oldWeight = old.weight ?: 0.0
    val byWeight = newWeight > oldWeight
    if (!byWeight && (newWeight != oldWeight || new.reps <= old.reps)) return null
    return Gain(id, latest.name, latest, old, new, byWeight)
}

private fun Gain.ratio(): Double {
    val before = if (byWeight) old.weight ?: 0.0 else old.reps.toDouble()
    val after = if (byWeight) new.weight ?: 0.0 else new.reps.toDouble()
    return if (before == 0.0) Double.POSITIVE_INFINITY else after / before
}
