package com.clawdbridge.app.media

import com.clawdbridge.app.lyrics.LyricsCatalogResolver
import com.clawdbridge.app.network.BridgeHttpClient
import com.clawdbridge.app.network.HostCooldownGuard
import com.clawdbridge.app.network.NetworkCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Collections

/**
 * Resolves animated Apple Music editorial album artwork streams (Motion Art .m3u8 / .mp4)
 * with LRU caching and HostCooldownGuard protection.
 */
object MotionArtworkResolver {

    private const val MAX_CACHE_SIZE = 24
    private const val NO_MOTION_SENTINEL = "__NO_MOTION_ART__"

    private val urlCache: MutableMap<String, String> = Collections.synchronizedMap(
        object : LinkedHashMap<String, String>(MAX_CACHE_SIZE, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean {
                return size > MAX_CACHE_SIZE
            }
        }
    )

    suspend fun resolveMotionArtworkUrl(
        artist: String,
        title: String,
        album: String
    ): String? = withContext(Dispatchers.IO) {
        val cleanArtist = LyricsCatalogResolver.stripMetadataJunk(artist).trim()
        val cleanTitle = LyricsCatalogResolver.stripMetadataJunk(title).trim()
        val cleanAlbum = LyricsCatalogResolver.stripMetadataJunk(album).trim()
        if (cleanTitle.isBlank() && cleanAlbum.isBlank()) return@withContext null

        val cacheKey = listOf(
            cleanArtist.lowercase(),
            cleanTitle.lowercase(),
            cleanAlbum.lowercase()
        ).joinToString("|")

        urlCache[cacheKey]?.let { cached ->
            return@withContext if (cached == NO_MOTION_SENTINEL) null else cached
        }

        if (HostCooldownGuard.checkCooldown(NetworkCategory.ITUNES.cooldownBucket) != null ||
            HostCooldownGuard.checkCooldown(NetworkCategory.APPLE_MUSIC.cooldownBucket) != null
        ) {
            // Transient cooldown: do NOT poison cache with sentinel
            return@withContext null
        }

        val queryTerm = listOf(cleanArtist, cleanAlbum.ifBlank { cleanTitle })
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (queryTerm.isBlank()) return@withContext null

        val encodedTerm = URLEncoder.encode(queryTerm, "UTF-8")
        val searchRes = BridgeHttpClient.getTextDetailed(
            url = "https://itunes.apple.com/search?term=$encodedTerm&media=music&entity=song&limit=5",
            useCatalogClient = true,
            maxRetries = 0,
            customCallTimeoutMs = 4500L
        )
        if (searchRes.isCooldown || searchRes.errorLabel != null) {
            return@withContext null
        }
        val searchBody = searchRes.body ?: return@withContext null
        val results = runCatching { JSONObject(searchBody).optJSONArray("results") }.getOrNull()
        if (results == null || results.length() == 0) {
            urlCache[cacheKey] = NO_MOTION_SENTINEL
            return@withContext null
        }

        var collectionViewUrl = ""
        for (i in 0 until results.length()) {
            val item = results.optJSONObject(i) ?: continue
            val itemArtist = LyricsCatalogResolver.stripMetadataJunk(item.optString("artistName"))
            val itemTitle = LyricsCatalogResolver.stripMetadataJunk(item.optString("trackName"))
            val titleSim = if (cleanTitle.isNotBlank()) {
                LyricsCatalogResolver.computeFieldSimilarity(cleanTitle, itemTitle)
            } else 1.0f
            val artistSim = if (cleanArtist.isNotBlank()) {
                LyricsCatalogResolver.computeFieldSimilarity(cleanArtist, itemArtist)
            } else 1.0f

            if (titleSim >= 0.58f && artistSim >= 0.48f) {
                val candUrl = item.optString("collectionViewUrl").trim()
                    .ifBlank { item.optString("trackViewUrl").trim() }
                if (candUrl.startsWith("https://music.apple.com", ignoreCase = true)) {
                    collectionViewUrl = candUrl
                    break
                }
            }
        }

        if (collectionViewUrl.isBlank()) {
            urlCache[cacheKey] = NO_MOTION_SENTINEL
            return@withContext null
        }

        val pageRes = BridgeHttpClient.getTextDetailed(
            url = collectionViewUrl,
            useCatalogClient = true,
            headers = mapOf(
                "User-Agent" to BridgeHttpClient.BROWSER_USER_AGENT,
                "Accept-Language" to "en-US,en;q=0.9"
            ),
            maxRetries = 0,
            customCallTimeoutMs = 5000L
        )
        if (pageRes.isCooldown || pageRes.errorLabel != null) {
            return@withContext null
        }
        val html = pageRes.body ?: return@withContext null
        val motionUrl = extractEditorialMotionUrl(html)
        if (!motionUrl.isNullOrBlank()) {
            urlCache[cacheKey] = motionUrl
            motionUrl
        } else {
            urlCache[cacheKey] = NO_MOTION_SENTINEL
            null
        }
    }

    internal fun extractEditorialMotionUrl(html: String): String? {
        if (html.isBlank()) return null
        val normalized = html
            .replace("\\u002F", "/")
            .replace("\\/", "/")
            .replace("\\\"", "\"")

        val videoUrlRegex = Regex(
            """"video"\s*:\s*"(https?://[^"]+\.(?:m3u8|mp4)[^"]*)"""",
            RegexOption.IGNORE_CASE
        )

        // Priority 1: 1:1 square editorial motion video (matches album cover aspect ratio cleanly)
        val priorityKeys = listOf("motionSquareVideo1x1", "motionDetailSquare", "editorialVideo")
        for (key in priorityKeys) {
            var searchFrom = 0
            while (searchFrom < normalized.length) {
                val keyIdx = normalized.indexOf("\"$key\"", searchFrom, ignoreCase = false)
                if (keyIdx < 0) break
                val windowEnd = (keyIdx + 1800).coerceAtMost(normalized.length)
                val window = normalized.substring(keyIdx, windowEnd)
                val match = videoUrlRegex.find(window)
                if (match != null) {
                    val found = match.groupValues[1].trim()
                    if (found.startsWith("http", ignoreCase = true)) {
                        return found
                    }
                }
                searchFrom = keyIdx + key.length + 2
            }
        }
        return null
    }
}
