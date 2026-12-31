package app.gymlog.data

import java.time.LocalDate
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

internal const val PROMPT_START = "你是我的健身教练。"

/** 他的习惯和健身房的条件，凡是让 AI 出主意的都要带上。 */
internal const val EITHER_SQUAT = "每个练腿的日子，高脚杯深蹲和杠铃深蹲只做一个，我当天挑，计划里一天排一个就够。换着做时，没做的那个不算漏练。"
internal const val MACHINES = "健身房有跑步机，没有腿举机，别排腿举。椭圆机、划船机、动感单车、爬楼机不确定有没有，也先别排。"

/** 把当前计划、最近的实际记录和格式要求拼成一段话，用户复制给任意 AI。 */
fun AppData.aiPrompt(request: String, today: LocalDate): String = buildString {
    appendLine("${PROMPT_START}请根据下面的信息帮我调整健身计划。")
    appendLine()
    appendLine("【我想要的】")
    appendLine(request.ifBlank { "看看现在的计划合不合理，再按我最近练的情况调一调。" })
    appendLine()
    appendLine("【我的情况】")
    appendLine("- 新手，累计练了 ${totalDays()} 天。今天是 $today。")
    val body = listOfNotNull(heightCm?.let { "身高 ${formatNumber(it)} cm" }, weights.lastOrNull()?.let { "体重 ${formatNumber(it.kg)} kg" })
    if (body.isNotEmpty()) appendLine("- ${body.joinToString("，")}。")
    appendLine("- 每次练一个多小时，时间不卡死，别为了时间劝我删动作，排多了我自己会删。我做一组连休息和换器械平均要 4 分钟，按这个估一下，告诉我改完以后每天大约要多久。")
    appendLine("- $EITHER_SQUAT")
    fun names(days: List<PlanDay>) = days.joinToString("、") { WEEKDAY_NAMES[it.weekday] }
    val (maybe, must) = plan.days.partition { it.optional }
    val training = listOfNotNull(must.ifEmpty { null }?.let { "练${names(it)}" }, maybe.ifEmpty { null }?.let { "${names(it)}可练可不练" })
    if (training.isNotEmpty()) appendLine("- 现在${training.joinToString("，")}，其余休息。")
    appendLine("- $MACHINES")
    appendLine("- 我不去户外，有氧用“跑步机爬坡走”，坡度写在 incline 里，速度写在 speed 里。热身先用泡沫轴滚当天要练的地方 1 分钟，再用健身房现成的东西：立式沙袋、有氧踏板、拉小腿的斜板、长木棍、俯卧撑板、软药球。每一步都要和当天头两个动作有关，不上跑步机。")
    val recent = recentSessions(today)
    if (recent.isNotEmpty()) {
        appendLine()
        appendLine("【最近每次实际练了什么】")
        recent.forEach { appendLine("- $it") }
    }
    appendLine()
    appendLine("【现在的计划】")
    appendLine(mergeIncrements().plan.forPrompt())
    appendLine()
    appendLine(FORMAT_GUIDE)
    appendLine()
    appendLine("【动作目录】")
    Catalog.parts.forEach { part -> appendLine("- $part：${Catalog.all.filter { it.part == part }.joinToString("、") { it.exercise.name }}") }
    append("- 热身：${Catalog.warmUps.joinToString("、") { "“${it.name}”" }}")
}

/** 给 AI 看的计划，去掉导入时能自动补回来的内容，省字数。 */
private fun Plan.forPrompt(): String {
    fun <T> json(serializer: SerializationStrategy<T>, value: T) = AppJson.encodeToJsonElement(serializer, value).jsonObject
    fun number(v: Double) = JsonPrimitive(if (v % 1 == 0.0) v.toLong() else v)
    fun exercise(e: Exercise): JsonObject {
        val all = json(Exercise.serializer(), e.copy(cues = emptyList(), guide = null, weight = emptyList(), increment = null)) + buildMap {
            if (e.weight.isNotEmpty()) put("weight", JsonArray(e.weight.map(::number)))
            e.increment?.let { put("increment", number(it)) }
        }
        if (e.isCardio) return JsonObject(all - setOf("sets", "reps", "weightType"))
        val base = Catalog.find(e.id) ?: return JsonObject(all)
        // 编码时会省掉 false 和空列表；和目录不一样的要写明，否则导回来会被目录的默认值盖掉
        return JsonObject(all + buildMap {
            if (base.perSide && !e.perSide) put("perSide", JsonPrimitive(false))
            if (base.hold && !e.hold) put("hold", JsonPrimitive(false))
            if (base.weight.isNotEmpty() && e.weight.isEmpty()) put("weight", JsonArray(emptyList()))
        })
    }
    val days = days.map { day ->
        val warmUp = day.warmUp.map { if (Catalog.idOf(it.name) == it.id) it.copy(id = "") else it }
        JsonObject(json(PlanDay.serializer(), day.copy(id = "", warmUp = warmUp, exercises = emptyList())) + ("exercises" to JsonArray(day.exercises.map(::exercise))))
    }
    return JsonObject(json(Plan.serializer(), copy(days = emptyList(), restDays = emptyList(), startOver = emptyMap())) + ("days" to JsonArray(days))).toString()
}

