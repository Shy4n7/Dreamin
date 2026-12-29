package com.shyan.dreamin

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel
import com.shyan.dreamin.data.local.AppDatabase
import com.shyan.dreamin.ui.screens.MusicPlayerScreen
import com.shyan.dreamin.ui.theme.ResonanceTheme
import com.shyan.dreamin.data.model.PlaybackState
import com.shyan.dreamin.ui.components.BackgroundPlaybackPrompt
import com.shyan.dreamin.ui.components.requestHighestFrameRate
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen

class MainActivity : ComponentActivity() {
    // Same activity-scoped instance that MusicPlayerScreen gets from viewModel().
    private val playerViewModel: MusicPlayerViewModel by viewModels()

    private val notificationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        val startTime = System.currentTimeMillis()

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Keep the splash until the saved name is known (so the first frame is the real screen, not
        // a blank placeholder), but never longer than SPLASH_MAX_MS.
        splashScreen.setKeepOnScreenCondition {
            playerViewModel.uiState.value.userName == null &&
                System.currentTimeMillis() - startTime < SPLASH_MAX_MS
        }
        lifecycle.addObserver(LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> playerViewModel.setAppVisible(true)
                Lifecycle.Event.ON_STOP -> playerViewModel.setAppVisible(false)
                else -> Unit
            }
        })

        // Enforce 120Hz / highest refresh rate on device displays for buttery smooth scrolls
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val display = display
                val modes = display?.supportedModes
                val maxRefreshMode = modes?.maxByOrNull { it.refreshRate }
                if (maxRefreshMode != null) {
                    val lp = window.attributes
                    lp.preferredDisplayModeId = maxRefreshMode.modeId
                    lp.preferredRefreshRate = maxRefreshMode.refreshRate
                    window.attributes = lp
                }
            } catch (e: Exception) {
                // Fallback gracefully if display mode is locked by OS
            }
        }

        // Kick off DB connection on IO immediately — runs in parallel with Compose inflation
        AppDatabase.warmUp(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                // Not over the first opening, which has its own question.
                lifecycleScope.launch {
                    playerViewModel.uiState.first { it.userName != null && !it.isFirstOpening }
                    delay(PERMISSION_WAIT_MS)
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }

        setContent {
            val view = LocalView.current
            LaunchedEffect(view) { view.requestHighestFrameRate() }
            ResonanceTheme {
                MusicPlayerScreen()
                val isPlaying by remember {
                    playerViewModel.uiState
                        .map { it.playbackState is PlaybackState.Playing }
                        .distinctUntilChanged()
                }.collectAsState(initial = false)
                BackgroundPlaybackPrompt(isPlaying = isPlaying)
            }
        }
        TestReadout.attach(this)
    }

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        TestReadout.touchedAt = android.os.SystemClock.uptimeMillis()
        return super.dispatchTouchEvent(event)
    }

    private companion object {
        const val SPLASH_MAX_MS = 700L

        /** Lets Home come up first, so the question doesn't stand over an empty screen. */
        const val PERMISSION_WAIT_MS = 900L
    }
}
