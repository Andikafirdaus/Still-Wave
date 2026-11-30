package com.example.still_wave_music_player.data.remote

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Klien API untuk mengambil lirik lagu dari lyrics.ovh (sumber cadangan terakhir).
 * Semua koneksi berjalan di Dispatchers.IO dengan batas waktu (timeout) 10 detik.
 */
object LyricsOvhApi {
    private const val TAG = "Lirik"
    private const val BASE_URL = "https://api.lyrics.ovh/v1"
    private const val TIMEOUT_MS = 10_000

    suspend fun fetchLyrics(artist: String, title: String): Result<String?> = withContext(Dispatchers.IO) {
        val trimmedArtist = artist.trim()
        val trimmedTitle = title.trim()
        if (trimmedArtist.isEmpty() || trimmedTitle.isEmpty()) {
            return@withContext Result.success(null)
        }

        try {
            val encodedArtist = URLEncoder.encode(trimmedArtist, "UTF-8").replace("+", "%20")
            val encodedTitle = URLEncoder.encode(trimmedTitle, "UTF-8").replace("+", "%20")
            val urlString = "$BASE_URL/$encodedArtist/$encodedTitle"

            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("User-Agent", "StillWavePlayer/1.0")
            }

            val responseCode = conn.responseCode
            if (responseCode == 404) {
                return@withContext Result.success(null)
            }
            if (responseCode != 200) {
                // Gangguan server: jangan dianggap "lirik tidak ada"
                return@withContext Result.failure(IOException("lyrics.ovh HTTP $responseCode"))
            }

            val jsonStr = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(jsonStr)
            val lyrics = json.optString("lyrics").trim().takeIf { it.isNotEmpty() }
            Result.success(lyrics)
        } catch (e: Exception) {
            Log.w(TAG, "Gagal mengambil lirik dari lyrics.ovh: ${e.message}")
            Result.failure(e)
        }
    }
}