package app.gymlog

import app.gymlog.data.*
import app.gymlog.ui.keepPace
import app.gymlog.ui.planChanges
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

/** 有氧：坡度和速度从哪来、存到哪去，倒计时怎么走。 */
class CardioTest {
    private val tue = day("2027-01-05")
    private val walk = Exercise("treadmill-incline", "跑步机爬坡走", Exercise.CARDIO, 10)
    private val note = "头 2 分钟平走 4 km/h，最后 2 分钟放慢。不抓扶手。"
    private fun Exercise.pace() = Triple(incline, speed, note)
    private val bench = ExerciseLog("db-bench-press", "哑铃卧推", sets = listOf(SetLog(10.0, 10, true)))

    @Test fun `备注里的坡度和速度挪到单独两格_其余的话留着`() {
        fun tidy(text: String) = walk.copy(note = text).tidyPace().pace()
        assertEquals(Triple(6.0, 5.0, note), tidy("坡度 6%，速度 5 km/h。$note"))
        assertEquals("写成范围的取高的那头", Triple(3.0, 5.0, note), tidy("坡度 2–3%，速度 4.5–5 km/h。$note"))
        assertEquals(Triple(8.5, 5.5, null), tidy("坡度8.5%、速度5.5公里/小时"))
        assertEquals("只写了一样", Triple(null, 5.2, "不抓扶手"), tidy("速度 5.2km/h，不抓扶手"))
        // 后面说的是怎么变，不是定在几：不能当成坡度，也不能删
        assertEquals(Triple(null, null, "坡度慢慢加到 8%"), tidy("坡度慢慢加到 8%")); assertEquals(Triple(4.0, null, "最后坡度 0% 走两分钟"), tidy("坡度 4%，最后坡度 0% 走两分钟"))
        assertEquals("离谱的数不收", Triple(null, null, "坡度 90%，速度 5 km/h，不抓扶手"), tidy("坡度 90%，速度 5 km/h，不抓扶手"))
        val out = Exercise("cardio-walk", "户外快走", Exercise.CARDIO, 20, note = "速度 6 km/h"); assertEquals("不上跑步机的不动", out, out.tidyPace())
    }

    @Test fun `换几种写法也认得_说档位和时间的不算`() {
        fun tidy(text: String) = walk.copy(note = text).tidyPace().pace()
        listOf(
            "坡度：8%，速度：5.5 km/h", "速度：5.5 km/h；坡度：8%", "坡度 8% 速度 5.5km/h", "时速 5.5 公里，坡度 8%", "坡度约 8%，速度 5.5 公里/时左右", "坡度调到 8%\n速度 5.5 千米每小时",
            "坡度 6–8%，速度 4.5km/h-5.5km/h", "坡度 8%→6%，速度 5.5", "坡度６–８％，速度５．５ＫＭ／Ｈ",
        ).forEach { assertEquals(it, Triple(8.0, 5.5, null), tidy(it)) }
        assertEquals("后面说的是时间，不是第二个坡度", Triple(6.0, null, "2 分钟后加到 8%"), tidy("坡度 6%，2 分钟后加到 8%"))
        listOf("坡度 8 档", "速度 5 分钟后加快", "坡度 6%起步，慢慢加", "坡度 4%、6%、8% 各走 3 分钟", "坡度 6%，8%，10% 各 3 分钟，速度 5 km/h").forEach { assertEquals(it, Triple(null, null, it), tidy(it)) }
    }

    @Test fun `备注里说其中一段的_原样留着_读多少遍都不变短`() {
        val part = "头 2 分钟坡度 0%，速度 4 km/h，最后 2 分钟放慢"
        assertEquals(part, Triple(null, null, part), walk.copy(note = part).tidyPace().pace())
        assertEquals("单独两格写了的，以它为准", Triple(9.0, 6.0, "坡度 6%，速度 5 km/h。$part"), walk.copy(incline = 9.0, speed = 6.0, note = "坡度 6%，速度 5 km/h。$part").tidyPace().pace())
        assertEquals("只写了一格，另一格空着，不能拿热身的速度来填", Triple(8.0, null, part), walk.copy(incline = 8.0, note = part).tidyPace().pace())
        listOf("坡度 6%，速度 5 km/h。最后坡度 0%，速度 4 km/h 走两分钟", "坡度 6%，坡度 0%，速度 5", "速度 5，速度 4，坡度 6%", "坡度 90%，速度 5", " \n坡度 6%，速度 5。慢走", "速度 4.5； \u3000坡度 5").forEach {
            val once = walk.copy(note = it).tidyPace(); assertEquals("每次打开 app 都会再整理一遍：$it", once, once.tidyPace().tidyPace())
        }
    }

