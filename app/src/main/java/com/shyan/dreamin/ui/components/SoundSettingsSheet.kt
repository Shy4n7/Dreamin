package com.shyan.dreamin.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shyan.dreamin.data.model.AutoEqCatalog
import com.shyan.dreamin.data.model.HeadphoneProfile
import com.shyan.dreamin.service.AudioFxManager
import com.shyan.dreamin.service.AutoEqManager
import com.shyan.dreamin.service.EqualizerBand
import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.LocalDreaminColors
import java.util.Locale

/**
 * Sound settings: equalizer presets and bands, bass boost, virtualizer and AutoEQ.
 * Everything here talks to AudioFxManager / AutoEqManager, which already save and restore it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundSettingsSheet(onDismiss: () -> Unit) {
    val colors = LocalDreaminColors.current
    val eq by AudioFxManager.uiState.collectAsStateWithLifecycle()
    val deviceName by AutoEqManager.connectedDeviceName.collectAsStateWithLifecycle()
    val sheetShape = DreaminShapes.sheet
    val accent = colors.primary

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceHigh.copy(alpha = 0.96f),
        contentColor = colors.onSurface,
        shape = sheetShape
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 8.dp)
                .verticalScroll(rememberScrollState())
        ) {
            // Header with the master switch
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(DreaminShapes.medium)
                        .background(accent.copy(alpha = 0.16f))
                        .border(1.dp, accent.copy(alpha = 0.35f), DreaminShapes.medium),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.GraphicEq, contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Sound", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(
                        if (eq.isEnabled) "Effects on" else "Effects off, playing the original sound",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                Switch(
                    checked = eq.isEnabled,
                    onCheckedChange = { AudioFxManager.setEnabled(it) },
                    modifier = Modifier.semantics { contentDescription = "Sound effects" },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = accent,
                        uncheckedThumbColor = colors.onSurfaceVariant,
                        uncheckedTrackColor = colors.surfaceHighest
                    )
                )
            }

            // Everything below is dimmed, but still usable, while effects are off.
            Column(Modifier.alpha(if (eq.isEnabled) 1f else 0.45f)) {
                SoundSectionTitle("PRESET")
                val presets = remember(eq.availablePresets, eq.selectedPresetName) {
                    if (eq.selectedPresetName == "Custom") eq.availablePresets + "Custom" else eq.availablePresets
                }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 8.dp)
                ) {
                    items(presets) { name ->
                        SoundPresetChip(
                            label = name,
                            selected = eq.activeAutoEqProfile == null && eq.selectedPresetName == name,
                            onClick = { if (name != "Custom") AudioFxManager.applyPreset(name) }
                        )
                    }
                }

                SoundSectionTitle("EQUALIZER")
                if (eq.bands.isEmpty()) {
                    Text(
                        "Play a song to adjust the bands.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                } else {
                    SoundCard {
                        eq.bands.sortedBy { it.index }.forEach { band -> SoundBandSlider(band) }
                    }
                }

                SoundSectionTitle("EFFECTS")
                SoundCard {
                    SoundStrengthSlider(
                        label = "Bass boost",
                        value = eq.bassBoostStrength,
                        onChange = { AudioFxManager.setBassBoost(it) }
                    )
                    Spacer(Modifier.height(6.dp))
                    SoundStrengthSlider(
                        label = "Virtualizer",
                        value = eq.virtualizerStrength,
                        onChange = { AudioFxManager.setVirtualizer(it) }
                    )
                }

                SoundSectionTitle("AUTOEQ")
                SoundAutoEqSection(active = eq.activeAutoEqProfile, deviceName = deviceName)
            }

            SoundSectionTitle("VOLUME")
            SoundCard { SoundVolumeBoost(isOn = eq.isLoudnessNormalizationEnabled, gainMb = eq.loudnessGainMb) }

            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun SoundSectionTitle(text: String) {
    val colors = LocalDreaminColors.current
    Spacer(Modifier.height(22.dp))
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = colors.onSurfaceVariant,
        letterSpacing = 1.sp
    )
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun SoundCard(content: @Composable () -> Unit) {
    val colors = LocalDreaminColors.current
    Surface(
        shape = DreaminShapes.large,
        color = colors.surfaceHighest.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) { content() }
    }
}

@Composable
private fun SoundPresetChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    val bg = if (selected) colors.primary.copy(alpha = 0.22f) else colors.surfaceHighest.copy(alpha = 0.55f)
    val border = if (selected) colors.primary.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.08f)
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, border, CircleShape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { stateDescription = if (selected) "Selected" else "Not selected" }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Icon(Icons.Outlined.Check, contentDescription = null, tint = colors.primary, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) Color.White else colors.onSurfaceVariant
        )
    }
}

@Composable
private fun SoundBandSlider(band: EqualizerBand) {
    val colors = LocalDreaminColors.current
    val freq = if (band.centerFreqHz >= 1000) {
        String.format(Locale.US, "%.1f kHz", band.centerFreqHz / 1000f).replace(".0 ", " ")
    } else {
        "${band.centerFreqHz} Hz"
    }
    val db = band.gainMillibels / 100f
    val dbText = String.format(Locale.US, "%+.1f dB", db)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            freq,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.width(56.dp)
        )
        Slider(
            value = band.gainMillibels.toFloat(),
            onValueChange = { AudioFxManager.setBandLevel(band.index, it.toInt()) },
            valueRange = band.minMillibels.toFloat()..band.maxMillibels.toFloat(),
            modifier = Modifier
                .weight(1f)
                .semantics {
                    contentDescription = "$freq band"
                    stateDescription = dbText
                },
            colors = SliderDefaults.colors(
                thumbColor = colors.primary,
                activeTrackColor = colors.primary,
                inactiveTrackColor = colors.surfaceHighest
            )
        )
        Text(
            dbText,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier.width(56.dp).padding(start = 8.dp)
        )
    }
}

@Composable
private fun SoundStrengthSlider(label: String, value: Int, onChange: (Int) -> Unit) {
    val colors = LocalDreaminColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Color.White)
        Text("$value%", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = colors.primary)
    }
    Slider(
        value = value.toFloat(),
        onValueChange = { onChange(it.toInt()) },
        valueRange = 0f..100f,
        modifier = Modifier.semantics {
            contentDescription = label
            stateDescription = "$value percent"
        },
        colors = SliderDefaults.colors(
            thumbColor = colors.primary,
            activeTrackColor = colors.primary,
            inactiveTrackColor = colors.surfaceHighest
        )
    )
}

/** Works on its own, also while the effects above are off. */
@Composable
private fun SoundVolumeBoost(isOn: Boolean, gainMb: Int) {
    val colors = LocalDreaminColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Volume boost", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text("Plays every song louder", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
        Switch(
            checked = isOn,
            onCheckedChange = { AudioFxManager.setLoudnessNormalization(it) },
            modifier = Modifier.semantics { contentDescription = "Volume boost" },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = colors.primary,
                uncheckedThumbColor = colors.onSurfaceVariant,
                uncheckedTrackColor = colors.surfaceHighest
            )
        )
    }
    if (!isOn) return
    val gain = String.format(Locale.US, "+%.1f dB", gainMb / 100f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Slider(
            value = gainMb.toFloat(),
            onValueChange = { AudioFxManager.setLoudnessGain(it.toInt()) },
            valueRange = 0f..600f,
            modifier = Modifier.weight(1f).semantics {
                contentDescription = "Volume boost"
                stateDescription = gain
            },
            colors = SliderDefaults.colors(
                thumbColor = colors.primary,
                activeTrackColor = colors.primary,
                inactiveTrackColor = colors.surfaceHighest
            )
        )
        Text(gain, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(start = 10.dp))
    }
}

