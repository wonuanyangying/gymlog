package app.gymlog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.gymlog.data.*
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val WARM_UP = "warm-up"
/** 都做得差不多了，该看小结。 */
private const val END = "end"

@Composable
fun TodayScreen(
    store: Store, today: LocalDate, padding: PaddingValues, nav: Nav, rest: RestClock, who: String?, editBody: (Body) -> Unit,
) {
    DayList(
        store, today, nav, rest,
        // 列表止于计时条上沿，改重量的面板和键盘才不会互相挡住
        Modifier.padding(padding).consumeWindowInsets(padding).imePadding(),
        restHint = "没练不算断。想练的话，点下面的按钮，挑一天的内容今天练。",
    ) { day, session ->
        val data = store.data
        val work = LocalCoach.current
        val due = work != null && remember(data, today) { data.asksAdvice(today) }
        // 和表头放在一项里：休息日也要有，自动滚动数的行数也不用变
        Column(Modifier.steadyAfter(due), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (work != null) data.looks.news(System.currentTimeMillis()).forEach { look ->
                Notice(data.newsText(look), trailing = { PageButton("去看") { nav.open(if (look.state == LookState.DONE) look.page else look.listPage) } }) {
                    Link("知道了") { store.replaceLook(look, look.copy(read = true)) }
                }
            }
            remember(data, today) { data.reportNotice(today) }?.let { notice ->
                Notice(notice.noticeTitle, trailing = { PageButton("去看") { nav.open(Page.Report(notice.month == null, YearMonth.from(today).minusMonths(1))) } }) {
                    Link("不看了") { store.update { it.seenReport(notice, today) } }
                }
            }
            if (work != null && due) AdviceNotice(store, today, work)
            Head(store.data, today, day, session, who, { nav.tab = Nav.ME }, editBody) { nav.calendar = true }
            SupplementCard(store, today) { nav.open(Page.Supplements(store.data.supplements.isEmpty())) }
        }
    }
    val shut = { nav.calendar = false; nav.picking = false }
    // 从日历点进某一天再返回时，面板不该又自己弹出来
    DisposableEffect(nav) { onDispose(shut) }
    if (nav.calendar) CalendarSheet(store, today, nav, pick = nav.picking && store.data.dayFor(today) == null, onDismiss = shut)
}

internal fun Store.chooseDay(date: LocalDate, id: String) = update { it.copy(dayChoices = it.dayChoices + (date.toString() to id)) }

/** 打勾确实开了表才说一声，继续打勾时不用再提醒。 */
internal fun Store.ticking(say: (String) -> Unit, change: () -> Unit) {
    val idle = data.timer == null
    change()
    if (idle && data.timer != null) say("已经自动开始计时")
}

/** 休息日误选了训练内容时，能换回休息；这天已经记过组数就不行了，返回 null。 */
internal fun Store.backToRest(date: LocalDate): (() -> Unit)? {
    val key = date.toString()
    if (key !in data.dayChoices || data.plan.days.any { it.weekday == date.weekdayIndex() } || data.hasRecord(date)) return null
    return { update { it.copy(dayChoices = it.dayChoices - key) } }
}

/** 换过这天练什么以后，能换回去的内容：这天记过组数的那份优先，其次是计划里的安排，都没有就是休息。没得换返回 null。 */
internal fun Store.backToPlan(date: LocalDate): Pair<String, () -> Unit>? {
    val key = date.toString()
    val chosen = data.dayChoices[key] ?: return null
    val back = data.plan.days.find { d -> d.id != chosen && data.sessions.any { it.date == key && it.dayId == d.id && it.hasDone } }
        ?: data.plan.days.find { it.weekday == date.weekdayIndex() }
        ?: return backToRest(date)?.let { "还是休息" to it }
    return if (back.id == chosen) null else "换回${back.name}" to { chooseDay(date, back.id) }
}

/**
 * 某一天的打卡内容，今天和补打卡共用。
 * rest 只有今天才传；不传就是补以前的记录，不出提醒、不展开热身、不倒计时。
 */
