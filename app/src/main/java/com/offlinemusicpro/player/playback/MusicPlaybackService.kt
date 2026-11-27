package com.offlinemusicpro.player.playback

import android.content.Intent
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.offlinemusicpro.player.OfflineMusicApp
import com.offlinemusicpro.player.R

/**
 * Foreground media service. It wraps the app-wide ExoPlayer owned by
 * [MusicPlayerManager]; playback survives the UI being closed.
 */
class MusicPlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val container = (application as OfflineMusicApp).container
        session = MediaSessionManager(this, container.player.exoPlayer).create()

        val provider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(CHANNEL_ID)
            .setChannelName(R.string.notification_channel_name)
            .build()
        provider.setSmallIcon(R.drawable.ic_notification)
        setMediaNotificationProvider(provider)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        // Releases the session only; the shared ExoPlayer stays alive for the app process.
        session?.release()
        session = null
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL_ID = "offline_music_playback"
    }
}
