package com.android.gemini

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

object GeminiUrlPolicy {
    const val GEMINI_HOME_URL = "https://gemini.google.com/app"

    private val blockedAppDownloadHosts = setOf(
        "app.goo.gl",
        "gemini.app.goo.gl",
        "play.app.goo.gl",
    )

    private val blockedIntentPackages = setOf(
        "com.google.android.apps.bard",
        "com.android.vending",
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
     * Returns true when [url] is a Play Store / "Get the Gemini app" / native app-handoff
     * redirect that should be suppressed so the user stays in Gemini+.
     */
    fun isAppDownloadUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val trimmed = url.trim()
        val lower = trimmed.lowercase(Locale.US)

        if (lower.startsWith("market://")) return true

        if (lower.startsWith("intent://")) {
            return blockedIntentPackages.any { pkg -> lower.contains("package=$pkg") }
        }

        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val host = uri.host?.lowercase(Locale.US) ?: return false
        val path = uri.path?.lowercase(Locale.US).orEmpty()

        if (host in blockedAppDownloadHosts) return true
        if (host == "play.google.com" && path.startsWith("/store/apps")) return true
        if ((host == "gemini.google.com" || host == "bard.google.com") &&
            (path == "/download" || path.startsWith("/download/") || path.startsWith("/get-app"))
        ) {
            return true
        }
        if (host == "g.co" && (path.startsWith("/gemini/app") || path.startsWith("/gemini/download"))) {
            return true
        }
        return false
    }

    /**
     * Returns true when [url] should be loaded inside the in-app WebView.
     * Keeps all Google Sign-In steps and clicked web buttons inside Gemini+,
     * while excluding suppressed Play Store / app-install URLs and native device schemes.
     */
    fun shouldKeepInApp(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        if (isAppDownloadUrl(url)) return false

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
        return scheme == "http" || scheme == "https"
    }

    /**
     * Returns true when [url] is on the Gemini web app itself.
     */
    fun isGeminiPage(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        val host = uri.host?.lowercase(Locale.US) ?: return false
        return host == "gemini.google.com" ||
            host.endsWith(".gemini.google.com") ||
            host == "bard.google.com"
    }

    /**
     * Extracts a safe in-app web fallback URL from an `intent://` URI when available.
     */
    fun extractSafeFallbackUrl(intentUrl: String?): String? {
        if (intentUrl.isNullOrBlank()) return null
        val match = Regex("""S\.browser_fallback_url=([^;]+)""").find(intentUrl) ?: return null
        val decoded = runCatching {
            URLDecoder.decode(match.groupValues[1], "UTF-8")
        }.getOrNull() ?: return null
        return decoded.takeIf { shouldKeepInApp(it) }
    }
}
