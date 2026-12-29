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
    private var tint: Long? = null
    private fun show(content: @Composable BoxScope.() -> Unit) {
        checkNotNull(context); rule.mainClock.autoAdvance = false
        rule.setContent { ResonanceTheme(tint?.let { SonicNocturneColors.copy(primary = Color(it).light()) } ?: SonicNocturneColors) { Box(Modifier.fillMaxSize().background(Color(0xFF07070A)), content = content) } }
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
    private val rewind by lazy { RewindState(nights) }
    private val blue by lazy { Playlist(1, "Blue Pill", 0, covers[9], 317, spotifyPlaylistId = "x") }

    private fun Color.light(): Color = Class.forName("com.shyan.dreamin.ui.screens.BottomBarKt").declaredMethods.first { it.name.startsWith("readableOnDark") }.let { it.isAccessible = true; Color((it.invoke(null, value.toLong()) as Long).toULong()) }
    private val tamil by lazy { Song(id = "t1", title = "\u0BA4\u0BCB\u0BB4\u0BBF", artist = "\u0B95\u0BCB\u0BB5\u0BBF\u0BA8\u0BCD\u0BA4\u0BCD \u0BB5\u0B9A\u0BA8\u0BCD\u0BA4\u0BBE", artworkUrl = covers[6]) }
    @Composable private fun home(current: Song? = null, youtube: Boolean = false, recent: List<Song> = listOf(song(10), tamil, song(3), song(4)), top: List<Song> = List(9) { song(it) }, lists: List<Playlist> = listOf(blue), layout: HomeLayout = HomeLayout()) = HomeScreen(bottomPadding = 90.dp, trendingCharts = List(10) { song(it) }, recommendations = List(8) { song(it + 4) }, recentlyPlayed = recent, topSongs = top,
        currentSong = current, isSearchActive = false, searchQuery = "", searchResults = emptyList(), isLoadingChart = false, isLoadingMoreSearch = false, hasMoreSearchResults = false, recommendationSeedTitle = "Karan Aujla", userName = "Shyan",
        playlists = lists, recentSearches = emptyList(), hasOwnSongs = true, homeLayout = layout,
        detectedYouTubeTrack = if (youtube) song(4) else null, detectedYouTubeUrl = if (youtube) "x" else null,
        onSongClick = {}, onAddToQueue = {}, onSearchChange = {}, onClearSearch = {}, onRefresh = {})
    private fun list(i: Int, name: String) = Playlist(i.toLong(), name, 0, covers[i], 12 * i)

    @Test fun h1() { show { home() }; shot("home"); toEnd(); shot("home_end") }
    @Test fun h2() { show { home(song(1), youtube = true) }; shot("home_youtube") }
    @Test fun h3() { tint = hues[10]; show { home(song(10)) }; shot("home_red") }
    @Test fun h4() { tint = hues[2]; show { home(song(2), top = List(9) { song(it) }) }; shot("home_yellow"); toEnd(); shot("home_yellow_end") }
    @Test fun h5() { show { home(recent = listOf(song(1)), top = listOf(song(1), song(2))) }; shot("home_few") }
    @Test fun h6() { show { home(lists = emptyList()) }; shot("home_no_playlist") }
    @Test fun h7() { show { home(lists = listOf(blue, list(3, "Gym"), list(4, "Long drives at night"), list(5, "Amma's songs"))) }; shot("home_lists") }
    @Test fun h8() { show { home(recent = emptyList(), top = emptyList(), layout = HomeLayout.fromSaved("trending,playlists,jump_back_in,recently_played,top_songs,for_you")) }; shot("home_new") }
    @Test fun h9() { show { androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(2.5f, 1.5f)) { home() } }; shot("home_large_text") }
    @Test fun g1() { show { Column(Modifier.background(Color(0xFF14141E))) { HomeLayoutEditor(HomeLayout(), HomeSection.entries.associateWith { HomeSectionLook(it.key, covers.take(3)) }, {}) } }; shot("your_home") }

    private fun library(state: PlayerUiState, list: LibraryList? = null, night: LocalDate? = null) = show { LibraryScreen(bottomPadding = 90.dp, openList = list, openNight = night, rewind = rewind, state = state, onSongClickInList = { _, _ -> }) }
    private val saved by lazy { PlayerUiState(playlists = listOf(blue), playlistArtworks = mapOf(1L to listOf(covers[9])), favorites = List(5) { song(it) }, downloadedSongs = List(4) { song(it + 6) }, currentSong = song(6), dominantColor = 0xFF8B5CF6.toInt()) }
    @Test fun l1() { library(saved.copy(spotifySyncAlerts = listOf(SpotifySyncAlert(1, "Blue Pill", 5), SpotifySyncAlert(2, "Gym mix", 0, true)), detectedSpotifyClipboardUrl = "x")); shot("library"); toEnd(); shot("library_end") }
    @Test fun l4() { tint = hues[2]; library(saved.copy(currentSong = song(2), dominantColor = hues[2].toInt()), LibraryList.Downloads); shot("downloads_yellow") }
    @Test fun l5() { tint = hues[10]; library(saved.copy(currentSong = song(10), favorites = listOf(song(10), tamil, song(3)), dominantColor = hues[10].toInt())); shot("library_red") }
    @Test fun q3() { tint = hues[10]; show { NowPlayingScreen(queueState.copy(currentSong = song(10), dominantColor = hues[10].toInt()), progress, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }) }; shot("now_playing_red") }
    @Test fun s5() { tint = hues[2]; show { SoundSettingsSheet(onDismiss = {}) }; top("sheet_sound_yellow") }
    @Test fun p4() { tint = hues[10]; playlist(12); shot("playlist_red") }
    @Test fun recent() = kotlinx.coroutines.runBlocking { val db = androidx.room.Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build(); val repo = PlayHistoryRepository(db.playHistoryDao())
        listOf(1, 2, 3).forEachIndexed { i, n -> repo.add(song(n), 1000L * i, 1) }; repeat(30) { repo.add(song(5), 10_000L + it, 1) }; repo.add(song(2), 99_000L, 1)
        org.junit.Assert.assertEquals(listOf("s2", "s5", "s3", "s1"), repo.getRecentlyPlayed().first().map { it.id }) }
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

    @Test fun m1() { val host = SnackbarHostState(); show { LaunchedEffect(Unit) { host.showSnackbar("Removed Magale", "Undo") }; Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 60.dp)) { DreaminSnackbarHost(host); OfflineBar({}); SpotifySyncCard(SpotifySyncAlert(1, "Blue Pill", 5), blue, emptyList(), true, {}, {}, {}) } }; shot("messages") }
    @Test fun m2() { show { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { SongRow(song(1), true, {}, {}, 1); SongRow(song(2), false, {}, {}, 2); SongRow(song(3), false, {}, {}, 4); SongRow(song(4), false, {}, {}); ShimmerSongRow() } }
        rule.onAllNodesWithText("Selfie Pulla").onFirst().performTouchInput { down(center); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(30f, 0f)) } }; frames(20); shot("rows") }
    @Test fun m3() { rule.runOnUiThread {}; show { BackgroundPlaybackPrompt(true) }; frames(140); top("dialog_background") }
}
