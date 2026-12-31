package app.gymlog.data

import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 练了哪里：只照打了勾的组数算，不看计划里排了什么。全部是纯函数，不碰界面和文件。 */

/** 一个动作练哪几块肌肉：[main] 主要的，[side] 顺带的。[sure] 为假是猜的，可能不准。 */
class Trained(val main: Set<String>, val side: Set<String>, val sure: Boolean = true)

/**
 * 每个动作练哪几块肌肉，由 tools/body3d 生成，和 3D 示范里亮的是同一份，只少了绷着、搭把手的。
 * [groups] 的次序就是人体模型里的编号；[moves] 是动作 id 对应的两组肌肉，前一组是主要的，后一组是顺带的。
 */
@Serializable
class Muscles(val groups: List<String>, val moves: Map<String, List<Set<String>>>) {
    /** 动作库里没有的，先从 AI 写的说明里认，再看名字像哪个动作。都认不出来返回 null。 */
    fun of(id: String, name: String, guide: () -> Guide?): Trained? =
        known(libraryMove(id, name)?.id) ?: guide()?.let(::fromGuide) ?: known(likeMove(name), sure = false)

    private fun known(id: String?, sure: Boolean = true) = moves[id]?.let { (main, side) -> Trained(main, side, sure) }

    private fun fromGuide(guide: Guide): Trained? {
        val named = chunksOf(guide.primary).map(::readChunk)
        val main = named.flatten().toSet().ifEmpty { return null }
        // 不是专门练肚子的动作，肚子只是绷着；写了“稳住”“支撑”的也一样，都不算练到
        val steady = if (main.any(CORE::contains)) emptySet() else CORE
        val side = chunksOf(guide.secondary).filterNot(STEADY::containsMatchIn).flatMap(::readChunk).toSet()
        return Trained(main, side - main - steady, sure = named.none { it.isEmpty() })
    }

    companion object { fun read(json: String): Muscles = Json.decodeFromString(serializer(), json) }
}

/** 给人看的部位，叫法和动作说明里的一样。[small] 是不用专门去练的小地方：练到了才写，没练到不提，不然每周都像有事没做。 */
enum class BodyPart(val label: String, val small: Boolean, vararg val muscles: String) {
    CHEST("胸", false, "chest"),
    BACK("背", false, "lats", "midBack"),
    SHOULDER("肩", false, "frontDelt", "sideDelt", "rearDelt"),
    BICEPS("大臂前侧", false, "biceps"),
    TRICEPS("大臂后侧", false, "triceps"),
    ABS("腹", false, "abs", "obliques"),
    GLUTES("臀", false, "glutes"),
    QUADS("大腿前侧", false, "quads"),
    HAMS("大腿后侧", false, "hams"),
    CALVES("小腿", false, "calves", "shins"),
    TRAPS("脖子到肩膀", true, "traps"),
    FOREARM("小臂", true, "forearm"),
    LOW_BACK("腰", true, "lowBack"),
    ADDUCTORS("大腿内侧", true, "adductors"),
}

/** 一段日子里练了哪里。 */
class Worked internal constructor(
    private val did: List<Did>,
    /** 练了几天，只打了卡的也算；一共做了几组，和小结里的一样，不含有氧。 */
    val days: Int, val sets: Int,
    /** 没算进来的几类：有氧练的是心肺，拉伸、滚泡沫轴和热身是活动开、放松。 */
    val aside: Set<String>, val cardioMinutes: Int,
    /** 认不出练哪里的动作，和练哪里是猜的动作。 */
    val unknown: List<String>, val guessed: List<String>,
    /** 只打了卡、没记动作的日子。 */
    val blank: List<LocalDate>,
) {
    internal class Did(val main: Set<String>, val side: Set<String>, val sets: Int)

    /** 专门练到的部位和组数，组数多的在前。 */
    val main: List<Pair<BodyPart, Int>> =
        BodyPart.entries.map { part -> part to did.filter { it.main.any(part.muscles::contains) }.sumOf { it.sets } }.filter { it.second > 0 }.sortedByDescending { it.second }

    /** 只是帮着用了力，没有专门练的。 */
    val side: List<BodyPart> = BodyPart.entries.filter { part -> main.none { it.first == part } && did.any { it.side.any(part.muscles::contains) } }

    internal fun assistingSets(part: BodyPart) = did.filter { it.side.any(part.muscles::contains) }.sumOf { it.sets }

    /** 没练到的。 */
    val none: List<BodyPart> = BodyPart.entries.filter { part -> !part.small && part !in side && main.none { it.first == part } }

    /** 有动作认不出、是猜的，或者有日子没记动作时，上面的“没练到”就说不准。 */
    val unsure: Boolean get() = unknown.isNotEmpty() || guessed.isNotEmpty() || blank.isNotEmpty()

    /** 人体模型上每块肌肉多亮：1 专门练的，0.5 顺带的，0 没练。前一半是左半身，后一半是右半身；单边的动作两边都要做，所以左右一样。 */
    fun lit(groups: List<String>): FloatArray {
        val half = groups.map { g -> if (did.any { g in it.main }) 1f else if (did.any { g in it.side }) 0.5f else 0f }
        return (half + half).toFloatArray()
    }
}

