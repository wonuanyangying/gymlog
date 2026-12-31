package app.gymlog

import app.gymlog.data.*
import app.gymlog.ui.facing
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test

/** 练了哪里：3D 人体上哪几块亮、下面写哪几个部位。日期和组数都是编的。 */
class WorkedTest {
    private val muscles = Muscles.read(resource("body3d/muscles.json"))
    private val mon = day("2026-11-02")

    private companion object {
        val RECORDED = listOf("2026-11-03", "2026-11-06", "2026-11-17")
        /** 练哪里：都有哪些叫法。窄握推胸这种写了两处的，一处主要、一处顺带就对。 */
        const val ODD_NAMES = """
        胸：上斜哑铃推举、上斜推举、上斜杠铃推举、史密斯上斜推举、平板哑铃推举、平板推举、仰卧推举、杠铃仰卧推举、哑铃仰卧推举、平卧推举、下斜推举、坐姿胸部推举、器械胸部推举、胸部推举机、上胸推举
        胸：坐姿胸推机、悍马机推胸、地板卧推、龙门架推胸、绳索上斜夹胸、高位夹胸、飞鸟机
        大臂后侧+胸：窄握推胸、窄距推胸
        肩：胸前推举、颈前推举、过顶推举、壶铃推举、悍马机推肩、肩部推举、哑铃侧飞鸟、侧飞鸟、肩部飞鸟、反飞鸟、反式飞鸟、坐姿反飞鸟、蝴蝶机反飞鸟、旋转肩上推举、反向飞鸟机、俯身绳索飞鸟、俯身弹力带飞鸟、坐姿俯身飞鸟
        肩：后三角飞鸟、后肩飞鸟、后束飞鸟、肩部外展、肩关节外展、肩外展、弹力带肩外旋、杠铃前平举、侧平举（单臂）
        背：宽握高位下拉、对握下拉、背阔肌下拉、坐姿拉背、绳索划船、悍马机划船、海豹划船、弹力带划船、宽握引体
        腰：背部伸展、背屈伸、罗马椅背屈伸、俯卧挺身、俯卧背起
        大臂前侧：二头弯举、哑铃交替弯举、曲杠弯举、斜托弯举、绳索二头
        大臂后侧：三头绳索、过头三头伸展、单臂颈后臂屈伸
        小臂：手腕弯举
        臀+大腿前侧：深蹲、负重深蹲、箭步蹲（哑铃）、悍马机腿举、腿部推举、坐姿腿部推举、腿部推举机
        大腿前侧：腿伸展机
        大腿后侧：腿部弯举、坐姿腿部弯举、俯卧腿部弯举、腿后弯举、股二头弯举、股二头肌弯举、腘绳肌弯举、大腿后侧弯举、后勾腿、北欧腿弯举
        臀+大腿后侧：直腿硬拉
        臀+大腿内侧：相扑硬拉（壶铃）
        大腿内侧：大腿内收、坐姿内收
        臀：大腿外展、坐姿外展、髋外展机、后蹬腿、跪姿后蹬腿、臀部后踢、B字臀推、弹力带臀桥
        小腿：坐姿小腿、骑驴提踵
        腹：腹肌训练、空中蹬腿、仰卧蹬腿、核心训练、收腹举腿、交叉登山跑、平板支撑登山跑、滚健腹轮、滚轮卷腹
        """
        const val NOT_TRAINING = """
        绕肩、弹力带绕肩、弹力带过肩、毛巾绕肩、肩部环绕、肩关节环绕、肩绕环、转肩、压肩、开肩、肩部激活、肩部热身、肩部按摩、扩胸运动、滚背、筋膜枪小腿、按摩小腿、弓步压腿、弓箭步压腿、腹式呼吸
        登山机、台阶跑、爬台阶、腿部拉伸、胸椎旋转、慢跑、椭圆机
        """
        /** 光看名字认不准的十个：前五个另有一块也是主要的，后五个名字里看不出练哪里。它们都在动作库里，平时用不着看名字。 */
        val LIKE_WRONG = setOf("下斜俯卧撑", "辅助双杠臂屈伸", "反握高位下拉", "反握引体向上", "六角杠硬拉", "空中自行车", "鸟狗式", "超人式", "抗旋推", "农夫行走")
    }

