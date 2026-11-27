package com.offlinemusicpro.player.features.lyrics

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.MetadataRetriever
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import com.offlinemusicpro.player.data.local.ExtrasDao
import com.offlinemusicpro.player.data.local.LyricsLinkEntity
import com.offlinemusicpro.player.data.local.SongEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.charset.Charset

sealed interface LyricsUiState {
    data object None : LyricsUiState
    data object Loading : LyricsUiState
    data object NotFound : LyricsUiState
    data class Found(val lyrics: ParsedLyrics, val source: String) : LyricsUiState
}

/**
 * Lyrics sources, in priority order, all local:
 * 1. A .lrc file the user picked for this song.
 * 2. A sibling "<song>.lrc" in the same folder (where Android allows reading it).
 * 3. Lyrics embedded in the audio tags (ID3 USLT, Vorbis LYRICS).
 */
class LyricsRepository(private val context: Context, private val extras: ExtrasDao) {

    suspend fun load(song: SongEntity): LyricsUiState = withContext(Dispatchers.IO) {
        extras.lyricsLink(song.id)?.let { link ->
            readText(Uri.parse(link))?.let { return@withContext found(it, "Selected .lrc file") }
        }
        findSiblingLrc(song)?.let { uri ->
            readText(uri)?.let { return@withContext found(it, "Local .lrc file") }
        }
        readEmbedded(song)?.let { return@withContext found(it, "Embedded in file") }
        LyricsUiState.NotFound
    }

    suspend fun link(songId: Long, uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        extras.upsertLyricsLink(LyricsLinkEntity(songId, uri.toString()))
    }

    suspend fun unlink(songId: Long) = extras.deleteLyricsLink(songId)

    suspend fun hasLink(songId: Long): Boolean = extras.lyricsLink(songId) != null

    private fun found(text: String, source: String): LyricsUiState {
        val parsed = LrcParser.parse(text)
        return if (parsed.lines.isEmpty()) LyricsUiState.NotFound else LyricsUiState.Found(parsed, source)
    }

    private fun readText(uri: Uri): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun findSiblingLrc(song: SongEntity): Uri? = runCatching {
        val base = song.displayName.substringBeforeLast('.')
        val files = MediaStore.Files.getContentUri("external")
        context.contentResolver.query(
            files,
            arrayOf(MediaStore.Files.FileColumns._ID),
            "${MediaStore.Files.FileColumns.DISPLAY_NAME} = ? AND ${MediaStore.Files.FileColumns.RELATIVE_PATH} = ?",
            arrayOf("$base.lrc", song.folder),
            null,
        )?.use { c ->
            if (c.moveToFirst()) ContentUris.withAppendedId(files, c.getLong(0)) else null
        }
    }.getOrNull()

    private fun readEmbedded(song: SongEntity): String? = runCatching {
        val groups = MetadataRetriever.retrieveMetadata(context, MediaItem.fromUri(song.contentUri)).get()
        for (g in 0 until groups.length) {
            val group = groups.get(g)
            for (t in 0 until group.length) {
                val metadata = group.getFormat(t).metadata ?: continue
                for (e in 0 until metadata.length()) {
                    when (val entry = metadata.get(e)) {
                        is BinaryFrame -> if (entry.id == "USLT") decodeUslt(entry.data)?.let { return@runCatching it }
                        is VorbisComment -> if (entry.key.equals("LYRICS", true) ||
                            entry.key.equals("UNSYNCEDLYRICS", true)
                        ) entry.value.takeIf { it.isNotBlank() }?.let { return@runCatching it }
                        else -> Unit
                    }
                }
            }
        }
        null
    }.getOrNull()

    /** ID3v2 USLT: encoding(1) language(3) descriptor(0-terminated) text. */
    private fun decodeUslt(data: ByteArray): String? {
        if (data.size < 5) return null
        val enc = data[0].toInt()
        val charset: Charset = when (enc) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }
        val step = if (enc == 1 || enc == 2) 2 else 1
        var i = 4
        while (i + step <= data.size) {
            var allZero = true
            for (k in 0 until step) if (data[i + k].toInt() != 0) allZero = false
            if (allZero) break
            i += step
        }
        i += step
        if (i >= data.size) return null
        return String(data, i, data.size - i, charset).takeIf { it.isNotBlank() }
    }
}
