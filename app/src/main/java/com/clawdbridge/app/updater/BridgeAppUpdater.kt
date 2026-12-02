package com.clawdbridge.app.updater

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.clawdbridge.app.BuildConfig
import com.clawdbridge.app.MainActivity
import com.clawdbridge.app.R
import com.clawdbridge.app.network.BridgeHttpClient
import com.clawdbridge.app.network.CooldownInfo
import com.clawdbridge.app.network.GitHubRateLimitStatus
import com.clawdbridge.app.network.HostCooldownGuard
import com.clawdbridge.app.network.NetworkCategory
import com.clawdbridge.app.network.NetworkLogStore
import com.clawdbridge.app.util.GitHubStorageSupport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class RemoteApkRelease(
    val sourceLabel: String,
    val versionCode: Int?,
    val versionName: String,
    val apkName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val remoteSha: String = "",
    val isUpdateAvailable: Boolean,
    val isRebuildWithSameVersion: Boolean = false,
    val commitShaShort: String = "",
    val commitDateIso: String = "",
    val commitAuthor: String = "",
    val commitMessage: String = "",
    val changelogItems: List<String> = emptyList(),
    val checkedAtMs: Long = System.currentTimeMillis(),
    val expectedSha256: String = "",
    val releaseNotes: String = ""
)

sealed class BridgeUpdateState {
    data object Idle : BridgeUpdateState()
    data object Checking : BridgeUpdateState()
    data class UpToDate(val checkedAtVersion: String) : BridgeUpdateState()
    data class UpdateAvailable(val release: RemoteApkRelease) : BridgeUpdateState()
    data class Downloading(
        val release: RemoteApkRelease,
        val progress: Float?,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : BridgeUpdateState()
    data class NeedsInstallPermission(
        val apkFile: File,
        val release: RemoteApkRelease
    ) : BridgeUpdateState()
    data class Installing(val statusText: String) : BridgeUpdateState()
    data class WaitingUserConfirmation(
        val release: RemoteApkRelease?,
        val sessionId: Int = -1,
        val statusText: String = "Ожидание подтверждения системы..."
    ) : BridgeUpdateState()
    data object Installed : BridgeUpdateState()
    data class Error(val message: String) : BridgeUpdateState()
}

/**
 * In-App APK Updater for https://github.com/tsobbb/ClawdBridge-test-.
 * 1) Checks GitHub Releases (/releases/latest and /releases?per_page=5 for prereleases) for .apk and .sha256 assets.
 * 2) Compares SemVer tags (e.g. v2.3.0-test.2 > v2.3.0-test.1) and versionCode metadata.
 * 3) Supports HTTP ETag (If-None-Match -> 304 Not Modified) for 10-minute background polling.
 * 4) Verifies SHA-256 of downloaded APK before opening Android package installer.
 */
object BridgeAppUpdater {

    private const val TAG = "BridgeAppUpdater"
    const val REPO_OWNER = "tsobbb"
    const val REPO_NAME = "ClawdBridge-test-"
    const val REPO_URL = "https://github.com/$REPO_OWNER/$REPO_NAME"
    const val RELEASES_LATEST_API_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    const val RELEASES_LIST_API_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases?per_page=5"
    const val VERSION_JSON_RAW_URL = "https://raw.githubusercontent.com/$REPO_OWNER/$REPO_NAME/main/version.json"
    const val VERSION_JSON_CDN_URL = "https://cdn.jsdelivr.net/gh/$REPO_OWNER/$REPO_NAME@main/version.json"
    const val AUTO_CHECK_INTERVAL_MS = 10 * 60 * 1000L
    const val EXTRA_OPEN_UPDATE_SHEET = "open_update_sheet"

    private const val UPDATE_CHANNEL_ID = "clawd_bridge_updates_channel"
    private const val UPDATE_CHANNEL_NAME = "Обновления Clawd Bridge"
    private const val UPDATE_NOTIFICATION_ID = 44445

    private const val DEFAULT_APK_NAME = "ClawdBridge.apk"
    private const val UPDATES_SUBDIR = "updates"
    private const val PREFS_NAME = "clawd_updater_prefs"
    private const val KEY_PENDING_SHA = "pending_install_sha"
    private const val KEY_INSTALLED_SHA = "last_installed_sha"
    private const val KEY_INSTALLED_VER_CODE = "last_installed_version_code"
    private const val KEY_LAST_CHECK_AT_MS = "last_check_at_ms"
    private const val KEY_LAST_NOTIFIED_KEY = "last_notified_update_key"
    private const val KEY_ETAG_RELEASES = "etag_releases_latest"
    private const val KEY_ETAG_RELEASES_LIST = "etag_releases_list"
    private const val KEY_ETAG_VERSION_JSON = "etag_main_version_json"

    private val ioScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var activeJob: Job? = null

    private val _state = MutableStateFlow<BridgeUpdateState>(BridgeUpdateState.Idle)
    val state: StateFlow<BridgeUpdateState> = _state.asStateFlow()

    @Volatile
    private var lastDownloadedApk: File? = null

    @Volatile
    private var lastReleaseMeta: RemoteApkRelease? = null

    @Volatile
    internal var pendingPermissionRetry: Boolean = false

    fun isApkCached(context: Context, release: RemoteApkRelease): Boolean {
        return findValidCachedApk(context.applicationContext, release) != null
    }

