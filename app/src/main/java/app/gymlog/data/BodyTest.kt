package app.gymlog.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/** 体测单上的数。[id] 存在数据里，也是和服务端约好的，不能改。[possible] 以外的一定是读错了。 */
enum class Metric(val id: String, val label: String, val unit: String, val digits: Int, val possible: ClosedFloatingPointRange<Double>) {
    FAT_PERCENT("fat_percent", "体脂率", "%", 1, 2.0..70.0),
    MUSCLE("muscle", "骨骼肌", "kg", 1, 5.0..80.0),
    WEIGHT("weight", "体重", "kg", 1, 20.0..300.0),
    FAT("fat", "体脂肪", "kg", 1, 0.5..150.0),
    LEAN("lean", "去脂体重", "kg", 1, 15.0..150.0),
    WATER("water", "身体水分", "kg", 1, 10.0..110.0),
    BMI("bmi", "BMI", "", 1, 10.0..70.0),
    WAIST_HIP("waist_hip", "腰臀比", "", 2, 0.5..1.6),
    BASAL("basal", "基础代谢", "kcal", 0, 500.0..4500.0),
    VISCERAL("visceral", "内脏脂肪等级", "级", 0, 1.0..30.0),
    SCORE("score", "健康评分", "分", 0, 0.0..100.0),
    KCAL("kcal", "建议每天吃", "kcal", 0, 500.0..6000.0),
    MUSCLE_CONTROL("muscle_control", "肌肉控制", "kg", 1, -50.0..50.0),
    FAT_CONTROL("fat_control", "脂肪控制", "kg", 1, -100.0..50.0),
    HEIGHT("height", "身高", "cm", 1, 100.0..250.0);

    fun text(value: Double): String = String.format(java.util.Locale.ROOT, "%.${digits}f", value)
}

/** 体测单把身体分成五段，每段印着肌肉多重、脂肪多重、脂肪占多少。 */
enum class Limb(val id: String, val label: String) {
    LEFT_ARM("left_arm", "左臂"), RIGHT_ARM("right_arm", "右臂"), TRUNK("trunk", "躯干"), LEFT_LEG("left_leg", "左腿"), RIGHT_LEG("right_leg", "右腿");

    val muscle get() = "${id}_muscle"
    val fat get() = "${id}_fat"
    val fatPercent get() = "${id}_fat_percent"
}

/** 一份体测。纸上没印的数就没有那一项。 */
@Serializable
data class BodyTest(
    val date: String, val time: String = "",
    val values: Map<String, Double> = emptyMap(),
    /** 纸上印的正常范围，编号 → 低、高。 */
    val ranges: Map<String, List<Double>> = emptyMap(),
    /** 他核对过、改过的编号，不再怀疑。 */
    val confirmed: Set<String> = emptySet(),
    /** AI 说看不清的地方。 */
    val unsure: List<String> = emptyList(),
) {
    operator fun get(metric: Metric): Double? = values[metric.id]
    fun range(metric: Metric): ClosedFloatingPointRange<Double>? = ranges[metric.id]?.takeIf { it.size == 2 && it[0] < it[1] }?.let { it[0]..it[1] }

    fun confirm(metrics: Collection<Metric>) = copy(confirmed = confirmed + metrics.map { it.id })
    /** 改一个数，空着就是纸上没有。 */
    fun with(metric: Metric, value: Double?) = with(metric.id, value)
    /** 按编号改，五段身体的也行，见 [Limb]。 */
    fun with(id: String, value: Double?) = copy(values = if (value == null) values - id else values + (id to value), confirmed = confirmed + id)
}

/** 在正常范围的哪一边：-1 偏低，0 正常，1 偏高。纸上没印范围就是空的。 */
fun BodyTest.side(metric: Metric): Int? {
    val value = this[metric] ?: return null
    val range = range(metric) ?: return null
    return if (value < range.start) -1 else if (value > range.endInclusive) 1 else 0
}

/** 一处对不上：[why] 说给他听，[metrics] 是可能读错的那几个。 */
class Doubt(val why: String, val metrics: Set<Metric>)

/** [fixes] 是每个数换成多少，这条式子就成立；[why] 是不成立时怎么跟他说。 */
private class Rule(val fixes: Map<Metric, Double>, val holds: Boolean, val why: String)

private fun bmiOf(weight: Double, height: Double) = weight / (height / 100).let { it * it }

