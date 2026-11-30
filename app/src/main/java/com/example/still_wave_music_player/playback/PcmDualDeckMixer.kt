package com.example.still_wave_music_player.playback

import kotlin.math.cos
import kotlin.math.sin

/**
 * Mixer PCM 16-bit stereo untuk fondasi Auto Mix.
 *
 * Input dan output memakai interleaved stereo PCM: L, R, L, R.
 * Tidak melakukan decoding, resampling, atau time-stretch.
 */
class PcmDualDeckMixer {
    fun mixEqualPower(
        outgoing: ShortArray,
        incoming: ShortArray,
        progress: Float
    ): ShortArray {
        require(outgoing.size == incoming.size) { "PCM deck harus memiliki ukuran sama" }
        val p = progress.coerceIn(0f, 1f)
        val angle = p * (Math.PI / 2.0)
        val outgoingGain = cos(angle).toFloat()
        val incomingGain = sin(angle).toFloat()
        val output = ShortArray(outgoing.size)

        for (index in output.indices) {
            val mixed = outgoing[index] * outgoingGain + incoming[index] * incomingGain
            output[index] = mixed
                .coerceIn(Short.MIN_VALUE.toFloat(), Short.MAX_VALUE.toFloat())
                .toInt()
                .toShort()
        }
        return output
    }
}
