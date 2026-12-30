package app.gymlog.data

import java.time.LocalDate
import kotlin.math.roundToInt

/** 有氧：跑步机的坡度和速度，还有倒计时。全部是纯函数，不碰界面和文件。 */

/** 上跑步机的才有坡度和速度，跳绳、骑车这些只有时间。 */
fun onTreadmill(name: String) = "跑步机" in name

/** 计划里没写坡度、速度时先填这个。不上跑步机的没有，是空的。 */
val Exercise.startIncline get() = if (!isCardio || !onTreadmill(name)) null else incline ?: if ("坡" in name) 5.0 else 0.0
val Exercise.startSpeed get() = if (!isCardio || !onTreadmill(name)) null else speed ?: 5.0

/** 时间、坡度、速度换成 [log] 里填的，用来写进计划。提前结束的，不算想把计划改短；旧版的记录里没有坡度和速度，不能把计划里的也抹掉。 */
fun Exercise.pacedLike(log: ExerciseLog): Exercise {
    val planned = minutes ?: 10
    return copy(minutes = log.minutes?.takeIf { !log.isDone || it > planned } ?: planned, incline = log.incline ?: startIncline, speed = log.speed ?: startSpeed)
}

val INCLINES = 0..40
val SPEEDS = 1..20

private const val N = "[0-9]+(?:\\.[0-9]+)?"

/**
 * 只认写在备注最前面、自成一句的，例如“坡度 6%，速度 5 km/h。”。写成范围的取高的那头。
 * “头 2 分钟坡度 0%”“坡度慢慢加到 8%”“坡度 4%、6%、8% 各走 3 分钟”说的是其中一段或者怎么变，不能当成全程的。
 */
private fun paceText(what: String, unit: String) = Regex(
    "^(?:$what)\\s*[:为约调到]{0,2}\\s*(?:($N)\\s*(?:$unit)?\\s*[-至到→]\\s*)?($N)\\s*(?:$unit)?\\s*(?:左右|上下)?" +
        "(?:[,、;。\\n](?!\\s*$N\\s*(?:$unit|[,、]))\\s*|\\s*(?=坡度|速度|时速)|\\s*$)",
)
private val INCLINE_TEXT = paceText("坡度", "%")
private val SPEED_TEXT = paceText("速度|时速", "km\\s*/\\s*h|(?:公里|千米)(?:\\s*[/每]?\\s*小?时)?")

/** 以前坡度和速度写在备注最前面，挪到单独的两格，界面上才能改。备注里其余的话原样留着。 */
fun Exercise.tidyPace(): Exercise {
    if (!isCardio || !onTreadmill(name) || note == null) return this
    var rest = note.trim()
    fun take(text: Regex, range: IntRange): Double? {
        // 在换成半角的字上找，长度没变，照着从原文里去掉
        val found = text.find(rest.key()) ?: return null
        return found.groupValues.drop(1).mapNotNull { it.toDoubleOrNull() }.max().takeIf { it >= range.first && it <= range.last }?.also { rest = rest.substring(found.value.length).trim() }
    }
    // 有数的那格不再去备注里拿：每次打开 app 都会走到这里，不然备注会越来越短
    val up = incline ?: take(INCLINE_TEXT, INCLINES)
    val fast = speed ?: take(SPEED_TEXT, SPEEDS)
    return copy(incline = up ?: take(INCLINE_TEXT, INCLINES), speed = fast, note = rest.ifEmpty { null })
}

fun Plan.tidyPace() = copy(days = days.map { d -> d.copy(exercises = d.exercises.map { it.tidyPace() }) })

fun AppData.tidyPace() = copy(
    plan = plan.tidyPace(), previousPlan = previousPlan?.tidyPace(), beforeEdit = beforeEdit?.tidyPace(),
    sessions = sessions.map { s -> if (s.isAdjusted) s.copy(extra = s.extra.map { it.tidyPace() }, swaps = s.swaps.mapValues { it.value.tidyPace() }) else s },
)

/** 例如“10 分钟，坡度 6%，速度 5 km/h”。 */
internal fun cardioText(minutes: Int?, incline: Double?, speed: Double?) =
    listOfNotNull("${minutes ?: 10} 分钟", incline?.let { "坡度 ${formatNumber(it)}%" }, speed?.let { "速度 ${formatNumber(it)} km/h" }).joinToString("，")

// ---------- 倒计时 ----------

/** 还剩多少毫秒，到点以后是 0 或负数。 */
fun CardioTimer.leftAt(now: Long): Long = endsAt?.minus(now) ?: left

