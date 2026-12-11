package com.example.still_wave_music_player.playback

import android.util.Log
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener

/**
 * AnalyticsListener yang mencatat kejadian jalur audio ke Log.d tag "MusikPlayer"
 * dengan awalan "AUDIO-EVT" untuk membantu mendiagnosis bug "suara mati".
 * Dipasang ke kedua ExoPlayer (aktif + deck). Tidak mengubah apa pun.
 */
class AudioEventLogger(
    private val label: String,
    private val identity: Int
) : AnalyticsListener {

    private fun log(event: String, detail: String = "") {
        Log.d("MusikPlayer", "AUDIO-EVT pemutar=$label id=$identity $event ${detail.trim()}")
    }

    override fun onAudioTrackInitialized(
        eventTime: AnalyticsListener.EventTime,
        audioTrackConfig: androidx.media3.exoplayer.audio.AudioSink.AudioTrackConfig
    ) {
        log(
            "audioTrackInitialized",
            "sampleRate=${audioTrackConfig.sampleRate} channelConfig=${audioTrackConfig.channelConfig} " +
                "encoding=${audioTrackConfig.encoding} tunneling=${audioTrackConfig.tunneling} " +
                "offload=${audioTrackConfig.offload} buffer=${audioTrackConfig.bufferSize}"
        )
    }

    override fun onAudioTrackReleased(
        eventTime: AnalyticsListener.EventTime,
        audioTrackConfig: androidx.media3.exoplayer.audio.AudioSink.AudioTrackConfig
    ) {
        log(
            "audioTrackReleased",
            "sampleRate=${audioTrackConfig.sampleRate} channelConfig=${audioTrackConfig.channelConfig}"
        )
    }

    override fun onAudioUnderrun(
        eventTime: AnalyticsListener.EventTime,
        bufferSize: Int,
        bufferSizeMs: Long,
        elapsedSinceLastFeedMs: Long
    ) {
        log(
            "audioUnderrun",
            "bufferMs=$bufferSizeMs sinceLastFeedMs=$elapsedSinceLastFeedMs bufferSize=$bufferSize"
        )
    }

    override fun onAudioSinkError(eventTime: AnalyticsListener.EventTime, audioSinkError: Exception) {
        log("audioSinkError", "error=${audioSinkError.message ?: audioSinkError.javaClass.simpleName}")
    }

    override fun onPlayerError(eventTime: AnalyticsListener.EventTime, error: PlaybackException) {
        log("playerError", "code=${error.errorCode} name=${error.errorCodeName}")
    }

    override fun onIsPlayingChanged(eventTime: AnalyticsListener.EventTime, isPlaying: Boolean) {
        log("isPlayingChanged", "playing=$isPlaying")
    }

    override fun onPlaybackStateChanged(eventTime: AnalyticsListener.EventTime, playbackState: Int) {
        log("playbackStateChanged", "state=${stateName(playbackState)}")
    }

    private fun stateName(state: Int): String = when (state) {
        Player.STATE_IDLE -> "IDLE"
        Player.STATE_BUFFERING -> "BUFFERING"
        Player.STATE_READY -> "READY"
        Player.STATE_ENDED -> "ENDED"
        else -> "UNKNOWN($state)"
    }

    companion object {
        /**
         * Pasang [AudioEventLogger] ke [player] bila [DebugLogBuffer.LOG_SAVER_ENABLED].
         * Tidak mengubah logika apa pun selain menambah listener diagnostik.
         */
        fun attach(player: ExoPlayer, label: String) {
            if (!DebugLogBuffer.LOG_SAVER_ENABLED) return
            val logger = AudioEventLogger(label, System.identityHashCode(player))
            player.addAnalyticsListener(logger)
        }
    }
}
