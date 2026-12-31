package app.gymlog.ui

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.gymlog.data.*
import app.gymlog.data.Look as ExerciseLook
import app.gymlog.system.*
import java.io.File
import java.time.LocalDate
import kotlin.math.abs
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 能画曲线的，也是一份体测里一行一个先列出来的；别的收在“更多数字”里。 */
private val KeyMetrics = FIRST_METRICS + Metric.FAT
private val MoreMetrics = Metric.entries - KeyMetrics.toSet()

/** 以前的每一份先露这么多条。 */
private const val RECENT_TESTS = 8

// ---------- “我的”里的那一块 ----------

/** “身体”卡片最下面：最近一份体测的三个数，各比上次变了多少。[open] 去体测报告页，[openTest] 看某一份。 */
@Composable
internal fun LatestTest(data: AppData, open: () -> Unit, openTest: (String) -> Unit) {
    val canAdd = LocalCoach.current != null
    val last = remember(data.looks) { data.bodyTests().lastOrNull() }
    if (last == null && !canAdd) return
    Line(Modifier.padding(vertical = 14.dp))
    if (last == null) {
        Text("体测报告", style = Type.item)
        Hint("健身房打印的体测单，拍一张就能自动记下来，看得到体脂率、肌肉怎么变。", Modifier.padding(top = 4.dp, bottom = 12.dp))
        SecondaryButton("加一份体测报告", Modifier.fillMaxWidth(), open)
        return
    }
    val test = last.body!!
    val doubts = remember(data.looks) { data.testDoubts(last) }
    Column(Modifier.fillMaxWidth().clip(FieldShape).clickable(onClickLabel = "看这份体测") { openTest(last.id) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("体测报告", Modifier.weight(1f), style = Type.item)
            Hint(test.date.asMonthDay())
            Chevron()
        }
        val values: @Composable (Modifier) -> Unit = { modifier ->
            FIRST_METRICS.forEach { metric ->
                Column(modifier.heightIn(min = 46.dp).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Hint(metric.label)
                    val value = test[metric]
                    if (value == null) Hint("没读到") else Figure(metric.figure(value), metric.unit)
                    if (metric in doubts) Unchecked() else data.testChange(last, metric)?.let { Hint(it) }
                }
            }
        }
        if (LocalDensity.current.fontScale > 1.1f) Column { values(Modifier.fillMaxWidth()) }
        else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { values(Modifier.weight(1f)) }
        if (doubts.isNotEmpty()) Warn("有 ${doubts.size} 个数字要核对，点开看")
    }
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (canAdd) SecondaryButton("加一份", Modifier.weight(1f), open)
        SecondaryButton("全部体测", Modifier.weight(1f), open)
    }
}

/** 还没核对的数，旁边都挂着它。 */
@Composable
private fun Unchecked() = Text(
    "待核对", Modifier.background(MiuixTheme.colorScheme.tertiaryContainer, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp),
    style = Type.small, color = MiuixTheme.colorScheme.onTertiaryContainer, maxLines = 1,
)

// ---------- 拍照、曲线、以前的每一份 ----------

/** 拍一张或者选一张，AI 读数，读完自动记下；下面是曲线和以前的每一份。 */
@Composable
fun BodyTestsPage(store: Store, today: LocalDate, nav: Nav) {
    val data = store.data
    val work = LocalCoach.current
    val tests = remember(data.looks) { data.bodyTests().asReversed() }
    val sent = data.looks.filter { it.kind == LookKind.BODY }
    val busy = sent.firstOrNull { it.busy }?.id
    val scroll = rememberScrollState()
    LaunchedEffect(busy) { if (busy != null) scroll.scrollTo(0) }
    var deleting by remember { mutableStateOf<ExerciseLook?>(null) }
    SubPage("体测报告", nav::back) {
        Column(Modifier.steadyAfter(busy).verticalScroll(scroll).padding(horizontal = Margin).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (work != null) {
                PendingLooks(store, work, sent, today) { deleting = it }
                FreshLooks(data, sent, nav)
                PhotoForm(today, work)
            }
            if (tests.size >= 2) TestCurves(data)
            if (tests.isNotEmpty()) TestList(data, tests, today) { nav.open(Page.BodyTest(it)) }
            else if (work == null) Block { Hint("还没有体测记录。") }
        }
    }
    deleting?.let { look -> ConfirmDelete(look, { deleting = null }) { deleting = null; store.removeLook(look.id) } }
}

