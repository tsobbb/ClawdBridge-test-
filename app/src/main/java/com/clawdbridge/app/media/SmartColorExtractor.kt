package com.clawdbridge.app.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure-JVM honest color & monochrome extractor from 32x32 cover pixels.
 * Preserves black, white, and gray pixels instead of discarding them like Palette does.
 */
object SmartColorExtractor {

    data class Hsl(val h: Float, val s: Float, val l: Float)

    data class SmartPaletteResult(
        val isMonochrome: Boolean,
        val playerAccentRgb: Int,
        val paletteTriadRgb: List<Int>,
        val radialAnchorRgbs: List<Int>,
        val paletteExtendedRgb: List<Int> = paletteTriadRgb,
        val spatialGrid3x3Rgb: List<Int> = List(9) { 0x18181B },
        val darkPixelRatio: Float = 0f
    )

    val MONOCHROME_DOTS_RGB = listOf(0x525252, 0xA3A3A3, 0xF5F5F5)
    val MONOCHROME_EXTENDED_RGB = listOf(0x060606, 0x181818, 0x4E4E4E, 0x7A7A7A, 0xB4B4B4, 0xEBEBEB)
    const val MONOCHROME_ACCENT_RGB = 0xF5F5F5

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
        val sat = s.coerceIn(0f, 1f)
        val light = l.coerceIn(0f, 1f)
        val c = (1f - abs(2f * light - 1f)) * sat
        val x = c * (1f - abs((normH / 60f) % 2f - 1f))
        val m = light - c / 2f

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

