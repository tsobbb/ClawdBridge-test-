package com.clawdbridge.app.ui.components

import com.clawdbridge.app.lyrics.LyricsLine
import com.clawdbridge.app.state.LyricsBlurLevel
import java.util.Locale

internal val LYRICS_PROVIDERS = listOf(
    "auto" to "Авто (LRCLIB · LyricsPlus · BetterLyrics · Unison · NetEase · KuGou)",
    "lrclib" to "LRCLIB (Синхронный)",
    "lyricsplus" to "LyricsPlus (KPOE · Пословный)",
    "betterlyrics" to "BetterLyrics (TTML · Пословный)",
    "unison" to "Unison (Синхронный)",
    "netease" to "NetEase Cloud Music",
    "kugou" to "KuGou Music",
    "megalobiz" to "Megalobiz (LRC)",
    "genius" to "Genius",
    "musixmatch" to "Musixmatch",
    "azlyrics" to "AZLyrics",
    "lyrics_ovh" to "Lyrics.ovh"
)

internal fun formatLyricsSourceLabel(source: String): String {
    return when {
        source.equals("lyricsplus", ignoreCase = true) -> "LyricsPlus"
        source.equals("betterlyrics", ignoreCase = true) -> "BetterLyrics"
        source.equals("unison", ignoreCase = true) -> "Unison"
        else -> source.uppercase(Locale.US)
    }
}

/**
 * Pure-JVM binary search returning the active lyric line index at [displayPositionMs],
 * or -1 before the first timestamp.
 */
