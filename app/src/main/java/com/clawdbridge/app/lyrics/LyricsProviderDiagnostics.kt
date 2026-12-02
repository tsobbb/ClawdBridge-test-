package com.clawdbridge.app.lyrics

import com.clawdbridge.app.network.NetworkCategory
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale

enum class LyricsDiagnosticStatus(val label: String) {
    SYNCED("Синхр. текст"),
    PLAIN("Обычный текст"),
    NOT_FOUND("Не найдено (0 совп.)"),
    RATE_LIMITED("Лимит (HTTP 429)"),
    BLOCKED("Блок (HTTP 403)"),
    UNAVAILABLE_ANTIBOT("Недоступен / Антибот"),
    DEAD_OR_MISSING("Удалён/мёртв (HTTP 410/404)"),
    NETWORK_ERROR("Ошибка сети / Таймаут")
}

data class LyricsProviderSpec(
    val id: String,
    val displayName: String,
    val category: NetworkCategory
)

val ALL_REGISTERED_LYRICS_PROVIDERS: List<LyricsProviderSpec> = listOf(
    LyricsProviderSpec("lrclib", "LRCLIB", NetworkCategory.LRCLIB),
    LyricsProviderSpec("lyricsplus", "LyricsPlus", NetworkCategory.LYRICSPLUS),
    LyricsProviderSpec("betterlyrics", "BetterLyrics", NetworkCategory.BETTERLYRICS),
    LyricsProviderSpec("unison", "Unison", NetworkCategory.UNISON),
    LyricsProviderSpec("megalobiz", "Megalobiz", NetworkCategory.MEGALOBIZ),
    LyricsProviderSpec("kugou", "KuGou", NetworkCategory.KUGOU),
    LyricsProviderSpec("netease", "NetEase", NetworkCategory.NETEASE),
    LyricsProviderSpec("musixmatch", "Musixmatch", NetworkCategory.MUSIXMATCH),
    LyricsProviderSpec("azlyrics", "AZLyrics", NetworkCategory.AZLYRICS),
    LyricsProviderSpec("genius", "Genius", NetworkCategory.GENIUS),
    LyricsProviderSpec("lyrics_ovh", "Lyrics.ovh", NetworkCategory.LYRICS_OVH)
)

data class LyricsProviderDiagnosticEntry(
    val providerId: String,
    val providerName: String,
    val status: LyricsDiagnosticStatus,
    val statusDetail: String,
    val httpCode: Int?,
    val latencyMs: Long,
    val syncedLinesCount: Int = 0,
    val wasInCooldown: Boolean = false,
    val cooldownUntilLabel: String? = null
)

data class LyricsProvidersDiagnosticReport(
    val artist: String,
    val title: String,
    val ignoreCooldown: Boolean,
    val checkedAtMs: Long,
    val totalDurationMs: Long,
    val entries: List<LyricsProviderDiagnosticEntry>
) {
    fun formatSummaryText(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        val syncedCount = entries.count { it.status == LyricsDiagnosticStatus.SYNCED }
        val plainCount = entries.count { it.status == LyricsDiagnosticStatus.PLAIN }
        val blockedOrLimitedCount = entries.count {
            it.status == LyricsDiagnosticStatus.BLOCKED ||
                it.status == LyricsDiagnosticStatus.UNAVAILABLE_ANTIBOT ||
                it.status == LyricsDiagnosticStatus.RATE_LIMITED
        }
        return buildString {
            appendLine("=== Проверка источников лирики ===")
            appendLine("Трек: ${artist.ifBlank { "—" }} — ${title.ifBlank { "—" }}")
            appendLine("Время: ${sdf.format(Date(checkedAtMs))} | Общее время: ${totalDurationMs} мс")
            appendLine("Игнорировать паузы (cooldown): ${if (ignoreCooldown) "ДА" else "НЕТ"}")
            appendLine("Итог: синхр. $syncedCount, обычный $plainCount, блок/лимит $blockedOrLimitedCount из ${entries.size}")
            appendLine()
            entries.forEach { e ->
                val httpPart = e.httpCode?.takeIf { it > 0 }?.let { "HTTP $it" } ?: "HTTP —"
                val cooldownPart = if (e.wasInCooldown) {
                    val until = e.cooldownUntilLabel?.let { " до $it" }.orEmpty()
                    if (ignoreCooldown) " [был в паузе$until]" else " [пауза$until]"
                } else {
                    ""
                }
                appendLine("• ${e.providerName}: ${e.statusDetail} | $httpPart | ${e.latencyMs} мс$cooldownPart")
            }
        }.trimEnd()
    }

    fun formatCompactReportSection(): String {
        val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        return buildString {
            appendLine("Проверка (${sdf.format(Date(checkedAtMs))}, ${totalDurationMs} мс, ignoreCooldown=$ignoreCooldown) для «$artist — $title»:")
            entries.forEach { e ->
                val httpPart = e.httpCode?.takeIf { it > 0 }?.let { "HTTP $it" } ?: "HTTP -"
                val cdPart = if (e.wasInCooldown) " [cooldown]" else ""
                appendLine("• ${e.providerName}: ${e.statusDetail} ($httpPart, ${e.latencyMs} мс)$cdPart")
            }
        }.trimEnd()
    }
}

internal class DiagnosticProbeTrace {
    private val httpCodesList = Collections.synchronizedList(mutableListOf<Int>())
    @Volatile
    var hadBlockSignal: Boolean = false
    @Volatile
    var hadAntibotSignal: Boolean = false
    @Volatile
    var antibotDetail: String? = null
    @Volatile
    var hadTimeout: Boolean = false
    @Volatile
    var networkErrorLabel: String? = null

