package com.example.still_wave_music_player.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.still_wave_music_player.data.model.LyricLine
import com.example.still_wave_music_player.data.model.LyricsUiState
import com.example.still_wave_music_player.data.model.Song
import com.example.still_wave_music_player.together.ListenTogetherManager
import com.example.still_wave_music_player.together.TogetherStatus
import com.example.still_wave_music_player.ui.components.AlbumArt
import com.example.still_wave_music_player.ui.components.AppIcons
import com.example.still_wave_music_player.ui.components.ListenTogetherSheet
import com.example.still_wave_music_player.ui.components.QueueSheet
import com.example.still_wave_music_player.ui.theme.Accent
import com.example.still_wave_music_player.ui.theme.Background
import com.example.still_wave_music_player.ui.theme.SurfaceHigh
import com.example.still_wave_music_player.ui.theme.TextPrimary
import com.example.still_wave_music_player.ui.theme.TextSecondary
import com.example.still_wave_music_player.utils.formatDurasi
import com.example.still_wave_music_player.viewmodels.RepeatMode
import kotlinx.coroutines.delay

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
    BackHandler(enabled = true) {
        onClose()
    }

    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var showQueueSheet by rememberSaveable { mutableStateOf(false) }
    var showTogetherSheet by rememberSaveable { mutableStateOf(false) }

    var isControlsVisible by rememberSaveable { mutableStateOf(true) }
    var isProgressBarVisible by rememberSaveable { mutableStateOf(true) }

    var interactionTrigger by remember { mutableIntStateOf(0) }

    val togetherState by ListenTogetherManager.uiState.collectAsState()
    val isTogetherConnected = togetherState.status == TogetherStatus.Terhubung

    var totalDrag by remember { mutableFloatStateOf(0f) }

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

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Background)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { totalDrag = 0f },
                    onDragEnd = { totalDrag = 0f },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        totalDrag += dragAmount
                        if (totalDrag > 120f) {
                            onClose()
                            totalDrag = 0f
                        }
                    }
                )
            }
    ) {
        if (!showLyrics) {
            Box(modifier = Modifier.fillMaxSize()) {
                AlbumArt(
                    song = song,
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxSize(0.68f),
                    shape = RoundedCornerShape(0.dp),
                    sizeDp = 600.dp,
                    customSizePx = 1200
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxSize(0.68f)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Background.copy(alpha = 0.5f),
                                    Background.copy(alpha = 0.9f),
                                    Background
                                ),
                                startY = 400f
                            )
                        )
                )
            }

            // Panel Kontrol Bawah Mode Sampul
            AnimatedVisibility(
                visible = true,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Background.copy(alpha = 0.85f),
                                    Background // Solid di paling bawah
                                )
                            )
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = song.title,
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontSize = 26.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = song.artist,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = TextPrimary
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable(enabled = song.artistBrowseId != null) {
                                        song.artistBrowseId?.let { onNavigateToArtist(it) }
                                    }
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                BouncyIconButton(
                                    icon = if (isFavorite) AppIcons.FavoriteFilled else AppIcons.Favorite,
                                    contentDescription = "Favorit",
                                    tint = if (isFavorite) Accent else TextPrimary,
                                    onClick = onToggleFavorite
                                )
                                BouncyIconButton(
                                    icon = AppIcons.MoreVert,
                                    contentDescription = "Menu",
                                    tint = TextPrimary,
                                    onClick = onOpenAddToPlaylist
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(24.dp))

                        PlayerPlaybackControls(
                            song = song,
                            progress = progress,
                            isProgressBarVisible = true,
                            isPlaying = isPlaying,
                            isBuffering = isBuffering,
                            isShuffle = isShuffle,
                            repeatMode = repeatMode,
                            isLyricsEnabled = isLyricsEnabled,
                            showLyrics = false,
                            isTogetherConnected = isTogetherConnected,
                            onSeek = onSeek,
                            onTogglePlayPause = onTogglePlayPause,
                            onPrevious = onPrevious,
                            onNext = onNext,
                            onToggleShuffle = onToggleShuffle,
                            onChangeRepeatMode = onChangeRepeatMode,
                            onToggleLyrics = {
                                showLyrics = true
                                isControlsVisible = true
                                interactionTrigger++
                            },
                            onOpenTogether = { showTogetherSheet = true },
                            onOpenQueue = { showQueueSheet = true },
                            onInteraction = { interactionTrigger++ }
                        )
                    }
                }
            }
        } else {
            // Mode Lirik:
            // 1. Latar sampul buram penuh layar
            Box(modifier = Modifier.fillMaxSize().background(Background))
            AlbumArt(
                song = song,
                modifier = Modifier
                    .fillMaxSize()
                    .scale(1.3f)
                    .blur(50.dp),
                shape = RoundedCornerShape(0.dp),
                sizeDp = 1000.dp,
                customSizePx = 1500
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
            )

            // 2. Foreground Column: Header di atas, daftar lirik dengan weight(1f) dan clipToBounds, kontrol di bawah
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                // Header (LyricsHeader / TopLyricsBar)
                LyricsHeader(
                    song = song,
                    isFavorite = isFavorite,
                    onToggleFavorite = onToggleFavorite,
                    onOpenAddToPlaylist = onOpenAddToPlaylist,
                    onNavigateToArtist = onNavigateToArtist,
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                )

                // Daerah daftar lirik di antara header dan kontrol
                LyricsArea(
                    song = song,
                    lyricsState = lyricsState,
                    currentPositionMs = currentPositionMs,
                    onToggleControls = {
                        isControlsVisible = !isControlsVisible
                        interactionTrigger++
                    },
                    onSeekToPosition = { timeMs ->
                        onSeekToPosition(timeMs)
                        interactionTrigger++
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                )

                // Kontrol di bawah
                AnimatedVisibility(
                    visible = isControlsVisible,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth()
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
                                isProgressBarVisible = isProgressBarVisible,
                                isPlaying = isPlaying,
                                isBuffering = isBuffering,
                                isShuffle = isShuffle,
                                repeatMode = repeatMode,
                                isLyricsEnabled = isLyricsEnabled,
                                showLyrics = true,
                                isTogetherConnected = isTogetherConnected,
                                onSeek = onSeek,
                                onTogglePlayPause = onTogglePlayPause,
                                onPrevious = onPrevious,
                                onNext = onNext,
                                onToggleShuffle = onToggleShuffle,
                                onChangeRepeatMode = onChangeRepeatMode,
                                onToggleLyrics = {
                                    showLyrics = false
                                    interactionTrigger++
                                },
                                onOpenTogether = { showTogetherSheet = true },
                                onOpenQueue = { showQueueSheet = true },
                                onInteraction = { interactionTrigger++ }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showQueueSheet) {
        QueueSheet(
            currentSong = song,
            queue = queue,
            isRadioQueue = isRadioQueue,
            onJumpTo = onJumpToQueue,
            onRemove = onRemoveFromQueue,
            onClearQueue = onClearQueue,
            onDismissRequest = { showQueueSheet = false }
        )
    }

    if (showTogetherSheet) {
        ListenTogetherSheet(
            onDismiss = { showTogetherSheet = false }
        )
    }
}

@Composable
private fun TopLyricsBar(
    song: Song,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onOpenAddToPlaylist: () -> Unit,
    onNavigateToArtist: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AlbumArt(
            song = song,
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp)),
            shape = RoundedCornerShape(8.dp),
            sizeDp = 48.dp,
            customSizePx = 150
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextSecondary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable(enabled = song.artistBrowseId != null) {
                    song.artistBrowseId?.let { onNavigateToArtist(it) }
                }
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.1f))
                    .clickable { onOpenAddToPlaylist() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.MoreVert,
                    contentDescription = "Menu",
                    tint = TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.1f))
                    .clickable { onToggleFavorite() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isFavorite) AppIcons.FavoriteFilled else AppIcons.Favorite,
                    contentDescription = "Favorit",
                    tint = if (isFavorite) Accent else TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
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

    val thumbSize by animateDpAsState(
        targetValue = if (isDragging) 16.dp else 12.dp,
        animationSpec = spring(
            dampingRatio = 0.8f,
            stiffness = 400f
        ),
        label = "thumb_size"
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
            val density = LocalDensity.current
            val thumbSizePx = with(density) { thumbSize.toPx() }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(SurfaceHigh)
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth(activeProgress)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(TextPrimary)
            )

            val thumbOffset = ((widthPx * activeProgress) - (thumbSizePx / 2f))
                .coerceIn(0f, (widthPx - thumbSizePx).coerceAtLeast(0f))

            Box(
                modifier = Modifier
                    .offset { IntOffset(thumbOffset.toInt(), 0) }
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(TextPrimary)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        val currentMs = (activeProgress * songDurationMs).toLong().coerceAtLeast(0L)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatDurasi(currentMs),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 13.sp,
                    color = TextSecondary
                )
            )
            Text(
                text = formatDurasi(songDurationMs),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 13.sp,
                    color = TextSecondary
                )
            )
        }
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
        targetValue = if (isPressed) 0.85f else 1f,
        animationSpec = spring(
            dampingRatio = 0.8f,
            stiffness = 400f
        ),
        label = "big_play_scale"
    )

    Box(
        modifier = modifier
            .size(80.dp)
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
                modifier = Modifier.size(40.dp),
                color = TextPrimary,
                strokeWidth = 3.dp
            )
        } else {
            Icon(
                imageVector = if (isPlaying) AppIcons.Pause else AppIcons.Play,
                contentDescription = if (isPlaying) "Jeda" else "Putar",
                tint = TextPrimary,
                modifier = Modifier.size(56.dp)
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

@Composable
private fun LyricsHeader(
    song: Song,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onOpenAddToPlaylist: () -> Unit,
    onNavigateToArtist: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    TopLyricsBar(
        song = song,
        isFavorite = isFavorite,
        onToggleFavorite = onToggleFavorite,
        onOpenAddToPlaylist = onOpenAddToPlaylist,
        onNavigateToArtist = onNavigateToArtist,
        modifier = modifier
    )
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

    // ── Baris Kontrol Utama ──
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        BouncyIconButton(
            icon = AppIcons.Shuffle,
            contentDescription = "Acak",
            tint = if (isShuffle) Accent else TextSecondary.copy(alpha = 0.6f),
            iconSize = 26.dp,
            onClick = onToggleShuffle
        )

        BouncyIconButton(
            icon = AppIcons.SkipPrevious,
            contentDescription = "Sebelumnya",
            tint = TextPrimary,
            iconSize = 36.dp,
            onClick = onPrevious
        )

        BigPlayPauseButton(
            isPlaying = isPlaying,
            isBuffering = isBuffering,
            onClick = onTogglePlayPause
        )

        BouncyIconButton(
            icon = AppIcons.SkipNext,
            contentDescription = "Berikutnya",
            tint = TextPrimary,
            iconSize = 36.dp,
            onClick = onNext
        )

        Box(contentAlignment = Alignment.Center) {
            BouncyIconButton(
                icon = AppIcons.Repeat,
                contentDescription = "Ulang",
                tint = if (repeatMode != RepeatMode.OFF) Accent else TextSecondary.copy(alpha = 0.6f),
                iconSize = 26.dp,
                onClick = onChangeRepeatMode
            )
            if (repeatMode == RepeatMode.ONE) {
                Text(
                    text = "1",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Accent,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(x = 8.dp, y = 8.dp)
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    // ── Baris Bawah (Lirik, Bareng, Antrean) ──
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        if (isLyricsEnabled) {
            BouncyIconButton(
                icon = AppIcons.Mic,
                contentDescription = "Lirik",
                tint = if (showLyrics) Accent else TextSecondary.copy(alpha = 0.85f),
                iconSize = 30.dp,
                minTouchSize = 56.dp,
                onClick = onToggleLyrics
            )
        }

        // Tombol Bareng (Hilang saat auto-hide)
        Box(modifier = Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            androidx.compose.animation.AnimatedVisibility(
                visible = isProgressBarVisible,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(contentAlignment = Alignment.Center) {
                    BouncyIconButton(
                        icon = AppIcons.Group,
                        contentDescription = "Bareng",
                        tint = if (isTogetherConnected) Accent else TextSecondary.copy(alpha = 0.85f),
                        iconSize = 30.dp,
                        minTouchSize = 56.dp,
                        onClick = onOpenTogether
                    )
                    if (isTogetherConnected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 6.dp, end = 6.dp)
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(Accent)
                                .border(1.5.dp, Background, CircleShape)
                        )
                    }
                }
            }
        }

        // Tombol Antrean (Hilang saat auto-hide)
        Box(modifier = Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            androidx.compose.animation.AnimatedVisibility(
                visible = isProgressBarVisible,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                BouncyIconButton(
                    icon = AppIcons.QueueMusic,
                    contentDescription = "Antrean",
                    tint = TextSecondary.copy(alpha = 0.85f),
                    iconSize = 30.dp,
                    minTouchSize = 56.dp,
                    onClick = onOpenQueue
                )
            }
        }
    }
    Spacer(modifier = Modifier.height(4.dp))
}

private const val LYRIC_ANCHOR_FRACTION = 0.35f

@Composable
private fun LyricsArea(
    song: Song,
    lyricsState: LyricsUiState,
    currentPositionMs: Long,
    onToggleControls: () -> Unit,
    onSeekToPosition: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    LyricsContent(
        lyricsState = lyricsState,
        currentPositionMs = currentPositionMs,
        onToggleControls = onToggleControls,
        onSeekToPosition = onSeekToPosition,
        modifier = modifier
    )
}

@Composable
private fun LyricsPanel(
    song: Song,
    lyricsState: LyricsUiState,
    currentPositionMs: Long,
    onToggleControls: () -> Unit,
    onSeekToPosition: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    LyricsArea(
        song = song,
        lyricsState = lyricsState,
        currentPositionMs = currentPositionMs,
        onToggleControls = onToggleControls,
        onSeekToPosition = onSeekToPosition,
        modifier = modifier
    )
}

@Composable
private fun LyricsContent(
    lyricsState: LyricsUiState,
    currentPositionMs: Long,
    onToggleControls: () -> Unit,
    onSeekToPosition: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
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
                    Text(
                        text = "Lirik tidak tersedia",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 15.sp,
                            color = TextSecondary
                        )
                    )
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
                            text = "Lirik tidak tersinkron",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 12.sp,
                                color = TextSecondary.copy(alpha = 0.7f),
                                fontWeight = FontWeight.Medium
                            ),
                            modifier = Modifier.padding(bottom = 16.dp)
                        )

                        Text(
                            text = lyricsState.text,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 18.sp,
                                lineHeight = 26.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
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
                    val anchorOffsetPx = with(LocalDensity.current) { anchorOffsetDp.roundToPx() }
                    val bottomPaddingDp = maxHeight - anchorOffsetDp

                    LaunchedEffect(activeIndex, anchorOffsetPx) {
                        if (lines.isNotEmpty() && activeIndex in lines.indices) {
                            listState.animateScrollToItem(
                                index = activeIndex,
                                scrollOffset = -anchorOffsetPx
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
                            LyricLine(
                                line = line,
                                isActive = index == activeIndex,
                                index = index,
                                onClick = { onSeekToPosition(line.timeMs) }
                            )
                        }
                    }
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

    Text(
        text = line.text,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontFamily = FontFamily.SansSerif,
            fontSize = 42.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-1).sp,
            color = textColor,
            lineHeight = 52.sp
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(vertical = 4.dp)
    )
}