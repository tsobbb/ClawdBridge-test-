package com.clawdbridge.app.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lyrics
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.clawdbridge.app.lyrics.LyricsCandidate
import com.clawdbridge.app.lyrics.LyricsResult
import com.clawdbridge.app.lyrics.LyricsSyncMode
import com.clawdbridge.app.model.NowPlayingData
import com.clawdbridge.app.state.BackgroundStyle
import com.clawdbridge.app.state.BackgroundVibrancy
import com.clawdbridge.app.state.LyricsAnimationStyle
import com.clawdbridge.app.state.LyricsBlurLevel
import com.clawdbridge.app.state.LyricsGlowLevel
import com.clawdbridge.app.state.LyricsTextAlign
import com.clawdbridge.app.state.LyricsTextSize
import com.clawdbridge.app.state.PlayerAccentSource
import com.clawdbridge.app.state.PlayerBackgroundMode
import com.clawdbridge.app.state.PlayerCoverStyle
import com.clawdbridge.app.state.PlayerLyricsUiState
import com.clawdbridge.app.state.PlayerStyleConfig
import com.clawdbridge.app.state.PlayerTitleAlignment
import com.clawdbridge.app.ui.theme.HairlineDivider
import com.clawdbridge.app.ui.theme.JetBrainsMonoFontFamily
import com.clawdbridge.app.ui.theme.LivingPaletteState
import com.clawdbridge.app.ui.theme.NestedSurface
import com.clawdbridge.app.ui.theme.PlayerZoneContrastTheme
import com.clawdbridge.app.ui.theme.SecondaryGlass
import com.clawdbridge.app.ui.theme.SemanticCoral
import com.clawdbridge.app.ui.theme.SheetScrim
import com.clawdbridge.app.ui.theme.SheetSurface
import com.clawdbridge.app.ui.theme.SpecularStroke
import com.clawdbridge.app.ui.theme.TextMuted
import com.clawdbridge.app.ui.theme.TextPrimary
import com.clawdbridge.app.ui.theme.TextSecondary
import com.clawdbridge.app.ui.theme.withTabularNumbers
import kotlinx.coroutines.isActive
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerOverflowOptionsSheet(
    accentColor: Color,
    preferredProvider: String,
    isFocusMode: Boolean,
    candidateCount: Int,
    hasLoadedResult: Boolean,
    hasCurrentTrackOverride: Boolean = false,
    isPerTrackEditScope: Boolean = false,
    onDismiss: () -> Unit,
    onOpenStyleSheet: () -> Unit,
    onOpenVariantsSheet: () -> Unit,
    onRefreshLyrics: () -> Unit,
    onResetTrackOverride: () -> Unit = {},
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
                        subtitle = if (isPerTrackEditScope) {
                            "Сейчас правки: только для этого трека"
                        } else {
                            "Обложка, фон, лирика (сейчас: для всех треков)"
                        },
                        tint = accentColor,
                        onClick = onOpenStyleSheet
                    )
                    if (hasCurrentTrackOverride) {
                        HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)
                        SheetOptionRow(
                            icon = Icons.Default.DeleteOutline,
                            title = "Сбросить для этого трека",
                            subtitle = "Вернуть глобальный стиль, источник текста и сдвиг",
                            tint = SemanticCoral,
                            onClick = onResetTrackOverride,
                            modifier = Modifier.testTag("overflow_reset_track_override")
                        )
                    }
                    if (hasLoadedResult) {
                        HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)
                        SheetOptionRow(
                            icon = Icons.Default.Lyrics,
                            title = "Варианты текста ($candidateCount)",
                            subtitle = if (candidateCount > 0) {
                                "Переключить версию (сохраняется для трека и /lyrics)"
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
internal fun LyricsVariantsBottomSheet(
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
    icon: ImageVector,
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
internal fun PlayerSeekSection(
    track: NowPlayingData,
    shownPositionMsState: State<Long>,
    accentColor: Color,
    wavyEnabled: Boolean,
    showRemainingTime: Boolean,
    onToggleRemainingTime: () -> Unit,
    onScrubStart: (Long) -> Unit,
    onScrubMove: (Long) -> Unit,
    onScrubEnd: (Long) -> Unit,
    zoneTheme: PlayerZoneContrastTheme? = null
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
            val barAccent = zoneTheme?.bottomAccent ?: accentColor
            val inactiveTrackColor = zoneTheme?.seekTrackInactive ?: Color.White.copy(alpha = 0.14f)
            if (wavyEnabled) {
                PlayerDrawPhaseWavySeekBar(
                    fractionProvider = fractionProvider,
                    isPlaying = track.isPlaying,
                    activeColor = barAccent,
                    inactiveColor = inactiveTrackColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                )
            } else {
                CleanLinearSeekBar(
                    fractionProvider = fractionProvider,
                    activeColor = barAccent,
                    inactiveColor = inactiveTrackColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                )
            }
        }

        val clockAccent = zoneTheme?.bottomAccent ?: accentColor
        val clockMuted = zoneTheme?.bottomMuted ?: TextMuted
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatPlayerClock(shownSecond * 1000L),
                style = MaterialTheme.typography.labelLarge.withTabularNumbers().copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    color = clockAccent,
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
                    color = clockMuted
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
    inactiveColor: Color = Color.White.copy(alpha = 0.14f),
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
    Canvas(modifier = modifier) {
        val amplitudeMultiplier = ampState.floatValue
        val wavePhase = wavePhaseState.floatValue
        val cy = size.height / 2f
        val width = size.width
        val clampedFraction = fractionProvider().coerceIn(0f, 1f)
        val splitX = (width * clampedFraction).coerceIn(0f, width)
        val strokePx = 3.5.dp.toPx()

        drawLine(
            color = inactiveColor,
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
    inactiveColor: Color = Color.White.copy(alpha = 0.16f),
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val cy = size.height / 2f
        val splitX = (size.width * fractionProvider().coerceIn(0f, 1f)).coerceIn(0f, size.width)
        drawLine(
            color = inactiveColor,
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
internal fun PlayerTransportControls(
    isPlaying: Boolean,
    accentColor: Color,
    onSeekMinus10: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onSeekPlus10: () -> Unit,
    zoneTheme: PlayerZoneContrastTheme? = null
) {
    val secondaryInk = zoneTheme?.bottomSecondary ?: TextSecondary
    val primaryInk = zoneTheme?.bottomPrimary ?: TextPrimary
    val playBg = zoneTheme?.playButtonBg ?: accentColor
    val playIconTint = zoneTheme?.playButtonIcon ?: Color(0xFF06080C)
    val playBorder = zoneTheme?.playButtonBorder?.takeIf { it.alpha > 0.01f }?.let { BorderStroke(1.dp, it) }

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
                tint = secondaryInk,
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
                tint = primaryInk,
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
            color = playBg,
            border = playBorder,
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
                    tint = playIconTint,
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
                tint = primaryInk,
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
                tint = secondaryInk,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
internal fun PlayerBottomActionPills(
    syncOffsetMs: Int,
    isOffsetPopoverOpen: Boolean,
    isLyricsMode: Boolean,
    hasSyncedLyrics: Boolean,
    accentColor: Color,
    onToggleOffsetPopover: () -> Unit,
    onToggleLyrics: () -> Unit,
    onOpenInfo: () -> Unit,
    zoneTheme: PlayerZoneContrastTheme? = null
) {
    val offsetLabel = if (syncOffsetMs > 0) "+${syncOffsetMs} мс" else "${syncOffsetMs} мс"
    val pillAccent = zoneTheme?.bottomAccent ?: accentColor
    val pillSecondary = zoneTheme?.bottomSecondary ?: TextSecondary
    val pillBg = zoneTheme?.pillSurface ?: SecondaryGlass
    val pillActiveBg = zoneTheme?.pillActiveSurface ?: accentColor.copy(alpha = 0.16f)
    val pillStroke = zoneTheme?.pillStroke ?: SpecularStroke
    val pillActiveStroke = zoneTheme?.pillActiveStroke ?: accentColor.copy(alpha = 0.42f)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PlayerActionPill(
            active = isOffsetPopoverOpen || syncOffsetMs != 0,
            surfaceColor = pillBg,
            activeSurfaceColor = pillActiveBg,
            strokeColor = pillStroke,
            activeStrokeColor = pillActiveStroke,
            onClick = onToggleOffsetPopover,
            modifier = Modifier
                .weight(1f)
                .testTag("player_offset_pill")
        ) {
            Icon(
                imageVector = Icons.Default.Timer,
                contentDescription = null,
                tint = if (isOffsetPopoverOpen || syncOffsetMs != 0) pillAccent else pillSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = offsetLabel,
                style = MaterialTheme.typography.labelMedium.withTabularNumbers().copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    color = if (isOffsetPopoverOpen || syncOffsetMs != 0) pillAccent else pillSecondary,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1
            )
        }

        PlayerActionPill(
            active = isLyricsMode,
            surfaceColor = pillBg,
            activeSurfaceColor = pillActiveBg,
            strokeColor = pillStroke,
            activeStrokeColor = pillActiveStroke,
            onClick = onToggleLyrics,
            modifier = Modifier
                .weight(1f)
                .testTag("player_lyrics_pill")
        ) {
            Icon(
                imageVector = Icons.Default.Lyrics,
                contentDescription = null,
                tint = if (isLyricsMode) pillAccent else pillSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = "Lyrics",
                style = MaterialTheme.typography.labelMedium.copy(
                    color = if (isLyricsMode) pillAccent else pillSecondary,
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
                        .background(pillAccent)
                )
            }
        }

        PlayerActionPill(
            active = false,
            surfaceColor = pillBg,
            activeSurfaceColor = pillActiveBg,
            strokeColor = pillStroke,
            activeStrokeColor = pillActiveStroke,
            onClick = onOpenInfo,
            modifier = Modifier
                .weight(1f)
                .testTag("player_info_pill")
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = pillSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = "Инфо",
                style = MaterialTheme.typography.labelMedium.copy(
                    color = pillSecondary,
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
    surfaceColor: Color,
    activeSurfaceColor: Color,
    strokeColor: Color,
    activeStrokeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (active) activeSurfaceColor else surfaceColor,
        border = BorderStroke(
            0.75.dp,
            if (active) activeStrokeColor else strokeColor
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
internal fun PlayerQuickOffsetBar(
    syncOffsetMs: Int,
    accentColor: Color,
    isPerTrackEditScope: Boolean = false,
    hasCurrentTrackOverride: Boolean = false,
    onSyncOffsetChange: (Int) -> Unit,
    onTogglePerTrackEditScope: (Boolean) -> Unit = {},
    onResetTrackOverride: () -> Unit = {},
    onClose: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SheetSurface,
        border = BorderStroke(0.75.dp, SpecularStroke),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .testTag("player_quick_offset_bar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TrackScopeSegmentedBar(
                    isPerTrackEditScope = isPerTrackEditScope,
                    accentColor = accentColor,
                    onTogglePerTrackEditScope = onTogglePerTrackEditScope,
                    compact = true,
                    modifier = Modifier.weight(1f)
                )
                if (hasCurrentTrackOverride) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = SemanticCoral.copy(alpha = 0.14f),
                        border = BorderStroke(0.5.dp, SemanticCoral.copy(alpha = 0.38f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onResetTrackOverride)
                            .testTag("quick_offset_reset_track_button")
                    ) {
                        Text(
                            text = "Сброс трека",
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = SemanticCoral,
                                fontWeight = FontWeight.SemiBold
                            ),
                            maxLines = 1
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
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
}

@Composable
private fun TrackScopeSegmentedBar(
    isPerTrackEditScope: Boolean,
    accentColor: Color,
    onTogglePerTrackEditScope: (Boolean) -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = NestedSurface,
        border = BorderStroke(0.5.dp, SpecularStroke),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            val allLabel = "Для всех треков"
            val singleLabel = if (compact) "Только этот трек" else "Только для этого трека"
            val padVertical = if (compact) 6.dp else 8.dp

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (!isPerTrackEditScope) accentColor.copy(alpha = 0.22f) else Color.Transparent)
                    .clickable { onTogglePerTrackEditScope(false) }
                    .padding(horizontal = 8.dp, vertical = padVertical)
                    .testTag(if (compact) "quick_scope_all_tracks" else "scope_all_tracks_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = allLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = if (!isPerTrackEditScope) accentColor else TextSecondary,
                        fontWeight = if (!isPerTrackEditScope) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isPerTrackEditScope) accentColor.copy(alpha = 0.22f) else Color.Transparent)
                    .clickable { onTogglePerTrackEditScope(true) }
                    .padding(horizontal = 8.dp, vertical = padVertical)
                    .testTag(if (compact) "quick_scope_this_track" else "scope_this_track_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = singleLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = if (isPerTrackEditScope) accentColor else TextSecondary,
                        fontWeight = if (isPerTrackEditScope) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PlayerStyleSettingsSheet(
    styleConfig: PlayerStyleConfig,
    track: NowPlayingData,
    livingPalette: LivingPaletteState,
    backgroundStyle: BackgroundStyle = BackgroundStyle.APPLE_MUSIC,
    dynamicBackgroundEnabled: Boolean = true,
    backgroundVibrancyFloat: Float,
    accentColor: Color,
    hasCurrentTrackOverride: Boolean = false,
    isPerTrackEditScope: Boolean = false,
    onUpdateStyle: ((PlayerStyleConfig) -> PlayerStyleConfig) -> Unit,
    onBackgroundStyleChange: (BackgroundStyle) -> Unit = {},
    onToggleDynamicBackground: (Boolean) -> Unit = {},
    onBackgroundVibrancyFloatChange: (Float) -> Unit,
    onTogglePerTrackEditScope: (Boolean) -> Unit = {},
    onResetTrackOverride: () -> Unit = {},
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Стиль плеера (живое превью)",
                    style = MaterialTheme.typography.titleMedium.copy(
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    ),
                    modifier = Modifier.weight(1f)
                )
                if (hasCurrentTrackOverride) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = accentColor.copy(alpha = 0.16f),
                        border = BorderStroke(0.5.dp, accentColor.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "Свой стиль",
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = accentColor,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TrackScopeSegmentedBar(
                    isPerTrackEditScope = isPerTrackEditScope,
                    accentColor = accentColor,
                    onTogglePerTrackEditScope = onTogglePerTrackEditScope,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = if (isPerTrackEditScope) {
                        "Изменения применяются только к «${track.title.ifBlank { "этому треку" }}» и сохраняются между запусками."
                    } else {
                        "Изменения обновляют общий стиль по умолчанию для всех треков."
                    },
                    style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                )
            }

            if (hasCurrentTrackOverride) {
                GraphiteGlassButton(
                    onClick = onResetTrackOverride,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reset_track_override_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = null,
                        tint = SemanticCoral,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Сбросить для этого трека",
                        style = MaterialTheme.typography.labelMedium.copy(color = SemanticCoral)
                    )
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)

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

            StyleChipSection(
                label = "Стиль градиента",
                options = BackgroundStyle.entries.map { it to it.label },
                selected = backgroundStyle,
                accentColor = accentColor,
                tagPrefix = "player_bg_style_chip",
                onSelect = onBackgroundStyleChange
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Движение фона",
                        style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary, fontWeight = FontWeight.Medium)
                    )
                    Text(
                        text = "Плавная анимация палитры и шейдера",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                    )
                }
                ExpressiveGlassSwitch(
                    checked = dynamicBackgroundEnabled,
                    onCheckedChange = onToggleDynamicBackground,
                    modifier = Modifier.testTag("player_dynamic_bg_switch")
                )
            }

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
internal fun PlayerTrackInfoSheet(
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