/** 先看清楚照片，再点一下才发出去。 */
@Composable
private fun PhotoForm(today: LocalDate, work: LookWork) = Block {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var photo by remember(selected) { mutableStateOf<Bitmap?>(null) }
    var message by remember(selected) { mutableStateOf("") }
    var enlarged by remember(selected) { mutableStateOf(false) }
    // 相册里给相机留的那个位置。照完或者没照回来，才能再留下一个
    var shooting by rememberSaveable { mutableStateOf<String?>(null) }
    val pick = rememberPicker(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) selected = uri.toString() }
    val shoot = rememberPicker(ActivityResultContracts.TakePicture()) { taken ->
        val uri = shooting
        shooting = null
        context.forgetShot()
        if (taken) selected = uri else uri?.let { context.dropPhoto(Uri.parse(it)) }
    }
    // 开着相机时 app 被系统清掉过，拍好的那张接着用
    LaunchedEffect(Unit) { if (shooting == null) context.lostShot()?.let { selected = it.toString(); context.forgetShot() } }
    LaunchedEffect(selected) {
        val uri = selected ?: return@LaunchedEffect
        try {
            photo = withContext(Dispatchers.IO) { readPhoto(context, Uri.parse(uri)) }
        } catch (e: VideoProblem) { message = e.hint }
    }
    val choose = { pick(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (selected == null) {
            if (canSaveToAlbum) Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("拍一张", Modifier.weight(1f)) {
                    if (shooting != null) return@PrimaryButton
                    val uri = context.newAlbumPhoto("体测单 ${today.year}年${today.monthDay()}")
                    if (uri == null) return@PrimaryButton context.toast("照片没地方存，手机空间可能满了。清理一下再试。")
                    shooting = uri.toString()
                    try { shoot(uri) } catch (_: ActivityNotFoundException) {
                        shooting = null
                        context.dropPhoto(uri)
                        context.forgetShot()
                        context.toast("没找到相机。用别的办法拍好，再点“从相册选”。")
                    }
                }
                SecondaryButton("从相册选", Modifier.weight(1f).fillMaxHeight(), choose)
            } else PrimaryButton("从相册选", onClick = choose)
            Hint("体测单放平，四个角都拍进来，别反光。照片经过你自己的谷歌机器，交给谷歌的 AI 读数，读完就删。")
        } else {
            val shown = photo
            val image = remember(shown) { shown?.asImageBitmap() }
            if (image != null) Image(
                image, "要读的体测单照片",
                Modifier.fillMaxWidth().heightIn(max = 420.dp).clip(FieldShape).background(MiuixTheme.colorScheme.secondaryContainer).clickable(onClickLabel = "放大照片") { enlarged = true }, contentScale = ContentScale.Fit,
            )
            if (enlarged) PictureSheet("要读的照片", image, "双指放大照片", "收起照片") { enlarged = false }
            Hint(message.ifEmpty { if (shown == null) "正在打开照片" else "点照片能放大，字都看得清再发。照片经过你自己的谷歌机器，交给谷歌的 AI 读数，读完就删。" })
            if (shown != null) PrimaryButton("读数并记下来") {
                val uri = selected ?: return@PrimaryButton // 手快点两下，第二下时已经在发了
                selected = null
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    // 点完就离开这一页，也要存好、发出去。没发成就把照片放回来
                    withContext(NonCancellable) {
                        val sent = try { work.sendBody(shown, today) } catch (e: VideoProblem) { context.toast(e.hint); false }
                        if (!sent) selected = uri
                    }
                }
            }
            SecondaryButton("换一张", Modifier.fillMaxWidth()) { selected = null }
        }
    }
}

