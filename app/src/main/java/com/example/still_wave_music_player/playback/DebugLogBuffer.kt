package com.example.still_wave_music_player.playback

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Penangkap logcat sementara untuk mendiagnosis bug "suara mati" di lapangan.
 * Semua log baris baru di file lain ditandai // LOGSAVER agar mudah dihapus.
 */
object DebugLogBuffer {
    const val LOG_SAVER_ENABLED: Boolean = true

    private const val TAG = "MusikPlayer"
    private const val MAX_LINES = 4_000
    private const val LOGCAT_BUFFER_KB = 2_048

    private val buffer = ArrayDeque<String>()
    @Volatile private var started = false
    @Volatile private var process: Process? = null
    private var readerThread: Thread? = null
    private val lock = Any()

    /**
     * Mulai thread daemon yang membaca `logcat -v threadtime` untuk pid proses ini
     * ke dalam [buffer] (maksimal [MAX_LINES] baris, terlama dibuang).
     * Tidak apa-apa dipanggil berulang; hanya thread pertama yang aktif.
     */
    fun start() {
        if (!LOG_SAVER_ENABLED) return
        synchronized(lock) {
            if (started) return
            started = true
        }
        val pid = android.os.Process.myPid()
        val reader = Thread({
            var proc: Process? = null
            try {
                proc = Runtime.getRuntime().exec(
                    arrayOf("logcat", "-v", "threadtime", "--pid=$pid")
                )
                synchronized(lock) { process = proc }
                Log.d(TAG, "LOGSAVER mulai thread pid=$pid")
                proc.inputStream.bufferedReader().forEachLine { line ->
                    synchronized(lock) {
                        buffer.addLast(line)
                        while (buffer.size > MAX_LINES) buffer.removeFirst()
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "LOGSAVER reader gagal: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                proc?.destroy()
                synchronized(lock) {
                    started = false
                    process = null
                    readerThread = null
                }
            }
        }, "LogSaverReader")
        reader.isDaemon = true
        reader.start()
        readerThread = reader
    }

    /** Hentikan proses logcat dan thread pembaca. Buffer dipertahankan sampai dump berikutnya. */
    fun stop() {
        synchronized(lock) {
            readerThread?.interrupt()
            readerThread = null
            process?.destroy()
            process = null
            started = false
        }
        Log.d(TAG, "LOGSAVER berhenti")
    }

    /**
     * Tulis isi [buffer] ke file `whisper-log-<yyyyMMdd-HHmmss>.txt`.
     * API 29+: MediaStore.Downloads. Di bawahnya: getExternalFilesDir.
     * Mengembalikan nama file (tanpa path) atau null bila gagal.
     */
    fun dump(context: Context): String? {
        if (!LOG_SAVER_ENABLED) return null
        return try {
            val lines: List<String> = synchronized(lock) { buffer.toList() }
            val header = buildString {
                appendLine("whisper-log snapshot pid=${android.os.Process.myPid()}")
                appendLine("baris=${lines.size}")
                appendLine("diambil=${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
                appendLine("===========")
                lines.forEach { appendLine(it) }
            }
            val fileName = "whisper-log-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.txt"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val resolver = context.contentResolver
                resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)?.let { uri ->
                    resolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(header) }
                }
                fileName
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: context.getExternalFilesDir(null) ?: context.filesDir
                val target = File(dir, fileName)
                target.writeText(header)
                fileName
            }
        } catch (e: Exception) {
            Log.w(TAG, "LOGSAVER dump gagal: ${e.message ?: e.javaClass.simpleName}")
            null
        }
    }
}
