package com.example.still_wave_music_player.data.repository

import android.content.Context
import android.util.Log
import android.util.LruCache
import com.example.still_wave_music_player.data.local.AppDatabase
import com.example.still_wave_music_player.data.local.LyricsCache
import com.example.still_wave_music_player.data.local.getSongKey
import com.example.still_wave_music_player.data.model.LyricsUiState
import com.example.still_wave_music_player.data.model.Song
import com.example.still_wave_music_player.data.remote.LrclibApi
import com.example.still_wave_music_player.data.remote.LyricsOvhApi
import com.example.still_wave_music_player.data.remote.YouTubeMusicApi
import com.example.still_wave_music_player.utils.LrcParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Repository pengelola lirik lagu dengan rantai cadangan (fallback chain):
 * 1. LRCLIB (alur bertahap: get tanpa album -> search track & artist -> search query)
 * 2. Lirik polos LRCLIB jika tidak ada versi sinkron
 * 3. YouTube Music (tab lirik browse respon "next") hanya jika LRCLIB tidak memiliki hasil
 * 4. lyrics.ovh (sumber cadangan teks polos pilihan terakhir)
 *
 * Dilengkapi cache memori (LruCache) dan cache persisten Room:
 * - Lirik "none" (tidak ditemukan) kedaluwarsa setelah 24 jam.
 * - Lirik "plain" (polos) kedaluwarsa setelah 24 jam agar dapat dicek ulang versi sinkronnya.
 */
class LyricsRepository(private val context: Context) {

    companion object {
        private const val TAG = "Lirik"
        private const val MEMORY_CACHE_SIZE = 100
        private const val NOT_FOUND_CACHE_EXPIRE_MS = 24 * 60 * 60 * 1000L // 24 jam
        private const val PLAIN_LYRICS_CACHE_EXPIRE_MS = 24 * 60 * 60 * 1000L // 24 jam

        @Volatile
        private var instance: LyricsRepository? = null

        fun getInstance(context: Context): LyricsRepository {
            return instance ?: synchronized(this) {
                instance ?: LyricsRepository(context.applicationContext).also { instance = it }
            }
        }
    }

    private val db = AppDatabase.getDatabase(context)
    private val memoryCache = LruCache<String, LyricsUiState>(MEMORY_CACHE_SIZE)

    /**
     * Membersihkan cache memori dan database Room untuk lirik lagu.
     */
    suspend fun clearCache() = withContext(Dispatchers.IO) {
        memoryCache.evictAll()
        try {
            val count = db.lyricsCacheDao().deleteAll()
            Log.d(TAG, "Cache lirik berhasil dibersihkan ($count baris dihapus dari Room)")
        } catch (e: Exception) {
            Log.w(TAG, "Gagal membersihkan cache lirik Room: ${e.message}")
        }
    }

