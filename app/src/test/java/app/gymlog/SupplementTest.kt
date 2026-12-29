package app.gymlog

import app.gymlog.data.*
import app.gymlog.system.*
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

/** 补剂：记哪天吃了什么、增删改、日历上怎么写，以及备份带不带得上。 */
class SupplementTest {
    private val wed = day("2026-12-23")
    private val thu = wed.plusDays(1)
    private fun open(dir: java.io.File) = Store(dir, { plan }, secondPlan = { secondPlan }) { builtInPlan }
    private fun folder() = Files.createTempDirectory("g").toFile()
    private fun Store.reopened() = folder().let { dir -> dir.resolve("gymlog.json").writeText(data.toBackupText()); open(dir) }

    @Test fun `旧数据没有补剂这一项_给三种现成的_别的都不动`() {
        val old = open(folder()).data
        val text = old.toBackupText().replace(Regex(",?\\s*\"(supplements|taken)\":(\\[.*?]|\\{.*?})"), "")
        assertFalse("supplements" in text || "taken" in text)
        val s = folder().let { dir -> dir.resolve("gymlog.json").writeText(text); open(dir) }
        assertNull(s.loadProblem); assertEquals(listOf("肌酸", "奶蓟草片", "复合维生素片"), s.data.supplements.map { it.name })
        assertEquals(old, s.data)
    }
    @Test fun `记上再取消_和没记过一样`() {
        val s = open(folder()); val before = s.data
        s.update { it.withTaken(wed, "creatine", true).withTaken(wed, "multivitamin", true).withTaken(thu, "creatine", true) }
        assertEquals(listOf("肌酸", "复合维生素片"), s.data.takenOn(wed).map { it.name }); assertEquals("记两遍还是一次", s.data, s.data.withTaken(wed, "creatine", true))
        assertEquals(setOf(wed, thu), s.data.takenDates("creatine")); assertEquals(setOf(wed), s.data.takenDates("multivitamin")); assertEquals(setOf(wed, thu), s.data.takenDates())
        assertEquals("重新打开还在", s.data, s.reopened().data)
        s.update { it.withTaken(wed, "creatine", false).withTaken(wed, "multivitamin", false).withTaken(thu, "creatine", false) }
        assertEquals(before, s.data)
    }
    @Test fun `补剂不算训练`() {
        val s = open(folder()); val days = s.data.totalDays(); val missed = s.data.missed(day("2026-12-26"))
        s.update { it.withTaken(day("2026-12-25"), "creatine", true) }
        assertEquals(days, s.data.totalDays()); assertEquals(missed, s.data.missed(day("2026-12-26"))); assertFalse(day("2026-12-25") in s.data.trainedDates())
    }
    @Test fun `改名以后_以前的记录还在`() {
        val s = open(folder()); s.update { it.withTaken(wed, "creatine", true).renameSupplement("creatine", " 一水肌酸 ") }
        assertEquals(listOf("一水肌酸"), s.data.takenOn(wed).map { it.name }); assertEquals(setOf(wed), s.data.takenDates("creatine"))
    }
    @Test fun `删掉一种_只删它的记录_同名再加是新的`() {
        val s = open(folder()); s.update { it.withTaken(wed, "creatine", true).withTaken(wed, "multivitamin", true).withTaken(thu, "creatine", true).withoutSupplement("creatine") }
        assertEquals(setOf(wed), s.data.takenDates()); assertEquals(listOf("复合维生素片"), s.data.takenOn(wed).map { it.name })
        s.update { it.addSupplement("肌酸") }; assertEquals(emptySet<Any>(), s.data.takenDates(s.data.supplements.last().id)); assertEquals("新加的排在最后", "肌酸", s.data.supplements.last().name)
    }
    @Test fun `加几种再删中间的_id 不会撞上`() {
        var d = AppData().addSupplement("鱼油").addSupplement("锌").addSupplement("镁"); val zinc = d.supplements.find { it.name == "锌" }!!
        d = d.withTaken(wed, zinc.id, true).withoutSupplement(zinc.id).addSupplement("钙").addSupplement("铁")
        assertEquals(d.supplements.size, d.supplements.distinctBy { it.id }.size); assertEquals("新的不能带着别人的记录", emptySet<Any>(), d.takenDates())
    }
    @Test fun `全删光以后_重新打开还是空的`() {
        val s = open(folder()); s.update { d -> d.supplements.fold(d) { acc, x -> acc.withoutSupplement(x.id) } }
        assertEquals(emptyList<Supplement>(), s.reopened().data.supplements); assertEquals(emptySet<Any>(), s.data.takenDates()); assertEquals("第一种也能加", "鱼油", s.data.addSupplement("鱼油").supplements.single().name)
    }
    @Test fun `重名不让加_改回自己的名字可以`() {
        val d = AppData().addSupplement("Zinc")
        assertTrue(d.hasSupplement(" 肌酸 ")); assertTrue(d.hasSupplement("zinc")); assertFalse(d.hasSupplement("鱼油")); assertFalse(d.hasSupplement("肌酸", except = "creatine")); assertTrue(d.hasSupplement("肌酸", except = "multivitamin"))
    }
    @Test fun `日历上每种写一个字_开头一样的写不一样的那个`() {
        fun marks(vararg names: String) = names.fold(AppData(supplements = emptyList())) { d, n -> d.addSupplement(n) }.let { d -> d.supplements.initials().values.toList() }
        assertEquals(listOf("肌", "奶", "复"), FIRST_SUPPLEMENTS.initials().values.toList())
        assertEquals(listOf("C", "D", "鱼"), marks("维生素 C", "维生素D3", "鱼油")); assertEquals(listOf("鱼", "软"), marks("鱼油", "鱼油软胶囊"))
        assertEquals("头一个字被用掉了就往后找", listOf("B", "族", "C"), marks("BCAA", "维生素 B 族", "维生素 C")); assertEquals("大小写算同一个字", listOf("B", "维", "C"), marks("bcaa", "维生素 B", "维生素 C"))
        assertEquals("换的字不能是别人的", listOf("B", "A", "C"), marks("维生素 B 族", "BCAA", "维生素 C"))
        assertEquals("连按两下完成，也只加一种", listOf("鱼"), marks("鱼油", " 鱼油 "))
        assertEquals("只有符号也不能崩", listOf("·", "肌"), marks("💊", "💊肌酸")); assertEquals(emptyList<String>(), marks())
    }
    @Test fun `备份带着补剂_恢复后一样_日期不对的拦住`() {
        val s = open(folder()); s.update { it.addSupplement("鱼油").withTaken(wed, "creatine", true).withTaken(wed, "s1", true) }
        val back = (parseImport(s.data.toBackupText(), AppData()) as Imported.Backup).data
        val other = open(folder()).apply { restore(back) }
        assertEquals(s.data.supplements, other.data.supplements); assertEquals(s.data.taken, other.data.taken)
        val broken = s.data.copy(taken = mapOf("昨天" to setOf("creatine"))).toBackupText()
        assertThrows(ImportException::class.java) { parseImport(broken, AppData()) }
    }
    @Test fun `只记了补剂_离开时也要备份`() {
        val s = open(folder()); val today = day("2026-12-26")
        s.update { it.copy(lastBackup = "2026-12-25") }; val known = s.data.kept()
        assertFalse("什么都没动过", needsBackup(s.data, today, known))
        assertTrue("休息日只记了补剂", needsBackup(s.data.withTaken(today, "creatine", true), today, known))
        assertTrue("只改了补剂列表", needsBackup(s.data.addSupplement("鱼油"), today, known))
        val reset = s.apply { reset() }.data
        assertFalse("刚清空的不能盖掉好备份", needsBackup(reset, today, null))
    }
}
