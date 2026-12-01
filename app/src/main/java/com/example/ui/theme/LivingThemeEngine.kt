package com.example.ui.theme

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max as maxDp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.media.ArtworkBlurHelper
import com.example.model.NowPlayingData
import com.example.state.BackgroundStyle
import com.example.state.BackgroundVibrancy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure-JVM HSL Color Normalization & Contrast Guard.
 */
object ContrastGuard {

    data class Hsl(val h: Float, val s: Float, val l: Float)

    fun parseHexRgb(hex: String, fallbackRgb: Int): Int {
        val cleaned = hex.trim().removePrefix("#")
        if (cleaned.length != 6 && cleaned.length != 8) return fallbackRgb
        return cleaned.takeLast(6).toIntOrNull(16) ?: fallbackRgb
    }

    fun rgbToHsl(rgb: Int): Hsl {
        val r = ((rgb shr 16) and 0xFF) / 255f
        val g = ((rgb shr 8) and 0xFF) / 255f
        val b = (rgb and 0xFF) / 255f

        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val l = (maxC + minC) / 2f
        val d = maxC - minC

        if (d < 1e-5f) return Hsl(0f, 0f, l)

        val s = if (l > 0.5f) d / (2f - maxC - minC) else d / (maxC + minC)
        var h = when (maxC) {
            r -> (g - b) / d + (if (g < b) 6f else 0f)
            g -> (b - r) / d + 2f
            else -> (r - g) / d + 4f
        }
        h *= 60f
        return Hsl(((h % 360f) + 360f) % 360f, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
    }

    fun hslToRgb(h: Float, s: Float, l: Float): Int {
        val normH = ((h % 360f) + 360f) % 360f
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((normH / 60f) % 2f - 1f))
        val m = l - c / 2f

        val (r1, g1, b1) = when {
            normH < 60f -> Triple(c, x, 0f)
            normH < 120f -> Triple(x, c, 0f)
            normH < 180f -> Triple(0f, c, x)
            normH < 240f -> Triple(0f, x, c)
            normH < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }

        val r = ((r1 + m).coerceIn(0f, 1f) * 255f).toInt()
        val g = ((g1 + m).coerceIn(0f, 1f) * 255f).toInt()
        val b = ((b1 + m).coerceIn(0f, 1f) * 255f).toInt()
        return (r shl 16) or (g shl 8) or b
    }

    fun normalizeAmbientBlobRgb(rgb: Int): Int {
        val hsl = rgbToHsl(rgb)
        if (hsl.s < 0.08f) {
            return hslToRgb(0f, 0f, hsl.l.coerceIn(0.18f, 0.34f))
        }
        val s = hsl.s.coerceIn(0.35f, 0.65f)
        val l = hsl.l.coerceIn(0.25f, 0.42f)
        return hslToRgb(hsl.h, s, l)
    }

    internal data class VibrancyScalars(
        val satBoost: Float,
        val lightBoost: Float,
        val appleSaturation: Float,
        val scrimMultiplier: Float,
        val meshMinS: Float,
        val meshMaxS: Float,
        val meshMinL: Float,
        val meshMaxL: Float,
        val tonalMixMultiplier: Float
    )

    internal fun computeVibrancyScalars(vibrancyFloat: Float): VibrancyScalars {
        val v = vibrancyFloat.coerceIn(0f, 1f)
        fun lerpF(a: Float, b: Float, t: Float) = a + (b - a) * t
        return if (v <= 0.55f) {
            val t = (v / 0.55f).coerceIn(0f, 1f)
            VibrancyScalars(
                satBoost = lerpF(0.78f, 1.00f, t),
                lightBoost = lerpF(0.82f, 1.00f, t),
                appleSaturation = lerpF(1.15f, 1.55f, t),
                scrimMultiplier = lerpF(1.25f, 0.90f, t),
                meshMinS = lerpF(0.38f, 0.54f, t),
                meshMaxS = lerpF(0.68f, 0.86f, t),
                meshMinL = lerpF(0.28f, 0.40f, t),
                meshMaxL = lerpF(0.42f, 0.54f, t),
                tonalMixMultiplier = lerpF(0.65f, 1.02f, t)
            )
        } else {
            val t = ((v - 0.55f) / 0.45f).coerceIn(0f, 1f)
            VibrancyScalars(
                satBoost = lerpF(1.00f, 1.36f, t),
                lightBoost = lerpF(1.00f, 1.16f, t),
                appleSaturation = lerpF(1.55f, 1.95f, t),
                scrimMultiplier = lerpF(0.90f, 0.36f, t),
                meshMinS = lerpF(0.54f, 0.72f, t),
                meshMaxS = lerpF(0.86f, 0.95f, t),
                meshMinL = lerpF(0.40f, 0.46f, t),
                meshMaxL = lerpF(0.54f, 0.62f, t),
                tonalMixMultiplier = lerpF(1.02f, 1.38f, t)
            )
        }
    }

    fun normalizeAmbientCloudRgb(
        rgb: Int,
        targetMinL: Float = 0.35f,
        targetMaxL: Float = 0.55f,
        vibrancy: BackgroundVibrancy = BackgroundVibrancy.BALANCE,
        vibrancyFloat: Float = vibrancy.toFloatValue()
    ): Int {
        val hsl = rgbToHsl(rgb)
        if (hsl.s < 0.08f) {
            return hslToRgb(0f, 0f, hsl.l.coerceIn(targetMinL, targetMaxL))
        }
        val isWarmCream = hsl.h in 20f..55f && hsl.s < 0.34f && hsl.l > 0.65f
        if (isWarmCream) {
            return hslToRgb(0f, 0f, 0.50f)
        }
        val scalars = computeVibrancyScalars(vibrancyFloat)
        val s = (hsl.s * scalars.satBoost).coerceIn(0.48f, 0.92f)
        val l = (hsl.l * scalars.lightBoost).coerceIn(targetMinL, targetMaxL)
        return hslToRgb(hsl.h, s, l)
    }

    fun normalizeMeshSilkRgb(
        rgb: Int,
        vibrancy: BackgroundVibrancy = BackgroundVibrancy.BALANCE,
        vibrancyFloat: Float = vibrancy.toFloatValue()
    ): Int {
        val hsl = rgbToHsl(rgb)
        if (hsl.s < 0.08f) {
            return hslToRgb(0f, 0f, hsl.l.coerceIn(0.22f, 0.42f))
        }
        val isWarmCream = hsl.h in 20f..55f && hsl.s < 0.34f && hsl.l > 0.65f
        if (isWarmCream) {
            return hslToRgb(0f, 0f, 0.36f)
        }
        val scalars = computeVibrancyScalars(vibrancyFloat)
        val s = (hsl.s * scalars.satBoost).coerceIn(scalars.meshMinS, scalars.meshMaxS)
        val l = (hsl.l * scalars.lightBoost).coerceIn(scalars.meshMinL, scalars.meshMaxL)
        return hslToRgb(hsl.h, s, l)
    }

    internal fun buildMeshSilkShadowAnchorRgb(rgb: Int): Int {
        val hsl = rgbToHsl(rgb)
        if (hsl.s < 0.08f) {
            return hslToRgb(0f, 0f, 0.055f)
        }
        // Prevent muddy warm brown shadows (#403010) on amber/yellowish tones
        val isMuddyWarmHue = hsl.h in 18f..58f
        val s = if (isMuddyWarmHue) 0.14f else hsl.s.coerceIn(0.25f, 0.52f)
        val l = if (isMuddyWarmHue) 0.05f else hsl.l.coerceIn(0.045f, 0.09f)
        return hslToRgb(hsl.h, s, l)
    }

    fun normalizePlayerAccentRgb(rgb: Int): Int {
        val hsl = rgbToHsl(rgb)
        if (hsl.s < 0.08f) {
            return hslToRgb(0f, 0f, hsl.l.coerceIn(0.84f, 0.96f))
        }
        val s = hsl.s.coerceIn(0.50f, 0.88f)
        val l = hsl.l.coerceIn(0.72f, 0.82f)
        return hslToRgb(hsl.h, s, l)
    }

    fun normalizeCardTintRgb(rgb: Int): Int {
        val hsl = rgbToHsl(rgb)
        if (hsl.s < 0.08f) {
            return hslToRgb(0f, 0f, 0.11f)
        }
        val s = hsl.s.coerceIn(0.15f, 0.25f)
        val l = hsl.l.coerceIn(0.09f, 0.13f)
        return hslToRgb(hsl.h, s, l)
    }
}

private fun Int.toComposeColor(): Color = Color(
    red = ((this shr 16) and 0xFF) / 255f,
    green = ((this shr 8) and 0xFF) / 255f,
    blue = (this and 0xFF) / 255f,
    alpha = 1f
)

@Immutable
data class LivingPaletteState(
    val playerAccent: Color,
    val dot1: Color,
    val dot2: Color,
    val dot3: Color,
    val cardTint: Color,
    val isTrackActive: Boolean,
    val isDynamicBgEnabled: Boolean,
    val backgroundStyle: BackgroundStyle,
    val vibrancy: BackgroundVibrancy,
    val vibrancyFloat: Float,
    val isBrightCover: Boolean,
    val appleMusicCoverBitmap: ImageBitmap?,
    val backdropMeanLuminance: Float = 0.18f,
    val backdropBrightFraction: Float = 0f,
    val backdropPeakLuminance: Float = 0.30f,
    internal val uiTimeSecondsState: State<Float>,
    internal val bgTimeSecondsState: State<Float>,
    internal val cloudColorStates: List<State<Color>>,
    internal val extendedColorStates: List<State<Color>>,
    internal val gridColorStates: List<State<Color>>,
    internal val appleLiquidColorStates: List<State<Color>> = extendedColorStates,
    internal val appleLiquidColorMap: Bitmap? = null
)

