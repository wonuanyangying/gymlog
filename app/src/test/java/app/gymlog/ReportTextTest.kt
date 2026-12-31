package app.gymlog

import app.gymlog.data.*
import app.gymlog.system.sameReportPhoto
import java.nio.file.Files
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class ReportTextTest {
    private val muscles = Muscles(listOf("chest", "triceps", "midBack", "lats"), mapOf(
        "db-bench-press" to listOf(setOf("chest"), setOf("triceps")),
        "seated-row" to listOf(setOf("midBack"), emptySet()),
    ))
    private fun marks(vararg dates: String) = AppData(marks = dates.toSet())
    private fun log(id: String, sets: Int) = ExerciseLog(id, id, sets = List(sets) { SetLog(reps = 6, done = true) })
    private fun AppData.at(period: Period, today: String) = report(period, day(today), muscles)!!

    @Test fun 只提醒刚结束的月份_正在看的和更早的都不抵消() {
        val july = Period(2032, 7)
        val today = day("2032-08-01")
        val data = marks("2032-05-02", "2032-07-21", "2032-08-01")
        assertEquals(july, data.reportNotice(today))
        assertEquals(july, data.copy(seenReportMonth = "旧备份里填错了").reportNotice(today))
        assertEquals("7 月的月报出来了", july.noticeTitle)
        assertSame(data, data.seenReport(Period(2032, 8), today))
        assertSame(data, data.seenReport(Period(2032, 6), today))
        assertNull(data.copy(marks = data.marks - "2032-07-21").reportNotice(today))
        val seen = data.seenReport(july, today)
        assertEquals("2032-07", seen.seenReportMonth)
        assertNull(seen.reportNotice(today.plusDays(18)))
        assertEquals(Period(2032, 8), seen.reportNotice(day("2032-09-01")))
        assertNull(seen.reportNotice(day("2032-06-01")))
    }

    @Test fun 十二月有打勾才提醒年报_只计时和未来的标记不算() {
        val jan = day("2034-01-01")
        val data = marks("2033-10-31", "2034-02-01").copy(durations = mapOf("2033-12-12" to 100L))
        assertNull(data.reportNotice(jan))
        val trained = data.copy(sessions = listOf(Session("2033-12-29", "d", "", listOf(log("seated-row", 1)))))
        val year = trained.reportNotice(jan)!!
        assertEquals(Period(2033), year)
        assertEquals("2033 年的年报出来了", year.noticeTitle)
        assertSame(trained, trained.seenReport(Period(2033, 12), jan))
        assertNull(trained.seenReport(year, jan).reportNotice(jan))
    }

    @Test fun 旧版没写看过的月份_关掉后重开只多这一个字段() {
        val dir = Files.createTempDirectory("report-upgrade").toFile()
        try {
            val old = marks("2030-08-04").copy(plan = builtInPlan, builtInPlan = Store.BUILT_IN_PLAN,
                sessions = listOf(Session("2030-08-06", "d", "", listOf(log("db-bench-press", 2)))),
                taken = mapOf("2030-08-04" to setOf("creatine")), durations = mapOf("2030-08-06" to 600L))
            val backup = old.toBackupText()
            assertFalse(backup.contains("seenReportMonth"))
            dir.resolve("gymlog.json").writeText(backup)
            fun open() = Store(dir) { builtInPlan }
            val first = open()
            val today = day("2030-09-03")
            val notice = first.data.reportNotice(today)!!
            assertEquals(Period(2030, 8), notice)
            assertTrue(first.update { it.seenReport(notice, today) })
            first.close()
            val again = open().data
            assertEquals(old.copy(seenReportMonth = "2030-08"), again)
            assertNull(again.reportNotice(today))
            assertEquals(again, parseBackup(again.toBackupText()))
        } finally { dir.deleteRecursively() }
    }

    @Test fun 日期写实际统计范围_月中起步和未结束可以同时说明() {
        val dates = marks("2032-02-19", "2032-02-21")
        val feb = Period(2032, 2)
        val active = dates.at(feb, "2032-02-25")
        assertEquals("2032.2.19 – 2.24", active.dateRange)
        assertEquals("2032 年 2 月 19 日至2 月 24 日", active.spokenRange)
        assertEquals("从 2 月 19 日开始算，这个月还没过完", active.dateNote)
        assertEquals("从 2 月 19 日开始算，今年还没过完", dates.at(Period(2032), "2032-02-21").dateNote)
        assertEquals("从 2 月 19 日开始算", dates.at(feb, "2032-03-01").dateNote)
        assertEquals("", dates.withMark(day("2032-01-05"), true).at(feb, "2032-03-01").dateNote)
        assertEquals("2032 年 2 月", feb.label)
    }

    @Test fun 元旦翻到空的月报和年报_只说还没练() {
        val today = day("2034-01-01")
        fun empty(period: Period) = period.emptyReportText(ongoing = today in period)
        assertEquals("今年还没练", empty(Period(2034)))
        assertEquals("这个月还没练", empty(Period(2034, 1)))
        assertEquals("这一年没有练", empty(Period(2033)))
        assertEquals("这个月没有练", empty(Period(2033, 12)))
    }

    @Test fun 年报只有一个训练月就给日历_多个训练月保留中间的空月() {
        val year = Period(2031)
        val today = day("2031-08-01")
        val one = marks("2031-04-02", "2031-04-30")
        assertEquals(listOf(YearMonth.of(2031, 4)), one.at(year, today.toString()).calendarMonths(today))
        val two = one.withMark(day("2031-06-07"), true)
        assertEquals((4..8).map { YearMonth.of(2031, it) }, two.at(year, today.toString()).calendarMonths(today))
        assertEquals(YearMonth.of(2031, 6), year.monthIn(two.trainedDates() + day("2031-09-07"), today))
        assertEquals(YearMonth.of(2030, 12), Period(2030).monthIn(emptySet(), today))
    }

    @Test fun 重量换吨_小于一辆不比_很小的重量也不写零() {
        assertNull(reportTons(0.0))
        assertEquals("不到 0.01 吨", reportTons(.3))
        assertEquals("0.01 吨", reportTons(8.0))
        assertEquals("26.4 吨", reportTons(26400.0))
        assertNull(reportCars(1499.9))
        assertEquals(1L, reportCars(1500.0))
        assertEquals(18L, reportCars(26400.0))
    }

    @Test fun 吨数按十吨和百吨换精度_四舍五入后去掉末尾的零() {
        assertEquals("607 吨", reportTons(606840.0))
        assertEquals("101 吨", reportTons(100500.0))
        assertEquals("100 吨", reportTons(100000.0))
        assertEquals("100 吨", reportTons(99950.0))
        assertEquals("34.6 吨", reportTons(34550.0))
        assertEquals("10 吨", reportTons(10000.0))
        assertEquals("7.46 吨", reportTons(7455.0))
        assertEquals("2.5 吨", reportTons(2500.0))
        assertEquals("0.01 吨", reportTons(5.0))
    }

    @Test fun 相册文件名_第一个用户只写年月_其他人用清理后的昵称() {
        val month = Period(2027, 6)
        val year = Period(2027)
        val first = User(Users.FIRST, "改过的昵称")
        val other = User(8, "  小/明*?  ")
        assertEquals("健身打卡 2027年6月.png", month.albumFileName(first))
        assertEquals("健身打卡 2027年.png", year.albumFileName(first))
        assertEquals("健身打卡 2027年6月 小明.png", month.albumFileName(other))
        assertEquals("健身打卡 2027年 小明.png", year.albumFileName(other))
        assertEquals("健身打卡 2027年 8.png", year.albumFileName(other.copy(name = "/\\:*?\"<>|\n")))
        assertEquals("健身打卡 2027年 8.png", year.albumFileName(other.copy(name = "/　/")))
        assertEquals("健身打卡 2027年 阿禾 (1).png", year.albumFileName(other.copy(name = "阿禾 (1)")))
        assertEquals("健身打卡 2027年 阿禾.png.png", year.albumFileName(other.copy(name = "阿禾.png")))
    }

    @Test fun 相册只替换本人上次那张_能区分同名照片和系统加的序号() {
        val stem = "健身打卡 2027年6月 小明"
        assertTrue(sameReportPhoto(51, "$stem (1).png", 51, stem))
        assertFalse(sameReportPhoto(52, "$stem.png", 51, stem))
        assertFalse(sameReportPhoto(51, "另存的长图.png", 51, stem))
        assertFalse(sameReportPhoto(51, "$stem.png", -1, stem))
        assertTrue(sameReportPhoto(51, "$stem (1).png", 51, "$stem (1)"))
        assertTrue(sameReportPhoto(51, "$stem (1) (1).png", 51, "$stem (1)"))
        assertTrue(sameReportPhoto(51, "$stem (2).png", null, stem))
    }

    @Test fun 默认打开最近有内容的报告_手动翻页可以落在空月但不能越界() {
        val today = day("2033-02-03")
        val data = marks("2032-09-20", "2032-12-05")
        val latest = data.trainedDates().max()
        val months = data.reportPeriods(today, false)
        assertEquals(Period(2032, 12), months.reportAt(false, null, latest))
        assertEquals(Period(2033, 1), months.reportAt(false, YearMonth.of(2033, 1), latest))
        assertEquals(months.last(), months.reportAt(false, YearMonth.of(2033, 4), latest))
        assertEquals(months.first(), months.reportAt(false, YearMonth.of(2030, 1), latest))
        assertEquals(Period(2032), data.reportPeriods(today, true).reportAt(true, null, latest))
        assertEquals(Period(2033, 2), emptyList<Period>().reportAt(false, null, today))
    }

    @Test fun 长短月都按每七天比_两个月都完整才写上个月() {
        val feb = Period(2034, 2)
        val dates = generateSequence(feb.previous().first) { it.plusDays(1) }.takeWhile { it <= feb.last }
            .filter { it.dayOfWeek.value in 2..5 }.map { it.toString() }.toSet()
        val data = AppData(marks = dates + "2033-12-31")
        assertEquals("每 7 天平均练 4 天，上个月是 3.8 天", data.at(feb, "2034-03-01").frequency)
        assertEquals("每 7 天平均练 4 天", data.at(feb, "2034-02-28").frequency)
        assertEquals("", marks("2034-02-27").at(feb, "2034-02-28").frequency)
    }

    @Test fun 只给计过时的日子画柱子_周标签写起始日() {
        val data = marks("2031-03-01", "2031-03-04", "2031-03-08").copy(durations = mapOf("2031-03-04" to 45L, "2031-03-08" to 5460L))
        val report = data.at(Period(2031, 3), "2031-04-01")
        assertEquals("3 天里有 2 天计了时", report.timingNote(data.durations))
        assertEquals(listOf("4日，45 秒", "8日，1 小时 31 分"), report.timeBars.map { it.timeLabel(report.unit) })
        val full = data.copy(durations = data.durations + ("2031-03-01" to 10L))
        assertNull(full.at(report.period, "2031-04-01").timingNote(full.durations))
        val week = TimeBar(day("2031-05-05"), day("2031-05-11"), 2, 0)
        assertEquals("5/5", week.axisLabel(BarUnit.WEEK))
        assertEquals("5 月 5 日至5 月 11 日，没记时长", week.timeLabel(BarUnit.WEEK))
        assertEquals("5月", week.axisLabel(BarUnit.MONTH))
    }

    @Test fun 没打卡但补了时长_不冒充打卡日计了时() {
        val data = marks("2031-03-02", "2031-03-04").copy(durations = mapOf("2031-03-03" to 600L, "2031-03-04" to 75L))
        val r = data.at(Period(2031, 3), "2031-04-01")
        assertEquals(2, r.timedDays)
        assertEquals("2 天里有 1 天计了时。另有 1 天只计了时，也算进了总时长", r.timingNote(data.durations))
    }

    @Test fun 时长卡片只有每个打卡日都计了时才写一共练了() {
        val data = marks("2035-06-02", "2035-06-05", "2035-06-08")
        fun label(vararg dates: String): String {
            val timed = data.copy(durations = dates.associateWith { 90L })
            return timed.at(Period(2035, 6), "2035-07-01").timeTotalLabel(timed.durations)
        }
        assertEquals("1 天计了时", label("2035-06-02"))
        assertEquals("3 天计了时", label("2035-06-02", "2035-06-05", "2035-06-06"))
        assertEquals("一共练了", label("2035-06-02", "2035-06-05", "2035-06-08"))
    }

    @Test fun 有进步的动作超过五个才提示剩下的个数() {
        assertNull(moreGainsText(4))
        assertNull(moreGainsText(5))
        assertEquals("另外 1 个动作也有进步", moreGainsText(6))
        assertEquals("另外 4 个动作也有进步", moreGainsText(9))
    }

    @Test fun 人体按组数开方上色_顺带的留浅橙_左右一致() {
        val data = marks("2032-04-04").copy(sessions = listOf(
            Session("2032-04-08", "d", "", listOf(log("db-bench-press", 4), log("seated-row", 1), log("unlisted", 2))),
        ))
        val worked = data.at(Period(2032, 4), "2032-05-01").worked
        val heat = ReportMuscles(worked, muscles.groups)
        val half = floatArrayOf(.95f, .5f, .75f, 0f)
        assertArrayEquals(half + half, heat.lit, .0001f)
        assertEquals(listOf("胸", "背", "大臂后侧"), heat.parts.take(3).map { it.name })
        assertEquals(listOf("4 组", "1 组", "顺带 4 组"), heat.parts.take(3).map { it.count })
        assertEquals(.5f, heat.parts[1].tint, .0001f)
        assertTrue(heat.parts.drop(3).all { it.light == 0f && it.count == "可能没练到" })
        assertTrue(heat.summary.contains("胸可能练得最多"))
        assertTrue(worked.notes(false).any { it.contains("只打了卡") })
        assertTrue(worked.notes(false).any { it.contains("unlisted") })
        val blank = marks("2032-04-03").at(Period(2032, 4), "2032-05-01")
        assertTrue(ReportMuscles(blank.worked, muscles.groups).lit.all { it == 0f })
    }

    private fun musclesExcept(vararg missed: BodyPart, ongoing: Boolean = false, unsure: Boolean = false): ReportMuscles {
        val did = BodyPart.entries.filter { !it.small && it !in missed }.map { part ->
            val sets = when (part) { BodyPart.CHEST -> 5; BodyPart.BICEPS -> 2; else -> 3 }
            Worked.Did(setOf(part.muscles.first()), emptySet(), sets)
        }
        val unknown = if (unsure) listOf("动作甲") else emptyList()
        val worked = Worked(did, 1, did.sumOf { it.sets }, emptySet(), 0, unknown, emptyList(), emptyList())
        return ReportMuscles(worked, muscles.groups, ongoing)
    }

    @Test fun 有没练到的部位就点名_超过两个只说练得最多的() {
        val most = "主练部位里，胸练得最多，5 组。"
        assertEquals(most + "腹没练到。", musclesExcept(BodyPart.ABS).summary)
        assertEquals(most + "腹、小腿没练到。", musclesExcept(BodyPart.ABS, BodyPart.CALVES).summary)
        assertEquals(most, musclesExcept(BodyPart.ABS, BodyPart.CALVES, BodyPart.BACK).summary)
        assertEquals(most + "大臂前侧最少，2 组。", musclesExcept().summary)
    }

    @Test fun 部位清单和小结都说还没练到_记录不全时保留可能() {
        val current = musclesExcept(BodyPart.ABS, ongoing = true)
        assertEquals("还没练到", current.parts.single { it.name == "腹" }.count)
        assertTrue(current.summary.endsWith("腹还没练到。"))
        val unsure = musclesExcept(BodyPart.ABS, ongoing = true, unsure = true)
        assertEquals("可能还没练到", unsure.parts.single { it.name == "腹" }.count)
        assertTrue(unsure.summary.endsWith("腹可能还没练到。"))
    }

    @Test fun 报告没画人体时_有氧拉伸和未知动作直接说() {
        fun worked(vararg logs: ExerciseLog) = AppData(sessions = listOf(Session("2033-05-09", "d", "", logs.toList())))
            .at(Period(2033, 5), "2033-06-01").worked
        val walk = log("跑步机", 1).copy(type = Exercise.CARDIO, minutes = 38)
        assertEquals(listOf("有氧一共 38 分钟，主要练心肺。"), worked(walk).notes(listDates = false, bodyShown = false))
        assertEquals(listOf("有氧主要练心肺。"), worked(walk.copy(minutes = null)).notes(listDates = false, bodyShown = false))
        val other = worked(log("拉伸", 1), log("动作甲", 1))
        assertEquals(listOf("拉伸是为了活动和放松，不专门练哪个部位。", "“动作甲”看不出练的是哪里。"),
            other.notes(listDates = false, bodyShown = false))
        val mixed = worked(walk, log("拉伸", 1), log("动作甲", 1), log("db-bench-press", 1))
        assertEquals(listOf("有氧 38 分钟没画上去，它主要练心肺。", "拉伸没画上去，那是活动和放松，不专门练哪个部位。",
            "“动作甲”看不出练的是哪里，没画上去。"), mixed.notes(listDates = false))
    }

    @Test fun 进步写对每只哑铃_次数和坚持的秒数不混() {
        val hand = log("db-bench-press", 1).copy(weightType = Exercise.PER_HAND)
        fun text(log: ExerciseLog, weight: Boolean) = GainText(Gain(log.exerciseId, log.name, log, SetLog(5.0, 6), SetLog(7.5, 9), weight))
        assertEquals(listOf("每只", "5", "7.5", "+2.5 kg"), text(hand, true).run { listOf(each, before, after, change) })
        assertEquals(listOf("每只 7.5 kg", "+3 次"), text(hand, false).run { listOf(each, change) })
        assertEquals("+3 秒", text(hand.copy(hold = true), false).change)
    }
}
