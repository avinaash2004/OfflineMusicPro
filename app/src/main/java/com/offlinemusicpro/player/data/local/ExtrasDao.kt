package com.offlinemusicpro.player.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Playlists, equalizer presets and lyrics links. */
@Dao
interface ExtrasDao {

    // ---- playlists ----
    @Query(
        """
        SELECT p.id AS id, p.name AS name, p.createdAt AS createdAt,
               (SELECT COUNT(*) FROM playlist_songs ps JOIN songs s ON s.id = ps.songId
                WHERE ps.playlistId = p.id) AS songCount
        FROM playlists p ORDER BY p.name COLLATE NOCASE
        """
    )
    fun observePlaylists(): Flow<List<PlaylistWithCount>>

    @Query("SELECT songId FROM playlist_songs WHERE playlistId = :id")
    fun observePlaylistSongIds(id: Long): Flow<List<Long>>

    @Insert
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addToPlaylist(items: List<PlaylistSongEntity>)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId AND songId IN (:ids)")
    suspend fun removeFromPlaylist(playlistId: Long, ids: List<Long>)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :id")
    suspend fun clearPlaylistSongs(id: Long)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Query("SELECT * FROM playlists")
    suspend fun allPlaylists(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist_songs")
    suspend fun allPlaylistSongs(): List<PlaylistSongEntity>

    // ---- equalizer presets ----
    @Query("SELECT * FROM eq_presets ORDER BY name COLLATE NOCASE")
    fun observeEqPresets(): Flow<List<EqPresetEntity>>

    @Query("SELECT * FROM eq_presets")
    suspend fun allEqPresets(): List<EqPresetEntity>

    @Upsert
    suspend fun upsertEqPreset(preset: EqPresetEntity)

    @Query("DELETE FROM eq_presets WHERE name = :name")
    suspend fun deleteEqPreset(name: String)

    // ---- lyrics ----
    @Query("SELECT uri FROM lyrics_links WHERE songId = :songId")
    suspend fun lyricsLink(songId: Long): String?

    @Upsert
    suspend fun upsertLyricsLink(link: LyricsLinkEntity)

    @Query("DELETE FROM lyrics_links WHERE songId = :songId")
    suspend fun deleteLyricsLink(songId: Long)
}
