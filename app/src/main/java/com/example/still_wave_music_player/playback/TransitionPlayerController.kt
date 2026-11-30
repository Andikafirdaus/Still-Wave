package com.example.still_wave_music_player.playback

import androidx.media3.common.MediaItem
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

    var lastPrepareError: PlaybackException? = null
        private set

    val isReady: Boolean
        get() = deck?.playbackState == androidx.media3.common.Player.STATE_READY

    val playbackState: Int
        get() = deck?.playbackState ?: androidx.media3.common.Player.STATE_IDLE

    fun prepare(
        items: List<MediaItem>,
        startIndex: Int,
        onReady: () -> Unit = {},
        onFailure: () -> Unit = {}
    ) {
        cancel()
        lastPrepareError = null
        val nextDeck = runCatching { playerFactory() }.getOrElse {
            onFailure()
            return
        }
        deck = nextDeck
        nextDeck.addListener(object : androidx.media3.common.Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                lastPrepareError = error
                scope.launch {
                    onFailure()
                }
            }
        })
        nextDeck.volume = 0f
        nextDeck.setMediaItems(items, startIndex, 0L)
        nextDeck.prepare()
        prepareJob = scope.launch {
            repeat(120) {
                if (!isActive) return@launch
                if (nextDeck.playbackState == androidx.media3.common.Player.STATE_READY) {
                    onReady()
                    return@launch
                }
                if (nextDeck.playbackState == androidx.media3.common.Player.STATE_IDLE) {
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
