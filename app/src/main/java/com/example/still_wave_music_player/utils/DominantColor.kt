package com.example.still_wave_music_player.utils

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.still_wave_music_player.data.model.Song
import com.example.still_wave_music_player.ui.theme.DarkAppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Utilitas untuk mengekstrak dan menggelapkan warna dominan sampul album.
 */
object DominantColorCalculator {
    private val colorCache = LruCache<String, Color>(100)

    suspend fun getDominantColor(context: Context, song: Song): Color = withContext(Dispatchers.IO) {
        val cached = colorCache.get(song.id)
        if (cached != null) {
            return@withContext cached
        }

        var bitmap: Bitmap? = null

        val imageUri: Any? = when {
            song.thumbnailUrl?.startsWith("http") == true -> song.thumbnailUrl
            !song.contentUri.isNullOrBlank() -> Uri.parse(song.contentUri)
            song.albumId > 0L -> ContentUris.withAppendedId(
                Uri.parse("content://media/external/audio/albumart"),
                song.albumId
            )
            else -> null
        }

        if (imageUri != null) {
            try {
                val loader = ImageLoader(context)
                val request = ImageRequest.Builder(context)
                    .data(imageUri)
                    .allowHardware(false)
                    .size(128, 128)
                    .build()
                val result = loader.execute(request)
                if (result is SuccessResult) {
                    bitmap = (result.drawable as? BitmapDrawable)?.bitmap
                }
            } catch (e: Exception) {
                // Abaikan kesalahan pemuatan Coil
            }
        }

        if (bitmap == null) {
            try {
                val imageBitmap = AlbumArtLoader.loadAlbumArt(context, song, 128)
                bitmap = imageBitmap?.asAndroidBitmap()
            } catch (e: Exception) {
                // Abaikan kesalahan pemuatan lokal
            }
        }

        if (bitmap == null) {
            colorCache.put(song.id, DarkAppColors.background)
            return@withContext DarkAppColors.background
        }

        val palette = try {
            Palette.from(bitmap).generate()
        } catch (e: Exception) {
            null
        }

        val swatch = palette?.dominantSwatch
            ?: palette?.vibrantSwatch
            ?: palette?.mutedSwatch
            ?: palette?.swatches?.maxByOrNull { it.population }

        if (swatch == null) {
            colorCache.put(song.id, DarkAppColors.background)
            return@withContext DarkAppColors.background
        }

        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(swatch.rgb, hsl)

        // Batasi saturasi maks 0.55 dan lightness maks 0.25 (rentang 0.22 - 0.28)
        hsl[1] = hsl[1].coerceAtMost(0.55f)
        hsl[2] = hsl[2].coerceAtMost(0.25f)

        var finalColorInt = ColorUtils.HSLToColor(hsl)

        // Pastikan rasio kontras terhadap teks putih minimal 7:1
        while (ColorUtils.calculateContrast(android.graphics.Color.WHITE, finalColorInt) < 7.0 && hsl[2] > 0.05f) {
            hsl[2] -= 0.02f
            finalColorInt = ColorUtils.HSLToColor(hsl)
        }

        val resultColor = Color(finalColorInt)
        colorCache.put(song.id, resultColor)
        resultColor
    }
}
