package app.gymlog

import app.gymlog.data.*
import org.junit.Assert.*
import org.junit.Test

class ReportTest {
    private val muscles = Muscles(listOf("chest", "triceps"), mapOf("db-bench-press" to listOf(setOf("chest"), setOf("triceps"))))
    private val feb = Period(2028, 2)
    private val april = Period(2028, 4)

    private fun marks(vararg dates: String) = AppData(marks = dates.toSet())
    private fun done(weight: Double?, reps: Int) = SetLog(weight, reps, true)
    private fun log(id: String, vararg sets: SetLog, name: String = id, weightType: String = Exercise.TOTAL, perSide: Boolean = false, hold: Boolean = false) =
        ExerciseLog(id, name, weightType = weightType, perSide = perSide, hold = hold, sets = sets.toList())
    private fun cardio(id: String, minutes: Int?, checked: Boolean = true) =
        ExerciseLog(id, id, type = Exercise.CARDIO, minutes = minutes, sets = listOf(SetLog(done = checked)))
    private fun session(date: String, vararg logs: ExerciseLog, dayId: String = "d") = Session(date, dayId, "", logs.toList())
    private fun AppData.at(period: Period, today: String) =
        requireNotNull(report(period, day(today), muscles)) { "${period.first} 到 ${period.last} 练过，应该有报告" }

    private fun checkBars(r: Report) {
        assertEquals("第一根从报告起点开始", r.from, r.bars.first().from)
        assertEquals("最后一根画到月底或年底", r.period.last, r.bars.last().to)
        assertTrue("每根都至少占一天", r.bars.all { it.from <= it.to })
        r.bars.zipWithNext().forEach { (a, b) -> assertEquals("相邻两根之间没有重叠或漏掉的日子", a.to.plusDays(1), b.from) }
        assertEquals("每个训练日只落在一根柱子里", r.trained.size, r.bars.sumOf { it.days })
        assertEquals("按柱子加起来是报告里的总秒数", r.seconds, r.bars.sumOf { it.seconds })
    }

    @Test fun 月份和年份_含头尾_能跨年往返() {
        val leapDay = day("2028-02-29")
        assertEquals("闰日属于二月", feb, Period.monthOf(leapDay))
        assertEquals("闰年二月有二十九天", day("2028-02-01") to leapDay, feb.first to feb.last)
        assertTrue("月初和月底都在范围里", feb.first in feb && leapDay in feb)
        assertFalse("三月一日已经出范围", day("2028-03-01") in feb)
        val jan = Period(2028, 1)
        assertEquals("一月往前是去年十二月", Period(2027, 12), jan.previous())
        assertEquals("十二月往后回到一月", jan, jan.previous().next())
        assertEquals("同一年也能前后翻月", jan to Period(2028, 3), feb.previous() to feb.next())
        val year = Period.yearOf(leapDay)
        assertEquals("整年不带月份", Period(2028), year)
        assertEquals("年初和年末都含在内", day("2028-01-01") to day("2028-12-31"), year.first to year.last)
        assertTrue("十二月三十一日还在本年", year.last in year)
        assertFalse("上一年的最后一天不在本年", day("2027-12-31") in year)
        assertEquals("年报一次翻一整年", Period(2027) to Period(2029), year.previous() to year.next())
    }

    @Test fun 能翻的报告_从第一次练到今天_空月和空年也列着() {
        val data = AppData(
            sessions = listOf(session("2028-11-18", log("划船", done(8.0, 6))), session("2028-09-01", log("划船", SetLog()))),
            marks = setOf("2031-04-02"),
        )
        assertEquals("跨年按月排，最后一个月还没练也列着", listOf(Period(2028, 11), Period(2028, 12), Period(2029, 1), Period(2029, 2)),
            data.reportPeriods(day("2029-02-10"), yearly = false))
        assertEquals("中间一整年没练也能翻到", listOf(Period(2028), Period(2029), Period(2030)), data.reportPeriods(day("2030-04-01"), yearly = true))
        assertNull("空月有位置，但没有报告数据", data.report(Period(2028, 12), day("2029-02-10"), muscles))
        assertNull("只在将来有记录的年份还不能出报告", data.report(Period(2031), day("2030-04-01"), muscles))
        assertEquals("第一次只是打卡也能列出当月", listOf(april), marks("2028-04-07").reportPeriods(day("2028-04-07"), yearly = false))
    }

