package com.offlinemusicpro.player.features.trimmer

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.offlinemusicpro.player.core.theme.AmoledColors
import com.offlinemusicpro.player.core.utils.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun TrimmerScreen(initialUri: String?, onBack: () -> Unit, onPausePlayback: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val trimmer = remember { AudioTrimmer(context) }
    val scope = rememberCoroutineScope()

    var source by remember { mutableStateOf(initialUri?.let(Uri::parse)) }
    var info by remember { mutableStateOf<AudioInfo?>(null) }
    var ext by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var range by remember { mutableStateOf(0f..1f) }
    var previewing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }

    fun stopPreview() {
        runCatching { player?.stop() }; runCatching { player?.release() }
        player = null; previewing = false
    }

    LaunchedEffect(source) {
        stopPreview(); info = null; ext = null; message = null
        val uri = source ?: return@LaunchedEffect
        loading = true
        info = trimmer.inspect(uri)
        ext = trimmer.outputExtension(uri)
        info?.let { range = 0f..it.durationMs.toFloat() }
        if (info == null) message = "Couldn't read this file as audio."
        else if (ext == null) message = "This format can't be trimmed losslessly. Supported: AAC/M4A, OGG Opus/Vorbis, AMR."
        loading = false
    }
    DisposableEffect(Unit) { onDispose { stopPreview() } }

    // Stop the preview at the selected end point.
    LaunchedEffect(previewing, range) {
        while (previewing) {
            val p = player
            if (p == null || !runCatching { p.isPlaying }.getOrDefault(false) || p.currentPosition >= range.endInclusive) {
                stopPreview(); break
            }
            delay(80)
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) source = it }
    val mime = when (ext) { "ogg" -> "audio/ogg"; "3gp" -> "audio/3gpp"; else -> "audio/mp4" }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { target ->
        val src = source
        if (target != null && src != null) {
            busy = true; message = null
            scope.launch {
                message = when (val r = trimmer.trim(src, target, range.start.toLong(), range.endInclusive.toLong())) {
                    TrimResult.Success -> "Saved trimmed audio (${formatDuration((range.endInclusive - range.start).toLong())})."
                    is TrimResult.Failure -> "Trim failed: ${r.reason}"
                }
                busy = false
            }
        }
    }

    Column(Modifier.fillMaxSize().background(AmoledColors.Black).statusBarsPadding()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back", tint = AmoledColors.TextPrimary) }
            Text("Audio trimmer", style = MaterialTheme.typography.headlineMedium, color = AmoledColors.TextPrimary)
        }
        Column(
            Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            OutlinedButton(onClick = { picker.launch(arrayOf("audio/*")) }) { Text(if (source == null) "Select audio file" else "Choose a different file") }
            if (loading) CircularProgressIndicator()

            val i = info
            if (i != null) {
                Text(
                    "${i.name.ifBlank { "Selected audio" }} · ${formatDuration(i.durationMs)} · ${i.mime}",
                    color = AmoledColors.TextSecondary,
                )
                RangeSlider(
                    value = range, onValueChange = { range = it; if (previewing) stopPreview() },
                    valueRange = 0f..i.durationMs.toFloat().coerceAtLeast(1f),
                )
                Row(Modifier.fillMaxWidth()) {
                    Text("Start ${formatDuration(range.start.toLong())}", color = AmoledColors.TextPrimary, modifier = Modifier.weight(1f))
                    Text("End ${formatDuration(range.endInclusive.toLong())}", color = AmoledColors.TextPrimary)
                }
                Text("Length ${formatDuration((range.endInclusive - range.start).toLong())}", color = MaterialTheme.colorScheme.primary)

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = {
                        if (previewing) { stopPreview() } else {
                            onPausePlayback()
                            runCatching {
                                val mp = MediaPlayer()
                                mp.setAudioAttributes(AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).setUsage(AudioAttributes.USAGE_MEDIA).build())
                                mp.setDataSource(context, source!!)
                                mp.prepare()
                                mp.seekTo(range.start.toInt())
                                mp.start()
                                player = mp; previewing = true
                            }.onFailure { message = "Preview failed: ${it.message}" }
                        }
                    }) { Text(if (previewing) "Stop preview" else "Preview selection") }

                    Button(
                        enabled = ext != null && !busy && range.endInclusive - range.start >= 500f,
                        onClick = {
                            stopPreview()
                            val base = (i.name.ifBlank { "trimmed" }).replace(Regex("[\\\\/:*?\"<>|]"), "_")
                            saver.launch("$base (trimmed).$ext")
                        },
                    ) { Text("Trim & save…") }
                }
                Text(
                    "You choose the destination folder and file name in the save dialog. " +
                        "Trimming copies the audio without re-encoding, so quality is unchanged.",
                    color = AmoledColors.TextSecondary, style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (busy) CircularProgressIndicator()
            message?.let { Text(it, color = MaterialTheme.colorScheme.secondary) }
        }
    }
}
