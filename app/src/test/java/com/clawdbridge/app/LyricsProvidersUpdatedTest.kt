package com.clawdbridge.app

import com.clawdbridge.app.lyrics.LyricsCatalogResolver
import com.clawdbridge.app.lyrics.LyricsSyncMode
import com.clawdbridge.app.network.HostCooldownGuard
import com.clawdbridge.app.network.NetworkCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsProvidersUpdatedTest {

    @Test
    fun `BetterLyrics TTML XML DOM parser extracts word-synced lines and skips translations`() {
        val ttmlXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <body>
                <div>
                  <p begin="00:13.250" end="00:16.500">
                    <span begin="00:13.250" end="00:13.650">I've</span>
                    <span begin="00:13.650" end="00:14.100">been</span>
                    <span begin="00:14.100" end="00:14.700">tryna</span>
                    <span begin="00:14.700" end="00:15.300">call</span>
                    <span ttm:role="x-translation">Я пытался позвонить</span>
                    <span ttm:role="x-roman">Ya pytalsya</span>
                  </p>
                  <p begin="17.10s" end="20.00s">
                    <span>I've been on my own for long enough</span>
                  </p>
                  <p begin="21500ms" end="24000ms">Maybe you can show me how to love</p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val escapedXml = ttmlXml
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
        val wrappedJson = """{"ttml":"$escapedXml"}"""
        val lines = LyricsCatalogResolver.parseUnisonTtml(wrappedJson)
        assertEquals(3, lines.size)

        assertEquals(13_250L, lines[0].timeMs)
        assertEquals("I've been tryna call", lines[0].text)
        assertFalse(lines[0].text.contains("пытался"))
        assertEquals(4, lines[0].words.size)
        assertEquals(13_250L, lines[0].words[0].startMs)
        assertEquals("I've", lines[0].words[0].text.trim())
        assertEquals(14_700L, lines[0].words[3].startMs)
        assertEquals("call", lines[0].words[3].text.trim())

        assertEquals(17_100L, lines[1].timeMs)
        assertEquals("I've been on my own for long enough", lines[1].text)
        assertTrue(lines[1].words.isEmpty())

        assertEquals(21_500L, lines[2].timeMs)
        assertEquals("Maybe you can show me how to love", lines[2].text)
    }

    @Test
    fun `LyricsPlus KPOE JSON parser handles Word syllabus and Line-only responses`() {
        val wordJson = """
            {
              "type": "Word",
              "metadata": {
                "artist": "The Weeknd",
                "title": "Blinding Lights",
                "durationMs": 200040
              },
              "lyrics": [
                {
                  "time": 13200,
                  "duration": 2400,
                  "text": "I've been tryna call",
                  "syllabus": [
                    { "time": 13200, "duration": 400, "text": "I've ", "isBackground": false },
                    { "time": 13600, "duration": 450, "text": "been ", "isBackground": false },
                    { "time": 14050, "duration": 650, "text": "tryna ", "isBackground": false },
                    { "time": 14700, "duration": 900, "text": "call", "isBackground": false },
                    { "time": 14900, "duration": 600, "text": "yeah", "isBackground": true }
                  ]
                },
                {
                  "time": 17000,
                  "duration": 2500,
                  "text": "I've been on my own",
                  "syllabus": [
                    { "time": 17000, "duration": 500, "text": "I've ", "isBackground": false },
                    { "time": 17500, "duration": 2000, "text": "been on my own", "isBackground": false }
                  ]
                },
                {
                  "time": 21000,
                  "duration": 2000,
                  "text": "For long enough",
                  "syllabus": []
                }
              ]
            }
        """.trimIndent()

        val parsedWord = LyricsCatalogResolver.parseLyricsPlusJson(wordJson)
        assertNotNull(parsedWord)
        assertTrue(parsedWord!!.isWordSynced)
        assertEquals("The Weeknd", parsedWord.artist)
        assertEquals("Blinding Lights", parsedWord.title)
        assertEquals(200, parsedWord.durationSec)
        assertEquals(3, parsedWord.lines.size)
        assertEquals(4, parsedWord.lines[0].words.size)
        assertEquals(14_050L, parsedWord.lines[0].words[2].startMs)
        assertEquals("tryna", parsedWord.lines[0].words[2].text.trim())

        val lineOnlyJson = """
            {
              "type": "Line",
              "lyrics": [
                { "time": 1000, "duration": 2000, "text": "Line one" },
                { "time": 3500, "duration": 2000, "text": "Line two" },
                { "time": 6000, "duration": 2000, "text": "Line three" }
              ]
            }
        """.trimIndent()
        val parsedLine = LyricsCatalogResolver.parseLyricsPlusJson(lineOnlyJson)
        assertNotNull(parsedLine)
        assertFalse(parsedLine!!.isWordSynced)
        assertEquals(3, parsedLine.lines.size)
        assertEquals(3500L, parsedLine.lines[1].timeMs)
        assertEquals("Line two", parsedLine.lines[1].text)
    }

    @Test
    fun `Megalobiz parser handles nested divs, span timestamp fallback, and relative or full links`() {
        val searchHtml = """
            <html><body>
              <a href="/lrc/maker/Blinding+Lights+The+Weeknd.12345">Blinding Lights by The Weeknd</a>
              <a href="https://www.megalobiz.com/lrc/maker/Blinding+Lights+The+Weeknd.12345">Duplicate Full Link</a>
              <a href="https://www.megalobiz.com/lrc/maker/After+Hours.9999">The Weeknd - After Hours</a>
            </body></html>
        """.trimIndent()
        val links = LyricsCatalogResolver.parseMegalobizSearchLinks(searchHtml)
        assertEquals(2, links.size)
        assertEquals("/lrc/maker/Blinding+Lights+The+Weeknd.12345", links[0].first)
        assertEquals("Blinding Lights by The Weeknd", links[0].second)
        assertEquals("/lrc/maker/After+Hours.9999", links[1].first)

        val nestedDivHtml = """
            <html><body>
              <div id="lrc_99_details" class="lyrics_details">
                <div class="lrc_meta"><div>[ar:The Weeknd]</div><div>[ti:Blinding Lights]</div></div>
                [00:13.20]I&#8217;ve been tryna call<br/>
                [00:17.10]I've been on my own for long enough<br/>
                [00:21.40]Maybe you can show me how to love
              </div>
            </body></html>
        """.trimIndent()
        val extractedDiv = LyricsCatalogResolver.extractMegalobizLrc(nestedDivHtml)
        assertTrue(extractedDiv.contains("[00:13.20]I’ve been tryna call"))
        assertTrue(extractedDiv.contains("[00:21.40]Maybe you can show me how to love"))

        val spanFallbackHtml = """
            <html><body>
              <span class="lrc_line">[00:13.20]Line one from span</span>
              <span class="lrc_line">[00:17.10]Line two from span</span>
              <span class="lrc_line">[00:21.40]Line three from span</span>
            </body></html>
        """.trimIndent()
        val extractedSpan = LyricsCatalogResolver.extractMegalobizLrc(spanFallbackHtml)
        val spanLines = LyricsCatalogResolver.parseLrcLines(extractedSpan)
        assertEquals(3, spanLines.size)
        assertEquals("Line two from span", spanLines[1].text)
    }

    @Test
    fun `AZLyrics slug builder normalizes leading the, diacritics, punctuation, and skips non-Latin`() {
        assertEquals(
            "https://www.azlyrics.com/lyrics/weeknd/blindinglights.html",
            LyricsCatalogResolver.buildAzLyricsDirectUrl("The Weeknd", "Blinding Lights")
        )
        assertEquals(
            "https://www.azlyrics.com/lyrics/beyonce/crazyinlove.html",
            LyricsCatalogResolver.buildAzLyricsDirectUrl("Beyoncé", "Crazy in Love!")
        )
        assertEquals(
            "https://www.azlyrics.com/lyrics/therapy/dontstopmenow.html",
            LyricsCatalogResolver.buildAzLyricsDirectUrl("Therapy?", "Don't Stop Me Now")
        )
        assertNull(LyricsCatalogResolver.buildAzLyricsDirectUrl("Дмитрий Уткин", "Трек"))
    }

    @Test
    fun `Unison JSON array, NetEase ar-dt fields, Musixmatch richsync, and cooldown routing work properly`() {
        val unisonJson = """
            {
              "lyrics": [
                { "time": 1200, "text": "Line alpha" },
                { "time": 4200, "text": "Line beta" },
                { "time": 7200, "text": "Line gamma" }
              ]
            }
        """.trimIndent()
        val unisonLines = LyricsCatalogResolver.parseUnisonTtml(unisonJson)
        assertEquals(3, unisonLines.size)
        assertEquals(4200L, unisonLines[1].timeMs)
        assertEquals("Line beta", unisonLines[1].text)

        val neteaseJson = """
            {
              "result": {
                "songs": [
                  {
                    "id": 1407551413,
                    "name": "Blinding Lights",
                    "ar": [ { "name": "The Weeknd" } ],
                    "dt": 200040
                  }
                ]
              }
            }
        """.trimIndent()
        val parsedSongs = LyricsCatalogResolver.parseNetEaseSearchSongs(neteaseJson)
        assertEquals(1, parsedSongs.size)
        assertEquals(1407551413L, parsedSongs[0].songId)
        assertEquals("The Weeknd", parsedSongs[0].artist)
        assertEquals(200, parsedSongs[0].durationSec)

        val mxmJson = """
            {
              "message": {
                "header": { "status_code": 200 },
                "body": {
                  "macro_calls": {
                    "track.matcher.get": {
                      "message": { "body": { "track": { "track_id": 1001, "artist_name": "The Weeknd", "track_name": "Blinding Lights", "track_length": 200 } } }
                    },
                    "track.richsync.get": {
                      "message": {
                        "body": {
                          "richsync": {
                            "richsync_body": "[{\"ts\":13.2,\"te\":16.0,\"l\":[{\"c\":\"I've \",\"o\":0.0},{\"c\":\"been \",\"o\":0.4},{\"c\":\"tryna \",\"o\":0.8},{\"c\":\"call\",\"o\":1.3}]},{\"ts\":17.0,\"te\":19.5,\"l\":[{\"c\":\"On \",\"o\":0.0},{\"c\":\"my \",\"o\":0.5},{\"c\":\"own\",\"o\":1.0}]},{\"ts\":20.5,\"te\":23.0,\"l\":[{\"c\":\"For \",\"o\":0.0},{\"c\":\"long\",\"o\":0.6}]}]"
                          }
                        }
                      }
                    }
                  }
                }
              }
            }
            """.trimIndent()
        val plan = LyricsCatalogResolver.buildQueryPlan("The Weeknd", "Blinding Lights")
        val mxmCand = LyricsCatalogResolver.parseMusixmatchMacroResponse(
            mxmJson,
            plan,
            trackDurationSec = 200,
            fallbackHyp = plan.hypotheses.first()
        )
        assertNotNull(mxmCand)
        assertEquals(LyricsSyncMode.WORD_SYNCED, mxmCand!!.syncMode)
        assertEquals(3, mxmCand.lines.size)
        assertEquals("I've been tryna call", mxmCand.lines[0].text)
        assertEquals(14_000L, mxmCand.lines[0].words[2].startMs)

        assertEquals(NetworkCategory.LYRICSPLUS, HostCooldownGuard.resolveCategory("lyricsplus.binimum.org"))
        assertEquals(NetworkCategory.BETTERLYRICS, HostCooldownGuard.resolveCategory("api.betterlyrics.org"))
        assertEquals(NetworkCategory.BETTERLYRICS, HostCooldownGuard.resolveCategory("lyrics-api.boidu.dev"))
        assertEquals(NetworkCategory.BETTERLYRICS, HostCooldownGuard.resolveCategory("lyrics-api.binimum.org"))
        assertEquals(NetworkCategory.UNISON, HostCooldownGuard.resolveCategory("unison.betterlyrics.org"))
        assertEquals(NetworkCategory.UNISON, HostCooldownGuard.resolveCategory("unison.boidu.dev"))
        assertEquals(NetworkCategory.MEGALOBIZ, HostCooldownGuard.resolveCategory("api.megalobiz.com"))

        val nowMs = 5_000_000L
        val retryUntil = HostCooldownGuard.computeCooldownUntilMs(
            httpCode = 429,
            retryAfterHeader = "45",
            rateLimitRemainingHeader = null,
            rateLimitResetHeader = null,
            nowMs = nowMs,
            category = NetworkCategory.MEGALOBIZ
        )
        assertEquals(nowMs + 45_000L, retryUntil)
    }

    @Test
    fun `Megalobiz public API search and lrc JSON parsers handle results, lines array, lrc field, and service tag cleanup`() {
        val searchJson = """
            {
              "results": [
                {
                  "id": 98765,
                  "title": "Blinding Lights",
                  "artist": "The Weeknd",
                  "duration": 200,
                  "duration_diff": 0,
                  "sync": true,
                  "score": 96.5,
                  "url": "https://www.megalobiz.com/lrc/maker/Blinding+Lights.98765",
                  "lrc_url": "/api/public/v1/lrc/98765"
                },
                {
                  "id": "11122",
                  "title": "Blinding Lights (Remix)",
                  "artist": "The Weeknd",
                  "duration": 215,
                  "duration_diff": 15,
                  "sync": false,
                  "score": 60.0,
                  "url": "https://www.megalobiz.com/lrc/maker/Blinding+Lights+Remix.11122",
                  "lrc_url": "https://api.megalobiz.com/api/public/v1/lrc/11122"
                }
              ]
            }
        """.trimIndent()

        val searchItems = LyricsCatalogResolver.parseMegalobizSearchJson(searchJson)
        assertEquals(2, searchItems.size)
        assertEquals("98765", searchItems[0].id)
        assertEquals("Blinding Lights", searchItems[0].title)
        assertEquals("The Weeknd", searchItems[0].artist)
        assertEquals(200, searchItems[0].durationSec)
        assertEquals(0, searchItems[0].durationDiff)
        assertTrue(searchItems[0].sync)
        assertEquals(96.5, searchItems[0].apiScore, 0.01)
        assertEquals("/api/public/v1/lrc/98765", searchItems[0].lrcUrl)
        assertFalse(searchItems[1].sync)

        val lrcWithLinesJson = """
            {
              "id": "98765",
              "artist": "The Weeknd",
              "title": "Blinding Lights",
              "lrc": "[ar:The Weeknd]\n[ti:Blinding Lights]\n[length:03:20]\n[00:12.34]I've been tryna call\n[00:16.50]I've been on my own for long enough\n[00:20.80]Maybe you can show me how to love",
              "lines": [
                { "time_ms": 0, "text": "[ar:The Weeknd]" },
                { "time_ms": 0, "text": "[ti:Blinding Lights]" },
                { "time_ms": 12340, "text": "I've been tryna call" },
                { "time_ms": 16500, "text": "I've been on my own for long enough" },
                { "time_ms": 20800, "text": "Maybe you can show me how to love" }
              ]
            }
        """.trimIndent()

        val payload = LyricsCatalogResolver.parseMegalobizLrcJson(lrcWithLinesJson)
        assertNotNull(payload)
        assertEquals(3, payload!!.lines.size)
        assertEquals(12_340L, payload.lines[0].timeMs)
        assertEquals("I've been tryna call", payload.lines[0].text)
        assertEquals(16_500L, payload.lines[1].timeMs)
        assertEquals(20_800L, payload.lines[2].timeMs)
        assertFalse(payload.cleanLrc.contains("[ar:"))
        assertFalse(payload.cleanLrc.contains("[ti:"))
        assertEquals(200, payload.durationSec)

        val lrcOnlyJson = """
            {
              "lrc": "[ti:Test Song]\n[ar:Test Artist]\n[00:05.00]First lyric line\n[00:10.00]Second lyric line\n[00:15.00]Third lyric line"
            }
        """.trimIndent()
        val lrcOnlyPayload = LyricsCatalogResolver.parseMegalobizLrcJson(lrcOnlyJson)
        assertNotNull(lrcOnlyPayload)
        assertEquals(3, lrcOnlyPayload!!.lines.size)
        assertEquals(5_000L, lrcOnlyPayload.lines[0].timeMs)
        assertEquals("First lyric line", lrcOnlyPayload.lines[0].text)
        assertFalse(lrcOnlyPayload.cleanLrc.contains("[ti:"))
        assertFalse(lrcOnlyPayload.cleanLrc.contains("[ar:"))
    }

    @Test
    fun `Megalobiz matches Unknown artist entries with embedded Artist - Title and drifted duration while rejecting wrong songs`() {
        val searchJson = """
            {
              "results": [
                {
                  "id": "55001",
                  "title": "The Weeknd - Blinding Lights",
                  "artist": "Unknown artist",
                  "duration": 222,
                  "sync": true,
                  "score": 88.0,
                  "lrc_url": "/api/public/v1/lrc/55001"
                },
                {
                  "id": "55002",
                  "title": "The Weeknd Blinding Lights",
                  "artist": "",
                  "duration": 220,
                  "sync": true,
                  "score": 75.0,
                  "lrc_url": "/api/public/v1/lrc/55002"
                },
                {
                  "id": "55003",
                  "title": "The Weeknd - Starboy",
                  "artist": "Unknown artist",
                  "duration": 200,
                  "sync": true,
                  "score": 95.0,
                  "lrc_url": "/api/public/v1/lrc/55003"
                }
              ]
            }
        """.trimIndent()

        val items = LyricsCatalogResolver.parseMegalobizSearchJson(searchJson)
        assertEquals(3, items.size)

        val plan = LyricsCatalogResolver.buildQueryPlan("The Weeknd", "Blinding Lights")

        val evalDash = LyricsCatalogResolver.evaluateCandidateWithSplitFallback(
            plan = plan,
            trackDurationSec = 200,
            candidateArtist = items[0].artist,
            candidateTitle = items[0].title,
            candidateDurationSec = items[0].durationSec,
            requireStrictNoDurationThresholds = false,
            maxDurationDiffSec = 25
        )
        assertNotNull("Unknown artist + 'The Weeknd - Blinding Lights' with 22s diff must match", evalDash)
        assertTrue(evalDash!!.accepted)

        val evalCombined = LyricsCatalogResolver.evaluateCandidateWithSplitFallback(
            plan = plan,
            trackDurationSec = 200,
            candidateArtist = items[1].artist,
            candidateTitle = items[1].title,
            candidateDurationSec = items[1].durationSec,
            requireStrictNoDurationThresholds = false,
            maxDurationDiffSec = 25
        )
        assertNotNull("Blank artist + 'The Weeknd Blinding Lights' must match", evalCombined)
        assertTrue(evalCombined!!.accepted)

        val evalWrongSong = LyricsCatalogResolver.evaluateCandidateWithSplitFallback(
            plan = plan,
            trackDurationSec = 200,
            candidateArtist = items[2].artist,
            candidateTitle = items[2].title,
            candidateDurationSec = items[2].durationSec,
            requireStrictNoDurationThresholds = false,
            maxDurationDiffSec = 25
        )
        assertNull("Unknown artist + wrong song 'The Weeknd - Starboy' must be rejected", evalWrongSong)
    }

    @Test
    fun `SoundCloud junk cleanup handles ft, w slash, prod by, Artist - Title, modifiers, and fallback duration tolerance`() {
        val scPlan = LyricsCatalogResolver.buildQueryPlan(
            rawArtist = "Playboi Carti ft. Travis Scott",
            rawTitle = "Playboi Carti - FE!N /w Travis Scott (Official Audio) [Lyrics] prod. by Jahaan Sweet"
        )
        assertEquals("Playboi Carti", scPlan.cleanArtist)
        assertTrue(scPlan.featArtists.any { it.equals("Travis Scott", ignoreCase = true) })
        assertTrue(
            "H2(L-R) should contain clean artist and clean title without /w or prod. by",
            scPlan.hypotheses.any {
                it.label == "H2(L-R)" &&
                    it.artist.equals("Playboi Carti", ignoreCase = true) &&
                    it.title.equals("FE!N", ignoreCase = true)
            }
        )
        assertTrue(
            "H1 hypothesis must remain reachable within top 3 even when H2 splits exist",
            scPlan.hypotheses.take(3).any { !it.isSplitHypothesis && it.artist.equals("Playboi Carti", ignoreCase = true) }
        )

        // Ensure original remix/slowed modifier is preserved in plan.originalModifiers while cleanTitle strips paren noise
        val slowedPlan = LyricsCatalogResolver.buildQueryPlan(
            rawArtist = "The Weeknd",
            rawTitle = "Blinding Lights (Slowed + Reverb) [Lyrics]"
        )
        assertTrue("slowed" in slowedPlan.originalModifiers)
        assertTrue("reverb" in slowedPlan.originalModifiers)
        assertEquals("Blinding Lights", slowedPlan.cleanTitle)
        assertEquals(
            "https://www.azlyrics.com/lyrics/weeknd/blindinglights.html",
            LyricsCatalogResolver.buildAzLyricsDirectUrl(slowedPlan.cleanArtist, slowedPlan.cleanTitle)
        )

        // Default strict 15s rejects 18s diff, whereas fallback 20s accepts it cleanly
        val strictEval = LyricsCatalogResolver.evaluateCandidateWithSplitFallback(
            plan = scPlan,
            trackDurationSec = 191,
            candidateArtist = "Playboi Carti",
            candidateTitle = "FE!N",
            candidateDurationSec = 209,
            requireStrictNoDurationThresholds = false
        )
        assertNull("Default 15s threshold must reject 18s diff", strictEval)

        val fallbackEval = LyricsCatalogResolver.evaluateCandidateWithSplitFallback(
            plan = scPlan,
            trackDurationSec = 191,
            candidateArtist = "Various Artists",
            candidateTitle = "Playboi Carti - FE!N",
            candidateDurationSec = 209,
            requireStrictNoDurationThresholds = false,
            maxDurationDiffSec = 20
        )
        assertNotNull("Fallback 20s tolerance + split title must accept embedded 'Artist - Title'", fallbackEval)
        assertTrue(fallbackEval!!.accepted)
    }

    @Test
    fun `Musixmatch uses apic mobile endpoint and rejects empty, short, and uniform zero tokens`() {
        assertEquals("https://apic.musixmatch.com/ws/1.1", LyricsCatalogResolver.MUSIXMATCH_BASE_URL)
        assertEquals("android-player-v1.0", LyricsCatalogResolver.MUSIXMATCH_APP_ID)

        assertFalse(LyricsCatalogResolver.isValidMusixmatchToken(null))
        assertFalse(LyricsCatalogResolver.isValidMusixmatchToken(""))
        assertFalse(LyricsCatalogResolver.isValidMusixmatchToken("   "))
        assertFalse(LyricsCatalogResolver.isValidMusixmatchToken("null"))
        assertFalse(LyricsCatalogResolver.isValidMusixmatchToken("short_19_chars_1234"))
        assertFalse(LyricsCatalogResolver.isValidMusixmatchToken("00000000000000000000"))
        assertFalse(LyricsCatalogResolver.isValidMusixmatchToken("0".repeat(36)))
        assertFalse(LyricsCatalogResolver.isValidMusixmatchToken("aaaaaaaaaaaaaaaaaaaaaaaaa"))
        assertFalse(LyricsCatalogResolver.isValidMusixmatchToken("UpgradeOnly_0123456789abcdef"))
        assertTrue(LyricsCatalogResolver.isValidMusixmatchToken("26091a2b3c4d5e6f708192a3b4c5d6e7"))

        val zeroTokenJson = """
            {
              "message": {
                "header": { "status_code": 200 },
                "body": { "user_token": "00000000000000000000000000000000" }
              }
            }
        """.trimIndent()
        val zeroAttempt = LyricsCatalogResolver.parseMusixmatchTokenResponse(zeroTokenJson, httpCode = 200)
        assertNull(zeroAttempt.token)
        assertTrue(zeroAttempt.isAntibot)

        val forbiddenTokenJson = """
            {
              "message": {
                "header": { "status_code": 401, "hint": "captcha" },
                "body": {}
              }
            }
        """.trimIndent()
        val forbiddenAttempt = LyricsCatalogResolver.parseMusixmatchTokenResponse(forbiddenTokenJson, httpCode = 200)
        assertNull(forbiddenAttempt.token)
        assertTrue(forbiddenAttempt.isAntibot)
        assertEquals(401, forbiddenAttempt.httpCode)
    }

    @Test
    fun `Musixmatch rejects NOKIA and mismatched decoy tracks without substituting queried track`() {
        val plan = LyricsCatalogResolver.buildQueryPlan("The Weeknd", "Blinding Lights")

        val nokiaDecoyJson = """
            {
              "message": {
                "header": { "status_code": 200 },
                "body": {
                  "macro_calls": {
                    "track.matcher.get": {
                      "message": {
                        "header": { "status_code": 200 },
                        "body": {
                          "track": {
                            "track_id": 999999,
                            "artist_name": "Drake",
                            "track_name": "NOKIA",
                            "track_length": 200
                          }
                        }
                      }
                    },
                    "track.subtitles.get": {
                      "message": {
                        "header": { "status_code": 200 },
                        "body": {
                          "subtitle_list": [
                            {
                              "subtitle": {
                                "subtitle_body": "[00:10.00]Who's calling that phone\n[00:14.00]Baby girl let me know\n[00:18.00]Pick it up right now"
                              }
                            }
                          ]
                        }
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val nokiaResult = LyricsCatalogResolver.parseMusixmatchMacroDetailed(nokiaDecoyJson, plan, trackDurationSec = 200)
        assertNull(nokiaResult.candidate)
        assertEquals(LyricsCatalogResolver.MusixmatchMacroRejection.DECOY_TRACK_MISMATCH, nokiaResult.rejection)
        assertNull(
            LyricsCatalogResolver.parseMusixmatchMacroResponse(
                nokiaDecoyJson,
                plan,
                trackDurationSec = 200,
                fallbackHyp = plan.hypotheses.first()
            )
        )

        val missingMetadataJson = """
            {
              "message": {
                "header": { "status_code": 200 },
                "body": {
                  "macro_calls": {
                    "track.matcher.get": {
                      "message": { "header": { "status_code": 200 }, "body": {} }
                    },
                    "track.lyrics.get": {
                      "message": {
                        "header": { "status_code": 200 },
                        "body": {
                          "lyrics": {
                            "lyrics_body": "Some lyrics that must never match without real track_name and artist_name"
                          }
                        }
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val missingMetaResult = LyricsCatalogResolver.parseMusixmatchMacroDetailed(missingMetadataJson, plan, trackDurationSec = 200)
        assertNull(missingMetaResult.candidate)
        assertEquals(LyricsCatalogResolver.MusixmatchMacroRejection.DECOY_TRACK_MISMATCH, missingMetaResult.rejection)
    }

    @Test
    fun `Musixmatch hard-rejects wob gopini den and all decoy gibberish phrases after stripping timecodes`() {
        assertTrue(LyricsCatalogResolver.containsMusixmatchDecoyLyrics("[00:12.34]Wob gopini den\n[00:15.00]Another line"))
        assertTrue(LyricsCatalogResolver.containsMusixmatchDecoyLyrics("[00:01.00]<00:01.10>tefe <00:01.40>woxica <00:01.80>fero"))
        assertTrue(LyricsCatalogResolver.containsMusixmatchDecoyLyrics("Gogoh, vudob wiya!"))
        assertTrue(LyricsCatalogResolver.containsMusixmatchDecoyLyrics("[01:02.03]keric sohu peduf"))
        assertFalse(LyricsCatalogResolver.containsMusixmatchDecoyLyrics("[00:13.20]I've been tryna call\n[00:17.10]I've been on my own for long enough"))

        val plan = LyricsCatalogResolver.buildQueryPlan("The Weeknd", "Blinding Lights")
        val decoyRichsyncJson = """
            {
              "message": {
                "header": { "status_code": 200 },
                "body": {
                  "macro_calls": {
                    "track.matcher.get": {
                      "message": {
                        "body": {
                          "track": {
                            "track_id": 1001,
                            "artist_name": "The Weeknd",
                            "track_name": "Blinding Lights",
                            "track_length": 200
                          }
                        }
                      }
                    },
                    "track.richsync.get": {
                      "message": {
                        "body": {
                          "richsync": {
                            "richsync_body": "[{\"ts\":10.0,\"te\":13.0,\"l\":[{\"c\":\"wob \",\"o\":0.0},{\"c\":\"gopini \",\"o\":0.5},{\"c\":\"den\",\"o\":1.0}]},{\"ts\":14.0,\"te\":17.0,\"l\":[{\"c\":\"tefe \",\"o\":0.0},{\"c\":\"woxica \",\"o\":0.4},{\"c\":\"fero\",\"o\":0.8}]},{\"ts\":18.0,\"te\":21.0,\"l\":[{\"c\":\"keric \",\"o\":0.0},{\"c\":\"sohu \",\"o\":0.4},{\"c\":\"peduf\",\"o\":0.8}]}]"
                          }
                        }
                      }
                    },
                    "track.subtitles.get": {
                      "message": {
                        "body": {
                          "subtitle_list": [
                            {
                              "subtitle": {
                                "subtitle_body": "[00:10.00]Wob gopini den\n[00:14.00]Tefe woxica fero\n[00:18.00]Gogoh vudob wiya"
                              }
                            }
                          ]
                        }
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val detailed = LyricsCatalogResolver.parseMusixmatchMacroDetailed(decoyRichsyncJson, plan, trackDurationSec = 200)
        assertNull(detailed.candidate)
        assertEquals(LyricsCatalogResolver.MusixmatchMacroRejection.DECOY_LYRICS, detailed.rejection)
        assertNull(
            LyricsCatalogResolver.parseMusixmatchMacroResponse(
                decoyRichsyncJson,
                plan,
                trackDurationSec = 200,
                fallbackHyp = plan.hypotheses.first()
            )
        )
    }
}