    @Test fun 一天都没练过_热身和计时不能单独生成报告_未来也不算() {
        val today = day("2028-04-09")
        val untouched = session("2028-04-03", log("下拉", SetLog(9.0, 8))).copy(warmUpDone = setOf("活动肩膀"))
        val future = session("2028-04-10", log("下拉", done(9.0, 8)))
        val data = AppData(priorDays = 5, sessions = listOf(untouched, future), marks = setOf("2028-04-12"),
            durations = mapOf("2028-04-06" to 180L), timer = RunningTimer("2028-04-09", 1000L))
        for (d in listOf(AppData(), data)) {
            assertNull("没有能对上日期的训练，月报为空", d.report(april, today, muscles))
            assertNull("同样不能生成年报", d.report(Period(2028), today, muscles))
            assertTrue("没有起始月份", d.reportPeriods(today, false).isEmpty())
            assertTrue("没有起始年份", d.reportPeriods(today, true).isEmpty())
        }
    }

    @Test fun 月中第一次打卡_今天没练算到昨天_连续和间歇都看日历() {
        val data = marks("2028-02-22", "2028-02-14", "2028-02-28", "2028-02-16", "2028-02-15", "2028-02-21")
        val r = data.at(feb, "2028-02-24")
        assertEquals("请求的月份随报告返回", feb, r.period)
        assertTrue("二月还没过完", r.ongoing)
        assertEquals("第一次练以前和没过完的今天都不算", day("2028-02-14") to day("2028-02-23"), r.from to r.to)
        assertEquals("只打卡也算，按日期早晚排，二十八日还没到",
            listOf("2028-02-14", "2028-02-15", "2028-02-16", "2028-02-21", "2028-02-22").map(::day), r.trained)
        assertEquals("十天里练了五天，休了五天", 10 to 5, r.days to r.rest)
        assertEquals("十四到十六连练三天，十七到二十连休四天", 3 to 4, r.streak to r.gap)
        assertEquals("十天练五天，平均每周三天半", 3.5, r.perWeek!!, 0.0)
        assertEquals("只打卡没有力量或有氧记录", 0 to 0, r.strengthDays to r.cardioDays)
        assertNull("每根柱子都是零秒，没有最长的一根", r.best)
    }

    @Test fun 今天是月底_打卡后才把今天算进去_满七天才给周平均() {
        val data = marks("2028-02-23")
        val before = data.at(feb, "2028-02-29")
        assertTrue("月底当天也在进行中", before.ongoing)
        assertEquals("今天没练，只算到二十八日", day("2028-02-28"), before.to)
        assertEquals("从二十三日到二十八日一共六天", 6, before.days)
        assertNull("六天还不到一周", before.perWeek)
        val after = data.withMark(day("2028-02-29"), true).at(feb, "2028-02-29")
        assertTrue("打过卡也要等明天这个月才过完", after.ongoing)
        assertEquals("今天打过卡就算到今天", day("2028-02-29"), after.to)
        assertEquals("七天里练了两天", 2.0, after.perWeek!!, 0.0)
        val only = marks("2028-02-29").at(feb, "2028-02-29")
        assertEquals("头一天就是今天，只算这一天", only.from, only.to)
        assertEquals("唯一一天练了，最长连练一天，间歇为零", 1 to 0, only.streak to only.gap)
        assertEquals("没有休息日", 0, only.rest)
    }

    @Test fun 过完的月份_月头和月尾的休息都算_周平均四舍五入() {
        val head = marks("2028-01-07", "2028-02-21", "2028-02-22").at(feb, "2028-03-01")
        assertFalse("到了三月，二月已经过完", head.ongoing)
        assertEquals("以前练过，二月要从一日算到闰日", feb.first to feb.last, head.from to head.to)
        assertEquals("月初连续二十天没练", 20, head.gap)
        assertEquals("整月二十九天里有二十七天休息", 29 to 27, head.days to head.rest)
        val tail = marks("2028-02-02", "2028-02-03", "2028-02-04", "2028-02-05", "2028-02-06").at(feb, "2028-03-01")
        assertEquals("最后练完到月底还休了二十三天", 23, tail.gap)
        assertEquals("二十八天练五天，每周一点二五进到一点三", 1.3, tail.perWeek!!, 0.0)
    }

