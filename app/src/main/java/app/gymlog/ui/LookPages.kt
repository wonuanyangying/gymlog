package app.gymlog.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import app.gymlog.data.*
import app.gymlog.data.Look as ExerciseLook
import app.gymlog.system.*
import java.io.File
import java.io.IOException
import java.time.LocalDate
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val LocalCoach = staticCompositionLocalOf<LookWork?> { null }

@Composable
internal fun WithCoach(store: Store, content: @Composable () -> Unit) {
    val coach = Coach.configured
    if (coach == null) { content(); return }
    val app = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val work = remember(store) { LookWork(app, store, coach, scope) }
    LifecycleStartEffect(work) {
        work.enterForeground(scope)
        onStopOrDispose { work.leaveForeground() }
    }
    // 整个界面没了，活也停了，别留着服务空转
    DisposableEffect(work) { onDispose { LookService.stop(app) } }
    CompositionLocalProvider(LocalCoach provides work, content = content)
}

/** 出结果的那一刻说一声。这时他多半在练，今天页滚在中间，看不见最上面的提醒。 */
@Composable
internal fun LookNews(store: Store, nav: Nav) {
    if (LocalCoach.current == null) return
    val context = LocalContext.current
    val news = store.data.looks.filter { it.isNews(System.currentTimeMillis()) }
    // 刚打开就有的那几条，今天页上已经写着，不用再弹
    val told = remember { news.mapTo(HashSet()) { it.id } }
    LifecycleStartEffect(news.map { it.id }) {
        val page = nav.stack.lastOrNull()?.value
        val fresh = news.filter { it.id !in told && page != it.page && page != it.listPage }
        told.clear()
        news.mapTo(told) { it.id }
        fresh.firstOrNull()?.let { context.toast(if (it.state == LookState.DONE) "${store.data.newsText(it)}，在今天页最上面" else "${it.news.substringBefore("：")}，原因在今天页最上面") }
        onStopOrDispose { }
    }
}

/** 结果在哪一页，和同一类的都列在哪一页。 */
internal val ExerciseLook.page: Page get() = when (kind) { LookKind.MOVE -> Page.Look(id); LookKind.BODY -> Page.BodyTest(id); LookKind.ADVICE -> Page.Advice(id) }
internal val ExerciseLook.listPage: Page get() = when (kind) { LookKind.MOVE -> Page.Looks(exerciseId); LookKind.BODY -> Page.BodyTests; LookKind.ADVICE -> Page.Advices }

internal fun lookSeconds(ms: Long) = (ms / 1000.0).roundToLong()

internal fun String.lookDate(today: LocalDate): String {
    val day = runCatching { LocalDate.parse(this) }.getOrNull() ?: return "日期不详"
    return when (day) { today -> "今天"; today.minusDays(1) -> "昨天"; else -> day.monthDay() }
}

/** 等结果、没成时说的话。动作、体测单、健身报告共用一套界面，只有话不一样。[unit] 是“前面还有 2 段”的“段”，[quit] 是半路不要了点的那个，[stop] 是点了以后问的，[deleted] 说删掉以后会怎样，[failed] 是没成的那块的标题，空着就用日期。 */
private class LookWords(val preparing: String, val queued: String, val looking: String, val wait: String, val unit: String, val quit: String, val stop: String, val deleted: String, val failed: String? = null)

private val LookKind.words get() = when (this) {
    LookKind.MOVE -> LookWords(
        "正在整理画面", "前一段还在看，看完就发这段。可以先回去练。", "AI 正在看", "一般要一到三分钟。可以先回去练，看完会告诉你。", "段",
        "不看了", "不看这段了？", "这次的记录和截下来的画面会一起删除。",
    )
    LookKind.BODY -> LookWords(
        "正在整理照片", "前一份还没好，好了就发这张。可以先去忙别的。", "AI 正在读数", "一般不到一分钟。可以先去忙别的，读好会告诉你。", "份",
        "不读了", "不读这张了？", "这次的记录会删掉，相册里的照片还在。", "没读成",
    )
    LookKind.ADVICE -> LookWords(
        "正在整理材料", "前一份还没好，好了就写这份。可以先去忙别的。", "AI 正在写", "一般一两分钟。可以先去忙别的，写好会告诉你。", "份",
        "不写了", "不写这份了？", "这次的记录会删掉。想要的时候可以再出，不然过四周再提醒你。", "没写成",
    )
}

