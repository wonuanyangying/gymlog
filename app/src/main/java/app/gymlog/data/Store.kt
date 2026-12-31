package app.gymlog.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.gymlog.BuildConfig
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDate

/**
 * 一个用户的数据，唯一的来源。每次改动都立刻写进手机，写完才算数。
 * folder 是自动备份放在哪个子文件夹。第一个用户没有子文件夹；用 app 以前练过的日子、自带的几种补剂只给第一个用户，新加的都不带。
 */
class Store(
    private val dir: File, private val firstPlan: () -> Plan = { Plan() }, val folder: String = "",
    private val secondPlan: () -> Plan = { Plan() }, private val fourthPlan: () -> Plan = { Plan() }, private val defaultPlan: () -> Plan,
) {
    private val file = File(dir, "gymlog.json")
    val lookFiles = LookFiles(dir)

    /** 数据文件读不出来时的提示。原文件会改名留着，不会被覆盖。必须先于 data 初始化。 */
    var loadProblem by mutableStateOf<String?>(null)
        private set

    var data by mutableStateOf(load())
        private set

    /** 没写进手机时的提示，多半是空间满了。 */
    var saveProblem by mutableStateOf<String?>(null)
        private set

    /** 用户已经删掉，不再往文件里写。 */
    internal var closed = false
        private set

    fun close() { closed = true; lookFiles.forgetUser() }

    /** 返回 false 表示没存上，数据保持原样。 */
    fun update(change: (AppData) -> AppData): Boolean {
        val next = change(data)
        if (next == data || closed) return true
        try {
            save(next)
        } catch (_: IOException) {
            saveProblem = "刚才的改动没存上，手机空间可能满了。清理一下再试。"
            return false
        }
        data = next
        return true
    }

    /** 用备份替换全部数据。旧版的备份也要换成新格式。 */
    fun restore(backup: AppData) = update { now ->
        // 计时和备份状态是这台手机自己的，不跟着备份走
        backup.upgraded().copy(looks = backup.looks.filter { isLookId(it.id) }.distinctBy { it.id }.map {
            if (it.needsFrames) it.failed("备份里只有文字。想再看一次，请重新发。") else it
        }, autoAdvice = now.autoAdvice, autoBackup = now.autoBackup, lastBackup = now.lastBackup, backupFailed = now.backupFailed, timer = now.timer, cardio = null)
    }.also { if (it) lookFiles.clear() }

    /** 备份里一共练过几天，按恢复以后的算。 */
    fun daysIn(backup: AppData): Int = backup.upgraded().totalDays()

    fun reset() = update { blank() }.also { if (it) lookFiles.clear() }

    fun removeLook(id: String) = update { d ->
        val gone = d.looks.find { it.id == id }
        val left = d.copy(looks = d.looks.filterNot { it.id == id })
        when {
            gone?.body != null -> left.recorded(d)
            // 不要的那份也算出过。不然马上又来提醒，开了自动的会立刻再出一份
            gone?.kind == LookKind.ADVICE -> left.copy(adviceSkipped = maxOf(d.adviceSkipped.orEmpty(), gone.date))
            else -> left
        }
    }
        .also { if (it) lookFiles.remove(id) }

    fun hasLook(look: Look) = !closed && data.looks.any { it === look }

    /** 等网络答复时用户可能已经清空、恢复或删了这条，只改当初发问的那一条。 */
    fun replaceLook(old: Look, next: Look): Boolean {
        if (!hasLook(old)) return false
        val twin = if (old.body == null) data.sameSheet(next) else null
        val kept = if (twin == null) next else next.copy(body = next.body!!.keeping(twin.body!!))
        return update { d ->
            val changed = d.copy(looks = d.looks.mapNotNull { if (it === old) kept else it.takeIf { it !== twin } })
            if (kept.body != old.body) changed.recorded(d, old.body, kept) else changed
        }.also { if (it && twin != null) lookFiles.remove(twin.id) }
    }

    private fun blank() = AppData(plan = defaultPlan(), builtInPlan = BUILT_IN_PLAN, supplements = if (folder.isEmpty()) FIRST_SUPPLEMENTS else emptyList())

    fun dismissProblem() { loadProblem = null; saveProblem = null }

    private fun load(): AppData {
        if (!file.exists()) return blank().let { if (folder.isEmpty()) it.copy(marks = EARLIER_DAYS) else it }
        return try {
            parseBackup(file.readText()).upgraded()
        } catch (e: IllegalArgumentException) {
            val kept = File(dir, "gymlog-broken-${System.currentTimeMillis()}.json")
            file.renameTo(kept)
            loadProblem = "之前的记录读不出来了，原文件已经留着没删。如果有备份，可以在“我的”里点“恢复备份”。"
            blank()
        }
    }

    /** 旧版的数据一版一版往上换，每一版只换一次。 */
    private fun AppData.upgraded(): AppData {
        if (builtInPlan >= BUILT_IN_PLAN) return this
        val second = if (builtInPlan < 2) fromFirst() else this
        // 新计划是给第一个用户定的，后来加的用户留着自己那份
        return (if (folder.isEmpty()) second.fromSecond().fromThird().fromFourth() else second).copy(builtInPlan = BUILT_IN_PLAN)
    }

    /** 第一版：以前练过的日子标到日历上，“上肢 A”换成按胸背腿分的计划。 */
    private fun AppData.fromFirst(): AppData {
        val first = firstPlan()
        val new = secondPlan()
        val marked = copy(
            // 旧版只记了以前练过几天，说的就是这几天，标上以后不能再加一遍
            marks = marks + EARLIER_DAYS, priorDays = (priorDays - EARLIER_DAYS.size).coerceAtLeast(0),
            sessions = sessions.map { it.readable(new) },
        )
        // 自己改过或导入过的计划不动内容，只把看不懂的标题换掉。手里还留着另一份计划的也不动，不然那一份就没了
        val hasOther = previousPlan?.let { it.days != plan.days } == true
        if (plan.days != first.days || hasOther) return marked.copy(plan = plan.readable(), previousPlan = previousPlan?.readable())
        return marked.copy(plan = new.inPlaceOf(plan, first), previousPlan = mergeIncrements().plan.readable())
    }

    /** 第二版：健身房没有腿举机、有跑步机。换成 2026-12-28 定的计划，胸、背、腿都一周两次，周三练杠铃深蹲。 */
    private fun AppData.fromSecond(): AppData {
        val second = secondPlan()
        val new = defaultPlan()
        // 手里留着的上一份要是自带的第一版，换掉不可惜；是自己的计划、或者在第一版上改过，就不能冲掉
        val kept = previousPlan?.takeIf { it.days != plan.days && it.moves() != firstPlan().moves() }
        if (plan.days != second.days || kept != null) return this
        val weighted = new.days.flatMap { it.exercises }.filter { it.weight.isNotEmpty() }
        return copy(
            plan = new.inPlaceOf(plan, second).copy(startOver = weighted.associate { it.id to new.cycleStart.orEmpty() }),
            previousPlan = mergeIncrements().plan, beforeEdit = null, editedOn = null,
        ).dropUntouched(LocalDate.now())
    }

    /** 第三版：热身第一步加上滚泡沫轴。别的一样，所以拿第四版去掉这一步来认。 */
    private fun AppData.fromThird(): AppData {
        val new = fourthPlan()
        val before = new.days.map { d -> d.copy(warmUp = d.warmUp.filterNot { it.id.startsWith("foam-roll-") }) }
        return if (plan.days == before) copy(plan = plan.copy(days = new.days)) else this
    }

    /**
     * 第四版：热身换成用健身房现成器械的。动作改没改过都换，只要那天的热身和第四版自带的一字不差；自己改过热身的，和更早的版本里改过计划的，都不动。
     * 今天改计划以前的那份也一起换，不然一点“撤销今天的修改”，旧热身又回来了。
     */
    private fun AppData.fromFourth(): AppData {
        val new = defaultPlan()
        val swaps = fourthPlan().days.associate { it.warmUp to new.dayOn(it.weekday)?.warmUp.orEmpty() }
        fun Plan.rewarmed() = copy(days = days.map { it.copy(warmUp = swaps[it.warmUp] ?: it.warmUp) })
        return copy(plan = plan.rewarmed(), beforeEdit = beforeEdit?.rewarmed())
    }

    /** 动作没动、只改过名字、开始日期或周数的，这几项要留着。 */
    private fun Plan.inPlaceOf(mine: Plan, builtIn: Plan) =
        copy(planName = if (mine.planName == builtIn.planName) planName else mine.planName, cycleStart = mine.cycleStart, cycleWeeks = mine.cycleWeeks)

    /** 除了标题和单独改过的加重幅度，每天练什么。 */
    private fun Plan.moves() = days.map { d -> d.weekday to d.exercises.map { it.copy(increment = null) } }

    /** 把“上肢 A”这种看不出练哪里的名字换掉，动作不变。 */
    private fun Plan.readable() = copy(
        planName = if (planName == OLD_NAME) "原来的一周四练" else planName,
        days = days.map { if (it.title in OLD_TITLES) it.copy(title = it.parts().asTitle()) else it },
    )

    private fun Session.readable(new: Plan): Session {
        if (title !in OLD_TITLES) return this
        // 动作和新计划那天一样的，用同一个名字，免得一次训练有两种叫法
        val same = new.days.find { d -> d.id == dayId && items.all { i -> d.exercises.any { it.id == i.exerciseId } } }
        return copy(title = same?.title ?: partsOf(items.map { it.exerciseId to it.sets.size }).asTitle())
    }

    private fun save(value: AppData) = file.writeSafely(value.toBackupText().toByteArray())

    companion object {
        /** 用这个 app 之前就练过的日子，可以在日历上改。写在 local.properties 里，不进仓库，见 app/build.gradle.kts。 */
        val EARLIER_DAYS = BuildConfig.EARLIER_DAYS.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

        /** 旧数据要换一次格式或内置计划时加 1，在 upgraded() 里写怎么换。 */
        const val BUILT_IN_PLAN = 5
        private const val OLD_NAME = "上下肢交替四练"
        private val OLD_TITLES = setOf("上肢 A", "下肢 A", "上肢 B", "下肢 B")

        /** 只读一份数据，不改文件。给后台提醒用：刚加的用户还没有文件，当作空的；读不出来就返回 null，留给用户打开 app 时再提示。 */
        fun peek(dir: File): AppData? = File(dir, "gymlog.json").let { file -> if (file.exists()) runCatching { parseBackup(file.readText()) }.getOrNull() else AppData() }

        fun open(context: Context, dir: File, folder: String): Store {
            fun plan(name: String) = context.assets.open(name).bufferedReader().use { AppJson.decodeFromString(Plan.serializer(), it.readText()) }
            return Store(dir, { plan("plan_v1.json") }, folder, { plan("plan_v2.json") }, { plan("plan_v4.json") }) { plan("default_plan.json") }.also { store ->
                store.lookFiles.onRelease = { uri ->
                    if (!LookFiles.stillUses(context.filesDir, uri)) runCatching {
                        context.contentResolver.releasePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
            }
        }
    }
}

/** 先写临时文件再替换，中途断电也不会留下半份数据。 */
internal fun File.writeSafely(bytes: ByteArray) {
    val temp = File(parentFile, "$name.tmp")
    FileOutputStream(temp).use {
        it.write(bytes)
        it.fd.sync()
    }
    Files.move(temp.toPath(), toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}

// ---------- 打卡操作 ----------

/** [live] 是今天正在练，不是补以前的：忘了点开始的，第一个勾会顺手开始计时。 */
fun Store.editSets(
    date: LocalDate, day: PlanDay, exerciseId: String, now: Long = System.currentTimeMillis(), live: Boolean = false, change: (ExerciseLog) -> ExerciseLog,
) = update { d ->
    val key = date.toString()
    val session = d.sessionFor(date, day)
    val items = session.items.map { if (it.exerciseId == exerciseId) change(it) else it }
    d.withSession(session.copy(items = items)).copy(
        // 正在计时的时候去补以前的记录，不能算进这次锻炼
        timer = d.timer?.let { if (it.date == key) it.copy(lastTickAt = now) else it },
        cardio = d.cardio?.let { c ->
            when {
                c.date != key || c.exerciseId != exerciseId -> c
                // “时间到”还挂着时撤勾，这段已经走完了，别在收提示或点停止时又勾回来。
                live && c.leftAt(now) <= 0 && items.indices.any { session.items[it].isDone && !items[it].isDone } -> null
                else -> c.copy(log = change(c.log).copy(sets = c.log.sets))
            }
        },
    ).let { if (live) it.timedByTicks(d, date, now) else it }
}

/** 改某一天的训练记录本身：热身、临时加减动作等。 */
fun Store.editSession(date: LocalDate, day: PlanDay, change: (Session) -> Session) = update { d -> d.withSession(change(d.sessionFor(date, day))) }

/** 只在这一天加几个动作，不改计划。已经有的不重复加；刚去掉的计划动作加回来就是恢复原样。 */
fun Store.addForDay(date: LocalDate, day: PlanDay, added: List<Exercise>) = editSession(date, day) { s ->
    val have = data.effectiveDay(date, day).exercises.map { it.id }.toSet()
    val (back, new) = added.distinctBy { it.id }.filter { it.id !in have }.partition { it.id in s.hidden }
    s.copy(extra = s.extra + new, hidden = s.hidden - back.map { it.id }.toSet())
}

/** 临时加的动作后来又写进了计划，就只算计划里的，不然去掉或换掉一次还剩一个。 */
private fun Session.withoutPlanned(day: PlanDay) = copy(extra = extra.filterNot { e -> e.id !in swaps && day.exercises.any { it.id == e.id } })

/** 只在这一天去掉一个动作。已经打过勾的记录会留在历史里。 */
fun Store.removeForDay(date: LocalDate, day: PlanDay, exerciseId: String) = editSession(date, day) { saved ->
    val s = saved.withoutPlanned(day)
    val origin = s.swaps.entries.find { it.value.id == exerciseId }?.key
    s.copy(
        items = s.items.filter { it.exerciseId != exerciseId || it.doneCount > 0 }, extra = s.extra.filter { it.id != exerciseId },
        swaps = s.swaps - listOfNotNull(origin).toSet(), hidden = if (s.extra.any { it.id == exerciseId }) s.hidden else s.hidden + (origin ?: exerciseId),
    )
}

/** 只在这一天把一个动作换成另一个，位置不变。换回计划里原来的那个，就等于没改过。 */
fun Store.swapForDay(date: LocalDate, day: PlanDay, exerciseId: String, other: Exercise) = editSession(date, day) { saved ->
    val s = saved.withoutPlanned(day)
    if (data.effectiveDay(date, day).exercises.any { it.id == other.id }) return@editSession s
    val items = s.items.filter { it.exerciseId != exerciseId || it.doneCount > 0 }
    if (s.extra.any { it.id == exerciseId }) return@editSession s.copy(items = items, extra = s.extra.map { if (it.id == exerciseId) other else it })
    val original = s.swaps.entries.find { it.value.id == exerciseId }?.key ?: exerciseId
    s.copy(items = items, swaps = if (other.id == original) s.swaps - original else s.swaps + (original to other))
}

/** 这天说了不做的动作，又想做了。 */
fun Store.putBackForDay(date: LocalDate, day: PlanDay, exerciseId: String) = editSession(date, day) { it.copy(hidden = it.hidden - exerciseId) }

/** 这天临时加的、去掉的、换掉的都写进计划，以后每周这天都这样。打过的勾不动。 */
fun Store.keepForPlan(date: LocalDate, day: PlanDay, edit: ((Plan) -> Plan) -> Unit) {
    val logs = data.sessionFor(date, day).items.map { data.shownLog(date, it) }
    // 加的、换进来的有氧带上今天填的时间、坡度、速度。计划里本来就有的不动，要改点卡片里的“以后的周几都这样”
    val moves = data.effectiveDay(date, day).exercises.map { e ->
        if (!e.isCardio || day.exercises.any { it.id == e.id }) e else logs.find { it.exerciseId == e.id }?.let(e::pacedLike) ?: e
    }
    edit { p -> p.editDay(day.weekday) { it.copy(exercises = moves) } }
    data.plan.dayOn(day.weekday)?.let { now -> editSession(date, now) { it.copy(extra = emptyList(), hidden = emptySet(), swaps = emptyMap()) } }
}

/** 撤掉这一天的临时改动，回到计划。 */
fun Store.resetDay(date: LocalDate, day: PlanDay) = update { d ->
    d.withSession(d.sessionFor(date, day).copy(extra = emptyList(), hidden = emptySet(), swaps = emptyMap())).dropUntouched(date).fillIn(date, day)
}

/** 编辑计划：每次改动立刻保存；今天改过的动作，还没打勾就按新计划重新生成。 */
fun Store.editPlan(today: LocalDate, change: (Plan) -> Plan) = update { d ->
    val next = d.copy(plan = change(d.plan)).followToday(d, today)
    if (next.plan == d.plan) return@update d
    // 今天提前改好的重量、加的组，只有这个动作排出来的组真变了才清掉；只改休息、加重这些的不动
    val now = next.dayFor(today)?.exercises.orEmpty().associateBy { it.id }
    val changed = d.dayFor(today)?.exercises.orEmpty().filter { e -> now[e.id]?.let { next.freshLog(it, today) } != d.freshLog(e, today) }
    val kept = changed.fold(next) { acc, e -> acc.dropUntouched(today, e.id) }
    kept.dayFor(today)?.let { kept.fillIn(today, it) } ?: kept
}

/** 对调日子以后，今天练着的内容挪到了别的训练日名下：今天的记录、今天选的内容都跟过去，不然胸会改叫成背。 */
private fun AppData.followToday(before: AppData, today: LocalDate): AppData {
    val key = today.toString()
    val current = before.dayFor(today)
    if (current == null || (key !in before.dayChoices && !before.hasRecord(today))) return this
    val moved = before.plan.days.filter { old -> plan.days.none { it.id == old.id && it.exercises == old.exercises } }
        .mapNotNull { old -> plan.days.find { it.exercises == old.exercises && it.title == old.title }?.let { old.id to it.id } }.toMap()
    val to = moved[current.id] ?: return this
    return copy(dayChoices = dayChoices + (key to to), sessions = sessions.map { if (it.date == key) it.copy(dayId = moved[it.dayId] ?: it.dayId) else it })
}

/** 撤销最近那天对计划的修改。 */
fun Store.undoEdit(today: LocalDate): Boolean = data.beforeEdit?.let { old -> editPlan(today) { old } && update { it.copy(beforeEdit = null, editedOn = null) } } ?: false

/** 换成另一份计划。[back] 是点“换回”，两份总是互换；不然内容一样就当重复导入了同一份。 */
fun Store.usePlan(plan: Plan, today: LocalDate, back: Boolean = false) = update { d ->
    val old = d.mergeIncrements()
    val next = d.copy(
        // AI 没写开始日期就接着原来的
        plan = plan.copy(
            cycleStart = plan.cycleStart ?: old.plan.cycleStart,
            // 在现在的计划上调出来的新计划，还没练过的动作照样按计划的起步重量
            startOver = if (back) plan.startOver else old.plan.startOver.filterKeys { id -> plan.days.any { d -> d.exercises.any { it.id == id } } },
        ),
        // 重复导入同一份计划时，真正的上一个计划不能被冲掉
        previousPlan = if (!back && plan.days == old.plan.days) d.previousPlan else old.plan, beforeEdit = null, editedOn = null,
        dayChoices = d.dayChoices - today.toString(),
        // 新计划写明了加重幅度，以前单独改的就不再盖过它
        increments = old.increments - plan.days.flatMap { it.exercises }.filter { it.increment != null }.map { it.id }.toSet(),
    ).dropUntouched(today)
    // AI 多半照抄旧的开始日期；周期已经练完的，从这周重新算
    if (next.cycleFinished(today)) next.copy(plan = next.plan.copy(cycleStart = today.monday().toString())) else next
}

/** 这一周减不减量。组数没变的话，今天预先改好的重量不用动。 */
fun Store.setLight(date: LocalDate, day: PlanDay, light: Boolean) = update { d ->
    val week = date.monday().toString()
    val next = d.copy(lightWeeks = d.lightWeeks + (week to light))
    if ((d.lightWeeks[week] ?: false) == light) next else next.dropUntouched(date).fillIn(date, day)
}

/** 热身打勾。[live] 和 [editSets] 里的一样。 */
fun Store.setWarmUp(date: LocalDate, day: PlanDay, done: Set<String>, now: Long = System.currentTimeMillis(), live: Boolean = false) = update { d ->
    d.withSession(d.sessionFor(date, day).copy(warmUpDone = done)).let { if (live) it.timedByTicks(d, date, now) else it }
}

fun ExerciseLog.toggle(index: Int) =
    copy(skipped = false, sets = sets.mapIndexed { i, s -> if (i == index) s.copy(done = !s.done) else s })

fun ExerciseLog.setAll(done: Boolean) = copy(skipped = false, sets = sets.map { it.copy(done = done) })

/** 改某一组的重量；alsoLater 时，后面还没打勾的组跟着改。次数不受影响。 */
fun ExerciseLog.withWeight(index: Int, weight: Double?, alsoLater: Boolean) = editFrom(index, alsoLater) { _, s -> s.copy(weight = weight) }

fun ExerciseLog.withReps(index: Int, reps: Int, alsoLater: Boolean) = editFrom(index, alsoLater) { _, s -> s.copy(reps = reps) }

/** 输入框清空时用：每组各自还原成打开面板时的数，不留下删到一半的数。 */
fun ExerciseLog.restoreWeight(index: Int, was: List<SetLog>, alsoLater: Boolean) =
    editFrom(index, alsoLater) { i, s -> s.copy(weight = (was.getOrNull(i) ?: was.last()).weight) }

fun ExerciseLog.restoreReps(index: Int, was: List<SetLog>, alsoLater: Boolean) =
    editFrom(index, alsoLater) { i, s -> s.copy(reps = (was.getOrNull(i) ?: was.last()).reps) }

private fun ExerciseLog.editFrom(index: Int, alsoLater: Boolean, change: (Int, SetLog) -> SetLog) =
    copy(sets = sets.mapIndexed { i, s -> if (i == index || (alsoLater && i > index && !s.done)) change(i, s) else s })

/** 后面还没打勾的组，重量和次数都跟第 index 组一样。 */
fun ExerciseLog.alignLater(index: Int) = copy(sets = sets.mapIndexed { i, s -> if (i > index && !s.done) sets[index].copy(done = false) else s })

/** 后面还没打勾的组，还原成打开面板时的数。 */
fun ExerciseLog.restoreLater(index: Int, was: List<SetLog>) = copy(sets = sets.mapIndexed { i, s -> if (i > index && !s.done) (was.getOrNull(i) ?: was.last()).copy(done = false) else s })

fun ExerciseLog.withProgression(p: Progression) =
    copy(sets = sets.mapIndexed { i, s -> if (s.done) s else s.copy(weight = p.weights.getOrElse(i) { p.weights.last() }, reps = p.reps) })

fun ExerciseLog.addSet() = copy(sets = sets + sets.last().copy(done = false))

/** 只做了一两组就不做了：没打勾的去掉，算做完。 */
fun ExerciseLog.dropUndone() = copy(sets = sets.filter { it.done })

fun ExerciseLog.removeLastSet() = if (sets.size > 1) copy(sets = sets.dropLast(1)) else this
