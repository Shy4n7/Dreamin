package com.shyan.dreamin.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistRowsTest {
    private fun rows(count: Int) = playlistRows((1..count).toList())

    @Test
    fun `an odd number puts the first across the whole width`() {
        assertEquals(listOf(listOf(1)), rows(1))
        assertEquals(listOf(listOf(1), listOf(2, 3)), rows(3))
        assertEquals(listOf(listOf(1), listOf(2, 3), listOf(4, 5)), rows(5))
    }

    @Test
    fun `an even number stands in pairs`() {
        assertEquals(listOf(listOf(1, 2)), rows(2))
        assertEquals(listOf(listOf(1, 2), listOf(3, 4), listOf(5, 6)), rows(6))
    }

    @Test
    fun `no more than six and nothing for none`() {
        assertEquals(rows(6), rows(40))
        assertTrue(rows(0).isEmpty())
    }
}
