package com.example.still_wave_music_player.viewmodels

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.still_wave_music_player.data.local.AppDatabase
import com.example.still_wave_music_player.data.model.MoodConfig
import com.example.still_wave_music_player.data.model.MoodData
import com.example.still_wave_music_player.data.model.OnlinePlaylistSearchResult
import com.example.still_wave_music_player.data.remote.YouTubeMusicApi
import com.example.still_wave_music_player.data.repository.FavoritesRepository
import com.example.still_wave_music_player.data.repository.HistoryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
        // Cache hasil per mood dan per section agar saat berpindah layar terasa instan
        private val memoryCache = ConcurrentHashMap<String, MoodUiState>()
    }

    fun loadMood(moodTitle: String, forceRefresh: Boolean = false) {
        val moodConfig = MoodData.getMoodByTitle(moodTitle)
        val cached = memoryCache[moodConfig.title]
        if (!forceRefresh && cached != null && !cached.isError && cached.sections.isNotEmpty()) {
            _uiState.value = cached
            return
        }

        // Tampilkan state awal memuat
        val initialSections = moodConfig.sections.map {
            MoodSectionUiState(title = it.title, isLoading = true)
        }
        _uiState.value = MoodUiState(
            mood = moodConfig,
            sections = initialSections,
            isLoading = true
        )

        viewModelScope.launch(Dispatchers.IO) {
            // 1. Ambil top 3 artis dari riwayat putar dan favorit untuk bagian personal "Untukmu"
            val forYouKeywords = getForYouKeywords(moodConfig.title)

            // 2. Muat paralel bagian personal "Untukmu" dan bagian standar
            val forYouDeferred = forYouKeywords?.let { kw ->
                async {
                    val res = YouTubeMusicApi.searchPlaylists(kw)
                    res.fold(
                        onSuccess = { list ->
                            val filtered = list.distinctBy { it.browseId }
                            MoodSectionUiState(
                                title = "Untukmu",
                                playlists = filtered,
                                isLoading = false,
                                isError = false
                            )
                        },
                        onFailure = {
                            MoodSectionUiState(
                                title = "Untukmu",
                                playlists = emptyList(),
                                isLoading = false,
                                isError = true
                            )
                        }
                    )
                }
            }

            val standardDeferreds = moodConfig.sections.map { sectionCfg ->
                async {
                    val res = YouTubeMusicApi.searchPlaylists(sectionCfg.searchKeyword)
                    res.fold(
                        onSuccess = { list ->
                            val filtered = list.distinctBy { it.browseId }
                            MoodSectionUiState(
                                title = sectionCfg.title,
                                playlists = filtered,
                                isLoading = false,
                                isError = false
                            )
                        },
                        onFailure = {
                            MoodSectionUiState(
                                title = sectionCfg.title,
                                playlists = emptyList(),
                                isLoading = false,
                                isError = true
                            )
                        }
                    )
                }
            }

            val forYouResult = forYouDeferred?.await()
            val standardResults = standardDeferreds.awaitAll()

            val allEmptyOrFailed = (forYouResult == null || forYouResult.playlists.isEmpty()) &&
                    standardResults.all { it.playlists.isEmpty() }
            val hasErrors = (forYouResult?.isError == true) || standardResults.any { it.isError }

            val finalState = MoodUiState(
                mood = moodConfig,
                forYouSection = if (forYouResult != null && forYouResult.playlists.isNotEmpty()) forYouResult else null,
                sections = standardResults,
                isLoading = false,
                isError = allEmptyOrFailed && hasErrors
            )

            _uiState.value = finalState
            if (!finalState.isError && (finalState.sections.any { it.playlists.isNotEmpty() } || finalState.forYouSection != null)) {
                memoryCache[moodConfig.title] = finalState
            }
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
