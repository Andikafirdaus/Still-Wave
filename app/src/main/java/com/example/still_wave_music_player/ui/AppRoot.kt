package com.example.still_wave_music_player.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.still_wave_music_player.data.local.getSongKey
import com.example.still_wave_music_player.data.model.Song
import com.example.still_wave_music_player.ui.components.AddToPlaylistSheet
import com.example.still_wave_music_player.ui.components.FloatingNavBar
import com.example.still_wave_music_player.ui.components.MiniPlayer
import com.example.still_wave_music_player.ui.components.SongOptionsSheet
import com.example.still_wave_music_player.ui.navigation.Screen
import com.example.still_wave_music_player.ui.screens.AlbumScreen
import com.example.still_wave_music_player.ui.screens.ArtistReleasesScreen
import com.example.still_wave_music_player.ui.screens.ArtistScreen
import com.example.still_wave_music_player.ui.screens.ArtistSongsScreen
import com.example.still_wave_music_player.ui.screens.FavoritesListScreen
import com.example.still_wave_music_player.ui.screens.HistoryListScreen
import com.example.still_wave_music_player.ui.screens.HomeScreen
import com.example.still_wave_music_player.ui.screens.CreditScreen
import com.example.still_wave_music_player.ui.screens.LibraryScreen
import com.example.still_wave_music_player.ui.screens.LocalDeviceSongsScreen
import com.example.still_wave_music_player.ui.screens.MoodScreen
import com.example.still_wave_music_player.ui.screens.OnlinePlaylistScreen
import com.example.still_wave_music_player.ui.screens.PlayerScreen
import com.example.still_wave_music_player.ui.screens.PlaylistScreen
import com.example.still_wave_music_player.ui.screens.PlaylistsListScreen
import com.example.still_wave_music_player.ui.screens.SearchScreen
import com.example.still_wave_music_player.ui.screens.SettingsScreen
import com.example.still_wave_music_player.ui.screens.TogetherScreen
import com.example.still_wave_music_player.ui.theme.Accent
import com.example.still_wave_music_player.ui.theme.Background
import com.example.still_wave_music_player.ui.theme.Motion
import com.example.still_wave_music_player.ui.theme.Surface
import com.example.still_wave_music_player.ui.theme.SurfaceHigh
import com.example.still_wave_music_player.ui.theme.TextPrimary
import com.example.still_wave_music_player.ui.theme.TextSecondary
import com.example.still_wave_music_player.ui.theme.OnAccent
import com.example.still_wave_music_player.utils.formatDurasi
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.example.still_wave_music_player.utils.UpdateHelper
import com.example.still_wave_music_player.viewmodels.LibraryViewModel
import com.example.still_wave_music_player.viewmodels.PlayerViewModel
import com.example.still_wave_music_player.viewmodels.PlaylistViewModel
import com.example.still_wave_music_player.viewmodels.QueueSource
import kotlin.math.roundToInt
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(
    playerViewModel: PlayerViewModel = viewModel(),
    libraryViewModel: LibraryViewModel = viewModel(),
    playlistViewModel: PlaylistViewModel = viewModel()
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: Screen.Beranda.route

    val isMainTab = currentRoute in listOf(
        Screen.Beranda.route,
        Screen.Pustaka.route,
        Screen.Together.route,
        Screen.Cari.route
    )

    val playerState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val lyricsState by playerViewModel.lyricsState.collectAsStateWithLifecycle()
    val sleepTimerState by playerViewModel.sleepTimerState.collectAsStateWithLifecycle()
    val isAutoRadioEnabled by playerViewModel.isAutoRadioEnabled.collectAsStateWithLifecycle()
    val crossfadeSeconds by playerViewModel.crossfadeSeconds.collectAsStateWithLifecycle()
    val autoMixEnabled by playerViewModel.autoMixEnabled.collectAsStateWithLifecycle()
    val autoMixMode by playerViewModel.autoMixMode.collectAsStateWithLifecycle()
    val isLyricsEnabled by playerViewModel.isLyricsEnabled.collectAsStateWithLifecycle()
    val animationsEnabled by playerViewModel.animationsEnabled.collectAsStateWithLifecycle()
    val liquidGlassEnabled by playerViewModel.liquidGlassEnabled.collectAsStateWithLifecycle()
    val equalizerPreset by playerViewModel.equalizerPreset.collectAsStateWithLifecycle()
    val libraryState by libraryViewModel.uiState.collectAsStateWithLifecycle()

    // Fungsi helper: apakah animasi harus aktif?
    val shouldAnimate = animationsEnabled

    val isFavorite by playerViewModel.isFavorite(
        playerState.currentSong ?: Song(id = "", title = "", artist = "")
    ).collectAsStateWithLifecycle(initialValue = false)

    val rawRecentHistory by playerViewModel.historyRepository.getRecent(50)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val recentlyPlayed = remember(rawRecentHistory) {
        rawRecentHistory.distinctBy { it.getSongKey() }.take(10)
    }

    // Pemutar: isPlayerExpanded = tujuan (penuh/mini); expansion = posisi visual 0f (mini) .. 1f (penuh)
    var isPlayerExpanded by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val expansion = remember { Animatable(if (isPlayerExpanded) 1f else 0f) }
    var rootHeightPx by remember { mutableIntStateOf(0) }

    // State untuk Bottom Sheets
    var songForOptions by remember { mutableStateOf<Song?>(null) }
    var isFromPlayerOptions by remember { mutableStateOf(false) }
    var songForAddToPlaylist by remember { mutableStateOf<Song?>(null) }
    var showTimerSheet by remember { mutableStateOf(false) }

    var pendingMood by remember { mutableStateOf<String?>(null) }

    var hasRequestedNotificationPermission by rememberSaveable { mutableStateOf(false) }

    var showUpdateSuccessDialog by remember { mutableStateOf(false) }
    var updateSuccessVersion by remember { mutableStateOf("") }
    var updateSuccessNotes by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val updateResult = UpdateHelper.checkUpdateSuccess(context)
        if (updateResult != null) {
            updateSuccessVersion = updateResult.first
            updateSuccessNotes = updateResult.second.ifBlank { "Perbaikan dan peningkatan." }
            showUpdateSuccessDialog = true
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    val requestNotificationPermissionIfNeeded: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasRequestedNotificationPermission) {
            hasRequestedNotificationPermission = true
            val isGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!isGranted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val handlePlaySong: (Song, List<Song>) -> Unit = { song, list ->
        requestNotificationPermissionIfNeeded()
        playerViewModel.putar(song, list)
    }

    val openSettings: () -> Unit = {
        if (currentRoute != Screen.Pengaturan.route) {
            navController.navigate(Screen.Pengaturan.route) {
                launchSingleTop = true
            }
        }
    }

    // Rekaman halaman untuk liquid glass (lihat FloatingGlass.drawBackdrop).
    // onDraw harus opaque: drawRect(background) dulu, baru drawContent(), supaya
    // area yang tidak dilukis screen tetap punya warna dasar — kalau tidak,
    // teks di belakang kaca tembus tajam sementara artwork-nya blur.
    // Catatan: Background adalah @Composable getter, jadi harus di-capture di sini.
    val backdropBaseColor = Background
    val paintBackdrop: ContentDrawScope.() -> Unit = remember(backdropBaseColor) {
        {
            drawRect(backdropBaseColor)
            drawContent()
        }
    }
    val appBackdrop = rememberLayerBackdrop(onDraw = paintBackdrop)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
            .onSizeChanged { rootHeightPx = it.height }
    ) {
        var isNavBarCollapsed by rememberSaveable { mutableStateOf(false) }

        // NestedScrollConnection ala BitChord untuk collapse/expand saat scroll
        val navBarScrollConnection = remember {
            object : NestedScrollConnection {
                private var accumulated = 0f
                // Gunakan 40f agar responsif saat scroll dan tidak flicker
                private val threshold = 40f

                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    val delta = available.y
                    if ((accumulated > 0 && delta < 0) || (accumulated < 0 && delta > 0)) {
                        accumulated = 0f
                    }
                    accumulated += delta
                    if (accumulated <= -threshold && !isNavBarCollapsed) {
                        isNavBarCollapsed = true
                        accumulated = 0f
                    } else if (accumulated >= threshold && isNavBarCollapsed) {
                        isNavBarCollapsed = false
                        accumulated = 0f
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource
                ): Offset {
                    // Sengaja TIDAK dihitung lagi: onPreScroll sudah menangkap delta
                    // yang sama, kalau dijumlah dobel threshold 40px jadi 20px dan
                    // collapse/expand ketarik bolak-balik -> scroll terasa patah.
                    return Offset.Zero
                }
            }
        }

        // Saat rute berubah, reset status navbar kembali expanded
        LaunchedEffect(currentRoute) {
            isNavBarCollapsed = false
        }

        NavHost(
            navController = navController,
            startDestination = Screen.Beranda.route,
            enterTransition = { fadeIn(animationSpec = tween(180)) + scaleIn(initialScale = 0.98f, animationSpec = tween(180)) },
            exitTransition = { fadeOut(animationSpec = tween(180)) },
            popEnterTransition = { fadeIn(animationSpec = tween(180)) + scaleIn(initialScale = 0.98f, animationSpec = tween(180)) },
            popExitTransition = { fadeOut(animationSpec = tween(180)) },
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(appBackdrop)
                .nestedScroll(navBarScrollConnection)
        ) {
            composable(Screen.Beranda.route) {
                HomeScreen(
                    recentlyPlayed = recentlyPlayed,
                    onPlaySong = handlePlaySong,
                    onOpenAddToPlaylist = {
                        isFromPlayerOptions = false
                        songForOptions = it
                    },
                    onSelectMood = { mood ->
                        pendingMood = mood
                        navController.navigate(Screen.Cari.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenSettings = openSettings,
                    onNavigateToPlaylist = { browseId ->
                        navController.navigate(Screen.OnlinePlaylist.createRoute(browseId))
                    }
                )
            }

            composable(Screen.Pustaka.route) {
                LibraryScreen(
                    libraryState = libraryState,
                    playerViewModel = playerViewModel,
                    playlistViewModel = playlistViewModel,
                    onNavigateToMenu = { route ->
                        navController.navigate(route)
                    },
                    onOpenSettings = openSettings
                )
            }

            composable(Screen.LaguDiHP.route) {
                LocalDeviceSongsScreen(
                    libraryState = libraryState,
                    requiredPermission = libraryViewModel.getRequiredPermission(),
                    onPermissionGranted = libraryViewModel::muat,
                    onPlaySong = handlePlaySong,
                    onOpenAddToPlaylist = {
                        isFromPlayerOptions = false
                        songForOptions = it
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Screen.DaftarPutarList.route) {
                PlaylistsListScreen(
                    playlistViewModel = playlistViewModel,
                    onNavigateToPlaylist = { playlistId ->
                        navController.navigate(Screen.DaftarPutar.createRoute(playlistId))
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Screen.LaguDisukai.route) {
                FavoritesListScreen(
                    playerViewModel = playerViewModel,
                    onPlaySong = handlePlaySong,
                    onOpenAddToPlaylist = {
                        isFromPlayerOptions = false
                        songForOptions = it
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Screen.RiwayatPutar.route) {
                HistoryListScreen(
                    playerViewModel = playerViewModel,
                    onPlaySong = handlePlaySong,
                    onOpenAddToPlaylist = {
                        isFromPlayerOptions = false
                        songForOptions = it
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Screen.Together.route) {
                TogetherScreen()
            }

            composable(Screen.Cari.route) {
                SearchScreen(
                    initialMood = pendingMood,
                    onMoodConsumed = { pendingMood = null },
                    onPlaySong = handlePlaySong,
                    onNavigateToArtist = { browseId ->
                        navController.navigate(Screen.Artis.createRoute(browseId))
                    },
                    onNavigateToAlbum = { browseId ->
                        navController.navigate(Screen.Album.createRoute(browseId))
                    },
                    onOpenAddToPlaylist = {
                        isFromPlayerOptions = false
                        songForOptions = it
                    },
                    onMoodSelected = { moodName ->
                        navController.navigate(Screen.Mood.createRoute(moodName))
                    }
                )
            }

            composable(Screen.Mood.route) { backStackEntry ->
                val moodName = backStackEntry.arguments?.getString("moodName") ?: return@composable
                MoodScreen(
                    moodName = moodName,
                    onBack = { navController.popBackStack() },
                    onNavigateToPlaylist = { browseId ->
                        navController.navigate(Screen.OnlinePlaylist.createRoute(browseId))
                    }
                )
            }

            composable(Screen.OnlinePlaylist.route) { backStackEntry ->
                val browseId = backStackEntry.arguments?.getString("browseId") ?: return@composable
                OnlinePlaylistScreen(
                    browseId = browseId,
                    onBack = { navController.popBackStack() },
                    onPlaySongs = { songs, index ->
                        if (songs.isNotEmpty()) {
                            requestNotificationPermissionIfNeeded()
                            val targetSong = songs[index.coerceIn(0, songs.lastIndex)]
                            playerViewModel.putar(targetSong, songs, QueueSource.LIST)
                        }
                    },
                    onOpenAddToPlaylist = { song ->
                        isFromPlayerOptions = false
                        songForOptions = song
                    }
                )
            }

            composable(Screen.Pengaturan.route) {
                SettingsScreen(
                    isAutoRadioEnabled = isAutoRadioEnabled,
                    onAutoRadioChanged = playerViewModel::setAutoRadioEnabled,
                    // crossfadeSeconds tetap dikoleksi di atas untuk kompatibilitas,
                    // tetapi pengaturannya sudah tidak ditampilkan atau dipakai lagi.
                    autoMixEnabled = autoMixEnabled,
                    onAutoMixChanged = playerViewModel::setAutoMixEnabled,
                    autoMixMode = autoMixMode,
                    onAutoMixModeChanged = playerViewModel::setAutoMixMode,
                    isLyricsEnabled = isLyricsEnabled,
                    onLyricsEnabledChanged = playerViewModel::setLyricsEnabled,
                    animationsEnabled = animationsEnabled,
                    onAnimationsEnabledChanged = playerViewModel::setAnimationsEnabled,
                    sleepTimerState = sleepTimerState,
                    onOpenTimer = { showTimerSheet = true },
                    playerViewModel = playerViewModel,
                    onBack = { navController.popBackStack() },
                    onOpenCredit = { navController.navigate(Screen.Credit.route) }
                )
            }

            composable(Screen.Credit.route) {
                CreditScreen(
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Screen.Artis.route) { backStackEntry ->
                val browseId = backStackEntry.arguments?.getString("browseId") ?: return@composable
                ArtistScreen(
                    browseId = browseId,
                    onBack = { navController.popBackStack() },
                    onPlaySong = { song, list ->
                        requestNotificationPermissionIfNeeded()
                        playerViewModel.putar(song, list, QueueSource.LIST)
                    },
                    onPlayRadio = { song ->
                        requestNotificationPermissionIfNeeded()
                        playerViewModel.putar(song, listOf(song), QueueSource.RADIO)
                    },
                    onNavigateToAlbum = { albumBrowseId ->
                        navController.navigate(Screen.Album.createRoute(albumBrowseId))
                    },
                    onNavigateToArtistSongs = { artistBrowseId, artistName ->
                        val encodedName = Uri.encode(artistName)
                        navController.navigate("artist/$artistBrowseId/songs?artistName=$encodedName")
                    },
                    onNavigateToArtistReleases = { artistBrowseId, artistName, isSingle ->
                        val encodedName = Uri.encode(artistName)
                        navController.navigate("artist/$artistBrowseId/releases?artistName=$encodedName&isSingle=$isSingle")
                    },
                    onOpenAddToPlaylist = {
                        isFromPlayerOptions = false
                        songForOptions = it
                    },
                    onNavigateToArtist = { artistBrowseId ->
                        navController.navigate(Screen.Artis.createRoute(artistBrowseId))
                    }
                )
            }

            // ── RUTE BARU: Semua Rilisan Artis (Album / Single & EP) ──
            composable(
                route = "artist/{browseId}/releases?artistName={artistName}&isSingle={isSingle}",
                arguments = listOf(
                    navArgument("browseId") { type = NavType.StringType },
                    navArgument("artistName") { type = NavType.StringType; defaultValue = "" },
                    navArgument("isSingle") { type = NavType.BoolType; defaultValue = false }
                )
            ) { backStackEntry ->
                val browseId = backStackEntry.arguments?.getString("browseId") ?: return@composable
                val artistName = backStackEntry.arguments?.getString("artistName") ?: ""
                val isSingle = backStackEntry.arguments?.getBoolean("isSingle") ?: false

                ArtistReleasesScreen(
                    artistBrowseId = browseId,
                    artistName = artistName,
                    isSingle = isSingle,
                    onBack = { navController.popBackStack() },
                    onNavigateToAlbum = { albumBrowseId ->
                        navController.navigate(Screen.Album.createRoute(albumBrowseId))
                    }
                )
            }

            // ── RUTE BARU: Semua Lagu Artis ──
            composable(
                route = "artist/{browseId}/songs?artistName={artistName}",
                arguments = listOf(
                    navArgument("browseId") { type = NavType.StringType },
                    navArgument("artistName") { type = NavType.StringType; defaultValue = "" }
                )
            ) { backStackEntry ->
                val browseId = backStackEntry.arguments?.getString("browseId") ?: return@composable
                val artistName = backStackEntry.arguments?.getString("artistName") ?: ""

                ArtistSongsScreen(
                    browseId = browseId,
                    artistName = artistName,
                    onBack = { navController.popBackStack() },
                    onPlaySong = { song, list ->
                        requestNotificationPermissionIfNeeded()
                        playerViewModel.putar(song, list, QueueSource.LIST)
                    },
                    onOpenAddToPlaylist = {
                        isFromPlayerOptions = false
                        songForOptions = it
                    }
                )
            }

            composable(Screen.Album.route) { backStackEntry ->
                val browseId = backStackEntry.arguments?.getString("browseId") ?: return@composable
                AlbumScreen(
                    browseId = browseId,
                    onBack = { navController.popBackStack() },
                    onPlaySongs = { songs, index ->
                        if (songs.isNotEmpty()) {
                            requestNotificationPermissionIfNeeded()
                            val targetSong = songs[index.coerceIn(0, songs.lastIndex)]
                            playerViewModel.putar(targetSong, songs, QueueSource.LIST)
                        }
                    },
                    onNavigateToArtist = { artistBrowseId ->
                        navController.navigate(Screen.Artis.createRoute(artistBrowseId))
                    },
                    onOpenAddToPlaylist = {
                        isFromPlayerOptions = false
                        songForOptions = it
                    }
                )
            }

            composable(Screen.DaftarPutar.route) { backStackEntry ->
                val idStr = backStackEntry.arguments?.getString("id")
                val playlistId = idStr?.toLongOrNull() ?: return@composable
                PlaylistScreen(
                    playlistId = playlistId,
                    playlistViewModel = playlistViewModel,
                    onBack = { navController.popBackStack() },
                    onPlaySong = { song, list ->
                        requestNotificationPermissionIfNeeded()
                        playerViewModel.putar(song, list, QueueSource.LIST)
                    },
                    onOpenAddToPlaylist = {
                        isFromPlayerOptions = false
                        songForOptions = it
                    }
                )
            }
        }

        // ── Geometri: jarak turun kartu pemutar sampai sejajar dengan mini player ──
        val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
        val miniHeightPx = with(density) { 56.dp.toPx() }
        val collapsedBottomPx = with(density) { (if (isMainTab) 84.dp else 12.dp).toPx() }
        val travelPx = (rootHeightPx - navBarBottomPx - collapsedBottomPx - miniHeightPx).coerceAtLeast(1f)

        // ── Spesifikasi animasi bersama (mati total jika animasi dimatikan di Pengaturan) ──
        val offsetSpec: FiniteAnimationSpec<IntOffset> = if (shouldAnimate) {
            spring(dampingRatio = Motion.Gentle.dampingRatio, stiffness = Motion.Gentle.stiffness)
        } else {
            snap()
        }
        val floatSpec: FiniteAnimationSpec<Float> = if (shouldAnimate) {
            spring(dampingRatio = Motion.Gentle.dampingRatio, stiffness = Motion.Gentle.stiffness)
        } else {
            snap()
        }
        val slideUpEnter = slideInVertically(animationSpec = offsetSpec, initialOffsetY = { it }) +
                fadeIn(animationSpec = floatSpec)
        val slideDownExit = slideOutVertically(animationSpec = offsetSpec, targetOffsetY = { it }) +
                fadeOut(animationSpec = floatSpec)

        // ── Kendali ekspansi pemutar ──
        val animateExpansionTo: (Boolean, Float) -> Unit = { expand, velocity ->
            isPlayerExpanded = expand
            scope.launch {
                val target = if (expand) 1f else 0f
                if (shouldAnimate) {
                    expansion.animateTo(
                        targetValue = target,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        ),
                        initialVelocity = velocity
                    )
                } else {
                    expansion.snapTo(target)
                }
            }
        }
        val dragExpansionTo: (Float) -> Unit = { value ->
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                expansion.snapTo(value.coerceIn(0f, 1f))
            }
        }
        // Lepas jari: fling ke bawah/atas menentukan arah; selain itu ambang 35% jarak turun
        val settleExpansion: (Float) -> Unit = { velocityY ->
            val expand = when {
                velocityY > 1500f -> false
                velocityY < -1500f -> true
                else -> expansion.value > 0.65f
            }
            animateExpansionTo(expand, -velocityY / travelPx)
        }

        // Gulir bersarang: daftar lirik yang sudah di posisi atas meneruskan geser ke bawah ke kartu
        val playerNestedScroll = remember(travelPx, shouldAnimate) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (source == NestedScrollSource.UserInput && available.y < 0f && expansion.value < 1f) {
                        val before = expansion.value
                        val after = (before - available.y / travelPx).coerceIn(0f, 1f)
                        dragExpansionTo(after)
                        return Offset(0f, -(after - before) * travelPx)
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource
                ): Offset {
                    if (source == NestedScrollSource.UserInput && available.y > 0f) {
                        val before = expansion.value
                        val after = (before - available.y / travelPx).coerceIn(0f, 1f)
                        dragExpansionTo(after)
                        return Offset(0f, (before - after) * travelPx)
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (expansion.value > 0.001f && expansion.value < 0.999f) {
                        settleExpansion(available.y)
                        return available
                    }
                    return Velocity.Zero
                }

                override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                    if (expansion.value > 0.001f && expansion.value < 0.999f) {
                        settleExpansion(available.y)
                        return available
                    }
                    return Velocity.Zero
                }
            }
        }

        // Tanpa lagu: pemutar tidak boleh terbuka
        val hasSong = playerState.currentSong != null
        LaunchedEffect(hasSong) {
            if (!hasSong) {
                isPlayerExpanded = false
                expansion.snapTo(0f)
            }
        }

        // Hanya berubah saat nilainya membalik, sehingga tidak merekomposisi tiap frame
        val showPlayerLayer by remember {
            derivedStateOf { isPlayerExpanded || expansion.value > 0.001f }
        }
        val playerCoversNavBar by remember {
            derivedStateOf { expansion.value > 0.5f }
        }

        // Navbar tampil hanya di tab utama dan saat pemutar penuh tidak menutupinya
        val isNavBarVisible = isMainTab && !playerCoversNavBar

        // MiniPlayer naik-turun halus mengikuti navbar (turun ke bawah saat collapsed)
        val miniPlayerBottomPadding by animateDpAsState(
            targetValue = when {
                !isNavBarVisible -> 12.dp
                isNavBarCollapsed -> 12.dp
                else -> 84.dp
            },
            animationSpec = if (shouldAnimate) {
                spring(dampingRatio = Motion.Gentle.dampingRatio, stiffness = Motion.Gentle.stiffness)
            } else {
                snap()
            },
            label = "mini_player_bottom_padding"
        )

        // Padding samping MiniPlayer saat collapsed agar berada di antara tombol Beranda (kiri) dan Cari (kanan)
        val miniPlayerHorizontalPadding by animateDpAsState(
            targetValue = if (isNavBarVisible && isNavBarCollapsed) 76.dp else 0.dp,
            animationSpec = if (shouldAnimate) {
                spring(dampingRatio = Motion.Gentle.dampingRatio, stiffness = Motion.Gentle.stiffness)
            } else {
                snap()
            },
            label = "mini_player_horizontal_padding"
        )

        MiniPlayer(
            backdrop = appBackdrop,
            song = playerState.currentSong,
            isPlaying = playerState.isPlaying,
            progress = playerState.progress,
            isBuffering = playerState.isBuffering,
            onOpenPlayer = { animateExpansionTo(true, 0f) },
            onSwipeUp = { animateExpansionTo(true, 0f) },
            onTogglePlayPause = {
                requestNotificationPermissionIfNeeded()
                playerViewModel.togglePlayPause()
            },
            onPrevious = {
                requestNotificationPermissionIfNeeded()
                playerViewModel.sebelumnya()
            },
            onNext = {
                requestNotificationPermissionIfNeeded()
                playerViewModel.berikutnya()
            },
            showSkipControls = !isNavBarCollapsed,
            liquidGlassEnabled = liquidGlassEnabled,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = miniPlayerBottomPadding)
                .padding(horizontal = miniPlayerHorizontalPadding)
                .graphicsLayer { alpha = (1f - expansion.value / 0.35f).coerceIn(0f, 1f) }
        )

        // Navbar: posisi (align) HARUS dipasang pada AnimatedVisibility itu sendiri,
        // bukan pada isinya, supaya tidak nyasar ke pojok kiri atas.
        AnimatedVisibility(
            visible = isNavBarVisible,
            enter = slideUpEnter,
            exit = slideDownExit,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            FloatingNavBar(
                currentRoute = currentRoute,
                isCollapsed = isNavBarCollapsed,
                backdrop = appBackdrop,
                liquidGlassEnabled = liquidGlassEnabled,
                onNavigateToTab = { screen ->
                    if (isNavBarCollapsed) {
                        // Jika dalam keadaan collapsed diklik, expand kembali
                        isNavBarCollapsed = false
                    }
                    if (currentRoute != screen.route) {
                        navController.navigate(screen.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                }
            )
        }

        // Kartu pemutar penuh: mengikuti jari, turun ke posisi mini player, naik lagi saat diketuk.
        // Pointer/nestedScroll dipasang SEBELUM graphicsLayer supaya koordinatnya tidak ikut bergeser.
        if (showPlayerLayer && hasSong) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(playerNestedScroll)
                    .pointerInput(travelPx, shouldAnimate) {
                        val tracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = { tracker.resetTracking() },
                            onVerticalDrag = { change, dragAmount ->
                                tracker.addPosition(change.uptimeMillis, change.position)
                                change.consume()
                                dragExpansionTo(expansion.value - dragAmount / travelPx)
                            },
                            onDragEnd = { settleExpansion(tracker.calculateVelocity().y) },
                            onDragCancel = { settleExpansion(0f) }
                        )
                    }
                    .graphicsLayer {
                        val e = expansion.value
                        translationY = (1f - e) * travelPx
                        val cornerPx = (1f - e) * 28.dp.toPx()
                        shape = RoundedCornerShape(
                            topStart = cornerPx,
                            topEnd = cornerPx,
                            bottomEnd = 0f,
                            bottomStart = 0f
                        )
                        clip = true
                    }
            ) {
                PlayerScreenContents(
                    playerState = playerState,
                    lyricsState = lyricsState,
                    isLyricsEnabled = isLyricsEnabled,
                    isFavorite = isFavorite,
                    animationsEnabled = animationsEnabled,
                    expansion = { expansion.value },
                    requestNotificationPermissionIfNeeded = requestNotificationPermissionIfNeeded,
                    playerViewModel = playerViewModel,
                    onPlayerClose = { animateExpansionTo(false, 0f) },
                    onOpenAddToPlaylist = {
                        isFromPlayerOptions = true
                        songForOptions = playerState.currentSong
                    },
                    onNavigateToArtist = { browseId ->
                        animateExpansionTo(false, 0f)
                        navController.navigate(Screen.Artis.createRoute(browseId))
                    },
                    onNavigateToAlbum = { browseId ->
                        animateExpansionTo(false, 0f)
                        navController.navigate(Screen.Album.createRoute(browseId))
                    }
                )
            }
        }


        songForOptions?.let { targetSong ->
            SongOptionsSheet(
                song = targetSong,
                playerViewModel = playerViewModel,
                onDismissRequest = { songForOptions = null },
                onAddToPlaylistClick = { song ->
                    songForOptions = null
                    songForAddToPlaylist = song
                },
                onNavigateToArtist = { browseId ->
                    songForOptions = null
                    navController.navigate(Screen.Artis.createRoute(browseId))
                },
                onNavigateToAlbum = { browseId ->
                    songForOptions = null
                    navController.navigate(Screen.Album.createRoute(browseId))
                },
                onOpenTimer = {
                    showTimerSheet = true
                },
                fromPlayer = isFromPlayerOptions
            )
        }

        songForAddToPlaylist?.let { targetSong ->
            AddToPlaylistSheet(
                song = targetSong,
                playlistViewModel = playlistViewModel,
                onDismissRequest = { songForAddToPlaylist = null }
            )
        }

        if (showTimerSheet) {
            ModalBottomSheet(
                onDismissRequest = { showTimerSheet = false },
                sheetState = rememberModalBottomSheetState(),
                containerColor = Surface,
                contentColor = TextPrimary
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 16.dp)
                ) {
                    Text(
                        text = "Timer Tidur",
                        style = androidx.compose.material3.MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    )
                    Spacer(modifier = Modifier.height(16.dp))

                    if (sleepTimerState.isActive) {
                        Text(
                            text = if (sleepTimerState.isUntilEndOfSong) "Berhenti setelah lagu ini selesai"
                            else "Sisa waktu: ${formatDurasi(sleepTimerState.remainingMs)}",
                            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium.copy(
                                color = Accent,
                                fontSize = 16.sp
                            )
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = {
                                playerViewModel.cancelSleepTimer()
                                showTimerSheet = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = SurfaceHigh)
                        ) {
                            Text("Matikan timer", color = TextPrimary)
                        }
                    } else {
                        val options = listOf(15, 30, 45, 60, 120)
                        options.forEach { mins ->
                            Text(
                                text = if (mins >= 60) "${mins / 60} jam" else "$mins menit",
                                style = androidx.compose.material3.MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, color = TextPrimary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        playerViewModel.setSleepTimer(mins)
                                        showTimerSheet = false
                                    }
                                    .padding(vertical = 14.dp)
                            )
                        }
                        Text(
                            text = "Sampai lagu ini selesai",
                            style = androidx.compose.material3.MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, color = TextPrimary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    playerViewModel.setSleepTimerUntilEnd()
                                    showTimerSheet = false
                                }
                                .padding(vertical = 14.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(32.dp))
                }
            }
        }

        if (showUpdateSuccessDialog) {
            AlertDialog(
                onDismissRequest = {
                    showUpdateSuccessDialog = false
                    UpdateHelper.clearPendingUpdate(context)
                },
                containerColor = Surface,
                title = {
                    Text(
                        text = "Pembaruan berhasil",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                    )
                },
                text = {
                    Column {
                        Text(
                            text = "Still Wave kini versi $updateSuccessVersion",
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
                                text = updateSuccessNotes,
                                style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary)
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showUpdateSuccessDialog = false
                            UpdateHelper.clearPendingUpdate(context)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Accent)
                    ) {
                        Text("Tutup", color = OnAccent)
                    }
                }
            )
        }
    }
}

@Composable
fun PlayerScreenContents(
    playerState: com.example.still_wave_music_player.viewmodels.PlayerUiState,
    lyricsState: com.example.still_wave_music_player.data.model.LyricsUiState,
    isLyricsEnabled: Boolean,
    isFavorite: Boolean,
    animationsEnabled: Boolean,
    expansion: () -> Float = { 1f },
    requestNotificationPermissionIfNeeded: () -> Unit,
    playerViewModel: PlayerViewModel,
    onPlayerClose: () -> Unit,
    onOpenAddToPlaylist: () -> Unit,
    onNavigateToArtist: (String) -> Unit,
    onNavigateToAlbum: (String) -> Unit
) {
    val song = playerState.currentSong
    if (song != null) {
        PlayerScreen(
            song = song,
            isPlaying = playerState.isPlaying,
            progress = playerState.progress,
            currentPositionMs = playerState.currentPositionMs,
            lyricsState = lyricsState,
            isBuffering = playerState.isBuffering,
            isLyricsEnabled = isLyricsEnabled,
            isShuffle = playerState.isShuffle,
            repeatMode = playerState.repeatMode,
            isFavorite = isFavorite,
            queue = playerState.queue,
            isRadioQueue = playerState.isRadioQueue,
            animationsEnabled = animationsEnabled,
            expansion = expansion,
            onClose = onPlayerClose,
            onTogglePlayPause = {
                requestNotificationPermissionIfNeeded()
                playerViewModel.togglePlayPause()
            },
            onNext = playerViewModel::berikutnya,
            onPrevious = playerViewModel::sebelumnya,
            onSeek = playerViewModel::geserProgres,
            onSeekToPosition = playerViewModel::seekToPosition,
            onToggleShuffle = playerViewModel::toggleAcak,
            onChangeRepeatMode = playerViewModel::gantiModeUlang,
            onToggleFavorite = { playerViewModel.toggleFavorite(song) },
            onJumpToQueue = playerViewModel::lompatKeAntrean,
            onRemoveFromQueue = playerViewModel::hapusDariAntrean,
            onClearQueue = playerViewModel::bersihkanAntrean,
            onOpenAddToPlaylist = onOpenAddToPlaylist,
            onNavigateToArtist = onNavigateToArtist,
            onNavigateToAlbum = onNavigateToAlbum
        )
    }
}