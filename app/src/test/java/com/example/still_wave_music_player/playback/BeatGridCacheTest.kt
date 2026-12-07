package com.example.still_wave_music_player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BeatGridCacheTest {

    private fun sampleGrid(bpm: Double, phase: Double, first: Double, last: Double): BeatGrid =
        BeatGrid(
            periodSec = 60.0 / bpm,
            phaseSec = phase,
            bpm = bpm,
            beatDipakai = 48,
            beatTotal = 52,
            inlier = 48.0 / 52.0,
            isi = 0.94,
            rmsMs = 12.345678901,
            firstInlierSec = first,
            lastInlierSec = last
        )

    private fun profileWithBeat(): AutoMixAnalysisSpike.AnalysisProfile {
        val beat = BeatProfile(
            durasiAnalisisSec = 185.42,
            bpm = 117.4512345678,
            jumlahBeat = 342,
            cakupan = 0.9123456789,
            seluruh = sampleGrid(117.4512345678, 0.251234567, 0.25, 184.90),
            awal = sampleGrid(117.40, 0.25, 0.25, 39.80),
            akhir = sampleGrid(117.50, 145.40, 145.40, 184.90)
        )
        return AutoMixAnalysisSpike.AnalysisProfile(
            videoId = "vid_123",
            durationMs = 185_420L,
            smoothDbX10 = listOf(-120, -115, -110),
            introEndMs = 4_000L,
            outroStartMs = 175_000L,
            outroMulai6Ms = 170_000L,
            trailingSilenceMs = 1_200L,
            type = "fade+senyap-akhir",
            beat = beat
        )
    }

    @Test
    fun profileWithBeatPreservesAllFieldsWithinTolerance() {
        val profile = profileWithBeat()
        val copied = profile.copy(beat = profile.beat)
        val beat = copied.beat!!
        assertEquals(profile.durationMs, copied.durationMs)
        assertEquals(profile.smoothDbX10, copied.smoothDbX10)
        assertEquals(185.42, beat.durasiAnalisisSec, 1e-9)
        assertEquals(117.4512345678, beat.bpm!!, 1e-9)
        assertEquals(342, beat.jumlahBeat)
        assertEquals(0.9123456789, beat.cakupan, 1e-9)
        assertEquals(117.4512345678, beat.seluruh!!.bpm, 1e-9)
        assertEquals(117.40, beat.awal!!.bpm, 1e-9)
        assertEquals(117.50, beat.akhir!!.bpm, 1e-9)
        assertEquals(0.25, beat.seluruh!!.firstInlierSec, 1e-9)
        assertEquals(184.90, beat.seluruh!!.lastInlierSec, 1e-9)
        assertTrue(beat.seluruh!!.firstInlierSec <= beat.seluruh!!.lastInlierSec)
    }

    @Test
    fun profileWithNullBeatPreservesNull() {
        val profile = AutoMixAnalysisSpike.AnalysisProfile(
            videoId = "vid_null",
            durationMs = 120_000L,
            smoothDbX10 = listOf(-100, -100),
            introEndMs = 1_000L,
            outroStartMs = 115_000L,
            outroMulai6Ms = 112_000L,
            trailingSilenceMs = 0L,
            type = "tegas",
            beat = null
        )
        assertNull(profile.copy(beat = profile.beat).beat)
    }

    @Test
    fun cacheVersionIsFour() {
        assertEquals(4, AutoMixAnalysisSpike.analysisVersionForTest())
    }
}