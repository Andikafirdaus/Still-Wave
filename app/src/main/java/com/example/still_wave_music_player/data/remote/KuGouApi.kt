package com.example.still_wave_music_player.data.remote

import com.example.still_wave_music_player.data.model.LyricLine
import com.example.still_wave_music_player.utils.LrcParser
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.abs

object KuGouApi {
    private const val TOLERANCE_SECONDS = 8

    @OptIn(ExperimentalEncodingApi::class)
    suspend fun fetch(title: String, artist: String, durationMs: Long = 0L): Result<List<LyricLine>> = runCatching {
        val query = URLEncoder.encode("$title $artist", "UTF-8")
        val search = JSONObject(get("https://mobileservice.kugou.com/api/v3/search/song?version=9108&plat=0&pagesize=8&showtype=0&keyword=$query"))
        val songs = search.optJSONObject("data")?.optJSONArray("info") ?: return@runCatching emptyList()
        val wanted = (durationMs / 1000L).toInt()
        for (i in 0 until songs.length()) {
            val song = songs.optJSONObject(i) ?: continue
            val seconds = song.optInt("duration", song.optInt("timelength", 0) / 1000)
            if (wanted > 0 && seconds > 0 && abs(seconds - wanted) > TOLERANCE_SECONDS) continue
            val hash = song.optString("hash").ifBlank { song.optString("FileHash") }
            if (hash.isBlank()) continue
            val lyrics = JSONObject(get("https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&hash=$hash"))
                .optJSONArray("candidates") ?: continue
            for (j in 0 until lyrics.length()) {
                val candidate = lyrics.optJSONObject(j) ?: continue
                val id = candidate.optString("id")
                val accessKey = candidate.optString("accesskey")
                if (id.isBlank() || accessKey.isBlank()) continue
                val downloaded = JSONObject(get("https://lyrics.kugou.com/download?ver=1&client=pc&fmt=lrc&charset=utf8&accesskey=${enc(accessKey)}&id=${enc(id)}"))
                val encoded = downloaded.optString("content")
                if (encoded.isBlank()) continue
                val lrc = Base64.decode(encoded).decodeToString()
                val lines = LrcParser.parse(lrc)
                if (lines.isNotEmpty()) return@runCatching lines
            }
        }
        emptyList()
    }
    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")
    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 7000; c.readTimeout = 7000
        c.setRequestProperty("User-Agent", "StillWavePlayer/1.0 (https://github.com/bitchord)")
        c.setRequestProperty("Accept", "application/json, text/plain, */*")
        return try { if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}"); c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } } finally { c.disconnect() }
    }
}
