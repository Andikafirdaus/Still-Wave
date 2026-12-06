package com.example.still_wave_music_player.playback

/**
 * Clean-room tempo estimator. Pure Kotlin, no Android/Log dependencies.
 *
 * Method (FIX2):
 * 1. Onset envelope = full-wave rectified difference (|db[i]-db[i-1]|),
 *    mean-subtracted. Full-wave keeps the envelope symmetric so the
 *    autocorrelation stays positive at period/harmonic lags.
 * 2. Autocorrelation over integer lags 1..maxLag (maxLag = 60/MIN_BPM/hop),
 *    each normalized by its term count. lag -> BPM = 60/(lag*hop).
 * 3. Pick the best lag in the 80-160 ideal range whose AC is positive; if
 *    none, fall back to the global strongest lag.
 * 4. Octave rule: if the chosen BPM is outside 80-160, look for a real local
 *    peak at the half/double lag and map into range only if that peak exists
 *    (a negative trough is NOT a valid octave candidate).
 * 5. Parabolic interpolation in the LAG domain (neighbors clamped to range).
 * 6. Confidence = globalMax(ac) / ac[0], a normalized 0..1 periodicity score.
 */
object TempoEstimator {

    data class TempoResult(val bpm: Double?, val confidence: Double)

    // Named constants
    private const val MIN_DATA_SECONDS = 20.0
    /**
     * Minimum normalized autocorrelation to accept a tempo estimate.
     * Measured from tests: pulsed curves produce 0.3-0.9, pure noise < 0.15.
     */
    private const val MIN_CONFIDENCE = 0.15
    private const val OCTAVE_MIN_RATIO = 0.80
    private const val MIN_BPM = 60.0
    private const val MAX_BPM = 200.0
    private const val IDEAL_MIN_BPM = 80.0
    private const val IDEAL_MAX_BPM = 160.0