@Composable
fun rememberLivingPaletteState(
    liveState: NowPlayingData,
    artworkBitmap: Bitmap? = null,
    dynamicBackgroundEnabled: Boolean = true,
    backgroundStyle: BackgroundStyle = BackgroundStyle.MESH_SILK,
    vibrancy: BackgroundVibrancy = BackgroundVibrancy.BALANCE,
    vibrancyFloat: Float = vibrancy.toFloatValue(),
    suppressBackgroundMotion: Boolean = false
): LivingPaletteState {
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycleState by lifecycleOwner.lifecycle.currentStateFlow.collectAsStateWithLifecycle()

    val isInForeground = lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    // Strictly bound to track presence (NOT isPlaying) so Pause/Play never jumps PlayerAccent or backdrop colors
    val isTrackActive = liveState.hasMedia
    val trackKey = "${liveState.player}|${liveState.artist}|${liveState.title}"

    // 1. UI accents (PlayerAccent + 3 real cover dots + CardTint)
    val uiTargets = remember(trackKey, isTrackActive, liveState.accentColorHex, liveState.accentColorsHex) {
        if (!isTrackActive) {
            listOf(
                MintCta,
                Color(0xFF34D399),
                Color(0xFF93C5FD),
                Color(0xFFC4B5FD),
                Color(0xFF10131A)
            )
        } else {
            val fallbackRgb = 0xE5E5E5
            val primaryRaw = ContrastGuard.parseHexRgb(liveState.accentColorHex, fallbackRgb)
            val dotRaws = liveState.accentColorsHex.map { ContrastGuard.parseHexRgb(it, primaryRaw) }
            val d0 = dotRaws.getOrElse(0) { primaryRaw }
            val d1 = dotRaws.getOrElse(1) { d0 }
            val d2 = dotRaws.getOrElse(2) { d1 }

            listOf(
                ContrastGuard.normalizePlayerAccentRgb(primaryRaw).toComposeColor(),
                d0.toComposeColor(),
                d1.toComposeColor(),
                d2.toComposeColor(),
                ContrastGuard.normalizeCardTintRgb(primaryRaw).toComposeColor()
            )
        }
    }

    val crossfadeSpec = remember { tween<Color>(durationMillis = 900, easing = FastOutSlowInEasing) }
    val playerAccent by animateColorAsState(uiTargets[0], crossfadeSpec, label = "player_accent")
    val dot1 by animateColorAsState(uiTargets[1], crossfadeSpec, label = "dot_1")
    val dot2 by animateColorAsState(uiTargets[2], crossfadeSpec, label = "dot_2")
    val dot3 by animateColorAsState(uiTargets[3], crossfadeSpec, label = "dot_3")
    val cardTint by animateColorAsState(uiTargets[4], crossfadeSpec, label = "card_tint")

    // 2. Extended 6-color palette + 3x3 grid color targets (driven by continuous vibrancyFloat)
    val clampedVibrancyFloat = vibrancyFloat.coerceIn(0f, 1f)
    val targetClouds = remember(trackKey, isTrackActive, liveState.accentColorHex, liveState.accentColorsHex, clampedVibrancyFloat) {
        computeCloudPalette(
            isTrackActive = isTrackActive,
            accentColorHex = liveState.accentColorHex,
            accentColorsHex = liveState.accentColorsHex,
            vibrancy = vibrancy,
            vibrancyFloat = clampedVibrancyFloat
        )
    }

    val targetExtended6 = remember(
        trackKey,
        isTrackActive,
        liveState.accentColorHex,
        liveState.accentColorsHex,
        liveState.extendedColorsHex,
        clampedVibrancyFloat
    ) {
        computeMeshSilkPalette(
            isTrackActive = isTrackActive,
            accentColorHex = liveState.accentColorHex,
            accentColorsHex = liveState.accentColorsHex,
            extendedColorsHex = liveState.extendedColorsHex,
            vibrancy = vibrancy,
            vibrancyFloat = clampedVibrancyFloat
        )
    }

    val targetGrid9 = remember(
        trackKey,
        isTrackActive,
        liveState.gridColorsHex,
        targetExtended6
    ) {
        computeGridNinePalette(
            isTrackActive = isTrackActive,
            gridColorsHex = liveState.gridColorsHex,
            extendedFallback = targetExtended6
        )
    }

    val targetAppleLiquid6 = remember(
        trackKey,
        isTrackActive,
        liveState.accentColorHex,
        liveState.accentColorsHex,
        liveState.extendedColorsHex,
        liveState.gridColorsHex,
        clampedVibrancyFloat
    ) {
        computeAppleMusicLiquidPalette(
            isTrackActive = isTrackActive,
            accentColorHex = liveState.accentColorHex,
            accentColorsHex = liveState.accentColorsHex,
            extendedColorsHex = liveState.extendedColorsHex,
            gridColorsHex = liveState.gridColorsHex,
            vibrancyFloat = clampedVibrancyFloat
        )
    }

    val isBrightCover = remember(trackKey, isTrackActive, liveState.extendedColorsHex, liveState.accentColorsHex) {
        if (!isTrackActive) false
        else {
            val samples = (liveState.extendedColorsHex.ifEmpty { liveState.accentColorsHex })
                .map { ContrastGuard.rgbToHsl(ContrastGuard.parseHexRgb(it, 0x202028)).l }
            samples.isNotEmpty() && samples.average() > 0.56
        }
    }

    val cloudStates = remember { List(4) { i -> mutableStateOf(targetClouds[i]) } }
    val extendedStates = remember { List(6) { i -> mutableStateOf(targetExtended6[i]) } }
    val gridStates = remember { List(9) { i -> mutableStateOf(targetGrid9[i]) } }
    val appleLiquidStates = remember { List(6) { i -> mutableStateOf(targetAppleLiquid6[i]) } }

    // Smooth 1200ms palette crossfade (runs on SystemClock.uptimeMillis(), works even when motion toggle OFF!)
    LaunchedEffect(targetClouds, targetExtended6, targetGrid9, targetAppleLiquid6) {
        val startClouds = cloudStates.map { it.value }
        val startExt = extendedStates.map { it.value }
        val startGrid = gridStates.map { it.value }
        val startApple = appleLiquidStates.map { it.value }
        if (startClouds == targetClouds &&
            startExt == targetExtended6 &&
            startGrid == targetGrid9 &&
            startApple == targetAppleLiquid6
        ) {
            return@LaunchedEffect
        }
        val startMs = SystemClock.uptimeMillis()
        val durationMs = 1200f
        while (isActive) {
            var done = false
            withFrameNanos {
                val elapsed = (SystemClock.uptimeMillis() - startMs).coerceAtLeast(0L).toFloat()
                val rawT = (elapsed / durationMs).coerceIn(0f, 1f)
                val eased = FastOutSlowInEasing.transform(rawT)
                for (i in 0 until 4) cloudStates[i].value = lerp(startClouds[i], targetClouds[i], eased)
                for (i in 0 until 6) extendedStates[i].value = lerp(startExt[i], targetExtended6[i], eased)
                for (i in 0 until 9) gridStates[i].value = lerp(startGrid[i], targetGrid9[i], eased)
                for (i in 0 until 6) appleLiquidStates[i].value = lerp(startApple[i], targetAppleLiquid6[i], eased)
                if (rawT >= 1f) done = true
            }
            if (done) break
        }
        for (i in 0 until 4) cloudStates[i].value = targetClouds[i]
        for (i in 0 until 6) extendedStates[i].value = targetExtended6[i]
        for (i in 0 until 9) gridStates[i].value = targetGrid9[i]
        for (i in 0 until 6) appleLiquidStates[i].value = targetAppleLiquid6[i]
    }

    // 3. Single-stage 1-to-1 pre-baked 432x432 (384x384 inner cover + 24px transparent Unbounded margin):
    //    Applies ColorMatrix (saturation + contrast 1.18f + blackBias -10f) BEFORE 3-pass Float BoxBlur (r=7),
    //    preserving deep black corners, crisp dark/light separation, Unbounded edge feathering, and measured luminance.
    val appleSaturationSteps = remember(clampedVibrancyFloat) {
        val sat = ContrastGuard.computeVibrancyScalars(clampedVibrancyFloat).appleSaturation
        (sat * 50f).roundToInt() // 0.02f steps (~40 smooth steps) for crisp zero-jank slider dragging
    }
    data class PreparedAppleTextureState(
        val image: ImageBitmap?,
        val meanLuminance: Float,
        val brightFraction: Float,
        val peakLuminance: Float
    )
    val preparedAppleTexture by produceState<PreparedAppleTextureState>(
        initialValue = PreparedAppleTextureState(null, 0.18f, 0f, 0.30f),
        key1 = artworkBitmap,
        key2 = isTrackActive,
        key3 = appleSaturationSteps
    ) {
        val bmp = artworkBitmap?.takeIf { !it.isRecycled }
        value = if (!isTrackActive || bmp == null) {
            PreparedAppleTextureState(null, 0.18f, 0f, 0.30f)
        } else {
            withContext(Dispatchers.Default) {
                runCatching {
                    val sat = appleSaturationSteps / 50f
                    val tex = ArtworkBlurHelper.createBlurredAppleBackdropTexture(
                        source = bmp,
                        saturation = sat,
                        contrast = 1.18f,
                        blackBias = -10f,
                        onStepCheck = { coroutineContext.ensureActive() }
                    )
                    PreparedAppleTextureState(
                        image = tex.bitmap.asImageBitmap(),
                        meanLuminance = tex.meanLuminance,
                        brightFraction = tex.brightFraction,
                        peakLuminance = tex.peakLuminance
                    )
                }.getOrElse {
                    PreparedAppleTextureState(null, 0.18f, 0f, 0.30f)
                }
            }
        }
    }

    val preparedLiquidColorMap by produceState<Bitmap?>(
        initialValue = null,
        key1 = artworkBitmap,
        key2 = isTrackActive
    ) {
        val bmp = artworkBitmap?.takeIf { !it.isRecycled }
        value = if (!isTrackActive || bmp == null) {
            null
        } else {
            withContext(Dispatchers.Default) {
                runCatching {
                    ArtworkBlurHelper.createContrastiveLiquidColorMap(
                        source = bmp,
                        onStepCheck = { coroutineContext.ensureActive() }
                    )
                }.getOrNull()
            }
        }
    }

    // 4. Independent foreground UI clock (MiniEqualizerBars, WaveLoadingDots, status pulses)
    val uiTimeSecondsState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isInForeground) {
        if (!isInForeground) return@LaunchedEffect
        var lastUptimeMs = SystemClock.uptimeMillis()
        while (isActive) {
            withFrameNanos {
                val nowMs = SystemClock.uptimeMillis()
                val dt = ((nowMs - lastUptimeMs).coerceIn(0L, 100L)) / 1000f
                lastUptimeMs = nowMs
                if (dt > 0f) {
                    uiTimeSecondsState.floatValue = (uiTimeSecondsState.floatValue + dt) % 10000f
                }
            }
        }
    }

    // 5. Background orbit/shader clock — frozen ONLY when dynamicBackgroundEnabled is OFF, PURE_BLACK, or suppressed
    val bgTimeSecondsState = remember { mutableFloatStateOf(2.4f) }
    val shouldAnimateBg = dynamicBackgroundEnabled &&
        isInForeground &&
        !suppressBackgroundMotion &&
        backgroundStyle != BackgroundStyle.PURE_BLACK
    LaunchedEffect(shouldAnimateBg) {
        if (!shouldAnimateBg) return@LaunchedEffect
        var lastUptimeMs = SystemClock.uptimeMillis()
        while (isActive) {
            withFrameNanos {
                val nowMs = SystemClock.uptimeMillis()
                val dt = ((nowMs - lastUptimeMs).coerceIn(0L, 100L)) / 1000f
                lastUptimeMs = nowMs
                if (dt > 0f) {
                    bgTimeSecondsState.floatValue = (bgTimeSecondsState.floatValue + dt) % 10000f
                }
            }
        }
    }

    return LivingPaletteState(
        playerAccent = playerAccent,
        dot1 = dot1,
        dot2 = dot2,
        dot3 = dot3,
        cardTint = cardTint,
        isTrackActive = isTrackActive,
        isDynamicBgEnabled = dynamicBackgroundEnabled,
        backgroundStyle = backgroundStyle,
        vibrancy = vibrancy,
        vibrancyFloat = clampedVibrancyFloat,
        isBrightCover = isBrightCover,
        appleMusicCoverBitmap = preparedAppleTexture.image,
        backdropMeanLuminance = preparedAppleTexture.meanLuminance,
        backdropBrightFraction = preparedAppleTexture.brightFraction,
        backdropPeakLuminance = preparedAppleTexture.peakLuminance,
        uiTimeSecondsState = uiTimeSecondsState,
        bgTimeSecondsState = bgTimeSecondsState,
        cloudColorStates = cloudStates,
        extendedColorStates = extendedStates,
        gridColorStates = gridStates,
        appleLiquidColorStates = appleLiquidStates,
        appleLiquidColorMap = preparedLiquidColorMap
    )
}

