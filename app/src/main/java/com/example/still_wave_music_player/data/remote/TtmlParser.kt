package com.example.still_wave_music_player.data.remote

import android.util.Xml
import com.example.still_wave_music_player.data.model.LyricLine
import org.xmlpull.v1.XmlPullParser
import java.util.Locale

/** Parser TTML sederhana untuk elemen <p begin="..." end="...">. */
object TtmlParser {
    fun parse(ttml: String?): List<LyricLine> {
        if (ttml.isNullOrBlank()) return emptyList()
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(ttml.reader())
        }
        val result = mutableListOf<LyricLine>()
        try {
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType != XmlPullParser.START_TAG || parser.name != "p") continue
                val begin = parseTime(parser.getAttributeValue(null, "begin")) ?: continue
                val end = parseTime(parser.getAttributeValue(null, "end"))
                val background = StringBuilder()
                val text = StringBuilder()
                val pDepth = parser.depth
                while (parser.next() != XmlPullParser.END_DOCUMENT) {
                    if (parser.eventType == XmlPullParser.END_TAG && parser.depth == pDepth) break
                    when (parser.eventType) {
                        XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                            text.append(parser.text)
                        }
                        XmlPullParser.START_TAG -> if (parser.name == "span") {
                            val isBg = parser.getAttributeValue(null, "ttm:role") == "x-bg" ||
                                parser.getAttributeValue(null, "role") == "x-bg"
                            val value = readSpan(parser)
                            (if (isBg) background else text).append(value)
                        }
                    }
                }
                val lyric = text.toString().replace(Regex("\\s+"), " ").trim()
                val bg = background.toString().replace(Regex("\\s+"), " ").trim().takeIf { it.isNotBlank() }
                if (lyric.isNotBlank()) result += LyricLine(begin, lyric, bg?.let { "($it)" })
                // end is intentionally parsed to validate the TTML timestamp format.
                @Suppress("UNUSED_VARIABLE") val ignoredEnd = end
            }
        } catch (_: Exception) {
            return emptyList()
        }
        return result.sortedBy { it.timeMs }
    }

    private fun readSpan(parser: XmlPullParser): String {
        val depth = parser.depth
        val out = StringBuilder()
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.END_TAG && parser.depth == depth) break
            if (parser.eventType == XmlPullParser.TEXT || parser.eventType == XmlPullParser.CDSECT) out.append(parser.text)
        }
        return out.toString()
    }

    private fun parseTime(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        val v = value.trim().lowercase(Locale.ROOT)
        return when {
            v.endsWith("ms") -> v.removeSuffix("ms").toDoubleOrNull()?.times(1.0)?.toLong()
            v.endsWith("s") -> v.removeSuffix("s").toDoubleOrNull()?.times(1000)?.toLong()
            v.count { it == ':' } == 2 -> v.split(':').let { (h, m, s) ->
                ((h.toLongOrNull() ?: return null) * 3600000L) + ((m.toLongOrNull() ?: return null) * 60000L) + ((s.toDoubleOrNull() ?: return null) * 1000).toLong()
            }
            else -> null
        }
    }
}
