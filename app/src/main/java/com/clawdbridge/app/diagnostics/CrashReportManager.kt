package com.clawdbridge.app.diagnostics

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.clawdbridge.app.BuildConfig
import com.clawdbridge.app.network.NetworkLogEntry
import com.clawdbridge.app.network.NetworkLogStore
import com.clawdbridge.app.state.MediaBridgeStateHolder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/**
 * Installs a fail-safe global UncaughtExceptionHandler persisting the last crash
 * to filesDir/last_crash.txt and formats sanitized developer diagnostic reports.
 */
object CrashReportManager {

    private const val CRASH_FILE_NAME = "last_crash.txt"
    private const val MAX_CRASH_CHARS = 24_000

    private val installed = AtomicBoolean(false)

    private val _hasLastCrash = MutableStateFlow(false)
    val hasLastCrash: StateFlow<Boolean> = _hasLastCrash.asStateFlow()

    fun install(context: Context) {
        val appCtx = context.applicationContext
        refreshHasCrash(appCtx)
        if (!installed.compareAndSet(false, true)) return

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val crashText = formatCrashRecord(
                    threadName = thread.name,
                    throwable = throwable
                )
                getCrashFile(appCtx).writeText(crashText, Charsets.UTF_8)
                _hasLastCrash.value = true
            }
            if (previousHandler != null) {
                previousHandler.uncaughtException(thread, throwable)
            } else {
                Log.e("CrashReportManager", "Uncaught exception in ${thread.name}", throwable)
            }
        }
    }

    fun refreshHasCrash(context: Context) {
        val exists = runCatching {
            val file = getCrashFile(context.applicationContext)
            file.exists() && file.length() > 0L
        }.getOrDefault(false)
        _hasLastCrash.value = exists
    }

    fun readLastCrash(context: Context): String? {
        return runCatching {
            val file = getCrashFile(context.applicationContext)
            if (!file.exists() || file.length() == 0L) null
            else file.readText(Charsets.UTF_8).trim().takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    fun clearLastCrash(context: Context): Boolean {
        val deleted = runCatching {
            val file = getCrashFile(context.applicationContext)
            if (file.exists()) file.delete() else true
        }.getOrDefault(false)
        _hasLastCrash.value = false
        return deleted
    }

    internal fun formatCrashRecord(
        threadName: String,
        throwable: Throwable,
        timestampMs: Long = System.currentTimeMillis()
    ): String {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val stack = sw.toString().take(MAX_CRASH_CHARS)
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US)
        return buildString {
            appendLine("Время: ${sdf.format(Date(timestampMs))}")
            appendLine("Версия приложения: ${BuildConfig.VERSION_NAME} (versionCode=${BuildConfig.VERSION_CODE})")
            appendLine("Устройство: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Поток: $threadName")
            appendLine("---")
            append(stack.trimEnd())
        }
    }

    internal fun sanitizePathForReport(pathAndQuery: String): String {
        return pathAndQuery.replace(
            Regex("""(?i)([?&](?:token|access_token|auth|api_key|key|secret|password)=)[^&\s]+"""),
            "$1<hidden>"
        )
    }

    fun buildDeveloperReport(
        context: Context,
        isNotificationAccessGranted: Boolean,
        isBatteryOptIgnored: Boolean
    ): String {
        val appCtx = context.applicationContext
        val powerManager = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isPowerSaveMode = powerManager?.isPowerSaveMode ?: false
        val postNotificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appCtx,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val fps = FpsMetricsTracker.snapshot.value
        val bgStyle = MediaBridgeStateHolder.backgroundStyle.value
        val dynamicBg = MediaBridgeStateHolder.dynamicBackgroundEnabled.value
        val vibrancyFloat = MediaBridgeStateHolder.backgroundVibrancyFloat.value
        val playerStyle = MediaBridgeStateHolder.playerStyleConfig.value
        val syncOffsetMs = MediaBridgeStateHolder.syncOffsetMs.value
        val autoResetOffset = MediaBridgeStateHolder.autoResetSyncOffset.value
        val serviceConnected = MediaBridgeStateHolder.isServiceConnected.value
        val recentNetworkErrors = NetworkLogStore.entries.value.filter { it.isError }.take(15)
        val lyricsDiagReport = MediaBridgeStateHolder.lyricsDiagnosticsReport.value
        val lastCrash = readLastCrash(appCtx)

        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        return buildString {
            appendLine("=== Clawd Bridge — Отчёт диагностики ===")
            appendLine("Сформирован: ${sdf.format(Date())}")
            appendLine()
            appendLine("[Устройство и приложение]")
            appendLine("Версия: ${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})")
            appendLine("Устройство: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Частота экрана: ${String.format(Locale.US, "%.0f", fps.refreshRateHz)} Гц")
            appendLine("Энергосбережение (isPowerSaveMode): ${if (isPowerSaveMode) "ВКЛ" else "ВЫКЛ"}")
            appendLine()
            appendLine("[Разрешения]")
            appendLine("Доступ к уведомлениям: ${if (isNotificationAccessGranted) "Разрешён" else "Нет"} (служба подключена: ${if (serviceConnected) "да" else "нет"})")
            appendLine("Исключение из оптимизации батареи: ${if (isBatteryOptIgnored) "Да" else "Нет"}")
            appendLine("Уведомления (POST_NOTIFICATIONS): ${if (postNotificationsGranted) "Разрешены" else "Нет"}")
            appendLine()
            appendLine("[Настройки фона и плеера]")
            appendLine("Стиль фона: ${bgStyle.label} (${bgStyle.id}), движение: ${if (dynamicBg) "ВКЛ" else "ВЫКЛ"}")
            appendLine("Сочность фона (vibrancy): ${(vibrancyFloat.coerceIn(0f, 1f) * 100f).roundToInt()}%")
            appendLine("Режим фона плеера (playerBgMode): ${playerStyle.backgroundMode.label} (${playerStyle.backgroundMode.id})")
            appendLine("Блюр лирики: ${playerStyle.lyricsBlurLevel.label} (${playerStyle.lyricsBlurLevel.id})")
            appendLine("Анимация лирики: ${playerStyle.lyricsAnimationStyle.label}, свечение: ${playerStyle.lyricsGlowLevel.label}")
            appendLine("Motion Art: ${if (playerStyle.motionArtEnabled) "ВКЛ" else "ВЫКЛ"}")
            appendLine("Сдвиг лирики: ${syncOffsetMs} мс (автосброс: ${if (autoResetOffset) "ВКЛ" else "ВЫКЛ"})")
            appendLine()
            appendLine("[Производительность (FPS)]")
            if (fps.sampleCount > 0) {
                val dropThresholdMs = (1000f / fps.refreshRateHz.coerceIn(30f, 240f)) * 1.25f
                val gpuLabel = if (fps.medianGpuMs >= 0f) {
                    "${String.format(Locale.US, "%.2f", fps.medianGpuMs)} мс"
                } else {
                    "N/A"
                }
                appendLine("Кадров в окне: ${fps.sampleCount} (из ${FpsMetricsTracker.WINDOW_SIZE})")
                appendLine("FPS (тек / ср): ${String.format(Locale.US, "%.1f", fps.currentFps)} / ${String.format(Locale.US, "%.1f", fps.averageFps)}")
                appendLine("Время кадра (медиана / p95): ${String.format(Locale.US, "%.2f", fps.medianFrameMs)} мс / ${String.format(Locale.US, "%.2f", fps.p95FrameMs)} мс")
                appendLine("CPU (медиана): ${String.format(Locale.US, "%.2f", fps.medianCpuMs)} мс | GPU (медиана): $gpuLabel")
                appendLine("Пропуски кадров по VSYNC (>${String.format(Locale.US, "%.1f", dropThresholdMs)} мс): ${String.format(Locale.US, "%.1f", fps.droppedFramesPercent)}%")
                appendLine("Доля > 16.6 мс (60 Гц jank): ${String.format(Locale.US, "%.1f", fps.jank60Percent)}%")
                if (fps.refreshRateHz > 65f) {
                    appendLine("Доля > 8.3 мс (>60 Гц jank): ${String.format(Locale.US, "%.1f", fps.jank120Percent)}%")
                }
            } else {
                appendLine("Замеры ещё не собирались (включите замер FPS или мини-оверлей)")
            }
            appendLine()
            appendLine("[Последние сетевые ошибки]")
            if (recentNetworkErrors.isEmpty()) {
                appendLine("Ошибок не зафиксировано")
            } else {
                recentNetworkErrors.forEach { entry ->
                    appendLine(formatNetworkErrorLine(entry))
                }
            }
            if (lyricsDiagReport != null) {
                appendLine()
                appendLine("[Последняя проверка источников лирики]")
                appendLine(lyricsDiagReport.formatCompactReportSection())
            }
            appendLine()
            appendLine("[Последний краш]")
            appendLine(lastCrash ?: "Крашей не зафиксировано")
        }.trimEnd()
    }

    private fun formatNetworkErrorLine(entry: NetworkLogEntry): String {
        val status = when {
            entry.isCooldownBlocked -> "COOLDOWN"
            entry.errorType != null -> entry.errorType
            entry.httpCode != null -> "HTTP ${entry.httpCode}"
            else -> "ERR"
        }
        val safePath = sanitizePathForReport(entry.pathAndQuery)
        val ts = NetworkLogStore.formatTimestampHHmmss(entry.timestampMs)
        return "• [$ts] ${entry.category.label} | $status (${entry.durationMs} мс) | ${entry.method} ${entry.host}$safePath"
    }

    private fun getCrashFile(context: Context): File = File(context.filesDir, CRASH_FILE_NAME)
}
