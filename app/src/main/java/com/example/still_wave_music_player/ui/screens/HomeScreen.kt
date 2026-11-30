package com.example.still_wave_music_player.ui.screens

import android.widget.Toast
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.still_wave_music_player.data.local.getSongKey
import com.example.still_wave_music_player.data.model.OnlinePlaylistSearchResult
import com.example.still_wave_music_player.data.model.Song
import com.example.still_wave_music_player.ui.components.AlbumArt
import com.example.still_wave_music_player.ui.components.AppIcons
import com.example.still_wave_music_player.ui.components.ThumbnailArt
import com.example.still_wave_music_player.ui.theme.Accent
import com.example.still_wave_music_player.ui.theme.Background
import com.example.still_wave_music_player.ui.theme.Border
import com.example.still_wave_music_player.ui.theme.SurfaceHigh
import com.example.still_wave_music_player.ui.theme.TextPrimary
import com.example.still_wave_music_player.ui.theme.TextSecondary
import com.example.still_wave_music_player.ui.theme.TextMuted
import com.example.still_wave_music_player.viewmodels.GenreSectionState
import com.example.still_wave_music_player.viewmodels.HomeViewModel
import com.example.still_wave_music_player.viewmodels.SectionStatus
import java.util.Calendar

private data class HeroPage(val label: String, val song: Song)

private const val HERO_RATIO = 1f / 1.2f
private val SIDE_PADDING = 24.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    recentlyPlayed: List<Song> = emptyList(),
    onPlaySong: (Song, List<Song>) -> Unit = { _, _ -> },
    onOpenAddToPlaylist: (Song) -> Unit = {},
    onSelectMood: (String) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onNavigateToPlaylist: (String) -> Unit = {},
    homeViewModel: HomeViewModel = viewModel()
) {
    val context = LocalContext.current
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val imePadding = WindowInsets.ime.asPaddingValues().calculateBottomPadding()

    val recent = remember(recentlyPlayed) {
        recentlyPlayed.distinctBy { it.getSongKey() }.take(10)
    }
    val state by homeViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state.toastMessage) {
        state.toastMessage?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            homeViewModel.clearToast()
        }
    }

    val hero = remember(recent, state.forYouSongs, state.forYouStatus) {
        buildHeroPages(recent, state.forYouSongs, state.forYouStatus)
    }
    val listState = rememberLazyListState()
    val moods = listOf("Sedih", "Galau", "Santai", "Semangat", "Fokus", "Romantis", "Pesta", "Tidur")

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = { homeViewModel.refreshAll() },
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                bottom = (164.dp + bottomInset + imePadding).coerceAtLeast(164.dp + bottomInset)
            ),
            verticalArrangement = Arrangement.spacedBy(28.dp)
        ) {
            item(key = "beranda_hero") {
                if (hero.isEmpty()) {
                    EmptyHeroHeader(onSettings = onOpenSettings)
                } else {
                    HeroPager(
                        pages = hero,
                        listState = listState,
                        onPlay = onPlaySong,
                        onSettings = onOpenSettings
                    )
                }
            }

            if (recent.isNotEmpty()) {
                item(key = "beranda_recent") {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        SectionLabel("Baru diputar")
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = SIDE_PADDING),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(recent, key = { "recent_${it.getSongKey()}" }) { song ->
                                RecentSquare(
                                    song = song,
                                    onClick = { onPlaySong(song, recent) },
                                    onLongClick = { onOpenAddToPlaylist(song) }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "beranda_mood") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionLabel("Suasana")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = SIDE_PADDING),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(moods, key = { "mood_$it" }) { mood ->
                            MoodHeroCard(label = mood, onClick = { onSelectMood(mood) })
                        }
                    }
                }
            }

            if (state.forYouStatus != SectionStatus.KOSONG) {
                item(key = "beranda_foryou") {
                    HomeSongListSection(
                        title = "Untuk kamu",
                        status = state.forYouStatus,
                        songs = state.forYouSongs,
                        pesan = state.forYouPesan,
                        onPlay = onPlaySong,
                        onMenu = onOpenAddToPlaylist,
                        retry = homeViewModel::retryForYou,
                        panel = true
                    )
                }
            }

            val similarTitle = state.similarTitle
            if (state.similarStatus != SectionStatus.KOSONG && !similarTitle.isNullOrBlank()) {
                item(key = "beranda_similar") {
                    HomeSongCarouselSection(
                        title = "Mirip dengan $similarTitle",
                        status = state.similarStatus,
                        songs = state.similarSongs,
                        pesan = state.similarPesan,
                        onPlay = onPlaySong,
                        onMenu = onOpenAddToPlaylist,
                        retry = homeViewModel::retrySimilar
                    )
                }
            }

            if (state.trendingStatus != SectionStatus.KOSONG) {
                item(key = "beranda_trending") {
                    PopularRankedSection(
                        title = "Sedang populer",
                        status = state.trendingStatus,
                        songs = state.trendingSongs,
                        pesan = state.trendingPesan,
                        onPlay = onPlaySong,
                        onMenu = onOpenAddToPlaylist,
                        retry = homeViewModel::retryTrending
                    )
                }
            }

            items(
                items = state.genreSections
                    .filter { it.status != SectionStatus.KOSONG }
                    .take(2),
                key = { "genre_section_${it.genre.params}" }
            ) { genre ->
                GenrePlaylistSection(
                    state = genre,
                    retry = { homeViewModel.retryGenre(genre.genre.params) },
                    open = onNavigateToPlaylist
                )
            }
        }
    }
}