@Composable
fun DayList(
    store: Store, date: LocalDate, nav: Nav, rest: RestClock?, modifier: Modifier, restHint: String,
    head: @Composable (PlanDay?, Session?) -> Unit,
) {
    val data = store.data
    val live = rest != null
    val word = if (live) "今天" else "这天"
    // day 是计划里的原样，存数据时用；shown 加上了临时改动，显示时用
    // 以前那天的热身照刚打开时的列：里面有些是按勾列出来的，跟着勾变的话，点掉一个那一行就没了，点不回来
    val day = if (live) data.dayFor(date) else data.pastDayFor(date)?.let { past ->
        val steps = rememberSaveable(date.toString(), past.id) { ArrayList(past.warmUp.map { it.id }) }
        past.copy(warmUp = steps.map { data.warmUpMove(it, past) })
    }
    val shown = day?.let { data.effectiveDay(date, it) }
    val session = day?.let { data.sessionFor(date, it) }
    val items = session?.items.orEmpty()
    val planned = shown?.exercises.orEmpty().associateBy { it.id }

    val left = items.leftText(planned.keys)
    val warmUpPending = live && day != null && session != null && !session.hasDone && day.warmUp.any { it.id !in session.warmUpDone }
    val upNext = if (warmUpPending) WARM_UP else items.upNext(planned.keys)
    // 用户点开的动作，空字符串表示都收起；没点过、或者那个动作已经不在了，就自动展开接下来要做的
    var opened by rememberSaveable(date.toString(), day?.id) { mutableStateOf<String?>(null) }
    val expanded = opened?.takeIf { id -> id == "" || id == WARM_UP || items.any { it.exerciseId == id } } ?: upNext

    val missed = if (live) data.missed(date) else null
    val traded = if (live) data.traded(date) else null
    val askCheckIn = live && day != null && data.shouldAskCheckIn(date)
    val cycleOver = live && day != null && data.cycleFinished(date)
    // 小结：动作都过了一遍，或者没做完就点了停止；补以前的记录时，练过就一直有
    val summed = session?.hasDone == true && (upNext == null || !live || (data.timer == null && date.toString() in data.durations))

    val context = LocalContext.current

    // 等勾画完再收起来，不然看不到打上了
    val scope = rememberCoroutineScope()
    fun foldLater(id: String) = scope.launch { delay(DONE_MS.toLong()); if (opened == id) opened = null }

    val list = rememberLazyListState()
    /** 动作列表里第 index 个，在整页里是第几行。 */
    fun row(index: Int) = 1 + listOf(missed != null, traded != null, askCheckIn, cycleOver, day?.warmUp?.isNotEmpty() == true).count { it } + index

    // 热身做完、或做完一个动作后，自动滚到接下来要做的；都做过了就滚到小结。
    // 只在自动展开时滚：用户自己点开了哪个，就停在那里。从别的页面返回时也不再滚
    val started = session != null && (session.hasDone || session.warmUpDone.isNotEmpty())
    val goal = if (live && started && opened == null) upNext ?: END else null
    var scrolledTo by rememberSaveable(date.toString(), day?.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(goal) {
        val moved = goal != scrolledTo
        scrolledTo = goal
        // 剩下快走没做时，从快走开始露，小结就在它下面
        val index = if (goal == END) items.indexOfFirst { it.isCardio && !it.isDone && !it.skipped }.takeIf { it >= 0 } ?: items.size else items.indexOfFirst { it.exerciseId == goal }
        if (moved && goal != null && index >= 0) list.animateScrollToItem(row(index))
    }
    // 没做完就点了停止，也滑到小结，看得到今天练了多少
    var hadSummary by rememberSaveable(date.toString(), day?.id) { mutableStateOf(summed) }
    LaunchedEffect(summed) {
        if (live && summed && !hadSummary && goal != END) list.animateScrollToItem(row(items.size))
        hadSummary = summed
    }
    // 换完动作回来，展开新换的那个，看得到换成了什么
    LaunchedEffect(nav.swapped) { nav.swapped?.let { opened = it; nav.swapped = null } }
    // 自己点开的动作要看得全：上面那张一收，它会被带出屏幕；底下冒出休息倒计时，又会挡住下一组
    val at = items.indexOfFirst { it.exerciseId == opened }
    val resting = " 歇着"
    val state = "$opened ${items.getOrNull(at)?.doneCount}" + if (rest?.endsAt != null) resting else ""
    var shownFor by rememberSaveable(date.toString(), day?.id) { mutableStateOf(state) }
    LaunchedEffect(state) {
        // 从说明页回来时没变过，停在原来的地方；倒计时收起来地方更大了，也不用挪
        val same = shownFor.removeSuffix(resting) == state
        shownFor = state
        if (at < 0 || same) return@LaunchedEffect
        repeat(2) { withFrameNanos {} }
        list.reveal(row(at))
    }

    LazyColumn(
        modifier, state = list,
        contentPadding = PaddingValues(start = Margin, end = Margin, top = 6.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { head(shown, session) }
        if (missed != null) item {
            val text = "已经 ${missed.days} 天没锻炼了，上次是 ${missed.last.monthDay()}。今天练一点也算。"
            // 漏了哪天，最常见的就是第二天补上
            if (missed.plan.id == day?.id) Notice(text) else Notice(text) {
                PageButton("补练${if (missed.on == date.minusDays(1)) "昨天" else missed.on.weekdayName()}的${missed.plan.name}") { store.chooseDay(date, missed.plan.id) }
            }
        }
        if (day == null || session == null) {
            item { Hint(if (data.plan.days.isEmpty()) "计划还是空的，去“计划”里加几天训练。" else restHint, Modifier.padding(8.dp)) }
            return@LazyColumn
        }
        if (traded != null) item {
            Notice("今天的${day.name}，${traded.done.weekdayName()}已经练过了。${WEEKDAY_NAMES[traded.instead.weekday]}那份${traded.instead.name}还没练。") {
                PageButton("今天练${traded.instead.name}") { store.chooseDay(date, traded.instead.id) }
            }
        }
        if (askCheckIn) item {
            Notice("第 5 周了。最近累不累，力量有没有往下掉？") {
                PageButton("照常练") { store.setLight(date, day, false) }
                PageButton("有点累，减到 2 组") { store.setLight(date, day, true) }
            }
        }
        if (cycleOver) item {
            Notice("${data.plan.cycleWeeks} 周练完了。可以让 AI 换两三个动作，其余保留。") { PageButton("去改计划") { nav.tab = Nav.PLAN } }
        }
        if (day.warmUp.isNotEmpty()) item {
            WarmUpBlock(
                day.warmUp, session.warmUpDone, expanded == WARM_UP, nav::detail,
                onExpand = { opened = if (expanded == WARM_UP) "" else WARM_UP },
            ) { done ->
                store.ticking(context::toast) { store.setWarmUp(date, day, done, live = live) }
                opened = WARM_UP
                if (day.warmUp.all { it.id in done }) foldLater(WARM_UP)
            }
        }
        items(items, key = { it.exerciseId }) { saved ->
            val log = data.shownLog(date, saved)
            val id = log.exerciseId
            ExerciseBlock(
                log, planned[id], data, date, expanded = id == expanded, onExpand = { opened = if (expanded == id) "" else id },
                MoveActions(
                    word, onDetail = { nav.detail(id) },
                    onNew = { isNew -> store.update { it.copy(newFlags = it.newFlags + (id to isNew)).dropUntouched(date, id).fillIn(date, day) } },
                    onSwap = {
                        opened = null
                        nav.open(Page.Pick("把${log.name}换成", planned.keys, single = true, part = Catalog.partOf(id)) { picked -> store.swapForDay(date, day, id, picked.first()); nav.swapped = picked.first().id })
                    },
                    onRemove = { opened = null; store.removeForDay(date, day, id) },
                    cardio = CardioActions(
                        start = rest?.let { { it.stop(); store.update { d -> d.startCardio(date, day, id, System.currentTimeMillis()) } } },
                        end = { store.update { it.checkCardio(System.currentTimeMillis()) } },
                        always = store.keepPace(date, day, log).takeIf { live },
                    ),
                ) { change ->
                    fun now() = store.data.sessionFor(date, day).items.find { it.exerciseId == id }
                    val before = now() ?: return@MoveActions
                    store.ticking(context::toast) { store.editSets(date, day, id, live = live, change = change) }
                    // 已经去掉的动作，勾全取消后就不在列表里了
                    val after = now()
                    // 走着有氧时补勾前面漏的，不能让休息把有氧的倒数顶掉；有氧暂停着就照常歇
                    rest?.follow(before, after, planned[id]?.rest.takeIf { data.restTimer && data.cardio?.endsAt == null })
                    // 刚做完或刚跳过就收起，自动展开下一个；改已经做完的动作时不收起
                    val closed = after == null || (after.isDone && !before.isDone) || (after.skipped && !before.skipped)
                    if (!log.isCardio) { opened = id; if (closed) foldLater(id) }
                },
            )
        }
        if (summed) item {
            var timing by remember { mutableStateOf(false) }
            DaySummaryCard(data, date, if (live) "今天" else date.monthDay(), left, onTime = { timing = true }) { nav.open(Page.Worked(date)) }
            if (timing) if (live) TodayMinutesSheet(store, date) { timing = false } else PastMinutesSheet(store, date) { timing = false }
        }
        item {
            AdjustCard(
                word, isEmpty = items.isEmpty(), day, session.takeIf { live || !it.hasDone }, onPutBack = { store.putBackForDay(date, day, it) },
                onAdd = { nav.open(Page.Pick("${word}加什么动作", planned.keys, single = false) { store.addBackOrNew(date, day, it) }) },
                onReset = { opened = null; store.resetDay(date, day) }, onKeep = { store.keepForPlan(date, day) { store.editPlanIn(date, it) } }.takeIf { live && data.plan.days.any { it.id == day.id } },
                light = data.lightWeeks[date.monday().toString()].takeIf { live }, onLight = { store.setLight(date, day, it) },
            )
        }
    }
}

/** 把第 index 行露全，本来就看得全的不动。太高放不下时，先保证看得到开头。 */
private suspend fun LazyListState.reveal(index: Int) {
    val item = layoutInfo.visibleItemsInfo.find { it.index == index } ?: return animateScrollToItem(index)
    val hidden = item.offset + item.size - (layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding)
    if (item.offset < 0) animateScrollToItem(index) else if (hidden > 0) animateScrollBy(minOf(hidden, item.offset).toFloat())
}

/** 先把刚去掉的计划内动作放回原位，剩下的才算新加；否则同一个动作会出现两次。 */
private fun Store.addBackOrNew(date: LocalDate, day: PlanDay, picked: List<Exercise>) {
    val ids = picked.map { it.id }.toSet()
    editSession(date, day) { it.copy(hidden = it.hidden - ids) }
    addForDay(date, day, picked)
}

/** 把有氧今天填的时间、坡度、速度写进计划，以后每周这天都这样；写完返回一句话，说改成了什么。计划里没有它、或者已经一样了，返回 null。 */
internal fun Store.keepPace(date: LocalDate, day: PlanDay, log: ExerciseLog): Pair<String, () -> String>? {
    val e = data.plan.dayOn(day.weekday)?.exercises?.find { it.id == log.exerciseId && it.isCardio } ?: return null
    val new = e.pacedLike(log)
    if (new == e.copy(minutes = e.minutes ?: 10, incline = e.startIncline, speed = e.startSpeed)) return null
    val which = "以后的${WEEKDAY_NAMES[day.weekday]}"
    return "${which}都这样" to {
        editPlanIn(date) { p -> p.editDay(day.weekday) { d -> d.edit(e.id) { new } } }
        "${which}都是 ${new.fullText()}。“计划”里能撤销"
    }
}

/** 打勾一组开始歇；动作做完、跳过或取消打勾就不用歇了。最后一组后面要换器械，不催。 */
private fun RestClock.follow(before: ExerciseLog, after: ExerciseLog?, seconds: Int?) {
    if (after == null) return stop()
    val ended = (after.isDone && !before.isDone) || (after.skipped && !before.skipped)
    if (ended || after.doneCount < before.doneCount) stop()
    else if (after.doneCount > before.doneCount && seconds != null && seconds > 0) start(seconds, after.nextSet())
}

/** 列表最下面：只在这一天加动作，或者把临时改动撤掉。[session] 为空就不给撤：以前练完的那天，一撤就多出一堆没做的。 */
@Composable
private fun AdjustCard(
    word: String, isEmpty: Boolean, day: PlanDay, session: Session?, onPutBack: (String) -> Unit, onAdd: () -> Unit, onReset: () -> Unit,
    onKeep: (() -> Unit)?, light: Boolean?, onLight: (Boolean) -> Unit,
) =
    Block(padding = PaddingValues(horizontal = Inset, vertical = 6.dp)) {
        var asking by remember { mutableStateOf(false) }
        var keeping by remember { mutableStateOf(false) }
        if (isEmpty) Hint("${word}还没有动作，从动作库里挑几个。", Modifier.padding(top = 8.dp))
        Link("加动作（只改$word）", Modifier.fillMaxWidth(), onAdd)
        day.exercises.filter { it.id in session?.hidden.orEmpty() }.forEach { e ->
            Line()
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Hint("${word}不做${e.name}", Modifier.weight(1f))
                SecondaryButton("放回来", Modifier.semantics { contentDescription = "放回${e.name}" }) { onPutBack(e.id) }
            }
        }
        val added = session?.extra.orEmpty().map { it.name }
        val swapped = session?.swaps.orEmpty().mapNotNull { (id, new) -> day.exercises.find { it.id == id }?.let { it.name to new.name } }
        if (added.isNotEmpty() || swapped.isNotEmpty()) {
            Line()
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Hint(listOfNotNull("加了 ${added.size} 个动作".takeIf { added.isNotEmpty() }, "换了 ${swapped.size} 个".takeIf { swapped.isNotEmpty() }).joinToString("，") + "，只改$word", Modifier.weight(1f))
                SecondaryButton("回到计划") { asking = true }
            }
            if (asking) Confirm(
                "${word}回到计划的安排？",
                listOfNotNull(
                    "加的${added.joinToString("、")}会去掉".takeIf { added.isNotEmpty() }, swapped.joinToString("，") { (old, new) -> "${new}换回$old" }.ifEmpty { null },
                    "不做的都放回来".takeIf { !session?.hidden.isNullOrEmpty() },
                ).joinToString("，") + "。打过勾的记录都留着。",
                "回到计划", { asking = false },
            ) { asking = false; onReset() }
        }
        // 每次都加这几个、不做那几个的，写进计划就不用每周再改一遍
        if (onKeep != null && session?.isAdjusted == true) {
            val weekday = WEEKDAY_NAMES[day.weekday]
            Line()
            Link("以后的${weekday}都这样练", Modifier.fillMaxWidth()) { keeping = true }
            if (keeping) Confirm(
                "以后的${weekday}都这样练？",
                listOfNotNull(
                    "加上${added.joinToString("、")}".takeIf { added.isNotEmpty() }, day.exercises.filter { it.id in session.hidden }.joinToString("、") { it.name }.ifEmpty { null }?.let { "去掉$it" },
                    swapped.joinToString("，") { (old, new) -> "把${old}换成$new" }.ifEmpty { null },
                ).joinToString("，", "计划里的${weekday}会", "。") + "改错了能在计划页最下面撤销。",
                "写进计划", { keeping = false },
            ) { keeping = false; onKeep() }
        }
        // 第 5 周选过以后，这一周随时能改主意
        if (light != null) {
            Line()
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Hint(if (light) "这周每个动作只做 2 组" else "这周照常练", Modifier.weight(1f))
                SecondaryButton(if (light) "改回正常组数" else "减到 2 组") { onLight(!light) }
            }
        }
    }

