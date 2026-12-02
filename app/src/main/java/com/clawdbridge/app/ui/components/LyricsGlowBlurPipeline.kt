package com.clawdbridge.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Shader as AndroidShader
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import com.clawdbridge.app.lyrics.LyricsLine
import com.clawdbridge.app.state.LyricsGlowLevel
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal val FixedMotionScale = object : MotionDurationScale {
    override val scaleFactor: Float = 1f
}

internal data class LyricGlowPresetSpec(
    val enabled: Boolean,
    val primaryBlurDp: Float,
    val primaryAlpha: Float,
    val secondaryBlurDp: Float,
    val secondaryAlpha: Float,
    val fallbackBlurPx: Float,
    val fallbackAlpha: Float
)

internal fun computeLyricGlowSpec(glowLevel: LyricsGlowLevel): LyricGlowPresetSpec = when (glowLevel) {
    LyricsGlowLevel.OFF -> LyricGlowPresetSpec(
        enabled = false,
        primaryBlurDp = 0f,
        primaryAlpha = 0f,
        secondaryBlurDp = 0f,
        secondaryAlpha = 0f,
        fallbackBlurPx = 0f,
        fallbackAlpha = 0f
    )
    LyricsGlowLevel.SOFT -> LyricGlowPresetSpec(
        enabled = true,
        primaryBlurDp = 7.2f,
        primaryAlpha = 0.24f,
        secondaryBlurDp = 0f,
        secondaryAlpha = 0f,
        fallbackBlurPx = 8f,
        fallbackAlpha = 0.16f
    )
    LyricsGlowLevel.BRIGHT -> LyricGlowPresetSpec(
        enabled = true,
        primaryBlurDp = 5.5f,
        primaryAlpha = 0.20f,
        secondaryBlurDp = 9.8f,
        secondaryAlpha = 0.24f,
        fallbackBlurPx = 12f,
        fallbackAlpha = 0.22f
    )
}

internal data class LyricSweepSegment(
    val wordOrdinal: Int,
    val startMs: Long,
    val endMs: Long,
    val charStart: Float,
    val charEnd: Float
)

internal data class LyricSweepSchedule(
    val startMs: Long,
    val endMs: Long,
    val textLength: Int,
    val durationMs: Long,
    val segments: List<LyricSweepSegment>,
    val wordTimingByOrdinal: Map<Int, LyricSweepSegment>
) {
    fun evalContinuousProgress(positionMs: Long): Float {
        if (textLength <= 0) return 0f
        val clampedPos = if (durationMs > 0L) positionMs.coerceIn(0L, durationMs) else positionMs.coerceAtLeast(0L)
        val effStart = segments.firstOrNull()?.startMs ?: startMs
        val effEnd = segments.lastOrNull()?.endMs ?: endMs
        val span = (effEnd - effStart).coerceAtLeast(250L).toFloat()
        return ((clampedPos - effStart).toFloat() / span).coerceIn(0f, 1f)
    }

    fun evalCharCursor(positionMs: Long): Float {
        if (textLength <= 0) return 0f
        val clampedPos = if (durationMs > 0L) positionMs.coerceIn(0L, durationMs) else positionMs.coerceAtLeast(0L)
        if (segments.isEmpty()) {
            val span = (endMs - startMs).coerceAtLeast(250L).toFloat()
            val t = ((clampedPos - startMs).toFloat() / span).coerceIn(0f, 1f)
            return textLength.toFloat() * t
        }
        if (clampedPos <= segments.first().startMs) return 0f
        if (clampedPos >= segments.last().endMs) return textLength.toFloat()
        for (i in segments.indices) {
            val seg = segments[i]
            if (clampedPos <= seg.startMs) {
                return if (i > 0) segments[i - 1].charEnd else seg.charStart
            }
            if (clampedPos <= seg.endMs) {
                val span = (seg.endMs - seg.startMs).coerceAtLeast(1L).toFloat()
                val frac = ((clampedPos - seg.startMs).toFloat() / span).coerceIn(0f, 1f)
                return seg.charStart + (seg.charEnd - seg.charStart) * frac
            }
        }
        return textLength.toFloat()
    }

    fun evalWordProgress(wordOrdinal: Int, positionMs: Long): Float {
        if (wordOrdinal < 0) return 1f
        val seg = wordTimingByOrdinal[wordOrdinal] ?: return 1f
        val clampedPos = if (durationMs > 0L) positionMs.coerceIn(0L, durationMs) else positionMs.coerceAtLeast(0L)
        val totalSpan = (endMs - startMs).coerceAtLeast(250L).toFloat()
        val progress = ((clampedPos - startMs).toFloat() / totalSpan).coerceIn(0f, 1f)
        val startFrac = ((seg.startMs - startMs).toFloat() / totalSpan).coerceIn(0f, 0.96f)
        val endFrac = ((seg.endMs - startMs).toFloat() / totalSpan).coerceIn(startFrac + 0.03f, 1f)
        return smoothstepHighlight(startFrac - 0.04f, endFrac, progress)
    }
}