    /**
     * Mengambil lirik lagu dengan mencoba seluruh rantai sumber secara berurutan.
     * Berhenti di sumber pertama yang berhasil.
     */
    suspend fun getLyrics(song: Song): LyricsUiState = withContext(Dispatchers.IO) {
        val key = song.getSongKey()

        // 1. Cek cache memori
        memoryCache.get(key)?.let {
            Log.d(TAG, "Lirik dimuat dari cache memori: ${song.title}")
            return@withContext it
        }

        var stalePlainLyrics: String? = null

        // 2. Cek cache Room
        val roomCache = try {
            db.lyricsCacheDao().getByKey(key)
        } catch (e: Exception) {
            Log.w(TAG, "Gagal membaca cache Room: ${e.message}")
            null
        }

        if (roomCache != null) {
            val now = System.currentTimeMillis()
            val state = when (roomCache.type) {
                "none" -> {
                    if (now - roomCache.cachedAt > NOT_FOUND_CACHE_EXPIRE_MS) {
                        Log.d(TAG, "Cache Room (none) kedaluwarsa (> 24 jam), mencari kembali: ${song.title}")
                        null
                    } else {
                        Log.d(TAG, "Lirik dari cache Room (tidak ditemukan sebelumnya): ${song.title}")
                        LyricsUiState.NotFound
                    }
                }
                "instrumental" -> {
                    Log.d(TAG, "Lirik dari cache Room (instrumental): ${song.title}")
                    LyricsUiState.Instrumental
                }
                "synced" -> {
                    val lines = LrcParser.parse(roomCache.syncedLyrics.orEmpty())
                    if (lines.isNotEmpty()) {
                        Log.d(TAG, "Lirik dari cache Room (${roomCache.source ?: "synced"}): ${song.title}")
                        LyricsUiState.Synced(lines)
                    } else {
                        val plain = roomCache.plainLyrics?.takeIf { it.isNotBlank() }
                        if (plain != null) {
                            Log.d(TAG, "Lirik dari cache Room (${roomCache.source ?: "plain"}): ${song.title}")
                            LyricsUiState.Plain(plain)
                        } else null
                    }
                }
                "plain" -> {
                    val plain = roomCache.plainLyrics?.takeIf { it.isNotBlank() }
                    if (now - roomCache.cachedAt > PLAIN_LYRICS_CACHE_EXPIRE_MS) {
                        Log.d(TAG, "Cache lirik polos kedaluwarsa (> 24 jam), mencoba mencari versi sinkron kembali: ${song.title}")
                        stalePlainLyrics = plain
                        null // Picu pencarian ulang jaringan
                    } else if (plain != null) {
                        Log.d(TAG, "Lirik dari cache Room (${roomCache.source ?: "plain"}): ${song.title}")
                        LyricsUiState.Plain(plain)
                    } else null
                }
                else -> null
            }

            if (state != null) {
                memoryCache.put(key, state)
                return@withContext state
            }
        }

        // ── SUMBER 1: LRCLIB (Alur terpadu: api/get -> api/search track+artist -> api/search q) ──
        try {
            val lrclibResponse = LrclibApi.fetchLyricsOrdered(
                title = song.title,
                artist = song.artist,
                durationMs = song.durationMs
            ).getOrNull()

            if (lrclibResponse != null) {
                val state = parseLrclibResponse(lrclibResponse)
                if (state != null) {
                    val isSynced = state is LyricsUiState.Synced
                    val sourceLabel = if (isSynced) "lrclib_synced" else "lrclib_plain"
                    Log.d(TAG, "Lirik ditemukan dari LRCLIB ($sourceLabel): ${song.title}")
                    saveLyricsCache(key, state, lrclibResponse.plainLyrics, lrclibResponse.syncedLyrics, sourceLabel)
                    memoryCache.put(key, state)
                    return@withContext state
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Sumber 1 (LRCLIB) gagal: ${e.message}")
        }

        // ── SUMBER 2: Lirik bawaan YouTube Music (hanya jika LRCLIB tidak punya hasil) ──
        val videoId = song.videoId?.takeIf { it.isNotBlank() }
            ?: if (song.id.startsWith("yt_")) song.id.removePrefix("yt_") else null

        if (!videoId.isNullOrBlank()) {
            try {
                Log.d(TAG, "Mencoba sumber cadangan YouTube Music untuk videoId=$videoId: ${song.title}")
                val ytmLyrics = YouTubeMusicApi.fetchLyrics(videoId).getOrNull()
                if (!ytmLyrics.isNullOrBlank()) {
                    Log.d(TAG, "Lirik ditemukan dari YouTube Music: ${song.title}")
                    val state = LyricsUiState.Plain(ytmLyrics)
                    saveLyricsCache(key, state, ytmLyrics, null, "youtube_music")
                    memoryCache.put(key, state)
                    return@withContext state
                } else {
                    Log.d(TAG, "YouTube Music tidak memiliki lirik untuk ${song.title}")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Sumber 2 (YouTube Music) gagal: ${e.message}")
            }
        }

        // ── SUMBER 3: lyrics.ovh (Pilihan terakhir teks polos) ───────────────────
        try {
            val primaryArtist = LrclibApi.cleanArtist(song.artist)
            val normalizedTitle = LrclibApi.cleanTitle(song.title)
            Log.d(TAG, "Mencoba sumber cadangan lyrics.ovh: artist='$primaryArtist', title='$normalizedTitle'")
            val ovhLyrics = LyricsOvhApi.fetchLyrics(primaryArtist, normalizedTitle).getOrNull()

            if (!ovhLyrics.isNullOrBlank()) {
                Log.d(TAG, "Lirik ditemukan dari lyrics.ovh: ${song.title}")
                val state = LyricsUiState.Plain(ovhLyrics)
                saveLyricsCache(key, state, ovhLyrics, null, "lyrics_ovh")
                memoryCache.put(key, state)
                return@withContext state
            } else {
                Log.d(TAG, "lyrics.ovh tidak menemukan lirik untuk '${song.title}' oleh '$primaryArtist'")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Sumber 3 (lyrics.ovh) gagal: ${e.message}")
        }

        // ── Jika semua sumber jaringan gagal tapi ada lirik polos lama di cache Room ──
        if (stalePlainLyrics != null) {
            Log.d(TAG, "Semua sumber jaringan gagal mencari lirik sinkron baru, mempertahankan lirik polos lama: ${song.title}")
            val state = LyricsUiState.Plain(stalePlainLyrics)
            memoryCache.put(key, state)
            return@withContext state
        }

        // ── Semua sumber gagal: simpan status none di cache Room ───────────────
        Log.d(TAG, "Lirik tidak ditemukan di semua sumber: ${song.title}")
        val notFoundState = LyricsUiState.NotFound
        saveLyricsCache(key, notFoundState, null, null, "none")
        memoryCache.put(key, notFoundState)
        notFoundState
    }

    private fun parseLrclibResponse(response: com.example.still_wave_music_player.data.remote.LrclibResponse): LyricsUiState? {
        return when {
            response.instrumental -> LyricsUiState.Instrumental
            !response.syncedLyrics.isNullOrBlank() -> {
                val lines = LrcParser.parse(response.syncedLyrics)
                if (lines.isNotEmpty()) {
                    LyricsUiState.Synced(lines)
                } else if (!response.plainLyrics.isNullOrBlank()) {
                    LyricsUiState.Plain(response.plainLyrics)
                } else null
            }
            !response.plainLyrics.isNullOrBlank() -> LyricsUiState.Plain(response.plainLyrics)
            else -> null
        }
    }

    private suspend fun saveLyricsCache(
        key: String,
        state: LyricsUiState,
        plainLyrics: String?,
        syncedLyrics: String?,
        source: String
    ) {
        val type = when (state) {
            is LyricsUiState.Synced -> "synced"
            is LyricsUiState.Plain -> "plain"
            is LyricsUiState.Instrumental -> "instrumental"
            is LyricsUiState.NotFound, is LyricsUiState.Loading -> "none"
        }
        try {
            db.lyricsCacheDao().insert(
                LyricsCache(
                    songKey = key,
                    type = type,
                    plainLyrics = plainLyrics,
                    syncedLyrics = syncedLyrics,
                    source = source,
                    cachedAt = System.currentTimeMillis()
                )
            )
        } catch (e: Exception) {
            Log.w(TAG, "Gagal menyimpan cache lirik ke Room: ${e.message}")
        }
    }
}
