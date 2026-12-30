package app.gymlog

import app.gymlog.data.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 动作库按部位、器械、难易筛选。 */
class MoveFilterTest {
    private val all = Catalog.library
    private val parts = listOf<String?>(null) + all.map { it.part }.distinct()
    private val own = Catalog.Entry("自己加的动作", "其他", Catalog.custom("我的动作"))

    private fun found(f: MoveFilter, entries: List<Catalog.Entry> = all) = entries.filter(f::fits)

    @Test fun 动作库里每个动作都标了难易_说明页和列表是同一个() {
        all.forEach { assertTrue("${it.exercise.name}：${it.level}", it.level in Catalog.levels) }
        ExerciseLibrary.all.forEach { assertTrue("${it.name}：${it.level}", it.level in Catalog.levels) }
        Catalog.all.forEach { assertEquals(it.exercise.name, it.level, Catalog.levelOf(it.exercise.id)) }
        // 三档都要有足够多的动作，不然筛了等于没筛
        Catalog.levels.forEach { level -> assertTrue(level, found(MoveFilter(level = level)).size in 15..120) }
    }

    /** 每行从易到难。加动作、改档位以后，同类的次序不能反过来。 */
    @Test fun 同类动作的难易次序讲得通() {
        listOf(
            "坐姿推胸 哑铃卧推 杠铃卧推", "上斜推胸机 上斜哑铃卧推 上斜杠铃卧推", "跪姿俯卧撑 俯卧撑 钻石俯卧撑", "上斜俯卧撑 俯卧撑 下斜俯卧撑", "辅助双杠臂屈伸 双杠臂屈伸",
            "辅助引体向上 引体向上", "坐姿器械划船 坐姿划船 杠铃划船", "单臂哑铃划船 俯身哑铃划船 杠铃划船", "坐姿推肩 哑铃推举 杠铃推举", "侧平举机 侧平举 绳索侧平举", "哑铃耸肩 杠铃耸肩",
            "绳索下压 颈后臂屈伸 仰卧臂屈伸", "自重深蹲 高脚杯深蹲 杠铃深蹲 杠铃前蹲", "坐姿蹬腿机 腿举", "原地分腿蹲 保加利亚分腿蹲", "壶铃硬拉 硬拉", "罗马尼亚硬拉 杠铃罗马尼亚硬拉",
            "罗马尼亚硬拉 单腿罗马尼亚硬拉", "臀桥 单腿臀桥", "臀推机 史密斯臀推 臀推", "后踢腿机 绳索后踢腿", "卷腹 两头起", "罗马椅提膝 悬垂提膝 悬垂举腿", "平板支撑 侧平板支撑", "死虫式 仰卧举腿", "鸟狗式 平板摸肩", "哑铃深蹲 哑铃火箭推",
        ).forEach { line ->
            val ranks = line.split(' ').map { name -> Catalog.levels.indexOf(all.first { it.exercise.name == name }.level) }
            assertEquals("$line $ranks", ranks.sorted(), ranks)
        }
    }

    @Test fun 要用器械的热身_器械归到其他() {
        val geared = found(MoveFilter("热身", "其他")).map { it.exercise.name }
        assertEquals(listOf("泡沫轴滚上背", "泡沫轴滚大腿前侧", "泡沫轴滚大腿后侧", "泡沫轴滚小腿", "轻打沙袋", "木棍绕肩", "握把俯卧撑", "上下踏板", "斜板拉小腿", "抱球深蹲", "木棍贴背屈髋"), geared)
        // 说明里写了要用器械的，不能标成徒手
        found(MoveFilter("热身", "徒手")).forEach { val gear = ExerciseLibrary.find(it.exercise.id, it.exercise.name)!!.gear; assertTrue("${it.exercise.name}：$gear", listOf("泡沫轴", "沙袋", "木棍", "俯卧撑板", "踏板", "斜板", "药球").none { k -> k in gear }) }
    }

    @Test fun 选了哪一档就只剩哪一档() {
        Catalog.levels.forEach { level -> assertEquals(setOf(level), found(MoveFilter(level = level)).map { it.level }.toSet()) }
        assertEquals("三档加起来不多不少", all.size, Catalog.levels.sumOf { found(MoveFilter(level = it)).size })
        assertEquals(all, found(MoveFilter()))
    }

