package com.shyan.dreamin.data.local

import com.shyan.dreamin.data.local.entity.FavoriteEntity
import com.shyan.dreamin.data.local.entity.PlaylistEntity
import com.shyan.dreamin.viewmodel.restoredText
import com.shyan.dreamin.viewmodel.savedToFileText
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LibraryBackupTest {
    private fun song(id: String, title: String = "T$id", artist: String = "A") = SavedSong(id, title, artist, "https://x/$id.jpg")
    private fun saved(name: String, at: Long, spotify: String? = null) = SavedPlaylist(name, at, emptyList(), spotify)
    private fun problem(text: String) = assertThrows(BackupException::class.java) { BackupFile.read(text) }.problem

    @Test fun whatIsWrittenIsReadBack() {
        val backup = LibraryBackup(
            listOf(
                SavedPlaylist("இரவு \"night\"", 5L, listOf(song("b"), song("a")), "sp1", "https://x/c.jpg", null),
                SavedPlaylist("Own cover", 6L, emptyList(), null, null, "QUJD")
            ),
            listOf(song("f").copy(addedAt = 7L))
        )
        assertEquals(backup, BackupFile.read(BackupFile.write(backup, 9L)))
    }

    @Test fun otherFilesAreRefused() {
        listOf("", "hello", "[]", "{}", "{\"app\":\"Other\",\"format\":1}", "{\"app\":\"Dreamin\"}", "\u0000\u0001PNG")
            .forEach { assertEquals(it, BackupProblem.NotABackup, problem(it)) }
        val whole = BackupFile.write(LibraryBackup(listOf(saved("P", 1L)), emptyList()), 1L)
        assertEquals("cut off", BackupProblem.NotABackup, problem(whole.dropLast(8)))
        assertEquals(BackupProblem.FromNewerApp, problem(JSONObject(whole).put("format", 2).toString()))
    }

    @Test fun brokenEntriesAreLeftOut() {
        val text = """{"app":"Dreamin","format":1,"playlists":[{"name":" "},3,{"name":"P","songs":[{"id":"a","title":"T"},{"id":"a","title":"T"},{"title":"no id"}]}],
            "favourites":[{"id":"f","title":"F","artist":"A, &, B"},{"id":"g"}]}"""
        val backup = BackupFile.read(text)
        assertEquals(listOf("P"), backup.playlists.map { it.name })
        assertEquals(listOf("a"), backup.playlists[0].songs.map { it.id })
        assertEquals("A, B", backup.favourites.single().artist)
    }

    @Test fun aPlaylistFindsItselfAgain() {
        val renamed = PlaylistEntity(1, "New name", null, 100L)
        val linked = PlaylistEntity(2, "Mix", null, 200L, "sp")
        val sameName = PlaylistEntity(3, "tamil ", null, 300L)
        val matches = BackupRepository.matchPlaylists(
            // The first is called like the third here, but only the one made at the same moment is the same.
            listOf(saved("Tamil", 100L), saved("Mix 2", 9L, "sp"), saved("Tamil", 8L), saved("Tamil", 7L), saved("Other", 6L)),
            listOf(sameName, renamed, linked)
        )
        assertEquals(listOf(renamed, linked, sameName, null, null), matches)
    }

    @Test fun favouritesAreNotDoubled() {
        val here = listOf(FavoriteEntity("1", "Oh Oh", "Anirudh", ""))
        val saved = listOf(song("1", "x"), song("yt_9", "oh oh", "ANIRUDH"), song("2", "Amar", "H"), song("3", "Amar", "H"))
        assertEquals(listOf("2"), BackupRepository.missingFavourites(saved, here).map { it.id })
    }

    @Test fun messages() {
        assertEquals("Saved 1 playlist", savedToFileText(1, 0))
        assertEquals("Saved 4 playlists and 24 favourites", savedToFileText(4, 24))
        assertEquals("Added 1 playlist, 2 songs and 1 favourite", restoredText(1, 2, 1))
        assertEquals("Everything in this file is already here", restoredText(0, 0, 0))
    }

    /** The clean-up writes SQL by hand, so its tables and columns have to exist. */
    @Test fun cleanUpNamesRealColumns() {
        val entities = JSONObject(File("schemas/com.shyan.dreamin.data.local.AppDatabase/8.json").readText()).getJSONObject("database").getJSONArray("entities")
        val columns = (0 until entities.length()).map { entities.getJSONObject(it) }.flatMap { entity ->
            val fields = entity.getJSONArray("fields")
            (0 until fields.length()).map { entity.getString("tableName") to fields.getJSONObject(it).getString("columnName") }
        }.toSet()
        assertEquals(10, SavedArtists.CLEAN_UP_SQL.size)
        SavedArtists.CLEAN_UP_SQL.forEach { sql ->
            val (table, column) = Regex("UPDATE (\\w+) SET (\\w+) ").find(sql)!!.destructured
            assertTrue(sql, (table to column) in columns)
        }
    }
}