internal fun buildLyricSweepSchedule(
    line: LyricsLine,
    nextLineTimeMs: Long,
    durationMs: Long = 0L
): LyricSweepSchedule {
    val text = line.text
    val textLen = text.length
    val rawDur = (nextLineTimeMs - line.timeMs).coerceAtLeast(300L)
    val singingDur = (rawDur * 0.85f).coerceAtMost(5500f).coerceAtLeast(250f)

    if (line.words.isNotEmpty() && textLen > 0) {
        val words = line.words
        val effectiveEndMs = maxOf(
            line.timeMs + singingDur.toLong(),
            words.last().startMs + 250L
        ).coerceAtMost(nextLineTimeMs.coerceAtLeast(line.timeMs + 300L))
        val segments = ArrayList<LyricSweepSegment>(words.size)
        val byOrdinal = HashMap<Int, LyricSweepSegment>(words.size)
        var charCursor = 0
        for (i in words.indices) {
            val w = words[i]
            val wStart = w.startMs
            val wEnd = (words.getOrNull(i + 1)?.startMs ?: effectiveEndMs).coerceAtLeast(wStart + 25L)
            val trimmed = w.text.trim()
            val segStartChar = charCursor.toFloat()
            val nextCursor = if (trimmed.isNotEmpty()) {
                val foundIdx = text.indexOf(trimmed, startIndex = charCursor, ignoreCase = true)
                if (foundIdx >= 0) {
                    (foundIdx + trimmed.length).coerceIn(charCursor, textLen)
                } else {
                    (((i + 1).toFloat() / words.size.toFloat()) * textLen.toFloat()).toInt().coerceIn(charCursor, textLen)
                }
            } else {
                (charCursor + w.text.length).coerceIn(charCursor, textLen)
            }
            val segEndChar = if (i == words.lastIndex) textLen.toFloat() else nextCursor.toFloat()
            charCursor = nextCursor
            val seg = LyricSweepSegment(
                wordOrdinal = i,
                startMs = wStart,
                endMs = wEnd,
                charStart = segStartChar,
                charEnd = segEndChar.coerceAtLeast(segStartChar)
            )
            segments += seg
            byOrdinal[i] = seg
        }
        return LyricSweepSchedule(
            startMs = line.timeMs,
            endMs = effectiveEndMs,
            textLength = textLen,
            durationMs = durationMs,
            segments = segments,
            wordTimingByOrdinal = byOrdinal
        )
    }

    val tokens = tokenizeLyricWords(text)
    val wordTokens = tokens.filter { it.isWord }
    val endMs = line.timeMs + singingDur.toLong()
    if (wordTokens.isEmpty() || textLen == 0) {
        return LyricSweepSchedule(
            startMs = line.timeMs,
            endMs = endMs,
            textLength = textLen,
            durationMs = durationMs,
            segments = emptyList(),
            wordTimingByOrdinal = emptyMap()
        )
    }

    val totalWeight = wordTokens.sumOf { (it.text.length.coerceAtLeast(1) + 0.5).toDouble() }.toFloat().coerceAtLeast(1f)
    val segments = ArrayList<LyricSweepSegment>(wordTokens.size)
    val byOrdinal = HashMap<Int, LyricSweepSegment>(wordTokens.size)
    var accWeight = 0f
    var textOffset = 0
    var segStartChar = 0f
    for (tok in tokens) {
        val tokEnd = (textOffset + tok.text.length).coerceAtMost(textLen)
        if (tok.isWord) {
            val weight = tok.text.length.coerceAtLeast(1) + 0.5f
            val sMs = line.timeMs + (singingDur * (accWeight / totalWeight)).toLong()
            accWeight += weight
            val eMs = (line.timeMs + (singingDur * (accWeight / totalWeight)).toLong()).coerceAtLeast(sMs + 25L)
            val isLastWord = tok.wordOrdinal == wordTokens.last().wordOrdinal
            val segEndChar = if (isLastWord) textLen.toFloat() else tokEnd.toFloat()
            val seg = LyricSweepSegment(
                wordOrdinal = tok.wordOrdinal,
                startMs = sMs,
                endMs = eMs,
                charStart = segStartChar,
                charEnd = segEndChar.coerceAtLeast(segStartChar)
            )
            segments += seg
            byOrdinal[tok.wordOrdinal] = seg
            segStartChar = segEndChar
        }
        textOffset = tokEnd
    }
    return LyricSweepSchedule(
        startMs = line.timeMs,
        endMs = endMs,
        textLength = textLen,
        durationMs = durationMs,
        segments = segments,
        wordTimingByOrdinal = byOrdinal
    )
}

/**
 * Zero-allocation reusable horizontal sweep & glint shader cache updated strictly via
 * [android.graphics.Shader.setLocalMatrix] during draw phase.
 */
internal class SweepMaskShaderCache {
    private val maskMatrix = Matrix()
    private var cachedSungArgb = 0
    private var cachedUnsungArgb = 0
    private var cachedHalfFeather = -1f
    private var maskShader: LinearGradient? = null
    private var maskBrush: ShaderBrush? = null

    private val glintMatrix = Matrix()
    private var cachedGlintArgb = 0
    private var cachedGlintHalf = -1f
    private var glintShader: LinearGradient? = null
    private var glintBrush: ShaderBrush? = null

    fun obtainMaskBrush(
        sungArgb: Int,
        unsungArgb: Int,
        halfFeather: Float,
        edgeX: Float,
        isRtl: Boolean
    ): ShaderBrush {
        var shader = maskShader
        var brush = maskBrush
        if (shader == null || brush == null ||
            sungArgb != cachedSungArgb ||
            unsungArgb != cachedUnsungArgb ||
            abs(halfFeather - cachedHalfFeather) > 0.5f
        ) {
            shader = LinearGradient(
                -halfFeather,
                0f,
                halfFeather,
                0f,
                intArrayOf(sungArgb, unsungArgb),
                null,
                AndroidShader.TileMode.CLAMP
            )
            brush = ShaderBrush(shader)
            cachedSungArgb = sungArgb
            cachedUnsungArgb = unsungArgb
            cachedHalfFeather = halfFeather
            maskShader = shader
            maskBrush = brush
        }
        maskMatrix.reset()
        if (isRtl) {
            maskMatrix.setScale(-1f, 1f)
            maskMatrix.postTranslate(edgeX, 0f)
        } else {
            maskMatrix.setTranslate(edgeX, 0f)
        }
        shader.setLocalMatrix(maskMatrix)
        return brush
    }

    fun obtainGlintBrush(
        glintArgb: Int,
        halfSpan: Float,
        edgeX: Float
    ): ShaderBrush {
        var shader = glintShader
        var brush = glintBrush
        if (shader == null || brush == null ||
            glintArgb != cachedGlintArgb ||
            abs(halfSpan - cachedGlintHalf) > 0.5f
        ) {
            shader = LinearGradient(
                -halfSpan,
                0f,
                halfSpan,
                0f,
                intArrayOf(0, glintArgb, 0),
                null,
                AndroidShader.TileMode.CLAMP
            )
            brush = ShaderBrush(shader)
            cachedGlintArgb = glintArgb
            cachedGlintHalf = halfSpan
            glintShader = shader
            glintBrush = brush
        }
        glintMatrix.setTranslate(edgeX, 0f)
        shader.setLocalMatrix(glintMatrix)
        return brush
    }
}

/**
 * Draws pre-blurred glow bitmaps with optional horizontal sweep mask using native ComposeShader(DST_IN)
 * and PorterDuffColorFilter(MULTIPLY) — zero nested saveLayer, zero Offscreen FBO for single-color glow,
 * and zero BlendMode.DstIn black-backing hardware artifacts.
 */
internal class LineGlowSweepRenderer {
    private val nativePaint = android.graphics.Paint(
        android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG
    ).apply {
        isFilterBitmap = true
        isAntiAlias = true
    }
    private val bmpMatrix = Matrix()
    private val maskMatrix = Matrix()
    private var cachedMaskFeather = -1f
    private var maskShader: LinearGradient? = null
    private var cachedTintArgb = Int.MIN_VALUE
    private var cachedColorFilter: PorterDuffColorFilter? = null