/** 正在办的和没办成的，一条一块，排着队的在正在看的下面。[onDelete] 是半路不要了，或者点了“删除记录”，先问一句再删，见 [ConfirmDelete]。 */
@Composable
internal fun PendingLooks(store: Store, work: LookWork, looks: List<ExerciseLook>, today: LocalDate, onDelete: (ExerciseLook) -> Unit) {
    looks.filter { it.busy }.sortedBy { it.state == LookState.SENDING }.forEach { look -> key(look.id) { BusyLook(look, work.progress[look.id]) { onDelete(look) } } }
    val failed = looks.filter { it.state == LookState.FAILED }
    // 在这里看到了，今天页就不用再说。锁着屏时页面也会重画，那不算看到
    LifecycleStartEffect(failed) {
        failed.filter { !it.read }.forEach { store.replaceLook(it, it.copy(read = true)) }
        onStopOrDispose { }
    }
    failed.forEach { look -> key(look.id) {
        val date = look.date.lookDate(today)
        val title = look.kind.words.failed
        Section(title ?: date) {
            if (title != null) Hint(date)
            Text(look.error, style = Type.body)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (look.retryable) SecondaryButton("再发一次") { work.retry(look) }
                Link("删除记录") { onDelete(look) }
            }
        }
    } }
}

/** 刚出的结果，还没点开过。人就在这一页等着的话，不能只是悄悄多出一行。 */
@Composable
internal fun FreshLooks(data: AppData, looks: List<ExerciseLook>, nav: Nav) = looks.filter { it.state == LookState.DONE && !it.read }.take(2).forEach { look ->
    Notice(data.newsText(look), trailing = { PageButton(if (data.testDoubts(look).isEmpty()) "去看" else "去核对") { nav.open(look.page) } })
}

/** [sent] 是发到哪一步了，见 [LookWork.progress]。 */
@Composable
private fun BusyLook(look: ExerciseLook, sent: Int?, onStop: () -> Unit) {
    val words = look.kind.words
    if (look.state == LookState.SENDING) {
        // 只有视频要截画面，照片和材料早就存好了
        val n = sent?.takeIf { it < 0 || look.kind == LookKind.MOVE } ?: LookWork.PREPARING
        if (n == LookWork.QUEUED) Section("排队中") {
            Text(words.queued, style = Type.body)
            Link(words.quit, onClick = onStop)
        } else Section(when (n) {
            LookWork.PREPARING -> words.preparing
            LookWork.POSTING -> "正在发送"
            else -> "正在截画面 $n/${look.frameCount}"
        }) {
            val progress = if (n >= 0) (n.toFloat() / look.frameCount.coerceAtLeast(1)).coerceIn(0f, 1f) else null
            LinearProgressIndicator(if (progress == null) Modifier.progressSemantics() else Modifier.progressSemantics(progress), progress)
            Link(words.quit, onClick = onStop)
        }
    } else Section(words.looking) {
        Text(words.wait, style = Type.body)
        if (look.state == LookState.WAITING && look.ahead > 0) Hint("前面还有 ${look.ahead} ${words.unit}在排队。")
        if (look.error.isNotBlank()) Hint(look.error)
        Link(words.quit, onClick = onStop)
    }
}

/** 不看了、删记录以前问一句。 */
@Composable
internal fun ConfirmDelete(look: ExerciseLook, onDismiss: () -> Unit, onConfirm: () -> Unit) =
    Confirm(if (look.busy) look.kind.words.stop else "删除这条记录？", look.kind.words.deleted, "确认删除", onDismiss, onConfirm)

