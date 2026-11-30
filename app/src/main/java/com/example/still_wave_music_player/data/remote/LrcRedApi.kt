package com.example.still_wave_music_player.data.remote

import com.example.still_wave_music_player.data.model.LyricLine
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs

object LrcRedApi {
    suspend fun fetch(title: String, artist: String, durationMs: Long = 0L): Result<List<LyricLine>> = runCatching {
        val array = parseArray(get("https://lrc.red/search.json?q=${URLEncoder.encode("$title $artist", "UTF-8")}"))
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val candidateTitle = item.optString("title").ifBlank { item.optString("name") }
            val candidateArtist = item.optString("artist").ifBlank { item.optString("artistName") }
            val candidateDuration = item.optDouble("duration", 0.0)
            if (candidateTitle.isNotBlank() && !sameTitle(candidateTitle, title)) continue
            if (candidateArtist.isNotBlank() && !sameArtist(candidateArtist, artist)) continue
            if (durationMs > 0L && candidateDuration > 0.0 && abs(candidateDuration - durationMs / 1000.0) > 3.0) continue
            val isrc = item.optString("isrc").ifBlank { item.optString("ISRC") }.replace("-", "").uppercase(Locale.ROOT)
            if (!Regex("[A-Z]{2}[A-Z0-9]{3}\\d{7}").matches(isrc)) continue
            val lines = TtmlParser.parse(get("https://lrc.red/s/$isrc.ttml"))
            if (lines.isNotEmpty()) return@runCatching lines
        }
        emptyList()
    }
    private fun parseArray(body: String): JSONArray = runCatching { JSONArray(body) }
        .getOrElse { org.json.JSONObject(body).optJSONArray("results") ?: JSONArray() }
    private fun norm(s: String) = s.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]"), "")
    private fun sameTitle(a: String, b: String) = norm(a) == norm(b) || norm(a).contains(norm(b)) || norm(b).contains(norm(a))
    private fun sameArtist(a: String, b: String) = norm(a).contains(norm(b)) || norm(b).contains(norm(a))
    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 7000; c.readTimeout = 7000
        c.setRequestProperty("User-Agent", "StillWavePlayer/1.0 (https://github.com/bitchord)")
        c.setRequestProperty("Accept", "application/json, text/plain, */*")
        return try { if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}"); c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } } finally { c.disconnect() }
    }
}