    fun drawBitmap(
        drawScope: DrawScope,
        bmp: PreBlurredGlowBitmap,
        dstX: Float,
        dstY: Float,
        alpha: Float,
        tintColor: Color?,
        sweepEdgeX: Float? = null,
        halfFeather: Float = 0f,
        isRtl: Boolean = false
    ) {
        val clampedAlpha = alpha.coerceIn(0f, 1f)
        if (clampedAlpha <= 0.002f) return
        val dstW = ceil(bmp.image.width / bmp.scale).coerceAtLeast(1f)
        val dstH = ceil(bmp.image.height / bmp.scale).coerceAtLeast(1f)
        val invScale = 1f / bmp.scale.coerceAtLeast(0.01f)
        bmpMatrix.reset()
        bmpMatrix.setScale(invScale, invScale)
        bmpMatrix.postTranslate(dstX, dstY)
        val bShader = bmp.bitmapShader
        bShader.setLocalMatrix(bmpMatrix)

        val shaderToUse: AndroidShader = if (sweepEdgeX != null) {
            val safeFeather = halfFeather.coerceAtLeast(6f)
            var mShader = maskShader
            if (mShader == null || abs(safeFeather - cachedMaskFeather) > 0.5f) {
                mShader = LinearGradient(
                    -safeFeather,
                    0f,
                    safeFeather,
                    0f,
                    intArrayOf(android.graphics.Color.BLACK, android.graphics.Color.TRANSPARENT),
                    null,
                    AndroidShader.TileMode.CLAMP
                )
                maskShader = mShader
                cachedMaskFeather = safeFeather
            }
            maskMatrix.reset()
            if (isRtl) {
                maskMatrix.setScale(-1f, 1f)
                maskMatrix.postTranslate(sweepEdgeX, 0f)
            } else {
                maskMatrix.setTranslate(sweepEdgeX, 0f)
            }
            mShader.setLocalMatrix(maskMatrix)
            ComposeShader(bShader, mShader, PorterDuff.Mode.DST_IN)
        } else {
            bShader
        }

        val targetTintArgb = if (tintColor != null) {
            tintColor.toArgb() or 0xFF000000.toInt()
        } else {
            Int.MIN_VALUE
        }
        if (targetTintArgb != cachedTintArgb) {
            cachedTintArgb = targetTintArgb
            cachedColorFilter = if (targetTintArgb != Int.MIN_VALUE) {
                PorterDuffColorFilter(targetTintArgb, PorterDuff.Mode.MULTIPLY)
            } else {
                null
            }
        }

        nativePaint.shader = shaderToUse
        nativePaint.colorFilter = cachedColorFilter
        nativePaint.alpha = (clampedAlpha * 255f).roundToInt().coerceIn(0, 255)

        drawScope.drawContext.canvas.nativeCanvas.drawRect(
            dstX,
            dstY,
            dstX + dstW,
            dstY + dstH,
            nativePaint
        )
    }
}

internal class LetterCascadeVisualLine(
    val top: Float,
    val bottom: Float,
    val startOffset: Int,
    val endOffset: Int,
    val isRtl: Boolean,
    val cellLefts: FloatArray,
    val cellRights: FloatArray
)

internal class LetterCascadeGeometry(
    val charCount: Int,
    val lines: Array<LetterCascadeVisualLine>
) {
    companion object {
        fun fromLayout(layout: TextLayoutResult, widthPx: Float, heightPx: Float): LetterCascadeGeometry {
            val len = layout.layoutInput.text.length
            val lineCount = layout.lineCount
            if (len <= 0 || lineCount <= 0) return LetterCascadeGeometry(len, emptyArray())
            val lines = Array(lineCount) { visLine ->
                val top = if (visLine == 0) 0f else layout.getLineTop(visLine)
                val bottom = if (visLine == lineCount - 1) heightPx else layout.getLineBottom(visLine)
                val startOffset = layout.getLineStart(visLine).coerceIn(0, len)
                val endOffset = layout.getLineEnd(visLine, visibleEnd = true).coerceIn(startOffset, len)
                val count = (endOffset - startOffset).coerceAtLeast(0)
                val isRtl = layout.getParagraphDirection(visLine) == ResolvedTextDirection.Rtl
                val lefts = FloatArray(count)
                val rights = FloatArray(count)
                if (count > 0) {
                    var cursorEdge = if (isRtl) widthPx else 0f
                    for (idx in 0 until count) {
                        val charIdx = startOffset + idx
                        val box = layout.getBoundingBox(charIdx)
                        val nextBox = if (charIdx + 1 < endOffset) layout.getBoundingBox(charIdx + 1) else null
                        if (isRtl) {
                            val cellR = cursorEdge
                            val cellL = if (nextBox == null) 0f else ((box.left + nextBox.right) * 0.5f).coerceIn(0f, cellR)
                            lefts[idx] = cellL
                            rights[idx] = cellR
                            cursorEdge = cellL
                        } else {
                            val cellL = cursorEdge
                            val cellR = if (nextBox == null) widthPx else ((box.right + nextBox.left) * 0.5f).coerceIn(cellL, widthPx)
                            lefts[idx] = cellL
                            rights[idx] = cellR
                            cursorEdge = cellR
                        }
                    }
                }
                LetterCascadeVisualLine(
                    top = top,
                    bottom = bottom,
                    startOffset = startOffset,
                    endOffset = endOffset,
                    isRtl = isRtl,
                    cellLefts = lefts,
                    cellRights = rights
                )
            }
            return LetterCascadeGeometry(len, lines)
        }
    }
}

internal class WordSliceRect(
    val wordOrdinal: Int,
    val clipLeft: Float,
    val clipTop: Float,
    val clipRight: Float,
    val clipBottom: Float,
    val pivotX: Float,
    val pivotY: Float
)

