package com.example.still_wave_music_player.utils

import android.app.ActivityManager
import android.content.Context
import android.os.Build

/** Profil ringan kemampuan perangkat untuk menyesuaikan fitur Auto Mix. */
enum class DevicePerformanceProfile {
    RINGAN,
    STANDAR,
    PENUH
}

object DevicePerformance {
    fun detect(context: Context): DevicePerformanceProfile {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memoryInfo)

        val totalRamGb = memoryInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
        val cpuCores = Runtime.getRuntime().availableProcessors()
        val lowRam = activityManager?.isLowRamDevice == true

        return when {
            lowRam || totalRamGb < 3.0 || cpuCores <= 4 -> DevicePerformanceProfile.RINGAN
            totalRamGb >= 6.0 && cpuCores >= 8 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                DevicePerformanceProfile.PENUH
            }
            else -> DevicePerformanceProfile.STANDAR
        }
    }

    /**
     * Syarat minimum untuk blend dua pemutar pada mode Otomatis:
     * bukan perangkat low-RAM dan RAM total minimal 3 GB.
     */
    fun basicBlendRequirementsMet(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mem = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(mem)
        val totalRamGb = mem.totalMem / (1024.0 * 1024.0 * 1024.0)
        val lowRam = am?.isLowRamDevice == true
        return !lowRam && totalRamGb >= 3.0
    }
}
