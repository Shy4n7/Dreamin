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
}
