package app.gymlog.data

import java.time.DateTimeException
import java.time.LocalDate
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** 导入失败时给用户看的中文说明。 */
class ImportException(message: String) : Exception(message)

sealed interface Imported {
    /** skipped：像是动作、但没看懂的几行，预览时给用户看。 */
    data class NewPlan(val plan: Plan, val skipped: List<String> = emptyList()) : Imported
    data class Backup(val data: AppData) : Imported
}

@OptIn(ExperimentalSerializationApi::class)
val AppJson = Json {
    ignoreUnknownKeys = true
    allowTrailingComma = true
    allowComments = true
    coerceInputValues = true
    explicitNulls = false
    encodeDefaults = false
}

private val BackupJson = Json(AppJson) { encodeDefaults = true }

const val MAX_IMPORT_CHARS = 5_000_000

fun AppData.toBackupText(): String = BackupJson.encodeToString(AppData.serializer(), this)

fun parseBackup(text: String): AppData = AppJson.decodeFromString(AppData.serializer(), text).tidyPace()

/** 我们自己格式里的字段名。出现了却解析不了，就是 JSON 没复制全。 */
private val OUR_KEYS = Regex("[\"“](?:days|exercises|planName|sessions)[\"”]\\s*[:：]")

/** 接受 AI 的整段回复、纯 JSON、备份文件，或者 AI 直接用文字写的计划，自动认出是哪一种。 */
fun parseImport(text: String, current: AppData): Imported {
    if (text.isBlank()) throw ImportException("没有内容。先复制 AI 的回复，再回来粘贴。")
    if (text.length > MAX_IMPORT_CHARS) throw ImportException("内容太大，不像是训练计划。")
    if (text.trimStart().startsWith(PROMPT_START) && "```" !in text) throw ImportException("这是刚才复制的、要发给 AI 的内容。先去 AI 里发送，再复制它的回复。")
    val root = extractJson(text)?.let(::decodeObject)
    if (root != null && root.text("kind") == AppData.BACKUP_KIND) {
        return try {
            Imported.Backup(AppJson.decodeFromJsonElement(AppData.serializer(), root).also(::checkBackup).tidyPace())
        } catch (e: IllegalArgumentException) {
            throw ImportException("备份文件损坏，没法恢复。")
        } catch (e: DateTimeException) {
            throw ImportException("备份文件里的日期不对，没法恢复。")
        }
    }
    if (root != null && "days" in root) return Imported.NewPlan(readPlan(root, current))
    // 贴的是我们的格式、只是没复制全：让用户重来，不能只导入半份
    if (root == null && OUR_KEYS.containsMatchIn(text)) throw ImportException("计划数据不完整，可能没有复制全。让 AI 重新输出一次，再完整复制。")
    val written = readMarkdown(text, Known(current)) ?: throw ImportException(
        if (root != null) "数据里没有 days（训练日）。让 AI 按提示词里的格式重新输出一次。"
        else "没找到计划。每天要写清楚周几、动作、组数和次数，例如“周二”下面写“哑铃卧推 3组×10次”。也可以点“交给 AI 调整”，再把它的回复完整复制过来。",
    )
    return Imported.NewPlan(readPlan(written.json, current), written.skipped)
}

/** 手改过的备份可能格式对、内容不对。恢复以后每次打开都会崩，所以先拦住。 */
private fun checkBackup(data: AppData) {
    val days = data.plan.days + data.previousPlan?.days.orEmpty()
    val exercises = days.flatMap { it.exercises } + data.sessions.flatMap { it.extra + it.swaps.values }
    require(days.all { it.weekday in 0..6 } && exercises.all { it.reps.isNotEmpty() })
    (data.sessions.map { it.date } + data.marks + data.weights.map { it.date } + data.waists.map { it.date } + data.durations.keys + data.taken.keys +
        data.looks.flatMap { listOfNotNull(it.date, it.body?.date) } + listOfNotNull(data.plan.cycleStart, data.previousPlan?.cycleStart, data.adviceSkipped)).forEach(LocalDate::parse)
}

/** 解析不了就返回 null：说明里也会有 {加油} 这样的大括号。最外层直接是一列训练日的，补上 days。 */
private fun decodeObject(json: String): JsonObject? {
    // 有些聊天软件会把英文引号换成中文引号，第一次解析失败再替换重试
    for (candidate in listOf(json, json.replace('“', '"').replace('”', '"'))) {
        try {
            val found = AppJson.parseToJsonElement(candidate)
            return found as? JsonObject ?: (found as? JsonArray)?.takeIf { days -> days.any { it is JsonObject && "exercises" in it } }?.let { JsonObject(mapOf("days" to it)) } ?: continue
        } catch (_: SerializationException) {
        }
    }
    return null
}

