package com.example.still_wave_music_player.playback

import android.net.Uri
import kotlinx.coroutines.flow.Flow

/** Sumber audio yang dapat diberikan ke pipeline PCM Auto Mix. */
data class PcmAudioSource(
    val uri: Uri,
    val sampleRate: Int = 44_100,
    val channelCount: Int = 2
)

data class PcmChunk(
    val samples: ShortArray,
    val presentationTimeUs: Long,
    val isEndOfStream: Boolean = false
)

/**
 * Kontrak decoder PCM.
 * Implementasi harus melakukan demux/decode/resample sebelum chunk masuk mixer.
 */
interface PcmDecoder {
    fun canDecode(source: PcmAudioSource): Boolean
    suspend fun decode(source: PcmAudioSource): Flow<PcmChunk>
}

/**
 * Guard untuk jalur PCM. Skema ytm:// sengaja ditolak karena masih ditangani
 * oleh ResolvingDataSource + ExoPlayer dan belum memiliki decoder PCM mandiri.
 */
object PcmDecoderSupport {
    fun canUseDirectPcm(source: PcmAudioSource): Boolean {
        return canUseDirectPcmScheme(source.uri.scheme)
    }

    fun canUseDirectPcmScheme(scheme: String?): Boolean {
        return scheme in setOf("content", "file", "http", "https")
    }

    fun requireDirectPcm(source: PcmAudioSource) {
        check(canUseDirectPcm(source)) {
            "Sumber ${source.uri.scheme} belum didukung oleh decoder PCM mandiri"
        }
    }
}
