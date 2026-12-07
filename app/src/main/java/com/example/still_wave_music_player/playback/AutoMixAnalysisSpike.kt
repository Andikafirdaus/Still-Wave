package com.example.still_wave_music_player.playback

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaCodec
import android.os.Process
import android.util.Log
import androidx.media3.common.C
import com.example.still_wave_music_player.data.remote.ResolvedStream
import com.example.still_wave_music_player.data.remote.YouTubeStreamResolver
import com.example.still_wave_music_player.together.ListenTogetherManager
import com.example.still_wave_music_player.utils.DevicePerformanceProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.log10
import kotlin.math.sqrt
import kotlin.math.abs
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import android.os.Looper
import android.os.Handler

/**
 * SPIKE-A: uji kelayakan unduh + decode lagu berikutnya di latar belakang.
 *
 * HANYA mengukur dan mencetak log. Tidak menyentuh pipeline audio, tidak
 * mengubah suara, tidak mengubah logika Auto Mix. Semua kegagalan dibungkus
 * try/catch dan tidak pernah mengganggu pemutaran.
 */
object AutoMixAnalysisSpike {
    private const val TAG = "MusikPlayer"
    const val SPIKE_A_ENABLED = true
    private const val RANGE_CHUNK_BYTES = 1L * 1024L * 1024L
    private const val LOG_PREFIX = "AUTOMIX SPIKE-A"

    /**
     * Eksperimen: jika true, selalu unduh dengan header Range per potongan 1 MB
     * (bukan unduhan penuh). Mode unduh penuh tetap ada di [downloadWithProgress]
     * sebagai opsi, dipilih lewat konstanta ini.
     */
    const val DOWNLOAD_MODE_RANGE = true
    const val SPIKE_B_ENABLED = true
    private const val ANALYSIS_VERSION = 4
    private const val OUTRO_THRESHOLD_6_DB = 6f
    private const val OUTRO_THRESHOLD_12_DB = 12f
    private const val WINDOW_MS = 100L
    private const val SMOOTH_WINDOWS = 10
    private const val SILENCE_DB = -50f
    private const val OUTRO_DROP_DB = 6f
    private const val MIN_OUTRO_MS = 1_500L

    internal data class AnalysisProfile(
        val videoId: String,
        val durationMs: Long,
        val smoothDbX10: List<Int>,
        val introEndMs: Long,
        /** Ambang ref-12 dB: akhir jendela terakhir yang masih >= ref-12. */
        val outroStartMs: Long,
        /** Ambang ref-6 dB (lebih cepat dari outroStartMs). Nilai utama untuk "outro tercapai". */
        val outroMulai6Ms: Long,
        val trailingSilenceMs: Long,
        val type: String,
        val beat: BeatProfile? = null
    )

    /** Ringkasan profil di memori untuk akses cepat tanpa baca file. */
    internal data class ProfileSummary(
        val videoId: String,
        val durationMs: Long,
        val trailingSilenceMs: Long,
        val outroMulai6Ms: Long,
        val type: String
    )

    private val profiles = ConcurrentHashMap<String, AnalysisProfile>()
    private val profileSummaries = ConcurrentHashMap<String, ProfileSummary>()
    private val introLogged = CopyOnWriteArraySet<String>()
    private val outroLogged = CopyOnWriteArraySet<String>()

    private var runningJob: Job? = null
    private var runningVideoId: String? = null
    private var currentFile: File? = null
    private var generation = 0L
    @Volatile
    private var cancelled = false
    private var cancelReason: String = ""
    @Volatile
    private var activeConn: HttpURLConnection? = null
    private val counter = java.util.concurrent.atomic.AtomicInteger(0)

    /**
     * Slot antrean satu request. Hanya ada satu pending request pada satu waktu.
     * SAAT_INI memiliki prioritas lebih tinggi dari BERIKUTNYA.
     */
    enum class SpikePriority { SAAT_INI, BERIKUTNYA }

    internal data class PendingRequest(
        val videoId: String,
        val priority: SpikePriority,
        val caller: String
    )

    /**
     * Satu slot antrean. Jika request baru dengan prioritas lebih tinggi datang,
     * request lama ditimpa. Jika request baru sama atau lebih rendah prioritas,
     * request lama dipertahankan.
     */
    private var pendingRequest: PendingRequest? = null

    /**
     * Keputusan murni: apakah [incoming] boleh menggantikan [current]?
     * - SAAT_INI menggantikan BERIKUTNYA
     * - BERIKUTNYA tidak menggantikan SAAT_INI
     * - VideoId sama: lewati
     * @return true jika [incoming] harus disimpan (timpa atau baru)
     */
    internal fun shouldQueueRequest(
        current: PendingRequest?,
        incoming: PendingRequest
    ): Boolean {
        if (current == null) return true
        if (incoming.videoId == current.videoId) return false // sudah ada yang sama
        return incoming.priority == SpikePriority.SAAT_INI &&
            current.priority == SpikePriority.BERIKUTNYA
    }

    /** JobContext per-jobs untuk FIX12. */
    private class JobContext(
        val generation: Long,
        val videoId: String,
        val file: File,
        @Volatile var conn: HttpURLConnection?
    )

    fun start(
        context: Context,
        nextVideoId: String,
        profile: DevicePerformanceProfile,
        remainingSecondsProvider: (() -> Double)? = null,
        caller: String = "tak dikenal",
        /** Prioritas antrean: SAAT_INI lebih tinggi dari BERIKUTNYA. */
        priority: SpikePriority = SpikePriority.BERIKUTNYA
    ) {
        if (!SPIKE_A_ENABLED) return
        if (profile != DevicePerformanceProfile.PENUH) {
            Log.d(TAG, "$LOG_PREFIX dilewati profil=$profile")
            return
        }
        if (SPIKE_B_ENABLED) {
            loadProfile(context = context, videoId = nextVideoId)?.let {
                profiles[nextVideoId] = it
                profileSummaries[nextVideoId] = it.toSummary()
                Log.d(TAG, "$LOG_PREFIX cache ada $nextVideoId")
                Log.d(
                    TAG,
                    "AUTOMIX SPIKE-B profil $nextVideoId " +
                        "durasi=${formatTime(it.durationMs)} " +
                        "senyapAkhir=${it.trailingSilenceMs} " +
                        "outroMulai6=${formatTime(it.outroMulai6Ms)} " +
                        "tipe=${it.type}"
                )
                logCacheHitBeat(nextVideoId, it.beat)
                return
            }
        }
        try {
            if (ListenTogetherManager.isConnected()) {
                Log.d(TAG, "$LOG_PREFIX dilewati listening together aktif")
                return
            }
            if (nextVideoId.isBlank()) {
                Log.d(TAG, "$LOG_PREFIX dilewati videoId kosong")
                return
            }
        } catch (e: Throwable) {
            Log.w(TAG, "$LOG_PREFIX cek gagal: ${e.message ?: e.javaClass.simpleName}")
        }

        val jobGeneration: Long
        val file: File
        val ctx: JobContext
        synchronized(this) {
            // Cegah job dobel untuk videoId yang sama secara atomik.
            if (runningJob?.isActive == true && runningVideoId == nextVideoId) {
                Log.d(TAG, "$LOG_PREFIX lewati: sudah berjalan $nextVideoId (dari $caller)")
                return
            }

            // Jika job lain sedang berjalan dengan id berbeda:
            // - JANGAN batalkan job aktif (serialisasi).
            // - Simpan request ke pendingRequest sesuai prioritas.
            // - SAAT_INI menggantikan BERIKUTNYA; BERIKUTNYA tidak menggantikan SAAT_INI.
            if (runningJob?.isActive == true && runningVideoId != null && runningVideoId != nextVideoId) {
                val incoming = PendingRequest(nextVideoId, priority, caller)
                if (shouldQueueRequest(pendingRequest, incoming)) {
                    val ditimpa = pendingRequest?.videoId
                    pendingRequest = incoming
                    if (ditimpa != null) {
                        Log.d(TAG, "$LOG_PREFIX antri: $nextVideoId (SAAT_INI) menimpa pending $ditimpa (dari $caller)")
                    } else {
                        Log.d(TAG, "$LOG_PREFIX antri: $nextVideoId menunggu $runningVideoId (dari $caller)")
                    }
                } else {
                    Log.d(TAG, "$LOG_PREFIX ditolak: $nextVideoId menunggu, job $runningVideoId masih berjalan, antrean penuh (dari $caller)")
                }
                return
            }

            // Job kosong → jalankan sekarang.
            generation += 1L
            jobGeneration = generation
            cancelReason = ""
            runningVideoId = nextVideoId
            file = File(context.cacheDir, "spike_a_${nextVideoId}_${counter.incrementAndGet()}.tmp")
            runCatching { if (file.exists()) file.delete() }
            currentFile = file
            cancelled = false
            // BUGFIX FIX12: JobContext per-job. Koneksi milik job ini,
            // bukan field bersama.
            ctx = JobContext(jobGeneration, nextVideoId, file, null)
            val s = CoroutineScope(Dispatchers.IO)
            runningJob = s.launch {
                try {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                    runSpike(context, ctx, remainingSecondsProvider, caller)
                } catch (e: CancellationException) {
                    // dibatalkan normal
                } catch (e: Throwable) {
                    Log.w(TAG, "$LOG_PREFIX terputus: ${e.message ?: e.javaClass.simpleName}")
                } finally {
                    // BUGFIX FIX12: putuskan HANYA koneksi milik job ini.
                    ctx.conn?.let { runCatching { it.disconnect() } }
                    var pendingToRun: PendingRequest? = null
                    // Sinkronkan field bersama HANYA jika job ini masih terkini.
                    // this@AutoMixAnalysisSpike: di dalam s.launch, `this` adalah
                    // coroutine, bukan objek AutoMixAnalysisSpike.
                    synchronized(this@AutoMixAnalysisSpike) {
                        if (generation == ctx.generation) {
                            activeConn = null
                            runningVideoId = null
                            runningJob = null
                            currentFile = null
                            cancelled = false
                            // TAHAP-1B-FIX1: ambil pendingRequest untuk dijalankan setelah
                            // job ini selesai. Diambil di dalam lock agar atomik.
                            pendingToRun = pendingRequest
                            if (pendingToRun != null) pendingRequest = null
                        }
                    }
                    runCatching { ctx.file.delete() }
                    s.cancel()
                    // Jalankan pendingRequest di luar lock. Menggunakan start() lagi
                    // tetapi sekarang runningJob sudah null sehingga langsung jalan.
                    // Jika start() berikutnya masuk ke antrean lagi (job baru lain
                    // sudah mulai), tidak ada rekursi karena pendingRequest sudah null.
                    pendingToRun?.let { p ->
                        kotlinx.coroutines.MainScope().launch(kotlinx.coroutines.Dispatchers.Main.immediate) {
                            Log.d(TAG, "$LOG_PREFIX mulai dari antrean: ${p.videoId} (prioritas=${p.priority})")
                            AutoMixAnalysisSpike.start(
                                context = context,
                                nextVideoId = p.videoId,
                                profile = DevicePerformanceProfile.PENUH,
                                remainingSecondsProvider = null,
                                caller = p.caller,
                                priority = p.priority
                            )
                        }
                    }
                }
            }
        }
    }

