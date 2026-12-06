package com.example.still_wave_music_player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class LogMelSpectrogramTest {

    private fun findFilterbankFile(): File {
        val candidates = listOf(
            File("app/src/test/resources/beat_this/mel-filterbank.bin"),
            File("src/test/resources/beat_this/mel-filterbank.bin")
        )
        val found = candidates.firstOrNull { it.exists() && it.isFile }
        assertNotNull(
            "File referensi mel-filterbank.bin tidak ditemukan (dicari di: ${candidates.joinToString { it.absolutePath }})",
            found
        )
        return found!!
    }

    @Test
    fun filterbank_matchesReferenceBinaryAndChecksLayoutAndFmax() {
        val file = findFilterbankFile()
        val bytes = file.readBytes()
        val expectedBytes = LogMelSpectrogram.N_STFT * LogMelSpectrogram.N_MELS * 4
        assertEquals(
            "Ukuran mel-filterbank.bin harus 513 * 128 * 4 = $expectedBytes byte",
            expectedBytes,
            bytes.size
        )

        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val ref = FloatArray(LogMelSpectrogram.N_STFT * LogMelSpectrogram.N_MELS) { buf.getFloat() }

        fun maxDiffRowMajorBinMel(fb: FloatArray): Float {
            var maxD = 0.0f
            for (i in fb.indices) {
                val d = abs(fb[i] - ref[i])
                if (d > maxD) maxD = d
            }
            return maxD
        }

        fun maxDiffTransposedMelBin(fb: FloatArray): Float {
            var maxD = 0.0f
            for (bin in 0 until LogMelSpectrogram.N_STFT) {
                for (m in 0 until LogMelSpectrogram.N_MELS) {
                    val d = abs(fb[bin * LogMelSpectrogram.N_MELS + m] - ref[m * LogMelSpectrogram.N_STFT + bin])
                    if (d > maxD) maxD = d
                }
            }
            return maxD
        }

        val fb11000 = LogMelSpectrogram.melFilterbank()
        val diff11kBinMel = maxDiffRowMajorBinMel(fb11000)
        val diff11kMelBin = maxDiffTransposedMelBin(fb11000)

        val fb10000 = LogMelSpectrogram.buildMelFilterbank(10000.0f)
        val diff10kBinMel = maxDiffRowMajorBinMel(fb10000)
        val diff10kMelBin = maxDiffTransposedMelBin(fb10000)

        println(
            "SPIKE-C2a-3 FILTERBANK: size=${bytes.size} " +
                "fMax=11000[513x128]=$diff11kBinMel " +
                "fMax=11000[128x513]=$diff11kMelBin " +
                "fMax=10000[513x128]=$diff10kBinMel " +
                "fMax=10000[128x513]=$diff10kMelBin"
        )

        val best11k = minOf(diff11kBinMel, diff11kMelBin)
        assertTrue(
            "Beda maksimum filterbank (f_max=11000) harus < 1e-5, didapat bin*mel=$diff11kBinMel, mel*bin=$diff11kMelBin",
            best11k < 1e-5f
        )
        assertTrue(
            "f_max=11000 ($best11k) harus jauh lebih cocok daripada f_max=10000 (${minOf(diff10kBinMel, diff10kMelBin)})",
            best11k < minOf(diff10kBinMel, diff10kMelBin)
        )
    }

    @Test
    fun fftRadix2_matchesNaiveDftOnRandomFrame() {
        val n = LogMelSpectrogram.N_FFT
        val rng = Random(42)
        val input = FloatArray(n) { rng.nextFloat() * 2.0f - 1.0f }

        val reFft = input.copyOf()
        val imFft = FloatArray(n)
        LogMelSpectrogram.fftRadix2(reFft, imFft)

        var maxRelErr = 0.0
        var sumSqRef = 0.0
        var sumSqErr = 0.0
        for (k in 0 until n) {
            var reRef = 0.0
            var imRef = 0.0
            val baseAngle = -2.0 * PI * k / n
            for (t in 0 until n) {
                val angle = baseAngle * t
                reRef += input[t] * cos(angle)
                imRef += input[t] * sin(angle)
            }
            val errRe = reFft[k] - reRef
            val errIm = imFft[k] - imRef
            val errMag = sqrt(errRe * errRe + errIm * errIm)
            val refMag = sqrt(reRef * reRef + imRef * imRef)
            sumSqErr += errMag * errMag
            sumSqRef += refMag * refMag
            if (refMag > 1e-3) {
                val rel = errMag / refMag
                if (rel > maxRelErr) maxRelErr = rel
            }
        }
        val rmsRelErr = sqrt(sumSqErr / sumSqRef)
        println("SPIKE-C2a-3 FFT: rmsRelErr=$rmsRelErr maxRelErr=$maxRelErr")
        assertTrue("RMS relative error FFT vs DFT terlalu besar: $rmsRelErr", rmsRelErr < 1e-5)
    }

    private fun expectedPeakMelBand(freqHz: Double): Int {
        val fb = LogMelSpectrogram.melFilterbank()
        val bin = (freqHz * LogMelSpectrogram.N_FFT / LogMelSpectrogram.TARGET_SAMPLE_RATE).roundToInt()
        var bestMel = 0
        var bestW = -1.0f
        for (m in 0 until LogMelSpectrogram.N_MELS) {
            val w = fb[bin * LogMelSpectrogram.N_MELS + m]
            if (w > bestW) {
                bestW = w
                bestMel = m
            }
        }
        return bestMel
    }

    private fun dominantMelBand(spec: FloatArray, frameIdx: Int): Int {
        val offset = frameIdx * LogMelSpectrogram.N_MELS
        var bestMel = 0
        var bestVal = Float.NEGATIVE_INFINITY
        for (m in 0 until LogMelSpectrogram.N_MELS) {
            val v = spec[offset + m]
            if (v > bestVal) {
                bestVal = v
                bestMel = m
            }
        }
        return bestMel
    }

    @Test
    fun pureTones_440HzAnd4000Hz_peakInExpectedMelBand() {
        val sr = LogMelSpectrogram.TARGET_SAMPLE_RATE
        val n = sr // 1 second
        val midFrame = (n / LogMelSpectrogram.HOP_LENGTH + 1) / 2

        val tone440 = FloatArray(n) { i -> sin(2.0 * PI * 440.0 * i / sr).toFloat() }
        val spec440 = LogMelSpectrogram.compute(tone440)
        val peak440 = dominantMelBand(spec440, midFrame)
        val expected440 = expectedPeakMelBand(440.0)

        val tone4000 = FloatArray(n) { i -> sin(2.0 * PI * 4000.0 * i / sr).toFloat() }
        val spec4000 = LogMelSpectrogram.compute(tone4000)
        val peak4000 = dominantMelBand(spec4000, midFrame)
        val expected4000 = expectedPeakMelBand(4000.0)

        println("SPIKE-C2a-3 TONES: 440Hz peak=$peak440 (expected=$expected440), 4000Hz peak=$peak4000 (expected=$expected4000)")
        assertTrue("440 Hz peak mel $peak440 harus dekat $expected440", abs(peak440 - expected440) <= 1)
        assertTrue("4000 Hz peak mel $peak4000 harus dekat $expected4000", abs(peak4000 - expected4000) <= 1)
    }

    @Test
    fun resampler_48kTo22050_preserves1kHz_attenuates15kHz_andChecksLength() {
        val srcRate = 48000
        val n = srcRate // 1 second
        val expectedLen = (n.toDouble() * 22050.0 / srcRate).roundToInt()

        // 1 kHz tone
        val in1k = FloatArray(n) { i -> sin(2.0 * PI * 1000.0 * i / srcRate).toFloat() }
        val out1k = LogMelSpectrogram.resampleTo22050(in1k, srcRate)
        assertTrue(
            "Panjang keluaran ${out1k.size} harus = $expectedLen +/- 1",
            abs(out1k.size - expectedLen) <= 1
        )

        // Estimate frequency via positive-going zero-crossings in steady middle region
        val start = 1000
        val end = out1k.size - 1000
        var crossings = 0
        for (i in start + 1 until end) {
            if (out1k[i - 1] <= 0.0f && out1k[i] > 0.0f) crossings++
        }
        val measuredFreq = crossings * 22050.0 / (end - start)

        // 15 kHz tone (above 11.025 kHz target Nyquist)
        val in15k = FloatArray(n) { i -> sin(2.0 * PI * 15000.0 * i / srcRate).toFloat() }
        val out15k = LogMelSpectrogram.resampleTo22050(in15k, srcRate)
        var maxAmp15k = 0.0f
        for (i in start until end) {
            val a = abs(out15k[i])
            if (a > maxAmp15k) maxAmp15k = a
        }

        // Also test 44100 -> 22050 length
        val in44k = FloatArray(44100) { i -> sin(2.0 * PI * 1000.0 * i / 44100.0).toFloat() }
        val out44k = LogMelSpectrogram.resampleTo22050(in44k, 44100)

        println(
            "SPIKE-C2a-3 RESAMPLE: len48k=${out1k.size} (expected=$expectedLen) " +
                "freq1k=${"%.2f".format(measuredFreq)}Hz maxAmp15k=$maxAmp15k len44k=${out44k.size}"
        )
        assertEquals("Frekuensi 1 kHz setelah resample harus ~1000 Hz", 1000.0, measuredFreq, 5.0)
        assertTrue("Nada 15 kHz harus teredam kuat (< 0.05), didapat $maxAmp15k", maxAmp15k < 0.05f)
        assertTrue("Panjang 44100->22050 harus = 22050 +/- 1", abs(out44k.size - 22050) <= 1)
    }

    @Test
    fun frameCountAndFiniteness_matchesFormula() {
        val lengths = listOf(1, 440, 441, 442, 22050, 22050 * 3 + 123)
        for (n in lengths) {
            val audio = FloatArray(n) { i -> sin(2.0 * PI * 440.0 * i / 22050.0).toFloat() }
            val spec = LogMelSpectrogram.compute(audio)
            val expectedFrames = n / 441 + 1
            assertEquals("Jumlah frame untuk N=$n", expectedFrames * 128, spec.size)
            for (v in spec) {
                assertTrue("Semua nilai log-mel harus finite, ditemukan $v", v.isFinite())
            }
        }
        assertEquals(0, LogMelSpectrogram.compute(FloatArray(0)).size)
    }

    @Test
    fun scale_1kHzSineAmplitude1_matchesManualCalculation() {
        /*
         * Perhitungan manual untuk sinus amplitudo A = 1.0 pada f = 1000 Hz, sr = 22050 Hz:
         * 1. Panjang FFT N = 1024, hop = 441, jendela Hann periodik w[n] = 0.5*(1 - cos(2*pi*n/N)).
         * 2. Frekuensi bin k0 = 1000 * 1024 / 22050 = 46.439909.
         * 3. Untuk sinus A*sin(2*pi*f*t), magnitudo spektrum komponen positif (sebelum jendela)
         *    adalah (A * N / 2) = 512.0. Dengan normalisasi "frame_length" (dibagi sqrt(1024) = 32),
         *    skala dasar menjadi 512 / 32 = 16.0.
         * 4. Respons jendela Hann pada jarak bin d = k - k0 adalah:
         *    H(d) = 0.5*sinc(d) + 0.25*sinc(d-1)*(-1) + 0.25*sinc(d+1)*(-1) (dengan fase Dirichlet):
         *    |H(d)| = |0.5 * sin(pi*d)/(pi*d) - 0.25 * sin(pi*d)/(pi*(d-1)) - 0.25 * sin(pi*d)/(pi*(d+1))|
         *    - Bin 46 (d = -0.439909): |H| ≈ 0.4408 -> mag[46] ≈ 16.0 * 0.4408 = 7.053
         *    - Bin 47 (d = +0.560091): |H| ≈ 0.4063 -> mag[47] ≈ 16.0 * 0.4063 = 6.501
         *    - Bin 45 (d = -1.439909): |H| ≈ 0.0680 -> mag[45] ≈ 16.0 * 0.0680 = 1.088
         *    - Bin 48 (d = +1.560091): |H| ≈ 0.0454 -> mag[48] ≈ 16.0 * 0.0454 = 0.726
         * 5. Kalikan mag[k] dengan bobot filterbank mel Slaney pada pita puncak m*, jumlahkan,
         *    lalu hitung log1p(1000 * E) = ln(1 + 1000 * E) ≈ 8.8 - 9.1.
         */
        val sr = LogMelSpectrogram.TARGET_SAMPLE_RATE
        val n = sr // 1 second
        val sine1k = FloatArray(n) { i -> sin(2.0 * PI * 1000.0 * i / sr).toFloat() }
        val spec = LogMelSpectrogram.compute(sine1k)

        val midFrame = (n / LogMelSpectrogram.HOP_LENGTH + 1) / 2
        val peakBand = dominantMelBand(spec, midFrame)
        val measuredLogMel = spec[midFrame * LogMelSpectrogram.N_MELS + peakBand]

        // Manual formula evaluation for bins 45..48 using Hann Dirichlet kernel
        val k0 = 1000.0 * LogMelSpectrogram.N_FFT / sr
        val fb = LogMelSpectrogram.melFilterbank()
        var manualMelEnergy = 0.0
        for (bin in 44..49) {
            val d = bin - k0
            val kernel = if (abs(d) < 1e-9) {
                0.5
            } else {
                val s = sin(PI * d) / PI
                abs(0.5 * s / d - 0.25 * s / (d - 1.0) - 0.25 * s / (d + 1.0))
            }
            val mag = 16.0 * kernel
            manualMelEnergy += mag * fb[bin * LogMelSpectrogram.N_MELS + peakBand]
        }
        val manualLogMel = ln(1.0 + 1000.0 * manualMelEnergy).toFloat()

        println(
            "SPIKE-C2a-3 SCALE 1kHz: peakBand=$peakBand measured=$measuredLogMel " +
                "manual=$manualLogMel diff=${abs(measuredLogMel - manualLogMel)}"
        )
        assertEquals(
            "Nilai log-mel 1 kHz harus cocok dengan perhitungan manual",
            manualLogMel,
            measuredLogMel,
            0.05f
        )
    }

    @Test
    fun benchmark_compute300Seconds_jvmSpeed() {
        val sr = LogMelSpectrogram.TARGET_SAMPLE_RATE
        val seconds = 300
        val audio = FloatArray(sr * seconds) { i ->
            (0.5 * sin(2.0 * PI * 440.0 * i / sr) + 0.3 * sin(2.0 * PI * 1200.0 * i / sr)).toFloat()
        }

        // Warmup JIT
        LogMelSpectrogram.compute(audio.copyOf(sr * 5))

        val t0 = System.nanoTime()
        val out = LogMelSpectrogram.compute(audio)
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0

        val expectedFrames = audio.size / LogMelSpectrogram.HOP_LENGTH + 1
        assertEquals(expectedFrames * LogMelSpectrogram.N_MELS, out.size)
        println("SPIKE-C2a-3 BENCHMARK 300s (JVM): frames=$expectedFrames timeMs=${"%.2f".format(elapsedMs)}")
    }
}
