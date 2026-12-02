package com.clawdbridge.app.ui.components

import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Shader
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clawdbridge.app.model.NowPlayingData
import com.clawdbridge.app.state.BackgroundStyle
import com.clawdbridge.app.state.LyricsColorMode
import com.clawdbridge.app.state.LyricsCoverAccentTone
import com.clawdbridge.app.state.LyricsReadabilityGuard
import com.clawdbridge.app.state.PlayerBackgroundMode
import com.clawdbridge.app.state.PlayerStyleConfig
import com.clawdbridge.app.ui.theme.ContrastGuard
import com.clawdbridge.app.ui.theme.HairlineDivider
import com.clawdbridge.app.ui.theme.JetBrainsMonoFontFamily
import com.clawdbridge.app.ui.theme.LivingPaletteState
import com.clawdbridge.app.ui.theme.NestedSurface
import com.clawdbridge.app.ui.theme.SecondaryGlass
import com.clawdbridge.app.ui.theme.SemanticAmber
import com.clawdbridge.app.ui.theme.SpecularStroke
import com.clawdbridge.app.ui.theme.TextMuted
import com.clawdbridge.app.ui.theme.TextPrimary
import com.clawdbridge.app.ui.theme.TextSecondary
import com.clawdbridge.app.ui.theme.computeAdaptiveBackdropScrimAlpha
import com.clawdbridge.app.ui.theme.withTabularNumbers
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

enum class ReadabilityModificationKind {
    NONE,
    TONE_ADJUSTED,
    COLLAPSED_FOR_CONTRAST
}

@Immutable
data class ResolvedLyricsPalette(
    val colors: List<Color>,
    val isGradient: Boolean,
    val isDarkText: Boolean,
    val primaryColor: Color,
    val glowColor: Color,
    val glowAlphaMultiplier: Float,
    val backdropLightnessScore: Float,
    val glowColors: List<Color> = listOf(glowColor),
    val inactiveColor: Color = primaryColor,
    val inactiveMinAlpha: Float = 0.30f,
    val rawColors: List<Color> = colors,
    val isReadabilityModified: Boolean = false,
    val readabilityModificationKind: ReadabilityModificationKind = ReadabilityModificationKind.NONE
) {
    companion object {
        val DEFAULT_WHITE = ResolvedLyricsPalette(
            colors = listOf(Color.White),
            isGradient = false,
            isDarkText = false,
            primaryColor = Color.White,
            glowColor = Color.White,
            glowAlphaMultiplier = 1f,
            backdropLightnessScore = 0.18f,
            glowColors = listOf(Color.White),
            inactiveColor = Color.White,
            inactiveMinAlpha = 0.30f,
            rawColors = listOf(Color.White),
            isReadabilityModified = false,
            readabilityModificationKind = ReadabilityModificationKind.NONE
        )
    }
}

private val DEEP_OBSIDIAN_TEXT = Color(0xFF0C0C0E)

internal fun Color.toRgbInt(): Int {
    val r = (red * 255f).roundToInt().coerceIn(0, 255)
    val g = (green * 255f).roundToInt().coerceIn(0, 255)
    val b = (blue * 255f).roundToInt().coerceIn(0, 255)
    return (r shl 16) or (g shl 8) or b
}

internal fun Int.rgbToComposeColor(): Color = Color(
    red = ((this shr 16) and 0xFF) / 255f,
    green = ((this shr 8) and 0xFF) / 255f,
    blue = (this and 0xFF) / 255f,
    alpha = 1f
)

internal fun Color.toHex6(): String {
    val rgb = toRgbInt()
    return String.format(Locale.US, "#%06X", rgb and 0xFFFFFF)
}

internal fun relativeLuminance(color: Color): Float {
    return (0.2126f * color.red + 0.7152f * color.green + 0.0722f * color.blue).coerceIn(0f, 1f)
}

private fun srgbChannelToLinear(c: Float): Float {
    val v = c.coerceIn(0f, 1f)
    return if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
}

internal fun wcagRelativeLuminance(color: Color): Float {
    val r = srgbChannelToLinear(color.red)
    val g = srgbChannelToLinear(color.green)
    val b = srgbChannelToLinear(color.blue)
    return (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)
}

internal fun computeWcagContrastRatio(c1: Color, c2: Color): Float {
    val l1 = wcagRelativeLuminance(c1)
    val l2 = wcagRelativeLuminance(c2)
    val lighter = max(l1, l2)
    val darker = min(l1, l2)
    return ((lighter + 0.05f) / (darker + 0.05f)).coerceIn(1f, 21f)
}

private fun alphaBlendOver(fg: Color, alpha: Float, bg: Color): Color {
    val a = alpha.coerceIn(0f, 1f)
    return Color(
        red = bg.red * (1f - a) + fg.red * a,
        green = bg.green * (1f - a) + fg.green * a,
        blue = bg.blue * (1f - a) + fg.blue * a,
        alpha = 1f
    )
}

private fun estimateActiveBackdropColors(
    backgroundMode: PlayerBackgroundMode,
    backgroundStyle: BackgroundStyle,
    hasMedia: Boolean,
    prefersDarkText: Boolean,
    dot1: Color,
    dot2: Color,
    dot3: Color,
    backdropMeanLuminance: Float,
    backdropPeakLuminance: Float,
    paletteHexes: List<String>,
    appleLiquidPalette: List<Color>,
    meshSilkPalette: List<Color>,
    gridNinePalette: List<Color>,
    tonalStops: List<Color>,
    cloudPalette: List<Color>
): List<Color> {
    if (!hasMedia) {
        return listOf(Color(0xFF0A0D14), Color(0xFF141824))
    }
    if (backgroundMode == PlayerBackgroundMode.SOLID) {
        return listOf(lerp(Color(0xFF06080C), dot1, 0.38f), Color(0xFF07090E))
    }
    if (backgroundMode == PlayerBackgroundMode.GRADIENT && backgroundStyle == BackgroundStyle.PURE_BLACK) {
        return listOf(Color(0xFF040507), Color(0xFF090B10))
    }

    val rawSamples = when {
        backgroundMode == PlayerBackgroundMode.BLUR -> {
            val coverCols = paletteHexes.mapNotNull { hex ->
                val rgb = ContrastGuard.parseHexRgb(hex, -1)
                if (rgb == -1) null else rgb.rgbToComposeColor()
            }
            (cloudPalette + coverCols + listOf(dot1, dot2, dot3)).distinctBy { it.toRgbInt() }
        }
        backgroundStyle == BackgroundStyle.APPLE_MUSIC -> {
            val limit = if (prefersDarkText) 5 else 4
            (appleLiquidPalette.drop(1).take(limit - 1) + listOf(dot1, dot2)).distinctBy { it.toRgbInt() }
        }
        backgroundStyle == BackgroundStyle.MESH_SILK -> {
            val limit = if (prefersDarkText) 5 else 4
            val gridPick = if (prefersDarkText) gridNinePalette.take(6) else gridNinePalette.take(3)
            (meshSilkPalette.drop(1).take(limit - 1) + gridPick + listOf(dot1, dot2)).distinctBy { it.toRgbInt() }
        }
        backgroundStyle == BackgroundStyle.TONAL -> {
            (tonalStops.drop(1).take(4) + listOf(dot1, dot2, dot3)).distinctBy { it.toRgbInt() }
        }
        else -> listOf(dot1, dot2, dot3)
    }.ifEmpty { listOf(dot1, dot2, dot3) }

    // Effective scrim darkening in lyrics mode: minimal when dark text is active, ~28% otherwise
    val effectiveScrim = if (prefersDarkText) 0.08f else 0.28f
    val scrimmed = rawSamples.map { lerp(it, Color(0xFF06080C), effectiveScrim) }

    val meanC = lerp(
        Color(backdropMeanLuminance.coerceIn(0f, 1f), backdropMeanLuminance.coerceIn(0f, 1f), backdropMeanLuminance.coerceIn(0f, 1f)),
        Color(0xFF06080C),
        effectiveScrim
    )
    return if (prefersDarkText || backdropMeanLuminance >= 0.42f) {
        val peakC = lerp(
            Color(backdropPeakLuminance.coerceIn(0f, 1f), backdropPeakLuminance.coerceIn(0f, 1f), backdropPeakLuminance.coerceIn(0f, 1f)),
            Color(0xFF06080C),
            effectiveScrim * 0.7f
        )
        (scrimmed + listOf(meanC, peakC)).take(10)
    } else {
        (scrimmed + listOf(meanC)).take(8)
    }
}