@Composable
private fun SoundAutoEqSection(active: HeadphoneProfile?, deviceName: String?) {
    val colors = LocalDreaminColors.current
    val context = LocalContext.current
    val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    var hasPermission by remember {
        mutableStateOf(
            !needsPermission || ContextCompat.checkSelfPermission(
                context, Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        if (granted) AutoEqManager.detectCurrentAudioOutput(context.applicationContext)
    }
    var showPicker by remember { mutableStateOf(false) }

    SoundCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Headphones, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    active?.displayName ?: "Off",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Text(
                    when {
                        active != null -> "Tuned for your headphones"
                        !hasPermission -> "Allow nearby devices so Dreamin can spot your headphones"
                        deviceName != null -> "No profile for $deviceName yet"
                        else -> "Turns on when known headphones connect"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (!hasPermission) {
                TextButton(onClick = { launcher.launch(Manifest.permission.BLUETOOTH_CONNECT) }) {
                    Text("Allow", color = colors.primary)
                }
            }
            if (active != null) {
                TextButton(onClick = { AutoEqManager.clearProfile() }) {
                    Text("Turn off", color = colors.onSurfaceVariant)
                }
            }
            TextButton(onClick = { showPicker = !showPicker }) {
                Text(if (showPicker) "Hide list" else "Pick headphones", color = colors.primary)
            }
        }
        if (showPicker) {
            val profiles = remember { AutoEqCatalog.PROFILES.sortedBy { it.displayName } }
            profiles.forEach { profile ->
                val selected = active?.id == profile.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(DreaminShapes.medium)
                        .clickable(role = Role.RadioButton) {
                            AutoEqManager.selectProfile(profile)
                            showPicker = false
                        }
                        .semantics { stateDescription = if (selected) "Selected" else "Not selected" }
                        .padding(horizontal = 6.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        profile.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (selected) colors.primary else Color.White,
                        modifier = Modifier.weight(1f)
                    )
                    if (selected) {
                        Icon(Icons.Outlined.Check, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}