/** 从 [from] 到 [to]（都含）练了哪里。 */
fun AppData.worked(from: LocalDate, to: LocalDate, muscles: Muscles): Worked {
    val dates = from.toString()..to.toString()
    val logs = sessions.filter { it.date in dates }.flatMap { it.items }.filter { it.doneCount > 0 }
    val (aside, lifts) = logs.map { it to asideKind(it) }.partition { it.second != null }
    val found = lifts.map { (log, _) -> log to muscles.of(log.exerciseId, log.name) { ownGuide(log.exerciseId) } }
    return Worked(
        found.mapNotNull { (log, on) -> on?.let { Worked.Did(it.main, it.side, log.doneCount) } },
        trainedDates().count { it in from..to }, logs.filter { !it.isCardio }.sumOf { it.doneCount },
        aside.mapNotNull { it.second }.toSet(), aside.sumOf { (log, _) -> if (log.isCardio) log.minutes ?: 0 else 0 },
        found.filter { it.second == null }.map { it.first.name }.distinct(), found.filter { it.second?.sure == false }.map { it.first.name }.distinct(),
        marks.filter { it in dates }.map(LocalDate::parse).filterNot(::hasRecord).sorted(),
    )
}

// ---------- 是哪个动作 ----------

/** 是动作库里的哪一个。自己起名字加的编号对不上，所以名字、别的叫法都要看。 */
private fun libraryMove(id: String, name: String): Guide? = ExerciseLibrary.find(id, name) ?: catalogName(name)?.let { ExerciseLibrary.find("", it) }

/** 热身动作里真要用力的，当正式动作做时算练到。 */
private val HARD_WARM_UPS = setOf("handle-push-up", "ball-squat", "prone-y-raise")

/** 括号里的“感受大腿拉伸”“肩膀放松”是在说怎么做；整个括号就是“拉伸”“放松”的，才是在拉伸。 */
private val HOW = Regex("[（(](?!(?:静态|动态)?(?:拉伸|放松)[）)])[^）)]*[）)]?")

/** 自己起的名字里有这些话，就是在活动、放松，不是在练。 */
private val NOT_LIFTS = Regex("热身(?![组后完])|激活|绕环|环绕|[绕压开转]肩(?!部?推|上推)|过肩$|^滚(?!.*轮)|按摩|筋膜枪|压腿|扩胸运动|腹式呼吸|(?<!登山)跑$|爬台阶")

/** 有氧、拉伸这些不算练部位的，返回是哪一类；练部位的返回 null。 */
internal fun AppData.asideKind(log: ExerciseLog): String? {
    val known = libraryMove(log.exerciseId, log.name)
    val part = (known ?: ownGuide(log.exerciseId))?.part
    val name = log.name.replace(HOW, "")
    return when {
        log.isCardio || part == "有氧" -> "有氧"
        "泡沫轴" in log.name -> "滚泡沫轴"
        part == "拉伸" || "拉伸" in name || "放松" in name -> "拉伸"
        part == "热身" && known?.id !in HARD_WARM_UPS || part == null && NOT_LIFTS.containsMatchIn(name) -> "热身动作"
        else -> null
    }
}

/** 动作库里没有的动作，AI 写的说明在计划里，或者在那天临时加的里面。 */
private fun AppData.ownGuide(id: String): Guide? =
    (listOfNotNull(plan, previousPlan, beforeEdit).flatMap { it.days }.flatMap { it.exercises } + sessions.flatMap { it.extra + it.swaps.values }).find { it.id == id && it.guide != null }?.guide

/**
 * 动作库里没有、又没写说明的，例如文字计划里只写了“深蹲”“肩推”：看名字像哪个动作，练的就是那几块。
 * 从上往下对，先对上的算，所以写明了身体哪一段的（“腿部弯举”“上斜推举”）要排在只说怎么动的（“弯举”“推举”）前面。
 */
