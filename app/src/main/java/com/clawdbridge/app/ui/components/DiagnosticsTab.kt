package com.clawdbridge.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Http
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.heightIn
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clawdbridge.app.diagnostics.CrashReportManager
import com.clawdbridge.app.diagnostics.FpsMetricsSnapshot
import com.clawdbridge.app.diagnostics.FpsMetricsTracker
import com.clawdbridge.app.filter.AppFilterManager
import com.clawdbridge.app.filter.DiscoveredMediaApp
import com.clawdbridge.app.lyrics.LyricsDiagnosticStatus
import com.clawdbridge.app.lyrics.LyricsProviderDiagnosticEntry
import com.clawdbridge.app.lyrics.LyricsProvidersDiagnosticReport
import com.clawdbridge.app.network.NetworkLogEntry
import com.clawdbridge.app.network.NetworkLogStore
import com.clawdbridge.app.server.LocalHttpServer
import com.clawdbridge.app.state.BackgroundStyle
import com.clawdbridge.app.state.BackgroundVibrancy
import com.clawdbridge.app.state.MediaBridgeStateHolder
import com.clawdbridge.app.storage.BackupFileWriter
import com.clawdbridge.app.ui.theme.CardSurfaceDense
import com.clawdbridge.app.ui.theme.HairlineDivider
import com.clawdbridge.app.ui.theme.JetBrainsMonoFontFamily
import com.clawdbridge.app.ui.theme.LivingPaletteState
import com.clawdbridge.app.ui.theme.MintCta
import com.clawdbridge.app.ui.theme.MintCtaContent
import com.clawdbridge.app.ui.theme.NestedSurface
import com.clawdbridge.app.ui.theme.SecondaryGlass
import com.clawdbridge.app.ui.theme.SecondaryGlassText
import com.clawdbridge.app.ui.theme.SemanticAmber
import com.clawdbridge.app.ui.theme.SemanticCoral
import com.clawdbridge.app.ui.theme.SemanticEmerald
import com.clawdbridge.app.ui.theme.SheetScrim
import com.clawdbridge.app.ui.theme.SheetSurface
import com.clawdbridge.app.ui.theme.SpecularStroke
import com.clawdbridge.app.ui.theme.TextMuted
import com.clawdbridge.app.ui.theme.TextPrimary
import com.clawdbridge.app.ui.theme.TextSecondary
import com.clawdbridge.app.ui.theme.withTabularNumbers
import com.clawdbridge.app.util.AppMetadataResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.roundToInt

data class TestApiResult(
    val isSuccess: Boolean,
    val endpoint: String,
    val headerTitle: String,
    val latencyMs: Long,
    val content: String
)

private data class EndpointSpec(
    val methodTag: String,
    val path: String,
    val fullUrl: String
)

