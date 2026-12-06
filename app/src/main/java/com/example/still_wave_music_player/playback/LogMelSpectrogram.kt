package com.example.still_wave_music_player.playback

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Clean-room audio-to-log-mel spectrogram converter for Beat This! (CPJKU/beat_this).
 * Pure Kotlin, no Android dependencies, no external FFT libraries.
 *
 * Official torchaudio specification:
 * - sample_rate = 22050 Hz (mono)
 * - n_fft = 1024, win_length = 1024, hop_length = 441
 * - Periodic Hann window
 * - center = True, pad_mode = "reflect" (pad = 512 on both sides)
 * - normalized = "frame_length" (STFT divided by sqrt(n_fft) = 32)
 * - power = 1 (magnitude)
 * - n_mels = 128, f_min = 30 Hz, f_max = 11000 Hz, mel_scale = "slaney", norm = None
 * - Output transform: ln(1 + 1000 * mel), transposed to (frame, 128)
 */
object LogMelSpectrogram {

    const val TARGET_SAMPLE_RATE = 22050
    const val N_FFT = 1024
    const val HOP_LENGTH = 441
    const val N_MELS = 128
    const val N_STFT = N_FFT / 2 + 1 // 513
    const val F_MIN = 30.0f
    const val F_MAX = 11000.0f

    internal const val PAD_SIZE = N_FFT / 2 // 512
    internal const val INV_SQRT_NFFT = 1.0f / 32.0f // 1 / sqrt(1024)

    // Slaney mel scale constants (matching torchaudio.functional.melscale_fbanks)
    private const val SLANEY_F_SP = 200.0 / 3.0
    private const val SLANEY_MIN_LOG_HZ = 1000.0
    private const val SLANEY_MIN_LOG_MEL = SLANEY_MIN_LOG_HZ / SLANEY_F_SP // 15.0
    private val SLANEY_LOG_STEP = ln(6.4) / 27.0

    // Periodic Hann window of length N_FFT
    internal val hannWindow: FloatArray = FloatArray(N_FFT) { n ->
        (0.5 * (1.0 - cos(2.0 * PI * n / N_FFT))).toFloat()
    }

    // Precomputed FFT bit-reversal table and twiddle factors for N_FFT = 1024
    private val bitRevTable: IntArray = IntArray(N_FFT).apply {
        val bits = 10 // log2(1024)
        for (i in 0 until N_FFT) {
            var rev = 0
            var x = i
            for (b in 0 until bits) {
                rev = (rev shl 1) or (x and 1)
                x = x ushr 1
            }
            this[i] = rev
        }
    }

    private val twiddleCos: FloatArray = FloatArray(N_FFT / 2) { k ->
        cos(-2.0 * PI * k / N_FFT).toFloat()
    }

    private val twiddleSin: FloatArray = FloatArray(N_FFT / 2) { k ->
        sin(-2.0 * PI * k / N_FFT).toFloat()
    }

    /**
     * Sparse representation of the mel filterbank: for each mel band m in 0..127,
     * only bins [startBin[m], endBin[m]) have non-zero weights stored contiguously in [weights].
     */
    class SparseMelFilterbank(
        val startBin: IntArray,
        val endBin: IntArray,
        val offsets: IntArray,
        val weights: FloatArray
    )

    private val defaultDenseFilterbank: FloatArray by lazy { buildMelFilterbank(F_MAX) }
    internal val defaultSparseFilterbank: SparseMelFilterbank by lazy {
        buildSparseFilterbank(defaultDenseFilterbank)
    }

    internal class PolyphaseTable(
        val upFactor: Int,
        val downFactor: Int,
        val halfTaps: Int,
        val tapsPerPhase: Int,
        val coeffs: FloatArray
    )

    internal val poly48kTo22050: PolyphaseTable by lazy {
        buildPolyphaseTable(upFactor = 147, downFactor = 320, halfZeroCrossings = 16)
    }

    internal val poly44100To22050: PolyphaseTable by lazy {
        buildPolyphaseTable(upFactor = 1, downFactor = 2, halfZeroCrossings = 16)
    }

