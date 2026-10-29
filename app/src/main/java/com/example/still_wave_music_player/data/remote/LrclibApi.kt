package com.example.still_wave_music_player.data.remote

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs

/**
 * Data respons dari API LRCLIB.
 */
data class LrclibResponse(
    val instrumental: Boolean = false,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null
)

/**
 * Data kandidat dari hasil pencarian LRCLIB.
 */
data class LrclibCandidate(
    val id: Long = 0,
    val trackName: String,
    val artistName: String,
    val albumName: String? = null,
    val durationSeconds: Int = 0,
    val instrumental: Boolean = false,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null
)

/**
 * Klien API untuk mengambil lirik lagu dari LRCLIB (https://lrclib.net).
 */
object LrclibApi {
    private const val TAG = "Lirik"
    private const val BASE_URL = "https://lrclib.net/api"
    private const val USER_AGENT = "StillWavePlayer/1.0"
    private const val TIMEOUT_MS = 10_000
    private const val DURATION_TOLERANCE_SECONDS = 8

    /**
     * Normalisasi nama artis: mengambil HANYA artis utama.
     * Memotong pada tanda ",", "&", " x ", "feat.", "ft.", "with", ";", "/".
     * Menghapus embel-embel seperti " - Topic", "VEVO", dan teks dalam kurung.
     */
    fun cleanArtist(artist: String): String {
        var cleaned = artist
        cleaned = cleaned.replace(Regex("""\s*-\s*Topic\b""", RegexOption.IGNORE_CASE), "")
        cleaned = cleaned.replace(Regex("""\bVEVO\b""", RegexOption.IGNORE_CASE), "")
        cleaned = cleaned.replace(Regex("""[\(\[].*?[\)\]]"""), "")

        // Potong pada pemisah kolaborasi untuk mengambil HANYA artis utama
        val splitRegex = Regex("""\s*(?:,|&|\s+[xX]\s+|\s+(?:feat\.?|ft\.?|featuring)\b|\s+with\b|;|\/)\s*""", RegexOption.IGNORE_CASE)
        val parts = cleaned.split(splitRegex)
        val primary = parts.firstOrNull { it.isNotBlank() } ?: cleaned

        return primary.replace(Regex("""\s+"""), " ").trim()
    }

    fun cleanArtistAggressive(artist: String): String = cleanArtist(artist)

