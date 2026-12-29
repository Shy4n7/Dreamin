package com.shyan.dreamin.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.shyan.dreamin.data.model.HomeLayout
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.model.withoutSignsAsNames
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_prefs")

class UserPreferencesDataStore(private val context: Context) {

    companion object {
        private val SAVED_QUEUE_KEY = stringPreferencesKey("saved_queue")
        private val USER_NAME_KEY = stringPreferencesKey("user_name")
        private val RECENT_SEARCHES_KEY = stringPreferencesKey("recent_searches")
        private const val MAX_RECENT_SEARCHES = 8
        private val FIRST_OPENING_DONE_KEY = booleanPreferencesKey("first_opening_done")
        private val LINK_TO_BRING_KEY = stringPreferencesKey("link_to_bring")
        private val HOME_LAYOUT_KEY = stringPreferencesKey("home_layout")
        private val LIGHT_BACKGROUND_KEY = booleanPreferencesKey("light_background")
        private val LAST_SONG_ID_KEY = stringPreferencesKey("last_song_id")
        private val LAST_SONG_TITLE_KEY = stringPreferencesKey("last_song_title")
        private val LAST_SONG_ARTIST_KEY = stringPreferencesKey("last_song_artist")
        private val LAST_SONG_ARTWORK_KEY = stringPreferencesKey("last_song_artwork")
        private val LAST_POSITION_KEY = longPreferencesKey("last_position_ms")
        private val NEWEST_VERSION_KEY = stringPreferencesKey("newest_version")
        private val UPDATE_CHECKED_AT_KEY = longPreferencesKey("update_checked_at")
        private val SEEN_NEEDS_KEY = stringSetPreferencesKey("seen_needs")
        private val LAST_BACKUP_KEY = longPreferencesKey("last_backup_at")
        private val SWIPE_TIP_SHOWN_KEY = booleanPreferencesKey("swipe_tip_shown")
        private val CACHED_CHART_KEY = stringPreferencesKey("cached_chart")
        // Shared by every instance (the ViewModel and the service each create one) so they agree on
        // what is on disk and never write the same file at once.
        private val queueMutex = Mutex()
        private val chartMutex = Mutex()
        @Volatile private var lastSavedQueue: SavedQueue? = null
        @Volatile private var lastSavedChart: List<Song>? = null
        private val gson = Gson()
        private val songListType = object : TypeToken<List<Song>>() {}.type
    }

