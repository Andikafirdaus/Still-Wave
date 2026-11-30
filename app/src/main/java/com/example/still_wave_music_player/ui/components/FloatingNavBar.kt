package com.example.still_wave_music_player.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.still_wave_music_player.ui.navigation.Screen
import com.example.still_wave_music_player.ui.theme.Accent
import com.example.still_wave_music_player.ui.theme.LocalAppColors
import com.example.still_wave_music_player.ui.theme.Motion
import com.example.still_wave_music_player.ui.theme.OnAccent
import com.example.still_wave_music_player.ui.theme.TextPrimary
import com.example.still_wave_music_player.ui.theme.TextSecondary
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Spring physics BitChord (damping 0.72f, stiffness 320f) */
private val BitChordSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 320f)
private const val STRETCH = 0.16f
private const val SQUASH = 0.5f

/**
 * Bar navigasi bawah melayang ala BitChord:
 * - State Expanded: 4 tab dalam 1 kapsul (ikon di atas & teks di bawah)
 * - State Collapsed: menciut jadi tombol bulat tab aktif
 * - Tanpa gradien, dengan border glowing halus saat aktif
 */
@Composable
fun FloatingNavBar(
    currentRoute: String,
    onNavigateToTab: (Screen) -> Unit,
    modifier: Modifier = Modifier,
    isCollapsed: Boolean = false,
    animatableIndex: Animatable<Float, AnimationVector1D>? = null,
    coroutineScope: CoroutineScope? = null,
    backdrop: Backdrop? = null,
    liquidGlassEnabled: Boolean = true
) {
    val capsuleTabs = listOf(
        Pair(Screen.Beranda, AppIcons.BitChordHome),
        Pair(Screen.Pustaka, AppIcons.BitChordLibrary),
        Pair(Screen.Together, AppIcons.BitChordTogether),
        Pair(Screen.Cari, AppIcons.BitChordSearch)
    )

    val selectedIndex = when (currentRoute) {
        Screen.Beranda.route -> 0
        Screen.Pustaka.route -> 1
        Screen.Together.route -> 2
        Screen.Cari.route -> 3
        else -> 0
    }

    val activeTab = capsuleTabs.getOrNull(selectedIndex) ?: capsuleTabs[0]
    val searchTab = capsuleTabs.last() // Tab Cari di sisi kanan

    // Progres 0 = expanded, 1 = collapsed.
    // Dipakai untuk "menggulung" bar utuh ke kiri sambil menciut, bukan crossfade.
    val transition = updateTransition(targetState = isCollapsed, label = "nav_bar_roll")
    val roll = transition.animateFloat(
        transitionSpec = { tween(300, easing = FastOutSlowInEasing) },
        label = "nav_bar_roll_progress"
    ) { collapsed -> if (collapsed) 1f else 0f }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(62.dp),
        contentAlignment = Alignment.Center
    ) {
        val fullBarWidth = maxWidth - 38.dp     // gutter 19.dp kiri-kanan
        val circleSize = 52.dp                  // ukuran bulatan collapsed
        val scaleXTarget = if (fullBarWidth > 0.dp) circleSize.value / fullBarWidth.value else 1f
        val scaleYTarget = 52f / 62f

        // Progress HANYA dibaca di dalam lambda graphicsLayer -> tidak ada
        // recomposition tiap frame, cuma redraw di RenderThread. Ini yang bikin
        // scroll nggak patah-patah lagi.
        val showExpanded by remember(roll) { derivedStateOf { roll.value < 0.995f } }
        val showCollapsed by remember(roll) { derivedStateOf { roll.value > 0.45f } }

        if (showExpanded) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 19.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // 1) Kaca saja — di-scale dari tepi kiri, menciut jadi bulatan.
                    FloatingGlass(
                        backdrop = backdrop,
                        enabled = liquidGlassEnabled,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val p = roll.value.coerceIn(0f, 1f)
                                transformOrigin = TransformOrigin(0f, 0.5f)
                                scaleX = 1f + (scaleXTarget - 1f) * p
                                scaleY = 1f + (scaleYTarget - 1f) * p
                            },
                        shape = RoundedCornerShape(28.dp)
                    ) {
                        // konten kaca kosong; ikon digambar di layer atas
                    }

                    // 2) Konten tab — tidak di-clip & tidak digeser.
                    // Ikon memudar di tempat (seperti BitChord), bukan terseret kapsul.
                    Box(
                        modifier = Modifier
                            .width(if (fullBarWidth > 0.dp) fullBarWidth else 0.dp)
                            .fillMaxHeight()
                    ) {
                        BitChordTabRow(
                            currentRoute = currentRoute,
                            selectedIndex = selectedIndex,
                            capsuleTabs = capsuleTabs,
                            onNavigateToTab = onNavigateToTab,
                            animatableIndex = animatableIndex,
                            coroutineScope = coroutineScope,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    alpha = ((1f - roll.value) / 0.30f).coerceIn(0f, 1f)
                                }
                        )
                    }
                }
            }
        }

        if (showCollapsed) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = ((roll.value - 0.45f) / 0.55f).coerceIn(0f, 1f)
                    }
            ) {
                CollapsedNavBar(
                    activeTab = activeTab,
                    searchTab = searchTab,
                    onNavigateToTab = onNavigateToTab,
                    backdrop = backdrop,
                    liquidGlassEnabled = liquidGlassEnabled
                )
            }
        }
    }
}

