package com.shyan.dreamin.data.model

import com.shyan.dreamin.data.model.HomeSection.ForYou
import com.shyan.dreamin.data.model.HomeSection.Playlists
import com.shyan.dreamin.data.model.HomeSection.RecentlyPlayed
import com.shyan.dreamin.data.model.HomeSection.TopSongs
import com.shyan.dreamin.data.model.HomeSection.Trending
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutTest {
    private val default = listOf(Playlists, TopSongs, RecentlyPlayed, ForYou, Trending)

    @Test
    fun `starts with everything in today's order`() {
        assertEquals(default, HomeLayout.fromSaved(null).shown)
        assertEquals(HomeLayout(), HomeLayout.fromSaved(""))
    }

    @Test
    fun `comes back as it was saved`() {
        val layout = HomeLayout(listOf(TopSongs, Playlists, Trending, ForYou, RecentlyPlayed), setOf(Trending))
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
        assertEquals(listOf(Trending, TopSongs, RecentlyPlayed, ForYou, Playlists), layout.order)
        assertEquals(setOf(TopSongs), layout.hidden)
    }

    @Test
    fun `a saved line that hides everything shows everything`() {
        val all = HomeSection.entries.joinToString(",") { "-${it.key}" }
        assertEquals(default, HomeLayout.fromSaved(all).shown)
    }

    @Test
    fun `an order from before puts the top songs next to the playlists`() {
        val old = HomeLayout.fromSaved("playlists,jump_back_in,recently_played,top_songs,for_you,-trending")
        assertEquals(default, old.order)
        assertEquals(setOf(Trending), old.hidden)
        assertTrue(old.hasTopSongsNextToPlaylists)
    }

    @Test
    fun `an order someone made before stays`() {
        val mine = HomeLayout.fromSaved("trending,recently_played,-jump_back_in,playlists,for_you,-top_songs")
        assertEquals(listOf(Trending, RecentlyPlayed, Playlists, ForYou, TopSongs), mine.order)
        assertEquals(setOf(TopSongs), mine.hidden)
        assertFalse(mine.hasTopSongsNextToPlaylists)
    }

    @Test
    fun `moving the top songs away from the playlists is kept`() {
        val moved = HomeLayout(listOf(Playlists, RecentlyPlayed, TopSongs, ForYou, Trending))
        assertEquals(moved, HomeLayout.fromSaved(moved.toSaved()))
        assertFalse(moved.hasTopSongsNextToPlaylists)
        assertTrue(moved.hide(RecentlyPlayed).hasTopSongsNextToPlaylists)
    }
}
