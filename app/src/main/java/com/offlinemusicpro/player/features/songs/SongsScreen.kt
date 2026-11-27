package com.offlinemusicpro.player.features.songs

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import com.offlinemusicpro.player.data.local.PlaylistWithCount
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.offlinemusicpro.player.core.theme.AmoledColors

/**
 * The app's only top-level screen. The bottom bar has exactly one tab: SONGS.
 * Everything else (player, equalizer, settings, ...) is reached from here
 * through the player screen, context menus or the settings screen.
 */
@Composable
fun SongsScreen(
    viewModel: SongsViewModel,
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenTrimmer: (String?) -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenDuplicates: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle(initialValue = emptyList())
    val listState = rememberLazyListState()
    val snackbar = remember { SnackbarHostState() }
    var playlistTarget by remember { mutableStateOf<List<Long>?>(null) }

    LaunchedEffect(Unit) { viewModel.events.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(hasPermission) { if (hasPermission) viewModel.restoreSession() }

    playlistTarget?.let { ids ->
        AddToPlaylistDialog(
            playlists = playlists,
            onDismiss = { playlistTarget = null },
            onChoose = { viewModel.addToPlaylist(it, ids); playlistTarget = null },
            onCreate = { name -> viewModel.createPlaylistWith(name, ids); playlistTarget = null },
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(AmoledColors.Black)
            .statusBarsPadding()
    ) {
        AnimatedContent(
            targetState = state.selectionMode,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "header",
        ) { selecting ->
            if (selecting) {
                SelectionHeader(
                    count = state.selectedIds.size,
                    onClose = viewModel::clearSelection,
                    onSelectAll = viewModel::selectAllVisible,
                    onPlay = viewModel::playSelected,
                    onFavorite = { viewModel.favoriteSelected(true) },
                    onUnfavorite = { viewModel.favoriteSelected(false) },
                    onQueue = viewModel::addSelectedToQueue,
                    onPlaylist = { playlistTarget = viewModel.selectedIds() },
                    onRemoveFromPlaylist = if (state.playlistId != null) {
                        { viewModel.removeFromCurrentPlaylist(viewModel.selectedIds()) }
                    } else null,
                )
            } else {
                BrowseHeader(
                    state = state,
                    viewModel = viewModel,
                    onOpenSettings = onOpenAppSettings,
                    onOpenEqualizer = onOpenEqualizer,
                    onOpenTrimmer = { onOpenTrimmer(null) },
                    onOpenDuplicates = onOpenDuplicates,
                    onRefresh = viewModel::refresh,
                )
            }
        }

        FilterRow(
            selected = state.filter,
            playlists = playlists,
            selectedPlaylist = state.playlistId,
            onSelect = viewModel::onFilterChange,
            onPlaylist = viewModel::onPlaylistChange,
            onDeletePlaylist = viewModel::deletePlaylist,
        )

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                !hasPermission -> PermissionPrompt(onRequestPermission, onOpenSettings)
                state.totalCount == 0 && state.isScanning -> CenterMessage(loading = true, text = "Scanning your music…")
                state.totalCount == 0 -> CenterMessage(
                    text = "No songs found on this device.\nAdd music files and they will appear here automatically.",
                )
                state.songs.isEmpty() -> CenterMessage(text = emptyFilterMessage(state))
                else -> LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(top = 4.dp, bottom = 8.dp),
                ) {
                    items(state.songs, key = { it.song.id }, contentType = { "song" }) { row ->
                        SongItem(
                            row = row,
                            isCurrent = player.current?.id == row.song.id,
                            selected = row.song.id in state.selectedIds,
                            onClick = { viewModel.onSongClick(row) },
                            onLongClick = { viewModel.onSongLongClick(row) },
                            onToggleFavorite = { viewModel.toggleFavorite(row) },
                            onPlay = { viewModel.onSongClick(row) },
                            onSelect = { viewModel.onSongLongClick(row) },
                            onPlayNext = { viewModel.playNext(row) },
                            onAddToQueue = { viewModel.addToQueue(row) },
                            onAddToPlaylist = { playlistTarget = listOf(row.song.id) },
                            onTrim = { onOpenTrimmer(row.song.contentUri) },
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = player.current != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            player.current?.let { song ->
                MiniPlayer(
                    song = song,
                    isPlaying = player.isPlaying,
                    onTogglePlay = viewModel::togglePlay,
                    onNext = viewModel::next,
                    onOpen = onOpenPlayer,
                )
            }
        }

        SnackbarHost(snackbar)
        SongsNavigationBar()
    }
}

@Composable
private fun BrowseHeader(
    state: SongsUiState,
    viewModel: SongsViewModel,
    onOpenSettings: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenTrimmer: () -> Unit,
    onOpenDuplicates: () -> Unit,
    onRefresh: () -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Songs", style = MaterialTheme.typography.headlineLarge, color = AmoledColors.TextPrimary)
                Text(
                    "${state.totalCount} tracks",
                    style = MaterialTheme.typography.labelMedium,
                    color = AmoledColors.TextSecondary,
                )
            }
            if (state.isScanning && state.totalCount > 0) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            }
            SortMenu(state = state, onSelect = viewModel::onSortSelected)
            OverflowMenu(onOpenSettings, onOpenEqualizer, onOpenTrimmer, onOpenDuplicates, onRefresh)
        }
        Box(Modifier.size(8.dp))
        TextField(
            value = state.query,
            onValueChange = viewModel::onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("Search title, artist or album", color = AmoledColors.TextSecondary) },
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = AmoledColors.TextSecondary) },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = { viewModel.onQueryChange("") }) {
                        Icon(Icons.Rounded.Clear, "Clear search", tint = AmoledColors.TextSecondary)
                    }
                }
            },
            shape = RoundedCornerShape(18.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = AmoledColors.Card,
                unfocusedContainerColor = AmoledColors.Card,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = MaterialTheme.colorScheme.primary,
            ),
        )
    }
}

