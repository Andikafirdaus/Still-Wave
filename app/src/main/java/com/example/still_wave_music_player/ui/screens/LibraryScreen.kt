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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.still_wave_music_player.data.model.Song
import com.example.still_wave_music_player.ui.components.AppIcons
import com.example.still_wave_music_player.ui.components.SearchBarField
import com.example.still_wave_music_player.ui.theme.Accent
import com.example.still_wave_music_player.ui.theme.Background
import com.example.still_wave_music_player.ui.theme.SurfaceHigh
import com.example.still_wave_music_player.ui.theme.TextMuted
import com.example.still_wave_music_player.ui.theme.TextPrimary
import com.example.still_wave_music_player.ui.theme.TextSecondary
import com.example.still_wave_music_player.viewmodels.LibraryUiState
import com.example.still_wave_music_player.viewmodels.PlayerViewModel
import com.example.still_wave_music_player.viewmodels.PlaylistViewModel
import java.util.Locale

data class LibraryMenuItem(
    val icon: ImageVector,
    val title: String,
    val route: String,
    val countProvider: () -> Int?
)

@Composable
fun LibraryScreen(
    libraryState: LibraryUiState,
    playerViewModel: PlayerViewModel,
    playlistViewModel: PlaylistViewModel,
    onNavigateToMenu: (String) -> Unit,
    onOpenSettings: () -> Unit = {}
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val imePadding = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val playlists by playlistViewModel.playlists.collectAsState(initial = emptyList())
    val rawFavorites by playerViewModel.getFavorites().collectAsState(initial = emptyList())
    val rawHistory by playerViewModel.historyRepository.getRecent(100).collectAsState(initial = emptyList())

    val context = LocalContext.current
    val favorites = remember(rawFavorites, context) {
        rawFavorites.filter { song ->
            if (!song.videoId.isNullOrBlank()) return@filter true
            val uriStr = song.contentUri ?: return@filter false
            try {
                val uri = android.net.Uri.parse(uriStr)
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
            } catch (e: Exception) {
                false
            }
        }
    }
    val history = remember(rawHistory, context) {
        rawHistory.filter { song ->
            if (!song.videoId.isNullOrBlank()) return@filter true
            val uriStr = song.contentUri ?: return@filter false
            try {
                val uri = android.net.Uri.parse(uriStr)
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
            } catch (e: Exception) {
                false
            }
        }
    }

    val localSongsCount = if (libraryState is LibraryUiState.Berisi) libraryState.daftar.size else null

    val menuItems = listOf(
        LibraryMenuItem(
            icon = AppIcons.MusicNote,
            title = "Lagu di HP",
            route = "lagu_di_hp",
            countProvider = { localSongsCount }
        ),
        LibraryMenuItem(
            icon = AppIcons.Library,
            title = "Daftar putar",
            route = "daftar_putar_list",
            countProvider = { playlists.size }
        ),
        LibraryMenuItem(
            icon = AppIcons.Favorite,
            title = "Lagu disukai",
            route = "lagu_disukai",
            countProvider = { favorites.size }
        ),
        LibraryMenuItem(
            icon = AppIcons.History,
            title = "Riwayat",
            route = "riwayat_putar",
            countProvider = { history.size }
        )
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Pustaka",
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            )
            IconButton(onClick = onOpenSettings, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = AppIcons.Settings,
                    contentDescription = "Pengaturan",
                    tint = TextSecondary
                )
            }
        }

        SearchBarField(
            query = searchQuery,
            onQueryChange = { searchQuery = it },
            onSearch = { keyboardController?.hide() },
            modifier = Modifier.padding(horizontal = 16.dp),
            showClearButton = true,
            onClear = { searchQuery = "" }
        )

        Spacer(modifier = Modifier.height(12.dp))

        val displayQuery = remember(searchQuery) { searchQuery.trim() }
        val normalizedQuery = remember(displayQuery) { displayQuery.lowercase(Locale.ROOT) }

        if (normalizedQuery.isEmpty()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp,
                    bottom = (148.dp + bottomInset + imePadding).coerceAtLeast(148.dp + bottomInset)
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(menuItems) { item ->
                    LibraryMenuRow(
                        item = item,
                        onClick = { onNavigateToMenu(item.route) }
                    )
                }
            }
        } else {
            SearchResultsView(
                query = normalizedQuery,
                displayQuery = displayQuery,
                libraryState = libraryState,
                favorites = favorites,
                history = history,
                playlists = playlists,
                playlistViewModel = playlistViewModel,
                playerViewModel = playerViewModel,
                bottomInset = bottomInset,
                imePadding = imePadding
            )
        }
    }
}