/** 单子上能互相验算的几条。缺了数的那条不算。 */
private fun BodyTest.rules(): List<Rule> {
    val weight = this[Metric.WEIGHT] ?: return emptyList()
    val lean = this[Metric.LEAN]
    val fat = this[Metric.FAT]
    val percent = this[Metric.FAT_PERCENT]
    val bmi = this[Metric.BMI]
    val height = this[Metric.HEIGHT]
    return listOfNotNull(
        if (lean == null || fat == null) null else Rule(
            mapOf(Metric.WEIGHT to lean + fat, Metric.LEAN to weight - fat, Metric.FAT to weight - lean), near(weight, lean + fat, .2),
            "去脂体重 ${Metric.LEAN.text(lean)} 加体脂肪 ${Metric.FAT.text(fat)} 是 ${Metric.WEIGHT.text(lean + fat)}，不等于体重 ${Metric.WEIGHT.text(weight)}。",
        ),
        if (percent == null || fat == null) null else Rule(
            mapOf(Metric.FAT_PERCENT to fat / weight * 100, Metric.FAT to percent * weight / 100, Metric.WEIGHT to fat / percent * 100), near(percent, fat / weight * 100, .3),
            "体脂肪 ${Metric.FAT.text(fat)} 除以体重 ${Metric.WEIGHT.text(weight)} 是 ${Metric.FAT_PERCENT.text(fat / weight * 100)}%，不等于体脂率 ${Metric.FAT_PERCENT.text(percent)}%。",
        ),
        if (bmi == null || height == null) null else Rule(
            mapOf(Metric.BMI to bmiOf(weight, height), Metric.WEIGHT to weight * bmi / bmiOf(weight, height), Metric.HEIGHT to sqrt(weight / bmi) * 100), near(bmi, bmiOf(weight, height), .3),
            "照体重和身高算，BMI 该是 ${Metric.BMI.text(bmiOf(weight, height))}，读到的是 ${Metric.BMI.text(bmi)}。",
        ),
    )
}

/** InBody 的基础代谢就是照去脂体重算的，对得上能证明没读错。别的牌子算法不同，对不上不说明什么。 */
private fun BodyTest.basalFits() = near(this[Metric.BASAL] ?: -1.0, 370 + 21.6 * (this[Metric.LEAN] ?: -1.0), 3.0)

/** 纸上印的数都四舍五入过，差这么一点不算错。 */
private fun near(a: Double, b: Double, slack: Double) = abs(a - b) <= slack + 1e-6

/** 把 [metric] 改成 [value]，单子上还有哪一处对不上，说给他听。都对得上就是空的。 */
fun BodyTest.clash(metric: Metric, value: Double): String? = with(metric, value).rules().firstOrNull { !it.holds && metric in it.fixes }?.why

/** 可能读错、要他核对的数。 */
fun BodyTest.doubts(before: BodyTest? = null): List<Metric> = doubtReasons(before).flatMapTo(HashSet()) { it.metrics }.let { wrong -> Metric.entries.filter { it in wrong } }

/**
 * 哪里对不上，一处一条。单子上的数能互相验算，从中找出真正可疑的那几个。
 * [before] 是上一份，隔得不久却差得离谱，也要看一眼。
 */
fun BodyTest.doubtReasons(before: BodyTest? = null): List<Doubt> {
    val rules = rules()
    // 一条不成立时，把其中一个数换成能让它成立的值：别的本来成立的都还成立，才可能是这个数读错了
    val found = rules.filterNot { it.holds }.mapTo(ArrayList()) { broken ->
        Doubt(broken.why, broken.fixes.filter { (metric, value) ->
            val fixed = copy(values = values + (metric.id to value))
            (!basalFits() || fixed.basalFits()) && rules.zip(fixed.rules()).all { (was, now) -> !was.holds || now.holds }
        }.keys.ifEmpty { broken.fixes.keys })
    }
    // AI 说看不清哪个，就标哪个。“去脂体重”里也有“体重”，先认长的
    for (line in unsure) {
        val named = LinkedHashSet<Metric>()
        Metric.entries.sortedByDescending { it.label.length }.fold(line) { rest, metric ->
            if (metric.label in rest && this[metric] != null) named += metric
            rest.replace(metric.label, "")
        }
        if (named.isNotEmpty()) found += Doubt("AI 说看不太清：$line", named)
    }

    for (metric in Metric.entries) this[metric]?.takeIf { it !in metric.possible }?.let { found += Doubt("${metric.label}不太可能是 ${metric.text(it)}。", setOf(metric)) }
    if (before != null && daysFrom(before) in 0..60) {
        for ((metric, most) in listOf(Metric.WEIGHT to 10.0, Metric.MUSCLE to 6.0, Metric.FAT_PERCENT to 10.0)) {
            val now = this[metric] ?: continue
            val then = before[metric] ?: continue
            if (abs(now - then) > most) found += Doubt("隔得不久，${metric.label}却从 ${metric.text(then)} 变成了 ${metric.text(now)}。", setOf(metric))
        }
    }
    // 都核对过的不再问。还剩没核对的，核对过的也一起列上：说不定正是他刚改的那个打错了，只怪别的数，他永远找不着
    return found.filter { d -> d.metrics.any { it.id !in confirmed } }
}

