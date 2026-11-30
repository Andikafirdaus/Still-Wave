package com.example.still_wave_music_player.ui.screens

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.still_wave_music_player.data.model.LyricLine
import com.example.still_wave_music_player.data.model.LyricsUiState
import com.example.still_wave_music_player.data.model.Song
import com.example.still_wave_music_player.together.ListenTogetherManager
import com.example.still_wave_music_player.together.TogetherStatus
import com.example.still_wave_music_player.ui.components.AlbumArt
import com.example.still_wave_music_player.ui.components.AppIcons
import com.example.still_wave_music_player.ui.components.ListenTogetherSheet
import com.example.still_wave_music_player.ui.components.QueueContent
import com.example.still_wave_music_player.ui.components.QueueSheet
import com.example.still_wave_music_player.ui.theme.Accent
import com.example.still_wave_music_player.ui.theme.Background
import com.example.still_wave_music_player.ui.theme.DarkAppColors
import com.example.still_wave_music_player.ui.theme.LocalAppColors
import com.example.still_wave_music_player.ui.theme.Motion
import com.example.still_wave_music_player.ui.theme.SurfaceHigh
import com.example.still_wave_music_player.ui.theme.TextPrimary
import com.example.still_wave_music_player.ui.theme.TextSecondary
import com.example.still_wave_music_player.utils.ArtworkBackdrop
import com.example.still_wave_music_player.utils.ArtworkBackdropLoader
import com.example.still_wave_music_player.utils.formatDurasi
import androidx.core.view.WindowInsetsControllerCompat
import com.example.still_wave_music_player.viewmodels.RepeatMode
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    song: Song,
    isPlaying: Boolean,
    progress: Float,
    currentPositionMs: Long = 0L,
    lyricsState: LyricsUiState = LyricsUiState.Loading,
    isBuffering: Boolean = false,
    isLyricsEnabled: Boolean = true,
    isShuffle: Boolean,
    repeatMode: RepeatMode,
    isFavorite: Boolean = false,
    queue: List<Song> = emptyList(),
    isRadioQueue: Boolean = false,
    animationsEnabled: Boolean = true,
    expansion: () -> Float = { 1f },
    onClose: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Float) -> Unit,
    onSeekToPosition: (Long) -> Unit = {},
    onToggleShuffle: () -> Unit,
    onChangeRepeatMode: () -> Unit,
    onToggleFavorite: () -> Unit = {},
    onJumpToQueue: (Int) -> Unit = {},
    onRemoveFromQueue: (Int) -> Unit = {},
    onClearQueue: () -> Unit = {},
    onOpenAddToPlaylist: () -> Unit = {},
    onNavigateToArtist: (String) -> Unit = {},
    onNavigateToAlbum: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    CompositionLocalProvider(LocalAppColors provides DarkAppColors) {
        BackHandler(enabled = true) {
            onClose()
        }

        var showLyrics by rememberSaveable { mutableStateOf(false) }
        var showQueue by rememberSaveable { mutableStateOf(false) }
        var showTogetherSheet by rememberSaveable { mutableStateOf(false) }

        var isControlsVisible by rememberSaveable { mutableStateOf(true) }
        var isProgressBarVisible by rememberSaveable { mutableStateOf(true) }

        var interactionTrigger by remember { mutableIntStateOf(0) }

        // Tinggi panel kontrol: penuh (dengan bilah progres) dan saat ini (bisa lebih pendek)
        var fullControlsHeightPx by remember { mutableIntStateOf(0) }
        var currentControlsHeightPx by remember { mutableIntStateOf(0) }

        val context = LocalContext.current
        val density = LocalDensity.current
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

        var backdrop by remember(song.id) {
            mutableStateOf(ArtworkBackdropLoader.getCached(song.id))
        }
        LaunchedEffect(song.id) {
            backdrop = ArtworkBackdropLoader.load(context, song)
            // TEMP hapus nanti
            Log.d(
                "PlayerBackdrop",
                "song=${song.id} backdrop=${if (backdrop == null) "NULL" else "OK ${backdrop?.image?.width}x${backdrop?.image?.height}"}"
            )
        }

        // Player selalu memakai status bar terang; nilai halaman sebelumnya dipulihkan saat keluar.
        val playerView = LocalView.current
        DisposableEffect(playerView) {
            val window = (playerView.context as? android.app.Activity)?.window
            val controller = window?.let { WindowInsetsControllerCompat(it, playerView) }
            val previousLight = controller?.isAppearanceLightStatusBars
            controller?.isAppearanceLightStatusBars = false
            onDispose {
                if (previousLight != null) controller.isAppearanceLightStatusBars = previousLight
            }
        }

        // ── Animasi morph sampul <-> lirik ─────────────────────────────────────
        // 0f = mode sampul, 1f = mode lirik. Satu nilai ini menggerakkan judul, artis,
        // tombol, sampul kecil, dan memudarkan sampul besar sebagai satu halaman.
        val morphProgress by animateFloatAsState(
            targetValue = if (showLyrics || showQueue) 1f else 0f,
            animationSpec = if (animationsEnabled) {
                tween(durationMillis = if (showLyrics || showQueue) 600 else 500, easing = FastOutSlowInEasing)
            } else {
                snap()
            },
            label = "MorphProgress"
        )

        // Blur bertahap khusus konten lirik: 24dp -> 0 saat masuk, 0 -> 24dp saat keluar
        val lyricsBlur by animateDpAsState(
            targetValue = if (showLyrics) 0.dp else 24.dp,
            animationSpec = if (animationsEnabled) {
                if (showLyrics) {
                    tween(durationMillis = 1000, easing = FastOutSlowInEasing, delayMillis = 130)
                } else {
                    tween(durationMillis = 400, easing = FastOutSlowInEasing)
                }
            } else {
                snap()
            },
            label = "LyricsBlur"
        )

        // Lirik naik + memudar masuk; mulai sedikit setelah gerakan header dimulai
        val lyricsEnterProgress by animateFloatAsState(
            targetValue = if (showLyrics) 1f else 0f,
            animationSpec = if (animationsEnabled) {
                if (showLyrics) {
                    tween(durationMillis = 650, delayMillis = 130, easing = FastOutSlowInEasing)
                } else {
                    tween(durationMillis = 350, easing = FastOutSlowInEasing)
                }
            } else {
                snap()
            },
            label = "LyricsEnterProgress"
        )

        // Antrean menunggu header selesai morph terlebih dahulu agar tidak muncul mendadak.
        val queueEnterProgress by animateFloatAsState(
            targetValue = if (showQueue) 1f else 0f,
            animationSpec = if (animationsEnabled) {
                if (showQueue) {
                    tween(durationMillis = 420, delayMillis = 620, easing = FastOutSlowInEasing)
                } else {
                    tween(durationMillis = 280, easing = FastOutSlowInEasing)
                }
            } else {
                snap()
            },
            label = "QueueEnterProgress"
        )

        val queueLayerVisible by remember {
            derivedStateOf { showQueue || queueEnterProgress > 0.001f }
        }

        // Hanya berubah saat nilainya membalik, sehingga tidak merekomposisi tiap frame
        val coverVisible by remember {
            derivedStateOf { !(showLyrics || showQueue) || morphProgress < 0.999f }
        }
        val lyricsLayerVisible by remember {
            derivedStateOf { showLyrics || lyricsEnterProgress > 0.001f }
        }

        val lyricsBottomPadding by animateDpAsState(
            targetValue = if (!showLyrics || isControlsVisible) {
                with(density) { currentControlsHeightPx.toDp() }
            } else {
                0.dp
            },
            animationSpec = if (animationsEnabled) tween(300) else snap(),
            label = "LyricsBottomPadding"
        )

        val togetherState by ListenTogetherManager.uiState.collectAsState()
        val isTogetherConnected = togetherState.status == TogetherStatus.Terhubung

        LaunchedEffect(isLyricsEnabled) {
            if (!isLyricsEnabled) {
                showLyrics = false
            }
        }

        LaunchedEffect(showLyrics, interactionTrigger) {
            if (showLyrics) {
                isProgressBarVisible = true
                delay(4000)
                isProgressBarVisible = false
            } else {
                isProgressBarVisible = true
            }
        }

        val toggleLyrics: () -> Unit = {
            showLyrics = !showLyrics
            if (showLyrics) showQueue = false
            if (showLyrics) isControlsVisible = true
            interactionTrigger++
        }

        val toggleQueue: () -> Unit = {
            showQueue = !showQueue
            if (showQueue) showLyrics = false
            if (showQueue) isControlsVisible = true
            interactionTrigger++
        }

        val panelBg = Background

        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .background(Background)
        ) {
            val screenHeightPx = with(density) { maxHeight.toPx() }
            val screenWidthPx = with(density) { maxWidth.toPx() }
            val statusTopPx = with(density) { statusTop.toPx() }
            val rowHeight = 56.dp
            val rowHeightPx = with(density) { rowHeight.toPx() }
            val headerHeightPx = with(density) { 56.dp.toPx() }
            val sideInset = 26.dp
            val artWidthPx = screenWidthPx
            val artHeightPx = screenWidthPx
            val artLeftPx = 0f
            val artTopPx = 0f
            // Pusat metadata berada setelah fade sampul, bukan di tengah sisa layar.
            val metadataCenterPx = artHeightPx + with(density) { 64.dp.toPx() }
            val coverCenterPx = metadataCenterPx
            val headerCenterPx = statusTopPx + with(density) { 36.dp.toPx() }

            // Latar BitChord: artwork diperbesar, diburamkan, lalu diberi wash gelap
            // agar seluruh halaman tetap mengambil warna dari lagu tanpa hard edge.
            // Backdrop hasil bake 56px: crossfade antar lagu, lalu diperbesar centerCrop.
            Crossfade(
                targetState = backdrop,
                animationSpec = tween(500),
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = 1f - 0.65f * morphProgress },
                label = "artwork_backdrop_crossfade"
            ) { baked ->
                // Pakai fillMaxSize(), bukan matchParentSize(): isi Crossfade berada dalam Box.
                Box(modifier = Modifier.fillMaxSize()) {
                    if (baked != null) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val seamY = artHeightPx.coerceIn(1f, size.height)
                            val src = baked.image
                            val srcSize = IntSize(src.width, src.height)
                            val w = size.width.roundToInt()
                            drawImage(
                                image = src,
                                srcSize = srcSize,
                                dstOffset = IntOffset(0, 0),
                                dstSize = IntSize(w, seamY.roundToInt()),
                                filterQuality = FilterQuality.High
                            )
                            val rest = size.height - seamY
                            if (rest > 1f) {
                                withTransform({
                                    scale(scaleX = 1f, scaleY = -1f, pivot = Offset(0f, seamY))
                                }) {
                                    drawImage(
                                        image = src,
                                        srcSize = srcSize,
                                        dstOffset = IntOffset(0, (seamY - rest).roundToInt()),
                                        dstSize = IntSize(w, rest.roundToInt()),
                                        filterQuality = FilterQuality.High
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Black.copy(alpha = 0.10f),
                                            Color.Black.copy(alpha = 0.38f)
                                        ),
                                        startY = artHeightPx * 0.8f,
                                        endY = screenHeightPx
                                    )
                                )
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Background)
                        )
                    }
                }
            }

            // 1. Sampul besar full-bleed: menyentuh tepi kiri/kanan dan menembus status bar,
            //    dengan tepi bawah yang melebur ke latar blur (tanpa garis potong).
            if (coverVisible) {
                Box(
                    modifier = Modifier
                        .offset {
                            val e = expansion().coerceIn(0f, 1f)
                            IntOffset(
                                lerp(24.dp.roundToPx().toFloat(), artLeftPx, e).roundToInt(),
                                lerp(8.dp.roundToPx().toFloat(), artTopPx, e).roundToInt()
                            )
                        }
                        .layout { measurable, constraints ->
                            val e = expansion().coerceIn(0f, 1f)
                            val thumb = 40.dp.roundToPx().toFloat()
                            val w = lerp(thumb, artWidthPx, e).roundToInt().coerceAtLeast(1)
                            val h = lerp(thumb, artHeightPx, e).roundToInt().coerceAtLeast(1)
                            val placeable = measurable.measure(Constraints.fixed(w, h))
                            layout(w, h) { placeable.place(0, 0) }
                        }
                        .graphicsLayer {
                            alpha = 1f - morphProgress
                            val e = expansion().coerceIn(0f, 1f)
                            shape = RoundedCornerShape(lerp(10.dp.toPx(), 0.dp.toPx(), e))
                            clip = true
                            // Wajib: DstIn tidak boleh menghapus latar di belakang sampul.
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                        .drawWithContent {
                            drawContent()
                            // Pudar halus: 42% bawah sampul, kurva smootherstep.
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
                        }
                ) {
                    AlbumArt(
                        song = song,
                        modifier = Modifier.fillMaxSize(),
                        shape = RoundedCornerShape(0.dp),
                        sizeDp = 600.dp,
                        customSizePx = 1200
                    )
                }
            }

            // Header BitChord: drag handle + konteks pemutaran, dilukis DI ATAS sampul.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = statusTop + 8.dp)
                    .graphicsLayer { alpha = ((expansion() - 0.1f) / 0.4f).coerceIn(0f, 1f) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .width(42.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color.White.copy(alpha = 0.85f))
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Memutar dari ${song.album ?: song.artist}",
                    color = Color.White.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.45f),
                            offset = Offset(0f, 1f),
                            blurRadius = 4f
                        )
                    ),
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
            }

            // Isi lain (lirik, judul, kontrol) memudar bersama kartu; sampul tetap terlihat sampai jadi thumbnail
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = ((expansion() - 0.1f) / 0.4f).coerceIn(0f, 1f) }
            ) {
                // 2. Lirik: naik dari bawah, memudar masuk, buram -> tajam
                if (lyricsLayerVisible) {
                    LyricsArea(
                        song = song,
                        lyricsState = lyricsState,
                        currentPositionMs = currentPositionMs,
                        showLyrics = showLyrics,
                        animationsEnabled = animationsEnabled,
                        onToggleControls = {
                            isControlsVisible = !isControlsVisible
                            interactionTrigger++
                        },
                        onSeekToPosition = { timeMs ->
                            onSeekToPosition(timeMs)
                            interactionTrigger++
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = statusTop + 72.dp, bottom = lyricsBottomPadding)
                            .clipToBounds()
                            .graphicsLayer {
                                val p = lyricsEnterProgress
                                alpha = p
                                translationY = (1f - p) * 48.dp.toPx()
                                if (animationsEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    val blurPx = lyricsBlur.toPx()
                                    if (blurPx > 0.5f) {
                                        renderEffect = BlurEffect(blurPx, blurPx, TileMode.Decal)
                                    }
                                }
                            }
                    )
                }

                if (queueLayerVisible) {
                    QueueContent(
                        currentSong = song,
                        queue = queue,
                        isRadioQueue = isRadioQueue,
                        onJumpTo = onJumpToQueue,
                        onRemove = onRemoveFromQueue,
                        onClearQueue = onClearQueue,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = statusTop + 72.dp, bottom = lyricsBottomPadding)
                            .clipToBounds()
                            .graphicsLayer {
                                alpha = queueEnterProgress
                                translationY = (1f - queueEnterProgress) * 36.dp.toPx()
                            }
                    )
                }

            }

            // 3. Judul, artis, tombol: satu baris yang berpindah dari bawah sampul ke header,
            //    dan saat kartu ditutup meluncur ke posisi teks mini player. Berada di luar
            //    wrapper pemudar supaya tetap terlihat sampai tiba di mini player.
            MorphingTitleRow(
                expansion = expansion,
                song = song,
                isFavorite = isFavorite,
                morph = { morphProgress },
                coverCenterPx = coverCenterPx,
                headerCenterPx = headerCenterPx,
                rowHeight = rowHeight,
                isReady = fullControlsHeightPx > 0,
                onToggleFavorite = onToggleFavorite,
                onOpenAddToPlaylist = onOpenAddToPlaylist,
                artistTint = backdrop?.accent?.let { lerpColor(Color.White, it, 0.35f) } ?: Color.White,
                onNavigateToArtist = onNavigateToArtist
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = ((expansion() - 0.1f) / 0.4f).coerceIn(0f, 1f) }
            ) {
                // 4. Panel kontrol: SATU saja, diam di tempat saat transisi sampul <-> lirik
                AnimatedVisibility(
                    visible = !showLyrics || isControlsVisible,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    // Tanpa kotak, tanpa bingkai. Latar panel menyatu dengan latar layar:
                    //  - mode sampul: cahaya buram dari sampul (glow) yang memudar ke atas
                    //  - mode lirik/antrean: warna latar polos + pemudar halus di tepi atas,
                    //    supaya teks yang menggulir tidak terpotong tajam
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { size ->
                                if (size.height > 0) {
                                    currentControlsHeightPx = size.height
                                    if (!showLyrics || isProgressBarVisible) {
                                        fullControlsHeightPx = size.height
                                    }
                                }
                            }
                            .drawBehind {
                                val m = morphProgress
                                if (m > 0.001f) {
                                    val fadePx = 28.dp.toPx()
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(
                                                panelBg.copy(alpha = 0f),
                                                panelBg
                                            ),
                                            startY = -fadePx,
                                            endY = 0f
                                        ),
                                        topLeft = Offset(0f, -fadePx),
                                        size = Size(size.width, fadePx),
                                        alpha = m
                                    )
                                    drawRect(panelBg, alpha = m)
                                }
                            }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 24.dp, vertical = 8.dp)
                        ) {
                            PlayerPlaybackControls(
                                song = song,
                                progress = progress,
                                isProgressBarVisible = !showLyrics || isProgressBarVisible,
                                isPlaying = isPlaying,
                                isBuffering = isBuffering,
                                isShuffle = isShuffle,
                                repeatMode = repeatMode,
                                isLyricsEnabled = isLyricsEnabled,
                                showLyrics = showLyrics,
                                showQueue = showQueue,
                                isTogetherConnected = isTogetherConnected,
                                onSeek = onSeek,
                                onTogglePlayPause = onTogglePlayPause,
                                onPrevious = onPrevious,
                                onNext = onNext,
                                onToggleShuffle = onToggleShuffle,
                                onChangeRepeatMode = onChangeRepeatMode,
                                onToggleLyrics = toggleLyrics,
                                onOpenTogether = { showTogetherSheet = true },
                                onOpenQueue = toggleQueue,
                                onInteraction = { interactionTrigger++ }
                            )
                        }
                    }
                }
            }
        }

        if (showTogetherSheet) {
            ListenTogetherSheet(
                onDismiss = { showTogetherSheet = false }
            )
        }
    }
}

