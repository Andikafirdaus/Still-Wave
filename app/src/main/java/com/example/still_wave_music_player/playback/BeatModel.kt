package com.example.still_wave_music_player.playback

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.os.Debug
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * SPIKE-C2a-5 / C2a-6: Inferensi model Beat This! (small0.onnx) menggunakan HANYA varian B
 * (CPU arena off, memory pattern off, intra-op threads 2, SEQUENTIAL) pada jendela
 * tidak tumpang tindih 1500 frame.
 */
object BeatModel {
    const val DEBUG_DUMP = false
    private const val MODEL_ASSET_PATH = "beat_this/small0.onnx"
    const val WINDOW_FRAMES = 1500
    const val BEAT_CHUNK_FRAMES = 300
    const val MEL_BINS = 128

    data class StageMem(
        val nativeMB: Double,
        val javaMB: Double,
        val pssMB: Double
    )

    data class Result(
        val beatFrames: IntArray,
        val numFrames: Int,
        val windows: Int,
        val inferTimeMs: Long
    )

    data class ProbeResult(
        val kasus: String,
        val awalFrame: Int,
        val panjang: Int,
        val beatFrames: IntArray = IntArray(0),
        val error: String? = null,
        val inferMs: Long = 0L,
        val melStats: String? = null
    )

    data class Probe3Result(
        val model: String,
        val kasus: String,
        val inputName: String = "?",
        val beatFrames: IntArray = IntArray(0),
        val inferMs: Long = 0L,
        val error: String? = null
    )

    data class Probe4Chunk(
        val k: Int,
        val beatFrames: IntArray,
        val inferMs: Long
    )

    data class Probe4Result(
        val lengthL: Int,
        val chunks: List<Probe4Chunk> = emptyList(),
        val error: String? = null
    )

    fun snapshotMem(): StageMem {
        val nativeMB = Debug.getNativeHeapAllocatedSize() / (1024.0 * 1024.0)
        val rt = Runtime.getRuntime()
        val javaMB = (rt.totalMemory() - rt.freeMemory()) / (1024.0 * 1024.0)
        val memInfo = Debug.MemoryInfo()
        Debug.getMemoryInfo(memInfo)
        val pssMB = memInfo.totalPss / 1024.0
        return StageMem(nativeMB = nativeMB, javaMB = javaMB, pssMB = pssMB)
    }

    private fun createVariantBSession(env: OrtEnvironment, modelBytes: ByteArray): OrtSession {
        return OrtSession.SessionOptions().use { opts ->
            opts.setCPUArenaAllocator(false)
            opts.setMemoryPatternOptimization(false)
            opts.setIntraOpNumThreads(2)
            opts.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
            env.createSession(modelBytes, opts)
        }
    }

    /**
     * Menjalankan inferensi Beat This! pada [melFrames] ([numFrames] * 128) dalam potongan
     * tidak tumpang tindih sepanjang [BEAT_CHUNK_FRAMES] = 300 frame (potongan akhir diisi nol).
     * pickBeats dijalankan per potongan dan digabung menjadi frame absolut terurut.
     */
    fun analyze(
        context: Context,
        melFrames: FloatArray,
        numFrames: Int,
        isCancelled: () -> Boolean
    ): Result? {
        if (numFrames <= 0 || melFrames.size < numFrames * MEL_BINS) return null
        if (isCancelled()) return null

        val env = OrtEnvironment.getEnvironment()
        val modelBytes = context.assets.open(MODEL_ASSET_PATH).use { it.readBytes() }
        if (isCancelled()) return null

        var session: OrtSession? = null
        return try {
            session = createVariantBSession(env, modelBytes)
            val sess = session
            val inputName = if (sess.inputNames.contains("spectrogram")) {
                "spectrogram"
            } else {
                sess.inputNames.firstOrNull() ?: error("Model tidak memiliki input")
            }

            val chunkLen = BEAT_CHUNK_FRAMES
            val totalFloats = chunkLen * MEL_BINS
            val windowBuffer = FloatBuffer.allocate(totalFloats)
            val shape = longArrayOf(1L, chunkLen.toLong(), MEL_BINS.toLong())
            val chunkBeatLogits = FloatArray(chunkLen)
            val allBeatFrames = ArrayList<Int>()

            var totalInferMs = 0L
            var windows = 0
            var startFrame = 0

            while (startFrame < numFrames) {
                if (isCancelled()) return null

                val validFrames = min(chunkLen, numFrames - startFrame)
                val validFloats = validFrames * MEL_BINS

                windowBuffer.clear()
                windowBuffer.put(melFrames, startFrame * MEL_BINS, validFloats)
                for (i in validFloats until totalFloats) {
                    windowBuffer.put(0.0f)
                }
                windowBuffer.flip()

                OnnxTensor.createTensor(env, windowBuffer, shape).use { tensor ->
                    val inputs = mapOf(inputName to tensor)
                    val t0 = System.currentTimeMillis()
                    sess.run(inputs).use { outputs ->
                        totalInferMs += System.currentTimeMillis() - t0
                        val beatTensor = outputs.get("beat").orElse(null) as? OnnxTensor
                            ?: outputs[0] as OnnxTensor
                        beatTensor.floatBuffer.get(chunkBeatLogits, 0, chunkLen)
                    }
                }

                val localBeats = BeatPostprocessor.pickBeats(chunkBeatLogits)
                for (bf in localBeats) {
                    if (bf < validFrames) {
                        allBeatFrames.add(startFrame + bf)
                    }
                }

                windows++
                startFrame += chunkLen
            }

            val sortedBeats = allBeatFrames.toIntArray().apply { sort() }
            Result(
                beatFrames = sortedBeats,
                numFrames = numFrames,
                windows = windows,
                inferTimeMs = totalInferMs
            )
        } finally {
            runCatching { session?.close() }
        }
    }

