package app.gymlog.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.gymlog.data.ExerciseLibrary
import java.io.IOException
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

@Composable
fun rememberMove(id: String): Move? {
    val context = LocalContext.current
    return remember(id) { Move.load(context, id) }
}

private val SPEEDS = listOf("暂停" to 0f, "慢放" to 0.4f, "正常" to 1f)

/** 会动的 3D 示范：左右拖动转角度，可以放慢和暂停。按钮放在画面下面，不挡住脚。 */
@Composable
fun Stage(move: Move, id: String, name: String) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    var speed by rememberSaveable { mutableFloatStateOf(1f) }
    var failed by remember { mutableStateOf(false) }
    Turntable(move, "$name 3D 示范", 1.02f, failed, { failed = true }, speed) {
        if (failed) rememberThumb(id)?.let { Image(it, null, Modifier.fillMaxSize().padding(24.dp)) }
        Text(
            if (failed) "这台手机放不了 3D，先看这张图" else "左右拖动转角度",
            Modifier.align(Alignment.TopStart).padding(14.dp), style = Type.small, color = LocalLook.current.onStage,
        )
    }
    if (!failed) Segmented(SPEEDS.map { it.first }, SPEEDS.indexOfFirst { it.second == speed }) { speed = SPEEDS[it].second }
}

private val ONE = floatArrayOf(0f)
internal val FRONT_AND_BACK = floatArrayOf(0f, 180f)
internal const val BODY_MAP_RATIO = 0.92f
internal val BodyStageShape = RoundedCornerShape(18.dp)

/** 站着的人，正面、背面并排，[lit] 是每块肌肉多亮。不会动，左右拖动两个一起转。 */
@Composable
fun BodyMap(lit: FloatArray, label: String) {
    val context = LocalContext.current
    val move = remember { Move.stand(context) } ?: return
    var failed by remember { mutableStateOf(false) }
    val ink = LocalLook.current.onStage
    Turntable(move, label, BODY_MAP_RATIO, failed, { failed = true }, speed = 0f, FRONT_AND_BACK, lit) { yaw ->
        if (failed) Text("这台手机放不了 3D，看下面的文字", Modifier.align(Alignment.Center).padding(24.dp), style = Type.small, color = ink)
        else {
            BodyDirections(yaw)
            Text("左右拖动转角度", Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp), style = Type.small, color = ink)
        }
    }
}

@Composable
internal fun BodyDirections(yaw: Float) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        FRONT_AND_BACK.forEach {
            Text(facing(yaw + it), Modifier.weight(1f), style = Type.small, color = LocalLook.current.onStage, textAlign = TextAlign.Center)
        }
    }
}

/** 镜头正对着人的哪一面：0 度是正面，90 度是人的左边。 */
internal fun facing(angle: Float): String = listOf("正面", "左侧", "背面", "右侧")[Math.floorMod((angle / 90).roundToInt(), 4)]

/** 一块 3D 画面，左右拖动转角度。页面停稳、滚到看得见了才起，滚出去就停。[over] 是压在上面的字，拿得到现在转了多少度。 */
@Composable
private fun Turntable(
    move: Move, label: String, ratio: Float, failed: Boolean, onFail: () -> Unit, speed: Float, sides: FloatArray = ONE, lit: FloatArray? = null,
    over: @Composable BoxScope.(yaw: Float) -> Unit,
) {
    val look = LocalLook.current
    var yaw by remember { mutableFloatStateOf(0f) }
    var shown by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    if (shown && !LocalMoving.current) SideEffect { ready = true }
    Box(
        Modifier.fillMaxWidth().aspectRatio(ratio).clip(BodyStageShape).background(look.stage)
            .onGloballyPositioned { shown = !it.boundsInWindow().isEmpty }.semantics { contentDescription = label },
    ) {
        // 换深浅色时重新起一个，底色和器械颜色跟着换
        if (ready && !failed) key(look) {
            AndroidView(
                factory = { Body3DView(it, move, look.stage.rgb(), look.gear.rgb(), sides, onFail) },
                update = { it.yaw = yaw; it.speed = speed; it.lit = lit; it.shown = shown },
                modifier = Modifier.fillMaxSize().pointerInput(Unit) { detectHorizontalDragGestures { change, dx -> change.consume(); yaw -= dx / density * 0.6f } },
            )
        }
        over(yaw)
    }
}

internal fun Color.rgb() = floatArrayOf(red, green, blue)

@Composable
private fun rememberThumb(id: String): ImageBitmap? {
    val context = LocalContext.current
    // 深色的那份把黑色器械提亮了，不然和底色糊在一起
    val folder = if (LocalLook.current.night) "thumbs-dark" else "thumbs"
    return remember(id, folder) {
        try {
            context.assets.open("body3d/$folder/$id.webp").use(BitmapFactory::decodeStream)?.asImageBitmap()
        } catch (_: IOException) {
            null
        }
    }
}

/** 动作库里有示范的，返回示范的 id。有氧里的户外快走这类没有，返回 null。 */
fun demoOf(id: String, name: String): String? = ExerciseLibrary.find(id, name)?.id

/** 列表里的小图，点了进动作说明。没有 3D 的动作不占位置。 */
@Composable
fun MoveThumb(id: String, name: String, onClick: () -> Unit) =
    MoveThumb(id, name, Modifier.size(62.dp).clip(FieldShape), onClick)

/** 报告里整行都能点。自加动作没有示范时用哑铃图标，避免借错别的动作图。 */
@Composable
internal fun MoveThumb(id: String, name: String, modifier: Modifier, onClick: (() -> Unit)? = null) {
    val image = rememberThumb(id)
    if (onClick != null && image == null) return
    val frame = modifier.background(LocalLook.current.thumb)
    Box(if (onClick == null) frame else frame.clickable(onClickLabel = "看动作说明", onClick = onClick)
        .semantics { contentDescription = "$name 动作说明" }, contentAlignment = Alignment.Center) {
        if (image != null) Image(image, null, Modifier.fillMaxSize().padding(2.dp))
        else Icon(Dumbbell, null, Modifier.size(24.dp), tint = LocalLook.current.onStage)
    }
}
