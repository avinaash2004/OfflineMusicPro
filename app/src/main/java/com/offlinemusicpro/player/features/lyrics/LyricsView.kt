package com.offlinemusicpro.player.features.lyrics

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.offlinemusicpro.player.core.theme.AmoledColors

@Composable
fun LyricsView(
    state: LyricsUiState,
    positionMs: Long,
    hasLinkedFile: Boolean,
    onSeek: (Long) -> Unit,
    onPickFile: () -> Unit,
    onRemoveLink: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        Box0(Modifier.weight(1f)) {
            when (state) {
                LyricsUiState.None, LyricsUiState.Loading -> CircularProgressIndicator(Modifier.padding(24.dp))
                LyricsUiState.NotFound -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp),
                ) {
                    Text(
                        "No lyrics found for this song.",
                        color = AmoledColors.TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        "Looked for a chosen .lrc file, a matching .lrc next to the song, and lyrics embedded in the file.",
                        color = AmoledColors.TextSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                is LyricsUiState.Found -> LyricsList(state, positionMs, onSeek)
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = onPickFile) { Text("Choose .lrc file") }
            if (hasLinkedFile) TextButton(onClick = onRemoveLink) { Text("Remove") }
        }
        if (state is LyricsUiState.Found) {
            Text(
                state.source + if (!state.lyrics.synced) " · not time-synced" else "",
                color = AmoledColors.TextSecondary,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun Box0(modifier: Modifier, content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun LyricsList(state: LyricsUiState.Found, positionMs: Long, onSeek: (Long) -> Unit) {
    val lines = state.lyrics.lines
    val synced = state.lyrics.synced
    val current = if (synced) lines.indexOfLast { it.timeMs <= positionMs } else -1
    val listState = rememberLazyListState()

    LaunchedEffect(current) {
        if (current >= 0) listState.animateScrollToItem((current - 2).coerceAtLeast(0))
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 48.dp, horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        itemsIndexed(lines) { i, line ->
            val active = i == current
            val color by animateColorAsState(
                when {
                    !synced -> AmoledColors.TextPrimary
                    active -> MaterialTheme.colorScheme.primary
                    else -> AmoledColors.TextSecondary.copy(alpha = 0.7f)
                },
                label = "lyricColor",
            )
            Text(
                line.text.ifBlank { "♪" },
                color = color,
                fontSize = if (active) 24.sp else 19.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = synced) { onSeek(line.timeMs.coerceAtLeast(0L)) },
            )
        }
    }
}
