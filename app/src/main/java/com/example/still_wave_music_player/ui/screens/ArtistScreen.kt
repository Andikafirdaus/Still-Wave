package com.example.still_wave_music_player.ui.screens

import android.app.Activity
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.still_wave_music_player.data.model.AlbumSearchResult
import com.example.still_wave_music_player.data.model.SimilarArtist
import com.example.still_wave_music_player.data.model.Song
import com.example.still_wave_music_player.ui.components.AppIcons
import com.example.still_wave_music_player.ui.components.ThumbnailArt
import com.example.still_wave_music_player.ui.theme.Accent
import com.example.still_wave_music_player.ui.theme.Background
import com.example.still_wave_music_player.ui.theme.DarkAppColors
import com.example.still_wave_music_player.ui.theme.LocalAppColors
import com.example.still_wave_music_player.ui.theme.SurfaceHigh
import com.example.still_wave_music_player.ui.theme.TextMuted
import com.example.still_wave_music_player.ui.theme.TextPrimary
import com.example.still_wave_music_player.ui.theme.TextSecondary
import com.example.still_wave_music_player.utils.formatDurasi
import com.example.still_wave_music_player.utils.gaussianish
import com.example.still_wave_music_player.viewmodels.AppleArtistState
import com.example.still_wave_music_player.viewmodels.ArtistUiState
import com.example.still_wave_music_player.viewmodels.ArtistViewModel
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun String.toComposeColor(): Color? {
    val hex = removePrefix("#")
    return runCatching {
        when (hex.length) {
            6, 8 -> Color(android.graphics.Color.parseColor("#$hex"))
            else -> null
        }
    }.getOrNull()
}

private fun Color.forPageBackground(): Color {
    val hsl = FloatArray(3)
    val argb = toArgb()
    rgbToHsl((argb shr 16) and 0xFF, (argb shr 8) and 0xFF, argb and 0xFF, hsl)
    hsl[2] = hsl[2].coerceIn(0.05f, 0.10f)
    return Color(hslToColorInt(hsl[0], hsl[1], hsl[2]))
}

private fun rgbToHsl(r: Int, g: Int, b: Int, out: FloatArray) {
    val rf = r / 255f
    val gf = g / 255f
    val bf = b / 255f
    val mx = maxOf(rf, gf, bf)
    val mn = minOf(rf, gf, bf)
    val l = (mx + mn) / 2f
    val d = mx - mn
    val s = if (d == 0f) 0f else d / (1f - abs(2f * l - 1f))
    val h = when {
        d == 0f -> 0f
        mx == rf -> 60f * (((gf - bf) / d) % 6f)
        mx == gf -> 60f * (((bf - rf) / d) + 2f)
        else -> 60f * (((rf - gf) / d) + 4f)
    }
    out[0] = (h + 360f) % 360f
    out[1] = s.coerceIn(0f, 1f)
    out[2] = l.coerceIn(0f, 1f)
}

private fun hslToColorInt(h: Float, s: Float, l: Float): Int {
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (rF, gF, bF) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val r = ((rF + m) * 255f).roundToInt().coerceIn(0, 255)
    val g = ((gF + m) * 255f).roundToInt().coerceIn(0, 255)
    val b = ((bF + m) * 255f).roundToInt().coerceIn(0, 255)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}

@androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
internal fun Modifier.renderEffectBlurred(radiusPx: Float): Modifier =
    graphicsLayer {
        renderEffect = RenderEffect.createBlurEffect(
            radiusPx,
            radiusPx,
            Shader.TileMode.CLAMP
        ).asComposeRenderEffect()
    }

@Composable
fun ArtistScreen(
    browseId: String,
    onBack: () -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    onPlayRadio: (Song) -> Unit,
    onNavigateToAlbum: (String) -> Unit,
    onNavigateToArtistSongs: (String, String) -> Unit,
    onNavigateToArtistReleases: (String, String, Boolean) -> Unit = { _, _, _ -> },
    onOpenAddToPlaylist: (Song) -> Unit = {},
    onNavigateToArtist: (String) -> Unit = {},
    artistViewModel: ArtistViewModel = viewModel()
) {
    CompositionLocalProvider(LocalAppColors provides DarkAppColors) {
        ArtistScreenContent(
            browseId = browseId,
            onBack = onBack,
            onPlaySong = onPlaySong,
            onPlayRadio = onPlayRadio,
            onNavigateToAlbum = onNavigateToAlbum,
            onNavigateToArtistSongs = onNavigateToArtistSongs,
            onNavigateToArtistReleases = onNavigateToArtistReleases,
            onOpenAddToPlaylist = onOpenAddToPlaylist,
            onNavigateToArtist = onNavigateToArtist,
            artistViewModel = artistViewModel
        )
    }
}

