package com.shyan.dreamin.ui.components

import android.os.Build
import android.view.View

/**
 * Asks for the screen's highest refresh rate whenever this view draws. From Android 15 on, a view that
 * asks for nothing only gets about 60 frames a second while nobody touches the screen. It asks for
 * nothing while it stands still or is hidden, so the screen can still slow down then.
 */
fun View.requestHighestFrameRate() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
    val highest = display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: return
    requestedFrameRate = highest
}