    /**
     * SPIKE-C2a-7 (diagnostik): menguji 6 variasi jendela pada S=6000 untuk membedakan
     * apakah "zona hidup" terikat pada awal jendela/panjang input atau isi musiknya.
     */
    fun debugProbe(
        context: Context,
        melFrames: FloatArray,
        numFrames: Int,
        isCancelled: () -> Boolean
    ): List<ProbeResult> {
        val startS = 6000
        if (!DEBUG_DUMP || numFrames < 8000 || melFrames.size < numFrames * MEL_BINS) {
            return emptyList()
        }
        if (isCancelled()) return emptyList()

        val env = OrtEnvironment.getEnvironment()
        val modelBytes = context.assets.open(MODEL_ASSET_PATH).use { it.readBytes() }
        if (isCancelled()) return emptyList()

        var session: OrtSession? = null
        val results = ArrayList<ProbeResult>(6)
        try {
            session = createVariantBSession(env, modelBytes)
            val sess = session
            val inputName = if (sess.inputNames.contains("spectrogram")) {
                "spectrogram"
            } else {
                sess.inputNames.firstOrNull() ?: error("Model tidak memiliki input")
            }

            fun runCase(kasus: String, awalFrame: Int, panjang: Int, fill: (FloatBuffer) -> Unit) {
                if (isCancelled()) return
                try {
                    val buf = FloatBuffer.allocate(panjang * MEL_BINS)
                    fill(buf)
                    buf.flip()
                    val shape = longArrayOf(1L, panjang.toLong(), MEL_BINS.toLong())
                    val beatLogits = FloatArray(panjang)
                    OnnxTensor.createTensor(env, buf, shape).use { tensor ->
                        sess.run(mapOf(inputName to tensor)).use { outputs ->
                            val beatTensor = outputs.get("beat").orElse(null) as? OnnxTensor
                                ?: outputs[0] as OnnxTensor
                            beatTensor.floatBuffer.get(beatLogits, 0, panjang)
                        }
                    }
                    val peaks = BeatPostprocessor.pickBeats(beatLogits)
                    results.add(ProbeResult(kasus = kasus, awalFrame = awalFrame, panjang = panjang, beatFrames = peaks))
                } catch (e: Throwable) {
                    results.add(
                        ProbeResult(
                            kasus = kasus,
                            awalFrame = awalFrame,
                            panjang = panjang,
                            error = e.message ?: e.javaClass.simpleName
                        )
                    )
                }
            }

            // 1. normal: [S, S+1500), panjang 1500
            runCase("normal", startS, 1500) { buf ->
                buf.put(melFrames, startS * MEL_BINS, 1500 * MEL_BINS)
            }
            // 2. geser375: [S+375, S+1875), panjang 1500
            runCase("geser375", startS + 375, 1500) { buf ->
                buf.put(melFrames, (startS + 375) * MEL_BINS, 1500 * MEL_BINS)
            }
            // 3. geser750: [S+750, S+2250), panjang 1500
            runCase("geser750", startS + 750, 1500) { buf ->
                buf.put(melFrames, (startS + 750) * MEL_BINS, 1500 * MEL_BINS)
            }
            // 4. pendek500: [S, S+500), bentuk [1, 500, 128]
            runCase("pendek500", startS, 500) { buf ->
                buf.put(melFrames, startS * MEL_BINS, 500 * MEL_BINS)
            }
            // 5. pendek1000: [S, S+1000), bentuk [1, 1000, 128]
            runCase("pendek1000", startS, 1000) { buf ->
                buf.put(melFrames, startS * MEL_BINS, 1000 * MEL_BINS)
            }
            // 6. padKiri: 600 frame nol, lalu mel [S, S+900) (total 1500)
            runCase("padKiri", startS, 1500) { buf ->
                val zeroFloats = 600 * MEL_BINS
                for (i in 0 until zeroFloats) buf.put(0.0f)
                buf.put(melFrames, startS * MEL_BINS, 900 * MEL_BINS)
            }
        } finally {
            runCatching { session?.close() }
        }
        return results
    }

