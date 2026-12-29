package app.gymlog.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.gymlog.data.ExerciseLibrary
import java.io.IOException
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
    var yaw by remember { mutableFloatStateOf(0f) }
    var shown by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    val look = LocalLook.current
    var ready by remember { mutableStateOf(false) }
    if (!LocalMoving.current) SideEffect { ready = true }
    Box(Modifier.fillMaxWidth().aspectRatio(1.02f).clip(RoundedCornerShape(18.dp)).background(look.stage).semantics { contentDescription = "$name 3D 示范" }) {
        if (failed) rememberThumb(id)?.let { Image(it, null, Modifier.fillMaxSize().padding(24.dp)) }
        // 换深浅色时重新起一个，底色和器械颜色跟着换
        else if (ready) key(look) {
            AndroidView(
                factory = { Body3DView(it, move, look.stage.rgb(), look.gear.rgb()) { failed = true } },
                update = { it.yaw = yaw; it.speed = speed; it.shown = shown },
                modifier = Modifier.fillMaxSize()
                    .onGloballyPositioned { shown = !it.boundsInWindow().isEmpty }
                    .pointerInput(Unit) { detectHorizontalDragGestures { change, dx -> change.consume(); yaw -= dx / density * 0.6f } },
            )
        }
        Text(
            if (failed) "这台手机放不了 3D，先看这张图" else "左右拖动转角度",
            Modifier.align(Alignment.TopStart).padding(14.dp), style = Type.small, color = look.onStage,
        )
    }
    if (!failed) Segmented(SPEEDS.map { it.first }, SPEEDS.indexOfFirst { it.second == speed }) { speed = SPEEDS[it].second }
}

private fun Color.rgb() = floatArrayOf(red, green, blue)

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
fun MoveThumb(id: String, name: String, onClick: () -> Unit) {
    val image = rememberThumb(id) ?: return
    Box(
        Modifier.size(62.dp).clip(FieldShape).background(LocalLook.current.thumb).clickable(onClickLabel = "看动作说明", onClick = onClick)
            .semantics { contentDescription = "$name 动作说明" },
    ) { Image(image, null, Modifier.fillMaxSize().padding(2.dp)) }
}
