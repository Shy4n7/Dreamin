package com.shyan.dreamin.ui.components

import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.LocalDreaminColors

import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.shyan.dreamin.viewmodel.UiMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

@Composable
fun DreaminSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    val colors = LocalDreaminColors.current
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        Snackbar(
            snackbarData = data,
            shape = DreaminShapes.large,
            containerColor = colors.surfaceHighest,
            contentColor = Color.White,
            actionColor = Color.White
        )
    }
}

@Composable
fun CollectUiMessages(messages: Flow<UiMessage>, hostState: SnackbarHostState) {
    LaunchedEffect(messages, hostState) {
        messages.collect { message ->
            launch {
                hostState.currentSnackbarData?.dismiss()
                var isActionTaken = false
                try {
                    val result = hostState.showSnackbar(
                        message = message.text,
                        actionLabel = message.actionLabel,
                        // Something is about to be gone for good, so there is more time to change one's mind.
                        duration = if (message.onGone != null) SnackbarDuration.Long else SnackbarDuration.Short
                    )
                    isActionTaken = result == SnackbarResult.ActionPerformed
                    if (isActionTaken) message.onAction?.invoke()
                } finally {
                    if (!isActionTaken) message.onGone?.invoke()
                }
            }
        }
    }
}
