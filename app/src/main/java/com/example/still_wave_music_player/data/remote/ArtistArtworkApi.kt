package com.example.still_wave_music_player.data.remote

import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Sumber artwork artis: Apple Music Web API, dengan fallback Deezer. */
object ArtistArtworkApi {
    private const val TAG = "ArtistArtworkApi"
    private const val CACHE_VERSION = 3
    private const val CACHE_PREFIX = "artist-v$CACHE_VERSION-"
    private const val TTL_FOUND_MS = 7L * 24 * 60 * 60 * 1000
    private const val TTL_EMPTY_MS = 1L * 24 * 60 * 60 * 1000
    private const val MEMORY_CACHE_ENTRIES = 30
    private const val APPLE_API = "https://amp-api.music.apple.com"
    private const val DEEZER_API = "https://api.deezer.com/search/artist"
    private const val AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/133 Mobile Safari/537.36"

    private val memoryCache = object : LruCache<String, ArtistArtwork>(MEMORY_CACHE_ENTRIES) {}
    private val prefetchSemaphore = Semaphore(2)

    @Volatile var cacheDir: File? = null

    data class ArtistArtwork(
        val heroUrl: String? = null,
        val logoUrl: String? = null,
        val backgroundColor: String? = null,
        val keyColor: String? = null,
        val source: String = ""
    )

    sealed interface LookupResult {
        data class Found(val artwork: ArtistArtwork) : LookupResult
        data object Empty : LookupResult
        data object Failed : LookupResult
    }

    /** Cek LruCache saja (tanpa I/O). Untuk komposisi pertama di ViewModel. */
    fun peekMemory(artistName: String): ArtistArtwork? {
        if (artistName.isBlank()) return null
        return memoryCache.get(normalizeKey(artistName))
    }

    /** Prefetch prioritas rendah: lewati yang sudah ada di memori, batasi 2 permintaan paralel. */
    suspend fun prefetch(artistName: String) {
        if (artistName.isBlank()) return
        if (peekMemory(artistName) != null) return
        prefetchSemaphore.withPermit {
            runCatching { findWithStatus(artistName) }
        }
    }

    /** Backward compatible: null bila gagal atau tidak ada artwork. */
    suspend fun find(artistName: String): ArtistArtwork? = when (val r = findWithStatus(artistName)) {
        is LookupResult.Found -> r.artwork
        else -> null
    }

    /** Versi berstatus untuk ViewModel: membedakan Found / Empty / Failed. */
    suspend fun findWithStatus(artistName: String): LookupResult = withContext(Dispatchers.IO) {
        if (artistName.isBlank()) return@withContext LookupResult.Empty
        val key = normalizeKey(artistName)

        memoryCache.get(key)?.let { return@withContext LookupResult.Found(it) }

        when (val disk = readDisk(key)) {
            is DiskLookup.Hit -> {
                memoryCache.put(key, disk.artwork)
                return@withContext LookupResult.Found(disk.artwork)
            }
            DiskLookup.EmptyHit -> return@withContext LookupResult.Empty
            DiskLookup.Miss -> {}
        }

        when (val net = lookupNetwork(artistName)) {
            is NetworkOutcome.Found -> {
                memoryCache.put(key, net.artwork)
                writeDiskFound(key, net.artwork)
                LookupResult.Found(net.artwork)
            }
            NetworkOutcome.Empty -> {
                writeDiskEmpty(key)
                LookupResult.Empty
            }
            NetworkOutcome.Failed -> LookupResult.Failed
        }
    }

    // ── Jaringan ────────────────────────────────────────────────────────────

    private sealed interface NetworkOutcome {
        data class Found(val artwork: ArtistArtwork) : NetworkOutcome
        data object Empty : NetworkOutcome
        data object Failed : NetworkOutcome
    }

    private sealed interface SourceResult {
        data class Hit(val artwork: ArtistArtwork) : SourceResult
        data object NoMatch : SourceResult
        data object NetworkFailed : SourceResult
    }

