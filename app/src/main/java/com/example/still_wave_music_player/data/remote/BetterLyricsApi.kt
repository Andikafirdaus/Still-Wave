package com.example.still_wave_music_player.data.remote

import com.example.still_wave_music_player.data.model.LyricLine
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL

object BetterLyricsApi {
    private const val ENDPOINT = "https://lyrics-api.boidu.dev/getLyrics"
    private const val USER_AGENT = "StillWavePlayer/1.0 (https://github.com/bitchord)"

    suspend fun fetch(title: String, artist: String, album: String?, durationMs: Long): Result<List<LyricLine>> = runCatching {
        val params = buildList {
            add("s=${enc(title)}")
            add("a=${enc(artist)}")
            if (durationMs > 0L) add("d=${durationMs / 1000L}")
            if (!album.isNullOrBlank()) add("al=${enc(album)}")
        }.joinToString("&")
        val body = get("$ENDPOINT?$params")
        val ttml = unwrapTtml(body) ?: error("BetterLyrics returned no TTML")
        TtmlParser.parse(ttml).also { require(it.isNotEmpty()) }
    }

    private fun unwrapTtml(body: String): String? {
        val trimmed = body.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (trimmed.startsWith("<")) return trimmed.takeIf { it.contains("<tt", ignoreCase = true) }
        val json = runCatching { JSONObject(trimmed) }.getOrNull() ?: return null
        return findTtml(json)
    }

    private fun findTtml(value: Any?): String? = when (value) {
        is String -> value.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
            .takeIf { it.contains("<tt", ignoreCase = true) }
        is JSONObject -> value.keys().asSequence().mapNotNull { findTtml(value.opt(it)) }.firstOrNull()
        else -> null
    }

    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 7000
        c.readTimeout = 7000
        c.setRequestProperty("User-Agent", USER_AGENT)
        c.setRequestProperty("Accept", "application/json, text/plain, */*")
        return try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally { c.disconnect() }
    }
}
