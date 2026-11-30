package com.example.still_wave_music_player.viewmodels

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.still_wave_music_player.data.local.AppDatabase
import com.example.still_wave_music_player.data.local.Playlist
import com.example.still_wave_music_player.data.local.getSongKey
import com.example.still_wave_music_player.data.model.Song
import com.example.still_wave_music_player.data.remote.YouTubeMusicApi
import com.example.still_wave_music_player.data.repository.PlaylistRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

/**
 * Status bagian rekomendasi di halaman isi daftar putar.
 */
enum class RekomendasiPlaylistStatus {
    MEMUAT, BERISI, KOSONG, GALAT
}

/**
 * State bagian "Rekomendasi".
 * Daftar `songs` tidak diubah saat lagu ditambahkan; status "sudah ditambahkan"
 * diturunkan dari flow lagu playlist (lihat PlaylistScreen).
 */
data class RekomendasiPlaylistState(
    val status: RekomendasiPlaylistStatus = RekomendasiPlaylistStatus.MEMUAT,
    val songs: List<Song> = emptyList(),
    val pesan: String? = null
)

/**
 * ViewModel untuk daftar putar.
 */
class PlaylistViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getDatabase(application)
    private val repo = PlaylistRepository(db.playlistDao(), db.playlistSongDao())

    val playlists: Flow<List<Playlist>> = repo.getAllPlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // ── State rekomendasi (hanya untuk satu playlist terbuka) ─────────────────
    private val _rekomendasi = MutableStateFlow<RekomendasiPlaylistState?>(null)
    val rekomendasiState: StateFlow<RekomendasiPlaylistState?> = _rekomendasi.asStateFlow()

    @Volatile
    private var rekomendasiPlaylistId: Long? = null

    @Volatile
    private var rekomendasiLoading: Boolean = false

    fun createPlaylist(name: String) {
        viewModelScope.launch {
            repo.createPlaylist(name.trim())
        }
    }

    fun renamePlaylist(playlist: Playlist, newName: String) {
        viewModelScope.launch {
            repo.renamePlaylist(playlist, newName.trim())
        }
    }

    fun deletePlaylist(playlist: Playlist) {
        viewModelScope.launch {
            repo.deletePlaylist(playlist)
        }
    }

    fun getSongsForPlaylist(playlistId: Long): Flow<List<Song>> =
        repo.getSongsForPlaylist(playlistId)

    suspend fun isSongInPlaylist(playlistId: Long, song: Song): Boolean =
        repo.isSongInPlaylist(playlistId, song)

    suspend fun getPlaylistById(playlistId: Long): Playlist? =
        repo.getPlaylistById(playlistId)

    fun addSongToPlaylist(
        playlistId: Long,
        song: Song,
        onComplete: ((Boolean) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val success = repo.addSongToPlaylist(playlistId, song)
            onComplete?.invoke(success)
        }
    }

    fun createPlaylistAndAddSong(
        name: String,
        song: Song,
        onComplete: ((Boolean, String) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val cleanName = name.trim()
            val newId = repo.createPlaylist(cleanName)
            if (newId > 0) {
                val success = repo.addSongToPlaylist(newId, song)
                onComplete?.invoke(success, cleanName)
            } else {
                onComplete?.invoke(false, cleanName)
            }
        }
    }

    fun removeSongFromPlaylist(playlistId: Long, song: Song) {
        viewModelScope.launch {
            repo.removeSongFromPlaylist(playlistId, song)
        }
    }

    // ── Sampul custom daftar putar ────────────────────────────────────────────

    /**
     * Menyimpan path gambar sampul custom untuk daftar putar.
     * `pathBaru` adalah path file lokal di penyimpanan internal aplikasi.
     * Jika path lama ada dan berbeda, file lama dihapus.
     */
    fun simpanSampul(playlistId: Long, pathBaru: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            val playlist = repo.getPlaylistById(playlistId) ?: return@launch
            val pathLama = playlist.coverUri
            repo.updateCover(playlist, pathBaru)

            if (!pathLama.isNullOrBlank() && pathLama != pathBaru) {
                try {
                    File(pathLama).delete()
                } catch (_: Exception) {
                    // Gagal menghapus file lama tidak kritis; abaikan.
                }
            }
        }
    }

    /**
     * Menghapus sampul custom dan kembali menampilkan kolase.
     */
    fun hapusSampul(playlistId: Long) {
        simpanSampul(playlistId, null)
    }

    // ── Rekomendasi ───────────────────────────────────────────────────────────

    /**
     * Dipanggil saat halaman isi daftar putar dibuka.
     * Tidak reload jika state untuk playlistId ini sudah ada, kecuali forceRefresh.
     */
    fun muatRekomendasi(playlistId: Long, forceRefresh: Boolean = false) {
        if (!forceRefresh && rekomendasiPlaylistId == playlistId && _rekomendasi.value != null) {
            return
        }
        if (rekomendasiLoading && rekomendasiPlaylistId == playlistId) return

        rekomendasiPlaylistId = playlistId
        _rekomendasi.value = RekomendasiPlaylistState(status = RekomendasiPlaylistStatus.MEMUAT)
        jalankanMuatRekomendasi(playlistId)
    }

    /**
     * Muat ulang rekomendasi untuk playlist. Dipakai oleh tombol "Muat rekomendasi lain".
     */
    fun segarkanRekomendasi(playlistId: Long) {
        if (rekomendasiLoading) return
        rekomendasiPlaylistId = playlistId
        _rekomendasi.value = RekomendasiPlaylistState(status = RekomendasiPlaylistStatus.MEMUAT)
        jalankanMuatRekomendasi(playlistId)
    }

    private fun jalankanMuatRekomendasi(playlistId: Long) {
        if (rekomendasiLoading) return
        rekomendasiLoading = true

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val playlistSongs = try {
                    repo.getSongsForPlaylist(playlistId).first()
                } catch (_: Exception) {
                    emptyList()
                }

                if (rekomendasiPlaylistId != playlistId) return@launch

                if (playlistSongs.isEmpty()) {
                    setStateIfCurrent(
                        playlistId,
                        RekomendasiPlaylistState(status = RekomendasiPlaylistStatus.KOSONG)
                    )
                    return@launch
                }

                val existingKeys = playlistSongs.map { it.getSongKey() }.toSet()

                // 3–4 lagu benih dari daftar putar yang punya videoId
                val seedCandidates = playlistSongs
                    .filter { !it.videoId.isNullOrBlank() }
                    .shuffled()
                    .take(4)

                if (seedCandidates.isEmpty()) {
                    setStateIfCurrent(
                        playlistId,
                        RekomendasiPlaylistState(
                            status = RekomendasiPlaylistStatus.KOSONG,
                            pesan = "Tidak ada lagu online untuk membuat rekomendasi"
                        )
                    )
                    return@launch
                }

                val rawPool = mutableListOf<Song>()
                for (seed in seedCandidates) {
                    val vId = seed.videoId ?: continue
                    val res = YouTubeMusicApi.radio(vId, seed.artist).getOrNull().orEmpty()
                    rawPool.addAll(res)
                }

                if (rekomendasiPlaylistId != playlistId) return@launch

                // Gabung, buang duplikat, buang lagu yang sudah ada di playlist,
                // dan (i) buang lagu tanpa artis agar siap dipakai pencarian lirik.
                val filtered = rawPool
                    .distinctBy { it.getSongKey() }
                    .filter { it.getSongKey() !in existingKeys }
                    .filter {
                        it.artist.isNotBlank() &&
                                !it.artist.equals("Artis tidak diketahui", ignoreCase = true)
                    }

                if (filtered.isEmpty()) {
                    setStateIfCurrent(
                        playlistId,
                        RekomendasiPlaylistState(status = RekomendasiPlaylistStatus.KOSONG)
                    )
                    return@launch
                }

                val varied = YouTubeMusicApi.applyRadioArtistVariation(filtered.shuffled())
                val shown = varied.take(10)

                setStateIfCurrent(
                    playlistId,
                    RekomendasiPlaylistState(
                        status = RekomendasiPlaylistStatus.BERISI,
                        songs = shown
                    )
                )
            } catch (e: Exception) {
                setStateIfCurrent(
                    playlistId,
                    RekomendasiPlaylistState(
                        status = RekomendasiPlaylistStatus.GALAT,
                        pesan = e.message ?: "Gagal memuat rekomendasi"
                    )
                )
            } finally {
                rekomendasiLoading = false
            }
        }
    }

    /**
     * Tambahkan lagu dari rekomendasi ke playlist.
     * Setelah berhasil, baris rekomendasi tetap ditampilkan.
     * Status "sudah ditambahkan" diturunkan dari flow lagu playlist, sehingga
     * tombol berubah menjadi centang dan lagu tidak bisa ditambahkan dua kali.
     */
    fun tambahDariRekomendasi(playlistId: Long, song: Song) {
        val current = _rekomendasi.value ?: return
        if (current.status != RekomendasiPlaylistStatus.BERISI) return
        if (current.songs.none { it.getSongKey() == song.getSongKey() }) return

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val already = repo.isSongInPlaylist(playlistId, song)
                if (!already) {
                    repo.addSongToPlaylist(playlistId, song)
                }
            } catch (_: Exception) {
                // Diamkan; state rekomendasi tidak berubah, tombol tetap + bila gagal.
            }
        }
    }

    private fun setStateIfCurrent(playlistId: Long, newState: RekomendasiPlaylistState) {
        if (rekomendasiPlaylistId != playlistId) return
        _rekomendasi.value = newState
    }
}