package com.example.still_wave_music_player.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Menyiapkan deck kedua tanpa mengubah MediaSession.
 * Handoff ke player utama tetap dilakukan oleh MusicService.
 */
class TransitionPlayerController(
    private val playerFactory: () -> ExoPlayer,
    private val scope: CoroutineScope
) {
    private var prepareJob: Job? = null
    private var deck: ExoPlayer? = null
    private var deckErrorListenerAttached = false
    private var pendingOnFailure: (() -> Unit)? = null

    var lastPrepareError: PlaybackException? = null
        private set

    /** Exposed hanya untuk operasi tukar peran (role-swap) di MusicService. */
    val player: ExoPlayer?
        get() = deck

    private val deckErrorListener = object : androidx.media3.common.Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            lastPrepareError = error
            pendingOnFailure?.invoke()
        }
    }

    val isReady: Boolean
        get() = deck?.playbackState == androidx.media3.common.Player.STATE_READY

    val playbackState: Int
        get() = deck?.playbackState ?: androidx.media3.common.Player.STATE_IDLE

    /**
     * Jadikan [deck] sebagai player baru tanpa membuat instance baru.
     * Deck lama sudah berhenti dan direset jadi siap pakai untuk transisi berikutnya.
     */
    fun adoptAsActive(): ExoPlayer? {
        val d = deck ?: return null
        lastPrepareError = null
        prepareJob = null
        return d
    }

    /**
     * Kembalikan controller ini ke sebuah ExoPlayer yang lama menjadi aktif
     * dan kini berperan sebagai deck standby. ExoPlayer lama tidak di-release
     * supaya dapat dipakai kembali pada transisi berikutnya.
     */
    fun adoptAsStandby(exo: ExoPlayer) {
        prepareJob?.cancel()
        prepareJob = null
        lastPrepareError = null
        deck = exo
    }

    fun prepare(
        items: List<MediaItem>,
        startIndex: Int,
        onReady: () -> Unit = {},
        onFailure: () -> Unit = {}
    ) {
        prepareJob?.cancel()
        prepareJob = null
        lastPrepareError = null
        pendingOnFailure = onFailure

        // Reuse ExoPlayer yang sudah ada (hasil tukar peran) agar tidak membuat
        // instance baru setiap transisi. Instance baru hanya dibuat sekali,
        // ketika deck belum tersedia.
        val target: ExoPlayer = deck ?: runCatching { playerFactory() }.getOrElse {
            onFailure()
            return
        }.also {
            it.volume = 0f
            deck = it
        }
        // Pasang listener error satu kali per instance agar URL kedaluwarsa/error
        // pemutar kedua sebelum blend bisa dilaporkan (aturan 5).
        if (!deckErrorListenerAttached) {
            target.addListener(deckErrorListener)
            deckErrorListenerAttached = true
        }
        target.stop()
        target.setPlaybackParameters(PlaybackParameters.DEFAULT)
        target.setMediaItems(items, startIndex, 0L)
        target.prepare()
        prepareJob = scope.launch {
            repeat(120) {
                if (!isActive) return@launch
                if (target.playbackState == androidx.media3.common.Player.STATE_READY) {
                    onReady()
                    return@launch
                }
                if (target.playbackState == androidx.media3.common.Player.STATE_IDLE) {
                    delay(50)
                } else {
                    delay(100)
                }
            }
            onFailure()
        }
    }

    fun playFromZero() {
        deck?.let {
            it.volume = 0f
            it.play()
        }
    }

    fun setVolume(value: Float) {
        deck?.volume = value.coerceIn(0f, 1f)
    }

    fun currentMediaItemIndex(): Int = deck?.currentMediaItemIndex ?: -1

    fun currentPosition(): Long = deck?.currentPosition ?: 0L

    fun stop() {
        deck?.stop()
    }

    fun pause() {
        deck?.pause()
    }

    fun stopAndRelease() {
        deck?.stop()
        deck?.release()
        deck = null
        lastPrepareError = null
    }

    fun cancel() {
        prepareJob?.cancel()
        prepareJob = null
        stopAndRelease()
    }
}
