package com.shyan.dreamin.util

import kotlin.coroutines.cancellation.CancellationException

/**
 * For best-effort work whose failure is safe to ignore: logs the error at debug level
 * instead of swallowing it silently, and rethrows [CancellationException] so coroutine
 * cancellation is never lost.
 */
fun Throwable.logIgnored(tag: String) {
    if (this is CancellationException) throw this
    android.util.Log.d(tag, "Ignored ${this::class.java.simpleName}: $message")
}
