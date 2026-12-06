package com.example.still_wave_music_player.playback

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BeatPostprocessorTest {

    @Test
    fun pickBeats_findsKnownPeaksWithinPlusMinus3Window() {
        val logits = FloatArray(30) { -5.0f }
        logits[4] = 2.5f
        logits[5] = 1.0f // suppressed by logits[4]
        logits[12] = 3.1f
        logits[14] = 2.0f // within +/-3 of 12, suppressed
        logits[25] = 0.2f

        val peaks = BeatPostprocessor.pickBeats(logits)
        assertArrayEquals(intArrayOf(4, 12, 25), peaks)
    }

    @Test
    fun pickBeats_adjacentEqualValues_reportsMiddleFrame() {
        val logits = FloatArray(20) { -2.0f }
        // 3 equal frames at 5, 6, 7 -> middle is 6
        logits[5] = 1.8f
        logits[6] = 1.8f
        logits[7] = 1.8f

        // 4 equal frames at 14, 15, 16, 17 -> (14+17)/2 = 15
        logits[14] = 2.4f
        logits[15] = 2.4f
        logits[16] = 2.4f
        logits[17] = 2.4f

        val peaks = BeatPostprocessor.pickBeats(logits)
        assertArrayEquals(intArrayOf(6, 15), peaks)
    }

    @Test
    fun pickBeats_allNegative_returnsEmpty() {
        val logits = FloatArray(50) { -0.01f * (it + 1) }
        assertEquals(0, BeatPostprocessor.pickBeats(logits).size)
    }

    @Test
    fun pickBeats_noiseBelowZeroWithIsolatedPeaks() {
        val rng = Random(101)
        val logits = FloatArray(100) { -1.0f - rng.nextFloat() * 3.0f }
        logits[10] = 0.9f
        logits[35] = 1.5f
        logits[60] = 2.2f
        logits[85] = 0.4f

        val peaks = BeatPostprocessor.pickBeats(logits)
        assertArrayEquals(intArrayOf(10, 35, 60, 85), peaks)
    }

    @Test
    fun snapDownbeatsToBeats_snapsAndDeduplicates() {
        val beats = intArrayOf(10, 35, 60, 85, 110)
        val downbeats = intArrayOf(9, 11, 59, 108)
        val snapped = BeatPostprocessor.snapDownbeatsToBeats(downbeats, beats)
        assertArrayEquals(intArrayOf(10, 60, 110), snapped)
    }

    @Test
    fun tempoFromBeats_under8BeatsReturnsNull_120BpmWithJitterReturnsApprox120() {
        val shortBeats = DoubleArray(7) { it * 0.5 }
        val shortRes = BeatPostprocessor.tempoFromBeats(shortBeats)
        assertNull(shortRes.medianBpm)
        assertNull(shortRes.sebaranBpm)
        assertEquals(7, shortRes.jumlahBeat)

        val rng = Random(2026)
        // 120 BPM = 0.5s interval, jitter +/-10ms
        val beats120 = DoubleArray(32) { i ->
            i * 0.5 + (rng.nextDouble() * 0.02 - 0.01)
        }
        val res = BeatPostprocessor.tempoFromBeats(beats120)
        assertNotNull(res.medianBpm)
        assertNotNull(res.sebaranBpm)
        assertEquals(32, res.jumlahBeat)
        assertEquals(120.0, res.medianBpm!!, 2.0)
        assertTrue("sebaranBpm=${res.sebaranBpm} harus kecil (< 10)", res.sebaranBpm!! < 10.0)
    }

    @Test
    fun mergeCloseBeats_mergesCloseAndKeepsFar() {
        val input = doubleArrayOf(5.0, 9.98, 10.02, 1.0, 15.5)
        val merged = BeatPostprocessor.mergeCloseBeats(input)
        assertEquals(4, merged.size)
        assertEquals(1.0, merged[0], 1e-6)
        assertEquals(5.0, merged[1], 1e-6)
        assertEquals(10.00, merged[2], 1e-6)
        assertEquals(15.5, merged[3], 1e-6)
    }

    @Test
    fun robustTempo_11745BpmOn20msGrid_handlesOutliersAndShortInput() {
        val shortRes = BeatPostprocessor.robustTempo(DoubleArray(7) { it * 0.5 })
        assertNull(shortRes.bpm)
        assertEquals(0, shortRes.dipakai)

        val interval = 60.0 / 117.45
        val count = (60.0 / interval).toInt()
        val quantized = ArrayList<Double>(count)
        for (i in 0 until count) {
            val t = i * interval
            val q = kotlin.math.round(t / 0.02) * 0.02
            quantized.add(q)
        }
        val resClean = BeatPostprocessor.robustTempo(quantized.toDoubleArray())
        assertNotNull(resClean.bpm)
        assertEquals(117.45, resClean.bpm!!, 0.5)
        assertEquals(1.0, resClean.cakupan, 1e-6)

        // Remove 1 beat (missing) and add 1 double beat (0.04s after beat 10)
        val withOutliers = quantized.toMutableList()
        withOutliers.removeAt(20)
        withOutliers.add(withOutliers[10] + 0.04)
        val resOutliers = BeatPostprocessor.robustTempo(withOutliers.toDoubleArray())
        assertNotNull(resOutliers.bpm)
        assertEquals(117.45, resOutliers.bpm!!, 1.0)
        assertTrue("cakupan=${resOutliers.cakupan} harus < 1.0", resOutliers.cakupan < 1.0)
    }
}