    @Test fun 列出来的选项点了都不会是空的_先选哪个都一样() {
        for (part in parts) {
            val start = MoveFilter(part)
            for (kit in start.kitsIn(all)) {
                val f = start.copy(kit = kit)
                assertTrue("$f", found(f).isNotEmpty())
                assertTrue("$f 一档都没列", f.levelsIn(all).isNotEmpty())
                f.levelsIn(all).forEach { assertTrue("$f $it", found(f.copy(level = it)).isNotEmpty()) }
            }
            for (level in start.levelsIn(all)) {
                val f = start.copy(level = level)
                assertTrue("$f", found(f).isNotEmpty())
                assertTrue("$f 一类都没列", f.kitsIn(all).isNotEmpty())
                f.kitsIn(all).forEach { assertTrue("$f $it", found(f.copy(kit = it)).isNotEmpty()) }
            }
        }
    }

    @Test fun 没列出来的选项确实没有动作() {
        for (part in parts) for (level in listOf<String?>(null) + Catalog.levels) {
            val f = MoveFilter(part, level = level)
            (Catalog.kits - f.kitsIn(all).toSet()).forEach { assertEquals("$f $it", 0, found(f.copy(kit = it)).size) }
        }
    }

    /** 搜着词的时候，两排标签按搜到的那几个列。 */
    @Test fun 搜着词时_选中的一直列着_没选的点了不会是空的() {
        val walks = all.filter { "走" in it.exercise.name }
        assertEquals(listOf("简单", "中等"), MoveFilter().levelsIn(walks))
        assertEquals("搜到的里没有较难，但正选着它", listOf("简单", "中等", "较难"), MoveFilter(level = "较难").levelsIn(walks))
        assertEquals(listOf("杠铃"), MoveFilter(kit = "杠铃", level = "较难").kitsIn(walks))
        assertEquals("一个都没搜到", emptyList<String>(), MoveFilter().levelsIn(emptyList()))
    }

    @Test fun AI写的难易_认得出才算() {
        fun known(word: String) = Guide(level = word).knownLevel()
        Catalog.levels.forEach { assertEquals(it, known(it)) }
        listOf("", "有基础", "新手", "初级").forEach { assertNull(it, known(it)) }
    }

    @Test fun 换部位以后不会是空的_器械和难易能留就留() {
        for (from in parts) for (kit in listOf<String?>(null) + MoveFilter(from).kitsIn(all)) for (level in listOf<String?>(null) + MoveFilter(from, kit).levelsIn(all)) for (to in parts) {
            val old = MoveFilter(from, kit, level)
            val new = old.toPart(to, all)
            assertEquals(to, new.part)
            assertTrue("$old 换到 $to 是空的", found(new).isNotEmpty())
            if (found(old.copy(part = to)).isNotEmpty()) assertEquals("能留的没留", old.copy(part = to), new)
            else if (level != null && found(MoveFilter(to, level = level)).isNotEmpty()) assertEquals("先放开器械，留住难易", MoveFilter(to, level = level), new)
        }
        assertEquals(MoveFilter(), MoveFilter("胸", "哑铃", "简单").toPart(null, emptyList()))
    }

    @Test fun 自己起名字加的动作没有难易_选了难易就不列() {
        assertNull(own.level)
        val entries = listOf(own) + all
        assertEquals(emptyList<String>(), MoveFilter(own.part).levelsIn(entries))
        assertEquals(listOf(own), found(MoveFilter("胸", "哑铃", "简单").toPart(own.part, entries), entries))
        Catalog.levels.forEach { level -> assertTrue(own !in found(MoveFilter(level = level), entries)) }
        // 起的名字正好是内置动作，就按内置的算
        assertEquals(Catalog.levelOf("plank"), Catalog.Entry("自己加的动作", "其他", Catalog.custom("平板支撑")).level)
    }

    @Test fun 给AI的提示词里也是这三档() {
        val prompt = AppData(plan = plan).aiPrompt("", day("2026-12-29"))
        Catalog.levels.forEach { assertTrue(it, it in prompt.substringAfter("\"level\":").substringBefore(',')) }
        assertTrue("有基础" !in prompt)
    }
}
