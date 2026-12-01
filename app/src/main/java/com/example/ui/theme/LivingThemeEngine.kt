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
        appleLiquidColorMap = null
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

    // For single-hue covers, synthesize a rich OKLCH +-28° hue + lightness variation so folds have real chromatic depth
    val secondaryColor = if (secondaryRaw != null) {
        ContrastGuard.normalizeMeshSilkRgb(secondaryRaw, vibrancy, v).toComposeColor()
    } else {
        val shiftSign = if (dominantLch.h in 12f..52f) -1f else 1f
        ContrastGuard.oklchToRgb(
            l = (dominantLch.l * 0.90f).coerceIn(0.42f, 0.56f),
            c = (dominantLch.c * (0.86f + v * 0.24f)).coerceIn(0.11f, 0.26f),
            h = (dominantLch.h + shiftSign * 28f + 360f) % 360f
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
        val hlShift = if (dominantLch.h in 12f..52f) 28f else -26f
        ContrastGuard.oklchToRgb(
            l = (0.68f + v * 0.08f).coerceIn(0.64f, 0.80f),
            c = (dominantLch.c * 0.84f).coerceIn(0.11f, 0.24f),
            h = (dominantLch.h + hlShift + 360f) % 360f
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
        // Single-hue cover (e.g. DIE FOR YOU red+black): shift -28° in OKLCH (crimson -> deep rose-magenta) or +28°
        val shiftDir = if (dominantLch.h in 12f..55f) -1f else 1f
        ContrastGuard.oklchToRgb(
            l = (dominantLch.l * 0.82f).coerceIn(0.36f, 0.50f),
            c = (max(dominantLch.c, 0.14f) * (0.88f + v * 0.20f)).coerceIn(0.12f, 0.24f),
            h = (dominantLch.h + shiftDir * 28f + 360f) % 360f
        )
    }
    val uColor2 = uColor2Rgb.toComposeColor()

    // Highlight crest: third distinct chromatic peak OR opposite OKLCH harmonic (+28°/-28° & brighter L)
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
        val hlShift = if (dominantLch.h in 12f..55f) 28f else -28f
        ContrastGuard.oklchToRgb(
            l = (0.66f + v * 0.08f).coerceIn(0.62f, 0.78f),
            c = (max(dominantLch.c, 0.12f) * 0.85f).coerceIn(0.11f, 0.23f),
            h = (dominantLch.h + hlShift + 360f) % 360f
        ).toComposeColor()
    }

    // uBaseDark: stays deep (sRGB luma 0.015..0.06) when cover has >= 12% dark area, richly tinted to avoid muddy gray
    val darkBaseL = if (hasSubstantialDark) 0.135f else 0.205f
    val darkBaseC = if (dominantLch.h in 55f..110f) 0.035f else 0.055f
    val uBaseDark = ContrastGuard.oklchToRgb(
        l = darkBaseL,
        c = darkBaseC,
        h = dominantLch.h
    ).toComposeColor()

    // uShadow: secondary dark halftone layer carving smooth transitions between deep obsidian base & vivid waves
    val shadowH = if (secondaryRaw != null) ContrastGuard.rgbToOklch(secondaryRaw).h else (dominantLch.h - 14f + 360f) % 360f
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
 *  1) APPLE_MUSIC (Default: pure 5-color layered AGSL fluid shader at 1/5 scale + 1:1 micro-dither)
 *  2) MESH_SILK (Android 13+ AGSL layered silk-fold mesh shader at 1/6 scale + Canvas fallback)
 *  3) TONAL (Smooth Oklab-interpolated gradient built from cover hues without sRGB browning)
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
    float x = sin(p.y * 2.0 + t * 0.56) * 0.26 + cos(p.x * 1.6 - t * 0.42) * 0.18;
    float y = cos(p.x * 1.9 + t * 0.50) * 0.26 + sin(p.y * 1.7 + t * 0.38) * 0.18;
    return p + float2(x, y);
}