    fun checkForUpdates(context: Context, isBackground: Boolean = false) {
        val cur = _state.value
        if (cur is BridgeUpdateState.Downloading ||
            cur is BridgeUpdateState.Installing ||
            cur is BridgeUpdateState.WaitingUserConfirmation
        ) {
            return
        }
        if (activeJob?.isActive == true) return
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (isBackground) {
            val lastCheck = prefs.getLong(KEY_LAST_CHECK_AT_MS, 0L)
            if (lastCheck > 0L && (System.currentTimeMillis() - lastCheck) < 60_000L) {
                return
            }
        }

        activeJob = ioScope.launch {
            if (!isBackground) {
                _state.value = BridgeUpdateState.Checking
            }
            try {
                val token = GitHubStorageSupport.getSavedToken(appCtx)
                val localFingerprint = readLocalApkFingerprint(appCtx)

                val release = fetchLatestBridgeRelease(
                    prefs = prefs,
                    useEtag = isBackground,
                    currentVersionCode = BuildConfig.VERSION_CODE,
                    currentVersionName = BuildConfig.VERSION_NAME,
                    localSha256 = localFingerprint.sha256,
                    githubToken = token
                )
                prefs.edit().putLong(KEY_LAST_CHECK_AT_MS, System.currentTimeMillis()).apply()

                if (release == null) {
                    if (!isBackground) {
                        val rateMsg = formatGitHubRateLimitMessage(
                            rateLimit = HostCooldownGuard.getLastGitHubRateLimit(),
                            cooldown = HostCooldownGuard.checkCooldown(NetworkCategory.GITHUB_API.cooldownBucket)
                        )
                        _state.value = BridgeUpdateState.Error(
                            rateMsg ?: "В GitHub Releases пока нет опубликованных APK-сборок"
                        )
                    }
                    return@launch
                }

                lastReleaseMeta = release
                if (release.isUpdateAvailable) {
                    _state.value = BridgeUpdateState.UpdateAvailable(release)
                    if (isBackground) {
                        postUpdateNotificationIfNew(appCtx, prefs, release)
                    }
                } else {
                    _state.value = BridgeUpdateState.UpToDate(
                        release.versionName.ifBlank { BuildConfig.VERSION_NAME }
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Update check failed (bg=$isBackground): ${e.message}", e)
                if (!isBackground) {
                    val rateMsg = formatGitHubRateLimitMessage(
                        rateLimit = HostCooldownGuard.getLastGitHubRateLimit(),
                        cooldown = HostCooldownGuard.checkCooldown(NetworkCategory.GITHUB_API.cooldownBucket)
                    )
                    _state.value = BridgeUpdateState.Error(
                        rateMsg ?: e.message ?: "Не удалось проверить обновления"
                    )
                }
            }
        }
    }

    internal fun formatGitHubRateLimitMessage(
        rateLimit: GitHubRateLimitStatus?,
        cooldown: CooldownInfo?,
        nowMs: Long = System.currentTimeMillis()
    ): String? {
        val isRateLimited = (cooldown != null && cooldown.untilMs > nowMs) ||
            (rateLimit != null && (rateLimit.httpCode == 403 || rateLimit.httpCode == 429) &&
                (rateLimit.remaining == null || rateLimit.remaining == 0))
        if (!isRateLimited) return null

        val resetEpochSec = cooldown?.rateLimitResetEpochSec ?: rateLimit?.resetEpochSec
        val resetMs = when {
            resetEpochSec != null && resetEpochSec > 0L -> resetEpochSec * 1000L
            cooldown != null -> cooldown.untilMs
            rateLimit?.cooldownUntilMs != null -> rateLimit.cooldownUntilMs
            else -> nowMs + HostCooldownGuard.DEFAULT_COOLDOWN_MS
        }
        val formattedTime = NetworkLogStore.formatTimestampHHmm(resetMs)
        return "Лимит GitHub API (сброс в $formattedTime). Добавьте read-only Token во вкладке «Плагин»."
    }

    fun checkIfIntervalElapsed(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_CHECK_AT_MS, 0L)
        if ((System.currentTimeMillis() - last) >= AUTO_CHECK_INTERVAL_MS) {
            checkForUpdates(context, isBackground = true)
        }
    }

    fun downloadAndInstall(context: Context, release: RemoteApkRelease) {
        val cur = _state.value
        if (cur is BridgeUpdateState.Downloading ||
            cur is BridgeUpdateState.Installing ||
            cur is BridgeUpdateState.WaitingUserConfirmation
        ) {
            return
        }
        if (activeJob?.isActive == true) return
        val appCtx = context.applicationContext
        lastReleaseMeta = release
        pendingPermissionRetry = false
        activeJob = ioScope.launch {
            try {
                val localFingerprint = readLocalApkFingerprint(appCtx)
                if (!shouldDownloadReleaseUpdate(
                        release = release,
                        currentVersionCode = BuildConfig.VERSION_CODE,
                        currentVersionName = BuildConfig.VERSION_NAME,
                        localSha256 = localFingerprint.sha256
                    )
                ) {
                    Log.i(TAG, "Skipping download: version ${release.versionName} (${release.versionCode}) is already installed or older")
                    _state.value = BridgeUpdateState.UpToDate(BuildConfig.VERSION_NAME)
                    return@launch
                }

                val cachedApk = findValidCachedApk(appCtx, release)
                val apkFile = if (cachedApk != null) {
                    Log.i(TAG, "Using valid cached APK for release ${release.expectedSha256.ifBlank { release.remoteSha }.ifBlank { release.apkName }}")
                    cachedApk
                } else {
                    _state.value = BridgeUpdateState.Downloading(
                        release = release,
                        progress = null,
                        downloadedBytes = 0L,
                        totalBytes = release.sizeBytes
                    )
                    val token = GitHubStorageSupport.getSavedToken(appCtx)
                    val downloaded = downloadApkFile(appCtx, release, token) { progress, downloaded, total ->
                        _state.value = BridgeUpdateState.Downloading(
                            release = release,
                            progress = progress,
                            downloadedBytes = downloaded,
                            totalBytes = total
                        )
                    }
                    if (!verifyApkSha256(downloaded, release.expectedSha256)) {
                        runCatching { downloaded.delete() }
                        throw IllegalStateException("Проверка SHA-256 не пройдена: скачанный APK повреждён или не совпадает с контрольной суммой")
                    }
                    downloaded
                }
                lastDownloadedApk = apkFile
                lastReleaseMeta = release
                installDownloadedApk(appCtx, apkFile, release)
            } catch (e: Exception) {
                Log.e(TAG, "APK download/install error: ${e.message}", e)
                _state.value = BridgeUpdateState.Error(e.message ?: "Ошибка загрузки APK")
            }
        }
    }

    fun retryInstallIfPermitted(context: Context) {
        if (!pendingPermissionRetry) return
        val current = _state.value
        val file = when (current) {
            is BridgeUpdateState.NeedsInstallPermission -> current.apkFile
            else -> lastDownloadedApk
        } ?: return
        val release = when (current) {
            is BridgeUpdateState.NeedsInstallPermission -> current.release
            else -> lastReleaseMeta
        } ?: return

        if (file.exists() && canRequestPackageInstalls(context)) {
            pendingPermissionRetry = false
            ioScope.launch {
                installDownloadedApk(context, file, release)
            }
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings(context: Context) {
        pendingPermissionRetry = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
        }
    }

    internal fun onAwaitingUserConfirmation(sessionId: Int = -1) {
        _state.value = BridgeUpdateState.WaitingUserConfirmation(
            release = lastReleaseMeta,
            sessionId = sessionId
        )
    }

    internal fun onInstallSucceeded(context: Context? = null) {
        context?.applicationContext?.let { markPendingInstallCompleted(it) }
        _state.value = BridgeUpdateState.Installed
    }

    internal fun onPackageReplaced(context: Context) {
        markPendingInstallCompleted(context.applicationContext)
    }

    internal fun onInstallAborted() {
        _state.value = resolvePostInstallFailureState(
            current = _state.value,
            lastRelease = lastReleaseMeta,
            isAborted = true,
            errorMessage = null
        )
    }

    internal fun onInstallFailed(message: String) {
        _state.value = resolvePostInstallFailureState(
            current = _state.value,
            lastRelease = lastReleaseMeta,
            isAborted = false,
            errorMessage = message
        )
    }

    internal fun resolvePostInstallFailureState(
        current: BridgeUpdateState,
        lastRelease: RemoteApkRelease?,
        isAborted: Boolean,
        errorMessage: String?
    ): BridgeUpdateState {
        val wasAwaitingOrInstalling = current is BridgeUpdateState.WaitingUserConfirmation ||
            current is BridgeUpdateState.Installing
        if ((isAborted || wasAwaitingOrInstalling) && lastRelease != null) {
            return BridgeUpdateState.UpdateAvailable(lastRelease)
        }
        if (isAborted && current is BridgeUpdateState.WaitingUserConfirmation && current.release != null) {
            return BridgeUpdateState.UpdateAvailable(current.release)
        }
        return BridgeUpdateState.Error(errorMessage?.takeIf { it.isNotBlank() } ?: "Ошибка установки")
    }

    private fun savePendingInstallSha(context: Context, sha: String) {
        if (sha.isBlank()) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PENDING_SHA, sha)
            .apply()
    }

    private fun markPendingInstallCompleted(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val pending = prefs.getString(KEY_PENDING_SHA, null)
        if (!pending.isNullOrBlank()) {
            prefs.edit()
                .putString(KEY_INSTALLED_SHA, pending)
                .putInt(KEY_INSTALLED_VER_CODE, BuildConfig.VERSION_CODE)
                .remove(KEY_PENDING_SHA)
                .apply()
        }
    }

    private fun postUpdateNotificationIfNew(
        context: Context,
        prefs: android.content.SharedPreferences,
        release: RemoteApkRelease
    ) {
        val uniqueKey = "${release.remoteSha}|${release.versionName}|${release.sizeBytes}"
        if (prefs.getString(KEY_LAST_NOTIFIED_KEY, null) == uniqueKey) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            manager.getNotificationChannel(UPDATE_CHANNEL_ID) == null
        ) {
            val channel = NotificationChannel(
                UPDATE_CHANNEL_ID,
                UPDATE_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Уведомления о новых сборках Clawd Bridge на GitHub"
            }
            manager.createNotificationChannel(channel)
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_UPDATE_SHEET, true)
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val contentPending = PendingIntent.getActivity(context, 441, openIntent, piFlags)

        val sizeText = if (release.sizeBytes > 0) {
            String.format(Locale.US, " • %.1f МБ", release.sizeBytes / (1024.0 * 1024.0))
        } else ""
        val title = "Доступно обновление Clawd Bridge ${release.versionName}$sizeText"
        val details = buildString {
            if (release.commitMessage.isNotBlank()) {
                append(release.commitMessage.lineSequence().firstOrNull().orEmpty())
            }
            if (release.changelogItems.isNotEmpty()) {
                if (isNotEmpty()) append("\n")
                release.changelogItems.take(3).forEachIndexed { idx, line ->
                    if (idx > 0) append("\n")
                    append("• ").append(line)
                }
            }
            if (isEmpty()) {
                append("Нажмите «Обновить», чтобы посмотреть изменения и установить сборку.")
            }
        }

        val notification = NotificationCompat.Builder(context, UPDATE_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(details.lineSequence().firstOrNull() ?: details)
            .setStyle(NotificationCompat.BigTextStyle().bigText(details))
            .setContentIntent(contentPending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .addAction(0, "Обновить", contentPending)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(UPDATE_NOTIFICATION_ID, notification)
            prefs.edit().putString(KEY_LAST_NOTIFIED_KEY, uniqueKey).apply()
        }.onFailure {
            Log.w(TAG, "Failed to post update notification: ${it.message}")
        }
    }

    private suspend fun installDownloadedApk(
        context: Context,
        apkFile: File,
        release: RemoteApkRelease
    ) {
        if (!canRequestPackageInstalls(context)) {
            pendingPermissionRetry = true
            _state.value = BridgeUpdateState.NeedsInstallPermission(apkFile, release)
            return
        }

        withContext(Dispatchers.IO) {
            val appCtx = context.applicationContext
            val effectiveSha = release.remoteSha.ifBlank { computeGitBlobSha1(apkFile).orEmpty() }
            savePendingInstallSha(appCtx, effectiveSha)
            pendingPermissionRetry = false

            val authority = "${appCtx.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(appCtx, authority, apkFile)
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            withContext(Dispatchers.Main) {
                appCtx.startActivity(installIntent)
            }
            // Reset immediately to UpdateAvailable so cancelling MIUI/system installer never traps UI or re-triggers
            _state.value = BridgeUpdateState.UpdateAvailable(release)
        }
    }

    private suspend fun fetchLatestBridgeRelease(
        prefs: android.content.SharedPreferences,
        useEtag: Boolean,
        currentVersionCode: Int,
        currentVersionName: String,
        localSha256: String?,
        githubToken: String
    ): RemoteApkRelease? = withContext(Dispatchers.IO) {
        val latestCandidate = tryFetchFromReleasesLatest(
            prefs = prefs,
            useEtag = useEtag,
            currentVersionCode = currentVersionCode,
            currentVersionName = currentVersionName,
            localSha256 = localSha256,
            token = githubToken
        )
        if (latestCandidate != null && (useEtag || latestCandidate.isUpdateAvailable)) {
            return@withContext latestCandidate
        }

        val listCandidate = tryFetchFromReleasesList(
            prefs = prefs,
            useEtag = useEtag,
            currentVersionCode = currentVersionCode,
            currentVersionName = currentVersionName,
            localSha256 = localSha256,
            token = githubToken
        )

        when {
            listCandidate != null && latestCandidate != null -> {
                if (compareSemver(listCandidate.versionName, latestCandidate.versionName) > 0) {
                    listCandidate
                } else {
                    latestCandidate
                }
            }
            listCandidate != null -> listCandidate
            else -> latestCandidate
        }
    }

    private fun tryFetchFromReleasesLatest(
        prefs: android.content.SharedPreferences,
        useEtag: Boolean,
        currentVersionCode: Int,
        currentVersionName: String,
        localSha256: String?,
        token: String
    ): RemoteApkRelease? {
        val url = if (useEtag) {
            RELEASES_LATEST_API_URL
        } else {
            "$RELEASES_LATEST_API_URL?_=${System.currentTimeMillis()}"
        }
        val prevEtag = if (useEtag) prefs.getString(KEY_ETAG_RELEASES, null) else null
        val res = httpGetWithEtag(url, token = token, acceptJson = true, ifNoneMatch = prevEtag, noCache = !useEtag)
        if (res.notModified) {
            return lastReleaseMeta?.takeIf { it.sourceLabel.startsWith("GitHub") }
        }
        res.etag?.let { prefs.edit().putString(KEY_ETAG_RELEASES, it).apply() }
        val body = res.body ?: return null
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        return parseAndEvaluateReleaseObject(
            json = json,
            prefs = prefs,
            useEtag = useEtag,
            currentVersionCode = currentVersionCode,
            currentVersionName = currentVersionName,
            localSha256 = localSha256,
            token = token
        )
    }

    private fun tryFetchFromReleasesList(
        prefs: android.content.SharedPreferences,
        useEtag: Boolean,
        currentVersionCode: Int,
        currentVersionName: String,
        localSha256: String?,
        token: String
    ): RemoteApkRelease? {
        val url = if (useEtag) {
            RELEASES_LIST_API_URL
        } else {
            "$RELEASES_LIST_API_URL&_=${System.currentTimeMillis()}"
        }
        val prevEtag = if (useEtag) prefs.getString(KEY_ETAG_RELEASES_LIST, null) else null
        val res = httpGetWithEtag(url, token = token, acceptJson = true, ifNoneMatch = prevEtag, noCache = !useEtag)
        if (res.notModified) {
            return lastReleaseMeta?.takeIf { it.sourceLabel.startsWith("GitHub") }
        }
        res.etag?.let { prefs.edit().putString(KEY_ETAG_RELEASES_LIST, it).apply() }
        val body = res.body ?: return null
        val arr = runCatching { JSONArray(body) }.getOrNull() ?: return null
        val bestJson = selectBestReleaseFromArray(arr) ?: return null
        return parseAndEvaluateReleaseObject(
            json = bestJson,
            prefs = prefs,
            useEtag = useEtag,
            currentVersionCode = currentVersionCode,
            currentVersionName = currentVersionName,
            localSha256 = localSha256,
            token = token
        )
    }

    internal data class ReleaseAssetEntry(
        val name: String,
        val downloadUrl: String,
        val sizeBytes: Long
    )

    internal data class ReleaseCandidateEntry(
        val tagName: String,
        val draft: Boolean,
        val prerelease: Boolean,
        val publishedAt: String,
        val assets: List<ReleaseAssetEntry>
    )

    internal fun selectBestReleaseEntry(candidates: List<ReleaseCandidateEntry>): ReleaseCandidateEntry? {
        var best: ReleaseCandidateEntry? = null
        var bestTag = ""
        for (item in candidates) {
            if (item.draft) continue
            if (selectApkAssetEntry(item.assets) == null) continue
            val tag = normalizeVersionLabel(item.tagName)
            if (best == null) {
                best = item
                bestTag = tag
                continue
            }
            val cmp = when {
                tag.isNotBlank() && bestTag.isNotBlank() -> compareSemver(tag, bestTag)
                tag.isNotBlank() -> 1
                bestTag.isNotBlank() -> -1
                else -> 0
            }
            val isBetter = if (cmp != 0) cmp > 0 else item.publishedAt > best.publishedAt
            if (isBetter) {
                best = item
                bestTag = tag
            }
        }
        return best
    }

    internal fun selectApkAssetEntry(assets: List<ReleaseAssetEntry>): ReleaseAssetEntry? {
        var chosen: ReleaseAssetEntry? = null
        var chosenScore = Int.MIN_VALUE
        for (asset in assets) {
            val lower = asset.name.trim().lowercase(Locale.US)
            if (!lower.endsWith(".apk") || asset.downloadUrl.isBlank()) continue
            var score = 0
            if (lower.contains("clawd")) score += 2
            if (lower.contains("release")) score += 2
            if (!lower.contains("debug")) score += 1
            if (chosen == null || score > chosenScore) {
                chosen = asset
                chosenScore = score
            }
        }
        return chosen
    }

    internal fun selectSha256AssetEntry(assets: List<ReleaseAssetEntry>, bestApkName: String): ReleaseAssetEntry? {
        var chosen: ReleaseAssetEntry? = null
        var chosenScore = Int.MIN_VALUE
        val expectedExactName = "${bestApkName.trim().lowercase(Locale.US)}.sha256"
        for (asset in assets) {
            val lower = asset.name.trim().lowercase(Locale.US)
            if (!lower.endsWith(".sha256") || asset.downloadUrl.isBlank()) continue
            val score = when {
                lower == expectedExactName -> 3
                lower.contains("clawd") -> 2
                else -> 1
            }
            if (chosen == null || score > chosenScore) {
                chosen = asset
                chosenScore = score
            }
        }
        return chosen
    }

    private fun parseAssetEntries(assets: JSONArray): List<ReleaseAssetEntry> {
        val result = mutableListOf<ReleaseAssetEntry>()
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            result.add(
                ReleaseAssetEntry(
                    name = asset.optString("name").trim(),
                    downloadUrl = asset.optString("browser_download_url").trim(),
                    sizeBytes = asset.optLong("size", -1L)
                )
            )
        }
        return result
    }

