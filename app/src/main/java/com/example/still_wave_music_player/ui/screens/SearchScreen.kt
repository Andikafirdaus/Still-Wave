package com.example.still_wave_music_player.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Celebration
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
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.AlertDialog
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import com.example.still_wave_music_player.data.local.MoodCoverCache
import com.example.still_wave_music_player.data.model.MoodData
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.still_wave_music_player.data.model.AlbumSearchResult
import com.example.still_wave_music_player.data.model.ArtistSearchResult
import com.example.still_wave_music_player.data.model.Song
import com.example.still_wave_music_player.data.model.TopResult
import com.example.still_wave_music_player.data.model.TopResultType
import com.example.still_wave_music_player.ui.components.AppIcons
import com.example.still_wave_music_player.ui.components.SearchBarField
import com.example.still_wave_music_player.ui.components.ThumbnailArt
import com.example.still_wave_music_player.ui.components.contentColorFor
import com.example.still_wave_music_player.ui.theme.Accent
import com.example.still_wave_music_player.ui.theme.Error
import com.example.still_wave_music_player.ui.theme.OnAccent
import com.example.still_wave_music_player.ui.theme.Background
import com.example.still_wave_music_player.ui.theme.Border
import com.example.still_wave_music_player.ui.theme.Motion
import com.example.still_wave_music_player.ui.theme.SurfaceHigh
import com.example.still_wave_music_player.ui.theme.TextMuted
import com.example.still_wave_music_player.ui.theme.TextPrimary
import com.example.still_wave_music_player.ui.theme.TextSecondary
import com.example.still_wave_music_player.data.remote.ArtistArtworkApi
import com.example.still_wave_music_player.viewmodels.OnlineSearchCategory
import com.example.still_wave_music_player.viewmodels.OnlineSearchUiState
import com.example.still_wave_music_player.viewmodels.OnlineSearchViewModel

data class MoodTile(
    val id: String,
    val title: String,
    val solidColor: Color,
    val icon: ImageVector,
    val sampleQuery: String = title
)

val MoodTiles = MoodData.moods.map { mood ->
    val sampleKeyword = mood.sections.firstOrNull()?.searchKeyword ?: mood.title
    MoodTile(
        id = mood.id,
        title = mood.title,
        solidColor = mood.solidColor,
        icon = mood.icon,
        sampleQuery = sampleKeyword
    )
}

