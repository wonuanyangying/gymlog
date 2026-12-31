package app.gymlog

import app.gymlog.data.*
import app.gymlog.ui.TimerButtonTaps
import app.gymlog.ui.ticking
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

/** 忘了点“开始锻炼”：打今天第一个勾时自动开始计时。 */
class AutoTimerTest {
    private val tue = day("2026-11-03")
    private val key = tue.toString()
    private val min = 60_000L

    private fun Store.day() = data.dayFor(tue)!!
    private fun Store.tick(id: String = "db-bench-press", set: Int = 0, now: Long, live: Boolean = true) = editSets(tue, day(), id, now = now, live = live) { it.toggle(set) }

    @Test fun 没点开始就打了第一个勾_从那一刻开始计() {
        val s = newStore(); s.tick(now = 5 * min)
        assertEquals(RunningTimer(key, 5 * min, lastTickAt = 5 * min, auto = true), s.data.timer)
        s.tick(set = 1, now = 9 * min)
        assertEquals("第二个勾不重新计", 5 * min, s.data.timer!!.startedAt)
        assertEquals("最后一次打勾照样跟着走", 9 * min, s.data.timer!!.lastTickAt)
        s.update { it.stopTimer(65 * min) }
        assertEquals("停下来记的是从第一个勾算起", 3600L, s.data.durations[key])
    }

    @Test fun 热身的勾也算第一个() {
        val s = newStore(); s.setWarmUp(tue, s.day(), setOf("cat-cow"), now = 2 * min, live = true)
        assertEquals(RunningTimer(key, 2 * min, auto = true), s.data.timer)
        s.tick(now = 12 * min)
        assertEquals("后面开始练了，接着热身那时候算", 2 * min, s.data.timer!!.startedAt)
    }

    @Test fun 走完跑步机才打的勾_也算() {
        val s = newStore(); s.editSets(tue, s.day(), s.day().exercises.first { it.isCardio }.id, now = 3 * min, live = true) { it.toggle(0) }
        assertEquals(3 * min, s.data.timer!!.startedAt)
    }

    @Test fun 只改重量次数_跳过_都不算打勾() {
        val s = newStore()
        s.editSets(tue, s.day(), "db-bench-press", now = min, live = true) { it.withWeight(0, 12.0, alsoLater = true) }
        s.editSets(tue, s.day(), "db-bench-press", now = min, live = true) { it.copy(skipped = true) }
        assertNull(s.data.timer)
        s.tick(s.day().exercises[1].id, now = 4 * min)
        assertEquals("改过重量以后打的，还是第一个勾", 4 * min, s.data.timer!!.startedAt)
    }

    @Test fun 自己点过开始的不动() {
        val s = newStore(); s.update { it.startTimer(tue, min) }; s.tick(now = min + 10_000)
        assertEquals(RunningTimer(key, min, lastTickAt = min + 10_000), s.data.timer)
        s.tick(now = min + 20_000)
        assertNotNull("取消了勾，自己点的计时也不能收", s.data.timer)
    }

    @Test fun 今天计过时又停了的_不再自动开始() {
        val s = newStore(); s.update { it.startTimer(tue, 0).stopTimer(10 * min) }; s.tick(now = 20 * min)
        assertNull("练之前计过、停了", s.data.timer)
        val t = newStore(); t.tick(now = 0); t.update { it.stopTimer(30_000) }; t.tick(set = 1, now = min)
        assertNull("自动开始的，自己马上停掉了：后面的勾不是第一个，不再开始", t.data.timer)
    }

    @Test fun 手动开表十秒就停_没记时长_首勾仍会开表() {
        val s = newStore(); s.update { it.startTimer(tue, 0).stopTimer(10_000) }
        assertFalse(key in s.data.durations)
        s.tick(now = min)
        assertEquals(RunningTimer(key, min, lastTickAt = min, auto = true), s.data.timer)
    }

