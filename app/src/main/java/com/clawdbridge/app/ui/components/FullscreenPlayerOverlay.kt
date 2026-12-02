package com.clawdbridge.app.ui.components

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.clawdbridge.app.lyrics.LyricsCandidate
import com.clawdbridge.app.media.MotionArtworkResolver
import com.clawdbridge.app.model.NowPlayingData
import com.clawdbridge.app.state.BackgroundStyle
import com.clawdbridge.app.state.BackgroundVibrancy
import com.clawdbridge.app.state.MediaBridgeStateHolder
import com.clawdbridge.app.state.PlayerAccentSource
import com.clawdbridge.app.state.PlayerBackgroundMode
import com.clawdbridge.app.state.PlayerCoverStyle
import com.clawdbridge.app.state.PlayerLyricsUiState
import com.clawdbridge.app.state.PlayerStyleConfig
import com.clawdbridge.app.state.PlayerTitleAlignment
import com.clawdbridge.app.ui.theme.BackdropTextZoneMode
import com.clawdbridge.app.ui.theme.BlurredCoverBackdrop
import com.clawdbridge.app.ui.theme.ContrastGuard
import com.clawdbridge.app.ui.theme.JetBrainsMonoFontFamily
import com.clawdbridge.app.ui.theme.LivingPaletteState
import com.clawdbridge.app.ui.theme.MintCta
import com.clawdbridge.app.ui.theme.NestedSurface
import com.clawdbridge.app.ui.theme.PlayerZoneContrastTheme
import com.clawdbridge.app.ui.theme.SpecularStroke
import com.clawdbridge.app.ui.theme.TextMuted
import com.clawdbridge.app.ui.theme.TextPrimary
import com.clawdbridge.app.ui.theme.TextSecondary
import com.clawdbridge.app.ui.theme.computeAdaptiveBackdropScrimAlpha
import com.clawdbridge.app.ui.theme.computeBlurBackdropScrimStops
import com.clawdbridge.app.ui.theme.rememberAnimatedPlayerZoneContrastTheme
import com.clawdbridge.app.ui.theme.withTabularNumbers
import com.clawdbridge.app.util.AppMetadataResolver
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullscreenPlayerOverlay(
    isOpen: Boolean,
    context: Context,
    track: NowPlayingData,
    artworkBitmap: Bitmap?,
    livingPalette: LivingPaletteState,
    styleConfig: PlayerStyleConfig,
    backgroundStyle: BackgroundStyle = BackgroundStyle.APPLE_MUSIC,
    dynamicBackgroundEnabled: Boolean = true,
    backgroundVibrancy: BackgroundVibrancy = BackgroundVibrancy.BALANCE,
    backgroundVibrancyFloat: Float = backgroundVibrancy.toFloatValue(),
    lyricsState: PlayerLyricsUiState,
    preferredLyricsProvider: String,
    syncOffsetMs: Int,
    artworkDebugStatus: String,
    hasCurrentTrackOverride: Boolean = false,
    isPerTrackEditScope: Boolean = false,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekToRawMs: (Long) -> Unit,
    onSeekByDelta: (Long) -> Unit,
    onSyncOffsetChange: (Int) -> Unit,
    onUpdateStyle: ((PlayerStyleConfig) -> PlayerStyleConfig) -> Unit,
    onBackgroundStyleChange: (BackgroundStyle) -> Unit = {},
    onToggleDynamicBackground: (Boolean) -> Unit = {},
    onBackgroundVibrancyChange: (BackgroundVibrancy) -> Unit = {},
    onBackgroundVibrancyFloatChange: (Float) -> Unit = { onBackgroundVibrancyChange(BackgroundVibrancy.fromFloat(it)) },
    onTogglePerTrackEditScope: (Boolean) -> Unit = {},
    onResetTrackOverride: () -> Unit = {},
    onRefreshLyrics: (String?) -> Unit,
    onSelectLyricsCandidate: (LyricsCandidate) -> Unit = {},
    onResetLyricsStyle: () -> Unit = {}
) {
    AnimatedVisibility(
        visible = isOpen,
        enter = slideInVertically(
            initialOffsetY = { fullHeight -> fullHeight },
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        ) + fadeIn(tween(220)),
        exit = slideOutVertically(
            targetOffsetY = { fullHeight -> fullHeight },
            animationSpec = tween(240, easing = FastOutSlowInEasing)
        ) + fadeOut(tween(180))
    ) {
        FullscreenPlayerContent(
            context = context,
            track = track,
            artworkBitmap = artworkBitmap,
            livingPalette = livingPalette,
            styleConfig = styleConfig,
            backgroundStyle = backgroundStyle,
            dynamicBackgroundEnabled = dynamicBackgroundEnabled,
            backgroundVibrancyFloat = backgroundVibrancyFloat,
            lyricsState = lyricsState,
            preferredLyricsProvider = preferredLyricsProvider,
            syncOffsetMs = syncOffsetMs,
            artworkDebugStatus = artworkDebugStatus,
            hasCurrentTrackOverride = hasCurrentTrackOverride,
            isPerTrackEditScope = isPerTrackEditScope,
            onDismiss = onDismiss,
            onTogglePlayPause = onTogglePlayPause,
            onSkipNext = onSkipNext,
            onSkipPrevious = onSkipPrevious,
            onSeekToRawMs = onSeekToRawMs,
            onSeekByDelta = onSeekByDelta,
            onSyncOffsetChange = onSyncOffsetChange,
            onUpdateStyle = onUpdateStyle,
            onBackgroundStyleChange = onBackgroundStyleChange,
            onToggleDynamicBackground = onToggleDynamicBackground,
            onBackgroundVibrancyFloatChange = onBackgroundVibrancyFloatChange,
            onTogglePerTrackEditScope = onTogglePerTrackEditScope,
            onResetTrackOverride = onResetTrackOverride,
            onRefreshLyrics = onRefreshLyrics,
            onSelectLyricsCandidate = onSelectLyricsCandidate,
            onResetLyricsStyle = onResetLyricsStyle
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FullscreenPlayerContent(
    context: Context,
    track: NowPlayingData,
    artworkBitmap: Bitmap?,
    livingPalette: LivingPaletteState,
    styleConfig: PlayerStyleConfig,
    backgroundStyle: BackgroundStyle,
    dynamicBackgroundEnabled: Boolean,
    backgroundVibrancyFloat: Float,
    lyricsState: PlayerLyricsUiState,
    preferredLyricsProvider: String,
    syncOffsetMs: Int,
    artworkDebugStatus: String,
    hasCurrentTrackOverride: Boolean,
    isPerTrackEditScope: Boolean,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekToRawMs: (Long) -> Unit,
    onSeekByDelta: (Long) -> Unit,
    onSyncOffsetChange: (Int) -> Unit,
    onUpdateStyle: ((PlayerStyleConfig) -> PlayerStyleConfig) -> Unit,
    onBackgroundStyleChange: (BackgroundStyle) -> Unit,
    onToggleDynamicBackground: (Boolean) -> Unit,
    onBackgroundVibrancyFloatChange: (Float) -> Unit,
    onTogglePerTrackEditScope: (Boolean) -> Unit,
    onResetTrackOverride: () -> Unit,
    onRefreshLyrics: (String?) -> Unit,
    onSelectLyricsCandidate: (LyricsCandidate) -> Unit,
    onResetLyricsStyle: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    var isLyricsMode by remember { mutableStateOf(false) }
    var isFocusMode by remember { mutableStateOf(false) }
    var showOverflowSheet by remember { mutableStateOf(false) }
    var showStyleSheet by remember { mutableStateOf(false) }
    var showInfoSheet by remember { mutableStateOf(false) }
    var showVariantsSheet by remember { mutableStateOf(false) }
    var showOffsetPopover by remember { mutableStateOf(false) }
    var showRemainingTime by remember { mutableStateOf(false) }

    // Keep screen awake during Focus / Desk display mode
    DisposableEffect(isFocusMode, context) {
        val window = (context as? Activity)?.window
        if (isFocusMode) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Dismiss drag translation (attached ONLY to header & Mode A cover so lyrics scroll never collides)
    var dismissDragPx by remember { mutableFloatStateOf(0f) }
    val animatedDragOffset by animateFloatAsState(
        targetValue = dismissDragPx,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "player_dismiss_drag"
    )
    val dismissThresholdPx = with(density) { 125.dp.toPx() }

    BackHandler {
        when {
            showVariantsSheet -> showVariantsSheet = false
            showOverflowSheet -> showOverflowSheet = false
            showStyleSheet -> showStyleSheet = false
            showInfoSheet -> showInfoSheet = false
            showOffsetPopover -> showOffsetPopover = false
            isFocusMode -> isFocusMode = false
            isLyricsMode -> isLyricsMode = false
            else -> onDismiss()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val latestTrackDurationMs by rememberUpdatedState(track.durationMs)
    val latestTrackSpeed by rememberUpdatedState(track.playbackSpeed)
    val latestIsPlaying by rememberUpdatedState(track.isPlaying)

    // 60/120 FPS client-side display position state — NEVER read at this parent scope!
    val displayPositionMsState = remember {
        mutableLongStateOf(MediaBridgeStateHolder.getLiveDisplayPositionMs(track.durationMs))
    }
    val localSeekGraceUntilMsState = remember { mutableLongStateOf(0L) }
    val localSeekGraceStartElapsedMsState = remember { mutableLongStateOf(0L) }
    val localSeekGraceTargetDisplayMsState = remember { mutableLongStateOf(0L) }
    val isScrubbingState = remember { mutableStateOf(false) }
    val scrubPositionMsState = remember { mutableLongStateOf(displayPositionMsState.longValue) }
    val shownPositionMsState = remember {
        derivedStateOf {
            if (isScrubbingState.value) scrubPositionMsState.longValue else displayPositionMsState.longValue
        }
    }

    LaunchedEffect(track.player, track.title, track.artist) {
        localSeekGraceUntilMsState.longValue = 0L
        displayPositionMsState.longValue = MediaBridgeStateHolder.getLiveDisplayPositionMs(latestTrackDurationMs)
    }

    // 0 ms immediate visual feedback when syncOffsetMs changes (works even while paused & inside seek grace)
    var prevSyncOffsetMs by remember { mutableIntStateOf(syncOffsetMs) }
    LaunchedEffect(syncOffsetMs) {
        val delta = syncOffsetMs - prevSyncOffsetMs
        if (delta != 0) {
            prevSyncOffsetMs = syncOffsetMs
            if (SystemClock.elapsedRealtime() < localSeekGraceUntilMsState.longValue) {
                val dur = latestTrackDurationMs
                val nextTarget = (localSeekGraceTargetDisplayMsState.longValue + delta).let {
                    if (dur > 0L) it.coerceIn(0L, dur) else it.coerceAtLeast(0L)
                }
                localSeekGraceTargetDisplayMsState.longValue = nextTarget
                displayPositionMsState.longValue = nextTarget
            } else {
                displayPositionMsState.longValue = MediaBridgeStateHolder.getLiveDisplayPositionMs(latestTrackDurationMs)
            }
        }
    }

    // React instantaneously to >= 120ms PositionAnchor corrections even while paused, with ZERO parent recomposition
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            MediaBridgeStateHolder.anchorVersion.collect {
                if (SystemClock.elapsedRealtime() >= localSeekGraceUntilMsState.longValue) {
                    displayPositionMsState.longValue =
                        MediaBridgeStateHolder.getLiveDisplayPositionMs(latestTrackDurationMs)
                }
            }
        }
    }

    LaunchedEffect(
        lifecycleOwner,
        track.timestamp,
        track.positionMs,
        track.isPlaying,
        track.playbackSpeed,
        track.durationMs,
        track.title,
        track.artist,
        track.hasMedia
    ) {
        if (SystemClock.elapsedRealtime() >= localSeekGraceUntilMsState.longValue) {
            displayPositionMsState.longValue = MediaBridgeStateHolder.getLiveDisplayPositionMs(latestTrackDurationMs)
        }
        if (track.hasMedia && track.isPlaying) {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                if (SystemClock.elapsedRealtime() >= localSeekGraceUntilMsState.longValue) {
                    displayPositionMsState.longValue =
                        MediaBridgeStateHolder.getLiveDisplayPositionMs(latestTrackDurationMs)
                }
                val reconcilerJob = launch {
                    while (isActive) {
                        delay(350L)
                        MediaBridgeStateHolder.reconcileAnchorFromControllerIfNeeded()
                    }
                }
                try {
                    while (isActive) {
                        withFrameNanos {
                            val nowElapsed = SystemClock.elapsedRealtime()
                            val dur = latestTrackDurationMs
                            if (nowElapsed >= localSeekGraceUntilMsState.longValue) {
                                displayPositionMsState.longValue =
                                    MediaBridgeStateHolder.getLiveDisplayPositionMs(dur)
                            } else if (latestIsPlaying) {
                                val dtSinceSeek = (nowElapsed - localSeekGraceStartElapsedMsState.longValue)
                                    .coerceAtLeast(0L)
                                val speed = if (latestTrackSpeed > 0f) latestTrackSpeed else 1f
                                val projected = localSeekGraceTargetDisplayMsState.longValue +
                                    (dtSinceSeek * speed).toLong()
                                displayPositionMsState.longValue = if (dur > 0L) {
                                    projected.coerceIn(0L, dur)
                                } else {
                                    projected.coerceAtLeast(0L)
                                }
                            }
                        }
                    }
                } finally {
                    reconcilerJob.cancel()
                }
            }
        }
    }

    val seekToDisplayTarget: (Long) -> Unit = { targetDisplayMs ->
        val clampedDisplay = if (track.durationMs > 0L) {
            targetDisplayMs.coerceIn(0L, track.durationMs)
        } else {
            targetDisplayMs.coerceAtLeast(0L)
        }
        val nowElapsed = SystemClock.elapsedRealtime()
        localSeekGraceStartElapsedMsState.longValue = nowElapsed
        localSeekGraceTargetDisplayMsState.longValue = clampedDisplay
        localSeekGraceUntilMsState.longValue = nowElapsed + 650L
        displayPositionMsState.longValue = clampedDisplay
        val rawSeek = computeCompensatedSeekTargetMs(clampedDisplay, track.durationMs, syncOffsetMs)
        onSeekToRawMs(rawSeek)
    }

    val effectiveAccent = if (styleConfig.accentSource == PlayerAccentSource.COVER) {
        livingPalette.playerAccent
    } else {
        MintCta
    }

    val resolvedLyricsPalette = rememberResolvedLyricsPalette(
        styleConfig = styleConfig,
        track = track,
        livingPalette = livingPalette
    )
    val preferLightBackdrop = isLyricsMode && resolvedLyricsPalette.isDarkText
    val zoneTheme = rememberAnimatedPlayerZoneContrastTheme(
        hasMedia = track.hasMedia,
        backgroundMode = styleConfig.backgroundMode,
        backgroundStyle = livingPalette.backgroundStyle,
        vibrancyFloat = backgroundVibrancyFloat,
        isLyricsMode = isLyricsMode,
        preferLightLyricsBackdrop = preferLightBackdrop,
        effectiveAccent = effectiveAccent,
        livingPalette = livingPalette
    )

    val resolvedApp = remember(track.player) {
        if (track.player.isNotBlank()) AppMetadataResolver.resolveApp(context, track.player) else null
    }
    val validBitmap = remember(artworkBitmap) {
        artworkBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }

    val verticalDismissModifier = Modifier.draggable(
        orientation = Orientation.Vertical,
        state = rememberDraggableState { delta ->
            dismissDragPx = (dismissDragPx + delta).coerceAtLeast(0f)
        },
        onDragStopped = { velocity ->
            if (dismissDragPx > dismissThresholdPx || velocity > 1600f) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onDismiss()
            }
            dismissDragPx = 0f
        }
    )

    val containerBgColor = if (styleConfig.backgroundMode == PlayerBackgroundMode.GRADIENT) {
        Color.Transparent
    } else {
        Color(0xFF06080C)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { translationY = animatedDragOffset }
            .background(containerBgColor)
            .let { mod ->
                if (isFocusMode && !isLyricsMode) {
                    mod.clickable { isFocusMode = false }
                } else {
                    mod
                }
            }
            .testTag("fullscreen_player_overlay")
    ) {
        // 1. Background layer driven by PlayerBackgroundMode (zero double-render in GRADIENT mode)
        PlayerDynamicBackdrop(
            backgroundMode = styleConfig.backgroundMode,
            backgroundVibrancyFloat = backgroundVibrancyFloat,
            livingPalette = livingPalette,
            artworkImage = validBitmap,
            isLyricsMode = isLyricsMode,
            preferLightBackdrop = preferLightBackdrop
        )

        // 2. Main vertical scaffold
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .widthIn(max = 560.dp)
                .align(Alignment.Center)
        ) {
            // Top Header Bar (swipe-down safe handle + Focus mode toggle + opaque sheet menu)
            PlayerHeaderBar(
                isLyricsMode = isLyricsMode,
                isFocusMode = isFocusMode,
                hasCustomTrackStyle = hasCurrentTrackOverride,
                track = track,
                artworkImage = validBitmap,
                resolvedAppName = resolvedApp?.displayName ?: "Clawd Bridge",
                resolvedAppIcon = resolvedApp?.icon,
                accentColor = effectiveAccent,
                zoneTheme = zoneTheme,
                onDismiss = onDismiss,
                onHeaderTap = {
                    if (isLyricsMode) isLyricsMode = false
                },
                onCustomStyleBadgeClick = { showStyleSheet = true },
                onToggleFocusMode = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    isFocusMode = !isFocusMode
                },
                onOpenMenu = { showOverflowSheet = true },
                modifier = verticalDismissModifier
            )

            // Center stage: switches cleanly between Mode A (Cover) and Mode B (Synced Lyrics)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                AnimatedContent(
                    targetState = isLyricsMode,
                    transitionSpec = {
                        fadeIn(tween(220)) togetherWith fadeOut(tween(180))
                    },
                    label = "player_mode_transition"
                ) { lyricsVisible ->
                    if (!lyricsVisible) {
                        PlayerCoverStage(
                            context = context,
                            track = track,
                            artworkImage = validBitmap,
                            livingPalette = livingPalette,
                            effectiveAccent = effectiveAccent,
                            styleConfig = styleConfig,
                            zoneTheme = zoneTheme,
                            onSkipNext = onSkipNext,
                            onSkipPrevious = onSkipPrevious,
                            dismissDragModifier = verticalDismissModifier
                        )
                    } else {
                        PlayerLyricsStage(
                            context = context,
                            track = track,
                            shownPositionMsState = shownPositionMsState,
                            effectiveAccent = effectiveAccent,
                            livingPalette = livingPalette,
                            styleConfig = styleConfig,
                            resolvedLyricsPalette = resolvedLyricsPalette,
                            lyricsState = lyricsState,
                            onSeekToDisplayMs = seekToDisplayTarget,
                            onRefreshLyrics = { onRefreshLyrics(null) },
                            onOpenProviderMenu = { showOverflowSheet = true },
                            zoneContrastTheme = zoneTheme
                        )
                    }
                }
            }

            AnimatedVisibility(visible = !isFocusMode) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(modifier = Modifier.height(8.dp))

                    // Optional inline Bluetooth Sync Offset quick-adjust popover right above bottom pills
                    AnimatedVisibility(visible = showOffsetPopover) {
                        PlayerQuickOffsetBar(
                            syncOffsetMs = syncOffsetMs,
                            accentColor = effectiveAccent,
                            isPerTrackEditScope = isPerTrackEditScope,
                            hasCurrentTrackOverride = hasCurrentTrackOverride,
                            onSyncOffsetChange = onSyncOffsetChange,
                            onTogglePerTrackEditScope = onTogglePerTrackEditScope,
                            onResetTrackOverride = onResetTrackOverride,
                            onClose = { showOffsetPopover = false }
                        )
                    }

                    // Interactive Seekbar + Timecodes (isolated from parent recomposition)
                    PlayerSeekSection(
                        track = track,
                        shownPositionMsState = shownPositionMsState,
                        accentColor = effectiveAccent,
                        wavyEnabled = styleConfig.wavySeekbarEnabled,
                        showRemainingTime = showRemainingTime,
                        onToggleRemainingTime = { showRemainingTime = !showRemainingTime },
                        onScrubStart = { targetMs ->
                            isScrubbingState.value = true
                            scrubPositionMsState.longValue = targetMs
                        },
                        onScrubMove = { targetMs ->
                            scrubPositionMsState.longValue = targetMs
                        },
                        onScrubEnd = { targetMs ->
                            isScrubbingState.value = false
                            seekToDisplayTarget(targetMs)
                        },
                        zoneTheme = zoneTheme
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // Transport Bar: -10s | Prev | Play/Pause | Next | +10s
                    PlayerTransportControls(
                        isPlaying = track.isPlaying,
                        accentColor = effectiveAccent,
                        onSeekMinus10 = {
                            val nextDisplay = (displayPositionMsState.longValue - 10_000L).let {
                                if (track.durationMs > 0L) it.coerceIn(0L, track.durationMs) else it.coerceAtLeast(0L)
                            }
                            val nowElapsed = SystemClock.elapsedRealtime()
                            localSeekGraceStartElapsedMsState.longValue = nowElapsed
                            localSeekGraceTargetDisplayMsState.longValue = nextDisplay
                            localSeekGraceUntilMsState.longValue = nowElapsed + 650L
                            displayPositionMsState.longValue = nextDisplay
                            onSeekByDelta(-10_000L)
                        },
                        onPrevious = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSkipPrevious()
                        },
                        onTogglePlayPause = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onTogglePlayPause()
                        },
                        onNext = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSkipNext()
                        },
                        onSeekPlus10 = {
                            val nextDisplay = (displayPositionMsState.longValue + 10_000L).let {
                                if (track.durationMs > 0L) it.coerceIn(0L, track.durationMs) else it.coerceAtLeast(0L)
                            }
                            val nowElapsed = SystemClock.elapsedRealtime()
                            localSeekGraceStartElapsedMsState.longValue = nowElapsed
                            localSeekGraceTargetDisplayMsState.longValue = nextDisplay
                            localSeekGraceUntilMsState.longValue = nowElapsed + 650L
                            displayPositionMsState.longValue = nextDisplay
                            onSeekByDelta(10_000L)
                        },
                        zoneTheme = zoneTheme
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Bottom 3 Action Pills: [ ⏱ X мс ] | [ ≡ Lyrics ] | [ ☰ Инфо ]
                    PlayerBottomActionPills(
                        syncOffsetMs = syncOffsetMs,
                        isOffsetPopoverOpen = showOffsetPopover,
                        isLyricsMode = isLyricsMode,
                        hasSyncedLyrics = (lyricsState as? PlayerLyricsUiState.Loaded)?.result?.synced == true,
                        accentColor = effectiveAccent,
                        onToggleOffsetPopover = { showOffsetPopover = !showOffsetPopover },
                        onToggleLyrics = {
                            isLyricsMode = !isLyricsMode
                        },
                        onOpenInfo = { showInfoSheet = true },
                        zoneTheme = zoneTheme
                    )
                }
            }
        }
    }

    val loadedLyricsResult = (lyricsState as? PlayerLyricsUiState.Loaded)?.result

    // Opaque Player Options & Lyrics Provider Sheet (eliminates transparent DropdownMenu text bleed-through)
    if (showOverflowSheet) {
        PlayerOverflowOptionsSheet(
            accentColor = effectiveAccent,
            preferredProvider = preferredLyricsProvider,
            isFocusMode = isFocusMode,
            candidateCount = loadedLyricsResult?.candidates?.size ?: 0,
            hasLoadedResult = loadedLyricsResult != null,
            hasCurrentTrackOverride = hasCurrentTrackOverride,
            isPerTrackEditScope = isPerTrackEditScope,
            onDismiss = { showOverflowSheet = false },
            onOpenStyleSheet = {
                showOverflowSheet = false
                showStyleSheet = true
            },
            onOpenVariantsSheet = {
                showOverflowSheet = false
                showVariantsSheet = true
            },
            onRefreshLyrics = {
                showOverflowSheet = false
                isLyricsMode = true
                onRefreshLyrics(null)
            },
            onResetTrackOverride = {
                showOverflowSheet = false
                onResetTrackOverride()
            },
            onToggleFocusMode = {
                showOverflowSheet = false
                isFocusMode = !isFocusMode
            },
            onSelectProvider = { providerId ->
                showOverflowSheet = false
                isLyricsMode = true
                onRefreshLyrics(providerId)
            }
        )
    }

    if (showVariantsSheet && loadedLyricsResult != null) {
        LyricsVariantsBottomSheet(
            result = loadedLyricsResult,
            trackDurationMs = track.durationMs,
            accentColor = effectiveAccent,
            onSelectCandidate = { candidate ->
                showVariantsSheet = false
                isLyricsMode = true
                onSelectLyricsCandidate(candidate)
            },
            onDismiss = { showVariantsSheet = false }
        )
    }

    // Compact Live-Preview Style Customization Sheet (~50% height, low dim)
    if (showStyleSheet) {
        PlayerStyleSettingsSheet(
            styleConfig = styleConfig,
            track = track,
            livingPalette = livingPalette,
            backgroundStyle = backgroundStyle,
            dynamicBackgroundEnabled = dynamicBackgroundEnabled,
            backgroundVibrancyFloat = backgroundVibrancyFloat,
            accentColor = effectiveAccent,
            hasCurrentTrackOverride = hasCurrentTrackOverride,
            isPerTrackEditScope = isPerTrackEditScope,
            onUpdateStyle = onUpdateStyle,
            onBackgroundStyleChange = onBackgroundStyleChange,
            onToggleDynamicBackground = onToggleDynamicBackground,
            onBackgroundVibrancyFloatChange = onBackgroundVibrancyFloatChange,
            onTogglePerTrackEditScope = onTogglePerTrackEditScope,
            onResetTrackOverride = onResetTrackOverride,
            onResetLyricsStyle = onResetLyricsStyle,
            onDismiss = { showStyleSheet = false }
        )
    }

    // Track Metadata & Diagnostics Sheet
    if (showInfoSheet) {
        PlayerTrackInfoSheet(
            track = track,
            appDisplayName = resolvedApp?.displayName ?: track.player,
            lyricsState = lyricsState,
            artworkDebugStatus = artworkDebugStatus,
            accentColor = effectiveAccent,
            onDismiss = { showInfoSheet = false }
        )
    }
}

