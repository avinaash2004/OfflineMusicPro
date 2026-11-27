package com.offlinemusicpro.player.features.player

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.offlinemusicpro.player.core.common.Artwork
import com.offlinemusicpro.player.core.common.ArtworkLoader
import com.offlinemusicpro.player.core.theme.AmoledColors
import com.offlinemusicpro.player.core.utils.formatDuration
import com.offlinemusicpro.player.features.lyrics.LyricsView
import kotlin.math.abs

@Composable
fun NowPlayingScreen(
    viewModel: NowPlayingViewModel,
    onClose: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenVisualizer: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val sleep by viewModel.sleep.collectAsStateWithLifecycle()
    val favorite by viewModel.isFavorite.collectAsStateWithLifecycle()
    val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
    val hasLink by viewModel.hasLinkedLyrics.collectAsStateWithLifecycle()
    val player = viewModel.player
    val song = state.current

    BackHandler(onBack = onClose)
    LaunchedEffect(song == null) { if (song == null) onClose() }
    if (song == null) return

    var showQueue by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }

    // Poll position only while this screen is visible.
    var position by remember { mutableLongStateOf(0L) }
    var seeking by remember { mutableStateOf(false) }
    var seekValue by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(song.id, state.isPlaying) {
        while (true) {
            if (!seeking) position = player.positionMs()
            kotlinx.coroutines.delay(if (showLyrics) 120L else 250L)
        }
    }
    val duration = if (state.durationMs > 0) state.durationMs else song.durationMs

    val lrcPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.pickLyricsFile(uri)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(AmoledColors.Black)
    ) {
        AnimatedBackdrop(song.contentUri, state.isPlaying)

        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .pointerInput(Unit) {
                    // Swipe down to close.
                    var dy = 0f
                    detectDragGestures(
                        onDragStart = { dy = 0f },
                        onDragEnd = { if (dy > 220f) onClose() },
                    ) { change, drag ->
                        if (abs(drag.y) > abs(drag.x)) { dy += drag.y; change.consume() }
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Close", tint = AmoledColors.TextPrimary, modifier = Modifier.size(32.dp))
                }
                Text(
                    "Now playing",
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    color = AmoledColors.TextSecondary,
                    style = MaterialTheme.typography.labelLarge,
                )
                IconButton(onClick = { showLyrics = !showLyrics }) {
                    Icon(
                        Icons.Rounded.Lyrics, "Lyrics",
                        tint = if (showLyrics) MaterialTheme.colorScheme.primary else AmoledColors.TextPrimary,
                    )
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Crossfade(targetState = showLyrics, animationSpec = tween(250), label = "artOrLyrics") { lyricsMode ->
                    if (lyricsMode) {
                        LyricsView(
                            state = lyrics,
                            positionMs = position,
                            hasLinkedFile = hasLink,
                            onSeek = { player.seekTo(it); position = it },
                            onPickFile = { lrcPicker.launch(arrayOf("*/*")) },
                            onRemoveLink = viewModel::removeLyricsLink,
                        )
                    } else {
                        SwipeableArtwork(
                            contentUri = song.contentUri,
                            songKey = song.id,
                            onNext = player::next,
                            onPrevious = player::previous,
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        song.title, style = MaterialTheme.typography.headlineMedium, color = AmoledColors.TextPrimary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        song.artist, style = MaterialTheme.typography.bodyLarge, color = AmoledColors.TextSecondary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = viewModel::toggleFavorite) {
                    Icon(
                        if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        "Favorite",
                        tint = if (favorite) MaterialTheme.colorScheme.primary else AmoledColors.TextPrimary,
                    )
                }
            }

            Slider(
                value = if (seeking) seekValue else position.toFloat().coerceIn(0f, duration.toFloat().coerceAtLeast(1f)),
                onValueChange = { seeking = true; seekValue = it },
                onValueChangeFinished = { player.seekTo(seekValue.toLong()); position = seekValue.toLong(); seeking = false },
                valueRange = 0f..duration.toFloat().coerceAtLeast(1f),
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = AmoledColors.CardHigh,
                ),
            )
            Row(Modifier.fillMaxWidth()) {
                Text(formatDuration(if (seeking) seekValue.toLong() else position), color = AmoledColors.TextSecondary, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.weight(1f))
                Text(formatDuration(duration), color = AmoledColors.TextSecondary, style = MaterialTheme.typography.labelMedium)
            }

            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { player.setShuffle(!state.shuffle) }) {
                    Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (state.shuffle) MaterialTheme.colorScheme.primary else AmoledColors.TextSecondary)
                }
                IconButton(onClick = player::previous, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, "Previous", tint = AmoledColors.TextPrimary, modifier = Modifier.size(36.dp))
                }
                Box(
                    Modifier
                        .size(72.dp)
                        .shadow(16.dp, CircleShape, spotColor = MaterialTheme.colorScheme.primary)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    IconButton(onClick = player::toggle, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            if (state.isPlaying) "Pause" else "Play",
                            tint = Color.White, modifier = Modifier.size(40.dp),
                        )
                    }
                }
                IconButton(onClick = player::next, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Rounded.SkipNext, "Next", tint = AmoledColors.TextPrimary, modifier = Modifier.size(36.dp))
                }
                IconButton(onClick = player::cycleRepeat) {
                    val on = state.repeatMode != Player.REPEAT_MODE_OFF
                    Icon(
                        if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        when (state.repeatMode) { Player.REPEAT_MODE_ONE -> "Repeat one"; Player.REPEAT_MODE_ALL -> "Repeat all"; else -> "Repeat off" },
                        tint = if (on) MaterialTheme.colorScheme.primary else AmoledColors.TextSecondary,
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                ActionIcon(Icons.Rounded.Speed, "Speed", highlight = state.speed != 1f) { showSpeed = true }
                ActionIcon(Icons.Rounded.Bedtime, "Sleep timer", highlight = sleep.active) { showSleep = true }
                ActionIcon(Icons.Rounded.Equalizer, "Equalizer", onClick = onOpenEqualizer)
                ActionIcon(Icons.Rounded.GraphicEq, "Visualizer", onClick = onOpenVisualizer)
                ActionIcon(Icons.Rounded.QueueMusic, "Queue") { showQueue = true }
            }
        }
    }

    if (showQueue) QueueSheet(
        state = state, onDismiss = { showQueue = false },
        onPlayIndex = player::skipTo, onRemove = player::removeFromQueue, onMove = player::moveInQueue,
    )
    if (showSleep) SleepTimerSheet(
        sleep = sleep, onDismiss = { showSleep = false },
        onStart = player::startSleepTimer, onEndOfSong = player::sleepAfterCurrentSong, onCancel = player::cancelSleep,
    )
    if (showSpeed) SpeedSheet(speed = state.speed, onDismiss = { showSpeed = false }, onChange = player::setSpeed)
}

