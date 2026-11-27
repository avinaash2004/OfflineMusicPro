package com.offlinemusicpro.player.playback

import android.content.ComponentName
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.offlinemusicpro.player.data.local.AppDatabase
import com.offlinemusicpro.player.data.local.SongEntity
import com.offlinemusicpro.player.data.repository.SongRepository
import com.offlinemusicpro.player.data.settings.AppSettings
import com.offlinemusicpro.player.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Owns the single ExoPlayer for the app process. The MediaSessionService wraps
 * this same player, so notification / lock-screen / Bluetooth / headset controls
 * and the in-app UI all drive one source of truth.
 */
class MusicPlayerManager(
    private val context: Context,
    private val settings: SettingsRepository,
    private val songRepository: SongRepository,
    db: AppDatabase,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            /* handleAudioFocus = */ true,
        )
        .setHandleAudioBecomingNoisy(true) // pause when headphones unplug / BT disconnects
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .build()

    val effects = AudioEffectsController(settings, db.extrasDao(), scope)
    val visualizer = VisualizerController(context)
    private val queueManager = QueueManager(exoPlayer, ::toMediaItem)

    private val index = HashMap<Long, SongEntity>()
    private var queueCache: List<SongEntity> = emptyList()

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private val _sleep = MutableStateFlow(SleepState())
    val sleep: StateFlow<SleepState> = _sleep.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private var cfg = AppSettings()
    private var tickerJob: Job? = null
    private var sleepEndAt = 0L
    private var sleepEndOfSong = false
    private var lastSleepSecond = -1L
    private var lastSave = 0L
    private var errorSkips = 0
    private var controllerFuture: ListenableFuture<MediaController>? = null

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private var shakeRegistered = false
    private var lastShake = 0L

    init {
        exoPlayer.addListener(PlayerListener())
        effects.attach(exoPlayer.audioSessionId)
        scope.launch {
            settings.settings.collect {
                cfg = it
                updateShake()
            }
        }
        scope.launch {
            val s = settings.current()
            exoPlayer.repeatMode = s.repeatMode
            exoPlayer.shuffleModeEnabled = s.shuffle
            exoPlayer.setPlaybackSpeed(s.speed)
            publish()
        }
    }

    // ---- queue / transport ----------------------------------------------------------

    fun playQueue(songs: List<SongEntity>, startIndex: Int) {
        if (startIndex !in songs.indices) return
        register(songs)
        val sameQueue = queueCache.size == songs.size && queueCache.indices.all { queueCache[it].id == songs[it].id }
        if (sameQueue) {
            exoPlayer.seekTo(startIndex, 0L)
        } else {
            exoPlayer.setMediaItems(songs.map(::toMediaItem), startIndex, 0L)
        }
        if (exoPlayer.playbackState == Player.STATE_IDLE) exoPlayer.prepare()
        exoPlayer.play()
        connectService()
        markPlayed(songs[startIndex].id)
    }

    fun toggle() {
        if (exoPlayer.mediaItemCount == 0) return
        val running = exoPlayer.playWhenReady &&
            (exoPlayer.playbackState == Player.STATE_READY || exoPlayer.playbackState == Player.STATE_BUFFERING)
        if (running) {
            exoPlayer.pause()
        } else {
            if (exoPlayer.playbackState == Player.STATE_IDLE) exoPlayer.prepare()
            if (exoPlayer.playbackState == Player.STATE_ENDED) exoPlayer.seekToDefaultPosition(0)
            exoPlayer.play()
            connectService()
        }
    }

    fun next() = exoPlayer.seekToNext()
    fun previous() = exoPlayer.seekToPrevious()
    fun seekTo(ms: Long) = exoPlayer.seekTo(ms.coerceAtLeast(0L))
    fun skipTo(queueIndex: Int) {
        if (queueIndex in 0 until exoPlayer.mediaItemCount) {
            exoPlayer.seekTo(queueIndex, 0L)
            exoPlayer.play()
        }
    }

    fun positionMs(): Long = exoPlayer.currentPosition

    fun setShuffle(enabled: Boolean) { exoPlayer.shuffleModeEnabled = enabled }

    fun cycleRepeat() {
        exoPlayer.repeatMode = when (exoPlayer.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun setSpeed(speed: Float) = exoPlayer.setPlaybackSpeed(speed.coerceIn(0.5f, 2f))

    fun playNext(song: SongEntity) {
        if (exoPlayer.mediaItemCount == 0) { playQueue(listOf(song), 0); return }
        register(listOf(song))
        queueManager.playNext(song)
        _events.tryEmit("Playing next: ${song.title}")
    }

    fun addToQueue(songs: List<SongEntity>) {
        if (songs.isEmpty()) return
        if (exoPlayer.mediaItemCount == 0) { playQueue(songs, 0); return }
        register(songs)
        queueManager.addAll(songs)
        _events.tryEmit(if (songs.size == 1) "Added to queue" else "Added ${songs.size} songs to queue")
    }

    fun removeFromQueue(i: Int) = queueManager.remove(i)
    fun moveInQueue(from: Int, to: Int) = queueManager.move(from, to)

    // ---- sleep timer -------------------------------------------------------------------

    fun startSleepTimer(durationMs: Long) {
        if (durationMs <= 0L) return
        exoPlayer.pauseAtEndOfMediaItems = false
        sleepEndOfSong = false
        sleepEndAt = SystemClock.elapsedRealtime() + durationMs
        lastSleepSecond = -1L
        _sleep.value = SleepState(remainingMs = durationMs)
        ensureTicker()
    }

    fun sleepAfterCurrentSong() {
        sleepEndAt = 0L
        sleepEndOfSong = true
        exoPlayer.pauseAtEndOfMediaItems = true
        _sleep.value = SleepState(endOfSong = true)
        ensureTicker()
    }

    fun cancelSleep() {
        sleepEndAt = 0L
        sleepEndOfSong = false
        exoPlayer.pauseAtEndOfMediaItems = false
        _sleep.value = SleepState()
        exoPlayer.volume = 1f
        ensureTicker()
    }

    private fun finishSleep() {
        exoPlayer.pause()
        sleepEndAt = 0L
        sleepEndOfSong = false
        _sleep.value = SleepState()
        exoPlayer.volume = 1f
    }

    // ---- resume last session --------------------------------------------------------------

    suspend fun restoreLastSession() {
        if (exoPlayer.mediaItemCount > 0) return
        val s = settings.current()
        if (s.lastQueue.isEmpty()) return
        val songs = songRepository.songsByIds(s.lastQueue)
        if (songs.isEmpty()) return
        val start = songs.indexOfFirst { it.id == s.lastSongId }.coerceAtLeast(0)
        val position = if (songs[start].id == s.lastSongId) s.lastPositionMs else 0L
        register(songs)
        exoPlayer.setMediaItems(songs.map(::toMediaItem), start, position)
        exoPlayer.prepare() // stays paused: the user taps play to resume
    }

    // ---- internals ----------------------------------------------------------------------------

    private fun register(songs: List<SongEntity>) { songs.forEach { index[it.id] = it } }

    private fun toMediaItem(song: SongEntity): MediaItem =
        MediaItem.Builder()
            .setMediaId(song.id.toString())
            .setUri(song.contentUri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(song.title)
                    .setArtist(song.artist)
                    .setAlbumTitle(song.album)
                    .setArtworkUri(Uri.parse("content://media/external/audio/albumart/${song.albumId}"))
                    .build()
            )
            .build()

    private fun currentSongId(): Long? =
        exoPlayer.currentMediaItem?.mediaId?.toLongOrNull()

    private fun markPlayed(id: Long) { scope.launch { songRepository.markPlayed(id) } }

    private fun refreshQueue() {
        queueCache = List(exoPlayer.mediaItemCount) { i ->
            exoPlayer.getMediaItemAt(i).mediaId.toLongOrNull()?.let { index[it] }
        }.filterNotNull()
    }

    private fun publish() {
        val count = exoPlayer.mediaItemCount
        val duration = exoPlayer.duration
        _state.value = PlayerUiState(
            queue = queueCache,
            index = if (count == 0) -1 else exoPlayer.currentMediaItemIndex,
            isPlaying = exoPlayer.playWhenReady &&
                (exoPlayer.playbackState == Player.STATE_READY || exoPlayer.playbackState == Player.STATE_BUFFERING),
            shuffle = exoPlayer.shuffleModeEnabled,
            repeatMode = exoPlayer.repeatMode,
            speed = exoPlayer.playbackParameters.speed,
            durationMs = if (duration == C.TIME_UNSET || duration < 0) 0L else duration,
            audioSessionId = exoPlayer.audioSessionId,
        )
    }

    private fun saveSong() {
        val id = currentSongId() ?: return
        val pos = exoPlayer.currentPosition
        scope.launch { settings.saveLastSong(id, pos) }
    }

    private fun savePlaybackPrefs() {
        val r = exoPlayer.repeatMode
        val sh = exoPlayer.shuffleModeEnabled
        val sp = exoPlayer.playbackParameters.speed
        scope.launch { settings.savePlayback(r, sh, sp) }
    }

    /** Binding a MediaController starts MediaSessionService so the notification appears. */
    private fun connectService() {
        if (controllerFuture != null) return
        val token = SessionToken(context, ComponentName(context, MusicPlaybackService::class.java))
        controllerFuture = MediaController.Builder(context, token).buildAsync()
    }

    // ---- ticker: crossfade, sleep fade, periodic position save ---------------------------------

    private fun ensureTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (true) {
                val playing = exoPlayer.isPlaying
                val sleepActive = sleepEndAt != 0L || sleepEndOfSong
                if (!playing && !sleepActive) break
                tick(playing)
                val fast = cfg.crossfadeMs > 0 || sleepActive
                delay(if (fast) 100L else 1_000L)
            }
        }
    }

    private fun tick(playing: Boolean) {
        val now = SystemClock.elapsedRealtime()
        var sleepFactor = 1f
        if (sleepEndAt != 0L) {
            val remaining = sleepEndAt - now
            if (remaining <= 0L) { finishSleep(); return }
            sleepFactor = (remaining.toFloat() / SLEEP_FADE_MS).coerceIn(0f, 1f)
            val second = (remaining + 999) / 1000
            if (second != lastSleepSecond) {
                lastSleepSecond = second
                _sleep.value = SleepState(remainingMs = remaining)
            }
        }
        if (sleepEndOfSong) {
            val dur = exoPlayer.duration
            if (dur > 0) {
                val left = dur - exoPlayer.currentPosition
                sleepFactor = min(sleepFactor, (left.toFloat() / END_FADE_MS).coerceIn(0f, 1f))
            }
        }
        val fade = CrossfadeManager.factor(exoPlayer.currentPosition, exoPlayer.duration, cfg.crossfadeMs)
        exoPlayer.volume = min(fade, sleepFactor)

        if (playing && now - lastSave > 10_000L) {
            lastSave = now
            saveSong()
        }
    }

    // ---- shake to change song ---------------------------------------------------------------------

    private val shakeListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val g = sqrt(
                event.values[0] * event.values[0] +
                    event.values[1] * event.values[1] +
                    event.values[2] * event.values[2]
            ) / SensorManager.GRAVITY_EARTH
            if (g > 2.7f) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastShake > 1_200L) {
                    lastShake = now
                    exoPlayer.seekToNext()
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private fun updateShake() {
        val want = cfg.shakeToChange && exoPlayer.isPlaying
        if (want && !shakeRegistered) {
            val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
            sensorManager.registerListener(shakeListener, accel, SensorManager.SENSOR_DELAY_UI)
            shakeRegistered = true
        } else if (!want && shakeRegistered) {
            sensorManager.unregisterListener(shakeListener)
            shakeRegistered = false
        }
    }

    // ---- player listener -----------------------------------------------------------------------------

    private inner class PlayerListener : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) {
                refreshQueue()
                val ids = queueCache.map { it.id }
                scope.launch { settings.saveLastQueue(ids) }
            }
            if (events.contains(Player.EVENT_AUDIO_SESSION_ID)) {
                effects.attach(exoPlayer.audioSessionId)
            }
            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
                ensureTicker()
                updateShake()
                if (!player.isPlaying) saveSong()
            }
            if (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) &&
                player.playbackState == Player.STATE_READY
            ) errorSkips = 0
            if (events.contains(Player.EVENT_REPEAT_MODE_CHANGED) ||
                events.contains(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED) ||
                events.contains(Player.EVENT_PLAYBACK_PARAMETERS_CHANGED)
            ) savePlaybackPrefs()
            publish()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            ) {
                mediaItem?.mediaId?.toLongOrNull()?.let { markPlayed(it) }
            }
            saveSong()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady &&
                reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM &&
                sleepEndOfSong
            ) {
                sleepEndOfSong = false
                exoPlayer.pauseAtEndOfMediaItems = false
                _sleep.value = SleepState()
                exoPlayer.volume = 1f
            }
        }

        /** A deleted / unreadable / unsupported file is skipped instead of crashing playback. */
        override fun onPlayerError(error: PlaybackException) {
            val failing = exoPlayer.currentMediaItem?.mediaMetadata?.title ?: "track"
            val idx = exoPlayer.currentMediaItemIndex
            errorSkips++
            if (exoPlayer.mediaItemCount > 1 && errorSkips <= MAX_ERROR_SKIPS) {
                exoPlayer.removeMediaItem(idx)
                exoPlayer.prepare()
                exoPlayer.play()
                _events.tryEmit("Skipped \"$failing\" (file missing or unsupported)")
            } else {
                exoPlayer.stop()
                exoPlayer.clearMediaItems()
                _events.tryEmit("Can't play \"$failing\" (file missing or unsupported)")
            }
        }
    }

    private companion object {
        const val SLEEP_FADE_MS = 20_000L
        const val END_FADE_MS = 10_000L
        const val MAX_ERROR_SKIPS = 10
    }
}
