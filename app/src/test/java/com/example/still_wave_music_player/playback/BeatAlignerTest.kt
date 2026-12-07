package com.example.still_wave_music_player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BeatAlignerTest {

    private fun strongGrid(
        periodSec: Double = 0.5,
        phaseSec: Double = 0.1,
        bpm: Double = 60.0 / periodSec,
        beatDipakai: Int = 40,
        beatTotal: Int = 44,
        inlier: Double = 0.91,
        isi: Double = 0.92,
        rmsMs: Double = 8.0,
        firstInlierSec: Double = 0.1,
        lastInlierSec: Double = 40.0
    ): BeatGrid = BeatGrid(
        periodSec = periodSec,
        phaseSec = phaseSec,
        bpm = bpm,
        beatDipakai = beatDipakai,
        beatTotal = beatTotal,
        inlier = inlier,
        isi = isi,
        rmsMs = rmsMs,
        firstInlierSec = firstInlierSec,
        lastInlierSec = lastInlierSec
    )

    @Test
    fun strongSyntheticGridsProduceValidAlignedPlanAndInvariant() {
        val aGrid = strongGrid(
            periodSec = 0.5,
            phaseSec = 140.15,
            firstInlierSec = 140.15,
            lastInlierSec = 180.0
        )
        val bGrid = strongGrid(
            periodSec = 0.5,
            phaseSec = 0.2,
            firstInlierSec = 0.2,
            lastInlierSec = 40.0
        )

        val plan = BeatAligner.plan(aGrid, bGrid, aPosMs = 172_000L, blendMs = 6_000L)
        assertTrue(plan.sejajar)
        assertTrue(plan.geserMs in BeatAligner.LEAD_MS..(BeatAligner.LEAD_MS + 500L))

        val diffSec = abs((plan.targetPosAMs / 1000.0 + plan.ketukBSec) - plan.ketukASec)
        assertTrue("Expected alignment invariant <= 0.002s, got $diffSec", diffSec <= 0.002)

        val nearestIndexA = aGrid.indexNear(plan.ketukASec)
        assertTrue(abs(plan.ketukASec - aGrid.timeOf(nearestIndexA)) < 1e-6)
    }

    @Test
    fun slightTempoDifferenceAroundFourPercentKeepsInvariantAndPositiveEndDrift() {
        val aGrid = strongGrid(
            periodSec = 0.5,
            phaseSec = 140.0,
            firstInlierSec = 140.0,
            lastInlierSec = 180.0
        )
        val bGrid = strongGrid(
            periodSec = 0.481,
            phaseSec = 0.1,
            firstInlierSec = 0.1,
            lastInlierSec = 40.0
        )

        val plan = BeatAligner.plan(aGrid, bGrid, aPosMs = 172_000L, blendMs = 6_000L)
        assertTrue(plan.sejajar)
        assertTrue(plan.geseranUjungMs > 0.0)
        assertTrue(plan.selisihBpmPersen in 3.5..4.0)

        val diffSec = abs((plan.targetPosAMs / 1000.0 + plan.ketukBSec) - plan.ketukASec)
        assertTrue("Expected alignment invariant <= 0.002s, got $diffSec", diffSec <= 0.002)
    }

    @Test
    fun failsWhenInlierBTooLow() {
        val a = strongGrid(firstInlierSec = 140.0, lastInlierSec = 180.0)
        val b = strongGrid(inlier = 0.65)
        val plan = BeatAligner.plan(a, b, 172_000L, 6_000L)
        assertFalse(plan.sejajar)
        assertTrue(plan.alasan.contains("inlierB"))
    }

    @Test
    fun failsWhenRmsATooHigh() {
        val a = strongGrid(rmsMs = 25.0, firstInlierSec = 140.0, lastInlierSec = 180.0)
        val plan = BeatAligner.plan(a, strongGrid(), 172_000L, 6_000L)
        assertFalse(plan.sejajar)
        assertTrue(plan.alasan.contains("rmsA"))
    }

    @Test
    fun failsWhenBeatDipakaiTooLow() {
        val a = strongGrid(beatDipakai = 10, firstInlierSec = 140.0, lastInlierSec = 180.0)
        val plan = BeatAligner.plan(a, strongGrid(), 172_000L, 6_000L)
        assertFalse(plan.sejajar)
        assertTrue(plan.alasan.contains("beatDipakaiA"))
    }

    @Test
    fun failsWhenTempoDifferenceTenPercent() {
        val a = strongGrid(periodSec = 0.5, firstInlierSec = 140.0, lastInlierSec = 180.0)
        val b = strongGrid(periodSec = 0.4545, bpm = 132.0)
        val plan = BeatAligner.plan(a, b, 172_000L, 6_000L)
        assertFalse(plan.sejajar)
        assertTrue(plan.alasan.contains("tempo"))
    }

    @Test
    fun failsWhenBFirstInlierAfterMidBlend() {
        val a = strongGrid(firstInlierSec = 140.0, lastInlierSec = 180.0)
        val b = strongGrid(firstInlierSec = 4.0, lastInlierSec = 40.0)
        assertFalse(BeatAligner.plan(a, b, 172_000L, 6_000L).sejajar)
    }

    @Test
    fun failsWhenALastInlierTooEarly() {
        val a = strongGrid(firstInlierSec = 140.0, lastInlierSec = 172.0)
        val plan = BeatAligner.plan(a, strongGrid(), 172_000L, 6_000L)
        assertFalse(plan.sejajar)
        assertTrue(plan.alasan.contains("A tidak didukung"))
    }

    @Test
    fun failsWhenAGridNull() {
        val plan = BeatAligner.plan(null, strongGrid(), 172_000L, 6_000L)
        assertFalse(plan.sejajar)
        assertEquals("grid A tidak ada", plan.alasan)
    }

    @Test
    fun failsWhenPeriodSecZeroWithoutThrowing() {
        val a = strongGrid(periodSec = 0.0, bpm = 120.0, firstInlierSec = 140.0, lastInlierSec = 180.0)
        val plan = BeatAligner.plan(a, strongGrid(), 172_000L, 6_000L)
        assertFalse(plan.sejajar)
        assertEquals("grid tidak valid", plan.alasan)
    }

    @Test
    fun failsWhenShiftExceedsMaxWithLongPeriod() {
        val a = strongGrid(periodSec = 0.95, phaseSec = 140.6, firstInlierSec = 140.6, lastInlierSec = 180.0)
        val b = strongGrid(periodSec = 0.95, phaseSec = 0.0, firstInlierSec = 0.0, lastInlierSec = 40.0)
        val plan = BeatAligner.plan(a, b, aPosMs = 150_000L, blendMs = 6_000L)
        assertFalse(plan.sejajar)
        assertTrue(plan.alasan.contains("geser terlalu jauh"))
    }

    @Test
    fun planIsDeterministicForIdenticalInputs() {
        val a = strongGrid(periodSec = 0.5, phaseSec = 140.12, firstInlierSec = 140.12, lastInlierSec = 180.0)
        val b = strongGrid(periodSec = 0.49, phaseSec = 0.18, firstInlierSec = 0.18, lastInlierSec = 40.0)
        val first = BeatAligner.plan(a, b, 171_500L, 8_000L)
        val second = BeatAligner.plan(a, b, 171_500L, 8_000L)
        assertEquals(first, second)
    }

    @Test
    fun latency360AlignsCallPositionAndAudibleBeatInvariants() {
        val aGrid = strongGrid(
            periodSec = 0.5,
            phaseSec = 140.15,
            firstInlierSec = 140.15,
            lastInlierSec = 180.0
        )
        val bGrid = strongGrid(
            periodSec = 0.5,
            phaseSec = 0.2,
            firstInlierSec = 0.2,
            lastInlierSec = 40.0
        )
        val aPosMs = 172_000L
        val latencyMs = 360L
        val plan = BeatAligner.plan(aGrid, bGrid, aPosMs, 6_000L, latencyMs)

        assertTrue(plan.sejajar)
        assertTrue(plan.geserMs in BeatAligner.LEAD_MS..(BeatAligner.LEAD_MS + 500L + 2L))
        assertEquals(plan.geserMs, plan.panggilPosAMs - aPosMs)
        assertTrue(abs((plan.targetPosAMs / 1000.0 + plan.ketukBSec) - plan.ketukASec) <= 0.002)
        assertTrue(abs(((plan.panggilPosAMs + latencyMs) / 1000.0 + plan.ketukBSec) - plan.ketukASec) <= 0.002)
    }

    @Test
    fun zeroLatencyMatchesManualLegacyPlanExactly() {
        val aGrid = strongGrid(
            periodSec = 0.5,
            phaseSec = 140.15,
            firstInlierSec = 140.15,
            lastInlierSec = 180.0
        )
        val bGrid = strongGrid(
            periodSec = 0.5,
            phaseSec = 0.2,
            firstInlierSec = 0.2,
            lastInlierSec = 40.0
        )
        val aPosMs = 172_000L
        val blendMs = 6_000L
        val h = blendMs / 2000.0
        val nB = kotlin.math.round((h - bGrid.phaseSec) / bGrid.periodSec).toInt()
        val beatB = bGrid.timeOf(nB)
        val nA = kotlin.math.ceil(
            (aPosMs / 1000.0 + BeatAligner.LEAD_MS / 1000.0 + beatB - aGrid.phaseSec) / aGrid.periodSec
        ).toInt()
        val beatA = aGrid.timeOf(nA)
        val expectedTarget = kotlin.math.round((beatA - beatB) * 1000.0).toLong()
        val expectedShift = expectedTarget - aPosMs

        val legacy = BeatAligner.plan(aGrid, bGrid, aPosMs, blendMs)
        val explicitZero = BeatAligner.plan(aGrid, bGrid, aPosMs, blendMs, latensiMs = 0L)
        assertEquals(expectedShift, legacy.geserMs)
        assertEquals(expectedTarget, legacy.targetPosAMs)
        assertEquals(expectedTarget, legacy.panggilPosAMs)
        assertEquals(legacy, explicitZero)
    }

    @Test
    fun wrapOffsetHandlesNegativeAndInvalidPeriods() {
        assertEquals(0.01, BeatAligner.wrapOffset(0.01, 0.4085), 1e-6)
        assertEquals(-0.172, BeatAligner.wrapOffset(-0.172, 0.4085), 1e-6)
        assertEquals(0.1085, BeatAligner.wrapOffset(-0.30, 0.4085), 1e-6)
        assertEquals(-0.1085, BeatAligner.wrapOffset(0.30, 0.4085), 1e-6)
        assertTrue(BeatAligner.wrapOffset(0.3, 0.0).isNaN())
        assertTrue(BeatAligner.wrapOffset(0.3, Double.NaN).isNaN())
        assertTrue(BeatAligner.wrapOffset(0.3, -0.4085).isNaN())
    }

    @Test
    fun cukupWaktuRespectsExactBelowAndAboveBoundary() {
        // geserMs + blendMs == sisaUntukLimitMs - marginMs (batas tepat -> true)
        assertTrue(BeatAligner.cukupWaktu(geserMs = 400L, blendMs = 6_000L, sisaUntukLimitMs = 6_500L, marginMs = 100L))
        // Di bawah batas (lebih banyak sisa waktu -> true)
        assertTrue(BeatAligner.cukupWaktu(geserMs = 399L, blendMs = 6_000L, sisaUntukLimitMs = 6_500L, marginMs = 100L))
        // Di atas batas (melewati margin -> false)
        assertFalse(BeatAligner.cukupWaktu(geserMs = 401L, blendMs = 6_000L, sisaUntukLimitMs = 6_500L, marginMs = 100L))
    }
}
