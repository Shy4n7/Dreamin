package com.shyan.dreamin.ui.components

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

private val EDGE_ZONE = 64.dp

/** Top speed while a dragged row sits at the very edge: 14 dp per frame at 60 Hz. */
private val MAX_SPEED_PER_SECOND = 840.dp
private const val MAX_FRAME_SECONDS = 0.05f

/**
 * Scrolls [listState] while the dragged row with [draggingKey] is held near the top or bottom
 * edge. Speed grows the deeper the row goes into the edge zone and is measured per second, so it
 * feels the same on 60 Hz and 120 Hz screens. [onScrolled] receives each scrolled distance so the
 * caller can keep the row under the finger.
 */
@Composable
fun ReorderEdgeAutoScroll(
    draggingKey: Any?,
    listState: LazyListState,
    dragOffsetY: () -> Float,
    onScrolled: (Float) -> Unit
) {
    val density = LocalDensity.current
    val edgePx = with(density) { EDGE_ZONE.toPx() }
    val maxSpeedPx = with(density) { MAX_SPEED_PER_SECOND.toPx() }
    val currentDragOffsetY by rememberUpdatedState(dragOffsetY)
    val currentOnScrolled by rememberUpdatedState(onScrolled)
    LaunchedEffect(draggingKey, edgePx, maxSpeedPx) {
        val key = draggingKey ?: return@LaunchedEffect
        var lastFrameNanos = 0L
        while (true) {
            val frameNanos = withFrameNanos { it }
            val dt = if (lastFrameNanos == 0L) 0f else ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceAtMost(MAX_FRAME_SECONDS)
            lastFrameNanos = frameNanos
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == key } ?: continue
            val top = item.offset + currentDragOffsetY()
            val bottom = top + item.size
            val depth = when {
                top < info.viewportStartOffset + edgePx ->
                    -((info.viewportStartOffset + edgePx - top) / edgePx).coerceIn(0f, 1f)
                bottom > info.viewportEndOffset - edgePx ->
                    ((bottom - (info.viewportEndOffset - edgePx)) / edgePx).coerceIn(0f, 1f)
                else -> 0f
            }
            if (depth == 0f || dt == 0f) continue
            val consumed = listState.scrollBy(depth * maxSpeedPx * dt)
            if (consumed != 0f) currentOnScrolled(consumed)
        }
    }
}
