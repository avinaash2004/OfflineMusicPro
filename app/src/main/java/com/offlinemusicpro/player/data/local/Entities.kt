package com.offlinemusicpro.player.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One row per audio file found in MediaStore. [id] is the MediaStore _ID. */
@Entity(tableName = "songs", indices = [Index("title"), Index("dateAdded")])
data class SongEntity(
    @PrimaryKey val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    /** Seconds since epoch (MediaStore DATE_ADDED). */
    val dateAdded: Long,
    /** MediaStore RELATIVE_PATH, e.g. "Music/Rock/". Used for folder exclusion. */
    val folder: String,
    val displayName: String,
    val sizeBytes: Long,
    val contentUri: String,
)

/** Kept in its own table so a rescan never wipes user data. */
@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val songId: Long,
    val addedAt: Long,
)

@Entity(tableName = "recents")
data class RecentEntity(
    @PrimaryKey val songId: Long,
    val lastPlayedAt: Long,
)

/** Song joined with favourite / history state. */
data class SongRow(
    @Embedded val song: SongEntity,
    val isFavorite: Boolean,
    val lastPlayedAt: Long?,
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
)

@Entity(
    tableName = "playlist_songs",
    primaryKeys = ["playlistId", "songId"],
    indices = [Index("songId")],
)
data class PlaylistSongEntity(
    val playlistId: Long,
    val songId: Long,
    val addedAt: Long,
)

/** curve = "hz:db;hz:db;..." (frequency/gain points, resampled to any band layout). */
@Entity(tableName = "eq_presets")
data class EqPresetEntity(
    @PrimaryKey val name: String,
    val curve: String,
)

/** User-picked .lrc file for a song (SAF URI with persisted read permission). */
@Entity(tableName = "lyrics_links")
data class LyricsLinkEntity(
    @PrimaryKey val songId: Long,
    val uri: String,
)

data class PlaylistWithCount(
    val id: Long,
    val name: String,
    val createdAt: Long,
    val songCount: Int,
)