@Composable
private fun ActionIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, highlight: Boolean = false, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(icon, label, tint = if (highlight) MaterialTheme.colorScheme.primary else AmoledColors.TextPrimary)
    }
}

/** Large rounded artwork. Swipe left for next, right for previous; it slides with the finger. */
@Composable
private fun SwipeableArtwork(contentUri: String, songKey: Long, onNext: () -> Unit, onPrevious: () -> Unit) {
    var offset by remember(songKey) { mutableFloatStateOf(0f) }
    val animated by androidx.compose.animation.core.animateFloatAsState(offset, label = "swipeOffset")
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .graphicsLayer {
                translationX = animated
                rotationZ = animated / 60f
                alpha = 1f - (abs(animated) / 900f).coerceIn(0f, 0.5f)
            }
            .shadow(24.dp, RoundedCornerShape(28.dp), spotColor = Color(0xFFA855F7))
            .pointerInput(songKey) {
                var total = 0f
                detectDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = {
                        when {
                            total < -160f -> onNext()
                            total > 160f -> onPrevious()
                        }
                        offset = 0f
                    },
                    onDragCancel = { offset = 0f },
                ) { change, drag ->
                    if (abs(drag.x) > abs(drag.y)) { total += drag.x; offset = total * 0.6f; change.consume() }
                }
            },
    ) {
        BoxWithArtwork(contentUri)
    }
}

@Composable
private fun BoxWithArtwork(contentUri: String) {
    val context = LocalContext.current
    val px = 1024
    val key = ArtworkLoader.key(contentUri, px)
    val bmp by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(ArtworkLoader.cached(key), key) {
        if (value == null) value = ArtworkLoader.load(context, contentUri, px)
    }
    Crossfade(targetState = bmp, animationSpec = tween(300), label = "bigArt") { b ->
        if (b != null) {
            Image(
                b.asImageBitmap(), null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)),
            )
        } else {
            Artwork(contentUri, size = 400.dp, cornerRadius = 28.dp, modifier = Modifier.fillMaxSize())
        }
    }
}

/** Blurred, slowly breathing copy of the artwork behind the whole screen. */
@Composable
private fun AnimatedBackdrop(contentUri: String, playing: Boolean) {
    val context = LocalContext.current
    val px = 256
    val key = ArtworkLoader.key(contentUri, px)
    val bmp by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(ArtworkLoader.cached(key), key) {
        if (value == null) value = ArtworkLoader.load(context, contentUri, px)
    }
    val t = rememberInfiniteTransition(label = "backdrop")
    val scale by t.animateFloat(
        1.25f, 1.55f,
        infiniteRepeatable(tween(14_000, easing = LinearEasing), RepeatMode.Reverse), label = "scale",
    )
    val rotation by t.animateFloat(
        -6f, 6f,
        infiniteRepeatable(tween(20_000, easing = LinearEasing), RepeatMode.Reverse), label = "rot",
    )
    Box(Modifier.fillMaxSize()) {
        Crossfade(targetState = bmp, animationSpec = tween(600), label = "backdropFade") { b ->
            if (b != null) {
                Image(
                    b.asImageBitmap(), null, contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val s = if (playing) scale else 1.3f
                            scaleX = s; scaleY = s; rotationZ = if (playing) rotation else 0f
                        }
                        .blur(48.dp)
                        .alpha(0.55f),
                )
            }
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color(0x66000000), Color(0xCC000000), Color.Black))
            )
        )
    }
}
