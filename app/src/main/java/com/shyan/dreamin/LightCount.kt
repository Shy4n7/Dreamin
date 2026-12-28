package com.shyan.dreamin

import com.shyan.dreamin.ui.components.LightPlace
import java.util.concurrent.atomic.AtomicIntegerArray
import java.util.concurrent.atomic.AtomicLong

/** Test builds only. */
object LightCount {
    val drawn = AtomicIntegerArray(2)
    val ms = AtomicLong()
    fun add(place: LightPlace, took: Long) { drawn.incrementAndGet(place.ordinal); ms.addAndGet(took) }
}
