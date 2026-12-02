package com.clawdbridge.app.state

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.atomic.AtomicInteger

internal interface TrackOverrideJsonCodec {
    fun encode(entries: Map<String, TrackOverride>): String
    fun decode(jsonText: String): Map<String, TrackOverride>
}

internal object OrgJsonTrackOverrideCodec : TrackOverrideJsonCodec {
    private val HEX_COLOR_REGEX = Regex("""^#[0-9A-Fa-f]{6}$""")

    override fun encode(entries: Map<String, TrackOverride>): String {
        val root = JSONObject()
        root.put("version", 1)
        val tracksObj = JSONObject()
        entries.forEach { (key, ov) ->
            val obj = JSONObject()
            ov.backgroundStyle?.let { obj.put("backgroundStyle", it.id) }
            ov.playerBgMode?.let { obj.put("playerBgMode", it.id) }
            ov.backgroundVibrancyFloat?.let { obj.put("backgroundVibrancyFloat", it.toDouble()) }
            ov.dynamicBackgroundEnabled?.let { obj.put("dynamicBackgroundEnabled", it) }
            ov.motionArtEnabled?.let { obj.put("motionArtEnabled", it) }
            ov.coverStyle?.let { obj.put("coverStyle", it.id) }
            ov.titleAlignment?.let { obj.put("titleAlignment", it.id) }
            ov.accentSource?.let { obj.put("accentSource", it.id) }
            ov.swipeCoverToSkip?.let { obj.put("swipeCoverToSkip", it) }
            ov.wavySeekbarEnabled?.let { obj.put("wavySeekbarEnabled", it) }
            ov.lyricsColorMode?.let { obj.put("lyricsColorMode", it.id) }
            ov.lyricsCoverAccentTone?.let { obj.put("lyricsCoverAccentTone", it.id) }
            ov.lyricsCustomColorsHex?.let { list ->
                val arr = JSONArray()
                list.forEach { arr.put(it) }
                obj.put("lyricsCustomColorsHex", arr)
            }
            ov.lyricsGradientShimmerEnabled?.let { obj.put("lyricsGradientShimmerEnabled", it) }
            ov.lyricsGradientSpeed?.let { obj.put("lyricsGradientSpeed", it.toDouble()) }
            ov.lyricsReadabilityGuard?.let { obj.put("lyricsReadabilityGuard", it.id) }
            ov.lyricsDarkTextThreshold?.let { obj.put("lyricsDarkTextThreshold", it.toDouble()) }
            ov.lyricsAnimationStyle?.let { obj.put("lyricsAnimationStyle", it.id) }
            ov.lyricsGlowLevel?.let { obj.put("lyricsGlowLevel", it.id) }
            ov.lyricsBlurLevel?.let { obj.put("lyricsBlurLevel", it.id) }
            ov.lyricsTextSize?.let { obj.put("lyricsTextSize", it.id) }
            ov.lyricsTextAlign?.let { obj.put("lyricsTextAlign", it.id) }
            ov.syncOffsetMs?.let { obj.put("syncOffsetMs", it) }
            ov.preferredLyricsProvider?.let { obj.put("preferredLyricsProvider", it) }
            ov.selectedCandidateKey?.let { obj.put("selectedCandidateKey", it) }
            if (ov.displayLabel.isNotBlank()) obj.put("displayLabel", ov.displayLabel)
            obj.put("updatedAtMs", ov.updatedAtMs)
            tracksObj.put(key, obj)
        }
        root.put("tracks", tracksObj)
        return root.toString()
    }

    override fun decode(jsonText: String): Map<String, TrackOverride> {
        if (jsonText.isBlank()) return emptyMap()
        val root = JSONObject(jsonText)
        val tracksObj = root.optJSONObject("tracks") ?: return emptyMap()
        val out = LinkedHashMap<String, TrackOverride>(tracksObj.length())
        val keys = tracksObj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key.isBlank()) continue
            val obj = tracksObj.optJSONObject(key) ?: continue
            val customColors = if (obj.has("lyricsCustomColorsHex") && !obj.isNull("lyricsCustomColorsHex")) {
                val arr = obj.optJSONArray("lyricsCustomColorsHex")
                if (arr != null) {
                    buildList {
                        for (i in 0 until arr.length().coerceAtMost(3)) {
                            val c = arr.optString(i).trim()
                            if (HEX_COLOR_REGEX.matches(c)) add(c)
                        }
                    }.takeIf { it.isNotEmpty() }
                } else {
                    null
                }
            } else {
                null
            }

