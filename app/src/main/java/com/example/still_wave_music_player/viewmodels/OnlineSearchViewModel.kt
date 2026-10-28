package com.example.still_wave_music_player.viewmodels

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.still_wave_music_player.data.model.AlbumSearchResult
import com.example.still_wave_music_player.data.model.ArtistSearchResult
import com.example.still_wave_music_player.data.model.SearchAllResult
import com.example.still_wave_music_player.data.model.Song
import com.example.still_wave_music_player.data.remote.YouTubeMusicApi
import com.example.still_wave_music_player.data.repository.SearchHistoryRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Kategori pencarian online YouTube Music.
 */
enum class OnlineSearchCategory(val label: String) {
    SEMUA("Semua"),
    LAGU("Lagu"),
    ARTIS("Artis"),
    ALBUM("Album")
}

/**
 * Status UI untuk pencarian online YouTube Music.
 */
sealed interface OnlineSearchUiState {
    data object Kosong : OnlineSearchUiState
    data object Memuat : OnlineSearchUiState
    data class BerisiSemua(val hasil: SearchAllResult) : OnlineSearchUiState
    data class Berisi(val daftar: List<Song>) : OnlineSearchUiState
    data class BerisiArtis(val daftar: List<ArtistSearchResult>) : OnlineSearchUiState
    data class BerisiAlbum(val daftar: List<AlbumSearchResult>) : OnlineSearchUiState
    data object TidakAda : OnlineSearchUiState
    data class Galat(val pesan: String) : OnlineSearchUiState
}

/**
 * ViewModel untuk menangani pencarian lagu, artis, dan album online serta riwayat dan saran pencarian.
 */
class OnlineSearchViewModel(application: Application) : AndroidViewModel(application) {

    private val historyRepo = SearchHistoryRepository.getInstance(application)
    val searchHistory: StateFlow<List<String>> = historyRepo.history

    private val _uiState = MutableStateFlow<OnlineSearchUiState>(OnlineSearchUiState.Kosong)
    val uiState: StateFlow<OnlineSearchUiState> = _uiState.asStateFlow()

    private val _selectedCategory = MutableStateFlow(OnlineSearchCategory.SEMUA)
    val selectedCategory: StateFlow<OnlineSearchCategory> = _selectedCategory.asStateFlow()

    private val _suggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions: StateFlow<List<String>> = _suggestions.asStateFlow()

    private val _isSuggestionsLoading = MutableStateFlow(false)
    val isSuggestionsLoading: StateFlow<Boolean> = _isSuggestionsLoading.asStateFlow()

    private var currentQuery: String = ""
    private var searchJob: Job? = null
    private var suggestionJob: Job? = null

    /**
     * Mengubah kategori pencarian online (Semua, Lagu, Artis, Album).
     */
    fun setCategory(category: OnlineSearchCategory) {
        if (_selectedCategory.value == category) return
        _selectedCategory.value = category

        val trimmed = currentQuery.trim()
        if (trimmed.length >= 2) {
            searchJob?.cancel()
            searchJob = viewModelScope.launch {
                jalankanPencarian(trimmed)
            }
        }
    }

    /**
     * Dipanggil saat pengguna sedang mengetik kueri pencarian.
     * Mengambil saran pencarian otomatis dengan debounce ~300 ms dan membatalkan permintaan sebelumnya.
     */
    fun onTypingChanged(query: String) {
        suggestionJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _suggestions.value = emptyList()
            _isSuggestionsLoading.value = false
            return
        }

