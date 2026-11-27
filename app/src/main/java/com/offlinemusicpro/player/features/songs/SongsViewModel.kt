package com.offlinemusicpro.player.features.songs

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.offlinemusicpro.player.data.local.SongRow
import com.offlinemusicpro.player.data.repository.SongRepository
import com.offlinemusicpro.player.playback.MusicPlayerManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SortKey(val label: String) {
    TITLE("Title"),
    ARTIST("Artist"),
    DURATION("Duration"),
    DATE_ADDED("Date added"),
}

enum class SongFilter(val label: String) {
    ALL("All"),
    FAVORITES("Favorites"),
    RECENTLY_ADDED("Recently added"),
    RECENTLY_PLAYED("Recently played"),
}

private data class Controls(
    val playlistId: Long? = null,
    val query: String = "",
    val sortKey: SortKey = SortKey.TITLE,
    val ascending: Boolean = true,
    val filter: SongFilter = SongFilter.ALL,
)

data class SongsUiState(
    val playlistId: Long? = null,
    val songs: List<SongRow> = emptyList(),
    val totalCount: Int = 0,
    val query: String = "",
    val sortKey: SortKey = SortKey.TITLE,
    val ascending: Boolean = true,
    val filter: SongFilter = SongFilter.ALL,
    val selectedIds: Set<Long> = emptySet(),
    val isScanning: Boolean = false,
) {
    val selectionMode: Boolean get() = selectedIds.isNotEmpty()
}

class SongsViewModel(
    private val repository: SongRepository,
    private val playback: MusicPlayerManager,
) : ViewModel() {

    private val controls = MutableStateFlow(Controls())
    private val selected = MutableStateFlow<Set<Long>>(emptySet())
    private val scanning = MutableStateFlow(false)

    val player = playback.state
    val playlists = repository.playlists
    val events = playback.events

    private val playlistMembers: kotlinx.coroutines.flow.Flow<Set<Long>> =
        controls.map { it.playlistId }.distinctUntilChanged().flatMapLatest { id ->
            if (id == null) flowOf(emptySet()) else repository.playlistSongIds(id).map { it.toSet() }
        }

    val uiState: StateFlow<SongsUiState> =
        combine(repository.songs, controls, selected, scanning, playlistMembers) { all, c, sel, scan, members ->
            val visible = all.applyControls(c, members)
            val validSelection = if (sel.isEmpty()) sel else {
                val ids = all.mapTo(HashSet(all.size * 2)) { it.song.id }
                sel.filterTo(HashSet()) { it in ids }
            }
            SongsUiState(
                playlistId = c.playlistId,
                songs = visible,
                totalCount = all.size,
                query = c.query,
                sortKey = c.sortKey,
                ascending = c.ascending,
                filter = c.filter,
                selectedIds = validSelection,
                isScanning = scan,
            )
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SongsUiState())

    private var started = false
    private var scanJob: Job? = null

    /** Call once storage permission is granted. Safe to call repeatedly. */
    @OptIn(FlowPreview::class)
    fun onPermissionGranted() {
        if (started) return
        started = true
        refresh()
        viewModelScope.launch {
            // Rescan only when the OS reports a change, debounced to avoid bursts.
            repository.mediaChanges().debounce(1_500).collect { refresh() }
        }
    }

    fun refresh() {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            scanning.value = true
            try {
                repository.refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Library scan failed", e)
            } finally {
                scanning.value = false
            }
        }
    }

    // ---- search / sort / filter -------------------------------------------------

    fun onQueryChange(q: String) = controls.update { it.copy(query = q) }

    fun onFilterChange(f: SongFilter) = controls.update { it.copy(filter = f, playlistId = null) }

    fun onPlaylistChange(id: Long) = controls.update { it.copy(playlistId = if (it.playlistId == id) null else id) }

    fun deletePlaylist(id: Long) {
        viewModelScope.launch { repository.deletePlaylist(id) }
        controls.update { if (it.playlistId == id) it.copy(playlistId = null) else it }
    }

    fun removeFromCurrentPlaylist(ids: Collection<Long>) {
        val pid = controls.value.playlistId ?: return
        viewModelScope.launch { repository.removeFromPlaylist(pid, ids) }
        clearSelection()
    }

    fun onSortSelected(key: SortKey) = controls.update {
        if (it.sortKey == key) it.copy(ascending = !it.ascending)
        else it.copy(sortKey = key, ascending = key != SortKey.DATE_ADDED)
    }

    // ---- selection ----------------------------------------------------------------

    fun toggleSelection(id: Long) = selected.update { if (id in it) it - id else it + id }

    fun clearSelection() { selected.value = emptySet() }

    fun selectAllVisible() { selected.value = uiState.value.songs.mapTo(HashSet()) { it.song.id } }

    fun favoriteSelected(favorite: Boolean) {
        val ids = selected.value.toList()
        viewModelScope.launch { repository.setFavorite(ids, favorite) }
        clearSelection()
    }

    fun playSelected() {
        val chosen = uiState.value.songs.filter { it.song.id in selected.value }
        if (chosen.isNotEmpty()) startPlayback(chosen, 0)
        clearSelection()
    }

    // ---- per-song actions -----------------------------------------------------------

    fun onSongClick(row: SongRow) {
        if (selected.value.isNotEmpty()) {
            toggleSelection(row.song.id)
            return
        }
        val list = uiState.value.songs
        val index = list.indexOfFirst { it.song.id == row.song.id }
        if (index >= 0) startPlayback(list, index)
    }

    fun onSongLongClick(row: SongRow) = toggleSelection(row.song.id)

    fun toggleFavorite(row: SongRow) {
        viewModelScope.launch { repository.setFavorite(listOf(row.song.id), !row.isFavorite) }
    }

    // ---- player controls (bound to the mini-player) -----------------------------------

    fun togglePlay() = playback.toggle()
    fun next() = playback.next()

    private fun startPlayback(list: List<SongRow>, index: Int) {
        playback.playQueue(list.map { it.song }, index)
    }

    // ---- queue / playlist actions ------------------------------------------------------------

    fun playNext(row: SongRow) = playback.playNext(row.song)

    fun addToQueue(row: SongRow) = playback.addToQueue(listOf(row.song))

    fun addSelectedToQueue() {
        val chosen = uiState.value.songs.filter { it.song.id in selected.value }.map { it.song }
        playback.addToQueue(chosen)
        clearSelection()
    }

    fun addToPlaylist(playlistId: Long, ids: Collection<Long>) {
        viewModelScope.launch { repository.addToPlaylist(playlistId, ids) }
    }

    fun createPlaylistWith(name: String, ids: Collection<Long>) {
        if (name.isBlank()) return
        viewModelScope.launch { repository.createPlaylist(name, ids.toList()) }
    }

    fun selectedIds(): List<Long> = selected.value.toList()

    /** Restores the last queue/position so the mini-player is there on launch. */
    fun restoreSession() {
        viewModelScope.launch { playback.restoreLastSession() }
    }

    private companion object {
        const val TAG = "SongsViewModel"
    }
}

