package app.gymlog.data

/** 动作库里选中的部位、器械和难易，没限定的是 null。 */
data class MoveFilter(val part: String? = null, val kit: String? = null, val level: String? = null) {
    fun fits(e: Catalog.Entry) = (part == null || e.part == part) && (kit == null || e.kit == kit) && (level == null || e.level == level)

    /** 另外两项不变时，哪几类器械、哪几档难易里有动作。只列这些，点了才不会是空的；已经选中的一直列着，不然看不出选了什么。 */
    fun kitsIn(entries: List<Catalog.Entry>) = Catalog.kits.filter { it == kit || copy(kit = it).findsAny(entries) }
    fun levelsIn(entries: List<Catalog.Entry>) = Catalog.levels.filter { it == level || copy(level = it).findsAny(entries) }

    /** 换一个部位。器械和难易能留就留；凑在一起没有动作时先放开器械，难易多半是一直想要的。 */
    fun toPart(new: String?, entries: List<Catalog.Entry>): MoveFilter {
        val moved = copy(part = new)
        return listOf(moved, moved.copy(kit = null), moved.copy(level = null)).find { it.findsAny(entries) } ?: MoveFilter(new)
    }

    private fun findsAny(entries: List<Catalog.Entry>) = entries.any(::fits)
}