            val override = TrackOverride(
                backgroundStyle = obj.optNullableString("backgroundStyle")?.let { BackgroundStyle.fromId(it) },
                playerBgMode = obj.optNullableString("playerBgMode")?.let { PlayerBackgroundMode.fromId(it) },
                backgroundVibrancyFloat = obj.optNullableFloat("backgroundVibrancyFloat")?.coerceIn(0f, 1f),
                dynamicBackgroundEnabled = obj.optNullableBoolean("dynamicBackgroundEnabled"),
                motionArtEnabled = obj.optNullableBoolean("motionArtEnabled"),
                coverStyle = obj.optNullableString("coverStyle")?.let { PlayerCoverStyle.fromId(it) },
                titleAlignment = obj.optNullableString("titleAlignment")?.let { PlayerTitleAlignment.fromId(it) },
                accentSource = obj.optNullableString("accentSource")?.let { PlayerAccentSource.fromId(it) },
                swipeCoverToSkip = obj.optNullableBoolean("swipeCoverToSkip"),
                wavySeekbarEnabled = obj.optNullableBoolean("wavySeekbarEnabled"),
                lyricsColorMode = obj.optNullableString("lyricsColorMode")?.let { LyricsColorMode.fromId(it) },
                lyricsCoverAccentTone = obj.optNullableString("lyricsCoverAccentTone")?.let { LyricsCoverAccentTone.fromId(it) },
                lyricsCustomColorsHex = customColors,
                lyricsGradientShimmerEnabled = obj.optNullableBoolean("lyricsGradientShimmerEnabled"),
                lyricsGradientSpeed = obj.optNullableFloat("lyricsGradientSpeed")?.coerceIn(0.25f, 2.5f),
                lyricsReadabilityGuard = obj.optNullableString("lyricsReadabilityGuard")?.let { LyricsReadabilityGuard.fromId(it) },
                lyricsDarkTextThreshold = obj.optNullableFloat("lyricsDarkTextThreshold")?.coerceIn(0.15f, 0.85f),
                lyricsAnimationStyle = obj.optNullableString("lyricsAnimationStyle")?.let { LyricsAnimationStyle.fromId(it) },
                lyricsGlowLevel = obj.optNullableString("lyricsGlowLevel")?.let { LyricsGlowLevel.fromId(it) },
                lyricsBlurLevel = obj.optNullableString("lyricsBlurLevel")?.let { LyricsBlurLevel.fromId(it) },
                lyricsTextSize = obj.optNullableString("lyricsTextSize")?.let { LyricsTextSize.fromId(it) },
                lyricsTextAlign = obj.optNullableString("lyricsTextAlign")?.let { LyricsTextAlign.fromId(it) },
                syncOffsetMs = obj.optNullableInt("syncOffsetMs")?.coerceIn(
                    MediaBridgeStateHolder.MIN_SYNC_OFFSET_MS,
                    MediaBridgeStateHolder.MAX_SYNC_OFFSET_MS
                ),
                preferredLyricsProvider = obj.optNullableString("preferredLyricsProvider"),
                selectedCandidateKey = obj.optNullableString("selectedCandidateKey"),
                displayLabel = obj.optString("displayLabel", ""),
                updatedAtMs = obj.optLong("updatedAtMs", 0L)
            )
            if (!override.isEffectivelyEmpty()) {
                out[key] = override
            }
        }
        return out
    }

    private fun JSONObject.optNullableString(key: String): String? =
        if (has(key) && !isNull(key)) optString(key).takeIf { it.isNotBlank() } else null

    private fun JSONObject.optNullableBoolean(key: String): Boolean? =
        if (has(key) && !isNull(key)) optBoolean(key) else null

    private fun JSONObject.optNullableInt(key: String): Int? =
        if (has(key) && !isNull(key)) optInt(key) else null

    private fun JSONObject.optNullableFloat(key: String): Float? =
        if (has(key) && !isNull(key)) optDouble(key).toFloat() else null
}

