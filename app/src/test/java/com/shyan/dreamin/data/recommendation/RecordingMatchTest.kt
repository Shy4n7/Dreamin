package com.shyan.dreamin.data.recommendation

import com.shyan.dreamin.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingMatchTest {
    private fun song(id: String, title: String, artist: String, seconds: Int) = Song(id = id, title = title, artist = artist, duration = seconds * 1000L)
    private fun pick(title: String, artist: String, seconds: Int, vararg candidates: Song) =
        RecordingMatch.pick(RecordingMatch.wanted(title, artist, seconds * 1000L, "tamil"), candidates.toList())?.id
    private fun tamil(id: String, title: String, artist: String, seconds: Int, album: String = "", language: String = "tamil") =
        song(id, title, artist, seconds).copy(album = album, language = language)

    @Test
    fun `the artist's own recording wins over covers and other versions`() {
        assertEquals(
            "right",
            pick(
                "Espresso", "Sabrina Carpenter", 175,
                song("cover", "Espresso", "Shadow Tower", 175),
                song("sped", "Espresso (Sped Up)", "Sabrina Carpenter", 150),
                song("karaoke", "Espresso (Originally Performed by Sabrina Carpenter) (Karaoke Version)", "Sing King", 175),
                song("right", "Espresso", "Sabrina Carpenter", 176)
            )
        )
    }

    @Test
    fun `only covers is nothing found, even at the same length`() {
        assertNull(pick("Blinding Lights", "The Weeknd", 200, song("a", "Blinding Lights", "Error404, Glowave Town", 200), song("b", "Blinding Lights", "ZZang KARAOKE", 200)))
    }

    @Test
    fun `a very different length is another recording`() {
        assertNull(pick("Golden", "HUNTR/X, EJAE", 194, song("a", "Golden", "HUNTR/X", 420)))
    }

    @Test
    fun `a remaster is the same recording and its year is no part of the title`() {
        assertEquals("a", pick("Bohemian Rhapsody - Remastered 2011", "Queen", 354, song("a", "Bohemian Rhapsody", "Queen", 355)))
        assertEquals("a", pick("Dreams - 2004 Remaster", "Fleetwood Mac", 257, song("a", "Dreams (2004 Remaster)", "Fleetwood Mac", 258)))
        assertEquals("1979", RecordingMatch.wanted("1979 - Remastered 2012", "", 0L, "english").title)
        assertEquals("Master of Puppets", RecordingMatch.wanted("Master of Puppets (Remastered)", "", 0L, "english").title)
    }

    @Test
    fun `a live take is only itself`() {
        assertNull(pick("Wonderwall", "Oasis", 258, song("a", "Wonderwall (Live)", "Oasis", 258)))
        assertEquals("a", pick("Wonderwall - Live", "Oasis", 258, song("a", "Wonderwall (Live)", "Oasis", 258)))
    }

    @Test
    fun `names with accents and several artists still match`() {
        assertEquals("a", pick("APT.", "ROSÉ, Bruno Mars", 170, song("a", "APT.", "Rose & Bruno Mars", 170)))
        assertEquals("a", pick("Tum Ho Toh", "Vishal Mishra, Hansika Pareek", 305, song("a", "Tum Ho Toh", "Vishal Mishra", 304)))
    }

    @Test
    fun `another song by the same composer is not it`() {
        assertNull(pick("Kannai Nambathey", "G.V. Prakash Kumar,Gana Bala", 261, tamil("a", "Neno Butterfly (From \"Vishwanath & Sons\")", "G.V. Prakash Kumar, Sublahshini", 208)))
        assertNull(pick("Siru Paarvayalae", "Harris Jayaraj, Karthik, Harini", 296, tamil("a", "Roja Kadale (From ''Anegan'')", "Harris Jayaraj, Shankar Mahadevan", 321)))
        assertNull(pick("Ammadi Aathadi", "Yuvan Shankar Raja, Suchitra", 329, tamil("a", "Machaan Machaan (From \"Silambattam\")", "Yuvan Shankar Raja, Ilaiyaraaja", 326)))
        assertNull(pick("En Anbe", "Harris Jayaraj, Benny Dayal", 367, tamil("a", "Anbe Anbe", "Harris Jayaraj, Harish Raghavendra", 345)))
        assertNull(pick("Vaazhkai - From \"Naveena Saraswathi Sabatham\"", "Gana Bala", 275, tamil("a", "Valkai Dhan", "Gana Bala", 256, "Marumunai")))
    }

    @Test
    fun `the Tamil song wins over the film's Telugu dub`() {
        val telugu = tamil("te", "Soniya Soniya", "P. Unnikrishnan, Udit Narayan, Harini", 332, "Rakshakudu", "telugu")
        val ta = tamil("ta", "Soniya Soniya", "Udit Narayan, Unnikrishnan, Harini", 333, "Ratchagan")
        assertEquals("ta", pick("Soniya Soniya", "Udit Narayan, Unnikrishnan, Harini, A.R. Rahman", 332, telugu, ta))
        assertNull(pick("Soniya Soniya", "Udit Narayan, Unnikrishnan, Harini, A.R. Rahman", 332, telugu))
        assertNull(pick("Kadhal Rojave", "S. P. Balasubrahmanyam", 304, tamil("te", "Kadhal Rojave (Telugu)", "S. P. Balasubrahmanyam", 304, language = "")))
    }

    @Test
    fun `the male and the female version are two recordings`() {
        val female = tamil("f", "Kannukku Mai Azhagu (Female)", "A.R. Rahman, P. Susheela", 264)
        val male = tamil("m", "Kannukku Mai Azhagu (Male)", "A.R. Rahman, Unni Menon", 264)
        assertEquals("m", pick("Kannukku Mai Azhagu - Male", "A.R. Rahman, Unni Menon", 264, female, male))
        assertNull(pick("Kannukku Mai Azhagu - Male", "A.R. Rahman, Unni Menon", 264, female))
        assertEquals("s", pick("Sotta Sotta", "Srinivas, Vairamuthu", 334, tamil("s", "Sotta Sotta (Male Version)", "Srinivas", 334)))
        assertEquals("d", pick("Mettuppodu Mettuppodu", "S. P. Balasubrahmanyam", 494, tamil("d", "Mettuppodu Mettuppodu (From \"Duet\")", "S. P. Balasubrahmanyam", 489)))
    }

    @Test
    fun `a mix or someone's version is only itself, unless the length says it's the same`() {
        assertNull(pick("Goa", "Yuvan Shankar Raja, Krishh", 280, tamil("a", "Goa (Club Mix)", "Yuvan Shankar Raja", 275)))
        assertNull(pick("Ennai Vittu - Yuvanshankar Raja Version", "Yuvan Shankar Raja", 231, tamil("a", "Ennai Vittu", "Sid Sriram, Yuvan Shankar Raja", 238)))
        assertEquals("a", pick("Kalyaana Maalai", "S. P. Balasubrahmanyam", 279, tamil("a", "Kalyaana Maalai (Version, 1)", "Ilaiyaraaja, S.P. Balasubrahmanyam", 279)))
        assertEquals("a", pick("Thayya Thayya, Pt. 1", "Hariharan, Subha", 408, tamil("a", "Thayya Thayya - 1", "A.R. Rahman, Hariharan, Shubha", 410)))
        assertNull(pick("Theme Music 1", "Yuvan Shankar Raja", 66, tamil("a", "Theme Music 2", "Yuvan Shankar Raja", 66)))
    }

    @Test
    fun `a karaoke album has no singer`() {
        assertNull(pick("Kannum Kannum", "A.R. Rahman, Mano", 248, tamil("k", "Kannum Kannum", "A.R. Rahman", 248, "Karaoke Instrumental Vol. - 2")))
    }

    @Test
    fun `a Tamil song credited to someone else needs the same length`() {
        assertEquals("a", pick("Rahathulla", "Chandralekha Annupamaa", 290, tamil("a", "Rahathulla", "Anubama", 291)))
        assertEquals("a", pick("Minnalea En Vazhvin", "S. P. Balasubrahmanyam", 336, tamil("a", "Minnalea En Vazhvin", "S. P. Balasubramaniam", 337)))
        assertNull(pick("Rasathi", "A.R. Rahman, Shahul Hameed", 275, tamil("a", "Rasathi", "Vineeth Sreenivasan, Shaan Rahman", 238)))
    }

    @Test
    fun `an English song's Hindi cover of the same length is not it`() {
        val sunflower = RecordingMatch.wanted("Sunflower - Spider-Man: Into the Spider-Verse", "Post Malone, Swae Lee", 157_000L, "english")
        assertNull(RecordingMatch.pick(sunflower, listOf(tamil("a", "SUNFLOWER (HINDI VERSION)", "HELLKINGMUXIC", 156, language = "hindi")), anyLanguage = true, anyCut = true))
    }

    @Test
    fun `another cut may be a quarter longer, not half`() {
        fun any(seconds: Int, found: Int) = RecordingMatch.pick(RecordingMatch.wanted("Theme Music 1", "Yuvan Shankar Raja", seconds * 1000L, "tamil"), listOf(tamil("a", "Theme Music 1", "Yuvan Shankar Raja", found)), anyCut = true)
        assertNull(any(66, 102))
        assertEquals("a", any(300, 360)?.id)
    }

    @Test
    fun `the film in the name is read and the labels behind it are not`() {
        val name = "Nattu Sarakku - Language:Tamil; Film:Pudhukotaiyilirundu Saravanan; Film Artiest: Dhanush, Abarna"
        assertEquals("Nattu Sarakku", RecordingMatch.wanted(name, "", 0L, "tamil").title)
        assertEquals("Pudhukotaiyilirundu Saravanan", RecordingMatch.wanted(name, "", 0L, "tamil").film)
        assertEquals("Pokkiri", RecordingMatch.wanted("Tamil Tamil (From \"Pokkiri\")", "", 0L, "tamil").film)
        assertEquals("a", pick(name, "Yuvan Shankar Raja", 276, tamil("a", "Nattu Sarakku", "Dhanush, Ranjith, Lavanya", 276)))
    }

    @Test
    fun `spelling differs from one place to the next`() {
        assertEquals("a", pick("Pachai Kili Paadum Paattu", "Shahul Hameed, Minmini", 281, tamil("a", "Pacha Kili Paadum", "A.R. Rahman, Shahul Hameed, Minmini", 282)))
        assertEquals("a", pick("Valaiyosai Kalakala", "Lata Mangeshkar", 268, tamil("a", "Valaiyosai", "Ilaiyaraaja, S.P. Balasubrahmanyam & Lata Mangeshkar", 275)))
        assertEquals("a", pick("Yeai Durai", "Vidyasagar, Tippu, Saindhavi", 256, tamil("a", "Yeau Durra", "Vidyasagar, Tippu, Saindhavi", 257)))
        assertEquals("a", pick("Narumugaiyeh Narumugaiyeh", "Unnikrishnan, Bombay Jayashri", 387, tamil("a", "Narumugaye (From \"Iruvar\")", "Unnikrishnan, Bombay Jayashree", 387)))
        assertEquals("a", pick("நறுமுகையே", "உன்னிகிருஷ்ணன்", 387, tamil("a", "Narumugaye", "Unnikrishnan, Bombay Jayashree", 387)))
    }

    @Test
    fun `another version isn't taken from memory`() {
        val wanted = RecordingMatch.wanted("Thaalathil (Western)", "A.R. Rahman", 148_000L, "tamil")
        assertFalse(RecordingMatch.canStandIn(wanted, "Thaalathil", 375_000L))
        assertTrue(RecordingMatch.canStandIn(wanted, "Thaalathil (Western)", 149_000L))
        assertFalse(RecordingMatch.canStandIn(RecordingMatch.wanted("Kannai Vittu - Remix", "", 205_000L, "tamil"), "Kannai Vittu", 205_000L))
    }
}