    /** 做了 [done] 组，另外还排了一组没做。 */
    private fun log(id: String, done: Int, name: String = Catalog.find(id)?.name ?: id, type: String = Exercise.STRENGTH, minutes: Int? = null) =
        ExerciseLog(id, name, type, minutes = minutes, sets = List(done) { SetLog(10.0, 10, true) } + SetLog(10.0, 10))
    private fun data(vararg days: Pair<Int, List<ExerciseLog>>, marks: Set<String> = emptySet(), plan: Plan = Plan()) =
        AppData(plan = plan, marks = marks, sessions = days.map { (after, logs) -> Session(mon.plusDays(after.toLong()).toString(), "d$after", "练", logs) })
    private fun AppData.on(from: Int, to: Int = from) = worked(mon.plusDays(from.toLong()), mon.plusDays(to.toLong()), muscles)
    private fun Worked.lit(muscle: String) = lit(muscles.groups).let { all -> muscles.groups.indexOf(muscle).let { all[it] to all[it + muscles.groups.size] } }
    private fun Worked.main() = main.joinToString("、") { (part, sets) -> "${part.label}$sets" }
    private fun List<BodyPart>.text() = joinToString("、") { it.label }

    @Test fun 只做卧推_胸是主要的_肩和大臂后侧是顺带的_别的没练() {
        val w = data(0 to listOf(log("barbell-bench-press", 3))).on(0)
        assertEquals("胸3", w.main())
        assertEquals("肩、大臂后侧", w.side.text())
        assertEquals("背、大臂前侧、腹、臀、大腿前侧、大腿后侧、小腿", w.none.text())
        assertEquals(1f to 1f, w.lit("chest"))
        assertEquals(0.5f to 0.5f, w.lit("frontDelt"))
        assertEquals("肩只亮前面", 0f to 0f, w.lit("rearDelt"))
        assertEquals(0f to 0f, w.lit("lats"))
        assertEquals("不属于任何肌肉的地方不能亮", 0f to 0f, w.lit("none"))
    }

    @Test fun 没打勾的组不算_一组都没做的动作不亮() {
        val w = data(0 to listOf(log("barbell-bench-press", 1), log("seated-row", 0))).on(0)
        assertEquals("胸1", w.main())
        assertTrue(BodyPart.BACK in w.none)
    }

    @Test fun 一周里同一个部位加在一起_组数多的排前面() {
        val d = data(1 to listOf(log("barbell-squat", 3), log("calf-raise", 2)), 4 to listOf(log("leg-extension", 2), log("leg-curl", 4)), 7 to listOf(log("crunch", 5)))
        assertEquals("大腿前侧5、大腿后侧4、臀3、小腿2", d.on(0, 6).main())
        assertTrue("下周一的不能算进来", BodyPart.ABS in d.on(0, 6).none)
        assertEquals("腹5", d.on(7, 13).main())
        assertEquals("只看那一天", "大腿后侧4、大腿前侧2", d.on(4).main())
        assertEquals("", d.on(2).main())
    }

    @Test fun 专门练过的不再写成顺带() {
        val w = data(0 to listOf(log("barbell-bench-press", 3), log("cable-pushdown", 2))).on(0)
        assertEquals("胸3、大臂后侧2", w.main())
        assertFalse(BodyPart.TRICEPS in w.side)
        assertEquals("两种都有时取深的", 1f to 1f, w.lit("triceps"))
    }

    @Test fun 单边做的动作_左右都亮() {
        val w = data(0 to listOf(log("one-arm-db-row", 2), log("split-squat", 2))).on(0)
        assertEquals(1f to 1f, w.lit("lats"))
        assertEquals(1f to 1f, w.lit("quads"))
        assertEquals("背2、臀2、大腿前侧2", w.main())
    }

    @Test fun 有氧拉伸和滚泡沫轴不算练到_但要说出来() {
        val w = data(0 to listOf(
            log("treadmill-incline", 1, type = Exercise.CARDIO, minutes = 12), log("burpee", 3), log("chest-stretch", 2), log("foam-roll-quads", 1, "泡沫轴滚大腿前侧"),
        )).on(0)
        assertTrue(w.main.isEmpty() && w.side.isEmpty())
        assertEquals(setOf("有氧", "拉伸", "滚泡沫轴"), w.aside)
        assertFalse("有氧不是认不出来", w.unsure)
        assertEquals("动作库里没有的有氧，也是有氧", setOf("有氧"), data(0 to listOf(log("custom-椭圆机", 1, "椭圆机", Exercise.CARDIO, 8))).on(0).aside)
        assertEquals(12, w.cardioMinutes)
        assertEquals("组数和小结里的一样，不含有氧", 1 to 6, w.days to w.sets)
        assertTrue(w.lit(muscles.groups).all { it == 0f })
        assertTrue("没做的有氧不提", data(0 to listOf(log("treadmill-incline", 0, type = Exercise.CARDIO, minutes = 12))).on(0).aside.isEmpty())
    }