    internal fun selectBestReleaseFromArray(releases: JSONArray): JSONObject? {
        val paired = mutableListOf<Pair<ReleaseCandidateEntry, JSONObject>>()
        for (i in 0 until releases.length()) {
            val item = releases.optJSONObject(i) ?: continue
            val assets = item.optJSONArray("assets") ?: continue
            paired.add(
                ReleaseCandidateEntry(
                    tagName = item.optString("tag_name").trim(),
                    draft = item.optBoolean("draft", false),
                    prerelease = item.optBoolean("prerelease", false),
                    publishedAt = item.optString("published_at").trim(),
                    assets = parseAssetEntries(assets)
                ) to item
            )
        }
        val bestEntry = selectBestReleaseEntry(paired.map { it.first }) ?: return null
        return paired.firstOrNull { it.first === bestEntry }?.second
    }

    private fun parseAndEvaluateReleaseObject(
        json: JSONObject,
        prefs: android.content.SharedPreferences,
        useEtag: Boolean,
        currentVersionCode: Int,
        currentVersionName: String,
        localSha256: String?,
        token: String
    ): RemoteApkRelease? {
        if (json.optBoolean("draft", false)) return null
        val assets = json.optJSONArray("assets") ?: return null
        val assetEntries = parseAssetEntries(assets)
        val apkAsset = selectApkAssetEntry(assetEntries) ?: return null

        val bestApkName = apkAsset.name
        val bestUrl = apkAsset.downloadUrl
        val bestSize = apkAsset.sizeBytes
        if (bestUrl.isBlank()) return null

        val shaAsset = selectSha256AssetEntry(assetEntries, bestApkName)
        val shaAssetUrl = shaAsset?.downloadUrl.orEmpty()

        val tagName = json.optString("tag_name").trim()
        val releaseName = json.optString("name").trim()
        val releaseBody = json.optString("body").trim()
        val publishedAt = json.optString("published_at").trim()
        val authorLogin = json.optJSONObject("author")?.optString("login").orEmpty()
        val isPrerelease = json.optBoolean("prerelease", false)

        var expectedSha256 = ""
        if (shaAssetUrl.isNotBlank()) {
            val shaRes = httpGetWithEtag(
                targetUrl = shaAssetUrl,
                token = token,
                acceptJson = false,
                ifNoneMatch = null,
                noCache = !useEtag
            )
            expectedSha256 = shaRes.body?.let(::parseSha256Text).orEmpty()
        }
        if (expectedSha256.isBlank() && releaseBody.isNotBlank()) {
            expectedSha256 = extractSha256FromReleaseBody(releaseBody).orEmpty()
        }

        val versionMeta = fetchRemoteVersionJsonMeta(prefs, useEtag = true, token = token)
        val cleanRemoteVer = normalizeVersionLabel(tagName)
        val matchingVersionCode = when {
            versionMeta?.versionCode != null &&
                normalizeVersionLabel(versionMeta.versionName).equals(cleanRemoteVer, ignoreCase = true) -> versionMeta.versionCode
            else -> parseVersionCodeFromText(releaseBody)
        }
        if (expectedSha256.isBlank() &&
            !versionMeta?.sha256.isNullOrBlank() &&
            normalizeVersionLabel(versionMeta.versionName).equals(cleanRemoteVer, ignoreCase = true)
        ) {
            expectedSha256 = versionMeta.sha256
        }

        val evaluation = evaluateReleaseUpdate(
            remoteTagName = tagName,
            remoteVersionCode = matchingVersionCode,
            expectedSha256 = expectedSha256,
            currentVersionCode = currentVersionCode,
            currentVersionName = currentVersionName,
            localSha256 = localSha256
        )

        val changelog = buildChangelogItems(
            versionJsonChangelog = emptyList(),
            commitMessages = emptyList(),
            releaseBody = releaseBody
        )

        val labelPrefix = if (isPrerelease) "GitHub Pre-release" else "GitHub Releases"
        return RemoteApkRelease(
            sourceLabel = "$labelPrefix ($tagName)",
            versionCode = matchingVersionCode,
            versionName = cleanRemoteVer.ifBlank { tagName },
            apkName = bestApkName,
            downloadUrl = bestUrl,
            sizeBytes = bestSize,
            remoteSha = "",
            isUpdateAvailable = evaluation.isUpdateAvailable,
            isRebuildWithSameVersion = false,
            commitShaShort = tagName.take(24),
            commitDateIso = publishedAt,
            commitAuthor = authorLogin,
            commitMessage = releaseName.ifBlank { "Релиз $tagName" },
            changelogItems = changelog,
            expectedSha256 = expectedSha256,
            releaseNotes = releaseBody
        )
    }