internal fun computeCloudPalette(
    isTrackActive: Boolean,
    accentColorHex: String,
    accentColorsHex: List<String>,
    vibrancy: BackgroundVibrancy = BackgroundVibrancy.BALANCE,
    vibrancyFloat: Float = vibrancy.toFloatValue()
): List<Color> {
    if (!isTrackActive) {
        return listOf(
            Color(0xFF0F564B),
            Color(0xFF1D3261),
            Color(0xFF13425E),
            Color(0xFF2B2454)
        )
    }

    val scalars = ContrastGuard.computeVibrancyScalars(vibrancyFloat)
    val primaryRaw = ContrastGuard.parseHexRgb(accentColorHex, 0xE5E5E5)
    val dotRaws = accentColorsHex.map { ContrastGuard.parseHexRgb(it, primaryRaw) }
    val raw0 = dotRaws.getOrElse(0) { primaryRaw }
    val raw1 = dotRaws.getOrElse(1) { raw0 }
    val raw2 = dotRaws.getOrElse(2) { raw1 }

    val hsls = listOf(raw0, raw1, raw2).map { ContrastGuard.rgbToHsl(it) }
    val isMonochrome = hsls.all { it.s < 0.08f }

    if (isMonochrome) {
        return listOf(
            Color(0xFF4A4A4A),
            Color(0xFF737373),
            Color(0xFF363636),
            Color(0xFFD4D4D4)
        )
    }

    val hasLightAccent = hsls.any { it.l > 0.76f && it.s < 0.30f }
    val c1 = ContrastGuard.normalizeAmbientCloudRgb(raw0, targetMinL = 0.36f, targetMaxL = 0.56f, vibrancy = vibrancy, vibrancyFloat = vibrancyFloat).toComposeColor()
    val c2 = ContrastGuard.normalizeAmbientCloudRgb(raw1, targetMinL = 0.32f, targetMaxL = 0.52f, vibrancy = vibrancy, vibrancyFloat = vibrancyFloat).toComposeColor()
    val c3 = ContrastGuard.normalizeAmbientCloudRgb(raw2, targetMinL = 0.34f, targetMaxL = 0.58f, vibrancy = vibrancy, vibrancyFloat = vibrancyFloat).toComposeColor()
    val c4 = if (hasLightAccent) {
        Color(0xFFD4D4D4)
    } else {
        val h0 = ContrastGuard.rgbToHsl(raw0)
        ContrastGuard.hslToRgb(
            h = (h0.h + 6f) % 360f,
            s = (h0.s * scalars.satBoost).coerceIn(0.42f, 0.90f),
            l = 0.24f
        ).toComposeColor()
    }

    return listOf(c1, c2, c3, c4)
}

internal fun computeMeshSilkPalette(
    isTrackActive: Boolean,
    accentColorHex: String,
    accentColorsHex: List<String>,
    extendedColorsHex: List<String>,
    vibrancy: BackgroundVibrancy = BackgroundVibrancy.BALANCE,
    vibrancyFloat: Float = vibrancy.toFloatValue()
): List<Color> {
    if (!isTrackActive) {
        return listOf(
            Color(0xFF0A141A), // deep shadow anchor 1
            Color(0xFF1F6E62), // vivid dominant teal
            Color(0xFF2B4C8E), // contrasting blue accent
            Color(0xFF0D101E), // deep shadow anchor 2
            Color(0xFF4C3C8F), // luminous violet fold
            Color(0xFF163846)
        )
    }

    val scalars = ContrastGuard.computeVibrancyScalars(vibrancyFloat)
    val sourceHex = extendedColorsHex.ifEmpty { accentColorsHex }
    val primaryRaw = ContrastGuard.parseHexRgb(accentColorHex, 0xE5E5E5)
    val parsed = sourceHex.map { ContrastGuard.parseHexRgb(it, primaryRaw) }.ifEmpty { listOf(primaryRaw) }
    val isMono = parsed.all { raw ->
        val hsl = ContrastGuard.rgbToHsl(raw)
        val r = (raw shr 16) and 0xFF
        val g = (raw shr 8) and 0xFF
        val b = raw and 0xFF
        val delta = max(r, max(g, b)) - min(r, min(g, b))
        hsl.s < 0.08f || delta < 22
    }

    if (isMono) {
        // High-contrast strictly achromatic silk: obsidian shadows + charcoal + silver wave + graphite rim (S = 0)
        return listOf(
            Color(0xFF0C0C0C), // shadow anchor 1 (L ~ 0.05)
            Color(0xFF3E3E3E), // mid charcoal wave
            Color(0xFF6E6E6E), // bright silver accent
            Color(0xFF141414), // shadow anchor 2 (L ~ 0.08)
            Color(0xFF929292), // specular fold
            Color(0xFF282828)
        )
    }

    val chromatic = parsed.filter { raw ->
        val hsl = ContrastGuard.rgbToHsl(raw)
        val isWarmCream = hsl.h in 20f..55f && hsl.s < 0.34f && hsl.l > 0.65f
        hsl.s >= 0.14f && !isWarmCream
    }.ifEmpty { listOf(primaryRaw) }

    val dominantRaw = chromatic.first()
    val dominantHsl = ContrastGuard.rgbToHsl(dominantRaw)
    val dominantColor = ContrastGuard.normalizeMeshSilkRgb(dominantRaw, vibrancy, vibrancyFloat).toComposeColor()

    fun hueDiffDeg(a: Float, b: Float): Float {
        val d = abs(a - b)
        return min(d, 360f - d)
    }

    // Pick contrasting peak 2 with maximum hue separation or distinct brightness from dominant
    val secondaryRaw = chromatic.drop(1)
        .maxByOrNull { cand ->
            val cHsl = ContrastGuard.rgbToHsl(cand)
            val hueDist = hueDiffDeg(dominantHsl.h, cHsl.h)
            val lightDist = abs(dominantHsl.l - cHsl.l)
            (if (hueDist >= 22f) hueDist * 1.3f else lightDist * 140f) + cHsl.s * 30f
        }?.takeIf { cand ->
            val cHsl = ContrastGuard.rgbToHsl(cand)
            hueDiffDeg(dominantHsl.h, cHsl.h) >= 22f || abs(dominantHsl.l - cHsl.l) >= 0.18f
        }
    val secondaryColor = if (secondaryRaw != null) {
        ContrastGuard.normalizeMeshSilkRgb(secondaryRaw, vibrancy, vibrancyFloat).toComposeColor()
    } else {
        // Same-hue contrasting light ribbon
        ContrastGuard.hslToRgb(
            h = dominantHsl.h,
            s = (dominantHsl.s * scalars.satBoost).coerceIn(0.55f, 0.92f),
            l = if (dominantHsl.l < 0.44f) 0.56f else 0.34f
        ).toComposeColor()
    }

    val highlightRaw = chromatic.drop(1).firstOrNull { cand ->
        cand != secondaryRaw &&
            (secondaryRaw == null || hueDiffDeg(ContrastGuard.rgbToHsl(secondaryRaw).h, ContrastGuard.rgbToHsl(cand).h) >= 18f)
    }
    val highlightMinL = scalars.meshMinL + 0.08f
    val highlightMaxL = (scalars.meshMaxL + 0.08f).coerceAtMost(0.70f)
    val highlightColor = if (highlightRaw != null) {
        val hlHsl = ContrastGuard.rgbToHsl(highlightRaw)
        ContrastGuard.hslToRgb(
            h = hlHsl.h,
            s = (hlHsl.s * scalars.satBoost).coerceIn(0.54f, 0.94f),
            l = (hlHsl.l * scalars.lightBoost).coerceIn(highlightMinL, highlightMaxL)
        ).toComposeColor()
    } else {
        ContrastGuard.hslToRgb(
            h = dominantHsl.h,
            s = (dominantHsl.s * scalars.satBoost).coerceIn(0.58f, 0.94f),
            l = highlightMinL + 0.06f
        ).toComposeColor()
    }

    val shadow0 = ContrastGuard.buildMeshSilkShadowAnchorRgb(dominantRaw).toComposeColor()
    val shadow1 = ContrastGuard.buildMeshSilkShadowAnchorRgb(secondaryRaw ?: dominantRaw).toComposeColor()
    val bridgeTone = lerp(dominantColor, shadow0, 0.42f)

    // Slots ordered for high-contrast 4-5 node mesh shader:
    // [0]=shadow0, [1]=vivid dominant, [2]=contrasting accent, [3]=shadow1, [4]=luminous highlight, [5]=bridge
    return listOf(shadow0, dominantColor, secondaryColor, shadow1, highlightColor, bridgeTone)
}