    /**
     * Estimate tempo (BPM) from a per-frame volume curve.
     *
     * @param frameDb array of dB values (one per frame)
     * @param hopSeconds time between frames in seconds
     * @return TempoResult with bpm (null if indeterminate) and confidence (0..1)
     */
    fun estimateTempo(frameDb: FloatArray, hopSeconds: Double): TempoResult {
        val totalSeconds = frameDb.size * hopSeconds
        if (frameDb.size < 2 || hopSeconds <= 0.0 || totalSeconds < MIN_DATA_SECONDS) {
            return TempoResult(null, 0.0)
        }

        // (d) FIX: proper min/max initialization
        var minDb = Float.POSITIVE_INFINITY
        var maxDb = Float.NEGATIVE_INFINITY
        for (v in frameDb) {
            if (v < minDb) minDb = v
            if (v > maxDb) maxDb = v
        }
        if (maxDb - minDb < 0.5f) return TempoResult(null, 0.0)

        // 1. Onset envelope: full-wave rectified difference (|diff|),
        //    mean-subtracted. Full-wave rectification keeps the envelope
        //    symmetric so the autocorrelation stays strongly positive at all
        //    period/harmonic lags, including sub-80 BPM fundamentals whose
        //    octave (x2) must be detected.
        val onset = FloatArray(frameDb.size)
        for (i in 1 until frameDb.size) {
            val diff = frameDb[i] - frameDb[i - 1]
            onset[i] = kotlin.math.abs(diff)
        }
        var onsetMean = 0.0
        for (v in onset) onsetMean += v
        onsetMean /= onset.size
        for (i in onset.indices) onset[i] = onset[i] - onsetMean.toFloat()

        // 2. Autocorrelation over integer lags 1..maxLag.
        //    maxLag corresponds to MIN_BPM: lag = 60/(MIN_BPM * hop)
        val maxLag = ((60.0 / MIN_BPM) / hopSeconds).toInt()
        val minLag = ((60.0 / MAX_BPM) / hopSeconds).toInt().coerceAtLeast(1)
        if (maxLag <= minLag || maxLag >= onset.size) return TempoResult(null, 0.0)

        // ac[lag] = normalized autocorrelation at that lag (sum / count)
        val lagCount = maxLag + 1 // index 0..maxLag, lag 0 is unused (ac[0] computed separately)
        val ac = DoubleArray(lagCount)
        // ac[0] = variance (sum of onset^2 / n)
        var sumSq = 0.0
        for (v in onset) sumSq += v * v
        ac[0] = sumSq / onset.size

        for (lag in minLag..maxLag) {
            var sum = 0.0
            var count = 0
            for (i in 0 until onset.size - lag) {
                sum += onset[i] * onset[i + lag]
                count++
            }
            ac[lag] = if (count > 0) sum / count else 0.0
        }

        // 3. Find the best lag in the 80-160 BPM ideal range.
        //    A lag only qualifies if its AC is positive (a real peak, not a
        //    trough). Among qualifying lags, pick the highest AC. If none
        //    qualify, fall back to the global strongest peak.
        var chosenLag = -1
        var chosenStrength = Double.NEGATIVE_INFINITY
        var foundIdeal = false
        for (lag in minLag..maxLag) {
            val bpmAtLag = 60.0 / (lag * hopSeconds)
            if (bpmAtLag < IDEAL_MIN_BPM || bpmAtLag > IDEAL_MAX_BPM) continue
            if (ac[lag] > 0.0 && ac[lag] > chosenStrength) {
                chosenStrength = ac[lag]
                chosenLag = lag
                foundIdeal = true
            }
        }

        // If no positive lag in ideal range, use the global strongest peak.
        if (!foundIdeal) {
            for (lag in minLag..maxLag) {
                if (ac[lag] > chosenStrength) {
                    chosenStrength = ac[lag]
                    chosenLag = lag
                }
            }
        }
        if (chosenLag < 0 || chosenStrength <= 0.0) return TempoResult(null, 0.0)

        // 4. Octave rule: if the chosen BPM is outside 80-160, try to map
        //    to the ideal range using the peak list.
        val chosenBpm = 60.0 / (chosenLag * hopSeconds)
        if (chosenBpm !in IDEAL_MIN_BPM..IDEAL_MAX_BPM) {
            // Collect local peaks for octave mapping.
            data class Peak(val lag: Int, val strength: Double)
            val peaks = mutableListOf<Peak>()
            for (lag in minLag..maxLag) {
                val left = if (lag > minLag) ac[lag - 1] else Double.NEGATIVE_INFINITY
                val right = if (lag < maxLag) ac[lag + 1] else Double.NEGATIVE_INFINITY
                if (ac[lag] > left && ac[lag] >= right && ac[lag] > 0.0) {
                    peaks.add(Peak(lag, ac[lag]))
                }
            }
            // For octave mapping, accept the candidate only if it is a valid
            // local peak in the ideal range. A negative trough is rejected.
            // Find the nearest peak to the target lag, within +/-2 lags.
            fun nearestPeak(targetLag: Int): Peak? {
                for (d in 0..2) {
                    val lo = targetLag - d
                    val hi = targetLag + d
                    val candidates = peaks.filter { it.lag in lo..hi }
                    if (candidates.isNotEmpty()) return candidates.maxByOrNull { it.strength }
                }
                return null
            }

            if (chosenBpm > IDEAL_MAX_BPM) {
                val halfLag = chosenLag * 2
                if (halfLag in minLag..maxLag) {
                    val halfPeak = nearestPeak(halfLag)
                    if (halfPeak != null) {
                        val halfBpm = 60.0 / (halfPeak.lag * hopSeconds)
                        if (halfBpm in IDEAL_MIN_BPM..IDEAL_MAX_BPM) {
                            chosenLag = halfPeak.lag
                            chosenStrength = halfPeak.strength
                        }
                    }
                }
            } else if (chosenBpm < IDEAL_MIN_BPM) {
                val doubleLag = chosenLag / 2
                if (doubleLag in minLag..maxLag) {
                    val doublePeak = nearestPeak(doubleLag)
                    if (doublePeak != null) {
                        val doubleBpm = 60.0 / (doublePeak.lag * hopSeconds)
                        if (doubleBpm in IDEAL_MIN_BPM..IDEAL_MAX_BPM) {
                            chosenLag = doublePeak.lag
                            chosenStrength = doublePeak.strength
                        }
                    } else {
                        // No local peak at the exact double lag. Use the raw
                        // autocorrelation value if it's positive.
                        val rawBpm = 60.0 / (doubleLag * hopSeconds)
                        if (rawBpm in IDEAL_MIN_BPM..IDEAL_MAX_BPM && ac[doubleLag] > 0.0) {
                            chosenLag = doubleLag
                            chosenStrength = ac[doubleLag]
                        }
                    }
                }
            }
        }

        // 5. Parabolic interpolation in the LAG domain.
        //    Neighbors must be within [minLag, maxLag] to avoid using AC=0.
        val leftLag = chosenLag - 1
        val rightLag = chosenLag + 1
        val canInterp = leftLag >= minLag && rightLag <= maxLag
        val interpolatedLag = if (canInterp) {
            parabolicLag(leftLag, chosenLag, rightLag, ac, lagCount)
        } else {
            chosenLag.toDouble()
        }
        val resultBpm = 60.0 / (interpolatedLag * hopSeconds)

        // 6. Confidence = normalized autocorrelation at the GLOBAL strongest
        //    peak (not just the chosen one). This reflects overall periodicity.
        var globalMax = Double.NEGATIVE_INFINITY
        for (lag in minLag..maxLag) {
            if (ac[lag] > globalMax) globalMax = ac[lag]
        }
        val confidence = if (ac[0] > 0.0) (globalMax / ac[0]).coerceIn(0.0, 1.0) else 0.0
        if (confidence < MIN_CONFIDENCE) return TempoResult(null, confidence)

        return TempoResult(resultBpm.coerceIn(MIN_BPM, MAX_BPM), confidence)
    }

