package com.shyan.dreamin

import android.app.Activity
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.FrameMetrics
import android.view.Gravity
import android.view.Window
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Test build only: shows how fast the app and the light run, and why the app last closed. */
object TestReadout {
    @Volatile var onLight: ((com.shyan.dreamin.ui.components.LightFrame) -> Unit)? = null
    private const val CRASH_FILE = "test_last_crash.txt"
    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()
    private var total = ArrayList<Float>()
    private var ui = ArrayList<Float>()
    private var gpu = ArrayList<Float>()
    private var late = 0
    private var light = ArrayList<Float>()
    @Volatile var touchedAt = 0L
    @Volatile var place = "Home"
    private val speed = java.util.Collections.synchronizedList(ArrayList<String>())
    @Volatile var gpuName = "light not started"
    @Volatile var lightError = ""
    @Volatile var lightOn = false

    fun lightFrame(ms: Long) { synchronized(lock) { light.add(ms.toFloat()) } }

    fun catchCrashes(context: Context) {
        val next = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                File(context.filesDir, CRASH_FILE).writeText("${time(System.currentTimeMillis())} on ${thread.name}\n" + Log.getStackTraceString(error).take(6000))
            }
            next?.uncaughtException(thread, error)
        }
    }

    private fun time(ms: Long) = SimpleDateFormat("d MMM HH:mm", Locale.US).format(Date(ms))

    private fun p(list: List<Float>, x: Double): String =
        if (list.isEmpty()) "-" else "%.1f".format(Locale.US, list.sorted()[((list.size - 1) * x).toInt()])

    private fun exits(context: Context, full: Boolean): String {
        if (Build.VERSION.SDK_INT < 30) return "needs Android 11"
        val manager = context.getSystemService(ActivityManager::class.java)
        val bad = manager.getHistoricalProcessExitReasons(null, 0, 16).filter {
            it.reason in listOf(
                ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_ANR,
                ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
                ApplicationExitInfo.REASON_SIGNALED, ApplicationExitInfo.REASON_INITIALIZATION_FAILURE
            )
        }
        if (bad.isEmpty()) return "none on record"
        return bad.take(if (full) 8 else 2).joinToString("\n") { e ->
            val name = when (e.reason) {
                ApplicationExitInfo.REASON_CRASH -> "crash"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
                ApplicationExitInfo.REASON_ANR -> "not responding"
                ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
                ApplicationExitInfo.REASON_SIGNALED -> "killed by signal ${e.status}"
                else -> "reason ${e.reason}"
            }
            val trace = if (!full) "" else runCatching {
                val text = e.traceInputStream?.use { s -> String(s.readBytes(), Charsets.ISO_8859_1) }.orEmpty()
                val printable = text.map { c -> if (c == '\n' || c in ' '..'~') c else ' ' }.joinToString("").replace(Regex(" {2,}"), " ")
                val start = printable.indexOf("\"main\"").coerceAtLeast(0)
                "\n" + printable.drop(start).take(if (e === bad.first()) 2500 else 200)
            }.getOrDefault("")
            "${time(e.timestamp)} $name, ${e.pss / 1024} MB: ${e.description.orEmpty().take(if (full) 600 else 90)}$trace"
        }
    }

    /** Tries each way of asking for a high refresh rate for a few seconds and writes down what the phone gave. */
    private val probe = java.util.Collections.synchronizedList(ArrayList<String>())
    @Volatile private var probing = ""
    private var probedLight = false

    private class Ask(val name: String, val mode: Boolean, val rate: Boolean, val balanced: Boolean, val views: Boolean, val minimal: Boolean)

    private val asks = listOf(
        Ask("v1.5: mode", mode = true, rate = false, balanced = true, views = false, minimal = true),
        Ask("mode, no saving", mode = true, rate = false, balanced = false, views = false, minimal = true),
        Ask("mode+rate, no saving", mode = true, rate = true, balanced = false, views = false, minimal = false),
        Ask("rate, no saving", mode = false, rate = true, balanced = false, views = false, minimal = false),
        Ask("views 120", mode = false, rate = false, balanced = true, views = true, minimal = false),
        Ask("all", mode = true, rate = true, balanced = false, views = true, minimal = false),
        Ask("nothing", mode = false, rate = false, balanced = true, views = false, minimal = false),
        Ask("nothing, no saving", mode = false, rate = false, balanced = false, views = false, minimal = false),
    )

    private fun ask(activity: Activity, a: Ask) {
        val best = activity.window.decorView.display.supportedModes.maxByOrNull { it.refreshRate } ?: return
        activity.window.attributes = activity.window.attributes.apply {
            preferredDisplayModeId = if (a.mode) best.modeId else 0
            preferredRefreshRate = if (a.rate) best.refreshRate else 0f
        }
        if (Build.VERSION.SDK_INT >= 30) activity.window.setPreferMinimalPostProcessing(a.minimal)
        if (Build.VERSION.SDK_INT >= 35) {
            activity.window.setFrameRatePowerSavingsBalanced(a.balanced)
            fun each(v: android.view.View) {
                v.requestedFrameRate = if (a.views) best.refreshRate else Float.NaN
                if (v is android.view.ViewGroup) for (i in 0 until v.childCount) each(v.getChildAt(i))
            }
            each(activity.window.decorView)
        }
    }

    private fun runProbe(activity: Activity, where: String) {
        if (probing.isNotEmpty()) return
        probe.add("$where:")
        fun step(i: Int) {
            if (activity.isDestroyed) return
            if (i == asks.size) { ask(activity, asks[5]); probing = ""; return }
            val a = asks[i]
            probing = "Testing screen speed on $where, ${i + 1} of ${asks.size}: please don't touch"
            ask(activity, a)
            main.postDelayed({
                val stamps = ArrayList<Long>()
                val choreographer = android.view.Choreographer.getInstance()
                val callback = object : android.view.Choreographer.FrameCallback {
                    override fun doFrame(t: Long) {
                        stamps.add(t)
                        activity.window.decorView.invalidate()
                        if (t - stamps[0] < 2_000_000_000L) choreographer.postFrameCallback(this) else {
                            val fps = (stamps.size - 1) * 1e9 / (t - stamps[0])
                            val display = activity.window.decorView.display
                            probe.add("  ${a.name}: %.0f frames a second, screen %.0f, given %.0f".format(Locale.US, fps, display?.mode?.refreshRate, display?.refreshRate))
                            step(i + 1)
                        }
                    }
                }
                choreographer.postFrameCallback(callback)
            }, 1500)
        }
        step(0)
    }

    private fun allModes(activity: Activity): String = runCatching {
        activity.window.decorView.display.supportedModes.joinToString("; ") { "${it.modeId}: ${it.physicalWidth}x${it.physicalHeight} %.2f".format(Locale.US, it.refreshRate) }
    }.getOrDefault("?")

    private val history = java.util.Collections.synchronizedList(ArrayList<String>())
    private var log: File? = null
    private var before = "none"
    @Volatile private var memoryLine = "Memory: measuring"
    private var ticks = 0

    /** Reads the list without a pattern for every line: each pattern takes a few KB of native memory until the next clean-up. */
    internal fun mapKinds(): String = File("/proc/self/maps").useLines { lines ->
        lines.groupingBy { line ->
            val slash = line.indexOfFirst { it == '/' || it == '[' }
            if (slash < 0) "unnamed" else buildString { for (i in slash until line.length) if (!line[i].isDigit()) append(line[i]) else if (last() != '#') append('#') }.takeLast(28)
        }.eachCount()
    }.entries.sortedByDescending { it.value }.take(5).joinToString { "${it.key} ${it.value}" }

    internal fun mapKindsBefore(): String = File("/proc/self/maps").useLines { lines ->
        lines.groupingBy { it.split(Regex("\\s+"), 6).getOrElse(5) { "" }.ifBlank { "unnamed" }.replace(Regex("[0-9]+"), "#").takeLast(28) }.eachCount()
    }.entries.sortedByDescending { it.value }.take(5).joinToString { "${it.key} ${it.value}" }

    private fun memory(): String = runCatching {
        val rss = File("/proc/self/status").readLines().first { it.startsWith("VmRSS") }.filter { it.isDigit() }.toLong() / 1024
        val native = android.os.Debug.getNativeHeapAllocatedSize() / 1_000_000
        val maps = File("/proc/self/maps").useLines { it.count() }
        val line = "Memory: $rss MB, native $native MB, maps $maps, threads ${File("/proc/self/task").list()?.size}, files ${File("/proc/self/fd").list()?.size}"
        if (ticks++ % 5 == 0) {
            val info = android.os.Debug.MemoryInfo().also { android.os.Debug.getMemoryInfo(it) }
            fun mb(key: String) = (info.getMemoryStat("summary.$key")?.toLongOrNull() ?: 0L) / 1024
            history.add("${SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())} $line | java ${mb("java-heap")} native ${mb("native-heap")} graphics ${mb("graphics")} other ${mb("private-other")} system ${mb("system")} | ${mapKinds()}"); if (history.size > 60) history.removeAt(0)
            runCatching { log?.appendText(history.last() + "\n") }
        }
        line
    }.getOrElse { "Memory: ${it.message}" }

    private fun screen(activity: Activity): String = runCatching {
        val display = activity.window.decorView.display
        val power = activity.getSystemService(android.os.PowerManager::class.java)
        "Screen modes: ${display.supportedModes.joinToString { "%.0f".format(Locale.US, it.refreshRate) }}, now %.0f, asked ${activity.window.attributes.preferredDisplayModeId}, battery saver ${if (power.isPowerSaveMode) "ON" else "off"}, heat ${if (Build.VERSION.SDK_INT >= 29) power.currentThermalStatus else -1}".format(Locale.US, display.mode.refreshRate)
    }.getOrElse { "Screen: ${it.message}" }

    private val battery = java.util.Collections.synchronizedList(ArrayList<String>())

    /** Lets the paused light move and stand still in turns, and writes down what each costs. */
    private fun batteryCheck(activity: Activity, button: TextView) {
        if (LightCount.still || button.tag == true) return
        button.tag = true
        val manager = activity.getSystemService(android.os.BatteryManager::class.java)
        val music = activity.getSystemService(android.media.AudioManager::class.java)
        activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        battery.add("${time(System.currentTimeMillis())} on $place, plugged in: ${manager.isCharging}")
        val rounds = listOf(true, false, true, false)
        fun round(i: Int) {
            if (activity.isDestroyed || i == rounds.size) {
                LightCount.still = false; button.tag = false; button.text = "TEST: battery check done"
                activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                return
            }
            LightCount.still = !rounds[i]
            button.text = "Checking ${i + 1} of ${rounds.size}, please don't touch"
            main.postDelayed({
                val cpu = android.os.Process.getElapsedCpuTime(); val drawn = LightCount.drawn.get(0) + LightCount.drawn.get(1); val from = android.os.SystemClock.uptimeMillis()
                val amps = ArrayList<Long>(); val given = ArrayList<Float>()
                fun sample() {
                    amps.add(manager.getLongProperty(android.os.BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)); given.add(activity.window.decorView.display?.refreshRate ?: 0f)
                    val s = (android.os.SystemClock.uptimeMillis() - from) / 1000.0
                    if (s < 15) main.postDelayed({ sample() }, 500) else {
                        battery.add("  light ${if (rounds[i]) "moving" else "still "}: battery %.0f (raw), processor %.1f%%, light %.1f/s, screen %.0f Hz, music ${if (music.isMusicActive) "on" else "off"}, touched ${(android.os.SystemClock.uptimeMillis() - touchedAt) / 1000} s ago".format(Locale.US, amps.average(), (android.os.Process.getElapsedCpuTime() - cpu) / 10.0 / s, (LightCount.drawn.get(0) + LightCount.drawn.get(1) - drawn) / s, given.average()))
                        round(i + 1)
                    }
                }
                sample()
            }, 5000)
        }
        round(0)
    }

    fun attach(activity: Activity) {
        if (android.provider.Settings.Global.getInt(activity.contentResolver, "dreamin_quiet", 0) == 1) return
        fun pill(words: String) = TextView(activity).apply {
            text = words
            textSize = 11f
            setTextColor(Color.WHITE)
            setBackgroundColor(0xC0202028.toInt())
            setPadding(24, 14, 24, 14)
        }
        val text = pill("TEST: copy numbers")
        val thread = HandlerThread("test-readout").apply { start() }
        activity.window.addOnFrameMetricsAvailableListener(Window.OnFrameMetricsAvailableListener { _, m, _ ->
            fun ms(id: Int) = m.getMetric(id) / 1_000_000f
            if (m.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return@OnFrameMetricsAvailableListener
            synchronized(lock) {
                val t = ms(FrameMetrics.TOTAL_DURATION)
                total.add(t)
                ui.add(ms(FrameMetrics.INPUT_HANDLING_DURATION) + ms(FrameMetrics.ANIMATION_DURATION) + ms(FrameMetrics.LAYOUT_MEASURE_DURATION) + ms(FrameMetrics.DRAW_DURATION))
                if (Build.VERSION.SDK_INT >= 31) {
                    gpu.add(ms(FrameMetrics.GPU_DURATION))
                    if (t > ms(FrameMetrics.DEADLINE)) late++
                } else if (t > 16.7f) late++
            }
        }, Handler(thread.looper))
        val worker = Handler(thread.looper)
        if (log == null) runCatching {
            val file = File(activity.filesDir, "test_memory.txt")
            if (file.exists()) before = file.readLines().takeLast(14).joinToString("\n")
            file.writeText("")
            log = file
        }
        var numbers = ""
        val every = 3
        val tick = object : Runnable {
            override fun run() {
                if (activity.isDestroyed) { thread.quitSafely(); return }
                val t: List<Float>; val u: List<Float>; val g: List<Float>; val l: List<Float>; val lateNow: Int
                synchronized(lock) {
                    t = total; u = ui; g = gpu; l = light; lateNow = late
                    total = ArrayList(); ui = ArrayList(); gpu = ArrayList(); light = ArrayList(); late = 0
                }
                val hz = activity.window.decorView.display?.refreshRate?.toInt() ?: 0
                numbers = (if (probing.isEmpty()) "" else "$probing\n") + "TOP LIGHT TEST 4 | ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, $hz Hz\n" +
                    "App: ${t.size / every} fps, ${if (t.isEmpty()) 0 else lateNow * 100 / t.size}% late, frame ${p(t, .5)}/${p(t, .95)} ms, code ${p(u, .5)}/${p(u, .95)}, graphics ${p(g, .5)}/${p(g, .95)}\n" +
                    "Light: ${if (lightOn) "on" else "off"} on $place, ${l.size / every} fps, ${p(l, .5)}/${p(l, .95)} ms, $gpuName $lightError\n" +
                    "$memoryLine\n${screen(activity)}\n" +
                    "Last crash: ${exits(activity, false)}"
                if (t.isNotEmpty()) {
                    val music = activity.getSystemService(android.media.AudioManager::class.java).isMusicActive
                    speed.add("${SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())} app ${t.size / every}, light ${l.size / every} on $place, given %.0f, touched ${(android.os.SystemClock.uptimeMillis() - touchedAt) / 1000} s ago, music ${if (music) "on" else "off"}".format(Locale.US, activity.window.decorView.display?.refreshRate ?: 0f))
                    if (speed.size > 40) speed.removeAt(0)
                }
                worker.post { memoryLine = memory() }
                Log.i("READOUT", numbers)
                main.postDelayed(this, every * 1000L)
            }
        }
        text.setOnClickListener {
            val saved = runCatching { File(activity.filesDir, CRASH_FILE).readText() }.getOrDefault("none")
            val all = "$numbers\n\n== Screen\n${allModes(activity)}\n${probe.toList().joinToString("\n")}\n\n== Battery check\n${battery.toList().joinToString("\n")}\n\n== Speed every 3 s\n${synchronized(speed) { speed.joinToString("\n") }}\n\n== Memory\n${synchronized(history) { history.joinToString("\n") }}\n\n== Memory last time\n$before\n\n== Exits\n${exits(activity, true)}\n\n== Saved crash\n$saved"
            activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Dreamin test", all))
            Toast.makeText(activity, "Copied. Paste it in the chat.", Toast.LENGTH_LONG).show()
        }
        val check = pill("TEST: battery check")
        check.setOnClickListener { batteryCheck(activity, check) }
        val row = android.widget.LinearLayout(activity).apply { addView(check); addView(text, android.widget.LinearLayout.LayoutParams(-2, -2).apply { leftMargin = 16 }) }
        val params = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        params.topMargin = (212 * activity.resources.displayMetrics.density).toInt()
        activity.addContentView(row, params)
        main.postDelayed(tick, every * 1000L)
    }
}
