package app.gymlog.data

import java.time.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** AI 结合训练和体测写的一份健身报告。 */
@Serializable
data class Advice(
    val headline: String,
    val changes: List<Change> = emptyList(),
    val good: List<String> = emptyList(),
    val fix: List<Fix> = emptyList(),
    val goals: List<Goal> = emptyList(),
    val eat: List<String> = emptyList(),
    @SerialName("next_test") val nextTest: String = "",
    val unsure: List<String> = emptyList(),
) {
    /** [trend] 是 up、down、flat；[good] 是这样变好不好。 */
    @Serializable
    data class Change(val title: String = "", val text: String = "", val trend: String = "flat", val good: Boolean = true)
    @Serializable
    data class Fix(val title: String = "", val why: String = "", val how: String = "")
    @Serializable
    data class Goal(val title: String = "", val text: String = "")
}

/** 空的不要，多的不留。 */
internal fun Advice.tidy(): Advice {
    fun List<String>.most(n: Int) = map { it.trim() }.filter { it.isNotEmpty() }.take(n)
    return copy(changes = changes.filter { it.title.isNotBlank() || it.text.isNotBlank() }.take(5), good = good.most(3), fix = fix.filter { it.title.isNotBlank() || it.how.isNotBlank() }.take(3),
        goals = goals.filter { it.title.isNotBlank() || it.text.isNotBlank() }.take(3), eat = eat.most(3), unsure = unsure.most(2))
}

const val ADVICE_DAYS = 28L
/** 新练的不到这么几天，写不出什么来。 */
private const val ADVICE_TRAINED = 4
private const val MAX_MATERIAL = 40_000

/** 写好的健身报告，最近的在前。 */
fun AppData.advices(): List<Look> = looks.filter { it.advice != null }.sortedByDescending { it.sentAt }

/** 该出下一份了：满四周，或者上一份以后又录了新的体测。练得太少、正在写、刚说过“这次不用”的都不算。 */
fun AppData.adviceDue(today: LocalDate): Boolean {
    if (looks.any { it.kind == LookKind.ADVICE && (it.state == LookState.SENDING || it.polling || it.isNews(System.currentTimeMillis())) }) return false
    val trained = trainedDates().filter { it <= today }
    // 手机日期改过、记到以后去的不算
    val last = (advices().map { it.date } + listOfNotNull(adviceSkipped)).map(LocalDate::parse).filter { it <= today }.maxOrNull()
    val tested = bodyTests().filter { testDoubts(it).isEmpty() }.map { LocalDate.parse(it.date) }.filter { it <= today }.maxOrNull()
    if (last == null) return trained.size >= ADVICE_TRAINED && (tested != null || trained.min() <= today.minusDays(ADVICE_DAYS))
    return trained.count { it > last } >= ADVICE_TRAINED && (last <= today.minusDays(ADVICE_DAYS) || tested != null && tested > last)
}

/** 上一次没写成。 */
private val AppData.adviceFailed get() = looks.filter { it.kind == LookKind.ADVICE }.maxByOrNull { it.sentAt }?.state == LookState.FAILED

/** 今天页要不要问一句“出一份”。开了自动的不用问，除非上次没写成：那样不再自己发，得他点。 */
fun AppData.asksAdvice(today: LocalDate): Boolean = (!autoAdvice || adviceFailed) && adviceDue(today)

/** 一打开 app 就自己发：开了自动，到了日子，上次没失败，今天也还没发过。 */
fun AppData.sendsAdvice(today: LocalDate): Boolean =
    autoAdvice && !adviceFailed && looks.none { it.kind == LookKind.ADVICE && it.date == today.toString() } && adviceDue(today)

/** 这样变好不好，用一个词说。 */
val Advice.Change.verdict: String get() = if (!good) "要留意" else if (trend == "up" || trend == "down") "变好了" else "稳住了"