/**
 * Baris judul + artis + tombol (menu, favorit) yang berpindah dari bawah sampul (mode sampul)
 * ke header (mode lirik) mengikuti nilai morph 0..1. Sampul kecil muncul di kiri saat mendekati 1.
 */
@Composable
private fun MorphingTitleRow(
    expansion: () -> Float,
    song: Song,
    isFavorite: Boolean,
    morph: () -> Float,
    coverCenterPx: Float,
    headerCenterPx: Float,
    rowHeight: Dp,
    isReady: Boolean,
    onToggleFavorite: () -> Unit,
    onOpenAddToPlaylist: () -> Unit,
    artistTint: Color,
    onNavigateToArtist: (String) -> Unit
) {
    val t = morph()
    // c: 0f = kartu penuh, 1f = sudah menjadi mini player
    val c = (1f - expansion()).coerceIn(0f, 1f)
    val baseSide = lerp(24f, 20f, t)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(rowHeight)
            .offset {
                val base = lerp(coverCenterPx, headerCenterPx, morph())
                // Pusat teks mini player = 28dp dari atas kartu saat sudah turun penuh
                val center = lerp(base, 28.dp.toPx(), c)
                IntOffset(0, (center - rowHeight.toPx() / 2f).roundToInt())
            }
            .graphicsLayer {
                // Memudar di akhir, bergantian dengan teks mini player yang muncul
                alpha = if (isReady) (expansion() / 0.3f).coerceIn(0f, 1f) else 0f
            }
            .padding(
                start = lerp(baseSide, 76f, c).dp,
                end = lerp(baseSide, 72f, c).dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (t > 0.01f && c < 0.99f) {
            AlbumArt(
                song = song,
                modifier = Modifier
                    .width(lerp(0f, 48f, t * (1f - c)).dp)
                    .height(48.dp)
                    .graphicsLayer { alpha = t * (1f - c) },
                shape = RoundedCornerShape(8.dp),
                sizeDp = 48.dp,
                customSizePx = 150
            )
            Spacer(modifier = Modifier.width(lerp(0f, 12f, t * (1f - c)).dp))
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = lerp(lerp(23f, 18f, t), 14f, c).sp,
                    fontWeight = FontWeight(lerp(700f, 500f, c).roundToInt()),
                    letterSpacing = (-0.4).sp,
                    color = TextPrimary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            // Artis memudar dan tingginya menyusut ke nol saat menjadi satu baris di mini player
            Column(
                modifier = Modifier
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val h = (placeable.height * (1f - c)).roundToInt()
                        layout(placeable.width, h) { placeable.place(0, 0) }
                    }
                    .clipToBounds()
                    .graphicsLayer { alpha = (1f - c * 1.6f).coerceIn(0f, 1f) }
            ) {
                Spacer(modifier = Modifier.height(lerp(4f, 0f, t).dp))
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = lerp(16f, 14f, t).sp,
                        fontWeight = FontWeight.Medium,
                        color = artistTint.copy(alpha = 0.75f)
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable(enabled = song.artistBrowseId != null) {
                        song.artistBrowseId?.let { onNavigateToArtist(it) }
                    }
                )
            }
        }

        // Tombol favorit & menu: favorit berupa glyph polos, menu memakai lingkaran tipis
        // (pola BitChord). Keduanya memudar dan menyusut saat menjadi mini player.
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val w = (placeable.width * (1f - c)).roundToInt()
                    layout(w, placeable.height) { placeable.place(0, 0) }
                }
                .clipToBounds()
                .graphicsLayer { alpha = (1f - c * 2.5f).coerceIn(0f, 1f) }
        ) {
            BouncyIconButton(
                icon = if (isFavorite) AppIcons.FavoriteFilled else AppIcons.Favorite,
                contentDescription = "Favorit",
                tint = if (isFavorite) Color.White else Color.White.copy(alpha = 0.75f),
                onClick = onToggleFavorite,
                iconSize = 24.dp,
                minTouchSize = 40.dp
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = { onOpenAddToPlaylist() })
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "•••",
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        style = MaterialTheme.typography.labelLarge.copy(
                            shadow = Shadow(
                                color = Color.Black.copy(alpha = 0.35f),
                                offset = Offset(0f, 1f),
                                blurRadius = 2f
                            )
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun MorphCircleButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    circleAlpha: Float,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = circleAlpha)),
        contentAlignment = Alignment.Center
    ) {
        BouncyIconButton(
            icon = icon,
            contentDescription = contentDescription,
            tint = tint,
            onClick = onClick,
            iconSize = 22.dp,
            minTouchSize = 44.dp
        )
    }
}

