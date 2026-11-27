package com.offlinemusicpro.player.core.common

/**
 * Screens layered on top of the single Songs tab. They are reached from the
 * player, context menus or Settings; none of them is a bottom-navigation tab.
 */
sealed interface Screen {
    data object NowPlaying : Screen
    data object Settings : Screen
    data object Equalizer : Screen
    data object Visualizer : Screen
    data class Trimmer(val songUri: String? = null) : Screen
    data object Duplicates : Screen
}