    @Test fun 同一天两份内容_组数重量和有氧都相加_天数分别只记一次() {
        val bench = log("db-bench-press", done(7.5, 8), SetLog(40.0, 20), name = "哑铃卧推", weightType = Exercise.PER_HAND)
        val row = log("划船", done(6.0, 5), done(5.0, 4), SetLog(20.0, 12), perSide = true)
        val data = AppData(sessions = listOf(
            session("2028-03-31", bench),
            session("2028-04-02", bench, cardio("骑车", 12), dayId = "a"),
            session("2028-04-02", row, cardio("快走", 8), cardio("跳绳", 30, checked = false), dayId = "b"),
            session("2028-04-03", log("平板支撑", done(4.0, 24), hold = true)),
            session("2028-04-04", cardio("慢跑", null)),
            session("2028-04-10", bench, cardio("骑车", 55)),
        ), marks = setOf("2028-04-02", "2028-04-05"))
        val r = data.at(april, "2028-04-09")
        assertEquals("同日两份加日历标记仍是一天，只标记的五日也算", listOf("2028-04-02", "2028-04-03", "2028-04-04", "2028-04-05").map(::day), r.trained)
        assertEquals("卧推一组、划船两组、支撑一组", 4, r.sets)
        assertEquals("两只哑铃举了120公斤，两侧划船举了100公斤，支撑按秒不计重量", 220.0, r.kg, 0.0)
        assertEquals("二日两样都有，三日只有力量，四日只有有氧", 2 to 2, r.strengthDays to r.cardioDays)
        assertEquals("只加勾过的十二和八分钟，空着的分钟数算零", 20, r.cardioMinutes)
        assertEquals("练了哪里只看当期做过的卧推", listOf(BodyPart.CHEST to 1), r.worked.main)
        assertEquals("用传入的肌肉表也能认出顺带的部位", listOf(BodyPart.TRICEPS), r.worked.side)
        assertEquals("练了哪里也保留只打卡的那天", listOf(day("2028-04-05")), r.worked.blank)
    }

    @Test fun 只拉伸不算力量_开合跳和波比跳都算有氧() {
        fun jumps(seconds: Int) = log("jumping-jack", done(null, seconds), hold = true)
        val r = AppData(sessions = listOf(
            session("2028-04-02", log("chest-stretch", done(null, 20), hold = true)),
            session("2028-04-03", jumps(15)),
            session("2028-04-04", log("burpee", done(4.0, 5), weightType = Exercise.BODYWEIGHT)),
            session("2028-04-05", log("划船", done(8.0, 6)), jumps(25), cardio("骑车", 9)),
        )).at(april, "2028-04-10")
        assertEquals("只有五日练了力量，三到五日都有有氧", 1 to 3, r.strengthDays to r.cardioDays)
        assertEquals("只加骑车记下的分钟", 9, r.cardioMinutes)
        assertEquals("负重波比跳和划船的重量都计入", 68.0, r.kg, 0.0)
        assertEquals("开合跳多坚持了十秒也有进步", "+10 秒", GainText(r.gains.single()).change)
    }