    /**
     * Resamples mono audio from [srcRate] Hz to 22050 Hz using a windowed-sinc
     * polyphase anti-aliasing filter.
     */
    fun resampleTo22050(mono: FloatArray, srcRate: Int): FloatArray {
        require(srcRate > 0) { "srcRate must be positive, got $srcRate" }
        if (mono.isEmpty()) return FloatArray(0)
        if (srcRate == TARGET_SAMPLE_RATE) return mono.copyOf()

        val outLen = (mono.size.toDouble() * TARGET_SAMPLE_RATE / srcRate).roundToInt()
        if (outLen <= 0) return FloatArray(0)

        return when (srcRate) {
            48000 -> resamplePolyphase(mono, outLen, poly48kTo22050)
            44100 -> resamplePolyphase(mono, outLen, poly44100To22050)
            else -> {
                val g = gcd(TARGET_SAMPLE_RATE, srcRate)
                val up = TARGET_SAMPLE_RATE / g
                val down = srcRate / g
                if (up <= 512) {
                    val table = buildPolyphaseTable(up, down, halfZeroCrossings = 16)
                    resamplePolyphase(mono, outLen, table)
                } else {
                    resampleDirectSinc(mono, srcRate, outLen)
                }
            }
        }
    }

    internal fun gcd(a: Int, b: Int): Int {
        var x = a
        var y = b
        while (y != 0) {
            val t = x % y
            x = y
            y = t
        }
        return x
    }

    internal fun buildPolyphaseTable(
        upFactor: Int,
        downFactor: Int,
        halfZeroCrossings: Int
    ): PolyphaseTable {
        val ratio = upFactor.toDouble() / downFactor.toDouble()
        val cutoff = if (ratio < 1.0) 0.90 * ratio else 0.95
        val halfTaps = if (ratio < 1.0) {
            (halfZeroCrossings / cutoff).toInt().coerceAtLeast(halfZeroCrossings)
        } else {
            halfZeroCrossings
        }
        val tapsPerPhase = 2 * halfTaps + 1
        val coeffs = FloatArray(upFactor * tapsPerPhase)

        for (phase in 0 until upFactor) {
            val frac = phase.toDouble() / upFactor.toDouble()
            var sum = 0.0
            val base = phase * tapsPerPhase
            for (t in 0 until tapsPerPhase) {
                val k = t - halfTaps
                val x = k.toDouble() - frac
                val u = x * cutoff
                val sinc = if (kotlin.math.abs(u) < 1e-12) 1.0 else sin(PI * u) / (PI * u)
                val wPos = (x + halfTaps + 0.5) / (2.0 * halfTaps + 1.0)
                val window = if (wPos in 0.0..1.0) {
                    0.42 - 0.5 * cos(2.0 * PI * wPos) + 0.08 * cos(4.0 * PI * wPos)
                } else {
                    0.0
                }
                val c = sinc * window
                coeffs[base + t] = c.toFloat()
                sum += c
            }
            if (sum != 0.0) {
                val invSum = (1.0 / sum).toFloat()
                for (t in 0 until tapsPerPhase) {
                    coeffs[base + t] *= invSum
                }
            }
        }

        return PolyphaseTable(upFactor, downFactor, halfTaps, tapsPerPhase, coeffs)
    }

    private fun resamplePolyphase(
        mono: FloatArray,
        outLen: Int,
        table: PolyphaseTable
    ): FloatArray {
        val out = FloatArray(outLen)
        val n = mono.size
        val up = table.upFactor.toLong()
        val down = table.downFactor.toLong()
        val halfTaps = table.halfTaps
        val tapsPerPhase = table.tapsPerPhase
        val coeffs = table.coeffs

        for (i in 0 until outLen) {
            val pos = i.toLong() * down
            val inCenter = (pos / up).toInt()
            val phase = (pos % up).toInt()
            val base = phase * tapsPerPhase
            val startIn = inCenter - halfTaps

            var acc = 0.0f
            for (t in 0 until tapsPerPhase) {
                val idx = startIn + t
                if (idx in 0 until n) {
                    acc += mono[idx] * coeffs[base + t]
                }
            }
            out[i] = acc
        }
        return out
    }

