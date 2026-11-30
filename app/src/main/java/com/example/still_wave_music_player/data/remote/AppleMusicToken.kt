package com.example.still_wave_music_player.data.remote

import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

/** Token web-player Apple Music. Tidak resmi; kegagalan selalu dikembalikan sebagai null. */
object AppleMusicToken {
    private const val BROWSE_URL = "https://music.apple.com/us/browse"
    private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0 Safari/537.36"
    private const val ISSUER = "AMPWebPlay"
    private const val BACKOFF_MS = 10 * 60 * 1000L
    private val jwtRegex = Regex("eyJ[\\w-]+\\.eyJ[\\w-]+\\.[\\w-]+")
    private val mutex = Mutex()

    @Volatile var cacheDir: File? = null
    @Volatile private var memoryToken: String? = null
    @Volatile private var rejectedToken: String? = null
    @Volatile private var nextAttemptAt = 0L

    suspend fun get(): String? = withContext(Dispatchers.IO) {
        val current = memoryToken
        if (current != null && isValid(current)) return@withContext current
        mutex.withLock {
            val again = memoryToken
            if (again != null && isValid(again)) return@withLock again
            val saved = readSaved()
            if (saved != null && isValid(saved)) {
                memoryToken = saved
                return@withLock saved
            }
            if (System.currentTimeMillis() < nextAttemptAt) return@withLock null
            val fresh = runCatching { scrape() }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
            if (fresh == null) {
                nextAttemptAt = System.currentTimeMillis() + BACKOFF_MS
                null
            } else {
                memoryToken = fresh
                save(fresh)
                fresh
            }
        }
    }

    fun invalidate(token: String) {
        rejectedToken = token
        if (memoryToken == token) memoryToken = null
    }

    internal fun isValid(token: String, nowSeconds: Long = System.currentTimeMillis() / 1000): Boolean {
        if (token == rejectedToken) return false
        return runCatching {
            val payload = token.split('.')[1]
            val json = String(Base64.decode(payload, Base64.URL_SAFE or Base64.NO_WRAP))
            val obj = JSONObject(json)
            obj.optString("iss") == ISSUER && obj.optLong("exp", 0L) > nowSeconds + 86_400L
        }.getOrDefault(false)
    }

    private fun scrape(): String? {
        val html = getText(BROWSE_URL) ?: return null
        findValid(html)?.let { return it }
        val scripts = Regex("/assets/index[\\w~.\\-/]*\\.js")
            .findAll(html).map { it.value }.distinct()
            .sortedBy { it.contains("legacy", ignoreCase = true) }
        for (path in scripts) {
            val js = getText("https://music.apple.com$path") ?: continue
            findValid(js)?.let { return it }
        }
        return null
    }

    private fun findValid(text: String): String? {
        val decoded = Regex("content=\"([^\"]+)\"").find(text)?.groupValues?.getOrNull(1)
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
        val candidates = sequenceOf(decoded, text).filterNotNull().flatMap { source ->
            jwtRegex.findAll(source).map { it.value }
        }
        return candidates.firstOrNull { isValid(it) }
    }

    private fun file(): File? = cacheDir?.let { File(it, "apple_webplay.token") }
    private fun readSaved(): String? = runCatching { file()?.takeIf { it.isFile }?.readText()?.trim() }.getOrNull()
    private fun save(value: String) { runCatching { file()?.apply { parentFile?.mkdirs() }?.writeText(value) } }

    private fun getText(url: String): String? {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "text/html,application/javascript,*/*")
        }
        return try {
            if (c.responseCode !in 200..299) null else c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }
}
