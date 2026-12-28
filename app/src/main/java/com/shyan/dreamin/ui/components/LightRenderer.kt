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
import kotlin.math.log2
import kotlin.math.max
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
    val time: Float,
    val softness: Float,
    val dim: Float,
    val tilt: Float,
    val cover: Bitmap,
    val glass: FloatArray,
    /** Goes from 0 to 1 while this song's light takes over from the last one. */
    val arrival: Float,
    val background: FloatArray,
    val dominant: FloatArray,
    val secondary: FloatArray,
    val coverX: Float,
    val coverY: Float,
    val coverSize: Float,
    val headerY: Float,
    val textY: Float
) {
    fun isSameSong(other: LightFrame): Boolean = cover === other.cover && glass === other.glass

    /** True when only the last step, which puts the light on screen, can look different. */
    fun hasSameRays(other: LightFrame): Boolean = isSameSong(other) && time == other.time &&
        coverX == other.coverX && coverY == other.coverY && coverSize == other.coverSize
}

/**
 * Draws the light behind Now Playing on its own thread: a sheet of rays bends through a moving glass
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
 */
class LightRenderer(
    private val shaders: LightShaders,
    private val onFirstFrame: () -> Unit,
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
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var failed = false
    private var announcedFirstFrame = false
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
    private val coverTexture = IntArray(1)
    private var uploadedCover: Bitmap? = null
    private var lightFormat = GLES30.GL_RGBA16F
    private var lightWidth = 0
    private var lightHeight = 0

    /** The light being drawn, at [current], and the last song's light, which it replaces. */
    private val lightTextures = IntArray(2)
    private val lightFramebuffers = IntArray(2)
    private var current = 0
    private var averagedFrames = 0
    private var stillFrames = 0
    private var frameNumber = 0
    private var lastStartMs = 0L
    private var lastFrame: LightFrame? = null
    private var isTilting = false
    private var lastTiltMs = 0L

    @Volatile
    private var drawnTilt = 0f
    private val tiltScheduled = AtomicBoolean(false)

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

    /** Moves the light that is already there, while the next one still has to wait. */
    private val tiltTask = Runnable {
        tiltScheduled.set(false)
        val frame = latest
        val drawn = lastFrame
        if (frame != null && drawn != null && averagedFrames > 0 && frame.isSameSong(drawn) &&
            frame.tilt != drawnTilt && pace.waitMs(SystemClock.uptimeMillis()) > 0L
        ) {
            guarded { if (surface != EGL14.EGL_NO_SURFACE) show(frame) }
        }
    }

    /**
     * Shows [frame] as soon as possible. Frames that arrive faster than they can be drawn are skipped,
     * but a swipe is followed in every frame: that only takes the last, cheap step.
     */
    fun submit(frame: LightFrame) {
        latest = frame
        scheduleDraw()
        if (frame.tilt != drawnTilt && tiltScheduled.compareAndSet(false, true)) handler.post(tiltTask)
    }

    /** Starts drawing into [texture]. */
    fun surfaceAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        handler.post {
            guarded {
                this.width = width
                this.height = height
                startGl(texture)
                scheduleDraw()
            }
        }
    }

    /** Follows a size change of the current surface. */
    fun surfaceResized(width: Int, height: Int) {
        handler.post {
            guarded {
                if (surface != EGL14.EGL_NO_SURFACE && (width != this.width || height != this.height)) {
                    this.width = width
                    this.height = height
                    createLightBuffer()
                    scheduleDraw()
                }
            }
        }
    }

    /** Stops drawing, then releases [texture]. Returns false when the caller has to release it instead. */
    fun surfaceDestroyed(texture: SurfaceTexture): Boolean = handler.post {
        stopGl()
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
            failed = true
            com.shyan.dreamin.TestReadout.lightError = "FAILED: ${e.message?.take(80)}"
            stopGl()
            mainHandler.post(onFailure)
        }
    }

    private fun startGl(texture: SurfaceTexture) {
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
        surface = EGL14.eglCreateWindowSurface(display, configs[0], texture, intArrayOf(EGL14.EGL_NONE), 0)
        check(surface != EGL14.EGL_NO_SURFACE) { "eglCreateWindowSurface failed" }
        check(EGL14.eglMakeCurrent(display, surface, surface, context)) { "eglMakeCurrent failed" }

        bendProgram = buildProgram("bend", shaders.bendVert, shaders.bendFrag, BENT_RAY)
        fadeProgram = buildProgram("fade", shaders.screenVert, shaders.fadeFrag)
        rayProgram = buildProgram("ray", shaders.rayVert, shaders.rayFrag)
        screenProgram = buildProgram("screen", shaders.screenVert, shaders.screenFrag)
        createMeshes()
        createCoverTexture()
        val extensions = GLES30.glGetString(GLES30.GL_EXTENSIONS).orEmpty()
        val floatBuffers = "GL_EXT_color_buffer_float" in extensions || "GL_EXT_color_buffer_half_float" in extensions
        lightFormat = if (floatBuffers) GLES30.GL_RGBA16F else GLES30.GL_RGBA8
        createLightBuffer()
        com.shyan.dreamin.TestReadout.gpuName = "${GLES30.glGetString(GLES30.GL_RENDERER)}${if (lightFormat == GLES30.GL_RGBA16F) "" else " 8 bit"}"
        com.shyan.dreamin.TestReadout.lightOn = true
    }

    private fun stopGl() {
        com.shyan.dreamin.TestReadout.lightOn = false
        if (display != EGL14.EGL_NO_DISPLAY) {
            // Destroying the context frees every buffer, texture and program that belongs to it.
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
            // The display is shared with the rest of the app, so it is not terminated here.
            EGL14.eglReleaseThread()
        }
        display = EGL14.EGL_NO_DISPLAY
        context = EGL14.EGL_NO_CONTEXT
        surface = EGL14.EGL_NO_SURFACE
        uniforms.clear()
        uploadedCover = null
        lightTextures.fill(0)
        lightFramebuffers.fill(0)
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

    private fun createCoverTexture() {
        GLES30.glGenTextures(1, coverTexture, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, coverTexture[0])
        smoothTexture()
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
        GLES30.glDeleteTextures(2, lightTextures, 0)
        GLES30.glDeleteFramebuffers(2, lightFramebuffers, 0)
        while (GLES30.glGetError() != GLES30.GL_NO_ERROR) Unit

        averagedFrames = 0
        lastFrame = null
        lightWidth = max(1, (width * LIGHT_SCALE).roundToInt())
        lightHeight = max(1, (height * LIGHT_SCALE).roundToInt())

        GLES30.glGenTextures(2, lightTextures, 0)
        GLES30.glGenFramebuffers(2, lightFramebuffers, 0)
        val levels = log2(max(lightWidth, lightHeight).toFloat()).toInt() + 1
        var isComplete = true
        for (i in 0..1) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, lightTextures[i])
            GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, levels, lightFormat, lightWidth, lightHeight)
            smoothTexture()
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, lightFramebuffers[i])
            GLES30.glFramebufferTexture2D(
                GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, lightTextures[i], 0
            )
            isComplete = isComplete &&
                GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
            // Starts black: the song can be changing while the old light has nothing to show yet.
            GLES30.glClearColor(0f, 0f, 0f, 1f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        }
        return isComplete && GLES30.glGetError() == GLES30.GL_NO_ERROR
    }

    private fun uploadCover(bitmap: Bitmap) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, coverTexture[0])
        if (uploadedCover === bitmap) return
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        uploadedCover = bitmap
    }

    private fun draw() {
        val frame = latest ?: return
        if (surface == EGL14.EGL_NO_SURFACE || width <= 0 || height <= 0) return
        handler.removeCallbacks(settleTask)
        val startMs = SystemClock.uptimeMillis()
        lastFrame?.let { if (averagedFrames > 0 && !frame.isSameSong(it)) startNewLight() }
        uploadCover(frame.cover)
        bendRays(frame)
        isTilting = frame.tilt != drawnTilt || startMs - lastTiltMs < TILT_SETTLED_MS
        drawRays(shareOf(frame, startMs))
<<<<<<< HEAD
        drawScreen(frame)
        val isFinished = waitForGpu()
        pace.frameDrawn(startMs, SystemClock.uptimeMillis())
        com.shyan.dreamin.TestReadout.lightFrame(SystemClock.uptimeMillis() - startMs)
        if (!isFinished) {
            scheduleDraw()
            return
        }
        if (!EGL14.eglSwapBuffers(display, surface)) {
            val error = EGL14.eglGetError()
            // The view can take its surface away at any moment; only a lost context is a real failure.
            check(error != EGL14.EGL_CONTEXT_LOST) { "OpenGL context lost" }
            return
=======
        val isShown = show(frame) {
            pace.frameDrawn(startMs, SystemClock.uptimeMillis(), leavesRoom = isTilting)
>>>>>>> origin/fix/glass-light-lag
        }
        if (!isShown) return
        if (!announcedFirstFrame) {
            val error = GLES30.glGetError()
            check(error == GLES30.GL_NO_ERROR) { "OpenGL error $error" }
            announcedFirstFrame = true
            mainHandler.post(onFirstFrame)
        }
        if (stillFrames < SETTLE_FRAMES) {
            handler.postDelayed(settleTask, if (stillFrames == 0) SETTLE_DELAY_MS else pace.waitMs(SystemClock.uptimeMillis()))
        }
    }

    /** Puts the light on screen. Returns false when it could not be shown now. */
    private inline fun show(frame: LightFrame, onDrawn: () -> Unit = {}): Boolean {
        drawScreen(frame)
        val isFinished = waitForGpu()
        onDrawn()
        if (!isFinished) {
            scheduleDraw()
            return false
        }
        if (!EGL14.eglSwapBuffers(display, surface)) {
            val error = EGL14.eglGetError()
            // The view can take its surface away at any moment; only a lost context is a real failure.
            check(error != EGL14.EGL_CONTEXT_LOST) { "OpenGL context lost" }
            return false
        }
        if (frame.tilt != drawnTilt) lastTiltMs = SystemClock.uptimeMillis()
        drawnTilt = frame.tilt
        return true
    }

    /**
     * Keeps the light on screen as the old one and starts an empty one for the next song, so the old one
     * can melt away while the new one forms. Turning one glass into the other instead would sweep the
     * light through many shapes that belong to neither song.
     */
    private fun startNewLight() {
        current = 1 - current
        averagedFrames = 0
    }

    /**
     * How much [frame] counts in the running average. While the light moves, the average covers about
     * a tenth of a second, so it stays smooth without smearing. Once the same frame repeats, every
     * repeat counts the same, which ends in a clean still picture.
     */
    private fun shareOf(frame: LightFrame, startMs: Long): Float {
        val previous = lastFrame
        stillFrames = if (previous != null && frame.hasSameRays(previous)) stillFrames + 1 else 0
        val moving = when {
            stillFrames > 0 -> MAX_AVERAGE
            isTilting -> TILT_AVERAGE
            else -> (AVERAGE_MS / (startMs - lastStartMs).coerceAtLeast(1L)).toInt().coerceIn(MIN_AVERAGE, MAX_AVERAGE)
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
        GLES30.glUniform4fv(uniform("bend.uGlass"), 1, frame.glass, 0)
        GLES30.glUniform1i(uniform("bend.uCover"), 1)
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

    private fun drawRays(share: Float) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, lightFramebuffers[current])
        GLES30.glViewport(0, 0, lightWidth, lightHeight)
        GLES30.glEnable(GLES30.GL_BLEND)
        if (share >= 1f) {
            GLES30.glClearColor(0f, 0f, 0f, 1f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        } else {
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

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, lightTextures[current])
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
    }

    private fun drawScreen(frame: LightFrame) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, lightTextures[1 - current])
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, lightTextures[current])
        GLES30.glUseProgram(screenProgram)
        GLES30.glUniform1i(uniform("screen.uLight"), 0)
        GLES30.glUniform1i(uniform("screen.uOldLight"), 2)
        GLES30.glUniform1f(uniform("screen.uArrival"), frame.arrival)
        GLES30.glUniform2f(uniform("screen.uTexel"), 1f / lightWidth, 1f / lightHeight)
        GLES30.glUniform1f(uniform("screen.uSoftness"), frame.softness)
        GLES30.glUniform1f(uniform("screen.uDim"), frame.dim)
        GLES30.glUniform1f(uniform("screen.uTilt"), frame.tilt)
        GLES30.glUniform1f(uniform("screen.uAspect"), height.toFloat() / width)
        GLES30.glUniform3fv(uniform("screen.uBackground"), 1, frame.background, 0)
        GLES30.glUniform3fv(uniform("screen.uDominant"), 1, frame.dominant, 0)
        GLES30.glUniform3fv(uniform("screen.uSecondary"), 1, frame.secondary, 0)
        GLES30.glUniform2f(uniform("screen.uCoverCenter"), frame.coverX, frame.coverY)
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
        const val MIN_AVERAGE = 2
        const val MAX_AVERAGE = 6
        const val TILT_AVERAGE = 4
        const val TILT_SETTLED_MS = 60L
        const val NUDGES = 16
        const val SETTLE_FRAMES = 16
        const val SETTLE_DELAY_MS = 50L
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

/**
 * Decides when the light may draw again. It never goes past 60 frames a second, which is plenty for
 * slow light, and after each frame it rests for as long as that frame took, so at least half of the
 * graphics chip is free for the app however slow the phone is.
 */
internal class LightPace {
    @Volatile
    private var nextStartMs = 0L

    /** With [leavesRoom] the next frame waits longer, because a swipe is being followed in between. */
    fun frameDrawn(startMs: Long, endMs: Long, leavesRoom: Boolean = false) {
        val rest = ((endMs - startMs) * REST_PER_FRAME).toLong().coerceIn(0L, MAX_REST_MS)
        nextStartMs = maxOf(startMs + if (leavesRoom) SWIPE_FRAME_MS else MIN_FRAME_MS, endMs + rest)
    }

    /** How long to wait from [nowMs] before starting the next frame. */
    fun waitMs(nowMs: Long): Long = (nextStartMs - nowMs).coerceIn(0L, MAX_REST_MS)

    private companion object {
        const val MIN_FRAME_MS = 15L
        const val SWIPE_FRAME_MS = 40L
        const val REST_PER_FRAME = 1f
        // Still moves after a single very slow frame, such as the first one.
        const val MAX_REST_MS = 100L
    }
}
