package com.example.still_wave_music_player.playback

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure Kotlin post-processor for Beat This! (CPJKU/beat_this) raw frame logits (50 fps).
 * No Android dependencies.
 */
object BeatPostprocessor {

    const val FRAMES_PER_SECOND = 50.0
    private const val PEAK_HALF_WINDOW = 3

    data class TempoFromBeatsResult(
        val medianBpm: Double?,
        val sebaranBpm: Double?,
        val jumlahBeat: Int
    )

    data class RobustTempo(
        val bpm: Double?,
        val dipakai: Int,
        val cakupan: Double
    )

    /**
     * Picks frame indices where [logits] > 0 and is a local maximum within +/-3 frames.
     * If multiple adjacent frames share the exact same peak value, reports the middle frame.
     */
    fun pickBeats(logits: FloatArray): IntArray {
        val n = logits.size
        if (n == 0) return IntArray(0)

        val peaks = ArrayList<Int>()
        var i = 0
        while (i < n) {
            val v = logits[i]
            if (v <= 0.0f || !v.isFinite()) {
                i++
                continue
            }

            // Find contiguous plateau of exact equal values
            var end = i
            while (end + 1 < n && logits[end + 1] == v) {
                end++
            }

            val winStart = max(0, i - PEAK_HALF_WINDOW)
            val winEnd = min(n - 1, end + PEAK_HALF_WINDOW)
            var isLocalMax = true
            for (k in winStart..winEnd) {
                if (logits[k] > v) {
                    isLocalMax = false
                    break
                }
            }

            if (isLocalMax) {
                peaks.add((i + end) / 2)
            }
            i = end + 1
        }
        return peaks.toIntArray()
    }

    /**
     * Snaps each frame in [downbeatFrames] to the nearest frame in [beatFrames],
     * removing duplicates while preserving sorted order.
     */
    fun snapDownbeatsToBeats(downbeatFrames: IntArray, beatFrames: IntArray): IntArray {
        if (downbeatFrames.isEmpty() || beatFrames.isEmpty()) return IntArray(0)

        val snapped = LinkedHashSet<Int>(downbeatFrames.size)
        for (db in downbeatFrames) {
            var bestBeat = beatFrames[0]
            var bestDist = abs(bestBeat - db)
            for (j in 1 until beatFrames.size) {
                val candidate = beatFrames[j]
                val dist = abs(candidate - db)
                if (dist < bestDist) {
                    bestDist = dist
                    bestBeat = candidate
                }
            }
            snapped.add(bestBeat)
        }
        return snapped.toIntArray().apply { sort() }
    }

    /**
     * Estimates tempo from beat timestamps (seconds) using median inter-beat interval.
     * Returns null BPM/sebaran when fewer than 8 beats are present.
     * [sebaranBpm] is IQR (P75 - P25) of per-interval BPMs.
     */
    fun tempoFromBeats(beatTimesSec: DoubleArray): TempoFromBeatsResult {
        val count = beatTimesSec.size
        if (count < 8) {
            return TempoFromBeatsResult(medianBpm = null, sebaranBpm = null, jumlahBeat = count)
        }

        val intervalBpms = ArrayList<Double>(count - 1)
        for (i in 1 until count) {
            val dt = beatTimesSec[i] - beatTimesSec[i - 1]
            if (dt > 0.0 && dt.isFinite()) {
                intervalBpms.add(60.0 / dt)
            }
        }
        if (intervalBpms.isEmpty()) {
            return TempoFromBeatsResult(medianBpm = null, sebaranBpm = null, jumlahBeat = count)
        }

        val sorted = intervalBpms.toDoubleArray().apply { sort() }
        val median = percentileSorted(sorted, 50.0)
        val q75 = percentileSorted(sorted, 75.0)
        val q25 = percentileSorted(sorted, 25.0)
        return TempoFromBeatsResult(
            medianBpm = median,
            sebaranBpm = q75 - q25,
            jumlahBeat = count
        )
    }

    private fun percentileSorted(sorted: DoubleArray, p: Double): Double {
        if (sorted.size == 1) return sorted[0]
        val pos = (p / 100.0) * (sorted.size - 1)
        val lo = pos.toInt()
        val hi = min(sorted.size - 1, lo + 1)
        val frac = pos - lo
        return sorted[lo] + frac * (sorted[hi] - sorted[lo])
    }

    /**
     * Sorts [times] and merges beats that are closer than [minGapSec] from the previous beat
     * into a single beat at the group's average timestamp.
     */
    fun mergeCloseBeats(times: DoubleArray, minGapSec: Double = 0.2): DoubleArray {
        if (times.isEmpty()) return DoubleArray(0)
        val sorted = times.copyOf().apply { sort() }
        val out = ArrayList<Double>(sorted.size)

        var groupSum = sorted[0]
        var groupCount = 1
        var prev = sorted[0]

        for (i in 1 until sorted.size) {
            val cur = sorted[i]
            if (cur - prev < minGapSec) {
                groupSum += cur
                groupCount++
            } else {
                out.add(groupSum / groupCount)
                groupSum = cur
                groupCount = 1
            }
            prev = cur
        }
        out.add(groupSum / groupCount)
        return out.toDoubleArray()
    }

    /**
     * Computes tempo from beat timestamps using trimmed mean of inter-beat intervals
     * within [0.8 * median, 1.25 * median]. Returns null BPM when fewer than 8 beats.
     */
    fun robustTempo(times: DoubleArray): RobustTempo {
        if (times.size < 8) {
            return RobustTempo(bpm = null, dipakai = 0, cakupan = 0.0)
        }
        val sorted = times.copyOf().apply { sort() }
        val intervals = ArrayList<Double>(sorted.size - 1)
        for (i in 1 until sorted.size) {
            val dt = sorted[i] - sorted[i - 1]
            if (dt > 0.0 && dt.isFinite()) {
                intervals.add(dt)
            }
        }
        if (intervals.isEmpty()) {
            return RobustTempo(bpm = null, dipakai = 0, cakupan = 0.0)
        }

        val sortedDt = intervals.toDoubleArray().apply { sort() }
        val medianDt = percentileSorted(sortedDt, 50.0)
        val lo = 0.8 * medianDt
        val hi = 1.25 * medianDt

        var keptSum = 0.0
        var keptCount = 0
        for (dt in sortedDt) {
            if (dt in lo..hi) {
                keptSum += dt
                keptCount++
            }
        }
        if (keptCount == 0) {
            return RobustTempo(bpm = null, dipakai = 0, cakupan = 0.0)
        }
        val meanDt = keptSum / keptCount
        return RobustTempo(
            bpm = 60.0 / meanDt,
            dipakai = keptCount,
            cakupan = keptCount.toDouble() / sortedDt.size
        )
    }
}
