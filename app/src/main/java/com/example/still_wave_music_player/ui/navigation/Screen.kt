package com.example.still_wave_music_player.ui.navigation

/**
 * Representasi rute navigasi aplikasi Still Wave.
 */
sealed class Screen(val route: String, val title: String) {
    data object Beranda : Screen("beranda", "Beranda")
    data object Pustaka : Screen("pustaka", "Pustaka")
    data object Together : Screen("together", "Bersama")
    data object Cari    : Screen("cari", "Cari")

    data object Pengaturan : Screen("pengaturan", "Pengaturan")

    data object Artis : Screen("artis/{browseId}", "Artis") {
        fun createRoute(browseId: String): String = "artis/$browseId"
    }

    data object Album : Screen("album/{browseId}", "Album") {
        fun createRoute(browseId: String): String = "album/$browseId"
    }

    data object DaftarPutar : Screen("daftarputar/{id}", "Daftar Putar") {
        fun createRoute(id: Long): String = "daftarputar/$id"
    }

    // ── PASTIKAN BAGIAN INI ADA DI DALAM SEALED CLASS ──
    data object Mood : Screen("mood/{moodName}", "Suasana") {
        fun createRoute(moodName: String): String = "mood/$moodName"
    }

    data object OnlinePlaylist : Screen("online_playlist/{browseId}", "Daftar Putar Online") {
        fun createRoute(browseId: String): String = "online_playlist/$browseId"
    }
}