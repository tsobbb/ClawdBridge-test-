package com.example.ui.components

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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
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
import com.example.model.NowPlayingData
import com.example.state.BackgroundStyle
import com.example.state.LyricsColorMode
import com.example.state.LyricsCoverAccentTone
import com.example.state.PlayerBackgroundMode
import com.example.state.PlayerStyleConfig
import com.example.ui.theme.ContrastGuard
import com.example.ui.theme.HairlineDivider
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LivingPaletteState
import com.example.ui.theme.NestedSurface
import com.example.ui.theme.SecondaryGlass
import com.example.ui.theme.SpecularStroke
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.withTabularNumbers
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

@Immutable
data class ResolvedLyricsPalette(
    val colors: List<Color>,
    val isGradient: Boolean,
    val isDarkText: Boolean,
    val primaryColor: Color,
    val glowColor: Color,
    val glowAlphaMultiplier: Float,
    val backdropLightnessScore: Float
) {
    companion object {
        val DEFAULT_WHITE = ResolvedLyricsPalette(
            colors = listOf(Color.White),
            isGradient = false,
            isDarkText = false,
            primaryColor = Color.White,
            glowColor = Color.White,
            glowAlphaMultiplier = 1f,
            backdropLightnessScore = 0.18f
        )
    }
}