    fun extractFromPixels(pixels: IntArray, width: Int = 32, height: Int = 32): SmartPaletteResult {
        if (pixels.isEmpty() || width <= 0 || height <= 0) {
            return SmartPaletteResult(
                isMonochrome = true,
                playerAccentRgb = MONOCHROME_ACCENT_RGB,
                paletteTriadRgb = MONOCHROME_DOTS_RGB,
                radialAnchorRgbs = listOf(0x181818, 0x3A3A3A, 0x262626, 0x525252)
            )
        }

        val binCount = 16
        val binWeight = FloatArray(binCount)
        val binSin = FloatArray(binCount)
        val binCos = FloatArray(binCount)
        val binSat = FloatArray(binCount)
        val binLight = FloatArray(binCount)
        val binCountPixels = IntArray(binCount)

        // Quadrant accumulators for Android < 13 Canvas fallback
        val qR = LongArray(4)
        val qG = LongArray(4)
        val qB = LongArray(4)
        val qCount = IntArray(4)

        // 3x3 Spatial Zone accumulators (9 zones)
        val gR = LongArray(9)
        val gG = LongArray(9)
        val gB = LongArray(9)
        val gCount = IntArray(9)

        // Track highest-chroma highlight cluster across all pixels so tiny contrasting details (e.g. cyan on red/black) survive
        var peakChromaScore = 0f
        var peakChromaRgb = -1
        var warmestDarkL = 1f
        var shadowToneRgb = -1
        var peakLightL = 0f
        var highlightToneRgb = -1

        var totalOpaque = 0
        var colorfulCount = 0
        var darkPixelCount = 0
        var lightPixelCount = 0

        val halfW = (width / 2).coerceAtLeast(1)
        val halfH = (height / 2).coerceAtLeast(1)

        for (idx in pixels.indices) {
            val argb = pixels[idx]
            val alpha = (argb ushr 24) and 0xFF
            if (alpha < 128) continue

            val rgb = argb and 0xFFFFFF
            val r = (rgb shr 16) and 0xFF
            val g = (rgb shr 8) and 0xFF
            val b = rgb and 0xFF

            val x = idx % width
            val y = idx / width
            val qIdx = (if (y >= halfH) 2 else 0) + (if (x >= halfW) 1 else 0)
            qR[qIdx] += r
            qG[qIdx] += g
            qB[qIdx] += b
            qCount[qIdx]++

            val gx = ((x * 3) / width).coerceIn(0, 2)
            val gy = ((y * 3) / height).coerceIn(0, 2)
            val gIdx = gy * 3 + gx
            gR[gIdx] += r
            gG[gIdx] += g
            gB[gIdx] += b
            gCount[gIdx]++

            totalOpaque++
            val maxC = max(r / 255f, max(g / 255f, b / 255f))
            val minC = min(r / 255f, min(g / 255f, b / 255f))
            val chroma = maxC - minC
            val hsvS = if (maxC > 1e-5f) chroma / maxC else 0f
            val hsl = rgbToHsl(rgb)
            if (hsl.l < 0.24f) darkPixelCount++
            if (hsl.l > 0.72f) lightPixelCount++

            if (hsl.l in 0.06f..0.28f && chroma >= 0.055f && hsvS >= 0.20f && hsl.l < warmestDarkL) {
                warmestDarkL = hsl.l
                shadowToneRgb = rgb
            }
            if (hsl.l in 0.55f..0.90f && chroma >= 0.055f && hsvS >= 0.20f && hsl.l > peakLightL) {
                peakLightL = hsl.l
                highlightToneRgb = rgb
            }

            // Require RGB chroma >= 0.055 AND HSV saturation >= 0.20 so dark teal (14,42,43) registers while dark/foggy grays stay B&W
            val isPaleCreamPaper = hsl.s < 0.35f && hsl.l > 0.78f && chroma < 0.14f
            val isRealColorful = !isPaleCreamPaper && chroma >= 0.055f && hsvS >= 0.20f && hsl.l in 0.03f..0.90f
            if (isRealColorful) {
                colorfulCount++
                val chromaScore = chroma * hsl.s * (1.0f - abs(hsl.l - 0.52f) * 0.5f)
                if (chromaScore > peakChromaScore) {
                    peakChromaScore = chromaScore
                    peakChromaRgb = rgb
                }
                val bin = ((hsl.h / (360f / binCount)).toInt()).coerceIn(0, binCount - 1)
                val weight = (hsl.s * hsl.s * 3.5f + chroma * 1.8f + 0.15f) * (1.0f - abs(hsl.l - 0.50f) * 0.40f)
                val rad = hsl.h * (PI.toFloat() / 180f)
                binWeight[bin] += weight
                binSin[bin] += sin(rad) * weight
                binCos[bin] += cos(rad) * weight
                binSat[bin] += hsl.s * weight
                binLight[bin] += hsl.l * weight
                binCountPixels[bin]++
            }
        }

        val anchors = (0 until 4).map { q ->
            if (qCount[q] > 0) {
                val r = (qR[q] / qCount[q]).toInt().coerceIn(0, 255)
                val g = (qG[q] / qCount[q]).toInt().coerceIn(0, 255)
                val b = (qB[q] / qCount[q]).toInt().coerceIn(0, 255)
                (r shl 16) or (g shl 8) or b
            } else {
                0x18181B
            }
        }

        val spatialGrid = (0 until 9).map { g ->
            if (gCount[g] > 0) {
                val r = (gR[g] / gCount[g]).toInt().coerceIn(0, 255)
                val green = (gG[g] / gCount[g]).toInt().coerceIn(0, 255)
                val b = (gB[g] / gCount[g]).toInt().coerceIn(0, 255)
                (r shl 16) or (green shl 8) or b
            } else {
                0x14161D
            }
        }

        if (totalOpaque == 0) {
            return SmartPaletteResult(
                isMonochrome = true,
                playerAccentRgb = MONOCHROME_ACCENT_RGB,
                paletteTriadRgb = MONOCHROME_DOTS_RGB,
                radialAnchorRgbs = anchors,
                paletteExtendedRgb = MONOCHROME_EXTENDED_RGB,
                spatialGrid3x3Rgb = spatialGrid
            )
        }

        val darkRatio = if (totalOpaque > 0) (darkPixelCount.toFloat() / totalOpaque.toFloat()).coerceIn(0f, 1f) else 0f
        val colorfulRatio = colorfulCount.toFloat() / totalOpaque.toFloat()
        val rankedBins = (0 until binCount)
            .filter { binWeight[it] > 0f && binCountPixels[it] > 0 }
            .sortedByDescending { binWeight[it] }

        // Pure B&W / dark-fog / pale-paper cover (< 2% genuinely colorful pixels) -> strict achromatic neutral (S == 0f)
        if (colorfulRatio < 0.02f || rankedBins.isEmpty()) {
            val monoAnchors = anchors.map { a ->
                val l = rgbToHsl(a).l.coerceIn(0.02f, 0.85f)
                hslToRgb(0f, 0f, l)
            }
            val monoGrid = spatialGrid.map { cell ->
                val l = rgbToHsl(cell).l.coerceIn(0.02f, 0.85f)
                hslToRgb(0f, 0f, l)
            }
            return SmartPaletteResult(
                isMonochrome = true,
                playerAccentRgb = MONOCHROME_ACCENT_RGB,
                paletteTriadRgb = MONOCHROME_DOTS_RGB,
                radialAnchorRgbs = monoAnchors,
                paletteExtendedRgb = MONOCHROME_EXTENDED_RGB,
                spatialGrid3x3Rgb = monoGrid,
                darkPixelRatio = darkRatio
            )
        }

        // Section 3.2: Colorful cover -> keep EXACT hue of dominant color cluster, adjust L to 0.72..0.82
        fun clusterHue(bin: Int): Float {
            val deg = atan2(binSin[bin], binCos[bin]) * (180f / PI.toFloat())
            return ((deg % 360f) + 360f) % 360f
        }

        fun clusterSat(bin: Int): Float {
            return (binSat[bin] / binWeight[bin]).coerceIn(0.50f, 0.90f)
        }

        fun clusterLight(bin: Int): Float {
            return (binLight[bin] / binWeight[bin]).coerceIn(0.24f, 0.80f)
        }

        val topBin = rankedBins.first()
        val topHue = clusterHue(topBin)
        val topSat = clusterSat(topBin)
        val topWeight = binWeight[topBin]

        // Preserve exact Hue of strongest cluster; normalize Lightness strictly to 0.72..0.82 for >= 4.5:1 contrast
        val playerAccentRgb = hslToRgb(
            h = topHue,
            s = topSat.coerceIn(0.55f, 0.88f),
            l = clusterLight(topBin).coerceIn(0.72f, 0.82f)
        )

        fun hueBinDistance(a: Int, b: Int): Int {
            val d = abs(a - b)
            return min(d, binCount - d)
        }

        val distinctClusters = mutableListOf(topBin)
        for (candidate in rankedBins.drop(1)) {
            if (binWeight[candidate] >= topWeight * 0.14f &&
                distinctClusters.all { hueBinDistance(it, candidate) >= 2 }
            ) {
                distinctClusters.add(candidate)
                if (distinctClusters.size == 3) break
            }
        }

        val dots = when {
            distinctClusters.size >= 3 -> {
                distinctClusters.map { bin ->
                    hslToRgb(
                        h = clusterHue(bin),
                        s = clusterSat(bin),
                        l = clusterLight(bin).coerceIn(0.32f, 0.80f)
                    )
                }
            }
            distinctClusters.size == 2 -> {
                val b0 = distinctClusters[0]
                val b1 = distinctClusters[1]
                val c0 = hslToRgb(clusterHue(b0), clusterSat(b0), clusterLight(b0).coerceIn(0.30f, 0.72f))
                val c1 = hslToRgb(clusterHue(b1), clusterSat(b1), clusterLight(b1).coerceIn(0.45f, 0.80f))
                val c2 = if (darkPixelCount > totalOpaque * 0.30f) {
                    hslToRgb(clusterHue(b0), clusterSat(b0).coerceAtMost(0.70f), 0.24f)
                } else {
                    hslToRgb(clusterHue(b0), clusterSat(b0), 0.76f)
                }
                listOf(c2, c0, c1)
            }
            else -> {
                // Single-hue cover (e.g., black + scarlet red or white + green): dark -> true mid -> bright tint
                val darkTone = hslToRgb(topHue, (topSat * 0.85f).coerceIn(0.45f, 0.80f), 0.26f)
                val midTone = hslToRgb(topHue, topSat, clusterLight(topBin).coerceIn(0.46f, 0.60f))
                val brightTone = if (lightPixelCount > totalOpaque * 0.35f) {
                    0xE4E4E7
                } else {
                    hslToRgb(topHue, topSat.coerceIn(0.55f, 0.85f), 0.76f)
                }
                listOf(darkTone, midTone, brightTone)
            }
        }

        // Extended 6-color palette: select spatially & hue-distinct anchors (dominant, contrasting zone peak,
        // vibrant rare detail, deep shadow, bright/pastel highlight, companion) so multi-hue covers stay rich
        fun hueDegDist(a: Float, b: Float): Float {
            val d = abs(a - b)
            return min(d, 360f - d)
        }

        val extendedClusters = mutableListOf(topBin)
        for (candidate in rankedBins.drop(1)) {
            val candHue = clusterHue(candidate)
            if (binWeight[candidate] >= topWeight * 0.02f &&
                extendedClusters.all { hueBinDistance(it, candidate) >= 2 && hueDegDist(clusterHue(it), candHue) >= 25f }
            ) {
                extendedClusters.add(candidate)
                if (extendedClusters.size == 4) break
            }
        }

        val extended = linkedSetOf<Int>()
        val selectedHues = mutableListOf(topHue)
        extended.add(
            hslToRgb(topHue, topSat.coerceIn(0.55f, 0.90f), clusterLight(topBin).coerceIn(0.36f, 0.56f))
        )
        for (bin in extendedClusters.drop(1)) {
            val h = clusterHue(bin)
            selectedHues.add(h)
            extended.add(
                hslToRgb(h, clusterSat(bin).coerceIn(0.52f, 0.90f), clusterLight(bin).coerceIn(0.36f, 0.62f))
            )
        }

        // Spatial quadrant/3x3 contrast scan: catches vibrant zones (e.g. red scarf on emerald cloak, warm lantern on cool dusk)
        // even when a muted midtone covers >70% of pixels
        val spatialCandidates = (anchors + spatialGrid).mapNotNull { rgb ->
            val r = ((rgb shr 16) and 0xFF) / 255f
            val g = ((rgb shr 8) and 0xFF) / 255f
            val b = (rgb and 0xFF) / 255f
            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            val chroma = maxC - minC
            val hsvS = if (maxC > 1e-5f) chroma / maxC else 0f
            val hsl = rgbToHsl(rgb)
            if (chroma >= 0.055f && hsvS >= 0.20f && hsl.l in 0.08f..0.84f) {
                val minHueSep = selectedHues.minOfOrNull { hueDegDist(it, hsl.h) } ?: 180f
                val contrastScore = chroma * hsl.s * (0.4f + (minHueSep / 90f).coerceAtMost(1.8f))
                Triple(rgb, hsl, contrastScore)
            } else null
        }.sortedByDescending { it.third }

        for ((_, sHsl, _) in spatialCandidates) {
            if (extended.size >= 4) break
            if (selectedHues.all { hueDegDist(it, sHsl.h) >= 25f }) {
                selectedHues.add(sHsl.h)
                extended.add(hslToRgb(sHsl.h, sHsl.s.coerceIn(0.54f, 0.90f), sHsl.l.coerceIn(0.38f, 0.64f)))
            }
        }

        if (peakChromaRgb != -1) {
            val peakHsl = rgbToHsl(peakChromaRgb)
            if (selectedHues.all { hueDegDist(it, peakHsl.h) >= 25f } || extended.size < 3) {
                selectedHues.add(peakHsl.h)
                extended.add(hslToRgb(peakHsl.h, peakHsl.s.coerceIn(0.60f, 0.92f), peakHsl.l.coerceIn(0.42f, 0.65f)))
            }
        }
        val shadowTargetL = if (darkRatio >= 0.12f) 0.045f else 0.12f
        if (shadowToneRgb != -1) {
            val shadowHsl = rgbToHsl(shadowToneRgb)
            extended.add(
                hslToRgb(
                    shadowHsl.h,
                    shadowHsl.s.coerceIn(0.32f, 0.68f),
                    if (darkRatio >= 0.12f) min(shadowHsl.l, 0.06f).coerceAtLeast(0.03f) else 0.14f
                )
            )
        } else {
            extended.add(hslToRgb(topHue, (topSat * 0.45f).coerceAtMost(0.45f), shadowTargetL))
        }
        if (highlightToneRgb != -1) {
            val hlHsl = rgbToHsl(highlightToneRgb)
            extended.add(hslToRgb(hlHsl.h, hlHsl.s.coerceIn(0.48f, 0.88f), hlHsl.l.coerceIn(0.56f, 0.74f)))
        } else {
            extended.add(hslToRgb(topHue, (topSat * 0.58f).coerceIn(0.36f, 0.70f), 0.64f))
        }

        // Vary depth by Saturation & Lightness strictly within +/- 8 deg (never arbitrary brown/yellow shifts)
        val extendedList = extended.toMutableList()
        val depthVariations = listOf(
            Triple(0f, (topSat * 0.78f).coerceIn(0.45f, 0.85f), shadowTargetL),
            Triple(5f, topSat.coerceIn(0.58f, 0.90f), 0.36f),
            Triple(-5f, (topSat * 0.92f).coerceIn(0.50f, 0.88f), 0.56f),
            Triple(8f, (topSat * 0.65f).coerceIn(0.38f, 0.75f), 0.24f),
            Triple(-8f, topSat.coerceIn(0.52f, 0.88f), 0.44f)
        )
        var varIdx = 0
        while (extendedList.size < 6 && varIdx < depthVariations.size) {
            val (dH, sat, light) = depthVariations[varIdx++]
            extendedList.add(hslToRgb((topHue + dH + 360f) % 360f, sat, light))
        }

        return SmartPaletteResult(
            isMonochrome = false,
            playerAccentRgb = playerAccentRgb,
            paletteTriadRgb = dots,
            radialAnchorRgbs = anchors,
            paletteExtendedRgb = extendedList.take(6),
            spatialGrid3x3Rgb = spatialGrid,
            darkPixelRatio = darkRatio
        )
    }
}