    @Test fun `改之前的内置计划_整理以后和现在自带的一模一样`() {
        // 差一个字就认不出“没改过计划”，下次换内置计划时不会自动换上
        val said = mapOf(1 to "坡度 5–6%，速度 5 km/h。", 2 to "坡度 6%，速度 5 km/h。", 3 to "坡度 2–3%，速度 4.5–5 km/h。", 4 to "坡度 6%，速度 5 km/h。", 5 to "坡度 2–3%，速度 4.5–5 km/h。")
        val old = builtInPlan.copy(days = builtInPlan.days.map { d -> d.copy(exercises = d.exercises.map { if (it.isCardio) it.copy(incline = null, speed = null, note = said[d.weekday] + it.note) else it }) })
        assertNotEquals(builtInPlan, old); assertEquals(builtInPlan, old.tidyPace())
    }

    @Test fun `更新前今天已经打过卡的_没做的爬坡补上坡度速度_做完的不编`() {
        fun data(done: Boolean) = AppData(
            plan = Plan("p", days = listOf(PlanDay("tue", 2, "胸", exercises = listOf(lift("db-bench-press"), walk.copy(incline = 6.0, speed = 5.0))))),
            sessions = listOf(Session("2027-01-05", "tue", "胸", listOf(bench, ExerciseLog(walk.id, walk.name, Exercise.CARDIO, minutes = 12, sets = listOf(SetLog(done = done)))))),
        )
        fun AppData.log() = sessionFor(tue, dayFor(tue)!!).items.last()
        assertEquals("12 分钟，坡度 6%，速度 5 km/h", data(false).log().summary()); assertEquals("12 分钟", data(true).log().summary())
        // 旧记录里空着的，写进计划时不能把计划里的也抹掉
        val s = store(walk).apply { update { data(true) } }; val (_, save) = s.keepPace(tue, s.data.dayFor(tue)!!, s.data.log())!!; save()
        assertEquals("12 分钟，坡度 6%，速度 5 km/h", s.data.plan.exercise(walk.id).fullText())
    }

    @Test fun `以后的周二都这样_写进计划_写好就不再问`() {
        val s = store(walk.copy(incline = 6.0, speed = 5.0))
        fun offer() = s.data.dayFor(tue)!!.let { d -> s.keepPace(tue, d, s.data.sessionFor(tue, d).items.last()) }
        assertNull("没改过，不用问", offer()); assertNull("计划没写、照先填的数练，也不用问", store(walk).run { keepPace(tue, data.dayFor(tue)!!, data.sessionFor(tue, data.dayFor(tue)!!).items.last()) })
        s.editSets(tue, s.data.dayFor(tue)!!, walk.id) { it.copy(minutes = 15, incline = 8.0) }
        val (label, save) = offer()!!; assertEquals("以后的周二都这样", label); assertEquals("以后的周二都是 15 分钟，坡度 8%，速度 5 km/h。“计划”里能撤销", save())
        assertEquals("15 分钟，坡度 8%，速度 5 km/h", s.data.plan.exercise(walk.id).fullText()); assertNull(offer())
        fun finish(minutes: Int, incline: Double) = s.editSets(tue, s.data.dayFor(tue)!!, walk.id) { it.copy(minutes = minutes, incline = incline, sets = listOf(SetLog(done = true))) }
        finish(7, 8.0); assertNull("提前结束的，不算想把计划改短", offer())
        finish(7, 9.0); offer()!!.second(); assertEquals("15 分钟，坡度 9%，速度 5 km/h", s.data.plan.exercise(walk.id).fullText())
        finish(20, 9.0); offer()!!.second(); assertEquals("走得更久的要记", "20 分钟，坡度 9%，速度 5 km/h", s.data.plan.exercise(walk.id).fullText())
    }

