package app.gymlog

import app.gymlog.data.*
import java.io.File
import java.util.UUID
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** 这里的人和数字都是编的，只保证互相算得上。 */
class BodyTestTest {
    @get:Rule val temp = TemporaryFolder()
    private val start = 1_900_000_000_000L
    private val numbers = mapOf("weight" to 70.5, "lean" to 55.4, "fat" to 15.1, "fat_percent" to 21.4, "muscle" to 31.0, "bmi" to 23.8, "height" to 172.0, "basal" to 1567.0)
    private fun test(date: String = "2031-03-08", change: Map<String, Double> = emptyMap()) = BodyTest(date, values = numbers + change)
    private fun row(test: BodyTest, sentAt: Long = start) =
        Look(UUID.randomUUID().toString(), test.date, "", "体测单", sentAt, state = LookState.DONE, kind = LookKind.BODY, frameCount = 1, body = test)

    private fun reply(values: String, more: String = "") = AppJson.parseToJsonElement(
        """{"seen":"full","is_report":true,"date":"2031-03-08","time":"20:20","unsure":[],"film":"","values":[$values]$more}""",
    ).jsonObject
    private fun item(id: String, value: Any, low: Any = 0, high: Any = 0) = """{"item":"$id","printed":"$value","value":$value,"low":$low,"high":$high}"""

    @Test fun `数字互相对得上就不用核对_四舍五入的那点差不算错`() {
        assertEquals(emptyList<Metric>(), test().doubts())
        // 三个数都往同一头舍，体重和两项之和最多差 0.2
        assertEquals(emptyList<Metric>(), test(change = mapOf("weight" to 70.7, "fat_percent" to 21.4)).doubts())
        assertEquals(emptyList<Metric>(), BodyTest("2031-03-08", values = mapOf("weight" to 70.5)).doubts())
    }

    @Test fun `读错一个数_只标真正可疑的那个`() {
        assertEquals(listOf(Metric.LEAN), test(change = mapOf("lean" to 56.4, "basal" to 0.0)).doubts().filter { it != Metric.BASAL })
        assertEquals(listOf(Metric.FAT_PERCENT), test(change = mapOf("fat_percent" to 27.4)).doubts())
        assertEquals(listOf(Metric.BMI), test(change = mapOf("bmi" to 28.8)).doubts().filter { it != Metric.HEIGHT })
        // 体脂肪错了，两条式子都不成立；基础代谢证明去脂体重没错，体重由身高和 BMI 证明
        assertEquals(listOf(Metric.FAT_PERCENT, Metric.FAT), test(change = mapOf("fat" to 16.6)).doubts())
        // 小数点丢了，超出可能的范围
        assertEquals(listOf(Metric.MUSCLE), test(change = mapOf("muscle" to 310.0)).doubts())
    }

    @Test fun `体重看错一公斤_体重也要标_不能只怪去脂体重`() {
        // 对的是 70.5 = 55.4 + 15.1。看成 71.4 以后，体脂率那条照样成立，不能因此就当体重没错
        val sheet = BodyTest("2031-03-08", values = mapOf("weight" to 71.4, "lean" to 55.4, "fat" to 15.1, "fat_percent" to 21.4))
        assertTrue(Metric.WEIGHT in sheet.doubts())
    }

    @Test fun `两万张正常的单子一张都不误报`() {
        val random = kotlin.random.Random(7)
        fun round(v: Double, digits: Int = 1) = Metric.entries.first { it.digits == digits }.text(v).toDouble()
        repeat(20_000) {
            val height = random.nextDouble(150.0, 195.0)
            val weight = random.nextDouble(17.5, 33.0) * height * height / 10_000
            val fat = weight * random.nextDouble(.08, .42)
            val sheet = BodyTest("2031-03-08", values = mapOf("height" to round(height, 0), "weight" to round(weight), "fat" to round(fat), "lean" to round(weight - fat),
                "fat_percent" to round(fat / weight * 100), "bmi" to round(weight / height / height * 10_000), "basal" to round(370 + 21.6 * (weight - fat), 0)))
            assertEquals("${sheet.values}", emptyList<Metric>(), sheet.doubts())
        }
    }

