package com.example.still_wave_music_player.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.still_wave_music_player.data.model.AlbumSearchResult
import com.example.still_wave_music_player.data.model.ArtistDetails
import com.example.still_wave_music_player.data.model.Song
import com.example.still_wave_music_player.data.remote.YouTubeMusicApi
import com.example.still_wave_music_player.data.remote.ArtistArtworkApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

sealed interface ArtistUiState {
    data object Memuat : ArtistUiState
    data class Sukses(val artist: ArtistDetails) : ArtistUiState
    data class Galat(val pesan: String) : ArtistUiState
}

sealed interface AppleArtistState {
    data object Idle : AppleArtistState
    data object Loading : AppleArtistState
    data class Ready(val artwork: ArtistArtworkApi.ArtistArtwork?) : AppleArtistState
    data class Failed(val pesan: String) : AppleArtistState
}

sealed interface ArtistSongsState {
    data object Idle : ArtistSongsState
    data object Loading : ArtistSongsState
    data class Ready(val songs: List<Song>) : ArtistSongsState
    data class Failed(val pesan: String) : ArtistSongsState
}

sealed interface ArtistReleasesState {
    data object Idle : ArtistReleasesState
    data object Loading : ArtistReleasesState
    data class Ready(val releases: List<AlbumSearchResult>) : ArtistReleasesState
    data class Failed(val pesan: String) : ArtistReleasesState
}

class ArtistViewModel : ViewModel() {
    private val _uiState = MutableStateFlow<ArtistUiState>(ArtistUiState.Memuat)
    val uiState: StateFlow<ArtistUiState> = _uiState.asStateFlow()

    private val _appleArtist = MutableStateFlow<AppleArtistState>(AppleArtistState.Idle)
    val appleArtist: StateFlow<AppleArtistState> = _appleArtist.asStateFlow()

    private val _allSongs = MutableStateFlow<ArtistSongsState>(ArtistSongsState.Idle)
    val allSongs: StateFlow<ArtistSongsState> = _allSongs.asStateFlow()

    private val _releases = MutableStateFlow<ArtistReleasesState>(ArtistReleasesState.Idle)
    val releases: StateFlow<ArtistReleasesState> = _releases.asStateFlow()

    private var currentBrowseId: String? = null
    private var artworkJob: Job? = null

    private var currentAllSongsBrowseId: String? = null
    private var allSongsJob: Job? = null

    private var currentReleasesKey: String? = null
    private var releasesJob: Job? = null

    fun loadArtist(browseId: String) {
        if (currentBrowseId == browseId && _uiState.value is ArtistUiState.Sukses) return
        currentBrowseId = browseId
        artworkJob?.cancel()
        _appleArtist.value = AppleArtistState.Idle
        muat(browseId)
    }

    fun cobaLagi() {
        currentBrowseId?.let { muat(it) }
    }

    fun loadAllSongs(browseId: String) {
        if (currentAllSongsBrowseId == browseId && _allSongs.value is ArtistSongsState.Ready) return
        currentAllSongsBrowseId = browseId
        allSongsJob?.cancel()
        _allSongs.value = ArtistSongsState.Loading
        allSongsJob = viewModelScope.launch {
            val result = YouTubeMusicApi.browseArtistAllSongs(browseId)
            result.fold(
                onSuccess = { _allSongs.value = ArtistSongsState.Ready(it) },
                onFailure = { _allSongs.value = ArtistSongsState.Failed(it.message ?: "Gagal memuat lagu") }
            )
        }
    }

    fun loadReleases(
        artistBrowseId: String,
        targetBrowseId: String? = null,
        targetParams: String? = null,
        isSingle: Boolean
    ) {
        val key = "${artistBrowseId}_${if (isSingle) "singles" else "albums"}"
        if (currentReleasesKey == key && _releases.value is ArtistReleasesState.Ready) return
        currentReleasesKey = key
        releasesJob?.cancel()
        _releases.value = ArtistReleasesState.Loading
        releasesJob = viewModelScope.launch {
            val result = YouTubeMusicApi.browseArtistReleases(
                artistBrowseId = artistBrowseId,
                targetBrowseId = targetBrowseId,
                targetParams = targetParams,
                isSingle = isSingle
            )
            result.fold(
                onSuccess = { _releases.value = ArtistReleasesState.Ready(it) },
                onFailure = { _releases.value = ArtistReleasesState.Failed(it.message ?: "Gagal memuat rilisan") }
            )
        }
    }

    private fun muat(browseId: String) {
        _uiState.value = ArtistUiState.Memuat
        viewModelScope.launch {
            val result = YouTubeMusicApi.browseArtist(browseId)
            result.fold(
                onSuccess = { details -> handleSukses(details, browseId) },
                onFailure = { error ->
                    _uiState.value = ArtistUiState.Galat(error.message ?: "Gagal memuat artis")
                }
            )
        }
    }

    private fun handleSukses(details: ArtistDetails, browseId: String) {
        _uiState.value = ArtistUiState.Sukses(details)

        // Cek cache memori dulu → langsung Ready (tidak ada fase Loading, tidak ada pop-in).
        val memoryHit = ArtistArtworkApi.peekMemory(details.name)
        if (memoryHit != null) {
            _appleArtist.value = AppleArtistState.Ready(memoryHit)
            return
        }

        _appleArtist.value = AppleArtistState.Loading
        artworkJob = viewModelScope.launch {
            val status = withTimeoutOrNull(8_000L) {
                runCatching { ArtistArtworkApi.findWithStatus(details.name) }.getOrNull()
            }
            _appleArtist.value = when (status) {
                is ArtistArtworkApi.LookupResult.Found -> AppleArtistState.Ready(status.artwork)
                is ArtistArtworkApi.LookupResult.Empty -> AppleArtistState.Ready(null)
                is ArtistArtworkApi.LookupResult.Failed -> AppleArtistState.Failed("Apple Music tidak tersedia")
                null -> AppleArtistState.Failed("Waktu pencarian habis")
            }

            // Update uiState agar field artwork tetap terisi (kompatibel dengan layar lain)
            if (status is ArtistArtworkApi.LookupResult.Found && currentBrowseId == browseId) {
                val current = _uiState.value
                if (current is ArtistUiState.Sukses) {
                    _uiState.value = ArtistUiState.Sukses(
                        current.artist.copy(
                            heroImageUrl = status.artwork.heroUrl,
                            logoImageUrl = status.artwork.logoUrl,
                            artworkSource = status.artwork.source,
                            artworkBackgroundColor = status.artwork.backgroundColor,
                            artworkKeyColor = status.artwork.keyColor
                        )
                    )
                }
            }
        }
    }
}