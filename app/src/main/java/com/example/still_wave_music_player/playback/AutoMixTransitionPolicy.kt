package com.example.still_wave_music_player.playback

import com.example.still_wave_music_player.utils.DevicePerformanceProfile

/**
 * Kebijakan transisi Auto Mix.
 *
 * Kebijakan ini sengaja terpisah dari player agar tahap dual-deck nanti dapat
 * memakai aturan eligibility yang sama tanpa mengubah MediaSession secara langsung.
 */
object AutoMixTransitionPolicy {
    fun canUseOverlap(
        autoMixEnabled: Boolean,
        profile: DevicePerformanceProfile,
        currentIsOnline: Boolean,
        nextIsOnline: Boolean,
        listeningTogether: Boolean,
        repeatOne: Boolean
    ): Boolean {
        return autoMixEnabled &&
            profile == DevicePerformanceProfile.PENUH &&
            currentIsOnline &&
            nextIsOnline &&
            !listeningTogether &&
            !repeatOne
    }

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
