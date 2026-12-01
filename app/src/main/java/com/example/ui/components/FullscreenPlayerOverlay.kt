package com.example.ui.components

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Shader as AndroidShader
import android.os.Build
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.example.lyrics.LyricsCandidate
import com.example.lyrics.LyricsCatalogResolver
import com.example.lyrics.LyricsInterlude
import com.example.lyrics.LyricsLine
import com.example.lyrics.LyricsResult
import com.example.lyrics.LyricsSyncMode
import com.example.media.MotionArtworkResolver
import com.example.model.NowPlayingData
import com.example.state.BackgroundVibrancy
import com.example.state.LyricsAnimationStyle
import com.example.state.LyricsBlurLevel
import com.example.state.LyricsGlowLevel
import com.example.state.LyricsTextAlign
import com.example.state.LyricsTextSize
import com.example.state.MediaBridgeStateHolder
import com.example.state.PlayerAccentSource
import com.example.state.PlayerBackgroundMode
import com.example.state.PlayerCoverStyle
import com.example.state.PlayerLyricsUiState
import com.example.state.PlayerStyleConfig
import com.example.state.PlayerTitleAlignment
import com.example.ui.theme.BackdropTextZoneMode
import com.example.ui.theme.BlurredCoverBackdrop
import com.example.ui.theme.ContrastGuard
import com.example.ui.theme.HairlineDivider
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LivingPaletteState
import com.example.ui.theme.computeAdaptiveBackdropScrimAlpha
import com.example.ui.theme.computeBlurBackdropScrimStops
import com.example.ui.theme.MintCta
import com.example.ui.theme.NestedSurface
import com.example.ui.theme.SecondaryGlass
import com.example.ui.theme.SemanticAmber
import com.example.ui.theme.SemanticCoral
import com.example.ui.theme.SheetScrim
import com.example.ui.theme.SheetSurface
import com.example.ui.theme.SpecularStroke
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.withTabularNumbers
import com.example.util.AppMetadataResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private val LYRICS_PROVIDERS = listOf(
    "auto" to "Авто (LRCLIB · NetEase · KuGou · Unison)",
    "lrclib" to "LRCLIB (Синхронный)",
    "unison" to "Unison (BetterLyrics)",
    "netease" to "NetEase Cloud Music",
    "kugou" to "KuGou Music",
    "megalobiz" to "Megalobiz (LRC)",
    "genius" to "Genius",
    "musixmatch" to "Musixmatch",
    "azlyrics" to "AZLyrics",
    "lyrics_ovh" to "Lyrics.ovh"
)

private fun formatLyricsSourceLabel(source: String): String {
    return if (source.equals("unison", ignoreCase = true)) {
        "Unison (BetterLyrics)"
    } else {
        source.uppercase(Locale.US)
    }
}

/**
 * Pure-JVM binary search returning the active lyric line index at [displayPositionMs],
 * or -1 before the first timestamp.
 */