private fun List<SongRow>.applyControls(c: Controls, members: Set<Long>): List<SongRow> {
    var list = this
    if (c.playlistId != null) list = list.filter { it.song.id in members }
    if (c.filter == SongFilter.FAVORITES) list = list.filter { it.isFavorite }
    if (c.query.isNotBlank()) {
        val q = c.query.trim().lowercase()
        list = list.filter {
            it.song.title.lowercase().contains(q) ||
                it.song.artist.lowercase().contains(q) ||
                it.song.album.lowercase().contains(q)
        }
    }
    if (c.playlistId != null) return list.sortedWith(c.comparator())
    return when (c.filter) {
        SongFilter.RECENTLY_ADDED -> list.sortedByDescending { it.song.dateAdded }.take(RECENT_LIMIT)
        SongFilter.RECENTLY_PLAYED -> list
            .filter { it.lastPlayedAt != null }
            .sortedByDescending { it.lastPlayedAt }
            .take(RECENT_LIMIT)
        else -> list.sortedWith(c.comparator())
    }
}

private const val RECENT_LIMIT = 100

private fun Controls.comparator(): Comparator<SongRow> {
    val ci = String.CASE_INSENSITIVE_ORDER
    val base: Comparator<SongRow> = when (sortKey) {
        SortKey.TITLE -> compareBy<SongRow, String>(ci) { it.song.title }
        SortKey.ARTIST -> compareBy<SongRow, String>(ci) { it.song.artist }
            .thenBy<SongRow, String>(ci) { it.song.title }
        SortKey.DURATION -> compareBy<SongRow> { it.song.durationMs }
        SortKey.DATE_ADDED -> compareBy<SongRow> { it.song.dateAdded }
    }
    return if (ascending) base else base.reversed()
}
