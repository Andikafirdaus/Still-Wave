package com.example.still_wave_music_player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

/**
 * SPIKE-C1b: unit tests untuk fungsi murni baru di TempoEstimator
 * (frameEnergyDb, monoMix, topPeaks) dan integrasinya ke estimateTempo.
 */
class TempoEstimatorSpikeCTest {

    private val sampleRate = 48_000
    private val hopSamples = 512

    /**
     * Bangkitkan PCM 120 BPM: klik tajam tiap beat (0.5 s) dengan ekor yang
     * cepat senyap. Kontras energi antar frame 512-sampel tinggi sehingga
     * envelope onset periodik terdeteksi autokorelasi.
     */
    private fun buildPcm120bpm(totalSeconds: Int, channels: Int, sampleRate: Int): ByteBuffer {
        // `timeCount` instan waktu = totalSeconds*sampleRate. Tiap instan punya
        // `channels` sampel (interleaved). Beat 120 BPM = 0.5 s.
        val timeCount = totalSeconds * sampleRate
        val beatPeriod = (60.0 / 120.0 * sampleRate).toInt() // 24000 @48k
        val onWindow = (0.03 * sampleRate).toInt().coerceAtLeast(1)
        val buf = ByteBuffer.allocate(timeCount * channels * 2)
            .order(ByteOrder.LITTLE_ENDIAN)
        for (t in 0 until timeCount) {
            val since = t % beatPeriod
            val amp = if (since < onWindow) 0.9 else 0.002
            val v = (amp * Short.MAX_VALUE).toInt().toShort()
            for (c in 0 until channels) buf.putShort(v)
        }
        buf.rewind()
        return buf
    }

    @Test
    fun frameEnergyDb_makes120FromStereoPcm() {
        val buf = buildPcm120bpm(totalSeconds = 30, channels = 2, sampleRate = sampleRate)
        val mono = TempoEstimator.monoMix(buf, 0, buf.remaining(), 2, 2)
        val db = TempoEstimator.frameEnergyDb(mono, hopSamples, sampleRate)
        val hopSeconds = hopSamples.toDouble() / sampleRate
        assertTrue("frameEnergyDb should produce frames", db.isNotEmpty())
        val r = TempoEstimator.estimateTempo(db, hopSeconds)
        val mn = db.minOrNull() ?: 0f; val mx = db.maxOrNull() ?: 0f
        assertNotNull("120 BPM should be detected from stereo PCM (bpm=${r.bpm} conf=${r.confidence} range=${mn}..${mx} frames=${db.size})", r.bpm)
        assertEquals(
            "expected ~120, got ${r.bpm}",
            120.0, r.bpm!!, 1.5
        )
    }

    @Test
    fun frameEnergyDb_makes120FromMonoPcm() {
        val buf = buildPcm120bpm(totalSeconds = 30, channels = 1, sampleRate = sampleRate)
        val mono = TempoEstimator.monoMix(buf, 0, buf.remaining(), 1, 2)
        val db = TempoEstimator.frameEnergyDb(mono, hopSamples, sampleRate)
        val hopSeconds = hopSecondsFrom(hopSamples, sampleRate)
        val r = TempoEstimator.estimateTempo(db, hopSeconds)
        assertNotNull("120 BPM should be detected from mono PCM", r.bpm)
        assertEquals("expected ~120, got ${r.bpm}", 120.0, r.bpm!!, 1.5)
    }

    private fun hopSecondsFrom(hop: Int, sr: Int) = hop.toDouble() / sr

    @Test
    fun topPeaks_matchesEstimateOnPulsedCurve() {
        // Bangkitkan kurva dB berpulsa 120 BPM, pastikan puncak terkuat topPeaks
        // sesuai dengan hasil estimateTempo.
        val buf = buildPcm120bpm(totalSeconds = 30, channels = 2, sampleRate = sampleRate)
        val mono = TempoEstimator.monoMix(buf, 0, buf.remaining(), 2, 2)
        val db = TempoEstimator.frameEnergyDb(mono, hopSamples, sampleRate)
        val hopSeconds = hopSecondsFrom(hopSamples, sampleRate)
        val r = TempoEstimator.estimateTempo(db, hopSeconds)
        val peaks = TempoEstimator.topPeaks(db, hopSeconds, 5)
        assertTrue("should have peaks", peaks.isNotEmpty())
        val strongest = peaks[0]
        // Puncak terkuat harus dekat dengan bpm terbaca (jika ada).
        if (r.bpm != null) {
            assertTrue(
                "strongest peak ${strongest.bpm} should be near estimate ${r.bpm}",
                Math.abs(strongest.bpm - r.bpm!!) <= 3.0
            )
        }
    }

    @Test
    fun frameEnergyDb_silentReturnsLowDb() {
        val zeros = DoubleArray(4096)
        val db = TempoEstimator.frameEnergyDb(zeros, hopSamples, sampleRate)
        assertEquals("frame count", 4096 / hopSamples, db.size)
        // Senyap -> dB sangat rendah (<= -120 karena clamp 1e-9).
        assertTrue("silent should be very quiet dB", db[0] <= -90f)
    }
}