    internal fun evaluateReleaseUpdate(
        remoteTagName: String,
        remoteVersionCode: Int?,
        expectedSha256: String,
        currentVersionCode: Int,
        currentVersionName: String,
        localSha256: String?
    ): UpdateEvaluation {
        val exactShaMatchesLocal = expectedSha256.isNotBlank() &&
            !localSha256.isNullOrBlank() &&
            expectedSha256.equals(localSha256, ignoreCase = true)
        if (exactShaMatchesLocal) {
            return UpdateEvaluation(isUpdateAvailable = false, matchedByArtifactDiff = false)
        }
        if (remoteVersionCode != null) {
            return UpdateEvaluation(
                isUpdateAvailable = remoteVersionCode > currentVersionCode,
                matchedByArtifactDiff = false
            )
        }
        val cleanRemoteVer = normalizeVersionLabel(remoteTagName)
        if (cleanRemoteVer.isBlank()) {
            return UpdateEvaluation(isUpdateAvailable = false, matchedByArtifactDiff = false)
        }
        val semverCmp = compareSemver(cleanRemoteVer, currentVersionName)
        return UpdateEvaluation(
            isUpdateAvailable = semverCmp > 0,
            matchedByArtifactDiff = false
        )
    }

    private fun fetchRemoteVersionJsonMeta(
        prefs: android.content.SharedPreferences,
        useEtag: Boolean,
        token: String
    ): ParsedRemoteVersion? {
        val cacheBust = System.currentTimeMillis()
        val versionJsonUrl = if (useEtag) {
            VERSION_JSON_RAW_URL
        } else {
            "$VERSION_JSON_RAW_URL?t=$cacheBust"
        }
        val prevVerEtag = if (useEtag) prefs.getString(KEY_ETAG_VERSION_JSON, null) else null
        val versionRes = httpGetWithEtag(
            versionJsonUrl,
            token = token,
            acceptJson = false,
            ifNoneMatch = prevVerEtag,
            noCache = !useEtag
        )
        if (!versionRes.notModified) {
            versionRes.etag?.let { prefs.edit().putString(KEY_ETAG_VERSION_JSON, it).apply() }
        }
        var parsedMeta = versionRes.body?.let { parseVersionJson(it) }
        if (parsedMeta == null && !versionRes.notModified) {
            val cdnUrl = if (useEtag) VERSION_JSON_CDN_URL else "$VERSION_JSON_CDN_URL?t=$cacheBust"
            val cdnRes = httpGetWithEtag(
                cdnUrl,
                token = "",
                acceptJson = false,
                ifNoneMatch = null,
                noCache = !useEtag
            )
            parsedMeta = cdnRes.body?.let { parseVersionJson(it) }
        }
        return parsedMeta
    }

