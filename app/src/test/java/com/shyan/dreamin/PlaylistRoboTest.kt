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
class PlaylistRoboTest : RoboPictures() {
    private var songs by mutableStateOf(emptyList<Song>())
    private var name by mutableStateOf("Blue Pill")
    private val log = mutableListOf<String>()
    private fun start(count: Int, title: String = "Blue Pill", spotify: Boolean = true, fontScale: Float = 1f) {
        checkNotNull(context); rule.mainClock.autoAdvance = false; name = title; songs = List(count, ::song)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                Box(Modifier.fillMaxSize().background(Color(0xFF07070A))) {
                    PlaylistDetailScreen(playlist = Playlist(1L, name, 0L, coverUrl = covers[5], songCount = songs.size, spotifyPlaylistId = if (spotify) "x" else null), songs = songs, currentSong = song(4), playbackState = PlaybackState.Playing,
                        downloadedSongIds = setOf("s1", "s2"), onBack = { log += "back" }, onSongClick = { s, all -> log += "song ${s.id} of ${all.size} first ${all.first().id}" }, onPlaySongs = { l, sh -> log += "play ${l.size} $sh" }, onPlayPause = { log += "pause" },
                        onRemoveSong = { log += "remove $it" }, onRemoveSongs = { log += "removes ${it.sorted()}" }, onReorderSong = { a, b -> log += "move $a $b"; songs = songs.toMutableList().apply { add(b, removeAt(a)) } }, onReorderFinished = { log += "moved" },
                        onRename = { log += "rename $it"; name = it }, onDownloadAll = { log += "download all" }, onSyncSpotify = { log += "sync" }, quickPickSongs = List(9) { song(it + 400) }, bottomPadding = 90.dp)
                }
            }
        }
        frames(120); Thread.sleep(300); frames(40)
    }
    private val scroller get() = rule.onAllNodes(hasScrollToIndexAction()).onFirst()
    @Test fun page() {
        start(316); shot("p1_page"); rule.onNodeWithText("Download all").performClick(); rule.onNodeWithContentDescription("Sync with Spotify").performClick(); rule.onNodeWithContentDescription("Shuffle these songs").performClick(); rule.onNodeWithContentDescription("Pause").performClick()
        assertEquals(listOf("download all", "sync", "play 316 true", "pause"), log); log.clear()
        scroller.performTouchInput { swipeUp(durationMillis = 400) }; frames(8); shot("p2_scrolling"); frames(80); shot("p3_scrolled")
        rule.onNodeWithContentDescription("Search in playlist").performClick(); frames(40); field("Search 316 songs").performTextInput("anirudh"); frames(40); shot("p4_found")
        rule.onNodeWithContentDescription("Play these songs").performClick(); val hits = songs.count { "Anirudh" in it.artist }; assertEquals("play $hits false", log.single()); log.clear()
        back(); frames(40); shot("p5_after_search"); back(); assertEquals(listOf("back"), log)
    }
    @Test fun quickScroll() {
        start(316); scroller.performTouchInput { swipeUp() }; frames(60)
        rule.onRoot().performTouchInput { val x = width - 12f; val y = height * .16f; down(androidx.compose.ui.geometry.Offset(x, y)); repeat(20) { moveBy(androidx.compose.ui.geometry.Offset(0f, height * .02f), 16) } }
        frames(20); shot("q1_quick_scroll"); rule.onRoot().performTouchInput { up() }; frames(60); shot("q2_let_go")
    }
    @Test fun edit() {
        start(30); rule.onNodeWithContentDescription("Edit playlist").performClick(); frames(60); shot("r1_edit")
        rule.onNodeWithContentDescription("Playlist name").performTextReplacement("Red Pill"); rule.onAllNodesWithText("Enna Solla").onFirst().performClick(); rule.onAllNodesWithText("Magale").onFirst().performClick(); frames(40); shot("r2_two_selected")
        rule.onNodeWithContentDescription("Remove selected").performClick(); frames(30); assertEquals("removes [s0, s2]", log.first()); log.clear()
        rule.onNodeWithContentDescription("Edit playlist").performClick(); frames(40); rule.onNodeWithContentDescription("Playlist name").performTextReplacement("Red Pill"); rule.onNodeWithText("Done").performClick(); frames(40); assertEquals(listOf("rename Red Pill"), log); shot("r3_done")
    }
    @Test fun sorted() { start(30); rule.onNodeWithContentDescription("Sort, now by Custom").performClick(); frames(40); shot("s1_sort"); rule.onNodeWithText("Title").performClick(); frames(40); shot("s2_by_title"); rule.onAllNodesWithText("Amar").onFirst().performClick(); assertEquals("song s9 of 30 first s9", log.single()) }
    @Test fun few() { start(3, "Late night drives through Pollachi in the rain", spotify = false); shot("t1_long_name") }
    @Test fun none() { start(0, "Gym", spotify = false); frames(80); shot("t2_empty") }
    @Test fun large() { start(30, fontScale = 1.6f); shot("t3_large_text"); rule.onNodeWithContentDescription("Edit playlist").performClick(); frames(40); shot("t4_large_edit") }
}