@Composable
private fun CustomProgressBar(
    progress: Float,
    songDurationMs: Long,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragProgress by remember { mutableFloatStateOf(0f) }

    val activeProgress = if (isDragging) dragProgress else progress.coerceIn(0f, 1f)

    val trackHeight by animateDpAsState(
        targetValue = if (isDragging) 10.dp else 5.dp,
        animationSpec = tween(durationMillis = 120),
        label = "progress_track_height"
    )

    Column(modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = { offset ->
                            isDragging = true
                            dragProgress = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            val released = tryAwaitRelease()
                            if (released) {
                                onSeek(dragProgress)
                            }
                            isDragging = false
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            dragProgress = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            onSeek(dragProgress)
                            isDragging = false
                        },
                        onDragCancel = {
                            isDragging = false
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            dragProgress = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        }
                    )
                },
            contentAlignment = Alignment.CenterStart
        ) {
            val widthPx = constraints.maxWidth.toFloat()

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.25f))
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth(activeProgress)
                    .height(trackHeight)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.92f))
            )

            // Tidak ada thumb saat diam; titik sentuh hanya muncul ketika pengguna sedang seek.
            if (isDragging) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset((widthPx * activeProgress - 5.dp.toPx()).roundToInt(), 0) }
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        val currentMs = (activeProgress * songDurationMs).toLong().coerceAtLeast(0L)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatDurasi(currentMs),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.85f)
                )
            )
            Text(
                text = "-" + formatDurasi((songDurationMs - currentMs).coerceAtLeast(0L)),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.85f)
                )
            )
        }
    }
}

