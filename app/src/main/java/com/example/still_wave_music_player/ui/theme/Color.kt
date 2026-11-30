package com.example.still_wave_music_player.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Data class penyimpan token warna aplikasi Still Wave.
 */
data class AppColors(
    val background: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val onAccent: Color,
    val error: Color = Color(0xFFCF6679),
    val errorContainer: Color = Color(0xFF3B1E22),
    val errorBorder: Color = Color(0xFF6B2B31),
    val onErrorContainer: Color = Color(0xFFFFB4AB),
    val glassBorder: Color = border,
    val glassHighlight: Color = Color(0x14FFFFFF),
    val isDark: Boolean = true
)

/**
 * Skema warna tema gelap (nilai default bawaan aplikasi).
 */
val DarkAppColors = AppColors(
    background = Color(0xFF0C0C0E),
    surface = Color(0xFF151518),
    surfaceHigh = Color(0xFF1E1E22),
    border = Color(0x1AFFFFFF),
    textPrimary = Color(0xFFF5F5F7),
    textSecondary = Color(0xFF9A9AA3),
    textMuted = Color(0xFF6B6B73),
    accent = Color(0xFFFFFFFF),
    onAccent = Color(0xFF0C0C0E),
    error = Color(0xFFCF6679),
    errorContainer = Color(0xFF3B1E22),
    errorBorder = Color(0xFF6B2B31),
    onErrorContainer = Color(0xFFFFB4AB),
    glassBorder = Color(0x1AFFFFFF),
    glassHighlight = Color(0x14FFFFFF),
    isDark = true
)

/**
 * Skema warna tema terang (cermin monokrom dari tema gelap).
 */
val LightAppColors = AppColors(
    background = Color(0xFFFFFFFF),
    surface = Color(0xFFF4F4F6),
    surfaceHigh = Color(0xFFE8E8EC),
    border = Color(0x1A000000), // Hitam 10%
    textPrimary = Color(0xFF111114),
    textSecondary = Color(0xFF5E5E66),
    textMuted = Color(0xFF8A8A92),
    accent = Color(0xFF111114), // Hitam solid
    onAccent = Color(0xFFFFFFFF), // Putih solid di atas aksen hitam
    error = Color(0xFFB00020),
    errorContainer = Color(0xFFFDE8E8),
    errorBorder = Color(0xFFF8B4B4),
    onErrorContainer = Color(0xFF600010),
    glassBorder = Color(0x1A000000),
    glassHighlight = Color(0x14000000),
    isDark = false
)

/**
 * CompositionLocal penyedia token warna aktif.
 */
val LocalAppColors = staticCompositionLocalOf { DarkAppColors }

// ─── Token Warna Composable ───────────────────────────────────────────────────

val Background: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.background

val Surface: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.surface

val SurfaceHigh: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.surfaceHigh

val Border: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.border

val TextPrimary: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.textPrimary

val TextSecondary: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.textSecondary

val TextMuted: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.textMuted

val Accent: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.accent

val OnAccent: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.onAccent

val Error: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.error

val ErrorContainer: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.errorContainer

val ErrorBorder: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.errorBorder

val OnErrorContainer: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.onErrorContainer

val GlassBorder: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.glassBorder

val GlassHighlight: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalAppColors.current.glassHighlight
