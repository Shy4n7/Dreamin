package com.shyan.dreamin.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistNamesTest {
    @Test fun signsBetweenNamesAreNoNames() {
        assertEquals("A, B", creditOf(listOf("A", " & ", "B")))
        assertEquals("A, B, C", creditOf(listOf("A", ", ", "B", " and ", "C")))
        assertEquals("A, B", creditOf(listOf("A", " feat. ", "B", " & ")))
        assertEquals("", creditOf(listOf(" & ", "")))
    }

    @Test fun realNamesStayWhole() {
        assertEquals("Simon & Garfunkel, B", creditOf(listOf("Simon & Garfunkel", " & ", "B")))
        assertEquals("X", creditOf(listOf("X")))
        assertEquals("A, X, B", creditOf(listOf("A", ", ", "X", " & ", "B")))
        assertEquals("A, B", creditOf(listOf("A", " x ", "B")))
    }

    @Test fun savedCreditsAreCleaned() {
        assertEquals("Dev Prakash, Baby", withoutSignsAsNames("Dev Prakash, &, Baby"))
        assertEquals("A, B, C, D", withoutSignsAsNames("A, ,, B, ,, C, &, D"))
        listOf("Simon & Garfunkel", "Vishal & Shekhar, KK", "A, B", "").forEach { assertEquals(it, withoutSignsAsNames(it)) }
    }
}