@Composable
private fun DeviceVolumeRow() {
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    } ?: return

    val maxVolume = remember(audioManager) {
        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }
    var volume by remember(audioManager) {
        mutableIntStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC))
    }

    // Ikuti perubahan volume dari tombol fisik / panel sistem
    DisposableEffect(context, audioManager) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) {
                volume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = AppIcons.VolumeDown,
            contentDescription = "Volume",
            tint = Color.White.copy(alpha = 0.78f),
            modifier = Modifier.size(18.dp)
        )
        Slider(
            value = volume.toFloat() / maxVolume,
            onValueChange = { value ->
                val target = (value * maxVolume).roundToInt().coerceIn(0, maxVolume)
                if (target != volume) {
                    volume = target
                    runCatching {
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                    }
                }
            },
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.3f)
            )
        )
        Icon(
            imageVector = AppIcons.VolumeUp,
            contentDescription = "Volume maksimal",
            tint = Color.White.copy(alpha = 0.78f),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun BigPlayPauseButton(
    isPlaying: Boolean,
    isBuffering: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isPressed by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.86f else 1f,
        animationSpec = spring(
            dampingRatio = 0.8f,
            stiffness = 400f
        ),
        label = "big_play_scale"
    )

    // BitChord: bukan tombol bulat, melainkan glyph putih polos berukuran besar.
    Box(
        modifier = modifier
            .size(72.dp)
            .scale(scale)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        tryAwaitRelease()
                        isPressed = false
                    },
                    onTap = {
                        onClick()
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        if (isBuffering) {
            CircularProgressIndicator(
                modifier = Modifier.size(34.dp),
                color = Color.White,
                strokeWidth = 2.5.dp
            )
        } else {
            Icon(
                imageVector = if (isPlaying) AppIcons.Pause else AppIcons.Play,
                contentDescription = if (isPlaying) "Jeda" else "Putar",
                tint = Color.White,
                modifier = Modifier.size(46.dp)
            )
        }
    }
}