internal fun computeExtendedSixPalette(
    isTrackActive: Boolean,
    accentColorHex: String,
    accentColorsHex: List<String>,
    extendedColorsHex: List<String>,
    vibrancy: BackgroundVibrancy = BackgroundVibrancy.BALANCE
): List<Color> = computeMeshSilkPalette(
    isTrackActive = isTrackActive,
    accentColorHex = accentColorHex,
    accentColorsHex = accentColorsHex,
    extendedColorsHex = extendedColorsHex,
    vibrancy = vibrancy
)

internal fun computeGridNinePalette(
    isTrackActive: Boolean,
    gridColorsHex: List<String>,
    extendedFallback: List<Color>
): List<Color> {
    if (!isTrackActive) {
        return listOf(
            Color(0xFF0F4A41), Color(0xFF163557), Color(0xFF1E244E),
            Color(0xFF103849), Color(0xFF1A4B4E), Color(0xFF262A59),
            Color(0xFF0A1D29), Color(0xFF142740), Color(0xFF1B1A38)
        )
    }
    if (gridColorsHex.size >= 9) {
        return gridColorsHex.take(9).map { hex ->
            val raw = ContrastGuard.parseHexRgb(hex, 0x181818)
            ContrastGuard.normalizeAmbientCloudRgb(raw, targetMinL = 0.26f, targetMaxL = 0.52f).toComposeColor()
        }
    }
    return List(9) { i -> extendedFallback[i % extendedFallback.size] }
}

/**
 * Extracts 6 spatial & hue-characteristic color masses specifically for the Apple Music
 * organic fluid shader, preserving genuine deep black/dark masses alongside vibrant accents.
 *
 * Slot semantics:
 *  [0] Deep shadow mass A (true dark/black anchor from cover shadows)
 *  [1] Primary dominant color wave
 *  [2] Contrasting spatial/hue accent wave
 *  [3] Deep shadow mass B (moving dark trough keeping obsidian depth on dark/B&W covers)
 *  [4] Luminous highlight / rare vibrant accent wave
 *  [5] Secondary spatial bridge wave
 */
internal fun computeAppleMusicLiquidPalette(
    isTrackActive: Boolean,
    accentColorHex: String,
    accentColorsHex: List<String>,
    extendedColorsHex: List<String>,
    gridColorsHex: List<String>,
    vibrancyFloat: Float = BackgroundVibrancy.BALANCE.toFloatValue()
): List<Color> {
    if (!isTrackActive) {
        return listOf(
            Color(0xFF040508), // shadow A: pure obsidian
            Color(0xFF145E52), // deep emerald wave
            Color(0xFF1E3B7A), // deep cobalt wave
            Color(0xFF06080C), // shadow B: deep void
            Color(0xFF3E2D82), // luminous indigo current
            Color(0xFF0C2738)  // ocean bridge
        )
    }

    val v = vibrancyFloat.coerceIn(0f, 1f)
    val scalars = ContrastGuard.computeVibrancyScalars(v)
    val primaryRaw = ContrastGuard.parseHexRgb(accentColorHex, 0x18181B)

    val gridRaws = gridColorsHex.map { ContrastGuard.parseHexRgb(it, primaryRaw) }
    val extRaws = extendedColorsHex.map { ContrastGuard.parseHexRgb(it, primaryRaw) }
    val accRaws = accentColorsHex.map { ContrastGuard.parseHexRgb(it, primaryRaw) }
    val allRaws = (gridRaws + extRaws + accRaws + listOf(primaryRaw)).distinct()

    val isMono = allRaws.all { raw ->
        val hsl = ContrastGuard.rgbToHsl(raw)
        val r = (raw shr 16) and 0xFF
        val g = (raw shr 8) and 0xFF
        val b = raw and 0xFF
        val delta = max(r, max(g, b)) - min(r, min(g, b))
        hsl.s < 0.10f || delta < 22
    }

    if (isMono) {
        val sortedL = allRaws.map { ContrastGuard.rgbToHsl(it).l }.sorted()
        val darkestL = sortedL.firstOrNull() ?: 0.02f
        val brightestL = sortedL.lastOrNull() ?: 0.70f

        val shadowA = ContrastGuard.hslToRgb(0f, 0f, darkestL.coerceIn(0.008f, 0.035f)).toComposeColor()
        val shadowB = ContrastGuard.hslToRgb(0f, 0f, (darkestL + 0.025f).coerceIn(0.020f, 0.060f)).toComposeColor()
        val midLow = ContrastGuard.hslToRgb(0f, 0f, (0.12f + (brightestL - 0.35f).coerceAtLeast(0f) * 0.14f).coerceIn(0.10f, 0.22f)).toComposeColor()
        val midSilver = ContrastGuard.hslToRgb(0f, 0f, (0.30f + brightestL * 0.26f).coerceIn(0.28f, 0.56f)).toComposeColor()
        val peakSilver = ContrastGuard.hslToRgb(0f, 0f, (0.46f + brightestL * 0.26f + (v - 0.5f) * 0.10f).coerceIn(0.42f, 0.70f)).toComposeColor()
        val deepSlate = ContrastGuard.hslToRgb(0f, 0f, (0.07f + darkestL * 0.4f).coerceIn(0.06f, 0.12f)).toComposeColor()

        return listOf(shadowA, midLow, midSilver, shadowB, peakSilver, deepSlate)
    }

    fun hueDiffDeg(a: Float, b: Float): Float {
        val d = abs(a - b)
        return min(d, 360f - d)
    }

    fun normalizeLiquidTone(raw: Int, minS: Float, maxS: Float, minL: Float, maxL: Float): Color {
        val hsl = ContrastGuard.rgbToHsl(raw)
        if (hsl.s < 0.09f) {
            return ContrastGuard.hslToRgb(0f, 0f, hsl.l.coerceIn(minL * 0.5f, maxL)).toComposeColor()
        }
        val isWarmCream = hsl.h in 20f..55f && hsl.s < 0.34f && hsl.l > 0.65f
        if (isWarmCream) {
            return ContrastGuard.hslToRgb(0f, 0f, hsl.l.coerceIn(0.45f, 0.68f)).toComposeColor()
        }
        val s = (hsl.s * scalars.satBoost).coerceIn(minS, maxS)
        val l = (hsl.l * scalars.lightBoost).coerceIn(minL, maxL)
        return ContrastGuard.hslToRgb(hsl.h, s, l).toComposeColor()
    }

    // Separate chromatic color masses from real dark/shadow spatial pockets
    val chromaticPool = allRaws.filter { raw ->
        val hsl = ContrastGuard.rgbToHsl(raw)
        val isWarmCream = hsl.h in 20f..55f && hsl.s < 0.34f && hsl.l > 0.65f
        hsl.s >= 0.14f && hsl.l >= 0.08f && !isWarmCream
    }

    // If cover has only dark + warm-cream/off-white (no vivid chroma), keep neutral bright/dark contrast instead of #343430 mud
    if (chromaticPool.isEmpty()) {
        val sortedL = allRaws.map { ContrastGuard.rgbToHsl(it).l }.sorted()
        val darkestL = sortedL.firstOrNull() ?: 0.02f
        val brightestL = sortedL.lastOrNull() ?: 0.70f
        return listOf(
            ContrastGuard.hslToRgb(0f, 0f, darkestL.coerceIn(0.008f, 0.04f)).toComposeColor(),
            ContrastGuard.hslToRgb(0f, 0f, 0.16f).toComposeColor(),
            ContrastGuard.hslToRgb(0f, 0f, (0.34f + brightestL * 0.22f).coerceIn(0.32f, 0.56f)).toComposeColor(),
            ContrastGuard.hslToRgb(0f, 0f, 0.045f).toComposeColor(),
            ContrastGuard.hslToRgb(0f, 0f, (0.48f + brightestL * 0.22f).coerceIn(0.45f, 0.68f)).toComposeColor(),
            ContrastGuard.hslToRgb(0f, 0f, 0.10f).toComposeColor()
        )
    }

    // Rank dominant color by presence/chroma across extracted clusters
    val dominantRaw = chromaticPool.first()
    val dominantHsl = ContrastGuard.rgbToHsl(dominantRaw)
    val dominantColor = normalizeLiquidTone(
        raw = dominantRaw,
        minS = (0.50f + v * 0.20f).coerceAtMost(0.80f),
        maxS = (0.86f + v * 0.14f).coerceAtMost(0.98f),
        minL = 0.24f + v * 0.08f,
        maxL = 0.50f + v * 0.10f
    )

    // Pick contrasting peak from spatial grid or extended palette maximizing hue + luminance separation
    val secondaryRaw = chromaticPool.drop(1)
        .maxByOrNull { cand ->
            val cHsl = ContrastGuard.rgbToHsl(cand)
            val hueDist = hueDiffDeg(dominantHsl.h, cHsl.h)
            val lightDist = abs(dominantHsl.l - cHsl.l)
            (if (hueDist >= 20f) hueDist * 1.4f else lightDist * 130f) + cHsl.s * 35f
        }?.takeIf { cand ->
            val cHsl = ContrastGuard.rgbToHsl(cand)
            hueDiffDeg(dominantHsl.h, cHsl.h) >= 20f || abs(dominantHsl.l - cHsl.l) >= 0.16f
        }

    val secondaryColor = if (secondaryRaw != null) {
        normalizeLiquidTone(
            raw = secondaryRaw,
            minS = (0.48f + v * 0.20f).coerceAtMost(0.78f),
            maxS = (0.86f + v * 0.12f).coerceAtMost(0.98f),
            minL = 0.24f + v * 0.08f,
            maxL = 0.54f + v * 0.10f
        )
    } else {
        ContrastGuard.hslToRgb(
            h = dominantHsl.h,
            s = (dominantHsl.s * scalars.satBoost).coerceIn(0.55f, 0.96f),
            l = if (dominantHsl.l < 0.36f) 0.48f else 0.24f
        ).toComposeColor()
    }

    // Highlight / third distinct wave
    val highlightRaw = chromaticPool.drop(1).maxByOrNull { cand ->
        if (cand == secondaryRaw) -1f
        else {
            val cHsl = ContrastGuard.rgbToHsl(cand)
            val dDom = hueDiffDeg(dominantHsl.h, cHsl.h)
            val dSec = secondaryRaw?.let { hueDiffDeg(ContrastGuard.rgbToHsl(it).h, cHsl.h) } ?: dDom
            min(dDom, dSec) * 1.2f + cHsl.l * 50f + cHsl.s * 40f
        }
    }
    val highlightColor = if (highlightRaw != null && highlightRaw != secondaryRaw) {
        normalizeLiquidTone(
            raw = highlightRaw,
            minS = (0.52f + v * 0.18f).coerceAtMost(0.80f),
            maxS = 0.98f,
            minL = 0.36f + v * 0.10f,
            maxL = (0.60f + v * 0.08f).coerceAtMost(0.70f)
        )
    } else {
        val baseHsl = secondaryRaw?.let { ContrastGuard.rgbToHsl(it) } ?: dominantHsl
        ContrastGuard.hslToRgb(
            h = baseHsl.h,
            s = (baseHsl.s * scalars.satBoost).coerceIn(0.58f, 0.96f),
            l = (0.48f + v * 0.10f).coerceIn(0.40f, 0.64f)
        ).toComposeColor()
    }

    // Spatial bridge pocket (deeper mid-dark chromatic mass)
    val bridgeRaw = gridRaws.firstOrNull { cand ->
        val cHsl = ContrastGuard.rgbToHsl(cand)
        cHsl.l in 0.08f..0.34f && cHsl.s >= 0.12f
    }
    val bridgeColor = if (bridgeRaw != null) {
        normalizeLiquidTone(
            raw = bridgeRaw,
            minS = 0.36f,
            maxS = 0.84f,
            minL = 0.12f,
            maxL = 0.28f
        )
    } else {
        ContrastGuard.hslToRgb(
            h = dominantHsl.h,
            s = (dominantHsl.s * 0.80f).coerceIn(0.32f, 0.76f),
            l = 0.15f
        ).toComposeColor()
    }

    // Preserve genuine dark & black masses extracted from cover shadows/spatial corners
    val darkSorted = allRaws
        .map { it to ContrastGuard.rgbToHsl(it) }
        .filter { (_, hsl) -> hsl.l < 0.26f }
        .sortedBy { (_, hsl) -> hsl.l }

    val darkShare = darkSorted.size.toFloat() / allRaws.size.coerceAtLeast(1)

    val shadowA: Color = if (darkSorted.isNotEmpty()) {
        val (_, dHsl) = darkSorted.first()
        val isNearBlack = dHsl.l < 0.07f || dHsl.s < 0.10f
        if (isNearBlack) {
            ContrastGuard.hslToRgb(0f, 0f, dHsl.l.coerceIn(0.008f, 0.038f)).toComposeColor()
        } else {
            val isWarmMuddy = dHsl.h in 18f..58f
            ContrastGuard.hslToRgb(
                h = dHsl.h,
                s = if (isWarmMuddy) 0.10f else dHsl.s.coerceIn(0.24f, 0.55f),
                l = dHsl.l.coerceIn(0.015f, 0.055f)
            ).toComposeColor()
        }
    } else {
        ContrastGuard.hslToRgb(
            h = dominantHsl.h,
            s = if (dominantHsl.h in 18f..58f) 0.12f else (dominantHsl.s * 0.45f).coerceIn(0.18f, 0.42f),
            l = 0.035f
        ).toComposeColor()
    }

    val shadowB: Color = if (darkSorted.size >= 2 || darkShare >= 0.18f) {
        val (_, dHsl) = darkSorted.getOrElse(1) { darkSorted.first() }
        val isWarmMuddy = dHsl.h in 18f..58f
        ContrastGuard.hslToRgb(
            h = if (dHsl.s < 0.10f) 0f else dHsl.h,
            s = when {
                dHsl.s < 0.10f -> 0f
                isWarmMuddy -> 0.12f
                else -> dHsl.s.coerceIn(0.24f, 0.58f)
            },
            l = dHsl.l.coerceIn(0.020f, 0.075f)
        ).toComposeColor()
    } else {
        val secHsl = secondaryRaw?.let { ContrastGuard.rgbToHsl(it) } ?: dominantHsl
        ContrastGuard.hslToRgb(
            h = secHsl.h,
            s = if (secHsl.h in 18f..58f) 0.14f else (secHsl.s * 0.48f).coerceIn(0.20f, 0.48f),
            l = 0.060f
        ).toComposeColor()
    }

    return listOf(shadowA, dominantColor, secondaryColor, shadowB, highlightColor, bridgeColor)
}

