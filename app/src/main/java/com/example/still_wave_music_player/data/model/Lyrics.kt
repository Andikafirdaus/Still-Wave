package com.example.still_wave_music_player.data.model

/**
 * Baris lirik lagu dengan stempel waktu dalam milidetik.
 */
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val background: String? = null
)

/**
 * State status lirik untuk UI pemutar.
 *
 * [Plain] dan [Synced] membawa [source] (mis. "LRCLIB" atau "NetEase") supaya UI bisa
 * menampilkan asal lirik. [Error] berarti sumber gagal dihubungi (bukan "lagu tanpa lirik")
 * dan TIDAK disimpan ke cache, sehingga akan dicoba lagi pada pemutaran berikutnya.
 */
sealed class LyricsUiState {
    data object Loading : LyricsUiState()
    data object NotFound : LyricsUiState()
    data object Instrumental : LyricsUiState()
    data class Plain(val text: String, val source: String = "") : LyricsUiState()
    data class Synced(val lines: List<LyricLine>, val source: String = "") : LyricsUiState()
    data class Error(val message: String) : LyricsUiState()
}