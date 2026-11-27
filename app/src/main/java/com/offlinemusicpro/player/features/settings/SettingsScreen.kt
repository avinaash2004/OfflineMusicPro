package com.offlinemusicpro.player.features.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.offlinemusicpro.player.core.common.LocalAppContainer
import com.offlinemusicpro.player.core.theme.AmoledColors
import com.offlinemusicpro.player.data.settings.AppSettings
import kotlinx.coroutines.launch

private val ACCENTS = listOf(
    "Purple" to 0xFFA855F7, "Pink" to 0xFFEC4899, "Blue" to 0xFF3B82F6,
    "Cyan" to 0xFF06B6D4, "Green" to 0xFF22C55E, "Orange" to 0xFFF97316, "Red" to 0xFFEF4444,
)

@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenDuplicates: () -> Unit) {
    BackHandler(onBack = onBack)
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val folders by container.songRepository.folders.collectAsStateWithLifecycle(initialValue = emptyList())
    var status by remember { mutableStateOf<String?>(null) }
    var foldersDialog by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { status = container.backupManager.export(uri).message }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { status = container.backupManager.import(uri).message }
    }

    Column(Modifier.fillMaxSize().background(AmoledColors.Black).statusBarsPadding()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back", tint = AmoledColors.TextPrimary) }
            Text("Settings", style = MaterialTheme.typography.headlineMedium, color = AmoledColors.TextPrimary)
        }
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Section("Theme")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ACCENTS.forEach { (name, argb) ->
                    val selected = settings.accentArgb == argb.toInt()
                    Box(
                        Modifier.size(38.dp).clip(CircleShape).background(Color(argb))
                            .then(if (selected) Modifier.border(3.dp, Color.White, CircleShape) else Modifier)
                            .clickable { scope.launch { container.settings.setAccent(argb.toInt()) } },
                    )
                }
            }

            Section("Playback")
            Column {
                Row(Modifier.fillMaxWidth()) {
                    Text("Crossfade", color = AmoledColors.TextPrimary, modifier = Modifier.weight(1f))
                    Text(if (settings.crossfadeMs == 0) "Off" else "${settings.crossfadeMs / 1000} s", color = AmoledColors.TextSecondary)
                }
                Slider(
                    value = (settings.crossfadeMs / 1000).toFloat(),
                    onValueChange = { scope.launch { container.settings.setCrossfade(it.toInt() * 1000) } },
                    valueRange = 0f..12f, steps = 11,
                )
                Text("Fades out the end of a song and fades in the next one. Gapless playback is always on.", color = AmoledColors.TextSecondary, style = MaterialTheme.typography.bodyMedium)
            }
            SwitchRow("Shake to change song", "Shake the phone while playing to skip to the next track.", settings.shakeToChange) {
                scope.launch { container.settings.setShake(it) }
            }

            Section("Library")
            OutlinedButton(onClick = { foldersDialog = true }) {
                Text("Excluded folders (${settings.excludedFolders.size})")
            }
            OutlinedButton(onClick = onOpenDuplicates) { Text("Find duplicate songs") }
            OutlinedButton(onClick = { confirmClear = true }) { Text("Clear play history") }

            Section("Backup & restore")
            Text("Favorites, playlists, history, equalizer presets and settings are saved to a JSON file you choose.", color = AmoledColors.TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { exporter.launch("offline-music-pro-backup.json") }) { Text("Back up…") }
                OutlinedButton(onClick = { importer.launch(arrayOf("application/json", "text/plain", "*/*")) }) { Text("Restore…") }
            }
            status?.let { Text(it, color = MaterialTheme.colorScheme.secondary) }

            Section("About")
            Text(
                "Offline Music Pro never uses the internet: the app has no network permission, no ads, no analytics and no accounts.",
                color = AmoledColors.TextSecondary,
            )
            Box(Modifier.size(24.dp))
        }
    }

    if (foldersDialog) {
        var chosen by remember(settings.excludedFolders) { mutableStateOf(settings.excludedFolders) }
        // Also list folders that are already excluded (their songs are no longer in the library).
        val all = (folders + settings.excludedFolders).distinct().sortedBy { it.lowercase() }
        AlertDialog(
            onDismissRequest = { foldersDialog = false },
            containerColor = AmoledColors.Card,
            title = { Text("Excluded folders") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (all.isEmpty()) Text("No folders yet.", color = AmoledColors.TextSecondary)
                    all.forEach { f ->
                        Row(
                            Modifier.fillMaxWidth().clickable { chosen = if (f in chosen) chosen - f else chosen + f },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = f in chosen, onCheckedChange = { chosen = if (it) chosen + f else chosen - f })
                            Text(f.ifBlank { "(root)" }, color = AmoledColors.TextPrimary)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    foldersDialog = false
                    scope.launch {
                        container.settings.setExcludedFolders(chosen)
                        container.songRepository.refresh()
                    }
                }) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = { foldersDialog = false }) { Text("Cancel") } },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = AmoledColors.Card,
            title = { Text("Clear play history?") },
            text = { Text("This empties the Recently played list.") },
            confirmButton = { TextButton(onClick = { confirmClear = false; scope.launch { container.songRepository.clearHistory() } }) { Text("Clear") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Section(title: String) {
    Text(title, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = AmoledColors.TextPrimary)
            Text(subtitle, color = AmoledColors.TextSecondary, style = MaterialTheme.typography.bodyMedium)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
