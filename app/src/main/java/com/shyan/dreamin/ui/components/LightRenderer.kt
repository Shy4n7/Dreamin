package com.shyan.dreamin.ui.components

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.opengl.GLUtils
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.ceil
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/** GLSL sources used by [LightRenderer]. */
class LightShaders(
    val bendVert: String,
    val bendFrag: String,
    val fadeFrag: String,
    val rayVert: String,
    val rayFrag: String,
    val screenVert: String,
    val screenFrag: String
)

/**
 * Everything one frame of light depends on. Lengths are in screen widths from the top left corner,
 * and colours are RGB in 0..1.
 */
class LightFrame(
    val place: LightPlace,
    /** True while Home shows behind Now Playing, which is sliding in or out. Home then gets the same light, without a gap. */
    val alsoOnHome: Boolean,
    val time: Float,
    val softness: Float,
    val dim: Float,
    /** 1 behind lyrics, where no line of light may outshine the words. */
    val reading: Float,
    val coverFrom: Bitmap,
    val coverTo: Bitmap,
    val coverMix: Float,
    val glass: FloatArray,
    val background: FloatArray,
    val dominant: FloatArray,
    val secondary: FloatArray,
    val coverX: Float,
    val coverY: Float,
    val coverSize: Float,
    val headerY: Float,
    val textY: Float,
    /** Where the light comes from. Unlike the cover, which is the middle of the glass, it can move without bending a line. */
    val sourceX: Float,
    val sourceY: Float,
    /** 0 while the light is behind the header on Home, 1 when it fills Now Playing. */
    val grown: Float,
    /** On Home, how much light there is behind the header (1 while a song plays), and the height where the header ends. */
    val headerLight: Float,
    val headerEnd: Float,
    /** How fast the light drifts: 1 while a song plays, slower on pause and 0 when it stands still. */
    val speed: Float
)

/** The screens that show the light. Only one of them is drawn at a time. */
enum class LightPlace { Home, NowPlaying }

/** The size of a view's drawing surface. A view that covers only the top of the screen has a smaller [height]. */
internal data class LightSurfaceSize(val width: Int, val height: Int, val screenHeight: Int)

/**
 * Draws the app's light on its own thread: a sheet of rays bends through a moving glass
 * surface, and wherever the rays fold over each other they add up to a bright line.
 *
 * Each frame is drawn small and moved by part of a pixel, and the last few are averaged. That gives
 * smooth edges for much less work than one large picture. After the last [submit] it draws a few
 * more frames to finish the average, and then nothing runs, so a paused screen costs nothing. If the
 * phone cannot draw it, [onFailure] is called once on the main thread and the caller shows another
 * background.
 *
 * The rest of the app shares the graphics chip with this, so the light always gives way: it asks for
 * low priority, hands over a frame only once it is finished ([waitForGpu]), and leaves the chip free
 * between frames ([LightPace]). A slow phone gets fewer frames of light, never a slower app.
 *
 * Home and Now Playing each show the light in a view of their own, but there is one renderer for both
 * and every frame goes to one of them. So the light moves from one screen to the other without a new
 * start, and never costs twice.
 */
