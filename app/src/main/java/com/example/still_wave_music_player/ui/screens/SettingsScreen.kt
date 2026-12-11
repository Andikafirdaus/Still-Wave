package com.example.still_wave_music_player.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.still_wave_music_player.R
import com.example.still_wave_music_player.data.repository.LyricsRepository
import com.example.still_wave_music_player.data.repository.AutoMixMode
import com.example.still_wave_music_player.data.repository.SearchHistoryRepository
import com.example.still_wave_music_player.playback.SleepTimerState
import com.example.still_wave_music_player.playback.DebugLogBuffer
import com.example.still_wave_music_player.together.TogetherPreferences
import com.example.still_wave_music_player.ui.theme.Accent
import com.example.still_wave_music_player.ui.theme.Error
import com.example.still_wave_music_player.ui.theme.OnAccent
import com.example.still_wave_music_player.ui.theme.Background
import com.example.still_wave_music_player.ui.theme.Border
import com.example.still_wave_music_player.ui.theme.Surface
import com.example.still_wave_music_player.ui.theme.SurfaceHigh
import com.example.still_wave_music_player.ui.theme.TextMuted
import com.example.still_wave_music_player.ui.theme.TextPrimary
import com.example.still_wave_music_player.ui.theme.TextSecondary
import com.example.still_wave_music_player.utils.DevicePerformance
import com.example.still_wave_music_player.utils.UpdateHelper
import com.example.still_wave_music_player.utils.formatDurasi
import com.example.still_wave_music_player.viewmodels.PlayerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun SettingsScreen(
    isAutoRadioEnabled: Boolean,
    onAutoRadioChanged: (Boolean) -> Unit,
    autoMixEnabled: Boolean,
    onAutoMixChanged: (Boolean) -> Unit,
    autoMixMode: AutoMixMode,
    onAutoMixModeChanged: (AutoMixMode) -> Unit,
    isLyricsEnabled: Boolean,
    onLyricsEnabledChanged: (Boolean) -> Unit,
    animationsEnabled: Boolean,
    onAnimationsEnabledChanged: (Boolean) -> Unit,
    sleepTimerState: SleepTimerState,
    onOpenTimer: () -> Unit,
    playerViewModel: PlayerViewModel,
    onBack: () -> Unit,
    onOpenCredit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val togetherPrefs = remember(context) { TogetherPreferences(context) }
    var nickname by remember { mutableStateOf(togetherPrefs.nickname) }
    val searchHistoryRepo = remember(context) { SearchHistoryRepository.getInstance(context) }
    // Kemampuan dasar perangkat menentukan apakah mode Otomatis memakai blend.
    val basicBlendOk = remember(context) { DevicePerformance.basicBlendRequirementsMet(context) }
    val liquidGlassEnabled by playerViewModel.liquidGlassEnabled.collectAsStateWithLifecycle()
    val equalizerPreset by playerViewModel.equalizerPreset.collectAsStateWithLifecycle()

    val appName = stringResource(id = R.string.app_name)
    val appVersion = remember(context) {
        try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "-"
        } catch (_: Exception) {
            "-"
        }
    }

    var cacheSize by remember { mutableStateOf(0L) }
    var cacheBusy by remember { mutableStateOf(true) }
    var cacheRefreshTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(cacheRefreshTick) {
        cacheBusy = true
        val size = withContext(Dispatchers.IO) { computeCacheSize(context.cacheDir) }
        cacheSize = size
        cacheBusy = false
    }

    var pendingAction by remember { mutableStateOf<ConfirmAction?>(null) }

    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateInfo by remember { mutableStateOf<UpdateHelper.UpdateInfo?>(null) }
    var isDownloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 96.dp + bottomInset)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Kembali",
                    tint = TextPrimary
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "Pengaturan",
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        SettingsSectionHeader("Pemutaran")
        SettingsCard {
            SettingsSwitchRow(
                title = "Putar otomatis lagu serupa",
                subtitle = "Menambahkan radio otomatis saat memutar lagu tunggal",
                checked = isAutoRadioEnabled,
                onCheckedChange = onAutoRadioChanged
            )
            SettingsDivider()
            SettingsSwitchRow(
                title = "Auto Mix",
                subtitle = "Dua lagu saling menyatu saat berganti, dengan transisi halus",
                checked = autoMixEnabled,
                onCheckedChange = onAutoMixChanged
            )
            if (autoMixEnabled) {
                SettingsDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = "Mode transisi",
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextPrimary
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            AutoMixMode.OTOMATIS to "Otomatis",
                            AutoMixMode.SELALU_BLEND to "Selalu blend",
                            AutoMixMode.SEDERHANA to "Sederhana"
                        ).forEach { (mode, label) ->
                            val isSelected = autoMixMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) Accent else Surface)
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) Accent else Border,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable { onAutoMixModeChanged(mode) }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) OnAccent else TextMuted
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    val note = when {
                        autoMixMode == AutoMixMode.SELALU_BLEND -> "Bisa terasa berat di HP lama"
                        autoMixMode == AutoMixMode.OTOMATIS && !basicBlendOk ->
                            "Perangkat ini memakai transisi sederhana. Pilih 'Selalu blend' untuk mencoba."
                        autoMixMode == AutoMixMode.SEDERHANA -> "Selalu memakai transisi sederhana satu pemutar"
                        else -> ""
                    }
                    if (note.isNotEmpty()) {
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        )
                    }
                }
            }
            SettingsDivider()
            SettingsSwitchRow(
                title = "Jeda otomatis saat headset dicabut",
                subtitle = "Segera hadir",
                checked = true,
                onCheckedChange = null,
                enabled = false
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        SettingsSectionHeader("Timer tidur")
        SettingsCard {
            SettingsClickableRow(
                title = "Timer tidur",
                subtitle = sleepTimerStatusText(sleepTimerState),
                onClick = onOpenTimer
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        SettingsSectionHeader("Lirik")
        SettingsCard {
            SettingsSwitchRow(
                title = "Tampilkan lirik",
                subtitle = "Tombol lirik muncul di layar pemutar saat diaktifkan",
                checked = isLyricsEnabled,
                onCheckedChange = onLyricsEnabledChanged
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        SettingsSectionHeader("Tampilan")
        SettingsCard {
            SettingsSwitchRow(
                title = "Liquid Glass",
                subtitle = "Efek kaca transparan di navbar dan mini player",
                checked = liquidGlassEnabled,
                onCheckedChange = { playerViewModel.setLiquidGlassEnabled(it) }
            )

            SettingsDivider()

            SettingsSwitchRow(
                title = "Hapus animasi",
                subtitle = "Matikan semua animasi untuk pengalaman lebih cepat",
                checked = !animationsEnabled,
                onCheckedChange = { onAnimationsEnabledChanged(!it) }
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        SettingsSectionHeader("Listening Together")
        SettingsCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    text = "Nama panggilan",
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary
                    )
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Nama yang tampil ke teman saat sesi bersama",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = nickname,
                    onValueChange = {
                        nickname = it
                        togetherPrefs.nickname = it
                    },
                    singleLine = true,
                    placeholder = { Text("Nama panggilan", color = TextMuted) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Accent,
                        unfocusedBorderColor = Border,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = Accent
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        SettingsSectionHeader("Penyimpanan")
        SettingsCard {
            // LOGSAVER: tombol simpan log diagnostik (hanya tampil bila LOG_SAVER_ENABLED)
            if (DebugLogBuffer.LOG_SAVER_ENABLED) {
                SettingsClickableRow(
                    title = "Simpan log",
                    subtitle = "Menyimpan log audio terakhir ke folder Download",
                    onClick = {
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                try {
                                    DebugLogBuffer.dump(context)
                                } catch (_: Exception) {
                                    null
                                }
                            }
                            Toast.makeText(
                                context,
                                if (result != null) "Log disimpan ke Download/$result" else "Gagal menyimpan log",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                )
                SettingsDivider()
            }
            SettingsInfoRow(
                title = "Ukuran cache",
                value = if (cacheBusy) "Menghitung..." else formatBytes(cacheSize)
            )
            SettingsDivider()
            SettingsClickableRow(
                title = "Hapus cache",
                subtitle = "Menghapus berkas sementara aplikasi",
                onClick = { pendingAction = ConfirmAction.CLEAR_CACHE }
            )
            SettingsDivider()
            SettingsClickableRow(
                title = "Hapus riwayat pencarian",
                subtitle = "Menghapus semua kata kunci pencarian",
                onClick = { pendingAction = ConfirmAction.CLEAR_SEARCH_HISTORY }
            )
            SettingsDivider()
            SettingsClickableRow(
                title = "Hapus riwayat putar",
                subtitle = "Menghapus daftar lagu yang pernah diputar",
                onClick = { pendingAction = ConfirmAction.CLEAR_PLAY_HISTORY }
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        SettingsSectionHeader("Audio")
        SettingsCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    text = "Equalizer",
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary
                    )
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Pilih preset equalizer untuk mengatur keseimbangan frekuensi",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceHigh)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val presets = listOf("Datar", "Bass", "Vocal", "Rock", "Pop")
                    presets.forEach { preset ->
                        val isSelected = equalizerPreset == preset
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) Accent else Color.Transparent)
                                .clickable { playerViewModel.setEqualizerPreset(preset) }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = preset,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) OnAccent else TextSecondary
                                )
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        SettingsSectionHeader("Tentang")
        SettingsCard {
            SettingsInfoRow(title = "Nama aplikasi", value = appName)
            SettingsDivider()
            SettingsInfoRow(title = "Versi terpasang", value = appVersion)
            SettingsDivider()

            SettingsClickableRow(
                title = "Credit",
                subtitle = "Lihat developer, teknologi, dan library",
                onClick = { onOpenCredit() }
            )
            SettingsDivider()

            SettingsClickableRow(
                title = "Periksa pembaruan",
                subtitle = if (isCheckingUpdate) "Memeriksa..." else "Cek versi terbaru dari GitHub",
                onClick = {
                    if (!isCheckingUpdate) {
                        isCheckingUpdate = true
                        UpdateHelper.checkForUpdate { info ->
                            isCheckingUpdate = false
                            if (info != null && info.version != appVersion) {
                                updateInfo = info
                            } else {
                                Toast.makeText(context, "Anda sudah menggunakan versi terbaru", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
    }

    pendingAction?.let { action ->
        val title: String
        val message: String
        when (action) {
            ConfirmAction.CLEAR_CACHE -> {
                title = "Hapus cache?"
                message = "Berkas sementara aplikasi akan dihapus. Lagu dan data lain tidak terpengaruh."
            }
            ConfirmAction.CLEAR_SEARCH_HISTORY -> {
                title = "Hapus riwayat pencarian?"
                message = "Semua riwayat pencarian akan dihapus."
            }
            ConfirmAction.CLEAR_PLAY_HISTORY -> {
                title = "Hapus riwayat putar?"
                message = "Semua riwayat pemutaran akan dihapus."
            }
        }
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            containerColor = Surface,
            title = {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                )
            },
            text = {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    when (action) {
                        ConfirmAction.CLEAR_CACHE -> {
                            scope.launch {
                                cacheBusy = true
                                withContext(Dispatchers.IO) {
                                    context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
                                    LyricsRepository.getInstance(context).clearCache()
                                }
                                cacheRefreshTick++
                            }
                        }
                        ConfirmAction.CLEAR_SEARCH_HISTORY -> {
                            searchHistoryRepo.clearAll()
                        }
                        ConfirmAction.CLEAR_PLAY_HISTORY -> {
                            scope.launch { playerViewModel.clearPlayHistory() }
                        }
                    }
                    pendingAction = null
                }) {
                    Text("Hapus", color = Error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingAction = null }) {
                    Text("Batal", color = TextSecondary)
                }
            }
        )
    }

    updateInfo?.let { info ->
        val displayNotes = info.releaseNotes.ifBlank { "Perbaikan dan peningkatan." }

        AlertDialog(
            onDismissRequest = { if (!isDownloading) updateInfo = null },
            containerColor = Surface,
            title = {
                Text(
                    text = "Pembaruan tersedia",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                )
            },
            text = {
                Column {
                    Text(
                        text = "Versi ${info.version}",
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Yang baru",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = displayNotes,
                            style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary)
                        )
                    }

                    if (isDownloading) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Mengunduh: ${(downloadProgress * 100).toInt()}%",
                            style = MaterialTheme.typography.bodyMedium.copy(color = Accent)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { downloadProgress },
                            modifier = Modifier.fillMaxWidth(),
                            color = Accent,
                            trackColor = SurfaceHigh
                        )
                    }
                }
            },
            confirmButton = {
                if (!isDownloading) {
                    Button(
                        onClick = {
                            UpdateHelper.savePendingUpdate(context, info.version, displayNotes)
                            isDownloading = true
                            UpdateHelper.downloadApk(
                                context = context,
                                url = info.downloadUrl,
                                onProgress = { downloadProgress = it },
                                onComplete = { file ->
                                    isDownloading = false
                                    updateInfo = null
                                    if (file != null) {
                                        UpdateHelper.installApk(context, file)
                                    } else {
                                        Toast.makeText(context, "Gagal mengunduh pembaruan", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Accent)
                    ) {
                        Text("Perbarui", color = OnAccent)
                    }
                }
            },
            dismissButton = {
                if (!isDownloading) {
                    TextButton(onClick = { updateInfo = null }) {
                        Text("Nanti", color = TextSecondary)
                    }
                }
            }
        )
    }
}

private enum class ConfirmAction { CLEAR_CACHE, CLEAR_SEARCH_HISTORY, CLEAR_PLAY_HISTORY }

@Composable
fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall.copy(
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextSecondary,
            letterSpacing = 0.5.sp
        ),
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
    )
}

@Composable
fun SettingsCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceHigh)
    ) {
        content()
    }
}

@Composable
fun SettingsDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp)
            .height(1.dp)
            .background(Border)
    )
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (enabled) TextPrimary else TextMuted
                )
            )
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        color = if (enabled) TextSecondary else TextMuted
                    )
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled && onCheckedChange != null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = OnAccent,
                checkedTrackColor = Accent,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = Surface,
                uncheckedBorderColor = Border
            )
        )
    }
}

@Composable
private fun SettingsClickableRow(
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary
                )
            )
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                )
            }
        }
    }
}

@Composable
fun SettingsInfoRow(title: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = TextPrimary
            )
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 14.sp,
                color = TextSecondary
            )
        )
    }
}

private fun sleepTimerStatusText(state: SleepTimerState): String {
    return when {
        !state.isActive -> "Mati"
        state.isUntilEndOfSong -> "Sampai lagu ini selesai"
        else -> "Sisa: ${formatDurasi(state.remainingMs)}"
    }
}

private fun computeCacheSize(dir: File): Long {
    if (!dir.exists()) return 0L
    var total = 0L
    dir.listFiles()?.forEach { file ->
        total += if (file.isDirectory) computeCacheSize(file) else file.length()
    }
    return total
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "%.1f KB".format(kb)
    val mb = kb / 1024.0
    if (mb < 1024) return "%.1f MB".format(mb)
    val gb = mb / 1024.0
    return "%.1f GB".format(gb)
}