    @Test fun 只计时也有秒数_未停止和超出起止日期的时间不加() {
        val data = marks("2028-04-02", "2028-04-04").copy(timer = RunningTimer("2028-04-04", 1000L), durations = mapOf(
            "2028-04-01" to 240L, "2028-04-02" to 180L, "2028-04-03" to 300L, "2028-04-04" to 0L,
            "2028-04-05" to 660L, "2028-04-06" to 900L,
        ))
        val r = data.at(april, "2028-04-05")
        assertEquals("二日打卡加三日只计时，一共四百八十秒", 480L, r.seconds)
        assertEquals("只有两天大于零秒，正在计时的四日还没存下时间", 2, r.timedDays)
        assertEquals("月报按天画", BarUnit.DAY, r.unit)
        assertTrue("每天一根，头尾就是同一天", r.bars.all { it.from == it.to })
        assertEquals("计时最长的三日没有打卡", day("2028-04-03") to 0, r.best!!.let { it.from to it.days })
        assertTrue("今天没练和后面的日子都画成零", r.bars.filter { it.from >= day("2028-04-05") }.all { it.days == 0 && it.seconds == 0L })
        checkBars(r)
        val today = day("2028-04-05")
        val after = data.withMark(today, true).copy(timer = RunningTimer(today.toString(), 2000L)).at(april, today.toString())
        assertEquals("今天打卡后，已经停表的六百六十秒要加上，这次还在走的不加", 1140L, after.seconds)
        assertEquals("今天也成了第三个记过时间的日子", 3, after.timedDays)
    }

    @Test fun 年底还剩多少天_三十一按天_三十二和九十一按周_九十二按月() {
        for ((first, unit, count) in listOf(
            Triple("2029-12-01", BarUnit.DAY, 31), Triple("2029-11-30", BarUnit.WEEK, 6),
            Triple("2029-10-02", BarUnit.WEEK, 14), Triple("2029-10-01", BarUnit.MONTH, 3),
        )) {
            val r = marks(first).at(Period(2029), first)
            assertEquals("从 $first 到今天只有一天", 1, r.days)
            assertEquals("从 $first 到年底决定用哪种柱子", unit, r.unit)
            assertEquals("从 $first 一直画到年底", count, r.bars.size)
            checkBars(r)
        }
    }

    @Test fun 周柱从周一开始_首尾收在范围内_秒数并列取早的() {
        val data = marks("2029-11-30", "2029-12-01", "2029-12-04", "2029-12-31").copy(durations = mapOf(
            "2029-11-30" to 90L, "2029-12-02" to 30L, "2029-12-03" to 120L, "2029-12-06" to 600L, "2029-12-31" to 900L,
        ))
        val r = data.at(Period(2029), "2029-12-06")
        assertEquals("首周只含周五到周日", day("2029-11-30") to day("2029-12-02"), r.bars.first().let { it.from to it.to })
        assertEquals("中间是完整的周一到周日", day("2029-12-03") to day("2029-12-09"), r.bars[1].let { it.from to it.to })
        assertEquals("最后一个周一恰好是年底", day("2029-12-31") to day("2029-12-31"), r.bars.last().let { it.from to it.to })
        assertEquals("未来的打卡也不能算进周柱", listOf(2, 1, 0, 0, 0, 0), r.bars.map { it.days })
        assertEquals("每周分别加秒数，今天没练，只加到昨天", listOf(120L, 120L, 0L, 0L, 0L, 0L), r.bars.map { it.seconds })
        assertEquals("两周一共四分钟", 240L, r.seconds)
        assertSame("同为两分钟，应当选首周", r.bars.first(), r.best)
        checkBars(r)
    }

    @Test fun 月柱从第一次练的那天开始_跨月累计_后面的月份留空() {
        val data = marks("2029-09-20", "2029-09-30", "2029-10-01", "2029-11-03", "2029-12-20").copy(durations = mapOf(
            "2029-09-19" to 900L, "2029-09-20" to 75L, "2029-09-30" to 90L, "2029-10-01" to 180L,
            "2029-10-20" to 60L, "2029-11-03" to 120L, "2029-11-15" to 600L, "2029-12-20" to 60L,
        ))
        val r = data.at(Period(2029), "2029-11-15")
        assertEquals("首月从二十日开始，后面从一日开始", listOf("2029-09-20", "2029-10-01", "2029-11-01", "2029-12-01").map(::day), r.bars.map { it.from })
        assertEquals("每根画到该月月底", listOf("2029-09-30", "2029-10-31", "2029-11-30", "2029-12-31").map(::day), r.bars.map { it.to })
        assertEquals("完整月、当月和未来月都按实际打卡天数", listOf(2, 1, 1, 0), r.bars.map { it.days })
        assertEquals("开始练以前的秒数和今天以后的秒数都排除", listOf(165L, 240L, 120L, 0L), r.bars.map { it.seconds })
        assertEquals("三个月一共五百二十五秒", 525L, r.seconds)
        assertSame("十月的总时间最长", r.bars[1], r.best)
        checkBars(r)
    }

