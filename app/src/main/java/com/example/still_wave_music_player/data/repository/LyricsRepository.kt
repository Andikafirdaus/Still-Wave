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
 * 1. LRCLIB (metode standar)
 * 2. LRCLIB (judul & artis dibersihkan secara agresif + pencarian durasi)
 * 3. YouTube Music (tab lirik browse respon "next")
 * 4. lyrics.ovh (sumber cadangan teks polos)
 *
 * Dilengkapi cache memori (LruCache) dan cache persisten Room (termasuk status "tidak ditemukan" selama 24 jam).
 */
class LyricsRepository(private val context: Context) {

    companion object {
        private const val TAG = "Lirik"
        private const val MEMORY_CACHE_SIZE = 100
        private const val NOT_FOUND_CACHE_EXPIRE_MS = 24 * 60 * 60 * 1000L // 24 jam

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

        // 2. Cek cache Room
        val roomCache = try {
            db.lyricsCacheDao().getByKey(key)
        } catch (e: Exception) {
            Log.w(TAG, "Gagal membaca cache Room: ${e.message}")
            null
        }

        if (roomCache != null) {
            val state = when (roomCache.type) {
                "none" -> {
                    val now = System.currentTimeMillis()
                    if (now - roomCache.cachedAt > NOT_FOUND_CACHE_EXPIRE_MS) {
                        // Cache kadaluwarsa, coba ambil kembali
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
                    if (plain != null) {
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

        // ── SUMBER 1: LRCLIB (Metode standar) ──────────────────────────
        try {
            val res1 = LrclibApi.fetchLyrics(
                title = song.title,
                artist = song.artist,
                album = song.album,
                durationMs = song.durationMs
            ).getOrNull()

            if (res1 != null) {
                val state = parseLrclibResponse(res1)
                if (state != null) {
                    Log.d(TAG, "Lirik ditemukan dari LRCLIB (metode ada): ${song.title}")
                    saveLyricsCache(key, state, res1.plainLyrics, res1.syncedLyrics, "lrclib")
                    memoryCache.put(key, state)
                    return@withContext state
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Sumber 1 (LRCLIB) gagal: ${e.message}")
        }

        // ── SUMBER 2: LRCLIB (Judul & Artis dibersihkan agresif + pencarian) ────
        try {
            val res2 = LrclibApi.fetchLyricsCleaned(
                title = song.title,
                artist = song.artist,
                album = song.album,
                durationMs = song.durationMs
            ).getOrNull()

            if (res2 != null) {
                val state = parseLrclibResponse(res2)
                if (state != null) {
                    Log.d(TAG, "Lirik ditemukan dari LRCLIB (dibersihkan): ${song.title}")
                    saveLyricsCache(key, state, res2.plainLyrics, res2.syncedLyrics, "lrclib_cleaned")
                    memoryCache.put(key, state)
                    return@withContext state
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Sumber 2 (LRCLIB dibersihkan) gagal: ${e.message}")
        }

        // ── SUMBER 3: Lirik bawaan YouTube Music (browse lirik via next) ─────────
        val videoId = song.videoId?.takeIf { it.isNotBlank() }
            ?: if (song.id.startsWith("yt_")) song.id.removePrefix("yt_") else null

        if (!videoId.isNullOrBlank()) {
            try {
                val ytmLyrics = YouTubeMusicApi.fetchLyrics(videoId).getOrNull()
                if (!ytmLyrics.isNullOrBlank()) {
                    Log.d(TAG, "Lirik ditemukan dari YouTube Music: ${song.title}")
                    val state = LyricsUiState.Plain(ytmLyrics)
                    saveLyricsCache(key, state, ytmLyrics, null, "youtube_music")
                    memoryCache.put(key, state)
                    return@withContext state
                }
            } catch (e: Exception) {
                Log.w(TAG, "Sumber 3 (YouTube Music) gagal: ${e.message}")
            }
        }

        // ── SUMBER 4: lyrics.ovh (Pilihan terakhir teks polos) ───────────────────
        try {
            val cleanedArtist = LrclibApi.cleanArtistAggressive(song.artist)
            val cleanedTitle = LrclibApi.cleanTitleAggressive(song.title)
            val ovhLyrics = LyricsOvhApi.fetchLyrics(cleanedArtist, cleanedTitle).getOrNull()

            if (!ovhLyrics.isNullOrBlank()) {
                Log.d(TAG, "Lirik ditemukan dari lyrics.ovh: ${song.title}")
                val state = LyricsUiState.Plain(ovhLyrics)
                saveLyricsCache(key, state, ovhLyrics, null, "lyrics_ovh")
                memoryCache.put(key, state)
                return@withContext state
            }
        } catch (e: Exception) {
            Log.w(TAG, "Sumber 4 (lyrics.ovh) gagal: ${e.message}")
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