@Composable
private fun LibraryMenuRow(
    item: LibraryMenuItem,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(SurfaceHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                tint = Accent,
                modifier = Modifier.size(28.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            val count = item.countProvider()
            if (count != null) {
                Spacer(modifier = Modifier.height(4.dp))
                val countText = when (item.title) {
                    "Lagu di HP" -> "$count lagu"
                    "Daftar putar" -> "$count daftar putar"
                    "Lagu disukai" -> "$count lagu"
                    "Riwayat" -> "$count lagu"
                    else -> "$count item"
                }
                Text(
                    text = countText,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                )
            }
        }

        Icon(
            imageVector = AppIcons.ChevronRight,
            contentDescription = null,
            tint = TextMuted,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun SearchResultsView(
    query: String,
    displayQuery: String,
    libraryState: LibraryUiState,
    favorites: List<Song>,
    history: List<Song>,
    playlists: List<com.example.still_wave_music_player.data.local.Playlist>,
    playlistViewModel: PlaylistViewModel,
    playerViewModel: PlayerViewModel,
    bottomInset: Dp,
    imePadding: Dp = 0.dp
) {
    val context = LocalContext.current

    val localSongs = if (libraryState is LibraryUiState.Berisi) {
        remember(libraryState.daftar, context) {
            libraryState.daftar.filter { song ->
                if (!song.videoId.isNullOrBlank()) return@filter true
                val uriStr = song.contentUri ?: return@filter false
                try {
                    val uri = android.net.Uri.parse(uriStr)
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
                } catch (e: Exception) {
                    false
                }
            }
        }
    } else {
        emptyList()
    }

    val filteredLocalSongs = remember(localSongs, query) {
        localSongs.filter { song ->
            val title = song.title.trim().lowercase(Locale.ROOT)
            val artist = song.artist.trim().lowercase(Locale.ROOT)
            title.contains(query) || artist.contains(query)
        }
    }

    val filteredFavorites = remember(favorites, query) {
        favorites.filter { song ->
            val title = song.title.trim().lowercase(Locale.ROOT)
            val artist = song.artist.trim().lowercase(Locale.ROOT)
            title.contains(query) || artist.contains(query)
        }
    }

    val filteredHistory = remember(history, query) {
        history.filter { song ->
            val title = song.title.trim().lowercase(Locale.ROOT)
            val artist = song.artist.trim().lowercase(Locale.ROOT)
            title.contains(query) || artist.contains(query)
        }
    }

    val filteredPlaylists = remember(playlists, query) {
        playlists.filter { playlist ->
            playlist.name.trim().lowercase(Locale.ROOT).contains(query)
        }
    }

    val allResults = filteredLocalSongs + filteredFavorites + filteredHistory
    val hasAnyResults = allResults.isNotEmpty() || filteredPlaylists.isNotEmpty()

    if (!hasAnyResults) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Tidak ada hasil untuk '$displayQuery'",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 15.sp,
                    color = TextSecondary
                )
            )
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                bottom = (148.dp + bottomInset + imePadding).coerceAtLeast(148.dp + bottomInset)
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (filteredPlaylists.isNotEmpty()) {
                item {
                    Text(
                        text = "Daftar putar",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextSecondary
                        ),
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
                items(filteredPlaylists, key = { "pl_${it.id}" }) { playlist ->
                    val songs by playlistViewModel.getSongsForPlaylist(playlist.id)
                        .collectAsState(initial = emptyList())
                    PlaylistSearchRow(
                        playlist = playlist,
                        songCount = songs.size,
                        onClick = {}
                    )
                }
            }

            if (allResults.isNotEmpty()) {
                item {
                    Text(
                        text = "Lagu",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextSecondary
                        ),
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
                items(allResults.distinctBy { it.id }, key = { "song_${it.id}" }) { song ->
                    SearchSongRow(song = song, onClick = {})
                }
            }
        }
    }
}

@Composable
private fun PlaylistSearchRow(
    playlist: com.example.still_wave_music_player.data.local.Playlist,
    songCount: Int,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(SurfaceHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = AppIcons.Library,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(24.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "$songCount lagu",
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            )
        }
    }
}

@Composable
private fun SearchSongRow(
    song: Song,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(SurfaceHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = AppIcons.MusicNote,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(24.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.sp,
                    color = TextSecondary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}