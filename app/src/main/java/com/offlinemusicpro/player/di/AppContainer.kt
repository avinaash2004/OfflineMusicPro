package com.offlinemusicpro.player.di

import android.content.Context
import androidx.room.Room
import com.offlinemusicpro.player.data.local.AppDatabase
import com.offlinemusicpro.player.data.repository.SongRepository
import com.offlinemusicpro.player.data.scanner.MediaStoreScanner
import com.offlinemusicpro.player.data.settings.SettingsRepository
import com.offlinemusicpro.player.features.backup.BackupManager
import com.offlinemusicpro.player.features.lyrics.LyricsRepository
import com.offlinemusicpro.player.playback.MusicPlayerManager

/** Lightweight manual DI: one container owned by the Application, lazily built. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext

    val database: AppDatabase by lazy {
        Room.databaseBuilder(appContext, AppDatabase::class.java, "offline_music.db").build()
    }
    private val scanner by lazy { MediaStoreScanner(appContext) }

    val settings: SettingsRepository by lazy { SettingsRepository(appContext) }
    val songRepository: SongRepository by lazy { SongRepository(appContext, database, scanner, settings) }
    val lyricsRepository: LyricsRepository by lazy { LyricsRepository(appContext, database.extrasDao()) }
    val backupManager: BackupManager by lazy { BackupManager(appContext, database, settings) }
    val player: MusicPlayerManager by lazy { MusicPlayerManager(appContext, settings, songRepository, database) }
}