private fun extractJson(text: String): String? {
    // AI 有时先贴一小段改动再贴完整计划，取最长的那个代码块
    val fenced = Regex("```(?:json)?\\s*((?:\\[\\s*)?\\{.*?\\}(?:\\s*\\])?)\\s*```", RegexOption.DOT_MATCHES_ALL).findAll(text).map { it.groupValues[1] }.maxByOrNull { it.length }
    if (fenced != null) return fenced
    val start = text.indexOf('{')
    val end = text.lastIndexOf('}')
    if (start !in 0 until end) return null
    val open = if (text.substring(0, start).trimEnd().endsWith('[')) "[" else ""
    val close = if (text.substring(end + 1).trimStart().startsWith(']')) "]" else ""
    return open + text.substring(start, end + 1) + close
}

val WEEKDAY_NAMES = listOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")

// ---------- 读计划 ----------

private const val MAX_LINES = 8
private const val MAX_TEXT = 200
private const val MAX_NAME = 40

/** 漏写和写了 null 都当作没写；该是一句话却写成列表的，连成一句。 */
private fun JsonObject.text(key: String, max: Int = MAX_TEXT): String = plain(this[key]).take(max).trim()

private fun plain(value: JsonElement?): String = when (value) {
    is JsonPrimitive -> value.contentOrNull.orEmpty().trim()
    is JsonArray -> value.map(::plain).filter { it.isNotEmpty() }.joinToString("、")
    else -> ""
}

/** 一条一条的说明。界面自己会编号，去掉 AI 写的“1.”。 */
private fun JsonObject.lines(key: String): List<String> {
    val written = when (val value = this[key]) {
        is JsonArray -> value.map(::plain)
        else -> plain(value).lines()
    }
    return written.map { it.replace(Regex("^\\s*(\\d+[.、)）](?!\\d)|[\\-•])\\s*"), "").trim().take(MAX_TEXT) }.filter { it.isNotEmpty() }.take(MAX_LINES)
}

// 安卓上 \d 连全角数字也认，取出来又变不成数，所以写 0-9
private val NUMBER = Regex("[0-9]+(\\.[0-9]+)?")
private val SPEED_UNIT = Regex("(?:公里|千米)\\s*[/每]\\s*小?时|每小时")

/** 从 10、"3 组"、"8-12"、[8, "12"] 里取出数字；看不懂返回 null。seconds 时“2 分钟”算 120。 */
private fun numbersIn(value: JsonElement, seconds: Boolean): List<Double>? {
    if (value is JsonArray) return value.map { numbersIn(it, seconds)?.singleOrNull() ?: return null }
    // 先认原文：换成半角以后，“~15”会变成 -15
    plain(value).toDoubleOrNull()?.let { n -> return if (n.isFinite()) listOf(n) else null }
    // “5.5 公里/小时”里的“小时”是速度的单位，不是时长
    val text = plain(value).key().replace(SPEED_UNIT, "")
    if (Regex("磅|lb|(?<!公)斤|小时|米").containsMatchIn(text) || (!seconds && "秒" in text)) return null
    val found = NUMBER.findAll(text).toList()
    if (found.size !in 1..2) return null
    if (found.size == 2 && !Regex("[-至到]").containsMatchIn(text.substring(found[0].range.last + 1, found[1].range.first))) return null
    val scale = if (seconds && "分" in text) 60 else 1
    return found.map { it.value.toDouble() * scale }
}

/** 读一个动作里的数字，出错时说清楚是哪天哪个动作。 */
private class Fields(val json: JsonObject, val where: String) {
    fun fail(key: String, label: String, rule: String): Nothing = throw ImportException("${where}的${label}不对（写的是 ${json[key].toString().take(40)}），$rule。")

    fun numbers(key: String, label: String, rule: String, range: ClosedRange<Double>, whole: Boolean = true, seconds: Boolean = false): List<Double>? {
        val value = json[key]?.takeUnless { it is JsonNull || (it is JsonPrimitive && it.content.isBlank()) } ?: return null
        val found = numbersIn(value, seconds) ?: fail(key, label, rule)
        if (found.any { it !in range || (whole && it % 1 != 0.0) }) fail(key, label, rule)
        return found
    }