/** 带最近一个多月的，够看出进步快慢；再多就太长了。 */
private const val RECENT_DAYS = 35L
private const val MAX_SESSIONS = 20

/** 最近每次训练一行，近的在前：练了多久、每个动作多重几次、哪些是自己加的、哪些排了没做。AI 靠它看计划合不合用、重量加得快不快。 */
internal fun AppData.recentSessions(today: LocalDate): List<String> {
    val names = (listOfNotNull(previousPlan, plan).flatMap { it.days }.flatMap { it.exercises }).associate { it.id to it.name }
    val perDay = sessions.filter { it.hasDone }.groupingBy { it.date }.eachCount()
    val timed = mutableSetOf<String>()
    return sessions.filter { it.hasDone && it.date > today.minusDays(RECENT_DAYS).toString() }.sortedByDescending { it.date }.take(MAX_SESSIONS).map { s ->
        val (done, left) = s.items.partition { it.doneCount > 0 }
        val added = s.extra.map { it.id }.toSet() + s.swaps.values.map { it.id }
        // 当天去掉、换掉的动作只存了 id，名字从计划和动作库里找
        val skipped = left.map { it.name } + (s.hidden + s.swaps.keys - done.map { it.exerciseId }.toSet()).mapNotNull { names[it] ?: Catalog.find(it)?.name }
        // 时长是按天记的，一天练了两份内容时只写一次
        val time = durations[s.date]?.takeIf { timed.add(s.date) }?.let { (if (perDay.getValue(s.date) > 1) "，这天一共练了 " else "，练了 ") + formatDuration(it) }.orEmpty()
        val moves = done.joinToString("；") { (if (it.exerciseId in added) "${it.name}（自己加的）" else it.name) + " " + it.summary() }
        "${s.date} ${WEEKDAY_NAMES[LocalDate.parse(s.date).weekdayIndex()]} ${s.title}$time：$moves" + if (skipped.isEmpty()) "" else "。排了没做：${skipped.distinct().joinToString("、")}"
    }
}

private val FORMAT_GUIDE = """
【输出要求】
先分析现在的计划合不合理：每个部位一周练几次、几组，重量合不合适、加得快不快，恢复够不够，有没有总是没做的动作。没问题的就说没问题，不要为了改而改。
再说明改了什么、为什么。最后输出一个完整的 JSON 代码块，包含所有训练日，不要省略。我要是写明了只分析、先不改，就不用输出 JSON。格式和上面“现在的计划”一样，字段说明：
- title：这天练哪里，用部位写，例如“胸 + 肩”“腿 + 臀”。不要写“上肢 A”“推日”这种看不出练哪里的。
- weekday：0 是周日，1 是周一，一直到 6 是周六。一天只能出现一次。
- 每个动作都写 id 和 name。优先从最后的【动作目录】里选，只有这些动作 app 里有 3D 示范。name 要和目录一字不差，不要加括号备注，想提醒我的话写在 note 里。
- 已有的动作保持原来的 id 和 name，这样我的历史记录能接上。新动作用新的英文 id。
- type：strength（力量）或 cardio（有氧）。有氧写 minutes，跑步机再写 incline（坡度，单位 %）和 speed（速度，单位 km/h），其余的走法写在 note 里。
- sets：组数。reps：[下限, 上限]。restSeconds：组间休息秒数。
- hold：按时间坚持的动作写 true，例如平板支撑，这时 reps 是秒数。
- perSide：左右分开做的写 true，次数写单侧的。
- weightType：perHand（每只哑铃的重量）、total（总重量）、bodyweight（自重）。
- weight：[建议起始重量下限, 上限]，单位 kg，自重动作不写。increment：每次加重多少 kg。
- warmUp：力量日的热身，写 5 到 6 步，一共约 9 分钟，优先从目录的“热身”里选。每步写 name、amount（做多少，例如“每侧 3 次”）和 cue（一句要领）。不要有跳跃。
- isNew：我没练过的动作写 true，第一周会自动减到 2 组。
- guide：目录里没有的新动作必须写，目录里的和我已有的不用写。写给没练过的新手看，每条一句话，每个列表 3 到 5 条，格式：
  {"primary":"主要练哪里，写成“大臂后侧（肱三头肌）”这样，括号前面只用这些词：${BodyPart.entries.joinToString("、") { it.label }}","secondary":"同时练到哪里，写法一样；只是绷着稳住身体的，括号里写“帮你稳住身体”","gear":"要用的器械","level":"简单、中等 或 较难","setup":["先准备好什么"],"steps":["标准动作，分步写，带呼吸"],"force":["怎么发力"],"standard":["做对了的检查点"],"feel":"哪里该有感觉","mistakes":["常见错误和改法"],"tip":"一句提醒"}
""".trimIndent()
