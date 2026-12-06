package com.android.gemini

import java.net.URI
import java.util.Locale

object GeminiUrlPolicy {
    const val GEMINI_HOME_URL = "https://gemini.google.com/app"

    private val inAppHosts = setOf(
        "gemini.google.com",
        "bard.google.com",
        "accounts.google.com",
        "accounts.youtube.com",
        "myaccount.google.com",
        "consent.google.com",
        "gds.google.com",
        "ogs.google.com",
        "one.google.com",
        "workspace.google.com",
        "policies.google.com",
        "support.google.com",
    )

    private val inAppHostSuffixes = listOf(
        ".gemini.google.com",
        ".accounts.google.com",
    )

    /**
     * Strips WebView markers ("; wv" and "Version/x.y") from the default User-Agent
     * so Google Sign-In and Gemini web features work cleanly inside Android WebView.
     */
    fun sanitizeUserAgent(defaultUserAgent: String): String {
        return defaultUserAgent
            .replace("; wv", "")
            .replace(Regex("""\bVersion/\d+(?:\.\d+)*\s*"""), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
    }

    /**
     * Returns true when [url] belongs to Gemini or Google account authentication/consent
     * flows and should stay inside the in-app WebView.
     */
    fun shouldKeepInApp(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val trimmed = url.trim()
        val lower = trimmed.lowercase(Locale.US)
        if (
            lower == "about:blank" ||
            lower.startsWith("javascript:") ||
            lower.startsWith("blob:") ||
            lower.startsWith("data:")
        ) {
            return true
        }

        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
        if (scheme != "http" && scheme != "https") return false

        val host = uri.host?.lowercase(Locale.US) ?: return false
        if (host in inAppHosts) return true
        return inAppHostSuffixes.any { suffix -> host.endsWith(suffix) }
    }

    /**
     * Returns true for HTTP/HTTPS URLs that should be opened in an external browser.
     */
    fun isExternalHttpUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
        return (scheme == "http" || scheme == "https") && !shouldKeepInApp(url)
    }
}