private fun BodyTest.daysFrom(before: BodyTest) = ChronoUnit.DAYS.between(LocalDate.parse(before.date), LocalDate.parse(date))

/** 全部体测，从早到晚。 */
fun AppData.bodyTests(): List<Look> = looks.filter { it.body != null }.sortedWith(compareBy({ it.body!!.date }, { it.body!!.time }, { it.sentAt }))

private fun AppData.lookBefore(look: Look): Look? = bodyTests().takeWhile { it.id != look.id }.lastOrNull { it.body!!.date < look.body!!.date }

/** 这份以前最近的一份，用来比变化。 */
fun AppData.testBefore(look: Look): BodyTest? = lookBefore(look)?.let { before ->
    // 上一份自己还没核对的数，不能拿来怀疑这一份，也不能拿来比变化
    before.body!!.let { it.copy(values = it.values - testDoubts(before).map { m -> m.id }.toSet()) }
}

fun AppData.testDoubts(look: Look): List<Metric> = look.body?.doubts(testBefore(look)).orEmpty()

/** 同一张单子以前读过一遍：日期、时刻都一样。没印时刻的认不出来，算两份。 */
internal fun AppData.sameSheet(look: Look): Look? =
    look.body?.takeIf { it.time.isNotEmpty() }?.let { new -> looks.find { it.id != look.id && it.body?.date == new.date && it.body.time == new.time } }

/** 又读了一遍的，以新的为准，[old] 里他改过、核对过的数照旧。 */
internal fun BodyTest.keeping(old: BodyTest) = copy(values = values - old.confirmed + old.values.filterKeys { it in old.confirmed }, confirmed = old.confirmed)

/** 画曲线用。没核对的数不画，一天测了几次只画最后一次。 */
fun AppData.testPoints(metric: Metric): List<Pair<LocalDate, Double>> = bodyTests().mapNotNull { look ->
    look.body!![metric]?.takeIf { metric !in testDoubts(look) }?.let { LocalDate.parse(look.body.date) to it }
}.associate { it }.toList()

/** 体测的体重也记进体重曲线：由体测记的那些照现在的体测重排一遍，他自己称的不动。[was] 是改体测以前的数据。身高没填过就填上，核对过的才算。 */
internal fun AppData.recorded(was: AppData, old: BodyTest? = null, new: Look? = null): AppData {
    val own = weights.filterNot { it.fromTest }
    val taken = own.mapTo(HashSet()) { it.date }
    val logged = weights.mapTo(HashSet()) { it.date }
    // 体测早就有、体重记录里却没有的，是他在体重记录里删掉了，不能又冒出来
    val dropped = was.testPoints(Metric.WEIGHT).filter { (date) -> date.toString() !in logged }
    val tested = (testPoints(Metric.WEIGHT) - dropped.toSet()).map { (date, kg) -> WeightEntry(date.toString(), kg, fromTest = true) }.filterNot { it.date in taken }
    val height = new?.takeIf { Metric.HEIGHT !in testDoubts(it) }?.body?.get(Metric.HEIGHT)
    return copy(weights = (own + tested).sortedBy { it.date }, heightCm = if (height != null && (heightCm == null || heightCm == old?.get(Metric.HEIGHT))) height else heightCm)
}