internal class WordCascadeGeometry(
    val slices: Array<WordSliceRect>
) {
    companion object {
        fun fromLayout(
            layout: TextLayoutResult,
            line: LyricsLine,
            widthPx: Float,
            heightPx: Float
        ): WordCascadeGeometry {
            val text = layout.layoutInput.text.text
            val textLen = text.length
            val lineCount = layout.lineCount
            if (textLen <= 0 || lineCount <= 0) return WordCascadeGeometry(emptyArray())

            data class CharWordSpan(val start: Int, val end: Int, val wordOrdinal: Int)
            val spans = ArrayList<CharWordSpan>(16)

            if (line.words.isNotEmpty()) {
                var cursor = 0
                val words = line.words
                for (i in words.indices) {
                    val trimmed = words[i].text.trim()
                    if (trimmed.isEmpty()) continue
                    val idx = text.indexOf(trimmed, startIndex = cursor, ignoreCase = true)
                    val s = if (idx >= 0) idx else cursor.coerceAtMost(textLen)
                    var e = if (idx >= 0) (idx + trimmed.length).coerceAtMost(textLen) else textLen
                    while (e < textLen && !text[e].isWhitespace() && (i == words.lastIndex || text.indexOf(words[i + 1].text.trim(), startIndex = e, ignoreCase = true) > e)) {
                        // Include attached trailing punctuation before next space/word
                        if (text[e].isLetterOrDigit()) break
                        e++
                    }
                    if (e > s) {
                        spans += CharWordSpan(s, e, i)
                    }
                    cursor = e
                }
            } else {
                val tokens = tokenizeLyricWords(text)
                var pos = 0
                for (tok in tokens) {
                    val tokEnd = (pos + tok.text.length).coerceAtMost(textLen)
                    if (tok.isWord && tokEnd > pos) {
                        spans += CharWordSpan(pos, tokEnd, tok.wordOrdinal)
                    } else if (!tok.isWord && tok.text.any { !it.isWhitespace() } && spans.isNotEmpty()) {
                        val last = spans.removeAt(spans.lastIndex)
                        spans += last.copy(end = tokEnd)
                    }
                    pos = tokEnd
                }
            }

            if (spans.isEmpty()) return WordCascadeGeometry(emptyArray())

            val result = ArrayList<WordSliceRect>(spans.size)
            for (span in spans) {
                for (visLine in 0 until lineCount) {
                    val lineStart = layout.getLineStart(visLine).coerceIn(0, textLen)
                    val lineEnd = layout.getLineEnd(visLine, visibleEnd = true).coerceIn(lineStart, textLen)
                    val s = max(span.start, lineStart)
                    val e = min(span.end, lineEnd)
                    if (e <= s) continue

                    var minL = Float.POSITIVE_INFINITY
                    var maxR = Float.NEGATIVE_INFINITY
                    for (c in s until e) {
                        val box = layout.getBoundingBox(c)
                        if (box.right > box.left) {
                            if (box.left < minL) minL = box.left
                            if (box.right > maxR) maxR = box.right
                        }
                    }
                    if (!minL.isFinite() || !maxR.isFinite()) continue
                    val lineTop = if (visLine == 0) 0f else layout.getLineTop(visLine)
                    val lineBottom = if (visLine == lineCount - 1) heightPx else layout.getLineBottom(visLine)
                    val clipL = (minL - 1.5f).coerceAtLeast(0f)
                    val clipR = (maxR + 1.5f).coerceAtMost(widthPx.coerceAtLeast(1f))
                    result += WordSliceRect(
                        wordOrdinal = span.wordOrdinal,
                        clipLeft = clipL,
                        clipTop = lineTop,
                        clipRight = clipR,
                        clipBottom = lineBottom,
                        pivotX = (minL + maxR) * 0.5f,
                        pivotY = (lineTop + lineBottom) * 0.5f
                    )
                }
            }
            return WordCascadeGeometry(result.toTypedArray())
        }
    }
}

internal class PreBlurredGlowBitmap(
    val image: ImageBitmap,
    val androidBitmap: Bitmap,
    val unscaledPadPx: Float,
    val scale: Float,
    val textWidthPx: Float,
    val textHeightPx: Float
) {
    val bitmapShader: BitmapShader by lazy {
        BitmapShader(androidBitmap, AndroidShader.TileMode.CLAMP, AndroidShader.TileMode.CLAMP)
    }
}

internal class PreBlurredWordGlowBitmap(
    val slice: WordSliceRect,
    val bitmap: PreBlurredGlowBitmap
)

internal class PreBlurredLineGlowBitmap(
    val visLine: Int,
    val lineTop: Float,
    val lineBottom: Float,
    val bitmap: PreBlurredGlowBitmap
)

private val GLOW_BAYER_4X4 = floatArrayOf(
    0f / 16f, 8f / 16f, 2f / 16f, 10f / 16f,
    12f / 16f, 4f / 16f, 14f / 16f, 6f / 16f,
    3f / 16f, 11f / 16f, 1f / 16f, 9f / 16f,
    15f / 16f, 7f / 16f, 13f / 16f, 5f / 16f
)

internal data class GlowBitmapMetrics(
    val scale: Float,
    val radius: Int,
    val unscaledPadPx: Float,
    val bmpW: Int,
    val bmpH: Int
)

internal fun computeGlowBitmapMetrics(
    contentW: Float,
    contentH: Float,
    blurPx: Float
): GlowBitmapMetrics {
    var scale = 0.70f
    var sigmaBmp = (blurPx * scale).coerceAtLeast(1.5f)
    var radius = ((sqrt(3f * sigmaBmp * sigmaBmp + 1f) - 1f) * 0.5f).roundToInt().coerceIn(2, 30)
    var bmpPad = 4 * radius + 8
    var unscaledPad = bmpPad / scale
    val rawW = (contentW + unscaledPad * 2f) * scale
    val rawH = (contentH + unscaledPad * 2f) * scale
    if (rawW > 1280f || rawH > 840f) {
        val fitFactor = min(1280f / rawW, 840f / rawH).coerceIn(0.45f, 1f)
        scale *= fitFactor
        sigmaBmp = (blurPx * scale).coerceAtLeast(1.5f)
        radius = ((sqrt(3f * sigmaBmp * sigmaBmp + 1f) - 1f) * 0.5f).roundToInt().coerceIn(2, 30)
        bmpPad = 4 * radius + 8
        unscaledPad = bmpPad / scale
    }
    val bmpW = (ceil(contentW * scale).toInt() + bmpPad * 2).coerceIn(16, 1360)
    val bmpH = (ceil(contentH * scale).toInt() + bmpPad * 2).coerceIn(16, 920)
    return GlowBitmapMetrics(
        scale = scale,
        radius = radius,
        unscaledPadPx = unscaledPad,
        bmpW = bmpW,
        bmpH = bmpH
    )
}

private fun buildGlowLiftLut(boost: Float): FloatArray {
    val denom = 1f - exp(-boost)
    return FloatArray(256) { i ->
        val norm = i / 255f
        ((1f - exp(-norm * boost)) / denom) * 255f
    }
}

private val GLOW_LIFT_LUT_SOFT: FloatArray = buildGlowLiftLut(1.40f)
private val GLOW_LIFT_LUT_BRIGHT: FloatArray = buildGlowLiftLut(1.75f)

private fun sampleLiftLut(lut: FloatArray, raw0To255: Float): Float {
    val clamped = raw0To255.coerceIn(0f, 255f)
    val idx0 = clamped.toInt().coerceIn(0, 254)
    val frac = clamped - idx0
    return lut[idx0] + (lut[idx0 + 1] - lut[idx0]) * frac
}

/**
 * O(1)-per-pixel separable floating-point sliding-window box blur pass (used 4x to converge
 * to a smooth continuous Gaussian without integer truncation banding or edge clamping).
 */
