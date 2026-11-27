package com.offlinemusicpro.player.data.repository

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.room.withTransaction
import com.offlinemusicpro.player.data.local.AppDatabase
import com.offlinemusicpro.player.data.local.FavoriteEntity
import com.offlinemusicpro.player.data.local.PlaylistEntity
import com.offlinemusicpro.player.data.local.PlaylistSongEntity
import com.offlinemusicpro.player.data.local.PlaylistWithCount
import com.offlinemusicpro.player.data.local.RecentEntity
import com.offlinemusicpro.player.data.local.SongEntity
import com.offlinemusicpro.player.data.local.SongRow
import com.offlinemusicpro.player.data.scanner.MediaStoreScanner
import com.offlinemusicpro.player.data.settings.SettingsRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

class SongRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val scanner: MediaStoreScanner,
    private val settings: SettingsRepository,
) {
    private val dao = db.songDao()
    private val extras = db.extrasDao()

    val songs: Flow<List<SongRow>> = dao.observeSongs()
    val playlists: Flow<List<PlaylistWithCount>> = extras.observePlaylists()
    val folders: Flow<List<String>> = dao.observeFolders()

    /**
     * Syncs the database with MediaStore: new files are added, changed ones
     * updated, and files that no longer exist (or are in excluded folders) are
     * removed, so a deleted file can never be queued or played.
     */
    suspend fun refresh() {
        val excluded = settings.current().excludedFolders
        val scanned = scanner.scan(excluded)
        db.withTransaction {
            dao.upsertSongs(scanned)
            val keep = scanned.mapTo(HashSet(scanned.size * 2)) { it.id }
            dao.allIds().filter { it !in keep }.chunked(500).forEach { dao.deleteByIds(it) }
        }
    }

    /** Emits whenever the system audio index changes (file added/removed/edited). */
    fun mediaChanges(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        context.contentResolver.registerContentObserver(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer
        )
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }.conflate()

    suspend fun allSongs(): List<SongEntity> = dao.allSongs()

    /** Returns songs in the same order as [ids]; missing songs are dropped. */
    suspend fun songsByIds(ids: List<Long>): List<SongEntity> {
        if (ids.isEmpty()) return emptyList()
        val found = HashMap<Long, SongEntity>()
        ids.distinct().chunked(500).forEach { chunk -> dao.songsByIds(chunk).forEach { found[it.id] = it } }
        return ids.mapNotNull { found[it] }
    }

    fun observeIsFavorite(id: Long): Flow<Boolean> = dao.observeIsFavorite(id)

    suspend fun setFavorite(ids: Collection<Long>, favorite: Boolean) {
        if (ids.isEmpty()) return
        db.withTransaction {
            if (favorite) {
                val now = System.currentTimeMillis()
                dao.addFavorites(ids.map { FavoriteEntity(it, now) })
            } else {
                ids.chunked(500).forEach { dao.removeFavorites(it) }
            }
        }
    }

    suspend fun markPlayed(id: Long) {
        dao.markPlayed(RecentEntity(id, System.currentTimeMillis()))
    }

    suspend fun clearHistory() = dao.clearHistory()

    // ---- playlists ----

    fun playlistSongIds(playlistId: Long): Flow<List<Long>> = extras.observePlaylistSongIds(playlistId)

    suspend fun createPlaylist(name: String, songIds: List<Long> = emptyList()): Long {
        val id = extras.insertPlaylist(PlaylistEntity(name = name.trim(), createdAt = System.currentTimeMillis()))
        addToPlaylist(id, songIds)
        return id
    }

    suspend fun addToPlaylist(playlistId: Long, songIds: Collection<Long>) {
        if (songIds.isEmpty()) return
        val now = System.currentTimeMillis()
        extras.addToPlaylist(songIds.map { PlaylistSongEntity(playlistId, it, now) })
    }

    suspend fun removeFromPlaylist(playlistId: Long, songIds: Collection<Long>) {
        songIds.chunked(500).forEach { extras.removeFromPlaylist(playlistId, it) }
    }

    suspend fun deletePlaylist(id: Long) {
        db.withTransaction {
            extras.clearPlaylistSongs(id)
            extras.deletePlaylist(id)
        }
    }
}