    @Test fun 同一天练了两份内容_都算() {
        val d = AppData(sessions = listOf(Session(mon.toString(), "a", "胸", listOf(log("db-fly", 2))), Session(mon.toString(), "b", "腿", listOf(log("leg-curl", 3)))))
        assertEquals("大腿后侧3、胸2", d.on(0).main())
    }

    /** 挑动作的页面不列热身动作，搜不到就会自己新建一个，编号是 custom- 开头。 */
    @Test fun 自己新建的热身和拉伸_也不算练到() {
        fun one(name: String) = data(0 to listOf(log("custom-$name", 3, name))).on(0)
        for ((name, kind) in listOf("泡沫轴滚大腿前侧" to "滚泡沫轴", "泡沫轴滚臀" to "滚泡沫轴", "斜板拉小腿" to "热身动作", "木棍绕肩" to "热身动作", "最伟大拉伸" to "拉伸", "站姿大腿后侧拉伸" to "拉伸", "小腿放松" to "拉伸", "波比跳" to "有氧")) {
            assertEquals(name, setOf(kind), one(name).aside)
            assertTrue(name, one(name).main.isEmpty() && one(name).unknown.isEmpty())
        }
        assertEquals("真要用力的，当正式动作做就算", "胸3", one("握把俯卧撑").main())
        assertEquals("臀3、大腿前侧3", one("抱球深蹲").main())
    }

    @Test fun 自己起名字加的_是别的叫法就认得_认不出来要说() {
        val w = data(0 to listOf(log("custom-平板卧推（哑铃）", 2, "平板卧推（哑铃）"), log("custom-小明教的那个", 2, "小明教的那个")), 1 to listOf(log("custom-小明教的那个", 1, "小明教的那个"))).on(0, 6)
        assertEquals("胸2", w.main())
        assertEquals("做过两次也只说一遍", listOf("小明教的那个"), w.unknown)
        assertTrue("有认不出来的，没练到就说不准", w.unsure && w.guessed.isEmpty())
    }

    private fun named(name: String) = data(0 to listOf(log("custom-$name", 3, name))).on(0)

    @Test fun 文字计划里只写了大概的名字_也知道练哪里_但说明是猜的() {
        val w = named("深蹲")
        assertEquals("臀3、大腿前侧3", w.main())
        assertEquals(listOf("深蹲"), w.guessed)
        assertTrue("是猜的，没练到就说不准", w.unsure && w.unknown.isEmpty())
        assertFalse("动作库里有的不是猜的", data(0 to listOf(log("barbell-squat", 3))).on(0).unsure)
        for (name in listOf("小明教的", "箱式跳", "负重行军", "背包客", "髋外旋", "胸椎灵活性")) assertNull(name, likeMove(name))
    }

    /** 健身房里常见的叫法，动作库里没有，字面上又容易认到别的部位。 */
    @Test fun 容易认错的动作名() {
        ODD_NAMES.trim().lines().map { it.trim() }.forEach { line ->
            val parts = line.substringBefore("：").split("+").toSet()
            line.substringAfter("：").split("、").forEach { name -> assertEquals(name, parts, named(name).let { w -> if (name.startsWith("窄")) (w.main.map { it.first } + w.side).map { it.label }.toSet() intersect parts else w.main.map { it.first.label }.toSet() }) }
        }
        NOT_TRAINING.trim().lines().flatMap { it.trim().split("、") }.forEach { assertTrue("$it 不是练部位", named(it).main.isEmpty()) }
    }

