package com.example.still_wave_music_player.playback

import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Tahapan lifecycle satu sesi transisi Auto Mix. */
enum class TransitionStage {
    IDLE,
    PREPARED,
    BLENDING,
    HANDOFF,
    COMPLETED,
    FAILED
}

/**
 * Koordinator transisi dua deck.
 * MediaSession tetap dikelola MusicService; kelas ini hanya mengatur timing dan volume.
 */
class TransitionSession(
    private val mainPlayer: ExoPlayer,
    private val transitionController: TransitionPlayerController,
    private val scope: CoroutineScope
) {
    private var blendJob: Job? = null
    var stage: TransitionStage = TransitionStage.IDLE
        private set

    fun markPrepared(): Boolean {
        if (!transitionController.isReady) return false
        stage = TransitionStage.PREPARED
        return true
    }

    fun startBlend(
        durationMs: Long,
        onFinished: () -> Unit,
        onFailure: () -> Unit
    ) {
        if (stage != TransitionStage.PREPARED) {
            stage = TransitionStage.FAILED
            onFailure()
            return
        }

        blendJob?.cancel()
        stage = TransitionStage.BLENDING
        val steps = 24
        val stepMs = (durationMs / steps).coerceAtLeast(10L)
        val startVolume = mainPlayer.volume

        transitionController.playFromZero()
        blendJob = scope.launch {
            for (step in 1..steps) {
                if (!isActive) return@launch
                val progress = step.toFloat() / steps
                val angle = progress * (Math.PI / 2.0)
                mainPlayer.volume = (startVolume * kotlin.math.cos(angle).toFloat()).coerceIn(0f, 1f)
                transitionController.setVolume(kotlin.math.sin(angle).toFloat())
                delay(stepMs)
            }

            if (!isActive) return@launch
            mainPlayer.volume = 0f
            transitionController.setVolume(1f)
            stage = TransitionStage.HANDOFF
            onFinished()
            stage = TransitionStage.COMPLETED
        }
    }

    fun complete() {
        mainPlayer.volume = 1f
        stage = TransitionStage.COMPLETED
    }

    fun fail() {
        blendJob?.cancel()
        mainPlayer.volume = 1f
        stage = TransitionStage.FAILED
    }

    fun cancel() {
        blendJob?.cancel()
        blendJob = null
        mainPlayer.volume = 1f
        stage = TransitionStage.IDLE
    }
}
