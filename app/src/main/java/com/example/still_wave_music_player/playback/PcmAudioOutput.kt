package com.example.still_wave_music_player.playback

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Output PCM eksperimental untuk mixer Auto Mix.
 * Belum dihubungkan ke MusicService sampai decoder PCM tersedia.
 */
class PcmAudioOutput(
    sampleRate: Int = 44_100,
    channelCount: Int = 2
) {
    private val running = AtomicBoolean(false)
    private val channelMask = when (channelCount) {
        1 -> AudioFormat.CHANNEL_OUT_MONO
        2 -> AudioFormat.CHANNEL_OUT_STEREO
        else -> error("Jumlah channel PCM tidak didukung: $channelCount")
    }
    private val minBufferSize = AudioTrack.getMinBufferSize(
        sampleRate,
        channelMask,
        AudioFormat.ENCODING_PCM_16BIT
    ).takeIf { it > 0 } ?: (sampleRate * channelCount * 2 / 5)
    private val audioTrack = AudioTrack.Builder()
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        )
        .setAudioFormat(
            AudioFormat.Builder()
                .setSampleRate(sampleRate)
                .setChannelMask(channelMask)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .build()
        )
        .setBufferSizeInBytes(minBufferSize * 2)
        .setTransferMode(AudioTrack.MODE_STREAM)
        .build()

    fun start() {
        if (running.compareAndSet(false, true)) {
            audioTrack.play()
        }
    }

    fun write(pcm: ShortArray): Int {
        check(running.get()) { "PcmAudioOutput belum dimulai" }
        return audioTrack.write(pcm, 0, pcm.size, AudioTrack.WRITE_BLOCKING)
    }

    fun stop() {
        if (running.compareAndSet(true, false)) {
            audioTrack.pause()
            audioTrack.flush()
        }
    }

    fun release() {
        running.set(false)
        audioTrack.release()
    }
}