internal fun boxBlurFloatChannelPass(
    src: FloatArray,
    dst: FloatArray,
    w: Int,
    h: Int,
    radius: Int
) {
    val invWindow = 1.0 / (radius * 2 + 1).toDouble()
    for (y in 0 until h) {
        val row = y * w
        var sum = 0.0
        for (kx in -radius..radius) {
            sum += src[row + kx.coerceIn(0, w - 1)].toDouble()
        }
        for (x in 0 until w) {
            dst[row + x] = (sum * invWindow).toFloat().coerceAtLeast(0f)
            val removeIdx = row + (x - radius).coerceIn(0, w - 1)
            val addIdx = row + (x + radius + 1).coerceIn(0, w - 1)
            sum += src[addIdx].toDouble() - src[removeIdx].toDouble()
        }
    }
    for (x in 0 until w) {
        var sum = 0.0
        for (ky in -radius..radius) {
            sum += dst[ky.coerceIn(0, h - 1) * w + x].toDouble()
        }
        for (y in 0 until h) {
            src[y * w + x] = (sum * invWindow).toFloat().coerceAtLeast(0f)
            val removeIdx = (y - radius).coerceIn(0, h - 1) * w + x
            val addIdx = (y + radius + 1).coerceIn(0, h - 1) * w + x
            sum += dst[addIdx].toDouble() - dst[removeIdx].toDouble()
        }
    }
}

private fun boxBlurFloatPremultipliedPass(
    srcA: FloatArray, srcR: FloatArray, srcG: FloatArray, srcB: FloatArray,
    dstA: FloatArray, dstR: FloatArray, dstG: FloatArray, dstB: FloatArray,
    w: Int,
    h: Int,
    radius: Int
) {
    val invWindow = 1.0 / (radius * 2 + 1).toDouble()
    for (y in 0 until h) {
        val row = y * w
        var sumA = 0.0
        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0
        for (kx in -radius..radius) {
            val idx = row + kx.coerceIn(0, w - 1)
            sumA += srcA[idx].toDouble()
            sumR += srcR[idx].toDouble()
            sumG += srcG[idx].toDouble()
            sumB += srcB[idx].toDouble()
        }
        for (x in 0 until w) {
            val outIdx = row + x
            dstA[outIdx] = (sumA * invWindow).toFloat().coerceAtLeast(0f)
            dstR[outIdx] = (sumR * invWindow).toFloat().coerceAtLeast(0f)
            dstG[outIdx] = (sumG * invWindow).toFloat().coerceAtLeast(0f)
            dstB[outIdx] = (sumB * invWindow).toFloat().coerceAtLeast(0f)

            val removeIdx = row + (x - radius).coerceIn(0, w - 1)
            val addIdx = row + (x + radius + 1).coerceIn(0, w - 1)
            sumA += srcA[addIdx].toDouble() - srcA[removeIdx].toDouble()
            sumR += srcR[addIdx].toDouble() - srcR[removeIdx].toDouble()
            sumG += srcG[addIdx].toDouble() - srcG[removeIdx].toDouble()
            sumB += srcB[addIdx].toDouble() - srcB[removeIdx].toDouble()
        }
    }
    for (x in 0 until w) {
        var sumA = 0.0
        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0
        for (ky in -radius..radius) {
            val idx = ky.coerceIn(0, h - 1) * w + x
            sumA += dstA[idx].toDouble()
            sumR += dstR[idx].toDouble()
            sumG += dstG[idx].toDouble()
            sumB += dstB[idx].toDouble()
        }
        for (y in 0 until h) {
            val outIdx = y * w + x
            srcA[outIdx] = (sumA * invWindow).toFloat().coerceAtLeast(0f)
            srcR[outIdx] = (sumR * invWindow).toFloat().coerceAtLeast(0f)
            srcG[outIdx] = (sumG * invWindow).toFloat().coerceAtLeast(0f)
            srcB[outIdx] = (sumB * invWindow).toFloat().coerceAtLeast(0f)

            val removeIdx = (y - radius).coerceIn(0, h - 1) * w + x
            val addIdx = (y + radius + 1).coerceIn(0, h - 1) * w + x
            sumA += dstA[addIdx].toDouble() - dstA[removeIdx].toDouble()
            sumR += dstR[addIdx].toDouble() - dstR[removeIdx].toDouble()
            sumG += dstG[addIdx].toDouble() - dstG[removeIdx].toDouble()
            sumB += dstB[addIdx].toDouble() - dstB[removeIdx].toDouble()
        }
    }
}

private fun blurWhiteBitmapAlphaGaussian(
    bitmap: Bitmap,
    pixels: IntArray,
    radius: Int,
    blurPx: Float
) {
    val bmpW = bitmap.width
    val bmpH = bitmap.height
    val count = bmpW * bmpH
    val srcA = FloatArray(count) { ((pixels[it] ushr 24) and 0xFF).toFloat() }
    val tmpA = FloatArray(count)
    repeat(4) {
        boxBlurFloatChannelPass(srcA, tmpA, bmpW, bmpH, radius)
    }

    val lut = if (blurPx >= 24f) GLOW_LIFT_LUT_BRIGHT else GLOW_LIFT_LUT_SOFT
    for (y in 0 until bmpH) {
        val bayerRow = (y and 3) shl 2
        val row = y * bmpW
        for (x in 0 until bmpW) {
            val raw = srcA[row + x]
            if (raw <= 0.002f) {
                pixels[row + x] = 0
            } else {
                val lifted = sampleLiftLut(lut, raw)
                val ditherScale = (lifted / 1.5f).coerceIn(0f, 1f)
                val dither = (GLOW_BAYER_4X4[bayerRow + (x and 3)] - 0.5f) * ditherScale
                val a = (lifted + dither).roundToInt().coerceIn(0, 255)
                pixels[row + x] = if (a == 0) 0 else (a shl 24) or 0x00FFFFFF
            }
        }
    }
    bitmap.setPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpH)
}

internal class GlowBitmapSeed(
    val bitmap: Bitmap,
    val pixels: IntArray,
    val metrics: GlowBitmapMetrics,
    val textW: Float,
    val textH: Float,
    val blurPx: Float,
    val isColored: Boolean
)

internal class WordGlowBitmapSeed(
    val slice: WordSliceRect,
    val seed: GlowBitmapSeed
)

internal class LineGlowBitmapSeed(
    val visLine: Int,
    val lineTop: Float,
    val lineBottom: Float,
    val seed: GlowBitmapSeed
)

internal class GlowRenderAssets(
    val wordBitmaps: List<PreBlurredWordGlowBitmap>? = null,
    val lineBitmaps: List<PreBlurredLineGlowBitmap>? = null,
    val whiteBitmap: PreBlurredGlowBitmap? = null,
    val coloredBitmap: PreBlurredGlowBitmap? = null
) {
    val maxUnscaledPadPx: Float
        get() = wordBitmaps?.maxOfOrNull { it.bitmap.unscaledPadPx }
            ?: lineBitmaps?.maxOfOrNull { it.bitmap.unscaledPadPx }
            ?: coloredBitmap?.unscaledPadPx
            ?: whiteBitmap?.unscaledPadPx
            ?: 0f
}

