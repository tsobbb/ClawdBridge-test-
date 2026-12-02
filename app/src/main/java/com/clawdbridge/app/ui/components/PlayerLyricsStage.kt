package com.clawdbridge.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clawdbridge.app.lyrics.LyricsCatalogResolver
import com.clawdbridge.app.lyrics.LyricsInterlude
import com.clawdbridge.app.lyrics.LyricsLine
import com.clawdbridge.app.lyrics.LyricsSyncMode
import com.clawdbridge.app.model.NowPlayingData
import com.clawdbridge.app.state.LyricsAnimationStyle
import com.clawdbridge.app.state.LyricsBlurLevel
import com.clawdbridge.app.state.LyricsTextAlign
import com.clawdbridge.app.state.PlayerLyricsUiState
import com.clawdbridge.app.state.PlayerStyleConfig
import com.clawdbridge.app.ui.theme.JetBrainsMonoFontFamily
import com.clawdbridge.app.ui.theme.LivingPaletteState
import com.clawdbridge.app.ui.theme.NestedSurface
import com.clawdbridge.app.ui.theme.PlayerZoneContrastTheme
import com.clawdbridge.app.ui.theme.SecondaryGlass
import com.clawdbridge.app.ui.theme.SemanticAmber
import com.clawdbridge.app.ui.theme.SemanticCoral
import com.clawdbridge.app.ui.theme.SheetSurface
import com.clawdbridge.app.ui.theme.SpecularStroke
import com.clawdbridge.app.ui.theme.TextMuted
import com.clawdbridge.app.ui.theme.TextPrimary
import com.clawdbridge.app.ui.theme.TextSecondary
import com.clawdbridge.app.ui.theme.withTabularNumbers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PlayerLyricsStage(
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
    onOpenProviderMenu: () -> Unit,
    zoneContrastTheme: PlayerZoneContrastTheme? = null
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val isLightBottomZone = zoneContrastTheme?.isLightBottom == true
    val stagePrimary = if (isLightBottomZone) zoneContrastTheme!!.bottomPrimary else TextPrimary
    val stageSecondary = if (isLightBottomZone) zoneContrastTheme!!.bottomSecondary else TextSecondary
    val stageMuted = if (isLightBottomZone) zoneContrastTheme!!.bottomMuted else TextMuted
    val stageAccent = if (isLightBottomZone) zoneContrastTheme!!.bottomAccent else effectiveAccent
    val stageSurface = if (isLightBottomZone) zoneContrastTheme!!.badgeSurface else NestedSurface
    val stagePillSurface = if (isLightBottomZone) zoneContrastTheme!!.pillSurface else SecondaryGlass
    val stageStroke = if (isLightBottomZone) zoneContrastTheme!!.pillStroke else SpecularStroke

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
                        color = stageAccent,
                        timeSecondsState = livingPalette.uiTimeSecondsState,
                        modifier = Modifier.size(width = 36.dp, height = 22.dp)
                    )
                    Text(
                        text = "Поиск текста трека...",
                        style = MaterialTheme.typography.bodyMedium.copy(color = stageSecondary)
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
                        style = MaterialTheme.typography.bodyMedium.copy(color = stageSecondary),
                        textAlign = TextAlign.Center
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = stagePillSurface,
                        border = BorderStroke(0.75.dp, stageStroke),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onRefreshLyrics)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = null,
                                tint = stagePrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Повторить",
                                style = MaterialTheme.typography.labelLarge.copy(color = stagePrimary)
                            )
                        }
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
                            tint = stageMuted,
                            modifier = Modifier.size(42.dp)
                        )
                        Text(
                            text = "Текст для этого трека не найден",
                            style = MaterialTheme.typography.titleMedium.copy(
                                color = stagePrimary,
                                fontWeight = FontWeight.SemiBold
                            ),
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Можно попробовать выбрать другой источник через меню ⋮",
                            style = MaterialTheme.typography.bodySmall.copy(color = stageMuted),
                            textAlign = TextAlign.Center
                        )
                        if (res.providerStatuses.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = stageSurface,
                                border = BorderStroke(0.5.dp, stageStroke),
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
                                                style = MaterialTheme.typography.labelSmall.copy(color = stageMuted)
                                            )
                                            Text(
                                                text = status,
                                                style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    color = if (status.contains("403") || status.contains("429") || status.contains("Cooldown") || status.contains("Exception")) {
                                                        SemanticCoral
                                                    } else {
                                                        stageSecondary
                                                    }
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = stagePillSurface,
                                border = BorderStroke(0.75.dp, stageStroke),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(onClick = onRefreshLyrics)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.Refresh,
                                        contentDescription = null,
                                        tint = stagePrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Искать снова",
                                        style = MaterialTheme.typography.labelLarge.copy(color = stagePrimary)
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = stagePillSurface,
                                border = BorderStroke(0.75.dp, stageStroke),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(onClick = onOpenProviderMenu)
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Источник",
                                        style = MaterialTheme.typography.labelLarge.copy(color = stagePrimary)
                                    )
                                }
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
                                        accentColor = stageAccent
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
                                    abs(index - activeIndex).coerceAtMost(3)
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
                                    accentColor = stageAccent,
                                    secondaryColor = stageSecondary,
                                    mutedColor = stageMuted,
                                    surfaceColor = stagePillSurface,
                                    strokeColor = stageStroke,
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
                                        abs(visibleItem.offset - targetTop) > (viewportHeightPx * 0.28f).toInt().coerceAtLeast(120)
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
                                color = if (isLightBottomZone) Color(0xE8F1F4F8) else SheetSurface,
                                border = BorderStroke(0.75.dp, stageStroke),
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
                                            withContext(FixedMotionScale) {
                                                listState.animateScrollToItem(activeIndex.coerceAtLeast(0), targetOffset)
                                            }
                                        }
                                    }
                            ) {
                                Text(
                                    text = "К текущей строке",
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = stageAccent,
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
                            color = stageSurface,
                            border = BorderStroke(0.75.dp, stageStroke),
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
                                        tint = if (isLightBottomZone) Color(0xFFB45309) else SemanticAmber,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Текст не синхронизирован с песней",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            color = stagePrimary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    )
                                }
                                Text(
                                    text = "Источник: ${formatLyricsSourceLabel(res.source)} • Прокручивайте вручную",
                                    style = MaterialTheme.typography.bodySmall.copy(color = stageMuted)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = stagePillSurface,
                                        border = BorderStroke(0.5.dp, stageStroke),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable(onClick = onRefreshLyrics)
                                    ) {
                                        Text(
                                            text = "Проверить таймкоды",
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                color = stageAccent,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = stagePillSurface,
                                        border = BorderStroke(0.5.dp, stageStroke),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable(onClick = onOpenProviderMenu)
                                    ) {
                                        Text(
                                            text = "Другой источник",
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                color = stageSecondary,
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
                        var plainLayout by remember(res.plainLyrics, plainFontSp, plainLineHeightSp, plainAlign) {
                            mutableStateOf<TextLayoutResult?>(null)
                        }
                        // Paint animated gradient brush directly via MultiParagraph without Offscreen FBO or BlendMode.SrcIn
                        // so long unsynced Genius/Musixmatch lyrics never trigger GPU FBO solid-white rectangle artifacts.
                        val plainUsesDirectAnimatedPaint = plainGradientPainter.shimmerEnabled
                        val plainStaticBrush = if (!plainUsesDirectAnimatedPaint) plainGradientPainter.staticTextBrush else null
                        val plainTextModifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                            .let { m ->
                                if (plainUsesDirectAnimatedPaint) {
                                    m.drawWithContent {
                                        val layout = plainLayout
                                        if (layout != null) {
                                            val brush = plainGradientPainter.obtainAnimatedBrush(size.width, size.height)
                                            layout.multiParagraph.paint(
                                                canvas = drawContext.canvas,
                                                brush = brush,
                                                alpha = 0.92f
                                            )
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
                            plainUsesDirectAnimatedPaint -> plainBaseStyle.copy(color = Color.Transparent)
                            plainStaticBrush != null -> plainBaseStyle.copy(brush = plainStaticBrush, alpha = 0.92f)
                            else -> plainBaseStyle.copy(color = resolvedLyricsPalette.primaryColor.copy(alpha = 0.92f))
                        }
                        Text(
                            text = res.plainLyrics,
                            textAlign = plainAlign,
                            onTextLayout = { layoutResult ->
                                if (plainLayout !== layoutResult) {
                                    plainLayout = layoutResult
                                }
                            },
                            style = plainStyledText,
                            modifier = plainTextModifier
                        )

                        LyricsProviderFooter(
                            source = res.source,
                            syncLabel = "Обычный текст (без таймкодов)",
                            accentColor = stageAccent,
                            secondaryColor = stageSecondary,
                            mutedColor = stageMuted,
                            surfaceColor = stagePillSurface,
                            strokeColor = stageStroke,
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
    secondaryColor: Color = TextSecondary,
    mutedColor: Color = TextMuted,
    surfaceColor: Color = SecondaryGlass,
    strokeColor: Color = SpecularStroke,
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
                    color = secondaryColor,
                    fontWeight = FontWeight.SemiBold
                )
            )
            Text(
                text = syncLabel,
                style = MaterialTheme.typography.labelSmall.copy(color = mutedColor)
            )
        }
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = surfaceColor,
            border = BorderStroke(0.5.dp, strokeColor),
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

    val blurModifier = if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        styleConfig.lyricsBlurLevel != LyricsBlurLevel.OFF &&
        targetBlurDp > 0.1f
    ) {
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
        } else if (isSweepMode && layout.lineCount > 1) {
            val seeds = paintLineGlowSeeds(layout = layout, blurPx = effectiveGlowBlurPx)
            if (seeds.isNotEmpty()) {
                val built = withContext(Dispatchers.Default) {
                    seeds.map { ls ->
                        PreBlurredLineGlowBitmap(
                            visLine = ls.visLine,
                            lineTop = ls.lineTop,
                            lineBottom = ls.lineBottom,
                            bitmap = finishGlowSeedBlur(ls.seed)
                        )
                    }
                }
                glowAssets = GlowRenderAssets(lineBitmaps = built)
            }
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

    // Offscreen FBO ONLY when line needs animated karaoke/fluid sweep or multi-stop gradient inside word-segmented pass!
    val needsOffscreenForeground = useKaraokeSweep ||
        (isWordSegmentedActive && gradientPainter.requiresShaderFill)
    val directAnimatedBrushPaint = !needsOffscreenForeground && !isWordSegmentedActive && gradientPainter.shimmerEnabled
    val staticTextBrush = if (!needsOffscreenForeground && !directAnimatedBrushPaint && isActive) {
        gradientPainter.staticTextBrush
    } else {
        null
    }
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

    val lineGlowSweepRenderer = remember { LineGlowSweepRenderer() }

    Box(modifier = rowBaseModifier) {
        if (showGlowLayer && activeGlowAssets != null && (
                !activeGlowAssets.wordBitmaps.isNullOrEmpty() ||
                    !activeGlowAssets.lineBitmaps.isNullOrEmpty() ||
                    activeGlowAssets.whiteBitmap != null ||
                    activeGlowAssets.coloredBitmap != null
                )
        ) {
            val wordGlowBitmaps = activeGlowAssets.wordBitmaps
            val lineGlowBitmaps = activeGlowAssets.lineBitmaps
            val whiteGlowBitmap = activeGlowAssets.whiteBitmap
            val coloredGradientGlowBitmap = activeGlowAssets.coloredBitmap
            val glowNeedsOffscreen = !isSingleGlowColor && (
                !wordGlowBitmaps.isNullOrEmpty() ||
                    !lineGlowBitmaps.isNullOrEmpty() ||
                    (whiteGlowBitmap != null && coloredGradientGlowBitmap == null) ||
                    glowGradientPainter.shimmerEnabled
                )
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
                                alpha = wAlpha,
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
                    }
                } else if (!lineGlowBitmaps.isNullOrEmpty()) {
                    val continuousProgress = if (useKaraokeSweep) {
                        schedule.evalContinuousProgress(effectivePosMsState.value)
                    } else {
                        1f
                    }
                    if (useKaraokeSweep && continuousProgress <= 0.0005f) return@Canvas
                    val lineCount = layout.lineCount
                    var totalLineWidth = 0f
                    for (v in 0 until lineCount) {
                        totalLineWidth += (layout.getLineRight(v) - layout.getLineLeft(v)).coerceAtLeast(1f)
                    }
                    val beamPx = continuousProgress.coerceIn(0f, 1f) * totalLineWidth.coerceAtLeast(1f)
                    val halfFeather = (featherPx * 0.5f).coerceAtLeast(6f)
                    val singleTintColor = if (isSingleGlowColor) glowColors.first() else null
                    var accWidth = 0f
                    for (lg in lineGlowBitmaps) {
                        if (lg.visLine >= lineCount) continue
                        val lineLeft = textOriginX + layout.getLineLeft(lg.visLine)
                        val lineRight = textOriginX + layout.getLineRight(lg.visLine)
                        val lineW = (lineRight - lineLeft).coerceAtLeast(1f)
                        val lineStartPx = accWidth
                        val lineEndPx = accWidth + lineW
                        accWidth = lineEndPx

                        if (useKaraokeSweep && beamPx <= lineStartPx) continue

                        val bmp = lg.bitmap
                        val pad = bmp.unscaledPadPx
                        val dstX = textOriginX - pad
                        val dstY = textOriginY + lg.lineTop - pad
                        val isFullLine = !useKaraokeSweep || continuousProgress >= 0.9995f || beamPx >= lineEndPx
                        if (isFullLine) {
                            lineGlowSweepRenderer.drawBitmap(
                                drawScope = this,
                                bmp = bmp,
                                dstX = dstX,
                                dstY = dstY,
                                alpha = glowAlpha,
                                tintColor = singleTintColor
                            )
                        } else {
                            val localFrac = ((beamPx - lineStartPx) / lineW).coerceIn(0f, 1f)
                            val isRtl = layout.getParagraphDirection(lg.visLine) == ResolvedTextDirection.Rtl
                            val edgeX = if (isRtl) lineRight - lineW * localFrac else lineLeft + lineW * localFrac
                            lineGlowSweepRenderer.drawBitmap(
                                drawScope = this,
                                bmp = bmp,
                                dstX = dstX,
                                dstY = dstY,
                                alpha = glowAlpha,
                                tintColor = singleTintColor,
                                sweepEdgeX = edgeX,
                                halfFeather = halfFeather,
                                isRtl = isRtl
                            )
                        }
                    }
                    if (!isSingleGlowColor) {
                        with(glowGradientPainter) {
                            drawTextGradientFill(BlendMode.SrcIn)
                        }
                    }
                } else {
                    val bmp = coloredGradientGlowBitmap ?: whiteGlowBitmap ?: return@Canvas
                    val pad = bmp.unscaledPadPx
                    val useTint = (bmp === whiteGlowBitmap) && isSingleGlowColor
                    val singleTintColor = if (useTint) glowColors.first() else null
                    val needsGradientSrcIn = !isSingleGlowColor &&
                        ((bmp === whiteGlowBitmap) || glowGradientPainter.shimmerEnabled)

                    if (useKaraokeSweep) {
                        val continuousProgress = schedule.evalContinuousProgress(effectivePosMsState.value)
                        if (continuousProgress <= 0.0005f) return@Canvas
                        val dstX = textOriginX - pad
                        val dstY = textOriginY - pad
                        if (continuousProgress >= 0.9995f || layout.lineCount <= 0) {
                            lineGlowSweepRenderer.drawBitmap(
                                drawScope = this,
                                bmp = bmp,
                                dstX = dstX,
                                dstY = dstY,
                                alpha = glowAlpha,
                                tintColor = singleTintColor
                            )
                        } else {
                            val halfFeather = (featherPx * 0.5f).coerceAtLeast(6f)
                            val lineLeft = textOriginX + layout.getLineLeft(0)
                            val lineRight = textOriginX + layout.getLineRight(0)
                            val lineW = (lineRight - lineLeft).coerceAtLeast(1f)
                            val isRtl = layout.getParagraphDirection(0) == ResolvedTextDirection.Rtl
                            val edgeX = if (isRtl) lineRight - lineW * continuousProgress else lineLeft + lineW * continuousProgress
                            lineGlowSweepRenderer.drawBitmap(
                                drawScope = this,
                                bmp = bmp,
                                dstX = dstX,
                                dstY = dstY,
                                alpha = glowAlpha,
                                tintColor = singleTintColor,
                                sweepEdgeX = edgeX,
                                halfFeather = halfFeather,
                                isRtl = isRtl
                            )
                        }
                    } else {
                        val dstX = (textOriginX - pad).roundToInt()
                        val dstY = (textOriginY - pad).roundToInt()
                        val dstW = ceil(bmp.image.width / bmp.scale).toInt().coerceAtLeast(1)
                        val dstH = ceil(bmp.image.height / bmp.scale).toInt().coerceAtLeast(1)
                        drawImage(
                            image = bmp.image,
                            dstOffset = IntOffset(dstX, dstY),
                            dstSize = IntSize(dstW, dstH),
                            alpha = glowAlpha,
                            filterQuality = FilterQuality.High,
                            colorFilter = if (useTint) {
                                ColorFilter.tint(glowColors.first(), BlendMode.Modulate)
                            } else {
                                null
                            }
                        )
                    }
                    if (needsGradientSrcIn) {
                        with(glowGradientPainter) {
                            drawTextGradientFill(BlendMode.SrcIn)
                        }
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

            directAnimatedBrushPaint -> {
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .then(foregroundAlphaModifier)
                    .drawWithContent {
                        val layout = foregroundLayout
                        if (layout != null) {
                            val brush = gradientPainter.obtainAnimatedBrush(size.width, size.height)
                            layout.multiParagraph.paint(
                                canvas = drawContext.canvas,
                                brush = brush
                            )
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
            isWordSegmentedActive || directAnimatedBrushPaint -> baseTextStyle.copy(color = Color.Transparent)
            needsOffscreenForeground -> baseTextStyle.copy(
                color = if (gradientPainter.requiresShaderFill) Color.White else resolvedPalette.primaryColor
            )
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
