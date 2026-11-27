package com.offlinemusicpro.player

import android.Manifest
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.offlinemusicpro.player.core.common.LocalAppContainer
import com.offlinemusicpro.player.core.common.Screen
import com.offlinemusicpro.player.core.theme.AmoledColors
import com.offlinemusicpro.player.core.theme.OfflineMusicTheme
import com.offlinemusicpro.player.data.settings.AppSettings
import com.offlinemusicpro.player.features.duplicates.DuplicatesScreen
import com.offlinemusicpro.player.features.equalizer.EqualizerScreen
import com.offlinemusicpro.player.features.player.NowPlayingScreen
import com.offlinemusicpro.player.features.player.NowPlayingViewModel
import com.offlinemusicpro.player.features.settings.SettingsScreen
import com.offlinemusicpro.player.features.songs.SongsRoute
import com.offlinemusicpro.player.features.trimmer.TrimmerScreen
import com.offlinemusicpro.player.features.visualizer.VisualizerScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val container = (application as OfflineMusicApp).container
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            val accent = Color(settings.accentArgb)
            CompositionLocalProvider(LocalAppContainer provides container) {
                OfflineMusicTheme(accent = accent) { AppRoot() }
            }
        }
    }
}

/**
 * Songs is the only top-level destination (and the only bottom-bar tab).
 * Other screens are layered on top of it and reached from the mini-player,
 * the Now Playing screen, context menus or Settings. Back always returns to Songs.
 */
@Composable
private fun AppRoot() {
    val container = LocalAppContainer.current
    val stack = remember { mutableStateListOf<Screen>() }
    fun push(s: Screen) { if (stack.lastOrNull() != s) stack.add(s) }
    fun pop() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val nowPlayingVm: NowPlayingViewModel = viewModel(
        factory = viewModelFactory {
            initializer { NowPlayingViewModel(container.player, container.songRepository, container.lyricsRepository) }
        }
    )

    Box(Modifier.fillMaxSize().background(AmoledColors.Black)) {
        SongsRoute(
            onOpenPlayer = { push(Screen.NowPlaying) },
            onOpenAppSettings = { push(Screen.Settings) },
            onOpenTrimmer = { push(Screen.Trimmer(it)) },
            onOpenEqualizer = { push(Screen.Equalizer) },
            onOpenDuplicates = { push(Screen.Duplicates) },
        )

        AnimatedContent(
            targetState = stack.lastOrNull(),
            transitionSpec = {
                if (targetState != null && initialState == null) {
                    slideInVertically(tween(280)) { it } togetherWith fadeOut(tween(120))
                } else if (targetState == null) {
                    fadeIn(tween(120)) togetherWith slideOutVertically(tween(260)) { it }
                } else fadeIn(tween(180)) togetherWith fadeOut(tween(120))
            },
            label = "overlay",
        ) { screen ->
            when (screen) {
                null -> Box(Modifier.fillMaxSize())
                Screen.NowPlaying -> NowPlayingScreen(
                    viewModel = nowPlayingVm,
                    onClose = ::pop,
                    onOpenEqualizer = { push(Screen.Equalizer) },
                    onOpenVisualizer = { push(Screen.Visualizer) },
                )
                Screen.Equalizer -> EqualizerScreen(container.player.effects, onBack = ::pop)
                Screen.Visualizer -> VisualizerScreen(container.player, onBack = ::pop)
                Screen.Settings -> SettingsScreen(onBack = ::pop, onOpenDuplicates = { push(Screen.Duplicates) })
                Screen.Duplicates -> DuplicatesScreen(onBack = ::pop)
                is Screen.Trimmer -> TrimmerScreen(
                    initialUri = screen.songUri,
                    onBack = ::pop,
                    onPausePlayback = { container.player.exoPlayer.pause() },
                )
            }
        }
    }
}
