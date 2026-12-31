package app.gymlog

import app.gymlog.data.*
import java.time.LocalDate
import java.util.UUID
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

/** 人和数字都是编的。 */
class AdviceTest {
    private val today = day("2031-03-08")
    private fun lift(date: String) = Session(date, "d", "胸 + 背", listOf(ExerciseLog("row", "坐姿划船", sets = listOf(SetLog(30.0, 10, true), SetLog(30.0, 9, true)))))
    private fun look(kind: LookKind, date: String, state: LookState = LookState.DONE, body: BodyTest? = null, advice: Advice? = null) =
        Look(UUID.randomUUID().toString(), date, "", "样例", day(date).toEpochDay() * 86_400_000, state = state, kind = kind, body = body, advice = advice, read = true)
    private fun body(date: String) = look(LookKind.BODY, date, body = BodyTest(date, values = mapOf("weight" to 70.5, "fat" to 15.1, "fat_percent" to 21.4, "lean" to 55.4)))
    private fun written(date: String) = look(LookKind.ADVICE, date, advice = Advice("练得很稳", fix = listOf(Advice.Fix("划船太轻", "三次都轻松", "下次加 5 kg")), goals = listOf(Advice.Goal("一周练三次", "连着四周"))))
    private fun days(vararg back: Long) = back.map { lift(today.minusDays(it).toString()) }

    @Test fun `第一份等练过四天_有体测或练满四周才提醒`() {
        assertFalse(AppData().adviceDue(today))
        assertFalse(AppData(sessions = days(1, 2, 3)).adviceDue(today))
        assertFalse(AppData(sessions = days(1, 2, 3, 5)).adviceDue(today))
        assertTrue(AppData(sessions = days(1, 2, 3, 5), looks = listOf(body("2031-03-07"))).adviceDue(today))
        assertTrue(AppData(sessions = days(1, 2, 3, 28)).adviceDue(today))
        assertFalse(AppData(sessions = days(1, 2, 3), looks = listOf(body("2031-03-07"))).adviceDue(today))
    }

    @Test fun `以后满四周或新录了体测才提醒_说了不用就再等四周_正在写的不重复`() {
        val data = AppData(sessions = days(1, 3, 5, 8, 30, 33), looks = listOf(written(today.minusDays(28).toString())))
        assertTrue(data.adviceDue(today))
        assertFalse(data.copy(looks = listOf(written(today.minusDays(27).toString()))).adviceDue(today))
        assertTrue(data.copy(looks = listOf(written(today.minusDays(9).toString()), body(today.minusDays(1).toString()))).adviceDue(today))
        assertFalse(data.copy(looks = listOf(written(today.minusDays(9).toString()), body(today.minusDays(9).toString()))).adviceDue(today))
        assertFalse(data.copy(adviceSkipped = today.toString()).adviceDue(today))
        assertTrue(data.copy(adviceSkipped = today.minusDays(28).toString()).adviceDue(today))
        assertFalse(data.copy(looks = data.looks + look(LookKind.ADVICE, today.toString(), LookState.LOOKING)).adviceDue(today))
        assertFalse(data.copy(sessions = days(1, 3, 40)).adviceDue(today))
    }

    @Test fun `材料带上该带的_没核对的体测数不带`() {
        val odd = body("2031-02-08").let { it.copy(body = it.body!!.with(Metric.WEIGHT, 70.6).copy(confirmed = emptySet(), values = it.body.values + ("lean" to 45.4))) }
        val data = AppData(
            plan = Plan(days = listOf(PlanDay("d", 2, "胸 + 背", exercises = listOf(Exercise("row", "坐姿划船", sets = 3, reps = listOf(8, 12), weightType = Exercise.TOTAL, weight = listOf(30.0)))))),
            sessions = days(1, 3, 40), heightCm = 172.0, weights = listOf(WeightEntry("2031-03-01", 70.5)), looks = listOf(written("2031-02-01"), odd, body("2031-03-07")),
            supplements = listOf(Supplement("c", "肌酸")), taken = mapOf("2031-03-07" to setOf("c"), "2031-01-01" to setOf("c")),
        )
        val text = data.adviceMaterial("肩膀有点紧", today, null)
        for (part in listOf("今天是 2031-03-08", "肩膀有点紧", "坐姿划船", "周二 胸 + 背", "身高 172 cm", "2031-03-01 70.5 kg", "体脂率 21.4%", "肌酸 1 天", "划船太轻", "一周练三次", "没有腿举机", "不去户外"))
            assertTrue(part, part in text)
        assertFalse("45.4" in text)
        assertFalse("- ${data.sessions.last().date}" in text) // 四十天前练的不带
        assertTrue(data.copy(sessions = List(20) { lift(today.minusDays(it.toLong()).toString()).copy(title = "很长".repeat(3000)) }).adviceMaterial("", today, null).length <= 40_000)
        assertTrue("没有记录" in AppData().adviceMaterial("", today, null))
    }

