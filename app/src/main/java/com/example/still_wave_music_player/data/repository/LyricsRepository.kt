package com.example.still_wave_music_player.data.repository

import android.content.Context
import android.util.Log
import android.util.LruCache
import com.example.still_wave_music_player.data.model.LyricsUiState
import com.example.still_wave_music_player.data.model.Song
import com.example.still_wave_music_player.data.remote.BetterLyricsApi
import com.example.still_wave_music_player.data.remote.KuGouApi
import com.example.still_wave_music_player.data.remote.LrcRedApi
import com.example.still_wave_music_player.data.remote.LrclibApi
import com.example.still_wave_music_player.data.remote.LyricsOvhApi
import com.example.still_wave_music_player.data.remote.NeteaseApi
import com.example.still_wave_music_player.data.model.LyricLine
import com.example.still_wave_music_player.utils.LrcParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Repository pengelola lirik lagu.
 *
 * Urutan sumber: LRCLIB, lalu NetEase (cadangan tersinkron), lalu lyrics.ovh (cadangan terakhir,
 * hanya lirik biasa) bila belum ada lirik sama sekali.
 *
 * Aturan cache (inti perbaikan):
 * - Tersinkron dan instrumental disimpan tanpa batas waktu.
 * - Lirik biasa (tidak tersinkron) kedaluwarsa agar nanti dicoba lagi mencari versi tersinkron.
 * - "Tidak ditemukan" kedaluwarsa agar dicoba lagi.
 * - Error jaringan/server TIDAK PERNAH disimpan sebagai "tidak ada lirik"
 *   (hanya jeda singkat di memori agar server tidak dibanjiri permintaan).
 */
class LyricsRepository(private val context: Context) {

    companion object {
        private const val TAG = "MusikPlayer"
        private const val MEMORY_CACHE_SIZE = 100

        private const val PLAIN_TTL_MS = 12L * 60 * 60 * 1000        // 12 jam
        private const val PLAIN_RETRY_TTL_MS = 30L * 60 * 1000       // 30 menit bila ada sumber yang gagal
        private const val NOT_FOUND_TTL_MS = 6L * 60 * 60 * 1000     // 6 jam
        private const val ERROR_COOLDOWN_MS = 60L * 1000             // 1 menit

        const val SOURCE_LRCLIB = "LRCLIB"
        const val SOURCE_NETEASE = "NetEase"
        const val SOURCE_OVH = "lyrics.ovh"

        @Volatile
        private var instance: LyricsRepository? = null

        fun getInstance(context: Context): LyricsRepository {
            return instance ?: synchronized(this) {
                instance ?: LyricsRepository(context.applicationContext).also { instance = it }
            }
        }
    }

    /** Hasil baca cache berkas beserta status kedaluwarsanya. */
    private data class CachedLyrics(val state: LyricsUiState, val expired: Boolean)

    // Hanya Synced dan Instrumental yang disimpan di memori (tidak pernah kedaluwarsa)
    private val memoryCache = LruCache<String, LyricsUiState>(MEMORY_CACHE_SIZE)
    private val errorUntil = ConcurrentHashMap<String, Long>()
    private val lyricsDir: File by lazy {
        File(context.cacheDir, "lyrics").apply {
            if (!exists()) mkdirs()
        }
    }

