package com.shyan.dreamin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.data.model.SpotifyImportState.*
import com.shyan.dreamin.ui.screens.*
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class, qualifiers = "w432dp-h960dp-400dpi")
class FirstPageRoboTest : RoboPictures() {
    private var state by mutableStateOf<SpotifyImportState>(Idle); private var problem by mutableStateOf<String?>(null); private var backupProblem by mutableStateOf<String?>(null)
    private val log = mutableListOf<String>()
    private fun page(scale: Float = 1f) {
        checkNotNull(context); rule.mainClock.autoAdvance = false
        rule.setContent { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) { Box(Modifier.fillMaxSize().background(Color(0xFF07070A))) {
            FirstOpeningPage(state, problem, backupProblem, { log += "paste" }, { log += "backup" }, { log += "start" }) } } }
        frames(60)
    }
    private fun at(done: Int, total: Int, cover: Int) = MatchingTracks("Blue Pill", covers[5], done, total, done * 9 / 10, titles[cover % 12].first, titles[cover % 12].second, covers[cover % 12])
    private fun done(total: Int, matched: Int) = Success(1, "Blue Pill", matched, total, covers[5], List(matched) { song(it) })
    @Test fun ask() {
        page(); shot("f1_ask"); rule.onNodeWithText("Paste it").performClick(); rule.onNodeWithText("Open a backup file").performClick(); rule.onNodeWithText("Start without one").performClick(); assertEquals(listOf("paste", "backup", "start"), log)
        problem = "That's an album link. Paste a playlist link instead."; backupProblem = "This backup is from a newer Dreamin. Update the app first."; frames(30); shot("f2_problem"); rule.onNodeWithText("Copy a Spotify", substring = true).assertDoesNotExist()
    }
    @Test fun comingIn() {
        page(); state = FetchingMetadata("x"); frames(40); shot("g1_reading"); rule.onNodeWithText("Opening your playlist").assertExists()
        for (d in 3..118 step 3) { state = at(d, 316, d / 3); frames(3) }; Thread.sleep(300); frames(40); shot("g2_coming"); rule.onNodeWithText("of 316 songs found", substring = true).assertExists(); rule.onNodeWithText("Go to Home while it works").performClick(); assertEquals("start", log.single())
        state = done(316, 298); frames(60); Thread.sleep(300); frames(40); shot("g3_done"); rule.onNodeWithText("298 of 316 songs found").assertExists(); rule.onNodeWithText("Go to Home").performClick(); assertEquals(2, log.size)
    }
    @Test fun short() { page(); state = at(3, 5, 1); frames(30); state = done(5, 5); frames(60); Thread.sleep(300); frames(30); shot("g4_five") }
    @Test fun failed() { page(); state = FetchingMetadata("x"); frames(40); state = Error("x"); problem = "Could not fetch playlist tracks. Make sure the Spotify playlist is public."; frames(60); shot("g5_failed"); rule.onNodeWithText("Paste it").assertExists() }
    @Test @org.robolectric.annotation.Config(qualifiers = "w360dp-h640dp-320dpi") fun small() { page(1.3f); shot("h1_small"); rule.onNodeWithText("Start without one").assertIsDisplayed(); state = at(118, 316, 4); frames(60); shot("h2_small_coming"); rule.onNodeWithText("Go to Home while it works").assertIsDisplayed() }
    @Test fun large() { page(1.8f); shot("h3_large"); rule.onNodeWithText("Start without one").assertIsDisplayed() }
    @Test @org.robolectric.annotation.Config(qualifiers = "w800dp-h400dp-land-320dpi") fun sideways() { page(); shot("h4_sideways"); rule.onNodeWithText("Start without one").assertIsDisplayed() }
    @Test fun missing() {
        checkNotNull(context); rule.mainClock.autoAdvance = false; val asked = mutableListOf<Int>()
        fun missing(n: Int) = done(50, 50 - n).copy(unmatchedTracks = List(n) { com.shyan.dreamin.data.service.SpotifyImportedTrack(titles[it].first, titles[it].second) })
        state = missing(9)
        rule.setContent { Box(Modifier.fillMaxSize().background(Color(0xFF07070A))) { FirstOpeningPage(state, null, null, {}, {}, { log += "start" }, { asked += it.unmatchedTracks.size }) } }
        frames(80); shot("k1_missing"); rule.onNodeWithText("Not found: Enna Solla, Oh Oh and 7 more").assertExists(); rule.onNodeWithText("Try them again").performClick(); assertEquals(listOf(9), asked)
        state = missing(9).copy(isLookingAgain = true); frames(30); shot("k2_looking"); rule.onNodeWithText("Try them again").assertIsNotEnabled()
        state = missing(2).copy(secondLook = "Still not found. Sync the playlist later to try again."); frames(30); shot("k3_still"); rule.onNodeWithText("Go to Home").performClick(); assertEquals("start", log.single())
    }
}
