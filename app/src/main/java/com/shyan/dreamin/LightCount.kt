package com.shyan.dreamin

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shyan.dreamin.ui.components.LightPlace
import java.util.concurrent.atomic.AtomicIntegerArray
import java.util.concurrent.atomic.AtomicLong

/** Test builds only. */
object LightCount {
    val drawn = AtomicIntegerArray(2)
    val ms = AtomicLong()
    /** Makes the paused light stand still, for the battery check. */
    var still by mutableStateOf(false)
    /** Every shown picture: which view, when, and how far the light had moved. */
    class Shown(val place: LightPlace, val at: Long, val time: Float)
    val shown = java.util.concurrent.ConcurrentLinkedQueue<Shown>()
    /** When the header folded away or came back. */
    val covers = java.util.concurrent.ConcurrentLinkedQueue<Pair<Long, Boolean>>()
    fun covered(is_: Boolean) { covers.add(android.os.SystemClock.uptimeMillis() to is_) }
    fun add(place: LightPlace, took: Long, time: Float) {
        drawn.incrementAndGet(place.ordinal); ms.addAndGet(took)
        shown.add(Shown(place, android.os.SystemClock.uptimeMillis(), time)); while (shown.size > 4000) shown.poll()
    }
}