    private fun resampleDirectSinc(
        mono: FloatArray,
        srcRate: Int,
        outLen: Int
    ): FloatArray {
        val out = FloatArray(outLen)
        val n = mono.size
        val ratio = TARGET_SAMPLE_RATE.toDouble() / srcRate.toDouble()
        val cutoff = if (ratio < 1.0) 0.90 * ratio else 0.95
        val halfTaps = if (ratio < 1.0) (16.0 / cutoff).toInt().coerceAtLeast(16) else 16
        val invRatio = srcRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()

        for (i in 0 until outLen) {
            val center = i * invRatio
            val inCenter = center.toInt()
            val start = max(0, inCenter - halfTaps)
            val end = min(n - 1, inCenter + halfTaps)
            var acc = 0.0
            var wSum = 0.0
            for (idx in start..end) {
                val x = idx - center
                val u = x * cutoff
                val sinc = if (kotlin.math.abs(u) < 1e-12) 1.0 else sin(PI * u) / (PI * u)
                val wPos = (x + halfTaps + 0.5) / (2.0 * halfTaps + 1.0)
                val window = if (wPos in 0.0..1.0) {
                    0.42 - 0.5 * cos(2.0 * PI * wPos) + 0.08 * cos(4.0 * PI * wPos)
                } else {
                    0.0
                }
                val w = sinc * window
                acc += mono[idx] * w
                wSum += w
            }
            out[i] = if (wSum != 0.0) (acc / wSum).toFloat() else 0.0f
        }
        return out
    }

    private fun hzToMelSlaney(freq: Double): Double {
        return if (freq >= SLANEY_MIN_LOG_HZ) {
            SLANEY_MIN_LOG_MEL + ln(freq / SLANEY_MIN_LOG_HZ) / SLANEY_LOG_STEP
        } else {
            freq / SLANEY_F_SP
        }
    }

    private fun melToHzSlaneyF32(mel: Float): Float {
        val fSp = (200.0 / 3.0).toFloat()
        val minLogHz = 1000.0f
        val minLogMel = 15.0f
        val logStep = (ln(6.4) / 27.0).toFloat()
        return if (mel >= minLogMel) {
            minLogHz * exp(logStep * (mel - minLogMel))
        } else {
            mel * fSp
        }
    }

    /**
     * Returns the dense mel filterbank of size 513 * 128 in row-major order [bin * 128 + mel],
     * matching torchaudio.functional.melscale_fbanks(513, 30, 11000, 128, 22050, norm=None, mel_scale="slaney").
     */
    fun melFilterbank(): FloatArray = defaultDenseFilterbank.copyOf()

    /**
     * Returns the sparse mel filterbank for fast matrix multiplication during [compute].
     */
    fun sparseMelFilterbank(): SparseMelFilterbank = defaultSparseFilterbank

    internal fun buildMelFilterbank(fMax: Float): FloatArray {
        val fb = FloatArray(N_STFT * N_MELS)
        val melMin = hzToMelSlaney(F_MIN.toDouble()).toFloat()
        val melMax = hzToMelSlaney(fMax.toDouble()).toFloat()

        val nPts = N_MELS + 2
        val melStep = (melMax - melMin) / (nPts - 1).toFloat()
        val fPts = FloatArray(nPts) { i ->
            val mel = if (i >= nPts / 2) {
                melMax - (nPts - 1 - i) * melStep
            } else {
                melMin + i * melStep
            }
            melToHzSlaneyF32(mel)
        }

        val halfSr = (TARGET_SAMPLE_RATE / 2).toFloat()
        val freqStep = halfSr / (N_STFT - 1).toFloat()
        val allFreqs = FloatArray(N_STFT) { bin ->
            if (bin == N_STFT - 1) halfSr else bin * freqStep
        }

        val fDiff = FloatArray(nPts - 1) { i -> fPts[i + 1] - fPts[i] }

        for (bin in 0 until N_STFT) {
            val freq = allFreqs[bin]
            val rowOffset = bin * N_MELS
            for (m in 0 until N_MELS) {
                val downSlope = (freq - fPts[m]) / fDiff[m]
                val upSlope = (fPts[m + 2] - freq) / fDiff[m + 1]
                fb[rowOffset + m] = max(0.0f, min(downSlope, upSlope))
            }
        }
        return fb
    }