    @Test fun 两分钟后才取消最后一勾_也收回计时() {
        val s = newStore(); s.tick(now = 0); s.tick(now = 2 * min)
        assertNull(s.data.timer)
        assertFalse(key in s.data.durations)
        s.tick(now = 5 * min)
        assertEquals("真开始练了，再打勾重新计", 5 * min, s.data.timer!!.startedAt)
    }

    @Test fun 留着热身勾就继续计时() {
        val w = newStore(); w.setWarmUp(tue, w.day(), setOf("cat-cow"), now = 0, live = true); w.tick(now = 10_000); w.tick(now = 20_000)
        assertNotNull("还有热身的勾在，是真在练", w.data.timer)
        w.setWarmUp(tue, w.day(), emptySet(), now = 30_000, live = true)
        assertNull("全取消了才收", w.data.timer)
    }

    @Test fun 恢复没勾的备份后只改重量_保留本机计时() {
        val s = newStore(); val empty = s.data
        s.tick(now = 0)
        s.restore(empty)
        assertTrue(s.data.timer!!.auto)
        s.editSets(tue, s.day(), "db-bench-press", now = 10_000, live = true) { it.withWeight(0, 12.0, alsoLater = false) }
        assertEquals(0L, s.data.timer?.startedAt)
        assertEquals("自己停表时按实际用时记", 120L, s.data.stopTimer(2 * min).durations[key])
    }

    @Test fun 取消今天最后一勾_留着昨天的自动计时() {
        val s = newStore()
        val yesterday = RunningTimer(tue.minusDays(1).toString(), 0, auto = true)
        s.update { it.copy(timer = yesterday) }
        s.tick(now = 10_000); s.tick(now = 20_000)
        assertEquals(yesterday, s.data.timer)
    }

    @Test fun 误碰了热身一直没发现_点停止先问() {
        val s = newStore(); s.setWarmUp(tue, s.day(), setOf("cat-cow"), now = 0, live = true)
        assertFalse("热身做得久一点，不用问", s.data.stoppedLate(30 * min))
        assertTrue("半小时没有别的勾，中间多半没在练", s.data.stoppedLate(31 * min))
        assertEquals("只有热身的勾，按一次训练猜", SESSION_MINUTES, s.data.guessedMinutes())
        s.tick(now = 29 * min)
        assertFalse("后面接着练了，从最后一次打勾算", s.data.stoppedLate(50 * min))
        val mine = newStore(); mine.update { it.startTimer(tue, 0) }
        assertFalse("自己点的开始，和以前一样不问", mine.data.stoppedLate(60 * min))
    }

    @Test fun 打完这一下今天就练完了_不开始计时() {
        val mon = tue.minusDays(1); val s = newStore(); val day = s.data.dayFor(mon)!!
        assertEquals("这天只有一项有氧", listOf(true), day.exercises.map { it.isCardio })
        s.editSets(mon, day, day.exercises.single().id, now = 30 * min, live = true) { it.toggle(0) }
        assertNull("走完才来打勾的，这时开始计只会计到零", s.data.timer)
    }

    @Test fun 做完唯一没跳过的动作_不开始计时() {
        val s = newStore(); val day = s.day()
        val last = day.exercises.last()
        day.exercises.dropLast(1).forEach { e ->
            s.editSets(tue, day, e.id, now = 0, live = true) { it.copy(skipped = true) }
        }
        s.editSets(tue, day, last.id, now = min, live = true) { it.setAll(true) }
        assertTrue(s.data.hasRecord(tue))
        assertNull(s.data.timer)
    }

    @Test fun 补以前的记录_不开始计时() {
        val s = newStore(); s.tick(now = 0, live = false)
        assertNull(s.data.timer)
        val w = newStore(); w.setWarmUp(tue, w.day(), setOf("cat-cow"), now = 0)
        assertNull("热身的勾也一样", w.data.timer)
    }

    @Test fun 前几天忘了停的还在_不顶掉它() {
        val s = newStore(); s.update { it.startTimer(tue.minusDays(1), 0) }; s.tick(now = 24 * 60 * min)
        assertEquals("先问清楚那天练了多久", tue.minusDays(1).toString(), s.data.timer!!.date)
    }

