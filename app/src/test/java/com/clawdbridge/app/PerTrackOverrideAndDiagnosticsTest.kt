package com.clawdbridge.app

import com.clawdbridge.app.lyrics.ALL_REGISTERED_LYRICS_PROVIDERS
import com.clawdbridge.app.lyrics.LyricsCandidate
import com.clawdbridge.app.lyrics.LyricsDiagnosticStatus
import com.clawdbridge.app.lyrics.LyricsLine
import com.clawdbridge.app.lyrics.LyricsProviderDiagnosticEntry
import com.clawdbridge.app.lyrics.LyricsProvidersDiagnosticReport
import com.clawdbridge.app.lyrics.LyricsSyncMode
import com.clawdbridge.app.lyrics.classifyLyricsDiagnosticOutcome
import com.clawdbridge.app.state.BackgroundStyle
import com.clawdbridge.app.state.LyricsAnimationStyle
import com.clawdbridge.app.state.LyricsBlurLevel
import com.clawdbridge.app.state.LyricsColorMode
import com.clawdbridge.app.state.LyricsGlowLevel
import com.clawdbridge.app.state.LyricsReadabilityGuard
import com.clawdbridge.app.state.LyricsTextAlign
import com.clawdbridge.app.state.LyricsTextSize
import com.clawdbridge.app.state.PlayerAccentSource
import com.clawdbridge.app.state.PlayerBackgroundMode
import com.clawdbridge.app.state.PlayerCoverStyle
import com.clawdbridge.app.state.PlayerStyleConfig
import com.clawdbridge.app.state.PlayerTitleAlignment
import com.clawdbridge.app.state.TrackId
import com.clawdbridge.app.state.TrackOverride
import com.clawdbridge.app.state.TrackOverrideJsonCodec
import com.clawdbridge.app.state.TrackOverrideRepository
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Properties

class PerTrackOverrideAndDiagnosticsTest {

    /**
     * Pure-JVM TrackOverrideJsonCodec so TrackOverrideRepository file persistence,
     * atomic rename, reload, and LRU/oldest eviction are verified on real disk
     * without requiring android.jar's unmocked org.json stubs.
     */
    private class JvmTestTrackOverrideCodec : TrackOverrideJsonCodec {
        override fun encode(entries: Map<String, TrackOverride>): String {
            val sb = StringBuilder()
            entries.forEach { (key, ov) ->
                val props = Properties()
                ov.backgroundStyle?.let { props["backgroundStyle"] = it.id }
                ov.playerBgMode?.let { props["playerBgMode"] = it.id }
                ov.backgroundVibrancyFloat?.let { props["backgroundVibrancyFloat"] = it.toString() }
                ov.dynamicBackgroundEnabled?.let { props["dynamicBackgroundEnabled"] = it.toString() }
                ov.motionArtEnabled?.let { props["motionArtEnabled"] = it.toString() }
                ov.coverStyle?.let { props["coverStyle"] = it.id }
                ov.titleAlignment?.let { props["titleAlignment"] = it.id }
                ov.accentSource?.let { props["accentSource"] = it.id }
                ov.swipeCoverToSkip?.let { props["swipeCoverToSkip"] = it.toString() }
                ov.wavySeekbarEnabled?.let { props["wavySeekbarEnabled"] = it.toString() }
                ov.lyricsColorMode?.let { props["lyricsColorMode"] = it.id }
                ov.lyricsAnimationStyle?.let { props["lyricsAnimationStyle"] = it.id }
                ov.lyricsGlowLevel?.let { props["lyricsGlowLevel"] = it.id }
                ov.lyricsBlurLevel?.let { props["lyricsBlurLevel"] = it.id }
                ov.lyricsTextSize?.let { props["lyricsTextSize"] = it.id }
                ov.lyricsTextAlign?.let { props["lyricsTextAlign"] = it.id }
                ov.syncOffsetMs?.let { props["syncOffsetMs"] = it.toString() }
                ov.preferredLyricsProvider?.let { props["preferredLyricsProvider"] = it }
                ov.selectedCandidateKey?.let { props["selectedCandidateKey"] = it }
                if (ov.displayLabel.isNotBlank()) props["displayLabel"] = ov.displayLabel
                props["updatedAtMs"] = ov.updatedAtMs.toString()

                val encodedPairs = props.stringPropertyNames().sorted().joinToString("|") { k ->
                    "$k=${props.getProperty(k).replace("\n", " ").replace("|", "/")}"
                }
                sb.append(key).append('\t').append(encodedPairs).append('\n')
            }
            return sb.toString()
        }

