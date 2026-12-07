package com.example.still_wave_music_player.playback

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.round

/** Pure-Kotlin, diagnostic-only beat alignment planning for Auto Mix. */
data class AlignPlan(
    val sejajar: Boolean,
    val alasan: String,
    val geserMs: Long,
    val targetPosAMs: Long,
    val ketukASec: Double,
    val ketukBSec: Double,
    val tengahMs: Long,
    val selisihBpmPersen: Double,
    val geseranUjungMs: Double,
    val latensiMs: Long = 0L,
    val panggilPosAMs: Long = targetPosAMs - latensiMs
)

object BeatAligner {
    const val LEAD_MS = 120L
    const val MAKS_GESER_MS = 900L
    const val INLIER_MIN = 0.75
    const val RMS_MAKS_MS = 20.0
    const val DIPAKAI_MIN = 20
    const val TEMPO_BEDA_MAKS = 0.04

    fun wrapOffset(offsetSec: Double, periodSec: Double): Double {
        if (!offsetSec.isFinite() || !periodSec.isFinite() || periodSec <= 0.0) return Double.NaN
        val half = periodSec / 2.0
        return ((offsetSec + half) - periodSec * kotlin.math.floor((offsetSec + half) / periodSec)) - half
    }

    fun cukupWaktu(
        geserMs: Long,
        blendMs: Long,
        sisaUntukLimitMs: Long,
        marginMs: Long = 100L
    ): Boolean = geserMs + blendMs <= sisaUntukLimitMs - marginMs

    fun plan(
        aGrid: BeatGrid?,
        bGrid: BeatGrid?,
        aPosMs: Long,
        blendMs: Long,
        latensiMs: Long = 0L
    ): AlignPlan {
        fun failed(reason: String, l: Long = latensiMs) = AlignPlan(
            false, reason, 0L, 0L, 0.0, 0.0, 0L, 0.0, 0.0, l, -l
        )
        if (aGrid == null) return failed("grid A tidak ada")
        if (bGrid == null) return failed("grid B tidak ada")

        fun valid(g: BeatGrid): Boolean = g.periodSec.isFinite() && g.periodSec > 0.0 &&
            g.phaseSec.isFinite() && g.bpm.isFinite() && g.bpm > 0.0 &&
            g.inlier.isFinite() && g.rmsMs.isFinite() &&
            g.firstInlierSec.isFinite() && g.lastInlierSec.isFinite() &&
            g.firstInlierSec <= g.lastInlierSec
        if (!valid(aGrid) || !valid(bGrid)) return failed("grid tidak valid")

        for ((name, g) in listOf("A" to aGrid, "B" to bGrid)) {
            if (g.inlier < INLIER_MIN) return failed("inlier$name=${g.inlier}<$INLIER_MIN")
            if (g.rmsMs > RMS_MAKS_MS) return failed("rms$name=${g.rmsMs}>$RMS_MAKS_MS")
            if (g.beatDipakai < DIPAKAI_MIN) return failed("beatDipakai$name=${g.beatDipakai}<$DIPAKAI_MIN")
        }
        val tempoDifference = abs(aGrid.bpm - bGrid.bpm) / aGrid.bpm
        if (!tempoDifference.isFinite() || tempoDifference > TEMPO_BEDA_MAKS) {
            return failed("tempo beda=${tempoDifference} >$TEMPO_BEDA_MAKS")
        }
        val h = blendMs / 2000.0
        if (!h.isFinite() || h < bGrid.firstInlierSec || h > bGrid.lastInlierSec) {
            return failed("B tidak didukung data di h=$h")
        }
        val nBDouble = round((h - bGrid.phaseSec) / bGrid.periodSec)
        if (!nBDouble.isFinite() || nBDouble < Int.MIN_VALUE || nBDouble > Int.MAX_VALUE) return failed("grid tidak valid")
        val ketukB = bGrid.timeOf(nBDouble.toInt())
        val nADouble = ceil((aPosMs / 1000.0 + (LEAD_MS + latensiMs) / 1000.0 + ketukB - aGrid.phaseSec) / aGrid.periodSec)
        if (!nADouble.isFinite() || nADouble < Int.MIN_VALUE || nADouble > Int.MAX_VALUE) return failed("grid tidak valid")
        val ketukA = aGrid.timeOf(nADouble.toInt())
        val targetStartA = ketukA - ketukB
        val targetPosDouble = targetStartA * 1000.0
        if (!ketukA.isFinite() || !ketukB.isFinite() || !targetPosDouble.isFinite() ||
            targetPosDouble < Long.MIN_VALUE.toDouble() || targetPosDouble > Long.MAX_VALUE.toDouble()) return failed("grid tidak valid")
        val targetPos = round(targetPosDouble).toLong()
        val callPos = targetPos - latensiMs
        val shift = callPos - aPosMs
        val middleMs = blendMs / 2L
        val bpmPercent = 100.0 * abs(aGrid.bpm - bGrid.bpm) / aGrid.bpm
        val endDrift = (h / ((aGrid.periodSec + bGrid.periodSec) / 2.0)) *
            abs(aGrid.periodSec - bGrid.periodSec) * 1000.0
        if (ketukA < aGrid.firstInlierSec || ketukA > aGrid.lastInlierSec + 0.5) {
            return failed("A tidak didukung data di ketukan")
        }
        if (shift > MAKS_GESER_MS) return failed("geser terlalu jauh: $shift>$MAKS_GESER_MS")
        return AlignPlan(
            sejajar = true,
            alasan = "sejajar",
            geserMs = shift,
            targetPosAMs = targetPos,
            ketukASec = ketukA,
            ketukBSec = ketukB,
            tengahMs = middleMs,
            selisihBpmPersen = bpmPercent,
            geseranUjungMs = endDrift,
            latensiMs = latensiMs,
            panggilPosAMs = callPos
        )
    }
}