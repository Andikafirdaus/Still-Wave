package com.example.still_wave_music_player.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.example.still_wave_music_player.ui.theme.LocalAppColors
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow

/**
 * Liquid glass ala BitChord — Kyant0/backdrop.
 *
 * Kuncinya BUKAN gradient warna: permukaan kaca merekam UI yang ada di
 * belakangnya (lihat [com.kyant.backdrop.backdrops.LayerBackdrop] yang dipasang
 * di AppRoot), lalu menggambar rekaman itu kembali dengan pipeline
 * colorControls -> blur -> lens, ditimpa tint tipis + rim [Highlight].
 *
 * Syarat: RenderEffect butuh Android 12 (API 31), lens shader butuh API 33.
 */

/** Blur backdrop butuh RenderEffect — Android 12 ke atas. */
fun isGlassSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * Warna ikon/teks di atas kaca. Kaca menampilkan apa pun yang ada di
 * belakangnya, jadi warna tema biasa tidak punya jangkar yang pasti:
 * hitam di tema terang, putih di tema gelap — sama seperti BitChord.
 */
@Composable
fun glassContentColor(): Color =
    if (LocalAppColors.current.isDark) Color.White else Color(0xFF101013)

/**
 * Permukaan kaca.
 *
 * @param backdrop rekaman halaman di belakang permukaan ini. Kalau null
 *   (API < 31 atau belum dipasang), jatuh ke isian semi-transparan tanpa blur.
 */
@Composable
fun FloatingGlass(
    backdrop: Backdrop? = null,
    shape: Shape = RoundedCornerShape(28.dp),
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = LocalAppColors.current.isDark

    if (enabled && backdrop != null && isGlassSupported()) {
        val density = LocalDensity.current
        val blurPx = with(density) { 10.dp.toPx() }
        val refractionPx = with(density) { 18.dp.toPx() }

        // Tint hanya 38-52%: sisanya konten di belakang yang menembus blur.
        // Alpha tinggi (0.9) adalah kesalahan sebelumnya — hasilnya pil pekat.
        val surfaceTint = if (isDark) {
            Color(0xFF111114).copy(alpha = 0.38f)
        } else {
            Color(0xFFFFFFFF).copy(alpha = 0.52f)
        }

        Box(
            modifier = modifier.drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    // Saturasi dinaikkan supaya artwork di belakang tetap "hidup"
                    colorControls(saturation = 1.6f)
                    blur(blurPx)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        // Pembiasan tepi lensa — ini yang bikin terasa seperti kaca
                        lens(
                            refractionHeight = refractionPx,
                            refractionAmount = refractionPx,
                            depthEffect = true,
                            chromaticAberration = true
                        )
                    }
                },
                highlight = { Highlight.Default },
                shadow = { Shadow.Default },
                onDrawSurface = { drawRect(surfaceTint) }
            ),
            content = content
        )
    } else {
        // Fallback API < 31: tetap semi-transparan, tanpa blur/lens.
        Box(
            modifier = modifier
                .clip(shape)
                .background(
                    if (isDark) Color(0xFF1C1C1E).copy(alpha = 0.92f)
                    else Color(0xFFFFFFFF).copy(alpha = 0.92f)
                )
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = if (isDark) 0.16f else 0.55f),
                    shape = shape
                ),
            content = content
        )
    }
}