internal fun findActiveLyricsLineIndex(lines: List<LyricsLine>, displayPositionMs: Long): Int {
    if (lines.isEmpty()) return -1
    if (displayPositionMs < lines.first().timeMs) return -1
    var lo = 0
    var hi = lines.lastIndex
    var ans = 0
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (lines[mid].timeMs <= displayPositionMs) {
            ans = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return ans
}

/**
 * Converts a display timestamp (which already has [syncOffsetMs] applied) back into raw media
 * seek position for MediaController / TestMediaSimulator.
 */
internal fun computeCompensatedSeekTargetMs(
    targetDisplayMs: Long,
    durationMs: Long,
    syncOffsetMs: Int
): Long {
    val raw = targetDisplayMs - syncOffsetMs.toLong()
    return if (durationMs > 0L) raw.coerceIn(0L, durationMs) else raw.coerceAtLeast(0L)
}

internal data class LyricTextToken(
    val text: String,
    val isWord: Boolean,
    val wordOrdinal: Int
)

private val LYRIC_TOKEN_REGEX = Regex("""\S+|\s+""")

internal fun tokenizeLyricWords(text: String): List<LyricTextToken> {
    if (text.isEmpty()) return emptyList()
    var wordCount = 0
    return LYRIC_TOKEN_REGEX.findAll(text).map { match ->
        val chunk = match.value
        val isWord = chunk.any { !it.isWhitespace() }
        val ord = if (isWord) wordCount++ else -1
        LyricTextToken(text = chunk, isWord = isWord, wordOrdinal = ord)
    }.toList()
}

private fun smoothstepHighlight(edge0: Float, edge1: Float, x: Float): Float {
    val span = (edge1 - edge0).coerceAtLeast(1e-4f)
    val t = ((x - edge0) / span).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Computes per-word illumination factors [0f..1f] for an active line using smoothstep interpolation.
 * - Uses rawDur = (nextLineTimeMs - line.timeMs).coerceAtLeast(300L) and singingDur = (rawDur * 0.85f).coerceAtMost(5500f).
 * - Guarantees 100% of the line reaches 1.0f cleanly with soft 4% overlap between adjacent words.
 */
internal fun computeWordAlphasForLine(
    line: LyricsLine,
    nextLineTimeMs: Long,
    positionMs: Long,
    durationMs: Long = 0L
): List<Float> {
    val clampedPos = if (durationMs > 0L) positionMs.coerceIn(0L, durationMs) else positionMs.coerceAtLeast(0L)
    val rawDur = (nextLineTimeMs - line.timeMs).coerceAtLeast(300L)
    val singingDur = (rawDur * 0.85f).coerceAtMost(5500f).coerceAtLeast(250f)
    val lineProgress = ((clampedPos - line.timeMs).toFloat() / singingDur).coerceIn(0f, 1f)

    if (line.words.isNotEmpty()) {
        val words = line.words
        val effectiveEndMs = maxOf(
            line.timeMs + singingDur.toLong(),
            words.last().startMs + 250L
        ).coerceAtMost(nextLineTimeMs.coerceAtLeast(line.timeMs + 300L))
        val spanMs = (effectiveEndMs - line.timeMs).coerceAtLeast(250L).toFloat()
        val verbatimProgress = ((clampedPos - line.timeMs).toFloat() / spanMs).coerceIn(0f, 1f)
        return List(words.size) { i ->
            val wStart = words[i].startMs
            val wEnd = words.getOrNull(i + 1)?.startMs ?: effectiveEndMs
            val startFrac = ((wStart - line.timeMs).toFloat() / spanMs).coerceIn(0f, 0.96f)
            val endFrac = ((wEnd - line.timeMs).toFloat() / spanMs).coerceIn(startFrac + 0.03f, 1f)
            smoothstepHighlight(startFrac - 0.04f, endFrac, verbatimProgress)
        }
    }

    val wordTokens = tokenizeLyricWords(line.text).filter { it.isWord }
    if (wordTokens.isEmpty()) return emptyList()

    val weights = FloatArray(wordTokens.size) { idx ->
        (wordTokens[idx].text.length.coerceAtLeast(1) + 0.5f)
    }
    val totalWeight = weights.sum().coerceAtLeast(1f)
    var acc = 0f
    return List(wordTokens.size) { i ->
        val w = weights[i]
        val startFrac = acc / totalWeight
        val endFrac = (acc + w) / totalWeight
        acc += w
        smoothstepHighlight(startFrac - 0.04f, endFrac, lineProgress)
    }
}

/**
 * Computes active word ordinal and continuous transition fraction [0f..1f] inside an active line.
 */
internal fun computeLineWordHighlightState(
    line: LyricsLine,
    nextLineTimeMs: Long,
    positionMs: Long
): Pair<Int, Float> {
    if (line.words.isNotEmpty()) {
        val words = line.words
        if (positionMs < words.first().startMs) {
            return -1 to 0f
        }
        var activeIdx = 0
        for (i in words.indices) {
            if (words[i].startMs <= positionMs) {
                activeIdx = i
            } else {
                break
            }
        }
        val wordStart = words[activeIdx].startMs
        val wordEnd = words.getOrNull(activeIdx + 1)?.startMs
            ?: nextLineTimeMs.coerceAtLeast(wordStart + 300L)
        val span = (wordEnd - wordStart).coerceAtLeast(120L).toFloat()
        val frac = ((positionMs - wordStart).toFloat() / span).coerceIn(0f, 1f)
        return activeIdx to frac
    }

    val wordTokens = tokenizeLyricWords(line.text).filter { it.isWord }
    if (wordTokens.isEmpty()) return 0 to 1f

    val rawDur = (nextLineTimeMs - line.timeMs).coerceAtLeast(300L)
    val singingDur = (rawDur * 0.85f).coerceAtMost(5500f).coerceAtLeast(250f)
    val overall = ((positionMs - line.timeMs).toFloat() / singingDur).coerceIn(0f, 1f)
    if (overall >= 1f) {
        return wordTokens.lastIndex to 1f
    }
    if (overall <= 0f) {
        return 0 to 0f
    }

    val weights = FloatArray(wordTokens.size) { idx ->
        (wordTokens[idx].text.length.coerceAtLeast(1) + 0.5f)
    }
    val totalWeight = weights.sum().coerceAtLeast(1f)
    val targetWeight = overall * totalWeight
    var acc = 0f
    for (i in wordTokens.indices) {
        val w = weights[i]
        if (targetWeight <= acc + w || i == wordTokens.lastIndex) {
            val frac = ((targetWeight - acc) / w).coerceIn(0f, 1f)
            return i to frac
        }
        acc += w
    }
    return wordTokens.lastIndex to 1f
}

internal fun computeLyricLineBlurDp(
    distance: Int,
    blurLevel: LyricsBlurLevel,
    isManualBrowsing: Boolean,
    isSynced: Boolean
): Float {
    if (isManualBrowsing || !isSynced || blurLevel == LyricsBlurLevel.OFF) return 0f
    val baseDp = when (kotlin.math.abs(distance)) {
        0 -> 0f
        1 -> 1.5f
        else -> 3.0f
    }
    return baseDp * blurLevel.multiplier
}

internal fun formatPlayerClock(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullscreenPlayerOverlay(
    isOpen: Boolean,
    context: Context,
    track: NowPlayingData,
    artworkBitmap: Bitmap?,
    livingPalette: LivingPaletteState,
    styleConfig: PlayerStyleConfig,
    backgroundVibrancy: BackgroundVibrancy = BackgroundVibrancy.BALANCE,
    backgroundVibrancyFloat: Float = backgroundVibrancy.toFloatValue(),
    lyricsState: PlayerLyricsUiState,
    preferredLyricsProvider: String,
    syncOffsetMs: Int,
    artworkDebugStatus: String,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekToRawMs: (Long) -> Unit,
    onSeekByDelta: (Long) -> Unit,
    onSyncOffsetChange: (Int) -> Unit,
    onUpdateStyle: ((PlayerStyleConfig) -> PlayerStyleConfig) -> Unit,
    onBackgroundVibrancyChange: (BackgroundVibrancy) -> Unit = {},
    onBackgroundVibrancyFloatChange: (Float) -> Unit = { onBackgroundVibrancyChange(BackgroundVibrancy.fromFloat(it)) },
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
            backgroundVibrancyFloat = backgroundVibrancyFloat,
            lyricsState = lyricsState,
            preferredLyricsProvider = preferredLyricsProvider,
            syncOffsetMs = syncOffsetMs,
            artworkDebugStatus = artworkDebugStatus,
            onDismiss = onDismiss,
            onTogglePlayPause = onTogglePlayPause,
            onSkipNext = onSkipNext,
            onSkipPrevious = onSkipPrevious,
            onSeekToRawMs = onSeekToRawMs,
            onSeekByDelta = onSeekByDelta,
            onSyncOffsetChange = onSyncOffsetChange,
            onUpdateStyle = onUpdateStyle,
            onBackgroundVibrancyFloatChange = onBackgroundVibrancyFloatChange,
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
    backgroundVibrancyFloat: Float,
    lyricsState: PlayerLyricsUiState,
    preferredLyricsProvider: String,
    syncOffsetMs: Int,
    artworkDebugStatus: String,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekToRawMs: (Long) -> Unit,
    onSeekByDelta: (Long) -> Unit,
    onSyncOffsetChange: (Int) -> Unit,
    onUpdateStyle: ((PlayerStyleConfig) -> PlayerStyleConfig) -> Unit,
    onBackgroundVibrancyFloatChange: (Float) -> Unit,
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
                track = track,
                artworkImage = validBitmap,
                resolvedAppName = resolvedApp?.displayName ?: "Clawd Bridge",
                resolvedAppIcon = resolvedApp?.icon,
                accentColor = effectiveAccent,
                onDismiss = onDismiss,
                onHeaderTap = {
                    if (isLyricsMode) isLyricsMode = false
                },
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
                            onOpenProviderMenu = { showOverflowSheet = true }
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
                            onSyncOffsetChange = onSyncOffsetChange,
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
                        }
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
                        }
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
                        onOpenInfo = { showInfoSheet = true }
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
            backgroundVibrancyFloat = backgroundVibrancyFloat,
            accentColor = effectiveAccent,
            onUpdateStyle = onUpdateStyle,
            onBackgroundVibrancyFloatChange = onBackgroundVibrancyFloatChange,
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
    artworkImage: androidx.compose.ui.graphics.ImageBitmap?,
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
            } else if (livingPalette.backgroundStyle == com.example.state.BackgroundStyle.BLUR) {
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
            } else if (livingPalette.backgroundStyle == com.example.state.BackgroundStyle.PURE_BLACK ||
                (livingPalette.backgroundStyle == com.example.state.BackgroundStyle.MESH_SILK && !isLyricsMode)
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
    track: NowPlayingData,
    artworkImage: androidx.compose.ui.graphics.ImageBitmap?,
    resolvedAppName: String,
    resolvedAppIcon: androidx.compose.ui.graphics.ImageBitmap?,
    accentColor: Color,
    onDismiss: () -> Unit,
    onHeaderTap: () -> Unit,
    onToggleFocusMode: () -> Unit,
    onOpenMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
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
                tint = TextPrimary,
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
                        .background(NestedSurface),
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
                            tint = accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title.ifBlank { "Без названия" },
                        style = MaterialTheme.typography.titleSmall.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist.ifBlank { resolvedAppName },
                        style = MaterialTheme.typography.labelSmall.copy(color = TextMuted),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = NestedSurface,
                border = BorderStroke(0.5.dp, SpecularStroke)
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
                            tint = accentColor,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = resolvedAppName,
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = TextSecondary,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
                    tint = if (isFocusMode) accentColor else TextSecondary,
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
                    tint = TextPrimary
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerOverflowOptionsSheet(
    accentColor: Color,
    preferredProvider: String,
    isFocusMode: Boolean,
    candidateCount: Int,
    hasLoadedResult: Boolean,
    onDismiss: () -> Unit,
    onOpenStyleSheet: () -> Unit,
    onOpenVariantsSheet: () -> Unit,
    onRefreshLyrics: () -> Unit,
    onToggleFocusMode: () -> Unit,
    onSelectProvider: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SheetSurface,
        scrimColor = SheetScrim,
        dragHandle = { BottomSheetDefaults.DragHandle(color = TextMuted.copy(alpha = 0.5f)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Параметры плеера",
                style = MaterialTheme.typography.titleLarge.copy(color = TextPrimary)
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF1C2029),
                border = BorderStroke(0.5.dp, SpecularStroke),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    SheetOptionRow(
                        icon = Icons.Default.Palette,
                        title = "Настройки стиля",
                        subtitle = "Обложка, фон, выравнивание, волна",
                        tint = accentColor,
                        onClick = onOpenStyleSheet
                    )
                    if (hasLoadedResult) {
                        HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)
                        SheetOptionRow(
                            icon = Icons.Default.Lyrics,
                            title = "Варианты текста ($candidateCount)",
                            subtitle = if (candidateCount > 0) {
                                "Переключить версию (синхронизируется с /lyrics)"
                            } else {
                                "Статус источников по последнему поиску"
                            },
                            tint = if (candidateCount > 1) accentColor else TextSecondary,
                            onClick = onOpenVariantsSheet,
                            modifier = Modifier.testTag("lyrics_variants_option")
                        )
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)
                    SheetOptionRow(
                        icon = Icons.Default.Refresh,
                        title = "Обновить текст трека",
                        subtitle = "Принудительно перепроверить источники",
                        tint = TextSecondary,
                        onClick = onRefreshLyrics
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)
                    SheetOptionRow(
                        icon = Icons.Default.CenterFocusStrong,
                        title = if (isFocusMode) "Выйти из режима экрана" else "Настольный режим (экран не гаснет)",
                        subtitle = if (isFocusMode) "Вернуть элементы управления" else "Скрыть кнопки и не выключать дисплей",
                        tint = if (isFocusMode) accentColor else TextSecondary,
                        onClick = onToggleFocusMode
                    )
                }
            }

            Text(
                text = "Источник текста",
                style = MaterialTheme.typography.labelMedium.copy(color = TextMuted)
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF1C2029),
                border = BorderStroke(0.5.dp, SpecularStroke),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    LYRICS_PROVIDERS.forEachIndexed { idx, (id, label) ->
                        val isSelected = preferredProvider == id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectProvider(id) }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = if (isSelected) accentColor else TextPrimary,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Выбран",
                                    tint = accentColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (idx < LYRICS_PROVIDERS.lastIndex) {
                            HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun LyricsVariantsBottomSheet(
    result: LyricsResult,
    trackDurationMs: Long,
    accentColor: Color,
    onSelectCandidate: (LyricsCandidate) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val trackDurationSec = if (trackDurationMs > 0L) (trackDurationMs / 1000L).toInt() else 0

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SheetSurface,
        scrimColor = SheetScrim,
        dragHandle = { BottomSheetDefaults.DragHandle(color = TextMuted.copy(alpha = 0.5f)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Варианты текста (${result.candidates.size})",
                style = MaterialTheme.typography.titleLarge.copy(color = TextPrimary)
            )
            Text(
                text = "Выбранный вариант также отдаётся плагину через /lyrics до смены трека.",
                style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
            )

            if (result.candidates.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF1C2029),
                    border = BorderStroke(0.5.dp, SpecularStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Подходящих вариантов не найдено.",
                        modifier = Modifier.padding(14.dp),
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    result.candidates.forEach { cand ->
                        val isSelected = cand.id == result.selectedCandidateId
                        val syncBadge = when (cand.syncMode) {
                            LyricsSyncMode.WORD_SYNCED -> "Пословный"
                            LyricsSyncMode.LINE_SYNCED -> "LRC"
                            LyricsSyncMode.UNSYNCED -> "Текст"
                        }
                        val durLabel = buildString {
                            if (cand.durationSec > 0) {
                                append(formatPlayerClock(cand.durationSec * 1000L))
                                if (trackDurationSec > 0) {
                                    val delta = cand.durationSec - trackDurationSec
                                    val sign = if (delta >= 0) "+" else ""
                                    append(" (Δ $sign${delta}с)")
                                }
                            } else {
                                append("без длит.")
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSelected) accentColor.copy(alpha = 0.14f) else Color(0xFF1C2029),
                            border = BorderStroke(
                                0.75.dp,
                                if (isSelected) accentColor.copy(alpha = 0.50f) else SpecularStroke
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onSelectCandidate(cand) }
                                .testTag("lyrics_variant_${cand.source}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = NestedSurface
                                        ) {
                                            Text(
                                                text = formatLyricsSourceLabel(cand.source),
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    color = accentColor,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = NestedSurface
                                        ) {
                                            Text(
                                                text = syncBadge,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    color = TextSecondary
                                                )
                                            )
                                        }
                                        Text(
                                            text = durLabel,
                                            style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                                                fontFamily = JetBrainsMonoFontFamily,
                                                color = TextMuted
                                            )
                                        )
                                    }
                                    Text(
                                        text = "${cand.title} — ${cand.artist}",
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            color = TextPrimary,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Активный вариант",
                                        tint = accentColor,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (result.providerStatuses.isNotEmpty()) {
                HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)
                Text(
                    text = "Ответы источников",
                    style = MaterialTheme.typography.labelMedium.copy(color = TextMuted)
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    result.providerStatuses.forEach { (provider, status) ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFF1C2029),
                            border = BorderStroke(0.5.dp, SpecularStroke)
                        ) {
                            Text(
                                text = "$provider: $status",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = TextSecondary
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary, fontWeight = FontWeight.Medium)
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
            )
        }
    }
}

@Composable
private fun PlayerCoverStage(
    context: Context,
    track: NowPlayingData,
    artworkImage: androidx.compose.ui.graphics.ImageBitmap?,
    livingPalette: LivingPaletteState,
    effectiveAccent: Color,
    styleConfig: PlayerStyleConfig,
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
                        color = TextPrimary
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
                        color = NestedSurface,
                        border = BorderStroke(0.5.dp, SpecularStroke)
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.2fx", track.playbackSpeed),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                color = effectiveAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                    }
                }
            }

            Text(
                text = track.artist.ifBlank { "Неизвестный артист" },
                style = MaterialTheme.typography.titleMedium.copy(
                    color = effectiveAccent.copy(alpha = 0.92f),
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
                    style = MaterialTheme.typography.bodySmall.copy(color = TextMuted),
                    textAlign = textAlign,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlayerLyricsStage(
    context: Context,
    track: NowPlayingData,
    shownPositionMsState: State<Long>,
    effectiveAccent: Color,
    livingPalette: LivingPaletteState,
    styleConfig: PlayerStyleConfig,
    resolvedLyricsPalette: ResolvedLyricsPalette,
    lyricsState: PlayerLyricsUiState,
    onSeekToDisplayMs: (Long) -> Unit,
    onRefreshLyrics: () -> Unit,
    onOpenProviderMenu: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        when (lyricsState) {
            is PlayerLyricsUiState.Idle,
            is PlayerLyricsUiState.Loading -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    WaveLoadingDots(
                        color = effectiveAccent,
                        timeSecondsState = livingPalette.uiTimeSecondsState,
                        modifier = Modifier.size(width = 36.dp, height = 22.dp)
                    )
                    Text(
                        text = "Поиск текста трека...",
                        style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary)
                    )
                }
            }

            is PlayerLyricsUiState.Error -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lyrics,
                        contentDescription = null,
                        tint = SemanticCoral,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = lyricsState.message,
                        style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary),
                        textAlign = TextAlign.Center
                    )
                    GraphiteGlassButton(onClick = onRefreshLyrics) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Повторить")
                    }
                }
            }

            is PlayerLyricsUiState.Loaded -> {
                val res = lyricsState.result
                if (!res.found) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lyrics,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(42.dp)
                        )
                        Text(
                            text = "Текст для этого трека не найден",
                            style = MaterialTheme.typography.titleMedium.copy(
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            ),
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Можно попробовать выбрать другой источник через меню ⋮",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextMuted),
                            textAlign = TextAlign.Center
                        )
                        if (res.providerStatuses.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = NestedSurface,
                                border = BorderStroke(0.5.dp, SpecularStroke),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    res.providerStatuses.forEach { (provider, status) ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = provider,
                                                style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                                            )
                                            Text(
                                                text = status,
                                                style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    color = if (status.contains("403") || status.contains("429") || status.contains("Cooldown") || status.contains("Exception")) {
                                                        SemanticCoral
                                                    } else {
                                                        TextSecondary
                                                    }
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GraphiteGlassButton(onClick = onRefreshLyrics) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Искать снова")
                            }
                            GraphiteGlassButton(onClick = onOpenProviderMenu) {
                                Text("Источник")
                            }
                        }
                    }
                } else if (res.syncMode != LyricsSyncMode.UNSYNCED && res.lines.isNotEmpty()) {
                    val listState = rememberLazyListState()
                    var viewportHeightPx by remember { mutableIntStateOf(0) }
                    val effectivePosMsState = remember(track.durationMs) {
                        derivedStateOf {
                            val raw = shownPositionMsState.value
                            if (track.durationMs > 0L) raw.coerceIn(0L, track.durationMs) else raw.coerceAtLeast(0L)
                        }
                    }
                    val activeIndex by remember(res.lines) {
                        derivedStateOf {
                            findActiveLyricsLineIndex(res.lines, effectivePosMsState.value)
                        }
                    }
                    val canScrollForward by remember {
                        derivedStateOf { listState.canScrollForward }
                    }
                    var lastUserDragMs by remember { mutableLongStateOf(0L) }
                    var isUserDragging by remember { mutableStateOf(false) }
                    var isManualBrowseCooldown by remember { mutableStateOf(false) }
                    var isAutoScrolling by remember { mutableStateOf(false) }

                    LaunchedEffect(lastUserDragMs, isUserDragging) {
                        if (isUserDragging) {
                            isManualBrowseCooldown = true
                        } else if (lastUserDragMs > 0L) {
                            isManualBrowseCooldown = true
                            val elapsed = (SystemClock.uptimeMillis() - lastUserDragMs).coerceAtLeast(0L)
                            val remaining = (3000L - elapsed).coerceAtLeast(0L)
                            if (remaining > 0L) {
                                delay(remaining)
                            }
                            isManualBrowseCooldown = false
                        } else {
                            isManualBrowseCooldown = false
                        }
                    }

                    val isManualClearView = isUserDragging ||
                        isManualBrowseCooldown ||
                        (listState.isScrollInProgress && !isAutoScrolling)

                    LaunchedEffect(listState) {
                        listState.interactionSource.interactions.collect { interaction ->
                            when (interaction) {
                                is DragInteraction.Start -> {
                                    isUserDragging = true
                                    lastUserDragMs = SystemClock.uptimeMillis()
                                }
                                is DragInteraction.Stop,
                                is DragInteraction.Cancel -> {
                                    isUserDragging = false
                                    lastUserDragMs = SystemClock.uptimeMillis()
                                }
                            }
                        }
                    }

                    LaunchedEffect(activeIndex, res.lines, viewportHeightPx) {
                        if (activeIndex >= 0) {
                            val now = SystemClock.uptimeMillis()
                            if (now - lastUserDragMs > 3000L && !isUserDragging) {
                                isAutoScrolling = true
                                try {
                                    runCatching {
                                        val targetTopPx = if (viewportHeightPx > 0) {
                                            (viewportHeightPx * 0.30f).roundToInt()
                                        } else {
                                            0
                                        }
                                        val visibleItem = listState.layoutInfo.visibleItemsInfo
                                            .firstOrNull { it.index == activeIndex }
                                        withContext(FixedMotionScale) {
                                            if (visibleItem != null && viewportHeightPx > 0) {
                                                val delta = (visibleItem.offset - targetTopPx).toFloat()
                                                if (abs(delta) > 1.5f) {
                                                    listState.animateScrollBy(
                                                        value = delta,
                                                        animationSpec = tween(
                                                            durationMillis = 480,
                                                            easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
                                                        )
                                                    )
                                                }
                                            } else {
                                                listState.animateScrollToItem(
                                                    index = activeIndex,
                                                    scrollOffset = -targetTopPx
                                                )
                                            }
                                        }
                                    }
                                } finally {
                                    isAutoScrolling = false
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .onSizeChanged { viewportHeightPx = it.height }
                    ) {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(top = 48.dp, bottom = 140.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .clipToBounds()
                                .testTag("synced_lyrics_list")
                        ) {
                            itemsIndexed(
                                items = res.lines,
                                key = { idx, line -> "${idx}_${line.timeMs}" }
                            ) { index, line ->
                                val interlude = remember(res.lines, index) {
                                    LyricsCatalogResolver.computeInterludeBefore(res.lines, index)
                                }
                                if (interlude != null) {
                                    InterludeDotsIndicator(
                                        interlude = interlude,
                                        shownPositionMsState = effectivePosMsState,
                                        timeSecondsState = livingPalette.uiTimeSecondsState,
                                        accentColor = effectiveAccent
                                    )
                                }

                                val nextLineTimeMs = remember(res.lines, index, track.durationMs) {
                                    res.lines.getOrNull(index + 1)?.timeMs
                                        ?: (track.durationMs.takeIf { it > line.timeMs } ?: (line.timeMs + 5_500L))
                                }
                                val isActive = index == activeIndex
                                val hasActiveLine = activeIndex >= 0
                                val isBeforeActive = hasActiveLine && index < activeIndex
                                val distanceBucket = if (activeIndex < 0) {
                                    2
                                } else {
                                    kotlin.math.abs(index - activeIndex).coerceAtMost(3)
                                }
                                val onSeekToLine = remember(line.timeMs) {
                                    {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSeekToDisplayMs(line.timeMs)
                                        lastUserDragMs = 0L
                                    }
                                }
                                val onCopyQuote = remember(line.text, track.artist) {
                                    {
                                        val quote = if (track.artist.isNotBlank()) {
                                            "«${line.text}» — ${track.artist}"
                                        } else {
                                            "«${line.text}»"
                                        }
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("Lyric Quote", quote))
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        Toast.makeText(context, "Цитата скопирована", Toast.LENGTH_SHORT).show()
                                    }
                                }

                                SyncedLyricLineRow(
                                    line = line,
                                    isActive = isActive,
                                    hasActiveLine = hasActiveLine,
                                    isBeforeActive = isBeforeActive,
                                    distanceBucket = distanceBucket,
                                    nextLineTimeMs = nextLineTimeMs,
                                    trackDurationMs = track.durationMs,
                                    isUserScrolling = isManualClearView,
                                    styleConfig = styleConfig,
                                    resolvedPalette = resolvedLyricsPalette,
                                    effectivePosMsState = effectivePosMsState,
                                    timeSecondsState = livingPalette.uiTimeSecondsState,
                                    onSeekToLine = onSeekToLine,
                                    onCopyQuote = onCopyQuote
                                )
                            }

                            item {
                                LyricsProviderFooter(
                                    source = res.source,
                                    syncLabel = if (res.syncMode == LyricsSyncMode.WORD_SYNCED) {
                                        "Пословный текст • Долгое нажатие — копировать"
                                    } else {
                                        "Синхронный текст • Долгое нажатие — копировать"
                                    },
                                    accentColor = effectiveAccent,
                                    onOpenProviderMenu = onOpenProviderMenu
                                )
                            }
                        }

                        // "Jump back to current line" helper shown ONLY when user manually scrolled away from active line
                        val isActiveScrolledAway by remember(activeIndex) {
                            derivedStateOf {
                                val visibleItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIndex }
                                val targetTop = (viewportHeightPx * 0.30f).toInt()
                                activeIndex >= 0 && (
                                    visibleItem == null ||
                                        kotlin.math.abs(visibleItem.offset - targetTop) > (viewportHeightPx * 0.28f).toInt().coerceAtLeast(120)
                                    )
                            }
                        }
                        val showResumeAutoScroll by remember(activeIndex) {
                            derivedStateOf {
                                activeIndex >= 0 &&
                                    lastUserDragMs > 0L &&
                                    isActiveScrolledAway &&
                                    (SystemClock.uptimeMillis() - lastUserDragMs <= 6000L)
                            }
                        }
                        if (showResumeAutoScroll) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = SheetSurface,
                                border = BorderStroke(0.75.dp, SpecularStroke),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 12.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        lastUserDragMs = 0L
                                        scope.launch {
                                            val targetOffset = if (viewportHeightPx > 0) {
                                                -(viewportHeightPx * 0.30f).toInt()
                                            } else 0
                                            kotlinx.coroutines.withContext(FixedMotionScale) {
                                                listState.animateScrollToItem(activeIndex.coerceAtLeast(0), targetOffset)
                                            }
                                        }
                                    }
                            ) {
                                Text(
                                    text = "К текущей строке",
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = effectiveAccent,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                            }
                        }
                    }
                } else {
                    // Honest Unsynced Lyrics UI (top frosted banner + crisp >=0.85 alpha + provider footer)
                    val unsyncedScrollState = rememberScrollState()
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .clipToBounds()
                            .verticalScroll(unsyncedScrollState)
                            .padding(start = 6.dp, end = 6.dp, top = 48.dp, bottom = 140.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = NestedSurface,
                            border = BorderStroke(0.75.dp, SpecularStroke),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("unsynced_lyrics_banner")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Info,
                                        contentDescription = null,
                                        tint = SemanticAmber,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Текст не синхронизирован с песней",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            color = TextPrimary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    )
                                }
                                Text(
                                    text = "Источник: ${formatLyricsSourceLabel(res.source)} • Прокручивайте вручную",
                                    style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = SecondaryGlass,
                                        border = BorderStroke(0.5.dp, SpecularStroke),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable(onClick = onRefreshLyrics)
                                    ) {
                                        Text(
                                            text = "Проверить таймкоды",
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                color = effectiveAccent,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = SecondaryGlass,
                                        border = BorderStroke(0.5.dp, SpecularStroke),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable(onClick = onOpenProviderMenu)
                                    ) {
                                        Text(
                                            text = "Другой источник",
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                color = TextSecondary,
                                                fontWeight = FontWeight.Medium
                                            )
                                        )
                                    }
                                }
                            }
                        }

                        val plainFontSp = (styleConfig.lyricsTextSize.fontSp - 1).coerceAtLeast(18).sp
                        val plainLineHeightSp = (styleConfig.lyricsTextSize.lineHeightSp + 4).sp
                        val plainAlign = if (styleConfig.lyricsTextAlign == LyricsTextAlign.CENTER) {
                            TextAlign.Center
                        } else {
                            TextAlign.Start
                        }
                        val plainGradientPainter = rememberLyricsGradientPainter(
                            palette = resolvedLyricsPalette,
                            shimmerEnabled = styleConfig.lyricsGradientShimmerEnabled,
                            shimmerSpeed = styleConfig.lyricsGradientSpeed,
                            timeSecondsState = livingPalette.uiTimeSecondsState,
                            isActive = styleConfig.lyricsGradientShimmerEnabled
                        )
                        val plainUsesOffscreenShimmer = plainGradientPainter.shimmerEnabled
                        val plainStaticBrush = if (!plainUsesOffscreenShimmer) plainGradientPainter.staticTextBrush else null
                        val plainTextModifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                            .let { m ->
                                if (plainUsesOffscreenShimmer) {
                                    m.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                        .drawWithContent {
                                            drawContent()
                                            with(plainGradientPainter) {
                                                drawTextGradientFill(BlendMode.SrcIn)
                                            }
                                        }
                                } else {
                                    m
                                }
                            }
                        val plainBaseStyle = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = plainFontSp,
                            lineHeight = plainLineHeightSp,
                            fontWeight = FontWeight.Medium
                        )
                        val plainStyledText = when {
                            plainUsesOffscreenShimmer -> plainBaseStyle.copy(color = Color.White.copy(alpha = 0.92f))
                            plainStaticBrush != null -> plainBaseStyle.copy(brush = plainStaticBrush, alpha = 0.92f)
                            else -> plainBaseStyle.copy(color = resolvedLyricsPalette.primaryColor.copy(alpha = 0.92f))
                        }
                        Text(
                            text = res.plainLyrics,
                            textAlign = plainAlign,
                            style = plainStyledText,
                            modifier = plainTextModifier
                        )

                        LyricsProviderFooter(
                            source = res.source,
                            syncLabel = "Обычный текст (без таймкодов)",
                            accentColor = effectiveAccent,
                            onOpenProviderMenu = onOpenProviderMenu
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricsProviderFooter(
    source: String,
    syncLabel: String,
    accentColor: Color,
    onOpenProviderMenu: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = "Источник: ${formatLyricsSourceLabel(source)}",
                style = MaterialTheme.typography.labelMedium.copy(
                    color = TextSecondary,
                    fontWeight = FontWeight.SemiBold
                )
            )
            Text(
                text = syncLabel,
                style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
            )
        }
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = SecondaryGlass,
            border = BorderStroke(0.5.dp, SpecularStroke),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(999.dp))
                .clickable(onClick = onOpenProviderMenu)
                .testTag("lyrics_footer_provider_button")
        ) {
            Text(
                text = "Сменить источник",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelSmall.copy(
                    color = accentColor,
                    fontWeight = FontWeight.SemiBold
                )
            )
        }
    }
}