    fun flag(key: String): Boolean? = (json[key] as? JsonPrimitive)?.booleanOrNull
}

/** 现在的计划和历史里已有的动作。同名动作沿用原来的 id，历史记录才能接上。 */
internal class Known(val current: AppData) {
    private val exercises = current.plan.days.flatMap { it.exercises }
    private val ids = buildMap {
        current.sessions.forEach { s -> s.items.filter { !it.isCardio }.forEach { put(it.name, it.exerciseId) } }
        current.plan.days.flatMap { it.warmUp }.forEach { put(it.name, it.id) }
        exercises.filter { !it.isCardio }.forEach { put(it.name, it.id) }
    }

    fun find(id: String) = exercises.find { it.id == id }
    fun cardioId(weekday: Int, name: String) = current.plan.dayOn(weekday)?.exercises?.find { it.isCardio && it.name == name }?.id

    /** 标准名字：已有的动作照旧，别的查目录。都认不出返回 null。 */
    fun nameOf(written: String): String? = if (written in ids) written else catalogName(written)

    /** 名字里带数字或标点的动作，例如“今天第一个动作，轻的”。读文字时要整个留着，不能从中间拆开。 */
    val oddNames: List<String> = (ids.keys + Catalog.warmUps.map { it.name }).filter { Regex("[0-9，,、；;：:×+]").containsMatchIn(it) }.sortedByDescending { it.length }

    /** 认出动作：返回标准名字和 id。目录外的动作不能占用目录的 id，否则会配上别人的 3D 示范。 */
    fun identify(written: String, writtenId: String): Pair<String, String> {
        val name = nameOf(written) ?: written
        val id = Catalog.idOf(name) ?: ids[name] ?: writtenId.takeIf { it.isNotEmpty() && Catalog.find(it) == null && !has3D(it) } ?: name
        return name to id
    }
}

private fun readPlan(root: JsonObject, current: AppData): Plan {
    val raw = root["days"] as? JsonArray ?: throw ImportException("days 应该是一个列表，每个训练日一项。")
    val known = Known(current)
    val days = raw.mapIndexedNotNull { i, day -> readDay(day as? JsonObject ?: throw ImportException("第 ${i + 1} 个训练日的格式不对。"), i, known) }
    if (days.isEmpty()) throw ImportException("计划里没有任何训练动作。")
    days.groupBy { it.weekday }.values.find { it.size > 1 }?.let { throw ImportException("${WEEKDAY_NAMES[it.first().weekday]}出现了两次，一天只能有一份安排。只留一份再导入，或者让 AI 改好重新发一遍。") }
    val start = root.text("cycleStart").ifEmpty { null }
    if (start != null && runCatching { LocalDate.parse(start) }.isFailure) throw ImportException("开始日期「$start」不对，应该写成 2026-12-28 这样。")
    val weeks = root["cycleWeeks"]?.let { numbersIn(it, false) }?.lastOrNull()?.toInt() ?: Plan().cycleWeeks
    return Plan(
        root.text("planName", MAX_NAME).ifEmpty { Plan().planName }, start, weeks.coerceIn(1, 52),
        days.sortedBy { WEEK_ORDER.indexOf(it.weekday) }, WEEK_ORDER.filter { w -> days.none { it.weekday == w } },
    )
}

/** 没有动作的一天就是休息日，返回 null。 */
private fun readDay(json: JsonObject, index: Int, known: Known): PlanDay? {
    val title = json.text("title", MAX_NAME)
    val label = if (title.isEmpty()) "第 ${index + 1} 个训练日" else "「$title」"
    val raw = json["exercises"]?.takeIf { it !is JsonNull } ?: return null
    if (raw !is JsonArray) throw ImportException("${label}的 exercises 应该是一个列表。")
    if (raw.isEmpty()) return null
    val weekday = json.text("weekday").let { text -> text.toDoubleOrNull()?.takeIf { it % 1 == 0.0 }?.toInt() ?: WEEKDAY_NAMES.indexOf(text.replace("星期", "周").replace("周天", "周日")) }
    if (weekday !in 0..6) throw ImportException("${label}的 weekday 应该是 0 到 6。")
    val exercises = raw.mapIndexed { i, e -> readExercise(e as? JsonObject ?: throw ImportException("${WEEKDAY_NAMES[weekday]}的第 ${i + 1} 个动作格式不对。"), weekday, known) }
    exercises.groupBy { it.id }.values.find { it.size > 1 }?.let { same ->
        val names = same.map { it.name }.distinct()
        throw ImportException(
            if (names.size == 1) "${WEEKDAY_NAMES[weekday]}里「${names[0]}」重复了，请合并成一个动作。"
            else "${WEEKDAY_NAMES[weekday]}里「${names.joinToString("」和「")}」的 id 一样，请给它们不同的 id。",
        )
    }
    val day = PlanDay(DAY_IDS[weekday], weekday, title.ifEmpty { "训练" }, (json["optional"] as? JsonPrimitive)?.booleanOrNull == true, readWarmUp(json, known), exercises)
    return if (exercises.all { it.isCardio }) day.copy(warmUp = emptyList()) else day.copy(warmUp = day.warmUp.ifEmpty { known.current.plan.warmUpFor(day) })
}