    @Test fun `旧数据读进来_每一处的爬坡都整理好_别的一样不动`() {
        val old = walk.copy(note = "坡度 6%，速度 5 km/h。$note"); val new = old.tidyPace()
        fun plan(e: Exercise) = Plan("我的", days = listOf(PlanDay("tue", 2, "胸", exercises = listOf(lift("db-bench-press"), e))))
        fun data(e: Exercise) = AppData(plan = plan(e), previousPlan = plan(e), beforeEdit = plan(e), sessions = listOf(Session("2027-01-05", "tue", "胸", emptyList(), extra = listOf(e), swaps = mapOf("x" to e))))
        assertEquals(data(new), parseBackup(data(old).toBackupText()))
        assertEquals("备份文件也一样", data(new), (parseImport(data(old).toBackupText(), AppData()) as Imported.Backup).data)
    }

    @Test fun `自带的计划_爬坡都写明坡度和速度_备注里不再重复`() {
        val walks = builtInPlan.days.flatMap { it.exercises }.filter { it.isCardio }
        assertEquals(5, walks.size); assertTrue(walks.all { it.incline != null && it.speed != null && "坡度" !in it.note!! && it == it.tidyPace() })
    }

    @Test fun `打卡时按计划填好_改了只改今天_记录里看得到`() {
        val s = store(walk.copy(incline = 6.0, speed = 5.0)); val d = s.data.dayFor(tue)!!
        fun log(date: LocalDate = tue) = s.data.sessionFor(date, s.data.dayFor(date)!!).items.last()
        assertEquals("10 分钟，坡度 6%，速度 5 km/h", log().summary())
        s.editSets(tue, d, walk.id) { it.copy(minutes = 15, incline = 8.0, speed = 5.5).toggle(0) }
        assertEquals("15 分钟，坡度 8%，速度 5.5 km/h", s.data.history(walk.id).single().second.summary())
        assertEquals("下周还是按计划", "10 分钟，坡度 6%，速度 5 km/h", log(tue.plusWeeks(1)).summary())
        assertEquals("计划没写的先填 5% 和 5", listOf(5.0, 5.0), store(walk).data.run { sessionFor(tue, dayFor(tue)!!) }.items.last().run { listOf(incline, speed) })
        val rope = store(lift("jump-rope")).data.run { sessionFor(tue, dayFor(tue)!!) }.items.last(); assertEquals("跳绳只有时间", "5 分钟", rope.summary()); assertNull(rope.incline)
    }

    @Test fun `倒计时_走完自动记上_暂停和加时都算对`() {
        val min = 60_000L; val s = store(walk.copy(incline = 6.0, speed = 5.0)); val d = s.data.dayFor(tue)!!
        s.update { it.startTimer(tue, 0) }; s.editSets(tue, d, walk.id) { it.copy(minutes = 12, incline = 7.0) }
        s.update { it.startCardio(tue, d, walk.id, 100 * min) }
        val c = s.data.cardio!!; assertEquals(112 * min, c.endsAt); assertEquals(7 * min, c.leftAt(105 * min)); assertEquals(5, c.minutesAt(105 * min))
        s.update { it.pauseCardio(105 * min) }; assertEquals("停着的时候不走", 7 * min, s.data.cardio!!.leftAt(500 * min)); assertEquals(s.data, s.data.pauseCardio(600 * min))
        s.update { it.addCardio(60) }; assertEquals(8 * min, s.data.cardio!!.leftAt(0))
        s.update { it.resumeCardio(200 * min) }; assertEquals(208 * min, s.data.cardio!!.endsAt); assertEquals(s.data, s.data.resumeCardio(201 * min))
        s.update { it.addCardio(60) }; assertEquals(209 * min, s.data.cardio!!.endsAt)
        s.update { it.tickCardio(300 * min) }
        val log = s.data.history(walk.id).single().second; assertEquals("过了好久才回来，也只算到点为止", 14, log.minutes); assertEquals("今天改的坡度也在", 7.0, log.incline!!, 0.0); assertTrue(log.isDone)
        assertNotNull("界面还要说一声时间到", s.data.cardio); assertEquals("算最后一次打勾，停止时才不会问是不是忘了", 209 * min, s.data.timer!!.lastTickAt)
        val once = s.data; s.update { it.endCardio(301 * min) }; assertEquals("收起时不会再改一遍", once.copy(cardio = null), s.data)
    }

