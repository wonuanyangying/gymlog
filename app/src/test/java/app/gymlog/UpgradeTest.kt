package app.gymlog

import app.gymlog.data.*
import app.gymlog.ui.*
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

/** 12 月 23 日这批改动：补打卡、按胸背腿命名、体重曲线，以及旧数据怎么换过来。 */
class UpgradeTest {
    private val sat = day("2026-12-05")
    private val wed = day("2026-12-09")
    /** 用 app 以前练过的日子写在 local.properties 里，没写的电脑上是空的，两种都要对。旧版只记了“之前练过 6 天”。 */
    private val earlier = Store.EARLIER_DAYS.map(::day).toSet()
    private val counted = maxOf(6, earlier.size)
    private fun open(dir: java.io.File) = Store(dir, { plan }, secondPlan = { secondPlan }, fourthPlan = { fourthPlan }) { builtInPlan }
    private fun load(old: AppData): Store = Files.createTempDirectory("g").toFile().let { dir -> dir.resolve("gymlog.json").writeText(old.toBackupText()); open(dir) }
    private val AppData.nowPlan get() = plan.copy(startOver = emptyMap())
    private fun Plan.allMoves() = days.flatMap { d -> d.exercises.map { it.id to it.sets } }.sortedBy { it.first }

    @Test fun `第二版只是换了分法_动作和组数一个不少`() {
        assertEquals(plan.allMoves(), secondPlan.allMoves())
        assertEquals(listOf("轻松走一走", "胸 + 肩", "腿 + 臀", "背 + 手臂", "腿 + 腹"), secondPlan.days.map { it.name })
        assertEquals(listOf("有氧", "胸肩", "腿臀", "背臂", "腿腹"), secondPlan.days.map { it.shortName() })
        assertTrue(secondPlan.days.all { it.partsHint() == null })
    }
    @Test fun `现在的计划_胸背腿都一周两次_不用没有的器械`() {
        val days = builtInPlan.days.filter { !it.optional }
        assertEquals(listOf("跑步机爬坡", "胸 + 背 + 肩", "腿 + 臀", "背 + 胸 + 手臂", "腿 + 腹"), builtInPlan.days.map { it.name })
        assertEquals(listOf("有氧", "胸背", "腿臀", "背胸", "腿腹"), builtInPlan.days.map { it.shortName() })
        listOf("胸", "背", "腿和臀").forEach { part -> assertEquals("$part 一周两次", 2, days.count { d -> d.exercises.any { !it.isCardio && Catalog.partOf(it.id) == part } }) }
        val moves = builtInPlan.days.flatMap { it.exercises }
        assertTrue("健身房没有腿举机", moves.none { it.id == "leg-press" }); assertTrue("有氧都在跑步机上", moves.filter { it.isCardio }.all { it.id == "treadmill-incline" && it.incline != null && it.speed != null })
        assertTrue("都是动作库里有的", moves.filter { !it.isCardio }.all { Catalog.find(it.id)?.name == it.name })
        assertTrue(builtInPlan.days.all { it.partsHint() == null })
        assertEquals("和 plans 里的那份一样", (parseImport(java.io.File("../plans/优化版计划.json").readText(), AppData(plan = builtInPlan)) as Imported.NewPlan).plan.allMoves(), builtInPlan.allMoves())
    }
    @Test fun `旧数据升级_以前练过的日子标到日历上_只算一次`() {
        val s = load(AppData(plan = plan, priorDays = 6, builtInPlan = 1))
        assertEquals(builtInPlan, s.data.nowPlan); assertEquals("不喜欢能换回去", plan.allMoves(), s.data.previousPlan!!.allMoves())
        assertEquals("换回去也不能再看到上肢 A", secondPlan, s.data.previousPlan)
        assertEquals(earlier, s.data.trainedDates()); assertEquals(counted, s.data.totalDays())
        assertEquals("全新安装也一样", earlier.size, open(Files.createTempDirectory("g").toFile()).data.totalDays())
        earlier.firstOrNull()?.let { one ->
            val dir = Files.createTempDirectory("g").toFile(); dir.resolve("gymlog.json").writeText(s.data.withMark(one, false).toBackupText())
            assertEquals("自己取消过的，下次打开不会又回来", counted - 1, open(dir).data.totalDays())
        }
        assertEquals("清空就是真的清空", 0, s.apply { reset() }.data.totalDays())
    }
    @Test fun `旧数据升级_今天打过的卡还在_不重复算天数`() {
        val old = newStore().apply { update { it.copy(priorDays = 6, builtInPlan = 1) }; complete(wed, "goblet-squat", 14.0, 10) }
        val s = load(old.data)
        assertEquals((earlier + wed).size + maxOf(6 - earlier.size, 0), s.data.totalDays()); assertTrue(s.data.hasRecord(wed))
        assertEquals("和新计划那天叫同一个名字", "腿 + 臀", s.data.sessions.single().title)
        assertEquals(14.0, s.data.sessionFor(wed, s.data.dayFor(wed)!!).items.single { it.exerciseId == "goblet-squat" }.sets[0].weight!!, 0.0)
        assertEquals(1, s.data.sessionFor(wed, s.data.dayFor(wed)!!).items.count { it.isDone })
    }
    @Test fun `旧数据升级_自己改过的计划只换看不懂的标题`() {
        val mine = plan.editDay(2) { d -> d.edit("db-bench-press") { it.copy(sets = 5) } }.editDay(4) { it.copy(title = "我的背日") }
        val s = load(AppData(plan = mine, builtInPlan = 1))
        assertEquals(mine.allMoves(), s.data.plan.allMoves()); assertNull(s.data.previousPlan)
        assertEquals(listOf("轻松走一走", "胸 + 背", "腿 + 腹", "我的背日", "腿 + 腹"), s.data.plan.days.map { it.title })
        val new = AppData(plan = mine, builtInPlan = Store.BUILT_IN_PLAN); assertEquals("新版数据原样读", new, load(new).data)
    }
    @Test fun `旧数据升级_只改过开始日期周数和名字的_换新分法但这几项留着`() {
        val s = load(AppData(plan = plan.copy(cycleStart = "2026-12-21", cycleWeeks = 12, planName = "我的四练"), builtInPlan = 1))
        assertEquals(builtInPlan.days, s.data.plan.days); assertEquals(listOf("2026-12-21", 12, "我的四练"), s.data.plan.run { listOf(cycleStart, cycleWeeks, planName) })
    }
    @Test fun `旧数据升级_手里留着的另一份计划不能丢`() {
        val ai = Plan("AI 增肌", days = listOf(PlanDay("mon", 1, "推", exercises = listOf(lift("push-up")))))
        val s = load(AppData(plan = plan, previousPlan = ai, builtInPlan = 1))
        assertEquals(ai, s.data.previousPlan); assertEquals("正在用的也不动", plan.allMoves(), s.data.plan.allMoves()); assertTrue(s.data.plan.days.none { "肢" in it.title })
    }
    @Test fun `旧数据升级_单独改过的加重幅度_换回旧计划也还在`() {
        val s = load(AppData(plan = plan, increments = mapOf("lat-pulldown" to 2.5), builtInPlan = 1))
        assertEquals(2.5, s.data.incrementOf(s.data.plan.exercise("lat-pulldown"))!!, 0.0)
        s.usePlan(s.data.previousPlan!!, wed); assertEquals(2.5, s.data.incrementOf(s.data.plan.exercise("lat-pulldown"))!!, 0.0)
    }
    /** 编的一份第二版数据：手里留着第一版，挪过一天标记，记过两次训练。 */
    private fun second() = load(AppData(plan = plan, priorDays = 6, builtInPlan = 1)).data.let { d ->
        fun log(id: String, vararg sets: Pair<Double?, Int>) = ExerciseLog(id, lift(id).name, lift(id).type, lift(id).weightType, sets = sets.map { SetLog(it.first, it.second, true) })
        d.copy(
            plan = secondPlan, previousPlan = plan.copy(planName = "原来的一周四练", days = plan.days.map { it.copy(title = "换过的名字") }), builtInPlan = 2,
            marks = d.marks.drop(1).toSet() + "2026-12-02", taken = mapOf("2026-12-02" to setOf("creatine")),
            sessions = listOf(
                Session("2026-12-03", "thu", "背 + 肩", listOf(log("lat-pulldown", 25.0 to 12, 30.0 to 11, 30.0 to 9))),
                Session("2026-12-04", "fri", "腿 + 腹", listOf(log("barbell-squat", 25.0 to 12, 30.0 to 10, 35.0 to 9), log("goblet-squat", 6.0 to 12, 12.0 to 11, 12.0 to 10))),
            ),
        )
    }
    @Test fun `第二版升级_换成新计划_记录和标记一个不动`() {
        val old = second(); val now = load(old).data
        assertEquals(builtInPlan, now.nowPlan); assertEquals("不喜欢能换回去", secondPlan, now.previousPlan)
        assertEquals("挪走的那天不能又冒出来", old.marks, now.marks); assertEquals(old.sessions, now.sessions); assertEquals(old.taken, now.taken); assertEquals(old.totalDays(), now.totalDays())
        assertEquals("只有计划这几项变了", old, now.copy(plan = old.plan, previousPlan = old.previousPlan, builtInPlan = 2))
        assertEquals("再打开不会又换一次", now, load(now).data)
        assertEquals("改过名字和开始日期的，这两项留着", listOf("我的计划", "2026-12-21"), load(old.copy(plan = secondPlan.copy(planName = "我的计划", cycleStart = "2026-12-21"))).data.plan.run { listOf(planName, cycleStart) })
    }
    @Test fun `第二版升级_自己改过导入过的不动_别的用户也不动`() {
        val mine = secondPlan.editDay(5) { d -> d.edit("leg-curl") { it.copy(sets = 2) } }
        val old = second().copy(plan = mine)
        assertEquals("自己改过", old.copy(builtInPlan = Store.BUILT_IN_PLAN), load(old).data)
        val ai = Plan("AI 增肌", days = listOf(PlanDay("mon", 1, "推", exercises = listOf(lift("push-up")))))
        val keeps = second().copy(previousPlan = ai); assertEquals("手里那份 AI 计划不能冲掉", keeps.copy(builtInPlan = Store.BUILT_IN_PLAN), load(keeps).data)
        val dir = Files.createTempDirectory("g").toFile(); dir.resolve("gymlog.json").writeText(second().toBackupText())
        assertEquals("别的用户", second().copy(builtInPlan = Store.BUILT_IN_PLAN), Store(dir, { plan }, "小明", { secondPlan }) { builtInPlan }.data)
        val tuned = second().let { d -> d.copy(previousPlan = d.previousPlan!!.editDay(2) { day -> day.edit("db-bench-press") { it.copy(reps = listOf(5, 8)) } }) }
        assertEquals("手里那份第一版改过次数，也不能冲掉", tuned.copy(builtInPlan = Store.BUILT_IN_PLAN), load(tuned).data)
        val moved = second().let { d -> d.copy(previousPlan = d.previousPlan!!.copy(days = d.previousPlan!!.days.map { if (it.weekday == 5) it.copy(weekday = 6) else it })) }
        assertEquals("挪过日子也算改过", moved.copy(builtInPlan = Store.BUILT_IN_PLAN), load(moved).data)
    }
    @Test fun `升级那天已经练了一半_打过勾的留着_没打勾的按新计划`() {
        val today = java.time.LocalDate.now()
        fun log(id: String, vararg sets: SetLog) = ExerciseLog(id, lift(id).name, lift(id).type, lift(id).weightType, sets = sets.toList())
        val half = Session(today.toString(), "tue", "胸 + 肩", listOf(log("db-bench-press", SetLog(12.0, 9, true), SetLog(12.0, 9)), log("lateral-raise", SetLog(2.0, 13), SetLog(3.0, 12), SetLog(3.0, 11))), warmUpDone = setOf("march"))
        val s = load(second().let { it.copy(sessions = it.sessions + half, dayChoices = mapOf(today.toString() to "tue")) })
        val items = s.data.sessionFor(today, s.data.dayFor(today)!!).items
        assertEquals("打过勾的不动", listOf(12.0 to true, 12.0 to false), items.first { it.exerciseId == "db-bench-press" }.sets.map { it.weight to it.done })
        assertEquals("没碰的按新计划：2 组、每只 4 kg", listOf(4.0, 4.0), items.first { it.exerciseId == "lateral-raise" }.sets.map { it.weight }); assertEquals(setOf("march"), s.data.sessions.last().warmUpDone)
    }
    @Test fun `第三版升级_热身加上泡沫轴_别的不动_改过的不加`() {
        // 第三版：同一份计划，热身里还没有泡沫轴
        fun AppData.third() = copy(builtInPlan = 3, plan = plan.copy(days = fourthPlan.days.map { d -> d.copy(warmUp = d.warmUp.filterNot { "泡沫轴" in it.name }) }))
        val now = load(second()).data; val old = now.third()
        assertEquals("四个力量日都有", listOf("泡沫轴滚上背", "泡沫轴滚大腿前侧", "泡沫轴滚上背", "泡沫轴滚大腿后侧"), now.plan.days.filter { !it.optional }.map { it.warmUp.first().name })
        assertNotEquals(old.plan, now.plan); assertEquals("只有热身换成新的，起步重量、旧计划、记录都不动", now, load(old).data)
        val mine = old.copy(plan = old.plan.editDay(2) { d -> d.edit("lateral-raise") { it.copy(sets = 3) } })
        assertEquals("自己改过计划的不动", mine.copy(builtInPlan = Store.BUILT_IN_PLAN), load(mine).data)
    }
    @Test fun `第四版升级_只换热身_自己改过的动作一个不动`() {
        // 计划改过好几处，还挪过一天；周五的热身是自己改的
        val mine = fourthPlan.copy(planName = "我的").editDay(2) { d -> d.edit("db-bench-press") { it.copy(sets = 5) }.plus(listOf(lift("shrug"))) }.editDay(3) { it.copy(weekday = 6) }
            .editDay(5) { it.copy(warmUp = it.warmUp.take(2)) }
        val old = second().copy(builtInPlan = 4, plan = mine, beforeEdit = fourthPlan, editedOn = "2026-12-05", previousPlan = fourthPlan)
        val now = load(old).data; fun Plan.warm(day: Int) = dayOn(day)!!.warmUp.map { it.id }
        assertEquals("动作、名字、哪天练什么都不动", mine.copy(days = mine.days.map { it.copy(warmUp = emptyList()) }), now.plan.copy(days = now.plan.days.map { it.copy(warmUp = emptyList()) }))
        for ((day, was) in listOf(2 to 2, 6 to 3, 4 to 4)) assertEquals("周$day", builtInPlan.warm(was), now.plan.warm(day))
        assertEquals("热身自己改过的不动", mine.warm(5), now.plan.warm(5)); assertEquals("撤销今天的修改，也是新热身", builtInPlan.days, now.beforeEdit!!.days)
        assertEquals("除了这两份计划，别的都不动", old, now.copy(plan = old.plan, beforeEdit = old.beforeEdit, builtInPlan = 4)); assertEquals("再打开不会又换一次", now, load(now).data)
        assertEquals("没改过的，换完和现在自带的一样", builtInPlan.days, load(old.copy(plan = fourthPlan)).data.plan.days)
        val dir = Files.createTempDirectory("g").toFile(); dir.resolve("gymlog.json").writeText(old.toBackupText())
        assertEquals("别的用户不动", mine, Store(dir, { plan }, "小明", { secondPlan }, { fourthPlan }) { builtInPlan }.data.plan)
    }
    @Test fun `现在的计划和第四版_只差热身`() {
        assertEquals(fourthPlan.copy(days = fourthPlan.days.map { it.copy(warmUp = emptyList()) }), builtInPlan.copy(days = builtInPlan.days.map { it.copy(warmUp = emptyList()) }))
        // 每一步都在热身目录里，先滚泡沫轴，最后拿轻的试做；默认热身也是这一套
        builtInPlan.days.filter { !it.optional }.forEach { d ->
            val ids = d.warmUp.map { it.id }; assertTrue(d.title, ids.size in 5..6 && ids.first().startsWith("foam-roll-") && ids.last() == "warm-light" && Catalog.warmUps.map { it.id }.containsAll(ids))
            assertEquals(d.title, d.warmUp.map { it.name }, ids.map { id -> Catalog.warmUps.first { it.id == id }.name })
        }
        for (day in 2..4) assertEquals("周$day", builtInPlan.dayOn(day)!!.warmUp, Catalog.warmUpFor(builtInPlan.dayOn(day)))
    }
    @Test fun `换成新计划后_第一次按计划的重量_练过一次就照旧`() {
        val s = load(second()); val first = day("2026-12-30"); val next = day("2027-01-06")
        fun squat(date: java.time.LocalDate) = s.data.sessionFor(date, s.data.dayFor(date)!!).items.first { it.exerciseId == "barbell-squat" }
        assertEquals("不照抄上次的 25、30、35", listOf(40.0, 40.0, 40.0), squat(first).sets.map { it.weight }); assertEquals(6, squat(first).sets[0].reps)
        assertEquals("卡片上还看得到上次练了多少", 3, s.data.history("barbell-squat", before = first).first().second.sets.size)
        s.complete(first, "barbell-squat", 45.0, 8)
        assertEquals("之后照上次的来", listOf(45.0, 45.0, 45.0), squat(next).sets.map { it.weight })
        s.usePlan(s.data.previousPlan!!, first, back = true)
        assertEquals("换回旧计划，还是照上次的", listOf(6.0, 12.0, 12.0), s.data.sessionFor(next, s.data.dayFor(next)!!).items.first { it.exerciseId == "goblet-squat" }.sets.map { it.weight })
    }
    @Test fun `第一次练以前换来换去_或者导入调过的计划_还是按计划的重量`() {
        val first = day("2026-12-30")
        fun Store.squat() = data.sessionFor(first, data.dayFor(first)!!).items.first { it.exerciseId == "barbell-squat" }.sets.map { it.weight }
        val s = load(second())
        s.usePlan(s.data.previousPlan!!, first, back = true); s.usePlan(s.data.previousPlan!!, first, back = true)
        assertEquals("换回旧的又换回来", listOf(40.0, 40.0, 40.0), s.squat())
        val prompt = s.data.aiPrompt("", first); assertFalse("AI 用不上，别带出去", "startOver" in prompt)
        // AI 把深蹲改成 45 kg，别的照抄
        val reply = prompt.substringAfter("【现在的计划】\n").substringBefore("\n\n【输出要求】").replace("\"weight\":[40,50]", "\"weight\":[45,50]")
        s.usePlan((parseImport(reply, s.data) as Imported.NewPlan).plan, first)
        assertEquals("用 AI 新给的重量，不照抄 25、30、35", listOf(45.0, 45.0, 45.0), s.squat())
        assertEquals("编辑页说的和打卡用的一致", null, s.data.lastLog(s.data.plan.exercise("barbell-squat")))
    }
    @Test fun `恢复前说的天数_和恢复以后一样`() {
        val s = open(Files.createTempDirectory("g").toFile())
        listOf(AppData(plan = plan, priorDays = 6, builtInPlan = 1), newStore().apply { complete(wed, "goblet-squat") }.data.copy(builtInPlan = 1), s.data.withMark(day("2026-12-24"), true)).forEach { old ->
            val said = s.daysIn(old); s.restore(old); assertEquals(said, s.data.totalDays())
        }
    }
    @Test fun `恢复旧备份也会换成新格式_计时和备份状态留本机的`() {
        val s = open(Files.createTempDirectory("g").toFile()); s.update { it.startTimer(wed, 5).copy(lastBackup = "2026-12-23") }
        s.restore(AppData(plan = plan, priorDays = 6, builtInPlan = 1, lastBackup = "2026-01-01"))
        assertEquals(counted, s.data.totalDays()); assertEquals(builtInPlan, s.data.nowPlan); assertNotNull(s.data.timer); assertEquals("2026-12-23", s.data.lastBackup)
    }
    @Test fun `只打卡不记动作_算天数_不碰计划和记录`() {
        val s = newStore(); s.update { it.withMark(sat, true).copy(priorDays = 0) }
        assertNull("周六本来休息", s.data.dayFor(sat)); assertEquals(1, s.data.totalDays()); assertFalse(s.data.hasRecord(sat))
        assertEquals("漏练提醒从标过的日子算", sat, s.data.missed(day("2026-12-19"))!!.last)
        s.chooseDay(sat, "tue"); s.complete(sat, "db-bench-press"); assertEquals("补了动作还是一天", 1, s.data.totalDays())
        s.update { it.withMark(sat, false) }; assertTrue("有动作记录的，取消标记也还算练过", sat in s.data.trainedDates())
        s.update { it.withMark(wed, true).copy(reminder = Reminder(11, 40)) }
        assertNull("今天标过就不再提醒", app.gymlog.system.reminderText(s.data, wed.atTime(11, 41)))
        assertThrows(ImportException::class.java) { parseImport(s.data.copy(marks = setOf("昨天")).toBackupText(), s.data) }
    }
    @Test fun `换到今天练_还能换回原来的`() {
        val s = newStore(); assertNull(s.backToPlan(wed))
        s.chooseDay(wed, "thu"); assertEquals("thu", s.data.dayFor(wed)!!.id)
        val (label, undo) = s.backToPlan(wed)!!; assertEquals("换回下肢 A", label); undo(); assertEquals("wed", s.data.dayFor(wed)!!.id)
        s.chooseDay(sat, "tue"); assertEquals("还是休息", s.backToPlan(sat)!!.first)
        s.complete(sat, "db-bench-press"); assertNull("打过卡就不能退回休息", s.backToPlan(sat))
    }
    @Test fun `练了一半误点别的内容_能换回来_日历按真练了的算`() {
        val tue = day("2026-12-29"); val s = newStore(); s.complete(tue, "db-bench-press")
        s.chooseDay(tue, "thu"); assertEquals(0, s.data.sessionFor(tue, s.data.dayFor(tue)!!).items.sumOf { it.doneCount })
        assertEquals("日历写真练了的", "上肢 A", s.data.doneDay(tue)!!.title)
        val (label, undo) = s.backToPlan(tue)!!; assertEquals("换回上肢 A", label)
        s.complete(tue, "seated-row"); assertEquals("新内容打了一个，也还能换回去", "换回上肢 A", s.backToPlan(tue)!!.first)
        undo(); assertEquals(3, s.data.sessionFor(tue, s.data.dayFor(tue)!!).items.sumOf { it.doneCount }); assertEquals("反过来也行", "换回上肢 B", s.backToPlan(tue)!!.first)
        // 换两次，回到真练了的那份，不是计划里的
        val rest = newStore(); rest.chooseDay(sat, "tue"); rest.complete(sat, "db-bench-press"); rest.chooseDay(sat, "wed"); assertEquals("换回上肢 A", rest.backToPlan(sat)!!.first)
        rest.backToPlan(sat)!!.second(); assertEquals("tue", rest.data.dayFor(sat)!!.id)
        assertNull("没记录就没有", s.data.doneDay(wed)); assertEquals("胸", s.data.doneDay(tue)!!.copy(title = "").name)
    }
    @Test fun `没起名字的训练日_按练的部位起名`() {
        val d = PlanDay("x", 1, "", exercises = listOf(lift("lat-pulldown"), lift("db-curl"), lift("seated-row")))
        assertEquals("背 + 手臂", d.name); assertEquals("背臂", d.shortName()); assertEquals("训练", PlanDay("x", 1).name)
        val push = d.copy(title = "推日"); assertEquals("推日", push.name); assertEquals("练背、手臂", push.partsHint()); assertEquals("背臂", push.shortName()); assertEquals("腹", d.copy(title = "核心").shortName()); assertEquals("腹", d.copy(title = "核心、腹").shortName())
        assertEquals("训练名是默认的也算没起", "背 + 手臂", d.copy(title = "训练").name)
        val own = PlanDay("x", 1, exercises = listOf(Exercise("custom-a", "自创", guide = Guide("a", "自创", "胸")))); assertEquals("胸", own.name)
        assertNull(PlanDay("x", 1, "散步", exercises = listOf(lift("cardio-walk"))).partsHint())
    }
    @Test fun `AI漏写热身时_按练的部位配_不按周几`() {
        val md = "周二 腿\n腿举 3组 10次\n周三 背\n高位下拉 3组 10次\n周四 肩\n哑铃推举 3组 10次\n周五 走路\n户外快走 30分钟"
        val days = (parseImport(md, AppData(plan = builtInPlan)) as Imported.NewPlan).plan.days
        fun ids(weekday: Int) = builtInPlan.dayOn(weekday)!!.warmUp.map { it.id }
        assertTrue("练腿配练腿的", days[0].warmUp.map { it.id } in listOf(ids(3), ids(5))); assertEquals("练背配练背的", ids(4), days[1].warmUp.map { it.id })
        assertEquals("练肩：周四本来就练到肩", ids(4), days[2].warmUp.map { it.id }); assertTrue("只走路不用热身", days[3].warmUp.isEmpty())
    }
    @Test fun `备注里不留空括号`() {
        val e = (parseImport("周二 胸\n俯卧撑 3组×力竭（休息60秒）", AppData(plan = builtInPlan)) as Imported.NewPlan).plan.exercise("push-up")
        assertEquals("力竭", e.note); assertEquals(60, e.restSeconds)
    }
    @Test fun `体重按日期记_能补能改能删_和上次一样也要记`() {
        var d = AppData().withWeight(wed, 72.0).withWeight(sat, 73.0).withWeight(day("2026-12-07"), 73.0)
        assertEquals(listOf(sat, day("2026-12-07"), wed).map { it.toString() }, d.weights.map { it.date }); assertEquals(3, d.weights.size)
        d = d.withWeight(sat, 74.5); assertEquals(74.5, d.weights.first().kg, 0.0); assertEquals(3, d.weights.size)
        d = d.withWeight(sat, null); assertEquals(2, d.weights.size); assertEquals(d, d.withWeight(sat, null))
        assertEquals(80.0, d.withWaist(wed, 80.0).waists.single().cm, 0.0)
    }
    @Test fun `曲线的刻度_整齐_不夸大小变化`() {
        listOf(72.0 to 72.0, 60.0 to 90.0, 70.2 to 74.9, 0.0 to 3.0, 5.0 to 500.0).forEach { (a, b) ->
            val t = axisTicks(a, b)
            assertTrue("$t", t.first() <= a && t.last() >= b && t.size in 3..7 && t.first() >= 0)
        }
    }
}
