package com.clawdbridge.app.ui.theme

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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max as maxDp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clawdbridge.app.media.ArtworkBlurHelper
import com.clawdbridge.app.model.NowPlayingData
import com.clawdbridge.app.state.BackgroundStyle
import com.clawdbridge.app.state.BackgroundVibrancy
import com.clawdbridge.app.state.PlayerBackgroundMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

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

    data class Oklab(val l: Float, val a: Float, val b: Float)
    data class Oklch(val l: Float, val c: Float, val h: Float)

    private fun srgbToLinear(c: Float): Float {
        val v = c.coerceIn(0f, 1f)
        return if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
    }

    private fun linearToSrgb(c: Float): Float {
        val v = c.coerceIn(0f, 1f)
        return if (v <= 0.0031308f) v * 12.92f else 1.055f * v.pow(1f / 2.4f) - 0.055f
    }

    fun rgbToOklab(rgb: Int): Oklab {
        val r = srgbToLinear(((rgb shr 16) and 0xFF) / 255f)
        val g = srgbToLinear(((rgb shr 8) and 0xFF) / 255f)
        val b = srgbToLinear((rgb and 0xFF) / 255f)

        val l = 0.41222147f * r + 0.53633254f * g + 0.05144599f * b
        val m = 0.21190350f * r + 0.68069955f * g + 0.10739696f * b
        val s = 0.08830246f * r + 0.28171884f * g + 0.62997870f * b

        val lC = cbrt(l.toDouble()).toFloat()
        val mC = cbrt(m.toDouble()).toFloat()
        val sC = cbrt(s.toDouble()).toFloat()

        return Oklab(
            l = 0.21045426f * lC + 0.79361779f * mC - 0.00407205f * sC,
            a = 1.97799850f * lC - 2.42859221f * mC + 0.45059371f * sC,
            b = 0.02590404f * lC + 0.78277177f * mC - 0.80867577f * sC
        )
    }

    fun oklabToLinearRgb(l: Float, a: Float, b: Float): Triple<Float, Float, Float> {
        val l_ = l + 0.39633778f * a + 0.21580376f * b
        val m_ = l - 0.10556135f * a - 0.06385417f * b
        val s_ = l - 0.08948418f * a - 1.29148555f * b

        val l3 = l_ * l_ * l_
        val m3 = m_ * m_ * m_
        val s3 = s_ * s_ * s_

        val r = +4.07674166f * l3 - 3.30771159f * m3 + 0.23096993f * s3
        val g = -1.26843800f * l3 + 2.60975740f * m3 - 0.34131940f * s3
        val bOut = -0.00419609f * l3 - 0.70341861f * m3 + 1.70761470f * s3
        return Triple(r, g, bOut)
    }

    fun oklabToRgb(l: Float, a: Float, b: Float): Int {
        val (rLin, gLin, bLin) = oklabToLinearRgb(l, a, b)
        val r = (linearToSrgb(rLin).coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
        val g = (linearToSrgb(gLin).coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
        val bOut = (linearToSrgb(bLin).coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (r shl 16) or (g shl 8) or bOut
    }

    fun rgbToOklch(rgb: Int): Oklch {
        val lab = rgbToOklab(rgb)
        val c = sqrt(lab.a * lab.a + lab.b * lab.b)
        val h = if (c < 1e-5f) 0f else ((atan2(lab.b, lab.a) * 180f / PI.toFloat()) + 360f) % 360f
        return Oklch(lab.l.coerceIn(0f, 1f), c, h)
    }

    /**
     * Converts OKLCH (L, C, H) to sRGB Int with fast 6-step gamut chroma clip
     * so hue and perceptual lightness stay honest even for saturated reds & cyans.
     */
    fun oklchToRgb(l: Float, c: Float, h: Float): Int {
        val clampedL = l.coerceIn(0f, 1f)
        val rad = ((h % 360f) + 360f) % 360f * (PI.toFloat() / 180f)
        val cosH = cos(rad)
        val sinH = sin(rad)
        var lo = 0f
        var hi = c.coerceIn(0f, 0.40f)
        val (rHi, gHi, bHi) = oklabToLinearRgb(clampedL, hi * cosH, hi * sinH)
        val inGamutHi = rHi in -0.001f..1.001f && gHi in -0.001f..1.001f && bHi in -0.001f..1.001f
        val bestC = if (inGamutHi) {
            hi
        } else {
            repeat(7) {
                val mid = (lo + hi) * 0.5f
                val (rM, gM, bM) = oklabToLinearRgb(clampedL, mid * cosH, mid * sinH)
                if (rM in 0f..1f && gM in 0f..1f && bM in 0f..1f) lo = mid else hi = mid
            }
            lo
        }
        return oklabToRgb(clampedL, bestC * cosH, bestC * sinH)
    }

    fun oklabLerpColor(c1: Color, c2: Color, t: Float): Color {
        val clampedT = t.coerceIn(0f, 1f)
        val rgb1 = ((c1.red * 255f + 0.5f).toInt().coerceIn(0, 255) shl 16) or
            ((c1.green * 255f + 0.5f).toInt().coerceIn(0, 255) shl 8) or
            (c1.blue * 255f + 0.5f).toInt().coerceIn(0, 255)
        val rgb2 = ((c2.red * 255f + 0.5f).toInt().coerceIn(0, 255) shl 16) or
            ((c2.green * 255f + 0.5f).toInt().coerceIn(0, 255) shl 8) or
            (c2.blue * 255f + 0.5f).toInt().coerceIn(0, 255)
        val lab1 = rgbToOklab(rgb1)
        val lab2 = rgbToOklab(rgb2)
        val outRgb = oklabToRgb(
            l = lab1.l + (lab2.l - lab1.l) * clampedT,
            a = lab1.a + (lab2.a - lab1.a) * clampedT,
            b = lab1.b + (lab2.b - lab1.b) * clampedT
        )
        return outRgb.toComposeColor()
    }
}

internal fun Int.toComposeColor(): Color = Color(
    red = ((this shr 16) and 0xFF) / 255f,
    green = ((this shr 8) and 0xFF) / 255f,
    blue = (this and 0xFF) / 255f,
    alpha = 1f
)

internal fun Color.toRgb24(): Int =
    (((red * 255f + 0.5f).toInt().coerceIn(0, 255)) shl 16) or
        (((green * 255f + 0.5f).toInt().coerceIn(0, 255)) shl 8) or
        ((blue * 255f + 0.5f).toInt().coerceIn(0, 255))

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
    val backdropTopMeanLuminance: Float = backdropMeanLuminance,
    val backdropTopBrightFraction: Float = backdropBrightFraction,
    val backdropBottomMeanLuminance: Float = backdropMeanLuminance,
    val backdropBottomBrightFraction: Float = backdropBrightFraction,
    internal val uiTimeSecondsState: State<Float>,
    internal val bgTimeSecondsState: State<Float>,
    internal val cloudColorStates: List<State<Color>>,
    internal val extendedColorStates: List<State<Color>>,
    internal val gridColorStates: List<State<Color>>,
    internal val appleLiquidColorStates: List<State<Color>> = extendedColorStates,
    internal val appleLiquidColorMap: Bitmap? = null,
    internal val appleLiquidColorImage: ImageBitmap? = null,
    internal val targetCloudPalette: List<Color> = emptyList(),
    internal val targetMeshSilkPalette: List<Color> = emptyList(),
    internal val targetGridNinePalette: List<Color> = emptyList(),
    internal val targetAppleLiquidPalette: List<Color> = emptyList(),
    internal val targetTonalStops: List<Color> = emptyList()
)

@Composable
fun rememberLivingPaletteState(
    liveState: NowPlayingData,
    artworkBitmap: Bitmap? = null,
    dynamicBackgroundEnabled: Boolean = true,
    backgroundStyle: BackgroundStyle = BackgroundStyle.APPLE_MUSIC,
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
        targetExtended6,
        clampedVibrancyFloat
    ) {
        computeGridNinePalette(
            isTrackActive = isTrackActive,
            gridColorsHex = liveState.gridColorsHex,
            extendedFallback = targetExtended6,
            vibrancyFloat = clampedVibrancyFloat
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
        val peakLuminance: Float,
        val topMeanLuminance: Float,
        val topBrightFraction: Float,
        val bottomMeanLuminance: Float,
        val bottomBrightFraction: Float
    )
    val preparedAppleTexture by produceState<PreparedAppleTextureState>(
        initialValue = PreparedAppleTextureState(null, 0.18f, 0f, 0.30f, 0.18f, 0f, 0.18f, 0f),
        key1 = artworkBitmap,
        key2 = isTrackActive,
        key3 = appleSaturationSteps
    ) {
        val bmp = artworkBitmap?.takeIf { !it.isRecycled }
        value = if (!isTrackActive || bmp == null) {
            PreparedAppleTextureState(null, 0.18f, 0f, 0.30f, 0.18f, 0f, 0.18f, 0f)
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
                        peakLuminance = tex.peakLuminance,
                        topMeanLuminance = tex.topMeanLuminance,
                        topBrightFraction = tex.topBrightFraction,
                        bottomMeanLuminance = tex.bottomMeanLuminance,
                        bottomBrightFraction = tex.bottomBrightFraction
                    )
                }.getOrElse {
                    PreparedAppleTextureState(null, 0.18f, 0f, 0.30f, 0.18f, 0f, 0.18f, 0f)
                }
            }
        }
    }

    // 3b. Real 64x64 ultra-soft multi-pass blurred cover texture (no noise, no padding) for AppleMusicCoverBackdrop
    val liquidMapSatSteps = remember(clampedVibrancyFloat) {
        val sat = (1.14f + clampedVibrancyFloat * 0.28f).coerceIn(1.05f, 1.48f)
        (sat * 50f).roundToInt()
    }
    data class PreparedLiquidColorMapState(
        val bitmap: Bitmap?,
        val image: ImageBitmap?
    )
    val preparedLiquidColorMap by produceState<PreparedLiquidColorMapState>(
        initialValue = PreparedLiquidColorMapState(null, null),
        key1 = artworkBitmap,
        key2 = isTrackActive,
        key3 = liquidMapSatSteps
    ) {
        val bmp = artworkBitmap?.takeIf { !it.isRecycled }
        value = if (!isTrackActive || bmp == null) {
            PreparedLiquidColorMapState(null, null)
        } else {
            withContext(Dispatchers.Default) {
                runCatching {
                    val sat = liquidMapSatSteps / 50f
                    val mapBmp = ArtworkBlurHelper.createContrastiveLiquidColorMap(
                        source = bmp,
                        saturation = sat,
                        contrast = 1.12f,
                        blackBias = -6f,
                        onStepCheck = { coroutineContext.ensureActive() }
                    )
                    PreparedLiquidColorMapState(
                        bitmap = mapBmp,
                        image = mapBmp.asImageBitmap()
                    )
                }.getOrElse {
                    PreparedLiquidColorMapState(null, null)
                }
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

    val tonalVibrancySteps = remember(clampedVibrancyFloat) {
        (clampedVibrancyFloat * 25f).roundToInt()
    }
    val targetTonalStops = remember(
        targetGrid9,
        targetExtended6,
        targetClouds,
        isTrackActive,
        tonalVibrancySteps
    ) {
        val vib = tonalVibrancySteps / 25f
        val zones = selectTonalFourZoneColors(
            gridColors = targetGrid9,
            extendedColors = targetExtended6,
            cloudColors = targetClouds,
            isTrackActive = isTrackActive
        )
        buildTonalOklabGradientStops(
            topDominant = zones.upperTone,
            opposingAccent = zones.lowerSecondary,
            luminousEdge = zones.centerAccent,
            vibrancyFloat = vib,
            deepBase = zones.deepBase,
            centerAccent = zones.centerAccent
        )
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
        backdropTopMeanLuminance = preparedAppleTexture.topMeanLuminance,
        backdropTopBrightFraction = preparedAppleTexture.topBrightFraction,
        backdropBottomMeanLuminance = preparedAppleTexture.bottomMeanLuminance,
        backdropBottomBrightFraction = preparedAppleTexture.bottomBrightFraction,
        uiTimeSecondsState = uiTimeSecondsState,
        bgTimeSecondsState = bgTimeSecondsState,
        cloudColorStates = cloudStates,
        extendedColorStates = extendedStates,
        gridColorStates = gridStates,
        appleLiquidColorStates = appleLiquidStates,
        appleLiquidColorMap = preparedLiquidColorMap.bitmap,
        appleLiquidColorImage = preparedLiquidColorMap.image,
        targetCloudPalette = targetClouds,
        targetMeshSilkPalette = targetExtended6,
        targetGridNinePalette = targetGrid9,
        targetAppleLiquidPalette = targetAppleLiquid6,
        targetTonalStops = targetTonalStops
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
            h = h0.h,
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
            Color(0xFF070C12), // deep shadow anchor 0
            Color(0xFF1A7365), // vivid dominant emerald
            Color(0xFF2B529E), // contrasting sapphire accent
            Color(0xFF0B0E1B), // deep shadow anchor 1
            Color(0xFF6B52C8), // luminous violet fold
            Color(0xFF143642)
        )
    }

    val v = vibrancyFloat.coerceIn(0f, 1f)
    val scalars = ContrastGuard.computeVibrancyScalars(v)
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
        // High-contrast strictly achromatic silk (S == 0) with deep velvet black and silver highlights
        return listOf(
            Color(0xFF080808), // shadow anchor 0
            Color(0xFF525252), // mid charcoal wave
            Color(0xFF8C8C8C), // bright silver accent
            Color(0xFF131313), // shadow anchor 1
            Color(0xFFC8C8C8), // specular pearl fold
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
    val dominantLch = ContrastGuard.rgbToOklch(dominantRaw)
    val dominantColor = ContrastGuard.normalizeMeshSilkRgb(dominantRaw, vibrancy, v).toComposeColor()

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

    // For single-hue covers, NEVER invent foreign hues — vary strictly lightness/depth in the real cover hue
    val secondaryColor = if (secondaryRaw != null) {
        ContrastGuard.normalizeMeshSilkRgb(secondaryRaw, vibrancy, v).toComposeColor()
    } else {
        ContrastGuard.oklchToRgb(
            l = (dominantLch.l * 0.76f).coerceIn(0.35f, 0.48f),
            c = (dominantLch.c * (0.86f + v * 0.24f)).coerceIn(0.11f, 0.26f),
            h = dominantLch.h
        ).toComposeColor()
    }

    val highlightRaw = chromatic.drop(1).firstOrNull { cand ->
        cand != secondaryRaw &&
            (secondaryRaw == null || hueDiffDeg(ContrastGuard.rgbToHsl(secondaryRaw).h, ContrastGuard.rgbToHsl(cand).h) >= 18f)
    }
    val highlightColor = if (highlightRaw != null) {
        val hlLch = ContrastGuard.rgbToOklch(highlightRaw)
        ContrastGuard.oklchToRgb(
            l = (hlLch.l + 0.12f + v * 0.06f).coerceIn(0.64f, 0.80f),
            c = (hlLch.c * (0.88f + v * 0.22f)).coerceIn(0.10f, 0.25f),
            h = hlLch.h
        ).toComposeColor()
    } else {
        ContrastGuard.oklchToRgb(
            l = (0.64f + v * 0.08f).coerceIn(0.62f, 0.78f),
            c = (dominantLch.c * 0.84f).coerceIn(0.11f, 0.24f),
            h = dominantLch.h
        ).toComposeColor()
    }

    val shadow0 = ContrastGuard.buildMeshSilkShadowAnchorRgb(dominantRaw).toComposeColor()
    val shadow1 = ContrastGuard.buildMeshSilkShadowAnchorRgb(secondaryRaw ?: secondaryColor.toRgb24()).toComposeColor()
    val bridgeTone = ContrastGuard.oklabLerpColor(dominantColor, shadow0, 0.45f)

    // Slots ordered for high-contrast layered silk shader:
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

/**
 * Preserves the cover's REAL 3x3 spatial sector colors for Mesh Silk without lifting dark/black corners
 * to gray and without shifting any sector's hue.
 */
internal fun computeGridNinePalette(
    isTrackActive: Boolean,
    gridColorsHex: List<String>,
    extendedFallback: List<Color>,
    vibrancyFloat: Float = BackgroundVibrancy.BALANCE.toFloatValue()
): List<Color> {
    if (!isTrackActive) {
        return listOf(
            Color(0xFF070C12), Color(0xFF164A45), Color(0xFF1E325E),
            Color(0xFF103849), Color(0xFF1A6B62), Color(0xFF2B529E),
            Color(0xFF060A10), Color(0xFF142740), Color(0xFF0A0E1B)
        )
    }
    val scalars = ContrastGuard.computeVibrancyScalars(vibrancyFloat.coerceIn(0f, 1f))
    if (gridColorsHex.size >= 9) {
        return gridColorsHex.take(9).map { hex ->
            val raw = ContrastGuard.parseHexRgb(hex, 0x101014)
            val r = ((raw shr 16) and 0xFF) / 255f
            val g = ((raw shr 8) and 0xFF) / 255f
            val b = (raw and 0xFF) / 255f
            val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
            val hsl = ContrastGuard.rgbToHsl(raw)
            val delta = max(((raw shr 16) and 0xFF), max(((raw shr 8) and 0xFF), (raw and 0xFF))) -
                min(((raw shr 16) and 0xFF), min(((raw shr 8) and 0xFF), (raw and 0xFF)))
            val isNeutral = hsl.s < 0.08f || delta < 18
            when {
                // Keep genuine dark/black sectors deeply dark instead of washing into flat gray
                luma < 0.075f || hsl.l < 0.14f -> {
                    if (isNeutral) {
                        ContrastGuard.hslToRgb(0f, 0f, hsl.l.coerceIn(0.025f, 0.065f)).toComposeColor()
                    } else {
                        ContrastGuard.hslToRgb(
                            h = hsl.h,
                            s = (hsl.s * scalars.satBoost).coerceIn(0.24f, 0.68f),
                            l = hsl.l.coerceIn(0.045f, 0.12f)
                        ).toComposeColor()
                    }
                }
                isNeutral -> {
                    ContrastGuard.hslToRgb(0f, 0f, hsl.l.coerceIn(0.10f, 0.74f)).toComposeColor()
                }
                else -> {
                    ContrastGuard.hslToRgb(
                        h = hsl.h,
                        s = (hsl.s * scalars.satBoost).coerceIn(0.36f, 0.92f),
                        l = (hsl.l * scalars.lightBoost).coerceIn(0.20f, 0.62f)
                    ).toComposeColor()
                }
            }
        }
    }
    return List(9) { i -> extendedFallback[i % extendedFallback.size] }
}

/**
 * Extracts 5 primary shader colors (+ bridge slot) for the layered Apple Music AGSL fluid shader:
 *  [0] uBaseDark: genuine deep shadow anchor (luma 0.015..0.06 when dark pixels >= 12%, #050508 on B&W)
 *  [1] uColor1: rich balanced dominant wave (#6C7382 on B&W)
 *  [2] uColor2: contrasting accent / OKLCH ±28° harmonic wave (#B8C0CC on B&W)
 *  [3] uShadow: secondary deep shadow / halftone layer (#14161D on B&W)
 *  [4] uHighlight: luminous highlight ridge wave (soft pearl on B&W, OKLCH shifted highlight on mono-hue)
 *  [5] companion mid-dark bridge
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
            Color(0xFF050508), // uBaseDark: deep obsidian
            Color(0xFF145E52), // uColor1: emerald current
            Color(0xFF25488E), // uColor2: cobalt current
            Color(0xFF0E1420), // uShadow: secondary midnight shadow
            Color(0xFF5644B8), // uHighlight: luminous indigo crest
            Color(0xFF0B1F2E)  // companion dark bridge
        )
    }

    val v = vibrancyFloat.coerceIn(0f, 1f)
    val primaryRaw = ContrastGuard.parseHexRgb(accentColorHex, 0x18181B)

    val gridRaws = gridColorsHex.map { ContrastGuard.parseHexRgb(it, primaryRaw) }
    val extRaws = extendedColorsHex.map { ContrastGuard.parseHexRgb(it, primaryRaw) }
    val accRaws = accentColorsHex.map { ContrastGuard.parseHexRgb(it, primaryRaw) }
    val rawSamples = gridRaws + extRaws + accRaws + listOf(primaryRaw)
    val allRaws = rawSamples.distinct()

    val isMono = allRaws.all { raw ->
        val hsl = ContrastGuard.rgbToHsl(raw)
        val r = (raw shr 16) and 0xFF
        val g = (raw shr 8) and 0xFF
        val b = raw and 0xFF
        val delta = max(r, max(g, b)) - min(r, min(g, b))
        hsl.s < 0.10f || delta < 22
    }

    if (isMono) {
        val pearlHighlightL = (0.76f + (v - 0.5f) * 0.12f).coerceIn(0.70f, 0.86f)
        val pearlHighlight = ContrastGuard.oklchToRgb(pearlHighlightL, 0.018f, 250f).toComposeColor()
        return listOf(
            Color(0xFF050508), // uBaseDark: deep obsidian (luma ~0.02)
            Color(0xFF6C7382), // uColor1: cool slate wave
            Color(0xFFB8C0CC), // uColor2: silver pearl wave
            Color(0xFF14161D), // uShadow: graphite shadow wave (luma ~0.086)
            pearlHighlight,    // uHighlight: luminous soft pearl
            Color(0xFF2A303D)  // slate bridge
        )
    }

    fun hueDiffDeg(a: Float, b: Float): Float {
        val d = abs(a - b)
        return min(d, 360f - d)
    }

    fun srgbLuma(raw: Int): Float {
        val r = ((raw shr 16) and 0xFF) / 255f
        val g = ((raw shr 8) and 0xFF) / 255f
        val b = (raw and 0xFF) / 255f
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    // Separate chromatic color masses from genuine dark/shadow pockets and pale cream paper
    val chromaticPool = allRaws.filter { raw ->
        val hsl = ContrastGuard.rgbToHsl(raw)
        val isWarmCream = hsl.h in 20f..55f && hsl.s < 0.34f && hsl.l > 0.65f
        hsl.s >= 0.14f && hsl.l >= 0.08f && !isWarmCream
    }

    // Cover has only B&W / neutral + pale cream paper (no saturated color) -> clean obsidian & silver pearl
    if (chromaticPool.isEmpty()) {
        val pearlHighlight = ContrastGuard.oklchToRgb(
            (0.76f + (v - 0.5f) * 0.12f).coerceIn(0.70f, 0.86f),
            0.018f,
            250f
        ).toComposeColor()
        return listOf(
            Color(0xFF050508),
            Color(0xFF6C7382),
            Color(0xFFB8C0CC),
            Color(0xFF14161D),
            pearlHighlight,
            Color(0xFF2A303D)
        )
    }

    val darkSampleCount = rawSamples.count { raw ->
        srgbLuma(raw) < 0.09f || ContrastGuard.rgbToHsl(raw).l < 0.22f
    }
    val darkShare = darkSampleCount.toFloat() / rawSamples.size.coerceAtLeast(1)
    val hasSubstantialDark = darkShare >= 0.12f

    // Normalize dominant accent in OKLCH so pure #FF0000 becomes rich velvety scarlet (no raw clipping)
    val dominantRaw = chromaticPool.first()
    val dominantHsl = ContrastGuard.rgbToHsl(dominantRaw)
    val dominantLch = ContrastGuard.rgbToOklch(dominantRaw)
    val uColor1Rgb = ContrastGuard.oklchToRgb(
        l = (dominantLch.l * (0.90f + v * 0.14f)).coerceIn(0.46f, 0.62f),
        c = (max(dominantLch.c, 0.14f) * (0.86f + v * 0.24f)).coerceIn(0.13f, 0.26f),
        h = dominantLch.h
    )
    val uColor1 = uColor1Rgb.toComposeColor()

    // Contrasting spatial/hue accent (>= 22° away); on single-hue covers use OKLCH +-28° hue + lightness shift
    val secondaryRaw = chromaticPool.drop(1)
        .maxByOrNull { cand ->
            val cHsl = ContrastGuard.rgbToHsl(cand)
            val hueDist = hueDiffDeg(dominantHsl.h, cHsl.h)
            val lightDist = abs(dominantHsl.l - cHsl.l)
            (if (hueDist >= 22f) hueDist * 1.4f else lightDist * 130f) + cHsl.s * 35f
        }?.takeIf { cand ->
            val cHsl = ContrastGuard.rgbToHsl(cand)
            hueDiffDeg(dominantHsl.h, cHsl.h) >= 22f || abs(dominantHsl.l - cHsl.l) >= 0.18f
        }

    val uColor2Rgb = if (secondaryRaw != null) {
        val secLch = ContrastGuard.rgbToOklch(secondaryRaw)
        ContrastGuard.oklchToRgb(
            l = (secLch.l * (0.92f + v * 0.16f)).coerceIn(0.44f, 0.66f),
            c = (max(secLch.c, 0.13f) * (0.86f + v * 0.24f)).coerceIn(0.12f, 0.26f),
            h = secLch.h
        )
    } else {
        // Single-hue cover (e.g. Black+Red): keep exact real hue and vary only lightness/depth
        ContrastGuard.oklchToRgb(
            l = (dominantLch.l * 0.72f).coerceIn(0.28f, 0.40f),
            c = (max(dominantLch.c, 0.14f) * (0.88f + v * 0.20f)).coerceIn(0.12f, 0.24f),
            h = dominantLch.h
        )
    }
    val uColor2 = uColor2Rgb.toComposeColor()

    // Highlight crest: third distinct chromatic peak OR brighter luminous shade of the real dominant hue (zero hue shift)
    val highlightRaw = chromaticPool.drop(1).maxByOrNull { cand ->
        if (cand == secondaryRaw) -1f
        else {
            val cHsl = ContrastGuard.rgbToHsl(cand)
            val dDom = hueDiffDeg(dominantHsl.h, cHsl.h)
            val dSec = secondaryRaw?.let { hueDiffDeg(ContrastGuard.rgbToHsl(it).h, cHsl.h) } ?: dDom
            min(dDom, dSec) * 1.2f + cHsl.l * 50f + cHsl.s * 40f
        }
    }?.takeIf { cand ->
        cand != secondaryRaw && hueDiffDeg(dominantHsl.h, ContrastGuard.rgbToHsl(cand).h) >= 20f
    }

    val uHighlight = if (highlightRaw != null) {
        val hlLch = ContrastGuard.rgbToOklch(highlightRaw)
        ContrastGuard.oklchToRgb(
            l = (hlLch.l + 0.12f + v * 0.06f).coerceIn(0.62f, 0.78f),
            c = (max(hlLch.c, 0.12f) * (0.86f + v * 0.20f)).coerceIn(0.11f, 0.25f),
            h = hlLch.h
        ).toComposeColor()
    } else {
        ContrastGuard.oklchToRgb(
            l = (0.64f + v * 0.08f).coerceIn(0.62f, 0.78f),
            c = (max(dominantLch.c, 0.12f) * 0.85f).coerceIn(0.11f, 0.23f),
            h = dominantLch.h
        ).toComposeColor()
    }

    // uBaseDark: stays deep (sRGB luma 0.015..0.06) when cover has >= 12% dark area, tinted strictly in real hue
    val darkBaseL = if (hasSubstantialDark) 0.135f else 0.205f
    val darkBaseC = if (dominantLch.h in 55f..110f) 0.035f else 0.055f
    val uBaseDark = ContrastGuard.oklchToRgb(
        l = darkBaseL,
        c = darkBaseC,
        h = dominantLch.h
    ).toComposeColor()

    // uShadow: secondary dark halftone layer using real secondary/dominant hue without any shift
    val shadowH = if (secondaryRaw != null) ContrastGuard.rgbToOklch(secondaryRaw).h else dominantLch.h
    val shadowL = if (hasSubstantialDark) 0.225f else 0.285f
    val shadowC = if (shadowH in 55f..110f) 0.055f else 0.095f
    val uShadow = ContrastGuard.oklchToRgb(
        l = shadowL,
        c = shadowC,
        h = shadowH
    ).toComposeColor()

    val bridge = ContrastGuard.oklabLerpColor(uBaseDark, uColor1, 0.35f)
    return listOf(uBaseDark, uColor1, uColor2, uShadow, uHighlight, bridge)
}

/**
 * Unified 4-style living background engine over obsidian base #060709:
 *  1) APPLE_MUSIC (Default: real pre-blurred cover texture with 4 multi-scale layers + 2 vortex twist centers at 1/4 scale + 1:1 dither)
 *  2) MESH_SILK (True 3x3 real cover sector C1 cubic Hermite mesh at 1/6 scale + 1:1 micro-dither)
 *  3) TONAL (Smooth 7-stop Oklab gradient + 2 breathing blooms strictly from real cover hues)
 *  4) PURE_BLACK (#060709 pure dark base)
 */
private const val MESH_SILK_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float3 uG0;
uniform float3 uG1;
uniform float3 uG2;
uniform float3 uG3;
uniform float3 uG4;
uniform float3 uG5;
uniform float3 uG6;
uniform float3 uG7;
uniform float3 uG8;

float3 catmull3(float3 p0, float3 p1, float3 p2, float x) {
    float3 m0 = p1 - p0;
    float3 m1 = 0.5 * (p2 - p0);
    float3 m2 = p2 - p1;
    float s = clamp(x, 0.0, 2.0);
    if (s <= 1.0) {
        float t2 = s * s;
        float t3 = t2 * s;
        float h00 = 2.0 * t3 - 3.0 * t2 + 1.0;
        float h10 = t3 - 2.0 * t2 + s;
        float h01 = -2.0 * t3 + 3.0 * t2;
        float h11 = t3 - t2;
        return max(h00 * p0 + h10 * m0 + h01 * p1 + h11 * m1, float3(0.0));
    } else {
        float u = s - 1.0;
        float t2 = u * u;
        float t3 = t2 * u;
        float h00 = 2.0 * t3 - 3.0 * t2 + 1.0;
        float h10 = t3 - 2.0 * t2 + u;
        float h01 = -2.0 * t3 + 3.0 * t2;
        float h11 = t3 - t2;
        return max(h00 * p1 + h10 * m1 + h01 * p2 + h11 * m2, float3(0.0));
    }
}

half4 main(float2 fragCoord) {
    float2 safeRes = max(uResolution, float2(1.0));
    float2 uv = fragCoord / safeRes;
    float t = uTime * 0.68;

    // Gentle lava-lamp interior silk displacement keeping real corner anchors rooted
    float envelope = 0.36 + 0.64 * sin(uv.x * 3.1415926) * sin(uv.y * 3.1415926);
    float2 flow = float2(
        sin(uv.y * 4.2 + t * 0.60) * 0.14 + cos(uv.x * 3.4 - t * 0.44) * 0.10,
        cos(uv.x * 4.0 + t * 0.52) * 0.14 + sin(uv.y * 3.6 + t * 0.39) * 0.10
    ) * envelope;
    float2 q = clamp(uv + flow, float2(0.0), float2(1.0)) * 2.0;

    // Evaluate C1 cubic mesh in quasi-linear squared space to eliminate muddy gray transition seams
    float3 r0 = catmull3(uG0 * uG0, uG1 * uG1, uG2 * uG2, q.x);
    float3 r1 = catmull3(uG3 * uG3, uG4 * uG4, uG5 * uG5, q.x);
    float3 r2 = catmull3(uG6 * uG6, uG7 * uG7, uG8 * uG8, q.x);
    float3 lin = catmull3(r0, r1, r2, q.y);
    float3 mesh = sqrt(clamp(lin, float3(0.0), float3(1.0)));

    // Single-pass 3-instruction IGN micro-dither (eliminates 8-bit OLED banding without extra full-screen pass)
    float ign = fract(52.9829189 * fract(dot(fragCoord, float2(0.06711056, 0.00583715))));
    mesh = clamp(mesh + (ign - 0.5) * (0.50 / 255.0), float3(0.0), float3(1.0));

    return half4(half3(mesh), half(1.0));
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
        BackgroundStyle.BLUR -> {
            BlurredCoverBackdrop(
                palette = palette,
                modifier = modifier,
                textZoneMode = BackdropTextZoneMode.DASHBOARD_EDGES
            )
        }
    }
}

@Composable
private fun HypnoticMeshSilkBackdrop(
    palette: LivingPaletteState,
    modifier: Modifier = Modifier
) {
    val grid = palette.gridColorStates
    val tState = palette.bgTimeSecondsState

    var shaderFailed by remember { mutableStateOf(false) }
    val runtimeShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(MESH_SILK_AGSL) }.getOrNull()
        } else {
            null
        }
    }
    val shaderPaint = remember(runtimeShader) {
        runtimeShader?.let { rs ->
            Paint().apply {
                filterQuality = FilterQuality.High
                asFrameworkPaint().apply {
                    isFilterBitmap = true
                    isAntiAlias = true
                    isDither = true
                    shader = rs
                }
            }
        }
    }

    // Single-pass 1/6-resolution real GPU Offscreen surface upscaled with hardware bilinear filtering (zero vignette, zero 1:1 noise pass)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
    ) {
        val lowW = (maxWidth / 6f).coerceAtLeast(48.dp)
        val lowH = (maxHeight / 6f).coerceAtLeast(80.dp)
        val fillScaleX = (maxWidth / lowW).coerceAtLeast(1f) * 1.015f
        val fillScaleY = (maxHeight / lowH).coerceAtLeast(1f) * 1.015f

        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .requiredSize(width = lowW, height = lowH)
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                    scaleX = fillScaleX
                    scaleY = fillScaleY
                    transformOrigin = TransformOrigin(0f, 0f)
                }
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@drawBehind

                    val g0 = grid[0].value
                    val g1 = grid[1].value
                    val g2 = grid[2].value
                    val g3 = grid[3].value
                    val g4 = grid[4].value
                    val g5 = grid[5].value
                    val g6 = grid[6].value
                    val g7 = grid[7].value
                    val g8 = grid[8].value
                    val t = tState.value

                    val shader = if (!shaderFailed) runtimeShader else null
                    val paint = if (!shaderFailed) shaderPaint else null
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null && paint != null) {
                        val drawn = try {
                            shader.setFloatUniform("uResolution", w, h)
                            shader.setFloatUniform("uTime", t)
                            shader.setFloatUniform("uG0", g0.red, g0.green, g0.blue)
                            shader.setFloatUniform("uG1", g1.red, g1.green, g1.blue)
                            shader.setFloatUniform("uG2", g2.red, g2.green, g2.blue)
                            shader.setFloatUniform("uG3", g3.red, g3.green, g3.blue)
                            shader.setFloatUniform("uG4", g4.red, g4.green, g4.blue)
                            shader.setFloatUniform("uG5", g5.red, g5.green, g5.blue)
                            shader.setFloatUniform("uG6", g6.red, g6.green, g6.blue)
                            shader.setFloatUniform("uG7", g7.red, g7.green, g7.blue)
                            shader.setFloatUniform("uG8", g8.red, g8.green, g8.blue)
                            drawIntoCanvas { canvas ->
                                canvas.drawRect(0f, 0f, w, h, paint)
                            }
                            true
                        } catch (_: Throwable) {
                            shaderFailed = true
                            false
                        }
                        if (drawn) return@drawBehind
                    }

                    // API < 33 fallback inside the same 1/6 offscreen layer (36x fewer fragments)
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to ContrastGuard.oklabLerpColor(g0, g2, 0.5f),
                            0.5f to g4,
                            1.0f to ContrastGuard.oklabLerpColor(g6, g8, 0.5f)
                        )
                    )
                    val nodeX = floatArrayOf(0.14f, 0.50f, 0.86f)
                    val nodeY = floatArrayOf(0.16f, 0.50f, 0.84f)
                    val radius = max(w, h) * 0.54f
                    for (row in 0 until 3) {
                        for (col in 0 until 3) {
                            val idx = row * 3 + col
                            val phase = idx * 0.85f
                            val dx = 0.08f * sin(t * 0.42f + phase)
                            val dy = 0.07f * cos(t * 0.36f + phase * 1.1f)
                            drawSoftCloud(
                                center = Offset(w * (nodeX[col] + dx), h * (nodeY[row] + dy)),
                                radius = radius,
                                color = grid[idx].value,
                                alpha = 0.78f,
                                scaleX = 1.15f,
                                scaleY = 1.05f
                            )
                        }
                    }
                }
        )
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

