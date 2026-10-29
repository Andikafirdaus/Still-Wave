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
 */
data class MoodSectionConfig(
    val title: String,
    val searchKeyword: String
)

/**
 * Data lengkap untuk setiap suasana musik.
 */
data class MoodConfig(
    val id: String,
    val title: String,
    val solidColor: Color,
    val icon: ImageVector,
    val sections: List<MoodSectionConfig>
)

object MoodData {
    val moods: List<MoodConfig> = listOf(
        MoodConfig(
            id = "sedih",
            title = "Sedih",
            solidColor = Color(0xFF374151), // Abu-abu gelap elegan
            icon = Icons.Rounded.MoodBad,
            sections = listOf(
                MoodSectionConfig("Galau Indonesia", "Galau Indonesia"),
                MoodSectionConfig("Sad Hits", "Sad Hits Pop"),
                MoodSectionConfig("Akustik Sendu", "Akustik Sedih"),
                MoodSectionConfig("Barat Menyayat Hati", "Sad Songs English")
            )
        ),
        MoodConfig(
            id = "galau",
            title = "Galau",
            solidColor = Color(0xFF581C87), // Ungu malam
            icon = Icons.Rounded.SentimentNeutral,
            sections = listOf(
                MoodSectionConfig("Galau Pop Indo", "Lagu Galau Indonesia Terbaik"),
                MoodSectionConfig("Patah Hati", "Lagu Patah Hati Populer"),
                MoodSectionConfig("Malam Menangis", "Late Night Sad Vibes"),
                MoodSectionConfig("Nostalgia Sendu", "Kenangan Galau 2000an")
            )
        ),
        MoodConfig(
            id = "santai",
            title = "Santai",
            solidColor = Color(0xFF0F766E), // Teal sejuk
            icon = Icons.Rounded.Spa,
            sections = listOf(
                MoodSectionConfig("Santai Akustik", "Lagu Santai Akustik"),
                MoodSectionConfig("Kopi Sore", "Acoustic Cafe Chill"),
                MoodSectionConfig("Lo-fi & Cozy", "Lofi Chill Beats"),
                MoodSectionConfig("Indie Santai", "Indie Indonesia Santai")
            )
        ),
        MoodConfig(
            id = "semangat",
            title = "Semangat",
            solidColor = Color(0xFFC2410C), // Oranye hangat
            icon = Icons.Rounded.LocalFireDepartment,
            sections = listOf(
                MoodSectionConfig("Pemicu Semangat", "Lagu Semangat Kerja Pagi"),
                MoodSectionConfig("Workout & Energy", "Workout Motivation Songs"),
                MoodSectionConfig("Rock Berenergi", "Energetic Pop Rock Hits"),
                MoodSectionConfig("Semangat Berapi", "Upbeat Energy Booster")
            )
        ),
        MoodConfig(
            id = "fokus",
            title = "Fokus",
            solidColor = Color(0xFF1D4ED8), // Biru fokus
            icon = Icons.Rounded.CenterFocusStrong,
            sections = listOf(
                MoodSectionConfig("Belajar & Kerja", "Music for Studying and Concentration"),
                MoodSectionConfig("Piano Tenang", "Deep Focus Piano"),
                MoodSectionConfig("Ambient & Gelombang", "Ambient Chill Concentration"),
                MoodSectionConfig("Lofi Fokus", "Lofi Study Beats")
            )
        ),
        MoodConfig(
            id = "romantis",
            title = "Romantis",
            solidColor = Color(0xFF9F1239), // Rose pekat
            icon = Icons.Rounded.Favorite,
            sections = listOf(
                MoodSectionConfig("Jatuh Cinta", "Lagu Cinta Romantis Indonesia"),
                MoodSectionConfig("Love Songs Hits", "Best Romantic Love Songs"),
                MoodSectionConfig("Akustik Romantis", "Acoustic Love Hits"),
                MoodSectionConfig("Lagu Kasih Sayang", "Sweet Romance Playlist")
            )
        ),
        MoodConfig(
            id = "pesta",
            title = "Pesta",
            solidColor = Color(0xFFA21CAF), // Magenta pesta
            icon = Icons.Rounded.Celebration,
            sections = listOf(
                MoodSectionConfig("Party Hits", "Party Dance Hits"),
                MoodSectionConfig("EDM & Club", "Best EDM Dance Party"),
                MoodSectionConfig("Disko Bergoyang", "Disco Pop Hits Indonesia"),
                MoodSectionConfig("Remix Hype", "Club Remix Party")
            )
        ),
        MoodConfig(
            id = "tidur",
            title = "Tidur",
            solidColor = Color(0xFF1F2937), // Biru kelam
            icon = Icons.Rounded.NightsStay,
            sections = listOf(
                MoodSectionConfig("Pengantar Tidur", "Deep Sleep Calming Music"),
                MoodSectionConfig("Lullaby Malam", "Night Relaxation Melodies"),
                MoodSectionConfig("Hujan & Tenang", "Rain and Calm Sounds for Sleep"),
                MoodSectionConfig("Piano Lembut", "Soft Piano for Sleeping")
            )
        ),
        MoodConfig(
            id = "bahagia",
            title = "Bahagia",
            solidColor = Color(0xFFA16207), // Emas keceriaan
            icon = Icons.Rounded.SentimentVerySatisfied,
            sections = listOf(
                MoodSectionConfig("Hari Ceria", "Happy Mood Booster Hits"),
                MoodSectionConfig("Senyum Lebar", "Upbeat Feel Good Songs"),
                MoodSectionConfig("Bahagia Indonesia", "Lagu Ceria Menyenangkan"),
                MoodSectionConfig("Pop Gembira", "Sunny Day Pop")
            )
        ),
        MoodConfig(
            id = "pikiran",
            title = "Pikiran",
            solidColor = Color(0xFF6B21A8), // Ungu dalam
            icon = Icons.Rounded.Psychology,
            sections = listOf(
                MoodSectionConfig("Merenung Malam", "Late Night Overthinking Music"),
                MoodSectionConfig("Introspeksi Diri", "Soulful Acoustic Reflections"),
                MoodSectionConfig("Melodi Sunyi", "Quiet Mind Instrumental"),
                MoodSectionConfig("Suara Keheningan", "Atmospheric Thoughtful Beats")
            )
        ),
        MoodConfig(
            id = "nongkrong",
            title = "Nongkrong",
            solidColor = Color(0xFF78350F), // Cokelat kopi
            icon = Icons.Rounded.Coffee,
            sections = listOf(
                MoodSectionConfig("Kopi & Teman", "Lagu Nongkrong Cafe Akustik"),
                MoodSectionConfig("Indie Asik", "Indie Lokal Teman Ngopi"),
                MoodSectionConfig("Chill Bareng", "Easy Listening Hangout"),
                MoodSectionConfig("Sore Bersama", "Afternoon Coffee Grooves")
            )
        ),
        MoodConfig(
            id = "senja",
            title = "Senja",
            solidColor = Color(0xFFC2410C), // Jingga senja
            icon = Icons.Rounded.WbTwilight,
            sections = listOf(
                MoodSectionConfig("Penikmat Senja", "Lagu Senja Indie Indonesia"),
                MoodSectionConfig("Matahari Terbenam", "Sunset Vibes Acoustic"),
                MoodSectionConfig("Langit Sore", "Melodi Senja Tenang"),
                MoodSectionConfig("Kopi Senja", "Afternoon Sunset Chill")
            )
        )
    )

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
                )
            )
    }
}
