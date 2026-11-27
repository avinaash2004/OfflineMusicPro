package com.offlinemusicpro.player

import android.app.Application
import com.offlinemusicpro.player.di.AppContainer

class OfflineMusicApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
