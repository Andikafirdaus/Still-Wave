package com.example.still_wave_music_player.playback

import android.app.ActivityManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.SystemClock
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
import com.example.still_wave_music_player.data.repository.AutoMixMode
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

    companion object {
        // Durasi tetap untuk cadangan (fade lama) ketika Auto Mix aktif tetapi
        // blend tidak diizinkan / gagal, atau mode Sederhana. Tidak lagi membaca
        // pengaturan crossfade pengguna.
        const val FALLBACK_FADE_MS: Long = 3_000L
        private const val BEAT_ALIGN_ENABLED: Boolean = true
        private const val BEAT_ALIGN_LATENCY_COMP_MS: Long = 360L
        private const val BASS_SWAP_ENABLED: Boolean = true
        private const val SPEED_EXPERIMENT_ENABLED: Boolean = false
        private const val SPEED_EXPERIMENT_VALUE: Float = 1.05f
        private const val BEAT_LOOP_ENABLED: Boolean = true
    }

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
    // Bass swap EQ aktif hanya selama blend dua pemutar.
    private var bassSwap: Pair<AutoMixBassSwap.Deck, AutoMixBassSwap.Deck>? = null

    // Peran pemutar. Listener menempel pada sessionListener (satu objek), tetapi
    // semua handler membaca activePlayer sehingga setelah tukar peran perilaku
    // tetap benar. playerPrimer menyimpan instance pertama untuk pembersihan.
    @Volatile
    private var activePlayer: ExoPlayer? = null
    private var playerPrimer: ExoPlayer? = null
    private lateinit var sessionListener: Player.Listener
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var performanceProfile: DevicePerformanceProfile
    // Mengingat kondisi dasar untuk blend dua pemutar (bukan low-RAM & RAM >= 3 GB).
    private var basicBlendOk = false
    // Untuk mencetak log mode Auto Mix sekali per lagu.
    private var autoMixLogMediaId: String? = null
    // Lagu yang fade lamanya sudah dilewati karena blend diizinkan (sekali per lagu).
    private var legacyFadeSkippedMediaId: String? = null
    private var diagnosticStandbyMediaId: String? = null
    private var diagnosticStandbyReason: String? = null
    private var diagnosticBlendMediaId: String? = null
    private var diagnosticBlendReason: String? = null

    private fun logStandbyDiagnostic(mediaId: String?, reason: String) {
        val type = reason.substringBefore(" ").substringBefore("=")
        if (mediaId != null && (diagnosticStandbyMediaId != mediaId || diagnosticStandbyReason != type)) {
            diagnosticStandbyMediaId = mediaId
            diagnosticStandbyReason = type
            Log.d("MusikPlayer", "AUTOMIX standby tidak disiapkan alasan=$reason")
        }
    }

    private fun logQueueMetadata(player: ExoPlayer, source: String) {
        val start = player.currentMediaItemIndex
        val indices = (start..(start + 2)).filter { it in 0 until player.mediaItemCount }
        indices.forEach { index ->
            val item = player.getMediaItemAt(index)
            val meta = item.mediaMetadata
            Log.d(
                "MusikPlayer",
                "META: sumber=$source id=${item.mediaId} " +
                    "title=${if (meta.title.isNullOrBlank()) "kosong" else "ada"} " +
                    "artist=${if (meta.artist.isNullOrBlank()) "kosong" else "ada"} " +
                    "artwork=${if (meta.artworkUri == null) "kosong" else "ada"}"
            )
        }
    }

    private fun logBlendDiagnostic(mediaId: String?, reason: String) {
        val type = when {
            reason.startsWith("sisa=") -> "belum masuk ambang"
            reason.startsWith("standby belum READY") -> "standby belum READY"
            else -> reason.substringBefore(" ").substringBefore("=")
        }
        if (mediaId != null && (diagnosticBlendMediaId != mediaId || diagnosticBlendReason != type)) {
            diagnosticBlendMediaId = mediaId
            diagnosticBlendReason = type
            Log.d("MusikPlayer", "AUTOMIX blend tidak mulai alasan=$reason")
        }
    }

    /**
     * Bedakan pause pengguna dari buffering / perubahan status internal.
     * Mengembalikan true HANYA bila pengguna benar-benar menghentikan pemutaran.
     */
    private fun isUserPause(player: ExoPlayer): Boolean {
        // Buffering: isPlaying=false tetapi playWhenReady masih true.
        if (player.playbackState == Player.STATE_BUFFERING) return false
        // playWhenReady masih true → bukan pause pengguna.
        if (player.playWhenReady) return false
        // Ended / Idle: bukan pause pengguna.
        if (player.playbackState == Player.STATE_ENDED) return false
        if (player.playbackState == Player.STATE_IDLE) return false
        return true
    }

    private var mainEqProbeDone = false
    private var standbyEqProbeDone = false
    private var firstHandoffEqProbeDone = false
    private var lastMainEqSession: Int? = null
    private var lastStandbyEqSession: Int? = null

    // LOGSAVER: state stall watchdog untuk diagnosa posisi diam sementara isPlaying true.
    private var stallWatchdogMediaId: String? = null
    private var stallWatchdogPositionMs: Long = -1L
    private var stallWatchdogNoChangeElapsedMs: Long = 0L
    private var stallWatchdogRecoveryAttempts: Int = 0
    private var stallWatchdogRecoveryStage: Int = 0
    private var stallWatchdogRecoveryPositionMs: Long = -1L
    private var stallWatchdogRecoveryDeadlineMs: Long = 0L
    // LOGSAVER: jendela waktu (ms) sejak seek terakhir yang diabaikan watchdog.
    private var stallWatchdogSeekUntilMs: Long = 0L
    // LOGSAVER: flag tandai seek berasal dari watchdog itu sendiri, jangan buka jendela abaikan.
    private var stallWatchdogSelfSeek: Boolean = false
    private var stallWatchdogLastBlendEndElapsedMs: Long = 0L
    // Fase blend: SEBELUM_HANDOFF / SESUDAH_HANDOFF, plus referensi pemutar lama
    // yang harus dihentikan bila blend diakhiri lebih awal setelah tukar peran.
    private enum class BlendPhase { SEBELUM_HANDOFF, SESUDAH_HANDOFF }
    private var blendPhase = BlendPhase.SEBELUM_HANDOFF
    private var blendOldActive: ExoPlayer? = null

    override fun onCreate() {
        settingsRepository = SettingsRepository.getInstance(this)
        performanceProfile = DevicePerformance.detect(this)
        basicBlendOk = DevicePerformance.basicBlendRequirementsMet(this)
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

        activePlayer = player
        playerPrimer = player
        // LOGSAVER: mulai penangkap logcat (hanya bila LOG_SAVER_ENABLED)
        DebugLogBuffer.start()
        sessionListener = createSessionListener()
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (!mainEqProbeDone && playbackState == Player.STATE_READY) {
                    mainEqProbeDone = true
                    lastMainEqSession = AutoMixEqualizerProbe.probe(player, "utama")
                }
            }
        })
        player.addListener(sessionListener)
        // LOGSAVER: pasang AnalyticsListener diagnostik ke player aktif (label "A")
        AudioEventLogger.attach(player, "A")
        setDiagnosticPlayerRef(player)

        transitionController = TransitionPlayerController(
            playerFactory = {
                ExoPlayer.Builder(this)
                    .setMediaSourceFactory(mediaSourceFactory)
                    .setAudioAttributes(audioAttributes, false)
                    .setHandleAudioBecomingNoisy(true)
                    .setWakeMode(C.WAKE_MODE_LOCAL)
                    .build()
                    .also {
                        it.skipSilenceEnabled = false
                        // LOGSAVER: pasang AnalyticsListener diagnostik ke deck (label "B")
                        AudioEventLogger.attach(it, "B")
                    }
            },
            scope = serviceScope
        )

        // Skip silence dimatikan agar tidak mengganggu transisi Auto Mix.
        player.skipSilenceEnabled = false
        Log.d("MusikPlayer", "autoMix=${settingsRepository.autoMixEnabled.value} skipSilence=false")

        ListenTogetherManager.attachPlayer(this) { activePlayer }

        // TAMBAHAN BARU: Hubungkan player ke SleepTimerManager lewat penunjuk
        // dinamis agar timer selalu mengikuti activePlayer setelah tukar peran.
        SleepTimerManager.attachPlayer { activePlayer }
        SleepTimerManager.setOnBlockingModeStarted {
            if (blendPhase == BlendPhase.SESUDAH_HANDOFF) {
                finishBlendEarly("sleep timer sampai lagu selesai")
            }
            activePlayer?.setPauseAtEndOfMediaItems(true)
        }

        // 4. Pasang listener penanganan error dan retry kedaluwarsa pada ExoPlayer
        // Listener adalah satu objek stabil (sessionListener) yang menempel pada
        // player primer. Semua handler membaca activePlayer, jadi setelah tukar
        // peran (MediaSession.setPlayer) perilaku tetap mengikuti pemutar yang aktif.
        player.addListener(sessionListener)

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

    /**
     * Satu objek listener stabil untuk kedua pemutar. Handler selalu membaca
     * [activePlayer] agar perilaku tetap benar setelah peran bertukar.
     */
    /**
     * Listener diagnostik yang menyimpan referensi player terakhir.
     * Dipakai untuk log "dari=old/deck" di onIsPlayingChanged/onPlayWhenReadyChanged.
     */
    private open class DiagnosticSessionListener : Player.Listener {
        @Volatile
        var diagnosticPlayerRef: ExoPlayer? = null
    }

    private fun createSessionListener(): Player.Listener {
        val listener = object : DiagnosticSessionListener() {
        // LOGSAVER: handle seek events; ignore watchdog's own seek, start ignore window for user seeks.
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK && DebugLogBuffer.LOG_SAVER_ENABLED) {
                if (stallWatchdogSelfSeek) {
                    // LOGSAVER: seek ini dari watchdog sendiri, jangan buka jendela abaikan.
                    stallWatchdogSelfSeek = false
                } else {
                    // LOGSAVER: seek user, buka jendela abaikan 1500 ms.
                    stallWatchdogSeekUntilMs = SystemClock.elapsedRealtime() + 1_500L
                }
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            Log.d("MusikPlayer", "transisi ke videoId=${mediaItem?.mediaId} alasan=$reason")
            activePlayer?.let { logQueueMetadata(it, "itemTransition") }
            val mediaId = mediaItem?.mediaId
            if (mediaId != null && mediaId != lastRetriedVideoId) {
                lastRetriedVideoId = null
                retryCountForCurrentVideo = 0
            }

            // SPIKE-A: batalkan spike HANYA untuk lagu yang sudah tidak relevan.
            // BUGFIX FIX12: pakai nextMediaItemIndex (bukan currentMediaItemIndex + 1)
            // agar akurat saat antrean berubah.
            val p = activePlayer
            val expectedNextId = p?.let { pl ->
                val nextIdx = pl.nextMediaItemIndex
                if (nextIdx in 0 until pl.mediaItemCount) pl.getMediaItemAt(nextIdx).mediaId else null
            }
            if (expectedNextId != null) {
                AutoMixAnalysisSpike.cancelSuperseded(
                    supersededId = expectedNextId,
                    expectedNextId = expectedNextId,
                    currentTrackId = mediaId,
                    reason = "antrean berubah"
                )
            }

            // TAHAP-1B-FIX1: buang pendingRequest yang videoId-nya sudah basi.
            AutoMixAnalysisSpike.clearStalePending(
                currentTrackId = mediaId,
                nextTrackId = expectedNextId
            )

            // Saat blend Auto Mix aktif, transisi AUTO internal diabaikan agar
            // tidak membatalkan proses tukar peran. Seek/skip manual tetap membatalkan
            // dengan reset bersih (aturan 4).
            val manual = reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                    reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            if (manual) {
                cancelAutoMixBlendClean(
                    "pengguna ${if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) "seek" else "skip"}"
                )
            }

            val player = activePlayer ?: return
            // LOGSAVER: reset watchdog setiap pergantian lagu agar batas percobaan per lagu.
            resetStallWatchdog(mediaId)
            if (isFadingOut) {
                isFadingOut = false
                startFadeIn(player)
            } else {
                if (!isFadingIn) player.volume = 1f
            }

            scheduleNextTrackPrefetch(player)
            startCrossfadeMonitor(player)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val player = activePlayer ?: return
            // DIAGNOSTIK: log siapa yang memicu callback isPlaying=false.
            if (!isPlaying) {
                val ref = diagnosticPlayerRef
                val caller = when {
                    ref == null -> "?"
                    ref === blendOldActive -> "old"
                    ref === activePlayer -> "deck"
                    else -> "other"
                }
                val pause = isUserPause(player)
                val keputusan = when {
                    pause -> "pause=pengguna"
                    player.playbackState == Player.STATE_BUFFERING -> "diabaikan=BUFFERING"
                    player.playWhenReady -> "diabaikan=playWhenReady=true"
                    player.playbackState == Player.STATE_ENDED -> "diabaikan=ENDED"
                    player.playbackState == Player.STATE_IDLE -> "diabaikan=IDLE"
                    else -> "diabaikan=internal"
                }
                Log.d(
                    "MusikPlayer",
                    "AUTOMIX cb isPlaying=false dari=$caller id=${ref?.currentMediaItem?.mediaId} " +
                        "state=${ref?.playbackState} pwr=${ref?.playWhenReady} " +
                        "blending=$isAutoMixBlending phase=$blendPhase $keputusan"
                )
            }
            if (isPlaying) {
                scheduleNextTrackPrefetch(player)
                startCrossfadeMonitor(player)
            } else {
                // Hanya perlakukan sebagai pause pengguna bila benar-benar pengguna
                // yang menghentikan pemutaran. Buffering / perubahan internal diabaikan.
                // Saat blend SESUDAH_HANDOFF, jangan tutup blend karena perubahan status
                // player lama (oldActive) yang sudah tidak aktif.
                if (!isUserPause(player) || (isAutoMixBlending && blendPhase == BlendPhase.SESUDAH_HANDOFF)) return
                crossfadeJob?.cancel()
                quietStopTransition()
                AutoMixAnalysisSpike.cancel("pause")
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady) {
                // DIAGNOSTIK: log siapa yang memicu callback playWhenReady=false.
                val ref = diagnosticPlayerRef
                val caller = when {
                    ref == null -> "?"
                    ref === blendOldActive -> "old"
                    ref === activePlayer -> "deck"
                    else -> "other"
                }
                val userRequest = reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
                val keputusan = if (userRequest) "pause=pengguna" else "diabaikan=internal(reason=$reason)"
                Log.d(
                    "MusikPlayer",
                    "AUTOMIX cb pwr=false dari=$caller id=${ref?.currentMediaItem?.mediaId} " +
                        "reason=$reason state=${ref?.playbackState} " +
                        "blending=$isAutoMixBlending phase=$blendPhase $keputusan"
                )
                // Hanya perlakukan sebagai pause pengguna bila reason == USER_REQUEST.
                if (!userRequest) return
                crossfadeJob?.cancel()
                quietStopTransition()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val player = activePlayer ?: return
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
            Log.e("MusikPlayer", "onPlayerError: cause=$causeClassName errorCodeName=$errorCodeName$httpInfo")

            // Jika error 403/410: coba ulang dengan jeda backoff
            if (isYtm && isHttpExpireOrForbidden && videoId.isNotBlank() && retryCountForCurrentVideo < 3) {
                retryCountForCurrentVideo++
                Log.w("MusikPlayer", "Stream YouTube kedaluwarsa/ditolak (HTTP $httpCode) untuk videoId=$videoId. Backoff 2 detik sebelum retry ke-$retryCountForCurrentVideo...")

                YouTubeStreamResolver.invalidate(videoId, failedClient = lastResolvedClient)
                val lastPosition = player.currentPosition.coerceAtLeast(0L)

                CoroutineScope(Dispatchers.Main).launch {
                    delay(2000)
                    Log.d("MusikPlayer", "Melanjutkan retry untuk videoId=$videoId")
                    player.prepare()
                    player.seekTo(lastPosition)
                    player.play()
                }
                return
            }

            isFadingOut = false
            isFadingIn = false
            crossfadeJob?.cancel()
            transitionController?.player?.let { resetBassSwapSpeed(it, "onPlayerError") }
            cancelAutoMixBlendClean("error playback")
            player.volume = 1f

            Log.e("MusikPlayer", "Pemutaran gagal untuk videoId=$videoId: cause=$causeClassName errorCodeName=$errorCodeName$httpInfo")
            lastRetriedVideoId = null
            if (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.play()
            } else {
                player.stop()
                }
        }
        }
        return listener
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    /**
     * DIAGNOSTIK: set referensi player yang membawa sessionListener.
     */
    private fun setDiagnosticPlayerRef(player: ExoPlayer?) {
        (sessionListener as? DiagnosticSessionListener)?.diagnosticPlayerRef = player
    }



    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        val player = mediaSession?.player
        if (player == null || !player.isPlaying || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        // LOGSAVER: hentikan penangkap logcat sebelum service dilepas
        DebugLogBuffer.stop()
        prefetchJob?.cancel()
        crossfadeJob?.cancel()
        transitionController?.player?.let { resetBassSwapSpeed(it, "onDestroy") }
        playerPrimer?.let { resetBassSwapSpeed(it, "onDestroy") }
        transitionController?.cancel()
        transitionController = null
        transitionMediaId = null

        // TAMBAHAN BARU: Putuskan koneksi timer saat service mati
        SleepTimerManager.detachPlayer()

        ListenTogetherManager.detachPlayer()
        // Release kedua pemutar: deck transisi (jika masih ada) dan player primer,
        // terlepas dari peran mana yang saat ini aktif.
        activePlayer?.release()
        playerPrimer?.let { if (it !== activePlayer) it.release() }
        activePlayer = null
        playerPrimer = null
        mediaSession?.release()
        mediaSession = null
        AutoMixAnalysisSpike.cancel("destroy")
        super.onDestroy()
    }

    // ── Fase 5: Prefetch ──────────────────────────────────────────────────────

    /**
     * Jadwalkan prefetch URL audio lagu berikutnya (jika ada) agar cache hangat
     * sebelum ExoPlayer membutuhkannya. Dipanggil saat lagu transisi atau mulai bermain.
     */
    private fun scheduleNextTrackPrefetch(
        player: ExoPlayer,
        spikeCaller: String = "scheduleNextTrackPrefetch"
    ) {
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

        // TAHAP-1B: analisis lagu yang SEDANG diputar bila belum berprofil.
        // Syarat: profil tidak ada di memori, cache tidak ada, sisa > 90 detik,
        // profil PENUH, Auto Mix aktif, bukan Listening Together.
        // Urutan: lagu saat ini DULU, baru lagu berikutnya.
        // Jika ada job aktif, request masuk antrean (tidak membatalkan job lama).
        if (settingsRepository.autoMixEnabled.value && !ListenTogetherManager.isConnected()) {
            val currentVideoId = player.currentMediaItem?.mediaId?.let { id ->
                val uri = player.currentMediaItem?.requestMetadata?.mediaUri
                    ?: player.currentMediaItem?.localConfiguration?.uri
                if (uri?.scheme == "ytm") {
                    uri.host?.takeIf { it.isNotBlank() }
                        ?: uri.path?.trimStart('/')?.takeIf { it.isNotBlank() }
                } else null
            }
            if (currentVideoId != null) {
                val currentHasProfile = AutoMixAnalysisSpike.getProfileSummary(currentVideoId) != null
                val currentRemainingMs: Long = player.duration.let { d ->
                    if (d <= 0L || d == C.TIME_UNSET) 0L else d - player.currentPosition
                }
                val decision = AutoMixAnalysisSpike.shouldAnalyzeCurrentTrack(
                    punyaProfil = currentHasProfile,
                    cacheAda = false,
                    sisaLaguMs = currentRemainingMs,
                    profilPerangkat = performanceProfile.name,
                    autoMixAktif = settingsRepository.autoMixEnabled.value,
                    listeningTogetherAktif = ListenTogetherManager.isConnected()
                )
                if (decision.perluAnalisis) {
                    val remainingSecondsProvider: () -> Double = {
                        val p = activePlayer
                        if (p == null) 0.0
                        else {
                            val dur = p.duration
                            if (dur <= 0L || dur == C.TIME_UNSET) 0.0
                            else ((dur - p.currentPosition).coerceAtLeast(0L) / 1000.0)
                        }
                    }
                    AutoMixAnalysisSpike.start(
                        this,
                        currentVideoId,
                        performanceProfile,
                        remainingSecondsProvider,
                        caller = "laguSaatIni",
                        priority = AutoMixAnalysisSpike.SpikePriority.SAAT_INI
                    )
                }
            }
        }

        // SPIKE-A: ukur kelayakan unduh+decode hanya untuk lagu berikutnya saja
        // (online, Auto Mix aktif, bukan Listening Together). Hanya PENUH yang jalan.
        if (settingsRepository.autoMixEnabled.value && !ListenTogetherManager.isConnected()) {
            val nextVideoId = videoIds.firstOrNull()
            if (nextVideoId != null) {
                // Snapshot sisa lagu diambil aman lewat player aktif (main-thread di pemicu),
                // bukan akses ExoPlayer langsung dari thread IO.
                val remainingSecondsProvider: () -> Double = {
                    val p = activePlayer
                    if (p == null) 0.0
                    else {
                        val dur = p.duration
                        if (dur <= 0L || dur == C.TIME_UNSET) 0.0
                        else ((dur - p.currentPosition).coerceAtLeast(0L) / 1000.0)
                    }
                }
                AutoMixAnalysisSpike.start(
                    this,
                    nextVideoId,
                    performanceProfile,
                    remainingSecondsProvider,
                    caller = spikeCaller
                )
            }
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
     * Monitor posisi pemutaran untuk transisi antar lagu.
     * - Auto Mix mati  -> tanpa fade, lagu berpindah langsung.
     * - Auto Mix aktif + blend diizinkan -> blend dua pemutar (durasi adaptif).
     * - Auto Mix aktif + blend tidak diizinkan / gagal / mode Sederhana
     *   -> cadangan fade lama dengan durasi tetap [FALLBACK_FADE_MS].
     * Polling setiap 200ms agar responsif tanpa berlebihan mengonsumsi CPU.
     */
    private fun startCrossfadeMonitor(player: ExoPlayer) {
        crossfadeJob?.cancel()
        val monitorRole = if (player === activePlayer) "utama" else "standby"
        Log.d(
            "MusikPlayer",
            "AUTOMIX monitor pasang index=${player.currentMediaItemIndex} player=$monitorRole"
        )
        player.skipSilenceEnabled = false

        // SPIKE-A: jika Auto Mix dimatikan, batalkan spike yang berjalan.
        if (!settingsRepository.autoMixEnabled.value) {
            AutoMixAnalysisSpike.cancel("auto mix mati")
        }

        // Pengaturan "Crossfade antar lagu" tidak dipakai lagi; Auto Mix mengatur
        // durasi sendiri dan cadangan memakai konstanta FALLBACK_FADE_MS.
        if (!settingsRepository.autoMixEnabled.value) {
            Log.d("MusikPlayer", "AUTOMIX monitor berhenti alasan=auto mix mati")
            return
        }
        if (SleepTimerManager.shouldBlockAutoMix()) {
            Log.d("MusikPlayer", "AUTOMIX monitor berhenti alasan=sleep timer")
            Log.d("MusikPlayer", "AUTOMIX dilewati: sleep timer mode sampai-lagu-selesai")
            player.setPauseAtEndOfMediaItems(true)
            return
        }
        if (ListenTogetherManager.isConnected()) {
            Log.d("MusikPlayer", "AUTOMIX monitor berhenti alasan=listening together")
            return
        }

        // Log sekali per lagu tentang mode Auto Mix dan apakah blend diizinkan.
        logAutoMixModeOnce(player)

        crossfadeJob = serviceScope.launch {
            while (isActive) {
                delay(200L)
                if (!player.isPlaying) continue
                if (isFadingOut || isFadingIn || isAutoMixBlending) continue

                // LOGSAVER: pemantau macet (stall watchdog) untuk pemutar aktif.
                checkStallWatchdog(player)

                val duration = player.duration
                val position = player.currentPosition
                if (duration <= 0L || duration == C.TIME_UNSET) continue

                val remaining = duration - position
                AutoMixAnalysisSpike.onPlaybackTick(
                    player.currentMediaItem?.mediaId.orEmpty(),
                    position
                )
                val nextExists = player.hasNextMediaItem()

                // Jalur blend Auto Mix: bila diizinkan, fade lama TIDAK boleh
                // mendahului — biarkan prepareAutoMixStandby yang memutuskan mulai.
                if (autoMixBlendAllowed() && nextExists) {
                    val mediaId = player.currentMediaItem?.mediaId
                    if (mediaId != legacyFadeSkippedMediaId) {
                        legacyFadeSkippedMediaId = mediaId
                        Log.d("MusikPlayer", "AUTOMIX fade lama dilewati: blend diizinkan")
                    }
                    prepareAutoMixStandby(player, remaining, FALLBACK_FADE_MS)
                    if (isAutoMixBlending) continue

                    // Cadangan: bila jendela mulai blend sudah lewat tapi pemutar
                    // kedua belum STATE_READY (gagal / belum siap), pakai fade
                    // lama dengan durasi tetap FALLBACK_FADE_MS.
                    val controller = transitionController
                    val deck = controller?.player
                    if (controller != null &&
                        !controller.isReady &&
                        remaining <= (deck?.let { computeAutoMixBlend(player, it).durationMs } ?: FALLBACK_FADE_MS)
                    ) {
                        Log.d("MusikPlayer", "AUTOMIX fallback ke fade lama: pemutar kedua tidak siap")
                        Log.d(
                            "MusikPlayer",
                            "crossfade: mulai fade-out sisa=${remaining}ms cadangan=${FALLBACK_FADE_MS}ms"
                        )
                        startFadeOut(player, durationMs = remaining.coerceAtMost(FALLBACK_FADE_MS))
                        break
                    }
                }

                // Cadangan: fade lama hanya bila blend TIDAK diizinkan untuk lagu ini
                // (mis. mode Sederhana, atau Otomatis pada perangkat tak memenuhi syarat).
                val legacyPath = !autoMixBlendAllowed()
                if (legacyPath && remaining in 1L..FALLBACK_FADE_MS && nextExists) {
                    Log.d("MusikPlayer", "AUTOMIX fallback ke fade lama: blend tidak diizinkan")
                    Log.d("MusikPlayer", "crossfade: mulai fade-out sisa=${remaining}ms cadangan=${FALLBACK_FADE_MS}ms")
                    startFadeOut(player, durationMs = remaining.coerceAtMost(FALLBACK_FADE_MS))
                    break
                }
            }
        }
    }

    /** Apakah blend dua pemutar boleh dipakai berdasarkan mode Auto Mix saat ini. */
    private fun autoMixBlendAllowed(): Boolean {
        return AutoMixTransitionPolicy.blendAllowed(
            autoMixEnabled = settingsRepository.autoMixEnabled.value,
            mode = settingsRepository.autoMixMode.value,
            basicRequirementsMet = basicBlendOk
        )
    }

    /** Cetak log "AUTOMIX mode=... blendDiizinkan=... alasan=..." sekali per lagu. */
    private fun logAutoMixModeOnce(player: ExoPlayer) {
        val mediaId = player.currentMediaItem?.mediaId
        if (mediaId == autoMixLogMediaId) return
        autoMixLogMediaId = mediaId

        val autoMixOn = settingsRepository.autoMixEnabled.value
        val mode = settingsRepository.autoMixMode.value
        val modeLabel = when (mode) {
            AutoMixMode.OTOMATIS -> "Otomatis"
            AutoMixMode.SELALU_BLEND -> "Selalu"
            AutoMixMode.SEDERHANA -> "Sederhana"
        }
        val blendDiizinkan = autoMixBlendAllowed()
        val alasan = when {
            !autoMixOn -> "auto mix nonaktif"
            mode == AutoMixMode.SEDERHANA -> "mode sederhana"
            mode == AutoMixMode.SELALU_BLEND -> "paksa blend"
            basicBlendOk -> "perangkat memenuhi syarat"
            else -> "perangkat tidak memenuhi syarat"
        }
        Log.d("MusikPlayer", "AUTOMIX mode=$modeLabel blendDiizinkan=$blendDiizinkan alasan=$alasan")
    }

    private fun prepareAutoMixStandby(player: ExoPlayer, remainingMs: Long, crossfadeMs: Long) {
        val currentMediaId = player.currentMediaItem?.mediaId

        // TAHAP-1: ambil ringkasan profil dari memori (tanpa baca file)
        val summary = AutoMixAnalysisSpike.getProfileSummary(currentMediaId ?: "")
        val punyaProfil = summary != null

        // Hitung timing berdasarkan ujung efektif
        val timing = AutoMixAnalysisSpike.computeBlendTiming(
            durasiMs = player.duration,
            senyapAkhirMs = summary?.trailingSilenceMs ?: 0L,
            posisiMs = player.currentPosition,
            durasiBlendMs = crossfadeMs,
            punyaProfil = punyaProfil,
            durasiProfilMs = summary?.durationMs ?: 0L
        )

        val sisaEfektifMs = timing.sisaEfektifMs

        // Ambang standby: 25 detik hanya bila pakai profil, 15 detik bila aturan lama
        // (lagu tanpa profil harus persis seperti sebelumnya).
        val standbyThresholdMs = if (timing.pakaiProfil) 25_000L else 15_000L
        if (sisaEfektifMs > standbyThresholdMs) {
            logStandbyDiagnostic(
                currentMediaId,
                "sisa efektif masih >${standbyThresholdMs}ms " +
                    "(sisa=$remainingMs ujungEfektif=${timing.ujungEfektifMs} " +
                    "senyap=${summary?.trailingSilenceMs} sumber=${timing.sumber})"
            )
            return
        }
        
        val nextIndex = player.currentMediaItemIndex + 1
        if (nextIndex >= player.mediaItemCount) {
            logStandbyDiagnostic(currentMediaId, "tidak ada item berikutnya index=$nextIndex count=${player.mediaItemCount}")
            return
        }

        val nextItem = player.getMediaItemAt(nextIndex)
        val nextUri = nextItem.requestMetadata.mediaUri ?: nextItem.localConfiguration?.uri
        val currentUri = player.currentMediaItem?.requestMetadata?.mediaUri
            ?: player.currentMediaItem?.localConfiguration?.uri
        val nextIsOnline = nextUri?.scheme == "ytm"
        val currentIsOnline = currentUri?.scheme == "ytm"

        val eligible = AutoMixTransitionPolicy.canUseOverlap(
            autoMixEnabled = settingsRepository.autoMixEnabled.value,
            mode = settingsRepository.autoMixMode.value,
            basicRequirementsMet = basicBlendOk,
            currentIsOnline = currentIsOnline,
            nextIsOnline = nextIsOnline,
            listeningTogether = ListenTogetherManager.isConnected(),
            repeatOne = player.repeatMode == androidx.media3.common.Player.REPEAT_MODE_ONE
        )
        if (!eligible) {
            logStandbyDiagnostic(
                currentMediaId,
                "syarat tidak terpenuhi online=$currentIsOnline/$nextIsOnline mode=${settingsRepository.autoMixMode.value} basic=$basicBlendOk repeatOne=${player.repeatMode == androidx.media3.common.Player.REPEAT_MODE_ONE}"
            )
            return
        }

        val isAlreadyPreparing = transitionMediaId == nextItem.mediaId
        if (isAlreadyPreparing) {
            logStandbyDiagnostic(currentMediaId, "sudah disiapkan mediaId=${nextItem.mediaId}")
        }

        // Log evaluasi setiap ~1 detik saat sisa efektif <= ambang standby agar tidak banjir.
        if (!isAlreadyPreparing && sisaEfektifMs <= standbyThresholdMs && remainingMs % 1_000L < 200L) {
            val controller = transitionController
            Log.d(
                "MusikPlayer",
                "AUTOMIX cek: sisa=${remainingMs}ms sisaEfektif=${sisaEfektifMs}ms " +
                    "ready=${controller?.isReady == true} " +
                    "state=${controller?.playbackState} " +
                    "crossfadeMs=${crossfadeMs} sumber=${timing.sumber}"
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
                    if (!standbyEqProbeDone) {
                        standbyEqProbeDone = true
                        lastStandbyEqSession = transitionController?.player?.let {
                            AutoMixEqualizerProbe.probe(it, "standby")
                        }
                    }
                },
                onFailure = {
                    transitionMediaId = null
                    val err = transitionController?.lastPrepareError
                    val alasan = if (err == null) "standby tidak siap" else "standby gagal (${err.errorCodeName})"
                    Log.d("MusikPlayer", "AUTOMIX batal: $alasan")
                }
            )
        }

        // Cek mulai blend: berdiri di monitor loop agar dievaluasi ulang
        // setiap putar (setiap 200 ms) sampai deck benar-benar READY.
        // Mulai saat sisa efektif (bila pakai profil) atau sisa file (aturan lama)
        // <= durasi blend + 1 detik.
        val controller = transitionController
        if (controller == null) {
            logBlendDiagnostic(currentMediaId, "transition controller null")
        } else if (isAutoMixBlending) {
            logBlendDiagnostic(currentMediaId, "blend masih berjalan")
        } else if (!controller.isReady) {
            logBlendDiagnostic(currentMediaId, "standby belum READY state=${controller.playbackState}")
        } else {
            val deck = controller.player
            if (deck != null) {
                val startThresholdMs = computeAutoMixBlend(player, deck).durationMs + 1_000L
                // Waktu mulai blend memakai sisa efektif bila profil dipakai.
                val sisaUntukBlend = if (timing.pakaiProfil) timing.sisaEfektifMs else remainingMs
                if (sisaUntukBlend <= startThresholdMs) {
                    startAutoMixBlend(
                        player,
                        remainingMs,
                        effectiveRemainingMs = timing.sisaEfektifMs,
                        trailingSilenceMs = summary?.trailingSilenceMs ?: 0L,
                        timingSumber = timing.sumber
                    )
                } else {
                    logBlendDiagnostic(
                        currentMediaId,
                        "sisa=${remainingMs}ms efektif=${timing.sisaEfektifMs}ms " +
                            "belum masuk ambang=${startThresholdMs}ms sumber=${timing.sumber}"
                    )
                }
            } else {
                logBlendDiagnostic(currentMediaId, "deck standby null")
            }
        }
    }

    private fun startAutoMixBlend(
        player: ExoPlayer,
        remainingMs: Long,
        effectiveRemainingMs: Long = remainingMs,
        trailingSilenceMs: Long = 0L,
        timingSumber: String = "aturan-lama"
    ) {
        val controller = transitionController ?: return
        val deck = controller.player ?: return
        if (!controller.isReady) return
        if (isFadingOut || isFadingIn || isAutoMixBlending) return
        if (SleepTimerManager.shouldBlockAutoMix()) {
            Log.d("MusikPlayer", "AUTOMIX dilewati: sleep timer mode sampai-lagu-selesai")
            player.setPauseAtEndOfMediaItems(true)
            return
        }

        isAutoMixBlending = true
        isFadingOut = false
        isFadingIn = false
        blendPhase = BlendPhase.SEBELUM_HANDOFF
        blendOldActive = null
        val requested = computeAutoMixBlend(player, deck)
        // Durasi blend di-limit oleh sisa efektif lagu agar tidak melewati ujung
        // efektif (durasi - senyap) bila profil dipakai.
        val sisaUntukLimit = if (timingSumber == "profil") effectiveRemainingMs else remainingMs
        val blendMs = requested.durationMs.coerceAtMost(sisaUntukLimit.coerceAtLeast(1_000L))
        Log.d(
            "MusikPlayer",
            "AUTOMIX durasi=${blendMs} alasan=${requested.alasan}"
        )
        Log.d(
            "MusikPlayer",
            "AUTOMIX blend mulai sisa=${remainingMs}ms efektif=${effectiveRemainingMs}ms " +
                "senyap=${trailingSilenceMs}ms sumber=${timingSumber} blend=${blendMs}ms"
        )

        // Jumlah langkah dihitung dari durasi (setiap ~250 ms).
        val steps = (blendMs / 250L).toInt().coerceIn(1, 64)
        val stepMs = (blendMs / steps).coerceAtLeast(10L)
        val startVolume = player.volume

        var plan: AlignPlan? = null
        var aGridForPlan: BeatGrid? = null
        var bGridForPlan: BeatGrid? = null
        var idA = ""
        var idB = ""
        try {
            idA = player.currentMediaItem?.mediaId ?: ""
            idB = deck.currentMediaItem?.mediaId ?: ""
            val aGrid = AutoMixAnalysisSpike.getBeatProfile(idA)?.akhir
            val bGrid = AutoMixAnalysisSpike.getBeatProfile(idB)?.awal
            aGridForPlan = aGrid
            bGridForPlan = bGrid
            val posA = player.currentPosition
            val computedPlan = BeatAligner.plan(aGrid, bGrid, posA, blendMs, BEAT_ALIGN_LATENCY_COMP_MS)
            plan = computedPlan
            Log.d(
                "MusikPlayer",
                "AUTOMIX SPIKE-C4 rencana A=$idA B=$idB sejajar=${computedPlan.sejajar} alasan=${computedPlan.alasan} " +
                    "posA=$posA blend=$blendMs geser=${computedPlan.geserMs} targetA=${computedPlan.targetPosAMs} " +
                    "panggil=${computedPlan.panggilPosAMs} komp=${computedPlan.latensiMs} " +
                    "ketukA=${"%.3f".format(java.util.Locale.US, computedPlan.ketukASec)} " +
                    "ketukB=${"%.3f".format(java.util.Locale.US, computedPlan.ketukBSec)} " +
                    "selisihBpm=${"%.1f".format(java.util.Locale.US, computedPlan.selisihBpmPersen)}% " +
                    "geseranUjung=${"%.0f".format(java.util.Locale.US, computedPlan.geseranUjungMs)}"
            )
        } catch (e: Throwable) {
            Log.w("MusikPlayer", "AUTOMIX SPIKE-C4 rencana gagal: ${e.message ?: e.javaClass.simpleName}")
        }

        val alignPlan = plan
        val cukupWaktuOk = alignPlan != null && BeatAligner.cukupWaktu(
            alignPlan.geserMs, blendMs, sisaUntukLimit
        )
        val gunakanBeatAlign = BEAT_ALIGN_ENABLED && timingSumber == "profil" &&
            (alignPlan?.sejajar ?: false) && cukupWaktuOk
        if (!gunakanBeatAlign) {
            val alasan = when {
                !BEAT_ALIGN_ENABLED -> "dimatikan"
                timingSumber != "profil" -> "bukan profil"
                !(alignPlan?.sejajar ?: false) -> alignPlan?.alasan ?: "plan tidak ada"
                !cukupWaktuOk -> "waktu tidak cukup"
                else -> "?"
            }
            Log.d("MusikPlayer", "AUTOMIX SPIKE-C4 tidak sejajar alasan=$alasan")
            val playStart = SystemClock.elapsedRealtime()
            controller.playFromZero()
            val playMs = SystemClock.elapsedRealtime() - playStart
            startBeatLoop(player, deck, aGridForPlan, bGridForPlan, timingSumber, "lama", playStart)
            if (SPEED_EXPERIMENT_ENABLED) {
                deck.setPlaybackParameters(androidx.media3.common.PlaybackParameters(SPEED_EXPERIMENT_VALUE, 1f))
                Log.d("MusikPlayer", "AUTOMIX SPIKE-C5a kecepatan B=$SPEED_EXPERIMENT_VALUE")
                ukurKecepatanB(deck, "lama", playStart)
            }
            val eqMsRef = longArrayOf(-1L)
            ukurJedaMulaiB(deck, "lama", playStart, playMs) { eqMsRef[0] }
            eqMsRef[0] = runAutoMixBlendBody(player, deck, controller, steps, stepMs, startVolume) ?: -1L
            return
        }

        val alignedPlan = alignPlan!!
        crossfadeJob = serviceScope.launch {
            val startTime = SystemClock.elapsedRealtime()
            val startPos = player.currentPosition
            var waitStopped: String? = null
            while (isActive && isAutoMixBlending) {
                val now = player.currentPosition
                if (now >= alignedPlan.panggilPosAMs) break
                if (!player.isPlaying) {
                    waitStopped = "player tidak playing"
                    break
                }
                val elapsed = SystemClock.elapsedRealtime() - startTime
                val expectedAdvance = (elapsed * player.playbackParameters.speed).toLong()
                val drift = kotlin.math.abs((now - startPos) - expectedAdvance)
                if (drift > 1_500L) {
                    waitStopped = "posisi melompat (drift=${drift}ms)"
                    break
                }
                if (elapsed > alignedPlan.geserMs + 400L) {
                    waitStopped = "menunggu lebih lama dari geser+400ms"
                    break
                }
                delay(minOf((alignedPlan.targetPosAMs - now).coerceAtLeast(0L), 10L))
            }
            if (waitStopped != null) {
                Log.d("MusikPlayer", "AUTOMIX SPIKE-C4 tunggu dihentikan alasan=$waitStopped")
            }
            if (!isActive || !isAutoMixBlending) return@launch
            val posAaktual = player.currentPosition
            Log.d(
                "MusikPlayer",
                "AUTOMIX SPIKE-C4 mulai tertunda geser=${alignedPlan.geserMs} target=${alignedPlan.targetPosAMs} " +
                    "posAaktual=$posAaktual galat=${posAaktual - alignedPlan.panggilPosAMs}ms komp=$BEAT_ALIGN_LATENCY_COMP_MS"
            )
            val playStart = SystemClock.elapsedRealtime()
            controller.playFromZero()
            val playMs = SystemClock.elapsedRealtime() - playStart
            startBeatLoop(player, deck, aGridForPlan, bGridForPlan, timingSumber, "sejajar", playStart)
            if (SPEED_EXPERIMENT_ENABLED) {
                deck.setPlaybackParameters(androidx.media3.common.PlaybackParameters(SPEED_EXPERIMENT_VALUE, 1f))
                Log.d("MusikPlayer", "AUTOMIX SPIKE-C5a kecepatan B=$SPEED_EXPERIMENT_VALUE")
                ukurKecepatanB(deck, "sejajar", playStart)
            }
            val eqMsRef = longArrayOf(-1L)
            ukurJedaMulaiB(deck, "sejajar", playStart, playMs) { eqMsRef[0] }
            eqMsRef[0] = runAutoMixBlendBody(player, deck, controller, steps, stepMs, startVolume) ?: -1L
            serviceScope.launch {
                delay(400L)
                if (!isActive || !isAutoMixBlending) return@launch
                val elapsedMs = SystemClock.elapsedRealtime() - playStart
                val posB = deck.currentPosition
                Log.d("MusikPlayer", "AUTOMIX SPIKE-C4 ukur B setelah=$elapsedMs posB=$posB selisih=${posB - elapsedMs}")
            }
            serviceScope.launch {
                delay(1_000L)
                if (!isActive || !isAutoMixBlending) return@launch
                val elapsedMs = SystemClock.elapsedRealtime() - playStart
                val posB = deck.currentPosition
                val latEst = elapsedMs - posB
                val mulaiTerdengarMs = posAaktual + latEst
                val offsetDetik = mulaiTerdengarMs / 1000.0 + alignedPlan.ketukBSec - alignedPlan.ketukASec
                val periodeA = aGridForPlan?.periodSec
                val galatKetukLabel = if (periodeA == null || !periodeA.isFinite() || periodeA <= 0.0) {
                    "?"
                } else {
                    val wrapped = BeatAligner.wrapOffset(offsetDetik, periodeA)
                    "%.1f".format(java.util.Locale.US, wrapped * 1000.0)
                }
                Log.d(
                    "MusikPlayer",
                    "AUTOMIX SPIKE-C4 ukur B setelah=$elapsedMs posB=$posB selisih=${posB - elapsedMs} galatKetuk=$galatKetukLabel"
                )
            }
        }
    }

    private fun runAutoMixBlendBody(
        player: ExoPlayer,
        deck: ExoPlayer,
        controller: TransitionPlayerController,
        steps: Int,
        stepMs: Long,
        startVolume: Float
    ): Long? {
        // Bass swap EQ hanya untuk blend dua pemutar. Jika gagal, blend tetap jalan.
        val eqStart = SystemClock.elapsedRealtime()
        bassSwap = if (BASS_SWAP_ENABLED) AutoMixBassSwap.start(player, deck) else null
        val eqMs = if (BASS_SWAP_ENABLED) SystemClock.elapsedRealtime() - eqStart else null
        if (!BASS_SWAP_ENABLED) {
            Log.d("MusikPlayer", "AUTOMIX SPIKE-C4c bass swap dimatikan (uji)")
        }

        crossfadeJob = serviceScope.launch {
            for (step in 1..steps) {
                if (!isActive || !isAutoMixBlending) return@launch
                val progress = step.toFloat() / steps
                val angle = progress * (Math.PI / 2.0)
                player.volume = (startVolume * kotlin.math.cos(angle).toFloat()).coerceIn(0f, 1f)
                controller.setVolume(kotlin.math.sin(angle).toFloat())
                bassSwap?.let { AutoMixBassSwap.update(it.first, it.second, progress) }
                delay(stepMs)

                // Titik tukar peran tetap di 50% durasi blend yang dipakai.
                if (step == steps / 2) {
                    performAutoMixHandoff(player, deck, controller)
                }
            }
            if (!isActive || !isAutoMixBlending) return@launch
            // DIAGNOSTIK: log sisa waktu tepat sebelum blend selesai.
            val remainingBefore = activePlayer?.let {
                val dur = it.duration
                if (dur <= 0L || dur == C.TIME_UNSET) -1L else dur - it.currentPosition
            } ?: -1L
            Log.d("MusikPlayer", "AUTOMIX blend selesai sisa=${remainingBefore}ms")
            completeAutoMixBlend(player, controller)
            // DIAGNOSTIK: log sisa waktu tepat setelah crossfadeJob selesai.
            val remainingAfter = activePlayer?.let {
                val dur = it.duration
                if (dur <= 0L || dur == C.TIME_UNSET) -1L else dur - it.currentPosition
            } ?: -1L
            Log.d("MusikPlayer", "AUTOMIX blend selesai (setelah cleanup) sisa=${remainingAfter}ms")
        }
        return eqMs
    }

    private fun startBeatLoop(
        player: ExoPlayer,
        deck: ExoPlayer,
        aGrid: BeatGrid?,
        bGrid: BeatGrid?,
        timingSumber: String,
        jalur: String,
        playStart: Long
    ) {
        val alasan = when {
            !BEAT_LOOP_ENABLED -> "dimatikan"
            timingSumber != "profil" -> "bukan profil"
            aGrid == null -> "grid A tidak ada"
            bGrid == null -> "grid B tidak ada"
            !BeatLoop.layak(aGrid, bGrid) -> "kisi tidak layak"
            else -> ""
        }
        if (alasan.isNotEmpty()) {
            Log.d("MusikPlayer", "AUTOMIX SPIKE-C5b lewati alasan=$alasan")
            return
        }
        val gridA = aGrid!!
        val gridB = bGrid!!
        val dasar = BeatLoop.kecepatanDasar(gridA, gridB)
        serviceScope.launch {
            var langkah = 0
            var galatAwalMs = 0
            var galatAkhirMs = 0
            var totalAbsGalatMs = 0L
            var lonjakanBeruntun = 0
            var totalDiabaikan = 0
            var berhentiAlasan: String? = null
            var adaData = false
            var aPosSebelum = 0L
            var bPosSebelum = 0L
            var waktuSebelum = 0L
            var galatSebelumMs: Int? = null
            var kecepatanTerakhir = 1.0
            try {
                while (isAutoMixBlending) {
                    val aPos = player.currentPosition
                    val bPos = deck.currentPosition
                    if (!deck.isPlaying || bPos <= 0L) {
                        delay(250L)
                        continue
                    }
                    val waktuSekarang = SystemClock.elapsedRealtime()
                    val dt = waktuSekarang - waktuSebelum
                    if (adaData && (
                        BeatLoop.posisiLompat(aPosSebelum, aPos, dt, 1.0) ||
                        BeatLoop.posisiLompat(bPosSebelum, bPos, dt, kecepatanTerakhir)
                        )) {
                        Log.d("MusikPlayer", "AUTOMIX SPIKE-C5b berhenti alasan=seek")
                        resetBassSwapSpeed(deck, "C5b seek")
                        berhentiAlasan = "seek"
                        break
                    }
                    val galat = BeatLoop.galatDetik(aPos, bPos, gridA, gridB)
                    val galatMs = if (galat.isFinite()) (galat * 1000.0).toInt() else 0
                    if (BeatLoop.lonjakan(galatSebelumMs, galatMs)) {
                        lonjakanBeruntun++
                        totalDiabaikan++
                        Log.d(
                            "MusikPlayer",
                            "AUTOMIX SPIKE-C5b abaikan lonjakan galatMs=$galatMs sebelumnya=${galatSebelumMs?.toString() ?: "-"}"
                        )
                        if (lonjakanBeruntun >= 4) {
                            Log.d("MusikPlayer", "AUTOMIX SPIKE-C5b berhenti alasan=lonjakan beruntun")
                            resetBassSwapSpeed(deck, "C5b lonjakan")
                            berhentiAlasan = "lonjakan beruntun"
                            break
                        }
                        delay(250L)
                        continue
                    }
                    lonjakanBeruntun = 0
                    val kecepatan = BeatLoop.kecepatan(dasar, galat)
                    if (!kecepatan.isFinite()) {
                        delay(250L)
                        continue
                    }
                    langkah++
                    if (langkah == 1) galatAwalMs = galatMs
                    galatAkhirMs = galatMs
                    totalAbsGalatMs += kotlin.math.abs(galatMs)
                    aPosSebelum = aPos
                    bPosSebelum = bPos
                    waktuSebelum = waktuSekarang
                    galatSebelumMs = galatMs
                    kecepatanTerakhir = kecepatan
                    adaData = true
                    val t = SystemClock.elapsedRealtime() - playStart
                    Log.d(
                        "MusikPlayer",
                        "AUTOMIX SPIKE-C5b t=$t galatMs=$galatMs " +
                            "kecepatan=${"%.3f".format(java.util.Locale.US, kecepatan)}"
                    )
                    deck.setPlaybackParameters(androidx.media3.common.PlaybackParameters(kecepatan.toFloat(), 1f))
                    delay(250L)
                }
            } finally {
                val rataAbs = if (langkah > 0) (totalAbsGalatMs / langkah).toInt() else 0
                Log.d(
                    "MusikPlayer",
                    "AUTOMIX SPIKE-C5b ringkas jalur=$jalur galatAwalMs=$galatAwalMs galatAkhirMs=$galatAkhirMs " +
                        "rataAbsGalatMs=$rataAbs kecepatanDasar=${"%.3f".format(java.util.Locale.US, dasar)} " +
                        "langkah=$langkah diabaikan=$totalDiabaikan berhenti=${berhentiAlasan?.toString() ?: "tidak"}"
                )
            }
        }
    }

    private fun ukurKecepatanB(deck: ExoPlayer, jalur: String, playStart: Long) {
        val targets = longArrayOf(500L, 1000L, 1500L, 2000L, 3000L, 4000L, 5000L, 6000L)
        val samples = ArrayList<Triple<Long, Long, Float>>()
        serviceScope.launch {
            try {
                var nextTarget = 0
                while (nextTarget < targets.size && isAutoMixBlending) {
                    val e = SystemClock.elapsedRealtime() - playStart
                    if (e >= targets[nextTarget]) {
                        val p = deck.currentPosition
                        val s = deck.playbackParameters.speed
                        samples.add(Triple(e, p, s))
                        nextTarget++
                    }
                    if (nextTarget < targets.size && e < targets[nextTarget]) delay(20L)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                // Akhiri sampling saat coroutine dibatalkan; cetak data yang sudah terkumpul.
            }
            val sampleLabel = samples.joinToString(", ") { s -> "${s.first}:${s.second}:${"%.3f".format(java.util.Locale.US, s.third)}" }
            val usableSamples = samples.filter { it.second >= 1L }
            val interSpeeds = usableSamples.zipWithNext().mapNotNull { (previous, current) ->
                val elapsedMs = current.first - previous.first
                if (elapsedMs <= 0L) null else "%.3f".format(
                    java.util.Locale.US,
                    (current.second - previous.second).toDouble() / elapsedMs.toDouble()
                )
            }.joinToString(", ")
            val firstUsable = usableSamples.firstOrNull()
            val lastUsable = usableSamples.lastOrNull()
            val overall = if (firstUsable != null && lastUsable != null && lastUsable.first > firstUsable.first) {
                "%.3f".format(java.util.Locale.US, (lastUsable.second - firstUsable.second).toDouble() / (lastUsable.first - firstUsable.first).toDouble())
            } else "?"
            Log.d(
                "MusikPlayer",
                "AUTOMIX SPIKE-C5a ukur2 jalur=$jalur sampel=[$sampleLabel] " +
                    "kecepatanAntarSampel=[$interSpeeds] kecepatanKeseluruhan=$overall"
            )
        }
    }

    // LOGSAVER: cetak satu baris "AUTOMIX STATE" berisi kondisi kedua pemutar.
    private fun logAutomixState(sumber: String) {
        if (!DebugLogBuffer.LOG_SAVER_ENABLED) return
        val a = activePlayer
        val b = transitionController?.player
        val aInfo = a?.let { p ->
            "vol=${"%.2f".format(p.volume)} speed=${"%.2f".format(p.playbackParameters.speed)} " +
                "playing=${p.isPlaying} state=${p.playbackState} session=${p.audioSessionId}"
        } ?: "-"
        val bInfo = b?.let { p ->
            "vol=${"%.2f".format(p.volume)} speed=${"%.2f".format(p.playbackParameters.speed)} " +
                "playing=${p.isPlaying} state=${p.playbackState} session=${p.audioSessionId}"
        } ?: "-"
        Log.d("MusikPlayer", "AUTOMIX STATE sumber=$sumber A[$aInfo] B[$bInfo]")
    }

    // LOGSAVER: reset watchdog setiap lagu berubah, batas recovery berlaku per lagu.
    private fun resetStallWatchdog(mediaId: String?) {
        if (stallWatchdogMediaId != mediaId) {
            stallWatchdogMediaId = mediaId
            stallWatchdogPositionMs = -1L
            stallWatchdogNoChangeElapsedMs = 0L
            stallWatchdogRecoveryAttempts = 0
            stallWatchdogRecoveryStage = 0
            stallWatchdogRecoveryPositionMs = -1L
            stallWatchdogRecoveryDeadlineMs = 0L
        }
    }

    // LOGSAVER: pantau posisi aktif dan lakukan pemulihan terbatas saat posisi macet.
    private fun checkStallWatchdog(player: ExoPlayer) {
        if (!DebugLogBuffer.LOG_SAVER_ENABLED) return
        val mediaId = player.currentMediaItem?.mediaId
        resetStallWatchdog(mediaId)

        // LOGSAVER: kondisi keras menghentikan dan mereset state pemulihan.
        if (player !== activePlayer || !player.playWhenReady ||
            isAutoMixBlending || isFadingIn || isFadingOut ||
            SystemClock.elapsedRealtime() < stallWatchdogSeekUntilMs
        ) {
            stallWatchdogPositionMs = player.currentPosition
            stallWatchdogNoChangeElapsedMs = SystemClock.elapsedRealtime()
            stallWatchdogRecoveryStage = 0
            return
        }

        // LOGSAVER: kondisi lunak hanya ditangguhkan; pemulihan tahap 1/2 tetap berlanjut.
        if (!player.isPlaying || player.playbackState != Player.STATE_READY) {
            if (stallWatchdogRecoveryStage == 1 || stallWatchdogRecoveryStage == 2) {
                return
            }
            stallWatchdogPositionMs = player.currentPosition
            stallWatchdogNoChangeElapsedMs = SystemClock.elapsedRealtime()
            stallWatchdogRecoveryStage = 0
            return
        }

        val now = SystemClock.elapsedRealtime()
        val position = player.currentPosition
        if (position != stallWatchdogPositionMs) {
            stallWatchdogPositionMs = position
            stallWatchdogNoChangeElapsedMs = now
            stallWatchdogRecoveryStage = 0
            return
        }
        if (stallWatchdogNoChangeElapsedMs == 0L) {
            stallWatchdogNoChangeElapsedMs = now
            return
        }
        val noChangeMs = now - stallWatchdogNoChangeElapsedMs

        // Tahap 0: belum terdeteksi macet, tunggu posisi diam >= 2000 ms.
        if (stallWatchdogRecoveryStage == 0) {
            if (noChangeMs < 2_000L || stallWatchdogRecoveryAttempts >= 3) return
            val sinceBlend = if (stallWatchdogLastBlendEndElapsedMs > 0L) {
                now - stallWatchdogLastBlendEndElapsedMs
            } else -1L
            val label = if (player === activePlayer) "A" else "B"
            Log.d(
                "MusikPlayer",
                "STALL posisi=$position durasi=${player.duration} isPlaying=${player.isPlaying} " +
                    "playbackState=${player.playbackState} volume=${"%.3f".format(player.volume)} " +
                    "kecepatan=${"%.3f".format(player.playbackParameters.speed)} " +
                    "audioSessionId=${player.audioSessionId} pemutar=$label sejakBlend=${sinceBlend}ms"
            )
            stallWatchdogRecoveryAttempts++
            // LOGSAVER: tandai seek ini dari watchdog sendiri agar tidak buka jendela abaikan.
            stallWatchdogSelfSeek = true
            player.seekTo(position)
            stallWatchdogRecoveryStage = 1
            stallWatchdogRecoveryPositionMs = position
            stallWatchdogRecoveryDeadlineMs = now + 1_500L
            stallWatchdogNoChangeElapsedMs = now
            return
        }

        // Tahap 1: 1500 ms setelah seek, cek apakah posisi sudah berubah.
        if (stallWatchdogRecoveryStage == 1) {
            if (position != stallWatchdogRecoveryPositionMs) {
                Log.d("MusikPlayer", "STALL pulih=seek")
                stallWatchdogRecoveryStage = 0
                return
            }
            if (now < stallWatchdogRecoveryDeadlineMs) return
            player.pause()
            player.play()
            stallWatchdogRecoveryStage = 2
            stallWatchdogRecoveryPositionMs = position
            stallWatchdogRecoveryDeadlineMs = now + 1_500L
            stallWatchdogNoChangeElapsedMs = now
            return
        }

        // Tahap 2: 1500 ms setelah pause/play, cek apakah posisi sudah berubah.
        if (stallWatchdogRecoveryStage == 2) {
            if (position != stallWatchdogRecoveryPositionMs) {
                Log.d("MusikPlayer", "STALL pulih=jedaputar")
                stallWatchdogRecoveryStage = 0
                return
            }
            if (now < stallWatchdogRecoveryDeadlineMs) return
            Log.d("MusikPlayer", "STALL gagal")
            stallWatchdogRecoveryStage = 3
        }
    }

    private fun resetBassSwapSpeed(deck: ExoPlayer, source: String) {
        if (deck.playbackParameters.speed == 1f) return
        runCatching {
            deck.setPlaybackParameters(androidx.media3.common.PlaybackParameters.DEFAULT)
            Log.d("MusikPlayer", "AUTOMIX SPIKE-C5a reset kecepatan sumber=$source")
        }
    }

    private fun ukurJedaMulaiB(
        deck: ExoPlayer,
        jalur: String,
        playStart: Long,
        playMs: Long,
        eqMsProvider: () -> Long
    ) {
        serviceScope.launch {
            var pertamaMs = -1L
            var pos200 = -1L
            var pos400 = -1L
            var pos800 = -1L
            while (isActive && isAutoMixBlending) {
                val elapsed = SystemClock.elapsedRealtime() - playStart
                if (elapsed >= 1000L) break
                val posB = deck.currentPosition
                if (pertamaMs < 0L && posB > 0L) {
                    pertamaMs = elapsed
                }
                when {
                    pos200 < 0L && elapsed >= 200L -> pos200 = posB
                    pos400 < 0L && elapsed >= 400L -> pos400 = posB
                    pos800 < 0L && elapsed >= 800L -> pos800 = posB
                }
                if (pos200 >= 0L && pos400 >= 0L && pos800 >= 0L && (pertamaMs >= 0L || elapsed >= 1000L)) break
                delay(10L)
            }
            val selisih800 = if (pos800 >= 0L) pos800 - 800L else -1L
            val eqMs = eqMsProvider()
            Log.d(
                "MusikPlayer",
                "AUTOMIX SPIKE-C4f jeda B jalur=$jalur pertamaMs=$pertamaMs pos200=$pos200 pos400=$pos400 pos800=$pos800 selisih800=$selisih800 playMs=$playMs eqMs=$eqMs"
            )
        }
    }

    /** Data durasi blend adaptif plus alasan untuk log. */
    private data class AutoMixBlendSpec(val durationMs: Long, val alasan: String)

    /**
     * Hitung durasi blend per pasangan lagu:
     * - artis sama ATAU album sama (setelah dinormalkan) -> 8 detik
     * - jika artis dan album keduanya kosong -> 6 detik
     * - selain itu -> 3 detik
     */
    private fun computeAutoMixBlend(current: ExoPlayer, next: ExoPlayer): AutoMixBlendSpec {
        val curMeta = current.currentMediaItem?.mediaMetadata
        val nextMeta = next.currentMediaItem?.mediaMetadata
        val curArtist = normalizeForMatch(curMeta?.artist)
        val nextArtist = normalizeForMatch(nextMeta?.artist)
        val curAlbum = normalizeForMatch(curMeta?.albumTitle)
        val nextAlbum = normalizeForMatch(nextMeta?.albumTitle)

        val artistSame = curArtist.isNotEmpty() && curArtist == nextArtist
        val albumSame = curAlbum.isNotEmpty() && curAlbum == nextAlbum
        val noData = curArtist.isEmpty() && nextArtist.isEmpty() &&
            curAlbum.isEmpty() && nextAlbum.isEmpty()

        return when {
            noData -> AutoMixBlendSpec(6_000L, "tanpa data")
            artistSame -> AutoMixBlendSpec(8_000L, "artis sama")
            albumSame -> AutoMixBlendSpec(8_000L, "album sama")
            else -> AutoMixBlendSpec(3_000L, "beda")
        }
    }

    /** Normalisasi teks untuk perbandingan: huruf kecil + spasi dirapikan; kosong jika null. */
    private fun normalizeForMatch(raw: CharSequence?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.toString().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
    }

    private fun completeAutoMixBlend(player: ExoPlayer, controller: TransitionPlayerController) {
        if (!isAutoMixBlending) return
        isAutoMixBlending = false
        // LOGSAVER: snapshot state dua player setelah blend normal selesai
        logAutomixState("completeAutoMixBlend")
        // LOGSAVER: catat waktu blend terakhir selesai untuk log STALL.
        stallWatchdogLastBlendEndElapsedMs = SystemClock.elapsedRealtime()
        Log.d("MusikPlayer", "AUTOMIX blend selesai")

        // Reset kecepatan pemutar yang masuk sebelum menjadi pemutar aktif permanen.
        activePlayer?.let { resetBassSwapSpeed(it, "completeAutoMixBlend") }

        // Selesaikan bass swap: reset semua band ke 0 lalu release kedua EQ.
        bassSwap?.let { AutoMixBassSwap.finish(it.first, it.second) }
        bassSwap = null

        // Pastikan volume pemutar baru (aktif) tepat 1.0 di akhir blend (akibat 4).
        controller.setVolume(1f)

        // Hentikan & reset pemutar lama jadi standby kosong (akibat 2 & 3).
        val oldActive = blendOldActive ?: player
        resetStandbyDeck(oldActive, controller)
        blendPhase = BlendPhase.SEBELUM_HANDOFF
        blendOldActive = null

        // completeAutoMixBlend dipanggil dari coroutine crossfadeJob. Jadwalkan
        // pemasangan monitor pada coroutine service terpisah agar cancel di awal
        // startCrossfadeMonitor tidak membatalkan cleanup/blend yang sedang selesai.
        val newActive = activePlayer
        if (newActive != null) {
            serviceScope.launch {
                startCrossfadeMonitor(newActive)
                Log.d(
                    "MusikPlayer",
                    "AUTOMIX monitor dipasang ulang setelah blend index=${newActive.currentMediaItemIndex}"
                )
            }
        }
    }

    /**
     * Batal bersih (aturan 4 & 5). Perilaku bergantung fase blend:
     * - SESUDAH_HANDOFF: deck di controller kini ADALAH pemutar aktif, jadi
     *   yang dihentikan adalah pemutar LAMA (blendOldActive), bukan aktif.
     * - SEBELUM_HANDOFF: seperti sebelumnya, pemutar kedua (standby) dihentikan.
     */
    private fun cancelAutoMixBlendClean(reason: String) {
        if (blendPhase == BlendPhase.SESUDAH_HANDOFF) {
            finishBlendEarly(reason)
            return
        }
        isAutoMixBlending = false
        isFadingOut = false
        isFadingIn = false
        crossfadeJob?.cancel()
        val active = activePlayer
        val controller = transitionController
        controller?.player?.let { resetBassSwapSpeed(it, "cancelAutoMixBlendClean") }
        controller?.setVolume(0f)
        controller?.stop()
        active?.volume = 1f
        transitionMediaId = null
        Log.d("MusikPlayer", "AUTOMIX batal: $reason")
        // LOGSAVER: snapshot state saat blend dibatalkan
        logAutomixState("cancelAutoMixBlendClean:$reason")
        // LOGSAVER: catat waktu blend terakhir selesai/dibatalkan untuk log STALL.
        stallWatchdogLastBlendEndElapsedMs = SystemClock.elapsedRealtime()
    }

    /**
     * Selesaikan blend secara dini setelah tukar peran (SESUDAH_HANDOFF):
     * hentikan pemutar lama seketika, volume pemutar aktif kembali 1, adopsi
     * pemutar lama jadi standby, dan batalkan coroutine blend. Pemutar aktif
     * dibiarkan dalam keadaan terakhirnya (dijeda / seek / skip / error).
     */
    private fun finishBlendEarly(reason: String) {
        if (blendPhase != BlendPhase.SESUDAH_HANDOFF) return
        val controller = transitionController
        val old = blendOldActive
        val active = activePlayer

        // Hentikan pemutar lama seketika.
        if (old != null) {
            old.pause()
            old.setPauseAtEndOfMediaItems(false)
            old.stop()
            old.volume = 0f
        }
        // Reset kecepatan B yang aktif dan pemutar lama yang kembali menjadi standby.
        active?.let { resetBassSwapSpeed(it, "finishBlendEarly") }
        old?.let { resetBassSwapSpeed(it, "finishBlendEarly") }

        // Volume pemutar aktif kembali 1.
        active?.volume = 1f

        // Batalkan coroutine blend dan adopsi pemutar lama sebagai standby.
        isAutoMixBlending = false
        isFadingOut = false
        isFadingIn = false
        crossfadeJob?.cancel()
        if (old != null && controller != null) {
            controller.adoptAsStandby(old)
        }
        transitionMediaId = null
        blendPhase = BlendPhase.SEBELUM_HANDOFF
        blendOldActive = null

        Log.d("MusikPlayer", "AUTOMIX penutupan blend dini phase=SESUDAH_HANDOFF alasan=$reason")
        Log.d("MusikPlayer", "AUTOMIX pause/skip/seek sesudah handoff: pemutar lama dihentikan")
        // LOGSAVER: snapshot state saat blend selesai-dini (sesudah handoff)
        logAutomixState("finishBlendEarly:$reason")
        // LOGSAVER: catat waktu blend terakhir selesai-dini untuk log STALL.
        stallWatchdogLastBlendEndElapsedMs = SystemClock.elapsedRealtime()
    }

    /**
     * Tukar peran pemutar saat blend melewati titik tengah: serahkan MediaSession
     * ke deck kedua, jadikannya player aktif, dan siapkan player lama sebagai
     * standby. Jika gagal, kembali ke cara lama (fallback).
     */
    private fun performAutoMixHandoff(
        oldActive: ExoPlayer,
        deck: ExoPlayer,
        controller: TransitionPlayerController
    ) {
        val session = mediaSession ?: return
        // Syarat: deck kedua READY dan sedang bermain.
        if (deck.playbackState != androidx.media3.common.Player.STATE_READY || !deck.isPlaying) {
            Log.d("MusikPlayer", "AUTOMIX batal: setPlayer gagal (deck belum READY/bermain)")
            fallbackToLegacyBlend(oldActive, deck, controller)
            return
        }
        // Aturan 4: hanya blok Auto Mix saat timer di fase fade-out atau mode
        // "sampai lagu selesai". Timer menit biasa yang masih lama tidak
        // membatalkan Auto Mix.
        if (SleepTimerManager.shouldBlockAutoMix()) {
            Log.d("MusikPlayer", "AUTOMIX: sleep timer memblokir, pakai cara lama")
            fallbackToLegacyBlend(oldActive, deck, controller)
            return
        }
        try {
            session.setPlayer(deck)
            activePlayer = deck
            Log.d("MusikPlayer", "AUTOMIX setPlayer ok idx=${deck.currentMediaItemIndex}")

            // Pindahkan listener dari pemutar lama ke pemutar baru (aturan 6)
            // agar tidak tertinggal di pemutar lama.
            oldActive.removeListener(sessionListener)
            deck.addListener(sessionListener)
            setDiagnosticPlayerRef(deck)

            // Tandai bahwa handoff sudah terjadi: pemutar lama kini harus
            // dihentikan eksplisit bila blend diakhiri lebih awal.
            blendPhase = BlendPhase.SESUDAH_HANDOFF
            blendOldActive = oldActive

            if (!firstHandoffEqProbeDone) {
                firstHandoffEqProbeDone = true
                val activeSession = AutoMixEqualizerProbe.probe(deck, "utama")
                val standbySession = AutoMixEqualizerProbe.probe(oldActive, "standby")
                Log.d(
                    "MusikPlayer",
                    "AUTOMIX EQ session ${if (activeSession == lastStandbyEqSession && standbySession == lastMainEqSession) "sama" else "berubah"}"
                )
                lastMainEqSession = activeSession
                lastStandbyEqSession = standbySession
            }

            // Pemutar lama TETAP bermain; volumenya terus mengikuti kurva cos di
            // loop blend sampai habis (akibat 2 & 4). Ia baru dihentikan di akhir
            // blend oleh completeAutoMixBlend. Agar lagu lama tidak otomatis maju
            // ke item berikutnya di tengah blend, aktifkan pause di akhir item.
            oldActive.setPauseAtEndOfMediaItems(true)
            Log.d("MusikPlayer", "AUTOMIX tukar peran selesai")
            logQueueMetadata(deck, "setelahTukarPeran")
            Log.d(
                "MusikPlayer",
                "AUTOMIX state setelah tukar peran: activeIndex=${activePlayer?.currentMediaItemIndex} " +
                    "activeId=${activePlayer?.currentMediaItem?.mediaId} transitionMediaId=$transitionMediaId " +
                    "isBlending=$isAutoMixBlending blendPhase=$blendPhase " +
                    "standbyState=${controller.playbackState} standbyIndex=${controller.currentMediaItemIndex()}"
            )

            // Setelah handoff, hitung lagu berikutnya dari activePlayer yang baru,
            // bukan dari indeks/snapshot player lama. Standby sebelumnya dibuat dari
            // antrean penuh player utama, sehingga deck baru tetap punya antrean yang sama.
            activePlayer?.let { newActive ->
                scheduleNextTrackPrefetch(newActive, spikeCaller = "setelahTukarPeran")
            }
        } catch (e: Exception) {
            // Jika setPlayer melempar, kembalikan peran lama agar suara tidak mati.
            Log.d("MusikPlayer", "AUTOMIX batal: setPlayer gagal")
            try {
                deck.removeListener(sessionListener)
                oldActive.addListener(sessionListener)
                setDiagnosticPlayerRef(oldActive)
            } catch (ignored: Exception) {
            }
            try {
                session.setPlayer(oldActive)
            } catch (ignored: Exception) {
            }
            activePlayer = oldActive
            oldActive.volume = 1f
            oldActive.setPauseAtEndOfMediaItems(false)
            fallbackToLegacyBlend(oldActive, deck, controller)
        }
    }

    /**
     * Cara lama (fallback): dek kedua berhenti, player lama seek ke posisi yang
     * sama dengan dek lalu dilanjutkan. Dipakai bila setPlayer/tukar peran gagal.
     */
    private fun fallbackToLegacyBlend(oldActive: ExoPlayer, deck: ExoPlayer, controller: TransitionPlayerController) {
        val handoffIndex = deck.currentMediaItemIndex
        val handoffPosition = deck.currentPosition.coerceAtLeast(0L)
        resetBassSwapSpeed(deck, "fallbackToLegacyBlend")
        controller.setVolume(0f)
        deck.stop()
        oldActive.volume = 0f
        serviceScope.launch {
            try {
                if (handoffIndex in 0 until oldActive.mediaItemCount) {
                    oldActive.seekTo(handoffIndex, handoffPosition)
                }
                oldActive.prepare()
                for (i in 0 until 100) {
                    if (!isActive) return@launch
                    if (oldActive.playbackState == androidx.media3.common.Player.STATE_READY) break
                    delay(50)
                }
                if (!isActive) return@launch
                oldActive.volume = 1f
                oldActive.play()
                Log.d("MusikPlayer", "AUTOMIX selesai (cara lama): lanjut posisi=${oldActive.currentPosition}ms")
            } catch (e: Exception) {
                oldActive.volume = 1f
                oldActive.play()
                Log.d("MusikPlayer", "AUTOMIX selesai (cara lama, fallback) posisi=${oldActive.currentPosition}ms")
            }
        }
    }

    /**
     * Reset player lama menjadi standby kosong setelah peran bertukar,
     * supaya siap digunakan pada transisi berikutnya.
     */
    private fun resetStandbyDeck(oldActive: ExoPlayer, controller: TransitionPlayerController) {
        transitionMediaId = null
        // Jeda, matikan pause-di-akhir-item, lalu stop & zero-kan volume
        // sebelum di-adopt sebagai standby untuk transisi berikutnya.
        resetBassSwapSpeed(oldActive, "resetStandbyDeck")
        oldActive.pause()
        oldActive.setPauseAtEndOfMediaItems(false)
        oldActive.stop()
        val v = oldActive.volume
        oldActive.volume = 0f
        controller.adoptAsStandby(oldActive)
        Log.d("MusikPlayer", "AUTOMIX pemutar lama berhenti di akhir blend volume=$v")
    }

    /**
     * Hentikan deck transisi secara diam-dam jika masih aktif, tanpa mengubah
     * player utama. Dipakai saat player utama dijeda/dihentikan agar tidak ada
     * audio dobel dari deck kedua.
     */
    private fun quietStopTransition() {
        // Sesudah handoff, deck di controller adalah pemutar AKTIF; pemutar lama
        // yang masih mengecil harus dihentikan secara eksplisit.
        if (blendPhase == BlendPhase.SESUDAH_HANDOFF) {
            finishBlendEarly("pause")
            return
        }
        val controller = transitionController ?: return
        if (controller.playbackState == androidx.media3.common.Player.STATE_IDLE) return
        isAutoMixBlending = false
        isFadingOut = false
        isFadingIn = false
        crossfadeJob?.cancel()
        controller.player?.let { resetBassSwapSpeed(it, "quietStopTransition") }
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
     * Default durasi memakai konstanta cadangan [FALLBACK_FADE_MS]
     * (pengaturan crossfade pengguna tidak dipakai lagi).
     */
    private fun startFadeIn(player: ExoPlayer, durationMs: Long = FALLBACK_FADE_MS) {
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