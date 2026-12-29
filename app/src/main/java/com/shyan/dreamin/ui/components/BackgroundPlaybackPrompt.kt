package com.shyan.dreamin.ui.components

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.shyan.dreamin.ui.theme.LocalDreaminColors
import kotlinx.coroutines.delay

private const val PREFS_NAME = "dreamin_prompts"
private const val KEY_ASKED = "asked_background_playback"

/** How long music plays before the prompt shows, so it never covers the tap that started it. */
private const val PROMPT_DELAY_MS = 1_500L

/**
 * Whether to ask once to let Dreamin run in the background. Many phones close apps that are
 * battery optimized, which stops the music, so the ask comes the first time a song plays and the
 * app is still optimized. It never comes again once asked, whatever the answer.
 */
fun shouldAskForBackgroundPlayback(
    isUnrestricted: Boolean,
    alreadyAsked: Boolean,
    isPlaying: Boolean
): Boolean = isPlaying && !isUnrestricted && !alreadyAsked

/** True once the question about running in the background was asked. */
fun wasAskedForBackgroundPlayback(context: Context): Boolean =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_ASKED, false)

/** True when Android already lets Dreamin run in the background without battery limits. */
fun isRunningUnrestricted(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

/**
 * Opens Android's own "let this app run in the background" dialog for Dreamin. Falls back to the
 * battery optimization list on phones that hide the dialog.
 */
@SuppressLint("BatteryLife") // Dreamin is installed from the owner's PC, not the Play Store.
fun openBackgroundPlaybackSettings(context: Context) {
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
        .setData(Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(direct)
    } catch (e: ActivityNotFoundException) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (ignored: ActivityNotFoundException) {
            // Nothing to open on this phone; the music keeps playing either way.
        }
    }
}

/** Shows the one-time ask when music starts and the phone may close Dreamin to save battery. */
@Composable
fun BackgroundPlaybackPrompt(isPlaying: Boolean) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    var showDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        delay(PROMPT_DELAY_MS)
        if (shouldAskForBackgroundPlayback(
                isUnrestricted = isRunningUnrestricted(context),
                alreadyAsked = prefs.getBoolean(KEY_ASKED, false),
                isPlaying = true
            )
        ) {
            showDialog = true
        }
    }

    if (!showDialog) return

    val colors = LocalDreaminColors.current
    val markAsked = {
        prefs.edit().putBoolean(KEY_ASKED, true).apply()
        showDialog = false
    }
    AlertDialog(
        onDismissRequest = markAsked,
        containerColor = colors.surfaceHigh,
        titleContentColor = colors.onSurface,
        title = {
            Text(
                "Keep music playing",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface
            )
        },
        text = {
            Text(
                "Your phone may close Dreamin in the background to save battery, which stops " +
                    "your music. Let Dreamin run in the background so songs keep playing with " +
                    "the screen off.",
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            TextButton(onClick = {
                markAsked()
                openBackgroundPlaybackSettings(context)
            }) { Text("Allow", color = colors.onSurface, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = markAsked) { Text("Not now", color = colors.onSurfaceVariant) }
        }
    )
}
