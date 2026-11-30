package com.example.still_wave_music_player.utils

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.still_wave_music_player.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Helper blur box yang dipakai bersama oleh ArtistScreen (hero/foot artis) dan
 * PlayerScreen (latar blur sampul).
 *
 * Rumus di file ini identik dengan versi yang sebelumnya privat di ArtistScreen.kt;
 * pemindahan hanya untuk menghindari duplikasi, bukan perubahan perilaku.
 */

fun boxBlurH(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
    val div = 2 * r + 1
    for (y in 0 until h) {
        val row = y * w
        var sum = src[row] * (r + 1)
        for (i in 1..r) sum += src[row + minOf(i, w - 1)]
        for (x in 0 until w) {
            dst[row + x] = sum / div
            sum += src[row + minOf(x + r + 1, w - 1)] - src[row + maxOf(x - r, 0)]
        }
    }
}

fun boxBlurV(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
    val div = 2 * r + 1
    for (x in 0 until w) {
        var sum = src[x] * (r + 1)
        for (i in 1..r) sum += src[minOf(i, h - 1) * w + x]
        for (y in 0 until h) {
            dst[y * w + x] = sum / div
            sum += src[minOf(y + r + 1, h - 1) * w + x] - src[maxOf(y - r, 0) * w + x]
        }
    }
}

fun gaussianish(channel: IntArray, w: Int, h: Int, sigma: Float): IntArray {
    val passes = 3
    val ideal = sqrt(12f * sigma * sigma / passes + 1f)
    var lower = floor(ideal).toInt()
    if (lower % 2 == 0) lower--
    lower = lower.coerceAtLeast(1)
    val upper = lower + 2
    val mIdeal = (12f * sigma * sigma - passes * lower * lower - 4f * passes * lower - 3f * passes) /
            (-4f * lower - 4f)
    val m = mIdeal.roundToInt().coerceIn(0, passes)
    var a = channel.copyOf()
    val b = IntArray(channel.size)
    for (i in 0 until passes) {
        val size = if (i < m) lower else upper
        val r = (size - 1) / 2
        if (r < 1) continue
        boxBlurH(a, b, w, h, r)
        boxBlurV(b, a, w, h, r)
    }
    return a
}

/**
 * Latar blur untuk layar pemutar.
 *
 * Sampul dikecilkan ke [WORK_PX], di-blur dengan box blur beberapa lintasan, lalu digambar
 * diperbesar memenuhi layar. Murah dan hasilnya sama di semua versi Android (tidak memakai
 * RenderEffect / Modifier.blur beradius besar).
 */
data class ArtworkBackdrop(
    val image: ImageBitmap,
    /** Luminance rata-rata 0..1, dipakai untuk menentukan kuat overlay gelap. */
    val luminance: Float,
    /** Warna aksen terang dari sampul, untuk campuran warna artis/progress. */
    val accent: Color
)

object ArtworkBackdropLoader {
    private const val WORK_PX = 56
    private const val CACHE_ENTRIES = 6
    private const val SATURATION = 1.15f

    private val cache = LruCache<String, ArtworkBackdrop>(CACHE_ENTRIES)

    /** Cek cache tanpa I/O, supaya frame pertama tidak berkedip. */
    fun getCached(songId: String): ArtworkBackdrop? = cache.get(songId)

    suspend fun load(context: Context, song: Song): ArtworkBackdrop? =
        withContext(Dispatchers.Default) {
            cache.get(song.id)?.let { return@withContext it }

            val source = AlbumArtLoader.loadAlbumArt(context, song, 256) ?: return@withContext null
            val raw = runCatching { source.asAndroidBitmap() }.getOrNull() ?: return@withContext null
            val bitmap = if (raw.config == Bitmap.Config.HARDWARE) {
                raw.copy(Bitmap.Config.ARGB_8888, false) ?: return@withContext null
            } else raw
            if (bitmap.width <= 0 || bitmap.height <= 0) return@withContext null

            val side = minOf(bitmap.width, bitmap.height)
            val square = Bitmap.createBitmap(
                bitmap,
                (bitmap.width - side) / 2,
                (bitmap.height - side) / 2,
                side,
                side
            )
            val small = Bitmap.createScaledBitmap(square, WORK_PX, WORK_PX, true)

            val w = small.width
            val h = small.height
            val px = IntArray(w * h)
            small.getPixels(px, 0, w, 0, 0, w, h)

            var luminanceSum = 0f
            var sumR = 0f
            var sumG = 0f
            var sumB = 0f
            for (i in px.indices) {
                val c = px[i]
                val a = (c ushr 24) and 0xFF
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF

                val lum = (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f
                luminanceSum += lum
                sumR += r
                sumG += g
                sumB += b

                val r2 = ((lum * 255f) + (r - lum * 255f) * SATURATION).toInt().coerceIn(0, 255)
                val g2 = ((lum * 255f) + (g - lum * 255f) * SATURATION).toInt().coerceIn(0, 255)
                val b2 = ((lum * 255f) + (b - lum * 255f) * SATURATION).toInt().coerceIn(0, 255)
                px[i] = (a shl 24) or (r2 shl 16) or (g2 shl 8) or b2
            }

            val count = px.size.toFloat()
            val hsv = FloatArray(3)
            android.graphics.Color.RGBToHSV(
                (sumR / count).roundToInt().coerceIn(0, 255),
                (sumG / count).roundToInt().coerceIn(0, 255),
                (sumB / count).roundToInt().coerceIn(0, 255),
                hsv
            )
            hsv[1] = hsv[1].coerceIn(0.30f, 0.80f)
            hsv[2] = hsv[2].coerceIn(0.55f, 0.90f)
            val accent = Color(
                android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], hsv[2]))
            )

            val blurred = blurArgb(px, w, h, radius = 7, passes = 3)
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.setPixels(blurred, 0, w, 0, 0, w, h)

            val result = ArtworkBackdrop(
                image = out.asImageBitmap(),
                luminance = (luminanceSum / count).coerceIn(0f, 1f),
                accent = accent
            )
            cache.put(song.id, result)
            result
        }

    private fun blurArgb(src: IntArray, w: Int, h: Int, radius: Int, passes: Int): IntArray {
        val a = IntArray(src.size)
        val r = IntArray(src.size)
        val g = IntArray(src.size)
        val b = IntArray(src.size)
        for (i in src.indices) {
            val c = src[i]
            a[i] = (c ushr 24) and 0xFF
            r[i] = (c shr 16) and 0xFF
            g[i] = (c shr 8) and 0xFF
            b[i] = c and 0xFF
        }

        var ra = a
        var rr = r
        var rg = g
        var rb = b
        repeat(passes) {
            ra = blurChannel(ra, w, h, radius)
            rr = blurChannel(rr, w, h, radius)
            rg = blurChannel(rg, w, h, radius)
            rb = blurChannel(rb, w, h, radius)
        }

        val out = IntArray(src.size)
        for (i in src.indices) {
            out[i] = (ra[i] shl 24) or (rr[i] shl 16) or (rg[i] shl 8) or rb[i]
        }
        return out
    }

    private fun blurChannel(src: IntArray, w: Int, h: Int, radius: Int): IntArray {
        val tmp = IntArray(src.size)
        val dst = IntArray(src.size)
        boxBlurH(src, tmp, w, h, radius)
        boxBlurV(tmp, dst, w, h, radius)
        return dst
    }
}