/** 表头：左边是累计天数，右边是今天练什么；下面一行是进度、体重、身高。who 是现在的用户，只有一个人用时不写。 */
@Composable
private fun Head(
    data: AppData, date: LocalDate, day: PlanDay?, session: Session?, who: String?,
    openMe: () -> Unit, editBody: (Body) -> Unit, openCalendar: () -> Unit,
) = Block {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier.clip(FieldShape).clickable(onClickLabel = "看练习天数", onClick = openMe).padding(end = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(dayCount(data.totalDays()), style = Type.hero)
            Hint("已练天数")
        }
        Column(Modifier.weight(1f)) {
            // 一行放不下时，昵称和日期之间换行
            FlowRow {
                who?.let { Hint("$it，") }
                Hint("${date.monthDay()}，${date.weekdayName()}")
            }
            Text(day?.name ?: "今天休息", style = Type.title)
            val time = day?.let { if (it.exercises.isEmpty()) "还没有动作" else if (it.optional) "可练可不练" else "约 ${it.estimatedMinutes()} 分钟" }
            listOfNotNull(day?.partsHint(), time, "今天已打卡".takeIf { date.toString() in data.marks && session?.hasDone != true }).joinToString("，").ifEmpty { null }?.let { Hint(it) }
        }
        CalendarButton(openCalendar)
    }
    Line(Modifier.padding(top = 14.dp, bottom = 4.dp))
    Row(Modifier.fillMaxWidth()) {
        // 去掉的动作如果没做完，不算在总数里
        val left = day?.exercises.orEmpty().map { it.id }.toSet()
        val active = session?.items.orEmpty().filter { it.isDone || (!it.skipped && it.exerciseId in left) }
        Fact("做完", if (day == null) "—" else "${active.count { it.isDone }} / ${active.size}", "", Modifier.weight(1f), null)
        Fact("体重", data.weights.lastOrNull()?.let { formatNumber(it.kg) }, "kg", Modifier.weight(1f)) { editBody(Body.WEIGHT) }
        Fact("身高", data.heightCm?.let(::formatNumber), "cm", Modifier.weight(1f)) { editBody(Body.HEIGHT) }
    }
}