@Composable
private fun SortMenu(state: SongsUiState, onSelect: (SortKey) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Rounded.Sort, "Sort", tint = AmoledColors.TextPrimary)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SortKey.entries.forEach { key ->
                val active = key == state.sortKey && state.filter != SongFilter.RECENTLY_ADDED &&
                    state.filter != SongFilter.RECENTLY_PLAYED
                DropdownMenuItem(
                    text = { Text(key.label) },
                    trailingIcon = {
                        if (active) {
                            Icon(
                                if (state.ascending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                    onClick = { onSelect(key); open = false },
                )
            }
        }
    }
}

@Composable
private fun SelectionHeader(
    count: Int,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onPlay: () -> Unit,
    onFavorite: () -> Unit,
    onUnfavorite: () -> Unit,
    onQueue: () -> Unit,
    onPlaylist: () -> Unit,
    onRemoveFromPlaylist: (() -> Unit)?,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Cancel selection", tint = AmoledColors.TextPrimary) }
        Text(
            "$count selected",
            style = MaterialTheme.typography.titleLarge,
            color = AmoledColors.TextPrimary,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onSelectAll) { Icon(Icons.Rounded.SelectAll, "Select all", tint = AmoledColors.TextPrimary) }
        IconButton(onClick = onPlay) { Icon(Icons.Rounded.PlayArrow, "Play selected", tint = AmoledColors.TextPrimary) }
        var more by remember { mutableStateOf(false) }
        IconButton(onClick = onFavorite) { Icon(Icons.Rounded.Favorite, "Add to favorites", tint = MaterialTheme.colorScheme.primary) }
        Box {
            IconButton(onClick = { more = true }) { Icon(Icons.Rounded.MoreVert, "More", tint = AmoledColors.TextPrimary) }
            DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                DropdownMenuItem(text = { Text("Add to queue") }, onClick = { more = false; onQueue() })
                DropdownMenuItem(text = { Text("Add to playlist") }, onClick = { more = false; onPlaylist() })
                DropdownMenuItem(text = { Text("Remove from favorites") }, onClick = { more = false; onUnfavorite() })
                if (onRemoveFromPlaylist != null) {
                    DropdownMenuItem(text = { Text("Remove from this playlist") }, onClick = { more = false; onRemoveFromPlaylist() })
                }
            }
        }
    }
}

@Composable
private fun FilterRow(
    selected: SongFilter,
    playlists: List<PlaylistWithCount>,
    selectedPlaylist: Long?,
    onSelect: (SongFilter) -> Unit,
    onPlaylist: (Long) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
) {
    val chipColors = FilterChipDefaults.filterChipColors(
        containerColor = AmoledColors.Card,
        labelColor = AmoledColors.TextSecondary,
        selectedContainerColor = MaterialTheme.colorScheme.primary,
        selectedLabelColor = Color.White,
    )
    androidx.compose.foundation.lazy.LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(SongFilter.entries.toList()) { filter ->
            FilterChip(
                selected = selectedPlaylist == null && filter == selected,
                onClick = { onSelect(filter) },
                label = { Text(filter.label) },
                shape = RoundedCornerShape(50),
                colors = chipColors,
                border = null,
            )
        }
        items(playlists, key = { "pl-${it.id}" }) { pl ->
            var menu by remember { mutableStateOf(false) }
            Box {
                FilterChip(
                    selected = selectedPlaylist == pl.id,
                    onClick = { onPlaylist(pl.id) },
                    label = { Text("${pl.name} · ${pl.songCount}") },
                    leadingIcon = { Icon(Icons.Rounded.QueueMusic, null, Modifier.size(16.dp)) },
                    trailingIcon = {
                        Icon(
                            Icons.Rounded.MoreVert, "Playlist options",
                            Modifier.size(16.dp).clickable { menu = true },
                        )
                    },
                    shape = RoundedCornerShape(50),
                    colors = chipColors,
                    border = null,
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Delete playlist") }, onClick = { menu = false; onDeletePlaylist(pl.id) })
                }
            }
        }
    }
}

