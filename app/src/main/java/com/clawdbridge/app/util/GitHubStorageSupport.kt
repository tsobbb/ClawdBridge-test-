package com.clawdbridge.app.util

import android.content.Context

/**
 * Shared GitHub credential storage and filename sanitization utilities used by both
 * the in-app updater and optional plugin downloader without coupling them together.
 */
object GitHubStorageSupport {

    internal const val PREFS_NAME = "clawd_plugin_prefs"
    internal const val KEY_GITHUB_TOKEN = "github_token"
    private val UNSAFE_FILENAME_REGEX = Regex("""[/:*?"<>|]""")

    fun getSavedToken(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_GITHUB_TOKEN, "") ?: ""
    }

    fun saveToken(context: Context, token: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_GITHUB_TOKEN, token.trim())
            .apply()
    }

    fun sanitizeFileName(rawName: String, defaultName: String = "clawd_plugin.plugin"): String {
        val baseName = rawName.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = baseName
            .replace("..", "_")
            .replace(UNSAFE_FILENAME_REGEX, "_")
            .trim()
        return cleaned.ifEmpty { defaultName }
    }
}
