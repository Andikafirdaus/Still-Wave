package com.example.still_wave_music_player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Permukaan "kaca gelap" (Opaque Dark Glass) tanpa blur.
 * Didesain ulang agar navbar tidak "nyaru" (menyatu) dengan background.
 *
 * Karakter visual:
 * 1. Warna dasar gelap pekat (Hitam/Abu gelap) dengan opacity 95% agar konten di belakang tidak mengganggu.
 * 2. Gradien tipis dari atas ke bawah untuk memberi kesan 3D melengkung.
 * 3. Border tipis putih transparan sebagai pemisah (rim light).
 * 4. Bayangan tebal (Drop shadow) agar benar-benar terlihat melayang.
 */
@Composable
fun FloatingGlass(
    shape: Shape = RoundedCornerShape(28.dp),
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    // 1. Warna dasar kaca gelap (Solid namun sedikit transparan)
    // Menggunakan warna Dark Gray/Charcoal agar menyatu dengan tema gelap aplikasi
    val baseColor = Color(0xFF1E1E1E)

    // Gradien tipis untuk efek 3D kaca melengkung
    val glassGradient = Brush.verticalGradient(
        colors = listOf(
            baseColor.copy(alpha = 0.98f), // Atas lebih solid
            baseColor.copy(alpha = 0.85f)  // Bawah sedikit lebih tembus cahaya
        )
    )

    // 2. Border tipis untuk memisahkan dari background
    val borderGradient = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.25f), // Garis atas (highlight)
            Color.White.copy(alpha = 0.05f)  // Garis bawah (samar)
        )
    )

    Box(
        modifier = modifier
            // Bayangan tebal agar melayang
            .shadow(
                elevation = 20.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.8f),
                spotColor = Color.Black.copy(alpha = 0.8f)
            )
            .clip(shape)
            // Lapisan Kaca Gelap
            .background(glassGradient)
            // Border Kaca
            .border(width = 1.dp, brush = borderGradient, shape = shape)
            // Efek kilau (Glossy highlight) tipis di garis paling atas
            .drawWithContent {
                drawContent()
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.6f),
                            Color.Transparent
                        )
                    ),
                    start = Offset(0f, 1f),
                    end = Offset(size.width, 1f),
                    strokeWidth = 1.5f
                )
            },
        content = content
    )
}