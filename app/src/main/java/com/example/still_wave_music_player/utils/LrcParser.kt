package com.example.still_wave_music_player.utils

import com.example.still_wave_music_player.data.model.LyricLine

/**
 * Parser format lirik tersinkron (.lrc).
 * Mendukung stempel waktu format [mm:ss.xx], [mm:ss.xxx], dan [mm:ss:xx],
 * satu baris dengan banyak stempel waktu, mengabaikan tag metadata seperti [ar:],
 * dan mengembalikan daftar LyricLine terurut berdasarkan waktu.
 */
object LrcParser {

    // Format: [mm:ss.xx], [mm:ss.xxx], atau [mm:ss:xx] (desimal detik 2 digit dengan:)
    // Grup 1: menit, Grup 2: detik, Grup 3: desimal detik (dengan atau tanpa titik)
    private val TIMESTAMP_REGEX = Regex("""\[(\d{1,2}):(\d{2})([.:])(\d{2,3})?\]""")
    private val TAG_REGEX = Regex("""^\[[a-zA-Z]+:.*\]""")

    fun parse(lrcContent: String?): List<LyricLine> {
        if (lrcContent.isNullOrBlank()) return emptyList()

        val result = mutableListOf<LyricLine>()
        val lines = lrcContent.lines()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            // Abaikan tag metadata seperti [ar:Artis], [ti:Judul], [offset:0], dll.
            if (TAG_REGEX.matches(line)) continue

            val matchResults = TIMESTAMP_REGEX.findAll(line).toList()
            if (matchResults.isEmpty()) continue

            // Bersihkan teks dari stempel waktu
            val text = line.replace(TIMESTAMP_REGEX, "").trim()

            for (match in matchResults) {
                val min = match.groupValues[1].toLongOrNull() ?: 0L
                val sec = match.groupValues[2].toLongOrNull() ?: 0L
                val sep = match.groupValues.getOrNull(3).orEmpty()
                val fracStr = match.groupValues.getOrNull(4).orEmpty()
                val ms = if (fracStr.isNotEmpty()) {
                    // Jika separator adalah ':', maka fracStr adalah desimal detik (2-3 digit)
                    // Misal: [03:45:23] -> 23/100 detik = 230ms
                    // Jika separator adalah '.', maka fracStr adalah pecahan detik
                    // Misal: [03:45.23] -> 230ms, [03:45.234] -> 234ms
                    if (sep == ":") {
                        // Format mm:ss:xx - desimal detik 2 digit
                        // 23 -> 230ms (23/100 detik)
                        fracStr.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
                    } else {
                        // Format mm:ss.xx atau mm:ss.xxx - pecahan detik
                        fracStr.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
                    }
                } else {
                    0L
                }
                val totalMs = (min * 60L + sec) * 1000L + ms
                result.add(LyricLine(timeMs = totalMs, text = text))
            }
        }

        return result.sortedBy { it.timeMs }
    }
}
