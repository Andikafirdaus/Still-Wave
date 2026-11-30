package com.example.still_wave_music_player.viewmodels

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.still_wave_music_player.data.local.AppDatabase
import com.example.still_wave_music_player.data.local.FavoriteSong
import com.example.still_wave_music_player.data.local.PlayHistory
import com.example.still_wave_music_player.data.local.getSongKey
import com.example.still_wave_music_player.data.local.toSong
import com.example.still_wave_music_player.data.model.OnlinePlaylistSearchResult
import com.example.still_wave_music_player.data.model.Song
import com.example.still_wave_music_player.data.remote.YouTubeMusicApi
import com.example.still_wave_music_player.data.repository.HistoryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Status tiap bagian di Beranda.
 */
enum class SectionStatus {
    MEMUAT, BERISI, KOSONG, GALAT
}

/**
 * Definisi satu genre untuk bagian "Playlist [nama genre]".
 */
data class HomeGenre(val displayName: String, val params: String)

/**
 * Daftar genre yang sudah terverifikasi params browse-nya.
 */
val HOME_GENRES = listOf(
    HomeGenre("Indonesian Pop", "ggMPOg1uX0gxY3AwaHloSU1B"),
    HomeGenre("Dangdut", "ggMPOg1uX2wyOFBacVIxMGxI"),
    HomeGenre("Folk & Akustik", "ggMPOg1uXzBTRFBmQ3N4b0R6"),
    HomeGenre("Indie & Alternatif", "ggMPOg1uX21NWWpBbU01SDgy"),
    HomeGenre("Musik Rock Indonesia", "ggMPOg1uX25wZVFYNnpwYjdz"),
    HomeGenre("Pop", "ggMPOg1uX1E5RDhrSXU2WFlQ")
)

data class GenreSectionState(
    val genre: HomeGenre,
    val status: SectionStatus = SectionStatus.MEMUAT,
    val playlists: List<OnlinePlaylistSearchResult> = emptyList(),
    val pesan: String? = null
)

/**
 * State Beranda lengkap.
 */
data class HomeUiState(
    val forYouStatus: SectionStatus = SectionStatus.MEMUAT,
    val forYouSongs: List<Song> = emptyList(),
    val forYouPesan: String? = null,

    val similarStatus: SectionStatus = SectionStatus.MEMUAT,
    val similarSongs: List<Song> = emptyList(),
    val similarTitle: String? = null,
    val similarPesan: String? = null,

    val trendingStatus: SectionStatus = SectionStatus.MEMUAT,
    val trendingSongs: List<Song> = emptyList(),
    val trendingPesan: String? = null,

    val genreSections: List<GenreSectionState> = HOME_GENRES.map { GenreSectionState(genre = it) },

    val isRefreshing: Boolean = false,
    val toastMessage: String? = null
)

/**
 * ViewModel Beranda: rekomendasi "Untuk kamu", "Mirip dengan …", "Sedang populer",
 * dan playlist resmi YouTube Music per genre. Semua bagian dimuat paralel dan
 * tidak saling menggagalkan.
 */