    private suspend fun lookupNetwork(artistName: String): NetworkOutcome {
        val apple = runCatching { findApple(artistName) }
            .onFailure { Log.w(TAG, "Apple lookup gagal: ${it.message}") }
            .getOrNull() ?: SourceResult.NetworkFailed

        if (apple is SourceResult.Hit &&
            (apple.artwork.heroUrl != null || apple.artwork.logoUrl != null)
        ) {
            return NetworkOutcome.Found(apple.artwork)
        }

        val deezer = runCatching { findDeezer(artistName) }
            .onFailure { Log.w(TAG, "Deezer lookup gagal: ${it.message}") }
            .getOrNull() ?: SourceResult.NetworkFailed

        if (deezer is SourceResult.Hit && deezer.artwork.heroUrl != null) {
            return NetworkOutcome.Found(deezer.artwork)
        }

        val anyReachable = apple !is SourceResult.NetworkFailed ||
                deezer !is SourceResult.NetworkFailed
        return if (anyReachable) NetworkOutcome.Empty else NetworkOutcome.Failed
    }

    private suspend fun findApple(name: String): SourceResult {
        val token = AppleMusicToken.get() ?: return SourceResult.NetworkFailed
        val term = URLEncoder.encode(name, "UTF-8")
        val search = getJson(
            "$APPLE_API/v1/catalog/us/search?term=$term&types=artists&limit=10",
            token
        ) ?: return SourceResult.NetworkFailed

        val artists = search.optJSONObject("results")?.optJSONObject("artists")?.optJSONArray("data")
            ?: return SourceResult.NoMatch
        val artistId = (0 until artists.length()).asSequence()
            .mapNotNull { artists.optJSONObject(it) }
            .firstOrNull {
                normalize(it.optJSONObject("attributes")?.optString("name") ?: "") == normalize(name)
            }
            ?.optString("id") ?: return SourceResult.NoMatch

        val detail = getJson(
            "$APPLE_API/v1/catalog/us/artists/$artistId?extend=artwork,editorialArtwork,editorialVideo",
            token
        ) ?: return SourceResult.NetworkFailed
        val attrs = detail.optJSONArray("data")?.optJSONObject(0)?.optJSONObject("attributes")
            ?: return SourceResult.NetworkFailed

        val editorial = attrs.optJSONObject("editorialArtwork")
        val motion = attrs.optJSONObject("motionArtistSquare1x1")
        val hero = artworkUrl(
            motion?.optJSONObject("previewFrame")
                ?: editorial?.optJSONObject("vipSquare")
                ?: editorial?.optJSONObject("square")
                ?: attrs.optJSONObject("artwork"),
            format = "jpg"
        )
        val whiteLogo = editorial?.optJSONObject("musicContentWhiteLogoTrimmed")
        val colorLogo = editorial?.optJSONObject("musicContentColorLogoTrimmed")
        val logo = artworkUrl(whiteLogo ?: colorLogo, format = "png")

        return SourceResult.Hit(
            ArtistArtwork(
                heroUrl = hero,
                logoUrl = logo,
                backgroundColor = attrs.optString("bgColor").takeIf { it.isNotBlank() },
                keyColor = attrs.optString("keyColor").takeIf { it.isNotBlank() },
                source = "Apple Music"
            )
        )
    }

    private fun findDeezer(name: String): SourceResult {
        val q = URLEncoder.encode(name, "UTF-8")
        val root = getJson("$DEEZER_API?q=$q") ?: return SourceResult.NetworkFailed
        val data = root.optJSONArray("data") ?: return SourceResult.NoMatch
        val item = (0 until data.length()).asSequence()
            .mapNotNull { data.optJSONObject(it) }
            .firstOrNull { normalize(it.optString("name")) == normalize(name) }
            ?: data.optJSONObject(0) ?: return SourceResult.NoMatch
        return SourceResult.Hit(
            ArtistArtwork(
                heroUrl = item.optString("picture_xl").takeIf { it.isNotBlank() },
                source = "Deezer"
            )
        )
    }

    private fun artworkUrl(obj: JSONObject?, format: String): String? {
        val template = obj?.optString("url")?.takeIf { it.isNotBlank() } ?: return null
        val originalWidth = obj.optInt("width", 0)
        val originalHeight = obj.optInt("height", 0)
        val targetWidth = if (format == "png") 1200 else 1600
        val width = if (originalWidth > 0) minOf(targetWidth, originalWidth) else targetWidth
        val height = if (originalWidth > 0 && originalHeight > 0) {
            (width.toDouble() * originalHeight / originalWidth).toInt().coerceAtLeast(1)
        } else if (format == "png") 400 else 1600
        return template
            .replace("{w}", width.toString())
            .replace("{h}", height.toString())
            .replace("{f}", format)
            .replace("{c}", if (format == "png") "" else "bb")
            .replace(Regex("(?i)\\.jpe?g(?=([?#]|$))"), ".png")
    }

