package app.gymlog

import kotlinx.serialization.json.*
import java.nio.ByteOrder
import java.nio.ByteBuffer
import app.gymlog.data.*
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class LogicTest {
    private val tue = day("2026-12-29")
    private val nextTue = day("2027-01-05")
    private val thirdTue = day("2027-01-12")

    @Test fun 按星期几显示当天训练_开始日期之前也能练() {
        val d = AppData(plan = plan)
        assertEquals("下肢 A", d.dayFor(day("2026-12-23"))!!.title)
        assertEquals("上肢 A", d.dayFor(tue)!!.title)
        assertEquals("上肢 B", d.dayFor(day("2026-12-31"))!!.title)
        assertEquals("下肢 B", d.dayFor(day("2027-01-01"))!!.title)
        assertTrue(d.dayFor(day("2026-12-28"))!!.optional)
        assertNull(d.dayFor(day("2026-12-26")))
        assertNull(d.dayFor(day("2026-12-27")))
    }

    @Test fun 手动换训练日只管当天() {
        val d = AppData(plan = plan, dayChoices = mapOf("2026-12-26" to "tue"))
        assertEquals("上肢 A", d.dayFor(day("2026-12-26"))!!.title)
        assertNull(d.dayFor(day("2026-12-27")))
    }

    @Test fun 勾满自动完成_取消一组恢复未完成() {
        val s = newStore()
        val d = s.data.dayFor(tue)!!
        fun log() = s.data.sessionFor(tue, d).items.first { it.exerciseId == "db-bench-press" }
        assertEquals(3, log().sets.size)
        repeat(2) { i -> s.editSets(tue, d, "db-bench-press") { it.toggle(i) } }
        assertFalse(log().isDone)
        s.editSets(tue, d, "db-bench-press") { it.toggle(2) }
        assertTrue(log().isDone)
        s.editSets(tue, d, "db-bench-press") { it.toggle(1) }
        assertFalse(log().isDone)
        assertEquals(2, log().doneCount)
    }

    @Test fun 每次打勾都落盘_重新打开还在() {
        val dir = Files.createTempDirectory("gymlog").toFile()
        val s = newStore(dir)
        s.editSets(tue, s.data.dayFor(tue)!!, "lat-pulldown") { it.toggle(0) }
        val reopened = newStore(dir)
        assertEquals(s.data, reopened.data)
        assertEquals(1, reopened.data.sessionFor(tue, reopened.data.dayFor(tue)!!).items.first { it.exerciseId == "lat-pulldown" }.doneCount)
    }

    @Test fun 数据文件坏了不会被覆盖() {
        val dir = Files.createTempDirectory("gymlog").toFile()
        File(dir, "gymlog.json").writeText("{ 坏掉的内容")
        val s = newStore(dir)
        assertNotNull("要告诉用户数据读不出来", s.loadProblem)
        assertEquals(1, dir.listFiles()!!.count { it.name.startsWith("gymlog-broken") })
    }

    @Test fun 连续两次做满才提示加重() {
        val s = newStore()
        val bench = plan.exercise("db-bench-press")
        s.complete(tue, "db-bench-press", 10.0, 12)
        assertNull(s.data.progression(bench, nextTue))
        s.complete(nextTue, "db-bench-press", 10.0, 12)
        val p = s.data.progression(bench, thirdTue)!!
        assertEquals(listOf(12.0, 12.0, 12.0), p.weights)
        assertEquals(8, p.reps)
        s.complete(thirdTue, "db-bench-press", 12.0, 12)
        assertNull("刚加过重，要在新重量上再做满两次", s.data.progression(bench, day("2027-01-19")))
    }

    @Test fun 有一组没到上限就不提示() {
        val s = newStore()
        val bench = plan.exercise("db-bench-press")
        s.complete(tue, "db-bench-press", 10.0, 12)
        s.complete(nextTue, "db-bench-press", 10.0, 12)
        s.editSets(nextTue, s.data.dayFor(nextTue)!!, "db-bench-press") { it.withReps(2, 9, false) }
        assertNull(s.data.progression(bench, thirdTue))
    }

    @Test fun 状态好把第二组和第三组加到16公斤() {
        val s = newStore()
        val wed = day("2026-12-30")
        fun weights(date: LocalDate) = s.data.sessionFor(date, s.data.dayFor(date)!!).items.first { it.exerciseId == "goblet-squat" }.sets.map { it.weight }
        fun edit(date: LocalDate, change: (ExerciseLog) -> ExerciseLog) = s.editSets(date, s.data.dayFor(date)!!, "goblet-squat", change = change)

        edit(wed) { it.toggle(0) }
        edit(wed) { it.withWeight(1, 16.0, alsoLater = true) }
        assertEquals(listOf(12.0, 16.0, 16.0), weights(wed))
        edit(wed) { it.withWeight(1, 18.0, alsoLater = false) }
        assertEquals("关掉一起改，只动这一组", listOf(12.0, 18.0, 16.0), weights(wed))
        edit(wed) { it.withWeight(1, 16.0, alsoLater = false) }

        s.complete(wed, "goblet-squat", reps = 12)
        val next = wed.plusWeeks(1)
        assertEquals("下周按每组各自的重量带出", listOf(12.0, 16.0, 16.0), weights(next))
        s.complete(next, "goblet-squat", reps = 12)
        val p = s.data.progression(plan.exercise("goblet-squat"), wed.plusWeeks(2))!!
        assertEquals("逐组加重，不能把 16 拉低", listOf(14.0, 18.0, 18.0), p.weights)
    }

    @Test fun 改过加重幅度就用改过的() {
        val s = newStore()
        s.complete(tue, "db-bench-press", 10.0, 12)
        s.complete(nextTue, "db-bench-press", 10.0, 12)
        s.update { it.copy(increments = mapOf("db-bench-press" to 2.5)) }
        assertEquals(12.5, s.data.progression(plan.exercise("db-bench-press"), thirdTue)!!.weights.first()!!, 0.0)
    }

    @Test fun 没有加重幅度的自重动作提示加次数() {
        val s = newStore()
        val wed = day("2026-12-30")
        s.complete(wed, "dead-bug", null, 12)
        s.complete(wed.plusWeeks(1), "dead-bug", null, 12)
        assertEquals(14, s.data.progression(plan.exercise("dead-bug"), wed.plusWeeks(2))!!.reps)
    }

    @Test fun 同一个动作在别的训练日也带出上次重量() {
        val base = Exercise(id = "cable-pushdown", name = "绳索下压", reps = listOf(10, 15), weightType = "total", weight = listOf(10.0))
        val twice = Plan(days = listOf(PlanDay("tue", 2, "A", exercises = listOf(base)), PlanDay("fri", 5, "B", exercises = listOf(base))))
        val s = Store(Files.createTempDirectory("gymlog").toFile()) { twice }
        s.complete(tue, "cable-pushdown", 17.5, 11)
        val fri = day("2027-01-01")
        val set = s.data.sessionFor(fri, s.data.dayFor(fri)!!).items.single().sets.first()
        assertEquals(17.5, set.weight!!, 0.0)
        assertEquals(11, set.reps)
        assertFalse(set.done)
    }

    @Test fun 新动作第一周两组_之后恢复() {
        val d = AppData(plan = plan)
        val facePull = plan.exercise("face-pull")
        val thu = day("2026-12-31")
        assertEquals(2, d.plannedSets(facePull, thu))
        val s = newStore()
        s.complete(thu, "face-pull")
        assertEquals(2, s.data.plannedSets(facePull, thu))
        assertEquals(3, s.data.plannedSets(facePull, thu.plusWeeks(1)))
    }

    @Test fun 第五周询问状态_选累了每个动作两组() {
        val s = newStore()
        repeat(4) { s.complete(tue.plusWeeks(it.toLong()), "db-bench-press") }
        val week5 = tue.plusWeeks(4)
        assertTrue(s.data.shouldAskCheckIn(week5))
        s.update { it.copy(lightWeeks = mapOf(week5.monday().toString() to true)) }
        assertFalse(s.data.shouldAskCheckIn(week5))
        assertEquals(2, s.data.plannedSets(plan.exercise("db-bench-press"), week5))
        assertEquals(3, s.data.plannedSets(plan.exercise("db-bench-press"), week5.plusWeeks(1)))
    }

    @Test fun 停练的周不占周数() {
        val s = newStore()
        assertNull(s.data.trainedWeek(day("2026-12-23")))
        s.complete(tue, "db-bench-press")
        assertEquals(1, s.data.trainedWeek(tue))
        assertEquals(2, s.data.trainedWeek(day("2027-02-16")))
    }

    @Test fun 练习天数按日期去重并加上之前的天数() {
        val s = newStore()
        assertEquals(6, s.data.totalDays())
        s.complete(tue, "db-bench-press")
        s.complete(tue, "lat-pulldown")
        assertEquals(7, s.data.totalDays())
        val d = s.data.dayFor(tue)!!
        s.editSets(tue, d, "db-bench-press") { it.setAll(false) }
        s.editSets(tue, d, "lat-pulldown") { it.setAll(false) }
        assertEquals("全部取消后不算练过", 6, s.data.totalDays())
    }

    @Test fun 每个力量日都有热身且都有要领() {
        plan.days.filter { !it.optional }.forEach { d ->
            assertTrue(d.title, d.warmUp.size in 4..5)
        }
    }

    @Test fun 有说明的动作都有3D示范和小图_一个不多一个不少() {
        val ids = ExerciseLibrary.all.map { it.id }
        assertEquals("编号重复", ids.toSet().size, ids.size)
        fun files(folder: String, type: String) = File("src/main/assets/body3d/$folder").list()!!.filter { it.endsWith(type) }.map { it.removeSuffix(type) }.toSet()
        assertEquals("3D 数据", ids.toSet(), files("moves", ".bin"))
        for (folder in listOf("thumbs", "thumbs-dark")) assertEquals(folder, ids.toSet(), files(folder, ".webp"))
        // 只有户外有氧和“先拿轻的试做”没有示范
        val without = (Catalog.library.map { it.exercise.id } + Catalog.warmUps.map { it.id }).toSet() - ids.toSet()
        assertEquals(setOf("cardio-walk", "cardio-jog", "cardio-stairs", "cardio-bike", "warm-light"), without)
    }

    @Test fun 三D数据读得出来_长度对得上() {
        val bones = Json.parseToJsonElement(resource("body3d/body.json")).jsonObject.getValue("parents").jsonArray.size
        File("src/main/assets/body3d/moves").listFiles()!!.forEach { file ->
            val data = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
            val head = Json.parseToJsonElement(ByteArray(data.getInt()).also(data::get).decodeToString()).jsonObject
            val numbers = (data.limit() - (data.position() + 3) / 4 * 4) / 2
            val n = head.getValue("n").jsonPrimitive.int
            fun fits(at: Int, moving: Boolean, size: Int) = assertTrue("${file.name} 数据不够长", at + size * (if (moving) n else 1) <= numbers)
            fun track(v: JsonElement, size: Int) = fits(v.jsonArray[0].jsonPrimitive.int, v.jsonArray[1].jsonPrimitive.int == 1, size)
            track(head.getValue("root"), 3)
            assertEquals(file.name, bones, head.getValue("bones").jsonArray.onEach { track(it, 4) }.size)
            head.getValue("parts").jsonArray.map { it.jsonObject }.forEach { part ->
                fun int(name: String) = part.getValue(name).jsonPrimitive.int
                fits(int("at"), int("move") == 1, if (int("k") == 1) 6 else 7)
                assertTrue("${file.name} 器械颜色", int("c") in 0..8)
            }
            assertEquals(file.name, n, head.getValue("work").jsonArray.size)
            assertTrue("${file.name} 没标发力的肌肉", head.getValue("on").jsonArray.isNotEmpty())
        }
    }

    @Test fun 热身打勾会保存_但只热身不算练了一天() {
        val dir = Files.createTempDirectory("gymlog").toFile()
        val s = newStore(dir)
        val d = s.data.dayFor(tue)!!
        s.setWarmUp(tue, d, setOf("cat-cow"))
        assertEquals(setOf("cat-cow"), newStore(dir).data.sessionFor(tue, d).warmUpDone)
        assertEquals(6, s.data.totalDays())
        s.complete(tue, "db-bench-press")
        assertEquals("打卡后热身记录还在", setOf("cat-cow"), s.data.sessionFor(tue, d).warmUpDone)
        assertEquals(7, s.data.totalDays())
    }

    @Test fun 计时开始停止_当天多次累加_重开还在走() {
        val dir = Files.createTempDirectory("gymlog").toFile()
        val s = newStore(dir)
        s.update { it.startTimer(tue, 0) }
        s.update { it.startTimer(tue, 99_000) }
        assertEquals("重复点开始不会重置", 600, newStore(dir).data.secondsOn("2026-12-29", 600_000))
        s.update { it.stopTimer(30 * 60_000) }
        s.update { it.startTimer(tue, 40 * 60_000) }
        s.update { it.stopTimer(62 * 60_000) }
        assertEquals(52 * 60L, newStore(dir).data.durations["2026-12-29"])
        assertNull(s.data.timer)
    }

    @Test fun 不到一分钟当作误点() {
        val d = AppData(plan = plan).startTimer(tue, 0).stopTimer(30_000)
        assertTrue(d.durations.isEmpty())
        assertNull(d.timer)
    }

    @Test fun 忘了停止会识别_并按最后一次打勾估算() {
        val s = newStore()
        s.update { it.startTimer(tue, 0) }
        s.editSets(tue, s.data.dayFor(tue)!!, "db-bench-press", now = 48 * 60_000L) { it.toggle(0) }
        assertFalse(s.data.timerForgotten(tue, 60 * 60_000L))
        assertTrue("超过三小时", s.data.timerForgotten(tue, 4 * 3600_000L))
        assertTrue("过了一天", s.data.timerForgotten(tue.plusDays(1), 60 * 60_000L))
        assertEquals(48, s.data.guessedMinutes())
        s.update { it.finishTimer(48) }
        assertEquals(48 * 60L, s.data.durations["2026-12-29"])
    }

    @Test fun 时长显示() {
        assertEquals("05:09", formatClock(309))
        assertEquals("1:02:03", formatClock(3723))
        assertEquals(listOf("52 分钟", "1 小时", "1 小时 5 分"), listOf(52 * 60L, 3600L, 65 * 60L).map(::formatDuration))
    }

    @Test fun 每个力量日都不超过一小时一刻() {
        builtInPlan.days.filter { !it.optional }.forEach {
            assertTrue("${it.title} ${it.estimatedMinutes()} 分钟", it.estimatedMinutes() in 60..MAX_MINUTES)
        }
    }

    @Test fun 预计时长不会忽然变多变少() {
        // 都不算有氧。每组多出来的那些时间要是漏算了，这里会少一大截
        fun move(id: String, sets: Int, reps: Int) = lift(id).copy(sets = sets, reps = listOf(reps, reps))
        val pull = PlanDay("a", 4, "背 + 手臂", exercises = listOf(move("lat-pulldown", 3, 10), move("seated-row", 3, 10), move("face-pull", 2, 15), move("db-curl", 3, 12), move("cable-pushdown", 2, 12)))
        val legs = PlanDay("b", 5, "腿 + 腹", exercises = listOf(move("goblet-squat", 3, 10), move("leg-curl", 3, 12), move("calf-raise", 3, 15), move("plank", 3, 40)))
        assertTrue("${pull.estimatedMinutes()}", pull.estimatedMinutes() in 52..60); assertTrue("${legs.estimatedMinutes()}", legs.estimatedMinutes() in 49..57)
    }

    @Test fun 太长太空才提醒() {
        fun day(sets: Int) = PlanDay("a", 2, "胸", exercises = listOf(lift("db-bench-press").copy(sets = sets), lift("incline-db-press"), lift("db-shoulder-press")))
        val just = (1..20).last { day(it).estimatedMinutes() <= MAX_MINUTES }
        assertEquals(0, day(just).offBy()); assertEquals(day(just + 1).estimatedMinutes() - MAX_MINUTES, day(just + 1).offBy())
        assertTrue("只有三个动作，空得多", day(3).offBy() < 0)
    }

    @Test fun 备份导出再导入完全一致() {
        val s = newStore()
        s.complete(tue, "db-bench-press", 12.0, 9)
        s.update { it.copy(heightCm = 175.0, weights = listOf(WeightEntry("2026-12-29", 72.5)), durations = mapOf("2026-12-29" to 3120L)) }
        val before = s.data
        val text = before.toBackupText()
        s.reset()
        assertTrue(s.data.sessions.isEmpty())
        val restored = parseImport(text, s.data) as Imported.Backup
        assertEquals(before, restored.data)
    }

    @Test fun 日历上的一句小结_为零的不写() {
        fun text(ex: Int, sets: Int, sec: Long = 0) = DaySummary(ex, sets, 0.0, sec, emptyList()).text()
        assertEquals("做完 6 个动作，共 18 组，用时 1 小时 12 分", text(6, 18, 72 * 60))
        assertEquals("只走了快走", "做完 1 个动作", text(1, 0))
        assertEquals("只做了一组", "做了 1 组", text(0, 1))
    }

    @Test fun 一天练了两份内容_都找得到_练得多的在前() {
        fun session(id: String, title: String, sets: Int) = Session(tue.toString(), id, title, listOf(ExerciseLog(id, id, sets = List(sets) { SetLog(10.0, 8, true) })))
        val d = AppData(plan = plan, sessions = listOf(session("wed", "腿", 2), session("tue", "胸", 3), Session(tue.toString(), "thu", "背", listOf(ExerciseLog("x", "x", sets = listOf(SetLog()))))))
        assertEquals(listOf("胸", "腿"), d.doneDays(tue).map { it.title })
    }

    @Test fun 本来安排_只说计划里真有的() {
        val d = AppData(plan = plan.copy(cycleStart = "2026-12-28"), dayChoices = mapOf("2027-01-02" to "tue"))
        assertEquals(plan.dayOn(2)!!.title, d.plannedDay(tue)!!.title)
        assertNull("计划还没开始", d.plannedDay(day("2026-11-10")))
        assertNull("周六本来休息，只是那天临时选过", d.plannedDay(day("2027-01-02")))
    }

    @Test fun 接下来做哪个() {
        fun log(id: String, done: Int, sets: Int = 3, type: String = Exercise.STRENGTH, skipped: Boolean = false) =
            ExerciseLog(id, id, type, sets = List(sets) { SetLog(10.0, 8, it < done) }, skipped = skipped)
        val run = log("run", 0, 1, Exercise.CARDIO)
        val all = setOf("a", "b", "c", "run")
        fun next(vararg logs: ExerciseLog) = logs.toList().upNext(all)
        assertEquals("a", next(log("a", 0), log("b", 0), run))
        assertEquals("做到一半的接着做", "a", next(log("a", 2), log("b", 0), run))
        assertEquals("b", next(log("a", 3), log("b", 0), log("c", 0), run))
        assertEquals("前面只做一组就收的，不再拉回去", "c", next(log("a", 1), log("b", 3), log("c", 0), run))
        assertEquals("器械被占先做后面的，做完回头提醒前面的", "a", next(log("a", 0), log("b", 0), log("c", 3), run))
        assertEquals("跳过的不提醒", "c", next(log("a", 3), log("b", 0, skipped = true), log("c", 0), run))
        assertNull("只剩快走就不催了", next(log("a", 3), log("b", 3), log("c", 3), run))
        assertNull("剩下的是做了一组就收的", next(log("a", 1), log("b", 3), run))
        assertNull("已经去掉、只剩记录的不算", listOf(log("x", 1), log("a", 3)).upNext(all))
        assertEquals("a还差 2 组、run", listOf(log("a", 1), log("b", 3), log("x", 1), run).leftText(all))
        assertNull(listOf(log("a", 3), log("b", 0, skipped = true)).leftText(all))
    }

    @Test fun 后面的组一起改_打开就对齐_关掉就还原() {
        val was = listOf(SetLog(30.0, 12), SetLog(35.0, 10), SetLog(45.0, 9, done = true), SetLog(45.0, 6))
        val log = ExerciseLog("x", "x", sets = was).withWeight(0, 32.5, alsoLater = false)
        assertEquals(listOf(32.5, 35.0, 45.0, 45.0), log.sets.map { it.weight })
        val aligned = log.alignLater(0)
        assertEquals("打过勾的不动", listOf(32.5, 32.5, 45.0, 32.5), aligned.sets.map { it.weight })
        assertEquals(listOf(12, 12, 9, 12), aligned.sets.map { it.reps })
        assertEquals(listOf(false, false, true, false), aligned.sets.map { it.done })
        assertEquals("这一组改的留着，后面的还原", listOf(32.5, 35.0, 45.0, 45.0), aligned.restoreLater(0, was).sets.map { it.weight })
        assertEquals("面板开着时加的一组，照最后一组还原", 45.0, aligned.addSet().restoreLater(0, was).sets.last().weight)
    }

    @Test fun 休息时通知里写接下来做哪一组() {
        fun log(type: String, hold: Boolean = false, perSide: Boolean = false, vararg sets: SetLog) = ExerciseLog("x", "哑铃卧推", weightType = type, hold = hold, perSide = perSide, sets = sets.toList())
        assertEquals("哑铃卧推第 2 组，每只 12 kg × 8 次", log(Exercise.PER_HAND, sets = arrayOf(SetLog(10.0, 8, true), SetLog(12.0, 8), SetLog(14.0, 8))).nextSet())
        assertEquals("自重不写重量", "哑铃卧推第 1 组，10 次/侧", log(Exercise.BODYWEIGHT, perSide = true, sets = arrayOf(SetLog(null, 10))).nextSet())
        assertEquals("没填重量也不写", "哑铃卧推第 1 组，30 秒", log(Exercise.TOTAL, hold = true, sets = arrayOf(SetLog(null, 30))).nextSet())
        assertNull("都做完了", log(Exercise.TOTAL, sets = arrayOf(SetLog(10.0, 8, true))).nextSet())
    }
}