/**
 * Unified 4-style living background engine over obsidian base #060709:
 *  1) MESH_SILK (Strict Android 13+ AGSL Domain-Warped Mesh Shader at 1/6 resolution + safe Canvas fallback)
 *  2) APPLE_MUSIC (6-color chaotic Lissajous organic liquid currents + domain warp + 1:1 TPDF dithering)
 *  3) TONAL (Calm 2-3 tone atmospheric gradient built from cover hues)
 *  4) PURE_BLACK (#060709 pure dark base)
 */
private const val MESH_SILK_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float3 uColor0;
uniform float3 uColor1;
uniform float3 uColor2;
uniform float3 uColor3;
uniform float3 uColor4;

float2 warp(float2 p, float t) {
    float x = sin(p.y * 2.1 + t * 0.62) * 0.28 + cos(p.x * 1.7 - t * 0.45) * 0.20;
    float y = cos(p.x * 2.0 + t * 0.55) * 0.28 + sin(p.y * 1.8 + t * 0.41) * 0.20;
    return p + float2(x, y);
}

half4 main(float2 fragCoord) {
    float2 safeRes = float2(max(uResolution.x, 1.0), max(uResolution.y, 1.0));
    float2 uv = fragCoord / safeRes;
    float aspect = safeRes.x / safeRes.y;
    // Scale 0.85f opens wide, distinct silk folds across the full viewport
    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5) * 0.85;

    float t = uTime * 0.85;
    float2 q = warp(p, t);
    float2 r = warp(q * 1.05 + float2(0.42, -0.32), -t * 0.78);

    // 5 spatially distinct poles: 2 deep shadows (uColor0, uColor3), 2 vivid peaks (uColor1, uColor2), 1 bright ribbon (uColor4)
    float d0 = length(r - float2(-0.36, -0.44));
    float d1 = length(r - float2(0.32, -0.22));
    float d2 = length(r - float2(-0.28, 0.26));
    float d3 = length(r - float2(0.38, 0.46));
    float d4 = length(r - float2(0.02 * sin(t * 0.5), -0.05 * cos(t * 0.45)));

    float w0 = exp(-d0 * d0 * 2.55);
    float w1 = exp(-d1 * d1 * 2.15);
    float w2 = exp(-d2 * d2 * 2.15);
    float w3 = exp(-d3 * d3 * 2.55);
    float w4 = exp(-d4 * d4 * 2.90) * 0.65;

    float total = max(w0 + w1 + w2 + w3 + w4, 0.0001);
    float3 mesh = (uColor0 * w0 + uColor1 * w1 + uColor2 * w2 + uColor3 * w3 + uColor4 * w4) / total;

    // Flowing luminous highlight silk ridge
    float ridge = smoothstep(0.35, 0.90, 0.5 + 0.5 * sin(r.x * 2.6 - r.y * 2.2 + t * 0.65));
    mesh = mix(mesh, uColor4, ridge * 0.24);

    // Gentle bottom contrast anchor keeping dark troughs crisp
    float bottomShade = smoothstep(0.68, 1.0, uv.y) * 0.20;
    mesh = mix(mesh, uColor0, bottomShade);

    return half4(clamp(mesh, float3(0.0), float3(1.0)), 1.0);
}
"""

internal fun createVibrancyColorFilter(saturation: Float, contrast: Float = 1.08f): ColorFilter {
    val cm = ColorMatrix().apply { setToSaturation(saturation) }
    val c = contrast
    val tr = (1f - c) * 127.5f
    val contrastMat = ColorMatrix(
        floatArrayOf(
            c, 0f, 0f, 0f, tr,
            0f, c, 0f, 0f, tr,
            0f, 0f, c, 0f, tr,
            0f, 0f, 0f, 1f, 0f
        )
    )
    cm.timesAssign(contrastMat)
    return ColorFilter.colorMatrix(cm)
}

@Composable
fun LivingAuroraBackdrop(
    palette: LivingPaletteState,
    modifier: Modifier = Modifier
) {
    when (palette.backgroundStyle) {
        BackgroundStyle.PURE_BLACK -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(Color(0xFF060709))
            )
        }
        BackgroundStyle.APPLE_MUSIC -> {
            AppleMusicCoverBackdrop(palette = palette, modifier = modifier)
        }
        BackgroundStyle.TONAL -> {
            TonalAtmosphericBackdrop(palette = palette, modifier = modifier)
        }
        BackgroundStyle.MESH_SILK -> {
            HypnoticMeshSilkBackdrop(palette = palette, modifier = modifier)
        }
    }
}

@Composable
private fun HypnoticMeshSilkBackdrop(
    palette: LivingPaletteState,
    modifier: Modifier = Modifier
) {
    val ext = palette.extendedColorStates
    val shadow0State = ext[0]
    val dominantState = ext[1]
    val secondaryState = ext[2]
    val shadow1State = ext[3]
    val highlightState = ext[4]
    val tState = palette.bgTimeSecondsState

    var shaderFailed by remember { mutableStateOf(false) }
    val runtimeShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(MESH_SILK_AGSL) }.getOrNull()
        } else {
            null
        }
    }
    val shaderBrush = remember(runtimeShader) {
        runtimeShader?.let { ShaderBrush(it) }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF060709))
    ) {
        val lowW = (maxWidth / 6f).coerceAtLeast(60.dp)
        val lowH = (maxHeight / 6f).coerceAtLeast(100.dp)

        // Render Mesh Silk on a 1/6 resolution surface scaled smoothly 6.05x on GPU for effortless 120 FPS
        Canvas(
            modifier = Modifier
                .align(Alignment.TopStart)
                .requiredSize(width = lowW, height = lowH)
                .graphicsLayer {
                    scaleX = 6.05f
                    scaleY = 6.05f
                    transformOrigin = TransformOrigin(0f, 0f)
                }
        ) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val shadow0 = shadow0State.value
            val dominantGlow = dominantState.value
            val secondaryGlow = secondaryState.value
            val shadow1 = shadow1State.value
            val highlightGlow = highlightState.value
            val t = tState.value

            val shader = if (!shaderFailed) runtimeShader else null
            val brush = if (!shaderFailed) shaderBrush else null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null && brush != null) {
                val drawn = try {
                    shader.setFloatUniform("uResolution", w, h)
                    shader.setFloatUniform("uTime", t)
                    shader.setFloatUniform("uColor0", shadow0.red, shadow0.green, shadow0.blue)
                    shader.setFloatUniform("uColor1", dominantGlow.red, dominantGlow.green, dominantGlow.blue)
                    shader.setFloatUniform("uColor2", secondaryGlow.red, secondaryGlow.green, secondaryGlow.blue)
                    shader.setFloatUniform("uColor3", shadow1.red, shadow1.green, shadow1.blue)
                    shader.setFloatUniform("uColor4", highlightGlow.red, highlightGlow.green, highlightGlow.blue)
                    drawRect(brush = brush)
                    true
                } catch (_: Throwable) {
                    shaderFailed = true
                    false
                }
                if (drawn) return@Canvas
            }

            // Crash-proof Canvas silk mesh fallback preserving deep shadow anchors & contrasting ribbons
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(shadow0, dominantGlow, shadow1)
                )
            )
            val radius = max(w, h) * 0.84f
            drawSoftCloud(
                center = Offset(w * (0.72f - 0.18f * cos(t * 0.42f)), h * (0.28f + 0.16f * sin(t * 0.34f))),
                radius = radius,
                color = dominantGlow,
                alpha = 0.88f,
                scaleX = 1.25f,
                scaleY = 0.95f
            )
            drawSoftCloud(
                center = Offset(w * (0.28f + 0.20f * sin(t * 0.46f)), h * (0.66f + 0.16f * cos(t * 0.38f))),
                radius = radius,
                color = secondaryGlow,
                alpha = 0.85f,
                scaleX = 0.95f,
                scaleY = 1.25f
            )
            drawSoftCloud(
                center = Offset(w * (0.50f + 0.22f * sin(t * 0.36f + 1.4f)), h * (0.45f - 0.16f * cos(t * 0.42f))),
                radius = radius * 0.78f,
                color = highlightGlow,
                alpha = 0.52f,
                scaleX = 1.15f,
                scaleY = 1.0f
            )
        }
    }
}

internal fun computeAdaptiveBackdropScrimAlpha(
    isBrightCover: Boolean,
    meanLuminance: Float,
    brightFraction: Float,
    peakLuminance: Float,
    vibrancyFloat: Float,
    scrimFloorOverride: Float? = null,
    preferLightBackdrop: Boolean = false
): Float {
    if (preferLightBackdrop) {
        // Keep light/red covers luminous behind dark/black lyrics text without heavy dark overlay
        val scalars = ContrastGuard.computeVibrancyScalars(vibrancyFloat)
        return (0.06f * scalars.scrimMultiplier).coerceIn(0.02f, 0.14f)
    }
    val scalars = ContrastGuard.computeVibrancyScalars(vibrancyFloat)
    val base = if (isBrightCover) 0.40f else 0.28f
    val scaledBase = scrimFloorOverride ?: (base * scalars.scrimMultiplier)
    // Ramp dark scrim automatically when blurred texture carries bright center/fog so lyrics & controls keep contrast
    val meanExcess = ((meanLuminance - 0.24f) / 0.40f).coerceIn(0f, 1f)
    val brightExcess = ((brightFraction - 0.24f) / 0.56f).coerceIn(0f, 1f)
    val peakExcess = ((peakLuminance - 0.72f) / 0.28f).coerceIn(0f, 1f) * 0.10f
    val adaptiveBoost = max(meanExcess * 0.34f, brightExcess * 0.30f) + peakExcess
    return (scaledBase + adaptiveBoost).coerceIn(0.14f, 0.78f)
}

internal data class AppleLiquidMotionFrame(
    val x0: Float, val y0: Float, val k0: Float,
    val x1: Float, val y1: Float, val k1: Float,
    val x2: Float, val y2: Float, val k2: Float,
    val x3: Float, val y3: Float, val k3: Float,
    val x4: Float, val y4: Float, val k4: Float,
    val x5: Float, val y5: Float, val k5: Float
)

/**
 * Computes 6 independent, incommensurate non-linear Lissajous trajectories and breathing radii
 * for fallback cloud positioning and liquid phase drift.
 */
internal fun computeAppleLiquidMotionFrame(t: Float): AppleLiquidMotionFrame {
    return AppleLiquidMotionFrame(
        x0 = -0.26f + 0.54f * sin(t * 0.23f + 0.4f),
        y0 = -0.24f + 0.56f * cos(t * 0.19f + 1.1f),
        k0 = 3.85f + 0.65f * sin(t * 0.31f),
        x1 = 0.22f + 0.58f * cos(t * 0.31f + 0.9f),
        y1 = -0.18f + 0.56f * sin(t * 0.27f - 0.3f),
        k1 = 3.65f + 0.60f * cos(t * 0.29f + 1.2f),
        x2 = -0.20f - 0.56f * sin(t * 0.37f + 1.8f),
        y2 = 0.22f + 0.54f * cos(t * 0.29f + 0.6f),
        k2 = 3.95f + 0.65f * sin(t * 0.35f + 2.4f),
        x3 = 0.26f - 0.54f * cos(t * 0.21f + 2.7f),
        y3 = 0.26f - 0.52f * sin(t * 0.26f + 1.5f),
        k3 = 4.10f + 0.70f * cos(t * 0.24f + 0.7f),
        x4 = 0.60f * sin(t * 0.43f + 2.3f) + 0.16f * cos(t * 0.17f),
        y4 = 0.60f * cos(t * 0.34f - 1.0f),
        k4 = 4.65f + 0.85f * sin(t * 0.41f + 0.5f),
        x5 = -0.56f * cos(t * 0.28f + 3.9f),
        y5 = 0.62f * sin(t * 0.39f + 0.8f),
        k5 = 3.80f + 0.65f * cos(t * 0.33f + 1.9f)
    )
}

internal data class AppleLiquidLayerSampleTransform(
    val cx: Float,
    val cy: Float,
    val cosScale: Float,
    val sinScale: Float
)

/**
 * Computes 4 independent multi-scale layer transforms (0.68x, 1.12x, 1.58x, 0.90x)
 * with opposing non-clockwork angular drifts and Lissajous UV centers for TileMode.MIRROR sampling.
 */
internal fun computeAppleLiquidSampleLayers(t: Float): List<AppleLiquidLayerSampleTransform> {
    val angles = floatArrayOf(
        -t * 0.09f + 0.35f,
        t * 0.12f + 1.65f,
        -t * 0.14f + 3.15f,
        t * 0.07f + 4.40f
    )
    val scales = floatArrayOf(0.68f, 1.12f, 1.58f, 0.90f)
    val centersX = floatArrayOf(
        0.50f + 0.24f * sin(t * 0.19f + 0.2f),
        0.50f - 0.26f * cos(t * 0.23f + 1.1f),
        0.50f + 0.28f * sin(t * 0.27f + 2.4f),
        0.50f - 0.22f * sin(t * 0.15f + 4.1f)
    )
    val centersY = floatArrayOf(
        0.50f + 0.22f * cos(t * 0.16f + 0.5f),
        0.50f + 0.24f * sin(t * 0.21f + 0.7f),
        0.50f - 0.25f * cos(t * 0.18f + 1.9f),
        0.50f - 0.26f * cos(t * 0.24f + 2.8f)
    )
    return List(4) { i ->
        AppleLiquidLayerSampleTransform(
            cx = centersX[i],
            cy = centersY[i],
            cosScale = cos(angles[i]) * scales[i],
            sinScale = sin(angles[i]) * scales[i]
        )
    }
}

/**
 * Apple Music Fluid Artwork AGSL shader (API 33+):
 *  - Rendered at 1/5 screen resolution (~104K px vs 2.6M px) and bilinearly upscaled by GPU (25x lighter)
 *  - Samples 128x128 smooth contrastive cover map via TileMode.MIRROR BitmapShader (bilinear filtered)
 *  - Mixes 4 independent multi-scale warped & counter-drifting layers with sharpened wave masks
 *    so dark shadows remain deep (~#040407) instead of collapsing into flat mid-gray
 *  - Preserves vivid colors via S-curve + vibrancy boost + soft highlight knee (maxLuma ~0.58-0.64)
 */
private const val APPLE_MUSIC_LIQUID_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform shader uArtwork;
uniform float2 uMapSize;
uniform float4 uLayer0;
uniform float4 uLayer1;
uniform float4 uLayer2;
uniform float4 uLayer3;
uniform float2 uTone;

float2 mapSampleCoord(float2 warpedP, float4 layer, float2 mapSize) {
    float2 r = float2(
        warpedP.x * layer.z - warpedP.y * layer.w,
        warpedP.x * layer.w + warpedP.y * layer.z
    );
    return (layer.xy + r) * mapSize;
}

half4 main(float2 fragCoord) {
    float2 safeRes = max(uResolution, float2(1.0));
    float2 uv = fragCoord / safeRes;
    float aspect = safeRes.x / safeRes.y;
    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);

    float t = uTime;
    // Multi-octave sin/cos domain warp dissolving square cover silhouette into flowing waves
    float2 w1 = float2(
        sin(p.y * 2.15 + t * 0.37) * 0.24 + cos(p.x * 1.65 - t * 0.29) * 0.16,
        cos(p.x * 2.05 - t * 0.33) * 0.24 + sin(p.y * 1.75 + t * 0.26) * 0.16
    );
    float2 q = p + w1;
    float2 w2 = float2(
        cos(q.y * 3.10 - t * 0.43 + 1.4) * 0.12,
        sin(q.x * 2.85 + t * 0.39 + 0.7) * 0.12
    );
    float2 wp = q + w2;

    half3 s0 = uArtwork.eval(mapSampleCoord(wp, uLayer0, uMapSize)).rgb;
    half3 s1 = uArtwork.eval(mapSampleCoord(wp * 1.12 + w2 * 0.85, uLayer1, uMapSize)).rgb;
    half3 s2 = uArtwork.eval(mapSampleCoord(q - w2 * 1.20, uLayer2, uMapSize)).rgb;
    half3 s3 = uArtwork.eval(mapSampleCoord(float2(wp.y, -wp.x) * 0.92 + w1 * 0.55, uLayer3, uMapSize)).rgb;

    // Sharpened spatial wave partition prevents averaging dark + bright layers into uniform gray
    float mA = 0.5 + 0.5 * sin(wp.x * 2.60 + wp.y * 1.85 + t * 0.41);
    float mB = 0.5 + 0.5 * cos(wp.y * 2.35 - wp.x * 2.05 - t * 0.35);
    float w0 = mA * mB;
    float w1m = (1.0 - mA) * mB;
    float w2m = mA * (1.0 - mB);
    float w3m = (1.0 - mA) * (1.0 - mB);
    w0 *= w0;
    w1m *= w1m;
    w2m *= w2m;
    w3m *= w3m;
    float wSum = max(w0 + w1m + w2m + w3m, 0.0001);

    half3 col = (
        s0 * half(w0) +
        s1 * half(w1m) +
        s2 * half(w2m) +
        s3 * half(w3m)
    ) / half(wSum);

    // High-contrast S-curve preserves deep true blacks (~#040407) alongside vibrant highlights
    col = clamp(col, half3(0.0), half3(1.0));
    half3 scurve = col * col * (half3(3.0) - half3(2.0) * col);
    col = mix(col, scurve, half(0.74));

    // Vibrancy boost preserving monochrome neutrality (mix(lum, col, sat) == col when monochrome)
    half lum = dot(col, half3(0.2126, 0.7152, 0.0722));
    col = clamp(mix(half3(lum), col, half(uTone.x)), half3(0.0), half3(1.0));

    // Smooth highlight knee capping blinding peaks (~0.58-0.64) while leaving dark shadows untouched
    half outLum = dot(col, half3(0.2126, 0.7152, 0.0722));
    half knee = half(0.32);
    half excess = max(outLum - knee, half(0.0));
    half head = max(half(uTone.y) - knee, half(0.08));
    half targetLum = knee + head * (excess / (excess + head * half(0.65)));
    half lumScale = outLum > half(0.001) ? (targetLum / outLum) : half(1.0);
    col = clamp(col * lumScale, half3(0.0), half3(1.0));

    return half4(col, half(1.0));
}
"""

