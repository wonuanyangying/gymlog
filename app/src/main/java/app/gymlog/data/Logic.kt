package app.gymlog.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

/** 训练规则。全部是纯函数，不碰界面和文件。 */

const val LIGHT_SETS = 2
/** 不知道练了多久时先填这个。只是个大概，不拿它卡计划：练多久他自己看着办。 */
const val SESSION_MINUTES = 70
private const val CHECK_IN_WEEK = 5
private const val WARM_UP_MINUTES = 9.0

fun LocalDate.weekdayIndex(): Int = dayOfWeek.value % 7
fun LocalDate.monday(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

// ---------- 今天练什么 ----------

/**
 * 某天练哪一天的内容：手动换过的优先，其次是那天已经打过卡的，再其次按星期几。没有安排就是休息日，返回 null。
 * 计划改过以后，过去打过卡的日子仍然看得到。
 */
fun AppData.dayFor(date: LocalDate): PlanDay? {
    val key = date.toString()
    dayChoices[key]?.let { id -> plan.days.find { it.id == id }?.let { return it } }
    sessions.find { it.date == key && it.hasDone }?.let { s -> return plan.days.find { it.id == s.dayId } ?: PlanDay(s.dayId, date.weekdayIndex(), s.title) }
    return plan.days.find { it.weekday == date.weekdayIndex() }
}

/** 补以前的记录时用：打过卡的日子只列当时有的动作，标题和热身也用当时的，不套后来改过的计划。 */
fun AppData.pastDayFor(date: LocalDate): PlanDay? {
    val day = dayFor(date) ?: return null
    val s = savedSession(date, day)?.takeIf { it.hasDone } ?: return day
    val then = s.items.map { it.exerciseId }.toSet() + s.hidden + s.swaps.keys
    // 热身后来换过的，记录里只知道勾过哪几步，就只列那几步。列现在的，看着像当时没做完
    val warmUp = if (day.warmUp.map { it.id }.containsAll(s.warmUpDone)) day.warmUp else s.warmUpDone.map { warmUpMove(it, day) }
    return day.copy(title = s.title, warmUp = warmUp, exercises = day.exercises.filter { it.id in then })
}

/** 勾过的热身只存了 id，叫什么从计划、上一份计划和动作库里找。都没有的是文字导入的目录外动作，id 就是名字。 */
fun AppData.warmUpMove(id: String, day: PlanDay): WarmUpMove =
    (listOf(day) + plan.days + previousPlan?.days.orEmpty()).flatMap { it.warmUp }.plus(Catalog.warmUps).find { it.id == id } ?: WarmUpMove(id, Catalog.find(id)?.name ?: id)

private fun AppData.savedSession(date: LocalDate, day: PlanDay) = sessions.find { it.date == date.toString() && it.dayId == day.id }

/** 计划里的这一天，加上“只改今天”的临时改动。界面和打卡都用它，不直接用计划。 */
fun AppData.effectiveDay(date: LocalDate, day: PlanDay): PlanDay {
    val s = savedSession(date, day) ?: return day
    if (!s.isAdjusted) return day
    val planned = day.exercises.filterNot { it.id in s.hidden }.map { s.swaps[it.id] ?: it }
    // 临时加的力量动作排在最后的快走前面。排在后面的话，不走快走的人做完前面的，就一直停在快走那里
    val last = planned.takeLastWhile { it.isCardio }
    val (cardio, lifts) = s.extra.partition { it.isCardio }
    // 临时加的动作后来又写进计划时，只留一个
    return day.copy(exercises = (planned.dropLast(last.size) + lifts + last + cardio).distinctBy { it.id })
}

private fun List<ExerciseLog>.left(planned: Set<String>) = filter { !it.isDone && !it.skipped && it.exerciseId in planned }

/**
 * 接下来该做哪个力量动作，都做过了返回 null。[planned] 是这天还安排着的，已经去掉、只剩记录的不算。
 * 最后动过的那个没做完，就还是它；不然是第一个还没开始的，这样先做了后面的也会回头提醒前面的。
 * 做了一两组就不做了的不再催，快走也不催：好多人不走。
 */
fun List<ExerciseLog>.upNext(planned: Set<String>): String? {
    val left = left(planned).filter { !it.isCardio }
    return (left.find { it === lastOrNull { log -> log.doneCount > 0 } } ?: left.find { it.doneCount == 0 })?.exerciseId
}

/** 还没做完的，例如“哑铃卧推还差 2 组、户外快走”。都做完了返回 null。 */
fun List<ExerciseLog>.leftText(planned: Set<String>): String? =
    left(planned).joinToString("、") { if (it.doneCount > 0) "${it.name}还差 ${it.sets.size - it.doneCount} 组" else it.name }.ifEmpty { null }

/** 今天的内容这周前面已经练过、而前面有一天的还没练，例如周三和周五换着练了：[done] 是哪天提前练的，[instead] 是还没练的那份。 */
data class Traded(val done: LocalDate, val instead: PlanDay)

fun AppData.traded(today: LocalDate): Traded? {
    val day = dayFor(today) ?: return null
    if (today.toString() in dayChoices || hasRecord(today)) return null
    val week = sessions.filter { it.hasDone && it.date >= today.monday().toString() && it.date < today.toString() }
    val done = week.lastOrNull { it.dayId == day.id } ?: return null
    // 计划里每天的先后从周一排起
    val earlier = plan.days.takeWhile { it.id != day.id }.filter { d -> !d.optional && d.exercises.isNotEmpty() && week.none { it.dayId == d.id } }
    return earlier.lastOrNull()?.let { Traded(LocalDate.parse(done.date), it) }
}

/** 某天真练了的内容，给日历看。中途换过内容的可能有两份，练得多的在前；换完又没练的不算。没有记录就是空的。 */
fun AppData.doneDays(date: LocalDate): List<PlanDay> =
    sessions.filter { it.date == date.toString() && it.hasDone }.sortedByDescending { s -> s.items.sumOf { it.doneCount } }
        .map { s -> PlanDay(s.dayId, date.weekdayIndex(), s.title, exercises = s.items.filter { it.doneCount > 0 }.map { Exercise(it.exerciseId, it.name, it.type, sets = it.sets.size) }) }

fun AppData.doneDay(date: LocalDate): PlanDay? = doneDays(date).firstOrNull()

/** 计划里那天本来安排练什么，不管后来换没换。那时计划还没开始、或者本来就休息，返回 null。 */
fun AppData.plannedDay(date: LocalDate): PlanDay? =
    plan.days.find { it.weekday == date.weekdayIndex() && it.exercises.isNotEmpty() }?.takeIf { plan.cycleStart.let { it == null || date.toString() >= it } }

/** 某天的训练：已经记下的保留，计划里还没记的补上默认值。 */
fun AppData.sessionFor(date: LocalDate, day: PlanDay): Session {
    val saved = savedSession(date, day)
    val exercises = effectiveDay(date, day).exercises
    val savedById = saved?.items.orEmpty().associateBy { it.exerciseId }
    val planned = exercises.map { savedById[it.id]?.withPace(it) ?: freshLog(it, date) }
    val plannedIds = exercises.map { it.id }.toSet()
    val removedButDone = saved?.items.orEmpty().filter { it.exerciseId !in plannedIds && it.doneCount > 0 }
    // 整天的内容都换掉了（例如把别的日子复制过来），做过的还叫原来的名字
    val replaced = removedButDone.isNotEmpty() && planned.none { it.doneCount > 0 }
    return (saved ?: Session(date.toString(), day.id, day.title, emptyList())).copy(title = if (replaced) saved!!.title else day.title, items = planned + removedButDone)
}

/** 旧版存下的当天记录里，没做的有氧还没有坡度和速度，照计划补上，不然没处改。做完的不替他编。 */
private fun ExerciseLog.withPace(e: Exercise) = if (!isCardio || isDone || incline != null || speed != null) this else copy(incline = e.startIncline, speed = e.startSpeed)

fun AppData.withSession(session: Session): AppData {
    val others = sessions.filterNot { it.date == session.date && it.dayId == session.dayId }
    return copy(sessions = (others + session).sortedBy { it.date })
}

/** 组数规则变了（换计划、减量、标新动作）以后，丢掉当天还没打勾的部分，让它按新规则重新生成。 */
fun AppData.dropUntouched(date: LocalDate, exerciseId: String? = null): AppData = copy(
    sessions = sessions.mapNotNull { s ->
        if (s.date != date.toString()) return@mapNotNull s
        val kept = s.items.filter { it.doneCount > 0 || (exerciseId != null && it.exerciseId != exerciseId) }
        if (kept.isEmpty() && s.warmUpDone.isEmpty() && !s.isAdjusted) null else s.copy(items = kept)
    },
)

/** 练过的日子把没做的动作也存上：补打卡页靠存下来的动作，知道那天有哪些。 */
fun AppData.fillIn(date: LocalDate, day: PlanDay): AppData =
    if (savedSession(date, day)?.hasDone == true) withSession(sessionFor(date, day)) else this

/** 打卡时照抄的那次。计划说了某个动作从哪天起重新算的，那天以前的不抄，用计划里的起步重量。 */
fun AppData.lastLog(e: Exercise, before: LocalDate? = null): ExerciseLog? =
    history(e.id, before).firstOrNull { it.first >= plan.startOver[e.id].orEmpty() && it.second.sameKind(e.weightType, e.hold) }?.second

internal fun AppData.freshLog(e: Exercise, date: LocalDate): ExerciseLog {
    val last = lastLog(e, date)?.sets?.filter { it.done }.orEmpty()
    val count = if (e.isCardio) 1 else plannedSets(e, date)
    val sets = List(count) { i ->
        val ref = last.getOrNull(i) ?: last.lastOrNull()
        when {
            e.isCardio -> SetLog()
            ref != null -> SetLog(ref.weight, ref.reps)
            else -> SetLog(e.weight.firstOrNull(), e.lower)
        }
    }
    return ExerciseLog(e.id, e.name, e.type, e.weightType, e.perSide, e.hold, e.minutes, sets, incline = e.startIncline, speed = e.startSpeed)
}

/** 新动作的第一周、以及用户选了减量的那一周，只做 2 组。 */
fun AppData.plannedSets(e: Exercise, date: LocalDate): Int {
    val light = lightWeeks[date.monday().toString()] == true || isNewThisWeek(e, date)
    return if (light) minOf(e.sets, LIGHT_SETS) else e.sets
}

fun AppData.isNewThisWeek(e: Exercise, date: LocalDate): Boolean =
    (newFlags[e.id] ?: e.isNew) && history(e.id, before = date.monday()).isEmpty()

// ---------- 练哪里 ----------

/** 练到的部位，组数多的在前。moves 是动作 id 和组数；目录外的动作看它自己的说明。拉伸、开合跳这类搭着做的不算，除非当天只有它们。 */
fun partsOf(moves: List<Pair<String, Int>>, other: (String) -> String? = { null }): List<String> =
    moves.mapNotNull { (id, sets) -> (Catalog.partOf(id) ?: other(id))?.takeIf { it.isNotBlank() }?.let { it to sets } }
        .groupBy({ it.first }, { it.second }).entries.sortedByDescending { it.value.sum() }.map { it.key }
        .let { parts -> (parts - setOf("拉伸", "有氧")).ifEmpty { parts } }

fun PlanDay.parts(): List<String> {
    val lifts = exercises.filter { !it.isCardio }
    if (lifts.isEmpty()) return if (exercises.isEmpty()) emptyList() else listOf("有氧")
    return partsOf(lifts.map { it.id to it.sets }) { id -> lifts.find { it.id == id }?.guide?.part }
}

/** 标题里的叫法，和内置计划一致：动作库里的“腿和臀”写成腿，“核心”写成腹。 */
private fun plainPart(part: String) = when (part) { "腿和臀" -> "腿"; "核心" -> "腹"; else -> part }

/** 拼成标题，例如“胸 + 肩”，只写练得最多的两个。 */
fun List<String>.asTitle(): String = take(2).joinToString(" + ", transform = ::plainPart).ifEmpty { "训练" }

/** 给人看的标题。没起名字的按练的部位起。 */
val PlanDay.name: String get() = title.takeUnless { it.isBlank() || it == "训练" } ?: parts().asTitle()

private val PART_LETTERS = listOf("胸" to "胸", "背" to "背", "肩" to "肩", "臂" to "臂", "腿" to "腿", "臀" to "臀", "腹" to "腹", "核心" to "腹")

/** 日历格子里的一两个字，例如“胸肩”。标题里写了部位就用标题的，没写再看练什么。 */
fun PlanDay.shortName(): String {
    fun letters(text: String) = PART_LETTERS.filter { it.first in text }.sortedBy { text.indexOf(it.first) }.map { it.second }.distinct().take(2).joinToString("")
    val parts = parts()
    return letters(title).ifEmpty { if (parts == listOf("有氧")) "有氧" else letters(parts.take(2).asTitle()) }.ifEmpty { "练" }
}

/** 标题看不出练哪里时（例如 AI 起的“推日”），补一句“练胸、肩、手臂”。 */
fun PlanDay.partsHint(): String? =
    parts().takeIf { p -> p.isNotEmpty() && p != listOf("有氧") && PART_LETTERS.none { it.first in name } }?.take(3)?.joinToString("、", "练", transform = ::plainPart)

// ---------- 身体数据 ----------

/** 记某一天的体重，一天只留一个；kg 为空就是删掉那天的。 */
fun AppData.withWeight(date: LocalDate, kg: Double?): AppData =
    copy(weights = (weights.filterNot { it.date == date.toString() } + listOfNotNull(kg?.let { WeightEntry(date.toString(), it) })).sortedBy { it.date })

fun AppData.withWaist(date: LocalDate, cm: Double?): AppData =
    copy(waists = (waists.filterNot { it.date == date.toString() } + listOfNotNull(cm?.let { WaistEntry(date.toString(), it) })).sortedBy { it.date })

// ---------- 历史 ----------

/** 某个动作做过的记录，最近的在前。同一个动作一周练两次也合在一起。 */
fun AppData.history(exerciseId: String, before: LocalDate? = null): List<Pair<String, ExerciseLog>> =
    sessions
        .filter { before == null || it.date < before.toString() }
        .sortedByDescending { it.date }
        .flatMap { s -> s.items.filter { it.exerciseId == exerciseId && it.doneCount > 0 }.map { s.date to it } }

/** 练过的日子：打过卡的，加上只标记了、没记动作的。 */
fun AppData.trainedDates(): Set<LocalDate> =
    (sessions.filter { it.hasDone }.map { it.date } + marks).map(LocalDate::parse).toSet()

/** 这天有没有记下动作。只标记过的不算。 */
fun AppData.hasRecord(date: LocalDate) = sessions.any { it.date == date.toString() && it.hasDone }

/** 在日历上标一天练过，或者取消。 */
fun AppData.withMark(date: LocalDate, on: Boolean): AppData = copy(marks = if (on) marks + date.toString() else marks - date.toString())

fun AppData.totalDays(): Int = priorDays + trainedDates().size

/** [plan] 是最近漏掉的那份，[on] 是本来哪天练。 */
data class Missed(val days: Int, val last: LocalDate, val on: LocalDate, val plan: PlanDay)

/**
 * 漏练提醒：上次练完以后，如果至少错过了一个该练的日子，返回到今天为止空了几天。
 * 周末这种本来就休息的日子不会单独触发；今天已经打卡就不提醒。
 */
fun AppData.missed(today: LocalDate): Missed? {
    val last = trainedDates().filter { it <= today }.maxOrNull() ?: return null
    if (last == today) return null
    val between = generateSequence(last.plusDays(1)) { it.plusDays(1) }.takeWhile { it < today }.toList()
    val planned = plan.days.filter { !it.optional && it.exercises.isNotEmpty() }.associateBy { it.weekday }
    val on = between.lastOrNull { it.weekdayIndex() in planned } ?: return null
    return Missed(between.size, last, on, planned.getValue(on.weekdayIndex()))
}

// ---------- 成绩 ----------

/** 一个动作做过的总重量，单位 kg。每只哑铃的重量算两只；左右分开做的算两侧。 */
fun ExerciseLog.volume(): Double {
    if (isCardio || hold) return 0.0
    val double = if (perSide || weightType == Exercise.PER_HAND) 2 else 1
    return sets.filter { it.done }.sumOf { (it.weight ?: 0.0) * it.reps * double }
}

/** 最好的一组：先比重量，重量一样比次数。 */
fun ExerciseLog.bestSet(): SetLog? = sets.filter { it.done }.maxWithOrNull(compareBy({ it.weight ?: 0.0 }, { it.reps }))

/** 每只、总重、自重，次数和秒数，数字不能混着比，也不能互相照搬。 */
fun ExerciseLog.sameKind(weightType: String, hold: Boolean) = this.weightType == weightType && this.hold == hold

data class Best(val date: String, val set: SetLog, val log: ExerciseLog)

/** 每只改成总重、次数改成秒数以后，前后的数字不能混着比，只看和最近一次同一种的。 */
fun List<Pair<String, ExerciseLog>>.sameKindAsLast() = firstOrNull()?.second.let { last -> filter { (_, log) -> last != null && log.sameKind(last.weightType, last.hold) } }

fun AppData.best(exerciseId: String, before: LocalDate? = null): Best? =
    history(exerciseId, before).sameKindAsLast().mapNotNull { (date, log) -> log.bestSet()?.let { Best(date, it, log) } }
        .maxWithOrNull(compareBy({ it.set.weight ?: 0.0 }, { it.set.reps }))

/** 这次有没有破纪录。第一次做不算。 */
fun AppData.isRecord(date: LocalDate, log: ExerciseLog): Boolean {
    if (log.isCardio) return false
    val now = log.bestSet() ?: return false
    val old = history(log.exerciseId, before = date).filter { it.second.sameKind(log.weightType, log.hold) }.mapNotNull { it.second.bestSet() }
    return old.isNotEmpty() && old.all { compareValuesBy(now, it, { s -> s.weight ?: 0.0 }, { s -> s.reps }) > 0 }
}

data class DaySummary(val exercises: Int, val sets: Int, val volume: Double, val seconds: Long, val records: List<String>) {
    /** 给日历看的一句，例如“做完 6 个动作，共 18 组，用时 1 小时 12 分”。只做了一两组、只走了快走时，不写“做完 0 个”“共 0 组”。 */
    fun text(): String = listOfNotNull(
        "做完 $exercises 个动作".takeIf { exercises > 0 }, (if (exercises > 0) "共 $sets 组" else "做了 $sets 组").takeIf { sets > 0 },
        "用时 ${formatDuration(seconds)}".takeIf { seconds >= 60 },
    ).joinToString("，")
}

fun AppData.summary(date: LocalDate, now: Long): DaySummary {
    val logs = sessions.filter { it.date == date.toString() }.flatMap { it.items }.filter { it.doneCount > 0 }
    return DaySummary(
        logs.count { it.isDone }, logs.filter { !it.isCardio }.sumOf { it.doneCount }, logs.sumOf { it.volume() },
        secondsOn(date.toString(), now), logs.filter { isRecord(date, it) }.map { it.name },
    )
}

/** 按实际练过的周数算第几周，放假停练不占周数。周期还没开始时返回 null。 */
fun AppData.trainedWeek(date: LocalDate): Int? {
    val start = plan.cycleStart?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
    if (date < start.monday()) return null
    val earlierWeeks = trainedDates()
        .filter { it >= start && it < date.monday() }
        .map { it.monday() }.toSet().size
    return earlierWeeks + 1
}

fun AppData.shouldAskCheckIn(date: LocalDate): Boolean =
    trainedWeek(date) == CHECK_IN_WEEK && date.monday().toString() !in lightWeeks

fun AppData.cycleFinished(date: LocalDate): Boolean = (trainedWeek(date) ?: 0) > plan.cycleWeeks

// ---------- 锻炼计时 ----------

/** 连续计时超过这么久，多半是忘了点停止。 */
private const val FORGOTTEN_SECONDS = 3 * 3600L
/** 点停止时，离最后一次打勾已经过了这么久，中间多半没在练，先问一句。 */
private const val IDLE_SECONDS = 30 * 60L

fun AppData.startTimer(date: LocalDate, now: Long, auto: Boolean = false): AppData =
    if (timer != null) this else copy(timer = RunningTimer(date.toString(), now, auto = auto))

/** 这天打过勾没有，热身也算。 */
private fun AppData.ticked(date: String) = sessions.any { it.date == date && (it.hasDone || it.warmUpDone.isNotEmpty()) }

/** 最后一个勾取消了，或者跑步机结束了，这天还有另一项在练就继续计时。 */
internal fun AppData.dropEmptyAutoTimer(date: String): AppData =
    if (timer?.auto == true && timer.date == date && cardio?.date != date && !ticked(date)) copy(timer = null) else this

/** 这天的动作都做完或者跳过了。 */
private fun AppData.finished(date: LocalDate) = sessions.filter { it.date == date.toString() }.all { s -> s.items.all { it.isDone || it.skipped } }

/**
 * 今天正练着打勾，计时跟着动。[before] 是打这个勾以前的样子。
 * 当天记过时长，或者打完首勾就全练完了，都不用再开表。
 */
internal fun AppData.timedByTicks(before: AppData, date: LocalDate, now: Long): AppData {
    val key = date.toString()
    if (before.ticked(key)) return dropEmptyAutoTimer(key)
    if (timer != null || key in durations || !ticked(key) || finished(date)) return this
    return copy(timer = RunningTimer(key, now, lastTickAt = now.takeIf { hasRecord(date) }, auto = true))
}

private fun RunningTimer.seconds(now: Long) = ((now - startedAt) / 1000).coerceAtLeast(0)

/** 某天一共练了多少秒，含正在计时的部分。 */
fun AppData.secondsOn(date: String, now: Long): Long =
    (durations[date] ?: 0) + (timer?.takeIf { it.date == date }?.seconds(now) ?: 0)

/** 停止并记到开始那天。当天可以多次开始，时间累加；总共不到一分钟的当作误点，不记。 */
fun AppData.stopTimer(now: Long): AppData {
    val running = timer ?: return this
    val total = secondsOn(running.date, now)
    return copy(timer = null, durations = if (total < 60) durations else durations + (running.date to total))
}

fun AppData.timerForgotten(date: LocalDate, now: Long): Boolean =
    timer != null && (timer.date != date.toString() || timer.seconds(now) > FORGOTTEN_SECONDS)

/** 热身或跑步机自动开表时可能还没有最后打勾的时间，先从开表那一刻算。 */
fun AppData.stoppedLate(now: Long): Boolean = timer?.run { lastTickAt ?: startedAt.takeIf { auto } }?.let { (now - it) / 1000 > IDLE_SECONDS } == true

/** 忘了停时猜一个时长：按最后一次打勾算；没打过勾就按一次训练的时长。 */
fun AppData.guessedMinutes(): Int {
    val lastTick = timer?.lastTickAt ?: return SESSION_MINUTES
    return ((lastTick - timer.startedAt) / 60_000).toInt().coerceIn(1, 180)
}

/** 用手动填的分钟数结束计时；0 表示这次不记。 */
fun AppData.finishTimer(minutes: Int): AppData {
    val running = timer ?: return this
    val total = (durations[running.date] ?: 0) + minutes * 60L
    return copy(timer = null, durations = if (total == 0L) durations else durations + (running.date to total))
}

/** 手动改某天练了多久。今天的计时还在走，就只改前面已经记下的；以前哪天忘了停的，填了总数就不用再算。 */
fun AppData.withDuration(date: String, minutes: Int, today: LocalDate?): AppData =
    copy(timer = timer?.takeIf { it.date != date || date == today?.toString() }, durations = if (minutes == 0) durations - date else durations + (date to minutes * 60L))

fun formatClock(seconds: Long): String {
    val h = seconds / 3600
    val rest = "%02d:%02d".format(seconds / 60 % 60, seconds % 60)
    return if (h > 0) "$h:$rest" else rest
}

fun formatDuration(seconds: Long): String {
    val minutes = seconds / 60
    return when {
        minutes < 60 -> "$minutes 分钟"
        minutes % 60 == 0L -> "${minutes / 60} 小时"
        else -> "${minutes / 60} 小时 ${minutes % 60} 分"
    }
}

// ---------- 加重提示 ----------

/** weights 按组给出建议重量；用户可能每组重量不同，所以逐组加，不拉平。 */
data class Progression(val weights: List<Double?>, val reps: Int, val text: String)

fun AppData.incrementOf(e: Exercise): Double? = increments[e.id] ?: e.increment

/** 把单独改过的加重幅度并进计划。发给 AI、留作“上一个计划”以前先并好，数字才对得上。 */
fun AppData.mergeIncrements(): AppData = copy(
    plan = plan.copy(days = plan.days.map { d -> d.copy(exercises = d.exercises.map { it.copy(increment = incrementOf(it)) }) }),
    increments = increments - plan.days.flatMap { it.exercises }.map { it.id }.toSet(),
)

/**
 * 最近两次训练都用同样的重量、所有组都做到次数上限，才提示加重。
 * 自重动作没有加重幅度时，改为每组多做 2 次。
 */
fun AppData.progression(e: Exercise, date: LocalDate): Progression? {
    if (e.isCardio) return null
    val recent = history(e.id, before = date).filter { it.second.sameKind(e.weightType, e.hold) }.take(2).map { it.second }
    if (recent.size < 2) return null
    val needed = minOf(e.sets, LIGHT_SETS)
    if (recent.any { it.doneCount < needed || !it.isDone }) return null

    val (last, previous) = recent.map { it.sets }
    if ((last + previous).any { it.reps < e.upper }) return null
    // 有任何一组比上次重，说明刚加过，等在新重量上再做满一次
    if (last.zip(previous).any { (now, before) -> (now.weight ?: 0.0) > (before.weight ?: 0.0) }) return null

    val step = incrementOf(e)
    if (step != null && step > 0) {
        // 没填过重量，不知道该从多少往上加
        if (e.weightType != Exercise.BODYWEIGHT && last.any { it.weight == null }) return null
        val next = last.map { (it.weight ?: 0.0) + step }
        val goal = when {
            next.distinct().size > 1 -> "每组可以再加 ${formatNumber(step)} kg"
            e.weightType == Exercise.BODYWEIGHT -> "可以负重 ${formatNumber(next.first())} kg 做"
            else -> "可以加到" + formatWeight(next.first(), e.weightType).let { if (e.weightType == Exercise.PER_HAND) it else " $it" }
        }
        return Progression(next, e.lower, "连续两次都做满了。$goal，从 ${e.lower} 次练起。")
    }
    val reps = last.minOf { it.reps }
    if (previous.minOf { it.reps } < reps) return null
    val more = reps + if (e.hold) 5 else 2
    return Progression(last.map { it.weight }, more, "连续两次都做满了。可以每组做到 $more ${if (e.hold) "秒" else "次"}。")
}

// ---------- 时长估算 ----------

/** 组间休息的秒数，计划里没写就按 90 秒。 */
val Exercise.rest: Int get() = restSeconds ?: 90

/** 每组多出来的时间：调重量、喝水、记数、等器械。拿实际计时对出来的，不加的话每天少算十几分钟。 */
private const val SET_EXTRA_SECONDS = 80

/** 每次约 4 秒，加上组间休息、每组多出来的时间和换器械的 2 分钟。 */
fun Exercise.estimatedMinutes(setCount: Int = sets): Double {
    if (isCardio) return (minutes ?: 10) + 1.0
    val oneSide = (lower + upper) / 2.0 * (if (hold) 1 else 4)
    val work = if (perSide) oneSide * 2 + 10 else oneSide
    val resting = rest * (setCount - 1).coerceAtLeast(0)
    return ((work + SET_EXTRA_SECONDS) * setCount + resting + 120) / 60
}

/** 整天的预计时长，力量日含 9 分钟热身（滚泡沫轴 1 分钟）。 */
fun PlanDay.estimatedMinutes(): Int {
    val warmUp = if (exercises.any { !it.isCardio }) WARM_UP_MINUTES else 0.0
    return (warmUp + exercises.sumOf { it.estimatedMinutes() }).roundToInt()
}

// ---------- 显示 ----------

fun formatNumber(v: Double): String =
    if (v == v.toLong().toDouble()) v.toLong().toString() else ((v * 100).roundToInt() / 100.0).toString()

fun formatWeight(weight: Double?, type: String): String = when {
    type == Exercise.BODYWEIGHT -> if (weight == null || weight == 0.0) "自重" else "加 ${formatNumber(weight)} kg"
    weight == null -> "填重量"
    type == Exercise.PER_HAND -> "每只 ${formatNumber(weight)} kg"
    else -> "${formatNumber(weight)} kg"
}

/** 次数的单位，例如“次”“次/侧”“秒”。 */
fun repsUnit(perSide: Boolean, hold: Boolean): String = (if (hold) "秒" else "次") + if (perSide) "/侧" else ""

fun Exercise.targetText(setCount: Int = sets): String {
    if (isCardio) return "${minutes ?: 10} 分钟"
    val range = if (lower == upper) "$lower" else "$lower–$upper"
    return "$setCount 组 · ${if (perSide) "每侧 " else ""}$range ${if (hold) "秒" else "次"}"
}

/** 编辑计划和导入预览里的一行：有氧再带上坡度和速度，计划里没写的就是打卡时先填的那个数。 */
fun Exercise.fullText(): String = if (isCardio) cardioText(minutes, startIncline, startSpeed) else targetText()

/** 接下来该做的那一组，例如“哑铃卧推第 2 组，每只 10 kg × 8 次”。都做完了返回 null。 */
fun ExerciseLog.nextSet(): String? {
    val i = sets.indexOfFirst { !it.done }.takeIf { it >= 0 } ?: return null
    val weight = sets[i].weight?.let { "${formatWeight(it, weightType)} × " }.orEmpty()
    return "${name}第 ${i + 1} 组，$weight${sets[i].reps} ${repsUnit(perSide, hold)}"
}

/** 历史里的一行，例如“每只 10 kg × 12、12、10”。 */
fun ExerciseLog.summary(): String {
    if (isCardio) return cardioText(minutes, incline, speed)
    val done = sets.filter { it.done }
    if (done.isEmpty()) return "没做"
    val sameWeight = done.map { it.weight ?: 0.0 }.toSet().size <= 1
    val unit = repsUnit(perSide, hold)
    return if (sameWeight) "${if (hold) "" else "${formatWeight(done.first().weight, weightType)} × "}${done.joinToString("、") { "${it.reps}" }} $unit"
    else done.joinToString("，") { "${formatWeight(it.weight, weightType)} × ${it.reps}" }
}