@Composable
private fun OverflowMenu(
    onSettings: () -> Unit,
    onEqualizer: () -> Unit,
    onTrimmer: () -> Unit,
    onDuplicates: () -> Unit,
    onRefresh: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Rounded.MoreVert, "Menu", tint = AmoledColors.TextPrimary) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Equalizer") }, leadingIcon = { Icon(Icons.Rounded.Tune, null) }, onClick = { open = false; onEqualizer() })
            DropdownMenuItem(text = { Text("Audio trimmer") }, leadingIcon = { Icon(Icons.Rounded.ContentCut, null) }, onClick = { open = false; onTrimmer() })
            DropdownMenuItem(text = { Text("Find duplicates") }, leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) }, onClick = { open = false; onDuplicates() })
            DropdownMenuItem(text = { Text("Rescan library") }, leadingIcon = { Icon(Icons.Rounded.Refresh, null) }, onClick = { open = false; onRefresh() })
            DropdownMenuItem(text = { Text("Settings") }, leadingIcon = { Icon(Icons.Rounded.Settings, null) }, onClick = { open = false; onSettings() })
        }
    }
}

@Composable
private fun AddToPlaylistDialog(
    playlists: List<PlaylistWithCount>,
    onDismiss: () -> Unit,
    onChoose: (Long) -> Unit,
    onCreate: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AmoledColors.Card,
        title = { Text("Add to playlist") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                playlists.forEach { pl ->
                    TextButton(onClick = { onChoose(pl.id) }, modifier = Modifier.fillMaxWidth()) {
                        Text("${pl.name} (${pl.songCount})", modifier = Modifier.fillMaxWidth())
                    }
                }
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, singleLine = true,
                    label = { Text("New playlist name") }, modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(name) }, enabled = name.isNotBlank()) { Text("Create & add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SongsNavigationBar() {
    NavigationBar(containerColor = AmoledColors.Surface) {
        NavigationBarItem(
            selected = true,
            onClick = { /* Songs is the only destination. */ },
            icon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = null) },
            label = { Text("SONGS") },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = Color.White,
                selectedTextColor = MaterialTheme.colorScheme.primary,
                indicatorColor = MaterialTheme.colorScheme.primary,
            ),
        )
    }
}

@Composable
private fun PermissionPrompt(onRequest: () -> Unit, onOpenSettings: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Rounded.LibraryMusic, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
        Box(Modifier.size(16.dp))
        Text("Allow access to your music", style = MaterialTheme.typography.titleLarge, color = AmoledColors.TextPrimary)
        Box(Modifier.size(8.dp))
        Text(
            "Offline Music Pro plays files stored on this device. Nothing ever leaves your phone.",
            style = MaterialTheme.typography.bodyMedium,
            color = AmoledColors.TextSecondary,
            textAlign = TextAlign.Center,
        )
        Box(Modifier.size(20.dp))
        Button(onClick = onRequest) { Text("Grant access") }
        Box(Modifier.size(8.dp))
        OutlinedButton(onClick = onOpenSettings) { Text("Open app settings") }
    }
}

@Composable
private fun CenterMessage(text: String, loading: Boolean = false) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (loading) {
            CircularProgressIndicator()
            Box(Modifier.size(16.dp))
        }
        Text(text, style = MaterialTheme.typography.bodyLarge, color = AmoledColors.TextSecondary, textAlign = TextAlign.Center)
    }
}

private fun emptyFilterMessage(state: SongsUiState): String = when {
    state.query.isNotBlank() -> "No songs match \"${state.query.trim()}\"."
    state.filter == SongFilter.FAVORITES -> "No favorites yet.\nLong-press a song or use its ⋮ menu to add one."
    state.filter == SongFilter.RECENTLY_PLAYED -> "Nothing played yet."
    else -> "No songs to show."
}
