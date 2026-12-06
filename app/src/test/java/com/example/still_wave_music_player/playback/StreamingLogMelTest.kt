package com.example.still_wave_music_player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

class StreamingLogMelTest {

    private fun maxAbsDiff(a: FloatArray, b: FloatArray): Float {
        assertEquals("Panjang array harus sama (${a.size} vs ${b.size})", a.size, b.size)
        var maxD = 0.0f
        for (i in a.indices) {
            val d = abs(a[i] - b[i])
            if (d > maxD) maxD = d
        }
        return maxD
    }

    private fun runStreamingResampler(input: FloatArray, srcRate: Int, chunkSizes: Iterator<Int>): Pair<FloatArray, Int> {
        val resampler = StreamingResampler(srcRate)
        val outChunks = ArrayList<FloatArray>()
        var totalOut = 0
        var maxBuf = 0
        var offset = 0
        while (offset < input.size) {
            val req = chunkSizes.next()
            val len = minOf(req, input.size - offset)
            val chunk = if (len == 0) FloatArray(0) else input.copyOfRange(offset, offset + len)
            val part = resampler.process(chunk)
            if (resampler.bufferedSamples > maxBuf) maxBuf = resampler.bufferedSamples
            assertTrue("bufferedSamples=${resampler.bufferedSamples} > 3*1024", resampler.bufferedSamples <= 3 * 1024)
            if (part.isNotEmpty()) {
                outChunks.add(part)
                totalOut += part.size
            }
            offset += len
        }
        val tail = resampler.finish()
        if (tail.isNotEmpty()) {
            outChunks.add(tail)
            totalOut += tail.size
        }
        assertEquals(0, resampler.bufferedSamples)
        maxBuf = maxOf(maxBuf, resampler.maxBufferedSamples)

        val merged = FloatArray(totalOut)
        var dst = 0
        for (c in outChunks) {
            c.copyInto(merged, dst)
            dst += c.size
        }
        return merged to maxBuf
    }

    private fun runStreamingLogMel(input: FloatArray, chunkSizes: Iterator<Int>): Pair<FloatArray, Int> {
        val logMel = StreamingLogMel()
        var maxBuf = 0
        var offset = 0
        while (offset < input.size) {
            val req = chunkSizes.next()
            val len = minOf(req, input.size - offset)
            val chunk = if (len == 0) FloatArray(0) else input.copyOfRange(offset, offset + len)
            logMel.push(chunk)
            if (logMel.bufferedSamples > maxBuf) maxBuf = logMel.bufferedSamples
            assertTrue("bufferedSamples=${logMel.bufferedSamples} > 3*1024", logMel.bufferedSamples <= 3 * 1024)
            offset += len
        }
        logMel.finish()
        assertEquals(0, logMel.bufferedSamples)
        maxBuf = maxOf(maxBuf, logMel.maxBufferedSamples)
        return logMel.frames() to maxBuf
    }

    private fun constChunks(size: Int): Iterator<Int> = iterator {
        while (true) yield(size)
    }

    private fun randomMixedChunks(seed: Int): Iterator<Int> = iterator {
        val rng = Random(seed)
        val choices = intArrayOf(0, 1, 7, 63, 441, 1000, 2048, 4096)
        while (true) yield(choices[rng.nextInt(choices.size)])
    }

