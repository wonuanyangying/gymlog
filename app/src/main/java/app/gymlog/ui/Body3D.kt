package app.gymlog.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30.*
import android.os.SystemClock
import android.util.Log
import android.view.TextureView
import androidx.annotation.WorkerThread
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val AssetJson = Json { ignoreUnknownKeys = true }

/** 人体模型的说明：每根骨头静止时的位置、接在哪根骨头上。由 tools/body3d 生成。 */
@Serializable
private class BodyInfo(val heads: List<Float>, val parents: List<Int>)

/** 器械的一个零件：k 1 圆柱（两端的位置）、0 方块（中心和朝向）；r、h 是大小，e 是圆角，c 是颜色；at、move 是数据从哪开始、会不会动。 */
@Serializable
private class PartInfo(val k: Int, val c: Int, val r: Float = 0f, val h: List<Float> = emptyList(), val e: Float, val at: Int, val move: Int)

@Serializable
private class MoveInfo(
    val T: Float, val n: Int, val cam: List<Float>, val on: List<Int>, val aid: List<Int>, val work: List<Float>,
    val root: List<Int>, val bones: List<List<Int>>, val parts: List<PartInfo>,
)

/** 随时间变化的一组数：[at] 从第几个数开始，[moving] 为假就只存了一份。 */
internal class Track(val at: Int, val moving: Boolean)

/** 一个动作：一整个循环的关键帧。骨骼存的是相对上一根骨头的旋转，播放时在相邻四帧之间平滑插值，再从髋一路算到手指和脚趾。 */
class Move private constructor(info: MoveInfo, internal val numbers: ShortArray) {
    /** 一个循环多少秒。 */
    internal val seconds = info.T
    internal val frames = info.n
    internal val cam = info.cam.toFloatArray()
    /** 每个肌群的发力：1 主要，0.5 辅助，0 不发力。前一半是左半身，后一半是右半身；编号加 100 表示只有左侧，加 200 只有右侧。 */
    internal val active = FloatArray(MAX_GROUPS * 2).also { a ->
        for ((groups, level) in listOf(info.aid to 0.5f, info.on to 1f)) groups.forEach { g ->
            if (g < 200) a[g % 100] = level
            if (g !in 100..199) a[MAX_GROUPS + g % 100] = level
        }
    }
    internal val work = info.work.toFloatArray()
    internal val root = track(info.root)
    internal val bones = info.bones.map(::track)
    internal val parts = info.parts.map { Part(it.k == 1, it.c, if (it.k == 1) floatArrayOf(it.r) else it.h.toFloatArray(), it.e, Track(it.at, it.move == 1)) }

    /** [size] 圆柱是半径，方块是三个方向的半边长。 */
    internal class Part(val round: Boolean, val color: Int, val size: FloatArray, val edge: Float, val track: Track)

    private fun track(v: List<Int>) = Track(v[0], v[1] == 1)

    companion object {
        private val loaded = ConcurrentHashMap<String, Move>()

        /** 没有这个动作的 3D 数据就返回 null，例如 AI 新加的冷门动作。 */
        fun load(context: Context, id: String): Move? = read(context, "moves/$id")

        /** “练了哪里”那张图用的站姿，不发力。 */
        fun stand(context: Context): Move? = read(context, "stand")

        /** 文件开头是一段 json，后面是 16 位整数。 */
        private fun read(context: Context, path: String): Move? = loaded[path] ?: try {
            val data = ByteBuffer.wrap(context.assets.open("body3d/$path.bin").use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN)
            val text = ByteArray(data.getInt()).also(data::get)
            data.position((data.position() + 3) / 4 * 4)
            val numbers = data.asShortBuffer().let { b -> ShortArray(b.remaining()).also { b.get(it) } }
            Move(AssetJson.decodeFromString(MoveInfo.serializer(), text.decodeToString()), numbers).also { loaded[path] = it }
        } catch (_: IOException) {
            null
        }
    }
}

/**
 * 实时 3D 人体。自带渲染线程，离开屏幕就停。用 TextureView，能跟着列表滚动、能裁圆角。
 * [yaw] 是用户拖动转过的角度，[speed] 是播放速度，0 为暂停。显卡驱动不支持时调 [onFail]，不让 app 跟着闪退。
 * [sides] 有几个角度就并排画几个人，各转这么多度。[lit] 是每块肌肉多亮，写法和 [Move.active] 一样，不写就用动作自己的。
 */