    @Test fun `提前结束_按真走了多久记_不到一分钟不记`() {
        fun after(seconds: Long): AppData = store(walk).run { update { it.startCardio(tue, it.dayFor(tue)!!, walk.id, 0) }; data.endCardio(seconds * 1000) }
        assertEquals(listOf(null, 1, 1, 6, 10), listOf(59L, 60L, 89L, 340L, 599L).map { after(it).history(walk.id).firstOrNull()?.second?.minutes })
        assertNull(after(59).cardio); assertFalse(after(59).hasRecord(tue))
        val s = store(walk); s.update { it.endCardio(5) }; assertFalse("没在数的时候不动", s.data.hasRecord(tue))
    }

    @Test fun `今天临时加的有氧写进计划_带上今天填的数_本来就有的不动`() {
        val s = store(lift("db-shoulder-press")); val d = s.data.dayFor(tue)!!; val rope = lift("jump-rope")
        s.addForDay(tue, d, listOf(walk.copy(minutes = 15), rope)); s.editSets(tue, d, walk.id) { it.copy(minutes = 20, incline = 8.0, speed = 5.5) }
        s.editSets(tue, d, rope.id) { it.copy(minutes = 3, sets = listOf(SetLog(done = true))) }
        s.keepForPlan(tue, d) { s.editPlan(tue, it) }
        assertEquals("20 分钟，坡度 8%，速度 5.5 km/h", s.data.plan.exercise(walk.id).fullText()); assertEquals("提前结束的，不算想改短", "5 分钟", s.data.plan.exercise(rope.id).fullText())
        assertEquals("下周二打开也是", "20 分钟，坡度 8%，速度 5.5 km/h", s.data.run { sessionFor(tue.plusWeeks(1), dayFor(tue.plusWeeks(1))!!) }.items.first { it.exerciseId == walk.id }.summary())
        val own = store(walk.copy(incline = 6.0, speed = 5.0)); val e = own.data.dayFor(tue)!!
        own.editSets(tue, e, walk.id) { it.copy(incline = 9.0) }; own.addForDay(tue, e, listOf(lift("shrug"))); own.keepForPlan(tue, e) { own.editPlan(tue, it) }
        assertEquals("计划里本来就有的，点卡片里那句才改", "10 分钟，坡度 6%，速度 5 km/h", own.data.plan.exercise(walk.id).fullText())
    }

    @Test fun `没走完就点圈_刚开始的照填好的记`() {
        fun check(seconds: Long) = store(walk).run { update { it.startCardio(tue, it.dayFor(tue)!!, walk.id, 0) }; data.checkCardio(seconds * 1000) }.history(walk.id).single().second.minutes
        assertEquals(listOf(10, 10, 6, 10), listOf(5L, 59L, 340L, 900L).map(::check))
        val paused = store(walk).run { update { it.startCardio(tue, it.dayFor(tue)!!, walk.id, 0) }; data.pauseCardio(30_000).checkCardio(90_000) }
        assertEquals("暂停着点也一样", 10, paused.history(walk.id).single().second.minutes); assertNull(paused.cardio)
    }

    @Test fun `暂停了就走_隔很久再停_还是会问练了多久`() {
        val min = 60_000L; val s = store(walk); s.update { it.startTimer(tue, 0).startCardio(tue, it.dayFor(tue)!!, walk.id, 40 * min).pauseCardio(47 * min) }
        val late = s.data.endCardio(110 * min); assertEquals(7, late.history(walk.id).single().second.minutes)
        assertTrue(late.stoppedLate(110 * min)); assertEquals("第二天打开，按暂停那一刻猜", 47, late.guessedMinutes())
        val on = s.data.resumeCardio(50 * min).endCardio(51 * min); assertFalse("接着走又结束的，刚动过", on.stoppedLate(52 * min))
    }