private val LIKE = listOf(
    "(?:腿(?:部|后侧?)?|股二头肌?|腘绳肌?)弯举|勾腿" to "leg-curl", "后踢腿|后蹬腿" to "cable-kickback", "(?:空中|仰卧)蹬腿" to "crunch", "腿屈伸|腿伸展|踢腿机" to "leg-extension",
    "(?<!肩|肩部|肩关节)外展|蚌式|侧走|侧卧抬腿" to "hip-abduction", "(?<!胛|胛骨)内收|夹腿" to "hip-adduction", "提踵|小腿" to "calf-raise",
    "臀推|臀桥|臀冲|挺髋|髋推|臀举" to "hip-thrust", "相扑硬拉|相扑深蹲" to "sumo-deadlift", "硬拉|早安|髋屈伸|壶铃.*摆" to "romanian-deadlift", "火箭推" to "db-thruster",
    "靠墙静蹲|蹬腿" to "seated-leg-press", "腿举|倒蹬|腿部?推" to "leg-press", "蹲|弓步|箭步|台阶" to "barbell-squat", "挺身|背.*伸展|背起|背屈伸" to "back-extension",
    "侧平板|侧支撑|体侧屈|转体|伐木" to "russian-twist", "卷腹|仰卧起坐|两头起|举腿|提膝|平板支撑|空心支撑|登山(?!机)|摸肩|健腹轮|死虫|腹|核心" to "crunch",
    "耸肩" to "shrug", "腕弯举|卷腕|握力" to "wrist-curl", "掌心朝下" to "reverse-curl", "弯举|二头" to "db-curl",
    "双杠" to "dips", "窄.*推|钻石" to "close-grip-bench-press", "三头|臂屈伸" to "skull-crusher", "仰卧上拉" to "db-pullover", "直臂下" to "straight-arm-pulldown", "下压" to "cable-pushdown", "引体|下拉" to "lat-pulldown",
    "反[向式]?飞鸟|俯身.*飞鸟|(?<!颈)后(?:肩|三角)|反向蝴蝶|后束|面拉|(?<!髋)外旋|拉开" to "reverse-fly", "直立划船" to "upright-row", "划船" to "machine-row",
    "侧平举|侧飞鸟|肩部?飞鸟|中束|肩(?:部|关节)?外展" to "lateral-raise", "前平举|前束" to "front-raise",
    "(?:[上下]斜|平板|[仰平]卧|胸(?!前)).*推举" to "barbell-bench-press", "推举|推肩|肩推|肩上推" to "db-shoulder-press", "卧推|推胸|胸推|俯卧撑" to "barbell-bench-press", "夹胸|飞鸟|蝴蝶机|胸(?!椎)" to "db-fly",
    "臀" to "hip-abduction", "肩(?!胛)" to "db-shoulder-press", "(?<!后)背(?![后包])" to "machine-row",
).map { (words, id) -> Regex(words) to id }

/** 先看括号外面，认不出再连括号里的一起看：“坐姿划船（拉到腹部）”练的是背。 */
internal fun likeMove(name: String): String? = listOf(name.replace(BRACKETS, ""), name).firstNotNullOfOrNull { n -> LIKE.find { it.first.containsMatchIn(n) }?.second }

// ---------- 从说明里认肌肉 ----------

private val CORE = setOf("abs", "obliques")
private val STEADY = Regex("稳|支撑|撑住")

/** 说明里的叫法对应哪几块肌肉。 */
private val MUSCLE_WORDS = listOf(
    "前束|前肩" to "frontDelt", "[中侧]肩|^(?!.*(?:斜方|胸)).*中束" to "sideDelt", "后束|后肩|肩袖" to "rearDelt", "三角肌(?!.*[前中后]束)|^肩(?!胛|.*束)" to "frontDelt sideDelt rearDelt",
    "胸(?!锁|椎)" to "chest", "(?<!股)二头|肱肌|[大上手]臂前" to "biceps", "(?<!小腿)三头|[大上手]臂后" to "triceps", "前臂|小臂|肱桡" to "forearm", "^[手大]臂(?![前后])" to "biceps triceps",
    "菱形|上背|中背|斜方肌[中下]|[中下]斜方" to "midBack", "(?<![中下])斜方肌(?![中下])|^脖子" to "traps", "背阔" to "lats", "竖脊|下背|^腰" to "lowBack", "^背(?!阔)|^后背" to "lats midBack",
    "腹.*斜|侧腹" to "obliques", "(?<!侧)腹(?!股沟|.*斜)|肚子|核心" to "abs", "臀|屁股" to "glutes",
    "四头|股直|股[内外]侧|(?<!小)腿前" to "quads", "腘绳|股二头|股后|半[腱膜]|(?<!小)腿后" to "hams", "内收|大腿内" to "adductors", "^大?腿(?![前后内])" to "quads hams",
    "小腿前|胫骨" to "shins", "小腿(?!前)|腓肠|比目鱼|跟腱" to "calves",
).map { (words, muscles) -> Regex(words) to muscles.split(" ") }

