package com.example.still_wave_music_player.playback

import com.example.still_wave_music_player.data.repository.AutoMixMode
import com.example.still_wave_music_player.utils.DevicePerformanceProfile

/**
 * Kebijakan transisi Auto Mix.
 *
 * Kebijakan ini sengaja terpisah dari player agar tahap dual-deck dapat memakai
 * aturan eligibility yang sama tanpa mengubah MediaSession secara langsung.
 */
object AutoMixTransitionPolicy {
    /**
     * Apakah blend dua pemutar boleh dipakai, berdasarkan mode Auto Mix dan
     * kemampuan perangkat. Syarat lain (online, Listening Together, Repeat One)
     * tetap dicek di pemanggil.
     */
    fun blendAllowed(
        autoMixEnabled: Boolean,
        mode: AutoMixMode,
        basicRequirementsMet: Boolean
    ): Boolean {
        if (!autoMixEnabled) return false
        return when (mode) {
            AutoMixMode.SEDERHANA -> false
            AutoMixMode.SELALU_BLEND -> true
            AutoMixMode.OTOMATIS -> basicRequirementsMet
        }
    }

    fun canUseOverlap(
        autoMixEnabled: Boolean,
        mode: AutoMixMode,
        basicRequirementsMet: Boolean,
        currentIsOnline: Boolean,
        nextIsOnline: Boolean,
        listeningTogether: Boolean,
        repeatOne: Boolean
    ): Boolean {
        return blendAllowed(autoMixEnabled, mode, basicRequirementsMet) &&
            currentIsOnline &&
            nextIsOnline &&
            !listeningTogether &&
            !repeatOne
    }

    /**
     * TIDAK DIPAKAI LAGI: durasi crossfade pengguna kini diabaikan karena
     * Auto Mix memakai durasi adaptif (8/6/3 detik) dan cadangan memakai
     * konstanta FALLBACK_FADE_MS. Dipertahankan hanya agar pembersihan
     * ditunda ke tahap berikutnya.
     */
    @Deprecated("Pengaturan crossfade pengguna tidak dipakai lagi; pakai durasi adaptif Auto Mix / FALLBACK_FADE_MS")
    fun crossfadeSeconds(
        configuredSeconds: Int,
        autoMixEnabled: Boolean,
        profile: DevicePerformanceProfile
    ): Int {
        if (!autoMixEnabled) return configuredSeconds
        return when (profile) {
            DevicePerformanceProfile.RINGAN -> configuredSeconds.coerceIn(1, 3)
            DevicePerformanceProfile.STANDAR -> configuredSeconds.coerceAtLeast(5)
            DevicePerformanceProfile.PENUH -> configuredSeconds.coerceAtLeast(8)
        }
    }
}
