package com.example.still_wave_music_player.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * Tema utama aplikasi Still Wave dengan dukungan tema Gelap dan Terang.
 */
@Composable
fun StillwavemusicplayerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val appColors = if (darkTheme) DarkAppColors else LightAppColors

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary              = appColors.accent,
            onPrimary            = appColors.onAccent,
            primaryContainer     = appColors.surfaceHigh,
            onPrimaryContainer   = appColors.textPrimary,
            secondary            = appColors.accent,
            onSecondary          = appColors.onAccent,
            secondaryContainer   = appColors.surface,
            onSecondaryContainer = appColors.textPrimary,
            tertiary             = appColors.surfaceHigh,
            onTertiary           = appColors.textPrimary,
            tertiaryContainer    = appColors.surface,
            onTertiaryContainer  = appColors.textPrimary,
            background           = appColors.background,
            onBackground         = appColors.textPrimary,
            surface              = appColors.surface,
            onSurface            = appColors.textPrimary,
            surfaceVariant       = appColors.surfaceHigh,
            onSurfaceVariant     = appColors.textSecondary,
            outline              = appColors.textMuted,
            outlineVariant       = appColors.border,
            error                = appColors.error,
            onError              = appColors.onAccent,
            errorContainer       = appColors.errorContainer,
            onErrorContainer     = appColors.onErrorContainer,
        )
    } else {
        lightColorScheme(
            primary              = appColors.accent,
            onPrimary            = appColors.onAccent,
            primaryContainer     = appColors.surfaceHigh,
            onPrimaryContainer   = appColors.textPrimary,
            secondary            = appColors.accent,
            onSecondary          = appColors.onAccent,
            secondaryContainer   = appColors.surface,
            onSecondaryContainer = appColors.textPrimary,
            tertiary             = appColors.surfaceHigh,
            onTertiary           = appColors.textPrimary,
            tertiaryContainer    = appColors.surface,
            onTertiaryContainer  = appColors.textPrimary,
            background           = appColors.background,
            onBackground         = appColors.textPrimary,
            surface              = appColors.surface,
            onSurface            = appColors.textPrimary,
            surfaceVariant       = appColors.surfaceHigh,
            onSurfaceVariant     = appColors.textSecondary,
            outline              = appColors.textMuted,
            outlineVariant       = appColors.border,
            error                = appColors.error,
            onError              = appColors.onAccent,
            errorContainer       = appColors.errorContainer,
            onErrorContainer     = appColors.onErrorContainer,
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val insetsController = WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightStatusBars = !darkTheme
                insetsController.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalAppColors provides appColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography  = Typography,
            content     = content
        )
    }
}