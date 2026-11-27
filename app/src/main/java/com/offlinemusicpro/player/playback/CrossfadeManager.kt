package com.offlinemusicpro.player.playback

import kotlin.math.min

/**
 * Computes the volume multiplier for the fade-out at the end of a track and the
 * fade-in at the start of the next one. This is a sequential crossfade (the old
 * track fades out, the next fades in) on a single gapless ExoPlayer pipeline.
 * An overlapping crossfade would need two simultaneous decoders.
 */
object CrossfadeManager {
    fun factor(positionMs: Long, durationMs: Long, fadeMs: Int): Float {
        if (fadeMs <= 0 || durationMs <= 0L) return 1f
        val f = min(fadeMs.toLong(), durationMs / 2).coerceAtLeast(1L)
        val fadeIn = (positionMs.toFloat() / f).coerceIn(0f, 1f)
        val fadeOut = ((durationMs - positionMs).toFloat() / f).coerceIn(0f, 1f)
        return min(fadeIn, fadeOut)
    }
}