    /**
     * SPIKE-C2a-8 (diagnostik): memisahkan apakah batas ~5.7 dtk berasal dari opsi ORT,
     * file model, atau data input, menggunakan S=6000 (1500 frame) + audio sintetis 120 BPM.
     */
    fun debugProbe2(
        context: Context,
        melFrames: FloatArray,
        numFrames: Int,
        isCancelled: () -> Boolean
    ): List<ProbeResult> {
        val startS = 6000
        val winLen = WINDOW_FRAMES
        if (!DEBUG_DUMP || numFrames < 8000 || melFrames.size < numFrames * MEL_BINS) {
            return emptyList()
        }
        if (isCancelled()) return emptyList()

        val env = OrtEnvironment.getEnvironment()
        val modelBytes = context.assets.open(MODEL_ASSET_PATH).use { it.readBytes() }
        if (isCancelled()) return emptyList()

        val results = ArrayList<ProbeResult>(5)
        val shape = longArrayOf(1L, winLen.toLong(), MEL_BINS.toLong())

        fun runSingleSessionCase(
            kasus: String,
            awalFrame: Int,
            melSlice: FloatArray,
            melOffset: Int,
            melStats: String? = null,
            sessionFactory: () -> OrtSession
        ) {
            if (isCancelled()) return
            var sess: OrtSession? = null
            try {
                sess = sessionFactory()
                val inputName = if (sess.inputNames.contains("spectrogram")) {
                    "spectrogram"
                } else {
                    sess.inputNames.firstOrNull() ?: error("Model tidak memiliki input")
                }
                val buf = FloatBuffer.allocate(winLen * MEL_BINS)
                buf.put(melSlice, melOffset, winLen * MEL_BINS)
                buf.flip()

                val beatLogits = FloatArray(winLen)
                var inferMs = 0L
                OnnxTensor.createTensor(env, buf, shape).use { tensor ->
                    val t0 = System.currentTimeMillis()
                    sess.run(mapOf(inputName to tensor)).use { outputs ->
                        inferMs = System.currentTimeMillis() - t0
                        val beatTensor = outputs.get("beat").orElse(null) as? OnnxTensor
                            ?: outputs[0] as OnnxTensor
                        beatTensor.floatBuffer.get(beatLogits, 0, winLen)
                    }
                }
                val peaks = BeatPostprocessor.pickBeats(beatLogits)
                results.add(
                    ProbeResult(
                        kasus = kasus,
                        awalFrame = awalFrame,
                        panjang = winLen,
                        beatFrames = peaks,
                        inferMs = inferMs,
                        melStats = melStats
                    )
                )
            } catch (e: Throwable) {
                results.add(
                    ProbeResult(
                        kasus = kasus,
                        awalFrame = awalFrame,
                        panjang = winLen,
                        error = e.message ?: e.javaClass.simpleName,
                        melStats = melStats
                    )
                )
            } finally {
                runCatching { sess?.close() }
            }
        }

        val realOffset = startS * MEL_BINS

        // 1. varianB: pembanding (sama dengan createVariantBSession)
        runSingleSessionCase("varianB", startS, melFrames, realOffset) {
            createVariantBSession(env, modelBytes)
        }

        // 2. bawaan: OrtSession.SessionOptions() tanpa pengaturan apa pun, tepat 1 inferensi lalu tutup.
        // Diagnostik sementara SPIKE-C2a-8 untuk menguji apakah batas 5.7 dtk berasal dari opsi ORT;
        // opsi bawaan TIDAK pernah dipakai di analisis normal.
        runSingleSessionCase("bawaan", startS, melFrames, realOffset) {
            OrtSession.SessionOptions().use { opts ->
                env.createSession(modelBytes, opts)
            }
        }

        // 3. tanpaOptimasi: varian B + NO_OPT
        runSingleSessionCase("tanpaOptimasi", startS, melFrames, realOffset) {
            OrtSession.SessionOptions().use { opts ->
                opts.setCPUArenaAllocator(false)
                opts.setMemoryPatternOptimization(false)
                opts.setIntraOpNumThreads(2)
                opts.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
                opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.NO_OPT)
                env.createSession(modelBytes, opts)
            }
        }