    internal fun buildSparseFilterbank(dense: FloatArray): SparseMelFilterbank {
        val startBin = IntArray(N_MELS)
        val endBin = IntArray(N_MELS)
        val offsets = IntArray(N_MELS + 1)

        var totalNonZero = 0
        for (m in 0 until N_MELS) {
            var first = -1
            var last = -1
            for (bin in 0 until N_STFT) {
                if (dense[bin * N_MELS + m] > 0.0f) {
                    if (first == -1) first = bin
                    last = bin
                }
            }
            if (first == -1) {
                startBin[m] = 0
                endBin[m] = 0
            } else {
                startBin[m] = first
                endBin[m] = last + 1
                totalNonZero += (last + 1 - first)
            }
            offsets[m + 1] = totalNonZero
        }

        val weights = FloatArray(totalNonZero)
        for (m in 0 until N_MELS) {
            val s = startBin[m]
            val e = endBin[m]
            var dst = offsets[m]
            for (bin in s until e) {
                weights[dst++] = dense[bin * N_MELS + m]
            }
        }

        return SparseMelFilterbank(startBin, endBin, offsets, weights)
    }

    /**
     * In-place clean-room radix-2 Cooley-Tukey FFT for length [N_FFT] = 1024.
     */
    internal fun fftRadix2(re: FloatArray, im: FloatArray) {
        for (i in 0 until N_FFT) {
            val j = bitRevTable[i]
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }

        var halfLen = 1
        while (halfLen < N_FFT) {
            val len = halfLen shl 1
            val step = N_FFT / len
            var i = 0
            while (i < N_FFT) {
                var twIdx = 0
                for (k in 0 until halfLen) {
                    val wr = twiddleCos[twIdx]
                    val wi = twiddleSin[twIdx]
                    val evenIdx = i + k
                    val oddIdx = evenIdx + halfLen
                    val or = re[oddIdx]
                    val oi = im[oddIdx]
                    val tr = wr * or - wi * oi
                    val ti = wr * oi + wi * or
                    re[oddIdx] = re[evenIdx] - tr
                    im[oddIdx] = im[evenIdx] - ti
                    re[evenIdx] += tr
                    im[evenIdx] += ti
                    twIdx += step
                }
                i += len
            }
            halfLen = len
        }
    }

    private fun reflectSample(mono: FloatArray, paddedIndex: Int): Float {
        val n = mono.size
        if (n == 1) return mono[0]
        var idx = paddedIndex - PAD_SIZE
        val period = 2 * (n - 1)
        if (idx < 0 || idx >= n) {
            idx = ((idx % period) + period) % period
            if (idx >= n) {
                idx = period - idx
            }
        }
        return mono[idx]
    }

    /**
     * Computes log-mel spectrogram from 22050 Hz mono audio.
     *
     * @param mono22050 Mono waveform at 22050 Hz.
     * @return Flattened float array of shape [numFrames * 128], row-major by frame,
     *         where numFrames = floor(mono22050.size / 441) + 1 (or 0 if empty).
     */
    fun compute(mono22050: FloatArray): FloatArray {
        val n = mono22050.size
        if (n == 0) return FloatArray(0)

        val numFrames = n / HOP_LENGTH + 1
        val out = FloatArray(numFrames * N_MELS)

        val sparse = defaultSparseFilterbank
        val startBin = sparse.startBin
        val endBin = sparse.endBin
        val offsets = sparse.offsets
        val weights = sparse.weights

        val re = FloatArray(N_FFT)
        val im = FloatArray(N_FFT)
        val mag = FloatArray(N_STFT)

        for (frame in 0 until numFrames) {
            val frameStart = frame * HOP_LENGTH

            if (frameStart >= PAD_SIZE && frameStart + N_FFT <= n + PAD_SIZE) {
                val srcStart = frameStart - PAD_SIZE
                for (i in 0 until N_FFT) {
                    re[i] = mono22050[srcStart + i] * hannWindow[i]
                    im[i] = 0.0f
                }
            } else {
                for (i in 0 until N_FFT) {
                    re[i] = reflectSample(mono22050, frameStart + i) * hannWindow[i]
                    im[i] = 0.0f
                }
            }

            fftRadix2(re, im)

            for (bin in 0 until N_STFT) {
                val r = re[bin]
                val j = im[bin]
                mag[bin] = sqrt(r * r + j * j) * INV_SQRT_NFFT
            }

            val outOffset = frame * N_MELS
            for (m in 0 until N_MELS) {
                val s = startBin[m]
                val e = endBin[m]
                var wIdx = offsets[m]
                var sum = 0.0f
                for (bin in s until e) {
                    sum += mag[bin] * weights[wIdx++]
                }
                out[outOffset + m] = ln(1.0f + 1000.0f * sum)
            }
        }

        return out
    }
}