half4 main(float2 fragCoord) {
    float2 safeRes = float2(max(uResolution.x, 1.0), max(uResolution.y, 1.0));
    float2 uv = fragCoord / safeRes;
    float aspect = safeRes.x / safeRes.y;
    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5) * 0.90;

    float t = uTime * 0.80;
    float2 q = warp(p, t);
    float2 r = warp(q * 1.04 + float2(0.36, -0.28), -t * 0.72);

    // Distinct spatial poles with tighter falloff so silk folds keep rich dark troughs & vivid peaks
    float d1 = length(r - float2(0.30 * cos(t * 0.32), -0.22 + 0.18 * sin(t * 0.27)));
    float d2 = length(r - float2(-0.28 * sin(t * 0.29 + 1.1), 0.24 + 0.18 * cos(t * 0.24)));
    float d3 = length(r - float2(0.34, 0.42));
    float d4 = length(r - float2(-0.18 * sin(t * 0.42 + 0.7), -0.06 * cos(t * 0.38)));

    float foldA = 0.5 + 0.5 * sin(r.x * 2.8 - r.y * 2.3 + t * 0.55);
    float foldB = 0.5 + 0.5 * cos(r.y * 2.5 + r.x * 1.9 - t * 0.48);

    float m3 = smoothstep(0.15, 0.85, exp(-d3 * d3 * 2.8) * (0.45 + 0.55 * foldB)) * 0.72;
    float m1 = smoothstep(0.14, 0.82, exp(-d1 * d1 * 3.8) * (0.35 + 0.65 * foldA)) * 0.88;
    float m2 = smoothstep(0.16, 0.84, exp(-d2 * d2 * 3.8) * (0.35 + 0.65 * (1.0 - foldA))) * 0.84;
    float m4 = smoothstep(0.28, 0.92, exp(-d4 * d4 * 4.6) * foldA * foldB) * 0.58;

    float3 mesh = uColor0;
    mesh = mix(mesh, uColor3, m3);
    mesh = mix(mesh, uColor1, m1);
    mesh = mix(mesh, uColor2, m2);
    mesh = mix(mesh, uColor4, m4);

    // Subtle bottom contrast anchor keeping dark troughs deep and crisp
    float bottomShade = smoothstep(0.72, 1.0, uv.y) * 0.24;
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
 * Clean 5-color layered Apple Music AGSL shader (API 33+):
 *  - ZERO bitmap sampling: pure parametric fluid waves driven by 5 extracted contrasting colors
 *  - Rendered at renderScale = 1/5 on GPU and bilinearly upscaled (~25x faster than full-screen shader)
 *  - Composites step-by-step via mix(...) over uBaseDark -> uShadow -> uColor1 -> uColor2 -> uHighlight
 *    so 35-45% of viewport stays in deep dark troughs without muddying vivid colors or B&W into gray
 */
private const val APPLE_MUSIC_LIQUID_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float3 uBaseDark;
uniform float3 uShadow;
uniform float3 uColor1;
uniform float3 uColor2;
uniform float3 uHighlight;
uniform float uMaxLuma;

