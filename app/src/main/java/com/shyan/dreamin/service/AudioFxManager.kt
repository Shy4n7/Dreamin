package com.shyan.dreamin.service

import com.shyan.dreamin.util.logIgnored
import android.content.Context
import android.content.SharedPreferences
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.os.Build
import com.shyan.dreamin.data.model.HeadphoneProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class EqualizerBand(
    val index: Int,
    val centerFreqHz: Int,
    val gainMillibels: Int,
    val minMillibels: Int,
    val maxMillibels: Int
)

data class EqualizerUiState(
    // Off, and at zero, until the listener chooses otherwise: songs play as they were recorded.
    val isEnabled: Boolean = false,
    val selectedPresetName: String = "Studio Flat",
    val bassBoostStrength: Int = 0,       // 0 - 100%
    val virtualizerStrength: Int = 0,     // 0 - 100%
    val isLoudnessNormalizationEnabled: Boolean = false,
    val loudnessGainMb: Int = 200,        // 0 - 1000 mB
    val bands: List<EqualizerBand> = emptyList(),
    val availablePresets: List<String> = listOf("Studio Flat", "Bass Heavy", "Vocal Clarity", "Electronic", "Rock", "Acoustic"),
    val activeAutoEqProfile: HeadphoneProfile? = null
)

object AudioFxManager {
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var prefs: SharedPreferences? = null

    private val _uiState = MutableStateFlow(EqualizerUiState())
    val uiState: StateFlow<EqualizerUiState> = _uiState.asStateFlow()

    private var currentSessionId: Int = 0

    /** The preset the user chose. An AutoEQ profile only overrides it while headphones are connected. */
    private var userPresetName: String = "Studio Flat"

    /** Band gains of the "Custom" preset, by band index, so they survive a restart. */
    private var customBandGains: List<Int> = emptyList()

    private const val CUSTOM_PRESET = "Custom"
    private const val AUTO_EQ_PREFIX = "AutoEq: "