@Composable
fun LooksPage(store: Store, today: LocalDate, exerciseId: String, nav: Nav) {
    val work = LocalCoach.current ?: return
    val data = store.data
    val exercise = remember(data.plan, data.sessions, exerciseId) { data.detailExercise(exerciseId) }
    val records = data.looks.filter { it.exerciseId == exerciseId }
    val active = records.filter { it.busy }
    val scroll = rememberScrollState()
    LaunchedEffect(active.firstOrNull()?.id) { if (active.isNotEmpty()) scroll.scrollTo(0) }
    var deleting by remember { mutableStateOf<ExerciseLook?>(null) }
    SubPage("让 AI 看看我的动作", nav::back) {
        Column(Modifier.verticalScroll(scroll).padding(horizontal = Margin).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (active.isEmpty()) {
                Section("怎么拍${exercise.name}") {
                    Text("手机放稳，从侧面或斜前方拍，全身和器械都入镜。", style = Type.body)
                    Text("拍两三下就够了。", style = Type.body)
                    Text("找个光线亮一点的地方。", style = Type.body)
                }
                VideoForm(exercise, today, work)
            }
            PendingLooks(store, work, records, today) { deleting = it }
            val past = records.filter { it.state == LookState.DONE }
            if (past.isNotEmpty()) LongSection("以前看过的", past.size, 8, "次") { shown ->
                past.take(shown).forEach { look ->
                    Line()
                    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "看完整结论") { nav.open(Page.Look(look.id)) }
                        .padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val cover = savedPicture(store.lookFiles.frame(look.id, 0), sample = 4)
                        if (cover != null) Image(cover, null, Modifier.size(52.dp).clip(FieldShape), contentScale = ContentScale.Crop)
                        Column(Modifier.weight(1f)) {
                            Hint(look.date.lookDate(today))
                            Text(look.result?.summary.orEmpty(), style = Type.item)
                        }
                        Link("删除") { deleting = look }
                    }
                }
            }
        }
    }
    deleting?.let { look ->
        ConfirmDelete(look, { deleting = null }) {
            deleting = null
            store.removeLook(look.id)
        }
    }
}

