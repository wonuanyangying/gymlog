package app.gymlog.data

import java.time.LocalDate

/** 补剂：只记哪天吃了哪几种，不记吃多少，也不算训练。全部是纯函数。 */

/** 第一次用时先放好这几种，之后以手机里的数据为准。 */
val FIRST_SUPPLEMENTS = listOf(Supplement("creatine", "肌酸"), Supplement("milk-thistle", "奶蓟草片"), Supplement("multivitamin", "复合维生素片"))

const val MAX_SUPPLEMENT_NAME = 16

/** 这天吃了哪几种，顺序和补剂列表一致。 */
fun AppData.takenOn(date: LocalDate): List<Supplement> = taken[date.toString()].orEmpty().let { ids -> supplements.filter { it.id in ids } }

/** 吃过这一种的日子；不给 id 就是吃过任何一种的日子。 */
fun AppData.takenDates(id: String? = null): Set<LocalDate> =
    taken.filterValues { ids -> if (id == null) supplements.any { it.id in ids } else id in ids }.keys.map(LocalDate::parse).toSet()

fun AppData.withTaken(date: LocalDate, id: String, on: Boolean): AppData {
    val ids = taken[date.toString()].orEmpty().let { if (on) it + id else it - id }
    return copy(taken = if (ids.isEmpty()) taken - date.toString() else taken + (date.toString() to ids))
}

/** 名字能不能用。except 是正在改名的那一种，和自己同名不算重复。 */
fun AppData.hasSupplement(name: String, except: String? = null): Boolean = supplements.any { it.id != except && it.name.equals(name.trim(), ignoreCase = true) }

/** 加一种，同名的不会加第二份（键盘上的“完成”可能连按两下）。id 和名字无关，改名才不会丢记录；删掉的那种记录也删了，所以它的 id 能重新用。 */
fun AppData.addSupplement(name: String): AppData {
    if (hasSupplement(name)) return this
    val id = generateSequence(1) { it + 1 }.map { "s$it" }.first { new -> supplements.none { it.id == new } }
    return copy(supplements = supplements + Supplement(id, name.trim()))
}

fun AppData.renameSupplement(id: String, name: String): AppData = copy(supplements = supplements.map { if (it.id == id) it.copy(name = name.trim()) else it })

/** 删掉一种，它的记录也一起删。 */
fun AppData.withoutSupplement(id: String): AppData =
    copy(supplements = supplements.filter { it.id != id }, taken = taken.mapValues { it.value - id }.filterValues { it.isNotEmpty() })

/**
 * 日历格子里代表每种补剂的一个字：一般是头一个字。几种开头一样的，用第一个不一样的字，例如“维生素 C”“维生素 D”写成 C 和 D。
 * 几种凑巧还是同一个字的，排在后面的换一个，换的字也不能是别人的，例如“BCAA”“维生素 B 族”“维生素 C”写成 B、族、C。
 */
fun List<Supplement>.initials(): Map<String, String> {
    val names = associate { it.id to it.name.filter(Char::isLetterOrDigit).uppercase().ifEmpty { "·" } }
    // 每种能用的字，最合适的在前
    val letters = names.mapValues { (id, name) -> name.drop(names.filterKeys { it != id }.values.maxOfOrNull { it.commonPrefixWith(name).length } ?: 0) + name }
    val firsts = letters.values.map { it.first() }
    val used = mutableSetOf<Char>()
    return letters.mapValues { (_, own) ->
        val letter = own.first().takeIf { it !in used } ?: own.firstOrNull { it !in used && it !in firsts } ?: own.first()
        used += letter
        letter.toString()
    }
}