half4 main(float2 fragCoord) {
    float2 safeRes = max(uResolution, float2(1.0));
    float2 uv = fragCoord / safeRes;
    float aspect = safeRes.x / safeRes.y;
    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);

    float t = uTime * 0.42;

    // Soft 2-frequency domain warp creating smooth organic fluid currents
    float2 q = p + float2(
        sin(p.y * 1.85 + t * 0.65) * 0.24 + cos(p.x * 1.45 - t * 0.48) * 0.16,
        cos(p.x * 1.75 - t * 0.58) * 0.24 + sin(p.y * 1.55 + t * 0.44) * 0.16
    );
    float2 r = q + float2(
        cos(q.y * 2.55 - t * 0.52 + 1.3) * 0.14,
        sin(q.x * 2.35 + t * 0.46 + 0.8) * 0.14
    );

    // Independent opposing Lissajous orbits for each wave layer
    float2 cShadow = float2(-0.22 + 0.34 * sin(t * 0.41 + 0.5), 0.18 + 0.38 * cos(t * 0.33 + 1.2));
    float2 cWave1  = float2(0.24 * cos(t * 0.47 + 0.9) - 0.10, -0.20 + 0.36 * sin(t * 0.38 - 0.4));
    float2 cWave2  = float2(-0.26 * sin(t * 0.53 + 2.1) + 0.12, 0.22 + 0.34 * cos(t * 0.43 + 1.6));
    float2 cHigh   = float2(0.32 * sin(t * 0.61 + 2.8), -0.32 * cos(t * 0.49 + 0.7));

    float fShadow = smoothstep(0.95, 0.14, length((r - cShadow) * float2(0.92, 0.74))) *
        (0.55 + 0.45 * sin(r.x * 1.8 - r.y * 1.4 + t * 0.55));
    float fWave1 = smoothstep(0.84, 0.10, length((r - cWave1) * float2(0.88, 0.76))) *
        (0.50 + 0.50 * sin(r.y * 2.1 + r.x * 1.3 - t * 0.48));
    float fWave2 = smoothstep(0.78, 0.10, length((r - cWave2) * float2(0.78, 0.92))) *
        (0.50 + 0.50 * cos(r.x * 2.0 - r.y * 1.6 + t * 0.52));
    float fHigh = smoothstep(0.64, 0.08, length((r - cHigh) * float2(0.86, 0.84))) *
        smoothstep(-0.15, 0.85, sin(r.x * 2.6 + r.y * 2.1 - t * 0.66));

    float mShadow = smoothstep(0.12, 0.82, fShadow) * 0.78;
    float mWave1  = smoothstep(0.18, 0.86, fWave1) * 0.88;
    float mWave2  = smoothstep(0.20, 0.88, fWave2) * 0.84;
    float mHigh   = smoothstep(0.24, 0.92, fHigh) * 0.56;

    // Layer-by-layer compositing keeps 35-45% dark troughs intact instead of flat weighted average
    float3 col = uBaseDark;
    col = mix(col, uShadow, mShadow);
    col = mix(col, uColor1, mWave1);
    col = mix(col, uColor2, mWave2);
    col = mix(col, uHighlight, mHigh);

    // Gentle highlight knee protecting legibility without dulling saturated tones
    float luma = dot(col, float3(0.2126, 0.7152, 0.0722));
    if (luma > uMaxLuma && luma > 0.001) {
        float knee = uMaxLuma * 0.65;
        float excess = luma - knee;
        float head = max(uMaxLuma - knee, 0.08);
        float target = knee + head * (excess / (excess + head * 0.60));
        col *= (target / luma);
    }

    return half4(clamp(half3(col), half3(0.0), half3(1.0)), half(1.0));
}
"""

private fun buildTpdfMicroNoiseBitmap(size: Int = 128): Bitmap {
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        val row = y * size
        for (x in 0 until size) {
            var h1 = x * 374761393 + y * 668265263 + 0x1357 * 1442695041
            h1 = (h1 xor (h1 ushr 13)) * 1274126177
            h1 = h1 xor (h1 ushr 16)
            val u1 = (h1 and 0xFFFF) / 65536f

            var h2 = x * 668265263 + y * 374761393 + 0x2468 * 1442695041
            h2 = (h2 xor (h2 ushr 13)) * 1274126177
            h2 = h2 xor (h2 ushr 16)
            val u2 = (h2 and 0xFFFF) / 65536f

            val tpdf = u1 + u2 - 1f
            val v = (128f + tpdf * 127f).roundToInt().coerceIn(0, 255)
            pixels[row + x] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
    }
    bmp.setPixels(pixels, 0, size, 0, 0, size, size)
    return bmp
}

@Composable
internal fun AppleMusicCoverBackdrop(
    palette: LivingPaletteState,
    modifier: Modifier = Modifier,
    topScrimAlphaOverride: Float? = null,
    preferLightBackdrop: Boolean = false
) {
    val liquid = palette.appleLiquidColorStates
    val tState = palette.bgTimeSecondsState

    var shaderFailed by remember { mutableStateOf(false) }
    val runtimeShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(APPLE_MUSIC_LIQUID_AGSL) }.getOrNull()
        } else {
            null
        }
    }
    val shaderBrush = remember(runtimeShader) {
        runtimeShader?.let { ShaderBrush(it) }
    }
    // 1:1 native screen-resolution 128x128 tiled monochrome micro-noise breaking AMOLED banding without magnifying grain
    val ditherBrush = remember {
        runCatching {
            val tile = buildTpdfMicroNoiseBitmap(128)
            ShaderBrush(BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT))
        }.getOrNull()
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

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF050508))
    ) {
        val lowW = (maxWidth / 5f).coerceAtLeast(72.dp)
        val lowH = (maxHeight / 5f).coerceAtLeast(120.dp)

        // Render pure 5-color layered AGSL shader at renderScale = 1/5 and upscale smoothly on GPU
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
            val uBaseDark = liquid[0].value
            val uColor1 = liquid[1].value
            val uColor2 = liquid[2].value
            val uShadow = liquid[3].value
            val uHighlight = liquid[4].value
            val v = palette.vibrancyFloat.coerceIn(0f, 1f)
            val maxLuma = if (preferLightBackdrop) 0.86f else (0.64f + v * 0.14f).coerceIn(0.60f, 0.78f)

            val shader = if (!shaderFailed) runtimeShader else null
            val brush = if (!shaderFailed) shaderBrush else null

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null && brush != null) {
                val drawn = try {
                    shader.setFloatUniform("uResolution", w, h)
                    shader.setFloatUniform("uTime", t)
                    shader.setFloatUniform("uBaseDark", uBaseDark.red, uBaseDark.green, uBaseDark.blue)
                    shader.setFloatUniform("uShadow", uShadow.red, uShadow.green, uShadow.blue)
                    shader.setFloatUniform("uColor1", uColor1.red, uColor1.green, uColor1.blue)
                    shader.setFloatUniform("uColor2", uColor2.red, uColor2.green, uColor2.blue)
                    shader.setFloatUniform("uHighlight", uHighlight.red, uHighlight.green, uHighlight.blue)
                    shader.setFloatUniform("uMaxLuma", maxLuma)
                    drawRect(brush = brush)
                    true
                } catch (_: Throwable) {
                    shaderFailed = true
                    false
                }
                if (drawn) return@Canvas
            }

            // Smooth API < 33 layered Canvas fallback matching the 5-color AGSL composition
            val motion = computeAppleLiquidMotionFrame(t)
            drawRect(uBaseDark)
            val baseRadius = max(w, h) * 0.44f
            fun px(nx: Float) = w * (0.5f + nx * 0.36f)
            fun py(ny: Float) = h * (0.5f + ny * 0.36f)

            drawSoftCloud(Offset(px(motion.x3), py(motion.y3)), baseRadius * 1.12f, uShadow, 0.78f, 1.18f, 0.86f)
            drawSoftCloud(Offset(px(motion.x1), py(motion.y1)), baseRadius * 0.96f, uColor1, 0.86f, 1.22f, 0.86f)
            drawSoftCloud(Offset(px(motion.x2), py(motion.y2)), baseRadius * 0.90f, uColor2, 0.82f, 0.88f, 1.18f)
            drawSoftCloud(Offset(px(motion.x4), py(motion.y4)), baseRadius * 0.70f, uHighlight, 0.56f, 0.86f, 1.14f)
        }

        // Native 1:1 device-resolution TPDF micro-dither preventing OLED 8-bit banding without 5x noise blocks
        if (ditherBrush != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(brush = ditherBrush, alpha = 0.015f)
            }
        }

        // Edge-only top/bottom legibility anchor leaving center waves untouched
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

/**
 * Builds perceptual Oklab-interpolated stops from clean deep cover shadows to saturated accents
 * so transitions (especially crimson/red) never turn muddy brown in gamma sRGB.
 */
internal fun buildTonalOklabGradientStops(
    topDominant: Color,
    opposingAccent: Color,
    luminousEdge: Color,
    vibrancyFloat: Float
): List<Color> {
    val v = vibrancyFloat.coerceIn(0f, 1f)
    val domLch = ContrastGuard.rgbToOklch(topDominant.toRgb24())
    val oppLch = ContrastGuard.rgbToOklch(opposingAccent.toRgb24())
    val isMono = domLch.c < 0.03f && oppLch.c < 0.03f

    if (isMono) {
        return listOf(
            Color(0xFF07080B),
            Color(0xFF191C24),
            Color(0xFF323744),
            Color(0xFF151820),
            Color(0xFF06070A)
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

        val topDominant = ext[1].value
        val opposingAccent = ext[2].value
        val luminousEdge = clouds[2].value

        val oklabStops = buildTonalOklabGradientStops(
            topDominant = topDominant,
            opposingAccent = opposingAccent,
            luminousEdge = luminousEdge,
            vibrancyFloat = palette.vibrancyFloat
        )

        val startOffset = Offset(
            x = w * (0.14f + 0.16f * sin(phase)),
            y = h * (0.04f + 0.10f * cos(phase * 0.8f))
        )
        val endOffset = Offset(
            x = w * (0.88f - 0.16f * cos(phase * 0.9f)),
            y = h * (0.96f - 0.08f * sin(phase))
        )

        drawRect(
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.00f to oklabStops[0],
                    0.18f to oklabStops[1],
                    0.38f to oklabStops[2],
                    0.56f to oklabStops[3],
                    0.74f to oklabStops[4],
                    0.88f to oklabStops[5],
                    1.00f to oklabStops[6]
                ),
                start = startOffset,
                end = endOffset
            )
        )

        // Upper dominant soft radial wash preserving pure chromatic saturation
        drawSoftCloud(
            center = Offset(
                w * (0.34f + 0.22f * sin(phase)),
                h * (0.24f + 0.10f * cos(phase))
            ),
            radius = max(w, h) * 0.72f,
            color = oklabStops[2],
            alpha = (0.38f * intensity).coerceIn(0.16f, 0.58f),
            scaleX = 1.28f,
            scaleY = 0.92f
        )

        // Opposing diagonal bloom preserving clean hue contrast
        val counterBreath = 0.64f + 0.36f * ((sin(phase + 2.1f) + 1f) * 0.5f)
        drawSoftCloud(
            center = Offset(
                w * (0.68f - 0.24f * cos(phase)),
                h * (0.72f - 0.12f * sin(phase))
            ),
            radius = max(w, h) * 0.64f,
            color = oklabStops[4],
            alpha = (0.34f * intensity * counterBreath).coerceIn(0.14f, 0.54f),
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

