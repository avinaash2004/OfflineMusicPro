package com.offlinemusicpro.player.features.visualizer

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.offlinemusicpro.player.core.theme.AmoledColors
import com.offlinemusicpro.player.playback.MusicPlayerManager
import com.offlinemusicpro.player.playback.VisualizerFrame
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private enum class VizMode(val label: String) { BARS("Spectrum"), WAVE("Waveform"), CIRCLE("Circular") }

/**
 * Full-screen visualizer. The Visualizer effect is enabled only while this
 * screen is resumed AND audio is playing, so it costs no battery otherwise.
 */
@Composable
fun VisualizerScreen(player: MusicPlayerManager, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val controller = player.visualizer
    val state by player.state.collectAsStateWithLifecycle()
    val frame by controller.frame.collectAsStateWithLifecycle()
    var mode by remember { mutableStateOf(VizMode.BARS) }
    var granted by remember { mutableStateOf(controller.hasPermission()) }
    var failed by remember { mutableStateOf(false) }
    var resumed by remember { mutableStateOf(true) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumed = true }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { resumed = false }

    LaunchedEffect(granted, resumed, state.isPlaying, state.audioSessionId) {
        if (granted && resumed && state.isPlaying) failed = !controller.start(state.audioSessionId)
        else controller.stop()
    }
    DisposableEffect(Unit) { onDispose { controller.stop() } }

    Column(Modifier.fillMaxSize().background(AmoledColors.Black).statusBarsPadding()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back", tint = AmoledColors.TextPrimary) }
            Text("Visualizer", style = MaterialTheme.typography.headlineMedium, color = AmoledColors.TextPrimary)
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VizMode.entries.forEach { m ->
                FilterChip(
                    selected = mode == m, onClick = { mode = m }, label = { Text(m.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = AmoledColors.Card, labelColor = AmoledColors.TextSecondary,
                        selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = Color.White,
                    ),
                    border = null, shape = RoundedCornerShape(50),
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            when {
                !granted -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "Android requires the microphone permission for any app that reads the audio spectrum. " +
                            "Offline Music Pro only analyses its own playback; nothing is recorded or stored.",
                        color = AmoledColors.TextSecondary, textAlign = TextAlign.Center,
                    )
                    Button(onClick = { launcher.launch(Manifest.permission.RECORD_AUDIO) }, modifier = Modifier.padding(top = 16.dp)) {
                        Text("Allow visualizer")
                    }
                }
                state.current == null -> Text("Play a song to see the visualizer.", color = AmoledColors.TextSecondary)
                failed -> Text("The visualizer isn't supported on this device or audio route.", color = AmoledColors.TextSecondary)
                else -> {
                    val accent = MaterialTheme.colorScheme.primary
                    val accent2 = MaterialTheme.colorScheme.secondary
                    Canvas(Modifier.fillMaxSize()) {
                        when (mode) {
                            VizMode.BARS -> drawBars(frame, accent, accent2)
                            VizMode.WAVE -> drawWave(frame, accent)
                            VizMode.CIRCLE -> drawCircle(frame, accent, accent2)
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawBars(f: VisualizerFrame, a: Color, b: Color) {
    val n = f.bars.size
    val gap = size.width * 0.006f
    val w = (size.width - gap * (n - 1)) / n
    for (i in 0 until n) {
        val h = (f.bars[i] * size.height).coerceAtLeast(4f)
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(b, a), startY = size.height - h, endY = size.height),
            topLeft = Offset(i * (w + gap), size.height - h),
            size = Size(w, h),
            cornerRadius = CornerRadius(w / 2, w / 2),
        )
    }
}

private fun DrawScope.drawWave(f: VisualizerFrame, color: Color) {
    val path = Path()
    val mid = size.height / 2
    f.wave.forEachIndexed { i, v ->
        val x = i * size.width / (f.wave.size - 1)
        val y = mid - v * mid * 0.9f
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, color, style = Stroke(width = 5f, cap = StrokeCap.Round))
}

private fun DrawScope.drawCircle(f: VisualizerFrame, a: Color, b: Color) {
    val c = Offset(size.width / 2, size.height / 2)
    val base = minOf(size.width, size.height) * 0.22f
    val reach = minOf(size.width, size.height) * 0.26f
    val n = f.bars.size
    for (i in 0 until n * 2) { // mirror the spectrum for a symmetric ring
        val idx = if (i < n) i else 2 * n - 1 - i
        val ang = (i.toDouble() / (n * 2)) * 2 * PI - PI / 2
        val len = f.bars[idx] * reach + 4f
        val s = Offset(c.x + (base * cos(ang)).toFloat(), c.y + (base * sin(ang)).toFloat())
        val e = Offset(c.x + ((base + len) * cos(ang)).toFloat(), c.y + ((base + len) * sin(ang)).toFloat())
        drawLine(if (i % 2 == 0) a else b, s, e, strokeWidth = 6f, cap = StrokeCap.Round)
    }
    drawCircle(a.copy(alpha = 0.35f), radius = base, center = c, style = Stroke(width = 3f))
}