internal fun paintWhiteGlowSeed(
    layout: TextLayoutResult,
    blurPx: Float
): GlowBitmapSeed? {
    val textW = layout.size.width.toFloat()
    val textH = layout.size.height.toFloat()
    if (textW < 2f || textH < 2f) return null

    val metrics = computeGlowBitmapMetrics(textW, textH, blurPx)
    val bitmap = Bitmap.createBitmap(metrics.bmpW, metrics.bmpH, Bitmap.Config.ARGB_8888)
    val androidCanvas = android.graphics.Canvas(bitmap)
    val composeCanvas = ComposeCanvas(androidCanvas)
    composeCanvas.save()
    composeCanvas.scale(metrics.scale, metrics.scale)
    composeCanvas.translate(metrics.unscaledPadPx, metrics.unscaledPadPx)
    layout.multiParagraph.paint(canvas = composeCanvas, color = Color.White)
    composeCanvas.restore()

    val pixels = IntArray(metrics.bmpW * metrics.bmpH)
    bitmap.getPixels(pixels, 0, metrics.bmpW, 0, 0, metrics.bmpW, metrics.bmpH)
    return GlowBitmapSeed(bitmap, pixels, metrics, textW, textH, blurPx, isColored = false)
}

internal fun paintLineGlowSeeds(
    layout: TextLayoutResult,
    blurPx: Float
): List<LineGlowBitmapSeed> {
    val textW = layout.size.width.toFloat()
    val textH = layout.size.height.toFloat()
    val lineCount = layout.lineCount
    if (textW < 2f || textH < 2f || lineCount <= 0) return emptyList()

    val seeds = ArrayList<LineGlowBitmapSeed>(lineCount)
    for (visLine in 0 until lineCount) {
        val clipTop = if (visLine == 0) 0f else layout.getLineTop(visLine)
        val clipBottom = if (visLine == lineCount - 1) textH else layout.getLineBottom(visLine)
        val sliceH = (clipBottom - clipTop).coerceAtLeast(2f)
        val metrics = computeGlowBitmapMetrics(textW, sliceH, blurPx)
        val bitmap = Bitmap.createBitmap(metrics.bmpW, metrics.bmpH, Bitmap.Config.ARGB_8888)
        val androidCanvas = android.graphics.Canvas(bitmap)
        val composeCanvas = ComposeCanvas(androidCanvas)
        composeCanvas.save()
        composeCanvas.scale(metrics.scale, metrics.scale)
        composeCanvas.translate(metrics.unscaledPadPx, metrics.unscaledPadPx - clipTop)
        composeCanvas.clipRect(0f, clipTop, textW, clipBottom)
        layout.multiParagraph.paint(canvas = composeCanvas, color = Color.White)
        composeCanvas.restore()

        val pixels = IntArray(metrics.bmpW * metrics.bmpH)
        bitmap.getPixels(pixels, 0, metrics.bmpW, 0, 0, metrics.bmpW, metrics.bmpH)
        seeds += LineGlowBitmapSeed(
            visLine = visLine,
            lineTop = clipTop,
            lineBottom = clipBottom,
            seed = GlowBitmapSeed(bitmap, pixels, metrics, textW, sliceH, blurPx, isColored = false)
        )
    }
    return seeds
}

internal fun paintWordGlowSeeds(
    layout: TextLayoutResult,
    geometry: WordCascadeGeometry,
    blurPx: Float
): List<WordGlowBitmapSeed> {
    if (geometry.slices.isEmpty()) return emptyList()
    val seeds = ArrayList<WordGlowBitmapSeed>(geometry.slices.size)
    for (slice in geometry.slices) {
        val sliceW = (slice.clipRight - slice.clipLeft).coerceAtLeast(2f)
        val sliceH = (slice.clipBottom - slice.clipTop).coerceAtLeast(2f)
        val metrics = computeGlowBitmapMetrics(sliceW, sliceH, blurPx)
        val bitmap = Bitmap.createBitmap(metrics.bmpW, metrics.bmpH, Bitmap.Config.ARGB_8888)
        val androidCanvas = android.graphics.Canvas(bitmap)
        val composeCanvas = ComposeCanvas(androidCanvas)
        composeCanvas.save()
        composeCanvas.scale(metrics.scale, metrics.scale)
        composeCanvas.translate(metrics.unscaledPadPx - slice.clipLeft, metrics.unscaledPadPx - slice.clipTop)
        composeCanvas.clipRect(slice.clipLeft, slice.clipTop, slice.clipRight, slice.clipBottom)
        layout.multiParagraph.paint(canvas = composeCanvas, color = Color.White)
        composeCanvas.restore()

        val pixels = IntArray(metrics.bmpW * metrics.bmpH)
        bitmap.getPixels(pixels, 0, metrics.bmpW, 0, 0, metrics.bmpW, metrics.bmpH)
        seeds += WordGlowBitmapSeed(
            slice = slice,
            seed = GlowBitmapSeed(bitmap, pixels, metrics, sliceW, sliceH, blurPx, isColored = false)
        )
    }
    return seeds
}

internal fun paintColoredGlowSeed(
    layout: TextLayoutResult,
    blurPx: Float,
    glowColors: List<Color>
): GlowBitmapSeed? {
    val textW = layout.size.width.toFloat()
    val textH = layout.size.height.toFloat()
    if (textW < 2f || textH < 2f) return null

    val metrics = computeGlowBitmapMetrics(textW, textH, blurPx)
    val bitmap = Bitmap.createBitmap(metrics.bmpW, metrics.bmpH, Bitmap.Config.ARGB_8888)
    val androidCanvas = android.graphics.Canvas(bitmap)
    val composeCanvas = ComposeCanvas(androidCanvas)
    composeCanvas.save()
    composeCanvas.scale(metrics.scale, metrics.scale)
    composeCanvas.translate(metrics.unscaledPadPx, metrics.unscaledPadPx)
    if (glowColors.size >= 2) {
        val brush = Brush.horizontalGradient(
            colors = glowColors,
            startX = 0f,
            endX = textW.coerceAtLeast(1f)
        )
        layout.multiParagraph.paint(canvas = composeCanvas, brush = brush)
    } else {
        layout.multiParagraph.paint(canvas = composeCanvas, color = glowColors.firstOrNull() ?: Color.White)
    }
    composeCanvas.restore()

    val pixels = IntArray(metrics.bmpW * metrics.bmpH)
    bitmap.getPixels(pixels, 0, metrics.bmpW, 0, 0, metrics.bmpW, metrics.bmpH)
    return GlowBitmapSeed(bitmap, pixels, metrics, textW, textH, blurPx, isColored = true)
}

