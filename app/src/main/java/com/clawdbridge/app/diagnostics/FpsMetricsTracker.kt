package com.clawdbridge.app.diagnostics

import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import kotlin.math.ceil

data class FpsMetricsSnapshot(
    val sampleCount: Int = 0,
    val currentFps: Float = 0f,
    val averageFps: Float = 0f,
    val medianFrameMs: Float = 0f,
    val p95FrameMs: Float = 0f,
    val medianCpuMs: Float = 0f,
    val medianGpuMs: Float = -1f,
    val droppedFramesPercent: Float = 0f,
    val jank60Percent: Float = 0f,
    val jank120Percent: Float = 0f,
    val refreshRateHz: Float = 60f,
    val updatedAtMs: Long = 0L
)

/**
 * Lightweight FrameMetrics collector attached to Activity.window ONLY when
 * enabled in Diagnostics or when the mini FPS overlay is active.
 */
object FpsMetricsTracker {

    const val WINDOW_SIZE = 240
    private const val UI_PUBLISH_INTERVAL_MS = 250L
    private const val ACTIVE_BURST_GAP_NS = 250_000_000L
    private const val RECENT_BURST_SPAN_NS = 1_000_000_000L

    private val lock = Any()
    private val durationsNs = LongArray(WINDOW_SIZE)
    private val cpuDurationsNs = LongArray(WINDOW_SIZE)
    private val gpuDurationsNs = LongArray(WINDOW_SIZE)
    private val vsyncTimestampsNs = LongArray(WINDOW_SIZE)
    private val actualVsyncTimestampsNs = LongArray(WINDOW_SIZE)
    private var writeIndex = 0
    private var filledCount = 0
    private var lastStoredVsyncNs = 0L
    private var lastStoredActualVsyncNs = 0L
    private var lastPublishWallMs = 0L

    @Volatile
    private var currentRefreshRateHz = 60f

    private var handlerThread: HandlerThread? = null
    private var metricsHandler: Handler? = null
    private var attachedWindowRef: WeakReference<Window>? = null

    private val _isDiagnosticsSamplingEnabled = MutableStateFlow(false)
    val isDiagnosticsSamplingEnabled: StateFlow<Boolean> = _isDiagnosticsSamplingEnabled.asStateFlow()

    private val _isMiniOverlayEnabled = MutableStateFlow(false)
    val isMiniOverlayEnabled: StateFlow<Boolean> = _isMiniOverlayEnabled.asStateFlow()

    private val _snapshot = MutableStateFlow(FpsMetricsSnapshot())
    val snapshot: StateFlow<FpsMetricsSnapshot> = _snapshot.asStateFlow()

