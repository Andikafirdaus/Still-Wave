package com.example.still_wave_music_player.data.remote

import android.util.Log
import com.example.still_wave_music_player.data.model.AlbumDetails
import com.example.still_wave_music_player.data.model.AlbumSearchResult
import com.example.still_wave_music_player.data.model.ArtistDetails
import com.example.still_wave_music_player.data.model.ArtistSearchResult
import com.example.still_wave_music_player.data.model.OnlinePlaylistDetails
import com.example.still_wave_music_player.data.model.OnlinePlaylistSearchResult
import com.example.still_wave_music_player.data.model.SearchAllResult
import com.example.still_wave_music_player.data.model.SimilarArtist
import com.example.still_wave_music_player.data.model.Song
import com.example.still_wave_music_player.data.model.TopResult
import com.example.still_wave_music_player.data.model.TopResultType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Klien API pencarian lagu, artis, album, dan browse YouTube Music menggunakan endpoint internal YouTubei.
 */
object YouTubeMusicApi {
    private const val TAG = "MusikPlayer"

    // Konstanta konfigurasi permintaan YouTubei
    const val CLIENT_NAME = "WEB_REMIX"
    const val CLIENT_VERSION = "1.20250101.01.00"
    const val PARAMS_SONGS = "EgWKAQIIAWoMEA4QChADEAQQCRAF"
    const val PARAMS_ARTISTS = "EgWKAQIgAWoMEA4QChADEAQQCRAF"
    const val PARAMS_ALBUMS = "EgWKAQIYAWoMEA4QChADEAQQCRAF"
    const val PARAMS_PLAYLISTS = "EgWKAQIoAWoMEA4QChADEAQQCRAF"

    private const val BROWSE_ID_MOODS_AND_GENRES = "FEmusic_moods_and_genres"
    private const val BROWSE_ID_MOODS_AND_GENRES_CATEGORY = "FEmusic_moods_and_genres_category"

    private const val SEARCH_URL = "https://music.youtube.com/youtubei/v1/search?prettyPrint=false"
    private const val SUGGESTIONS_URL = "https://music.youtube.com/youtubei/v1/music/get_search_suggestions?prettyPrint=false"
    private const val NEXT_URL = "https://music.youtube.com/youtubei/v1/next?prettyPrint=false"
    private const val BROWSE_URL = "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false"
    private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36"

    private val searchAllCache = ConcurrentHashMap<String, SearchAllResult>()
    private val artistBrowseCache = ConcurrentHashMap<String, ArtistDetails>()
    private val albumBrowseCache = ConcurrentHashMap<String, AlbumDetails>()
    private val playlistBrowseCache = ConcurrentHashMap<String, OnlinePlaylistDetails>()
    private val playlistSearchCache = ConcurrentHashMap<String, List<OnlinePlaylistSearchResult>>()

    private val artistAllSongsCache = ConcurrentHashMap<String, List<Song>>()

    @Volatile
    private var moodCategoriesCache: Map<String, String>? = null

    private class HttpException(message: String) : Exception(message)

    /**
     * Mengambil daftar kategori resmi "Jenis musik & suasana" YouTube Music.
     * Return: Map dari judul kategori (mis. "Sedih") ke params browse kategori.
     * Hasil disimpan di cache memori sesi.
     */
    suspend fun browseMoodCategories(): Result<Map<String, String>> = withContext(Dispatchers.IO) {
        moodCategoriesCache?.let { return@withContext Result.success(it) }
        try {
            val responseText = browse(BROWSE_ID_MOODS_AND_GENRES)
            val map = parseMoodCategories(responseText)
            if (map.isNotEmpty()) {
                moodCategoriesCache = map
            }
            Result.success(map)
        } catch (e: UnknownHostException) {
            Log.e(TAG, "Kategori mood gagal: tidak ada internet (${e.message})")
            Result.failure(Exception("Tidak ada koneksi internet"))
        } catch (e: SocketTimeoutException) {
            Log.e(TAG, "Kategori mood gagal: batas waktu terlampaui (${e.message})")
            Result.failure(Exception("Koneksi terlalu lama"))
        } catch (e: HttpException) {
            Log.e(TAG, "Kategori mood gagal: ${e.message}")
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(TAG, "Kategori mood gagal: ${e.message}")
            Result.failure(Exception("Gagal memuat kategori"))
        }
    }

    /**
     * Mengambil isi kategori resmi "Jenis musik & suasana" berdasarkan params.
     * Return: daftar MoodCategorySection, masing-masing berisi judul bagian dan
     * daftar playlist resmi (browseId "VLRDCLAK..." dengan pageType MUSIC_PAGE_TYPE_PLAYLIST).
     */
    suspend fun browseMoodCategory(params: String): Result<List<MoodCategorySection>> =
        withContext(Dispatchers.IO) {
            val trimmed = params.trim()
            if (trimmed.isEmpty()) {
                return@withContext Result.success(emptyList())
            }
            try {
                val requestBody = buildBrowseRequestBody(BROWSE_ID_MOODS_AND_GENRES_CATEGORY, trimmed)
                val responseText = executePostRequest(BROWSE_URL, requestBody)
                val sections = parseMoodCategoryContent(responseText)
                Result.success(sections)
            } catch (e: UnknownHostException) {
                Log.e(TAG, "Isi kategori mood gagal: tidak ada internet (${e.message})")
                Result.failure(Exception("Tidak ada koneksi internet"))
            } catch (e: SocketTimeoutException) {
                Log.e(TAG, "Isi kategori mood gagal: batas waktu terlampaui (${e.message})")
                Result.failure(Exception("Koneksi terlalu lama"))
            } catch (e: HttpException) {
                Log.e(TAG, "Isi kategori mood gagal: ${e.message}")
                Result.failure(e)
            } catch (e: Exception) {
                Log.e(TAG, "Isi kategori mood gagal: ${e.message}")
                Result.failure(Exception("Gagal memuat kategori"))
            }
        }