@Composable
private fun InterludeDotsIndicator(
    interlude: LyricsInterlude,
    shownPositionMsState: State<Long>,
    timeSecondsState: State<Float>,
    accentColor: Color
) {
    val isActive by remember(interlude) {
        derivedStateOf {
            val pos = shownPositionMsState.value
            pos in interlude.startMs until interlude.endMs
        }
    }
    AnimatedVisibility(visible = isActive) {
        Row(
            modifier = Modifier
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (i in 0 until 3) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .graphicsLayer {
                            val pos = shownPositionMsState.value
                            val span = (interlude.endMs - interlude.startMs).coerceAtLeast(1L).toFloat()
                            val overall = ((pos - interlude.startMs) / span).coerceIn(0f, 1f)
                            val pulse = 0.55f + 0.45f * ((sin(timeSecondsState.value * 4.2f + i * 1.1f) + 1f) * 0.5f)
                            val activeDot = if (overall >= i / 3f) 1.15f else 0.85f
                            scaleX = pulse * activeDot
                            scaleY = pulse * activeDot
                            alpha = if (overall >= i / 3f) 0.95f else 0.42f
                        }
                        .clip(CircleShape)
                        .background(accentColor)
                )
            }
        }
    }
}

private val FixedMotionScale = object : MotionDurationScale {
    override val scaleFactor: Float = 1f
}

internal data class LyricGlowPresetSpec(
    val enabled: Boolean,
    val primaryBlurDp: Float,
    val primaryAlpha: Float,
    val secondaryBlurDp: Float,
    val secondaryAlpha: Float,
    val fallbackBlurPx: Float,
    val fallbackAlpha: Float
)

internal fun computeLyricGlowSpec(glowLevel: LyricsGlowLevel): LyricGlowPresetSpec = when (glowLevel) {
    LyricsGlowLevel.OFF -> LyricGlowPresetSpec(
        enabled = false,
        primaryBlurDp = 0f,
        primaryAlpha = 0f,
        secondaryBlurDp = 0f,
        secondaryAlpha = 0f,
        fallbackBlurPx = 0f,
        fallbackAlpha = 0f
    )
    LyricsGlowLevel.SOFT -> LyricGlowPresetSpec(
        enabled = true,
        primaryBlurDp = 7.2f,
        primaryAlpha = 0.24f,
        secondaryBlurDp = 0f,
        secondaryAlpha = 0f,
        fallbackBlurPx = 8f,
        fallbackAlpha = 0.16f
    )
    LyricsGlowLevel.BRIGHT -> LyricGlowPresetSpec(
        enabled = true,
        primaryBlurDp = 5.5f,
        primaryAlpha = 0.20f,
        secondaryBlurDp = 9.8f,
        secondaryAlpha = 0.24f,
        fallbackBlurPx = 12f,
        fallbackAlpha = 0.22f
    )
}

internal data class LyricSweepSegment(
    val wordOrdinal: Int,
    val startMs: Long,
    val endMs: Long,
    val charStart: Float,
    val charEnd: Float
)

internal data class LyricSweepSchedule(
    val startMs: Long,
    val endMs: Long,
    val textLength: Int,
    val durationMs: Long,
    val segments: List<LyricSweepSegment>,
    val wordTimingByOrdinal: Map<Int, LyricSweepSegment>
) {
    fun evalContinuousProgress(positionMs: Long): Float {
        if (textLength <= 0) return 0f
        val clampedPos = if (durationMs > 0L) positionMs.coerceIn(0L, durationMs) else positionMs.coerceAtLeast(0L)
        val effStart = segments.firstOrNull()?.startMs ?: startMs
        val effEnd = segments.lastOrNull()?.endMs ?: endMs
        val span = (effEnd - effStart).coerceAtLeast(250L).toFloat()
        return ((clampedPos - effStart).toFloat() / span).coerceIn(0f, 1f)
    }

    fun evalCharCursor(positionMs: Long): Float {
        if (textLength <= 0) return 0f
        val clampedPos = if (durationMs > 0L) positionMs.coerceIn(0L, durationMs) else positionMs.coerceAtLeast(0L)
        if (segments.isEmpty()) {
            val span = (endMs - startMs).coerceAtLeast(250L).toFloat()
            val t = ((clampedPos - startMs).toFloat() / span).coerceIn(0f, 1f)
            return textLength.toFloat() * t
        }
        if (clampedPos <= segments.first().startMs) return 0f
        if (clampedPos >= segments.last().endMs) return textLength.toFloat()
        for (i in segments.indices) {
            val seg = segments[i]
            if (clampedPos <= seg.startMs) {
                return if (i > 0) segments[i - 1].charEnd else seg.charStart
            }
            if (clampedPos <= seg.endMs) {
                val span = (seg.endMs - seg.startMs).coerceAtLeast(1L).toFloat()
                val frac = ((clampedPos - seg.startMs).toFloat() / span).coerceIn(0f, 1f)
                return seg.charStart + (seg.charEnd - seg.charStart) * frac
            }
        }
        return textLength.toFloat()
    }

    fun evalWordProgress(wordOrdinal: Int, positionMs: Long): Float {
        if (wordOrdinal < 0) return 1f
        val seg = wordTimingByOrdinal[wordOrdinal] ?: return 1f
        val clampedPos = if (durationMs > 0L) positionMs.coerceIn(0L, durationMs) else positionMs.coerceAtLeast(0L)
        val totalSpan = (endMs - startMs).coerceAtLeast(250L).toFloat()
        val progress = ((clampedPos - startMs).toFloat() / totalSpan).coerceIn(0f, 1f)
        val startFrac = ((seg.startMs - startMs).toFloat() / totalSpan).coerceIn(0f, 0.96f)
        val endFrac = ((seg.endMs - startMs).toFloat() / totalSpan).coerceIn(startFrac + 0.03f, 1f)
        return smoothstepHighlight(startFrac - 0.04f, endFrac, progress)
    }
}

internal fun buildLyricSweepSchedule(
    line: LyricsLine,
    nextLineTimeMs: Long,
    durationMs: Long = 0L
): LyricSweepSchedule {
    val text = line.text
    val textLen = text.length
    val rawDur = (nextLineTimeMs - line.timeMs).coerceAtLeast(300L)
    val singingDur = (rawDur * 0.85f).coerceAtMost(5500f).coerceAtLeast(250f)

    if (line.words.isNotEmpty() && textLen > 0) {
        val words = line.words
        val effectiveEndMs = maxOf(
            line.timeMs + singingDur.toLong(),
            words.last().startMs + 250L
        ).coerceAtMost(nextLineTimeMs.coerceAtLeast(line.timeMs + 300L))
        val segments = ArrayList<LyricSweepSegment>(words.size)
        val byOrdinal = HashMap<Int, LyricSweepSegment>(words.size)
        var charCursor = 0
        for (i in words.indices) {
            val w = words[i]
            val wStart = w.startMs
            val wEnd = (words.getOrNull(i + 1)?.startMs ?: effectiveEndMs).coerceAtLeast(wStart + 25L)
            val trimmed = w.text.trim()
            val segStartChar = charCursor.toFloat()
            val nextCursor = if (trimmed.isNotEmpty()) {
                val foundIdx = text.indexOf(trimmed, startIndex = charCursor, ignoreCase = true)
                if (foundIdx >= 0) {
                    (foundIdx + trimmed.length).coerceIn(charCursor, textLen)
                } else {
                    (((i + 1).toFloat() / words.size.toFloat()) * textLen.toFloat()).toInt().coerceIn(charCursor, textLen)
                }
            } else {
                (charCursor + w.text.length).coerceIn(charCursor, textLen)
            }
            val segEndChar = if (i == words.lastIndex) textLen.toFloat() else nextCursor.toFloat()
            charCursor = nextCursor
            val seg = LyricSweepSegment(
                wordOrdinal = i,
                startMs = wStart,
                endMs = wEnd,
                charStart = segStartChar,
                charEnd = segEndChar.coerceAtLeast(segStartChar)
            )
            segments += seg
            byOrdinal[i] = seg
        }
        return LyricSweepSchedule(
            startMs = line.timeMs,
            endMs = effectiveEndMs,
            textLength = textLen,
            durationMs = durationMs,
            segments = segments,
            wordTimingByOrdinal = byOrdinal
        )
    }

    val tokens = tokenizeLyricWords(text)
    val wordTokens = tokens.filter { it.isWord }
    val endMs = line.timeMs + singingDur.toLong()
    if (wordTokens.isEmpty() || textLen == 0) {
        return LyricSweepSchedule(
            startMs = line.timeMs,
            endMs = endMs,
            textLength = textLen,
            durationMs = durationMs,
            segments = emptyList(),
            wordTimingByOrdinal = emptyMap()
        )
    }

    val totalWeight = wordTokens.sumOf { (it.text.length.coerceAtLeast(1) + 0.5).toDouble() }.toFloat().coerceAtLeast(1f)
    val segments = ArrayList<LyricSweepSegment>(wordTokens.size)
    val byOrdinal = HashMap<Int, LyricSweepSegment>(wordTokens.size)
    var accWeight = 0f
    var textOffset = 0
    var segStartChar = 0f
    for (tok in tokens) {
        val tokEnd = (textOffset + tok.text.length).coerceAtMost(textLen)
        if (tok.isWord) {
            val weight = tok.text.length.coerceAtLeast(1) + 0.5f
            val sMs = line.timeMs + (singingDur * (accWeight / totalWeight)).toLong()
            accWeight += weight
            val eMs = (line.timeMs + (singingDur * (accWeight / totalWeight)).toLong()).coerceAtLeast(sMs + 25L)
            val isLastWord = tok.wordOrdinal == wordTokens.last().wordOrdinal
            val segEndChar = if (isLastWord) textLen.toFloat() else tokEnd.toFloat()
            val seg = LyricSweepSegment(
                wordOrdinal = tok.wordOrdinal,
                startMs = sMs,
                endMs = eMs,
                charStart = segStartChar,
                charEnd = segEndChar.coerceAtLeast(segStartChar)
            )
            segments += seg
            byOrdinal[tok.wordOrdinal] = seg
            segStartChar = segEndChar
        }
        textOffset = tokEnd
    }
    return LyricSweepSchedule(
        startMs = line.timeMs,
        endMs = endMs,
        textLength = textLen,
        durationMs = durationMs,
        segments = segments,
        wordTimingByOrdinal = byOrdinal
    )
}

/**
 * Zero-allocation reusable horizontal sweep & glint shader cache updated strictly via
 * [android.graphics.Shader.setLocalMatrix] during draw phase.
 */
private class SweepMaskShaderCache {
    private val maskMatrix = Matrix()
    private var cachedSungArgb = 0
    private var cachedUnsungArgb = 0
    private var cachedHalfFeather = -1f
    private var maskShader: LinearGradient? = null
    private var maskBrush: ShaderBrush? = null

    private val glintMatrix = Matrix()
    private var cachedGlintArgb = 0
    private var cachedGlintHalf = -1f
    private var glintShader: LinearGradient? = null
    private var glintBrush: ShaderBrush? = null

    fun obtainMaskBrush(
        sungArgb: Int,
        unsungArgb: Int,
        halfFeather: Float,
        edgeX: Float,
        isRtl: Boolean
    ): ShaderBrush {
        var shader = maskShader
        var brush = maskBrush
        if (shader == null || brush == null ||
            sungArgb != cachedSungArgb ||
            unsungArgb != cachedUnsungArgb ||
            abs(halfFeather - cachedHalfFeather) > 0.5f
        ) {
            shader = LinearGradient(
                -halfFeather,
                0f,
                halfFeather,
                0f,
                intArrayOf(sungArgb, unsungArgb),
                null,
                AndroidShader.TileMode.CLAMP
            )
            brush = ShaderBrush(shader)
            cachedSungArgb = sungArgb
            cachedUnsungArgb = unsungArgb
            cachedHalfFeather = halfFeather
            maskShader = shader
            maskBrush = brush
        }
        maskMatrix.reset()
        if (isRtl) {
            maskMatrix.setScale(-1f, 1f)
            maskMatrix.postTranslate(edgeX, 0f)
        } else {
            maskMatrix.setTranslate(edgeX, 0f)
        }
        shader.setLocalMatrix(maskMatrix)
        return brush
    }

    fun obtainGlintBrush(
        glintArgb: Int,
        halfSpan: Float,
        edgeX: Float
    ): ShaderBrush {
        var shader = glintShader
        var brush = glintBrush
        if (shader == null || brush == null ||
            glintArgb != cachedGlintArgb ||
            abs(halfSpan - cachedGlintHalf) > 0.5f
        ) {
            shader = LinearGradient(
                -halfSpan,
                0f,
                halfSpan,
                0f,
                intArrayOf(0, glintArgb, 0),
                null,
                AndroidShader.TileMode.CLAMP
            )
            brush = ShaderBrush(shader)
            cachedGlintArgb = glintArgb
            cachedGlintHalf = halfSpan
            glintShader = shader
            glintBrush = brush
        }
        glintMatrix.setTranslate(edgeX, 0f)
        shader.setLocalMatrix(glintMatrix)
        return brush
    }
}

