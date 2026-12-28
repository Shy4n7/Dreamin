package com.shyan.dreamin.data.service

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class YouTubeRadioParseTest {
    private fun run(t: String) = JSONObject().put("text", t)
    private fun panel(id: String, title: String, vararg byline: String): JSONObject {
        val runs = JSONArray(); byline.forEach { runs.put(run(it)) }
        return JSONObject().put("playlistPanelVideoRenderer", JSONObject()
            .put("videoId", id)
            .put("title", JSONObject().put("runs", JSONArray().put(run(title))))
            .put("longBylineText", JSONObject().put("runs", runs)))
    }

    @Test fun seedDroppedAndAllArtistsKept() {
        val root = JSONObject().put("contents", JSONArray()
            .put(panel("SEEDSEEDSEE", "Seed", "A"))
            .put(panel("aaaaaaaaaaa", "Playlist Love", "A1", " & ", "A2", " • ", "Album X", " • ", "4:01")))
        val tracks = YouTubeRadioService.radioTracksFrom(root, "SEEDSEEDSEE")
        assertEquals(1, tracks.size)
        assertEquals("Playlist Love", tracks[0].title)
        assertEquals("A1, A2", tracks[0].artist)
        assertEquals("Album X", tracks[0].album)
    }

    private fun column(vararg pieces: String) = JSONObject().put("musicResponsiveListItemFlexColumnRenderer",
        JSONObject().put("text", JSONObject().put("runs", JSONArray(pieces.map(::run)))))

    private fun row(title: String, vararg byline: String) = JSONObject().put("musicResponsiveListItemRenderer", JSONObject()
        .put("playlistItemData", JSONObject().put("videoId", "aaaaaaaaaaa"))
        .put("flexColumns", JSONArray(listOf(column(title), column(*byline)))))

    @Test fun searchNamesOnlyTheArtists() {
        val rows = JSONArray(listOf(
            row("Two", "Dev Prakash", " & ", "Baby", " • ", "Album X", " • ", "4:01"),
            row("Three", "A", ", ", "B", " & ", "C", " • ", "Album Y", " • ", "3:00"),
            row("Duo", "Simon & Garfunkel", " • ", "Bookends", " • ", "3:00")
        ))
        val shelf = JSONObject().put("musicShelfRenderer", JSONObject().put("contents", rows))
        val tab = JSONObject().put("tabRenderer", JSONObject().put("content", JSONObject()
            .put("sectionListRenderer", JSONObject().put("contents", JSONArray(listOf(shelf))))))
        val root = JSONObject().put("contents", JSONObject().put("tabbedSearchResultsRenderer", JSONObject().put("tabs", JSONArray(listOf(tab)))))
        val songs = mutableListOf<com.shyan.dreamin.data.model.Song>()
        YouTubeTrackResolver.parseSearchResults(root, songs, 10)
        assertEquals(listOf("Dev Prakash, Baby", "A, B, C", "Simon & Garfunkel"), songs.map { it.artist })
        assertEquals("Album X", songs[0].album)
        assertEquals(241_000L, songs[0].duration)
    }

    @Test fun trendingNamesOnlyTheArtists() {
        val out = mutableListOf<YouTubeRadioTrack>()
        YouTubeRadioService.extractWebRemixSongs(row("Song", "A", ", ", "B", " & ", "C", " • ", "Album Y"), out)
        assertEquals("A, B, C", out.first().artist)
    }
}
