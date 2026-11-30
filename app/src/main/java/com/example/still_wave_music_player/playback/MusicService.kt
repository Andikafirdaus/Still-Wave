package com.example.still_wave_music_player.playback

import android.app.ActivityManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.net.Uri
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.still_wave_music_player.MainActivity
import com.example.still_wave_music_player.data.remote.YouTubeStreamResolver
import com.example.still_wave_music_player.data.repository.SettingsRepository
import com.example.still_wave_music_player.together.ListenTogetherManager
import com.example.still_wave_music_player.utils.DevicePerformance
import com.example.still_wave_music_player.utils.DevicePerformanceProfile
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Service pemutaran audio latar belakang dan notifikasi berbasis Media3 MediaSessionService.
 * Mendukung pemutaran lagu lokal dan lagu online YouTube Music via ResolvingDataSource.
 */
class MusicService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var lastRetriedVideoId: String? = null
    private var lastResolvedClient: String? = null
    private var retryCountForCurrentVideo = 0

    // Fase 5: Prefetch & Crossfade
    private val serviceScope = CoroutineScope(Dispatchers.Main)
    private var prefetchJob: Job? = null
    private var crossfadeJob: Job? = null
    private var isFadingOut = false
    private var isFadingIn = false
    private var isAutoMixBlending = false
    private var transitionController: TransitionPlayerController? = null
    private var transitionMediaId: String? = null
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var performanceProfile: DevicePerformanceProfile

    override fun onCreate() {
        settingsRepository = SettingsRepository.getInstance(this)
        performanceProfile = DevicePerformance.detect(this)
        val activityManager = getSystemService(ACTIVITY_SERVICE) as? ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo().also { activityManager?.getMemoryInfo(it) }
        val totalRamGb = memoryInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
        val cpuCores = Runtime.getRuntime().availableProcessors()
        Log.d(
            "MusikPlayer",
            "profil perangkat Auto Mix=$performanceProfile " +
                    "ram=${"%.1f".format(totalRamGb)}GB " +
                    "core=$cpuCores " +
                    "android=${Build.VERSION.SDK_INT}"
        )
        super.onCreate()
        YouTubeStreamResolver.clearCache()

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        // 1. Siapkan HTTP DataSource Factory dasar
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)

        // 2. Siapkan DefaultDataSource.Factory (menangani lokal content:// dan online http(s)://)
        val defaultDataSourceFactory = DefaultDataSource.Factory(this, httpDataSourceFactory)

        // 3. Bungkus dengan ResolvingDataSource.Factory untuk skema khusus "ytm://"
        val resolvingDataSourceFactory = ResolvingDataSource.Factory(
            defaultDataSourceFactory,
            object : ResolvingDataSource.Resolver {
                override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
                    val uri = dataSpec.uri
                    if (uri.scheme == "ytm") {
                        val videoId = uri.host?.takeIf { it.isNotBlank() }
                            ?: uri.path?.trimStart('/')?.takeIf { it.isNotBlank() }
                            ?: ""

                        Log.d("MusikPlayer", "resolver dipanggil videoId=$videoId")

                        val resolved = try {
                            YouTubeStreamResolver.resolve(videoId)
                        } catch (e: Exception) {
                            val shortMsg = e.message ?: e.javaClass.simpleName
                            Log.e("MusikPlayer", "resolver gagal: $shortMsg")
                            if (e is IOException) throw e else throw IOException(shortMsg, e)
                        }

                        lastResolvedClient = resolved.clientName
                        Log.d("MusikPlayer", "resolver selesai")

                        val cleanUserAgent = resolved.userAgent.replace(" gzip", "").trim()
                        val mediaHeaders = mapOf(
                            "User-Agent" to cleanUserAgent
                        )

                        httpDataSourceFactory.setUserAgent(cleanUserAgent)
                        httpDataSourceFactory.setDefaultRequestProperties(mediaHeaders)

                        return dataSpec.withUri(Uri.parse(resolved.url))
                            .withAdditionalHeaders(mediaHeaders)
                    }
                    // Lagu lokal atau skema lain dikembalikan apa adanya tanpa perubahan
                    return dataSpec
                }
            }
        )

        val mediaSourceFactory = DefaultMediaSourceFactory(resolvingDataSourceFactory)

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        transitionController = TransitionPlayerController(
            playerFactory = {
                ExoPlayer.Builder(this)
                    .setMediaSourceFactory(mediaSourceFactory)
                    .setAudioAttributes(audioAttributes, false)
                    .setHandleAudioBecomingNoisy(true)
                    .setWakeMode(C.WAKE_MODE_LOCAL)
                    .build()
                    .also { it.skipSilenceEnabled = false }
            },
            scope = serviceScope
        )

        // Skip silence dimatikan agar tidak mengganggu transisi Auto Mix.
        player.skipSilenceEnabled = false
        Log.d("MusikPlayer", "autoMix=${settingsRepository.autoMixEnabled.value} skipSilence=false")

        ListenTogetherManager.attachPlayer(this, player)

        // TAMBAHAN BARU: Hubungkan player ke SleepTimerManager
        SleepTimerManager.attachPlayer(player)

        // 4. Pasang listener penanganan error dan retry kedaluwarsa pada ExoPlayer
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                Log.d("MusikPlayer", "transisi ke videoId=${mediaItem?.mediaId} alasan=$reason")
                val mediaId = mediaItem?.mediaId
                if (mediaId != null && mediaId != lastRetriedVideoId) {
                    lastRetriedVideoId = null
                    retryCountForCurrentVideo = 0
                }

                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                    cancelAutoMixBlend(player, "pengguna ${if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) "seek" else "skip"}")
                }

                // Crossfade: fade in volume lagu baru (jika sedang dalam sesi crossfade)
                if (isFadingOut) {
                    isFadingOut = false
                    startFadeIn(player)
                } else {
                    // Pastikan volume penuh saat tidak ada crossfade
                    if (!isFadingIn) player.volume = 1f
                }

                // Prefetch: hangatkan cache URL lagu berikutnya di background
                scheduleNextTrackPrefetch(player)

                // Mulai monitor posisi untuk crossfade
                startCrossfadeMonitor(player)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    scheduleNextTrackPrefetch(player)
                    startCrossfadeMonitor(player)
                } else {
                    crossfadeJob?.cancel()
                    quietStopTransition()
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady) {
                    crossfadeJob?.cancel()
                    quietStopTransition()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val currentItem = player.currentMediaItem
                val uri = currentItem?.requestMetadata?.mediaUri ?: currentItem?.localConfiguration?.uri
                val isYtm = uri?.scheme == "ytm"

                val videoId = if (isYtm) {
                    uri?.host?.takeIf { it.isNotBlank() } ?: uri?.path?.trimStart('/') ?: ""
                } else {
                    ""
                }

                var cause: Throwable? = error.cause
                var isHttpExpireOrForbidden = false
                var httpCode = 0

                while (cause != null) {
                    if (cause is HttpDataSource.InvalidResponseCodeException) {
                        httpCode = cause.responseCode
                        if (httpCode == 403 || httpCode == 410) {
                            isHttpExpireOrForbidden = true
                            break
                        }
                    }
                    cause = cause.cause
                }

                val causeClassName = error.cause?.javaClass?.name ?: "null"
                val errorCodeName = error.errorCodeName
                val httpInfo = if (httpCode != 0) " kodeHTTP=$httpCode" else ""
                Log.e(
                    "MusikPlayer",
                    "onPlayerError: cause=$causeClassName errorCodeName=$errorCodeName$httpInfo"
                )

                // Jika error 403/410: coba ulang dengan jeda backoff
                if (isYtm && isHttpExpireOrForbidden && videoId.isNotBlank() && retryCountForCurrentVideo < 3) {
                    retryCountForCurrentVideo++
                    Log.w("MusikPlayer", "Stream YouTube kedaluwarsa/ditolak (HTTP $httpCode) untuk videoId=$videoId. Backoff 2 detik sebelum retry ke-$retryCountForCurrentVideo...")

                    YouTubeStreamResolver.invalidate(videoId, failedClient = lastResolvedClient)
                    val lastPosition = player.currentPosition.coerceAtLeast(0L)

                    // BACKOFF: Jeda 2 detik menggunakan Coroutine sebelum retry
                    CoroutineScope(Dispatchers.Main).launch {
                        delay(2000)
                        Log.d("MusikPlayer", "Melanjutkan retry untuk videoId=$videoId")
                        player.prepare()
                        player.seekTo(lastPosition)
                        player.play()
                    }
                    return
                }

                // Reset state fade dan bersihkan job saat terjadi error
                isFadingOut = false
                isFadingIn = false
                crossfadeJob?.cancel()
                cancelAutoMixBlend(player, "error playback")
                player.volume = 1f

                // Jika gagal lagi atau error lain: lompat ke lagu berikutnya atau hentikan
                Log.e("MusikPlayer", "Pemutaran gagal untuk videoId=$videoId: cause=$causeClassName errorCodeName=$errorCodeName$httpInfo")
                lastRetriedVideoId = null
                if (player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.play()
                } else {
                    player.stop()
                }
            }
        })

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        // 5. Callback MediaSession untuk memastikan MediaItem dari MediaController tidak kehilangan URI
        val sessionCallback = object : MediaSession.Callback {
            override fun onAddMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: List<MediaItem>
            ): ListenableFuture<List<MediaItem>> {
                val updatedMediaItems = mediaItems.map { item ->
                    if (item.localConfiguration == null) {
                        val uri = item.requestMetadata.mediaUri
                            ?: if (item.mediaId.isNotBlank()) {
                                if (item.mediaId.startsWith("content://") || item.mediaId.startsWith("file://")) {
                                    Uri.parse(item.mediaId)
                                } else {
                                    Uri.parse("ytm://${item.mediaId}")
                                }
                            } else null

                        if (uri != null) {
                            item.buildUpon()
                                .setUri(uri)
                                .setRequestMetadata(
                                    item.requestMetadata.buildUpon()
                                        .setMediaUri(uri)
                                        .build()
                                )
                                .build()
                        } else {
                            item
                        }
                    } else {
                        item
                    }
                }
                return Futures.immediateFuture(updatedMediaItems)
            }
        }

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(pendingIntent)
            .setCallback(sessionCallback)
            .build()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build()
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        val player = mediaSession?.player
        if (player == null || !player.isPlaying || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        prefetchJob?.cancel()
        crossfadeJob?.cancel()
        transitionController?.cancel()
        transitionController = null
        transitionMediaId = null

        // TAMBAHAN BARU: Putuskan koneksi timer saat service mati
        SleepTimerManager.detachPlayer()

        ListenTogetherManager.detachPlayer()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    // ── Fase 5: Prefetch ──────────────────────────────────────────────────────

    /**
     * Jadwalkan prefetch URL audio lagu berikutnya (jika ada) agar cache hangat
     * sebelum ExoPlayer membutuhkannya. Dipanggil saat lagu transisi atau mulai bermain.
     */
    private fun scheduleNextTrackPrefetch(player: ExoPlayer) {
        prefetchJob?.cancel()
        val currentIndex = player.currentMediaItemIndex
        val lookAhead = when {
            !settingsRepository.autoMixEnabled.value -> 1
            performanceProfile == DevicePerformanceProfile.PENUH -> 2
            else -> 1
        }
        val nextIndexes = (1..lookAhead)
            .map { currentIndex + it }
            .filter { it < player.mediaItemCount }

        if (nextIndexes.isEmpty()) return

        val videoIds = nextIndexes.mapNotNull { index ->
            val item = player.getMediaItemAt(index)
            val uri = item.requestMetadata.mediaUri ?: item.localConfiguration?.uri
            if (uri?.scheme != "ytm") return@mapNotNull null
            uri.host?.takeIf { it.isNotBlank() }
                ?: uri.path?.trimStart('/')?.takeIf { it.isNotBlank() }
        }.distinct()

        if (videoIds.isEmpty()) return

        if (settingsRepository.autoMixEnabled.value) {
            Log.d("MusikPlayer", "autoMix prefetch ${videoIds.size} lagu berikutnya")
        }

        prefetchJob = serviceScope.launch(Dispatchers.IO) {
            for (videoId in videoIds) {
                if (!isActive) break
                if (YouTubeStreamResolver.getCached(videoId) != null) continue
                try {
                    Log.d("MusikPlayer", "prefetch mulai")
                    YouTubeStreamResolver.resolve(videoId)
                    Log.d("MusikPlayer", "prefetch selesai")
                } catch (e: Exception) {
                    Log.w("MusikPlayer", "prefetch gagal: ${e.javaClass.simpleName}")
                }
            }
        }
    }

    // ── Fase 5: Crossfade ─────────────────────────────────────────────────────

    /**
     * Monitor posisi pemutaran dan mulai fade-out volume saat sisa waktu
     * kurang dari atau sama dengan [crossfadeSeconds].
     * Polling setiap 200ms agar responsif tanpa berlebihan mengonsumsi CPU.
     */
    private fun startCrossfadeMonitor(player: ExoPlayer) {
        crossfadeJob?.cancel()
        player.skipSilenceEnabled = false
        val configuredCrossfade = settingsRepository.crossfadeSeconds.value
        val crossfadeSec = AutoMixTransitionPolicy.crossfadeSeconds(
            configuredSeconds = configuredCrossfade,
            autoMixEnabled = settingsRepository.autoMixEnabled.value,
            profile = performanceProfile
        )
        if (crossfadeSec <= 0 || ListenTogetherManager.isConnected()) return

        if (settingsRepository.autoMixEnabled.value && performanceProfile != DevicePerformanceProfile.PENUH) {
            Log.d("MusikPlayer", "autoMix fallback single-player profil=$performanceProfile")
        }

        crossfadeJob = serviceScope.launch {
            while (isActive) {
                delay(200L)
                if (!player.isPlaying) continue
                if (isFadingOut || isFadingIn || isAutoMixBlending) continue

                val duration = player.duration
                val position = player.currentPosition
                if (duration <= 0L || duration == C.TIME_UNSET) continue

                val remaining = duration - position
                val crossfadeMs = crossfadeSec * 1000L

                if (settingsRepository.autoMixEnabled.value &&
                    performanceProfile == DevicePerformanceProfile.PENUH &&
                    player.hasNextMediaItem()
                ) {
                    prepareAutoMixStandby(player, remaining, crossfadeMs)
                    if (isAutoMixBlending) continue
                }

                if (remaining in 1L..crossfadeMs && player.hasNextMediaItem()) {
                    Log.d("MusikPlayer", "crossfade: mulai fade-out sisa=${remaining}ms crossfade=${crossfadeMs}ms")
                    startFadeOut(player, durationMs = remaining)
                    break
                }
            }
        }
    }

    private fun prepareAutoMixStandby(player: ExoPlayer, remainingMs: Long, crossfadeMs: Long) {
        if (remainingMs > 15_000L) return
        val nextIndex = player.currentMediaItemIndex + 1
        if (nextIndex >= player.mediaItemCount) return

        val nextItem = player.getMediaItemAt(nextIndex)
        val nextUri = nextItem.requestMetadata.mediaUri ?: nextItem.localConfiguration?.uri
        val currentUri = player.currentMediaItem?.requestMetadata?.mediaUri
            ?: player.currentMediaItem?.localConfiguration?.uri
        val nextIsOnline = nextUri?.scheme == "ytm"
        val currentIsOnline = currentUri?.scheme == "ytm"

        val eligible = AutoMixTransitionPolicy.canUseOverlap(
            autoMixEnabled = settingsRepository.autoMixEnabled.value,
            profile = performanceProfile,
            currentIsOnline = currentIsOnline,
            nextIsOnline = nextIsOnline,
            listeningTogether = ListenTogetherManager.isConnected(),
            repeatOne = player.repeatMode == androidx.media3.common.Player.REPEAT_MODE_ONE
        )
        if (!eligible) return

        val isAlreadyPreparing = transitionMediaId == nextItem.mediaId

        // Log evaluasi setiap ~1 detik saat sisa <= 15 detik agar tidak banjir.
        if (!isAlreadyPreparing && remainingMs <= 15_000L && remainingMs % 1_000L < 200L) {
            val controller = transitionController
            Log.d(
                "MusikPlayer",
                "AUTOMIX cek: sisa=${remainingMs}ms " +
                    "ready=${controller?.isReady == true} " +
                    "state=${controller?.playbackState} " +
                    "crossfadeMs=${crossfadeMs}"
            )
        }

        // Jika deck untuk lagu ini belum disiapkan, siapkan sekarang.
        if (!isAlreadyPreparing) {
            transitionMediaId = nextItem.mediaId
            val items = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
            transitionController?.prepare(
                items = items,
                startIndex = nextIndex,
                onReady = {
                    Log.d("MusikPlayer", "AUTOMIX standby siap")
                },
                onFailure = {
                    transitionMediaId = null
                    Log.d("MusikPlayer", "AUTOMIX batal: standby tidak siap")
                }
            )
        }

        // Cek mulai blend: berdiri di monitor loop agar dievaluasi ulang
        // setiap putar (setiap 200ms) sampai deck benar-benar READY.
        val controller = transitionController
        if (controller != null &&
            remainingMs <= 8_000L &&
            controller.isReady &&
            !isAutoMixBlending
        ) {
            startAutoMixBlend(player, remainingMs)
        }
    }

    private fun startAutoMixBlend(player: ExoPlayer, remainingMs: Long) {
        val controller = transitionController ?: return
        if (!controller.isReady) return
        if (isFadingOut || isFadingIn || isAutoMixBlending) return

        isAutoMixBlending = true
        isFadingOut = false
        isFadingIn = false
        val blendMs = 6_000L.coerceAtMost(remainingMs.coerceAtLeast(1_000L))
        Log.d("MusikPlayer", "AUTOMIX blend mulai sisa=${remainingMs}ms blend=${blendMs}ms")

        val steps = 24
        val stepMs = (blendMs / steps).coerceAtLeast(10L)
        val startVolume = player.volume
        val transitionIndex = controller.currentMediaItemIndex()

        controller.playFromZero()
        crossfadeJob = serviceScope.launch {
            for (step in 1..steps) {
                if (!isActive || !isAutoMixBlending) return@launch
                val progress = step.toFloat() / steps
                val angle = progress * (Math.PI / 2.0)
                player.volume = (startVolume * kotlin.math.cos(angle).toFloat()).coerceIn(0f, 1f)
                controller.setVolume(kotlin.math.sin(angle).toFloat())
                delay(stepMs)
            }
            if (!isActive || !isAutoMixBlending) return@launch
            completeAutoMixBlend(player, transitionIndex)
        }
    }

    private fun completeAutoMixBlend(player: ExoPlayer, transitionIndex: Int) {
        if (!isAutoMixBlending) return
        isAutoMixBlending = false
        val controller = transitionController ?: return
        Log.d("MusikPlayer", "AUTOMIX blend selesai")

        // Ambil posisi lagu B pada deck transisi agar player utama bisa
        // meneruskan dari titik yang sama, lalu hentikan deck transisi
        // SEGERA (sebelum menunggu READY player utama) supaya lagu B tidak
        // terdengar dua kali.
        val handoffPosition = controller.currentPosition().coerceAtLeast(0L)
        controller.setVolume(0f)
        controller.pause()
        controller.stop()
        transitionMediaId = null
        Log.d(
            "MusikPlayer",
            "AUTOMIX selesai: transition dihentikan state=${controller.playbackState} handoffPos=${handoffPosition}ms"
        )

        player.volume = 0f
        serviceScope.launch {
            try {
                if (transitionIndex in 0 until player.mediaItemCount) {
                    player.seekTo(transitionIndex, handoffPosition)
                }
                player.prepare()
                for (i in 0 until 100) {
                    if (!isActive) return@launch
                    if (player.playbackState == androidx.media3.common.Player.STATE_READY) break
                    delay(50)
                }
                if (!isActive) return@launch
                player.volume = 1f
                player.play()
                Log.d("MusikPlayer", "AUTOMIX selesai: player utama lanjut posisi=${player.currentPosition}ms")
            } catch (e: Exception) {
                player.volume = 1f
                player.play()
                Log.d("MusikPlayer", "AUTOMIX selesai: player utama lanjut (fallback) posisi=${player.currentPosition}ms")
            }
        }
    }

    private fun cancelAutoMixBlend(player: ExoPlayer, reason: String) {
        if (!isAutoMixBlending) {
            transitionController?.let {
                if (it.lastPrepareError != null) {
                    Log.d("MusikPlayer", "AUTOMIX batal: $reason")
                    transitionMediaId = null
                    it.cancel()
                }
            }
            return
        }
        isAutoMixBlending = false
        isFadingOut = false
        isFadingIn = false
        crossfadeJob?.cancel()
        val controller = transitionController
        controller?.setVolume(0f)
        controller?.stop()
        player.volume = 1f
        Log.d("MusikPlayer", "AUTOMIX batal: $reason")
    }

    /**
     * Hentikan deck transisi secara diam-dam jika masih aktif, tanpa mengubah
     * player utama. Dipakai saat player utama dijeda/dihentikan agar tidak ada
     * audio dobel dari deck kedua.
     */
    private fun quietStopTransition() {
        val controller = transitionController ?: return
        if (controller.playbackState == androidx.media3.common.Player.STATE_IDLE) return
        isAutoMixBlending = false
        isFadingOut = false
        isFadingIn = false
        crossfadeJob?.cancel()
        controller.setVolume(0f)
        controller.pause()
        controller.stop()
        transitionMediaId = null
        Log.d("MusikPlayer", "AUTOMIX: transition dihentikan bersama player utama")
    }

    /**
     * Fade out volume player dari nilai saat ini ke 0 selama [durationMs] ms,
     * lalu pindah ke lagu berikutnya.
     */
    private fun startFadeOut(player: ExoPlayer, durationMs: Long) {
        isFadingOut = true
        serviceScope.launch {
            val steps = 20
            val stepMs = (durationMs / steps).coerceAtLeast(10L)
            val startVol = player.volume
            for (i in 1..steps) {
                if (!isActive || !isFadingOut) break
                // Equal-power curve: menjaga energi terasa lebih konstan daripada fade linear.
                val progress = i.toFloat() / steps
                player.volume = (startVol * kotlin.math.cos(progress * (Math.PI / 2.0)).toFloat())
                    .coerceIn(0f, 1f)
                delay(stepMs)
            }
            if (isFadingOut) {
                player.volume = 0f
                // Pindah ke lagu berikutnya; onMediaItemTransition akan memanggil startFadeIn
                if (player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.play()
                } else {
                    isFadingOut = false
                    player.volume = 1f
                }
            }
        }
    }

    /**
     * Fade in volume player dari 0 ke 1 selama [durationMs] ms.
     * Default durasi sama dengan crossfadeSeconds.
     */
    private fun startFadeIn(player: ExoPlayer, durationMs: Long = settingsRepository.crossfadeSeconds.value * 1000L) {
        isFadingIn = true
        player.volume = 0f
        serviceScope.launch {
            val steps = 20
            val stepMs = (durationMs / steps).coerceAtLeast(10L)
            for (i in 1..steps) {
                if (!isActive || !isFadingIn) break
                // Kurva equal-power pasangan untuk masuknya lagu berikutnya.
                val progress = i.toFloat() / steps
                player.volume = kotlin.math.sin(progress * (Math.PI / 2.0)).toFloat()
                    .coerceIn(0f, 1f)
                delay(stepMs)
            }
            player.volume = 1f
            isFadingIn = false
            // Mulai monitor crossfade untuk lagu yang baru saja mulai
            startCrossfadeMonitor(player)
        }
    }
}