        override fun decode(jsonText: String): Map<String, TrackOverride> {
            val out = LinkedHashMap<String, TrackOverride>()
            jsonText.lineSequence().forEach { line ->
                if (line.isBlank()) return@forEach
                val tab = line.indexOf('\t')
                if (tab <= 0) return@forEach
                val key = line.substring(0, tab)
                val map = mutableMapOf<String, String>()
                line.substring(tab + 1).split('|').forEach { pair ->
                    val eq = pair.indexOf('=')
                    if (eq > 0) map[pair.substring(0, eq)] = pair.substring(eq + 1)
                }
                val ov = TrackOverride(
                    backgroundStyle = map["backgroundStyle"]?.let { BackgroundStyle.fromId(it) },
                    playerBgMode = map["playerBgMode"]?.let { PlayerBackgroundMode.fromId(it) },
                    backgroundVibrancyFloat = map["backgroundVibrancyFloat"]?.toFloatOrNull(),
                    dynamicBackgroundEnabled = map["dynamicBackgroundEnabled"]?.toBooleanStrictOrNull(),
                    motionArtEnabled = map["motionArtEnabled"]?.toBooleanStrictOrNull(),
                    coverStyle = map["coverStyle"]?.let { PlayerCoverStyle.fromId(it) },
                    titleAlignment = map["titleAlignment"]?.let { PlayerTitleAlignment.fromId(it) },
                    accentSource = map["accentSource"]?.let { PlayerAccentSource.fromId(it) },
                    swipeCoverToSkip = map["swipeCoverToSkip"]?.toBooleanStrictOrNull(),
                    wavySeekbarEnabled = map["wavySeekbarEnabled"]?.toBooleanStrictOrNull(),
                    lyricsColorMode = map["lyricsColorMode"]?.let { LyricsColorMode.fromId(it) },
                    lyricsAnimationStyle = map["lyricsAnimationStyle"]?.let { LyricsAnimationStyle.fromId(it) },
                    lyricsGlowLevel = map["lyricsGlowLevel"]?.let { LyricsGlowLevel.fromId(it) },
                    lyricsBlurLevel = map["lyricsBlurLevel"]?.let { LyricsBlurLevel.fromId(it) },
                    lyricsTextSize = map["lyricsTextSize"]?.let { LyricsTextSize.fromId(it) },
                    lyricsTextAlign = map["lyricsTextAlign"]?.let { LyricsTextAlign.fromId(it) },
                    syncOffsetMs = map["syncOffsetMs"]?.toIntOrNull(),
                    preferredLyricsProvider = map["preferredLyricsProvider"],
                    selectedCandidateKey = map["selectedCandidateKey"],
                    displayLabel = map["displayLabel"].orEmpty(),
                    updatedAtMs = map["updatedAtMs"]?.toLongOrNull() ?: 0L
                )
                if (!ov.isEffectivelyEmpty()) {
                    out[key] = ov
                }
            }
            return out
        }
    }

    @Test
    fun `TrackId normalizes punctuation, whitespace, Cyrillic yo, and YouTube Topic suffix`() {
        val a = TrackId.from("Мёд - Topic", "  Тёплый   вечер!! ")
        val b = TrackId.from("мед", "Теплый вечер")
        assertNotNull(a)
        assertEquals(a, b)
        assertEquals("мед|теплый вечер", a?.key)
    }

    @Test
    fun `TrackId splits Artist - Title for SoundCloud and YouTube single-field titles`() {
        val youtube = TrackId.from(rawArtist = "", rawTitle = "The Weeknd - Blinding Lights (Official Audio)")
        val spotify = TrackId.from(rawArtist = "The Weeknd", rawTitle = "Blinding Lights")
        assertNotNull(youtube)
        assertEquals(spotify?.key, youtube?.key)
        assertEquals("the weeknd|blinding lights", youtube?.key)
    }