    @Test fun `AI 说看不清的那个数要他核对_少了小数点也先记着让他改`() {
        val words = reply(item("weight", 70.5) + "," + item("lean", 55.4) + "," + item("muscle", 31), ""","unsure":["骨骼肌那一格反光，看不清是 31 还是 37","去脂体重有折痕"]""")
        assertEquals(listOf(Metric.MUSCLE, Metric.LEAN), readBodyTest(words, "2031-03-09")!!.doubts())
        assertEquals(listOf(Metric.WEIGHT), readBodyTest(reply(item("weight", 705)), "2031-03-09")!!.doubts())
        // 五段的数没法验算，不像人的直接不要
        val limbs = readBodyTest(reply(listOf(item("weight", 70.5), item("left_arm_muscle", 29), item("right_arm_muscle", 2.9), item("trunk_fat_percent", 191)).joinToString(",")), "2031-03-09")!!
        assertEquals(setOf("weight", "right_arm_muscle"), limbs.values.keys)
    }

    @Test fun `和上一份隔得不久却差得离谱_也要看一眼_核对过就不再问`() {
        val before = test("2031-02-10")
        val light = BodyTest("2031-03-08", values = mapOf("weight" to 58.0, "muscle" to 30.5))
        assertEquals(listOf(Metric.WEIGHT), light.doubts(before))
        assertEquals(emptyList<Metric>(), light.confirm(listOf(Metric.WEIGHT)).doubts(before))
        assertEquals(emptyList<Metric>(), light.doubts(test("2030-09-10")))
        assertEquals(emptyList<Metric>(), light.with(Metric.WEIGHT, 58.2).doubts(before))
        assertNull(light.with(Metric.MUSCLE, null)[Metric.MUSCLE])
    }

    @Test fun `读回来的数_认编号去重复_范围和日期不对就不要`() {
        val got = readBodyTest(reply(listOf(item("weight", 70.5, 58.0, 78.4), item("weight", 7.05), item("fat", 15.1, 9, 9), item("left_arm_muscle", 2.9), item("heart", 60),
            item("fat_control", -3.2), """{"item":"muscle","value":"31"}""", """{"item":"water","value":"很多"}""").joinToString(",")), "2031-03-09")!!
        assertEquals(mapOf("weight" to 70.5, "fat" to 15.1, "left_arm_muscle" to 2.9, "fat_control" to -3.2, "muscle" to 31.0), got.values)
        assertEquals(mapOf("weight" to listOf(58.0, 78.4)), got.ranges)
        assertEquals("2031-03-08" to "20:20", got.date to got.time)
        assertEquals(0, got.side(Metric.WEIGHT))
        assertEquals(1, got.copy(ranges = mapOf("weight" to listOf(50.0, 60.0))).side(Metric.WEIGHT))
        assertNull(got.side(Metric.FAT))
        // 日期读错成以后的、没印的，都用发照片那天
        for (bad in listOf("2031-03-10", "", "2031-13-40", "1931-03-08"))
            assertEquals("2031-03-09", readBodyTest(JsonObject(reply(item("weight", 70)) + ("date" to JsonPrimitive(bad))), "2031-03-09")!!.date)
        assertEquals("", readBodyTest(JsonObject(reply(item("weight", 70)) + ("time" to JsonPrimitive("晚上"))), "2031-03-09")!!.time)
    }

    @Test fun `不是体测单或没读出体重_说清楚原因_不记进去`() {
        val look = Look(UUID.randomUUID().toString(), "2031-03-08", "", "体测单", start, state = LookState.LOOKING, kind = LookKind.BODY, frameCount = 1)
        fun done(result: JsonObject) = look.withReply(buildJsonObject { put("id", look.id); put("state", "done"); put("result", result) })
        val receipt = done(JsonObject(reply(item("weight", 70.5)) + ("is_report" to JsonPrimitive(false))))
        assertEquals(LookState.FAILED, receipt.state)
        assertTrue("不像体测单" in receipt.error && !receipt.retryable && receipt.body == null)
        val blurred = done(JsonObject(reply(item("fat", 15.1)) + ("film" to JsonPrimitive("右边反光，换个方向。"))))
        assertTrue("没读出体重" in blurred.error && "右边反光" in blurred.error)
        val good = done(reply(item("weight", 70.5)))
        assertEquals(LookState.DONE, good.state)
        assertEquals(70.5, good.body!![Metric.WEIGHT]!!, 0.0)
        assertFalse(good.needsFrames || good.read)
    }

    private fun store(vararg looks: Look, change: AppData.() -> AppData = { this }): Store {
        val users = Users(temp.newFolder()) { dir, folder -> Store(dir, folder = folder) { Plan() } }
        assertTrue(users.store.update { it.copy(looks = looks.toList(), heightCm = null).change() })
        return users.store
    }

