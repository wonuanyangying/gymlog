package app.gymlog.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import kotlin.math.roundToInt

/** 一次最多发这么长。 */
const val MAX_LOOK_MS = 30_000L
const val FRAME_STEP_MS = 250L
const val MAX_FRAMES = (MAX_LOOK_MS / FRAME_STEP_MS).toInt()
const val LOOK_DAY_MS = 24 * 60 * 60 * 1000L
const val USE_GRIDS = true
const val MAX_LOOK_NOTE = 200
const val MAX_LOOK_GUIDE = 4000

/** 备注里可以有表情，截到字数上限时要留下完整的字。 */
private fun String.firstChars(limit: Int): String =
    if (length <= limit) this else substring(0, offsetByCodePoints(0, minOf(limit, codePointCount(0, length))))

fun String.lookNote() = firstChars(MAX_LOOK_NOTE)

/** 视频里选中的一段，从第几毫秒到第几毫秒。拖到头时带着另一头一起走，总长不超过三十秒，也不短到看不出一下。 */
data class Span(val start: Long, val end: Long) {
    val length get() = end - start
    private fun least(duration: Long) = minOf(2000, duration)

    fun startAt(ms: Long, duration: Long): Span = ms.coerceIn(0, end - least(duration)).let { Span(it, minOf(end, it + MAX_LOOK_MS)) }
    fun endAt(ms: Long, duration: Long): Span = ms.coerceIn(start + least(duration), duration).let { Span(maxOf(start, it - MAX_LOOK_MS), it) }
    fun movedTo(ms: Long, duration: Long): Span = ms.coerceIn(0, duration - length).let { Span(it, it + length) }
}

/** 三十秒以内的整段都选上，更长的先选正中间三十秒。 */
fun defaultSpan(duration: Long): Span = ((duration - MAX_LOOK_MS).coerceAtLeast(0) / 2).let { Span(it, minOf(duration, it + MAX_LOOK_MS)) }
fun frameTimes(length: Long): List<Long> = (0L until length.coerceIn(0, MAX_LOOK_MS) step FRAME_STEP_MS).toList()
fun frameSeconds(index: Int) = index * FRAME_STEP_MS / 1000.0

@Serializable
enum class LookState { SENDING, WAITING, LOOKING, DONE, FAILED }

/** 让 AI 做什么：看一段动作，读一张体测单，写一份健身报告。发送、排队、重发都走同一条路。 */
@Serializable
enum class LookKind { MOVE, BODY, ADVICE }