        // 4. satuThread: varian B dengan intraOpNumThreads = 1
        runSingleSessionCase("satuThread", startS, melFrames, realOffset) {
            OrtSession.SessionOptions().use { opts ->
                opts.setCPUArenaAllocator(false)
                opts.setMemoryPatternOptimization(false)
                opts.setIntraOpNumThreads(1)
                opts.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
                env.createSession(modelBytes, opts)
            }
        }

        // 5. sintetis: klik 120 BPM 30 dtk @ 22050 Hz -> LogMelSpectrogram.compute -> 1500 frame pertama
        if (!isCancelled()) {
            try {
                val sr = LogMelSpectrogram.TARGET_SAMPLE_RATE
                val totalSamples = sr * 30 // 661500
                val audio = FloatArray(totalSamples)
                val clickSamples = (0.040 * sr).toInt() // 40 ms = 882 sampel
                for (k in 0 until 60) {
                    val startSample = (k * 0.5 * sr).toInt()
                    for (j in 0 until clickSamples) {
                        val idx = startSample + j
                        if (idx >= totalSamples) break
                        val t = j.toDouble() / sr
                        val sample = sin(2.0 * PI * 1000.0 * t) * exp(-t / 0.005) * 0.8 +
                            sin(2.0 * PI * 60.0 * t) * exp(-t / 0.03) * 0.8
                        audio[idx] += sample.toFloat()
                    }
                }
                val synthMel = LogMelSpectrogram.compute(audio)
                val synthFloats = winLen * MEL_BINS
                var sMin = Float.POSITIVE_INFINITY
                var sMax = Float.NEGATIVE_INFINITY
                var sSum = 0.0
                for (i in 0 until synthFloats) {
                    val v = synthMel[i]
                    if (v < sMin) sMin = v
                    if (v > sMax) sMax = v
                    sSum += v
                }
                val sMean = sSum / synthFloats
                val melStats = "min=${"%.2f".format(java.util.Locale.US, sMin)} " +
                    "max=${"%.2f".format(java.util.Locale.US, sMax)} " +
                    "rata=${"%.2f".format(java.util.Locale.US, sMean)}"

                runSingleSessionCase("sintetis", 0, synthMel, 0, melStats) {
                    createVariantBSession(env, modelBytes)
                }
            } catch (e: Throwable) {
                results.add(
                    ProbeResult(
                        kasus = "sintetis",
                        awalFrame = 0,
                        panjang = winLen,
                        error = e.message ?: e.javaClass.simpleName
                    )
                )
            }
        }