private val DEEP_OBSIDIAN_TEXT = Color(0xFF0A0C10)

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
    val adaptiveContrast = styleConfig.lyricsAdaptiveContrastEnabled

    fun buildBacklightGlowColor(primary: Color, isDark: Boolean): Pair<Color, Float> {
        return if (isDark) {
            // Delicate luminous/colored halo for black text — prevents muddy gray edge artifacts
            val tint = if (hasMedia) lerp(playerAccent, Color.White, 0.52f) else Color.White
            tint to 0.54f
        } else {
            val glow = lerp(primary, Color.White, 0.35f)
            glow to 1f
        }
    }

    fun guardColorForBackdrop(raw: Color, forceDark: Boolean? = null): Color {
        val hsl = ContrastGuard.rgbToHsl(raw.toRgbInt())
        val targetDark = forceDark ?: (adaptiveContrast && prefersDarkOnBackdrop)
        return if (targetDark) {
            if (hsl.s < 0.12f) {
                DEEP_OBSIDIAN_TEXT
            } else {
                ContrastGuard.hslToRgb(
                    h = hsl.h,
                    s = hsl.s.coerceIn(0.35f, 0.85f),
                    l = hsl.l.coerceIn(0.06f, 0.22f)
                ).rgbToComposeColor()
            }
        } else if (adaptiveContrast) {
            // Guard against ultra-dark text disappearing on dark backgrounds
            val minL = if (lightnessScore < 0.28f) 0.64f else 0.54f
            if (hsl.l < minL) {
                ContrastGuard.hslToRgb(
                    h = hsl.h,
                    s = if (hsl.s < 0.08f) 0f else hsl.s.coerceIn(0.45f, 0.90f),
                    l = minL.coerceAtLeast(hsl.l)
                ).rgbToComposeColor()
            } else {
                raw
            }
        } else {
            raw
        }
    }

    return when (styleConfig.lyricsColorMode) {
        LyricsColorMode.WHITE -> {
            ResolvedLyricsPalette(
                colors = listOf(Color.White),
                isGradient = false,
                isDarkText = false,
                primaryColor = Color.White,
                glowColor = Color.White,
                glowAlphaMultiplier = 1f,
                backdropLightnessScore = lightnessScore
            )
        }

        LyricsColorMode.AUTO_CONTRAST -> {
            val useDark = prefersDarkOnBackdrop
            val textColor = if (useDark) DEEP_OBSIDIAN_TEXT else Color.White
            val (glowColor, glowMul) = buildBacklightGlowColor(textColor, useDark)
            ResolvedLyricsPalette(
                colors = listOf(textColor),
                isGradient = false,
                isDarkText = useDark,
                primaryColor = textColor,
                glowColor = glowColor,
                glowAlphaMultiplier = glowMul,
                backdropLightnessScore = lightnessScore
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
                hsl.s * 1.4f + (1f - abs(hsl.l - 0.62f)) * 0.5f
            } ?: playerAccent

            val chosenRaw = when (styleConfig.lyricsCoverAccentTone) {
                LyricsCoverAccentTone.DARK -> darkCandidate
                LyricsCoverAccentTone.VIBRANT -> {
                    if (adaptiveContrast && prefersDarkOnBackdrop) {
                        guardColorForBackdrop(vibrantCandidate, forceDark = true)
                    } else {
                        guardColorForBackdrop(vibrantCandidate, forceDark = false)
                    }
                }
                LyricsCoverAccentTone.AUTO -> {
                    if (prefersDarkOnBackdrop) darkCandidate else guardColorForBackdrop(vibrantCandidate, forceDark = false)
                }
            }
            val isDark = styleConfig.lyricsCoverAccentTone == LyricsCoverAccentTone.DARK ||
                (styleConfig.lyricsCoverAccentTone == LyricsCoverAccentTone.AUTO && prefersDarkOnBackdrop) ||
                relativeLuminance(chosenRaw) < 0.28f
            val (glowColor, glowMul) = buildBacklightGlowColor(chosenRaw, isDark)
            ResolvedLyricsPalette(
                colors = listOf(chosenRaw),
                isGradient = false,
                isDarkText = isDark,
                primaryColor = chosenRaw,
                glowColor = glowColor,
                glowAlphaMultiplier = glowMul,
                backdropLightnessScore = lightnessScore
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
            val darkStops = !isPureBlackGradient && adaptiveContrast && prefersDarkOnBackdrop
            val adjustedStops = rawStops.map { stop ->
                when {
                    isPureBlackGradient -> stop
                    darkStops -> {
                        val hsl = ContrastGuard.rgbToHsl(stop.toRgbInt())
                        ContrastGuard.hslToRgb(
                            h = hsl.h,
                            s = if (hsl.s < 0.08f) 0f else hsl.s.coerceIn(0.45f, 0.90f),
                            l = (0.08f + hsl.l * 0.24f).coerceIn(0.08f, 0.32f)
                        ).rgbToComposeColor()
                    }
                    adaptiveContrast -> {
                        val hsl = ContrastGuard.rgbToHsl(stop.toRgbInt())
                        ContrastGuard.hslToRgb(
                            h = hsl.h,
                            s = if (hsl.s < 0.08f) 0f else hsl.s.coerceIn(0.50f, 0.92f),
                            l = (0.58f + hsl.l * 0.36f).coerceIn(0.60f, 0.88f)
                        ).rgbToComposeColor()
                    }
                    else -> stop
                }
            }
            val avgLum = adjustedStops.map { relativeLuminance(it) }.average().toFloat()
            val isDark = avgLum < 0.28f
            val primary = adjustedStops.first()
            val (glowColor, glowMul) = buildBacklightGlowColor(primary, isDark)
            ResolvedLyricsPalette(
                colors = adjustedStops,
                isGradient = true,
                isDarkText = isDark,
                primaryColor = primary,
                glowColor = glowColor,
                glowAlphaMultiplier = glowMul,
                backdropLightnessScore = lightnessScore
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
                    val rawLum = relativeLuminance(raw)
                    // Keep explicit near-black or near-white user choices faithful, only lift mid-dark hues on dark backdrops
                    val isExplicitBlack = rawLum < 0.05f
                    val isExplicitWhite = rawLum > 0.88f
                    when {
                        isExplicitBlack || isExplicitWhite -> raw
                        prefersDarkOnBackdrop && rawLum > 0.65f -> {
                            val hsl = ContrastGuard.rgbToHsl(raw.toRgbInt())
                            ContrastGuard.hslToRgb(hsl.h, hsl.s.coerceIn(0.45f, 0.90f), 0.28f).rgbToComposeColor()
                        }
                        !prefersDarkOnBackdrop && rawLum < 0.18f -> {
                            val hsl = ContrastGuard.rgbToHsl(raw.toRgbInt())
                            ContrastGuard.hslToRgb(hsl.h, hsl.s.coerceIn(0.45f, 0.90f), 0.62f).rgbToComposeColor()
                        }
                        else -> raw
                    }
                }
            } else {
                parsedStops
            }

            val avgLum = adjustedStops.map { relativeLuminance(it) }.average().toFloat()
            val isDark = avgLum < 0.26f
            val primary = adjustedStops.first()
            val (glowColor, glowMul) = buildBacklightGlowColor(primary, isDark)
            ResolvedLyricsPalette(
                colors = adjustedStops,
                isGradient = adjustedStops.size >= 2,
                isDarkText = isDark,
                primaryColor = primary,
                glowColor = glowColor,
                glowAlphaMultiplier = glowMul,
                backdropLightnessScore = lightnessScore
            )
        }
    }
}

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
    val glowC by animateColorAsState(raw.glowColor, colorAnimSpec, label = "lyrics_glow_c")

    val smoothedColors = remember(raw.colors.size, c0, c1, c2) {
        when (raw.colors.size) {
            0 -> listOf(Color.White)
            1 -> listOf(c0)
            2 -> listOf(c0, c1)
            else -> listOf(c0, c1, c2)
        }
    }
    return raw.copy(
        colors = smoothedColors,
        primaryColor = c0,
        glowColor = glowC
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
        val existing = cachedLinearShader
        val existingBrush = cachedShaderBrush
        if (existing != null && existingBrush != null && abs(span - cachedSpan) < 1f && abs(h - cachedHeight) < 1f) {
            return existing to existingBrush
        }
        val grad = LinearGradient(
            0f,
            0f,
            span,
            h * 0.35f,
            mirrorStopArgb,
            null,
            Shader.TileMode.MIRROR
        )
        val brush = ShaderBrush(grad)
        cachedSpan = span
        cachedHeight = h
        cachedLinearShader = grad
        cachedShaderBrush = brush
        return grad to brush
    }

    fun DrawScope.drawTextGradientFill(blendMode: BlendMode = BlendMode.SrcIn) {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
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

        // Live Mini Preview Card — reflects the currently active background gradient/mode
        val previewBackdropBrush = remember(
            resolvedPalette.isDarkText,
            styleConfig.backgroundMode,
            livingPalette.backgroundStyle,
            livingPalette.dot1,
            livingPalette.dot2,
            livingPalette.cardTint,
            livingPalette.targetAppleLiquidPalette,
            livingPalette.targetMeshSilkPalette,
            livingPalette.targetTonalStops
        ) {
            if (resolvedPalette.isDarkText) {
                val baseA = lerp(livingPalette.dot1, Color(0xFFF3F4F6), 0.35f)
                val baseB = lerp(livingPalette.dot2, Color(0xFFE5E7EB), 0.28f)
                Brush.linearGradient(listOf(baseA, baseB))
            } else if (styleConfig.backgroundMode == PlayerBackgroundMode.SOLID) {
                val solid = lerp(Color(0xFF07080B), livingPalette.cardTint, 0.72f)
                Brush.linearGradient(listOf(solid, solid))
            } else if (styleConfig.backgroundMode == PlayerBackgroundMode.GRADIENT &&
                livingPalette.backgroundStyle == BackgroundStyle.PURE_BLACK
            ) {
                Brush.linearGradient(listOf(Color(0xFF060709), Color(0xFF0B0D12)))
            } else {
                val previewPair = when {
                    styleConfig.backgroundMode == PlayerBackgroundMode.GRADIENT &&
                        livingPalette.backgroundStyle == BackgroundStyle.APPLE_MUSIC &&
                        livingPalette.targetAppleLiquidPalette.size >= 5 -> {
                        livingPalette.targetAppleLiquidPalette[1] to livingPalette.targetAppleLiquidPalette[2]
                    }
                    styleConfig.backgroundMode == PlayerBackgroundMode.GRADIENT &&
                        livingPalette.backgroundStyle == BackgroundStyle.MESH_SILK &&
                        livingPalette.targetMeshSilkPalette.size >= 5 -> {
                        livingPalette.targetMeshSilkPalette[1] to livingPalette.targetMeshSilkPalette[2]
                    }
                    styleConfig.backgroundMode == PlayerBackgroundMode.GRADIENT &&
                        livingPalette.backgroundStyle == BackgroundStyle.TONAL &&
                        livingPalette.targetTonalStops.size >= 7 -> {
                        livingPalette.targetTonalStops[2] to livingPalette.targetTonalStops[6]
                    }
                    else -> livingPalette.dot1 to livingPalette.dot2
                }
                Brush.linearGradient(
                    listOf(
                        lerp(Color(0xFF0B0E14), previewPair.first, 0.36f),
                        lerp(Color(0xFF10141E), previewPair.second, 0.32f)
                    )
                )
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
                        color = resolvedPalette.primaryColor.copy(alpha = 0.50f)
                    )
                )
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

        // Adaptive Contrast Toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = "Динамически подстраиваться под фон",
                    style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary, fontWeight = FontWeight.Medium)
                )
                Text(
                    text = "Следит за читаемостью при смене палитры и оттенков фона",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                )
            }
            ExpressiveGlassSwitch(
                checked = styleConfig.lyricsAdaptiveContrastEnabled,
                onCheckedChange = { v -> onUpdateStyle { it.copy(lyricsAdaptiveContrastEnabled = v) } },
                modifier = Modifier.testTag("lyrics_adaptive_contrast_switch")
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
            Text(
                text = "Готовые пресеты",
                style = MaterialTheme.typography.labelMedium.copy(color = TextMuted)
            )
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
                            if (isPresetSelected) accentColor.copy(alpha = 0.5f) else SpecularStroke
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
                    text = "Цвета (${safeStops.size}/3)",
                    style = MaterialTheme.typography.labelMedium.copy(color = TextMuted)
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
