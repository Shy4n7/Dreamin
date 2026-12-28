package com.shyan.dreamin.ui.components

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection

/**
 * Leaves the room of the status and navigation bar free, also while they are hidden. Android says at times
 * that a hidden bar has no size, so the largest size it has had counts until the phone is turned.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Modifier.steadyBarsPadding(): Modifier {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val bars = WindowInsets.systemBarsIgnoringVisibility
    val seen = remember(LocalConfiguration.current.orientation, density) { IntArray(4) }
    val now = intArrayOf(bars.getLeft(density, direction), bars.getTop(density), bars.getRight(density, direction), bars.getBottom(density))
    for (i in seen.indices) seen[i] = maxOf(seen[i], now[i])
    return with(density) { absolutePadding(seen[0].toDp(), seen[1].toDp(), seen[2].toDp(), seen[3].toDp()) }
}
