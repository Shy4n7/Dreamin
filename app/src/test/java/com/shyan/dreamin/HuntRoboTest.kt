package com.shyan.dreamin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import com.shyan.dreamin.data.local.*
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.data.rewind.*
import com.shyan.dreamin.data.service.*
import com.shyan.dreamin.ui.components.*
import com.shyan.dreamin.ui.screens.*
import com.shyan.dreamin.ui.theme.*
import java.time.LocalDate
import kotlinx.coroutines.flow.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class, qualifiers = "w432dp-h960dp-400dpi")
class HuntRoboTest : RoboPictures() {
    private fun show(content: @Composable BoxScope.() -> Unit) {
        checkNotNull(context); rule.mainClock.autoAdvance = false
        rule.setContent { ResonanceTheme { Box(Modifier.fillMaxSize().background(Color(0xFF07070A)), content = content) } }
        frames(80); Thread.sleep(300); frames(30)
    }
    private fun top(name: String) {
        val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()); looper.idle()
        val window = org.robolectric.shadows.ShadowDialog.getLatestDialog()?.window ?: return shot(name)
        fun grab(w: android.view.Window): android.graphics.Bitmap { val v = w.decorView; val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); var r = -1
            android.view.PixelCopy.request(w, b, { r = it }, android.os.Handler(android.os.Looper.getMainLooper())); looper.idle(); check(r == 0); return b }
        save(name, grab(window))
    }
    private val today = LocalDate.now()
    private fun play(day: LocalDate, h: Int, m: Int, i: Int) = ms(if (h < 6) day.plusDays(1) else day, h, m).let { Play(song(i), it, it + 215_000) }
    private val nights by lazy { listOf(
        Night(today.minusDays(1), List(16) { play(today.minusDays(1), 21 + (it * 5) / 60, (it * 5) % 60, listOf(3, 5, 1, 0, 6, 2)[it % 6]) }),
        Night(today.minusDays(2), List(6) { play(today.minusDays(2), 22, it * 6, it + 4) }),
        Night(today.minusDays(4), List(11) { play(today.minusDays(4), 20, it * 5, it) })) }
    private val rewind by lazy { RewindState(nights, titles.indices.associate { covers[it] to hues[it].toInt() }) {} }
    private val blue by lazy { Playlist(1, "Blue Pill", 0, covers[9], 317, spotifyPlaylistId = "x") }

    @Composable private fun home(last: Boolean = true, youtube: Boolean = false) = HomeScreen(bottomPadding = 90.dp, trendingCharts = List(10) { song(it) }, recommendations = List(8) { song(it + 4) }, recentlyPlayed = List(6) { song(it + 2) }, topSongs = List(6) { song(it) },
        currentSong = if (last) null else song(5), isSearchActive = false, searchQuery = "", searchResults = emptyList(), isLoadingChart = false, isLoadingMoreSearch = false, hasMoreSearchResults = false, recommendationSeedTitle = "Karan Aujla", userName = "Shyan",
        playlists = listOf(blue), recentSearches = emptyList(), lastSession = UserPreferencesDataStore.LastSession(song(2), 90_000), hasOwnSongs = true,
        detectedYouTubeTrack = if (youtube) song(4) else null, detectedYouTubeUrl = if (youtube) "x" else null,
        onSongClick = {}, onAddToQueue = {}, onSearchChange = {}, onClearSearch = {}, onRefresh = {})

    @Test fun h1() { show { home() }; shot("home"); toEnd(); shot("home_end") }
    @Test fun h2() { show { home(last = false, youtube = true) }; shot("home_youtube") }

    private fun library(state: PlayerUiState, list: LibraryList? = null, night: LocalDate? = null) = show { LibraryScreen(bottomPadding = 90.dp, openList = list, openNight = night, rewind = rewind, state = state, onSongClickInList = { _, _ -> }) }
    private val saved by lazy { PlayerUiState(playlists = listOf(blue), playlistArtworks = mapOf(1L to listOf(covers[9])), favorites = List(5) { song(it) }, downloadedSongs = List(4) { song(it + 6) }, currentSong = song(6), dominantColor = 0xFF8B5CF6.toInt()) }
    @Test fun l1() { library(saved.copy(spotifySyncAlerts = listOf(SpotifySyncAlert(1, "Blue Pill", 5), SpotifySyncAlert(2, "Gym mix", 0, true)), detectedSpotifyClipboardUrl = "x")); shot("library"); toEnd(); shot("library_end") }
    @Test fun l2() { library(saved, LibraryList.Rewind); shot("rewind_page") }
    @Test fun l3() { library(saved, night = today.minusDays(1)); shot("rewind_night") }

    private val album by lazy { AlbumDetail("a", "Master", "Anirudh Ravichander", covers[2], "2020", 12, "tamil", List(8) { song(it) }) }
    @Test fun a1() { show { AlbumDetailScreen(album = album, currentSongId = "s2", onBack = {}, onPlayAll = {}, onShuffleAll = {}, onSongClick = {}, bottomPadding = 90.dp) }; shot("album") }
    @Test fun a2() { show { ArtistDetailScreen(ArtistProfile("Anirudh Ravichander", covers[7], List(8) { song(it) }), "s1", {}, {}, {}, 90.dp) }; shot("artist") }

    @Suppress("UNCHECKED_CAST") private fun recognition(state: MusicRecognitionService.RecognitionState) { val f = MusicRecognitionService::class.java.getDeclaredField("_recognitionState"); f.isAccessible = true; (f.get(MusicRecognitionService) as MutableStateFlow<MusicRecognitionService.RecognitionState>).value = state }
    private fun recognize() = show { RecognizeMusicScreen(PlayerUiState(), 90.dp, {}) }
    @Test fun r1() { recognition(MusicRecognitionService.RecognitionState.Idle); recognize(); shot("recognize") }
    @Test fun r2() { recognition(MusicRecognitionService.RecognitionState.Success(song(6), "Ninaithale Inikkum")); recognize(); shot("recognize_match") }
    @Test fun r3() { recognition(MusicRecognitionService.RecognitionState.NotFound); recognize(); shot("recognize_none") }

    private fun create(state: SpotifyImportState = SpotifyImportState.Idle, url: String? = null) = show { CreatePlaylistDialog({}, { _, _ -> }, state, {}, onSearchOnline = {}, onAddSuggestedTrack = { _, _, _ -> }, onDownloadAllOffline = {}, initialSpotifyUrl = url) }
    @Test fun d1() { create(); top("dialog_new_playlist") }
    @Test fun d2() { create(url = ""); top("dialog_spotify") }
    @Test fun d3() { create(SpotifyImportState.MatchingTracks("Blue Pill", covers[9], 41, 317, 40, "Enna Solla", "Anirudh Ravichander"), "https://open.spotify.com/playlist/x"); top("dialog_import") }
    @Test fun d4() { create(SpotifyImportState.Success(1, "Blue Pill", 314, 317, covers[9]), "https://open.spotify.com/playlist/x"); top("dialog_done") }
    @Test fun d5() { show { SaveQueueDialog({}, {}) }; top("dialog_save_queue") }
    @Test fun d6() { show { EditNameDialog("Shyan", {}, {}) }; top("dialog_name") }
    @Test fun s1() { show { PlaylistPickerSheet("Thozhi", "s6", listOf(blue, Playlist(2, "Gym mix", 0, covers[3], 40)), {}, {}, {}) }; top("sheet_pick_playlist") }
    @Test fun s2() { show { SoundSettingsSheet(onDismiss = {}) }; top("sheet_sound") }
    @Test fun s3() { show { AudioStreamDetailsSheet(PlayerUiState(currentSongStreamSource = "youtube", currentAudioFormat = AudioFormatInfo("Opus", 142, 48000, 2, false, "YouTube Music")), song(1), {}) }; top("sheet_stream") }
    @Test fun s4() { show { DownloadPlaylistChoice(listOf(blue), emptyMap(), Color(0xFF8B5CF6), { DownloadOffer(List(317) { song(it) }, List(25) { song(it) }, true, 4_000_000, DownloadOffer.Connection.Mobile, 38_000_000_000) }) { _, _ -> } }; shot("sheet_download") }

    private val queueState by lazy { PlayerUiState(currentSong = song(2), playbackState = PlaybackState.Playing, queue = List(9) { song(it) }, currentQueueIndex = 2, dominantColor = 0xFFE09512.toInt(), secondaryColor = 0xFF7A4A08.toInt(), currentSongIsFavorite = true, userQueuedSongIds = listOf("s3"), downloads = DownloadIndex(listOf(song(2)))) }
    private val progress = MutableStateFlow(PlaybackProgress(80_000, 230_000))
    @Test fun q1() { show { QueueScreen(queueState, progress, { _, _ -> }, {}, { _, _, _ -> }, { _, _, _, _ -> }, { _, _ -> }, {}, {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, true) }; shot("queue") }
    @Test fun q2() { show { NowPlayingScreen(queueState, progress, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }) }; shot("now_playing") }

    private fun playlist(songs: Int) = show { PlaylistDetailScreen(blue, List(songs) { song(it) }, song(2), PlaybackState.Playing, downloadedSongIds = setOf("s1"), onBack = {}, onSongClick = { _, _ -> }, onPlaySongs = { _, _ -> }, onRemoveSong = {}, onRename = {}, quickPickSongs = List(8) { song(it + 3) }, bottomPadding = 90.dp) }
    @Test fun p1() { playlist(12); shot("playlist"); rule.onNodeWithContentDescription("Add songs to playlist").performClick(); frames(60); top("dialog_add_songs") }
    @Test fun p2() { playlist(12); rule.onNodeWithContentDescription("Edit playlist").performClick(); frames(60); rule.onAllNodesWithText("Magale").onFirst().performClick(); frames(40); shot("playlist_edit") }
    @Test fun p3() { playlist(0); shot("playlist_empty") }

    @Test fun m1() { val host = SnackbarHostState(); show { LaunchedEffect(Unit) { host.showSnackbar("Removed Magale", "Undo") }; Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 60.dp)) { DreaminSnackbarHost(host); OfflineBar({}); SpotifySyncAlertBanner(SpotifySyncAlert(1, "Blue Pill", 5), {}, {}, {}, isSyncing = true) } }; shot("messages") }
    @Test fun m2() { show { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { SongRow(song(1), true, {}, {}, 1); SongRow(song(2), false, {}, {}, 2); SongRow(song(3), false, {}, {}, 4); SongRow(song(4), false, {}, {}); ShimmerSongRow() } }
        rule.onAllNodesWithText("Selfie Pulla").onFirst().performTouchInput { down(center); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(30f, 0f)) } }; frames(20); shot("rows") }
    @Test fun m3() { rule.runOnUiThread {}; show { BackgroundPlaybackPrompt(true) }; frames(140); top("dialog_background") }
}