@Composable
private fun TestCurves(data: AppData) = Section("变化曲线") {
    var at by rememberSaveable { mutableIntStateOf(0) }
    val metric = KeyMetrics[at]
    val points = remember(data.looks, metric) { data.testPoints(metric).map { (date, value) -> ChartPoint(date, value) } }
    Segmented(KeyMetrics.map { it.label }, at, Modifier.padding(top = 4.dp, bottom = 14.dp)) { at = it }
    if (points.size >= 2) LineChart(points, metric.unit, LocalHues.current.body) else Hint("要有两天测过、核对过的${metric.label}，才能连成线。")
}

/** 以前的每一份，近的在前。三个数各占一列，上下一对就看得出变化。 */
@Composable
private fun TestList(data: AppData, tests: List<ExerciseLook>, today: LocalDate, open: (String) -> Unit) = LongSection("以前的每一份", tests.size, RECENT_TESTS, "份") { shown ->
    // 字体放大以后，“骨骼肌 kg”一格放不下
    val units = LocalDensity.current.fontScale <= 1.1f
    Row(Modifier.padding(top = 2.dp, bottom = 8.dp)) {
        Hint("哪天测的", Modifier.weight(1.2f))
        FIRST_METRICS.forEach { Text(it.label + if (units && it.unit != "%") " ${it.unit}" else "", Modifier.weight(1f), style = Type.small, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, textAlign = TextAlign.End, maxLines = 1) }
        Spacer(Modifier.width(22.dp))
    }
    tests.take(shown).forEach { look ->
        val test = look.body!!
        val date = LocalDate.parse(test.date)
        val doubts = remember(data.looks, look) { data.testDoubts(look) }
        // 表头离得远，读屏要把哪个数是什么一起念出来
        val spoken = listOf(date.monthDay()) + FIRST_METRICS.map { m -> "${m.label}${test[m]?.let(m::amount) ?: "没读到"}" } + listOfNotNull("${doubts.size} 个待核对".takeIf { doubts.isNotEmpty() })
        Line()
        Row(
            Modifier.fillMaxWidth().clip(FieldShape).clickable(onClickLabel = "看这一份") { open(look.id) }.semantics { contentDescription = spoken.joinToString("，") }.heightIn(min = 56.dp).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1.2f)) {
                Text(date.monthDay(), style = Type.item)
                if (doubts.isNotEmpty()) Warn("${doubts.size} 个待核对") else if (date.year != today.year) Hint("${date.year}年")
            }
            FIRST_METRICS.forEach { metric ->
                Text(
                    test[metric]?.let { metric.text(it) + if (metric.unit == "%") "%" else "" } ?: "—", Modifier.weight(1f), style = Type.item, textAlign = TextAlign.End, maxLines = 1,
                    color = if (metric in doubts || test[metric] == null) MiuixTheme.colorScheme.onSurfaceVariantActions else MiuixTheme.colorScheme.onSurface,
                )
            }
            Chevron()
        }
    }
}

// ---------- 一份体测 ----------

/** 点了要改的东西：一个数、一段身体，或者日期。 */
private sealed interface Editing {
    data class Number(val metric: Metric) : Editing
    data class Part(val limb: Limb) : Editing
    data object Date : Editing
}

