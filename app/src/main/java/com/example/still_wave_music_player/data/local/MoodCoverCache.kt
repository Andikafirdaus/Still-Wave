package com.example.still_wave_music_player.data.local

import android.content.Context
import android.util.Log
import com.example.still_wave_music_player.data.model.MoodConfig
import com.example.still_wave_music_player.data.model.MoodData
import com.example.still_wave_music_player.data.model.OnlinePlaylistSearchResult
import com.example.still_wave_music_player.data.remote.MoodCategorySection
import com.example.still_wave_music_player.data.remote.YouTubeMusicApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Cache sampul kartu "Jelajah Suasana" di layar Cari.
 *
 * Sumber: playlist PERTAMA pada kategori resmi YouTube Music untuk tiap suasana,
 * memakai YouTubeMusicApi.browseMoodCategories + browseMoodCategory yang sudah ada.
 *
 * Aturan:
 * - Muat paralel per kategori unik; satu gagal tidak menggagalkan yang lain.
 * - Dedup antarkartu: bila browseId sudah dipakai kartu lain, ambil playlist
 *   berikutnya di kategori yang sama.
 * - Galau: utamakan playlist berjudul "galau"; jika tidak ada, ambil dari bagian
 *   yang judulnya cocok dengan sectionPriority (mis. "patah hati").
 * - Cache memori sesi + SharedPreferences (TTL sekitar 24 jam).
 */
object MoodCoverCache {
    private const val TAG = "MoodCoverCache"
    private const val PREFS = "mood_cover_cache"
    private const val TTL_MS = 24L * 60 * 60 * 1000

    private const val KEY_URL = "url_"
    private const val KEY_BID = "bid_"
    private const val KEY_TS = "ts_"

    private val memory = ConcurrentHashMap<String, String>()

    /**
     * Memuat semua sampul untuk [moods]. Hasil: Map<moodId, url sampul>.
     * Entri lama yang masih segar (kurang dari TTL) dipakai langsung; hanya yang
     * hilang atau kedaluwarsa yang di-fetch ulang.
     */
    suspend fun loadAll(
        context: Context,
        moods: List<MoodConfig>
    ): Map<String, String> = withContext(Dispatchers.IO) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val usedBrowseIds = mutableSetOf<String>()

        // Seed memori + usedBrowseIds dari prefs.
        for (mood in moods) {
            val url = prefs.getString(KEY_URL + mood.id, null)
            val bid = prefs.getString(KEY_BID + mood.id, null)
            val ts = prefs.getLong(KEY_TS + mood.id, 0L)
            val fresh = !url.isNullOrBlank() && !bid.isNullOrBlank() && (now - ts < TTL_MS)
            if (fresh) {
                memory[mood.id] = url!!
                usedBrowseIds.add(bid!!)
            } else {
                memory.remove(mood.id)
            }
        }

        val missing = moods.filter { !memory.containsKey(it.id) }
        if (missing.isEmpty()) return@withContext memory.toMap()

        // Kategori resmi (di-cache oleh YouTubeMusicApi).
        val categories = YouTubeMusicApi.browseMoodCategories().getOrNull().orEmpty()

        data class Req(val mood: MoodConfig, val params: String?)

        val reqs: List<Req> = missing.map { mood ->
            val targets = MoodData.coverCategoryTitlesFor(mood)
            val params = findMatchingParams(categories, targets)
                ?: MoodData.coverFallbackParamsFor(mood)
                ?: mood.fallbackParams
            Req(mood = mood, params = params)
        }

        // Fetch isi kategori unik secara paralel. Satu gagal tidak menggagalkan yang lain.
        val uniqueParams: Set<String> = reqs.mapNotNull { it.params }.toSet()
        val contentByParams: Map<String, List<MoodCategorySection>> = coroutineScope {
            uniqueParams.map { p ->
                async {
                    p to YouTubeMusicApi.browseMoodCategory(p).getOrNull().orEmpty()
                }
            }.awaitAll().toMap()
        }

        // Assign unik per suasana (urutan mengikuti daftar [moods] agar deterministik).
        for (mood in moods) {
            if (memory.containsKey(mood.id)) continue
            val req = reqs.firstOrNull { it.mood.id == mood.id } ?: continue
            val params = req.params ?: continue
            val sections = contentByParams[params] ?: continue
            if (sections.isEmpty()) continue

            val picked = pickPlaylist(req.mood, sections, usedBrowseIds) ?: continue
            val url = picked.thumbnailUrl?.takeIf { it.isNotBlank() } ?: continue

            usedBrowseIds.add(picked.browseId)
            memory[mood.id] = url
            prefs.edit()
                .putString(KEY_URL + mood.id, url)
                .putString(KEY_BID + mood.id, picked.browseId)
                .putLong(KEY_TS + mood.id, System.currentTimeMillis())
                .apply()
            Log.d(TAG, "Sampul ${mood.title} <- ${picked.browseId} (${picked.title})")
        }

        memory.toMap()
    }

    /**
     * Memilih satu playlist untuk kartu, menghindari browseId yang sudah dipakai.
     *
     * Urutan untuk Galau:
     *   1) playlist dengan judul memuat "galau" (di section mana pun)
     *   2) playlist dari section yang judulnya cocok dengan sectionPriority
     *   3) playlist pertama yang belum dipakai
     *
     * Untuk suasana lain: langsung ke langkah 3.
     */
    private fun pickPlaylist(
        mood: MoodConfig,
        sections: List<MoodCategorySection>,
        usedBrowseIds: Set<String>
    ): OnlinePlaylistSearchResult? {
        if (mood.id == "galau") {
            // Langkah 1: judul playlist memuat "galau".
            for (section in sections) {
                for (p in section.playlists) {
                    if (p.browseId in usedBrowseIds) continue
                    if (p.title.lowercase(Locale.ROOT).contains("galau")) return p
                }
            }
            // Langkah 2: dari section yang diprioritaskan.
            for (kw in mood.sectionPriority) {
                val match = sections.firstOrNull {
                    it.title.lowercase(Locale.ROOT).contains(kw)
                } ?: continue
                for (p in match.playlists) {
                    if (p.browseId !in usedBrowseIds) return p
                }
            }
        }

        // Langkah 3: playlist pertama yang belum dipakai.
        for (section in sections) {
            for (p in section.playlists) {
                if (p.browseId !in usedBrowseIds) return p
            }
        }

        // Langkah 4: last resort (bisa duplikat hanya jika kategori sangat kecil).
        return sections.firstOrNull()?.playlists?.firstOrNull()
    }

    private fun findMatchingParams(
        categories: Map<String, String>,
        targets: List<String>
    ): String? {
        if (targets.isEmpty() || categories.isEmpty()) return null

        fun normalize(s: String): String =
            s.trim().lowercase(Locale.ROOT).trimEnd('!').trim()

        for (target in targets) {
            val n = normalize(target)
            if (n.isEmpty()) continue
            for ((title, params) in categories) {
                if (normalize(title) == n) return params
            }
            for ((title, params) in categories) {
                val ct = normalize(title)
                if (ct.contains(n) || n.contains(ct)) return params
            }
        }
        return null
    }
}