    /**
     * Mem-parsing respons daftar kategori menjadi Map<Judul, Params>.
     * Parser tahan terhadap field yang hilang (tidak akan crash).
     */
    private fun parseMoodCategories(jsonStr: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        try {
            val root = JSONObject(jsonStr)
            val contents = root.optJSONObject("contents")
                ?.optJSONObject("singleColumnBrowseResultsRenderer")
                ?.optJSONArray("tabs")
                ?.optJSONObject(0)
                ?.optJSONObject("tabRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("sectionListRenderer")
                ?.optJSONArray("contents")
                ?: return result

            for (i in 0 until contents.length()) {
                val section = contents.optJSONObject(i) ?: continue
                val grid = section.optJSONObject("gridRenderer") ?: continue
                val items = grid.optJSONArray("items") ?: continue
                for (j in 0 until items.length()) {
                    val item = items.optJSONObject(j) ?: continue
                    val nav = item.optJSONObject("musicNavigationButtonRenderer") ?: continue
                    val title = nav.optJSONObject("buttonText")
                        ?.optJSONArray("runs")
                        ?.optJSONObject(0)
                        ?.optString("text")
                        ?.trim()
                        .orEmpty()
                    val params = nav.optJSONObject("clickCommand")
                        ?.optJSONObject("browseEndpoint")
                        ?.optString("params")
                        ?.trim()
                        .orEmpty()
                    if (title.isNotBlank() && params.isNotBlank()) {
                        result[title] = params
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Gagal mem-parsing kategori mood: ${e.message}")
        }
        return result
    }

    /**
     * Mem-parsing respons isi kategori menjadi daftar MoodCategorySection.
     * Setiap item pada carousel harus bertipe MUSIC_PAGE_TYPE_PLAYLIST.
     * Parser tahan terhadap field yang hilang (tidak akan crash).
     */
    private fun parseMoodCategoryContent(jsonStr: String): List<MoodCategorySection> {
        val results = mutableListOf<MoodCategorySection>()
        try {
            val root = JSONObject(jsonStr)
            val contents = root.optJSONObject("contents")
                ?.optJSONObject("singleColumnBrowseResultsRenderer")
                ?.optJSONArray("tabs")
                ?.optJSONObject(0)
                ?.optJSONObject("tabRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("sectionListRenderer")
                ?.optJSONArray("contents")
                ?: return results

            for (i in 0 until contents.length()) {
                val carousel = contents.optJSONObject(i)
                    ?.optJSONObject("musicCarouselShelfRenderer") ?: continue
                val sectionTitle = extractRunsText(
                    carousel.optJSONObject("header")
                        ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                        ?.optJSONObject("title")
                )
                if (sectionTitle.isBlank()) continue

                val playlists = mutableListOf<OnlinePlaylistSearchResult>()
                val items = carousel.optJSONArray("contents") ?: continue
                for (j in 0 until items.length()) {
                    val item = items.optJSONObject(j)
                        ?.optJSONObject("musicTwoRowItemRenderer") ?: continue
                    val title = extractRunsText(item.optJSONObject("title"))
                    if (title.isBlank()) continue

                    val nav = item.optJSONObject("navigationEndpoint")
                        ?.optJSONObject("browseEndpoint")
                    val browseId = nav?.optString("browseId")?.trim().orEmpty()
                    if (browseId.isBlank()) continue

                    val pageType = nav
                        ?.optJSONObject("browseEndpointContextSupportedConfigs")
                        ?.optJSONObject("browseEndpointContextMusicConfig")
                        ?.optString("pageType")
                    if (pageType != "MUSIC_PAGE_TYPE_PLAYLIST") continue

                    val thumbs = item.optJSONObject("thumbnailRenderer")
                        ?.optJSONObject("musicThumbnailRenderer")
                        ?.optJSONObject("thumbnail")
                        ?.optJSONArray("thumbnails")
                    var thumbUrl: String? = null
                    if (thumbs != null && thumbs.length() > 0) {
                        thumbUrl = thumbs.optJSONObject(thumbs.length() - 1)?.optString("url")
                    }

                    playlists.add(
                        OnlinePlaylistSearchResult(
                            browseId = browseId,
                            title = title,
                            author = "YouTube Music",
                            songCount = null,
                            thumbnailUrl = upgradeThumbnailUrl(thumbUrl)
                        )
                    )
                }
                if (playlists.isNotEmpty()) {
                    results.add(MoodCategorySection(title = sectionTitle, playlists = playlists))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Gagal mem-parsing isi kategori mood: ${e.message}")
        }
        return results
    }

    /**
     * Mencari lagu dari YouTube Music di Dispatchers.IO.
     * Mengembalikan Result berisi daftar Song (maksimal 25 item).
     */
    suspend fun cari(kueri: String): Result<List<Song>> = withContext(Dispatchers.IO) {
        val trimmedQuery = kueri.trim()
        if (trimmedQuery.isEmpty()) {
            return@withContext Result.success(emptyList())
        }

        try {
            var songs = parseSongsFromResponse(executeSearchRequest(trimmedQuery, PARAMS_SONGS))
            if (songs.isEmpty()) {
                songs = parseSongsFromResponse(executeSearchRequest(trimmedQuery, null))
            }
            Result.success(songs)
        } catch (e: UnknownHostException) {
            Log.e(TAG, "Pencarian YouTube Music gagal: tidak ada internet (${e.message})")
            Result.failure(Exception("Tidak ada koneksi internet"))
        } catch (e: SocketTimeoutException) {
            Log.e(TAG, "Pencarian YouTube Music gagal: batas waktu terlampaui (${e.message})")
            Result.failure(Exception("Koneksi terlalu lama"))
        } catch (e: HttpException) {
            Log.e(TAG, "Pencarian YouTube Music gagal: ${e.message}")
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(TAG, "Pencarian YouTube Music gagal: ${e.message}")
            Result.failure(Exception("Gagal memuat hasil"))
        }
    }

    /**
     * Mencari hasil gabungan ("Semua") dari YouTube Music: hasil teratas, lagu, artis, dan album.
     */
    suspend fun searchAll(kueri: String): Result<SearchAllResult> = withContext(Dispatchers.IO) {
        val trimmedQuery = kueri.trim()
        if (trimmedQuery.isEmpty()) {
            return@withContext Result.success(SearchAllResult())
        }

        val cached = searchAllCache[trimmedQuery]
        if (cached != null) {
            return@withContext Result.success(cached)
        }

        try {
            val responseText = executeSearchRequest(trimmedQuery, null)
            val result = parseSearchAllFromResponse(responseText, trimmedQuery)
            searchAllCache[trimmedQuery] = result
            Result.success(result)
        } catch (e: UnknownHostException) {
            Log.e(TAG, "Pencarian Semua gagal: tidak ada internet (${e.message})")
            Result.failure(Exception("Tidak ada koneksi internet"))
        } catch (e: SocketTimeoutException) {
            Log.e(TAG, "Pencarian Semua gagal: batas waktu terlampaui (${e.message})")
            Result.failure(Exception("Koneksi terlalu lama"))
        } catch (e: HttpException) {
            Log.e(TAG, "Pencarian Semua gagal: ${e.message}")
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(TAG, "Pencarian Semua gagal: ${e.message}")
            Result.failure(Exception("Gagal memuat hasil"))
        }
    }

    /**
     * Mengambil daftar lagu radio serupa dari YouTube Music di Dispatchers.IO.
     * Mengembalikan Result berisi daftar Song (maksimal 30 item tanpa duplikat).
     */
    suspend fun radio(videoId: String, seedArtist: String? = null): Result<List<Song>> = withContext(Dispatchers.IO) {
        val trimmedId = videoId.trim()
        if (trimmedId.isEmpty()) {
            return@withContext Result.success(emptyList())
        }

        try {
            val responseText = executePostRequest(NEXT_URL, buildRadioRequestBody(trimmedId))
            val songs = parseRadioFromResponse(responseText, trimmedId, seedArtist)
            Result.success(songs)
        } catch (e: UnknownHostException) {
            Log.e(TAG, "Radio YouTube Music gagal: tidak ada internet (${e.message})")
            Result.failure(Exception("Tidak ada koneksi internet"))
        } catch (e: SocketTimeoutException) {
            Log.e(TAG, "Radio YouTube Music gagal: batas waktu terlampaui (${e.message})")
            Result.failure(Exception("Koneksi terlalu lama"))
        } catch (e: HttpException) {
            Log.e(TAG, "Radio YouTube Music gagal: ${e.message}")
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(TAG, "Radio YouTube Music gagal: ${e.message}")
            Result.failure(Exception("Gagal memuat radio"))
        }
    }

    /**
     * Mencari artis dari YouTube Music di Dispatchers.IO.
     */
    suspend fun searchArtists(kueri: String): Result<List<ArtistSearchResult>> = withContext(Dispatchers.IO) {
        val trimmedQuery = kueri.trim()
        if (trimmedQuery.isEmpty()) {
            return@withContext Result.success(emptyList())
        }

        try {
            var artists = parseArtistsFromResponse(executeSearchRequest(trimmedQuery, PARAMS_ARTISTS), filterByPageType = false)
            if (artists.isEmpty()) {
                artists = parseArtistsFromResponse(executeSearchRequest(trimmedQuery, null), filterByPageType = true)
            }
            Result.success(artists)
        } catch (e: UnknownHostException) {
            Log.e(TAG, "Pencarian artis gagal: tidak ada internet (${e.message})")
            Result.failure(Exception("Tidak ada koneksi internet"))
        } catch (e: SocketTimeoutException) {
            Log.e(TAG, "Pencarian artis gagal: batas waktu terlampaui (${e.message})")
            Result.failure(Exception("Koneksi terlalu lama"))
        } catch (e: HttpException) {
            Log.e(TAG, "Pencarian artis gagal: ${e.message}")
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(TAG, "Pencarian artis gagal: ${e.message}")
            Result.failure(Exception("Gagal memuat artis"))
        }
    }

    /**
     * Mencari album dari YouTube Music di Dispatchers.IO.
     */
    suspend fun searchAlbums(kueri: String): Result<List<AlbumSearchResult>> = withContext(Dispatchers.IO) {
        val trimmedQuery = kueri.trim()
        if (trimmedQuery.isEmpty()) {
            return@withContext Result.success(emptyList())
        }

        try {
            var albums = parseAlbumsFromResponse(executeSearchRequest(trimmedQuery, PARAMS_ALBUMS), filterByPageType = false)
            if (albums.isEmpty()) {
                albums = parseAlbumsFromResponse(executeSearchRequest(trimmedQuery, null), filterByPageType = true)
            }
            Result.success(albums)
        } catch (e: UnknownHostException) {
            Log.e(TAG, "Pencarian album gagal: tidak ada internet (${e.message})")
            Result.failure(Exception("Tidak ada koneksi internet"))
        } catch (e: SocketTimeoutException) {
            Log.e(TAG, "Pencarian album gagal: batas waktu terlampaui (${e.message})")
            Result.failure(Exception("Koneksi terlalu lama"))
        } catch (e: HttpException) {
            Log.e(TAG, "Pencarian album gagal: ${e.message}")
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(TAG, "Pencarian album gagal: ${e.message}")
            Result.failure(Exception("Gagal memuat album"))
        }
    }

    /**
     * Mencari playlist dari YouTube Music di Dispatchers.IO dengan filter Playlist.
     */
    suspend fun searchPlaylists(kueri: String): Result<List<OnlinePlaylistSearchResult>> = withContext(Dispatchers.IO) {
        val trimmedQuery = kueri.trim()
        if (trimmedQuery.isEmpty()) {
            return@withContext Result.success(emptyList())
        }

        val cached = playlistSearchCache[trimmedQuery]
        if (cached != null) {
            return@withContext Result.success(cached)
        }

        try {
            var playlists = parsePlaylistsFromResponse(executeSearchRequest(trimmedQuery, PARAMS_PLAYLISTS))
            if (playlists.isEmpty()) {
                playlists = parsePlaylistsFromResponse(executeSearchRequest(trimmedQuery, null))
            }
            playlistSearchCache[trimmedQuery] = playlists
            Result.success(playlists)
        } catch (e: UnknownHostException) {
            Log.e(TAG, "Pencarian playlist gagal: tidak ada internet (${e.message})")
            Result.failure(Exception("Tidak ada koneksi internet"))
        } catch (e: SocketTimeoutException) {
            Log.e(TAG, "Pencarian playlist gagal: batas waktu terlampaui (${e.message})")
            Result.failure(Exception("Koneksi terlalu lama"))
        } catch (e: HttpException) {
            Log.e(TAG, "Pencarian playlist gagal: ${e.message}")
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(TAG, "Pencarian playlist gagal: ${e.message}")
            Result.failure(Exception("Gagal memuat playlist"))
        }
    }

    /**
     * Mengambil saran pencarian otomatis dari endpoint InnerTube YouTube Music.
     */
    suspend fun getSearchSuggestions(kueri: String): Result<List<String>> = withContext(Dispatchers.IO) {
        val trimmedQuery = kueri.trim()
        if (trimmedQuery.isEmpty()) {
            return@withContext Result.success(emptyList())
        }

        try {
            val requestBody = buildSuggestionsRequestBody(trimmedQuery)
            val responseText = executePostRequest(SUGGESTIONS_URL, requestBody)
            val suggestions = parseSuggestionsFromResponse(responseText)
            Result.success(suggestions)
        } catch (e: UnknownHostException) {
            Log.e(TAG, "Saran YouTube Music gagal: tidak ada internet (${e.message})")
            Result.failure(Exception("Tidak ada koneksi internet"))
        } catch (e: SocketTimeoutException) {
            Log.e(TAG, "Saran YouTube Music gagal: batas waktu terlampaui (${e.message})")
            Result.failure(Exception("Koneksi terlalu lama"))
        } catch (e: HttpException) {
            Log.e(TAG, "Saran YouTube Music gagal: ${e.message}")
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(TAG, "Saran YouTube Music gagal: ${e.message}")
            Result.failure(Exception("Gagal memuat saran"))
        }
    }

    /**
     * Mengambil lirik lagu bawaan YouTube Music dari tab Lirik respon "next" lalu browse lyrics.
     */
    suspend fun fetchLyrics(videoId: String): Result<String?> = withContext(Dispatchers.IO) {
        val trimmedId = videoId.trim()
        if (trimmedId.isEmpty()) return@withContext Result.success(null)

        try {
            val responseText = executePostRequest(NEXT_URL, buildWatchNextLyricsRequestBody(trimmedId))
            val root = JSONObject(responseText)
            val tabs = root.optJSONObject("contents")
                ?.optJSONObject("singleColumnMusicWatchNextResultsRenderer")
                ?.optJSONObject("tabbedRenderer")
                ?.optJSONObject("watchNextTabbedResultsRenderer")
                ?.optJSONArray("tabs") ?: return@withContext Result.success(null)

            var lyricsBrowseId: String? = null
            for (i in 0 until tabs.length()) {
                val tab = tabs.optJSONObject(i)?.optJSONObject("tabRenderer") ?: continue
                val title = tab.optString("title").lowercase(Locale.ROOT)
                val browseId = tab.optJSONObject("endpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?.optString("browseId")

                if (browseId != null && (title.contains("lirik") || title.contains("lyric") || browseId.startsWith("MPLY"))) {
                    lyricsBrowseId = browseId
                    break
                }
            }

            if (lyricsBrowseId.isNullOrBlank()) {
                return@withContext Result.success(null)
            }

            val browseText = browse(lyricsBrowseId)
            val browseRoot = JSONObject(browseText)
            val contents = browseRoot.optJSONObject("contents")
                ?.optJSONObject("sectionListRenderer")
                ?.optJSONArray("contents") ?: return@withContext Result.success(null)

            var lyricsText: String? = null
            for (i in 0 until contents.length()) {
                val shelf = contents.optJSONObject(i)?.optJSONObject("musicDescriptionShelfRenderer") ?: continue
                val runs = shelf.optJSONObject("description")?.optJSONArray("runs") ?: continue
                val sb = StringBuilder()
                for (j in 0 until runs.length()) {
                    val runText = runs.optJSONObject(j)?.optString("text")
                    if (!runText.isNullOrEmpty()) {
                        sb.append(runText)
                    }
                }
                val text = sb.toString().trim()
                if (text.isNotEmpty()) {
                    lyricsText = text
                    break
                }
            }

            Result.success(lyricsText)
        } catch (e: Exception) {
            Log.w(TAG, "Gagal mengambil lirik YouTube Music untuk $trimmedId: ${e.message}")
            Result.success(null)
        }
    }

    /**
     * Mengambil data mentah browse dari YouTube Music di Dispatchers.IO.
     */
    suspend fun browse(browseId: String): String = withContext(Dispatchers.IO) {
        executePostRequest(BROWSE_URL, buildBrowseRequestBody(browseId))
    }

    /**
     * Mengambil rincian album dari YouTube Music di Dispatchers.IO dengan cache memori sesi.
     */
    suspend fun browseAlbum(browseId: String): Result<AlbumDetails> = withContext(Dispatchers.IO) {
        val cached = albumBrowseCache[browseId]
        if (cached != null) {
            return@withContext Result.success(cached)
        }

        try {
            val responseText = browse(browseId)
            val details = parseAlbumDetails(browseId, responseText)
            albumBrowseCache[browseId] = details
            Result.success(details)
        } catch (e: UnknownHostException) {
            Log.e(TAG, "Browse album gagal: tidak ada internet (${e.message})")
            Result.failure(Exception("Tidak ada koneksi internet"))
        } catch (e: SocketTimeoutException) {
            Log.e(TAG, "Browse album gagal: batas waktu terlampaui (${e.message})")
            Result.failure(Exception("Koneksi terlalu lama"))
        } catch (e: HttpException) {
            Log.e(TAG, "Browse album gagal: ${e.message}")
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(TAG, "Browse album gagal: ${e.message}")
            Result.failure(Exception("Gagal memuat album"))
        }
    }

    /**
     * Mengambil rincian playlist online dari YouTube Music di Dispatchers.IO dengan cache memori sesi.
     */
    suspend fun browsePlaylist(browseId: String): Result<OnlinePlaylistDetails> = withContext(Dispatchers.IO) {
        val cached = playlistBrowseCache[browseId]
        if (cached != null) {
            return@withContext Result.success(cached)
        }

        try {
            val responseText = browse(browseId)
            val details = parsePlaylistDetails(browseId, responseText)
            playlistBrowseCache[browseId] = details
            Result.success(details)
        } catch (e: UnknownHostException) {
            Log.e(TAG, "Browse playlist gagal: tidak ada internet (${e.message})")
            Result.failure(Exception("Tidak ada koneksi internet"))
        } catch (e: SocketTimeoutException) {
            Log.e(TAG, "Browse playlist gagal: batas waktu terlampaui (${e.message})")
            Result.failure(Exception("Koneksi terlalu lama"))
        } catch (e: HttpException) {
            Log.e(TAG, "Browse playlist gagal: ${e.message}")
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(TAG, "Browse playlist gagal: ${e.message}")
            Result.failure(Exception("Gagal memuat daftar putar"))
        }
    }

    /**
     * Mengambil rincian artis dari YouTube Music di Dispatchers.IO dengan cache memori sesi.
     */
    suspend fun browseArtist(browseId: String): Result<ArtistDetails> = withContext(Dispatchers.IO) {
        val cached = artistBrowseCache[browseId]
        if (cached != null) {
            return@withContext Result.success(cached)
        }


        try {
            val responseText = browse(browseId)
            val details = parseArtistDetails(browseId, responseText)
            artistBrowseCache[browseId] = details
            Result.success(details)
        } catch (e: UnknownHostException) {
            Log.e(TAG, "Browse artis gagal: tidak ada internet (${e.message})")
            Result.failure(Exception("Tidak ada koneksi internet"))
        } catch (e: SocketTimeoutException) {
            Log.e(TAG, "Browse artis gagal: batas waktu terlampaui (${e.message})")
            Result.failure(Exception("Koneksi terlalu lama"))
        } catch (e: HttpException) {
            Log.e(TAG, "Browse artis gagal: ${e.message}")
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(TAG, "Browse artis gagal: ${e.message}")
            Result.failure(Exception("Gagal memuat artis"))
        }
    }
    /**
     * Mengambil SEMUA lagu artis dari YouTube Music.
     * Alur:
     *   1. Browse halaman artis untuk mendapatkan allSongsBrowseId (playlist ID semua lagu).
     *   2. Browse playlist tersebut.
     *   3. Parse lagu dari musicPlaylistShelfRenderer atau musicShelfRenderer.
     *   4. Baca token continuation berulang sampai habis / batas aman 500 lagu.
     * Hasil di-cache per browseId (memori sesi).
     * Fallback: kalau tidak ada playlist, pakai topSongs dari parseArtistDetails.
     */
    suspend fun browseArtistAllSongs(browseId: String): Result<List<Song>> = withContext(Dispatchers.IO) {
        val cached = artistAllSongsCache[browseId]
        if (cached != null) return@withContext Result.success(cached)

        try {
            // Langkah 1: Ambil detail artis untuk mendapatkan allSongsBrowseId
            val artistResponse = browse(browseId)
            val artistDetails = parseArtistDetails(browseId, artistResponse)
            val playlistBrowseId = artistDetails.allSongsBrowseId
            val playlistParams = artistDetails.allSongsParams

            val allSongs = mutableListOf<Song>()
            val seenVideoIds = mutableSetOf<String>()
            val artistName = artistDetails.name

            if (!playlistBrowseId.isNullOrBlank()) {
                // Langkah 2: Browse playlist semua lagu artis
                val body = buildBrowseRequestBody(playlistBrowseId, playlistParams)
                val playlistResponse = executePostRequest(BROWSE_URL, body)
                val playlistRoot = JSONObject(playlistResponse)

                // Parse dari musicPlaylistShelfRenderer atau musicShelfRenderer
                val playlistShelves = mutableListOf<JSONObject>()
                findAllObjectsNamed(playlistRoot, "musicPlaylistShelfRenderer", playlistShelves)
                if (playlistShelves.isEmpty()) {
                    findAllObjectsNamed(playlistRoot, "musicShelfRenderer", playlistShelves)
                }

                for (shelf in playlistShelves) {
                    val contents = shelf.optJSONArray("contents") ?: continue
                    for (i in 0 until contents.length()) {
                        val wrapper = contents.optJSONObject(i) ?: continue
                        // Skip continuationItemRenderer (akan ditangani di bawah)
                        if (wrapper.has("continuationItemRenderer")) continue
                        val item = wrapper.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                        val song = parseArtistSongItem(item, browseId) ?: continue
                        val vId = song.videoId ?: continue
                        if (seenVideoIds.add(vId)) allSongs.add(song.copy(artist = song.artist.ifBlank { artistName }))
                    }

                    // Cek continuation token dari continuationItemRenderer di contents
                    var nextToken: String? = null
                    val lastItem = contents.optJSONObject(contents.length() - 1)
                    val contItem = lastItem?.optJSONObject("continuationItemRenderer")
                    if (contItem != null) {
                        nextToken = contItem
                            .optJSONObject("continuationEndpoint")
                            ?.optJSONObject("continuationCommand")
                            ?.optString("token")?.takeIf { it.isNotBlank() }
                    }
                    // Fallback: cek continuations array di shelf
                    if (nextToken.isNullOrBlank()) {
                        nextToken = extractContinuationToken(shelf)
                    }

                    // Langkah 3: Pagination continuation (ambil SEMUA lagu sampai token habis)
                    var safety = 0
                    while (!nextToken.isNullOrBlank() && safety < 50 && allSongs.size < 2000) {
                        safety++
                        val contText = executeContinuation(nextToken) ?: break
                        val contRoot = runCatching { JSONObject(contText) }.getOrNull() ?: break

                        // Respons continuation YouTubei bisa berbentuk:
                        // 1. onResponseReceivedActions -> appendContinuationItemsAction (format playlist standar modern)
                        // 2. continuationContents -> musicPlaylistShelfContinuation / musicShelfContinuation (format legacy)
                        var newCount = 0
                        var nextFoundToken: String? = null

                        val actions = contRoot.optJSONArray("onResponseReceivedActions")
                        if (actions != null && actions.length() > 0) {
                            for (aIdx in 0 until actions.length()) {
                                val act = actions.optJSONObject(aIdx) ?: continue
                                val appendAction = act.optJSONObject("appendContinuationItemsAction") ?: continue
                                val contItems = appendAction.optJSONArray("continuationItems") ?: continue
                                for (i in 0 until contItems.length()) {
                                    val wrapper = contItems.optJSONObject(i) ?: continue
                                    val contItemRenderer = wrapper.optJSONObject("continuationItemRenderer")
                                    if (contItemRenderer != null) {
                                        nextFoundToken = contItemRenderer
                                            .optJSONObject("continuationEndpoint")
                                            ?.optJSONObject("continuationCommand")
                                            ?.optString("token")?.takeIf { it.isNotBlank() }
                                        continue
                                    }
                                    val item = wrapper.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                                    val song = parseArtistSongItem(item, browseId) ?: continue
                                    val vId = song.videoId ?: continue
                                    if (seenVideoIds.add(vId)) {
                                        allSongs.add(song.copy(artist = song.artist.ifBlank { artistName }))
                                        newCount++
                                    }
                                }
                            }
                        } else {
                            val contShelf = contRoot.optJSONObject("continuationContents")
                                ?.let { cc ->
                                    cc.optJSONObject("musicPlaylistShelfContinuation")
                                        ?: cc.optJSONObject("musicShelfContinuation")
                                }

                            val contContents = contShelf?.optJSONArray("contents")
                            if (contContents != null && contContents.length() > 0) {
                                for (i in 0 until contContents.length()) {
                                    val wrapper = contContents.optJSONObject(i) ?: continue
                                    if (wrapper.has("continuationItemRenderer")) continue
                                    val item = wrapper.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                                    val song = parseArtistSongItem(item, browseId) ?: continue
                                    val vId = song.videoId ?: continue
                                    if (seenVideoIds.add(vId)) {
                                        allSongs.add(song.copy(artist = song.artist.ifBlank { artistName }))
                                        newCount++
                                    }
                                }

                                val contLastItem = contContents.optJSONObject(contContents.length() - 1)
                                val contContItem = contLastItem?.optJSONObject("continuationItemRenderer")
                                if (contContItem != null) {
                                    nextFoundToken = contContItem
                                        .optJSONObject("continuationEndpoint")
                                        ?.optJSONObject("continuationCommand")
                                        ?.optString("token")?.takeIf { it.isNotBlank() }
                                }
                                if (nextFoundToken.isNullOrBlank()) {
                                    nextFoundToken = extractContinuationToken(contShelf)
                                }
                            }
                        }

                        if (newCount == 0 && nextFoundToken.isNullOrBlank()) break
                        nextToken = nextFoundToken
                    }
                }
            }

            // Fallback: kalau tidak ada playlist atau hasilnya kosong, pakai topSongs
            if (allSongs.isEmpty()) {
                allSongs.addAll(artistDetails.topSongs)
            }

            artistAllSongsCache[browseId] = allSongs
            Result.success(allSongs)
        } catch (e: UnknownHostException) {
            Log.e(TAG, "Lagu artis gagal: tidak ada internet (${e.message})")
            Result.failure(Exception("Tidak ada koneksi internet"))
        } catch (e: SocketTimeoutException) {
            Log.e(TAG, "Lagu artis gagal: batas waktu (${e.message})")
            Result.failure(Exception("Koneksi terlalu lama"))
        } catch (e: HttpException) {
            Log.e(TAG, "Lagu artis gagal: ${e.message}")
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(TAG, "Lagu artis gagal: ${e.message}")
            Result.failure(Exception("Gagal memuat lagu artis"))
        }
    }

    /** Cache memori untuk discography rilis artis (Album / Single) */
    private val artistReleasesCache = ConcurrentHashMap<String, List<AlbumSearchResult>>()

    /**
     * Mengambil daftar lengkap rilisan artis (Album atau Single & EP) via endpoint discography atau artis.
     * @param artistBrowseId ID artis (misal UC...)
     * @param targetBrowseId ID browse spesifik untuk discography (misal MPAD... atau kosong)
     * @param targetParams params untuk discography (misal ggMI...)
     * @param isSingle true jika ingin mengambil Single & EP, false jika Album
     */
    suspend fun browseArtistReleases(
        artistBrowseId: String,
        targetBrowseId: String?,
        targetParams: String?,
        isSingle: Boolean
    ): Result<List<AlbumSearchResult>> = withContext(Dispatchers.IO) {
        val cacheKey = "${artistBrowseId}_${if (isSingle) "singles" else "albums"}"
        val cached = artistReleasesCache[cacheKey]
        if (cached != null) {
            return@withContext Result.success(cached)
        }

        try {
            // Ambil detail artis terlebih dahulu jika targetBrowseId null
            var effBrowseId = targetBrowseId
            var effParams = targetParams
            var artistName = ""
            var fallbackReleases: List<AlbumSearchResult> = emptyList()

            val detailsRes = browseArtist(artistBrowseId)
            if (detailsRes.isSuccess) {
                val details = detailsRes.getOrNull()
                if (details != null) {
                    artistName = details.name
                    fallbackReleases = if (isSingle) details.singles else details.albums
                    if (effBrowseId.isNullOrBlank()) {
                        effBrowseId = if (isSingle) details.singlesBrowseId else details.albumsBrowseId
                        effParams = if (isSingle) details.singlesParams else details.albumsParams
                    }
                }
            }

            // Jika tidak ada target browseId discography atau untuk Album yang sudah lengkap dari artist details
            if (effBrowseId.isNullOrBlank()) {
                if (fallbackReleases.isNotEmpty()) {
                    artistReleasesCache[cacheKey] = fallbackReleases
                    return@withContext Result.success(fallbackReleases)
                }
                return@withContext Result.success(emptyList())
            }

            // Panggil endpoint browse untuk discography
            val requestBody = buildBrowseRequestBody(effBrowseId, effParams)
            val responseText = executePostRequest(BROWSE_URL, requestBody)
            val rootJson = JSONObject(responseText)
            val releases = mutableListOf<AlbumSearchResult>()
            val seenBrowseIds = mutableSetOf<String>()

            fun parseTwoRowItems(container: Any) {
                val twoRowItems = mutableListOf<JSONObject>()
                findAllObjectsNamed(container, "musicTwoRowItemRenderer", twoRowItems)
                for (twoRow in twoRowItems) {
                    val itemTitle = extractRunsText(twoRow.optJSONObject("title"))
                    val subtitle = extractRunsText(twoRow.optJSONObject("subtitle"))
                    val itemBrowseId = twoRow.optJSONObject("navigationEndpoint")
                        ?.optJSONObject("browseEndpoint")
                        ?.optString("browseId")
                        ?: findBrowseEndpointWithPrefix(twoRow, "MPRE")

                    if (itemBrowseId.isNullOrBlank() || itemTitle.isBlank() || !itemBrowseId.startsWith("MPRE") || !seenBrowseIds.add(itemBrowseId)) {
                        continue
                    }

                    val year = Regex("""\b(19\d{2}|20\d{2})\b""").find(subtitle)?.value

                    val thumbObj = twoRow.optJSONObject("thumbnailRenderer")
                        ?.optJSONObject("musicThumbnailRenderer")
                        ?.optJSONObject("thumbnail")
                    val thumbs = thumbObj?.optJSONArray("thumbnails")
                    var thumbUrl: String? = null
                    if (thumbs != null && thumbs.length() > 0) {
                        val lastThumb = thumbs.optJSONObject(thumbs.length() - 1)
                        thumbUrl = upgradeThumbnailUrl(lastThumb?.optString("url"))
                    }

                    releases.add(
                        AlbumSearchResult(
                            browseId = itemBrowseId,
                            title = itemTitle,
                            artist = artistName,
                            year = year,
                            thumbnailUrl = thumbUrl
                        )
                    )
                }
            }

            parseTwoRowItems(rootJson)

            // Loop continuation jika ada
            var nextToken = extractContinuationToken(rootJson)
            var pageCount = 0
            val maxPages = 30

            while (!nextToken.isNullOrBlank() && pageCount < maxPages) {
                pageCount++
                val contText = executeContinuation(nextToken) ?: break
                val contRoot = runCatching { JSONObject(contText) }.getOrNull() ?: break
                val prevSize = releases.size
                parseTwoRowItems(contRoot)

                var newFoundToken: String? = null
                val actions = contRoot.optJSONArray("onResponseReceivedActions")
                if (actions != null && actions.length() > 0) {
                    for (aIdx in 0 until actions.length()) {
                        val act = actions.optJSONObject(aIdx) ?: continue
                        val appendAction = act.optJSONObject("appendContinuationItemsAction") ?: continue
                        val items = appendAction.optJSONArray("continuationItems") ?: continue
                        for (idx in 0 until items.length()) {
                            val cItem = items.optJSONObject(idx)?.optJSONObject("continuationItemRenderer")
                            if (cItem != null) {
                                newFoundToken = cItem.optJSONObject("continuationEndpoint")
                                    ?.optJSONObject("continuationCommand")
                                    ?.optString("token")?.takeIf { it.isNotBlank() }
                                break
                            }
                        }
                    }
                }

                if (releases.size == prevSize && newFoundToken.isNullOrBlank()) break
                nextToken = newFoundToken
            }

            if (releases.isEmpty() && fallbackReleases.isNotEmpty()) {
                releases.addAll(fallbackReleases)
            }

            artistReleasesCache[cacheKey] = releases
            Result.success(releases)
        } catch (e: Exception) {
            Log.e(TAG, "Gagal memuat rilisan artis: ${e.message}")
            Result.failure(Exception("Gagal memuat daftar rilisan: ${e.message}"))
        }
    }

    /** Cari musicShelfRenderer pertama yang berisi musicResponsiveListItemRenderer (shelf "Lagu"/"Songs"). */
    private fun findFirstSongsShelf(root: JSONObject): JSONObject? {
        val shelves = mutableListOf<JSONObject>()
        findAllObjectsNamed(root, "musicShelfRenderer", shelves)
        for (shelf in shelves) {
            val items = mutableListOf<JSONObject>()
            findItemRenderers(shelf, items)
            if (items.isNotEmpty()) return shelf
        }
        return null
    }

    /** Ambil token continuation dari "nextContinuationData" atau "reloadContinuationData". */
    private fun extractContinuationToken(container: JSONObject): String? {
        val continuations = container.optJSONArray("continuations") ?: return null
        for (i in 0 until continuations.length()) {
            val cont = continuations.optJSONObject(i) ?: continue
            val next = cont.optJSONObject("nextContinuationData")
                ?: cont.optJSONObject("reloadContinuationData")
            val token = next?.optString("continuation")?.takeIf { it.isNotBlank() }
            if (token != null) return token
        }
        return null
    }

    /** Kirim permintaan continuation ke endpoint browse. */
    private fun executeContinuation(continuation: String): String? = runCatching {
        executePostRequest(BROWSE_URL, buildContinuationRequestBody(continuation))
    }.onFailure { Log.w(TAG, "Continuation gagal: ${it.message}") }.getOrNull()

    /** Body JSON untuk continuation: context + continuation saja. */
    private fun buildContinuationRequestBody(continuation: String): String {
        val clientObj = JSONObject().apply {
            put("clientName", CLIENT_NAME)
            put("clientVersion", CLIENT_VERSION)
            put("hl", "id")
            put("gl", "ID")
        }
        val contextObj = JSONObject().apply { put("client", clientObj) }
        val rootObj = JSONObject().apply {
            put("context", contextObj)
            put("continuation", continuation)
        }
        return rootObj.toString()
    }

    /** Parse satu item lagu dari shelf artis. artistBrowseId selalu diisi browseId artis. */
    private fun parseArtistSongItem(item: JSONObject, artistBrowseId: String): Song? {
        val videoId = item.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: findWatchEndpointVideoId(item)
            ?: return null
        val song = parseSongItem(item, videoId) ?: return null
        return song.copy(artistBrowseId = song.artistBrowseId ?: artistBrowseId)
    }

    /**
     * Menjalankan permintaan HTTP POST umum ke YouTube Music.
     */
    fun executePostRequest(urlStr: String, requestBody: String): String {
        val url = URL(urlStr)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 10_000
            doOutput = true
            doInput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Origin", "https://music.youtube.com")
            setRequestProperty("Referer", "https://music.youtube.com/")
        }

        conn.outputStream.use { os ->
            os.write(requestBody.toByteArray(Charsets.UTF_8))
            os.flush()
        }

        val responseCode = conn.responseCode
        if (responseCode != 200) {
            throw HttpException("Server menolak permintaan (kode $responseCode)")
        }

        return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    /**
     * Menjalankan permintaan HTTP POST pencarian ke YouTube Music.
     */
    private fun executeSearchRequest(query: String, params: String?): String {
        val requestBody = buildRequestBody(query, params)
        return executePostRequest(SEARCH_URL, requestBody)
    }

    /**
     * Membangun payload JSON untuk request YouTubei pencarian.
     */
    private fun buildRequestBody(query: String, params: String?): String {
        val clientObj = JSONObject().apply {
            put("clientName", CLIENT_NAME)
            put("clientVersion", CLIENT_VERSION)
            put("hl", "id")
            put("gl", "ID")
        }
        val contextObj = JSONObject().apply {
            put("client", clientObj)
        }
        val rootObj = JSONObject().apply {
            put("context", contextObj)
            put("query", query)
            if (!params.isNullOrBlank()) {
                put("params", params)
            }
        }
        return rootObj.toString()
    }

    /**
     * Membangun payload JSON untuk request saran pencarian YouTube Music.
     */
    private fun buildSuggestionsRequestBody(query: String): String {
        val clientObj = JSONObject().apply {
            put("clientName", CLIENT_NAME)
            put("clientVersion", CLIENT_VERSION)
            put("hl", "id")
            put("gl", "ID")
        }
        val contextObj = JSONObject().apply {
            put("client", clientObj)
        }
        val rootObj = JSONObject().apply {
            put("context", contextObj)
            put("input", query)
        }
        return rootObj.toString()
    }

    /**
     * Mem-parsing daftar saran pencarian dari respons JSON YouTube Music.
     */
    private fun parseSuggestionsFromResponse(jsonStr: String): List<String> {
        val list = mutableListOf<String>()
        try {
            val root = JSONObject(jsonStr)
            val contents = root.optJSONArray("contents") ?: return emptyList()
            for (i in 0 until contents.length()) {
                val section = contents.optJSONObject(i)?.optJSONObject("searchSuggestionsSectionRenderer") ?: continue
                val items = section.optJSONArray("contents") ?: continue
                for (j in 0 until items.length()) {
                    val item = items.optJSONObject(j) ?: continue
                    val suggestionRenderer = item.optJSONObject("searchSuggestionRenderer")
                        ?: item.optJSONObject("historySuggestionRenderer")
                    if (suggestionRenderer != null) {
                        val queryEndpoint = suggestionRenderer.optJSONObject("navigationEndpoint")
                            ?.optJSONObject("searchEndpoint")
                            ?.optString("query")
                        if (!queryEndpoint.isNullOrBlank()) {
                            list.add(queryEndpoint.trim())
                            continue
                        }

                        val runs = suggestionRenderer.optJSONObject("suggestion")?.optJSONArray("runs")
                        if (runs != null && runs.length() > 0) {
                            val sb = StringBuilder()
                            for (r in 0 until runs.length()) {
                                val runText = runs.optJSONObject(r)?.optString("text")
                                if (!runText.isNullOrEmpty()) {
                                    sb.append(runText)
                                }
                            }
                            val text = sb.toString().trim()
                            if (text.isNotEmpty()) {
                                list.add(text)
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Gagal mem-parsing saran YouTube Music: ${e.message}")
        }
        return list.distinct()
    }

    /**
     * Membangun payload JSON untuk request radio (next endpoint).
     */
    private fun buildRadioRequestBody(videoId: String): String {
        val clientObj = JSONObject().apply {
            put("clientName", CLIENT_NAME)
            put("clientVersion", CLIENT_VERSION)
            put("hl", "id")
            put("gl", "ID")
        }
        val contextObj = JSONObject().apply {
            put("client", clientObj)
        }
        val rootObj = JSONObject().apply {
            put("context", contextObj)
            put("videoId", videoId)
            put("playlistId", "RDAMVM$videoId")
            put("isAudioOnly", true)
            put("params", "wAEB")
        }
        return rootObj.toString()
    }

    /**
     * Membangun payload JSON untuk request tab lirik next endpoint.
     */
    private fun buildWatchNextLyricsRequestBody(videoId: String): String {
        val clientObj = JSONObject().apply {
            put("clientName", CLIENT_NAME)
            put("clientVersion", CLIENT_VERSION)
            put("hl", "id")
            put("gl", "ID")
        }
        val contextObj = JSONObject().apply {
            put("client", clientObj)
        }
        val rootObj = JSONObject().apply {
            put("context", contextObj)
            put("videoId", videoId)
            put("isAudioOnly", true)
        }
        return rootObj.toString()
    }

    /**
     * Mengurai string JSON secara defensif mencari musicResponsiveListItemRenderer.
     */
    private fun parseSongsFromResponse(jsonStr: String): List<Song> {
        val rootJson = try {
            JSONObject(jsonStr)
        } catch (e: Exception) {
            Log.e(TAG, "Gagal mengurai respons JSON: ${e.message}")
            return emptyList()
        }

        val renderers = mutableListOf<JSONObject>()
        findItemRenderers(rootJson, renderers)

        val results = mutableListOf<Song>()
        val seenVideoIds = mutableSetOf<String>()

        for (item in renderers) {
            if (results.size >= 25) break

            val videoId = item.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotBlank() }
                ?: findWatchEndpointVideoId(item)

            if (videoId.isNullOrBlank() || !seenVideoIds.add(videoId)) {
                continue
            }

            val flexColumns = item.optJSONArray("flexColumns")
            val col0 = flexColumns?.optJSONObject(0)
            val text0 = col0?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")
            val runs0 = text0?.optJSONArray("runs")
            val title = runs0?.optJSONObject(0)?.optString("text")?.trim().takeUnless { it.isNullOrBlank() }
                ?: "Tanpa Judul"

            val col1 = flexColumns?.optJSONObject(1)
            val text1 = col1?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")
            val runs1 = text1?.optJSONArray("runs")

            var artistBrowseId: String? = null
            var albumBrowseId: String? = null
            val segments = mutableListOf<String>()
            val currentSeg = StringBuilder()
            if (runs1 != null) {
                for (i in 0 until runs1.length()) {
                    val runObj = runs1.optJSONObject(i) ?: continue
                    val runText = runObj.optString("text") ?: ""
                    val bId = runObj.optJSONObject("navigationEndpoint")
                        ?.optJSONObject("browseEndpoint")
                        ?.optString("browseId")

                    if (!bId.isNullOrBlank()) {
                        if (bId.startsWith("UC") && artistBrowseId == null) {
                            artistBrowseId = bId
                        } else if (bId.startsWith("MPRE") && albumBrowseId == null) {
                            albumBrowseId = bId
                        }
                    }

                    if (runText.contains("•")) {
                        val seg = currentSeg.toString().trim()
                        if (seg.isNotEmpty()) {
                            segments.add(seg)
                        }
                        currentSeg.clear()
                    } else {
                        currentSeg.append(runText)
                    }
                }
                val lastSeg = currentSeg.toString().trim()
                if (lastSeg.isNotEmpty()) {
                    segments.add(lastSeg)
                }
            }

            val typeMarkers = setOf("lagu", "video", "song", "track")
            val nonTypeSegments = segments.filter { seg ->
                seg.lowercase(Locale.ROOT) !in typeMarkers
            }

            var durationMs = 0L
            val infoSegments = nonTypeSegments.toMutableList()
            if (infoSegments.isNotEmpty()) {
                val last = infoSegments.last()
                val cleanLast = last.replace('.', ':')
                if (cleanLast.matches(Regex("""^(\d{1,2}:)?\d{1,2}:\d{2}$"""))) {
                    durationMs = parseDurationMs(cleanLast)
                    infoSegments.removeAt(infoSegments.size - 1)
                }
            }

            val (artist, album) = when (infoSegments.size) {
                0 -> "Artis tidak diketahui" to ""
                1 -> infoSegments[0] to ""
                else -> {
                    val albumName = infoSegments.last()
                    val artistName = infoSegments.subList(0, infoSegments.size - 1).joinToString(", ")
                    artistName to albumName
                }
            }

            val thumbnailObj = item.optJSONObject("thumbnail")
                ?.optJSONObject("musicThumbnailRenderer")
                ?.optJSONObject("thumbnail")
            val thumbnails = thumbnailObj?.optJSONArray("thumbnails")
            var imageUrl: String? = null
            if (thumbnails != null && thumbnails.length() > 0) {
                val lastThumb = thumbnails.optJSONObject(thumbnails.length() - 1)
                imageUrl = lastThumb?.optString("url")
            }

            val finalThumbnailUrl = upgradeThumbnailUrl(imageUrl)

            results.add(
                Song(
                    id = "yt_$videoId",
                    title = title,
                    artist = if (artist.isBlank()) "Artis tidak diketahui" else artist,
                    album = album,
                    durationMs = durationMs,
                    thumbnailUrl = finalThumbnailUrl,
                    contentUri = null,
                    dateAdded = 0L,
                    albumId = 0L,
                    videoId = videoId,
                    artistBrowseId = artistBrowseId,
                    albumBrowseId = albumBrowseId
                )
            )
        }

        return results
    }

    /**
     * Meningkatkan resolusi thumbnail YouTube Music ke w544-h544.
     */
    fun upgradeThumbnailUrl(imageUrl: String?): String? {
        val url = imageUrl ?: return null
        val upgraded = when {
            url.contains("=w") || url.contains("=s") -> {
                url.replace(Regex("""=w\d+-h\d+.*$"""), "=w544-h544-l90-rj")
                    .replace(Regex("""=s\d+.*$"""), "=w544-h544-l90-rj")
            }
            else -> url
        }
        return if (upgraded.startsWith("//")) "https:$upgraded" else upgraded
    }

    /**
     * Mengurai string JSON respons radio mencari playlistPanelVideoRenderer.
     */
    private fun parseRadioFromResponse(
        jsonStr: String,
        sourceVideoId: String,
        seedArtist: String? = null
    ): List<Song> {
        val rootJson = try {
            JSONObject(jsonStr)
        } catch (e: Exception) {
            Log.e(TAG, "Gagal mengurai respons JSON radio: ${e.message}")
            return emptyList()
        }

        val renderers = mutableListOf<JSONObject>()
        findPlaylistPanelVideoRenderers(rootJson, renderers)

        val results = mutableListOf<Song>()
        val seenVideoIds = mutableSetOf<String>()
        seenVideoIds.add(sourceVideoId)

        for (item in renderers) {
            if (results.size >= 30) break

            val videoId = item.optString("videoId").takeIf { it.isNotBlank() }
                ?: findWatchEndpointVideoId(item)

            if (videoId.isNullOrBlank() || !seenVideoIds.add(videoId)) {
                continue
            }

            val titleRuns = item.optJSONObject("title")?.optJSONArray("runs")
            val title = if (titleRuns != null && titleRuns.length() > 0) {
                val sb = StringBuilder()
                for (i in 0 until titleRuns.length()) {
                    sb.append(titleRuns.optJSONObject(i)?.optString("text") ?: "")
                }
                sb.toString().trim()
            } else {
                item.optJSONObject("title")?.optString("simpleText")?.trim() ?: "Tanpa Judul"
            }

            val bylineObj = item.optJSONObject("longBylineText") ?: item.optJSONObject("shortBylineText")
            val bylineRuns = bylineObj?.optJSONArray("runs")
            var artistBrowseId: String? = null
            var albumBrowseId: String? = null
            val segments = mutableListOf<String>()
            val currentSeg = StringBuilder()

            if (bylineRuns != null) {
                for (i in 0 until bylineRuns.length()) {
                    val runObj = bylineRuns.optJSONObject(i) ?: continue
                    val runText = runObj.optString("text") ?: ""
                    val bId = runObj.optJSONObject("navigationEndpoint")
                        ?.optJSONObject("browseEndpoint")
                        ?.optString("browseId")

                    if (!bId.isNullOrBlank()) {
                        if (bId.startsWith("UC") && artistBrowseId == null) {
                            artistBrowseId = bId
                        } else if (bId.startsWith("MPRE") && albumBrowseId == null) {
                            albumBrowseId = bId
                        }
                    }

                    if (runText.contains("•")) {
                        val seg = currentSeg.toString().trim()
                        if (seg.isNotEmpty()) {
                            segments.add(seg)
                        }
                        currentSeg.clear()
                    } else {
                        currentSeg.append(runText)
                    }
                }
                val lastSeg = currentSeg.toString().trim()
                if (lastSeg.isNotEmpty()) {
                    segments.add(lastSeg)
                }
            }

            val typeMarkers = setOf("lagu", "video", "song", "track")
            val nonTypeSegments = segments.filter { seg ->
                seg.lowercase(Locale.ROOT) !in typeMarkers
            }

            val (artist, album) = when (nonTypeSegments.size) {
                0 -> "Artis tidak diketahui" to ""
                1 -> nonTypeSegments[0] to ""
                else -> {
                    val albumName = nonTypeSegments.last()
                    val artistName = nonTypeSegments.subList(0, nonTypeSegments.size - 1).joinToString(", ")
                    artistName to albumName
                }
            }

            val lengthRuns = item.optJSONObject("lengthText")?.optJSONArray("runs")
            val lengthStr = lengthRuns?.optJSONObject(0)?.optString("text")
                ?: item.optJSONObject("lengthText")?.optString("simpleText")
                ?: ""
            val durationMs = if (lengthStr.isNotBlank()) parseDurationMs(lengthStr) else 0L

            val thumbnailObj = item.optJSONObject("thumbnail")
            val thumbnails = thumbnailObj?.optJSONArray("thumbnails")
            var imageUrl: String? = null
            if (thumbnails != null && thumbnails.length() > 0) {
                val lastThumb = thumbnails.optJSONObject(thumbnails.length() - 1)
                imageUrl = lastThumb?.optString("url")
            }
            val finalThumbnailUrl = upgradeThumbnailUrl(imageUrl)

            results.add(
                Song(
                    id = "yt_$videoId",
                    title = if (title.isBlank()) "Tanpa Judul" else title,
                    artist = if (artist.isBlank()) "Artis tidak diketahui" else artist,
                    album = album,
                    durationMs = durationMs,
                    thumbnailUrl = finalThumbnailUrl,
                    contentUri = null,
                    dateAdded = 0L,
                    albumId = 0L,
                    videoId = videoId,
                    artistBrowseId = artistBrowseId,
                    albumBrowseId = albumBrowseId
                )
            )
        }

        return applyRadioArtistVariation(results, seedArtist)
    }

    /**
     * Menyusun ulang daftar radio agar:
     * 1. Lagu dari artis benih (seed) dibatasi sekitar 35% jika cukup lagu dari artis lain.
     * 2. Tidak ada lebih dari 2 lagu berurutan dari artis yang sama.
     */
    fun applyRadioArtistVariation(
        songs: List<Song>,
        seedArtist: String? = null,
        precedingArtists: List<String> = emptyList()
    ): List<Song> {
        if (songs.size <= 2) return songs

        val cleanSeedArtist = seedArtist?.trim()?.takeIf {
            it.isNotBlank() && !it.equals("Artis tidak diketahui", ignoreCase = true)
        } ?: songs.firstOrNull()?.artist?.trim()?.takeIf {
            it.isNotBlank() && !it.equals("Artis tidak diketahui", ignoreCase = true)
        }

        val (seedSongs, otherSongs) = if (cleanSeedArtist != null) {
            songs.partition { it.artist.trim().equals(cleanSeedArtist, ignoreCase = true) }
        } else {
            emptyList<Song>() to songs
        }

        val pool = if (seedSongs.isNotEmpty() && otherSongs.isNotEmpty()) {
            val total = songs.size
            val maxSeed = maxOf(1, (total * 0.35).toInt())
            if (otherSongs.size >= total - maxSeed) {
                seedSongs.take(maxSeed) + otherSongs
            } else {
                songs
            }
        } else {
            songs
        }.toMutableList()

        val result = mutableListOf<Song>()
        val recentArtists = precedingArtists.takeLast(2).map { it.trim().lowercase(Locale.ROOT) }.toMutableList()

        while (pool.isNotEmpty()) {
            val last1 = if (result.isNotEmpty()) {
                result.last().artist.trim().lowercase(Locale.ROOT)
            } else {
                recentArtists.getOrNull(recentArtists.size - 1)
            }
            val last2 = if (result.size >= 2) {
                result[result.size - 2].artist.trim().lowercase(Locale.ROOT)
            } else if (result.size == 1) {
                recentArtists.getOrNull(recentArtists.size - 1)
            } else {
                recentArtists.getOrNull(recentArtists.size - 2)
            }

            val consecutiveSame = last1 != null && last1 == last2

            val candidateIndex = if (consecutiveSame) {
                pool.indexOfFirst { it.artist.trim().lowercase(Locale.ROOT) != last1 }
            } else {
                0
            }

            if (candidateIndex != -1) {
                result.add(pool.removeAt(candidateIndex))
            } else {
                result.add(pool.removeAt(0))
            }
        }

        return result
    }

    /**
     * Mencari objek playlistPanelVideoRenderer secara rekursif dalam respons radio YouTubei.
     */
    private fun findPlaylistPanelVideoRenderers(json: Any, results: MutableList<JSONObject>) {
        when (json) {
            is JSONObject -> {
                val renderer = json.optJSONObject("playlistPanelVideoRenderer")
                if (renderer != null) {
                    results.add(renderer)
                } else {
                    val keys = json.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val child = json.opt(key)
                        if (child != null) {
                            findPlaylistPanelVideoRenderers(child, results)
                        }
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until json.length()) {
                    val child = json.opt(i)
                    if (child != null) {
                        findPlaylistPanelVideoRenderers(child, results)
                    }
                }
            }
        }
    }

    /**
     * Mencari objek musicResponsiveListItemRenderer secara rekursif dalam hierarki JSON.
     */
    private fun findItemRenderers(json: Any, results: MutableCollection<JSONObject>) {
        when (json) {
            is JSONObject -> {
                val renderer = json.optJSONObject("musicResponsiveListItemRenderer")
                if (renderer != null) {
                    results.add(renderer)
                } else {
                    val keys = json.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val child = json.opt(key)
                        if (child != null) {
                            findItemRenderers(child, results)
                        }
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until json.length()) {
                    val child = json.opt(i)
                    if (child != null) {
                        findItemRenderers(child, results)
                    }
                }
            }
        }
    }

    /**
     * Mencari watchEndpoint.videoId secara rekursif dalam suatu objek item.
     */
    private fun findWatchEndpointVideoId(json: Any): String? {
        when (json) {
            is JSONObject -> {
                val watchEndpoint = json.optJSONObject("watchEndpoint")
                val vId = watchEndpoint?.optString("videoId")
                if (!vId.isNullOrBlank()) {
                    return vId
                }

                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val child = json.opt(key) ?: continue
                    val res = findWatchEndpointVideoId(child)
                    if (res != null) {
                        return res
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until json.length()) {
                    val child = json.opt(i) ?: continue
                    val res = findWatchEndpointVideoId(child)
                    if (res != null) {
                        return res
                    }
                }
            }
        }
        return null
    }

    /**
     * Mengubah string format durasi (m:ss atau h:mm:ss) ke milidetik.
     */
    private fun parseDurationMs(durationStr: String): Long {
        val cleanStr = durationStr.trim().replace('.', ':')
        val parts = cleanStr.split(":")
        return try {
            when (parts.size) {
                2 -> {
                    val min = parts[0].toLong()
                    val sec = parts[1].toLong()
                    (min * 60 + sec) * 1000L
                }
                3 -> {
                    val hour = parts[0].toLong()
                    val min = parts[1].toLong()
                    val sec = parts[2].toLong()
                    (hour * 3600 + min * 60 + sec) * 1000L
                }
                else -> 0L
            }
        } catch (_: Exception) {
            0L
        }
    }

    /**
     * Membangun payload JSON untuk request browse YouTubei.
     */
    private fun buildBrowseRequestBody(browseId: String, params: String? = null): String {
        val clientObj = JSONObject().apply {
            put("clientName", CLIENT_NAME)
            put("clientVersion", CLIENT_VERSION)
            put("hl", "id")
            put("gl", "ID")
        }
        val contextObj = JSONObject().apply {
            put("client", clientObj)
        }
        val rootObj = JSONObject().apply {
            put("context", contextObj)
            put("browseId", browseId)
            if (!params.isNullOrBlank()) {
                put("params", params)
            }
        }
        return rootObj.toString()
    }

    /**
     * Mengurai hasil pencarian artis dari respons JSON YouTubei.
     */
    private fun parseArtistsFromResponse(jsonStr: String, filterByPageType: Boolean): List<ArtistSearchResult> {
        val rootJson = try {
            JSONObject(jsonStr)
        } catch (e: Exception) {
            Log.e(TAG, "Gagal mengurai JSON artis: ${e.message}")
            return emptyList()
        }

        val renderers = mutableListOf<JSONObject>()
        findItemRenderers(rootJson, renderers)
        val results = mutableListOf<ArtistSearchResult>()
        val seenBrowseIds = mutableSetOf<String>()

        for (item in renderers) {
            val flexCols = item.optJSONArray("flexColumns") ?: continue
            if (flexCols.length() == 0) continue

            var browseId: String? = null
            var isArtist = false

            val itemNav = item.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
            val itemBrowseId = itemNav?.optString("browseId")
            val itemPageType = itemNav?.optJSONObject("browseEndpointContextSupportedConfigs")
                ?.optJSONObject("browseEndpointContextMusicConfig")
                ?.optString("pageType")

            if (!itemBrowseId.isNullOrBlank() && itemBrowseId.startsWith("UC")) {
                browseId = itemBrowseId
            }
            if (itemPageType == "MUSIC_PAGE_TYPE_ARTIST") {
                isArtist = true
            }

            val titleObj = flexCols.optJSONObject(0)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
            val name = extractRunsText(titleObj)

            val titleRuns = titleObj?.optJSONArray("runs")
            if (titleRuns != null && titleRuns.length() > 0) {
                val firstRun = titleRuns.optJSONObject(0)
                val runEndpoint = firstRun?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
                val runBrowseId = runEndpoint?.optString("browseId")
                val runPageType = runEndpoint?.optJSONObject("browseEndpointContextSupportedConfigs")
                    ?.optJSONObject("browseEndpointContextMusicConfig")
                    ?.optString("pageType")

                if (browseId == null && !runBrowseId.isNullOrBlank()) {
                    browseId = runBrowseId
                }
                if (runPageType == "MUSIC_PAGE_TYPE_ARTIST") {
                    isArtist = true
                }
            }

            if (browseId == null) {
                browseId = findBrowseEndpointWithPrefix(item, "UC")
            }

            if (filterByPageType && !isArtist && (browseId == null || !browseId.startsWith("UC"))) {
                continue
            }

            if (browseId.isNullOrBlank() || name.isBlank() || !seenBrowseIds.add(browseId)) {
                continue
            }

            val thumbnailObj = item.optJSONObject("thumbnail")
                ?.optJSONObject("musicThumbnailRenderer")
                ?.optJSONObject("thumbnail")
            val thumbnails = thumbnailObj?.optJSONArray("thumbnails")
            var imageUrl: String? = null
            if (thumbnails != null && thumbnails.length() > 0) {
                val lastThumb = thumbnails.optJSONObject(thumbnails.length() - 1)
                imageUrl = lastThumb?.optString("url")
            }

            results.add(
                ArtistSearchResult(
                    browseId = browseId,
                    name = name,
                    thumbnailUrl = upgradeThumbnailUrl(imageUrl)
                )
            )
        }
        return results
    }

    /**
     * Mengurai hasil pencarian album dari respons JSON YouTubei.
     */
    private fun parseAlbumsFromResponse(jsonStr: String, filterByPageType: Boolean): List<AlbumSearchResult> {
        val rootJson = try {
            JSONObject(jsonStr)
        } catch (e: Exception) {
            Log.e(TAG, "Gagal mengurai JSON album: ${e.message}")
            return emptyList()
        }

        val renderers = mutableListOf<JSONObject>()
        findItemRenderers(rootJson, renderers)
        val results = mutableListOf<AlbumSearchResult>()
        val seenBrowseIds = mutableSetOf<String>()

        for (item in renderers) {
            val flexCols = item.optJSONArray("flexColumns") ?: continue
            if (flexCols.length() == 0) continue

            var browseId: String? = null
            var isAlbum = false

            val itemNav = item.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
            val itemBrowseId = itemNav?.optString("browseId")
            val itemPageType = itemNav?.optJSONObject("browseEndpointContextSupportedConfigs")
                ?.optJSONObject("browseEndpointContextMusicConfig")
                ?.optString("pageType")

            if (!itemBrowseId.isNullOrBlank() && (itemBrowseId.startsWith("MPRE") || itemBrowseId.startsWith("FEmusic_library_privately_owned_release"))) {
                browseId = itemBrowseId
            }
            if (itemPageType == "MUSIC_PAGE_TYPE_ALBUM") {
                isAlbum = true
            }

            val titleObj = flexCols.optJSONObject(0)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
            val title = extractRunsText(titleObj)

            val titleRuns = titleObj?.optJSONArray("runs")
            if (titleRuns != null && titleRuns.length() > 0) {
                val firstRun = titleRuns.optJSONObject(0)
                val runEndpoint = firstRun?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
                val runBrowseId = runEndpoint?.optString("browseId")
                val runPageType = runEndpoint?.optJSONObject("browseEndpointContextSupportedConfigs")
                    ?.optJSONObject("browseEndpointContextMusicConfig")
                    ?.optString("pageType")

                if (browseId == null && !runBrowseId.isNullOrBlank()) {
                    browseId = runBrowseId
                }
                if (runPageType == "MUSIC_PAGE_TYPE_ALBUM") {
                    isAlbum = true
                }
            }

            if (browseId == null) {
                browseId = findBrowseEndpointWithPrefix(item, "MPRE")
            }

            if (filterByPageType && !isAlbum && (browseId == null || !browseId.startsWith("MPRE"))) {
                continue
            }

            if (browseId.isNullOrBlank() || title.isBlank() || !seenBrowseIds.add(browseId)) {
                continue
            }

            var artist = "Artis tidak diketahui"
            var year: String? = null
            if (flexCols.length() > 1) {
                val subtitleRuns = flexCols.optJSONObject(1)
                    ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                    ?.optJSONObject("text")
                    ?.optJSONArray("runs")
                if (subtitleRuns != null) {
                    val segs = mutableListOf<String>()
                    val curr = StringBuilder()
                    for (i in 0 until subtitleRuns.length()) {
                        val r = subtitleRuns.optJSONObject(i) ?: continue
                        val t = r.optString("text") ?: ""
                        if (t.contains("•")) {
                            val s = curr.toString().trim()
                            if (s.isNotEmpty()) segs.add(s)
                            curr.clear()
                        } else {
                            curr.append(t)
                        }
                    }
                    val lastS = curr.toString().trim()
                    if (lastS.isNotEmpty()) segs.add(lastS)

                    val nonType = segs.filter { it.lowercase(Locale.ROOT) !in setOf("album", "ep", "single", "singel") }
                    if (nonType.isNotEmpty()) {
                        artist = nonType[0]
                        if (nonType.size > 1 && nonType.last().matches(Regex("""^\d{4}$"""))) {
                            year = nonType.last()
                        }
                    }
                }
            }

            val thumbnailObj = item.optJSONObject("thumbnail")
                ?.optJSONObject("musicThumbnailRenderer")
                ?.optJSONObject("thumbnail")
            val thumbnails = thumbnailObj?.optJSONArray("thumbnails")
            var imageUrl: String? = null
            if (thumbnails != null && thumbnails.length() > 0) {
                val lastThumb = thumbnails.optJSONObject(thumbnails.length() - 1)
                imageUrl = lastThumb?.optString("url")
            }

            results.add(
                AlbumSearchResult(
                    browseId = browseId,
                    title = title,
                    artist = artist,
                    year = year,
                    thumbnailUrl = upgradeThumbnailUrl(imageUrl)
                )
            )
        }
        return results
    }

    /**
     * Mengurai hasil pencarian playlist dari respons JSON YouTubei.
     */
    private fun parsePlaylistsFromResponse(jsonStr: String): List<OnlinePlaylistSearchResult> {
        val rootJson = try {
            JSONObject(jsonStr)
        } catch (e: Exception) {
            Log.e(TAG, "Gagal mengurai JSON playlist: ${e.message}")
            return emptyList()
        }

        val renderers = mutableListOf<JSONObject>()
        findItemRenderers(rootJson, renderers)
        val results = mutableListOf<OnlinePlaylistSearchResult>()
        val seenBrowseIds = mutableSetOf<String>()

        for (item in renderers) {
            val flexCols = item.optJSONArray("flexColumns") ?: continue
            if (flexCols.length() == 0) continue

            var browseId: String? = null
            val itemNav = item.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
            val itemBrowseId = itemNav?.optString("browseId")
            if (!itemBrowseId.isNullOrBlank() && (itemBrowseId.startsWith("VL") || itemBrowseId.startsWith("PL") || itemBrowseId.startsWith("RDCLAK"))) {
                browseId = itemBrowseId
            }

            val titleObj = flexCols.optJSONObject(0)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
            val title = extractRunsText(titleObj)

            val titleRuns = titleObj?.optJSONArray("runs")
            if (titleRuns != null && titleRuns.length() > 0) {
                val firstRun = titleRuns.optJSONObject(0)
                val runEndpoint = firstRun?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
                val runBrowseId = runEndpoint?.optString("browseId")
                if (browseId == null && !runBrowseId.isNullOrBlank() && (runBrowseId.startsWith("VL") || runBrowseId.startsWith("PL") || runBrowseId.startsWith("RDCLAK"))) {
                    browseId = runBrowseId
                }
            }

            if (browseId == null) {
                browseId = findBrowseEndpointWithPrefix(item, "VL")
                    ?: findBrowseEndpointWithPrefix(item, "PL")
                            ?: findBrowseEndpointWithPrefix(item, "RDCLAK")
            }

            if (browseId.isNullOrBlank() || title.isBlank() || !seenBrowseIds.add(browseId)) {
                continue
            }

            var author: String? = null
            var songCount: String? = null
            if (flexCols.length() > 1) {
                val subtitleRuns = flexCols.optJSONObject(1)
                    ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                    ?.optJSONObject("text")
                    ?.optJSONArray("runs")
                if (subtitleRuns != null) {
                    val segs = mutableListOf<String>()
                    val curr = StringBuilder()
                    for (i in 0 until subtitleRuns.length()) {
                        val r = subtitleRuns.optJSONObject(i) ?: continue
                        val t = r.optString("text") ?: ""
                        if (t.contains("•")) {
                            val s = curr.toString().trim()
                            if (s.isNotEmpty()) segs.add(s)
                            curr.clear()
                        } else {
                            curr.append(t)
                        }
                    }
                    val lastS = curr.toString().trim()
                    if (lastS.isNotEmpty()) segs.add(lastS)

                    val nonType = segs.filter { it.lowercase(Locale.ROOT) !in setOf("playlist", "daftar putar", "daftar lagu") }
                    if (nonType.isNotEmpty()) {
                        author = nonType[0]
                        if (nonType.size > 1) {
                            songCount = nonType.last()
                        }
                    }
                }
            }

            val thumbnailObj = item.optJSONObject("thumbnail")
                ?.optJSONObject("musicThumbnailRenderer")
                ?.optJSONObject("thumbnail")
            val thumbnails = thumbnailObj?.optJSONArray("thumbnails")
            var imageUrl: String? = null
            if (thumbnails != null && thumbnails.length() > 0) {
                val lastThumb = thumbnails.optJSONObject(thumbnails.length() - 1)
                imageUrl = lastThumb?.optString("url")
            }

            results.add(
                OnlinePlaylistSearchResult(
                    browseId = browseId,
                    title = title,
                    author = author,
                    songCount = songCount,
                    thumbnailUrl = upgradeThumbnailUrl(imageUrl)
                )
            )
        }
        return results
    }

    /**
     * Mengurai rincian album dan daftar lagunya.
     */
    /**
     * Mengurai rincian album dan daftar lagunya.
     *
     * Perbaikan:
     * - (a) Artis album dibaca dari `straplineTextOne`, bukan `subtitle`.
     * - (b) Jika artis per lagu kosong, Song.artist = artis album (beserta id).
     * - (c) Jika artis per lagu ada, dipakai artis lagu itu.
     * - (e) Semua lagu memakai sampul album sebagai thumbnail.
     * - videoId diambil dari `playlistItemData.videoId` (bukan `item.videoId`).
     * - Durasi menerima "4.03" / "4:03", cadangan label aksesibilitas "4 menit, 3 detik".
     */
    private fun parseAlbumDetails(browseId: String, jsonStr: String): AlbumDetails {
        val rootJson = try {
            JSONObject(jsonStr)
        } catch (e: Exception) {
            Log.e(TAG, "Gagal mengurai respons album: ${e.message}")
            return AlbumDetails(browseId = browseId, title = "Album", artist = "Artis tidak diketahui")
        }

        val header = findFirstObjectNamed(rootJson, setOf("musicResponsiveHeaderRenderer", "musicDetailHeaderRenderer"))
        var albumTitle = "Album"
        var artistName = "Artis tidak diketahui"
        var artistBrowseId: String? = null
        var year: String? = null
        var albumThumbnailUrl: String? = null

        if (header != null) {
            // ── Judul album ──
            val titleText = extractRunsText(header.optJSONObject("title"))
            if (titleText.isNotBlank()) albumTitle = titleText

            // ── (a) ARTIS dari straplineTextOne ──
            // Ambil semua run yang punya navigationEndpoint.browseEndpoint.browseId berawalan "UC".
            // Gabung dengan ", " jika lebih dari satu artis.
            val straplineRuns = header.optJSONObject("straplineTextOne")?.optJSONArray("runs")
            if (straplineRuns != null) {
                val names = mutableListOf<String>()
                for (i in 0 until straplineRuns.length()) {
                    val r = straplineRuns.optJSONObject(i) ?: continue
                    val t = r.optString("text")?.trim().orEmpty()
                    val bId = r.optJSONObject("navigationEndpoint")
                        ?.optJSONObject("browseEndpoint")?.optString("browseId")
                    if (!bId.isNullOrBlank() && bId.startsWith("UC")) {
                        if (artistBrowseId == null) artistBrowseId = bId
                        if (t.isNotBlank()) names.add(t)
                    }
                }
                if (names.isNotEmpty()) artistName = names.joinToString(", ")
            }

            // Fallback: format header lama (musicDetailHeaderRenderer) yang menaruh artis di subtitle.
            if (artistName == "Artis tidak diketahui") {
                val subRuns = header.optJSONObject("subtitle")?.optJSONArray("runs")
                if (subRuns != null) {
                    val names = mutableListOf<String>()
                    for (i in 0 until subRuns.length()) {
                        val r = subRuns.optJSONObject(i) ?: continue
                        val t = r.optString("text")?.trim().orEmpty()
                        val bId = r.optJSONObject("navigationEndpoint")
                            ?.optJSONObject("browseEndpoint")?.optString("browseId")
                        if (!bId.isNullOrBlank() && bId.startsWith("UC")) {
                            if (artistBrowseId == null) artistBrowseId = bId
                            if (t.isNotBlank()) names.add(t)
                        }
                    }
                    if (names.isNotEmpty()) artistName = names.joinToString(", ")
                }
            }

            // ── Tahun dari subtitle (mis. ["Album", " • ", "2024"]) ──
            val subtitleRuns = header.optJSONObject("subtitle")?.optJSONArray("runs")
            if (subtitleRuns != null) {
                for (i in 0 until subtitleRuns.length()) {
                    val t = subtitleRuns.optJSONObject(i)?.optString("text")?.trim().orEmpty()
                    if (t.matches(Regex("""^\d{4}$"""))) { year = t; break }
                }
            }

            // ── Sampul album (ambil resolusi terbesar) ──
            val thumbs = header.optJSONObject("thumbnail")
                ?.optJSONObject("musicThumbnailRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
            if (thumbs != null && thumbs.length() > 0) {
                albumThumbnailUrl = upgradeThumbnailUrl(thumbs.optJSONObject(thumbs.length() - 1)?.optString("url"))
            }
        }

        // ── Daftar lagu ──
        val renderers = mutableListOf<JSONObject>()
        findItemRenderers(rootJson, renderers)
        val songs = mutableListOf<Song>()
        val seenVideoIds = mutableSetOf<String>()

        for (item in renderers) {
            // FIX: videoId ada di playlistItemData.videoId (bukan item.videoId)
            val videoId = item.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotBlank() }
                ?: findWatchEndpointVideoId(item)
            if (videoId.isNullOrBlank() || !seenVideoIds.add(videoId)) continue

            val flexCols = item.optJSONArray("flexColumns") ?: continue
            if (flexCols.length() == 0) continue

            val trackTitle = extractRunsText(
                flexCols.optJSONObject(0)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")
            ).ifBlank { "Lagu ${songs.size + 1}" }

            // ── (c) Artis per lagu (defensif; biasanya flexColumns[1].text kosong di halaman album) ──
            var perSongArtist: String? = null
            var perSongArtistBrowseId: String? = null
            if (flexCols.length() > 1) {
                val artistRuns = flexCols.optJSONObject(1)
                    ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                    ?.optJSONObject("text")?.optJSONArray("runs")
                if (artistRuns != null && artistRuns.length() > 0) {
                    val names = mutableListOf<String>()
                    for (i in 0 until artistRuns.length()) {
                        val r = artistRuns.optJSONObject(i) ?: continue
                        val t = r.optString("text")?.trim().orEmpty()
                        if (t.isBlank()) continue
                        if (t.contains("•")) break
                        if (t.replace('.', ':').matches(Regex("""^\d{1,2}:\d{2}$"""))) break
                        val bId = r.optJSONObject("navigationEndpoint")
                            ?.optJSONObject("browseEndpoint")?.optString("browseId")
                        if (!bId.isNullOrBlank() && bId.startsWith("UC")) {
                            if (perSongArtistBrowseId == null) perSongArtistBrowseId = bId
                            names.add(t)
                        }
                    }
                    if (names.isNotEmpty()) perSongArtist = names.joinToString(", ")
                }
            }

            // ── Durasi: terima "4.03", "4:03", fallback "4 menit, 3 detik" ──
            var durationMs = 0L
            val fixedCols = item.optJSONArray("fixedColumns")
            if (fixedCols != null && fixedCols.length() > 0) {
                val durStr = extractRunsText(
                    fixedCols.optJSONObject(0)?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")?.optJSONObject("text")
                )
                if (durStr.isNotBlank()) durationMs = parseDurationMs(durStr)
            }
            if (durationMs == 0L) durationMs = findDurationFromAccessibility(item)

            // ── (b)+(c) Nama & id artis final ──
            val finalArtist = perSongArtist ?: artistName
            val finalArtistBrowseId = perSongArtistBrowseId ?: artistBrowseId

            songs.add(
                Song(
                    id = "yt_$videoId",
                    title = trackTitle,
                    artist = if (finalArtist.isBlank()) "Artis tidak diketahui" else finalArtist,
                    album = albumTitle,
                    durationMs = durationMs,
                    thumbnailUrl = albumThumbnailUrl,           // (e) selalu sampul album
                    contentUri = null,
                    dateAdded = 0L,
                    albumId = 0L,
                    videoId = videoId,
                    artistBrowseId = finalArtistBrowseId,
                    albumBrowseId = browseId
                )
            )
        }

        return AlbumDetails(
            browseId = browseId,
            title = albumTitle,
            artist = artistName,                // (a) contoh: "Bring Me The Horizon"
            artistBrowseId = artistBrowseId,    // (a) contoh: "UCGNMi-3h6Tx72EfbW6f2BxQ"
            year = year,
            thumbnailUrl = albumThumbnailUrl,
            songs = songs
        )
    }
    private fun findDurationFromAccessibility(item: JSONObject): Long {
        val labels = mutableListOf<String>()
        collectAccessibilityLabels(item, labels, 0)
        for (label in labels) {
            val match = Regex("""(\d+)\s*menit\s*,?\s*(\d+)\s*detik""", RegexOption.IGNORE_CASE).find(label) ?: continue
            val min = match.groupValues[1].toLongOrNull() ?: continue
            val sec = match.groupValues[2].toLongOrNull() ?: continue
            return (min * 60 + sec) * 1000L
        }
        return 0L
    }

    private fun collectAccessibilityLabels(obj: Any, out: MutableList<String>, depth: Int) {
        if (depth > 6) return
        when (obj) {
            is JSONObject -> {
                val acc = obj.optJSONObject("accessibilityData")
                if (acc != null) {
                    val label = acc.optString("label")
                    if (label.isNotBlank()) out.add(label)
                }
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val v = obj.opt(keys.next()) ?: continue
                    if (v is JSONObject || v is JSONArray) collectAccessibilityLabels(v, out, depth + 1)
                }
            }
            is JSONArray -> for (i in 0 until obj.length()) {
                val v = obj.opt(i) ?: continue
                if (v is JSONObject || v is JSONArray) collectAccessibilityLabels(v, out, depth + 1)
            }
        }
    }

    /**
     * Mengurai rincian playlist online dan daftar lagunya.
     */

        private fun parsePlaylistDetails(browseId: String, jsonStr: String): OnlinePlaylistDetails {
        val rootJson = try {
            JSONObject(jsonStr)
        } catch (e: Exception) {
            Log.e(TAG, "Gagal mengurai respons playlist: ${e.message}")
            return OnlinePlaylistDetails(browseId = browseId, title = "Daftar Putar")
        }

        val header = findFirstObjectNamed(rootJson, setOf("musicResponsiveHeaderRenderer", "musicDetailHeaderRenderer", "musicEditablePlaylistDetailHeaderRenderer"))
        var playlistTitle = "Daftar Putar"
        var authorName: String? = null
        var year: String? = null
        var description: String? = null
        var playlistThumbnailUrl: String? = null

        if (header != null) {
            val titleText = extractRunsText(header.optJSONObject("title"))
            if (titleText.isNotBlank()) playlistTitle = titleText

            val descText = extractRunsText(header.optJSONObject("description"))
            if (descText.isNotBlank()) description = descText

            val subtitleObj = header.optJSONObject("subtitle")
                ?: header.optJSONObject("straplineTextOne")
                ?: header.optJSONObject("bylineText")
            val runs = subtitleObj?.optJSONArray("runs")
            if (runs != null) {
                val segs = mutableListOf<String>()
                val curr = StringBuilder()
                for (i in 0 until runs.length()) {
                    val r = runs.optJSONObject(i) ?: continue
                    val t = r.optString("text") ?: ""
                    if (t.contains("•")) {
                        val s = curr.toString().trim()
                        if (s.isNotEmpty()) segs.add(s)
                        curr.clear()
                    } else {
                        curr.append(t)
                    }
                }
                val lastS = curr.toString().trim()
                if (lastS.isNotEmpty()) segs.add(lastS)

                val nonType = segs.filter { it.lowercase(Locale.ROOT) !in setOf("playlist", "daftar putar", "daftar lagu") }
                if (nonType.isNotEmpty()) {
                    authorName = nonType[0]
                    if (nonType.size > 1 && nonType.last().matches(Regex("""^\d{4}$"""))) {
                        year = nonType.last()
                    }
                }
            }

            val thumbObj = header.optJSONObject("thumbnail")
                ?.optJSONObject("musicThumbnailRenderer")
                ?.optJSONObject("thumbnail")
            val thumbs = thumbObj?.optJSONArray("thumbnails")
            if (thumbs != null && thumbs.length() > 0) {
                val lastThumb = thumbs.optJSONObject(thumbs.length() - 1)
                playlistThumbnailUrl = upgradeThumbnailUrl(lastThumb?.optString("url"))
            }
        }

        val renderers = mutableListOf<JSONObject>()
        findItemRenderers(rootJson, renderers)
        val songs = mutableListOf<Song>()
        val seenVideoIds = mutableSetOf<String>()

        for (item in renderers) {
            val videoId = item.optString("videoId").takeIf { it.isNotBlank() }
                ?: findWatchEndpointVideoId(item)
            if (videoId.isNullOrBlank() || !seenVideoIds.add(videoId)) {
                continue
            }

            val flexCols = item.optJSONArray("flexColumns") ?: continue
            if (flexCols.length() == 0) continue

            val trackTitle = extractRunsText(
                flexCols.optJSONObject(0)
                    ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                    ?.optJSONObject("text")
            ).ifBlank { "Lagu ${songs.size + 1}" }

            var trackArtist = authorName ?: "Artis tidak diketahui"
            var trackAlbum: String? = null
            var trackArtistBrowseId: String? = null

            if (flexCols.length() > 1) {
                val artistCol = flexCols.optJSONObject(1)
                    ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                    ?.optJSONObject("text")
                val runs = artistCol?.optJSONArray("runs")
                if (runs != null && runs.length() > 0) {
                    val segs = mutableListOf<String>()
                    val curr = StringBuilder()
                    for (i in 0 until runs.length()) {
                        val r = runs.optJSONObject(i) ?: continue
                        val t = r.optString("text") ?: ""
                        val bId = r.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")
                        if (!bId.isNullOrBlank() && bId.startsWith("UC") && trackArtistBrowseId == null) {
                            trackArtistBrowseId = bId
                        }
                        if (t.contains("•")) {
                            val s = curr.toString().trim()
                            if (s.isNotEmpty()) segs.add(s)
                            curr.clear()
                        } else {
                            curr.append(t)
                        }
                    }
                    val lastS = curr.toString().trim()
                    if (lastS.isNotEmpty()) segs.add(lastS)

                    if (segs.isNotEmpty()) {
                        trackArtist = segs[0]
                    }
                } else {
                    val rawArtist = extractRunsText(artistCol)
                    if (rawArtist.isNotBlank()) trackArtist = rawArtist
                }
            }

            if (flexCols.length() > 2) {
                val albumCol = flexCols.optJSONObject(2)
                    ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                    ?.optJSONObject("text")
                val rawAlbum = extractRunsText(albumCol)
                if (rawAlbum.isNotBlank()) trackAlbum = rawAlbum
            }

            var durationMs = 0L
            val fixedCols = item.optJSONArray("fixedColumns")
            if (fixedCols != null && fixedCols.length() > 0) {
                val durStr = extractRunsText(
                    fixedCols.optJSONObject(0)
                        ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")
                        ?.optJSONObject("text")
                )
                if (durStr.isNotBlank()) {
                    durationMs = parseDurationMs(durStr)
                }
            }

            if (durationMs > 3 * 3600 * 1000L) {
                continue
            }

            var trackThumbUrl: String? = null
            val thumbObj = item.optJSONObject("thumbnail")
                ?.optJSONObject("musicThumbnailRenderer")
                ?.optJSONObject("thumbnail")
            val thumbs = thumbObj?.optJSONArray("thumbnails")
            if (thumbs != null && thumbs.length() > 0) {
                val lastThumb = thumbs.optJSONObject(thumbs.length() - 1)
                trackThumbUrl = upgradeThumbnailUrl(lastThumb?.optString("url"))
            }

            songs.add(
                Song(
                    id = "yt_$videoId",
                    title = trackTitle,
                    artist = trackArtist,
                    album = trackAlbum ?: playlistTitle,
                    durationMs = durationMs,
                    thumbnailUrl = trackThumbUrl ?: playlistThumbnailUrl,
                    contentUri = null,
                    dateAdded = 0L,
                    albumId = 0L,
                    videoId = videoId,
                    artistBrowseId = trackArtistBrowseId,
                    albumBrowseId = null
                )
            )
        }

        return OnlinePlaylistDetails(
            browseId = browseId,
            title = playlistTitle,
            author = authorName,
            year = year,
            description = description,
            thumbnailUrl = playlistThumbnailUrl,
            songs = songs
        )
    }

    /**
     * Mengurai rincian artis, lagu populer, album, dan singel.
     */
    private fun parseArtistDetails(browseId: String, jsonStr: String): ArtistDetails {
        val rootJson = try {
            JSONObject(jsonStr)
        } catch (e: Exception) {
            Log.e(TAG, "Gagal mengurai respons artis: ${e.message}")
            return ArtistDetails(browseId = browseId, name = "Artis")
        }

        val header = findFirstObjectNamed(
            rootJson,
            setOf("musicImmersiveHeaderRenderer", "musicVisualHeaderRenderer", "musicHeaderRenderer", "musicResponsiveHeaderRenderer")
        )

        var artistName = "Artis"
        var artistThumbnailUrl: String? = null
        var listeners: String? = null

        if (header != null) {
            val nameText = extractRunsText(header.optJSONObject("title"))
            if (nameText.isNotBlank()) artistName = nameText

            val subBtn = header.optJSONObject("subscriptionButton")?.optJSONObject("subscribeButtonRenderer")
            val subText = extractRunsText(subBtn?.optJSONObject("subscriberCountText"))
            if (subText.isNotBlank()) {
                listeners = subText
            } else {
                val subtitleText = extractRunsText(header.optJSONObject("subtitle"))
                if (subtitleText.isNotBlank()) listeners = subtitleText
            }

            val thumbObj = (header.optJSONObject("thumbnail") ?: header.optJSONObject("foregroundThumbnail"))
                ?.optJSONObject("musicThumbnailRenderer")
                ?.optJSONObject("thumbnail")
            val thumbs = thumbObj?.optJSONArray("thumbnails")
            if (thumbs != null && thumbs.length() > 0) {
                val lastThumb = thumbs.optJSONObject(thumbs.length() - 1)
                artistThumbnailUrl = upgradeThumbnailUrl(lastThumb?.optString("url"))
            }
        }

        val renderers = mutableListOf<JSONObject>()
        findItemRenderers(rootJson, renderers)
        val topSongs = mutableListOf<Song>()
        val seenVideoIds = mutableSetOf<String>()

        for (item in renderers) {
            if (topSongs.size >= 10) break
            val videoId = item.optString("videoId").takeIf { it.isNotBlank() }
                ?: findWatchEndpointVideoId(item)
            if (videoId.isNullOrBlank() || !seenVideoIds.add(videoId)) {
                continue
            }

            val flexCols = item.optJSONArray("flexColumns") ?: continue
            if (flexCols.length() == 0) continue

            val title = extractRunsText(
                flexCols.optJSONObject(0)
                    ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                    ?.optJSONObject("text")
            ).ifBlank { "Lagu" }

            var albumTitle = ""
            var albumBrowseId: String? = null
            if (flexCols.length() > 1) {
                val runs = flexCols.optJSONObject(1)
                    ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                    ?.optJSONObject("text")
                    ?.optJSONArray("runs")
                if (runs != null) {
                    for (i in 0 until runs.length()) {
                        val r = runs.optJSONObject(i) ?: continue
                        val bId = r.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")
                        if (!bId.isNullOrBlank() && bId.startsWith("MPRE")) {
                            albumBrowseId = bId
                            albumTitle = r.optString("text") ?: ""
                        }
                    }
                }
            }

            var durationMs = 0L
            val fixedCols = item.optJSONArray("fixedColumns")
            if (fixedCols != null && fixedCols.length() > 0) {
                val durStr = extractRunsText(
                    fixedCols.optJSONObject(0)
                        ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")
                        ?.optJSONObject("text")
                )
                if (durStr.isNotBlank()) durationMs = parseDurationMs(durStr)
            }

            val thumbObj = item.optJSONObject("thumbnail")
                ?.optJSONObject("musicThumbnailRenderer")
                ?.optJSONObject("thumbnail")
            val thumbs = thumbObj?.optJSONArray("thumbnails")
            var songThumb: String? = null
            if (thumbs != null && thumbs.length() > 0) {
                val lastThumb = thumbs.optJSONObject(thumbs.length() - 1)
                songThumb = upgradeThumbnailUrl(lastThumb?.optString("url"))
            }

            topSongs.add(
                Song(
                    id = "yt_$videoId",
                    title = title,
                    artist = artistName,
                    album = albumTitle,
                    durationMs = durationMs,
                    thumbnailUrl = songThumb ?: artistThumbnailUrl,
                    contentUri = null,
                    dateAdded = 0L,
                    albumId = 0L,
                    videoId = videoId,
                    artistBrowseId = browseId,
                    albumBrowseId = albumBrowseId
                )
            )
        }

        // Cari shelf "Lagu teratas" / songs shelf untuk mendapatkan endpoint playlist semua lagu artis
        var allSongsBrowseId: String? = null
        var allSongsParams: String? = null
        val shelves = mutableListOf<JSONObject>()
        findAllObjectsNamed(rootJson, "musicShelfRenderer", shelves)
        for (shelf in shelves) {
            val titleObj = shelf.optJSONObject("title")
            val titleText = extractRunsText(titleObj).lowercase(Locale.ROOT)
            val isSongsShelf = titleText.contains("lagu") || titleText.contains("song") || titleText.contains("track")
            val bottomEp = shelf.optJSONObject("bottomEndpoint")
            val titleEp = titleObj?.optJSONArray("runs")?.optJSONObject(0)?.optJSONObject("navigationEndpoint")
            val endpoint = bottomEp ?: titleEp
            val browseEp = endpoint?.optJSONObject("browseEndpoint")
            val bId = browseEp?.optString("browseId")?.takeIf { it.isNotBlank() }
            if (bId != null && (isSongsShelf || allSongsBrowseId == null)) {
                allSongsBrowseId = bId
                allSongsParams = browseEp.optString("params").takeIf { it.isNotBlank() }
                if (isSongsShelf) break
            }
        }

        val carousels = mutableListOf<JSONObject>()
        findAllObjectsNamed(rootJson, "musicCarouselShelfRenderer", carousels)

        val albums = mutableListOf<AlbumSearchResult>()
        val singles = mutableListOf<AlbumSearchResult>()
        var albumsBrowseId: String? = null
        var albumsParams: String? = null
        var singlesBrowseId: String? = null
        var singlesParams: String? = null

        for (carousel in carousels) {
            val headerObj = carousel.optJSONObject("header")
                ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
            val headerTitle = extractRunsText(headerObj?.optJSONObject("title")).lowercase(Locale.ROOT)

            // Cek tombol 'Selengkapnya' / navigationEndpoint di header
            val headerEndpoint = headerObj?.optJSONObject("moreContentButton")
                ?.optJSONObject("buttonRenderer")
                ?.optJSONObject("navigationEndpoint")
                ?.optJSONObject("browseEndpoint")
                ?: headerObj?.optJSONObject("title")
                    ?.optJSONArray("runs")
                    ?.optJSONObject(0)
                    ?.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")

            val shelfBrowseId = headerEndpoint?.optString("browseId")?.takeIf { it.isNotBlank() }
            val shelfParams = headerEndpoint?.optString("params")?.takeIf { it.isNotBlank() }

            val twoRowItems = mutableListOf<JSONObject>()
            findAllObjectsNamed(carousel, "musicTwoRowItemRenderer", twoRowItems)

            val isSingleShelf = headerTitle.contains("single") || headerTitle.contains("singel") || headerTitle.contains("ep")
            val isAlbumShelf = headerTitle == "album" || headerTitle.startsWith("album ") || headerTitle.contains("albums")

            // Hanya proses jika ini benar-benar rak Album atau Single & EP milik artis!
            // Jangan masukkan rak 'Termasuk di' / playlist kompilasi orang lain.
            if (!isSingleShelf && !isAlbumShelf) continue

            if (isSingleShelf) {
                if (shelfBrowseId != null && singlesBrowseId == null) {
                    singlesBrowseId = shelfBrowseId
                    singlesParams = shelfParams
                }
            } else if (isAlbumShelf) {
                if (shelfBrowseId != null && albumsBrowseId == null) {
                    albumsBrowseId = shelfBrowseId
                    albumsParams = shelfParams
                }
            }

            for (twoRow in twoRowItems) {
                val itemTitle = extractRunsText(twoRow.optJSONObject("title"))
                val subtitle = extractRunsText(twoRow.optJSONObject("subtitle"))
                val itemBrowseId = twoRow.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?.optString("browseId")
                    ?: findBrowseEndpointWithPrefix(twoRow, "MPRE")

                if (itemBrowseId.isNullOrBlank() || itemTitle.isBlank()) continue

                val year = Regex("""\b(19\d{2}|20\d{2})\b""").find(subtitle)?.value

                val thumbObj = twoRow.optJSONObject("thumbnailRenderer")
                    ?.optJSONObject("musicThumbnailRenderer")
                    ?.optJSONObject("thumbnail")
                val thumbs = thumbObj?.optJSONArray("thumbnails")
                var thumbUrl: String? = null
                if (thumbs != null && thumbs.length() > 0) {
                    val lastThumb = thumbs.optJSONObject(thumbs.length() - 1)
                    thumbUrl = upgradeThumbnailUrl(lastThumb?.optString("url"))
                }

                val albumItem = AlbumSearchResult(
                    browseId = itemBrowseId,
                    title = itemTitle,
                    artist = artistName,
                    year = year,
                    thumbnailUrl = thumbUrl
                )

                if (isSingleShelf) {
                    singles.add(albumItem)
                } else {
                    albums.add(albumItem)
                }
            }
        }

        // ── Artis serupa: carousel "Penggemar juga menyukai" / "Fans might also like" ──
        val similarArtists = mutableListOf<SimilarArtist>()
        val seenSimilar = mutableSetOf<String>()
        for (carousel in carousels) {
            val headerObj = carousel.optJSONObject("header")
                ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
            val headerTitle = extractRunsText(headerObj?.optJSONObject("title")).lowercase(Locale.ROOT)
            val isSimilarShelf = headerTitle.contains("fans might also like") ||
                headerTitle.contains("penggemar") ||
                headerTitle.contains("artis serupa") ||
                headerTitle.contains("similar") ||
                headerTitle.contains("mirip") ||
                headerTitle.contains("you might also like")
            if (!isSimilarShelf) continue

            val items = mutableListOf<JSONObject>()
            findAllObjectsNamed(carousel, "musicTwoRowItemRenderer", items)
            for (item in items) {
                val bId = item.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?.optString("browseId")
                    ?.takeIf { it.startsWith("UC") }
                    ?: continue
                val name = extractRunsText(item.optJSONObject("title")).ifBlank { continue }
                if (!seenSimilar.add(bId)) continue

                val thumbObj = item.optJSONObject("thumbnailRenderer")
                    ?.optJSONObject("musicThumbnailRenderer")
                    ?.optJSONObject("thumbnail")
                val thumbs = thumbObj?.optJSONArray("thumbnails")
                var thumbUrl: String? = null
                if (thumbs != null && thumbs.length() > 0) {
                    thumbUrl = upgradeThumbnailUrl(thumbs.optJSONObject(thumbs.length() - 1)?.optString("url"))
                }
                similarArtists.add(SimilarArtist(browseId = bId, name = name, thumbnailUrl = thumbUrl))
            }
            if (similarArtists.isNotEmpty()) break
        }

        // ── Deskripsi / bio artis ──
        val descShelves = mutableListOf<JSONObject>()
        findAllObjectsNamed(rootJson, "musicDescriptionShelfRenderer", descShelves)
        val description = descShelves.firstOrNull()?.let { shelf ->
            extractRunsText(shelf.optJSONObject("description")).takeIf { it.isNotBlank() }
                ?: shelf.optString("description").takeIf { it.isNotBlank() }
        }

        return ArtistDetails(
            browseId = browseId,
            name = artistName,
            thumbnailUrl = artistThumbnailUrl,
            listeners = listeners,
            topSongs = topSongs,
            albums = albums,
            singles = singles,
            allSongsBrowseId = allSongsBrowseId,
            allSongsParams = allSongsParams,
            albumsBrowseId = albumsBrowseId,
            albumsParams = albumsParams,
            singlesBrowseId = singlesBrowseId,
            singlesParams = singlesParams,
            description = description,
            similarArtists = similarArtists
        )
    }

    /**
     * Mengekstrak teks dari runs JSON.
     */
    private fun extractRunsText(obj: JSONObject?): String {
        if (obj == null) return ""
        val runs = obj.optJSONArray("runs")
        if (runs != null && runs.length() > 0) {
            val sb = StringBuilder()
            for (i in 0 until runs.length()) {
                sb.append(runs.optJSONObject(i)?.optString("text") ?: "")
            }
            return sb.toString().trim()
        }
        return obj.optString("simpleText").trim()
    }

    /**
     * Mencari browseId dengan awalan tertentu secara rekursif.
     */
    private fun findBrowseEndpointWithPrefix(json: Any, prefix: String): String? {
        when (json) {
            is JSONObject -> {
                val bId = json.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?.optString("browseId")
                if (!bId.isNullOrBlank() && bId.startsWith(prefix)) {
                    return bId
                }
                val directBId = json.optJSONObject("browseEndpoint")?.optString("browseId")
                if (!directBId.isNullOrBlank() && directBId.startsWith(prefix)) {
                    return directBId
                }
                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val child = json.opt(key) ?: continue
                    val res = findBrowseEndpointWithPrefix(child, prefix)
                    if (res != null) return res
                }
            }
            is JSONArray -> {
                for (i in 0 until json.length()) {
                    val child = json.opt(i) ?: continue
                    val res = findBrowseEndpointWithPrefix(child, prefix)
                    if (res != null) return res
                }
            }
        }
        return null
    }

    /**
     * Mencari objek pertama dengan nama tertentu secara rekursif.
     */
    private fun findFirstObjectNamed(json: Any, names: Set<String>): JSONObject? {
        when (json) {
            is JSONObject -> {
                for (name in names) {
                    val target = json.optJSONObject(name)
                    if (target != null) return target
                }
                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val child = json.opt(key) ?: continue
                    val res = findFirstObjectNamed(child, names)
                    if (res != null) return res
                }
            }
            is JSONArray -> {
                for (i in 0 until json.length()) {
                    val child = json.opt(i) ?: continue
                    val res = findFirstObjectNamed(child, names)
                    if (res != null) return res
                }
            }
        }
        return null
    }

    /**
     * Mencari semua objek bernama targetName secara rekursif.
     */
    private fun findAllObjectsNamed(json: Any, targetName: String, results: MutableList<JSONObject>) {
        when (json) {
            is JSONObject -> {
                val target = json.optJSONObject(targetName)
                if (target != null) {
                    results.add(target)
                }
                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val child = json.opt(key) ?: continue
                    findAllObjectsNamed(child, targetName, results)
                }
            }
            is JSONArray -> {
                for (i in 0 until json.length()) {
                    val child = json.opt(i) ?: continue
                    findAllObjectsNamed(child, targetName, results)
                }
            }
        }
    }

    /**
     * Mengurai respons JSON YouTubei pencarian "Semua" secara defensif.
     */
    private fun parseSearchAllFromResponse(jsonStr: String, query: String = ""): SearchAllResult {
        val rootJson = try {
            JSONObject(jsonStr)
        } catch (e: Exception) {
            Log.e(TAG, "Gagal mengurai respons JSON pencarian semua: ${e.message}")
            return SearchAllResult()
        }

        val cardRenderer = findFirstObjectNamed(rootJson, setOf("musicCardShelfRenderer"))
        var topResult: TopResult? = null
        if (cardRenderer != null) {
            topResult = parseTopResultFromCard(cardRenderer)
        }

        val songs = mutableListOf<Song>()
        val artists = mutableListOf<ArtistSearchResult>()
        val albums = mutableListOf<AlbumSearchResult>()
        val seenVideoIds = mutableSetOf<String>()
        val seenArtistBrowseIds = mutableSetOf<String>()
        val seenAlbumBrowseIds = mutableSetOf<String>()

        topResult?.let { tr ->
            when (tr.type) {
                TopResultType.LAGU -> {
                    // biarkan
                }
                TopResultType.ARTIS -> if (tr.id.isNotBlank()) seenArtistBrowseIds.add(tr.id)
                TopResultType.ALBUM -> if (tr.id.isNotBlank()) seenAlbumBrowseIds.add(tr.id)
            }
        }

        val cardContentsArray = cardRenderer?.optJSONArray("contents")
        val cardRenderers = mutableSetOf<JSONObject>()
        if (cardContentsArray != null) {
            for (i in 0 until cardContentsArray.length()) {
                val cItem = cardContentsArray.optJSONObject(i) ?: continue
                findItemRenderers(cItem, cardRenderers)
            }
        }

        val allItemRenderers = mutableListOf<JSONObject>()
        findItemRenderers(rootJson, allItemRenderers)

        val itemRenderers = allItemRenderers.filter { it !in cardRenderers }

        for (item in itemRenderers) {
            val videoId = item.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotBlank() }
                ?: findWatchEndpointVideoId(item)

            if (!videoId.isNullOrBlank()) {
                if (seenVideoIds.add(videoId)) {
                    val s = parseSongItem(item, videoId)
                    if (s != null) songs.add(s)
                }
                continue
            }

            val (browseId, pageType) = extractBrowseIdAndPageType(item)

            if (pageType == "MUSIC_PAGE_TYPE_ARTIST" || (browseId != null && browseId.startsWith("UC"))) {
                val effectiveId = browseId ?: findBrowseEndpointWithPrefix(item, "UC")
                if (!effectiveId.isNullOrBlank() && seenArtistBrowseIds.add(effectiveId)) {
                    val art = parseArtistItem(item, effectiveId)
                    if (art != null) artists.add(art)
                }
                continue
            }

            if (pageType == "MUSIC_PAGE_TYPE_ALBUM" || (browseId != null && (browseId.startsWith("MPRE") || browseId.startsWith("FEmusic_library_privately_owned_release")))) {
                val effectiveId = browseId ?: findBrowseEndpointWithPrefix(item, "MPRE")
                if (!effectiveId.isNullOrBlank() && seenAlbumBrowseIds.add(effectiveId)) {
                    val alb = parseAlbumItem(item, effectiveId)
                    if (alb != null) albums.add(alb)
                }
                continue
            }
        }

        if (topResult == null) {
            if (songs.isNotEmpty()) {
                val s = songs.first()
                val durStr = if (s.durationMs > 0L) {
                    val totalSec = s.durationMs / 1000
                    val min = totalSec / 60
                    val sec = totalSec % 60
                    String.format(Locale.ROOT, "%d:%02d", min, sec)
                } else ""
                val subText = if (durStr.isNotBlank()) "Lagu • ${s.artist} • $durStr" else "Lagu • ${s.artist}"
                topResult = TopResult(
                    type = TopResultType.LAGU,
                    id = s.videoId ?: s.id,
                    title = s.title,
                    subtitle = subText,
                    thumbnailUrl = s.thumbnailUrl,
                    song = s
                )
            } else if (artists.isNotEmpty()) {
                val a = artists.first()
                topResult = TopResult(
                    type = TopResultType.ARTIS,
                    id = a.browseId,
                    title = a.name,
                    subtitle = "Artis",
                    thumbnailUrl = a.thumbnailUrl,
                    artist = a
                )
            } else if (albums.isNotEmpty()) {
                val alb = albums.first()
                topResult = TopResult(
                    type = TopResultType.ALBUM,
                    id = alb.browseId,
                    title = alb.title,
                    subtitle = if (!alb.year.isNullOrBlank()) "Album • ${alb.artist} • ${alb.year}" else "Album • ${alb.artist}",
                    thumbnailUrl = alb.thumbnailUrl,
                    album = alb
                )
            }
        }

        val normalizedQuery = query.trim().lowercase(Locale.ROOT).replace(Regex("""\s+"""), " ")
        if (normalizedQuery.isNotEmpty() && artists.isNotEmpty()) {
            val firstArtist = artists.first()
            val normalizedArtist = firstArtist.name.trim().lowercase(Locale.ROOT).replace(Regex("""\s+"""), " ")
            if (normalizedQuery == normalizedArtist) {
                if (topResult?.type != TopResultType.ARTIS) {
                    val originalSong = topResult?.song
                    if (originalSong != null && !originalSong.videoId.isNullOrBlank()) {
                        if (songs.none { it.videoId == originalSong.videoId || it.id == originalSong.id }) {
                            songs.add(0, originalSong)
                        }
                    }
                    topResult = TopResult(
                        type = TopResultType.ARTIS,
                        id = firstArtist.browseId,
                        title = firstArtist.name,
                        subtitle = "Artis",
                        thumbnailUrl = firstArtist.thumbnailUrl,
                        artist = firstArtist
                    )
                }
            }
        }

        Log.d(TAG, "hasil semua lagu=${songs.size} artis=${artists.size} album=${albums.size}")
        Log.d(TAG, "hasil teratas tipe=${topResult?.type?.name?.lowercase(Locale.ROOT) ?: "null"}")

        return SearchAllResult(
            topResult = topResult,
            songs = songs,
            artists = artists,
            albums = albums
        )
    }

    /**
     * Mengurai kartu musicCardShelfRenderer menjadi TopResult.
     */
    private fun parseTopResultFromCard(card: JSONObject): TopResult? {
        val header = card.optJSONObject("header")?.optJSONObject("musicCardShelfHeaderBasicRenderer")
        val titleObj = card.optJSONObject("title") ?: header?.optJSONObject("title")
        val titleRuns = titleObj?.optJSONArray("runs")
        val title = extractRunsText(titleObj)
        if (title.isBlank()) return null

        val subtitleObj = card.optJSONObject("subtitle") ?: header?.optJSONObject("subtitle")
        val subtitleRuns = subtitleObj?.optJSONArray("runs")

        val thumbnailObj = card.optJSONObject("thumbnail")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
        val thumbnails = thumbnailObj?.optJSONArray("thumbnails")
        var imageUrl: String? = null
        if (thumbnails != null && thumbnails.length() > 0) {
            imageUrl = thumbnails.optJSONObject(thumbnails.length() - 1)?.optString("url")
        }
        val finalThumbnailUrl = upgradeThumbnailUrl(imageUrl)

        val titleFirstRun = titleRuns?.optJSONObject(0)
        val titleNavEndpoint = titleFirstRun?.optJSONObject("navigationEndpoint")
        val titleWatchEndpoint = titleNavEndpoint?.optJSONObject("watchEndpoint")
        val titleBrowseEndpoint = titleNavEndpoint?.optJSONObject("browseEndpoint")
        val titlePageType = titleBrowseEndpoint?.optJSONObject("browseEndpointContextSupportedConfigs")
            ?.optJSONObject("browseEndpointContextMusicConfig")
            ?.optString("pageType") ?: ""

        val cardNavEndpoint = card.optJSONObject("navigationEndpoint") ?: header?.optJSONObject("navigationEndpoint")
        val cardWatchEndpoint = titleWatchEndpoint
            ?: cardNavEndpoint?.optJSONObject("watchEndpoint")
            ?: card.optJSONObject("onTap")?.optJSONObject("watchEndpoint")
        val videoId = cardWatchEndpoint?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: findWatchEndpointVideoId(card)

        val cardKeys = mutableListOf<String>()
        val keysIter = card.keys()
        while (keysIter.hasNext()) cardKeys.add(keysIter.next())
        val subRunTexts = mutableListOf<String>()
        if (subtitleRuns != null) {
            for (i in 0 until minOf(6, subtitleRuns.length())) {
                subRunTexts.add(subtitleRuns.optJSONObject(i)?.optString("text") ?: "")
            }
        }
        val hasWatchInTitle = titleWatchEndpoint != null
        val hasWatchInCard = cardWatchEndpoint != null || !videoId.isNullOrBlank()
        Log.d(TAG, "kartu kunci=$cardKeys subtitleRuns=$subRunTexts watchJudul=$hasWatchInTitle watchKartu=$hasWatchInCard pageTypeJudul=$titlePageType")

        val firstRunText = subtitleRuns?.optJSONObject(0)?.optString("text")?.trim() ?: ""
        val firstMarker = firstRunText.lowercase(Locale.ROOT)

        var matchedType: TopResultType? = when (firstMarker) {
            "lagu", "song", "video" -> TopResultType.LAGU
            "artis", "artist" -> TopResultType.ARTIS
            "album", "playlist" -> TopResultType.ALBUM
            else -> null
        }

        if (matchedType == null) {
            matchedType = when {
                titleWatchEndpoint != null -> TopResultType.LAGU
                titlePageType.endsWith("ARTIST") -> TopResultType.ARTIS
                titlePageType.endsWith("ALBUM") -> TopResultType.ALBUM
                else -> null
            }
        }

        if (matchedType == null) {
            val isTitleArtist = titlePageType.endsWith("ARTIST")
            if (hasWatchInCard && !isTitleArtist) {
                matchedType = TopResultType.LAGU
            }
        }

        val topType = matchedType ?: TopResultType.LAGU

        val segments = mutableListOf<MutableList<JSONObject>>()
        var currentSeg = mutableListOf<JSONObject>()
        if (subtitleRuns != null) {
            for (i in 0 until subtitleRuns.length()) {
                val r = subtitleRuns.optJSONObject(i) ?: continue
                val t = r.optString("text") ?: ""
                if (t.contains("•")) {
                    if (currentSeg.isNotEmpty()) {
                        segments.add(currentSeg)
                        currentSeg = mutableListOf()
                    }
                } else {
                    currentSeg.add(r)
                }
            }
            if (currentSeg.isNotEmpty()) {
                segments.add(currentSeg)
            }
        }

        val typeMarkers = setOf("lagu", "song", "video", "track", "artis", "artist", "album", "ep", "single", "playlist")
        val contentSegments = if (segments.isNotEmpty() && segments.first().joinToString("") { it.optString("text") }.trim().lowercase(Locale.ROOT) in typeMarkers) {
            segments.drop(1)
        } else {
            segments
        }

        var rawDurationStr: String? = null
        val nonDurationSegments = mutableListOf<List<JSONObject>>()
        for (seg in contentSegments) {
            val text = seg.joinToString("") { it.optString("text") }.trim()
            val clean = text.replace('.', ':')
            if (clean.matches(Regex("""^(\d{1,2}:)?\d{1,2}:\d{2}$"""))) {
                rawDurationStr = clean
            } else {
                nonDurationSegments.add(seg)
            }
        }

        val formattedDuration = if (!rawDurationStr.isNullOrBlank()) {
            val parts = rawDurationStr.split(':')
            if (parts.size == 2) {
                val m = parts[0].toLongOrNull() ?: 0L
                val s = parts[1].toLongOrNull() ?: 0L
                String.format(Locale.ROOT, "%d:%02d", m, s)
            } else if (parts.size == 3) {
                val h = parts[0].toLongOrNull() ?: 0L
                val m = parts[1].toLongOrNull() ?: 0L
                val s = parts[2].toLongOrNull() ?: 0L
                String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
            } else {
                rawDurationStr
            }
        } else ""

        val durationMs = if (formattedDuration.isNotBlank()) parseDurationMs(formattedDuration) else 0L

        return when (topType) {
            TopResultType.ARTIS -> {
                val effectiveId =
                    titleBrowseEndpoint?.optString("browseId")?.takeIf { it.isNotBlank() }
                        ?: cardNavEndpoint?.optJSONObject("browseEndpoint")?.optString("browseId")
                            ?.takeIf { it.isNotBlank() }
                        ?: card.optJSONObject("onTap")?.optJSONObject("browseEndpoint")
                            ?.optString("browseId")?.takeIf { it.isNotBlank() }
                        ?: findBrowseEndpointWithPrefix(card, "UC") ?: ""
                val listenersText =
                    nonDurationSegments.firstOrNull()?.joinToString("") { it.optString("text") }
                        ?.trim().orEmpty()
                val subtitleText =
                    if (listenersText.isNotBlank()) "Artis • $listenersText" else "Artis"
                val artist = ArtistSearchResult(
                    browseId = effectiveId,
                    name = title,
                    thumbnailUrl = finalThumbnailUrl
                )

                val popularSongs = mutableListOf<Song>()
                val cardContents = card.optJSONArray("contents")
                if (cardContents != null) {
                    for (i in 0 until cardContents.length()) {
                        val item = cardContents.optJSONObject(i)
                            ?.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                        val vId = item.optJSONObject("playlistItemData")?.optString("videoId")
                            ?.takeIf { it.isNotBlank() }
                            ?: findWatchEndpointVideoId(item)
                        if (!vId.isNullOrBlank()) {
                            val song = parseSongItem(item, vId, defaultArtist = title)
                            if (song != null) {
                                popularSongs.add(song)
                                if (popularSongs.size >= 4) break
                            }
                        }
                    }
                }

                TopResult(
                    type = TopResultType.ARTIS,
                    id = effectiveId,
                    title = title,
                    subtitle = subtitleText,
                    thumbnailUrl = finalThumbnailUrl,
                    artist = artist,
                    popularSongs = popularSongs
                )
            }

            TopResultType.ALBUM -> {
                val effectiveId =
                    titleBrowseEndpoint?.optString("browseId")?.takeIf { it.isNotBlank() }
                        ?: cardNavEndpoint?.optJSONObject("browseEndpoint")?.optString("browseId")
                            ?.takeIf { it.isNotBlank() }
                        ?: card.optJSONObject("onTap")?.optJSONObject("browseEndpoint")
                            ?.optString("browseId")?.takeIf { it.isNotBlank() }
                        ?: findBrowseEndpointWithPrefix(card, "MPRE") ?: ""
                val nonDurTexts = nonDurationSegments.map { seg ->
                    seg.joinToString("") { it.optString("text") }.trim()
                }
                val artistName = nonDurTexts.firstOrNull().orEmpty()
                val year =
                    nonDurTexts.getOrNull(1)?.takeIf { it.matches(Regex("""^\d{4}$""")) } ?: ""
                val subtitleText = when {
                    artistName.isNotBlank() && year.isNotBlank() -> "Album • $artistName • $year"
                    artistName.isNotBlank() -> "Album • $artistName"
                    else -> "Album"
                }
                val album = AlbumSearchResult(
                    browseId = effectiveId,
                    title = title,
                    artist = artistName,
                    year = year,
                    thumbnailUrl = finalThumbnailUrl
                )
                TopResult(
                    type = TopResultType.ALBUM,
                    id = effectiveId,
                    title = title,
                    subtitle = subtitleText,
                    thumbnailUrl = finalThumbnailUrl,
                    album = album
                )
            }

            TopResultType.LAGU -> {
                val effectiveVideoId = videoId ?: ""
                val artistNames = mutableListOf<String>()
                var albumName = ""
                for (seg in nonDurationSegments) {
                    val segRunsWithArtist = seg.filter { r ->
                        val bId =
                            r.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
                                ?.optString("browseId")
                        bId != null && bId.startsWith("UC")
                    }
                    if (segRunsWithArtist.isNotEmpty()) {
                        for (r in segRunsWithArtist) {
                            val aName = r.optString("text").trim()
                            if (aName.isNotBlank() && aName != ",") artistNames.add(aName)
                        }
                    } else {
                        val segText = seg.joinToString("") { it.optString("text") }.trim()
                        if (!segText.contains(
                                "ditonton",
                                ignoreCase = true
                            ) && !segText.contains("views", ignoreCase = true)
                        ) {
                            if (artistNames.isEmpty()) {
                                artistNames.add(segText)
                            } else if (albumName.isBlank()) {
                                albumName = segText
                            }
                        }
                    }
                }

                val finalArtist = if (artistNames.isNotEmpty()) {
                    artistNames.joinToString(", ")
                } else {
                    "Artis tidak diketahui"
                }

                val subtitleText = if (formattedDuration.isNotBlank()) {
                    "Lagu • $finalArtist • $formattedDuration"
                } else {
                    "Lagu • $finalArtist"
                }

                val song = if (effectiveVideoId.isNotBlank()) {
                    Song(
                        id = "yt_$effectiveVideoId",
                        title = title,
                        artist = finalArtist,
                        album = albumName,
                        durationMs = durationMs,
                        thumbnailUrl = finalThumbnailUrl,
                        videoId = effectiveVideoId
                    )
                } else null

                TopResult(
                    type = TopResultType.LAGU,
                    id = effectiveVideoId,
                    title = title,
                    subtitle = subtitleText,
                    thumbnailUrl = finalThumbnailUrl,
                    song = song
                )
            }
        }
    }

    private fun extractBrowseIdAndPageType(item: JSONObject): Pair<String?, String?> {
        val flexCols = item.optJSONArray("flexColumns")
        val itemNav = item.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
        var browseId = itemNav?.optString("browseId")?.takeIf { it.isNotBlank() }
        var pageType = itemNav?.optJSONObject("browseEndpointContextSupportedConfigs")
            ?.optJSONObject("browseEndpointContextMusicConfig")
            ?.optString("pageType")?.takeIf { it.isNotBlank() }

        if (browseId == null && flexCols != null && flexCols.length() > 0) {
            val titleObj = flexCols.optJSONObject(0)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
            val runs = titleObj?.optJSONArray("runs")
            if (runs != null && runs.length() > 0) {
                val runEp = runs.optJSONObject(0)?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
                if (runEp != null) {
                    browseId = runEp.optString("browseId")?.takeIf { it.isNotBlank() }
                    pageType = runEp.optJSONObject("browseEndpointContextSupportedConfigs")
                        ?.optJSONObject("browseEndpointContextMusicConfig")
                        ?.optString("pageType")?.takeIf { it.isNotBlank() }
                }
            }
        }
        return browseId to pageType
    }

    private fun parseSongItem(item: JSONObject, videoId: String, defaultArtist: String? = null): Song? {
        val flexColumns = item.optJSONArray("flexColumns")
        val col0 = flexColumns?.optJSONObject(0)
        val text0 = col0?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")
        val title = extractRunsText(text0).ifBlank { "Tanpa Judul" }

        val col1 = flexColumns?.optJSONObject(1)
        val text1 = col1?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")
        val runs1 = text1?.optJSONArray("runs")

        var artistBrowseId: String? = null
        var albumBrowseId: String? = null
        val segments = mutableListOf<String>()
        val currentSeg = StringBuilder()
        if (runs1 != null) {
            for (i in 0 until runs1.length()) {
                val runObj = runs1.optJSONObject(i) ?: continue
                val runText = runObj.optString("text") ?: ""
                val bId = runObj.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?.optString("browseId")

                if (!bId.isNullOrBlank()) {
                    if (bId.startsWith("UC") && artistBrowseId == null) {
                        artistBrowseId = bId
                    } else if (bId.startsWith("MPRE") && albumBrowseId == null) {
                        albumBrowseId = bId
                    }
                }

                if (runText.contains("•")) {
                    val seg = currentSeg.toString().trim()
                    if (seg.isNotEmpty()) segments.add(seg)
                    currentSeg.clear()
                } else {
                    currentSeg.append(runText)
                }
            }
            val lastSeg = currentSeg.toString().trim()
            if (lastSeg.isNotEmpty()) segments.add(lastSeg)
        }

        val typeMarkers = setOf("lagu", "video", "song", "track")
        val nonTypeSegments = segments.filter { seg ->
            seg.lowercase(Locale.ROOT) !in typeMarkers
        }

        var durationMs = 0L
        val infoSegments = nonTypeSegments.toMutableList()
        if (infoSegments.isNotEmpty()) {
            val last = infoSegments.last()
            val cleanLast = last.replace('.', ':')
            if (cleanLast.matches(Regex("""^(\d{1,2}:)?\d{1,2}:\d{2}$"""))) {
                durationMs = parseDurationMs(cleanLast)
                infoSegments.removeAt(infoSegments.size - 1)
            }
        }

        val (artist, album) = when (infoSegments.size) {
            0 -> (defaultArtist ?: "Artis tidak diketahui") to ""
            1 -> infoSegments[0] to ""
            else -> {
                val albumName = infoSegments.last()
                val artistName = infoSegments.subList(0, infoSegments.size - 1).joinToString(", ")
                artistName to albumName
            }
        }

        val thumbnailObj = item.optJSONObject("thumbnail")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
        val thumbnails = thumbnailObj?.optJSONArray("thumbnails")
        var imageUrl: String? = null
        if (thumbnails != null && thumbnails.length() > 0) {
            val lastThumb = thumbnails.optJSONObject(thumbnails.length() - 1)
            imageUrl = lastThumb?.optString("url")
        }

        return Song(
            id = "yt_$videoId",
            title = title,
            artist = if (artist.isBlank()) "Artis tidak diketahui" else artist,
            album = album,
            durationMs = durationMs,
            thumbnailUrl = upgradeThumbnailUrl(imageUrl),
            contentUri = null,
            dateAdded = 0L,
            albumId = 0L,
            videoId = videoId,
            artistBrowseId = artistBrowseId,
            albumBrowseId = albumBrowseId
        )
    }

    private fun parseArtistItem(item: JSONObject, browseId: String): ArtistSearchResult? {
        val flexCols = item.optJSONArray("flexColumns") ?: return null
        val titleObj = flexCols.optJSONObject(0)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
        val name = extractRunsText(titleObj)
        if (name.isBlank()) return null

        val thumbnailObj = item.optJSONObject("thumbnail")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
        val thumbnails = thumbnailObj?.optJSONArray("thumbnails")
        var imageUrl: String? = null
        if (thumbnails != null && thumbnails.length() > 0) {
            val lastThumb = thumbnails.optJSONObject(thumbnails.length() - 1)
            imageUrl = lastThumb?.optString("url")
        }

        return ArtistSearchResult(
            browseId = browseId,
            name = name,
            thumbnailUrl = upgradeThumbnailUrl(imageUrl)
        )
    }

    private fun parseAlbumItem(item: JSONObject, browseId: String): AlbumSearchResult? {
        val flexCols = item.optJSONArray("flexColumns") ?: return null
        val titleObj = flexCols.optJSONObject(0)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
        val title = extractRunsText(titleObj)
        if (title.isBlank()) return null

        var artist = "Artis tidak diketahui"
        var year: String? = null
        if (flexCols.length() > 1) {
            val subtitleRuns = flexCols.optJSONObject(1)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
                ?.optJSONArray("runs")
            if (subtitleRuns != null) {
                val segs = mutableListOf<String>()
                val curr = StringBuilder()
                for (i in 0 until subtitleRuns.length()) {
                    val r = subtitleRuns.optJSONObject(i) ?: continue
                    val t = r.optString("text") ?: ""
                    if (t.contains("•")) {
                        val s = curr.toString().trim()
                        if (s.isNotEmpty()) segs.add(s)
                        curr.clear()
                    } else {
                        curr.append(t)
                    }
                }
                val lastS = curr.toString().trim()
                if (lastS.isNotEmpty()) segs.add(lastS)

                val nonType = segs.filter { it.lowercase(Locale.ROOT) !in setOf("album", "ep", "single", "singel") }
                if (nonType.isNotEmpty()) {
                    artist = nonType[0]
                    if (nonType.size > 1 && nonType[1].matches(Regex("""^\d{4}$"""))) {
                        year = nonType[1]
                    }
                }
            }
        }

        val thumbnailObj = item.optJSONObject("thumbnail")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
        val thumbnails = thumbnailObj?.optJSONArray("thumbnails")
        var imageUrl: String? = null
        if (thumbnails != null && thumbnails.length() > 0) {
            val lastThumb = thumbnails.optJSONObject(thumbnails.length() - 1)
            imageUrl = lastThumb?.optString("url")
        }

        return AlbumSearchResult(
            browseId = browseId,
            title = title,
            artist = artist,
            year = year,
            thumbnailUrl = upgradeThumbnailUrl(imageUrl)
        )
    }
}

/**
 * Satu bagian carousel di halaman kategori "Jenis musik & suasana" YouTube Music.
 * Setiap bagian berisi judul (dari musicCarouselShelfBasicHeaderRenderer) dan
 * daftar playlist resmi.
 */
data class MoodCategorySection(
    val title: String,
    val playlists: List<OnlinePlaylistSearchResult>
)