    val userName: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[USER_NAME_KEY] ?: ""
    }

    suspend fun saveUserName(name: String) {
        context.dataStore.edit { prefs -> prefs[USER_NAME_KEY] = name }
    }

    /** Whether Now Playing shows the glass light background instead of the colour mesh. On by default. */
    val lightBackground: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[LIGHT_BACKGROUND_KEY] ?: true
    }

    /** Remembers the choice made in the Now Playing menu. */
    suspend fun saveLightBackground(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[LIGHT_BACKGROUND_KEY] = enabled }
    }

    suspend fun isFirstOpeningDone(): Boolean = context.dataStore.data.first()[FIRST_OPENING_DONE_KEY] ?: false

    suspend fun saveFirstOpeningDone() {
        context.dataStore.edit { prefs -> prefs[FIRST_OPENING_DONE_KEY] = true }
    }

    /** The link pasted on the first opening, until its playlist is there. */
    suspend fun linkToBring(): String? = context.dataStore.data.first()[LINK_TO_BRING_KEY]

    suspend fun saveLinkToBring(link: String?) {
        context.dataStore.edit { prefs -> if (link == null) prefs.remove(LINK_TO_BRING_KEY) else prefs[LINK_TO_BRING_KEY] = link }
    }

    /** The order of Home's parts, and which are hidden. */
    val homeLayout: Flow<HomeLayout> = context.dataStore.data.map { prefs -> HomeLayout.fromSaved(prefs[HOME_LAYOUT_KEY]) }

    suspend fun saveHomeLayout(layout: HomeLayout) {
        context.dataStore.edit { prefs -> prefs[HOME_LAYOUT_KEY] = layout.toSaved() }
    }

    val recentSearches: Flow<List<String>> = context.dataStore.data.map { prefs ->
        prefs[RECENT_SEARCHES_KEY]
            ?.split("|")
            ?.filter { it.isNotBlank() }
            ?: emptyList()
    }

    suspend fun addRecentSearch(query: String) {
        // "|" separates the saved searches, so a query containing it would come back as two.
        val trimmed = query.replace('|', ' ').trim()
        if (trimmed.isBlank()) return
        context.dataStore.edit { prefs ->
            val existing = prefs[RECENT_SEARCHES_KEY]
                ?.split("|")
                ?.filter { it.isNotBlank() && it != trimmed }
                ?: emptyList()
            val updated = (listOf(trimmed) + existing).take(MAX_RECENT_SEARCHES)
            prefs[RECENT_SEARCHES_KEY] = updated.joinToString("|")
        }
    }

    suspend fun clearRecentSearches() {
        context.dataStore.edit { prefs -> prefs.remove(RECENT_SEARCHES_KEY) }
    }

    /** The newest version the last look for an update found, and when that was. */
    data class LastUpdateCheck(val newestVersion: String, val checkedAt: Long)

    suspend fun lastUpdateCheck(): LastUpdateCheck = context.dataStore.data.first().let { prefs ->
        LastUpdateCheck(prefs[NEWEST_VERSION_KEY].orEmpty(), prefs[UPDATE_CHECKED_AT_KEY] ?: 0L)
    }

    suspend fun saveUpdateCheck(check: LastUpdateCheck) {
        context.dataStore.edit { prefs ->
            prefs[NEWEST_VERSION_KEY] = check.newestVersion
            prefs[UPDATE_CHECKED_AT_KEY] = check.checkedAt
        }
    }

    val seenNeeds: Flow<Set<String>> = context.dataStore.data.map { prefs -> prefs[SEEN_NEEDS_KEY] ?: emptySet() }

    /** Only the needs that are there now are kept, so one that comes back counts as new. */
    suspend fun saveSeenNeeds(keys: Set<String>) {
        context.dataStore.edit { prefs -> prefs[SEEN_NEEDS_KEY] = keys }
    }

    val lastBackupAt: Flow<Long?> = context.dataStore.data.map { prefs -> prefs[LAST_BACKUP_KEY] }

    suspend fun saveLastBackup(at: Long) {
        context.dataStore.edit { prefs -> prefs[LAST_BACKUP_KEY] = at }
    }

    /** True the first time only. */
    suspend fun isSwipeTipDue(): Boolean {
        var isDue = false
        context.dataStore.edit { prefs ->
            isDue = prefs[SWIPE_TIP_SHOWN_KEY] != true
            prefs[SWIPE_TIP_SHOWN_KEY] = true
        }
        return isDue
    }

    data class LastSession(val song: Song, val positionMs: Long)

    val lastSession: Flow<LastSession?> = context.dataStore.data.map { prefs ->
        val id = prefs[LAST_SONG_ID_KEY] ?: return@map null
        val title = prefs[LAST_SONG_TITLE_KEY] ?: return@map null
        val artist = withoutSignsAsNames(prefs[LAST_SONG_ARTIST_KEY] ?: return@map null)
        val artwork = prefs[LAST_SONG_ARTWORK_KEY] ?: ""
        val position = prefs[LAST_POSITION_KEY] ?: 0L
        LastSession(Song(id = id, title = title, artist = artist, artworkUrl = artwork), position)
    }

    // The queue and the home chart are large JSON blobs. Keeping them in the preferences file meant
    // every small write (the playback position, a recent search) rewrote and re-parsed all of it,
    // so each now lives in its own file. Older installs are moved over on first read.
    private val queueFile = File(context.filesDir, "saved_queue.json")
    private val chartFile = File(context.filesDir, "cached_chart.json")

    suspend fun loadCachedChart(): List<Song> = chartMutex.withLock {
        withContext(Dispatchers.IO) {
            var json = readFileOrNull(chartFile)
            if (json == null) {
                json = context.dataStore.data.first()[CACHED_CHART_KEY]
                if (json != null) {
                    writeAtomically(chartFile, json)
                    context.dataStore.edit { it.remove(CACHED_CHART_KEY) }
                }
            }
            val songs = json?.let { runCatching { gson.fromJson<List<Song>>(it, songListType) }.getOrNull() }
                ?: emptyList()
            lastSavedChart = songs
            songs
        }
    }

    suspend fun saveChartCache(songs: List<Song>) = chartMutex.withLock {
        if (songs == lastSavedChart) return@withLock
        withContext(Dispatchers.IO) {
            writeAtomically(chartFile, gson.toJson(songs))
            lastSavedChart = songs
        }
    }

    suspend fun saveLastSession(song: Song, positionMs: Long) {
        context.dataStore.edit { prefs ->
            prefs[LAST_SONG_ID_KEY] = song.id
            prefs[LAST_SONG_TITLE_KEY] = song.title
            prefs[LAST_SONG_ARTIST_KEY] = song.artist
            prefs[LAST_SONG_ARTWORK_KEY] = song.artworkUrl
            prefs[LAST_POSITION_KEY] = positionMs
        }
    }

    data class SavedQueue(
        val items: List<Song>,
        val currentIndex: Int,
        val playlistActive: Boolean,
        val userQueuedIds: List<String>
    ) {
        fun resumeIndexFor(songId: String): Int =
            if (items.getOrNull(currentIndex)?.id == songId) currentIndex
            else items.indexOfFirst { it.id == songId }
    }

    suspend fun saveQueue(queue: SavedQueue) = queueMutex.withLock {
        // The checkpoint timer fires whether or not anything changed; skip identical writes.
        if (queue == lastSavedQueue) return@withLock
        withContext(Dispatchers.IO) {
            writeAtomically(queueFile, gson.toJson(queue))
            lastSavedQueue = queue
        }
    }

    suspend fun loadSavedQueue(): SavedQueue? = queueMutex.withLock {
        withContext(Dispatchers.IO) {
            var json = readFileOrNull(queueFile)
            if (json == null) {
                json = context.dataStore.data.first()[SAVED_QUEUE_KEY]
                if (json != null) {
                    writeAtomically(queueFile, json)
                    context.dataStore.edit { it.remove(SAVED_QUEUE_KEY) }
                }
            }
            val queue = json?.let {
                runCatching {
                    val saved = gson.fromJson(it, SavedQueue::class.java).also { q -> check(q.items.isNotEmpty()) }
                    saved.copy(items = saved.items.map { song -> song.copy(artist = withoutSignsAsNames(song.artist)) })
                }.getOrNull()
            }
            lastSavedQueue = queue
            queue
        }
    }

    private fun readFileOrNull(file: File): String? =
        runCatching { if (file.exists()) file.readText() else null }.getOrNull()

    /** Writes to a temporary file first so a crash mid-write cannot leave a half-written queue. */
    private fun writeAtomically(file: File, content: String) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(content)
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}