@Composable
internal fun AppleMusicCoverBackdrop(
    palette: LivingPaletteState,
    modifier: Modifier = Modifier,
    topScrimAlphaOverride: Float? = null,
    preferLightBackdrop: Boolean = false
) {
    val liquid = palette.appleLiquidColorStates
    val colorMap = palette.appleLiquidColorMap
    val tState = palette.bgTimeSecondsState

    var shaderFailed by remember { mutableStateOf(false) }
    val runtimeShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(APPLE_MUSIC_LIQUID_AGSL) }.getOrNull()
        } else {
            null
        }
    }
    val artworkBitmapShader = remember(colorMap) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && colorMap != null && !colorMap.isRecycled) {
            runCatching {
                BitmapShader(colorMap, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR).apply {
                    filterMode = BitmapShader.FILTER_MODE_LINEAR
                }
            }.getOrNull()
        } else {
            null
        }
    }
    val shaderBrush = remember(runtimeShader) {
        runtimeShader?.let { ShaderBrush(it) }
    }

    val edgeScrimAlpha = remember(
        palette.vibrancyFloat,
        topScrimAlphaOverride,
        preferLightBackdrop
    ) {
        if (preferLightBackdrop) {
            0.04f
        } else {
            val base = topScrimAlphaOverride ?: (0.10f * ContrastGuard.computeVibrancyScalars(palette.vibrancyFloat).scrimMultiplier)
            base.coerceIn(0.04f, 0.24f)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF030406))
    ) {
        val lowW = (maxWidth / 5f).coerceAtLeast(72.dp)
        val lowH = (maxHeight / 5f).coerceAtLeast(120.dp)

        // Render liquid fluid shader at renderScale = 1/5 and upscale smoothly on GPU for 90+ FPS on Adreno 610
        Canvas(
            modifier = Modifier
                .align(Alignment.TopStart)
                .requiredSize(width = lowW, height = lowH)
                .graphicsLayer {
                    scaleX = 5.05f
                    scaleY = 5.05f
                    transformOrigin = TransformOrigin(0f, 0f)
                }
        ) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val t = tState.value
            val shader = if (!shaderFailed) runtimeShader else null
            val brush = if (!shaderFailed) shaderBrush else null
            val bmpShader = artworkBitmapShader

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                shader != null &&
                brush != null &&
                bmpShader != null &&
                colorMap != null &&
                !colorMap.isRecycled
            ) {
                val drawn = try {
                    val layers = computeAppleLiquidSampleLayers(t)
                    val v = palette.vibrancyFloat.coerceIn(0f, 1f)
                    val vibrancySat = 1.08f + v * 0.62f
                    val maxLuma = if (preferLightBackdrop) 0.84f else (0.58f + v * 0.08f).coerceIn(0.56f, 0.68f)

                    shader.setFloatUniform("uResolution", w, h)
                    shader.setFloatUniform("uTime", t)
                    shader.setInputShader("uArtwork", bmpShader)
                    shader.setFloatUniform("uMapSize", colorMap.width.toFloat(), colorMap.height.toFloat())
                    shader.setFloatUniform("uLayer0", layers[0].cx, layers[0].cy, layers[0].cosScale, layers[0].sinScale)
                    shader.setFloatUniform("uLayer1", layers[1].cx, layers[1].cy, layers[1].cosScale, layers[1].sinScale)
                    shader.setFloatUniform("uLayer2", layers[2].cx, layers[2].cy, layers[2].cosScale, layers[2].sinScale)
                    shader.setFloatUniform("uLayer3", layers[3].cx, layers[3].cy, layers[3].cosScale, layers[3].sinScale)
                    shader.setFloatUniform("uTone", vibrancySat, maxLuma)
                    drawRect(brush = brush)
                    true
                } catch (_: Throwable) {
                    shaderFailed = true
                    false
                }
                if (drawn) return@Canvas
            }

            // API < 33 / No-artwork smooth high-contrast Canvas fallback (tight separated plumes preserving deep blacks)
            val c0 = liquid[0].value
            val c1 = liquid[1].value
            val c2 = liquid[2].value
            val c3 = liquid[3].value
            val c4 = liquid[4].value
            val motion = computeAppleLiquidMotionFrame(t)

            drawRect(c0)
            val baseRadius = max(w, h) * 0.46f
            fun px(nx: Float) = w * (0.5f + nx * 0.40f)
            fun py(ny: Float) = h * (0.5f + ny * 0.40f)

            drawSoftCloud(Offset(px(motion.x1), py(motion.y1)), baseRadius * 1.06f, c1, 0.86f, 1.24f, 0.88f)
            drawSoftCloud(Offset(px(motion.x2), py(motion.y2)), baseRadius * 0.96f, c2, 0.82f, 0.90f, 1.20f)
            drawSoftCloud(Offset(px(motion.x4), py(motion.y4)), baseRadius * 0.78f, c4, 0.68f, 0.88f, 1.16f)
            // Localized deep shadow wave carving dark obsidian troughs without gray fog
            drawSoftCloud(Offset(px(motion.x3), py(motion.y3)), baseRadius * 0.88f, c3, 0.86f, 1.14f, 0.92f)
        }

        // Edge-only top/bottom legibility anchor leaving center waves untouched (zero gray veil)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0xFF030406).copy(alpha = (edgeScrimAlpha * 1.15f).coerceIn(0.04f, 0.28f)),
                        0.22f to Color.Transparent,
                        0.78f to Color.Transparent,
                        1.0f to Color(0xFF030406).copy(alpha = (edgeScrimAlpha * 1.25f).coerceIn(0.05f, 0.32f))
                    )
                )
        )
    }
}

