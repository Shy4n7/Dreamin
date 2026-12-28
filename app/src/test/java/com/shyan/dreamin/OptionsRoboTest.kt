package com.shyan.dreamin

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.room.Room
import com.shyan.dreamin.data.local.*
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.data.rewind.*
import com.shyan.dreamin.ui.screens.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class, qualifiers = "w412dp-h915dp-420dpi")
class OptionsRoboTest : RoboPictures() {
    private var list by mutableStateOf<LibraryList?>(null)
    private var state by mutableStateOf(PlayerUiState())
    private var plan by mutableStateOf<DownloadPlan?>(null)
    private var busy by mutableStateOf(false)
    private var action by mutableStateOf<BottomAction?>(null)
    private val log = mutableListOf<String>()
    private fun start(favourites: Int, downloads: Int, connection: DownloadOffer.Connection = DownloadOffer.Connection.Mobile, free: Long = 38_000_000_000L, playlists: Int = 1, fontScale: Float = 1f) {
        checkNotNull(context); rule.mainClock.autoAdvance = false
        val mine = List(316, ::song)
        state = PlayerUiState(currentSong = song(3), dominantColor = 0xFFA82020.toInt(), favorites = List(favourites, ::song), downloadedSongs = List(downloads) { song(it + 3) },
            playlists = List(playlists) { Playlist(it + 1L, listOf("Blue Pill", "Gym", "Late night drives")[it], 0L, covers[5 + it], songCount = if (it == 0) 316 else 20) })
        val actions = LibraryActions(loadOwnSongs = { OwnSongs(mostPlayed = mine.take(30), playlists = listOf("Blue Pill" to mine), recentlyPlayed = mine.takeLast(9)) },
            toggleFavourite = { s -> state = state.copy(favorites = if (state.favorites.any { it.id == s.id }) state.favorites.filterNot { it.id == s.id } else listOf(s) + state.favorites) },
            loadDownloadOffer = { id -> val all = if (id == 1L) mine else mine.take(20); DownloadOffer(all, DownloadOffer.mostPlayed(all, mapOf("s9" to 4)), true, DownloadOffer.USUAL_SONG_BYTES, connection, free) },
            download = { s, wifi -> log += "download ${s.size} $wifi" }, downloadAll = { log += "all ${it.size}" }, removeDownloads = { gone -> log += "remove ${gone.size}"; state = state.copy(downloadedSongs = state.downloadedSongs - gone.toSet()) })
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                Box(Modifier.fillMaxSize().background(Color(0xFF07070A))) {
                    LibraryScreen(bottomPadding = 90.dp, openList = list, onOpenList = { list = it }, state = state, onSongClickInList = { s, all -> log += "${s.id} first ${all.first().id}" }, onPlaySongs = { l, sh -> log += "play ${l.size} $sh ${l.first().id}" },
                        rewind = RewindState(emptyList(), emptyMap()) {}, downloadSizes = List(400) { "s$it" to 3_600_000L + it * 137_000L }.toMap(), downloadPlan = plan, isDownloadingPlan = busy, actions = actions, onBottomAction = { action = it })
                    action?.let { Box(Modifier.align(androidx.compose.ui.Alignment.BottomCenter)) { BottomActionBar(it, remember { dev.chrisbanes.haze.HazeState() }) } }
                }
            }
        }
        frames(100); Thread.sleep(300); frames(40)
    }
    private val page get() = rule.onAllNodes(hasScrollToIndexAction()).onFirst()
    @Test fun empty() {
        start(0, 0); page.performTouchInput { swipeUp() }; frames(60); shot("u1_empty"); rule.onNodeWithText("Pick songs").performClick(); frames(90); shot("u2_pick")
        rule.onAllNodesWithText("Enna Solla").onFirst().performClick(); rule.onAllNodesWithText("Magale").onFirst().performClick(); frames(30); rule.onNodeWithText("2 picked").assertExists(); shot("u3_picked")
        rule.onAllNodesWithText("Magale").onFirst().performClick(); frames(20); rule.onNodeWithText("1 picked").assertExists()
        rule.onNodeWithText("Blue Pill").performClick(); frames(30); field("Search your songs").performTextInput("sushin"); frames(30); shot("u4_pick_search"); back(); assertEquals(LibraryList.PickFavourites, list); back(); assertEquals(null, list)
    }
    @Test fun pickFromFullList() { start(5, 0); list = LibraryList.Favourites; frames(80); rule.onNodeWithContentDescription("Pick songs").performClick(); frames(60); assertEquals(LibraryList.PickFavourites, list); back(); assertEquals(LibraryList.Favourites, list) }
    @Test fun downloadSheet() {
        start(0, 0); page.performTouchInput { swipeUp() }; frames(60); rule.onNodeWithText("Download a playlist").performClick(); frames(120)
        rule.onNodeWithText("The 50 you play most").assertExists(); rule.onNodeWithText("about 480 MB").assertExists(); rule.onNodeWithText("about 3.0 GB").assertExists(); rule.onNodeWithText("You're on mobile data. This phone has 38 GB free.").assertExists()
        rule.onNodeWithText("All 316 songs").performClick(); frames(10); rule.onNodeWithText("Wait for Wi-Fi").performClick(); frames(60); assertEquals("download 316 true", log.single())
        plan = DownloadPlan(List(316, ::song), 316, true); frames(30); shot("v2_waiting"); busy = true; plan = DownloadPlan(List(304, ::song), 316, true); frames(30); shot("v3_downloading")
    }
    private fun choice(connection: DownloadOffer.Connection, free: Long, count: Int, name: String) {
        checkNotNull(context); rule.mainClock.autoAdvance = false; val mine = List(316, ::song)
        rule.setContent { Box(Modifier.fillMaxSize().background(Color(0xFF15151E)).padding(top = 40.dp)) { DownloadPlaylistChoice(List(count) { Playlist(it + 1L, listOf("Blue Pill", "Gym", "Late night drives")[it], 0L, covers[5 + it], songCount = 316) }, emptyMap(), Color(0xFFA82020), { DownloadOffer(mine, DownloadOffer.mostPlayed(mine, emptyMap()), connection == DownloadOffer.Connection.Mobile, DownloadOffer.USUAL_SONG_BYTES, connection, free) }) { s, w -> log += "${s.size} $w" } } }
        frames(60); Thread.sleep(300); frames(30); shot(name)
    }
    @Test fun mobile() { choice(DownloadOffer.Connection.Mobile, 38_000_000_000L, 1, "w1_mobile"); rule.onNodeWithText("Download now").performClick(); assertEquals("50 false", log.single()) }
    @Test fun wifi() { choice(DownloadOffer.Connection.Wifi, 38_000_000_000L, 3, "w2_wifi"); rule.onNodeWithText("Download now").performClick(); assertEquals("50 true", log.single()) }
    @Test fun full() { choice(DownloadOffer.Connection.Offline, 700_000_000L, 1, "w3_full"); rule.onNodeWithText("Wait for Wi-Fi").assertIsNotEnabled() }
    @Test fun downloads() {
        start(4, 42); list = LibraryList.Downloads; frames(80); shot("x1_downloads"); rule.onNodeWithContentDescription("Select songs").performClick(); frames(30); shot("x2_selecting")
        rule.onAllNodesWithText("Selfie Pulla").onFirst().performClick(); rule.onAllNodesWithText("Tak Bak").onFirst().performClick(); frames(30); rule.onNodeWithText("2 selected").assertExists(); shot("x3_selected")
        back(); frames(30); rule.onNodeWithText("DOWNLOADS").assertExists(); assertEquals(null, action)
        rule.onNodeWithContentDescription("Select songs").performClick(); frames(30); field("Search downloads").performTextInput("sushin"); frames(30); rule.onNodeWithText("Select all").performClick(); frames(30); val n = state.downloadedSongs.count { "Sushin" in it.artist }; shot("x4_all_found")
        rule.onNodeWithText("Remove $n from this phone").performClick(); frames(40); assertEquals("remove $n", log.single()); assertEquals(null, action); shot("x5_removed")
    }
    @Test fun favourites() {
        start(24, 4); list = LibraryList.Favourites; frames(80); shot("y1_favourites"); rule.onNodeWithContentDescription("Download all favourites").performClick(); assertEquals("all 24", log.single()); log.clear()
        rule.onNodeWithContentDescription("Sort, now by Newest first").performClick(); frames(40); shot("y2_sort"); rule.onNodeWithText("Title").performClick(); frames(40); shot("y3_title"); rule.onNodeWithText("24 songs, by title").assertExists()
        rule.onNodeWithContentDescription("Play these songs").performClick(); assertEquals("play 24 false s9", log.single())
    }
    @Test fun largeText() { start(0, 12, fontScale = 1.6f); shot("z1_library_large"); list = LibraryList.Downloads; frames(80); rule.onNodeWithContentDescription("Select songs").performClick(); rule.onNodeWithText("Select all").performClick(); frames(40); shot("z2_select_large"); back(); list = LibraryList.PickFavourites; frames(90); shot("z3_pick_large") }
    @Test @org.robolectric.annotation.Config(qualifiers = "w360dp-h740dp-480dpi") fun narrow() { start(24, 12); list = LibraryList.PickFavourites; frames(90); shot("z4_pick_narrow"); list = LibraryList.Favourites; frames(80); shot("z5_favourites_narrow") }
}
