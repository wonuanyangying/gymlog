package app.gymlog

import app.gymlog.data.*
import app.gymlog.ui.editPlanIn
import java.nio.file.Files
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

/** 只改今天、补打卡、漏练提醒。 */
class TodayEditTest {
    private val tue = day("2026-12-29")
    private val planned = plan.dayOn(2)!!
    private val shrug = lift("shrug")
    private val pullUp = lift("pull-up")

    private fun Store.ids(date: LocalDate = tue) = data.effectiveDay(date, data.dayFor(date)!!).exercises.map { it.id }
    private fun Store.log(id: String, date: LocalDate = tue) = data.sessionFor(date, data.dayFor(date)!!).items.find { it.exerciseId == id }
    private fun Store.tick(id: String) = editSets(tue, data.dayFor(tue)!!, id) { it.toggle(0) }
    private val all = planned.exercises.map { it.id }
    /** 临时加的排在最后的快走前面。 */
    private fun allWith(id: String) = all.dropLast(1) + id + all.last()

    @Test fun 只在今天加动作_计划不变() {
        val dir = Files.createTempDirectory("gymlog").toFile()
        val s = newStore(dir)
        s.addForDay(tue, planned, listOf(shrug, lift("db-bench-press")))
        assertEquals("已有的不重复加", allWith("shrug"), s.ids())
        assertEquals(plan, s.data.plan)
        assertEquals("下周没有", all, s.ids(tue.plusWeeks(1)))
        assertEquals("重新打开还在", allWith("shrug"), newStore(dir).ids())
        assertEquals("只加了动作没打勾，不算练过", 6, s.data.totalDays())
    }

    @Test fun 只在今天去掉动作_打过勾的记录留着() {
        val s = newStore()
        s.tick("lat-pulldown")
        s.removeForDay(tue, planned, "lat-pulldown")
        s.removeForDay(tue, planned, "cable-pushdown")
        assertEquals(all - "lat-pulldown" - "cable-pushdown", s.ids())
        assertEquals(1, s.log("lat-pulldown")!!.doneCount)
        assertNull(s.log("cable-pushdown"))
        assertEquals(1, s.data.history("lat-pulldown").size)
        assertEquals(all, s.ids(tue.plusWeeks(1)))
    }

    @Test fun 删掉临时加的动作() {
        val s = newStore()
        s.addForDay(tue, planned, listOf(shrug, pullUp))
        s.tick("pull-up")
        s.removeForDay(tue, planned, "shrug")
        s.removeForDay(tue, planned, "pull-up")
        assertEquals(all, s.ids())
        assertFalse(s.data.sessions.single().isAdjusted)
        assertNull(s.log("shrug"))
        assertEquals("打过勾的留在记录里", 1, s.log("pull-up")!!.doneCount)
    }

    @Test fun 全部去掉也不出错() {
        val s = newStore()
        all.forEach { s.removeForDay(tue, planned, it) }
        assertTrue(s.ids().isEmpty())
        assertTrue(s.data.sessionFor(tue, planned).items.isEmpty())
    }

    @Test fun 换动作_位置不变_打过勾的不丢() {
        val s = newStore()
        s.tick("lat-pulldown")
        s.swapForDay(tue, planned, "lat-pulldown", pullUp)
        assertEquals(all.map { if (it == "lat-pulldown") "pull-up" else it }, s.ids())
        assertEquals(1, s.log("lat-pulldown")!!.doneCount)
        assertEquals("引体向上", s.log("pull-up")!!.name)
        assertEquals(all, s.ids(tue.plusWeeks(1)))
    }

    @Test fun 连续换两次_还能去掉() {
        val s = newStore()
        s.swapForDay(tue, planned, "lat-pulldown", pullUp)
        s.swapForDay(tue, planned, "pull-up", shrug)
        assertEquals(all.map { if (it == "lat-pulldown") "shrug" else it }, s.ids())
        assertEquals(setOf("lat-pulldown"), s.data.sessions.single().swaps.keys)
        s.removeForDay(tue, planned, "shrug")
        assertEquals("去掉的是这个位置，原动作不会冒出来", all - "lat-pulldown", s.ids())
    }

    @Test fun 换回原动作_原来的勾还在() {
        val s = newStore()
        s.tick("lat-pulldown")
        s.swapForDay(tue, planned, "lat-pulldown", pullUp)
        s.swapForDay(tue, planned, "pull-up", plan.exercise("lat-pulldown"))
        assertEquals(planned.exercises, s.data.effectiveDay(tue, planned).exercises)
        assertEquals(1, s.log("lat-pulldown")!!.doneCount)
        assertNull(s.log("pull-up"))
    }

