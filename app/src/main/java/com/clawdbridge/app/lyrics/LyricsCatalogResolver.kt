package com.clawdbridge.app.lyrics

import com.clawdbridge.app.network.BridgeHttpClient
import com.clawdbridge.app.network.HostCooldownGuard
import com.clawdbridge.app.network.NetworkCategory
import com.clawdbridge.app.network.NetworkLogStore
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Base64
import java.util.Collections
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.abs
import kotlin.math.max

data class LyricWord(
    val startMs: Long,
    val text: String
)

data class LyricsLine(
    val timeMs: Long,
    val text: String,
    val words: List<LyricWord> = emptyList()
)

data class LyricsInterlude(
    val startMs: Long,
    val endMs: Long
)

enum class LyricsSyncMode {
    WORD_SYNCED,
    LINE_SYNCED,
    UNSYNCED
}

data class LyricsHypothesis(
    val artist: String,
    val title: String,
    val isSplitHypothesis: Boolean,
    val label: String
)

data class LyricsQueryPlan(
    val rawArtist: String,
    val rawTitle: String,
    val cleanArtist: String,
    val cleanTitle: String,
    val featArtists: List<String>,
    val originalModifiers: Set<String>,
    val hypotheses: List<LyricsHypothesis>,
    val rawAlbum: String = ""
)

data class LyricsCandidate(
    val id: String,
    val source: String,
    val artist: String,
    val title: String,
    val durationSec: Int,
    val synced: Boolean,
    val syncedLyrics: String,
    val plainLyrics: String,
    val lines: List<LyricsLine>,
    val score: Float,
    val titleSimilarity: Float,
    val artistSimilarity: Float
) {
    val syncMode: LyricsSyncMode
        get() = when {
            synced && lines.any { it.words.isNotEmpty() } -> LyricsSyncMode.WORD_SYNCED
            synced && lines.isNotEmpty() -> LyricsSyncMode.LINE_SYNCED
            else -> LyricsSyncMode.UNSYNCED
        }

    fun toLyricsResult(
        candidates: List<LyricsCandidate>,
        providerStatuses: Map<String, String>
    ): LyricsResult {
        return LyricsResult(
            found = true,
            source = source,
            artist = artist,
            title = title,
            synced = synced && lines.isNotEmpty(),
            syncedLyrics = syncedLyrics,
            plainLyrics = plainLyrics,
            lines = lines,
            candidates = candidates,
            selectedCandidateId = id,
            providerStatuses = providerStatuses
        )
    }
}

data class LyricsResult(
    val found: Boolean,
    val source: String,
    val artist: String,
    val title: String,
    val synced: Boolean,
    val syncedLyrics: String,
    val plainLyrics: String,
    val lines: List<LyricsLine>,
    val candidates: List<LyricsCandidate> = emptyList(),
    val selectedCandidateId: String = "",
    val providerStatuses: Map<String, String> = emptyMap()
) {
    val syncMode: LyricsSyncMode
        get() = when {
            lines.any { it.words.isNotEmpty() } -> LyricsSyncMode.WORD_SYNCED
            lines.isNotEmpty() -> LyricsSyncMode.LINE_SYNCED
            else -> LyricsSyncMode.UNSYNCED
        }

    fun toJsonString(): String {
        val linesJson = lines.joinToString(separator = ",", prefix = "[", postfix = "]") { line ->
            """{"time_ms":${line.timeMs},"text":"${escapeJson(line.text)}"}"""
        }
        return """{"found":$found,"source":"${escapeJson(source)}","artist":"${escapeJson(artist)}","title":"${escapeJson(title)}","synced":$synced,"synced_lyrics":"${escapeJson(syncedLyrics)}","plain_lyrics":"${escapeJson(plainLyrics)}","lines":$linesJson}"""
    }

    private fun escapeJson(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\b", "\\b")
            .replace("\u000C", "\\f")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
    }
}

/**
 * LyricsSearchEngine v2:
 * - Multi-hypothesis SoundCloud/VK/YouTube metadata parser (junk strip, feat extraction, L-R & R-L splits)
 * - Synced-First parallel search: LRCLIB (User-Agent + /get -> /search) + NetEase (top-8 prefilter + lrc/yrc) + KuGou (top-8 + base64 LRC)
 * - Fallback Hypothesis 3: iTunes / Deezer canonicalization (±15s) if local hypotheses yielded no synced LRC
 * - Plain fallback (LRCLIB/NetEase/KuGou plain -> Genius -> Lyrics.ovh) only when no valid synced LRC exists
 * - Strict anti-false-positive scoring: ±15s hard duration cutoff, symmetric Dice + Levenshtein, junk modifier penalty, >= 3 timed lines
 * - Top-5 candidates retained for instant manual switching synced between Player UI & HTTP /lyrics
 */
object LyricsCatalogResolver {

    private const val LRCLIB_USER_AGENT = "ClawdBridge/3.2 (https://github.com/tsobbb/ClawdBridge-test-)"
    private const val MEGALOBIZ_USER_AGENT = "ClawdBridge/2.3 (https://github.com/tsobbb/ClawdBridge-test-)"
    private const val MAX_CACHE_ENTRIES = 48
    private const val MAX_TOP_CANDIDATES = 5
    private const val MIN_SYNCED_LINES = 3

    private val VERSION_MODIFIERS = listOf(
        "remix", "slowed", "sped up", "speed up", "nightcore",
        "instrumental", "acoustic", "live", "8d", "bass boosted", "reverb"
    )
    private val BETTERLYRICS_MIRRORS = listOf(
        "https://api.betterlyrics.org",
        "https://lyrics-api.boidu.dev",
        "https://lyrics-api.binimum.org"
    )
    private val UNISON_MIRRORS = listOf(
        "https://unison.betterlyrics.org",
        "https://unison.boidu.dev"
    )
    private val LYRICSPLUS_MIRRORS = listOf(
        "https://lyricsplus.binimum.org",
        "https://lyricsplus.atomix.one",
        "https://lyricsplus.prjktla.workers.dev",
        "https://lyricsplus-seven.vercel.app"
    )
    internal const val MUSIXMATCH_BASE_URL = "https://apic.musixmatch.com/ws/1.1"
    internal const val MUSIXMATCH_APP_ID = "android-player-v1.0"
    private const val MUSIXMATCH_TOKEN_TTL_MS = 15 * 60 * 1000L
    private val MUSIXMATCH_DECOY_PHRASES = listOf(
        "wob gopini den",
        "tefe woxica fero",
        "gogoh vudob wiya",
        "keric sohu peduf"
    )
    private val musixmatchTokenLock = Any()

    @Volatile
    private var cachedMusixmatchToken: String? = null

    @Volatile
    private var cachedMusixmatchTokenExpiresAtMs: Long = 0L