private class LetterCascadeVisualLine(
    val top: Float,
    val bottom: Float,
    val startOffset: Int,
    val endOffset: Int,
    val isRtl: Boolean,
    val cellLefts: FloatArray,
    val cellRights: FloatArray
)

private class LetterCascadeGeometry(
    val charCount: Int,
    val lines: Array<LetterCascadeVisualLine>
) {
    companion object {
        fun fromLayout(layout: TextLayoutResult, widthPx: Float, heightPx: Float): LetterCascadeGeometry {
            val len = layout.layoutInput.text.length
            val lineCount = layout.lineCount
            if (len <= 0 || lineCount <= 0) return LetterCascadeGeometry(len, emptyArray())
            val lines = Array(lineCount) { visLine ->
                val top = if (visLine == 0) 0f else layout.getLineTop(visLine)
                val bottom = if (visLine == lineCount - 1) heightPx else layout.getLineBottom(visLine)
                val startOffset = layout.getLineStart(visLine).coerceIn(0, len)
                val endOffset = layout.getLineEnd(visLine, visibleEnd = true).coerceIn(startOffset, len)
                val count = (endOffset - startOffset).coerceAtLeast(0)
                val isRtl = layout.getParagraphDirection(visLine) == ResolvedTextDirection.Rtl
                val lefts = FloatArray(count)
                val rights = FloatArray(count)
                if (count > 0) {
                    var cursorEdge = if (isRtl) widthPx else 0f
                    for (idx in 0 until count) {
                        val charIdx = startOffset + idx
                        val box = layout.getBoundingBox(charIdx)
                        val nextBox = if (charIdx + 1 < endOffset) layout.getBoundingBox(charIdx + 1) else null
                        if (isRtl) {
                            val cellR = cursorEdge
                            val cellL = if (nextBox == null) 0f else ((box.left + nextBox.right) * 0.5f).coerceIn(0f, cellR)
                            lefts[idx] = cellL
                            rights[idx] = cellR
                            cursorEdge = cellL
                        } else {
                            val cellL = cursorEdge
                            val cellR = if (nextBox == null) widthPx else ((box.right + nextBox.left) * 0.5f).coerceIn(cellL, widthPx)
                            lefts[idx] = cellL
                            rights[idx] = cellR
                            cursorEdge = cellR
                        }
                    }
                }
                LetterCascadeVisualLine(
                    top = top,
                    bottom = bottom,
                    startOffset = startOffset,
                    endOffset = endOffset,
                    isRtl = isRtl,
                    cellLefts = lefts,
                    cellRights = rights
                )
            }
            return LetterCascadeGeometry(len, lines)
        }
    }
}

private class WordSliceRect(
    val wordOrdinal: Int,
    val clipLeft: Float,
    val clipTop: Float,
    val clipRight: Float,
    val clipBottom: Float,
    val pivotX: Float,
    val pivotY: Float
)

private class WordCascadeGeometry(
    val slices: Array<WordSliceRect>
) {
    companion object {
        fun fromLayout(
            layout: TextLayoutResult,
            line: LyricsLine,
            widthPx: Float,
            heightPx: Float
        ): WordCascadeGeometry {
            val text = layout.layoutInput.text.text
            val textLen = text.length
            val lineCount = layout.lineCount
            if (textLen <= 0 || lineCount <= 0) return WordCascadeGeometry(emptyArray())

            data class CharWordSpan(val start: Int, val end: Int, val wordOrdinal: Int)
            val spans = ArrayList<CharWordSpan>(16)

            if (line.words.isNotEmpty()) {
                var cursor = 0
                val words = line.words
                for (i in words.indices) {
                    val trimmed = words[i].text.trim()
                    if (trimmed.isEmpty()) continue
                    val idx = text.indexOf(trimmed, startIndex = cursor, ignoreCase = true)
                    val s = if (idx >= 0) idx else cursor.coerceAtMost(textLen)
                    var e = if (idx >= 0) (idx + trimmed.length).coerceAtMost(textLen) else textLen
                    while (e < textLen && !text[e].isWhitespace() && (i == words.lastIndex || text.indexOf(words[i + 1].text.trim(), startIndex = e, ignoreCase = true) > e)) {
                        // Include attached trailing punctuation before next space/word
                        if (text[e].isLetterOrDigit()) break
                        e++
                    }
                    if (e > s) {
                        spans += CharWordSpan(s, e, i)
                    }
                    cursor = e
                }
            } else {
                val tokens = tokenizeLyricWords(text)
                var pos = 0
                for (tok in tokens) {
                    val tokEnd = (pos + tok.text.length).coerceAtMost(textLen)
                    if (tok.isWord && tokEnd > pos) {
                        spans += CharWordSpan(pos, tokEnd, tok.wordOrdinal)
                    } else if (!tok.isWord && tok.text.any { !it.isWhitespace() } && spans.isNotEmpty()) {
                        val last = spans.removeAt(spans.lastIndex)
                        spans += last.copy(end = tokEnd)
                    }
                    pos = tokEnd
                }
            }

            if (spans.isEmpty()) return WordCascadeGeometry(emptyArray())

            val result = ArrayList<WordSliceRect>(spans.size)
            for (span in spans) {
                for (visLine in 0 until lineCount) {
                    val lineStart = layout.getLineStart(visLine).coerceIn(0, textLen)
                    val lineEnd = layout.getLineEnd(visLine, visibleEnd = true).coerceIn(lineStart, textLen)
                    val s = max(span.start, lineStart)
                    val e = min(span.end, lineEnd)
                    if (e <= s) continue

                    var minL = Float.POSITIVE_INFINITY
                    var maxR = Float.NEGATIVE_INFINITY
                    for (c in s until e) {
                        val box = layout.getBoundingBox(c)
                        if (box.right > box.left) {
                            if (box.left < minL) minL = box.left
                            if (box.right > maxR) maxR = box.right
                        }
                    }
                    if (!minL.isFinite() || !maxR.isFinite()) continue
                    val lineTop = if (visLine == 0) 0f else layout.getLineTop(visLine)
                    val lineBottom = if (visLine == lineCount - 1) heightPx else layout.getLineBottom(visLine)
                    val clipL = (minL - 1.5f).coerceAtLeast(0f)
                    val clipR = (maxR + 1.5f).coerceAtMost(widthPx.coerceAtLeast(1f))
                    result += WordSliceRect(
                        wordOrdinal = span.wordOrdinal,
                        clipLeft = clipL,
                        clipTop = lineTop,
                        clipRight = clipR,
                        clipBottom = lineBottom,
                        pivotX = (minL + maxR) * 0.5f,
                        pivotY = (lineTop + lineBottom) * 0.5f
                    )
                }
            }
            return WordCascadeGeometry(result.toTypedArray())
        }
    }
}

private class PreBlurredGlowBitmap(
    val image: ImageBitmap,
    val unscaledPadPx: Float,
    val scale: Float,
    val textWidthPx: Float,
    val textHeightPx: Float
)

private class PreBlurredWordGlowBitmap(
    val slice: WordSliceRect,
    val bitmap: PreBlurredGlowBitmap
)

private val GLOW_BAYER_4X4 = floatArrayOf(
    0f / 16f, 8f / 16f, 2f / 16f, 10f / 16f,
    12f / 16f, 4f / 16f, 14f / 16f, 6f / 16f,
    3f / 16f, 11f / 16f, 1f / 16f, 9f / 16f,
    15f / 16f, 7f / 16f, 13f / 16f, 5f / 16f
)

internal data class GlowBitmapMetrics(
    val scale: Float,
    val radius: Int,
    val unscaledPadPx: Float,
    val bmpW: Int,
    val bmpH: Int
)

internal fun computeGlowBitmapMetrics(
    contentW: Float,
    contentH: Float,
    blurPx: Float
): GlowBitmapMetrics {
    var scale = 0.70f
    var sigmaBmp = (blurPx * scale).coerceAtLeast(1.5f)
    var radius = ((sqrt(3f * sigmaBmp * sigmaBmp + 1f) - 1f) * 0.5f).roundToInt().coerceIn(2, 30)
    var bmpPad = 4 * radius + 8
    var unscaledPad = bmpPad / scale
    val rawW = (contentW + unscaledPad * 2f) * scale
    val rawH = (contentH + unscaledPad * 2f) * scale
    if (rawW > 1280f || rawH > 840f) {
        val fitFactor = min(1280f / rawW, 840f / rawH).coerceIn(0.45f, 1f)
        scale *= fitFactor
        sigmaBmp = (blurPx * scale).coerceAtLeast(1.5f)
        radius = ((sqrt(3f * sigmaBmp * sigmaBmp + 1f) - 1f) * 0.5f).roundToInt().coerceIn(2, 30)
        bmpPad = 4 * radius + 8
        unscaledPad = bmpPad / scale
    }
    val bmpW = (ceil(contentW * scale).toInt() + bmpPad * 2).coerceIn(16, 1360)
    val bmpH = (ceil(contentH * scale).toInt() + bmpPad * 2).coerceIn(16, 920)
    return GlowBitmapMetrics(
        scale = scale,
        radius = radius,
        unscaledPadPx = unscaledPad,
        bmpW = bmpW,
        bmpH = bmpH
    )
}

private fun buildGlowLiftLut(boost: Float): FloatArray {
    val denom = 1f - exp(-boost)
    return FloatArray(256) { i ->
        val norm = i / 255f
        ((1f - exp(-norm * boost)) / denom) * 255f
    }
}

private val GLOW_LIFT_LUT_SOFT: FloatArray = buildGlowLiftLut(1.40f)
private val GLOW_LIFT_LUT_BRIGHT: FloatArray = buildGlowLiftLut(1.75f)

private fun sampleLiftLut(lut: FloatArray, raw0To255: Float): Float {
    val clamped = raw0To255.coerceIn(0f, 255f)
    val idx0 = clamped.toInt().coerceIn(0, 254)
    val frac = clamped - idx0
    return lut[idx0] + (lut[idx0 + 1] - lut[idx0]) * frac
}

/**
 * O(1)-per-pixel separable floating-point sliding-window box blur pass (used 4x to converge
 * to a smooth continuous Gaussian without integer truncation banding or edge clamping).
 */
internal fun boxBlurFloatChannelPass(
    src: FloatArray,
    dst: FloatArray,
    w: Int,
    h: Int,
    radius: Int
) {
    val invWindow = 1.0 / (radius * 2 + 1).toDouble()
    for (y in 0 until h) {
        val row = y * w
        var sum = 0.0
        for (kx in -radius..radius) {
            sum += src[row + kx.coerceIn(0, w - 1)].toDouble()
        }
        for (x in 0 until w) {
            dst[row + x] = (sum * invWindow).toFloat().coerceAtLeast(0f)
            val removeIdx = row + (x - radius).coerceIn(0, w - 1)
            val addIdx = row + (x + radius + 1).coerceIn(0, w - 1)
            sum += src[addIdx].toDouble() - src[removeIdx].toDouble()
        }
    }
    for (x in 0 until w) {
        var sum = 0.0
        for (ky in -radius..radius) {
            sum += dst[ky.coerceIn(0, h - 1) * w + x].toDouble()
        }
        for (y in 0 until h) {
            src[y * w + x] = (sum * invWindow).toFloat().coerceAtLeast(0f)
            val removeIdx = (y - radius).coerceIn(0, h - 1) * w + x
            val addIdx = (y + radius + 1).coerceIn(0, h - 1) * w + x
            sum += dst[addIdx].toDouble() - dst[removeIdx].toDouble()
        }
    }
}

private fun boxBlurFloatPremultipliedPass(
    srcA: FloatArray, srcR: FloatArray, srcG: FloatArray, srcB: FloatArray,
    dstA: FloatArray, dstR: FloatArray, dstG: FloatArray, dstB: FloatArray,
    w: Int,
    h: Int,
    radius: Int
) {
    val invWindow = 1.0 / (radius * 2 + 1).toDouble()
    for (y in 0 until h) {
        val row = y * w
        var sumA = 0.0
        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0
        for (kx in -radius..radius) {
            val idx = row + kx.coerceIn(0, w - 1)
            sumA += srcA[idx].toDouble()
            sumR += srcR[idx].toDouble()
            sumG += srcG[idx].toDouble()
            sumB += srcB[idx].toDouble()
        }
        for (x in 0 until w) {
            val outIdx = row + x
            dstA[outIdx] = (sumA * invWindow).toFloat().coerceAtLeast(0f)
            dstR[outIdx] = (sumR * invWindow).toFloat().coerceAtLeast(0f)
            dstG[outIdx] = (sumG * invWindow).toFloat().coerceAtLeast(0f)
            dstB[outIdx] = (sumB * invWindow).toFloat().coerceAtLeast(0f)

            val removeIdx = row + (x - radius).coerceIn(0, w - 1)
            val addIdx = row + (x + radius + 1).coerceIn(0, w - 1)
            sumA += srcA[addIdx].toDouble() - srcA[removeIdx].toDouble()
            sumR += srcR[addIdx].toDouble() - srcR[removeIdx].toDouble()
            sumG += srcG[addIdx].toDouble() - srcG[removeIdx].toDouble()
            sumB += srcB[addIdx].toDouble() - srcB[removeIdx].toDouble()
        }
    }
    for (x in 0 until w) {
        var sumA = 0.0
        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0
        for (ky in -radius..radius) {
            val idx = ky.coerceIn(0, h - 1) * w + x
            sumA += dstA[idx].toDouble()
            sumR += dstR[idx].toDouble()
            sumG += dstG[idx].toDouble()
            sumB += dstB[idx].toDouble()
        }
        for (y in 0 until h) {
            val outIdx = y * w + x
            srcA[outIdx] = (sumA * invWindow).toFloat().coerceAtLeast(0f)
            srcR[outIdx] = (sumR * invWindow).toFloat().coerceAtLeast(0f)
            srcG[outIdx] = (sumG * invWindow).toFloat().coerceAtLeast(0f)
            srcB[outIdx] = (sumB * invWindow).toFloat().coerceAtLeast(0f)

            val removeIdx = (y - radius).coerceIn(0, h - 1) * w + x
            val addIdx = (y + radius + 1).coerceIn(0, h - 1) * w + x
            sumA += dstA[addIdx].toDouble() - dstA[removeIdx].toDouble()
            sumR += dstR[addIdx].toDouble() - dstR[removeIdx].toDouble()
            sumG += dstG[addIdx].toDouble() - dstG[removeIdx].toDouble()
            sumB += dstB[addIdx].toDouble() - dstB[removeIdx].toDouble()
        }
    }
}

private fun blurWhiteBitmapAlphaGaussian(
    bitmap: Bitmap,
    pixels: IntArray,
    radius: Int,
    blurPx: Float
) {
    val bmpW = bitmap.width
    val bmpH = bitmap.height
    val count = bmpW * bmpH
    val srcA = FloatArray(count) { ((pixels[it] ushr 24) and 0xFF).toFloat() }
    val tmpA = FloatArray(count)
    repeat(4) {
        boxBlurFloatChannelPass(srcA, tmpA, bmpW, bmpH, radius)
    }

    val lut = if (blurPx >= 24f) GLOW_LIFT_LUT_BRIGHT else GLOW_LIFT_LUT_SOFT
    for (y in 0 until bmpH) {
        val bayerRow = (y and 3) shl 2
        val row = y * bmpW
        for (x in 0 until bmpW) {
            val raw = srcA[row + x]
            if (raw <= 0.002f) {
                pixels[row + x] = 0
            } else {
                val lifted = sampleLiftLut(lut, raw)
                val ditherScale = (lifted / 1.5f).coerceIn(0f, 1f)
                val dither = (GLOW_BAYER_4X4[bayerRow + (x and 3)] - 0.5f) * ditherScale
                val a = (lifted + dither).roundToInt().coerceIn(0, 255)
                pixels[row + x] = if (a == 0) 0 else (a shl 24) or 0x00FFFFFF
            }
        }
    }
    bitmap.setPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)
}