/** 已经走了几分钟，四舍五入。不到 1 分钟算 0。 */
fun CardioTimer.minutesAt(now: Long): Int = (seconds * 1000L - leftAt(now).coerceAtLeast(0)).let { if (it < 60_000) 0 else (it / 60_000.0).roundToInt() }

/** 正在倒数的，看到的、改的都是倒计时手里那份：走完记的就是它。这时改了计划，今天的记录会照新计划重来，两边就不一样了。 */
fun AppData.shownLog(date: LocalDate, saved: ExerciseLog): ExerciseLog =
    cardio?.takeIf { it.date == date.toString() && it.exerciseId == saved.exerciseId && !saved.isDone }?.log ?: saved

/**
 * 照这个动作现在填的时间开始倒数。今天还什么都没练，锻炼计时也一起开始，不用再点一次。
 * 练过力量、只是忘了点开始的不算：只记到走的这几分钟，反而不对。
 */
fun AppData.startCardio(date: LocalDate, day: PlanDay, exerciseId: String, now: Long): AppData {
    val log = sessionFor(date, day).items.find { it.exerciseId == exerciseId && it.isCardio } ?: return this
    val seconds = (log.minutes ?: 10) * 60
    val first = !hasRecord(date) && date.toString() !in durations
    return (if (first) startTimer(date, now) else this).copy(cardio = CardioTimer(date.toString(), day.id, day.title, log, seconds, endsAt = now + seconds * 1000L, startedTimer = first && timer == null))
}

/** 停下来。这一刻算最后一次动：暂停了就走、隔很久才点停止的，还是要问练了多久。已经到点的直接收好。 */
fun AppData.pauseCardio(now: Long): AppData {
    val c = cardio?.takeIf { it.endsAt != null } ?: return this
    if (c.leftAt(now) <= 0) return endCardio(now)
    return copy(cardio = c.copy(endsAt = null, left = c.leftAt(now)), timer = timer?.let { if (it.date == c.date) it.copy(lastTickAt = now) else it })
}

fun AppData.resumeCardio(now: Long): AppData = copy(cardio = cardio?.let { if (it.endsAt == null) it.copy(endsAt = now + it.left, left = 0) else it })

/** 多走一会儿。 */
fun AppData.addCardio(seconds: Int): AppData =
    copy(cardio = cardio?.let { c -> (seconds * 1000L).let { c.copy(seconds = c.seconds + seconds, endsAt = c.endsAt?.plus(it), left = if (c.endsAt == null) c.left + it else 0) } })

/** 按真走了多久记下来，打上勾。不到 1 分钟的当作误点，不记。倒计时本身还留着，界面要说一声“时间到”。 */
fun AppData.tickCardio(now: Long): AppData {
    val c = cardio ?: return this
    val minutes = c.minutesAt(now)
    if (minutes == 0) return this
    val date = LocalDate.parse(c.date)
    // 走到一半今天改练别的内容、里面也有它的，记在现在这份里，页面上的圈才打得上
    val day = dayFor(date)?.takeIf { d -> effectiveDay(date, d).exercises.any { it.id == c.exerciseId } }
        ?: plan.days.find { it.id == c.dayId } ?: PlanDay(c.dayId, date.weekdayIndex(), c.title)
    val session = sessionFor(date, day)
    // 坡度和速度以倒计时手里那份为准：走到一半换了计划，今天的记录会照新计划重来
    val done = c.log.copy(minutes = minutes, skipped = false, sets = c.log.sets.map { it.copy(done = true) })
    val at = session.items.indexOfFirst { it.exerciseId == c.exerciseId }
    return withSession(session.copy(items = if (at < 0) session.items + done else session.items.toMutableList().also { it[at] = done }))
        .copy(timer = timer?.let { if (it.date == c.date && c.endsAt != null) it.copy(lastTickAt = minOf(now, c.endsAt)) else it })
}

/** 走完了，或者提前结束。误点开始、马上又结束的，跟着一起开始的锻炼计时也收掉，不然没人管，一直在走。 */
fun AppData.endCardio(now: Long): AppData {
    val c = cardio ?: return this
    val ended = tickCardio(now).copy(cardio = null)
    val mistaken = c.startedTimer && secondsOn(c.date, now) < 60 && !ended.hasRecord(LocalDate.parse(c.date))
    return if (mistaken) ended.copy(timer = null) else ended
}

/** 没走完就点了圈。刚开始不到 1 分钟的，是不用倒数了：照填好的时间记。 */
fun AppData.checkCardio(now: Long): AppData {
    val c = cardio ?: return this
    return (if (c.minutesAt(now) == 0) copy(cardio = c.copy(endsAt = now, left = 0)) else this).endCardio(now)
}