private fun cleanHeroArtist(artist: String): String {
    return artist
        .replace(Regex("\\s*,?\\s*\\d+(?:[.,]\\d+)?\\s*(?:jt|rb|m|k)?\\s*x\\s*ditonton.*$", RegexOption.IGNORE_CASE), "")
        .trim()
        .ifBlank { artist.trim() }
}

private fun buildHeroPages(
    recent: List<Song>,
    recommendations: List<Song>,
    status: SectionStatus
): List<HeroPage> {
    val timeLabel = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 4..10 -> "Pilihan pagi ini"
        in 11..14 -> "Pilihan siang ini"
        in 15..18 -> "Pilihan sore ini"
        else -> "Pilihan malam ini"
    }
    return buildList {
        recent.firstOrNull()?.let { add(HeroPage("Lanjutkan", it)) }
        if (status == SectionStatus.BERISI) {
            recommendations.take(3).forEach { add(HeroPage(timeLabel, it)) }
        }
    }
}

@Composable
private fun HeroPager(
    pages: List<HeroPage>,
    listState: LazyListState,
    onPlay: (Song, List<Song>) -> Unit,
    onSettings: () -> Unit
) {
    val pager = rememberPagerState(pageCount = { pages.size })

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(HERO_RATIO)
            .graphicsLayer {
                // Dibaca di fase gambar supaya tidak merekomposisi tiap frame.
                val offset = if (listState.firstVisibleItemIndex == 0) {
                    listState.firstVisibleItemScrollOffset
                } else {
                    size.height.toInt()
                }
                translationY = offset * 0.5f
                val fadeSpan = size.height * 0.55f
                alpha = ((fadeSpan - offset) / fadeSpan).coerceIn(0f, 1f)
            }
    ) {
        HorizontalPager(
            state = pager,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize()
        ) { index ->
            HeroPageContent(
                page = pages[index],
                count = pages.size,
                current = pager.currentPage,
                onPlay = { onPlay(pages[index].song, pages.map { it.song }) }
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent)
                    )
                )
        )

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 12.dp, end = 16.dp)
                .size(36.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.38f))
                .clickable { onSettings() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = AppIcons.Settings,
                contentDescription = "Pengaturan",
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun HeroPageContent(
    page: HeroPage,
    count: Int,
    current: Int,
    onPlay: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        AlbumArt(
            song = page.song,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // Wajib: tanpa layer offscreen, DstIn ikut menghapus latar halaman.
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithContent {
                    drawContent()
                    val stops = Array(17) { i ->
                        val t = i / 16f
                        val s = t * t * t * (t * (t * 6f - 15f) + 10f)
                        t to Color.Black.copy(alpha = 1f - s)
                    }
                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = stops,
                            startY = size.height * (1f - 0.42f),
                            endY = size.height
                        ),
                        blendMode = BlendMode.DstIn
                    )
                },
            shape = RoundedCornerShape(0.dp),
            sizeDp = 1200.dp,
            customSizePx = 1200
        )

        // Scrim khusus area metadata agar teks tetap terbaca di atas artwork terang.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(250.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.22f),
                            Color.Black.copy(alpha = 0.86f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = SIDE_PADDING, vertical = 22.dp)
        ) {
            Text(
                text = page.label.uppercase(),
                fontSize = 11.sp,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.92f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = page.song.title,
                fontSize = 34.sp,
                lineHeight = 38.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.8).sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = cleanHeroArtist(page.song.artist),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.94f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(18.dp))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable { onPlay() }
                        .padding(start = 18.dp, end = 22.dp, top = 11.dp, bottom = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = AppIcons.Play,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Putar",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.Black
                    )
                }
                Spacer(Modifier.weight(1f))
                if (count > 1) PageIndicator(count = count, current = current)
            }
        }
    }
}

