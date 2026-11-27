package com.offlinemusicpro.player.core.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Always-dark, true-black theme. [accent] is a parameter so the custom-theme
 * feature (accent picker, Stage 12) only has to pass a different colour.
 */
@Composable
fun OfflineMusicTheme(
    accent: Color = AmoledColors.Accent,
    accentSecondary: Color = AmoledColors.AccentSecondary,
    content: @Composable () -> Unit,
) {
    val scheme = darkColorScheme(
        primary = accent,
        onPrimary = Color.White,
        primaryContainer = accent.copy(alpha = 0.25f),
        onPrimaryContainer = Color.White,
        secondary = accentSecondary,
        onSecondary = Color.Black,
        background = AmoledColors.Black,
        onBackground = AmoledColors.TextPrimary,
        surface = AmoledColors.Black,
        onSurface = AmoledColors.TextPrimary,
        surfaceVariant = AmoledColors.Card,
        onSurfaceVariant = AmoledColors.TextSecondary,
        surfaceContainerLowest = AmoledColors.Black,
        surfaceContainerLow = AmoledColors.Surface,
        surfaceContainer = AmoledColors.Surface,
        surfaceContainerHigh = AmoledColors.Card,
        surfaceContainerHighest = AmoledColors.CardHigh,
        outline = AmoledColors.Divider,
        outlineVariant = AmoledColors.Divider,
    )
    MaterialTheme(colorScheme = scheme, typography = AppTypography, content = content)
}
