package app.gymlog

import app.gymlog.data.*
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

/** 体测报告、健身报告两个页面上算的和说的。数字都是编的，互相算得上：体重 = 去脂 + 脂肪，体脂率 = 脂肪 ÷ 体重。 */
class BodyReportTest {
    private val good = BodyTest(
        "2031-03-08", "20:20",
        mapOf("weight" to 70.4, "lean" to 56.1, "fat" to 14.3, "fat_percent" to 20.3, "muscle" to 31.6, "height" to 174.0, "bmi" to 23.3, "basal" to 1582.0),
        mapOf("fat_percent" to listOf(10.0, 20.0), "muscle" to listOf(28.4, 34.8)),
    )
    private val earlier = good.copy(date = "2031-02-08", values = good.values + mapOf("weight" to 71.2, "lean" to 55.9, "fat" to 15.3, "fat_percent" to 21.5, "muscle" to 31.3, "bmi" to 23.5, "basal" to 1577.0))
    private fun BodyTest.but(vararg wrong: Pair<Metric, Double>) = copy(values = values + wrong.associate { (metric, value) -> metric.id to value })
    private fun look(test: BodyTest, sentAt: Long = 1) = Look(UUID.randomUUID().toString(), test.date, "", "体测单", sentAt, state = LookState.DONE, kind = LookKind.BODY, body = test)
    private fun data(vararg tests: BodyTest) = AppData(looks = tests.map(::look))
    private val AppData.last get() = bodyTests().last()

    // ---------- 要核对的 ----------

    @Test fun 都对得上就不用核对() {
        assertTrue(good.doubtReasons().isEmpty())
        assertTrue(good.doubtReasons(earlier).isEmpty())
    }

    @Test fun 哪个对不上_说清楚为什么_改对了或者说没错就不再问() {
        val wrong = good.but(Metric.LEAN to 52.1)
        val doubt = wrong.doubtReasons().single()
        assertEquals("去脂体重 52.1 加体脂肪 14.3 是 66.4，不等于体重 70.4。", doubt.why)
        assertEquals("体重和体脂肪有体脂率作证，只问去脂体重", setOf(Metric.LEAN), doubt.metrics)
        assertTrue(wrong.with(Metric.LEAN, 56.1).doubtReasons().isEmpty())
        assertTrue("他说没错，就照他的", wrong.confirm(doubt.metrics).doubtReasons().isEmpty())
    }

    @Test fun 改数时打错一位_当场说和哪个数对不上() {
        val wrong = good.but(Metric.LEAN to 52.1)
        assertNull("改对了不啰嗦", wrong.clash(Metric.LEAN, 56.1))
        assertEquals("去脂体重 46.1 加体脂肪 14.3 是 60.4，不等于体重 70.4。", wrong.clash(Metric.LEAN, 46.1))
        assertTrue("体重 60.4" in good.confirm(Metric.entries).clash(Metric.WEIGHT, 60.4)!!)
        assertNull("别处本来就对不上的，不怪这一个", wrong.clash(Metric.MUSCLE, 31.2))
        assertNull("验算不了的数不说", good.clash(Metric.VISCERAL, 6.0))
    }

    @Test fun 改错了一个数_要核对的里面有它_不能只怪别的() {
        val typo = good.with(Metric.WEIGHT, 60.4)
        assertTrue(Metric.WEIGHT in typo.doubts())
        assertTrue("说过没错就不再问", typo.confirm(typo.doubts()).doubtReasons().isEmpty())
    }

    @Test fun 两处对不上_改好一处还剩一处() {
        val wrong = good.but(Metric.LEAN to 52.1, Metric.FAT_PERCENT to 28.3)
        assertEquals(listOf("去脂体重 52.1 加体脂肪 14.3 是 66.4，不等于体重 70.4。", "体脂肪 14.3 除以体重 70.4 是 20.3%，不等于体脂率 28.3%。"), wrong.doubtReasons().map { it.why })
        assertEquals(listOf(Metric.FAT_PERCENT, Metric.FAT, Metric.LEAN), wrong.doubts())
        val fixed = wrong.with(Metric.FAT_PERCENT, 20.3)
        assertEquals(listOf(Metric.LEAN), fixed.doubts())
        assertEquals(1, fixed.doubtReasons().size)
    }

    @Test fun 每个要核对的数都说得出原因() {
        val cases = listOf(
            good.but(Metric.BMI to 28.3) to "BMI 该是 23.3，读到的是 28.3",
            good.but(Metric.VISCERAL to 60.0) to "内脏脂肪等级不太可能是 60",
            good.but(Metric.MUSCLE to 39.9) to "骨骼肌却从 31.3 变成了 39.9",
        )
        for ((test, why) in cases) {
            val reasons = test.doubtReasons(earlier)
            assertTrue("${reasons.map { it.why }} 里没有 $why", reasons.any { why in it.why })
            assertEquals(test.doubts(earlier).toSet(), reasons.flatMap { it.metrics }.toSet())
        }
        assertTrue("隔了两个多月，变多少都不奇怪", good.but(Metric.MUSCLE to 39.9).doubtReasons(earlier.copy(date = "2030-12-30")).isEmpty())
    }