    @Test fun 当天换过练的内容_还是看今天有没有打过勾() {
        val s = newStore(); s.tick(now = 0); s.update { it.stopTimer(20_000) }
        val other = s.data.plan.days.first { it.id != s.day().id && it.exercises.any { e -> !e.isCardio } }
        s.editSets(tue, other, other.exercises.first { !it.isCardio }.id, now = 10 * min, live = true) { it.toggle(0) }
        assertNull(s.data.timer)
    }

    @Test fun 热身后开跑步机_取消热身再走完_继续计时() {
        val s = newStore(); val walk = s.day().exercises.first { it.isCardio }
        s.setWarmUp(tue, s.day(), setOf("cat-cow"), now = 0, live = true)
        s.update { it.startCardio(tue, s.day(), walk.id, 10_000) }
        s.setWarmUp(tue, s.day(), emptySet(), now = 15_000, live = true)
        assertEquals(RunningTimer(key, 0, auto = true), s.data.timer)
        val end = s.data.cardio!!.endsAt!!
        s.update { it.tickCardio(end) }
        assertTrue(s.data.sessionFor(tue, s.day()).items.single { it.exerciseId == walk.id }.isDone)
        s.update { it.clearCardio() }
        assertNull(s.data.cardio)
        assertEquals(RunningTimer(key, 0, lastTickAt = end, auto = true), s.data.timer)
    }

    @Test fun 跑步机开始后勾热身_提前结束_取消热身才收表() {
        val s = newStore(); val walk = s.day().exercises.first { it.isCardio }
        s.update { it.startCardio(tue, s.day(), walk.id, 0) }
        s.setWarmUp(tue, s.day(), setOf("cat-cow"), now = 5000, live = true)
        s.update { it.endCardio(15_000) }
        assertNull(s.data.cardio)
        assertEquals(RunningTimer(key, 0, auto = true), s.data.timer)
        s.setWarmUp(tue, s.day(), emptySet(), now = 2 * min, live = true)
        assertNull(s.data.timer)
        assertFalse(key in s.data.durations)
    }

    @Test fun 重开还在_旧数据读得进来() {
        val dir = Files.createTempDirectory("gymlog").toFile()
        newStore(dir).tick(now = 5 * min)
        assertTrue(newStore(dir).data.timer!!.auto)
        assertEquals(RunningTimer(key, 7, 8), AppJson.decodeFromString(RunningTimer.serializer(), """{"date":"$key","startedAt":7,"lastTickAt":8}"""))
    }

    @Test fun 保护期的停止不占连点时间_真正停下后才防连点() {
        val taps = TimerButtonTaps()
        val timer = RunningTimer(key, 10_000, auto = true)
        assertFalse(taps.accept(11_400, timer))
        assertFalse(taps.accept(11_500, timer))
        assertTrue(taps.accept(11_600, timer))
        assertFalse(taps.accept(12_400))
        assertTrue(taps.accept(12_401))
        val manual = TimerButtonTaps()
        assertTrue(manual.accept(10_000))
        assertTrue("自己开的表只防 800 毫秒连点", manual.accept(10_801, timer.copy(auto = false)))
    }

    @Test fun 今天打勾开表才提示_继续打和撤回都不提示() {
        val s = newStore()
        val messages = mutableListOf<String>()
        fun tap(change: () -> Unit) = s.ticking({ messages.add(it) }, change)
        tap { s.tick(now = 0) }
        assertEquals(listOf("已经自动开始计时"), messages)
        tap { s.tick(set = 1, now = min) }
        tap { s.tick(set = 1, now = min + 1000) }
        tap { s.tick(now = 2 * min) }
        tap { s.setWarmUp(tue, s.day(), setOf("cat-cow"), now = 3 * min) }
        assertEquals(listOf("已经自动开始计时"), messages)
        tap { s.setWarmUp(tue, s.day(), emptySet(), now = 4 * min) }
        tap { s.setWarmUp(tue, s.day(), setOf("cat-cow"), now = 5 * min, live = true) }
        assertEquals(listOf("已经自动开始计时", "已经自动开始计时"), messages)
    }
}
