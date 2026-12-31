package app.gymlog.ui

import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.collection.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

// 连续换月份或转屏时，上一张可能还在驱动里画，别同时申请好几份人体显存。
@OptIn(ExperimentalCoroutinesApi::class)
private val stillRenderer = Dispatchers.Default.limitedParallelism(1)

internal data class StillFrame(val size: IntSize, val look: Look, val levels: List<Float>)

/** 报告里的站姿。先留出和实时人体一样大的位置，按这个位置的实际像素画。 */
@Composable
fun StillBody(lit: FloatArray, label: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val look = LocalLook.current
    val page = LocalPagePicture.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    Box(
        modifier.fillMaxWidth().aspectRatio(BODY_MAP_RATIO).onSizeChanged { size = it }
            .clip(BodyStageShape).background(look.stage).semantics(mergeDescendants = true) { contentDescription = label },
    ) {
        val pixels = size
        val frame = StillFrame(pixels, look, lit.toList())
        key(page, context, frame) {
            var image by remember { mutableStateOf(page?.bodies?.get(frame)) }
            var finished by remember { mutableStateOf(image != null) }
            val fade = remember { Animatable(if (finished) 1f else 0f) }
            if (page != null && !finished) DisposableEffect(page) {
                page.loadingBodies++
                onDispose { page.loadingBodies-- }
            }
            LaunchedEffect(Unit) {
                if (finished || pixels.width == 0 || pixels.height == 0) return@LaunchedEffect
                image = withContext(stillRenderer) {
                    pictureOrNull {
                        Move.stand(context)?.let {
                            bodyPicture(context, it, frame.levels.toFloatArray(), look.stage.rgb(), look.gear.rgb(), FRONT_AND_BACK, pixels.width, pixels.height)
                        }?.asImageBitmap()
                    }
                }
                finished = true
                image?.let {
                    page?.bodies?.put(frame, it)
                    fade.animateTo(1f, tween(200))
                }
            }
            val body = image
            if (finished && body == null) {
                Text("这台手机放不了 3D，看下面的文字", Modifier.align(Alignment.Center).padding(24.dp), style = Type.small, color = look.onStage)
            } else {
                if (body != null) Image(body, null, Modifier.fillMaxSize(), alpha = if (page?.shot != null) 1f else fade.value)
                BodyDirections(0f)
            }
        }
    }
}

private val LocalPagePicture = staticCompositionLocalOf<PagePicture?> { null }

@Composable
fun rememberPagePicture(): PagePicture {
    val graphics = LocalGraphicsContext.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    return remember(graphics, density, direction) { PagePicture(graphics, density, direction) }
}

/** 把 verticalScroll 放在 [modifier] 上或外层 Column 上。返回键和保存按钮都可以放在这个 Column 外面。 */
@Composable
fun PictureColumn(picture: PagePicture, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shot = picture.shot
    DisposableEffect(picture) {
        picture.attached = true
        onDispose {
            picture.attached = false
            picture.shot?.recorded?.complete(false)
        }
    }
    CompositionLocalProvider(LocalPagePicture provides picture) {
        Column(
            modifier.fillMaxWidth().drawWithContent {
                if (shot != null && !shot.recorded.isCompleted && picture.loadingBodies == 0) {
                    val recorded = pictureOrNull { shot.layer.record { this@drawWithContent.drawContent() } }
                    shot.recorded.complete(recorded != null)
                }
                drawContent()
            }.background(MiuixTheme.colorScheme.surface).padding(Margin),
            content = content,
        )
    }
}

/** 必须放在正文里的控件，用在它最外层的 Modifier 上。拍照时留着位置，不挪动旁边的内容。 */
@Composable
fun Modifier.excludeFromPicture(): Modifier =
    if (LocalPagePicture.current?.shot != null) this.drawWithContent { } else this

class PagePicture internal constructor(
    private val graphics: GraphicsContext, private val density: Density, private val direction: LayoutDirection,
) {
    // 留这页最近两张站姿，来回翻月可以直接用。离开报告页后整份一起放手。
    internal val bodies = LruCache<StillFrame, ImageBitmap>(2)
    internal class Shot(val layer: GraphicsLayer) { val recorded = CompletableDeferred<Boolean>() }
    internal var shot by mutableStateOf<Shot?>(null)
        private set
    internal var loadingBodies by mutableIntStateOf(0)
    internal var attached = false

    /** 等静态人体或失败提示画好再拍。返回原尺寸的软件位图；页面已经关了、正在拍或内存不足时返回 null。 */
    suspend fun capture(): Bitmap? = withContext(Dispatchers.Main.immediate) {
        if (!attached || shot != null) return@withContext null
        pictureOrNull {
            val layer = graphics.createGraphicsLayer()
            try {
                val request = Shot(layer)
                shot = request
                // 切到后台时窗口可能一直没有下一帧。
                if (withTimeoutOrNull(15_000) { request.recorded.await() } == true) readTiles(layer) else null
            } finally {
                shot = null
                graphics.releaseGraphicsLayer(layer)
            }
        }
    }

    private suspend fun readTiles(page: GraphicsLayer): Bitmap? {
        val (width, height) = page.size
        // 成图最多用一半堆预算，给分块、人体和还开着的页面留地方。
        if (width < 1 || height < 1 || width.toLong() * height > Runtime.getRuntime().maxMemory() / 8) return null
        // 整页只录绘图指令。显卡反复画到同一块小画布，不需要一张 8000 像素高的纹理。
        val w = minOf(TILE, width)
        val h = minOf(TILE, height)
        ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 1).use { reader ->
            val frames = Channel<Unit>(Channel.CONFLATED)
            reader.setOnImageAvailableListener({ frames.trySend(Unit) }, Handler(Looper.getMainLooper()))
            val scope = CanvasDrawScope()
            return withContext(Dispatchers.Default) {
                val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                var complete = false
                try {
                    for (y in 0 until height step h) for (x in 0 until width step w) {
                        withContext(Dispatchers.Main.immediate) {
                            check(attached)
                            // 硬件位图也能原样画。软件位图只收最后的像素，不拿来画界面。
                            val surface = reader.surface
                            val canvas = surface.lockHardwareCanvas()
                            try {
                                scope.draw(density, direction, Canvas(canvas), Size(w.toFloat(), h.toFloat())) {
                                    translate(-x.toFloat(), -y.toFloat()) { drawLayer(page) }
                                }
                            } finally {
                                surface.unlockCanvasAndPost(canvas)
                            }
                        }
                        check(withTimeoutOrNull(5_000) { frames.receive() } != null) { "显卡没有送回长图分块" }
                        checkNotNull(reader.acquireNextImage()).use { frame ->
                            val plane = frame.planes.single()
                            check(plane.pixelStride == 4)
                            result.putRgba(plane.buffer, plane.rowStride, x, y, minOf(w, width - x), minOf(h, height - y), bottomUp = false)
                        }
                    }
                    complete = true
                    result
                } finally {
                    if (!complete) result.recycle()
                }
            }
        }
    }

    private companion object { const val TILE = 1536 }
}

private inline fun <T> pictureOrNull(block: () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Log.w("Picture", "图片没画好", e)
    null
} catch (_: OutOfMemoryError) {
    null
}