internal fun finishGlowSeedBlur(seed: GlowBitmapSeed): PreBlurredGlowBitmap {
    val metrics = seed.metrics
    val pixels = seed.pixels
    if (!seed.isColored) {
        blurWhiteBitmapAlphaGaussian(seed.bitmap, pixels, metrics.radius, seed.blurPx)
    } else {
        val count = metrics.bmpW * metrics.bmpH
        val srcA = FloatArray(count)
        val srcR = FloatArray(count)
        val srcG = FloatArray(count)
        val srcB = FloatArray(count)
        for (i in 0 until count) {
            val px = pixels[i]
            val a = (px ushr 24) and 0xFF
            if (a > 0) {
                val af = a.toFloat()
                val alphaFrac = af / 255f
                srcA[i] = af
                srcR[i] = ((px ushr 16) and 0xFF) * alphaFrac
                srcG[i] = ((px ushr 8) and 0xFF) * alphaFrac
                srcB[i] = (px and 0xFF) * alphaFrac
            }
        }
        val dstA = FloatArray(count)
        val dstR = FloatArray(count)
        val dstG = FloatArray(count)
        val dstB = FloatArray(count)
        repeat(4) {
            boxBlurFloatPremultipliedPass(srcA, srcR, srcG, srcB, dstA, dstR, dstG, dstB, metrics.bmpW, metrics.bmpH, metrics.radius)
        }
        val lut = if (seed.blurPx >= 24f) GLOW_LIFT_LUT_BRIGHT else GLOW_LIFT_LUT_SOFT
        for (y in 0 until metrics.bmpH) {
            val bayerRow = (y and 3) shl 2
            val row = y * metrics.bmpW
            for (x in 0 until metrics.bmpW) {
                val idx = row + x
                val aRaw = srcA[idx]
                if (aRaw <= 0.002f) {
                    pixels[idx] = 0
                } else {
                    val invA = 1f / aRaw
                    val r01 = (srcR[idx] * invA).coerceIn(0f, 255f)
                    val g01 = (srcG[idx] * invA).coerceIn(0f, 255f)
                    val b01 = (srcB[idx] * invA).coerceIn(0f, 255f)
                    val lifted = sampleLiftLut(lut, aRaw)
                    val ditherScale = (lifted / 1.5f).coerceIn(0f, 1f)
                    val dither = (GLOW_BAYER_4X4[bayerRow + (x and 3)] - 0.5f) * ditherScale
                    val a = (lifted + dither).roundToInt().coerceIn(0, 255)
                    if (a == 0) {
                        pixels[idx] = 0
                    } else {
                        val r = r01.roundToInt().coerceIn(0, 255)
                        val g = g01.roundToInt().coerceIn(0, 255)
                        val b = b01.roundToInt().coerceIn(0, 255)
                        pixels[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }
        }
        seed.bitmap.setPixels(pixels, 0, metrics.bmpW, 0, 0, metrics.bmpW, metrics.bmpH)
    }

    return PreBlurredGlowBitmap(
        image = seed.bitmap.asImageBitmap(),
        androidBitmap = seed.bitmap,
        unscaledPadPx = metrics.unscaledPadPx,
        scale = metrics.scale,
        textWidthPx = seed.textW,
        textHeightPx = seed.textH
    )
}

/**
 * True continuous horizontal light sweep across visual lines (pixel-proportional, zero glyph jumps,
 * zero per-frame Shader/Brush allocations).
 */
internal fun DrawScope.drawKaraokeBeamSweepMask(
    textLayout: TextLayoutResult,
    continuousProgress: Float,
    sungAlpha: Float,
    unsungAlpha: Float,
    featherPx: Float,
    glintColor: Color,
    shaderCache: SweepMaskShaderCache,
    padLeftPx: Float = 0f,
    padTopPx: Float = 0f
) {
    val len = textLayout.layoutInput.text.length
    val lineCount = textLayout.lineCount
    if (len <= 0 || lineCount <= 0) return

    if (continuousProgress <= 0.0005f) {
        drawRect(color = Color.Black.copy(alpha = unsungAlpha.coerceIn(0f, 1f)), blendMode = BlendMode.DstIn)
        return
    }
    if (continuousProgress >= 0.9995f) {
        drawRect(color = Color.Black.copy(alpha = sungAlpha.coerceIn(0f, 1f)), blendMode = BlendMode.DstIn)
        return
    }

    var totalLineWidth = 0f
    for (v in 0 until lineCount) {
        val lw = (textLayout.getLineRight(v) - textLayout.getLineLeft(v)).coerceAtLeast(1f)
        totalLineWidth += lw
    }
    val beamPx = (continuousProgress.coerceIn(0f, 1f) * totalLineWidth.coerceAtLeast(1f))
    val halfFeather = (featherPx * 0.5f).coerceAtLeast(6f)
    val sungMask = Color.Black.copy(alpha = sungAlpha.coerceIn(0f, 1f))
    val unsungMask = Color.Black.copy(alpha = unsungAlpha.coerceIn(0f, 1f))
    val sungArgb = sungMask.toArgb()
    val unsungArgb = unsungMask.toArgb()
    val glintArgb = glintColor.toArgb()

    var accWidth = 0f
    for (visLine in 0 until lineCount) {
        val top = if (visLine == 0) 0f else padTopPx + textLayout.getLineTop(visLine)
        val bottom = if (visLine == lineCount - 1) size.height else padTopPx + textLayout.getLineBottom(visLine)
        val bandHeight = (bottom - top).coerceAtLeast(0f)
        if (bandHeight <= 0f) continue

        val lineLeft = padLeftPx + textLayout.getLineLeft(visLine)
        val lineRight = padLeftPx + textLayout.getLineRight(visLine)
        val lineW = (lineRight - lineLeft).coerceAtLeast(1f)
        val lineStartPx = accWidth
        val lineEndPx = accWidth + lineW
        accWidth = lineEndPx

        when {
            beamPx >= lineEndPx -> {
                drawRect(
                    color = sungMask,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, bandHeight),
                    blendMode = BlendMode.DstIn
                )
            }
            beamPx <= lineStartPx -> {
                drawRect(
                    color = unsungMask,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, bandHeight),
                    blendMode = BlendMode.DstIn
                )
            }
            else -> {
                val localFrac = ((beamPx - lineStartPx) / lineW).coerceIn(0f, 1f)
                val isRtl = textLayout.getParagraphDirection(visLine) == ResolvedTextDirection.Rtl
                val edgeX = if (isRtl) {
                    lineRight - lineW * localFrac
                } else {
                    lineLeft + lineW * localFrac
                }

                if (glintColor.alpha > 0.01f) {
                    val glintBrush = shaderCache.obtainGlintBrush(
                        glintArgb = glintArgb,
                        halfSpan = halfFeather * 1.1f,
                        edgeX = edgeX
                    )
                    drawRect(
                        brush = glintBrush,
                        topLeft = Offset(0f, top),
                        size = Size(size.width, bandHeight),
                        blendMode = BlendMode.SrcAtop
                    )
                }

                val maskBrush = shaderCache.obtainMaskBrush(
                    sungArgb = sungArgb,
                    unsungArgb = unsungArgb,
                    halfFeather = halfFeather,
                    edgeX = edgeX,
                    isRtl = isRtl
                )
                drawRect(
                    brush = maskBrush,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, bandHeight),
                    blendMode = BlendMode.DstIn
                )
            }
        }
    }
}