/**
 * Generates ultra-fast 64x64 Box/Stack-blurred textures preserving true cover colors (black, white, chroma)
 * for smooth BitmapShader(TileMode.MIRROR) GPU flow rendering.
 */
object ArtworkBlurHelper {

    fun createBlurred64Texture(source: Bitmap, radius: Int = 14): Bitmap {
        val size = 64
        val sw = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            source.config == Bitmap.Config.HARDWARE
        ) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            source
        }

        val scaled = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(scaled)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(sw, Rect(0, 0, sw.width, sw.height), Rect(0, 0, size, size), paint)
        if (sw !== source && !sw.isRecycled) sw.recycle()

        val pixels = IntArray(size * size)
        scaled.getPixels(pixels, 0, size, 0, 0, size, size)

        // Two fast separable BoxBlur passes (~Gaussian StackBlur approximation) on 64x64 (<0.4ms on CPU)
        val temp = IntArray(size * size)
        val r = radius.coerceIn(4, 24)
        fastBoxBlurHorizontal(pixels, temp, size, size, r)
        fastBoxBlurVertical(temp, pixels, size, size, r)
        fastBoxBlurHorizontal(pixels, temp, size, size, r / 2 + 2)
        fastBoxBlurVertical(temp, pixels, size, size, r / 2 + 2)

        scaled.setPixels(pixels, 0, size, 0, 0, size, size)
        return scaled
    }

    /**
     * Produces a lightweight ARGB_8888 bitmap (default 144x144) safe for GPU Modifier.blur()
     * so Android 13 renders Apple Music ambient layers at full 60/120 FPS without sampling huge bitmaps.
     */
    fun createDownscaledBlurSource(source: Bitmap, targetSize: Int = 144): Bitmap {
        val sw = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            source.config == Bitmap.Config.HARDWARE
        ) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            source
        }
        val out = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(sw, Rect(0, 0, sw.width, sw.height), Rect(0, 0, targetSize, targetSize), paint)
        if (sw !== source && !sw.isRecycled) sw.recycle()
        return out
    }

    fun extractPixels32(source: Bitmap): IntArray {
        val size = 32
        val sw = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            source.config == Bitmap.Config.HARDWARE
        ) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            source
        }
        val scaled = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(scaled)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(sw, Rect(0, 0, sw.width, sw.height), Rect(0, 0, size, size), paint)
        if (sw !== source && !sw.isRecycled) sw.recycle()

        val pixels = IntArray(size * size)
        scaled.getPixels(pixels, 0, size, 0, 0, size, size)
        scaled.recycle()
        return pixels
    }

    const val APPLE_INNER_SIZE = 384
    const val APPLE_UNBOUNDED_PAD = 24
    const val APPLE_TOTAL_SIZE = APPLE_INNER_SIZE + APPLE_UNBOUNDED_PAD * 2
    const val APPLE_BLUR_RADIUS = 7
    const val APPLE_BLUR_PASSES = 3

    const val APPLE_LIQUID_MAP_SIZE = 64
    const val APPLE_LIQUID_BLUR_RADIUS = 10
    const val APPLE_LIQUID_BLUR_PASSES = 4

    /**
     * Pure-JVM clamped separable Float-space blur producing an ultra-soft, noise-free
     * cover color map without lifting black points or leaving recognizable contours.
     */
    fun buildContrastiveLiquidColorMapPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        radius: Int = APPLE_LIQUID_BLUR_RADIUS,
        passes: Int = APPLE_LIQUID_BLUR_PASSES,
        onStepCheck: (() -> Unit)? = null
    ): IntArray {
        val len = width * height
        if (width <= 1 || height <= 1 || pixels.size < len) return pixels.copyOf()

        val rBuf = FloatArray(len)
        val gBuf = FloatArray(len)
        val bBuf = FloatArray(len)
        for (i in 0 until len) {
            val p = pixels[i]
            rBuf[i] = ((p shr 16) and 0xFF) / 255f
            gBuf[i] = ((p shr 8) and 0xFF) / 255f
            bBuf[i] = (p and 0xFF) / 255f
        }

        val tmpR = FloatArray(len)
        val tmpG = FloatArray(len)
        val tmpB = FloatArray(len)
        val r = radius.coerceIn(1, 32)
        val passCount = passes.coerceIn(1, 5)
        val invDiv = 1.0 / (r * 2 + 1)

        repeat(passCount) {
            onStepCheck?.invoke()
            // Horizontal clamped separable box pass
            for (y in 0 until height) {
                val rowOffset = y * width
                var rSum = 0.0
                var gSum = 0.0
                var bSum = 0.0
                for (kx in -r..r) {
                    val sx = kx.coerceIn(0, width - 1)
                    val idx = rowOffset + sx
                    rSum += rBuf[idx]
                    gSum += gBuf[idx]
                    bSum += bBuf[idx]
                }
                for (x in 0 until width) {
                    val dstIdx = rowOffset + x
                    tmpR[dstIdx] = (rSum * invDiv).toFloat()
                    tmpG[dstIdx] = (gSum * invDiv).toFloat()
                    tmpB[dstIdx] = (bSum * invDiv).toFloat()

                    val outX = (x - r).coerceIn(0, width - 1)
                    val inX = (x + r + 1).coerceIn(0, width - 1)
                    val outIdx = rowOffset + outX
                    val inIdx = rowOffset + inX
                    rSum += rBuf[inIdx] - rBuf[outIdx]
                    gSum += gBuf[inIdx] - gBuf[outIdx]
                    bSum += bBuf[inIdx] - bBuf[outIdx]
                }
            }

            onStepCheck?.invoke()
            // Vertical clamped separable box pass
            for (x in 0 until width) {
                var rSum = 0.0
                var gSum = 0.0
                var bSum = 0.0
                for (ky in -r..r) {
                    val sy = ky.coerceIn(0, height - 1)
                    val idx = sy * width + x
                    rSum += tmpR[idx]
                    gSum += tmpG[idx]
                    bSum += tmpB[idx]
                }
                for (y in 0 until height) {
                    val dstIdx = y * width + x
                    rBuf[dstIdx] = (rSum * invDiv).toFloat()
                    gBuf[dstIdx] = (gSum * invDiv).toFloat()
                    bBuf[dstIdx] = (bSum * invDiv).toFloat()

                    val outY = (y - r).coerceIn(0, height - 1)
                    val inY = (y + r + 1).coerceIn(0, height - 1)
                    val outIdx = outY * width + x
                    val inIdx = inY * width + x
                    rSum += tmpR[inIdx] - tmpR[outIdx]
                    gSum += tmpG[inIdx] - tmpG[outIdx]
                    bSum += tmpB[inIdx] - tmpB[outIdx]
                }
            }
        }

        val out = IntArray(len)
        for (i in 0 until len) {
            val rByte = (rBuf[i].coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
            val gByte = (gBuf[i].coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
            val bByte = (bBuf[i].coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
            out[i] = (0xFF shl 24) or (rByte shl 16) or (gByte shl 8) or bByte
        }
        return out
    }

    /**
     * Prepares a 64x64 ultra-soft multi-pass blurred, subtly saturated ARGB_8888 cover texture (no noise, no padding)
     * for AppleMusicCoverBackdrop's TileMode.MIRROR 4-layer + Gaussian twist RuntimeShader.
     * Dissolves all faces, letters, and contours while preserving true #000000 shadows and real cover color masses.
     */
    fun createContrastiveLiquidColorMap(
        source: Bitmap,
        size: Int = APPLE_LIQUID_MAP_SIZE,
        radius: Int = APPLE_LIQUID_BLUR_RADIUS,
        passes: Int = APPLE_LIQUID_BLUR_PASSES,
        saturation: Float = 1.24f,
        contrast: Float = 1.12f,
        blackBias: Float = -6f,
        onStepCheck: (() -> Unit)? = null
    ): Bitmap {
        val safeSize = size.coerceIn(48, 256)
        val sw = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            source.config == Bitmap.Config.HARDWARE
        ) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            source
        }

        val srcW = sw.width.coerceAtLeast(1)
        val srcH = sw.height.coerceAtLeast(1)
        val cropSide = min(srcW, srcH)
        val cropLeft = (srcW - cropSide) / 2
        val cropTop = (srcH - cropSide) / 2

        val mapBmp = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(mapBmp)
        canvas.drawColor(android.graphics.Color.BLACK)

        val cm = ColorMatrix().apply { setSaturation(saturation.coerceIn(0.8f, 2.0f)) }
        val tr = (1f - contrast) * 127.5f + blackBias
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, tr,
                0f, contrast, 0f, 0f, tr,
                0f, 0f, contrast, 0f, tr,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(contrastMatrix)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(
            sw,
            Rect(cropLeft, cropTop, cropLeft + cropSide, cropTop + cropSide),
            Rect(0, 0, safeSize, safeSize),
            paint
        )
        if (sw !== source && !sw.isRecycled) sw.recycle()

        val pixels = IntArray(safeSize * safeSize)
        mapBmp.getPixels(pixels, 0, safeSize, 0, 0, safeSize, safeSize)
        val blurred = buildContrastiveLiquidColorMapPixels(
            pixels = pixels,
            width = safeSize,
            height = safeSize,
            radius = radius,
            passes = passes,
            onStepCheck = onStepCheck
        )
        mapBmp.setPixels(blurred, 0, safeSize, 0, 0, safeSize, safeSize)
        return mapBmp
    }

    data class TextureLuminanceMetrics(
        val meanLuminance: Float,
        val brightFraction: Float,
        val peakLuminance: Float,
        val topMeanLuminance: Float = meanLuminance,
        val topBrightFraction: Float = brightFraction,
        val bottomMeanLuminance: Float = meanLuminance,
        val bottomBrightFraction: Float = brightFraction
    )

    data class AppleBackdropTexture(
        val bitmap: Bitmap,
        val meanLuminance: Float,
        val brightFraction: Float,
        val peakLuminance: Float,
        val topMeanLuminance: Float = meanLuminance,
        val topBrightFraction: Float = brightFraction,
        val bottomMeanLuminance: Float = meanLuminance,
        val bottomBrightFraction: Float = brightFraction
    )

    fun measureTextureLuminance(
        pixels: IntArray,
        width: Int = 0,
        height: Int = 0
    ): TextureLuminanceMetrics {
        if (pixels.isEmpty()) {
            return TextureLuminanceMetrics(meanLuminance = 0f, brightFraction = 0f, peakLuminance = 0f)
        }
        val inferredSide = if (width <= 0 || height <= 0) {
            val s = kotlin.math.sqrt(pixels.size.toDouble()).toInt()
            if (s * s == pixels.size && s >= 16) s else 0
        } else {
            0
        }
        val w = if (width > 0 && height > 0) width else inferredSide
        val h = if (width > 0 && height > 0) height else inferredSide
        val hasGrid = w > 0 && h > 0 && pixels.size >= w * h

        val topMinY = (h * 0.06f).toInt()
        val topMaxY = (h * 0.30f).toInt()
        val botMinY = (h * 0.54f).toInt()
        val botMaxY = (h * 0.94f).toInt()
        val centerMinX = (w * 0.16f).toInt()
        val centerMaxX = (w * 0.84f).toInt()

        var sumLum = 0.0
        var brightCount = 0
        var opaqueWeightCount = 0
        var maxLum = 0f

        var topSum = 0.0
        var topBright = 0
        var topCount = 0
        var botSum = 0.0
        var botBright = 0
        var botCount = 0

        for (i in pixels.indices) {
            val p = pixels[i]
            val a = ((p ushr 24) and 0xFF) / 255f
            if (a < 0.25f) continue
            val r = ((p ushr 16) and 0xFF) / 255f
            val g = ((p ushr 8) and 0xFF) / 255f
            val b = (p and 0xFF) / 255f
            val lum = (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)
            sumLum += lum
            opaqueWeightCount++
            if (lum >= 0.56f) brightCount++
            if (lum > maxLum) maxLum = lum

            if (hasGrid && i < w * h) {
                val y = i / w
                val x = i % w
                if (x in centerMinX..centerMaxX) {
                    if (y in topMinY..topMaxY) {
                        topSum += lum
                        topCount++
                        if (lum >= 0.50f) topBright++
                    } else if (y in botMinY..botMaxY) {
                        botSum += lum
                        botCount++
                        if (lum >= 0.50f) botBright++
                    }
                }
            }
        }
        if (opaqueWeightCount == 0) {
            return TextureLuminanceMetrics(meanLuminance = 0f, brightFraction = 0f, peakLuminance = 0f)
        }
        val overallMean = (sumLum / opaqueWeightCount).toFloat().coerceIn(0f, 1f)
        val overallBright = (brightCount.toFloat() / opaqueWeightCount.toFloat()).coerceIn(0f, 1f)
        val topMean = if (topCount >= 16) (topSum / topCount).toFloat().coerceIn(0f, 1f) else overallMean
        val topBrightFrac = if (topCount >= 16) (topBright.toFloat() / topCount.toFloat()).coerceIn(0f, 1f) else overallBright
        val botMean = if (botCount >= 16) (botSum / botCount).toFloat().coerceIn(0f, 1f) else overallMean
        val botBrightFrac = if (botCount >= 16) (botBright.toFloat() / botCount.toFloat()).coerceIn(0f, 1f) else overallBright

        return TextureLuminanceMetrics(
            meanLuminance = overallMean,
            brightFraction = overallBright,
            peakLuminance = maxLum,
            topMeanLuminance = topMean,
            topBrightFraction = topBrightFrac,
            bottomMeanLuminance = botMean,
            bottomBrightFraction = botBrightFrac
        )
    }

    /**
     * Produces a 432x432 (384x384 inner cover + 24px transparent Unbounded halo) ARGB_8888 texture
     * with measured luminance stats for AppleMusicCoverBackdrop:
     * 1) Center-square crop + ColorMatrix (saturation + shadow-preserving contrast 1.18f + blackBias -10f);
     * 2) 3-pass separable Double-accumulated BoxBlur in premultiplied Float RGBA (r=7 -> crisp dark/bright pockets);
     * 3) Un-premultiply with monochromatic spatial TPDF dithering (±0.75/255) eliminating 8-bit dark/mono banding.
     */
    fun createBlurredAppleBackdropTexture(
        source: Bitmap,
        saturation: Float = 1.55f,
        contrast: Float = 1.18f,
        blackBias: Float = -10f,
        innerSize: Int = APPLE_INNER_SIZE,
        padPx: Int = APPLE_UNBOUNDED_PAD,
        radius: Int = APPLE_BLUR_RADIUS,
        passes: Int = APPLE_BLUR_PASSES,
        onStepCheck: (() -> Unit)? = null
    ): AppleBackdropTexture {
        val safeInner = innerSize.coerceIn(192, 512)
        val safePad = padPx.coerceIn(0, 64)
        val totalSize = safeInner + safePad * 2

        val sw = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            source.config == Bitmap.Config.HARDWARE
        ) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            source
        }

        val srcW = sw.width.coerceAtLeast(1)
        val srcH = sw.height.coerceAtLeast(1)
        val cropSide = min(srcW, srcH)
        val cropLeft = (srcW - cropSide) / 2
        val cropTop = (srcH - cropSide) / 2

        val innerBmp = Bitmap.createBitmap(safeInner, safeInner, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(innerBmp)
        canvas.drawColor(android.graphics.Color.BLACK)

        val cm = ColorMatrix().apply { setSaturation(saturation) }
        val tr = (1f - contrast) * 127.5f + blackBias
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, tr,
                0f, contrast, 0f, 0f, tr,
                0f, 0f, contrast, 0f, tr,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(contrastMatrix)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(
            sw,
            Rect(cropLeft, cropTop, cropLeft + cropSide, cropTop + cropSide),
            Rect(0, 0, safeInner, safeInner),
            paint
        )
        if (sw !== source && !sw.isRecycled) sw.recycle()

        val innerPixels = IntArray(safeInner * safeInner)
        innerBmp.getPixels(innerPixels, 0, safeInner, 0, 0, safeInner, safeInner)
        innerBmp.recycle()

        val outPixels = buildUnboundedBlurredArgbTexture(
            innerPixels = innerPixels,
            innerWidth = safeInner,
            innerHeight = safeInner,
            padPx = safePad,
            radius = radius,
            passes = passes,
            ditherAmplitude255 = 0.75f,
            onStepCheck = onStepCheck
        )
        val lumMetrics = measureTextureLuminance(outPixels, totalSize, totalSize)

        val outBitmap = Bitmap.createBitmap(totalSize, totalSize, Bitmap.Config.ARGB_8888)
        outBitmap.setPixels(outPixels, 0, totalSize, 0, 0, totalSize, totalSize)
        return AppleBackdropTexture(
            bitmap = outBitmap,
            meanLuminance = lumMetrics.meanLuminance,
            brightFraction = lumMetrics.brightFraction,
            peakLuminance = lumMetrics.peakLuminance,
            topMeanLuminance = lumMetrics.topMeanLuminance,
            topBrightFraction = lumMetrics.topBrightFraction,
            bottomMeanLuminance = lumMetrics.bottomMeanLuminance,
            bottomBrightFraction = lumMetrics.bottomBrightFraction
        )
    }

    fun createBlurredAppleTexture(
        source: Bitmap,
        saturation: Float = 1.55f,
        contrast: Float = 1.18f,
        blackBias: Float = -10f,
        innerSize: Int = APPLE_INNER_SIZE,
        padPx: Int = APPLE_UNBOUNDED_PAD,
        radius: Int = APPLE_BLUR_RADIUS,
        passes: Int = APPLE_BLUR_PASSES,
        onStepCheck: (() -> Unit)? = null
    ): Bitmap = createBlurredAppleBackdropTexture(
        source = source,
        saturation = saturation,
        contrast = contrast,
        blackBias = blackBias,
        innerSize = innerSize,
        padPx = padPx,
        radius = radius,
        passes = passes,
        onStepCheck = onStepCheck
    ).bitmap

    /**
     * Pure-JVM pipeline building an Unbounded transparent-padded blurred ARGB pixel buffer
     * in premultiplied Float space with TPDF triangular dithering back to ARGB_8888.
     */
    fun buildUnboundedBlurredArgbTexture(
        innerPixels: IntArray,
        innerWidth: Int,
        innerHeight: Int,
        padPx: Int = APPLE_UNBOUNDED_PAD,
        radius: Int = APPLE_BLUR_RADIUS,
        passes: Int = APPLE_BLUR_PASSES,
        ditherAmplitude255: Float = 0.75f,
        onStepCheck: (() -> Unit)? = null
    ): IntArray {
        val safePad = padPx.coerceAtLeast(0)
        val totalW = innerWidth + safePad * 2
        val totalH = innerHeight + safePad * 2
        val totalLen = totalW * totalH

        val rBuf = FloatArray(totalLen)
        val gBuf = FloatArray(totalLen)
        val bBuf = FloatArray(totalLen)
        val aBuf = FloatArray(totalLen)

        for (y in 0 until innerHeight) {
            val srcRow = y * innerWidth
            val dstRow = (y + safePad) * totalW + safePad
            for (x in 0 until innerWidth) {
                val p = innerPixels[srcRow + x]
                val a = ((p ushr 24) and 0xFF) / 255f
                val r = ((p ushr 16) and 0xFF) / 255f
                val g = ((p ushr 8) and 0xFF) / 255f
                val b = (p and 0xFF) / 255f
                val idx = dstRow + x
                aBuf[idx] = a
                rBuf[idx] = r * a
                gBuf[idx] = g * a
                bBuf[idx] = b * a
            }
        }

        blurPremultipliedFloatUnbounded(
            rBuf = rBuf,
            gBuf = gBuf,
            bBuf = bBuf,
            aBuf = aBuf,
            width = totalW,
            height = totalH,
            radius = radius,
            passes = passes,
            onStepCheck = onStepCheck
        )

        return packPremultipliedFloatToArgbDithered(
            rBuf = rBuf,
            gBuf = gBuf,
            bBuf = bBuf,
            aBuf = aBuf,
            width = totalW,
            height = totalH,
            ditherAmplitude255 = ditherAmplitude255
        )
    }

    /**
     * Multi-pass separable sliding-window box blur in premultiplied Float RGBA space with
     * Double sliding accumulators and zero outside-bounds samples (true Unbounded edge fade).
     */
    fun blurPremultipliedFloatUnbounded(
        rBuf: FloatArray,
        gBuf: FloatArray,
        bBuf: FloatArray,
        aBuf: FloatArray,
        width: Int,
        height: Int,
        radius: Int = APPLE_BLUR_RADIUS,
        passes: Int = APPLE_BLUR_PASSES,
        onStepCheck: (() -> Unit)? = null
    ) {
        if (width <= 1 || height <= 1) return
        val len = width * height
        if (rBuf.size < len || gBuf.size < len || bBuf.size < len || aBuf.size < len) return

        val r = radius.coerceIn(1, 64)
        val passCount = passes.coerceIn(1, 5)
        val tmpR = FloatArray(len)
        val tmpG = FloatArray(len)
        val tmpB = FloatArray(len)
        val tmpA = FloatArray(len)

        val invDiv = 1.0 / (r * 2 + 1)

        repeat(passCount) {
            onStepCheck?.invoke()
            // Horizontal pass (zero outside [0, width) -> true Unbounded transparency fade)
            for (y in 0 until height) {
                val rowOffset = y * width
                var rSum = 0.0
                var gSum = 0.0
                var bSum = 0.0
                var aSum = 0.0
                val initMaxX = min(r, width - 1)
                for (kx in 0..initMaxX) {
                    val idx = rowOffset + kx
                    rSum += rBuf[idx]
                    gSum += gBuf[idx]
                    bSum += bBuf[idx]
                    aSum += aBuf[idx]
                }
                for (x in 0 until width) {
                    val dstIdx = rowOffset + x
                    tmpR[dstIdx] = (rSum * invDiv).toFloat()
                    tmpG[dstIdx] = (gSum * invDiv).toFloat()
                    tmpB[dstIdx] = (bSum * invDiv).toFloat()
                    tmpA[dstIdx] = (aSum * invDiv).toFloat()

                    val outX = x - r
                    if (outX >= 0) {
                        val outIdx = rowOffset + outX
                        rSum -= rBuf[outIdx]
                        gSum -= gBuf[outIdx]
                        bSum -= bBuf[outIdx]
                        aSum -= aBuf[outIdx]
                    }
                    val inX = x + r + 1
                    if (inX < width) {
                        val inIdx = rowOffset + inX
                        rSum += rBuf[inIdx]
                        gSum += gBuf[inIdx]
                        bSum += bBuf[inIdx]
                        aSum += aBuf[inIdx]
                    }
                }
            }

            onStepCheck?.invoke()
            // Vertical pass (zero outside [0, height))
            for (x in 0 until width) {
                var rSum = 0.0
                var gSum = 0.0
                var bSum = 0.0
                var aSum = 0.0
                val initMaxY = min(r, height - 1)
                for (ky in 0..initMaxY) {
                    val idx = ky * width + x
                    rSum += tmpR[idx]
                    gSum += tmpG[idx]
                    bSum += tmpB[idx]
                    aSum += tmpA[idx]
                }
                for (y in 0 until height) {
                    val dstIdx = y * width + x
                    rBuf[dstIdx] = (rSum * invDiv).toFloat()
                    gBuf[dstIdx] = (gSum * invDiv).toFloat()
                    bBuf[dstIdx] = (bSum * invDiv).toFloat()
                    aBuf[dstIdx] = (aSum * invDiv).toFloat()

                    val outY = y - r
                    if (outY >= 0) {
                        val outIdx = outY * width + x
                        rSum -= tmpR[outIdx]
                        gSum -= tmpG[outIdx]
                        bSum -= tmpB[outIdx]
                        aSum -= tmpA[outIdx]
                    }
                    val inY = y + r + 1
                    if (inY < height) {
                        val inIdx = inY * width + x
                        rSum += tmpR[inIdx]
                        gSum += tmpG[inIdx]
                        bSum += tmpB[inIdx]
                        aSum += tmpA[inIdx]
                    }
                }
            }
        }
    }

    /**
     * Un-premultiplies Float RGBA and packs to ARGB_8888 with monochromatic triangular PDF
     * dithering (±0.75/255 by default) so dark and monochrome covers remain 100% band-free.
     */
    fun packPremultipliedFloatToArgbDithered(
        rBuf: FloatArray,
        gBuf: FloatArray,
        bBuf: FloatArray,
        aBuf: FloatArray,
        width: Int,
        height: Int,
        ditherAmplitude255: Float = 0.75f
    ): IntArray {
        val len = width * height
        val out = IntArray(len)
        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                val idx = rowOffset + x
                val alphaF = aBuf[idx].coerceIn(0f, 1f)
                if (alphaF < 1e-4f) {
                    out[idx] = 0
                    continue
                }
                val invA = 1f / alphaF
                val rf = (rBuf[idx] * invA).coerceIn(0f, 1f)
                val gf = (gBuf[idx] * invA).coerceIn(0f, 1f)
                val bf = (bBuf[idx] * invA).coerceIn(0f, 1f)

                // Monochromatic spatial TPDF noise keeps grayscale strictly neutral (R==G==B)
                val tpdf = if (ditherAmplitude255 > 0f) {
                    val u1 = spatialHash01(x, y, 0x1357)
                    val u2 = spatialHash01(x, y, 0x2468)
                    (u1 + u2 - 1f) * ditherAmplitude255
                } else {
                    0f
                }

                val rByte = (rf * 255f + 0.5f + tpdf).toInt().coerceIn(0, 255)
                val gByte = (gf * 255f + 0.5f + tpdf).toInt().coerceIn(0, 255)
                val bByte = (bf * 255f + 0.5f + tpdf).toInt().coerceIn(0, 255)
                val aByte = (alphaF * 255f + 0.5f + tpdf * 0.5f).toInt().coerceIn(0, 255)
                out[idx] = (aByte shl 24) or (rByte shl 16) or (gByte shl 8) or bByte
            }
        }
        return out
    }

    private fun spatialHash01(x: Int, y: Int, salt: Int): Float {
        var h = x * 374761393 + y * 668265263 + salt * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFFFF) / 16777216f
    }

    /**
     * Pure-JVM O(W*H) clamped multi-pass separable box blur approximating a true Gaussian blur
     * without transparent/dark edge bleed or banding.
     */
    fun blurPixelsMultiPass(
        pixels: IntArray,
        width: Int,
        height: Int,
        radius: Int = 13,
        passes: Int = 3
    ) {
        if (width <= 1 || height <= 1 || pixels.size < width * height) return
        val r = radius.coerceIn(1, 64)
        val passCount = passes.coerceIn(1, 5)
        val temp = IntArray(width * height)
        repeat(passCount) {
            fastBoxBlurHorizontal(pixels, temp, width, height, r)
            fastBoxBlurVertical(temp, pixels, width, height, r)
        }
    }

    private fun fastBoxBlurHorizontal(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int) {
        val div = radius * 2 + 1
        val halfDiv = div / 2
        for (y in 0 until h) {
            val rowOffset = y * w
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (kx in -radius..radius) {
                val sx = kx.coerceIn(0, w - 1)
                val p = src[rowOffset + sx]
                rSum += (p shr 16) and 0xFF
                gSum += (p shr 8) and 0xFF
                bSum += p and 0xFF
            }
            for (x in 0 until w) {
                val r = ((rSum + halfDiv) / div).coerceIn(0, 255)
                val g = ((gSum + halfDiv) / div).coerceIn(0, 255)
                val b = ((bSum + halfDiv) / div).coerceIn(0, 255)
                dst[rowOffset + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

                val outX = (x - radius).coerceIn(0, w - 1)
                val inX = (x + radius + 1).coerceIn(0, w - 1)
                val pOut = src[rowOffset + outX]
                val pIn = src[rowOffset + inX]
                rSum += ((pIn shr 16) and 0xFF) - ((pOut shr 16) and 0xFF)
                gSum += ((pIn shr 8) and 0xFF) - ((pOut shr 8) and 0xFF)
                bSum += (pIn and 0xFF) - (pOut and 0xFF)
            }
        }
    }

    private fun fastBoxBlurVertical(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int) {
        val div = radius * 2 + 1
        val halfDiv = div / 2
        for (x in 0 until w) {
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (ky in -radius..radius) {
                val sy = ky.coerceIn(0, h - 1)
                val p = src[sy * w + x]
                rSum += (p shr 16) and 0xFF
                gSum += (p shr 8) and 0xFF
                bSum += p and 0xFF
            }
            for (y in 0 until h) {
                val r = ((rSum + halfDiv) / div).coerceIn(0, 255)
                val g = ((gSum + halfDiv) / div).coerceIn(0, 255)
                val b = ((bSum + halfDiv) / div).coerceIn(0, 255)
                dst[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

                val outY = (y - radius).coerceIn(0, h - 1)
                val inY = (y + radius + 1).coerceIn(0, h - 1)
                val pOut = src[outY * w + x]
                val pIn = src[inY * w + x]
                rSum += ((pIn shr 16) and 0xFF) - ((pOut shr 16) and 0xFF)
                gSum += ((pIn shr 8) and 0xFF) - ((pOut shr 8) and 0xFF)
                bSum += (pIn and 0xFF) - (pOut and 0xFF)
            }
        }
    }
}