@Composable
private fun VideoForm(exercise: Exercise, today: LocalDate, work: LookWork) {
    val context = LocalContext.current
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var start by rememberSaveable { mutableLongStateOf(-1L) }
    var note by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var preview by remember(selected) { mutableStateOf<ClipPreview?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val pick = rememberPicker(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { selected = uri.toString(); start = -1L; attempt++ }
    }
    val choose = {
        if (ActivityResultContracts.PickVisualMedia.isPhotoPickerAvailable(context))
            pick(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
        else context.toast("这台手机还没有系统相册选择器，请先更新系统组件。")
    }
    LaunchedEffect(selected, attempt) {
        message = ""
        preview = null
        val uri = selected ?: return@LaunchedEffect
        try {
            val clip = withContext(Dispatchers.IO) { previewClip(context, Uri.parse(uri)) }
            if (start < 0) start = middleOfClip(clip.duration)
            preview = clip
        } catch (e: IOException) {
            message = (e as? VideoProblem)?.hint ?: "手机读不了这段视频。确认视频还在，再选一次。"
        }
    }
    Block {
        if (selected == null) PrimaryButton("选一段视频", onClick = choose)
        else SecondaryButton("换一段视频", Modifier.fillMaxWidth(), onClick = choose)
        if (selected != null && preview == null && message.isEmpty()) Hint("正在读取视频", Modifier.padding(top = 10.dp))
        if (message.isNotEmpty()) {
            Hint(message, Modifier.padding(top = 10.dp))
            if (preview == null) Link("再读一次") { attempt++ }
        }
        preview?.let { clip ->
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (clip.duration > LOOK_WINDOW_MS) ClipStrip(clip, start) { start = it }
                else {
                    Image(clip.strip.first().asImageBitmap(), "选中的视频画面", Modifier.fillMaxWidth().height(116.dp).clip(FieldShape))
                    Hint("整段 ${lookSeconds(clip.duration)} 秒都会看。")
                }
                Text("想让 AI 特别看哪里", style = Type.item)
                TextBox("想让 AI 特别看哪里", note, "可以不填，最多 200 字") { note = it.lookNote() }
                Hint("只发这几秒里截出来的画面，不发视频。动作名称、要领和备注会一起带上。画面经过你自己的谷歌机器，交给谷歌的 AI 看，看完就删。")
                PrimaryButton("发给 AI 看") {
                    val uri = selected ?: return@PrimaryButton
                    try {
                        if (work.send(exercise, today, Uri.parse(uri), clip.duration, start, note)) {
                            selected = null; preview = null; note = ""
                        }
                    } catch (e: VideoProblem) { message = e.hint }
                }
            }
        }
    }
}

@Composable
private fun ClipStrip(clip: ClipPreview, start: Long, choose: (Long) -> Unit) {
    val limit = clip.duration - LOOK_WINDOW_MS
    val position by rememberUpdatedState(start)
    val change by rememberUpdatedState(choose)
    Hint("左右拖动，选要看的 12 秒")
    BoxWithConstraints(Modifier.fillMaxWidth().height(60.dp).clip(FieldShape)
        .semantics {
            contentDescription = "看哪 12 秒"
            progressBarRangeInfo = ProgressBarRangeInfo(start.toFloat(), 0f..limit.toFloat())
            setProgress { change(it.toLong().coerceIn(0, limit)); true }
        }
        .pointerInput(clip) { detectTapGestures { change((it.x / size.width * clip.duration - LOOK_WINDOW_MS / 2).toLong().coerceIn(0, limit)) } }
        .pointerInput(clip) {
            var cursor = 0.0
            detectHorizontalDragGestures(onDragStart = { cursor = position.toDouble() }) { event, delta ->
                event.consume()
                cursor = (cursor + delta.toDouble() / size.width * clip.duration).coerceIn(0.0, limit.toDouble())
                change(cursor.toLong())
            }
        }) {
        Row(Modifier.fillMaxSize()) {
            clip.strip.forEach { Image(it.asImageBitmap(), null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop) }
        }
        Box(Modifier.offset(x = maxWidth * (start.toFloat() / clip.duration)).width(maxWidth * (LOOK_WINDOW_MS.toFloat() / clip.duration))
            .fillMaxHeight().border(3.dp, MiuixTheme.colorScheme.primary, FieldShape))
    }
    Hint("第 ${lookSeconds(start)} 秒到第 ${lookSeconds(start + LOOK_WINDOW_MS)} 秒")
}

@Composable
internal fun savedPicture(file: File, sample: Int = 1, crop: LookCrop? = null): ImageBitmap? = key(file, sample, crop) {
    produceState<ImageBitmap?>(null) {
        value = withContext(Dispatchers.IO) {
            val frame = file.readLookBitmap(BitmapFactory.Options().apply { inSampleSize = sample })
            frame?.let {
                val box = crop.inFrame(it.width, it.height)
                val part = Bitmap.createBitmap(it, box.left, box.top, box.width, box.height)
                if (part !== it) it.recycle()
                part.asImageBitmap()
            }
        }
    }.value
}

@Composable
fun LookPage(store: Store, id: String, today: LocalDate, onBack: () -> Unit) {
    val look = store.data.looks.firstOrNull { it.id == id }
    val result = look?.result
    var enlarged by remember { mutableStateOf<File?>(null) }
    LaunchedEffect(id, result) { if (look != null && result != null && !look.read) store.replaceLook(look, look.copy(read = true)) }
    SubPage(look?.move ?: "动作结论", onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Margin).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (look == null || result == null) { Block { Hint("这条记录已经没有了。") }; return@Column }
            Block {
                val training = LocalHues.current.training
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (result.canJudge && result.fix.isEmpty()) Icon(Icons.Filled.Check, "没看出要改的地方",
                        Modifier.size(30.dp).background(training.soft, CircleShape).padding(5.dp), tint = training.onSoft)
                    Text(result.summary, style = Type.heading)
                }
                if (result.canJudge && result.fix.isNotEmpty()) Text("有 ${result.fix.size} 处要改", style = Type.item, color = training.onSoft)
                if (result.seen == "partly" && result.sameMove) Hint("这段只能看清一部分。")
                Hint(listOfNotNull(look.date.lookDate(today), result.reps?.let { "看到了 $it 次" }).joinToString(" · "))
            }
            if (result.canJudge) Section("要改的") {
                if (result.fix.isEmpty()) Text("没看出要改的地方", style = Type.body)
                result.fix.forEachIndexed { i, fix ->
                    if (i != 0) Line(Modifier.padding(vertical = 12.dp))
                    FixAdvice(store.lookFiles, look, fix) { enlarged = it }
                }
            }
            if (result.canJudge) ResultLines("做得对的", result.good)
            ResultLines("看不清的", result.unsure)
            ResultLines("下次这样拍", listOf(result.film).filter { it.isNotBlank() })
            Hint("AI 也会看错，拿不准就问教练；哪里疼先停下来。")
        }
    }
    enlarged?.let { file -> PictureSheet("当时的完整画面", file, "双指放大完整画面", "收起画面") { enlarged = null } }
}