/**
 * Optimized sequential letter-by-letter cascade reveal using precomputed glyph cell intervals
 * with O(1) prefix & suffix batching (issues only ~4-6 draw calls instead of 60+ per frame).
 */
internal fun ContentDrawScope.drawLetterCascadeMask(
    geometry: LetterCascadeGeometry,
    charCursor: Float,
    sungAlpha: Float,
    unsungAlpha: Float,
    highlightColor: Color
) {
    val len = geometry.charCount
    val lines = geometry.lines
    if (len <= 0 || lines.isEmpty()) return

    if (charCursor <= 0.001f) {
        drawRect(color = Color.Black.copy(alpha = unsungAlpha.coerceIn(0f, 1f)), blendMode = BlendMode.DstIn)
        return
    }
    if (charCursor >= len.toFloat() - 0.001f) {
        drawRect(color = Color.Black.copy(alpha = sungAlpha.coerceIn(0f, 1f)), blendMode = BlendMode.DstIn)
        return
    }

    val cascadeWidth = 2.6f
    val sungMask = Color.Black.copy(alpha = sungAlpha.coerceIn(0f, 1f))
    val unsungMask = Color.Black.copy(alpha = unsungAlpha.coerceIn(0f, 1f))

    for (lineGeom in lines) {
        val top = lineGeom.top
        val bottom = if (lineGeom === lines.last()) size.height else lineGeom.bottom
        val bandHeight = (bottom - top).coerceAtLeast(0f)
        if (bandHeight <= 0f) continue

        val startOffset = lineGeom.startOffset
        val endOffset = lineGeom.endOffset
        val lefts = lineGeom.cellLefts
        val rights = lineGeom.cellRights
        val count = lefts.size
        if (endOffset <= startOffset || count == 0) {
            drawRect(
                color = unsungMask,
                topLeft = Offset(0f, top),
                size = Size(size.width, bandHeight),
                blendMode = BlendMode.DstIn
            )
            continue
        }

        val lastCharProgress = ((charCursor - (endOffset - 1).toFloat()) / cascadeWidth + 0.5f).coerceIn(0f, 1f)
        val firstCharProgress = ((charCursor - startOffset.toFloat()) / cascadeWidth + 0.5f).coerceIn(0f, 1f)

        if (lastCharProgress >= 0.999f) {
            drawRect(
                color = sungMask,
                topLeft = Offset(0f, top),
                size = Size(size.width, bandHeight),
                blendMode = BlendMode.DstIn
            )
            continue
        }
        if (firstCharProgress <= 0.001f) {
            drawRect(
                color = unsungMask,
                topLeft = Offset(0f, top),
                size = Size(size.width, bandHeight),
                blendMode = BlendMode.DstIn
            )
            continue
        }

        // Batch fully completed prefix & fully unreached suffix into 2 single drawRect calls
        val firstTransIdx = (((charCursor - 0.499f * cascadeWidth) - startOffset).toInt() + 1).coerceIn(0, count)
        val lastTransIdx = (((charCursor + 0.499f * cascadeWidth) - startOffset).toInt()).coerceIn(-1, count - 1)

        if (firstTransIdx > 0) {
            if (lineGeom.isRtl) {
                val pLeft = rights[firstTransIdx - 1]
                val pWidth = (size.width - pLeft).coerceAtLeast(0f)
                if (pWidth > 0.1f) {
                    drawRect(
                        color = sungMask,
                        topLeft = Offset(pLeft, top),
                        size = Size(pWidth, bandHeight),
                        blendMode = BlendMode.DstIn
                    )
                }
            } else {
                val pRight = rights[firstTransIdx - 1]
                if (pRight > 0.1f) {
                    drawRect(
                        color = sungMask,
                        topLeft = Offset(0f, top),
                        size = Size(pRight, bandHeight),
                        blendMode = BlendMode.DstIn
                    )
                }
            }
        }

        val suffixStart = max(lastTransIdx + 1, firstTransIdx)
        if (suffixStart < count) {
            if (lineGeom.isRtl) {
                val sRight = rights[suffixStart]
                if (sRight > 0.1f) {
                    drawRect(
                        color = unsungMask,
                        topLeft = Offset(0f, top),
                        size = Size(sRight, bandHeight),
                        blendMode = BlendMode.DstIn
                    )
                }
            } else {
                val sLeft = lefts[suffixStart]
                val sWidth = (size.width - sLeft).coerceAtLeast(0f)
                if (sWidth > 0.1f) {
                    drawRect(
                        color = unsungMask,
                        topLeft = Offset(sLeft, top),
                        size = Size(sWidth, bandHeight),
                        blendMode = BlendMode.DstIn
                    )
                }
            }
        }

        val transStart = firstTransIdx
        val transEnd = min(lastTransIdx, count - 1)
        for (idx in transStart..transEnd) {
            val cellLeft = lefts[idx]
            val cellWidth = rights[idx] - cellLeft
            if (cellWidth <= 0.1f) continue

            val charIndex = startOffset + idx
            val rawT = ((charCursor - charIndex.toFloat()) / cascadeWidth + 0.5f).coerceIn(0f, 1f)
            val smoothT = rawT * rawT * (3f - 2f * rawT)

            if (highlightColor.alpha > 0.01f && smoothT in 0.04f..0.94f) {
                val spark = sin(smoothT * PI.toFloat()).coerceIn(0f, 1f) * 0.28f
                drawRect(
                    color = highlightColor.copy(alpha = (highlightColor.alpha * spark).coerceIn(0f, 1f)),
                    topLeft = Offset(cellLeft, top),
                    size = Size(cellWidth, bandHeight),
                    blendMode = BlendMode.SrcAtop
                )
            }

            val charAlpha = (unsungAlpha + (sungAlpha - unsungAlpha) * smoothT).coerceIn(0f, 1f)
            drawRect(
                color = Color.Black.copy(alpha = charAlpha),
                topLeft = Offset(cellLeft, top),
                size = Size(cellWidth, bandHeight),
                blendMode = BlendMode.DstIn
            )
        }
    }
}
