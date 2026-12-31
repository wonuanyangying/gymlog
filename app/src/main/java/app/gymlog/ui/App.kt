package app.gymlog.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import app.gymlog.data.AppData
import app.gymlog.data.Imported
import app.gymlog.data.MAX_IMPORT_CHARS
import app.gymlog.data.Store
import app.gymlog.data.Users
import app.gymlog.data.pauseCardio
import app.gymlog.data.totalDays
import app.gymlog.data.timerForgotten
import app.gymlog.data.usePlan
import app.gymlog.system.AutoBackup
import app.gymlog.system.getsCopy
import app.gymlog.system.cancelReminder
import app.gymlog.system.lostShot
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.extra.WindowDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val Tabs = listOf("今天" to Dumbbell, "计划" to Icons.Filled.DateRange, "我的" to Icons.Filled.Person)

/** 手快多点的那一下，都在这段时间以内。 */
private const val DOUBLE_TAP_MS = 400L

/** 换了用户就整个重来：打开的页面、弹窗、倒计时都不能带到另一个人那里。 */
@Composable
fun App(users: Users, today: LocalDate, openedAt: Long, incoming: Imported?, unread: String?, onIncomingHandled: () -> Unit) {
    val user = users.current.id
    // 刚换过来先不收点击：连点两下时，后一下会落到新页面上
    var ready by remember { mutableIntStateOf(user) }
    LaunchedEffect(user) { delay(DOUBLE_TAP_MS); ready = user }
    key(user) {
        Box(Modifier.ignoreTouches(ready != user)) {
            WithCoach(users.store) { UserApp(users, users.store, today, openedAt, incoming, unread, onIncomingHandled) }
        }
    }
}