class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getDatabase(application)
    private val historyRepo = HistoryRepository(db.playHistoryDao())
    private val favoriteDao = db.favoriteSongDao()

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    @Volatile
    private var inFlight: Boolean = false

    companion object {
        private const val THIRTY_DAYS_MS = 30L * 24 * 60 * 60 * 1000L
        private const val CACHE_MS = 20 * 60 * 1000L

        @Volatile
        private var cachedState: Pair<Long, HomeUiState>? = null

        private fun sanitizeForCache(state: HomeUiState): HomeUiState =
            state.copy(isRefreshing = false, toastMessage = null)
    }

    init {
        val now = System.currentTimeMillis()
        val cache = cachedState
        if (cache != null && (now - cache.first) < CACHE_MS) {
            _uiState.value = sanitizeForCache(cache.second)
        } else {
            refreshAll(isInitial = true)
        }
    }

    /**
     * Muat ulang semua bagian secara paralel.
     * [isInitial] = true dipakai saat inisialisasi supaya tidak menampilkan spinner tarik.
     */
    fun refreshAll(isInitial: Boolean = false) {
        if (inFlight) return
        inFlight = true

        _uiState.update {
            it.copy(
                isRefreshing = !isInitial,
                toastMessage = null,
                forYouStatus = SectionStatus.MEMUAT,
                forYouPesan = null,
                similarStatus = SectionStatus.MEMUAT,
                similarPesan = null,
                trendingStatus = SectionStatus.MEMUAT,
                trendingPesan = null,
                genreSections = HOME_GENRES.map { g -> GenreSectionState(genre = g) }
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            var forYouError: String? = null
            var similarError: String? = null
            var trendingError: String? = null
            val genreErrors = mutableMapOf<String, String?>()

            val history = try {
                historyRepo.getSince(System.currentTimeMillis() - THIRTY_DAYS_MS)
            } catch (_: Exception) {
                emptyList()
            }
            val favorites = try {
                favoriteDao.getAll().first()
            } catch (_: Exception) {
                emptyList<FavoriteSong>()
            }
            // getRecentSongs mengembalikan List<Song> (sudah dikonversi oleh repository).
            val lastPlay: Song? = try {
                historyRepo.getRecentSongs(1).firstOrNull()
            } catch (_: Exception) {
                null
            }
            val personalizedGenres = choosePersonalizedGenres(history, favorites)

            coroutineScope {
                val forYouDeferred = async {
                    try {
                        buildForYou(history, favorites)
                    } catch (e: Exception) {
                        forYouError = e.message ?: "Gagal memuat"
                        emptyList<Song>()
                    }
                }
                val similarDeferred = async {
                    try {
                        buildSimilar(lastPlay)
                    } catch (e: Exception) {
                        similarError = e.message ?: "Gagal memuat"
                        emptyList<Song>()
                    }
                }
                val trendingDeferred = async {
                    try {
                        buildTrending()
                    } catch (e: Exception) {
                        trendingError = e.message ?: "Gagal memuat"
                        emptyList<Song>()
                    }
                }
                val genreDeferred = personalizedGenres.map { genre ->
                    async {
                        try {
                            genre.params to loadGenrePlaylists(genre.params)
                        } catch (e: Exception) {
                            genreErrors[genre.params] = e.message ?: "Gagal memuat"
                            genre.params to emptyList<OnlinePlaylistSearchResult>()
                        }
                    }
                }

                val forYouRaw = forYouDeferred.await()
                val similarRaw = similarDeferred.await()
                val trendingRaw = trendingDeferred.await()
                val genreResults = genreDeferred.awaitAll()

                // Dedup antarbagian: prioritas trending -> similar -> forYou.
                val usedKeys = mutableSetOf<String>()
                val trendingDedup = trendingRaw.filter { usedKeys.add(it.getSongKey()) }
                val similarDedup = similarRaw.filter { usedKeys.add(it.getSongKey()) }
                val forYouDedup = forYouRaw.filter { usedKeys.add(it.getSongKey()) }

                val hadAnyError = forYouError != null || similarError != null ||
                        trendingError != null || genreErrors.values.any { it != null }

                _uiState.update { current ->
                    current.copy(
                        forYouStatus = when {
                            forYouError != null -> SectionStatus.GALAT
                            forYouDedup.isEmpty() -> SectionStatus.KOSONG
                            else -> SectionStatus.BERISI
                        },
                        forYouSongs = forYouDedup.take(20),
                        forYouPesan = forYouError,
                        similarStatus = when {
                            lastPlay == null -> SectionStatus.KOSONG
                            similarError != null -> SectionStatus.GALAT
                            similarDedup.isEmpty() -> SectionStatus.KOSONG
                            else -> SectionStatus.BERISI
                        },
                        similarSongs = similarDedup.take(20),
                        similarTitle = lastPlay?.title,
                        similarPesan = similarError,
                        trendingStatus = when {
                            trendingError != null -> SectionStatus.GALAT
                            trendingDedup.isEmpty() -> SectionStatus.KOSONG
                            else -> SectionStatus.BERISI
                        },
                        trendingSongs = trendingDedup.take(20),
                        trendingPesan = trendingError,
                        genreSections = personalizedGenres.map { genre ->
                            val pls = genreResults.firstOrNull { it.first == genre.params }?.second.orEmpty()
                            val err = genreErrors[genre.params]
                            GenreSectionState(
                                genre = genre,
                                status = when {
                                    err != null -> SectionStatus.GALAT
                                    pls.isEmpty() -> SectionStatus.KOSONG
                                    else -> SectionStatus.BERISI
                                },
                                playlists = pls,
                                pesan = err
                            )
                        },
                        isRefreshing = false,
                        toastMessage = if (!isInitial && hadAnyError) {
                            "Sebagian rekomendasi gagal dimuat"
                        } else {
                            null
                        }
                    )
                }

                cachedState = System.currentTimeMillis() to sanitizeForCache(_uiState.value)
            }

            inFlight = false
        }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun retryForYou() {
        _uiState.update { it.copy(forYouStatus = SectionStatus.MEMUAT, forYouPesan = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val history = historyRepo.getSince(System.currentTimeMillis() - THIRTY_DAYS_MS)
                val favorites = favoriteDao.getAll().first()
                val raw = buildForYou(history, favorites)
                val existing = (_uiState.value.trendingSongs + _uiState.value.similarSongs)
                    .map { it.getSongKey() }
                    .toSet()
                val filtered = raw.filter { it.getSongKey() !in existing }.take(20)
                _uiState.update {
                    it.copy(
                        forYouStatus = if (filtered.isEmpty()) SectionStatus.KOSONG else SectionStatus.BERISI,
                        forYouSongs = filtered,
                        forYouPesan = null
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        forYouStatus = SectionStatus.GALAT,
                        forYouPesan = e.message ?: "Gagal memuat"
                    )
                }
            }
        }
    }

    fun retrySimilar() {
        _uiState.update { it.copy(similarStatus = SectionStatus.MEMUAT, similarPesan = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val lastPlay: Song? = historyRepo.getRecentSongs(1).firstOrNull()
                val raw = buildSimilar(lastPlay)
                val existing = (_uiState.value.trendingSongs + _uiState.value.forYouSongs)
                    .map { it.getSongKey() }
                    .toSet()
                val filtered = raw.filter { it.getSongKey() !in existing }.take(20)
                _uiState.update {
                    it.copy(
                        similarStatus = when {
                            lastPlay == null -> SectionStatus.KOSONG
                            filtered.isEmpty() -> SectionStatus.KOSONG
                            else -> SectionStatus.BERISI
                        },
                        similarSongs = filtered,
                        similarTitle = lastPlay?.title,
                        similarPesan = null
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        similarStatus = SectionStatus.GALAT,
                        similarPesan = e.message ?: "Gagal memuat"
                    )
                }
            }
        }
    }

    fun retryTrending() {
        _uiState.update { it.copy(trendingStatus = SectionStatus.MEMUAT, trendingPesan = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val raw = buildTrending()
                val existing = (_uiState.value.forYouSongs + _uiState.value.similarSongs)
                    .map { it.getSongKey() }
                    .toSet()
                val filtered = raw.filter { it.getSongKey() !in existing }.take(20)
                _uiState.update {
                    it.copy(
                        trendingStatus = if (filtered.isEmpty()) SectionStatus.KOSONG else SectionStatus.BERISI,
                        trendingSongs = filtered,
                        trendingPesan = null
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        trendingStatus = SectionStatus.GALAT,
                        trendingPesan = e.message ?: "Gagal memuat"
                    )
                }
            }
        }
    }

    fun retryGenre(params: String) {
        _uiState.update { state ->
            state.copy(genreSections = state.genreSections.map {
                if (it.genre.params == params) it.copy(status = SectionStatus.MEMUAT, pesan = null)
                else it
            })
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val playlists = loadGenrePlaylists(params)
                _uiState.update { state ->
                    state.copy(genreSections = state.genreSections.map {
                        if (it.genre.params == params) {
                            it.copy(
                                status = if (playlists.isEmpty()) SectionStatus.KOSONG else SectionStatus.BERISI,
                                playlists = playlists,
                                pesan = null
                            )
                        } else {
                            it
                        }
                    })
                }
            } catch (e: Exception) {
                _uiState.update { state ->
                    state.copy(genreSections = state.genreSections.map {
                        if (it.genre.params == params) {
                            it.copy(
                                status = SectionStatus.GALAT,
                                pesan = e.message ?: "Gagal memuat"
                            )
                        } else {
                            it
                        }
                    })
                }
            }
        }
    }

    // ── Builder bagian ────────────────────────────────────────────────────────

    private suspend fun buildForYou(
        history: List<PlayHistory>,
        favorites: List<FavoriteSong>
    ): List<Song> {
        val now = System.currentTimeMillis()
        val halfLifeMs = 7.0 * 24 * 60 * 60 * 1000.0

        val artistScores = mutableMapOf<String, Double>()
        for (play in history) {
            val a = play.artist.trim().lowercase(Locale.ROOT)
            if (a.isBlank() || a == "artis tidak diketahui") continue
            val ageMs = (now - play.playedAt).coerceAtLeast(0L)
            val weight = Math.pow(0.5, ageMs / halfLifeMs)
            artistScores[a] = (artistScores[a] ?: 0.0) + weight
        }
        for (fav in favorites) {
            val a = fav.artist.trim().lowercase(Locale.ROOT)
            if (a.isBlank() || a == "artis tidak diketahui") continue
            artistScores[a] = (artistScores[a] ?: 0.0) + 1.5
        }
        if (artistScores.isEmpty()) return emptyList()

        val topArtists = artistScores.entries
            .sortedByDescending { it.value }
            .take(8)
            .map { it.key }
        val chosen = topArtists.shuffled().take(3)
        if (chosen.isEmpty()) return emptyList()

        val candidates = mutableListOf<Song>()
        for (play in history) {
            val a = play.artist.trim().lowercase(Locale.ROOT)
            if (a in chosen) candidates.add(play.toSong())
        }
        for (fav in favorites) {
            val a = fav.artist.trim().lowercase(Locale.ROOT)
            if (a in chosen) candidates.add(fav.toSong())
        }

        val seedSongs = mutableListOf<Song>()
        for (c in candidates.distinctBy { it.getSongKey() }.shuffled()) {
            if (!c.videoId.isNullOrBlank()) seedSongs.add(c)
            if (seedSongs.size >= 3) break
        }
        if (seedSongs.isEmpty()) return emptyList()

        val pool = mutableListOf<Song>()
        for (seed in seedSongs) {
            val vId = seed.videoId ?: continue
            val res = YouTubeMusicApi.radio(vId, seed.artist).getOrNull().orEmpty()
            pool.addAll(res)
        }

        val last20Keys = try {
            historyRepo.getRecentSongs(20).map { it.getSongKey() }.toSet()
        } catch (_: Exception) {
            emptySet()
        }

        val filtered = pool
            .distinctBy { it.getSongKey() }
            .filter { !last20Keys.contains(it.getSongKey()) }
            .shuffled()

        val varied = YouTubeMusicApi.applyRadioArtistVariation(filtered)
        return varied.take(20)
    }

    /**
     * Membangun bagian "Mirip dengan [judul]".
     * Menerima [Song] karena `historyRepo.getRecentSongs(...)` sudah mengembalikan Song.
     */
    private suspend fun buildSimilar(lastPlay: Song?): List<Song> {
        val vId = lastPlay?.videoId?.takeIf { it.isNotBlank() } ?: return emptyList()
        val artist = lastPlay.artist
        val radioRes = YouTubeMusicApi.radio(vId, artist).getOrNull().orEmpty()
        if (radioRes.isEmpty()) return emptyList()
        val varied = YouTubeMusicApi.applyRadioArtistVariation(radioRes.shuffled())
        return varied.take(20)
    }

    private suspend fun buildTrending(): List<Song> {
        val result = YouTubeMusicApi.cari("lagu populer indonesia").getOrNull().orEmpty()
        if (result.isEmpty()) return emptyList()
        return result.shuffled().take(20)
    }

    private fun choosePersonalizedGenres(
        history: List<PlayHistory>,
        favorites: List<FavoriteSong>
    ): List<HomeGenre> {
        val scores = mutableMapOf<String, Double>()
        val now = System.currentTimeMillis()

        fun addSong(artist: String, title: String, weight: Double) {
            val text = "$artist $title".lowercase(Locale.ROOT)
            val genre = when {
                listOf("dangdut", "koplo", "campursari", "tarling").any(text::contains) -> "Dangdut"
                listOf("rock", "metal", "punk", "grunge", "nirvana", "foo fighters", "the strokes").any(text::contains) -> "Musik Rock Indonesia"
                listOf("indie", "alternative", "alternatif", "mac demarco", "tame impala", "arctic monkeys").any(text::contains) -> "Indie & Alternatif"
                listOf("folk", "akustik", "acoustic", "bon iver", "novo amor").any(text::contains) -> "Folk & Akustik"
                listOf("pop indonesia", "indonesian pop", "tulus", "raisa", "fiersa").any(text::contains) -> "Indonesian Pop"
                else -> "Pop"
            }
            scores[genre] = (scores[genre] ?: 0.0) + weight
        }

        history.forEach { play ->
            val ageMs = (now - play.playedAt).coerceAtLeast(0L)
            val recency = Math.pow(0.5, ageMs / (14.0 * 24 * 60 * 60 * 1000.0))
            addSong(play.artist, play.title, 1.0 * recency)
        }
        favorites.forEach { favorite ->
            addSong(favorite.artist, favorite.title, 2.0)
        }

        val selected = scores.entries
            .sortedByDescending { it.value }
            .mapNotNull { entry -> HOME_GENRES.firstOrNull { it.displayName == entry.key } }
            .take(2)

        return if (selected.isEmpty()) {
            HOME_GENRES.take(2)
        } else {
            selected
        }
    }

    private suspend fun loadGenrePlaylists(params: String): List<OnlinePlaylistSearchResult> {
        val sections = YouTubeMusicApi.browseMoodCategory(params).getOrNull().orEmpty()
        val seen = mutableSetOf<String>()
        val all = mutableListOf<OnlinePlaylistSearchResult>()
        for (section in sections) {
            for (pl in section.playlists) {
                if (seen.add(pl.browseId)) all.add(pl)
            }
        }
        // Pertahankan urutan dari API agar carousel tidak berubah-ubah setiap refresh.
        return all.take(20)
    }
}