    @Test
    fun streaming_matchesOneShot_acrossSignalTypesAndChunkSizes() {
        val rng = Random(12345)
        val tone48k = FloatArray(48000) { i -> sin(2.0 * PI * 440.0 * i / 48000.0).toFloat() }
        val noise48k = FloatArray(48000) { rng.nextFloat() * 2.0f - 1.0f }
        val shortSignals = listOf(
            FloatArray(0),
            FloatArray(1) { 0.42f },
            FloatArray(100) { i -> sin(2.0 * PI * 1000.0 * i / 22050.0).toFloat() },
            FloatArray(512) { rng.nextFloat() * 2.0f - 1.0f },
            FloatArray(777) { rng.nextFloat() * 2.0f - 1.0f }
        )

        val chunkModes = listOf(
            "1" to { constChunks(1) },
            "7" to { constChunks(7) },
            "441" to { constChunks(441) },
            "1000" to { constChunks(1000) },
            "4096" to { constChunks(4096) },
            "mixed" to { randomMixedChunks(99) }
        )

        var worstResampleDiff = 0.0f
        var worstLogMelDiff = 0.0f

        val refToneRes = LogMelSpectrogram.resampleTo22050(tone48k, 48000)
        val refNoiseRes = LogMelSpectrogram.resampleTo22050(noise48k, 48000)
        val refToneMel = LogMelSpectrogram.compute(refToneRes)
        val refNoiseMel = LogMelSpectrogram.compute(refNoiseRes)

        for ((label, chunkFactory) in chunkModes) {
            val (sToneRes, _) = runStreamingResampler(tone48k, 48000, chunkFactory())
            val dToneRes = maxAbsDiff(refToneRes, sToneRes)
            worstResampleDiff = maxOf(worstResampleDiff, dToneRes)
            assertTrue("Resample tone ($label) diff=$dToneRes", dToneRes < 1e-6f)

            val (sNoiseRes, _) = runStreamingResampler(noise48k, 48000, chunkFactory())
            val dNoiseRes = maxAbsDiff(refNoiseRes, sNoiseRes)
            worstResampleDiff = maxOf(worstResampleDiff, dNoiseRes)
            assertTrue("Resample noise ($label) diff=$dNoiseRes", dNoiseRes < 1e-6f)

            val (sToneMel, _) = runStreamingLogMel(refToneRes, chunkFactory())
            val dToneMel = maxAbsDiff(refToneMel, sToneMel)
            worstLogMelDiff = maxOf(worstLogMelDiff, dToneMel)
            assertTrue("LogMel tone ($label) diff=$dToneMel", dToneMel < 1e-6f)

            val (sNoiseMel, _) = runStreamingLogMel(refNoiseRes, chunkFactory())
            val dNoiseMel = maxAbsDiff(refNoiseMel, sNoiseMel)
            worstLogMelDiff = maxOf(worstLogMelDiff, dNoiseMel)
            assertTrue("LogMel noise ($label) diff=$dNoiseMel", dNoiseMel < 1e-6f)
        }

        for (sig in shortSignals) {
            val refRes = LogMelSpectrogram.resampleTo22050(sig, 48000)
            val (sRes, _) = runStreamingResampler(sig, 48000, randomMixedChunks(7))
            val dRes = maxAbsDiff(refRes, sRes)
            worstResampleDiff = maxOf(worstResampleDiff, dRes)
            assertTrue("Short resample (n=${sig.size}) diff=$dRes", dRes < 1e-6f)

            val refMel = LogMelSpectrogram.compute(sig)
            val (sMel, _) = runStreamingLogMel(sig, randomMixedChunks(7))
            val dMel = maxAbsDiff(refMel, sMel)
            worstLogMelDiff = maxOf(worstLogMelDiff, dMel)
            assertTrue("Short logMel (n=${sig.size}) diff=$dMel", dMel < 1e-6f)
        }

        println("SPIKE-C2a-4 EQUIV: worstResampleDiff=$worstResampleDiff worstLogMelDiff=$worstLogMelDiff")
    }

