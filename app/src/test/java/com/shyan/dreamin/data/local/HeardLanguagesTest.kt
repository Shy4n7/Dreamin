package com.shyan.dreamin.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

class HeardLanguagesTest {
    @Test
    fun `their own languages come first, those of the charts last`() {
        val ranked = HeardLanguages.ranked(heard = mapOf("malayalam" to 5, "tamil" to 9), saved = listOf("Hindi", "", "youtube"), charts = listOf("tamil", "telugu", "telugu"))
        assertEquals(listOf("tamil", "malayalam", "hindi", "telugu"), ranked)
        assertEquals(listOf("tamil"), HeardLanguages.ranked(emptyMap(), emptyList(), listOf("tamil")))
    }
}
