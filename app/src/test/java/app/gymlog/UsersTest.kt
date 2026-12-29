package app.gymlog

import app.gymlog.data.*
import app.gymlog.system.*
import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

/** 切换用户：每个人的数据各存各的，换来换去、加、删都不能影响别人。 */
class UsersTest {
    private val fri = day("2026-12-25")
    private fun folder() = Files.createTempDirectory("g").toFile()
    private fun open(dir: File) = Users(dir) { d, name -> Store(d, { plan }, name, { secondPlan }) { builtInPlan } }
    private val none = NewAvatar.Letter

    @Test fun `以前的数据原地不动_就是第一个用户`() {
        val dir = folder(); val old = Store(dir, { plan }, secondPlan = { secondPlan }) { builtInPlan }.apply { update { it.withWeight(fri, 70.0).withTaken(fri, "creatine", true) } }.data
        val before = dir.resolve("gymlog.json").readText()
        val u = open(dir)
        assertEquals(listOf("我"), u.all.map { it.name }); assertNull("一个人用时不写是谁", u.who); assertEquals(old, u.store.data)
        assertEquals("打开看看不能改文件", before, dir.resolve("gymlog.json").readText()); assertFalse(dir.resolve("users.json").exists())
    }
    @Test fun `加了用户就换过去_从零开始_原来那个一点没变`() {
        val dir = folder(); val u = open(dir); u.store.update { it.withWeight(fri, 70.0) }; val mine = u.store.data
        assertTrue(u.add(" 小美 ", none)); assertEquals("小美", u.current.name); assertEquals("小美", u.who)
        val hers = u.store.data
        assertEquals("不带别人以前练过的日子", 0, hers.totalDays()); assertEquals("补剂是空的，自己加", emptyList<Supplement>(), hers.supplements); assertEquals(emptyList<WeightEntry>(), hers.weights); assertEquals("带一份新手计划", builtInPlan, hers.plan)
        u.store.update { it.withWeight(fri, 50.0).withMark(fri, true).copy(dark = true, accent = "TEAL") }
        assertTrue(u.switchTo(1)); assertEquals(mine, u.store.data); assertNull("深色模式也是各管各的", u.store.data.dark)
        val again = open(dir); assertEquals("重新打开还是上次那个人", "我", again.current.name); assertEquals(mine, again.store.data)
        again.switchTo(2); assertEquals(50.0, again.store.data.weights.single().kg, 0.0); assertEquals(1, again.store.data.totalDays())
    }
    @Test fun `换来换去拿到的是同一份_后台写备份不会盖掉新数据`() {
        val u = open(folder()); val a = u.store; u.add("小美", none); val b = u.store; assertNotSame(a, b)
        u.switchTo(1); assertSame(a, u.store); u.switchTo(2); assertSame(b, u.store)
        a.update { it.copy(lastBackup = "2026-12-25") }; assertNull("备份日期记到自己头上", b.data.lastBackup)
    }
    @Test fun `清空只清自己`() {
        val u = open(folder()); u.store.update { it.withWeight(fri, 70.0) }; u.add("小美", none); u.store.update { it.withWeight(fri, 50.0).addSupplement("鱼油") }
        u.store.reset(); assertEquals(emptyList<WeightEntry>(), u.store.data.weights); assertEquals("清空后也不会冒出别人的补剂", emptyList<Supplement>(), u.store.data.supplements)
        u.switchTo(1); assertEquals(70.0, u.store.data.weights.single().kg, 0.0)
    }
    @Test fun `删用户_只删他的文件_后台再写也不会回来`() {
        val dir = folder(); val u = open(dir); u.store.update { it.withWeight(fri, 70.0) }; u.add("小美", NewAvatar.Picture(byteArrayOf(1))); u.store.update { it.withWeight(fri, 50.0) }
        val hers = u.store; assertTrue(dir.resolve("users/2/gymlog.json").exists())
        assertTrue(u.delete(2)); assertEquals("我", u.current.name); assertFalse(dir.resolve("users/2").exists()); assertEquals(70.0, u.store.data.weights.single().kg, 0.0)
        hers.update { it.copy(lastBackup = "2026-12-25") }; assertFalse("备份写完的回调不能把文件又存回来", dir.resolve("users/2").exists())
        assertFalse("最后一个不能删", u.delete(1)); assertEquals(1, u.all.size)
        u.add("小刚", none); assertEquals("编号不重复用", 3, u.current.id); assertEquals(emptyList<WeightEntry>(), u.store.data.weights)
    }
    @Test fun `等备份写完时已经换了人_就不删_不能删错`() {
        val dir = folder(); val u = open(dir); u.store.update { it.withWeight(fri, 70.0) }; u.add("小美", none); u.store.update { it.withWeight(fri, 50.0) }; u.switchTo(1)
        assertFalse(u.delete(2)); assertEquals(2, u.all.size); assertEquals(70.0, u.store.data.weights.single().kg, 0.0); u.switchTo(2); assertEquals(50.0, open(dir).store.data.weights.single().kg, 0.0)
    }
    @Test fun `删除清空以前_记过东西才备份_关了自动备份就不备份`() {
        val u = open(folder()); assertFalse("刚装好的", u.store.data.getsCopy()); u.add("小美", none); assertFalse("刚加的", u.store.data.getsCopy())
        u.store.update { it.withTaken(fri, u.store.data.addSupplement("肌酸").supplements.single().id, true) }; assertTrue(u.store.data.getsCopy()); assertFalse(u.store.data.copy(autoBackup = false).getsCopy())
    }
    @Test fun `只用过计时也算记过东西_删以前要备份`() {
        val u = open(folder()); u.add("小美", none); u.store.update { it.copy(durations = mapOf("2026-12-25" to 1800)) }; assertTrue(u.store.data.getsCopy())
    }
    @Test fun `后台只读_刚加的用户当作空的_坏了的才跳过`() {
        val dir = folder(); assertEquals(AppData(), Store.peek(dir)); dir.resolve("gymlog.json").writeText("{坏"); assertNull(Store.peek(dir))
    }
    @Test fun `删第一个用户_别人的和名单都还在`() {
        val dir = folder(); val u = open(dir); u.edit(1, "小明", NewAvatar.Picture(byteArrayOf(1))); u.store.update { it.withWeight(fri, 70.0) }
        u.add("小美", none); u.store.update { it.withWeight(fri, 50.0) }; u.switchTo(1); val his = u.store
        assertTrue(u.delete(1)); his.update { it.copy(lastBackup = "2026-12-25") }
        assertEquals(setOf("users.json", "users"), dir.list()!!.toSet()); assertEquals("小美", u.current.name); assertEquals(50.0, open(dir).store.data.weights.single().kg, 0.0)
    }
    @Test fun `改昵称和头像_旧图删掉_数据不动`() {
        val dir = folder(); val u = open(dir); u.store.update { it.withWeight(fri, 70.0) }; val data = u.store.data
        assertNull(u.avatarFile(u.current)); assertTrue(u.edit(1, " 小明 ", NewAvatar.Picture(byteArrayOf(1, 2)))); val first = u.avatarFile(u.current)!!
        assertArrayEquals(byteArrayOf(1, 2), first.readBytes()); assertEquals("小明", u.current.name)
        assertTrue(u.edit(1, "大明", NewAvatar.Keep)); assertEquals(first, u.avatarFile(u.current)); Thread.sleep(2)
        assertTrue(u.edit(1, "大明", NewAvatar.Picture(byteArrayOf(3)))); assertFalse(first.exists()); assertArrayEquals(byteArrayOf(3), u.avatarFile(open(dir).current)!!.readBytes())
        assertTrue(u.edit(1, "大明", none)); assertNull(u.current.avatar); assertEquals(0, dir.list()!!.count { it.startsWith("avatar") }); assertEquals(data, u.store.data)
    }
    @Test fun `昵称不能重名_改回自己的可以`() {
        val u = open(folder()); u.add("Amy", none); assertTrue(u.hasName(" amy ")); assertTrue(u.hasName("我")); assertFalse(u.hasName("Amy", except = 2)); assertFalse(u.hasName("小美"))
    }
    @Test fun `备份文件夹_各用各的_改昵称不变_不能当文件名的换掉`() {
        val u = open(folder()); assertEquals("第一个用户和以前一样", "", u.store.folder); assertEquals("健身打卡备份", backupFolder(u.store.folder))
        u.add("小美", none); assertEquals("健身打卡备份/小美", backupFolder(u.store.folder)); u.edit(2, "老婆", NewAvatar.Keep); assertEquals("小美", u.current.folder)
        u.add("小美", none); assertEquals("同名的加编号", "小美3", u.current.folder); u.add("a/b:c", none); assertEquals("abc", u.current.folder); u.add("..", none); assertEquals("用户5", u.current.folder); u.add("../..", none); assertEquals("用户6", u.current.folder)
    }
    @Test fun `备份文件夹_加了编号还重名就接着加`() {
        val u = open(folder()); u.add("小美4", none); u.add("小美", none); u.edit(3, "老婆", NewAvatar.Keep); u.add("小美", none); u.add("用户6", none); u.add("??", none)
        assertEquals(listOf("", "小美4", "小美", "小美44", "用户6", "用户66"), u.all.map { it.folder })
    }
    @Test fun `名单坏了_每个人的数据还在`() {
        val dir = folder(); val u = open(dir); u.store.update { it.withWeight(fri, 70.0) }; u.add("小美", none); u.store.update { it.withWeight(fri, 50.0) }
        dir.resolve("users.json").writeText("{坏了")
        val back = open(dir); assertEquals(listOf(1, 2), back.all.map { it.id }); assertEquals(70.0, back.store.data.weights.single().kg, 0.0); back.switchTo(2); assertEquals(50.0, back.store.data.weights.single().kg, 0.0)
        assertEquals("原来的名单留着没删", 1, dir.list()!!.count { it.startsWith("users-broken") }); assertEquals("重新存了一份好的", listOf("我", "用户2"), open(dir).all.map { it.name })
        back.add("小刚", none); assertEquals(3, back.current.id)
    }
    @Test fun `存不上的时候什么都不变`() {
        val dir = folder(); val u = open(dir); u.add("小美", none); u.switchTo(1)
        // 名单的临时文件写不进去，和空间满了一样
        dir.resolve("users.json.tmp").mkdirs()
        assertFalse(u.switchTo(2)); assertEquals("我", u.current.name); assertFalse(u.add("小刚", none)); assertEquals(2, u.all.size); assertFalse("没加成的文件夹不留着", dir.resolve("users/3").exists())
        assertFalse(u.edit(1, "小明", none)); assertEquals("我", u.current.name); assertFalse(u.delete(1)); assertEquals(2, u.all.size)
    }
    @Test fun `裁头像_一开始取正中间_拖不出边_放大时手指底下那点不动`() {
        val c = Crop(400, 300); assertEquals(listOf(50f, 0f, 300f), listOf(c.left, c.top, c.side))
        val pulled = c.moved(1000f, 500f, 500f, 9999f, 9999f, 1f); assertEquals(listOf(0f, 0f), listOf(pulled.left, pulled.top)); val other = c.moved(1000f, 500f, 500f, -9999f, -9999f, 1f); assertEquals(listOf(100f, 0f), listOf(other.left, other.top))
        val z = c.moved(1000f, 250f, 750f, 0f, 0f, 2f); assertEquals(150f, z.side, 0.01f); assertEquals("横着的点", c.left + 0.25f * c.side, z.left + 0.25f * z.side, 0.01f); assertEquals("竖着的点", c.top + 0.75f * c.side, z.top + 0.75f * z.side, 0.01f)
        val m = z.moved(1000f, 500f, 500f, 100f, 0f, 1f); assertEquals("拖多少动多少", z.left - 0.1f * z.side, m.left, 0.01f)
        assertEquals("缩不到比原来还小", 1f, z.moved(1000f, 500f, 500f, 0f, 0f, 0.01f).zoom, 0f); assertEquals("放大有上限", 6f, c.moved(1000f, 500f, 500f, 0f, 0f, 99f).zoom, 0f)
        val tall = Crop(300, 1000); assertEquals(listOf(0f, 350f), listOf(tall.left, tall.top))
    }
}