@Composable
private fun PlayerDynamicBackdrop(
    backgroundMode: PlayerBackgroundMode,
    backgroundVibrancyFloat: Float,
    livingPalette: LivingPaletteState,
    @Suppress("UNUSED_PARAMETER") artworkImage: ImageBitmap?,
    isLyricsMode: Boolean = false,
    preferLightBackdrop: Boolean = false
) {
    val scalars = ContrastGuard.computeVibrancyScalars(backgroundVibrancyFloat)
    when (backgroundMode) {
        PlayerBackgroundMode.GRADIENT -> {
            if (preferLightBackdrop) {
                // Preserve vivid light/red backdrop center for dark/black text; darken only far edges for header/controls
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color(0xFF06080C).copy(alpha = 0.14f),
                                0.20f to Color.Transparent,
                                0.80f to Color.Transparent,
                                1.0f to Color(0xFF06080C).copy(alpha = 0.18f)
                            )
                        )
                )
            } else if (livingPalette.backgroundStyle == BackgroundStyle.BLUR) {
                if (isLyricsMode) {
                    val playerTopScrim = (0.24f * scalars.scrimMultiplier).coerceIn(0.08f, 0.42f)
                    val adaptiveScrim = remember(
                        livingPalette.isBrightCover,
                        livingPalette.backdropMeanLuminance,
                        livingPalette.backdropBrightFraction,
                        livingPalette.backdropPeakLuminance,
                        backgroundVibrancyFloat,
                        playerTopScrim
                    ) {
                        computeAdaptiveBackdropScrimAlpha(
                            isBrightCover = livingPalette.isBrightCover,
                            meanLuminance = livingPalette.backdropMeanLuminance,
                            brightFraction = livingPalette.backdropBrightFraction,
                            peakLuminance = livingPalette.backdropPeakLuminance,
                            vibrancyFloat = backgroundVibrancyFloat,
                            scrimFloorOverride = playerTopScrim,
                            preferLightBackdrop = false
                        )
                    }
                    val stops = remember(adaptiveScrim) {
                        computeBlurBackdropScrimStops(
                            textZoneMode = BackdropTextZoneMode.PLAYER_LYRICS_FULL,
                            scrimAlpha = adaptiveScrim,
                            preferLightBackdrop = false
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(colorStops = stops))
                    )
                }
            } else if (livingPalette.backgroundStyle == BackgroundStyle.PURE_BLACK ||
                (livingPalette.backgroundStyle == BackgroundStyle.MESH_SILK && !isLyricsMode)
            ) {
                // Mesh Silk (cover screen) & Pure Black draw clean single-pass root backdrop with zero dark vignette/veil
            } else {
                // Adaptive veil over the single root LivingAuroraBackdrop (zero duplicate shader render!)
                val veilAlpha = (0.18f * scalars.scrimMultiplier).coerceIn(0.05f, 0.34f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF06080C).copy(alpha = veilAlpha))
                )
            }
        }
        PlayerBackgroundMode.BLUR -> {
            val playerTopScrim = (0.24f * scalars.scrimMultiplier).coerceIn(0.08f, 0.42f)
            BlurredCoverBackdrop(
                palette = livingPalette,
                topScrimAlphaOverride = playerTopScrim,
                preferLightBackdrop = preferLightBackdrop,
                textZoneMode = if (isLyricsMode) {
                    BackdropTextZoneMode.PLAYER_LYRICS_FULL
                } else {
                    BackdropTextZoneMode.PLAYER_COVER_TEXT_ZONES
                }
            )
        }
        PlayerBackgroundMode.SOLID -> {
            val solidColor = remember(livingPalette.cardTint, livingPalette.dot1, preferLightBackdrop) {
                if (preferLightBackdrop) {
                    lerp(livingPalette.dot1, Color(0xFFE5E7EB), 0.38f)
                } else {
                    lerp(Color(0xFF07080B), livingPalette.cardTint, 0.72f)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(solidColor)
            )
        }
    }
}