@Serializable
data class Look(
    val id: String, val date: String, val exerciseId: String, val move: String, val sentAt: Long,
    val note: String = "", val startMs: Long = 0, val frameCount: Int = 0,
    val state: LookState = LookState.SENDING, val error: String = "", val retryable: Boolean = false,
    val result: LookResult? = null, val read: Boolean = false, val ahead: Int = 0,
    val crop: LookCrop? = null,
    val kind: LookKind = LookKind.MOVE,
    val body: BodyTest? = null,
    val advice: Advice? = null,
) {
    val polling get() = state == LookState.WAITING || state == LookState.LOOKING
    /** 还没有结果：正在发、排着队或者正在看。 */
    val busy get() = state == LookState.SENDING || polling
    val needsFrames get() = polling || state == LookState.SENDING || retryable
    fun failed(why: String, retry: Boolean = false) = copy(state = LookState.FAILED, error = why, retryable = retry, read = false)
    fun retry() = copy(state = LookState.SENDING, error = "", retryable = false, read = false)

    /** 截下来的画面最多留一天，过了就不能再发。 */
    fun onForeground(now: Long): Look =
        if (needsFrames && sentAt <= now - LOOK_DAY_MS) failed("已经过了 24 小时。" + when (kind) { LookKind.MOVE -> "选一段视频重新发吧。"; LookKind.BODY -> "重新选照片发一次吧。"; LookKind.ADVICE -> "重新出一份吧。" }) else this

    fun onPollError(status: Int, why: String) = if (status == 404) failed(why, retry = true) else copy(error = why)

    /** 他还不知道的结果：看完了没点开，或者没看成。隔了一天的失败不再提。 */
    fun isNews(now: Long) = !read && (state == LookState.DONE || state == LookState.FAILED && sentAt > now - LOOK_DAY_MS)
    /** 今天页写的话。体测单的结果另外说，见 [AppData.newsText]。 */
    val news get() = when (kind) {
        LookKind.MOVE -> if (state == LookState.DONE) "AI 看完了你的$move" else "${move}那段没看成：$error"
        LookKind.BODY -> if (state == LookState.DONE) "体测单读好了" else "体测单没读成：$error"
        LookKind.ADVICE -> if (state == LookState.DONE) "你的健身报告写好了" else "健身报告没写成：$error"
    }

    /** 只认问的那一个编号，迟来的答复不能改掉另一条记录。 */
    fun withReply(reply: JsonObject): Look {
        if (reply.string("id") != id || !(polling || state == LookState.SENDING)) return this
        return when (reply.string("state")) {
            "waiting" -> copy(state = LookState.WAITING, error = "", ahead = (reply["ahead"] as? JsonPrimitive)?.intOrNull?.coerceAtLeast(0) ?: 0)
            "looking" -> copy(state = LookState.LOOKING, error = "", ahead = 0)
            // 额度用完、超时这些不怪视频，画面留着，过会儿还能再发
            "failed" -> failed(reply.string("error").ifBlank { when (kind) { LookKind.MOVE -> "这段没看成，换个角度再拍一次吧。"; LookKind.BODY -> "这张没读成，再发一次试试。"; LookKind.ADVICE -> "这次没写成，再出一次试试。" } }, retry = true)
            "done" -> (reply["result"] as? JsonObject)?.let(::finished) ?: failed("AI 没有传回结论，再发一次试试。", retry = true)
            else -> this
        }
    }
}

private fun Look.finished(result: JsonObject): Look {
    val done = copy(state = LookState.DONE, read = false, error = "")
    return when (kind) {
        LookKind.MOVE -> done.copy(result = readLookResult(result, frameCount))
        LookKind.BODY -> readBodyTest(result, date)?.let { done.copy(body = it) } ?: failed(bodyProblem(result))
        LookKind.ADVICE -> runCatching { AppJson.decodeFromJsonElement(Advice.serializer(), result) }.getOrNull()?.tidy()?.takeIf { it.headline.isNotBlank() }
            ?.let { done.copy(advice = it) } ?: failed("这次没写完整，再出一次试试。", retry = true)
    }
}

/** 今天页上先说看完的，再说没看成的。最多两条，别把今天要练的挤下去。 */
fun List<Look>.news(now: Long): List<Look> = filter { it.isNews(now) }.sortedBy { it.state != LookState.DONE }.take(2)

@Serializable
data class LookFix(
    val title: String = "", @SerialName("when") val seconds: Double? = null,
    val what: String = "", val how: String = "", val level: String = "better",
) {
    fun frame(count: Int): Int? = seconds?.takeIf { it.isFinite() && it >= 0 && it < frameSeconds(count.coerceIn(0, MAX_FRAMES)) }
        ?.let { (it * 1000 / FRAME_STEP_MS).roundToInt().coerceIn(0, count - 1) }
}

@Serializable
data class LookResult(
    val seen: String = "no", @SerialName("same_move") val sameMove: Boolean = true,
    val other: String = "", val reps: Int? = null, val summary: String = "",
    val good: List<String> = emptyList(), val fix: List<LookFix> = emptyList(),
    val unsure: List<String> = emptyList(), val film: String = "",
) {
    val canJudge get() = seen != "no" && sameMove
}

private fun JsonObject.string(key: String) =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.firstChars(1000).orEmpty()

private fun JsonObject.lines(key: String) = (this[key] as? JsonArray).orEmpty()
    .mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.trim()?.firstChars(1000)?.ifBlank { null } }
    .distinct().take(24)

