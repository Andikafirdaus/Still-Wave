package com.example.still_wave_music_player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.still_wave_music_player.data.model.Song
import com.example.still_wave_music_player.ui.components.AppIcons
import com.example.still_wave_music_player.ui.components.PlaylistActionButtons
import com.example.still_wave_music_player.ui.components.PlaylistHeroCover
import com.example.still_wave_music_player.ui.components.PlaylistTopBar
import com.example.still_wave_music_player.ui.components.ThumbnailArt
import com.example.still_wave_music_player.ui.theme.Accent
import com.example.still_wave_music_player.ui.theme.Background
import com.example.still_wave_music_player.ui.theme.OnAccent
import com.example.still_wave_music_player.ui.theme.SurfaceHigh
import com.example.still_wave_music_player.ui.theme.TextMuted
import com.example.still_wave_music_player.ui.theme.TextPrimary
import com.example.still_wave_music_player.ui.theme.TextSecondary
import com.example.still_wave_music_player.utils.formatDurasi
import com.example.still_wave_music_player.viewmodels.OnlinePlaylistUiState
import com.example.still_wave_music_player.viewmodels.OnlinePlaylistViewModel

@Composable
fun OnlinePlaylistScreen(
    browseId: String,
    onBack: () -> Unit,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onOpenAddToPlaylist: (Song) -> Unit = {},
    playlistViewModel: OnlinePlaylistViewModel = viewModel()
) {
    val uiState by playlistViewModel.uiState.collectAsStateWithLifecycle()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val listState = rememberLazyListState()
    val isCollapsed by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 300
        }
    }

    LaunchedEffect(browseId) {
        playlistViewModel.loadPlaylist(browseId)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
    ) {
        when (val state = uiState) {
            is OnlinePlaylistUiState.Memuat -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(32.dp),
                        color = Accent,
                        strokeWidth = 3.dp
                    )
                }

                // Tombol kembali tetap dapat diakses di bagian atas
                PlaylistTopBar(
                    title = "",
                    isCollapsed = false,
                    onBack = onBack
                )
            }

            is OnlinePlaylistUiState.Galat -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "Gagal memuat",
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = state.pesan,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Accent)
                            .clickable { playlistViewModel.cobaLagi() }
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "Coba lagi",
                            style = MaterialTheme.typography.labelLarge.copy(
                                color = OnAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                    }
                }

                // Tombol kembali tetap dapat diakses di bagian atas
                PlaylistTopBar(
                    title = "",
                    isCollapsed = false,
                    onBack = onBack
                )
            }

            is OnlinePlaylistUiState.Sukses -> {
                val details = state.details
                val songs = details.songs

                // Baris info: "tahun • N lagu" atau "N lagu"
                val infoText = buildString {
                    val parts = mutableListOf<String>()
                    details.year?.let { parts.add(it) }
                    if (songs.isNotEmpty()) parts.add("${songs.size} lagu")
                    append(parts.joinToString(" • "))
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        bottom = 120.dp + bottomInset
                    )
                ) {
                    // Item 1: Sampul Penuh Hero bergaya Album
                    item(key = "header_hero") {
                        val scrollOffset = if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset else 1000

                        PlaylistHeroCover(
                            title = details.title,
                            info = infoText,
                            scrollOffset = scrollOffset,
                            cover = {
                                AsyncImage(
                                    model = details.thumbnailUrl,
                                    contentDescription = details.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        )
                    }

                    // Item 2: Baris Tombol Acak & Putar
                    item(key = "header_actions") {
                        PlaylistActionButtons(
                            songsEmpty = songs.isEmpty(),
                            onShuffle = {
                                val shuffled = songs.shuffled()
                                if (shuffled.isNotEmpty()) onPlaySongs(shuffled, 0)
                            },
                            onPlay = {
                                if (songs.isNotEmpty()) onPlaySongs(songs, 0)
                            }
                        )
                    }

                    // Item 3: Daftar Lagu
                    if (songs.isEmpty()) {
                        item(key = "empty_playlist") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 40.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Tidak ada lagu di daftar putar ini.",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 14.sp,
                                        color = TextSecondary
                                    )
                                )
                            }
                        }
                    } else {
                        itemsIndexed(songs, key = { index, song -> song.id + index }) { index, song ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPlaySongs(songs, index) }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${index + 1}",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = TextMuted,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    modifier = Modifier.width(32.dp),
                                    textAlign = TextAlign.Center
                                )

                                Spacer(modifier = Modifier.width(8.dp))

                                ThumbnailArt(
                                    thumbnailUrl = song.thumbnailUrl,
                                    contentDescription = "Sampul ${song.title}",
                                    modifier = Modifier.size(48.dp),
                                    shape = RoundedCornerShape(8.dp)
                                )

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = song.title,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            color = TextPrimary,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 15.sp
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = song.artist,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = TextSecondary,
                                            fontSize = 13.sp
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (song.durationMs > 0) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = formatDurasi(song.durationMs),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = TextMuted,
                                            fontSize = 12.sp
                                        )
                                    )
                                }

                                IconButton(
                                    onClick = { onOpenAddToPlaylist(song) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = AppIcons.MoreVert,
                                        contentDescription = "Opsi",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Bilah Atas Melayang (Floating TopBar) di atas LazyColumn
                PlaylistTopBar(
                    title = details.title,
                    isCollapsed = isCollapsed,
                    onBack = onBack,
                    menuActions = listOf(
                        "Segarkan" to { playlistViewModel.cobaLagi() }
                    )
                )
            }
        }
    }
}
