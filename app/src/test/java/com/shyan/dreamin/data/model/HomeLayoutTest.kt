package com.shyan.dreamin.data.model

import com.shyan.dreamin.data.model.HomeSection.ForYou
import com.shyan.dreamin.data.model.HomeSection.JumpBackIn
import com.shyan.dreamin.data.model.HomeSection.Playlists
import com.shyan.dreamin.data.model.HomeSection.RecentlyPlayed
import com.shyan.dreamin.data.model.HomeSection.TopSongs
import com.shyan.dreamin.data.model.HomeSection.Trending
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutTest {
    private val default = listOf(Playlists, JumpBackIn, RecentlyPlayed, TopSongs, ForYou, Trending)

    @Test
    fun `starts with everything in today's order`() {
        assertEquals(default, HomeLayout.fromSaved(null).shown)
        assertEquals(HomeLayout(), HomeLayout.fromSaved(""))
    }

    @Test
    fun `comes back as it was saved`() {
        val layout = HomeLayout(listOf(TopSongs, Playlists, Trending, JumpBackIn, ForYou, RecentlyPlayed), setOf(Trending, JumpBackIn))
        assertEquals(layout, HomeLayout.fromSaved(layout.toSaved()))
        assertEquals(listOf(TopSongs, Playlists, ForYou, RecentlyPlayed), layout.shown)
    }

    @Test
    fun `a hidden part comes back to its place`() {
        val hidden = HomeLayout().hide(RecentlyPlayed)
        assertEquals(default - RecentlyPlayed, hidden.shown)
        assertEquals(default, hidden.show(RecentlyPlayed).shown)
    }

    @Test
    fun `the last part can't be hidden`() {
        val one = default.drop(1).fold(HomeLayout()) { layout, section -> layout.hide(section) }
        assertEquals(listOf(Playlists), one.shown)
        assertFalse(one.canHide(Playlists))
        assertEquals(one, one.hide(Playlists))
        assertTrue(one.show(Trending).canHide(Playlists))
    }

    @Test
    fun `parts this version doesn't know are left out and new ones get a place`() {
        val layout = HomeLayout.fromSaved("trending,gone,-top_songs,playlists,trending")
        assertEquals(listOf(Trending, TopSongs, ForYou, Playlists, JumpBackIn, RecentlyPlayed), layout.order)
        assertEquals(setOf(TopSongs), layout.hidden)
    }

    @Test
    fun `a saved line that hides everything shows everything`() {
        val all = HomeSection.entries.joinToString(",") { "-${it.key}" }
        assertEquals(default, HomeLayout.fromSaved(all).shown)
    }
}
