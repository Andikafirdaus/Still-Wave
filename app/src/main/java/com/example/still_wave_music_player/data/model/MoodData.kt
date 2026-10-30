package com.example.still_wave_music_player.data.model

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MoodBad
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.SentimentNeutral
import androidx.compose.material.icons.rounded.SentimentVerySatisfied
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Konfigurasi bagian (section) playlist untuk suatu suasana.
 * Dipertahankan karena masih dipakai oleh MoodTiles di SearchScreen.kt.
 */
data class MoodSectionConfig(
    val title: String,
    val searchKeyword: String
)

/**
 * Data lengkap untuk setiap suasana musik.
 *
 * - categoryTitles: daftar judul kategori resmi YouTube Music yang dicocokkan
 *   (tanpa membedakan huruf besar/kecil, abaikan "!" di akhir).
 * - fallbackParams: params kategori cadangan jika pengambilan daftar kategori gagal
 *   atau tidak ada judul yang cocok.
 * - sectionPriority: kata kunci prioritas pengurutan bagian carousel (mis. Galau).
 */
data class MoodConfig(
    val id: String,
    val title: String,
    val solidColor: Color,
    val icon: ImageVector,
    val sections: List<MoodSectionConfig> = emptyList(),
    val categoryTitles: List<String> = emptyList(),
    val fallbackParams: String? = null,
    val sectionPriority: List<String> = emptyList()
)

object MoodData {
    /**
     * Kata kunci untuk menyaring bagian dan playlist regional asing.
     * Mudah diubah sesuai kebutuhan.
     */
    val foreignRegionKeywords: List<String> = listOf(
        "bollywood", "india", "arab", "punjabi", "turk", "iraq"
    )