@Composable
private fun UserApp(users: Users, store: Store, today: LocalDate, openedAt: Long, incoming: Imported?, unread: String?, onIncomingHandled: () -> Unit) {
    val context = LocalContext.current
    val nav = remember { Nav() }
    val rest = rememberSaveable(saver = RestClock.Saver) { RestClock() }
    RestAlarm(rest) { users.store === store }
    CardioAlarm(store, today) { users.store === store }
    var editing by remember { mutableStateOf<Body?>(null) }
    var backup by remember { mutableStateOf<AppData?>(null) }

    /** 换走以前先把现在这个人的备份好，组间休息停掉，有氧先暂停。换完整个界面会重来，停在今天页。 */
    fun leaveFor(change: () -> Boolean) {
        rest.stop()
        store.update { it.pauseCardio(System.currentTimeMillis()) }
        AutoBackup.onLeave(context, store, today)
        context.toast(if (change()) "现在是${users.current.name}" else NOT_SAVED)
    }

    /** 先备份好再删，没备份成就不删。删完换到剩下的第一个人。 */
    fun deleteUser() {
        val gone = users.current
        rest.stop()
        context.afterCopy(store, today, "删除用户前") {
            if (users.current.id != gone.id) return@afterCopy
            if (users.delete(gone.id)) {
                cancelReminder(context, gone.id)
                context.toast("已删除${gone.name}，现在是${users.current.name}")
            } else context.toast(NOT_SAVED)
        }
    }

    fun receive(imported: Imported) = when (imported) {
        is Imported.NewPlan -> nav.open(Page.Preview(imported.plan, imported.skipped))
        is Imported.Backup -> backup = imported.data
    }
    LaunchedEffect(incoming) { incoming?.let { receive(it); onIncomingHandled() } }
    // 分享过来没认出来的，放进导入页，那里会说缺什么
    LaunchedEffect(unread) { unread?.let { nav.open(Page.Import(it)); onIncomingHandled() } }
    AutoAdvice(store, today, openedAt)
    val canRead = LocalCoach.current != null
    // 开着相机时 app 被系统清掉过：照片拍好了，就回到那一页接着来
    LaunchedEffect(Unit) { if (canRead && context.lostShot() != null) nav.open(Page.BodyTests) }
    // 关掉了组间休息，正在数的这次也不数了
    LaunchedEffect(store.data.restTimer) { if (!store.data.restTimer) rest.stop() }
    BackHandler(enabled = nav.away) { if (nav.stack.isEmpty()) nav.tab = Nav.TODAY else nav.back() }

    // 每一层页面各自记住滚动位置，从下一层返回时不会跳回顶部
    val saved = rememberSaveableStateHolder()
    val open = nav.stack.map { it.index }
    // 这份名单也要存：app 被系统清掉再打开，页面从头数起，不把以前那几页记的删掉，动作库会带着上次的筛选
    var kept by rememberSaveable { mutableStateOf(emptyList<Int>()) }
    LaunchedEffect(open) { (kept - open.toSet()).forEach { saved.removeState("page-$it") }; kept = open }

    // 每次回到 app 检查一次；关掉面板后，下次打开还会再问
    var askTimer by remember(openedAt) { mutableStateOf(store.data.timerForgotten(today, openedAt)) }

    // 往里走从右边进来，返回往右边退出去。序号越大层级越深，最底下的主界面算 0
    AnimatedContent(
        nav.stack.lastOrNull(), Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface), label = "page", contentKey = { it?.index ?: 0 },
        transitionSpec = {
            val deeper = (targetState?.index ?: 0) > (initialState?.index ?: 0)
            val change = if (deeper) slideInHorizontally(PageMotion) { it } togetherWith slideOutHorizontally(PageMotion) { -it / 4 }
            else slideInHorizontally(PageMotion) { -it / 4 } togetherWith slideOutHorizontally(PageMotion) { it }
            change.apply { targetContentZIndex = (targetState?.index ?: 0).toFloat() }
        },
    ) { shown ->
        // 必须画交给它的那一页：退场时栈顶已经是别的页了
        val moving = !settled
        Box(Modifier.fillMaxSize().ignoreTouches(moving)) {
            saved.SaveableStateProvider(if (shown == null) "tabs" else "page-${shown.index}") {
                if (shown == null) TabPages(users, store, today, nav, rest, askTimer = { askTimer = true }, editBody = { editing = it }, onImported = ::receive) { id -> leaveFor { users.switchTo(id) } }
                else CompositionLocalProvider(LocalMoving provides moving) { PageContent(shown.value, users, store, today, nav, onImported = ::receive, leaveFor = ::leaveFor, deleteUser = ::deleteUser) }
            }
        }
    }

    TimerBall(store, today, rest, nav.away) {
        // 编辑一天时又去挑动作，编辑页被盖在下面，轮不到它自己收尾
        val covered = nav.stack.dropLast(1).firstNotNullOfOrNull { it.value as? Page.EditDay }
        nav.home(Nav.TODAY)
        covered?.let { store.dropBlank(it.weekday, today) }
    }

    LookNews(store, nav)

    if (askTimer) ForgottenTimerSheet(store, today) { askTimer = false }
    editing?.let { BodySheet(store, today, it) { editing = null } }
    backup?.let { data ->
        Confirm(
            "用这份备份恢复？",
            "备份里一共练过 ${store.daysIn(data)} 天，会替换${users.who?.let { "${it}现在的" } ?: "现在的"} ${store.data.totalDays()} 天" + (if (users.who != null) "，别的用户不受影响。" else "。") + keptNote(store.data),
            "恢复", { backup = null },
        ) {
            backup = null
            context.afterCopy(store, today, "恢复前") {
                if (store.restore(data)) context.toast("已恢复")
                // 从导入页来的，办完了就离开，不然还停在那段备份文字上
                if (nav.stack.lastOrNull()?.value is Page.Import) nav.home()
            }
        }
    }
    (store.loadProblem?.let { "记录读取失败" to it } ?: store.saveProblem?.let { "没存上" to it })?.let { (title, text) ->
        WindowDialog(show = true, Modifier.covering(true), title = title, summary = text) { PrimaryButton("知道了", onClick = store::dismissProblem) }
    }
}

/** 滑动刚开始的那一刻 isRunning 还是 false，所以看状态。 */
private val AnimatedVisibilityScope.settled get() = transition.currentState == EnterExitState.Visible && transition.targetState == EnterExitState.Visible

internal const val PAGE_MS = 320
internal val PageEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private val PageMotion = tween<IntOffset>(PAGE_MS, easing = PageEasing)

/** 页面正在退出、面板正在收起时，手快多点的一下不能再触发一次。 */
internal fun Modifier.ignoreTouches(on: Boolean) = if (!on) this else pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
}

/** [key] 一变，这里面的东西就挪了位置：手快多点的那一下先不收，免得落到刚挪过来的东西上。 */
@Composable
internal fun Modifier.steadyAfter(key: Any?): Modifier {
    var settled by remember { mutableStateOf(key) }
    LaunchedEffect(key) { delay(DOUBLE_TAP_MS); settled = key }
    return ignoreTouches(settled != key)
}

