package com.clawdbridge.app.state

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.SystemClock
import com.clawdbridge.app.lyrics.LyricsCandidate
import com.clawdbridge.app.lyrics.LyricsCatalogResolver
import com.clawdbridge.app.lyrics.LyricsProvidersDiagnosticReport
import com.clawdbridge.app.lyrics.LyricsResult
import com.clawdbridge.app.media.ArtworkCatalogResolver
import com.clawdbridge.app.media.ArtworkExtractor
import com.clawdbridge.app.media.ExtractedArtwork
import com.clawdbridge.app.model.NowPlayingData
import com.clawdbridge.app.simulator.TestMediaSimulator
import com.clawdbridge.app.storage.BackupFileWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

enum class BackgroundStyle(val id: String, val label: String) {
    MESH_SILK("mesh_silk", "Mesh Шёлк"),
    APPLE_MUSIC("apple_music", "Apple Music"),
    TONAL("tonal", "Тональный"),
    BLUR("blur", "Размытие"),
    PURE_BLACK("pure_black", "Чистый чёрный");

    companion object {
        fun fromId(id: String?): BackgroundStyle {
            return when (id) {
                "mesh_silk", "liquid_silk", "mesh_grid_3x3" -> MESH_SILK
                "apple_music" -> APPLE_MUSIC
                "tonal", "aurora" -> TONAL
                "blur" -> BLUR
                "pure_black" -> PURE_BLACK
                else -> APPLE_MUSIC
            }
        }
    }
}

enum class BackgroundVibrancy(
    val id: String,
    val label: String,
    val satBoost: Float,
    val lightBoost: Float,
    val appleSaturation: Float,
    val scrimMultiplier: Float
) {
    CALM("calm", "Спокойный", satBoost = 0.86f, lightBoost = 0.88f, appleSaturation = 1.25f, scrimMultiplier = 1.15f),
    BALANCE("balance", "Баланс", satBoost = 1.0f, lightBoost = 1.0f, appleSaturation = 1.55f, scrimMultiplier = 0.90f),
    VIVID("vivid", "Яркий", satBoost = 1.26f, lightBoost = 1.12f, appleSaturation = 1.85f, scrimMultiplier = 0.50f);

    fun toFloatValue(): Float = when (this) {
        CALM -> 0.20f
        BALANCE -> 0.55f
        VIVID -> 0.95f
    }

    companion object {
        fun fromId(id: String?): BackgroundVibrancy = entries.firstOrNull { it.id == id } ?: BALANCE

        fun fromFloat(value: Float): BackgroundVibrancy = when {
            value < 0.35f -> CALM
            value > 0.75f -> VIVID
            else -> BALANCE
        }
    }
}

enum class LyricsGlowLevel(val id: String, val label: String) {
    OFF("off", "Выкл"),
    SOFT("soft", "Мягкое"),
    BRIGHT("bright", "Яркое");

    companion object {
        fun fromId(id: String?): LyricsGlowLevel = entries.firstOrNull { it.id == id } ?: SOFT
    }
}

enum class LyricsBlurLevel(val id: String, val label: String, val multiplier: Float) {
    OFF("off", "Выкл", 0f),
    LIGHT("light", "Лёгкий", 0.75f),
    STRONG("strong", "Сильный", 1.35f);

    companion object {
        fun fromId(id: String?): LyricsBlurLevel = entries.firstOrNull { it.id == id } ?: OFF
    }
}

enum class LyricsAnimationStyle(val id: String, val label: String) {
    KARAOKE_BEAM("glow", "Караоке-луч"),
    WORD_BY_WORD("word_by_word", "По словам"),
    FLUID_WIPE("fluid_wipe", "По буквам"),
    SOFT_FOCUS("minimal", "Плавная строка"),
    BOUNCE("bounce", "Волна / Импульс"),
    SNAP("snap", "Резкий");

    companion object {
        fun fromId(id: String?): LyricsAnimationStyle = when (id?.lowercase(Locale.ROOT)) {
            "glow", "karaoke_beam", "smooth_sweep" -> KARAOKE_BEAM
            "word_by_word", "words" -> WORD_BY_WORD
            "fluid_wipe", "letter_by_letter", "letters" -> FLUID_WIPE
            "minimal", "soft_focus", "classic_fade" -> SOFT_FOCUS
            "bounce", "kinetic_bounce", "wave" -> BOUNCE
            "snap" -> SNAP
            else -> KARAOKE_BEAM
        }
    }
}

enum class LyricsColorMode(val id: String, val label: String) {
    WHITE("white", "Белый (классика)"),
    AUTO_CONTRAST("auto", "Авто (чёрный / белый)"),
    COVER_ACCENT("cover_accent", "Акцент обложки"),
    COVER_GRADIENT("cover_gradient", "Градиент из фона"),
    CUSTOM("custom", "Свой градиент / цвет");

    companion object {
        fun fromId(id: String?): LyricsColorMode =
            entries.firstOrNull { it.id == id } ?: WHITE
    }
}

enum class LyricsCoverAccentTone(val id: String, val label: String) {
    AUTO("auto", "Авто-контраст"),
    VIBRANT("vibrant", "Яркий акцент"),
    DARK("dark", "Тёмный акцент");

    companion object {
        fun fromId(id: String?): LyricsCoverAccentTone =
            entries.firstOrNull { it.id == id } ?: AUTO
    }
}

enum class LyricsReadabilityGuard(val id: String, val label: String) {
    AUTO("auto", "Авто"),
    SOFT("soft", "Мягкая"),
    OFF("off", "Выкл");

    companion object {
        fun fromId(id: String?): LyricsReadabilityGuard =
            entries.firstOrNull { it.id == id } ?: AUTO
    }
}

enum class LyricsTextAlign(val id: String, val label: String) {
    LEFT("left", "Слева"),
    CENTER("center", "По центру");

    companion object {
        fun fromId(id: String?): LyricsTextAlign = entries.firstOrNull { it.id == id } ?: LEFT
    }
}

enum class LyricsTextSize(val id: String, val label: String, val fontSp: Int, val lineHeightSp: Int) {
    NORMAL("normal", "Обычный", 20, 25),
    LARGE("large", "Крупный", 24, 30);

    companion object {
        fun fromId(id: String?): LyricsTextSize = entries.firstOrNull { it.id == id } ?: NORMAL
    }
}

enum class PlayerCoverStyle(val id: String, val label: String) {
    CARD("card", "Card"),
    WIDE("wide", "Wide");

    companion object {
        fun fromId(id: String?): PlayerCoverStyle = entries.firstOrNull { it.id == id } ?: CARD
    }
}

enum class PlayerTitleAlignment(val id: String, val label: String) {
    LEFT("left", "Слева"),
    CENTERED("centered", "По центру");

    companion object {
        fun fromId(id: String?): PlayerTitleAlignment = entries.firstOrNull { it.id == id } ?: LEFT
    }
}

enum class PlayerBackgroundMode(val id: String, val label: String) {
    BLUR("blur", "Размытие"),
    GRADIENT("gradient", "Градиент"),
    SOLID("solid", "Сплошной");

    companion object {
        fun fromId(id: String?): PlayerBackgroundMode = entries.firstOrNull { it.id == id } ?: BLUR
    }
}

enum class PlayerAccentSource(val id: String, val label: String) {
    COVER("cover", "Из обложки"),
    THEME("theme", "Из темы");

    companion object {
        fun fromId(id: String?): PlayerAccentSource = entries.firstOrNull { it.id == id } ?: COVER
    }
}

data class PlayerStyleConfig(
    val coverStyle: PlayerCoverStyle = PlayerCoverStyle.CARD,
    val titleAlignment: PlayerTitleAlignment = PlayerTitleAlignment.LEFT,
    val swipeCoverToSkip: Boolean = true,
    val wavySeekbarEnabled: Boolean = true,
    val backgroundMode: PlayerBackgroundMode = PlayerBackgroundMode.BLUR,
    val accentSource: PlayerAccentSource = PlayerAccentSource.COVER,
    val lyricsGlowLevel: LyricsGlowLevel = LyricsGlowLevel.SOFT,
    val lyricsBlurLevel: LyricsBlurLevel = LyricsBlurLevel.OFF,
    val lyricsAnimationStyle: LyricsAnimationStyle = LyricsAnimationStyle.KARAOKE_BEAM,
    val lyricsTextAlign: LyricsTextAlign = LyricsTextAlign.LEFT,
    val lyricsTextSize: LyricsTextSize = LyricsTextSize.NORMAL,
    val motionArtEnabled: Boolean = true,
    val lyricsColorMode: LyricsColorMode = LyricsColorMode.WHITE,
    val lyricsCoverAccentTone: LyricsCoverAccentTone = LyricsCoverAccentTone.AUTO,
    val lyricsCustomColorsHex: List<String> = DEFAULT_CUSTOM_LYRICS_COLORS,
    val lyricsGradientShimmerEnabled: Boolean = false,
    val lyricsGradientSpeed: Float = 1.0f,
    val lyricsAdaptiveContrastEnabled: Boolean = true,
    val lyricsReadabilityGuard: LyricsReadabilityGuard = LyricsReadabilityGuard.AUTO,
    val lyricsDarkTextThreshold: Float = 0.48f
) {
    companion object {
        val DEFAULT_CUSTOM_LYRICS_COLORS = listOf("#38BDF8", "#A855F7", "#F472B6")
    }
}

sealed class PlayerLyricsUiState {
    data object Idle : PlayerLyricsUiState()
    data class Loading(val trackKey: String) : PlayerLyricsUiState()
    data class Loaded(val trackKey: String, val result: LyricsResult) : PlayerLyricsUiState()
    data class Error(val trackKey: String, val message: String) : PlayerLyricsUiState()
}

/**
 * Thread-safe centralized state manager for media sessions, multi-source album artwork,
 * extended palettes, playback transport controls, lyrics resolution, and SSE broadcasting.
 */
object MediaBridgeStateHolder {

    private data class NotificationArtEntry(
        val bitmap: Bitmap?,
        val uriFallback: String?,
        val notifTitle: String,
        val debugNote: String,
        val revision: Long,
        val timestampMs: Long
    )

    private val ioScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val activeController = AtomicReference<MediaController?>(null)
    private val simulatedState = AtomicReference<NowPlayingData?>(null)

    @Volatile
    private var appContext: Context? = null

    private val _isServiceConnected = MutableStateFlow(false)
    val isServiceConnected: StateFlow<Boolean> = _isServiceConnected.asStateFlow()

    private val _liveState = MutableStateFlow(NowPlayingData.IDLE)
    val liveState: StateFlow<NowPlayingData> = _liveState.asStateFlow()

    /**
     * Retained media track state for in-app Fullscreen Player (remains populated while paused
     * so pressing Pause does not close or blank out the built-in player).
     */
    private val _playerUiState = MutableStateFlow(NowPlayingData.IDLE)
    val playerUiState: StateFlow<NowPlayingData> = _playerUiState.asStateFlow()

    private val _artworkBitmap = MutableStateFlow<Bitmap?>(null)
    val artworkBitmap: StateFlow<Bitmap?> = _artworkBitmap.asStateFlow()

    private val _artworkDebugStatus = MutableStateFlow("Ожидание трека")
    val artworkDebugStatus: StateFlow<String> = _artworkDebugStatus.asStateFlow()

    private val _lyricsUiState = MutableStateFlow<PlayerLyricsUiState>(PlayerLyricsUiState.Idle)
    val lyricsUiState: StateFlow<PlayerLyricsUiState> = _lyricsUiState.asStateFlow()

    private val _preferredLyricsProvider = MutableStateFlow("auto")
    val preferredLyricsProvider: StateFlow<String> = _preferredLyricsProvider.asStateFlow()

    private val _lyricsDiagnosticsRunning = MutableStateFlow(false)
    val lyricsDiagnosticsRunning: StateFlow<Boolean> = _lyricsDiagnosticsRunning.asStateFlow()

    private val _lyricsDiagnosticsReport = MutableStateFlow<LyricsProvidersDiagnosticReport?>(null)
    val lyricsDiagnosticsReport: StateFlow<LyricsProvidersDiagnosticReport?> = _lyricsDiagnosticsReport.asStateFlow()

    private val _currentTrackId = MutableStateFlow<TrackId?>(null)
    val currentTrackId: StateFlow<TrackId?> = _currentTrackId.asStateFlow()

    private val _hasCurrentTrackOverride = MutableStateFlow(false)
    val hasCurrentTrackOverride: StateFlow<Boolean> = _hasCurrentTrackOverride.asStateFlow()