@Composable
internal fun Fact(label: String, value: String?, unit: String, modifier: Modifier, onClick: (() -> Unit)?) = Column(
    modifier.clip(FieldShape).then(if (onClick != null) Modifier.clickable(onClickLabel = "修改$label", onClick = onClick) else Modifier).padding(vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp),
) {
    Hint(label)
    if (value == null) Text("填$label", Modifier.heightIn(min = 27.dp), style = Type.item, color = MiuixTheme.colorScheme.onTertiaryContainer)
    else Figure(value, unit)
}

@Composable
private fun CalendarButton(onClick: () -> Unit) = Column(
    Modifier.clip(FieldShape).background(MiuixTheme.colorScheme.secondaryVariant).clickable(role = Role.Button, onClickLabel = "看每天练什么", onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 9.dp),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp),
) {
    Icon(Icons.Filled.DateRange, null, Modifier.size(22.dp), tint = MiuixTheme.colorScheme.onSecondaryVariant)
    Text("日历", style = Type.tiny, color = MiuixTheme.colorScheme.onSecondaryVariant)
}

/** 需要用户留意或决定时才出现的提醒。 */
@Composable
internal fun Notice(text: String, trailing: (@Composable () -> Unit)? = null, actions: (@Composable () -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().background(MiuixTheme.colorScheme.tertiaryContainer, RoundedCornerShape(16.dp)).padding(14.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(text, style = Type.body, color = MiuixTheme.colorScheme.onTertiaryContainer)
        if (actions != null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { actions() }
    }
    trailing?.invoke()
}

/** 热身排在最前面，逐个打勾；点名字看要领。 */
@Composable
private fun WarmUpBlock(
    moves: List<WarmUpMove>, done: Set<String>, expanded: Boolean,
    openDetail: (String) -> Unit, onExpand: () -> Unit, onChange: (Set<String>) -> Unit,
) = Block(padding = PaddingValues(0.dp)) {
    val allDone = moves.all { it.id in done }
    BlockHeader("热身", if (expanded) "约 9 分钟，身体微微发热就好" else null, allDone, onExpand) { if (!expanded) Dots(moves.map { it.id in done }, LocalHues.current.warmUp) }
    if (!expanded) return@Block
    Column(Modifier.padding(start = Inset, end = 10.dp, bottom = 4.dp)) {
        val next = moves.firstOrNull { it.id !in done }?.id
        moves.forEachIndexed { i, move ->
            Line()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MoveThumb(ExerciseLibrary.find(move.id, move.name)?.id ?: move.id, move.name) { openDetail(move.id) }
                val hasGuide = move.cue != null || ExerciseLibrary.find(move.id, move.name) != null
                Column(
                    Modifier.weight(1f).heightIn(min = 72.dp).then(if (hasGuide) Modifier.clickable(onClickLabel = "看动作说明") { openDetail(move.id) } else Modifier),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(move.name + if (hasGuide) " ›" else "", style = Type.item)
                    if (move.amount.isNotEmpty()) Hint(move.amount)
                }
                DoneMark(move.id in done, "热身 ${move.name}", "${i + 1}", next = move.id == next, MiuixTheme.colorScheme.secondaryContainer, LocalHues.current.warmUp) { onChange(if (move.id in done) done - move.id else done + move.id) }
            }
        }
        Line()
        if (!allDone) Link("热身都做完了") { onChange(done + moves.map { it.id }) }
    }
}