    fun cancel(reason: String = "transisi") {
        val cancelledId: String?
        val pendingId: String?
        synchronized(this) {
            cancelReason = reason
            cancelled = true
            cancelledId = runningVideoId
            runningJob?.cancel()
            pendingId = pendingRequest?.videoId
            pendingRequest = null
            // BUGFIX FIX11: tidak ada scope bersama yang dibatalkan.
            // Job dibatalkan via runningJob.cancel() saja.
        }
        activeConn?.let { runCatching { it.disconnect() } }
        activeConn = null
        currentFile?.let { runCatching { it.delete() } }
        currentFile = null
        Log.d(TAG, "$LOG_PREFIX batal: $reason id=${cancelledId ?: "?"} pending=${pendingId ?: "tidak ada"}")
    }

    /**
     * Batalkan job spike HANYA jika runningVideoId sama dengan [supersededId]
     * DAN [supersededId] TIDAK sama dengan [expectedNextId] (lagu berikutnya yang
     * seharusnya tetap dianalisis). Job untuk [currentTrackId] atau [expectedNextId]
     * TIDAK dibatalkan.
     *
     * Log: "SPIKE-A batal: antrean berubah id=<supersededId> expectedNext=<expectedNextId>"
     */
    fun cancelSuperseded(
        supersededId: String,
        expectedNextId: String,
        currentTrackId: String?,
        reason: String = "antrean berubah"
    ) {
        val shouldCancel: Boolean
        synchronized(this) {
            // Batalkan hanya jika:
            // 1. Job berjalan untuk supersededId (lagu lama yang sudah diputar)
            // 2. supersededId TIDAK sama dengan expectedNextId (lagu berikutnya)
            // 3. supersededId TIDAK sama dengan currentTrackId (lagu yang sedang diputar)
            shouldCancel = runningVideoId == supersededId &&
                supersededId != expectedNextId &&
                (currentTrackId == null || supersededId != currentTrackId)
        }
        if (shouldCancel) {
            Log.d(TAG, "$LOG_PREFIX batal: $reason id=$supersededId expectedNext=$expectedNextId")
            cancel(reason)
        }
    }

    /**
     * Buang pendingRequest yang sudah basi (videoId bukan lagu saat ini
     * dan bukan lagu berikutnya). Dipanggil dari [MusicService.onMediaItemTransition].
     */
    fun clearStalePending(currentTrackId: String?, nextTrackId: String?) {
        val pending: PendingRequest?
        synchronized(this@AutoMixAnalysisSpike) {
            pending = pendingRequest
        }
        val p = pending ?: return
        val stillRelevant = p.videoId == currentTrackId || p.videoId == nextTrackId
        if (!stillRelevant) {
            synchronized(this@AutoMixAnalysisSpike) {
                // Hapus hanya jika belum berubah (atomic check-and-set).
                if (pendingRequest?.videoId == p.videoId) {
                    pendingRequest = null
                }
            }
            Log.d(TAG, "$LOG_PREFIX antri dibuang: ${p.videoId} (id basi, current=$currentTrackId next=$nextTrackId)")
        }
    }

