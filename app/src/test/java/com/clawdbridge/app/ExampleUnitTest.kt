package com.clawdbridge.app

import com.clawdbridge.app.filter.AppFilterManager
import com.clawdbridge.app.model.NowPlayingData
import com.clawdbridge.app.plugin.ParsedSource
import com.clawdbridge.app.plugin.PluginDownloader
import com.clawdbridge.app.plugin.RemotePluginFile
import com.clawdbridge.app.server.LocalHttpServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `verify NowPlayingData JSON format when playing matches specification`() {
        val sample = NowPlayingData(
            hasMedia = true,
            player = "com.soundcloud.android",
            artist = "Juice WRLD",
            title = "Lean Wit Me",
            album = "Goodbye & Good Riddance",
            positionMs = 24350L,
            durationMs = 175000L,
            positionSec = 24.35,
            playbackSpeed = 1.25f,
            isPlaying = true,
            positionKnown = true,
            accentColorHex = "#FF6D7A",
            accentColorsHex = listOf("#FF6D7A", "#FFAF7B", "#8B5CF6"),
            hasArtwork = true,
            timestamp = 1730868200123L
        )

        val jsonString = sample.toJsonString()

        assertTrue(jsonString.contains(""""has_media":true"""))
        assertTrue(jsonString.contains(""""player":"com.soundcloud.android""""))
        assertTrue(jsonString.contains(""""artist":"Juice WRLD""""))
        assertTrue(jsonString.contains(""""title":"Lean Wit Me""""))
        assertTrue(jsonString.contains(""""album":"Goodbye & Good Riddance""""))
        assertTrue(jsonString.contains(""""position_ms":24350"""))
        assertTrue(jsonString.contains(""""duration_ms":175000"""))
        assertTrue(jsonString.contains(""""position_sec":24.35"""))
        assertTrue(jsonString.contains(""""playback_speed":1.25"""))
        assertTrue(jsonString.contains(""""is_playing":true"""))
        assertTrue(jsonString.contains(""""position_known":true"""))
        assertTrue(jsonString.contains(""""accent_color":"#FF6D7A""""))
        assertTrue(jsonString.contains(""""accent_colors":["#FF6D7A","#FFAF7B","#8B5CF6"]"""))
        assertTrue(jsonString.contains(""""has_artwork":true"""))
        assertTrue(jsonString.contains(""""timestamp":1730868200123"""))

        val backupJsonString = sample.toBackupJsonString(512)
        assertTrue("Backup JSON must be <= 512 bytes", backupJsonString.toByteArray(Charsets.UTF_8).size <= 512)
    }

    @Test
    fun `verify NowPlayingData JSON format when idle or paused`() {
        val idle = NowPlayingData(hasMedia = false, isPlaying = false)
        val jsonString = idle.toJsonString()

        assertEquals("""{"has_media":false,"is_playing":false}""", jsonString)
        assertFalse(jsonString.contains("artist"))
        assertFalse(jsonString.contains("position_ms"))
    }

    @Test
    fun `verify backup JSON size limitation truncates long artist and title`() {
        val veryLongTitle = "A".repeat(500)
        val veryLongArtist = "B".repeat(500)
        val longData = NowPlayingData(
            hasMedia = true,
            player = "com.spotify.music",
            artist = veryLongArtist,
            title = veryLongTitle,
            album = "C".repeat(500),
            positionMs = 12000L,
            durationMs = 60000L,
            positionSec = 12.0,
            isPlaying = true,
            positionKnown = true,
            timestamp = 1730868200000L
        )

        val backup = longData.toBackupJsonString(512)
        assertTrue("Backup string length in bytes must be <= 512", backup.toByteArray(Charsets.UTF_8).size <= 512)
        assertTrue(backup.contains(""""has_media":true"""))
        assertTrue(backup.contains(""""is_playing":true"""))
    }

    @Test
    fun `verify JSON escaping handles quotes and newlines`() {
        val dataWithQuotes = NowPlayingData(
            hasMedia = true,
            player = "com.test",
            artist = "Artist with \"Quotes\"",
            title = "Title\nNewline",
            isPlaying = true
        )
        val json = dataWithQuotes.toJsonString()
        assertTrue(json.contains("""Artist with \"Quotes\""""))
        assertTrue(json.contains("""Title\nNewline"""))
    }

    @Test
    fun `verify PluginDownloader prioritizes latest clawd plugin and filters readme`() {
        val files = listOf(
            RemotePluginFile("README.md", "https://example.com/README.md", 100),
            RemotePluginFile("clawd v3.3.plugin", "https://example.com/3.3", 5000),
            RemotePluginFile("clawd v3.4.plugin", "https://example.com/3.4", 5200),
            RemotePluginFile("other_tool.py", "https://example.com/other.py", 1200)
        )
        val sorted = PluginDownloader.sortAndFilterPlugins(files)
        assertEquals(3, sorted.size)
        assertEquals("clawd v3.4.plugin", sorted.first().name)
    }

    @Test
    fun `verify PluginDownloader sanitizes unsafe filenames and converts py to plugin`() {
        assertEquals("clawd v3.4.plugin", PluginDownloader.sanitizeFileName("public/clawd v3.4.plugin"))
        assertEquals("test_file.plugin", PluginDownloader.sanitizeFileName("../test:file.plugin"))

        assertEquals("clawd_v3_4.plugin", PluginDownloader.resolveTargetFileName("clawd_v3_4.py", true))
        assertEquals("clawd_v3_4.py", PluginDownloader.resolveTargetFileName("clawd_v3_4.py", false))
        assertEquals("clawd_v3_4.plugin", PluginDownloader.resolveTargetFileName("clawd_v3_4.plugin", true))
    }

    @Test
    fun `verify PluginDownloader parses tree blob repo and direct urls`() {
        val tree = PluginDownloader.parseSourceUrl("https://github.com/tsobbb/Clawd-plugin/tree/main/public/")
        assertEquals(ParsedSource.GitHubDirectory("tsobbb", "Clawd-plugin", "main", "public"), tree)

        val blob = PluginDownloader.parseSourceUrl("https://github.com/tsobbb/Clawd-plugin/blob/main/public/clawd.plugin")
        assertEquals(ParsedSource.GitHubSingleFile("tsobbb", "Clawd-plugin", "main", "public/clawd.plugin"), blob)

        val root = PluginDownloader.parseSourceUrl("https://github.com/tsobbb/Clawd-plugin")
        assertEquals(ParsedSource.GitHubDirectory("tsobbb", "Clawd-plugin", null, ""), root)

        val direct = PluginDownloader.parseSourceUrl("https://raw.githubusercontent.com/tsobbb/Clawd-plugin/main/public/clawd.plugin")
        assertTrue(direct is ParsedSource.DirectUrl)
        assertEquals("clawd.plugin", (direct as ParsedSource.DirectUrl).fileName)
    }

    @Test
    fun `verify PluginDownloader picks latest underscore py plugin over bridge and kt files`() {
        val screenshotFiles = listOf(
            RemotePluginFile("ClawdBridgeService.kt", "https://example.com/ClawdBridgeService.kt", 3000),
            RemotePluginFile("clawd_bridge.py", "https://example.com/clawd_bridge.py", 4000),
            RemotePluginFile("clawd_v3_4.py", "https://example.com/clawd_v3_4.py", 5000)
        )
        val sortedScreenshot = PluginDownloader.sortAndFilterPlugins(screenshotFiles)
        assertEquals("clawd_v3_4.py", sortedScreenshot.first().name)
        assertEquals("ClawdBridgeService.kt", sortedScreenshot.last().name)

        val newerVersions = screenshotFiles + listOf(
            RemotePluginFile("clawd_v3_5.py", "https://example.com/clawd_v3_5.py", 5100),
            RemotePluginFile("clawd_v3_10.py", "https://example.com/clawd_v3_10.py", 5200)
        )
        val sortedNewer = PluginDownloader.sortAndFilterPlugins(newerVersions)
        assertEquals("clawd_v3_10.py", sortedNewer.first().name)
    }

    @Test
    fun `verify AppFilterManager ignores only when enabled`() {
        val ignored = setOf("com.google.android.youtube")
        assertFalse(AppFilterManager.evaluateIgnore(false, ignored, "com.google.android.youtube"))
        assertTrue(AppFilterManager.evaluateIgnore(true, ignored, "com.google.android.youtube"))
        assertFalse(AppFilterManager.evaluateIgnore(true, ignored, "com.spotify.music"))
    }

    @Test
    fun `verify SSE frame formatting matches standard text event stream format`() {
        val frame = LocalHttpServer.formatSseFrame("now_playing", """{"has_media":false}""")
        assertEquals("event: now_playing\ndata: {\"has_media\":false}\n\n", frame)
    }

    @Test
    fun `verify MediaBridgeStateHolder applyOffset clamps cleanly within track bounds`() {
        assertEquals(1500L, com.clawdbridge.app.state.MediaBridgeStateHolder.applyOffset(1000L, 5000L, 500))
        assertEquals(0L, com.clawdbridge.app.state.MediaBridgeStateHolder.applyOffset(200L, 5000L, -500))
        assertEquals(5000L, com.clawdbridge.app.state.MediaBridgeStateHolder.applyOffset(4800L, 5000L, 500))
        assertEquals(0L, com.clawdbridge.app.state.MediaBridgeStateHolder.applyOffset(200L, 0L, -500))
    }

    @Test
    fun `verify ArtworkExtractor generateTrackPalette returns vivid deterministic 3-color triad`() {
        val triadA1 = com.clawdbridge.app.media.ArtworkExtractor.generateTrackPalette("VILLIAN & madk1d", "ДИНАСТИЯ")
        val triadA2 = com.clawdbridge.app.media.ArtworkExtractor.generateTrackPalette("  villian & madk1d ", "династия")
        val triadB = com.clawdbridge.app.media.ArtworkExtractor.generateTrackPalette("дмитрий уткин", "ХЭППИ ХАУС")

        assertEquals(3, triadA1.size)
        assertEquals(triadA1, triadA2)
        assertTrue(triadA1.all { it.matches(Regex("^#[0-9A-F]{6}$")) })
        assertFalse("Different tracks must generate distinct triads", triadA1 == triadB)
    }

    @Test
    fun `verify ArtworkCatalogResolver cleans SoundCloud tags and splits embedded artist title`() {
        val spec = com.clawdbridge.app.media.ArtworkCatalogResolver.buildTrackQuerySpec(
            rawArtist = "sc_reuploader",
            rawTitle = "VILLIAN & madk1d - ДИНАСТИЯ (prod. by bassgod) [slowed + reverb]"
        )
        assertEquals("VILLIAN & madk1d", spec.artist)
        assertEquals("ДИНАСТИЯ", spec.title)
        assertTrue(spec.searchQueries.any { it.contains("VILLIAN") && it.contains("ДИНАСТИЯ") })
        assertTrue(com.clawdbridge.app.media.ArtworkCatalogResolver.isReasonableMatch(spec, "madk1d", "ДИНАСТИЯ"))
        assertFalse(com.clawdbridge.app.media.ArtworkCatalogResolver.isReasonableMatch(spec, "Completely Other", "Random Song"))
    }

    @Test
    fun `verify LyricsCatalogResolver parses synced LRC timestamps and Genius HTML`() {
        val lrc = """
            [00:12.34]Первая строка
            [01:05.5][01:20.00]Припев
            [00:04.100]Интро
        """.trimIndent()
        val parsed = com.clawdbridge.app.lyrics.LyricsCatalogResolver.parseLrcLines(lrc)
        assertEquals(4, parsed.size)
        assertEquals(4100L, parsed[0].timeMs)
        assertEquals("Интро", parsed[0].text)
        assertEquals(12340L, parsed[1].timeMs)
        assertEquals("Первая строка", parsed[1].text)
        assertEquals(65500L, parsed[2].timeMs)
        assertEquals("Припев", parsed[2].text)
        assertEquals(80000L, parsed[3].timeMs)

        val html = """<html><body><div data-lyrics-container="true">Line 1<br/>Line &amp; 2<p>Line 3</p></div></body></html>"""
        val extracted = com.clawdbridge.app.lyrics.LyricsCatalogResolver.extractGeniusHtmlLyrics(html)
        assertTrue(extracted.contains("Line 1"))
        assertTrue(extracted.contains("Line & 2"))
        assertTrue(extracted.contains("Line 3"))
    }

    @Test
    fun `verify LocalHttpServer parses lyrics query params cleanly`() {
        val params = LocalHttpServer.parseQueryParams("artist=Juice%20WRLD&title=Lean+Wit+Me")
        assertEquals("Juice WRLD", params["artist"])
        assertEquals("Lean Wit Me", params["title"])
        assertTrue(LocalHttpServer.parseQueryParams("").isEmpty())
    }

    @Test
    fun `verify ContrastGuard normalizes dark burgundy into legible PlayerAccent and soft blobs`() {
        val darkBurgundy = com.clawdbridge.app.ui.theme.ContrastGuard.parseHexRgb("#3A0A14", 0x38BDF8)
        val playerRgb = com.clawdbridge.app.ui.theme.ContrastGuard.normalizePlayerAccentRgb(darkBurgundy)
        val playerHsl = com.clawdbridge.app.ui.theme.ContrastGuard.rgbToHsl(playerRgb)
        assertTrue("PlayerAccent Lightness must be >= 0.70 for WCAG legibility", playerHsl.l >= 0.70f)
        assertTrue("PlayerAccent Lightness must be <= 0.86", playerHsl.l <= 0.86f)

        val blobRgb = com.clawdbridge.app.ui.theme.ContrastGuard.normalizeAmbientBlobRgb(darkBurgundy)
        val blobHsl = com.clawdbridge.app.ui.theme.ContrastGuard.rgbToHsl(blobRgb)
        assertTrue("AmbientBlob Lightness must stay in 0.24..0.43", blobHsl.l in 0.24f..0.43f)

        val cardTintRgb = com.clawdbridge.app.ui.theme.ContrastGuard.normalizeCardTintRgb(darkBurgundy)
        val cardHsl = com.clawdbridge.app.ui.theme.ContrastGuard.rgbToHsl(cardTintRgb)
        assertTrue("CardTint Lightness must stay in 0.08..0.14", cardHsl.l in 0.08f..0.14f)
    }

    @Test
    fun `verify BridgeAppUpdater semver, versionJson, and app build gradle parsing`() {
        assertTrue(com.clawdbridge.app.updater.BridgeAppUpdater.compareSemver("v2.2.1", "2.2.0") > 0)
        assertTrue(com.clawdbridge.app.updater.BridgeAppUpdater.compareSemver("2.3.0", "2.2.9") > 0)
        assertEquals(0, com.clawdbridge.app.updater.BridgeAppUpdater.compareSemver("v2.2.0", "2.2.0"))
        assertTrue(com.clawdbridge.app.updater.BridgeAppUpdater.compareSemver("2.1.5", "2.2.0") < 0)
        assertTrue(com.clawdbridge.app.updater.BridgeAppUpdater.compareSemver("2.3.0-test.2", "2.3.0-test.1") > 0)
        assertEquals(0, com.clawdbridge.app.updater.BridgeAppUpdater.compareSemver("2.3.0-test.1", "2.3.0-test.1"))
        assertEquals(
            "https://github.com/tsobbb/ClawdBridge-test-",
            com.clawdbridge.app.updater.BridgeAppUpdater.REPO_URL
        )
        assertEquals(
            "https://api.github.com/repos/tsobbb/ClawdBridge-test-/releases/latest",
            com.clawdbridge.app.updater.BridgeAppUpdater.RELEASES_LATEST_API_URL
        )
        assertEquals(
            "https://api.github.com/repos/tsobbb/ClawdBridge-test-/releases?per_page=5",
            com.clawdbridge.app.updater.BridgeAppUpdater.RELEASES_LIST_API_URL
        )
        assertEquals(
            "https://raw.githubusercontent.com/tsobbb/ClawdBridge-test-/main/version.json",
            com.clawdbridge.app.updater.BridgeAppUpdater.VERSION_JSON_RAW_URL
        )
        assertEquals(
            "https://cdn.jsdelivr.net/gh/tsobbb/ClawdBridge-test-@main/version.json",
            com.clawdbridge.app.updater.BridgeAppUpdater.VERSION_JSON_CDN_URL
        )

        val sampleSha = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val jsonParsed = com.clawdbridge.app.updater.BridgeAppUpdater.parseVersionJson(
            """
            {
              "versionCode": 12,
              "versionName": "2.3.0-test.1",
              "apkName": "ClawdBridge-v2.3.0-test.1-release.apk",
              "apkUrl": "https://github.com/tsobbb/ClawdBridge-test-/releases/download/v2.3.0-test.1/ClawdBridge-v2.3.0-test.1-release.apk",
              "sha256": "$sampleSha",
              "releaseNotes": "Тестовый релиз с R8 и диагностикой"
            }
            """.trimIndent()
        )
        assertEquals(12, jsonParsed?.versionCode)
        assertEquals("2.3.0-test.1", jsonParsed?.versionName)
        assertEquals("ClawdBridge-v2.3.0-test.1-release.apk", jsonParsed?.apkName)
        assertEquals(
            "https://github.com/tsobbb/ClawdBridge-test-/releases/download/v2.3.0-test.1/ClawdBridge-v2.3.0-test.1-release.apk",
            jsonParsed?.apkUrl
        )
        assertEquals(sampleSha, jsonParsed?.sha256)
        assertEquals("Тестовый релиз с R8 и диагностикой", jsonParsed?.releaseNotes)

        val gradleSample = """
            defaultConfig {
                applicationId = "com.clawdbridge.app"
                versionCode = 12
                versionName = "2.3.0-test.1"
            }
        """.trimIndent()
        val gradleParsed = com.clawdbridge.app.updater.BridgeAppUpdater.parseGradleVersionInfo(gradleSample)
        assertEquals(12, gradleParsed?.versionCode)
        assertEquals("2.3.0-test.1", gradleParsed?.versionName)
    }

    @Test
    fun `verify BridgeAppUpdater sha256 verification and versionCode downgrade or duplicate guards`() {
        val tmp = java.io.File.createTempFile("sha256_verify", ".apk")
        try {
            tmp.writeText("clawd-bridge-apk-payload", Charsets.UTF_8)
            val actualSha256 = com.clawdbridge.app.updater.BridgeAppUpdater.computeSha256(tmp)!!
            assertEquals(64, actualSha256.length)
            assertTrue(com.clawdbridge.app.updater.BridgeAppUpdater.verifyApkSha256(tmp, "$actualSha256  ClawdBridge.apk"))
            assertFalse(com.clawdbridge.app.updater.BridgeAppUpdater.verifyApkSha256(tmp, "f".repeat(64)))
            assertTrue(com.clawdbridge.app.updater.BridgeAppUpdater.verifyApkSha256(tmp, null))

            val sameVersionRelease = com.clawdbridge.app.updater.RemoteApkRelease(
                sourceLabel = "version.json (main)",
                versionCode = 12,
                versionName = "2.3.0-test.1",
                apkName = "ClawdBridge.apk",
                downloadUrl = "https://github.com/tsobbb/ClawdBridge-test-/releases/download/v2.3.0-test.1/ClawdBridge.apk",
                sizeBytes = 10_000_000L,
                isUpdateAvailable = true,
                isRebuildWithSameVersion = false,
                expectedSha256 = actualSha256
            )
            // versionCode == current -> must NOT download
            assertFalse(
                com.clawdbridge.app.updater.BridgeAppUpdater.shouldDownloadReleaseUpdate(
                    release = sameVersionRelease,
                    currentVersionCode = 12,
                    currentVersionName = "2.3.0-test.1",
                    localSha256 = "0".repeat(64)
                )
            )
            // versionCode < current -> must NOT download
            assertFalse(
                com.clawdbridge.app.updater.BridgeAppUpdater.shouldDownloadReleaseUpdate(
                    release = sameVersionRelease.copy(versionCode = 11),
                    currentVersionCode = 12,
                    currentVersionName = "2.3.0-test.1",
                    localSha256 = "0".repeat(64)
                )
            )
            // versionCode > current -> should download if local SHA differs
            assertTrue(
                com.clawdbridge.app.updater.BridgeAppUpdater.shouldDownloadReleaseUpdate(
                    release = sameVersionRelease.copy(versionCode = 13, versionName = "2.3.0-test.2"),
                    currentVersionCode = 12,
                    currentVersionName = "2.3.0-test.1",
                    localSha256 = "0".repeat(64)
                )
            )
            // Even if marked available, exact matching local SHA-256 must NOT re-download
            assertFalse(
                com.clawdbridge.app.updater.BridgeAppUpdater.shouldDownloadReleaseUpdate(
                    release = sameVersionRelease.copy(versionCode = 13),
                    currentVersionCode = 12,
                    currentVersionName = "2.3.0-test.1",
                    localSha256 = actualSha256
                )
            )
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun `verify SmartColorExtractor preserves pure monochrome covers without inventing purple or olive`() {
        val pixels = IntArray(32 * 32) { idx ->
            when {
                idx % 5 == 0 -> 0xFF0A0A0A.toInt()
                idx % 3 == 0 -> 0xFF71717A.toInt()
                else -> 0xFFF4F4F5.toInt()
            }
        }
        val result = com.clawdbridge.app.media.SmartColorExtractor.extractFromPixels(pixels, 32, 32)
        assertTrue("B&W manga cover must be detected as monochrome", result.isMonochrome)
        assertEquals(com.clawdbridge.app.media.SmartColorExtractor.MONOCHROME_ACCENT_RGB, result.playerAccentRgb)
        assertEquals(listOf(0x525252, 0xA3A3A3, 0xF5F5F5), result.paletteTriadRgb)

        val grayAccent = com.clawdbridge.app.ui.theme.ContrastGuard.normalizePlayerAccentRgb(0x808080)
        val grayHsl = com.clawdbridge.app.ui.theme.ContrastGuard.rgbToHsl(grayAccent)
        assertTrue("ContrastGuard must keep monochrome gray saturation at 0", grayHsl.s < 0.01f)
    }

    @Test
    fun `verify SmartColorExtractor keeps scarlet hue on black-and-red cover`() {
        val pixels = IntArray(32 * 32) { idx ->
            if (idx % 4 == 0) 0xFFDC2626.toInt() else 0xFF09090B.toInt()
        }
        val result = com.clawdbridge.app.media.SmartColorExtractor.extractFromPixels(pixels, 32, 32)
        assertFalse("Black+scarlet cover must not be classified monochrome", result.isMonochrome)

        val accentHsl = com.clawdbridge.app.media.SmartColorExtractor.rgbToHsl(result.playerAccentRgb)
        assertTrue("PlayerAccent Hue must stay red (<=20 or >=340)", accentHsl.h <= 20f || accentHsl.h >= 340f)
        assertTrue("PlayerAccent Lightness must be in 0.72..0.82", accentHsl.l in 0.71f..0.83f)
        assertEquals(3, result.paletteTriadRgb.size)
    }

    @Test
    fun `verify waveEnvelopeFactor prevents hook artifact on short progress segments`() {
        val minWave = 60f
        val endFade = 30f
        assertEquals(0f, com.clawdbridge.app.ui.components.waveEnvelopeFactor(2f, 5f, minWave, endFade), 1e-4f)
        assertEquals(0f, com.clawdbridge.app.ui.components.waveEnvelopeFactor(0f, 300f, minWave, endFade), 1e-4f)
        assertEquals(0f, com.clawdbridge.app.ui.components.waveEnvelopeFactor(300f, 300f, minWave, endFade), 1e-4f)
        assertEquals(1f, com.clawdbridge.app.ui.components.waveEnvelopeFactor(150f, 300f, minWave, endFade), 1e-4f)
    }

    @Test
    fun `verify BridgeAppUpdater selects best non-draft GitHub Release with APK and prerelease SemVer`() {
        val tmp = java.io.File.createTempFile("git_blob_test", ".bin")
        try {
            tmp.writeText("hello world\n", Charsets.UTF_8)
            assertEquals("3b18e512dba79e4c8300dd08aeb37f8e728b8dad", com.clawdbridge.app.updater.BridgeAppUpdater.computeGitBlobSha1(tmp))
        } finally {
            tmp.delete()
        }

        val candidates = listOf(
            com.clawdbridge.app.updater.BridgeAppUpdater.ReleaseCandidateEntry(
                tagName = "v2.3.0-test.3",
                draft = true,
                prerelease = true,
                publishedAt = "2026-12-02T14:00:00Z",
                assets = listOf(
                    com.clawdbridge.app.updater.BridgeAppUpdater.ReleaseAssetEntry(
                        name = "ClawdBridge-v2.3.0-test.3-release.apk",
                        downloadUrl = "https://github.com/tsobbb/ClawdBridge-test-/releases/download/v2.3.0-test.3/ClawdBridge-v2.3.0-test.3-release.apk",
                        sizeBytes = 5_200_000L
                    )
                )
            ),
            com.clawdbridge.app.updater.BridgeAppUpdater.ReleaseCandidateEntry(
                tagName = "v2.3.0-test.4",
                draft = false,
                prerelease = true,
                publishedAt = "2026-12-02T13:50:00Z",
                assets = listOf(
                    com.clawdbridge.app.updater.BridgeAppUpdater.ReleaseAssetEntry(
                        name = "notes.txt",
                        downloadUrl = "https://example.com/notes.txt",
                        sizeBytes = 100L
                    )
                )
            ),
            com.clawdbridge.app.updater.BridgeAppUpdater.ReleaseCandidateEntry(
                tagName = "v2.3.0-test.1",
                draft = false,
                prerelease = true,
                publishedAt = "2026-12-01T12:00:00Z",
                assets = listOf(
                    com.clawdbridge.app.updater.BridgeAppUpdater.ReleaseAssetEntry(
                        name = "ClawdBridge-v2.3.0-test.1-release.apk",
                        downloadUrl = "https://github.com/tsobbb/ClawdBridge-test-/releases/download/v2.3.0-test.1/ClawdBridge-v2.3.0-test.1-release.apk",
                        sizeBytes = 5_100_000L
                    ),
                    com.clawdbridge.app.updater.BridgeAppUpdater.ReleaseAssetEntry(
                        name = "ClawdBridge-v2.3.0-test.1-release.apk.sha256",
                        downloadUrl = "https://github.com/tsobbb/ClawdBridge-test-/releases/download/v2.3.0-test.1/ClawdBridge-v2.3.0-test.1-release.apk.sha256",
                        sizeBytes = 90L
                    )
                )
            ),
            com.clawdbridge.app.updater.BridgeAppUpdater.ReleaseCandidateEntry(
                tagName = "v2.3.0-test.2",
                draft = false,
                prerelease = true,
                publishedAt = "2026-12-02T12:00:00Z",
                assets = listOf(
                    com.clawdbridge.app.updater.BridgeAppUpdater.ReleaseAssetEntry(
                        name = "ClawdBridge-v2.3.0-test.2-release.apk",
                        downloadUrl = "https://github.com/tsobbb/ClawdBridge-test-/releases/download/v2.3.0-test.2/ClawdBridge-v2.3.0-test.2-release.apk",
                        sizeBytes = 5_150_000L
                    ),
                    com.clawdbridge.app.updater.BridgeAppUpdater.ReleaseAssetEntry(
                        name = "ClawdBridge-v2.3.0-test.2-release.apk.sha256",
                        downloadUrl = "https://github.com/tsobbb/ClawdBridge-test-/releases/download/v2.3.0-test.2/ClawdBridge-v2.3.0-test.2-release.apk.sha256",
                        sizeBytes = 90L
                    )
                )
            )
        )
        val best = com.clawdbridge.app.updater.BridgeAppUpdater.selectBestReleaseEntry(candidates)
        assertEquals("v2.3.0-test.2", best?.tagName)
        val apkAsset = com.clawdbridge.app.updater.BridgeAppUpdater.selectApkAssetEntry(best!!.assets)
        val shaAsset = com.clawdbridge.app.updater.BridgeAppUpdater.selectSha256AssetEntry(best.assets, apkAsset!!.name)
        assertEquals("ClawdBridge-v2.3.0-test.2-release.apk", apkAsset.name)
        assertEquals("ClawdBridge-v2.3.0-test.2-release.apk.sha256", shaAsset?.name)

        // Evaluate SemVer prerelease upgrade without versionCode
        val newerEval = com.clawdbridge.app.updater.BridgeAppUpdater.evaluateReleaseUpdate(
            remoteTagName = "v2.3.0-test.2",
            remoteVersionCode = null,
            expectedSha256 = "a".repeat(64),
            currentVersionCode = 12,
            currentVersionName = "2.3.0-test.1",
            localSha256 = "b".repeat(64)
        )
        assertTrue(newerEval.isUpdateAvailable)

        // Same versionCode must NOT prompt update even if SHA differs slightly
        val sameCodeEval = com.clawdbridge.app.updater.BridgeAppUpdater.evaluateReleaseUpdate(
            remoteTagName = "v2.3.0-test.1",
            remoteVersionCode = 12,
            expectedSha256 = "a".repeat(64),
            currentVersionCode = 12,
            currentVersionName = "2.3.0-test.1",
            localSha256 = "b".repeat(64)
        )
        assertFalse(sameCodeEval.isUpdateAvailable)

        // Exact matching SHA-256 must NOT prompt update
        val exactShaEval = com.clawdbridge.app.updater.BridgeAppUpdater.evaluateReleaseUpdate(
            remoteTagName = "v2.3.0-test.2",
            remoteVersionCode = 13,
            expectedSha256 = "c".repeat(64),
            currentVersionCode = 12,
            currentVersionName = "2.3.0-test.1",
            localSha256 = "c".repeat(64)
        )
        assertFalse(exactShaEval.isUpdateAvailable)
    }

    @Test
    fun `verify 4-cloud normalization keeps dark covers glowing 0_35-0_55 and monochrome cool silver`() {
        val darkCrimsonCloud = com.clawdbridge.app.ui.theme.ContrastGuard.normalizeAmbientCloudRgb(0x3A0A14)
        val crimsonHsl = com.clawdbridge.app.ui.theme.ContrastGuard.rgbToHsl(darkCrimsonCloud)
        assertTrue("Dark cover cloud Lightness must be in 0.35..0.55 (was ${crimsonHsl.l})", crimsonHsl.l in 0.34f..0.56f)

        val monoClouds = com.clawdbridge.app.ui.theme.computeCloudPalette(
            isTrackActive = true,
            accentColorHex = "#F4F4F5",
            accentColorsHex = listOf("#52525B", "#A1A1AA", "#F4F4F5")
        )
        assertEquals(4, monoClouds.size)
        monoClouds.forEach { color ->
            val rgb = ((color.red * 255f).toInt() shl 16) or ((color.green * 255f).toInt() shl 8) or (color.blue * 255f).toInt()
            val hsl = com.clawdbridge.app.ui.theme.ContrastGuard.rgbToHsl(rgb)
            assertTrue("Monochrome clouds must stay cool silver-graphite, not saturated brown/purple (s=${hsl.s})", hsl.s <= 0.20f)
        }

        val idleClouds = com.clawdbridge.app.ui.theme.computeCloudPalette(
            isTrackActive = false,
            accentColorHex = "#34D399",
            accentColorsHex = emptyList()
        )
        assertEquals(4, idleClouds.size)
    }

    @Test
    fun `verify SmartColorExtractor avoids turning off-white cream covers into muddy brown`() {
        // Off-white cream paper (#F0E6DA) + black artwork (#121212)
        val pixels = IntArray(32 * 32) { idx ->
            if (idx % 6 == 0) 0xFF121212.toInt() else 0xFFF0E6DA.toInt()
        }
        val result = com.clawdbridge.app.media.SmartColorExtractor.extractFromPixels(pixels, 32, 32)
        assertTrue("Pale cream + black ink cover must avoid muddy brown saturation", result.isMonochrome)
    }

    @Test
    fun `verify SmartColorExtractor produces 6-color extended palette preserving rare accent and 3x3 spatial grid`() {
        // Build a 32x32 image: mostly dark/crimson, with a vivid cyan block in bottom-right zone (gx=2, gy=2)
        val pixels = IntArray(32 * 32) { idx ->
            val x = idx % 32
            val y = idx / 32
            when {
                x >= 24 && y >= 24 -> 0xFF00E5FF.toInt() // vivid cyan patch (~6% of image)
                y < 12 -> 0xFFB91C1C.toInt()              // crimson top band
                else -> 0xFF0B0D12.toInt()                // deep obsidian base
            }
        }
        val result = com.clawdbridge.app.media.SmartColorExtractor.extractFromPixels(pixels, 32, 32)
        assertFalse(result.isMonochrome)
        assertEquals(6, result.paletteExtendedRgb.size)
        assertEquals(9, result.spatialGrid3x3Rgb.size)

        // Ensure cyan hue (~175..205 deg) survived in paletteExtendedRgb AND bottom-right grid cell (index 8) is bluish/cyan
        val hasCyanExtended = result.paletteExtendedRgb.any { rgb ->
            val hsl = com.clawdbridge.app.media.SmartColorExtractor.rgbToHsl(rgb)
            hsl.s > 0.35f && hsl.h in 160f..215f
        }
        assertTrue("Extended 6-color palette must preserve contrasting cyan accent", hasCyanExtended)

        val bottomRightCell = result.spatialGrid3x3Rgb[8]
        val b = bottomRightCell and 0xFF
        val r = (bottomRightCell shr 16) and 0xFF
        assertTrue("Bottom-right 3x3 zone must reflect cyan/blue region over red (b=$b, r=$r)", b > r)
    }

    @Test
    fun `verify Ipv4FirstDns sorts IPv4 ahead of IPv6 cleanly`() {
        val ipv6a = java.net.InetAddress.getByAddress(
            byteArrayOf(0x26, 0x06, 0x47, 0x00, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1)
        )
        val ipv4a = java.net.InetAddress.getByAddress(byteArrayOf(104, 16, 1, 1))
        val ipv6b = java.net.InetAddress.getByAddress(
            byteArrayOf(0x20, 0x01, 0x48, 0x60, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0x88.toByte(), 0x88.toByte())
        )
        val ipv4b = java.net.InetAddress.getByAddress(byteArrayOf(1, 1, 1, 1))

        val sorted = com.clawdbridge.app.network.Ipv4FirstDns.sortAddressesIpv4First(
            listOf(ipv6a, ipv4a, ipv6b, ipv4b)
        )
        assertEquals(4, sorted.size)
        assertTrue(sorted[0] is java.net.Inet4Address)
        assertTrue(sorted[1] is java.net.Inet4Address)
        assertTrue(sorted[2] is java.net.Inet6Address)
        assertTrue(sorted[3] is java.net.Inet6Address)
        assertEquals(ipv4a, sorted[0])
        assertEquals(ipv4b, sorted[1])
    }

    @Test
    fun `verify BackgroundStyle enum and 6-color and 3x3 LivingThemeEngine palettes`() {
        assertEquals(5, com.clawdbridge.app.state.BackgroundStyle.entries.size)
        assertEquals(
            com.clawdbridge.app.state.BackgroundStyle.PURE_BLACK,
            com.clawdbridge.app.state.BackgroundStyle.fromId("pure_black")
        )
        assertEquals(
            com.clawdbridge.app.state.BackgroundStyle.MESH_SILK,
            com.clawdbridge.app.state.BackgroundStyle.fromId("liquid_silk")
        )
        assertEquals(
            com.clawdbridge.app.state.BackgroundStyle.MESH_SILK,
            com.clawdbridge.app.state.BackgroundStyle.fromId("mesh_grid_3x3")
        )
        assertEquals(
            com.clawdbridge.app.state.BackgroundStyle.TONAL,
            com.clawdbridge.app.state.BackgroundStyle.fromId("aurora")
        )
        assertEquals(
            com.clawdbridge.app.state.BackgroundStyle.BLUR,
            com.clawdbridge.app.state.BackgroundStyle.fromId("blur")
        )
        assertEquals(
            com.clawdbridge.app.state.BackgroundStyle.APPLE_MUSIC,
            com.clawdbridge.app.state.BackgroundStyle.fromId("unknown_style")
        )
        assertEquals(
            com.clawdbridge.app.state.PlayerBackgroundMode.BLUR,
            com.clawdbridge.app.state.PlayerBackgroundMode.fromId(null)
        )
        assertEquals(
            com.clawdbridge.app.state.LyricsBlurLevel.OFF,
            com.clawdbridge.app.state.LyricsBlurLevel.fromId(null)
        )
        val defaultStyle = com.clawdbridge.app.state.PlayerStyleConfig()
        assertEquals(com.clawdbridge.app.state.PlayerBackgroundMode.BLUR, defaultStyle.backgroundMode)
        assertEquals(com.clawdbridge.app.state.LyricsBlurLevel.OFF, defaultStyle.lyricsBlurLevel)

        val ext = com.clawdbridge.app.ui.theme.computeExtendedSixPalette(
            isTrackActive = true,
            accentColorHex = "#EF4444",
            accentColorsHex = listOf("#EF4444", "#06B6D4", "#111827"),
            extendedColorsHex = listOf("#EF4444", "#06B6D4", "#8B5CF6", "#111827", "#FDE047", "#38BDF8")
        )
        assertEquals(6, ext.size)

        val grid = com.clawdbridge.app.ui.theme.computeGridNinePalette(
            isTrackActive = true,
            gridColorsHex = List(9) { "#3B82F6" },
            extendedFallback = ext
        )
        assertEquals(9, grid.size)
    }

    @Test
    fun `verify findActiveLyricsLineIndex and computeCompensatedSeekTargetMs`() {
        val lines = listOf(
            com.clawdbridge.app.lyrics.LyricsLine(4_000L, "Line 1"),
            com.clawdbridge.app.lyrics.LyricsLine(10_500L, "Line 2"),
            com.clawdbridge.app.lyrics.LyricsLine(18_200L, "Line 3"),
            com.clawdbridge.app.lyrics.LyricsLine(25_000L, "Line 4")
        )
        assertEquals(-1, com.clawdbridge.app.ui.components.findActiveLyricsLineIndex(lines, 1_500L))
        assertEquals(0, com.clawdbridge.app.ui.components.findActiveLyricsLineIndex(lines, 4_000L))
        assertEquals(0, com.clawdbridge.app.ui.components.findActiveLyricsLineIndex(lines, 9_999L))
        assertEquals(1, com.clawdbridge.app.ui.components.findActiveLyricsLineIndex(lines, 10_500L))
        assertEquals(2, com.clawdbridge.app.ui.components.findActiveLyricsLineIndex(lines, 20_000L))
        assertEquals(3, com.clawdbridge.app.ui.components.findActiveLyricsLineIndex(lines, 99_000L))
        assertEquals(-1, com.clawdbridge.app.ui.components.findActiveLyricsLineIndex(emptyList(), 5_000L))

        // Compensating positive Bluetooth offset (+300 ms): line at 10500 display ms seeks raw player to 10200 ms
        assertEquals(
            10_200L,
            com.clawdbridge.app.ui.components.computeCompensatedSeekTargetMs(10_500L, 180_000L, 300)
        )
        // Clamped within [0, durationMs]
        assertEquals(
            0L,
            com.clawdbridge.app.ui.components.computeCompensatedSeekTargetMs(200L, 180_000L, 500)
        )
        assertEquals(
            180_000L,
            com.clawdbridge.app.ui.components.computeCompensatedSeekTargetMs(179_800L, 180_000L, -500)
        )
    }

    @Test
    fun `verify LyricsCatalogResolver parses enhanced word tags and balanced Genius nested divs`() {
        val enhancedLrc = """
            [00:12.00]<00:12.00>Hello <00:12.50>world <00:13.20>today
            [00:20.00][00:40.00]<00:20.00>Chorus <00:20.60>line
        """.trimIndent()
        val parsed = com.clawdbridge.app.lyrics.LyricsCatalogResolver.parseLrcLines(enhancedLrc)
        assertEquals(3, parsed.size)
        assertEquals("Hello world today", parsed[0].text)
        assertEquals(3, parsed[0].words.size)
        assertEquals(12_000L, parsed[0].words[0].startMs)
        assertEquals("Hello", parsed[0].words[0].text.trim())
        assertEquals(12_500L, parsed[0].words[1].startMs)
        assertEquals("world", parsed[0].words[1].text.trim())
        assertEquals(13_200L, parsed[0].words[2].startMs)
        assertEquals("today", parsed[0].words[2].text.trim())

        // Second chorus timestamp [00:40.00] preserves shifted word offsets relative to 20s -> 40s
        assertEquals("Chorus line", parsed[2].text)
        assertEquals(40_000L, parsed[2].words[0].startMs)
        assertEquals(40_600L, parsed[2].words[1].startMs)

        // Nested <div> inside Genius lyrics-container must NOT terminate lyrics extraction early
        val nestedGeniusHtml = """
            <html><body>
              <div data-lyrics-container="true">
                <div class="LyricsHeader"><div>12 Contributors</div></div>
                [Куплет 1]<br/>Первая строка &#8217;тест&#8217;<br/>
                <div class="InlineAnnotation"><div>annotation note</div></div>
                Вторая строка &mdash; продолжение
              </div>
              <div data-lyrics-container="true">Финальный куплет</div>
            </body></html>
        """.trimIndent()
        val extracted = com.clawdbridge.app.lyrics.LyricsCatalogResolver.extractGeniusHtmlLyrics(nestedGeniusHtml)
        assertTrue(extracted.contains("Первая строка ’тест’"))
        assertTrue(extracted.contains("Вторая строка — продолжение"))
        assertTrue(extracted.contains("Финальный куплет"))
    }

    @Test
    fun `verify LyricsCatalogResolver computeInterludeBefore detects intro and long breaks`() {
        val lines = listOf(
            com.clawdbridge.app.lyrics.LyricsLine(6_000L, "Intro ends"),
            com.clawdbridge.app.lyrics.LyricsLine(10_000L, "Normal gap 4s"),
            com.clawdbridge.app.lyrics.LyricsLine(18_000L, "After 8s instrumental break")
        )
        val intro = com.clawdbridge.app.lyrics.LyricsCatalogResolver.computeInterludeBefore(lines, 0)
        assertEquals(0L, intro?.startMs)
        assertEquals(6_000L, intro?.endMs)

        assertEquals(null, com.clawdbridge.app.lyrics.LyricsCatalogResolver.computeInterludeBefore(lines, 1))

        val midBreak = com.clawdbridge.app.lyrics.LyricsCatalogResolver.computeInterludeBefore(lines, 2)
        assertEquals(12_200L, midBreak?.startMs)
        assertEquals(18_000L, midBreak?.endMs)
    }

    @Test
    fun `verify BridgeAppUpdater parses changelog, commit metadata helpers, and ConditionalHttpResult`() {
        val json = """
            {
              "versionCode": 9,
              "versionName": "3.1.0",
              "apkName": "ClawdBridge.apk",
              "changelog": ["120 Гц шейдеры", "Авто-обновление раз в 10 мин"]
            }
        """.trimIndent()
        val parsed = com.clawdbridge.app.updater.BridgeAppUpdater.parseVersionJson(json)
        assertEquals(2, parsed?.changelog?.size)
        assertEquals("120 Гц шейдеры", parsed?.changelog?.firstOrNull())

        val prioritized = com.clawdbridge.app.updater.BridgeAppUpdater.buildChangelogItems(
            versionJsonChangelog = listOf("Пункт из version.json"),
            commitMessages = listOf("Commit 1"),
            releaseBody = "- Body line 1\n- Body line 2"
        )
        assertEquals(listOf("Пункт из version.json"), prioritized)

        val formattedDate = com.clawdbridge.app.updater.BridgeAppUpdater.formatCommitDateLabel("2026-11-14T15:30:00Z")
        assertTrue(formattedDate.isNotBlank())
        assertTrue(formattedDate.contains(":"))

        val notModifiedRes = com.clawdbridge.app.network.BridgeHttpClient.ConditionalHttpResult(
            code = 304,
            body = null,
            etag = "\"abc123\"",
            notModified = true
        )
        assertTrue(notModifiedRes.notModified)
        assertEquals(304, notModifiedRes.code)
    }

    @Test
    fun `verify MediaBridgeForegroundService blocks background FGS starts on Android 12 plus`() {
        // Android 11 (API 30) and earlier allow starting FGS from background
        assertTrue(
            com.clawdbridge.app.service.MediaBridgeForegroundService.canAttemptForegroundStart(
                sdkInt = 30,
                fromForegroundUi = false,
                isAppInForeground = false
            )
        )
        // Android 12+ (API 31+) must defer when app is in background
        assertFalse(
            com.clawdbridge.app.service.MediaBridgeForegroundService.canAttemptForegroundStart(
                sdkInt = 31,
                fromForegroundUi = false,
                isAppInForeground = false
            )
        )
        assertFalse(
            com.clawdbridge.app.service.MediaBridgeForegroundService.canAttemptForegroundStart(
                sdkInt = 34,
                fromForegroundUi = false,
                isAppInForeground = false
            )
        )
        // Allowed when triggered directly from Foreground UI or resumed Activity
        assertTrue(
            com.clawdbridge.app.service.MediaBridgeForegroundService.canAttemptForegroundStart(
                sdkInt = 34,
                fromForegroundUi = true,
                isAppInForeground = false
            )
        )
        assertTrue(
            com.clawdbridge.app.service.MediaBridgeForegroundService.canAttemptForegroundStart(
                sdkInt = 34,
                fromForegroundUi = false,
                isAppInForeground = true
            )
        )
    }

    @Test
    fun `verify SmartColorExtractor keeps dark crimson honest with max 8 deg hue spread`() {
        // Dark obsidian cover with ~2.5% subtle crimson lettering (must clear 1.2% cutoff)
        val pixels = IntArray(32 * 32) { idx ->
            if (idx % 40 == 0) 0xFF991B1B.toInt() else 0xFF0A0A0D.toInt()
        }
        val res = com.clawdbridge.app.media.SmartColorExtractor.extractFromPixels(pixels, 32, 32)
        assertFalse("Cover with 2.5% dark crimson must NOT be treated as monochrome", res.isMonochrome)

        val baseHue = com.clawdbridge.app.media.SmartColorExtractor.rgbToHsl(res.paletteTriadRgb.first()).h
        res.paletteExtendedRgb.forEach { rgb ->
            val hsl = com.clawdbridge.app.media.SmartColorExtractor.rgbToHsl(rgb)
            if (hsl.s > 0.15f) {
                val rawDiff = kotlin.math.abs(hsl.h - baseHue)
                val circularDiff = minOf(rawDiff, 360f - rawDiff)
                assertTrue(
                    "Monotonic red cover hue drift ($circularDiff deg) must stay <= 12 deg (never mustard/orange)",
                    circularDiff <= 12f
                )
            }
        }
    }

    @Test
    fun `verify ArtworkExtractor computeTargetArtworkSidePx preserves HD and caps cleanly`() {
        assertEquals(160, com.clawdbridge.app.media.ArtworkExtractor.computeTargetArtworkSidePx(160))
        assertEquals(600, com.clawdbridge.app.media.ArtworkExtractor.computeTargetArtworkSidePx(600))
        assertEquals(768, com.clawdbridge.app.media.ArtworkExtractor.computeTargetArtworkSidePx(1024))
    }

    @Test
    fun `verify LyricsSyncMode classification with BOM and computeLineWordHighlightState progression`() {
        val bomLrc = "\uFEFF[00:10.00]First line here\n[00:14.00]Second line"
        val lineParsed = com.clawdbridge.app.lyrics.LyricsCatalogResolver.parseLrcLines(bomLrc)
        assertEquals(2, lineParsed.size)
        assertEquals(10_000L, lineParsed[0].timeMs)

        val lineSyncedRes = com.clawdbridge.app.lyrics.LyricsResult(
            found = true,
            source = "lrclib",
            artist = "Artist",
            title = "Song",
            synced = true,
            syncedLyrics = bomLrc,
            plainLyrics = "First line here\nSecond line",
            lines = lineParsed
        )
        assertEquals(com.clawdbridge.app.lyrics.LyricsSyncMode.LINE_SYNCED, lineSyncedRes.syncMode)

        val wordLine = com.clawdbridge.app.lyrics.LyricsLine(
            timeMs = 10_000L,
            text = "alpha bravo charlie",
            words = listOf(
                com.clawdbridge.app.lyrics.LyricWord(10_000L, "alpha "),
                com.clawdbridge.app.lyrics.LyricWord(11_000L, "bravo "),
                com.clawdbridge.app.lyrics.LyricWord(12_000L, "charlie")
            )
        )
        val wordSyncedRes = lineSyncedRes.copy(lines = listOf(wordLine))
        assertEquals(com.clawdbridge.app.lyrics.LyricsSyncMode.WORD_SYNCED, wordSyncedRes.syncMode)

        val unsyncedRes = lineSyncedRes.copy(synced = false, syncedLyrics = "", lines = emptyList())
        assertEquals(com.clawdbridge.app.lyrics.LyricsSyncMode.UNSYNCED, unsyncedRes.syncMode)

        // Word progression on LINE_SYNCED line across [10_000 .. 14_000]
        val lineNoWords = com.clawdbridge.app.lyrics.LyricsLine(timeMs = 10_000L, text = "Hello bright world")
        val (idxStart, _) = com.clawdbridge.app.ui.components.computeLineWordHighlightState(lineNoWords, 14_000L, 10_050L)
        val (idxMid, _) = com.clawdbridge.app.ui.components.computeLineWordHighlightState(lineNoWords, 14_000L, 12_000L)
        val (idxEnd, fracEnd) = com.clawdbridge.app.ui.components.computeLineWordHighlightState(lineNoWords, 14_000L, 13_900L)
        assertEquals(0, idxStart)
        assertTrue("Midpoint should advance past first word (was $idxMid)", idxMid >= 1)
        assertEquals(2, idxEnd)
        assertEquals(1f, fracEnd, 0.01f)

        // Exact word progression on WORD_SYNCED line
        val (wIdx, _) = com.clawdbridge.app.ui.components.computeLineWordHighlightState(wordLine, 14_000L, 11_400L)
        assertEquals(1, wIdx)
    }

    @Test
    fun `verify MediaBridgeStateHolder resolveGraceAdjustedPositionMs holds seek during 650ms window`() {
        val heldPaused = com.clawdbridge.app.state.MediaBridgeStateHolder.resolveGraceAdjustedPositionMs(
            calculatedPosMs = 5_000L,
            nowElapsedMs = 1_200L,
            graceUntilElapsedMs = 1_650L,
            graceTargetPosMs = 42_000L,
            durationMs = 180_000L,
            isPlaying = false
        )
        assertEquals(42_000L, heldPaused)

        val heldPlaying = com.clawdbridge.app.state.MediaBridgeStateHolder.resolveGraceAdjustedPositionMs(
            calculatedPosMs = 5_000L,
            nowElapsedMs = 1_250L, // 250ms into grace started at 1000ms (1650 - 650)
            graceUntilElapsedMs = 1_650L,
            graceTargetPosMs = 42_000L,
            durationMs = 180_000L,
            isPlaying = true,
            playbackSpeed = 1.0f
        )
        assertEquals(42_250L, heldPlaying)

        val afterExpiry = com.clawdbridge.app.state.MediaBridgeStateHolder.resolveGraceAdjustedPositionMs(
            calculatedPosMs = 42_700L,
            nowElapsedMs = 1_700L,
            graceUntilElapsedMs = 1_650L,
            graceTargetPosMs = 42_000L,
            durationMs = 180_000L,
            isPlaying = true
        )
        assertEquals(42_700L, afterExpiry)
    }

    @Test
    fun `verify LyricsSearchEngine v2 parser strips junk extracts feats and builds L-R R-L SoundCloud splits`() {
        val plan = com.clawdbridge.app.lyrics.LyricsCatalogResolver.buildQueryPlan(
            rawArtist = "крапива",
            rawTitle = "i know - 6arelyhuman (prod. astral) [slowed + reverb] 🔥"
        )
        assertEquals("крапива", plan.cleanArtist)
        assertTrue(plan.hypotheses.any { it.isSplitHypothesis && it.artist == "i know" && it.title == "6arelyhuman" })
        assertTrue(plan.hypotheses.any { it.isSplitHypothesis && it.artist == "6arelyhuman" && it.title == "i know" })

        // Nuance 1: H2(R-L) matches (6arelyhuman, i know) despite noisy rawArtist "крапива"
        val matchEval = com.clawdbridge.app.lyrics.LyricsCatalogResolver.evaluateCandidateMetadata(
            plan = plan,
            trackDurationSec = 142,
            candidateArtist = "6arelyhuman",
            candidateTitle = "i know",
            candidateDurationSec = 143,
            requireStrictNoDurationThresholds = false
        )
        assertTrue("Split hypothesis must ignore noisy rawArtist", matchEval != null && matchEval.accepted)

        // Multi-artist split on "," / "&" / "feat"
        val multiPlan = com.clawdbridge.app.lyrics.LyricsCatalogResolver.buildQueryPlan(
            rawArtist = "reuploader_sc",
            rawTitle = "semmmyq, shinra - untitled (feat. asteria)"
        )
        assertTrue(multiPlan.featArtists.any { it.equals("asteria", ignoreCase = true) })
        val multiEval = com.clawdbridge.app.lyrics.LyricsCatalogResolver.evaluateCandidateMetadata(
            plan = multiPlan,
            trackDurationSec = 120,
            candidateArtist = "semmmyq",
            candidateTitle = "untitled",
            candidateDurationSec = 121,
            requireStrictNoDurationThresholds = false
        )
        assertTrue("Comma-split multi-artist must match", multiEval != null && multiEval.accepted)
    }

    @Test
    fun `verify LyricsSearchEngine v2 symmetric Dice, 15s cutoff, anti-false-positive, and remix penalty`() {
        // Nuance 2: "EDM" must NOT score 1.0 against "EDM Mega Party Mix 2025"
        val dice = com.clawdbridge.app.lyrics.LyricsCatalogResolver.computeSymmetricTokenSimilarity(
            "EDM",
            "EDM Mega Party Mix 2025"
        )
        assertTrue("Symmetric Dice similarity must reject bloated title (was $dice)", dice < 0.45f)

        val asteriaPlan = com.clawdbridge.app.lyrics.LyricsCatalogResolver.buildQueryPlan("asteria", "MONSTER")
        // Unrelated artist "Skillet" for same title "Monster" must be REJECTED
        val falsePositive = com.clawdbridge.app.lyrics.LyricsCatalogResolver.evaluateCandidateMetadata(
            plan = asteriaPlan,
            trackDurationSec = 0,
            candidateArtist = "Skillet",
            candidateTitle = "Monster",
            candidateDurationSec = 0,
            requireStrictNoDurationThresholds = true
        )
        assertEquals(null, falsePositive)

        // ±15s duration cutoff
        val tooFar = com.clawdbridge.app.lyrics.LyricsCatalogResolver.evaluateCandidateMetadata(
            plan = asteriaPlan,
            trackDurationSec = 150,
            candidateArtist = "asteria",
            candidateTitle = "MONSTER",
            candidateDurationSec = 166,
            requireStrictNoDurationThresholds = false
        )
        assertEquals("Duration diff 16s must be rejected", null, tooFar)

        val originalEval = com.clawdbridge.app.lyrics.LyricsCatalogResolver.evaluateCandidateMetadata(
            plan = asteriaPlan,
            trackDurationSec = 150,
            candidateArtist = "asteria",
            candidateTitle = "MONSTER",
            candidateDurationSec = 152,
            requireStrictNoDurationThresholds = false
        )!!
        val remixEval = com.clawdbridge.app.lyrics.LyricsCatalogResolver.evaluateCandidateMetadata(
            plan = asteriaPlan,
            trackDurationSec = 150,
            candidateArtist = "asteria",
            candidateTitle = "MONSTER (Remix)",
            candidateDurationSec = 152,
            requireStrictNoDurationThresholds = false
        )!!
        assertTrue("Original score (${originalEval.score}) must exceed remix (${remixEval.score})", originalEval.score > remixEval.score + 30f)
    }

    @Test
    fun `verify NetEase YRC verbatim parser, Chinese credit filter, KuGou base64, and syncMode ranking`() {
        val sampleYrc = """
            [0,1000](0,500,0)作词：Test Writer
            [1000,1000](1000,500,0)作曲：Test Composer
            [12000,2500](12000,600,0)Neon (12600,800,0)lights (13400,1100,0)glow
            [15000,2000](15000,1000,0)Midnight (16000,1000,0)drive
            [18000,2000](18000,1000,0)City (19000,1000,0)wide
            [21000,2000](21000,1000,0)Feel (22000,1000,0)alive
        """.trimIndent()
        val rawYrcLines = com.clawdbridge.app.lyrics.LyricsCatalogResolver.parseNetEaseYrc(sampleYrc)
        assertEquals(6, rawYrcLines.size)
        val filtered = com.clawdbridge.app.lyrics.LyricsCatalogResolver.stripCreditMetaLinesIfBodyExists(rawYrcLines)
        assertEquals(4, filtered.size)
        assertEquals("Neon lights glow", filtered[0].text)
        assertEquals(3, filtered[0].words.size)
        assertEquals(12_600L, filtered[0].words[1].startMs)

        // KuGou Base64 LRC decoding
        val rawLrc = "[00:05.00]Line one\n[00:10.00]Line two\n[00:15.00]Line three"
        val b64 = java.util.Base64.getEncoder().encodeToString(rawLrc.toByteArray(Charsets.UTF_8))
        assertEquals(rawLrc, com.clawdbridge.app.lyrics.LyricsCatalogResolver.decodeKuGouBase64Lrc(b64))

        // Ranking priority: WORD_SYNCED > LINE_SYNCED > UNSYNCED
        val plainCand = com.clawdbridge.app.lyrics.LyricsCandidate(
            id = "p", source = "genius", artist = "A", title = "B", durationSec = 0,
            synced = false, syncedLyrics = "", plainLyrics = "text", lines = emptyList(),
            score = 190f, titleSimilarity = 1f, artistSimilarity = 1f
        )
        val lineCand = com.clawdbridge.app.lyrics.LyricsCandidate(
            id = "l", source = "kugou", artist = "A", title = "B", durationSec = 150,
            synced = true, syncedLyrics = rawLrc, plainLyrics = "text",
            lines = com.clawdbridge.app.lyrics.LyricsCatalogResolver.parseLrcLines(rawLrc),
            score = 160f, titleSimilarity = 0.9f, artistSimilarity = 0.9f
        )
        val wordCand = com.clawdbridge.app.lyrics.LyricsCandidate(
            id = "w", source = "netease", artist = "A", title = "B", durationSec = 150,
            synced = true, syncedLyrics = "", plainLyrics = "text", lines = filtered,
            score = 150f, titleSimilarity = 0.9f, artistSimilarity = 0.9f
        )
        val ranked = com.clawdbridge.app.lyrics.LyricsCatalogResolver.rankAndDeduplicateCandidates(listOf(plainCand, lineCand, wordCand))
        assertEquals(listOf("w", "l", "p"), ranked.map { it.id })
    }

    @Test
    fun `verify LocalHttpServer parses duration ms above 3600 and sec otherwise`() {
        assertEquals(185_000L, LocalHttpServer.parseDurationParamMs("185"))
        assertEquals(185_000L, LocalHttpServer.parseDurationParamMs("185000"))
        assertEquals(3_600_000L, LocalHttpServer.parseDurationParamMs("3600"))
        assertEquals(3_601L, LocalHttpServer.parseDurationParamMs("3601"))
        assertEquals(0L, LocalHttpServer.parseDurationParamMs("invalid"))
        assertEquals(0L, LocalHttpServer.parseDurationParamMs(null))
    }

    @Test
    fun `verify NetworkLogStore 40-entry ring buffer and separate GitHub API vs Raw cooldown buckets`() {
        com.clawdbridge.app.network.NetworkLogStore.clear()
        com.clawdbridge.app.network.HostCooldownGuard.clearAll()

        for (i in 1..45) {
            com.clawdbridge.app.network.NetworkLogStore.record(
                category = com.clawdbridge.app.network.NetworkCategory.LRCLIB,
                method = "GET",
                host = "lrclib.net",
                pathAndQuery = "/api/search?q=$i",
                httpCode = if (i % 10 == 0) 429 else 200,
                errorType = null,
                durationMs = 42L
            )
        }
        assertEquals(40, com.clawdbridge.app.network.NetworkLogStore.entries.value.size)
        assertEquals("/api/search?q=45", com.clawdbridge.app.network.NetworkLogStore.entries.value.first().pathAndQuery)
        assertEquals(4, com.clawdbridge.app.network.NetworkLogStore.errorCount.value)

        // Separate buckets: exhausting github_api must NOT block github_raw
        val now = 1_700_000_000_000L
        com.clawdbridge.app.network.HostCooldownGuard.recordHttpOutcome(
            category = com.clawdbridge.app.network.NetworkCategory.GITHUB_API,
            httpCode = 403,
            retryAfterHeader = null,
            rateLimitRemainingHeader = "0",
            rateLimitResetHeader = "1700001800",
            nowMs = now
        )
        assertTrue(com.clawdbridge.app.network.HostCooldownGuard.checkCooldown("github_api", now) != null)
        assertEquals(null, com.clawdbridge.app.network.HostCooldownGuard.checkCooldown("github_raw", now))

        // Retry-After precedence
        val retryUntil = com.clawdbridge.app.network.HostCooldownGuard.computeCooldownUntilMs(
            httpCode = 429,
            retryAfterHeader = "90",
            rateLimitRemainingHeader = null,
            rateLimitResetHeader = null,
            nowMs = now
        )
        assertEquals(now + 90_000L, retryUntil)

        val msg = com.clawdbridge.app.updater.BridgeAppUpdater.formatGitHubRateLimitMessage(
            rateLimit = com.clawdbridge.app.network.HostCooldownGuard.getLastGitHubRateLimit(),
            cooldown = com.clawdbridge.app.network.HostCooldownGuard.checkCooldown("github_api", now),
            nowMs = now
        )
        assertTrue("Expected rate-limit message with token hint, got: $msg", msg != null && msg.contains("GitHub API") && msg.contains("Плагин"))

        com.clawdbridge.app.network.NetworkLogStore.clear()
        com.clawdbridge.app.network.HostCooldownGuard.clearAll()
    }

    @Test
    fun `verify Mesh Silk high-contrast palette has 2 deep shadows, vivid dominant, and crisp monochrome contrast`() {
        val darkCrimson = com.clawdbridge.app.ui.theme.ContrastGuard.normalizeMeshSilkRgb(0x28050A)
        val crimsonHsl = com.clawdbridge.app.ui.theme.ContrastGuard.rgbToHsl(darkCrimson)
        assertTrue("Mesh Silk vivid dominant Lightness must be in 0.38..0.52 (was ${crimsonHsl.l})", crimsonHsl.l in 0.37f..0.53f)
        assertTrue("Mesh Silk Saturation must be in 0.50..0.85 (was ${crimsonHsl.s})", crimsonHsl.s in 0.49f..0.86f)

        val meshPalette = com.clawdbridge.app.ui.theme.computeMeshSilkPalette(
            isTrackActive = true,
            accentColorHex = "#EF4444",
            accentColorsHex = listOf("#EF4444", "#06B6D4", "#7F1D1D"),
            extendedColorsHex = listOf("#EF4444", "#06B6D4", "#991B1B", "#18181B")
        )
        assertEquals(6, meshPalette.size)

        fun toHsl(c: androidx.compose.ui.graphics.Color): com.clawdbridge.app.ui.theme.ContrastGuard.Hsl {
            val rgb = ((c.red * 255f).toInt() shl 16) or ((c.green * 255f).toInt() shl 8) or (c.blue * 255f).toInt()
            return com.clawdbridge.app.ui.theme.ContrastGuard.rgbToHsl(rgb)
        }
        val s0 = toHsl(meshPalette[0])
        val dom = toHsl(meshPalette[1])
        val sec = toHsl(meshPalette[2])
        val s1 = toHsl(meshPalette[3])
        assertTrue("Shadow anchor 0 L must be in 0.04..0.09 (was ${s0.l})", s0.l in 0.03f..0.10f)
        assertTrue("Shadow anchor 1 L must be in 0.04..0.09 (was ${s1.l})", s1.l in 0.03f..0.10f)
        assertTrue("Dominant L must be in 0.37..0.56 (was ${dom.l})", dom.l in 0.37f..0.56f)
        assertTrue("Secondary L must be visible (was ${sec.l})", sec.l >= 0.34f)
        assertTrue("Contrast spread maxL - minL must be >= 0.30", dom.l - s0.l >= 0.30f)

        // Monochrome Mesh Silk stays purely achromatic with strong dark-to-silver contrast
        val monoMesh = com.clawdbridge.app.ui.theme.computeMeshSilkPalette(
            isTrackActive = true,
            accentColorHex = "#F5F5F5",
            accentColorsHex = listOf("#525252", "#A3A3A3", "#F5F5F5"),
            extendedColorsHex = com.clawdbridge.app.media.SmartColorExtractor.MONOCHROME_EXTENDED_RGB.map {
                String.format("#%06X", it)
            }
        )
        val monoL = monoMesh.map { toHsl(it).l }
        assertTrue("Monochrome silk must stay neutral (S < 0.08)", monoMesh.all { toHsl(it).s < 0.08f })
        assertTrue("Monochrome silk contrast maxL - minL >= 0.40", (monoL.max() - monoL.min()) >= 0.40f)
    }

    @Test
    fun `verify computeWordAlphasForLine smoothstep illuminates 100 percent of words before line end`() {
        val longLine = com.clawdbridge.app.lyrics.LyricsLine(
            timeMs = 10_000L,
            text = "First second third fourth fifth"
        )
        // Next line 10s away: singingDur caps at 5500ms -> by 15_500ms ALL words must reach 1.0f
        val atStart = com.clawdbridge.app.ui.components.computeWordAlphasForLine(longLine, 20_000L, 10_000L, 180_000L)
        assertEquals(5, atStart.size)
        assertEquals(0f, atStart.last(), 1e-4f)

        val atHalf = com.clawdbridge.app.ui.components.computeWordAlphasForLine(longLine, 20_000L, 12_750L, 180_000L)
        assertTrue("First word must be fully lit by midpoint", atHalf.first() > 0.99f)

        val atComplete = com.clawdbridge.app.ui.components.computeWordAlphasForLine(longLine, 20_000L, 15_500L, 180_000L)
        assertTrue("All words must reach 1.0f (no 70 percent cutoff): $atComplete", atComplete.all { it >= 0.999f })

        // Fast 2000ms line: rawDur=2000, singingDur=1700ms -> fully lit by 11_700ms (85 percent)
        val fastLine = com.clawdbridge.app.lyrics.LyricsLine(timeMs = 10_000L, text = "Quick short bar")
        val fastEnd = com.clawdbridge.app.ui.components.computeWordAlphasForLine(fastLine, 12_000L, 11_750L, 180_000L)
        assertTrue("Fast line words must all hit 1.0f without artificial 3.5s minimum floor", fastEnd.all { it >= 0.999f })
    }

    @Test
    fun `verify HostCooldownGuard 3-minute soft cooldown on UnknownHost, StreamReset, and 2 timeouts`() {
        com.clawdbridge.app.network.HostCooldownGuard.clearAll()
        val now = 1_700_000_000_000L

        // UnknownHostException triggers immediate 3-min cooldown on KuGou
        val kugouUntil = com.clawdbridge.app.network.HostCooldownGuard.recordNetworkFailure(
            category = com.clawdbridge.app.network.NetworkCategory.KUGOU,
            errorSimpleName = "UnknownHostException",
            nowMs = now
        )
        assertEquals(now + com.clawdbridge.app.network.HostCooldownGuard.SOFT_NETWORK_COOLDOWN_MS, kugouUntil)
        assertTrue(com.clawdbridge.app.network.HostCooldownGuard.checkCooldown("kugou", now + 60_000L) != null)
        assertEquals(null, com.clawdbridge.app.network.HostCooldownGuard.checkCooldown("kugou", now + 180_001L))

        // StreamResetException triggers immediate 3-min cooldown
        val neteaseUntil = com.clawdbridge.app.network.HostCooldownGuard.recordNetworkFailure(
            category = com.clawdbridge.app.network.NetworkCategory.NETEASE,
            errorSimpleName = "StreamResetException",
            nowMs = now
        )
        assertEquals(now + com.clawdbridge.app.network.HostCooldownGuard.SOFT_NETWORK_COOLDOWN_MS, neteaseUntil)

        // Single timeout does NOT trigger cooldown, 2nd consecutive timeout DOES, HTTP 200 resets streak
        val ovhTimeout1 = com.clawdbridge.app.network.HostCooldownGuard.recordNetworkFailure(
            category = com.clawdbridge.app.network.NetworkCategory.LYRICS_OVH,
            errorSimpleName = "SocketTimeoutException",
            nowMs = now
        )
        assertEquals(null, ovhTimeout1)

        // Reset via HTTP 200, then fail once again -> still no cooldown yet
        com.clawdbridge.app.network.HostCooldownGuard.recordHttpOutcome(
            category = com.clawdbridge.app.network.NetworkCategory.LYRICS_OVH,
            httpCode = 200,
            retryAfterHeader = null,
            rateLimitRemainingHeader = null,
            rateLimitResetHeader = null,
            nowMs = now + 100L
        )
        val ovhAfterReset = com.clawdbridge.app.network.HostCooldownGuard.recordNetworkFailure(
            category = com.clawdbridge.app.network.NetworkCategory.LYRICS_OVH,
            errorSimpleName = "SocketTimeoutException",
            nowMs = now + 200L
        )
        assertEquals(null, ovhAfterReset)

        // Second consecutive timeout triggers 3-min cooldown
        val ovhTimeout2 = com.clawdbridge.app.network.HostCooldownGuard.recordNetworkFailure(
            category = com.clawdbridge.app.network.NetworkCategory.LYRICS_OVH,
            errorSimpleName = "SocketTimeoutException",
            nowMs = now + 300L
        )
        assertEquals(now + 300L + com.clawdbridge.app.network.HostCooldownGuard.SOFT_NETWORK_COOLDOWN_MS, ovhTimeout2)

        com.clawdbridge.app.network.HostCooldownGuard.clearAll()
    }

    @Test
    fun `verify Genius cleaner strips title header, contributors, You might also like, and Embed tail`() {
        val dirtyHtml = """
            <html><body>
              <div data-lyrics-container="true">
                MAGICIAN Lyrics<br/>
                14 Contributors<br/>
                [Chorus]<br/>
                Watch me disappear<br/>
                You might also like<br/>
                Final line in verse<br/>
                27Embed
              </div>
            </body></html>
        """.trimIndent()
        val cleaned = com.clawdbridge.app.lyrics.LyricsCatalogResolver.extractGeniusHtmlLyrics(dirtyHtml, "MAGICIAN")
        assertFalse("Must strip '<Title> Lyrics' line", cleaned.contains("MAGICIAN Lyrics"))
        assertFalse("Must strip Contributors header", cleaned.contains("Contributors"))
        assertFalse("Must strip You might also like", cleaned.contains("You might also like"))
        assertFalse("Must strip Embed suffix", cleaned.contains("Embed"))
        assertTrue(cleaned.contains("[Chorus]"))
        assertTrue(cleaned.contains("Final line in verse"))
    }

    @Test
    fun `verify formatArtworkDebugStatus omits technical uri note suffix`() {
        val hd = com.clawdbridge.app.state.MediaBridgeStateHolder.formatArtworkDebugStatus(500, 500, "uri:content ok")
        assertEquals("Готова • 500×500 • HD", hd)
        val sd = com.clawdbridge.app.state.MediaBridgeStateHolder.formatArtworkDebugStatus(200, 200, "MediaStyle")
        assertEquals("Готова • 200×200 • SD", sd)
    }

    @Test
    fun `verify BridgeAppUpdater deduplicates session confirmation, resets abort to UpdateAvailable, and reuses cached SHA APK`() {
        val sampleRelease = com.clawdbridge.app.updater.RemoteApkRelease(
            sourceLabel = "Ветка main",
            versionCode = 12,
            versionName = "3.4.0",
            apkName = "ClawdBridge.apk",
            downloadUrl = "https://example.com/ClawdBridge.apk",
            sizeBytes = 120_000L,
            remoteSha = "",
            isUpdateAvailable = true
        )

        // WaitingUserConfirmation aborted -> restores UpdateAvailable
        val afterAbort = com.clawdbridge.app.updater.BridgeAppUpdater.resolvePostInstallFailureState(
            current = com.clawdbridge.app.updater.BridgeUpdateState.WaitingUserConfirmation(sampleRelease, sessionId = 42),
            lastRelease = sampleRelease,
            isAborted = true,
            errorMessage = null
        )
        assertTrue(afterAbort is com.clawdbridge.app.updater.BridgeUpdateState.UpdateAvailable)

        // WaitingUserConfirmation failure -> restores UpdateAvailable instead of hanging
        val afterFail = com.clawdbridge.app.updater.BridgeAppUpdater.resolvePostInstallFailureState(
            current = com.clawdbridge.app.updater.BridgeUpdateState.WaitingUserConfirmation(sampleRelease, sessionId = 42),
            lastRelease = sampleRelease,
            isAborted = false,
            errorMessage = "Ошибка установки"
        )
        assertTrue(afterFail is com.clawdbridge.app.updater.BridgeUpdateState.UpdateAvailable)

        // InstallStatusReceiver confirmation deduplication per sessionId
        com.clawdbridge.app.updater.InstallStatusReceiver.clearHandledSessionsForTest()
        assertTrue(com.clawdbridge.app.updater.InstallStatusReceiver.markConfirmationHandledIfNew(101))
        assertFalse(com.clawdbridge.app.updater.InstallStatusReceiver.markConfirmationHandledIfNew(101))
        assertTrue(com.clawdbridge.app.updater.InstallStatusReceiver.markConfirmationHandledIfNew(102))
        com.clawdbridge.app.updater.InstallStatusReceiver.clearHandledSessionsForTest()

        // Cached APK SHA verification skips redundant downloads
        val tmpDir = java.nio.file.Files.createTempDirectory("updater_cache_test").toFile()
        try {
            val cachedFile = java.io.File(tmpDir, "ClawdBridge.apk")
            val payload = ByteArray(120_000) { i ->
                when (i) {
                    0 -> 0x50.toByte()
                    1 -> 0x4B.toByte()
                    2 -> 0x03.toByte()
                    3 -> 0x04.toByte()
                    else -> (i and 0x7F).toByte()
                }
            }
            cachedFile.writeBytes(payload)
            val actualSha = com.clawdbridge.app.updater.BridgeAppUpdater.computeGitBlobSha1(cachedFile)!!

            val validHit = com.clawdbridge.app.updater.BridgeAppUpdater.findValidCachedApkInDir(
                tmpDir,
                sampleRelease.copy(remoteSha = actualSha, sizeBytes = payload.size.toLong())
            )
            assertEquals(cachedFile.absolutePath, validHit?.absolutePath)

            val wrongShaHit = com.clawdbridge.app.updater.BridgeAppUpdater.findValidCachedApkInDir(
                tmpDir,
                sampleRelease.copy(remoteSha = "0000000000000000000000000000000000000000", sizeBytes = payload.size.toLong())
            )
            assertEquals(null, wrongShaHit)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun `verify LyricsCatalogResolver matches SoundCloud plus-feats and comma-glued artists against Genius`() {
        val plan = com.clawdbridge.app.lyrics.LyricsCatalogResolver.buildQueryPlan(
            rawArtist = "lfy,дмитрий уткин",
            rawTitle = "fashion show + semmmyq + tachycardia"
        )
        assertEquals("fashion show", plan.cleanTitle)
        assertTrue(plan.featArtists.any { it.equals("дмитрий уткин", ignoreCase = true) })
        assertTrue(plan.featArtists.any { it.equals("semmmyq", ignoreCase = true) })
        assertTrue(plan.featArtists.any { it.equals("tachycardia", ignoreCase = true) })
        assertTrue(
            "Top hypotheses must query primary & secondary artist with clean coreTitle",
            plan.hypotheses.take(4).any {
                it.artist.equals("дмитрий уткин", ignoreCase = true) && it.title.equals("fashion show", ignoreCase = true)
            }
        )

        val eval = com.clawdbridge.app.lyrics.LyricsCatalogResolver.evaluateCandidateMetadata(
            plan = plan,
            trackDurationSec = 0,
            candidateArtist = "дмитрий уткин (dmitry utkin), semmmyq & tachycardia",
            candidateTitle = "fashion show",
            candidateDurationSec = 0,
            requireStrictNoDurationThresholds = true
        )
        assertTrue("Genius multi-artist candidate must match cleanly", eval != null && eval.accepted)
        assertEquals(1.0f, eval!!.titleSim, 0.01f)
        assertEquals("Exact matching artist in multi-collab must receive full 1.0 similarity without penalty", 1.0f, eval.artistSim, 0.01f)
    }

    @Test
    fun `verify SmartColorExtractor rejects noisy dark gray and misty blue-gray pixels as strict monochrome`() {
        // Dark noisy fog (#141118) + muted cold mist (#2A2E38) with high HSL S but tiny RGB delta (< 30)
        val darkFogPixels = IntArray(32 * 32) { idx ->
            when (idx % 3) {
                0 -> 0xFF141118.toInt() // dark gray with tiny violet noise (chroma = 7/255)
                1 -> 0xFF2A2E38.toInt() // misty dark blue-gray (chroma = 14/255)
                else -> 0xFF444852.toInt() // smoke gray (chroma = 14/255)
            }
        }
        val fogRes = com.clawdbridge.app.media.SmartColorExtractor.extractFromPixels(darkFogPixels, 32, 32)
        assertTrue("Dark noisy fog cover must be classified strictly monochrome", fogRes.isMonochrome)
        fogRes.paletteExtendedRgb.forEach { rgb ->
            assertEquals("Monochrome extended swatch must have zero chroma (S=0)", 0f, com.clawdbridge.app.media.SmartColorExtractor.rgbToHsl(rgb).s, 0.001f)
        }

        // Light misty gray (#A8ACC4: chroma = 28/255 ~ 0.11, hsvS = 28/196 ~ 0.14) must also stay monochrome
        val mistyGrayPixels = IntArray(32 * 32) { 0xFFA8ACC4.toInt() }
        val mistyRes = com.clawdbridge.app.media.SmartColorExtractor.extractFromPixels(mistyGrayPixels, 32, 32)
        assertTrue("Misty gray pixels must stay monochrome", mistyRes.isMonochrome)
    }

    @Test
    fun `verify ARLEKIN40000 spaced digits, pipe delimiter, uploader stem match, and Russian Genius header cleanup`() {
        val parts = com.clawdbridge.app.lyrics.LyricsCatalogResolver.splitArtistParts("ARLEKIN40000 || ARLEKIN MUSIC")
        assertTrue(parts.any { it.equals("ARLEKIN40000", ignoreCase = true) })
        assertTrue(parts.any { it.equals("ARLEKIN MUSIC", ignoreCase = true) })

        val spacedSim = com.clawdbridge.app.lyrics.LyricsCatalogResolver.computeFieldSimilarity(
            "ARLEKIN40000",
            "ARLEKIN 40000"
        )
        assertEquals(1.0f, spacedSim, 0.01f)

        val uploaderPlan = com.clawdbridge.app.lyrics.LyricsCatalogResolver.buildQueryPlan(
            rawArtist = "arlekin originals",
            rawTitle = "Маленький принц"
        )
        val matched = com.clawdbridge.app.lyrics.LyricsCatalogResolver.evaluateCandidateMetadata(
            plan = uploaderPlan,
            trackDurationSec = 0,
            candidateArtist = "ARLEKIN 40000",
            candidateTitle = "Маленький принц",
            candidateDurationSec = 0,
            requireStrictNoDurationThresholds = true
        )
        assertTrue("SoundCloud uploader 'arlekin originals' must match 'ARLEKIN 40000'", matched != null && matched.accepted)

        val russianGeniusHtml = """
            <html><body>
              <div data-lyrics-container="true">
                [Текст песни «„Маленький принц“»]<br/>
                [Припев]<br/>
                Среди звёзд и тишины<br/>
                You might also like<br/>
                12Embed
              </div>
            </body></html>
        """.trimIndent()
        val cleaned = com.clawdbridge.app.lyrics.LyricsCatalogResolver.extractGeniusHtmlLyrics(
            russianGeniusHtml,
            "Маленький принц"
        )
        assertFalse("Must strip [Текст песни ...] banner", cleaned.contains("Текст песни"))
        assertTrue("Must preserve [Припев] section header", cleaned.contains("[Припев]"))
        assertTrue(cleaned.contains("Среди звёзд и тишины"))
    }

    @Test
    fun `verify computeLyricLineBlurDp scales by distance, blur level, manual browsing, and sync state`() {
        assertEquals(
            0f,
            com.clawdbridge.app.ui.components.computeLyricLineBlurDp(
                distance = 0,
                blurLevel = com.clawdbridge.app.state.LyricsBlurLevel.STRONG,
                isManualBrowsing = false,
                isSynced = true
            ),
            1e-4f
        )
        assertEquals(
            1.5f * 0.75f,
            com.clawdbridge.app.ui.components.computeLyricLineBlurDp(
                distance = 1,
                blurLevel = com.clawdbridge.app.state.LyricsBlurLevel.LIGHT,
                isManualBrowsing = false,
                isSynced = true
            ),
            1e-4f
        )
        assertEquals(
            3.0f * 1.35f,
            com.clawdbridge.app.ui.components.computeLyricLineBlurDp(
                distance = -2,
                blurLevel = com.clawdbridge.app.state.LyricsBlurLevel.STRONG,
                isManualBrowsing = false,
                isSynced = true
            ),
            1e-4f
        )
        assertEquals(
            3.0f * 1.35f,
            com.clawdbridge.app.ui.components.computeLyricLineBlurDp(
                distance = -4,
                blurLevel = com.clawdbridge.app.state.LyricsBlurLevel.STRONG,
                isManualBrowsing = false,
                isSynced = true
            ),
            1e-4f
        )
        assertEquals(
            0f,
            com.clawdbridge.app.ui.components.computeLyricLineBlurDp(
                distance = 2,
                blurLevel = com.clawdbridge.app.state.LyricsBlurLevel.OFF,
                isManualBrowsing = false,
                isSynced = true
            ),
            1e-4f
        )
        assertEquals(
            0f,
            com.clawdbridge.app.ui.components.computeLyricLineBlurDp(
                distance = 2,
                blurLevel = com.clawdbridge.app.state.LyricsBlurLevel.STRONG,
                isManualBrowsing = true,
                isSynced = true
            ),
            1e-4f
        )
        assertEquals(
            0f,
            com.clawdbridge.app.ui.components.computeLyricLineBlurDp(
                distance = 2,
                blurLevel = com.clawdbridge.app.state.LyricsBlurLevel.STRONG,
                isManualBrowsing = false,
                isSynced = false
            ),
            1e-4f
        )
    }

    @Test
    fun `verify BackgroundVibrancy VIVID vs CALM and spatial multi-color zone extraction`() {
        val twoZonePixels = IntArray(32 * 32) { idx ->
            val y = idx / 32
            if (y < 16) 0xFFEF4444.toInt() else 0xFF10B981.toInt()
        }
        val zoneRes = com.clawdbridge.app.media.SmartColorExtractor.extractFromPixels(twoZonePixels, 32, 32)
        assertFalse(zoneRes.isMonochrome)
        val hues = zoneRes.paletteExtendedRgb.map { com.clawdbridge.app.media.SmartColorExtractor.rgbToHsl(it) }
            .filter { it.s > 0.25f }
            .map { it.h }
        assertTrue("Extended palette must capture both red (~0 deg) and emerald (~160 deg) zones", hues.any { it < 40f || it > 320f } && hues.any { it in 120f..190f })

        val vivid = com.clawdbridge.app.ui.theme.computeMeshSilkPalette(
            isTrackActive = true,
            accentColorHex = "#EF4444",
            accentColorsHex = listOf("#EF4444", "#10B981", "#F59E0B"),
            extendedColorsHex = listOf("#EF4444", "#10B981", "#7F1D1D"),
            vibrancy = com.clawdbridge.app.state.BackgroundVibrancy.VIVID
        )
        val calm = com.clawdbridge.app.ui.theme.computeMeshSilkPalette(
            isTrackActive = true,
            accentColorHex = "#EF4444",
            accentColorsHex = listOf("#EF4444", "#10B981", "#F59E0B"),
            extendedColorsHex = listOf("#EF4444", "#10B981", "#7F1D1D"),
            vibrancy = com.clawdbridge.app.state.BackgroundVibrancy.CALM
        )
        fun colorSat(c: androidx.compose.ui.graphics.Color): Float {
            val rgb = ((c.red * 255f).toInt() shl 16) or ((c.green * 255f).toInt() shl 8) or (c.blue * 255f).toInt()
            return com.clawdbridge.app.ui.theme.ContrastGuard.rgbToHsl(rgb).s
        }
        assertTrue("VIVID dominant peak must be at least as saturated as CALM", colorSat(vivid[1]) >= colorSat(calm[1]))
    }

    @Test
    fun `verify SmartColorExtractor captures dark teal cover without false monochrome`() {
        val pixels = IntArray(32 * 32) { idx ->
            val y = idx / 32
            val x = idx % 32
            if (x in 12..19 && y in 12..19) {
                0xFFC82828.toInt() // contrasting crimson core
            } else {
                0xFF0E2A2B.toInt() // deep dark teal (RGB 14, 42, 43)
            }
        }
        val res = com.clawdbridge.app.media.SmartColorExtractor.extractFromPixels(pixels, 32, 32)
        assertFalse("Dark teal cover must not be classified as monochrome", res.isMonochrome)
        val hasTeal = (res.paletteTriadRgb + res.paletteExtendedRgb + listOf(res.playerAccentRgb)).any { rgb ->
            val hsl = com.clawdbridge.app.media.SmartColorExtractor.rgbToHsl(rgb)
            hsl.s >= 0.25f && hsl.h in 140f..210f
        }
        assertTrue("Extracted palette must retain teal hue from dark teal background", hasTeal)
    }

    @Test
    fun `verify vibrancy float bridge, typography enums, 5 anim styles, and track offset auto-reset`() {
        assertEquals(0.20f, com.clawdbridge.app.state.BackgroundVibrancy.CALM.toFloatValue(), 1e-4f)
        assertEquals(0.55f, com.clawdbridge.app.state.BackgroundVibrancy.BALANCE.toFloatValue(), 1e-4f)
        assertEquals(0.95f, com.clawdbridge.app.state.BackgroundVibrancy.VIVID.toFloatValue(), 1e-4f)
        assertEquals(com.clawdbridge.app.state.BackgroundVibrancy.CALM, com.clawdbridge.app.state.BackgroundVibrancy.fromFloat(0.20f))
        assertEquals(com.clawdbridge.app.state.BackgroundVibrancy.BALANCE, com.clawdbridge.app.state.BackgroundVibrancy.fromFloat(0.55f))
        assertEquals(com.clawdbridge.app.state.BackgroundVibrancy.VIVID, com.clawdbridge.app.state.BackgroundVibrancy.fromFloat(0.95f))

        assertEquals(3, com.clawdbridge.app.state.LyricsGlowLevel.entries.size)
        assertEquals(2, com.clawdbridge.app.state.LyricsTextAlign.entries.size)
        assertEquals(24, com.clawdbridge.app.state.LyricsTextSize.LARGE.fontSp)
        assertEquals(30, com.clawdbridge.app.state.LyricsTextSize.LARGE.lineHeightSp)
        assertEquals(6, com.clawdbridge.app.state.LyricsAnimationStyle.entries.size)
        assertEquals(com.clawdbridge.app.state.LyricsAnimationStyle.WORD_BY_WORD, com.clawdbridge.app.state.LyricsAnimationStyle.fromId("word_by_word"))
        assertEquals(com.clawdbridge.app.state.LyricsAnimationStyle.FLUID_WIPE, com.clawdbridge.app.state.LyricsAnimationStyle.fromId("fluid_wipe"))
        assertEquals(com.clawdbridge.app.state.LyricsAnimationStyle.SOFT_FOCUS, com.clawdbridge.app.state.LyricsAnimationStyle.fromId("minimal"))
        assertEquals(com.clawdbridge.app.state.LyricsAnimationStyle.KARAOKE_BEAM, com.clawdbridge.app.state.LyricsAnimationStyle.fromId("glow"))
        assertEquals(com.clawdbridge.app.state.LyricsAnimationStyle.BOUNCE, com.clawdbridge.app.state.LyricsAnimationStyle.fromId("bounce"))
        assertEquals(com.clawdbridge.app.state.LyricsAnimationStyle.SNAP, com.clawdbridge.app.state.LyricsAnimationStyle.fromId("snap"))

        val prevOffset = com.clawdbridge.app.state.MediaBridgeStateHolder.syncOffsetMs.value
        val prevAutoReset = com.clawdbridge.app.state.MediaBridgeStateHolder.autoResetSyncOffset.value
        try {
            com.clawdbridge.app.state.MediaBridgeStateHolder.setAutoResetSyncOffset(true)
            com.clawdbridge.app.state.MediaBridgeStateHolder.maybeAutoResetSyncOffsetForTrack("com.pkg|Artist|Track One")
            com.clawdbridge.app.state.MediaBridgeStateHolder.setSyncOffsetMs(350)
            assertEquals(350, com.clawdbridge.app.state.MediaBridgeStateHolder.syncOffsetMs.value)

            // Switching track with auto-reset enabled resets offset to 0
            com.clawdbridge.app.state.MediaBridgeStateHolder.maybeAutoResetSyncOffsetForTrack("com.pkg|Artist|Track Two")
            assertEquals(0, com.clawdbridge.app.state.MediaBridgeStateHolder.syncOffsetMs.value)

            // Disabling auto-reset preserves offset across track changes
            com.clawdbridge.app.state.MediaBridgeStateHolder.setAutoResetSyncOffset(false)
            com.clawdbridge.app.state.MediaBridgeStateHolder.setSyncOffsetMs(-400)
            com.clawdbridge.app.state.MediaBridgeStateHolder.maybeAutoResetSyncOffsetForTrack("com.pkg|Artist|Track Three")
            assertEquals(-400, com.clawdbridge.app.state.MediaBridgeStateHolder.syncOffsetMs.value)
        } finally {
            com.clawdbridge.app.state.MediaBridgeStateHolder.setSyncOffsetMs(prevOffset)
            com.clawdbridge.app.state.MediaBridgeStateHolder.setAutoResetSyncOffset(prevAutoReset)
        }
    }

    @Test
    fun `verify Megalobiz LRC, Unison TTML, AZLyrics extraction, Spaced priority, and AZLYRICS cooldown`() {
        val plan = com.clawdbridge.app.lyrics.LyricsCatalogResolver.buildQueryPlan(
            rawArtist = "ARLEKIN40000",
            rawTitle = "Маленький принц"
        )
        assertTrue(
            "Spaced hypothesis must sit in top 3 queries ahead of cutoff",
            plan.hypotheses.take(3).any { it.artist.equals("ARLEKIN 40000", ignoreCase = true) }
        )

        val megalobizHtml = """
            <html><body>
              <div id="lrc_5512_details" class="lyrics_details">
                [ar:ARLEKIN 40000]<br/>
                [ti:Track]<br/>
                [00:12.34]Первая строка<br/>
                [00:16.50]Вторая строка
              </div>
            </body></html>
        """.trimIndent()
        val lrcExtracted = com.clawdbridge.app.lyrics.LyricsCatalogResolver.extractMegalobizLrc(megalobizHtml)
        assertTrue(lrcExtracted.contains("[00:12.34]Первая строка"))
        assertTrue(lrcExtracted.contains("[00:16.50]Вторая строка"))

        val ttml = """
            <tt><body><div>
              <p begin="00:01.00" end="00:03.00">
                <span begin="00:01.10" end="00:01.50">Hello</span> <span begin="00:01.60" end="00:02.20">world</span>
              </p>
            </div></body></tt>
        """.trimIndent()
        val parsedTtml = com.clawdbridge.app.lyrics.LyricsCatalogResolver.parseUnisonTtml(ttml)
        assertEquals(1, parsedTtml.size)
        assertEquals(1000L, parsedTtml[0].timeMs)
        assertEquals("Hello world", parsedTtml[0].text)
        assertEquals(2, parsedTtml[0].words.size)
        assertEquals(1100L, parsedTtml[0].words[0].startMs)
        assertEquals(1600L, parsedTtml[0].words[1].startMs)

        val azHtml = """
            <html><body><div>
            <!-- Usage of azlyrics.com content by any third-party lyrics provider is prohibited by our licensing agreement. Sorry about that. -->
            First verse line<br>
            Second verse line<br>
            </div></body></html>
        """.trimIndent()
        val azLyrics = com.clawdbridge.app.lyrics.LyricsCatalogResolver.extractAzLyricsHtmlLyrics(azHtml)
        assertEquals("First verse line\nSecond verse line", azLyrics)

        val nowMs = 1_000_000L
        com.clawdbridge.app.network.HostCooldownGuard.triggerCustomCooldown(
            category = com.clawdbridge.app.network.NetworkCategory.AZLYRICS,
            reasonCode = 403,
            durationMs = com.clawdbridge.app.network.HostCooldownGuard.AZLYRICS_COOLDOWN_MS,
            nowMs = nowMs
        )
        val cooldown = com.clawdbridge.app.network.HostCooldownGuard.checkCooldown(
            bucket = com.clawdbridge.app.network.NetworkCategory.AZLYRICS.cooldownBucket,
            nowMs = nowMs + 1000L
        )
        assertTrue(cooldown != null && cooldown.untilMs == nowMs + 600_000L)
        com.clawdbridge.app.network.HostCooldownGuard.checkCooldown(
            bucket = com.clawdbridge.app.network.NetworkCategory.AZLYRICS.cooldownBucket,
            nowMs = nowMs + 600_001L
        )
    }

    @Test
    fun `verify MotionArtworkResolver extracts editorial 1x1 m3u8 and mp4 streams`() {
        val htmlWith1x1 = """
            <script id="serialized-server-data">
            {"editorialVideo":{"motionSquareVideo1x1":{"video":"https:\/\/mvod.itunes.apple.com\/itunes-assets\/HLSVideo\/stream.m3u8"},"motionTallVideo3x4":{"video":"https:\/\/mvod.itunes.apple.com\/tall.m3u8"}}}
            </script>
        """.trimIndent()
        assertEquals(
            "https://mvod.itunes.apple.com/itunes-assets/HLSVideo/stream.m3u8",
            com.clawdbridge.app.media.MotionArtworkResolver.extractEditorialMotionUrl(htmlWith1x1)
        )

        val htmlMp4Fallback = """
            {"editorialVideo":{"video":"https://cdn.example.com/motion_cover.mp4"}}
        """.trimIndent()
        assertEquals(
            "https://cdn.example.com/motion_cover.mp4",
            com.clawdbridge.app.media.MotionArtworkResolver.extractEditorialMotionUrl(htmlMp4Fallback)
        )
        assertEquals(null, com.clawdbridge.app.media.MotionArtworkResolver.extractEditorialMotionUrl("<html>no video</html>"))
    }

    @Test
    fun `verify FpsMetricsTracker computes median, p95, jank percentages, and active FPS cleanly`() {
        // 20 frames on 120Hz display (~8.33ms intervals): 18 frames @ 5.0ms, 1 frame @ 10.0ms (>8.3ms), 1 frame @ 20.0ms (>16.6ms)
        val durations = LongArray(20) { i ->
            when (i) {
                18 -> 10_000_000L
                19 -> 20_000_000L
                else -> 5_000_000L
            }
        }
        val vsyncs = LongArray(20) { i -> 1_000_000_000L + i * 8_333_333L }
        val snap = com.clawdbridge.app.diagnostics.FpsMetricsTracker.computeSnapshotFromSamples(
            orderedDurationsNs = durations,
            orderedVsyncTimestampsNs = vsyncs,
            refreshRateHz = 120f,
            updatedAtMs = 12345L
        )
        assertEquals(20, snap.sampleCount)
        assertEquals(5.0f, snap.medianFrameMs, 0.05f)
        assertEquals(10.0f, snap.p95FrameMs, 0.05f)
        assertEquals(5.0f, snap.jank60Percent, 0.1f)  // 1/20 = 5%
        assertEquals(10.0f, snap.jank120Percent, 0.1f) // 2/20 = 10%
        assertEquals(120f, snap.currentFps, 1.0f)
        assertEquals(120f, snap.averageFps, 1.0f)

        assertFalse(com.clawdbridge.app.diagnostics.FpsMetricsTracker.shouldTrack())
        com.clawdbridge.app.diagnostics.FpsMetricsTracker.setMiniOverlayEnabled(true)
        assertTrue(com.clawdbridge.app.diagnostics.FpsMetricsTracker.shouldTrack())
        com.clawdbridge.app.diagnostics.FpsMetricsTracker.setMiniOverlayEnabled(false)
        assertFalse(com.clawdbridge.app.diagnostics.FpsMetricsTracker.shouldTrack())
    }

    @Test
    fun `verify CrashReportManager formats crash log and strips secret query params`() {
        val formatted = com.clawdbridge.app.diagnostics.CrashReportManager.formatCrashRecord(
            threadName = "main",
            throwable = IllegalStateException("Test crash boom"),
            timestampMs = 1_730_000_000_000L
        )
        assertTrue(formatted.contains("IllegalStateException: Test crash boom"))
        assertTrue(formatted.contains("Поток: main"))
        assertTrue(formatted.contains(com.clawdbridge.app.BuildConfig.VERSION_NAME))

        val sanitized = com.clawdbridge.app.diagnostics.CrashReportManager.sanitizePathForReport(
            "/api?artist=Test&token=secret123&api_key=abc999"
        )
        assertFalse(sanitized.contains("secret123"))
        assertFalse(sanitized.contains("abc999"))
        assertTrue(sanitized.contains("token=<hidden>"))
        assertTrue(sanitized.contains("api_key=<hidden>"))
    }

    @Test
    fun `verify MediaBridgeStateHolder PositionAnchor advances position cleanly and deduplicates timestamp drift`() {
        val anchorPlaying = com.clawdbridge.app.state.MediaBridgeStateHolder.PositionAnchor(
            hasMedia = true,
            trackIdentity = "com.spotify.music|The Weeknd|Blinding Lights",
            baseRawPosMs = 30_000L,
            capturedElapsedMs = 1_000L,
            durationMs = 200_000L,
            playbackSpeed = 1.5f,
            isPlaying = true,
            positionKnown = true,
            syncOffsetMs = 250
        )
        // After 2000ms at 1.5x speed -> 30000 + 3000 = 33000 raw + 250 offset = 33250ms
        assertEquals(
            33_250L,
            com.clawdbridge.app.state.MediaBridgeStateHolder.computeAnchoredPositionMs(anchorPlaying, nowElapsedMs = 3_000L)
        )

        // When paused, position stays pinned at baseRawPosMs + syncOffsetMs
        val anchorPaused = anchorPlaying.copy(isPlaying = false)
        assertEquals(
            30_250L,
            com.clawdbridge.app.state.MediaBridgeStateHolder.computeAnchoredPositionMs(anchorPaused, nowElapsedMs = 10_000L)
        )

        val prev = NowPlayingData(
            hasMedia = true,
            player = "com.spotify.music",
            artist = "The Weeknd",
            title = "Blinding Lights",
            positionMs = 30_250L,
            durationMs = 200_000L,
            playbackSpeed = 1.5f,
            isPlaying = true,
            accentColorHex = "#EF4444",
            accentColorsHex = listOf("#EF4444", "#06B6D4", "#111827"),
            hasArtwork = true,
            timestamp = 1_000L
        )
        // Timestamp drift + minor 100ms clock jitter must NOT re-emit StateFlow
        val sameTrackLaterTick = prev.copy(positionMs = 33_350L, timestamp = 99_999L)
        val sameAnchorLater = anchorPlaying.copy(baseRawPosMs = 33_100L, capturedElapsedMs = 3_000L)
        assertFalse(
            com.clawdbridge.app.state.MediaBridgeStateHolder.hasMeaningfulTrackOrPlaybackChange(
                prev = prev,
                next = sameTrackLaterTick,
                prevAnchor = anchorPlaying,
                nextAnchor = sameAnchorLater,
                nowElapsedMs = 3_000L,
                forcePositionSync = false
            )
        )

        // Seek jump > 750ms MUST trigger emission
        val seekAnchor = anchorPlaying.copy(baseRawPosMs = 95_000L, capturedElapsedMs = 3_000L)
        assertTrue(
            com.clawdbridge.app.state.MediaBridgeStateHolder.hasMeaningfulTrackOrPlaybackChange(
                prev = prev,
                next = prev.copy(positionMs = 95_250L, timestamp = 3_000L),
                prevAnchor = anchorPlaying,
                nextAnchor = seekAnchor,
                nowElapsedMs = 3_000L,
                forcePositionSync = false
            )
        )
    }

    @Test
    fun `verify ArtworkBlurHelper blurPixelsMultiPass softens edge without dark border bleed`() {
        // Uniform solid bright coral 64x64 block must preserve brightness at corners and edges (zero black border bleed)
        val size = 64
        val coral = 0xFFFF5566.toInt()
        val solidPixels = IntArray(size * size) { coral }
        com.clawdbridge.app.media.ArtworkBlurHelper.blurPixelsMultiPass(solidPixels, size, size, radius = 10, passes = 3)
        assertEquals("Corner pixel must remain exact bright color with opaque alpha", coral, solidPixels[0])
        assertEquals("Bottom-right pixel must remain exact bright color", coral, solidPixels[size * size - 1])

        // Sharp vertical black-to-white step edge must transition smoothly across multiple pixels
        val stepPixels = IntArray(size * size) { idx ->
            val x = idx % size
            if (x < size / 2) 0xFF101010.toInt() else 0xFFF0F0F0.toInt()
        }
        com.clawdbridge.app.media.ArtworkBlurHelper.blurPixelsMultiPass(stepPixels, size, size, radius = 8, passes = 3)
        val leftOfEdge = (stepPixels[size / 2 - 2] shr 16) and 0xFF
        val atEdge = (stepPixels[size / 2] shr 16) and 0xFF
        val rightOfEdge = (stepPixels[size / 2 + 2] shr 16) and 0xFF
        assertTrue("Edge blur must create monotonic gradient ($leftOfEdge < $atEdge < $rightOfEdge)", leftOfEdge < atEdge && atEdge < rightOfEdge)
    }

    @Test
    fun `verify ArtworkBlurHelper unbounded premultiplied float blur preserves vivid pockets and avoids monochrome banding`() {
        // High-contrast 96x96 inner cover: left half vivid scarlet, right half deep navy
        val inner = 96
        val pad = 16
        val total = inner + pad * 2
        val scarlet = 0xFFEF233C.toInt()
        val navy = 0xFF0B132B.toInt()
        val splitPixels = IntArray(inner * inner) { idx ->
            if ((idx % inner) < inner / 2) scarlet else navy
        }
        val out = com.clawdbridge.app.media.ArtworkBlurHelper.buildUnboundedBlurredArgbTexture(
            innerPixels = splitPixels,
            innerWidth = inner,
            innerHeight = inner,
            padPx = pad,
            radius = 6,
            passes = 3,
            ditherAmplitude255 = 0.75f
        )
        assertEquals(total * total, out.size)

        // Inner left center must remain bright scarlet (NOT washed to gray mud), inner right stays deep dark
        val leftCenter = out[(pad + inner / 2) * total + (pad + 16)]
        val leftR = (leftCenter ushr 16) and 0xFF
        val leftG = (leftCenter ushr 8) and 0xFF
        val leftA = (leftCenter ushr 24) and 0xFF
        assertEquals("Inner center alpha must stay opaque", 255, leftA)
        assertTrue("Scarlet pocket must stay vivid red (R=$leftR, G=$leftG)", leftR > 210 && leftG < 70)

        // Outer Unbounded padding must feather alpha smoothly WITHOUT turning RGB black around scarlet corner
        val outerMarginPx = out[pad * total + (pad - 6)]
        val outerA = (outerMarginPx ushr 24) and 0xFF
        val outerR = (outerMarginPx ushr 16) and 0xFF
        val cornerVoidPx = out[0]
        assertTrue("Outer padding near scarlet edge must feather alpha ($outerA)", outerA in 1..220)
        assertTrue("Un-premultiplied scarlet halo must preserve red hue (R=$outerR) instead of black halo", outerR > 190)
        assertEquals("Extreme corner beyond blur reach stays transparent", 0, (cornerVoidPx ushr 24) and 0xFF)

        // Grayscale gradient test: TPDF noise must keep R==G==B strictly achromatic
        val grayInner = IntArray(64 * 64) { idx ->
            val v = (idx % 64) * 3
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        val grayOut = com.clawdbridge.app.media.ArtworkBlurHelper.buildUnboundedBlurredArgbTexture(
            innerPixels = grayInner,
            innerWidth = 64,
            innerHeight = 64,
            padPx = 8,
            radius = 4,
            passes = 3,
            ditherAmplitude255 = 0.75f
        )
        for (px in grayOut) {
            val a = (px ushr 24) and 0xFF
            if (a > 0) {
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                assertTrue("Monochrome TPDF dither must keep R==G==B ($r,$g,$b)", r == g && g == b)
            }
        }
    }

    @Test
    fun `verify MediaBridgeStateHolder 120ms threshold updates PositionAnchor without heavy root recomposition`() {
        val prevAnchor = com.clawdbridge.app.state.MediaBridgeStateHolder.PositionAnchor(
            hasMedia = true,
            trackIdentity = "com.spotify.music|Artist|Track",
            baseRawPosMs = 20_000L,
            capturedElapsedMs = 1_000L,
            durationMs = 180_000L,
            playbackSpeed = 1.0f,
            isPlaying = true,
            positionKnown = true,
            syncOffsetMs = 0
        )
        val prevTrack = NowPlayingData(
            hasMedia = true,
            player = "com.spotify.music",
            artist = "Artist",
            title = "Track",
            positionMs = 20_000L,
            durationMs = 180_000L,
            playbackSpeed = 1.0f,
            isPlaying = true,
            hasArtwork = true,
            timestamp = 1_000L
        )

        // 80ms micro-jitter at elapsed=2000ms (expected=21000ms, actual=21080ms): ignore completely
        val jitter80Anchor = prevAnchor.copy(baseRawPosMs = 21_080L, capturedElapsedMs = 2_000L)
        assertFalse(
            com.clawdbridge.app.state.MediaBridgeStateHolder.shouldUpdateAnchor(
                prevAnchor = prevAnchor,
                nextAnchor = jitter80Anchor,
                nowElapsedMs = 2_000L
            )
        )
        assertFalse(
            com.clawdbridge.app.state.MediaBridgeStateHolder.hasMeaningfulTrackOrPlaybackChange(
                prev = prevTrack,
                next = prevTrack.copy(positionMs = 21_080L, timestamp = 2_000L),
                prevAnchor = prevAnchor,
                nextAnchor = jitter80Anchor,
                nowElapsedMs = 2_000L
            )
        )

        // 150ms drift (between 120ms and 750ms): MUST update PositionAnchor / anchorVersion, MUST NOT emit heavy root StateFlow
        val drift150Anchor = prevAnchor.copy(baseRawPosMs = 21_150L, capturedElapsedMs = 2_000L)
        assertTrue(
            com.clawdbridge.app.state.MediaBridgeStateHolder.shouldUpdateAnchor(
                prevAnchor = prevAnchor,
                nextAnchor = drift150Anchor,
                nowElapsedMs = 2_000L
            )
        )
        assertFalse(
            com.clawdbridge.app.state.MediaBridgeStateHolder.hasMeaningfulTrackOrPlaybackChange(
                prev = prevTrack,
                next = prevTrack.copy(positionMs = 21_150L, timestamp = 2_000L),
                prevAnchor = prevAnchor,
                nextAnchor = drift150Anchor,
                nowElapsedMs = 2_000L
            )
        )
    }

    @Test
    fun `verify computeLyricGlowSpec presets use moderate opacity and smooth unbounded blur radii`() {
        val off = com.clawdbridge.app.ui.components.computeLyricGlowSpec(com.clawdbridge.app.state.LyricsGlowLevel.OFF)
        assertFalse(off.enabled)
        assertEquals(0f, off.primaryBlurDp, 1e-4f)
        assertEquals(0f, off.primaryAlpha, 1e-4f)
        assertEquals(0f, off.secondaryBlurDp, 1e-4f)
        assertEquals(0f, off.secondaryAlpha, 1e-4f)

        val soft = com.clawdbridge.app.ui.components.computeLyricGlowSpec(com.clawdbridge.app.state.LyricsGlowLevel.SOFT)
        assertTrue(soft.enabled)
        assertTrue("SOFT primaryBlurDp must stay inside row padding (5.5..9.5dp, was ${soft.primaryBlurDp})", soft.primaryBlurDp in 5.5f..9.5f)
        assertTrue("SOFT primaryAlpha must stay subtle (0.16..0.28)", soft.primaryAlpha in 0.16f..0.28f)
        assertEquals(0f, soft.secondaryAlpha, 1e-4f)
        assertTrue("API < 31 SOFT fallback alpha must be gentle", soft.fallbackAlpha in 0.14f..0.24f)

        val bright = com.clawdbridge.app.ui.components.computeLyricGlowSpec(com.clawdbridge.app.state.LyricsGlowLevel.BRIGHT)
        assertTrue(bright.enabled)
        assertTrue(bright.primaryAlpha in 0.16f..0.28f)
        assertTrue(bright.secondaryAlpha in 0.16f..0.28f)
        assertTrue("BRIGHT outer halo must fit cleanly inside row padding (<= 10dp) and exceed inner bloom", bright.secondaryBlurDp in 7.5f..10f && bright.secondaryBlurDp > bright.primaryBlurDp)
        assertTrue("API < 31 BRIGHT fallback alpha must exceed SOFT subtly", bright.fallbackAlpha in 0.18f..0.28f)
    }

    @Test
    fun `verify measureTextureLuminance and adaptive scrim preserve dark covers and guard bright covers`() {
        // Dark cover with bright small center (e.g., B&W character in dark surround)
        val darkBorderPixels = IntArray(64 * 64) { idx ->
            val x = idx % 64
            val y = idx / 64
            if (x in 24..40 && y in 24..40) 0xFFEAEAEA.toInt() else 0xFF08080A.toInt()
        }
        val darkMetrics = com.clawdbridge.app.media.ArtworkBlurHelper.measureTextureLuminance(darkBorderPixels)
        assertTrue("Dark-surround cover must keep low mean luminance (was ${darkMetrics.meanLuminance})", darkMetrics.meanLuminance < 0.22f)

        val darkScrim = com.clawdbridge.app.ui.theme.computeAdaptiveBackdropScrimAlpha(
            isBrightCover = false,
            meanLuminance = darkMetrics.meanLuminance,
            brightFraction = darkMetrics.brightFraction,
            peakLuminance = darkMetrics.peakLuminance,
            vibrancyFloat = 0.55f
        )

        // Very bright cover -> high meanLuminance & brightFraction -> adaptive scrim automatically ramps up
        val brightCoverPixels = IntArray(64 * 64) { 0xFFECECEE.toInt() }
        val brightMetrics = com.clawdbridge.app.media.ArtworkBlurHelper.measureTextureLuminance(brightCoverPixels)
        assertTrue("Bright cover mean luminance must exceed 0.75 (was ${brightMetrics.meanLuminance})", brightMetrics.meanLuminance > 0.75f)
        assertTrue("Bright cover brightFraction must exceed 0.90", brightMetrics.brightFraction > 0.90f)

        val brightScrim = com.clawdbridge.app.ui.theme.computeAdaptiveBackdropScrimAlpha(
            isBrightCover = true,
            meanLuminance = brightMetrics.meanLuminance,
            brightFraction = brightMetrics.brightFraction,
            peakLuminance = brightMetrics.peakLuminance,
            vibrancyFloat = 0.55f,
            scrimFloorOverride = 0.22f
        )
        assertTrue("Bright cover scrim ($brightScrim) must significantly exceed dark cover scrim ($darkScrim) for text contrast", brightScrim >= 0.58f && brightScrim > darkScrim + 0.25f)

        // Dashboard BLUR leaves center 100% un-darkened even on bright covers; darkens only top/bottom edges
        val dashboardStops = com.clawdbridge.app.ui.theme.computeBlurBackdropScrimStops(
            textZoneMode = com.clawdbridge.app.ui.theme.BackdropTextZoneMode.DASHBOARD_EDGES,
            scrimAlpha = brightScrim,
            preferLightBackdrop = false
        )
        assertEquals(0f, dashboardStops[1].second.alpha, 1e-4f)
        assertEquals(0f, dashboardStops[2].second.alpha, 1e-4f)
        assertTrue("Dashboard edges stay gentle (<= 0.30)", dashboardStops[0].second.alpha <= 0.30f && dashboardStops[3].second.alpha <= 0.30f)

        // Cover mode in Player has ZERO darkening scrim anywhere on the screen
        val coverStops = com.clawdbridge.app.ui.theme.computeBlurBackdropScrimStops(
            textZoneMode = com.clawdbridge.app.ui.theme.BackdropTextZoneMode.PLAYER_COVER_TEXT_ZONES,
            scrimAlpha = brightScrim,
            preferLightBackdrop = false
        )
        assertTrue("Cover mode must apply zero darkening scrim", coverStops.all { it.second.alpha == 0f })

        // Lyrics mode protects center ONLY when white text needs contrast (preferLightBackdrop == false)
        val lyricsLightStops = com.clawdbridge.app.ui.theme.computeBlurBackdropScrimStops(
            textZoneMode = com.clawdbridge.app.ui.theme.BackdropTextZoneMode.PLAYER_LYRICS_FULL,
            scrimAlpha = brightScrim,
            preferLightBackdrop = true
        )
        assertEquals(0f, lyricsLightStops[1].second.alpha, 1e-4f)
        assertEquals(0f, lyricsLightStops[2].second.alpha, 1e-4f)
        val lyricsWhiteStops = com.clawdbridge.app.ui.theme.computeBlurBackdropScrimStops(
            textZoneMode = com.clawdbridge.app.ui.theme.BackdropTextZoneMode.PLAYER_LYRICS_FULL,
            scrimAlpha = brightScrim,
            preferLightBackdrop = false
        )
        assertTrue("White lyrics mode on bright cover protects center text zone", lyricsWhiteStops[2].second.alpha >= 0.35f)
    }

    @Test
    fun `verify buildLyricSweepSchedule evalCharCursor and evalWordProgress are monotonic for word and line lyrics`() {
        val wordLine = com.clawdbridge.app.lyrics.LyricsLine(
            timeMs = 10_000L,
            text = "Neon lights glow",
            words = listOf(
                com.clawdbridge.app.lyrics.LyricWord(10_000L, "Neon "),
                com.clawdbridge.app.lyrics.LyricWord(10_500L, "lights "),
                com.clawdbridge.app.lyrics.LyricWord(11_200L, "glow")
            )
        )
        val wordSchedule = com.clawdbridge.app.ui.components.buildLyricSweepSchedule(
            line = wordLine,
            nextLineTimeMs = 14_000L,
            durationMs = 180_000L
        )
        assertEquals(0f, wordSchedule.evalCharCursor(9_900L), 1e-3f)
        val c1 = wordSchedule.evalCharCursor(10_250L)
        val c2 = wordSchedule.evalCharCursor(10_850L)
        val c3 = wordSchedule.evalCharCursor(11_600L)
        val cEnd = wordSchedule.evalCharCursor(15_000L)
        assertTrue("Cursor must advance monotonically ($c1 < $c2 < $c3 <= $cEnd)", c1 in 1f..5f && c1 < c2 && c2 < c3 && c3 <= cEnd)
        assertEquals(wordLine.text.length.toFloat(), cEnd, 1e-3f)

        val pStart = wordSchedule.evalWordProgress(1, 10_200L)
        val pMid = wordSchedule.evalWordProgress(1, 10_850L)
        val pEnd = wordSchedule.evalWordProgress(1, 12_500L)
        assertTrue("Word progress must grow smoothly ($pStart <= $pMid <= $pEnd)", pStart < pMid && pMid <= pEnd)
        assertEquals(1f, pEnd, 1e-3f)

        val lineSynced = com.clawdbridge.app.lyrics.LyricsLine(timeMs = 20_000L, text = "Midnight city drive")
        val lineSchedule = com.clawdbridge.app.ui.components.buildLyricSweepSchedule(
            line = lineSynced,
            nextLineTimeMs = 24_000L,
            durationMs = 180_000L
        )
        assertEquals(0f, lineSchedule.evalCharCursor(19_500L), 1e-3f)
        val lMid = lineSchedule.evalCharCursor(21_700L)
        assertTrue("Line-synced sweep cursor must move smoothly through text (got $lMid)", lMid in 2f..(lineSynced.text.length - 1f))
        assertEquals(lineSynced.text.length.toFloat(), lineSchedule.evalCharCursor(24_000L), 1e-3f)
    }

    @Test
    fun `verify FpsMetricsTracker computes median CPU, GPU with N-A fallback, and VSYNC dropped frames at 120Hz and 60Hz`() {
        val totalNs = LongArray(13) { 6_000_000L }
        val cpuNs = LongArray(13) { idx -> (idx + 1) * 300_000L } // median index 6 => 7 * 0.3ms = 2.1ms
        val gpuNs = LongArray(13) { idx -> (idx + 1) * 200_000L } // median index 6 => 7 * 0.2ms = 1.4ms

        // Build actual VSYNC timestamps at 120Hz (~8.33ms intervals, drop threshold = 10.416ms):
        // Intervals: 10 normal @ 8.333ms, 1 dropped @ 16.666ms, and 1 idle gap @ 400ms (excluded > 250ms).
        val actualVsyncs = LongArray(13)
        var t = 1_000_000_000L
        actualVsyncs[0] = t
        for (i in 1..10) {
            t += 8_333_333L
            actualVsyncs[i] = t
        }
        t += 16_666_666L // dropped frame (> 10.42ms on 120Hz)
        actualVsyncs[11] = t
        t += 400_000_000L // idle gap (> 250ms, must be ignored)
        actualVsyncs[12] = t

        val snap120 = com.clawdbridge.app.diagnostics.FpsMetricsTracker.computeSnapshotFromSamples(
            orderedDurationsNs = totalNs,
            orderedVsyncTimestampsNs = actualVsyncs,
            refreshRateHz = 120f,
            updatedAtMs = 5000L,
            orderedCpuDurationsNs = cpuNs,
            orderedGpuDurationsNs = gpuNs,
            orderedActualVsyncTimestampsNs = actualVsyncs
        )
        assertEquals(2.1f, snap120.medianCpuMs, 0.05f)
        assertEquals(1.4f, snap120.medianGpuMs, 0.05f)
        // 1 dropped out of 11 active intervals = 9.09%
        assertEquals(100f / 11f, snap120.droppedFramesPercent, 0.15f)

        // Same 16.666ms interval is NOT dropped on 60Hz (threshold = 20.833ms), plus missing GPU (-1) -> N/A
        val missingGpuNs = LongArray(13) { -1L }
        val snap60 = com.clawdbridge.app.diagnostics.FpsMetricsTracker.computeSnapshotFromSamples(
            orderedDurationsNs = totalNs,
            orderedVsyncTimestampsNs = actualVsyncs,
            refreshRateHz = 60f,
            updatedAtMs = 6000L,
            orderedCpuDurationsNs = cpuNs,
            orderedGpuDurationsNs = missingGpuNs,
            orderedActualVsyncTimestampsNs = actualVsyncs
        )
        assertEquals(0f, snap60.droppedFramesPercent, 0.01f)
        assertTrue("Unavailable GPU metric must report < 0f for N/A UI fallback", snap60.medianGpuMs < 0f)
    }

    @Test
    fun `verify Step 4B continuous beam progress, kinetic impulse, color modes, and light-red backdrop contrast`() {
        val line = com.clawdbridge.app.lyrics.LyricsLine(
            timeMs = 10_000L,
            text = "Glowing beam across lyrics line",
            words = listOf(
                com.clawdbridge.app.lyrics.LyricWord(10_000L, "Glowing "),
                com.clawdbridge.app.lyrics.LyricWord(10_600L, "beam "),
                com.clawdbridge.app.lyrics.LyricWord(11_200L, "across "),
                com.clawdbridge.app.lyrics.LyricWord(12_000L, "lyrics "),
                com.clawdbridge.app.lyrics.LyricWord(12_800L, "line")
            )
        )
        val schedule = com.clawdbridge.app.ui.components.buildLyricSweepSchedule(
            line = line,
            nextLineTimeMs = 14_000L,
            durationMs = 180_000L
        )
        assertEquals(0f, schedule.evalContinuousProgress(9_900L), 1e-4f)
        val p1 = schedule.evalContinuousProgress(11_000L)
        val p2 = schedule.evalContinuousProgress(12_500L)
        assertTrue("Continuous beam progress must advance smoothly ($p1 < $p2)", p1 in 0.1f..0.6f && p2 > p1)
        assertEquals(1f, schedule.evalContinuousProgress(14_000L), 1e-4f)

        assertEquals(0f, com.clawdbridge.app.ui.components.computeKineticImpulse(0f), 1e-4f)
        assertTrue("Mid kinetic impulse should peak smoothly", com.clawdbridge.app.ui.components.computeKineticImpulse(0.45f) > 0.7f)
        assertEquals(0f, com.clawdbridge.app.ui.components.computeKineticImpulse(1f), 1e-4f)

        // Default WHITE mode stays classic white
        val whiteConfig = com.clawdbridge.app.state.PlayerStyleConfig()
        val whiteResolved = com.clawdbridge.app.ui.components.resolveLyricsPalette(
            styleConfig = whiteConfig,
            hasMedia = true,
            accentColorHex = "#F5F5F5",
            accentColorsHex = listOf("#FFFFFF", "#E5E7EB"),
            extendedColorsHex = listOf("#F8FAFC", "#E2E8F0"),
            playerAccent = androidx.compose.ui.graphics.Color.White,
            dot1 = androidx.compose.ui.graphics.Color.White,
            dot2 = androidx.compose.ui.graphics.Color(0xFFE2E8F0),
            dot3 = androidx.compose.ui.graphics.Color(0xFFCBD5E1),
            backgroundStyle = com.clawdbridge.app.state.BackgroundStyle.MESH_SILK,
            backdropMeanLuminance = 0.85f,
            backdropBrightFraction = 0.92f,
            backdropPeakLuminance = 0.96f
        )
        assertEquals(androidx.compose.ui.graphics.Color.White, whiteResolved.primaryColor)
        assertFalse(whiteResolved.isDarkText)

        // AUTO_CONTRAST on light cover -> deep dark text + soft backlight glow
        val autoLight = com.clawdbridge.app.ui.components.resolveLyricsPalette(
            styleConfig = whiteConfig.copy(
                lyricsColorMode = com.clawdbridge.app.state.LyricsColorMode.AUTO_CONTRAST,
                lyricsDarkTextThreshold = 0.48f
            ),
            hasMedia = true,
            accentColorHex = "#F5F5F5",
            accentColorsHex = listOf("#FFFFFF", "#E5E7EB"),
            extendedColorsHex = listOf("#F8FAFC", "#E2E8F0"),
            playerAccent = androidx.compose.ui.graphics.Color(0xFFCBD5E1),
            dot1 = androidx.compose.ui.graphics.Color.White,
            dot2 = androidx.compose.ui.graphics.Color(0xFFE2E8F0),
            dot3 = androidx.compose.ui.graphics.Color(0xFFCBD5E1),
            backgroundStyle = com.clawdbridge.app.state.BackgroundStyle.APPLE_MUSIC,
            backdropMeanLuminance = 0.80f,
            backdropBrightFraction = 0.88f,
            backdropPeakLuminance = 0.95f
        )
        assertTrue("Light cover under AUTO_CONTRAST must switch to dark text", autoLight.isDarkText)
        assertTrue("Dark text backlight glow must scale down opacity", autoLight.glowAlphaMultiplier < 0.7f)

        // Red-black cover with lower dark threshold -> switches to dark text + preserves vivid red backdrop
        val redBlackScore = com.clawdbridge.app.ui.components.computeCoverBrightnessScore(
            hasMedia = true,
            backgroundMode = com.clawdbridge.app.state.PlayerBackgroundMode.GRADIENT,
            backgroundStyle = com.clawdbridge.app.state.BackgroundStyle.MESH_SILK,
            meanLuminance = 0.24f,
            brightFraction = 0.18f,
            peakLuminance = 0.55f,
            paletteHexes = listOf("#DC2626", "#180404")
        )
        assertTrue("Red-black cover brightness score ($redBlackScore) must exceed dark obsidian (0.12)", redBlackScore > 0.30f)

        val lightBackdropScrim = com.clawdbridge.app.ui.theme.computeAdaptiveBackdropScrimAlpha(
            isBrightCover = true,
            meanLuminance = 0.82f,
            brightFraction = 0.90f,
            peakLuminance = 0.96f,
            vibrancyFloat = 0.55f,
            preferLightBackdrop = true
        )
        assertTrue("preferLightBackdrop must keep scrim low (was $lightBackdropScrim) so black text stays crisp", lightBackdropScrim <= 0.14f)

        // COVER_GRADIENT returns 3 gradient stops; CUSTOM respects user gradient
        val coverGrad = com.clawdbridge.app.ui.components.resolveLyricsPalette(
            styleConfig = whiteConfig.copy(lyricsColorMode = com.clawdbridge.app.state.LyricsColorMode.COVER_GRADIENT),
            hasMedia = true,
            accentColorHex = "#EF4444",
            accentColorsHex = listOf("#EF4444", "#3B82F6", "#10B981"),
            extendedColorsHex = listOf("#EF4444", "#3B82F6", "#10B981"),
            playerAccent = androidx.compose.ui.graphics.Color(0xFFEF4444),
            dot1 = androidx.compose.ui.graphics.Color(0xFFEF4444),
            dot2 = androidx.compose.ui.graphics.Color(0xFF3B82F6),
            dot3 = androidx.compose.ui.graphics.Color(0xFF10B981),
            backgroundStyle = com.clawdbridge.app.state.BackgroundStyle.MESH_SILK,
            backdropMeanLuminance = 0.22f,
            backdropBrightFraction = 0.10f,
            backdropPeakLuminance = 0.45f
        )
        assertTrue(coverGrad.isGradient && coverGrad.colors.size == 3)

        val customGrad = com.clawdbridge.app.ui.components.resolveLyricsPalette(
            styleConfig = whiteConfig.copy(
                lyricsColorMode = com.clawdbridge.app.state.LyricsColorMode.CUSTOM,
                lyricsCustomColorsHex = listOf("#38BDF8", "#F472B6")
            ),
            hasMedia = true,
            accentColorHex = "#10B981",
            accentColorsHex = emptyList(),
            extendedColorsHex = emptyList(),
            playerAccent = androidx.compose.ui.graphics.Color(0xFF10B981),
            dot1 = androidx.compose.ui.graphics.Color(0xFF10B981),
            dot2 = androidx.compose.ui.graphics.Color(0xFF10B981),
            dot3 = androidx.compose.ui.graphics.Color(0xFF10B981),
            backgroundStyle = com.clawdbridge.app.state.BackgroundStyle.MESH_SILK,
            backdropMeanLuminance = 0.20f,
            backdropBrightFraction = 0.10f,
            backdropPeakLuminance = 0.40f
        )
        assertTrue(customGrad.isGradient && customGrad.colors.size == 2)
    }

    @Test
    fun `verify AppleMusicCoverBackdrop 5-color palette preserves blacks and separates colors on 50-50 BW and Black-Red`() {
        fun srgbLuma(c: androidx.compose.ui.graphics.Color): Float =
            0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue

        // 1. Monochrome / dark cover keeps #050508 deep black & #14161D / #6C7382 / #B8C0CC waves
        val monoPalette = com.clawdbridge.app.ui.theme.computeAppleMusicLiquidPalette(
            isTrackActive = true,
            accentColorHex = "#E5E5E5",
            accentColorsHex = listOf("#141414", "#737373", "#E5E5E5"),
            extendedColorsHex = listOf("#181818", "#525252", "#A8A8A8"),
            gridColorsHex = listOf("#0B0B0C", "#161618", "#2E2E30", "#0E0E10", "#68686C", "#9A9AA0", "#111112", "#38383B", "#080809"),
            vibrancyFloat = 0.55f
        )
        assertEquals(6, monoPalette.size)
        val monoLum0 = srgbLuma(monoPalette[0]) // uBaseDark
        val monoLum3 = srgbLuma(monoPalette[3]) // uShadow
        val monoLum1 = srgbLuma(monoPalette[1]) // uColor1
        val monoLum2 = srgbLuma(monoPalette[2]) // uColor2
        val monoLum4 = srgbLuma(monoPalette[4]) // uHighlight
        assertTrue("uBaseDark must stay genuine deep black on B&W cover (lum=$monoLum0)", monoLum0 < 0.06f)
        assertTrue("uShadow must stay genuine deep shadow on B&W cover (lum=$monoLum3)", monoLum3 < 0.10f)
        assertTrue("uColor2 must stay markedly lighter than uColor1 ($monoLum2 vs $monoLum1)", monoLum2 - monoLum1 > 0.20f)
        assertTrue("B&W contrast range between uBaseDark & highlight wave must stay wide", monoLum4 - monoLum0 > 0.35f)

        // 2. Dark + red + cyan spatial cover keeps real dark shadow anchors AND vibrant contrasting waves
        val vividPalette = com.clawdbridge.app.ui.theme.computeAppleMusicLiquidPalette(
            isTrackActive = true,
            accentColorHex = "#DC2626",
            accentColorsHex = listOf("#DC2626", "#06B6D4", "#090B10"),
            extendedColorsHex = listOf("#DC2626", "#06B6D4", "#F59E0B", "#0B0D12"),
            gridColorsHex = listOf("#090B0F", "#B91C1C", "#08090D", "#DC2626", "#101218", "#06B6D4", "#0A0C10", "#EF4444", "#07090C"),
            vibrancyFloat = 0.70f
        )
        assertEquals(6, vividPalette.size)
        val darkLum0 = srgbLuma(vividPalette[0])
        assertTrue("Dark+crimson cover must keep true dark uBaseDark (lum=$darkLum0)", darkLum0 < 0.08f)
        assertTrue("uColor1 must preserve strong red channel", vividPalette[1].red > vividPalette[1].blue + 0.20f)
        assertTrue("uColor2 must pull distinct non-red cyan/amber tone", vividPalette[2].green > 0.35f || vividPalette[2].blue > 0.35f)

        // 3. End-to-end 50% #000000 + 50% #FFFFFF cover via SmartColorExtractor -> computeAppleMusicLiquidPalette
        val bwPixels = IntArray(32 * 32) { idx ->
            val x = idx % 32
            if (x < 16) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        val bwSmart = com.clawdbridge.app.media.SmartColorExtractor.extractFromPixels(bwPixels, 32, 32)
        assertTrue("50/50 B&W cover must be classified monochrome", bwSmart.isMonochrome)
        assertTrue("50/50 B&W darkPixelRatio >= 0.45", bwSmart.darkPixelRatio >= 0.45f)
        val bw5Color = com.clawdbridge.app.ui.theme.computeAppleMusicLiquidPalette(
            isTrackActive = true,
            accentColorHex = String.format("#%06X", bwSmart.playerAccentRgb),
            accentColorsHex = bwSmart.paletteTriadRgb.map { String.format("#%06X", it) },
            extendedColorsHex = bwSmart.paletteExtendedRgb.map { String.format("#%06X", it) },
            gridColorsHex = bwSmart.spatialGrid3x3Rgb.map { String.format("#%06X", it) },
            vibrancyFloat = 0.55f
        )
        val bwBaseLum = srgbLuma(bw5Color[0])
        assertTrue("50/50 B&W uBaseDark luma must be < 0.08 (was $bwBaseLum)", bwBaseLum < 0.08f)
        assertTrue(
            "50/50 B&W uColor1 and uColor2 must meaningfully differ in lightness",
            kotlin.math.abs(srgbLuma(bw5Color[2]) - srgbLuma(bw5Color[1])) > 0.20f
        )
        assertTrue("50/50 B&W must not collapse into flat #343430", bw5Color[1] != androidx.compose.ui.graphics.Color(0xFF343430))

        // 4. End-to-end 50% #000000 + 50% #FF0000 cover via SmartColorExtractor -> computeAppleMusicLiquidPalette
        val brPixels = IntArray(32 * 32) { idx ->
            val y = idx / 32
            if (y < 16) 0xFF000000.toInt() else 0xFFFF0000.toInt()
        }
        val brSmart = com.clawdbridge.app.media.SmartColorExtractor.extractFromPixels(brPixels, 32, 32)
        assertFalse("50/50 Black+Red cover must NOT be monochrome", brSmart.isMonochrome)
        assertTrue("50/50 Black+Red darkPixelRatio >= 0.45", brSmart.darkPixelRatio >= 0.45f)
        val br5Color = com.clawdbridge.app.ui.theme.computeAppleMusicLiquidPalette(
            isTrackActive = true,
            accentColorHex = String.format("#%06X", brSmart.playerAccentRgb),
            accentColorsHex = brSmart.paletteTriadRgb.map { String.format("#%06X", it) },
            extendedColorsHex = brSmart.paletteExtendedRgb.map { String.format("#%06X", it) },
            gridColorsHex = brSmart.spatialGrid3x3Rgb.map { String.format("#%06X", it) },
            vibrancyFloat = 0.55f
        )
        val brBaseLum = srgbLuma(br5Color[0])
        assertTrue("50/50 Black+Red uBaseDark luma must be < 0.08 (was $brBaseLum)", brBaseLum < 0.08f)
        assertTrue("50/50 Black+Red uColor1 must retain strong crimson/red channel", br5Color[1].red > br5Color[1].green + 0.25f)
        val c1Lch = com.clawdbridge.app.ui.theme.ContrastGuard.rgbToOklch(
            (((br5Color[1].red * 255f).toInt() shl 16) or ((br5Color[1].green * 255f).toInt() shl 8) or (br5Color[1].blue * 255f).toInt())
        )
        val c2Lch = com.clawdbridge.app.ui.theme.ContrastGuard.rgbToOklch(
            (((br5Color[2].red * 255f).toInt() shl 16) or ((br5Color[2].green * 255f).toInt() shl 8) or (br5Color[2].blue * 255f).toInt())
        )
        val rawHueDiff = kotlin.math.abs(c1Lch.h - c2Lch.h)
        val hueDiff = kotlin.math.min(rawHueDiff, 360f - rawHueDiff)
        assertTrue(
            "Single-hue Black+Red MUST NOT invent orange/magenta hue-shifts (hueDiff=$hueDiff, dL=${kotlin.math.abs(c1Lch.l - c2Lch.l)})",
            hueDiff <= 12f && kotlin.math.abs(c1Lch.l - c2Lch.l) >= 0.12f
        )
        assertTrue("uColor1 and uColor2 must never collapse into identical colors", br5Color[1] != br5Color[2])

        // 5. Tonal Oklab gradient stops keep pure crimson velvety instead of muddy sRGB brown, AND return 7 stops on monochrome
        val tonalStops = com.clawdbridge.app.ui.theme.buildTonalOklabGradientStops(
            topDominant = androidx.compose.ui.graphics.Color(0xFFD91E2A),
            opposingAccent = androidx.compose.ui.graphics.Color(0xFFB5175B),
            luminousEdge = androidx.compose.ui.graphics.Color(0xFFF05545),
            vibrancyFloat = 0.55f
        )
        assertEquals(7, tonalStops.size)
        tonalStops.forEach { stop ->
            assertTrue("Tonal crimson Oklab stops must stay red-dominant, not brown ($stop)", stop.red > stop.green * 1.35f)
        }
        val monoTonalStops = com.clawdbridge.app.ui.theme.buildTonalOklabGradientStops(
            topDominant = androidx.compose.ui.graphics.Color(0xFF888888),
            opposingAccent = androidx.compose.ui.graphics.Color(0xFF404040),
            luminousEdge = androidx.compose.ui.graphics.Color(0xFFD4D4D4),
            vibrancyFloat = 0.55f
        )
        assertEquals("Monochrome Tonal Oklab stops must also return all 7 stops", 7, monoTonalStops.size)

        // 6. Lissajous motion frames stay bounded and moving over time
        val fA = com.clawdbridge.app.ui.theme.computeAppleLiquidMotionFrame(1.5f)
        val fB = com.clawdbridge.app.ui.theme.computeAppleLiquidMotionFrame(4.2f)
        assertTrue(kotlin.math.abs(fA.x0 - fB.x0) > 0.05f || kotlin.math.abs(fA.y0 - fB.y0) > 0.05f)
        assertTrue(kotlin.math.abs(fA.x1 - fB.x1) > 0.05f || kotlin.math.abs(fA.y1 - fB.y1) > 0.05f)
        assertTrue(kotlin.math.abs(fA.x2 - fB.x2) > 0.05f || kotlin.math.abs(fA.y2 - fB.y2) > 0.05f)
        assertTrue(listOf(fA.x0, fA.x1, fA.x2, fA.x3, fA.x4, fA.x5, fA.y0, fA.y1, fA.y2, fA.y3, fA.y4, fA.y5).all { kotlin.math.abs(it) <= 1.0f })
    }

    @Test
    fun `verify all 4 gradient modes enforce zero invented hue-shift, bounded Blur pendulum, 4-layer twist, and 3x3 real Mesh Silk`() {
        fun srgbLuma(c: androidx.compose.ui.graphics.Color): Float =
            0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue

        // 1. Mode BLUR: scale breathing [1.12..1.26], pendulum tilt [-7..+7], NO 360 clockwise wheel
        val blurAngles1 = mutableListOf<Float>()
        for (step in 0..80) {
            val frame = com.clawdbridge.app.ui.theme.computeBlurMotionFrame(step * 0.5f)
            assertTrue("Blur layer 1 scale must breathe within 1.12..1.26 (was ${frame.scale1})", frame.scale1 in 1.119f..1.261f)
            assertTrue("Blur layer 2 scale must stay within 1.35..1.53 (was ${frame.scale2})", frame.scale2 in 1.35f..1.53f)
            assertTrue("Blur layer 1 angle must stay within -7..+7 deg (was ${frame.angle1Deg})", frame.angle1Deg in -7.01f..7.01f)
            assertTrue("Blur layer 2 angle must stay within -7..+7 deg (was ${frame.angle2Deg})", frame.angle2Deg in -7.01f..7.01f)
            blurAngles1 += frame.angle1Deg
        }
        assertTrue("Pendulum must reverse direction (negative & positive angles)", blurAngles1.min() < -3f && blurAngles1.max() > 3f)

        // 2. Mode APPLE_MUSIC: 4 multi-scale transforms + 2 moving vortex twist centers + contrastive cover blur map
        val tw0 = com.clawdbridge.app.ui.theme.computeAppleLiquidTwistMotion(0.5f)
        val tw1 = com.clawdbridge.app.ui.theme.computeAppleLiquidTwistMotion(4.5f)
        assertEquals(4, tw0.layers.size)
        assertTrue("Layer 2 orbital center must glide across elliptical orbit", kotlin.math.hypot(tw1.orbiter2Offset.x - tw0.orbiter2Offset.x, tw1.orbiter2Offset.y - tw0.orbiter2Offset.y) > 0.08f)
        assertTrue("Vortex twist center 0 angle must evolve smoothly", kotlin.math.abs(tw1.twist0.angleRad - tw0.twist0.angleRad) > 0.2f)

        // Contrastive blurred cover color map retains true black shadows and vivid red accents
        val brMapIn = IntArray(64 * 64) { idx ->
            if ((idx / 64) < 32) 0xFF000000.toInt() else 0xFFFF0000.toInt()
        }
        val brMapOut = com.clawdbridge.app.media.ArtworkBlurHelper.buildContrastiveLiquidColorMapPixels(brMapIn, 64, 64)
        val topBlackPx = brMapOut[2 * 64 + 32]
        val botRedPx = brMapOut[61 * 64 + 32]
        assertTrue("Top black region must remain deeply black (R=${(topBlackPx ushr 16) and 0xFF})", ((topBlackPx ushr 16) and 0xFF) < 16)
        assertTrue("Bottom crimson region must remain vivid red (R=${(botRedPx ushr 16) and 0xFF}, G=${(botRedPx ushr 8) and 0xFF})", ((botRedPx ushr 16) and 0xFF) > 220 && ((botRedPx ushr 8) and 0xFF) < 20)

        // 3. Mode MESH_SILK: real 3x3 sector grid preserves black corners & exact crimson hue (zero orange shift)
        val realGrid9 = listOf(
            "#050506", "#DC2626", "#08080A",
            "#B91C1C", "#EF4444", "#991B1B",
            "#040405", "#7F1D1D", "#060608"
        )
        val resolvedGrid9 = com.clawdbridge.app.ui.theme.computeGridNinePalette(
            isTrackActive = true,
            gridColorsHex = realGrid9,
            extendedFallback = emptyList(),
            vibrancyFloat = 0.65f
        )
        assertEquals(9, resolvedGrid9.size)
        assertTrue("Top-left black corner must remain deeply dark (luma=${srgbLuma(resolvedGrid9[0])})", srgbLuma(resolvedGrid9[0]) < 0.08f)
        assertTrue("Bottom-right black corner must remain deeply dark (luma=${srgbLuma(resolvedGrid9[8])})", srgbLuma(resolvedGrid9[8]) < 0.08f)
        assertTrue("Center crimson sector must stay red-dominant", resolvedGrid9[4].red > resolvedGrid9[4].green + 0.30f)

        // Single-hue Black+Red across MeshSilkPalette & CloudPalette must NEVER invent orange/yellow/magenta hues
        val singleRedMesh = com.clawdbridge.app.ui.theme.computeMeshSilkPalette(
            isTrackActive = true,
            accentColorHex = "#E11D24",
            accentColorsHex = listOf("#E11D24", "#08080A", "#991B1B"),
            extendedColorsHex = listOf("#E11D24", "#991B1B", "#08080A"),
            vibrancyFloat = 0.65f
        )
        val baseHue = com.clawdbridge.app.ui.theme.ContrastGuard.rgbToOklch(0xE11D24).h
        singleRedMesh.forEach { color ->
            val lch = com.clawdbridge.app.ui.theme.ContrastGuard.rgbToOklch(
                (((color.red * 255f).toInt() shl 16) or ((color.green * 255f).toInt() shl 8) or (color.blue * 255f).toInt())
            )
            if (lch.c > 0.06f) {
                val rawD = kotlin.math.abs(lch.h - baseHue)
                val diff = kotlin.math.min(rawD, 360f - rawD)
                assertTrue("MeshSilk single-hue red must not shift hue (diff=$diff)", diff <= 12f)
            }
        }
        val singleRedClouds = com.clawdbridge.app.ui.theme.computeCloudPalette(
            isTrackActive = true,
            accentColorHex = "#E11D24",
            accentColorsHex = listOf("#E11D24", "#991B1B", "#7F1D1D"),
            vibrancyFloat = 0.65f
        )
        val baseHslH = com.clawdbridge.app.ui.theme.ContrastGuard.rgbToHsl(0xE11D24).h
        singleRedClouds.forEach { color ->
            val rgb = (((color.red * 255f).toInt() shl 16) or ((color.green * 255f).toInt() shl 8) or (color.blue * 255f).toInt())
            val hsl = com.clawdbridge.app.ui.theme.ContrastGuard.rgbToHsl(rgb)
            if (hsl.s > 0.15f) {
                val rawD = kotlin.math.abs(hsl.h - baseHslH)
                val diff = kotlin.math.min(rawD, 360f - rawD)
                assertTrue("CloudPalette must not inject +6deg hue shift (diff=$diff)", diff <= 4f)
            }
        }

        // 4. Apple Liquid ultra-soft 64x64 color map completely dissolves fine faces/text/checkerboard details
        assertEquals(64, com.clawdbridge.app.media.ArtworkBlurHelper.APPLE_LIQUID_MAP_SIZE)
        assertEquals(10, com.clawdbridge.app.media.ArtworkBlurHelper.APPLE_LIQUID_BLUR_RADIUS)
        assertEquals(4, com.clawdbridge.app.media.ArtworkBlurHelper.APPLE_LIQUID_BLUR_PASSES)
        val detailMapIn = IntArray(64 * 64) { idx ->
            val x = idx % 64
            val y = idx / 64
            if (x in 16..47 && y in 16..47) {
                // Fine 4x4 checkerboard simulating sharp eyes/letters inside cover center
                if (((x / 4) + (y / 4)) % 2 == 0) 0xFFFFFFFF.toInt() else 0xFF101018.toInt()
            } else {
                0xFF220810.toInt()
            }
        }
        val detailMapOut = com.clawdbridge.app.media.ArtworkBlurHelper.buildContrastiveLiquidColorMapPixels(detailMapIn, 64, 64)
        var centerMinR = 255
        var centerMaxR = 0
        for (y in 24..40) {
            for (x in 24..40) {
                val r = (detailMapOut[y * 64 + x] ushr 16) and 0xFF
                if (r < centerMinR) centerMinR = r
                if (r > centerMaxR) centerMaxR = r
            }
        }
        assertTrue(
            "64x64 4-pass r=10 color map must completely dissolve 4x4 high-frequency contours (spread=${centerMaxR - centerMinR})",
            (centerMaxR - centerMinR) <= 18
        )

        // 5. Mode TONAL: extracts 4 real cover spatial zones (deepBase, upper, center, lower) with zero hue-shift & builds 9 Oklab stops
        val multiZoneGrid = listOf(
            androidx.compose.ui.graphics.Color(0xFF060608),
            androidx.compose.ui.graphics.Color(0xFFD91E2A),
            androidx.compose.ui.graphics.Color(0xFF1A1216),
            androidx.compose.ui.graphics.Color(0xFF8C1420),
            androidx.compose.ui.graphics.Color(0xFFE84A5F),
            androidx.compose.ui.graphics.Color(0xFF451018),
            androidx.compose.ui.graphics.Color(0xFF040406),
            androidx.compose.ui.graphics.Color(0xFF6B1028),
            androidx.compose.ui.graphics.Color(0xFF08080A)
        )
        val fourZones = com.clawdbridge.app.ui.theme.selectTonalFourZoneColors(
            gridColors = multiZoneGrid,
            extendedColors = listOf(
                androidx.compose.ui.graphics.Color(0xFF060608),
                androidx.compose.ui.graphics.Color(0xFFD91E2A),
                androidx.compose.ui.graphics.Color(0xFF6B1028)
            ),
            cloudColors = listOf(
                androidx.compose.ui.graphics.Color(0xFFD91E2A),
                androidx.compose.ui.graphics.Color(0xFF6B1028)
            ),
            isTrackActive = true
        )
        assertTrue("Tonal deepBase must stay deeply dark (luma=${srgbLuma(fourZones.deepBase)})", srgbLuma(fourZones.deepBase) < 0.05f)
        assertTrue("Tonal upperTone must stay red-dominant", fourZones.upperTone.red > fourZones.upperTone.green * 2f)
        assertTrue("Tonal centerAccent must preserve bright coral/red focal zone", fourZones.centerAccent.red > 0.75f)
        assertTrue("Tonal lowerSecondary must preserve deep crimson/berry bottom zone", fourZones.lowerSecondary.red > fourZones.lowerSecondary.green * 2f)

        val nineTonalStops = com.clawdbridge.app.ui.theme.buildTonalOklabGradientStops(
            topDominant = fourZones.upperTone,
            opposingAccent = fourZones.lowerSecondary,
            luminousEdge = fourZones.centerAccent,
            vibrancyFloat = 0.65f,
            deepBase = fourZones.deepBase,
            centerAccent = fourZones.centerAccent
        )
        assertEquals(9, nineTonalStops.size)
        nineTonalStops.drop(1).dropLast(1).forEach { stop ->
            assertTrue("9-stop crimson Oklab gradient must stay red-dominant, not brown ($stop)", stop.red > stop.green * 1.25f)
        }
        val monoNineStops = com.clawdbridge.app.ui.theme.buildTonalOklabGradientStops(
            topDominant = androidx.compose.ui.graphics.Color(0xFF8A8A8A),
            opposingAccent = androidx.compose.ui.graphics.Color(0xFF424242),
            luminousEdge = androidx.compose.ui.graphics.Color(0xFFC8C8C8),
            vibrancyFloat = 0.55f,
            deepBase = androidx.compose.ui.graphics.Color(0xFF060709),
            centerAccent = androidx.compose.ui.graphics.Color(0xFFB4B4B4)
        )
        assertEquals(9, monoNineStops.size)
    }

    @Test
    fun `verify COVER_GRADIENT text colors follow currently active background gradient and mode`() {
        val applePalette = listOf(
            androidx.compose.ui.graphics.Color(0xFF060810),
            androidx.compose.ui.graphics.Color(0xFFEC4899),
            androidx.compose.ui.graphics.Color(0xFF38BDF8),
            androidx.compose.ui.graphics.Color(0xFF1E1B4B),
            androidx.compose.ui.graphics.Color(0xFFFDE047),
            androidx.compose.ui.graphics.Color(0xFF28183A)
        )
        val meshPalette = listOf(
            androidx.compose.ui.graphics.Color(0xFF07120E),
            androidx.compose.ui.graphics.Color(0xFF10B981),
            androidx.compose.ui.graphics.Color(0xFF22D3EE),
            androidx.compose.ui.graphics.Color(0xFF0B1F1B),
            androidx.compose.ui.graphics.Color(0xFFA7F3D0),
            androidx.compose.ui.graphics.Color(0xFF0D4C3E)
        )
        val gridPalette = listOf(
            androidx.compose.ui.graphics.Color(0xFF060A08),
            androidx.compose.ui.graphics.Color(0xFF10B981),
            androidx.compose.ui.graphics.Color(0xFF064E3B),
            androidx.compose.ui.graphics.Color(0xFF059669),
            androidx.compose.ui.graphics.Color(0xFF34D399),
            androidx.compose.ui.graphics.Color(0xFF047857),
            androidx.compose.ui.graphics.Color(0xFF06281E),
            androidx.compose.ui.graphics.Color(0xFF22D3EE),
            androidx.compose.ui.graphics.Color(0xFF060A08)
        )
        val tonalStops = listOf(
            androidx.compose.ui.graphics.Color(0xFF08050A),
            androidx.compose.ui.graphics.Color(0xFF2E1065),
            androidx.compose.ui.graphics.Color(0xFF9333EA),
            androidx.compose.ui.graphics.Color(0xFFC026D3),
            androidx.compose.ui.graphics.Color(0xFFF43F5E),
            androidx.compose.ui.graphics.Color(0xFFFB7185),
            androidx.compose.ui.graphics.Color(0xFFF97316),
            androidx.compose.ui.graphics.Color(0xFF431407),
            androidx.compose.ui.graphics.Color(0xFF08050A)
        )

        fun resolveFor(
            mode: com.clawdbridge.app.state.PlayerBackgroundMode,
            style: com.clawdbridge.app.state.BackgroundStyle
        ) = com.clawdbridge.app.ui.components.resolveLyricsPalette(
            styleConfig = com.clawdbridge.app.state.PlayerStyleConfig(
                backgroundMode = mode,
                lyricsColorMode = com.clawdbridge.app.state.LyricsColorMode.COVER_GRADIENT
            ),
            hasMedia = true,
            accentColorHex = "#EF4444",
            accentColorsHex = listOf("#EF4444", "#3B82F6", "#F59E0B"),
            extendedColorsHex = listOf("#EF4444", "#3B82F6", "#F59E0B"),
            playerAccent = androidx.compose.ui.graphics.Color(0xFFEF4444),
            dot1 = androidx.compose.ui.graphics.Color(0xFFEF4444),
            dot2 = androidx.compose.ui.graphics.Color(0xFF3B82F6),
            dot3 = androidx.compose.ui.graphics.Color(0xFFF59E0B),
            backgroundStyle = style,
            backdropMeanLuminance = 0.20f,
            backdropBrightFraction = 0.12f,
            backdropPeakLuminance = 0.42f,
            appleLiquidPalette = applePalette,
            meshSilkPalette = meshPalette,
            gridNinePalette = gridPalette,
            tonalStops = tonalStops
        )

        val appleGrad = resolveFor(
            com.clawdbridge.app.state.PlayerBackgroundMode.GRADIENT,
            com.clawdbridge.app.state.BackgroundStyle.APPLE_MUSIC
        )
        val meshGrad = resolveFor(
            com.clawdbridge.app.state.PlayerBackgroundMode.GRADIENT,
            com.clawdbridge.app.state.BackgroundStyle.MESH_SILK
        )
        val tonalGrad = resolveFor(
            com.clawdbridge.app.state.PlayerBackgroundMode.GRADIENT,
            com.clawdbridge.app.state.BackgroundStyle.TONAL
        )
        val blurGrad = resolveFor(
            com.clawdbridge.app.state.PlayerBackgroundMode.BLUR,
            com.clawdbridge.app.state.BackgroundStyle.APPLE_MUSIC
        )
        val pureBlackGrad = resolveFor(
            com.clawdbridge.app.state.PlayerBackgroundMode.GRADIENT,
            com.clawdbridge.app.state.BackgroundStyle.PURE_BLACK
        )

        assertTrue(appleGrad.isGradient && appleGrad.colors.size == 3)
        assertTrue(meshGrad.isGradient && meshGrad.colors.size == 3)
        assertTrue(tonalGrad.isGradient && tonalGrad.colors.size == 3)
        assertTrue(blurGrad.isGradient && blurGrad.colors.size == 3)
        assertTrue(pureBlackGrad.isGradient && pureBlackGrad.colors.size == 3)

        assertTrue("Apple Music & Mesh Silk text gradients must differ", appleGrad.colors != meshGrad.colors)
        assertTrue("Apple Music & Tonal text gradients must differ", appleGrad.colors != tonalGrad.colors)
        assertTrue("Mesh Silk & Tonal text gradients must differ", meshGrad.colors != tonalGrad.colors)
        assertTrue("Apple Music & Blur text gradients must differ", appleGrad.colors != blurGrad.colors)
        assertTrue("Pure Black & Apple Music text gradients must differ", pureBlackGrad.colors != appleGrad.colors)
        assertEquals(androidx.compose.ui.graphics.Color.White, pureBlackGrad.colors.first())
    }

    @Test
    fun `verify WCAG readability guard, inactive contrast floor, multi-stop glowColors, and clean dark halo`() {
        val redBackdropColor = androidx.compose.ui.graphics.Color(0xFFDC2626)

        // 1. Red-on-Red under AUTO readability guard lifts contrast so active & inactive text don't merge into crimson backdrop
        val redAuto = com.clawdbridge.app.ui.components.resolveLyricsPalette(
            styleConfig = com.clawdbridge.app.state.PlayerStyleConfig(
                backgroundMode = com.clawdbridge.app.state.PlayerBackgroundMode.GRADIENT,
                lyricsColorMode = com.clawdbridge.app.state.LyricsColorMode.CUSTOM,
                lyricsCustomColorsHex = listOf("#EF4444", "#B91C1C"),
                lyricsReadabilityGuard = com.clawdbridge.app.state.LyricsReadabilityGuard.AUTO,
                lyricsAdaptiveContrastEnabled = true
            ),
            hasMedia = true,
            accentColorHex = "#DC2626",
            accentColorsHex = listOf("#DC2626", "#991B1B"),
            extendedColorsHex = listOf("#DC2626", "#991B1B"),
            playerAccent = redBackdropColor,
            dot1 = redBackdropColor,
            dot2 = androidx.compose.ui.graphics.Color(0xFFEF4444),
            dot3 = androidx.compose.ui.graphics.Color(0xFF991B1B),
            backgroundStyle = com.clawdbridge.app.state.BackgroundStyle.MESH_SILK,
            backdropMeanLuminance = 0.24f,
            backdropBrightFraction = 0.15f,
            backdropPeakLuminance = 0.45f
        )
        val rawRedWcag = com.clawdbridge.app.ui.components.computeWcagContrastRatio(
            androidx.compose.ui.graphics.Color(0xFFEF4444),
            redBackdropColor
        )
        val guardedRedWcag = com.clawdbridge.app.ui.components.computeWcagContrastRatio(
            redAuto.primaryColor,
            androidx.compose.ui.graphics.Color(0xFF9E1B1B) // scrim-weighted red surface
        )
        assertTrue(
            "AUTO guard must substantially improve contrast vs raw red-on-red (raw=$rawRedWcag, guarded=$guardedRedWcag)",
            guardedRedWcag > rawRedWcag + 1.5f
        )
        assertTrue(
            "Inactive lines on vivid red backdrop must raise opacity floor or bright tint (alpha=${redAuto.inactiveMinAlpha})",
            redAuto.inactiveMinAlpha >= 0.30f &&
                com.clawdbridge.app.ui.components.computeWcagContrastRatio(redAuto.inactiveColor, androidx.compose.ui.graphics.Color(0xFF9E1B1B)) >= 3.5f
        )

        // 2. OFF guard preserves raw user custom hexes without modification
        val redOff = com.clawdbridge.app.ui.components.resolveLyricsPalette(
            styleConfig = com.clawdbridge.app.state.PlayerStyleConfig(
                backgroundMode = com.clawdbridge.app.state.PlayerBackgroundMode.GRADIENT,
                lyricsColorMode = com.clawdbridge.app.state.LyricsColorMode.CUSTOM,
                lyricsCustomColorsHex = listOf("#EF4444", "#B91C1C"),
                lyricsReadabilityGuard = com.clawdbridge.app.state.LyricsReadabilityGuard.OFF,
                lyricsAdaptiveContrastEnabled = false
            ),
            hasMedia = true,
            accentColorHex = "#DC2626",
            accentColorsHex = listOf("#DC2626"),
            extendedColorsHex = listOf("#DC2626"),
            playerAccent = redBackdropColor,
            dot1 = redBackdropColor,
            dot2 = redBackdropColor,
            dot3 = redBackdropColor,
            backgroundStyle = com.clawdbridge.app.state.BackgroundStyle.MESH_SILK,
            backdropMeanLuminance = 0.24f,
            backdropBrightFraction = 0.15f,
            backdropPeakLuminance = 0.45f
        )
        assertEquals(androidx.compose.ui.graphics.Color(0xFFEF4444), redOff.primaryColor)

        // 3. Gradient text produces matching multi-stop neon glowColors (zero muddy white single tint)
        val neonGrad = com.clawdbridge.app.ui.components.resolveLyricsPalette(
            styleConfig = com.clawdbridge.app.state.PlayerStyleConfig(
                backgroundMode = com.clawdbridge.app.state.PlayerBackgroundMode.GRADIENT,
                lyricsColorMode = com.clawdbridge.app.state.LyricsColorMode.CUSTOM,
                lyricsCustomColorsHex = listOf("#38BDF8", "#A855F7", "#F472B6")
            ),
            hasMedia = false,
            accentColorHex = "#38BDF8",
            accentColorsHex = emptyList(),
            extendedColorsHex = emptyList(),
            playerAccent = androidx.compose.ui.graphics.Color(0xFF38BDF8),
            dot1 = androidx.compose.ui.graphics.Color(0xFF0A0D14),
            dot2 = androidx.compose.ui.graphics.Color(0xFF0A0D14),
            dot3 = androidx.compose.ui.graphics.Color(0xFF0A0D14),
            backgroundStyle = com.clawdbridge.app.state.BackgroundStyle.APPLE_MUSIC,
            backdropMeanLuminance = 0.08f,
            backdropBrightFraction = 0f,
            backdropPeakLuminance = 0.14f
        )
        assertEquals(3, neonGrad.glowColors.size)
        assertTrue("First and third neon glow stops must retain cyan vs pink chroma", neonGrad.glowColors[0] != neonGrad.glowColors[2])
        assertTrue("Neon cyan glow stop must remain cyan-dominant", neonGrad.glowColors[0].blue > neonGrad.glowColors[0].red + 0.15f)

        // 4. Dark/black text suppresses muddy white blotch (glowAlphaMultiplier <= 0.25f)
        val darkAuto = com.clawdbridge.app.ui.components.resolveLyricsPalette(
            styleConfig = com.clawdbridge.app.state.PlayerStyleConfig(
                lyricsColorMode = com.clawdbridge.app.state.LyricsColorMode.AUTO_CONTRAST,
                lyricsDarkTextThreshold = 0.48f
            ),
            hasMedia = true,
            accentColorHex = "#F8FAFC",
            accentColorsHex = listOf("#FFFFFF", "#E2E8F0"),
            extendedColorsHex = listOf("#FFFFFF", "#E2E8F0"),
            playerAccent = androidx.compose.ui.graphics.Color(0xFFCBD5E1),
            dot1 = androidx.compose.ui.graphics.Color.White,
            dot2 = androidx.compose.ui.graphics.Color(0xFFE2E8F0),
            dot3 = androidx.compose.ui.graphics.Color(0xFFCBD5E1),
            backgroundStyle = com.clawdbridge.app.state.BackgroundStyle.APPLE_MUSIC,
            backdropMeanLuminance = 0.86f,
            backdropBrightFraction = 0.92f,
            backdropPeakLuminance = 0.98f
        )
        assertTrue("Light cover must trigger dark obsidian text", darkAuto.isDarkText)
        assertTrue("Dark text must suppress white glow smudge (was ${darkAuto.glowAlphaMultiplier})", darkAuto.glowAlphaMultiplier <= 0.22f)
    }

    @Test
    fun `verify high-res float Gaussian glow padding prevents rectangular edge clipping`() {
        val metrics = com.clawdbridge.app.ui.components.computeGlowBitmapMetrics(
            contentW = 860f,
            contentH = 120f,
            blurPx = 29.4f
        )
        assertTrue("Glow scale should stay high-resolution (>= 0.70f, was ${metrics.scale})", metrics.scale >= 0.70f)
        assertTrue("4-pass Gaussian radius should match wide bloom (>= 12, was ${metrics.radius})", metrics.radius >= 12)
        val bmpPad = (metrics.unscaledPadPx * metrics.scale).toInt()
        assertTrue(
            "Bitmap padding ($bmpPad) must exceed 4*radius (${4 * metrics.radius}) so outer edges stay exact zero",
            bmpPad >= 4 * metrics.radius + 6
        )

        val w = metrics.bmpW
        val h = metrics.bmpH
        val src = FloatArray(w * h)
        val tmp = FloatArray(w * h)
        for (y in bmpPad until (h - bmpPad)) {
            for (x in bmpPad until (w - bmpPad)) {
                src[y * w + x] = 255f
            }
        }
        repeat(4) {
            com.clawdbridge.app.ui.components.boxBlurFloatChannelPass(src, tmp, w, h, metrics.radius)
        }
        for (x in 0 until w) {
            assertEquals("Top edge must remain exact 0 at x=$x", 0f, src[x], 1e-4f)
            assertEquals("Bottom edge must remain exact 0 at x=$x", 0f, src[(h - 1) * w + x], 1e-4f)
        }
        for (y in 0 until h) {
            assertEquals("Left edge must remain exact 0 at y=$y", 0f, src[y * w], 1e-4f)
            assertEquals("Right edge must remain exact 0 at y=$y", 0f, src[y * w + (w - 1)], 1e-4f)
        }
    }

    @Test
    fun `verify readability guard reports when neon gradient is modified or collapsed vs untouched`() {
        val neonStops = listOf("#38BDF8", "#A855F7", "#F472B6")
        val neonOnBrightAuto = com.clawdbridge.app.ui.components.resolveLyricsPalette(
            styleConfig = com.clawdbridge.app.state.PlayerStyleConfig(
                backgroundMode = com.clawdbridge.app.state.PlayerBackgroundMode.GRADIENT,
                lyricsColorMode = com.clawdbridge.app.state.LyricsColorMode.CUSTOM,
                lyricsCustomColorsHex = neonStops,
                lyricsReadabilityGuard = com.clawdbridge.app.state.LyricsReadabilityGuard.AUTO,
                lyricsDarkTextThreshold = 0.48f
            ),
            hasMedia = true,
            accentColorHex = "#E2E8F0",
            accentColorsHex = listOf("#FFFFFF", "#E2E8F0"),
            extendedColorsHex = listOf("#FFFFFF", "#CBD5E1"),
            playerAccent = androidx.compose.ui.graphics.Color(0xFFE2E8F0),
            dot1 = androidx.compose.ui.graphics.Color.White,
            dot2 = androidx.compose.ui.graphics.Color(0xFFE2E8F0),
            dot3 = androidx.compose.ui.graphics.Color(0xFFCBD5E1),
            backgroundStyle = com.clawdbridge.app.state.BackgroundStyle.APPLE_MUSIC,
            backdropMeanLuminance = 0.85f,
            backdropBrightFraction = 0.90f,
            backdropPeakLuminance = 0.98f
        )
        assertTrue(neonOnBrightAuto.isReadabilityModified)
        assertEquals(
            com.clawdbridge.app.ui.components.ReadabilityModificationKind.COLLAPSED_FOR_CONTRAST,
            neonOnBrightAuto.readabilityModificationKind
        )
        assertEquals(3, neonOnBrightAuto.rawColors.size)

        val neonOnBrightOff = com.clawdbridge.app.ui.components.resolveLyricsPalette(
            styleConfig = com.clawdbridge.app.state.PlayerStyleConfig(
                backgroundMode = com.clawdbridge.app.state.PlayerBackgroundMode.GRADIENT,
                lyricsColorMode = com.clawdbridge.app.state.LyricsColorMode.CUSTOM,
                lyricsCustomColorsHex = neonStops,
                lyricsReadabilityGuard = com.clawdbridge.app.state.LyricsReadabilityGuard.OFF,
                lyricsAdaptiveContrastEnabled = false,
                lyricsDarkTextThreshold = 0.48f
            ),
            hasMedia = true,
            accentColorHex = "#E2E8F0",
            accentColorsHex = listOf("#FFFFFF", "#E2E8F0"),
            extendedColorsHex = listOf("#FFFFFF", "#CBD5E1"),
            playerAccent = androidx.compose.ui.graphics.Color(0xFFE2E8F0),
            dot1 = androidx.compose.ui.graphics.Color.White,
            dot2 = androidx.compose.ui.graphics.Color(0xFFE2E8F0),
            dot3 = androidx.compose.ui.graphics.Color(0xFFCBD5E1),
            backgroundStyle = com.clawdbridge.app.state.BackgroundStyle.APPLE_MUSIC,
            backdropMeanLuminance = 0.85f,
            backdropBrightFraction = 0.90f,
            backdropPeakLuminance = 0.98f
        )
        assertFalse(neonOnBrightOff.isReadabilityModified)
        assertEquals(
            com.clawdbridge.app.ui.components.ReadabilityModificationKind.NONE,
            neonOnBrightOff.readabilityModificationKind
        )
    }
}
