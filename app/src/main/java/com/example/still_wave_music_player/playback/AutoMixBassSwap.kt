package com.example.still_wave_music_player.playback

import android.media.AudioManager
import android.media.audiofx.Equalizer
import android.util.Log
import androidx.media3.exoplayer.ExoPlayer

/**
 * Bass swap EQ untuk blend Auto Mix.
 * Memegang satu Equalizer per pemutar. Tidak aktif di luar blend dua pemutar.
 */
object AutoMixBassSwap {
    private const val TAG = "MusikPlayer"
    private const val BASS_THRESHOLD_HZ = 250_000
    private const val MID_MIN_HZ = 500_000
    private const val MID_MAX_HZ = 4_000_000
    private const val BASS_TARGET_MB = -1000
    private const val MID_TARGET_MB = -500
    private const val HIGH_TARGET_MB = -300
    private const val INCOMING_FULL_PROGRESS = 0.6f
    private const val HIGH_MIN_HZ = 4_000_000

    /** Satu Equalizer + metadata band bass untuk satu pemutar. */
    class Deck(
        val player: ExoPlayer,
        val equalizer: Equalizer,
        val bassBands: IntArray,
        val midBands: IntArray,
        val highBands: IntArray,
        val minLevel: Short,
        val maxLevel: Short
    ) {
        val sessionId: Int = player.audioSessionId

        fun setSwap(incoming: Boolean, progress: Float) {
            setBands(bassBands, BASS_TARGET_MB.toFloat(), incoming, progress)
            setBands(midBands, MID_TARGET_MB.toFloat(), incoming, progress)
            setBands(highBands, HIGH_TARGET_MB.toFloat(), incoming, progress)
        }

        private fun setBands(
            bands: IntArray,
            targetMb: Float,
            incoming: Boolean,
            progress: Float
        ) {
            val level = levelMb(targetMb, incoming, progress)
            bands.forEach { band ->
                setBand(band, level)
            }
        }

        private fun setBand(band: Int, targetMb: Float) {
            val value = targetMb.coerceIn(minLevel.toFloat(), maxLevel.toFloat()).toInt().toShort()
            runCatching { equalizer.setBandLevel(band.toShort(), value) }
        }

        fun reset() {
            (bassBands + midBands + highBands).forEach { band ->
                runCatching { equalizer.setBandLevel(band.toShort(), 0.toShort()) }
            }
        }

        fun release() {
            runCatching { equalizer.release() }
        }
    }

    fun start(
        outPlayer: ExoPlayer,
        inPlayer: ExoPlayer
    ): Pair<Deck, Deck>? {
        return try {
            val outDeck = createDeck(outPlayer) ?: run {
                Log.d(TAG, "AUTOMIX EQ bass swap dilewati: pemutar keluar tidak siap")
                return null
            }
            val inDeck = createDeck(inPlayer) ?: run {
                outDeck.release()
                Log.d(TAG, "AUTOMIX EQ bass swap dilewati: pemutar masuk tidak siap")
                return null
            }
            Log.d(
                TAG,
                "AUTOMIX EQ swap mulai bass=${outDeck.bassBands.joinToString()} tengah=${outDeck.midBands.joinToString()} atas=${outDeck.highBands.joinToString()}"
            )
            update(outDeck, inDeck, 0f)
            outDeck to inDeck
        } catch (error: Throwable) {
            Log.d(TAG, "AUTOMIX EQ bass swap dilewati: ${error.javaClass.simpleName}")
            null
        }
    }

    private fun createDeck(player: ExoPlayer): Deck? {
        val sessionId = player.audioSessionId
        if (sessionId == 0 || sessionId == AudioManager.ERROR) {
            Log.d(TAG, "AUTOMIX EQ bass swap dilewati: session ${player.javaClass.simpleName} tidak valid")
            return null
        }
        val equalizer = Equalizer(0, sessionId)
        equalizer.enabled = true
        val bands = equalizer.numberOfBands.toInt()
        if (bands == 0) {
            runCatching { equalizer.release() }
            Log.d(TAG, "AUTOMIX EQ bass swap dilewati: bands=0 session=$sessionId")
            return null
        }
        val range = equalizer.bandLevelRange
        val bassBands = (0 until bands).filter { band ->
            equalizer.getCenterFreq(band.toShort()) <= BASS_THRESHOLD_HZ
        }.toIntArray()
        val midBands = (0 until bands).filter { band ->
            val freq = equalizer.getCenterFreq(band.toShort())
            freq >= MID_MIN_HZ && freq <= MID_MAX_HZ
        }.toIntArray()
        val highBands = (0 until bands).filter { band ->
            equalizer.getCenterFreq(band.toShort()) > HIGH_MIN_HZ
        }.toIntArray()
        if (bassBands.isEmpty() && midBands.isEmpty() && highBands.isEmpty()) {
            runCatching { equalizer.release() }
            Log.d(TAG, "AUTOMIX EQ bass swap dilewati: tidak ada band yang cocok session=$sessionId")
            return null
        }
        return Deck(player, equalizer, bassBands, midBands, highBands, range[0], range[1])
    }

    fun levelMb(targetMb: Float, incoming: Boolean, progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        if (!incoming) return targetMb * p
        val inProgress = ((p - INCOMING_FULL_PROGRESS) / (1f - INCOMING_FULL_PROGRESS)).coerceIn(0f, 1f)
        return targetMb * (1f - inProgress)
    }

    fun update(outDeck: Deck, inDeck: Deck, progress: Float) {
        outDeck.setSwap(incoming = false, progress = progress)
        inDeck.setSwap(incoming = true, progress = progress)
    }

    fun finish(outDeck: Deck, inDeck: Deck) {
        outDeck.reset()
        inDeck.reset()
        outDeck.release()
        inDeck.release()
        Log.d(TAG, "AUTOMIX EQ swap selesai")
    }

    fun cancel(outDeck: Deck, inDeck: Deck) {
        outDeck.reset()
        inDeck.reset()
        outDeck.release()
        inDeck.release()
        Log.d(TAG, "AUTOMIX EQ bass swap dilewati: dibatalkan")
    }
}