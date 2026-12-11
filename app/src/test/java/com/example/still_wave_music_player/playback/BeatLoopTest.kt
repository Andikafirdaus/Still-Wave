package com.example.still_wave_music_player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BeatLoopTest {

    private fun grid(
        periodSec: Double = 0.5,
        phaseSec: Double = 0.1,
        inlier: Double = 0.9
    ): BeatGrid = BeatGrid(
        periodSec = periodSec,
        phaseSec = phaseSec,
        bpm = 60.0 / periodSec,
        beatDipakai = 40,
        beatTotal = 44,
        inlier = inlier,
        isi = 0.9,
        rmsMs = 8.0,
        firstInlierSec = 0.1,
        lastInlierSec = 40.0
    )

    @Test
    fun zeroErrorWhenAligned() {
        val a = grid(periodSec = 0.5, phaseSec = 0.1)
        val b = grid(periodSec = 0.5, phaseSec = 0.1)
        assertEquals(0.0, BeatLoop.galatDetik(10_100L, 10_100L, a, b), 1e-9)
    }

    @Test
    fun positiveErrorWhenBTrails() {
        val a = grid(periodSec = 0.5, phaseSec = 0.1)
        val b = grid(periodSec = 0.5, phaseSec = 0.1)
        // A is 0.2 s later in the same cycle than B, so B's next beat is behind.
        val galat = BeatLoop.galatDetik(10_300L, 10_100L, a, b)
        assertTrue(galat > 0.0)
        assertEquals(0.2, galat, 1e-6)
    }

    @Test
    fun wrapsAcrossPeriodBoundary() {
        val a = grid(periodSec = 0.5, phaseSec = 0.1)
        val b = grid(periodSec = 0.5, phaseSec = 0.1)
        // A is 0.4 s ahead of B, equivalent to -0.1 s error.
        val galat = BeatLoop.galatDetik(10_500L, 10_100L, a, b)
        assertEquals(-0.1, galat, 1e-6)
    }

    @Test
    fun baseSpeedIsPeriodRatio() {
        val a = grid(periodSec = 0.5)
        val b = grid(periodSec = 0.465)
        assertEquals(0.93, BeatLoop.kecepatanDasar(a, b), 1e-9)
    }

    @Test
    fun errorCorrectionIsClampedToThreePercent() {
        val dasar = 1.0
        assertEquals(1.03, BeatLoop.kecepatan(dasar, 0.6), 1e-9)
        assertEquals(0.97, BeatLoop.kecepatan(dasar, -0.6), 1e-9)
    }

    @Test
    fun finalSpeedIsClampedTo92To108() {
        assertEquals(0.92, BeatLoop.kecepatan(0.90, -1.0), 1e-9)
        assertEquals(1.08, BeatLoop.kecepatan(1.10, 1.0), 1e-9)
    }

    @Test
    fun lonjakanDetectsOnlyLargeErrorChangesAndIgnoresNullBaseline() {
        assertFalse(BeatLoop.lonjakan(null, 200))
        assertFalse(BeatLoop.lonjakan(100, 150))
        assertFalse(BeatLoop.lonjakan(100, 160))
        assertTrue(BeatLoop.lonjakan(100, 161))
        assertTrue(BeatLoop.lonjakan(100, 20))
    }

    @Test
    fun posisiLompatUsesExpectedMovementAtPlaybackSpeed() {
        assertFalse(BeatLoop.posisiLompat(1_000L, 1_500L, 500L, 1.0))
        assertTrue(BeatLoop.posisiLompat(1_000L, 2_101L, 500L, 1.0))
        // At speed 2.0 the expected move in 500 ms is ~1000 -> ~2000.
        assertFalse(BeatLoop.posisiLompat(1_000L, 2_000L, 500L, 2.0))
        assertTrue(BeatLoop.posisiLompat(1_000L, 2_601L, 500L, 2.0))
    }

    @Test
    fun layakFalseForMissingGridOrLowInlier() {
        val good = grid()
        assertFalse(BeatLoop.layak(null, good))
        assertFalse(BeatLoop.layak(good, null))
        assertFalse(BeatLoop.layak(grid(inlier = 0.4), good))
        assertFalse(BeatLoop.layak(good, grid(inlier = 0.4)))
        assertTrue(BeatLoop.layak(good, grid(periodSec = 0.53)))
        assertFalse(
            "Tempo difference 10% should be rejected",
            BeatLoop.layak(good, grid(periodSec = 0.45))
        )
    }
}
