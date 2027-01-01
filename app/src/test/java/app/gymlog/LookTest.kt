package app.gymlog

import app.gymlog.data.*
import app.gymlog.ui.lookDate
import app.gymlog.ui.lookSeconds
import app.gymlog.system.Coach
import app.gymlog.system.CoachError
import app.gymlog.system.getsCopy
import app.gymlog.system.kept
import app.gymlog.system.needsBackup
import java.io.File
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LookTest {
    @get:Rule val temp = TemporaryFolder()
    private val start = 1_800_000_000_000L
    private val look = Look(UUID.randomUUID().toString(), "2031-03-08", "sample-move", "测试动作", start, "帮我看脚跟", frameCount = 48)
    private fun json(text: String) = AppJson.parseToJsonElement(text).jsonObject
    private fun reply(state: String, fields: String = "") = json("""{"id":"${look.id}","state":"$state"$fields}""")
    private fun openUsers() = Users(temp.root) { dir, folder -> Store(dir, folder = folder) { Plan() } }

    @Test fun `每四分之一秒一张_选多长截多长_最多三十秒`() {
        assertEquals(listOf(0L, 250L, 500L, 750L), frameTimes(1000))
        assertEquals(1000L, frameTimes(1001).last())
        assertEquals(emptyList<Long>(), frameTimes(-1))
        assertEquals(72, frameTimes(17_900).size)
        val times = frameTimes(30_000)
        assertEquals(MAX_FRAMES, times.size)
        assertEquals(29_750L, times.last())
        assertEquals(times, frameTimes(61_000))
    }

    @Test fun `三十秒以内整段都选上_更长的先选正中间`() {
        for (duration in listOf(1000L, 12_340L, 30_000L)) assertEquals(Span(0, duration), defaultSpan(duration))
        assertEquals(Span(5240, 35_240), defaultSpan(40_480))
    }

    @Test fun `拖两头改长短_顶到三十秒就带着另一头走_不会短到看不出一下`() {
        val long = 60_000L
        val middle = Span(15_000, 45_000)
        assertEquals(Span(20_000, 45_000), middle.startAt(20_000, long))
        assertEquals(Span(15_000, 40_000), middle.endAt(40_000, long))
        assertEquals(Span(5000, 35_000), middle.startAt(5000, long)) // 往外拖，结尾跟着往前
        assertEquals(Span(25_000, 55_000), middle.endAt(55_000, long))
        assertEquals(Span(0, 30_000), middle.startAt(-900, long))
        assertEquals(Span(30_000, 60_000), middle.endAt(99_000, long))
        assertEquals(Span(43_000, 45_000), middle.startAt(59_000, long)) // 两头不能碰到一起
        assertEquals(Span(15_000, 17_000), middle.endAt(0, long))
        assertEquals(Span(0, 30_000), middle.movedTo(-5000, long))
        assertEquals(Span(30_000, 60_000), middle.movedTo(50_000, long))
        assertEquals(Span(55_000, 60_000), Span(3000, 8000).movedTo(59_000, long))
        // 视频本身就不到两秒，只能整段发
        assertEquals(Span(0, 1200), Span(0, 1200).startAt(900, 1200))
        assertEquals(Span(0, 1200), Span(0, 1200).endAt(100, 1200))
    }

    @Test fun `怎么拖都在视频里_不超过三十秒`() {
        val dice = java.util.Random(7)
        for (duration in listOf(1000L, 1999L, 2000L, 9_870L, 30_000L, 30_001L, 600_000L)) {
            var span = defaultSpan(duration)
            repeat(400) {
                val to = (dice.nextDouble() * 1.4 * duration - .2 * duration).toLong()
                span = when (dice.nextInt(3)) { 0 -> span.startAt(to, duration); 1 -> span.endAt(to, duration); else -> span.movedTo(to, duration) }
                assertTrue("$span / $duration", span.start >= 0 && span.end <= duration && span.length in minOf(2000, duration)..MAX_LOOK_MS)
            }
        }
    }

    @Test fun `带整段视频时说明是看视频_没压成就和以前一样只发截图`() {
        val frames = listOf(LookFrame(.0, "a"), LookFrame(7.5, "b"))
        val body = lookRequest(look.copy(frameCount = 120), "准备好", frames, "4x6", "整段")
        assertEquals(setOf("id", "kind", "video", "move", "guide", "note", "grid", "duration", "frames"), body.keys)
        assertEquals("video", body["kind"]!!.jsonPrimitive.content)
        assertEquals("整段", body["video"]!!.jsonPrimitive.content)
        assertEquals(30.0, body["duration"]!!.jsonPrimitive.double, 0.0)
        val old = lookRequest(look, "准备好", frames, "4x6")
        assertFalse("kind" in old || "video" in old)
    }

    @Test fun `宫格最多四十八格_再长就从头到尾均匀地挑`() {
        assertEquals((0 until 48).toList(), cellFrames(48))
        assertEquals(listOf(0, 1, 2), cellFrames(3))
        for (count in 49..MAX_FRAMES) {
            val cells = cellFrames(count)
            assertEquals(48, cells.size)
            assertEquals(0, cells.first())
            assertTrue(cells.zipWithNext().all { (a, b) -> b - a in 1..3 } && count - cells.last() in 1..3)
        }
    }

    @Test fun `压视频用的框是16的倍数_在画面里_盖住人动的地方`() {
        for ((w, h) in listOf(720 to 1280, 1280 to 720, 1280 to 1280, 405 to 720, 1279 to 963)) for (left in 0..w - 40 step 97) for (top in 0..h - 40 step 89) {
            for ((bw, bh) in listOf(40 to 40, 333 to 517, w to h)) {
                val box = FrameBox(left, top, minOf(w, left + bw), minOf(h, top + bh))
                val fit = box.forEncoder(w, h)
                assertTrue("$box → $fit", fit.width % 16 == 0 && fit.height % 16 == 0 && fit.left >= 0 && fit.top >= 0 && fit.right <= w && fit.bottom <= h)
                assertTrue("$box → $fit", fit.width >= 320 && fit.height >= 320)
                // 画面本身不是 16 的倍数时，最多切掉边上的 15 点
                assertTrue("$box → $fit", fit.left <= box.left + 15 && fit.right >= box.right - 15 && fit.top <= box.top + 15 && fit.bottom >= box.bottom - 15)
            }
        }
        assertEquals(FrameBox(0, 0, 720, 1280), FrameBox(0, 0, 720, 1280).forEncoder(720, 1280))
    }

    @Test fun `发送只带动作说明备注和画面_时间从片段的零开始`() {
        val selected = look.copy(startMs = 4240)
        assertEquals((0 until 48).toList(), cellFrames(selected.frameCount))
        val grid = lookGrid(16, 9, selected.frameCount)
        val frames = grid.frameGroups(selected.frameCount).map { LookFrame(frameSeconds(it.first), "frame-${it.first}") }
        val body = lookRequest(selected, "准备好", frames, grid.label)
        assertEquals(setOf("id", "move", "guide", "note", "grid", "duration", "frames"), body.keys)
        assertEquals(selected.id, body["id"]!!.jsonPrimitive.content)
        assertEquals(selected.move, body["move"]!!.jsonPrimitive.content)
        assertEquals("准备好", body["guide"]!!.jsonPrimitive.content)
        assertEquals(selected.note, body["note"]!!.jsonPrimitive.content)
        assertEquals("2x4", body["grid"]!!.jsonPrimitive.content)
        assertEquals(json("""{"t":2.0,"jpg":"frame-8"}"""), body["frames"]!!.jsonArray[1])
        val single = lookRequest(look.copy(note = "字".repeat(208)), "标".repeat(4090), listOf(LookFrame(.25, "jpg")), grid = null)
        assertFalse(single.containsKey("grid"))
        assertEquals("字".repeat(199) + "🙂", ("字".repeat(199) + "🙂尾").lookNote())
        assertEquals(200, single["note"]!!.jsonPrimitive.content.length)
        assertEquals(4000, single["guide"]!!.jsonPrimitive.content.length)
        assertEquals(.25, single["frames"]!!.jsonArray.single().jsonObject["t"]!!.jsonPrimitive.double, 0.0)
    }

    private fun moving(w: Int, h: Int, count: Int, pixel: (Int, Int, Int) -> Int) =
        motionCrop(w, h, (0 until count).asSequence().map { n -> ByteArray(w * h) { pixel(n, it % w, it / w).toByte() } })

    @Test fun `整段的明暗差到26就算_一个孤点和一对噪点都不能拉大框`() {
        for (count in listOf(4, 11, 48)) {
            fun detect(delta: Int) = moving(90, 90, count) { n, x, y ->
                val body = x in 30 until 50 && y in 30 until 60
                val noise = y == 2 && x in 1..2 || x == 89 && y == 89
                if (n == count / 2 && (body || noise)) 120 + delta else 120
            }
            assertNull(detect(25))
            // 外框 20×30，每边再留 5 像素。
            assertEquals(LookCrop(25.0/90, 25.0/90, 55.0/90, 65.0/90), detect(26))
        }
    }

    @Test fun `横竖和方形都留足活动两端_靠边就贴边`() {
        for (h in listOf(50, 90, 160)) {
            val crop = moving(90, h, 8) { n, x, y ->
                val here = (n == 2 && x in 0..9) || (n == 6 && x in 28..36)
                if (here && y in 11..30) 230 else 40
            }
            // 两块隔着的运动范围都要留下，长边 37，各留 6 像素。
            assertEquals(LookCrop(0.0, 5.0 / h, 43.0 / 90, 37.0 / h), crop)
        }
    }

    @Test fun `一点点在动或整个背景在动都用原图`() {
        assertNull(moving(90, 90, 48) { n, x, y -> if (n % 2 == 0 && x in 31..35 && y in 31..35) 200 else 1 })
        assertNull(moving(90, 160, 5) { n, _, _ -> if (n == 0) 0 else 255 })
        assertNull(moving(90, 50, 8) { _, _, _ -> 105 })
        assertNull(moving(90, 90, 1) { _, x, _ -> x })
        assertNull(motionCrop(90, 90, emptySequence()))
    }

    @Test fun `运动点够百分之一才裁_留边后占四分之三就用全图`() {
        fun block(w: Int, h: Int, missingCorner: Boolean = false) = moving(90, 90, 4) { n, x, y ->
            val inside = x in 15 until 15 + w && y in 15 until 15 + h
            if (n == 1 && inside && !(missingCorner && x == 15 && y == 15)) 255 else 100
        }
        assertNotNull(block(9, 9))
        assertNull(block(9, 9, true))
        assertNull(block(65, 65))
    }

    @Test fun `常见长宽比按两到四列依次试_短片优先大图格`() {
        assertEquals(LookGrid(2, 4, 405), lookGrid(16, 9, 48))
        assertEquals(LookGrid(3, 4, 480), lookGrid(1, 1, 48))
        assertEquals(LookGrid(4, 3, 640), lookGrid(9, 16, 48))
        assertEquals(LookGrid(2, 1, 1280), lookGrid(9, 16, 4))
        assertEquals(LookGrid(4, 2, 980), lookGrid(1, 12, 48))
        assertEquals(LookGrid(2, 6, 34), lookGrid(720, 1, 48))
    }

    @Test fun `所有帧数和极端比例都能放进六张_顺序和尾帧不丢`() {
        val sizes = listOf(1, 3, 9, 16, 63, 90, 1001, Int.MAX_VALUE)
        for (w in sizes) for (h in sizes) for (count in 0..48) {
            val grid = lookGrid(w, h, count)
            val pages = grid.frameGroups(count)
            assertEquals(1440, grid.columns * grid.cellWidth)
            assertTrue(grid.columns in 2..4 && grid.rows in 1..6 && grid.cellHeight * grid.rows in 1..1960)
            assertTrue(pages.size <= 6)
            assertEquals((0 until count).toList(), pages.flatMap { it.toList() })
            assertTrue(pages.all { it.count() <= grid.capacity })
            assertEquals((0 until count step grid.capacity).map(::frameSeconds), pages.map { frameSeconds(it.first) })
        }
        assertEquals(listOf(0..0, 1..1), (null as LookGrid?).frameGroups(2))
    }

    @Test fun `旧记录和损坏的范围回到原图_新的范围跟着备份和状态保存`() {
        val old = AppJson.decodeFromString(Look.serializer(), """{"id":"${look.id}","date":"2031-03-08","exerciseId":"demo","move":"样例","sentAt":1}""")
        assertNull(old.crop)
        assertEquals(FrameBox(0,0,720,400), old.crop.inFrame(720,400))
        assertEquals(FrameBox(0,0,720,400), LookCrop(.5, .2, .1, 1.2).inFrame(720,400))
        val framed = look.copy(crop = LookCrop(.125, .25, .875, .75))
        assertEquals(FrameBox(90,100,630,300), framed.crop.inFrame(720,400))
        val returned = parseBackup(AppData(looks = listOf(framed)).toBackupText()).looks.single()
        assertEquals(framed, returned)
        assertEquals(framed.crop, returned.withReply(reply("done", ""","result":{"seen":"full"}""")).crop)
        assertEquals(framed.crop, returned.failed("断线", true).retry().crop)
    }

    @Test fun `日期和界面上的秒数写给人看_宫格标记仍是四分之一秒`() {
        val today = day("2031-03-08")
        assertEquals("今天", "2031-03-08".lookDate(today))
        assertEquals("昨天", "2031-03-07".lookDate(today))
        assertEquals("3月4日", "2031-03-04".lookDate(today))
        assertEquals("日期不详", "未知".lookDate(today))
        assertEquals(3L, lookSeconds(3250))
        assertEquals(6L, lookSeconds(5500))
        assertEquals(3.25, frameSeconds(13), 0.0)
    }

    @Test fun `说明优先内置_再用计划里的详解和简短要领`() {
        val guide = Guide(setup = listOf("摆好"), steps = listOf("抬起"), standard = listOf("停稳"), mistakes = listOf("别晃"))
        val custom = Exercise(id = look.exerciseId, name = look.move, guide = guide)
        assertEquals("准备\n摆好\n\n步骤\n抬起\n\n标准\n停稳\n\n常见错误\n别晃", lookGuide(custom))
        val library = ExerciseLibrary.all.first { it.setup.isNotEmpty() }
        val known = lookGuide(custom.copy(id = library.id, name = library.name))
        assertTrue(known.contains(library.setup.first()))
        assertEquals(lookGuide(custom.copy(id = library.id, name = library.name, guide = null)), known)
        assertEquals("落脚轻", lookGuide(custom.copy(guide = null, cues = listOf("落脚轻"))))
        assertEquals("", lookGuide(custom.copy(guide = null)))
        assertEquals(4000, lookGuide(custom.copy(guide = guide.copy(setup = listOf("很长".repeat(3000))))).length)
    }

    @Test fun `乱类型乱时刻和空条目收拾干净_要紧的排在前面`() {
        val report = readLookResult(json("""{"seen":"partly","same_move":"true","summary":"  再稳一点  ","reps":-9,
            "good":[{}," 稳 ","稳",2,null," "],"unsure":true,"film":{},"fix":[42,{},{"title":"另一处","when":"NaN"},
            {"title":"先改","when":0.39,"level":"must","what":" 身体偏了 ","how":"站直"},
            {"how":"补充","when":40,"level":"乱写"}]}"""), 4)
        assertTrue(report.canJudge)
        assertEquals("再稳一点", report.summary)
        assertEquals(listOf("稳"), report.good)
        assertEquals(emptyList<String>(), report.unsure)
        assertNull(report.reps)
        assertEquals(listOf("先改", "另一处", ""), report.fix.map { it.title })
        assertEquals("身体偏了", report.fix.first().what)
        assertEquals(2, report.fix.first().frame(4))
        assertNull(report.fix[1].seconds)
        assertNull(report.fix[2].frame(4))
        assertEquals(3, LookFix(seconds = .99).frame(4))
        assertNull(LookFix(seconds = 1.0).frame(4))
        assertNull(LookFix(seconds = .25).frame(0))
    }

    @Test fun `三十秒里后半段的意见也留着_配得上那一刻的画面`() {
        val fixes = (1..4).joinToString(",") { "{\"title\":\"第$it\",\"when\":${it * 9.875}}" }
        val report = readLookResult(json("{\"seen\":\"full\",\"same_move\":true,\"fix\":[$fixes]}"), MAX_FRAMES)
        assertEquals(listOf(9.875, 19.75, 29.625, null), report.fix.map { it.seconds }) // 第四条超出了这一段
        assertEquals(listOf(40, 79, 119, null), report.fix.map { it.frame(MAX_FRAMES) })
    }

    @Test fun `看不清或动作不对时不用夹带的判断_没问题时允许空建议`() {
        val contradictory = """"summary":"都对了","good":["没晃"],"fix":[{"title":"别晃"}]"""
        for (input in listOf("""{"seen":"no",$contradictory}""", """{"seen":"full","same_move":false,"other":"另一种",$contradictory}""", "{}")) {
            val r = readLookResult(json(input), 48)
            assertFalse(r.canJudge)
            assertTrue(r.good.isEmpty() && r.fix.isEmpty())
            assertTrue(if (r.sameMove) "看不清" in r.summary else "另一种" in r.summary)
        }
        val clean = readLookResult(json("""{"seen":"full","same_move":true,"summary":"两次都稳","fix":{},"reps":2}"""), 4)
        assertTrue(clean.canJudge)
        assertTrue(clean.fix.isEmpty())
        assertEquals(2, clean.reps)
        assertEquals("两次都稳", clean.summary)
    }

    @Test fun `没发完的回来仍算正在发_原编号再发_等候到完成或失败`() {
        assertSame(look, look.onForeground(start + 1))
        val stopped = look.failed("断线", true)
        assertEquals(look, stopped.copy(read = true).retry())
        val waiting = stopped.retry().withReply(reply("waiting"))
        assertTrue(waiting.polling)
        assertSame(waiting, waiting.onForeground(start + 9))
        val seeing = waiting.withReply(reply("looking"))
        assertEquals(LookState.LOOKING, seeing.state)
        assertEquals(seeing, seeing.withReply(json("""{"id":"different","state":"done"}""")))
        val finished = seeing.withReply(reply("done", ""","result":{"seen":"full","summary":"完成"}"""))
        assertEquals(LookState.DONE, finished.state)
        assertFalse(finished.read || finished.needsFrames || finished.polling)
        assertSame(finished, finished.withReply(reply("waiting")))
        assertSame(finished, finished.onForeground(start + LOOK_DAY_MS))
        // 不怪视频的失败，画面留着还能再发
        for (failed in listOf(seeing.withReply(reply("failed", ""","error":"额度用完"""")), seeing.withReply(reply("done")), seeing.onPollError(404, "机器上没有了"))) {
            assertEquals(LookState.FAILED, failed.state)
            assertTrue(failed.retryable && failed.needsFrames && failed.error.isNotBlank())
        }
        assertEquals("额度用完", seeing.withReply(reply("failed", ""","error":"额度用完"""")).error)
    }

    @Test fun `排队时断网仍接着等_重新连上清提示_只有找不到记录才停止`() {
        val queued = look.withReply(reply("waiting", ""","ahead":3"""))
        assertEquals(3, queued.ahead)
        val offline = queued.onPollError(0, "手机还没联网")
        assertTrue(offline.polling)
        assertEquals("手机还没联网", offline.error)
        val back = offline.withReply(reply("looking"))
        assertEquals("", back.error)
        assertEquals(0, back.ahead)
        assertEquals(LookState.FAILED, back.onPollError(404, "找不到这次分析").state)
    }

    @Test fun `在前台跨过二十四小时和隔天重开都过期`() {
        for (old in listOf(look, look.withReply(reply("waiting")), look.withReply(reply("looking")), look.failed("断线", true))) {
            val before = old.onForeground(start + LOOK_DAY_MS - 1)
            assertSame(old, before)
            val expired = old.onForeground(start + LOOK_DAY_MS)
            assertEquals(LookState.FAILED, expired.state)
            assertFalse(expired.retryable)
            assertTrue("24" in expired.error)
        }
    }

    @Test fun `今天页先说看完的_再说没看成的_最多两条_说过和隔天的不提`() {
        fun row(state: LookState, move: String, error: String = "", read: Boolean = false, sentAt: Long = start) =
            Look(UUID.randomUUID().toString(), look.date, "id-$move", move, sentAt, state = state, error = error, read = read)
        val failed = row(LookState.FAILED, "动作甲", "额度用完了")
        val done = row(LookState.DONE, "动作乙")
        val rows = listOf(row(LookState.LOOKING, "在看的"), failed, row(LookState.DONE, "看过的", read = true), row(LookState.FAILED, "说过的", read = true),
            row(LookState.FAILED, "昨天的", sentAt = start - LOOK_DAY_MS), done)
        assertEquals(listOf("AI 看完了你的动作乙", "动作甲那段没看成：额度用完了"), rows.news(start).map { it.news })
        assertEquals(listOf(done, done), listOf(failed, done, done, done).news(start))
        assertTrue(listOf(failed).news(start + LOOK_DAY_MS).isEmpty())
        assertTrue(row(LookState.DONE, "很久没点开").isNews(start + 9 * LOOK_DAY_MS))
        // 再发一次又没成，要再说一遍
        assertTrue(failed.copy(read = true).retry().failed("又断了", true).isNews(start))
    }

    @Test fun `一处理就崩的那段_第三次打开不再自动处理_好好停下的不算`() {
        val files = openUsers().store.also { savePictures(it, look) }.lookFiles
        repeat(5) { files.start(look.id); files.stop(look.id) }
        assertFalse(files.keepsCrashing(look.id))
        files.start(look.id)
        assertFalse(files.keepsCrashing(look.id))
        files.start(look.id)
        assertTrue(files.keepsCrashing(look.id))
        files.stop(look.id)
        assertFalse(files.keepsCrashing(look.id))
        files.remove(look.id)
        files.start(look.id) // 记录已经删掉，不能把目录建回来，也不能崩
        assertFalse(files.directory(look.id).exists())
    }

    /** 旧版用同一个忽略陌生字段的读取器，读计划、打卡、补剂时能跨过整段新内容。 */
    @Serializable
    private data class BeforeLooks(val kind: String, val version: Int, val plan: Plan, val marks: Set<String>,
        val sessions: List<Session>, val taken: Map<String, Set<String>>)

    @Test fun `新旧文字备份互读_只用过动作分析也会自动备份`() {
        val old = """{"kind":"gymlog-backup","plan":{"days":[]},"marks":["2031-03-03"],"taken":{"2031-03-03":["demo"]}}"""
        val original = parseBackup(old)
        assertTrue(original.looks.isEmpty())
        val updated = original.copy(looks = listOf(look))
        val text = updated.toBackupText()
        assertEquals(updated, parseBackup(text))
        assertEquals(updated, (parseImport(text, AppData()) as Imported.Backup).data)
        val back = AppJson.decodeFromString(BeforeLooks.serializer(), text)
        assertEquals(BeforeLooks(original.kind, original.version, original.plan, original.marks, original.sessions, original.taken), back)
        val onlyLook = AppData(looks = listOf(look))
        assertTrue(onlyLook.getsCopy())
        assertTrue(needsBackup(onlyLook, day(look.date), AppData().kept()))
        assertFalse(text.contains("content://") || text.contains("\"jpg\""))
    }

    private fun savePictures(store: Store, row: Look) {
        assertTrue(store.update { it.copy(looks = it.looks + row) })
        val files = store.lookFiles
        files.create(row.id, "content://sample/video", "示例说明")
        repeat(5) { files.frame(row.id, it).writeBytes(byteArrayOf(it.toByte())) }
        files.ready(row.id).createNewFile()
        files.oweDelete(row.id)
    }

    @Test fun `结论存好只留封面和最近一帧_重开也能收尾`() {
        val a = openUsers().store
        savePictures(a, look)
        val done = look.withReply(reply("done", ""","result":{"seen":"full","fix":[{"title":"改一处","when":0.72}]}"""))
        assertTrue(a.replaceLook(look, done))
        val reopened = openUsers().store
        reopened.lookFiles.reconcile(reopened.data.looks)
        assertEquals(setOf("frame-0.jpg", "frame-3.jpg"), reopened.lookFiles.directory(look.id).list()!!.toSet())
        assertEquals(listOf(look.id), reopened.lookFiles.owed())
        reopened.lookFiles.deleted(look.id)
        assertTrue(reopened.lookFiles.owed().isEmpty())
        val saved = reopened.data.looks.single()
        assertEquals(done, saved)
        assertTrue(reopened.replaceLook(saved, saved.copy(read = true)))
        assertTrue(openUsers().store.data.looks.single().read)
        assertTrue(reopened.removeLook(look.id))
        assertFalse(reopened.lookFiles.directory(look.id).exists())
    }

    @Test fun `清空和删用户只清自己的_共用同一段视频时另一人还能读`() {
        val users = openUsers()
        val a = users.store
        savePictures(a, look)
        users.add("测试乙", NewAvatar.Letter)
        val b = users.store
        savePictures(b, look)
        assertNotEquals(a.lookFiles.directory(look.id), b.lookFiles.directory(look.id))
        assertTrue(b.reset())
        assertFalse(b.lookFiles.directory(look.id).exists())
        assertTrue(LookFiles.stillUses(temp.root, "content://sample/video"))
        users.switchTo(1)
        assertSame(a, users.store)
        assertTrue(users.delete(1))
        assertFalse(a.lookFiles.directory(look.id).exists())
        assertFalse(LookFiles.stillUses(temp.root, "content://sample/video"))
        assertFalse(a.replaceLook(look, look.failed("迟到")))
        assertEquals(setOf("users", "users.json"), temp.root.list()!!.toSet())
        savePictures(b, look)
        users.add("测试丙", NewAvatar.Letter)
        assertTrue(users.switchTo(2))
        assertTrue(users.delete(2))
        assertFalse(File(temp.root, "users/2").exists())
    }

    @Test fun `恢复文字备份不会误用同编号的旧照片_存失败时保留原图`() {
        val store = openUsers().store
        savePictures(store, look)
        val block = File(temp.root, "gymlog.json.tmp")
        block.mkdir()
        assertFalse(store.reset())
        assertTrue(store.lookFiles.frame(look.id, 0).isFile)
        block.delete()
        val finished = look.withReply(reply("done", ""","result":{"seen":"full","summary":"文字还在"}"""))
        val interrupted = look.copy(id = UUID.randomUUID().toString())
        assertTrue(store.restore(store.data.copy(looks = listOf(finished, interrupted, look.copy(id = "../别的用户")))))
        assertEquals(listOf(finished.id, interrupted.id), store.data.looks.map { it.id })
        assertEquals("文字还在", store.data.looks.first().result?.summary)
        assertFalse(store.lookFiles.frame(look.id, 0).isFile)
        assertFalse(store.data.looks.last().needsFrames)
        assertFalse(isLookId("../别的用户"))
    }

    @Test fun `整包按实际字节数限量_超过8MB在连机器前就报错`() {
        val client = Coach.from("https://127.0.0.1:1", "sample", "00".repeat(32))!!
        val body = buildJsonObject { put("note", "字".repeat(MAX_LOOK_BODY_BYTES / 3 + 1)) }
        assertTrue(body.toString().length < MAX_LOOK_BODY_BYTES)
        assertEquals(413, assertThrows(CoachError::class.java) { client.post(body) }.status)
    }

    @Test fun `缺任一设置或伪装的地址都不开放入口`() {
        val pin = "ab".repeat(32)
        val url = "https://coach.invalid:8443"
        assertNotNull(Coach.from(url, "sample", pin.chunked(2).joinToString(":")))
        for (address in listOf("", "http://coach.invalid", "https://coach.invalid/else", "https://u@coach.invalid", "$url?q=1", "$url#f"))
            assertNull(Coach.from(address, "sample", pin))
        assertNull(Coach.from(url, "", pin))
        assertNull(Coach.from(url, "sample", ""))
        assertNull(Coach.from(url, "sample", "x".repeat(64)))
    }
}