    @Test fun `说时间到的那几秒里暂停_直接收好`() {
        val s = store(walk); s.update { it.startCardio(tue, it.dayFor(tue)!!, walk.id, 0).tickCardio(600_000).pauseCardio(603_000) }
        assertNull("不能变成停在 0", s.data.cardio); assertEquals(10, s.data.history(walk.id).single().second.minutes)
    }

    @Test fun `时间到的提示还在时撤回最后的勾_立即收表`() {
        val s = store(walk); val d = s.data.dayFor(tue)!!
        s.update { it.startCardio(tue, d, walk.id, 0).tickCardio(600_000) }
        assertTrue(s.data.hasRecord(tue))
        s.editSets(tue, d, walk.id, now = 601_000, live = true) { it.toggle(0) }
        assertNull("已经走完了，撤勾就该收表", s.data.timer)
        s.update { it.endCardio(602_000) }
        assertFalse(s.data.hasRecord(tue))
        assertNull(s.data.timer)
        assertTrue(s.data.durations.isEmpty())
    }

    @Test fun `今天第一件事就是走_锻炼计时一起开始`() {
        fun start(before: AppData.() -> AppData = { this }) = store(walk).run { update { it.before() }; data.startCardio(tue, data.dayFor(tue)!!, walk.id, 5000) }
        assertEquals(RunningTimer(tue.toString(), 5000, auto = true), start().timer)
        assertEquals("自己开的表仍归自己停", RunningTimer(tue.toString(), 1000), start { startTimer(tue, 1000) }.timer)
        assertNull("练过力量、忘了点开始的，不能只记到走的这几分钟", start { copy(sessions = listOf(Session("2027-01-05", "tue", "胸", listOf(bench)))) }.timer)
        assertNull("今天已经停过表的", start { copy(durations = mapOf("2027-01-05" to 3600L)) }.timer)
    }

    @Test fun `误点开始马上又结束_跟着开始的锻炼计时也收掉`() {
        fun start(before: AppData.() -> AppData = { this }) = store(walk).run { update { it.before() }; data.startCardio(tue, data.dayFor(tue)!!, walk.id, 5000) }
        assertNull(start().endCardio(25_000).timer); assertNull("先暂停再结束也一样", start().pauseCardio(15_000).endCardio(25_000).timer)
        assertNotNull("自己点过开始锻炼的不动", start { startTimer(tue, 1000) }.endCardio(25_000).timer)
        assertNotNull("走过了的不动", start().endCardio(125_000).timer); assertNotNull("刚开始就打圈的不动", start().checkCardio(25_000).timer)
        assertNull("只走了十秒，暂停几分钟再结束也不记", start().pauseCardio(15_000).endCardio(300_000).timer)
        val yesterday = RunningTimer(tue.minusDays(1).toString(), 0, auto = true)
        assertEquals("今天的倒计时不能收昨天的表", yesterday, start { copy(timer = yesterday) }.endCardio(25_000).timer)
    }

    @Test fun `旧文件里有不用了的开表标记_照样读得进来`() {
        val old = parseBackup("""
            {"timer":{"date":"$tue","startedAt":5000},"cardio":{
              "date":"$tue","dayId":"tue","title":"有氧","log":{"exerciseId":"walk","name":"快走","sets":[{}]},
              "seconds":600,"endsAt":605000,"startedTimer":true}}
        """.trimIndent())
        assertEquals(605_000L, old.cardio?.endsAt)
        assertEquals(RunningTimer(tue.toString(), 5000), old.timer)
    }

    @Test fun `走着的时候改了计划_卡片上写的和走完记的是同一份`() {
        val s = store(walk); val d = s.data.dayFor(tue)!!; s.update { it.startCardio(tue, d, walk.id, 0) }
        fun shown() = s.data.run { shownLog(tue, sessionFor(tue, dayFor(tue)!!).items.last()) }
        s.editPlan(tue) { p -> p.editDay(2) { it.edit(walk.id) { e -> e.copy(incline = 9.0) } } }; assertEquals("计划改了，今天正走着的不变", 5.0, shown().incline!!, 0.0)
        s.editSets(tue, d, walk.id) { it.copy(speed = 6.0) }; assertEquals("只改速度，坡度不跟着计划跑", "10 分钟，坡度 5%，速度 6 km/h", shown().summary())
        assertEquals("10 分钟，坡度 5%，速度 6 km/h", s.data.endCardio(600_000).history(walk.id).single().second.summary())
        s.update { it.tickCardio(600_000) }; assertTrue("走完了看今天的记录", shown().isDone)
        s.editSets(tue, d, walk.id) { it.toggle(0) }; assertFalse("说时间到的那几秒里点圈取消，圈要跟着空", shown().isDone)
    }

