package com.shyan.dreamin.data.local

import android.content.Context
import com.shyan.dreamin.data.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The full title and the language of each download. The downloads table only has a shortened title, and
 * two versions of a song can share that title, the artist and the length.
 */
internal class DownloadVersions(context: Context) {

    private val prefs by lazy { context.applicationContext.getSharedPreferences("dreamin_download_versions", Context.MODE_PRIVATE) }

    val changes: StateFlow<Int> get() = changeCount

    /** YouTube songs have no language to look up. */
    fun knows(song: Song): Boolean = song.id.startsWith("yt_") || prefs.contains(song.id)

    fun complete(song: Song): Song {
        val saved = prefs.getString(song.id, null) ?: return song
        return song.copy(title = saved.substringAfter('|').ifBlank { song.title }, language = saved.substringBefore('|'))
    }

    fun save(songId: String, title: String, language: String) {
        prefs.edit().putString(songId, "${language.trim().lowercase()}|$title").apply()
        changeCount.value++
    }

    private companion object {
        val changeCount = MutableStateFlow(0)
    }
}