    private suspend fun runSpike(
        context: Context,
        ctx: JobContext,
        remainingSecondsProvider: (() -> Double)?,
        caller: String
    ) {
        val nextVideoId = ctx.videoId
        val file = ctx.file
        val jobGeneration = ctx.generation

        // BUGFIX FIX12: generation guard awal.
        if (!ensureActive(ctx)) {
            Log.d(TAG, "$LOG_PREFIX batal: basi di awal id=$nextVideoId")
            return
        }

        val resolved: ResolvedStream = try {
            YouTubeStreamResolver.getCached(nextVideoId)
                ?: runCatching { YouTubeStreamResolver.resolve(nextVideoId) }.getOrNull()
                ?: run {
                    Log.d(TAG, "$LOG_PREFIX resolver tidak tersedia untuk $nextVideoId")
                    return
                }
        } catch (e: Throwable) {
            Log.w(TAG, "$LOG_PREFIX resolver gagal: ${e.message ?: e.javaClass.simpleName}")
            return
        }

        // BUGFIX FIX12: generation guard setelah resolve.
        if (!ensureActive(ctx)) {
            Log.d(TAG, "$LOG_PREFIX batal: basi di resolve id=$nextVideoId")
            return
        }

        Log.d(
            TAG,
            "$LOG_PREFIX mulai $nextVideoId itag=${resolved.itag} client=${resolved.clientName} dari=$caller"
        )

        cancelled = false
        runCatching { if (file.exists()) file.delete() }
        currentFile = file
        val dl = downloadWithProgress(resolved, file, ctx)
        if (dl == null) {
            Log.d(TAG, "$LOG_PREFIX unduh gagal/throttle untuk $nextVideoId, berhenti")
            return
        }
        val bytes = dl.first
        val ms = dl.second
        val kbps = if (ms > 0) (bytes * 8.0 / 1000.0) / (ms / 1000.0) else 0.0
        Log.d(TAG, "$LOG_PREFIX unduh selesai bytes=$bytes ms=$ms kbps=${"%.0f".format(kbps)}")

        if (cancelled) {
            Log.d(TAG, "$LOG_PREFIX batal: $cancelReason id=$nextVideoId")
            ctx.conn?.let { runCatching { it.disconnect() } }
            ctx.conn = null
            synchronized(this) {
                if (generation == jobGeneration) activeConn = null
            }
            return
        }
        // BUGFIX FIX12: generation guard sebelum decode.
        if (!ensureActive(ctx)) {
            Log.d(TAG, "$LOG_PREFIX batal: basi di decode id=$nextVideoId")
            return
        }
        // Diagnostik: ukuran di disk vs bytes unduh harus sama.
        val sizeOnDisk = runCatching { file.length() }.getOrDefault(-1L)
        Log.d(TAG, "$LOG_PREFIX file ukuranDisk=$sizeOnDisk bytesUnduh=$bytes")
        if (sizeOnDisk != bytes) {
            Log.d(TAG, "$LOG_PREFIX ukuran tidak cocok, decode dilewati")
            return
        }
        val dec = decodeStats(file, ctx)
        if (dec == null) {
            // BUGFIX FIX2: bedakan pembatalan biasa vs kegagalan decode.
            if (cancelled || !ensureActive(ctx)) {
                Log.d(TAG, "$LOG_PREFIX decode dibatalkan id=$nextVideoId")
            } else {
                Log.d(TAG, "$LOG_PREFIX decode gagal untuk $nextVideoId")
            }
            return
        }
        // BUGFIX FIX12: generation guard sebelum analisis ketukan & simpan cache.
        if (!ensureActive(ctx)) {
            Log.d(TAG, "$LOG_PREFIX batal: basi di simpan cache id=$nextVideoId")
            return
        }
        // SPIKE-C2/C3: analisis ketukan + kisi dijalankan SEBELUM profil ditulis ke cache.
        val beatProfile: BeatProfile? = analyzeBeatSection(context, ctx, dec, nextVideoId)

        if (!ensureActive(ctx)) {
            Log.d(TAG, "$LOG_PREFIX batal: basi di simpan cache id=$nextVideoId")
            return
        }
        if (SPIKE_B_ENABLED && dec.curveDb.isNotEmpty()) {
            val profile = analyzeCurve(nextVideoId, dec.durationMs, dec.curveDb)
                .copy(beat = beatProfile)
            profiles[nextVideoId] = profile
            profileSummaries[nextVideoId] = profile.toSummary()
            saveProfile(context, profile)
            logProfile(profile)
            logSimpanBeat(nextVideoId, beatProfile)
        }
        val factor = if (dec.ms > 0) "%.1f".format(dec.durationMs / dec.ms.toDouble()) else "?"
        Log.d(
            TAG,
            "$LOG_PREFIX decode selesai ms=${dec.ms} frames=${dec.frames} " +
                "durasiMs=${dec.durationMs} sampleRate=${dec.sampleRate} " +
                "channels=${dec.channels} faktor=${factor}x " +
                "totalOutputBytes=${dec.totalOutputBytes} outputBuffers=${dec.outputBuffers}"
        )

        // SPIKE-C1b: ukur tebakan tempo dari kurva energi halus (HANYA LOG).
        // Semua dibungkus try/catch agar kegagalan tidak menggagalkan Spike B.
        try {
            val hopSamples = dec.tempoHopSamples
            val tempoDb = dec.tempoDb
            val sr = dec.sampleRate
            if (hopSamples > 0 && tempoDb.size > 0 && sr > 0) {
                val hopSeconds = hopSamples.toDouble() / sr
                val dataSeconds = tempoDb.size * hopSeconds
                val tResult = TempoEstimator.estimateTempo(tempoDb, hopSeconds)
                val bpmLabel = tResult.bpm?.let { "%.1f".format(it) } ?: "null"
                Log.d(
                    TAG,
                    "AUTOMIX SPIKE-C tempo $nextVideoId " +
                        "bpm=$bpmLabel keyakinan=${"%.3f".format(tResult.confidence)} " +
                        "hop=${"%.3f".format(hopSeconds)} data=${"%.1f".format(dataSeconds)}"
                )
                val peaks = TempoEstimator.topPeaks(tempoDb, hopSeconds, 5)
                val peakLabel = if (peaks.isEmpty()) "kosong" else peaks.joinToString(" ") {
                    "${"%.1f".format(it.bpm)}:${"%.3f".format(it.normStrength)}"
                }
                Log.d(TAG, "AUTOMIX SPIKE-C puncak $nextVideoId $peakLabel")
            }
        } catch (e: Throwable) {
            Log.w(TAG, "AUTOMIX SPIKE-C tempo gagal: ${e.message ?: e.javaClass.simpleName}")
        }

        runCatching { file.delete() }
        currentFile = null

        // Log ringkas: total waktu (unduh + decode), heap, dan sisa lagu aktif.
        // Provider membaca ExoPlayer sehingga harus dipanggil di main thread.
        val remainingSec: Double = try {
            val provider = remainingSecondsProvider
            if (provider == null) {
                -1.0
            } else {
                withContext(Dispatchers.Main.immediate) {
                    val v = provider.invoke()
                    if (v.isFinite()) v else -1.0
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "$LOG_PREFIX sisaLagu=? (gagal ambil di main thread: ${e.javaClass.simpleName})")
            -1.0
        }
        val remainingLabel = if (remainingSec < 0) "?" else "%.1f".format(remainingSec)
        val totalMs = ms + dec.ms
        val heapMaxMb = Runtime.getRuntime().maxMemory() / 1024.0 / 1024.0
        val usedMb = Runtime.getRuntime().totalMemory() / 1024.0 / 1024.0
        Log.d(
            TAG,
            "$LOG_PREFIX total ms=$totalMs heapMaxMB=${"%.0f".format(heapMaxMb)} " +
                "usedMB=${"%.0f".format(usedMb)} sisaLagu=${remainingLabel}"
        )
    }

    /**
     * BUGFIX FIX12: cek apakah job ini masih aktif (generation match + cancelled false).
     * @return true jika job masih relevan, false jika sudah basi.
     */
    private fun ensureActive(ctx: JobContext): Boolean {
        synchronized(this) {
            if (generation != ctx.generation) return false
        }
        return !cancelled
    }

    private fun downloadWithProgress(resolved: ResolvedStream, file: File, ctx: JobContext): Pair<Long, Long>? {
        val start = System.currentTimeMillis()
        if (DOWNLOAD_MODE_RANGE) {
            // Eksperimen: selalu pakai Range per potongan 1 MB.
            val total = downloadInRanges(resolved, file, ctx)
            if (total > 0) return total to (System.currentTimeMillis() - start)
            Log.d(TAG, "$LOG_PREFIX unduh (Range) tidak menghasilkan byte, berhenti tanpa retry")
            return null
        }
        // Mode unduh penuh (cadangan): coba dulu satu permintaan penuh,
        // baru jatuh ke Range bila tidak ada byte.
        var total = openAndCopy(resolved.url, resolved.userAgent, file, rangeStart = null, ctx = ctx)
        if (total > 0) return total to (System.currentTimeMillis() - start)
        total = downloadInRanges(resolved, file, ctx)
        if (total > 0) return total to (System.currentTimeMillis() - start)
        Log.d(TAG, "$LOG_PREFIX unduh tidak menghasilkan byte, berhenti tanpa retry")
        return null
    }

    private fun downloadInRanges(resolved: ResolvedStream, file: File, ctx: JobContext): Long {
        file.writeBytes(ByteArray(0))
        var offset = 0L
        var total = 0L
        var partIndex = 0
        while (!cancelled) {
            // BUGFIX FIX12: generation guard di tiap iterasi loop unduh.
            if (!ensureActive(ctx)) {
                Log.d(TAG, "$LOG_PREFIX batal: basi di unduh potongan=$partIndex id=${ctx.videoId}")
                break
            }
            val chunkStartMs = System.currentTimeMillis()
            val n = openAndCopy(resolved.url, resolved.userAgent, file, rangeStart = offset, append = true, ctx = ctx)
            val chunkMs = System.currentTimeMillis() - chunkStartMs
            if (n <= 0) break
            total += n
            offset += n
            val kbps = if (chunkMs > 0) (n * 8.0 / 1000.0) / (chunkMs / 1000.0) else 0.0
            Log.d(
                TAG,
                "$LOG_PREFIX potongan $partIndex bytes=$n ms=$chunkMs kbps=${"%.0f".format(kbps)}"
            )
            partIndex++
            if (n < RANGE_CHUNK_BYTES) break
        }
        if (cancelled) Log.d(TAG, "$LOG_PREFIX unduh dibatalkan (batal: $cancelReason) id=${ctx.videoId}")
        return total
    }

    private fun openAndCopy(
        url: String,
        userAgent: String,
        file: File,
        rangeStart: Long?,
        append: Boolean = false,
        ctx: JobContext
    ): Long {
        if (cancelled) return 0L
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("User-Agent", userAgent)
            if (rangeStart != null) {
                setRequestProperty("Range", "bytes=$rangeStart-${rangeStart + RANGE_CHUNK_BYTES - 1}")
            }
            connectTimeout = 15_000
            readTimeout = 30_000
        }
        // BUGFIX FIX12: koneksi milik job ini, bukan field bersama.
        ctx.conn = conn
        synchronized(this) {
            if (generation == ctx.generation) activeConn = conn
        }
        val status = conn.responseCode
        val contentLength = conn.contentLength.toLong()
        val query = runCatching { URL(url).query ?: "" }.getOrDefault("")
        val hasRatebypass = query.contains("ratebypass", ignoreCase = true)
        val hasN = Regex("[?&]n=").containsMatchIn(url)
        Log.d(
            TAG,
            "$LOG_PREFIX unduh HTTP=$status contentLength=$contentLength " +
                "ratebypass=$hasRatebypass hasN=$hasN range=${rangeStart ?: -1L}"
        )
        if (status != 200 && status != 206) {
            conn.disconnect()
            ctx.conn = null
            synchronized(this) {
                if (generation == ctx.generation) activeConn = null
            }
            Log.d(TAG, "$LOG_PREFIX HTTP status=$status")
            return 0L
        }
        // RandomAccessFile hanya mendukung "r"/"rw"/"rws"/"rwd", bukan "w".
        // Mode "rw" untuk tulis baru; "rw" + seek(length) untuk append potongan Range.
        val mode = "rw"
        var written = 0L
        RandomAccessFile(file, mode).use { raf ->
            raf.seek(raf.length())
            conn.inputStream.buffered().use { input ->
                val buf = ByteArray(64 * 1024)
                while (!cancelled) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    raf.write(buf, 0, n)
                    written += n
                    if (rangeStart != null && written >= RANGE_CHUNK_BYTES) break
                }
            }
        }
        conn.disconnect()
        ctx.conn = null
        synchronized(this) {
            if (generation == ctx.generation) activeConn = null
        }
        return written
    }

    private fun isActiveNotCancelled(): Boolean = !cancelled

    private fun appendPcmCurve(
        buffer: java.nio.ByteBuffer,
        offset: Int,
        size: Int,
        sampleRate: Int,
        channels: Int,
        bytesPerSample: Int,
        squares: DoubleArray,
        frames: LongArray,
        curve: MutableList<Float>
    ) {
        try {
            val dup = buffer.duplicate().order(java.nio.ByteOrder.LITTLE_ENDIAN)
            dup.position(offset.coerceAtLeast(0))
            dup.limit((offset + size).coerceAtMost(buffer.limit()))
            val frameBytes = channels * bytesPerSample
            val windowFrames = (sampleRate / 10).coerceAtLeast(1)
            while (dup.remaining() >= frameBytes) {
                var square = 0.0
                repeat(channels) {
                    square += if (bytesPerSample == 4) {
                        val v = dup.getFloat().toDouble(); v * v
                    } else {
                        val v = dup.getShort().toDouble() / Short.MAX_VALUE; v * v
                    }
                }
                squares[0] += square / channels
                frames[0]++
                if (frames[0] >= windowFrames) {
                    val rms = sqrt(squares[0] / frames[0].coerceAtLeast(1L))
                    curve += (20.0 * log10(rms.coerceAtLeast(1e-9))).coerceAtLeast(-90.0).toFloat()
                    squares[0] = 0.0
                    frames[0] = 0L
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "$LOG_PREFIX kurva RMS gagal: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /**
     * SPIKE-C1b: akumulator energi 512-sampel (hop) dari PCM, mono-mix,
     * pada pass decode yang sama. Tidak menyentuh kurva RMS Spike B.
     * Mengembalikan [tempoFrames] (kurva dB) saat decode selesai.
     */
    private class HopEnergyCollector(private val hop: Int) {
        private val raw = DoubleArray(hop)
        private var count = 0
        val frames = ArrayList<Float>()

        /** Tambah segmen mono-mixed [mono] ke akumulator. */
        fun add(mono: DoubleArray) {
            for (s in mono) {
                raw[count] = s
                count++
                if (count == hop) {
                    var sumSq = 0.0
                    for (i in 0 until hop) {
                        val v = raw[i]
                        sumSq += v * v
                    }
                    val rms = Math.sqrt(sumSq / hop)
                    frames.add((20.0 * Math.log10(rms.coerceAtLeast(1e-9))).toFloat())
                    count = 0
                }
            }
        }

        fun finish(): FloatArray = frames.toFloatArray()
    }

    private fun decodeStats(file: File, ctx: JobContext): DecodeStats? {
        val start = System.currentTimeMillis()
        var extractor: MediaExtractor? = null
        var codec: MediaCodec? = null
        val released = booleanArrayOf(false)
        var frames = 0L
        var sampleRate = 0
        var channels = 0
        var durationMs = 0L
        var lastStage = "mulai"
        var totalOutputBytes = 0L
        var outputBuffers = 0L
        val curve = ArrayList<Float>()
        val windowSquaresRef = doubleArrayOf(0.0)
        val windowFramesRef = longArrayOf(0L)
        var curveRate = 48_000
        var curveChannels = 2
        var curveBytes = 2
        // SPIKE-C1b: pengumpul energi 512-sampel (hop) pada pass yang sama,
        // tanpa decode ulang. Menghasilkan kurva dB halus untuk TempoEstimator.
        val TEMPO_HOP = 512
        val tempoCollector = HopEnergyCollector(TEMPO_HOP)
        // SPIKE-C2a-5: streaming resampler + log-mel pada pass decode yang sama.
        var streamingResampler: StreamingResampler? = null
        var streamingLogMel: StreamingLogMel? = null
        var melUnsupported = false
        var melNano = 0L
        // SPIKE-C2a-6: statistik skala audio mono yang masuk ke resampler.
        var audioSampleCount = 0L
        var audioSumSq = 0.0
        var audioPeak = 0.0f
        return try {
            extractor = MediaExtractor()
            runCatching { extractor!!.setDataSource(file.absolutePath) }
                .onFailure {
                    Log.d(TAG, "$LOG_PREFIX tahap setDataSource gagal: ${it.message ?: it.javaClass.simpleName}")
                    return null
                }
            lastStage = "setDataSource"
            Log.d(TAG, "$LOG_PREFIX tahap setDataSource ok, trackCount=${extractor.trackCount}")
            val track = selectAudioTrack(extractor)
            if (track < 0) {
                Log.d(TAG, "$LOG_PREFIX tahap pilih track gagal: tidak ada track audio")
                return null
            }
            // Pilih track SEBELUM mengambil format, dan teruskan format Opus apa adanya
            // (mengikut sertakan csd-0/1/2) ke codec, jangan buat ulang MediaFormat.
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME)
            val sr = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE))
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 0
            val ch = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT))
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 0
            val maxIn = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE))
                format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtMost(512 * 1024)
            else 512 * 1024
            sampleRate = sr
            channels = ch
            durationMs = try {
                if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) / 1000L else 0L
            } catch (e: Exception) { 0L }
            Log.d(
                TAG,
                "$LOG_PREFIX tahap pilih track ok mime=$mime sampleRate=$sr channelCount=$ch track=$track"
            )
            lastStage = "pilih track"
            if (mime.isNullOrEmpty() || !mime.startsWith("audio/")) {
                Log.d(TAG, "$LOG_PREFIX decode gagal: mime bukan audio ($mime)")
                return null
            }
            // Teruskan format asli dari extractor (mengikuti header Opus/csd).
            val codecFormat = format
            if (!codecFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                codecFormat.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, maxIn)
            }

            runCatching {
                codec = MediaCodec.createDecoderByType(mime)
                codec!!.configure(codecFormat, null, null, 0)
                codec.start()
            }.onFailure {
                Log.d(TAG, "$LOG_PREFIX tahap configure codec gagal: ${it.message ?: it.javaClass.simpleName}")
                return null
            }
            lastStage = "configure codec"
            Log.d(TAG, "$LOG_PREFIX tahap configure codec ok (mime=$mime)")

            // codec & extractor kini non-null; release hanya di finally di akhir.
            val c = codec ?: return null
            val ex = extractor ?: return null
            val info = MediaCodec.BufferInfo()
            var eos = false
            var inputDone = false
            var gotFirstInput = false
            var bytesPerPcmSample = 2
            var stallStartMs = System.currentTimeMillis()
            var sawActivity = true
            lastStage = "decode loop mulai"
            Log.d(TAG, "$LOG_PREFIX decode loop mulai")
            var bufferCount = 0L
            while (!cancelled) {
                // BUGFIX FIX12: generation guard tiap 100 buffer decode.
                bufferCount++
                if (bufferCount % 100L == 0L && !ensureActive(ctx)) {
                    Log.d(TAG, "$LOG_PREFIX batal: basi di decode buffer=$bufferCount id=${ctx.videoId}")
                    break
                }
                if (!inputDone && !eos) {
                    val inIdx = c.dequeueInputBuffer(500)
                    if (inIdx >= 0) {
                        val inBuf = c.getInputBuffer(inIdx) ?: continue
                        inBuf.clear()
                        val n = ex.readSampleData(inBuf, 0)
                        if (n < 0) {
                            c.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            c.queueInputBuffer(inIdx, 0, n, ex.sampleTime, 0)
                            ex.advance()
                            sawActivity = true
                            if (!gotFirstInput) {
                                gotFirstInput = true
                                lastStage = "decode loop input pertama"
                                Log.d(TAG, "$LOG_PREFIX decode loop input pertama (bytes=$n)")
                            }
                        }
                    }
                }
                val outIdx = c.dequeueOutputBuffer(info, 500)
                when (outIdx) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val nf = c.outputFormat
                        sampleRate = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        val enc = if (nf.containsKey(MediaFormat.KEY_PCM_ENCODING))
                            nf.getInteger(MediaFormat.KEY_PCM_ENCODING) else 0
                        bytesPerPcmSample = if (enc == C.ENCODING_PCM_FLOAT) 4 else 2
                        curveRate = sampleRate
                        curveChannels = channels
                        curveBytes = bytesPerPcmSample
                        lastStage = "output format berubah (sampleRate=$sampleRate ch=$channels enc=$enc)"
                        Log.d(TAG, "$LOG_PREFIX $lastStage")
                    }
                    MediaCodec.INFO_TRY_AGAIN_LATER -> { /* belum ada data; lanjut loop */ }
                    else -> if (outIdx >= 0) {
                        val size = info.size
                        val outBuffer = c.getOutputBuffer(outIdx)
                        if (outBuffer != null && size > 0) {
                            appendPcmCurve(
                                outBuffer,
                                info.offset,
                                size,
                                curveRate,
                                curveChannels.coerceAtLeast(1),
                                curveBytes,
                                windowSquaresRef,
                                windowFramesRef,
                                curve
                            )
                            // SPIKE-C1b: mono-mix chunk yang sama, kumpulkan energi 512-hop.
                            try {
                                val mono = TempoEstimator.monoMix(
                                    outBuffer, info.offset, size,
                                    curveChannels.coerceAtLeast(1), curveBytes
                                )
                                if (mono.isNotEmpty()) {
                                    tempoCollector.add(mono)
                                    if (BeatModel.DEBUG_DUMP) {
                                        for (s in mono) {
                                            val absS = abs(s.toFloat())
                                            if (absS > audioPeak) audioPeak = absS
                                            audioSumSq += s * s
                                        }
                                        audioSampleCount += mono.size
                                    }
                                    // SPIKE-C2a-5: ubah mono ke FloatArray -> StreamingResampler -> StreamingLogMel.
                                    if (!melUnsupported) {
                                        val tMel0 = System.nanoTime()
                                        try {
                                            if (streamingResampler == null) {
                                                val srNow = curveRate
                                                try {
                                                    streamingResampler = StreamingResampler(srNow)
                                                    streamingLogMel = StreamingLogMel()
                                                } catch (e: IllegalArgumentException) {
                                                    melUnsupported = true
                                                    Log.d(TAG, "AUTOMIX SPIKE-C2 dilewati: laju $srNow tidak didukung")
                                                }
                                            }
                                            val r = streamingResampler
                                            val m = streamingLogMel
                                            if (r != null && m != null) {
                                                val monoFloat = FloatArray(mono.size) { idx -> mono[idx].toFloat() }
                                                val resChunk = r.process(monoFloat)
                                                if (resChunk.isNotEmpty()) m.push(resChunk)
                                            }
                                        } catch (e: Throwable) {
                                            melUnsupported = true
                                            Log.w(TAG, "AUTOMIX SPIKE-C2 mel chunk gagal: ${e.message ?: e.javaClass.simpleName}")
                                        } finally {
                                            melNano += System.nanoTime() - tMel0
                                        }
                                    }
                                }
                            } catch (e: Throwable) {
                                Log.w(TAG, "$LOG_PREFIX SPIKE-C tempo mono-mix gagal: ${e.message ?: e.javaClass.simpleName}")
                            }
                            frames += size / (bytesPerPcmSample * channels.coerceAtLeast(1))
                        }
                        if (size > 0) {
                            totalOutputBytes += size
                            outputBuffers++
                        }
                        c.releaseOutputBuffer(outIdx, false)
                        sawActivity = true
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            eos = true
                            lastStage = "EOS diterima"
                            Log.d(TAG, "$LOG_PREFIX $lastStage")
                        }
                    }
                }
                if (sawActivity) {
                    stallStartMs = System.currentTimeMillis()
                    sawActivity = false
                } else if (System.currentTimeMillis() - stallStartMs >= 5_000L) {
                    lastStage = "stall 5 detik"
                    Log.d(TAG, "$LOG_PREFIX decode macet tahap=$lastStage")
                    return null
                }
                if (inputDone && eos) break
            }
            if (cancelled) {
                Log.d(TAG, "$LOG_PREFIX decode dibatalkan (batal: $cancelReason), tahapTerakhir=$lastStage")
                return null
            }
            var melFrames = FloatArray(0)
            var melNumFrames = 0
            if (!melUnsupported && streamingResampler != null && streamingLogMel != null) {
                val tMelEnd0 = System.nanoTime()
                try {
                    val tail = streamingResampler!!.finish()
                    if (tail.isNotEmpty()) streamingLogMel!!.push(tail)
                    streamingLogMel!!.finish()
                    melFrames = streamingLogMel!!.frames()
                    melNumFrames = melFrames.size / LogMelSpectrogram.N_MELS
                } catch (e: Throwable) {
                    Log.w(TAG, "AUTOMIX SPIKE-C2 mel finish gagal: ${e.message ?: e.javaClass.simpleName}")
                    melFrames = FloatArray(0)
                    melNumFrames = 0
                } finally {
                    melNano += System.nanoTime() - tMelEnd0
                }
            }
            DecodeStats(
                ms = System.currentTimeMillis() - start,
                frames = frames,
                durationMs = durationMs,
                sampleRate = sampleRate,
                channels = channels,
                totalOutputBytes = totalOutputBytes,
                outputBuffers = outputBuffers,
                curveDb = curve,
                tempoDb = tempoCollector.finish(),
                tempoHopSamples = TEMPO_HOP,
                melFrames = melFrames,
                melNumFrames = melNumFrames,
                melMs = melNano / 1_000_000L,
                audioSampleCount = audioSampleCount,
                audioRms = if (audioSampleCount > 0L) sqrt(audioSumSq / audioSampleCount) else 0.0,
                audioPeak = audioPeak
            )
        } catch (e: Throwable) {
            Log.w(TAG, "$LOG_PREFIX decode error (tahapTerakhir=$lastStage): ${e.message ?: e.javaClass.simpleName}", e)
            null
        } finally {
            // SATU-SATUNYA tempat release codec: di blok finally terluar,
            // setelah loop selesai/dibatalkan. Tidak ada release/stop di dalam
            // loop atau di helper per-putaran.
            codec?.let { releaseCodec(it, released, "akhir decodeStats (tahap=$lastStage)") }
            extractor?.release()
        }
    }

    internal fun analysisVersionForTest(): Int = ANALYSIS_VERSION

    internal fun analyzeCurveForTest(id: String, duration: Long, curve: List<Float>): AnalysisProfile =
        analyzeCurve(id, duration, curve)

    /** Ringkasan profil untuk akses cepat di memori. */
    internal fun AnalysisProfile.toSummary(): ProfileSummary = ProfileSummary(
        videoId = videoId,
        durationMs = durationMs,
        trailingSilenceMs = trailingSilenceMs,
        outroMulai6Ms = outroMulai6Ms,
        type = type
    )

    /** Ambil ringkasan profil dari memori (tanpa baca file). */
    internal fun getProfileSummary(videoId: String): ProfileSummary? = profileSummaries[videoId]

    internal fun getBeatProfile(videoId: String): BeatProfile? = profiles[videoId]?.beat

    /**
     * TAHAP-1: hitung waktu blend dari ujung efektif (durasi - senyapAkhir).
     * Fungsi murni, mudah diuji.
     *
     * @return BlendTiming(ujungEfektifMs, sisaEfektifMs, pakaiProfil, sumber)
     */
    internal data class BlendTiming(
        val ujungEfektifMs: Long,
        val sisaEfektifMs: Long,
        val pakaiProfil: Boolean,
        val sumber: String
    )

    /**
     * Keputusan murni: apakah lagu yang SEDANG diputar perlu dianalisis?
     *
     * Syarat:
     * - profil belum ada di memori (punyaProfil=false)
     * - cache tidak ada (cacheAda=false)
     * - sisa lagu > 90 detik
     * - profil perangkat PENUH
     * - Auto Mix aktif
     * - Listening Together tidak aktif
     */
    internal data class AnalyzeDecision(
        val perluAnalisis: Boolean,
        val alasan: String
    )

    internal fun shouldAnalyzeCurrentTrack(
        punyaProfil: Boolean,
        cacheAda: Boolean,
        sisaLaguMs: Long,
        profilPerangkat: String,
        autoMixAktif: Boolean,
        listeningTogetherAktif: Boolean
    ): AnalyzeDecision {
        if (punyaProfil) return AnalyzeDecision(false, "profil sudah ada di memori")
        if (cacheAda) return AnalyzeDecision(false, "cache ada, akan dimuat")
        if (!autoMixAktif) return AnalyzeDecision(false, "auto mix nonaktif")
        if (listeningTogetherAktif) return AnalyzeDecision(false, "listening together aktif")
        if (profilPerangkat != "PENUH") return AnalyzeDecision(false, "profil=$profilPerangkat")
        if (sisaLaguMs <= 90_000L) return AnalyzeDecision(false, "sisa=${sisaLaguMs}ms <= 90000ms")
        return AnalyzeDecision(true, "siap analisis")
    }

    internal fun computeBlendTiming(
        durasiMs: Long,
        senyapAkhirMs: Long,
        posisiMs: Long,
        durasiBlendMs: Long,
        punyaProfil: Boolean,
        durasiProfilMs: Long
    ): BlendTiming {
        val senyapEfektif = senyapAkhirMs.coerceIn(0L, 12_000L)
        val ujungEfektif = durasiMs - senyapEfektif
        val sisaEfektif = ujungEfektif - posisiMs
        // Pakai profil HANYA bila:
        // - profil ada,
        // - durasi profil dan durasi player selisihnya <= 2000 ms,
        // - ujung efektif >= 30 detik,
        // - posisi belum memasuki 500 ms terakhir.
        // TIME_UNSET (durasiMs <= 0) → dianggap tanpa profil.
        val durasiCocok = punyaProfil &&
            durasiMs > 0L &&
            Math.abs(durasiProfilMs - durasiMs) <= 2_000L
        val pakaiProfil = durasiCocok &&
            ujungEfektif >= 30_000L &&
            posisiMs < ujungEfektif - 500L
        val sumber = if (pakaiProfil) "profil" else "aturan-lama"
        return BlendTiming(ujungEfektif, sisaEfektif, pakaiProfil, sumber)
    }

    private fun analyzeCurve(id: String, duration: Long, curve: List<Float>): AnalysisProfile {
        val smooth = curve.mapIndexed { i, _ -> curve.subList(maxOf(0, i - SMOOTH_WINDOWS + 1), i + 1).average().toFloat() }
        val sorted = smooth.sorted()
        val ref = sorted[((sorted.size - 1) * 0.8).toInt()]
        var trailing = 0
        for (i in smooth.indices.reversed()) { if (smooth[i] < SILENCE_DB) trailing++ else break }
        val trailingMs = trailing * WINDOW_MS
        val effective = (smooth.size - trailing).coerceAtLeast(1)
        val totalMs = smooth.size * WINDOW_MS
        // Akhir efektif = durasi mengurangi bagian senyap di ekor.
        val effectiveEndMs = effective * WINDOW_MS

        // BUGFIX FIX3: diagnostik dB per detik untuk 30 detik terakhir (diagnostik saja).
        // Dipanggil lewat fungsi terpisah agar bisa di-override di unit test JVM
        // (android.util.Log tidak tersedia di JVM test).
        logDiagnosticDbPerSec(id, smooth, effective)

        // BUGFIX FIX2+FIX3: outroMulaiX = akhir jendela terakhir yang masih >= ref - X dB.
        // X=6 (lebih ketat) → lebih cepat (nilainya lebih kecil).
        // X=12 (lebih longgar) → lebih lambat (nilainya lebih besar).
        // Jaminan: outroMulai6Ms <= outroStartMs (outroMulai12).
        val lastLoud6 = smooth.subList(0, effective).indexOfLast { it >= ref - OUTRO_THRESHOLD_6_DB }
        val outro6 = ((lastLoud6 + 1) * WINDOW_MS).coerceAtLeast(0L)
        val lastLoud12 = smooth.subList(0, effective).indexOfLast { it >= ref - OUTRO_THRESHOLD_12_DB }
        val outro12 = ((lastLoud12 + 1) * WINDOW_MS).coerceAtLeast(0L)

        // BUGFIX FIX3: jika outro12 sudah mencapai akhir efektif (tidak ada penurunan di ekor),
        // lagu keras sampai ujung → "tegas", bukan "outro-pelan" di 0:00.
        val outroStartRaw = if (outro12 >= effectiveEndMs - MIN_OUTRO_MS) effectiveEndMs else outro12
        val outroMulai6Raw = if (outro6 >= effectiveEndMs - MIN_OUTRO_MS) effectiveEndMs else outro6

        // Jaminan: outroMulai6 <= outroStart (outroMulai12).
        val outroStartMs = outroStartRaw
        val outroMulai6Ms = if (outroMulai6Raw > outroStartRaw) outroStartRaw else outroMulai6Raw

        var intro = 0L
        val need = (2_000L / WINDOW_MS).toInt()
        for (i in 0..(smooth.size - need).coerceAtLeast(0)) {
            if (smooth.subList(i, i + need).all { it >= ref - OUTRO_THRESHOLD_6_DB }) { intro = i * WINDOW_MS; break }
        }

        // BUGFIX FIX3: tentukan tipe berdasarkan apa yang terjadi di ekor.
        val isHardEnd = outro12 >= effectiveEndMs - MIN_OUTRO_MS
        val endIdx = (effective - 1).coerceAtLeast(0)
        val drop = if (outro12 < effectiveEndMs && lastLoud12 >= 0) {
            smooth[lastLoud12] - smooth[endIdx]
        } else 0f

        val type = when {
            // Senyap total (tidak ada jendela keras): outro-pelan.
            lastLoud12 < 0 -> "outro-pelan"
            // Keras sampai ujung (tidak ada penurunan di ekor): tegas.
            isHardEnd -> "tegas"
            // Penurunan jelas di ekor: fade.
            drop >= OUTRO_THRESHOLD_12_DB -> "fade"
            // Penurunan kecil (< 12 dB) di ekor: outro-pelan.
            else -> "outro-pelan"
        } + if (trailingMs >= 1000L) "+senyap-akhir" else ""

        return AnalysisProfile(
            id, duration,
            smooth.map { (it * 10).toInt() },
            intro,
            outroStartMs,
            outroMulai6Ms,
            trailingMs,
            type
        )
    }

    private fun logProfile(p: AnalysisProfile) {
        val ref = p.smoothDbX10.maxOrNull()?.div(10f) ?: -90f
        val curve = p.smoothDbX10.filterIndexed { i, _ -> i % 20 == 0 }.joinToString("") { v -> when { v / 10f >= ref - 3 -> "#"; v / 10f >= ref - 6 -> "="; v / 10f >= ref - 12 -> "-"; v / 10f >= ref - 24 -> "."; else -> "_" } }
        Log.d(TAG, "AUTOMIX SPIKE-B ${p.videoId} durasi=${formatTime(p.durationMs)} ref=${"%.1f".format(ref)} intro=${formatTime(p.introEndMs)} outroMulai=${formatTime(p.outroMulai6Ms)} outroMulai6=${formatTime(p.outroMulai6Ms)} outroMulai12=${formatTime(p.outroStartMs)} outroPanjang=${((p.durationMs - p.outroMulai6Ms).coerceAtLeast(0L) / 1000)} senyapAkhir=${p.trailingSilenceMs} tipe=${p.type}")
        Log.d(TAG, "AUTOMIX SPIKE-B kurva ${p.videoId} $curve")
    }

    /**
     * BUGFIX FIX2: satu-satunya formatter waktu di AutoMixAnalysisSpike.
     * Format: m:ss dengan dua digit detik (contoh: 0:03, 3:24).
     */
    internal fun formatTime(ms: Long): String {
        val m = ms / 60_000L
        val s = (ms / 1000L) % 60
        return "%d:%02d".format(m, s)
    }

    /**
     * BUGFIX FIX3: diagnostik dB per detik untuk 30 detik terakhir.
     * Dipisahkan agar bisa di-override di unit test JVM (android.util.Log tidak tersedia).
     */
    internal fun logDiagnosticDbPerSec(id: String, smooth: List<Float>, effective: Int) {
        val diagStart = (effective - 300).coerceAtLeast(0)
        val diagWindow = smooth.subList(diagStart, effective)
        val diagDbPerSec = diagWindow
            .map { (it * 10).toInt() }
            .let { dbList ->
                dbList.chunked(10).mapIndexed { sec, chunk ->
                    "%.0f".format(chunk.average().toDouble())
                }.joinToString(" ")
            }
        Log.d(TAG, "AUTOMIX SPIKE-B dB-akhir $id $diagDbPerSec")
    }

    fun onPlaybackTick(mediaId: String, positionMs: Long) {
        if (!SPIKE_B_ENABLED) return
        val p = profiles[mediaId] ?: return
        // BUGFIX FIX2: pakai outroMulai6Ms sebagai nilai utama "outro tercapai".
        if (positionMs >= p.introEndMs && introLogged.add(mediaId)) Log.d(TAG, "AUTOMIX SPIKE-B intro selesai $mediaId pos=${formatTime(positionMs)}")
        if (p.outroMulai6Ms > 0 && positionMs >= p.outroMulai6Ms && outroLogged.add(mediaId)) Log.d(TAG, "AUTOMIX SPIKE-B outro tercapai $mediaId pos=${formatTime(positionMs)} sisa=${((p.durationMs - positionMs).coerceAtLeast(0L) / 1000)}")
    }

    internal fun encodeProfileJson(p: AnalysisProfile): JSONObject = JSONObject().apply {
        put("v", ANALYSIS_VERSION)
        put("durasiMs", p.durationMs)
        put("windowMs", WINDOW_MS)
        put("curve", JSONArray(p.smoothDbX10))
        put("introEndMs", p.introEndMs)
        put("outroStartMs", p.outroStartMs)
        put("outroMulai6Ms", p.outroMulai6Ms)
        put("trailingSilenceMs", p.trailingSilenceMs)
        put("tipe", p.type)
        put("beat", p.beat?.let { BeatProfileCodec.encode(it) } ?: JSONObject.NULL)
    }

    internal fun decodeProfileJsonForTest(videoId: String, o: JSONObject): AnalysisProfile? {
        val cachedVersion = o.optInt("v", 0)
        if (cachedVersion != ANALYSIS_VERSION) return null
        if (!o.has("outroMulai6Ms")) return null
        val a = o.optJSONArray("curve") ?: return null
        val curve = (0 until a.length()).map { a.optInt(it) }
        val beatObj = if (o.has("beat") && !o.isNull("beat")) o.optJSONObject("beat") else null
        val beat = beatObj?.let { BeatProfileCodec.decode(it) }
        return AnalysisProfile(
            videoId = videoId,
            durationMs = o.optLong("durasiMs"),
            smoothDbX10 = curve,
            introEndMs = o.optLong("introEndMs"),
            outroStartMs = o.optLong("outroStartMs"),
            outroMulai6Ms = o.optLong("outroMulai6Ms"),
            trailingSilenceMs = o.optLong("trailingSilenceMs"),
            type = o.optString("tipe"),
            beat = beat
        )
    }

    internal fun decodeProfileJson(videoId: String, o: JSONObject): AnalysisProfile? {
        val result = decodeProfileJsonForTest(videoId, o)
        if (result == null) {
            Log.d(TAG, "AUTOMIX SPIKE-B cache lama dibuang id=$videoId v=${o.optInt("v", 0)}")
        }
        return result
    }

    private fun saveProfile(context: Context, p: AnalysisProfile) {
        runCatching {
            val dir = File(context.filesDir, "automix_analysis").apply { mkdirs() }
            val o = encodeProfileJson(p)
            File(dir, "${p.videoId}.json").writeText(o.toString())
            dir.listFiles { file -> file.extension == "json" }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(300)
                ?.forEach { runCatching { it.delete() } }
        }
    }

    private fun loadProfile(context: Context, videoId: String): AnalysisProfile? = runCatching {
        val f = File(context.filesDir, "automix_analysis/$videoId.json")
        if (!f.exists()) return@runCatching null
        val o = JSONObject(f.readText())
        decodeProfileJson(videoId, o)
    }.getOrNull()

    private fun selectAudioTrack(extractor: MediaExtractor): Int {
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME)
            if (!mime.isNullOrEmpty() && mime.startsWith("audio/")) return i
        }
        return -1
    }

    /**
     * Satu-satunya pintu untuk me-release codec. Semua pemanggilan release codec
     * lewat fungsi ini agar pelakunya jelas di Logcat (dengan stack trace singkat).
     * @param released penanda agar codec benar-benar hanya direlease satu kali.
     */
    private fun releaseCodec(codec: MediaCodec, released: BooleanArray, why: String) {
        if (released[0]) {
            Log.d(TAG, "$LOG_PREFIX release codec dilewati (sudah direlease) alasan=$why")
            return
        }
        released[0] = true
        val stack = Throwable().stackTrace.take(6).joinToString("\n") { "  at ${it}" }
        Log.d(TAG, "$LOG_PREFIX release codec alasan=$why\n$stack")
        runCatching { codec.stop() }
        runCatching { codec.release() }
    }

    private fun analyzeBeatSection(
        context: Context,
        ctx: JobContext,
        dec: DecodeStats,
        videoId: String
    ): BeatProfile? {
        if (dec.melNumFrames <= 0 || cancelled || !ensureActive(ctx)) return null
        return try {
            val memBefore = BeatModel.snapshotMem()
            val res = BeatModel.analyze(
                context = context.applicationContext,
                melFrames = dec.melFrames,
                numFrames = dec.melNumFrames
            ) { cancelled || !ensureActive(ctx) }
            val memAfter = BeatModel.snapshotMem()
            if (res == null || cancelled || !ensureActive(ctx)) return null

            val rawTimes = DoubleArray(res.beatFrames.size) {
                res.beatFrames[it] / BeatPostprocessor.FRAMES_PER_SECOND
            }
            val mergedTimes = BeatPostprocessor.mergeCloseBeats(rawTimes)
            val tempo = BeatPostprocessor.robustTempo(mergedTimes)
            val bpmLabel = tempo.bpm?.let { "%.2f".format(java.util.Locale.US, it) } ?: "null"
            val awalLabel = if (mergedTimes.isNotEmpty()) "%.2f".format(java.util.Locale.US, mergedTimes.first()) else "null"
            val akhirLabel = if (mergedTimes.isNotEmpty()) "%.2f".format(java.util.Locale.US, mergedTimes.last()) else "null"
            Log.d(TAG, "AUTOMIX SPIKE-C2 beat $videoId frame=${res.numFrames} potongan=${res.windows} " +
                "melMs=${dec.melMs} inferMs=${res.inferTimeMs} beat=${mergedTimes.size} bpm=$bpmLabel " +
                "dipakai=${tempo.dipakai} cakupan=${"%.2f".format(java.util.Locale.US, tempo.cakupan)} awal=$awalLabel akhir=$akhirLabel")
            val beatAwalStr = if (mergedTimes.isEmpty()) "kosong" else mergedTimes.take(10)
                .joinToString(" ") { "%.2f".format(java.util.Locale.US, it) }
            val beatAkhirStr = if (mergedTimes.isEmpty()) "kosong" else mergedTimes.takeLast(10)
                .joinToString(" ") { "%.2f".format(java.util.Locale.US, it) }
            Log.d(TAG, "AUTOMIX SPIKE-C2 beatawal $videoId $beatAwalStr")
            Log.d(TAG, "AUTOMIX SPIKE-C2 beatakhir $videoId $beatAkhirStr")
            Log.d(TAG, "AUTOMIX SPIKE-C2 celah $videoId ${findBeatGapsLabel(mergedTimes)}")
            Log.d(TAG, "AUTOMIX SPIKE-C2 mem $videoId nativeMB=${"%.2f".format(java.util.Locale.US, memBefore.nativeMB)}->" +
                "${"%.2f".format(java.util.Locale.US, memAfter.nativeMB)} pssMB=${"%.2f".format(java.util.Locale.US, memBefore.pssMB)}->" +
                "${"%.2f".format(java.util.Locale.US, memAfter.pssMB)}")

            val durationSec = res.numFrames / BeatPostprocessor.FRAMES_PER_SECOND
            val expectedBpm = tempo.bpm
            val profile = BeatProfile(
                durasiAnalisisSec = durationSec,
                bpm = expectedBpm,
                jumlahBeat = mergedTimes.size,
                cakupan = tempo.cakupan,
                seluruh = expectedBpm?.let { BeatGridFitter.fit(mergedTimes, 0.0, durationSec, it) },
                awal = expectedBpm?.let { BeatGridFitter.fit(mergedTimes, 0.0, minOf(40.0, durationSec), it) },
                akhir = expectedBpm?.let { BeatGridFitter.fit(mergedTimes, maxOf(0.0, durationSec - 40.0), durationSec, it) }
            )
            if (expectedBpm != null) {
                try {
                    logBeatGrids(profile, videoId, mergedTimes, res.numFrames)
                } catch (e: Throwable) {
                    Log.w(TAG, "AUTOMIX SPIKE-C3 grid gagal: ${e.message ?: e.javaClass.simpleName}")
                }
            }
            profile
        } catch (e: Throwable) {
            Log.w(TAG, "AUTOMIX SPIKE-C2 beat gagal: ${e.message ?: e.javaClass.simpleName}")
            null
        }
    }

    private fun logSimpanBeat(videoId: String, beat: BeatProfile?) {
        val bpm = beat?.bpm?.let { "%.2f".format(java.util.Locale.US, it) } ?: "null"
        Log.d(TAG, "AUTOMIX SPIKE-C3 simpan $videoId v4 beat=${if (beat != null) "ada" else "tidak"} " +
            "bpm=$bpm awal=${if (beat?.awal != null) "ada" else "tidak"} akhir=${if (beat?.akhir != null) "ada" else "tidak"}")
    }

    private fun logCacheHitBeat(videoId: String, beat: BeatProfile?) {
        val bpm = beat?.bpm?.let { "%.2f".format(java.util.Locale.US, it) } ?: "null"
        fun fmt(value: Double?, digits: Int): String = value?.let { "%.${digits}f".format(java.util.Locale.US, it) } ?: "null"
        Log.d(TAG, "AUTOMIX SPIKE-C3 cache $videoId v4 beat=${if (beat != null) "ada" else "tidak"} bpm=$bpm " +
            "periodeAwal=${fmt(beat?.awal?.periodSec, 4)} faseAwal=${fmt(beat?.awal?.phaseSec, 3)} " +
            "periodeAkhir=${fmt(beat?.akhir?.periodSec, 4)} faseAkhir=${fmt(beat?.akhir?.phaseSec, 3)} " +
            "inlierAwal=${fmt(beat?.awal?.inlier, 2)} inlierAkhir=${fmt(beat?.akhir?.inlier, 2)}")
    }

    private fun logBeatGrids(beat: BeatProfile?, videoId: String, times: DoubleArray, numFrames: Int) {
        val durationSec = numFrames / BeatPostprocessor.FRAMES_PER_SECOND
        val grids = listOf("seluruh" to beat?.seluruh, "awal" to beat?.awal, "akhir" to beat?.akhir)
        for ((bagian, grid) in grids) {
            if (grid == null) {
                Log.d(TAG, "AUTOMIX SPIKE-C3 grid $videoId bagian=$bagian tidak ada")
            } else {
                Log.d(TAG, "AUTOMIX SPIKE-C3 grid $videoId bagian=$bagian bpm=${"%.2f".format(java.util.Locale.US, grid.bpm)} " +
                    "periode=${"%.4f".format(java.util.Locale.US, grid.periodSec)} fase=${"%.3f".format(java.util.Locale.US, grid.phaseSec)} " +
                    "dipakai=${grid.beatDipakai}/${grid.beatTotal} inlier=${"%.2f".format(java.util.Locale.US, grid.inlier)} " +
                    "isi=${"%.2f".format(java.util.Locale.US, grid.isi)} rms=${"%.1f".format(java.util.Locale.US, grid.rmsMs)}ms")
            }
        }
        val awal = beat?.awal
        val akhir = beat?.akhir
        if (awal != null) {
            val first = awal.indexNear(0.0)
            val slots = (0 until 8).map { awal.timeOf(first + it) }
            Log.d(TAG, "AUTOMIX SPIKE-C3 gridawal $videoId ${slots.joinToString(" ") { "%.2f".format(java.util.Locale.US, it) }}")
        }
        if (akhir != null) {
            val last = akhir.indexNear(durationSec)
            val slots = (last - 7..last).map { akhir.timeOf(it) }
            val offsetsMs = slots.mapNotNull { slot -> times.asSequence()
                .filter { abs(it - slot) <= 0.25 }.map { abs(it - slot) * 1000.0 }.minOrNull() }
            val difference = if (offsetsMs.isEmpty()) "n/a" else "%.1f".format(java.util.Locale.US, offsetsMs.average())
            Log.d(TAG, "AUTOMIX SPIKE-C3 gridakhir $videoId ${slots.joinToString(" ") { "%.2f".format(java.util.Locale.US, it) }} selisih=$difference")
        }
        if (awal != null && akhir != null) {
            Log.d(TAG, "AUTOMIX SPIKE-C3 selisihBpm $videoId awal-akhir=${"%.2f".format(java.util.Locale.US, awal.bpm - akhir.bpm)}")
        }
    }

    private fun findBeatGapsLabel(times: DoubleArray): String {
        if (times.size < 2) return "tidak ada"
        val intervals = DoubleArray(times.size - 1) { i -> times[i + 1] - times[i] }
        val sortedDt = intervals.copyOf().apply { sort() }
        val mid = sortedDt.size / 2
        val medianDt = if (sortedDt.size % 2 == 1) {
            sortedDt[mid]
        } else {
            (sortedDt[mid - 1] + sortedDt[mid]) / 2.0
        }
        val threshold = 1.5 * medianDt
        val gaps = ArrayList<String>(10)
        for (i in intervals.indices) {
            if (intervals[i] > threshold) {
                gaps.add(
                    "${"%.2f".format(java.util.Locale.US, times[i])}-" +
                        "${"%.2f".format(java.util.Locale.US, times[i + 1])}"
                )
                if (gaps.size >= 10) break
            }
        }
        return if (gaps.isEmpty()) "tidak ada" else gaps.joinToString(" ")
    }

    private fun logTimeChunks(prefix: String, videoId: String, times: DoubleArray) {
        if (times.isEmpty()) {
            Log.d(TAG, "AUTOMIX SPIKE-C2 $prefix $videoId 0 kosong")
            return
        }
        val perLine = 40
        var row = 0
        var idx = 0
        while (idx < times.size) {
            val end = minOf(times.size, idx + perLine)
            val sb = StringBuilder()
            for (k in idx until end) {
                if (k > idx) sb.append(' ')
                sb.append("%.2f".format(java.util.Locale.US, times[k]))
            }
            val line = "AUTOMIX SPIKE-C2 $prefix $videoId $row $sb"
            Log.d(TAG, if (line.length <= 3400) line else line.substring(0, 3400))
            row++
            idx = end
        }
    }

    private class DecodeStats(
        val ms: Long,
        val frames: Long,
        val durationMs: Long,
        val sampleRate: Int,
        val channels: Int,
        val totalOutputBytes: Long = 0L,
        val outputBuffers: Long = 0L,
        val curveDb: List<Float> = emptyList(),
        // SPIKE-C1b: kurva energi 512-sampel (mono) untuk TempoEstimator.
        val tempoDb: FloatArray = FloatArray(0),
        val tempoHopSamples: Int = 0,
        // SPIKE-C2a-5: fitur log-mel 128-bin (50 fps) untuk BeatModel.
        val melFrames: FloatArray = FloatArray(0),
        val melNumFrames: Int = 0,
        val melMs: Long = 0L,
        // SPIKE-C2a-6: statistik skala audio mono.
        val audioSampleCount: Long = 0L,
        val audioRms: Double = 0.0,
        val audioPeak: Float = 0.0f
    )
}