private fun ensureContrastOklch(
    candidate: Color,
    backdropSamples: List<Color>,
    minContrast: Float,
    preferDark: Boolean,
    allowPolarityFlip: Boolean = true
): Color {
    if (backdropSamples.isEmpty()) return candidate
    fun worstWcag(c: Color): Float = backdropSamples.minOf { bg -> computeWcagContrastRatio(c, bg) }

    if (worstWcag(candidate) >= minContrast) return candidate

    val lch = ContrastGuard.rgbToOklch(candidate.toRgbInt())
    val baseChroma = lch.c

    // 1. Search dark direction (preserving real hue while deepening luminance toward #0C0C0E)
    var bestPassingDark: Color? = null
    var bestDarkAny: Color = DEEP_OBSIDIAN_TEXT
    var bestDarkWcag = worstWcag(DEEP_OBSIDIAN_TEXT)
    val startDarkL = min(lch.l, 0.42f)
    for (step in 0..14) {
        val t = step / 14f
        val tryL = (startDarkL * (1f - t) + 0.06f * t).coerceIn(0.06f, 0.45f)
        val chromaScale = if (tryL < 0.24f) ((tryL - 0.06f) / 0.18f).coerceIn(0.15f, 1f) else 1f
        val c = if (step == 14) {
            DEEP_OBSIDIAN_TEXT
        } else {
            ContrastGuard.oklchToRgb(tryL, baseChroma * chromaScale, lch.h).rgbToComposeColor()
        }
        val wcag = worstWcag(c)
        if (wcag >= minContrast && bestPassingDark == null) {
            bestPassingDark = c
            break
        }
        if (wcag > bestDarkWcag) {
            bestDarkWcag = wcag
            bestDarkAny = c
        }
    }

    // 2. Search bright direction (preserving real hue while lifting OKLCH lightness toward crisp light tint / white)
    var bestPassingLight: Color? = null
    var bestLightAny: Color = Color.White
    var bestLightWcag = worstWcag(Color.White)
    val startLightL = max(lch.l, 0.56f)
    for (step in 0..14) {
        val t = step / 14f
        val tryL = (startLightL + (0.985f - startLightL) * t).coerceIn(0.52f, 0.99f)
        val chromaScale = if (tryL > 0.80f) (1f - (tryL - 0.80f) / 0.20f).coerceIn(0.12f, 1f) else 1.05f
        val c = if (step == 14) {
            Color.White
        } else {
            ContrastGuard.oklchToRgb(tryL, (baseChroma * chromaScale).coerceAtMost(0.32f), lch.h).rgbToComposeColor()
        }
        val wcag = worstWcag(c)
        if (wcag >= minContrast && bestPassingLight == null) {
            bestPassingLight = c
            break
        }
        if (wcag > bestLightWcag) {
            bestLightWcag = wcag
            bestLightAny = c
        }
    }

    return if (preferDark) {
        when {
            bestPassingDark != null -> bestPassingDark
            allowPolarityFlip && bestPassingLight != null -> bestPassingLight
            !allowPolarityFlip || bestDarkWcag >= bestLightWcag -> bestDarkAny
            else -> bestLightAny
        }
    } else {
        when {
            bestPassingLight != null -> bestPassingLight
            allowPolarityFlip && bestPassingDark != null && bestLightWcag < 2.6f -> bestPassingDark
            else -> bestLightAny
        }
    }
}

private fun boostNeonGlowColor(color: Color): Color {
    val lch = ContrastGuard.rgbToOklch(color.toRgbInt())
    if (lch.c < 0.03f) {
        val liftedL = max(lch.l, 0.84f).coerceAtMost(0.98f)
        return ContrastGuard.oklchToRgb(liftedL, lch.c, lch.h).rgbToComposeColor()
    }
    // Pure neon boost in OKLCH without mixing white haze
    val targetL = (lch.l + 0.08f).coerceIn(0.60f, 0.88f)
    val targetC = (lch.c * 1.18f).coerceIn(0.10f, 0.37f)
    return ContrastGuard.oklchToRgb(targetL, targetC, lch.h).rgbToComposeColor()
}

private fun classifyReadabilityModification(
    adaptiveContrast: Boolean,
    rawColors: List<Color>,
    adjustedColors: List<Color>,
    isDarkResult: Boolean
): ReadabilityModificationKind {
    if (!adaptiveContrast || rawColors.isEmpty() || adjustedColors.isEmpty()) {
        return ReadabilityModificationKind.NONE
    }
    var anyPerceptibleShift = false
    var hadSaturatedOrLightRaw = false
    for (i in rawColors.indices) {
        val raw = rawColors[i]
        val adj = adjustedColors.getOrElse(i) { adjustedColors.last() }
        val rawLch = ContrastGuard.rgbToOklch(raw.toRgbInt())
        val adjLch = ContrastGuard.rgbToOklch(adj.toRgbInt())
        if (rawLch.c >= 0.08f || relativeLuminance(raw) >= 0.25f) {
            hadSaturatedOrLightRaw = true
        }
        val dL = abs(rawLch.l - adjLch.l)
        val dC = abs(rawLch.c - adjLch.c)
        val dRgb = max(abs(raw.red - adj.red), max(abs(raw.green - adj.green), abs(raw.blue - adj.blue)))
        if (dL > 0.045f || dC > 0.035f || dRgb > 0.08f) {
            anyPerceptibleShift = true
        }
    }
    if (!anyPerceptibleShift) return ReadabilityModificationKind.NONE

    if (rawColors.size >= 2) {
        fun maxPairSpread(list: List<Color>): Float {
            var best = 0f
            for (a in list.indices) {
                for (b in a + 1 until list.size) {
                    val ca = list[a]
                    val cb = list[b]
                    val delta = abs(ca.red - cb.red) + abs(ca.green - cb.green) + abs(ca.blue - cb.blue)
                    if (delta > best) best = delta
                }
            }
            return best
        }
        val rawSpread = maxPairSpread(rawColors)
        val adjSpread = maxPairSpread(adjustedColors)
        val rawAvgLum = rawColors.map { relativeLuminance(it) }.average().toFloat()
        val collapsedSpread = rawSpread >= 0.18f && adjSpread < rawSpread * 0.42f
        val flippedToDark = isDarkResult && hadSaturatedOrLightRaw && rawAvgLum > 0.22f
        val washedToWhite = adjustedColors.all {
            relativeLuminance(it) > 0.85f && ContrastGuard.rgbToOklch(it.toRgbInt()).c < 0.045f
        } && rawColors.any { ContrastGuard.rgbToOklch(it.toRgbInt()).c >= 0.09f }
        if (collapsedSpread || flippedToDark || washedToWhite) {
            return ReadabilityModificationKind.COLLAPSED_FOR_CONTRAST
        }
    } else {
        val raw = rawColors.first()
        val adj = adjustedColors.first()
        val rawLum = relativeLuminance(raw)
        val adjLum = relativeLuminance(adj)
        val rawC = ContrastGuard.rgbToOklch(raw.toRgbInt()).c
        val adjC = ContrastGuard.rgbToOklch(adj.toRgbInt()).c
        val flippedPolarity = (rawLum >= 0.25f && adjLum < 0.10f) || (rawLum < 0.14f && adjLum > 0.72f)
        val desaturatedNeon = rawC >= 0.10f && adjC < 0.045f
        if (flippedPolarity || desaturatedNeon) {
            return ReadabilityModificationKind.COLLAPSED_FOR_CONTRAST
        }
    }
    return ReadabilityModificationKind.TONE_ADJUSTED
}

/**
 * Computes perceptual brightness score [0f..1f] taking into account both WCAG luminance
 * and bright/warm-red saturation (so bright light covers AND vivid red/red-black covers
 * respond predictably to the dark-text threshold slider).
 */
internal fun computeCoverBrightnessScore(
    hasMedia: Boolean,
    backgroundMode: PlayerBackgroundMode,
    backgroundStyle: BackgroundStyle,
    meanLuminance: Float,
    brightFraction: Float,
    peakLuminance: Float,
    paletteHexes: List<String>
): Float {
    if (!hasMedia) return 0.12f
    if (backgroundMode == PlayerBackgroundMode.SOLID) return 0.10f
    if (backgroundMode == PlayerBackgroundMode.GRADIENT && backgroundStyle == BackgroundStyle.PURE_BLACK) {
        return 0.06f
    }

    val texScore = (0.52f * meanLuminance + 0.33f * brightFraction + 0.15f * peakLuminance).coerceIn(0f, 1f)
    val paletteScore = if (paletteHexes.isEmpty()) {
        texScore
    } else {
        var sum = 0f
        var count = 0
        for (hex in paletteHexes) {
            val rgb = ContrastGuard.parseHexRgb(hex, -1)
            if (rgb == -1) continue
            val r = ((rgb shr 16) and 0xFF) / 255f
            val g = ((rgb shr 8) and 0xFF) / 255f
            val b = (rgb and 0xFF) / 255f
            val wcagL = 0.2126f * r + 0.7152f * g + 0.0722f * b
            val maxC = max(r, max(g, b))
            val rednessBoost = if (r > 0.48f && r > g * 1.40f && r > b * 1.40f) {
                (r - max(g, b)) * 0.28f
            } else {
                0f
            }
            val perceptual = (0.60f * wcagL + 0.40f * maxC + rednessBoost).coerceIn(0f, 1f)
            sum += perceptual
            count++
        }
        if (count > 0) (sum / count.toFloat()).coerceIn(0f, 1f) else texScore
    }

    return max(texScore, texScore * 0.52f + paletteScore * 0.48f).coerceIn(0f, 1f)
}

internal fun describeActiveBackdropName(
    backgroundMode: PlayerBackgroundMode,
    backgroundStyle: BackgroundStyle
): String = when (backgroundMode) {
    PlayerBackgroundMode.BLUR -> PlayerBackgroundMode.BLUR.label
    PlayerBackgroundMode.SOLID -> PlayerBackgroundMode.SOLID.label
    PlayerBackgroundMode.GRADIENT -> backgroundStyle.label
}