@Composable
fun BodyTestPage(store: Store, id: String, today: LocalDate, nav: Nav) {
    val data = store.data
    val look = rememberLast(data.looks.firstOrNull { it.id == id && it.body != null })
    val test = look?.body
    var editing by remember { mutableStateOf<Editing?>(null) }
    var enlarged by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    // 每次都重新找一遍：刚改过一个数，手上这条就旧了，旧的存不进去
    fun update(next: (ExerciseLook) -> ExerciseLook) { store.data.looks.firstOrNull { it.id == id }?.let { store.replaceLook(it, next(it)) } }
    fun edit(change: (BodyTest) -> BodyTest) = update { it.copy(body = it.body?.let(change)) }
    LaunchedEffect(id) { update { it.copy(read = true) } }
    val reasons = remember(data.looks, look) { look?.let { test?.doubtReasons(data.testBefore(it)) }.orEmpty() }
    val doubts = reasons.flatMap { it.metrics }.toSet()

    SubPage("体测报告", nav::back) {
        Column(Modifier.steadyAfter(doubts.isEmpty()).verticalScroll(rememberScrollState()).padding(horizontal = Margin).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (look == null || test == null) { Block { Hint("这份体测已经没有了。") }; return@Column }
            val photo = remember(id) { store.lookFiles.frame(id, 0).takeIf(File::isFile) }
            if (reasons.isNotEmpty()) DoubtBlock(test, reasons, { editing = Editing.Number(it) }, photo?.let { { enlarged = true } }) { edit { it.confirm(doubts) } }
            Block {
                Text(remember(data.looks, look) { data.testTitle(look).split("，").joinToString("，") { it.whole() } }, style = Type.title)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val date = LocalDate.parse(test.date)
                    Hint(listOf((if (date.year == today.year) "" else "${date.year}年") + date.monthDay(), date.weekdayName(), test.time, "测的").filter { it.isNotEmpty() }.joinToString(" "), Modifier.weight(1f))
                    Link("改日期") { editing = Editing.Date }
                }
                // 上面要他核对的那几条已经说过了
                test.unsure.filter { line -> reasons.none { line in it.why } }.takeIf { it.isNotEmpty() }?.let { Hint("AI 说看不清：${it.joinToString("；")}") }
            }
            val row: @Composable (Metric) -> Unit = { metric ->
                MetricRow(metric, test, remember(data.looks, look) { data.testChange(look, metric) }, metric in doubts) { editing = Editing.Number(metric) }
            }
            Section("主要数字") {
                KeyMetrics.forEachIndexed { i, metric -> if (i > 0) Line(); row(metric) }
                Hint("横条中间那段是单子上印的正常范围。哪个数不对，点一下就能改。", Modifier.padding(top = 4.dp))
            }
            LimbBlock(test) { editing = Editing.Part(it) }
            LongSection("更多数字", MoreMetrics.size, 0, "个") { shown -> MoreMetrics.take(shown).forEach { Line(); row(it) } }
            if (photo != null) Block(Modifier.clip(RoundedCornerShape(18.dp)).clickable(onClickLabel = "放大照片") { enlarged = true }, PaddingValues(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    savedPicture(photo, sample = 8)?.let { Image(it, null, Modifier.size(56.dp, 72.dp).clip(FieldShape), contentScale = ContentScale.Crop) }
                    Column(Modifier.weight(1f)) {
                        Text("当时拍的照片", style = Type.item)
                        Hint("点开能放大，对着看数字")
                    }
                    Chevron()
                }
            }
            Link("删除这份", Modifier.padding(horizontal = 8.dp)) { deleting = true }
        }
    }
    when (val what = editing) {
        is Editing.Number -> NumberSheet(what.metric, test, data.weights.any { !it.fromTest && it.date == test?.date }, { editing = null }) { value -> edit { it.with(what.metric, value) } }
        is Editing.Part -> LimbSheet(what.limb, test, { editing = null }) { values -> edit { values.entries.fold(it) { t, (key, value) -> t.with(key, value) } } }
        Editing.Date -> Sheet("哪天测的", { editing = null }) { close ->
            MonthCalendar(today, remember { data.bodyTests().map { LocalDate.parse(it.body!!.date) }.toSet() }, selected = test?.date?.let(LocalDate::parse), hue = LocalHues.current.body, spoken = { "测过" }) { picked ->
                edit { it.copy(date = picked.toString()) }
                close()
            }
        }
        null -> {}
    }
    if (enlarged) PictureSheet("当时拍的照片", store.lookFiles.frame(id, 0), "双指放大照片", "收起照片") { enlarged = false }
    if (deleting) Confirm("删除这份体测？", "数字和 app 里存的照片一起删掉，由它记进体重曲线的那一条也去掉。你自己称的不动，相册里的照片还在。", "删除", { deleting = false }) {
        deleting = false
        nav.back()
        store.removeLook(id)
    }
}