private class GlowBitmapSeed(
    val bitmap: Bitmap,
    val pixels: IntArray,
    val metrics: GlowBitmapMetrics,
    val textW: Float,
    val textH: Float,
    val blurPx: Float,
    val isColored: Boolean
)

private class WordGlowBitmapSeed(
    val slice: WordSliceRect,
    val seed: GlowBitmapSeed
)

private class GlowRenderAssets(
    val wordBitmaps: List<PreBlurredWordGlowBitmap>? = null,
    val whiteBitmap: PreBlurredGlowBitmap? = null,
    val coloredBitmap: PreBlurredGlowBitmap? = null
) {
    val maxUnscaledPadPx: Float
        get() = wordBitmaps?.firstOrNull()?.bitmap?.unscaledPadPx
            ?: coloredBitmap?.unscaledPadPx
            ?: whiteBitmap?.unscaledPadPx
            ?: 0f
}

private fun paintWhiteGlowSeed(
    layout: TextLayoutResult,
    blurPx: Float
): GlowBitmapSeed? {
    val textW = layout.size.width.toFloat()
    val textH = layout.size.height.toFloat()
    if (textW < 2f || textH < 2f) return null

    val metrics = computeGlowBitmapMetrics(textW, textH, blurPx)
    val bitmap = Bitmap.createBitmap(metrics.bmpW, metrics.bmpH, Bitmap.Config.ARGB_8888)
    val androidCanvas = android.graphics.Canvas(bitmap)
    val composeCanvas = ComposeCanvas(androidCanvas)
    composeCanvas.save()
    composeCanvas.scale(metrics.scale, metrics.scale)
    composeCanvas.translate(metrics.unscaledPadPx, metrics.unscaledPadPx)
    layout.multiParagraph.paint(canvas = composeCanvas, color = Color.White)
    composeCanvas.restore()

    val pixels = IntArray(metrics.bmpW * metrics.bmpH)
    bitmap.getPixels(pixels, 0, metrics.bmpW, 0, 0, metrics.bmpW, metrics.bmpH)
    return GlowBitmapSeed(bitmap, pixels, metrics, textW, textH, blurPx, isColored = false)
}

private fun paintWordGlowSeeds(
    layout: TextLayoutResult,
    geometry: WordCascadeGeometry,
    blurPx: Float
): List<WordGlowBitmapSeed> {
    if (geometry.slices.isEmpty()) return emptyList()
    val seeds = ArrayList<WordGlowBitmapSeed>(geometry.slices.size)
    for (slice in geometry.slices) {
        val sliceW = (slice.clipRight - slice.clipLeft).coerceAtLeast(2f)
        val sliceH = (slice.clipBottom - slice.clipTop).coerceAtLeast(2f)
        val metrics = computeGlowBitmapMetrics(sliceW, sliceH, blurPx)
        val bitmap = Bitmap.createBitmap(metrics.bmpW, metrics.bmpH, Bitmap.Config.ARGB_8888)
        val androidCanvas = android.graphics.Canvas(bitmap)
        val composeCanvas = ComposeCanvas(androidCanvas)
        composeCanvas.save()
        composeCanvas.scale(metrics.scale, metrics.scale)
        composeCanvas.translate(metrics.unscaledPadPx - slice.clipLeft, metrics.unscaledPadPx - slice.clipTop)
        composeCanvas.clipRect(slice.clipLeft, slice.clipTop, slice.clipRight, slice.clipBottom)
        layout.multiParagraph.paint(canvas = composeCanvas, color = Color.White)
        composeCanvas.restore()

        val pixels = IntArray(metrics.bmpW * metrics.bmpH)
        bitmap.getPixels(pixels, 0, metrics.bmpW, 0, 0, metrics.bmpW, metrics.bmpH)
        seeds += WordGlowBitmapSeed(
            slice = slice,
            seed = GlowBitmapSeed(bitmap, pixels, metrics, sliceW, sliceH, blurPx, isColored = false)
        )
    }
    return seeds
}

private fun paintColoredGlowSeed(
    layout: TextLayoutResult,
    blurPx: Float,
    glowColors: List<Color>
): GlowBitmapSeed? {
    val textW = layout.size.width.toFloat()
    val textH = layout.size.height.toFloat()
    if (textW < 2f || textH < 2f) return null

    val metrics = computeGlowBitmapMetrics(textW, textH, blurPx)
    val bitmap = Bitmap.createBitmap(metrics.bmpW, metrics.bmpH, Bitmap.Config.ARGB_8888)
    val androidCanvas = android.graphics.Canvas(bitmap)
    val composeCanvas = ComposeCanvas(androidCanvas)
    composeCanvas.save()
    composeCanvas.scale(metrics.scale, metrics.scale)
    composeCanvas.translate(metrics.unscaledPadPx, metrics.unscaledPadPx)
    if (glowColors.size >= 2) {
        val brush = Brush.horizontalGradient(
            colors = glowColors,
            startX = 0f,
            endX = textW.coerceAtLeast(1f)
        )
        layout.multiParagraph.paint(canvas = composeCanvas, brush = brush)
    } else {
        layout.multiParagraph.paint(canvas = composeCanvas, color = glowColors.firstOrNull() ?: Color.White)
    }
    composeCanvas.restore()

    val pixels = IntArray(metrics.bmpW * metrics.bmpH)
    bitmap.getPixels(pixels, 0, metrics.bmpW, 0, 0, metrics.bmpW, metrics.bmpH)
    return GlowBitmapSeed(bitmap, pixels, metrics, textW, textH, blurPx, isColored = true)
}

private fun finishGlowSeedBlur(seed: GlowBitmapSeed): PreBlurredGlowBitmap {
    val metrics = seed.metrics
    val pixels = seed.pixels
    if (!seed.isColored) {
        blurWhiteBitmapAlphaGaussian(seed.bitmap, pixels, metrics.radius, seed.blurPx)
    } else {
        val count = metrics.bmpW * metrics.bmpH
        val srcA = FloatArray(count)
        val srcR = FloatArray(count)
        val srcG = FloatArray(count)
        val srcB = FloatArray(count)
        for (i in 0 until count) {
            val px = pixels[i]
            val a = (px ushr 24) and 0xFF
            if (a > 0) {
                val af = a.toFloat()
                val alphaFrac = af / 255f
                srcA[i] = af
                srcR[i] = ((px ushr 16) and 0xFF) * alphaFrac
                srcG[i] = ((px ushr 8) and 0xFF) * alphaFrac
                srcB[i] = (px and 0xFF) * alphaFrac
            }
        }
        val dstA = FloatArray(count)
        val dstR = FloatArray(count)
        val dstG = FloatArray(count)
        val dstB = FloatArray(count)
        repeat(4) {
            boxBlurFloatPremultipliedPass(srcA, srcR, srcG, srcB, dstA, dstR, dstG, dstB, metrics.bmpW, metrics.bmpH, metrics.radius)
        }
        val lut = if (seed.blurPx >= 24f) GLOW_LIFT_LUT_BRIGHT else GLOW_LIFT_LUT_SOFT
        for (y in 0 until metrics.bmpH) {
            val bayerRow = (y and 3) shl 2
            val row = y * metrics.bmpW
            for (x in 0 until metrics.bmpW) {
                val idx = row + x
                val aRaw = srcA[idx]
                if (aRaw <= 0.002f) {
                    pixels[idx] = 0
                } else {
                    val invA = 1f / aRaw
                    val r01 = (srcR[idx] * invA).coerceIn(0f, 255f)
                    val g01 = (srcG[idx] * invA).coerceIn(0f, 255f)
                    val b01 = (srcB[idx] * invA).coerceIn(0f, 255f)
                    val lifted = sampleLiftLut(lut, aRaw)
                    val ditherScale = (lifted / 1.5f).coerceIn(0f, 1f)
                    val dither = (GLOW_BAYER_4X4[bayerRow + (x and 3)] - 0.5f) * ditherScale
                    val a = (lifted + dither).roundToInt().coerceIn(0, 255)
                    if (a == 0) {
                        pixels[idx] = 0
                    } else {
                        val r = r01.roundToInt().coerceIn(0, 255)
                        val g = g01.roundToInt().coerceIn(0, 255)
                        val b = b01.roundToInt().coerceIn(0, 255)
                        pixels[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }
        }
        seed.bitmap.setPixels(pixels, 0, metrics.bmpW, 0, 0, metrics.bmpW, metrics.bmpH)
    }

    return PreBlurredGlowBitmap(
        image = seed.bitmap.asImageBitmap(),
        unscaledPadPx = metrics.unscaledPadPx,
        scale = metrics.scale,
        textWidthPx = seed.textW,
        textHeightPx = seed.textH
    )
}

/**
 * True continuous horizontal light sweep across visual lines (pixel-proportional, zero glyph jumps,
 * zero per-frame Shader/Brush allocations).
 */
private fun DrawScope.drawKaraokeBeamSweepMask(
    textLayout: TextLayoutResult,
    continuousProgress: Float,
    sungAlpha: Float,
    unsungAlpha: Float,
    featherPx: Float,
    glintColor: Color,
    shaderCache: SweepMaskShaderCache,
    padLeftPx: Float = 0f,
    padTopPx: Float = 0f
) {
    val len = textLayout.layoutInput.text.length
    val lineCount = textLayout.lineCount
    if (len <= 0 || lineCount <= 0) return

    if (continuousProgress <= 0.0005f) {
        drawRect(color = Color.Black.copy(alpha = unsungAlpha.coerceIn(0f, 1f)), blendMode = BlendMode.DstIn)
        return
    }
    if (continuousProgress >= 0.9995f) {
        drawRect(color = Color.Black.copy(alpha = sungAlpha.coerceIn(0f, 1f)), blendMode = BlendMode.DstIn)
        return
    }

    var totalLineWidth = 0f
    for (v in 0 until lineCount) {
        val lw = (textLayout.getLineRight(v) - textLayout.getLineLeft(v)).coerceAtLeast(1f)
        totalLineWidth += lw
    }
    val beamPx = (continuousProgress.coerceIn(0f, 1f) * totalLineWidth.coerceAtLeast(1f))
    val halfFeather = (featherPx * 0.5f).coerceAtLeast(6f)
    val sungMask = Color.Black.copy(alpha = sungAlpha.coerceIn(0f, 1f))
    val unsungMask = Color.Black.copy(alpha = unsungAlpha.coerceIn(0f, 1f))
    val sungArgb = sungMask.toArgb()
    val unsungArgb = unsungMask.toArgb()
    val glintArgb = glintColor.toArgb()

    var accWidth = 0f
    for (visLine in 0 until lineCount) {
        val top = if (visLine == 0) 0f else padTopPx + textLayout.getLineTop(visLine)
        val bottom = if (visLine == lineCount - 1) size.height else padTopPx + textLayout.getLineBottom(visLine)
        val bandHeight = (bottom - top).coerceAtLeast(0f)
        if (bandHeight <= 0f) continue

        val lineLeft = padLeftPx + textLayout.getLineLeft(visLine)
        val lineRight = padLeftPx + textLayout.getLineRight(visLine)
        val lineW = (lineRight - lineLeft).coerceAtLeast(1f)
        val lineStartPx = accWidth
        val lineEndPx = accWidth + lineW
        accWidth = lineEndPx

        when {
            beamPx >= lineEndPx -> {
                drawRect(
                    color = sungMask,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, bandHeight),
                    blendMode = BlendMode.DstIn
                )
            }
            beamPx <= lineStartPx -> {
                drawRect(
                    color = unsungMask,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, bandHeight),
                    blendMode = BlendMode.DstIn
                )
            }
            else -> {
                val localFrac = ((beamPx - lineStartPx) / lineW).coerceIn(0f, 1f)
                val isRtl = textLayout.getParagraphDirection(visLine) == ResolvedTextDirection.Rtl
                val edgeX = if (isRtl) {
                    lineRight - lineW * localFrac
                } else {
                    lineLeft + lineW * localFrac
                }

                if (glintColor.alpha > 0.01f) {
                    val glintBrush = shaderCache.obtainGlintBrush(
                        glintArgb = glintArgb,
                        halfSpan = halfFeather * 1.1f,
                        edgeX = edgeX
                    )
                    drawRect(
                        brush = glintBrush,
                        topLeft = Offset(0f, top),
                        size = Size(size.width, bandHeight),
                        blendMode = BlendMode.SrcAtop
                    )
                }

                val maskBrush = shaderCache.obtainMaskBrush(
                    sungArgb = sungArgb,
                    unsungArgb = unsungArgb,
                    halfFeather = halfFeather,
                    edgeX = edgeX,
                    isRtl = isRtl
                )
                drawRect(
                    brush = maskBrush,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, bandHeight),
                    blendMode = BlendMode.DstIn
                )
            }
        }
    }
}

/**
 * Optimized sequential letter-by-letter cascade reveal using precomputed glyph cell intervals
 * with O(1) prefix & suffix batching (issues only ~4-6 draw calls instead of 60+ per frame).
 */