internal fun selectTextGradientStopsForActiveBackdrop(
    backgroundMode: PlayerBackgroundMode,
    backgroundStyle: BackgroundStyle,
    hasMedia: Boolean,
    playerAccent: Color,
    dot1: Color,
    dot2: Color,
    dot3: Color,
    appleLiquidPalette: List<Color> = emptyList(),
    meshSilkPalette: List<Color> = emptyList(),
    gridNinePalette: List<Color> = emptyList(),
    tonalStops: List<Color> = emptyList(),
    cloudPalette: List<Color> = emptyList()
): List<Color> {
    fun pickRichestZoneColor(zone: List<Color>, fallback: Color): Color {
        if (zone.isEmpty()) return fallback
        val visible = zone.filter { relativeLuminance(it) >= 0.05f }
        val pool = visible.ifEmpty { zone }
        return pool.maxByOrNull { c ->
            val lch = ContrastGuard.rgbToOklch(c.toRgbInt())
            lch.c * 2.1f + relativeLuminance(c) * 0.45f
        } ?: fallback
    }

    fun ensureThreeDistinctStops(candidates: List<Color>, accentFallback: Color): List<Color> {
        val unique = candidates.distinctBy { it.toRgbInt() }
        return when {
            unique.size >= 3 -> unique.take(3)
            unique.size == 2 -> listOf(unique[0], unique[1], lerp(unique[0], accentFallback, 0.55f))
            else -> {
                val base = unique.firstOrNull() ?: accentFallback
                val hsl = ContrastGuard.rgbToHsl(base.toRgbInt())
                if (hsl.s < 0.08f) {
                    listOf(Color(0xFFFFFFFF), Color(0xFFD1D5DB), Color(0xFF94A3B8))
                } else {
                    listOf(
                        base,
                        ContrastGuard.hslToRgb(hsl.h, hsl.s.coerceIn(0.45f, 0.90f), 0.78f).rgbToComposeColor(),
                        ContrastGuard.hslToRgb(hsl.h, hsl.s.coerceIn(0.42f, 0.88f), 0.56f).rgbToComposeColor()
                    )
                }
            }
        }
    }

    if (backgroundMode == PlayerBackgroundMode.SOLID) {
        return if (!hasMedia) {
            listOf(Color(0xFF34D399), Color(0xFF6EE7B7), Color(0xFF10B981))
        } else {
            val base = dot1
            val hsl = ContrastGuard.rgbToHsl(base.toRgbInt())
            if (hsl.s < 0.08f) {
                listOf(Color(0xFFFFFFFF), Color(0xFFE5E7EB), Color(0xFFCBD5E1))
            } else {
                listOf(
                    base,
                    lerp(playerAccent, Color.White, 0.36f),
                    ContrastGuard.hslToRgb(hsl.h, (hsl.s * 0.92f).coerceIn(0.40f, 0.90f), 0.60f).rgbToComposeColor()
                )
            }
        }
    }

    val effectiveStyle = if (backgroundMode == PlayerBackgroundMode.BLUR) {
        BackgroundStyle.BLUR
    } else {
        backgroundStyle
    }

    return when (effectiveStyle) {
        BackgroundStyle.PURE_BLACK -> {
            // Pure obsidian background has no colored gradient -> sleek silver-pearl gradient on black
            listOf(Color(0xFFFFFFFF), Color(0xFFD8DEE9), Color(0xFF94A3B8))
        }

        BackgroundStyle.APPLE_MUSIC -> {
            val raw = if (appleLiquidPalette.size >= 5) {
                listOf(appleLiquidPalette[1], appleLiquidPalette[4], appleLiquidPalette[2])
            } else if (!hasMedia) {
                listOf(Color(0xFF145E52), Color(0xFF5644B8), Color(0xFF25488E))
            } else {
                listOf(dot1, lerp(playerAccent, Color.White, 0.25f), dot2)
            }
            ensureThreeDistinctStops(raw, playerAccent)
        }

        BackgroundStyle.MESH_SILK -> {
            val silkDom = meshSilkPalette.getOrElse(1) { dot1 }
            val silkSec = meshSilkPalette.getOrElse(2) { dot2 }
            val silkHi = meshSilkPalette.getOrElse(4) { playerAccent }
            val raw = if (gridNinePalette.size >= 9) {
                val top = pickRichestZoneColor(gridNinePalette.take(3), silkDom)
                val mid = pickRichestZoneColor(
                    listOf(silkHi, gridNinePalette[4], gridNinePalette[3], gridNinePalette[5]),
                    silkHi
                )
                val bot = pickRichestZoneColor(
                    gridNinePalette.drop(6).take(3) + listOf(silkSec),
                    silkSec
                )
                listOf(top, mid, bot)
            } else if (meshSilkPalette.size >= 5) {
                listOf(silkDom, silkHi, silkSec)
            } else if (!hasMedia) {
                listOf(Color(0xFF1A7365), Color(0xFF6B52C8), Color(0xFF2B529E))
            } else {
                listOf(dot1, dot3, dot2)
            }
            ensureThreeDistinctStops(raw, silkHi)
        }

        BackgroundStyle.TONAL -> {
            val raw = when {
                tonalStops.size >= 7 -> listOf(tonalStops[2], tonalStops[4], tonalStops[6])
                tonalStops.size >= 5 -> listOf(tonalStops[1], tonalStops[2], tonalStops[3])
                !hasMedia -> listOf(Color(0xFF144B43), Color(0xFF214A88), Color(0xFF251E4C))
                else -> listOf(dot1, lerp(dot1, dot3, 0.5f), dot3)
            }
            ensureThreeDistinctStops(raw, playerAccent)
        }

        BackgroundStyle.BLUR -> {
            val raw = if (hasMedia) {
                listOf(dot1, dot2, dot3)
            } else if (cloudPalette.size >= 4) {
                listOf(cloudPalette[0], cloudPalette[1], cloudPalette[3])
            } else {
                listOf(Color(0xFF34D399), Color(0xFF60A5FA), Color(0xFFC084FC))
            }
            ensureThreeDistinctStops(raw, playerAccent)
        }
    }
}