@Composable
private fun BitChordTabRow(
    currentRoute: String,
    selectedIndex: Int,
    capsuleTabs: List<Pair<Screen, ImageVector>>,
    onNavigateToTab: (Screen) -> Unit,
    animatableIndex: Animatable<Float, AnimationVector1D>?,
    coroutineScope: CoroutineScope?,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val totalWidth = maxWidth
        val tabCount = capsuleTabs.size
        val tabWidth = totalWidth / tabCount
        val pillHeight = maxHeight

        val animationScope = coroutineScope ?: rememberCoroutineScope()
        val animIndex = animatableIndex ?: remember {
            Animatable(selectedIndex.toFloat())
        }

        LaunchedEffect(selectedIndex) {
            animationScope.launch {
                animIndex.animateTo(selectedIndex.toFloat(), BitChordSpring)
            }
        }

        val currentOffsetFloat = animIndex.value
        val pillTargetFloat = selectedIndex.toFloat()
        val lag = (abs(pillTargetFloat - currentOffsetFloat)).coerceIn(0f, 1f)
        val pillOffsetX = tabWidth * currentOffsetFloat

        val isDark = LocalAppColors.current.isDark
        val pillShape = RoundedCornerShape(26.dp)

        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset(pillOffsetX.toPx().toInt(), 0) }
                .size(width = tabWidth, height = pillHeight)
                .graphicsLayer {
                    scaleX = 1f + lag * STRETCH
                    scaleY = 1f - lag * STRETCH * SQUASH
                }
                .clip(pillShape)
                .background(
                    if (isDark) Color(0xFF151518).copy(alpha = 0.94f) else Color.White.copy(alpha = 0.94f)
                )
                .border(
                    width = 1.dp,
                    color = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.12f),
                    shape = pillShape
                )
        )

        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            capsuleTabs.forEachIndexed { index, (screen, icon) ->
                val isSelected = currentRoute == screen.route
                BitChordTabItem(
                    icon = icon,
                    title = screen.title,
                    isSelected = isSelected,
                    onClick = { onNavigateToTab(screen) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun CollapsedNavBar(
    activeTab: Pair<Screen, ImageVector>,
    searchTab: Pair<Screen, ImageVector>,
    onNavigateToTab: (Screen) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    liquidGlassEnabled: Boolean = true
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 19.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Tombol Bulat Tab Aktif (di sisi kiri)
        CollapsedCircleButton(
            icon = activeTab.second,
            title = activeTab.first.title,
            isActive = true,
            onClick = { onNavigateToTab(activeTab.first) },
            backdrop = backdrop,
            liquidGlassEnabled = liquidGlassEnabled
        )

        // Tombol Bulat Tab Cari (di sisi kanan)
        CollapsedCircleButton(
            icon = searchTab.second,
            title = searchTab.first.title,
            isActive = activeTab.first == searchTab.first,
            onClick = { onNavigateToTab(searchTab.first) },
            backdrop = backdrop,
            liquidGlassEnabled = liquidGlassEnabled
        )
    }
}

@Composable
private fun CollapsedCircleButton(
    icon: ImageVector,
    title: String,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    liquidGlassEnabled: Boolean = true
) {
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.88f else 1f,
        animationSpec = spring(
            dampingRatio = Motion.Bouncy.dampingRatio,
            stiffness = Motion.Bouncy.stiffness
        ),
        label = "collapsed_circle_btn_scale"
    )

    val contentColor = glassContentColor()

    FloatingGlass(
        backdrop = backdrop,
        enabled = liquidGlassEnabled,
        modifier = modifier
            .size(52.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = CircleShape
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(
                    width = 1.dp,
                    color = if (isActive) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.12f),
                    shape = CircleShape
                )
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            isPressed = true
                            tryAwaitRelease()
                            isPressed = false
                        },
                        onTap = { onClick() }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (isActive) contentColor else contentColor.copy(alpha = 0.70f),
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
private fun BitChordTabItem(
    icon: ImageVector,
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isPressed by remember { mutableStateOf(false) }

    val iconScale by animateFloatAsState(
        targetValue = if (isPressed) 0.88f else if (isSelected) 1.05f else 1f,
        animationSpec = spring(
            dampingRatio = Motion.Bouncy.dampingRatio,
            stiffness = Motion.Bouncy.stiffness
        ),
        label = "tab_icon_scale"
    )

    // Warna ikon adaptif terhadap tema kaca: putih di dark, hitam di light.
    val baseColor = glassContentColor()
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) baseColor else baseColor.copy(alpha = 0.65f),
        animationSpec = tween(150),
        label = "tab_content_color"
    )

    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(26.dp))
            .semantics {
                role = Role.Tab
                selected = isSelected
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        tryAwaitRelease()
                        isPressed = false
                    },
                    onTap = { onClick() }
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = contentColor,
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                }
        )

        Spacer(modifier = Modifier.height(2.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                letterSpacing = 0.3.sp
            ),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
