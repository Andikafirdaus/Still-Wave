package com.example.still_wave_music_player.playback

import kotlin.math.floor

/** Pure beat-phase feedback math for Auto Mix speed correction. */
object BeatLoop {
    fun galatDetik(aPosMs: Long, bPosMs: Long, aGrid: BeatGrid, bGrid: BeatGrid): Double {
        val periodA = aGrid.periodSec
        val periodB = bGrid.periodSec
        if (!periodA.isFinite() || periodA <= 0.0 || !periodB.isFinite() || periodB <= 0.0) {
            return Double.NaN
        }
        val aPosSec = aPosMs / 1000.0
        val bPosSec = bPosMs / 1000.0
        val phaseA = moduloFloor(aPosSec - aGrid.phaseSec, periodA)
        val phaseB = moduloFloor(bPosSec - bGrid.phaseSec, periodB)
        return wrapOffset(phaseA / periodA - phaseB / periodB, 1.0) * periodA
    }

    fun kecepatanDasar(aGrid: BeatGrid, bGrid: BeatGrid): Double =
        bGrid.periodSec / aGrid.periodSec

    fun kecepatan(dasar: Double, galatDetik: Double): Double {
        if (!dasar.isFinite() || !galatDetik.isFinite()) return Double.NaN
        val koreksi = (galatDetik / 2.0).coerceIn(-0.03, 0.03)
        return (dasar * (1.0 + koreksi)).coerceIn(0.92, 1.08)
    }

    fun lonjakan(galatSebelumMs: Int?, galatMs: Int, batasMs: Int = 60): Boolean =
        galatSebelumMs != null && kotlin.math.abs(galatMs - galatSebelumMs) > batasMs

    fun posisiLompat(posSebelumMs: Long, posMs: Long, dtMs: Long, kecepatan: Double, batasMs: Long = 600L): Boolean {
        if (!kecepatan.isFinite() || dtMs < 0L) return false
        val perkiraan = posSebelumMs + (dtMs * kecepatan).toLong()
        return kotlin.math.abs(posMs - perkiraan) > batasMs
    }

    fun layak(aGrid: BeatGrid?, bGrid: BeatGrid?): Boolean {
        if (aGrid == null || bGrid == null) return false
        if (!aGrid.periodSec.isFinite() || aGrid.periodSec <= 0.0 ||
            !bGrid.periodSec.isFinite() || bGrid.periodSec <= 0.0 ||
            !aGrid.inlier.isFinite() || !bGrid.inlier.isFinite() ||
            aGrid.inlier < 0.5 || bGrid.inlier < 0.5
        ) return false
        val dasar = kecepatanDasar(aGrid, bGrid)
        return dasar.isFinite() && dasar in 0.94..1.06
    }

    private fun moduloFloor(value: Double, period: Double): Double =
        value - period * floor(value / period)

    private fun wrapOffset(offset: Double, period: Double): Double {
        val half = period / 2.0
        return (offset + half - period * floor((offset + half) / period)) - half
    }
}