internal fun resolveLyricsPalette(
    styleConfig: PlayerStyleConfig,
    hasMedia: Boolean,
    accentColorHex: String,
    accentColorsHex: List<String>,
    extendedColorsHex: List<String>,
    playerAccent: Color,
    dot1: Color,
    dot2: Color,
    dot3: Color,
    backgroundStyle: BackgroundStyle,
    backdropMeanLuminance: Float,
    backdropBrightFraction: Float,
    backdropPeakLuminance: Float,
    appleLiquidPalette: List<Color> = emptyList(),
    meshSilkPalette: List<Color> = emptyList(),
    gridNinePalette: List<Color> = emptyList(),
    tonalStops: List<Color> = emptyList(),
    cloudPalette: List<Color> = emptyList()
): ResolvedLyricsPalette {
    val paletteHexes = buildList {
        addAll(extendedColorsHex)
        addAll(accentColorsHex)
        if (accentColorHex.isNotBlank()) add(accentColorHex)
    }.distinct()

    val lightnessScore = computeCoverBrightnessScore(
        hasMedia = hasMedia,
        backgroundMode = styleConfig.backgroundMode,
        backgroundStyle = backgroundStyle,
        meanLuminance = backdropMeanLuminance,
        brightFraction = backdropBrightFraction,
        peakLuminance = backdropPeakLuminance,
        paletteHexes = paletteHexes
    )
    val threshold = styleConfig.lyricsDarkTextThreshold.coerceIn(0.15f, 0.85f)
    val prefersDarkOnBackdrop = lightnessScore >= threshold
    val effectiveGuard = if (!styleConfig.lyricsAdaptiveContrastEnabled &&
        styleConfig.lyricsReadabilityGuard == LyricsReadabilityGuard.AUTO
    ) {
        LyricsReadabilityGuard.OFF
    } else {
        styleConfig.lyricsReadabilityGuard
    }
    val adaptiveContrast = effectiveGuard != LyricsReadabilityGuard.OFF
    val targetWcagContrast = when (effectiveGuard) {
        LyricsReadabilityGuard.AUTO -> 4.5f
        LyricsReadabilityGuard.SOFT -> 3.2f
        LyricsReadabilityGuard.OFF -> 1.0f
    }

    val backdropSamples = rememberBackdropSamplesForResolution(
        backgroundMode = styleConfig.backgroundMode,
        backgroundStyle = backgroundStyle,
        hasMedia = hasMedia,
        prefersDarkText = prefersDarkOnBackdrop,
        dot1 = dot1,
        dot2 = dot2,
        dot3 = dot3,
        backdropMeanLuminance = backdropMeanLuminance,
        backdropPeakLuminance = backdropPeakLuminance,
        paletteHexes = paletteHexes,
        appleLiquidPalette = appleLiquidPalette,
        meshSilkPalette = meshSilkPalette,
        gridNinePalette = gridNinePalette,
        tonalStops = tonalStops,
        cloudPalette = cloudPalette
    )

    fun buildGlowPalette(colors: List<Color>, isDark: Boolean): Triple<List<Color>, Color, Float> {
        return if (isDark) {
            // Crisp subtle ambient rim tinted softly to backdrop average — zero dirty white haze behind black letters
            val avgBg = if (backdropSamples.isNotEmpty()) {
                val r = backdropSamples.map { it.red }.average().toFloat()
                val g = backdropSamples.map { it.green }.average().toFloat()
                val b = backdropSamples.map { it.blue }.average().toFloat()
                Color(r, g, b, 1f)
            } else {
                Color(0xFFE5E7EB)
            }
            val cleanRim = lerp(avgBg, Color(0xFFF8FAFC), 0.16f)
            Triple(listOf(cleanRim), cleanRim, 0.16f)
        } else {
            val isPureWhitePalette = colors.all {
                it.red > 0.94f && it.green > 0.94f && it.blue > 0.94f
            }
            if (isPureWhitePalette) {
                Triple(listOf(Color.White), Color.White, 1.0f)
            } else {
                val neonStops = colors.map(::boostNeonGlowColor)
                Triple(neonStops, neonStops.first(), 0.92f)
            }
        }
    }

    fun guardColorForBackdrop(
        raw: Color,
        forceDark: Boolean? = null,
        allowPolarityFlip: Boolean = true
    ): Color {
        if (!adaptiveContrast) return raw
        val targetDark = forceDark ?: prefersDarkOnBackdrop
        val minReq = if (forceDark == null) targetWcagContrast else targetWcagContrast
        return ensureContrastOklch(
            candidate = raw,
            backdropSamples = backdropSamples,
            minContrast = minReq,
            preferDark = targetDark,
            allowPolarityFlip = allowPolarityFlip
        )
    }

    fun computeInactiveReadability(
        activeColors: List<Color>,
        isDark: Boolean
    ): Pair<Color, Float> {
        val baseCandidate = activeColors.maxByOrNull { c ->
            backdropSamples.minOfOrNull { bg -> computeWcagContrastRatio(c, bg) } ?: 4.5f
        } ?: activeColors.firstOrNull() ?: Color.White

        if (!adaptiveContrast) {
            return baseCandidate to 0.30f
        }

        // Preserve active text polarity: never flip inactive lines to Color.White when active text is dark
        val guardedInactive = ensureContrastOklch(
            candidate = baseCandidate,
            backdropSamples = backdropSamples,
            minContrast = if (effectiveGuard == LyricsReadabilityGuard.AUTO) 4.5f else 3.2f,
            preferDark = isDark,
            allowPolarityFlip = false
        )
        val minBlendedTarget = if (effectiveGuard == LyricsReadabilityGuard.AUTO) 2.30f else 1.85f
        val maxFloorAlpha = if (effectiveGuard == LyricsReadabilityGuard.AUTO) 0.58f else 0.46f
        var floorAlpha = 0.30f
        while (floorAlpha < maxFloorAlpha) {
            val worstBlended = backdropSamples.minOfOrNull { bg ->
                computeWcagContrastRatio(alphaBlendOver(guardedInactive, floorAlpha, bg), bg)
            } ?: 4.5f
            if (worstBlended >= minBlendedTarget) break
            floorAlpha = (floorAlpha + 0.06f).coerceAtMost(maxFloorAlpha)
        }
        return guardedInactive to floorAlpha
    }

    return when (styleConfig.lyricsColorMode) {
        LyricsColorMode.WHITE -> {
            // Classic White stays pure white on active lines; only lift inactive alpha floor if backdrop is very bright/vivid
            val whiteInactiveAlpha = if (!adaptiveContrast) {
                0.30f
            } else {
                var a = 0.30f
                val maxA = if (effectiveGuard == LyricsReadabilityGuard.AUTO) 0.52f else 0.42f
                while (a < maxA) {
                    val worst = backdropSamples.minOfOrNull { bg ->
                        computeWcagContrastRatio(alphaBlendOver(Color.White, a, bg), bg)
                    } ?: 4.5f
                    if (worst >= 2.0f) break
                    a = (a + 0.06f).coerceAtMost(maxA)
                }
                a
            }
            ResolvedLyricsPalette(
                colors = listOf(Color.White),
                isGradient = false,
                isDarkText = false,
                primaryColor = Color.White,
                glowColor = Color.White,
                glowAlphaMultiplier = 1f,
                backdropLightnessScore = lightnessScore,
                glowColors = listOf(Color.White),
                inactiveColor = Color.White,
                inactiveMinAlpha = whiteInactiveAlpha
            )
        }

        LyricsColorMode.AUTO_CONTRAST -> {
            val initialColor = if (prefersDarkOnBackdrop) DEEP_OBSIDIAN_TEXT else Color.White
            val textColor = if (adaptiveContrast) {
                val darkWcag = backdropSamples.minOfOrNull { computeWcagContrastRatio(DEEP_OBSIDIAN_TEXT, it) } ?: 12f
                val whiteWcag = backdropSamples.minOfOrNull { computeWcagContrastRatio(Color.White, it) } ?: 12f
                val chosen = initialColor
                val chosenWcag = if (chosen == DEEP_OBSIDIAN_TEXT) darkWcag else whiteWcag
                when {
                    chosenWcag >= targetWcagContrast -> chosen
                    darkWcag > whiteWcag -> DEEP_OBSIDIAN_TEXT
                    else -> Color.White
                }
            } else {
                initialColor
            }
            val useDark = relativeLuminance(textColor) < 0.30f
            val (glowCols, glowCol, glowMul) = buildGlowPalette(listOf(textColor), useDark)
            val (inactiveCol, inactiveFloor) = computeInactiveReadability(listOf(textColor), useDark)
            ResolvedLyricsPalette(
                colors = listOf(textColor),
                isGradient = false,
                isDarkText = useDark,
                primaryColor = textColor,
                glowColor = glowCol,
                glowAlphaMultiplier = glowMul,
                backdropLightnessScore = lightnessScore,
                glowColors = glowCols,
                inactiveColor = inactiveCol,
                inactiveMinAlpha = inactiveFloor
            )
        }

        LyricsColorMode.COVER_ACCENT -> {
            val coverCandidates = if (hasMedia && paletteHexes.isNotEmpty()) {
                paletteHexes.map { hex ->
                    ContrastGuard.parseHexRgb(hex, 0xE5E5E5).rgbToComposeColor()
                }
            } else {
                listOf(playerAccent, dot1, dot2, dot3)
            }

            val darkCandidate = coverCandidates.minByOrNull { relativeLuminance(it) }
                ?.let { cand ->
                    val hsl = ContrastGuard.rgbToHsl(cand.toRgbInt())
                    if (hsl.l <= 0.28f) {
                        cand
                    } else {
                        ContrastGuard.hslToRgb(hsl.h, hsl.s.coerceAtMost(0.45f), 0.10f).rgbToComposeColor()
                    }
                } ?: DEEP_OBSIDIAN_TEXT

            val vibrantCandidate = (listOf(playerAccent) + coverCandidates).maxByOrNull { c ->
                val hsl = ContrastGuard.rgbToHsl(c.toRgbInt())
                val wcagBonus = if (adaptiveContrast) {
                    (backdropSamples.minOfOrNull { computeWcagContrastRatio(c, it) } ?: 4.5f).coerceAtMost(6f) * 0.18f
                } else {
                    0f
                }
                hsl.s * 1.35f + (1f - abs(hsl.l - 0.62f)) * 0.45f + wcagBonus
            } ?: playerAccent

            val rawBase = when (styleConfig.lyricsCoverAccentTone) {
                LyricsCoverAccentTone.DARK -> darkCandidate
                LyricsCoverAccentTone.VIBRANT -> vibrantCandidate
                LyricsCoverAccentTone.AUTO -> if (prefersDarkOnBackdrop) darkCandidate else vibrantCandidate
            }
            val chosenRaw = when (styleConfig.lyricsCoverAccentTone) {
                LyricsCoverAccentTone.DARK -> {
                    if (adaptiveContrast) {
                        guardColorForBackdrop(darkCandidate, forceDark = true, allowPolarityFlip = false)
                    } else {
                        darkCandidate
                    }
                }
                LyricsCoverAccentTone.VIBRANT -> {
                    guardColorForBackdrop(vibrantCandidate, forceDark = prefersDarkOnBackdrop)
                }
                LyricsCoverAccentTone.AUTO -> {
                    val base = if (prefersDarkOnBackdrop) darkCandidate else vibrantCandidate
                    guardColorForBackdrop(base, forceDark = prefersDarkOnBackdrop)
                }
            }
            val isDark = relativeLuminance(chosenRaw) < 0.28f
            val (glowCols, glowCol, glowMul) = buildGlowPalette(listOf(chosenRaw), isDark)
            val (inactiveCol, inactiveFloor) = computeInactiveReadability(listOf(chosenRaw), isDark)
            val modKind = classifyReadabilityModification(
                adaptiveContrast = adaptiveContrast,
                rawColors = listOf(rawBase),
                adjustedColors = listOf(chosenRaw),
                isDarkResult = isDark
            )
            ResolvedLyricsPalette(
                colors = listOf(chosenRaw),
                isGradient = false,
                isDarkText = isDark,
                primaryColor = chosenRaw,
                glowColor = glowCol,
                glowAlphaMultiplier = glowMul,
                backdropLightnessScore = lightnessScore,
                glowColors = glowCols,
                inactiveColor = inactiveCol,
                inactiveMinAlpha = inactiveFloor,
                rawColors = listOf(rawBase),
                isReadabilityModified = modKind != ReadabilityModificationKind.NONE,
                readabilityModificationKind = modKind
            )
        }

        LyricsColorMode.COVER_GRADIENT -> {
            val rawStops = selectTextGradientStopsForActiveBackdrop(
                backgroundMode = styleConfig.backgroundMode,
                backgroundStyle = backgroundStyle,
                hasMedia = hasMedia,
                playerAccent = playerAccent,
                dot1 = dot1,
                dot2 = dot2,
                dot3 = dot3,
                appleLiquidPalette = appleLiquidPalette,
                meshSilkPalette = meshSilkPalette,
                gridNinePalette = gridNinePalette,
                tonalStops = tonalStops,
                cloudPalette = cloudPalette
            )

            val isPureBlackGradient = styleConfig.backgroundMode == PlayerBackgroundMode.GRADIENT &&
                backgroundStyle == BackgroundStyle.PURE_BLACK
            val gradWcagTarget = if (effectiveGuard == LyricsReadabilityGuard.AUTO) 3.4f else 2.8f
            val adjustedStops = rawStops.map { stop ->
                when {
                    isPureBlackGradient -> stop
                    !adaptiveContrast -> stop
                    prefersDarkOnBackdrop -> {
                        val darkBase = ContrastGuard.oklchToRgb(0.24f, 0.14f, ContrastGuard.rgbToOklch(stop.toRgbInt()).h).rgbToComposeColor()
                        ensureContrastOklch(
                            candidate = darkBase,
                            backdropSamples = backdropSamples,
                            minContrast = gradWcagTarget,
                            preferDark = true,
                            allowPolarityFlip = false
                        )
                    }
                    else -> {
                        val liftedBase = ContrastGuard.oklchToRgb(
                            l = max(0.70f, ContrastGuard.rgbToOklch(stop.toRgbInt()).l),
                            c = ContrastGuard.rgbToOklch(stop.toRgbInt()).c,
                            h = ContrastGuard.rgbToOklch(stop.toRgbInt()).h
                        ).rgbToComposeColor()
                        ensureContrastOklch(
                            candidate = liftedBase,
                            backdropSamples = backdropSamples,
                            minContrast = gradWcagTarget,
                            preferDark = false,
                            allowPolarityFlip = false
                        )
                    }
                }
            }
            val avgLum = adjustedStops.map { relativeLuminance(it) }.average().toFloat()
            val isDark = avgLum < 0.28f
            val primary = adjustedStops.first()
            val (glowCols, glowCol, glowMul) = buildGlowPalette(adjustedStops, isDark)
            val (inactiveCol, inactiveFloor) = computeInactiveReadability(adjustedStops, isDark)
            val modKind = if (isPureBlackGradient) {
                ReadabilityModificationKind.NONE
            } else {
                classifyReadabilityModification(
                    adaptiveContrast = adaptiveContrast,
                    rawColors = rawStops,
                    adjustedColors = adjustedStops,
                    isDarkResult = isDark
                )
            }
            ResolvedLyricsPalette(
                colors = adjustedStops,
                isGradient = true,
                isDarkText = isDark,
                primaryColor = primary,
                glowColor = glowCol,
                glowAlphaMultiplier = glowMul,
                backdropLightnessScore = lightnessScore,
                glowColors = glowCols,
                inactiveColor = inactiveCol,
                inactiveMinAlpha = inactiveFloor,
                rawColors = rawStops,
                isReadabilityModified = modKind != ReadabilityModificationKind.NONE,
                readabilityModificationKind = modKind
            )
        }

        LyricsColorMode.CUSTOM -> {
            val parsedStops = styleConfig.lyricsCustomColorsHex
                .mapNotNull { hex ->
                    val cleaned = hex.trim().removePrefix("#")
                    if (cleaned.length == 6) cleaned.toIntOrNull(16)?.rgbToComposeColor() else null
                }
                .take(3)
                .ifEmpty { listOf(Color.White) }

            val adjustedStops = if (adaptiveContrast) {
                parsedStops.map { raw ->
                    ensureContrastOklch(
                        candidate = raw,
                        backdropSamples = backdropSamples,
                        minContrast = targetWcagContrast,
                        preferDark = prefersDarkOnBackdrop
                    )
                }
            } else {
                parsedStops
            }

            val avgLum = adjustedStops.map { relativeLuminance(it) }.average().toFloat()
            val isDark = avgLum < 0.26f
            val primary = adjustedStops.first()
            val (glowCols, glowCol, glowMul) = buildGlowPalette(adjustedStops, isDark)
            val (inactiveCol, inactiveFloor) = computeInactiveReadability(adjustedStops, isDark)
            val modKind = classifyReadabilityModification(
                adaptiveContrast = adaptiveContrast,
                rawColors = parsedStops,
                adjustedColors = adjustedStops,
                isDarkResult = isDark
            )
            ResolvedLyricsPalette(
                colors = adjustedStops,
                isGradient = adjustedStops.size >= 2,
                isDarkText = isDark,
                primaryColor = primary,
                glowColor = glowCol,
                glowAlphaMultiplier = glowMul,
                backdropLightnessScore = lightnessScore,
                glowColors = glowCols,
                inactiveColor = inactiveCol,
                inactiveMinAlpha = inactiveFloor,
                rawColors = parsedStops,
                isReadabilityModified = modKind != ReadabilityModificationKind.NONE,
                readabilityModificationKind = modKind
            )
        }
    }
}

