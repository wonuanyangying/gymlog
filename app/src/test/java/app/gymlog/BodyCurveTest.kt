package app.gymlog

import app.gymlog.data.*
import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** 体测记进体重曲线以后，再改、再删、换日期、恢复备份，都不能丢、不能重、不能盖掉他自己称的。数字都是编的。 */
class BodyCurveTest {
    @get:Rule val temp = TemporaryFolder()
    private val start = 1_900_000_000_000L
    private val numbers = mapOf("weight" to 70.5, "lean" to 55.4, "fat" to 15.1, "fat_percent" to 21.4, "muscle" to 31.0, "bmi" to 23.8, "height" to 172.0, "basal" to 1567.0)
    private fun test(date: String = "2031-03-08", change: Map<String, Double> = emptyMap()) = BodyTest(date, values = numbers + change)
    private fun waiting(date: String = "2031-03-08", at: Long = start) =
        Look(UUID.randomUUID().toString(), date, "", "体测单", at, state = LookState.LOOKING, kind = LookKind.BODY, frameCount = 1)
    private fun store(change: AppData.() -> AppData = { this }): Store {
        val users = Users(temp.newFolder()) { dir, folder -> Store(dir, folder = folder) { Plan() } }
        assertTrue(users.store.update { it.copy(heightCm = null).change() })
        return users.store
    }
    /** 和真的一样：先发出去，再收到结果。返回记录的编号。 */
    private fun Store.upload(body: BodyTest, at: Long = start): String {
        val w = waiting(body.date, at)
        update { it.copy(looks = listOf(w) + it.looks) }
        assertTrue(replaceLook(data.looks.first { it.id == w.id }, w.copy(state = LookState.DONE, body = body)))
        return w.id
    }
    private fun Store.look(id: String) = data.looks.first { it.id == id }
    private fun Store.edit(id: String, change: (BodyTest) -> BodyTest) { val l = look(id); replaceLook(l, l.copy(body = change(l.body!!))) }
    private val Store.curve get() = data.weights.map { it.date to it.kg }

    @Test fun `身高没核对_不能先记成他的身高`() {
        val s = store()
        val id = s.upload(test(change = mapOf("height" to 112.0)))
        assertTrue(Metric.HEIGHT in s.data.testDoubts(s.look(id)))
        assertNull("身高记成了 ${s.data.heightCm}", s.data.heightCm)
    }

    @Test fun `身高核对改对以后_他的身高也要对`() {
        val s = store()
        val id = s.upload(test(change = mapOf("height" to 112.0)))
        s.edit(id) { it.with(Metric.HEIGHT, 172.0) }
        assertEquals(172.0, s.data.heightCm!!, 0.0)
    }

    @Test fun `没标出来的错体重_不能进体重曲线`() {
        val s = store()
        val v = numbers + ("weight" to 71.4) - "basal" - "height" - "bmi"
        val id = s.upload(BodyTest("2031-03-08", values = v))
        assertTrue("要他核对的是 ${s.data.testDoubts(s.look(id)).map { it.label }}，体重曲线已经记了 ${s.curve}", s.curve.isEmpty())
    }

    @Test fun `删掉读错的这份再重拍_体重曲线是新的数`() {
        val s = store()
        val id = s.upload(test(change = mapOf("weight" to 70.7)))
        s.removeLook(id)
        s.upload(test(), start + 9)
        assertEquals(listOf("2031-03-08" to 70.5), s.curve)
    }

    @Test fun `删掉这份_它记的体重也没了`() {
        val s = store { copy(weights = listOf(WeightEntry("2031-03-01", 71.0))) }
        val id = s.upload(test())
        s.removeLook(id)
        assertEquals(listOf("2031-03-01" to 71.0), s.curve)
    }

    @Test fun `删掉这份_他自己那天称的还在`() {
        val s = store { copy(weights = listOf(WeightEntry("2031-03-08", 69.9))) }
        val id = s.upload(test())
        s.removeLook(id)
        assertEquals(listOf("2031-03-08" to 69.9), s.curve)
    }