class Body3DView(
    context: Context, private val move: Move, private val background: FloatArray, private val gearDark: FloatArray,
    private val sides: FloatArray = floatArrayOf(0f), private val onFail: () -> Unit,
) : TextureView(context), TextureView.SurfaceTextureListener {
    /** 暂停时还要补画几帧。改尺寸后的头一两帧仍落在旧尺寸的缓冲区里，只补一帧会缩在角落，所以每次补三帧。 */
    private val redraw = AtomicInteger(REDRAW_FRAMES)
    @Volatile private var inWindow = true
    /** 有没有滚出屏幕，由 Stage 告诉它。 */
    @Volatile var shown = true
    @Volatile var yaw = 0f
        set(value) { if (field != value) { field = value; redraw.set(REDRAW_FRAMES) } }
    @Volatile var speed = 1f
    @Volatile var lit: FloatArray? = null
        set(value) { if (field !== value) { field = value; redraw.set(REDRAW_FRAMES) } }
    @Volatile private var surfaceWidth = 0
    @Volatile private var surfaceHeight = 0
    /** 正在画的线程；换成别的或 null，旧线程就自己收尾退出。 */
    @Volatile private var worker: Thread? = null

    init {
        isOpaque = false
        alpha = 0f
        surfaceTextureListener = this
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        surfaceWidth = width
        surfaceHeight = height
        redraw.set(REDRAW_FRAMES)
        thread(start = false, name = "body3d") {
            try {
                render(surface)
            } catch (e: Exception) {
                Log.w("Body3D", e)
                post(onFail)
            } catch (_: OutOfMemoryError) {
                post(onFail)
            } finally {
                surface.release()
            }
        }.also { worker = it; it.start() }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        surfaceWidth = width
        surfaceHeight = height
        redraw.set(REDRAW_FRAMES)
    }

    /** 按 Home、锁屏时图层会被系统拆掉，回来要补画一帧，暂停时才不会是空白。 */
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        inWindow = visibility == VISIBLE
        redraw.set(REDRAW_FRAMES)
    }

    /** 画出第一帧再淡入，不会突然跳出来。每一帧都会进来，只能淡入一次：反复重新开始的话，人会一直是透明的。 */
    private var appeared = false
    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
        if (appeared) return
        appeared = true
        animate().alpha(1f).setDuration(200)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        worker = null
        return false // 渲染线程收尾后自己释放，不让主线程等
    }

    private fun render(surface: SurfaceTexture) =
        withBodyScene(context, background, gearDark, sides, window = surface) { scene, display, window ->
            var clock = 0f
            var last = SystemClock.elapsedRealtimeNanos()
            while (worker === Thread.currentThread()) {
                val now = SystemClock.elapsedRealtimeNanos()
                val visible = inWindow && shown
                if (!visible || (speed == 0f && redraw.get() == 0)) {
                    last = now
                    Thread.sleep(if (visible) 16 else 100)
                    continue
                }
                redraw.updateAndGet { maxOf(0, it - 1) }
                clock += (now - last) / 1e9f * speed
                last = now
                scene.draw(move, lit ?: move.active, clock, yaw, surfaceWidth, surfaceHeight)
                if (!EGL14.eglSwapBuffers(display, window)) break
                // 最多约 60 帧
                val left = 16 - (SystemClock.elapsedRealtimeNanos() - now) / 1_000_000
                if (left > 0) Thread.sleep(left)
            }
        }
}

/** 在后台画动作的第一帧。角度、镜头和实时人体一样，画不出来就让页面改用文字。 */
@WorkerThread
fun bodyPicture(
    context: Context, move: Move, lit: FloatArray, background: FloatArray, gearDark: FloatArray, sides: FloatArray,
    width: Int, height: Int,
): Bitmap? {
    if (width < 1 || height < 1 || width.toLong() * height > Int.MAX_VALUE / 4 ||
        sides.isEmpty() || lit.size < MAX_GROUPS * 2 || background.size < 3 || gearDark.size < 3) return null
    return try {
        withBodyScene(context, background, gearDark, sides, width = width, height = height) { scene, _, _ ->
            scene.draw(move, lit, 0f, 0f, width, height)
            val pixels = ByteBuffer.allocateDirect(width * height * 4)
            glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels)
            check(glGetError() == GL_NO_ERROR) { "人体图没有画完整" }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
                bitmap.putRgba(pixels, width * 4, 0, 0, width, height, bottomUp = true)
            }
        }
    } catch (e: Exception) {
        Log.w("Body3D", "画静态人体失败", e)
        null
    } catch (_: OutOfMemoryError) {
        null
    }
}

/** GPU 给 R G B A，setPixels 要 A R G B。GL 从底行起，相册长图的缓冲从顶行起，每行末尾还可能有填充。 */
internal fun Bitmap.putRgba(buffer: ByteBuffer, rowBytes: Int, left: Int, top: Int, width: Int, height: Int, bottomUp: Boolean) {
    check(rowBytes % 4 == 0 && rowBytes / 4 >= width)
    val pixels = buffer.order(ByteOrder.BIG_ENDIAN).asIntBuffer()
    val row = IntArray(width)
    for (y in 0 until height) {
        pixels.position(y * (rowBytes / 4))
        pixels.get(row)
        for (x in row.indices) row[x] = Integer.rotateRight(row[x], 8)
        setPixels(row, 0, width, left, top + (if (bottomUp) height - 1 - y else y), width, 1)
    }
}

