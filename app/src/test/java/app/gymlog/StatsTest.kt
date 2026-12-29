package app.gymlog

import app.gymlog.data.*
import org.junit.Assert.*
import org.junit.Test

/** 总重量、最好成绩、破纪录、小结，以及按秒坚持的动作。 */
class StatsTest {
    private val tue = day("2026-12-29")
    private val next = tue.plusWeeks(1)

    private fun log(vararg sets: SetLog, weightType: String = "total", perSide: Boolean = false, hold: Boolean = false, type: String = "strength") =
        ExerciseLog("x", "动作", type, weightType, perSide, hold, sets = sets.toList())
    private fun done(weight: Double?, reps: Int) = SetLog(weight, reps, true)

    @Test fun 总重量() {
        assertEquals("没打勾的不算", 300.0, log(done(30.0, 10), SetLog(30.0, 10)).volume(), 0.0)
        assertEquals("每只哑铃算两只", 200.0, log(done(10.0, 10), weightType = "perHand").volume(), 0.0)
        assertEquals("左右分开算两侧", 200.0, log(done(10.0, 10), perSide = true).volume(), 0.0)
        assertEquals("单手拿一只，左右各做一遍", 200.0, log(done(10.0, 10), weightType = "perHand", perSide = true).volume(), 0.0)
        assertEquals("自重", 0.0, log(done(null, 10), weightType = "bodyweight").volume(), 0.0)
        assertEquals("按秒坚持的不算", 0.0, log(done(10.0, 30), hold = true).volume(), 0.0)
        assertEquals(0.0, log(done(null, 0), type = "cardio").volume(), 0.0)
        assertEquals(0.0, log().volume(), 0.0)
    }

    @Test fun 最好的一组先比重量再比次数() {
        assertEquals(done(12.0, 8), log(done(10.0, 15), done(12.0, 7), done(12.0, 8), SetLog(20.0, 8)).bestSet())
        assertNull(log(SetLog(10.0, 8)).bestSet())
        val s = newStore()
        assertNull(s.data.best("db-bench-press"))
        s.complete(tue, "db-bench-press", 12.0, 8)
        s.complete(next, "db-bench-press", 10.0, 15)
        assertEquals("2026-12-29", s.data.best("db-bench-press")!!.date)
        assertNull("只看这天以前", s.data.best("db-bench-press", before = tue))
    }

    @Test fun 破纪录() {
        val s = newStore()
        fun record(date: java.time.LocalDate) = s.data.isRecord(date, s.data.sessionFor(date, s.data.dayFor(date)!!).items.first { it.exerciseId == "db-bench-press" })
        s.complete(tue, "db-bench-press", 10.0, 10)
        assertFalse("第一次不算", record(tue))
        s.complete(next, "db-bench-press", 10.0, 10)
        assertFalse("一样不算", record(next))
        s.complete(next, "db-bench-press", 10.0, 11)
        assertTrue("次数多了", record(next))
        s.complete(next, "db-bench-press", 12.0, 5)
        assertTrue("重量大了", record(next))
        s.complete(next, "db-bench-press", 8.0, 20)
        assertFalse("重量小了，次数再多也不算", record(next))
        assertFalse("还没打勾", s.data.isRecord(next, log(SetLog(99.0, 9))))
        assertFalse("有氧没有纪录", s.data.isRecord(next, log(done(null, 0), type = "cardio")))
    }

    @Test fun 当天小结() {
        val s = newStore()
        assertEquals(DaySummary(0, 0, 0.0, 0, emptyList()), s.data.summary(tue, 0))
        s.complete(tue, "db-bench-press", 10.0, 10)
        s.complete(next, "db-bench-press", 12.0, 10)
        s.complete(next, "cardio-tue")
        s.editSets(next, s.data.dayFor(next)!!, "lat-pulldown") { it.toggle(0).withReps(0, 10, false).withWeight(0, 35.0, false) }
        s.update { it.copy(durations = mapOf(next.toString() to 3000L)) }
        assertEquals("没做满的动作不算做完，组数和重量照算", DaySummary(2, 4, 720.0 + 350.0, 3000, listOf("哑铃卧推")), s.data.summary(next, 0))
    }

    @Test fun 历史里的一行() {
        assertEquals("每只 10 kg × 12、10 次", log(done(10.0, 12), done(10.0, 10), SetLog(10.0, 9), weightType = "perHand").summary())
        assertEquals("10 kg × 12，12 kg × 8", log(done(10.0, 12), done(12.0, 8)).summary())
        assertEquals("自重 × 12 次/侧", log(done(null, 12), weightType = "bodyweight", perSide = true).summary())
        assertEquals("30、40 秒", log(done(null, 30), done(null, 40), weightType = "bodyweight", hold = true).summary())
        assertEquals("10 分钟", log(done(null, 0), type = "cardio").summary())
    }

    @Test fun 一组都没做时小结不崩() { log(SetLog(10.0, 10)).summary() }

    @Test fun 按秒坚持的动作_文案和时长() {
        val plank = lift("plank")
        assertEquals("3 组 · 20–60 秒", plank.targetText())
        assertEquals("2 组 · 每侧 15–40 秒", lift("side-plank").targetText())
        assertEquals("1 组 · 30 秒", plank.copy(reps = listOf(30)).targetText(1))
        assertEquals("40 秒一组按 40 秒算，不乘 4", ((40 + 80) * 3 + 60 * 2 + 120) / 60.0, plank.estimatedMinutes(), 0.001)
        assertEquals("两侧各做一遍，换边 10 秒", ((27.5 * 2 + 10 + 80) * 2 + 60 + 120) / 60.0, lift("side-plank").estimatedMinutes(), 0.001)
        assertEquals("秒/侧", repsUnit(perSide = true, hold = true))
    }

    @Test fun 按秒坚持的动作_做满后加五秒() {
        val s = Store(java.nio.file.Files.createTempDirectory("gymlog").toFile()) { Plan(days = listOf(PlanDay("tue", 2, "核心", exercises = listOf(lift("plank"))))) }
        s.complete(tue, "plank", reps = 60)
        assertTrue("记录里记住是按秒的", s.data.sessions.single().items.single().hold)
        s.complete(next, "plank", reps = 60)
        val p = s.data.progression(lift("plank"), next.plusWeeks(1))!!
        assertEquals(65, p.reps)
        assertTrue("65 秒" in p.text)
    }
}