private fun readWarmUp(json: JsonObject, known: Known): List<WarmUpMove> = (json["warmUp"] as? JsonArray).orEmpty().mapNotNull { raw ->
    val move = raw as? JsonObject ?: JsonObject(mapOf("name" to raw))
    val written = move.text("name", MAX_NAME).ifEmpty { return@mapNotNull null }
    val (name, id) = known.identify(written, move.text("id"))
    WarmUpMove(id, name, move.text("amount").ifEmpty { Catalog.warmUps.find { it.id == id }?.amount.orEmpty() }, move.text("cue").ifEmpty { null })
}.distinctBy { it.id }.take(MAX_LINES)

/**
 * AI 漏写热身时沿用现在的热身，力量日不会没有热身。先挑练同一个部位的那天，不能只看周几：
 * 换了分法以后，周三可能从练腿变成练背。
 */
private fun Plan.warmUpFor(day: PlanDay): List<WarmUpMove> {
    val main = day.parts().firstOrNull()
    fun match(other: PlanDay): Int {
        val parts = other.parts()
        return (if (main == null || main !in parts) 0 else if (main == parts.first()) 4 else 2) + if (other.weekday == day.weekday) 1 else 0
    }
    return days.filter { it.warmUp.isNotEmpty() }.maxByOrNull(::match)?.warmUp.orEmpty()
}

private val WEIGHT_TYPES = listOf(Exercise.PER_HAND, Exercise.TOTAL, Exercise.BODYWEIGHT)
private const val MINUTES_RULE = "要写 minutes（1 到 300 分钟）"