/** 看不清、不对题，别把同一份答复里顺带写的“动作建议”也当成真的。 */
fun readLookResult(json: JsonObject, count: Int): LookResult {
    val seen = json.string("seen").takeIf { it in listOf("full", "partly") } ?: "no"
    val same = (json["same_move"] as? JsonPrimitive)?.booleanOrNull ?: true
    val other = json.string("other")
    val visible = seen != "no" && same
    val fixes = if (!visible) emptyList() else (json["fix"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { item ->
        val t = (item["when"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() && it >= 0 && it < frameSeconds(count.coerceIn(0, MAX_FRAMES)) }
        LookFix(item.string("title"), t, item.string("what"), item.string("how"), if (item.string("level") == "must") "must" else "better")
            .takeIf { it.title.isNotEmpty() || it.what.isNotEmpty() || it.how.isNotEmpty() }
    }.distinct().sortedBy { it.level != "must" }.take(24)
    val summary = when {
        seen == "no" -> "这段画面看不清，没法判断动作。"
        !same -> if (other.isBlank()) "拍到的不是这个动作。" else "拍到的像是${other}，和选的动作不一样。"
        else -> json.string("summary").ifBlank {
            fixes.firstOrNull()?.run { title.ifBlank { how.ifBlank { what } } } ?: "AI 没有写一句话结论。"
        }
    }
    return LookResult(seen, same, other, (json["reps"] as? JsonPrimitive)?.intOrNull?.takeIf { visible && it in 0..1000 },
        summary, if (visible) json.lines("good") else emptyList(), fixes, json.lines("unsure"), json.string("film"))
}

private fun Guide.lookText(): String = listOf("准备" to setup, "步骤" to steps, "标准" to standard, "常见错误" to mistakes)
    .mapNotNull { (name, lines) -> lines.filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }?.joinToString("\n", prefix = "$name\n") }
    .joinToString("\n\n")

fun lookGuide(exercise: Exercise): String = ExerciseLibrary.find(exercise.id, exercise.name)?.lookText().orEmpty()
    .ifBlank { exercise.guide?.lookText().orEmpty() }.ifBlank { exercise.cues.joinToString("\n") }.firstChars(MAX_LOOK_GUIDE)

/** 体测单的结果说成一句话：记下了哪几个数，或者有几个要核对。 */
fun AppData.newsText(look: Look): String {
    val test = look.body ?: return look.news
    val doubts = testDoubts(look).size
    if (doubts > 0) return "体测单读好了，有 $doubts 个数字要你核对"
    return "体测记好了：" + listOf(Metric.FAT_PERCENT, Metric.MUSCLE, Metric.WEIGHT).mapNotNull { m -> test[m]?.let { "${m.label} ${m.text(it)}${if (m.unit == "%") "%" else " ${m.unit}"}" } }.joinToString("，")
}

data class LookFrame(val seconds: Double, val jpg: String)

fun bodyRequest(look: Look, frames: List<LookFrame>): JsonObject = buildJsonObject {
    put("id", look.id)
    put("kind", "body")
    putJsonArray("frames") { frames.forEach { addJsonObject { put("t", it.seconds); put("jpg", it.jpg) } } }
}

fun adviceRequest(look: Look, material: String): JsonObject = buildJsonObject {
    put("id", look.id)
    put("kind", "advice")
    put("material", material)
}

/** [video] 是压小的整段视频。截图也带着，给打不开视频的 AI 看；手机没压成视频的，就只发截图。 */
fun lookRequest(look: Look, guide: String, frames: List<LookFrame>, grid: String?, video: String? = null): JsonObject = buildJsonObject {
    put("id", look.id)
    if (video != null) { put("kind", "video"); put("video", video) }
    put("move", look.move)
    put("note", look.note.lookNote())
    put("guide", guide.firstChars(MAX_LOOK_GUIDE))
    if (grid != null) put("grid", grid)
    put("duration", frameSeconds(look.frameCount)) // 最后一张大图里后几格的秒数，光看每张图的开头推不出来
    putJsonArray("frames") { frames.forEach { addJsonObject { put("t", it.seconds); put("jpg", it.jpg) } } }
}