internal class TrackOverrideRepository(
    private val storageDir: File,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val jsonCodec: TrackOverrideJsonCodec = OrgJsonTrackOverrideCodec,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        const val FILE_NAME = "track_overrides.json"
        const val TEMP_FILE_NAME = "track_overrides.json.tmp"
        const val DEFAULT_MAX_ENTRIES = 5000
    }

    private val lock = Any()
    private val entries = LinkedHashMap<String, TrackOverride>(64)
    private val ioScope = CoroutineScope(ioDispatcher + SupervisorJob())
    private val versionCounter = AtomicInteger(0)
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    @Volatile
    private var loaded = false

    fun loadFromDisk() {
        val file = File(storageDir, FILE_NAME)
        val parsed = if (file.exists() && file.length() > 0L) {
            runCatching {
                jsonCodec.decode(file.readText(Charsets.UTF_8))
            }.getOrDefault(emptyMap())
        } else {
            emptyMap()
        }
        synchronized(lock) {
            entries.clear()
            entries.putAll(parsed)
            evictIfNeededLocked()
            loaded = true
        }
        _revision.value = versionCounter.incrementAndGet()
    }

    private fun ensureLoaded() {
        if (!loaded) {
            loadFromDisk()
        }
    }

    fun get(trackId: TrackId?): TrackOverride? {
        if (trackId == null) return null
        ensureLoaded()
        return synchronized(lock) { entries[trackId.key] }
    }

    fun count(): Int {
        ensureLoaded()
        return synchronized(lock) { entries.size }
    }

    fun snapshotAll(): Map<String, TrackOverride> {
        ensureLoaded()
        return synchronized(lock) { LinkedHashMap(entries) }
    }

    fun update(
        trackId: TrackId,
        displayLabel: String = "",
        persistAsync: Boolean = true,
        transform: (TrackOverride) -> TrackOverride
    ): TrackOverride? {
        ensureLoaded()
        val now = clockMs()
        val snapshotToWrite: Map<String, TrackOverride>
        val resulting: TrackOverride?
        synchronized(lock) {
            val current = entries[trackId.key] ?: TrackOverride(displayLabel = displayLabel, updatedAtMs = now)
            val updated = transform(current).copy(
                displayLabel = displayLabel.ifBlank { current.displayLabel },
                updatedAtMs = now
            )
            if (updated.isEffectivelyEmpty()) {
                entries.remove(trackId.key)
                resulting = null
            } else {
                entries.remove(trackId.key)
                entries[trackId.key] = updated
                evictIfNeededLocked()
                resulting = updated
            }
            snapshotToWrite = LinkedHashMap(entries)
        }
        _revision.value = versionCounter.incrementAndGet()
        if (persistAsync) {
            ioScope.launch { writeAtomically(snapshotToWrite) }
        } else {
            writeAtomically(snapshotToWrite)
        }
        return resulting
    }

    fun remove(trackId: TrackId?, persistAsync: Boolean = true): Boolean {
        if (trackId == null) return false
        ensureLoaded()
        val snapshotToWrite: Map<String, TrackOverride>
        val removed: Boolean
        synchronized(lock) {
            removed = entries.remove(trackId.key) != null
            snapshotToWrite = LinkedHashMap(entries)
        }
        if (removed) {
            _revision.value = versionCounter.incrementAndGet()
            if (persistAsync) {
                ioScope.launch { writeAtomically(snapshotToWrite) }
            } else {
                writeAtomically(snapshotToWrite)
            }
        }
        return removed
    }

    internal fun writeAtomicallySyncForTest() {
        val snap = snapshotAll()
        writeAtomically(snap)
    }

    private fun evictIfNeededLocked() {
        val limit = maxEntries.coerceAtLeast(1)
        if (entries.size <= limit) return
        val toRemoveCount = entries.size - limit
        val oldestKeys = entries.entries
            .sortedBy { it.value.updatedAtMs }
            .take(toRemoveCount)
            .map { it.key }
        oldestKeys.forEach { entries.remove(it) }
    }

    @Synchronized
    private fun writeAtomically(snapshot: Map<String, TrackOverride>) {
        runCatching {
            if (!storageDir.exists()) {
                storageDir.mkdirs()
            }
            val target = File(storageDir, FILE_NAME)
            val temp = File(storageDir, TEMP_FILE_NAME)
            val encoded = jsonCodec.encode(snapshot)
            FileOutputStream(temp).use { fos ->
                fos.write(encoded.toByteArray(Charsets.UTF_8))
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            try {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: Throwable) {
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            }
        }
    }
}

object TrackOverrideStore {
    @Volatile
    private var repository: TrackOverrideRepository? = null
    private val initLock = Any()

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    fun init(context: Context) {
        if (repository != null) return
        synchronized(initLock) {
            if (repository == null) {
                val repo = TrackOverrideRepository(context.applicationContext.filesDir)
                repo.loadFromDisk()
                repository = repo
                _revision.value = repo.revision.value
            }
        }
    }

    fun get(trackId: TrackId?): TrackOverride? = repository?.get(trackId)

    fun count(): Int = repository?.count() ?: 0

    fun update(
        trackId: TrackId,
        displayLabel: String = "",
        transform: (TrackOverride) -> TrackOverride
    ): TrackOverride? {
        val repo = repository ?: return null
        val res = repo.update(trackId, displayLabel = displayLabel, persistAsync = true, transform = transform)
        _revision.value = repo.revision.value
        return res
    }

    fun remove(trackId: TrackId?): Boolean {
        val repo = repository ?: return false
        val removed = repo.remove(trackId, persistAsync = true)
        if (removed) {
            _revision.value = repo.revision.value
        }
        return removed
    }
}