    private fun getJson(url: String, token: String? = null): JSONObject? =
        get(url, token)?.let { runCatching { JSONObject(it) }.getOrNull() }

    private fun get(url: String, token: String? = null): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 15_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", AGENT)
            setRequestProperty("Accept", "application/json,text/html,*/*")
            setRequestProperty("Origin", "https://music.apple.com")
            setRequestProperty("Referer", "https://music.apple.com/")
            token?.let { setRequestProperty("Authorization", "Bearer $it") }
        }
        return try {
            val status = conn.responseCode
            if (status == HttpURLConnection.HTTP_UNAUTHORIZED && token != null) {
                AppleMusicToken.invalidate(token)
            }
            if (status !in 200..299) null
            else conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun normalize(value: String): String =
        value.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    private fun normalizeKey(value: String): String =
        normalize(value).replace(Regex("\\s+"), "_").ifBlank { "_" }

    // ── Cache disk (satu file JSON per artis) ───────────────────────────────

    private sealed interface DiskLookup {
        data class Hit(val artwork: ArtistArtwork) : DiskLookup
        data object EmptyHit : DiskLookup
        data object Miss : DiskLookup
    }

    private fun cacheFile(key: String): File? {
        val dir = cacheDir ?: return null
        return File(dir, "$CACHE_PREFIX$key.json")
    }

    private fun readDisk(key: String): DiskLookup {
        val file = cacheFile(key) ?: return DiskLookup.Miss
        if (!file.isFile) return DiskLookup.Miss
        return runCatching {
            val json = JSONObject(file.readText())
            if (json.optInt("version", 0) != CACHE_VERSION) {
                file.delete()
                return DiskLookup.Miss
            }
            val savedAt = json.optLong("savedAt", 0L)
            val found = json.optBoolean("found", false)
            val ttl = if (found) TTL_FOUND_MS else TTL_EMPTY_MS
            if (System.currentTimeMillis() - savedAt > ttl) {
                file.delete()
                return DiskLookup.Miss
            }
            if (!found) return DiskLookup.EmptyHit
            DiskLookup.Hit(
                ArtistArtwork(
                    heroUrl = optNullableString(json, "heroUrl"),
                    logoUrl = optNullableString(json, "logoUrl"),
                    backgroundColor = optNullableString(json, "backgroundColor"),
                    keyColor = optNullableString(json, "keyColor"),
                    source = json.optString("source")
                )
            )
        }.getOrDefault(DiskLookup.Miss)
    }

    private fun optNullableString(json: JSONObject, key: String): String? =
        if (json.isNull(key)) null
        else json.optString(key).takeIf { it.isNotBlank() }

    private fun writeDiskFound(key: String, artwork: ArtistArtwork) {
        val file = cacheFile(key) ?: return
        runCatching {
            file.parentFile?.mkdirs()
            val json = JSONObject().apply {
                put("version", CACHE_VERSION)
                put("savedAt", System.currentTimeMillis())
                put("found", true)
                put("heroUrl", artwork.heroUrl ?: JSONObject.NULL)
                put("logoUrl", artwork.logoUrl ?: JSONObject.NULL)
                put("backgroundColor", artwork.backgroundColor ?: JSONObject.NULL)
                put("keyColor", artwork.keyColor ?: JSONObject.NULL)
                put("source", artwork.source)
            }
            file.writeText(json.toString())
        }.onFailure { Log.w(TAG, "writeDiskFound gagal: ${it.message}") }
    }

    private fun writeDiskEmpty(key: String) {
        val file = cacheFile(key) ?: return
        runCatching {
            file.parentFile?.mkdirs()
            val json = JSONObject().apply {
                put("version", CACHE_VERSION)
                put("savedAt", System.currentTimeMillis())
                put("found", false)
            }
            file.writeText(json.toString())
        }.onFailure { Log.w(TAG, "writeDiskEmpty gagal: ${it.message}") }
    }
}