    private val frameListener = Window.OnFrameMetricsAvailableListener { _, frameMetrics, _ ->
        val totalNs = frameMetrics.getMetric(FrameMetrics.TOTAL_DURATION).coerceAtLeast(0L)
        val cpuNs = (
            frameMetrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION).coerceAtLeast(0L) +
                frameMetrics.getMetric(FrameMetrics.DRAW_DURATION).coerceAtLeast(0L) +
                frameMetrics.getMetric(FrameMetrics.ANIMATION_DURATION).coerceAtLeast(0L) +
                frameMetrics.getMetric(FrameMetrics.INPUT_HANDLING_DURATION).coerceAtLeast(0L)
            )
        val gpuNs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            frameMetrics.getMetric(FrameMetrics.GPU_DURATION).let { if (it >= 0L) it else -1L }
        } else {
            -1L
        }
        val rawIntendedVsyncNs = frameMetrics.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP)
        val rawActualVsyncNs = frameMetrics.getMetric(FrameMetrics.VSYNC_TIMESTAMP)
        recordFrameSample(
            totalNs = totalNs,
            cpuNs = cpuNs,
            gpuNs = gpuNs,
            rawVsyncNs = rawIntendedVsyncNs,
            rawActualVsyncNs = rawActualVsyncNs
        )
    }

    fun setDiagnosticsSamplingEnabled(enabled: Boolean) {
        _isDiagnosticsSamplingEnabled.value = enabled
    }

    fun setMiniOverlayEnabled(enabled: Boolean) {
        _isMiniOverlayEnabled.value = enabled
    }

    fun shouldTrack(): Boolean {
        return _isDiagnosticsSamplingEnabled.value || _isMiniOverlayEnabled.value
    }

    fun refreshDisplayRate(activity: Activity) {
        val detectedHz = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                activity.display?.refreshRate
            } else {
                @Suppress("DEPRECATION")
                activity.windowManager?.defaultDisplay?.refreshRate
            }
        }.getOrNull() ?: 60f

        val saneHz = if (detectedHz in 30f..240f) detectedHz else 60f
        currentRefreshRateHz = saneHz
        val cur = _snapshot.value
        if (cur.refreshRateHz != saneHz) {
            _snapshot.value = cur.copy(refreshRateHz = saneHz)
        }
    }

    fun attach(activity: Activity) {
        refreshDisplayRate(activity)
        val window = activity.window ?: return
        synchronized(lock) {
            val prevWindow = attachedWindowRef?.get()
            if (prevWindow === window) return
            if (prevWindow != null) {
                runCatching { prevWindow.removeOnFrameMetricsAvailableListener(frameListener) }
                attachedWindowRef = null
            }
            val thread = handlerThread?.takeIf { it.isAlive } ?: HandlerThread("ClawdFpsMetrics").apply {
                isDaemon = true
                start()
            }
            handlerThread = thread
            val handler = Handler(thread.looper)
            metricsHandler = handler
            val added = runCatching {
                window.addOnFrameMetricsAvailableListener(frameListener, handler)
            }.isSuccess
            if (added) {
                attachedWindowRef = WeakReference(window)
            }
        }
    }

    fun detach() {
        synchronized(lock) {
            val window = attachedWindowRef?.get()
            if (window != null) {
                runCatching { window.removeOnFrameMetricsAvailableListener(frameListener) }
            }
            attachedWindowRef = null
            metricsHandler = null
            handlerThread?.quitSafely()
            handlerThread = null
        }
    }

    fun reset() {
        synchronized(lock) {
            durationsNs.fill(0L)
            cpuDurationsNs.fill(0L)
            gpuDurationsNs.fill(-1L)
            vsyncTimestampsNs.fill(0L)
            actualVsyncTimestampsNs.fill(0L)
            writeIndex = 0
            filledCount = 0
            lastStoredVsyncNs = 0L
            lastStoredActualVsyncNs = 0L
            lastPublishWallMs = 0L
            _snapshot.value = FpsMetricsSnapshot(refreshRateHz = currentRefreshRateHz)
        }
    }

    private fun recordFrameSample(
        totalNs: Long,
        cpuNs: Long,
        gpuNs: Long,
        rawVsyncNs: Long,
        rawActualVsyncNs: Long
    ) {
        val nowWallMs = System.currentTimeMillis()
        val computed: FpsMetricsSnapshot?
        synchronized(lock) {
            val fallbackNs = System.nanoTime()
            val candidateVsyncNs = if (rawVsyncNs > 0L) rawVsyncNs else fallbackNs
            val effectiveVsyncNs = if (candidateVsyncNs > lastStoredVsyncNs) {
                candidateVsyncNs
            } else {
                maxOf(fallbackNs, lastStoredVsyncNs + 1_000_000L)
            }
            lastStoredVsyncNs = effectiveVsyncNs

            val candidateActualVsyncNs = when {
                rawActualVsyncNs > 0L -> rawActualVsyncNs
                else -> effectiveVsyncNs
            }
            val effectiveActualVsyncNs = if (candidateActualVsyncNs > lastStoredActualVsyncNs) {
                candidateActualVsyncNs
            } else {
                maxOf(effectiveVsyncNs, lastStoredActualVsyncNs + 1_000_000L)
            }
            lastStoredActualVsyncNs = effectiveActualVsyncNs

            durationsNs[writeIndex] = totalNs
            cpuDurationsNs[writeIndex] = cpuNs
            gpuDurationsNs[writeIndex] = gpuNs
            vsyncTimestampsNs[writeIndex] = effectiveVsyncNs
            actualVsyncTimestampsNs[writeIndex] = effectiveActualVsyncNs
            writeIndex = (writeIndex + 1) % WINDOW_SIZE
            if (filledCount < WINDOW_SIZE) {
                filledCount++
            }

            val shouldPublish = filledCount <= 3 || (nowWallMs - lastPublishWallMs) >= UI_PUBLISH_INTERVAL_MS
            computed = if (shouldPublish) {
                lastPublishWallMs = nowWallMs
                val orderedDurations = LongArray(filledCount)
                val orderedCpu = LongArray(filledCount)
                val orderedGpu = LongArray(filledCount)
                val orderedVsyncs = LongArray(filledCount)
                val orderedActualVsyncs = LongArray(filledCount)
                val startIdx = if (filledCount < WINDOW_SIZE) 0 else writeIndex
                for (i in 0 until filledCount) {
                    val ringIdx = (startIdx + i) % WINDOW_SIZE
                    orderedDurations[i] = durationsNs[ringIdx]
                    orderedCpu[i] = cpuDurationsNs[ringIdx]
                    orderedGpu[i] = gpuDurationsNs[ringIdx]
                    orderedVsyncs[i] = vsyncTimestampsNs[ringIdx]
                    orderedActualVsyncs[i] = actualVsyncTimestampsNs[ringIdx]
                }
                computeSnapshotFromSamples(
                    orderedDurationsNs = orderedDurations,
                    orderedVsyncTimestampsNs = orderedVsyncs,
                    refreshRateHz = currentRefreshRateHz,
                    updatedAtMs = nowWallMs,
                    orderedCpuDurationsNs = orderedCpu,
                    orderedGpuDurationsNs = orderedGpu,
                    orderedActualVsyncTimestampsNs = orderedActualVsyncs
                )
            } else {
                null
            }
        }
        if (computed != null) {
            _snapshot.value = computed
        }
    }

    internal fun computeSnapshotFromSamples(
        orderedDurationsNs: LongArray,
        orderedVsyncTimestampsNs: LongArray,
        refreshRateHz: Float,
        updatedAtMs: Long = 0L,
        orderedCpuDurationsNs: LongArray = LongArray(0),
        orderedGpuDurationsNs: LongArray = LongArray(0),
        orderedActualVsyncTimestampsNs: LongArray = orderedVsyncTimestampsNs
    ): FpsMetricsSnapshot {
        val n = orderedDurationsNs.size
        val safeRefresh = if (refreshRateHz in 30f..240f) refreshRateHz else 60f
        if (n == 0) {
            return FpsMetricsSnapshot(refreshRateHz = safeRefresh, updatedAtMs = updatedAtMs)
        }

        val sortedMs = DoubleArray(n)
        var jank60Count = 0
        var jank120Count = 0
        for (i in 0 until n) {
            val ms = orderedDurationsNs[i].coerceAtLeast(0L) / 1_000_000.0
            sortedMs[i] = ms
            if (ms > 16.6) jank60Count++
            if (ms > 8.3) jank120Count++
        }
        sortedMs.sort()

        val medianMs = computeMedianSorted(sortedMs)
        val p95Index = (ceil(0.95 * n).toInt() - 1).coerceIn(0, n - 1)
        val p95Ms = sortedMs[p95Index]

        val medianCpuMs = if (orderedCpuDurationsNs.isNotEmpty()) {
            val sortedCpu = DoubleArray(orderedCpuDurationsNs.size) { i ->
                orderedCpuDurationsNs[i].coerceAtLeast(0L) / 1_000_000.0
            }
            sortedCpu.sort()
            computeMedianSorted(sortedCpu).toFloat()
        } else {
            0f
        }

        val validGpuValues = if (orderedGpuDurationsNs.isNotEmpty()) {
            orderedGpuDurationsNs.filter { it >= 0L }
        } else {
            emptyList()
        }
        val medianGpuMs = if (validGpuValues.isNotEmpty()) {
            val sortedGpu = DoubleArray(validGpuValues.size) { i ->
                validGpuValues[i] / 1_000_000.0
            }
            sortedGpu.sort()
            computeMedianSorted(sortedGpu).toFloat()
        } else {
            -1f
        }

        // Window average FPS across active contiguous segments (excluding idle pauses > 250ms)
        var totalTransitions = 0
        var totalActiveSpanNs = 0L
        for (i in 1 until orderedVsyncTimestampsNs.size) {
            val delta = orderedVsyncTimestampsNs[i] - orderedVsyncTimestampsNs[i - 1]
            if (delta in 1L..ACTIVE_BURST_GAP_NS) {
                totalTransitions++
                totalActiveSpanNs += delta
            }
        }
        val avgFps = if (totalTransitions >= 1 && totalActiveSpanNs > 0L) {
            ((totalTransitions * 1_000_000_000.0) / totalActiveSpanNs)
                .toFloat()
                .coerceIn(1f, safeRefresh)
        } else {
            val minFrameBudget = 1000.0 / safeRefresh
            (1000.0 / maxOf(medianMs, minFrameBudget)).toFloat().coerceIn(1f, safeRefresh)
        }

        // Real dropped-frames % from actual VSYNC_TIMESTAMP interval against (1000 / refreshRateHz * 1.25)
        val droppedThresholdNs = ((1000.0 / safeRefresh) * 1.25 * 1_000_000.0).toLong()
        var activeActualIntervals = 0
        var droppedActualIntervals = 0
        for (i in 1 until orderedActualVsyncTimestampsNs.size) {
            val delta = orderedActualVsyncTimestampsNs[i] - orderedActualVsyncTimestampsNs[i - 1]
            if (delta in 1L..ACTIVE_BURST_GAP_NS) {
                activeActualIntervals++
                if (delta > droppedThresholdNs) {
                    droppedActualIntervals++
                }
            }
        }
        val droppedFramesPercent = if (activeActualIntervals > 0) {
            (droppedActualIntervals * 100f) / activeActualIntervals
        } else {
            0f
        }

        // Instantaneous FPS over recent contiguous burst (up to 1s window)
        var burstStartIdx = orderedVsyncTimestampsNs.lastIndex
        val newestVsync = orderedVsyncTimestampsNs.lastOrNull() ?: 0L
        while (burstStartIdx > 0) {
            val delta = orderedVsyncTimestampsNs[burstStartIdx] - orderedVsyncTimestampsNs[burstStartIdx - 1]
            val spanFromCandidate = newestVsync - orderedVsyncTimestampsNs[burstStartIdx - 1]
            if (delta in 1L..ACTIVE_BURST_GAP_NS && spanFromCandidate <= RECENT_BURST_SPAN_NS) {
                burstStartIdx--
            } else {
                break
            }
        }
        val burstTransitions = orderedVsyncTimestampsNs.lastIndex - burstStartIdx
        val burstSpanNs = if (burstTransitions >= 1) {
            newestVsync - orderedVsyncTimestampsNs[burstStartIdx]
        } else 0L
        val currentFps = if (burstTransitions >= 1 && burstSpanNs > 0L) {
            ((burstTransitions * 1_000_000_000.0) / burstSpanNs)
                .toFloat()
                .coerceIn(1f, safeRefresh)
        } else {
            avgFps
        }

        return FpsMetricsSnapshot(
            sampleCount = n,
            currentFps = currentFps,
            averageFps = avgFps,
            medianFrameMs = medianMs.toFloat(),
            p95FrameMs = p95Ms.toFloat(),
            medianCpuMs = medianCpuMs,
            medianGpuMs = medianGpuMs,
            droppedFramesPercent = droppedFramesPercent,
            jank60Percent = (jank60Count * 100f) / n,
            jank120Percent = (jank120Count * 100f) / n,
            refreshRateHz = safeRefresh,
            updatedAtMs = updatedAtMs
        )
    }

    private fun computeMedianSorted(sortedValues: DoubleArray): Double {
        val len = sortedValues.size
        if (len == 0) return 0.0
        return if (len % 2 == 1) {
            sortedValues[len / 2]
        } else {
            (sortedValues[len / 2 - 1] + sortedValues[len / 2]) * 0.5
        }
    }
}