    @Test fun `上一份改对以后_这一份不用核对了_体重也要进曲线`() {
        val s = store()
        val a = s.upload(BodyTest("2031-02-08", values = mapOf("weight" to 58.0)), start - 9)
        val b = s.upload(BodyTest("2031-03-08", values = mapOf("weight" to 70.5)))
        assertEquals(listOf(Metric.WEIGHT), s.data.testDoubts(s.look(b)))
        s.edit(a) { it.with(Metric.WEIGHT, 70.0) }
        assertEquals(emptyList<Metric>(), s.data.testDoubts(s.look(b)))
        assertEquals("70.5 已经不用核对，曲线里却没有", listOf("2031-02-08" to 70.0, "2031-03-08" to 70.5), s.curve)
    }

    @Test fun `上一份删掉以后_这一份不用核对了_体重也要进曲线`() {
        val s = store()
        val a = s.upload(BodyTest("2031-02-08", values = mapOf("weight" to 58.0)), start - 9)
        val b = s.upload(BodyTest("2031-03-08", values = mapOf("weight" to 70.5)))
        s.removeLook(a)
        assertEquals(emptyList<Metric>(), s.data.testDoubts(s.look(b)))
        assertTrue("曲线 ${s.curve}", "2031-03-08" to 70.5 in s.curve)
    }

    @Test fun `上一份的数还没核对_不能拿它来怀疑这一份`() {
        val s = store()
        s.upload(test("2031-02-08", mapOf("fat_percent" to 41.4)), start - 9)
        val b = s.upload(test())
        assertEquals("这一份全对", emptyList<Metric>(), s.data.testDoubts(s.look(b)))
    }

    @Test fun `三份里中间那份骨骼肌读错没核对_第三份全对就不用核对`() {
        val s = store()
        s.upload(test("2031-01-20"), start - 20)
        val b = s.upload(test("2031-02-08", mapOf("muscle" to 13.0)), start - 9)
        val c = s.upload(test())
        assertEquals(listOf(Metric.MUSCLE), s.data.testDoubts(s.look(b)))
        assertEquals("第三份全对", emptyList<Metric>(), s.data.testDoubts(s.look(c)))
    }

    @Test fun `他自己称的正好一样_改体测不能动他的`() {
        val s = store { copy(weights = listOf(WeightEntry("2031-03-08", 70.5))) }
        val id = s.upload(test())
        s.edit(id) { it.copy(date = "2031-03-07") }
        assertTrue("曲线 ${s.curve}", "2031-03-08" to 70.5 in s.curve)
    }

    @Test fun `同一张单子读两遍只留新的_改过的数照旧_没印时刻的算两份`() {
        val s = store()
        val first = s.upload(test().copy(time = "20:20"))
        s.edit(first) { it.with(Metric.WEIGHT, 70.6).with(Metric.MUSCLE, null) }
        val again = s.upload(test().copy(time = "20:20"), start + 9)
        assertEquals(listOf(again), s.data.bodyTests().map { it.id })
        assertEquals(70.6, s.look(again).body!![Metric.WEIGHT]!!, 0.0)
        assertNull(s.look(again).body!![Metric.MUSCLE])
        assertEquals(listOf("2031-03-08" to 70.6), s.curve)
        assertEquals(2, s.also { it.upload(test().copy(time = "21:05"), start + 10) }.data.bodyTests().size)
        repeat(2) { s.upload(test("2031-04-08"), start + 20 + it) }
        assertEquals(4, s.data.bodyTests().size)
    }