/** 哪几个数对不上、为什么。改对了，或者说一声“没错”，这一块就没了。 */
@Composable
private fun DoubtBlock(test: BodyTest, reasons: List<Doubt>, onEdit: (Metric) -> Unit, onPhoto: (() -> Unit)?, onRight: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val metrics = Metric.entries.filter { m -> reasons.any { m in it.metrics } }
    Column(Modifier.fillMaxWidth().background(colors.tertiaryContainer, RoundedCornerShape(18.dp)).padding(Inset), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("有 ${metrics.size} 个数字要你核对", style = Type.heading, color = colors.onTertiaryContainer)
        reasons.forEach { Text(it.why, style = Type.body, color = colors.onSurface) }
        Column(Modifier.background(colors.surfaceContainer, FieldShape).padding(horizontal = 14.dp)) {
            metrics.forEachIndexed { i, metric ->
                if (i > 0) Line()
                // 整行都能点，光一个“改”字太小
                Row(Modifier.clip(FieldShape).clickable(role = Role.Button, onClickLabel = "改${metric.label}") { onEdit(metric) }.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(metric.label, Modifier.weight(1f), style = Type.item)
                    test[metric]?.let { Figure(metric.figure(it), metric.unit) }
                    Text("改", Modifier.padding(start = 14.dp), style = Type.item, color = colors.onTertiaryContainer)
                }
            }
        }
        Text("对着纸上看一眼，读错了点“改”。核对以前，这${if (metrics.size == 1) "个数" else "几个数"}先不进曲线。", style = Type.small, color = colors.onSurface)
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (onPhoto != null) PageButton("看照片", Modifier.weight(1f).fillMaxHeight(), onPhoto)
            PrimaryButton("没错，就是这样", Modifier.weight(1.6f), onClick = onRight)
        }
    }
}

/** 名字和偏高偏低、落在范围的哪里、数和变化。字体放大以后横条挪到下面单独一行。 */
@Composable
private fun MetricRow(metric: Metric, test: BodyTest, change: String?, unchecked: Boolean, onEdit: () -> Unit) {
    val value = test[metric]
    val range = test.range(metric).takeIf { value != null }
    val roomy = LocalDensity.current.fontScale <= 1.1f
    Column(Modifier.fillMaxWidth().clip(FieldShape).clickable(onClickLabel = "改${metric.label}", onClick = onEdit).heightIn(min = 64.dp).padding(vertical = 8.dp), verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(if (roomy) Modifier.width(82.dp) else Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                // “内脏脂肪等级”一行放不下，“等级”要一起换下去
                Text(metric.label.replace("等级", "等\u2060级"), style = Type.item)
                if (unchecked) Unchecked() else test.side(metric)?.let { side ->
                    Text(when (side) { -1 -> "偏低"; 0 -> "正常"; else -> "偏高" }, style = Type.small, color = if (side == 0) LocalHues.current.body.onSoft else LocalHues.current.tip.onSoft)
                }
            }
            if (roomy) if (range != null) RangeBar(range, value!!, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
            Column(if (roomy) Modifier.width(96.dp) else Modifier, horizontalAlignment = Alignment.End) {
                if (value == null) Text("没读到", style = Type.item, color = MiuixTheme.colorScheme.onSurfaceVariantActions) else Figure(metric.figure(value), metric.unit)
                change?.takeIf { !metric.isTarget }?.let { Hint(it) }
            }
        }
        if (!roomy && range != null) RangeBar(range, value!!, Modifier.fillMaxWidth().padding(top = 8.dp))
    }
}

