package com.example.still_wave_music_player.playback

import org.json.JSONObject

/**
 * Struktur profil ketukan yang disimpan di cache profil analisis lagu (SPIKE-C3b).
 * Masing-masing kisi berupa [BeatGrid] yang sudah memuat periode, fase, dan
 * batas inlier pertama/terakhir. [bpm] adalah hasil [BeatPostprocessor.robustTempo]
 * (null jika analisis gagal). [seluruh]/[awal]/[akhir] adalah kisi opsional.
 */
internal data class BeatProfile(
    val durasiAnalisisSec: Double,
    val bpm: Double?,
    val jumlahBeat: Int,
    val cakupan: Double,
    val seluruh: BeatGrid?,
    val awal: BeatGrid?,
    val akhir: BeatGrid?
)

/**
 * Codec JSON untuk [BeatProfile] yang memakai format yang sama dengan cache profil
 * (org.json, tanpa library baru). Semua Double di-encode sebagai double eksak agar
 * round-trip tetap identik.
 */
internal object BeatProfileCodec {

    fun encodeGrid(g: BeatGrid): JSONObject = JSONObject().apply {
        put("periodSec", g.periodSec)
        put("phaseSec", g.phaseSec)
        put("bpm", g.bpm)
        put("beatDipakai", g.beatDipakai)
        put("beatTotal", g.beatTotal)
        put("inlier", g.inlier)
        put("isi", g.isi)
        put("rmsMs", g.rmsMs)
        put("firstInlierSec", g.firstInlierSec)
        put("lastInlierSec", g.lastInlierSec)
    }

    fun decodeGrid(json: JSONObject): BeatGrid = BeatGrid(
        periodSec = json.optDouble("periodSec", 0.0),
        phaseSec = json.optDouble("phaseSec", 0.0),
        bpm = json.optDouble("bpm", 0.0),
        beatDipakai = json.optInt("beatDipakai", 0),
        beatTotal = json.optInt("beatTotal", 0),
        inlier = json.optDouble("inlier", 0.0),
        isi = json.optDouble("isi", 0.0),
        rmsMs = json.optDouble("rmsMs", 0.0),
        firstInlierSec = json.optDouble("firstInlierSec", 0.0),
        lastInlierSec = json.optDouble("lastInlierSec", 0.0)
    )

    fun encode(beat: BeatProfile): JSONObject = JSONObject().apply {
        put("durasiAnalisisSec", beat.durasiAnalisisSec)
        if (beat.bpm == null) put("bpm", JSONObject.NULL) else put("bpm", beat.bpm)
        put("jumlahBeat", beat.jumlahBeat)
        put("cakupan", beat.cakupan)
        put("seluruh", beat.seluruh?.let { encodeGrid(it) } ?: JSONObject.NULL)
        put("awal", beat.awal?.let { encodeGrid(it) } ?: JSONObject.NULL)
        put("akhir", beat.akhir?.let { encodeGrid(it) } ?: JSONObject.NULL)
    }

    fun decode(json: JSONObject): BeatProfile {
        fun optGrid(key: String): BeatGrid? {
            if (json.isNull(key) || !json.has(key)) return null
            val obj = json.optJSONObject(key) ?: return null
            return decodeGrid(obj)
        }
        val bpmVal: Double? =
            if (json.has("bpm") && !json.isNull("bpm")) json.optDouble("bpm", 0.0) else null
        return BeatProfile(
            durasiAnalisisSec = json.optDouble("durasiAnalisisSec", 0.0),
            bpm = bpmVal,
            jumlahBeat = json.optInt("jumlahBeat", 0),
            cakupan = json.optDouble("cakupan", 0.0),
            seluruh = optGrid("seluruh"),
            awal = optGrid("awal"),
            akhir = optGrid("akhir")
        )
    }
}