    @Test fun 换回原动作就等于没改过() {
        val s = newStore()
        s.swapForDay(tue, planned, "lat-pulldown", pullUp)
        s.swapForDay(tue, planned, "pull-up", lift("lat-pulldown"))
        assertEquals("用回计划里的重量", planned.exercises, s.data.effectiveDay(tue, planned).exercises)
        assertFalse(s.data.sessions.any { it.isAdjusted })
    }

    @Test fun 今天临时改的写进计划_以后每周都这样_打过的勾还在() {
        val s = newStore()
        s.addForDay(tue, planned, listOf(shrug)); s.removeForDay(tue, planned, "one-arm-db-row"); s.swapForDay(tue, planned, "db-shoulder-press", pullUp); s.tick("shrug")
        val now = s.ids()
        s.keepForPlan(tue, planned) { s.editPlanIn(tue, it) }
        assertEquals("今天的内容不变", now, s.ids()); assertFalse("不再算临时改动", s.data.sessions.single().isAdjusted)
        assertEquals("下周也这样", now, s.ids(tue.plusWeeks(1)))
        assertEquals("打过的勾还在", 1, s.data.sessions.single().items.first { it.exerciseId == "shrug" }.doneCount)
        assertEquals("别的日子不动", plan.dayOn(4), s.data.plan.dayOn(4))
        s.undoEdit(tue); assertEquals("能撤销", plan.days, s.data.plan.days)
    }

    @Test fun 这周提前练了今天的_提醒还没练的那份() {
        val s = newStore(); val fri = tue.plusDays(3)
        assertNull(s.data.traded(fri))
        s.update { it.copy(dayChoices = mapOf(tue.plusDays(1).toString() to "fri")) }
        fun train(date: LocalDate, day: PlanDay) = s.editSets(date, day, day.exercises.first { !it.isCardio }.id) { it.setAll(true) }
        train(tue.plusDays(1), s.data.plan.dayOn(5)!!); train(tue.plusDays(2), s.data.plan.dayOn(4)!!)
        val t = s.data.traded(fri)!!; assertEquals(tue.plusDays(1), t.done); assertEquals("周三那份还没练", "wed", t.instead.id)
        assertNull("今天已经自己选过的，不再说", s.data.withMark(fri, false).copy(dayChoices = mapOf(fri.toString() to "wed")).traded(fri))
        assertNull("下周不提上周的", s.data.traded(fri.plusWeeks(1)))
    }

    @Test fun 临时加的排在快走前面_不走快走也会接着提示做它() {
        val s = newStore()
        val run = lift("shrug").copy(id = "run", name = "跑步", type = Exercise.CARDIO)
        s.addForDay(tue, planned, listOf(run, shrug))
        assertEquals("cardio-tue", all.last())
        assertEquals("加的有氧还是放最后", all.dropLast(1) + listOf("shrug", "cardio-tue", "run"), s.ids())
        s.removeForDay(tue, planned, "cardio-tue")
        assertEquals(all.dropLast(1) + listOf("shrug", "run"), s.ids())
    }

    @Test fun 换成当天已有的动作不生效() {
        val s = newStore()
        s.swapForDay(tue, planned, "lat-pulldown", lift("db-bench-press"))
        assertEquals(all, s.ids())
        s.addForDay(tue, planned, listOf(shrug))
        s.swapForDay(tue, planned, "lat-pulldown", shrug)
        assertEquals("临时加的也算已有", allWith("shrug"), s.ids())
    }

    @Test fun 换掉临时加的动作() {
        val s = newStore()
        s.addForDay(tue, planned, listOf(shrug))
        s.swapForDay(tue, planned, "shrug", pullUp)
        assertEquals(allWith("pull-up"), s.ids())
        assertTrue(s.data.sessions.single().swaps.isEmpty())
    }

    @Test fun 去掉再加回来只有一个() {
        val s = newStore()
        s.removeForDay(tue, planned, "lat-pulldown")
        s.addForDay(tue, planned, listOf(lift("lat-pulldown")))
        assertEquals(1, s.ids().count { it == "lat-pulldown" })
    }

    @Test fun 今天临时加过的动作又加进计划只有一个() {
        val s = newStore()
        s.addForDay(tue, planned, listOf(shrug))
        s.editPlan(tue) { p -> p.editDay(2) { it.plus(listOf(shrug)) } }
        assertEquals(1, s.ids().count { it == "shrug" })
    }

