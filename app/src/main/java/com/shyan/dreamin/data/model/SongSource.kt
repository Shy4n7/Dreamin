package com.shyan.dreamin.data.model

/** The songs a menu option works on: one song, a selection, or everything in an album or playlist. */
sealed interface SongSource {
    data class One(val song: Song) : SongSource
    data class Many(val songs: List<Song>) : SongSource
    data class OfAlbum(val album: AlbumItem) : SongSource
    data class OfPlaylist(val playlistId: Long) : SongSource
}