/**
 * Rotating dual-layer blurred artwork backdrop reserved strictly for PlayerBackgroundMode.BLUR ("Размытие").
 */
@Composable
internal fun BlurredCoverBackdrop(
    palette: LivingPaletteState,
    modifier: Modifier = Modifier,
    topScrimAlphaOverride: Float? = null,
    preferLightBackdrop: Boolean = false
) {
    val cover = palette.appleMusicCoverBitmap
    val scrimAlpha = remember(
        palette.isBrightCover,
        palette.backdropMeanLuminance,
        palette.backdropBrightFraction,
        palette.backdropPeakLuminance,
        palette.vibrancyFloat,
        topScrimAlphaOverride,
        preferLightBackdrop
    ) {
        computeAdaptiveBackdropScrimAlpha(
            isBrightCover = palette.isBrightCover,
            meanLuminance = palette.backdropMeanLuminance,
            brightFraction = palette.backdropBrightFraction,
            peakLuminance = palette.backdropPeakLuminance,
            vibrancyFloat = palette.vibrancyFloat,
            scrimFloorOverride = topScrimAlphaOverride,
            preferLightBackdrop = preferLightBackdrop
        )
    }
    val edgeVignetteAlpha = remember(palette.backdropMeanLuminance, palette.backdropBrightFraction, preferLightBackdrop) {
        if (preferLightBackdrop) {
            0.10f
        } else {
            val lumLift = max(
                ((palette.backdropMeanLuminance - 0.24f) / 0.45f).coerceIn(0f, 1f),
                ((palette.backdropBrightFraction - 0.25f) / 0.55f).coerceIn(0f, 1f)
            )
            (0.32f + lumLift * 0.30f).coerceIn(0.30f, 0.68f)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF060709))
    ) {
        if (cover != null) {
            val coverSizeDp = maxDp(maxWidth, maxHeight) * 1.04f
            val totalToInnerRatio = ArtworkBlurHelper.APPLE_TOTAL_SIZE.toFloat() / ArtworkBlurHelper.APPLE_INNER_SIZE.toFloat()
            val innerToTotalRatio = ArtworkBlurHelper.APPLE_INNER_SIZE.toFloat() / ArtworkBlurHelper.APPLE_TOTAL_SIZE.toFloat()
            val paddedLayerSize = coverSizeDp * totalToInnerRatio
            val tState = palette.bgTimeSecondsState

            // Layer 1: Balanced 1.22x scale preserves dark perimeter & corners while gently orbiting in 360°
            Image(
                bitmap = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .align(Alignment.Center)
                    .requiredSize(paddedLayerSize)
                    .graphicsLayer {
                        val t = tState.value
                        val orbitX = (size.width * innerToTotalRatio) * 0.07f * sin(t * 0.42f)
                        val orbitY = (size.height * innerToTotalRatio) * 0.06f * cos(t * 0.35f)
                        scaleX = 1.22f
                        scaleY = 1.22f
                        translationX = orbitX
                        translationY = orbitY
                        rotationZ = (t * 15f) % 360f
                    }
            )

            // Layer 2: Mirrored cover at 1.48x & lower alpha (0.34f) so bright centers never fog dark edges into flat gray
            Image(
                bitmap = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .align(Alignment.Center)
                    .requiredSize(paddedLayerSize)
                    .graphicsLayer {
                        val t = tState.value
                        val orbitX = -(size.width * innerToTotalRatio) * 0.11f * cos(t * 0.38f + 1.1f)
                        val orbitY = (size.height * innerToTotalRatio) * 0.11f * sin(t * 0.34f + 0.7f)
                        alpha = 0.34f
                        scaleX = -1.48f
                        scaleY = 1.48f
                        translationX = orbitX
                        translationY = orbitY
                        rotationZ = ((-t * 11f) + 42f) % 360f
                    }
            )

            // Adaptive vertical scrim + radial obsidian corner vignette guaranteeing text contrast & deep blacks
            val scrimColorStops = if (preferLightBackdrop) {
                arrayOf(
                    0.0f to Color(0xFF060709).copy(alpha = 0.18f),
                    0.18f to Color(0xFF060709).copy(alpha = (scrimAlpha * 0.45f).coerceIn(0.01f, 0.06f)),
                    0.80f to Color(0xFF060709).copy(alpha = (scrimAlpha * 0.45f).coerceIn(0.01f, 0.06f)),
                    1.0f to Color(0xFF060709).copy(alpha = 0.24f)
                )
            } else {
                arrayOf(
                    0.0f to Color(0xFF060709).copy(alpha = (scrimAlpha * 1.12f).coerceIn(0.16f, 0.80f)),
                    0.48f to Color(0xFF060709).copy(alpha = (scrimAlpha * 0.78f).coerceIn(0.10f, 0.66f)),
                    1.0f to Color(0xFF060709).copy(alpha = (scrimAlpha * 1.22f).coerceIn(0.18f, 0.84f))
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(colorStops = scrimColorStops))
                    .background(
                        Brush.radialGradient(
                            colorStops = arrayOf(
                                0.35f to Color.Transparent,
                                1.0f to Color(0xFF060709).copy(alpha = edgeVignetteAlpha)
                            )
                        )
                    )
            )
        } else {
            // Seamless ambient cloud fallback when idle/without decoded cover
            Canvas(modifier = Modifier.fillMaxSize()) {
                val t = palette.bgTimeSecondsState.value
                val clouds = palette.cloudColorStates
                val intensity = if (palette.isTrackActive) 0.92f else 0.72f
                drawSoftCloud(
                    Offset(size.width * (0.3f + 0.2f * sin(t * 0.45f)), size.height * 0.3f),
                    size.width * 0.9f,
                    clouds[0].value,
                    0.46f * intensity,
                    1.1f,
                    0.95f
                )
                drawSoftCloud(
                    Offset(size.width * (0.7f - 0.2f * cos(t * 0.40f)), size.height * 0.65f),
                    size.width * 0.85f,
                    clouds[1].value,
                    0.40f * intensity,
                    0.95f,
                    1.1f
                )
            }
        }
    }
}

