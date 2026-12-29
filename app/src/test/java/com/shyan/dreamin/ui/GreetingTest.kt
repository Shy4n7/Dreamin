package com.shyan.dreamin.ui

import com.shyan.dreamin.ui.screens.greeting
import org.junit.Assert.assertEquals
import org.junit.Test

class GreetingTest {
    @Test
    fun `greets by name when there is one`() {
        assertEquals("Good evening, Maya", greeting("Good evening", "Maya"))
    }

    @Test
    fun `leaves out the comma without a name`() {
        assertEquals("Good evening", greeting("Good evening", ""))
        assertEquals("Good evening", greeting("Good evening", "  "))
    }
}