internal data class AppleLiquidTwistCenter(
    val cx: Float,
    val cy: Float,
    val radius: Float,
    val angleRad: Float
)

internal data class AppleLiquidTwistMotionFrame(
    val layers: List<AppleLiquidLayerSampleTransform>,
    val orbiter2Offset: Offset,
    val orbiter3Offset: Offset,
    val twist0: AppleLiquidTwistCenter,
    val twist1: AppleLiquidTwistCenter
)

/**
 * Computes 4 multi-scale artwork projections + 2 elliptical orbital positions + 2 drifting vortex twist centers:
 *  - Layer 0 (~1.25x large base projection -> UV step 0.80): slow negative sway & subtle drift
 *  - Layer 1 (~0.85x medium projection -> UV step 1.18): opposing positive sway & drift (NO clockwise wheel)
 *  - Layer 2 (~0.55x smaller projection -> UV step 1.68): glides smoothly along an elliptical orbit
 *  - Layer 3 (~0.40x accent projection -> UV step 2.08): glides along a counter-phase elliptical orbit
 *  - 2 twist centers smoothly bend straight cover edges into liquid waves
 */
internal fun computeAppleLiquidTwistMotion(t: Float): AppleLiquidTwistMotionFrame {
    val angles = floatArrayOf(
        -0.28f + 0.26f * sin(t * 0.17f + 0.3f),
        0.34f - 0.28f * sin(t * 0.19f + 1.4f),
        0.52f * sin(t * 0.23f + 2.2f),
        -0.48f * cos(t * 0.21f + 0.9f)
    )
    // UV scale steps = reciprocal of on-screen projection size so 1.25x cover zoom steps cleanly without tiling grid seams
    val uvScales = floatArrayOf(0.80f, 1.18f, 1.68f, 2.08f)
    val centersX = floatArrayOf(
        0.50f + 0.16f * sin(t * 0.15f + 0.4f),
        0.50f - 0.18f * cos(t * 0.18f + 1.2f),
        0.50f + 0.24f * cos(t * 0.24f + 0.7f),
        0.50f - 0.22f * sin(t * 0.21f + 2.5f)
    )
    val centersY = floatArrayOf(
        0.50f + 0.15f * cos(t * 0.13f + 0.8f),
        0.50f + 0.17f * sin(t * 0.16f + 1.9f),
        0.50f + 0.24f * sin(t * 0.24f + 0.7f),
        0.50f - 0.23f * cos(t * 0.21f + 2.5f)
    )
    val layers = List(4) { i ->
        AppleLiquidLayerSampleTransform(
            cx = centersX[i],
            cy = centersY[i],
            cosScale = cos(angles[i]) * uvScales[i],
            sinScale = sin(angles[i]) * uvScales[i]
        )
    }

    // Elliptical screen-space orbits for the two smaller orbital projections
    val orb2X = 0.26f * cos(t * 0.24f + 0.5f)
    val orb2Y = 0.36f * sin(t * 0.24f + 0.5f)
    val orb3X = -0.24f * cos(t * 0.29f + 2.1f)
    val orb3Y = 0.34f * sin(t * 0.29f + 2.1f)

    // 2 slowly drifting vortex twist centers dissolving any square cover contours into liquid waves
    val twist0 = AppleLiquidTwistCenter(
        cx = 0.22f * sin(t * 0.19f + 0.6f),
        cy = -0.24f + 0.22f * cos(t * 0.16f + 1.1f),
        radius = 0.92f,
        angleRad = 1.65f * sin(t * 0.22f + 0.4f)
    )
    val twist1 = AppleLiquidTwistCenter(
        cx = -0.20f * cos(t * 0.17f + 1.8f),
        cy = 0.26f + 0.20f * sin(t * 0.21f + 0.9f),
        radius = 0.86f,
        angleRad = -1.55f * cos(t * 0.20f + 1.3f)
    )

    return AppleLiquidTwistMotionFrame(
        layers = layers,
        orbiter2Offset = Offset(orb2X, orb2Y),
        orbiter3Offset = Offset(orb3X, orb3Y),
        twist0 = twist0,
        twist1 = twist1
    )
}

