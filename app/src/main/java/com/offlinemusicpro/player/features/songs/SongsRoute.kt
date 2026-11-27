package com.offlinemusicpro.player.features.songs

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.offlinemusicpro.player.OfflineMusicApp
import com.offlinemusicpro.player.core.permissions.audioPermission
import com.offlinemusicpro.player.core.permissions.hasAudioPermission
import com.offlinemusicpro.player.core.permissions.openAppSettings

/** Wires permission handling and the ViewModel to [SongsScreen]. */
@Composable
fun SongsRoute(
    onOpenPlayer: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenTrimmer: (String?) -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenDuplicates: () -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as OfflineMusicApp).container

    val viewModel: SongsViewModel = viewModel(
        factory = viewModelFactory {
            initializer { SongsViewModel(container.songRepository, container.player) }
        }
    )

    var granted by remember { mutableStateOf(context.hasAudioPermission()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
    }

    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(audioPermission())
    }
    // The user may grant access from system settings and come back.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        granted = context.hasAudioPermission()
    }
    LaunchedEffect(granted) {
        if (granted) viewModel.onPermissionGranted()
    }

    SongsScreen(
        viewModel = viewModel,
        hasPermission = granted,
        onRequestPermission = { launcher.launch(audioPermission()) },
        onOpenSettings = { context.openAppSettings() },
        onOpenPlayer = onOpenPlayer,
        onOpenAppSettings = onOpenAppSettings,
        onOpenTrimmer = onOpenTrimmer,
        onOpenEqualizer = onOpenEqualizer,
        onOpenDuplicates = onOpenDuplicates,
    )
}
