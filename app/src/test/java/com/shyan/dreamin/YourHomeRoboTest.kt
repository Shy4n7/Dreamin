package com.shyan.dreamin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.shyan.dreamin.data.local.Playlist
import com.shyan.dreamin.data.local.UserPreferencesDataStore
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.data.model.HomeSection.*
import com.shyan.dreamin.ui.screens.*
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class, qualifiers = "w432dp-h960dp-400dpi")
class YourHomeRoboTest : RoboPictures() {
    private var layout by mutableStateOf(HomeLayout())
    private var changes = 0
    private fun home(name: String = "", own: Boolean = true, charts: Boolean = true, loading: Boolean = false, update: String? = null, scale: Float = 1f) {
        checkNotNull(context); rule.mainClock.autoAdvance = false
        rule.setContent { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) { Box(Modifier.fillMaxSize().background(Color(0xFF07070A))) {
            HomeScreen(bottomPadding = 90.dp, trendingCharts = if (charts) List(10) { song(it) } else emptyList(), recommendations = if (own) List(8) { song(it + 4) } else emptyList(), recentlyPlayed = if (own) List(6) { song(it + 2) } else emptyList(), topSongs = if (own) List(6) { song(it) } else emptyList(),
                currentSong = null, isSearchActive = false, searchQuery = "", searchResults = emptyList(), isLoadingChart = loading, isLoadingMoreSearch = false, hasMoreSearchResults = false, recommendationSeedTitle = "Karan Aujla", userName = name,
                playlists = if (own) listOf(Playlist(1, "Blue Pill", 0, covers[5], 316)) else emptyList(), recentSearches = emptyList(), lastSession = if (own) UserPreferencesDataStore.LastSession(song(3), 60_000) else null,
                onSongClick = {}, onAddToQueue = {}, onSearchChange = {}, onClearSearch = {}, onRefresh = {}, updateVersion = update, homeLayout = layout, onHomeLayoutChange = { layout = it; changes++ }, hasNews = news, onOpenYourDreamin = { opened = true })
        } } }
        frames(80); Thread.sleep(300); frames(30)
    }
    private val list get() = rule.onAllNodes(hasScrollToIndexAction()).onFirst()
    private fun dialogShot(name: String) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); val w = org.robolectric.shadows.ShadowDialog.getLatestDialog()?.window; if (w == null) shot(name) else windowShot(name, w) }
    private fun windowShot(name: String, window: android.view.Window) {
        val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()); looper.idle(); val v = window.decorView
        val all = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); var r = -1
        android.view.PixelCopy.request(window, all, { r = it }, android.os.Handler(android.os.Looper.getMainLooper())); looper.idle(); check(r == 0)
        val o = java.io.ByteArrayOutputStream(); android.graphics.Bitmap.createScaledBitmap(all, 720, 720 * all.height / all.width, true).compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, o)
        android.util.Base64.encodeToString(o.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, p -> println("SHOT $name %03d ".format(i) + p) }
    }

    @Test fun catOnHome() { news = true; home("Shyan", update = "1.7"); shot("h1_dot"); rule.onNodeWithContentDescription("Your Dreamin").performClick(); assertTrue(opened) }
    private var news = false; private var opened = false
    @Test fun homeAndSheet() {
        home(update = "1.6"); rule.onNodeWithText("Good", substring = true).assertExists(); shot("a1_home_no_name")
        toEnd(); frames(60); shot("a2_end"); rule.onNodeWithText("Edit Home").performClick(); frames(90); Thread.sleep(200); frames(30); dialogShot("a3_sheet")
        rule.onNodeWithContentDescription("Show Trending now on Home").performClick(); rule.onNodeWithContentDescription("Show Recently played on Home").performClick(); frames(40)
        assertEquals(setOf(Trending, RecentlyPlayed), layout.hidden); dialogShot("a4_hidden")
    }
    private fun editor(scale: Float = 1f) {
        checkNotNull(context); rule.mainClock.autoAdvance = false
        val looks = mapOf(Playlists to HomeSectionLook("Playlists", listOf(covers[5])), JumpBackIn to HomeSectionLook("Jump back in", listOf(covers[3])), RecentlyPlayed to HomeSectionLook("Recently played", covers.subList(2, 6)), TopSongs to HomeSectionLook("Your top songs", covers.take(2)), ForYou to HomeSectionLook("More like Karan Aujla and a very long artist name", covers.subList(6, 10)), Trending to HomeSectionLook("Trending now", emptyList()))
        rule.setContent { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) { Box(Modifier.fillMaxSize().background(Color(0xFF14141E)).padding(top = 40.dp)) { HomeLayoutEditor(layout, looks, { layout = it; changes++ }) } } }
        frames(60); Thread.sleep(300); frames(30)
    }
    private fun handle(section: HomeSection) = rule.onAllNodesWithContentDescription("Reorder")[layout.order.indexOf(section).let { at -> val tops = rule.onAllNodesWithContentDescription("Reorder").fetchSemanticsNodes().map { it.boundsInRoot.top }; tops.indexOf(tops.sorted()[at]) }]
    @Test fun dragging() {
        editor(); rule.onNodeWithText("Reset").assertDoesNotExist()
        val row = 60 * rule.activity.resources.displayMetrics.density
        // Down to the bottom and beyond, then up again in one go.
        val top = handle(Playlists); top.performTouchInput { down(center); repeat(8) { moveBy(Offset(0f, row / 4)) } }; frames(20); shot("b1_dragging"); assertEquals(0, changes)
        top.performTouchInput { repeat(60) { moveBy(Offset(0f, row / 4)) }; up() }; frames(60)
        assertEquals(listOf(JumpBackIn, RecentlyPlayed, TopSongs, ForYou, Trending, Playlists), layout.order); assertEquals(1, changes)
        handle(TopSongs).performTouchInput { down(center); repeat(12) { moveBy(Offset(0f, -row / 4)) }; up() }; frames(60)
        assertEquals(listOf(TopSongs, JumpBackIn, RecentlyPlayed, ForYou, Trending, Playlists), layout.order); shot("b2_moved")
        rule.onNodeWithText("Reset").performClick(); frames(60); assertEquals(HomeLayout(), layout)
    }
    @Test fun lastOneStays() {
        editor(); listOf("Playlists", "Jump back in", "Recently played", "Your top songs", "Trending now").forEach { rule.onNodeWithContentDescription("Show $it on Home").performClick(); frames(10) }
        assertEquals(listOf(ForYou), layout.shown); rule.onNodeWithContentDescription("Show More like Karan Aujla and a very long artist name on Home").performClick(); frames(20)
        assertEquals(listOf(ForYou), layout.shown); rule.onNodeWithText("Home keeps at least one part").assertExists(); shot("b3_last")
        rule.onNodeWithContentDescription("Show Playlists on Home").performClick(); frames(20); assertEquals(listOf(Playlists, ForYou), layout.shown); rule.onNodeWithText("Drag to move, tap the eye to hide").assertExists()
    }
    @Test fun moveForScreenReaders() {
        editor(); val n = rule.onAllNodes(SemanticsMatcher("moves") { it.config.getOrNull(SemanticsActions.CustomActions)?.any { a -> a.label == "Move down" } == true }).fetchSemanticsNodes().minBy { it.boundsInRoot.top }
        rule.runOnUiThread { n.config[SemanticsActions.CustomActions].first { it.label == "Move down" }.action() }; frames(40); assertEquals(listOf(JumpBackIn, Playlists), layout.order.take(2))
    }
    @Test fun largeText() { editor(1.8f); shot("b4_large") }
    @Test @org.robolectric.annotation.Config(qualifiers = "w360dp-h640dp-320dpi") fun small() { layout = HomeLayout().hide(Trending); editor(1.3f); shot("b5_small") }
    @Test fun ownOrder() { layout = HomeLayout.fromSaved("top_songs,-recently_played,playlists,for_you,-trending,-jump_back_in"); home("Shyan"); shot("c1_own_order"); rule.onNodeWithText("Recently played").assertDoesNotExist(); toEnd(); frames(20); rule.onNodeWithText("Trending now").assertDoesNotExist() }
    @Test fun neverEmpty() { layout = HomeLayout.fromSaved("playlists,-recently_played,-top_songs,-for_you,-trending,-jump_back_in"); home(own = false); frames(120); rule.onNodeWithText("Trending now").assertExists(); shot("c2_rest") }
    @Test fun nothingAtAll() { layout = HomeLayout.fromSaved("playlists,-recently_played,-top_songs,-for_you,-trending,-jump_back_in"); home(own = false, charts = false); frames(120); rule.onNodeWithText("Retry").assertExists() }
    @Test fun loadingWithChartsHidden() { layout = HomeLayout.fromSaved("playlists,recently_played,-for_you,-trending"); home(charts = false, loading = true); rule.onNodeWithText("Recently played").assertExists() }
}
