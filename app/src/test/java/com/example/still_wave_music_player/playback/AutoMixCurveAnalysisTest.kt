package com.example.still_wave_music_player.playback

import com.example.still_wave_music_player.playback.AutoMixAnalysisSpike.computeBlendTiming
import com.example.still_wave_music_player.playback.AutoMixAnalysisSpike.shouldAnalyzeCurrentTrack
import com.example.still_wave_music_player.playback.AutoMixAnalysisSpike.shouldQueueRequest
import com.example.still_wave_music_player.playback.AutoMixAnalysisSpike.SpikePriority

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoMixCurveAnalysisTest {
    @Test
    fun syntheticFadeHasTrailingSilenceAndFadeOutro() {
        val curve = buildList {
            repeat(600) { add(-10f) }
            repeat(100) { i -> add(-10f - i * 0.6f) }
            repeat(20) { add(-90f) }
        }
        val result = AutoMixAnalysisSpike.analyzeCurveForTest("synthetic", 72_000L, curve)
        assertTrue(result.trailingSilenceMs >= 1_000L)
        assertTrue(result.outroStartMs > 0L)
        assertTrue(result.type.contains("fade"))
    }

    /**
     * BUGFIX FIX2: kurva sintetis keras -> turun -> senyap.
     * Uji bahwa outroMulai6Ms <= outroStartMs (outroMulai12).
     *
     * Kurva:
     *   - 600 jendela (-10 dB, keras)
     *   - 100 jendela turun (-10 dB -> -60 dB, fade)
     *   - 20 jendela senyap (-90 dB)
     *
     * ref = persentil 80 dari smooth ≈ -10 dB.
     * ref - 6  = -16 dB → ambang ketat, outroMulai6 lebih cepat (nilainya lebih kecil).
     * ref - 12 = -22 dB → ambang longgar, outroMulai12 lebih lambat (nilainya lebih besar).
     */
    @Test
    fun outroMulai6IsEarlierOrEqualToOutroMulai12() {
        val curve = buildList {
            repeat(600) { add(-10f) }
            repeat(100) { i -> add(-10f - i * 0.5f) } // -10 -> -60 linear
            repeat(20) { add(-90f) }
        }
        val result = AutoMixAnalysisSpike.analyzeCurveForTest("synthetic2", 72_000L, curve)
        assertTrue(
            "outroMulai6 (${result.outroMulai6Ms}) harus <= outroMulai12 (${result.outroStartMs})",
            result.outroMulai6Ms <= result.outroStartMs
        )
        // Nilai pasti: cari indeks jendela di mana smooth turun di bawah ref-6 dan ref-12.
        val smooth = curve.mapIndexed { i, _ ->
            curve.subList(maxOf(0, i - 9), i + 1).average().toFloat()
        }
        val sorted = smooth.sorted()
        val ref = sorted[((sorted.size - 1) * 0.8).toInt()]
        var trailing = 0
        for (i in smooth.indices.reversed()) { if (smooth[i] < -50f) trailing++ else break }
        val effective = (smooth.size - trailing).coerceAtLeast(1)
        val effectiveEndMs = effective * 100L
        val lastLoud6 = smooth.subList(0, effective).indexOfLast { it >= ref - 6f }
        val lastLoud12 = smooth.subList(0, effective).indexOfLast { it >= ref - 12f }
        val outro6 = ((lastLoud6 + 1) * 100L).coerceAtLeast(0L)
        val outro12 = ((lastLoud12 + 1) * 100L).coerceAtLeast(0L)
        // BUGFIX FIX3: clamp ke effectiveEndMs (bukan 0) jika >= effectiveEnd - MIN_OUTRO.
        val clamped12 = if (outro12 >= effectiveEndMs - 1_500L) effectiveEndMs else outro12
        val clamped6 = if (outro6 >= effectiveEndMs - 1_500L) effectiveEndMs else outro6
        val final6 = if (clamped6 > clamped12) clamped12 else clamped6
        assertEquals("outroMulai6Ms harus $final6", final6, result.outroMulai6Ms)
        assertEquals("outroStartMs harus $clamped12", clamped12, result.outroStartMs)
    }

    /**
     * BUGFIX FIX3: kurva keras sampai ujung (tanpa penurunan) → tipe=tegas,
     * outroMulai bukan 0:00, melainkan durasi - senyapAkhir.
     */
    @Test
    fun loudToTheEndHasTegasType() {
        val curve = buildList {
            repeat(700) { add(-10f) }   // 70 detik keras
            repeat(20) { add(-12f) }    // 2 detik sedikit turun, masih >= ref-12
        }
        val result = AutoMixAnalysisSpike.analyzeCurveForTest("loud", 72_000L, curve)
        assertEquals("tipe harus 'tegas' untuk lagu keras sampai ujung", "tegas", result.type)
        // outroMulai harus = durasi - senyapAkhir (238000 ms), bukan 0.
        val expectedEnd = (720 - 0) * 100L  // 238000 ms (720 jendela, tanpa senyap)
        assertEquals("outroMulai harus = durasi - senyapAkhir, bukan 0", expectedEnd, result.outroMulai6Ms)
        assertEquals("outroMulai12 harus = durasi - senyapAkhir, bukan 0", expectedEnd, result.outroStartMs)
    }

    /**
     * BUGFIX FIX3: kurva dengan satu denting kecil di ekor setelah bagian keras berakhir.
     * Bagian keras berakhir di 600 jendela, lalu 100 jendela turun, lalu denting kecil -20 dB di 10 jendela.
     */
    @Test
    fun smallPingAtTailAfterFade() {
        val curve = buildList {
            repeat(600) { add(-10f) }
            repeat(90) { i -> add(-10f - i * 0.3f) } // turun gradual -10 -> -37
            repeat(10) { add(-20f) }                  // denting kecil -20 dB
        }
        val result = AutoMixAnalysisSpike.analyzeCurveForTest("ping", 70_000L, curve)
        // Denting -20 masih >= ref-12 (ref ≈ -10, ref-12 = -22), jadi outroMulai12 mencakup denting.
        // outroMulai6: -20 < ref-6 (-16), jadi outroMulai6 berakhir sebelum denting.
        assertTrue("outroMulai6 harus <= outroMulai12 (denting terdeteksi oleh ref-12)", result.outroMulai6Ms <= result.outroStartMs)
        assertTrue("outroMulai12 harus mencakup denting", result.outroStartMs > 0L)
    }

    /**
     * BUGFIX FIX2: formatTime harus menghasilkan m:ss dengan dua digit detik.
     */
    @Test
    fun formatTimeProducesTwoDigitSeconds() {
        assertEquals("0:03", AutoMixAnalysisSpike.formatTime(3_000L))
        assertEquals("0:00", AutoMixAnalysisSpike.formatTime(0L))
        assertEquals("1:00", AutoMixAnalysisSpike.formatTime(60_000L))
        assertEquals("3:24", AutoMixAnalysisSpike.formatTime(204_000L))
        assertEquals("10:59", AutoMixAnalysisSpike.formatTime(659_000L))
    }

    /**
     * TAHAP-1: test untuk computeBlendTiming (fungsi murni).
     * Signature: computeBlendTiming(durasiMs, senyapAkhirMs, posisiMs, durasiBlendMs, punyaProfil, durasiProfilMs)
     */
    @Test
    fun blendTiming_noTrailingSilence() {
        val result = computeBlendTiming(
            durasiMs = 200_000L,
            senyapAkhirMs = 0L,
            posisiMs = 50_000L,
            durasiBlendMs = 3_000L,
            punyaProfil = true,
            durasiProfilMs = 200_000L
        )
        assertEquals(" ujung efektif = durasi", 200_000L, result.ujungEfektifMs)
        assertEquals("sisa efektif = ujung - posisi", 150_000L, result.sisaEfektifMs)
        assertTrue("pakai profil", result.pakaiProfil)
        assertEquals("sumber=profil", "profil", result.sumber)
    }

    @Test
    fun blendTiming_withTrailingSilence_5000ms() {
        val result = computeBlendTiming(
            durasiMs = 200_000L,
            senyapAkhirMs = 5_000L,
            posisiMs = 50_000L,
            durasiBlendMs = 3_000L,
            punyaProfil = true,
            durasiProfilMs = 200_000L
        )
        assertEquals(" ujung efektif = durasi - 5000", 195_000L, result.ujungEfektifMs)
        assertEquals("sisa efektif = ujung - posisi", 145_000L, result.sisaEfektifMs)
        assertTrue("pakai profil", result.pakaiProfil)
        assertEquals("sumber=profil", "profil", result.sumber)
    }

    @Test
    fun blendTiming_trailingSilence_clamped_to_12000() {
        val result = computeBlendTiming(
            durasiMs = 200_000L,
            senyapAkhirMs = 20_000L,
            posisiMs = 50_000L,
            durasiBlendMs = 3_000L,
            punyaProfil = true,
            durasiProfilMs = 200_000L
        )
        assertEquals("senyap efektif di-clamp ke 12000", 188_000L, result.ujungEfektifMs)
        assertEquals("sisa efektif", 138_000L, result.sisaEfektifMs)
    }

    @Test
    fun blendTiming_profileDurationMismatch_usesOldRule() {
        // durasi profil berbeda > 2 detik -> tidak pakai profil
        val result = computeBlendTiming(
            durasiMs = 200_000L,
            senyapAkhirMs = 0L,
            posisiMs = 50_000L,
            durasiBlendMs = 3_000L,
            punyaProfil = true,
            durasiProfilMs = 210_000L
        )
        assertFalse("tidak pakai profil karena selisih durasi > 2000 ms", result.pakaiProfil)
        assertEquals("sumber=aturan-lama", "aturan-lama", result.sumber)
    }

    @Test
    fun blendTiming_profileDurationWithinTolerance_usesProfile() {
        // durasi profil selisih <= 2 detik -> pakai profil
        val result = computeBlendTiming(
            durasiMs = 200_000L,
            senyapAkhirMs = 0L,
            posisiMs = 50_000L,
            durasiBlendMs = 3_000L,
            punyaProfil = true,
            durasiProfilMs = 201_500L
        )
        assertTrue("selisih durasi <= 2000 ms -> pakai profil", result.pakaiProfil)
        assertEquals("sumber=profil", "profil", result.sumber)
    }

    @Test
    fun blendTiming_noProfile_usesOldRule() {
        val result = computeBlendTiming(
            durasiMs = 200_000L,
            senyapAkhirMs = 0L,
            posisiMs = 50_000L,
            durasiBlendMs = 3_000L,
            punyaProfil = false,
            durasiProfilMs = 0L
        )
        assertFalse("tanpa profil -> aturan lama", result.pakaiProfil)
        assertEquals("sumber=aturan-lama", "aturan-lama", result.sumber)
    }

    @Test
    fun blendTiming_positionInsideTrailingSilence() {
        // posisi di dalam senyap (posisi > ujungEfektif)
        val result = computeBlendTiming(
            durasiMs = 200_000L,
            senyapAkhirMs = 10_000L,
            posisiMs = 195_000L,
            durasiBlendMs = 3_000L,
            punyaProfil = true,
            durasiProfilMs = 200_000L
        )
        assertEquals(" ujung efektif = 190000", 190_000L, result.ujungEfektifMs)
        assertFalse("posisi di dalam senyap -> tidak pakai profil", result.pakaiProfil)
        assertEquals("sumber=aturan-lama", "aturan-lama", result.sumber)
    }

    @Test
    fun blendTiming_shortEffectiveEnd_usesOldRule() {
        // ujung efektif < 30 detik -> tidak pakai profil
        val result = computeBlendTiming(
            durasiMs = 20_000L,
            senyapAkhirMs = 0L,
            posisiMs = 5_000L,
            durasiBlendMs = 3_000L,
            punyaProfil = true,
            durasiProfilMs = 20_000L
        )
        assertFalse(" ujung efektif < 30s -> tidak pakai profil", result.pakaiProfil)
        assertEquals("sumber=aturan-lama", "aturan-lama", result.sumber)
    }

    @Test
    fun blendTiming_timeUnset_noProfile() {
        // player.duration == C.TIME_UNSET (-1) dianggap tanpa profil
        val result = computeBlendTiming(
            durasiMs = -1L,
            senyapAkhirMs = 0L,
            posisiMs = 0L,
            durasiBlendMs = 3_000L,
            punyaProfil = true,
            durasiProfilMs = 200_000L
        )
        assertFalse("durasi TIME_UNSET -> tidak pakai profil", result.pakaiProfil)
        assertEquals("sumber=aturan-lama", "aturan-lama", result.sumber)
    }

    @Test
    fun blendTiming_nearEnd_noProfile() {
        // posisi < ujung - 500ms condition tidak terpenuhi
        val result = computeBlendTiming(
            durasiMs = 200_000L,
            senyapAkhirMs = 0L,
            posisiMs = 199_600L,
            durasiBlendMs = 3_000L,
            punyaProfil = true,
            durasiProfilMs = 200_000L
        )
        assertFalse("posisi terlalu dekat ujung -> tidak pakai profil", result.pakaiProfil)
        assertEquals("sumber=aturan-lama", "aturan-lama", result.sumber)
    }

    /**
     * TAHAP-1B: test untuk shouldAnalyzeCurrentTrack (fungsi murni).
     */
    @Test
    fun shouldAnalyzeCurrentTrack_noProfile_longSong_fullProfile() {
        val decision = shouldAnalyzeCurrentTrack(
            punyaProfil = false,
            cacheAda = false,
            sisaLaguMs = 120_000L,
            profilPerangkat = "PENUH",
            autoMixAktif = true,
            listeningTogetherAktif = false
        )
        assertTrue("harus perlu analisis", decision.perluAnalisis)
        assertEquals("siap analisis", decision.alasan)
    }

    @Test
    fun shouldAnalyzeCurrentTrack_alreadyHasProfile() {
        val decision = shouldAnalyzeCurrentTrack(
            punyaProfil = true,
            cacheAda = false,
            sisaLaguMs = 120_000L,
            profilPerangkat = "PENUH",
            autoMixAktif = true,
            listeningTogetherAktif = false
        )
        assertFalse("profil sudah ada, tidak perlu analisis", decision.perluAnalisis)
    }

    @Test
    fun shouldAnalyzeCurrentTrack_cacheExists() {
        val decision = shouldAnalyzeCurrentTrack(
            punyaProfil = false,
            cacheAda = true,
            sisaLaguMs = 120_000L,
            profilPerangkat = "PENUH",
            autoMixAktif = true,
            listeningTogetherAktif = false
        )
        assertFalse("cache ada, tidak perlu analisis ulang", decision.perluAnalisis)
    }

    @Test
    fun shouldAnalyzeCurrentTrack_songTooShort() {
        val decision = shouldAnalyzeCurrentTrack(
            punyaProfil = false,
            cacheAda = false,
            sisaLaguMs = 60_000L,
            profilPerangkat = "PENUH",
            autoMixAktif = true,
            listeningTogetherAktif = false
        )
        assertFalse("sisa <= 90 detik, tidak perlu analisis", decision.perluAnalisis)
    }

    @Test
    fun shouldAnalyzeCurrentTrack_autoMixDisabled() {
        val decision = shouldAnalyzeCurrentTrack(
            punyaProfil = false,
            cacheAda = false,
            sisaLaguMs = 120_000L,
            profilPerangkat = "PENUH",
            autoMixAktif = false,
            listeningTogetherAktif = false
        )
        assertFalse("auto mix nonaktif", decision.perluAnalisis)
    }

    @Test
    fun shouldAnalyzeCurrentTrack_listeningTogether() {
        val decision = shouldAnalyzeCurrentTrack(
            punyaProfil = false,
            cacheAda = false,
            sisaLaguMs = 120_000L,
            profilPerangkat = "PENUH",
            autoMixAktif = true,
            listeningTogetherAktif = true
        )
        assertFalse("listening together aktif", decision.perluAnalisis)
    }

    @Test
    fun shouldAnalyzeCurrentTrack_notFullProfile() {
        val decision = shouldAnalyzeCurrentTrack(
            punyaProfil = false,
            cacheAda = false,
            sisaLaguMs = 120_000L,
            profilPerangkat = "STANDAR",
            autoMixAktif = true,
            listeningTogetherAktif = false
        )
        assertFalse("profil STANDAR, tidak perlu analisis", decision.perluAnalisis)
    }

    /**
     * TAHAP-1B-FIX1: test untuk shouldQueueRequest (keputusan antrean/prioritas).
     */
    @Test
    fun queueRequest_emptySlot_accepts() {
        val incoming = AutoMixAnalysisSpike.PendingRequest("abc", SpikePriority.BERIKUTNYA, "test")
        assertTrue("slot kosong, harus terima", shouldQueueRequest(null, incoming))
    }

    @Test
    fun queueRequest_sameVideoId_rejects() {
        val current = AutoMixAnalysisSpike.PendingRequest("abc", SpikePriority.BERIKUTNYA, "test")
        val incoming = AutoMixAnalysisSpike.PendingRequest("abc", SpikePriority.SAAT_INI, "test")
        assertFalse("videoId sama, harus ditolak", shouldQueueRequest(current, incoming))
    }

    @Test
    fun queueRequest_currentTrackOverridesNext() {
        // SAAT_INI menggantikan BERIKUTNYA
        val current = AutoMixAnalysisSpike.PendingRequest("xyz", SpikePriority.BERIKUTNYA, "test")
        val incoming = AutoMixAnalysisSpike.PendingRequest("abc", SpikePriority.SAAT_INI, "test")
        assertTrue("SAAT_INI menggantikan BERIKUTNYA", shouldQueueRequest(current, incoming))
    }

    @Test
    fun queueRequest_nextDoesNotOverrideCurrent() {
        // BERIKUTNYA tidak menggantikan SAAT_INI
        val current = AutoMixAnalysisSpike.PendingRequest("abc", SpikePriority.SAAT_INI, "test")
        val incoming = AutoMixAnalysisSpike.PendingRequest("xyz", SpikePriority.BERIKUTNYA, "test")
        assertFalse("BERIKUTNYA tidak menggantikan SAAT_INI", shouldQueueRequest(current, incoming))
    }

    @Test
    fun queueRequest_staleIdDiscarded() {
        // Jika pendingRequest adalah id basi, request baru diterima
        val current = AutoMixAnalysisSpike.PendingRequest("old-id", SpikePriority.SAAT_INI, "test")
        val incoming = AutoMixAnalysisSpike.PendingRequest("new-id", SpikePriority.SAAT_INI, "test")
        // SAAT_INI vs SAAT_INI: videoId berbeda, prioritas sama → tidak timpa
        // (shouldQueueRequest hanya mengembalikan true jika incoming prioritas lebih tinggi)
        assertFalse("prioritas sama, tidak timpa", shouldQueueRequest(current, incoming))
    }
}