/** 两种画面只差画到哪里。每次单独建上下文，静态图和正在播放的动作各用自己的显存。 */
private inline fun <T> withBodyScene(
    context: Context, background: FloatArray, gearDark: FloatArray, sides: FloatArray,
    window: SurfaceTexture? = null, width: Int = 0, height: Int = 0, draw: (Scene, EGLDisplay, EGLSurface) -> T,
): T {
    val previous = EGL14.eglGetCurrentContext()
    val previousDisplay = EGL14.eglGetCurrentDisplay()
    val previousDraw = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW)
    val previousRead = EGL14.eglGetCurrentSurface(EGL14.EGL_READ)
    var gl = EGL14.EGL_NO_CONTEXT
    var surface = EGL14.EGL_NO_SURFACE
    val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    EGL14.eglInitialize(display, IntArray(1), 0, IntArray(1), 0) // 不用归还：整个 app 共用一个，反复归还再打开反而每次多占一点内存
    try {
        val type = if (window == null) EGL14.EGL_PBUFFER_BIT else EGL14.EGL_WINDOW_BIT
        val config = checkNotNull(chooseConfig(display, type)) { "没有合适的 EGL 配置" }
        gl = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        check(gl != EGL14.EGL_NO_CONTEXT)
        surface = if (window == null) EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, width, EGL14.EGL_HEIGHT, height, EGL14.EGL_NONE), 0)
            else EGL14.eglCreateWindowSurface(display, config, window, intArrayOf(EGL14.EGL_NONE), 0)
        check(surface != EGL14.EGL_NO_SURFACE && EGL14.eglMakeCurrent(display, surface, surface, gl)) { "EGL 错误 ${EGL14.eglGetError()}" }
        val scene = Scene(context, background, gearDark, sides)
        try {
            return draw(scene, display, surface)
        } finally {
            scene.release()
        }
    } finally {
        if (previous == EGL14.EGL_NO_CONTEXT) EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        else EGL14.eglMakeCurrent(previousDisplay, previousDraw, previousRead, previous)
        if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
        if (gl != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, gl)
        if (previous == EGL14.EGL_NO_CONTEXT) EGL14.eglReleaseThread()
    }
}

private fun chooseConfig(display: EGLDisplay, type: Int): EGLConfig? {
    for (samples in intArrayOf(4, 0)) {
        val attributes = intArrayOf(
            EGL14.EGL_SURFACE_TYPE, type, EGL14.EGL_RENDERABLE_TYPE, 0x40,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_DEPTH_SIZE, 24, EGL14.EGL_STENCIL_SIZE, 8, EGL14.EGL_SAMPLE_BUFFERS, if (samples > 0) 1 else 0, EGL14.EGL_SAMPLES, samples, EGL14.EGL_NONE,
        )
        val found = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        if (EGL14.eglChooseConfig(display, attributes, 0, found, 0, 1, count, 0) && count[0] > 0) return found[0]
    }
    return null
}

private const val REDRAW_FRAMES = 3
/** 着色器里数组的大小，和 body.vert 一致。 */
private const val MAX_BONES = 60
private const val MAX_GROUPS = 20

/** 模型、器械和着色器。只在渲染线程里用。 */
private class Scene(context: Context, private val background: FloatArray, gearDark: FloatArray, private val sides: FloatArray) {
    /** 哑铃、杠铃片、把套是近黑色，深色底上要提亮才看得见。 */
    private val gearColors = GEAR_COLORS.copyOf().also {
        for ((i, lift) in listOf(0 to 0f, 2 to 0.07f, 6 to 0.11f)) it[i] = FloatArray(3) { k -> gearDark[k] + lift }
        // 墙只比底色深浅一点，深色模式里不能是一大块白
        if (background[1] < 0.5f) it[WALL] = FloatArray(3) { k -> background[k] + 0.1f }
    }
    private val info = context.assets.open("body3d/body.json").bufferedReader().use { AssetJson.decodeFromString(BodyInfo.serializer(), it.readText()) }
    private val heads = info.heads.toFloatArray()
    private val parents = info.parents.toIntArray()
    private val body = Program(context, "body")
    private val gear = Program(context, "gear")
    private val arrays = ArrayList<Int>()
    private val buffers = ArrayList<Int>()
    private val bodyMesh: Mesh
    private val boxMesh = mesh(boxProfile())
    private val roundMesh = mesh(roundProfile())

