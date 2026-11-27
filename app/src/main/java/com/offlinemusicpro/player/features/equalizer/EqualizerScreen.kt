package com.offlinemusicpro.player.features.equalizer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.offlinemusicpro.player.core.theme.AmoledColors
import com.offlinemusicpro.player.playback.AudioEffectsController
import com.offlinemusicpro.player.playback.EqPresets
import java.util.Locale

@Composable
fun EqualizerScreen(effects: AudioEffectsController, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val info by effects.info.collectAsStateWithLifecycle()
    val state by effects.state.collectAsStateWithLifecycle()
    val custom by effects.customPresets.collectAsStateWithLifecycle(initialValue = emptyList())
    var saveDialog by remember { mutableStateOf(false) }

    val chip = FilterChipDefaults.filterChipColors(
        containerColor = AmoledColors.Card,
        labelColor = AmoledColors.TextSecondary,
        selectedContainerColor = MaterialTheme.colorScheme.primary,
        selectedLabelColor = Color.White,
    )

    Column(Modifier.fillMaxSize().background(AmoledColors.Black).statusBarsPadding()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back", tint = AmoledColors.TextPrimary) }
            Text("Equalizer", style = MaterialTheme.typography.headlineMedium, color = AmoledColors.TextPrimary, modifier = Modifier.weight(1f))
            Switch(checked = state.enabled, onCheckedChange = effects::setEnabled)
        }

        if (!info.eqAvailable && !info.bassAvailable && !info.virtualizerAvailable) {
            Text(
                "Audio effects aren't available yet. Start playing a song, then come back. " +
                    "If this persists, your device doesn't expose system audio effects.",
                color = AmoledColors.TextSecondary,
                modifier = Modifier.padding(24.dp),
            )
            return@Column
        }

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Presets", color = AmoledColors.TextSecondary, style = MaterialTheme.typography.labelLarge)
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EqPresets.builtInNames.forEach { name ->
                    FilterChip(
                        selected = state.preset == name,
                        onClick = { EqPresets.builtIn(name)?.let { effects.applyPreset(name, it) } },
                        label = { Text(name) }, colors = chip, border = null, shape = RoundedCornerShape(50),
                    )
                }
                custom.forEach { p ->
                    FilterChip(
                        selected = state.preset == p.name,
                        onClick = { effects.applyPreset(p.name, EqPresets.parse(p.curve)) },
                        label = { Text(p.name) }, colors = chip, border = null, shape = RoundedCornerShape(50),
                        trailingIcon = {
                            Text("✕", modifier = Modifier.padding(start = 2.dp).clickableNoIndication { effects.deleteCustomPreset(p.name) })
                        },
                    )
                }
                if (state.preset == AudioEffectsController.CUSTOM) {
                    FilterChip(selected = true, onClick = {}, label = { Text("Custom") }, colors = chip, border = null, shape = RoundedCornerShape(50))
                }
            }
            OutlinedButton(onClick = { saveDialog = true }, enabled = info.eqAvailable) { Text("Save current as preset") }

            if (info.eqAvailable) {
                Text(
                    "${info.bandCount}-band equalizer (this device supports ${info.bandCount} bands)",
                    color = AmoledColors.TextSecondary, style = MaterialTheme.typography.labelLarge,
                )
                info.centerHz.forEachIndexed { i, hz ->
                    val level = state.levelsMb.getOrElse(i) { 0 }
                    Column {
                        Row {
                            Text(formatHz(hz), color = AmoledColors.TextPrimary, modifier = Modifier.weight(1f))
                            Text(String.format(Locale.US, "%+.1f dB", level / 100f), color = AmoledColors.TextSecondary)
                        }
                        Slider(
                            value = level.toFloat(),
                            onValueChange = { effects.setBandLevel(i, it.toInt()) },
                            valueRange = info.minMb.toFloat()..info.maxMb.toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = AmoledColors.CardHigh,
                            ),
                        )
                    }
                }
            }

            if (info.trebleAvailable) {
                EffectSlider("Treble", String.format(Locale.US, "%+.1f dB", state.trebleMb / 100f), state.trebleMb.toFloat(), -1200f..1200f) {
                    effects.setTreble(it.toInt())
                }
            }
            if (info.bassAvailable) {
                EffectSlider("Bass boost", "${state.bass / 10}%", state.bass.toFloat(), 0f..1000f) { effects.setBass(it.toInt()) }
            }
            if (info.virtualizerAvailable) {
                EffectSlider("Virtualizer", "${state.virtualizer / 10}%", state.virtualizer.toFloat(), 0f..1000f) { effects.setVirtualizer(it.toInt()) }
            }
            Text(
                "Effects are applied to the active audio session. Switch the equalizer on to hear them.",
                color = AmoledColors.TextSecondary, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(bottom = 24.dp),
            )
        }
    }

    if (saveDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { saveDialog = false },
            containerColor = AmoledColors.Card,
            title = { Text("Save preset") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Preset name") }) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank() && name !in EqPresets.builtInNames, onClick = {
                    effects.saveCurrentAsPreset(name); saveDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { saveDialog = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun EffectSlider(label: String, valueText: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Row {
            Text(label, color = AmoledColors.TextPrimary, modifier = Modifier.weight(1f))
            Text(valueText, color = AmoledColors.TextSecondary)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

private fun formatHz(hz: Int) = if (hz >= 1000) String.format(Locale.US, "%.1f kHz", hz / 1000f).replace(".0 ", " ") else "$hz Hz"

private fun Modifier.clickableNoIndication(onClick: () -> Unit): Modifier = this.then(
    Modifier.clickable(
        interactionSource = androidx.compose.foundation.interaction.MutableInteractionSource(),
        indication = null, onClick = onClick,
    )
)
