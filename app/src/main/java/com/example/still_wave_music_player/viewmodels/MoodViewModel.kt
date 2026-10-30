package com.example.still_wave_music_player.viewmodels

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.still_wave_music_player.data.local.AppDatabase
import com.example.still_wave_music_player.data.model.MoodConfig
import com.example.still_wave_music_player.data.model.MoodData
import com.example.still_wave_music_player.data.model.OnlinePlaylistSearchResult
import com.example.still_wave_music_player.data.remote.MoodCategorySection
import com.example.still_wave_music_player.data.remote.YouTubeMusicApi
import com.example.still_wave_music_player.data.repository.FavoritesRepository
import com.example.still_wave_music_player.data.repository.HistoryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class MoodSectionUiState(
    val title: String,
    val playlists: List<OnlinePlaylistSearchResult> = emptyList(),
    val isLoading: Boolean = false,
    val isError: Boolean = false
)

data class MoodUiState(
    val mood: MoodConfig,
    val forYouSection: MoodSectionUiState? = null,
    val sections: List<MoodSectionUiState> = emptyList(),
    val isLoading: Boolean = true,
    val isError: Boolean = false
)

class MoodViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getDatabase(application)
    private val historyRepo = HistoryRepository(db.playHistoryDao())
    private val favoritesRepo = FavoritesRepository(db.favoriteSongDao())

    private val _uiState = MutableStateFlow<MoodUiState?>(null)
    val uiState: StateFlow<MoodUiState?> = _uiState.asStateFlow()

    companion object {
        private val memoryCache = ConcurrentHashMap<String, MoodUiState>()

        // Matikan bagian "Untukmu" untuk sementara. Set true untuk mengaktifkan kembali.
        private const val SHOW_FOR_YOU = false
        private const val MAX_PLAYLISTS_PER_SECTION = 12
        private const val COMMUNITY_SECTION_TITLE = "Dari komunitas"
    }

    fun loadMood(moodTitle: String, forceRefresh: Boolean = false) {
        val moodConfig = MoodData.getMoodByTitle(moodTitle)
        val cached = memoryCache[moodConfig.title]
        if (!forceRefresh && cached != null && !cached.isError && cached.sections.isNotEmpty()) {
            _uiState.value = cached
            return
        }

        _uiState.value = MoodUiState(
            mood = moodConfig,
            sections = emptyList(),
            isLoading = true
        )

        viewModelScope.launch(Dispatchers.IO) {
            var officialErrored = false
            var communityErrored = false

            // 1) Ambil daftar kategori resmi.
            val categoriesResult = YouTubeMusicApi.browseMoodCategories()
            val matchedParams: String? = if (categoriesResult.isSuccess) {
                findMatchingParams(
                    categoriesResult.getOrNull().orEmpty(),
                    moodConfig.categoryTitles
                )
            } else null

            // 2) Tentukan params efektif (cocok dari daftar atau fallback cadangan).
            val params: String? = matchedParams ?: moodConfig.fallbackParams

            // 3) Fetch isi kategori resmi.
            var officialSections: List<MoodSectionUiState> = emptyList()
            if (params != null) {
                val contentResult = YouTubeMusicApi.browseMoodCategory(params)
                if (contentResult.isSuccess) {
                    officialSections = processOfficialSections(
                        contentResult.getOrNull().orEmpty(),
                        moodConfig
                    )
                } else {
                    officialErrored = true
                }
            } else {
                // Tidak ada params (tidak cocok, tidak ada fallback).
                if (categoriesResult.isFailure) {
                    officialErrored = true
                }
            }

            // 4) Jika jalur resmi tidak menghasilkan satu bagian pun, gunakan cadangan komunitas.
            var finalSections: List<MoodSectionUiState> = officialSections
            if (finalSections.isEmpty()) {
                val communityResult = YouTubeMusicApi.searchPlaylists(moodConfig.title)
                if (communityResult.isSuccess) {
                    val raw = communityResult.getOrNull().orEmpty()
                    val filtered = raw
                        .filterNot { isForeignRegion(it.title) }
                        .distinctBy { it.browseId }
                        .take(MAX_PLAYLISTS_PER_SECTION)
                    if (filtered.isNotEmpty()) {
                        finalSections = listOf(
                            MoodSectionUiState(
                                title = COMMUNITY_SECTION_TITLE,
                                playlists = filtered,
                                isLoading = false,
                                isError = false
                            )
                        )
                    }
                } else {
                    communityErrored = true
                }
            }

            // 5) Bagian "Untukmu" untuk sementara dimatikan lewat flag.
            val forYouSection: MoodSectionUiState? = if (SHOW_FOR_YOU) {
                buildForYouSection(moodConfig)
            } else null

            val isError = finalSections.isEmpty() && officialErrored && communityErrored

            val finalState = MoodUiState(
                mood = moodConfig,
                forYouSection = forYouSection,
                sections = finalSections,
                isLoading = false,
                isError = isError
            )

            _uiState.value = finalState
            if (!finalState.isError &&
                (finalState.sections.isNotEmpty() || finalState.forYouSection != null)
            ) {
                memoryCache[moodConfig.title] = finalState
            }
        }
    }

    /**
     * Mencocokkan judul kategori resmi dengan target dari MoodData.
     * Normalisasi: trim, lowercase, buang "!" di akhir.
     */
    private fun findMatchingParams(
        categories: Map<String, String>,
        targets: List<String>
    ): String? {
        if (targets.isEmpty() || categories.isEmpty()) return null

        fun normalize(s: String): String =
            s.trim().lowercase(Locale.ROOT).trimEnd('!').trim()

        for (target in targets) {
            val normTarget = normalize(target)
            if (normTarget.isEmpty()) continue

            for ((title, params) in categories) {
                if (normalize(title) == normTarget) return params
            }
            for ((title, params) in categories) {
                val n = normalize(title)
                if (n.contains(normTarget) || normTarget.contains(n)) return params
            }
        }
        return null
    }

    /**
     * Memproses hasil kategori resmi menjadi MoodSectionUiState:
     * - buang bagian yang kosong
     * - buang playlist dengan judul regional asing
     * - buang duplikat browseId antarbagian
     * - batasi 12 playlist per bagian
     * - terapkan prioritas urutan bagian jika ada (mis. Galau)
     */
    private fun processOfficialSections(
        raw: List<MoodCategorySection>,
        moodConfig: MoodConfig
    ): List<MoodSectionUiState> {
        val seenBrowseIds = mutableSetOf<String>()
        val result = mutableListOf<MoodSectionUiState>()

        for (section in raw) {
            if (isForeignRegion(section.title)) continue

            val filteredPlaylists = mutableListOf<OnlinePlaylistSearchResult>()
            for (p in section.playlists) {
                if (isForeignRegion(p.title)) continue
                if (!seenBrowseIds.add(p.browseId)) continue
                filteredPlaylists.add(p)
                if (filteredPlaylists.size >= MAX_PLAYLISTS_PER_SECTION) break
            }

            if (filteredPlaylists.isNotEmpty()) {
                result.add(
                    MoodSectionUiState(
                        title = section.title,
                        playlists = filteredPlaylists,
                        isLoading = false,
                        isError = false
                    )
                )
            }
        }

        if (moodConfig.sectionPriority.isNotEmpty()) {
            val priority = moodConfig.sectionPriority
            result.sortBy { sec ->
                val lower = sec.title.lowercase(Locale.ROOT)
                val idx = priority.indexOfFirst { lower.contains(it) }
                if (idx >= 0) idx else Int.MAX_VALUE
            }
        }

        return result
    }

    private fun isForeignRegion(text: String): Boolean {
        if (text.isBlank()) return false
        val lower = text.lowercase(Locale.ROOT)
        return MoodData.foreignRegionKeywords.any { lower.contains(it) }
    }

    /**
     * Bagian "Untukmu" lama; dipertahankan untuk diaktifkan kembali nanti lewat SHOW_FOR_YOU.
     */
    private suspend fun buildForYouSection(moodConfig: MoodConfig): MoodSectionUiState? {
        val keywords = getForYouKeywords(moodConfig.title) ?: return null
        return try {
            val res = YouTubeMusicApi.searchPlaylists(keywords)
            res.fold(
                onSuccess = { list ->
                    val filtered = list
                        .filterNot { isForeignRegion(it.title) }
                        .distinctBy { it.browseId }
                    if (filtered.isEmpty()) null else MoodSectionUiState(
                        title = "Untukmu",
                        playlists = filtered,
                        isLoading = false,
                        isError = false
                    )
                },
                onFailure = { null }
            )
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun getForYouKeywords(moodTitle: String): String? {
        return try {
            val now = System.currentTimeMillis()
            val thirtyDaysAgo = now - (30L * 24 * 60 * 60 * 1000L)
            val history = historyRepo.getSince(thirtyDaysAgo)
            val favs = favoritesRepo.getAll().firstOrNull() ?: emptyList()

            val artistCounts = mutableMapOf<String, Int>()
            history.forEach {
                val a = it.artist.trim()
                if (a.isNotBlank() && !a.equals("artis tidak diketahui", ignoreCase = true)) {
                    artistCounts[a] = (artistCounts[a] ?: 0) + 1
                }
            }
            favs.forEach {
                val a = it.artist.trim()
                if (a.isNotBlank() && !a.equals("artis tidak diketahui", ignoreCase = true)) {
                    artistCounts[a] = (artistCounts[a] ?: 0) + 2
                }
            }

            val topArtists = artistCounts.entries
                .sortedByDescending { it.value }
                .take(3)
                .map { it.key }

            if (topArtists.isNotEmpty()) {
                val artistsStr = topArtists.joinToString(" ")
                "$artistsStr $moodTitle"
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }
}