package com.example.still_wave_music_player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.still_wave_music_player.data.local.Playlist
import com.example.still_wave_music_player.data.model.Song
import com.example.still_wave_music_player.ui.theme.SurfaceHigh
import com.example.still_wave_music_player.ui.theme.TextMuted
import com.example.still_wave_music_player.ui.theme.TextSecondary
import java.io.File

/**
 * Menentukan warna isi (teks/ikon) yang terbaca baik di atas warna latar [background].
 *
 * Menggunakan [Color.luminance] dengan ambang 0.5: latar gelap/jenuh menghasilkan
 * teks putih, latar terang (mis. kuning "Bahagia") menghasilkan teks hitam pekat.
 * Hasilnya konsisten di tema terang maupun gelap karena tidak bergantung pada tema.
 */
fun contentColorFor(background: Color): Color {
    // Perhitungan luminansi manual (relatif ke standar sRGB, bobot NTSC)
    // karena Compose versi ini tidak menyediakan Color.luminance().
    val r: Float = background.red
    val g: Float = background.green
    val b: Float = background.blue
    val luminance = 0.299f * r + 0.587f * g + 0.114f * b
    return if (luminance < 0.5f) {
        Color(0xFFF5F5F7)
    } else {
        Color(0xFF111114)
    }
}

/**
 * Satu sumber kebenaran untuk gambar sampul sebuah daftar putar.
 *
 * Prioritas:
 * 1) sampul custom pengguna bila [Playlist.coverUri] ada dan filenya masih tersedia,
 * 2) bila tidak ada, sampul lagu pertama [firstSong],
 * 3) bila playlist kosong / lagu pertama tanpa sampul, placeholder.
 *
 * Semua layar yang menampilkan thumbnail playlist WAJIB memakai [playlistCoverSource]
 * agar thumbnail ikut berubah setelah pengguna mengganti sampul.
 */
sealed interface PlaylistCoverSource {
    /** Sampul custom pengguna (path file lokal). */
    data class Custom(val path: String) : PlaylistCoverSource

    /** Sampul lagu pertama playlist. */
    object FromFirstSong : PlaylistCoverSource

    /** Playlist kosong / lagu pertama tanpa sampul: placeholder. */
    object Placeholder : PlaylistCoverSource
}

/**
 * Menentukan sumber gambar sampul playlist sesuai aturan prioritas di atas.
 */
fun playlistCoverSource(playlist: Playlist, firstSong: Song?): PlaylistCoverSource {
    val customPath = playlist.coverUri
    if (!customPath.isNullOrBlank()) {
        val file = File(customPath)
        if (file.exists() && file.length() > 0L) {
            return PlaylistCoverSource.Custom(customPath)
        }
    }
    val thumb = firstSong?.thumbnailUrl
    if (!thumb.isNullOrBlank()) {
        return PlaylistCoverSource.FromFirstSong
    }
    return PlaylistCoverSource.Placeholder
}

/**
 * Komponen gambar sampul playlist: sampul custom > sampul lagu pertama > placeholder.
 * Ukuran ditentukan oleh [modifier]; [shape] untuk sudut membulat.
 */
@Composable
fun PlaylistCoverImage(
    source: PlaylistCoverSource,
    firstSong: Song? = null,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    sizeDp: Dp = 160.dp
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(SurfaceHigh),
        contentAlignment = Alignment.Center
    ) {
        when (source) {
            is PlaylistCoverSource.Custom -> {
                val file = remember(source.path) { File(source.path) }
                AsyncImage(
                    model = file,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            PlaylistCoverSource.FromFirstSong -> {
                val song = firstSong
                if (song != null) {
                    AlbumArt(
                        song = song,
                        modifier = Modifier.fillMaxSize(),
                        shape = shape,
                        sizeDp = sizeDp
                    )
                } else {
                    Icon(
                        imageVector = AppIcons.Library,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }

            PlaylistCoverSource.Placeholder -> {
                Icon(
                    imageVector = AppIcons.Library,
                    contentDescription = null,
                    tint = TextMuted,
                    modifier = Modifier.size(40.dp)
                )
            }
        }
    }
}

/**
 * Thumbnail playlist: menghitung sumber via [playlistCoverSource] lalu
 * merender [PlaylistCoverImage]. Pakai di semua tempat yang menampilkan
 * thumbnail daftar putar.
 */
@Composable
fun PlaylistThumbnail(
    playlist: Playlist,
    firstSong: Song? = null,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    sizeDp: Dp = 160.dp
) {
    val source = remember(playlist.coverUri, firstSong?.thumbnailUrl) {
        playlistCoverSource(playlist, firstSong)
    }
    PlaylistCoverImage(
        source = source,
        firstSong = firstSong,
        modifier = modifier,
        shape = shape,
        sizeDp = sizeDp
    )
}