package com.clawdbridge.app.state

import java.util.Locale

/**
 * Canonical normalized track identifier based strictly on artist + title (+ version modifiers),
 * completely independent of media player package name and album metadata.
 */
data class TrackId(
    val key: String,
    val normalizedArtist: String,
    val normalizedTitle: String,
    val versionModifiers: Set<String>
) {
    companion object {
        private val EMOJI_AND_SYMBOL_REGEX = Regex("""[\p{So}\p{Cn}\uFE0F\u200D]""")
        private val TOPIC_SUFFIX_REGEX = Regex("""\s*-\s*topic\s*$""", RegexOption.IGNORE_CASE)
        private val BRACKET_CONTENT_REGEX = Regex("""[\(\[]([^)\]]+)[\)\]]""")
        private val JUNK_BRACKET_REGEX = Regex(
            """[\(\[]\s*(?:prod\.?|produced\s+by|w/|with|feat\.?|ft\.?|featuring|official(?:\s+(?:audio|video|music\s+video|visualizer|lyric\s+video))?|audio|video|visualizer|lyrics?|slowed(?:\s*\+?\s*reverb)?|reverb|sped\s*up|speed\s*up|nightcore|remix|rmx|acoustic|instrumental|live(?:\s+(?:version|session|recording|at\b[^)\]]*|in\b[^)\]]*))?|8d(?:\s+audio)?|bass\s*boosted|explicit|clean|hd|hq|4k)[^)\]]*[\)\]]""",
            RegexOption.IGNORE_CASE
        )
        private val TRAILING_FEAT_REGEX = Regex(
            """\s+(?:feat\.?|ft\.?|featuring|prod\.?\s*(?:by)?)\s+.+$""",
            RegexOption.IGNORE_CASE
        )
        private val TRAILING_VERSION_SUFFIX_REGEX = Regex(
            """(?:\s+[-–—]\s+|\s+)(?:slowed(?:\s*\+?\s*reverb)?|reverb|sped\s*up|speed\s*up|nightcore|remix|rmx|acoustic|instrumental|live(?:\s+(?:version|session))?|8d(?:\s+audio)?|bass\s*boosted)\s*$""",
            RegexOption.IGNORE_CASE
        )
        private val SPLIT_SEPARATORS = listOf(" — ", " – ", " - ", " | ", " || ")
        private val NON_ALNUM_SPACE_REGEX = Regex("""[^\p{L}\p{N}\s]""")
        private val MULTI_SPACE_REGEX = Regex("""\s+""")

        private val INLINE_MODIFIER_PATTERNS: List<Pair<String, Regex>> = listOf(
            "slowed" to Regex("""\bslowed(?:\s+down)?\b""", RegexOption.IGNORE_CASE),
            "reverb" to Regex("""\breverb(?:ed)?\b""", RegexOption.IGNORE_CASE),
            "sped_up" to Regex("""\bsped\s*up\b|\bspeed\s*up\b""", RegexOption.IGNORE_CASE),
            "nightcore" to Regex("""\bnightcore\b""", RegexOption.IGNORE_CASE),
            "remix" to Regex("""\bremix\b|\brmx\b""", RegexOption.IGNORE_CASE),
            "acoustic" to Regex("""\bacoustic\b""", RegexOption.IGNORE_CASE),
            "instrumental" to Regex("""\binstrumental\b""", RegexOption.IGNORE_CASE),
            "8d" to Regex("""\b8d\b""", RegexOption.IGNORE_CASE),
            "bass_boosted" to Regex("""\bbass\s*boosted\b""", RegexOption.IGNORE_CASE)
        )

        private val CONTEXTUAL_LIVE_IN_BRACKETS = Regex("""\blive\b""", RegexOption.IGNORE_CASE)
        private val CONTEXTUAL_LIVE_SUFFIX = Regex(
            """(?:[-–—]\s*live\b|\blive\s+(?:version|session|performance|recording|at\b|in\b)|\blive\s*$)""",
            RegexOption.IGNORE_CASE
        )

        fun from(rawArtist: String, rawTitle: String): TrackId? {
            var artistWork = cleanRawText(rawArtist).replace(TOPIC_SUFFIX_REGEX, "").trim()
            var titleWork = cleanRawText(rawTitle).trim()

            if (artistWork.equals("unknown", ignoreCase = true) ||
                artistWork.equals("<unknown>", ignoreCase = true)
            ) {
                artistWork = ""
            }

            // Smart "Artist - Title" parsing for SoundCloud / YouTube / single-field players
            if (titleWork.isNotBlank()) {
                val splitPair = splitArtistTitleIfNeeded(artistWork, titleWork)
                if (splitPair != null) {
                    artistWork = splitPair.first
                    titleWork = splitPair.second
                }
            }

            val modifiers = linkedSetOf<String>()
            collectVersionModifiers("$artistWork $titleWork", titleWork, modifiers)

            // Strip junk brackets/features/trailing version descriptors after extracting version modifiers
            var cleanTitle = titleWork
                .replace(JUNK_BRACKET_REGEX, " ")
                .replace(TRAILING_FEAT_REGEX, "")
                .trim()
            var prev: String
            do {
                prev = cleanTitle
                cleanTitle = cleanTitle.replace(TRAILING_VERSION_SUFFIX_REGEX, "").trim()
            } while (cleanTitle != prev && cleanTitle.isNotEmpty())

            // Also strip standalone modifier words from title if modifiers were detected and words remain
            if (cleanTitle.isBlank()) {
                cleanTitle = titleWork
            }

            val cleanArtist = artistWork
                .replace(JUNK_BRACKET_REGEX, " ")
                .replace(TRAILING_FEAT_REGEX, "")
                .trim()

            val normArtist = normalizeTokenText(cleanArtist)
            val normTitle = normalizeTokenText(cleanTitle).ifBlank { normalizeTokenText(titleWork) }

            if (normArtist.isBlank() && normTitle.isBlank()) {
                return null
            }

            val key = buildString {
                append(normArtist)
                append('|')
                append(normTitle)
                if (modifiers.isNotEmpty()) {
                    append('|')
                    append(modifiers.sorted().joinToString("+"))
                }
            }
            return TrackId(
                key = key,
                normalizedArtist = normArtist,
                normalizedTitle = normTitle,
                versionModifiers = modifiers.toSet()
            )
        }

        private fun cleanRawText(input: String): String {
            return input
                .replace(EMOJI_AND_SYMBOL_REGEX, " ")
                .replace(MULTI_SPACE_REGEX, " ")
                .trim()
        }

        private fun splitArtistTitleIfNeeded(currentArtist: String, currentTitle: String): Pair<String, String>? {
            for (sep in SPLIT_SEPARATORS) {
                val idx = currentTitle.indexOf(sep)
                if (idx <= 0) continue
                val left = currentTitle.substring(0, idx).trim()
                val right = currentTitle.substring(idx + sep.length).trim()
                if (left.isBlank() || right.isBlank()) continue

                if (currentArtist.isBlank()) {
                    return left to right
                }

                val normCurArtist = normalizeTokenText(currentArtist)
                val normLeft = normalizeTokenText(left)
                if (normCurArtist.isNotEmpty() && normLeft == normCurArtist) {
                    return currentArtist to right
                }
            }
            return null
        }

        private fun collectVersionModifiers(combinedText: String, titleText: String, out: MutableSet<String>) {
            for ((canonical, regex) in INLINE_MODIFIER_PATTERNS) {
                if (regex.containsMatchIn(combinedText)) {
                    out.add(canonical)
                }
            }
            val bracketHits = BRACKET_CONTENT_REGEX.findAll(combinedText).any { m ->
                CONTEXTUAL_LIVE_IN_BRACKETS.containsMatchIn(m.groupValues[1])
            }
            if (bracketHits || CONTEXTUAL_LIVE_SUFFIX.containsMatchIn(titleText)) {
                out.add("live")
            }
        }

        internal fun normalizeTokenText(text: String): String {
            if (text.isBlank()) return ""
            return text
                .lowercase(Locale.ROOT)
                .replace('ё', 'е')
                .replace(NON_ALNUM_SPACE_REGEX, " ")
                .replace(MULTI_SPACE_REGEX, " ")
                .trim()
        }
    }
}