private val LOCAL_ENDPOINTS = listOf(
    EndpointSpec("GET", "/now-playing", "http://127.0.0.1:44444/now-playing"),
    EndpointSpec("SSE", "/events", "http://127.0.0.1:44444/events"),
    EndpointSpec("IMG", "/artwork", "http://127.0.0.1:44444/artwork"),
    EndpointSpec("TXT", "/lyrics", "http://127.0.0.1:44444/lyrics")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsTab(
    context: Context,
    livingPalette: LivingPaletteState,
    artworkBitmap: Bitmap?,
    isServerRunning: Boolean,
    syncOffsetMs: Int,
    onSyncOffsetChange: (Int) -> Unit,
    artworkDebugStatus: String,
    backupTargetPath: String,
    isNotificationAccessGranted: Boolean,
    isBatteryOptIgnored: Boolean,
    dynamicBackgroundEnabled: Boolean,
    onToggleDynamicBackground: (Boolean) -> Unit,
    backgroundStyle: BackgroundStyle,
    onBackgroundStyleChange: (BackgroundStyle) -> Unit,
    backgroundVibrancy: BackgroundVibrancy = BackgroundVibrancy.BALANCE,
    onBackgroundVibrancyChange: (BackgroundVibrancy) -> Unit = {},
    backgroundVibrancyFloat: Float = backgroundVibrancy.toFloatValue(),
    onBackgroundVibrancyFloatChange: (Float) -> Unit = { onBackgroundVibrancyChange(BackgroundVibrancy.fromFloat(it)) },
    autoResetSyncOffset: Boolean = true,
    onToggleAutoResetSyncOffset: (Boolean) -> Unit = {},
    onSliderDragChange: (Boolean) -> Unit = {},
    onForceRebind: () -> Unit,
    openUpdateSheetRequested: Boolean = false,
    onConsumeOpenUpdateSheet: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var apiTestResult by remember { mutableStateOf<TestApiResult?>(null) }
    var isTestingApi by remember { mutableStateOf(false) }
    var showNetworkLogSheet by remember { mutableStateOf(false) }
    val requestCount by MediaBridgeStateHolder.requestCount.collectAsStateWithLifecycle()
    val activeSseClients by LocalHttpServer.activeSseClients.collectAsStateWithLifecycle()
    val isFilterEnabled by AppFilterManager.isFilterEnabled.collectAsStateWithLifecycle()
    val ignoredPackages by AppFilterManager.ignoredPackages.collectAsStateWithLifecycle()
    val discoveredApps by AppFilterManager.discoveredApps.collectAsStateWithLifecycle()
    val backupWrittenTime by BackupFileWriter.lastWrittenTime.collectAsStateWithLifecycle()
    val backupFileSize by BackupFileWriter.lastFileSize.collectAsStateWithLifecycle()
    val networkEntries by NetworkLogStore.entries.collectAsStateWithLifecycle()
    val networkErrorCount by NetworkLogStore.errorCount.collectAsStateWithLifecycle()
    val fpsSnapshot by FpsMetricsTracker.snapshot.collectAsStateWithLifecycle()
    val isDiagnosticsFpsEnabled by FpsMetricsTracker.isDiagnosticsSamplingEnabled.collectAsStateWithLifecycle()
    val isMiniOverlayEnabled by FpsMetricsTracker.isMiniOverlayEnabled.collectAsStateWithLifecycle()
    val hasLastCrash by CrashReportManager.hasLastCrash.collectAsStateWithLifecycle()
    val lyricsDiagnosticsRunning by MediaBridgeStateHolder.lyricsDiagnosticsRunning.collectAsStateWithLifecycle()
    val lyricsDiagnosticsReport by MediaBridgeStateHolder.lyricsDiagnosticsReport.collectAsStateWithLifecycle()
    val currentTrack by MediaBridgeStateHolder.playerUiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        CrashReportManager.refreshHasCrash(context)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        HttpServerDiagnosticsCard(
            livingPalette = livingPalette,
            artworkBitmap = artworkBitmap,
            isServerRunning = isServerRunning,
            requestCount = requestCount,
            activeSseClients = activeSseClients,
            artworkDebugStatus = artworkDebugStatus,
            networkLogCount = networkEntries.size,
            networkErrorCount = networkErrorCount,
            onOpenNetworkLog = { showNetworkLogSheet = true },
            onCopyUrl = { urlToCopy ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Clawd Bridge API", urlToCopy))
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                Toast.makeText(context, "Скопировано: $urlToCopy", Toast.LENGTH_SHORT).show()
            },
            onTestNowPlaying = {
                coroutineScope.launch {
                    isTestingApi = true
                    apiTestResult = testLocalEndpoint("http://127.0.0.1:44444/now-playing", "/now-playing", 1500)
                    isTestingApi = false
                }
            },
            onTestSse = {
                coroutineScope.launch {
                    isTestingApi = true
                    apiTestResult = testSseEndpoint("http://127.0.0.1:44444/events")
                    isTestingApi = false
                }
            },
            onTestLyrics = {
                coroutineScope.launch {
                    isTestingApi = true
                    apiTestResult = testLocalEndpoint("http://127.0.0.1:44444/lyrics", "/lyrics", 6000)
                    isTestingApi = false
                }
            },
            isTestingApi = isTestingApi
        )

        LyricsDiagnosticsCard(
            livingPalette = livingPalette,
            isRunning = lyricsDiagnosticsRunning,
            report = lyricsDiagnosticsReport,
            hasCurrentTrack = currentTrack.hasMedia && (currentTrack.artist.isNotBlank() || currentTrack.title.isNotBlank()),
            currentArtist = currentTrack.artist,
            currentTitle = currentTrack.title,
            currentDurationMs = currentTrack.durationMs,
            onRunDiagnostics = { artist, title, durationMs, ignoreCooldown ->
                MediaBridgeStateHolder.runLyricsProvidersDiagnostics(
                    artist = artist,
                    title = title,
                    trackDurationMs = durationMs,
                    ignoreCooldown = ignoreCooldown
                )
            },
            onCopySummary = { summaryText ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Clawd Bridge Lyrics Diagnostics", summaryText))
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                Toast.makeText(context, "Итог проверки скопирован", Toast.LENGTH_SHORT).show()
            }
        )

        PerformanceFpsCard(
            snapshot = fpsSnapshot,
            isSamplingEnabled = isDiagnosticsFpsEnabled,
            onToggleSampling = { FpsMetricsTracker.setDiagnosticsSamplingEnabled(it) },
            isOverlayEnabled = isMiniOverlayEnabled,
            onToggleOverlay = { FpsMetricsTracker.setMiniOverlayEnabled(it) },
            onResetStats = {
                FpsMetricsTracker.reset()
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                Toast.makeText(context, "Статистика FPS сброшена", Toast.LENGTH_SHORT).show()
            }
        )

        DeveloperReportAndCrashCard(
            context = context,
            hasLastCrash = hasLastCrash,
            onCopyReport = {
                val reportText = CrashReportManager.buildDeveloperReport(
                    context = context,
                    isNotificationAccessGranted = isNotificationAccessGranted,
                    isBatteryOptIgnored = isBatteryOptIgnored
                )
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Clawd Bridge Diagnostics Report", reportText))
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                Toast.makeText(context, "Отчёт скопирован", Toast.LENGTH_SHORT).show()
            },
            onCopyLastCrash = {
                val crashText = CrashReportManager.readLastCrash(context)
                if (!crashText.isNullOrBlank()) {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Clawd Bridge Crash Log", crashText))
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    Toast.makeText(context, "Последний краш скопирован", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Файл краша не найден", Toast.LENGTH_SHORT).show()
                }
            },
            onClearLastCrash = {
                CrashReportManager.clearLastCrash(context)
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                Toast.makeText(context, "Лог краша очищен", Toast.LENGTH_SHORT).show()
            }
        )

        SyncOffsetCard(
            syncOffsetMs = syncOffsetMs,
            onSyncOffsetChange = onSyncOffsetChange,
            autoResetSyncOffset = autoResetSyncOffset,
            onToggleAutoResetSyncOffset = onToggleAutoResetSyncOffset,
            onSliderDragChange = onSliderDragChange
        )

        AppFilterCard(
            isFilterEnabled = isFilterEnabled,
            ignoredPackages = ignoredPackages,
            discoveredApps = discoveredApps,
            onToggleFilter = { AppFilterManager.setFilterEnabled(it) },
            onAddPackage = { AppFilterManager.addPackage(it) },
            onRemovePackage = { AppFilterManager.removePackage(it) },
            onTogglePreset = { packages, currentlySelected ->
                if (currentlySelected) AppFilterManager.removePackages(packages)
                else AppFilterManager.addPackages(packages)
            },
            onClearAll = { AppFilterManager.clearAll() }
        )

        BackupStorageCard(
            context = context,
            targetPath = backupTargetPath,
            lastWrittenTime = backupWrittenTime,
            fileSize = backupFileSize
        )

        SystemAndServiceSection(
            context = context,
            livingPalette = livingPalette,
            isNotificationAccessGranted = isNotificationAccessGranted,
            isBatteryOptIgnored = isBatteryOptIgnored,
            dynamicBackgroundEnabled = dynamicBackgroundEnabled,
            onToggleDynamicBackground = onToggleDynamicBackground,
            backgroundStyle = backgroundStyle,
            onBackgroundStyleChange = onBackgroundStyleChange,
            backgroundVibrancyFloat = backgroundVibrancyFloat,
            onBackgroundVibrancyFloatChange = onBackgroundVibrancyFloatChange,
            onSliderDragChange = onSliderDragChange,
            onForceRebind = onForceRebind,
            openUpdateSheetRequested = openUpdateSheetRequested,
            onConsumeOpenUpdateSheet = onConsumeOpenUpdateSheet
        )
    }

    // ModalBottomSheet API Response Viewer
    apiTestResult?.let { result ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { apiTestResult = null },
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = result.endpoint,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                color = TextPrimary
                            )
                        )
                        Text(
                            text = "${result.headerTitle} • ${result.latencyMs} мс",
                            style = MaterialTheme.typography.labelMedium.withTabularNumbers().copy(
                                color = if (result.isSuccess) SemanticEmerald else SemanticCoral,
                                fontFamily = JetBrainsMonoFontFamily
                            )
                        )
                    }

                    IconButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("API Response", result.content))
                            Toast.makeText(context, "Ответ скопирован", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Копировать ответ",
                            tint = SecondaryGlassText
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = NestedSurface,
                    border = BorderStroke(0.5.dp, SpecularStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = result.content.ifBlank { "(пустой ответ)" },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            color = if (result.isSuccess) MintCta else SemanticCoral
                        )
                    )
                }
            }
        }
    }
    if (showNetworkLogSheet) {
        NetworkLogBottomSheet(
            entries = networkEntries,
            errorCount = networkErrorCount,
            onClear = { NetworkLogStore.clear() },
            onDismiss = { showNetworkLogSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NetworkLogBottomSheet(
    entries: List<NetworkLogEntry>,
    errorCount: Int,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var onlyErrors by remember { mutableStateOf(false) }
    val filteredEntries = remember(entries, onlyErrors) {
        if (onlyErrors) entries.filter { it.isError } else entries
    }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Журнал сети (${entries.size}/${NetworkLogStore.MAX_ENTRIES})",
                        style = MaterialTheme.typography.titleLarge.withTabularNumbers().copy(color = TextPrimary)
                    )
                    Text(
                        text = "Ошибок / лимитов: $errorCount",
                        style = MaterialTheme.typography.labelMedium.withTabularNumbers().copy(
                            color = if (errorCount > 0) SemanticCoral else TextMuted
                        )
                    )
                }

                TextButton(
                    onClick = onClear,
                    enabled = entries.isNotEmpty(),
                    modifier = Modifier.testTag("network_log_clear_button")
                ) {
                    Text(
                        text = "Очистить",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (entries.isNotEmpty()) SemanticCoral else TextMuted
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = onlyErrors,
                    onClick = { onlyErrors = !onlyErrors },
                    label = {
                        Text(
                            text = "Только ошибки ($errorCount)",
                            style = MaterialTheme.typography.labelMedium.withTabularNumbers()
                        )
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = NestedSurface,
                        labelColor = TextSecondary,
                        selectedContainerColor = SemanticCoral.copy(alpha = 0.18f),
                        selectedLabelColor = SemanticCoral
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = onlyErrors,
                        borderColor = SpecularStroke,
                        selectedBorderColor = SemanticCoral.copy(alpha = 0.40f)
                    ),
                    modifier = Modifier.testTag("network_log_errors_filter")
                )
            }

            if (filteredEntries.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = NestedSurface,
                    border = BorderStroke(0.5.dp, SpecularStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (onlyErrors) "Сетевых ошибок не зафиксировано." else "Журнал исходящих HTTP-запросов пока пуст.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    filteredEntries.forEach { entry ->
                        val statusText = when {
                            entry.isCooldownBlocked -> "COOLDOWN"
                            entry.errorType != null -> entry.errorType
                            entry.httpCode != null -> "HTTP ${entry.httpCode}"
                            else -> "—"
                        }
                        val statusColor = when {
                            entry.isCooldownBlocked || entry.errorType != null -> SemanticCoral
                            entry.httpCode != null && (entry.httpCode == 403 || entry.httpCode == 429 || entry.httpCode >= 500) -> SemanticCoral
                            entry.httpCode != null && entry.httpCode in 200..399 -> SemanticEmerald
                            else -> TextSecondary
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = NestedSurface,
                            border = BorderStroke(0.5.dp, SpecularStroke),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = SecondaryGlass
                                        ) {
                                            Text(
                                                text = entry.category.label,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    color = MintCta,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            )
                                        }
                                        Text(
                                            text = NetworkLogStore.formatTimestampHHmmss(entry.timestampMs),
                                            style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                                                fontFamily = JetBrainsMonoFontFamily,
                                                color = TextMuted
                                            )
                                        )
                                        Text(
                                            text = "${entry.durationMs} мс",
                                            style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                                                fontFamily = JetBrainsMonoFontFamily,
                                                color = TextMuted
                                            )
                                        )
                                    }

                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            color = statusColor
                                        )
                                    )
                                }

                                Text(
                                    text = "${entry.method} ${entry.host}${entry.pathAndQuery}",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = TextSecondary
                                    ),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )

                                if (entry.rateLimitRemaining != null) {
                                    val resetSuffix = entry.rateLimitResetEpochSec?.let { epoch ->
                                        " • сброс ${NetworkLogStore.formatTimestampHHmm(epoch * 1000L)}"
                                    } ?: ""
                                    Text(
                                        text = "X-RateLimit-Remaining: ${entry.rateLimitRemaining}$resetSuffix",
                                        style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            color = if (entry.rateLimitRemaining <= 5) SemanticCoral else TextMuted
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HttpServerDiagnosticsCard(
    livingPalette: LivingPaletteState,
    artworkBitmap: Bitmap?,
    isServerRunning: Boolean,
    requestCount: Long,
    activeSseClients: Int,
    artworkDebugStatus: String,
    networkLogCount: Int,
    networkErrorCount: Int,
    onOpenNetworkLog: () -> Unit,
    onCopyUrl: (String) -> Unit,
    onTestNowPlaying: () -> Unit,
    onTestSse: () -> Unit,
    onTestLyrics: () -> Unit,
    isTestingApi: Boolean
) {
    var copiedPath by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(copiedPath) {
        if (copiedPath != null) {
            delay(1500L)
            copiedPath = null
        }
    }

    val validBmp = remember(artworkBitmap) {
        artworkBitmap?.takeIf { !it.isRecycled }
    }
    val previewBmp = remember(validBmp) {
        validBmp?.asImageBitmap()
    }
    val effectiveArtworkStatus = remember(validBmp, artworkDebugStatus) {
        if (validBmp != null && (artworkDebugStatus.isBlank() || artworkDebugStatus == "Ожидание трека")) {
            "Готова • ${validBmp.width}×${validBmp.height}"
        } else {
            artworkDebugStatus
        }
    }

    FrostedGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("http_server_diagnostics_card"),
        containerColor = CardSurfaceDense,
        cornerRadius = 24.dp
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Http,
                        contentDescription = null,
                        tint = SemanticEmerald
                    )
                    Text(
                        text = "Локальный сервер",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = NestedSurface
                    ) {
                        Text(
                            text = "SSE: $activeSseClients",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                color = SemanticEmerald
                            )
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = NestedSurface
                    ) {
                        Text(
                            text = "$requestCount запр.",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                color = TextSecondary
                            )
                        )
                    }
                }
            }

            // Unified endpoint block with 0.5dp HairlineDividers
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = NestedSurface,
                border = BorderStroke(0.5.dp, SpecularStroke),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    LOCAL_ENDPOINTS.forEachIndexed { idx, ep ->
                        val isCopied = copiedPath == ep.path
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    copiedPath = ep.path
                                    onCopyUrl(ep.fullUrl)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = SecondaryGlass
                            ) {
                                Text(
                                    text = ep.methodTag,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = MintCta,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }

                            Text(
                                text = "127.0.0.1:44444${ep.path}",
                                style = MaterialTheme.typography.bodySmall.withTabularNumbers().copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = TextPrimary
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )

                            Icon(
                                imageVector = if (isCopied) Icons.Default.Check else Icons.Default.ContentCopy,
                                contentDescription = "Копировать ${ep.fullUrl}",
                                tint = if (isCopied) SemanticEmerald else TextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        if (idx < LOCAL_ENDPOINTS.lastIndex) {
                            HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)
                        }
                    }
                }
            }

            // Artwork status & mini preview
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = NestedSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(SecondaryGlass),
                        contentAlignment = Alignment.Center
                    ) {
                        if (previewBmp != null) {
                            Image(
                                bitmap = previewBmp,
                                contentDescription = "Мини-превью обложки",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Album,
                                contentDescription = null,
                                tint = TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Text(
                        text = "Обложка: $effectiveArtworkStatus",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            color = TextSecondary
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Unified calm frosted graphite test buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GraphiteGlassButton(
                    onClick = onTestNowPlaying,
                    enabled = !isTestingApi && isServerRunning,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("test_api_button")
                ) {
                    if (isTestingApi) {
                        WaveLoadingDots(
                            color = SecondaryGlassText,
                            timeSecondsState = livingPalette.uiTimeSecondsState,
                            modifier = Modifier.size(width = 20.dp, height = 14.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "GET /now-playing",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                GraphiteGlassButton(
                    onClick = onTestSse,
                    enabled = !isTestingApi && isServerRunning,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("test_sse_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Тест SSE",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1
                    )
                }
            }

            GraphiteGlassButton(
                onClick = onTestLyrics,
                enabled = !isTestingApi && isServerRunning,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("test_lyrics_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Lyrics,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Тест GET /lyrics",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            // Compact Network Log row with error count badge
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = NestedSurface,
                border = BorderStroke(0.5.dp, SpecularStroke),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenNetworkLog)
                    .testTag("open_network_log_button")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = if (networkErrorCount > 0) SemanticCoral else MintCta,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Журнал сети",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = TextPrimary,
                                fontWeight = FontWeight.Medium
                            )
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (networkErrorCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = SemanticCoral.copy(alpha = 0.18f)
                            ) {
                                Text(
                                    text = "$networkErrorCount ош.",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = SemanticCoral,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = SecondaryGlass
                        ) {
                            Text(
                                text = "$networkLogCount запр.",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LyricsDiagnosticsCard(
    livingPalette: LivingPaletteState,
    isRunning: Boolean,
    report: LyricsProvidersDiagnosticReport?,
    hasCurrentTrack: Boolean,
    currentArtist: String,
    currentTitle: String,
    currentDurationMs: Long,
    onRunDiagnostics: (artist: String, title: String, durationMs: Long, ignoreCooldown: Boolean) -> Unit,
    onCopySummary: (String) -> Unit
) {
    var artistInput by remember { mutableStateOf("The Weeknd") }
    var titleInput by remember { mutableStateOf("Blinding Lights") }
    var ignoreCooldown by remember { mutableStateOf(false) }

    FrostedGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lyrics_diagnostics_card"),
        containerColor = CardSurfaceDense,
        cornerRadius = 24.dp
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lyrics,
                        contentDescription = null,
                        tint = MintCta,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Проверка источников лирики",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                        )
                        Text(
                            text = "Параллельный опрос всех 9 провайдеров (~5 с)",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                        )
                    }
                }

                if (report != null) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = NestedSurface,
                        border = BorderStroke(0.5.dp, SpecularStroke)
                    ) {
                        Text(
                            text = "${report.totalDurationMs} мс",
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MintCta,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextField(
                    value = artistInput,
                    onValueChange = { artistInput = it },
                    label = {
                        Text(
                            text = "Исполнитель",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = TextPrimary),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = NestedSurface,
                        unfocusedContainerColor = NestedSurface,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("lyrics_diag_artist_input")
                )

                TextField(
                    value = titleInput,
                    onValueChange = { titleInput = it },
                    label = {
                        Text(
                            text = "Название",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = TextPrimary),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = NestedSurface,
                        unfocusedContainerColor = NestedSurface,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("lyrics_diag_title_input")
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { ignoreCooldown = !ignoreCooldown }
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Игнорировать паузы (cooldown)",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    )
                    Text(
                        text = "Покажет реальный ответ даже временно отключённых провайдеров",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                    )
                }
                ExpressiveGlassSwitch(
                    checked = ignoreCooldown,
                    onCheckedChange = { ignoreCooldown = it },
                    modifier = Modifier.testTag("lyrics_diag_ignore_cooldown_switch")
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MintCtaButton(
                    onClick = {
                        val safeArtist = artistInput.trim().ifBlank { "The Weeknd" }
                        val safeTitle = titleInput.trim().ifBlank { "Blinding Lights" }
                        artistInput = safeArtist
                        titleInput = safeTitle
                        val duration = if (safeArtist.equals("The Weeknd", ignoreCase = true) &&
                            safeTitle.equals("Blinding Lights", ignoreCase = true)
                        ) 200_000L else 0L
                        onRunDiagnostics(safeArtist, safeTitle, duration, ignoreCooldown)
                    },
                    enabled = !isRunning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("run_lyrics_diagnostics_button")
                ) {
                    if (isRunning) {
                        WaveLoadingDots(
                            color = MintCtaContent,
                            timeSecondsState = livingPalette.uiTimeSecondsState,
                            modifier = Modifier.size(width = 22.dp, height = 14.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Идёт опрос источников...",
                            style = MaterialTheme.typography.labelLarge
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Проверить все источники",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                if (hasCurrentTrack) {
                    GraphiteGlassButton(
                        onClick = {
                            val a = currentArtist.trim()
                            val t = currentTitle.trim()
                            artistInput = a
                            titleInput = t
                            onRunDiagnostics(a, t, currentDurationMs, ignoreCooldown)
                        },
                        enabled = !isRunning,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("run_lyrics_diagnostics_current_track_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Album,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Текущий трек: ${currentTitle.ifBlank { currentArtist }}",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (isRunning) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = NestedSurface,
                    border = BorderStroke(0.5.dp, SpecularStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        WaveLoadingDots(
                            color = MintCta,
                            timeSecondsState = livingPalette.uiTimeSecondsState,
                            modifier = Modifier.size(width = 24.dp, height = 14.dp)
                        )
                        Text(
                            text = "Параллельно опрашиваем 9 источников (таймаут ~5 с на каждый)...",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                        )
                    }
                }
            }

            if (report != null) {
                Text(
                    text = "Проверено: ${report.artist.ifBlank { "—" }} — ${report.title.ifBlank { "—" }}",
                    style = MaterialTheme.typography.labelSmall.copy(color = TextMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = NestedSurface,
                    border = BorderStroke(0.5.dp, SpecularStroke),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        report.entries.forEachIndexed { idx, entry ->
                            LyricsDiagnosticEntryRow(entry = entry)
                            if (idx < report.entries.lastIndex) {
                                HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)
                            }
                        }
                    }
                }

                GraphiteGlassButton(
                    onClick = { onCopySummary(report.formatSummaryText()) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("copy_lyrics_diagnostics_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Скопировать итог проверки",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LyricsDiagnosticEntryRow(entry: LyricsProviderDiagnosticEntry) {
    val badgeColor = when (entry.status) {
        LyricsDiagnosticStatus.SYNCED -> SemanticEmerald
        LyricsDiagnosticStatus.PLAIN -> MintCta
        LyricsDiagnosticStatus.NOT_FOUND -> TextMuted
        LyricsDiagnosticStatus.RATE_LIMITED -> SemanticAmber
        LyricsDiagnosticStatus.BLOCKED,
        LyricsDiagnosticStatus.UNAVAILABLE_ANTIBOT,
        LyricsDiagnosticStatus.DEAD_OR_MISSING,
        LyricsDiagnosticStatus.NETWORK_ERROR -> SemanticCoral
    }
    val httpText = entry.httpCode?.takeIf { it > 0 }?.let { "HTTP $it" } ?: "HTTP —"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = entry.providerName,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = TextPrimary,
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (entry.wasInCooldown) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = SemanticAmber.copy(alpha = 0.16f),
                        border = BorderStroke(0.5.dp, SemanticAmber.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = if (entry.cooldownUntilLabel != null) {
                                "в паузе до ${entry.cooldownUntilLabel}"
                            } else {
                                "в паузе"
                            },
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                color = SemanticAmber
                            )
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = SecondaryGlass
                ) {
                    Text(
                        text = httpText,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            color = TextSecondary
                        )
                    )
                }
                Text(
                    text = "${entry.latencyMs} мс",
                    style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        color = TextMuted
                    )
                )
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = badgeColor.copy(alpha = 0.16f),
                border = BorderStroke(0.5.dp, badgeColor.copy(alpha = 0.38f))
            ) {
                Text(
                    text = entry.statusDetail,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                        color = badgeColor,
                        fontWeight = FontWeight.SemiBold
                    )
                )
            }
        }
    }
}

@Composable
private fun PerformanceFpsCard(
    snapshot: FpsMetricsSnapshot,
    isSamplingEnabled: Boolean,
    onToggleSampling: (Boolean) -> Unit,
    isOverlayEnabled: Boolean,
    onToggleOverlay: (Boolean) -> Unit,
    onResetStats: () -> Unit
) {
    val isTrackingActive = isSamplingEnabled || isOverlayEnabled
    val hasSamples = snapshot.sampleCount > 0
    val refreshLabel = "${snapshot.refreshRateHz.roundToInt()} Гц"

    FrostedGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("performance_fps_card"),
        containerColor = CardSurfaceDense,
        cornerRadius = 24.dp
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Speed,
                        contentDescription = null,
                        tint = if (isTrackingActive) MintCta else TextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Производительность (FPS)",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = NestedSurface,
                    border = BorderStroke(0.5.dp, SpecularStroke)
                ) {
                    Text(
                        text = refreshLabel,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MintCta,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                }
            }

            // Metrics surface (2x2 or 2x3 compact cells)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = NestedSurface,
                border = BorderStroke(0.5.dp, SpecularStroke),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FpsMetricCell(
                            label = "FPS (тек / ср)",
                            value = if (hasSamples) {
                                "${snapshot.currentFps.roundToInt()} / ${snapshot.averageFps.roundToInt()}"
                            } else "—",
                            valueColor = if (!hasSamples) TextMuted else {
                                val target = if (snapshot.refreshRateHz > 65f) snapshot.refreshRateHz * 0.78f else 52f
                                if (snapshot.currentFps >= target) SemanticEmerald else SemanticAmber
                            },
                            modifier = Modifier.weight(1f)
                        )
                        FpsMetricCell(
                            label = "Медиана кадра",
                            value = if (hasSamples) "${String.format(Locale.US, "%.2f", snapshot.medianFrameMs)} мс" else "—",
                            valueColor = if (hasSamples) TextPrimary else TextMuted,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)

                    val dropThresholdMs = (1000f / snapshot.refreshRateHz.coerceIn(30f, 240f)) * 1.25f

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FpsMetricCell(
                            label = "p95 кадра",
                            value = if (hasSamples) "${String.format(Locale.US, "%.2f", snapshot.p95FrameMs)} мс" else "—",
                            valueColor = when {
                                !hasSamples -> TextMuted
                                snapshot.p95FrameMs <= 16.6f -> SemanticEmerald
                                else -> SemanticCoral
                            },
                            modifier = Modifier.weight(1f)
                        )
                        FpsMetricCell(
                            label = "CPU (медиана)",
                            value = if (hasSamples) "${String.format(Locale.US, "%.2f", snapshot.medianCpuMs)} мс" else "—",
                            valueColor = if (hasSamples) TextPrimary else TextMuted,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FpsMetricCell(
                            label = "GPU (медиана)",
                            value = when {
                                !hasSamples -> "—"
                                snapshot.medianGpuMs >= 0f -> "${String.format(Locale.US, "%.2f", snapshot.medianGpuMs)} мс"
                                else -> "N/A"
                            },
                            valueColor = if (hasSamples && snapshot.medianGpuMs >= 0f) TextPrimary else TextMuted,
                            modifier = Modifier.weight(1f)
                        )
                        FpsMetricCell(
                            label = "Пропуски (>${String.format(Locale.US, "%.1f", dropThresholdMs)} мс)",
                            value = if (hasSamples) "${String.format(Locale.US, "%.1f", snapshot.droppedFramesPercent)}%" else "—",
                            valueColor = when {
                                !hasSamples -> TextMuted
                                snapshot.droppedFramesPercent <= 3f -> SemanticEmerald
                                snapshot.droppedFramesPercent <= 10f -> SemanticAmber
                                else -> SemanticCoral
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FpsMetricCell(
                            label = "> 16.6 мс (60 Гц)",
                            value = if (hasSamples) "${String.format(Locale.US, "%.1f", snapshot.jank60Percent)}%" else "—",
                            valueColor = when {
                                !hasSamples -> TextMuted
                                snapshot.jank60Percent <= 5f -> SemanticEmerald
                                snapshot.jank60Percent <= 15f -> SemanticAmber
                                else -> SemanticCoral
                            },
                            modifier = Modifier.weight(1f)
                        )
                        if (snapshot.refreshRateHz > 65f) {
                            FpsMetricCell(
                                label = "> 8.3 мс ($refreshLabel)",
                                value = if (hasSamples) "${String.format(Locale.US, "%.1f", snapshot.jank120Percent)}%" else "—",
                                valueColor = if (hasSamples) TextSecondary else TextMuted,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isTrackingActive) "Сбор активен (окно ${FpsMetricsTracker.WINDOW_SIZE})" else "Сбор приостановлен",
                            style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                        )
                        Text(
                            text = "Кадров: ${snapshot.sampleCount}/${FpsMetricsTracker.WINDOW_SIZE}",
                            style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                color = TextMuted
                            )
                        )
                    }
                }
            }

            // Toggle: Measure in Diagnostics
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onToggleSampling(!isSamplingEnabled) }
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Замер FPS в диагностике",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    )
                    Text(
                        text = "Слушатель FrameMetrics работает только при включении",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                    )
                }
                ExpressiveGlassSwitch(
                    checked = isSamplingEnabled,
                    onCheckedChange = onToggleSampling,
                    modifier = Modifier.testTag("fps_sampling_switch")
                )
            }

            HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)

            // Toggle: Mini FPS Overlay
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onToggleOverlay(!isOverlayEnabled) }
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Показывать мини-оверлей FPS",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    )
                    Text(
                        text = "Полупрозрачная плашка поверх всех экранов и плеера",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                    )
                }
                ExpressiveGlassSwitch(
                    checked = isOverlayEnabled,
                    onCheckedChange = onToggleOverlay,
                    modifier = Modifier.testTag("fps_overlay_switch")
                )
            }

            GraphiteGlassButton(
                onClick = onResetStats,
                enabled = hasSamples,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("fps_reset_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Сбросить статистику",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun FpsMetricCell(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(color = TextMuted),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.withTabularNumbers().copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold,
                color = valueColor
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun DeveloperReportAndCrashCard(
    context: Context,
    hasLastCrash: Boolean,
    onCopyReport: () -> Unit,
    onCopyLastCrash: () -> Unit,
    onClearLastCrash: () -> Unit
) {
    val crashPreview = remember(hasLastCrash) {
        if (hasLastCrash) {
            CrashReportManager.readLastCrash(context)
                ?.lineSequence()
                ?.take(4)
                ?.joinToString("\n")
                ?.takeIf { it.isNotBlank() }
        } else null
    }

    FrostedGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("developer_report_card"),
        containerColor = CardSurfaceDense,
        cornerRadius = 24.dp
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.BugReport,
                    contentDescription = null,
                    tint = if (hasLastCrash) SemanticCoral else MintCta,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = "Отчёт и падения",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                    )
                    Text(
                        text = "Диагностическая сводка без токенов и секретов",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                    )
                }
            }

            GraphiteGlassButton(
                onClick = onCopyReport,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("copy_developer_report_button")
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Скопировать отчёт",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            if (hasLastCrash) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SemanticCoral.copy(alpha = 0.12f),
                    border = BorderStroke(0.5.dp, SemanticCoral.copy(alpha = 0.36f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Зафиксирован последний краш",
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = SemanticCoral,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                        if (!crashPreview.isNullOrBlank()) {
                            Text(
                                text = crashPreview,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = TextSecondary
                                ),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GraphiteGlassButton(
                        onClick = onCopyLastCrash,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("copy_last_crash_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Скопировать последний краш",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    GraphiteGlassButton(
                        onClick = onClearLastCrash,
                        modifier = Modifier.testTag("clear_last_crash_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Очистить краш",
                            tint = SemanticCoral,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Очистить краш",
                            style = MaterialTheme.typography.labelMedium.copy(color = SemanticCoral),
                            maxLines = 1
                        )
                    }
                }
            } else {
                Text(
                    text = "Последний краш: не зафиксирован",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                )
            }
        }
    }
}

@Composable
private fun SyncOffsetCard(
    syncOffsetMs: Int,
    onSyncOffsetChange: (Int) -> Unit,
    autoResetSyncOffset: Boolean,
    onToggleAutoResetSyncOffset: (Boolean) -> Unit,
    onSliderDragChange: (Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val formattedOffset = if (syncOffsetMs > 0) "+${syncOffsetMs} мс" else "${syncOffsetMs} мс"

    FrostedGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sync_offset_card"),
        containerColor = CardSurfaceDense,
        cornerRadius = 24.dp
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Timer,
                        contentDescription = null,
                        tint = if (syncOffsetMs != 0) MintCta else TextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Сдвиг синхронизации",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                        )
                        Text(
                            text = "Компенсация задержки Bluetooth / плеера",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = NestedSurface
                ) {
                    Text(
                        text = formattedOffset,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium.withTabularNumbers().copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = if (syncOffsetMs != 0) MintCta else TextPrimary
                        )
                    )
                }
            }

            CenteredSyncSlider(
                valueMs = syncOffsetMs,
                onValueChange = { next ->
                    if ((syncOffsetMs < 0 && next >= 0) || (syncOffsetMs > 0 && next <= 0) || (syncOffsetMs != 0 && next == 0)) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onSyncOffsetChange(next)
                },
                onDragActiveChange = onSliderDragChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
            )

            // Connected Button Group: -100 мс | Сброс | +100 мс
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                GraphiteGlassButton(
                    onClick = { onSyncOffsetChange((syncOffsetMs - 100).coerceIn(-2000, 2000)) },
                    shapeOverride = RoundedCornerShape(
                        topStart = 24.dp,
                        bottomStart = 24.dp,
                        topEnd = 8.dp,
                        bottomEnd = 8.dp
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("-100 мс", style = MaterialTheme.typography.labelMedium.withTabularNumbers())
                }

                GraphiteGlassButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSyncOffsetChange(0)
                    },
                    enabled = syncOffsetMs != 0,
                    shapeOverride = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Сброс", style = MaterialTheme.typography.labelMedium)
                }

                GraphiteGlassButton(
                    onClick = { onSyncOffsetChange((syncOffsetMs + 100).coerceIn(-2000, 2000)) },
                    shapeOverride = RoundedCornerShape(
                        topStart = 8.dp,
                        bottomStart = 8.dp,
                        topEnd = 24.dp,
                        bottomEnd = 24.dp
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("+100 мс", style = MaterialTheme.typography.labelMedium.withTabularNumbers())
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onToggleAutoResetSyncOffset(!autoResetSyncOffset) }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Сбрасывать сдвиг при смене трека",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    )
                    Text(
                        text = "Автоматически обнуляет задержку для новой песни",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                    )
                }
                ExpressiveGlassSwitch(
                    checked = autoResetSyncOffset,
                    onCheckedChange = onToggleAutoResetSyncOffset,
                    modifier = Modifier.testTag("auto_reset_offset_switch")
                )
            }
        }
    }
}

@Composable
private fun CenteredSyncSlider(
    valueMs: Int,
    onValueChange: (Int) -> Unit,
    onDragActiveChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var widthPx by remember { mutableIntStateOf(1) }

    fun offsetXToStep(x: Float): Int {
        val ratio = (x / widthPx.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
        val raw = -2000f + ratio * 4000f
        return ((raw / 50f).roundToInt() * 50).coerceIn(-2000, 2000)
    }

    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    widthPx = size.width
                    onValueChange(offsetXToStep(pos.x))
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { onDragActiveChange(true) },
                    onDragEnd = { onDragActiveChange(false) },
                    onDragCancel = { onDragActiveChange(false) }
                ) { change, _ ->
                    change.consume()
                    widthPx = size.width
                    onValueChange(offsetXToStep(change.position.x))
                }
            }
    ) {
        val w = size.width
        val cy = size.height / 2f
        val centerX = w / 2f
        val normalized = (valueMs + 2000f) / 4000f
        val thumbX = (normalized * w).coerceIn(8.dp.toPx(), w - 8.dp.toPx())

        // Base inactive track
        drawLine(
            color = Color.White.copy(alpha = 0.14f),
            start = Offset(8.dp.toPx(), cy),
            end = Offset(w - 8.dp.toPx(), cy),
            strokeWidth = 4.dp.toPx(),
            cap = StrokeCap.Round
        )

        // Center notch at 0 ms
        drawLine(
            color = Color.White.copy(alpha = 0.45f),
            start = Offset(centerX, cy - 7.dp.toPx()),
            end = Offset(centerX, cy + 7.dp.toPx()),
            strokeWidth = 1.5.dp.toPx(),
            cap = StrokeCap.Round
        )

        // Active segment extending outward from center 0 ms
        if (valueMs != 0) {
            drawLine(
                color = MintCta,
                start = Offset(centerX, cy),
                end = Offset(thumbX, cy),
                strokeWidth = 5.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        // Thumb capsule
        drawCircle(
            color = MintCta,
            radius = 9.dp.toPx(),
            center = Offset(thumbX, cy)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppFilterCard(
    isFilterEnabled: Boolean,
    ignoredPackages: Set<String>,
    discoveredApps: List<DiscoveredMediaApp>,
    onToggleFilter: (Boolean) -> Unit,
    onAddPackage: (String) -> Unit,
    onRemovePackage: (String) -> Unit,
    onTogglePreset: (List<String>, Boolean) -> Unit,
    onClearAll: () -> Unit
) {
    val context = LocalContext.current
    var customPackageInput by remember { mutableStateOf("") }

    FrostedGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("app_filter_card"),
        containerColor = CardSurfaceDense,
        cornerRadius = 24.dp
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.FilterAlt,
                        contentDescription = null,
                        tint = if (isFilterEnabled) MintCta else TextMuted
                    )
                    Column {
                        Text(
                            text = "Фильтр приложений (игнор)",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                        )
                        Text(
                            text = if (isFilterEnabled) {
                                "Игнорируется пакетов: ${ignoredPackages.size}"
                            } else {
                                "Выключен — перехватываются все плееры"
                            },
                            style = MaterialTheme.typography.bodySmall.withTabularNumbers().copy(
                                color = TextMuted
                            )
                        )
                    }
                }

                ExpressiveGlassSwitch(
                    checked = isFilterEnabled,
                    onCheckedChange = onToggleFilter,
                    modifier = Modifier.testTag("app_filter_switch")
                )
            }

            AnimatedVisibility(visible = isFilterEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Обнаруженные источники звука:",
                        style = MaterialTheme.typography.labelMedium.copy(color = TextMuted)
                    )

                    if (discoveredApps.isEmpty()) {
                        Text(
                            text = "Воспроизведите любой трек или видео — приложение появится здесь для выбора в 1 тап.",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            discoveredApps.forEach { app ->
                                val isIgnored = app.packageName in ignoredPackages
                                val resolved = remember(app.packageName, app.appLabel) {
                                    AppMetadataResolver.resolveApp(context, app.packageName, app.appLabel)
                                }
                                FilterChip(
                                    selected = isIgnored,
                                    onClick = {
                                        if (isIgnored) onRemovePackage(app.packageName)
                                        else onAddPackage(app.packageName)
                                    },
                                    leadingIcon = resolved.icon?.let { bmp ->
                                        {
                                            Image(
                                                bitmap = bmp,
                                                contentDescription = null,
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .clip(RoundedCornerShape(4.dp))
                                            )
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = resolved.displayName,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = NestedSurface,
                                        labelColor = TextSecondary,
                                        selectedContainerColor = SemanticCoral.copy(alpha = 0.18f),
                                        selectedLabelColor = SemanticCoral
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = isIgnored,
                                        borderColor = SpecularStroke,
                                        selectedBorderColor = SemanticCoral.copy(alpha = 0.35f)
                                    )
                                )
                            }
                        }
                    }

                    Text(
                        text = "Быстрые пресеты:",
                        style = MaterialTheme.typography.labelMedium.copy(color = TextMuted)
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AppFilterManager.presets.forEach { preset ->
                            val isSelected = preset.packages.any { it in ignoredPackages }
                            FilterChip(
                                selected = isSelected,
                                onClick = { onTogglePreset(preset.packages, isSelected) },
                                label = {
                                    Text(
                                        text = preset.title,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = NestedSurface,
                                    labelColor = TextSecondary,
                                    selectedContainerColor = MintCta.copy(alpha = 0.18f),
                                    selectedLabelColor = MintCta
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = SpecularStroke,
                                    selectedBorderColor = MintCta.copy(alpha = 0.35f)
                                )
                            )
                        }
                    }

                    // Capsule input with embedded circular '+' button inside right slot
                    TextField(
                        value = customPackageInput,
                        onValueChange = { customPackageInput = it },
                        placeholder = {
                            Text(
                                text = "Пакет (например com.spotify.music)",
                                style = MaterialTheme.typography.bodySmall.copy(color = TextMuted),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(26.dp),
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            color = TextPrimary
                        ),
                        trailingIcon = {
                            Box(
                                modifier = Modifier
                                    .padding(end = 4.dp)
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(if (customPackageInput.isNotBlank()) MintCta else SecondaryGlass)
                                    .clickable(enabled = customPackageInput.isNotBlank()) {
                                        onAddPackage(customPackageInput)
                                        customPackageInput = ""
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Добавить пакет",
                                    tint = if (customPackageInput.isNotBlank()) MintCtaContent else TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = NestedSurface,
                            unfocusedContainerColor = NestedSurface,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (ignoredPackages.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Список исключений:",
                                style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                            )
                            TextButton(onClick = onClearAll) {
                                Text("Очистить всё", style = MaterialTheme.typography.labelSmall, color = SemanticCoral)
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ignoredPackages.sorted().forEach { pkg ->
                                FilterChip(
                                    selected = true,
                                    onClick = { onRemovePackage(pkg) },
                                    label = {
                                        Text(
                                            text = pkg,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Удалить $pkg",
                                            modifier = Modifier.size(14.dp)
                                        )
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = NestedSurface,
                                        selectedLabelColor = TextSecondary
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = true,
                                        selectedBorderColor = SpecularStroke
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private suspend fun testLocalEndpoint(
    targetUrl: String,
    endpointPath: String,
    timeoutMs: Int = 1500
): TestApiResult = withContext(Dispatchers.IO) {
    var conn: HttpURLConnection? = null
    val startNs = System.nanoTime()
    try {
        val url = URL(targetUrl)
        conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            requestMethod = "GET"
        }
        val code = conn.responseCode
        val msg = conn.responseMessage ?: ""
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val raw = stream?.bufferedReader()?.use { it.readText() } ?: ""
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        val pretty = formatJsonIfPossible(raw)
        TestApiResult(
            isSuccess = (code in 200..299),
            endpoint = endpointPath,
            headerTitle = "HTTP $code $msg".trim(),
            latencyMs = elapsedMs,
            content = pretty
        )
    } catch (e: Exception) {
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        TestApiResult(
            isSuccess = false,
            endpoint = endpointPath,
            headerTitle = e.message ?: e.toString(),
            latencyMs = elapsedMs,
            content = "Не удалось связаться с $targetUrl. Убедитесь, что служба запущена."
        )
    } finally {
        conn?.disconnect()
    }
}

private suspend fun testSseEndpoint(targetUrl: String): TestApiResult = withContext(Dispatchers.IO) {
    var conn: HttpURLConnection? = null
    val startNs = System.nanoTime()
    try {
        val url = URL(targetUrl)
        conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 1500
            readTimeout = 2000
            requestMethod = "GET"
            setRequestProperty("Accept", "text/event-stream")
        }
        val code = conn.responseCode
        val msg = conn.responseMessage ?: ""
        if (code !in 200..299) {
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            return@withContext TestApiResult(
                isSuccess = false,
                endpoint = "/events (SSE)",
                headerTitle = "HTTP $code $msg".trim(),
                latencyMs = elapsedMs,
                content = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
            )
        }
        val lines = mutableListOf<String>()
        conn.inputStream.bufferedReader().use { reader ->
            while (lines.size < 12) {
                val line = reader.readLine() ?: break
                lines.add(line)
                if (line.isEmpty() && lines.any { it.isNotBlank() }) break
            }
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        TestApiResult(
            isSuccess = true,
            endpoint = "/events (SSE)",
            headerTitle = "HTTP $code SSE Stream OK",
            latencyMs = elapsedMs,
            content = lines.joinToString("\n")
        )
    } catch (e: Exception) {
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        TestApiResult(
            isSuccess = false,
            endpoint = "/events (SSE)",
            headerTitle = e.message ?: e.toString(),
            latencyMs = elapsedMs,
            content = "Ошибка проверки SSE $targetUrl"
        )
    } finally {
        conn?.disconnect()
    }
}

private fun formatJsonIfPossible(raw: String): String {
    val trimmed = raw.trim()
    return try {
        when {
            trimmed.startsWith("{") -> JSONObject(trimmed).toString(2)
            trimmed.startsWith("[") -> JSONArray(trimmed).toString(2)
            else -> raw
        }
    } catch (_: Exception) {
        raw
    }
}