    private val PAREN_JUNK_REGEX = Regex(
        """[\(\[]\s*(?:prod\.?|produced\s+by|w/|/w\.?|with|feat\.?|ft\.?|featuring|official(?:\s+(?:audio|video|music\s+video|visualizer|lyric\s+video))?|music\s+video|lyric\s+video|audio|video|visualizer|lyrics?|slowed(?:\s*\+?\s*reverb)?|reverb|sped\s*up|speed\s*up|nightcore|explicit|clean|hd|hq|4k)[^)\]]*[\)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_FEAT_PROD_REGEX = Regex(
        """(?:^|\s)(?:prod\.?\s*(?:by)?|feat\.?|ft\.?|featuring|/w\.?|w/)\s+[^-–—|(]+""",
        RegexOption.IGNORE_CASE
    )
    private val EMOJI_AND_SYMBOL_REGEX = Regex("""[\p{So}\p{Cn}\uFE0F\u200D]""")
    private val SEPARATORS = listOf(" — ", " – ", " - ", " | ", " || ", "—", "–")
    private val LETTER_DIGIT_BOUNDARY_REGEX = Regex("""(\p{L})(\d)|(\d)(\p{L})""")
    private val LABEL_NOISE_SUFFIXES = setOf(
        "originals", "original", "music", "archive", "records", "official",
        "reuploads", "reupload", "channel", "vevo", "topic"
    )
    private val META_CREDIT_LINE_REGEX = Regex(
        """^(?:作词|作曲|编曲|制作人?|混音|母带|录音|和声|吉他|贝斯|鼓|弦乐|监制|出品|词|曲|Arranger|Producer|Lyricist|Composer)\s*[:：]""",
        RegexOption.IGNORE_CASE
    )

    private data class CachedLyricsEntry(
        val trackDurationSec: Int,
        val result: LyricsResult
    )

    private val cacheLock = Any()
    private val lyricsCache = object : LinkedHashMap<String, CachedLyricsEntry>(MAX_CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedLyricsEntry>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }

    // Track-level manual overrides so Player UI & HTTP /lyrics stay in sync until track changes
    private val manualOverrides = ConcurrentHashMap<String, LyricsCandidate>()

    private fun buildTrackIdentityKey(rawArtist: String, rawTitle: String): String {
        return "${normalizeForMatch(rawArtist)}|${normalizeForMatch(rawTitle)}"
    }

    fun setManualOverride(rawArtist: String, rawTitle: String, candidate: LyricsCandidate) {
        val key = buildTrackIdentityKey(rawArtist, rawTitle)
        if (key != "|") {
            manualOverrides[key] = candidate
        }
    }

    fun clearManualOverride(rawArtist: String, rawTitle: String) {
        val key = buildTrackIdentityKey(rawArtist, rawTitle)
        manualOverrides.remove(key)
    }

    fun clearAllManualOverrides() {
        manualOverrides.clear()
    }

    // ---- 1. Smart Metadata Parser & Hypothesis Generator ----

    internal fun buildQueryPlan(
        rawArtist: String,
        rawTitle: String,
        rawAlbum: String = ""
    ): LyricsQueryPlan {
        val combinedOrig = "$rawArtist $rawTitle".lowercase(Locale.US)
        val originalModifiers = VERSION_MODIFIERS.filter { mod ->
            Regex("""\b${Regex.escape(mod)}\b""", RegexOption.IGNORE_CASE).containsMatchIn(combinedOrig)
        }.toSet()

        val featArtists = linkedSetOf<String>()
        extractFeatArtists(rawArtist, featArtists)
        extractFeatArtists(rawTitle, featArtists)

        val cleanArtist = stripMetadataJunk(rawArtist)
        val rawCleanTitle = stripMetadataJunk(rawTitle)
        val (coreTitle, titlePlusCollabs) = splitTitleAndInlineCollaborators(rawCleanTitle)
        titlePlusCollabs.forEach { featArtists.add(it) }

        val effectiveCleanTitle = coreTitle.ifBlank { rawCleanTitle }

        // Extract individual artists from multi-artist strings (e.g. "lfy,дмитрий уткин")
        val artistParts = splitArtistParts(cleanArtist)
        artistParts.drop(1).forEach { featArtists.add(it) }

        val hypotheses = mutableListOf<LyricsHypothesis>()
        val seenKeys = hashSetOf<String>()

        fun addHypothesis(artist: String, title: String, isSplit: Boolean, label: String, addSpacedNow: Boolean = true) {
            val a = artist.trim()
            val t = title.trim()
            if (t.isBlank() && a.isBlank()) return
            val key = "${normalizeForMatch(a)}|${normalizeForMatch(t)}|$isSplit"
            if (seenKeys.add(key)) {
                hypotheses.add(LyricsHypothesis(artist = a, title = t, isSplitHypothesis = isSplit, label = label))
            }
            if (addSpacedNow) {
                val spacedA = insertDigitLetterSpaces(a)
                val spacedT = insertDigitLetterSpaces(t)
                if (spacedA != a || spacedT != t) {
                    val spacedKey = "${normalizeForMatch(spacedA)}|${normalizeForMatch(spacedT)}|$isSplit"
                    if (seenKeys.add(spacedKey)) {
                        hypotheses.add(
                            LyricsHypothesis(
                                artist = spacedA,
                                title = spacedT,
                                isSplitHypothesis = isSplit,
                                label = "${label}(Spaced)"
                            )
                        )
                    }
                }
            }
        }

        // Hypothesis 2 (SoundCloud/YouTube split "Left - Right") checked first alongside H1
        val titleForSplit = stripJunkPreserveSeparator(rawTitle)
        val splitPair = splitTitleArtistPair(titleForSplit)
        if (splitPair != null) {
            val (left, right) = splitPair
            val cleanLeftRaw = stripMetadataJunk(left)
            val cleanRightRaw = stripMetadataJunk(right)
            val (coreLeft, leftCollabs) = splitTitleAndInlineCollaborators(cleanLeftRaw)
            val (coreRight, rightCollabs) = splitTitleAndInlineCollaborators(cleanRightRaw)
            leftCollabs.forEach { featArtists.add(it) }
            rightCollabs.forEach { featArtists.add(it) }

            val effLeft = coreLeft.ifBlank { cleanLeftRaw }
            val effRight = coreRight.ifBlank { cleanRightRaw }
            if (effLeft.isNotBlank() && effRight.isNotBlank()) {
                // H2a: (Left = Artist, Right = Title)
                addHypothesis(effLeft, effRight, isSplit = true, label = "H2(L-R)")
                // H2b: (Right = Artist, Left = Title)
                addHypothesis(effRight, effLeft, isSplit = true, label = "H2(R-L)")
            }
        }

        // Hypothesis 1: Prioritize clean (primaryArtist, coreTitle) and secondary co-artist hypotheses for multi-artist / + tracks
        if (artistParts.size > 1 && effectiveCleanTitle.isNotBlank()) {
            addHypothesis(artistParts.first(), effectiveCleanTitle, isSplit = false, label = "H1(Primary)")
            addHypothesis(artistParts[1], effectiveCleanTitle, isSplit = false, label = "H1(Secondary)")
            val extraCollab = featArtists.firstOrNull { feat ->
                artistParts.take(2).none { normalizeForMatch(it) == normalizeForMatch(feat) }
            }
            if (!extraCollab.isNullOrBlank()) {
                addHypothesis(extraCollab, effectiveCleanTitle, isSplit = false, label = "H1(Feat)")
            }
            addHypothesis(artistParts.joinToString(" "), effectiveCleanTitle, isSplit = false, label = "H1")
        } else {
            addHypothesis(cleanArtist, effectiveCleanTitle, isSplit = false, label = "H1")
            if (titlePlusCollabs.isNotEmpty() && effectiveCleanTitle.isNotBlank()) {
                addHypothesis(titlePlusCollabs.first(), effectiveCleanTitle, isSplit = false, label = "H1(Feat)")
            }
        }

        // SoundCloud label-noise stems ("arlekin originals" -> "arlekin") after core + spaced hypotheses
        val stemSeeds = hypotheses.take(5).toList()
        for (h in stemSeeds) {
            val stemA = stripArtistLabelNoise(h.artist)
            if (stemA.length >= 4 && normalizeForMatch(stemA) != normalizeForMatch(h.artist)) {
                addHypothesis(stemA, h.title, isSplit = h.isSplitHypothesis, label = "${h.label}(Stem)", addSpacedNow = false)
            }
        }

        // Preserve unsplit rawCleanTitle as lower-priority fallback in case '+' is part of the real song name
        if (coreTitle.isNotBlank() && normalizeForMatch(coreTitle) != normalizeForMatch(rawCleanTitle)) {
            addHypothesis(cleanArtist, rawCleanTitle, isSplit = false, label = "H1(RawTitle)")
        }

        return LyricsQueryPlan(
            rawArtist = rawArtist,
            rawTitle = rawTitle,
            cleanArtist = cleanArtist,
            cleanTitle = effectiveCleanTitle,
            featArtists = featArtists.toList(),
            originalModifiers = originalModifiers,
            hypotheses = hypotheses,
            rawAlbum = stripMetadataJunk(rawAlbum)
        )
    }

    private fun extractFeatArtists(input: String, out: MutableSet<String>) {
        val parenFeat = Regex("""[\(\[]\s*(?:feat\.?|ft\.?|featuring|/w\.?|w/|with)\s+([^)\]]+)[\)\]]""", RegexOption.IGNORE_CASE)
        parenFeat.findAll(input).forEach { m ->
            splitArtistParts(stripJunkPreserveSeparator(m.groupValues[1])).forEach { part ->
                if (part.isNotBlank()) out.add(part)
            }
        }
        val inlineFeat = Regex("""(?:^|\s)(?:feat\.?|ft\.?|featuring|/w\.?|w/)\s+([^-–—|(\[]+)""", RegexOption.IGNORE_CASE)
        inlineFeat.findAll(input).forEach { m ->
            splitArtistParts(stripJunkPreserveSeparator(m.groupValues[1])).forEach { part ->
                if (part.isNotBlank()) out.add(part)
            }
        }
    }

    internal fun splitTitleAndInlineCollaborators(titleSegment: String): Pair<String, List<String>> {
        if (titleSegment.isBlank()) return "" to emptyList()
        val match = Regex(
            """^(.+?)\s+(?:\+\s*([^+].+)|(?:/w\.?|w/|with)\s+(.+))$""",
            RegexOption.IGNORE_CASE
        ).find(titleSegment.trim()) ?: return titleSegment.trim() to emptyList()

        val core = match.groupValues[1].trim()
        val rawCollab = (match.groupValues[2].ifBlank { match.groupValues[3] }).trim()
        if (core.isBlank() || rawCollab.isBlank()) return titleSegment.trim() to emptyList()

        val parts = splitArtistParts(rawCollab).filter { part ->
            val low = part.lowercase(Locale.US)
            low !in VERSION_MODIFIERS && low.any { it.isLetter() }
        }
        if (parts.isEmpty()) return titleSegment.trim() to emptyList()
        return core to parts
    }

    internal fun stripMetadataJunk(raw: String): String {
        return raw
            .replace(EMOJI_AND_SYMBOL_REGEX, " ")
            .replace(PAREN_JUNK_REGEX, " ")
            .replace(TRAILING_FEAT_PROD_REGEX, " ")
            .replace(Regex("""\[[^\]]*]"""), " ")
            .replace(Regex("""[«»"“”„‟'`]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '-', '—', '–', '|', ',')
            .trim()
    }

    private fun stripJunkPreserveSeparator(raw: String): String {
        return raw
            .replace(EMOJI_AND_SYMBOL_REGEX, " ")
            .replace(PAREN_JUNK_REGEX, " ")
            .replace(Regex("""\[[^\]]*]"""), " ")
            .replace(Regex("""[«»"“”„‟'`]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    internal fun splitTitleArtistPair(title: String): Pair<String, String>? {
        for (sep in SEPARATORS) {
            val idx = title.indexOf(sep)
            if (idx in 2 until (title.length - sep.length - 1)) {
                val left = title.substring(0, idx).trim()
                val right = title.substring(idx + sep.length).trim()
                if (left.isNotBlank() && right.isNotBlank()) {
                    return left to right
                }
            }
        }
        return null
    }

    internal fun splitArtistParts(rawArtist: String): List<String> {
        if (rawArtist.isBlank()) return emptyList()
        // Strip parenthetical transliterations/notes before splitting (e.g. "дмитрий уткин (dmitry utkin), semmmyq")
        val withoutParens = rawArtist
            .replace(Regex("""[\(\[][^)\]]*[\)\]]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .ifBlank { rawArtist }
        return withoutParens
            .split(Regex("""\s*(?:\|\||\||•|//|,|&|\+|×|/|\bx\b|\bfeat\.?\b|\bft\.?\b|\bw/\b|\bwith\b)\s*""", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.length >= 2 || it.any { ch -> ch.isLetterOrDigit() } }
            .distinct()
    }

    internal fun insertDigitLetterSpaces(raw: String): String {
        if (raw.isBlank()) return raw
        return LETTER_DIGIT_BOUNDARY_REGEX.replace(raw) { m ->
            if (m.groupValues[1].isNotEmpty()) "${m.groupValues[1]} ${m.groupValues[2]}"
            else "${m.groupValues[3]} ${m.groupValues[4]}"
        }.replace(Regex("""\s+"""), " ").trim()
    }

    internal fun stripArtistLabelNoise(rawArtist: String): String {
        val tokens = normalizeForMatch(rawArtist).split(" ").filter { it.isNotBlank() }.toMutableList()
        while (tokens.size > 1 && tokens.last() in LABEL_NOISE_SUFFIXES) {
            tokens.removeAt(tokens.lastIndex)
        }
        return tokens.joinToString(" ")
    }

    // ---- 2. String Normalization, Symmetric Dice & Levenshtein Similarity ----

    internal fun normalizeForMatch(s: String): String {
        if (s.isBlank()) return ""
        return s.lowercase(Locale.US)
            .replace('ё', 'е')
            .replace(Regex("""[\(\[][^)\]]*[\)\]]"""), " ")
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    internal fun computeLevenshteinSimilarity(aRaw: String, bRaw: String): Float {
        val a = normalizeForMatch(aRaw)
        val b = normalizeForMatch(bRaw)
        if (a.isEmpty() && b.isEmpty()) return 1f
        if (a.isEmpty() || b.isEmpty()) return 0f
        if (a == b) return 1f

        val n = a.length
        val m = b.length
        var prev = IntArray(m + 1) { it }
        var curr = IntArray(m + 1)
        for (i in 1..n) {
            curr[0] = i
            val ca = a[i - 1]
            for (j in 1..m) {
                val cost = if (ca == b[j - 1]) 0 else 1
                curr[j] = minOf(
                    curr[j - 1] + 1,
                    prev[j] + 1,
                    prev[j - 1] + cost
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        val dist = prev[m]
        return (1f - dist.toFloat() / max(n, m).toFloat()).coerceIn(0f, 1f)
    }

    /**
     * Symmetric Dice / F1 token similarity:
     * 2 * |A ∩ B| / (|A| + |B|). Prevents single-word hits ("EDM") from scoring 1.0 on long titles.
     */
    internal fun computeSymmetricTokenSimilarity(aRaw: String, bRaw: String): Float {
        val aTokens = normalizeForMatch(aRaw).split(" ").filter { it.isNotBlank() }.toSet()
        val bTokens = normalizeForMatch(bRaw).split(" ").filter { it.isNotBlank() }.toSet()
        if (aTokens.isEmpty() && bTokens.isEmpty()) return 1f
        if (aTokens.isEmpty() || bTokens.isEmpty()) return 0f
        val intersection = aTokens.intersect(bTokens).size
        if (intersection == 0) return 0f
        return (2f * intersection.toFloat()) / (aTokens.size + bTokens.size).toFloat()
    }

    internal fun computeFieldSimilarity(expected: String, candidate: String): Float {
        val normExp = normalizeForMatch(expected)
        val normCand = normalizeForMatch(candidate)
        if (normExp.isBlank() || normCand.isBlank()) return 0f
        if (normExp == normCand) return 1f
        val collapsedExp = normExp.replace(" ", "")
        val collapsedCand = normCand.replace(" ", "")
        if (collapsedExp.isNotEmpty() && collapsedExp == collapsedCand) return 1f
        return maxOf(
            computeLevenshteinSimilarity(normExp, normCand),
            computeSymmetricTokenSimilarity(normExp, normCand),
            computeLevenshteinSimilarity(collapsedExp, collapsedCand)
        )
    }

    internal fun computeArtistSimilarityAgainstHypothesis(
        hypothesis: LyricsHypothesis,
        featArtists: List<String>,
        candidateArtist: String
    ): Float {
        val candParts = splitArtistParts(candidateArtist).ifEmpty { listOf(candidateArtist) }
        val hypParts = splitArtistParts(hypothesis.artist).ifEmpty {
            if (hypothesis.artist.isNotBlank()) listOf(hypothesis.artist) else emptyList()
        }
        val expectedParts = if (hypothesis.isSplitHypothesis) {
            // Nuance 1: strictly compare against this split hypothesis's artist parts only (ignore noisy rawArtist)
            hypParts
        } else {
            (hypParts + featArtists).distinct()
        }

        if (expectedParts.isEmpty()) return 0f

        var best = computeFieldSimilarity(hypothesis.artist, candidateArtist)
        for (expPart in expectedParts) {
            val expStem = stripArtistLabelNoise(expPart)
            for (candPart in candParts) {
                var sim = computeFieldSimilarity(expPart, candPart)
                // Handle SoundCloud label/uploader suffixes (e.g. "arlekin originals" vs "ARLEKIN 40000" or "ARLEKIN")
                if (expStem.length >= 4 && expStem != normalizeForMatch(expPart)) {
                    val stemSim = computeFieldSimilarity(expStem, candPart)
                    if (stemSim > sim) sim = stemSim
                    val candAlphaStem = normalizeForMatch(candPart).replace(Regex("""\s*\d+$"""), "").trim()
                    if (candAlphaStem == expStem) {
                        sim = maxOf(sim, 0.85f)
                    }
                }
                // Do NOT penalize when at least one key artist strongly matches (>= 0.85f) despite extra feats/collabs
                val weighted = if (sim < 0.85f && (expectedParts.size > 1 || candParts.size > 1)) {
                    sim * 0.96f
                } else {
                    sim
                }
                if (weighted > best) best = weighted
            }
        }
        return best.coerceIn(0f, 1f)
    }

    // ---- 3. Scoring & Anti-False-Positive Guard ----

    internal data class MatchEvaluation(
        val accepted: Boolean,
        val score: Float,
        val titleSim: Float,
        val artistSim: Float,
        val bestHypothesis: LyricsHypothesis
    )

    internal fun evaluateCandidateMetadata(
        plan: LyricsQueryPlan,
        trackDurationSec: Int,
        candidateArtist: String,
        candidateTitle: String,
        candidateDurationSec: Int,
        requireStrictNoDurationThresholds: Boolean,
        maxDurationDiffSec: Int = 15
    ): MatchEvaluation? {
        if (candidateTitle.isBlank()) return null

        // Duration filter: ±15s default (±20s..25s on SoundCloud/fallback passes) when both durations are known
        var durationBonus = 0f
        if (trackDurationSec > 0 && candidateDurationSec > 0) {
            val diff = abs(candidateDurationSec - trackDurationSec)
            if (diff > maxDurationDiffSec) return null
            durationBonus = when {
                diff <= 2 -> 40f
                diff <= 7 -> 25f
                diff <= 15 -> 10f
                else -> 2f
            }
        }

        val hasEffectiveDuration = (trackDurationSec > 0 && candidateDurationSec > 0)
        val minTitle = if (requireStrictNoDurationThresholds || !hasEffectiveDuration) 0.82f else 0.72f
        val minArtist = if (requireStrictNoDurationThresholds || !hasEffectiveDuration) 0.72f else 0.55f

        var bestEval: MatchEvaluation? = null
        for (hyp in plan.hypotheses) {
            if (hyp.title.isBlank()) continue
            val tSim = computeFieldSimilarity(hyp.title, candidateTitle)
            if (tSim < minTitle) continue

            val aSim = if (hyp.artist.isBlank()) {
                // Only allowed without artist when duration confirms the exact track on a duration-backed source
                if (!requireStrictNoDurationThresholds && hasEffectiveDuration && tSim >= 0.90f) 0.60f else 0f
            } else {
                computeArtistSimilarityAgainstHypothesis(hyp, plan.featArtists, candidateArtist)
            }
            if (aSim < minArtist) continue

            // Anti-junk modifier check (remix, slowed, sped up, nightcore, live, acoustic, instrumental)
            val candCombined = "$candidateArtist $candidateTitle".lowercase(Locale.US)
            var modifierPenalty = 0f
            for (mod in VERSION_MODIFIERS) {
                val candHas = Regex("""\b${Regex.escape(mod)}\b""", RegexOption.IGNORE_CASE).containsMatchIn(candCombined)
                if (candHas && mod !in plan.originalModifiers) {
                    modifierPenalty -= 40f
                    break
                }
            }

            val totalScore = (tSim * 100f) + (aSim * 75f) + durationBonus + modifierPenalty
            val candidateEval = MatchEvaluation(
                accepted = true,
                score = totalScore,
                titleSim = tSim,
                artistSim = aSim,
                bestHypothesis = hyp
            )
            if (bestEval == null || candidateEval.score > bestEval.score) {
                bestEval = candidateEval
            }
        }
        return bestEval
    }

    private val PLACEHOLDER_ARTIST_TOKENS = setOf(
        "", "unknown", "unknown artist", "various", "various artists", "va", "v a", "none", "n a"
    )

    internal fun isPlaceholderArtist(artist: String): Boolean {
        return normalizeForMatch(artist) in PLACEHOLDER_ARTIST_TOKENS
    }

    internal fun evaluateCandidateWithSplitFallback(
        plan: LyricsQueryPlan,
        trackDurationSec: Int,
        candidateArtist: String,
        candidateTitle: String,
        candidateDurationSec: Int,
        requireStrictNoDurationThresholds: Boolean,
        maxDurationDiffSec: Int = 15,
        allowUnknownArtistCombinedTitle: Boolean = true
    ): MatchEvaluation? {
        evaluateCandidateMetadata(
            plan = plan,
            trackDurationSec = trackDurationSec,
            candidateArtist = candidateArtist,
            candidateTitle = candidateTitle,
            candidateDurationSec = candidateDurationSec,
            requireStrictNoDurationThresholds = requireStrictNoDurationThresholds,
            maxDurationDiffSec = maxDurationDiffSec
        )?.let { return it }

        val placeholderArtist = isPlaceholderArtist(candidateArtist)
        val cleanedTitle = stripMetadataJunk(candidateTitle)
        if (cleanedTitle.isNotBlank() && cleanedTitle != candidateTitle) {
            evaluateCandidateMetadata(
                plan = plan,
                trackDurationSec = trackDurationSec,
                candidateArtist = candidateArtist,
                candidateTitle = cleanedTitle,
                candidateDurationSec = candidateDurationSec,
                requireStrictNoDurationThresholds = requireStrictNoDurationThresholds,
                maxDurationDiffSec = maxDurationDiffSec
            )?.let { return it }
        }

        val titleForSplit = stripJunkPreserveSeparator(candidateTitle)
        val byPair = Regex("""^(.+?)\s+by\s+(.+)$""", RegexOption.IGNORE_CASE).find(titleForSplit)?.let {
            it.groupValues[1].trim() to it.groupValues[2].trim()
        }
        val embeddedPair = splitTitleArtistPair(titleForSplit) ?: byPair
        if (embeddedPair != null) {
            val (rawLeft, rawRight) = embeddedPair
            val left = stripMetadataJunk(rawLeft).ifBlank { rawLeft }
            val right = stripMetadataJunk(rawRight).ifBlank { rawRight }
            val candArtistNorm = normalizeForMatch(candidateArtist)
            val lrEval = evaluateCandidateMetadata(
                plan = plan,
                trackDurationSec = trackDurationSec,
                candidateArtist = left,
                candidateTitle = right,
                candidateDurationSec = candidateDurationSec,
                requireStrictNoDurationThresholds = requireStrictNoDurationThresholds,
                maxDurationDiffSec = maxDurationDiffSec
            )?.takeIf {
                placeholderArtist ||
                    candArtistNorm.isBlank() ||
                    computeFieldSimilarity(candidateArtist, left) >= 0.45f ||
                    it.artistSim >= 0.80f
            }
            val rlEval = evaluateCandidateMetadata(
                plan = plan,
                trackDurationSec = trackDurationSec,
                candidateArtist = right,
                candidateTitle = left,
                candidateDurationSec = candidateDurationSec,
                requireStrictNoDurationThresholds = requireStrictNoDurationThresholds,
                maxDurationDiffSec = maxDurationDiffSec
            )?.takeIf {
                placeholderArtist ||
                    candArtistNorm.isBlank() ||
                    computeFieldSimilarity(candidateArtist, right) >= 0.45f ||
                    it.artistSim >= 0.80f
            }
            val bestEmbedded = when {
                lrEval != null && rlEval != null -> if (rlEval.score > lrEval.score) rlEval else lrEval
                else -> lrEval ?: rlEval
            }
            if (bestEmbedded != null) return bestEmbedded
        }

        if (allowUnknownArtistCombinedTitle && placeholderArtist && candidateTitle.isNotBlank()) {
            if (trackDurationSec > 0 && candidateDurationSec > 0 && abs(candidateDurationSec - trackDurationSec) > maxDurationDiffSec) {
                return null
            }
            val candTitleTokens = normalizeForMatch(candidateTitle).split(" ").filter { it.isNotBlank() }
            if (candTitleTokens.size >= 2) {
                val candCombinedLower = candidateTitle.lowercase(Locale.US)
                var modifierPenalty = 0f
                for (mod in VERSION_MODIFIERS) {
                    val candHas = Regex("""\b${Regex.escape(mod)}\b""", RegexOption.IGNORE_CASE).containsMatchIn(candCombinedLower)
                    if (candHas && mod !in plan.originalModifiers) {
                        modifierPenalty -= 40f
                        break
                    }
                }
                if (requireStrictNoDurationThresholds && modifierPenalty < 0f) return null

                var bestCombined: MatchEvaluation? = null
                for (hyp in plan.hypotheses) {
                    if (hyp.artist.isBlank() || hyp.title.isBlank()) continue
                    val aTokens = normalizeForMatch(hyp.artist).split(" ").filter { it.isNotBlank() }
                    val tTokens = normalizeForMatch(hyp.title).split(" ").filter { it.isNotBlank() }
                    if (aTokens.isEmpty() || tTokens.isEmpty()) continue
                    val candSet = candTitleTokens.toSet()
                    if (aTokens.all { it in candSet } && tTokens.all { it in candSet }) {
                        val combinedSim = computeSymmetricTokenSimilarity("${hyp.artist} ${hyp.title}", candidateTitle)
                        if (combinedSim >= 0.72f) {
                            val durBonus = if (trackDurationSec > 0 && candidateDurationSec > 0) {
                                val diff = abs(candidateDurationSec - trackDurationSec)
                                when {
                                    diff <= 2 -> 40f
                                    diff <= 7 -> 25f
                                    diff <= 15 -> 10f
                                    else -> 2f
                                }
                            } else 0f
                            val cand = MatchEvaluation(
                                accepted = true,
                                score = (combinedSim * 170f) + durBonus + modifierPenalty,
                                titleSim = combinedSim,
                                artistSim = combinedSim,
                                bestHypothesis = hyp
                            )
                            if (bestCombined == null || cand.score > bestCombined.score) {
                                bestCombined = cand
                            }
                        }
                    }
                }
                if (bestCombined != null) return bestCombined
            }
        }
        return null
    }

    private fun extractFallbackTitleQueries(plan: LyricsQueryPlan): List<String> {
        val out = linkedSetOf<String>()
        plan.hypotheses
            .filter { it.isSplitHypothesis && !it.label.startsWith("H2(R-L)") && it.title.isNotBlank() }
            .forEach { out.add(it.title.trim()) }
        if (plan.cleanTitle.isNotBlank()) {
            out.add(plan.cleanTitle.trim())
        }
        return out.toList()
    }

    // ---- 4. Public Entry Point & Orchestration ----

    fun resolveLyrics(
        rawArtist: String,
        rawTitle: String,
        trackDurationMs: Long = 0L,
        forceRefresh: Boolean = false,
        preferredProvider: String? = null,
        rawAlbum: String = ""
    ): LyricsResult {
        val trackDurationSec = if (trackDurationMs > 0L) (trackDurationMs / 1000L).toInt() else 0
        val plan = buildQueryPlan(rawArtist, rawTitle, rawAlbum)
        if (plan.cleanTitle.isBlank() && plan.cleanArtist.isBlank() && plan.hypotheses.isEmpty()) {
            return emptyNotFound(rawArtist, rawTitle)
        }

        val providerKey = preferredProvider?.lowercase(Locale.US)?.takeIf { it.isNotBlank() && it != "auto" }
        val trackIdentity = buildTrackIdentityKey(rawArtist, rawTitle)
        val durBucket = if (trackDurationSec > 0) (trackDurationSec / 5).toString() else "nodur"
        val cacheKey = "$trackIdentity|$durBucket|${providerKey ?: "auto"}"

        // Nuance 4: manual provider selection or forceRefresh clears previous manual override
        if (providerKey != null || forceRefresh) {
            clearManualOverride(rawArtist, rawTitle)
        }

        // Check active manual override (applies in Auto mode for both Player UI & HTTP /lyrics)
        if (providerKey == null && !forceRefresh) {
            manualOverrides[trackIdentity]?.let { overridden ->
                val cachedEntry = synchronized(cacheLock) { lyricsCache[cacheKey]?.result }
                val siblingCandidates = cachedEntry?.candidates.orEmpty().ifEmpty { listOf(overridden) }
                val statuses = cachedEntry?.providerStatuses.orEmpty()
                return overridden.toLyricsResult(siblingCandidates, statuses)
            }
        }

        if (!forceRefresh) {
            synchronized(cacheLock) {
                lyricsCache[cacheKey]?.let { entry ->
                    // Nuance 3: never return cached negative result if duration is now known and cached entry lacked duration
                    if (entry.result.found || trackDurationSec <= 0 || entry.trackDurationSec > 0) {
                        return entry.result
                    }
                }
            }
        }

        val statuses = Collections.synchronizedMap(LinkedHashMap<String, String>())
        val allCandidates = mutableListOf<LyricsCandidate>()

        if (providerKey != null) {
            val singlePool = runSingleProvider(providerKey, plan, trackDurationSec, statuses)
            allCandidates.addAll(singlePool)
            return finalizeResult(
                cacheKey = cacheKey,
                trackIdentity = trackIdentity,
                trackDurationSec = trackDurationSec,
                rawArtist = plan.cleanArtist.ifBlank { rawArtist },
                rawTitle = plan.cleanTitle.ifBlank { rawTitle },
                candidates = allCandidates,
                statuses = statuses,
                allowNegativeCache = trackDurationSec > 0
            )
        }

        // Phase 1: Parallel Synced Providers (LRCLIB + NetEase + KuGou) on local hypotheses
        runPhase1SyncedParallel(
            plan = plan,
            trackDurationSec = trackDurationSec,
            statuses = statuses,
            outCandidates = allCandidates
        )

        val hasValidSynced = allCandidates.any { it.synced && it.lines.size >= MIN_SYNCED_LINES }

        // Hypothesis 3: Canonicalization via iTunes / Deezer ONLY if Phase 1 found NO synced LRC
        if (!hasValidSynced) {
            val canonicalHyp = resolveCanonicalMetadataHypothesis(plan, trackDurationSec, statuses)
            if (canonicalHyp != null) {
                val canonicalPlan = plan.copy(hypotheses = listOf(canonicalHyp))
                runPhase1SyncedParallel(
                    plan = canonicalPlan,
                    trackDurationSec = trackDurationSec,
                    statuses = statuses,
                    outCandidates = allCandidates
                )
            }
        }

        val hasSyncedAfterCanonical = allCandidates.any { it.synced && it.lines.size >= MIN_SYNCED_LINES }

        // Phase 2: Plain Fallback — Genius + Musixmatch + AZLyrics (parallel), Lyrics.ovh strictly as last resort
        if (!hasSyncedAfterCanonical) {
            val p2Pool = Executors.newFixedThreadPool(3)
            try {
                val fGenius = p2Pool.submit(Callable { fetchGeniusCandidates(plan, trackDurationSec, statuses) })
                val fMxm = p2Pool.submit(Callable { fetchMusixmatchCandidates(plan, trackDurationSec, statuses) })
                val fAz = p2Pool.submit(Callable { fetchAzLyricsCandidates(plan, trackDurationSec, statuses) })
                runCatching { fGenius.get(6, TimeUnit.SECONDS) }.getOrNull()?.let { allCandidates.addAll(it) }
                runCatching { fMxm.get(6, TimeUnit.SECONDS) }.getOrNull()?.let { allCandidates.addAll(it) }
                runCatching { fAz.get(6, TimeUnit.SECONDS) }.getOrNull()?.let { allCandidates.addAll(it) }
            } finally {
                p2Pool.shutdownNow()
            }

            if (allCandidates.isEmpty()) {
                val ovhCandidates = runCatching {
                    fetchLyricsOvhCandidates(plan, trackDurationSec, statuses)
                }.getOrDefault(emptyList())
                allCandidates.addAll(ovhCandidates)
            }
        }

        return finalizeResult(
            cacheKey = cacheKey,
            trackIdentity = trackIdentity,
            trackDurationSec = trackDurationSec,
            rawArtist = plan.cleanArtist.ifBlank { rawArtist },
            rawTitle = plan.cleanTitle.ifBlank { rawTitle },
            candidates = allCandidates,
            statuses = statuses,
            allowNegativeCache = trackDurationSec > 0
        )
    }

    fun diagnoseAllProviders(
        rawArtist: String = "The Weeknd",
        rawTitle: String = "Blinding Lights",
        trackDurationMs: Long = 200_000L,
        ignoreCooldown: Boolean = false,
        perProviderTimeoutMs: Long = 5_000L,
        rawAlbum: String = ""
    ): LyricsProvidersDiagnosticReport {
        val effectiveArtist = rawArtist.trim().ifBlank { "The Weeknd" }
        val effectiveTitle = rawTitle.trim().ifBlank { "Blinding Lights" }
        val effectiveDurationMs = if (trackDurationMs > 0L) trackDurationMs else 200_000L
        val trackDurationSec = (effectiveDurationMs / 1000L).toInt().coerceAtLeast(0)
        val plan = buildQueryPlan(effectiveArtist, effectiveTitle, rawAlbum)
        val startedAtMs = System.currentTimeMillis()
        val totalStartNs = System.nanoTime()

        val providers = ALL_REGISTERED_LYRICS_PROVIDERS
        val pool = Executors.newFixedThreadPool(providers.size.coerceIn(1, 11))
        val entries = try {
            val futures = providers.map { spec ->
                spec to pool.submit(Callable {
                    runSingleProviderDiagnostic(
                        spec = spec,
                        plan = plan,
                        trackDurationSec = trackDurationSec,
                        ignoreCooldown = ignoreCooldown
                    )
                })
            }
            futures.map { (spec, future) ->
                try {
                    future.get(perProviderTimeoutMs, TimeUnit.MILLISECONDS)
                } catch (_: Throwable) {
                    val activeCd = HostCooldownGuard.checkCooldown(spec.category.cooldownBucket)
                    LyricsProviderDiagnosticEntry(
                        providerId = spec.id,
                        providerName = spec.displayName,
                        status = LyricsDiagnosticStatus.NETWORK_ERROR,
                        statusDetail = "Ошибка сети / Таймаут (>${perProviderTimeoutMs / 1000L} с)",
                        httpCode = null,
                        latencyMs = perProviderTimeoutMs,
                        syncedLinesCount = 0,
                        wasInCooldown = activeCd != null,
                        cooldownUntilLabel = activeCd?.let { NetworkLogStore.formatTimestampHHmm(it.untilMs) }
                    )
                }
            }
        } finally {
            pool.shutdownNow()
        }

        val totalDurationMs = ((System.nanoTime() - totalStartNs) / 1_000_000L).coerceAtLeast(0L)
        return LyricsProvidersDiagnosticReport(
            artist = effectiveArtist,
            title = effectiveTitle,
            ignoreCooldown = ignoreCooldown,
            checkedAtMs = startedAtMs,
            totalDurationMs = totalDurationMs,
            entries = entries
        )
    }

    private fun runSingleProviderDiagnostic(
        spec: LyricsProviderSpec,
        plan: LyricsQueryPlan,
        trackDurationSec: Int,
        ignoreCooldown: Boolean
    ): LyricsProviderDiagnosticEntry {
        val activeCd = HostCooldownGuard.checkCooldown(spec.category.cooldownBucket)
        val wasInCooldown = activeCd != null
        val cooldownUntilLabel = activeCd?.let { NetworkLogStore.formatTimestampHHmm(it.untilMs) }

        if (activeCd != null && !ignoreCooldown) {
            val status = when (activeCd.reasonCode) {
                429 -> LyricsDiagnosticStatus.RATE_LIMITED
                401, 403 -> if (spec.id == "musixmatch") {
                    LyricsDiagnosticStatus.UNAVAILABLE_ANTIBOT
                } else {
                    LyricsDiagnosticStatus.BLOCKED
                }
                else -> LyricsDiagnosticStatus.NETWORK_ERROR
            }
            val codeLabel = if (activeCd.reasonCode > 0) "HTTP ${activeCd.reasonCode}" else "Сеть"
            val detail = if (status == LyricsDiagnosticStatus.UNAVAILABLE_ANTIBOT) {
                "${LyricsDiagnosticStatus.UNAVAILABLE_ANTIBOT.label} (пауза $codeLabel до $cooldownUntilLabel)"
            } else {
                "Пауза ($codeLabel до $cooldownUntilLabel)"
            }
            return LyricsProviderDiagnosticEntry(
                providerId = spec.id,
                providerName = spec.displayName,
                status = status,
                statusDetail = detail,
                httpCode = activeCd.reasonCode.takeIf { it > 0 },
                latencyMs = 0L,
                syncedLinesCount = 0,
                wasInCooldown = true,
                cooldownUntilLabel = cooldownUntilLabel
            )
        }

        val statuses = Collections.synchronizedMap(LinkedHashMap<String, String>())
        val trace = DiagnosticProbeTrace()
        val startNs = System.nanoTime()
        val candidates = try {
            runSingleProvider(
                providerKey = spec.id,
                plan = plan,
                trackDurationSec = trackDurationSec,
                statuses = statuses,
                ignoreCooldown = ignoreCooldown,
                probeTrace = trace
            )
        } catch (t: Throwable) {
            trace.networkErrorLabel = t.javaClass.simpleName
            emptyList()
        }
        val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
        val classified = classifyLyricsDiagnosticOutcome(
            candidates = candidates,
            httpCodes = trace.snapshotHttpCodes(),
            hadBlockSignal = trace.hadBlockSignal,
            hadAntibotSignal = trace.hadAntibotSignal,
            antibotDetail = trace.antibotDetail,
            hadTimeout = trace.hadTimeout,
            networkErrorLabel = trace.networkErrorLabel
        )
        return LyricsProviderDiagnosticEntry(
            providerId = spec.id,
            providerName = spec.displayName,
            status = classified.status,
            statusDetail = classified.statusDetail,
            httpCode = classified.httpCode,
            latencyMs = latencyMs,
            syncedLinesCount = classified.syncedLinesCount,
            wasInCooldown = wasInCooldown,
            cooldownUntilLabel = cooldownUntilLabel
        )
    }

    private fun runSingleProvider(
        providerKey: String,
        plan: LyricsQueryPlan,
        trackDurationSec: Int,
        statuses: MutableMap<String, String>,
        ignoreCooldown: Boolean = false,
        probeTrace: DiagnosticProbeTrace? = null
    ): List<LyricsCandidate> {
        return when (providerKey) {
            "lrclib" -> fetchLrcLibCandidates(plan, trackDurationSec, statuses, ignoreCooldown, probeTrace)
            "lyricsplus" -> fetchLyricsPlusCandidates(plan, trackDurationSec, statuses, ignoreCooldown, probeTrace)
            "betterlyrics" -> fetchBetterLyricsCandidates(plan, trackDurationSec, statuses, ignoreCooldown, probeTrace)
            "unison" -> fetchUnisonCandidates(plan, trackDurationSec, statuses, ignoreCooldown, probeTrace)
            "megalobiz" -> fetchMegalobizCandidates(plan, trackDurationSec, statuses, ignoreCooldown, probeTrace)
            "kugou" -> fetchKuGouCandidates(plan, trackDurationSec, statuses, ignoreCooldown, probeTrace)
            "netease" -> fetchNetEaseCandidates(plan, trackDurationSec, statuses, ignoreCooldown, probeTrace)
            "musixmatch" -> fetchMusixmatchCandidates(plan, trackDurationSec, statuses, ignoreCooldown, probeTrace)
            "azlyrics" -> fetchAzLyricsCandidates(plan, trackDurationSec, statuses, ignoreCooldown, probeTrace)
            "genius" -> fetchGeniusCandidates(plan, trackDurationSec, statuses, ignoreCooldown, probeTrace)
            "lyrics_ovh" -> fetchLyricsOvhCandidates(plan, trackDurationSec, statuses, ignoreCooldown, probeTrace)
            else -> emptyList()
        }
    }

    private fun runPhase1SyncedParallel(
        plan: LyricsQueryPlan,
        trackDurationSec: Int,
        statuses: MutableMap<String, String>,
        outCandidates: MutableList<LyricsCandidate>
    ) {
        val pool = Executors.newFixedThreadPool(7)
        try {
            val fLrc = pool.submit(Callable { fetchLrcLibCandidates(plan, trackDurationSec, statuses) })
            val fLyricsPlus = pool.submit(Callable { fetchLyricsPlusCandidates(plan, trackDurationSec, statuses) })
            val fBetterLyrics = pool.submit(Callable { fetchBetterLyricsCandidates(plan, trackDurationSec, statuses) })
            val fUnison = pool.submit(Callable { fetchUnisonCandidates(plan, trackDurationSec, statuses) })
            val fNet = pool.submit(Callable { fetchNetEaseCandidates(plan, trackDurationSec, statuses) })
            val fKugou = pool.submit(Callable { fetchKuGouCandidates(plan, trackDurationSec, statuses) })
            val fMegalobiz = pool.submit(Callable { fetchMegalobizCandidates(plan, trackDurationSec, statuses) })

            runCatching { fLrc.get(8, TimeUnit.SECONDS) }.getOrNull()?.let { outCandidates.addAll(it) }
            runCatching { fLyricsPlus.get(7, TimeUnit.SECONDS) }.getOrNull()?.let { outCandidates.addAll(it) }
            runCatching { fBetterLyrics.get(6, TimeUnit.SECONDS) }.getOrNull()?.let { outCandidates.addAll(it) }
            runCatching { fUnison.get(6, TimeUnit.SECONDS) }.getOrNull()?.let { outCandidates.addAll(it) }
            runCatching { fNet.get(7, TimeUnit.SECONDS) }.getOrNull()?.let { outCandidates.addAll(it) }
            runCatching { fKugou.get(6, TimeUnit.SECONDS) }.getOrNull()?.let { outCandidates.addAll(it) }
            runCatching { fMegalobiz.get(6, TimeUnit.SECONDS) }.getOrNull()?.let { outCandidates.addAll(it) }
        } finally {
            pool.shutdownNow()
        }
    }

    private fun finalizeResult(
        cacheKey: String,
        trackIdentity: String,
        trackDurationSec: Int,
        rawArtist: String,
        rawTitle: String,
        candidates: List<LyricsCandidate>,
        statuses: Map<String, String>,
        allowNegativeCache: Boolean
    ): LyricsResult {
        val ranked = rankAndDeduplicateCandidates(candidates).take(MAX_TOP_CANDIDATES)
        val statusSnapshot = LinkedHashMap(statuses)
        if (ranked.isEmpty()) {
            val emptyRes = emptyNotFound(rawArtist, rawTitle, statusSnapshot)
            if (allowNegativeCache) {
                cacheResult(cacheKey, CachedLyricsEntry(trackDurationSec, emptyRes))
            }
            return emptyRes
        }

        val overrideCand = manualOverrides[trackIdentity]
        val chosen = overrideCand ?: ranked.first()
        val finalRes = chosen.toLyricsResult(ranked, statusSnapshot)
        cacheResult(cacheKey, CachedLyricsEntry(trackDurationSec, finalRes))
        return finalRes
    }

    internal fun rankAndDeduplicateCandidates(candidates: List<LyricsCandidate>): List<LyricsCandidate> {
        val sorted = candidates.sortedWith(
            compareByDescending<LyricsCandidate> { candidate ->
                when (candidate.syncMode) {
                    LyricsSyncMode.WORD_SYNCED -> 2
                    LyricsSyncMode.LINE_SYNCED -> 1
                    LyricsSyncMode.UNSYNCED -> 0
                }
            }.thenByDescending { it.score }
        )
        val seen = hashSetOf<String>()
        val result = mutableListOf<LyricsCandidate>()
        for (c in sorted) {
            val dedupKey = "${c.source}|${normalizeForMatch(c.artist)}|${normalizeForMatch(c.title)}|${c.syncMode}|${c.durationSec}"
            if (seen.add(dedupKey)) {
                result.add(c)
            }
        }
        return result
    }

    private fun emptyNotFound(
        artist: String,
        title: String,
        statuses: Map<String, String> = emptyMap()
    ) = LyricsResult(
        found = false,
        source = "none",
        artist = artist,
        title = title,
        synced = false,
        syncedLyrics = "",
        plainLyrics = "",
        lines = emptyList(),
        candidates = emptyList(),
        selectedCandidateId = "",
        providerStatuses = statuses
    )

    private fun cacheResult(key: String, entry: CachedLyricsEntry) {
        synchronized(cacheLock) {
            lyricsCache[key] = entry
        }
    }

    // ---- 5. Provider Implementations ----

    private fun checkProviderCooldownStatus(category: NetworkCategory): String? {
        val info = HostCooldownGuard.checkCooldown(category.cooldownBucket) ?: return null
        return "HTTP ${info.reasonCode} (пауза до ${NetworkLogStore.formatTimestampHHmm(info.untilMs)})"
    }

    private fun fetchLrcLibCandidates(
        plan: LyricsQueryPlan,
        trackDurationSec: Int,
        statuses: MutableMap<String, String>,
        ignoreCooldown: Boolean = false,
        probeTrace: DiagnosticProbeTrace? = null
    ): List<LyricsCandidate> {
        if (!ignoreCooldown) {
            checkProviderCooldownStatus(NetworkCategory.LRCLIB)?.let {
                statuses["LRCLIB"] = it
                return emptyList()
            }
        }
        val headers = mapOf("User-Agent" to LRCLIB_USER_AGENT)
        val collected = mutableListOf<LyricsCandidate>()
        var lastNote = "200 (0 совп.)"
        var hasFoundSynced = false
        val diagCap = probeTrace != null
        val reqTimeout = if (diagCap) 4000L else null

        try {
            // Step A: Try /api/get first on top hypotheses (fast exact hit)
            for (hyp in plan.hypotheses.take(if (diagCap) 1 else 4)) {
                if (hyp.artist.isBlank() || hyp.title.isBlank()) continue
                val durParam = if (trackDurationSec > 0) "&duration=$trackDurationSec" else ""
                val getUrl = "https://lrclib.net/api/get?artist_name=${urlEncode(hyp.artist)}&track_name=${urlEncode(hyp.title)}$durParam"
                val res = BridgeHttpClient.getTextDetailed(
                    url = getUrl,
                    useCatalogClient = true,
                    headers = headers,
                    maxRetries = 0,
                    customCallTimeoutMs = reqTimeout,
                    ignoreCooldown = ignoreCooldown
                )
                probeTrace?.recordResult(res.httpCode, res.errorLabel)
                if (res.isCooldown || res.httpCode == 403 || res.httpCode == 429) {
                    statuses["LRCLIB"] = res.errorLabel ?: "HTTP ${res.httpCode}"
                    return collected
                }
                if (res.errorLabel != null) {
                    lastNote = res.errorLabel
                    continue
                }
                val body = res.body ?: continue
                parseCompatJsonObject(body)?.let { obj ->
                    parseLrcLibCandidate(obj, plan, trackDurationSec, idx = 0)?.let { cand ->
                        collected.add(cand)
                        if (cand.synced) hasFoundSynced = true
                    }
                }
                if (hasFoundSynced) break
            }

            // Step B: ALWAYS run /api/search if /api/get yielded no synced LRC (or 404)
            if (!hasFoundSynced) {
                for (hyp in plan.hypotheses.take(if (diagCap) 1 else 5)) {
                    if (hyp.title.isBlank()) continue
                    val searchUrls = buildList {
                        if (hyp.artist.isNotBlank()) {
                            add("https://lrclib.net/api/search?track_name=${urlEncode(hyp.title)}&artist_name=${urlEncode(hyp.artist)}")
                            if (!diagCap) {
                                add("https://lrclib.net/api/search?q=${urlEncode("${hyp.artist} ${hyp.title}")}")
                            }
                        } else {
                            add("https://lrclib.net/api/search?q=${urlEncode(hyp.title)}")
                        }
                    }
                    for (url in searchUrls) {
                        val res = BridgeHttpClient.getTextDetailed(
                            url = url,
                            useCatalogClient = true,
                            headers = headers,
                            maxRetries = 0,
                            customCallTimeoutMs = reqTimeout,
                            ignoreCooldown = ignoreCooldown
                        )
                        probeTrace?.recordResult(res.httpCode, res.errorLabel)
                        if (res.isCooldown || res.httpCode == 403 || res.httpCode == 429) {
                            statuses["LRCLIB"] = res.errorLabel ?: "HTTP ${res.httpCode}"
                            return collected
                        }
                        if (res.errorLabel != null) {
                            lastNote = res.errorLabel
                            continue
                        }
                        val body = res.body ?: continue
                        val arr = parseCompatJsonArray(body) ?: continue
                        for (i in 0 until arr.length().coerceAtMost(20)) {
                            val item = arr.optJSONObject(i) ?: continue
                            parseLrcLibCandidate(item, plan, trackDurationSec, idx = i)?.let { cand ->
                                collected.add(cand)
                                if (cand.synced) hasFoundSynced = true
                            }
                        }
                        if (hasFoundSynced) break
                    }
                    if (hasFoundSynced) break
                }
            }

            // Pure-Title / Free-Text server-side fallback with relaxed ±20s tolerance for SoundCloud drift
            if (!diagCap && !hasFoundSynced) {
                val fallbackQueries = extractFallbackTitleQueries(plan)
                val pureUrls = buildList {
                    for (qTitle in fallbackQueries.take(2)) {
                        add("https://lrclib.net/api/search?track_name=${urlEncode(qTitle)}")
                        add("https://lrclib.net/api/search?q=${urlEncode(qTitle)}")
                    }
                    val firstHyp = plan.hypotheses.firstOrNull()
                    if (firstHyp != null && firstHyp.artist.isNotBlank() && firstHyp.title.isNotBlank()) {
                        add("https://lrclib.net/api/search?q=${urlEncode("${firstHyp.artist} ${firstHyp.title}")}")
                    }
                }.distinct()
                for (url in pureUrls) {
                    val res = BridgeHttpClient.getTextDetailed(
                        url = url,
                        useCatalogClient = true,
                        headers = headers,
                        maxRetries = 0,
                        ignoreCooldown = ignoreCooldown
                    )
                    probeTrace?.recordResult(res.httpCode, res.errorLabel)
                    if (res.isCooldown || res.httpCode == 403 || res.httpCode == 429) {
                        statuses["LRCLIB"] = res.errorLabel ?: "HTTP ${res.httpCode}"
                        return collected
                    }
                    if (res.errorLabel != null) {
                        lastNote = res.errorLabel
                        continue
                    }
                    val body = res.body ?: continue
                    val arr = parseCompatJsonArray(body) ?: continue
                    for (i in 0 until arr.length().coerceAtMost(20)) {
                        val item = arr.optJSONObject(i) ?: continue
                        parseLrcLibCandidate(item, plan, trackDurationSec, idx = i, maxDurationDiffSec = 20)?.let { cand ->
                            collected.add(cand)
                            if (cand.synced) hasFoundSynced = true
                        }
                    }
                    if (hasFoundSynced || collected.isNotEmpty()) break
                }
            }
        } catch (t: Throwable) {
            lastNote = t.javaClass.simpleName
            probeTrace?.networkErrorLabel = lastNote
        }

        val syncedCount = collected.count { it.synced }
        statuses["LRCLIB"] = when {
            syncedCount > 0 -> "200 ($syncedCount sync)"
            collected.isNotEmpty() -> "200 (${collected.size} plain)"
            else -> lastNote
        }
        return collected
    }

    private fun parseLrcLibCandidate(
        obj: CompatJsonObj,
        plan: LyricsQueryPlan,
        trackDurationSec: Int,
        idx: Int,
        maxDurationDiffSec: Int = 15
    ): LyricsCandidate? {
        if (obj.optBoolean("instrumental", false)) return null
        val itemArtist = obj.optString("artistName").trim()
        val itemTitle = obj.optString("trackName").trim()
        val itemDurationSec = obj.optDouble("duration", 0.0).toInt().coerceAtLeast(0)

        val eval = evaluateCandidateWithSplitFallback(
            plan = plan,
            trackDurationSec = trackDurationSec,
            candidateArtist = itemArtist,
            candidateTitle = itemTitle,
            candidateDurationSec = itemDurationSec,
            requireStrictNoDurationThresholds = false,
            maxDurationDiffSec = maxDurationDiffSec
        ) ?: return null

        val syncedRaw = obj.optString("syncedLyrics").takeIf { it != "null" && it.isNotBlank() } ?: ""
        val plainRaw = obj.optString("plainLyrics").takeIf { it != "null" && it.isNotBlank() } ?: ""
        if (syncedRaw.isBlank() && plainRaw.isBlank()) return null

        val lines = if (syncedRaw.isNotBlank()) parseLrcLines(syncedRaw) else emptyList()
        val validSynced = lines.size >= MIN_SYNCED_LINES
        val effectivePlain = plainRaw.ifBlank { lines.joinToString("\n") { it.text } }
        if (!validSynced && effectivePlain.isBlank()) return null

        val id = "lrclib_${obj.optLong("id", idx.toLong())}_${if (validSynced) "s" else "p"}"
        return LyricsCandidate(
            id = id,
            source = "lrclib",
            artist = itemArtist.ifBlank { eval.bestHypothesis.artist },
            title = itemTitle.ifBlank { eval.bestHypothesis.title },
            durationSec = itemDurationSec,
            synced = validSynced,
            syncedLyrics = if (validSynced) syncedRaw else "",
            plainLyrics = effectivePlain,
            lines = if (validSynced) lines else emptyList(),
            score = eval.score + (if (validSynced) 12f else 0f),
            titleSimilarity = eval.titleSim,
            artistSimilarity = eval.artistSim
        )
    }

    internal data class NetEaseSearchSong(
        val songId: Long,
        val title: String,
        val artist: String,
        val durationSec: Int
    )

    internal fun parseNetEaseSearchSongs(jsonBody: String): List<NetEaseSearchSong> {
        val songs = parseCompatJsonObject(jsonBody)?.optJSONObject("result")?.optJSONArray("songs")
            ?: return emptyList()
        val out = mutableListOf<NetEaseSearchSong>()
        for (i in 0 until songs.length().coerceAtMost(10)) {
            val song = songs.optJSONObject(i) ?: continue
            val songId = song.optLong("id", -1L)
            if (songId <= 0L) continue
            val songTitle = song.optString("name").trim()
            val artistsArr = song.optJSONArray("ar") ?: song.optJSONArray("artists")
            val songArtist = buildList {
                if (artistsArr != null) {
                    for (aIdx in 0 until artistsArr.length()) {
                        artistsArr.optJSONObject(aIdx)?.optString("name")?.takeIf { it.isNotBlank() }?.let { add(it) }
                    }
                }
            }.joinToString(", ")
            val durMs = song.optLong("dt", 0L).takeIf { it > 0L } ?: song.optLong("duration", 0L)
            val songDurationSec = (durMs / 1000L).toInt().coerceAtLeast(0)
            if (songTitle.isNotBlank()) {
                out.add(NetEaseSearchSong(songId = songId, title = songTitle, artist = songArtist, durationSec = songDurationSec))
            }
        }
        return out
    }

    private fun evaluateNetEaseSong(
        plan: LyricsQueryPlan,
        trackDurationSec: Int,
        song: NetEaseSearchSong,
        maxDurationDiffSec: Int = 15
    ): MatchEvaluation? {
        return evaluateCandidateWithSplitFallback(
            plan = plan,
            trackDurationSec = trackDurationSec,
            candidateArtist = song.artist,
            candidateTitle = song.title,
            candidateDurationSec = song.durationSec,
            requireStrictNoDurationThresholds = false,
            maxDurationDiffSec = maxDurationDiffSec
        )
    }

    private fun fetchNetEaseCandidates(
        plan: LyricsQueryPlan,
        trackDurationSec: Int,
        statuses: MutableMap<String, String>,
        ignoreCooldown: Boolean = false,
        probeTrace: DiagnosticProbeTrace? = null
    ): List<LyricsCandidate> {
        if (!ignoreCooldown) {
            checkProviderCooldownStatus(NetworkCategory.NETEASE)?.let {
                statuses["NetEase"] = it
                return emptyList()
            }
        }
        val headers = mapOf(
            "User-Agent" to BridgeHttpClient.DESKTOP_CHROME_USER_AGENT,
            "Referer" to "https://music.163.com/",
            "Origin" to "https://music.163.com",
            "Cookie" to "os=pc; appver=2.9.7"
        )
        val collected = mutableListOf<LyricsCandidate>()
        var lastNote = "200 (0 совп.)"
        val diagCap = probeTrace != null

        class PreScoredSong(
            val songId: Long,
            val title: String,
            val artist: String,
            val durationSec: Int,
            val eval: MatchEvaluation
        )

        val scoredSongs = mutableListOf<PreScoredSong>()
        val seenIds = hashSetOf<Long>()

        try {
            for (hyp in plan.hypotheses.take(if (diagCap) 1 else 4)) {
                val query = "${hyp.artist} ${hyp.title}".trim()
                if (query.isBlank()) continue
                val res = BridgeHttpClient.postFormDetailed(
                    url = "https://music.163.com/api/cloudsearch/pc",
                    formBody = "s=${urlEncode(query)}&type=1&limit=5&offset=0",
                    useCatalogClient = true,
                    headers = headers,
                    customCallTimeoutMs = if (diagCap) 4000L else 5500L,
                    ignoreCooldown = ignoreCooldown
                )
                probeTrace?.recordResult(res.httpCode, res.errorLabel)
                if (res.isCooldown || res.httpCode == 403 || res.httpCode == 429) {
                    statuses["NetEase"] = res.errorLabel ?: "HTTP ${res.httpCode}"
                    return emptyList()
                }
                if (res.errorLabel != null) {
                    lastNote = res.errorLabel
                    continue
                }
                val body = res.body ?: continue
                for (song in parseNetEaseSearchSongs(body)) {
                    if (!seenIds.add(song.songId)) continue
                    val eval = evaluateNetEaseSong(plan, trackDurationSec, song, maxDurationDiffSec = 15) ?: continue
                    scoredSongs.add(PreScoredSong(song.songId, song.title, song.artist, song.durationSec, eval))
                }
                if (scoredSongs.isNotEmpty()) break
            }

            if (!diagCap && scoredSongs.isEmpty()) {
                for (fallbackTitle in extractFallbackTitleQueries(plan).take(2)) {
                    val res = BridgeHttpClient.postFormDetailed(
                        url = "https://music.163.com/api/cloudsearch/pc",
                        formBody = "s=${urlEncode(fallbackTitle)}&type=1&limit=6&offset=0",
                        useCatalogClient = true,
                        headers = headers,
                        customCallTimeoutMs = 5500L,
                        ignoreCooldown = ignoreCooldown
                    )
                    probeTrace?.recordResult(res.httpCode, res.errorLabel)
                    val body = res.body ?: continue
                    for (song in parseNetEaseSearchSongs(body)) {
                        if (!seenIds.add(song.songId)) continue
                        val eval = evaluateNetEaseSong(plan, trackDurationSec, song, maxDurationDiffSec = 20) ?: continue
                        scoredSongs.add(PreScoredSong(song.songId, song.title, song.artist, song.durationSec, eval))
                    }
                    if (scoredSongs.isNotEmpty()) break
                }
            }

            // Fetch lyrics ONLY for top 2 scored songs (or top 1 in diagnostic mode)
            val topSongs = scoredSongs.sortedByDescending { it.eval.score }.take(if (diagCap) 1 else 2)
            for (song in topSongs) {
                val lyricUrl = "https://music.163.com/api/song/lyric?id=${song.songId}&lv=1&kv=1&tv=-1&yv=1"
                val lrcRes = BridgeHttpClient.getTextDetailed(
                    url = lyricUrl,
                    useCatalogClient = true,
                    headers = headers,
                    maxRetries = 0,
                    customCallTimeoutMs = if (diagCap) 3500L else 5000L,
                    ignoreCooldown = ignoreCooldown
                )
                probeTrace?.recordResult(lrcRes.httpCode, lrcRes.errorLabel)
                if (lrcRes.isCooldown || lrcRes.httpCode == 403 || lrcRes.httpCode == 429) {
                    statuses["NetEase"] = lrcRes.errorLabel ?: "HTTP ${lrcRes.httpCode}"
                    break
                }
                val lyricBody = lrcRes.body ?: continue
                val lyricJson = parseCompatJsonObject(lyricBody) ?: continue
                if (lyricJson.optBoolean("nolyric", false) || lyricJson.optBoolean("uncollected", false)) continue

                val yrcRaw = lyricJson.optJSONObject("yrc")?.optString("lyric").orEmpty()
                val lrcRaw = lyricJson.optJSONObject("lrc")?.optString("lyric").orEmpty()
                val klyricRaw = lyricJson.optJSONObject("klyric")?.optString("lyric").orEmpty()

                val yrcLines = if (yrcRaw.isNotBlank()) stripCreditMetaLinesIfBodyExists(parseNetEaseYrc(yrcRaw)) else emptyList()
                val lrcLines = if (lrcRaw.isNotBlank()) stripCreditMetaLinesIfBodyExists(parseLrcLines(lrcRaw)) else emptyList()
                val klyricLines = if (lrcLines.size < MIN_SYNCED_LINES && klyricRaw.isNotBlank()) {
                    stripCreditMetaLinesIfBodyExists(parseLrcLines(klyricRaw))
                } else emptyList()

                val chosenLines = when {
                    yrcLines.size >= MIN_SYNCED_LINES && yrcLines.any { it.words.isNotEmpty() } -> yrcLines
                    lrcLines.size >= MIN_SYNCED_LINES -> lrcLines
                    klyricLines.size >= MIN_SYNCED_LINES -> klyricLines
                    else -> emptyList()
                }

                if (chosenLines.isNotEmpty()) {
                    val plain = chosenLines.joinToString("\n") { it.text }
                    collected.add(
                        LyricsCandidate(
                            id = "netease_${song.songId}_s",
                            source = "netease",
                            artist = song.artist.ifBlank { song.eval.bestHypothesis.artist },
                            title = song.title.ifBlank { song.eval.bestHypothesis.title },
                            durationSec = song.durationSec,
                            synced = true,
                            syncedLyrics = if (chosenLines === yrcLines || chosenLines === klyricLines) {
                                formatLinesAsLrc(chosenLines)
                            } else lrcRaw,
                            plainLyrics = plain,
                            lines = chosenLines,
                            score = song.eval.score + (if (chosenLines === yrcLines) 15f else 8f),
                            titleSimilarity = song.eval.titleSim,
                            artistSimilarity = song.eval.artistSim
                        )
                    )
                } else if (lrcRaw.isNotBlank()) {
                    val cleanedPlain = lrcRaw
                        .replace(Regex("""\[[a-zA-Z]+:[^\]]*]"""), "")
                        .lines()
                        .map { it.trim() }
                        .filter { it.isNotBlank() && !META_CREDIT_LINE_REGEX.containsMatchIn(it) }
                        .joinToString("\n")
                    if (cleanedPlain.lines().size >= MIN_SYNCED_LINES) {
                        collected.add(
                            LyricsCandidate(
                                id = "netease_${song.songId}_p",
                                source = "netease",
                                artist = song.artist.ifBlank { song.eval.bestHypothesis.artist },
                                title = song.title.ifBlank { song.eval.bestHypothesis.title },
                                durationSec = song.durationSec,
                                synced = false,
                                syncedLyrics = "",
                                plainLyrics = cleanedPlain,
                                lines = emptyList(),
                                score = song.eval.score,
                                titleSimilarity = song.eval.titleSim,
                                artistSimilarity = song.eval.artistSim
                            )
                        )
                    }
                }
            }
        } catch (t: Throwable) {
            lastNote = t.javaClass.simpleName
            probeTrace?.networkErrorLabel = lastNote
        }

        val syncedCount = collected.count { it.synced }
        statuses["NetEase"] = when {
            syncedCount > 0 -> "200 ($syncedCount sync)"
            collected.isNotEmpty() -> "200 (${collected.size} plain)"
            else -> lastNote
        }
        return collected
    }

    private fun fetchKuGouCandidates(
        plan: LyricsQueryPlan,
        trackDurationSec: Int,
        statuses: MutableMap<String, String>,
        ignoreCooldown: Boolean = false,
        probeTrace: DiagnosticProbeTrace? = null
    ): List<LyricsCandidate> {
        if (!ignoreCooldown) {
            checkProviderCooldownStatus(NetworkCategory.KUGOU)?.let {
                statuses["KuGou"] = it
                return emptyList()
            }
        }
        val headers = mapOf("User-Agent" to BridgeHttpClient.BROWSER_USER_AGENT)
        val collected = mutableListOf<LyricsCandidate>()
        var lastNote = "200 (0 совп.)"
        val diagCap = probeTrace != null

        class KuGouPreMatch(
            val hash: String,
            val title: String,
            val artist: String,
            val durationSec: Int,
            val eval: MatchEvaluation
        )

        val preMatches = mutableListOf<KuGouPreMatch>()
        val seenHashes = hashSetOf<String>()

        try {
            for (hyp in plan.hypotheses.take(if (diagCap) 1 else 4)) {
                val query = "${hyp.artist} ${hyp.title}".trim()
                if (query.isBlank()) continue
                val searchUrl = "https://mobileservice.kugou.com/api/v3/search/song?format=json&keyword=${urlEncode(query)}&page=1&pagesize=8&showtype=1"
                val res = BridgeHttpClient.getTextDetailed(
                    url = searchUrl,
                    useCatalogClient = true,
                    headers = headers,
                    maxRetries = 0,
                    customCallTimeoutMs = if (diagCap) 3500L else 4500L,
                    ignoreCooldown = ignoreCooldown
                )
                probeTrace?.recordResult(res.httpCode, res.errorLabel)
                if (res.isCooldown || res.httpCode == 403 || res.httpCode == 429) {
                    statuses["KuGou"] = res.errorLabel ?: "HTTP ${res.httpCode}"
                    return emptyList()
                }
                if (res.errorLabel != null) {
                    lastNote = res.errorLabel
                    continue
                }
                val body = res.body ?: continue
                val infoArr = parseCompatJsonObject(body)?.optJSONObject("data")?.optJSONArray("info") ?: continue
                for (i in 0 until infoArr.length().coerceAtMost(8)) {
                    val item = infoArr.optJSONObject(i) ?: continue
                    val hash = item.optString("hash").trim()
                    if (hash.isBlank() || !seenHashes.add(hash)) continue
                    val candTitle = item.optString("songname").trim()
                    val candArtist = item.optString("singername").trim()
                    val candDurSec = item.optInt("duration", 0).coerceAtLeast(0)
                    val eval = evaluateCandidateWithSplitFallback(
                        plan = plan,
                        trackDurationSec = trackDurationSec,
                        candidateArtist = candArtist,
                        candidateTitle = candTitle,
                        candidateDurationSec = candDurSec,
                        requireStrictNoDurationThresholds = false
                    ) ?: continue
                    preMatches.add(KuGouPreMatch(hash, candTitle, candArtist, candDurSec, eval))
                }
            }

            if (!diagCap && preMatches.isEmpty()) {
                for (fallbackQuery in extractFallbackTitleQueries(plan).take(2)) {
                    val searchUrl = "https://mobileservice.kugou.com/api/v3/search/song?format=json&keyword=${urlEncode(fallbackQuery)}&page=1&pagesize=10&showtype=1"
                    val res = BridgeHttpClient.getTextDetailed(
                        url = searchUrl,
                        useCatalogClient = true,
                        headers = headers,
                        maxRetries = 0,
                        customCallTimeoutMs = 4500L,
                        ignoreCooldown = ignoreCooldown
                    )
                    probeTrace?.recordResult(res.httpCode, res.errorLabel)
                    val infoArr = res.body?.let { parseCompatJsonObject(it)?.optJSONObject("data")?.optJSONArray("info") }
                    if (infoArr != null) {
                        for (i in 0 until infoArr.length().coerceAtMost(10)) {
                            val item = infoArr.optJSONObject(i) ?: continue
                            val hash = item.optString("hash").trim()
                            if (hash.isBlank() || !seenHashes.add(hash)) continue
                            val candTitle = item.optString("songname").trim()
                            val candArtist = item.optString("singername").trim()
                            val candDurSec = item.optInt("duration", 0).coerceAtLeast(0)
                            val eval = evaluateCandidateWithSplitFallback(
                                plan = plan,
                                trackDurationSec = trackDurationSec,
                                candidateArtist = candArtist,
                                candidateTitle = candTitle,
                                candidateDurationSec = candDurSec,
                                requireStrictNoDurationThresholds = false,
                                maxDurationDiffSec = 20
                            ) ?: continue
                            preMatches.add(KuGouPreMatch(hash, candTitle, candArtist, candDurSec, eval))
                        }
                    }
                    if (preMatches.isNotEmpty()) break
                }
            }

            // Only query KuGou lyrics endpoint for top 2 filtered candidates (or top 1 in diagnostic mode)
            for (match in preMatches.sortedByDescending { it.eval.score }.take(if (diagCap) 1 else 2)) {
                val keyword = "${match.artist} - ${match.title}".trim(' ', '-')
                val durMs = (match.durationSec.takeIf { it > 0 } ?: trackDurationSec) * 1000L
                val lrcSearchUrl = "https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=${urlEncode(keyword)}&duration=$durMs&hash=${urlEncode(match.hash)}"
                val lrcSearchRes = BridgeHttpClient.getTextDetailed(
                    url = lrcSearchUrl,
                    useCatalogClient = true,
                    headers = headers,
                    maxRetries = 0,
                    customCallTimeoutMs = if (diagCap) 3000L else 4000L,
                    ignoreCooldown = ignoreCooldown
                )
                probeTrace?.recordResult(lrcSearchRes.httpCode, lrcSearchRes.errorLabel)
                if (lrcSearchRes.isCooldown) {
                    statuses["KuGou"] = lrcSearchRes.errorLabel ?: "Cooldown"
                    break
                }
                val searchBody = lrcSearchRes.body ?: continue
                val candsArr = parseCompatJsonObject(searchBody)?.optJSONArray("candidates") ?: continue
                val firstLrc = candsArr.optJSONObject(0) ?: continue
                val lrcId = firstLrc.optString("id").trim()
                val accesskey = firstLrc.optString("accesskey").trim()
                if (lrcId.isBlank() || accesskey.isBlank()) continue

                val dlUrl = "https://lyrics.kugou.com/download?ver=1&client=pc&id=${urlEncode(lrcId)}&accesskey=${urlEncode(accesskey)}&fmt=lrc&charset=utf8"
                val dlRes = BridgeHttpClient.getTextDetailed(
                    url = dlUrl,
                    useCatalogClient = true,
                    headers = headers,
                    maxRetries = 0,
                    customCallTimeoutMs = if (diagCap) 3000L else 4000L,
                    ignoreCooldown = ignoreCooldown
                )
                probeTrace?.recordResult(dlRes.httpCode, dlRes.errorLabel)
                val dlBody = dlRes.body ?: continue
                val base64Content = parseCompatJsonObject(dlBody)?.optString("content").orEmpty()
                val decodedLrc = decodeKuGouBase64Lrc(base64Content) ?: continue
                val parsedLines = stripCreditMetaLinesIfBodyExists(parseLrcLines(decodedLrc))
                if (parsedLines.size >= MIN_SYNCED_LINES) {
                    collected.add(
                        LyricsCandidate(
                            id = "kugou_${match.hash}_s",
                            source = "kugou",
                            artist = match.artist.ifBlank { match.eval.bestHypothesis.artist },
                            title = match.title.ifBlank { match.eval.bestHypothesis.title },
                            durationSec = match.durationSec,
                            synced = true,
                            syncedLyrics = decodedLrc,
                            plainLyrics = parsedLines.joinToString("\n") { it.text },
                            lines = parsedLines,
                            score = match.eval.score + 6f,
                            titleSimilarity = match.eval.titleSim,
                            artistSimilarity = match.eval.artistSim
                        )
                    )
                }
            }
        } catch (t: Throwable) {
            lastNote = t.javaClass.simpleName
            probeTrace?.networkErrorLabel = lastNote
        }

        val syncedCount = collected.count { it.synced }
        statuses["KuGou"] = when {
            syncedCount > 0 -> "200 ($syncedCount sync)"
            collected.isNotEmpty() -> "200 (${collected.size} plain)"
            else -> lastNote
        }
        return collected
    }

    // ---- Phase 1 Extra Synced Providers: LyricsPlus, BetterLyrics, Unison, Megalobiz ----

    private fun fetchLyricsPlusCandidates(
        plan: LyricsQueryPlan,
        trackDurationSec: Int,
        statuses: MutableMap<String, String>,
        ignoreCooldown: Boolean = false,
        probeTrace: DiagnosticProbeTrace? = null
    ): List<LyricsCandidate> {
        if (!ignoreCooldown) {
            checkProviderCooldownStatus(NetworkCategory.LYRICSPLUS)?.let {
                statuses["LyricsPlus"] = it
                return emptyList()
            }
        }
        val headers = mapOf(
            "User-Agent" to BridgeHttpClient.DESKTOP_CHROME_USER_AGENT,
            "Accept" to "application/json, text/plain, */*"
        )
        val collected = mutableListOf<LyricsCandidate>()
        var lastNote = "200 (0 совп.)"
        val diagCap = probeTrace != null

        fun queryMirrorSet(params: String, hyp: LyricsHypothesis, relaxedDuration: Boolean): Boolean {
            for ((mirrorIdx, mirror) in LYRICSPLUS_MIRRORS.withIndex()) {
                val res = BridgeHttpClient.getTextDetailed(
                    url = "$mirror/v2/lyrics/get?$params",
                    useCatalogClient = true,
                    headers = headers,
                    maxRetries = 0,
                    customCallTimeoutMs = if (diagCap) 3000L else 4500L,
                    ignoreCooldown = ignoreCooldown || mirrorIdx > 0
                )
                probeTrace?.recordResult(res.httpCode, res.errorLabel)
                if (res.httpCode == 403 || res.httpCode == 429) {
                    lastNote = res.errorLabel ?: "HTTP ${res.httpCode}"
                    continue
                }
                if (res.isCooldown || res.errorLabel != null) {
                    lastNote = res.errorLabel ?: lastNote
                    continue
                }
                val body = res.body ?: continue
                val parsed = parseLyricsPlusJson(body) ?: continue
                val candArtist = parsed.artist.ifBlank { hyp.artist }
                val candTitle = parsed.title.ifBlank { hyp.title }
                val candDur = parsed.durationSec
                val eval = evaluateCandidateWithSplitFallback(
                    plan = plan,
                    trackDurationSec = trackDurationSec,
                    candidateArtist = candArtist,
                    candidateTitle = candTitle,
                    candidateDurationSec = candDur,
                    requireStrictNoDurationThresholds = false,
                    maxDurationDiffSec = if (relaxedDuration) 20 else 15
                ) ?: continue

                val cleanLines = stripCreditMetaLinesIfBodyExists(parsed.lines)
                if (cleanLines.size >= MIN_SYNCED_LINES) {
                    val hasWordSync = parsed.isWordSynced || cleanLines.any { it.words.isNotEmpty() }
                    collected.add(
                        LyricsCandidate(
                            id = "lyricsplus_${mirror.hashCode()}_${hyp.label}_s",
                            source = "lyricsplus",
                            artist = candArtist,
                            title = candTitle,
                            durationSec = candDur,
                            synced = true,
                            syncedLyrics = formatLinesAsLrc(cleanLines),
                            plainLyrics = cleanLines.joinToString("\n") { it.text },
                            lines = cleanLines,
                            score = eval.score + (if (hasWordSync) 20f else 11f),
                            titleSimilarity = eval.titleSim,
                            artistSimilarity = eval.artistSim
                        )
                    )
                    return true
                } else if (parsed.plainText.length >= 24) {
                    collected.add(
                        LyricsCandidate(
                            id = "lyricsplus_${mirror.hashCode()}_${hyp.label}_p",
                            source = "lyricsplus",
                            artist = candArtist,
                            title = candTitle,
                            durationSec = candDur,
                            synced = false,
                            syncedLyrics = "",
                            plainLyrics = parsed.plainText,
                            lines = emptyList(),
                            score = eval.score - 2f,
                            titleSimilarity = eval.titleSim,
                            artistSimilarity = eval.artistSim
                        )
                    )
                    return true
                }
            }
            return false
        }

        try {
            val hypsToTry = plan.hypotheses.take(if (diagCap) 1 else 3)
            for (hyp in hypsToTry) {
                if (hyp.title.isBlank()) continue
                val strictParams = buildString {
                    append("title=").append(urlEncode(hyp.title))
                    if (hyp.artist.isNotBlank()) {
                        append("&artist=").append(urlEncode(hyp.artist))
                    }
                    if (plan.rawAlbum.isNotBlank()) {
                        append("&album=").append(urlEncode(plan.rawAlbum))
                    }
                    if (trackDurationSec > 0) {
                        append("&duration=").append(trackDurationSec)
                    }
                    append("&source=apple,lyricsplus,musixmatch,spotify,musixmatch-word")
                }
                if (queryMirrorSet(strictParams, hyp, relaxedDuration = false)) {
                    if (collected.any { it.synced }) break
                }
            }

            // Fallback without album & duration when SoundCloud tags or duration prevented an exact hit
            if (!diagCap && collected.isEmpty()) {
                val primaryHyp = hypsToTry.firstOrNull { it.title.isNotBlank() && it.artist.isNotBlank() }
                if (primaryHyp != null && (plan.rawAlbum.isNotBlank() || trackDurationSec > 0)) {
                    val looseParams = "title=${urlEncode(primaryHyp.title)}&artist=${urlEncode(primaryHyp.artist)}&source=apple,lyricsplus,musixmatch,spotify,musixmatch-word"
                    queryMirrorSet(looseParams, primaryHyp, relaxedDuration = true)
                }
            }
        } catch (t: Throwable) {
            lastNote = t.javaClass.simpleName
            probeTrace?.networkErrorLabel = lastNote
        }

        val syncedCount = collected.count { it.synced }
        statuses["LyricsPlus"] = when {
            syncedCount > 0 -> "200 ($syncedCount sync)"
            collected.isNotEmpty() -> "200 (${collected.size} plain)"
            else -> lastNote
        }
        return collected
    }

    private fun fetchBetterLyricsCandidates(
        plan: LyricsQueryPlan,
        trackDurationSec: Int,
        statuses: MutableMap<String, String>,
        ignoreCooldown: Boolean = false,
        probeTrace: DiagnosticProbeTrace? = null
    ): List<LyricsCandidate> {
        if (!ignoreCooldown) {
            checkProviderCooldownStatus(NetworkCategory.BETTERLYRICS)?.let {
                statuses["BetterLyrics"] = it
                return emptyList()
            }
        }
        val headers = mapOf(
            "User-Agent" to BridgeHttpClient.DESKTOP_CHROME_USER_AGENT,
            "Accept" to "application/json, application/ttml+xml, application/xml, text/xml, */*"
        )
        val collected = mutableListOf<LyricsCandidate>()
        var lastNote = "200 (0 совп.)"
        val diagCap = probeTrace != null

        try {
            for (hyp in plan.hypotheses.take(if (diagCap) 1 else 3)) {
                if (hyp.artist.isBlank() || hyp.title.isBlank()) continue
                val eval = evaluateCandidateMetadata(
                    plan = plan,
                    trackDurationSec = trackDurationSec,
                    candidateArtist = hyp.artist,
                    candidateTitle = hyp.title,
                    candidateDurationSec = 0,
                    requireStrictNoDurationThresholds = false
                ) ?: continue

                val querySuffix = "s=${urlEncode(hyp.title)}&a=${urlEncode(hyp.artist)}"
                for ((mirrorIdx, mirror) in BETTERLYRICS_MIRRORS.withIndex()) {
                    val res = BridgeHttpClient.getTextDetailed(
                        url = "$mirror/getLyrics?$querySuffix",
                        useCatalogClient = true,
                        headers = headers,
                        maxRetries = 0,
                        customCallTimeoutMs = if (diagCap) 3000L else 4500L,
                        ignoreCooldown = ignoreCooldown || mirrorIdx > 0
                    )
                    probeTrace?.recordResult(res.httpCode, res.errorLabel)
                    if (res.httpCode == 403 || res.httpCode == 429) {
                        lastNote = res.errorLabel ?: "HTTP ${res.httpCode}"
                        continue
                    }
                    if (res.isCooldown || res.errorLabel != null) {
                        lastNote = res.errorLabel ?: lastNote
                        continue
                    }
                    val rawBody = res.body ?: continue
                    val parsedLines = stripCreditMetaLinesIfBodyExists(parseUnisonTtml(rawBody))
                    if (parsedLines.size >= MIN_SYNCED_LINES) {
                        val hasWordSync = parsedLines.any { it.words.isNotEmpty() }
                        collected.add(
                            LyricsCandidate(
                                id = "betterlyrics_${mirror.hashCode()}_${hyp.label}_s",
                                source = "betterlyrics",
                                artist = hyp.artist,
                                title = hyp.title,
                                durationSec = 0,
                                synced = true,
                                syncedLyrics = formatLinesAsLrc(parsedLines),
                                plainLyrics = parsedLines.joinToString("\n") { it.text },
                                lines = parsedLines,
                                score = eval.score + (if (hasWordSync) 18f else 10f),
                                titleSimilarity = eval.titleSim,
                                artistSimilarity = eval.artistSim
                            )
                        )
                        break
                    }
                    val plain = extractPlainLyricsFallback(rawBody)
                    if (plain.length >= 24) {
                        collected.add(
                            LyricsCandidate(
                                id = "betterlyrics_${mirror.hashCode()}_${hyp.label}_p",
                                source = "betterlyrics",
                                artist = hyp.artist,
                                title = hyp.title,
                                durationSec = 0,
                                synced = false,
                                syncedLyrics = "",
                                plainLyrics = plain,
                                lines = emptyList(),
                                score = eval.score - 2f,
                                titleSimilarity = eval.titleSim,
                                artistSimilarity = eval.artistSim
                            )
                        )
                        break
                    }
                }
                if (collected.any { it.synced }) break
            }
        } catch (t: Throwable) {
            lastNote = t.javaClass.simpleName
            probeTrace?.networkErrorLabel = lastNote
        }

        val syncedCount = collected.count { it.synced }
        statuses["BetterLyrics"] = when {
            syncedCount > 0 -> "200 ($syncedCount sync)"
            collected.isNotEmpty() -> "200 (${collected.size} plain)"
            else -> lastNote
        }
        return collected
    }

    private fun fetchMegalobizCandidates(
        plan: LyricsQueryPlan,
        trackDurationSec: Int,
        statuses: MutableMap<String, String>,
        ignoreCooldown: Boolean = false,
        probeTrace: DiagnosticProbeTrace? = null
    ): List<LyricsCandidate> {
        if (!ignoreCooldown) {
            checkProviderCooldownStatus(NetworkCategory.MEGALOBIZ)?.let {
                statuses["Megalobiz"] = it
                return emptyList()
            }
        }
        val headers = mapOf(
            "User-Agent" to MEGALOBIZ_USER_AGENT,
            "Accept" to "application/json"
        )
        val collected = mutableListOf<LyricsCandidate>()
        var lastNote = "200 (0 совп.)"
        val diagCap = probeTrace != null

        class MegaPreMatch(
            val item: MegalobizSearchItem,
            val eval: MatchEvaluation,
            val rankScore: Float,
            val fromFallbackPass: Boolean
        )

        val preMatches = mutableListOf<MegaPreMatch>()
        val seenIds = hashSetOf<String>()
        val searchTimeoutMs = if (diagCap) 2200L else 4500L

        fun runMegalobizSearch(searchUrl: String, maxDurationDiff: Int, isFallbackPass: Boolean): Boolean {
            val res = BridgeHttpClient.getTextDetailed(
                url = searchUrl,
                useCatalogClient = true,
                headers = headers,
                maxRetries = 0,
                customCallTimeoutMs = searchTimeoutMs,
                ignoreCooldown = ignoreCooldown
            )
            probeTrace?.recordResult(res.httpCode, res.errorLabel)
            if (res.isCooldown || res.httpCode == 403 || res.httpCode == 429) {
                statuses["Megalobiz"] = res.errorLabel ?: "HTTP ${res.httpCode}"
                return false
            }
            if (res.errorLabel != null) {
                lastNote = res.errorLabel
                return true
            }
            val body = res.body ?: return true
            for (item in parseMegalobizSearchJson(body)) {
                val dedupKey = item.id.ifBlank { item.lrcUrl }
                if (!seenIds.add(dedupKey)) continue
                val effectiveMaxDiff = if (isPlaceholderArtist(item.artist)) maxOf(maxDurationDiff, 25) else maxDurationDiff
                if (trackDurationSec > 0 && item.durationSec == 0 && item.durationDiff != null && abs(item.durationDiff) > effectiveMaxDiff) {
                    continue
                }
                val eval = evaluateCandidateWithSplitFallback(
                    plan = plan,
                    trackDurationSec = trackDurationSec,
                    candidateArtist = item.artist,
                    candidateTitle = item.title,
                    candidateDurationSec = item.durationSec,
                    requireStrictNoDurationThresholds = false,
                    maxDurationDiffSec = effectiveMaxDiff
                ) ?: continue
                val syncBonus = if (item.sync) 30f else -25f
                val apiScoreBonus = item.apiScore.toFloat().coerceIn(0f, 100f) * 0.25f
                preMatches.add(MegaPreMatch(item, eval, eval.score + syncBonus + apiScoreBonus, isFallbackPass))
            }
            return true
        }

        try {
            // 1. Exact search: ?title={title}&artist={artist}&limit=10 (+ &duration={durationSec} if known)
            for (hyp in plan.hypotheses.take(if (diagCap) 1 else 3)) {
                if (hyp.title.isBlank()) continue
                val searchUrl = buildString {
                    append("https://api.megalobiz.com/api/public/v1/search?title=")
                    append(urlEncode(hyp.title))
                    append("&artist=")
                    append(urlEncode(hyp.artist))
                    append("&limit=10")
                    if (trackDurationSec > 0) {
                        append("&duration=").append(trackDurationSec)
                    }
                }
                if (!runMegalobizSearch(searchUrl, maxDurationDiff = 15, isFallbackPass = false)) {
                    return emptyList()
                }
                if (preMatches.any { it.item.sync } || (diagCap && preMatches.isNotEmpty())) break
            }

            // 2. Fallback free-text search: ?q={artist} {title}&limit=10 (NO artist=, NO duration=)
            // Covers Megalobiz entries with artist="Unknown artist", title="Artist - Title", or drifted duration
            if (preMatches.isEmpty()) {
                val freeQueries = buildList {
                    for (hyp in plan.hypotheses.take(if (diagCap) 1 else 2)) {
                        val combined = "${hyp.artist} ${hyp.title}".trim()
                        if (combined.isNotBlank()) add(combined)
                    }
                    if (!diagCap) {
                        extractFallbackTitleQueries(plan).take(1).forEach { add(it) }
                    }
                }.distinct()
                for (q in freeQueries) {
                    val freeUrl = "https://api.megalobiz.com/api/public/v1/search?q=${urlEncode(q)}&limit=10"
                    if (!runMegalobizSearch(freeUrl, maxDurationDiff = 25, isFallbackPass = true)) {
                        return emptyList()
                    }
                    if (preMatches.isNotEmpty()) break
                }
            }

            for (match in preMatches.sortedByDescending { it.rankScore }.take(if (diagCap) 1 else 2)) {
                val item = match.item
                val lrcUrl = when {
                    item.lrcUrl.startsWith("http://", ignoreCase = true) ||
                        item.lrcUrl.startsWith("https://", ignoreCase = true) -> item.lrcUrl
                    item.lrcUrl.startsWith("/") -> "https://api.megalobiz.com${item.lrcUrl}"
                    item.lrcUrl.isNotBlank() -> "https://api.megalobiz.com/${item.lrcUrl}"
                    item.id.isNotBlank() -> "https://api.megalobiz.com/api/public/v1/lrc/${urlEncode(item.id)}"
                    else -> continue
                }
                val lrcRes = BridgeHttpClient.getTextDetailed(
                    url = lrcUrl,
                    useCatalogClient = true,
                    headers = headers,
                    maxRetries = 0,
                    customCallTimeoutMs = searchTimeoutMs,
                    ignoreCooldown = ignoreCooldown
                )
                probeTrace?.recordResult(lrcRes.httpCode, lrcRes.errorLabel)
                if (lrcRes.isCooldown || lrcRes.httpCode == 403 || lrcRes.httpCode == 429) {
                    statuses["Megalobiz"] = lrcRes.errorLabel ?: "HTTP ${lrcRes.httpCode}"
                    break
                }
                if (lrcRes.errorLabel != null) {
                    lastNote = lrcRes.errorLabel
                    continue
                }
                val lrcBody = lrcRes.body ?: continue
                val payload = parseMegalobizLrcJson(lrcBody) ?: continue

                val resolvedArtist = item.artist.takeUnless { isPlaceholderArtist(it) }
                    ?: payload.artist.takeUnless { isPlaceholderArtist(it) }
                    ?: match.eval.bestHypothesis.artist
                val resolvedTitle = item.title.ifBlank { payload.title }.ifBlank { match.eval.bestHypothesis.title }
                val resolvedDuration = item.durationSec.takeIf { it > 0 } ?: payload.durationSec
                val maxDurCheck = if (match.fromFallbackPass || isPlaceholderArtist(item.artist)) 25 else 15
                val finalEval = if (item.durationSec == 0 && resolvedDuration > 0) {
                    evaluateCandidateWithSplitFallback(
                        plan = plan,
                        trackDurationSec = trackDurationSec,
                        candidateArtist = if (isPlaceholderArtist(item.artist)) resolvedArtist else item.artist,
                        candidateTitle = resolvedTitle,
                        candidateDurationSec = resolvedDuration,
                        requireStrictNoDurationThresholds = false,
                        maxDurationDiffSec = maxDurCheck
                    ) ?: continue
                } else {
                    match.eval
                }

                val candId = item.id.ifBlank { lrcUrl.hashCode().toString() }
                if (payload.lines.size >= MIN_SYNCED_LINES) {
                    collected.add(
                        LyricsCandidate(
                            id = "megalobiz_${candId}_s",
                            source = "megalobiz",
                            artist = resolvedArtist,
                            title = resolvedTitle,
                            durationSec = resolvedDuration,
                            synced = true,
                            syncedLyrics = payload.cleanLrc.ifBlank { formatLinesAsLrc(payload.lines) },
                            plainLyrics = payload.lines.joinToString("\n") { it.text },
                            lines = payload.lines,
                            score = finalEval.score + 7f + (item.apiScore.toFloat().coerceIn(0f, 100f) * 0.05f),
                            titleSimilarity = finalEval.titleSim,
                            artistSimilarity = finalEval.artistSim
                        )
                    )
                    break
                } else if (payload.plainLyrics.length >= 24) {
                    collected.add(
                        LyricsCandidate(
                            id = "megalobiz_${candId}_p",
                            source = "megalobiz",
                            artist = resolvedArtist,
                            title = resolvedTitle,
                            durationSec = resolvedDuration,
                            synced = false,
                            syncedLyrics = "",
                            plainLyrics = payload.plainLyrics,
                            lines = emptyList(),
                            score = finalEval.score - 2f,
                            titleSimilarity = finalEval.titleSim,
                            artistSimilarity = finalEval.artistSim
                        )
                    )
                }
            }
        } catch (t: Throwable) {
            lastNote = t.javaClass.simpleName
            probeTrace?.networkErrorLabel = lastNote
        }

        val syncedCount = collected.count { it.synced }
        statuses["Megalobiz"] = when {
            syncedCount > 0 -> "200 ($syncedCount sync)"
            collected.isNotEmpty() -> "200 (${collected.size} plain)"
            else -> lastNote
        }
        return collected
    }

    private fun fetchUnisonCandidates(
        plan: LyricsQueryPlan,
        trackDurationSec: Int,
        statuses: MutableMap<String, String>,
        ignoreCooldown: Boolean = false,
        probeTrace: DiagnosticProbeTrace? = null
    ): List<LyricsCandidate> {
        if (!ignoreCooldown) {
            checkProviderCooldownStatus(NetworkCategory.UNISON)?.let {
                statuses["Unison"] = it
                return emptyList()
            }
        }
        val headers = mapOf(
            "User-Agent" to BridgeHttpClient.DESKTOP_CHROME_USER_AGENT,
            "Accept" to "application/json, application/ttml+xml, application/xml, text/xml, */*"
        )
        val collected = mutableListOf<LyricsCandidate>()
        var lastNote = "200 (0 совп.)"
        val diagCap = probeTrace != null

        try {
            for (hyp in plan.hypotheses.take(if (diagCap) 1 else 3)) {
                if (hyp.artist.isBlank() || hyp.title.isBlank()) continue
                val eval = evaluateCandidateMetadata(
                    plan = plan,
                    trackDurationSec = trackDurationSec,
                    candidateArtist = hyp.artist,
                    candidateTitle = hyp.title,
                    candidateDurationSec = 0,
                    requireStrictNoDurationThresholds = false
                ) ?: continue

                val querySuffix = "song=${urlEncode(hyp.title)}&artist=${urlEncode(hyp.artist)}"
                for ((mirrorIdx, mirror) in UNISON_MIRRORS.withIndex()) {
                    val lyricsRes = BridgeHttpClient.getTextDetailed(
                        url = "$mirror/lyrics?$querySuffix",
                        useCatalogClient = true,
                        headers = headers,
                        maxRetries = 0,
                        customCallTimeoutMs = if (diagCap) 3000L else 4500L,
                        ignoreCooldown = ignoreCooldown || mirrorIdx > 0
                    )
                    probeTrace?.recordResult(lyricsRes.httpCode, lyricsRes.errorLabel)
                    if (lyricsRes.httpCode == 403 || lyricsRes.httpCode == 429) {
                        lastNote = lyricsRes.errorLabel ?: "HTTP ${lyricsRes.httpCode}"
                        continue
                    }
                    if (lyricsRes.isCooldown || lyricsRes.errorLabel != null) {
                        lastNote = lyricsRes.errorLabel ?: lastNote
                        continue
                    }
                    val rawBody = lyricsRes.body ?: continue
                    val parsedLines = stripCreditMetaLinesIfBodyExists(parseUnisonTtml(rawBody))
                    if (parsedLines.size >= MIN_SYNCED_LINES) {
                        val hasWordSync = parsedLines.any { it.words.isNotEmpty() }
                        collected.add(
                            LyricsCandidate(
                                id = "unison_${mirror.hashCode()}_${hyp.label}_s",
                                source = "unison",
                                artist = hyp.artist,
                                title = hyp.title,
                                durationSec = 0,
                                synced = true,
                                syncedLyrics = formatLinesAsLrc(parsedLines),
                                plainLyrics = parsedLines.joinToString("\n") { it.text },
                                lines = parsedLines,
                                score = eval.score + (if (hasWordSync) 18f else 10f),
                                titleSimilarity = eval.titleSim,
                                artistSimilarity = eval.artistSim
                            )
                        )
                        break
                    }
                    val plain = extractPlainLyricsFallback(rawBody)
                    if (plain.length >= 24) {
                        collected.add(
                            LyricsCandidate(
                                id = "unison_${mirror.hashCode()}_${hyp.label}_p",
                                source = "unison",
                                artist = hyp.artist,
                                title = hyp.title,
                                durationSec = 0,
                                synced = false,
                                syncedLyrics = "",
                                plainLyrics = plain,
                                lines = emptyList(),
                                score = eval.score - 2f,
                                titleSimilarity = eval.titleSim,
                                artistSimilarity = eval.artistSim
                            )
                        )
                        break
                    }
                }
                if (collected.any { it.synced }) break
            }
        } catch (t: Throwable) {
            lastNote = t.javaClass.simpleName
            probeTrace?.networkErrorLabel = lastNote
        }

        val syncedCount = collected.count { it.synced }
        statuses["Unison"] = when {
            syncedCount > 0 -> "200 ($syncedCount sync)"
            collected.isNotEmpty() -> "200 (${collected.size} plain)"
            else -> lastNote
        }
        return collected
    }

    /**
     * Hypothesis 3: Canonicalize (artist, title) via iTunes / Deezer with strict ±15s duration verification
     * ONLY when local hypotheses failed to produce any valid synced LRC.
     */
    private fun resolveCanonicalMetadataHypothesis(
        plan: LyricsQueryPlan,
        trackDurationSec: Int,
        statuses: MutableMap<String, String>
    ): LyricsHypothesis? {
        val seedHyp = plan.hypotheses.firstOrNull() ?: return null
        val query = "${seedHyp.artist} ${seedHyp.title}".trim().ifBlank { plan.cleanTitle }
        if (query.isBlank()) return null

        // Try Deezer first (clean artist + title + durationSec)
        if (HostCooldownGuard.checkCooldown(NetworkCategory.DEEZER.cooldownBucket) == null) {
            val dzRes = BridgeHttpClient.getTextDetailed(
                url = "https://api.deezer.com/search?q=${urlEncode(query)}&limit=5",
                useCatalogClient = true,
                maxRetries = 0,
                customCallTimeoutMs = 4500L
            )
            val dzData = dzRes.body?.let { runCatching { JSONObject(it).optJSONArray("data") }.getOrNull() }
            if (dzData != null) {
                for (i in 0 until dzData.length()) {
                    val item = dzData.optJSONObject(i) ?: continue
                    val title = stripMetadataJunk(item.optString("title"))
                    val artist = stripMetadataJunk(item.optJSONObject("artist")?.optString("name").orEmpty())
                    val dur = item.optInt("duration", 0)
                    val eval = evaluateCandidateMetadata(
                        plan = plan,
                        trackDurationSec = trackDurationSec,
                        candidateArtist = artist,
                        candidateTitle = title,
                        candidateDurationSec = dur,
                        requireStrictNoDurationThresholds = false
                    )
                    if (eval != null) {
                        val isNew = plan.hypotheses.none {
                            normalizeForMatch(it.artist) == normalizeForMatch(artist) &&
                                normalizeForMatch(it.title) == normalizeForMatch(title)
                        }
                        if (isNew) {
                            statuses["Канон"] = "Deezer ($artist — $title)"
                            return LyricsHypothesis(artist, title, isSplitHypothesis = false, label = "H3(Deezer)")
                        }
                    }
                }
            }
        }

        // Try iTunes Search fallback
        if (HostCooldownGuard.checkCooldown(NetworkCategory.ITUNES.cooldownBucket) == null) {
            val itRes = BridgeHttpClient.getTextDetailed(
                url = "https://itunes.apple.com/search?term=${urlEncode(query)}&media=music&entity=song&limit=5",
                useCatalogClient = true,
                maxRetries = 0,
                customCallTimeoutMs = 4500L
            )
            val itArr = itRes.body?.let { runCatching { JSONObject(it).optJSONArray("results") }.getOrNull() }
            if (itArr != null) {
                for (i in 0 until itArr.length()) {
                    val item = itArr.optJSONObject(i) ?: continue
                    val title = stripMetadataJunk(item.optString("trackName"))
                    val artist = stripMetadataJunk(item.optString("artistName"))
                    val dur = (item.optLong("trackTimeMillis", 0L) / 1000L).toInt()
                    val eval = evaluateCandidateMetadata(
                        plan = plan,
                        trackDurationSec = trackDurationSec,
                        candidateArtist = artist,
                        candidateTitle = title,
                        candidateDurationSec = dur,
                        requireStrictNoDurationThresholds = false
                    )
                    if (eval != null) {
                        val isNew = plan.hypotheses.none {
                            normalizeForMatch(it.artist) == normalizeForMatch(artist) &&
                                normalizeForMatch(it.title) == normalizeForMatch(title)
                        }
                        if (isNew) {
                            statuses["Канон"] = "iTunes ($artist — $title)"
                            return LyricsHypothesis(artist, title, isSplitHypothesis = false, label = "H3(iTunes)")
                        }
                    }
                }
            }
        }
        return null
    }

    private fun fetchGeniusCandidates(
        plan: LyricsQueryPlan,
        trackDurationSec: Int,
        statuses: MutableMap<String, String>,
        ignoreCooldown: Boolean = false,
        probeTrace: DiagnosticProbeTrace? = null
    ): List<LyricsCandidate> {
        if (!ignoreCooldown) {
            checkProviderCooldownStatus(NetworkCategory.GENIUS)?.let {
                statuses["Genius"] = it
                return emptyList()
            }
        }
        val headers = mapOf("User-Agent" to BridgeHttpClient.BROWSER_USER_AGENT)
        val collected = mutableListOf<LyricsCandidate>()
        var lastNote = "200 (0 совп.)"
        val diagCap = probeTrace != null

        try {
            val queriesToRun = buildList<String> {
                for (hyp in plan.hypotheses.take(if (diagCap) 1 else 5)) {
                    val q = "${hyp.artist} ${hyp.title}".trim()
                    if (q.isNotBlank() && none { it.equals(q, ignoreCase = true) }) {
                        add(q)
                    }
                }
            }

            fun searchGeniusQuery(query: String): Boolean {
                val res = BridgeHttpClient.getTextDetailed(
                    url = "https://genius.com/api/search/multi?q=${urlEncode(query)}",
                    useCatalogClient = true,
                    headers = headers,
                    maxRetries = 0,
                    customCallTimeoutMs = if (diagCap) 3500L else 5500L,
                    ignoreCooldown = ignoreCooldown
                )
                probeTrace?.recordResult(res.httpCode, res.errorLabel)
                if (res.isCooldown || res.httpCode == 403 || res.httpCode == 429) {
                    statuses["Genius"] = res.errorLabel ?: "HTTP ${res.httpCode}"
                    return true // stop immediately
                }
                if (res.errorLabel != null) {
                    lastNote = res.errorLabel
                    return false
                }
                val body = res.body ?: return false
                val sections = parseCompatJsonObject(body)?.optJSONObject("response")?.optJSONArray("sections") ?: return false
                for (s in 0 until sections.length()) {
                    val sec = sections.optJSONObject(s) ?: continue
                    val type = sec.optString("type")
                    if (type != "song" && type != "top_hit") continue
                    val hits = sec.optJSONArray("hits") ?: continue
                    for (h in 0 until hits.length().coerceAtMost(7)) {
                        val hitResult = hits.optJSONObject(h)?.optJSONObject("result") ?: continue
                        val hitTitle = hitResult.optString("title").trim()
                        val hitArtist = hitResult.optString("artist_names").trim()
                            .ifBlank { hitResult.optJSONObject("primary_artist")?.optString("name").orEmpty().trim() }
                        val eval = evaluateCandidateWithSplitFallback(
                            plan = plan,
                            trackDurationSec = trackDurationSec,
                            candidateArtist = hitArtist,
                            candidateTitle = hitTitle,
                            candidateDurationSec = 0,
                            requireStrictNoDurationThresholds = true // No duration: strict 0.82 / 0.72!
                        ) ?: continue

                        val pageUrl = hitResult.optString("url").takeIf { it.startsWith("http") }
                            ?: hitResult.optString("path").takeIf { it.startsWith("/") }?.let { "https://genius.com$it" }
                            ?: continue

                        val pageRes = BridgeHttpClient.getTextDetailed(
                            url = pageUrl,
                            useCatalogClient = true,
                            headers = headers,
                            maxRetries = 0,
                            customCallTimeoutMs = if (diagCap) 3500L else 5500L,
                            ignoreCooldown = ignoreCooldown
                        )
                        probeTrace?.recordResult(pageRes.httpCode, pageRes.errorLabel)
                        if (pageRes.isCooldown || pageRes.httpCode == 403 || pageRes.httpCode == 429) {
                            statuses["Genius"] = pageRes.errorLabel ?: "HTTP ${pageRes.httpCode}"
                            return true
                        }
                        val html = pageRes.body ?: continue
                        val plain = extractGeniusHtmlLyrics(
                            html = html,
                            expectedTitle = hitTitle.ifBlank { eval.bestHypothesis.title }
                        )
                        if (plain.isNotBlank()) {
                            collected.add(
                                LyricsCandidate(
                                    id = "genius_${hitResult.optLong("id", h.toLong())}_p",
                                    source = "genius",
                                    artist = hitArtist.ifBlank { eval.bestHypothesis.artist },
                                    title = hitTitle.ifBlank { eval.bestHypothesis.title },
                                    durationSec = 0,
                                    synced = false,
                                    syncedLyrics = "",
                                    plainLyrics = plain,
                                    lines = emptyList(),
                                    score = eval.score,
                                    titleSimilarity = eval.titleSim,
                                    artistSimilarity = eval.artistSim
                                )
                            )
                            statuses["Genius"] = "200 (1 plain)"
                            return true
                        }
                    }
                }
                return false
            }

            var shouldStop = false
            for (q in queriesToRun) {
                shouldStop = searchGeniusQuery(q)
                if (shouldStop || collected.isNotEmpty()) break
            }

            // Pure-title Genius fallback if artist-prefixed queries returned 0 matches
            if (!diagCap && !shouldStop && collected.isEmpty()) {
                for (fallbackTitle in extractFallbackTitleQueries(plan).take(2)) {
                    if (queriesToRun.none { it.equals(fallbackTitle, ignoreCase = true) }) {
                        if (searchGeniusQuery(fallbackTitle) || collected.isNotEmpty()) break
                    }
                }
            }
        } catch (t: Throwable) {
            lastNote = t.javaClass.simpleName
            probeTrace?.networkErrorLabel = lastNote
        }
        if (collected.isNotEmpty()) {
            statuses["Genius"] = "200 (${collected.size} plain)"
        } else if (!statuses.containsKey("Genius")) {
            statuses["Genius"] = lastNote
        }
        return collected
    }

    internal fun buildAzLyricsArtistSlug(artist: String): String {
        if (artist.isBlank()) return ""
        val folded = Normalizer.normalize(artist, Normalizer.Form.NFD)
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .lowercase(Locale.US)
            .trim()
            .replace(Regex("""^the\s+"""), "")
        return folded.replace(Regex("""[^a-z0-9]"""), "")
    }

    internal fun buildAzLyricsTitleSlug(title: String): String {
        if (title.isBlank()) return ""
        val folded = Normalizer.normalize(title, Normalizer.Form.NFD)
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .lowercase(Locale.US)
            .trim()
        return folded.replace(Regex("""[^a-z0-9]"""), "")
    }

    internal fun buildAzLyricsDirectUrl(artist: String, title: String): String? {
        val aSlug = buildAzLyricsArtistSlug(artist)
        val tSlug = buildAzLyricsTitleSlug(title)
        if (aSlug.isEmpty() || tSlug.isEmpty()) return null
        return "https://www.azlyrics.com/lyrics/$aSlug/$tSlug.html"
    }

    private fun isAzLyricsBlocked(httpCode: Int, body: String?): Boolean {
        if (httpCode == 403 || httpCode == 429) return true
        val lower = body?.lowercase(Locale.US) ?: return false
        return lower.contains("captcha") ||
            lower.contains("g-recaptcha") ||
            lower.contains("request could not be processed") ||
            lower.contains("cf-challenge")
    }

    private fun fetchAzLyricsCandidates(
        plan: LyricsQueryPlan,
        trackDurationSec: Int,
        statuses: MutableMap<String, String>,
        ignoreCooldown: Boolean = false,
        probeTrace: DiagnosticProbeTrace? = null
    ): List<LyricsCandidate> {
        if (!ignoreCooldown) {
            checkProviderCooldownStatus(NetworkCategory.AZLYRICS)?.let {
                statuses["AZLyrics"] = it
                return emptyList()
            }
        }
        val headers = mapOf(
            "User-Agent" to BridgeHttpClient.DESKTOP_CHROME_USER_AGENT,
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "en-US,en;q=0.9",
            "Referer" to "https://www.azlyrics.com/",
            "Upgrade-Insecure-Requests" to "1"
        )
        val collected = mutableListOf<LyricsCandidate>()
        var lastNote = "200 (0 совп.)"
        val diagCap = probeTrace != null
        val triedUrls = hashSetOf<String>()

        try {
            for (hyp in plan.hypotheses.take(if (diagCap) 1 else 4)) {
                val songUrl = buildAzLyricsDirectUrl(hyp.artist, hyp.title) ?: continue
                if (!triedUrls.add(songUrl)) continue

                val eval = evaluateCandidateMetadata(
                    plan = plan,
                    trackDurationSec = trackDurationSec,
                    candidateArtist = hyp.artist,
                    candidateTitle = hyp.title,
                    candidateDurationSec = 0,
                    requireStrictNoDurationThresholds = true
                ) ?: continue

                val pageRes = BridgeHttpClient.getTextDetailed(
                    url = songUrl,
                    useCatalogClient = true,
                    headers = headers,
                    maxRetries = 0,
                    customCallTimeoutMs = if (diagCap) 3500L else 4500L,
                    ignoreCooldown = ignoreCooldown
                )
                probeTrace?.recordResult(pageRes.httpCode, pageRes.errorLabel)
                if (pageRes.isCooldown) {
                    statuses["AZLyrics"] = pageRes.errorLabel ?: "Cooldown"
                    return collected
                }
                if (isAzLyricsBlocked(pageRes.httpCode, pageRes.body)) {
                    probeTrace?.hadBlockSignal = true
                    if (!ignoreCooldown) {
                        HostCooldownGuard.triggerCustomCooldown(
                            category = NetworkCategory.AZLYRICS,
                            reasonCode = if (pageRes.httpCode > 0) pageRes.httpCode else 403,
                            durationMs = HostCooldownGuard.AZLYRICS_COOLDOWN_MS
                        )
                    }
                    statuses["AZLyrics"] = "HTTP ${if (pageRes.httpCode > 0) pageRes.httpCode else 403}/CAPTCHA (пауза 10 мин)"
                    return collected
                }
                if (pageRes.errorLabel != null) {
                    lastNote = pageRes.errorLabel
                    continue
                }
                val pageHtml = pageRes.body ?: continue
                val plain = extractAzLyricsHtmlLyrics(pageHtml)
                if (plain.length >= 24) {
                    collected.add(
                        LyricsCandidate(
                            id = "azlyrics_${songUrl.hashCode()}_p",
                            source = "azlyrics",
                            artist = eval.bestHypothesis.artist,
                            title = eval.bestHypothesis.title,
                            durationSec = 0,
                            synced = false,
                            syncedLyrics = "",
                            plainLyrics = plain,
                            lines = emptyList(),
                            score = eval.score - 2f,
                            titleSimilarity = eval.titleSim,
                            artistSimilarity = eval.artistSim
                        )
                    )
                    statuses["AZLyrics"] = "200 (1 plain)"
                    return collected
                }
            }
        } catch (t: Throwable) {
            lastNote = t.javaClass.simpleName
            probeTrace?.networkErrorLabel = lastNote
        }

        if (collected.isNotEmpty()) {
            statuses["AZLyrics"] = "200 (${collected.size} plain)"
        } else if (!statuses.containsKey("AZLyrics")) {
            statuses["AZLyrics"] = lastNote
        }
        return collected
    }

    internal data class MusixmatchTokenAttempt(
        val token: String?,
        val httpCode: Int,
        val apiStatusCode: Int,
        val errorLabel: String?,
        val isAntibot: Boolean = false
    )

    internal fun isValidMusixmatchToken(token: String?): Boolean {
        val trimmed = token?.trim().orEmpty()
        if (trimmed.length < 20) return false
        if (trimmed.equals("null", ignoreCase = true) || trimmed.equals("undefined", ignoreCase = true)) return false
        if (trimmed.contains("UpgradeOnly", ignoreCase = true)) return false
        val firstChar = trimmed[0]
        if (trimmed.all { it == firstChar }) return false
        return true
    }

    internal fun parseMusixmatchTokenResponse(rawJson: String, httpCode: Int = 200): MusixmatchTokenAttempt {
        val json = parseCompatJsonObject(rawJson)
            ?: return MusixmatchTokenAttempt(null, httpCode, 0, "Invalid token JSON")
        val msg = json.optJSONObject("message")
        val header = msg?.optJSONObject("header")
        val apiStatus = header?.optInt("status_code", 0) ?: 0
        val hint = header?.optString("hint")?.trim().orEmpty()
        if (apiStatus == 401 || apiStatus == 403 || hint.contains("captcha", ignoreCase = true)) {
            val effectiveCode = if (apiStatus == 401 || apiStatus == 403) apiStatus else 403
            return MusixmatchTokenAttempt(
                token = null,
                httpCode = effectiveCode,
                apiStatusCode = apiStatus,
                errorLabel = "HTTP $effectiveCode",
                isAntibot = true
            )
        }
        val token = msg?.optJSONObject("body")?.optString("user_token")?.trim().orEmpty()
        if (!isValidMusixmatchToken(token)) {
            return MusixmatchTokenAttempt(
                token = null,
                httpCode = httpCode,
                apiStatusCode = apiStatus,
                errorLabel = "Нулевой/невалидный токен (антибот)",
                isAntibot = true
            )
        }
        return MusixmatchTokenAttempt(token, httpCode, apiStatus, null, isAntibot = false)
    }

    private fun acquireMusixmatchToken(
        forceRefresh: Boolean,
        ignoreCooldown: Boolean,
        diagCap: Boolean,
        probeTrace: DiagnosticProbeTrace?,
        headers: Map<String, String>
    ): MusixmatchTokenAttempt {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            val cached = cachedMusixmatchToken
            if (isValidMusixmatchToken(cached) && now < cachedMusixmatchTokenExpiresAtMs) {
                return MusixmatchTokenAttempt(cached!!.trim(), 200, 200, null)
            }
        }
        synchronized(musixmatchTokenLock) {
            val nowLocked = System.currentTimeMillis()
            if (!forceRefresh) {
                val cached = cachedMusixmatchToken
                if (isValidMusixmatchToken(cached) && nowLocked < cachedMusixmatchTokenExpiresAtMs) {
                    return MusixmatchTokenAttempt(cached!!.trim(), 200, 200, null)
                }
            } else {
                cachedMusixmatchToken = null
                cachedMusixmatchTokenExpiresAtMs = 0L
                BridgeHttpClient.clearCatalogCookiesForHost("musixmatch.com")
            }

            val tokenRes = BridgeHttpClient.getTextDetailed(
                url = "$MUSIXMATCH_BASE_URL/token.get?app_id=$MUSIXMATCH_APP_ID&t=$nowLocked",
                useCatalogClient = true,
                headers = headers,
                maxRetries = 0,
                customCallTimeoutMs = if (diagCap) 3000L else 4500L,
                ignoreCooldown = ignoreCooldown || forceRefresh
            )
            probeTrace?.recordResult(tokenRes.httpCode, tokenRes.errorLabel)
            if (tokenRes.httpCode == 401 || tokenRes.httpCode == 403 || tokenRes.httpCode == 429) {
                val isAuth = tokenRes.httpCode == 401 || tokenRes.httpCode == 403
                if (isAuth) {
                    probeTrace?.hadBlockSignal = true
                    probeTrace?.hadAntibotSignal = true
                    probeTrace?.antibotDetail = "HTTP ${tokenRes.httpCode}"
                }
                return MusixmatchTokenAttempt(
                    token = null,
                    httpCode = tokenRes.httpCode,
                    apiStatusCode = tokenRes.httpCode,
                    errorLabel = tokenRes.errorLabel ?: "HTTP ${tokenRes.httpCode}",
                    isAntibot = isAuth
                )
            }
            if (tokenRes.isCooldown || tokenRes.errorLabel != null) {
                return MusixmatchTokenAttempt(null, tokenRes.httpCode, 0, tokenRes.errorLabel)
            }
            val body = tokenRes.body ?: return MusixmatchTokenAttempt(null, tokenRes.httpCode, 0, "Empty token response")
            val parsed = parseMusixmatchTokenResponse(body, tokenRes.httpCode)
            if (parsed.token == null) {
                if (parsed.isAntibot) {
                    cachedMusixmatchToken = null
                    cachedMusixmatchTokenExpiresAtMs = 0L
                    probeTrace?.hadAntibotSignal = true
                    probeTrace?.antibotDetail = if (parsed.httpCode == 401 || parsed.httpCode == 403) {
                        "HTTP ${parsed.httpCode}"
                    } else {
                        "нулевой токен"
                    }
                    if (parsed.httpCode == 401 || parsed.httpCode == 403) {
                        probeTrace?.hadBlockSignal = true
                    }
                }
                return parsed
            }
            cachedMusixmatchToken = parsed.token
            cachedMusixmatchTokenExpiresAtMs = System.currentTimeMillis() + MUSIXMATCH_TOKEN_TTL_MS
            return parsed
        }
    }

    private fun fetchMusixmatchCandidates(
        plan: LyricsQueryPlan,
        trackDurationSec: Int,
        statuses: MutableMap<String, String>,
        ignoreCooldown: Boolean = false,
        probeTrace: DiagnosticProbeTrace? = null
    ): List<LyricsCandidate> {
        if (!ignoreCooldown) {
            checkProviderCooldownStatus(NetworkCategory.MUSIXMATCH)?.let {
                statuses["Musixmatch"] = it
                return emptyList()
            }
        }
        // Do NOT pass an explicit Cookie header here so catalogCookieJar preserves AWSELB/session cookies across token.get -> macro.subtitles.get
        val headers = mapOf(
            "User-Agent" to BridgeHttpClient.BROWSER_USER_AGENT,
            "Accept" to "application/json, text/plain, */*",
            "Accept-Language" to "en-US,en;q=0.9"
        )
        val collected = mutableListOf<LyricsCandidate>()
        var lastNote = "200 (0 совп.)"
        val diagCap = probeTrace != null
        var didRefreshToken = false

        fun recordAntibotStop(reasonCode: Int, detail: String) {
            probeTrace?.hadAntibotSignal = true
            probeTrace?.antibotDetail = detail
            if (reasonCode == 401 || reasonCode == 403) {
                probeTrace?.hadBlockSignal = true
            }
            if (!ignoreCooldown) {
                HostCooldownGuard.triggerCustomCooldown(
                    category = NetworkCategory.MUSIXMATCH,
                    reasonCode = reasonCode,
                    durationMs = HostCooldownGuard.DEFAULT_COOLDOWN_MS
                )
            }
            lastNote = "Недоступен / Антибот ($detail)"
        }

        try {
            var tokenAttempt = acquireMusixmatchToken(
                forceRefresh = false,
                ignoreCooldown = ignoreCooldown,
                diagCap = diagCap,
                probeTrace = probeTrace,
                headers = headers
            )
            if (tokenAttempt.token == null && !didRefreshToken &&
                (tokenAttempt.httpCode == 401 || tokenAttempt.httpCode == 403 || tokenAttempt.apiStatusCode == 401 || tokenAttempt.apiStatusCode == 403)
            ) {
                didRefreshToken = true
                tokenAttempt = acquireMusixmatchToken(
                    forceRefresh = true,
                    ignoreCooldown = ignoreCooldown,
                    diagCap = diagCap,
                    probeTrace = probeTrace,
                    headers = headers
                )
            }
            var activeToken = tokenAttempt.token
            if (activeToken.isNullOrBlank()) {
                when {
                    tokenAttempt.isAntibot || tokenAttempt.httpCode == 401 || tokenAttempt.httpCode == 403 ||
                        tokenAttempt.apiStatusCode == 401 || tokenAttempt.apiStatusCode == 403 -> {
                        val code = when {
                            tokenAttempt.httpCode == 401 || tokenAttempt.apiStatusCode == 401 -> 401
                            tokenAttempt.httpCode == 403 || tokenAttempt.apiStatusCode == 403 -> 403
                            else -> 403
                        }
                        val detail = if (tokenAttempt.httpCode == 401 || tokenAttempt.httpCode == 403 ||
                            tokenAttempt.apiStatusCode == 401 || tokenAttempt.apiStatusCode == 403
                        ) {
                            "HTTP $code"
                        } else {
                            "нулевой токен"
                        }
                        recordAntibotStop(code, detail)
                        statuses["Musixmatch"] = lastNote
                    }
                    tokenAttempt.httpCode == 429 -> {
                        statuses["Musixmatch"] = tokenAttempt.errorLabel ?: "HTTP 429"
                    }
                    else -> {
                        statuses["Musixmatch"] = tokenAttempt.errorLabel ?: "HTTP ${tokenAttempt.httpCode}"
                    }
                }
                return emptyList()
            }

            fun runMacroQuery(hyp: LyricsHypothesis, includeDuration: Boolean): Boolean {
                var retriedAuthForHyp = false
                while (true) {
                    val durQuery = if (includeDuration && trackDurationSec > 0) "&q_duration=$trackDurationSec" else ""
                    val url = "$MUSIXMATCH_BASE_URL/macro.subtitles.get" +
                        "?format=json&namespace=lyrics_richsynched&subtitle_format=lrc" +
                        "&app_id=$MUSIXMATCH_APP_ID&f_subtitle_length_max_deviation=20" +
                        "&q_track=${urlEncode(hyp.title)}&q_artist=${urlEncode(hyp.artist)}" +
                        "$durQuery&usertoken=${urlEncode(activeToken!!)}&t=${System.currentTimeMillis()}"

                    val res = BridgeHttpClient.getTextDetailed(
                        url = url,
                        useCatalogClient = true,
                        headers = headers,
                        maxRetries = 0,
                        customCallTimeoutMs = if (diagCap) 3500L else 4500L,
                        ignoreCooldown = ignoreCooldown
                    )
                    probeTrace?.recordResult(res.httpCode, res.errorLabel)

                    val rawMxmBody = res.body
                    val bodyJson = rawMxmBody?.let { parseCompatJsonObject(it) }
                    val apiStatus = bodyJson?.optJSONObject("message")?.optJSONObject("header")?.optInt("status_code", 0) ?: 0
                    val isAuthOrWaf = res.httpCode == 401 || res.httpCode == 403 || apiStatus == 401 || apiStatus == 403

                    if (isAuthOrWaf && !didRefreshToken && !retriedAuthForHyp) {
                        didRefreshToken = true
                        retriedAuthForHyp = true
                        val refreshed = acquireMusixmatchToken(
                            forceRefresh = true,
                            ignoreCooldown = ignoreCooldown,
                            diagCap = diagCap,
                            probeTrace = probeTrace,
                            headers = headers
                        )
                        if (!refreshed.token.isNullOrBlank()) {
                            activeToken = refreshed.token
                            continue
                        } else {
                            val code = if (res.httpCode == 401 || apiStatus == 401 || refreshed.httpCode == 401) 401 else 403
                            val detail = if (refreshed.isAntibot && refreshed.httpCode !in listOf(401, 403)) "нулевой токен" else "HTTP $code"
                            recordAntibotStop(code, detail)
                            return false
                        }
                    }

                    if (isAuthOrWaf) {
                        val code = if (res.httpCode == 401 || apiStatus == 401) 401 else 403
                        recordAntibotStop(code, "HTTP $code")
                        return false
                    }
                    if (res.isCooldown || res.httpCode == 429) {
                        lastNote = res.errorLabel ?: "HTTP ${res.httpCode}"
                        return false
                    }
                    if (res.errorLabel != null) {
                        lastNote = res.errorLabel
                        return true
                    }
                    if (rawMxmBody != null && bodyJson != null) {
                        val parsed = parseMusixmatchMacroDetailed(rawMxmBody, plan, trackDurationSec)
                        if (parsed.candidate != null) {
                            collected.add(parsed.candidate)
                        } else if (parsed.rejection != null) {
                            when (parsed.rejection) {
                                MusixmatchMacroRejection.AUTH_OR_CAPTCHA -> {
                                    recordAntibotStop(403, parsed.detail ?: "HTTP 403")
                                    return false
                                }
                                MusixmatchMacroRejection.DECOY_LYRICS,
                                MusixmatchMacroRejection.DECOY_TRACK_MISMATCH -> {
                                    recordAntibotStop(403, parsed.detail ?: "приманка")
                                    return false
                                }
                            }
                        }
                    }
                    return true
                }
            }

            val hypsToTry = plan.hypotheses.take(if (diagCap) 1 else 3)
            var keepGoing = true
            for (hyp in hypsToTry) {
                if (hyp.title.isBlank()) continue
                keepGoing = runMacroQuery(hyp, includeDuration = true)
                if (!keepGoing || collected.any { it.synced }) break
            }

            // Fallback without q_duration when SoundCloud duration differs or isn't indexed on Musixmatch
            if (keepGoing && !diagCap && collected.isEmpty() && trackDurationSec > 0) {
                val primaryHyp = hypsToTry.firstOrNull { it.title.isNotBlank() }
                if (primaryHyp != null) {
                    runMacroQuery(primaryHyp, includeDuration = false)
                }
            }
        } catch (t: Throwable) {
            lastNote = t.javaClass.simpleName
            probeTrace?.networkErrorLabel = lastNote
        }

        val syncedCount = collected.count { it.synced }
        val plainCount = collected.count { !it.synced }
        statuses["Musixmatch"] = when {
            syncedCount > 0 -> "200 ($syncedCount sync)"
            plainCount > 0 -> "200 ($plainCount plain)"
            else -> lastNote
        }
        return collected
    }

    private fun fetchLyricsOvhCandidates(
        plan: LyricsQueryPlan,
        trackDurationSec: Int,
        statuses: MutableMap<String, String>,
        ignoreCooldown: Boolean = false,
        probeTrace: DiagnosticProbeTrace? = null
    ): List<LyricsCandidate> {
        if (!ignoreCooldown) {
            checkProviderCooldownStatus(NetworkCategory.LYRICS_OVH)?.let {
                statuses["Lyrics.ovh"] = it
                return emptyList()
            }
        }
        var lastNote = "200 (0 совп.)"
        val diagCap = probeTrace != null
        try {
            for (hyp in plan.hypotheses.take(if (diagCap) 1 else 4)) {
                if (hyp.artist.isBlank() || hyp.title.isBlank()) continue
                // Require strict no-duration thresholds before hitting or accepting
                val eval = evaluateCandidateMetadata(
                    plan = plan,
                    trackDurationSec = trackDurationSec,
                    candidateArtist = hyp.artist,
                    candidateTitle = hyp.title,
                    candidateDurationSec = 0,
                    requireStrictNoDurationThresholds = true
                ) ?: continue
                val a = urlEncode(hyp.artist).replace("+", "%20")
                val t = urlEncode(hyp.title).replace("+", "%20")
                val res = BridgeHttpClient.getTextDetailed(
                    url = "https://api.lyrics.ovh/v1/$a/$t",
                    useCatalogClient = true,
                    maxRetries = 0,
                    customCallTimeoutMs = 3000L,
                    ignoreCooldown = ignoreCooldown
                )
                probeTrace?.recordResult(res.httpCode, res.errorLabel)
                if (res.isCooldown || res.httpCode == 403 || res.httpCode == 429) {
                    statuses["Lyrics.ovh"] = res.errorLabel ?: "HTTP ${res.httpCode}"
                    return emptyList()
                }
                if (res.errorLabel != null) {
                    lastNote = res.errorLabel
                    continue
                }
                val body = res.body ?: continue
                val lyrics = parseCompatJsonObject(body)?.optString("lyrics")?.trim().orEmpty()
                if (lyrics.length >= 24) {
                    statuses["Lyrics.ovh"] = "200 (1 plain)"
                    return listOf(
                        LyricsCandidate(
                            id = "ovh_${hyp.label}_p",
                            source = "lyrics_ovh",
                            artist = hyp.artist,
                            title = hyp.title,
                            durationSec = 0,
                            synced = false,
                            syncedLyrics = "",
                            plainLyrics = lyrics,
                            lines = emptyList(),
                            score = eval.score - 5f,
                            titleSimilarity = eval.titleSim,
                            artistSimilarity = eval.artistSim
                        )
                    )
                }
            }
        } catch (t: Throwable) {
            lastNote = t.javaClass.simpleName
            probeTrace?.networkErrorLabel = lastNote
        }
        statuses["Lyrics.ovh"] = lastNote
        return emptyList()
    }

    // ---- 6. LRC / YRC / KuGou Base64 / Genius HTML Parsers ----

    internal fun decodeKuGouBase64Lrc(base64Content: String): String? {
        if (base64Content.isBlank()) return null
        return runCatching {
            val cleaned = base64Content.replace(Regex("""\s+"""), "")
            val bytes = Base64.getDecoder().decode(cleaned)
            String(bytes, Charsets.UTF_8)
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /**
     * Parses NetEase YRC verbatim format:
     * `[lineStartMs,lineDurMs](wordStartMs,wordDurMs,0)Word `
     */
    internal fun parseNetEaseYrc(yrcText: String): List<LyricsLine> {
        if (yrcText.isBlank()) return emptyList()
        val lineHeaderRegex = Regex("""^\[(\d+),(\d+)](.*)$""")
        val wordChunkRegex = Regex("""\((\d+),(\d+),\d+\)([^(]*)""")
        val out = mutableListOf<LyricsLine>()

        yrcText.removePrefix("\uFEFF").replace("\r\n", "\n").lineSequence().forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (!trimmed.startsWith("[")) return@forEach
            val headerMatch = lineHeaderRegex.matchEntire(trimmed) ?: return@forEach
            val lineStartMs = headerMatch.groupValues[1].toLongOrNull() ?: return@forEach
            val body = headerMatch.groupValues[3]
            val wordMatches = wordChunkRegex.findAll(body).toList()
            if (wordMatches.isEmpty()) {
                val plainBody = body.trim()
                if (plainBody.isNotEmpty()) {
                    out.add(LyricsLine(timeMs = lineStartMs, text = plainBody))
                }
                return@forEach
            }

            val words = mutableListOf<LyricWord>()
            val textBuilder = StringBuilder()
            for (wm in wordMatches) {
                val wStart = wm.groupValues[1].toLongOrNull() ?: lineStartMs
                val wText = wm.groupValues[3]
                if (wText.isNotEmpty()) {
                    words.add(LyricWord(startMs = wStart, text = wText))
                    textBuilder.append(wText)
                }
            }
            val fullText = textBuilder.toString().trim()
            if (fullText.isNotEmpty()) {
                out.add(LyricsLine(timeMs = lineStartMs, text = fullText, words = words))
            }
        }
        return out.sortedBy { it.timeMs }
    }

    internal fun stripCreditMetaLinesIfBodyExists(lines: List<LyricsLine>): List<LyricsLine> {
        if (lines.isEmpty()) return emptyList()
        val nonMeta = lines.filterNot { META_CREDIT_LINE_REGEX.containsMatchIn(it.text.trim()) }
        return if (nonMeta.size >= MIN_SYNCED_LINES) nonMeta else lines
    }

    private fun formatLinesAsLrc(lines: List<LyricsLine>): String {
        return lines.joinToString("\n") { line ->
            val mins = (line.timeMs / 60_000L)
            val secs = (line.timeMs % 60_000L) / 1000L
            val hundredths = (line.timeMs % 1000L) / 10L
            String.format(Locale.US, "[%02d:%02d.%02d]%s", mins, secs, hundredths, line.text)
        }
    }

    internal fun extractGeniusHtmlLyrics(html: String, expectedTitle: String = ""): String {
        val markerRegex = Regex("""<div\b[^>]*data-lyrics-container\s*=\s*["']true["'][^>]*>""", RegexOption.IGNORE_CASE)
        val openDivRegex = Regex("""<div\b[^>]*>""", RegexOption.IGNORE_CASE)
        val closeDivRegex = Regex("""</div\s*>""", RegexOption.IGNORE_CASE)

        val blocks = mutableListOf<String>()
        var searchFrom = 0
        while (searchFrom < html.length) {
            val startMatch = markerRegex.find(html, searchFrom) ?: break
            val contentStart = startMatch.range.last + 1
            var cursor = contentStart
            var depth = 1
            var contentEnd = html.length

            while (cursor < html.length && depth > 0) {
                val nextOpen = openDivRegex.find(html, cursor)
                val nextClose = closeDivRegex.find(html, cursor)
                if (nextClose == null) break
                if (nextOpen != null && nextOpen.range.first < nextClose.range.first) {
                    depth++
                    cursor = nextOpen.range.last + 1
                } else {
                    depth--
                    if (depth == 0) {
                        contentEnd = nextClose.range.first
                    }
                    cursor = nextClose.range.last + 1
                }
            }

            if (contentEnd > contentStart) {
                blocks.add(html.substring(contentStart, contentEnd))
            }
            searchFrom = maxOf(cursor, startMatch.range.last + 1)
        }

        if (blocks.isEmpty()) return ""
        val combined = blocks.joinToString("\n")
            .replace(Regex("""<div\b[^>]*data-exclude-from-selection\s*=\s*["']true["'][^>]*>.*?</div>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
            .replace(Regex("""<(script|style|svg|button)\b[^>]*>.*?</\1>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""</(?:p|div|li|h\d)>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<[^>]+>"""), "")

        val decoded = decodeHtmlEntities(combined)
        return cleanGeniusLyricsText(decoded, expectedTitle)
    }

    internal fun cleanGeniusLyricsText(rawText: String, expectedTitle: String = ""): String {
        val contributorsRegex = Regex("""^\s*\d+\s+Contributors?.*$""", RegexOption.IGNORE_CASE)
        val geniusHeaderNoiseRegex = Regex("""^\s*(?:Translations|Read More|About|Genius Lyrics)\s*$""", RegexOption.IGNORE_CASE)
        val ruGeniusHeaderRegex = Regex("""(?iu)^\s*\[?\s*текст\s+песни(?=\s|$|[:\]«"„'—\-])[^\n]*$""")
        val enBracketLyricsHeaderRegex = Regex("""^\s*\[[^\]]*\blyrics\s*]\s*$""", RegexOption.IGNORE_CASE)
        val titleLyricsHeaderRegex = Regex("""^.{1,90}\s+Lyrics\s*$""")
        val youMightAlsoLikeRegex = Regex("""(?i)\s*You might also like\s*$""")
        val embedTailRegex = Regex("""\s*\d*Embed\s*$""", RegexOption.IGNORE_CASE)

        val cleanedLines = rawText
            .replace("\r\n", "\n")
            .lines()
            .map { it.trimEnd() }
            .toMutableList()

        // Strip leading header artifacts ("<Title> Lyrics", "[Текст песни «...»]", "12 Contributors", "Translations", "Read More")
        val normalizedExpected = normalizeForMatch(stripMetadataJunk(expectedTitle))
        var headerProbe = 0
        while (cleanedLines.isNotEmpty() && headerProbe < 6) {
            val first = cleanedLines.first().trim()
            if (first.isEmpty()) {
                cleanedLines.removeAt(0)
                continue
            }
            val normFirst = normalizeForMatch(first)
            val matchesExpectedHeader = normalizedExpected.isNotBlank() &&
                (normFirst == "$normalizedExpected lyrics" || (normFirst.endsWith(" lyrics") && normFirst.contains(normalizedExpected)))
            val isGeniusBanner = matchesExpectedHeader ||
                contributorsRegex.matches(first) ||
                geniusHeaderNoiseRegex.matches(first) ||
                ruGeniusHeaderRegex.matches(first) ||
                enBracketLyricsHeaderRegex.matches(first) ||
                (headerProbe <= 2 && titleLyricsHeaderRegex.matches(first))
            if (isGeniusBanner) {
                cleanedLines.removeAt(0)
                headerProbe++
            } else {
                break
            }
        }

        // Remove inline/trailing "You might also like" markers
        val filtered = cleanedLines.mapNotNull { line ->
            val stripped = line.replace(youMightAlsoLikeRegex, "").trimEnd()
            if (stripped.equals("You might also like", ignoreCase = true)) null else stripped
        }.toMutableList()

        // Trim trailing blank lines and Genius "...Embed" tail
        while (filtered.isNotEmpty()) {
            val last = filtered.last().trim()
            if (last.isEmpty()) {
                filtered.removeAt(filtered.lastIndex)
                continue
            }
            val withoutEmbed = last.replace(embedTailRegex, "").replace(youMightAlsoLikeRegex, "").trimEnd()
            if (withoutEmbed != last) {
                if (withoutEmbed.isEmpty()) {
                    filtered.removeAt(filtered.lastIndex)
                } else {
                    filtered[filtered.lastIndex] = withoutEmbed
                }
            } else {
                break
            }
        }

        return filtered
            .joinToString("\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    private fun decodeHtmlEntities(input: String): String {
        var text = input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#x27;", "'")
            .replace("&#39;", "'")
            .replace("&rsquo;", "’")
            .replace("&lsquo;", "‘")
            .replace("&rdquo;", "”")
            .replace("&ldquo;", "“")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&hellip;", "…")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
        text = Regex("""&#(\d+);""").replace(text) { m ->
            m.groupValues[1].toIntOrNull()?.let { code ->
                if (code in 32..0x10FFFF) String(Character.toChars(code)) else m.value
            } ?: m.value
        }
        text = Regex("""&#x([0-9a-fA-F]+);""").replace(text) { m ->
            m.groupValues[1].toIntOrNull(16)?.let { code ->
                if (code in 32..0x10FFFF) String(Character.toChars(code)) else m.value
            } ?: m.value
        }
        return text
    }

    internal fun parseLrcLines(lrcText: String): List<LyricsLine> {
        val lineTagRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
        val wordTagRegex = Regex("""<(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?>""")
        val result = mutableListOf<LyricsLine>()
        val sanitizedText = lrcText.removePrefix("\uFEFF").replace("\r\n", "\n")

        sanitizedText.lineSequence().forEach { rawLineRaw ->
            val rawLine = rawLineRaw.removePrefix("\uFEFF")
            val tags = lineTagRegex.findAll(rawLine).toList()
            if (tags.isEmpty()) return@forEach
            val bodyWithWordTags = lineTagRegex.replace(rawLine, "").trim()
            if (bodyWithWordTags.isEmpty()) return@forEach

            val cleanText = wordTagRegex.replace(bodyWithWordTags, "").trim()
            if (cleanText.isEmpty()) return@forEach

            val parsedBaseTimeMs = parseTimestampMs(tags.first().groupValues[1], tags.first().groupValues[2], tags.first().groupValues[3]) ?: 0L
            val parsedWordsBase = parseEnhancedWordTags(bodyWithWordTags, parsedBaseTimeMs, wordTagRegex)

            for (match in tags) {
                val totalMs = parseTimestampMs(match.groupValues[1], match.groupValues[2], match.groupValues[3]) ?: continue
                val delta = totalMs - parsedBaseTimeMs
                val shiftedWords = if (parsedWordsBase.isEmpty()) {
                    emptyList()
                } else if (delta == 0L) {
                    parsedWordsBase
                } else {
                    parsedWordsBase.map { w -> w.copy(startMs = (w.startMs + delta).coerceAtLeast(0L)) }
                }
                result.add(LyricsLine(timeMs = totalMs, text = cleanText, words = shiftedWords))
            }
        }

        return result.sortedBy { it.timeMs }
    }

    private fun parseEnhancedWordTags(
        body: String,
        lineStartMs: Long,
        wordTagRegex: Regex
    ): List<LyricWord> {
        val matches = wordTagRegex.findAll(body).toList()
        if (matches.isEmpty()) return emptyList()

        val words = mutableListOf<LyricWord>()
        val firstStart = matches.first().range.first
        if (firstStart > 0) {
            val prefix = body.substring(0, firstStart)
            if (prefix.isNotBlank()) {
                words.add(LyricWord(startMs = lineStartMs, text = prefix))
            }
        }
        for (i in matches.indices) {
            val m = matches[i]
            val segStart = m.range.last + 1
            val segEnd = if (i + 1 < matches.size) matches[i + 1].range.first else body.length
            val chunk = if (segEnd > segStart) body.substring(segStart, segEnd) else ""
            val wordMs = parseTimestampMs(m.groupValues[1], m.groupValues[2], m.groupValues[3]) ?: lineStartMs
            if (chunk.isNotEmpty()) {
                words.add(LyricWord(startMs = wordMs, text = chunk))
            }
        }
        return words
    }

    private fun parseTimestampMs(minStr: String, secStr: String, fracRaw: String): Long? {
        val mins = minStr.toLongOrNull() ?: return null
        val secs = secStr.toLongOrNull() ?: return null
        val millis = when (fracRaw.length) {
            0 -> 0L
            1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
            2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
            else -> fracRaw.take(3).toLongOrNull() ?: 0L
        }
        return mins * 60_000L + secs * 1000L + millis
    }

    // ---- 7. Megalobiz / LyricsPlus / BetterLyrics / Unison TTML / AZLyrics / Musixmatch Parsers ----

    internal data class LyricsPlusParsed(
        val lines: List<LyricsLine>,
        val plainText: String,
        val isWordSynced: Boolean,
        val artist: String,
        val title: String,
        val durationSec: Int
    )

    internal fun parseLyricsPlusJson(rawBody: String): LyricsPlusParsed? {
        if (rawBody.isBlank()) return null
        val root = parseCompatJsonObject(rawBody.trim()) ?: return null
        val container = if (root.has("lyrics")) root else root.optJSONObject("data") ?: root
        val type = container.optString("type").trim()
        if (type.equals("None", ignoreCase = true)) return null

        val meta = container.optJSONObject("metadata") ?: root.optJSONObject("metadata")
        val metaArtist = meta?.optString("artist")?.ifBlank { meta.optString("artistName") }.orEmpty().trim()
        val metaTitle = meta?.optString("title")?.ifBlank { meta.optString("songName").ifBlank { meta.optString("name") } }.orEmpty().trim()
        val rawDurMs = meta?.optLong("durationMs", 0L)?.takeIf { it > 0L }
            ?: meta?.optLong("duration", 0L)?.let { d -> if (d > 1200L) d else d * 1000L }
            ?: 0L
        val metaDurationSec = (rawDurMs / 1000L).toInt().coerceAtLeast(0)

        val lyricsArr = container.optJSONArray("lyrics") ?: return null
        val lines = mutableListOf<LyricsLine>()
        val plainLines = mutableListOf<String>()
        var foundWords = false

        for (i in 0 until lyricsArr.length()) {
            val item = lyricsArr.optJSONObject(i) ?: continue
            val timeMs = when {
                item.has("time") -> item.optDouble("time", -1.0).let { if (it >= 0.0) it.toLong() else -1L }
                item.has("startTimeMs") -> item.optLong("startTimeMs", -1L)
                else -> -1L
            }
            var lineText = item.optString("text").trim()
            val syllabusArr = item.optJSONArray("syllabus")
            val words = mutableListOf<LyricWord>()

            if (syllabusArr != null && syllabusArr.length() > 0) {
                var hasNonBg = false
                for (j in 0 until syllabusArr.length()) {
                    if (!(syllabusArr.optJSONObject(j)?.optBoolean("isBackground", false) ?: false)) {
                        hasNonBg = true
                        break
                    }
                }
                val rebuilt = StringBuilder()
                for (j in 0 until syllabusArr.length()) {
                    val sObj = syllabusArr.optJSONObject(j) ?: continue
                    if (hasNonBg && sObj.optBoolean("isBackground", false)) continue
                    val wTextRaw = sObj.optString("text")
                    val wStart = sObj.optDouble("time", (timeMs.coerceAtLeast(0L)).toDouble()).toLong().coerceAtLeast(0L)
                    if (wTextRaw.trim().isNotEmpty()) {
                        words.add(LyricWord(startMs = wStart, text = wTextRaw))
                    }
                    rebuilt.append(wTextRaw)
                }
                if (lineText.isBlank()) {
                    lineText = rebuilt.toString().replace(Regex("""\s+"""), " ").trim()
                }
                if (words.isNotEmpty()) {
                    foundWords = true
                }
            }

            if (lineText.isEmpty()) continue
            plainLines.add(lineText)
            if (timeMs >= 0L && !type.equals("Unsynced", ignoreCase = true)) {
                val effectiveTimeMs = if (timeMs == 0L && words.isNotEmpty() && words.first().startMs > 0L) {
                    words.first().startMs
                } else timeMs
                lines.add(LyricsLine(timeMs = effectiveTimeMs, text = lineText, words = words))
            }
        }

        val sortedLines = lines.sortedBy { it.timeMs }
        val plainText = plainLines.joinToString("\n").trim()
        if (sortedLines.isEmpty() && plainText.isBlank()) return null
        return LyricsPlusParsed(
            lines = sortedLines,
            plainText = plainText,
            isWordSynced = foundWords || type.equals("Word", ignoreCase = true),
            artist = metaArtist,
            title = metaTitle,
            durationSec = metaDurationSec
        )
    }

    internal data class MegalobizSearchItem(
        val id: String,
        val title: String,
        val artist: String,
        val durationSec: Int,
        val durationDiff: Int?,
        val sync: Boolean,
        val apiScore: Double,
        val url: String,
        val lrcUrl: String
    )

    internal data class MegalobizLrcPayload(
        val lines: List<LyricsLine>,
        val cleanLrc: String,
        val plainLyrics: String,
        val artist: String,
        val title: String,
        val durationSec: Int
    )

    private val LRC_SERVICE_TAG_LINE_REGEX = Regex(
        """(?im)^\s*\[(?:ar|ti|al|au|by|length|offset|re|ve|id)\s*:[^\]]*]\s*$"""
    )
    private val LRC_SERVICE_TAG_INLINE_REGEX = Regex(
        """\[(?:ar|ti|al|au|by|length|offset|re|ve|id)\s*:[^\]]*]""",
        RegexOption.IGNORE_CASE
    )
    private val LRC_TIMESTAMP_PREFIX_REGEX = Regex(
        """^\s*(?:\[\d{1,3}:\d{2}(?:[.:]\d{1,3})?])+\s*"""
    )

    internal fun stripMegalobizServiceTags(rawText: String): String {
        return rawText
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .lines()
            .mapNotNull { line ->
                if (LRC_SERVICE_TAG_LINE_REGEX.matches(line)) return@mapNotNull null
                val cleaned = LRC_SERVICE_TAG_INLINE_REGEX.replace(line, "").trimEnd()
                cleaned.takeIf { it.isNotBlank() }
            }
            .joinToString("\n")
            .trim()
    }

    internal fun parseMegalobizSearchJson(rawBody: String): List<MegalobizSearchItem> {
        if (rawBody.isBlank()) return emptyList()
        val root = parseCompatJsonObject(rawBody.trim()) ?: return emptyList()
        val results = root.optJSONArray("results") ?: return emptyList()
        val out = mutableListOf<MegalobizSearchItem>()
        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val lrcUrl = obj.optString("lrc_url").trim()
            if (id.isBlank() && lrcUrl.isBlank()) continue
            val title = obj.optString("title").trim()
            val artist = obj.optString("artist").trim()
            val rawDuration = obj.optDouble("duration", 0.0)
            val durationSec = if (rawDuration > 0.0) {
                if (rawDuration > 1200.0) (rawDuration / 1000.0).toInt() else kotlin.math.round(rawDuration).toInt()
            } else 0
            val durationDiff = if (obj.has("duration_diff")) {
                kotlin.math.round(obj.optDouble("duration_diff", 0.0)).toInt()
            } else null
            val sync = if (obj.has("sync")) obj.optBoolean("sync", true) else true
            val apiScore = obj.optDouble("score", 0.0)
            val url = obj.optString("url").trim()
            out.add(
                MegalobizSearchItem(
                    id = id,
                    title = title,
                    artist = artist,
                    durationSec = durationSec,
                    durationDiff = durationDiff,
                    sync = sync,
                    apiScore = apiScore,
                    url = url,
                    lrcUrl = lrcUrl
                )
            )
        }
        return out
    }

    internal fun parseMegalobizLrcJson(rawBody: String): MegalobizLrcPayload? {
        if (rawBody.isBlank()) return null
        val root = parseCompatJsonObject(rawBody.trim()) ?: return null
        val container = if (root.has("lines") || root.has("lrc")) root else root.optJSONObject("data") ?: root

        val rawLrc = container.optString("lrc").trim()
        val metaArtist = container.optString("artist").trim()
            .ifBlank { extractLrcMetaTag(rawLrc, "ar") }
        val metaTitle = container.optString("title").trim()
            .ifBlank { extractLrcMetaTag(rawLrc, "ti") }
        val metaDurSec = container.optDouble("duration", 0.0).let { d ->
            if (d > 0.0) (if (d > 1200.0) (d / 1000.0).toInt() else kotlin.math.round(d).toInt()) else 0
        }.takeIf { it > 0 } ?: extractLrcLengthTagSec(rawLrc)

        val cleanLrc = if (rawLrc.isNotBlank()) stripMegalobizServiceTags(rawLrc) else ""
        val parsedFromLrc = if (cleanLrc.isNotBlank()) {
            stripCreditMetaLinesIfBodyExists(parseLrcLines(cleanLrc))
        } else emptyList()

        val linesArr = container.optJSONArray("lines")
        val parsedFromJsonLines = mutableListOf<LyricsLine>()
        val plainFromJsonLines = mutableListOf<String>()
        if (linesArr != null) {
            for (i in 0 until linesArr.length()) {
                val item = linesArr.optJSONObject(i) ?: continue
                val timeMs = when {
                    item.has("time_ms") -> item.optLong("time_ms", -1L)
                    item.has("timeMs") -> item.optLong("timeMs", -1L)
                    item.has("startTimeMs") -> item.optLong("startTimeMs", -1L)
                    else -> -1L
                }
                val rawLineText = item.optString("text").trim()
                val cleanedText = LRC_SERVICE_TAG_INLINE_REGEX.replace(rawLineText, "")
                    .let { LRC_TIMESTAMP_PREFIX_REGEX.replace(it, "") }
                    .trim()
                if (cleanedText.isBlank()) continue
                plainFromJsonLines.add(cleanedText)
                if (timeMs >= 0L) {
                    parsedFromJsonLines.add(LyricsLine(timeMs = timeMs, text = cleanedText))
                }
            }
        }
        val cleanedJsonLines = stripCreditMetaLinesIfBodyExists(parsedFromJsonLines.sortedBy { it.timeMs })

        val chosenLines = when {
            parsedFromLrc.any { it.words.isNotEmpty() } && parsedFromLrc.size >= MIN_SYNCED_LINES -> parsedFromLrc
            cleanedJsonLines.size >= MIN_SYNCED_LINES -> cleanedJsonLines
            parsedFromLrc.size >= MIN_SYNCED_LINES -> parsedFromLrc
            cleanedJsonLines.isNotEmpty() -> cleanedJsonLines
            else -> parsedFromLrc
        }

        val plainFallback = when {
            chosenLines.isNotEmpty() -> chosenLines.joinToString("\n") { it.text }
            plainFromJsonLines.isNotEmpty() -> plainFromJsonLines.joinToString("\n")
            cleanLrc.isNotBlank() -> cleanLrc
                .replace(Regex("""\[\d{1,3}:\d{2}(?:[.:]\d{1,3})?]"""), "")
                .lines()
                .map { it.trim() }
                .filter { it.isNotBlank() && !META_CREDIT_LINE_REGEX.containsMatchIn(it) }
                .joinToString("\n")
            else -> ""
        }

        if (chosenLines.isEmpty() && plainFallback.isBlank()) return null
        val finalCleanLrc = when {
            cleanLrc.isNotBlank() && chosenLines.isNotEmpty() && chosenLines === parsedFromLrc -> cleanLrc
            chosenLines.isNotEmpty() -> formatLinesAsLrc(chosenLines)
            else -> ""
        }

        return MegalobizLrcPayload(
            lines = chosenLines,
            cleanLrc = finalCleanLrc,
            plainLyrics = plainFallback,
            artist = metaArtist,
            title = metaTitle,
            durationSec = metaDurSec
        )
    }

    internal fun parseMegalobizSearchLinks(html: String): List<Pair<String, String>> {
        val anchorRegex = Regex(
            """<a\b[^>]*href\s*=\s*["']((?:https?://(?:www\.)?megalobiz\.com)?/lrc/maker/[^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val out = mutableListOf<Pair<String, String>>()
        val seen = hashSetOf<String>()
        anchorRegex.findAll(html).forEach { m ->
            val rawHref = m.groupValues[1].trim()
            val normalizedPath = rawHref.replace(
                Regex("""^https?://(?:www\.)?megalobiz\.com""", RegexOption.IGNORE_CASE),
                ""
            )
            val label = decodeHtmlEntities(m.groupValues[2].replace(Regex("""<[^>]+>"""), " "))
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (normalizedPath.isNotBlank() && label.isNotBlank() && seen.add(normalizedPath)) {
                out.add(normalizedPath to label)
            }
        }
        return out.take(10)
    }

    internal fun extractMegalobizLrc(html: String): String {
        val startMarkerRegex = Regex(
            """<div\b[^>]*(?:class\s*=\s*["'][^"']*lyrics_details[^"']*["']|id\s*=\s*["']lrc_\d+_details["'])[^>]*>""",
            RegexOption.IGNORE_CASE
        )
        val openDivRegex = Regex("""<div\b[^>]*>""", RegexOption.IGNORE_CASE)
        val closeDivRegex = Regex("""</div\s*>""", RegexOption.IGNORE_CASE)

        val lrcTimestampRegex = Regex("""\[\d{1,3}:\d{2}(?:[.:]\d{1,3})?]""")
        val startMatch = startMarkerRegex.find(html)
        if (startMatch != null) {
            val contentStart = startMatch.range.last + 1
            var cursor = contentStart
            var depth = 1
            var contentEnd = html.length
            while (cursor < html.length && depth > 0) {
                val nextOpen = openDivRegex.find(html, cursor)
                val nextClose = closeDivRegex.find(html, cursor)
                if (nextClose == null) break
                if (nextOpen != null && nextOpen.range.first < nextClose.range.first) {
                    depth++
                    cursor = nextOpen.range.last + 1
                } else {
                    depth--
                    if (depth == 0) {
                        contentEnd = nextClose.range.first
                    }
                    cursor = nextClose.range.last + 1
                }
            }
            if (contentEnd > contentStart) {
                val blockHtml = html.substring(contentStart, contentEnd)
                val plain = decodeHtmlEntities(
                    blockHtml
                        .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
                        .replace(Regex("""</(?:p|div|span|li)>""", RegexOption.IGNORE_CASE), "\n")
                        .replace(Regex("""<[^>]+>"""), "")
                )
                    .replace("\r\n", "\n")
                    .lines()
                    .map { it.trimEnd() }
                    .joinToString("\n")
                    .trim()
                if (lrcTimestampRegex.containsMatchIn(plain)) {
                    return plain
                }
            }
        }

        // Fallback: Megalobiz pages sometimes place LRC timestamps inside <span> elements
        val spanRegex = Regex("""<span\b[^>]*>(.*?)</span>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val spanChunks = spanRegex.findAll(html).mapNotNull { m ->
            val cleaned = decodeHtmlEntities(
                m.groupValues[1]
                    .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
                    .replace(Regex("""<[^>]+>"""), "")
            ).replace("\r\n", "\n").trim()
            cleaned.takeIf { lrcTimestampRegex.containsMatchIn(it) }
        }.toList()
        if (spanChunks.isNotEmpty()) {
            return spanChunks.joinToString("\n").trim()
        }
        return ""
    }

    private fun extractLrcMetaTag(lrcText: String, tag: String): String {
        val regex = Regex("""(?im)^\s*\[\s*${Regex.escape(tag)}\s*:\s*([^\]\r\n]+)\]""")
        return regex.find(lrcText)?.groupValues?.getOrNull(1)?.trim().orEmpty()
    }

    private fun extractLrcLengthTagSec(lrcText: String): Int {
        val m = Regex("""(?im)^\s*\[\s*length\s*:\s*(\d{1,3}):(\d{2})""").find(lrcText) ?: return 0
        val mins = m.groupValues[1].toIntOrNull() ?: return 0
        val secs = m.groupValues[2].toIntOrNull() ?: return 0
        return (mins * 60 + secs).coerceAtLeast(0)
    }

    private fun extractPlainLyricsFallback(rawBody: String): String {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("{")) {
            val json = parseCompatJsonObject(trimmed) ?: return ""
            val data = json.optJSONObject("data")
            val text = json.optString("plainLyrics").takeIf { it.isNotBlank() }
                ?: json.optString("lyrics").takeIf { it.isNotBlank() && !it.trim().startsWith("[") && !it.trim().startsWith("<") }
                ?: data?.optString("plainLyrics")?.takeIf { it.isNotBlank() }
                ?: data?.optString("lyrics")?.takeIf { it.isNotBlank() && !it.trim().startsWith("[") && !it.trim().startsWith("<") }
            if (!text.isNullOrBlank()) return text.trim()
        }
        return ""
    }

    private fun parseSyncedJsonArray(arr: CompatJsonArr): List<LyricsLine> {
        val out = mutableListOf<LyricsLine>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val timeMs = when {
                obj.has("startTimeMs") -> obj.optLong("startTimeMs", -1L)
                obj.has("start_ms") -> obj.optLong("start_ms", -1L)
                obj.has("timeMs") -> obj.optLong("timeMs", -1L)
                obj.has("time") -> {
                    val d = obj.optDouble("time", -1.0)
                    if (d < 0.0) -1L else if (d < 1000.0 && d != d.toLong().toDouble()) (d * 1000.0).toLong() else d.toLong()
                }
                obj.has("begin") -> parseTtmlTimestampMs(obj.optString("begin")) ?: -1L
                else -> -1L
            }
            if (timeMs < 0L) continue
            val text = obj.optString("text")
                .ifBlank { obj.optString("words") }
                .ifBlank { obj.optString("line") }
                .trim()
            if (text.isBlank()) continue
            val words = mutableListOf<LyricWord>()
            val wordArr = obj.optJSONArray("syllabus") ?: obj.optJSONArray("wordTimings")
            if (wordArr != null) {
                for (j in 0 until wordArr.length()) {
                    val wObj = wordArr.optJSONObject(j) ?: continue
                    val wText = wObj.optString("text")
                    val wTime = wObj.optLong("time", wObj.optLong("startTimeMs", timeMs)).coerceAtLeast(0L)
                    if (wText.trim().isNotEmpty()) {
                        words.add(LyricWord(startMs = wTime, text = wText))
                    }
                }
            }
            out.add(LyricsLine(timeMs = timeMs, text = text, words = words))
        }
        return out.sortedBy { it.timeMs }
    }

    internal fun parseUnisonTtml(rawBody: String): List<LyricsLine> {
        if (rawBody.isBlank()) return emptyList()
        var payload = rawBody.trim()
        if (payload.startsWith("[")) {
            val arr = parseCompatJsonArray(payload)
            if (arr != null) {
                val parsed = parseSyncedJsonArray(arr)
                if (parsed.isNotEmpty()) return parsed
            }
        }
        if (payload.startsWith("{")) {
            val json = parseCompatJsonObject(payload)
            if (json != null) {
                val dataObj = json.optJSONObject("data")
                val arr = json.optJSONArray("lyrics")
                    ?: json.optJSONArray("lines")
                    ?: dataObj?.optJSONArray("lyrics")
                    ?: dataObj?.optJSONArray("lines")
                if (arr != null) {
                    val parsedArr = parseSyncedJsonArray(arr)
                    if (parsedArr.isNotEmpty()) return parsedArr
                }
                val unwrapped = json.optString("ttml").takeIf { it.isNotBlank() }
                    ?: dataObj?.optString("ttml")?.takeIf { it.isNotBlank() }
                    ?: json.optString("syncedLyrics").takeIf { it.isNotBlank() }
                    ?: json.optString("lrc").takeIf { it.isNotBlank() }
                    ?: dataObj?.optString("lrc")?.takeIf { it.isNotBlank() }
                    ?: json.optString("lyrics").takeIf { it.isNotBlank() && !it.trim().startsWith("[{") }
                    ?: dataObj?.optString("lyrics")?.takeIf { it.isNotBlank() && !it.trim().startsWith("[{") }
                if (unwrapped != null) {
                    payload = unwrapped
                } else {
                    return emptyList()
                }
            }
        }

        if (!payload.contains("<p", ignoreCase = true) || !payload.contains("begin=", ignoreCase = true)) {
            return parseLrcLines(payload)
        }

        // 1. Try standard XML DOM parser first (handles namespaces, nested spans, background/translation annotations cleanly)
        parseTtmlViaXmlDom(payload)?.takeIf { it.isNotEmpty() }?.let { return it }

        // 2. Fallback to lightweight regex parser for non-well-formed HTML/TTML fragments
        val pRegex = Regex("""<p\b([^>]*)>(.*?)</p>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val spanRegex = Regex("""<span\b([^>]*)>(.*?)</span>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val beginAttrRegex = Regex("""\bbegin\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

        val out = mutableListOf<LyricsLine>()
        pRegex.findAll(payload).forEach { pMatch ->
            val pAttrs = pMatch.groupValues[1]
            val pBody = pMatch.groupValues[2]
            if (isSkippedTtmlRole(pAttrs)) return@forEach
            val pBeginMs = beginAttrRegex.find(pAttrs)?.groupValues?.getOrNull(1)?.let { parseTtmlTimestampMs(it) }
                ?: return@forEach

            val spanMatches = spanRegex.findAll(pBody).toList()
            val words = mutableListOf<LyricWord>()
            if (spanMatches.isNotEmpty()) {
                val textBuilder = StringBuilder()
                for (i in spanMatches.indices) {
                    val sm = spanMatches[i]
                    val sAttrs = sm.groupValues[1]
                    if (isSkippedTtmlRole(sAttrs)) continue
                    val sBegin = beginAttrRegex.find(sAttrs)?.groupValues?.getOrNull(1)?.let { parseTtmlTimestampMs(it) }
                    val rawInner = decodeHtmlEntities(sm.groupValues[2].replace(Regex("""<[^>]+>"""), ""))
                    if (rawInner.isEmpty() || sBegin == null) continue

                    val nextSpanStart = if (i + 1 < spanMatches.size) spanMatches[i + 1].range.first else pBody.length
                    val gapAfter = if (sm.range.last + 1 < nextSpanStart) {
                        decodeHtmlEntities(pBody.substring(sm.range.last + 1, nextSpanStart).replace(Regex("""<[^>]+>"""), ""))
                    } else ""
                    val trailingSpace = if (gapAfter.isNotEmpty() && gapAfter.all { it.isWhitespace() }) " " else ""
                    val chunk = rawInner + trailingSpace
                    words.add(LyricWord(startMs = sBegin, text = chunk))
                    textBuilder.append(chunk)
                }
                val cleanLine = textBuilder.toString().replace(Regex("""\s+"""), " ").trim()
                if (cleanLine.isNotEmpty()) {
                    out.add(LyricsLine(timeMs = pBeginMs, text = cleanLine, words = words))
                }
            } else {
                val plainLine = decodeHtmlEntities(pBody.replace(Regex("""<[^>]+>"""), " "))
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                if (plainLine.isNotEmpty()) {
                    out.add(LyricsLine(timeMs = pBeginMs, text = plainLine))
                }
            }
        }
        return out.sortedBy { it.timeMs }
    }

    private fun isSkippedTtmlRole(attrText: String): Boolean {
        return attrText.contains("x-translation", ignoreCase = true) ||
            attrText.contains("x-roman", ignoreCase = true)
    }

    private fun parseTtmlViaXmlDom(xmlPayload: String): List<LyricsLine>? {
        return runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            val builder = factory.newDocumentBuilder()
            val doc = builder.parse(InputSource(StringReader(xmlPayload.removePrefix("\uFEFF"))))
            val pNodes = doc.getElementsByTagName("p")
            val out = mutableListOf<LyricsLine>()

            for (i in 0 until pNodes.length) {
                val pElem = pNodes.item(i) as? Element ?: continue
                val role = pElem.getAttribute("ttm:role").ifBlank { pElem.getAttribute("role") }
                if (isSkippedTtmlRole(role)) continue
                val pBeginMs = parseTtmlTimestampMs(pElem.getAttribute("begin")) ?: continue

                val words = mutableListOf<LyricWord>()
                val lineBuilder = StringBuilder()

                fun collectNode(node: Node, activeSpanStartMs: Long?) {
                    when (node.nodeType) {
                        Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                            val raw = node.nodeValue.orEmpty().replace(Regex("""\s+"""), " ")
                            if (raw.isEmpty()) return
                            if (activeSpanStartMs != null) {
                                if (raw.trim().isNotEmpty()) {
                                    words.add(LyricWord(startMs = activeSpanStartMs, text = raw.trim()))
                                }
                                if (raw.startsWith(" ") && lineBuilder.isNotEmpty() && !lineBuilder.last().isWhitespace()) {
                                    lineBuilder.append(' ')
                                }
                                lineBuilder.append(raw.trimStart())
                            } else if (raw.isBlank()) {
                                if (lineBuilder.isNotEmpty() && !lineBuilder.last().isWhitespace()) {
                                    lineBuilder.append(' ')
                                }
                            } else {
                                if (lineBuilder.isNotEmpty() && !lineBuilder.last().isWhitespace() && !raw.first().isWhitespace()) {
                                    lineBuilder.append(' ')
                                }
                                lineBuilder.append(raw.trim())
                                if (raw.endsWith(" ")) lineBuilder.append(' ')
                            }
                        }
                        Node.ELEMENT_NODE -> {
                            val el = node as Element
                            val tag = el.tagName.substringAfter(':').lowercase(Locale.US)
                            val elRole = el.getAttribute("ttm:role").ifBlank { el.getAttribute("role") }
                            if (isSkippedTtmlRole(elRole)) return
                            if (tag == "br") {
                                if (lineBuilder.isNotEmpty() && !lineBuilder.last().isWhitespace()) {
                                    lineBuilder.append(' ')
                                }
                                return
                            }
                            val spanBegin = el.getAttribute("begin").takeIf { it.isNotBlank() }?.let { parseTtmlTimestampMs(it) }
                                ?: activeSpanStartMs
                            val children = el.childNodes
                            for (c in 0 until children.length) {
                                collectNode(children.item(c), spanBegin)
                            }
                        }
                    }
                }

                val children = pElem.childNodes
                for (c in 0 until children.length) {
                    collectNode(children.item(c), null)
                }

                val cleanLine = lineBuilder.toString().replace(Regex("""\s+"""), " ").trim()
                if (cleanLine.isNotEmpty()) {
                    out.add(LyricsLine(timeMs = pBeginMs, text = cleanLine, words = words))
                }
            }
            out.sortedBy { it.timeMs }
        }.getOrNull()
    }

    internal fun parseTtmlTimestampMs(raw: String): Long? {
        val cleaned = raw.trim()
        if (cleaned.isEmpty()) return null
        if (cleaned.endsWith("ms", ignoreCase = true)) {
            return cleaned.dropLast(2).toDoubleOrNull()?.toLong()?.coerceAtLeast(0L)
        }
        if (cleaned.endsWith("s", ignoreCase = true)) {
            return cleaned.dropLast(1).toDoubleOrNull()?.let { (it * 1000.0).toLong().coerceAtLeast(0L) }
        }
        val colonParts = cleaned.split(":")
        return when (colonParts.size) {
            1 -> cleaned.toDoubleOrNull()?.let { (it * 1000.0).toLong().coerceAtLeast(0L) }
            2 -> {
                val mins = colonParts[0].toLongOrNull() ?: return null
                val secs = colonParts[1].toDoubleOrNull() ?: return null
                ((mins * 60_000.0) + (secs * 1000.0)).toLong().coerceAtLeast(0L)
            }
            3 -> {
                val hrs = colonParts[0].toLongOrNull() ?: return null
                val mins = colonParts[1].toLongOrNull() ?: return null
                val secs = colonParts[2].toDoubleOrNull() ?: return null
                ((hrs * 3_600_000.0) + (mins * 60_000.0) + (secs * 1000.0)).toLong().coerceAtLeast(0L)
            }
            else -> null
        }
    }

    internal enum class MusixmatchMacroRejection {
        AUTH_OR_CAPTCHA,
        DECOY_LYRICS,
        DECOY_TRACK_MISMATCH
    }

    internal data class MusixmatchMacroParseResult(
        val candidate: LyricsCandidate?,
        val rejection: MusixmatchMacroRejection? = null,
        val detail: String? = null
    )

    internal fun stripTimecodesForDecoyCheck(rawText: String): String {
        return rawText
            .replace(Regex("""\[\d{1,3}:\d{2}(?:[.:]\d{1,3})?\]"""), " ")
            .replace(Regex("""<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>"""), " ")
            .replace(Regex("""\[(?:ar|ti|al|by|length|offset|re|ve|id)\s*:[^\]]*\]""", RegexOption.IGNORE_CASE), " ")
    }

    internal fun containsMusixmatchDecoyLyrics(rawOrTimedText: String): Boolean {
        if (rawOrTimedText.isBlank()) return false
        val stripped = stripTimecodesForDecoyCheck(rawOrTimedText)
        val normalized = stripped
            .lowercase(Locale.US)
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()
        if (normalized.isEmpty()) return false
        return MUSIXMATCH_DECOY_PHRASES.any { phrase -> normalized.contains(phrase) }
    }

    internal fun parseMusixmatchMacroResponse(
        rawJson: String,
        plan: LyricsQueryPlan,
        trackDurationSec: Int,
        @Suppress("UNUSED_PARAMETER") fallbackHyp: LyricsHypothesis
    ): LyricsCandidate? {
        return parseMusixmatchMacroDetailed(rawJson, plan, trackDurationSec).candidate
    }

    internal fun parseMusixmatchMacroDetailed(
        rawJson: String,
        plan: LyricsQueryPlan,
        trackDurationSec: Int
    ): MusixmatchMacroParseResult {
        val root = parseCompatJsonObject(rawJson) ?: return MusixmatchMacroParseResult(null)
        val outerHeader = root.optJSONObject("message")?.optJSONObject("header")
        val outerStatus = outerHeader?.optInt("status_code", 0) ?: 0
        val outerHint = outerHeader?.optString("hint")?.trim().orEmpty()
        if (outerStatus == 401 || outerStatus == 403 || outerHint.contains("captcha", ignoreCase = true)) {
            val code = if (outerStatus == 401 || outerStatus == 403) outerStatus else 403
            return MusixmatchMacroParseResult(null, MusixmatchMacroRejection.AUTH_OR_CAPTCHA, "HTTP $code")
        }

        val macroCalls = root.optJSONObject("message")
            ?.optJSONObject("body")
            ?.optJSONObject("macro_calls") ?: return MusixmatchMacroParseResult(null)

        fun hasAuthOrCaptchaHeader(callObj: CompatJsonObj?): Int? {
            val hdr = callObj?.optJSONObject("message")?.optJSONObject("header") ?: return null
            val sc = hdr.optInt("status_code", 0)
            val h = hdr.optString("hint").trim()
            return when {
                sc == 401 || sc == 403 -> sc
                h.contains("captcha", ignoreCase = true) -> 403
                else -> null
            }
        }

        val matcherCall = macroCalls.optJSONObject("track.matcher.get")
        val richsyncCall = macroCalls.optJSONObject("track.richsync.get")
        val subtitlesCall = macroCalls.optJSONObject("track.subtitles.get")
        val lyricsCall = macroCalls.optJSONObject("track.lyrics.get")

        val innerAuthCode = hasAuthOrCaptchaHeader(matcherCall)
            ?: hasAuthOrCaptchaHeader(richsyncCall)
            ?: hasAuthOrCaptchaHeader(subtitlesCall)
            ?: hasAuthOrCaptchaHeader(lyricsCall)

        // Extract all lyric payloads up front and hard-reject any known Musixmatch decoy text
        val richsyncBody = richsyncCall
            ?.optJSONObject("message")
            ?.optJSONObject("body")
            ?.optJSONObject("richsync")
            ?.optString("richsync_body")
            .orEmpty()
        val richLines = if (richsyncBody.isNotBlank()) {
            stripCreditMetaLinesIfBodyExists(parseMusixmatchRichsync(richsyncBody))
        } else {
            emptyList()
        }
        val richCombinedText = if (richLines.isNotEmpty()) {
            richLines.joinToString("\n") { it.text }
        } else {
            richsyncBody
        }
        if (containsMusixmatchDecoyLyrics(richCombinedText)) {
            return MusixmatchMacroParseResult(null, MusixmatchMacroRejection.DECOY_LYRICS, "приманка")
        }

        val subtitleList = subtitlesCall
            ?.optJSONObject("message")
            ?.optJSONObject("body")
            ?.optJSONArray("subtitle_list")
        val subtitleBodies = mutableListOf<String>()
        if (subtitleList != null) {
            for (i in 0 until subtitleList.length()) {
                val subBody = subtitleList.optJSONObject(i)
                    ?.optJSONObject("subtitle")
                    ?.optString("subtitle_body")
                    .orEmpty()
                if (subBody.isNotBlank()) {
                    if (containsMusixmatchDecoyLyrics(subBody)) {
                        return MusixmatchMacroParseResult(null, MusixmatchMacroRejection.DECOY_LYRICS, "приманка")
                    }
                    subtitleBodies.add(subBody)
                }
            }
        }

        val lyricsBody = lyricsCall
            ?.optJSONObject("message")
            ?.optJSONObject("body")
            ?.optJSONObject("lyrics")
            ?.optString("lyrics_body")
            .orEmpty()
        val cleanedPlain = lyricsBody
            .replace(Regex("""(?is)\*+\s*This Lyrics is NOT for Commercial use.*$"""), "")
            .replace("\r\n", "\n")
            .trim()
        if (containsMusixmatchDecoyLyrics(cleanedPlain) || containsMusixmatchDecoyLyrics(lyricsBody)) {
            return MusixmatchMacroParseResult(null, MusixmatchMacroRejection.DECOY_LYRICS, "приманка")
        }

        // Always read REAL track_name & artist_name from JSON response — NEVER substitute requested/fallback query
        val trackObj = matcherCall
            ?.optJSONObject("message")
            ?.optJSONObject("body")
            ?.optJSONObject("track")

        val candArtist = trackObj?.optString("artist_name")?.trim().orEmpty()
        val candTitle = trackObj?.optString("track_name")?.trim().orEmpty()
        val candDuration = trackObj?.optInt("track_length", 0)?.coerceAtLeast(0) ?: 0
        val trackId = trackObj?.optLong("track_id", 0L)?.takeIf { it > 0L } ?: (candArtist + candTitle).hashCode().toLong()

        val hasAnyLyricsPayload = richsyncBody.isNotBlank() || subtitleBodies.isNotEmpty() || cleanedPlain.isNotBlank()

        if (candArtist.isBlank() || candTitle.isBlank()) {
            return when {
                hasAnyLyricsPayload -> MusixmatchMacroParseResult(
                    candidate = null,
                    rejection = MusixmatchMacroRejection.DECOY_TRACK_MISMATCH,
                    detail = "приманка (пустой трек)"
                )
                innerAuthCode != null -> MusixmatchMacroParseResult(
                    candidate = null,
                    rejection = MusixmatchMacroRejection.AUTH_OR_CAPTCHA,
                    detail = "HTTP $innerAuthCode"
                )
                else -> MusixmatchMacroParseResult(null)
            }
        }

        val eval = evaluateCandidateWithSplitFallback(
            plan = plan,
            trackDurationSec = trackDurationSec,
            candidateArtist = candArtist,
            candidateTitle = candTitle,
            candidateDurationSec = candDuration,
            requireStrictNoDurationThresholds = candDuration == 0,
            maxDurationDiffSec = 20,
            allowUnknownArtistCombinedTitle = false
        )
        if (eval == null) {
            val queryMentionsNokia = plan.cleanArtist.contains("nokia", ignoreCase = true) ||
                plan.cleanTitle.contains("nokia", ignoreCase = true)
            val isNokiaDecoy = !queryMentionsNokia &&
                (candArtist.contains("nokia", ignoreCase = true) || candTitle.equals("nokia", ignoreCase = true))
            val isUnrelatedWithLyrics = hasAnyLyricsPayload &&
                plan.hypotheses.none { hyp ->
                    computeFieldSimilarity(hyp.title, candTitle) >= 0.45f ||
                        (hyp.artist.isNotBlank() && computeFieldSimilarity(hyp.artist, candArtist) >= 0.45f)
                }
            return if (isNokiaDecoy || isUnrelatedWithLyrics) {
                MusixmatchMacroParseResult(
                    candidate = null,
                    rejection = MusixmatchMacroRejection.DECOY_TRACK_MISMATCH,
                    detail = "приманка ($candArtist — $candTitle)"
                )
            } else {
                MusixmatchMacroParseResult(null)
            }
        }

        // 1. Word-synced richsync
        if (richLines.size >= MIN_SYNCED_LINES) {
            return MusixmatchMacroParseResult(
                candidate = LyricsCandidate(
                    id = "musixmatch_${trackId}_w",
                    source = "musixmatch",
                    artist = candArtist,
                    title = candTitle,
                    durationSec = candDuration,
                    synced = true,
                    syncedLyrics = formatLinesAsLrc(richLines),
                    plainLyrics = richLines.joinToString("\n") { it.text },
                    lines = richLines,
                    score = eval.score + 16f,
                    titleSimilarity = eval.titleSim,
                    artistSimilarity = eval.artistSim
                )
            )
        }

        // 2. Line-synced LRC subtitles
        for (subBody in subtitleBodies) {
            val subLines = stripCreditMetaLinesIfBodyExists(parseLrcLines(subBody))
            if (subLines.size >= MIN_SYNCED_LINES) {
                return MusixmatchMacroParseResult(
                    candidate = LyricsCandidate(
                        id = "musixmatch_${trackId}_s",
                        source = "musixmatch",
                        artist = candArtist,
                        title = candTitle,
                        durationSec = candDuration,
                        synced = true,
                        syncedLyrics = subBody,
                        plainLyrics = subLines.joinToString("\n") { it.text },
                        lines = subLines,
                        score = eval.score + 9f,
                        titleSimilarity = eval.titleSim,
                        artistSimilarity = eval.artistSim
                    )
                )
            }
        }

        // 3. Plain lyrics fallback
        if (cleanedPlain.length >= 24) {
            return MusixmatchMacroParseResult(
                candidate = LyricsCandidate(
                    id = "musixmatch_${trackId}_p",
                    source = "musixmatch",
                    artist = candArtist,
                    title = candTitle,
                    durationSec = candDuration,
                    synced = false,
                    syncedLyrics = "",
                    plainLyrics = cleanedPlain,
                    lines = emptyList(),
                    score = eval.score - 1f,
                    titleSimilarity = eval.titleSim,
                    artistSimilarity = eval.artistSim
                )
            )
        }

        if (innerAuthCode != null) {
            return MusixmatchMacroParseResult(
                candidate = null,
                rejection = MusixmatchMacroRejection.AUTH_OR_CAPTCHA,
                detail = "HTTP $innerAuthCode"
            )
        }
        return MusixmatchMacroParseResult(null)
    }

    internal fun parseMusixmatchRichsync(richsyncBody: String): List<LyricsLine> {
        val arr = parseCompatJsonArray(richsyncBody.trim()) ?: return emptyList()
        val out = mutableListOf<LyricsLine>()
        for (i in 0 until arr.length()) {
            val lineObj = arr.optJSONObject(i) ?: continue
            val tsSec = lineObj.optDouble("ts", -1.0)
            if (tsSec < 0.0) continue
            val lineStartMs = (tsSec * 1000.0).toLong().coerceAtLeast(0L)
            val segArr = lineObj.optJSONArray("l") ?: continue
            val words = mutableListOf<LyricWord>()
            val lineText = StringBuilder()
            for (j in 0 until segArr.length()) {
                val seg = segArr.optJSONObject(j) ?: continue
                val chunk = seg.optString("c")
                val offsetSec = seg.optDouble("o", 0.0).coerceAtLeast(0.0)
                lineText.append(chunk)
                if (chunk.trim().isNotEmpty()) {
                    words.add(
                        LyricWord(
                            startMs = (lineStartMs + (offsetSec * 1000.0).toLong()).coerceAtLeast(0L),
                            text = chunk
                        )
                    )
                }
            }
            val cleanText = lineText.toString().replace(Regex("""\s+"""), " ").trim()
            if (cleanText.isNotEmpty()) {
                out.add(LyricsLine(timeMs = lineStartMs, text = cleanText, words = words))
            }
        }
        return out.sortedBy { it.timeMs }
    }

    internal fun extractAzLyricsHtmlLyrics(html: String): String {
        val marker = "<!-- Usage of azlyrics.com content"
        val markerIdx = html.indexOf(marker, ignoreCase = true)
        if (markerIdx < 0) return ""
        val afterComment = html.indexOf("-->", markerIdx)
        if (afterComment < 0) return ""
        val start = afterComment + 3
        val closeDiv = html.indexOf("</div>", start, ignoreCase = true)
        if (closeDiv <= start) return ""
        val rawBlock = html.substring(start, closeDiv)
            .replace(Regex("""<br\s*/?>[ \t]*\r?\n?""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<[^>]+>"""), "")
        return decodeHtmlEntities(rawBlock)
            .replace("\r\n", "\n")
            .lines()
            .map { it.trim() }
            .joinToString("\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    internal fun computeInterludeBefore(
        lines: List<LyricsLine>,
        index: Int,
        minIntroMs: Long = 4_000L,
        minInterLineGapMs: Long = 5_000L
    ): LyricsInterlude? {
        if (index < 0 || index >= lines.size) return null
        val targetStart = lines[index].timeMs
        return if (index == 0) {
            if (targetStart >= minIntroMs) LyricsInterlude(startMs = 0L, endMs = targetStart) else null
        } else {
            val prevStart = lines[index - 1].timeMs
            val estimatedPrevEnd = prevStart + 2_200L
            if ((targetStart - prevStart) >= minInterLineGapMs && targetStart > estimatedPrevEnd) {
                LyricsInterlude(startMs = estimatedPrevEnd, endMs = targetStart)
            } else {
                null
            }
        }
    }

    private fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private val isAndroidJsonStub: Boolean by lazy {
        try {
            val probe = JSONObject("""{"k":1}""")
            !probe.has("k") || probe.optInt("k", 0) != 1
        } catch (_: Throwable) {
            true
        }
    }

    private interface CompatJsonObj {
        fun has(key: String): Boolean
        fun optString(key: String): String
        fun optInt(key: String, fallback: Int): Int
        fun optLong(key: String, fallback: Long): Long
        fun optDouble(key: String, fallback: Double): Double
        fun optBoolean(key: String, fallback: Boolean): Boolean
        fun optJSONObject(key: String): CompatJsonObj?
        fun optJSONArray(key: String): CompatJsonArr?
    }

    private interface CompatJsonArr {
        fun length(): Int
        fun optJSONObject(index: Int): CompatJsonObj?
    }

    private class NativeJsonObj(private val raw: JSONObject) : CompatJsonObj {
        override fun has(key: String) = raw.has(key)
        override fun optString(key: String): String = if (raw.isNull(key)) "" else raw.optString(key, "")
        override fun optInt(key: String, fallback: Int) = raw.optInt(key, fallback)
        override fun optLong(key: String, fallback: Long) = raw.optLong(key, fallback)
        override fun optDouble(key: String, fallback: Double) = raw.optDouble(key, fallback)
        override fun optBoolean(key: String, fallback: Boolean) = raw.optBoolean(key, fallback)
        override fun optJSONObject(key: String) = raw.optJSONObject(key)?.let { NativeJsonObj(it) }
        override fun optJSONArray(key: String) = raw.optJSONArray(key)?.let { NativeJsonArr(it) }
    }

    private class NativeJsonArr(private val raw: JSONArray) : CompatJsonArr {
        override fun length() = raw.length()
        override fun optJSONObject(index: Int) = raw.optJSONObject(index)?.let { NativeJsonObj(it) }
    }

    private class MapJsonObj(private val map: Map<*, *>) : CompatJsonObj {
        override fun has(key: String) = map.containsKey(key) && map[key] != null
        override fun optString(key: String) = (map[key] as? String) ?: (map[key]?.toString() ?: "")
        override fun optInt(key: String, fallback: Int) = (map[key] as? Number)?.toInt()
            ?: (map[key] as? String)?.trim()?.toIntOrNull() ?: fallback
        override fun optLong(key: String, fallback: Long) = (map[key] as? Number)?.toLong()
            ?: (map[key] as? String)?.trim()?.toLongOrNull() ?: fallback
        override fun optDouble(key: String, fallback: Double) = (map[key] as? Number)?.toDouble()
            ?: (map[key] as? String)?.trim()?.toDoubleOrNull() ?: fallback
        override fun optBoolean(key: String, fallback: Boolean): Boolean = when (val v = map[key]) {
            is Boolean -> v
            is Number -> v.toInt() != 0
            is String -> when (v.trim().lowercase(Locale.US)) {
                "true", "1" -> true
                "false", "0" -> false
                else -> fallback
            }
            else -> fallback
        }
        override fun optJSONObject(key: String) = (map[key] as? Map<*, *>)?.let { MapJsonObj(it) }
        override fun optJSONArray(key: String) = (map[key] as? List<*>)?.let { ListJsonArr(it) }
    }

    private class ListJsonArr(private val list: List<*>) : CompatJsonArr {
        override fun length() = list.size
        override fun optJSONObject(index: Int) = (list.getOrNull(index) as? Map<*, *>)?.let { MapJsonObj(it) }
    }

    private fun parseCompatJsonObject(raw: String): CompatJsonObj? {
        return if (!isAndroidJsonStub) {
            runCatching { NativeJsonObj(JSONObject(raw)) }.getOrNull()
        } else {
            (MiniJsonParser.parse(raw) as? Map<*, *>)?.let { MapJsonObj(it) }
        }
    }

    private fun parseCompatJsonArray(raw: String): CompatJsonArr? {
        return if (!isAndroidJsonStub) {
            runCatching { NativeJsonArr(JSONArray(raw)) }.getOrNull()
        } else {
            (MiniJsonParser.parse(raw) as? List<*>)?.let { ListJsonArr(it) }
        }
    }

    private object MiniJsonParser {
        fun parse(input: String): Any? {
            return runCatching {
                val p = Cursor(input.removePrefix("\uFEFF"))
                p.parseValue()
            }.getOrNull()
        }

        private class Cursor(private val s: String) {
            private var i = 0
            private fun skipWs() { while (i < s.length && s[i].isWhitespace()) i++ }

            fun parseValue(): Any? {
                skipWs()
                if (i >= s.length) return null
                return when (s[i]) {
                    '{' -> parseObject()
                    '[' -> parseArray()
                    '"' -> parseString()
                    't' -> if (s.startsWith("true", i)) { i += 4; true } else null
                    'f' -> if (s.startsWith("false", i)) { i += 5; false } else null
                    'n' -> if (s.startsWith("null", i)) { i += 4; null } else null
                    else -> parseNumber()
                }
            }

            private fun parseObject(): Map<String, Any?> {
                val out = LinkedHashMap<String, Any?>()
                i++ // '{'
                skipWs()
                if (i < s.length && s[i] == '}') { i++; return out }
                while (i < s.length) {
                    skipWs()
                    val key = parseString()
                    skipWs()
                    if (i < s.length && s[i] == ':') i++
                    out[key] = parseValue()
                    skipWs()
                    if (i < s.length && s[i] == ',') { i++; continue }
                    if (i < s.length && s[i] == '}') { i++; break }
                    break
                }
                return out
            }

            private fun parseArray(): List<Any?> {
                val out = mutableListOf<Any?>()
                i++ // '['
                skipWs()
                if (i < s.length && s[i] == ']') { i++; return out }
                while (i < s.length) {
                    out.add(parseValue())
                    skipWs()
                    if (i < s.length && s[i] == ',') { i++; continue }
                    if (i < s.length && s[i] == ']') { i++; break }
                    break
                }
                return out
            }

            private fun parseString(): String {
                if (i >= s.length || s[i] != '"') return ""
                i++
                val sb = StringBuilder()
                while (i < s.length) {
                    val ch = s[i++]
                    when (ch) {
                        '"' -> return sb.toString()
                        '\\' -> if (i < s.length) {
                            when (val esc = s[i++]) {
                                '"', '\\', '/' -> sb.append(esc)
                                'b' -> sb.append('\b')
                                'f' -> sb.append('\u000C')
                                'n' -> sb.append('\n')
                                'r' -> sb.append('\r')
                                't' -> sb.append('\t')
                                'u' -> if (i + 4 <= s.length) {
                                    s.substring(i, i + 4).toIntOrNull(16)?.let { sb.append(it.toChar()) }
                                    i += 4
                                }
                                else -> sb.append(esc)
                            }
                        }
                        else -> sb.append(ch)
                    }
                }
                return sb.toString()
            }

            private fun parseNumber(): Number? {
                val start = i
                while (i < s.length && s[i] in "-0123456789.eE+") i++
                val token = s.substring(start, i)
                return if ('.' in token || 'e' in token || 'E' in token) {
                    token.toDoubleOrNull()
                } else {
                    token.toLongOrNull() ?: token.toDoubleOrNull()
                }
            }
        }
    }
}
