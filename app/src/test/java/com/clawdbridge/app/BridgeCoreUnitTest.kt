package com.clawdbridge.app

import android.media.session.PlaybackState
import com.clawdbridge.app.model.NowPlayingData
import com.clawdbridge.app.server.LocalHttpServer
import com.clawdbridge.app.service.MediaListenerService
import com.clawdbridge.app.state.MediaBridgeStateHolder
import com.clawdbridge.app.util.GitHubStorageSupport
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

class BridgeCoreUnitTest {

    @After
    fun tearDownServer() {
        LocalHttpServer.stop()
    }

    /**
     * Lightweight pure-JVM strict JSON parser used to verify that serialized payloads are
     * syntactically valid JSON objects without relying on Android framework stubs.
     */
    private class StrictJsonParser(private val src: String) {
        private var pos = 0

        fun parseObject(): Map<String, Any?> {
            skipWhitespace()
            expect('{')
            val map = linkedMapOf<String, Any?>()
            skipWhitespace()
            if (peek() == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                skipWhitespace()
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        skipWhitespace()
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at index $pos in $src")
                }
            }
        }

        private fun parseValue(): Any? {
            skipWhitespace()
            return when (val ch = peek()) {
                '"' -> parseString()
                '{' -> parseObject()
                '[' -> parseArray()
                't' -> {
                    expectLiteral("true")
                    true
                }
                'f' -> {
                    expectLiteral("false")
                    false
                }
                'n' -> {
                    expectLiteral("null")
                    null
                }
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected char '$ch' at index $pos in $src")
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val list = mutableListOf<Any?>()
            skipWhitespace()
            if (peek() == ']') {
                pos++
                return list
            }
            while (true) {
                list += parseValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at index $pos in $src")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape in $src")
                        when (val esc = src[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) throw IllegalArgumentException("Bad \\u escape at $pos")
                                val hex = src.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("Unknown escape '\\$esc' at $pos")
                        }
                    }
                    else -> {
                        if (ch.code < 0x20) {
                            throw IllegalArgumentException("Unescaped control char ${ch.code} at $pos")
                        }
                        sb.append(ch)
                    }
                }
            }
            throw IllegalArgumentException("Unterminated string in $src")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek() == '-') pos++
            while (pos < src.length && src[pos] in '0'..'9') pos++
            var isFloat = false
            if (pos < src.length && src[pos] == '.') {
                isFloat = true
                pos++
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            val token = src.substring(start, pos)
            return if (isFloat) token.toDouble() else token.toLong()
        }

        private fun expectLiteral(lit: String) {
            if (!src.startsWith(lit, pos)) {
                throw IllegalArgumentException("Expected '$lit' at index $pos in $src")
            }
            pos += lit.length
        }

        private fun expect(expected: Char) {
            if (pos >= src.length || src[pos] != expected) {
                throw IllegalArgumentException("Expected '$expected' at index $pos in $src")
            }
            pos++
        }

        private fun peek(): Char {
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON in $src")
            return src[pos]
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        fun assertAtEnd() {
            skipWhitespace()
            if (pos != src.length) {
                throw IllegalArgumentException("Trailing characters at index $pos in $src")
            }
        }
    }

    private fun parseJsonObject(json: String): Map<String, Any?> {
        val parser = StrictJsonParser(json)
        val obj = parser.parseObject()
        parser.assertAtEnd()
        return obj
    }

    @Test
    fun `toBackupJsonString stays valid UTF-8 JSON within maxBytes across unicode and tight bounds`() {
        val sample = NowPlayingData(
            hasMedia = true,
            player = "com.very.long.custom.package.name.for.player.service.audio",
            artist = "Артист Кириллица 🔥🎶 — Featuring Много Символов " + "Я".repeat(120),
            title = "Длинное Название Трека 🚀✨ (Slowed + Reverb + Remix) " + "Д".repeat(180),
            album = "Альбом",
            positionMs = 45_120L,
            durationMs = 210_000L,
            positionSec = 45.12,
            isPlaying = true,
            positionKnown = true,
            timestamp = 1730868200123L
        )

        listOf(512, 220, 140).forEach { maxBytes ->
            val json = sample.toBackupJsonString(maxBytes)
            val byteLen = json.toByteArray(Charsets.UTF_8).size
            assertTrue("Expected <= $maxBytes UTF-8 bytes, got $byteLen ($json)", byteLen <= maxBytes)

            val parsed = parseJsonObject(json)
            assertEquals(true, parsed["has_media"])
            assertEquals(true, parsed["is_playing"])
        }

        val idle = NowPlayingData(hasMedia = false, isPlaying = false)
        assertEquals("""{"has_media":false,"is_playing":false}""", idle.toBackupJsonString(512))
    }

    @Test
    fun `LocalHttpServer serves routes headers and SSE initial frame cleanly`() {
        val port = LocalHttpServer.startOnPort(0)
        assertTrue("Expected bound ephemeral port > 0, got $port", port > 0)

        // 1. GET /now-playing and GET /
        listOf("/now-playing", "/").forEach { path ->
            val conn = (URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2000
                readTimeout = 2000
            }
            try {
                assertEquals(200, conn.responseCode)
                assertEquals("*", conn.getHeaderField("Access-Control-Allow-Origin"))
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = parseJsonObject(body)
                assertTrue(json.containsKey("has_media"))
                assertTrue(json.containsKey("is_playing"))
            } finally {
                conn.disconnect()
            }
        }

        // 2. GET /artwork (no artwork loaded -> 204)
        run {
            val conn = (URL("http://127.0.0.1:$port/artwork").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2000
                readTimeout = 2000
            }
            try {
                assertEquals(204, conn.responseCode)
                assertEquals("*", conn.getHeaderField("Access-Control-Allow-Origin"))
            } finally {
                conn.disconnect()
            }
        }

        // 3. GET /unknown -> 404 JSON
        run {
            val conn = (URL("http://127.0.0.1:$port/unknown").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2000
                readTimeout = 2000
            }
            try {
                assertEquals(404, conn.responseCode)
                val errBody = conn.errorStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = parseJsonObject(errBody)
                assertEquals("Not Found", json["error"])
                assertEquals("/unknown", json["path"])
            } finally {
                conn.disconnect()
            }
        }

        // 4. OPTIONS preflight -> 204 + CORS headers
        run {
            val conn = (URL("http://127.0.0.1:$port/now-playing").openConnection() as HttpURLConnection).apply {
                requestMethod = "OPTIONS"
                connectTimeout = 2000
                readTimeout = 2000
            }
            try {
                assertEquals(204, conn.responseCode)
                assertEquals("*", conn.getHeaderField("Access-Control-Allow-Origin"))
            } finally {
                conn.disconnect()
            }
        }

        // 5. GET /events -> SSE headers + initial now_playing frame
        run {
            val conn = (URL("http://127.0.0.1:$port/events").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2000
                readTimeout = 2000
            }
            try {
                assertEquals(200, conn.responseCode)
                assertTrue(conn.contentType.orEmpty().contains("text/event-stream"))
                assertEquals("*", conn.getHeaderField("Access-Control-Allow-Origin"))
                val reader = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8))
                val line1 = reader.readLine()
                val line2 = reader.readLine()
                assertEquals("event: now_playing", line1)
                assertTrue("Expected SSE data line, got: $line2", line2?.startsWith("data: ") == true)
                val payload = parseJsonObject(line2!!.removePrefix("data: "))
                assertTrue(payload.containsKey("has_media"))
            } finally {
                conn.disconnect()
            }
        }
    }

    @Test
    fun `MediaListenerService playbackStatePriority orders active transport states correctly`() {
        val playing = MediaListenerService.playbackStatePriority(PlaybackState.STATE_PLAYING)
        val buffering = MediaListenerService.playbackStatePriority(PlaybackState.STATE_BUFFERING)
        val paused = MediaListenerService.playbackStatePriority(PlaybackState.STATE_PAUSED)
        val connecting = MediaListenerService.playbackStatePriority(PlaybackState.STATE_CONNECTING)
        val stopped = MediaListenerService.playbackStatePriority(PlaybackState.STATE_STOPPED)
        val missing = MediaListenerService.playbackStatePriority(null)

        assertTrue(playing > buffering)
        assertTrue(buffering > paused)
        assertTrue(paused > connecting)
        assertTrue(connecting > stopped)
        assertTrue(stopped > missing)
    }

    @Test
    fun `MediaBridgeStateHolder anchor interpolation anti-jitter and grace window behave deterministically`() {
        val anchor = MediaBridgeStateHolder.PositionAnchor(
            hasMedia = true,
            trackIdentity = "com.spotify.music|artist|song",
            baseRawPosMs = 10_000L,
            capturedElapsedMs = 1_000L,
            durationMs = 60_000L,
            playbackSpeed = 1.5f,
            isPlaying = true,
            positionKnown = true,
            syncOffsetMs = 200
        )

        // At +2000ms elapsed, speed 1.5x -> 10000 + 3000 + 200 offset = 13200ms
        assertEquals(13_200L, MediaBridgeStateHolder.computeAnchoredPositionMs(anchor, 3_000L))
        // Clamped to durationMs near end
        assertEquals(60_000L, MediaBridgeStateHolder.computeAnchoredPositionMs(anchor, 50_000L))

        // Small jitter (< 120ms) at same elapsed timestamp does NOT trigger anchor update
        val minorDriftAnchor = anchor.copy(baseRawPosMs = 10_080L)
        assertFalse(
            MediaBridgeStateHolder.shouldUpdateAnchor(anchor, minorDriftAnchor, nowElapsedMs = 1_000L)
        )
        assertFalse(
            MediaBridgeStateHolder.hasMeaningfulTrackOrPlaybackChange(
                NowPlayingData(hasMedia = true, player = "p", artist = "a", title = "t", isPlaying = true),
                NowPlayingData(hasMedia = true, player = "p", artist = "a", title = "t", isPlaying = true),
                anchor,
                minorDriftAnchor,
                nowElapsedMs = 1_000L
            )
        )

        // Drift >= 120ms triggers anchor update
        val majorDriftAnchor = anchor.copy(baseRawPosMs = 10_150L)
        assertTrue(
            MediaBridgeStateHolder.shouldUpdateAnchor(anchor, majorDriftAnchor, nowElapsedMs = 1_000L)
        )

        // Sync offset change counts as meaningful change
        val offsetChanged = anchor.copy(syncOffsetMs = -250)
        assertTrue(
            MediaBridgeStateHolder.shouldUpdateAnchor(anchor, offsetChanged, nowElapsedMs = 1_000L)
        )

        // Grace window check
        assertEquals(
            30_200L,
            MediaBridgeStateHolder.resolveGraceAdjustedPositionMs(
                calculatedPosMs = 5_000L,
                nowElapsedMs = 1_200L,
                graceUntilElapsedMs = 1_650L,
                graceTargetPosMs = 30_000L,
                durationMs = 180_000L,
                isPlaying = true,
                playbackSpeed = 1.0f
            )
        )
    }

    @Test
    fun `GitHubStorageSupport sanitizes traversal and unsafe characters safely`() {
        assertEquals("ClawdBridge_v2.apk", GitHubStorageSupport.sanitizeFileName("../../dir/ClawdBridge:v2.apk"))
        assertEquals("_evil_file.bin", GitHubStorageSupport.sanitizeFileName("""C:\temp\..evil?file.bin"""))
        assertEquals("update.apk", GitHubStorageSupport.sanitizeFileName("   ", defaultName = "update.apk"))
        assertEquals("clawd_plugin.plugin", GitHubStorageSupport.sanitizeFileName("///"))
    }
}