    val moods: List<MoodConfig> = listOf(
        MoodConfig(
            id = "sedih",
            title = "Sedih",
            solidColor = Color(0xFF374151),
            icon = Icons.Rounded.MoodBad,
            sections = listOf(
                MoodSectionConfig("Galau Indonesia", "Galau Indonesia"),
                MoodSectionConfig("Sad Hits", "Sad Hits Pop"),
                MoodSectionConfig("Akustik Sendu", "Akustik Sedih"),
                MoodSectionConfig("Barat Menyayat Hati", "Sad Songs English")
            ),
            categoryTitles = listOf("Sedih"),
            fallbackParams = "ggMPOg1uX3NISTh4UmtWcFgz"
        ),
        MoodConfig(
            id = "galau",
            title = "Galau",
            solidColor = Color(0xFF581C87),
            icon = Icons.Rounded.SentimentNeutral,
            sections = listOf(
                MoodSectionConfig("Galau Pop Indo", "Lagu Galau Indonesia Terbaik"),
                MoodSectionConfig("Patah Hati", "Lagu Patah Hati Populer"),
                MoodSectionConfig("Malam Menangis", "Late Night Sad Vibes"),
                MoodSectionConfig("Nostalgia Sendu", "Kenangan Galau 2000an")
            ),
            categoryTitles = listOf("Sedih"),
            fallbackParams = "ggMPOg1uX3NISTh4UmtWcFgz",
            sectionPriority = listOf("patah hati", "putus cinta", "galau", "heartbreak")
        ),
        MoodConfig(
            id = "santai",
            title = "Santai",
            solidColor = Color(0xFF0F766E),
            icon = Icons.Rounded.Spa,
            sections = listOf(
                MoodSectionConfig("Santai Akustik", "Lagu Santai Akustik"),
                MoodSectionConfig("Kopi Sore", "Acoustic Cafe Chill"),
                MoodSectionConfig("Lo-fi & Cozy", "Lofi Chill Beats"),
                MoodSectionConfig("Indie Santai", "Indie Indonesia Santai")
            ),
            categoryTitles = listOf("Santai"),
            fallbackParams = "ggMPOg1uX1JOQWZFeDByc2Jm"
        ),
        MoodConfig(
            id = "semangat",
            title = "Semangat",
            solidColor = Color(0xFFC2410C),
            icon = Icons.Rounded.LocalFireDepartment,
            sections = listOf(
                MoodSectionConfig("Pemicu Semangat", "Lagu Semangat Kerja Pagi"),
                MoodSectionConfig("Workout & Energy", "Workout Motivation Songs"),
                MoodSectionConfig("Rock Berenergi", "Energetic Pop Rock Hits"),
                MoodSectionConfig("Semangat Berapi", "Upbeat Energy Booster")
            ),
            categoryTitles = listOf("Semangat!", "Semangat"),
            fallbackParams = "ggMPOg1uX2lRZUZiMnNrQnJW"
        ),
        MoodConfig(
            id = "fokus",
            title = "Fokus",
            solidColor = Color(0xFF1D4ED8),
            icon = Icons.Rounded.CenterFocusStrong,
            sections = listOf(
                MoodSectionConfig("Belajar & Kerja", "Music for Studying and Concentration"),
                MoodSectionConfig("Piano Tenang", "Deep Focus Piano"),
                MoodSectionConfig("Ambient & Gelombang", "Ambient Chill Concentration"),
                MoodSectionConfig("Lofi Fokus", "Lofi Study Beats")
            ),
            categoryTitles = listOf("Fokus"),
            fallbackParams = "ggMPOg1uX0NvNGNhWThMYWRh"
        ),
        MoodConfig(
            id = "romantis",
            title = "Romantis",
            solidColor = Color(0xFF9F1239),
            icon = Icons.Rounded.Favorite,
            sections = listOf(
                MoodSectionConfig("Jatuh Cinta", "Lagu Cinta Romantis Indonesia"),
                MoodSectionConfig("Love Songs Hits", "Best Romantic Love Songs"),
                MoodSectionConfig("Akustik Romantis", "Acoustic Love Hits"),
                MoodSectionConfig("Lagu Kasih Sayang", "Sweet Romance Playlist")
            ),
            categoryTitles = listOf("Romantis"),
            fallbackParams = "ggMPOg1uX1JCQnB2QXVYVEIz"
        ),
        MoodConfig(
            id = "pesta",
            title = "Pesta",
            solidColor = Color(0xFFA21CAF),
            icon = Icons.Rounded.Celebration,
            sections = listOf(
                MoodSectionConfig("Party Hits", "Party Dance Hits"),
                MoodSectionConfig("EDM & Club", "Best EDM Dance Party"),
                MoodSectionConfig("Disko Bergoyang", "Disco Pop Hits Indonesia"),
                MoodSectionConfig("Remix Hype", "Club Remix Party")
            ),
            categoryTitles = listOf("Pesta"),
            fallbackParams = "ggMPOg1uXzZIekI0NHRnUXFH"
        ),
        MoodConfig(
            id = "tidur",
            title = "Tidur",
            solidColor = Color(0xFF1F2937),
            icon = Icons.Rounded.NightsStay,
            sections = listOf(
                MoodSectionConfig("Pengantar Tidur", "Deep Sleep Calming Music"),
                MoodSectionConfig("Lullaby Malam", "Night Relaxation Melodies"),
                MoodSectionConfig("Hujan & Tenang", "Rain and Calm Sounds for Sleep"),
                MoodSectionConfig("Piano Lembut", "Soft Piano for Sleeping")
            ),
            categoryTitles = listOf("Tidur"),
            fallbackParams = "ggMPOg1uX1MxaFQ3Z0JMZkN4"
        ),
        MoodConfig(
            id = "bahagia",
            title = "Bahagia",
            solidColor = Color(0xFFA16207),
            icon = Icons.Rounded.SentimentVerySatisfied,
            sections = listOf(
                MoodSectionConfig("Hari Ceria", "Happy Mood Booster Hits"),
                MoodSectionConfig("Senyum Lebar", "Upbeat Feel Good Songs"),
                MoodSectionConfig("Bahagia Indonesia", "Lagu Ceria Menyenangkan"),
                MoodSectionConfig("Pop Gembira", "Sunny Day Pop")
            ),
            categoryTitles = listOf("Merasa senang", "Bahagia"),
            fallbackParams = "ggMPOg1uXzZQbDB5eThLRTQ3"
        ),
        MoodConfig(
            id = "pikiran",
            title = "Pikiran",
            solidColor = Color(0xFF6B21A8),
            icon = Icons.Rounded.Psychology,
            sections = listOf(
                MoodSectionConfig("Merenung Malam", "Late Night Overthinking Music"),
                MoodSectionConfig("Introspeksi Diri", "Soulful Acoustic Reflections"),
                MoodSectionConfig("Melodi Sunyi", "Quiet Mind Instrumental"),
                MoodSectionConfig("Suara Keheningan", "Atmospheric Thoughtful Beats")
            ),
            categoryTitles = listOf("Fokus", "Pikiran"),
            fallbackParams = null
        ),
        MoodConfig(
            id = "nongkrong",
            title = "Nongkrong",
            solidColor = Color(0xFF78350F),
            icon = Icons.Rounded.Coffee,
            sections = listOf(
                MoodSectionConfig("Kopi & Teman", "Lagu Nongkrong Cafe Akustik"),
                MoodSectionConfig("Indie Asik", "Indie Lokal Teman Ngopi"),
                MoodSectionConfig("Chill Bareng", "Easy Listening Hangout"),
                MoodSectionConfig("Sore Bersama", "Afternoon Coffee Grooves")
            ),
            categoryTitles = listOf("Santai", "Bersantai"),
            fallbackParams = null
        ),
        MoodConfig(
            id = "senja",
            title = "Senja",
            solidColor = Color(0xFFC2410C),
            icon = Icons.Rounded.WbTwilight,
            sections = listOf(
                MoodSectionConfig("Penikmat Senja", "Lagu Senja Indie Indonesia"),
                MoodSectionConfig("Matahari Terbenam", "Sunset Vibes Acoustic"),
                MoodSectionConfig("Langit Sore", "Melodi Senja Tenang"),
                MoodSectionConfig("Kopi Senja", "Afternoon Sunset Chill")
            ),
            categoryTitles = listOf("Santai", "Senja"),
            fallbackParams = null
        )
    )