/**
 * Real Apple Music 4-Layer + Dual-Center Gaussian Vortex Twist AGSL shader (API 33+, 1/5 GPU Offscreen layer):
 *  - Samples the ultra-soft 64x64 pre-blurred cover color map via BitmapShader(TileMode.MIRROR, FILTER_MODE_LINEAR)
 *  - 100% float arithmetic, zero branches, zero pow/sqrt, inline top/bottom edge scrim + IGN micro-dither in ONE pass
 */
private const val APPLE_MUSIC_LIQUID_AGSL = """
uniform shader uTex;
uniform float2 uResolution;
uniform float2 uTexSize;
uniform float uTime;
uniform float4 uLayer0;
uniform float4 uLayer1;
uniform float4 uLayer2;
uniform float4 uLayer3;
uniform float2 uOrb2;
uniform float2 uOrb3;
uniform float4 uTwist0;
uniform float4 uTwist1;
uniform float uLumaCompress;
uniform float uEdgeScrim;

float2 applyTwist(float2 p, float4 tw) {
    float2 d = p - tw.xy;
    float radiusSq = max(tw.z * tw.z, 0.001);
    float falloff = exp(-dot(d, d) / radiusSq);
    float ang = falloff * tw.w;
    float c = cos(ang);
    float s = sin(ang);
    return tw.xy + float2(d.x * c - d.y * s, d.x * s + d.y * c);
}

float3 sampleLayer(float2 pw, float4 tr, float2 safeTex) {
    float2 rot = float2(pw.x * tr.z - pw.y * tr.w, pw.x * tr.w + pw.y * tr.z);
    float2 uvTex = rot + tr.xy;
    float3 rgb = float3(uTex.eval(uvTex * safeTex).rgb);
    return clamp(rgb, float3(0.0), float3(1.0));
}

half4 main(float2 fragCoord) {
    float2 safeRes = max(uResolution, float2(1.0));
    float2 safeTex = max(uTexSize, float2(1.0));
    float2 uv = fragCoord / safeRes;
    float aspect = safeRes.x / max(safeRes.y, 1.0);
    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);

    // Dual-center Gaussian vortex twist + gentle organic liquid drift (all float precision)
    float2 pw = applyTwist(applyTwist(p, uTwist0), uTwist1);
    pw += float2(
        sin(pw.y * 2.4 + uTime * 0.34) * 0.045,
        cos(pw.x * 2.2 - uTime * 0.29) * 0.045
    );

    float3 s0 = sampleLayer(pw, uLayer0, safeTex);
    float3 s1 = sampleLayer(pw, uLayer1, safeTex);
    float3 s2 = sampleLayer(pw, uLayer2, safeTex);
    float3 s3 = sampleLayer(pw, uLayer3, safeTex);

    // Smooth wave blend preserving genuine blacks and vivid cover color masses
    float waveMask = smoothstep(0.14, 0.86, 0.5 + 0.5 * sin(pw.x * 2.0 - pw.y * 1.7 + uTime * 0.30));
    float3 col = mix(s0, s1, waveMask * 0.64);

    // Infinitely smooth Gaussian orbital spots (zero sqrt, zero hard circle boundary)
    float2 d2 = p - uOrb2;
    float2 d3 = p - uOrb3;
    float env2 = clamp(exp(-dot(d2, d2) / 0.26) * 0.68, 0.0, 1.0);
    float env3 = clamp(exp(-dot(d3, d3) / 0.20) * 0.58, 0.0, 1.0);
    col = mix(col, s2, env2);
    col = mix(col, s3, env3);

    // Infinitely smooth branch-free brightness protection
    float luma = max(dot(col, float3(0.2126, 0.7152, 0.0722)), 0.0);
    col = col / (1.0 + luma * max(uLumaCompress, 0.0));

    // Inline top/bottom 22% edge legibility anchor (avoids separate full-screen scrim Box pass)
    float topFade = clamp(1.0 - uv.y / 0.22, 0.0, 1.0);
    float botFade = clamp((uv.y - 0.78) / 0.22, 0.0, 1.0);
    float edgeMix = clamp(
        topFade * clamp(uEdgeScrim * 1.15, 0.03, 0.24) +
        botFade * clamp(uEdgeScrim * 1.25, 0.04, 0.28),
        0.0, 0.35
    );
    col = mix(col, float3(0.0196, 0.0196, 0.0314), edgeMix);

    // Inline 3-instruction IGN micro-dither (eliminates 8-bit banding with zero extra Canvas pass)
    float ign = fract(52.9829189 * fract(dot(fragCoord, float2(0.06711056, 0.00583715))));
    col = clamp(col + (ign - 0.5) * (0.60 / 255.0), float3(0.0), float3(1.0));

    return half4(half3(col), half(1.0));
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
    val colorMap = palette.appleLiquidColorMap?.takeIf { !it.isRecycled }
    val colorMapImage = palette.appleLiquidColorImage
    val tState = palette.bgTimeSecondsState

    var shaderFailed by remember { mutableStateOf(false) }
    val runtimeShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(APPLE_MUSIC_LIQUID_AGSL) }.getOrNull()
        } else {
            null
        }
    }
    val shaderPaint = remember(runtimeShader) {
        runtimeShader?.let { rs ->
            Paint().apply {
                filterQuality = FilterQuality.High
                asFrameworkPaint().apply {
                    isFilterBitmap = true
                    isAntiAlias = true
                    isDither = true
                    shader = rs
                }
            }
        }
    }
    val bitmapShader = remember(colorMap) {
        colorMap?.let {
            runCatching {
                BitmapShader(it, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR).apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        filterMode = BitmapShader.FILTER_MODE_LINEAR
                    }
                }
            }.getOrNull()
        }
    }

    val edgeScrimAlpha = remember(
        palette.vibrancyFloat,
        topScrimAlphaOverride,
        preferLightBackdrop
    ) {
        if (preferLightBackdrop) {
            0.04f
        } else {
            val base = topScrimAlphaOverride ?: (0.08f * ContrastGuard.computeVibrancyScalars(palette.vibrancyFloat).scrimMultiplier)
            base.coerceIn(0.03f, 0.22f)
        }
    }
    val vibrancyFloat = palette.vibrancyFloat

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
    ) {
        val lowW = (maxWidth / 5f).coerceAtLeast(48.dp)
        val lowH = (maxHeight / 5f).coerceAtLeast(80.dp)
        val fillScaleX = (maxWidth / lowW).coerceAtLeast(1f) * 1.015f
        val fillScaleY = (maxHeight / lowH).coerceAtLeast(1f) * 1.015f

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !shaderFailed &&
            runtimeShader != null &&
            shaderPaint != null &&
            colorMap != null &&
            bitmapShader != null
        ) {
            // Single-pass 1/5-scale real GPU Offscreen AGSL shader (zero extra background/dither/scrim passes)
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .requiredSize(width = lowW, height = lowH)
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                        scaleX = fillScaleX
                        scaleY = fillScaleY
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
                    .drawBehind {
                        val w = size.width
                        val h = size.height
                        if (w <= 0f || h <= 0f || colorMap.isRecycled) return@drawBehind

                        val t = tState.value
                        val motion = computeAppleLiquidTwistMotion(t)
                        val v = vibrancyFloat.coerceIn(0f, 1f)
                        val lumaCompress = if (preferLightBackdrop) 0.14f else (0.42f - v * 0.14f).coerceIn(0.24f, 0.45f)

                        val drawn = try {
                            runtimeShader.setInputShader("uTex", bitmapShader)
                            runtimeShader.setFloatUniform("uResolution", w, h)
                            runtimeShader.setFloatUniform("uTexSize", colorMap.width.toFloat(), colorMap.height.toFloat())
                            runtimeShader.setFloatUniform("uTime", t)
                            val l0 = motion.layers[0]
                            val l1 = motion.layers[1]
                            val l2 = motion.layers[2]
                            val l3 = motion.layers[3]
                            runtimeShader.setFloatUniform("uLayer0", l0.cx, l0.cy, l0.cosScale, l0.sinScale)
                            runtimeShader.setFloatUniform("uLayer1", l1.cx, l1.cy, l1.cosScale, l1.sinScale)
                            runtimeShader.setFloatUniform("uLayer2", l2.cx, l2.cy, l2.cosScale, l2.sinScale)
                            runtimeShader.setFloatUniform("uLayer3", l3.cx, l3.cy, l3.cosScale, l3.sinScale)
                            runtimeShader.setFloatUniform("uOrb2", motion.orbiter2Offset.x, motion.orbiter2Offset.y)
                            runtimeShader.setFloatUniform("uOrb3", motion.orbiter3Offset.x, motion.orbiter3Offset.y)
                            runtimeShader.setFloatUniform(
                                "uTwist0",
                                motion.twist0.cx, motion.twist0.cy, motion.twist0.radius, motion.twist0.angleRad
                            )
                            runtimeShader.setFloatUniform(
                                "uTwist1",
                                motion.twist1.cx, motion.twist1.cy, motion.twist1.radius, motion.twist1.angleRad
                            )
                            runtimeShader.setFloatUniform("uLumaCompress", lumaCompress)
                            runtimeShader.setFloatUniform("uEdgeScrim", edgeScrimAlpha)
                            drawIntoCanvas { canvas ->
                                canvas.drawRect(0f, 0f, w, h, shaderPaint)
                            }
                            true
                        } catch (_: Throwable) {
                            shaderFailed = true
                            false
                        }
                        if (!drawn) {
                            drawRect(liquid[0].value)
                        }
                    }
            )
        } else if (colorMapImage != null) {
            // API < 33 fallback: 3 GPU-composited ultra-soft color map Images (identical architecture to BLUR)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF050508))
            )
            val baseSize = maxDp(maxWidth, maxHeight) * 1.15f
            Image(
                bitmap = colorMapImage,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                modifier = Modifier
                    .align(Alignment.Center)
                    .requiredSize(baseSize)
                    .graphicsLayer {
                        val t = tState.value
                        scaleX = 1.25f + 0.05f * sin(t * 0.22f)
                        scaleY = 1.25f + 0.05f * sin(t * 0.22f)
                        translationX = size.width * 0.08f * sin(t * 0.18f)
                        translationY = size.height * 0.07f * cos(t * 0.15f)
                        rotationZ = -10f + 12f * sin(t * 0.17f)
                    }
            )
            Image(
                bitmap = colorMapImage,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                modifier = Modifier
                    .align(Alignment.Center)
                    .requiredSize(baseSize)
                    .graphicsLayer {
                        val t = tState.value
                        alpha = 0.56f
                        scaleX = -0.92f
                        scaleY = 0.92f
                        translationX = -size.width * 0.14f * cos(t * 0.21f + 1.1f)
                        translationY = size.height * 0.12f * sin(t * 0.19f + 0.6f)
                        rotationZ = 14f - 14f * sin(t * 0.19f + 1.2f)
                    }
            )
            Image(
                bitmap = colorMapImage,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                modifier = Modifier
                    .align(Alignment.Center)
                    .requiredSize(baseSize * 0.72f)
                    .graphicsLayer {
                        val t = tState.value
                        alpha = 0.42f
                        scaleX = 0.85f
                        scaleY = 0.85f
                        translationX = size.width * 0.26f * cos(t * 0.24f + 0.5f)
                        translationY = size.height * 0.28f * sin(t * 0.24f + 0.5f)
                        rotationZ = 22f * sin(t * 0.23f)
                    }
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color(0xFF050508).copy(alpha = (edgeScrimAlpha * 1.15f).coerceIn(0.03f, 0.24f)),
                            0.22f to Color.Transparent,
                            0.78f to Color.Transparent,
                            1.0f to Color(0xFF050508).copy(alpha = (edgeScrimAlpha * 1.25f).coerceIn(0.04f, 0.28f))
                        )
                    )
            )
        } else {
            // Idle / no decoded bitmap fallback: 1/5-scale Offscreen buffer (25x fewer fragment fills)
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .requiredSize(width = lowW, height = lowH)
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                        scaleX = fillScaleX
                        scaleY = fillScaleY
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
                    .drawBehind {
                        val w = size.width
                        val h = size.height
                        if (w <= 0f || h <= 0f) return@drawBehind
                        val motion = computeAppleLiquidMotionFrame(tState.value)
                        drawRect(liquid[0].value)
                        val baseRadius = max(w, h) * 0.46f
                        fun px(nx: Float) = w * (0.5f + nx * 0.36f)
                        fun py(ny: Float) = h * (0.5f + ny * 0.36f)
                        drawSoftCloud(Offset(px(motion.x3), py(motion.y3)), baseRadius * 1.12f, liquid[3].value, 0.78f, 1.18f, 0.86f)
                        drawSoftCloud(Offset(px(motion.x1), py(motion.y1)), baseRadius * 0.96f, liquid[1].value, 0.86f, 1.22f, 0.86f)
                        drawSoftCloud(Offset(px(motion.x2), py(motion.y2)), baseRadius * 0.90f, liquid[2].value, 0.82f, 0.88f, 1.18f)
                        drawSoftCloud(Offset(px(motion.x4), py(motion.y4)), baseRadius * 0.70f, liquid[4].value, 0.56f, 0.86f, 1.14f)
                    }
            )
        }
    }
}

internal data class BlurMotionFrame(
    val scale1: Float,
    val angle1Deg: Float,
    val driftX1Ratio: Float,
    val driftY1Ratio: Float,
    val scale2: Float,
    val angle2Deg: Float,
    val driftX2Ratio: Float,
    val driftY2Ratio: Float
)

/**
 * Computes organic non-spinning motion for BlurredCoverBackdrop (Mode "Размытие"):
 *  - Scale breathing in [1.12x .. 1.26x] on Layer 1 and counter-phase [1.36x .. 1.52x] on Layer 2
 *  - Gentle pendulum tilt strictly within [-7° .. +7°] (NO 360° clockwise wheel rotation)
 *  - Subtle opposing parallax drift
 */
internal fun computeBlurMotionFrame(t: Float): BlurMotionFrame {
    return BlurMotionFrame(
        scale1 = 1.19f + 0.07f * sin(t * 0.28f),
        angle1Deg = 7f * sin(t * 0.21f + 0.4f),
        driftX1Ratio = 0.075f * sin(t * 0.31f),
        driftY1Ratio = 0.065f * cos(t * 0.25f),
        scale2 = 1.44f - 0.08f * sin(t * 0.28f + 1.1f),
        angle2Deg = -6.5f * cos(t * 0.18f + 0.9f),
        driftX2Ratio = -0.105f * cos(t * 0.27f + 1.1f),
        driftY2Ratio = 0.105f * sin(t * 0.23f + 0.7f)
    )
}

internal enum class BackdropTextZoneMode {
    DASHBOARD_EDGES,
    PLAYER_COVER_TEXT_ZONES,
    PLAYER_LYRICS_FULL
}

/**
 * Computes localized vertical scrim stops so BlurredCoverBackdrop darkens ONLY zones where text
 * sits directly on the background (top/bottom edges on dashboard, header + bottom controls on player
 * cover screen, or lyrics body when white lyrics are displayed over a bright cover).
 */
internal fun computeBlurBackdropScrimStops(
    textZoneMode: BackdropTextZoneMode,
    scrimAlpha: Float,
    preferLightBackdrop: Boolean
): Array<Pair<Float, Color>> {
    val scrimColor = Color(0xFF060709)
    return when (textZoneMode) {
        BackdropTextZoneMode.DASHBOARD_EDGES -> {
            val topAlpha = (0.08f + scrimAlpha * 0.22f).coerceIn(0.06f, 0.26f)
            val bottomAlpha = (0.10f + scrimAlpha * 0.24f).coerceIn(0.08f, 0.28f)
            arrayOf(
                0.00f to scrimColor.copy(alpha = topAlpha),
                0.18f to Color.Transparent,
                0.80f to Color.Transparent,
                1.00f to scrimColor.copy(alpha = bottomAlpha)
            )
        }
        BackdropTextZoneMode.PLAYER_COVER_TEXT_ZONES -> {
            arrayOf(
                0.00f to Color.Transparent,
                1.00f to Color.Transparent
            )
        }
        BackdropTextZoneMode.PLAYER_LYRICS_FULL -> {
            if (preferLightBackdrop) {
                arrayOf(
                    0.00f to scrimColor.copy(alpha = 0.14f),
                    0.16f to Color.Transparent,
                    0.82f to Color.Transparent,
                    1.00f to scrimColor.copy(alpha = 0.20f)
                )
            } else {
                arrayOf(
                    0.00f to scrimColor.copy(alpha = (scrimAlpha * 0.88f).coerceIn(0.14f, 0.62f)),
                    0.15f to scrimColor.copy(alpha = (scrimAlpha * 0.66f).coerceIn(0.08f, 0.50f)),
                    0.50f to scrimColor.copy(alpha = (scrimAlpha * 0.64f).coerceIn(0.08f, 0.48f)),
                    0.84f to scrimColor.copy(alpha = (scrimAlpha * 0.72f).coerceIn(0.10f, 0.54f)),
                    1.00f to scrimColor.copy(alpha = (scrimAlpha * 0.94f).coerceIn(0.16f, 0.66f))
                )
            }
        }
    }
}

/**
 * Dual-layer blurred artwork backdrop used for BackgroundStyle.BLUR and PlayerBackgroundMode.BLUR ("Размытие").
 */
@Composable
internal fun BlurredCoverBackdrop(
    palette: LivingPaletteState,
    modifier: Modifier = Modifier,
    topScrimAlphaOverride: Float? = null,
    preferLightBackdrop: Boolean = false,
    textZoneMode: BackdropTextZoneMode = BackdropTextZoneMode.DASHBOARD_EDGES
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

            // Layer 1: Scale breathing 1.12x..1.26x + gentle pendulum tilt -7°..+7° + subtle parallax drift
            Image(
                bitmap = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .align(Alignment.Center)
                    .requiredSize(paddedLayerSize)
                    .graphicsLayer {
                        val motion = computeBlurMotionFrame(tState.value)
                        val orbitX = (size.width * innerToTotalRatio) * motion.driftX1Ratio
                        val orbitY = (size.height * innerToTotalRatio) * motion.driftY1Ratio
                        scaleX = motion.scale1
                        scaleY = motion.scale1
                        translationX = orbitX
                        translationY = orbitY
                        rotationZ = motion.angle1Deg
                    }
            )

            // Layer 2: Mirrored cover in counter-phase breathing & opposing pendulum sway (no 360° wheel)
            Image(
                bitmap = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .align(Alignment.Center)
                    .requiredSize(paddedLayerSize)
                    .graphicsLayer {
                        val motion = computeBlurMotionFrame(tState.value)
                        val orbitX = (size.width * innerToTotalRatio) * motion.driftX2Ratio
                        val orbitY = (size.height * innerToTotalRatio) * motion.driftY2Ratio
                        alpha = 0.34f
                        scaleX = -motion.scale2
                        scaleY = motion.scale2
                        translationX = orbitX
                        translationY = orbitY
                        rotationZ = motion.angle2Deg
                    }
            )

            if (textZoneMode != BackdropTextZoneMode.PLAYER_COVER_TEXT_ZONES) {
                // Text-zone-only protective scrim (skipped completely on player cover screen)
                val scrimColorStops = remember(textZoneMode, scrimAlpha, preferLightBackdrop) {
                    computeBlurBackdropScrimStops(
                        textZoneMode = textZoneMode,
                        scrimAlpha = scrimAlpha,
                        preferLightBackdrop = preferLightBackdrop
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(colorStops = scrimColorStops))
                )
            }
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

internal data class TonalFourZoneColors(
    val deepBase: Color,
    val upperTone: Color,
    val centerAccent: Color,
    val lowerSecondary: Color
)

/**
 * Selects 4 distinct REAL colors from spatial cover zones (no invented hue-shifts):
 *  - deepBase: darkest shadow anchor of the cover
 *  - upperTone: richest real color from the top cover row (grid[0..2])
 *  - centerAccent: richest real accent from the center cover row (grid[3..5])
 *  - lowerSecondary: richest real color from the bottom cover row (grid[6..8]) or secondary cover tone
 */
internal fun selectTonalFourZoneColors(
    gridColors: List<Color>,
    extendedColors: List<Color>,
    cloudColors: List<Color>,
    isTrackActive: Boolean
): TonalFourZoneColors {
    if (!isTrackActive) {
        return TonalFourZoneColors(
            deepBase = Color(0xFF060A10),
            upperTone = Color(0xFF144B43),
            centerAccent = Color(0xFF214A88),
            lowerSecondary = Color(0xFF251E4C)
        )
    }

    fun luma(c: Color): Float = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue
    fun pickRichest(zone: List<Color>, fallback: Color): Color {
        if (zone.isEmpty()) return fallback
        val visible = zone.filter { luma(it) >= 0.05f }
        val pool = visible.ifEmpty { zone }
        return pool.maxByOrNull { c ->
            val lch = ContrastGuard.rgbToOklch(c.toRgb24())
            lch.c * 2.2f + luma(c) * 0.35f
        } ?: fallback
    }

    val allCandidates = gridColors + extendedColors
    val darkestRaw = allCandidates.minByOrNull { luma(it) } ?: extendedColors.getOrElse(0) { Color(0xFF07080B) }
    val darkLch = ContrastGuard.rgbToOklch(darkestRaw.toRgb24())
    val deepBase = if (darkLch.c < 0.025f) {
        Color(0xFF06070B)
    } else {
        ContrastGuard.oklchToRgb(
            l = darkLch.l.coerceIn(0.08f, 0.14f),
            c = darkLch.c.coerceAtMost(0.07f),
            h = darkLch.h
        ).toComposeColor()
    }

    val fallbackUpper = extendedColors.getOrElse(1) { cloudColors.getOrElse(0) { Color(0xFF242834) } }
    val fallbackCenter = extendedColors.getOrElse(4) { extendedColors.getOrElse(1) { fallbackUpper } }
    val fallbackLower = extendedColors.getOrElse(2) { cloudColors.getOrElse(1) { fallbackUpper } }

    val upperRow = gridColors.take(3)
    val centerRow = listOfNotNull(gridColors.getOrNull(4), gridColors.getOrNull(3), gridColors.getOrNull(5))
    val lowerRow = gridColors.drop(6).take(3)

    val upperTone = pickRichest(upperRow, fallbackUpper).let { picked ->
        if (luma(picked) < 0.05f) fallbackUpper else picked
    }
    val centerAccent = pickRichest(centerRow, fallbackCenter).let { picked ->
        if (luma(picked) < 0.05f) fallbackCenter else picked
    }
    val lowerSecondary = pickRichest(lowerRow, fallbackLower).let { picked ->
        if (luma(picked) < 0.05f) fallbackLower else picked
    }

    return TonalFourZoneColors(
        deepBase = deepBase,
        upperTone = upperTone,
        centerAccent = centerAccent,
        lowerSecondary = lowerSecondary
    )
}

/**
 * Builds perceptual Oklab-interpolated stops across 4 real cover zones (deepBase -> upperTone -> centerAccent -> lowerSecondary)
 * without invented hue-shifts or muddy gamma sRGB brown transitions.
 */
internal fun buildTonalOklabGradientStops(
    topDominant: Color,
    opposingAccent: Color,
    luminousEdge: Color,
    vibrancyFloat: Float,
    deepBase: Color? = null,
    centerAccent: Color? = null
): List<Color> {
    val v = vibrancyFloat.coerceIn(0f, 1f)
    val domLch = ContrastGuard.rgbToOklch(topDominant.toRgb24())
    val ctrColor = centerAccent ?: luminousEdge
    val ctrLch = ContrastGuard.rgbToOklch(ctrColor.toRgb24())
    val oppLch = ContrastGuard.rgbToOklch(opposingAccent.toRgb24())
    val baseColor = deepBase ?: topDominant
    val baseLch = ContrastGuard.rgbToOklch(baseColor.toRgb24())
    val isMono = domLch.c < 0.03f && oppLch.c < 0.03f && (centerAccent == null || ctrLch.c < 0.03f)

    if (isMono) {
        return if (deepBase != null || centerAccent != null) {
            listOf(
                Color(0xFF060709),
                Color(0xFF101319),
                Color(0xFF1E222B),
                Color(0xFF2B303C),
                Color(0xFF383F4D),
                Color(0xFF282D38),
                Color(0xFF1A1D25),
                Color(0xFF0E1015),
                Color(0xFF060709)
            )
        } else {
            listOf(
                Color(0xFF060709),
                Color(0xFF14161D),
                Color(0xFF282C36),
                Color(0xFF343A46),
                Color(0xFF20242E),
                Color(0xFF12141B),
                Color(0xFF060709)
            )
        }
    }

    if (deepBase != null && centerAccent != null) {
        val baseStop = if (baseLch.c < 0.025f) {
            Color(0xFF06070A)
        } else {
            ContrastGuard.oklchToRgb(
                l = (0.10f + v * 0.04f).coerceIn(0.09f, 0.15f),
                c = baseLch.c.coerceAtMost(0.075f),
                h = baseLch.h
            ).toComposeColor()
        }

        val upperStop = ContrastGuard.oklchToRgb(
            l = (domLch.l.coerceIn(0.24f, 0.42f) + v * 0.08f).coerceIn(0.24f, 0.48f),
            c = (max(domLch.c, 0.09f) * (0.86f + v * 0.24f)).coerceIn(0.08f, 0.23f),
            h = if (domLch.c >= 0.03f) domLch.h else ctrLch.h
        ).toComposeColor()

        val centerStop = ContrastGuard.oklchToRgb(
            l = (0.34f + v * 0.15f).coerceIn(0.32f, 0.52f),
            c = (max(ctrLch.c, 0.12f) * (0.88f + v * 0.24f)).coerceIn(0.11f, 0.25f),
            h = if (ctrLch.c >= 0.03f) ctrLch.h else domLch.h
        ).toComposeColor()

        val lowerStop = ContrastGuard.oklchToRgb(
            l = (oppLch.l.coerceIn(0.24f, 0.40f) + v * 0.08f).coerceIn(0.22f, 0.46f),
            c = (max(oppLch.c, 0.10f) * (0.84f + v * 0.24f)).coerceIn(0.09f, 0.23f),
            h = if (oppLch.c >= 0.03f) oppLch.h else ctrLch.h
        ).toComposeColor()

        val tailStop = ContrastGuard.oklchToRgb(
            l = 0.11f,
            c = oppLch.c.coerceAtMost(0.065f),
            h = if (oppLch.c >= 0.03f) oppLch.h else baseLch.h
        ).toComposeColor()

        return listOf(
            baseStop,
            ContrastGuard.oklabLerpColor(baseStop, upperStop, 0.55f),
            upperStop,
            ContrastGuard.oklabLerpColor(upperStop, centerStop, 0.52f),
            centerStop,
            ContrastGuard.oklabLerpColor(centerStop, lowerStop, 0.50f),
            lowerStop,
            ContrastGuard.oklabLerpColor(lowerStop, tailStop, 0.55f),
            tailStop
        )
    }

    val deepTop = ContrastGuard.oklchToRgb(
        l = (0.14f + v * 0.05f).coerceIn(0.13f, 0.21f),
        c = (domLch.c * 0.45f).coerceIn(0.03f, 0.09f),
        h = domLch.h
    ).toComposeColor()

    val vividMid = ContrastGuard.oklchToRgb(
        l = (0.34f + v * 0.14f).coerceIn(0.32f, 0.50f),
        c = (max(domLch.c, 0.12f) * (0.86f + v * 0.24f)).coerceIn(0.10f, 0.24f),
        h = domLch.h
    ).toComposeColor()

    val accentColor = ContrastGuard.oklchToRgb(
        l = (0.30f + v * 0.14f).coerceIn(0.28f, 0.48f),
        c = (max(oppLch.c, 0.10f) * (0.84f + v * 0.24f)).coerceIn(0.09f, 0.23f),
        h = oppLch.h
    ).toComposeColor()

    val deepBottom = ContrastGuard.oklchToRgb(
        l = 0.12f,
        c = (oppLch.c * 0.40f).coerceIn(0.025f, 0.07f),
        h = oppLch.h
    ).toComposeColor()

    val luminousTip = ContrastGuard.oklabLerpColor(accentColor, luminousEdge, 0.26f)

    return listOf(
        deepTop,
        ContrastGuard.oklabLerpColor(deepTop, vividMid, 0.55f),
        vividMid,
        ContrastGuard.oklabLerpColor(vividMid, accentColor, 0.50f),
        accentColor,
        ContrastGuard.oklabLerpColor(accentColor, luminousTip, 0.45f),
        deepBottom
    )
}

@Immutable
private data class PreparedTonalTexturesState(
    val baseGradient: ImageBitmap,
    val cloudUpper: ImageBitmap,
    val cloudCenter: ImageBitmap,
    val cloudLower: ImageBitmap
)

private fun applyOneTimeIgnDither(bmp: Bitmap, amplitude: Float = 0.75f) {
    val w = bmp.width
    val h = bmp.height
    if (w <= 0 || h <= 0) return
    val pixels = IntArray(w * h)
    bmp.getPixels(pixels, 0, w, 0, 0, w, h)
    var idx = 0
    for (y in 0 until h) {
        val yf = y.toFloat() * 0.00583715f
        for (x in 0 until w) {
            val px = pixels[idx]
            val a = (px ushr 24) and 0xFF
            if (a > 0) {
                val dot = x.toFloat() * 0.06711056f + yf
                val inner = dot - kotlin.math.floor(dot.toDouble()).toFloat()
                val raw = 52.9829189f * inner
                val ign = raw - kotlin.math.floor(raw.toDouble()).toFloat()
                val delta = ((ign - 0.5f) * 2f * amplitude).roundToInt()
                if (delta != 0) {
                    val r = (((px ushr 16) and 0xFF) + delta).coerceIn(0, 255)
                    val g = (((px ushr 8) and 0xFF) + delta).coerceIn(0, 255)
                    val b = ((px and 0xFF) + delta).coerceIn(0, 255)
                    pixels[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            idx++
        }
    }
    bmp.setPixels(pixels, 0, w, 0, 0, w, h)
}

private fun renderDitheredTonalGradientBitmap(stops: List<Color>, width: Int = 256, height: Int = 384): Bitmap {
    val safeStops = if (stops.size >= 9) stops else List(9) { idx -> stops.getOrElse(idx) { Color(0xFF060709) } }
    val positions = floatArrayOf(0.00f, 0.13f, 0.28f, 0.42f, 0.56f, 0.70f, 0.82f, 0.92f, 1.00f)
    val colors = IntArray(9) { idx -> safeStops[idx].toArgb() }
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    val paint = android.graphics.Paint(
        android.graphics.Paint.ANTI_ALIAS_FLAG or
            android.graphics.Paint.FILTER_BITMAP_FLAG or
            android.graphics.Paint.DITHER_FLAG
    ).apply {
        isDither = true
        shader = android.graphics.LinearGradient(
            0f,
            0f,
            width.toFloat(),
            height.toFloat(),
            colors,
            positions,
            android.graphics.Shader.TileMode.CLAMP
        )
    }
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    applyOneTimeIgnDither(bmp, amplitude = 0.85f)
    return bmp
}

private fun renderDitheredSoftCloudBitmap(color: Color, size: Int = 192): Bitmap {
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    val half = size * 0.5f
    val cFull = color.copy(alpha = 1.0f).toArgb()
    val cMid = color.copy(alpha = 0.40f).toArgb()
    val cZero = color.copy(alpha = 0.0f).toArgb()
    val paint = android.graphics.Paint(
        android.graphics.Paint.ANTI_ALIAS_FLAG or
            android.graphics.Paint.FILTER_BITMAP_FLAG or
            android.graphics.Paint.DITHER_FLAG
    ).apply {
        isDither = true
        shader = android.graphics.RadialGradient(
            half,
            half,
            half,
            intArrayOf(cFull, cMid, cZero),
            floatArrayOf(0.00f, 0.52f, 1.00f),
            android.graphics.Shader.TileMode.CLAMP
        )
    }
    canvas.drawCircle(half, half, half, paint)
    applyOneTimeIgnDither(bmp, amplitude = 0.65f)
    return bmp
}

private fun buildTonalCachedTextures(stops: List<Color>): PreparedTonalTexturesState {
    val safeStops = if (stops.size >= 9) stops else List(9) { idx -> stops.getOrElse(idx) { Color(0xFF060709) } }
    return PreparedTonalTexturesState(
        baseGradient = renderDitheredTonalGradientBitmap(safeStops).asImageBitmap(),
        cloudUpper = renderDitheredSoftCloudBitmap(safeStops[2]).asImageBitmap(),
        cloudCenter = renderDitheredSoftCloudBitmap(safeStops[4]).asImageBitmap(),
        cloudLower = renderDitheredSoftCloudBitmap(safeStops[6]).asImageBitmap()
    )
}

@Composable
private fun TonalAtmosphericBackdrop(
    palette: LivingPaletteState,
    modifier: Modifier = Modifier
) {
    val targetStops = palette.targetTonalStops
    val cachedTextures by produceState<PreparedTonalTexturesState?>(
        initialValue = null,
        key1 = targetStops
    ) {
        value = if (targetStops.isEmpty()) {
            null
        } else {
            withContext(Dispatchers.Default) {
                runCatching { buildTonalCachedTextures(targetStops) }.getOrNull()
            }
        }
    }

    val tState = palette.bgTimeSecondsState
    val isTrackActive = palette.isTrackActive
    val vibrancyFloat = palette.vibrancyFloat

    // Architecture 1-to-1 with BlurredCoverBackdrop: 4 cached dithered ImageBitmaps animated solely via GPU graphicsLayer (90 FPS)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(targetStops.firstOrNull() ?: Color(0xFF060709))
            .clipToBounds()
    ) {
        val textures = cachedTextures
        if (textures != null) {
            val parentW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val parentH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
            val maxDimDp = maxDp(maxWidth, maxHeight)
            val scalars = ContrastGuard.computeVibrancyScalars(vibrancyFloat)
            val intensity = (if (isTrackActive) 1.0f else 0.82f) * scalars.tonalMixMultiplier
            val omega = (2f * PI.toFloat()) / 14f

            // Layer 1: Cached 9-stop dithered Oklab gradient breathing cleanly inside GPU graphicsLayer
            Image(
                bitmap = textures.baseGradient,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val phase = tState.value * omega
                        scaleX = 1.26f + 0.04f * sin(phase)
                        scaleY = 1.26f + 0.04f * cos(phase * 0.8f)
                        translationX = parentW * 0.07f * sin(phase)
                        translationY = parentH * 0.05f * cos(phase * 0.8f)
                    }
            )

            // Cloud 1: Upper zone atmospheric glow
            Image(
                bitmap = textures.cloudUpper,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                filterQuality = FilterQuality.High,
                modifier = Modifier
                    .align(Alignment.Center)
                    .requiredSize(maxDimDp * 1.48f)
                    .graphicsLayer {
                        val phase = tState.value * omega
                        val breath = 0.78f + 0.22f * ((sin(phase * 0.95f) + 1f) * 0.5f)
                        alpha = (0.36f * intensity * breath).coerceIn(0.14f, 0.52f)
                        scaleX = 1.32f
                        scaleY = 0.90f
                        translationX = parentW * ((0.32f + 0.20f * sin(phase * 0.85f)) - 0.5f)
                        translationY = parentH * ((0.20f + 0.08f * cos(phase * 0.75f)) - 0.5f)
                    }
            )

            // Cloud 2: Center focal accent cloud
            Image(
                bitmap = textures.cloudCenter,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                filterQuality = FilterQuality.High,
                modifier = Modifier
                    .align(Alignment.Center)
                    .requiredSize(maxDimDp * 1.36f)
                    .graphicsLayer {
                        val phase = tState.value * omega
                        val breath = 0.74f + 0.26f * ((cos(phase * 1.1f + 1.3f) + 1f) * 0.5f)
                        alpha = (0.38f * intensity * breath).coerceIn(0.15f, 0.54f)
                        scaleX = 1.14f
                        scaleY = 1.18f
                        translationX = parentW * ((0.54f + 0.18f * cos(phase * 0.72f + 0.8f)) - 0.5f)
                        translationY = parentH * ((0.48f + 0.11f * sin(phase * 0.92f + 0.5f)) - 0.5f)
                    }
            )

            // Cloud 3: Lower secondary depth bloom
            Image(
                bitmap = textures.cloudLower,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                filterQuality = FilterQuality.High,
                modifier = Modifier
                    .align(Alignment.Center)
                    .requiredSize(maxDimDp * 1.44f)
                    .graphicsLayer {
                        val phase = tState.value * omega
                        val breath = 0.72f + 0.28f * ((sin(phase * 0.88f + 2.5f) + 1f) * 0.5f)
                        alpha = (0.34f * intensity * breath).coerceIn(0.14f, 0.50f)
                        scaleX = 1.24f
                        scaleY = 0.96f
                        translationX = parentW * ((0.68f - 0.22f * cos(phase * 0.80f)) - 0.5f)
                        translationY = parentH * ((0.76f - 0.10f * sin(phase * 0.90f)) - 0.5f)
                    }
            )
        }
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

@Immutable
data class PlayerZoneContrastTheme(
    val isLightTop: Boolean,
    val isLightBottom: Boolean,
    val topPrimary: Color,
    val topSecondary: Color,
    val topMuted: Color,
    val topAccent: Color,
    val topSurface: Color,
    val topStroke: Color,
    val bottomPrimary: Color,
    val bottomSecondary: Color,
    val bottomMuted: Color,
    val bottomAccent: Color,
    val seekTrackInactive: Color,
    val pillSurface: Color,
    val pillActiveSurface: Color,
    val pillStroke: Color,
    val pillActiveStroke: Color,
    val badgeSurface: Color,
    val badgeStroke: Color,
    val playButtonBg: Color,
    val playButtonIcon: Color,
    val playButtonBorder: Color
)

private fun srgbChannelLin(c: Float): Float {
    val v = c.coerceIn(0f, 1f)
    return if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
}

private fun zoneRelativeLuma(c: Color): Float =
    (0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue).coerceIn(0f, 1f)

private fun zoneWcagContrast(c1: Color, c2: Color): Float {
    val l1 = (0.2126f * srgbChannelLin(c1.red) + 0.7152f * srgbChannelLin(c1.green) + 0.0722f * srgbChannelLin(c1.blue)).coerceIn(0f, 1f)
    val l2 = (0.2126f * srgbChannelLin(c2.red) + 0.7152f * srgbChannelLin(c2.green) + 0.0722f * srgbChannelLin(c2.blue)).coerceIn(0f, 1f)
    val hi = max(l1, l2)
    val lo = min(l1, l2)
    return ((hi + 0.05f) / (lo + 0.05f)).coerceIn(1f, 21f)
}

internal fun darkenAccentForLightBackdrop(accent: Color): Color {
    val lightPaperRef = Color(0xFFCDD2DA)
    if (zoneWcagContrast(accent, lightPaperRef) >= 4.6f && zoneRelativeLuma(accent) <= 0.34f) {
        return accent
    }
    val lch = ContrastGuard.rgbToOklch(accent.toRgb24())
    if (lch.c < 0.03f) {
        return Color(0xFF14161D)
    }
    val startL = min(lch.l, 0.44f)
    for (step in 0..14) {
        val t = step / 14f
        val tryL = (startL * (1f - t) + 0.14f * t).coerceIn(0.14f, 0.44f)
        val tryC = lch.c.coerceIn(0.06f, 0.24f)
        val cand = ContrastGuard.oklchToRgb(tryL, tryC, lch.h).toComposeColor()
        if (zoneWcagContrast(cand, lightPaperRef) >= 4.6f && zoneRelativeLuma(cand) <= 0.34f) {
            return cand
        }
    }
    return Color(0xFF14161D)
}

/**
 * Pure-JVM independent top & bottom contrast polarity resolver for the fullscreen player.
 * Keeps top bar white when the top half is dark, while switching lower metadata, seekbar,
 * transport buttons, and bottom action pills to crisp dark ink whenever the lower backdrop is bright
 * (and switches both zones when the whole backdrop is bright).
 */
internal fun resolvePlayerZoneContrastTheme(
    hasMedia: Boolean,
    backgroundMode: PlayerBackgroundMode,
    backgroundStyle: BackgroundStyle,
    vibrancyFloat: Float,
    isLyricsMode: Boolean,
    preferLightLyricsBackdrop: Boolean,
    effectiveAccent: Color,
    dot1: Color,
    cardTint: Color,
    gridNinePalette: List<Color>,
    meanLuminance: Float,
    brightFraction: Float,
    topMeanLuminance: Float,
    topBrightFraction: Float,
    bottomMeanLuminance: Float,
    bottomBrightFraction: Float
): PlayerZoneContrastTheme {
    val scalars = ContrastGuard.computeVibrancyScalars(vibrancyFloat.coerceIn(0f, 1f))
    val lightThreshold = 0.43f

    val topBrightnessScore: Float
    val bottomBrightnessScore: Float

    when {
        !hasMedia -> {
            topBrightnessScore = 0.10f
            bottomBrightnessScore = 0.10f
        }
        backgroundMode == PlayerBackgroundMode.SOLID -> {
            val solidLuma = if (isLyricsMode && preferLightLyricsBackdrop) {
                zoneRelativeLuma(lerp(dot1, Color(0xFFE5E7EB), 0.38f))
            } else {
                zoneRelativeLuma(lerp(Color(0xFF07080B), cardTint, 0.72f))
            }
            topBrightnessScore = solidLuma
            bottomBrightnessScore = solidLuma
        }
        backgroundMode == PlayerBackgroundMode.GRADIENT &&
            (backgroundStyle == BackgroundStyle.PURE_BLACK || backgroundStyle == BackgroundStyle.TONAL) -> {
            topBrightnessScore = 0.12f
            bottomBrightnessScore = 0.12f
        }
        backgroundMode == PlayerBackgroundMode.BLUR ||
            (backgroundMode == PlayerBackgroundMode.GRADIENT && backgroundStyle == BackgroundStyle.BLUR) -> {
            val rawTop = max(topMeanLuminance, 0.58f * topMeanLuminance + 0.42f * topBrightFraction)
            val rawBot = max(bottomMeanLuminance, 0.58f * bottomMeanLuminance + 0.42f * bottomBrightFraction)
            val topScrim = when {
                !isLyricsMode -> 0f
                preferLightLyricsBackdrop -> 0.14f
                else -> computeAdaptiveBackdropScrimAlpha(
                    isBrightCover = meanLuminance >= 0.48f,
                    meanLuminance = meanLuminance,
                    brightFraction = brightFraction,
                    peakLuminance = max(meanLuminance, bottomMeanLuminance),
                    vibrancyFloat = vibrancyFloat,
                    scrimFloorOverride = (0.24f * scalars.scrimMultiplier).coerceIn(0.08f, 0.42f),
                    preferLightBackdrop = false
                ) * 0.88f
            }.coerceIn(0f, 0.66f)
            val botScrim = when {
                !isLyricsMode -> 0f
                preferLightLyricsBackdrop -> 0.20f
                else -> topScrim * 1.06f
            }.coerceIn(0f, 0.68f)
            topBrightnessScore = rawTop * (1f - topScrim)
            bottomBrightnessScore = rawBot * (1f - botScrim)
        }
        backgroundMode == PlayerBackgroundMode.GRADIENT && backgroundStyle == BackgroundStyle.MESH_SILK -> {
            val topRowAvg = if (gridNinePalette.size >= 9) {
                gridNinePalette.take(3).map(::zoneRelativeLuma).average().toFloat()
            } else {
                topMeanLuminance
            }
            val botRowAvg = if (gridNinePalette.size >= 9) {
                gridNinePalette.drop(6).take(3).map(::zoneRelativeLuma).average().toFloat()
            } else {
                bottomMeanLuminance
            }
            val veil = if (isLyricsMode && !preferLightLyricsBackdrop) {
                (0.18f * scalars.scrimMultiplier).coerceIn(0.05f, 0.34f)
            } else if (isLyricsMode && preferLightLyricsBackdrop) {
                0.15f
            } else {
                0f
            }
            topBrightnessScore = (topRowAvg * 0.72f + topMeanLuminance * 0.28f) * (1f - veil)
            bottomBrightnessScore = (botRowAvg * 0.72f + bottomMeanLuminance * 0.28f) * (1f - veil)
        }
        else -> {
            // APPLE_MUSIC fluid shader with dark edge vignette
            val edgeScrim = if (isLyricsMode && preferLightLyricsBackdrop) {
                0.16f
            } else {
                val baseEdge = ((0.16f * scalars.scrimMultiplier).coerceIn(0.03f, 0.24f) +
                    if (isLyricsMode) (0.18f * scalars.scrimMultiplier).coerceIn(0.05f, 0.34f) else 0f)
                baseEdge.coerceIn(0f, 0.56f)
            }
            val rawTop = max(topMeanLuminance, 0.60f * topMeanLuminance + 0.40f * topBrightFraction)
            val rawBot = max(bottomMeanLuminance, 0.60f * bottomMeanLuminance + 0.40f * bottomBrightFraction)
            topBrightnessScore = rawTop * (1f - edgeScrim)
            bottomBrightnessScore = rawBot * (1f - edgeScrim)
        }
    }

    val isLightTop = topBrightnessScore >= lightThreshold
    val isLightBottom = bottomBrightnessScore >= lightThreshold

    val topAccent = if (isLightTop) darkenAccentForLightBackdrop(effectiveAccent) else effectiveAccent
    val bottomAccent = if (isLightBottom) darkenAccentForLightBackdrop(effectiveAccent) else effectiveAccent

    val playBg: Color
    val playIcon: Color
    val playBorder: Color
    if (isLightBottom) {
        if (zoneRelativeLuma(effectiveAccent) >= 0.62f) {
            playBg = bottomAccent
            playIcon = Color(0xFFF8FAFC)
            playBorder = Color.Transparent
        } else {
            playBg = effectiveAccent
            playIcon = if (zoneRelativeLuma(effectiveAccent) < 0.36f) Color(0xFFF8FAFC) else Color(0xFF06080C)
            playBorder = Color(0x22000000)
        }
    } else {
        playBg = effectiveAccent
        playIcon = Color(0xFF06080C)
        playBorder = Color.Transparent
    }

    return PlayerZoneContrastTheme(
        isLightTop = isLightTop,
        isLightBottom = isLightBottom,
        topPrimary = if (isLightTop) Color(0xFF0C0E13) else TextPrimary,
        topSecondary = if (isLightTop) Color(0xFF282D38) else TextSecondary,
        topMuted = if (isLightTop) Color(0xFF4B5260) else TextMuted,
        topAccent = topAccent,
        topSurface = if (isLightTop) Color(0x1C000000) else NestedSurface,
        topStroke = if (isLightTop) Color(0x2A000000) else SpecularStroke,
        bottomPrimary = if (isLightBottom) Color(0xFF0C0E13) else TextPrimary,
        bottomSecondary = if (isLightBottom) Color(0xFF262A34) else TextSecondary,
        bottomMuted = if (isLightBottom) Color(0xFF484E5C) else TextMuted,
        bottomAccent = bottomAccent,
        seekTrackInactive = if (isLightBottom) Color(0x2E000000) else Color.White.copy(alpha = 0.14f),
        pillSurface = if (isLightBottom) Color(0x18000000) else SecondaryGlass,
        pillActiveSurface = if (isLightBottom) bottomAccent.copy(alpha = 0.16f) else effectiveAccent.copy(alpha = 0.16f),
        pillStroke = if (isLightBottom) Color(0x29000000) else SpecularStroke,
        pillActiveStroke = if (isLightBottom) bottomAccent.copy(alpha = 0.46f) else effectiveAccent.copy(alpha = 0.42f),
        badgeSurface = if (isLightBottom) Color(0x1B000000) else NestedSurface,
        badgeStroke = if (isLightBottom) Color(0x2A000000) else SpecularStroke,
        playButtonBg = playBg,
        playButtonIcon = playIcon,
        playButtonBorder = playBorder
    )
}

@Composable
internal fun rememberAnimatedPlayerZoneContrastTheme(
    hasMedia: Boolean,
    backgroundMode: PlayerBackgroundMode,
    backgroundStyle: BackgroundStyle,
    vibrancyFloat: Float,
    isLyricsMode: Boolean,
    preferLightLyricsBackdrop: Boolean,
    effectiveAccent: Color,
    livingPalette: LivingPaletteState
): PlayerZoneContrastTheme {
    val target = remember(
        hasMedia,
        backgroundMode,
        backgroundStyle,
        vibrancyFloat,
        isLyricsMode,
        preferLightLyricsBackdrop,
        effectiveAccent,
        livingPalette.dot1,
        livingPalette.cardTint,
        livingPalette.targetGridNinePalette,
        livingPalette.backdropMeanLuminance,
        livingPalette.backdropBrightFraction,
        livingPalette.backdropTopMeanLuminance,
        livingPalette.backdropTopBrightFraction,
        livingPalette.backdropBottomMeanLuminance,
        livingPalette.backdropBottomBrightFraction
    ) {
        resolvePlayerZoneContrastTheme(
            hasMedia = hasMedia,
            backgroundMode = backgroundMode,
            backgroundStyle = backgroundStyle,
            vibrancyFloat = vibrancyFloat,
            isLyricsMode = isLyricsMode,
            preferLightLyricsBackdrop = preferLightLyricsBackdrop,
            effectiveAccent = effectiveAccent,
            dot1 = livingPalette.dot1,
            cardTint = livingPalette.cardTint,
            gridNinePalette = livingPalette.targetGridNinePalette,
            meanLuminance = livingPalette.backdropMeanLuminance,
            brightFraction = livingPalette.backdropBrightFraction,
            topMeanLuminance = livingPalette.backdropTopMeanLuminance,
            topBrightFraction = livingPalette.backdropTopBrightFraction,
            bottomMeanLuminance = livingPalette.backdropBottomMeanLuminance,
            bottomBrightFraction = livingPalette.backdropBottomBrightFraction
        )
    }

    val spec = remember { tween<Color>(durationMillis = 420, easing = FastOutSlowInEasing) }
    val topPrimary by animateColorAsState(target.topPrimary, spec, label = "zone_top_primary")
    val topSecondary by animateColorAsState(target.topSecondary, spec, label = "zone_top_secondary")
    val topMuted by animateColorAsState(target.topMuted, spec, label = "zone_top_muted")
    val topAccent by animateColorAsState(target.topAccent, spec, label = "zone_top_accent")
    val topSurface by animateColorAsState(target.topSurface, spec, label = "zone_top_surface")
    val topStroke by animateColorAsState(target.topStroke, spec, label = "zone_top_stroke")

    val bottomPrimary by animateColorAsState(target.bottomPrimary, spec, label = "zone_bot_primary")
    val bottomSecondary by animateColorAsState(target.bottomSecondary, spec, label = "zone_bot_secondary")
    val bottomMuted by animateColorAsState(target.bottomMuted, spec, label = "zone_bot_muted")
    val bottomAccent by animateColorAsState(target.bottomAccent, spec, label = "zone_bot_accent")
    val seekTrackInactive by animateColorAsState(target.seekTrackInactive, spec, label = "zone_seek_inactive")
    val pillSurface by animateColorAsState(target.pillSurface, spec, label = "zone_pill_surface")
    val pillActiveSurface by animateColorAsState(target.pillActiveSurface, spec, label = "zone_pill_active_surface")
    val pillStroke by animateColorAsState(target.pillStroke, spec, label = "zone_pill_stroke")
    val pillActiveStroke by animateColorAsState(target.pillActiveStroke, spec, label = "zone_pill_active_stroke")
    val badgeSurface by animateColorAsState(target.badgeSurface, spec, label = "zone_badge_surface")
    val badgeStroke by animateColorAsState(target.badgeStroke, spec, label = "zone_badge_stroke")
    val playButtonBg by animateColorAsState(target.playButtonBg, spec, label = "zone_play_bg")
    val playButtonIcon by animateColorAsState(target.playButtonIcon, spec, label = "zone_play_icon")
    val playButtonBorder by animateColorAsState(target.playButtonBorder, spec, label = "zone_play_border")

    return PlayerZoneContrastTheme(
        isLightTop = target.isLightTop,
        isLightBottom = target.isLightBottom,
        topPrimary = topPrimary,
        topSecondary = topSecondary,
        topMuted = topMuted,
        topAccent = topAccent,
        topSurface = topSurface,
        topStroke = topStroke,
        bottomPrimary = bottomPrimary,
        bottomSecondary = bottomSecondary,
        bottomMuted = bottomMuted,
        bottomAccent = bottomAccent,
        seekTrackInactive = seekTrackInactive,
        pillSurface = pillSurface,
        pillActiveSurface = pillActiveSurface,
        pillStroke = pillStroke,
        pillActiveStroke = pillActiveStroke,
        badgeSurface = badgeSurface,
        badgeStroke = badgeStroke,
        playButtonBg = playButtonBg,
        playButtonIcon = playButtonIcon,
        playButtonBorder = playButtonBorder
    )
}