    @Test
    fun streamingResampler_supportsStandardRates_andRejectsUnsupported() {
        val rng = Random(2026)
        val rates = intArrayOf(48000, 44100, 32000, 16000, 96000, 22050)
        var worstDiff = 0.0f
        for (rate in rates) {
            val sig = FloatArray(rate / 2) { rng.nextFloat() * 2.0f - 1.0f }
            val ref = LogMelSpectrogram.resampleTo22050(sig, rate)
            val (streamed, _) = runStreamingResampler(sig, rate, constChunks(1000))
            val d = maxAbsDiff(ref, streamed)
            worstDiff = maxOf(worstDiff, d)
            assertTrue("Rate $rate diff=$d", d < 1e-6f)
        }

        var threw = false
        try {
            StreamingResampler(48001)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("Rate tidak didukung (48001) harus melempar IllegalArgumentException", threw)
        println("SPIKE-C2a-4 RATES: worstDiff=$worstDiff unsupportedThrew=$threw")
    }

    @Test
    fun combinedPipeline_20SecondsNoise_matchesOneShot() {
        val sr = 48000
        val rng = Random(777)
        val noise20s = FloatArray(sr * 20) { rng.nextFloat() * 2.0f - 1.0f }

        val refRes = LogMelSpectrogram.resampleTo22050(noise20s, sr)
        val refMel = LogMelSpectrogram.compute(refRes)

        val resampler = StreamingResampler(sr)
        val logMel = StreamingLogMel()
        var offset = 0
        while (offset < noise20s.size) {
            val len = minOf(4096, noise20s.size - offset)
            val resChunk = resampler.process(noise20s.copyOfRange(offset, offset + len))
            if (resChunk.isNotEmpty()) logMel.push(resChunk)
            offset += len
        }
        val tail = resampler.finish()
        if (tail.isNotEmpty()) logMel.push(tail)
        logMel.finish()

        val streamedMel = logMel.frames()
        val diff = maxAbsDiff(refMel, streamedMel)
        println("SPIKE-C2a-4 COMBINED 20s: frames=${streamedMel.size / 128} maxDiff=$diff")
        assertTrue("Selisih gabungan 20 detik harus < 1e-6, didapat $diff", diff < 1e-6f)
    }

    @Test
    fun memoryBoundAndSpeed_300Seconds48kHz_chunk4096() {
        val sr = 48000
        val seconds = 300
        val totalSamples = sr * seconds // 14,400,000 samples
        val chunkSize = 4096
        val baseChunk = FloatArray(chunkSize) { i ->
            (0.5 * sin(2.0 * PI * 440.0 * i / sr) + 0.3 * sin(2.0 * PI * 1200.0 * i / sr)).toFloat()
        }

        // Warmup JIT
        run {
            val r = StreamingResampler(sr)
            val m = StreamingLogMel()
            repeat(50) {
                val p = r.process(baseChunk)
                if (p.isNotEmpty()) m.push(p)
            }
            val t = r.finish()
            if (t.isNotEmpty()) m.push(t)
            m.finish()
        }

        val resampler = StreamingResampler(sr)
        val logMel = StreamingLogMel()
        var maxResBuf = 0
        var maxMelBuf = 0

        val t0 = System.nanoTime()
        var remaining = totalSamples
        while (remaining > 0) {
            val len = minOf(chunkSize, remaining)
            val chunk = if (len == chunkSize) baseChunk else baseChunk.copyOf(len)
            val resPart = resampler.process(chunk)
            if (resampler.bufferedSamples > maxResBuf) maxResBuf = resampler.bufferedSamples
            assertTrue("Resampler bufferedSamples=${resampler.bufferedSamples} > 3*1024", resampler.bufferedSamples <= 3 * 1024)

            if (resPart.isNotEmpty()) {
                logMel.push(resPart)
                if (logMel.bufferedSamples > maxMelBuf) maxMelBuf = logMel.bufferedSamples
                assertTrue("LogMel bufferedSamples=${logMel.bufferedSamples} > 3*1024", logMel.bufferedSamples <= 3 * 1024)
            }
            remaining -= len
        }
        val tail = resampler.finish()
        if (tail.isNotEmpty()) logMel.push(tail)
        logMel.finish()
        val frames = logMel.frames()
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0

        val reportedMaxRes = maxOf(maxResBuf, resampler.maxBufferedSamples)
        val reportedMaxMel = maxOf(maxMelBuf, logMel.maxBufferedSamples)
        assertTrue("Internal maxBufferedSamples resampler=$reportedMaxRes > 3*1024", reportedMaxRes <= 3 * 1024)
        assertTrue("Internal maxBufferedSamples logMel=$reportedMaxMel > 3*1024", reportedMaxMel <= 3 * 1024)

        val expected22kLen = (totalSamples.toDouble() * 22050.0 / sr).toInt()
        val expectedFrames = expected22kLen / 441 + 1
        assertEquals(expectedFrames * 128, frames.size)

        println(
            "SPIKE-C2a-4 300s 48kHz (JVM): frames=$expectedFrames timeMs=${"%.2f".format(elapsedMs)} " +
                "maxResamplerBuf=$reportedMaxRes maxLogMelBuf=$reportedMaxMel"
        )
    }
}