    @Test fun 括号里的备注不能盖过名字() {
        for ((name, main) in listOf("坐姿划船（拉到腹部）" to "背3", "俯身划船（核心收紧）" to "背3", "前平举（掌心朝下）" to "肩3", "罗马尼亚硬拉（感受大腿后侧拉伸）" to "臀3、大腿后侧3", "侧平举（肩膀放松）" to "肩3", "腿举机（提踵）" to "小腿3")) assertEquals(name, main, named(name).main())
        for (name in listOf("肩（拉伸）", "胸（静态拉伸）", "背（放松）", "臀（泡沫轴）")) assertTrue(name, named(name).main.isEmpty())
        for ((name, main) in listOf("过肩推举" to "肩3", "卧推热身组" to "胸3", "呼吸深蹲" to "臀3、大腿前侧3")) assertEquals("带这几个字的也有正经在练的：$name", main, named(name).main())
    }

    @Test fun 先认动作库_再看说明_最后才看名字() {
        for ((name, main) in listOf("RDL" to "臀3、大腿后侧3", "驴踢" to "臀3", "螃蟹步" to "臀3")) {
            assertNull("$name 光看名字认不出，靠的是别的叫法", likeMove(name))
            assertEquals(name, main, named(name).main())
            assertFalse(name, named(name).unsure)
        }
        assertEquals("没有说明，看名字", "肩3", named("壶铃推举").main())
        val told = AppData(sessions = listOf(Session(mon.toString(), "d", "背", listOf(log("k", 3, "壶铃推举")), extra = listOf(Exercise("k", "壶铃推举", guide = Guide(primary = "背阔肌")))))).on(0)
        assertEquals("说明写着练背，就听说明的", "背3", told.main())
        assertFalse(told.unsure)
    }

    /** 动作库里两百来个动作的名字拿来考这套规则：认出来的主要部位几乎都和 3D 一样，用在别的名字上才放心。 */
    @Test fun 看名字认部位_和动作库对得上() {
        val lifts = Catalog.all.filter { !it.exercise.isCardio && it.part !in setOf("有氧", "拉伸") }
        assertTrue(lifts.size > 150)
        fun partsOf(on: Set<String>) = BodyPart.entries.filter { p -> p.muscles.any(on::contains) }.toSet()
        val wrong = lifts.filter { e -> partsOf(likeMove(e.exercise.name)?.let { muscles.moves.getValue(it)[0] }.orEmpty()) != partsOf(muscles.moves.getValue(e.exercise.id)[0]) }.map { it.exercise.name }.toSet()
        assertEquals(LIKE_WRONG, wrong)
    }

    @Test fun AI写的新动作_按它的说明认_在哪儿写的都找得到() {
        val guide = Guide(primary = "臀中肌（屁股外侧）、股四头肌", secondary = "核心、大腿后侧和臀大肌、肩膀（帮你稳住雪橇）")
        val new = Exercise("sled-push", "推雪橇", guide = guide)
        fun check(where: String, d: AppData) = d.on(0).let { w ->
            assertEquals(where, "臀2、大腿前侧2", w.main())
            assertEquals("$where：主要的里已经有臀；肚子和肩膀只是绷着", "大腿后侧", w.side.text())
            assertFalse(where, w.unsure)
        }
        val logs = listOf(log("sled-push", 2, "推雪橇"))
        val plan = Plan(days = listOf(PlanDay("mon", 1, exercises = listOf(new))))
        check("现在的计划", data(0 to logs, plan = plan))
        check("换掉的计划", data(0 to logs).copy(previousPlan = plan))
        check("改之前的计划", data(0 to logs).copy(beforeEdit = plan))
        check("那天临时加的", AppData(sessions = listOf(Session(mon.toString(), "d", "腿", logs, extra = listOf(new)))))
        check("那天换上的", AppData(sessions = listOf(Session(mon.toString(), "d", "腿", logs, swaps = mapOf("x" to new)))))
        fun vague(name: String) = AppData(sessions = listOf(Session(mon.toString(), "d", "腿", listOf(log("v", 2, name)), extra = listOf(Exercise("v", name, guide = Guide(part = "腿和臀", primary = "全身都会累")))))).on(0)
        assertEquals("说明太笼统就看名字", "背2", vague("弹力带划船").main())
        assertEquals("名字也看不出，不拿大类去猜", listOf("推雪橇"), vague("推雪橇").unknown)
        val half = AppData(sessions = listOf(Session(mon.toString(), "d", "腿", logs, extra = listOf(new.copy(guide = Guide(primary = "臀大肌、足底筋膜")))))).on(0)
        assertEquals("说明里有认不出的，认出来的照算，但说不准", "臀2" to listOf("推雪橇"), half.main() to half.guessed)
        assertEquals("练肚子的动作，肚子才算", "腹2", AppData(sessions = listOf(Session(mon.toString(), "d", "腹", logs, extra = listOf(new.copy(guide = Guide(primary = "腹直肌", secondary = "腹斜肌")))))).on(0).main())
    }