    @Test fun 多组的有氧_只勾了一部分还没做完整项() {
        val partial = cardio("骑车", 16).copy(sets = listOf(SetLog(done = true), SetLog()))
        val r = AppData(sessions = listOf(session("2028-04-06", partial))).at(april, "2028-04-07")
        assertEquals("有勾过的记录，这天仍算练过", listOf(day("2028-04-06")), r.trained)
        assertEquals("这项还没做完，整项的分钟数也不能全加上", 0 to 0, r.cardioDays to r.cardioMinutes)
        assertEquals("有氧的勾不算力量组数", 0, r.sets)
    }

    @Test fun 动作涨了_以前和本月都取最好一组_显示最近做过的名字和单位() {
        fun bench(vararg sets: SetLog) = log("press", *sets, name = "卧推", weightType = Exercise.PER_HAND)
        val old = done(12.0, 9)
        val new = done(14.0, 8)
        val latest = bench(done(11.0, 6)).copy(name = "交替卧推", perSide = true)
        val data = AppData(sessions = listOf(
            session("2028-04-07", latest),
            session("2028-03-01", bench(done(12.0, 6), old, SetLog(80.0, 8))),
            session("2028-03-28", bench(done(10.0, 12))),
            session("2028-03-29", bench(done(60.0, 8)).copy(type = Exercise.CARDIO)),
            session("2028-04-03", bench(done(11.0, 16), done(14.0, 6), new, SetLog(90.0, 9))),
            session("2028-04-08", bench(SetLog(50.0, 1))),
            session("2028-04-25", bench(done(80.0, 9)).copy(hold = true)),
        ))
        val g = data.at(april, "2028-04-11").gains.single()
        assertEquals("同一个动作只列一次", "press", g.id)
        assertEquals("从月初以前所有同种记录里挑最好的一组", old, g.old)
        assertEquals("先比重量，同重量再比次数，只看本月已经勾过的组", new, g.new)
        assertTrue("次数少一次，重量仍然涨了", g.byWeight)
        assertSame("最近做过的那份保留着每只重量和分侧，而最好成绩在三日", latest, g.log)
        assertEquals("展示名称也用最近一次的", "交替卧推", g.name)
        val nextMonth = data.withSession(session("2028-05-02", bench(done(100.0, 6))))
        val closed = nextMonth.at(april, "2028-05-20").gains
        assertTrue("五月回看四月，四月最后做的是按秒的且只做过一天，五月的成绩不能带进来", closed.isEmpty())
    }

    @Test fun 每只换总重_次数换秒数_只跟最近用同种记法的成绩比() {
        val hand = log("press", done(8.0, 8), weightType = Exercise.PER_HAND)
        val total = log("press", done(16.0, 8), weightType = Exercise.TOTAL)
        fun core(reps: Int, hold: Boolean) = log("core", done(null, reps), weightType = Exercise.BODYWEIGHT, hold = hold)
        val data = AppData(sessions = listOf(
            session("2028-03-04", hand, core(15, hold = true)), session("2028-03-20", core(80, hold = false)),
            session("2028-04-01", hand, core(100, hold = false)), session("2028-04-06", total, core(30, hold = true)),
        ))
        val gains = data.at(april, "2028-04-10").gains
        assertEquals("每只八公斤换成总重十六公斤，不能说重量翻倍", listOf("core"), gains.map { it.id })
        val timed = gains.single()
        assertEquals("历史的八十次和本月的一百次都不能和秒数比", 15 to 30, timed.old.reps to timed.new.reps)
        assertTrue("界面要知道这是多坚持了几秒", timed.log.hold && !timed.byWeight)
        val next = data.withSession(session("2028-04-09", log("press", done(18.0, 5))))
        val press = next.at(april, "2028-04-10").gains.first { it.id == "press" }
        assertEquals("没有更早的总重，只跟第一次记总重的那天比", done(16.0, 8) to done(18.0, 5), press.old to press.new)
    }