/**
 * Streaming polyphase resampler to 22050 Hz.
 * Produces output identical to [LogMelSpectrogram.resampleTo22050] while keeping only
 * a bounded sliding window of input samples in memory.
 */
class StreamingResampler(val srcRate: Int) {

    private val table: LogMelSpectrogram.PolyphaseTable?
    private val isPassthrough: Boolean = (srcRate == LogMelSpectrogram.TARGET_SAMPLE_RATE)

    private var buf = FloatArray(0)
    private var bufLen = 0
    private var bufStartIdx: Long = 0L
    private var totalInputSeen: Long = 0L
    private var nextOutIdx: Long = 0L
    private var finished = false

    var maxBufferedSamples: Int = 0
        private set

    val bufferedSamples: Int
        get() = bufLen

    init {
        require(srcRate > 0) { "srcRate harus positif, didapat $srcRate" }
        table = when (srcRate) {
            LogMelSpectrogram.TARGET_SAMPLE_RATE -> null
            48000 -> LogMelSpectrogram.poly48kTo22050
            44100 -> LogMelSpectrogram.poly44100To22050
            else -> {
                val g = LogMelSpectrogram.gcd(LogMelSpectrogram.TARGET_SAMPLE_RATE, srcRate)
                val up = LogMelSpectrogram.TARGET_SAMPLE_RATE / g
                val down = srcRate / g
                if (up > 512) {
                    throw IllegalArgumentException(
                        "srcRate=$srcRate tidak didukung oleh StreamingResampler (faktor up=$up > 512)"
                    )
                }
                LogMelSpectrogram.buildPolyphaseTable(up, down, halfZeroCrossings = 16)
            }
        }
        if (table != null) {
            buf = FloatArray(table.tapsPerPhase + SLICE_SIZE)
        }
    }

    fun process(input: FloatArray): FloatArray {
        check(!finished) { "StreamingResampler sudah finish()" }
        if (input.isEmpty()) return FloatArray(0)
        if (isPassthrough) {
            totalInputSeen += input.size
            return input.copyOf()
        }

        val tbl = table!!
        if (input.size <= SLICE_SIZE) {
            return processSlice(input, 0, input.size, tbl)
        }

        val chunks = ArrayList<FloatArray>((input.size / SLICE_SIZE) + 1)
        var totalOut = 0
        var offset = 0
        while (offset < input.size) {
            val len = min(SLICE_SIZE, input.size - offset)
            val part = processSlice(input, offset, len, tbl)
            if (part.isNotEmpty()) {
                chunks.add(part)
                totalOut += part.size
            }
            offset += len
        }
        if (totalOut == 0) return FloatArray(0)
        val merged = FloatArray(totalOut)
        var dst = 0
        for (c in chunks) {
            c.copyInto(merged, dst)
            dst += c.size
        }
        return merged
    }

    private fun processSlice(
        input: FloatArray,
        offset: Int,
        len: Int,
        tbl: LogMelSpectrogram.PolyphaseTable
    ): FloatArray {
        ensureBufCapacity(bufLen + len)
        input.copyInto(buf, bufLen, offset, offset + len)
        bufLen += len
        totalInputSeen += len
        if (bufLen > maxBufferedSamples) maxBufferedSamples = bufLen

        val up = tbl.upFactor.toLong()
        val down = tbl.downFactor.toLong()
        val halfTaps = tbl.halfTaps.toLong()

        var readyCount = 0
        var probeIdx = nextOutIdx
        while (true) {
            val inCenter = (probeIdx * down) / up
            if (inCenter + halfTaps < totalInputSeen) {
                readyCount++
                probeIdx++
            } else {
                break
            }
        }

        val out = if (readyCount > 0) {
            FloatArray(readyCount) { k -> computeSample(nextOutIdx + k, tbl) }
        } else {
            FloatArray(0)
        }
        nextOutIdx += readyCount

        val nextCenter = (nextOutIdx * down) / up
        val keepFrom = max(bufStartIdx, nextCenter - halfTaps)
        discardBefore(keepFrom)
        return out
    }