/** 双指能放大、能拖着看的一张图。[label] 只念给读屏听。 */
@Composable
internal fun PictureSheet(title: String, file: File, label: String, action: String, onDismiss: () -> Unit) = PictureSheet(title, savedPicture(file), label, action, onDismiss)

@Composable
internal fun PictureSheet(title: String, image: ImageBitmap?, label: String, action: String, onDismiss: () -> Unit) = Sheet(title, onDismiss) { close ->
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    if (image != null) Box(Modifier.fillMaxWidth().height(360.dp).clip(FieldShape).pointerInput(image) {
        detectTransformGestures { _, pan, zoom, _ ->
            scale = (scale * zoom).coerceIn(1f, 4f)
            val x = size.width * (scale - 1) / 2
            val y = size.height * (scale - 1) / 2
            offset = Offset((offset.x + pan.x).coerceIn(-x, x), (offset.y + pan.y).coerceIn(-y, y))
        }
    }) {
        Image(image, label, Modifier.fillMaxSize().graphicsLayer {
            scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
        })
    }
    Hint("用两根手指放大，再拖着看别处。")
    SecondaryButton(action, Modifier.fillMaxWidth(), close)
}

@Composable
private fun FixAdvice(files: LookFiles, look: ExerciseLook, fix: LookFix, open: (File) -> Unit) {
    val index = fix.frame(look.frameCount)
    val training = LocalHues.current.training
    val words: @Composable () -> Unit = {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (fix.level == "must") Text("先改这个", Modifier.background(training.soft, FieldShape).padding(horizontal = 8.dp, vertical = 2.dp),
                style = Type.small, color = training.onSoft)
            if (fix.title.isNotBlank()) Text(fix.title, style = Type.item)
        }
        if (fix.what.isNotBlank()) Text(fix.what, style = Type.body)
    }
    if (index == null) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { words() }
    else {
        val file = files.frame(look.id, index)
        val picture: @Composable () -> Unit = {
            val image = savedPicture(file, crop = look.crop)
            val time = "第 ${lookSeconds(index * FRAME_STEP_MS)} 秒"
            Column(Modifier.width(112.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (image == null) Hint(if (file.isFile) "正在读取画面" else "这台手机上没有当时的画面")
                else Image(image, "放大${time}的完整画面", Modifier.fillMaxWidth()
                    .height((112.dp * (image.height.toFloat() / image.width)).coerceIn(48.dp, 160.dp))
                    .clip(FieldShape).background(MiuixTheme.colorScheme.secondaryContainer).clickable { open(file) }, contentScale = ContentScale.Fit)
                Hint(time)
            }
        }
        if (LocalDensity.current.fontScale >= 1.3f) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { picture(); words() }
        else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            picture()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) { words() }
        }
    }
    if (fix.how.isNotBlank()) Column(Modifier.fillMaxWidth().padding(top = 8.dp).background(training.soft, FieldShape).padding(12.dp)) {
        Text("怎么改", style = Type.small, color = training.onSoft)
        Text(fix.how, style = Type.item, color = training.onSoft)
    }
}

@Composable
private fun ResultLines(title: String, lines: List<String>) {
    if (lines.isNotEmpty()) Section(title) { lines.forEach { Text(it, style = Type.body) } }
}
