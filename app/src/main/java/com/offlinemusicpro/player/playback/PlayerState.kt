package com.offlinemusicpro.player.playback

import androidx.media3.common.Player
import com.offlinemusicpro.player.data.local.SongEntity

data class PlayerUiState(
    val queue: List<SongEntity> = emptyList(),
    val index: Int = -1,
    /** True when playback is running or about to run (buffering counts). */
    val isPlaying: Boolean = false,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val speed: Float = 1f,
    val durationMs: Long = 0L,
    val audioSessionId: Int = 0,
) {
    val current: SongEntity? get() = queue.getOrNull(index)
}

data class SleepState(
    val remainingMs: Long = 0L,
    val endOfSong: Boolean = false,
) {
    val active: Boolean get() = remainingMs > 0L || endOfSong
}