    fun finish(): FloatArray {
        if (finished) return FloatArray(0)
        finished = true
        if (isPassthrough || totalInputSeen == 0L) {
            bufLen = 0
            return FloatArray(0)
        }

        val tbl = table!!
        val finalOutLen = (totalInputSeen.toDouble() * LogMelSpectrogram.TARGET_SAMPLE_RATE / srcRate).roundToInt().toLong()
        val remaining = (finalOutLen - nextOutIdx).toInt().coerceAtLeast(0)
        val out = if (remaining > 0) {
            FloatArray(remaining) { k -> computeSample(nextOutIdx + k, tbl) }
        } else {
            FloatArray(0)
        }
        nextOutIdx = finalOutLen
        bufLen = 0
        return out
    }

    private fun computeSample(outIdx: Long, tbl: LogMelSpectrogram.PolyphaseTable): Float {
        val up = tbl.upFactor.toLong()
        val down = tbl.downFactor.toLong()
        val pos = outIdx * down
        val inCenter = pos / up
        val phase = (pos % up).toInt()
        val base = phase * tbl.tapsPerPhase
        val startIn = inCenter - tbl.halfTaps
        val coeffs = tbl.coeffs
        val tapsPerPhase = tbl.tapsPerPhase

        var acc = 0.0f
        for (t in 0 until tapsPerPhase) {
            val globalIdx = startIn + t
            if (globalIdx in 0 until totalInputSeen) {
                val localIdx = (globalIdx - bufStartIdx).toInt()
                acc += buf[localIdx] * coeffs[base + t]
            }
        }
        return acc
    }

    private fun ensureBufCapacity(needed: Int) {
        if (needed <= buf.size) return
        buf = buf.copyOf(max(needed, buf.size * 2))
    }

    private fun discardBefore(keepFrom: Long) {
        val drop = (keepFrom - bufStartIdx).toInt()
        if (drop <= 0) return
        if (drop >= bufLen) {
            bufStartIdx = keepFrom
            bufLen = 0
        } else {
            buf.copyInto(buf, 0, drop, bufLen)
            bufLen -= drop
            bufStartIdx = keepFrom
        }
    }

    private companion object {
        private const val SLICE_SIZE = 1024
    }
}

/**
 * Streaming log-mel spectrogram converter (22050 Hz mono).
 * Produces output identical to [LogMelSpectrogram.compute] while keeping only
 * a bounded sliding window of O(N_FFT + slice) audio samples in memory.
 */
class StreamingLogMel {

    private var buf = FloatArray(LogMelSpectrogram.N_FFT + SLICE_SIZE)
    private var bufLen = 0
    private var bufStartIdx: Long = 0L
    private var totalSamplesSeen: Long = 0L
    private var nextFrame = 0
    private var finished = false

    private var outBuf = FloatArray(256 * LogMelSpectrogram.N_MELS)
    private var outSize = 0

    private val re = FloatArray(LogMelSpectrogram.N_FFT)
    private val im = FloatArray(LogMelSpectrogram.N_FFT)
    private val mag = FloatArray(LogMelSpectrogram.N_STFT)

    var maxBufferedSamples: Int = 0
        private set

    val bufferedSamples: Int
        get() = bufLen

    fun push(samples22050: FloatArray) {
        check(!finished) { "StreamingLogMel sudah finish()" }
        if (samples22050.isEmpty()) return

        var offset = 0
        while (offset < samples22050.size) {
            val len = min(SLICE_SIZE, samples22050.size - offset)
            pushSlice(samples22050, offset, len)
            offset += len
        }
    }

    private fun pushSlice(samples: FloatArray, offset: Int, len: Int) {
        ensureBufCapacity(bufLen + len)
        samples.copyInto(buf, bufLen, offset, offset + len)
        bufLen += len
        totalSamplesSeen += len
        if (bufLen > maxBufferedSamples) maxBufferedSamples = bufLen

        // Wait until totalSamplesSeen >= 513 so start reflection (512 samples) never wraps past end.
        if (totalSamplesSeen > LogMelSpectrogram.PAD_SIZE) {
            while (nextFrame.toLong() * LogMelSpectrogram.HOP_LENGTH + (LogMelSpectrogram.PAD_SIZE - 1) < totalSamplesSeen) {
                emitFrame(nextFrame, useEndReflection = false)
                nextFrame++
            }
        }

        val keepFrom = max(bufStartIdx, nextFrame.toLong() * LogMelSpectrogram.HOP_LENGTH - LogMelSpectrogram.PAD_SIZE)
        discardBefore(keepFrom)
    }