    /**
     * Mengambil lirik untuk lagu yang diberikan.
     */
    suspend fun getLyrics(song: Song): LyricsUiState = withContext(Dispatchers.IO) {
        val key = getCacheKey(song)
        val now = System.currentTimeMillis()

        // 1. Cache memori (hanya hasil permanen)
        memoryCache.get(key)?.let { return@withContext it }

        // 2. Cache berkas
        val cached = readFromDisk(key)
        if (cached != null && !cached.expired) {
            if (cached.state is LyricsUiState.Synced || cached.state is LyricsUiState.Instrumental) {
                memoryCache.put(key, cached.state)
            }
            return@withContext cached.state
        }
        // Cache kedaluwarsa: lirik biasa lama dipertahankan sebagai cadangan bila pengambilan ulang gagal
        val stalePlain = (cached?.state as? LyricsUiState.Plain)

        // 3. Jeda singkat setelah error agar tidak spam server
        val cooldown = errorUntil[key]
        if (cooldown != null && now < cooldown) {
            return@withContext stalePlain ?: LyricsUiState.Error("Server lirik sedang bermasalah. Coba lagi sebentar.")
        }

        // 4. Sumber tersinkron dicari paralel; sumber yang lebih dipercaya dipilih berurutan.
        val newSources = coroutineScope {
            listOf(
                async { withTimeoutOrNull(7_000L) { BetterLyricsApi.fetch(song.title, song.artist, song.album, song.durationMs).getOrNull() } },
                async { withTimeoutOrNull(7_000L) { LrcRedApi.fetch(song.title, song.artist, song.durationMs).getOrNull() } },
                async { withTimeoutOrNull(7_000L) { LrclibApi.fetchLyrics(song.title, song.artist, song.album, song.durationMs).getOrNull()?.let { parseLrcWithBackground(it.syncedLyrics) } } },
                async { withTimeoutOrNull(7_000L) { NeteaseApi.fetchLyrics(song.title, song.artist, song.durationMs).getOrNull()?.let { parseLrcWithBackground(it.syncedLyrics) } } },
                async { withTimeoutOrNull(7_000L) { KuGouApi.fetch(song.title, song.artist, song.durationMs).getOrNull() } }
            ).awaitAll()
        }
        val acceptedNew = newSources.firstNotNullOfOrNull { lines ->
            @Suppress("UNCHECKED_CAST")
            lines?.takeIf { it.isAcceptableFor(song.durationMs) }
        }
        if (acceptedNew != null) {
            val source = when (newSources.indexOfFirst { it === acceptedNew }) {
                0 -> "BetterLyrics"; 1 -> "lrc.red"; 2 -> SOURCE_LRCLIB; 3 -> SOURCE_NETEASE; else -> "KuGou"
            }
            val state = LyricsUiState.Synced(acceptedNew, source)
            // Cache tetap memakai LRC; background vocal sudah direkonstruksi saat dibaca.
            val lrc = acceptedNew.joinToString("\n") { "[${it.timeMs / 60000}:${(it.timeMs % 60000) / 1000}.${(it.timeMs % 1000).toString().padStart(3, '0')}]${it.text}${it.background.orEmpty()}" }
            saveToDisk(key, "synced", null, lrc, source, 0L)
            memoryCache.put(key, state)
            errorUntil.remove(key)
            return@withContext state
        }

        // 5. LRCLIB fallback untuk mempertahankan perilaku lama.
        val lrclib = LrclibApi.fetchLyrics(
            title = song.title,
            artist = song.artist,
            album = song.album,
            durationMs = song.durationMs
        )
        val lrclibResponse = lrclib.getOrNull()
        val lrclibFailed = lrclib.isFailure

        if (lrclibResponse?.instrumental == true) {
            saveToDisk(key, "instrumental", null, null, SOURCE_LRCLIB, 0L)
            memoryCache.put(key, LyricsUiState.Instrumental)
            errorUntil.remove(key)
            return@withContext LyricsUiState.Instrumental
        }

        val lrclibLines = parseLrcWithBackground(lrclibResponse?.syncedLyrics)
        if (lrclibLines.isNotEmpty()) {
            val state = LyricsUiState.Synced(lrclibLines, SOURCE_LRCLIB)
            saveToDisk(key, "synced", lrclibResponse?.plainLyrics, lrclibResponse?.syncedLyrics, SOURCE_LRCLIB, 0L)
            memoryCache.put(key, state)
            errorUntil.remove(key)
            return@withContext state
        }

        // 5. NetEase (cadangan) bila LRCLIB tidak punya versi tersinkron
        val netease = NeteaseApi.fetchLyrics(
            title = song.title,
            artist = song.artist,
            durationMs = song.durationMs
        )
        val neteaseFailed = netease.isFailure
        val neteaseLrc = netease.getOrNull()?.syncedLyrics
        val neteaseLines = parseLrcWithBackground(neteaseLrc)
        if (neteaseLines.isNotEmpty()) {
            val state = LyricsUiState.Synced(neteaseLines, SOURCE_NETEASE)
            saveToDisk(key, "synced", lrclibResponse?.plainLyrics, neteaseLrc, SOURCE_NETEASE, 0L)
            memoryCache.put(key, state)
            errorUntil.remove(key)
            return@withContext state
        }

        // 6. Lirik biasa: dari LRCLIB, atau lyrics.ovh sebagai cadangan terakhir
        var plain = lrclibResponse?.plainLyrics
        var plainSource = SOURCE_LRCLIB
        var ovhFailed = false
        if (plain.isNullOrBlank()) {
            val ovh = LyricsOvhApi.fetchLyrics(
                artist = LrclibApi.cleanArtist(song.artist),
                title = LrclibApi.cleanTitle(song.title)
            )
            ovhFailed = ovh.isFailure
            val ovhText = ovh.getOrNull()
            if (!ovhText.isNullOrBlank()) {
                plain = ovhText
                plainSource = SOURCE_OVH
            }
        }
        if (!plain.isNullOrBlank()) {
            // Bila ada sumber yang gagal, coba lagi lebih cepat untuk mencari versi tersinkron
            val ttl = if (lrclibFailed || neteaseFailed) PLAIN_RETRY_TTL_MS else PLAIN_TTL_MS
            saveToDisk(key, "plain", plain, null, plainSource, now + ttl)
            return@withContext LyricsUiState.Plain(plain, plainSource)
        }

        // 7. Tidak ada hasil. Bedakan "memang tidak ada" dari "sumber gagal dihubungi".
        if (lrclibFailed || neteaseFailed || ovhFailed) {
            errorUntil[key] = now + ERROR_COOLDOWN_MS
            Log.w(TAG, "Lirik gagal dimuat (lrclib=$lrclibFailed, netease=$neteaseFailed, ovh=$ovhFailed)")
            val failed = buildList {
                if (lrclibFailed) add("LRCLIB")
                if (neteaseFailed) add("NetEase")
                if (ovhFailed) add("lyrics.ovh")
            }
            return@withContext stalePlain ?: LyricsUiState.Error(
                failed.joinToString(", ") + " tidak dapat dihubungi."
            )
        }

        saveToDisk(key, "none", null, null, "", now + NOT_FOUND_TTL_MS)
        LyricsUiState.NotFound
    }

