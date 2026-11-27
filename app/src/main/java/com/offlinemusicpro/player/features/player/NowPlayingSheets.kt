package com.offlinemusicpro.player.features.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.offlinemusicpro.player.core.common.Artwork
import com.offlinemusicpro.player.core.theme.AmoledColors
import com.offlinemusicpro.player.core.utils.formatDuration
import com.offlinemusicpro.player.playback.PlayerUiState
import com.offlinemusicpro.player.playback.SleepState
import java.util.Locale

@Composable
fun QueueSheet(
    state: PlayerUiState,
    onDismiss: () -> Unit,
    onPlayIndex: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AmoledColors.Surface,
    ) {
        Text(
            "Queue · ${state.queue.size} songs",
            style = MaterialTheme.typography.titleLarge,
            color = AmoledColors.TextPrimary,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        val listState = rememberLazyListState(initialFirstVisibleItemIndex = (state.index - 2).coerceAtLeast(0))
        LazyColumn(state = listState, modifier = Modifier.navigationBarsPadding()) {
            itemsIndexed(state.queue, key = { i, s -> "$i-${s.id}" }) { i, song ->
                val current = i == state.index
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onPlayIndex(i) }
                        .background(if (current) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Artwork(song.contentUri, size = 42.dp, cornerRadius = 10.dp)
                    Column(Modifier.weight(1f)) {
                        Text(
                            song.title,
                            color = if (current) MaterialTheme.colorScheme.primary else AmoledColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            song.artist,
                            color = AmoledColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    IconButton(onClick = { onMove(i, i - 1) }, enabled = i > 0, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.KeyboardArrowUp, "Move up", tint = AmoledColors.TextSecondary)
                    }
                    IconButton(
                        onClick = { onMove(i, i + 1) },
                        enabled = i < state.queue.lastIndex,
                        modifier = Modifier.size(34.dp),
                    ) { Icon(Icons.Rounded.KeyboardArrowDown, "Move down", tint = AmoledColors.TextSecondary) }
                    IconButton(onClick = { onRemove(i) }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Close, "Remove from queue", tint = AmoledColors.TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
fun SleepTimerSheet(
    sleep: SleepState,
    onDismiss: () -> Unit,
    onStart: (Long) -> Unit,
    onEndOfSong: () -> Unit,
    onCancel: () -> Unit,
) {
    var custom by remember { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AmoledColors.Surface,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Sleep timer", style = MaterialTheme.typography.titleLarge, color = AmoledColors.TextPrimary)
            if (sleep.active) {
                Text(
                    if (sleep.endOfSong) "Stopping after the current song"
                    else "Stopping in ${formatDuration(sleep.remainingMs)}",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Text("Volume fades out gently before playback stops.", color = AmoledColors.TextSecondary)

            val presets = listOf(5, 10, 15, 30, 45, 60)
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                presets.forEach { m ->
                    FilterChip(
                        selected = false,
                        onClick = { onStart(m * 60_000L); onDismiss() },
                        label = { Text("$m min") },
                        colors = FilterChipDefaults.filterChipColors(containerColor = AmoledColors.Card),
                        border = null,
                        shape = RoundedCornerShape(50),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = custom,
                    onValueChange = { v -> custom = v.filter { it.isDigit() }.take(4) },
                    label = { Text("Custom (minutes)") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        custom.toLongOrNull()?.takeIf { it > 0 }?.let { onStart(it * 60_000L); onDismiss() }
                    },
                    enabled = (custom.toLongOrNull() ?: 0L) > 0L,
                ) { Text("Start") }
            }
            OutlinedButton(onClick = { onEndOfSong(); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                Text("Stop after current song")
            }
            if (sleep.active) {
                TextButton(onClick = { onCancel(); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel timer")
                }
            }
        }
    }
}

@Composable
fun SpeedSheet(speed: Float, onDismiss: () -> Unit, onChange: (Float) -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AmoledColors.Surface,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Playback speed", style = MaterialTheme.typography.titleLarge, color = AmoledColors.TextPrimary)
            Text(
                String.format(Locale.US, "%.2fx", speed),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Slider(
                value = speed,
                onValueChange = { onChange((Math.round(it * 20) / 20f)) },
                valueRange = 0.5f..2f,
            )
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { s ->
                    FilterChip(
                        selected = kotlin.math.abs(speed - s) < 0.01f,
                        onClick = { onChange(s) },
                        label = { Text(if (s == 1f) "Normal" else "${s}x") },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = AmoledColors.Card,
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = Color.White,
                        ),
                        border = null,
                        shape = RoundedCornerShape(50),
                    )
                }
            }
        }
    }
}
