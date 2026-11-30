package com.example.still_wave_music_player.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.still_wave_music_player.data.model.Song
import com.example.still_wave_music_player.ui.theme.Background
import com.example.still_wave_music_player.ui.theme.Surface
import com.example.still_wave_music_player.ui.theme.SurfaceHigh
import com.example.still_wave_music_player.ui.theme.TextMuted
import com.example.still_wave_music_player.ui.theme.TextPrimary
import com.example.still_wave_music_player.ui.theme.TextSecondary
import java.io.File

/**
 * Sampul penuh selebar layar (Full-Width Hero) bergaya album:
 * - Bentuk kotak/persegi (aspectRatio 1f) tanpa sudut melengkung di batas atas dan bawah.
 * - Efek parallax saat digulir.
 * - Scrim gelap (gradient scrim) di bagian bawah agar teks judul dan info terbaca kontras.
 * - Judul besar di tengah bawah dan baris info di bawah judul.
 */
@Composable
fun PlaylistHeroCover(
    title: String,
    info: String,
    scrollOffset: Int,
    cover: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .graphicsLayer {
                // Efek parallax konsisten dengan AlbumScreen
                translationY = scrollOffset * 0.5f
            }
    ) {
        // Konten sampul utama (persegi, full width)
        cover()

        // Scrim gradient gelap di bagian bawah agar teks selalu terbaca kontras
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.4f),
                            Background
                        ),
                        startY = 300f,
                        endY = 1000f
                    )
                )
        )

        // Teks Judul Besar & Informasi Playlist di bagian bawah sampul
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                ),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (info.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = info,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSecondary
                    ),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Baris tombol aksi bergaya album:
 * - Tombol Acak bulat (56dp) di kiri berlatar SurfaceHigh.
 * - Tombol Putar bulat besar (64dp) di kanan berlatar TextPrimary.
 */
@Composable
fun PlaylistActionButtons(
    songsEmpty: Boolean,
    onShuffle: () -> Unit,
    onPlay: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Tombol Acak (Kiri, Bulat 56dp)
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(SurfaceHigh)
                .clickable(enabled = !songsEmpty, onClick = onShuffle),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = AppIcons.Shuffle,
                contentDescription = "Acak",
                tint = if (!songsEmpty) TextPrimary else TextMuted,
                modifier = Modifier.size(24.dp)
            )
        }

        // Tombol Putar (Kanan, Bulat Besar 64dp)
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(if (!songsEmpty) TextPrimary else SurfaceHigh)
                .clickable(enabled = !songsEmpty, onClick = onPlay),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = AppIcons.Play,
                contentDescription = "Putar",
                tint = if (!songsEmpty) Background else TextMuted,
                modifier = Modifier
                    .size(32.dp)
                    .offset(x = 2.dp)
            )
        }
    }
}

/**
 * Bilah atas (Top Bar) melayang di atas LazyColumn bergaya album:
 * - Tombol kembali di kiri.
 * - Judul playlist muncul saat halaman digulir.
 * - Menu titik tiga di kanan dengan aksi kustom atau daftar aksi.
 */
@Composable
fun PlaylistTopBar(
    title: String,
    isCollapsed: Boolean,
    onBack: () -> Unit,
    menuActions: List<Pair<String, () -> Unit>> = emptyList(),
    menuContent: (@Composable () -> Unit)? = null
) {
    val topBarColor by animateColorAsState(
        targetValue = if (isCollapsed) Background else Color.Transparent,
        label = "topBarColor"
    )
    val titleAlpha by animateFloatAsState(
        targetValue = if (isCollapsed) 1f else 0f,
        label = "titleAlpha"
    )
    var showMenu by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(topBarColor)
            .statusBarsPadding()
            .height(56.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.size(44.dp)
        ) {
            Icon(
                imageVector = AppIcons.ArrowBack,
                contentDescription = "Kembali",
                tint = TextPrimary
            )
        }

        // Judul Playlist di Top Bar yang muncul saat di-scroll
        Text(
            text = title,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp)
                .alpha(titleAlpha),
            color = TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        if (menuContent != null || menuActions.isNotEmpty()) {
            Box {
                IconButton(
                    onClick = { showMenu = true },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.MoreVert,
                        contentDescription = "Opsi",
                        tint = TextPrimary
                    )
                }

                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    modifier = Modifier.background(Surface)
                ) {
                    if (menuContent != null) {
                        menuContent()
                    } else {
                        menuActions.forEach { (label, action) ->
                            DropdownMenuItem(
                                text = { Text(label, color = TextPrimary) },
                                onClick = {
                                    showMenu = false
                                    action()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Sampul playlist lokal cerdas:
 * 1. Jika ada sampul kustom, tampilkan foto kustom dengan ContentScale.Crop dan Alignment.TopCenter.
 * 2. Jika tidak ada dan playlist kosong, tampilkan blok warna SurfaceHigh dengan ikon AppIcons.Library.
 * 3. Jika hanya 1 lagu, tampilkan sampul lagu pertama penuh.
 * 4. Jika 2–3 lagu, susun kolase 2x2 yang rapi tanpa crash.
 * 5. Jika 4+ lagu, kolase 2x2 dari 4 lagu pertama yang berbeda.
 */
@Composable
fun PlaylistCollageCover(
    coverUri: String?,
    songs: List<Song>,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SurfaceHigh),
        contentAlignment = Alignment.Center
    ) {
        when {
            // 1. Sampul kustom pengguna
            !coverUri.isNullOrBlank() -> {
                AsyncImage(
                    model = File(coverUri),
                    contentDescription = "Sampul daftar putar",
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize()
                )
            }
            // 2. Playlist kosong
            songs.isEmpty() -> {
                Icon(
                    imageVector = AppIcons.Library,
                    contentDescription = "Daftar putar kosong",
                    tint = TextMuted,
                    modifier = Modifier.size(72.dp)
                )
            }
            // 3. Hanya 1 lagu
            songs.size == 1 -> {
                AlbumArt(
                    song = songs[0],
                    shape = RoundedCornerShape(0.dp),
                    modifier = Modifier.fillMaxSize(),
                    sizeDp = 260.dp
                )
            }
            // 4. Kolase 2x2 untuk 2, 3, atau 4+ lagu
            else -> {
                val slots = when (songs.size) {
                    2 -> listOf(songs[0], songs[1], songs[0], songs[1])
                    3 -> listOf(songs[0], songs[1], songs[2], songs[0])
                    else -> songs.take(4)
                }
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            AlbumArt(
                                song = slots[0],
                                shape = RoundedCornerShape(0.dp),
                                modifier = Modifier.fillMaxSize(),
                                sizeDp = 130.dp
                            )
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            AlbumArt(
                                song = slots[1],
                                shape = RoundedCornerShape(0.dp),
                                modifier = Modifier.fillMaxSize(),
                                sizeDp = 130.dp
                            )
                        }
                    }
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            AlbumArt(
                                song = slots[2],
                                shape = RoundedCornerShape(0.dp),
                                modifier = Modifier.fillMaxSize(),
                                sizeDp = 130.dp
                            )
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            AlbumArt(
                                song = slots[3],
                                shape = RoundedCornerShape(0.dp),
                                modifier = Modifier.fillMaxSize(),
                                sizeDp = 130.dp
                            )
                        }
                    }
                }
            }
        }
    }
}
