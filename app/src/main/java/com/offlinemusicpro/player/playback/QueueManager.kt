package com.offlinemusicpro.player.playback

import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import com.offlinemusicpro.player.data.local.SongEntity

/** Queue mutations on the live ExoPlayer playlist. */
class QueueManager(
    private val player: ExoPlayer,
    private val toItem: (SongEntity) -> MediaItem,
) {
    fun playNext(song: SongEntity) {
        val at = (player.currentMediaItemIndex + 1).coerceIn(0, player.mediaItemCount)
        player.addMediaItem(at, toItem(song))
    }

    fun add(song: SongEntity) {
        player.addMediaItem(toItem(song))
    }

    fun addAll(songs: List<SongEntity>) {
        player.addMediaItems(songs.map(toItem))
    }

    fun remove(index: Int) {
        if (index in 0 until player.mediaItemCount) player.removeMediaItem(index)
    }

    fun move(from: Int, to: Int) {
        val last = player.mediaItemCount - 1
        if (from in 0..last && to in 0..last && from != to) player.moveMediaItem(from, to)
    }
}