        suggestionJob = viewModelScope.launch {
            delay(300)
            _isSuggestionsLoading.value = true
            val result = YouTubeMusicApi.getSearchSuggestions(trimmed)
            result.fold(
                onSuccess = { list ->
                    _suggestions.value = list
                    _isSuggestionsLoading.value = false
                },
                onFailure = {
                    // Jika saran gagal diambil, kosongkan saran dan jangan crash
                    _suggestions.value = emptyList()
                    _isSuggestionsLoading.value = false
                }
            )
        }
    }

    /**
     * Kompatibilitas dengan pemanggil lama jika ada.
     */
    fun onQueryChanged(query: String) {
        onTypingChanged(query)
    }

    /**
     * Menjalankan pencarian langsung untuk kueri tertentu.
     * Menyimpan kueri ke riwayat lokal dan memuat hasil pencarian.
     */
    fun executeSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return

        suggestionJob?.cancel()
        _suggestions.value = emptyList()
        _isSuggestionsLoading.value = false

        currentQuery = trimmed
        historyRepo.addSearch(trimmed)

        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            jalankanPencarian(trimmed)
        }
    }

    /**
     * Menghapus satu item dari riwayat pencarian.
     */
    fun deleteHistory(query: String) {
        historyRepo.removeSearch(query)
    }

    /**
     * Menghapus semua riwayat pencarian.
     */
    fun clearAllHistory() {
        historyRepo.clearAll()
    }

    /**
     * Membersihkan hasil pencarian saat menutup mode pencarian.
     */
    fun clearSearchResults() {
        currentQuery = ""
        searchJob?.cancel()
        suggestionJob?.cancel()
        _uiState.value = OnlineSearchUiState.Kosong
        _suggestions.value = emptyList()
        _isSuggestionsLoading.value = false
    }

    /**
     * Mencoba ulang pencarian terakhir yang gagal atau tertunda.
     */
    fun cobaLagi() {
        val trimmed = currentQuery.trim()
        if (trimmed.length >= 2) {
            searchJob?.cancel()
            searchJob = viewModelScope.launch {
                jalankanPencarian(trimmed)
            }
        }
    }

    private suspend fun jalankanPencarian(kueri: String) {
        _uiState.value = OnlineSearchUiState.Memuat

        when (_selectedCategory.value) {
            OnlineSearchCategory.SEMUA -> {
                val result = YouTubeMusicApi.searchAll(kueri)
                result.fold(
                    onSuccess = { res ->
                        _uiState.value = if (res.topResult == null && res.songs.isEmpty() && res.artists.isEmpty() && res.albums.isEmpty()) {
                            OnlineSearchUiState.TidakAda
                        } else {
                            OnlineSearchUiState.BerisiSemua(res)
                        }
                    },
                    onFailure = { error ->
                        _uiState.value = OnlineSearchUiState.Galat(
                            error.message ?: "Gagal memuat hasil pencarian"
                        )
                    }
                )
            }
            OnlineSearchCategory.LAGU -> {
                val result = YouTubeMusicApi.cari(kueri)
                result.fold(
                    onSuccess = { list ->
                        _uiState.value = if (list.isEmpty()) {
                            OnlineSearchUiState.TidakAda
                        } else {
                            OnlineSearchUiState.Berisi(list)
                        }
                    },
                    onFailure = { error ->
                        _uiState.value = OnlineSearchUiState.Galat(
                            error.message ?: "Gagal memuat lagu"
                        )
                    }
                )
            }
            OnlineSearchCategory.ARTIS -> {
                val result = YouTubeMusicApi.searchArtists(kueri)
                result.fold(
                    onSuccess = { list ->
                        _uiState.value = if (list.isEmpty()) {
                            OnlineSearchUiState.TidakAda
                        } else {
                            OnlineSearchUiState.BerisiArtis(list)
                        }
                    },
                    onFailure = { error ->
                        _uiState.value = OnlineSearchUiState.Galat(
                            error.message ?: "Gagal memuat artis"
                        )
                    }
                )
            }
            OnlineSearchCategory.ALBUM -> {
                val result = YouTubeMusicApi.searchAlbums(kueri)
                result.fold(
                    onSuccess = { list ->
                        _uiState.value = if (list.isEmpty()) {
                            OnlineSearchUiState.TidakAda
                        } else {
                            OnlineSearchUiState.BerisiAlbum(list)
                        }
                    },
                    onFailure = { error ->
                        _uiState.value = OnlineSearchUiState.Galat(
                            error.message ?: "Gagal memuat album"
                        )
                    }
                )
            }
        }
    }
}
