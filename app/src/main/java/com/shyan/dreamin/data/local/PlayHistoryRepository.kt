package com.shyan.dreamin.data.local

import com.shyan.dreamin.data.local.dao.PlayHistoryDao
import com.shyan.dreamin.data.local.dao.SongSummary
import com.shyan.dreamin.data.local.entity.PlayHistoryEntity
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.service.PlayLog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class PlayHistoryRepository(private val dao: PlayHistoryDao, private val details: PlayDetailsDao? = null) : PlayLog {

    /** Most recent plays, de-duplicated by song so the same track doesn't repeat. */
    fun getRecentlyPlayed(limit: Int = 15): Flow<List<Song>> =
        dao.getRecent(limit).map { entities ->
            entities.distinctBy { it.songId }.map { it.toSong() }
        }

    /** Most-played songs of all time. */
    fun getTopSongs(limit: Int = 10): Flow<List<Song>> =
        dao.getMostPlayed(limit).map { summaries -> summaries.map { it.toSong() } }

    /** How often each song was played. */
    suspend fun countPlays(): Map<String, Int> = dao.countPlays().associate { it.songId to it.plays }

    override suspend fun add(song: Song, startedAt: Long, heardMs: Long): Long {
        val id = recordPlay(song, startedAt)
        goesOn(id, startedAt, heardMs)
        return id
    }

    override suspend fun goesOn(historyId: Long, startedAt: Long, heardMs: Long) {
        details?.saveDetail(PlayDetailEntity(historyId, startedAt, heardMs))
    }

    suspend fun recordPlay(song: Song, startedAt: Long = System.currentTimeMillis()): Long {
        val poster = if (song.id.startsWith("yt_")) {
            val ytId = song.id.removePrefix("yt_")
            "https://i.ytimg.com/vi/$ytId/hqdefault.jpg"
        } else {
            com.shyan.dreamin.data.service.OfficialArtworkService.getCachedPoster(song) ?: song.artworkUrl
        }
        return dao.insert(
            PlayHistoryEntity(
                songId = song.id,
                title = song.title,
                artist = song.artist,
                artworkUrl = poster,
                durationMs = song.duration,
                playedAt = startedAt
            )
        )
    }

    suspend fun updateArtwork(songId: String, artworkUrl: String) {
        dao.updateArtwork(songId, artworkUrl)
    }
}

internal fun PlayHistoryEntity.toSong(): Song {
    if (songId.startsWith("yt_")) {
        val ytId = songId.removePrefix("yt_")
        val fallback = Song(id = songId, title = title, artist = artist, artworkUrl = artworkUrl)
        val cached = com.shyan.dreamin.data.service.OfficialArtworkService.getCachedPoster(fallback)
        val finalArt = cached
            ?: if (artworkUrl.isNotBlank() && !artworkUrl.contains("hqdefault.jpg")) artworkUrl
            else "https://i.ytimg.com/vi/$ytId/hqdefault.jpg"
        return Song(
            id = songId,
            title = title,
            artist = artist,
            artworkUrl = finalArt,
            duration = durationMs
        )
    }
    val fallback = Song(id = songId, title = title, artist = artist, artworkUrl = artworkUrl)
    val cached = com.shyan.dreamin.data.service.OfficialArtworkService.getCachedPoster(fallback)
    return Song(
        id = songId,
        title = title,
        artist = artist,
        artworkUrl = cached ?: Song.resolvePoster(title, artworkUrl),
        duration = durationMs
    )
}

private fun SongSummary.toSong(): Song {
    if (songId.startsWith("yt_")) {
        val ytId = songId.removePrefix("yt_")
        val fallback = Song(id = songId, title = title, artist = artist, artworkUrl = artworkUrl)
        val cached = com.shyan.dreamin.data.service.OfficialArtworkService.getCachedPoster(fallback)
        val finalArt = cached
            ?: if (artworkUrl.isNotBlank() && !artworkUrl.contains("hqdefault.jpg")) artworkUrl
            else "https://i.ytimg.com/vi/$ytId/hqdefault.jpg"
        return Song(
            id = songId,
            title = title,
            artist = artist,
            artworkUrl = finalArt
        )
    }
    val fallback = Song(id = songId, title = title, artist = artist, artworkUrl = artworkUrl)
    val cached = com.shyan.dreamin.data.service.OfficialArtworkService.getCachedPoster(fallback)
    return Song(
        id = songId,
        title = title,
        artist = artist,
        artworkUrl = cached ?: Song.resolvePoster(title, artworkUrl)
    )
}
