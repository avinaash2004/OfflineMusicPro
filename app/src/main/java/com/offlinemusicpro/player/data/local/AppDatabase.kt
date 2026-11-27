package com.offlinemusicpro.player.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        SongEntity::class,
        FavoriteEntity::class,
        RecentEntity::class,
        PlaylistEntity::class,
        PlaylistSongEntity::class,
        EqPresetEntity::class,
        LyricsLinkEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun extrasDao(): ExtrasDao
}