        return results
    }

    /**
     * SPIKE-C2a-9 (diagnostik): menguji model small1, small2, dan final0 dengan varian B
     * pada potongan normal [6000, 7500) dan geser750 [6750, 8250).
     */
    fun debugProbe3(
        context: Context,
        melFrames: FloatArray,
        numFrames: Int,
        isCancelled: () -> Boolean
    ): List<Probe3Result> {
        if (!DEBUG_DUMP || numFrames < 9000 || melFrames.size < numFrames * MEL_BINS) {
            return emptyList()
        }
        if (isCancelled()) return emptyList()

        val env = OrtEnvironment.getEnvironment()
        val winLen = WINDOW_FRAMES
        val shape = longArrayOf(1L, winLen.toLong(), MEL_BINS.toLong())
        val models = listOf("small1", "small2", "final0")
        val cases = listOf("normal" to 6000, "geser750" to 6750)
        val results = ArrayList<Probe3Result>(models.size * cases.size)

        for (modelName in models) {
            if (isCancelled()) break
            var session: OrtSession? = null
            try {
                var modelBytes: ByteArray? = context.assets.open("beat_this/$modelName.onnx").use { it.readBytes() }
                if (isCancelled()) break
                session = createVariantBSession(env, modelBytes!!)
                modelBytes = null
                val sess = session
                val inputName = if (sess.inputNames.contains("spectrogram")) {
                    "spectrogram"
                } else {
                    sess.inputNames.firstOrNull() ?: error("Model tidak memiliki input")
                }

                for ((kasus, startFrame) in cases) {
                    if (isCancelled()) break
                    try {
                        val buf = FloatBuffer.allocate(winLen * MEL_BINS)
                        buf.put(melFrames, startFrame * MEL_BINS, winLen * MEL_BINS)
                        buf.flip()

                        val beatLogits = FloatArray(winLen)
                        var inferMs = 0L
                        OnnxTensor.createTensor(env, buf, shape).use { tensor ->
                            val t0 = System.currentTimeMillis()
                            sess.run(mapOf(inputName to tensor)).use { outputs ->
                                inferMs = System.currentTimeMillis() - t0
                                val beatTensor = outputs.get("beat").orElse(null) as? OnnxTensor
                                    ?: outputs[0] as OnnxTensor
                                beatTensor.floatBuffer.get(beatLogits, 0, winLen)
                            }
                        }
                        val peaks = BeatPostprocessor.pickBeats(beatLogits)
                        results.add(
                            Probe3Result(
                                model = modelName,
                                kasus = kasus,
                                inputName = inputName,
                                beatFrames = peaks,
                                inferMs = inferMs
                            )
                        )
                    } catch (e: Throwable) {
                        results.add(
                            Probe3Result(
                                model = modelName,
                                kasus = kasus,
                                inputName = inputName,
                                error = e.message ?: e.javaClass.simpleName
                            )
                        )
                    }
                }
            } catch (e: Throwable) {
                val msg = e.message ?: e.javaClass.simpleName
                for ((kasus, _) in cases) {
                    results.add(Probe3Result(model = modelName, kasus = kasus, error = msg))
                }
            } finally {
                runCatching { session?.close() }
            }
        }

        return results
    }

    /**
     * SPIKE-C2a-10 (diagnostik): menguji potongan pendek berurutan L in [300, 250, 200, 150]
     * pada wilayah [6000, 7500) menggunakan satu session varian B model small0.onnx.
     */
    fun debugProbe4(
        context: Context,
        melFrames: FloatArray,
        numFrames: Int,
        isCancelled: () -> Boolean
    ): List<Probe4Result> {
        val regionStart = 6000
        val regionLen = 1500
        if (!DEBUG_DUMP || numFrames < 9000 || melFrames.size < numFrames * MEL_BINS) {
            return emptyList()
        }
        if (isCancelled()) return emptyList()

        val env = OrtEnvironment.getEnvironment()
        val modelBytes = context.assets.open(MODEL_ASSET_PATH).use { it.readBytes() }
        if (isCancelled()) return emptyList()

        val lengths = listOf(300, 250, 200, 150)
        val results = ArrayList<Probe4Result>(lengths.size)
        var session: OrtSession? = null

        try {
            session = createVariantBSession(env, modelBytes)
            val sess = session
            val inputName = if (sess.inputNames.contains("spectrogram")) {
                "spectrogram"
            } else {
                sess.inputNames.firstOrNull() ?: error("Model tidak memiliki input")
            }

            for (lenL in lengths) {
                if (isCancelled()) break
                try {
                    val numChunks = regionLen / lenL
                    val chunks = ArrayList<Probe4Chunk>(numChunks)
                    val shape = longArrayOf(1L, lenL.toLong(), MEL_BINS.toLong())
                    val buf = FloatBuffer.allocate(lenL * MEL_BINS)
                    val beatLogits = FloatArray(lenL)

                    for (k in 0 until numChunks) {
                        if (isCancelled()) break
                        val chunkStart = regionStart + k * lenL
                        buf.clear()
                        buf.put(melFrames, chunkStart * MEL_BINS, lenL * MEL_BINS)
                        buf.flip()

                        var inferMs = 0L
                        OnnxTensor.createTensor(env, buf, shape).use { tensor ->
                            val t0 = System.currentTimeMillis()
                            sess.run(mapOf(inputName to tensor)).use { outputs ->
                                inferMs = System.currentTimeMillis() - t0
                                val beatTensor = outputs.get("beat").orElse(null) as? OnnxTensor
                                    ?: outputs[0] as OnnxTensor
                                beatTensor.floatBuffer.get(beatLogits, 0, lenL)
                            }
                        }
                        val peaks = BeatPostprocessor.pickBeats(beatLogits)
                        chunks.add(Probe4Chunk(k = k, beatFrames = peaks, inferMs = inferMs))
                    }
                    results.add(Probe4Result(lengthL = lenL, chunks = chunks))
                } catch (e: Throwable) {
                    results.add(
                        Probe4Result(
                            lengthL = lenL,
                            error = e.message ?: e.javaClass.simpleName
                        )
                    )
                }
            }
        } catch (e: Throwable) {
            val msg = e.message ?: e.javaClass.simpleName
            for (lenL in lengths) {
                results.add(Probe4Result(lengthL = lenL, error = msg))
            }
        } finally {
            runCatching { session?.close() }
        }

        return results
    }
}
