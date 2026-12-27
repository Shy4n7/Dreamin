package com.shyan.dreamin.service

import android.content.Context
import android.content.SharedPreferences
import android.media.audiofx.LoudnessEnhancer
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AudioFxDefaultsTest {

    /** What the phone has saved. Empty means the listener never changed a sound setting. */
    private val saved = mutableMapOf<String, Any?>()

    @Before fun setUp() {
        for (key in listOf("prefs", "equalizer", "bassBoost", "virtualizer", "loudnessEnhancer")) reset(key, null)
        reset("currentSessionId", 0)
        reset("userPresetName", "Studio Flat")
        AudioFxManager::class.java.getDeclaredField("_uiState").apply { isAccessible = true }
            .let { @Suppress("UNCHECKED_CAST") (it.get(null) as MutableStateFlow<EqualizerUiState>).value = EqualizerUiState() }
    }

    @After fun tearDown() = unmockkAll()

    private fun reset(field: String, value: Any?) =
        AudioFxManager::class.java.getDeclaredField(field).apply { isAccessible = true }.set(null, value)

    private fun start() {
        val editor = mockk<SharedPreferences.Editor>(relaxed = true)
        every { editor.putBoolean(any(), any()) } answers { saved[firstArg()] = secondArg<Boolean>(); editor }
        every { editor.putString(any(), any()) } returns editor
        every { editor.putInt(any(), any()) } answers { saved[firstArg()] = secondArg<Int>(); editor }
        val prefs = mockk<SharedPreferences>()
        every { prefs.edit() } returns editor
        every { prefs.getBoolean(any(), any()) } answers { saved[firstArg()] as Boolean? ?: secondArg() }
        every { prefs.getString(any(), any()) } answers { saved[firstArg()] as String? ?: secondArg() }
        every { prefs.getInt(any(), any()) } answers { saved[firstArg()] as Int? ?: secondArg() }
        val context = mockk<Context>()
        every { context.getSharedPreferences(any(), any()) } returns prefs
        AudioFxManager.init(context)
    }

    private val state get() = AudioFxManager.uiState.value

    @Test fun songsPlayUntouchedUntilTheListenerTurnsEffectsOn() {
        start()
        assertFalse(state.isEnabled)
        assertEquals(0, state.bassBoostStrength)
        assertEquals(0, state.virtualizerStrength)
        AudioFxManager.setEnabled(true)
        assertEquals(true, saved["enabled"])
    }

    @Test fun studioFlatIsReallyFlat() {
        start()
        AudioFxManager.applyPreset("Bass Heavy")
        assertEquals(80, state.bassBoostStrength)
        AudioFxManager.applyPreset("Studio Flat")
        assertEquals(0, state.bassBoostStrength)
    }

    @Test fun oldDefaultsNobodyChoseAreClearedOnce() {
        saved.putAll(mapOf("enabled" to true, "bass" to 40, "virt" to 30))
        start()
        assertFalse(state.isEnabled)
        assertEquals(0, state.bassBoostStrength)
        // Chosen now, on purpose, so the next start keeps them.
        AudioFxManager.setEnabled(true)
        AudioFxManager.setBassBoost(40)
        AudioFxManager.setVirtualizer(30)
        reset("prefs", null)
        start()
        assertTrue(state.isEnabled)
        assertEquals(40, state.bassBoostStrength)
        assertEquals(30, state.virtualizerStrength)
    }

    @Test fun levelsSomeoneSetStay() {
        assertEquals(SavedEffects(true, 60, 0), withoutOldDefaults(SavedEffects(true, 60, 30), "Studio Flat"))
        assertEquals(SavedEffects(true, 0, 55), withoutOldDefaults(SavedEffects(true, 40, 55), "Studio Flat"))
        assertEquals("a preset keeps its bass", SavedEffects(true, 45, 0), withoutOldDefaults(SavedEffects(true, 45, 30), "Rock"))
        assertEquals("own band levels stay on", SavedEffects(true, 0, 0), withoutOldDefaults(SavedEffects(true, 40, 30), "Custom"))
        assertEquals("off stays off", SavedEffects(false, 60, 0), withoutOldDefaults(SavedEffects(false, 60, 30), "Rock"))
    }

    @Test fun loudnessNormalizationWorksWithEffectsOff() {
        start()
        val loudness = mockk<LoudnessEnhancer>(relaxed = true)
        reset("loudnessEnhancer", loudness)
        AudioFxManager.setLoudnessNormalization(true)
        verify { loudness.enabled = true }
        AudioFxManager.setEnabled(true)
        AudioFxManager.setEnabled(false)
        verify(exactly = 0) { loudness.enabled = false }
    }
}
