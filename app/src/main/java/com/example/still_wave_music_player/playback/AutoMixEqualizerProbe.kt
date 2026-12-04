package com.example.still_wave_music_player.playback

import android.media.AudioManager
import android.media.audiofx.Equalizer
import android.util.Log
import androidx.media3.exoplayer.ExoPlayer

/** Diagnostik EQ saja: tidak mengaktifkan efek dan tidak mengubah level band. */
object AutoMixEqualizerProbe {
    private const val TAG = "MusikPlayer"

    fun probe(player: ExoPlayer, role: String): Int? {
        val sessionId = player.audioSessionId
        if (sessionId == 0 || sessionId == AudioManager.ERROR) {
            Log.d(TAG, "AUTOMIX EQ tidak tersedia: session $role tidak valid ($sessionId)")
            return null
        }

        var equalizer: Equalizer? = null
        return try {
            equalizer = Equalizer(0, sessionId)
            val bands = equalizer.numberOfBands.toInt()
            if (bands == 0) {
                Log.d(TAG, "AUTOMIX EQ tidak tersedia: pemutar=$role bands=0 session=$sessionId")
                return null
            }
            val range = equalizer.bandLevelRange
            val frequencies = (0 until bands).map { band -> equalizer.getCenterFreq(band.toShort()) }
            val bassBands = frequencies.mapIndexedNotNull { index, frequency ->
                if (frequency <= 250_000) index else null
            }
            Log.d(
                TAG,
                "AUTOMIX EQ probe pemutar=$role session=$sessionId bands=$bands " +
                    "range=${range[0]}..${range[1]} freq=$frequencies bassBands=$bassBands"
            )
            sessionId
        } catch (error: Throwable) {
            Log.d(
                TAG,
                "AUTOMIX EQ tidak tersedia: pemutar=$role session=$sessionId " +
                    "${error.javaClass.simpleName}"
            )
            null
        } finally {
            runCatching { equalizer?.release() }
        }
    }
}
