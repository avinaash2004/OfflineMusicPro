package com.offlinemusicpro.player.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import com.offlinemusicpro.player.MainActivity

/** Builds the MediaSession that powers notification, lock-screen, headset and Bluetooth controls. */
class MediaSessionManager(private val context: Context, private val player: Player) {
    fun create(): MediaSession {
        val launch = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(
            context, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return MediaSession.Builder(context, player)
            .setSessionActivity(pending)
            .build()
    }
}