private fun rememberBackdropSamplesForResolution(
    backgroundMode: PlayerBackgroundMode,
    backgroundStyle: BackgroundStyle,
    hasMedia: Boolean,
    prefersDarkText: Boolean,
    dot1: Color,
    dot2: Color,
    dot3: Color,
    backdropMeanLuminance: Float,
    backdropPeakLuminance: Float,
    paletteHexes: List<String>,
    appleLiquidPalette: List<Color>,
    meshSilkPalette: List<Color>,
    gridNinePalette: List<Color>,
    tonalStops: List<Color>,
    cloudPalette: List<Color>
): List<Color> = estimateActiveBackdropColors(
    backgroundMode = backgroundMode,
    backgroundStyle = backgroundStyle,
    hasMedia = hasMedia,
    prefersDarkText = prefersDarkText,
    dot1 = dot1,
    dot2 = dot2,
    dot3 = dot3,
    backdropMeanLuminance = backdropMeanLuminance,
    backdropPeakLuminance = backdropPeakLuminance,
    paletteHexes = paletteHexes,
    appleLiquidPalette = appleLiquidPalette,
    meshSilkPalette = meshSilkPalette,
    gridNinePalette = gridNinePalette,
    tonalStops = tonalStops,
    cloudPalette = cloudPalette
)

@Composable
internal fun rememberResolvedLyricsPalette(
    styleConfig: PlayerStyleConfig,
    track: NowPlayingData,
    livingPalette: LivingPaletteState
): ResolvedLyricsPalette {
    val raw = remember(
        styleConfig.lyricsColorMode,
        styleConfig.lyricsCoverAccentTone,
        styleConfig.lyricsCustomColorsHex,
        styleConfig.lyricsAdaptiveContrastEnabled,
        styleConfig.lyricsReadabilityGuard,
        styleConfig.lyricsDarkTextThreshold,
        styleConfig.backgroundMode,
        track.hasMedia,
        track.accentColorHex,
        track.accentColorsHex,
        track.extendedColorsHex,
        livingPalette.playerAccent,
        livingPalette.dot1,
        livingPalette.dot2,
        livingPalette.dot3,
        livingPalette.backgroundStyle,
        livingPalette.backdropMeanLuminance,
        livingPalette.backdropBrightFraction,
        livingPalette.backdropPeakLuminance,
        livingPalette.targetAppleLiquidPalette,
        livingPalette.targetMeshSilkPalette,
        livingPalette.targetGridNinePalette,
        livingPalette.targetTonalStops,
        livingPalette.targetCloudPalette
    ) {
        resolveLyricsPalette(
            styleConfig = styleConfig,
            hasMedia = track.hasMedia,
            accentColorHex = track.accentColorHex,
            accentColorsHex = track.accentColorsHex,
            extendedColorsHex = track.extendedColorsHex,
            playerAccent = livingPalette.playerAccent,
            dot1 = livingPalette.dot1,
            dot2 = livingPalette.dot2,
            dot3 = livingPalette.dot3,
            backgroundStyle = livingPalette.backgroundStyle,
            backdropMeanLuminance = livingPalette.backdropMeanLuminance,
            backdropBrightFraction = livingPalette.backdropBrightFraction,
            backdropPeakLuminance = livingPalette.backdropPeakLuminance,
            appleLiquidPalette = livingPalette.targetAppleLiquidPalette,
            meshSilkPalette = livingPalette.targetMeshSilkPalette,
            gridNinePalette = livingPalette.targetGridNinePalette,
            tonalStops = livingPalette.targetTonalStops,
            cloudPalette = livingPalette.targetCloudPalette
        )
    }

    // Fast path for default classic white: zero animated color state overhead
    if (styleConfig.lyricsColorMode == LyricsColorMode.WHITE) {
        return raw
    }

    val colorAnimSpec = remember { tween<Color>(durationMillis = 480, easing = FastOutSlowInEasing) }
    val c0 by animateColorAsState(raw.colors.getOrElse(0) { Color.White }, colorAnimSpec, label = "lyrics_c0")
    val c1 by animateColorAsState(raw.colors.getOrElse(1) { raw.colors.first() }, colorAnimSpec, label = "lyrics_c1")
    val c2 by animateColorAsState(raw.colors.getOrElse(2) { raw.colors.last() }, colorAnimSpec, label = "lyrics_c2")
    val g0 by animateColorAsState(raw.glowColors.getOrElse(0) { raw.glowColor }, colorAnimSpec, label = "lyrics_g0")
    val g1 by animateColorAsState(raw.glowColors.getOrElse(1) { raw.glowColors.first() }, colorAnimSpec, label = "lyrics_g1")
    val g2 by animateColorAsState(raw.glowColors.getOrElse(2) { raw.glowColors.last() }, colorAnimSpec, label = "lyrics_g2")
    val inactiveC by animateColorAsState(raw.inactiveColor, colorAnimSpec, label = "lyrics_inactive_c")

    val smoothedColors = remember(raw.colors.size, c0, c1, c2) {
        when (raw.colors.size) {
            0 -> listOf(Color.White)
            1 -> listOf(c0)
            2 -> listOf(c0, c1)
            else -> listOf(c0, c1, c2)
        }
    }
    val smoothedGlowColors = remember(raw.glowColors.size, g0, g1, g2) {
        when (raw.glowColors.size) {
            0 -> listOf(g0)
            1 -> listOf(g0)
            2 -> listOf(g0, g1)
            else -> listOf(g0, g1, g2)
        }
    }
    return raw.copy(
        colors = smoothedColors,
        primaryColor = c0,
        glowColor = g0,
        glowColors = smoothedGlowColors,
        inactiveColor = inactiveC
    )
}

/**
 * Spring-like kinetic bounce envelope [0f..1f] for Kinetic Bounce animation mode:
 * rises briskly at word onset, overshoots smoothly, and settles cleanly.
 */
