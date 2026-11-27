package com.offlinemusicpro.player.features.player

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.offlinemusicpro.player.data.local.SongEntity
import com.offlinemusicpro.player.data.repository.SongRepository
import com.offlinemusicpro.player.features.lyrics.LyricsRepository
import com.offlinemusicpro.player.features.lyrics.LyricsUiState
import com.offlinemusicpro.player.playback.MusicPlayerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class NowPlayingViewModel(
    val player: MusicPlayerManager,
    private val repository: SongRepository,
    private val lyricsRepository: LyricsRepository,
) : ViewModel() {

    val state = player.state
    val sleep = player.sleep

    private val currentSong = state
        .map { it.current }
        .distinctUntilChanged { a, b -> a?.id == b?.id }

    val isFavorite: StateFlow<Boolean> = currentSong
        .flatMapLatest { s -> if (s == null) flowOf(false) else repository.observeIsFavorite(s.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val lyricsRefresh = MutableStateFlow(0)
    private val _hasLink = MutableStateFlow(false)
    val hasLinkedLyrics: StateFlow<Boolean> = _hasLink

    val lyrics: StateFlow<LyricsUiState> = combine(currentSong, lyricsRefresh) { s, _ -> s }
        .flatMapLatest { s ->
            flow {
                if (s == null) {
                    emit(LyricsUiState.None)
                } else {
                    emit(LyricsUiState.Loading)
                    _hasLink.value = lyricsRepository.hasLink(s.id)
                    emit(lyricsRepository.load(s))
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LyricsUiState.None)

    fun toggleFavorite() {
        val song = state.value.current ?: return
        val now = isFavorite.value
        viewModelScope.launch { repository.setFavorite(listOf(song.id), !now) }
    }

    fun pickLyricsFile(uri: Uri) {
        val song = state.value.current ?: return
        viewModelScope.launch {
            lyricsRepository.link(song.id, uri)
            lyricsRefresh.value++
        }
    }

    fun removeLyricsLink() {
        val song = state.value.current ?: return
        viewModelScope.launch {
            lyricsRepository.unlink(song.id)
            lyricsRefresh.value++
        }
    }

    fun currentSong(): SongEntity? = state.value.current
}