    private fun readLocalApkFingerprint(context: Context): LocalApkFingerprint {
        val sourcePath = runCatching { context.applicationInfo.sourceDir }.getOrNull().orEmpty()
        if (sourcePath.isBlank()) return LocalApkFingerprint(-1L, null, null)
        val file = File(sourcePath)
        if (!file.exists()) return LocalApkFingerprint(-1L, null, null)
        val size = file.length()
        val sha = computeGitBlobSha1(file)
        val sha256 = computeSha256(file)
        return LocalApkFingerprint(sizeBytes = size, gitBlobSha = sha, sha256 = sha256)
    }

    internal fun findValidCachedApk(context: Context, release: RemoteApkRelease): File? {
        val dir = File(context.cacheDir, UPDATES_SUBDIR)
        return findValidCachedApkInDir(dir, release)
    }

    internal fun findValidCachedApkInDir(dir: File, release: RemoteApkRelease): File? {
        if (!dir.exists() || !dir.isDirectory) return null
        val safeName = GitHubStorageSupport.sanitizeFileName(release.apkName.ifBlank { DEFAULT_APK_NAME }, DEFAULT_APK_NAME)
        val candidate = File(dir, safeName)
        if (!candidate.exists() || !candidate.isFile || candidate.length() < 100_000L) return null
        if (release.sizeBytes > 0L && candidate.length() != release.sizeBytes) return null
        if (!hasZipMagicHeader(candidate)) return null

        if (release.expectedSha256.isNotBlank()) {
            val actualSha256 = computeSha256(candidate) ?: return null
            if (!actualSha256.equals(release.expectedSha256.trim(), ignoreCase = true)) return null
        }

        if (release.remoteSha.isNotBlank()) {
            val localSha = computeGitBlobSha1(candidate) ?: return null
            return if (localSha.equals(release.remoteSha.trim(), ignoreCase = true)) candidate else null
        }
        if (release.expectedSha256.isNotBlank()) return candidate
        return if (release.sizeBytes > 0L && candidate.length() == release.sizeBytes) candidate else null
    }

