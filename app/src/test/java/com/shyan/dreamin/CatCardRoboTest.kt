package com.shyan.dreamin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.ui.screens.*
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class, qualifiers = "w432dp-h960dp-400dpi")
class CatCardRoboTest : RoboPictures() {
    private val did = mutableListOf<String>()
    private var isOnline by mutableStateOf(false); private var downloads by mutableStateOf(42); private var isShown: Boolean? = null
    private fun home(own: Boolean = false, scale: Float = 1f, rtl: Boolean = false) {
        checkNotNull(context); rule.mainClock.autoAdvance = false
        rule.setContent { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale), androidx.compose.ui.platform.LocalLayoutDirection provides if (rtl) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr) { Box(Modifier.fillMaxSize().background(Color(0xFF07070A)).background(Brush.verticalGradient(0f to Color(0x77A81F1F), 0.3f to Color.Transparent))) {
            HomeScreen(bottomPadding = 90.dp, trendingCharts = emptyList(), recommendations = emptyList(), recentlyPlayed = if (own) List(6) { song(it + 2) } else emptyList(), topSongs = if (own) List(6) { song(it) } else emptyList(),
                currentSong = null, isSearchActive = false, searchQuery = "", searchResults = emptyList(), isLoadingChart = false, isLoadingMoreSearch = false, hasMoreSearchResults = false, recommendationSeedTitle = null, userName = "Shyan",
                playlists = if (own) listOf(com.shyan.dreamin.data.local.Playlist(1, "Blue Pill", 0, covers[5], 316)) else emptyList(), recentSearches = emptyList(), lastSession = null,
                onSongClick = {}, onAddToQueue = {}, onSearchChange = {}, onClearSearch = {}, onRefresh = { did += "retry" }, isOnline = isOnline, downloads = downloads, onOpenDownloads = { did += "downloads" }, onNotLoadedShown = { isShown = it })
        } } }
        frames(80); Thread.sleep(300); frames(30)
    }
    private fun heard() = rule.onAllNodes(SemanticsMatcher("says something") { it.config.getOrNull(SemanticsProperties.Text) != null || it.config.getOrNull(SemanticsProperties.ContentDescription) != null }).fetchSemanticsNodes().map { n -> (n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } ?: "") + (n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(prefix = "[", postfix = "]") ?: "") }

    @Test fun offline() {
        home(); shot("a1_offline"); assertEquals(true, isShown); println("HEARD ${heard()}"); assertEquals(1, heard().count { it.contains("No internet") }); assertFalse(heard().any { it.contains("cat", ignoreCase = true) })
        rule.onNodeWithText("Your downloads").performClick(); rule.onNodeWithText("Retry").performClick(); assertEquals(listOf("downloads", "retry"), did)
        downloads = 0; frames(20); shot("a2_no_downloads"); rule.onNodeWithText("Your downloads").assertDoesNotExist(); rule.onNodeWithText("Retry").assertExists(); rule.onNodeWithText("0", substring = true).assertDoesNotExist()
        isOnline = true; frames(20); shot("a3_online"); rule.onNodeWithText("Couldn't load songs. Try again in a moment.").assertExists()
    }
    @Test fun offlineBelowOwn() { home(own = true); shot("a4_own"); println("SHOWN at first: $isShown"); toEnd(); shot("a5_own_end"); assertEquals(true, isShown) }
    @Test fun offlineLarge() { home(scale = 2f); shot("a6_large"); rule.onNodeWithText("Retry").assertIsDisplayed() }
    @Test @org.robolectric.annotation.Config(qualifiers = "w320dp-h640dp-320dpi") fun offlineSmall() { home(scale = 1.5f); shot("a7_small"); toEnd(); shot("a7b_small_end"); rule.onNodeWithText("Retry").assertIsDisplayed() }
    @Test fun offlineRtl() { home(rtl = true); shot("a8_rtl") }
}