    // 每帧重复用的缓冲，画的时候不再分配内存
    private val turns = FloatArray(MAX_BONES * 4)
    private val places = FloatArray(MAX_BONES * 3)
    private val duals = FloatArray(MAX_BONES * 4)
    private val value = FloatArray(7)
    private val model = FloatArray(16).also { it[15] = 1f }
    private val shadowMatrix = FloatArray(16)

    private class Mesh(val array: Int, val count: Int)

    init {
        val bytes = context.assets.open("body3d/body.bin").use { it.readBytes() }
        val data = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes)
        data.position(0)
        val vertices = data.getInt(0)
        val indices = data.getInt(4)
        bodyMesh = Mesh(newVertexArray(), indices)
        data.position(8)
        upload(GL_ARRAY_BUFFER, vertices * STRIDE, data)
        attribute(0, 3, GL_SHORT, true, 0)          // 位置
        attribute(1, 4, GL_BYTE, true, 8)           // 法线，肌肉之间的凹陷
        attribute(2, 4, GL_UNSIGNED_BYTE, false, 12) // 跟着哪几根骨头
        attribute(3, 4, GL_UNSIGNED_BYTE, true, 16)  // 各占多少
        attribute(4, 4, GL_BYTE, true, 20)          // 肌纤维方向，短裤标记
        attribute(5, 4, GL_UNSIGNED_BYTE, false, 24) // 属于哪两组肌肉
        attribute(6, 2, GL_UNSIGNED_BYTE, true, 6)   // 发力时鼓多少，皮肤拉直多少
        data.position(8 + vertices * STRIDE)
        upload(GL_ELEMENT_ARRAY_BUFFER, indices * 2, data)
        glEnable(GL_DEPTH_TEST)
    }

    /** 画第 [clock] 秒的样子，[lit] 是每块肌肉多亮，[turn] 是用户转过的角度。 */
    fun draw(move: Move, lit: FloatArray, clock: Float, turn: Float, width: Int, height: Int) {
        glClearColor(background[0], background[1], background[2], 1f)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT or GL_STENCIL_BUFFER_BIT)

        val at = (clock / move.seconds).let { it - floor(it) } * move.frames
        pose(move, at)
        val frame = at.toInt().coerceAtMost(move.frames - 1)
        val work = move.work[frame] + (move.work[(frame + 1) % move.frames] - move.work[frame]) * (at - frame)
        glUseProgram(body.id)
        glUniform4fv(body["uQuat"], MAX_BONES, turns, 0)
        glUniform4fv(body["uDual"], MAX_BONES, duals, 0)
        glUniform1fv(body["uActive"], MAX_GROUPS * 2, lit, 0)
        glUniform1f(body["uWork"], work)
        glUniform1f(body["uWaist"], if (sides.size > 1) 1f else 0f)
        // 并排的几个人各占一竖条
        sides.forEachIndexed { i, side ->
            val left = width * i / sides.size
            val each = width * (i + 1) / sides.size - left
            glViewport(left, 0, each, height)
            drawFrom(move, at, turn + side, each / height.toFloat(), width / height.toFloat())
        }
    }

    /**
     * 从 [turn] 这个角度画一个人和器械。[aspect] 是这一条的宽比高，[room] 是整个画面的。
     * 人多高按整个画面来定：站着的人又高又窄，按自己那一条的宽度定，会缩得只剩一半。
     */
    private fun drawFrom(move: Move, at: Float, turn: Float, aspect: Float, room: Float) {
        val cam = move.cam
        val yaw = Math.toRadians((cam[0] + turn).toDouble())
        val pitch = Math.toRadians(cam[1].toDouble())
        val back = floatArrayOf((sin(yaw) * cos(pitch)).toFloat(), sin(pitch).toFloat(), (cos(yaw) * cos(pitch)).toFloat())
        val right = normalize(cross(floatArrayOf(0f, 1f, 0f), back))
        val up = cross(back, right)
        val size = cam[5] / minOf(1f, room)
        val distance = size * 3.2f
        val eye = FloatArray(3) { cam[2 + it] + back[it] * distance }
        val viewProjection = viewProjection(right, up, back, eye, distance, size, aspect)
        val view = FloatArray(9) { floatArrayOf(right[it / 3], up[it / 3], back[it / 3])[it % 3] }
        glUseProgram(body.id)
        glUniformMatrix3fv(body["uView"], 1, false, view, 0)
        glUseProgram(gear.id)
        glUniformMatrix3fv(gear["uView"], 1, false, view, 0)

        // 先铺地垫，再把整个场景压扁在地上画几遍当影子，每遍光的方向错开一点，边缘就是软的，最后画人和器械
        drawGear(move, at, eye, viewProjection, SOLID) { it.color == MAT }
        if (cam[1] > 1f) {
            // 并排的几个人像站在转盘上，光跟着镜头走，影子才都往同一边倒；也短一些，不伸到旁边那个人脚下
            val several = sides.size > 1
            val c = if (several) cos(yaw).toFloat() else 1f
            val s = if (several) sin(yaw).toFloat() else 0f
            val long = if (several) 0.4f else 1f
            glEnable(GL_STENCIL_TEST)
            glEnable(GL_BLEND)
            glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
            glDepthMask(false)
            glStencilOp(GL_KEEP, GL_KEEP, GL_REPLACE)
            repeat(SHADOW_PASSES) { k ->
                glStencilFunc(GL_NOTEQUAL, k + 1, 0xff) // 同一遍里每个点只染一次
                val shift = (k / (SHADOW_PASSES - 1f) - 0.5f) * 0.16f
                val x = (-0.34f + shift) * long
                val z = (0.30f - shift * 0.8f) * long
                flatten(viewProjection, x * c + z * s, z * c - x * s)
                drawPerson(shadowMatrix, SHADOW)
                drawGear(move, at, eye, shadowMatrix, SHADOW) { it.color != MAT && it.color != WALL }
            }
            glDisable(GL_STENCIL_TEST)
            glDisable(GL_BLEND)
            glDepthMask(true)
        }
        drawPerson(viewProjection, SOLID)
        drawGear(move, at, eye, viewProjection, SOLID) { it.color != MAT }
    }

    /** 一帧里几十个零件用的是同一个模型，已经绑着的就不再绑一次。 */
    private fun bind(mesh: Mesh) {
        if (bound != mesh.array) glBindVertexArray(mesh.array)
        bound = mesh.array
    }
    private var bound = 0

    private fun drawPerson(matrix: FloatArray, shadow: FloatArray) {
        glUseProgram(body.id)
        glUniformMatrix4fv(body["uViewProj"], 1, false, matrix, 0)
        glUniform4fv(body["uShadow"], 1, shadow, 0)
        bind(bodyMesh)
        glDrawElements(GL_TRIANGLES, bodyMesh.count, GL_UNSIGNED_SHORT, 0)
    }

    private inline fun drawGear(move: Move, at: Float, eye: FloatArray, matrix: FloatArray, shadow: FloatArray, which: (Move.Part) -> Boolean) {
        glUseProgram(gear.id)
        glUniformMatrix4fv(gear["uViewProj"], 1, false, matrix, 0)
        glUniform4fv(gear["uShadow"], 1, shadow, 0)
        for (part in move.parts) if (which(part)) drawPart(move, part, at, eye)
    }

    /** 沿光的方向把场景压到地面上：shadowMatrix = 投影 × 压扁。 */
    private fun flatten(m: FloatArray, lx: Float, lz: Float) {
        for (r in 0..3) {
            val x = m[r]; val y = m[4 + r]; val z = m[8 + r]; val w = m[12 + r]
            shadowMatrix[r] = x
            shadowMatrix[4 + r] = -lx * x - lz * z
            shadowMatrix[8 + r] = z
            shadowMatrix[12 + r] = (lx * x + y + lz * z) * SHADOW_HEIGHT + w
        }
    }

    /** 取一条轨迹在第 [at] 帧（小数）的 [size] 个数，放进 value。[turn] 是其中旋转从第几个数开始，没有就是 -1。 */
    private fun take(move: Move, track: Track, size: Int, at: Float, turn: Int) {
        val v = move.numbers
        if (!track.moving) {
            for (j in 0 until size) value[j] = v[track.at + j].toFloat()
        } else {
            val n = move.frames
            val i = at.toInt().coerceAtMost(n - 1)
            val f = at - i
            val b = track.at + i * size
            val a = track.at + (i + n - 1) % n * size
            val c = track.at + (i + 1) % n * size
            val d = track.at + (i + 2) % n * size
            // 同一个旋转有正负两种写法，先和当前这一帧取到同一边
            fun side(p: Int): Float {
                var sum = 0f
                for (j in turn until turn + 4) sum += v[p + j].toFloat() * v[b + j]
                return if (sum < 0) -1f else 1f
            }
            val sa = if (turn < 0) 1f else side(a)
            val sc = if (turn < 0) 1f else side(c)
            val sd = if (turn < 0) 1f else side(d)
            for (j in 0 until size) {
                val s = turn >= 0 && j >= turn
                value[j] = cubic(v[a + j] * (if (s) sa else 1f), v[b + j].toFloat(), v[c + j] * (if (s) sc else 1f), v[d + j] * (if (s) sd else 1f), f)
            }
        }
        if (turn >= 0) {
            val l = sqrt(value[turn] * value[turn] + value[turn + 1] * value[turn + 1] + value[turn + 2] * value[turn + 2] + value[turn + 3] * value[turn + 3])
            for (j in turn until turn + 4) value[j] /= l
        }
    }

    /** 从髋开始一根一根往外算每根骨头的朝向和位置，再换成着色器要的对偶四元数。 */
    private fun pose(move: Move, at: Float) {
        val q = turns
        for (b in parents.indices) {
            take(move, move.bones[b], 4, at, 0)
            val x = value[0]; val y = value[1]; val z = value[2]; val w = value[3]
            val i = b * 4
            val o = b * 3
            val parent = parents[b]
            if (parent < 0) {
                q[i] = x; q[i + 1] = y; q[i + 2] = z; q[i + 3] = w
                take(move, move.root, 3, at, -1)
                for (k in 0..2) places[o + k] = value[k] / 1000f
            } else {
                val p = parent * 4
                val px = q[p]; val py = q[p + 1]; val pz = q[p + 2]; val pw = q[p + 3]
                q[i] = pw * x + px * w + py * z - pz * y
                q[i + 1] = pw * y - px * z + py * w + pz * x
                q[i + 2] = pw * z + px * y - py * x + pz * w
                q[i + 3] = pw * w - px * x - py * y - pz * z
                val e = parent * 3
                spin(px, py, pz, pw, heads[o] - heads[e], heads[o + 1] - heads[e + 1], heads[o + 2] - heads[e + 2])
                for (k in 0..2) places[o + k] = places[e + k] + value[k]
            }
            // 平移对应的另一半：t = 位置 - 转过去的静止位置，d = t × q / 2
            spin(q[i], q[i + 1], q[i + 2], q[i + 3], heads[o], heads[o + 1], heads[o + 2])
            val tx = (places[o] - value[0]) / 2; val ty = (places[o + 1] - value[1]) / 2; val tz = (places[o + 2] - value[2]) / 2
            duals[i] = tx * q[i + 3] + ty * q[i + 2] - tz * q[i + 1]
            duals[i + 1] = -tx * q[i + 2] + ty * q[i + 3] + tz * q[i]
            duals[i + 2] = tx * q[i + 1] - ty * q[i] + tz * q[i + 3]
            duals[i + 3] = -tx * q[i] - ty * q[i + 1] - tz * q[i + 2]
        }
    }

    /** 把 (vx, vy, vz) 按四元数转过去，结果放进 value 的前三个。 */
    private fun spin(x: Float, y: Float, z: Float, w: Float, vx: Float, vy: Float, vz: Float) {
        val cx = y * vz - z * vy + w * vx; val cy = z * vx - x * vz + w * vy; val cz = x * vy - y * vx + w * vz
        value[0] = vx + 2 * (y * cz - z * cy)
        value[1] = vy + 2 * (z * cx - x * cz)
        value[2] = vz + 2 * (x * cy - y * cx)
    }

    private fun drawPart(move: Move, p: Move.Part, at: Float, eye: FloatArray) {
        take(move, p.track, if (p.round) 6 else 7, at, if (p.round) -1 else 3)
        val v = value
        val half: Float
        if (p.round) {
            var dx = (v[3] - v[0]) / 1000; var dy = (v[4] - v[1]) / 1000; var dz = (v[5] - v[2]) / 1000
            val l = sqrt(dx * dx + dy * dy + dz * dz)
            half = l / 2
            if (l > 0) { dx /= l; dy /= l; dz /= l } else dy = 1f
            // 圆柱绕自己的轴怎么转都一样，随便取一个垂直的方向
            val level = abs(dy) > 0.9f
            var x = if (level) 1 - dx * dx else -dy * dx
            var y = if (level) -dx * dy else 1 - dy * dy
            var z = if (level) -dx * dz else -dy * dz
            val s = sqrt(x * x + y * y + z * z)
            x /= s; y /= s; z /= s
            axes(x, y, z, dx, dy, dz)
            for (k in 0..2) model[12 + k] = (v[k] + v[3 + k]) / 2000
        } else {
            half = p.size[1]
            val x = v[3]; val y = v[4]; val z = v[5]; val w = v[6]
            axes(1 - 2 * (y * y + z * z), 2 * (x * y + z * w), 2 * (x * z - y * w), 2 * (x * y - z * w), 1 - 2 * (x * x + z * z), 2 * (y * z + x * w))
            for (k in 0..2) model[12 + k] = v[k] / 1000
        }
        if (p.color == WALL && behindWall(p, move, eye)) return
        glUniformMatrix4fv(gear["uModel"], 1, false, model, 0)
        glUniform4f(gear["uSize"], p.size[0], half, if (p.round) p.size[0] else p.size[2], p.edge)
        val color = gearColors[p.color]
        glUniform3f(gear["uColor"], color[0], color[1], color[2])
        glUniform1f(gear["uShine"], GEAR_SHINE[p.color])
        val mesh = if (p.round) roundMesh else boxMesh
        bind(mesh)
        glDrawElements(GL_TRIANGLES, mesh.count, GL_UNSIGNED_SHORT, 0)
    }

    /** 镜头转到墙的另一面时，墙会挡住人，就不画了。墙是一块薄板，最薄的那个方向就是它的朝向。 */
    private fun behindWall(p: Move.Part, move: Move, eye: FloatArray): Boolean {
        val n = p.size.indices.minBy { p.size[it] } * 4
        fun side(x: Float, y: Float, z: Float) = model[n] * (x - model[12]) + model[n + 1] * (y - model[13]) + model[n + 2] * (z - model[14])
        return side(eye[0], eye[1], eye[2]) * side(move.cam[2], move.cam[3], move.cam[4]) < 0
    }

    /** 模型矩阵的三个方向，第三个由前两个叉乘出来。 */
    private fun axes(xx: Float, xy: Float, xz: Float, yx: Float, yy: Float, yz: Float) {
        model[0] = xx; model[1] = xy; model[2] = xz
        model[4] = yx; model[5] = yy; model[6] = yz
        model[8] = xy * yz - xz * yy; model[9] = xz * yx - xx * yz; model[10] = xx * yy - xy * yx
    }

    /** 用完把显存还回去。 */
    fun release() {
        glBindVertexArray(0)
        glDeleteVertexArrays(arrays.size, arrays.toIntArray(), 0)
        glDeleteBuffers(buffers.size, buffers.toIntArray(), 0)
        body.release()
        gear.release()
    }

    private fun newVertexArray() = IntArray(1).also { glGenVertexArrays(1, it, 0) }[0].also { arrays += it; glBindVertexArray(it) }

    private fun upload(target: Int, size: Int, data: java.nio.Buffer) {
        val id = IntArray(1).also { glGenBuffers(1, it, 0) }[0]
        buffers += id
        glBindBuffer(target, id)
        glBufferData(target, size, data, GL_STATIC_DRAW)
    }

    private fun attribute(index: Int, size: Int, type: Int, normalized: Boolean, offset: Int, stride: Int = STRIDE) {
        glEnableVertexAttribArray(index)
        glVertexAttribPointer(index, size, type, normalized, stride, offset)
    }

    /**
     * 圆角的方块或圆柱。[outline] 是横截面一圈的点：角在哪、圆角朝哪个方向；上下两头再各绕四分之一圈。
     * 每个顶点存角点（正负 1）和圆角方向，着色器按零件的大小摆开，所以多大的零件边都是圆的。
     */
    private fun mesh(outline: List<FloatArray>): Mesh {
        val rings = listOf(-1f, 1f).flatMap { end -> (0..ROUNDING).map { k -> end to ((if (end < 0) k / ROUNDING.toFloat() - 1 else k / ROUNDING.toFloat()) * Math.PI / 2) } }
        val points = ArrayList<Float>()
        val order = ArrayList<Short>()
        for ((end, a) in rings) for ((cx, cz, b) in outline) for (n in floatArrayOf(cx, end, cz, (cos(a) * cos(b)).toFloat(), sin(a).toFloat(), (cos(a) * sin(b)).toFloat())) points += n
        val m = outline.size
        for (r in 0 until rings.lastIndex) for (k in 0 until m) {
            val a = r * m + k
            val b = r * m + (k + 1) % m
            for (i in intArrayOf(a, b + m, b, a, a + m, b + m)) order += i.toShort()
        }
        for (r in intArrayOf(0, rings.lastIndex)) { // 两头的平面
            val center = points.size / 6
            for (n in floatArrayOf(0f, rings[r].first, 0f, 0f, rings[r].first, 0f)) points += n
            for (k in 0 until m) for (i in intArrayOf(center, r * m + k, r * m + (k + 1) % m)) order += i.toShort()
        }
        val array = newVertexArray()
        upload(GL_ARRAY_BUFFER, points.size * 4, ByteBuffer.allocateDirect(points.size * 4).order(ByteOrder.nativeOrder()).also { it.asFloatBuffer().put(points.toFloatArray()) })
        for (i in 0..1) attribute(i, 3, GL_FLOAT, false, i * 12, 24)
        upload(GL_ELEMENT_ARRAY_BUFFER, order.size * 2, ByteBuffer.allocateDirect(order.size * 2).order(ByteOrder.nativeOrder()).also { it.asShortBuffer().put(order.toShortArray()) })
        return Mesh(array, order.size)
    }

    private fun boxProfile() = listOf(1f to 1f, -1f to 1f, -1f to -1f, 1f to -1f).flatMapIndexed { k, (x, z) -> (0..ROUNDING).map { floatArrayOf(x, z, ((k + it / ROUNDING.toFloat()) * Math.PI / 2).toFloat()) } }

    private fun roundProfile() = List(32) { val a = it / 32f * 2 * Math.PI; floatArrayOf(cos(a).toFloat(), sin(a).toFloat(), a.toFloat()) }

    private companion object {
        const val STRIDE = 28
        const val ROUNDING = 4
        const val MAT = 4
        const val WALL = 5
        const val SHADOW_PASSES = 4
        /** 影子比地面高 3 毫米，盖在地垫上面。 */
        const val SHADOW_HEIGHT = 0.03f
        val SOLID = FloatArray(4)
        val SHADOW = floatArrayOf(.10f, .12f, .18f, .055f)
        // 0 软垫 1 钢架 2 铸铁 3 亮钢 4 地垫 5 墙 6 橡胶把套 7 木头 8 弹力带 9 粉（泡沫轴）10 绿（踏板）
        val GEAR_COLORS = arrayOf(
            floatArrayOf(.17f, .18f, .20f), floatArrayOf(.62f, .64f, .68f), floatArrayOf(.24f, .25f, .28f), floatArrayOf(.80f, .82f, .85f), floatArrayOf(.70f, .74f, .81f),
            floatArrayOf(.90f, .91f, .94f), floatArrayOf(.30f, .31f, .34f), floatArrayOf(.70f, .56f, .42f), floatArrayOf(.20f, .46f, .86f), floatArrayOf(.93f, .56f, .70f), floatArrayOf(.55f, .74f, .20f),
        )
        /** 反光，-1 是墙：明暗压平。 */
        val GEAR_SHINE = floatArrayOf(0f, .10f, .05f, .28f, 0f, -1f, 0f, 0f, .05f, .05f, .05f)
    }
}