    /**
     * Menghapus seluruh cache lirik (memori dan berkas). Dipakai tombol "Hapus cache" di Pengaturan.
     */
    fun clearCache() {
        memoryCache.evictAll()
        errorUntil.clear()
        try {
            lyricsDir.listFiles()?.forEach { it.delete() }
        } catch (e: Exception) {
            Log.w(TAG, "Gagal menghapus cache lirik: ${e.message}")
        }
    }

    private fun parseLrcWithBackground(lrc: String?): List<LyricLine> {
        return LrcParser.parse(lrc).map { line ->
            val match = Regex("""^(.*?)(\\s+(\\([^()]+\\)))$""").matchEntire(line.text)
            if (match == null) line else LyricLine(line.timeMs, match.groupValues[1].trim(), match.groupValues[3].trim())
        }
    }

    private fun List<LyricLine>.isAcceptableFor(durationMs: Long): Boolean {
        if (isEmpty()) return false
        if (durationMs > 0L && last().timeMs > durationMs) return false
        return true
    }

    private fun getCacheKey(song: Song): String {
        val rawKey = song.videoId?.takeIf { it.isNotBlank() } ?: song.id
        return rawKey.replace(Regex("""[^a-zA-Z0-9_\-]"""), "_")
    }

    private fun readFromDisk(key: String): CachedLyrics? {
        val file = File(lyricsDir, "$key.json")
        if (!file.exists()) return null

        return try {
            val json = JSONObject(file.readText(Charsets.UTF_8))
            val now = System.currentTimeMillis()
            // expiresAt tidak ada (cache versi lama) atau 0: permanen untuk synced/instrumental,
            // tetapi dianggap kedaluwarsa untuk plain/none (cache lama kerap berisi hasil keliru).
            val expiresAt = json.optLong("expiresAt", -1L)
            val source = json.optString("source").ifBlank { SOURCE_LRCLIB }

            when (json.optString("type")) {
                "none" -> CachedLyrics(LyricsUiState.NotFound, expired = expiresAt <= 0L || now > expiresAt)
                "instrumental" -> CachedLyrics(LyricsUiState.Instrumental, expired = false)
                "synced" -> {
                    val lines = parseLrcWithBackground(json.optString("syncedLyrics"))
                    if (lines.isNotEmpty()) {
                        CachedLyrics(LyricsUiState.Synced(lines, source), expired = false)
                    } else {
                        null
                    }
                }
                "plain" -> {
                    val plain = json.optString("plainLyrics").takeIf { it.isNotBlank() }
                    if (plain != null) {
                        CachedLyrics(
                            LyricsUiState.Plain(plain, source),
                            expired = expiresAt <= 0L || now > expiresAt
                        )
                    } else {
                        null
                    }
                }
                else -> null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Gagal membaca cache lirik berkas $key: ${e.message}")
            null
        }
    }

    private fun saveToDisk(
        key: String,
        type: String,
        plainLyrics: String?,
        syncedLyrics: String?,
        source: String,
        expiresAt: Long
    ) {
        try {
            val file = File(lyricsDir, "$key.json")
            val json = JSONObject().apply {
                put("type", type)
                put("source", source)
                put("expiresAt", expiresAt)
                if (!plainLyrics.isNullOrBlank()) put("plainLyrics", plainLyrics)
                if (!syncedLyrics.isNullOrBlank()) put("syncedLyrics", syncedLyrics)
            }
            file.writeText(json.toString(), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.w(TAG, "Gagal menulis cache lirik berkas $key: ${e.message}")
        }
    }
}