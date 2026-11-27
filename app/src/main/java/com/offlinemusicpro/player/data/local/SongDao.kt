package com.offlinemusicpro.player.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SongDao {

    @Query(
        """
        SELECT s.*,
               EXISTS(SELECT 1 FROM favorites f WHERE f.songId = s.id) AS isFavorite,
               (SELECT r.lastPlayedAt FROM recents r WHERE r.songId = s.id) AS lastPlayedAt
        FROM songs s
        """
    )
    fun observeSongs(): Flow<List<SongRow>>

    @Upsert
    suspend fun upsertSongs(songs: List<SongEntity>)

    @Query("SELECT id FROM songs")
    suspend fun allIds(): List<Long>

    @Query("SELECT * FROM songs")
    suspend fun allSongs(): List<SongEntity>

    @Query("SELECT * FROM songs WHERE id IN (:ids)")
    suspend fun songsByIds(ids: List<Long>): List<SongEntity>

    @Query("SELECT DISTINCT folder FROM songs ORDER BY folder COLLATE NOCASE")
    fun observeFolders(): Flow<List<String>>

    @Query("DELETE FROM songs WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorites(items: List<FavoriteEntity>)

    @Query("DELETE FROM favorites WHERE songId IN (:ids)")
    suspend fun removeFavorites(ids: List<Long>)

    @Query("SELECT * FROM favorites")
    suspend fun allFavorites(): List<FavoriteEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE songId = :id)")
    fun observeIsFavorite(id: Long): Flow<Boolean>

    @Upsert
    suspend fun markPlayed(item: RecentEntity)

    @Upsert
    suspend fun upsertRecents(items: List<RecentEntity>)

    @Query("SELECT * FROM recents")
    suspend fun allRecents(): List<RecentEntity>

    @Query("DELETE FROM recents")
    suspend fun clearHistory()
}