    @Test fun `体测的体重记进体重曲线_那天自己称过的不动_改了数跟着改`() {
        val waiting = row(test()).copy(state = LookState.LOOKING, body = null)
        val s = store(waiting) { copy(weights = listOf(WeightEntry("2031-03-01", 71.0))) }
        assertTrue(s.replaceLook(waiting, waiting.copy(state = LookState.DONE, body = test())))
        assertEquals(listOf("2031-03-01" to 71.0, "2031-03-08" to 70.5), s.data.weights.map { it.date to it.kg })
        assertEquals(172.0, s.data.heightCm!!, 0.0)
        var look = s.data.looks.single()
        s.replaceLook(look, look.copy(body = look.body!!.with(Metric.WEIGHT, 70.1)))
        assertEquals(70.1, s.data.weights.last().kg, 0.0)
        look = s.data.looks.single()
        s.replaceLook(look, look.copy(body = look.body!!.copy(date = "2031-03-07")))
        assertEquals(listOf("2031-03-01", "2031-03-07"), s.data.weights.map { it.date })
        // 只是看过、确认过，不重复记；他后来自己称的不被盖掉
        s.update { it.withWeight(day("2031-03-07"), 69.9) }
        look = s.data.looks.single()
        s.replaceLook(look, look.copy(body = look.body!!.with(Metric.WEIGHT, 70.3)))
        assertEquals(69.9, s.data.weights.last().kg, 0.0)
    }

    @Test fun `体重没核对以前不记_核对完才记_曲线也不画没核对的`() {
        val odd = test("2031-03-08", mapOf("weight" to 80.5))
        val waiting = row(odd).copy(state = LookState.LOOKING, body = null)
        val before = row(test("2031-02-08"), start - 1)
        val s = store(waiting, before)
        s.replaceLook(waiting, waiting.copy(state = LookState.DONE, body = odd))
        assertTrue(s.data.weights.none { it.date == "2031-03-08" })
        assertEquals(listOf(day("2031-02-08") to 70.5), s.data.testPoints(Metric.WEIGHT))
        val look = s.data.looks.first()
        assertTrue(Metric.WEIGHT in s.data.testDoubts(look))
        assertTrue("个数字要你核对" in s.data.newsText(look))
        s.replaceLook(look, look.copy(body = look.body!!.confirm(s.data.testDoubts(look))))
        assertEquals(80.5, s.data.weights.last().kg, 0.0)
        assertEquals(2, s.data.testPoints(Metric.WEIGHT).size)
        assertEquals("体测记好了：体脂率 21.4%，骨骼肌 31.0 kg，体重 80.5 kg", s.data.newsText(s.data.looks.first()))
    }

    @Test fun `按测的日期排_同一天的和前一天比_变化说得清楚`() {
        val a = row(test("2031-02-01"), start + 9)
        val b = row(test("2031-03-08").copy(time = "09:00"), start + 5)
        val c = row(test("2031-03-08").copy(time = "20:00"), start + 1)
        val data = AppData(looks = listOf(a, b, c))
        assertEquals(listOf(a, b, c), data.bodyTests())
        assertEquals(a.body, data.testBefore(c))
        assertNull(data.testBefore(a))
        assertEquals("降了 0.8%", changeText(Metric.FAT_PERCENT, 20.6, 21.4))
        assertEquals("涨了 0.5 kg", changeText(Metric.MUSCLE, 31.5, 31.0))
        assertNull(changeText(Metric.MUSCLE, 31.04, 31.0))
    }

    @Test fun `备份带着体测和健身报告_旧数据没有这几项也读得出`() {
        val data = AppData(looks = listOf(row(test().confirm(listOf(Metric.FAT))), Look(UUID.randomUUID().toString(), "2031-03-09", "", "健身报告", start, state = LookState.DONE, kind = LookKind.ADVICE, advice = Advice("稳"))), autoAdvice = true)
        assertEquals(data, parseBackup(data.toBackupText()))
        val old = AppJson.decodeFromString(Look.serializer(), """{"id":"x","date":"2031-03-08","exerciseId":"demo","move":"样例","sentAt":1}""")
        assertEquals(LookKind.MOVE, old.kind)
        assertFalse(parseBackup("""{"kind":"gymlog-backup","plan":{"days":[]}}""").autoAdvice)
    }
}
