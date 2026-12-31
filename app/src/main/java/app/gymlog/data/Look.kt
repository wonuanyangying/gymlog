package app.gymlog.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import kotlin.math.roundToInt

const val LOOK_WINDOW_MS = 12_000L
const val FRAME_STEP_MS = 250L
const val MAX_FRAMES = 48
const val LOOK_DAY_MS = 24 * 60 * 60 * 1000L
const val USE_GRIDS = true
const val MAX_LOOK_NOTE = 200
const val MAX_LOOK_GUIDE = 4000

/** 备注里可以有表情，截到字数上限时要留下完整的字。 */
private fun String.firstChars(limit: Int): String =
    if (length <= limit) this else substring(0, offsetByCodePoints(0, minOf(limit, codePointCount(0, length))))

fun String.lookNote() = firstChars(MAX_LOOK_NOTE)

fun middleOfClip(duration: Long) = (duration - LOOK_WINDOW_MS).coerceAtLeast(0) / 2
fun frameTimes(duration: Long): List<Long> = (0L until duration.coerceIn(0, LOOK_WINDOW_MS) step FRAME_STEP_MS).toList()
fun frameSeconds(index: Int) = index * FRAME_STEP_MS / 1000.0

@Serializable
enum class LookState { SENDING, WAITING, LOOKING, DONE, FAILED }

@Serializable
data class Look(
    val id: String, val date: String, val exerciseId: String, val move: String, val sentAt: Long,
    val note: String = "", val startMs: Long = 0, val frameCount: Int = 0,
    val state: LookState = LookState.SENDING, val error: String = "", val retryable: Boolean = false,
    val result: LookResult? = null, val read: Boolean = false, val ahead: Int = 0,
    val crop: LookCrop? = null,
) {
    val polling get() = state == LookState.WAITING || state == LookState.LOOKING
    val needsFrames get() = polling || state == LookState.SENDING || retryable
    fun failed(why: String, retry: Boolean = false) = copy(state = LookState.FAILED, error = why, retryable = retry)
    fun retry() = copy(state = LookState.SENDING, error = "", retryable = false)

    /** 手机上可能还写着“正在发送”，但上一次的发送已经跟着进程一起停了。 */
    fun onForeground(now: Long, sending: Boolean): Look = when {
        needsFrames && sentAt <= now - LOOK_DAY_MS -> failed("已经过了 24 小时。选一段视频重新发吧。")
        state == LookState.SENDING && !sending -> failed("上次发送中断了，可以接着发。", retry = true)
        else -> this
    }

    fun onPollError(status: Int, why: String) = if (status == 404) failed(why) else copy(error = why)

    /** 只认问的那一个编号，迟来的答复不能改掉另一条记录。 */
    fun withReply(reply: JsonObject): Look {
        if (reply.string("id") != id || !(polling || state == LookState.SENDING)) return this
        return when (reply.string("state")) {
            "waiting" -> copy(state = LookState.WAITING, error = "", ahead = (reply["ahead"] as? JsonPrimitive)?.intOrNull?.coerceAtLeast(0) ?: 0)
            "looking" -> copy(state = LookState.LOOKING, error = "", ahead = 0)
            "failed" -> failed(reply.string("error").ifBlank { "这段没看成，换个角度再拍一次吧。" })
            "done" -> (reply["result"] as? JsonObject)?.let {
                copy(state = LookState.DONE, result = readLookResult(it, frameCount), read = false, error = "")
            } ?: failed("AI 没有传回结论，请重新发一段。")
            else -> this
        }
    }
}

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

data class LookFrame(val seconds: Double, val jpg: String)

fun lookRequest(look: Look, guide: String, frames: List<LookFrame>, grid: String?): JsonObject = buildJsonObject {
    put("id", look.id)
    put("move", look.move)
    put("note", look.note.lookNote())
    put("guide", guide.firstChars(MAX_LOOK_GUIDE))
    if (grid != null) put("grid", grid)
    put("duration", frameSeconds(look.frameCount)) // 最后一张大图里后几格的秒数，光看每张图的开头推不出来
    putJsonArray("frames") { frames.forEach { addJsonObject { put("t", it.seconds); put("jpg", it.jpg) } } }
}