    @Test
    fun `TrackId preserves version modifiers so slowed, sped up, nightcore, remix, live, acoustic never collide`() {
        val original = TrackId.from("Daft Punk", "Get Lucky")!!
        val slowed = TrackId.from("Daft Punk", "Get Lucky (Slowed + Reverb)")!!
        val spedUp = TrackId.from("Daft Punk", "Get Lucky - Sped Up")!!
        val nightcore = TrackId.from("Daft Punk", "Get Lucky [Nightcore]")!!
        val remix = TrackId.from("Daft Punk", "Get Lucky (DJ Remix)")!!
        val live = TrackId.from("Daft Punk", "Get Lucky (Live at Coachella)")!!
        val acoustic = TrackId.from("Daft Punk", "Get Lucky (Acoustic)")!!

        val keys = setOf(
            original.key,
            slowed.key,
            spedUp.key,
            nightcore.key,
            remix.key,
            live.key,
            acoustic.key
        )
        assertEquals(7, keys.size)
        assertTrue(slowed.versionModifiers.containsAll(setOf("slowed", "reverb")))
        assertTrue(spedUp.versionModifiers.contains("sped_up"))
        assertTrue(nightcore.versionModifiers.contains("nightcore"))
        assertTrue(remix.versionModifiers.contains("remix"))
        assertTrue(live.versionModifiers.contains("live"))
        assertTrue(acoustic.versionModifiers.contains("acoustic"))
    }

    @Test
    fun `TrackOverride priority merges on top of global PlayerStyleConfig without mutating unrelated fields`() {
        val global = PlayerStyleConfig(
            coverStyle = PlayerCoverStyle.CARD,
            lyricsAnimationStyle = LyricsAnimationStyle.KARAOKE_BEAM,
            lyricsTextSize = LyricsTextSize.NORMAL,
            lyricsReadabilityGuard = LyricsReadabilityGuard.AUTO
        )
        val override = TrackOverride(
            coverStyle = PlayerCoverStyle.WIDE,
            lyricsAnimationStyle = LyricsAnimationStyle.WORD_BY_WORD,
            lyricsReadabilityGuard = LyricsReadabilityGuard.OFF,
            syncOffsetMs = -250
        )

        val effective = override.applyToPlayerStyleConfig(global)
        assertEquals(PlayerCoverStyle.WIDE, effective.coverStyle)
        assertEquals(LyricsAnimationStyle.WORD_BY_WORD, effective.lyricsAnimationStyle)
        assertEquals(LyricsReadabilityGuard.OFF, effective.lyricsReadabilityGuard)
        assertFalse(effective.lyricsAdaptiveContrastEnabled)
        assertEquals(LyricsTextSize.NORMAL, effective.lyricsTextSize)

        val next = effective.copy(lyricsGlowLevel = LyricsGlowLevel.BRIGHT, lyricsTextAlign = LyricsTextAlign.CENTER)
        val diffed = override.withPlayerStyleDiff(effective, next)
        assertEquals(LyricsGlowLevel.BRIGHT, diffed.lyricsGlowLevel)
        assertEquals(LyricsTextAlign.CENTER, diffed.lyricsTextAlign)
        assertEquals(-250, diffed.syncOffsetMs)
    }