    @Test fun `读回健身报告_缺字段照样能用_没有总评就算没写成`() {
        val waiting = look(LookKind.ADVICE, "2031-03-08", LookState.LOOKING)
        fun done(text: String) = waiting.withReply(buildJsonObject { put("id", waiting.id); put("state", "done"); put("result", AppJson.parseToJsonElement(text)) })
        val good = done("""{"headline":"练得很稳","changes":[{"title":"体脂率降了","text":"从 22.2% 到 21.4%","trend":"down","good":true}],"next_test":"4 月初早上空腹测"}""")
        assertEquals(LookState.DONE, good.state)
        assertEquals("4 月初早上空腹测", good.advice!!.nextTest)
        assertEquals("down", good.advice.changes.single().trend)
        assertEquals("你的健身报告写好了", good.news)
        for (bad in listOf("""{"headline":" "}""", """{"good":["稳"]}""", """{"headline":3}""")) {
            val failed = done(bad)
            assertTrue(bad, failed.state == LookState.FAILED && failed.retryable)
        }
    }

    @Test fun `手机日期改到以后去过_提醒不乱_不要的那份不会马上又来`() {
        val data = AppData(sessions = days(1, 3, 5, 8, 30, 33))
        assertTrue(data.copy(adviceSkipped = "2032-01-01").adviceDue(today))
        assertTrue(data.copy(looks = listOf(written("2032-01-01"))).adviceDue(today))
        assertFalse(data.copy(looks = listOf(written(today.minusDays(2).toString()), body("2032-01-01"))).adviceDue(today))
        val users = Users(java.nio.file.Files.createTempDirectory("advice").toFile()) { dir, folder -> Store(dir, folder = folder) { Plan() } }
        val writing = look(LookKind.ADVICE, today.toString(), LookState.LOOKING)
        users.store.update { data.copy(looks = listOf(writing)) }
        users.store.removeLook(writing.id)
        assertFalse(users.store.data.adviceDue(today))
        assertTrue(users.store.data.adviceDue(today.plusDays(28)) || users.store.data.trainedDates().none { it > today })
    }

    @Test fun `空的条目不要_超出的不留_坏日期的备份恢复前就拦下`() {
        val messy = Advice("稳", good = listOf(" ", "一", "二", "三", "四"), fix = listOf(Advice.Fix(), Advice.Fix("划船", "", "加 5 kg"))).tidy()
        assertEquals(listOf("一", "二", "三"), messy.good)
        assertEquals(listOf("划船"), messy.fix.map { it.title })
        for (bad in listOf(AppData(adviceSkipped = "下周"), AppData(looks = listOf(body("2031-03-07").let { it.copy(body = it.body!!.copy(date = "2031-02-30")) }))))
            assertThrows(ImportException::class.java) { parseImport(bad.toBackupText(), AppData()) }
    }

    @Test fun `没做成的时候_每种活说自己的话`() {
        fun failed(kind: LookKind) = look(kind, today.toString(), LookState.LOOKING).let { it.withReply(buildJsonObject { put("id", it.id); put("state", "failed") }).error }
        assertTrue("拍" in failed(LookKind.MOVE) && "视频" !in failed(LookKind.BODY) && "拍" !in failed(LookKind.ADVICE))
        fun old(kind: LookKind) = look(kind, today.toString(), LookState.LOOKING).let { it.onForeground(it.sentAt + LOOK_DAY_MS).error }
        assertTrue("视频" in old(LookKind.MOVE) && "视频" !in old(LookKind.BODY) && "视频" !in old(LookKind.ADVICE))
    }

    @Test fun `拿去调计划的话只带要调整的`() {
        val text = written("2031-03-08").advice!!.planRequest()
        assertTrue("划船太轻：下次加 5 kg" in text && "一周练三次" !in text)
    }
}