    /**
     * Pemetaan judul kategori RESMI untuk memilih sampul kartu di layar Cari.
     * Pemetaan khusus hanya untuk 4 suasana; suasana lain memakai categoryTitles.
     * Fungsi ini TIDAK mempengaruhi MoodScreen.
     */
    fun coverCategoryTitlesFor(mood: MoodConfig): List<String> {
        return when (mood.id) {
            "bahagia" -> listOf("Merasa senang")
            "nongkrong" -> listOf("Santai")
            "senja" -> listOf("Romantis")
            "pikiran" -> listOf("Fokus")
            else -> mood.categoryTitles
        }
    }

    /**
     * Params cadangan khusus untuk sampul kartu. Suasana lain memakai fallbackParams biasa.
     */
    fun coverFallbackParamsFor(mood: MoodConfig): String? {
        return when (mood.id) {
            "bahagia" -> "ggMPOg1uXzZQbDB5eThLRTQ3"
            "nongkrong" -> "ggMPOg1uX1JOQWZFeDByc2Jm"
            "senja" -> "ggMPOg1uX1JCQnB2QXVYVEIz"
            "pikiran" -> "ggMPOg1uX0NvNGNhWThMYWRh"
            else -> mood.fallbackParams
        }
    }

    fun getMoodByTitle(title: String): MoodConfig {
        return moods.firstOrNull { it.title.equals(title, ignoreCase = true) }
            ?: moods.firstOrNull { it.id.equals(title, ignoreCase = true) }
            ?: MoodConfig(
                id = title.lowercase(),
                title = title,
                solidColor = Color(0xFF1E293B),
                icon = Icons.Rounded.Spa,
                sections = listOf(
                    MoodSectionConfig("Hits Populer", "$title Hits"),
                    MoodSectionConfig("Indonesia", "$title Indonesia"),
                    MoodSectionConfig("Santai & Akustik", "$title Akustik"),
                    MoodSectionConfig("Terbaik", "$title Terbaik")
                ),
                categoryTitles = listOf(title),
                fallbackParams = null
            )
    }
}