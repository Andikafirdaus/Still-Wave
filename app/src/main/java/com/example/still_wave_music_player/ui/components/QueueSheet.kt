package com.example.still_wave_music_player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.still_wave_music_player.data.model.Song
import com.example.still_wave_music_player.utils.formatDurasi
import com.example.still_wave_music_player.ui.theme.Accent
import com.example.still_wave_music_player.ui.theme.Surface
import com.example.still_wave_music_player.ui.theme.SurfaceHigh
import com.example.still_wave_music_player.ui.theme.TextMuted
import com.example.still_wave_music_player.ui.theme.TextPrimary
import com.example.still_wave_music_player.ui.theme.TextSecondary
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(
    currentSong: Song?,
    queue: List<Song>,
    isRadioQueue: Boolean,
    onJumpTo: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onClearQueue: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val currentIndex = if (currentSong != null) {
        queue.indexOfFirst {
            (it.id == currentSong.id && it.id.isNotBlank()) ||
                (!it.videoId.isNullOrBlank() && it.videoId == currentSong.videoId)
        }.takeIf { it != -1 } ?: 0
    } else {
        0
    }

    // Lagu-lagu berikutnya setelah currentIndex
    val upcomingItems = if (currentIndex in queue.indices && currentIndex + 1 < queue.size) {
        queue.subList(currentIndex + 1, queue.size).mapIndexed { offset, song ->
            val actualIndex = currentIndex + 1 + offset
            actualIndex to song
        }
    } else {
        emptyList()
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = Surface,
        contentColor = TextPrimary,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            // Header: Judul "Antrean", badge "Radio", tombol "Bersihkan antrean"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Antrean",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )

                    if (isRadioQueue) {
                        Box(
                            modifier = Modifier
                                .background(SurfaceHigh, RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Radio",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Accent
                            )
                        }
                    }
                }

                TextButton(
                    onClick = onClearQueue,
                    enabled = upcomingItems.isNotEmpty()
                ) {
                    Text(
                        text = "Bersihkan antrean",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (upcomingItems.isNotEmpty()) Accent else TextMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Bagian Sedang Diputar

            if (currentSong != null) {
                Text(
                    text = "Sedang diputar",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary,
                    modifier = Modifier.padding(bottom = 6.dp)
                )

                QueueSongRow(
                    song = currentSong,
                    isCurrent = true,
                    onItemClick = {},
                    onRemove = null
                )

                Spacer(modifier = Modifier.height(18.dp))
            }

            // AutoPlay seperti pada player referensi
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceHigh.copy(alpha = 0.55f))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "∞",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = Accent
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AutoPlay",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Musik serupa akan dipilih setelah antrean selesai",
                        fontSize = 11.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = if (isRadioQueue) "Aktif" else "Otomatis",
                    fontSize = 11.sp,
                    color = Accent,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Bagian Berikutnya
            Text(
                text = "Berikutnya (${upcomingItems.size})",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextSecondary,
                modifier = Modifier.padding(bottom = 6.dp)
            )

            if (upcomingItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Tidak ada lagu berikutnya dalam antrean",
                        fontSize = 14.sp,
                        color = TextMuted
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(upcomingItems, key = { _, (actualIndex, song) ->
                        song.id.ifBlank { song.videoId ?: "$actualIndex" } + "_$actualIndex"
                    }) { _, (actualIndex, song) ->
                        QueueSongRow(
                            song = song,
                            isCurrent = false,
                            onItemClick = { onJumpTo(actualIndex) },
                            onRemove = { onRemove(actualIndex) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun QueueContent(
    currentSong: Song?,
    queue: List<Song>,
    isRadioQueue: Boolean,
    onJumpTo: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onClearQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentIndex = currentSong?.let { current ->
        queue.indexOfFirst {
            (it.id == current.id && it.id.isNotBlank()) ||
                (!it.videoId.isNullOrBlank() && it.videoId == current.videoId)
        }.takeIf { it >= 0 }
    } ?: 0
    val upcomingItems = if (currentIndex in queue.indices && currentIndex + 1 < queue.size) {
        queue.subList(currentIndex + 1, queue.size).mapIndexed { offset, song ->
            currentIndex + 1 + offset to song
        }
    } else emptyList()

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Antrean", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                if (isRadioQueue) {
                    Text("Radio", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Accent,
                        modifier = Modifier.background(SurfaceHigh, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
                }
            }
            TextButton(onClick = onClearQueue, enabled = upcomingItems.isNotEmpty()) {
                Text("Bersihkan", fontSize = 12.sp, color = if (upcomingItems.isNotEmpty()) Accent else TextMuted)
            }
        }

        if (currentSong != null) {
            Text("Sedang diputar", fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                color = TextSecondary, modifier = Modifier.padding(bottom = 6.dp))
            QueueSongRow(currentSong, true, {}, null, showDragHandle = false, showEqualizer = true)
            Spacer(Modifier.height(18.dp))
        }

        Text("Berikutnya (${upcomingItems.size})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            color = TextSecondary, modifier = Modifier.padding(bottom = 6.dp))
        if (upcomingItems.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text("Tidak ada lagu berikutnya dalam antrean", fontSize = 14.sp, color = TextMuted)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 120.dp)
            ) {
                itemsIndexed(upcomingItems, key = { _, (index, song) ->
                    song.videoId?.takeIf { it.isNotBlank() } ?: song.id.ifBlank { "queue_$index" }
                }) { _, (actualIndex, song) ->
                    QueueSongRow(song, false, { onJumpTo(actualIndex) }, { onRemove(actualIndex) }, showDragHandle = true)
                }
            }
        }
    }
}

@Composable
private fun QueueSongRow(
    song: Song,
    isCurrent: Boolean,
    onItemClick: () -> Unit,
    onRemove: (() -> Unit)?,
    showDragHandle: Boolean = false,
    showEqualizer: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isCurrent) SurfaceHigh else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onItemClick)
            .padding(horizontal = 10.dp, vertical = if (isCurrent) 10.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showDragHandle) {
            Text(
                text = "⋮⋮",
                fontSize = 16.sp,
                color = TextMuted,
                modifier = Modifier.padding(end = 8.dp)
            )
        }

        // Sampul
        Box(
            modifier = Modifier
                .size(if (isCurrent) 60.dp else 60.dp)
                .clip(RoundedCornerShape(if (isCurrent) 10.dp else 9.dp))
                .background(SurfaceHigh),
            contentAlignment = Alignment.Center
        ) {
            val thumb = song.thumbnailUrl
            if (!thumb.isNullOrBlank()) {
                AsyncImage(
                    model = thumb,
                    contentDescription = song.title,
                    modifier = Modifier.size(60.dp),
                    contentScale = ContentScale.Crop
                )
            } else {
                Text(
                    text = song.title.take(1).uppercase(Locale.ROOT),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMuted
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        // Judul & Artis
        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = song.title,
                fontSize = if (isCurrent) 15.sp else 14.sp,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                color = if (isCurrent) TextPrimary else TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = song.artist,
                fontSize = 12.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (showEqualizer) {
            Text("≋", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Accent,
                modifier = Modifier.padding(horizontal = 8.dp))
        }

        // Durasi
        if (song.durationMs > 0L)
            Text(
                text = formatDurasi(song.durationMs),
                fontSize = 12.sp,
                color = TextMuted,
                modifier = Modifier.padding(horizontal = 8.dp)
            )

        // Tombol Hapus per baris
        if (onRemove != null) {
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = AppIcons.Delete,
                    contentDescription = "Hapus dari antrean",
                    tint = TextMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