    @Test fun `在体重记录里删掉体测记的那天_以后录体测不会又冒出来`() {
        val s = store { copy(weights = listOf(WeightEntry("2031-03-01", 71.0))) }
        val id = s.upload(test())
        s.update { it.withWeight(day("2031-03-08"), null) }
        val next = s.upload(test("2031-04-08", mapOf("weight" to 70.4)), start + 9)
        s.edit(id) { it.with(Metric.MUSCLE, 31.2) }
        assertEquals(listOf("2031-03-01" to 71.0, "2031-04-08" to 70.4), s.curve)
        s.removeLook(next)
        assertEquals(listOf("2031-03-01" to 71.0), s.curve)
        s.edit(id) { it.with(Metric.WEIGHT, 70.6) }
        assertEquals("改了体测的体重，说好曲线跟着改", listOf("2031-03-01" to 71.0, "2031-03-08" to 70.6), s.curve)
    }

    @Test fun `改日期以后体重要重新核对_旧日期那条不能留着变成两条`() {
        val s = store { copy(weights = listOf(WeightEntry("2031-01-08", 84.0)), looks = listOf(waiting("2031-01-08", 1).copy(state = LookState.DONE, body = BodyTest("2031-01-08", values = mapOf("weight" to 84.0), confirmed = setOf("weight"))))) }
        val id = s.upload(BodyTest("2031-04-08", values = mapOf("weight" to 70.5)))   // 隔 90 天，不怀疑
        assertEquals(listOf("2031-01-08" to 84.0, "2031-04-08" to 70.5), s.curve)
        s.edit(id) { it.copy(date = "2031-02-08") }                                     // 改成隔 31 天，差 13.5，要核对
        s.edit(id) { it.confirm(listOf(Metric.WEIGHT)) }
        assertEquals("同一份体测记了两条", listOf("2031-01-08" to 84.0, "2031-02-08" to 70.5), s.curve)
    }

    @Test fun `同一天两份_删掉早的_曲线换成剩下那份`() {
        val s = store()
        val a = s.upload(test().copy(time = "09:00"), start)
        s.upload(BodyTest("2031-03-08", "20:00", mapOf("weight" to 70.9)), start + 9)
        s.removeLook(a)
        assertEquals(listOf("2031-03-08" to 70.9), s.curve)
    }

    @Test fun `同一天两份_体测曲线和体重曲线是同一个数`() {
        val s = store()
        s.upload(test().copy(time = "09:00"), start)
        s.upload(BodyTest("2031-03-08", "20:00", mapOf("weight" to 70.9)), start + 9)
        assertEquals(s.data.testPoints(Metric.WEIGHT).map { it.first.toString() to it.second }, s.curve)
    }

    @Test fun `恢复旧备份_不会把关掉的自动发送又打开`() {
        val s = store { copy(autoAdvice = true) }
        val old = parseBackup(s.data.toBackupText())
        s.update { it.copy(autoAdvice = false) }
        s.restore(old)
        assertFalse(s.data.autoAdvice)
    }

    @Test fun `恢复备份_体测和体重都回来_不重复`() {
        val s = store { copy(weights = listOf(WeightEntry("2031-03-01", 71.0))) }
        s.upload(test())
        val back = parseBackup(s.data.toBackupText())
        val was = s.data
        s.reset()
        s.restore(back)
        assertEquals(was.weights, s.data.weights)
        assertEquals(was.bodyTests(), s.data.bodyTests())
        assertEquals(was.heightCm, s.data.heightCm)
    }

    @Test fun `切换用户_迟到的结果不会记到别人名下`() {
        val users = Users(temp.newFolder()) { dir, folder -> Store(dir, folder = folder) { Plan() } }
        val first = users.store
        val w = waiting()
        first.update { it.copy(looks = listOf(w)) }
        users.add("样例乙", NewAvatar.Letter)
        val second = users.store
        assertFalse(second.replaceLook(w, w.copy(state = LookState.DONE, body = test())))
        assertTrue(second.data.weights.isEmpty())
        assertTrue(first.replaceLook(w, w.copy(state = LookState.DONE, body = test())))
        assertEquals(1, first.data.weights.size)
        assertTrue(second.data.weights.isEmpty())
    }
}