    // ---------- 和上次比 ----------

    @Test fun 和上一份比_没有上一份或者没核对就不比() {
        val two = data(earlier, good)
        assertEquals("降了 1.2%", two.testChange(two.last, Metric.FAT_PERCENT))
        assertEquals("涨了 0.3 kg", two.testChange(two.last, Metric.MUSCLE))
        assertEquals("和上次一样", two.testChange(two.last, Metric.HEIGHT))
        assertNull("单子上没有腰臀比", two.testChange(two.last, Metric.WAIST_HIP))
        assertNull(two.testChange(two.bodyTests().first(), Metric.FAT_PERCENT))
        val wrongNow = data(earlier, good.but(Metric.LEAN to 52.1))
        assertNull(wrongNow.testChange(wrongNow.last, Metric.LEAN))
        assertEquals("别的数照样比", "降了 0.8 kg", wrongNow.testChange(wrongNow.last, Metric.WEIGHT))
        val wrongThen = data(earlier.but(Metric.LEAN to 35.9), good)
        assertNull("上一份那个数还没核对", wrongThen.testChange(wrongThen.last, Metric.LEAN))
    }

    @Test fun 大标题先说体脂率_没核对就换一个说() {
        val two = data(earlier, good)
        assertEquals("体脂率 20.3%，比上次降了 1.2%", two.testTitle(two.last))
        assertEquals("体脂率 21.5%", two.testTitle(two.bodyTests().first()))
        val same = data(earlier, earlier.copy(date = "2031-03-08"))
        assertEquals("体脂率 21.5%，和上次一样", same.testTitle(same.last))
        val unsure = data(earlier, good.but(Metric.FAT_PERCENT to 28.3))
        assertEquals("骨骼肌 31.6 kg，比上次涨了 0.3 kg", unsure.testTitle(unsure.last))
        val none = data(good.copy(values = mapOf("weight" to 7.0)))
        assertEquals("先核对几个数字", none.testTitle(none.last))
    }

    // ---------- 怎么写、怎么画 ----------

    @Test fun 要加要减写成字_别的带单位() {
        assertEquals("减 3.7 kg", Metric.FAT_CONTROL.amount(-3.7))
        assertEquals("加 1.2 kg", Metric.MUSCLE_CONTROL.amount(1.2))
        assertEquals("0.0 kg", Metric.MUSCLE_CONTROL.amount(0.0))
        assertEquals("20.3%", Metric.FAT_PERCENT.amount(20.3))
        assertEquals("0.88", Metric.WAIST_HIP.amount(.88))
        assertEquals("1582 kcal", Metric.BASAL.amount(1582.0))
    }

    @Test fun 圆点在横条上的位置_正常范围占中间一半_超出再多也不出界() {
        val range = 10.0..20.0
        assertEquals(.25f, range.spot(10.0), 1e-6f)
        assertEquals(.5f, range.spot(15.0), 1e-6f)
        assertEquals(.75f, range.spot(20.0), 1e-6f)
        assertEquals("稍微超一点也看得出在外面", .765f, range.spot(20.3), 1e-6f)
        assertEquals(1f, range.spot(60.0), 0f)
        assertEquals(0f, range.spot(1.0), 0f)
    }

    @Test fun 左右差过一成才说_说清哪边少() {
        fun limbs(vararg muscle: Pair<Limb, Double>) = good.copy(values = muscle.associate { (limb, kg) -> limb.muscle to kg }).lopsided()
        assertEquals(listOf("左臂比右臂少 0.4 kg 肌肉"), limbs(Limb.LEFT_ARM to 2.9, Limb.RIGHT_ARM to 3.3, Limb.LEFT_LEG to 8.9, Limb.RIGHT_LEG to 9.0))
        assertEquals(listOf("右腿比左腿少 1.1 kg 肌肉"), limbs(Limb.LEFT_LEG to 9.0, Limb.RIGHT_LEG to 7.9))
        assertEquals("正好一成，不算差得多", emptyList<String>(), limbs(Limb.LEFT_ARM to 2.7, Limb.RIGHT_ARM to 3.0))
        assertEquals("有一边没读到，没法比", emptyList<String>(), limbs(Limb.LEFT_ARM to 2.9))
    }