/** 写了的以 AI 为准；漏写的按目录补，目录外的已有动作按现在的计划补。 */
private fun readExercise(json: JsonObject, weekday: Int, known: Known): Exercise {
    val written = json.text("name", MAX_NAME)
    if (written.isEmpty()) throw ImportException("${WEEKDAY_NAMES[weekday]}有一个动作没写名字。")
    val fields = Fields(json, "${WEEKDAY_NAMES[weekday]}「$written」")
    val (name, sameId) = known.identify(written, json.text("id"))
    val listed = Catalog.find(sameId)
    // 目录里的有氧没有组数和次数，AI 标错了也按有氧读，不然分钟数会丢
    val type = if (listed?.isCardio == true) Exercise.CARDIO
    else json.text("type").lowercase().ifEmpty { listed?.type ?: if ("minutes" in json && "reps" !in json) Exercise.CARDIO else Exercise.STRENGTH }
    if (type != Exercise.STRENGTH && type != Exercise.CARDIO) throw ImportException("${fields.where}的 type 应该是 strength 或 cardio。")
    val note = json.text("note").ifEmpty { null }
    if (type == Exercise.CARDIO) {
        val id = json.text("id").ifEmpty { known.cardioId(weekday, name) ?: listed?.id ?: "cardio-${DAY_IDS[weekday]}" }
        val minutes = fields.numbers("minutes", "分钟数", MINUTES_RULE, 1.0..300.0)?.lastOrNull()?.toInt() ?: listed?.minutes ?: throw ImportException("${fields.where}$MINUTES_RULE。")
        val treadmill = onTreadmill(name)
        val incline = if (treadmill) fields.numbers("incline", "坡度", "应该是 0 到 40，单位 %", 0.0..40.0, whole = false)?.maxOrNull() else null
        val speed = if (treadmill) fields.numbers("speed", "速度", "应该是 1 到 20，单位 km/h", 1.0..20.0, whole = false)?.maxOrNull() else null
        return Exercise(id, name, type, minutes, incline, speed, note = note, cues = json.lines("cues"), priority = fields.flag("priority") == true, isNew = fields.flag("isNew") == true).tidyPace()
    }

    val mine = known.find(sameId)
    val base = (listed ?: mine)?.takeIf { !it.isCardio } ?: Exercise(name = name)
    val hold = fields.flag("hold") ?: (base.hold || Regex("秒|分钟").containsMatchIn(plain(json["reps"])))
    val sets = fields.numbers("sets", "组数", "应该是 1 到 10", 1.0..10.0)
    val repsRule = if (hold) "应该写成 [20, 60] 这样，单位是秒" else "应该写成 [8, 12] 这样"
    val reps = fields.numbers("reps", "次数", repsRule, 1.0..if (hold) 600.0 else 200.0, seconds = hold)?.map { it.toInt() }
    if (reps != null && (reps.size !in 1..2 || reps.first() > reps.last())) fields.fail("reps", "次数", repsRule)

    val noWeight = json.text("weight") in listOf("自重", "徒手", Exercise.BODYWEIGHT)
    val weight = if (noWeight) emptyList() else fields.numbers("weight", "重量", "应该写成 [10, 12] 这样，单位 kg", 0.0..1000.0, whole = false)
    val typeText = json.text("weightType").replace(Regex("[\\s_\\-]"), "")
    val weightType = when {
        typeText.isNotEmpty() -> WEIGHT_TYPES.find { it.equals(typeText, ignoreCase = true) } ?: throw ImportException("${fields.where}的 weightType 应该是 perHand、total 或 bodyweight。")
        noWeight -> Exercise.BODYWEIGHT
        base.id.isEmpty() && !weight.isNullOrEmpty() -> Exercise.TOTAL
        else -> base.weightType
    }
    // 重量的算法和目录不一样时（例如每只变成总重量），目录里的数字不能照搬
    val sameKind = weightType == base.weightType
    return Exercise(
        id = sameId, name = name, sets = sets?.firstOrNull()?.toInt() ?: base.sets,
        setsMax = sets?.getOrNull(1)?.toInt() ?: fields.numbers("setsMax", "最多组数", "应该是 1 到 10", 1.0..10.0)?.lastOrNull()?.toInt(),
        reps = reps ?: base.reps, perSide = fields.flag("perSide") ?: base.perSide, hold = hold,
        weightType = weightType, weight = weight ?: if (sameKind) base.weight else emptyList(),
        increment = fields.numbers("increment", "加重幅度", "应该是一个数字，单位 kg", 0.0..100.0, whole = false)?.firstOrNull() ?: (known.current.increments[sameId] ?: base.increment).takeIf { sameKind },
        restSeconds = fields.numbers("restSeconds", "休息时间", "应该是 0 到 900 秒", 0.0..900.0, seconds = true)?.lastOrNull()?.toInt() ?: base.restSeconds,
        priority = fields.flag("priority") == true, isNew = fields.flag("isNew") == true, note = note,
        cues = json.lines("cues").ifEmpty { mine?.cues.orEmpty() },
        // 内置动作用 app 自己的说明；目录外的动作 AI 没重写时，留着原来的说明
        guide = if (has3D(sameId)) null else readGuide(json, sameId, name) ?: mine?.guide,
    )
}

private fun readGuide(exercise: JsonObject, id: String, name: String): Guide? {
    val json = exercise["guide"] as? JsonObject ?: return null
    val primary = json.text("primary")
    val empty = Guide(id, name, bodyPart(primary + name))
    return empty.copy(
        gear = json.text("gear"), level = json.text("level"), primary = primary, secondary = json.text("secondary"),
        setup = json.lines("setup"), steps = json.lines("steps"), force = json.lines("force"), standard = json.lines("standard"),
        feel = json.text("feel"), mistakes = json.lines("mistakes"), tip = json.text("tip"),
    ).takeIf { it != empty }
}

private val PART_WORDS = mapOf(
    "胸" to "胸", "背" to "背", "肩" to "肩", "三角肌" to "肩", "斜方" to "肩", "二头" to "手臂", "三头" to "手臂", "手臂" to "手臂", "前臂" to "手臂", "大臂" to "手臂", "小臂" to "手臂",
    "股" to "腿和臀", "臀" to "腿和臀", "腿" to "腿和臀", "腹" to "核心", "核心" to "核心", "腰" to "核心", "竖脊" to "核心", "腘绳" to "腿和臀", "菱形" to "背",
)

/** 按“主要练哪里”里最先提到的部位归类。 */
private fun bodyPart(text: String): String = PART_WORDS.keys.filter { it in text }.minByOrNull { text.indexOf(it) }?.let(PART_WORDS::getValue).orEmpty()
