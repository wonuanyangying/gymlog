package app.gymlog.data

/** 编辑计划用的操作。全部是纯函数：给一份计划，返回改好的计划。 */

val DAY_IDS = listOf("sun", "mon", "tue", "wed", "thu", "fri", "sat")

/** 界面上一周的顺序：周一到周日。 */
val WEEK_ORDER = listOf(1, 2, 3, 4, 5, 6, 0)

fun Plan.dayOn(weekday: Int): PlanDay? = days.find { it.weekday == weekday }

private fun Plan.withDays(days: List<PlanDay>): Plan {
    val sorted = days.sortedBy { WEEK_ORDER.indexOf(it.weekday) }
    return copy(days = sorted, restDays = WEEK_ORDER.filter { w -> sorted.none { it.weekday == w } })
}

/** 放进这一天的内容；这天原来有安排就替换掉。 */
fun Plan.withDay(day: PlanDay): Plan = withDays(days.filter { it.weekday != day.weekday } + day.copy(id = DAY_IDS[day.weekday]))

/** 把这天改成休息。 */
fun Plan.withoutDay(weekday: Int): Plan = withDays(days.filter { it.weekday != weekday })

/** 新开一个训练日，带默认热身，动作由用户自己挑。 */
fun Plan.newDay(weekday: Int): Plan = withDay(PlanDay(DAY_IDS[weekday], weekday, NEW_DAY, warmUp = days.firstOrNull { it.warmUp.isNotEmpty() }?.warmUp ?: Catalog.warmUpFor(null)))

private const val NEW_DAY = "训练"

/** 刚新开、名字和动作都还没填的一天。 */
fun PlanDay.isBlank() = exercises.isEmpty() && (title.isBlank() || title == NEW_DAY)

/** 把一天的内容复制到另一天。 */
fun Plan.copyDay(from: Int, to: Int): Plan = dayOn(from)?.let { withDay(it.copy(weekday = to)) } ?: this

/** 两天对调；其中一天是休息，就等于把内容挪过去。 */
fun Plan.swapDays(a: Int, b: Int): Plan {
    if (a == b) return this
    val first = dayOn(a)
    val second = dayOn(b)
    val rest = days.filter { it.weekday != a && it.weekday != b }
    return withDays(rest + listOfNotNull(first?.copy(weekday = b, id = DAY_IDS[b]), second?.copy(weekday = a, id = DAY_IDS[a])))
}

fun Plan.editDay(weekday: Int, change: (PlanDay) -> PlanDay): Plan = dayOn(weekday)?.let { withDay(change(it)) } ?: this

/** 加几个动作，已经有的不重复加；力量动作排在有氧前面。 */
fun PlanDay.plus(added: List<Exercise>): PlanDay {
    val new = added.distinctBy { it.id }.filter { a -> exercises.none { it.id == a.id } }
    val (cardio, strength) = new.partition { it.isCardio }
    val firstCardio = exercises.indexOfFirst { it.isCardio }.let { if (it < 0) exercises.size else it }
    return copy(exercises = exercises.take(firstCardio) + strength + exercises.drop(firstCardio) + cardio)
}

fun PlanDay.minus(exerciseId: String): PlanDay = copy(exercises = exercises.filter { it.id != exerciseId })

fun PlanDay.replace(exerciseId: String, other: Exercise): PlanDay =
    if (exercises.any { it.id == other.id && it.id != exerciseId }) this else copy(exercises = exercises.map { if (it.id == exerciseId) other else it })

fun PlanDay.edit(exerciseId: String, change: (Exercise) -> Exercise): PlanDay = copy(exercises = exercises.map { if (it.id == exerciseId) change(it) else it })

/** 往前或往后挪一位。 */
fun PlanDay.move(exerciseId: String, by: Int): PlanDay {
    val from = exercises.indexOfFirst { it.id == exerciseId }
    val to = from + by
    if (from < 0 || to !in exercises.indices) return this
    return copy(exercises = exercises.toMutableList().apply { add(to, removeAt(from)) })
}

/** 超过最多能练的时长就返回多出几分钟；比平时短很多就返回负数，空了几分钟；差不多返回 0。 */
fun PlanDay.offBy(): Int {
    if (optional || exercises.none { !it.isCardio }) return 0
    val minutes = estimatedMinutes()
    return when {
        minutes > MAX_MINUTES -> minutes - MAX_MINUTES
        minutes < SESSION_MINUTES - 12 -> minutes - SESSION_MINUTES
        else -> 0
    }
}