    /**
     * Normalisasi judul lagu: membuang "(Official ...)", "- Remastered ...", "[...]", "feat. ...", dsb.
     * Huruf besar/kecil diabaikan saat pembersihan.
     */
    fun cleanTitle(title: String): String {
        var cleaned = title
        // 1. Buang teks dalam tanda kurung siku [...] sepenuhnya
        cleaned = cleaned.replace(Regex("""\[.*?\]"""), "")
        // 2. Buang teks dalam tanda kurung biasa yang memuat official, video, audio, lyrics, lirik, mv, hd, remaster, live, feat, ft, dsb.
        cleaned = cleaned.replace(
            Regex("""\(.*?(?:official|video|audio|lyrics?|lirik|mv|hd|remaster(?:ed)?|live|feat\.?|ft\.?|featuring).*?\)""", RegexOption.IGNORE_CASE),
            ""
        )
        // 3. Buang bagian setelah " - " yang berisi tahun, remaster, live, official, dsb.
        cleaned = cleaned.replace(
            Regex("""\s*-\s*.*?(?:remaster(?:ed)?|live|official|\b\d{4}\b).*$""", RegexOption.IGNORE_CASE),
            ""
        )
        // 4. Buang feat./ft./featuring beserta kelanjutannya
        cleaned = cleaned.replace(
            Regex("""\s+(?:feat\.?|ft\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE),
            ""
        )
        // 5. Bersihkan spasi ganda
        cleaned = cleaned.replace(Regex("""\s+"""), " ")
        return cleaned.trim()
    }

    fun cleanTitleAggressive(title: String): String = cleanTitle(title)

    private fun simplifyText(text: String): String {
        return text.replace(Regex("""[^a-zA-Z0-9\s]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .lowercase(Locale.ROOT)
    }

    private fun isTitleMatch(candidateTitle: String, targetTitle: String): Boolean {
        val s1 = simplifyText(cleanTitle(candidateTitle))
        val s2 = simplifyText(cleanTitle(targetTitle))
        if (s1.isEmpty() || s2.isEmpty()) return false
        return s1 == s2 || s1.contains(s2) || s2.contains(s1)
    }

    /**
     * Mengambil lirik lagu dari LRCLIB dengan alur bertahap:
     * (a) api/get dengan artis utama + judul + durasi tanpa album
     * (b) api/search dengan track_name dan artist_name utama
     * (c) api/search dengan q="artis utama judul"
     *
     * Dari semua kandidat: utamakan yang syncedLyrics-nya tidak kosong,
     * pilih durasi terdekat dengan toleransi 8 detik, dan cocokkan judul tanpa membedakan huruf besar/kecil.
     * Jika tidak ada lirik sinkron, kembalikan versi polos LRCLIB terbaik jika ada.
     */
    suspend fun fetchLyricsOrdered(
        title: String,
        artist: String,
        durationMs: Long
    ): Result<LrclibResponse?> = withContext(Dispatchers.IO) {
        val primaryArtist = cleanArtist(artist)
        val normalizedTitle = cleanTitle(title)
        val durationSeconds = if (durationMs > 0L) (durationMs / 1000L).toInt() else 0

        Log.d(
            TAG,
            "Memulai pencarian LRCLIB: judul='$normalizedTitle' (asli='$title'), " +
                "artis='$primaryArtist' (asli='$artist'), durasi=${durationSeconds}s"
        )

        if (normalizedTitle.isEmpty() || primaryArtist.isEmpty()) {
            Log.d(TAG, "Pencarian LRCLIB dibatalkan: judul atau artis kosong setelah normalisasi")
            return@withContext Result.success(null)
        }

        var plainFallback: LrclibCandidate? = null

        // ── (a) api/get dengan artis utama + judul + durasi TANPA album ──
        try {
            Log.d(TAG, "[Langkah a] Mencoba /api/get: track_name='$normalizedTitle', artist_name='$primaryArtist', duration=${durationSeconds}s (tanpa album)")
            val candA = executeGetRequest(normalizedTitle, primaryArtist, durationSeconds)
            if (candA != null) {
                val hasSynced = !candA.syncedLyrics.isNullOrBlank()
                Log.d(
                    TAG,
                    "[Langkah a] /api/get berhasil: trackName='${candA.trackName}', artistName='${candA.artistName}', " +
                        "durasi=${candA.durationSeconds}s, synced=$hasSynced"
                )
                if (hasSynced) {
                    Log.d(TAG, "[Langkah a] Lirik sinkron ditemukan dari /api/get untuk '$normalizedTitle'")
                    return@withContext Result.success(
                        LrclibResponse(
                            instrumental = candA.instrumental,
                            plainLyrics = candA.plainLyrics,
                            syncedLyrics = candA.syncedLyrics
                        )
                    )
                } else if (!candA.plainLyrics.isNullOrBlank() || candA.instrumental) {
                    Log.d(TAG, "[Langkah a] /api/get hanya memiliki lirik polos/instrumental, disimpan sebagai cadangan polos")
                    plainFallback = candA
                }
            } else {
                Log.d(TAG, "[Langkah a] /api/get tidak menemukan hasil (404/null)")
            }
        } catch (e: Exception) {
            Log.w(TAG, "[Langkah a] Error pada /api/get: ${e.message}")
        }

        // ── (b) api/search dengan track_name dan artist_name utama ──
        try {
            Log.d(TAG, "[Langkah b] Mencoba /api/search: track_name='$normalizedTitle', artist_name='$primaryArtist'")
            val candidatesB = executeSearchByTrackAndArtist(normalizedTitle, primaryArtist)
            Log.d(TAG, "[Langkah b] Jumlah hasil dari /api/search (track_name + artist_name): ${candidatesB.size}")

            val (bestSyncedB, bestPlainB) = evaluateCandidates(
                candidates = candidatesB,
                targetTitle = normalizedTitle,
                targetDurationSeconds = durationSeconds,
                stepTag = "Langkah b"
            )

            if (bestSyncedB != null) {
                Log.d(
                    TAG,
                    "[Langkah b] Lirik sinkron terbaik dipilih: id=${bestSyncedB.id}, track='${bestSyncedB.trackName}', " +
                        "durasi=${bestSyncedB.durationSeconds}s"
                )
                return@withContext Result.success(
                    LrclibResponse(
                        instrumental = bestSyncedB.instrumental,
                        plainLyrics = bestSyncedB.plainLyrics,
                        syncedLyrics = bestSyncedB.syncedLyrics
                    )
                )
            }

            if (plainFallback == null && bestPlainB != null) {
                plainFallback = bestPlainB
            }
        } catch (e: Exception) {
            Log.w(TAG, "[Langkah b] Error pada /api/search: ${e.message}")
        }

        // ── (c) api/search dengan q="artis utama judul" ──
        try {
            val query = "$primaryArtist $normalizedTitle".trim()
            Log.d(TAG, "[Langkah c] Mencoba /api/search: q='$query'")
            val candidatesC = executeSearchByQuery(query)
            Log.d(TAG, "[Langkah c] Jumlah hasil dari /api/search?q: ${candidatesC.size}")

            val (bestSyncedC, bestPlainC) = evaluateCandidates(
                candidates = candidatesC,
                targetTitle = normalizedTitle,
                targetDurationSeconds = durationSeconds,
                stepTag = "Langkah c"
            )

            if (bestSyncedC != null) {
                Log.d(
                    TAG,
                    "[Langkah c] Lirik sinkron terbaik dipilih: id=${bestSyncedC.id}, track='${bestSyncedC.trackName}', " +
                        "durasi=${bestSyncedC.durationSeconds}s"
                )
                return@withContext Result.success(
                    LrclibResponse(
                        instrumental = bestSyncedC.instrumental,
                        plainLyrics = bestSyncedC.plainLyrics,
                        syncedLyrics = bestSyncedC.syncedLyrics
                    )
                )
            }

            if (plainFallback == null && bestPlainC != null) {
                plainFallback = bestPlainC
            }
        } catch (e: Exception) {
            Log.w(TAG, "[Langkah c] Error pada /api/search?q: ${e.message}")
        }

        // Jika tidak ada hasil sinkron dari (a), (b), maupun (c), gunakan lirik polos LRCLIB bila ada
        if (plainFallback != null) {
            Log.d(
                TAG,
                "LRCLIB tidak memiliki lirik sinkron, menggunakan lirik polos LRCLIB: " +
                    "track='${plainFallback.trackName}', artis='${plainFallback.artistName}'"
            )
            return@withContext Result.success(
                LrclibResponse(
                    instrumental = plainFallback.instrumental,
                    plainLyrics = plainFallback.plainLyrics,
                    syncedLyrics = null
                )
            )
        }

        Log.d(TAG, "LRCLIB tidak memiliki hasil lirik yang cocok setelah semua langkah (a, b, c)")
        Result.success(null)
    }

    /**
     * Memfilter dan memilih kandidat terbaik dari daftar respons search.
     * Mengembalikan Pair(kandidatSinkronTerbaik, kandidatPolosTerbaik).
     */
    private fun evaluateCandidates(
        candidates: List<LrclibCandidate>,
        targetTitle: String,
        targetDurationSeconds: Int,
        stepTag: String
    ): Pair<LrclibCandidate?, LrclibCandidate?> {
        val validSynced = mutableListOf<Pair<LrclibCandidate, Int>>()
        val validPlain = mutableListOf<Pair<LrclibCandidate, Int>>()

        for (cand in candidates) {
            // 1. Cek kecocokan judul (case-insensitive)
            if (!isTitleMatch(cand.trackName, targetTitle)) {
                Log.d(TAG, "[$stepTag] Kandidat #${cand.id} '${cand.trackName}' ditolak: judul tidak cocok dengan '$targetTitle'")
                continue
            }

            // 2. Cek selisih durasi (toleransi 8 detik jika durasi diketahui)
            val diff = if (targetDurationSeconds > 0 && cand.durationSeconds > 0) {
                abs(cand.durationSeconds - targetDurationSeconds)
            } else {
                0
            }

            if (targetDurationSeconds > 0 && cand.durationSeconds > 0 && diff > DURATION_TOLERANCE_SECONDS) {
                Log.d(
                    TAG,
                    "[$stepTag] Kandidat #${cand.id} '${cand.trackName}' ditolak: " +
                        "selisih durasi ${diff}s melebihi toleransi ${DURATION_TOLERANCE_SECONDS}s " +
                        "(target=${targetDurationSeconds}s, kandidat=${cand.durationSeconds}s)"
                )
                continue
            }

            val hasSynced = !cand.syncedLyrics.isNullOrBlank()
            Log.d(
                TAG,
                "[$stepTag] Kandidat #${cand.id} '${cand.trackName}' ('${cand.artistName}') diterima: " +
                    "selisih durasi=${diff}s, synced=$hasSynced"
            )

            if (hasSynced) {
                validSynced.add(cand to diff)
            } else if (!cand.plainLyrics.isNullOrBlank() || cand.instrumental) {
                validPlain.add(cand to diff)
            }
        }

        // Urutkan berdasarkan selisih durasi terkecil
        val bestSynced = validSynced.minByOrNull { it.second }?.first
        val bestPlain = validPlain.minByOrNull { it.second }?.first

        return Pair(bestSynced, bestPlain)
    }

    private fun executeGetRequest(
        title: String,
        artist: String,
        durationSeconds: Int
    ): LrclibCandidate? {
        val params = StringBuilder()
        params.append("track_name=").append(URLEncoder.encode(title, "UTF-8"))
        params.append("&artist_name=").append(URLEncoder.encode(artist, "UTF-8"))
        if (durationSeconds > 0) {
            params.append("&duration=").append(durationSeconds)
        }

        val urlString = "$BASE_URL/get?$params"
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("User-Agent", USER_AGENT)
        }

        val responseCode = conn.responseCode
        if (responseCode == 404) return null
        if (responseCode != 200) {
            Log.w(TAG, "LRCLIB /get mengembalikan kode HTTP $responseCode")
            return null
        }

        val jsonStr = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val json = JSONObject(jsonStr)
        return parseCandidateObject(json)
    }

    private fun executeSearchByTrackAndArtist(
        trackName: String,
        artistName: String
    ): List<LrclibCandidate> {
        val params = "track_name=${URLEncoder.encode(trackName, "UTF-8")}&artist_name=${URLEncoder.encode(artistName, "UTF-8")}"
        return executeSearchUrl("$BASE_URL/search?$params")
    }

    private fun executeSearchByQuery(query: String): List<LrclibCandidate> {
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        return executeSearchUrl("$BASE_URL/search?q=$encodedQuery")
    }

    private fun executeSearchUrl(urlString: String): List<LrclibCandidate> {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("User-Agent", USER_AGENT)
        }

        val responseCode = conn.responseCode
        if (responseCode != 200) {
            Log.w(TAG, "LRCLIB search mengembalikan kode HTTP $responseCode untuk $urlString")
            return emptyList()
        }

        val jsonStr = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val array = JSONArray(jsonStr)
        val list = mutableListOf<LrclibCandidate>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            parseCandidateObject(item)?.let { list.add(it) }
        }
        return list
    }

    private fun parseCandidateObject(json: JSONObject): LrclibCandidate? {
        val trackName = json.optString("trackName").takeIf { it.isNotBlank() } ?: return null
        val artistName = json.optString("artistName").takeIf { it.isNotBlank() } ?: ""
        val albumName = json.optString("albumName").takeIf { it.isNotBlank() }
        val durationSeconds = json.optDouble("duration", 0.0).toInt()
        val instrumental = json.optBoolean("instrumental", false)
        val plainLyrics = json.optString("plainLyrics").takeIf { it.isNotBlank() }
        val syncedLyrics = json.optString("syncedLyrics").takeIf { it.isNotBlank() }
        val id = json.optLong("id", 0L)

        return LrclibCandidate(
            id = id,
            trackName = trackName,
            artistName = artistName,
            albumName = albumName,
            durationSeconds = durationSeconds,
            instrumental = instrumental,
            plainLyrics = plainLyrics,
            syncedLyrics = syncedLyrics
        )
    }

    // Fungsi pembungkus kompatibel jika masih ada pemanggil lama
    suspend fun fetchLyrics(
        title: String,
        artist: String,
        album: String?,
        durationMs: Long
    ): Result<LrclibResponse?> = fetchLyricsOrdered(title, artist, durationMs)

    suspend fun fetchLyricsCleaned(
        title: String,
        artist: String,
        album: String?,
        durationMs: Long
    ): Result<LrclibResponse?> = fetchLyricsOrdered(title, artist, durationMs)
}