data class TrackOverride(
    val backgroundStyle: BackgroundStyle? = null,
    val playerBgMode: PlayerBackgroundMode? = null,
    val backgroundVibrancyFloat: Float? = null,
    val dynamicBackgroundEnabled: Boolean? = null,
    val motionArtEnabled: Boolean? = null,
    val coverStyle: PlayerCoverStyle? = null,
    val titleAlignment: PlayerTitleAlignment? = null,
    val accentSource: PlayerAccentSource? = null,
    val swipeCoverToSkip: Boolean? = null,
    val wavySeekbarEnabled: Boolean? = null,
    val lyricsColorMode: LyricsColorMode? = null,
    val lyricsCoverAccentTone: LyricsCoverAccentTone? = null,
    val lyricsCustomColorsHex: List<String>? = null,
    val lyricsGradientShimmerEnabled: Boolean? = null,
    val lyricsGradientSpeed: Float? = null,
    val lyricsReadabilityGuard: LyricsReadabilityGuard? = null,
    val lyricsDarkTextThreshold: Float? = null,
    val lyricsAnimationStyle: LyricsAnimationStyle? = null,
    val lyricsGlowLevel: LyricsGlowLevel? = null,
    val lyricsBlurLevel: LyricsBlurLevel? = null,
    val lyricsTextSize: LyricsTextSize? = null,
    val lyricsTextAlign: LyricsTextAlign? = null,
    val syncOffsetMs: Int? = null,
    val preferredLyricsProvider: String? = null,
    val selectedCandidateKey: String? = null,
    val displayLabel: String = "",
    val updatedAtMs: Long = 0L
) {
    fun isEffectivelyEmpty(): Boolean {
        return backgroundStyle == null &&
            playerBgMode == null &&
            backgroundVibrancyFloat == null &&
            dynamicBackgroundEnabled == null &&
            motionArtEnabled == null &&
            coverStyle == null &&
            titleAlignment == null &&
            accentSource == null &&
            swipeCoverToSkip == null &&
            wavySeekbarEnabled == null &&
            lyricsColorMode == null &&
            lyricsCoverAccentTone == null &&
            lyricsCustomColorsHex == null &&
            lyricsGradientShimmerEnabled == null &&
            lyricsGradientSpeed == null &&
            lyricsReadabilityGuard == null &&
            lyricsDarkTextThreshold == null &&
            lyricsAnimationStyle == null &&
            lyricsGlowLevel == null &&
            lyricsBlurLevel == null &&
            lyricsTextSize == null &&
            lyricsTextAlign == null &&
            syncOffsetMs == null &&
            preferredLyricsProvider == null &&
            selectedCandidateKey == null
    }

    fun applyToPlayerStyleConfig(global: PlayerStyleConfig): PlayerStyleConfig {
        val guard = lyricsReadabilityGuard ?: global.lyricsReadabilityGuard
        return global.copy(
            coverStyle = coverStyle ?: global.coverStyle,
            titleAlignment = titleAlignment ?: global.titleAlignment,
            swipeCoverToSkip = swipeCoverToSkip ?: global.swipeCoverToSkip,
            wavySeekbarEnabled = wavySeekbarEnabled ?: global.wavySeekbarEnabled,
            backgroundMode = playerBgMode ?: global.backgroundMode,
            accentSource = accentSource ?: global.accentSource,
            lyricsGlowLevel = lyricsGlowLevel ?: global.lyricsGlowLevel,
            lyricsBlurLevel = lyricsBlurLevel ?: global.lyricsBlurLevel,
            lyricsAnimationStyle = lyricsAnimationStyle ?: global.lyricsAnimationStyle,
            lyricsTextAlign = lyricsTextAlign ?: global.lyricsTextAlign,
            lyricsTextSize = lyricsTextSize ?: global.lyricsTextSize,
            motionArtEnabled = motionArtEnabled ?: global.motionArtEnabled,
            lyricsColorMode = lyricsColorMode ?: global.lyricsColorMode,
            lyricsCoverAccentTone = lyricsCoverAccentTone ?: global.lyricsCoverAccentTone,
            lyricsCustomColorsHex = lyricsCustomColorsHex ?: global.lyricsCustomColorsHex,
            lyricsGradientShimmerEnabled = lyricsGradientShimmerEnabled ?: global.lyricsGradientShimmerEnabled,
            lyricsGradientSpeed = lyricsGradientSpeed ?: global.lyricsGradientSpeed,
            lyricsReadabilityGuard = guard,
            lyricsAdaptiveContrastEnabled = guard != LyricsReadabilityGuard.OFF,
            lyricsDarkTextThreshold = lyricsDarkTextThreshold ?: global.lyricsDarkTextThreshold
        )
    }

    fun withPlayerStyleDiff(prevEffective: PlayerStyleConfig, next: PlayerStyleConfig): TrackOverride {
        var out = this
        if (next.coverStyle != prevEffective.coverStyle) out = out.copy(coverStyle = next.coverStyle)
        if (next.titleAlignment != prevEffective.titleAlignment) out = out.copy(titleAlignment = next.titleAlignment)
        if (next.swipeCoverToSkip != prevEffective.swipeCoverToSkip) out = out.copy(swipeCoverToSkip = next.swipeCoverToSkip)
        if (next.wavySeekbarEnabled != prevEffective.wavySeekbarEnabled) out = out.copy(wavySeekbarEnabled = next.wavySeekbarEnabled)
        if (next.backgroundMode != prevEffective.backgroundMode) out = out.copy(playerBgMode = next.backgroundMode)
        if (next.accentSource != prevEffective.accentSource) out = out.copy(accentSource = next.accentSource)
        if (next.lyricsGlowLevel != prevEffective.lyricsGlowLevel) out = out.copy(lyricsGlowLevel = next.lyricsGlowLevel)
        if (next.lyricsBlurLevel != prevEffective.lyricsBlurLevel) out = out.copy(lyricsBlurLevel = next.lyricsBlurLevel)
        if (next.lyricsAnimationStyle != prevEffective.lyricsAnimationStyle) out = out.copy(lyricsAnimationStyle = next.lyricsAnimationStyle)
        if (next.lyricsTextAlign != prevEffective.lyricsTextAlign) out = out.copy(lyricsTextAlign = next.lyricsTextAlign)
        if (next.lyricsTextSize != prevEffective.lyricsTextSize) out = out.copy(lyricsTextSize = next.lyricsTextSize)
        if (next.motionArtEnabled != prevEffective.motionArtEnabled) out = out.copy(motionArtEnabled = next.motionArtEnabled)
        if (next.lyricsColorMode != prevEffective.lyricsColorMode) out = out.copy(lyricsColorMode = next.lyricsColorMode)
        if (next.lyricsCoverAccentTone != prevEffective.lyricsCoverAccentTone) out = out.copy(lyricsCoverAccentTone = next.lyricsCoverAccentTone)
        if (next.lyricsCustomColorsHex != prevEffective.lyricsCustomColorsHex) out = out.copy(lyricsCustomColorsHex = next.lyricsCustomColorsHex)
        if (next.lyricsGradientShimmerEnabled != prevEffective.lyricsGradientShimmerEnabled) {
            out = out.copy(lyricsGradientShimmerEnabled = next.lyricsGradientShimmerEnabled)
        }
        if (next.lyricsGradientSpeed != prevEffective.lyricsGradientSpeed) out = out.copy(lyricsGradientSpeed = next.lyricsGradientSpeed)
        if (next.lyricsReadabilityGuard != prevEffective.lyricsReadabilityGuard) {
            out = out.copy(lyricsReadabilityGuard = next.lyricsReadabilityGuard)
        }
        if (next.lyricsDarkTextThreshold != prevEffective.lyricsDarkTextThreshold) {
            out = out.copy(lyricsDarkTextThreshold = next.lyricsDarkTextThreshold)
        }
        return out
    }
}
