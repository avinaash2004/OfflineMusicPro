package com.offlinemusicpro.player.features.trimmer

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer

sealed interface TrimResult {
    data object Success : TrimResult
    data class Failure(val reason: String) : TrimResult
}

data class AudioInfo(val durationMs: Long, val mime: String, val name: String)

/**
 * Lossless trim: MediaExtractor reads the compressed samples inside [start, end],
 * MediaMuxer writes them out without re-encoding (no quality loss, very fast).
 * Cuts land on the nearest preceding sync sample, which for audio is effectively exact.
 * Output container is chosen from the source codec: AAC/ALAC -> .m4a, Opus/Vorbis -> .ogg,
 * AMR -> .3gp. Formats MediaMuxer can't hold (MP3, FLAC, WAV) are reported as unsupported.
 */
class AudioTrimmer(private val context: Context) {

    suspend fun inspect(uri: Uri): AudioInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(context, uri)
                val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                val mime = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty()
                val title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty()
                AudioInfo(dur, mime, title)
            } finally { r.release() }
        }.getOrNull()
    }

    /** File extension for the trimmed output, or null if the source codec can't be written losslessly. */
    suspend fun outputExtension(uri: Uri): String? = withContext(Dispatchers.IO) {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(context, uri, null)
            val mime = (0 until ex.trackCount).map { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty() }
                .firstOrNull { it.startsWith("audio/") } ?: return@withContext null
            when (mime) {
                MediaFormat.MIMETYPE_AUDIO_AAC, "audio/alac" -> "m4a"
                MediaFormat.MIMETYPE_AUDIO_OPUS, MediaFormat.MIMETYPE_AUDIO_VORBIS -> "ogg"
                MediaFormat.MIMETYPE_AUDIO_AMR_NB, MediaFormat.MIMETYPE_AUDIO_AMR_WB -> "3gp"
                else -> null
            }
        } catch (e: Exception) { null } finally { ex.release() }
    }

    suspend fun trim(source: Uri, target: Uri, startMs: Long, endMs: Long): TrimResult = withContext(Dispatchers.IO) {
        if (endMs <= startMs) return@withContext TrimResult.Failure("End time must be after start time.")
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        try {
            extractor.setDataSource(context, source, null)
            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")) { track = i; format = f; break }
            }
            if (track < 0 || format == null) return@withContext TrimResult.Failure("No audio track found in this file.")
            val ext = outputExtension(source)
                ?: return@withContext TrimResult.Failure(
                    "This format (${format.getString(MediaFormat.KEY_MIME)}) can't be trimmed without re-encoding. " +
                        "Supported: AAC/M4A, OGG Opus/Vorbis, AMR."
                )
            val format0 = format
            val fmt = when (ext) { "ogg" -> MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG; "3gp" -> MediaMuxer.OutputFormat.MUXER_OUTPUT_3GPP; else -> MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4 }

            val pfd = context.contentResolver.openFileDescriptor(target, "rw")
                ?: return@withContext TrimResult.Failure("Could not open the destination for writing.")
            pfd.use {
                extractor.selectTrack(track)
                extractor.seekTo(startMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                val m = MediaMuxer(it.fileDescriptor, fmt)
                muxer = m
                val outTrack = m.addTrack(format0)
                m.start(); started = true

                val maxSize = if (format0.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) format0.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 1 shl 18
                val buffer = ByteBuffer.allocate(maxSize.coerceAtLeast(1 shl 16))
                val info = MediaCodec.BufferInfo()
                var firstUs = -1L
                while (true) {
                    ensureActive()
                    buffer.clear()
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    val t = extractor.sampleTime
                    if (t > endMs * 1000) break
                    if (t >= startMs * 1000 - 50_000) {
                        if (firstUs < 0) firstUs = t
                        info.set(0, size, (t - firstUs).coerceAtLeast(0), extractor.sampleFlags)
                        m.writeSampleData(outTrack, buffer, info)
                    }
                    extractor.advance()
                }
                if (firstUs < 0) return@withContext TrimResult.Failure("Nothing to write in that range.")
            }
            TrimResult.Success
        } catch (e: Exception) {
            TrimResult.Failure(e.message ?: "Trim failed.")
        } finally {
            runCatching { if (started) muxer?.stop() }
            runCatching { muxer?.release() }
            extractor.release()
        }
    }
}
