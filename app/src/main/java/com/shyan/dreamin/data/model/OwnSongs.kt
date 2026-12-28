package com.shyan.dreamin.data.model

import androidx.compose.runtime.Immutable
import kotlin.random.Random

/** The songs a person already has in the app, sorted by where they are, to pick favourites from. */
@Immutable
data class OwnSongs(
    val mostPlayed: List<Song> = emptyList(),
    val playlists: List<Pair<String, List<Song>>> = emptyList(),
    val recentlyPlayed: List<Song> = emptyList(),
    val downloads: List<Song> = emptyList()
) {
    /** All of them, each song once. */
    val all: List<Song> = eachSongOnce(mostPlayed + playlists.flatMap { it.second } + recentlyPlayed + downloads)
}

/** The same song can be saved under two ids, so title and artist have to differ too. */
fun eachSongOnce(songs: List<Song>): List<Song> {
    val ids = HashSet<String>(songs.size * 2)
    val names = HashSet<String>(songs.size * 2)
    return songs.filter { song -> ids.add(song.id) && (song.title.isBlank() || names.add(song.nameKey())) }
}

/** What a song is called, without caring for capitals. */
fun Song.nameKey(): String = "${title.trim().lowercase()}|${artist.trim().lowercase()}"

/**
 * Everything the person saved as one shuffled queue. [downloads] come first in [isOffline], because the
 * others cannot play then.
 */
fun shuffleOwnSongs(downloads: List<Song>, others: List<Song>, isOffline: Boolean, random: Random = Random.Default): List<Song> {
    val songs = eachSongOnce(downloads + others)
    if (!isOffline) return songs.shuffled(random)
    val offlineIds = downloads.mapTo(HashSet()) { it.id }
    val (here, away) = songs.partition { it.id in offlineIds }
    return here.shuffled(random) + away.shuffled(random)
}

/** These songs in the order of [ids]. A song that is not in it comes after them, where it was. */
fun List<Song>.inOrderOf(ids: List<String>): List<Song> {
    val places = HashMap<String, Int>(ids.size * 2).also { map -> ids.forEachIndexed { i, id -> map[id] = i } }
    return sortedBy { places[it.id] ?: Int.MAX_VALUE }
}