private val BarHeight = 6.dp
private val DotSize = 12.dp

/** 低、正常、高三段，圆点是现在的位置，正常那段两头写着范围。 */
@Composable
private fun RangeBar(range: ClosedFloatingPointRange<Double>, value: Double, modifier: Modifier) {
    val colors = MiuixTheme.colorScheme
    val hue = LocalHues.current.body
    // 有的主题浅色块比旁边的灰还淡，掺一点深的，正常那段才最显眼
    val normal = lerp(hue.soft, hue.fill, .22f)
    val dot = if (value in range) hue.fill else LocalHues.current.tip.mark
    val measurer = rememberTextMeasurer()
    val style = Type.tiny.copy(color = colors.onSurfaceVariantSummary)
    val ends = remember(range, style, measurer) { listOf(range.start, range.endInclusive).map { measurer.measure(formatNumber(it), style) } }
    val words = with(LocalDensity.current) { ends.maxOf { it.size.height }.toDp() }
    Canvas(modifier.height(DotSize + 3.dp + words).semantics { contentDescription = "正常范围 ${formatNumber(range.start)} 到 ${formatNumber(range.endInclusive)}" }) {
        val radius = DotSize.toPx() / 2
        val y = radius
        val bar = BarHeight.toPx()
        val gap = 2.dp.toPx()
        fun x(at: Float) = radius + (size.width - 2 * radius) * at
        fun piece(from: Float, to: Float, color: Color) = drawRoundRect(color, Offset(from, y - bar / 2), Size(to - from, bar), CornerRadius(bar / 2))
        piece(0f, x(.25f) - gap / 2, colors.outline.copy(alpha = .6f))
        piece(x(.25f) + gap / 2, x(.75f) - gap / 2, normal)
        piece(x(.75f) + gap / 2, size.width, colors.outline.copy(alpha = .6f))
        val at = Offset(x(range.spot(value)), y)
        drawCircle(colors.surfaceContainer, radius, at)
        drawCircle(dot, radius - 2.dp.toPx(), at)
        ends.forEachIndexed { i, text -> drawText(text, topLeft = Offset(x(.25f + .5f * i) - text.size.width / 2f, DotSize.toPx() + 3.dp.toPx())) }
    }
}

/** 两只手臂、躯干、两条腿。单子上没印就不占地方。 */
@Composable
private fun LimbBlock(test: BodyTest, onEdit: (Limb) -> Unit) {
    if (Limb.entries.none { limb -> listOf(limb.muscle, limb.fat, limb.fatPercent).any { it in test.values } }) return
    Section("手臂、躯干和腿") {
        LimbRow(listOf("", "肌肉 kg", "脂肪 kg", "脂肪占比"), Type.small, MiuixTheme.colorScheme.onSurfaceVariantSummary, Modifier.padding(top = 2.dp, bottom = 8.dp))
        Limb.entries.forEach { limb ->
            fun cell(id: String, unit: String = "") = test.values[id]?.let { Metric.MUSCLE.text(it) + unit } ?: "—"
            val cells = listOf(limb.label, cell(limb.muscle), cell(limb.fat), cell(limb.fatPercent, "%"))
            Line()
            LimbRow(
                cells, Type.item, MiuixTheme.colorScheme.onSurface,
                Modifier.fillMaxWidth().clip(FieldShape).clickable(onClickLabel = "改${limb.label}") { onEdit(limb) }
                    .semantics { contentDescription = "${cells[0]}，肌肉 ${cells[1]} kg，脂肪 ${cells[2]} kg，脂肪占比 ${cells[3]}".replace("— kg", "没读到").replace("—", "没读到") }.heightIn(min = 46.dp),
            )
        }
        test.lopsided().forEach { Text("$it。", Modifier.padding(top = 8.dp), style = Type.body) }
    }
}