class LightRenderer(
    private val shaders: LightShaders,
    private val onFirstFrame: (LightPlace) -> Unit,
    private val onFailure: () -> Unit
) {
    private val thread = HandlerThread("DreaminLight").apply { start() }
    private val handler = Handler(thread.looper)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val drawScheduled = AtomicBoolean(false)

    @Volatile
    private var latest: LightFrame? = null

    private val pace = LightPace()

    // Everything below is only touched on the render thread.
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var config: EGLConfig? = null
    private val targets = arrayOfNulls<Target>(LightPlace.entries.size)
    private var current: Target? = null
    private var failed = false
    // The picture that would fill the whole screen. A view on the top part of it shows its upper rows.
    private var width = 0
    private var height = 0

    private var bendProgram = 0
    private var fadeProgram = 0
    private var rayProgram = 0
    private var screenProgram = 0
    private val uniforms = HashMap<String, Int>()
    private var gridVao = 0
    private var bentVao = 0
    private var bentBuffer = 0
    private var quadVao = 0
    private val coverTextures = IntArray(2)
    private val uploadedCovers = arrayOfNulls<Bitmap>(2)
    private var lightFormat = GLES30.GL_RGBA16F
    private var lightWidth = 0
    private var lightHeight = 0
    private val lightTexture = IntArray(1)
    private val lightFramebuffer = IntArray(1)
    private var averagedFrames = 0
    private var averagedPart = 1f
    private var stillFrames = 0
    private var frameNumber = 0
    private var lastStartMs = 0L
    private var lastFrame: LightFrame? = null

    /** One view's drawing surface. */
    private class Target(val place: LightPlace, val texture: SurfaceTexture, val surface: EGLSurface, var size: LightSurfaceSize) {
        var hasFrame = false
    }

    private val drawTask = object : Runnable {
        override fun run() {
            // A frame that came in while the last one was being drawn was scheduled before its rest was known.
            val restMs = pace.waitMs(SystemClock.uptimeMillis())
            if (restMs > 0L) {
                handler.postDelayed(this, restMs)
                return
            }
            drawScheduled.set(false)
            guarded { draw() }
        }
    }

    private val settleTask = Runnable { guarded { draw() } }

    /** Shows [frame] as soon as possible. Frames that arrive faster than they can be drawn are skipped. */
    fun submit(frame: LightFrame) {
        latest = frame
        scheduleDraw()
    }

    /** From now on, frames for [place] are drawn into [texture]. */
    internal fun surfaceAvailable(place: LightPlace, texture: SurfaceTexture, size: LightSurfaceSize) {
        handler.post {
            guarded {
                if (context == EGL14.EGL_NO_CONTEXT) startContext()
                addTarget(place, texture, size)
                scheduleDraw()
            }
        }
    }

    /** Follows a size change of the surface of [place]. */
    internal fun surfaceResized(place: LightPlace, size: LightSurfaceSize) {
        handler.post {
            guarded {
                val target = targets[place.ordinal]
                if (target != null && target.size != size) {
                    target.size = size
                    scheduleDraw()
                }
            }
        }
    }

    /** Stops drawing into [texture], then releases it. Returns false when the caller has to release it instead. */
    fun surfaceDestroyed(place: LightPlace, texture: SurfaceTexture): Boolean = handler.post {
        if (targets[place.ordinal]?.texture === texture) removeTarget(place)
        texture.release()
    }

    /** Ends the render thread. The renderer cannot be used afterwards. */
    fun release() {
        handler.post { stopGl() }
        thread.quitSafely()
    }

    private fun scheduleDraw() {
        if (!drawScheduled.compareAndSet(false, true)) return
        handler.postDelayed(drawTask, pace.waitMs(SystemClock.uptimeMillis()))
    }

    private inline fun guarded(block: () -> Unit) {
        if (failed) return
        try {
            block()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Light background is not available on this phone", e)
            com.shyan.dreamin.TestReadout.lightError = "FAILED: ${e.message?.take(80)}"
            failed = true
            stopGl()
            mainHandler.post(onFailure)
        }
    }

    /** Prepares everything that does not depend on a view, so the next view gets its first frame at once. */
    private fun startContext() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize failed" }
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val configAttributes = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_NONE
        )
        check(EGL14.eglChooseConfig(display, configAttributes, 0, configs, 0, 1, count, 0) && count[0] > 0) {
            "No OpenGL ES 3 config"
        }
        val canSetPriority = "EGL_IMG_context_priority" in EGL14.eglQueryString(display, EGL14.EGL_EXTENSIONS).orEmpty()
        val priority = if (canSetPriority) intArrayOf(EGL_CONTEXT_PRIORITY_LEVEL_IMG, EGL_CONTEXT_PRIORITY_LOW_IMG) else intArrayOf()
        context = EGL14.eglCreateContext(
            display, configs[0], EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, *priority, EGL14.EGL_NONE), 0
        )
        check(context != EGL14.EGL_NO_CONTEXT) { "eglCreateContext failed" }
        config = configs[0]
    }

    private fun addTarget(place: LightPlace, texture: SurfaceTexture, size: LightSurfaceSize) {
        removeTarget(place)
        val surface = EGL14.eglCreateWindowSurface(display, config, texture, intArrayOf(EGL14.EGL_NONE), 0)
        check(surface != EGL14.EGL_NO_SURFACE) { "eglCreateWindowSurface failed" }
        val target = Target(place, texture, surface, size)
        targets[place.ordinal] = target
        makeCurrent(target)
        if (screenProgram == 0) createPrograms()
    }

    private fun removeTarget(place: LightPlace) {
        val target = targets[place.ordinal] ?: return
        targets[place.ordinal] = null
        if (current === target) {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            current = null
        }
        EGL14.eglDestroySurface(display, target.surface)
    }

    private fun makeCurrent(target: Target) {
        if (current === target) return
        check(EGL14.eglMakeCurrent(display, target.surface, target.surface, context)) { "eglMakeCurrent failed" }
        current = target
    }

    private fun createPrograms() {
        bendProgram = buildProgram("bend", shaders.bendVert, shaders.bendFrag, BENT_RAY)
        fadeProgram = buildProgram("fade", shaders.screenVert, shaders.fadeFrag)
        rayProgram = buildProgram("ray", shaders.rayVert, shaders.rayFrag)
        screenProgram = buildProgram("screen", shaders.screenVert, shaders.screenFrag)
        createMeshes()
        createCoverTextures()
        val extensions = GLES30.glGetString(GLES30.GL_EXTENSIONS).orEmpty()
        val floatBuffers = "GL_EXT_color_buffer_float" in extensions || "GL_EXT_color_buffer_half_float" in extensions
        lightFormat = if (floatBuffers) GLES30.GL_RGBA16F else GLES30.GL_RGBA8
        com.shyan.dreamin.TestReadout.gpuName = "${GLES30.glGetString(GLES30.GL_RENDERER)}${if (lightFormat == GLES30.GL_RGBA16F) "" else " 8 bit"}"
        com.shyan.dreamin.TestReadout.lightOn = true
    }

    private fun stopGl() {
        com.shyan.dreamin.TestReadout.lightOn = false
        if (display != EGL14.EGL_NO_DISPLAY) {
            // Destroying the context frees every buffer, texture and program that belongs to it.
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            targets.forEach { if (it != null) EGL14.eglDestroySurface(display, it.surface) }
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
            // The display is shared with the rest of the app, so it is not terminated here.
            EGL14.eglReleaseThread()
        }
        display = EGL14.EGL_NO_DISPLAY
        context = EGL14.EGL_NO_CONTEXT
        targets.fill(null)
        current = null
        screenProgram = 0
        width = 0
        height = 0
        uniforms.clear()
        uploadedCovers.fill(null)
        lightTexture[0] = 0
        lightFramebuffer[0] = 0
    }

    /** [captured] names the vertex outputs to write to a buffer, for a program that only does that. */
    private fun buildProgram(
        name: String,
        vertexSource: String,
        fragmentSource: String,
        captured: Array<String>? = null
    ): Int {
        val program = GLES30.glCreateProgram()
        val status = IntArray(1)
        for ((type, source) in listOf(GLES30.GL_VERTEX_SHADER to vertexSource, GLES30.GL_FRAGMENT_SHADER to fragmentSource)) {
            val shader = GLES30.glCreateShader(type)
            GLES30.glShaderSource(shader, source)
            GLES30.glCompileShader(shader)
            GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
            check(status[0] != 0) { "$name shader: ${GLES30.glGetShaderInfoLog(shader)}" }
            GLES30.glAttachShader(program, shader)
            GLES30.glDeleteShader(shader)
        }
        if (captured != null) GLES30.glTransformFeedbackVaryings(program, captured, GLES30.GL_INTERLEAVED_ATTRIBS)
        GLES30.glLinkProgram(program)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
        check(status[0] != 0) { "$name program: ${GLES30.glGetProgramInfoLog(program)}" }
        GLES30.glGetProgramiv(program, GLES30.GL_ACTIVE_UNIFORMS, status, 0)
        val size = IntArray(1)
        val type = IntArray(1)
        for (i in 0 until status[0]) {
            val uniform = GLES30.glGetActiveUniform(program, i, size, 0, type, 0)
            uniforms["$name.$uniform"] = GLES30.glGetUniformLocation(program, uniform)
        }
        return program
    }

    private fun uniform(name: String): Int = uniforms[name] ?: -1

    private fun createMeshes() {
        val vaos = IntArray(3)
        val buffers = IntArray(4)
        GLES30.glGenVertexArrays(3, vaos, 0)
        GLES30.glGenBuffers(4, buffers, 0)
        gridVao = vaos[0]
        quadVao = vaos[1]
        bentVao = vaos[2]
        bentBuffer = buffers[3]

        val points = ByteBuffer.allocateDirect(RAY_COUNT * 2 * 4).order(ByteOrder.nativeOrder())
        for (y in 0..GRID_Y) for (x in 0..GRID_X) {
            points.putFloat(x.toFloat() / GRID_X).putFloat(y.toFloat() / GRID_Y)
        }
        points.flip()
        val indices = ByteBuffer.allocateDirect(INDEX_COUNT * 4).order(ByteOrder.nativeOrder())
        for (y in 0 until GRID_Y) for (x in 0 until GRID_X) {
            val i = y * (GRID_X + 1) + x
            val below = i + GRID_X + 1
            indices.putInt(i).putInt(i + 1).putInt(below).putInt(i + 1).putInt(below + 1).putInt(below)
        }
        indices.flip()
        GLES30.glBindVertexArray(gridVao)
        vertexBuffer(buffers[0], points)

        GLES30.glBindVertexArray(bentVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, bentBuffer)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, RAY_COUNT * BENT_RAY_BYTES, null, GLES30.GL_DYNAMIC_COPY)
        var offset = 0
        BENT_RAY_SIZES.forEachIndexed { attribute, size ->
            GLES30.glEnableVertexAttribArray(attribute)
            GLES30.glVertexAttribPointer(attribute, size, GLES30.GL_FLOAT, false, BENT_RAY_BYTES, offset)
            offset += size * 4
        }
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, buffers[1])
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.remaining(), indices, GLES30.GL_STATIC_DRAW)

        val quad = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder())
        for (v in floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)) quad.putFloat(v)
        quad.flip()
        GLES30.glBindVertexArray(quadVao)
        vertexBuffer(buffers[2], quad)
        GLES30.glBindVertexArray(0)
    }

    private fun vertexBuffer(buffer: Int, data: ByteBuffer) {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, buffer)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.remaining(), data, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
    }

    private fun createCoverTextures() {
        GLES30.glGenTextures(2, coverTextures, 0)
        for (texture in coverTextures) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
            smoothTexture()
        }
    }

    private fun smoothTexture() {
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
    }

    private fun createLightBuffer() {
        if (!tryCreateLightBuffer()) {
            check(lightFormat == GLES30.GL_RGBA16F) { "No usable light buffer" }
            lightFormat = GLES30.GL_RGBA8
            check(tryCreateLightBuffer()) { "No usable light buffer" }
        }
    }

    private fun tryCreateLightBuffer(): Boolean {
        GLES30.glDeleteTextures(1, lightTexture, 0)
        GLES30.glDeleteFramebuffers(1, lightFramebuffer, 0)
        while (GLES30.glGetError() != GLES30.GL_NO_ERROR) Unit

        averagedFrames = 0
        lastFrame = null
        lightWidth = max(1, (width * LIGHT_SCALE).roundToInt())
        lightHeight = max(1, (height * LIGHT_SCALE).roundToInt())

        GLES30.glGenTextures(1, lightTexture, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, lightTexture[0])
        val levels = log2(max(lightWidth, lightHeight).toFloat()).toInt() + 1
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, levels, lightFormat, lightWidth, lightHeight)
        smoothTexture()

        GLES30.glGenFramebuffers(1, lightFramebuffer, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, lightFramebuffer[0])
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, lightTexture[0], 0
        )
        return GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE &&
            GLES30.glGetError() == GLES30.GL_NO_ERROR
    }

    private fun uploadCover(slot: Int, bitmap: Bitmap) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1 + slot)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, coverTextures[slot])
        if (uploadedCovers[slot] === bitmap) return
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        uploadedCovers[slot] = bitmap
    }

    private fun draw() {
        val frame = latest ?: return
        // Home goes on alone while the view of Now Playing is not ready yet.
        val views = listOfNotNull(targets[frame.place.ordinal], targets[LightPlace.Home.ordinal].takeIf { frame.alsoOnHome })
        if (views.isEmpty()) return
        handler.removeCallbacks(settleTask)
        val isDrawn = drawFrame(frame, views)
        if (!isDrawn) {
            scheduleDraw()
            return
        }
        // A picture that only waits for a moment, while Home scrolls, is smooth enough as it is.
        if (stillFrames < SETTLE_FRAMES && frame.softness < 1f) {
            handler.postDelayed(settleTask, if (stillFrames == 0) SETTLE_DELAY_MS else pace.waitMs(SystemClock.uptimeMillis()))
        }
    }

    /**
     * Draws [frame] and hands it to the [views]. The rays are drawn only once for all of them. Returns
     * false when the picture was not finished in time.
     */
    private fun drawFrame(frame: LightFrame, views: List<Target>): Boolean {
        makeCurrent(views.first())
        if (!fitScreen(views.first().size)) return true
        val startMs = SystemClock.uptimeMillis()
        uploadCover(0, frame.coverFrom)
        uploadCover(1, frame.coverTo)
        bendRays(frame)
        drawRays(frame, shareOf(frame, startMs))
        for (view in views) {
            makeCurrent(view)
            drawScreen(frame, view)
        }
        val isFinished = waitForGpu()
        val shortestFrameMs = if (frame.place == LightPlace.Home && frame.grown == 0f) HOME_FRAME_MS else FRAME_MS
        pace.frameDrawn(startMs, SystemClock.uptimeMillis(), shortestFrameMs)
        if (!isFinished) return false
        views.forEach(::show)
        com.shyan.dreamin.LightCount.add(frame.place, SystemClock.uptimeMillis() - startMs)
        com.shyan.dreamin.TestReadout.lightFrame(SystemClock.uptimeMillis() - startMs)
        com.shyan.dreamin.TestReadout.place = frame.place.name
        return true
    }

    /** Hands the finished picture to its view. */
    private fun show(target: Target) {
        makeCurrent(target)
        if (!EGL14.eglSwapBuffers(display, target.surface)) {
            val error = EGL14.eglGetError()
            // The view can take its surface away at any moment; only a lost context is a real failure.
            check(error != EGL14.EGL_CONTEXT_LOST) { "OpenGL context lost" }
            return
        }
        if (!target.hasFrame) {
            val error = GLES30.glGetError()
            check(error == GLES30.GL_NO_ERROR) { "OpenGL error $error" }
            target.hasFrame = true
            mainHandler.post { onFirstFrame(target.place) }
        }
    }

    /** Both screens share one picture, so this only does something when the size of the screen changes. */
    private fun fitScreen(size: LightSurfaceSize): Boolean {
        if (size.width <= 0 || size.height <= 0) return false
        if (size.width != width || size.screenHeight != height) {
            width = size.width
            height = size.screenHeight
            createLightBuffer()
        }
        return true
    }

    /**
     * How much [frame] counts in the running average. While the light moves, the average covers about
     * a tenth of a second, so it stays smooth without smearing. Once the same frame repeats, every
     * repeat counts the same, which ends in a clean still picture.
     */
    private fun shareOf(frame: LightFrame, startMs: Long): Float {
        val previous = lastFrame
        stillFrames = if (frame === previous) stillFrames + 1 else 0
        val passedMs = (startMs - lastStartMs).coerceAtLeast(1L)
        val moving = when {
            stillFrames > 0 -> MAX_AVERAGE
            // On pause the light is sharper, which shows every small jitter, and slow enough to be averaged for longer.
            frame.speed < 1f -> (AVERAGE_MS / frame.speed.coerceAtLeast(SLOWEST_AVERAGED).pow(2) / passedMs).toInt().coerceIn(MIN_AVERAGE, SLOW_AVERAGE)
            else -> (AVERAGE_MS / passedMs).toInt().coerceIn(MIN_AVERAGE, MAX_AVERAGE)
        }
        lastFrame = frame
        lastStartMs = startMs
        // Eight bits per colour are too coarse to average without leaving traces.
        if (lightFormat != GLES30.GL_RGBA16F) averagedFrames = 0
        averagedFrames = minOf(averagedFrames + 1, maxOf(moving, stillFrames))
        return 1f / averagedFrames
    }

    /**
     * Waits, on this thread only, until the graphics chip has finished the frame. The view shows
     * whatever was handed over last, and the whole app waits for it if it is still being drawn, so an
     * unfinished frame would hold up scrolling, buttons and every other animation. Returns false when
     * it takes so long that the frame is better left out.
     */
    private fun waitForGpu(): Boolean {
        val fence = GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0)
        val result = GLES30.glClientWaitSync(fence, GLES30.GL_SYNC_FLUSH_COMMANDS_BIT, MAX_WAIT_NANOS)
        GLES30.glDeleteSync(fence)
        check(result != GLES30.GL_WAIT_FAILED) { "Waiting for the frame failed" }
        return result != GLES30.GL_TIMEOUT_EXPIRED
    }

    /** Bends every ray once and keeps the result in [bentBuffer] for the three colour channels. */
    private fun bendRays(frame: LightFrame) {
        frameNumber = frameNumber % NUDGES + 1
        GLES30.glUseProgram(bendProgram)
        GLES30.glUniform2f(uniform("bend.uNudge"), nudge(frameNumber, 3) / GRID_X, nudge(frameNumber, 2) / GRID_Y)
        GLES30.glUniform1f(uniform("bend.uAspect"), height.toFloat() / width)
        GLES30.glUniform1f(uniform("bend.uTime"), frame.time)
        GLES30.glUniform2f(uniform("bend.uCoverCenter"), frame.coverX, frame.coverY)
        GLES30.glUniform1f(uniform("bend.uCoverSize"), frame.coverSize)
        GLES30.glUniform2f(uniform("bend.uSource"), frame.sourceX, frame.sourceY)
        GLES30.glUniform4fv(uniform("bend.uGlass"), 1, frame.glass, 0)
        GLES30.glUniform1i(uniform("bend.uCoverA"), 1)
        GLES30.glUniform1i(uniform("bend.uCoverB"), 2)
        GLES30.glUniform1f(uniform("bend.uCoverMix"), frame.coverMix)
        GLES30.glBindVertexArray(gridVao)
        // A buffer cannot be read as vertices and written to at once, so nothing else may hold it.
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBufferBase(GLES30.GL_TRANSFORM_FEEDBACK_BUFFER, 0, bentBuffer)
        GLES30.glEnable(GLES30.GL_RASTERIZER_DISCARD)
        GLES30.glBeginTransformFeedback(GLES30.GL_POINTS)
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, RAY_COUNT)
        GLES30.glEndTransformFeedback()
        GLES30.glDisable(GLES30.GL_RASTERIZER_DISCARD)
        GLES30.glBindBufferBase(GLES30.GL_TRANSFORM_FEEDBACK_BUFFER, 0, 0)
    }

    /** The part of the screen, from the top, that [frame] can light up. The rest is not drawn at all. */
    private fun visiblePart(frame: LightFrame): Float {
        if (frame.grown > 0f) return 1f
        return ((homeViewHeight(frame.headerEnd) + GLOW_REACH) * width / height).coerceAtMost(1f)
    }

    private fun drawRays(frame: LightFrame, share: Float) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, lightFramebuffer[0])
        GLES30.glViewport(0, 0, lightWidth, lightHeight)
        GLES30.glEnable(GLES30.GL_BLEND)
        if (share >= 1f) {
            GLES30.glClearColor(0f, 0f, 0f, 1f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        }
        val part = visiblePart(frame)
        val lit = ceil(lightHeight * part).toInt()
        GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        if (part > averagedPart && share < 1f) {
            // What comes into view starts dark, and the part that was there keeps its average.
            GLES30.glScissor(0, 0, lightWidth, lightHeight - ceil(lightHeight * averagedPart).toInt())
            GLES30.glClearColor(0f, 0f, 0f, 1f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        }
        averagedPart = part
        GLES30.glScissor(0, lightHeight - lit, lightWidth, lit)
        if (share < 1f) {
            GLES30.glUseProgram(fadeProgram)
            GLES30.glUniform1f(uniform("fade.uKeep"), 1f - share)
            GLES30.glBlendFunc(GLES30.GL_ZERO, GLES30.GL_SRC_COLOR)
            GLES30.glBindVertexArray(quadVao)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }
        GLES30.glUseProgram(rayProgram)
        GLES30.glUniform1f(uniform("ray.uShare"), share)
        GLES30.glUniform2f(
            uniform("ray.uShift"), 2f * nudge(frameNumber, 2) / lightWidth, 2f * nudge(frameNumber, 3) / lightHeight
        )
        GLES30.glUniform1f(uniform("ray.uAspect"), height.toFloat() / width)
        GLES30.glUniform1f(uniform("ray.uPixels"), lightWidth.toFloat())
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
        GLES30.glBindVertexArray(bentVao)
        // Red, green and blue bend by slightly different amounts, as in real glass.
        for (channel in 0..2) {
            GLES30.glUniform1f(uniform("ray.uBend"), CHANNEL_BEND[channel])
            GLES30.glUniform3f(
                uniform("ray.uChannel"),
                if (channel == 0) 1f else 0f, if (channel == 1) 1f else 0f, if (channel == 2) 1f else 0f
            )
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, INDEX_COUNT, GLES30.GL_UNSIGNED_INT, 0)
        }
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, lightTexture[0])
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
    }

    /** Turns the light into the picture for [target]. Home keeps it behind its header, also while it still fills Now Playing. */
    private fun drawScreen(frame: LightFrame, target: Target) {
        val isHome = target.place == LightPlace.Home
        // When the app comes back from the background, the view gives its surface the full view size
        // again without telling anyone. The light would then fill only a corner of it.
        target.texture.setDefaultBufferSize(target.size.width, target.size.height)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        // OpenGL counts from the bottom, and the top of the screen belongs at the top of the view.
        GLES30.glViewport(0, target.size.height - height, width, height)
        GLES30.glUseProgram(screenProgram)
        GLES30.glUniform1i(uniform("screen.uLight"), 0)
        GLES30.glUniform2f(uniform("screen.uTexel"), 1f / lightWidth, 1f / lightHeight)
        GLES30.glUniform1f(uniform("screen.uSoftness"), frame.softness)
        GLES30.glUniform1f(uniform("screen.uDim"), if (isHome) 0f else frame.dim)
        GLES30.glUniform1f(uniform("screen.uReading"), if (isHome) 0f else frame.reading)
        GLES30.glUniform1f(uniform("screen.uAspect"), height.toFloat() / width)
        GLES30.glUniform3fv(uniform("screen.uBackground"), 1, frame.background, 0)
        GLES30.glUniform3fv(uniform("screen.uDominant"), 1, frame.dominant, 0)
        GLES30.glUniform3fv(uniform("screen.uSecondary"), 1, frame.secondary, 0)
        GLES30.glUniform2f(uniform("screen.uSource"), frame.sourceX, frame.sourceY)
        GLES30.glUniform1f(uniform("screen.uGrown"), if (isHome) 0f else frame.grown)
        GLES30.glUniform1f(uniform("screen.uHeaderLight"), frame.headerLight)
        GLES30.glUniform1f(uniform("screen.uHeaderEnd"), frame.headerEnd)
        GLES30.glUniform1f(uniform("screen.uHeaderY"), frame.headerY)
        GLES30.glUniform1f(uniform("screen.uTextY"), frame.textY)
        GLES30.glBindVertexArray(quadVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
    }

    private companion object {
        const val TAG = "LightRenderer"
        const val GRID_X = 90
        const val GRID_Y = 168
        const val INDEX_COUNT = GRID_X * GRID_Y * 6
        const val LIGHT_SCALE = 2f / 3f
        const val AVERAGE_MS = 100L
        const val SLOWEST_AVERAGED = 0.2f
        const val MIN_AVERAGE = 2
        const val MAX_AVERAGE = 6
        const val SLOW_AVERAGE = 12
        const val NUDGES = 16
        /** How far the soft glow around a line reaches, in screen widths. */
        const val GLOW_REACH = 0.15f
        const val SETTLE_FRAMES = 16
        /** Longer than the light takes from frame to frame on pause. */
        const val SETTLE_DELAY_MS = 200L
        const val RAY_COUNT = (GRID_X + 1) * (GRID_Y + 1)
        const val MAX_WAIT_NANOS = 1_000_000_000L

        /** What light_bend_vert keeps for each ray, in the order light_ray_vert reads it. */
        val BENT_RAY = arrayOf("vOrigin", "vColor", "vRest", "vBend")
        val BENT_RAY_SIZES = intArrayOf(2, 3, 2, 2)
        val BENT_RAY_BYTES = BENT_RAY_SIZES.sum() * 4

        // From the EGL_IMG_context_priority extension; Android has no constants for them.
        const val EGL_CONTEXT_PRIORITY_LEVEL_IMG = 0x3100
        const val EGL_CONTEXT_PRIORITY_LOW_IMG = 0x3103
        val CHANNEL_BEND = floatArrayOf(1f, 1.022f, 1.046f)
    }
}