    @Test fun 没有往期成绩_第一次当天两份合起来取最好_只做一天不算涨() {
        val first = AppData(sessions = listOf(
            session("2028-04-02", log("row", done(10.0, 9)), dayId = "a"),
            session("2028-04-02", log("row", done(12.0, 4)), dayId = "b"),
        ))
        assertTrue("同一天换过内容也只有一天，不能拿同日的两份互相比", first.at(april, "2028-04-08").gains.isEmpty())
        val latest = log("row", done(12.0, 5), name = "单侧划船", perSide = true)
        val data = first.copy(sessions = first.sessions + listOf(
            session("2028-04-07", latest, dayId = "a"), session("2028-04-07", log("row", done(12.0, 6)), dayId = "b"),
        ))
        val g = data.at(april, "2028-04-08").gains.single()
        assertEquals("第一次当天最好的是十二公斤四次", done(12.0, 4), g.old)
        assertEquals("后一天两份里取更好的六次", done(12.0, 6), g.new)
        assertFalse("重量相同，涨的是次数", g.byWeight)
        assertSame("同日没记时分，名称和单位沿用动作历史里排在前面的一份", latest, g.log)
    }

    @Test fun 器械动作从第一次填重量的那天比_往期空着的也跳过() {
        val first = done(24.0, 8)
        val next = done(28.0, 6)
        for (blankDate in listOf("2028-04-02", "2028-03-22")) {
            val data = AppData(sessions = listOf(
                session(blankDate, log("自选划船", done(null, 12))),
                session("2028-04-06", log("自选划船", first)),
                session("2028-04-09", log("自选划船", next)),
            ))
            val gain = data.at(april, "2028-04-10").gains.single()
            assertEquals("从填过的二十四公斤开始比", first to next, gain.old to gain.new)
            assertTrue("只填过一次重量还不能算进步", data.at(april, "2028-04-07").gains.isEmpty())
        }
    }

    @Test fun 同一天的零公斤和空白要分开_从未填过重量仍比次数() {
        val data = AppData(sessions = listOf(
            session("2028-03-22", log("零公斤", done(null, 18), done(0.0, 4)), log("这次没填", done(0.0, 5)),
                log("按次数", done(null, 7), SetLog(16.0, 5))),
            session("2028-04-07", log("零公斤", done(null, 20), done(0.0, 6)), log("这次没填", done(null, 15)),
                log("按次数", done(null, 10))),
        ))
        val gains = data.at(april, "2028-04-10").gains.associateBy { it.id }
        assertEquals("本次没填重量，不能和以前的零公斤比次数", setOf("零公斤", "按次数"), gains.keys)
        assertEquals(done(0.0, 4) to done(0.0, 6), gains.getValue("零公斤").let { it.old to it.new })
        assertEquals("没勾的重量不参与比较", "+3 次", GainText(gains.getValue("按次数")).change)
    }

    @Test fun 持平_减重多做_同重少做_没勾和有氧都不算涨() {
        val ride = cardio("骑车", 5).copy(sets = listOf(done(null, 5)))
        val data = AppData(sessions = listOf(
            session("2028-03-23", log("持平", done(10.0, 8)), log("减重", done(12.0, 6)), log("少做", done(8.0, 8)),
                log("没勾", done(4.0, 3)), log("空重", done(null, 8)), ride),
            session("2028-04-05", log("持平", done(10.0, 8)), log("减重", done(10.0, 20)), log("少做", done(8.0, 7)),
                log("没勾", SetLog(20.0, 30)), log("空重", done(0.0, 8)), ride.copy(sets = listOf(done(null, 15)))),
        ))
        assertTrue("重量下降不能用次数抵，只填过一次零公斤也没法比，有氧不比组成绩", data.at(april, "2028-04-12").gains.isEmpty())
    }

