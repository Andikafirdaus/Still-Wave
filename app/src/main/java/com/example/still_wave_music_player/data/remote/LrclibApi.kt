package com.example.still_wave_music_player.data.remote

import android.util.Log
import com.example.still_wave_music_player.utils.LrcParser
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
 * Hasil dari operasi LRCLIB API.
 * - Found: Data berhasil didapatkan (synced atau plain)
 * - NotFound: Kode HTTP 404 atau respons kosong
 * - Error: Error network (timeout, 5xx, dll)
 */
sealed interface LrclibResult {
    data object NotFound : LrclibResult
    data class Error(val message: String? = null) : LrclibResult
    data class Found(val response: LrclibResponse) : LrclibResult
}

/**
 * Klien API untuk mengambil lirik lagu dari LRCLIB (https://lrclib.net).
 */
object LrclibApi {
    private const val TAG = "Lirik"
    private const val BASE_URL = "https://lrclib.net/api"
    private const val USER_AGENT = "StillWavePlayer/1.0"
    private const val TIMEOUT_MS = 10_000
    private const val DURATION_TOLERANCE_SECONDS = 8
    private const val DURATION_TOLERANCE_SECONDS_PLAIN = 3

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
        return text.replace(Regex("""[^\p{L}\p{N}\s]"""), "")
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
     * Jika (a) mengembalikan hanya lirik polos (tanpa syncedLyrics yang valid), lanjut ke (b) dan (c).
     *
     * Jika semua gagal dengan artis/judul asli, ulangi dengan versi yang sudah dibersihkan
     * (menghapus feat., ft., dan kolaborasi).
     *
     * Dari semua kandidat: utamakan yang syncedLyrics-nya tidak kosong,
     * pilih durasi terdekat dengan toleransi 8 detik, dan cocokkan judul tanpa membedakan huruf besar/kecil.
     * Jika tidak ada lirik sinkron, kembalikan versi polos LRCLIB terbaik jika ada.
     */
    /**
     * Mengambil lirik lagu dari LRCLIB dengan alur bertahap:
     * (a) api/get dengan artis utama + judul + durasi tanpa album
     * (b) api/search dengan track_name dan artist_name utama
     * (c) api/search dengan q="artis utama judul"
     *
     * Jika (a) mengembalikan hanya lirik polos (tanpa syncedLyrics yang valid), lanjut ke (b) dan (c).
     *
     * Jika semua gagal dengan artis/judul asli, ulangi dengan versi yang sudah dibersihkan
     * (menghapus feat., ft., dan kolaborasi).
     *
     * Dari semua kandidat: utamakan yang syncedLyrics-nya tidak kosong,
     * pilih durasi terdekat dengan toleransi 8 detik, dan cocokkan judul tanpa membedakan huruf besar/kecil.
     * Jika tidak ada lirik sinkron, kembalikan versi polos LRCLIB terbaik jika ada.
     */
    suspend fun fetchLyricsOrdered(
        title: String,
        artist: String,
        durationMs: Long
    ): LrclibResult = withContext(Dispatchers.IO) {
        val primaryArtist = cleanArtist(artist)
        val normalizedTitle = cleanTitle(title)
        val durationSeconds = if (durationMs > 0L) (durationMs / 1000L).toInt() else 0

        val cleanedPrimaryArtist = cleanArtistAggressive(primaryArtist)
        val cleanedNormalizedTitle = cleanTitleAggressive(normalizedTitle)

        // Cadangan lirik biasa (dipakai bila tidak ada versi tersinkron) dan penanda gangguan server
        var bestPlain: LrclibResponse? = null
        var anyError = false

        Log.d(
            TAG,
            "Memulai pencarian LRCLIB: judul='$normalizedTitle' (asli='$title'), " +
                    "artis='$primaryArtist' (asli='$artist'), durasi=${durationSeconds}s"
        )

        if (normalizedTitle.isEmpty() || primaryArtist.isEmpty()) {
            Log.d(TAG, "Pencarian LRCLIB dibatalkan: judul atau artis kosong setelah normalisasi")
            return@withContext LrclibResult.NotFound
        }

        // ── (a) api/get dengan artis utama + judul + durasi TANPA album ──
        var attemptResult: LrclibResult? = null
        try {
            Log.d(TAG, "[Langkah a] Mencoba /api/get: track_name='$normalizedTitle', artist_name='$primaryArtist', duration=${durationSeconds}s (tanpa album)")
            val resultA = executeGetRequest(normalizedTitle, primaryArtist, durationSeconds)
            when (resultA) {
                is LrclibResult.Found -> {
                    val hasSynced = !resultA.response.syncedLyrics.isNullOrBlank()
                    Log.d(
                        TAG,
                        "[Langkah a] /api/get berhasil: durasi=${durationSeconds}s, synced=$hasSynced"
                    )
                    if (hasSynced) {
                        Log.d(TAG, "[Langkah a] Lirik sinkron ditemukan dari /api/get untuk '$normalizedTitle'")
                        return@withContext LrclibResult.Found(resultA.response)
                    } else {
                        // /get hanya mengembalikan plain lyrics, lanjut ke (b)
                        Log.d(TAG, "[Langkah a] /api/get hanya memiliki lirik polos/instrumental, lanjut ke langkah (b)")
                        if (!resultA.response.plainLyrics.isNullOrBlank() || resultA.response.instrumental) {
                            bestPlain = resultA.response
                        }
                        attemptResult = resultA
                    }
                }
                LrclibResult.NotFound -> {
                    Log.d(TAG, "[Langkah a] /api/get tidak menemukan hasil (404), lanjut ke langkah (b)")
                    attemptResult = resultA
                }
                is LrclibResult.Error -> {
                    Log.w(TAG, "[Langkah a] /api/get error: ${resultA.message}, lanjut ke langkah (b)")
                    anyError = true
                    attemptResult = resultA
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "[Langkah a] Error pada /api/get: ${e.message}, lanjut ke langkah (b)")
            anyError = true
            attemptResult = LrclibResult.Error(e.message)
        }

        // ── (b) api/search dengan track_name dan artist_name utama ──
        try {
            Log.d(TAG, "[Langkah b] Mencoba /api/search: track_name='$normalizedTitle', artist_name='$primaryArtist'")
            val resultB = executeSearchUrl("$BASE_URL/search?track_name=${URLEncoder.encode(normalizedTitle, "UTF-8")}&artist_name=${URLEncoder.encode(primaryArtist, "UTF-8")}")
            when (resultB) {
                is LrclibResult.Found -> {
                    Log.d(TAG, "[Langkah b] /api/search berhasil mengembalikan kandidat")
                    val candidatesB = executeSearchByTrackAndArtist(normalizedTitle, primaryArtist)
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
                        return@withContext LrclibResult.Found(
                            LrclibResponse(
                                instrumental = bestSyncedB.instrumental,
                                plainLyrics = bestSyncedB.plainLyrics,
                                syncedLyrics = bestSyncedB.syncedLyrics
                            )
                        )
                    }
                    if (bestPlain == null && bestPlainB != null &&
                        (!bestPlainB.plainLyrics.isNullOrBlank() || bestPlainB.instrumental)
                    ) {
                        bestPlain = LrclibResponse(bestPlainB.instrumental, bestPlainB.plainLyrics, null)
                    }
                }
                LrclibResult.NotFound -> {
                    Log.d(TAG, "[Langkah b] /api/search tidak menemukan hasil (404)")
                }
                is LrclibResult.Error -> {
                    Log.w(TAG, "[Langkah b] /api/search error: ${resultB.message}")
                    anyError = true
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "[Langkah b] Error pada /api/search: ${e.message}")
            anyError = true
        }

        // ── (c) api/search dengan q="artis utama judul" ──
        try {
            val query = "$primaryArtist $normalizedTitle".trim()
            Log.d(TAG, "[Langkah c] Mencoba /api/search: q='$query'")
            val resultC = executeSearchUrl("$BASE_URL/search?q=${URLEncoder.encode(query, "UTF-8")}")
            when (resultC) {
                is LrclibResult.Found -> {
                    Log.d(TAG, "[Langkah c] /api/search?q berhasil mengembalikan kandidat")
                    val candidatesC = executeSearchByQuery(query)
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
                        return@withContext LrclibResult.Found(
                            LrclibResponse(
                                instrumental = bestSyncedC.instrumental,
                                plainLyrics = bestSyncedC.plainLyrics,
                                syncedLyrics = bestSyncedC.syncedLyrics
                            )
                        )
                    }
                    if (bestPlain == null && bestPlainC != null &&
                        (!bestPlainC.plainLyrics.isNullOrBlank() || bestPlainC.instrumental)
                    ) {
                        bestPlain = LrclibResponse(bestPlainC.instrumental, bestPlainC.plainLyrics, null)
                    }
                }
                LrclibResult.NotFound -> {
                    Log.d(TAG, "[Langkah c] /api/search?q tidak menemukan hasil (404)")
                }
                is LrclibResult.Error -> {
                    Log.w(TAG, "[Langkah c] /api/search?q error: ${resultC.message}")
                    anyError = true
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "[Langkah c] Error pada /api/search?q: ${e.message}")
            anyError = true
        }

        // ── (d) Second attempt dengan cleaned title+artist (tanpa feat/ft) ──
        if (normalizedTitle != cleanedNormalizedTitle || primaryArtist != cleanedPrimaryArtist) {
            Log.d(
                TAG,
                "[Langkah d] Second attempt dengan cleaned title+artist: " +
                        "judul='$cleanedNormalizedTitle', artis='$cleanedPrimaryArtist'"
            )

            // (d-a) api/get dengan cleaned title+artist
            try {
                Log.d(TAG, "[Langkah d-a] Mencoba /api/get dengan cleaned: track_name='$cleanedNormalizedTitle', artist_name='$cleanedPrimaryArtist'")
                val resultDa = executeGetRequest(cleanedNormalizedTitle, cleanedPrimaryArtist, durationSeconds)
                when (resultDa) {
                    is LrclibResult.Found -> {
                        val hasSynced = !resultDa.response.syncedLyrics.isNullOrBlank()
                        if (hasSynced) {
                            Log.d(TAG, "[Langkah d-a] Lirik sinkron ditemukan dari second attempt /api/get")
                            return@withContext LrclibResult.Found(resultDa.response)
                        } else {
                            Log.d(TAG, "[Langkah d-a] /api/get hanya plain lyrics, lanjut ke (d-b)")
                            if (bestPlain == null &&
                                (!resultDa.response.plainLyrics.isNullOrBlank() || resultDa.response.instrumental)
                            ) {
                                bestPlain = resultDa.response
                            }
                        }
                    }
                    LrclibResult.NotFound -> {
                        Log.d(TAG, "[Langkah d-a] /api/get tidak menemukan hasil (404), lanjut ke (d-b)")
                    }
                    is LrclibResult.Error -> {
                        Log.w(TAG, "[Langkah d-a] /api/get error: ${resultDa.message}, lanjut ke (d-b)")
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "[Langkah d-a] Error pada /api/get: ${e.message}, lanjut ke (d-b)")
            }

            // (d-b) api/search dengan cleaned title+artist
            try {
                Log.d(TAG, "[Langkah d-b] Mencoba /api/search dengan cleaned: track_name='$cleanedNormalizedTitle', artist_name='$cleanedPrimaryArtist'")
                val resultDb = executeSearchUrl("$BASE_URL/search?track_name=${URLEncoder.encode(cleanedNormalizedTitle, "UTF-8")}&artist_name=${URLEncoder.encode(cleanedPrimaryArtist, "UTF-8")}")
                when (resultDb) {
                    is LrclibResult.Found -> {
                        val candidatesDb = executeSearchByTrackAndArtist(cleanedNormalizedTitle, cleanedPrimaryArtist)
                        val (bestSyncedDb, _) = evaluateCandidates(
                            candidates = candidatesDb,
                            targetTitle = cleanedNormalizedTitle,
                            targetDurationSeconds = durationSeconds,
                            stepTag = "Langkah d-b"
                        )

                        if (bestSyncedDb != null) {
                            Log.d(
                                TAG,
                                "[Langkah d-b] Lirik sinkron terbaik dipilih: id=${bestSyncedDb.id}, track='${bestSyncedDb.trackName}'"
                            )
                            return@withContext LrclibResult.Found(
                                LrclibResponse(
                                    instrumental = bestSyncedDb.instrumental,
                                    plainLyrics = bestSyncedDb.plainLyrics,
                                    syncedLyrics = bestSyncedDb.syncedLyrics
                                )
                            )
                        }
                    }
                    LrclibResult.NotFound -> {
                        Log.d(TAG, "[Langkah d-b] /api/search tidak menemukan hasil (404)")
                    }
                    is LrclibResult.Error -> {
                        Log.w(TAG, "[Langkah d-b] /api/search error: ${resultDb.message}")
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "[Langkah d-b] Error pada /api/search: ${e.message}")
            }

            // (d-c) api/search dengan q="cleaned artis cleaned judul"
            try {
                val query = "$cleanedPrimaryArtist $cleanedNormalizedTitle".trim()
                Log.d(TAG, "[Langkah d-c] Mencoba /api/search dengan cleaned: q='$query'")
                val resultDc = executeSearchUrl("$BASE_URL/search?q=${URLEncoder.encode(query, "UTF-8")}")
                when (resultDc) {
                    is LrclibResult.Found -> {
                        val candidatesDc = executeSearchByQuery(query)
                        val (bestSyncedDc, _) = evaluateCandidates(
                            candidates = candidatesDc,
                            targetTitle = cleanedNormalizedTitle,
                            targetDurationSeconds = durationSeconds,
                            stepTag = "Langkah d-c"
                        )

                        if (bestSyncedDc != null) {
                            Log.d(
                                TAG,
                                "[Langkah d-c] Lirik sinkron terbaik dipilih: id=${bestSyncedDc.id}, track='${bestSyncedDc.trackName}'"
                            )
                            return@withContext LrclibResult.Found(
                                LrclibResponse(
                                    instrumental = bestSyncedDc.instrumental,
                                    plainLyrics = bestSyncedDc.plainLyrics,
                                    syncedLyrics = bestSyncedDc.syncedLyrics
                                )
                            )
                        }
                    }
                    LrclibResult.NotFound -> {
                        Log.d(TAG, "[Langkah d-c] /api/search?q tidak menemukan hasil (404)")
                    }
                    is LrclibResult.Error -> {
                        Log.w(TAG, "[Langkah d-c] /api/search?q error: ${resultDc.message}")
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "[Langkah d-c] Error pada /api/search?q: ${e.message}")
            }
        }

        // Tidak ada versi tersinkron: kembalikan lirik biasa/instrumental bila ada
        val fallback = bestPlain
        if (fallback != null) {
            Log.d(TAG, "LRCLIB hanya memiliki lirik biasa/instrumental untuk '$normalizedTitle'")
            return@withContext LrclibResult.Found(fallback)
        }

        // Bedakan "memang tidak ada" dari gangguan server (jangan di-cache sebagai tidak ada)
        if (anyError) {
            Log.w(TAG, "LRCLIB gagal dihubungi pada sebagian langkah dan tidak ada hasil")
            return@withContext LrclibResult.Error("LRCLIB tidak dapat dihubungi")
        }

        Log.d(TAG, "LRCLIB tidak memiliki lirik untuk lagu ini")
        LrclibResult.NotFound
    }

    /**
     * Memfilter dan memilih kandidat terbaik dari daftar respons search.
     * Mengembalikan Pair(kandidatSinkronTerbaik, kandidatPolosTerbaik).
     *
     * Prioritas untuk synced:
     * 1. Kandidat dengan syncedLyrics yang bisa di-parse (prioritas tertinggi)
     * 2. Selisih durasi terkecil (toleransi 8 detik)
     *
     * Prioritas untuk plain:
     * 1. Selisih durasi terkecil (toleransi 3 detik)
     */
    private fun evaluateCandidates(
        candidates: List<LrclibCandidate>,
        targetTitle: String,
        targetDurationSeconds: Int,
        stepTag: String
    ): Pair<LrclibCandidate?, LrclibCandidate?> {
        val validSynced = mutableListOf<LrclibCandidate>()
        val validPlain = mutableListOf<LrclibCandidate>()

        for (cand in candidates) {
            // 1. Cek kecocokan judul (case-insensitive)
            if (!isTitleMatch(cand.trackName, targetTitle)) {
                Log.d(TAG, "[$stepTag] Kandidat #${cand.id} '${cand.trackName}' ditolak: judul tidak cocok dengan '$targetTitle'")
                continue
            }

            // 2. Cek selisih durasi
            val diff = if (targetDurationSeconds > 0 && cand.durationSeconds > 0) {
                abs(cand.durationSeconds - targetDurationSeconds)
            } else {
                0
            }

            val hasSynced = !cand.syncedLyrics.isNullOrBlank()

            // Cek durasi tolerance: 8s untuk synced, 3s untuk plain
            val durationDiffOk = when {
                targetDurationSeconds == 0 || cand.durationSeconds == 0 -> true // tidak ada durasi untuk comparison
                hasSynced -> diff <= DURATION_TOLERANCE_SECONDS // 8s tolerance untuk synced
                else -> diff <= DURATION_TOLERANCE_SECONDS_PLAIN // 3s tolerance untuk plain
            }

            if (!durationDiffOk) {
                Log.d(
                    TAG,
                    "[$stepTag] Kandidat #${cand.id} '${cand.trackName}' ditolak: " +
                            "selisih durasi ${diff}s melebihi toleransi ${
                                if (hasSynced) "${DURATION_TOLERANCE_SECONDS}s" else "${DURATION_TOLERANCE_SECONDS_PLAIN}s"
                            } " +
                            "(target=${targetDurationSeconds}s, kandidat=${cand.durationSeconds}s)"
                )
                continue
            }

            Log.d(
                TAG,
                "[$stepTag] Kandidat #${cand.id} '${cand.trackName}' ('${cand.artistName}') diterima: " +
                        "selisih durasi=${diff}s, synced=$hasSynced"
            )

            if (hasSynced) {
                validSynced.add(cand)
            } else if (!cand.plainLyrics.isNullOrBlank() || cand.instrumental) {
                validPlain.add(cand)
            }
        }

        // Prioritas synced: urutkan berdasarkan:
        // 1. Bisa di-parse (synced lyrics valid)
        // 2. Durasi terkecil
        val bestSynced = if (validSynced.isNotEmpty()) {
            val parsedSynced = validSynced.filter {
                val lines = LrcParser.parse(it.syncedLyrics.orEmpty())
                lines.isNotEmpty()
            }
            if (parsedSynced.isNotEmpty()) {
                parsedSynced.minByOrNull {
                    if (targetDurationSeconds > 0 && it.durationSeconds > 0) {
                        abs(it.durationSeconds - targetDurationSeconds)
                    } else {
                        0
                    }
                }
            } else {
                validSynced.minByOrNull {
                    if (targetDurationSeconds > 0 && it.durationSeconds > 0) {
                        abs(it.durationSeconds - targetDurationSeconds)
                    } else {
                        0
                    }
                }
            }
        } else null

        // Prioritas plain: urutkan berdasarkan durasi terkecil
        val bestPlain = validPlain.minByOrNull {
            if (targetDurationSeconds > 0 && it.durationSeconds > 0) {
                abs(it.durationSeconds - targetDurationSeconds)
            } else {
                0
            }
        }

        return Pair(bestSynced, bestPlain)
    }

    private fun executeGetRequest(
        title: String,
        artist: String,
        durationSeconds: Int
    ): LrclibResult {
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
        if (responseCode == 404) return LrclibResult.NotFound
        if (responseCode != 200) {
            Log.w(TAG, "LRCLIB /get mengembalikan kode HTTP $responseCode")
            return LrclibResult.Error("HTTP $responseCode")
        }

        return try {
            val jsonStr = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(jsonStr)
            val candidate = parseCandidateObject(json) ?: return LrclibResult.NotFound
            LrclibResult.Found(LrclibResponse(
                instrumental = candidate.instrumental,
                plainLyrics = candidate.plainLyrics,
                syncedLyrics = candidate.syncedLyrics
            ))
        } catch (e: Exception) {
            Log.w(TAG, "Error parsing /get response: ${e.message}")
            LrclibResult.Error(e.message)
        }
    }

    private fun executeSearchByTrackAndArtist(
        trackName: String,
        artistName: String
    ): List<LrclibCandidate> {
        val params = "track_name=${URLEncoder.encode(trackName, "UTF-8")}&artist_name=${URLEncoder.encode(artistName, "UTF-8")}"
        val urlString = "$BASE_URL/search?$params"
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

    private fun executeSearchByQuery(query: String): List<LrclibCandidate> {
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val urlString = "$BASE_URL/search?q=$encodedQuery"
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

    private fun executeSearchUrl(urlString: String): LrclibResult {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("User-Agent", USER_AGENT)
        }

        val responseCode = conn.responseCode
        if (responseCode == 404) return LrclibResult.NotFound
        if (responseCode != 200) {
            Log.w(TAG, "LRCLIB search mengembalikan kode HTTP $responseCode untuk $urlString")
            return LrclibResult.Error("HTTP $responseCode")
        }

        return try {
            val jsonStr = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val array = JSONArray(jsonStr)
            val list = mutableListOf<LrclibCandidate>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                parseCandidateObject(item)?.let { list.add(it) }
            }
            LrclibResult.Found(LrclibResponse(
                instrumental = false,
                plainLyrics = null,
                syncedLyrics = null
            )).also {
                Log.d(TAG, "LRCLIB search mengembalikan ${list.size} kandidat untuk $urlString")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error parsing search response: ${e.message}")
            LrclibResult.Error(e.message)
        }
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
    ): Result<LrclibResponse?> {
        return when (val result = fetchLyricsOrdered(title, artist, durationMs)) {
            is LrclibResult.Found -> Result.success(result.response)
            is LrclibResult.NotFound -> Result.success(null)
            is LrclibResult.Error -> Result.failure(Exception(result.message ?: "LRCLIB error"))
        }
    }

    suspend fun fetchLyricsCleaned(
        title: String,
        artist: String,
        album: String?,
        durationMs: Long
    ): Result<LrclibResponse?> {
        return when (val result = fetchLyricsOrdered(title, artist, durationMs)) {
            is LrclibResult.Found -> Result.success(result.response)
            is LrclibResult.NotFound -> Result.success(null)
            is LrclibResult.Error -> Result.failure(Exception(result.message ?: "LRCLIB error"))
        }
    }
}