/** 相邻四帧的三次插值，两边走势相反时压平，静止的手脚不会冲过头。 */
private fun cubic(a: Float, b: Float, c: Float, d: Float, f: Float): Float {
    val s = c - b
    val limit = 3 * abs(s)
    val m = if ((b - a) * s <= 0) 0f else ((c - a) / 2).coerceIn(-limit, limit)
    val k = if ((d - c) * s <= 0) 0f else ((d - b) / 2).coerceIn(-limit, limit)
    val f2 = f * f
    val f3 = f2 * f
    return b * (2 * f3 - 3 * f2 + 1) + m * (f3 - 2 * f2 + f) + c * (3 * f2 - 2 * f3) + k * (f3 - f2)
}

private class Program(context: Context, name: String) {
    val id = glCreateProgram()
    private val uniforms = HashMap<String, Int>()

    init {
        for ((type, suffix) in listOf(GL_VERTEX_SHADER to "vert", GL_FRAGMENT_SHADER to "frag")) {
            val shader = glCreateShader(type)
            glShaderSource(shader, context.assets.open("body3d/$name.$suffix").bufferedReader().use { it.readText() })
            glCompileShader(shader)
            val ok = IntArray(1).also { glGetShaderiv(shader, GL_COMPILE_STATUS, it, 0) }[0]
            check(ok != 0) { "$name.$suffix: ${glGetShaderInfoLog(shader)}" }
            glAttachShader(id, shader)
            glDeleteShader(shader) // 程序还在用，等程序删掉时才真的删
        }
        glLinkProgram(id)
        val linked = IntArray(1).also { glGetProgramiv(id, GL_LINK_STATUS, it, 0) }[0]
        check(linked != 0) { "$name: ${glGetProgramInfoLog(id)}" }
    }