    @Test fun 只是绷着稳住身体的_不算顺带练到() {
        val legs = data(0 to listOf(log("barbell-squat", 3), log("goblet-squat", 3))).on(0)
        assertEquals("深蹲绷肚子、抱哑铃，大腿后侧只搭一点力，都不算练到", "胸、背、肩、大臂前侧、大臂后侧、腹、大腿后侧、小腿", legs.none.text())
        val arms = data(0 to listOf(log("cable-pushdown", 3), log("overhead-triceps-extension", 3), log("straight-arm-pulldown", 3))).on(0)
        assertTrue(BodyPart.ABS in arms.none && BodyPart.SHOULDER in arms.none)
        assertEquals("划船时大臂前侧真的在用力", true, BodyPart.BICEPS in data(0 to listOf(log("seated-row", 3))).on(0).side)
        Catalog.all.filter { it.part !in setOf("核心", "有氧", "拉伸") && !it.exercise.isCardio }.forEach { e ->
            assertTrue("${e.exercise.name} 不是练肚子的，肚子不能算顺带练到", muscles.moves.getValue(e.exercise.id)[1].none { it == "abs" || it == "obliques" })
        }
    }

    @Test fun 照计划练但没做腹_看得出来腹没练() {
        val week = builtInPlan.days.mapIndexed { i, d -> i to d.exercises.filter { !it.isCardio && it.id !in setOf("dead-bug", "crunch") }.map { log(it.id, it.sets, it.name) } }.toTypedArray()
        assertEquals("腹", data(*week).on(0, 6).none.text())
        val noHinge = builtInPlan.days.mapIndexed { i, d -> i to d.exercises.filter { !it.isCardio && it.id !in setOf("leg-curl", "romanian-deadlift") }.map { log(it.id, it.sets, it.name) } }.toTypedArray()
        assertEquals("光深蹲，大腿后侧还是没练", "大腿后侧", data(*noHinge).on(0, 6).none.text())
    }

    @Test fun 只打了卡没记动作的日子_单独说() {
        val d = data(0 to listOf(log("db-fly", 2)), marks = setOf(mon.toString(), mon.plusDays(2).toString(), mon.plusDays(8).toString()))
        assertEquals("记了动作的那天不用提，下周的也不提", listOf(mon.plusDays(2)), d.on(0, 6).blank)
        assertEquals(listOf(mon.plusDays(2)), d.on(2).blank)
        assertEquals("只打了卡的也算一天", 2 to 2, d.on(0, 6).let { it.days to it.sets })
        assertEquals(1 to 0, d.on(2).let { it.days to it.sets })
        assertEquals(0 to 0, d.on(3).let { it.days to it.sets })
        assertTrue("那天练了什么不知道，没练到就说不准", d.on(0, 6).unsure)
        assertFalse(d.on(0).unsure)
    }

    @Test fun 小地方没练到不提_练到了才写() {
        val none = data(0 to listOf(log("db-fly", 2))).on(0).none
        assertTrue(none.none { it.small })
        val w = data(0 to listOf(log("wrist-curl", 2), log("romanian-deadlift", 3), log("shrug", 1))).on(0)
        assertEquals("臀3、大腿后侧3、小臂2、脖子到肩膀1", w.main())
        assertEquals("腰", w.side.text())
    }

    @Test fun 每个力量动作都知道练哪里_肌肉都有对应的部位() {
        assertEquals("动作表和说明对得上", ExerciseLibrary.all.map { it.id }.toSet(), muscles.moves.keys)
        val named = BodyPart.entries.flatMap { it.muscles.toList() }
        assertEquals("一块肌肉只归一个部位", named.size, named.toSet().size)
        assertEquals("人体模型上的每一块都有名字", muscles.groups.drop(1).toSet(), named.toSet())
        assertEquals("和着色器里的编号一样多", 20, muscles.groups.size)
        muscles.moves.forEach { (id, on) ->
            assertEquals(id, 2, on.size)
            assertTrue("$id 没写主要练哪里", on[0].isNotEmpty())
            assertTrue("$id 主要的和顺带的重复了", (on[0] intersect on[1]).isEmpty())
            assertTrue("$id 里有不认识的肌肉", named.containsAll(on[0] + on[1]))
        }
        Catalog.all.filter { !it.exercise.isCardio }.forEach { assertNotNull(it.exercise.name, muscles.of(it.exercise.id, it.exercise.name) { null }) }
    }

