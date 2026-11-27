package com.offlinemusicpro.player.core.common

import androidx.compose.runtime.staticCompositionLocalOf
import com.offlinemusicpro.player.di.AppContainer

val LocalAppContainer = staticCompositionLocalOf<AppContainer> {
    error("AppContainer not provided")
}