internal fun computeKineticImpulse(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0.001f || p >= 0.999f) return 0f
    val shaped = sin(p * PI.toFloat()).coerceIn(0f, 1f)
    val attackBoost = (1f - exp(-4.8f * p))
    return (shaped * (0.55f + 0.55f * attackBoost)).coerceIn(0f, 1f)
}

internal class LyricsGradientPainter(
    private val colors: List<Color>,
    val shimmerEnabled: Boolean,
    private val shimmerSpeed: Float,
    private val timeSecondsState: State<Float>
) {
    private val c0: Color = colors.getOrElse(0) { Color.White }
    private val c1: Color = colors.getOrElse(1) { c0 }
    private val c2: Color = colors.getOrElse(2) { c0 }

    private val mirrorCycleColors: List<Color> = when {
        colors.size >= 3 -> listOf(c0, c1, c2, c1, c0)
        colors.size == 2 -> listOf(c0, c1, c0)
        else -> listOf(c0, lerp(c0, Color.White, 0.28f), c0)
    }

    private val mirrorStopArgb: IntArray = mirrorCycleColors.map { it.toArgb() }.toIntArray()
    private val shaderMatrix = Matrix()
    private var cachedSpan = -1f
    private var cachedHeight = -1f
    private var cachedLinearShader: LinearGradient? = null
    private var cachedShaderBrush: ShaderBrush? = null

    /**
     * Direct static Brush for Compose TextStyle(brush = ...) when shimmer is disabled,
     * eliminating CompositingStrategy.Offscreen saveLayers on inactive & static lines.
     */
    val staticTextBrush: Brush? = if (colors.size >= 2 && !shimmerEnabled) {
        Brush.horizontalGradient(
            colors = mirrorCycleColors,
            tileMode = TileMode.Mirror
        )
    } else {
        null
    }

    val requiresShaderFill: Boolean
        get() = colors.size >= 2 || shimmerEnabled

    private fun obtainLinearShader(w: Float, h: Float): Pair<LinearGradient, ShaderBrush> {
        val span = max(w * 0.92f, 120f)
        val diagY = min(h, w * 1.4f) * 0.35f
        val existing = cachedLinearShader
        val existingBrush = cachedShaderBrush
        if (existing != null && existingBrush != null && abs(span - cachedSpan) < 1f && abs(diagY - cachedHeight) < 1f) {
            return existing to existingBrush
        }
        val grad = LinearGradient(
            0f,
            0f,
            span,
            diagY,
            mirrorStopArgb,
            null,
            Shader.TileMode.MIRROR
        )
        val brush = ShaderBrush(grad)
        cachedSpan = span
        cachedHeight = diagY
        cachedLinearShader = grad
        cachedShaderBrush = brush
        return grad to brush
    }

    fun obtainAnimatedBrush(widthPx: Float, heightPx: Float): ShaderBrush {
        val w = widthPx.coerceAtLeast(1f)
        val h = heightPx.coerceAtLeast(1f)
        val (shader, brush) = obtainLinearShader(w, h)
        if (shimmerEnabled) {
            // Read timeSecondsState ONLY in draw phase and shift gradient via Shader.setLocalMatrix (zero allocations)
            val span = max(w * 0.92f, 120f)
            val phase = (timeSecondsState.value * shimmerSpeed * 0.42f) % 200f
            val shift = phase * span * 0.5f
            shaderMatrix.setTranslate(-shift, 0f)
            shader.setLocalMatrix(shaderMatrix)
        } else {
            shaderMatrix.reset()
            shader.setLocalMatrix(shaderMatrix)
        }
        return brush
    }

    fun DrawScope.drawTextGradientFill(blendMode: BlendMode = BlendMode.SrcIn) {
        val brush = obtainAnimatedBrush(size.width, size.height)
        drawRect(brush = brush, blendMode = blendMode)
    }
}

@Composable
internal fun rememberLyricsGradientPainter(
    palette: ResolvedLyricsPalette,
    shimmerEnabled: Boolean,
    shimmerSpeed: Float,
    timeSecondsState: State<Float>,
    isActive: Boolean = true
): LyricsGradientPainter {
    val activeShimmer = isActive && shimmerEnabled
    val activeColors = if (activeShimmer && palette.colors.size == 1) {
        val base = palette.colors.first()
        val lum = relativeLuminance(base)
        val secondary = if (lum < 0.25f) {
            lerp(base, Color(0xFF4B5563), 0.35f)
        } else {
            lerp(base, Color.White, 0.35f)
        }
        listOf(base, secondary)
    } else {
        palette.colors
    }
    return remember(activeColors, activeShimmer, shimmerSpeed, timeSecondsState) {
        LyricsGradientPainter(
            colors = activeColors,
            shimmerEnabled = activeShimmer,
            shimmerSpeed = shimmerSpeed,
            timeSecondsState = timeSecondsState
        )
    }
}

private data class CustomLyricsPreset(
    val label: String,
    val colors: List<String>
)

private val CUSTOM_LYRICS_PRESETS = listOf(
    CustomLyricsPreset("Неон", listOf("#38BDF8", "#A855F7", "#F472B6")),
    CustomLyricsPreset("Закат", listOf("#F97316", "#EF4444", "#EC4899")),
    CustomLyricsPreset("Океан", listOf("#2DD4BF", "#38BDF8", "#6366F1")),
    CustomLyricsPreset("Золото", listOf("#FDE047", "#F59E0B", "#FB7185")),
    CustomLyricsPreset("Изумруд", listOf("#34D399", "#10B981", "#22D3EE")),
    CustomLyricsPreset("Чёрный", listOf("#0A0C10")),
    CustomLyricsPreset("Белый", listOf("#FFFFFF")),
    CustomLyricsPreset("Алый", listOf("#EF4444"))
)

