package com.example.still_wave_music_player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class BeatGridTest {
    private fun quantizedBeats(bpm: Double, durationSec: Double): DoubleArray {
        val period = 60.0 / bpm
        return DoubleArray((durationSec / period).toInt()) { i -> Math.round(i * period / 0.02) * 0.02 }
    }

    private fun phaseError(actual: Double, period: Double): Double {
        val remainder = abs(actual % period)
        return minOf(remainder, period - remainder)
    }

    @Test fun cleanSyntheticBeatsRecoverBpmAndPhase() {
        val beats = quantizedBeats(117.45, 60.0)
        val grid = BeatGridFitter.fit(beats, 0.0, 60.0, 117.45)
        assertNotNull(grid)
        assertEquals(117.45, grid!!.bpm, 0.3)
        assertTrue(phaseError(grid.phaseSec, 60.0 / 117.45) <= 0.03)
        assertTrue(grid.rmsMs < 12.0)
        assertTrue(grid.firstInlierSec <= grid.lastInlierSec)
        assertTrue(grid.firstInlierSec >= 0.0 && grid.lastInlierSec <= 60.0)
        assertEquals(beats.first(), grid.firstInlierSec, 1e-9)
        assertEquals(beats.last(), grid.lastInlierSec, 1e-9)
    }

    @Test fun missingDuplicateAndFalseBeatsRemainRobust() {
        val rng = Random(42)
        val beats = quantizedBeats(117.45, 60.0).toMutableList()
        repeat((beats.size * 0.10).toInt()) { beats.removeAt(rng.nextInt(beats.size)) }
        val source = beats.toMutableList()
        repeat((source.size * 0.05).toInt()) {
            val t = source[rng.nextInt(source.size)]
            source.add(t + 0.04)
        }
        repeat(5) { source.add(1.0 + rng.nextDouble() * 58.0) }
        val grid = BeatGridFitter.fit(source.toDoubleArray(), 0.0, 60.0, 117.45)
        assertNotNull(grid)
        assertEquals(117.45, grid!!.bpm, 0.3)
        assertTrue(grid.firstInlierSec <= grid.lastInlierSec)
        assertTrue(grid.firstInlierSec >= 0.0 && grid.lastInlierSec <= 60.0)
    }

    @Test fun halfPeriodBeatsKeepExpectedPeriod() {
        val period = 60.0 / 117.45
        val beats = ArrayList<Double>()
        var i = 1
        while (i * period <= 60.0) {
            val t = i * period
            beats.add(t)
            if (i % 2 == 1) beats.add(t + period / 2.0)
            i++
        }
        val grid = BeatGridFitter.fit(beats.toDoubleArray(), 0.0, 60.0, 117.45)
        assertNotNull(grid)
        assertEquals(period, grid!!.periodSec, 0.005)
        assertEquals(117.45, grid.bpm, 0.3)
        assertTrue(grid.firstInlierSec <= grid.lastInlierSec)
        assertTrue(grid.firstInlierSec >= 0.0 && grid.lastInlierSec <= 60.0)
    }

    @Test fun fewerThanSixBeatsReturnsNull() {
        assertNull(BeatGridFitter.fit(doubleArrayOf(0.0, 0.5, 1.0, 1.5, 2.0), 0.0, 10.0, 120.0))
    }

    @Test fun randomBeatsWithoutGridAreRejectedOrHaveLowInlier() {
        val rng = Random(2026)
        val grid = BeatGridFitter.fit(DoubleArray(40) { rng.nextDouble() * 40.0 }, 0.0, 40.0, null)
        assertTrue(grid == null || grid.inlier < 0.5)
    }
}