    @Test fun `走着的时候改了计划_还是记得上`() {
        val s = store(walk); s.update { it.startCardio(tue, it.dayFor(tue)!!, walk.id, 0) }
        s.editPlan(tue) { p -> p.editDay(2) { d -> d.edit(walk.id) { it.copy(minutes = 20) } } }
        assertEquals(10, s.data.endCardio(600_000).history(walk.id).single().second.minutes)
        s.usePlan(Plan("换了", days = listOf(PlanDay("wed", 3, "腿", exercises = listOf(lift("goblet-squat"))))), tue); val done = s.data.endCardio(600_000)
        assertEquals("整份计划都换了，也记得上", "10 分钟，坡度 5%，速度 5 km/h", done.history(walk.id).single().second.summary()); assertEquals("胸", done.sessions.single().title)
    }

    @Test fun `走着的时候改坡度_记的是改过的_这时换了计划也一样`() {
        val s = store(walk); val d = s.data.dayFor(tue)!!; s.update { it.startCardio(tue, d, walk.id, 0) }; s.editSets(tue, d, walk.id) { it.copy(incline = 9.0) }
        assertEquals("锁屏上写的也是它", 9.0, s.data.cardio!!.log.incline!!, 0.0)
        fun end() = s.data.endCardio(600_000).history(walk.id).single().second.summary()
        assertEquals("10 分钟，坡度 9%，速度 5 km/h", end())
        s.setLight(tue, d, true); assertEquals("减到 2 组", "10 分钟，坡度 9%，速度 5 km/h", end())
        s.usePlan(s.data.plan.copy(days = s.data.plan.days.map { it.edit(walk.id) { e -> e.copy(incline = 3.0) } }), tue); assertEquals("导入了新计划", "10 分钟，坡度 9%，速度 5 km/h", end())
    }

    @Test fun `走到一半今天改练别的内容_记在现在这份里`() {
        val s = Store(java.nio.file.Files.createTempDirectory("g").toFile()) { Plan("p", days = listOf(PlanDay("tue", 2, "胸", exercises = listOf(lift("db-bench-press"), walk)), PlanDay("wed", 3, "腿", exercises = listOf(lift("goblet-squat"), walk)))) }
        s.update { it.startCardio(tue, it.dayFor(tue)!!, walk.id, 0).copy(dayChoices = mapOf("2027-01-05" to "wed")).endCardio(600_000) }
        assertEquals(listOf("腿"), s.data.sessions.map { it.title }); assertTrue(s.data.run { sessionFor(tue, dayFor(tue)!!) }.items.last().isDone)
    }

    @Test fun `恢复备份_正在数的不带过来`() {
        val s = store(walk); s.update { it.startCardio(tue, it.dayFor(tue)!!, walk.id, 0) }; val backup = s.data
        s.restore(backup); assertNull(s.data.cardio)
    }

