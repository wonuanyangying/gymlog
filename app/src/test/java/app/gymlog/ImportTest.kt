package app.gymlog

import app.gymlog.data.*
import app.gymlog.ui.planChanges
import java.io.File
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ImportTest {
    private val current = AppData(plan = plan)
    private fun import(text: String) = (parseImport(text, current) as Imported.NewPlan).plan
    private fun failure(text: String) = assertThrows(ImportException::class.java) { parseImport(text, current) }.message!!

    private val small = """{"planName":"新计划","days":[{"weekday":2,"title":"胸","exercises":[
        {"name":"哑铃卧推","sets":3,"reps":[8,12],"weightType":"perHand","weight":[10,12],"increment":2},
        {"id":"hammer-curl","name":"锤式弯举","sets":3,"reps":[10,12],"weightType":"perHand","weight":[6],"cues":["掌心相对"],},
        {"name":"快走","type":"cardio","minutes":10}]}]}"""

    @Test fun 能从AI的整段回复里找到计划() {
        val p = import("好的，这是调整后的计划：\n```json\n$small\n```\n注意热身，{加油}。")
        assertEquals("新计划", p.planName)
        assertEquals(listOf("db-bench-press", "hammer-curl", "cardio-tue"), p.days.single().exercises.map { it.id })
        assertEquals("tue", p.days.single().id)
    }

    @Test fun 没有代码块也能导入() = assertEquals(1, import("计划如下 $small").days.size)

    @Test fun 中文引号也能导入() = assertEquals("新计划", import(small.replace(Regex("\"([^\"]*)\""), "“$1”")).planName)

    @Test fun 原来的计划可以导入() {
        val p = import(File("../plans/原计划-胸背腿肩四练.json").readText())
        assertEquals("胸背腿肩四练", p.planName)
        assertEquals(5, p.days.size)
    }

    @Test fun 提示词里的计划能原样导回() {
        val prompt = current.aiPrompt("周四想轻一点", LocalDate.parse("2026-12-23"))
        assertTrue("周四想轻一点" in prompt && "最多 75 分钟" in prompt)
        assertTrue("健身房有跑步机、没有腿举机", "健身房有跑步机，没有腿举机" in prompt && "没有跑步机" !in prompt)
        val json = prompt.substringAfter("【现在的计划】\n").substringBefore("\n\n【输出要求】")
        assertEquals(plan.days, import(json).days)
    }

    @Test fun 错误用中文说清楚() {
        assertTrue("没有内容" in failure("  "))
        assertTrue("没找到" in failure("今天天气不错"))
        assertTrue("不完整" in failure("""{"days":[{"weekday":2,"exer}"""))
        assertTrue("days" in failure("""{"a":1}"""))
        assertTrue("周二出现了两次" in failure("""{"days":[{"weekday":2,"exercises":[{"name":"a"}]},{"weekday":2,"exercises":[{"name":"b"}]}]}"""))
        assertTrue("次数不对" in failure("""{"days":[{"weekday":2,"exercises":[{"name":"卧推","reps":[12,8]}]}]}"""))
        assertTrue("组数" in failure("""{"days":[{"weekday":2,"exercises":[{"name":"卧推","sets":99}]}]}"""))
        assertTrue("minutes" in failure("""{"days":[{"weekday":2,"exercises":[{"name":"快走","type":"cardio"}]}]}"""))
    }

    @Test fun AI写的热身能导入_漏写就沿用现在的() {
        assertEquals(plan.days.first { it.id == "tue" }.warmUp, import(small).days.single().warmUp)
        val own = small.replace("\"title\":\"胸\",", "\"title\":\"胸\",\"warmUp\":[{\"name\":\"臀桥\",\"amount\":\"12 次\"},{\"name\":\"开合步\",\"cue\":\"轻一点\"}],")
        assertEquals(listOf("glute-bridge", "开合步"), import(own).days.single().warmUp.map { it.id })
    }

    // ---------- 提示词 ----------

    private fun promptJson(data: AppData) = data.aiPrompt("", LocalDate.parse("2026-12-23")).substringAfter("【现在的计划】\n").substringBefore("\n\n【输出要求】")

    @Test fun 提示词列出目录里的全部动作和说明格式() {
        val prompt = current.aiPrompt("", LocalDate.parse("2026-12-23"))
        Catalog.all.forEach { assertTrue(it.exercise.name, it.exercise.name in prompt.substringAfter("【动作目录】")) }
        Catalog.warmUps.forEach { assertTrue(it.name, it.name in prompt.substringAfter("- 热身：")) }
        listOf("primary", "secondary", "gear", "level", "setup", "steps", "force", "standard", "feel", "mistakes", "tip").forEach { assertTrue(it, "\"$it\"" in prompt) }
        assertTrue("hold" in prompt)
        assertTrue("提示词 ${prompt.length} 字", prompt.length < 8000)
    }

    @Test fun 现在的计划里不带冗余内容_原计划也能原样导回() {
        val guided = Exercise(id = "log-press", name = "圆木推举", weightType = "total", cues = listOf("站稳"), guide = Guide("log-press", "圆木推举", "肩", steps = listOf("推起来")))
        val oneSide = lift("lunge").copy(perSide = false)
        val noHold = lift("plank").copy(hold = false, reps = listOf(8, 10))
        val noWeight = lift("db-curl").copy(weight = emptyList())
        val original = import(File("../plans/原计划-胸背腿肩四练.json").readText()).editDay(2) { it.plus(listOf(guided, oneSide, noHold, noWeight)) }
        val json = promptJson(AppData(plan = original))
        assertFalse("推起来" in json || "站稳" in json || "restDays" in json)
        val back = (parseImport(json, AppData(plan = original)) as Imported.NewPlan).plan
        assertEquals("说明要从现在的计划里带回来", original.days, back.days)
        assertEquals(original.restDays, back.restDays)
    }

    private fun AppData.recordLines(today: LocalDate) = aiPrompt("", today).substringAfter("【最近每次实际练了什么】\n", "").substringBefore("\n\n").lines().filter { it.isNotBlank() }

    @Test fun 记录很多时提示词只带最近的() {
        val logs = (1..60).map { ExerciseLog("m$it", "动作编号$it", sets = listOf(SetLog(5.0, 10, true))) }
        val data = current.copy(sessions = logs.mapIndexed { i, log -> Session(day("2026-01-01").plusDays(i.toLong()).toString(), "tue", "练", listOf(log)) })
        val records = data.recordLines(day("2026-03-01"))
        assertEquals("最多 20 次", 20, records.size); assertTrue(records.first(), records.first().startsWith("- 2026-03-01 周日 练：动作编号60 "))
        assertEquals("一个多月以前的不带", 3, data.recordLines(day("2026-04-02")).size); assertEquals(emptyList<String>(), data.recordLines(day("2026-12-23")))
    }

    @Test fun 交给AI的记录_看得出每次多重_练了多久_自己加了什么_没做什么() {
        fun log(id: String, vararg sets: SetLog) = ExerciseLog(id, lift(id).name, lift(id).type, lift(id).weightType, sets = sets.toList())
        val fri = Session(
            "2026-12-04", "fri", "腿 + 腹",
            listOf(log("leg-curl", SetLog(25.0, 11, true), SetLog(35.0, 9, true)), log("barbell-squat", SetLog(45.0, 7, true), SetLog(45.0, 7, true)), log("crunch", SetLog(null, 12))),
            extra = listOf(lift("barbell-squat")), hidden = setOf("leg-press", "cardio-fri", "早就不在计划里的"), swaps = mapOf("split-squat" to lift("hip-abduction")),
        )
        val blank = Session("2026-12-05", "sat", "只打开看了看", listOf(log("crunch", SetLog(null, 12))))
        val data = AppData(plan = plan, sessions = listOf(fri, blank), durations = mapOf("2026-12-04" to 3254L))
        val name = plan.exercise("cardio-fri").name
        assertEquals(
            listOf("- 2026-12-04 周五 腿 + 腹，练了 54 分钟：腿弯举 25 kg × 11，35 kg × 9；杠铃深蹲（自己加的） 45 kg × 7、7 次。排了没做：卷腹、腿举、$name、原地分腿蹲"),
            data.recordLines(day("2026-12-29")),
        )
        // 换掉以后又加回来做了的，不能再说没做；一天练了两份内容，时长只写一次
        val back = fri.copy(items = fri.items + log("split-squat", SetLog(null, 10, true)), extra = fri.extra + lift("split-squat"))
        val two = data.copy(sessions = listOf(back, Session("2026-12-04", "tue", "胸 + 肩", listOf(log("push-up", SetLog(null, 10, true)))))).recordLines(day("2026-12-29"))
        assertEquals(2, two.size); assertEquals(1, two.count { "这天一共练了 54 分钟" in it }); assertFalse(two.toString(), "、原地分腿蹲" in two.first { "腿弯举" in it })
        val prompt = data.aiPrompt("", day("2026-12-29"))
        assertTrue("先分析，不是上来就改", prompt.indexOf("先分析现在的计划合不合理") in 0 until prompt.indexOf("最后输出一个完整的 JSON 代码块"))
        assertFalse("没记录就没有这一段", "【最近每次实际练了什么】" in AppData(plan = plan).aiPrompt("", day("2026-12-29")))
    }

    @Test fun 把提示词自己粘回来会提醒() = assertTrue("先去 AI 里发送" in failure(current.aiPrompt("", LocalDate.parse("2026-12-23"))))

    // ---------- 认动作名 ----------

    @Test fun 常见别名能对上目录() {
        mapOf(
            "平板哑铃卧推" to "哑铃卧推", "哑铃平板卧推" to "哑铃卧推", " 哑铃卧推 " to "哑铃卧推", "哑铃 卧推" to "哑铃卧推", "哑铃卧推（主项）" to "哑铃卧推",
            "哑铃卧推 (Dumbbell Bench Press)" to "哑铃卧推", "【重点】哑铃卧推" to "哑铃卧推", "卧推（哑铃）" to "哑铃卧推", "三头绳索下压" to "绳索下压",
            "RDL" to "罗马尼亚硬拉", "罗马尼亚硬拉（哑铃）" to "罗马尼亚硬拉", "罗马尼亚硬拉(RDL)" to "罗马尼亚硬拉", "哑铃罗马尼亚硬拉" to "罗马尼亚硬拉",
            "死虫式（每侧）" to "死虫式", "死虫式（每侧 8-12 次）" to "死虫式", "臀推（杠铃）" to "臀推", "硬拉 (Barbell Deadlift)" to "硬拉", "罗马尼亚硬拉（用哑铃）" to "罗马尼亚硬拉", "上斜哑铃卧推 (Incline DB Press)" to "上斜哑铃卧推", "腿屈伸（坐姿）" to "腿屈伸", "单臂哑铃划船（One-Arm Row）" to "单臂哑铃划船", "世界最伟大拉伸" to "最伟大拉伸",
            "泡沫轴滚背" to "泡沫轴滚上背", "滚泡沫轴（背）" to "泡沫轴滚上背", "泡沫轴放松股四头肌" to "泡沫轴滚大腿前侧", "泡沫轴放松腘绳肌" to "泡沫轴滚大腿后侧", "泡沫轴放松小腿" to "泡沫轴滚小腿", "Foam Rolling Calves" to "泡沫轴滚小腿",
            "跑步机爬坡" to "跑步机爬坡走", "爬坡走" to "跑步机爬坡走", "上坡走" to "跑步机爬坡走", "跑步机快走" to "跑步机爬坡走", "快走（跑步机）" to "跑步机爬坡走", "Incline Treadmill Walk" to "跑步机爬坡走",
        ).forEach { (written, name) -> assertEquals(written, name, catalogName(written)) }
    }

    @Test fun 括号里写的是另一个动作时认成那个动作() {
        mapOf(
            "哑铃卧推（上斜）" to "上斜哑铃卧推", "平板支撑（侧）" to "侧平板支撑", "提踵（坐姿）" to "坐姿提踵", "硬拉（罗马尼亚）" to "罗马尼亚硬拉", "罗马尼亚硬拉（杠铃）" to "杠铃罗马尼亚硬拉",
            "高位下拉（反握）" to "反握高位下拉", "高位下拉（窄握）" to "窄握高位下拉", "俯卧撑（钻石）" to "钻石俯卧撑", "卷腹（自行车）" to "空中自行车", "引体向上（澳式）" to "反向划船", "深蹲（史密斯）" to "史密斯深蹲",
        ).forEach { (written, name) -> assertEquals(written, name, catalogName(written)) }
    }

    @Test fun 英文备注说得更具体时听英文的() {
        mapOf(
            "罗马尼亚硬拉 (Barbell RDL)" to "杠铃罗马尼亚硬拉", "提踵 (Seated Calf Raise)" to "坐姿提踵", "硬拉 (Romanian Deadlift)" to "罗马尼亚硬拉", "平板支撑 (Side Plank)" to "侧平板支撑", "哑铃卧推 (Incline DB Press)" to "上斜哑铃卧推",
        ).forEach { (written, name) -> assertEquals(written, name, catalogName(written)) }
    }

    @Test fun 中英文混着写() {
        mapOf(
            "Smith 深蹲" to "史密斯深蹲", "DB 卧推" to "哑铃卧推", "BB 弯举" to "杠铃弯举", "Cable 面拉" to "绳索面拉", "Cable Woodchop 绳索伐木" to "绳索伐木", "绳索伐木 / Cable Woodchop" to "绳索伐木", "Barbell RDL" to "杠铃罗马尼亚硬拉", "Landmine Press" to "地雷管推举",
        ).forEach { (written, name) -> assertEquals(written, name, catalogName(written)) }
        assertNull("英文说的是另一个动作，不能只看中文", catalogName("Incline Curl 哑铃弯举"))
    }

    @Test fun 分不清或不是同一个的动作不乱认() {
        listOf(
            "卧推", "深蹲", "推举", "弯举", "飞鸟", "下压", "划船", "快走", "", "（备注）", "下斜哑铃卧推", "哑铃卧推（下斜）", "反向飞鸟", "反向飞鸟 (Reverse Pec Deck)", "哑铃卧推（单臂）", "哑铃划船", "提膝", "TRX划船", "椭圆机", "跑步机", "跑步机慢跑", "跑步机跑步", "跑步机爬坡跑",
            "引体向上（弹力带辅助）", "哑铃卧推（地面）", "哑铃卧推（10 kg 上斜 30 度）", "泡沫轴", "泡沫轴放松", "泡沫轴滚腿", "泡沫轴滚腰",
        ).forEach { assertNull(it, catalogName(it)) }
    }

    @Test fun 别名表里每一条都指向目录里的动作_目录名认成自己() =
        (Catalog.all.map { it.exercise.name } + Catalog.warmUps.map { it.name }).forEach { assertEquals(it, catalogName(it)) }

    // ---------- 补全和兼容 ----------

    private fun one(fields: String, data: AppData = current) =
        (parseImport("""{"days":[{"weekday":2,"title":"练","exercises":[{$fields}]}]}""", data) as Imported.NewPlan).plan.days.single().exercises.single()
    private fun oneFailure(fields: String) = failure("""{"days":[{"weekday":2,"title":"练","exercises":[{$fields}]}]}""")

    @Test fun 目录动作漏写的字段用目录补全() {
        assertEquals(lift("db-bench-press"), one(""""name":"平板哑铃卧推""""))
        assertEquals(lift("side-plank"), one(""""id":"my-plank","name":"侧平板支撑""""))
        val row = one(""""name":"单臂哑铃划船","sets":3,"reps":[10,12]""")
        assertTrue(row.perSide)
        assertEquals(listOf(75, 2.0, listOf(12.0)), listOf(row.restSeconds, row.increment, row.weight))
        assertEquals(lift("cardio-jog").copy(minutes = 15), one(""""name":"户外慢跑","minutes":15"""))
    }

    @Test fun AI写了的以AI为准_哪怕和默认值一样() {
        val e = one(""""name":"侧平板支撑","perSide":false,"hold":false,"sets":3,"reps":[10,10],"restSeconds":30""")
        assertEquals(listOf(false, false, 3, listOf(10, 10), 30), listOf(e.perSide, e.hold, e.sets, e.reps, e.restSeconds))
        val total = one(""""name":"罗马尼亚硬拉","weightType":"total"""")
        assertEquals("每只的默认重量不能当成总重量", emptyList<Double>(), total.weight)
        assertNull(total.increment)
    }

    @Test fun 各种写法的数字都能读() {
        val e = one(""""name":"哑铃卧推","sets":"4 组","reps":"6-10","weight":"10-12.5kg","increment":"2kg","restSeconds":"2分钟","weightType":"per_hand"""")
        assertEquals(lift("db-bench-press").copy(sets = 4, reps = listOf(6, 10), weight = listOf(10.0, 12.5)), e)
        listOf("\"8–12次\"" to listOf(8, 12), "\"8 ~ 12\"" to listOf(8, 12), "\"每侧8到12次\"" to listOf(8, 12), "10" to listOf(10), "\"10\"" to listOf(10), "[\"8\",\"12\"]" to listOf(8, 12), "[8.0, 12.0]" to listOf(8, 12), "[10]" to listOf(10))
            .forEach { (written, reps) -> assertEquals(written, reps, one(""""name":"哑铃卧推","reps":$written""").reps) }
        assertEquals(listOf(3, 4), one(""""name":"哑铃卧推","sets":"3-4"""").let { listOf(it.sets, it.setsMax) })
        assertEquals(12.0, one(""""name":"哑铃卧推","weight":12""").weight.single(), 0.0)
        assertEquals(60, one(""""name":"哑铃卧推","restSeconds":"60秒"""").restSeconds)
        assertEquals(3, import(small.replace("\"weekday\":2", "\"weekday\":\"周三\"")).days.single().weekday)
        assertEquals("null 当作没写", lift("db-bench-press"), one(""""name":"哑铃卧推","sets":null,"reps":null,"weight":null,"weightType":null,"note":null,"guide":null"""))
    }

    @Test fun 空列表不会崩() {
        assertEquals(lift("db-bench-press").copy(weight = emptyList()), one(""""name":"哑铃卧推","sets":[],"setsMax":[],"weight":[],"increment":[],"restSeconds":[],"cues":[]"""))
        assertTrue("次数不对" in oneFailure(""""name":"哑铃卧推","reps":[]"""))
    }

    @Test fun 按秒坚持的动作() {
        assertEquals(listOf(20, 60), one(""""name":"平板支撑"""").reps)
        assertEquals(listOf(60, 120), one(""""name":"平板支撑","reps":"1-2分钟"""").reps)
        val hang = one(""""name":"单杠悬垂","reps":"20-40秒","weightType":"bodyweight"""")
        assertTrue(hang.hold)
        assertEquals("3 组 · 20–40 秒", hang.targetText())
        assertFalse(one(""""name":"单杠悬垂","reps":"10"""").hold)
    }

    @Test fun 目录外的动作() {
        val e = one(""""name":"圆木推举","weight":[15],"id":"db-bench-press"""")
        assertEquals("不能占用目录里的 id", "圆木推举", e.id)
        assertFalse(has3D(e.id))
        assertEquals("写了重量却没写算法，当作总重量", "total", e.weightType)
        assertEquals("log-press", one(""""name":"圆木推举","id":"log-press"""").id)
        assertEquals("bodyweight", one(""""name":"圆木推举","weight":"自重"""").weightType)
        val mine = Exercise(id = "custom-圆木推举", name = "圆木推举", sets = 4, reps = listOf(6, 8), weightType = "total", weight = listOf(20.0), increment = 5.0, restSeconds = 100)
        val data = AppData(plan = plan.editDay(2) { it.plus(listOf(mine)) })
        assertEquals("已有的动作沿用 id 和漏写的数字", mine.copy(sets = 3), one(""""name":"圆木推举","id":"x","sets":3""", data))
    }

    @Test fun 历史里的动作接得上() {
        val log = ExerciseLog("old-press", "平板哑铃卧推", sets = listOf(SetLog(10.0, 10, true)))
        val data = current.copy(sessions = listOf(Session("2026-12-01", "tue", "练", listOf(log))))
        assertEquals("old-press", one(""""name":"平板哑铃卧推"""", data).id)
    }

    @Test fun 新动作的说明会补全和截短() {
        val long = "长".repeat(500)
        val steps = (1..12).joinToString(",") { "\"$it. 第${it}步$long\"" }
        val guide = one(""""id":"log-press","name":"圆木推举","guide":{"id":"乱写","name":"乱写","part":"乱写","primary":"三角肌前束，带一点上胸","gear":["圆木","护腰带"],"steps":[$steps],"setup":"站稳\n收紧肚子","feel":"$long","tip":null}""").guide!!
        assertEquals(listOf("log-press", "圆木推举", "肩"), listOf(guide.id, guide.name, guide.part))
        assertEquals(8, guide.steps.size)
        assertTrue(guide.steps.all { it.length == 200 } && guide.feel.length == 200)
        assertTrue("界面自己编号", guide.steps.first().startsWith("第1步"))
        assertEquals("圆木、护腰带", guide.gear)
        assertEquals(listOf("站稳", "收紧肚子"), guide.setup)
        assertEquals("核心", one(""""name":"游泳式","guide":{"primary":"竖脊肌"}""").guide!!.part)
        assertEquals("腿和臀", one(""""name":"北欧挺","guide":{"primary":"股二头肌"}""").guide!!.part)
        assertNull("空说明不算", one(""""name":"圆木推举","guide":{}""").guide)
        assertNull("内置动作用 app 自己的说明", one(""""name":"哑铃卧推","guide":{"steps":["推"]}""").guide)
    }

    @Test fun 名字很长会截短() = assertEquals(40, one(""""name":"${"很长的动作名".repeat(20)}"""").name.length)

    @Test fun 热身也认别名并补上做多少() {
        val own = small.replace("\"title\":\"胸\",", "\"title\":\"胸\",\"warmUp\":[{\"name\":\"猫牛\"},\"靠墙天使\",{\"name\":\"开合步\",\"id\":\"cat-cow\",\"amount\":10}],")
        val warmUp = import(own).days.single().warmUp
        assertEquals(listOf("cat-cow", "wall-angel", "开合步"), warmUp.map { it.id })
        assertEquals(listOf("猫牛式", "8 次，慢慢做", "10"), listOf(warmUp[0].name, warmUp[0].amount, warmUp[2].amount))
    }

    @Test fun 空的训练日当休息_休息日自动算好() {
        val p = import(small.replace("\"days\":[", "\"days\":[{\"weekday\":6,\"exercises\":[]},{\"weekday\":0},"))
        assertEquals(listOf("tue"), p.days.map { it.id })
        assertEquals(listOf(1, 3, 4, 5, 6, 0), p.restDays)
        assertTrue("没有任何训练动作" in failure("""{"days":[]}"""))
    }

    @Test fun 最外层直接是一列训练日也能导入() {
        val want = import(small.replace("新计划", Plan().planName))
        val list = small.substringAfter("\"days\":").trim().removeSuffix("}")
        val two = list.dropLast(1) + ",{\"weekday\":6,\"exercises\":[]}]"
        listOf("好的，新的计划如下：\n```json\n$list\n```\n注意热身，{加油}。", "计划如下 $list", "```\n$two\n```", list.replace(Regex("\"([^\"]*)\""), "“$1”")).forEach { assertEquals(it, want, import(it)) }
        listOf("```json\n${list.dropLast(20)}", list.dropLast(1), "计划：${list.substringBefore("},")}}").forEach { assertTrue(it, "不完整" in failure(it)) }
        assertTrue("不是训练日的列表不算", "没找到" in failure("[{\"a\":1}]"))
        assertTrue("只有一天、连列表都不是", "没有 days" in failure(list.drop(1).dropLast(1)))
    }

    @Test fun 有几段代码块时取完整的那段() =
        assertEquals("新计划", import("先看改动：\n```json\n{\"sets\":4}\n```\n完整计划：\n```json\n$small\n```").planName)

    @Test fun 报错说清楚哪天哪个动作() {
        assertEquals("周二「哑铃卧推」的次数不对（写的是 \"力竭\"），应该写成 [8, 12] 这样。", oneFailure(""""name":"哑铃卧推","reps":"力竭""""))
        listOf("[12,10,8]", "\"3x10\"", "8.5", "0", "{\"min\":8}", "\"12-8\"").forEach { assertTrue(it, "周二「哑铃卧推」的次数不对" in oneFailure(""""name":"哑铃卧推","reps":$it""")) }
        assertTrue("秒" in oneFailure(""""name":"平板支撑","reps":"很久""""))
        assertTrue("重量不对" in oneFailure(""""name":"哑铃卧推","weight":[-5]"""))
        assertTrue("磅不能当成公斤", "重量不对" in oneFailure(""""name":"哑铃卧推","weight":"20磅""""))
        assertTrue("休息时间不对" in oneFailure(""""name":"哑铃卧推","restSeconds":99999"""))
        assertTrue("分钟数不对" in oneFailure(""""name":"快走","type":"cardio","minutes":"90秒""""))
        assertTrue("weightType" in oneFailure(""""name":"哑铃卧推","weightType":"磅""""))
        assertTrue("没写名字" in oneFailure(""""id":"a""""))
        assertTrue("type" in oneFailure(""""name":"a","type":"stretch""""))
        assertTrue("周二的第 1 个动作" in failure("""{"days":[{"weekday":2,"exercises":["哑铃卧推"]}]}"""))
        assertTrue("「腿」的 weekday" in failure("""{"days":[{"weekday":9,"title":"腿","exercises":[{"name":"a"}]}]}"""))
        assertTrue("第 1 个训练日的 weekday" in failure("""{"days":[{"exercises":[{"name":"a"}]}]}"""))
        assertTrue("「哑铃卧推」重复了" in failure("""{"days":[{"weekday":2,"exercises":[{"name":"哑铃卧推"},{"name":"平板哑铃卧推"}]}]}"""))
        assertTrue("「甲」和「乙」的 id 一样" in failure("""{"days":[{"weekday":2,"exercises":[{"id":"x","name":"甲"},{"id":"x","name":"乙"}]}]}"""))
        assertTrue("列表" in failure("""{"days":{}}"""))
    }

    // ---------- 预览里的对比 ----------

    @Test fun 预览列出改了什么() {
        assertEquals(emptyList<String>(), planChanges(plan, plan))
        val next = plan.editDay(2) { d ->
            d.edit("db-bench-press") { it.copy(sets = 4, reps = listOf(6, 10)) }.edit("lat-pulldown") { it.copy(weight = listOf(40.0)) }
                .edit("cable-pushdown") { it.copy(sets = 2, weight = emptyList()) }.minus("db-shoulder-press").plus(listOf(lift("shrug")))
        }
        assertEquals(
            listOf("哑铃卧推：3 组 8–12 次 → 4 组 6–10 次", "高位下拉：35 kg → 40 kg", "绳索下压：3 组 10–15 次，10 kg → 2 组 10–15 次，重量自己定"), planChanges(plan, next),
        )
        assertEquals(emptyList<String>(), planChanges(Plan(), plan))
        val twice = plan.editDay(5) { it.plus(listOf(plan.exercise("db-bench-press").copy(sets = 2))) }
        assertEquals("一周做两次、只改一次", listOf("哑铃卧推：3 组 8–12 次 → 3 组 8–12 次、2 组 8–12 次"), planChanges(plan, twice))
        val longer = plan.editDay(2) { d -> d.edit("cardio-tue") { it.copy(id = "walk", minutes = 15) } }
        assertEquals(listOf("周二的户外快走：10 分钟 → 15 分钟"), planChanges(plan, longer))
    }

    @Test fun `数字前面写了约号的也认`() {
        fun read(fields: String, top: String = "") = (parseImport("""{$top"days":[{"weekday":2,"exercises":[{"name":"侧平举",$fields}]}]}""", AppData()) as Imported.NewPlan).plan
        val e = read(""""sets":"~3","reps":"~15","restSeconds":"～90"""", """"cycleWeeks":"~6",""").also { assertEquals(6, it.cycleWeeks) }.days.single().exercises.single()
        assertEquals(listOf(3, listOf(15), 90), listOf(e.sets, e.reps, e.restSeconds)); assertEquals("全角数字也认", listOf(8, 12), read(""""reps":"８－１２"""").days.single().exercises.single().reps)
        assertThrows(ImportException::class.java) { read(""""reps":"-15"""") }
    }
}