    fun recordResult(httpCode: Int, errorLabel: String?) {
        if (httpCode > 0) {
            httpCodesList.add(httpCode)
        } else {
            httpCodesList.add(httpCode)
            if (errorLabel?.contains("Timeout", ignoreCase = true) == true) {
                hadTimeout = true
            } else if (!errorLabel.isNullOrBlank()) {
                networkErrorLabel = errorLabel
            }
        }
        if (httpCode == 403 || errorLabel?.contains("CAPTCHA", ignoreCase = true) == true) {
            hadBlockSignal = true
        }
    }

    fun snapshotHttpCodes(): List<Int> = synchronized(httpCodesList) { httpCodesList.toList() }
}

internal data class ClassifiedDiagnosticOutcome(
    val status: LyricsDiagnosticStatus,
    val statusDetail: String,
    val httpCode: Int?,
    val syncedLinesCount: Int = 0
)

internal fun classifyLyricsDiagnosticOutcome(
    candidates: List<LyricsCandidate>,
    httpCodes: List<Int>,
    hadBlockSignal: Boolean = false,
    hadAntibotSignal: Boolean = false,
    antibotDetail: String? = null,
    hadTimeout: Boolean = false,
    networkErrorLabel: String? = null,
    timedOutFuture: Boolean = false
): ClassifiedDiagnosticOutcome {
    val bestSynced = candidates
        .filter { it.synced && it.lines.isNotEmpty() }
        .maxByOrNull { it.lines.size }
    if (bestSynced != null) {
        val count = bestSynced.lines.size
        return ClassifiedDiagnosticOutcome(
            status = LyricsDiagnosticStatus.SYNCED,
            statusDetail = "Синхр. текст ($count стр.)",
            httpCode = 200,
            syncedLinesCount = count
        )
    }

    val bestPlain = candidates.firstOrNull { it.plainLyrics.isNotBlank() }
    if (bestPlain != null) {
        return ClassifiedDiagnosticOutcome(
            status = LyricsDiagnosticStatus.PLAIN,
            statusDetail = "Обычный текст",
            httpCode = 200,
            syncedLinesCount = 0
        )
    }

    if (timedOutFuture) {
        return ClassifiedDiagnosticOutcome(
            status = LyricsDiagnosticStatus.NETWORK_ERROR,
            statusDetail = "Ошибка сети / Таймаут (>5 с)",
            httpCode = null
        )
    }

    if (429 in httpCodes) {
        return ClassifiedDiagnosticOutcome(
            status = LyricsDiagnosticStatus.RATE_LIMITED,
            statusDetail = "Лимит (HTTP 429)",
            httpCode = 429
        )
    }

    if (hadAntibotSignal) {
        val code = httpCodes.lastOrNull { it == 401 || it == 403 }
            ?: httpCodes.lastOrNull { it > 0 }
        val trimmedDetail = antibotDetail?.trim().orEmpty()
        val detail = when {
            trimmedDetail.isNotEmpty() -> "${LyricsDiagnosticStatus.UNAVAILABLE_ANTIBOT.label} ($trimmedDetail)"
            code == 401 || code == 403 -> "${LyricsDiagnosticStatus.UNAVAILABLE_ANTIBOT.label} (HTTP $code)"
            else -> LyricsDiagnosticStatus.UNAVAILABLE_ANTIBOT.label
        }
        return ClassifiedDiagnosticOutcome(
            status = LyricsDiagnosticStatus.UNAVAILABLE_ANTIBOT,
            statusDetail = detail,
            httpCode = code
        )
    }

    if (403 in httpCodes || hadBlockSignal) {
        val code = if (403 in httpCodes) 403 else httpCodes.lastOrNull { it > 0 } ?: 403
        return ClassifiedDiagnosticOutcome(
            status = LyricsDiagnosticStatus.BLOCKED,
            statusDetail = "Блок (HTTP $code)",
            httpCode = code
        )
    }

    val last2xx = httpCodes.lastOrNull { it in 200..299 }
    if (last2xx != null) {
        return ClassifiedDiagnosticOutcome(
            status = LyricsDiagnosticStatus.NOT_FOUND,
            statusDetail = "Не найдено (0 совп.)",
            httpCode = last2xx
        )
    }

    val deadCode = httpCodes.lastOrNull { it == 410 || it == 404 }
    if (deadCode != null) {
        return ClassifiedDiagnosticOutcome(
            status = LyricsDiagnosticStatus.DEAD_OR_MISSING,
            statusDetail = "Удалён/мёртв (HTTP $deadCode)",
            httpCode = deadCode
        )
    }

    val serverErr = httpCodes.lastOrNull { it >= 500 }
    if (serverErr != null) {
        return ClassifiedDiagnosticOutcome(
            status = LyricsDiagnosticStatus.NETWORK_ERROR,
            statusDetail = "Ошибка сети (HTTP $serverErr)",
            httpCode = serverErr
        )
    }

    if (hadTimeout || !networkErrorLabel.isNullOrBlank() || httpCodes.any { it <= 0 }) {
        val detail = when {
            hadTimeout -> "Ошибка сети / Таймаут"
            !networkErrorLabel.isNullOrBlank() -> "Ошибка сети ($networkErrorLabel)"
            else -> "Ошибка сети / Таймаут"
        }
        return ClassifiedDiagnosticOutcome(
            status = LyricsDiagnosticStatus.NETWORK_ERROR,
            statusDetail = detail,
            httpCode = null
        )
    }

    val fallbackCode = httpCodes.lastOrNull { it > 0 }
    return ClassifiedDiagnosticOutcome(
        status = LyricsDiagnosticStatus.NOT_FOUND,
        statusDetail = "Не найдено (0 совп.)",
        httpCode = fallbackCode
    )
}