    @Test fun `给AI的计划和记录带上坡度速度_拿回来一样`() {
        val s = store(walk.copy(incline = 6.0, speed = 5.0, note = note)); val d = s.data.dayFor(tue)!!; s.editSets(tue, d, walk.id) { it.copy(incline = 8.0, minutes = 15).toggle(0) }
        val prompt = s.data.aiPrompt("", tue); assertTrue("15 分钟，坡度 8%，速度 5 km/h" in prompt); assertTrue("incline" in prompt.substringAfter("【输出要求】"))
        val json = prompt.substringAfter("【现在的计划】\n").substringBefore("\n\n【输出要求】")
        assertEquals(s.data.plan.days, (parseImport(json, s.data) as Imported.NewPlan).plan.days)
        fun read(fields: String) = (parseImport("""{"days":[{"weekday":2,"exercises":[{"id":"treadmill-incline","name":"跑步机爬坡走","type":"cardio","minutes":15,$fields}]}]}""", s.data) as Imported.NewPlan).plan.days.single().exercises.single().pace()
        assertEquals(Triple(8.0, 5.5, null), read(""""incline":8,"speed":5.5""")); assertEquals("AI 写成文字也认", Triple(8.0, 5.5, null), read(""""incline":"8%","speed":"5.5 km/h""""))
        listOf(""""incline":"8-6%","speed":"5.5 公里/小时"""", """"incline":[6,8],"speed":"每小时 5.5 公里"""", """"incline":"６－８％","speed":"５．５"""").forEach { assertEquals(it, Triple(8.0, 5.5, null), read(it)) }
        assertEquals("AI 照老样子写在备注里", Triple(8.0, 5.5, "不抓扶手"), read(""""note":"坡度 8%，速度 5.5 km/h，不抓扶手""""))
        assertTrue(assertThrows(ImportException::class.java) { read(""""incline":80""") }.message!!.contains("坡度不对"))
        // 直接用文字写的也认
        listOf("跑步机爬坡走 15分钟，坡度 8%，速度 5.5 km/h", "跑步机爬坡走：坡度 8%，速度 5.5 km/h，15 分钟", "跑步机爬坡走 15 分钟（坡度 8%，速度 5.5 km/h）", "跑步机爬坡走 15分钟，坡度：8%，速度：5.5 km/h").forEach { line ->
            val e = (parseImport("周二 胸\n哑铃卧推 3组 8-12次\n$line", s.data) as Imported.NewPlan).plan.days.single().exercises.last()
            assertEquals(line, listOf("跑步机爬坡走", 15, 8.0, 5.5), listOf(e.name, e.minutes, e.incline, e.speed))
        }
    }

    @Test fun `导入前说清楚哪天的坡度变了`() {
        // 几天的坡度本来就不一样：混在一起比，改成别的天有过的数就看不出来
        fun plan(vararg inclines: Double) = Plan("p", days = inclines.mapIndexed { i, up -> PlanDay("d$i", i + 1, "胸", exercises = listOf(walk.copy(incline = up, speed = 5.0))) })
        assertEquals(listOf("周三的跑步机爬坡走：坡度 6% → 3%"), planChanges(plan(3.0, 6.0, 6.0), plan(3.0, 6.0, 3.0)))
        assertEquals("改得一样的写在一起", listOf("周二、周三的跑步机爬坡走：坡度 6% → 8%"), planChanges(plan(3.0, 6.0, 6.0), plan(3.0, 8.0, 8.0)))
        val now = plan(6.0); assertEquals(listOf("周一的跑步机爬坡走：10 分钟 → 15 分钟，速度 5 km/h → 5.5 km/h"), planChanges(now, now.copy(days = now.days.map { d -> d.edit(walk.id) { it.copy(minutes = 15, speed = 5.5) } })))
        assertEquals("有一天不走了", listOf("周三的跑步机爬坡走：去掉了"), planChanges(plan(3.0, 6.0, 6.0), plan(3.0, 6.0)))
        assertEquals("多走一天", listOf("周三的跑步机爬坡走：新加的，10 分钟，坡度 6%，速度 5 km/h"), planChanges(plan(3.0, 6.0), plan(3.0, 6.0, 6.0)))
        val moved = plan(3.0, 6.0); assertEquals("只是挪了一天", emptyList<String>(), planChanges(moved, moved.copy(days = moved.days.map { if (it.weekday == 2) it.copy(weekday = 5) else it })))
        val twice = Plan("p", days = listOf(PlanDay("d0", 1, "胸", exercises = listOf(walk, walk.copy(id = "again", minutes = 5))))); assertEquals("一天走两段的，和自己比没有变", emptyList<String>(), planChanges(twice, twice))
        assertEquals("计划里没写的，按打卡时先填的那个数比", emptyList<String>(), planChanges(Plan("p", days = listOf(PlanDay("d0", 1, "胸", exercises = listOf(walk)))), plan(5.0)))
    }

    private fun store(e: Exercise) = Store(java.nio.file.Files.createTempDirectory("g").toFile()) { Plan("p", days = listOf(PlanDay("tue", 2, "胸", exercises = listOf(lift("db-bench-press"), e)))) }
}
