package com.shyan.dreamin.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shyan.dreamin.data.service.UpdateCheck
import com.shyan.dreamin.ui.theme.DreaminMotion
import com.shyan.dreamin.ui.theme.LocalDreaminColors
import com.shyan.dreamin.util.logIgnored

private const val MAX_FONT_SCALE = 1.2f

/** Opens the page with the newest release. */
@Composable
fun rememberOpenReleasePage(): () -> Unit {
    val links = LocalUriHandler.current
    return remember(links) {
        {
            // A phone without a browser has nothing to open the page with.
            try { links.openUri(UpdateCheck.RELEASE_PAGE) } catch (e: Exception) { e.logIgnored("UpdatePill") }
        }
    }
}

/** Says that [version] is out. Tapping it opens the page to get it from. Shows nothing without a version. */
@Composable
fun UpdatePill(version: String?, modifier: Modifier = Modifier) {
    val colors = LocalDreaminColors.current
    val openReleasePage = rememberOpenReleasePage()
    // Keeps its words while it fades out.
    var shown by remember { mutableStateOf(version) }
    if (version != null) shown = version
    AnimatedVisibility(
        visible = version != null,
        enter = fadeIn(tween(DreaminMotion.DurationMedium)),
        exit = fadeOut(tween(DreaminMotion.DurationShort)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(colors.surfaceHighest.copy(alpha = 0.92f))
                .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Open the download page", onClick = openReleasePage)
                .padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Filled.ArrowDownward, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
            // The header around it has a fixed height, so the largest text sizes would be cut off.
            val density = LocalDensity.current
            val style = MaterialTheme.typography.labelLarge
            val shrink = minOf(density.fontScale, MAX_FONT_SCALE) / density.fontScale
            Text(
                "Update to ${shown.orEmpty()}",
                style = style,
                fontSize = style.fontSize * shrink,
                lineHeight = style.lineHeight * shrink,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1
            )
        }
    }
}