/** 发给 AI 的材料：练了什么、计划、体重腰围、体测、上一份报告定的目标。不带昵称。 */
fun AppData.adviceMaterial(request: String, today: LocalDate, muscles: Muscles?): String = buildString {
    val trained = trainedDates().filter { it <= today }.sorted()
    appendLine("今天是 $today，${WEEKDAY_NAMES[today.weekdayIndex()]}。")
    appendLine("我是健身新手，累计练了 ${totalDays()} 天" + (trained.firstOrNull()?.let { "，记下来的第一天是 $it。" } ?: "。"))
    appendLine("- $EITHER_SQUAT")
    appendLine("- $MACHINES")
    appendLine("- 我不去户外，有氧只用跑步机爬坡走。每次练一个多小时，不用为了省时间删动作。")
    if (request.isNotBlank()) { appendLine(); appendLine("【我想让你特别看】"); appendLine(request.trim()) }

    val recent = recentSessions(today)
    appendLine(); appendLine("【最近五周每次练了什么，近的在前】")
    if (recent.isEmpty()) appendLine("没有记录。") else recent.forEach { appendLine("- $it") }

    if (muscles != null) {
        val weeks = (4L downTo 0L).map { today.monday().minusWeeks(it) }.filter { week -> trained.any { it.monday() == week } }
        if (weeks.isNotEmpty()) {
            appendLine(); appendLine("【每周练到的部位和组数】")
            weeks.forEach { week ->
                val worked = worked(week, week.plusDays(6), muscles)
                val days = trained.count { it.monday() == week }
                appendLine("- $week 那周，练了 $days 天：" + worked.main.joinToString("、") { (part, sets) -> "${part.label} $sets 组" }.ifEmpty { "没有力量记录" } +
                    (if (worked.cardioMinutes > 0) "；有氧 ${worked.cardioMinutes} 分钟" else "") + if (week == today.monday()) "（这周还没过完）" else "")
            }
        }
    }

    appendLine(); appendLine("【现在的计划】")
    plan.days.sortedBy { it.weekday }.forEach { day ->
        appendLine("- ${WEEKDAY_NAMES[day.weekday]} ${day.name}${if (day.optional) "（可练可不练）" else ""}：" + day.exercises.joinToString("；") { it.name + " " + it.fullText() })
    }

    if (weights.isNotEmpty() || waists.isNotEmpty() || heightCm != null) {
        appendLine(); appendLine("【身体】")
        heightCm?.let { appendLine("- 身高 ${formatNumber(it)} cm") }
        if (weights.isNotEmpty()) appendLine("- 体重：" + weights.takeLast(12).joinToString("，") { "${it.date} ${formatNumber(it.kg)} kg" })
        if (waists.isNotEmpty()) appendLine("- 腰围：" + waists.takeLast(12).joinToString("，") { "${it.date} ${formatNumber(it.cm)} cm" })
    }

    val tests = bodyTests().takeLast(6)
    if (tests.isNotEmpty()) {
        appendLine(); appendLine("【体测单，从早到晚，括号里是单子上印的正常范围】")
        tests.forEach { look ->
            val test = look.body!!
            val doubts = testDoubts(look)
            val numbers = Metric.entries.mapNotNull { m ->
                test[m]?.takeIf { m !in doubts }?.let { v -> "${m.label} ${m.text(v)}${m.unit}" + (test.range(m)?.let { "（${m.text(it.start)}–${m.text(it.endInclusive)}）" }.orEmpty()) }
            }
            val limbs = Limb.entries.mapNotNull { limb ->
                listOfNotNull(test.values[limb.muscle]?.let { "肌肉 ${formatNumber(it)} kg" }, test.values[limb.fatPercent]?.let { "脂肪 ${formatNumber(it)}%" }).ifEmpty { null }?.let { "${limb.label}${it.joinToString("、")}" }
            }
            appendLine("- ${test.date}：" + (numbers + limbs).joinToString("，"))
        }
    }

    val from = today.minusDays(34).toString()
    if (supplements.isNotEmpty()) {
        appendLine(); appendLine("【补剂，最近五周吃了几天】")
        appendLine(supplements.joinToString("，") { s -> "${s.name} ${taken.count { (date, ids) -> date in from..today.toString() && s.id in ids }} 天" })
    }

    advices().firstOrNull()?.let { look ->
        val last = look.advice!!
        appendLine(); appendLine("【上一份健身报告，${look.date}】")
        appendLine("总评：${last.headline}")
        last.fix.forEach { appendLine("- 让我调整：${it.title}。${it.how}") }
        last.goals.forEach { appendLine("- 定的目标：${it.title}。${it.text}") }
    }
}.let { if (it.length <= MAX_MATERIAL) it else it.take(MAX_MATERIAL) }

/** “拿这份去调计划”时先替他写好的话。 */
fun Advice.planRequest(): String = buildString {
    append("照下面几条调一调，别的不动。")
    fix.forEach { append("\n${it.title}：${it.how}") }
}.take(1000)