    /**
     * Parabolic interpolation in the lag domain.
     * @return interpolated lag (may be fractional), or [idx1] if degenerate.
     */
    private fun parabolicLag(
        idx0: Int,
        idx1: Int,
        idx2: Int,
        ac: DoubleArray,
        len: Int
    ): Double {
        if (idx0 < 0 || idx2 >= len) return idx1.toDouble()
        val y0 = ac[idx0]
        val y1 = ac[idx1]
        val y2 = ac[idx2]
        val denom = y0 - 2.0 * y1 + y2
        if (denom == 0.0) return idx1.toDouble()
        val delta = 0.5 * (y0 - y2) / denom
        if (delta < -1.0 || delta > 1.0) return idx1.toDouble()
        return idx1 + delta
    }

    /**
     * SPIKE-C1b: pure mono-mix of a chunk of interleaved PCM.
     *
     * @param pcm raw interleaved PCM bytes (little-endian), starting at [offset]
     *            with [size] bytes total
     * @param channels number of channels
     * @param bytesPerSample 2 (16-bit) or 4 (32-bit float)
     * @return the mono-mixed samples (sum of channels / channels) in [-1,1]
     */
    fun monoMix(
        pcm: java.nio.ByteBuffer,
        offset: Int,
        size: Int,
        channels: Int,
        bytesPerSample: Int
    ): DoubleArray {
        val ch = channels.coerceAtLeast(1)
        val frameBytes = ch * bytesPerSample
        if (frameBytes <= 0) return DoubleArray(0)
        val usableFrames = (size / frameBytes)
        val out = DoubleArray(usableFrames)
        if (usableFrames == 0) return out
        val dup = pcm.duplicate().order(java.nio.ByteOrder.LITTLE_ENDIAN)
        dup.position(offset.coerceAtLeast(0))
        dup.limit((offset + size).coerceAtMost(pcm.limit()))
        for (f in 0 until usableFrames) {
            var sum = 0.0
            for (c in 0 until ch) {
                sum += if (bytesPerSample == 4) {
                    dup.getFloat().toDouble()
                } else {
                    dup.getShort().toDouble() / Short.MAX_VALUE
                }
            }
            out[f] = sum / ch
        }
        return out
    }

