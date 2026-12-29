package com.shyan.dreamin.data.search

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LatinNamesTest {
    @Test
    fun `spells out Tamil script`() {
        val names = mapOf(
            "முன்பே வா" to "munbe vaa", "அசுரன்" to "asuran", "நான் பிழை" to "naan pizhai", "பச்சை நிறமே" to "pachai nirame",
            "போற்று" to "potru", "நெஞ்சம்" to "nenjam", "மங்காத்தா" to "mangaatthaa", "Leo லியோ" to "Leo liyo"
        )
        names.forEach { (tamil, latin) -> assertEquals(latin, TamilSpelling.of(tamil)) }
        assertNull(TamilSpelling.of("kaththi"))
        assertNull(TamilSpelling.of("तुम ही हो"))
    }

    @Test
    fun `takes the usual spelling from the titles`() {
        fun pick(name: String, vararg titles: String) = LatinNames.pick(name, titles.toList())
        assertEquals("Kaththi", pick("கத்தி", "Aathi - Video Song | Kaththi | Vijay | Samantha Ruth Prabhu", "Anirudh Hits"))
        assertEquals("Leo", pick("லியோ", "Badass (From \"Leo\")", "Naa Ready (From \"Leo\")"))
        assertEquals("Rowdy Baby", pick("ரவுடி பேபி", "Maari 2 - Rowdy Baby (Video Song) | Dhanush, Sai Pallavi", "ரவுடி பேபி"))
        assertEquals("Roja", pick("ரோஜா", "Raja Magal", "Roja (Tamil)", "ரோஜா"))
        assertNull(pick("எந்திரன்", "Endhira | A.R. Rahman"))
        assertNull(pick("அசுரன்", "Ellu Vaya Pookalaye"))
    }

    @Test
    fun `asks nobody about a name in English letters`() = runBlocking {
        val asked = mutableListOf<String>()
        val names = LatinNames { asked += it; if (it == "பிகில்") listOf("Verithanam | Bigil") else emptyList() }
        assertEquals("bigil", names.of("bigil"))
        assertEquals("Bigil", names.of("பிகில்"))
        assertEquals("Bigil", names.of("பிகில்"))
        assertEquals("asuran", names.of("அசுரன்"))
        assertEquals("तुम ही हो", names.of("तुम ही हो"))
        assertEquals(listOf("பிகில்", "அசுரன்", "तुम ही हो"), asked)
    }
}