private fun JsonObject.word(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()
private fun JsonObject.number(key: String) = (this[key] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }

/** 五段的数没法互相验算，只能看大小像不像人。 */
private fun plausible(id: String, value: Double): Boolean = when {
    Metric.entries.any { it.id == id } -> true
    id.endsWith("_fat_percent") -> value in 1.0..75.0
    id.endsWith("_fat") -> value in 0.0..60.0
    "arm" in id -> value in .3..9.0
    "leg" in id -> value in 1.5..20.0
    else -> value in 6.0..60.0
}

private val METRIC_IDS = Metric.entries.mapTo(HashSet()) { it.id } + Limb.entries.flatMap { listOf(it.muscle, it.fat, it.fatPercent) }

/** 不是体测单，或者连体重都没读出来，就是空的，见 [bodyProblem]。[sent] 是哪天发的，纸上没印日期、印得不对时用它。 */
fun readBodyTest(json: JsonObject, sent: String): BodyTest? {
    if ((json["is_report"] as? JsonPrimitive)?.booleanOrNull == false || json.word("seen") == "no") return null
    val rows = (json["values"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().filter { it.word("item") in METRIC_IDS && it.number("value")?.let { v -> plausible(it.word("item"), v) } == true }.distinctBy { it.word("item") }
    val values = rows.associate { it.word("item") to it.number("value")!! }
    if (Metric.WEIGHT.id !in values) return null
    val ranges = rows.mapNotNull { row ->
        val low = row.number("low") ?: return@mapNotNull null
        val high = row.number("high") ?: return@mapNotNull null
        if (low < high) row.word("item") to listOf(low, high) else null
    }.toMap()
    val printed = runCatching { LocalDate.parse(json.word("date")) }.getOrNull()?.takeIf { it <= LocalDate.parse(sent) && it.year >= 2000 }
    val unsure = (json["unsure"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.trim()?.take(120)?.ifBlank { null } }.take(3)
    return BodyTest(printed?.toString() ?: sent, json.word("time").takeIf { Regex("[0-2][0-9]:[0-5][0-9]").matches(it) }.orEmpty(), values, ranges, unsure = unsure)
}

/** 没读成时怎么说。 */
internal fun bodyProblem(json: JsonObject): String = when {
    (json["is_report"] as? JsonPrimitive)?.booleanOrNull == false -> "这张不像体测单。把整张纸拍进来，重新拍一张或选一张。"
    else -> "没读出体重，多半是没拍清。" + json.word("film").take(80).ifBlank { "把纸放平、避开反光，四个角都拍进来。" }
}

/** 新的比旧的变了多少，例如“降了 0.8%”。没变就是空的。 */
fun changeText(metric: Metric, now: Double, before: Double): String? {
    val diff = metric.text(abs(now - before))
    if (diff.toDouble() == 0.0) return null
    return "${if (now > before) "涨了" else "降了"} $diff${if (metric.unit == "%") "%" else if (metric.unit.isEmpty()) "" else " ${metric.unit}"}"
}

/** 这个数和上一份比怎么样，例如“降了 0.8%”“和上次一样”。没有上一份，或者哪边还没核对，就是空的。 */
fun AppData.testChange(look: Look, metric: Metric): String? {
    val before = lookBefore(look) ?: return null
    val now = look.body?.get(metric) ?: return null
    val then = before.body?.get(metric) ?: return null
    if (metric in testDoubts(look) || metric in testDoubts(before)) return null
    return changeText(metric, now, then) ?: SAME_AS_LAST
}

private const val SAME_AS_LAST = "和上次一样"

/** 点开先看的三个数。 */
val FIRST_METRICS = listOf(Metric.FAT_PERCENT, Metric.MUSCLE, Metric.WEIGHT)

/** 一份体测的大标题：体脂率多少，比上次变了多少。没读到、没核对，就换骨骼肌、体重来说。 */
fun AppData.testTitle(look: Look): String {
    val doubts = testDoubts(look)
    val metric = FIRST_METRICS.firstOrNull { it !in doubts && look.body?.get(it) != null } ?: return "先核对几个数字"
    val change = testChange(look, metric)?.let { if (it == SAME_AS_LAST) "，$it" else "，比上次$it" }
    return "${metric.label} ${metric.amount(look.body!![metric]!!)}" + change.orEmpty()
}

/** 这两个印的是还要加多少、减多少，负数是要减。 */
val Metric.isTarget: Boolean get() = this == Metric.MUSCLE_CONTROL || this == Metric.FAT_CONTROL

/** 给人看的数。还要减多少的写成“减 3.7”，比负号好懂。 */
fun Metric.figure(value: Double): String = if (!isTarget || value == 0.0) text(value) else (if (value < 0) "减 " else "加 ") + text(abs(value))

/** 数带上单位，例如“31.6 kg”“20.3%”。 */
fun Metric.amount(value: Double): String = figure(value) + when (unit) { "" -> ""; "%" -> "%"; else -> " $unit" }

/** 数落在横条的哪里，0 是最左，1 是最右。正常范围占中间一半，两边各一截，超出再多也停在头上。 */
fun ClosedFloatingPointRange<Double>.spot(value: Double): Float = (.25 + .5 * (value - start) / (endInclusive - start)).coerceIn(.0, 1.0).toFloat()

/** 左右两边的肌肉差过一成的手臂和腿，例如“左臂比右臂少 0.4 kg 肌肉”。差得更少的，多半是没站正、没握好。 */
fun BodyTest.lopsided(): List<String> = listOf(Limb.LEFT_ARM to Limb.RIGHT_ARM, Limb.LEFT_LEG to Limb.RIGHT_LEG).mapNotNull { (left, right) ->
    val l = values[left.muscle] ?: return@mapNotNull null
    val r = values[right.muscle] ?: return@mapNotNull null
    if (near(l, r, maxOf(l, r) * .1)) return@mapNotNull null
    val (less, more) = if (l < r) left to right else right to left
    "${less.label}比${more.label}少 ${Metric.MUSCLE.text(abs(l - r))} kg 肌肉"
}
