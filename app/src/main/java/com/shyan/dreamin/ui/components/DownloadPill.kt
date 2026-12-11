package com.shyan.dreamin.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Where the current song stands on being saved for offline listening. */
@Immutable
sealed interface DownloadStatus {
    data object NotSaved : DownloadStatus
    /** [progress] is 0 to 1, or null before the first bytes arrive. */
    data class Saving(val progress: Float?) : DownloadStatus
    data object Saved : DownloadStatus
}

fun downloadStatusOf(isDownloaded: Boolean, isDownloading: Boolean, progress: Float?): DownloadStatus = when {
    isDownloaded -> DownloadStatus.Saved
    isDownloading -> DownloadStatus.Saving(progress)
    else -> DownloadStatus.NotSaved
}

/** The short text on the button. While saving it shows only the percent, so the row fits small phones. */
fun downloadLabel(status: DownloadStatus): String = when (status) {
    DownloadStatus.NotSaved -> "Save"
    is DownloadStatus.Saving -> status.progress?.let { "${kotlin.math.round(it * 100f).toInt()}%" } ?: "Saving"
    DownloadStatus.Saved -> "Saved"
}

/** What a screen reader says for the button. */
fun downloadDescription(status: DownloadStatus): String = when (status) {
    DownloadStatus.NotSaved -> "Save song for offline listening"
    is DownloadStatus.Saving -> status.progress?.let { "Saving, ${kotlin.math.round(it * 100f).toInt()} percent" } ?: "Saving"
    DownloadStatus.Saved -> "Saved for offline listening. Tap for options"
}

/**
 * The Now playing download button: an arrow inside a ring that fills as the song saves, with a
 * short label. Tapping it saves the song, or, once saved, asks [onClick] what to do with it.
 */
@Composable
fun DownloadPill(
    status: DownloadStatus,
    accent: Color,
    surface: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val target = when (status) {
        DownloadStatus.NotSaved -> 0f
        is DownloadStatus.Saving -> status.progress ?: 0f
        DownloadStatus.Saved -> 1f
    }
    val ring by animateFloatAsState(targetValue = target, animationSpec = tween(220), label = "download_ring")
    val label = downloadLabel(status)
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(surface)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = downloadDescription(status)
            }
            .padding(start = 8.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(modifier = Modifier.size(32.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 2.5.dp.toPx()
                val inset = stroke / 2f
                drawArc(
                    color = Color.White.copy(alpha = 0.14f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                    style = Stroke(width = stroke)
                )
                if (ring > 0f) {
                    drawArc(
                        color = accent,
                        startAngle = -90f,
                        sweepAngle = 360f * ring,
                        useCenter = false,
                        topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                        size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }
            }
            Icon(
                imageVector = if (status == DownloadStatus.Saved) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                contentDescription = null,
                tint = if (status == DownloadStatus.NotSaved) Color.White else accent,
                modifier = Modifier.size(18.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1
        )
    }
}