@Composable
private fun PageIndicator(count: Int, current: Int) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(count) { index ->
            val width by animateDpAsState(
                targetValue = if (index == current) 18.dp else 5.dp,
                animationSpec = tween(200),
                label = "indicator_$index"
            )
            Box(
                modifier = Modifier
                    .width(width)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(if (index == current) Color.White else Color.White.copy(alpha = 0.32f))
            )
        }
    }
}

@Composable
private fun EmptyHeroHeader(onSettings: () -> Unit) {
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 4..10 -> "Selamat pagi"
            in 11..14 -> "Selamat siang"
            in 15..18 -> "Selamat sore"
            else -> "Selamat malam"
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = SIDE_PADDING, vertical = 24.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = greeting.uppercase(),
                fontSize = 13.sp,
                letterSpacing = 2.sp,
                color = TextSecondary,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(SurfaceHigh)
                    .clickable { onSettings() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.Settings,
                    contentDescription = "Pengaturan",
                    tint = TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Mau dengar apa?",
            fontSize = 34.sp,
            lineHeight = 40.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.8).sp,
            color = TextPrimary
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 18.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        color = TextPrimary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SIDE_PADDING),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun SectionHeaderWithRetry(title: String, retry: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SIDE_PADDING),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontSize = 18.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "Coba lagi",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Accent,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { retry() }
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun SkeletonRowItem() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SIDE_PADDING, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(SurfaceHigh)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.6f)
                    .height(12.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(SurfaceHigh)
            )
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.35f)
                    .height(10.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(SurfaceHigh)
            )
        }
    }
}