    @Test fun 加重排在加次数前面_分别按比例_并列按名字和编号() {
        fun change(id: String, name: String, old: SetLog, new: SetLog, kind: String = Exercise.TOTAL): Pair<ExerciseLog, ExerciseLog> {
            val before = log(id, old, name = name, weightType = kind)
            return before to before.copy(sets = listOf(new))
        }
        val changes = listOf(
            change("down", "下拉", done(40.0, 8), done(60.0, 5)),
            change("reps", "卷腹", done(0.0, 15), done(null, 30), Exercise.BODYWEIGHT),
            change("up-b", "上拉", done(8.0, 5), done(12.0, 5)),
            change("load", "双杠", done(null, 10), done(2.0, 4), Exercise.BODYWEIGHT),
            change("load-zero", "引体", done(0.0, 5), done(1.0, 3), Exercise.BODYWEIGHT),
            change("fast", "俯卧撑", done(null, 3), done(0.0, 9), Exercise.BODYWEIGHT),
            change("up-a", "上拉", done(6.0, 5), done(9.0, 3)),
            change("double", "弯举", done(4.0, 5), done(8.0, 4)),
            change("start", "提踵", done(null, 0), done(null, 2), Exercise.BODYWEIGHT),
        )
        val data = AppData(sessions = listOf(
            Session("2028-03-21", "d", "", changes.map { it.first }), Session("2028-04-04", "d", "", changes.map { it.second }),
        ))
        val gains = data.at(april, "2028-04-12").gains
        assertEquals("首次负重最前，重量翻倍在涨一半之前，同比分别按名字和编号排",
            listOf("load", "load-zero", "double", "up-a", "up-b", "down", "start", "fast", "reps"), gains.map { it.id })
        assertEquals("空重量和零公斤开始负重都属于加重，次数涨得再多也排在所有加重后面", listOf(true, true, true, true, true, true, false, false, false), gains.map { it.byWeight })
    }

    @Test fun 跨年用上月的周平均_两段都完整才比较() {
        val jan = Period(2029, 1)
        val data = marks("2028-12-01", "2028-12-11", "2028-12-24", "2029-01-04", "2029-01-20")
        assertEquals("上个月三十一天里练了三天", 0.7, data.at(jan, "2029-02-01").previousPerWeek!!, 0.0)
        assertNull("一月最后一天还没过完", data.at(jan, "2029-01-31").previousPerWeek)
        assertNull("最后一天已经练过，仍要等这个月过完", data.withMark(day("2029-01-31"), true).at(jan, "2029-01-31").previousPerWeek)
        assertNull("上个月中途才开始练，上个月不完整", marks("2028-12-02", "2029-01-04").at(jan, "2029-02-01").previousPerWeek)
        assertNull("本月中途才开始，本月也不完整", marks("2029-01-04").at(jan, "2029-02-01").previousPerWeek)
        assertEquals("上个月完整但一次没练，周平均是零", 0.0, marks("2028-11-20", "2029-01-04", "2029-01-20").at(jan, "2029-02-01").previousPerWeek!!, 0.0)
        assertEquals("两个月练得一样多也给出上月的周平均", 0.2, marks("2028-12-01", "2029-01-04").at(jan, "2029-02-01").previousPerWeek!!, 0.0)
    }

    @Test fun 年报跟去年比_只算各自年内的打卡天数() {
        val year = Period(2029)
        val lastYear = (1L..59L).map { day("2028-01-01").plusDays(it).toString() }
        val data = AppData(marks = lastYear.toSet() + setOf("2027-12-31", "2028-12-31", "2029-01-01", "2029-04-11", "2029-12-31"))
        val r = data.at(year, "2030-01-01")
        assertEquals("完整的年报从元旦算到年底", year.first to year.last, r.from to r.to)
        assertEquals("闰年的三百六十六天里练了六十天", 1.1, r.previousPerWeek!!, 0.0)
        assertEquals("每 7 天平均练 0.1 天，去年是 1.1 天", r.frequency)
        assertNull("十二月三十一日仍然不能跟去年比", data.at(year, "2029-12-31").previousPerWeek)
        assertNull("去年一月二日才开始练，差一天也不算完整", data.withMark(day("2027-12-31"), false).at(year, "2030-01-01").previousPerWeek)
    }
}
