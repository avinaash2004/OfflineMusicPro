package com.offlinemusicpro.player.features.duplicates

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.offlinemusicpro.player.core.common.Artwork
import com.offlinemusicpro.player.core.common.LocalAppContainer
import com.offlinemusicpro.player.core.theme.AmoledColors
import com.offlinemusicpro.player.core.utils.formatDuration
import com.offlinemusicpro.player.data.local.SongEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Songs are treated as duplicates when title and artist match (case-insensitive)
 * and their durations are within 2 seconds. This is a report only; the app never deletes files.
 */
fun findDuplicates(songs: List<SongEntity>): List<List<SongEntity>> =
    songs.groupBy { "${it.title.trim().lowercase()}|${it.artist.trim().lowercase()}" }
        .values
        .flatMap { group ->
            if (group.size < 2) return@flatMap emptyList<List<SongEntity>>()
            val sorted = group.sortedBy { it.durationMs }
            val clusters = ArrayList<MutableList<SongEntity>>()
            for (s in sorted) {
                val last = clusters.lastOrNull()
                if (last != null && s.durationMs - last.last().durationMs <= 2_000) last += s else clusters += mutableListOf(s)
            }
            clusters.filter { it.size > 1 }
        }
        .sortedBy { it.first().title.lowercase() }

@Composable
fun DuplicatesScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val repo = LocalAppContainer.current.songRepository
    var groups by remember { mutableStateOf<List<List<SongEntity>>?>(null) }
    LaunchedEffect(Unit) { groups = withContext(Dispatchers.Default) { findDuplicates(repo.allSongs()) } }

    Column(Modifier.fillMaxSize().background(AmoledColors.Black).statusBarsPadding()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back", tint = AmoledColors.TextPrimary) }
            Text("Duplicate songs", style = MaterialTheme.typography.headlineMedium, color = AmoledColors.TextPrimary)
        }
        val g = groups
        when {
            g == null -> Text("Looking for duplicates…", color = AmoledColors.TextSecondary, modifier = Modifier.padding(20.dp))
            g.isEmpty() -> Text("No duplicates found.", color = AmoledColors.TextSecondary, modifier = Modifier.padding(20.dp))
            else -> LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { Text("${g.size} groups found. Review the files and delete extras with your file manager.", color = AmoledColors.TextSecondary) }
                items(g) { group ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AmoledColors.Card).padding(12.dp)) {
                        Text(group.first().title, color = AmoledColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
                        Text(group.first().artist, color = AmoledColors.TextSecondary)
                        group.forEach { s ->
                            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Artwork(s.contentUri, size = 40.dp, cornerRadius = 8.dp)
                                Column(Modifier.padding(start = 10.dp)) {
                                    Text(s.folder + s.displayName, color = AmoledColors.TextPrimary, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                    Text("${formatDuration(s.durationMs)} · ${"%.1f".format(s.sizeBytes / 1_048_576.0)} MB", color = AmoledColors.TextSecondary, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
