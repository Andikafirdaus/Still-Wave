package com.example.still_wave_music_player.playback

import kotlin.math.abs
import kotlin.math.round
import kotlin.math.sqrt

data class BeatGrid(
    val periodSec: Double,
    val phaseSec: Double,
    val bpm: Double,
    val beatDipakai: Int,
    val beatTotal: Int,
    val inlier: Double,
    val isi: Double,
    val rmsMs: Double,
    val firstInlierSec: Double,
    val lastInlierSec: Double
) {
    fun timeOf(n: Int): Double = phaseSec + n * periodSec

    fun indexNear(t: Double): Int = round((t - phaseSec) / periodSec).toInt()
}

object BeatGridFitter {
    fun fit(
        times: DoubleArray,
        fromSec: Double,
        toSec: Double,
        expectedBpm: Double?,
        toleranceSec: Double = 0.06
    ): BeatGrid? {
        if (!fromSec.isFinite() || !toSec.isFinite() || toSec < fromSec ||
            !toleranceSec.isFinite() || toleranceSec <= 0.0
        ) return null
        val beats = times.filter { it.isFinite() && it >= fromSec && it <= toSec }.sorted().toDoubleArray()
        if (beats.size < 6) return null

        val p0 = if (expectedBpm != null) {
            if (!expectedBpm.isFinite() || expectedBpm <= 0.0) return null
            60.0 / expectedBpm
        } else {
            val bpm = BeatPostprocessor.robustTempo(beats).bpm ?: return null
            60.0 / bpm
        }
        if (!p0.isFinite() || p0 <= 0.0) return null

        var phase = beats[0]
        var bestVotes = -1
        for (candidate in beats) {
            var votes = 0
            for (beat in beats) {
                val residual = (beat - candidate) - p0 * round((beat - candidate) / p0)
                if (abs(residual) < toleranceSec) votes++
            }
            if (votes > bestVotes) {
                bestVotes = votes
                phase = candidate
            }
        }
        var period = p0
        var inlierIndices = IntArray(0)
        var residuals = DoubleArray(0)
        repeat(5) {
            val indices = IntArray(beats.size) { j -> round((beats[j] - phase) / period).toInt() }
            val selected = beats.indices.filter { j ->
                abs(beats[j] - (phase + indices[j] * period)) < toleranceSec
            }
            if (selected.size < 6) return null
            val ns = selected.map { indices[it] }
            val minN = ns.minOrNull() ?: return null
            val maxN = ns.maxOrNull() ?: return null
            if (maxN - minN < 5) return null
            val meanN = ns.average()
            val meanT = selected.map { beats[it] }.average()
            var covariance = 0.0
            var variance = 0.0
            for (j in selected.indices) {
                val dn = ns[j] - meanN
                covariance += dn * (beats[selected[j]] - meanT)
                variance += dn * dn
            }
            if (variance == 0.0) return null
            val fittedPeriod = covariance / variance
            if (!fittedPeriod.isFinite() || fittedPeriod < p0 * 0.92 || fittedPeriod > p0 * 1.08) return null
            period = fittedPeriod
            phase = meanT - period * meanN
            inlierIndices = selected.toIntArray()
            residuals = DoubleArray(selected.size) { j ->
                beats[selected[j]] - (phase + ns[j] * period)
            }
        }
        if (inlierIndices.size < 6 || period <= 0.0) return null

        val indicesInWindow = intArrayOf(
            kotlin.math.ceil((fromSec - phase) / period).toInt(),
            kotlin.math.floor((toSec - phase) / period).toInt()
        )
        val first = indicesInWindow[0]
        val last = indicesInWindow[1]
        val slots = last - first + 1
        if (slots <= 0) return null
        var occupied = 0
        for (n in first..last) {
            if (beats.any { abs(it - (phase + n * period)) < toleranceSec }) occupied++
        }
        val rms = sqrt(residuals.sumOf { it * it } / residuals.size) * 1000.0
        val firstInlierSec = beats[inlierIndices.first()]
        val lastInlierSec = beats[inlierIndices.last()]
        return BeatGrid(
            periodSec = period,
            phaseSec = phase,
            bpm = 60.0 / period,
            beatDipakai = inlierIndices.size,
            beatTotal = beats.size,
            inlier = inlierIndices.size.toDouble() / beats.size,
            isi = occupied.toDouble() / slots,
            rmsMs = rms,
            firstInlierSec = firstInlierSec,
            lastInlierSec = lastInlierSec
        )
    }
}