    operator fun get(uniform: String) = uniforms.getOrPut(uniform) { glGetUniformLocation(id, uniform) }

    fun release() = glDeleteProgram(id)
}

private fun cross(a: FloatArray, b: FloatArray) = floatArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])

private fun normalize(v: FloatArray): FloatArray {
    val l = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).let { if (it == 0f) 1f else it }
    return floatArrayOf(v[0] / l, v[1] / l, v[2] / l)
}

/** 透视投影 × 视图，按列存放。 */
private fun viewProjection(right: FloatArray, up: FloatArray, back: FloatArray, eye: FloatArray, distance: Float, size: Float, aspect: Float): FloatArray {
    val near = distance * 0.3f
    val far = distance * 2.2f
    val s = distance / (size / 2)
    val rows = listOf(right, up, back).map { r -> floatArrayOf(r[0], r[1], r[2], -(r[0] * eye[0] + r[1] * eye[1] + r[2] * eye[2])) }
    val out = FloatArray(16)
    for (c in 0..3) {
        val z = rows[2][c]
        val w = if (c == 3) 1f else 0f
        out[c * 4] = rows[0][c] * s / aspect
        out[c * 4 + 1] = rows[1][c] * s
        out[c * 4 + 2] = -(far + near) / (far - near) * z - 2 * far * near / (far - near) * w
        out[c * 4 + 3] = -z
    }
    return out
}
