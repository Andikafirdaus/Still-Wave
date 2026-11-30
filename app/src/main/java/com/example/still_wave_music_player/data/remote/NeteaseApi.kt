package com.example.still_wave_music_player.data.remote

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs

/**
 * Data respons dari API NetEase.
 * [syncedLyrics] berisi teks LRC bercap waktu (dari field "lrc" NetEase).
 */
data class NeteaseResponse(
    val instrumental: Boolean = false,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null
)

/**
 * Hasil dari operasi NetEase API.
 * - Found: lirik tersinkron berhasil didapat
 * - NotFound: lagu/lirik memang tidak ada
 * - Error: gangguan jaringan atau server (jangan di-cache sebagai "tidak ada")
 */
sealed interface NeteaseResult {
    data object NotFound : NeteaseResult
    data class Error(val message: String? = null) : NeteaseResult
    data class Found(val response: NeteaseResponse) : NeteaseResult
}

/**
 * Klien API untuk mengambil lirik tersinkron dari NetEase Music (https://music.163.com).
 *
 * CATATAN: ini API tidak resmi, jadi hanya dipakai sebagai cadangan dan bisa berhenti
 * bekerja sewaktu-waktu.
 *
 * Alur: (1) search "judul artis", (2) pilih kandidat yang judul, artis, dan durasinya cocok,
 * (3) ambil lirik lewat /api/song/lyric?id=..., (4) terima hanya yang benar-benar bercap waktu.
 */
object NeteaseApi {
    private const val TAG = "NetEase"
    private const val SEARCH_URL = "https://music.163.com/api/search/get/web"
    private const val LYRIC_URL = "https://music.163.com/api/song/lyric"
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
    private const val TIMEOUT_MS = 10_000
    private const val DURATION_TOLERANCE_SECONDS = 5
    private const val MAX_LYRIC_FETCHES = 3

    private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{N}]""")
    private val TIMESTAMP_REGEX = Regex("""\[\d{1,2}:\d{2}""")

    // Kompatibel dengan pemanggil lama
    fun cleanArtist(artist: String): String = LrclibApi.cleanArtist(artist)
    fun cleanTitle(title: String): String = LrclibApi.cleanTitle(title)

    private fun normalize(text: String): String =
        NON_ALNUM_REGEX.replace(text.lowercase(Locale.ROOT), "")

    private fun looselyMatches(a: String, b: String): Boolean {
        val x = normalize(a)
        val y = normalize(b)
        if (x.isEmpty() || y.isEmpty()) return false
        return x == y || x.contains(y) || y.contains(x)
    }

    private data class Candidate(val id: Long, val name: String, val diff: Int)

    suspend fun fetchLyricsOrdered(
        title: String,
        artist: String,
        durationMs: Long
    ): NeteaseResult = withContext(Dispatchers.IO) {
        val cleanedTitle = cleanTitle(title)
        val primaryArtist = cleanArtist(artist)
        val wantedSeconds = if (durationMs > 0L) (durationMs / 1000L).toInt() else 0

        if (cleanedTitle.isEmpty()) return@withContext NeteaseResult.NotFound

        try {
            val candidates = search(cleanedTitle, primaryArtist, wantedSeconds)
            if (candidates.isEmpty()) {
                Log.d(TAG, "Tidak ada kandidat yang cocok untuk '$cleanedTitle' / '$primaryArtist'")
                return@withContext NeteaseResult.NotFound
            }

            var lastError: Exception? = null
            for (candidate in candidates.take(MAX_LYRIC_FETCHES)) {
                try {
                    val lrc = fetchLrc(candidate.id)
                    if (lrc != null) {
                        Log.d(TAG, "Lirik tersinkron dipilih: id=${candidate.id}, '${candidate.name}', selisih=${candidate.diff}s")
                        return@withContext NeteaseResult.Found(NeteaseResponse(syncedLyrics = lrc))
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Gagal mengambil lirik id=${candidate.id}: ${e.message}")
                    lastError = e
                }
            }
            if (lastError != null) NeteaseResult.Error(lastError.message) else NeteaseResult.NotFound
        } catch (e: Exception) {
            Log.w(TAG, "NetEase gagal: ${e.message}")
            NeteaseResult.Error(e.message)
        }
    }

    /** Pembungkus: success(response) / success(null) = tidak ada / failure = gangguan. */
    suspend fun fetchLyrics(
        title: String,
        artist: String,
        durationMs: Long
    ): Result<NeteaseResponse?> {
        return when (val result = fetchLyricsOrdered(title, artist, durationMs)) {
            is NeteaseResult.Found -> Result.success(result.response)
            is NeteaseResult.NotFound -> Result.success(null)
            is NeteaseResult.Error -> Result.failure(IOException(result.message ?: "NetEase error"))
        }
    }

    private fun getJson(urlString: String): JSONObject {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Referer", "https://music.163.com/")
        }
        try {
            val code = conn.responseCode
            if (code != 200) throw IOException("NetEase HTTP $code")
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }

    /** Kandidat yang lolos filter judul, artis, dan durasi, diurutkan dari selisih durasi terkecil. */
    private fun search(title: String, artist: String, wantedSeconds: Int): List<Candidate> {
        val query = "$title $artist".trim()
        val url = "$SEARCH_URL?s=${URLEncoder.encode(query, "UTF-8")}&type=1&offset=0&total=true&limit=8"
        val songs = getJson(url).optJSONObject("result")?.optJSONArray("songs") ?: return emptyList()

        val result = mutableListOf<Candidate>()
        for (i in 0 until songs.length()) {
            val song = songs.optJSONObject(i) ?: continue
            val id = song.optLong("id", 0L)
            val name = song.optString("name")
            if (id <= 0L || !looselyMatches(name, title)) continue

            if (artist.isNotEmpty()) {
                val artists = song.optJSONArray("artists") ?: song.optJSONArray("ar")
                var artistOk = false
                if (artists != null) {
                    for (j in 0 until artists.length()) {
                        val n = artists.optJSONObject(j)?.optString("name").orEmpty()
                        if (looselyMatches(n, artist)) { artistOk = true; break }
                    }
                }
                if (!artistOk) continue
            }

            val songMs = song.optLong("duration", song.optLong("dt", 0L))
            val diff = if (wantedSeconds > 0 && songMs > 0L) {
                abs((songMs / 1000L).toInt() - wantedSeconds)
            } else {
                0
            }
            if (wantedSeconds > 0 && songMs > 0L && diff > DURATION_TOLERANCE_SECONDS) continue

            result.add(Candidate(id, name, diff))
        }
        return result.sortedBy { it.diff }
    }

    /** Teks LRC bercap waktu, atau null bila lagu ini tidak punya lirik tersinkron. */
    private fun fetchLrc(songId: Long): String? {
        val json = getJson("$LYRIC_URL?id=$songId&lv=1&kv=1&tv=-1")
        val lrc = json.optJSONObject("lrc")?.optString("lyric").orEmpty()
        return lrc.takeIf { it.isNotBlank() && TIMESTAMP_REGEX.containsMatchIn(it) }
    }
}