    @Test
    fun `TrackOverrideRepository persists atomically across reload and evicts oldest beyond maxEntries`() {
        val tempDir = Files.createTempDirectory("track_override_test").toFile()
        try {
            var now = 1000L
            val repo = TrackOverrideRepository(
                storageDir = tempDir,
                maxEntries = 3,
                ioDispatcher = Dispatchers.Unconfined,
                jsonCodec = JvmTestTrackOverrideCodec(),
                clockMs = {
                    now += 10L
                    now
                }
            )
            val id1 = TrackId.from("Artist 1", "Song 1")!!
            val id2 = TrackId.from("Artist 2", "Song 2")!!
            val id3 = TrackId.from("Artist 3", "Song 3")!!
            val id4 = TrackId.from("Artist 4", "Song 4")!!

            repo.update(id1, persistAsync = false) { it.copy(syncOffsetMs = 100) }
            repo.update(id2, persistAsync = false) { it.copy(backgroundStyle = BackgroundStyle.PURE_BLACK) }
            repo.update(id3, persistAsync = false) { it.copy(lyricsBlurLevel = LyricsBlurLevel.STRONG) }
            // Touch id1 so id2 becomes oldest
            repo.update(id1, persistAsync = false) { it.copy(syncOffsetMs = 200) }
            // Insert id4 -> should evict id2 (oldest updatedAtMs)
            repo.update(id4, persistAsync = false) { it.copy(preferredLyricsProvider = "lrclib") }

            assertEquals(3, repo.count())
            assertNull(repo.get(id2))
            assertEquals(200, repo.get(id1)?.syncOffsetMs)
            assertEquals("lrclib", repo.get(id4)?.preferredLyricsProvider)

            val tempFile = File(tempDir, TrackOverrideRepository.TEMP_FILE_NAME)
            val targetFile = File(tempDir, TrackOverrideRepository.FILE_NAME)
            assertFalse("Atomic temp file must be moved/cleaned up", tempFile.exists())
            assertTrue(targetFile.exists())

            val reloadedRepo = TrackOverrideRepository(
                storageDir = tempDir,
                maxEntries = 5000,
                ioDispatcher = Dispatchers.Unconfined,
                jsonCodec = JvmTestTrackOverrideCodec()
            )
            reloadedRepo.loadFromDisk()
            assertEquals(3, reloadedRepo.count())
            assertEquals(200, reloadedRepo.get(id1)?.syncOffsetMs)
            assertEquals(LyricsBlurLevel.STRONG, reloadedRepo.get(id3)?.lyricsBlurLevel)
            assertEquals("lrclib", reloadedRepo.get(id4)?.preferredLyricsProvider)

            // Nulling all override fields auto-cleans entry
            reloadedRepo.update(id1, persistAsync = false) { it.copy(syncOffsetMs = null) }
            assertNull(reloadedRepo.get(id1))
            assertEquals(2, reloadedRepo.count())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `ALL_REGISTERED_LYRICS_PROVIDERS lists all 11 expected providers and diagnostic classifier handles all statuses`() {
        val ids = ALL_REGISTERED_LYRICS_PROVIDERS.map { it.id }.toSet()
        assertEquals(
            setOf(
                "lrclib", "lyricsplus", "betterlyrics", "unison",
                "megalobiz", "kugou", "netease", "musixmatch",
                "azlyrics", "genius", "lyrics_ovh"
            ),
            ids
        )

        val syncedOutcome = classifyLyricsDiagnosticOutcome(
            candidates = listOf(
                LyricsCandidate(
                    id = "c1",
                    source = "lrclib",
                    artist = "The Weeknd",
                    title = "Blinding Lights",
                    durationSec = 200,
                    synced = true,
                    syncedLyrics = "[00:01.00]Yeah\n[00:02.00]I been tryna call",
                    plainLyrics = "Yeah\nI been tryna call",
                    lines = listOf(
                        LyricsLine(1000L, "Yeah"),
                        LyricsLine(2000L, "I been tryna call")
                    ),
                    score = 100f,
                    titleSimilarity = 1.0f,
                    artistSimilarity = 1.0f
                )
            ),
            httpCodes = listOf(200)
        )
        assertEquals(LyricsDiagnosticStatus.SYNCED, syncedOutcome.status)
        assertEquals(2, syncedOutcome.syncedLinesCount)
        assertTrue(syncedOutcome.statusDetail.contains("2 стр."))

        val plainOutcome = classifyLyricsDiagnosticOutcome(
            candidates = listOf(
                LyricsCandidate(
                    id = "c2",
                    source = "genius",
                    artist = "The Weeknd",
                    title = "Blinding Lights",
                    durationSec = 0,
                    synced = false,
                    syncedLyrics = "",
                    plainLyrics = "Some lyrics text",
                    lines = emptyList(),
                    score = 60f,
                    titleSimilarity = 1.0f,
                    artistSimilarity = 1.0f
                )
            ),
            httpCodes = listOf(200)
        )
        assertEquals(LyricsDiagnosticStatus.PLAIN, plainOutcome.status)

        val notFound = classifyLyricsDiagnosticOutcome(emptyList(), listOf(200))
        assertEquals(LyricsDiagnosticStatus.NOT_FOUND, notFound.status)

        val rateLimited = classifyLyricsDiagnosticOutcome(emptyList(), listOf(429))
        assertEquals(LyricsDiagnosticStatus.RATE_LIMITED, rateLimited.status)
        assertEquals(429, rateLimited.httpCode)

        val blocked = classifyLyricsDiagnosticOutcome(emptyList(), listOf(200), hadBlockSignal = true)
        assertEquals(LyricsDiagnosticStatus.BLOCKED, blocked.status)

        val antibot401 = classifyLyricsDiagnosticOutcome(
            candidates = emptyList(),
            httpCodes = listOf(401),
            hadBlockSignal = true,
            hadAntibotSignal = true,
            antibotDetail = "HTTP 401"
        )
        assertEquals(LyricsDiagnosticStatus.UNAVAILABLE_ANTIBOT, antibot401.status)
        assertEquals("Недоступен / Антибот (HTTP 401)", antibot401.statusDetail)
        assertEquals(401, antibot401.httpCode)

        val antibotDecoy = classifyLyricsDiagnosticOutcome(
            candidates = emptyList(),
            httpCodes = listOf(200),
            hadAntibotSignal = true,
            antibotDetail = "нулевой токен"
        )
        assertEquals(LyricsDiagnosticStatus.UNAVAILABLE_ANTIBOT, antibotDecoy.status)
        assertEquals("Недоступен / Антибот (нулевой токен)", antibotDecoy.statusDetail)
        assertEquals(200, antibotDecoy.httpCode)

        val dead = classifyLyricsDiagnosticOutcome(emptyList(), listOf(410))
        assertEquals(LyricsDiagnosticStatus.DEAD_OR_MISSING, dead.status)
        assertEquals(410, dead.httpCode)

        val timeout = classifyLyricsDiagnosticOutcome(emptyList(), emptyList(), timedOutFuture = true)
        assertEquals(LyricsDiagnosticStatus.NETWORK_ERROR, timeout.status)

        val report = LyricsProvidersDiagnosticReport(
            artist = "The Weeknd",
            title = "Blinding Lights",
            ignoreCooldown = true,
            checkedAtMs = 1700000000000L,
            totalDurationMs = 842L,
            entries = listOf(
                LyricsProviderDiagnosticEntry(
                    providerId = "lrclib",
                    providerName = "LRCLIB",
                    status = LyricsDiagnosticStatus.SYNCED,
                    statusDetail = "Синхр. текст (42 стр.)",
                    httpCode = 200,
                    latencyMs = 215L,
                    syncedLinesCount = 42,
                    wasInCooldown = true,
                    cooldownUntilLabel = "12:34:56"
                ),
                LyricsProviderDiagnosticEntry(
                    providerId = "azlyrics",
                    providerName = "AZLyrics",
                    status = LyricsDiagnosticStatus.BLOCKED,
                    statusDetail = "Блок (HTTP 403)",
                    httpCode = 403,
                    latencyMs = 410L,
                    wasInCooldown = false
                ),
                LyricsProviderDiagnosticEntry(
                    providerId = "musixmatch",
                    providerName = "Musixmatch",
                    status = LyricsDiagnosticStatus.UNAVAILABLE_ANTIBOT,
                    statusDetail = "Недоступен / Антибот (нулевой токен)",
                    httpCode = 200,
                    latencyMs = 180L,
                    wasInCooldown = false
                )
            )
        )
        val summary = report.formatSummaryText()
        assertTrue(summary.contains("LRCLIB: Синхр. текст (42 стр.) | HTTP 200 | 215 мс [был в паузе до 12:34:56]"))
        assertTrue(summary.contains("AZLyrics: Блок (HTTP 403) | HTTP 403 | 410 мс"))
        assertTrue(summary.contains("Musixmatch: Недоступен / Антибот (нулевой токен) | HTTP 200 | 180 мс"))
        assertTrue(summary.contains("блок/лимит 2"))
        val compact = report.formatCompactReportSection()
        assertTrue(compact.contains("ignoreCooldown=true"))
        assertNotEquals(0, compact.length)
    }
}