    @Test fun 恢复成计划_打过勾的不丢() {
        val s = newStore()
        s.addForDay(tue, planned, listOf(shrug, lift("crunch")))
        s.tick("shrug")
        s.removeForDay(tue, planned, "cable-pushdown")
        s.swapForDay(tue, planned, "lat-pulldown", pullUp)
        s.resetDay(tue, planned)
        assertEquals(planned, s.data.effectiveDay(tue, planned))
        assertEquals(all + "shrug", s.data.sessionFor(tue, planned).items.map { it.exerciseId })
        assertFalse(s.data.sessions.single().isAdjusted)
    }

    @Test fun 没打过勾时恢复_不留空记录() {
        val s = newStore()
        s.addForDay(tue, planned, listOf(shrug))
        s.resetDay(tue, planned)
        assertTrue(s.data.sessions.isEmpty())
        s.resetDay(tue, planned)
        assertTrue("没改过也能点", s.data.sessions.isEmpty())
    }

    @Test fun 编辑计划后今天打过勾的留着() {
        val s = newStore()
        s.tick("lat-pulldown")
        s.editPlan(tue) { p -> p.editDay(2) { d -> d.minus("lat-pulldown").edit("db-bench-press") { it.copy(sets = 5) } } }
        assertEquals(1, s.log("lat-pulldown")!!.doneCount)
        assertEquals(5, s.log("db-bench-press")!!.sets.size)
    }

    // ---------- 过去的日子 ----------

    @Test fun 计划改掉以后_过去打过卡的日子仍能看到() {
        val s = newStore()
        s.complete(tue, "db-bench-press", 10.0, 12)
        val wed = tue.plusDays(1)
        s.editPlan(wed) { it.withoutDay(2) }
        assertNull("以后的周二休息", s.data.dayFor(tue.plusWeeks(1)))
        val past = s.data.dayFor(tue)!!
        assertEquals("上肢 A", past.title)
        assertEquals(listOf("db-bench-press"), s.data.sessionFor(tue, past).items.map { it.exerciseId })
        s.editSets(tue, past, "db-bench-press") { it.withReps(0, 9, false) }
        assertEquals("还能改", 9, s.log("db-bench-press")!!.sets[0].reps)
    }

    @Test fun 换了整份计划_过去的记录还在() {
        val s = newStore()
        s.complete(tue, "db-bench-press", 10.0, 12)
        s.usePlan(Plan(days = listOf(PlanDay("tue", 2, "新的", exercises = listOf(shrug)))), tue.plusDays(1))
        assertTrue(s.log("db-bench-press")!!.isDone)
        assertEquals(plan, s.data.previousPlan)
    }

    @Test fun 补打卡() {
        val s = newStore()
        val today = tue.plusDays(2)
        s.complete(tue, "db-bench-press", 12.0, 8)
        assertEquals(7, s.data.totalDays())
        assertEquals(setOf(tue), s.data.trainedDates())
        assertEquals("补的记录按日期排好", listOf("2026-12-29"), s.data.history("db-bench-press", before = today).map { it.first })
        val sat = day("2026-12-26")
        assertNull(s.data.dayFor(sat))
        s.update { it.copy(dayChoices = it.dayChoices + (sat.toString() to "tue")) }
        s.complete(sat, "db-bench-press", 10.0, 8)
        assertEquals("休息日选了内容也能补", listOf("2026-12-26", "2026-12-29"), s.data.sessions.map { it.date })
    }

    // ---------- 漏练提醒 ----------

    private fun missedAfter(last: String, today: String) = newStore().apply { complete(day(last), data.dayFor(day(last))!!.exercises.first().id) }.data.missed(day(today))

    @Test fun 漏练提醒() {
        assertNull("从没练过", AppData(plan = plan).missed(tue))
        assertNull("今天已练", missedAfter("2026-12-29", "2026-12-29"))
        assertNull("昨天刚练", missedAfter("2026-12-29", "2026-12-30"))
        assertEquals("漏了周三，能直接补周三的", Missed(1, tue, day("2026-12-30"), plan.dayOn(3)!!), missedAfter("2026-12-29", "2026-12-31"))
        assertNull("只隔了周末", missedAfter("2027-01-01", "2027-01-03"))
        assertNull("周一可练可不练", missedAfter("2027-01-01", "2027-01-05"))
        assertEquals("漏了周二，连周末一起数", Missed(4, day("2027-01-01"), day("2027-01-05"), plan.dayOn(2)!!), missedAfter("2027-01-01", "2027-01-06"))
    }

    @Test fun 漏练只看今天以前() {
        val s = newStore()
        s.complete(tue, "db-bench-press")
        assertNull("把手机日期调回去", s.data.missed(tue.minusDays(3)))
        assertNull("计划全是休息", s.data.copy(plan = Plan()).missed(tue.plusDays(9)))
    }
}