    private fun hasZipMagicHeader(file: File): Boolean {
        return runCatching {
            FileInputStream(file).use { input ->
                val header = ByteArray(4)
                val read = input.read(header)
                read == 4 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte() &&
                    header[2] == 0x03.toByte() &&
                    header[3] == 0x04.toByte()
            }
        }.getOrDefault(false)
    }

    private fun downloadApkFile(
        context: Context,
        release: RemoteApkRelease,
        token: String,
        onProgress: (Float?, Long, Long) -> Unit
    ): File {
        val dir = File(context.cacheDir, UPDATES_SUBDIR).apply {
            if (!exists()) mkdirs()
        }
        val safeName = GitHubStorageSupport.sanitizeFileName(release.apkName.ifBlank { DEFAULT_APK_NAME }, DEFAULT_APK_NAME)
        val partFile = File(dir, "$safeName.part")
        val targetFile = File(dir, safeName)
        dir.listFiles()?.forEach { existing ->
            if (existing.name != safeName) {
                runCatching { existing.delete() }
            }
        }

        val headers = buildMap {
            put("User-Agent", "${BridgeHttpClient.GITHUB_USER_AGENT}/${BuildConfig.VERSION_NAME}")
            if (token.isNotBlank()) put("Authorization", "Bearer ${token.trim()}")
        }
        BridgeHttpClient.downloadFile(
            url = release.downloadUrl,
            partFile = partFile,
            expectedSizeBytes = release.sizeBytes,
            headers = headers,
            maxRetries = 2
        ) { downloaded, totalBytes ->
            val progress = if (totalBytes > 0L) {
                (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            } else null
            onProgress(progress, downloaded, totalBytes)
        }

        if (targetFile.exists()) targetFile.delete()
        if (!partFile.renameTo(targetFile)) {
            partFile.copyTo(targetFile, overwrite = true)
            partFile.delete()
        }
        return targetFile
    }

    private fun httpGetWithEtag(
        targetUrl: String,
        token: String,
        acceptJson: Boolean,
        ifNoneMatch: String?,
        noCache: Boolean
    ): BridgeHttpClient.ConditionalHttpResult {
        val headers = buildMap {
            put("User-Agent", "${BridgeHttpClient.GITHUB_USER_AGENT}/${BuildConfig.VERSION_NAME}")
            if (acceptJson) put("Accept", "application/vnd.github+json")
            if (noCache) {
                put("Cache-Control", "no-cache, no-store, must-revalidate")
                put("Pragma", "no-cache")
            }
            if (token.isNotBlank()) put("Authorization", "Bearer ${token.trim()}")
        }
        return runCatching {
            BridgeHttpClient.getTextWithEtag(
                url = targetUrl,
                ifNoneMatch = ifNoneMatch,
                headers = headers,
                maxRetries = 1
            )
        }.getOrElse {
            BridgeHttpClient.ConditionalHttpResult(-1, null, ifNoneMatch, notModified = false)
        }
    }

    internal data class ParsedRemoteVersion(
        val versionCode: Int?,
        val versionName: String,
        val apkName: String?,
        val changelog: List<String> = emptyList(),
        val apkUrl: String? = null,
        val sha256: String? = null,
        val releaseNotes: String = ""
    )

    internal fun parseVersionJson(jsonText: String): ParsedRemoteVersion? {
        runCatching {
            val obj = JSONObject(jsonText)
            val code = obj.optInt("versionCode", -1).takeIf { it > 0 }
            val name = obj.optString("versionName").trim()
            val apkName = obj.optString("apkName").trim().ifBlank { null }
            val apkUrl = obj.optString("apkUrl").trim().ifBlank { null }
            val sha256 = obj.optString("sha256").trim().let(::parseSha256Text)
            val releaseNotes = obj.optString("releaseNotes").trim()
            val arr = obj.optJSONArray("changelog")
            val changelogList = if (arr != null) {
                (0 until arr.length()).mapNotNull { i ->
                    arr.optString(i)?.trim()?.takeIf { it.isNotBlank() }
                }
            } else {
                emptyList()
            }
            if (code != null || name.isNotBlank()) {
                return ParsedRemoteVersion(
                    versionCode = code,
                    versionName = name,
                    apkName = apkName,
                    changelog = changelogList,
                    apkUrl = apkUrl,
                    sha256 = sha256,
                    releaseNotes = releaseNotes
                )
            }
        }

        val code = Regex(""""versionCode"\s*:\s*(\d+)""").find(jsonText)
            ?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?.takeIf { it > 0 }
        val name = Regex(""""versionName"\s*:\s*"((?:\\.|[^"\\])*)"""").find(jsonText)
            ?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val apkName = Regex(""""apkName"\s*:\s*"((?:\\.|[^"\\])*)"""").find(jsonText)
            ?.groupValues?.getOrNull(1)?.trim()?.ifBlank { null }
        val apkUrl = Regex(""""apkUrl"\s*:\s*"((?:\\.|[^"\\])*)"""").find(jsonText)
            ?.groupValues?.getOrNull(1)?.trim()?.ifBlank { null }
        val sha256 = Regex(""""sha256"\s*:\s*"((?:\\.|[^"\\])*)"""").find(jsonText)
            ?.groupValues?.getOrNull(1)?.let(::parseSha256Text)
        val releaseNotes = Regex(""""releaseNotes"\s*:\s*"((?:\\.|[^"\\])*)"""").find(jsonText)
            ?.groupValues?.getOrNull(1)
            ?.replace("\\n", "\n")
            ?.replace("\\\"", "\"")
            ?.trim()
            .orEmpty()
        val changelogRaw = Regex(""""changelog"\s*:\s*\[(.*?)]""", RegexOption.DOT_MATCHES_ALL)
            .find(jsonText)?.groupValues?.getOrNull(1).orEmpty()
        val changelogFallback = if (changelogRaw.isNotBlank()) {
            Regex(""""((?:\\.|[^"\\])*)"""")
                .findAll(changelogRaw)
                .map { m -> m.groupValues[1].replace("\\\"", "\"").trim() }
                .filter { it.isNotBlank() }
                .toList()
        } else emptyList()
        return if (code == null && name.isBlank()) null
        else ParsedRemoteVersion(
            versionCode = code,
            versionName = name,
            apkName = apkName,
            changelog = changelogFallback,
            apkUrl = apkUrl,
            sha256 = sha256,
            releaseNotes = releaseNotes
        )
    }

    internal fun parseGradleVersionInfo(gradleText: String): ParsedRemoteVersion? {
        val codeMatch = Regex("""versionCode\s*=?\s*(\d+)""").find(gradleText)
        val nameMatch = Regex("""versionName\s*=?\s*["']([^"']+)["']""").find(gradleText)
        val code = codeMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
        val name = nameMatch?.groupValues?.getOrNull(1)?.trim() ?: ""
        return if (code == null && name.isBlank()) null
        else ParsedRemoteVersion(versionCode = code, versionName = name, apkName = null)
    }

    internal fun buildChangelogItems(
        versionJsonChangelog: List<String>,
        commitMessages: List<String>,
        releaseBody: String
    ): List<String> {
        if (versionJsonChangelog.isNotEmpty()) {
            return versionJsonChangelog.take(6)
        }
        val fromBody = releaseBody.lineSequence()
            .map { it.trim().removePrefix("-").removePrefix("*").removePrefix("•").trim() }
            .filter {
                it.length >= 4 &&
                    !it.startsWith("Merge ", ignoreCase = true) &&
                    !it.startsWith("Signed-off-by", ignoreCase = true) &&
                    !it.startsWith("SHA-256", ignoreCase = true) &&
                    !it.startsWith("sha256", ignoreCase = true)
            }
            .distinct()
            .take(5)
            .toList()
        if (fromBody.size >= 2) {
            return fromBody
        }
        val fromCommits = commitMessages
            .mapNotNull { it.lineSequence().firstOrNull()?.trim() }
            .filter {
                it.length >= 4 &&
                    !it.startsWith("Merge ", ignoreCase = true) &&
                    !it.equals("Update apk", ignoreCase = true)
            }
            .distinct()
            .take(5)
        return if (fromCommits.isNotEmpty()) fromCommits else fromBody
    }

    internal fun formatCommitDateLabel(isoDate: String): String {
        if (isoDate.isBlank()) return ""
        return runCatching {
            val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val parsed = parser.parse(isoDate.replace(Regex("""\.\d+Z$"""), "Z")) ?: return isoDate
            val formatter = SimpleDateFormat("dd.MM.yyyy • HH:mm", Locale.getDefault())
            formatter.format(parsed)
        }.getOrElse { isoDate.take(16).replace('T', ' ') }
    }

    internal fun normalizeVersionLabel(raw: String): String {
        return raw.trim().removePrefix("v").removePrefix("V").trim()
    }

    internal fun compareSemver(remoteRaw: String, currentRaw: String): Int {
        val rBase = extractSemverSegments(remoteRaw)
        val cBase = extractSemverSegments(currentRaw)
        val len = maxOf(rBase.size, cBase.size)
        for (i in 0 until len) {
            val r = rBase.getOrElse(i) { 0 }
            val c = cBase.getOrElse(i) { 0 }
            if (r != c) return r.compareTo(c)
        }
        val rPre = extractPrereleaseLabel(remoteRaw)
        val cPre = extractPrereleaseLabel(currentRaw)
        if (rPre == null && cPre == null) return 0
        if (rPre == null) return 1
        if (cPre == null) return -1
        return comparePrereleaseSegments(rPre, cPre)
    }

    private fun extractSemverSegments(version: String): List<Int> {
        val cleaned = normalizeVersionLabel(version)
            .substringBefore('-')
            .substringBefore('+')
        val nums = Regex("""\d+""").findAll(cleaned).mapNotNull { it.value.toIntOrNull() }.toList()
        return nums.ifEmpty { listOf(0) }
    }

    private fun extractPrereleaseLabel(version: String): String? {
        val noBuild = normalizeVersionLabel(version).substringBefore('+')
        val idx = noBuild.indexOf('-')
        if (idx < 0 || idx == noBuild.lastIndex) return null
        return noBuild.substring(idx + 1).trim().takeIf { it.isNotBlank() }
    }

    private fun comparePrereleaseSegments(a: String, b: String): Int {
        val aParts = a.split('.', '-', '_')
        val bParts = b.split('.', '-', '_')
        val len = maxOf(aParts.size, bParts.size)
        for (i in 0 until len) {
            val ap = aParts.getOrNull(i) ?: return -1
            val bp = bParts.getOrNull(i) ?: return 1
            val an = ap.toIntOrNull()
            val bn = bp.toIntOrNull()
            val cmp = when {
                an != null && bn != null -> an.compareTo(bn)
                an != null -> -1
                bn != null -> 1
                else -> ap.compareTo(bp, ignoreCase = true)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    internal fun parseSha256Text(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return Regex("""\b([0-9a-fA-F]{64})\b""").find(raw)?.groupValues?.getOrNull(1)?.lowercase(Locale.US)
    }

    private fun extractSha256FromReleaseBody(body: String): String? {
        val lineMatch = body.lineSequence().firstOrNull { line ->
            line.contains("sha256", ignoreCase = true) || line.contains("sha-256", ignoreCase = true)
        }
        return parseSha256Text(lineMatch) ?: parseSha256Text(body)
    }

    private fun parseVersionCodeFromText(text: String): Int? {
        if (text.isBlank()) return null
        return Regex("""versionCode\s*[=:]\s*(\d+)""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }
    }

    internal fun computeSha256(file: File): String? {
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    md.update(buf, 0, read)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    internal fun verifyApkSha256(file: File, expectedSha256: String?): Boolean {
        val expected = parseSha256Text(expectedSha256) ?: return true
        val actual = computeSha256(file) ?: return false
        return actual.equals(expected, ignoreCase = true)
    }

    internal fun shouldDownloadReleaseUpdate(
        release: RemoteApkRelease,
        currentVersionCode: Int,
        currentVersionName: String,
        localSha256: String?
    ): Boolean {
        if (!release.isUpdateAvailable) return false
        if (release.expectedSha256.isNotBlank() &&
            !localSha256.isNullOrBlank() &&
            release.expectedSha256.equals(localSha256, ignoreCase = true)
        ) {
            return false
        }
        val remoteCode = release.versionCode
        if (remoteCode != null) {
            if (remoteCode < currentVersionCode) return false
            if (remoteCode == currentVersionCode && !release.isRebuildWithSameVersion) return false
        } else if (release.versionName.isNotBlank()) {
            val cmp = compareSemver(release.versionName, currentVersionName)
            if (cmp < 0) return false
            if (cmp == 0 && !release.isRebuildWithSameVersion) return false
        }
        return true
    }

    internal data class LocalApkFingerprint(
        val sizeBytes: Long,
        val gitBlobSha: String?,
        val sha256: String? = null
    )

    internal data class UpdateEvaluation(
        val isUpdateAvailable: Boolean,
        val matchedByArtifactDiff: Boolean
    )

    internal fun computeGitBlobSha1(file: File): String? {
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            val len = file.length()
            val md = MessageDigest.getInstance("SHA-1")
            md.update("blob $len\u0000".toByteArray(Charsets.UTF_8))
            FileInputStream(file).use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    md.update(buf, 0, read)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }
}