private val QUICK_COLOR_SWATCHES = listOf(
    "#FFFFFF", "#0A0C10", "#F43F5E", "#FB7185",
    "#F97316", "#FACC15", "#34D399", "#2DD4BF",
    "#38BDF8", "#60A5FA", "#818CF8", "#C084FC"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LyricsColorSettingsSection(
    styleConfig: PlayerStyleConfig,
    track: NowPlayingData,
    livingPalette: LivingPaletteState,
    accentColor: Color,
    onUpdateStyle: ((PlayerStyleConfig) -> PlayerStyleConfig) -> Unit,
    onResetLyricsStyle: () -> Unit
) {
    val resolvedPalette = rememberResolvedLyricsPalette(
        styleConfig = styleConfig,
        track = track,
        livingPalette = livingPalette
    )
    val gradientPainter = rememberLyricsGradientPainter(
        palette = resolvedPalette,
        shimmerEnabled = styleConfig.lyricsGradientShimmerEnabled,
        shimmerSpeed = styleConfig.lyricsGradientSpeed,
        timeSecondsState = livingPalette.uiTimeSecondsState
    )

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Section Header + Reset Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Цвет и градиент текста",
                style = MaterialTheme.typography.titleSmall.copy(
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = SecondaryGlass,
                border = BorderStroke(0.5.dp, SpecularStroke),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onResetLyricsStyle)
                    .testTag("lyrics_color_reset_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Сбросить настройки текста",
                        tint = TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Сбросить",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = TextSecondary,
                            fontWeight = FontWeight.Medium
                        )
                    )
                }
            }
        }

        // Live Mini Preview Card — reflects the currently active PlayerDynamicBackdrop & scrim in lyrics mode
        val preferLightBackdrop = resolvedPalette.isDarkText
        val previewBackdropBrush = remember(
            preferLightBackdrop,
            styleConfig.backgroundMode,
            livingPalette.backgroundStyle,
            livingPalette.vibrancyFloat,
            livingPalette.isTrackActive,
            livingPalette.isBrightCover,
            livingPalette.backdropMeanLuminance,
            livingPalette.backdropBrightFraction,
            livingPalette.backdropPeakLuminance,
            livingPalette.dot1,
            livingPalette.dot2,
            livingPalette.cardTint,
            livingPalette.targetCloudPalette,
            livingPalette.targetAppleLiquidPalette,
            livingPalette.targetMeshSilkPalette,
            livingPalette.targetGridNinePalette,
            livingPalette.targetTonalStops
        ) {
            val scalars = ContrastGuard.computeVibrancyScalars(livingPalette.vibrancyFloat)
            when {
                styleConfig.backgroundMode == PlayerBackgroundMode.SOLID -> {
                    val solid = if (preferLightBackdrop) {
                        lerp(livingPalette.dot1, Color(0xFFE5E7EB), 0.38f)
                    } else {
                        lerp(Color(0xFF07080B), livingPalette.cardTint, 0.72f)
                    }
                    Brush.linearGradient(listOf(solid, solid))
                }
                styleConfig.backgroundMode == PlayerBackgroundMode.GRADIENT &&
                    livingPalette.backgroundStyle == BackgroundStyle.PURE_BLACK -> {
                    Brush.linearGradient(listOf(Color(0xFF060709), Color(0xFF0B0D12)))
                }
                else -> {
                    val rawPair = when {
                        styleConfig.backgroundMode == PlayerBackgroundMode.BLUR ||
                            (styleConfig.backgroundMode == PlayerBackgroundMode.GRADIENT &&
                                livingPalette.backgroundStyle == BackgroundStyle.BLUR) -> {
                            if (!livingPalette.isTrackActive && livingPalette.targetCloudPalette.size >= 2) {
                                livingPalette.targetCloudPalette[0] to livingPalette.targetCloudPalette[1]
                            } else {
                                livingPalette.dot1 to livingPalette.dot2
                            }
                        }
                        livingPalette.backgroundStyle == BackgroundStyle.APPLE_MUSIC &&
                            livingPalette.targetAppleLiquidPalette.size >= 5 -> {
                            livingPalette.targetAppleLiquidPalette[1] to livingPalette.targetAppleLiquidPalette[2]
                        }
                        livingPalette.backgroundStyle == BackgroundStyle.MESH_SILK &&
                            livingPalette.targetGridNinePalette.size >= 6 -> {
                            livingPalette.targetGridNinePalette[1] to livingPalette.targetGridNinePalette[4]
                        }
                        livingPalette.backgroundStyle == BackgroundStyle.MESH_SILK &&
                            livingPalette.targetMeshSilkPalette.size >= 5 -> {
                            livingPalette.targetMeshSilkPalette[1] to livingPalette.targetMeshSilkPalette[2]
                        }
                        livingPalette.backgroundStyle == BackgroundStyle.TONAL &&
                            livingPalette.targetTonalStops.size >= 7 -> {
                            livingPalette.targetTonalStops[2] to livingPalette.targetTonalStops[4]
                        }
                        else -> livingPalette.dot1 to livingPalette.dot2
                    }
                    val overlayAlpha = when {
                        preferLightBackdrop -> 0f
                        styleConfig.backgroundMode == PlayerBackgroundMode.BLUR ||
                            livingPalette.backgroundStyle == BackgroundStyle.BLUR -> {
                            val playerTopScrim = (0.24f * scalars.scrimMultiplier).coerceIn(0.08f, 0.42f)
                            val adaptive = computeAdaptiveBackdropScrimAlpha(
                                isBrightCover = livingPalette.isBrightCover,
                                meanLuminance = livingPalette.backdropMeanLuminance,
                                brightFraction = livingPalette.backdropBrightFraction,
                                peakLuminance = livingPalette.backdropPeakLuminance,
                                vibrancyFloat = livingPalette.vibrancyFloat,
                                scrimFloorOverride = playerTopScrim,
                                preferLightBackdrop = false
                            )
                            (adaptive * 0.64f).coerceIn(0.08f, 0.48f)
                        }
                        else -> (0.18f * scalars.scrimMultiplier).coerceIn(0.05f, 0.34f)
                    }
                    Brush.linearGradient(
                        listOf(
                            lerp(rawPair.first, Color(0xFF06080C), overlayAlpha),
                            lerp(rawPair.second, Color(0xFF06080C), overlayAlpha)
                        )
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(previewBackdropBrush)
                .border(0.75.dp, SpecularStroke, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("lyrics_color_preview_card")
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Превью активной строки",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (gradientPainter.requiresShaderFill) Color.White else resolvedPalette.primaryColor
                    ),
                    modifier = if (gradientPainter.requiresShaderFill) {
                        Modifier
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                with(gradientPainter) {
                                    drawTextGradientFill(BlendMode.SrcIn)
                                }
                            }
                    } else {
                        Modifier
                    }
                )
                Text(
                    text = "Следующая строка в очереди...",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = resolvedPalette.inactiveColor.copy(
                            alpha = maxOf(0.44f, resolvedPalette.inactiveMinAlpha)
                        )
                    )
                )
                if (resolvedPalette.isReadabilityModified) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xCC0D1017),
                        border = BorderStroke(0.5.dp, SemanticAmber.copy(alpha = 0.50f)),
                        modifier = Modifier.testTag("lyrics_preview_guard_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = null,
                                tint = SemanticAmber,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Защита (${styleConfig.lyricsReadabilityGuard.label}) изменила цвет под фон",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = Color(0xFFFDE68A),
                                    fontWeight = FontWeight.Medium
                                )
                            )
                        }
                    }
                }
            }
        }

        if (resolvedPalette.isReadabilityModified &&
            styleConfig.lyricsReadabilityGuard != LyricsReadabilityGuard.OFF
        ) {
            val isCollapsed = resolvedPalette.readabilityModificationKind == ReadabilityModificationKind.COLLAPSED_FOR_CONTRAST
            val guardLabel = styleConfig.lyricsReadabilityGuard.label
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SemanticAmber.copy(alpha = 0.10f),
                border = BorderStroke(0.75.dp, SemanticAmber.copy(alpha = 0.38f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("lyrics_readability_notice_banner")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "Предупреждение защиты читаемости",
                            tint = SemanticAmber,
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(16.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = if (isCollapsed) {
                                    "Неон или градиент перекрыт защитой"
                                } else {
                                    "Оттенки скорректированы защитой читаемости"
                                },
                                style = MaterialTheme.typography.labelLarge.copy(
                                    color = Color(0xFFFDE68A),
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                            Text(
                                text = if (isCollapsed) {
                                    "Режим «$guardLabel» перевёл цвет в контрастный тон, чтобы текст не слился с текущим фоном."
                                } else {
                                    "Режим «$guardLabel» изменил яркость или насыщенность оттенков для читаемости на текущем фоне."
                                },
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = TextSecondary
                                )
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = "Было:",
                                style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                            )
                            resolvedPalette.rawColors.take(3).forEach { rawC ->
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(rawC)
                                        .border(0.5.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                )
                            }
                            Text(
                                text = "→ Стало:",
                                style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                            )
                            resolvedPalette.colors.take(3).forEach { adjC ->
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(adjC)
                                        .border(0.5.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (styleConfig.lyricsReadabilityGuard == LyricsReadabilityGuard.AUTO) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = SecondaryGlass,
                                    border = BorderStroke(0.5.dp, SpecularStroke),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable {
                                            onUpdateStyle {
                                                it.copy(
                                                    lyricsReadabilityGuard = LyricsReadabilityGuard.SOFT,
                                                    lyricsAdaptiveContrastEnabled = true
                                                )
                                            }
                                        }
                                        .testTag("lyrics_notice_soft_btn")
                                ) {
                                    Text(
                                        text = "Мягкая",
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = TextPrimary,
                                            fontWeight = FontWeight.Medium
                                        )
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = SemanticAmber.copy(alpha = 0.18f),
                                border = BorderStroke(0.5.dp, SemanticAmber.copy(alpha = 0.50f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        onUpdateStyle {
                                            it.copy(
                                                lyricsReadabilityGuard = LyricsReadabilityGuard.OFF,
                                                lyricsAdaptiveContrastEnabled = false
                                            )
                                        }
                                    }
                                    .testTag("lyrics_notice_off_btn")
                            ) {
                                Text(
                                    text = "Выкл защиту",
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = Color(0xFFFDE68A),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        // Color Mode Chips
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LyricsColorMode.entries.forEachIndexed { idx, mode ->
                val isSelected = styleConfig.lyricsColorMode == mode
                FilterChip(
                    selected = isSelected,
                    onClick = { onUpdateStyle { it.copy(lyricsColorMode = mode) } },
                    label = { Text(text = mode.label, style = MaterialTheme.typography.labelMedium) },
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
                        .testTag("lyrics_color_mode_chip_$idx")
                )
            }
        }

        if (styleConfig.lyricsColorMode == LyricsColorMode.COVER_GRADIENT) {
            val activeBackdropLabel = describeActiveBackdropName(
                backgroundMode = styleConfig.backgroundMode,
                backgroundStyle = livingPalette.backgroundStyle
            )
            Text(
                text = "Градиент текста повторяет активный фон: $activeBackdropLabel",
                style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
            )
        }

        // Cover Accent Options
        if (styleConfig.lyricsColorMode == LyricsColorMode.COVER_ACCENT) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Тон акцента из обложки",
                    style = MaterialTheme.typography.labelMedium.copy(color = TextMuted)
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LyricsCoverAccentTone.entries.forEach { tone ->
                        val isSelected = styleConfig.lyricsCoverAccentTone == tone
                        FilterChip(
                            selected = isSelected,
                            onClick = { onUpdateStyle { it.copy(lyricsCoverAccentTone = tone) } },
                            label = { Text(text = tone.label, style = MaterialTheme.typography.labelMedium) },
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
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }
            }
        }

        // Custom Color / 2-3 Stop Gradient Editor
        if (styleConfig.lyricsColorMode == LyricsColorMode.CUSTOM) {
            CustomLyricsColorEditor(
                stopsHex = styleConfig.lyricsCustomColorsHex,
                accentColor = accentColor,
                isReadabilityModified = resolvedPalette.isReadabilityModified,
                guardLabel = styleConfig.lyricsReadabilityGuard.label,
                onStopsChanged = { nextStops ->
                    onUpdateStyle { it.copy(lyricsCustomColorsHex = nextStops) }
                }
            )
        }

        // Shimmer Animation Toggle + Speed Slider
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = "Анимированный перелив градиента",
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary, fontWeight = FontWeight.Medium)
                )
                Text(
                    text = if (styleConfig.lyricsColorMode == LyricsColorMode.WHITE) {
                        "Для перелива выберите градиентный или цветной режим"
                    } else {
                        "Плавное скольжение оттенков внутри букв на GPU"
                    },
                    style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                )
            }
            ExpressiveGlassSwitch(
                checked = styleConfig.lyricsGradientShimmerEnabled,
                onCheckedChange = { v -> onUpdateStyle { it.copy(lyricsGradientShimmerEnabled = v) } },
                modifier = Modifier.testTag("lyrics_shimmer_switch")
            )
        }

        if (styleConfig.lyricsGradientShimmerEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Скорость перелива",
                        style = MaterialTheme.typography.labelMedium.copy(color = TextMuted)
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = NestedSurface,
                        border = BorderStroke(0.5.dp, SpecularStroke)
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.2fx", styleConfig.lyricsGradientSpeed),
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
                    value = styleConfig.lyricsGradientSpeed.coerceIn(0.25f, 2.5f),
                    onValueChange = { v -> onUpdateStyle { it.copy(lyricsGradientSpeed = v) } },
                    valueRange = 0.25f..2.5f,
                    colors = SliderDefaults.colors(
                        thumbColor = accentColor,
                        activeTrackColor = accentColor,
                        inactiveTrackColor = NestedSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("lyrics_shimmer_speed_slider")
                )
            }
        }

        // 3-Way Readability Guard Selector
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Защита читаемости (контраст к фону)",
                    style = MaterialTheme.typography.labelMedium.copy(color = TextMuted)
                )
                if (resolvedPalette.isReadabilityModified) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = SemanticAmber.copy(alpha = 0.14f),
                        border = BorderStroke(0.5.dp, SemanticAmber.copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("lyrics_guard_active_status_chip")
                    ) {
                        Text(
                            text = "Влияет сейчас",
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = Color(0xFFFDE68A),
                                fontWeight = FontWeight.Medium
                            )
                        )
                    }
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LyricsReadabilityGuard.entries.forEachIndexed { idx, guard ->
                    val isSelected = styleConfig.lyricsReadabilityGuard == guard
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            onUpdateStyle {
                                it.copy(
                                    lyricsReadabilityGuard = guard,
                                    lyricsAdaptiveContrastEnabled = guard != LyricsReadabilityGuard.OFF
                                )
                            }
                        },
                        label = { Text(text = guard.label, style = MaterialTheme.typography.labelMedium) },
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
                            .testTag("lyrics_readability_guard_chip_$idx")
                    )
                }
            }
            Text(
                text = when (styleConfig.lyricsReadabilityGuard) {
                    LyricsReadabilityGuard.AUTO -> "Усиливает контраст активных и дальних строк, чтобы текст не сливался с фоном"
                    LyricsReadabilityGuard.SOFT -> "Бережно сохраняет исходные оттенки, защищая от полного слияния"
                    LyricsReadabilityGuard.OFF -> "Показывает точные исходные цвета без автоматической коррекции"
                },
                style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
            )
        }

        // Dark Text Threshold Slider
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Порог тёмного текста",
                    style = MaterialTheme.typography.labelMedium.copy(color = TextMuted)
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = NestedSurface,
                    border = BorderStroke(0.5.dp, SpecularStroke)
                ) {
                    Text(
                        text = "${(styleConfig.lyricsDarkTextThreshold.coerceIn(0.15f, 0.85f) * 100f).roundToInt()}%",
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
                value = styleConfig.lyricsDarkTextThreshold.coerceIn(0.15f, 0.85f),
                onValueChange = { v -> onUpdateStyle { it.copy(lyricsDarkTextThreshold = v) } },
                valueRange = 0.15f..0.85f,
                colors = SliderDefaults.colors(
                    thumbColor = accentColor,
                    activeTrackColor = accentColor,
                    inactiveTrackColor = NestedSurface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("lyrics_dark_threshold_slider")
            )
            Text(
                text = "Ниже — чёрный текст включается даже на красных и полутёмных обложках; выше — только на светлых",
                style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
            )
        }

        HorizontalDivider(thickness = 0.5.dp, color = HairlineDivider)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomLyricsColorEditor(
    stopsHex: List<String>,
    accentColor: Color,
    isReadabilityModified: Boolean = false,
    guardLabel: String = "",
    onStopsChanged: (List<String>) -> Unit
) {
    val safeStops = stopsHex.ifEmpty { listOf("#38BDF8") }.take(3)
    var activeStopIndex by remember { mutableIntStateOf(0) }
    val clampedIndex = activeStopIndex.coerceIn(0, safeStops.lastIndex)

    val activeHex = safeStops[clampedIndex]
    val activeRgb = ContrastGuard.parseHexRgb(activeHex, 0x38BDF8)
    val activeHsl = ContrastGuard.rgbToHsl(activeRgb)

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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Готовые пресеты",
                    style = MaterialTheme.typography.labelMedium.copy(color = TextMuted)
                )
                if (isReadabilityModified) {
                    Text(
                        text = "Адаптировано защитой ($guardLabel)",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = Color(0xFFFDE68A),
                            fontWeight = FontWeight.Medium
                        )
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CUSTOM_LYRICS_PRESETS.forEach { preset ->
                    val isPresetSelected = safeStops == preset.colors
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (isPresetSelected) accentColor.copy(alpha = 0.18f) else SecondaryGlass,
                        border = BorderStroke(
                            0.75.dp,
                            when {
                                isPresetSelected && isReadabilityModified -> SemanticAmber.copy(alpha = 0.60f)
                                isPresetSelected -> accentColor.copy(alpha = 0.5f)
                                else -> SpecularStroke
                            }
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                activeStopIndex = 0
                                onStopsChanged(preset.colors)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            val dotBrush = if (preset.colors.size >= 2) {
                                Brush.linearGradient(
                                    preset.colors.map { ContrastGuard.parseHexRgb(it, 0xFFFFFF).rgbToComposeColor() }
                                )
                            } else {
                                val single = ContrastGuard.parseHexRgb(preset.colors.first(), 0xFFFFFF).rgbToComposeColor()
                                Brush.linearGradient(listOf(single, single))
                            }
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(dotBrush)
                                    .border(0.5.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                            )
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = if (isPresetSelected) accentColor else TextSecondary,
                                    fontWeight = if (isPresetSelected) FontWeight.SemiBold else FontWeight.Normal
                                )
                            )
                            if (isPresetSelected && isReadabilityModified) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = "Изменено защитой читаемости",
                                    tint = SemanticAmber,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Active color stops (1..3)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isReadabilityModified) {
                        "Цвета (${safeStops.size}/3) • изменены защитой"
                    } else {
                        "Цвета (${safeStops.size}/3)"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(
                        color = if (isReadabilityModified) Color(0xFFFDE68A) else TextMuted
                    )
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    safeStops.forEachIndexed { idx, hex ->
                        val c = ContrastGuard.parseHexRgb(hex, 0xFFFFFF).rgbToComposeColor()
                        val selected = idx == clampedIndex
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(c)
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) accentColor else Color.White.copy(alpha = 0.35f),
                                    shape = CircleShape
                                )
                                .clickable { activeStopIndex = idx },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                val checkTint = if (relativeLuminance(c) > 0.55f) Color.Black else Color.White
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Выбранный цвет ${idx + 1}",
                                    tint = checkTint,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                    if (safeStops.size > 1) {
                        Surface(
                            shape = CircleShape,
                            color = SecondaryGlass,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable {
                                    val next = safeStops.toMutableList()
                                    next.removeAt(clampedIndex)
                                    activeStopIndex = (clampedIndex - 1).coerceAtLeast(0)
                                    onStopsChanged(next)
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Remove,
                                    contentDescription = "Удалить цвет",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                    if (safeStops.size < 3) {
                        Surface(
                            shape = CircleShape,
                            color = SecondaryGlass,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable {
                                    val fallbackNew = when (safeStops.size) {
                                        1 -> "#A855F7"
                                        else -> "#F472B6"
                                    }
                                    val next = safeStops + fallbackNew
                                    activeStopIndex = next.lastIndex
                                    onStopsChanged(next)
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Добавить цвет градиента",
                                    tint = accentColor,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Quick Swatch Palette for active stop
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QUICK_COLOR_SWATCHES.forEach { swatchHex ->
                    val swatchColor = ContrastGuard.parseHexRgb(swatchHex, 0xFFFFFF).rgbToComposeColor()
                    val isCurrent = activeHex.equals(swatchHex, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(swatchColor)
                            .border(
                                width = if (isCurrent) 2.dp else 0.75.dp,
                                color = if (isCurrent) accentColor else Color.White.copy(alpha = 0.25f),
                                shape = CircleShape
                            )
                            .clickable {
                                val next = safeStops.toMutableList()
                                next[clampedIndex] = swatchHex
                                onStopsChanged(next)
                            }
                    )
                }
            }

            // Hue + Lightness fine-tuning for active stop
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Оттенок цвета ${clampedIndex + 1}",
                    style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                )
                Text(
                    text = activeHex.uppercase(Locale.US),
                    style = MaterialTheme.typography.labelSmall.withTabularNumbers().copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        color = accentColor,
                        fontWeight = FontWeight.SemiBold
                    )
                )
            }
            Slider(
                value = activeHsl.h.coerceIn(0f, 360f),
                onValueChange = { newHue ->
                    val sat = if (activeHsl.s < 0.12f) 0.78f else activeHsl.s
                    val light = activeHsl.l.coerceIn(0.22f, 0.78f)
                    val newHex = ContrastGuard.hslToRgb(newHue, sat, light).rgbToComposeColor().toHex6()
                    val next = safeStops.toMutableList()
                    next[clampedIndex] = newHex
                    onStopsChanged(next)
                },
                valueRange = 0f..360f,
                colors = SliderDefaults.colors(
                    thumbColor = accentColor,
                    activeTrackColor = accentColor,
                    inactiveTrackColor = SecondaryGlass
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "Яркость цвета ${clampedIndex + 1}",
                style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
            )
            Slider(
                value = activeHsl.l.coerceIn(0.03f, 0.99f),
                onValueChange = { newL ->
                    val sat = if (newL > 0.94f || newL < 0.06f) 0f else activeHsl.s
                    val newHex = ContrastGuard.hslToRgb(activeHsl.h, sat, newL).rgbToComposeColor().toHex6()
                    val next = safeStops.toMutableList()
                    next[clampedIndex] = newHex
                    onStopsChanged(next)
                },
                valueRange = 0.03f..0.99f,
                colors = SliderDefaults.colors(
                    thumbColor = accentColor,
                    activeTrackColor = accentColor,
                    inactiveTrackColor = SecondaryGlass
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