    fun finish() {
        if (finished) return
        finished = true
        if (totalSamplesSeen == 0L) {
            bufLen = 0
            return
        }

        val totalFrames = (totalSamplesSeen / LogMelSpectrogram.HOP_LENGTH).toInt() + 1
        while (nextFrame < totalFrames) {
            emitFrame(nextFrame, useEndReflection = true)
            nextFrame++
        }
        bufLen = 0
    }

    fun frames(): FloatArray = outBuf.copyOf(outSize)

    private fun emitFrame(frame: Int, useEndReflection: Boolean) {
        val frameStart = frame.toLong() * LogMelSpectrogram.HOP_LENGTH
        val n = totalSamplesSeen
        val hann = LogMelSpectrogram.hannWindow

        if (!useEndReflection && frameStart >= LogMelSpectrogram.PAD_SIZE && frameStart + LogMelSpectrogram.N_FFT <= n + LogMelSpectrogram.PAD_SIZE) {
            val localStart = (frameStart - LogMelSpectrogram.PAD_SIZE - bufStartIdx).toInt()
            for (i in 0 until LogMelSpectrogram.N_FFT) {
                re[i] = buf[localStart + i] * hann[i]
                im[i] = 0.0f
            }
        } else {
            for (i in 0 until LogMelSpectrogram.N_FFT) {
                re[i] = reflectSample(frameStart + i) * hann[i]
                im[i] = 0.0f
            }
        }

        LogMelSpectrogram.fftRadix2(re, im)

        for (bin in 0 until LogMelSpectrogram.N_STFT) {
            val r = re[bin]
            val j = im[bin]
            mag[bin] = sqrt(r * r + j * j) * LogMelSpectrogram.INV_SQRT_NFFT
        }

        ensureOutCapacity(outSize + LogMelSpectrogram.N_MELS)
        val sparse = LogMelSpectrogram.defaultSparseFilterbank
        val startBin = sparse.startBin
        val endBin = sparse.endBin
        val offsets = sparse.offsets
        val weights = sparse.weights

        for (m in 0 until LogMelSpectrogram.N_MELS) {
            val s = startBin[m]
            val e = endBin[m]
            var wIdx = offsets[m]
            var sum = 0.0f
            for (bin in s until e) {
                sum += mag[bin] * weights[wIdx++]
            }
            outBuf[outSize + m] = ln(1.0f + 1000.0f * sum)
        }
        outSize += LogMelSpectrogram.N_MELS
    }

    private fun reflectSample(paddedIndex: Long): Float {
        val n = totalSamplesSeen
        if (n == 1L) return buf[0]
        var idx = paddedIndex - LogMelSpectrogram.PAD_SIZE
        val period = 2L * (n - 1L)
        if (idx < 0L || idx >= n) {
            idx = ((idx % period) + period) % period
            if (idx >= n) {
                idx = period - idx
            }
        }
        return buf[(idx - bufStartIdx).toInt()]
    }

    private fun ensureBufCapacity(needed: Int) {
        if (needed <= buf.size) return
        buf = buf.copyOf(max(needed, buf.size * 2))
    }

    private fun ensureOutCapacity(needed: Int) {
        if (needed <= outBuf.size) return
        outBuf = outBuf.copyOf(max(needed, outBuf.size * 2))
    }

    private fun discardBefore(keepFrom: Long) {
        val drop = (keepFrom - bufStartIdx).toInt()
        if (drop <= 0) return
        if (drop >= bufLen) {
            bufStartIdx = keepFrom
            bufLen = 0
        } else {
            buf.copyInto(buf, 0, drop, bufLen)
            bufLen -= drop
            bufStartIdx = keepFrom
        }
    }

    private companion object {
        private const val SLICE_SIZE = 1024
    }
}
