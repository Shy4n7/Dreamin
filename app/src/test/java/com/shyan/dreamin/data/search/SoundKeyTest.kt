package com.shyan.dreamin.data.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundKeyTest {

    @Test
    fun `the same word spelled differently has the same sounds`() {
        assertEquals(SoundKey.of("thamarai"), SoundKey.of("tamarai"))
        assertEquals(SoundKey.of("mazhai"), SoundKey.of("malai"))
        assertEquals(SoundKey.of("chandran"), SoundKey.of("sandhran"))
        assertEquals(SoundKey.of("poo"), SoundKey.of("pooo"))
    }

    @Test
    fun `a word in its own script sounds like the word in English letters`() {
        assertEquals(SoundKey.of("thamarai"), SoundKey.of("தாமரை"))
        assertEquals(SoundKey.of("mazhai"), SoundKey.of("மழை"))
        assertEquals(SoundKey.of("zindagi"), SoundKey.of("ज़िंदगी"))
        assertEquals(SoundKey.of("samudram"), SoundKey.of("సముద్రం"))
        assertEquals(SoundKey.of("kadal"), SoundKey.of("കടൽ"))
    }

    @Test
    fun `different words sound different`() {
        assertNotEquals(SoundKey.of("thamarai"), SoundKey.of("kadal"))
        assertNotEquals(SoundKey.withVowels("Gerua"), SoundKey.withVowels("Kora"))
    }

    @Test
    fun `a line fits where it is, and loses a little for each wrong sound`() {
        val text = SoundKey.of("green lanterns drift above the sleeping harbour tonight")
        assertEquals(1.0, SoundKey.fit(SoundKey.of("lanterns drift above"), text), 0.0)
        assertTrue(SoundKey.fit(SoundKey.of("lanterns lift above"), text) in 0.8..0.95)
        assertTrue(SoundKey.fit(SoundKey.of("quick brown foxes jump"), text) < 0.7)
        assertEquals(0.0, SoundKey.fit("tn", text), 0.0)
        assertEquals(0.0, SoundKey.fit("tnrkl", ""), 0.0)
    }
}