    /** Set once the settings saved by a build that had effects on by default were looked at. */
    private const val KEY_EFFECTS_OFF_BY_DEFAULT = "effects_off_by_default"

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.getSharedPreferences("dreamin_audiofx_prefs", Context.MODE_PRIVATE)
            loadSavedSettings()
        }
    }

    fun attachAudioSession(sessionId: Int) {
        if (sessionId == 0 || sessionId == currentSessionId) return
        currentSessionId = sessionId
        release()

        // 1. Hardware Equalizer
        try {
            equalizer = Equalizer(0, sessionId).apply {
                enabled = _uiState.value.isEnabled
            }
            refreshBandsFromHardware()
            // Restore what was active before, without touching the saved bass boost strength.
            val profile = _uiState.value.activeAutoEqProfile
            if (profile != null) applyAutoEqProfile(profile) else applyPresetBands()
        } catch (e: Exception) {
            android.util.Log.w("AudioFxManager", "Equalizer init skipped: ${e.message}")
        }

        // 2. Dynamic BassBoost
        try {
            bassBoost = BassBoost(0, sessionId).apply {
                enabled = _uiState.value.isEnabled
                if (strengthSupported) {
                    setStrength(((_uiState.value.bassBoostStrength / 100f) * 1000).toInt().toShort())
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("AudioFxManager", "BassBoost init skipped: ${e.message}")
        }

        // 3. 3D Spatial Virtualizer
        try {
            virtualizer = Virtualizer(0, sessionId).apply {
                enabled = _uiState.value.isEnabled
                if (strengthSupported) {
                    setStrength(((_uiState.value.virtualizerStrength / 100f) * 1000).toInt().toShort())
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("AudioFxManager", "Virtualizer init skipped: ${e.message}")
        }

        // 4. Loudness Enhancer (Auto Volume Normalization)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                loudnessEnhancer = LoudnessEnhancer(sessionId).apply {
                    val active = _uiState.value.isLoudnessNormalizationEnabled
                    enabled = active
                    if (active) {
                        setTargetGain(_uiState.value.loudnessGainMb)
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("AudioFxManager", "LoudnessEnhancer init skipped: ${e.message}")
        }
    }

    private fun refreshBandsFromHardware() {
        val eq = equalizer ?: return
        try {
            val numBands = eq.numberOfBands.toInt()
            val minLevel = eq.bandLevelRange[0].toInt()
            val maxLevel = eq.bandLevelRange[1].toInt()

            val bandList = mutableListOf<EqualizerBand>()
            for (i in 0 until numBands) {
                val freq = eq.getCenterFreq(i.toShort()) / 1000 // mHz to Hz
                val currentLevel = eq.getBandLevel(i.toShort()).toInt()
                bandList.add(
                    EqualizerBand(
                        index = i,
                        centerFreqHz = freq,
                        gainMillibels = currentLevel,
                        minMillibels = minLevel,
                        maxMillibels = maxLevel
                    )
                )
            }
            _uiState.value = _uiState.value.copy(bands = bandList)
        } catch (e: Exception) {
            android.util.Log.w("AudioFxManager", "refreshBands failed: ${e.message}")
        }
    }

    fun setEnabled(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(isEnabled = enabled)
        try {
            equalizer?.enabled = enabled
            bassBoost?.enabled = enabled
            virtualizer?.enabled = enabled
            // Loudness normalization has its own switch, in the stream details, and is left alone.
            saveSettings()
        } catch (e: Exception) { e.logIgnored("AudioFxManager") }
    }

    fun setBandLevel(bandIndex: Int, levelMillibels: Int) {
        try {
            equalizer?.setBandLevel(bandIndex.toShort(), levelMillibels.toShort())
            val updated = _uiState.value.bands.map {
                if (it.index == bandIndex) it.copy(gainMillibels = levelMillibels) else it
            }
            userPresetName = CUSTOM_PRESET
            customBandGains = updated.sortedBy { it.index }.map { it.gainMillibels }
            _uiState.value = _uiState.value.copy(bands = updated, selectedPresetName = CUSTOM_PRESET, activeAutoEqProfile = null)
            saveSettings()
        } catch (e: Exception) { e.logIgnored("AudioFxManager") }
    }

    fun setBassBoost(strengthPercent: Int) {
        _uiState.value = _uiState.value.copy(bassBoostStrength = strengthPercent)
        try {
            if (bassBoost?.strengthSupported == true) {
                bassBoost?.setStrength(((strengthPercent / 100f) * 1000).toInt().toShort())
            }
            saveSettings()
        } catch (e: Exception) { e.logIgnored("AudioFxManager") }
    }

    fun setVirtualizer(strengthPercent: Int) {
        _uiState.value = _uiState.value.copy(virtualizerStrength = strengthPercent)
        try {
            if (virtualizer?.strengthSupported == true) {
                virtualizer?.setStrength(((strengthPercent / 100f) * 1000).toInt().toShort())
            }
            saveSettings()
        } catch (e: Exception) { e.logIgnored("AudioFxManager") }
    }

    fun setLoudnessNormalization(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(isLoudnessNormalizationEnabled = enabled)
        try {
            loudnessEnhancer?.apply {
                this.enabled = enabled
                if (enabled) {
                    setTargetGain(_uiState.value.loudnessGainMb)
                }
            }
            saveSettings()
        } catch (e: Exception) { e.logIgnored("AudioFxManager") }
    }

    fun setLoudnessGain(gainMb: Int) {
        val clamped = gainMb.coerceIn(0, 1000)
        _uiState.value = _uiState.value.copy(loudnessGainMb = clamped)
        try {
            if (_uiState.value.isLoudnessNormalizationEnabled) {
                loudnessEnhancer?.setTargetGain(clamped)
            }
            saveSettings()
        } catch (e: Exception) { e.logIgnored("AudioFxManager") }
    }

    fun applyPreset(presetName: String) {
        userPresetName = presetName
        _uiState.value = _uiState.value.copy(selectedPresetName = presetName, activeAutoEqProfile = null)
        applyPresetBands()
        // Picking a preset sets its matching bass level; restoring one at startup does not.
        setBassBoost(defaultBassFor(presetName))
        saveSettings()
    }

    fun applyAutoEqProfile(profile: HeadphoneProfile?) {
        if (profile == null) {
            _uiState.value = _uiState.value.copy(activeAutoEqProfile = null, selectedPresetName = userPresetName)
            applyPresetBands()
            return
        }
        // Kept even when no audio session exists yet, so attachAudioSession applies it.
        _uiState.value = _uiState.value.copy(activeAutoEqProfile = profile, selectedPresetName = AUTO_EQ_PREFIX + profile.model)
        val eq = equalizer ?: return

        val minMb = eq.bandLevelRange[0].toInt()
        val maxMb = eq.bandLevelRange[1].toInt()
        val updatedBands = mutableListOf<EqualizerBand>()

        try {
            val numBands = eq.numberOfBands.toInt()
            for (i in 0 until numBands) {
                val centerFreqHz = eq.getCenterFreq(i.toShort()) / 1000
                val targetGain = profile.frequencyGainsMb.minByOrNull { Math.abs(it.key - centerFreqHz) }?.value ?: 0
                val clampedMb = targetGain.coerceIn(minMb, maxMb)
                eq.setBandLevel(i.toShort(), clampedMb.toShort())
                updatedBands.add(
                    EqualizerBand(
                        index = i,
                        centerFreqHz = centerFreqHz,
                        gainMillibels = clampedMb,
                        minMillibels = minMb,
                        maxMillibels = maxMb
                    )
                )
            }
            _uiState.value = _uiState.value.copy(bands = updatedBands)
        } catch (e: Exception) { e.logIgnored("AudioFxManager") }
    }

    /** Sets the equalizer bands for the user's preset. Leaves bass boost alone. */
    private fun applyPresetBands() {
        val eq = equalizer ?: return
        try {
            val numBands = eq.numberOfBands.toInt()
            val minLevel = eq.bandLevelRange[0].toInt()
            val maxLevel = eq.bandLevelRange[1].toInt()
            val scale = maxLevel.coerceAtLeast(1000)
            val targets = (0 until numBands).map { i ->
                val mb = if (userPresetName == CUSTOM_PRESET) {
                    customBandGains.getOrElse(i) { 0 }
                } else {
                    (presetGains(userPresetName).getOrElse(i) { 0f } * scale).toInt()
                }
                // Presets are written for 1000 mB; keep them inside what this device supports.
                mb.coerceIn(minLevel, maxLevel)
            }
            targets.forEachIndexed { i, mb -> eq.setBandLevel(i.toShort(), mb.toShort()) }
            val updated = _uiState.value.bands.map { band ->
                band.copy(gainMillibels = targets.getOrElse(band.index) { band.gainMillibels })
            }
            _uiState.value = _uiState.value.copy(bands = updated)
        } catch (e: Exception) { e.logIgnored("AudioFxManager") }
    }

    private fun presetGains(name: String): List<Float> = when (name) {
        "Bass Heavy" -> listOf(0.70f, 0.40f, 0.00f, 0.20f, 0.30f)
        "Vocal Clarity" -> listOf(-0.20f, 0.10f, 0.60f, 0.40f, 0.10f)
        "Electronic" -> listOf(0.60f, 0.30f, -0.10f, 0.35f, 0.55f)
        "Rock" -> listOf(0.50f, 0.30f, -0.15f, 0.30f, 0.45f)
        "Acoustic" -> listOf(0.30f, 0.20f, 0.30f, 0.30f, 0.20f)
        else -> listOf(0.00f, 0.00f, 0.00f, 0.00f, 0.00f) // Studio Flat
    }

    private fun defaultBassFor(name: String): Int = when (name) {
        "Bass Heavy" -> 80
        "Electronic" -> 65
        "Rock" -> 45
        "Vocal Clarity" -> 15
        "Acoustic" -> 30
        else -> 0 // Studio Flat
    }

    private fun saveSettings() {
        val p = prefs ?: return
        p.edit()
            .putBoolean("enabled", _uiState.value.isEnabled)
            .putString("preset", userPresetName)
            .putString("custom_bands", customBandGains.joinToString(","))
            .putInt("bass", _uiState.value.bassBoostStrength)
            .putInt("virt", _uiState.value.virtualizerStrength)
            .putBoolean("loudness_norm_enabled", _uiState.value.isLoudnessNormalizationEnabled)
            .putInt("loudness_gain", _uiState.value.loudnessGainMb)
            .apply()
    }

    private fun loadSavedSettings() {
        val p = prefs ?: return
        val saved = p.getString("preset", "Studio Flat") ?: "Studio Flat"
        // Older builds saved an AutoEQ name here; that profile is picked again when headphones connect.
        userPresetName = if (saved.startsWith(AUTO_EQ_PREFIX)) "Studio Flat" else saved
        customBandGains = p.getString("custom_bands", "").orEmpty()
            .split(",").mapNotNull { it.trim().toIntOrNull() }
        val defaults = EqualizerUiState()
        val stored = SavedEffects(
            isEnabled = p.getBoolean("enabled", defaults.isEnabled),
            bassBoost = p.getInt("bass", defaults.bassBoostStrength),
            virtualizer = p.getInt("virt", defaults.virtualizerStrength)
        )
        val isFromOlderBuild = !p.getBoolean(KEY_EFFECTS_OFF_BY_DEFAULT, false)
        val effects = if (isFromOlderBuild) withoutOldDefaults(stored, userPresetName) else stored
        _uiState.value = _uiState.value.copy(
            isEnabled = effects.isEnabled,
            selectedPresetName = userPresetName,
            bassBoostStrength = effects.bassBoost,
            virtualizerStrength = effects.virtualizer,
            isLoudnessNormalizationEnabled = p.getBoolean("loudness_norm_enabled", false),
            loudnessGainMb = p.getInt("loudness_gain", 200)
        )
        if (isFromOlderBuild) {
            p.edit().putBoolean(KEY_EFFECTS_OFF_BY_DEFAULT, true).apply()
            if (effects != stored) saveSettings()
        }
    }

    fun release() {
        try {
            equalizer?.release()
            bassBoost?.release()
            virtualizer?.release()
            loudnessEnhancer?.release()
        } catch (e: Exception) { e.logIgnored("AudioFxManager") }
        equalizer = null
        bassBoost = null
        virtualizer = null
        loudnessEnhancer = null
    }
}

internal data class SavedEffects(val isEnabled: Boolean, val bassBoost: Int, val virtualizer: Int)

/**
 * [saved] without the levels older builds started with (bass boost 40, virtualizer 30). Those builds
 * stored every value as soon as any sound setting changed, so a stored 40 or 30 is nearly always
 * one nobody chose. Any other level, and the bass that came with a chosen preset, stays. The master
 * switch goes off only when nothing the listener picked is left to hear.
 */
internal fun withoutOldDefaults(saved: SavedEffects, presetName: String): SavedEffects {
    val hasNoBassOfItsOwn = presetName == "Studio Flat" || presetName == "Custom"
    val bass = if (hasNoBassOfItsOwn && saved.bassBoost == 40) 0 else saved.bassBoost
    val virtualizer = if (saved.virtualizer == 30) 0 else saved.virtualizer
    val isAnythingLeft = presetName != "Studio Flat" || bass > 0 || virtualizer > 0
    return SavedEffects(saved.isEnabled && isAnythingLeft, bass, virtualizer)
}