@Composable
fun SearchScreen(
    initialMood: String? = null,
    onMoodConsumed: () -> Unit = {},
    onPlaySong: (Song, List<Song>) -> Unit = { _, _ -> },
    onNavigateToArtist: (String) -> Unit = {},
    onNavigateToAlbum: (String) -> Unit = {},
    onOpenAddToPlaylist: (Song) -> Unit = {},
    onMoodSelected: (String) -> Unit = {},
    onlineSearchViewModel: OnlineSearchViewModel = viewModel()
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val imePadding = WindowInsets.ime.asPaddingValues().calculateBottomPadding()

    var isSearchActive by rememberSaveable { mutableStateOf(false) }
    var isSearchSubmitted by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showClearAllConfirm by remember { mutableStateOf(false) }

    // Peta sampul kartu suasana: mood.id -> url sampul resmi.
    var moodCovers by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    val focusRequester = remember { FocusRequester() }

    val searchHistory by onlineSearchViewModel.searchHistory.collectAsStateWithLifecycle()
    val suggestions by onlineSearchViewModel.suggestions.collectAsStateWithLifecycle()
    val isSuggestionsLoading by onlineSearchViewModel.isSuggestionsLoading.collectAsStateWithLifecycle()
    val onlineState by onlineSearchViewModel.uiState.collectAsStateWithLifecycle()
    val selectedCategory by onlineSearchViewModel.selectedCategory.collectAsStateWithLifecycle()

    // Muat semua sampul kartu suasana paralel (memori + SharedPreferences).
    LaunchedEffect(Unit) {
        val covers = MoodCoverCache.loadAll(context, MoodData.moods)
        moodCovers = covers
    }

    // Menangani tombol kembali sistem Android
    BackHandler(enabled = isSearchActive) {
        isSearchActive = false
        isSearchSubmitted = false
        searchQuery = ""
        keyboardController?.hide()
        onlineSearchViewModel.clearSearchResults()
    }

    LaunchedEffect(initialMood) {
        if (!initialMood.isNullOrBlank()) {
            searchQuery = initialMood
            isSearchActive = true
            isSearchSubmitted = true
            onlineSearchViewModel.executeSearch(initialMood)
            onMoodConsumed()
        }
    }

    LaunchedEffect(isSearchActive) {
        if (isSearchActive && !isSearchSubmitted) {
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            keyboardController?.hide()
        }
    }

    // Dialog konfirmasi hapus semua riwayat
    if (showClearAllConfirm) {
        AlertDialog(
            onDismissRequest = { showClearAllConfirm = false },
            title = {
                Text(
                    text = "Hapus Riwayat Pencarian",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                )
            },
            text = {
                Text(
                    text = "Apakah kamu yakin ingin menghapus semua riwayat pencarian?",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.sp,
                        color = TextSecondary
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onlineSearchViewModel.clearAllHistory()
                        showClearAllConfirm = false
                    }
                ) {
                    Text(
                        text = "Hapus",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            color = Error
                        )
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearAllConfirm = false }
                ) {
                    Text(
                        text = "Batal",
                        style = MaterialTheme.typography.labelLarge.copy(
                            color = TextSecondary
                        )
                    )
                }
            },
            containerColor = SurfaceHigh,
            shape = RoundedCornerShape(16.dp)
        )
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            top = 16.dp,
            bottom = (164.dp + bottomInset + imePadding).coerceAtLeast(164.dp + bottomInset)
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // ── HEADER PENCARIAN ──
        item {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (!isSearchActive) {
                    // Tampilan Cari biasa
                    Text(
                        text = "Cari",
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    )

                    // Bar pencarian tiruan tanpa TextField: clickable di seluruh area
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .clip(CircleShape)
                            .background(SurfaceHigh)
                            .border(width = 1.dp, color = Border, shape = CircleShape)
                            .clickable {
                                isSearchActive = true
                                isSearchSubmitted = false
                            }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = AppIcons.Search,
                                contentDescription = "Ikon cari",
                                tint = TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )

                            Spacer(modifier = Modifier.width(12.dp))

                            Text(
                                text = "Cari lagu, artis, atau album",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 15.sp,
                                    color = TextMuted
                                )
                            )
                        }
                    }
                } else {
                    // Tampilan Mode Pencarian Penuh
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconButton(
                            onClick = {
                                isSearchActive = false
                                isSearchSubmitted = false
                                searchQuery = ""
                                keyboardController?.hide()
                                onlineSearchViewModel.clearSearchResults()
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.ArrowBack,
                                contentDescription = "Tutup pencarian",
                                tint = TextPrimary
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        SearchBarField(
                            query = searchQuery,
                            onQueryChange = { newQuery ->
                                searchQuery = newQuery
                                isSearchSubmitted = false
                                onlineSearchViewModel.onTypingChanged(newQuery)
                            },
                            onSearch = {
                                if (searchQuery.isNotBlank()) {
                                    keyboardController?.hide()
                                    isSearchSubmitted = true
                                    onlineSearchViewModel.executeSearch(searchQuery)
                                }
                            },
                            showClearButton = true,
                            onClear = {
                                searchQuery = ""
                                isSearchSubmitted = false
                                onlineSearchViewModel.onTypingChanged("")
                            },
                            focusRequester = focusRequester,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Kategori chip saat hasil pencarian ditampilkan
                    if (isSearchSubmitted && searchQuery.isNotBlank()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OnlineSearchCategory.entries.forEach { cat ->
                                SearchCategoryChip(
                                    label = cat.label,
                                    isSelected = selectedCategory == cat,
                                    onClick = {
                                        onlineSearchViewModel.setCategory(cat)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
        }

        // ── KONTEN HALAMAN ──
        if (!isSearchActive) {
            // Mode Jelajah Suasana biasa
            item {
                Text(
                    text = "Jelajah Suasana",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    ),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)
                )
            }

            val chunkedMoods = MoodTiles.chunked(2)
            chunkedMoods.forEach { rowTiles ->
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowTiles.forEach { tile ->
                            Box(modifier = Modifier.weight(1f)) {
                                MoodCard(
                                    tile = tile,
                                    coverUrl = moodCovers[tile.id],
                                    onClick = {
                                        onMoodSelected(tile.title)
                                    }
                                )
                            }
                        }
                        if (rowTiles.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        } else if (!isSearchSubmitted) {
            // Mode pencarian aktif tapi belum submit kueri
            if (searchQuery.isBlank()) {
                // Kolom kosong: Tampilkan Riwayat Pencarian
                item(key = "header_riwayat_pencarian") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Riwayat pencarian",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                        )

                        if (searchHistory.isNotEmpty()) {
                            Text(
                                text = "Hapus semua",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Error
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showClearAllConfirm = true }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                if (searchHistory.isEmpty()) {
                    item(key = "riwayat_kosong") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Belum ada riwayat pencarian",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 14.sp,
                                    color = TextMuted
                                )
                            )
                        }
                    }
                } else {
                    items(searchHistory, key = { "riwayat_$it" }) { queryItem ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    searchQuery = queryItem
                                    isSearchSubmitted = true
                                    keyboardController?.hide()
                                    onlineSearchViewModel.executeSearch(queryItem)
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = AppIcons.History,
                                contentDescription = "Riwayat",
                                tint = TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )

                            Spacer(modifier = Modifier.width(16.dp))

                            Text(
                                text = queryItem,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 15.sp,
                                    color = TextPrimary
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )

                            IconButton(
                                onClick = { onlineSearchViewModel.deleteHistory(queryItem) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = AppIcons.Close,
                                    contentDescription = "Hapus $queryItem",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                // Kolom sedang diketik: Tampilkan Saran Otomatis
                if (suggestions.isNotEmpty()) {
                    items(suggestions, key = { "saran_$it" }) { suggestion ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    searchQuery = suggestion
                                    isSearchSubmitted = true
                                    keyboardController?.hide()
                                    onlineSearchViewModel.executeSearch(suggestion)
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = AppIcons.Search,
                                contentDescription = "Saran cari",
                                tint = TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )

                            Spacer(modifier = Modifier.width(16.dp))

                            Text(
                                text = suggestion,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 15.sp,
                                    color = TextPrimary
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )

                            IconButton(
                                onClick = {
                                    searchQuery = suggestion
                                    onlineSearchViewModel.onTypingChanged(suggestion)
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = AppIcons.NorthWest,
                                    contentDescription = "Masukkan saran ke kolom pencarian",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                } else {
                    // Jika saran gagal atau belum ada, tampilkan riwayat pencarian yang cocok tanpa crash
                    val matchingHistory = searchHistory.filter { it.contains(searchQuery.trim(), ignoreCase = true) }
                    val displayList = if (matchingHistory.isNotEmpty()) matchingHistory else searchHistory

                    if (displayList.isNotEmpty()) {
                        item(key = "header_cadangan_riwayat") {
                            Text(
                                text = "Riwayat pencarian",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextSecondary
                                ),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }

                        items(displayList, key = { "cadangan_riwayat_$it" }) { queryItem ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        searchQuery = queryItem
                                        isSearchSubmitted = true
                                        keyboardController?.hide()
                                        onlineSearchViewModel.executeSearch(queryItem)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = AppIcons.History,
                                    contentDescription = "Riwayat",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )

                                Spacer(modifier = Modifier.width(16.dp))

                                Text(
                                    text = queryItem,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 15.sp,
                                        color = TextPrimary
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )

                                IconButton(
                                    onClick = { onlineSearchViewModel.deleteHistory(queryItem) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Close,
                                        contentDescription = "Hapus $queryItem",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    } else if (isSuggestionsLoading) {
                        item(key = "loading_suggestions") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 40.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    color = Accent,
                                    strokeWidth = 2.dp
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Mode hasil pencarian yang sudah di-submit
            when (val state = onlineState) {
                is OnlineSearchUiState.Kosong -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 96.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Ketik judul lagu, artis, atau album",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 15.sp,
                                    color = TextMuted
                                )
                            )
                        }
                    }
                }
                is OnlineSearchUiState.Memuat -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 96.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                color = Accent,
                                strokeWidth = 2.5.dp
                            )
                        }
                    }
                }
                is OnlineSearchUiState.TidakAda -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 96.dp, start = 16.dp, end = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Tidak ada hasil untuk \"$searchQuery\"",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 15.sp,
                                    color = TextMuted
                                ),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                is OnlineSearchUiState.Galat -> {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 80.dp, start = 16.dp, end = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Text(
                                text = state.pesan,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 15.sp,
                                    color = TextSecondary
                                ),
                                textAlign = TextAlign.Center
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(SurfaceHigh)
                                    .clickable { onlineSearchViewModel.cobaLagi() }
                                    .padding(horizontal = 20.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Coba lagi",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Accent
                                    )
                                )
                            }
                        }
                    }
                }
                is OnlineSearchUiState.BerisiSemua -> {
                    val hasil = state.hasil

                    hasil.topResult?.let { top ->
                        item(key = "semua_top_result_${top.type}_${top.id}") {
                            TopResultCard(
                                topResult = top,
                                onPlaySong = onPlaySong,
                                onNavigateToArtist = onNavigateToArtist,
                                onNavigateToAlbum = onNavigateToAlbum,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }

                        if (top.type == TopResultType.ARTIS && top.popularSongs.isNotEmpty()) {
                            item(key = "semua_header_lagu_populer") {
                                Text(
                                    text = "Lagu populer",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    ),
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp)
                                )
                            }

                            val popularList = top.popularSongs.take(4)
                            items(popularList, key = { "populer_${it.id}" }) { popSong ->
                                TrackRowItem(
                                    song = popSong,
                                    // Lagu populer: lagu diketuk dulu, lalu radio lagu serupa (SINGLE_ONLINE).
                                    onClick = { onPlaySong(popSong, emptyList()) },
                                    onMoreClick = { onOpenAddToPlaylist(popSong) },
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                            }
                        }
                    }

                    if (hasil.songs.isNotEmpty()) {
                        item(key = "semua_header_lagu") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Lagu",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                )
                                Text(
                                    text = "Lihat semua",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Accent
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onlineSearchViewModel.setCategory(OnlineSearchCategory.LAGU) }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                        }

                        items(hasil.songs.take(4), key = { "semua_song_${it.id}" }) { song ->
                            TrackRowItem(
                                song = song,
                                onClick = { onPlaySong(song, emptyList()) },
                                onMoreClick = { onOpenAddToPlaylist(song) },
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }

                    if (hasil.artists.isNotEmpty()) {
                        item(key = "semua_header_artis") {
                            Text(
                                text = "Artis",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                ),
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 12.dp)
                            )
                        }

                        item(key = "semua_row_artis") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                items(hasil.artists, key = { "semua_art_${it.browseId}" }) { artist ->
                                    ArtistCircularItem(
                                        artist = artist,
                                        onClick = { onNavigateToArtist(artist.browseId) }
                                    )
                                }
                            }
                        }
                    }

                    if (hasil.albums.isNotEmpty()) {
                        item(key = "semua_header_album") {
                            Text(
                                text = "Album",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                ),
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 12.dp)
                            )
                        }

                        item(key = "semua_row_album") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(hasil.albums, key = { "semua_alb_${it.browseId}" }) { album ->
                                    AlbumSquareCard(
                                        album = album,
                                        onClick = { onNavigateToAlbum(album.browseId) }
                                    )
                                }
                            }
                        }
                    }

                    item(key = "semua_bottom_spacer") {
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
                is OnlineSearchUiState.Berisi -> {
                    items(state.daftar, key = { it.id }) { song ->
                        TrackRowItem(
                            song = song,
                            // Tab Lagu: lagu diketuk dulu, lalu radio lagu serupa (SINGLE_ONLINE).
                            // Daftar hasil pencarian TIDAK dijadikan antrean.
                            onClick = { onPlaySong(song, emptyList()) },
                            onMoreClick = { onOpenAddToPlaylist(song) },
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }
                is OnlineSearchUiState.BerisiArtis -> {
                    items(state.daftar, key = { it.browseId }) { artist ->
                        ArtistRowItem(
                            artist = artist,
                            onClick = { onNavigateToArtist(artist.browseId) },
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }
                is OnlineSearchUiState.BerisiAlbum -> {
                    items(state.daftar, key = { it.browseId }) { album ->
                        AlbumRowItem(
                            album = album,
                            onClick = { onNavigateToAlbum(album.browseId) },
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MoodCard(
    tile: MoodTile,
    coverUrl: String?,
    onClick: () -> Unit
) {
    var hasError by remember(tile.title, coverUrl) { mutableStateOf(false) }

    // Warna konten (teks + ikon cadangan) ditentukan dari luminansi warna kartu,
    // bukan dari tema — sehingga terbaca baik di mode terang maupun gelap.
    val contentColor = remember(tile.solidColor) { contentColorFor(tile.solidColor) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(110.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(tile.solidColor)
            .clickable { onClick() }
    ) {
        Text(
            text = tile.title,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = contentColor
            ),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(14.dp)
        )

        // Pojok kanan bawah: gambar sampul dimiringkan ~20 derajat, bersudut membulat, sebagian keluar dari tepi kartu (di-clip ke kartu).
        // Jika gagal atau belum ada gambar, tampilkan ikon vektor garis tegas sebagai cadangan.
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 18.dp, y = 14.dp)
                .rotate(-20f)
                .size(68.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SurfaceHigh),
            contentAlignment = Alignment.Center
        ) {
            if (!coverUrl.isNullOrBlank() && !hasError) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = tile.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    onError = { hasError = true }
                )
            } else {
                Icon(
                    imageVector = tile.icon,
                    contentDescription = tile.title,
                    tint = contentColor.copy(alpha = 0.85f),
                    modifier = Modifier.size(36.dp)
                )
            }
        }
    }
}

@Composable
private fun ArtistRowItem(artist: ArtistSearchResult, onClick: () -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(artist.browseId) {
        ArtistArtworkApi.prefetch(artist.name)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ThumbnailArt(
            thumbnailUrl = artist.thumbnailUrl,
            contentDescription = "Foto ${artist.name}",
            modifier = Modifier.size(52.dp),
            shape = CircleShape
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                text = artist.name,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = "Artis",
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.sp,
                    color = TextSecondary
                ),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun AlbumRowItem(album: AlbumSearchResult, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ThumbnailArt(
            thumbnailUrl = album.thumbnailUrl,
            contentDescription = "Sampul ${album.title}",
            modifier = Modifier.size(52.dp),
            shape = RoundedCornerShape(8.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                text = album.title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            val subtitle = if (!album.year.isNullOrBlank()) "${album.artist} • ${album.year}" else album.artist
            Text(
                text = subtitle,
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

@Composable
private fun SearchCategoryChip(label: String, isSelected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    val targetBgColor = if (isSelected) Accent else SurfaceHigh
    val targetTextColor = if (isSelected) OnAccent else TextSecondary
    val bgColor by animateColorAsState(
        targetValue = targetBgColor,
        animationSpec = spring(
            dampingRatio = Motion.Standard.dampingRatio,
            stiffness = Motion.Standard.stiffness
        ),
        label = "cat_chip_bg_$label"
    )
    val textColor by animateColorAsState(
        targetValue = targetTextColor,
        animationSpec = spring(
            dampingRatio = Motion.Standard.dampingRatio,
            stiffness = Motion.Standard.stiffness
        ),
        label = "cat_chip_text_$label"
    )

    Box(
        modifier = Modifier
            .clip(shape)
            .background(bgColor)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                color = textColor
            )
        )
    }
}

@Composable
private fun TopResultCard(
    topResult: TopResult,
    onPlaySong: (Song, List<Song>) -> Unit,
    onNavigateToArtist: (String) -> Unit,
    onNavigateToAlbum: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentPlaySong by rememberUpdatedState(onPlaySong)
    val currentNavigateToArtist by rememberUpdatedState(onNavigateToArtist)
    val currentNavigateToAlbum by rememberUpdatedState(onNavigateToAlbum)
    val currentTopResult by rememberUpdatedState(topResult)

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Hasil teratas",
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            ),
            modifier = Modifier.padding(bottom = 12.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SurfaceHigh)
                .border(width = 1.dp, color = Border, shape = RoundedCornerShape(16.dp))
                .clickable {
                    when (currentTopResult.type) {
                        TopResultType.LAGU -> currentTopResult.song?.let { currentPlaySong(it, listOf(it)) }
                        TopResultType.ARTIS -> currentNavigateToArtist(currentTopResult.id)
                        TopResultType.ALBUM -> currentNavigateToAlbum(currentTopResult.id)
                    }
                }
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                val isArtist = topResult.type == TopResultType.ARTIS
                ThumbnailArt(
                    thumbnailUrl = topResult.thumbnailUrl,
                    contentDescription = topResult.title,
                    modifier = Modifier.size(76.dp),
                    shape = if (isArtist) CircleShape else RoundedCornerShape(8.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                    Text(
                        text = topResult.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val subtitleText = topResult.subtitle ?: when (topResult.type) {
                        TopResultType.LAGU -> "Lagu"
                        TopResultType.ARTIS -> "Artis"
                        TopResultType.ALBUM -> "Album"
                    }
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 13.sp,
                            color = TextSecondary
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtistCircularItem(artist: ArtistSearchResult, onClick: () -> Unit) {
    LaunchedEffect(artist.browseId) {
        ArtistArtworkApi.prefetch(artist.name)
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(88.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 4.dp)
    ) {
        ThumbnailArt(
            thumbnailUrl = artist.thumbnailUrl,
            contentDescription = artist.name,
            modifier = Modifier.size(72.dp),
            shape = CircleShape
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = artist.name,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = TextPrimary
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Artis",
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 11.sp,
                color = TextSecondary
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun AlbumSquareCard(album: AlbumSearchResult, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(110.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 4.dp)
    ) {
        ThumbnailArt(
            thumbnailUrl = album.thumbnailUrl,
            contentDescription = album.title,
            modifier = Modifier.size(110.dp),
            shape = RoundedCornerShape(10.dp)
        )
        Spacer(modifier = Modifier.height(8.dp))
        // Padding horizontal kecil agar huruf pertama tidak terpotong clip
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 1.dp)
        ) {
            Text(
                text = album.title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val sub = if (!album.year.isNullOrBlank()) "${album.artist} • ${album.year}" else album.artist
            Text(
                text = sub,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 11.sp,
                    color = TextSecondary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
