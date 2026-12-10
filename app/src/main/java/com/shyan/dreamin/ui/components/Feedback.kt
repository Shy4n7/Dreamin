package com.shyan.dreamin.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shyan.dreamin.ui.theme.DreaminHaptics
import com.shyan.dreamin.ui.theme.DreaminMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Small feedback pieces shared across screens, so a like, a refused input and a finished action
 * feel the same everywhere. Each one follows LocalReducedMotion: with "Remove animations" on, the
 * state still changes and the haptic still plays, but nothing moves.
 */

/** Scale for a favourite button: a springy pop when liked, a small settle when unliked. */
@Stable
class LikePop internal constructor(
    private val scope: CoroutineScope,
    private val haptics: DreaminHaptics,
    private val reducedMotion: () -> Boolean
) {
    internal val scale = Animatable(1f)
    val value: Float get() = scale.value

    /** Call with the state the button is moving to. */
    fun play(liked: Boolean) {
        if (liked) haptics.confirm() else haptics.tick()
        if (reducedMotion()) return
        scope.launch {
            scale.animateTo(0.88f, tween(DreaminMotion.DurationInstant, easing = FastOutLinearInEasing))
            if (liked) {
                scale.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMedium))
            } else {
                scale.animateTo(1f, DreaminMotion.quick())
            }
        }
    }
}

@Composable
fun rememberLikePop(haptics: DreaminHaptics): LikePop {
    val scope = rememberCoroutineScope()
    val reduced by rememberUpdatedState(LocalReducedMotion.current)
    return remember(scope, haptics) { LikePop(scope, haptics) { reduced } }
}

/**
 * A short horizontal shake each time [trigger] changes to a new value above zero, for an input
 * that was refused. Three swings that die out, about a third of a second in all.
 */
@Composable
fun Modifier.shakeOn(trigger: Int, distance: Dp = 8.dp): Modifier {
    val offset = remember { Animatable(0f) }
    val reduced = LocalReducedMotion.current
    val px = with(LocalDensity.current) { distance.toPx() }
    LaunchedEffect(trigger) {
        if (trigger <= 0 || reduced) return@LaunchedEffect
        offset.snapTo(0f)
        offset.animateTo(0f, keyframes {
            durationMillis = 340
            px at 50
            -px * 0.8f at 120
            px * 0.5f at 190
            -px * 0.25f at 260
            0f at 340
        })
    }
    return this.graphicsLayer { translationX = offset.value }
}

/** What an action button shows: its icon, a spinner while working, then a tick or a warning. */
enum class ActionPhase { Idle, Working, Done, Failed }

/**
 * Follows a busy flag and a result. While [busy] is true it reports Working. When [resultId] changes
 * to one it hasn't seen, it plays a haptic, calls [onResult] once, reports Done or Failed for
 * [holdMillis] and then goes back to Idle. A result that was already there when the screen opened
 * is not replayed.
 */
@Composable
fun rememberActionPhase(
    busy: Boolean,
    resultId: Long,
    succeeded: Boolean?,
    haptics: DreaminHaptics,
    holdMillis: Long = 1600,
    onResult: (succeeded: Boolean) -> Unit = {}
): ActionPhase {
    val currentOnResult by rememberUpdatedState(onResult)
    var shownResult by remember { mutableStateOf<Boolean?>(null) }
    var seenId by remember { mutableStateOf(resultId) }
    LaunchedEffect(resultId) {
        if (resultId == seenId || succeeded == null) return@LaunchedEffect
        seenId = resultId
        shownResult = succeeded
        if (succeeded) haptics.confirm() else haptics.reject()
        currentOnResult(succeeded)
        delay(holdMillis)
        shownResult = null
    }
    return when {
        busy -> ActionPhase.Working
        shownResult == true -> ActionPhase.Done
        shownResult == false -> ActionPhase.Failed
        else -> ActionPhase.Idle
    }
}

/**
 * The content of an icon button that moves from its icon to a spinner and then to a tick or a
 * warning, without the button changing size. [idle] draws the normal icon.
 */
@Composable
fun ActionPhaseIcon(
    phase: ActionPhase,
    tint: Color,
    errorTint: Color,
    iconSize: Dp = 22.dp,
    idle: @Composable () -> Unit
) {
    val reduced = LocalReducedMotion.current
    AnimatedContent(
        targetState = phase,
        transitionSpec = {
            if (reduced) {
                fadeIn(tween(DreaminMotion.DurationShort)) togetherWith fadeOut(tween(DreaminMotion.DurationShort))
            } else {
                (scaleIn(DreaminMotion.emphasized(), initialScale = 0.6f) + fadeIn(tween(DreaminMotion.DurationShort)))
                    .togetherWith(scaleOut(tween(DreaminMotion.DurationInstant), targetScale = 0.6f) + fadeOut(tween(DreaminMotion.DurationInstant)))
            }
        },
        contentAlignment = Alignment.Center,
        label = "action_phase"
    ) { p ->
        Box(Modifier.size(iconSize), contentAlignment = Alignment.Center) {
            when (p) {
                ActionPhase.Idle -> idle()
                ActionPhase.Working -> CircularProgressIndicator(
                    modifier = Modifier.size(iconSize - 4.dp),
                    color = tint,
                    strokeWidth = 2.dp
                )
                ActionPhase.Done -> Icon(Icons.Filled.Check, contentDescription = "Done", tint = tint, modifier = Modifier.size(iconSize))
                ActionPhase.Failed -> Icon(Icons.Filled.ErrorOutline, contentDescription = "Failed", tint = errorTint, modifier = Modifier.size(iconSize))
            }
        }
    }
}