@Composable
private fun PlayerHeaderBar(
    isLyricsMode: Boolean,
    isFocusMode: Boolean,
    hasCustomTrackStyle: Boolean,
    track: NowPlayingData,
    artworkImage: ImageBitmap?,
    resolvedAppName: String,
    resolvedAppIcon: ImageBitmap?,
    accentColor: Color,
    zoneTheme: PlayerZoneContrastTheme? = null,
    onDismiss: () -> Unit,
    onHeaderTap: () -> Unit,
    onCustomStyleBadgeClick: () -> Unit,
    onToggleFocusMode: () -> Unit,
    onOpenMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    val topPrimaryInk = zoneTheme?.topPrimary ?: TextPrimary
    val topSecondaryInk = zoneTheme?.topSecondary ?: TextSecondary
    val topMutedInk = zoneTheme?.topMuted ?: TextMuted
    val topAccentInk = zoneTheme?.topAccent ?: accentColor
    val topSurfaceColor = zoneTheme?.topSurface ?: NestedSurface
    val topStrokeColor = zoneTheme?.topStroke ?: SpecularStroke

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("player_close_button")
        ) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = "Свернуть плеер",
                tint = topPrimaryInk,
                modifier = Modifier.size(28.dp)
            )
        }

        if (isLyricsMode) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onHeaderTap)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(topSurfaceColor),
                    contentAlignment = Alignment.Center
                ) {
                    if (artworkImage != null) {
                        Image(
                            bitmap = artworkImage,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = topAccentInk,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = track.title.ifBlank { "Без названия" },
                            style = MaterialTheme.typography.titleSmall.copy(
                                color = topPrimaryInk,
                                fontWeight = FontWeight.SemiBold
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (hasCustomTrackStyle) {
                            CustomTrackStyleBadge(
                                accentColor = topAccentInk,
                                onClick = onCustomStyleBadgeClick
                            )
                        }
                    }
                    Text(
                        text = track.artist.ifBlank { resolvedAppName },
                        style = MaterialTheme.typography.labelSmall.copy(color = topMutedInk),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = topSurfaceColor,
                    border = BorderStroke(0.5.dp, topStrokeColor),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        if (resolvedAppIcon != null) {
                            Image(
                                bitmap = resolvedAppIcon,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = topAccentInk,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Text(
                            text = resolvedAppName,
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = topSecondaryInk,
                                fontWeight = FontWeight.Medium
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (hasCustomTrackStyle) {
                    CustomTrackStyleBadge(
                        accentColor = topAccentInk,
                        onClick = onCustomStyleBadgeClick
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onToggleFocusMode,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("player_focus_mode_button")
            ) {
                Icon(
                    imageVector = if (isFocusMode) Icons.Default.CloseFullscreen else Icons.Default.CenterFocusStrong,
                    contentDescription = if (isFocusMode) "Выйти из режима экрана" else "Настольный режим (экран не гаснет)",
                    tint = if (isFocusMode) topAccentInk else topSecondaryInk,
                    modifier = Modifier.size(21.dp)
                )
            }

            IconButton(
                onClick = onOpenMenu,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("player_more_button")
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "Меню плеера",
                    tint = topPrimaryInk
                )
            }
        }
    }
}

@Composable
private fun CustomTrackStyleBadge(
    accentColor: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = accentColor.copy(alpha = 0.16f),
        border = BorderStroke(0.5.dp, accentColor.copy(alpha = 0.45f)),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .testTag("player_custom_style_badge")
    ) {
        Text(
            text = "Свой стиль",
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall.copy(
                color = accentColor,
                fontWeight = FontWeight.SemiBold
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun PlayerCoverStage(
    context: Context,
    track: NowPlayingData,
    artworkImage: ImageBitmap?,
    livingPalette: LivingPaletteState,
    effectiveAccent: Color,
    styleConfig: PlayerStyleConfig,
    zoneTheme: PlayerZoneContrastTheme? = null,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    dismissDragModifier: Modifier
) {
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var horizontalSwipePx by remember { mutableFloatStateOf(0f) }
    val animatedSwipeX by animateFloatAsState(
        targetValue = horizontalSwipePx,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "cover_swipe_x"
    )
    val coverCorner by animateDpAsState(
        targetValue = if (styleConfig.coverStyle == PlayerCoverStyle.CARD) 24.dp else 14.dp,
        animationSpec = tween(260),
        label = "cover_corner"
    )
    val playScale by animateFloatAsState(
        targetValue = if (track.isPlaying) 1.0f else 0.93f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "cover_play_scale"
    )

    // Apple Music 1:1 Editorial Motion Art stream resolution + lifecycle-safe muted ExoPlayer loop
    var motionArtUrl by remember(track.artist, track.title, track.album, styleConfig.motionArtEnabled) {
        mutableStateOf<String?>(null)
    }
    LaunchedEffect(track.artist, track.title, track.album, track.hasMedia, styleConfig.motionArtEnabled) {
        motionArtUrl = if (styleConfig.motionArtEnabled && track.hasMedia) {
            MotionArtworkResolver.resolveMotionArtworkUrl(
                artist = track.artist,
                title = track.title,
                album = track.album
            )
        } else {
            null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 8.dp),
        verticalArrangement = Arrangement.SpaceEvenly,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val coverSwipeModifier = if (styleConfig.swipeCoverToSkip) {
            Modifier.draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { delta ->
                    horizontalSwipePx = (horizontalSwipePx + delta).coerceIn(-240f, 240f)
                },
                onDragStopped = { velocity ->
                    when {
                        horizontalSwipePx < -120f || velocity < -900f -> {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSkipNext()
                        }
                        horizontalSwipePx > 120f || velocity > 900f -> {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSkipPrevious()
                        }
                    }
                    horizontalSwipePx = 0f
                }
            )
        } else {
            Modifier
        }

        val widthFraction = if (styleConfig.coverStyle == PlayerCoverStyle.CARD) 0.88f else 1.0f
        val aspect = if (styleConfig.coverStyle == PlayerCoverStyle.CARD) 1f else 1.15f

        Box(
            modifier = Modifier
                .fillMaxWidth(widthFraction)
                .widthIn(max = if (styleConfig.coverStyle == PlayerCoverStyle.CARD) 340.dp else 440.dp)
                .aspectRatio(aspect)
                .graphicsLayer {
                    scaleX = playScale
                    scaleY = playScale
                    translationX = animatedSwipeX * 0.45f
                }
                .then(dismissDragModifier)
                .then(coverSwipeModifier)
                .shadow(
                    elevation = if (track.isPlaying) 24.dp else 10.dp,
                    shape = RoundedCornerShape(coverCorner),
                    clip = false
                )
                .clip(RoundedCornerShape(coverCorner))
                .background(livingPalette.cardTint),
            contentAlignment = Alignment.Center
        ) {
            if (artworkImage != null) {
                Image(
                    bitmap = artworkImage,
                    contentDescription = "Обложка ${track.title}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    livingPalette.cardTint,
                                    livingPalette.dot1.copy(alpha = 0.28f),
                                    livingPalette.dot2.copy(alpha = 0.24f)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Album,
                        contentDescription = null,
                        tint = effectiveAccent,
                        modifier = Modifier.size(72.dp)
                    )
                }
            }

            val activeVideoUrl = if (styleConfig.motionArtEnabled) motionArtUrl else null
            if (!activeVideoUrl.isNullOrBlank()) {
                var firstFrameRendered by remember(activeVideoUrl) { mutableStateOf(false) }
                val exoPlayer = remember(activeVideoUrl) {
                    ExoPlayer.Builder(context.applicationContext).build().apply {
                        repeatMode = Player.REPEAT_MODE_ONE
                        volume = 0f
                        setMediaItem(MediaItem.fromUri(activeVideoUrl))
                        prepare()
                    }
                }
                LaunchedEffect(track.isPlaying, exoPlayer) {
                    val isStarted = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                    exoPlayer.playWhenReady = track.isPlaying && isStarted
                }
                DisposableEffect(exoPlayer, lifecycleOwner, track.isPlaying) {
                    val listener = object : Player.Listener {
                        override fun onRenderedFirstFrame() {
                            firstFrameRendered = true
                        }
                    }
                    exoPlayer.addListener(listener)
                    val lifecycleObserver = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_PAUSE,
                            Lifecycle.Event.ON_STOP -> exoPlayer.playWhenReady = false
                            Lifecycle.Event.ON_RESUME,
                            Lifecycle.Event.ON_START -> exoPlayer.playWhenReady = track.isPlaying
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
                        exoPlayer.removeListener(listener)
                        exoPlayer.release()
                    }
                }
                val videoAlpha by animateFloatAsState(
                    targetValue = if (firstFrameRendered) 1f else 0f,
                    animationSpec = tween(360),
                    label = "motion_art_fade"
                )
                AndroidView(
                    factory = { viewCtx ->
                        PlayerView(viewCtx).apply {
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                            player = exoPlayer
                        }
                    },
                    update = { pv ->
                        if (pv.player !== exoPlayer) {
                            pv.player = exoPlayer
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = videoAlpha }
                )
            }
        }

        val alignment = if (styleConfig.titleAlignment == PlayerTitleAlignment.CENTERED) {
            Alignment.CenterHorizontally
        } else {
            Alignment.Start
        }
        val textAlign = if (styleConfig.titleAlignment == PlayerTitleAlignment.CENTERED) {
            TextAlign.Center
        } else {
            TextAlign.Start
        }

        val bottomPrimaryInk = zoneTheme?.bottomPrimary ?: TextPrimary
        val bottomAccentInk = zoneTheme?.bottomAccent ?: effectiveAccent
        val bottomMutedInk = zoneTheme?.bottomMuted ?: TextMuted
        val badgeSurfaceColor = zoneTheme?.badgeSurface ?: NestedSurface
        val badgeStrokeColor = zoneTheme?.badgeStroke ?: SpecularStroke

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalAlignment = alignment,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = track.title.ifBlank { "Без названия" },
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = bottomPrimaryInk
                    ),
                    textAlign = textAlign,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (styleConfig.titleAlignment == PlayerTitleAlignment.CENTERED) {
                        Modifier
                    } else {
                        Modifier.weight(1f, fill = false)
                    }
                )
                if (track.playbackSpeed != 1.0f) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = badgeSurfaceColor,
                        border = BorderStroke(0.5.dp, badgeStrokeColor)
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.2fx", track.playbackSpeed),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                color = bottomAccentInk,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                    }
                }
            }

            Text(
                text = track.artist.ifBlank { "Неизвестный артист" },
                style = MaterialTheme.typography.titleMedium.copy(
                    color = bottomAccentInk.copy(alpha = 0.94f),
                    fontWeight = FontWeight.Medium
                ),
                textAlign = textAlign,
                maxLines = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .basicMarquee()
            )

            if (track.album.isNotBlank()) {
                Text(
                    text = track.album,
                    style = MaterialTheme.typography.bodySmall.copy(color = bottomMutedInk),
                    textAlign = textAlign,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