@Composable
private fun LimbRow(cells: List<String>, style: TextStyle, color: Color, modifier: Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    cells.forEachIndexed { i, text ->
        Text(text, Modifier.weight(if (i == 0) .8f else 1f), style = style, color = color, textAlign = if (i == 0) TextAlign.Start else TextAlign.End, maxLines = 1)
    }
}

// ---------- 改数字 ----------

/** 改一个数。加减多少，看单子上印几位小数。[weighed] 是那天他自己也称过体重。 */
@Composable
private fun NumberSheet(metric: Metric, test: BodyTest?, weighed: Boolean, onDismiss: () -> Unit, onSave: (Double?) -> Unit) = Sheet("改${metric.label}", onDismiss) { close ->
    val old = remember { test?.get(metric) }
    var text by rememberSaveable { mutableStateOf(old?.let { formatNumber(abs(it)) }.orEmpty()) }
    var less by rememberSaveable { mutableStateOf(old == null || old < 0) }
    val value = text.toDoubleOrNull()?.let { if (metric.isTarget && less && it != 0.0) -it else it }
    val valid = value != null && value in metric.possible
    if (metric.isTarget) Segmented(listOf("要加", "要减"), if (less) 1 else 0) { less = it == 1 }
    NumberField("改成", metric.unit, text, when (metric.digits) { 0 -> 1.0; 1 -> .1; else -> .01 }, { text = it }, decimal = metric.digits > 0, from = test?.range(metric)?.start ?: metric.possible.start.coerceAtLeast(0.0))
    if (text.isNotEmpty() && !valid) Warn(
        if (metric.isTarget) "最多填 ${formatNumber(if (less) -metric.possible.start else metric.possible.endInclusive)} ${metric.unit}。"
        else "${metric.label}填 ${formatNumber(metric.possible.start)} 到 ${formatNumber(metric.possible.endInclusive)}${if (metric.unit.isEmpty()) "" else " ${metric.unit}"}。",
    )
    else {
        // 改完就算核对过，不再问。打错一位的话，只有这时候看得出来
        if (value != null && value != old) test?.clash(metric, value)?.let { Warn("和单子上别的数对不上：$it") }
        if (metric == Metric.WEIGHT) Hint(if (weighed) "体重曲线里这天是你自己称的，不会跟着改。" else "体重曲线里这天的也会跟着改。")
    }
    PrimaryButton("保存", enabled = valid) { onSave(value); close() }
    // 体重是每份都要有的
    if (old != null && metric != Metric.WEIGHT) SecondaryButton("单子上没有这个数", Modifier.fillMaxWidth()) { onSave(null); close() }
}

/** 改一段身体的三个数，空着就是单子上没有。 */
@Composable
private fun LimbSheet(limb: Limb, test: BodyTest?, onDismiss: () -> Unit, onSave: (Map<String, Double?>) -> Unit) = Sheet("改${limb.label}", onDismiss) { close ->
    val fields = listOf(Triple(limb.muscle, "肌肉", "kg"), Triple(limb.fat, "脂肪", "kg"), Triple(limb.fatPercent, "占比", "%"))
    val texts = fields.map { (key) -> key to rememberSaveable(key) { mutableStateOf(test?.values?.get(key)?.let(::formatNumber).orEmpty()) } }
    fields.forEachIndexed { i, (_, label, unit) -> NumberField(label, unit, texts[i].second.value, .1, { texts[i].second.value = it }) }
    val valid = texts.all { (key, text) -> text.value.isEmpty() || text.value.toDoubleOrNull()?.let { it <= if (key == limb.fatPercent) 80.0 else 100.0 } == true }
    if (valid) Hint("占比是${limb.label}里脂肪占多少。单子上没有的就空着。") else Warn("肌肉和脂肪填 0 到 100 kg，占比填 0 到 80。")
    PrimaryButton("保存", enabled = valid) { onSave(texts.associate { (key, text) -> key to text.value.toDoubleOrNull() }); close() }
}
