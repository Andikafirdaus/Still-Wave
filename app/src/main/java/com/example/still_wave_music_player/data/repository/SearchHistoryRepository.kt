package com.example.still_wave_music_player.data.repository

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/**
 * Repository lokal untuk riwayat pencarian pengguna.
 * Menggunakan SharedPreferences dengan kuota maksimal 30 item, tanpa duplikat,
 * dan pencarian terbaru selalu di posisi paling atas.
 */
class SearchHistoryRepository private constructor(context: Context) {

    companion object {
        private const val PREFS_NAME = "riwayat_pencarian"
        private const val KEY_HISTORY = "daftar_riwayat"
        private const val MAX_HISTORY = 30

        @Volatile
        private var instance: SearchHistoryRepository? = null

        fun getInstance(context: Context): SearchHistoryRepository {
            return instance ?: synchronized(this) {
                instance ?: SearchHistoryRepository(context.applicationContext).also { instance = it }
            }
        }
    }

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _history = MutableStateFlow<List<String>>(loadHistory())
    val history: StateFlow<List<String>> = _history.asStateFlow()

    private fun loadHistory(): List<String> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return try {
            val jsonArray = JSONArray(raw)
            val list = ArrayList<String>(jsonArray.length())
            for (i in 0 until jsonArray.length()) {
                val item = jsonArray.optString(i)?.trim()
                if (!item.isNullOrEmpty()) {
                    list.add(item)
                }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveHistory(list: List<String>) {
        val jsonArray = JSONArray()
        list.forEach { jsonArray.put(it) }
        prefs.edit().putString(KEY_HISTORY, jsonArray.toString()).apply()
        _history.value = list
    }

    /**
     * Menambahkan kueri pencarian ke riwayat.
     * Kueri yang sama akan dihapus terlebih dahulu lalu disisipkan di posisi paling atas.
     * Maksimal 30 riwayat tersimpan.
     */
    fun addSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return

        val current = _history.value.toMutableList()
        current.removeAll { it.equals(trimmed, ignoreCase = true) }
        current.add(0, trimmed)
        val trimmedList = if (current.size > MAX_HISTORY) current.take(MAX_HISTORY) else current
        saveHistory(trimmedList)
    }

    /**
     * Menghapus satu item pencarian dari riwayat.
     */
    fun removeSearch(query: String) {
        val current = _history.value.toMutableList()
        current.removeAll { it.equals(query.trim(), ignoreCase = true) }
        saveHistory(current)
    }

    /**
     * Menghapus semua riwayat pencarian.
     */
    fun clearAll() {
        saveHistory(emptyList())
    }
}
