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
    fun add(place: LightPlace, took: Long) { drawn.incrementAndGet(place.ordinal); ms.addAndGet(took) }
}