@Composable
private fun HomeSongListSection(
    title: String,
    status: SectionStatus,
    panel: Boolean = false,
    songs: List<Song>,
    pesan: String?,
    onPlay: (Song, List<Song>) -> Unit,
    onMenu: (Song) -> Unit,
    retry: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        when (status) {
            SectionStatus.KOSONG -> Unit
            SectionStatus.MEMUAT -> {
                SectionLabel(title)
                Spacer(Modifier.height(8.dp))
                repeat(3) { SkeletonRowItem() }
            }
            SectionStatus.GALAT -> {
                SectionHeaderWithRetry(title = title, retry = retry)
                Text(
                    text = pesan ?: "Gagal memuat",
                    fontSize = 13.sp,
                    color = TextSecondary,
                    modifier = Modifier.padding(horizontal = SIDE_PADDING)
                )
            }
            SectionStatus.BERISI -> {
                SectionLabel(title)
                Spacer(Modifier.height(6.dp))
                songs.take(5).forEach { song ->
                    SongRowItem(
                        song = song,
                        onClick = { onPlay(song, songs) },
                        onMenu = { onMenu(song) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SongRowItem(song: Song, onClick: () -> Unit, onMenu: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = SIDE_PADDING, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AlbumArt(
            song = song,
            modifier = Modifier.size(48.dp),
            shape = RoundedCornerShape(10.dp),
            sizeDp = 48.dp
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = song.artist,
                fontSize = 12.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onMenu, modifier = Modifier.size(44.dp)) {
            Icon(
                imageVector = AppIcons.MoreVert,
                contentDescription = "Menu opsi untuk ${song.title}",
                tint = TextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun HomeSongCarouselSection(
    title: String,
    status: SectionStatus,
    songs: List<Song>,
    pesan: String?,
    onPlay: (Song, List<Song>) -> Unit,
    onMenu: (Song) -> Unit,
    retry: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (status) {
            SectionStatus.KOSONG -> Unit
            SectionStatus.MEMUAT -> {
                SectionLabel(title)
                Spacer(Modifier.height(8.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = SIDE_PADDING), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(3) { Box(Modifier.size(112.dp).clip(RoundedCornerShape(14.dp)).background(SurfaceHigh)) }
                }
            }
            SectionStatus.GALAT -> {
                SectionHeaderWithRetry(title, retry)
                Text(pesan ?: "Gagal memuat", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = SIDE_PADDING))
            }
            SectionStatus.BERISI -> {
                SectionLabel(title)
                LazyRow(contentPadding = PaddingValues(horizontal = SIDE_PADDING), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(songs.take(10), key = { "similar_${it.getSongKey()}" }) { song ->
                        Column(Modifier.width(112.dp).combinedClickable(onClick = { onPlay(song, songs) }, onLongClick = { onMenu(song) })) {
                            AlbumArt(song, Modifier.size(112.dp).clip(RoundedCornerShape(14.dp)), RoundedCornerShape(14.dp), 112.dp)
                            Spacer(Modifier.height(6.dp))
                            Text(song.title, fontSize = 12.sp, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(song.artist, fontSize = 11.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PopularRankedSection(
    title: String,
    status: SectionStatus,
    songs: List<Song>,
    pesan: String?,
    onPlay: (Song, List<Song>) -> Unit,
    onMenu: (Song) -> Unit,
    retry: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        when (status) {
            SectionStatus.KOSONG -> Unit
            SectionStatus.MEMUAT -> { SectionLabel(title); repeat(3) { SkeletonRowItem() } }
            SectionStatus.GALAT -> { SectionHeaderWithRetry(title, retry); Text(pesan ?: "Gagal memuat", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = SIDE_PADDING)) }
            SectionStatus.BERISI -> {
                SectionLabel(title)
                songs.take(5).forEach { song ->
                    Row(Modifier.fillMaxWidth().clickable { onPlay(song, songs) }.padding(horizontal = SIDE_PADDING, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        AlbumArt(song, Modifier.size(48.dp), RoundedCornerShape(10.dp), 48.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(song.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(song.artist, fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { onMenu(song) }, modifier = Modifier.size(44.dp)) { Icon(AppIcons.MoreVert, "Menu opsi untuk ${song.title}", tint = TextSecondary) }
                    }
                }
            }
        }
    }
}

@Composable
private fun GenrePlaylistSection(
    state: GenreSectionState,
    retry: () -> Unit,
    open: (String) -> Unit
) {
    val title = "Pilihan ${state.genre.displayName} untukmu"
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (state.status) {
            SectionStatus.KOSONG -> Unit
            SectionStatus.MEMUAT -> {
                SectionLabel(title)
                Spacer(Modifier.height(8.dp))
                repeat(3) { SkeletonRowItem() }
            }
            SectionStatus.GALAT -> {
                SectionHeaderWithRetry(title = title, retry = retry)
                Text(
                    text = state.pesan ?: "Gagal memuat",
                    fontSize = 13.sp,
                    color = TextSecondary,
                    modifier = Modifier.padding(horizontal = SIDE_PADDING)
                )
            }
            SectionStatus.BERISI -> {
                SectionLabel(title)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = SIDE_PADDING),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = state.playlists.take(10),
                        key = { "playlist_${it.browseId}" }
                    ) { playlist ->
                        PlaylistCard(
                            playlist = playlist,
                            onClick = { open(playlist.browseId) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistCard(playlist: OnlinePlaylistSearchResult, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(112.dp)
            .clickable { onClick() }
    ) {
        ThumbnailArt(
            thumbnailUrl = playlist.thumbnailUrl,
            contentDescription = "Sampul ${playlist.title}",
            modifier = Modifier
                .size(112.dp)
                .clip(RoundedCornerShape(14.dp)),
            shape = RoundedCornerShape(14.dp)
        )
        Spacer(Modifier.height(7.dp))
        Text(
            text = playlist.title,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "Playlist",
            fontSize = 11.sp,
            color = TextSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun PlaylistRowItem(playlist: OnlinePlaylistSearchResult, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = SIDE_PADDING, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ThumbnailArt(
            thumbnailUrl = playlist.thumbnailUrl,
            contentDescription = "Sampul ${playlist.title}",
            modifier = Modifier.size(48.dp),
            shape = RoundedCornerShape(10.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = playlist.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            playlist.author?.takeIf { it.isNotBlank() }?.let { author ->
                Text(
                    text = author,
                    fontSize = 12.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentSquare(song: Song, onClick: () -> Unit, onLongClick: () -> Unit) {
    Column(modifier = Modifier.width(84.dp)) {
        AlbumArt(
            song = song,
            modifier = Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(14.dp))
                .combinedClickable(onClick = onClick, onLongClick = onLongClick),
            shape = RoundedCornerShape(14.dp),
            sizeDp = 84.dp
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = song.title,
            fontSize = 12.sp,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MoodHeroCard(label: String, onClick: () -> Unit) {
    val moodColor = when (label) {
        "Sedih" -> Color(0xFF303746)
        "Galau" -> Color(0xFF493642)
        "Santai" -> Color(0xFF30483F)
        "Semangat" -> Color(0xFF59442B)
        "Fokus" -> Color(0xFF343B51)
        "Romantis" -> Color(0xFF563640)
        "Pesta" -> Color(0xFF4D3D5C)
        else -> Color(0xFF303D48)
    }
    Box(
        modifier = Modifier
            .width(172.dp)
            .height(92.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(moodColor)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.BottomStart
    ) {
        Column {
            Text(
                text = label,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = moodDescription(label),
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun moodDescription(label: String): String = when (label) {
    "Sedih" -> "Untuk malam yang tenang"
    "Galau" -> "Temani perasaanmu"
    "Santai" -> "Dengarkan tanpa terburu-buru"
    "Semangat" -> "Naikkan energimu"
    "Fokus" -> "Musik untuk berkonsentrasi"
    "Romantis" -> "Untuk suasana spesial"
    "Pesta" -> "Saatnya bersenang-senang"
    else -> "Musik sebelum tidur"
}

@Composable
fun TrackRowItem(
    song: Song,
    onClick: () -> Unit = {},
    onMoreClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AlbumArt(
            song = song,
            modifier = Modifier.size(52.dp),
            shape = RoundedCornerShape(12.dp),
            sizeDp = 52.dp
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    textIndent = TextIndent(firstLine = 2.sp),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodySmall.copy(
                    textIndent = TextIndent(firstLine = 2.sp),
                    fontSize = 12.sp,
                    color = TextSecondary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = { onMoreClick?.invoke() }, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = AppIcons.MoreVert,
                contentDescription = "Menu opsi untuk ${song.title}",
                tint = TextSecondary
            )
        }
    }
}