@Composable
private fun TonalAtmosphericBackdrop(
    palette: LivingPaletteState,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(Color(0xFF060709))
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // 12-second smooth harmonic cycle (frozen automatically when dynamicBackgroundEnabled == false)
        val t = palette.bgTimeSecondsState.value
        val omega = (2f * PI.toFloat()) / 12f
        val phase = t * omega
        val clouds = palette.cloudColorStates
        val ext = palette.extendedColorStates
        val scalars = ContrastGuard.computeVibrancyScalars(palette.vibrancyFloat)
        val intensity = (if (palette.isTrackActive) 1.0f else 0.80f) * scalars.tonalMixMultiplier

        // Rich multi-tone diagonal gradient pulling top dominant, opposing accent & luminous highlight from cover
        val topDominant = ext[1].value
        val opposingAccent = ext[2].value
        val shadowBase = ext[0].value
        val luminousEdge = clouds[2].value

        val stop0 = lerp(Color(0xFF060709), topDominant, (0.72f * intensity).coerceIn(0.28f, 0.94f))
        val stop1 = lerp(Color(0xFF060709), clouds[0].value, (0.58f * intensity).coerceIn(0.22f, 0.86f))
        val stop2 = lerp(shadowBase, opposingAccent, (0.62f * intensity).coerceIn(0.22f, 0.88f))
        val stop3 = lerp(Color(0xFF060709), luminousEdge, (0.44f * intensity).coerceIn(0.14f, 0.72f))

        // Animated diagonal/angular sweep so contrasting cover colors shimmer smoothly
        val startOffset = Offset(
            x = w * (0.14f + 0.16f * sin(phase)),
            y = h * (0.04f + 0.10f * cos(phase * 0.8f))
        )
        val endOffset = Offset(
            x = w * (0.88f - 0.16f * cos(phase * 0.9f)),
            y = h * (0.96f - 0.08f * sin(phase))
        )
        val midStop = (0.38f + 0.09f * sin(phase)).coerceIn(0.26f, 0.56f)
        val accentStop = (0.74f + 0.08f * cos(phase)).coerceIn(0.60f, 0.88f)

        drawRect(
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to stop0,
                    midStop to stop1,
                    accentStop to stop2,
                    1.0f to stop3
                ),
                start = startOffset,
                end = endOffset
            )
        )

        // Upper dominant soft radial wash
        drawSoftCloud(
            center = Offset(
                w * (0.34f + 0.22f * sin(phase)),
                h * (0.24f + 0.10f * cos(phase))
            ),
            radius = max(w, h) * 0.72f,
            color = topDominant,
            alpha = (0.38f * intensity).coerceIn(0.14f, 0.62f),
            scaleX = 1.28f,
            scaleY = 0.92f
        )

        // Opposing vibrant diagonal bloom (catches contrasting hue like coral red on dark teal cover)
        val counterBreath = 0.64f + 0.36f * ((sin(phase + 2.1f) + 1f) * 0.5f)
        drawSoftCloud(
            center = Offset(
                w * (0.68f - 0.24f * cos(phase)),
                h * (0.72f - 0.12f * sin(phase))
            ),
            radius = max(w, h) * 0.64f,
            color = opposingAccent,
            alpha = (0.36f * intensity * counterBreath).coerceIn(0.12f, 0.58f),
            scaleX = 1.16f,
            scaleY = 1.04f
        )
    }
}

private fun DrawScope.drawSoftCloud(
    center: Offset,
    radius: Float,
    color: Color,
    alpha: Float,
    scaleX: Float,
    scaleY: Float
) {
    if (alpha <= 0.002f || radius <= 1f) return
    withTransform({
        scale(scaleX = scaleX, scaleY = scaleY, pivot = center)
    }) {
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to color.copy(alpha = alpha),
                    0.52f to color.copy(alpha = alpha * 0.40f),
                    1.00f to Color.Transparent
                ),
                center = center,
                radius = radius
            ),
            radius = radius,
            center = center
        )
    }
}