    private val _isPerTrackEditScope = MutableStateFlow(false)
    val isPerTrackEditScope: StateFlow<Boolean> = _isPerTrackEditScope.asStateFlow()

    @Volatile
    private var currentTrackDisplayLabel: String = ""

    private var lyricsJob: Job? = null
    private var artworkCatalogJob: Job? = null
    private var hdUpgradeJob: Job? = null

    @Volatile
    private var lastLyricsTrackKey: String = ""

    private const val AUTO_SEARCH_DEBOUNCE_MS = 500L

    @Volatile
    private var currentArtworkBytes: ByteArray? = null

    private val artworkLock = Any()

    // Track-level in-memory LRU cache so pausing/buffering recovers local/notif artwork in 0 ms
    private val trackArtworkCache = object : LinkedHashMap<String, ExtractedArtwork>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ExtractedArtwork>?): Boolean {
            return size > 24
        }
    }

    @Volatile
    private var cachedTrackKey: String = ""

    @Volatile
    private var cachedArtworkSourceKey: String = ""

    @Volatile
    private var cachedExtractedArtwork: ExtractedArtwork? = null

    @Volatile
    private var lastAttemptedUriKey: String = ""

    @Volatile
    private var inFlightArtKey: String = ""

    @Volatile
    private var catalogFallbackAttemptedKey: String = ""

    @Volatile
    private var hdUpgradeAttemptedKey: String = ""

    @Volatile
    private var inFlightHdUpgradeKey: String = ""

    @Volatile
    private var hdUpgradedTrackKey: String = ""

    private const val SEEK_GRACE_WINDOW_MS = 650L

    @Volatile
    private var seekGraceUntilElapsedMs: Long = 0L

    @Volatile
    private var seekGraceTargetPosMs: Long = 0L

    @Volatile
    private var seekGraceTrackIdentity: String = ""

    private val notificationArtMap = ConcurrentHashMap<String, NotificationArtEntry>()
    private val notificationArtRevision = AtomicLong(0L)

    private val _requestCount = MutableStateFlow(0L)
    val requestCount: StateFlow<Long> = _requestCount.asStateFlow()

    private val _lastRequestTimestamp = MutableStateFlow(0L)
    val lastRequestTimestamp: StateFlow<Long> = _lastRequestTimestamp.asStateFlow()

    private val _stateEvents = MutableSharedFlow<NowPlayingData>(
        replay = 0,
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val stateEvents: SharedFlow<NowPlayingData> = _stateEvents.asSharedFlow()

    private const val PREFS_SYNC_NAME = "clawd_bridge_sync_prefs"
    private const val KEY_SYNC_OFFSET_MS = "sync_offset_ms"
    private const val KEY_AUTO_RESET_SYNC_OFFSET = "auto_reset_sync_offset"
    private const val KEY_DYNAMIC_BACKGROUND_ENABLED = "dynamic_background_enabled"
    private const val KEY_BACKGROUND_STYLE = "background_style"
    private const val KEY_BACKGROUND_VIBRANCY = "background_vibrancy"
    private const val KEY_BACKGROUND_VIBRANCY_FLOAT = "background_vibrancy_float"
    private const val KEY_PLAYER_COVER_STYLE = "player_cover_style"
    private const val KEY_PLAYER_TITLE_ALIGN = "player_title_align"
    private const val KEY_PLAYER_SWIPE_SKIP = "player_swipe_skip"
    private const val KEY_PLAYER_WAVY_SEEK = "player_wavy_seek"
    private const val KEY_PLAYER_BG_MODE = "player_bg_mode"
    private const val KEY_PLAYER_ACCENT_SRC = "player_accent_src"
    private const val KEY_PLAYER_LYRICS_GLOW = "player_lyrics_glow"
    private const val KEY_PLAYER_LYRICS_BLUR = "player_lyrics_blur"
    private const val KEY_PLAYER_LYRICS_ANIM = "player_lyrics_anim"
    private const val KEY_PLAYER_LYRICS_ALIGN = "player_lyrics_align"
    private const val KEY_PLAYER_LYRICS_SIZE = "player_lyrics_size"
    private const val KEY_PLAYER_MOTION_ART = "player_motion_art"
    private const val KEY_PLAYER_LYRICS_COLOR_MODE = "player_lyrics_color_mode"
    private const val KEY_PLAYER_LYRICS_COVER_ACCENT_TONE = "player_lyrics_cover_accent_tone"
    private const val KEY_PLAYER_LYRICS_CUSTOM_COLORS = "player_lyrics_custom_colors"
    private const val KEY_PLAYER_LYRICS_GRADIENT_SHIMMER = "player_lyrics_gradient_shimmer"
    private const val KEY_PLAYER_LYRICS_GRADIENT_SPEED = "player_lyrics_gradient_speed"
    private const val KEY_PLAYER_LYRICS_ADAPTIVE_CONTRAST = "player_lyrics_adaptive_contrast"
    private const val KEY_PLAYER_LYRICS_READABILITY_GUARD = "player_lyrics_readability_guard"
    private const val KEY_PLAYER_LYRICS_DARK_THRESHOLD = "player_lyrics_dark_threshold"
    const val MIN_SYNC_OFFSET_MS = -2000
    const val MAX_SYNC_OFFSET_MS = 2000

    @Volatile
    private var globalSyncOffsetMs: Int = 0
    @Volatile
    private var globalDynamicBackgroundEnabled: Boolean = true
    @Volatile
    private var globalBackgroundStyle: BackgroundStyle = BackgroundStyle.APPLE_MUSIC
    @Volatile
    private var globalBackgroundVibrancyFloat: Float = 0.55f
    @Volatile
    private var globalPlayerStyleConfig: PlayerStyleConfig = PlayerStyleConfig()
    @Volatile
    private var globalPreferredLyricsProvider: String = "auto"

    private val _syncOffsetMs = MutableStateFlow(0)
    val syncOffsetMs: StateFlow<Int> = _syncOffsetMs.asStateFlow()

    private val _autoResetSyncOffset = MutableStateFlow(true)
    val autoResetSyncOffset: StateFlow<Boolean> = _autoResetSyncOffset.asStateFlow()

    private val _dynamicBackgroundEnabled = MutableStateFlow(true)
    val dynamicBackgroundEnabled: StateFlow<Boolean> = _dynamicBackgroundEnabled.asStateFlow()

    private val _backgroundStyle = MutableStateFlow(BackgroundStyle.APPLE_MUSIC)
    val backgroundStyle: StateFlow<BackgroundStyle> = _backgroundStyle.asStateFlow()

    private val _backgroundVibrancy = MutableStateFlow(BackgroundVibrancy.BALANCE)
    val backgroundVibrancy: StateFlow<BackgroundVibrancy> = _backgroundVibrancy.asStateFlow()

    private val _backgroundVibrancyFloat = MutableStateFlow(0.55f)
    val backgroundVibrancyFloat: StateFlow<Float> = _backgroundVibrancyFloat.asStateFlow()

    private val _playerStyleConfig = MutableStateFlow(PlayerStyleConfig())
    val playerStyleConfig: StateFlow<PlayerStyleConfig> = _playerStyleConfig.asStateFlow()

    const val ANCHOR_CORRECTION_THRESHOLD_MS = 120L

    private val requestCounter = AtomicLong(0L)
    private val anchorCounter = AtomicLong(0L)
    private val lastPushedSignature = AtomicReference<String>("")

    internal data class PositionAnchor(
        val hasMedia: Boolean = false,
        val trackIdentity: String = "",
        val baseRawPosMs: Long = 0L,
        val capturedElapsedMs: Long = 0L,
        val durationMs: Long = 0L,
        val playbackSpeed: Float = 1.0f,
        val isPlaying: Boolean = false,
        val positionKnown: Boolean = true,
        val syncOffsetMs: Int = 0
    )

    private val currentPositionAnchor = AtomicReference(PositionAnchor())
    private val _anchorVersion = MutableStateFlow(0L)
    val anchorVersion: StateFlow<Long> = _anchorVersion.asStateFlow()

    @Volatile
    private var lastActiveTrackIdentityForOffset: String = ""

    @Volatile
    private var prefsChangeListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    fun init(context: Context) {
        if (appContext == null) {
            val ctx = context.applicationContext
            appContext = ctx
            TrackOverrideStore.init(ctx)
            val sp = ctx.getSharedPreferences(PREFS_SYNC_NAME, Context.MODE_PRIVATE)
            globalSyncOffsetMs = sp.getInt(KEY_SYNC_OFFSET_MS, 0)
                .coerceIn(MIN_SYNC_OFFSET_MS, MAX_SYNC_OFFSET_MS)
            _autoResetSyncOffset.value = sp.getBoolean(KEY_AUTO_RESET_SYNC_OFFSET, true)
            globalDynamicBackgroundEnabled = sp.getBoolean(KEY_DYNAMIC_BACKGROUND_ENABLED, true)
            globalBackgroundStyle = BackgroundStyle.fromId(sp.getString(KEY_BACKGROUND_STYLE, null))
            val initialVibrancy = BackgroundVibrancy.fromId(sp.getString(KEY_BACKGROUND_VIBRANCY, null))
            globalBackgroundVibrancyFloat = if (sp.contains(KEY_BACKGROUND_VIBRANCY_FLOAT)) {
                sp.getFloat(KEY_BACKGROUND_VIBRANCY_FLOAT, initialVibrancy.toFloatValue()).coerceIn(0f, 1f)
            } else {
                initialVibrancy.toFloatValue()
            }
            globalPlayerStyleConfig = readPlayerStyle(sp)
            recomputeEffectiveTrackSettings()

            val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
                when (key) {
                    KEY_DYNAMIC_BACKGROUND_ENABLED -> {
                        globalDynamicBackgroundEnabled =
                            prefs.getBoolean(KEY_DYNAMIC_BACKGROUND_ENABLED, true)
                        recomputeEffectiveTrackSettings()
                    }
                    KEY_SYNC_OFFSET_MS -> {
                        globalSyncOffsetMs = prefs.getInt(KEY_SYNC_OFFSET_MS, 0)
                            .coerceIn(MIN_SYNC_OFFSET_MS, MAX_SYNC_OFFSET_MS)
                        recomputeEffectiveTrackSettings()
                    }
                    KEY_AUTO_RESET_SYNC_OFFSET -> {
                        _autoResetSyncOffset.value = prefs.getBoolean(KEY_AUTO_RESET_SYNC_OFFSET, true)
                    }
                    KEY_BACKGROUND_STYLE -> {
                        globalBackgroundStyle = BackgroundStyle.fromId(
                            prefs.getString(KEY_BACKGROUND_STYLE, null)
                        )
                        recomputeEffectiveTrackSettings()
                    }
                    KEY_BACKGROUND_VIBRANCY -> {
                        val v = BackgroundVibrancy.fromId(prefs.getString(KEY_BACKGROUND_VIBRANCY, null))
                        if (!prefs.contains(KEY_BACKGROUND_VIBRANCY_FLOAT)) {
                            globalBackgroundVibrancyFloat = v.toFloatValue()
                        }
                        recomputeEffectiveTrackSettings()
                    }
                    KEY_BACKGROUND_VIBRANCY_FLOAT -> {
                        globalBackgroundVibrancyFloat =
                            prefs.getFloat(KEY_BACKGROUND_VIBRANCY_FLOAT, 0.55f).coerceIn(0f, 1f)
                        recomputeEffectiveTrackSettings()
                    }
                    KEY_PLAYER_COVER_STYLE,
                    KEY_PLAYER_TITLE_ALIGN,
                    KEY_PLAYER_SWIPE_SKIP,
                    KEY_PLAYER_WAVY_SEEK,
                    KEY_PLAYER_BG_MODE,
                    KEY_PLAYER_ACCENT_SRC,
                    KEY_PLAYER_LYRICS_GLOW,
                    KEY_PLAYER_LYRICS_BLUR,
                    KEY_PLAYER_LYRICS_ANIM,
                    KEY_PLAYER_LYRICS_ALIGN,
                    KEY_PLAYER_LYRICS_SIZE,
                    KEY_PLAYER_MOTION_ART,
                    KEY_PLAYER_LYRICS_COLOR_MODE,
                    KEY_PLAYER_LYRICS_COVER_ACCENT_TONE,
                    KEY_PLAYER_LYRICS_CUSTOM_COLORS,
                    KEY_PLAYER_LYRICS_GRADIENT_SHIMMER,
                    KEY_PLAYER_LYRICS_GRADIENT_SPEED,
                    KEY_PLAYER_LYRICS_ADAPTIVE_CONTRAST,
                    KEY_PLAYER_LYRICS_READABILITY_GUARD,
                    KEY_PLAYER_LYRICS_DARK_THRESHOLD -> {
                        globalPlayerStyleConfig = readPlayerStyle(prefs)
                        recomputeEffectiveTrackSettings()
                    }
                }
            }
            prefsChangeListener = listener
            sp.registerOnSharedPreferenceChangeListener(listener)
        }
    }

    private fun parseCustomColorsPref(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return PlayerStyleConfig.DEFAULT_CUSTOM_LYRICS_COLORS
        val parsed = raw.split(",")
            .map { it.trim() }
            .filter { it.matches(Regex("^#[0-9A-Fa-f]{6}$")) }
            .take(3)
        return parsed.ifEmpty { PlayerStyleConfig.DEFAULT_CUSTOM_LYRICS_COLORS }
    }

    private fun readPlayerStyle(sp: SharedPreferences): PlayerStyleConfig {
        val adaptiveEnabled = sp.getBoolean(KEY_PLAYER_LYRICS_ADAPTIVE_CONTRAST, true)
        val readabilityGuard = if (sp.contains(KEY_PLAYER_LYRICS_READABILITY_GUARD)) {
            LyricsReadabilityGuard.fromId(sp.getString(KEY_PLAYER_LYRICS_READABILITY_GUARD, null))
        } else {
            if (adaptiveEnabled) LyricsReadabilityGuard.AUTO else LyricsReadabilityGuard.OFF
        }
        return PlayerStyleConfig(
            coverStyle = PlayerCoverStyle.fromId(sp.getString(KEY_PLAYER_COVER_STYLE, null)),
            titleAlignment = PlayerTitleAlignment.fromId(sp.getString(KEY_PLAYER_TITLE_ALIGN, null)),
            swipeCoverToSkip = sp.getBoolean(KEY_PLAYER_SWIPE_SKIP, true),
            wavySeekbarEnabled = sp.getBoolean(KEY_PLAYER_WAVY_SEEK, true),
            backgroundMode = PlayerBackgroundMode.fromId(sp.getString(KEY_PLAYER_BG_MODE, null)),
            accentSource = PlayerAccentSource.fromId(sp.getString(KEY_PLAYER_ACCENT_SRC, null)),
            lyricsGlowLevel = LyricsGlowLevel.fromId(sp.getString(KEY_PLAYER_LYRICS_GLOW, null)),
            lyricsBlurLevel = LyricsBlurLevel.fromId(sp.getString(KEY_PLAYER_LYRICS_BLUR, null)),
            lyricsAnimationStyle = LyricsAnimationStyle.fromId(sp.getString(KEY_PLAYER_LYRICS_ANIM, null)),
            lyricsTextAlign = LyricsTextAlign.fromId(sp.getString(KEY_PLAYER_LYRICS_ALIGN, null)),
            lyricsTextSize = LyricsTextSize.fromId(sp.getString(KEY_PLAYER_LYRICS_SIZE, null)),
            motionArtEnabled = sp.getBoolean(KEY_PLAYER_MOTION_ART, true),
            lyricsColorMode = LyricsColorMode.fromId(sp.getString(KEY_PLAYER_LYRICS_COLOR_MODE, null)),
            lyricsCoverAccentTone = LyricsCoverAccentTone.fromId(sp.getString(KEY_PLAYER_LYRICS_COVER_ACCENT_TONE, null)),
            lyricsCustomColorsHex = parseCustomColorsPref(sp.getString(KEY_PLAYER_LYRICS_CUSTOM_COLORS, null)),
            lyricsGradientShimmerEnabled = sp.getBoolean(KEY_PLAYER_LYRICS_GRADIENT_SHIMMER, false),
            lyricsGradientSpeed = sp.getFloat(KEY_PLAYER_LYRICS_GRADIENT_SPEED, 1.0f).coerceIn(0.25f, 2.5f),
            lyricsAdaptiveContrastEnabled = readabilityGuard != LyricsReadabilityGuard.OFF,
            lyricsReadabilityGuard = readabilityGuard,
            lyricsDarkTextThreshold = sp.getFloat(KEY_PLAYER_LYRICS_DARK_THRESHOLD, 0.48f).coerceIn(0.15f, 0.85f)
        )
    }

    fun setPerTrackEditScope(perTrack: Boolean) {
        _isPerTrackEditScope.value = perTrack && _currentTrackId.value != null
    }

    fun runLyricsProvidersDiagnostics(
        artist: String = "The Weeknd",
        title: String = "Blinding Lights",
        trackDurationMs: Long = 200_000L,
        ignoreCooldown: Boolean = false,
        album: String = ""
    ) {
        if (_lyricsDiagnosticsRunning.value) return
        _lyricsDiagnosticsRunning.value = true
        val resolvedAlbum = album.ifBlank {
            val active = _playerUiState.value
            if (active.hasMedia && active.artist == artist && active.title == title) active.album else ""
        }
        ioScope.launch {
            try {
                val report = LyricsCatalogResolver.diagnoseAllProviders(
                    rawArtist = artist,
                    rawTitle = title,
                    trackDurationMs = trackDurationMs,
                    ignoreCooldown = ignoreCooldown,
                    rawAlbum = resolvedAlbum
                )
                _lyricsDiagnosticsReport.value = report
            } finally {
                _lyricsDiagnosticsRunning.value = false
            }
        }
    }

    private fun recomputeEffectiveTrackSettings() {
        val trackId = _currentTrackId.value
        val override = TrackOverrideStore.get(trackId)
        val hasPersonal = override != null && !override.isEffectivelyEmpty()
        _hasCurrentTrackOverride.value = hasPersonal

        val effBgStyle = override?.backgroundStyle ?: globalBackgroundStyle
        val effDynBg = override?.dynamicBackgroundEnabled ?: globalDynamicBackgroundEnabled
        val effVibFloat = (override?.backgroundVibrancyFloat ?: globalBackgroundVibrancyFloat).coerceIn(0f, 1f)
        val effSync = (override?.syncOffsetMs ?: globalSyncOffsetMs).coerceIn(MIN_SYNC_OFFSET_MS, MAX_SYNC_OFFSET_MS)
        val effProvider = override?.preferredLyricsProvider ?: globalPreferredLyricsProvider
        val effPlayerStyle = override?.applyToPlayerStyleConfig(globalPlayerStyleConfig) ?: globalPlayerStyleConfig

        _backgroundStyle.value = effBgStyle
        _dynamicBackgroundEnabled.value = effDynBg
        _backgroundVibrancyFloat.value = effVibFloat
        _backgroundVibrancy.value = BackgroundVibrancy.fromFloat(effVibFloat)
        _syncOffsetMs.value = effSync
        _preferredLyricsProvider.value = effProvider
        _playerStyleConfig.value = effPlayerStyle
    }

    fun resetCurrentTrackOverride() {
        val trackId = _currentTrackId.value ?: return
        val prevOffset = _syncOffsetMs.value
        val prevProvider = _preferredLyricsProvider.value
        val hadSelectedCand = TrackOverrideStore.get(trackId)?.selectedCandidateKey != null
        TrackOverrideStore.remove(trackId)
        val track = _playerUiState.value.takeIf { it.hasMedia } ?: _liveState.value.takeIf { it.hasMedia }
        if (track != null && hadSelectedCand) {
            LyricsCatalogResolver.clearManualOverride(track.artist, track.title)
        }
        recomputeEffectiveTrackSettings()
        if (_syncOffsetMs.value != prevOffset) {
            syncSnapshot(forcePush = true, forcePositionSync = true)
        }
        if (track != null && (_preferredLyricsProvider.value != prevProvider || hadSelectedCand)) {
            loadLyricsForCurrentTrack(
                forceRefresh = false,
                preferredProvider = null,
                isAutomatic = true
            )
        }
    }

    fun setBackgroundStyle(style: BackgroundStyle, forCurrentTrack: Boolean = _isPerTrackEditScope.value) {
        val trackId = _currentTrackId.value
        if (forCurrentTrack && trackId != null) {
            TrackOverrideStore.update(trackId, currentTrackDisplayLabel) {
                it.copy(backgroundStyle = style)
            }
        } else {
            globalBackgroundStyle = style
            if (trackId != null && TrackOverrideStore.get(trackId)?.backgroundStyle != null) {
                TrackOverrideStore.update(trackId, currentTrackDisplayLabel) {
                    it.copy(backgroundStyle = null)
                }
            }
            appContext?.getSharedPreferences(PREFS_SYNC_NAME, Context.MODE_PRIVATE)
                ?.edit()
                ?.putString(KEY_BACKGROUND_STYLE, style.id)
                ?.apply()
        }
        recomputeEffectiveTrackSettings()
    }

    fun setBackgroundVibrancy(vibrancy: BackgroundVibrancy, forCurrentTrack: Boolean = _isPerTrackEditScope.value) {
        setBackgroundVibrancyFloat(vibrancy.toFloatValue(), forCurrentTrack = forCurrentTrack)
    }

    fun setBackgroundVibrancyFloat(value: Float, forCurrentTrack: Boolean = _isPerTrackEditScope.value) {
        val clamped = value.coerceIn(0f, 1f)
        val nearest = BackgroundVibrancy.fromFloat(clamped)
        val trackId = _currentTrackId.value
        if (forCurrentTrack && trackId != null) {
            TrackOverrideStore.update(trackId, currentTrackDisplayLabel) {
                it.copy(backgroundVibrancyFloat = clamped)
            }
        } else {
            globalBackgroundVibrancyFloat = clamped
            if (trackId != null && TrackOverrideStore.get(trackId)?.backgroundVibrancyFloat != null) {
                TrackOverrideStore.update(trackId, currentTrackDisplayLabel) {
                    it.copy(backgroundVibrancyFloat = null)
                }
            }
            appContext?.getSharedPreferences(PREFS_SYNC_NAME, Context.MODE_PRIVATE)
                ?.edit()
                ?.putFloat(KEY_BACKGROUND_VIBRANCY_FLOAT, clamped)
                ?.putString(KEY_BACKGROUND_VIBRANCY, nearest.id)
                ?.apply()
        }
        recomputeEffectiveTrackSettings()
    }

    fun updatePlayerStyle(
        forCurrentTrack: Boolean = _isPerTrackEditScope.value,
        transform: (PlayerStyleConfig) -> PlayerStyleConfig
    ) {
        val prevEffective = _playerStyleConfig.value
        val rawNext = transform(prevEffective)
        val syncedGuard = when {
            rawNext.lyricsReadabilityGuard != prevEffective.lyricsReadabilityGuard -> rawNext.lyricsReadabilityGuard
            rawNext.lyricsAdaptiveContrastEnabled != prevEffective.lyricsAdaptiveContrastEnabled -> {
                if (rawNext.lyricsAdaptiveContrastEnabled) LyricsReadabilityGuard.AUTO else LyricsReadabilityGuard.OFF
            }
            else -> rawNext.lyricsReadabilityGuard
        }
        val syncedAdaptive = syncedGuard != LyricsReadabilityGuard.OFF
        val next = rawNext.copy(
            lyricsCustomColorsHex = rawNext.lyricsCustomColorsHex
                .map { it.trim() }
                .filter { it.matches(Regex("^#[0-9A-Fa-f]{6}$")) }
                .take(3)
                .ifEmpty { PlayerStyleConfig.DEFAULT_CUSTOM_LYRICS_COLORS },
            lyricsGradientSpeed = rawNext.lyricsGradientSpeed.coerceIn(0.25f, 2.5f),
            lyricsReadabilityGuard = syncedGuard,
            lyricsAdaptiveContrastEnabled = syncedAdaptive,
            lyricsDarkTextThreshold = rawNext.lyricsDarkTextThreshold.coerceIn(0.15f, 0.85f)
        )

        val trackId = _currentTrackId.value
        if (forCurrentTrack && trackId != null) {
            TrackOverrideStore.update(trackId, currentTrackDisplayLabel) { existing ->
                existing.withPlayerStyleDiff(prevEffective, next)
            }
            recomputeEffectiveTrackSettings()
            return
        }

        val updatedGlobal = globalPlayerStyleConfig.let { g ->
            g.copy(
                coverStyle = if (next.coverStyle != prevEffective.coverStyle) next.coverStyle else g.coverStyle,
                titleAlignment = if (next.titleAlignment != prevEffective.titleAlignment) next.titleAlignment else g.titleAlignment,
                swipeCoverToSkip = if (next.swipeCoverToSkip != prevEffective.swipeCoverToSkip) next.swipeCoverToSkip else g.swipeCoverToSkip,
                wavySeekbarEnabled = if (next.wavySeekbarEnabled != prevEffective.wavySeekbarEnabled) next.wavySeekbarEnabled else g.wavySeekbarEnabled,
                backgroundMode = if (next.backgroundMode != prevEffective.backgroundMode) next.backgroundMode else g.backgroundMode,
                accentSource = if (next.accentSource != prevEffective.accentSource) next.accentSource else g.accentSource,
                lyricsGlowLevel = if (next.lyricsGlowLevel != prevEffective.lyricsGlowLevel) next.lyricsGlowLevel else g.lyricsGlowLevel,
                lyricsBlurLevel = if (next.lyricsBlurLevel != prevEffective.lyricsBlurLevel) next.lyricsBlurLevel else g.lyricsBlurLevel,
                lyricsAnimationStyle = if (next.lyricsAnimationStyle != prevEffective.lyricsAnimationStyle) next.lyricsAnimationStyle else g.lyricsAnimationStyle,
                lyricsTextAlign = if (next.lyricsTextAlign != prevEffective.lyricsTextAlign) next.lyricsTextAlign else g.lyricsTextAlign,
                lyricsTextSize = if (next.lyricsTextSize != prevEffective.lyricsTextSize) next.lyricsTextSize else g.lyricsTextSize,
                motionArtEnabled = if (next.motionArtEnabled != prevEffective.motionArtEnabled) next.motionArtEnabled else g.motionArtEnabled,
                lyricsColorMode = if (next.lyricsColorMode != prevEffective.lyricsColorMode) next.lyricsColorMode else g.lyricsColorMode,
                lyricsCoverAccentTone = if (next.lyricsCoverAccentTone != prevEffective.lyricsCoverAccentTone) next.lyricsCoverAccentTone else g.lyricsCoverAccentTone,
                lyricsCustomColorsHex = if (next.lyricsCustomColorsHex != prevEffective.lyricsCustomColorsHex) next.lyricsCustomColorsHex else g.lyricsCustomColorsHex,
                lyricsGradientShimmerEnabled = if (next.lyricsGradientShimmerEnabled != prevEffective.lyricsGradientShimmerEnabled) next.lyricsGradientShimmerEnabled else g.lyricsGradientShimmerEnabled,
                lyricsGradientSpeed = if (next.lyricsGradientSpeed != prevEffective.lyricsGradientSpeed) next.lyricsGradientSpeed else g.lyricsGradientSpeed,
                lyricsAdaptiveContrastEnabled = if (next.lyricsAdaptiveContrastEnabled != prevEffective.lyricsAdaptiveContrastEnabled) next.lyricsAdaptiveContrastEnabled else g.lyricsAdaptiveContrastEnabled,
                lyricsReadabilityGuard = if (next.lyricsReadabilityGuard != prevEffective.lyricsReadabilityGuard) next.lyricsReadabilityGuard else g.lyricsReadabilityGuard,
                lyricsDarkTextThreshold = if (next.lyricsDarkTextThreshold != prevEffective.lyricsDarkTextThreshold) next.lyricsDarkTextThreshold else g.lyricsDarkTextThreshold
            )
        }
        globalPlayerStyleConfig = updatedGlobal
        if (trackId != null && TrackOverrideStore.get(trackId) != null) {
            TrackOverrideStore.update(trackId, currentTrackDisplayLabel) { ov ->
                ov.copy(
                    coverStyle = if (next.coverStyle != prevEffective.coverStyle) null else ov.coverStyle,
                    titleAlignment = if (next.titleAlignment != prevEffective.titleAlignment) null else ov.titleAlignment,
                    swipeCoverToSkip = if (next.swipeCoverToSkip != prevEffective.swipeCoverToSkip) null else ov.swipeCoverToSkip,
                    wavySeekbarEnabled = if (next.wavySeekbarEnabled != prevEffective.wavySeekbarEnabled) null else ov.wavySeekbarEnabled,
                    playerBgMode = if (next.backgroundMode != prevEffective.backgroundMode) null else ov.playerBgMode,
                    accentSource = if (next.accentSource != prevEffective.accentSource) null else ov.accentSource,
                    lyricsGlowLevel = if (next.lyricsGlowLevel != prevEffective.lyricsGlowLevel) null else ov.lyricsGlowLevel,
                    lyricsBlurLevel = if (next.lyricsBlurLevel != prevEffective.lyricsBlurLevel) null else ov.lyricsBlurLevel,
                    lyricsAnimationStyle = if (next.lyricsAnimationStyle != prevEffective.lyricsAnimationStyle) null else ov.lyricsAnimationStyle,
                    lyricsTextAlign = if (next.lyricsTextAlign != prevEffective.lyricsTextAlign) null else ov.lyricsTextAlign,
                    lyricsTextSize = if (next.lyricsTextSize != prevEffective.lyricsTextSize) null else ov.lyricsTextSize,
                    motionArtEnabled = if (next.motionArtEnabled != prevEffective.motionArtEnabled) null else ov.motionArtEnabled,
                    lyricsColorMode = if (next.lyricsColorMode != prevEffective.lyricsColorMode) null else ov.lyricsColorMode,
                    lyricsCoverAccentTone = if (next.lyricsCoverAccentTone != prevEffective.lyricsCoverAccentTone) null else ov.lyricsCoverAccentTone,
                    lyricsCustomColorsHex = if (next.lyricsCustomColorsHex != prevEffective.lyricsCustomColorsHex) null else ov.lyricsCustomColorsHex,
                    lyricsGradientShimmerEnabled = if (next.lyricsGradientShimmerEnabled != prevEffective.lyricsGradientShimmerEnabled) null else ov.lyricsGradientShimmerEnabled,
                    lyricsGradientSpeed = if (next.lyricsGradientSpeed != prevEffective.lyricsGradientSpeed) null else ov.lyricsGradientSpeed,
                    lyricsReadabilityGuard = if (next.lyricsReadabilityGuard != prevEffective.lyricsReadabilityGuard) null else ov.lyricsReadabilityGuard,
                    lyricsDarkTextThreshold = if (next.lyricsDarkTextThreshold != prevEffective.lyricsDarkTextThreshold) null else ov.lyricsDarkTextThreshold
                )
            }
        }
        appContext?.getSharedPreferences(PREFS_SYNC_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(KEY_PLAYER_COVER_STYLE, updatedGlobal.coverStyle.id)
            ?.putString(KEY_PLAYER_TITLE_ALIGN, updatedGlobal.titleAlignment.id)
            ?.putBoolean(KEY_PLAYER_SWIPE_SKIP, updatedGlobal.swipeCoverToSkip)
            ?.putBoolean(KEY_PLAYER_WAVY_SEEK, updatedGlobal.wavySeekbarEnabled)
            ?.putString(KEY_PLAYER_BG_MODE, updatedGlobal.backgroundMode.id)
            ?.putString(KEY_PLAYER_ACCENT_SRC, updatedGlobal.accentSource.id)
            ?.putString(KEY_PLAYER_LYRICS_GLOW, updatedGlobal.lyricsGlowLevel.id)
            ?.putString(KEY_PLAYER_LYRICS_BLUR, updatedGlobal.lyricsBlurLevel.id)
            ?.putString(KEY_PLAYER_LYRICS_ANIM, updatedGlobal.lyricsAnimationStyle.id)
            ?.putString(KEY_PLAYER_LYRICS_ALIGN, updatedGlobal.lyricsTextAlign.id)
            ?.putString(KEY_PLAYER_LYRICS_SIZE, updatedGlobal.lyricsTextSize.id)
            ?.putBoolean(KEY_PLAYER_MOTION_ART, updatedGlobal.motionArtEnabled)
            ?.putString(KEY_PLAYER_LYRICS_COLOR_MODE, updatedGlobal.lyricsColorMode.id)
            ?.putString(KEY_PLAYER_LYRICS_COVER_ACCENT_TONE, updatedGlobal.lyricsCoverAccentTone.id)
            ?.putString(KEY_PLAYER_LYRICS_CUSTOM_COLORS, updatedGlobal.lyricsCustomColorsHex.joinToString(","))
            ?.putBoolean(KEY_PLAYER_LYRICS_GRADIENT_SHIMMER, updatedGlobal.lyricsGradientShimmerEnabled)
            ?.putFloat(KEY_PLAYER_LYRICS_GRADIENT_SPEED, updatedGlobal.lyricsGradientSpeed)
            ?.putBoolean(KEY_PLAYER_LYRICS_ADAPTIVE_CONTRAST, updatedGlobal.lyricsAdaptiveContrastEnabled)
            ?.putString(KEY_PLAYER_LYRICS_READABILITY_GUARD, updatedGlobal.lyricsReadabilityGuard.id)
            ?.putFloat(KEY_PLAYER_LYRICS_DARK_THRESHOLD, updatedGlobal.lyricsDarkTextThreshold)
            ?.apply()
        recomputeEffectiveTrackSettings()
    }

    fun resetLyricsStyleConfig(forCurrentTrack: Boolean = _isPerTrackEditScope.value) {
        updatePlayerStyle(forCurrentTrack = forCurrentTrack) { current ->
            current.copy(
                lyricsGlowLevel = LyricsGlowLevel.SOFT,
                lyricsBlurLevel = LyricsBlurLevel.OFF,
                lyricsAnimationStyle = LyricsAnimationStyle.KARAOKE_BEAM,
                lyricsTextAlign = LyricsTextAlign.LEFT,
                lyricsTextSize = LyricsTextSize.NORMAL,
                lyricsColorMode = LyricsColorMode.WHITE,
                lyricsCoverAccentTone = LyricsCoverAccentTone.AUTO,
                lyricsCustomColorsHex = PlayerStyleConfig.DEFAULT_CUSTOM_LYRICS_COLORS,
                lyricsGradientShimmerEnabled = false,
                lyricsGradientSpeed = 1.0f,
                lyricsAdaptiveContrastEnabled = true,
                lyricsReadabilityGuard = LyricsReadabilityGuard.AUTO,
                lyricsDarkTextThreshold = 0.48f
            )
        }
    }

    fun setDynamicBackgroundEnabled(enabled: Boolean, forCurrentTrack: Boolean = _isPerTrackEditScope.value) {
        val trackId = _currentTrackId.value
        if (forCurrentTrack && trackId != null) {
            TrackOverrideStore.update(trackId, currentTrackDisplayLabel) {
                it.copy(dynamicBackgroundEnabled = enabled)
            }
        } else {
            globalDynamicBackgroundEnabled = enabled
            if (trackId != null && TrackOverrideStore.get(trackId)?.dynamicBackgroundEnabled != null) {
                TrackOverrideStore.update(trackId, currentTrackDisplayLabel) {
                    it.copy(dynamicBackgroundEnabled = null)
                }
            }
            appContext?.getSharedPreferences(PREFS_SYNC_NAME, Context.MODE_PRIVATE)
                ?.edit()
                ?.putBoolean(KEY_DYNAMIC_BACKGROUND_ENABLED, enabled)
                ?.apply()
        }
        recomputeEffectiveTrackSettings()
    }

    fun setAutoResetSyncOffset(enabled: Boolean) {
        _autoResetSyncOffset.value = enabled
        appContext?.getSharedPreferences(PREFS_SYNC_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putBoolean(KEY_AUTO_RESET_SYNC_OFFSET, enabled)
            ?.apply()
    }

    internal fun maybeAutoResetSyncOffsetForTrack(trackIdentity: String) {
        if (trackIdentity.isBlank()) return
        val parts = trackIdentity.split("|")
        val derivedTrackId = when {
            parts.size >= 3 -> TrackId.from(parts[1], parts.drop(2).joinToString("|"))
            parts.size == 2 -> TrackId.from(parts[0], parts[1])
            else -> TrackId.from("", trackIdentity)
        }
        onActiveTrackObserved(
            trackKeyForOffset = trackIdentity,
            trackId = derivedTrackId,
            displayLabel = trackIdentity
        )
    }

    private fun onActiveTrackObserved(
        trackKeyForOffset: String,
        trackId: TrackId?,
        displayLabel: String
    ) {
        val trackChanged = lastActiveTrackIdentityForOffset != trackKeyForOffset
        if (trackChanged) {
            val prev = lastActiveTrackIdentityForOffset
            lastActiveTrackIdentityForOffset = trackKeyForOffset
            if (prev.isNotEmpty() && _autoResetSyncOffset.value && globalSyncOffsetMs != 0) {
                globalSyncOffsetMs = 0
                appContext?.getSharedPreferences(PREFS_SYNC_NAME, Context.MODE_PRIVATE)
                    ?.edit()
                    ?.putInt(KEY_SYNC_OFFSET_MS, 0)
                    ?.apply()
            }
        }
        currentTrackDisplayLabel = displayLabel
        if (_currentTrackId.value?.key != trackId?.key || trackChanged) {
            _currentTrackId.value = trackId
            if (trackId == null) {
                _isPerTrackEditScope.value = false
            }
            recomputeEffectiveTrackSettings()
        }
    }

    private fun clearActiveTrackContext() {
        currentTrackDisplayLabel = ""
        if (_currentTrackId.value != null) {
            _currentTrackId.value = null
            _isPerTrackEditScope.value = false
            recomputeEffectiveTrackSettings()
        }
    }

    fun setSyncOffsetMs(offsetMs: Int, forCurrentTrack: Boolean = _isPerTrackEditScope.value) {
        val clamped = offsetMs.coerceIn(MIN_SYNC_OFFSET_MS, MAX_SYNC_OFFSET_MS)
        val trackId = _currentTrackId.value
        if (forCurrentTrack && trackId != null) {
            TrackOverrideStore.update(trackId, currentTrackDisplayLabel) {
                it.copy(syncOffsetMs = clamped)
            }
        } else {
            globalSyncOffsetMs = clamped
            if (trackId != null && TrackOverrideStore.get(trackId)?.syncOffsetMs != null) {
                TrackOverrideStore.update(trackId, currentTrackDisplayLabel) {
                    it.copy(syncOffsetMs = null)
                }
            }
            appContext?.getSharedPreferences(PREFS_SYNC_NAME, Context.MODE_PRIVATE)
                ?.edit()
                ?.putInt(KEY_SYNC_OFFSET_MS, clamped)
                ?.apply()
        }
        recomputeEffectiveTrackSettings()
        syncSnapshot(forcePush = true, forcePositionSync = true)
    }

    internal fun applyOffset(positionMs: Long, durationMs: Long, offsetMs: Int): Long {
        val shifted = positionMs + offsetMs
        return if (durationMs > 0) {
            shifted.coerceIn(0L, durationMs)
        } else {
            shifted.coerceAtLeast(0L)
        }
    }

    internal fun computeAnchoredPositionMs(
        anchor: PositionAnchor,
        nowElapsedMs: Long = SystemClock.elapsedRealtime()
    ): Long {
        if (!anchor.hasMedia || !anchor.positionKnown) return 0L
        val raw = if (anchor.isPlaying) {
            val elapsed = (nowElapsedMs - anchor.capturedElapsedMs).coerceAtLeast(0L)
            val speed = if (anchor.playbackSpeed > 0f) anchor.playbackSpeed else 1.0f
            anchor.baseRawPosMs + (elapsed * speed).toLong()
        } else {
            anchor.baseRawPosMs
        }
        val clampedRaw = if (anchor.durationMs > 0L) {
            raw.coerceIn(0L, anchor.durationMs)
        } else {
            raw.coerceAtLeast(0L)
        }
        return applyOffset(clampedRaw, anchor.durationMs, anchor.syncOffsetMs)
    }

    internal fun hasMeaningfulTrackOrPlaybackChange(
        prev: NowPlayingData,
        next: NowPlayingData,
        prevAnchor: PositionAnchor,
        nextAnchor: PositionAnchor,
        nowElapsedMs: Long,
        forcePositionSync: Boolean = false
    ): Boolean {
        if (prev.hasMedia != next.hasMedia) return true
        if (!prev.hasMedia && !next.hasMedia) return false
        if (prev.isPlaying != next.isPlaying) return true
        if (prev.player != next.player) return true
        if (prev.artist != next.artist) return true
        if (prev.title != next.title) return true
        if (prev.album != next.album) return true
        if (prev.durationMs != next.durationMs) return true
        if (abs(prev.playbackSpeed - next.playbackSpeed) > 0.001f) return true
        if (prev.positionKnown != next.positionKnown) return true
        if (prev.accentColorHex != next.accentColorHex) return true
        if (prev.accentColorsHex != next.accentColorsHex) return true
        if (prev.extendedColorsHex != next.extendedColorsHex) return true
        if (prev.gridColorsHex != next.gridColorsHex) return true
        if (prev.hasArtwork != next.hasArtwork) return true
        if (prevAnchor.syncOffsetMs != nextAnchor.syncOffsetMs) return true
        if (forcePositionSync) return true
        if (prevAnchor.trackIdentity != nextAnchor.trackIdentity) return true
        val expectedPos = computeAnchoredPositionMs(prevAnchor, nowElapsedMs)
        val actualPos = computeAnchoredPositionMs(nextAnchor, nowElapsedMs)
        return abs(actualPos - expectedPos) > 750L
    }

    internal fun shouldUpdateAnchor(
        prevAnchor: PositionAnchor,
        nextAnchor: PositionAnchor,
        nowElapsedMs: Long,
        forcePositionSync: Boolean = false
    ): Boolean {
        if (forcePositionSync) return true
        if (prevAnchor.hasMedia != nextAnchor.hasMedia) return true
        if (!prevAnchor.hasMedia && !nextAnchor.hasMedia) return false
        if (prevAnchor.isPlaying != nextAnchor.isPlaying) return true
        if (prevAnchor.trackIdentity != nextAnchor.trackIdentity) return true
        if (prevAnchor.durationMs != nextAnchor.durationMs) return true
        if (abs(prevAnchor.playbackSpeed - nextAnchor.playbackSpeed) > 0.001f) return true
        if (prevAnchor.positionKnown != nextAnchor.positionKnown) return true
        if (prevAnchor.syncOffsetMs != nextAnchor.syncOffsetMs) return true
        val expectedPos = computeAnchoredPositionMs(prevAnchor, nowElapsedMs)
        val actualPos = computeAnchoredPositionMs(nextAnchor, nowElapsedMs)
        return abs(actualPos - expectedPos) >= ANCHOR_CORRECTION_THRESHOLD_MS
    }

    private fun updatePositionAnchorIfNeeded(
        newAnchor: PositionAnchor,
        nowElapsedMs: Long,
        forcePositionSync: Boolean
    ): Pair<PositionAnchor, PositionAnchor> {
        val prevAnchor = currentPositionAnchor.get()
        return if (shouldUpdateAnchor(prevAnchor, newAnchor, nowElapsedMs, forcePositionSync)) {
            currentPositionAnchor.set(newAnchor)
            _anchorVersion.value = anchorCounter.incrementAndGet()
            prevAnchor to newAnchor
        } else {
            prevAnchor to prevAnchor
        }
    }

    private fun clearPositionAnchor() {
        val prev = currentPositionAnchor.getAndSet(PositionAnchor())
        if (prev.hasMedia) {
            _anchorVersion.value = anchorCounter.incrementAndGet()
        }
    }

    // ---- Media Transport Controls (works seamlessly for MediaController & TestMediaSimulator) ----

    fun togglePlayPause() {
        if (TestMediaSimulator.isSimulatorActive.value) {
            if (TestMediaSimulator.isPlaying.value) TestMediaSimulator.pause()
            else TestMediaSimulator.play()
            return
        }
        val controller = activeController.get() ?: return
        runCatching {
            val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
            if (playing) controller.transportControls.pause()
            else controller.transportControls.play()
        }
    }

    fun skipToNext() {
        if (TestMediaSimulator.isSimulatorActive.value) {
            TestMediaSimulator.nextTrack()
            return
        }
        val controller = activeController.get() ?: return
        runCatching { controller.transportControls.skipToNext() }
    }

    fun skipToPrevious() {
        if (TestMediaSimulator.isSimulatorActive.value) {
            TestMediaSimulator.previousTrack()
            return
        }
        val controller = activeController.get() ?: return
        runCatching { controller.transportControls.skipToPrevious() }
    }

    internal fun resolveGraceAdjustedPositionMs(
        calculatedPosMs: Long,
        nowElapsedMs: Long,
        graceUntilElapsedMs: Long,
        graceTargetPosMs: Long,
        durationMs: Long,
        isPlaying: Boolean,
        playbackSpeed: Float = 1.0f
    ): Long {
        if (nowElapsedMs < graceUntilElapsedMs) {
            val startElapsedMs = graceUntilElapsedMs - SEEK_GRACE_WINDOW_MS
            val dtMs = if (isPlaying) {
                ((nowElapsedMs - startElapsedMs).coerceAtLeast(0L) * playbackSpeed.coerceAtLeast(0.25f)).toLong()
            } else {
                0L
            }
            val projected = graceTargetPosMs + dtMs
            return if (durationMs > 0L) projected.coerceIn(0L, durationMs) else projected.coerceAtLeast(0L)
        }
        return calculatedPosMs
    }

    internal fun formatArtworkDebugStatus(widthPx: Int, heightPx: Int, @Suppress("UNUSED_PARAMETER") note: String = ""): String {
        val quality = if (minOf(widthPx, heightPx) >= ArtworkExtractor.HD_QUALITY_MIN_PX) "HD" else "SD"
        return "Готова • ${widthPx}×${heightPx} • $quality"
    }

    fun seekToPosition(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        val snap = _playerUiState.value
        seekGraceTargetPosMs = clamped
        seekGraceUntilElapsedMs = SystemClock.elapsedRealtime() + SEEK_GRACE_WINDOW_MS
        seekGraceTrackIdentity = "${snap.player}|${snap.artist}|${snap.title}"

        if (TestMediaSimulator.isSimulatorActive.value) {
            TestMediaSimulator.seekTo(clamped)
            return
        }
        val controller = activeController.get() ?: return
        runCatching {
            controller.transportControls.seekTo(clamped)
            syncSnapshot(forcePush = true, forcePositionSync = true)
        }
    }

    fun seekByDelta(deltaMs: Long) {
        val snap = _playerUiState.value
        if (!snap.hasMedia) return
        val currentRaw = if (TestMediaSimulator.isSimulatorActive.value) {
            TestMediaSimulator.getEstimatedPositionMs()
        } else {
            val ctrl = activeController.get()
            val st = ctrl?.playbackState
            val trackIdentity = "${snap.player}|${snap.artist}|${snap.title}"
            if (st != null) {
                val (calcPos, _) = calculatePosition(st, snap.durationMs)
                if (trackIdentity == seekGraceTrackIdentity) {
                    resolveGraceAdjustedPositionMs(
                        calculatedPosMs = calcPos,
                        nowElapsedMs = SystemClock.elapsedRealtime(),
                        graceUntilElapsedMs = seekGraceUntilElapsedMs,
                        graceTargetPosMs = seekGraceTargetPosMs,
                        durationMs = snap.durationMs,
                        isPlaying = snap.isPlaying,
                        playbackSpeed = snap.playbackSpeed
                    )
                } else calcPos
            } else snap.positionMs
        }
        val target = if (snap.durationMs > 0L) {
            (currentRaw + deltaMs).coerceIn(0L, snap.durationMs)
        } else {
            (currentRaw + deltaMs).coerceAtLeast(0L)
        }
        seekToPosition(target)
    }

    // ---- Lyrics Resolution for Built-in Player ----

    private fun buildCandidateSelectionKey(candidate: LyricsCandidate): String {
        return "${candidate.source}|${candidate.artist.trim().lowercase(Locale.ROOT)}|${candidate.title.trim().lowercase(Locale.ROOT)}|${candidate.syncMode.name}|${candidate.durationSec}"
    }

    fun loadLyricsForCurrentTrack(
        forceRefresh: Boolean = false,
        preferredProvider: String? = null,
        isAutomatic: Boolean = false
    ) {
        val track = _playerUiState.value.takeIf { it.hasMedia }
            ?: _liveState.value.takeIf { it.hasMedia }
            ?: return
        val trackId = TrackId.from(track.artist, track.title)
        val displayLabel = listOf(track.artist, track.title).filter { it.isNotBlank() }.joinToString(" — ")
        if (preferredProvider != null) {
            if (_isPerTrackEditScope.value && trackId != null) {
                TrackOverrideStore.update(trackId, displayLabel) {
                    it.copy(preferredLyricsProvider = preferredProvider, selectedCandidateKey = null)
                }
            } else {
                globalPreferredLyricsProvider = preferredProvider
                if (trackId != null && TrackOverrideStore.get(trackId)?.let {
                        it.preferredLyricsProvider != null || it.selectedCandidateKey != null
                    } == true
                ) {
                    TrackOverrideStore.update(trackId, displayLabel) {
                        it.copy(preferredLyricsProvider = null, selectedCandidateKey = null)
                    }
                }
            }
            recomputeEffectiveTrackSettings()
        } else if (forceRefresh && trackId != null && TrackOverrideStore.get(trackId)?.selectedCandidateKey != null) {
            TrackOverrideStore.update(trackId, displayLabel) {
                it.copy(selectedCandidateKey = null)
            }
            recomputeEffectiveTrackSettings()
        }
        val activeOverride = TrackOverrideStore.get(trackId)
        val effectiveProvider = preferredProvider ?: activeOverride?.preferredLyricsProvider ?: globalPreferredLyricsProvider
        val savedCandidateKey = if (preferredProvider == null && !forceRefresh) activeOverride?.selectedCandidateKey else null

        val trackKey = "${track.artist}|${track.title}"
        if (lastLyricsTrackKey.isNotEmpty() && lastLyricsTrackKey != trackKey) {
            // Clear volatile in-memory override only; saved TrackOverride stays intact in TrackOverrideStore
            LyricsCatalogResolver.clearAllManualOverrides()
        }
        if (!forceRefresh && preferredProvider == null && lastLyricsTrackKey == trackKey) {
            val current = _lyricsUiState.value
            if (current is PlayerLyricsUiState.Loaded && current.trackKey == trackKey ||
                current is PlayerLyricsUiState.Loading && current.trackKey == trackKey
            ) {
                return
            }
        }
        lastLyricsTrackKey = trackKey
        lyricsJob?.cancel()
        lyricsJob = ioScope.launch {
            _lyricsUiState.value = PlayerLyricsUiState.Loading(trackKey)
            if (isAutomatic && !forceRefresh && preferredProvider == null) {
                delay(AUTO_SEARCH_DEBOUNCE_MS)
            }
            val latestTrack = _playerUiState.value.takeIf { it.hasMedia && "${it.artist}|${it.title}" == trackKey }
                ?: track
            try {
                val res = LyricsCatalogResolver.resolveLyrics(
                    rawArtist = latestTrack.artist,
                    rawTitle = latestTrack.title,
                    trackDurationMs = latestTrack.durationMs,
                    forceRefresh = forceRefresh,
                    preferredProvider = effectiveProvider.takeIf { it != "auto" },
                    rawAlbum = latestTrack.album
                )
                val restoredRes = if (res.found && !savedCandidateKey.isNullOrBlank()) {
                    val matched = res.candidates.firstOrNull { cand ->
                        cand.id == savedCandidateKey || buildCandidateSelectionKey(cand) == savedCandidateKey
                    }
                    if (matched != null && matched.id != res.selectedCandidateId) {
                        LyricsCatalogResolver.setManualOverride(latestTrack.artist, latestTrack.title, matched)
                        matched.toLyricsResult(res.candidates, res.providerStatuses)
                    } else {
                        res
                    }
                } else {
                    res
                }
                _lyricsUiState.value = PlayerLyricsUiState.Loaded(trackKey, restoredRes)
            } catch (t: Throwable) {
                _lyricsUiState.value = PlayerLyricsUiState.Error(
                    trackKey,
                    t.message ?: "Не удалось загрузить текст"
                )
            }
        }
    }

    fun selectLyricsCandidate(candidate: LyricsCandidate) {
        val track = _playerUiState.value.takeIf { it.hasMedia }
            ?: _liveState.value.takeIf { it.hasMedia }
            ?: return
        val trackKey = "${track.artist}|${track.title}"
        LyricsCatalogResolver.setManualOverride(track.artist, track.title, candidate)
        TrackId.from(track.artist, track.title)?.let { trackId ->
            val displayLabel = listOf(track.artist, track.title).filter { it.isNotBlank() }.joinToString(" — ")
            TrackOverrideStore.update(trackId, displayLabel) {
                it.copy(selectedCandidateKey = buildCandidateSelectionKey(candidate))
            }
            recomputeEffectiveTrackSettings()
        }
        val existingLoaded = _lyricsUiState.value as? PlayerLyricsUiState.Loaded
        val siblingCandidates = existingLoaded?.result?.candidates?.takeIf { it.isNotEmpty() } ?: listOf(candidate)
        val statuses = existingLoaded?.result?.providerStatuses ?: emptyMap()
        _lyricsUiState.value = PlayerLyricsUiState.Loaded(
            trackKey = trackKey,
            result = candidate.toLyricsResult(siblingCandidates, statuses)
        )
    }

    fun setServiceConnected(connected: Boolean) {
        _isServiceConnected.value = connected
        if (!connected && simulatedState.get() == null && !TestMediaSimulator.isSimulatorActive.value) {
            clearArtwork()
            clearPositionAnchor()
            clearActiveTrackContext()
            val wasMediaActive = _liveState.value.hasMedia || _liveState.value.isPlaying
            updateLiveState(
                data = NowPlayingData.IDLE,
                forcePush = wasMediaActive,
                emitStateFlow = wasMediaActive
            )
            if (_playerUiState.value.hasMedia) {
                _playerUiState.value = NowPlayingData.IDLE
            }
        }
    }

    fun setActiveController(
        controller: MediaController?,
        forcePush: Boolean = true,
        notificationArtBitmap: Bitmap? = null,
        notificationArtUri: String? = null,
        notificationTitle: String = "",
        notificationDebugNote: String = ""
    ) {
        val pkg = controller?.packageName
        if (!pkg.isNullOrBlank() && (notificationArtBitmap != null || !notificationArtUri.isNullOrBlank() || notificationDebugNote.isNotBlank())) {
            val rev = notificationArtRevision.incrementAndGet()
            notificationArtMap[pkg] = NotificationArtEntry(
                bitmap = notificationArtBitmap?.takeIf { !it.isRecycled },
                uriFallback = notificationArtUri,
                notifTitle = notificationTitle,
                debugNote = notificationDebugNote,
                revision = rev,
                timestampMs = SystemClock.elapsedRealtime()
            )
        }
        activeController.set(controller)
        refreshSnapshot(forcePush = forcePush)
    }

    fun updateNotificationArtwork(
        packageName: String,
        notifTitle: String,
        bitmap: Bitmap?,
        uriFallback: String?,
        debugNote: String
    ) {
        if (packageName.isBlank()) return
        val validBmp = bitmap?.takeIf { !it.isRecycled }
        if (validBmp == null && uriFallback.isNullOrBlank()) return
        val rev = notificationArtRevision.incrementAndGet()
        notificationArtMap[packageName] = NotificationArtEntry(
            bitmap = validBmp,
            uriFallback = uriFallback,
            notifTitle = notifTitle,
            debugNote = debugNote,
            revision = rev,
            timestampMs = SystemClock.elapsedRealtime()
        )
        val currentPkg = activeController.get()?.packageName
        if (currentPkg == packageName) {
            refreshSnapshot(forcePush = true)
        }
    }

    fun setSimulatedPlayback(data: NowPlayingData?, forcePush: Boolean = true) {
        simulatedState.set(data)
        syncSnapshot(forcePush = forcePush, forcePositionSync = forcePush)
    }

    fun recordHttpRequest() {
        val count = requestCounter.incrementAndGet()
        val now = System.currentTimeMillis()
        _requestCount.value = count
        _lastRequestTimestamp.value = now
    }

    fun getCurrentArtworkBytes(): ByteArray? = currentArtworkBytes

    fun calculatePosition(state: PlaybackState, duration: Long): Pair<Long, Boolean> {
        if (state.position == PlaybackState.PLAYBACK_POSITION_UNKNOWN) {
            return Pair(0L, false)
        }

        var currentPos = state.position
        if (state.state == PlaybackState.STATE_PLAYING) {
            val timeDelta = (SystemClock.elapsedRealtime() - state.lastPositionUpdateTime).coerceAtLeast(0L)
            val speed = if (state.playbackSpeed > 0f) state.playbackSpeed else 1.0f
            currentPos += (timeDelta * speed).toLong()
        }

        val clamped = if (duration > 0) {
            currentPos.coerceIn(0L, duration)
        } else {
            currentPos.coerceAtLeast(0L)
        }

        return Pair(clamped, true)
    }

    fun getCurrentPositionMs(state: PlaybackState, duration: Long = 0L): Long {
        return calculatePosition(state, duration).first
    }

    /**
     * Lock-free live snapshot computed directly from the active PositionAnchor.
     * Safe for high-frequency HTTP /now-playing and SSE /events calls without triggering
     * Compose UI StateFlow emissions or root recompositions.
     */
    fun getCurrentSnapshot(): NowPlayingData {
        val anchor = currentPositionAnchor.get()
        val base = _liveState.value
        if (!base.hasMedia || !base.isPlaying || !anchor.hasMedia || !anchor.isPlaying) {
            return NowPlayingData.IDLE
        }
        val nowElapsed = SystemClock.elapsedRealtime()
        val posMs = computeAnchoredPositionMs(anchor, nowElapsed)
        val live = base.copy(
            positionMs = posMs,
            positionSec = posMs / 1000.0,
            timestamp = System.currentTimeMillis()
        )
        BackupFileWriter.scheduleWrite(live)
        return live
    }

    /**
     * Computes live UI display position (including while paused) directly from the current PositionAnchor.
     */
    fun getLiveDisplayPositionMs(durationMsOverride: Long = -1L): Long {
        val anchor = currentPositionAnchor.get()
        if (!anchor.hasMedia) return 0L
        val effectiveAnchor = if (durationMsOverride > 0L && anchor.durationMs <= 0L) {
            anchor.copy(durationMs = durationMsOverride)
        } else {
            anchor
        }
        val pos = computeAnchoredPositionMs(effectiveAnchor, SystemClock.elapsedRealtime())
        return if (durationMsOverride > 0L) pos.coerceIn(0L, durationMsOverride) else pos
    }

    /**
     * Reconciles PositionAnchor with system MediaController PlaybackState whenever state/speed changes
     * or real position drifts by >= 120ms without forcing root StateFlow recompositions for 120..750ms jitter.
     */
    fun reconcileAnchorFromControllerIfNeeded(): Boolean {
        val anchor = currentPositionAnchor.get()
        if (TestMediaSimulator.isSimulatorActive.value || !anchor.hasMedia) return false
        val controller = activeController.get() ?: return false
        val state = controller.playbackState ?: return false
        val nowElapsed = SystemClock.elapsedRealtime()
        val playing = state.state == PlaybackState.STATE_PLAYING
        val speed = if (state.playbackSpeed > 0f) state.playbackSpeed else 1.0f
        val (calcPos, calcKnown) = calculatePosition(state, anchor.durationMs)
        val expectedRaw = if (anchor.isPlaying) {
            val dt = (nowElapsed - anchor.capturedElapsedMs).coerceAtLeast(0L)
            anchor.baseRawPosMs + (dt * anchor.playbackSpeed.coerceAtLeast(0.25f)).toLong()
        } else {
            anchor.baseRawPosMs
        }
        val clampedExpectedRaw = if (anchor.durationMs > 0L) {
            expectedRaw.coerceIn(0L, anchor.durationMs)
        } else {
            expectedRaw.coerceAtLeast(0L)
        }
        val inSeekGrace = anchor.trackIdentity == seekGraceTrackIdentity && nowElapsed < seekGraceUntilElapsedMs
        val drifted = calcKnown && !inSeekGrace && abs(calcPos - clampedExpectedRaw) >= ANCHOR_CORRECTION_THRESHOLD_MS
        if (playing != anchor.isPlaying ||
            abs(speed - anchor.playbackSpeed) > 0.01f ||
            drifted
        ) {
            syncSnapshot(forcePush = true, forcePositionSync = false)
            return true
        }
        return false
    }

    /**
     * Scoped position-sync helper for MonitorTab while STARTED.
     */
    fun pollLivePositionForUi(): Long {
        reconcileAnchorFromControllerIfNeeded()
        return getLiveDisplayPositionMs()
    }

    fun refreshSnapshot(forcePush: Boolean = false) {
        syncSnapshot(forcePush = forcePush, forcePositionSync = false)
    }

    private fun syncSnapshot(forcePush: Boolean = false, forcePositionSync: Boolean = false): NowPlayingData {
        // Priority 1: Built-in simulator if active
        if (TestMediaSimulator.isSimulatorActive.value) {
            val track = TestMediaSimulator.currentTrack
            val trackIdentity = "${track.playerPackage}|${track.artist}|${track.title}"
            val trackId = TrackId.from(track.artist, track.title)
            val displayLabel = listOf(track.artist, track.title).filter { it.isNotBlank() }.joinToString(" — ")
            onActiveTrackObserved(
                trackKeyForOffset = trackId?.key ?: trackIdentity,
                trackId = trackId,
                displayLabel = displayLabel
            )
            val isPlaying = TestMediaSimulator.isPlaying.value
            val simArt = resolveSimulatorArtwork()
            val rawPos = TestMediaSimulator.getEstimatedPositionMs()
            val duration = track.durationMs
            val nowElapsed = SystemClock.elapsedRealtime()
            val offsetMs = _syncOffsetMs.value
            val newAnchor = PositionAnchor(
                hasMedia = true,
                trackIdentity = trackIdentity,
                baseRawPosMs = rawPos.coerceIn(0L, duration),
                capturedElapsedMs = nowElapsed,
                durationMs = duration,
                playbackSpeed = 1.0f,
                isPlaying = isPlaying,
                positionKnown = true,
                syncOffsetMs = offsetMs
            )
            val (prevAnchor, effectiveAnchor) = updatePositionAnchorIfNeeded(newAnchor, nowElapsed, forcePositionSync)
            val clampedPos = computeAnchoredPositionMs(effectiveAnchor, nowElapsed)
            val sec = clampedPos / 1000.0
            val candidateUiTrack = NowPlayingData(
                hasMedia = true,
                player = track.playerPackage,
                artist = track.artist,
                title = track.title,
                album = track.album,
                positionMs = clampedPos,
                durationMs = duration,
                positionSec = sec,
                playbackSpeed = 1.0f,
                isPlaying = isPlaying,
                positionKnown = true,
                accentColorHex = simArt.accentColorHex,
                accentColorsHex = simArt.accentColorsHex,
                extendedColorsHex = simArt.extendedColorsHex,
                gridColorsHex = simArt.gridColorsHex,
                hasArtwork = true,
                timestamp = System.currentTimeMillis()
            )
            val uiChanged = hasMeaningfulTrackOrPlaybackChange(
                prev = _playerUiState.value,
                next = candidateUiTrack,
                prevAnchor = prevAnchor,
                nextAnchor = effectiveAnchor,
                nowElapsedMs = nowElapsed,
                forcePositionSync = forcePositionSync
            )
            if (uiChanged) {
                _playerUiState.value = candidateUiTrack
            }

            val candidateExternal = if (isPlaying) candidateUiTrack else NowPlayingData.IDLE
            if (!isPlaying && _artworkBitmap.value == null) {
                _artworkBitmap.value = simArt.thumbnail
            }
            val liveChanged = hasMeaningfulTrackOrPlaybackChange(
                prev = _liveState.value,
                next = candidateExternal,
                prevAnchor = prevAnchor,
                nextAnchor = effectiveAnchor,
                nowElapsedMs = nowElapsed,
                forcePositionSync = forcePositionSync
            )
            updateLiveState(
                data = candidateExternal,
                forcePush = forcePush && (liveChanged || uiChanged),
                emitStateFlow = liveChanged
            )
            BackupFileWriter.scheduleWrite(candidateExternal)
            return candidateExternal
        }

        // Priority 2: System Media Session
        val controller = activeController.get() ?: run {
            clearArtwork()
            clearPositionAnchor()
            clearActiveTrackContext()
            if (_playerUiState.value.hasMedia) {
                _playerUiState.value = NowPlayingData.IDLE
            }
            val wasLiveActive = _liveState.value.hasMedia || _liveState.value.isPlaying
            updateLiveState(
                data = NowPlayingData.IDLE,
                forcePush = forcePush && wasLiveActive,
                emitStateFlow = wasLiveActive
            )
            BackupFileWriter.scheduleWrite(NowPlayingData.IDLE)
            return NowPlayingData.IDLE
        }

        return try {
            val state = controller.playbackState
            val isPlaying = state?.state == PlaybackState.STATE_PLAYING
            val isPausedRetained = state?.state == PlaybackState.STATE_PAUSED ||
                state?.state == PlaybackState.STATE_BUFFERING

            if (state == null || (!isPlaying && !isPausedRetained)) {
                clearArtwork()
                clearPositionAnchor()
                clearActiveTrackContext()
                if (_playerUiState.value.hasMedia) {
                    _playerUiState.value = NowPlayingData.IDLE
                }
                val wasLiveActive = _liveState.value.hasMedia || _liveState.value.isPlaying
                updateLiveState(
                    data = NowPlayingData.IDLE,
                    forcePush = forcePush && wasLiveActive,
                    emitStateFlow = wasLiveActive
                )
                BackupFileWriter.scheduleWrite(NowPlayingData.IDLE)
                return NowPlayingData.IDLE
            }

            val metadata = controller.metadata
            val duration = (metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L).coerceAtLeast(0L)

            val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                ?: ""
            val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: ""
            val album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
            val packageName = controller.packageName ?: "unknown"
            val speed = if (state.playbackSpeed > 0f) state.playbackSpeed else 1.0f

            val (calcPosMs, calcKnown) = calculatePosition(state, duration)
            val trackIdentity = "$packageName|$artist|$title"
            val trackId = TrackId.from(artist, title)
            val displayLabel = listOf(artist, title).filter { it.isNotBlank() }.joinToString(" — ")
            onActiveTrackObserved(
                trackKeyForOffset = trackId?.key ?: trackIdentity,
                trackId = trackId,
                displayLabel = displayLabel
            )
            val nowElapsed = SystemClock.elapsedRealtime()
            val inSeekGrace = trackIdentity == seekGraceTrackIdentity && nowElapsed < seekGraceUntilElapsedMs
            val rawPosMs = if (inSeekGrace) {
                resolveGraceAdjustedPositionMs(
                    calculatedPosMs = calcPosMs,
                    nowElapsedMs = nowElapsed,
                    graceUntilElapsedMs = seekGraceUntilElapsedMs,
                    graceTargetPosMs = seekGraceTargetPosMs,
                    durationMs = duration,
                    isPlaying = isPlaying,
                    playbackSpeed = speed
                )
            } else {
                calcPosMs
            }
            val positionKnown = calcKnown || inSeekGrace
            val offsetMs = _syncOffsetMs.value
            val newAnchor = PositionAnchor(
                hasMedia = true,
                trackIdentity = trackIdentity,
                baseRawPosMs = rawPosMs,
                capturedElapsedMs = nowElapsed,
                durationMs = duration,
                playbackSpeed = speed,
                isPlaying = isPlaying,
                positionKnown = positionKnown,
                syncOffsetMs = offsetMs
            )
            val (prevAnchor, effectiveAnchor) = updatePositionAnchorIfNeeded(newAnchor, nowElapsed, forcePositionSync)
            val posMs = computeAnchoredPositionMs(effectiveAnchor, nowElapsed)
            val posSec = posMs / 1000.0

            val extractedArt = resolveArtwork(packageName, artist, title, album, metadata)
            val fallbackPalette = if (extractedArt == null) {
                ArtworkExtractor.generateTrackPalette(artist, title)
            } else {
                extractedArt.accentColorsHex
            }

            val fullTrack = NowPlayingData(
                hasMedia = true,
                player = packageName,
                artist = artist,
                title = title,
                album = album,
                positionMs = posMs,
                durationMs = duration,
                positionSec = posSec,
                playbackSpeed = speed,
                isPlaying = isPlaying,
                positionKnown = positionKnown,
                accentColorHex = extractedArt?.accentColorHex ?: fallbackPalette.first(),
                accentColorsHex = fallbackPalette,
                extendedColorsHex = extractedArt?.extendedColorsHex ?: fallbackPalette,
                gridColorsHex = extractedArt?.gridColorsHex ?: emptyList(),
                hasArtwork = extractedArt != null,
                timestamp = System.currentTimeMillis()
            )
            val uiChanged = hasMeaningfulTrackOrPlaybackChange(
                prev = _playerUiState.value,
                next = fullTrack,
                prevAnchor = prevAnchor,
                nextAnchor = effectiveAnchor,
                nowElapsedMs = nowElapsed,
                forcePositionSync = forcePositionSync
            )
            if (uiChanged) {
                _playerUiState.value = fullTrack
            }

            val externalSnapshot = if (isPlaying) fullTrack else NowPlayingData.IDLE
            val liveChanged = hasMeaningfulTrackOrPlaybackChange(
                prev = _liveState.value,
                next = externalSnapshot,
                prevAnchor = prevAnchor,
                nextAnchor = effectiveAnchor,
                nowElapsedMs = nowElapsed,
                forcePositionSync = forcePositionSync
            )
            updateLiveState(
                data = externalSnapshot,
                forcePush = forcePush && (liveChanged || uiChanged),
                emitStateFlow = liveChanged
            )
            BackupFileWriter.scheduleWrite(externalSnapshot)
            externalSnapshot
        } catch (_: Exception) {
            clearArtwork()
            clearPositionAnchor()
            if (_playerUiState.value.hasMedia) {
                _playerUiState.value = NowPlayingData.IDLE
            }
            val wasLiveActive = _liveState.value.hasMedia || _liveState.value.isPlaying
            updateLiveState(
                data = NowPlayingData.IDLE,
                forcePush = forcePush && wasLiveActive,
                emitStateFlow = wasLiveActive
            )
            NowPlayingData.IDLE
        }
    }

    private fun resolveSimulatorArtwork(): ExtractedArtwork {
        val track = TestMediaSimulator.currentTrack
        val key = "simulator|${track.artist}|${track.title}"
        synchronized(artworkLock) {
            val existing = cachedExtractedArtwork
            if (cachedTrackKey == key && existing != null) {
                _artworkBitmap.value = existing.thumbnail
                _artworkDebugStatus.value = formatArtworkDebugStatus(existing.widthPx, existing.heightPx, "Симулятор")
                return existing
            }
            val created = ArtworkExtractor.createSimulatorArtwork(
                c1 = track.color1,
                c2 = track.color2,
                c3 = track.color3
            )
            cachedTrackKey = key
            cachedArtworkSourceKey = key
            cachedExtractedArtwork = created
            currentArtworkBytes = created.jpegBytes
            _artworkBitmap.value = created.thumbnail
            _artworkDebugStatus.value = formatArtworkDebugStatus(created.widthPx, created.heightPx, "Симулятор")
            return created
        }
    }

    private fun resolveArtwork(
        packageName: String,
        artist: String,
        title: String,
        album: String,
        metadata: MediaMetadata?
    ): ExtractedArtwork? {
        val trackKey = "$packageName|$artist|$title|$album"
        val inlineBitmap = ArtworkExtractor.extractInlineBitmap(metadata)
        val metaArtUri = ArtworkExtractor.extractArtworkUri(metadata)
        val notifEntry = notificationArtMap[packageName]
        val validNotifBmp = notifEntry?.bitmap?.takeIf { !it.isRecycled }
        // Accept notification bitmap if it matches session/title OR is recent from the active player
        val notifEntryUsable = notifEntry != null && (
            notifEntry.notifTitle.isBlank() ||
                title.isBlank() ||
                notifEntry.notifTitle.equals(title, ignoreCase = true) ||
                title.contains(notifEntry.notifTitle, ignoreCase = true) ||
                notifEntry.notifTitle.contains(title, ignoreCase = true) ||
                (SystemClock.elapsedRealtime() - notifEntry.timestampMs) < 15_000L
            )
        val effectiveUri = metaArtUri ?: notifEntry?.uriFallback

        val sourceKey = when {
            inlineBitmap != null -> "$trackKey|inline|${inlineBitmap.generationId}"
            notifEntryUsable && validNotifBmp != null -> "$trackKey|notif|${notifEntry!!.revision}"
            !effectiveUri.isNullOrBlank() -> "$trackKey|uri|$effectiveUri"
            else -> "$trackKey|catalog"
        }

        synchronized(artworkLock) {
            if (cachedTrackKey != trackKey) {
                artworkCatalogJob?.cancel()
                hdUpgradeJob?.cancel()
                cachedTrackKey = trackKey
                cachedArtworkSourceKey = ""
                cachedExtractedArtwork = trackArtworkCache[trackKey]
                hdUpgradeAttemptedKey = ""
                inFlightHdUpgradeKey = ""
                hdUpgradedTrackKey = if (cachedExtractedArtwork?.isHd == true) trackKey else ""
                if (cachedExtractedArtwork != null) {
                    val art = cachedExtractedArtwork!!
                    currentArtworkBytes = art.jpegBytes
                    _artworkBitmap.value = art.thumbnail
                    _artworkDebugStatus.value = formatArtworkDebugStatus(art.widthPx, art.heightPx, "Кэш")
                    if (art.needsHdUpgrade && (artist.isNotBlank() || title.isNotBlank())) {
                        triggerHdUpgradeIfNeededLocked(packageName, trackKey, sourceKey, artist, title, album)
                    }
                } else {
                    currentArtworkBytes = null
                    _artworkBitmap.value = null
                }
                lastAttemptedUriKey = ""
                inFlightArtKey = ""
                catalogFallbackAttemptedKey = ""
            } else if (cachedExtractedArtwork != null &&
                (hdUpgradedTrackKey == trackKey || cachedArtworkSourceKey == sourceKey || (inlineBitmap == null && !notifEntryUsable))
            ) {
                val art = cachedExtractedArtwork!!
                if (_artworkBitmap.value == null) _artworkBitmap.value = art.thumbnail
                if (_artworkDebugStatus.value == "Ожидание трека") {
                    _artworkDebugStatus.value = formatArtworkDebugStatus(art.widthPx, art.heightPx, "Кэш")
                }
                if (art.needsHdUpgrade && hdUpgradeAttemptedKey != trackKey && (artist.isNotBlank() || title.isNotBlank())) {
                    triggerHdUpgradeIfNeededLocked(packageName, trackKey, sourceKey, artist, title, album)
                }
                return cachedExtractedArtwork
            }

            // 1. Inline MediaMetadata Bitmap (highest priority)
            if (inlineBitmap != null) {
                val extracted = ArtworkExtractor.fromBitmap(inlineBitmap)
                if (extracted != null) {
                    applyResolvedArtworkLocked(trackKey, sourceKey, extracted, "MediaMetadata Bitmap")
                    if (extracted.needsHdUpgrade && (artist.isNotBlank() || title.isNotBlank())) {
                        triggerHdUpgradeIfNeededLocked(packageName, trackKey, sourceKey, artist, title, album)
                    }
                    return extracted
                }
            }

            // 2. Notification MediaStyle Icon / Bitmap (no brittle rejection on formatted titles)
            if (notifEntryUsable && validNotifBmp != null) {
                val extracted = ArtworkExtractor.fromBitmap(validNotifBmp)
                if (extracted != null) {
                    applyResolvedArtworkLocked(trackKey, sourceKey, extracted, notifEntry!!.debugNote)
                    if (extracted.needsHdUpgrade && (artist.isNotBlank() || title.isNotBlank())) {
                        triggerHdUpgradeIfNeededLocked(packageName, trackKey, sourceKey, artist, title, album)
                    }
                    return extracted
                }
            }

            // Return LRU cached cover immediately if already fetched
            if (cachedExtractedArtwork != null) {
                val art = cachedExtractedArtwork!!
                _artworkDebugStatus.value = formatArtworkDebugStatus(art.widthPx, art.heightPx, "Кэш")
                return cachedExtractedArtwork
            }

            // 3. Async URI (content://, file://, https://) + Public Waterfall
            val ctx = appContext
            if (!effectiveUri.isNullOrBlank() && ctx != null) {
                val uriRequestKey = "$trackKey|$effectiveUri"
                if (lastAttemptedUriKey != uriRequestKey && inFlightArtKey != uriRequestKey) {
                    inFlightArtKey = uriRequestKey
                    lastAttemptedUriKey = uriRequestKey
                    _artworkDebugStatus.value = "Загрузка URI + каскад (${effectiveUri.substringBefore(':')}...)"
                    fetchArtworkWithWaterfallAsync(
                        context = ctx,
                        packageName = packageName,
                        trackKey = trackKey,
                        sourceKey = sourceKey,
                        artUri = effectiveUri,
                        artist = artist,
                        title = title,
                        album = album,
                        requestKey = uriRequestKey,
                        metaSummary = ArtworkExtractor.summarizeMetadataKeys(metadata),
                        notifDebug = notifEntry?.debugNote ?: "notif=none"
                    )
                }
                return null
            }

            // 4. Local sources absent/blocked -> run Waterfall once per track
            if (catalogFallbackAttemptedKey != trackKey && inFlightArtKey != trackKey && (artist.isNotBlank() || title.isNotBlank())) {
                catalogFallbackAttemptedKey = trackKey
                inFlightArtKey = trackKey
                val metaSummary = ArtworkExtractor.summarizeMetadataKeys(metadata)
                val notifSummary = notifEntry?.debugNote ?: "notif=none"
                _artworkDebugStatus.value = "Поиск по каталогам..."
                fetchCatalogWaterfallAsync(
                    context = ctx,
                    packageName = packageName,
                    trackKey = trackKey,
                    sourceKey = sourceKey,
                    artist = artist,
                    title = title,
                    album = album,
                    metaSummary = metaSummary,
                    notifSummary = notifSummary
                )
            } else if (inFlightArtKey.isBlank()) {
                _artworkDebugStatus.value = "Генеративная палитра (${ArtworkExtractor.summarizeMetadataKeys(metadata)})"
            }
            return null
        }
    }

    private fun triggerHdUpgradeIfNeededLocked(
        packageName: String,
        trackKey: String,
        sourceKey: String,
        artist: String,
        title: String,
        album: String
    ) {
        if (hdUpgradeAttemptedKey == trackKey || inFlightHdUpgradeKey == trackKey || hdUpgradedTrackKey == trackKey) {
            return
        }
        hdUpgradeAttemptedKey = trackKey
        inFlightHdUpgradeKey = trackKey
        val preferSc = packageName.lowercase(Locale.US).contains("soundcloud")
        hdUpgradeJob?.cancel()
        hdUpgradeJob = ioScope.launch {
            delay(AUTO_SEARCH_DEBOUNCE_MS)
            if (cachedTrackKey != trackKey) return@launch
            val hdRes = ArtworkCatalogResolver.resolveHdUpgrade(
                rawArtist = artist,
                rawTitle = title,
                rawAlbum = album,
                preferSoundCloudFirst = preferSc
            )
            var shouldRefresh = false
            synchronized(artworkLock) {
                if (inFlightHdUpgradeKey == trackKey) {
                    inFlightHdUpgradeKey = ""
                }
                val hdArt = hdRes?.artwork
                if (cachedTrackKey == trackKey && hdArt != null) {
                    hdUpgradedTrackKey = trackKey
                    // Preserve original player sourceKey so 250ms ticks do not overwrite HD back to tiny inline bitmap
                    applyResolvedArtworkLocked(trackKey, sourceKey, hdArt, "HD-апгрейд • ${hdRes.debugNote}")
                    shouldRefresh = true
                }
            }
            if (shouldRefresh) {
                refreshSnapshot(forcePush = true)
            }
        }
    }

    private fun applyResolvedArtworkLocked(
        trackKey: String,
        sourceKey: String,
        extracted: ExtractedArtwork,
        debugNote: String
    ) {
        cachedTrackKey = trackKey
        cachedArtworkSourceKey = sourceKey
        cachedExtractedArtwork = extracted
        trackArtworkCache[trackKey] = extracted
        currentArtworkBytes = extracted.jpegBytes
        _artworkBitmap.value = extracted.thumbnail
        _artworkDebugStatus.value = formatArtworkDebugStatus(extracted.widthPx, extracted.heightPx, debugNote)
    }

    private fun fetchArtworkWithWaterfallAsync(
        context: Context,
        packageName: String,
        trackKey: String,
        sourceKey: String,
        artUri: String,
        artist: String,
        title: String,
        album: String,
        requestKey: String,
        metaSummary: String,
        notifDebug: String
    ) {
        artworkCatalogJob?.cancel()
        artworkCatalogJob = ioScope.launch {
            val uriRes = ArtworkExtractor.loadFromUriDetailed(context, artUri)
            var finalArtwork = uriRes.artwork
            var finalNote = uriRes.debugNote

            if (finalArtwork == null && (artist.isNotBlank() || title.isNotBlank())) {
                delay(AUTO_SEARCH_DEBOUNCE_MS)
                if (cachedTrackKey != trackKey) return@launch
                val preferSc = packageName.lowercase(Locale.US).contains("soundcloud")
                val catalogRes = ArtworkCatalogResolver.resolveCoverWaterfall(
                    context = context,
                    rawArtist = artist,
                    rawTitle = title,
                    rawAlbum = album,
                    preferSoundCloudFirst = preferSc
                )
                if (catalogRes.artwork != null) {
                    finalArtwork = catalogRes.artwork
                    finalNote = "${catalogRes.debugNote} (после ${uriRes.debugNote})"
                } else {
                    finalNote = "Генеративная палитра (${uriRes.debugNote}; ${catalogRes.debugNote}; $metaSummary; $notifDebug)"
                }
            }

            var shouldRefresh = false
            synchronized(artworkLock) {
                if (inFlightArtKey == requestKey) {
                    inFlightArtKey = ""
                }
                if (cachedTrackKey == trackKey) {
                    if (finalArtwork != null) {
                        applyResolvedArtworkLocked(trackKey, sourceKey, finalArtwork, finalNote)
                        if (finalArtwork.needsHdUpgrade && (artist.isNotBlank() || title.isNotBlank())) {
                            triggerHdUpgradeIfNeededLocked(packageName, trackKey, sourceKey, artist, title, album)
                        }
                        shouldRefresh = true
                    } else {
                        _artworkDebugStatus.value = finalNote
                    }
                }
            }
            if (shouldRefresh) {
                refreshSnapshot(forcePush = true)
            }
        }
    }

    private fun fetchCatalogWaterfallAsync(
        context: Context?,
        packageName: String,
        trackKey: String,
        sourceKey: String,
        artist: String,
        title: String,
        album: String,
        metaSummary: String,
        notifSummary: String
    ) {
        artworkCatalogJob?.cancel()
        artworkCatalogJob = ioScope.launch {
            delay(AUTO_SEARCH_DEBOUNCE_MS)
            if (cachedTrackKey != trackKey) return@launch
            val preferSc = packageName.lowercase(Locale.US).contains("soundcloud")
            val catalogRes = ArtworkCatalogResolver.resolveCoverWaterfall(
                context = context,
                rawArtist = artist,
                rawTitle = title,
                rawAlbum = album,
                preferSoundCloudFirst = preferSc
            )
            var shouldRefresh = false
            synchronized(artworkLock) {
                if (inFlightArtKey == trackKey) {
                    inFlightArtKey = ""
                }
                if (cachedTrackKey == trackKey) {
                    val art = catalogRes.artwork
                    if (art != null) {
                        applyResolvedArtworkLocked(trackKey, sourceKey, art, "${catalogRes.debugNote} ($metaSummary; $notifSummary)")
                        if (art.needsHdUpgrade && (artist.isNotBlank() || title.isNotBlank())) {
                            triggerHdUpgradeIfNeededLocked(packageName, trackKey, sourceKey, artist, title, album)
                        }
                        shouldRefresh = true
                    } else {
                        _artworkDebugStatus.value = "Генеративная палитра (${catalogRes.debugNote}; $metaSummary; $notifSummary)"
                    }
                }
            }
            if (shouldRefresh) {
                refreshSnapshot(forcePush = true)
            }
        }
    }

    private fun clearArtwork() {
        synchronized(artworkLock) {
            if (cachedTrackKey.isNotEmpty() || currentArtworkBytes != null || _artworkBitmap.value != null) {
                artworkCatalogJob?.cancel()
                hdUpgradeJob?.cancel()
                cachedTrackKey = ""
                cachedArtworkSourceKey = ""
                cachedExtractedArtwork = null
                lastAttemptedUriKey = ""
                inFlightArtKey = ""
                catalogFallbackAttemptedKey = ""
                hdUpgradeAttemptedKey = ""
                inFlightHdUpgradeKey = ""
                hdUpgradedTrackKey = ""
                currentArtworkBytes = null
                _artworkBitmap.value = null
                _artworkDebugStatus.value = "Ожидание трека"
            }
        }
    }

    private fun updateLiveState(
        data: NowPlayingData,
        forcePush: Boolean = false,
        emitStateFlow: Boolean = true
    ) {
        if (emitStateFlow) {
            _liveState.value = data
        }
        val signature = "${data.hasMedia}|${data.isPlaying}|${data.player}|${data.artist}|${data.title}|${data.playbackSpeed}|${data.hasArtwork}|${data.accentColorHex}"
        val prev = lastPushedSignature.getAndSet(signature)
        if (forcePush || prev != signature) {
            _stateEvents.tryEmit(data)
        }
    }
}