internal fun findActiveLyricsLineIndex(lines: List<LyricsLine>, displayPositionMs: Long): Int {
    if (lines.isEmpty()) return -1
    if (displayPositionMs < lines.first().timeMs) return -1
    var lo = 0
    var hi = lines.lastIndex
    var ans = 0
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (lines[mid].timeMs <= displayPositionMs) {
            ans = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return ans
}

/**
 * Converts a display timestamp (which already has [syncOffsetMs] applied) back into raw media
 * seek position for MediaController / TestMediaSimulator.
 */
internal fun computeCompensatedSeekTargetMs(
    targetDisplayMs: Long,
    durationMs: Long,
    syncOffsetMs: Int
): Long {
    val raw = targetDisplayMs - syncOffsetMs.toLong()
    return if (durationMs > 0L) raw.coerceIn(0L, durationMs) else raw.coerceAtLeast(0L)
}

internal data class LyricTextToken(
    val text: String,
    val isWord: Boolean,
    val wordOrdinal: Int
)

private val LYRIC_TOKEN_REGEX = Regex("""\S+|\s+""")

internal fun tokenizeLyricWords(text: String): List<LyricTextToken> {
    if (text.isEmpty()) return emptyList()
    var wordCount = 0
    return LYRIC_TOKEN_REGEX.findAll(text).map { match ->
        val chunk = match.value
        val isWord = chunk.any { !it.isWhitespace() }
        val ord = if (isWord) wordCount++ else -1
        LyricTextToken(text = chunk, isWord = isWord, wordOrdinal = ord)
    }.toList()
}

internal fun smoothstepHighlight(edge0: Float, edge1: Float, x: Float): Float {
    val span = (edge1 - edge0).coerceAtLeast(1e-4f)
    val t = ((x - edge0) / span).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Computes per-word illumination factors [0f..1f] for an active line using smoothstep interpolation.
 * - Uses rawDur = (nextLineTimeMs - line.timeMs).coerceAtLeast(300L) and singingDur = (rawDur * 0.85f).coerceAtMost(5500f).
 * - Guarantees 100% of the line reaches 1.0f cleanly with soft 4% overlap between adjacent words.
 */
internal fun computeWordAlphasForLine(
    line: LyricsLine,
    nextLineTimeMs: Long,
    positionMs: Long,
    durationMs: Long = 0L
): List<Float> {
    val clampedPos = if (durationMs > 0L) positionMs.coerceIn(0L, durationMs) else positionMs.coerceAtLeast(0L)
    val rawDur = (nextLineTimeMs - line.timeMs).coerceAtLeast(300L)
    val singingDur = (rawDur * 0.85f).coerceAtMost(5500f).coerceAtLeast(250f)
    val lineProgress = ((clampedPos - line.timeMs).toFloat() / singingDur).coerceIn(0f, 1f)

    if (line.words.isNotEmpty()) {
        val words = line.words
        val effectiveEndMs = maxOf(
            line.timeMs + singingDur.toLong(),
            words.last().startMs + 250L
        ).coerceAtMost(nextLineTimeMs.coerceAtLeast(line.timeMs + 300L))
        val spanMs = (effectiveEndMs - line.timeMs).coerceAtLeast(250L).toFloat()
        val verbatimProgress = ((clampedPos - line.timeMs).toFloat() / spanMs).coerceIn(0f, 1f)
        return List(words.size) { i ->
            val wStart = words[i].startMs
            val wEnd = words.getOrNull(i + 1)?.startMs ?: effectiveEndMs
            val startFrac = ((wStart - line.timeMs).toFloat() / spanMs).coerceIn(0f, 0.96f)
            val endFrac = ((wEnd - line.timeMs).toFloat() / spanMs).coerceIn(startFrac + 0.03f, 1f)
            smoothstepHighlight(startFrac - 0.04f, endFrac, verbatimProgress)
        }
    }

    val wordTokens = tokenizeLyricWords(line.text).filter { it.isWord }
    if (wordTokens.isEmpty()) return emptyList()

    val weights = FloatArray(wordTokens.size) { idx ->
        (wordTokens[idx].text.length.coerceAtLeast(1) + 0.5f)
    }
    val totalWeight = weights.sum().coerceAtLeast(1f)
    var acc = 0f
    return List(wordTokens.size) { i ->
        val w = weights[i]
        val startFrac = acc / totalWeight
        val endFrac = (acc + w) / totalWeight
        acc += w
        smoothstepHighlight(startFrac - 0.04f, endFrac, lineProgress)
    }
}

/**
 * Computes active word ordinal and continuous transition fraction [0f..1f] inside an active line.
 */
internal fun computeLineWordHighlightState(
    line: LyricsLine,
    nextLineTimeMs: Long,
    positionMs: Long
): Pair<Int, Float> {
    if (line.words.isNotEmpty()) {
        val words = line.words
        if (positionMs < words.first().startMs) {
            return -1 to 0f
        }
        var activeIdx = 0
        for (i in words.indices) {
            if (words[i].startMs <= positionMs) {
                activeIdx = i
            } else {
                break
            }
        }
        val wordStart = words[activeIdx].startMs
        val wordEnd = words.getOrNull(activeIdx + 1)?.startMs
            ?: nextLineTimeMs.coerceAtLeast(wordStart + 300L)
        val span = (wordEnd - wordStart).coerceAtLeast(120L).toFloat()
        val frac = ((positionMs - wordStart).toFloat() / span).coerceIn(0f, 1f)
        return activeIdx to frac
    }

    val wordTokens = tokenizeLyricWords(line.text).filter { it.isWord }
    if (wordTokens.isEmpty()) return 0 to 1f

    val rawDur = (nextLineTimeMs - line.timeMs).coerceAtLeast(300L)
    val singingDur = (rawDur * 0.85f).coerceAtMost(5500f).coerceAtLeast(250f)
    val overall = ((positionMs - line.timeMs).toFloat() / singingDur).coerceIn(0f, 1f)
    if (overall >= 1f) {
        return wordTokens.lastIndex to 1f
    }
    if (overall <= 0f) {
        return 0 to 0f
    }

    val weights = FloatArray(wordTokens.size) { idx ->
        (wordTokens[idx].text.length.coerceAtLeast(1) + 0.5f)
    }
    val totalWeight = weights.sum().coerceAtLeast(1f)
    val targetWeight = overall * totalWeight
    var acc = 0f
    for (i in wordTokens.indices) {
        val w = weights[i]
        if (targetWeight <= acc + w || i == wordTokens.lastIndex) {
            val frac = ((targetWeight - acc) / w).coerceIn(0f, 1f)
            return i to frac
        }
        acc += w
    }
    return wordTokens.lastIndex to 1f
}

internal fun computeLyricLineBlurDp(
    distance: Int,
    blurLevel: LyricsBlurLevel,
    isManualBrowsing: Boolean,
    isSynced: Boolean
): Float {
    if (isManualBrowsing || !isSynced || blurLevel == LyricsBlurLevel.OFF) return 0f
    val baseDp = when (kotlin.math.abs(distance)) {
        0 -> 0f
        1 -> 1.5f
        else -> 3.0f
    }
    return baseDp * blurLevel.multiplier
}

internal fun formatPlayerClock(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