@Composable
private fun ArtistScreenContent(
    browseId: String,
    onBack: () -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    onPlayRadio: (Song) -> Unit,
    onNavigateToAlbum: (String) -> Unit,
    onNavigateToArtistSongs: (String, String) -> Unit,
    onNavigateToArtistReleases: (String, String, Boolean) -> Unit = { _, _, _ -> },
    onOpenAddToPlaylist: (Song) -> Unit,
    onNavigateToArtist: (String) -> Unit,
    artistViewModel: ArtistViewModel
) {
    val context = LocalContext.current
    val uiState by artistViewModel.uiState.collectAsStateWithLifecycle()
    val appleState by artistViewModel.appleArtist.collectAsStateWithLifecycle()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val view = LocalView.current

    val listState = rememberLazyListState()

    val heroHeight = LocalConfiguration.current.screenWidthDp.dp * ARTIST_HERO_EXTENT
    val heroHeightPx = with(LocalDensity.current) { heroHeight.toPx() }

    val scrollOffset = remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex == 0) {
                listState.firstVisibleItemScrollOffset
            } else {
                heroHeightPx.toInt()
            }
        }
    }

    val heroAlpha = remember {
        derivedStateOf {
            (1f - scrollOffset.value / (heroHeightPx * 0.85f)).coerceIn(0f, 1f)
        }
    }

    val parallaxY = remember {
        derivedStateOf { scrollOffset.value * 0.45f }
    }

    val topBarAlpha = remember {
        derivedStateOf {
            if (uiState !is ArtistUiState.Sukses) 0f
            else {
                val start = heroHeightPx * 0.5f
                val span = heroHeightPx * 0.35f
                ((scrollOffset.value - start) / span).coerceIn(0f, 1f)
            }
        }
    }

    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            val original = controller.isAppearanceLightStatusBars
            controller.isAppearanceLightStatusBars = false
            onDispose { controller.isAppearanceLightStatusBars = original }
        } else {
            onDispose {}
        }
    }

    LaunchedEffect(browseId) {
        artistViewModel.loadArtist(browseId)
    }

    val fallbackThumb = (uiState as? ArtistUiState.Sukses)?.artist?.thumbnailUrl
    val appleSnapshot = appleState
    val targetPhoto: String? = when (appleSnapshot) {
        is AppleArtistState.Loading -> null
        is AppleArtistState.Ready -> appleSnapshot.artwork?.heroUrl ?: fallbackThumb
        is AppleArtistState.Failed -> fallbackThumb
        is AppleArtistState.Idle -> null
    }?.takeIf { it.isNotBlank() }?.let(::artistHeroUrl)

    val photoDominantColor by produceState<Color?>(
        initialValue = targetPhoto?.let { artistColorCache.get(it) },
        key1 = targetPhoto
    ) {
        if (targetPhoto == null) {
            value = null
            return@produceState
        }
        val cached = artistColorCache.get(targetPhoto)
        if (cached != null) {
            value = cached
            return@produceState
        }
        value = runCatching { extractDominantColor(context, targetPhoto) }
            .getOrNull()
            ?.also { artistColorCache.put(targetPhoto, it) }
    }

    val appleBg = (appleState as? AppleArtistState.Ready)
        ?.artwork?.backgroundColor?.toComposeColor()
    val targetPageColor = (photoDominantColor ?: appleBg)
        ?.forPageBackground()
        ?: DarkAppColors.background
    val pageColor by animateColorAsState(
        targetValue = targetPageColor,
        animationSpec = tween(350),
        label = "page_color"
    )

    val appleKeyColor = (appleState as? AppleArtistState.Ready)
        ?.artwork?.keyColor?.toComposeColor()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(pageColor)
    ) {
        when (val state = uiState) {
            is ArtistUiState.Memuat -> {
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
            }

            is ArtistUiState.Galat -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = statusBarHeight)
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = state.pesan,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 15.sp,
                            color = TextSecondary
                        ),
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceHigh)
                            .clickable { artistViewModel.cobaLagi() }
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

            is ArtistUiState.Sukses -> {
                val artist = state.artist
                val songsToDisplay = artist.topSongs.take(5)
                val identityVisible = appleState is AppleArtistState.Ready ||
                        appleState is AppleArtistState.Failed
                val logoUrl = (appleState as? AppleArtistState.Ready)?.artwork?.logoUrl

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = 0.dp,
                        bottom = 120.dp + bottomInset
                    )
                ) {
                    item(key = "hero") {
                        ArtistHeroHeader(
                            name = artist.name,
                            targetPhoto = targetPhoto,
                            logoUrl = logoUrl,
                            identityVisible = identityVisible,
                            keyColor = appleKeyColor,
                            pageColor = pageColor,
                            height = heroHeight,
                            statusBarHeight = statusBarHeight,
                            parallaxY = parallaxY,
                            alphaState = heroAlpha,
                            showActions = artist.topSongs.isNotEmpty(),
                            onPlaySong = onPlaySong,
                            onPlayRadio = onPlayRadio,
                            songs = artist.topSongs
                        )
                    }

                    val featuredRelease = artist.albums.firstOrNull() ?: artist.singles.firstOrNull()
                    if (featuredRelease != null) {
                        item(key = "featured_release") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(SurfaceHigh)
                                    .clickable { onNavigateToAlbum(featuredRelease.browseId) }
                                    .padding(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    ThumbnailArt(
                                        thumbnailUrl = featuredRelease.thumbnailUrl,
                                        contentDescription = "Sampul ${featuredRelease.title}",
                                        modifier = Modifier
                                            .size(72.dp)
                                            .clip(RoundedCornerShape(10.dp)),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        if (!featuredRelease.year.isNullOrBlank()) {
                                            Text(
                                                text = featuredRelease.year,
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontSize = 12.sp,
                                                    color = TextMuted
                                                )
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                        }
                                        Text(
                                            text = featuredRelease.title,
                                            style = MaterialTheme.typography.bodyLarge.copy(
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = TextPrimary
                                            ),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = AppIcons.ChevronRight,
                                        contentDescription = null,
                                        tint = TextMuted,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    item(key = "top_songs_header") {
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onNavigateToArtistSongs(artist.browseId, artist.name) }
                                .padding(horizontal = 20.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Lagu teratas",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = AppIcons.ChevronRight,
                                contentDescription = "Lihat semua lagu",
                                tint = TextMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    if (artist.topSongs.isEmpty()) {
                        item(key = "top_songs_empty") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 12.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(SurfaceHigh.copy(alpha = 0.5f))
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Tidak ada lagu populer yang tersedia",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 14.sp,
                                        color = TextSecondary
                                    ),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        // ── DAFTAR LAGU TERATAS (Tanpa Angka, Dengan Nama Artis) ──
                        items(
                            items = songsToDisplay,
                            key = { song -> song.id.ifBlank { song.videoId ?: song.title } }
                        ) { song ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onPlaySong(song, artist.topSongs) }
                                    .padding(horizontal = 20.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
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
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextPrimary
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    // Nama Artis di bawah judul
                                    Spacer(modifier = Modifier.height(2.dp))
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
                                if (song.durationMs > 0) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = formatDurasi(song.durationMs),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 12.sp,
                                            color = TextMuted
                                        )
                                    )
                                }
                                IconButton(
                                    onClick = { onOpenAddToPlaylist(song) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = AppIcons.MoreVert,
                                        contentDescription = "Menu aksi lagu ${song.title}",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (artist.albums.isNotEmpty()) {
                        item(key = "albums_header") {
                            Spacer(modifier = Modifier.height(24.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onNavigateToArtistReleases(artist.browseId, artist.name, false)
                                    }
                                    .padding(horizontal = 20.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Album",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = AppIcons.ChevronRight,
                                    contentDescription = "Lihat semua album",
                                    tint = TextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        item(key = "albums_row") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(artist.albums, key = { it.browseId }) { album ->
                                    ArtistReleaseCard(
                                        release = album,
                                        onClick = { onNavigateToAlbum(album.browseId) }
                                    )
                                }
                            }
                        }
                    }

                    if (artist.singles.isNotEmpty()) {
                        item(key = "singles_header") {
                            Spacer(modifier = Modifier.height(24.dp))
                            val hasMoreSingles = !artist.singlesBrowseId.isNullOrBlank()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (hasMoreSingles) {
                                            Modifier.clickable {
                                                onNavigateToArtistReleases(artist.browseId, artist.name, true)
                                            }
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .padding(horizontal = 20.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Single & EP",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                if (hasMoreSingles) {
                                    Icon(
                                        imageVector = AppIcons.ChevronRight,
                                        contentDescription = "Lihat semua single dan EP",
                                        tint = TextMuted,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                        item(key = "singles_row") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(artist.singles, key = { it.browseId }) { single ->
                                    ArtistReleaseCard(
                                        release = single,
                                        onClick = { onNavigateToAlbum(single.browseId) }
                                    )
                                }
                            }
                        }
                    }

                    if (artist.albums.isEmpty() && artist.singles.isEmpty()) {
                        item(key = "releases_empty") {
                            Spacer(modifier = Modifier.height(24.dp))
                            Text(
                                text = "Rilisan",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                ),
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 8.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(SurfaceHigh.copy(alpha = 0.5f))
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Belum ada album atau single yang tersedia",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 14.sp,
                                        color = TextSecondary
                                    ),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                    // ── Artis serupa ──
                    if (artist.similarArtists.isNotEmpty()) {
                        item(key = "similar_header") {
                            Spacer(modifier = Modifier.height(24.dp))
                            Text(
                                text = "Artis serupa",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.2).sp,
                                    color = TextPrimary
                                ),
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                            )
                        }
                        item(key = "similar_row") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                items(artist.similarArtists, key = { it.browseId }) { similar ->
                                    SimilarArtistItem(
                                        artist = similar,
                                        onClick = { onNavigateToArtist(similar.browseId) }
                                    )
                                }
                            }
                        }
                    }

                    // ── Informasi artis ──
                    val bio = artist.description
                    if (!bio.isNullOrBlank()) {
                        item(key = "info_header") {
                            Spacer(modifier = Modifier.height(28.dp))
                            Text(
                                text = "Informasi",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.2).sp,
                                    color = TextPrimary
                                ),
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                            )
                        }
                        item(key = "info_body") {
                            var expanded by remember(bio) { mutableStateOf(false) }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(SurfaceHigh.copy(alpha = 0.55f))
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                            ) {
                                if (!artist.listeners.isNullOrBlank()) {
                                    Text(
                                        text = artist.listeners,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = 0.4.sp,
                                            color = TextMuted
                                        )
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                }
                                Text(
                                    text = bio,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 14.5.sp,
                                        lineHeight = 22.sp,
                                        letterSpacing = 0.05.sp,
                                        fontWeight = FontWeight.Normal,
                                        color = TextPrimary.copy(alpha = 0.82f)
                                    ),
                                    maxLines = if (expanded) Int.MAX_VALUE else 4,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { expanded = !expanded }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (expanded) "Sembunyikan" else "Lihat selengkapnya",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = 0.1.sp,
                                            color = TextPrimary
                                        )
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = if (expanded) AppIcons.ChevronUp else AppIcons.ChevronDown,
                                        contentDescription = null,
                                        tint = TextPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val topBarTitle = if (uiState is ArtistUiState.Sukses) {
            (uiState as ArtistUiState.Sukses).artist.name
        } else ""

        ArtistTopBar(
            artistName = topBarTitle,
            topBarAlpha = topBarAlpha,
            statusBarHeight = statusBarHeight,
            pageColor = pageColor,
            onBack = onBack
        )
    }
}

private val artistColorCache = android.util.LruCache<String, Color>(20)

private suspend fun extractDominantColor(
    context: android.content.Context,
    url: String
): Color? = withContext(Dispatchers.IO) {
    val request = ImageRequest.Builder(context)
        .data(url)
        .size(48)
        .allowHardware(false)
        .build()
    val result = context.imageLoader.execute(request) as? SuccessResult ?: return@withContext null
    val bitmap = result.drawable.toBitmap()
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return@withContext null

    val px = IntArray(w * h)
    bitmap.getPixels(px, 0, w, 0, 0, w, h)

    var sinSum = 0.0
    var cosSum = 0.0
    var satSum = 0.0
    var lightSum = 0.0
    var count = 0
    val hsl = FloatArray(3)
    for (c in px) {
        if (((c ushr 24) and 0xFF) < 128) continue
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        rgbToHsl(r, g, b, hsl)
        if (hsl[1] < 0.18f) continue
        if (hsl[2] < 0.12f || hsl[2] > 0.85f) continue
        val rad = hsl[0] * (Math.PI / 180.0)
        sinSum += sin(rad)
        cosSum += cos(rad)
        satSum += hsl[1]
        lightSum += hsl[2]
        count++
    }
    if (count < 10) return@withContext null

    val avgHue = ((atan2(sinSum / count, cosSum / count) * 180.0 / Math.PI + 360.0) % 360.0).toFloat()
    val avgSat = (satSum / count).toFloat().coerceIn(0.25f, 0.65f)
    val avgLight = (lightSum / count).toFloat().coerceIn(0.15f, 0.6f)
    Color(hslToColorInt(avgHue, avgSat, avgLight))
}

private const val ARTIST_HERO_EXTENT = 1.12f
private const val ARTIST_FOOT_BLUR_START = 0.78f
private const val ARTIST_FOOT_BLUR_END = 1.12f
private const val ARTIST_FOOT_MAX_SIGMA_DP = 28f
private const val ARTIST_FOOT_PX = 320

private val artistFootLevelsDp = floatArrayOf(0f, 2f, 5f, 10f, 20f, 32f, 44f)
private val artistFootCache = android.util.LruCache<String, ImageBitmap>(6)

private fun artistHeroSmooth(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun artistHeroUrl(url: String): String =
    if (url.contains("googleusercontent.com") || url.contains("ggpht.com")) {
        Regex("""=w\d+-h\d+""").replace(url, "=w1080-h1080")
    } else {
        url
    }



private suspend fun bakeArtistFoot(context: android.content.Context, url: String): ImageBitmap? =
    withContext(Dispatchers.Default) {
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(512)
            .allowHardware(false)
            .build()
        val result = context.imageLoader.execute(request) as? SuccessResult ?: return@withContext null
        val decoded = result.drawable.toBitmap()

        val w = ARTIST_FOOT_PX
        val h = (w * ARTIST_HERO_EXTENT).roundToInt()
        val crop = min(decoded.width, decoded.height)
        val square = android.graphics.Bitmap.createBitmap(
            decoded, (decoded.width - crop) / 2, (decoded.height - crop) / 2, crop, crop
        )
        val scaled = android.graphics.Bitmap.createScaledBitmap(square, w, w, true)
        val px = IntArray(w * w)
        scaled.getPixels(px, 0, w, 0, 0, w, w)

        val r0 = IntArray(w * h)
        val g0 = IntArray(w * h)
        val b0 = IntArray(w * h)
        for (y in 0 until h) {
            val srcY = if (y < w) y else (2 * w - 1 - y).coerceAtLeast(0)
            for (x in 0 until w) {
                val c = px[srcY * w + x]
                val i = y * w + x
                r0[i] = (c shr 16) and 0xFF
                g0[i] = (c shr 8) and 0xFF
                b0[i] = c and 0xFF
            }
        }

        val pxPerDp = w / 402f
        val levelsR = ArrayList<IntArray>()
        val levelsG = ArrayList<IntArray>()
        val levelsB = ArrayList<IntArray>()
        for (sigmaDp in artistFootLevelsDp) {
            if (sigmaDp == 0f) {
                levelsR += r0; levelsG += g0; levelsB += b0
            } else {
                val s = sigmaDp * pxPerDp
                levelsR += gaussianish(r0, w, h, s)
                levelsG += gaussianish(g0, w, h, s)
                levelsB += gaussianish(b0, w, h, s)
            }
        }

        val out = IntArray(w * h)
        var seed = 0x2F6E2B1
        for (y in 0 until h) {
            val fr = y.toFloat() / w
            val t = ((fr - ARTIST_FOOT_BLUR_START) / (ARTIST_FOOT_BLUR_END - ARTIST_FOOT_BLUR_START))
                .coerceIn(0f, 1f)
            val sigmaDp = ARTIST_FOOT_MAX_SIGMA_DP * t.pow(1.6f)

            var hi = artistFootLevelsDp.indexOfFirst { it >= sigmaDp }
            if (hi < 0) hi = artistFootLevelsDp.lastIndex
            val lo = max(hi - 1, 0)
            val k = if (hi == lo) 1f
            else ((sigmaDp - artistFootLevelsDp[lo]) / (artistFootLevelsDp[hi] - artistFootLevelsDp[lo]))
                .coerceIn(0f, 1f)

            val alpha = (artistHeroSmooth(0.66f, 0.86f, fr) * 255f).roundToInt()
            val dither = fr > 0.8f
            val row = y * w
            for (x in 0 until w) {
                val i = row + x
                var r = (levelsR[lo][i] * (1f - k) + levelsR[hi][i] * k).roundToInt()
                var g = (levelsG[lo][i] * (1f - k) + levelsG[hi][i] * k).roundToInt()
                var b = (levelsB[lo][i] * (1f - k) + levelsB[hi][i] * k).roundToInt()
                if (dither) {
                    seed = seed xor (seed shl 13)
                    seed = seed xor (seed ushr 17)
                    seed = seed xor (seed shl 5)
                    val n = (seed and 3) - 1
                    r = (r + n).coerceIn(0, 255)
                    g = (g + n).coerceIn(0, 255)
                    b = (b + n).coerceIn(0, 255)
                }
                out[i] = (alpha shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        android.graphics.Bitmap.createBitmap(out, w, h, android.graphics.Bitmap.Config.ARGB_8888)
            .asImageBitmap()
    }

@Composable
private fun ArtistHeroHeader(
    name: String,
    targetPhoto: String?,
    logoUrl: String?,
    identityVisible: Boolean,
    keyColor: Color?,
    pageColor: Color,
    height: Dp,
    statusBarHeight: Dp,
    parallaxY: State<Float>,
    alphaState: State<Float>,
    showActions: Boolean,
    onPlaySong: (Song, List<Song>) -> Unit,
    onPlayRadio: (Song) -> Unit,
    songs: List<Song>
) {
    val side = height / ARTIST_HERO_EXTENT

    val identityAlpha by animateFloatAsState(
        targetValue = if (identityVisible) 1f else 0f,
        animationSpec = tween(250),
        label = "identity_alpha"
    )

    val washStops = remember(pageColor) {
        val count = 40
        Array(count + 1) { i ->
            val p = i / count.toFloat()
            p to pageColor.copy(alpha = artistHeroSmooth(0.55f, 0.95f, p))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .clipToBounds()
            .graphicsLayer { this.alpha = alphaState.value }
    ) {
        Crossfade(
            targetState = targetPhoto,
            animationSpec = tween(350),
            label = "hero_photo"
        ) { photoUrl ->
            if (photoUrl != null) {
                HeroPhotoLayer(photoUrl = photoUrl, side = side, parallaxY = parallaxY)
            } else {
                Box(Modifier.fillMaxSize().background(pageColor))
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(colorStops = washStops))
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(statusBarHeight + 60.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.38f),
                            Color.Transparent
                        )
                    )
                )
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            pageColor.copy(alpha = 0f),
                            pageColor.copy(alpha = 0.55f)
                        )
                    )
                )
        )

        if (identityAlpha > 0.001f) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { this.alpha = identityAlpha }
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (logoUrl != null) {
                        HeroLogo(logoUrl = logoUrl)
                    } else {
                        Text(
                            text = name,
                            style = TextStyle(
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                shadow = Shadow(
                                    color = Color.Black.copy(alpha = 0.5f),
                                    offset = Offset(0f, 2f),
                                    blurRadius = 8f
                                )
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                if (showActions && songs.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ArtistCircleAction(AppIcons.Shuffle, "Acak lagu artis", SurfaceHigh) {
                            val shuffled = songs.shuffled()
                            onPlaySong(shuffled.first(), shuffled)
                        }
                        ArtistCircleAction(
                            AppIcons.Play,
                            "Putar lagu artis",
                            keyColor ?: TextPrimary,
                            iconSize = 32.dp
                        ) {
                            onPlaySong(songs.first(), songs)
                        }
                        ArtistCircleAction(AppIcons.Repeat, "Radio artis", SurfaceHigh) {
                            onPlayRadio(songs.first())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroPhotoLayer(photoUrl: String, side: Dp, parallaxY: State<Float>) {
    val context = LocalContext.current
    val foot by produceState<ImageBitmap?>(
        initialValue = artistFootCache.get(photoUrl),
        key1 = photoUrl
    ) {
        if (value != null) return@produceState
        value = runCatching { bakeArtistFoot(context, photoUrl) }.getOrNull()
            ?.also { artistFootCache.put(photoUrl, it) }
    }
    val footAlpha by animateFloatAsState(
        targetValue = if (foot != null) 1f else 0f,
        animationSpec = tween(450),
        label = "artist_foot_alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { translationY = parallaxY.value }
    ) {
        AsyncImage(
            model = photoUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxWidth()
                .height(side)
        )
        val bitmap = foot
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { this.alpha = footAlpha }
            )
        }
    }
}

@Composable
private fun HeroLogo(logoUrl: String) {
    var loaded by remember(logoUrl) { mutableStateOf(false) }
    val alpha by animateFloatAsState(
        targetValue = if (loaded) 1f else 0f,
        animationSpec = tween(250),
        label = "logo_alpha"
    )
    AsyncImage(
        model = logoUrl,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        alignment = Alignment.Center,
        onSuccess = { loaded = true },
        modifier = Modifier
            .fillMaxWidth(0.70f)
            .height(84.dp)
            .graphicsLayer { this.alpha = alpha }
    )
}

@Composable
private fun ArtistCircleAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    fill: Color,
    iconSize: Dp = 22.dp,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(if (icon == AppIcons.Play) 66.dp else 52.dp)
            .clip(CircleShape)
            .background(fill)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (icon == AppIcons.Play) Background else TextPrimary,
            modifier = Modifier
                .size(iconSize)
                .then(if (icon == AppIcons.Play) Modifier.padding(start = 3.dp) else Modifier)
        )
    }
}

@Composable
private fun ArtistTopBar(
    artistName: String,
    topBarAlpha: State<Float>,
    statusBarHeight: Dp,
    pageColor: Color,
    onBack: () -> Unit
) {
    val alpha = topBarAlpha.value
    val isScrolled = alpha > 0.5f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(pageColor.copy(alpha = alpha))
            .padding(top = statusBarHeight)
            .height(56.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (isScrolled) Color.Transparent
                        else Color.Black.copy(alpha = 0.4f * (1f - alpha))
                    )
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.ArrowBack,
                    contentDescription = "Kembali",
                    tint = if (isScrolled) TextPrimary else Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Text(
                text = artistName,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer { this.alpha = alpha }
            )
        }
    }
}

@Composable
private fun ArtistReleaseCard(
    release: AlbumSearchResult,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(140.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
    ) {
        ThumbnailArt(
            thumbnailUrl = release.thumbnailUrl,
            contentDescription = "Sampul ${release.title}",
            modifier = Modifier.size(140.dp),
            shape = RoundedCornerShape(12.dp)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp)
        ) {
            Text(
                text = release.title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!release.year.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = release.year,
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
}

/**
 * Kartu bulat untuk artis serupa di bagian bawah halaman artis.
 */
@Composable
private fun SimilarArtistItem(
    artist: SimilarArtist,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(96.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ThumbnailArt(
            thumbnailUrl = artist.thumbnailUrl,
            contentDescription = "Foto ${artist.name}",
            modifier = Modifier.size(88.dp),
            shape = CircleShape
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = artist.name,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.1.sp,
                color = TextPrimary.copy(alpha = 0.9f)
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}