private fun ContentDrawScope.drawLetterCascadeMask(
    geometry: LetterCascadeGeometry,
    charCursor: Float,
    sungAlpha: Float,
    unsungAlpha: Float,
    highlightColor: Color
) {
    val len = geometry.charCount
    val lines = geometry.lines
    if (len <= 0 || lines.isEmpty()) return

    if (charCursor <= 0.001f) {
        drawRect(color = Color.Black.copy(alpha = unsungAlpha.coerceIn(0f, 1f)), blendMode = BlendMode.DstIn)
        return
    }
    if (charCursor >= len.toFloat() - 0.001f) {
        drawRect(color = Color.Black.copy(alpha = sungAlpha.coerceIn(0f, 1f)), blendMode = BlendMode.DstIn)
        return
    }

    val cascadeWidth = 2.6f
    val sungMask = Color.Black.copy(alpha = sungAlpha.coerceIn(0f, 1f))
    val unsungMask = Color.Black.copy(alpha = unsungAlpha.coerceIn(0f, 1f))

    for (lineGeom in lines) {
        val top = lineGeom.top
        val bottom = if (lineGeom === lines.last()) size.height else lineGeom.bottom
        val bandHeight = (bottom - top).coerceAtLeast(0f)
        if (bandHeight <= 0f) continue

        val startOffset = lineGeom.startOffset
        val endOffset = lineGeom.endOffset
        val lefts = lineGeom.cellLefts
        val rights = lineGeom.cellRights
        val count = lefts.size
        if (endOffset <= startOffset || count == 0) {
            drawRect(
                color = unsungMask,
                topLeft = Offset(0f, top),
                size = Size(size.width, bandHeight),
                blendMode = BlendMode.DstIn
            )
            continue
        }

        val lastCharProgress = ((charCursor - (endOffset - 1).toFloat()) / cascadeWidth + 0.5f).coerceIn(0f, 1f)
        val firstCharProgress = ((charCursor - startOffset.toFloat()) / cascadeWidth + 0.5f).coerceIn(0f, 1f)

        if (lastCharProgress >= 0.999f) {
            drawRect(
                color = sungMask,
                topLeft = Offset(0f, top),
                size = Size(size.width, bandHeight),
                blendMode = BlendMode.DstIn
            )
            continue
        }
        if (firstCharProgress <= 0.001f) {
            drawRect(
                color = unsungMask,
                topLeft = Offset(0f, top),
                size = Size(size.width, bandHeight),
                blendMode = BlendMode.DstIn
            )
            continue
        }

        // Batch fully completed prefix & fully unreached suffix into 2 single drawRect calls
        val firstTransIdx = (((charCursor - 0.499f * cascadeWidth) - startOffset).toInt() + 1).coerceIn(0, count)
        val lastTransIdx = (((charCursor + 0.499f * cascadeWidth) - startOffset).toInt()).coerceIn(-1, count - 1)

        if (firstTransIdx > 0) {
            if (lineGeom.isRtl) {
                val pLeft = rights[firstTransIdx - 1]
                val pWidth = (size.width - pLeft).coerceAtLeast(0f)
                if (pWidth > 0.1f) {
                    drawRect(
                        color = sungMask,
                        topLeft = Offset(pLeft, top),
                        size = Size(pWidth, bandHeight),
                        blendMode = BlendMode.DstIn
                    )
                }
            } else {
                val pRight = rights[firstTransIdx - 1]
                if (pRight > 0.1f) {
                    drawRect(
                        color = sungMask,
                        topLeft = Offset(0f, top),
                        size = Size(pRight, bandHeight),
                        blendMode = BlendMode.DstIn
                    )
                }
            }
        }

        val suffixStart = max(lastTransIdx + 1, firstTransIdx)
        if (suffixStart < count) {
            if (lineGeom.isRtl) {
                val sRight = rights[suffixStart]
                if (sRight > 0.1f) {
                    drawRect(
                        color = unsungMask,
                        topLeft = Offset(0f, top),
                        size = Size(sRight, bandHeight),
                        blendMode = BlendMode.DstIn
                    )
                }
            } else {
                val sLeft = lefts[suffixStart]
                val sWidth = (size.width - sLeft).coerceAtLeast(0f)
                if (sWidth > 0.1f) {
                    drawRect(
                        color = unsungMask,
                        topLeft = Offset(sLeft, top),
                        size = Size(sWidth, bandHeight),
                        blendMode = BlendMode.DstIn
                    )
                }
            }
        }

        val transStart = firstTransIdx
        val transEnd = min(lastTransIdx, count - 1)
        for (idx in transStart..transEnd) {
            val cellLeft = lefts[idx]
            val cellWidth = rights[idx] - cellLeft
            if (cellWidth <= 0.1f) continue

            val charIndex = startOffset + idx
            val rawT = ((charCursor - charIndex.toFloat()) / cascadeWidth + 0.5f).coerceIn(0f, 1f)
            val smoothT = rawT * rawT * (3f - 2f * rawT)

            if (highlightColor.alpha > 0.01f && smoothT in 0.04f..0.94f) {
                val spark = sin(smoothT * PI.toFloat()).coerceIn(0f, 1f) * 0.28f
                drawRect(
                    color = highlightColor.copy(alpha = (highlightColor.alpha * spark).coerceIn(0f, 1f)),
                    topLeft = Offset(cellLeft, top),
                    size = Size(cellWidth, bandHeight),
                    blendMode = BlendMode.SrcAtop
                )
            }

            val charAlpha = (unsungAlpha + (sungAlpha - unsungAlpha) * smoothT).coerceIn(0f, 1f)
            drawRect(
                color = Color.Black.copy(alpha = charAlpha),
                topLeft = Offset(cellLeft, top),
                size = Size(cellWidth, bandHeight),
                blendMode = BlendMode.DstIn
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SyncedLyricLineRow(
    line: LyricsLine,
    isActive: Boolean,
    hasActiveLine: Boolean,
    isBeforeActive: Boolean,
    distanceBucket: Int,
    nextLineTimeMs: Long,
    trackDurationMs: Long,
    isUserScrolling: Boolean,
    styleConfig: PlayerStyleConfig,
    resolvedPalette: ResolvedLyricsPalette,
    effectivePosMsState: State<Long>,
    timeSecondsState: State<Float>,
    onSeekToLine: () -> Unit,
    onCopyQuote: () -> Unit
) {
    val animStyle = styleConfig.lyricsAnimationStyle
    val glowLevel = styleConfig.lyricsGlowLevel
    val glowSpec = remember(glowLevel) { computeLyricGlowSpec(glowLevel) }
    val isCentered = styleConfig.lyricsTextAlign == LyricsTextAlign.CENTER
    val textAlign = if (isCentered) TextAlign.Center else TextAlign.Start
    val fontSp = styleConfig.lyricsTextSize.fontSp.sp
    val lineHeightSp = styleConfig.lyricsTextSize.lineHeightSp.sp
    val density = LocalDensity.current

    // Only the single active line ever animates text gradient shimmer; inactive lines stay 100% static/cached.
    val gradientPainter = rememberLyricsGradientPainter(
        palette = resolvedPalette,
        shimmerEnabled = styleConfig.lyricsGradientShimmerEnabled,
        shimmerSpeed = styleConfig.lyricsGradientSpeed,
        timeSecondsState = timeSecondsState,
        isActive = isActive
    )

    val targetScale = when {
        isActive && (animStyle == LyricsAnimationStyle.KARAOKE_BEAM ||
            animStyle == LyricsAnimationStyle.BOUNCE ||
            animStyle == LyricsAnimationStyle.WORD_BY_WORD) -> 1.055f
        isActive -> 1.045f
        distanceBucket == 1 -> 0.97f
        distanceBucket == 2 -> 0.96f
        else -> 0.95f
    }

    // 120 FPS Optimization: discrete 2-tier static RenderEffect blur — zero per-frame blurDpAnim recompilation!
    val targetBlurDp = computeLyricLineBlurDp(
        distance = distanceBucket,
        blurLevel = styleConfig.lyricsBlurLevel,
        isManualBrowsing = isUserScrolling,
        isSynced = true
    )

    val rawInactiveAlpha = when {
        isUserScrolling -> if (isActive) 1.0f else maxOf(0.90f, resolvedPalette.inactiveMinAlpha)
        !hasActiveLine -> maxOf(0.65f, resolvedPalette.inactiveMinAlpha)
        isActive -> 1.0f
        animStyle == LyricsAnimationStyle.FLUID_WIPE && isBeforeActive -> when (distanceBucket) {
            1 -> 0.44f
            2 -> 0.34f
            else -> 0.26f
        }
        distanceBucket == 1 -> 0.58f
        distanceBucket == 2 -> 0.44f
        else -> 0.30f
    }
    val targetAlpha = if (isActive || isUserScrolling) {
        rawInactiveAlpha
    } else {
        val blurCompensation = if (targetBlurDp > 0.5f) 0.08f else 0f
        maxOf(rawInactiveAlpha, (resolvedPalette.inactiveMinAlpha + blurCompensation).coerceAtMost(0.72f))
    }

    val scaleAnim = remember { Animatable(targetScale) }
    val alphaAnim = remember { Animatable(targetAlpha) }
    val targetGlowFactor = if (isActive && glowSpec.enabled) 1f else 0f
    val glowFactorAnim = remember { Animatable(targetGlowFactor) }

    LaunchedEffect(targetScale, animStyle, isActive) {
        withContext(FixedMotionScale) {
            if (animStyle == LyricsAnimationStyle.SNAP) {
                scaleAnim.snapTo(targetScale)
            } else {
                val damping = if (animStyle == LyricsAnimationStyle.BOUNCE && isActive) {
                    Spring.DampingRatioLowBouncy
                } else {
                    Spring.DampingRatioNoBouncy
                }
                scaleAnim.animateTo(
                    targetValue = targetScale,
                    animationSpec = spring(
                        dampingRatio = damping,
                        stiffness = 240f
                    )
                )
            }
        }
    }
    LaunchedEffect(targetAlpha, animStyle) {
        withContext(FixedMotionScale) {
            if (animStyle == LyricsAnimationStyle.SNAP) {
                alphaAnim.snapTo(targetAlpha)
            } else {
                alphaAnim.animateTo(
                    targetValue = targetAlpha,
                    animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
                )
            }
        }
    }
    LaunchedEffect(targetGlowFactor, animStyle, glowLevel) {
        withContext(FixedMotionScale) {
            if (!glowSpec.enabled || animStyle == LyricsAnimationStyle.SNAP) {
                glowFactorAnim.snapTo(targetGlowFactor)
            } else {
                glowFactorAnim.animateTo(
                    targetValue = targetGlowFactor,
                    animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)
                )
            }
        }
    }

    val showGlowLayer by remember(isActive, glowLevel) {
        derivedStateOf {
            glowSpec.enabled && (isActive || glowFactorAnim.value > 0.005f)
        }
    }

    val schedule = remember(line, nextLineTimeMs, trackDurationMs) {
        buildLyricSweepSchedule(
            line = line,
            nextLineTimeMs = nextLineTimeMs,
            durationMs = trackDurationMs
        )
    }

    val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && styleConfig.lyricsBlurLevel != LyricsBlurLevel.OFF) {
        Modifier.blur(targetBlurDp.dp, BlurredEdgeTreatment.Unbounded)
    } else {
        Modifier
    }

    val rowInteractionSource = remember { MutableInteractionSource() }
    val rowBaseModifier = Modifier
        .fillMaxWidth()
        .graphicsLayer {
            scaleX = scaleAnim.value
            scaleY = scaleAnim.value
            if (!showGlowLayer) {
                alpha = alphaAnim.value
            }
            transformOrigin = TransformOrigin(if (isCentered) 0.5f else 0f, 0.5f)
        }
        .combinedClickable(
            interactionSource = rowInteractionSource,
            indication = null,
            onClick = onSeekToLine,
            onLongClick = onCopyQuote
        )
        .then(blurModifier)

    val useKaraokeSweep = isActive &&
        (animStyle == LyricsAnimationStyle.KARAOKE_BEAM || animStyle == LyricsAnimationStyle.FLUID_WIPE)
    val isWordSegmentedMode = animStyle == LyricsAnimationStyle.BOUNCE || animStyle == LyricsAnimationStyle.WORD_BY_WORD
    val isWordSegmentedActive = isActive && isWordSegmentedMode
    val isSweepMode = animStyle == LyricsAnimationStyle.KARAOKE_BEAM || animStyle == LyricsAnimationStyle.FLUID_WIPE
    val featherPx = remember(density) { with(density) { 28.dp.toPx() } }
    val padHorizontalPx = remember(density) { with(density) { 16.dp.toPx() } }
    val padVerticalPx = remember(density) { with(density) { 12.dp.toPx() } }

    // Consistent Bold weight keeps TextLayoutResult & row height 100% stable across line switches (zero reflow jump!)
    val textWeight = FontWeight.Bold
    val unsungAlpha = when (animStyle) {
        LyricsAnimationStyle.FLUID_WIPE -> 0.44f
        LyricsAnimationStyle.KARAOKE_BEAM -> 0.46f
        else -> 0.50f
    }
    var foregroundLayout by remember(line.text, fontSp, lineHeightSp, isCentered, textWeight) {
        mutableStateOf<TextLayoutResult?>(null)
    }
    val sweepShaderCache = remember { SweepMaskShaderCache() }
    val glowSweepShaderCache = remember { SweepMaskShaderCache() }
    val cachedLetterGeometry = remember(foregroundLayout, line.text, fontSp, lineHeightSp, isCentered, textWeight, animStyle, useKaraokeSweep) {
        val layout = foregroundLayout ?: return@remember null
        if (animStyle == LyricsAnimationStyle.FLUID_WIPE && useKaraokeSweep) {
            LetterCascadeGeometry.fromLayout(
                layout = layout,
                widthPx = layout.size.width.toFloat(),
                heightPx = layout.size.height.toFloat()
            )
        } else {
            null
        }
    }
    val prepareUpcomingWordGeom = isWordSegmentedMode && (isActive || (distanceBucket == 1 && !isBeforeActive))
    val cachedWordGeometry = remember(foregroundLayout, line, animStyle, prepareUpcomingWordGeom) {
        val layout = foregroundLayout ?: return@remember null
        if (prepareUpcomingWordGeom) {
            WordCascadeGeometry.fromLayout(
                layout = layout,
                line = line,
                widthPx = layout.size.width.toFloat(),
                heightPx = layout.size.height.toFloat()
            )
        } else {
            null
        }
    }

    val effectiveBlurDp = maxOf(glowSpec.primaryBlurDp, glowSpec.secondaryBlurDp)
    val effectiveGlowAlpha = if (glowSpec.secondaryAlpha > 0f) {
        (glowSpec.primaryAlpha + glowSpec.secondaryAlpha * 0.85f).coerceAtMost(0.42f)
    } else {
        (glowSpec.primaryAlpha * 1.15f).coerceAtMost(0.32f)
    }
    val effectiveGlowBlurPx = remember(density, effectiveBlurDp) {
        with(density) { effectiveBlurDp.dp.toPx() }
    }
    val glowColors = resolvedPalette.glowColors
    val isSingleGlowColor = glowColors.size <= 1
    val shouldPrepareGlow = glowSpec.enabled &&
        effectiveGlowBlurPx > 0.5f &&
        (isActive || (distanceBucket == 1 && !isBeforeActive && !isUserScrolling))

    var glowAssets by remember { mutableStateOf<GlowRenderAssets?>(null) }

    // Paint quick unblurred seed on Main (<0.3ms) then run 4-pass float Gaussian blur on Dispatchers.Default (0ms UI freeze!)
    LaunchedEffect(
        shouldPrepareGlow,
        foregroundLayout,
        cachedWordGeometry,
        effectiveGlowBlurPx,
        glowColors,
        isSingleGlowColor,
        isWordSegmentedMode,
        isSweepMode,
        glowLevel
    ) {
        if (!shouldPrepareGlow) {
            if (!showGlowLayer) {
                glowAssets = null
            }
            return@LaunchedEffect
        }
        val layout = foregroundLayout ?: return@LaunchedEffect
        if (isWordSegmentedMode) {
            val geom = cachedWordGeometry ?: return@LaunchedEffect
            val seeds = paintWordGlowSeeds(layout = layout, geometry = geom, blurPx = effectiveGlowBlurPx)
            val built = withContext(Dispatchers.Default) {
                seeds.map { ws ->
                    PreBlurredWordGlowBitmap(
                        slice = ws.slice,
                        bitmap = finishGlowSeedBlur(ws.seed)
                    )
                }
            }
            glowAssets = GlowRenderAssets(wordBitmaps = built)
        } else if (isSingleGlowColor || isSweepMode) {
            val seed = paintWhiteGlowSeed(layout = layout, blurPx = effectiveGlowBlurPx) ?: return@LaunchedEffect
            val built = withContext(Dispatchers.Default) {
                finishGlowSeedBlur(seed)
            }
            glowAssets = GlowRenderAssets(whiteBitmap = built)
        } else {
            val seed = paintColoredGlowSeed(layout = layout, blurPx = effectiveGlowBlurPx, glowColors = glowColors) ?: return@LaunchedEffect
            val built = withContext(Dispatchers.Default) {
                finishGlowSeedBlur(seed)
            }
            glowAssets = GlowRenderAssets(coloredBitmap = built)
        }
    }

    // Release cached bitmap once outgoing fade-out finishes
    LaunchedEffect(showGlowLayer, shouldPrepareGlow) {
        if (!showGlowLayer && !shouldPrepareGlow && glowAssets != null) {
            glowAssets = null
        }
    }

    val glowGradientPainter = rememberLyricsGradientPainter(
        palette = remember(glowColors, resolvedPalette) {
            resolvedPalette.copy(colors = glowColors, primaryColor = glowColors.firstOrNull() ?: resolvedPalette.glowColor)
        },
        shimmerEnabled = isActive && styleConfig.lyricsGradientShimmerEnabled && glowColors.size >= 2,
        shimmerSpeed = styleConfig.lyricsGradientSpeed,
        timeSecondsState = timeSecondsState,
        isActive = isActive
    )

    // Offscreen FBO ONLY when line needs animated sweep OR animated shimmer OR multi-stop gradient inside word-segmented pass!
    val needsOffscreenForeground = useKaraokeSweep ||
        gradientPainter.shimmerEnabled ||
        (isWordSegmentedActive && gradientPainter.requiresShaderFill)
    val staticTextBrush = if (!needsOffscreenForeground && isActive) gradientPainter.staticTextBrush else null
    val beamGlintColor = remember(resolvedPalette.isDarkText, resolvedPalette.glowColor) {
        if (resolvedPalette.isDarkText) {
            resolvedPalette.glowColor.copy(alpha = 0.22f)
        } else {
            Color.White.copy(alpha = 0.24f)
        }
    }
    val isKineticBounce = animStyle == LyricsAnimationStyle.BOUNCE
    val activeGlowAssets = glowAssets
    val glowOutsetPx = remember(activeGlowAssets) {
        ceil(activeGlowAssets?.maxUnscaledPadPx ?: 0f).toInt().coerceAtLeast(0)
    }

    Box(modifier = rowBaseModifier) {
        if (showGlowLayer && activeGlowAssets != null && (
                !activeGlowAssets.wordBitmaps.isNullOrEmpty() ||
                    activeGlowAssets.whiteBitmap != null ||
                    activeGlowAssets.coloredBitmap != null
                )
        ) {
            val wordGlowBitmaps = activeGlowAssets.wordBitmaps
            val whiteGlowBitmap = activeGlowAssets.whiteBitmap
            val coloredGradientGlowBitmap = activeGlowAssets.coloredBitmap
            val glowNeedsOffscreen = useKaraokeSweep ||
                (!isSingleGlowColor && (!wordGlowBitmaps.isNullOrEmpty() || glowGradientPainter.shimmerEnabled))
            // Outset Canvas beyond row bounds without altering LazyColumn item size so Offscreen FBO never clips glow into a rectangle
            val glowCanvasModifier = Modifier
                .matchParentSize()
                .layout { measurable, constraints ->
                    val extra = glowOutsetPx
                    val expandedW = (constraints.maxWidth + extra * 2).coerceAtLeast(1)
                    val expandedH = (constraints.maxHeight + extra * 2).coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(expandedW, expandedH))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place(-extra, -extra)
                    }
                }
                .let { m ->
                    if (glowNeedsOffscreen) {
                        m.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    } else {
                        m
                    }
                }
            androidx.compose.foundation.Canvas(modifier = glowCanvasModifier) {
                val glowAlpha = (effectiveGlowAlpha * resolvedPalette.glowAlphaMultiplier * glowFactorAnim.value * alphaAnim.value).coerceIn(0f, 1f)
                if (glowAlpha <= 0.004f) return@Canvas
                val layout = foregroundLayout ?: return@Canvas
                val outsetF = glowOutsetPx.toFloat()
                val textOriginX = outsetF + padHorizontalPx
                val textOriginY = outsetF + padVerticalPx

                if (!wordGlowBitmaps.isNullOrEmpty()) {
                    val pos = effectivePosMsState.value
                    for (wg in wordGlowBitmaps) {
                        val p = if (isActive) schedule.evalWordProgress(wg.slice.wordOrdinal, pos) else 1f
                        val wAlpha = (p * glowAlpha).coerceIn(0f, 1f)
                        if (wAlpha <= 0.004f) continue
                        val ty: Float
                        val ws: Float
                        if (!isActive) {
                            ty = 0f
                            ws = 1f
                        } else if (isKineticBounce) {
                            val impulse = computeKineticImpulse(p)
                            ty = -2.8.dp.toPx() * impulse
                            ws = 1f + 0.055f * impulse
                        } else {
                            val pulse = sin(p * PI.toFloat()).coerceIn(0f, 1f)
                            ty = 0f
                            ws = 1f + 0.038f * pulse + 0.015f * p
                        }
                        val bmp = wg.bitmap
                        val pad = bmp.unscaledPadPx
                        val dstX = (textOriginX + wg.slice.clipLeft - pad).roundToInt()
                        val dstY = (textOriginY + wg.slice.clipTop - pad).roundToInt()
                        val dstW = ceil(bmp.image.width / bmp.scale).toInt().coerceAtLeast(1)
                        val dstH = ceil(bmp.image.height / bmp.scale).toInt().coerceAtLeast(1)

                        withTransform({
                            translate(0f, ty)
                            scale(
                                ws,
                                ws,
                                Offset(textOriginX + wg.slice.pivotX, textOriginY + wg.slice.pivotY)
                            )
                        }) {
                            drawImage(
                                image = bmp.image,
                                dstOffset = IntOffset(dstX, dstY),
                                dstSize = IntSize(dstW, dstH),
                                alpha = if (isSingleGlowColor) wAlpha else p.coerceIn(0f, 1f),
                                filterQuality = FilterQuality.High,
                                colorFilter = if (isSingleGlowColor) {
                                    ColorFilter.tint(glowColors.first(), BlendMode.Modulate)
                                } else {
                                    null
                                }
                            )
                        }
                    }
                    if (!isSingleGlowColor) {
                        with(glowGradientPainter) {
                            drawTextGradientFill(BlendMode.SrcIn)
                        }
                        drawRect(color = Color.Black.copy(alpha = glowAlpha), blendMode = BlendMode.DstIn)
                    }
                } else {
                    val bmp = coloredGradientGlowBitmap ?: whiteGlowBitmap ?: return@Canvas
                    val pad = bmp.unscaledPadPx
                    val dstX = (textOriginX - pad).roundToInt()
                    val dstY = (textOriginY - pad).roundToInt()
                    val dstW = ceil(bmp.image.width / bmp.scale).toInt().coerceAtLeast(1)
                    val dstH = ceil(bmp.image.height / bmp.scale).toInt().coerceAtLeast(1)
                    val useTint = (bmp === whiteGlowBitmap) && isSingleGlowColor
                    val useSrcInGradient = (bmp === whiteGlowBitmap) && !isSingleGlowColor

                    drawImage(
                        image = bmp.image,
                        dstOffset = IntOffset(dstX, dstY),
                        dstSize = IntSize(dstW, dstH),
                        alpha = if (useKaraokeSweep || useSrcInGradient) 1f else glowAlpha,
                        filterQuality = FilterQuality.High,
                        colorFilter = if (useTint) {
                            ColorFilter.tint(glowColors.first(), BlendMode.Modulate)
                        } else {
                            null
                        }
                    )
                    if (useSrcInGradient) {
                        with(glowGradientPainter) {
                            drawTextGradientFill(BlendMode.SrcIn)
                        }
                        if (!useKaraokeSweep) {
                            drawRect(color = Color.Black.copy(alpha = glowAlpha), blendMode = BlendMode.DstIn)
                        }
                    }
                    if (useKaraokeSweep) {
                        drawKaraokeBeamSweepMask(
                            textLayout = layout,
                            continuousProgress = schedule.evalContinuousProgress(effectivePosMsState.value),
                            sungAlpha = glowAlpha,
                            unsungAlpha = 0f,
                            featherPx = featherPx,
                            glintColor = Color.Transparent,
                            shaderCache = glowSweepShaderCache,
                            padLeftPx = textOriginX,
                            padTopPx = textOriginY
                        )
                    }
                }
            }
        }

        val foregroundAlphaModifier = if (showGlowLayer) {
            Modifier.graphicsLayer { alpha = alphaAnim.value }
        } else {
            Modifier
        }

        val foregroundModifier = when {
            isWordSegmentedActive -> {
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .then(foregroundAlphaModifier)
                    .let { m ->
                        if (needsOffscreenForeground) {
                            m.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        } else {
                            m
                        }
                    }
                    .drawWithContent {
                        val layout = foregroundLayout
                        val geom = cachedWordGeometry
                        if (layout != null && geom != null) {
                            val pos = effectivePosMsState.value
                            val baseInk = if (gradientPainter.requiresShaderFill) Color.White else resolvedPalette.primaryColor
                            for (slice in geom.slices) {
                                val p = schedule.evalWordProgress(slice.wordOrdinal, pos)
                                val wordAlpha: Float
                                val ty: Float
                                val ws: Float
                                if (isKineticBounce) {
                                    val impulse = computeKineticImpulse(p)
                                    ty = -2.8.dp.toPx() * impulse
                                    ws = 1f + 0.055f * impulse
                                    wordAlpha = (0.42f + 0.58f * p).coerceIn(0f, 1f)
                                } else {
                                    val pulse = sin(p * PI.toFloat()).coerceIn(0f, 1f)
                                    ty = 0f
                                    ws = 1f + 0.038f * pulse + 0.015f * p
                                    wordAlpha = (0.40f + 0.60f * p).coerceIn(0f, 1f)
                                }
                                clipRect(
                                    left = slice.clipLeft,
                                    top = slice.clipTop,
                                    right = slice.clipRight,
                                    bottom = slice.clipBottom
                                ) {
                                    withTransform({
                                        translate(0f, ty)
                                        scale(ws, ws, Offset(slice.pivotX, slice.pivotY))
                                    }) {
                                        layout.multiParagraph.paint(
                                            canvas = drawContext.canvas,
                                            color = baseInk.copy(alpha = wordAlpha)
                                        )
                                    }
                                }
                            }
                            if (gradientPainter.requiresShaderFill) {
                                with(gradientPainter) {
                                    drawTextGradientFill(BlendMode.SrcIn)
                                }
                            }
                        }
                    }
            }

            needsOffscreenForeground -> {
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .graphicsLayer {
                        if (showGlowLayer) {
                            alpha = alphaAnim.value
                        }
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithContent {
                        drawContent()
                        if (gradientPainter.requiresShaderFill) {
                            with(gradientPainter) {
                                drawTextGradientFill(BlendMode.SrcIn)
                            }
                        }
                        if (useKaraokeSweep) {
                            val layout = foregroundLayout
                            if (layout != null) {
                                val pos = effectivePosMsState.value
                                if (animStyle == LyricsAnimationStyle.KARAOKE_BEAM) {
                                    drawKaraokeBeamSweepMask(
                                        textLayout = layout,
                                        continuousProgress = schedule.evalContinuousProgress(pos),
                                        sungAlpha = 1f,
                                        unsungAlpha = unsungAlpha,
                                        featherPx = featherPx,
                                        glintColor = beamGlintColor,
                                        shaderCache = sweepShaderCache
                                    )
                                } else {
                                    val geom = cachedLetterGeometry ?: return@drawWithContent
                                    drawLetterCascadeMask(
                                        geometry = geom,
                                        charCursor = schedule.evalCharCursor(pos),
                                        sungAlpha = 1f,
                                        unsungAlpha = unsungAlpha,
                                        highlightColor = beamGlintColor
                                    )
                                }
                            }
                        }
                    }
            }

            else -> {
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .then(foregroundAlphaModifier)
            }
        }

        val baseTextStyle = MaterialTheme.typography.titleLarge.copy(
            fontSize = fontSp,
            lineHeight = lineHeightSp,
            fontWeight = textWeight
        )
        val resolvedStyle = when {
            isWordSegmentedActive -> baseTextStyle.copy(color = Color.Transparent)
            needsOffscreenForeground -> baseTextStyle.copy(color = Color.White)
            staticTextBrush != null -> baseTextStyle.copy(brush = staticTextBrush)
            isActive -> baseTextStyle.copy(color = resolvedPalette.primaryColor)
            else -> baseTextStyle.copy(color = resolvedPalette.inactiveColor)
        }

        Text(
            text = line.text,
            textAlign = textAlign,
            onTextLayout = { layoutResult ->
                if (foregroundLayout !== layoutResult) {
                    foregroundLayout = layoutResult
                }
            },
            style = resolvedStyle,
            modifier = foregroundModifier
        )
    }
}

@Composable
private fun PlayerSeekSection(
    track: NowPlayingData,
    shownPositionMsState: State<Long>,
    accentColor: Color,
    wavyEnabled: Boolean,
    showRemainingTime: Boolean,
    onToggleRemainingTime: () -> Unit,
    onScrubStart: (Long) -> Unit,
    onScrubMove: (Long) -> Unit,
    onScrubEnd: (Long) -> Unit
) {
    val duration = track.durationMs.coerceAtLeast(0L)
    val shownSecond by remember(duration) {
        derivedStateOf {
            (shownPositionMsState.value.coerceAtLeast(0L)) / 1000L
        }
    }
    var barWidthPx by remember { mutableIntStateOf(1) }

    fun xToTargetMs(x: Float): Long {
        if (duration <= 0L) return 0L
        val ratio = (x / barWidthPx.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
        return (duration * ratio).toLong()
    }

    val fractionProvider: () -> Float = remember(duration, shownPositionMsState) {
        {
            if (duration > 0L) (shownPositionMsState.value.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .onSizeChanged { barWidthPx = it.width.coerceAtLeast(1) }
                .pointerInput(duration) {
                    if (duration > 0L) {
                        detectTapGestures { pos ->
                            val t = xToTargetMs(pos.x)
                            onScrubStart(t)
                            onScrubEnd(t)
                        }
                    }
                }
                .pointerInput(duration) {
                    if (duration > 0L) {
                        var lastTarget = 0L
                        detectHorizontalDragGestures(
                            onDragStart = { start ->
                                lastTarget = xToTargetMs(start.x)
                                onScrubStart(lastTarget)
                            },
                            onDragEnd = { onScrubEnd(lastTarget) },
                            onDragCancel = { onScrubEnd(lastTarget) }
                        ) { change, _ ->
                            change.consume()
                            lastTarget = xToTargetMs(change.position.x)
                            onScrubMove(lastTarget)
                        }
                    }
                }
                .testTag("player_seek_bar"),
            contentAlignment = Alignment.Center
        ) {
            if (wavyEnabled) {
                PlayerDrawPhaseWavySeekBar(
                    fractionProvider = fractionProvider,
                    isPlaying = track.isPlaying,
                    activeColor = accentColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                )
            } else {
                CleanLinearSeekBar(
                    fractionProvider = fractionProvider,
                    activeColor = accentColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatPlayerClock(shownSecond * 1000L),
                style = MaterialTheme.typography.labelLarge.withTabularNumbers().copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    color = accentColor,
                    fontWeight = FontWeight.SemiBold
                )
            )

            val rightLabel = if (showRemainingTime && duration > 0L) {
                val remMs = (duration - shownSecond * 1000L).coerceAtLeast(0L)
                "-${formatPlayerClock(remMs)}"
            } else {
                formatPlayerClock(duration)
            }
            Text(
                text = rightLabel,
                style = MaterialTheme.typography.labelMedium.withTabularNumbers().copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    color = TextMuted
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onToggleRemainingTime)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun PlayerDrawPhaseWavySeekBar(
    fractionProvider: () -> Float,
    isPlaying: Boolean,
    activeColor: Color,
    modifier: Modifier = Modifier
) {
    val ampState = remember { mutableFloatStateOf(if (isPlaying) 1f else 0f) }
    LaunchedEffect(isPlaying) {
        val start = ampState.floatValue
        val target = if (isPlaying) 1f else 0f
        if (abs(start - target) < 0.001f) {
            ampState.floatValue = target
            return@LaunchedEffect
        }
        val startMs = SystemClock.uptimeMillis()
        while (isActive) {
            var done = false
            withFrameNanos {
                val rawT = ((SystemClock.uptimeMillis() - startMs).coerceAtLeast(0L) / 360f).coerceIn(0f, 1f)
                val eased = FastOutSlowInEasing.transform(rawT)
                ampState.floatValue = start + (target - start) * eased
                if (rawT >= 1f) done = true
            }
            if (done) break
        }
        ampState.floatValue = target
    }

    val wavePhaseState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        var lastUptimeMs = SystemClock.uptimeMillis()
        while (isActive) {
            withFrameNanos {
                val nowMs = SystemClock.uptimeMillis()
                val dt = ((nowMs - lastUptimeMs).coerceIn(0L, 100L)) / 1000f
                lastUptimeMs = nowMs
                if (dt > 0f) {
                    wavePhaseState.floatValue = (wavePhaseState.floatValue + dt * 4.5f) % (2f * PI.toFloat())
                }
            }
        }
    }

    val reusablePath = remember { Path() }
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val amplitudeMultiplier = ampState.floatValue
        val wavePhase = wavePhaseState.floatValue
        val cy = size.height / 2f
        val width = size.width
        val clampedFraction = fractionProvider().coerceIn(0f, 1f)
        val splitX = (width * clampedFraction).coerceIn(0f, width)
        val strokePx = 3.5.dp.toPx()

        drawLine(
            color = Color.White.copy(alpha = 0.14f),
            start = Offset(splitX, cy),
            end = Offset(width, cy),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round
        )

        if (splitX > 2f) {
            val minWaveLenPx = 20.dp.toPx()
            val endFadePx = 10.dp.toPx()
            val waveAmp = 2.6.dp.toPx() * amplitudeMultiplier
            val wavelengthPx = 26.dp.toPx()
            val stepPx = 4f
            reusablePath.rewind()
            var x = 0f
            while (x <= splitX) {
                val env = waveEnvelopeFactor(
                    x = x,
                    splitX = splitX,
                    minWaveLenPx = minWaveLenPx,
                    endFadePx = endFadePx
                )
                val y = cy + sin((x / wavelengthPx) * 2f * PI.toFloat() - wavePhase) * waveAmp * env
                if (x == 0f) reusablePath.moveTo(x, y) else reusablePath.lineTo(x, y)
                x += stepPx
            }
            reusablePath.lineTo(splitX, cy)

            drawPath(
                path = reusablePath,
                color = activeColor,
                style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        drawCircle(
            color = activeColor,
            radius = 5.dp.toPx(),
            center = Offset(splitX, cy)
        )
    }
}

@Composable
private fun CleanLinearSeekBar(
    fractionProvider: () -> Float,
    activeColor: Color,
    modifier: Modifier = Modifier
) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val cy = size.height / 2f
        val splitX = (size.width * fractionProvider().coerceIn(0f, 1f)).coerceIn(0f, size.width)
        drawLine(
            color = Color.White.copy(alpha = 0.16f),
            start = Offset(0f, cy),
            end = Offset(size.width, cy),
            strokeWidth = 4.dp.toPx(),
            cap = StrokeCap.Round
        )
        if (splitX > 1f) {
            drawLine(
                color = activeColor,
                start = Offset(0f, cy),
                end = Offset(splitX, cy),
                strokeWidth = 4.5.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
        drawCircle(
            color = activeColor,
            radius = 6.dp.toPx(),
            center = Offset(splitX, cy)
        )
    }
}

@Composable
private fun PlayerTransportControls(
    isPlaying: Boolean,
    accentColor: Color,
    onSeekMinus10: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onSeekPlus10: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onSeekMinus10,
            modifier = Modifier
                .size(48.dp)
                .testTag("player_replay_10_button")
        ) {
            Icon(
                imageVector = Icons.Default.Replay10,
                contentDescription = "Назад 10 секунд",
                tint = TextSecondary,
                modifier = Modifier.size(26.dp)
            )
        }

        IconButton(
            onClick = onPrevious,
            modifier = Modifier
                .size(52.dp)
                .testTag("player_prev_button")
        ) {
            Icon(
                imageVector = Icons.Default.SkipPrevious,
                contentDescription = "Предыдущий трек",
                tint = TextPrimary,
                modifier = Modifier.size(34.dp)
            )
        }

        val playCorner by animateDpAsState(
            targetValue = if (isPlaying) 22.dp else 34.dp,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
            label = "play_btn_corner"
        )
        Surface(
            shape = RoundedCornerShape(playCorner),
            color = accentColor,
            modifier = Modifier
                .size(68.dp)
                .clip(RoundedCornerShape(playCorner))
                .clickable(onClick = onTogglePlayPause)
                .testTag("player_play_pause_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Пауза" else "Воспроизвести",
                    tint = Color(0xFF06080C),
                    modifier = Modifier.size(34.dp)
                )
            }
        }

        IconButton(
            onClick = onNext,
            modifier = Modifier
                .size(52.dp)
                .testTag("player_next_button")
        ) {
            Icon(
                imageVector = Icons.Default.SkipNext,
                contentDescription = "Следующий трек",
                tint = TextPrimary,
                modifier = Modifier.size(34.dp)
            )
        }

        IconButton(
            onClick = onSeekPlus10,
            modifier = Modifier
                .size(48.dp)
                .testTag("player_forward_10_button")
        ) {
            Icon(
                imageVector = Icons.Default.Forward10,
                contentDescription = "Вперёд 10 секунд",
                tint = TextSecondary,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
private fun PlayerBottomActionPills(
    syncOffsetMs: Int,
    isOffsetPopoverOpen: Boolean,
    isLyricsMode: Boolean,
    hasSyncedLyrics: Boolean,
    accentColor: Color,
    onToggleOffsetPopover: () -> Unit,
    onToggleLyrics: () -> Unit,
    onOpenInfo: () -> Unit
) {
    val offsetLabel = if (syncOffsetMs > 0) "+${syncOffsetMs} мс" else "${syncOffsetMs} мс"

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PlayerActionPill(
            active = isOffsetPopoverOpen || syncOffsetMs != 0,
            accentColor = accentColor,
            onClick = onToggleOffsetPopover,
            modifier = Modifier
                .weight(1f)
                .testTag("player_offset_pill")
        ) {
            Icon(
                imageVector = Icons.Default.Timer,
                contentDescription = null,
                tint = if (isOffsetPopoverOpen || syncOffsetMs != 0) accentColor else TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = offsetLabel,
                style = MaterialTheme.typography.labelMedium.withTabularNumbers().copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    color = if (isOffsetPopoverOpen || syncOffsetMs != 0) accentColor else TextSecondary,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1
            )
        }

        PlayerActionPill(
            active = isLyricsMode,
            accentColor = accentColor,
            onClick = onToggleLyrics,
            modifier = Modifier
                .weight(1f)
                .testTag("player_lyrics_pill")
        ) {
            Icon(
                imageVector = Icons.Default.Lyrics,
                contentDescription = null,
                tint = if (isLyricsMode) accentColor else TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = "Lyrics",
                style = MaterialTheme.typography.labelMedium.copy(
                    color = if (isLyricsMode) accentColor else TextSecondary,
                    fontWeight = if (isLyricsMode) FontWeight.SemiBold else FontWeight.Medium
                ),
                maxLines = 1
            )
            if (hasSyncedLyrics && !isLyricsMode) {
                Spacer(modifier = Modifier.width(5.dp))
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
            }
        }

        PlayerActionPill(
            active = false,
            accentColor = accentColor,
            onClick = onOpenInfo,
            modifier = Modifier
                .weight(1f)
                .testTag("player_info_pill")
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = "Инфо",
                style = MaterialTheme.typography.labelMedium.copy(
                    color = TextSecondary,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PlayerActionPill(
    active: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (active) accentColor.copy(alpha = 0.16f) else SecondaryGlass,
        border = BorderStroke(
            0.75.dp,
            if (active) accentColor.copy(alpha = 0.42f) else SpecularStroke
        ),
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            content()
        }
    }
}

@Composable
private fun PlayerQuickOffsetBar(
    syncOffsetMs: Int,
    accentColor: Color,
    onSyncOffsetChange: (Int) -> Unit,
    onClose: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SheetSurface,
        border = BorderStroke(0.75.dp, SpecularStroke),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            GraphiteGlassButton(
                onClick = { onSyncOffsetChange((syncOffsetMs - 100).coerceIn(-2000, 2000)) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text("-100 мс", style = MaterialTheme.typography.labelMedium.withTabularNumbers())
            }

            GraphiteGlassButton(
                onClick = { onSyncOffsetChange(0) },
                enabled = syncOffsetMs != 0,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text("0 мс", style = MaterialTheme.typography.labelMedium, color = accentColor)
            }

            GraphiteGlassButton(
                onClick = { onSyncOffsetChange((syncOffsetMs + 100).coerceIn(-2000, 2000)) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text("+100 мс", style = MaterialTheme.typography.labelMedium.withTabularNumbers())
            }

            IconButton(onClick = onClose, modifier = Modifier.size(38.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Закрыть", tint = TextMuted, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PlayerStyleSettingsSheet(
    styleConfig: PlayerStyleConfig,
    track: NowPlayingData,
    livingPalette: LivingPaletteState,
    backgroundVibrancyFloat: Float,
    accentColor: Color,
    onUpdateStyle: ((PlayerStyleConfig) -> PlayerStyleConfig) -> Unit,
    onBackgroundVibrancyFloatChange: (Float) -> Unit,
    onResetLyricsStyle: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SheetSurface,
        scrimColor = SheetScrim,
        dragHandle = { BottomSheetDefaults.DragHandle(color = TextMuted.copy(alpha = 0.5f)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Стиль плеера (живое превью)",
                style = MaterialTheme.typography.titleMedium.copy(
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            )

            StyleChipSection(
                label = "Обложка",
                options = PlayerCoverStyle.entries.map { it to it.label },
                selected = styleConfig.coverStyle,
                accentColor = accentColor,
                onSelect = { chosen -> onUpdateStyle { it.copy(coverStyle = chosen) } }
            )

            StyleChipSection(
                label = "Выравнивание заголовка",
                options = PlayerTitleAlignment.entries.map { it to it.label },
                selected = styleConfig.titleAlignment,
                accentColor = accentColor,
                onSelect = { chosen -> onUpdateStyle { it.copy(titleAlignment = chosen) } }
            )

            StyleChipSection(
                label = "Фон плеера",
                options = PlayerBackgroundMode.entries.map { it to it.label },
                selected = styleConfig.backgroundMode,
                accentColor = accentColor,
                onSelect = { chosen -> onUpdateStyle { it.copy(backgroundMode = chosen) } }
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Сочность фона",
                        style = MaterialTheme.typography.labelMedium.copy(color = TextMuted)
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = NestedSurface,
                        border = BorderStroke(0.5.dp, SpecularStroke)
                    ) {
                        Text(
                            text = "${(backgroundVibrancyFloat.coerceIn(0f, 1f) * 100f).roundToInt()}%",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                color = accentColor,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                    }
                }
                Slider(
                    value = backgroundVibrancyFloat.coerceIn(0f, 1f),
                    onValueChange = onBackgroundVibrancyFloatChange,
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = accentColor,
                        activeTrackColor = accentColor,
                        inactiveTrackColor = NestedSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("player_vibrancy_slider")
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BackgroundVibrancy.entries.forEachIndexed { idx, preset ->
                        val isSelected = abs(backgroundVibrancyFloat - preset.toFloatValue()) < 0.04f
                        FilterChip(
                            selected = isSelected,
                            onClick = { onBackgroundVibrancyFloatChange(preset.toFloatValue()) },
                            label = {
                                Text(text = preset.label, style = MaterialTheme.typography.labelMedium)
                            },
                            shape = RoundedCornerShape(999.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = NestedSurface,
                                labelColor = TextSecondary,
                                selectedContainerColor = accentColor.copy(alpha = 0.20f),
                                selectedLabelColor = accentColor
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = SpecularStroke,
                                selectedBorderColor = accentColor.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("player_vibrancy_chip_$idx")
                        )
                    }
                }
            }

            StyleChipSection(
                label = "Цвет акцента",
                options = PlayerAccentSource.entries.map { it to it.label },
                selected = styleConfig.accentSource,
                accentColor = accentColor,
                onSelect = { chosen -> onUpdateStyle { it.copy(accentSource = chosen) } }
            )

            StyleChipSection(
                label = "Свечение активной строки",
                options = LyricsGlowLevel.entries.map { it to it.label },
                selected = styleConfig.lyricsGlowLevel,
                accentColor = accentColor,
                tagPrefix = "lyrics_glow_chip",
                onSelect = { chosen -> onUpdateStyle { it.copy(lyricsGlowLevel = chosen) } }
            )

            StyleChipSection(
                label = "Анимация текста",
                options = LyricsAnimationStyle.entries.map { it to it.label },
                selected = styleConfig.lyricsAnimationStyle,
                accentColor = accentColor,
                tagPrefix = "lyrics_anim_chip",
                onSelect = { chosen -> onUpdateStyle { it.copy(lyricsAnimationStyle = chosen) } }
            )

            StyleChipSection(
                label = "Блюр дальних строк",
                options = LyricsBlurLevel.entries.map { it to it.label },
                selected = styleConfig.lyricsBlurLevel,
                accentColor = accentColor,
                tagPrefix = "lyrics_blur_chip",
                onSelect = { chosen -> onUpdateStyle { it.copy(lyricsBlurLevel = chosen) } }
            )

            StyleChipSection(
                label = "Выравнивание текста",
                options = LyricsTextAlign.entries.map { it to it.label },
                selected = styleConfig.lyricsTextAlign,
                accentColor = accentColor,
                tagPrefix = "lyrics_align_chip",
                onSelect = { chosen -> onUpdateStyle { it.copy(lyricsTextAlign = chosen) } }
            )

            StyleChipSection(
                label = "Размер текста",
                options = LyricsTextSize.entries.map { it to it.label },
                selected = styleConfig.lyricsTextSize,
                accentColor = accentColor,
                tagPrefix = "lyrics_size_chip",
                onSelect = { chosen -> onUpdateStyle { it.copy(lyricsTextSize = chosen) } }
            )

            HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)

            LyricsColorSettingsSection(
                styleConfig = styleConfig,
                track = track,
                livingPalette = livingPalette,
                accentColor = accentColor,
                onUpdateStyle = onUpdateStyle,
                onResetLyricsStyle = onResetLyricsStyle
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Живые обложки (Motion Art)",
                        style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary, fontWeight = FontWeight.Medium)
                    )
                    Text(
                        text = "Анимированные квадратные обложки Apple Music при наличии",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                    )
                }
                ExpressiveGlassSwitch(
                    checked = styleConfig.motionArtEnabled,
                    onCheckedChange = { v -> onUpdateStyle { it.copy(motionArtEnabled = v) } },
                    modifier = Modifier.testTag("motion_art_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Свайп обложки для переключения",
                        style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary, fontWeight = FontWeight.Medium)
                    )
                    Text(
                        text = "Смахивание влево/вправо переключает треки",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                    )
                }
                ExpressiveGlassSwitch(
                    checked = styleConfig.swipeCoverToSkip,
                    onCheckedChange = { v -> onUpdateStyle { it.copy(swipeCoverToSkip = v) } }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Волнистый прогресс-бар",
                        style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary, fontWeight = FontWeight.Medium)
                    )
                    Text(
                        text = "Плавная волна Material 3 Expressive при воспроизведении",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                    )
                }
                ExpressiveGlassSwitch(
                    checked = styleConfig.wavySeekbarEnabled,
                    onCheckedChange = { v -> onUpdateStyle { it.copy(wavySeekbarEnabled = v) } }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> StyleChipSection(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    accentColor: Color,
    tagPrefix: String? = null,
    onSelect: (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(color = TextMuted)
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEachIndexed { idx, (value, title) ->
                val isSelected = value == selected
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelect(value) },
                    label = {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = NestedSurface,
                        labelColor = TextSecondary,
                        selectedContainerColor = accentColor.copy(alpha = 0.20f),
                        selectedLabelColor = accentColor
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = SpecularStroke,
                        selectedBorderColor = accentColor.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .let { m ->
                            if (tagPrefix != null) m.testTag("${tagPrefix}_$idx") else m
                        }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerTrackInfoSheet(
    track: NowPlayingData,
    appDisplayName: String,
    lyricsState: PlayerLyricsUiState,
    artworkDebugStatus: String,
    accentColor: Color,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SheetSurface,
        scrimColor = SheetScrim,
        dragHandle = { BottomSheetDefaults.DragHandle(color = TextMuted.copy(alpha = 0.5f)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Информация о треке",
                style = MaterialTheme.typography.titleLarge.copy(color = TextPrimary)
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = NestedSurface,
                border = BorderStroke(0.5.dp, SpecularStroke),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoRow("Название", track.title.ifBlank { "—" })
                    InfoRow("Исполнитель", track.artist.ifBlank { "—" })
                    InfoRow("Альбом", track.album.ifBlank { "—" })
                    InfoRow("Плеер", "$appDisplayName (${track.player.ifBlank { "—" }})")
                    InfoRow("Длительность", formatPlayerClock(track.durationMs))
                    InfoRow("Скорость", String.format(Locale.US, "%.2fx", track.playbackSpeed))
                    InfoRow("Обложка", artworkDebugStatus)
                    val lyricsLabel = when (lyricsState) {
                        is PlayerLyricsUiState.Loading -> "Загрузка..."
                        is PlayerLyricsUiState.Loaded -> {
                            val r = lyricsState.result
                            if (!r.found) "Не найдена"
                            else {
                                val modeText = when (r.syncMode) {
                                    LyricsSyncMode.WORD_SYNCED -> "пословный LRC"
                                    LyricsSyncMode.LINE_SYNCED -> "синхронный LRC"
                                    LyricsSyncMode.UNSYNCED -> "обычный текст"
                                }
                                "${formatLyricsSourceLabel(r.source)} ($modeText)"
                            }
                        }
                        is PlayerLyricsUiState.Error -> "Ошибка: ${lyricsState.message}"
                        is PlayerLyricsUiState.Idle -> "Ожидание"
                    }
                    InfoRow("Текст песни", lyricsLabel)
                }
            }

            val swatches = track.extendedColorsHex.ifEmpty { track.accentColorsHex }
            if (swatches.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Палитра:",
                        style = MaterialTheme.typography.labelMedium.copy(color = TextMuted)
                    )
                    swatches.forEach { hex ->
                        val parsed = runCatching {
                            Color(android.graphics.Color.parseColor(hex))
                        }.getOrDefault(accentColor)
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(parsed)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(color = TextMuted),
            modifier = Modifier.width(116.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                color = TextPrimary,
                fontFamily = JetBrainsMonoFontFamily
            ),
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}
