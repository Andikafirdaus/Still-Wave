package com.example.still_wave_music_player.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.still_wave_music_player.ui.navigation.Screen
import com.example.still_wave_music_player.ui.theme.Motion
import com.example.still_wave_music_player.ui.theme.TextPrimary
import com.example.still_wave_music_player.ui.theme.TextSecondary

/**
 * Bar navigasi bawah melayang bergaya "Liquid Pill".
 * Didesain ulang untuk kontras maksimal di atas FloatingGlass yang gelap.
 */
@Composable
fun FloatingNavBar(
    currentRoute: String,
    onNavigateToTab: (Screen) -> Unit,
    modifier: Modifier = Modifier
) {
    val capsuleTabs = listOf(
        Pair(Screen.Beranda, AppIcons.Home),
        Pair(Screen.Pustaka, AppIcons.Library),
        Pair(Screen.Together, AppIcons.Group)
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // ── Kapsul Navigasi Utama ───────────────
        FloatingGlass(
            modifier = Modifier
                .weight(1f)
                .height(64.dp),
            shape = RoundedCornerShape(28.dp)
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val tabWidth = maxWidth / 3
                val pillHeight = 46.dp
                val pillWidth = (tabWidth - 16.dp).coerceAtLeast(44.dp)

                val selectedIndex = when (currentRoute) {
                    Screen.Beranda.route -> 0
                    Screen.Pustaka.route -> 1
                    Screen.Together.route -> 2
                    else -> -1
                }

                // Animasi Pil (Liquid Drop)
                if (selectedIndex >= 0) {
                    val animatedIndex by animateFloatAsState(
                        targetValue = selectedIndex.toFloat(),
                        animationSpec = spring(
                            dampingRatio = 0.75f,
                            stiffness = 400f
                        ),
                        label = "pill_translation"
                    )

                    val pillOffsetX = (tabWidth * animatedIndex) + (tabWidth - pillWidth) / 2

                    // Desain Pil Aktif: Gradien yang lebih terlihat di kaca gelap
                    val pillGradient = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.25f), // Lebih terang di atas
                            Color.White.copy(alpha = 0.08f)  // Redup di bawah
                        )
                    )

                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .offset(x = pillOffsetX)
                            .size(width = pillWidth, height = pillHeight)
                            .clip(RoundedCornerShape(20.dp))
                            .background(pillGradient)
                            // Border putih tipis agar pil terlihat 3D
                            .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(20.dp))
                    )
                }

                // Baris ikon
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    capsuleTabs.forEach { (screen, icon) ->
                        val isSelected = currentRoute == screen.route
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.Center
                        ) {
                            BouncyTabButton(
                                icon = icon,
                                contentDescription = screen.title,
                                isSelected = isSelected,
                                onClick = { onNavigateToTab(screen) }
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        // ── Tombol Bulat Terpisah untuk Tab Cari ──────────────────────────────
        val isSearchSelected = currentRoute == Screen.Cari.route

        FloatingGlass(
            modifier = Modifier.size(64.dp),
            shape = CircleShape
        ) {
            if (isSearchSelected) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .align(Alignment.Center)
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.25f),
                                    Color.White.copy(alpha = 0.08f)
                                )
                            )
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                )
            }

            BouncyTabButton(
                icon = AppIcons.Search,
                contentDescription = Screen.Cari.title,
                isSelected = isSearchSelected,
                onClick = { onNavigateToTab(Screen.Cari) },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun BouncyTabButton(
    icon: ImageVector,
    contentDescription: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isPressed by remember { mutableStateOf(false) }

    // Animasi ukuran ikon: Sedikit lebih besar saat aktif
    val iconScale by animateFloatAsState(
        targetValue = if (isPressed) 0.8f else if (isSelected) 1.15f else 1f,
        animationSpec = spring(
            dampingRatio = Motion.Bouncy.dampingRatio,
            stiffness = Motion.Bouncy.stiffness
        ),
        label = "tab_icon_scale"
    )

    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .scale(iconScale)
            .semantics {
                role = Role.Tab
                selected = isSelected
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        tryAwaitRelease()
                        isPressed = false
                    },
                    onTap = { onClick() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            // Ikon aktif: Putih Bersih. Ikon pasif: Abu-abu gelap
            tint = if (isSelected) Color.White else TextSecondary.copy(alpha = 0.5f),
            modifier = Modifier.size(24.dp)
        )
    }
}