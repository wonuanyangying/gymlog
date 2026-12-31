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
        val polling = scope.launch { work.watch() }
        onStopOrDispose { polling.cancel(); work.leaveForeground() }
    }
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
    LaunchedEffect(news.map { it.id }) {
        val page = nav.stack.lastOrNull()?.value
        val fresh = news.filter { it.id !in told && page != Page.Looks(it.exerciseId) && page != Page.Look(it.id) }
        told.clear()
        news.mapTo(told) { it.id }
        fresh.firstOrNull()?.let { context.toast(if (it.state == LookState.DONE) "${it.news}，在今天页最上面" else "${it.move}那段没看成，原因在今天页最上面") }
    }
}

internal fun lookSeconds(ms: Long) = (ms / 1000.0).roundToLong()

internal fun String.lookDate(today: LocalDate): String {
    val day = runCatching { LocalDate.parse(this) }.getOrNull() ?: return "日期不详"
    return when (day) { today -> "今天"; today.minusDays(1) -> "昨天"; else -> day.monthDay() }
}

@Composable
fun LooksPage(store: Store, today: LocalDate, exerciseId: String, nav: Nav) {
    val work = LocalCoach.current ?: return
    val data = store.data
    val exercise = remember(data.plan, data.sessions, exerciseId) { data.detailExercise(exerciseId) }
    val records = data.looks.filter { it.exerciseId == exerciseId }
    val active = records.filter { it.state == LookState.SENDING || it.polling }
    val scroll = rememberScrollState()
    LaunchedEffect(active.firstOrNull()?.id) { if (active.isNotEmpty()) scroll.scrollTo(0) }
    val failed = records.filter { it.state == LookState.FAILED }
    // 在这里看到了，今天页就不用再说
    LaunchedEffect(failed) { failed.filter { !it.read }.forEach { store.replaceLook(it, it.copy(read = true)) } }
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
            active.forEach { look -> key(look.id) {
                if (look.state == LookState.SENDING) {
                    val n = work.progress[look.id] ?: LookWork.PREPARING
                    if (n == LookWork.QUEUED) Section("排队中") {
                        Text("前一段还在看，看完就发这段。可以先回去练。", style = Type.body)
                        Link("不看了") { deleting = look }
                    } else Section(when (n) {
                        LookWork.PREPARING -> "正在整理画面"
                        LookWork.POSTING -> "正在发送"
                        else -> "正在截画面 $n/${look.frameCount}"
                    }) {
                        val progress = if (n >= 0) (n.toFloat() / look.frameCount.coerceAtLeast(1)).coerceIn(0f, 1f) else null
                        LinearProgressIndicator(if (progress == null) Modifier.progressSemantics() else Modifier.progressSemantics(progress), progress)
                        Link("不看了") { deleting = look }
                    }
                } else Section("AI 正在看") {
                    Text("一般要一到三分钟。可以先回去练，看完会告诉你。", style = Type.body)
                    if (look.state == LookState.WAITING && look.ahead > 0) Hint("前面还有 ${look.ahead} 段在排队。")
                    if (look.error.isNotBlank()) Hint(look.error)
                    Link("不看了") { deleting = look }
                }
            } }
            failed.forEach { look -> key(look.id) {
                Section(look.date.lookDate(today)) {
                    Text(look.error, style = Type.body)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (look.retryable) SecondaryButton("再发一次") { work.retry(look) }
                        Link("删除记录") { deleting = look }
                    }
                }
            } }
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
        Confirm(if (look.state == LookState.SENDING || look.polling) "不看这段了？" else "删除这条记录？", "这次的记录和截下来的画面会一起删除。", "确认删除", { deleting = null }) {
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
private fun savedPicture(file: File, sample: Int = 1, crop: LookCrop? = null): ImageBitmap? = key(file, sample, crop) {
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
    enlarged?.let { file ->
        Sheet("当时的完整画面", { enlarged = null }) { close ->
            val image = savedPicture(file)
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
                Image(image, "双指放大完整画面", Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
                })
            }
            SecondaryButton("收起画面", Modifier.fillMaxWidth(), close)
        }
    }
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
