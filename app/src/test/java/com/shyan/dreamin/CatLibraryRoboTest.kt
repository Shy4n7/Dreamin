package com.shyan.dreamin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.shyan.dreamin.data.local.Playlist
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.ui.screens.*
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class, qualifiers = "w432dp-h960dp-400dpi")
class CatLibraryRoboTest : RoboPictures() {
    private var list by mutableStateOf<LibraryList?>(null); private var state by mutableStateOf(PlayerUiState())
    private fun start(scale: Float = 1f, color: Long = 0xFFC8362F) {
        checkNotNull(context); rule.mainClock.autoAdvance = false; state = state.copy(dominantColor = color.toInt())
        rule.setContent { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) { Box(Modifier.fillMaxSize().background(Color(0xFF07070A))) {
            LibraryScreen(bottomPadding = 90.dp, openList = list, onOpenList = { list = it }, state = state, onSongClickInList = { _, _ -> })
        } } }
        frames(100); Thread.sleep(300); frames(40)
    }
    private val withLists get() = PlayerUiState(playlists = listOf(Playlist(1, "Blue Pill", 0, covers[5], 316), Playlist(2, "Gym", 0, covers[2], 41)), currentSong = song(3))
    @Test fun nothing() { start(); shot("l1_new"); rule.onAllNodesWithText("Tap the heart on songs you like.").assertCountEquals(1); rule.onNodeWithText("Pick songs").assertDoesNotExist(); list = LibraryList.Favourites; frames(80); shot("l2_page") }
    @Test fun canPick() { state = withLists; start(); shot("l3_pick"); rule.onNodeWithText("Pick songs").performClick(); frames(10); assertEquals(LibraryList.PickFavourites, list); list = null; frames(60); state = state.copy(favorites = listOf(song(0))); frames(60); shot("l4_first"); rule.onNodeWithText("Tap the heart", substring = true).assertDoesNotExist() }
    @Test fun large() { state = withLists; start(2f, 0xFFE8D27A); toEnd(); shot("l5_large") }
}