/** 三个主页面和底部导航。 */
@Composable
private fun TabPages(
    users: Users, store: Store, today: LocalDate, nav: Nav, rest: RestClock, askTimer: () -> Unit, editBody: (Body) -> Unit, onImported: (Imported) -> Unit,
    switchTo: (Int) -> Unit,
) {
    val saved = rememberSaveableStateHolder()
    Scaffold(
        bottomBar = {
            Column(Modifier.background(MiuixTheme.colorScheme.surfaceContainer)) {
                AnimatedVisibility(nav.tab == Nav.TODAY, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) { TimerBar(store, today, rest, askTimer) { nav.picking = true; nav.calendar = true } }
                NavigationBar(color = MiuixTheme.colorScheme.surfaceContainer, showDivider = false) {
                    Tabs.forEachIndexed { i, (label, icon) -> NavigationBarItem(nav.tab == i, { nav.tab = i }, icon, label) }
                }
            }
        },
    ) { padding ->
        AnimatedContent(
            nav.tab, label = "tab",
            transitionSpec = {
                val side = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(260)) { it / 8 * side } + fadeIn(tween(260))) togetherWith fadeOut(tween(90))
            },
        ) { tab ->
            Box(Modifier.fillMaxSize().ignoreTouches(!settled)) {
                saved.SaveableStateProvider(tab) {
                    when (tab) {
                        Nav.TODAY -> TodayScreen(store, today, padding, nav, rest, users.who, editBody)
                        Nav.PLAN -> PlanScreen(store, today, padding, nav)
                        else -> MeScreen(users, store, today, padding, nav, editBody, onImported, switchTo)
                    }
                }
            }
        }
    }
}

@Composable
private fun PageContent(
    page: Page, users: Users, store: Store, today: LocalDate, nav: Nav, onImported: (Imported) -> Unit, leaveFor: (() -> Boolean) -> Unit,
    deleteUser: () -> Unit,
) {
    val context = LocalContext.current
    when (page) {
        is Page.Detail -> DetailPage(store, today, page.exerciseId, nav::back, page.records,
            openLooks = if (LocalCoach.current != null) ({ nav.open(Page.Looks(page.exerciseId)) }) else null) { nav.open(Page.Past(it)) }
        is Page.Looks -> LooksPage(store, today, page.exerciseId, nav)
        is Page.Look -> LookPage(store, page.id, today, nav::back)
        Page.BodyTests -> BodyTestsPage(store, today, nav)
        is Page.BodyTest -> BodyTestPage(store, page.id, today, nav)
        Page.Advices -> AdvicesPage(store, today, nav)
        is Page.Advice -> AdvicePage(store, page.id, today, nav)
        Page.Library -> LibraryPage(store, nav)
        is Page.Pick -> PickPage(store, page, nav)
        Page.EditPlan -> EditPlanPage(store, today, nav)
        is Page.EditDay -> EditDayPage(store, today, page.weekday, nav)
        is Page.Past -> PastDayPage(store, today, page.date, nav)
        is Page.Worked -> WorkedPage(store.data, today, page.date, nav::back)
        is Page.Report -> ReportPage(users, store, today, page, nav)
        is Page.Profile -> ProfilePage(users, store, page.adding, nav::back, leaveFor, deleteUser)
        is Page.Supplements -> SupplementPage(store, page.adding, nav::back)
        is Page.BodyLog -> BodyLogPage(store, today, page.kind, nav::back)
        is Page.Ai -> AiPage(store, today, nav, page.request)
        is Page.Import -> ImportPage(store, page.text, nav, onImported)
        is Page.Preview -> PreviewPage(store, page, nav::back) {
            if (store.usePlan(page.plan, today)) {
                nav.home(Nav.PLAN)
                context.toast("已换成新计划")
            }
        }
    }
}

/** 用户名单没写进去时说这句。 */
internal const val NOT_SAVED = "没存上，手机空间可能满了。清理一下再试。"

/** 清空、恢复以前说清楚：现在的数据会不会另存一份。 */
internal fun keptNote(now: AppData) =
    if (now.getsCopy()) "会先自动备份一份现在的，后悔了可以恢复。" else if (now.autoBackup) "现在还没记过什么，就不另外备份了。" else "没开自动备份，现在的记录会找不回来，先另存一份更稳妥。"

/** 清空、恢复、删除用户这些回不了头的事：先另存一份备份，存上了才做。 */
fun Context.afterCopy(store: Store, today: LocalDate, note: String, change: () -> Unit) = AutoBackup.keepCopy(this, store, today, note) { kept ->
    if (kept) change() else toast("备份没存上，先没动。手机空间可能满了，清理一下再试。")
}

/** 读文本文件；读不出来返回 null。限制大小，避免误选大文件卡死。 */
fun Context.readText(uri: Uri): String? = try {
    contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
        val buffer = CharArray(MAX_IMPORT_CHARS + 1)
        var length = 0
        while (length < buffer.size) {
            val n = reader.read(buffer, length, buffer.size - length)
            if (n < 0) break
            length += n
        }
        String(buffer, 0, length)
    }
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
}