    @Test fun 五段身体的数按编号改_清空就是单子上没有() {
        val changed = good.with(Limb.LEFT_ARM.muscle, 2.9).with(Limb.LEFT_ARM.fat, .8)
        assertEquals(2.9, changed.values[Limb.LEFT_ARM.muscle]!!, 0.0)
        assertFalse(Limb.LEFT_ARM.fat in changed.with(Limb.LEFT_ARM.fat, null).values)
        assertEquals("别的不动", good.values, changed.with(Limb.LEFT_ARM.muscle, null).with(Limb.LEFT_ARM.fat, null).values)
    }

    // ---------- 健身报告什么时候问、什么时候自己发 ----------

    private val today = day("2031-03-11")
    private val report = Advice("练得很稳")
    private fun advice(date: String, sentAt: Long, state: LookState = LookState.DONE, read: Boolean = true) =
        Look(UUID.randomUUID().toString(), date, "", "健身报告", sentAt, state = state, kind = LookKind.ADVICE, advice = report.takeIf { state == LookState.DONE }, read = read)
    /** 上一份是 33 天前的，后来又练了 5 天。 */
    private val due = AppData(marks = (3..7).map { "2031-03-0$it" }.toSet(), looks = listOf(advice("2031-02-06", 1)))

    @Test fun 到了日子_没开自动就问_开了自动就自己发() {
        assertTrue(due.asksAdvice(today))
        assertFalse(due.sendsAdvice(today))
        val auto = due.copy(autoAdvice = true)
        assertFalse(auto.asksAdvice(today))
        assertTrue(auto.sendsAdvice(today))
        for (early in listOf(auto, due)) assertFalse("还没到日子", early.asksAdvice(day("2031-03-04")) || early.sendsAdvice(day("2031-03-04")))
        assertFalse("说过这次不用", due.copy(adviceSkipped = "2031-03-10").asksAdvice(today))
    }

    @Test fun 正在写的时候_不问也不再发() {
        for (state in listOf(LookState.SENDING, LookState.WAITING, LookState.LOOKING)) {
            val busy = due.copy(autoAdvice = true, looks = due.looks + advice("2031-03-10", 2, state))
            assertFalse(busy.sendsAdvice(today) || busy.asksAdvice(today))
        }
    }

    @Test fun 自动的没写成_不再自己发_改成问他_他再出成一份就又照常() {
        val failed = due.copy(autoAdvice = true, looks = due.looks + advice("2031-03-10", 2, LookState.FAILED))
        assertFalse(failed.sendsAdvice(today))
        assertTrue(failed.asksAdvice(today))
        val again = failed.copy(marks = failed.marks + (12..15).map { "2031-03-$it" }, looks = failed.looks + advice("2031-03-11", 3))
        assertFalse(again.sendsAdvice(today) || again.asksAdvice(today))
        assertTrue("过四周又自己发", again.sendsAdvice(day("2031-04-08")))
    }

    @Test fun 删掉的那份也算出过_一打开不会又自动发() {
        val store = newStore()
        val fresh = advice("2031-03-11", 2, LookState.LOOKING)
        store.update { due.copy(autoAdvice = true, looks = due.looks + fresh) }
        assertTrue(store.removeLook(store.data.looks.last().id))
        assertEquals(1, store.data.looks.size)
        assertFalse(store.data.sendsAdvice(today) || store.data.asksAdvice(today))
        assertTrue("四周以后照常", store.update { it.copy(marks = it.marks + (12..15).map { d -> "2031-03-$d" }) } && store.data.sendsAdvice(day("2031-04-08")))
        store.update { it.copy(adviceSkipped = "2031-03-20") }
        store.removeLook(store.data.looks.single().id)
        assertEquals("删更早的那份，不能把日子往回拨", "2031-03-20", store.data.adviceSkipped)
    }

    @Test fun 变化说好坏_不只说涨跌() {
        fun word(trend: String, good: Boolean) = Advice.Change("", "", trend, good).verdict
        assertEquals(listOf("变好了", "变好了", "稳住了", "要留意", "要留意"), listOf(word("up", true), word("down", true), word("flat", true), word("down", false), word("flat", false)))
        assertEquals("没见过的方向当作没变", "稳住了", word("sideways", true))
    }

    // ---------- 没成的时候 ----------

    @Test fun 过期和没说原因的失败_体测单和健身报告不提视频() {
        val old = AppData(looks = LookKind.entries.map { Look(UUID.randomUUID().toString(), "2031-03-08", "", "样例", 0, kind = it) })
        val (move, body, advice) = old.looks.map { it.onForeground(LOOK_DAY_MS).error }
        assertTrue("视频" in move)
        assertTrue("照片" in body && "视频" !in body)
        assertTrue("视频" !in advice && "照片" !in advice)
        for (look in old.looks) {
            val reply = AppJson.parseToJsonElement("""{"id":"${look.id}","state":"failed"}""") as kotlinx.serialization.json.JsonObject
            assertEquals(look.kind == LookKind.MOVE, "拍" in look.withReply(reply).error)
        }
    }
}