/** 按顿号、逗号分开，括号里的不拆。 */
private val CHUNK = Regex("(?:[^、，,；;。/+（(]|[（(][^）)]*[）)]?)+")
private val BRACKETS = Regex("[（(]([^）)]*)[）)]?")
private val AND = Regex("和|以及|与")
/** 只说了个大概的叫法，和写得很准的肌肉名。 */
private val VAGUE = Regex("手臂|[大上]臂|大?腿部?|肩[部膀]?|后?背部?|腹部?|三角肌|斜方肌")
private val EXACT = Regex(".*(?:肌群?|束)")
private fun chunksOf(text: String): List<String> = CHUNK.findAll(text).map { it.value }.toList()

/**
 * 一小段是哪几块，例如“肱三头肌（大臂后侧）”。括号里多半是解释，外面认得出来就不看里面；
 * 外面只说了个大概、里面一个个写着肌肉名的，信里面的，例如“腿部（股四头肌、臀大肌）”“三角肌（后束）”。
 */
private fun readChunk(chunk: String): List<String> {
    fun find(words: String) = words.split(AND).flatMap { word -> MUSCLE_WORDS.filter { it.first.containsMatchIn(word.trim()) }.flatMap { it.second } }
    val outside = chunk.replace(BRACKETS, "").trim()
    val inside = BRACKETS.find(chunk)?.groupValues?.get(1).orEmpty()
    val names = inside.split(Regex("[、，,]|和|以及|与")).map { it.trim() }
    val exact = if (VAGUE.matches(outside) && names.all(EXACT::matches)) names.flatMap { find(if (it.endsWith("束") && "肌" !in it) outside + it else it) } else emptyList()
    return exact.ifEmpty { find(outside) }.ifEmpty { find(inside) }
}

/** 从“肱三头肌（大臂后侧）、前臂”这样的一句里认出是哪几块肌肉。 */
internal fun musclesIn(text: String): Set<String> = chunksOf(text).flatMap(::readChunk).toSet()

// ---------- 正在看哪一天、哪一周 ----------

/**
 * “练了哪里”停在哪儿。[at] 是停在哪天，看一周时就是它在的那周；空着是最近的。
 * [recorded] 是记过动作的日子，从早到晚：一天一天看时，只在它们和今天之间跳，不停在空白的休息日上。
 */
class WorkedSpan(private val recorded: List<LocalDate>, private val today: LocalDate, val weekly: Boolean, private val at: LocalDate?) {
    private val days = (recorded + today).distinct()
    private val day = at?.takeIf { it in days } ?: recorded.lastOrNull() ?: today
    private val week = (at ?: today).monday()

    val from: LocalDate = if (weekly) week else day
    val to: LocalDate = if (weekly) week.plusDays(6) else day
    val current: Boolean = today in from..to
    val lastWeek: Boolean = weekly && week == today.monday().minusWeeks(1)

    /** 往前翻、往后翻到哪天，到头了是空的。 */
    val before: LocalDate? = if (weekly) week.minusWeeks(1).takeIf { recorded.isNotEmpty() && week > recorded.first().monday() } else days.lastOrNull { it < day }
    val after: LocalDate? = if (weekly) week.plusWeeks(1).takeIf { it <= today } else days.firstOrNull { it > day }

    /** 从一周换成看一天时停在哪天：那周最后练的一天。看着这周换过去的、那周没练的都空着，跟着最近练的那天走，练完再看就是今天。 */
    fun inDays(): LocalDate? = if (current) null else recorded.lastOrNull { it.monday() == week }
}

/** 记过动作的日子，从早到晚。手机日期改过、记到以后去的不算。 */
fun AppData.recordedDates(today: LocalDate): List<LocalDate> =
    sessions.filter { it.hasDone }.map { LocalDate.parse(it.date) }.filter { it <= today }.distinct().sorted()