/**
 * An offset between -0.5 and 0.5 for frame [index] (from 1). The offsets of a few frames in a row are
 * always spread evenly (a Halton sequence), so averaging them smooths edges without a pattern.
 */
internal fun nudge(index: Int, base: Int): Float {
    var rest = index
    var step = 1f
    var result = 0f
    while (rest > 0) {
        step /= base
        result += step * (rest % base)
        rest /= base
    }
    return result - 0.5f
}

/** How much of the screen Home's view of the light covers, in screen widths from the top. The light ends a little below the header. */
internal fun homeViewHeight(headerEnd: Float): Float = headerEnd + 0.06f

private const val FRAME_MS = 15L
private const val HOME_FRAME_MS = 31L

/**
 * Decides when the light may draw again. It never goes past 60 frames a second, which is plenty for
 * slow light, or 30 on Home, where it is faint, and after each frame it rests for as long as that frame took, so at least half of the
 * graphics chip is free for the app however slow the phone is.
 */
internal class LightPace {
    @Volatile
    private var nextStartMs = 0L

    fun frameDrawn(startMs: Long, endMs: Long, minFrameMs: Long = FRAME_MS) {
        val rest = ((endMs - startMs) * REST_PER_FRAME).toLong().coerceIn(0L, MAX_REST_MS)
        nextStartMs = maxOf(startMs + minFrameMs, endMs + rest)
    }

    /** How long to wait from [nowMs] before starting the next frame. */
    fun waitMs(nowMs: Long): Long = (nextStartMs - nowMs).coerceIn(0L, MAX_REST_MS)

    private companion object {
        const val REST_PER_FRAME = 1f
        // Still moves after a single very slow frame, such as the first one.
        const val MAX_REST_MS = 100L
    }
}
