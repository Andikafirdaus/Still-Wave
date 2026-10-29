package com.example.still_wave_music_player.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.still_wave_music_player.data.model.OnlinePlaylistDetails
import com.example.still_wave_music_player.data.remote.YouTubeMusicApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface OnlinePlaylistUiState {
    data object Memuat : OnlinePlaylistUiState
    data class Sukses(val details: OnlinePlaylistDetails) : OnlinePlaylistUiState
    data class Galat(val pesan: String) : OnlinePlaylistUiState
}

class OnlinePlaylistViewModel : ViewModel() {
    private val _uiState = MutableStateFlow<OnlinePlaylistUiState>(OnlinePlaylistUiState.Memuat)
    val uiState: StateFlow<OnlinePlaylistUiState> = _uiState.asStateFlow()

    private var currentBrowseId: String? = null

    fun loadPlaylist(browseId: String) {
        if (currentBrowseId == browseId && _uiState.value is OnlinePlaylistUiState.Sukses) return
        currentBrowseId = browseId
        muat(browseId)
    }

    fun cobaLagi() {
        currentBrowseId?.let { muat(it) }
    }

    private fun muat(browseId: String) {
        _uiState.value = OnlinePlaylistUiState.Memuat
        viewModelScope.launch {
            val result = YouTubeMusicApi.browsePlaylist(browseId)
            result.fold(
                onSuccess = { details ->
                    _uiState.value = OnlinePlaylistUiState.Sukses(details)
                },
                onFailure = { error ->
                    _uiState.value = OnlinePlaylistUiState.Galat(error.message ?: "Gagal memuat daftar putar")
                }
            )
        }
    }
}
