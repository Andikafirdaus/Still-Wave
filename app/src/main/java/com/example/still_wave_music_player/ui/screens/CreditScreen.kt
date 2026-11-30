package com.example.still_wave_music_player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.still_wave_music_player.ui.theme.*

/**
 * Halaman Credit — menampilkan informasi developer, teknologi, dan library.
 */
@Composable
fun CreditScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp)
    ) {
        // Header dengan tombol kembali
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Kembali",
                    tint = TextPrimary
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "Credit",
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Section: Dikembangkan oleh
        SettingsSectionHeader("Dikembangkan oleh")
        SettingsCard {
            SettingsInfoRow(
                title = "Developer",
                value = "Gadrug"
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Section: Teknologi
        SettingsSectionHeader("Teknologi")
        SettingsCard {
            SettingsInfoRow(
                title = "Bahasa",
                value = "Kotlin"
            )
            SettingsDivider()
            SettingsInfoRow(
                title = "UI Framework",
                value = "Jetpack Compose"
            )
            SettingsDivider()
            SettingsInfoRow(
                title = "Platform",
                value = "Android"
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Section: Library
        SettingsSectionHeader("Library")
        SettingsCard {
            SettingsInfoRow(
                title = "Audio Player",
                value = "Media3 ExoPlayer"
            )
            SettingsDivider()
            SettingsInfoRow(
                title = "Liquid Glass Effect",
                value = "Kyant Backdrop"
            )
            SettingsDivider()
            SettingsInfoRow(
                title = "Navigation",
                value = "Jetpack Navigation Compose"
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Footer
        Text(
            text = "Still Wave Music Player",
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 12.sp,
                color = TextMuted
            ),
            modifier = Modifier.fillMaxWidth(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}
