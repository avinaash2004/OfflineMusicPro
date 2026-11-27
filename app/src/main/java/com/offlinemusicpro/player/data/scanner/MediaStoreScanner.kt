package com.offlinemusicpro.player.data.scanner

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import com.offlinemusicpro.player.data.local.SongEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Reads the system MediaStore index. This is cheap (no file parsing, no
 * network) and the OS keeps the index up to date, which keeps scanning
 * battery-efficient.
 */
class MediaStoreScanner(private val context: Context) {

    suspend fun scan(
        excludedFolders: Set<String> = emptySet(),
        minDurationMs: Long = DEFAULT_MIN_DURATION_MS,
    ): List<SongEntity> = withContext(Dispatchers.IO) {
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.SIZE,
        )
        val selection =
            "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= ?"
        val args = arrayOf(minDurationMs.toString())
        val excluded = excludedFolders.map { it.lowercase() }

        val result = ArrayList<SongEntity>()
        context.contentResolver.query(collection, projection, selection, args, null)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val pathCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val sizeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)

            var n = 0
            while (c.moveToNext()) {
                if (++n % 500 == 0) ensureActive()
                val folder = c.getString(pathCol).orEmpty()
                if (excluded.any { folder.lowercase().startsWith(it) }) continue

                val id = c.getLong(idCol)
                val displayName = c.getString(nameCol).orEmpty()
                val rawTitle = c.getString(titleCol)
                val rawArtist = c.getString(artistCol)
                result += SongEntity(
                    id = id,
                    title = rawTitle?.takeIf { it.isNotBlank() } ?: displayName.substringBeforeLast('.'),
                    artist = rawArtist?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: UNKNOWN_ARTIST,
                    album = c.getString(albumCol)?.takeIf { it.isNotBlank() } ?: UNKNOWN_ALBUM,
                    albumId = c.getLong(albumIdCol),
                    durationMs = c.getLong(durCol),
                    dateAdded = c.getLong(addedCol),
                    folder = folder,
                    displayName = displayName,
                    sizeBytes = c.getLong(sizeCol),
                    contentUri = ContentUris.withAppendedId(collection, id).toString(),
                )
            }
        }
        result
    }

    companion object {
        const val DEFAULT_MIN_DURATION_MS = 30_000L
        const val UNKNOWN_ARTIST = "Unknown artist"
        const val UNKNOWN_ALBUM = "Unknown album"
    }
}