    /**
     * SPIKE-C1b: pure frame-energy dB curve from mixed-mono PCM samples.
     *
     * @param monoSamples mixed-mono PCM samples in the range [-1.0, 1.0]
     * @param hopSamples number of samples per frame (e.g. 512)
     * @param sampleRate actual sample rate in Hz (used only to report hop)
     * @return a FloatArray of 10*log10(meanEnergy + eps) per full frame
     *         (partial trailing frame is dropped)
     */
    fun frameEnergyDb(
        monoSamples: DoubleArray,
        hopSamples: Int,
        sampleRate: Int
    ): FloatArray {
        if (hopSamples <= 0) return FloatArray(0)
        val epsilon = 1e-12
        val frameCount = monoSamples.size / hopSamples
        val db = FloatArray(frameCount)
        for (f in 0 until frameCount) {
            var sumSq = 0.0
            val base = f * hopSamples
            for (i in 0 until hopSamples) {
                val v = monoSamples[base + i]
                sumSq += v * v
            }
            val energy = sumSq / hopSamples
            val rms = Math.sqrt(energy)
            db[f] = (20.0 * Math.log10(rms.coerceAtLeast(1e-9))).toFloat()
        }
        return db
    }

    /**
     * SPIKE-C1b diagnostic: the [count] strongest LOCAL peaks of the autocorrelation
     * over the 60-200 BPM range, with normalized strength (ac[lag]/ac[0]).
     * Does not modify estimateTempo behavior; pure diagnostic helper.
     */
    data class PeakDiag(val bpm: Double, val normStrength: Double)

    fun topPeaks(
        frameDb: FloatArray,
        hopSeconds: Double,
        count: Int = 5
    ): List<PeakDiag> {
        val totalSeconds = frameDb.size * hopSeconds
        if (frameDb.size < 2 || hopSeconds <= 0.0 || totalSeconds < MIN_DATA_SECONDS) return emptyList()

        var minDb = Float.POSITIVE_INFINITY
        var maxDb = Float.NEGATIVE_INFINITY
        for (v in frameDb) {
            if (v < minDb) minDb = v
            if (v > maxDb) maxDb = v
        }
        if (maxDb - minDb < 0.5f) return emptyList()

        val onset = FloatArray(frameDb.size)
        for (i in 1 until frameDb.size) onset[i] = kotlin.math.abs(frameDb[i] - frameDb[i - 1])
        var onsetMean = 0.0
        for (v in onset) onsetMean += v
        onsetMean /= onset.size
        for (i in onset.indices) onset[i] = onset[i] - onsetMean.toFloat()

        val maxLag = ((60.0 / MIN_BPM) / hopSeconds).toInt()
        val minLag = ((60.0 / MAX_BPM) / hopSeconds).toInt().coerceAtLeast(1)
        if (maxLag <= minLag || maxLag >= onset.size) return emptyList()

        val ac = DoubleArray(maxLag + 1)
        var sumSq = 0.0
        for (v in onset) sumSq += v * v
        val ac0 = sumSq / onset.size
        for (lag in minLag..maxLag) {
            var s = 0.0; var c = 0
            for (i in 0 until onset.size - lag) { s += onset[i] * onset[i + lag]; c++ }
            ac[lag] = if (c > 0) s / c else 0.0
        }
        if (ac0 <= 0.0) return emptyList()

        // Collect local peaks in 60-200 range with normalized strength.
        val peaks = ArrayList<PeakDiag>()
        for (lag in minLag..maxLag) {
            val bpmAtLag = 60.0 / (lag * hopSeconds)
            if (bpmAtLag < MIN_BPM || bpmAtLag > MAX_BPM) continue
            val left = if (lag > minLag) ac[lag - 1] else Double.NEGATIVE_INFINITY
            val right = if (lag < maxLag) ac[lag + 1] else Double.NEGATIVE_INFINITY
            if (ac[lag] > left && ac[lag] >= right && ac[lag] > 0.0) {
                peaks.add(PeakDiag(bpmAtLag, ac[lag] / ac0))
            }
        }
        return peaks.sortedByDescending { it.normStrength }.take(count)
    }
}