    @Test fun 动作表和3D里亮的是同一份_顺带的里只少了绷着的() {
        File("src/main/assets/body3d/moves").listFiles()!!.forEach { file ->
            val head = head(file)
            fun names(key: String) = head.getValue(key).jsonArray.map { muscles.groups[it.jsonPrimitive.int % 100] }.toSet()
            val (main, side) = muscles.moves.getValue(file.name.removeSuffix(".bin"))
            assertEquals(file.name, names("on"), main)
            assertTrue("${file.name} 的顺带里多出了 3D 里不亮的", (names("aid") - names("on")).containsAll(side))
        }
    }

    @Test fun 站姿的骨头和人体模型一样多_自己不发力() {
        val head = head(File("src/main/assets/body3d/stand.bin"))
        assertEquals(Json.parseToJsonElement(resource("body3d/body.json")).jsonObject.getValue("parents").jsonArray.size, head.getValue("bones").jsonArray.size)
        assertTrue(head.getValue("on").jsonArray.isEmpty() && head.getValue("aid").jsonArray.isEmpty() && head.getValue("parts").jsonArray.isEmpty())
    }

    private fun head(file: File) = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN).let { Json.parseToJsonElement(ByteArray(it.getInt()).also(it::get).decodeToString()).jsonObject }

    /** 说明是另外一个人写的文字，和 3D 数据互相印证：认字的规则在这两百多个动作上几乎都对，用在 AI 写的说明上才放心。 */
    @Test fun 从说明里认肌肉_和3D对得上() {
        val wrong = ExerciseLibrary.all.filter { musclesIn(it.primary) != muscles.moves.getValue(it.id)[0] }.map { it.name }.toSet()
        // 前两个写了 3D 里没单独分出来的肩袖和肩膀；后两个是一整圈肩膀、中下斜方肌，画的时候挑了最主要的
        assertEquals(setOf("绳索肩外旋", "战绳", "开合跳", "靠墙天使", "胸椎旋转"), wrong)
        assertEquals(setOf("lats", "midBack"), musclesIn("背"))
        assertEquals(setOf("quads", "hams", "glutes"), musclesIn("腿和臀"))
        assertEquals(setOf("biceps", "triceps"), musclesIn("手臂"))
        assertEquals("括号里是解释，不再认一遍", setOf("lowBack"), musclesIn("竖脊肌（腰两侧，靠近屁股）"))
        assertEquals("股二头肌在大腿上，不是手臂", setOf("hams"), musclesIn("股二头肌"))
        assertTrue(musclesIn("").isEmpty() && musclesIn("全身").isEmpty())
    }

    /** AI 写说明时的常见叫法，字面上像别的部位。 */
    @Test fun 容易认错的叫法() {
        val names = mapOf(
            "斜方肌中束" to "midBack", "胸大肌中束" to "chest", "三角肌中束" to "sideDelt", "中束" to "sideDelt", "三角肌" to "frontDelt sideDelt rearDelt", "小腿三头肌（腓肠肌、比目鱼肌）" to "calves",
            "股内侧肌" to "quads", "股直肌" to "quads", "股后肌群" to "hams", "上臂后侧" to "triceps", "侧腹" to "obliques", "腹内外斜肌" to "obliques", "下腹" to "abs", "小腿前侧" to "shins",
            "手臂后侧（肱三头肌）" to "triceps", "手臂前面" to "biceps", "手臂（肱三头肌）" to "triceps", "后肩、上背" to "rearDelt midBack", "前肩" to "frontDelt", "腿部（股四头肌、臀大肌）" to "quads glutes", "斜方肌（中下束）" to "midBack", "三角肌（后束）" to "rearDelt", "肩（三角肌后束）" to "rearDelt", "肩（前束）" to "frontDelt", "背（斜方肌中下束）" to "midBack", "腹（腹斜肌）" to "obliques",
            "后背（腰两侧，靠近屁股）" to "lats midBack", "大腿（屁股下面那一块）" to "quads hams", "三角肌（靠近胸的那一头）" to "frontDelt sideDelt rearDelt", "背（背阔肌、斜方肌中下部）" to "lats midBack", "臀大肌（屁股" to "glutes", "重点#1（臀大肌）" to "glutes", "#3#" to "", "胸锁乳突肌" to "", "肩胛稳定肌群" to "",
        )
        names.forEach { (text, expected) -> assertEquals(text, expected.split(" ").filter { it.isNotEmpty() }.toSet(), musclesIn(text)) }
    }

    /** 给 AI 的话里让它只用页面上这些部位的叫法，那就都得认得。 */
    @Test fun 页面上的部位名都认得() {
        BodyPart.entries.forEach { part -> assertTrue(part.label, musclesIn(part.label).let { it.isNotEmpty() && part.muscles.toList().containsAll(it) }) }
        assertTrue(BodyPart.entries.joinToString("、") { it.label } in AppData(plan = plan).aiPrompt("", mon))
    }

    private fun span(weekly: Boolean, at: String? = null, recorded: List<String> = RECORDED, today: String = "2026-11-19") = WorkedSpan(recorded.map(::day), day(today), weekly, at?.let(::day))
    private fun WorkedSpan.shows() = "$from $to"

    @Test fun 一天一天翻_只停在练过的日子和今天() {
        assertEquals("先看最近练的一天", "2026-11-17 2026-11-17", span(false).shows())
        assertEquals(day("2026-11-06") to day("2026-11-19"), span(false).let { it.before to it.after })
        assertEquals("今天没练也能翻到，再往后没有了", null, span(false, "2026-11-19").after)
        assertEquals("最早那天往前没有了", null, span(false, "2026-11-03").before)
        assertEquals("停的那天后来没有记录了，就回最近的", "2026-11-17 2026-11-17", span(false, "2026-11-09").shows())
        assertTrue(span(false, "2026-11-19").current)
        assertFalse(span(false).current)
        assertEquals("一次都没练过，就看今天", "2026-11-19 2026-11-19", span(false, recorded = emptyList()).shows())
        assertNull(span(false, recorded = emptyList()).before)
    }

    @Test fun 一周一周翻_中间空着的周也停() {
        val now = span(true)
        assertEquals("2026-11-16 2026-11-22", now.shows())
        assertTrue(now.current)
        assertNull("这周是最后一周", now.after)
        val last = span(true, now.before.toString())
        assertEquals("2026-11-09 2026-11-15", last.shows())
        assertTrue(last.lastWeek && !last.current)
        val first = span(true, last.before.toString())
        assertEquals("2026-11-02 2026-11-08", first.shows())
        assertNull("最早那周往前没有了", first.before)
        assertEquals(day("2026-11-09"), first.after)
        assertNull("没有记录，往前翻不动", span(true, recorded = emptyList()).before)
    }

    @Test fun 一天和一周来回换_停在同一周() {
        assertEquals("换成看一天，停在那周最后练的一天", day("2026-11-06"), span(true, "2026-11-02").inDays())
        assertNull("那周没练，就看最近的", span(true, "2026-11-09").inDays())
        assertEquals("2026-11-02 2026-11-08", span(true, "2026-11-06").shows())
        val monday = span(true, today = "2026-11-23")
        assertNull("这周还没练，换过去再换回来还是这周", monday.inDays())
        assertNull("看着这周换过去的不记死在哪天，练完再看就是今天", span(true, "2026-11-17").inDays())
        assertEquals("2026-11-23 2026-11-29", span(true, monday.inDays()?.toString(), today = "2026-11-23").shows())
    }

    @Test fun 记过动作的日子_不含没打勾的和以后的() {
        val d = data(3 to listOf(log("db-fly", 1)), 1 to listOf(log("db-fly", 2)), 2 to listOf(log("db-fly", 0)), 9 to listOf(log("db-fly", 1)))
        assertEquals(listOf(mon.plusDays(1), mon.plusDays(3)), d.recordedDates(mon.plusDays(5)))
    }

    @Test fun 转到哪一面就写哪一面() {
        assertEquals(listOf("正面", "左侧", "背面", "右侧", "正面"), listOf(0f, 90f, 180f, 270f, 360f).map(::facing))
        assertEquals("往回转也对", listOf("右侧", "背面", "正面"), listOf(-90f, -180f, -720f).map(::facing))
        assertEquals(listOf("正面", "左侧"), listOf(40f, 50f).map(::facing))
    }
}
