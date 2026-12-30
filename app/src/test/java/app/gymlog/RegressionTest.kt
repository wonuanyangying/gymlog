package app.gymlog

import app.gymlog.data.*
import app.gymlog.system.*
import app.gymlog.ui.*
import java.nio.file.Files
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

/** 审查时查出来的问题，每个都留一条测试，免得以后改回去。 */
class RegressionTest {
    private val tue = day("2026-12-29")
    private val ids = plan.dayOn(2)!!.exercises.map { it.id }
    private fun Store.past() = data.pastDayFor(tue)!!
    private fun Store.pastIds() = data.sessionFor(tue, past()).items.map { it.exerciseId }
    private fun Store.log(date: LocalDate, id: String) = data.sessionFor(date, data.dayFor(date)!!).items.find { it.exerciseId == id }
    private fun Store.changePlan(id: String, by: (Exercise) -> Exercise) = update { d -> d.copy(plan = d.plan.copy(days = d.plan.days.map { it.edit(id, by) })) }

    @Test fun `今天打过卡_每次离开都要备份`() {
        val s = newStore(); s.update { it.copy(lastBackup = tue.toString()) }
        assertFalse("什么都没变", needsBackup(s.data, tue.plusDays(4), s.data.kept()))
        assertTrue("从没存过", s.data.withMark(tue.minusDays(5), true).copy(lastBackup = null).let { needsBackup(it, tue, it.kept()) })
        val before = s.data.kept()
        s.complete(tue, "lat-pulldown")
        assertTrue(needsBackup(s.data, tue, s.data.kept()))
        assertFalse("休息日没改动", needsBackup(s.data, tue.plusDays(4), s.data.kept()))
        assertTrue("补了记录、记了体重、标了日子都算变过", listOf(s.data, newStore().data.withWeight(tue, 70.0), newStore().data.withMark(tue, true)).all { needsBackup(it.copy(lastBackup = "2026-12-01"), tue.plusDays(4), before) })
        assertTrue("上次没存成就再试", needsBackup(s.data.copy(backupFailed = true), tue.plusDays(4), s.data.kept()))
        assertFalse(needsBackup(s.data.copy(autoBackup = false), tue, null))
        assertFalse("刚清空，不能用空的盖掉好的备份", needsBackup(AppData(plan = plan), tue, null))
        val fresh = AppData(plan = plan, marks = Store.EARLIER_DAYS)
        assertFalse("刚装好，自带的那几天不算内容", needsBackup(fresh, tue, null))
        assertTrue("改过标记、填了身高、换了计划都算", listOf(fresh.withMark(tue, true), fresh.copy(heightCm = 175.0), fresh.copy(previousPlan = plan)).all { needsBackup(it, tue, null) })
        assertEquals(tue to "", backupName("健身打卡自动备份-2026-12-29.json")); assertEquals(tue to "14点32分05秒 清空前", backupName("健身打卡自动备份-2026-12-29 14点32分05秒 清空前.json"))
        assertEquals(tue to "", backupName("健身打卡自动备份-2026-12-29 (1).json")); assertNull(backupName("健身打卡备份-2026-12-29.json")); assertNull(backupName("别的.json"))
    }
    @Test fun `换了热身以后_以前打过的勾还对得上`() {
        fun Store.shown() = data.pastDayFor(tue)!!.warmUp.map { it.id }
        val old = fourthPlan.dayOn(2)!!.warmUp.map { it.id }; val new = builtInPlan.dayOn(2)!!.warmUp.map { it.id }; val s = newStore(); s.update { it.copy(plan = fourthPlan) }
        s.complete(tue, "db-bench-press"); assertEquals("那天没勾热身，列计划里的", old, s.shown())
        s.setWarmUp(tue, s.data.dayFor(tue)!!, old.dropLast(1).toSet()); assertEquals("计划没变，漏了哪步看得出来", old, s.shown())
        s.update { it.copy(plan = builtInPlan) }
        assertEquals("换了计划，列当时勾过的，顺序也照当时", old.dropLast(1), s.shown()); assertEquals("名字认得出", "猫牛式", s.data.pastDayFor(tue)!!.warmUp.first { it.id == "cat-cow" }.name)
        assertEquals("今天照新的来", new, s.data.dayFor(tue)!!.warmUp.map { it.id }); assertEquals("存的一个没少", old.dropLast(1).toSet(), s.data.sessions.single().warmUpDone)
        s.setWarmUp(tue, s.data.dayFor(tue)!!, setOf(new[1])); assertEquals("勾的是新热身，就列新的", new, s.shown())
        // 导入过的计划，热身里可以有动作库里的动作，也可以是目录外的
        s.update { it.copy(plan = (parseImport("周二\n热身：开合跳 30 秒、转转手腕 20 下\n哑铃卧推 3×10", it) as Imported.NewPlan).plan, sessions = emptyList(), previousPlan = null) }
        val mine = s.data.dayFor(tue)!!; assertEquals(2, mine.warmUp.size); s.setWarmUp(tue, mine, mine.warmUp.map { it.id }.toSet()); s.complete(tue, "db-bench-press")
        s.update { it.copy(plan = builtInPlan) }; assertEquals("换回自带计划，名字还认得出，一步不少", listOf("开合跳", "转转手腕"), s.data.pastDayFor(tue)!!.warmUp.map { it.name })
    }
    @Test fun `改了重量算法_不照搬旧数字也不混着比`() {
        val wed = tue.plusDays(1); val s = newStore()
        s.complete(wed, "goblet-squat", 20.0, 12); s.complete(wed.plusWeeks(1), "goblet-squat", 20.0, 12)
        s.changePlan("goblet-squat") { it.copy(weightType = "perHand", weight = listOf(8.0)) }
        val w3 = wed.plusWeeks(2)
        assertEquals(8.0, s.log(w3, "goblet-squat")!!.sets[0].weight!!, 0.0)
        assertNull(s.data.progression(s.data.plan.exercise("goblet-squat"), w3))
        s.complete(w3, "goblet-squat", 30.0, 12); assertFalse("换算法第一次不算纪录", s.data.isRecord(w3, s.log(w3, "goblet-squat")!!))
        s.complete(w3.plusWeeks(1), "goblet-squat", 32.0, 8); assertTrue(s.data.isRecord(w3.plusWeeks(1), s.log(w3.plusWeeks(1), "goblet-squat")!!))
        s.changePlan("goblet-squat") { it.copy(weightType = "total") }
        assertEquals("改回来接着总重的历史", 20.0, s.log(w3.plusWeeks(2), "goblet-squat")!!.sets[0].weight!!, 0.0)
        val fri = day("2027-01-01"); s.complete(fri, "split-squat"); s.changePlan("split-squat") { it.copy(weightType = "perHand", weight = listOf(5.0)) }
        assertEquals(5.0, s.log(fri.plusWeeks(1), "split-squat")!!.sets[0].weight!!, 0.0)
    }
    @Test fun `编辑计划_不清掉今天没被改的动作`() {
        val s = newStore(); val d = s.data.dayFor(tue)!!
        s.editSets(tue, d, "lat-pulldown") { it.withWeight(0, 42.0, true) }
        s.editSets(tue, d, "db-shoulder-press") { it.copy(skipped = true) }
        fun kept() { assertEquals(42.0, s.log(tue, "lat-pulldown")!!.sets[0].weight!!, 0.0); assertTrue(s.log(tue, "db-shoulder-press")!!.skipped) }
        s.editPlan(tue) { p -> p.editDay(5) { it.copy(title = "x") } }; kept()
        s.editPlan(tue) { p -> p.editDay(2) { it.copy(title = "y") } }; kept()
        s.editPlan(tue) { p -> p.editDay(2) { x -> x.edit("db-bench-press") { it.copy(sets = 5) }.minus("cable-pushdown") } }; kept()
        assertEquals(5, s.log(tue, "db-bench-press")!!.sets.size); assertNull(s.log(tue, "cable-pushdown"))
        s.editPlan(tue) { p -> p.editDay(2) { x -> x.edit("lat-pulldown") { it.copy(sets = 4) } } }
        assertEquals("自己被改了就重来", listOf(35.0, 35.0, 35.0, 35.0), s.log(tue, "lat-pulldown")!!.sets.map { it.weight })
        s.editPlan(tue) { it.withoutDay(2) }; assertNull(s.data.dayFor(tue)); assertTrue(s.data.sessions.none { it.hasDone })
    }
    private fun Store.pastItems() = data.pastDayFor(tue)!!.let { d -> data.effectiveDay(tue, d).exercises.map { it.id } to data.sessionFor(tue, d) }
    @Test fun `换计划以后_过去的日子还是当时的内容`() {
        val s = newStore(); val old = s.data.dayFor(tue)!!; val ids = old.exercises.map { it.id }
        old.exercises.forEach { s.complete(tue, it.id) }
        // 同名但动作不同、改名、都要对
        listOf("上肢 A", "胸、三头").forEach { title ->
            s.usePlan(Plan(days = listOf(PlanDay("tue", 2, title, exercises = listOf(lift("db-bench-press"), lift("crunch"))))), tue.plusWeeks(1))
            val (planned, session) = s.pastItems()
            assertEquals(listOf("db-bench-press"), planned); assertEquals(ids.toSet(), session.items.map { it.exerciseId }.toSet()); assertTrue(session.items.all { it.isDone })
            s.editSets(tue, s.data.pastDayFor(tue)!!, "db-bench-press") { it.withReps(0, 9, false) }
            assertEquals("上肢 A", s.data.sessions.single().title)
        }
        // 练了一半，换算不变，仍能补完
        val h = newStore(); h.complete(tue, "lat-pulldown"); h.editPlan(tue.plusDays(1)) { p -> p.editDay(2) { it.copy(title = "新名") } }
        assertEquals(ids, h.pastItems().first); assertEquals("上肢 A", h.data.pastDayFor(tue)!!.title)
        // 换掉、去掉、加过的
        val a = newStore(); a.complete(tue, "db-bench-press")
        a.swapForDay(tue, old, "lat-pulldown", lift("pull-up")); a.removeForDay(tue, old, "cable-pushdown"); a.addForDay(tue, old, listOf(lift("plank")))
        assertEquals(a.data.effectiveDay(tue, old).exercises.map { it.id }, a.pastItems().first)
        a.resetDay(tue, a.data.pastDayFor(tue)!!); assertEquals("恢复后回到计划", ids, a.pastItems().first)
        a.update { it.copy(newFlags = mapOf("cable-pushdown" to true)).dropUntouched(tue, "cable-pushdown").fillIn(tue, a.data.pastDayFor(tue)!!) }
        assertEquals(ids, a.pastItems().first); assertEquals(2, a.pastItems().second.items.first { it.exerciseId == "cable-pushdown" }.sets.size)
        // 没打过卡的过去日子
        assertEquals(old, newStore().data.pastDayFor(tue))
    }
    private fun nine() = newStore().apply { repeat(8) { complete(tue.plusWeeks(it.toLong()), "db-bench-press") } }
    private val week9 = tue.plusWeeks(8)
    private fun Store.reply(change: (String) -> String = { it }) = (parseImport(change(data.aiPrompt("", week9).substringAfter("【现在的计划】\n").substringBefore("\n\n【输出要求】")), data) as Imported.NewPlan).plan
    @Test fun `换计划_周数和上一个计划和加重幅度都对`() {
        val s = nine(); val b = s.reply { it.replace("\"sets\":3", "\"sets\":4") }
        s.usePlan(b, week9); assertEquals(1, s.data.trainedWeek(week9)); assertEquals(plan, s.data.previousPlan)
        s.usePlan(b, week9); assertEquals("再导一次，上一个计划还是 A", plan, s.data.previousPlan); assertEquals(1, s.data.trainedWeek(week9))
        s.usePlan(s.data.previousPlan!!, week9); assertEquals(plan.days, s.data.plan.days); assertEquals(b.days, s.data.previousPlan!!.days)
        val same = nine(); same.usePlan(same.reply(), week9); assertEquals("原样导回也重新计周", 1, same.data.trainedWeek(week9))
        val t = nine(); t.usePlan(t.reply { it.replace("\"cycleStart\":\"2026-12-28\",", "") }, tue.plusWeeks(3)); assertEquals("周期中途漏写，周数不变", 4, t.data.trainedWeek(tue.plusWeeks(3)))
        // 加重幅度
        fun Store.inc() = data.incrementOf(data.plan.exercise("lat-pulldown"))
        val i = newStore(); i.update { it.copy(increments = mapOf("lat-pulldown" to 2.5)) }
        val back = i.reply(); assertEquals(2.5, back.exercise("lat-pulldown").increment!!, 0.0)
        i.usePlan(back, tue); assertEquals(2.5, i.inc()!!, 0.0); assertNull("内容没变", i.data.previousPlan)
        val j = newStore(); j.update { it.copy(increments = mapOf("lat-pulldown" to 2.5)) }
        val ten = back.copy(days = back.days.map { d -> d.edit("lat-pulldown") { it.copy(increment = 10.0) } })
        j.usePlan(ten, tue); assertEquals(10.0, j.inc()!!, 0.0)
        j.usePlan(j.data.previousPlan!!, tue); assertEquals("换回来还是自己改过的", 2.5, j.inc()!!, 0.0)
        val k = newStore(); k.update { it.copy(increments = mapOf("lat-pulldown" to 2.5)) }
        k.usePlan(k.reply { it.replace("\"increment\":2.5", "\"x\":1") }, tue); assertEquals("AI 漏写也不丢", 2.5, k.inc()!!, 0.0)
    }
    @Test fun `存不进去时不闪退_数据不变`() {
        val dir = Files.createTempDirectory("g").toFile(); val s = newStore(dir); val before = s.data
        dir.setWritable(false)
        try { s.complete(tue, "db-bench-press") } finally { dir.setWritable(true) }
        assertEquals(before, s.data); assertNotNull(s.saveProblem)
        s.dismissProblem(); s.complete(tue, "db-bench-press"); assertNull(s.saveProblem); assertEquals(s.data, newStore(dir).data)
    }
    @Test fun `给AI的训练日_按现在的计划写`() {
        fun line(p: Plan) = AppData(plan = p).aiPrompt("", tue).lines().find { it.startsWith("- 现在") }
        assertEquals("- 现在练周二、周三、周四、周五，周一可练可不练，其余休息。", line(plan)); assertNull(line(Plan()))
        assertEquals("- 现在练周二、周三、周四、周六，其余休息。", line(plan.swapDays(5, 6).withoutDay(1)))
    }
    @Test fun `没填过重量_不提示加重`() {
        val e = Catalog.custom("史密斯卧推"); val s = Store(Files.createTempDirectory("g").toFile()) { Plan(days = listOf(PlanDay("tue", 2, "A", exercises = listOf(e)))) }
        s.complete(tue, e.id, null, 12); s.complete(tue.plusWeeks(1), e.id, null, 12)
        assertNull(s.data.progression(e, tue.plusWeeks(2)))
        val calf = newStore(); val w = tue.plusDays(1); calf.complete(w, "calf-raise", null, 20); calf.complete(w.plusWeeks(1), "calf-raise", null, 20)
        assertEquals("自重照旧", 4.0, calf.data.progression(plan.exercise("calf-raise"), w.plusWeeks(2))!!.weights[0]!!, 0.0)
    }
    private fun one(f: String) = (parseImport("""{"days":[{"weekday":2,"title":"练","exercises":[{$f}]}]}""", AppData(plan = plan)) as Imported.NewPlan).plan.days.single().exercises.single()
    @Test fun `导入时_米不当次数_有氧标错也认`() {
        assertThrows(ImportException::class.java) { one(""""name":"农夫行走","reps":"40米"""") }
        assertEquals("25 分钟", one(""""name":"户外快走","type":"strength","minutes":25""").targetText())
    }
    @Test fun `内容不合法的备份_恢复前拦住`() {
        val full = newStore().apply { complete(tue, "db-bench-press"); addForDay(tue, data.dayFor(tue)!!, listOf(lift("cardio-jog"), lift("plank"))); usePlan(plan.swapDays(2, 6), tue) }.data
        assertEquals(full, (parseImport(full.toBackupText(), AppData()) as Imported.Backup).data)
        assertThrows(ImportException::class.java) { parseImport(AppData(plan = plan).toBackupText().also { assertTrue("\"reps\":[8,12]" in it) }.replaceFirst("\"reps\":[8,12]", "\"reps\":[]"), AppData()) }
        assertThrows(ImportException::class.java) { parseImport(full.toBackupText().replace("2026-12-29", "2026/12/29"), AppData()) }
    }
    @Test fun `临时加的动作写进计划后_一次就能去掉或换掉`() {
        fun fresh() = newStore().apply { addForDay(tue, data.dayFor(tue)!!, listOf(lift("plank"))); editPlan(tue) { p -> p.editDay(2) { it.plus(listOf(lift("plank"))) } } }
        fun Store.ids() = data.effectiveDay(tue, data.dayFor(tue)!!).exercises.map { it.id }
        val s = fresh(); s.removeForDay(tue, s.data.dayFor(tue)!!, "plank"); assertFalse("plank" in s.ids())
        val t = fresh(); val n = t.ids().size; t.swapForDay(tue, t.data.dayFor(tue)!!, "plank", lift("crunch"))
        assertFalse("plank" in t.ids()); assertEquals(n, t.ids().size)
    }
    @Test fun `撤销修改_自己改过的加重幅度还在`() {
        val s = newStore(); s.update { it.copy(increments = mapOf("lat-pulldown" to 2.5)) }
        s.editPlanIn(tue) { it.copy(planName = "x") }; s.editPlanIn(tue) { it.copy(planName = "xy") }
        fun inc() = s.data.incrementOf(s.data.plan.exercise("lat-pulldown"))
        assertEquals(2.5, inc()!!, 0.0)
        assertTrue(s.undoEdit(tue)); assertEquals(plan.planName, s.data.plan.planName); assertEquals(2.5, inc()!!, 0.0); assertNull("撤销完就没得撤了", s.data.beforeEdit)
    }
    @Test fun `编辑又改回原样_就当没改过`() {
        val s = newStore(); s.update { it.copy(increments = mapOf("lat-pulldown" to 2.5)) }
        s.editPlanIn(tue) { it.copy(planName = "x") }; s.editPlanIn(tue) { it.copy(planName = plan.planName) }
        assertNull(s.data.beforeEdit); assertNull(s.data.previousPlan)
    }
    @Test fun `同一天分几次改_一起撤销_换掉的那份旧计划还在`() {
        val s = newStore(); val other = plan.copy(planName = "旧的", days = plan.days.take(2)); s.update { it.copy(previousPlan = other) }
        s.editPlanIn(tue) { p -> p.editDay(2) { it.minus("lat-pulldown") } }; s.editPlanIn(tue) { p -> p.editDay(2) { it.minus("cable-pushdown") } }
        assertEquals("旧计划没被顶掉", other, s.data.previousPlan)
        s.undoEdit(tue); assertEquals("两次删的都回来", plan.days, s.data.plan.days)
        s.editPlanIn(tue) { it.copy(planName = "a") }; s.editPlanIn(tue.plusDays(1)) { it.copy(planName = "b") }; s.undoEdit(tue.plusDays(1))
        assertEquals("只撤最近那天的", "a", s.data.plan.planName)
    }
    @Test fun `换回去再换回来_改过的名字和周数还在`() {
        val s = newStore(); s.update { it.copy(previousPlan = plan) }
        s.editPlan(tue) { it.copy(planName = "新名字", cycleWeeks = 6) }
        s.usePlan(s.data.previousPlan!!, tue, back = true); assertEquals(plan.planName, s.data.plan.planName)
        s.usePlan(s.data.previousPlan!!, tue, back = true); assertEquals("新名字" to 6, s.data.plan.run { planName to cycleWeeks })
    }
    @Test fun `今天练过以后对调日子_今天的记录跟着内容走`() {
        val s = newStore(); s.complete(tue, "lat-pulldown"); val was = s.data.dayFor(tue)!!
        s.editPlan(tue) { it.swapDays(2, 4) }
        assertEquals("今天还是原来那份内容", was.exercises, s.data.dayFor(tue)!!.exercises); assertEquals(listOf(was.title), s.data.sessions.map { it.title })
        assertEquals("明天看日历也没改名", was.title, s.data.doneDay(tue)!!.title)
        // 特意改练周三的，再把周三和周四对调
        val t = newStore(); t.update { it.copy(dayChoices = mapOf(tue.toString() to "wed")) }; val legs = t.data.dayFor(tue)!!
        t.editPlan(tue) { it.swapDays(3, 4) }; assertEquals(legs.exercises, t.data.dayFor(tue)!!.exercises)
        // 还没练、也没特意选过的，跟着新计划走
        val u = newStore(); u.editPlan(tue) { it.swapDays(2, 4) }; assertEquals(plan.dayOn(4)!!.exercises, u.data.dayFor(tue)!!.exercises)
    }
    @Test fun `今天练过以后把别的日子复制过来_做过的不改名`() {
        val s = newStore(); s.complete(tue, "lat-pulldown"); val was = s.data.dayFor(tue)!!.title
        s.editPlan(tue) { it.copyDay(3, 2) }; assertEquals(was, s.data.doneDay(tue)!!.title)
    }
    @Test fun `只改休息和加重_今天提前改好的重量不动`() {
        val s = newStore(); val d = s.data.dayFor(tue)!!; s.editSets(tue, d, "lat-pulldown") { it.withWeight(0, 42.0, true).addSet() }
        s.editPlan(tue) { p -> p.editDay(2) { day -> day.edit("lat-pulldown") { it.copy(restSeconds = 75, increment = 1.0) } } }
        assertEquals(listOf(42.0, 42.0, 42.0, 42.0), s.log(tue, "lat-pulldown")!!.sets.map { it.weight })
        s.editPlan(tue) { p -> p.editDay(2) { day -> day.edit("lat-pulldown") { it.copy(sets = 2) } } }
        assertEquals("改了组数就按新的排", 2, s.data.sessionFor(tue, s.data.dayFor(tue)!!).items.first { it.exerciseId == "lat-pulldown" }.sets.size)
    }
    @Test fun `每只改成总重以后_最好成绩和曲线不混着比`() {
        fun log(kg: Double, type: String) = ExerciseLog("x", "x", weightType = type, sets = listOf(SetLog(kg, 8, true)))
        val d = AppData(sessions = listOf(Session(tue.toString(), "tue", "t", listOf(log(20.0, Exercise.PER_HAND))), Session(tue.plusWeeks(1).toString(), "tue", "t", listOf(log(10.0, Exercise.TOTAL)))))
        assertEquals(10.0, d.best("x")!!.set.weight!!, 0.0); assertEquals(1, d.history("x").sameKindAsLast().size)
    }
    @Test fun `今天改计划_明天还能补没做的`() {
        val s = newStore(); s.complete(tue, "lat-pulldown")
        s.editPlan(tue) { p -> p.editDay(2) { d -> d.edit("db-bench-press") { it.copy(sets = 5) } } }
        assertEquals(plan.dayOn(2)!!.exercises.map { it.id }, s.data.pastDayFor(tue)!!.exercises.map { it.id })
    }
    @Test fun `清空输入框_每组还原成打开时的数`() {
        val was = listOf(SetLog(35.0, 12), SetLog(30.0, 10), SetLog(25.0, 8, true), SetLog(20.0, 6))
        val log = ExerciseLog("a", "a", weightType = Exercise.TOTAL, sets = was)
        assertEquals(was, log.withReps(0, 1, true).restoreReps(0, was, true).sets)
        assertEquals(was, log.withWeight(0, 3.0, true).restoreWeight(0, was, true).sets)
        assertEquals("面板开着时加过一组", listOf(12, 10, 8, 6, 6), log.addSet().withReps(0, 1, true).restoreReps(0, was, true).sets.map { it.reps })
    }
    @Test fun `过去的日子_没做完的能补_后来加进计划的不冒出来`() {
        val s = newStore(); s.complete(tue, "db-bench-press", 10.0, 12)
        assertEquals("没做完的还能补", ids, s.pastIds())
        s.editPlan(tue.plusDays(1)) { p -> p.editDay(2) { it.plus(listOf(lift("shrug"))) } }
        assertEquals("后来加进计划的不冒出来", ids, s.pastIds())
        s.addForDay(tue, s.past(), listOf(lift("shrug")))
        assertEquals("还能手动加", ids.dropLast(1) + "shrug" + ids.last(), s.pastIds())
    }
    @Test fun `过去的日子_恢复临时改动后动作都在`() {
        val s = newStore(); s.complete(tue, "db-bench-press", 10.0, 12)
        s.removeForDay(tue, s.past(), "lat-pulldown"); s.swapForDay(tue, s.past(), "cable-pushdown", lift("shrug"))
        assertEquals(ids.filter { it != "lat-pulldown" }.map { if (it == "cable-pushdown") "shrug" else it }, s.pastIds())
        s.resetDay(tue, s.past())
        assertEquals("恢复后都回来", ids, s.pastIds()); assertFalse(s.data.sessions.single().isAdjusted)
    }
    @Test fun `减量能反悔_没变时不动预先改的重量`() {
        val s = newStore(); val d = s.data.dayFor(tue)!!
        s.editSets(tue, d, "lat-pulldown") { it.withWeight(0, 42.0, true) }
        s.setLight(tue, d, false); assertEquals(42.0, s.log(tue, "lat-pulldown")!!.sets[0].weight!!, 0.0)
        s.setLight(tue, d, true); assertEquals(2, s.log(tue, "db-bench-press")!!.sets.size)
        s.setLight(tue, d, false); assertEquals(3, s.log(tue, "db-bench-press")!!.sets.size)
    }
    @Test fun `计时的时候改今天已经记下的时长_正在走的计时还在`() {
        // 先误开了 3 分钟，再重新开始；删掉那 3 分钟，正在走的不能跟着没了
        val s = newStore(); s.update { it.startTimer(tue, 0).stopTimer(3 * 60_000L).startTimer(tue, 10 * 60_000L).withDuration(tue.toString(), 0, tue) }
        assertNotNull(s.data.timer); s.update { it.stopTimer(50 * 60_000L) }
        assertEquals(40 * 60L, s.data.durations[tue.toString()])
    }
    @Test fun `以前哪天忘了停_手动填了那天的总数_不会再加一遍`() {
        val s = newStore(); s.update { it.startTimer(tue, 0).withDuration(tue.toString(), 40, tue.plusDays(1)) }
        assertNull(s.data.timer); assertEquals(40 * 60L, s.data.durations[tue.toString()])
    }
    @Test fun `离最后一次打勾半小时以上才点停止_先问一句`() {
        val timer = RunningTimer(tue.toString(), 0, lastTickAt = 66 * 60_000L)
        assertFalse(AppData(timer = timer).stoppedLate(90 * 60_000L))
        assertTrue(AppData(timer = timer).stoppedLate(170 * 60_000L))
        assertEquals("先按最后一次打勾算", 66, AppData(timer = timer).guessedMinutes())
        assertFalse("一次都没打过勾的，不问", AppData(timer = timer.copy(lastTickAt = null)).stoppedLate(170 * 60_000L))
    }
    @Test fun `自重动作加重的说法读得通`() {
        val calf = newStore(); val w = tue.plusDays(1); calf.complete(w, "calf-raise", null, 20); calf.complete(w.plusWeeks(1), "calf-raise", null, 20)
        assertEquals("连续两次都做满了。可以负重 4 kg 做，从 ${plan.exercise("calf-raise").lower} 次练起。", calf.data.progression(plan.exercise("calf-raise"), w.plusWeeks(2))!!.text)
    }
}
