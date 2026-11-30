package com.example.still_wave_music_player.data.repository

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Pilihan mode tema tampilan aplikasi.
 */
enum class ThemeMode {
    SISTEM,
    TERANG,
    GELAP
}

/**
 * Repository penyimpanan pengaturan aplikasi berbasis SharedPreferences "pengaturan".
 * Mengelola opsi putar otomatis lagu serupa (radio), durasi crossfade, dan mode tema.
 */
class SettingsRepository(context: Context) {

    companion object {
        private const val PREFS_NAME = "pengaturan"
        private const val KEY_AUTO_RADIO = "putar_otomatis_radio"
        private const val KEY_CROSSFADE = "crossfade_detik"
        private const val KEY_AUTO_MIX = "auto_mix_aktif"
        private const val KEY_SHOW_LYRICS = "tampilkan_lirik"
        private const val KEY_ANIMATIONS_ENABLED = "animasi_aktif"
        private const val KEY_THEME_MODE = "mode_tema"
        private const val KEY_LIQUID_GLASS = "liquid_glass"
        private const val KEY_EQUALIZER_PRESET = "equalizer_preset"

        @Volatile
        private var instance: SettingsRepository? = null

        fun getInstance(context: Context): SettingsRepository {
            return instance ?: synchronized(this) {
                instance ?: SettingsRepository(context.applicationContext).also { instance = it }
            }
        }
    }

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _isAutoRadioEnabled = MutableStateFlow(prefs.getBoolean(KEY_AUTO_RADIO, true))
    val isAutoRadioEnabled: StateFlow<Boolean> = _isAutoRadioEnabled.asStateFlow()

    private val _crossfadeSeconds = MutableStateFlow(prefs.getInt(KEY_CROSSFADE, 0))
    val crossfadeSeconds: StateFlow<Int> = _crossfadeSeconds.asStateFlow()

    private val _autoMixEnabled = MutableStateFlow(prefs.getBoolean(KEY_AUTO_MIX, false))
    val autoMixEnabled: StateFlow<Boolean> = _autoMixEnabled.asStateFlow()

    private val _isLyricsEnabled = MutableStateFlow(prefs.getBoolean(KEY_SHOW_LYRICS, true))
    val isLyricsEnabled: StateFlow<Boolean> = _isLyricsEnabled.asStateFlow()

    private val _animationsEnabled = MutableStateFlow(prefs.getBoolean(KEY_ANIMATIONS_ENABLED, true))
    val animationsEnabled: StateFlow<Boolean> = _animationsEnabled.asStateFlow()

    private val _themeMode: MutableStateFlow<ThemeMode> = run {
        val saved = prefs.getString(KEY_THEME_MODE, ThemeMode.SISTEM.name)
        val initial = try {
            ThemeMode.valueOf(saved ?: ThemeMode.SISTEM.name)
        } catch (_: Exception) {
            ThemeMode.SISTEM
        }
        MutableStateFlow(initial)
    }
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _liquidGlassEnabled = MutableStateFlow(prefs.getBoolean(KEY_LIQUID_GLASS, true))
    val liquidGlassEnabled: StateFlow<Boolean> = _liquidGlassEnabled.asStateFlow()

    private val _equalizerPreset = MutableStateFlow(prefs.getString(KEY_EQUALIZER_PRESET, "Datar") ?: "Datar")
    val equalizerPreset: StateFlow<String> = _equalizerPreset.asStateFlow()

    fun setAutoRadioEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_RADIO, enabled).apply()
        _isAutoRadioEnabled.value = enabled
    }

    fun setCrossfadeSeconds(seconds: Int) {
        prefs.edit().putInt(KEY_CROSSFADE, seconds).apply()
        _crossfadeSeconds.value = seconds
    }

    fun setAutoMixEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_MIX, enabled).apply()
        _autoMixEnabled.value = enabled
    }

    fun setLyricsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_LYRICS, enabled).apply()
        _isLyricsEnabled.value = enabled
    }

    fun setAnimationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ANIMATIONS_ENABLED, enabled).apply()
        _animationsEnabled.value = enabled
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _themeMode.value = mode
    }

    fun setLiquidGlassEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LIQUID_GLASS, enabled).apply()
        _liquidGlassEnabled.value = enabled
    }

    fun setEqualizerPreset(preset: String) {
        prefs.edit().putString(KEY_EQUALIZER_PRESET, preset).apply()
        _equalizerPreset.value = preset
    }
}