@Composable
private fun BouncyIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconSize: androidx.compose.ui.unit.Dp = 24.dp,
    minTouchSize: androidx.compose.ui.unit.Dp = 48.dp
) {
    var isPressed by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.80f else 1f,
        animationSpec = spring(
            dampingRatio = 0.8f,
            stiffness = 400f
        ),
        label = "icon_btn_scale"
    )

    Box(
        modifier = modifier
            .sizeIn(minWidth = minTouchSize, minHeight = minTouchSize)
            .scale(scale)
            .semantics { role = Role.Button }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        tryAwaitRelease()
                        isPressed = false
                    },
                    onTap = {
                        onClick()
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

private enum class PlayerGlyph { Lyrics, Output, Queue }

@Composable
private fun PlayerGlyphButton(
    kind: PlayerGlyph,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) Color.White.copy(alpha = 0.2f) else Color.Transparent)
            .pointerInput(Unit) { detectTapGestures(onTap = { onClick() }) },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(28.dp)) {
            val c = Color.White.copy(alpha = if (active) 1f else 0.82f)
            when (kind) {
                PlayerGlyph.Lyrics -> {
                    drawRoundRect(
                        color = c,
                        topLeft = Offset(size.width * 0.08f, size.height * 0.12f),
                        size = Size(size.width * 0.84f, size.height * 0.62f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.width * 0.18f)
                    )
                    val tail = androidx.compose.ui.graphics.Path().apply {
                        moveTo(size.width * 0.25f, size.height * 0.70f)
                        lineTo(size.width * 0.20f, size.height * 0.94f)
                        lineTo(size.width * 0.45f, size.height * 0.72f)
                        close()
                    }
                    drawPath(tail, c)
                    drawCircle(Color.Black.copy(alpha = 0.65f), size.width * 0.045f, Offset(size.width * 0.34f, size.height * 0.43f))
                    drawCircle(Color.Black.copy(alpha = 0.65f), size.width * 0.045f, Offset(size.width * 0.50f, size.height * 0.43f))
                    drawCircle(Color.Black.copy(alpha = 0.65f), size.width * 0.045f, Offset(size.width * 0.66f, size.height * 0.43f))
                }
                PlayerGlyph.Output -> {
                    drawCircle(c, size.width * 0.14f, Offset(size.width * 0.5f, size.height * 0.78f))
                    drawLine(c, Offset(size.width * 0.5f, size.height * 0.64f), Offset(size.width * 0.5f, size.height * 0.22f), strokeWidth = size.width * 0.10f)
                    drawArc(c, 205f, 130f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(size.width * 0.085f), topLeft = Offset(size.width * 0.18f, size.height * 0.02f), size = Size(size.width * 0.64f, size.height * 0.64f))
                    drawArc(c, 220f, 100f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(size.width * 0.085f), topLeft = Offset(size.width * 0.30f, size.height * 0.14f), size = Size(size.width * 0.40f, size.height * 0.40f))
                }
                PlayerGlyph.Queue -> {
                    val dotX = size.width * 0.16f
                    val lineStart = size.width * 0.34f
                    for (i in 0..2) {
                        val y = size.height * (0.25f + i * 0.25f)
                        drawCircle(c, size.width * 0.055f, Offset(dotX, y))
                        drawRoundRect(c, Offset(lineStart, y - size.width * 0.045f), Size(size.width * 0.52f, size.width * 0.09f), androidx.compose.ui.geometry.CornerRadius(size.width * 0.045f))
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerPlaybackControls(
    song: Song,
    progress: Float,
    isProgressBarVisible: Boolean,
    isPlaying: Boolean,
    isBuffering: Boolean,
    isShuffle: Boolean,
    repeatMode: RepeatMode,
    isLyricsEnabled: Boolean,
    showLyrics: Boolean,
    showQueue: Boolean,
    isTogetherConnected: Boolean,
    onSeek: (Float) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onChangeRepeatMode: () -> Unit,
    onToggleLyrics: () -> Unit,
    onOpenTogether: () -> Unit,
    onOpenQueue: () -> Unit,
    onInteraction: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Progress Bar
    AnimatedVisibility(
        visible = isProgressBarVisible,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically()
    ) {
        CustomProgressBar(
            progress = progress,
            songDurationMs = song.durationMs,
            onSeek = {
                onSeek(it)
                onInteraction()
            }
        )
    }

    Spacer(modifier = Modifier.height(16.dp))

    // ── Baris Kontrol Utama ala BitChord: hanya prev / play / next, glyph polos ──
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        BouncyIconButton(
            icon = AppIcons.SkipPrevious,
            contentDescription = "Sebelumnya",
            tint = Color.White.copy(alpha = 0.9f),
            iconSize = 36.dp,
            minTouchSize = 56.dp,
            modifier = Modifier.weight(1f),
            onClick = onPrevious
        )

        BigPlayPauseButton(
            isPlaying = isPlaying,
            isBuffering = isBuffering,
            onClick = onTogglePlayPause,
            modifier = Modifier.weight(1f)
        )

        BouncyIconButton(
        icon = AppIcons.SkipNext,
        contentDescription = "Berikutnya",
        tint = Color.White.copy(alpha = 0.9f),
        iconSize = 36.dp,
        minTouchSize = 56.dp,
        modifier = Modifier.weight(1f),
        onClick = onNext
        )
    }

    Spacer(modifier = Modifier.height(18.dp))

    // ── Volume perangkat (mengikuti BitChord) ──
    DeviceVolumeRow()

    Spacer(modifier = Modifier.height(14.dp))

    // ── Baris ikon sekunder: glyph putih tipis, sebaris rata ──
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        if (isLyricsEnabled) {
            PlayerGlyphButton(
                kind = PlayerGlyph.Lyrics,
                contentDescription = "Lirik",
                active = showLyrics,
                onClick = onToggleLyrics
            )
        }

        PlayerGlyphButton(
            kind = PlayerGlyph.Output,
            contentDescription = "Output audio",
            active = false,
            onClick = {}
        )

        PlayerGlyphButton(
            kind = PlayerGlyph.Queue,
            contentDescription = "Antrean",
            active = showQueue,
            onClick = onOpenQueue
        )
    }

    Spacer(modifier = Modifier.height(4.dp))

    Text(
        text = "Di ponsel ini",
        fontSize = 12.sp,
        color = Color.White.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center
    )
}

private const val LYRIC_ANCHOR_FRACTION = 0.35f

private fun calculateLineProgress(globalProgress: Float, index: Int): Float {
    if (index >= 12) return 1f
    val startFrac = index * 0.05f
    val durationFrac = 0.45f
    val raw = ((globalProgress - startFrac) / durationFrac).coerceIn(0f, 1f)
    return FastOutSlowInEasing.transform(raw)
}

@Composable
private fun LyricsArea(
    song: Song,
    lyricsState: LyricsUiState,
    currentPositionMs: Long,
    showLyrics: Boolean,
    animationsEnabled: Boolean,
    onToggleControls: () -> Unit,
    onSeekToPosition: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    LyricsContent(
        song = song,
        lyricsState = lyricsState,
        currentPositionMs = currentPositionMs,
        showLyrics = showLyrics,
        animationsEnabled = animationsEnabled,
        onToggleControls = onToggleControls,
        onSeekToPosition = onSeekToPosition,
        modifier = modifier
    )
}

@Composable
private fun LyricsContent(
    song: Song,
    lyricsState: LyricsUiState,
    currentPositionMs: Long,
    showLyrics: Boolean,
    animationsEnabled: Boolean,
    onToggleControls: () -> Unit,
    onSeekToPosition: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val animProgress = remember { Animatable(0f) }
    var isAnimationFinished by remember { mutableStateOf(!animationsEnabled) }
    val hasLyrics = lyricsState is LyricsUiState.Synced || lyricsState is LyricsUiState.Plain
    val view = LocalView.current
    DisposableEffect(showLyrics) {
        view.keepScreenOn = showLyrics
        onDispose { view.keepScreenOn = false }
    }

    LaunchedEffect(showLyrics, song.id, hasLyrics, animationsEnabled) {
        if (!showLyrics || !animationsEnabled || !hasLyrics) {
            animProgress.snapTo(1f)
            isAnimationFinished = true
        } else {
            isAnimationFinished = false
            animProgress.snapTo(0f)
            animProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 1000, easing = LinearEasing)
            )
            isAnimationFinished = true
        }
    }

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onToggleControls() }
                )
            }
    ) {
        when (lyricsState) {
            is LyricsUiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(32.dp),
                        color = Accent,
                        strokeWidth = 2.5.dp
                    )
                }
            }
            is LyricsUiState.NotFound -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Lirik tidak ditemukan",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 15.sp,
                                color = TextSecondary
                            )
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Sudah dicari di semua sumber lirik",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 12.sp,
                                color = TextSecondary.copy(alpha = 0.7f)
                            )
                        )
                    }
                }
            }
            is LyricsUiState.Error -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 32.dp)
                    ) {
                        Text(
                            text = "Lirik gagal dimuat",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 15.sp,
                                color = TextSecondary
                            )
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = lyricsState.message + " Putar ulang lagu untuk mencoba lagi.",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 12.sp,
                                color = TextSecondary.copy(alpha = 0.7f)
                            ),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
            is LyricsUiState.Instrumental -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Lagu instrumental",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 15.sp,
                            color = TextSecondary
                        )
                    )
                }
            }
            is LyricsUiState.Plain -> {
                val scrollState = rememberScrollState()
                val plainLines = remember(lyricsState.text) { lyricsState.text.lines() }
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val bottomPadding = (maxHeight * 0.4f).coerceAtLeast(64.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .padding(
                                start = 24.dp,
                                end = 24.dp,
                                top = 24.dp,
                                bottom = bottomPadding
                            )
                    ) {
                        Text(
                            text = if (lyricsState.source.isNotBlank()) {
                                "Sumber: ${lyricsState.source} · Lirik biasa (tidak tersinkron)"
                            } else {
                                "Lirik tidak tersinkron"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 12.sp,
                                color = TextSecondary.copy(alpha = 0.7f),
                                fontWeight = FontWeight.Medium
                            ),
                            modifier = Modifier.padding(bottom = 16.dp)
                        )

                        plainLines.forEachIndexed { index, lineText ->
                            val lineModifier = if (!isAnimationFinished && index < 12) {
                                val lineProgress = calculateLineProgress(animProgress.value, index)
                                Modifier.graphicsLayer {
                                    translationY = 36.dp.toPx() * (1f - lineProgress)
                                    alpha = lineProgress
                                }
                            } else {
                                Modifier
                            }
                            Text(
                                text = if (lineText.isEmpty()) " " else lineText,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = FontFamily.SansSerif,
                                    fontSize = 18.sp,
                                    lineHeight = 26.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextPrimary
                                ),
                                modifier = lineModifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
            is LyricsUiState.Synced -> {
                val lines = lyricsState.lines
                val listState = rememberLazyListState()

                val activeIndex = remember(currentPositionMs, lines) {
                    val idx = lines.indexOfLast { it.timeMs <= currentPositionMs }
                    if (idx == -1) 0 else idx
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val anchorOffsetDp = maxHeight * LYRIC_ANCHOR_FRACTION
                    val bottomPaddingDp = maxHeight - anchorOffsetDp

                    // FIX: Hapus scrollOffset karena contentPadding sudah menggeser posisi awal
                    LaunchedEffect(activeIndex) {
                        if (lines.isNotEmpty() && activeIndex in lines.indices) {
                            listState.animateScrollToItem(
                                index = activeIndex
                            )
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            top = anchorOffsetDp,
                            bottom = bottomPaddingDp,
                            start = 32.dp,
                            end = 32.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(32.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        itemsIndexed(lines) { index, line ->
                            val lineModifier = if (!isAnimationFinished && index < 12) {
                                val lineProgress = calculateLineProgress(animProgress.value, index)
                                Modifier.graphicsLayer {
                                    translationY = 36.dp.toPx() * (1f - lineProgress)
                                    alpha = lineProgress
                                }
                            } else {
                                Modifier
                            }
                            LyricLine(
                                line = line,
                                isActive = index == activeIndex,
                                index = index,
                                onClick = { onSeekToPosition(line.timeMs) },
                                modifier = lineModifier
                            )
                        }
                    }

                    // Label sumber di sudut atas area lirik
                    Text(
                        text = if (lyricsState.source.isNotBlank()) {
                            "Sumber: ${lyricsState.source} · Tersinkron"
                        } else {
                            "Tersinkron"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 12.sp,
                            color = TextSecondary.copy(alpha = 0.7f),
                            fontWeight = FontWeight.Medium
                        ),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = 32.dp, top = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LyricLine(
    line: LyricLine,
    isActive: Boolean,
    index: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val textColor by animateColorAsState(
        targetValue = if (isActive) TextPrimary else TextSecondary.copy(alpha = 0.3f),
        animationSpec = spring(
            dampingRatio = 0.8f,
            stiffness = 400f
        ),
        label = "lyric_color_$index"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(vertical = 4.dp)
    ) {
        Text(
            text = line.text,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontFamily = FontFamily.SansSerif,
                fontSize = 42.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1).sp,
                color = textColor,
                lineHeight = 52.sp
            )
        )
        line.background?.takeIf { it.isNotBlank() }?.let { background ->
            Text(
                text = background,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.SansSerif,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Medium,
                    color = textColor.copy(alpha = 0.65f),
                    lineHeight = 30.sp
                )
            )
        }
    }
}