package com.android.gemini

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiUrlPolicyTest {

    @Test
    fun sanitizeUserAgent_stripsWebViewMarkers() {
        val raw =
            "Mozilla/5.0 (Linux; Android 15; Pixel 9 Build/AP3A; wv) " +
                "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.135 Mobile Safari/537.36"
        val sanitized = GeminiUrlPolicy.sanitizeUserAgent(raw)
        assertFalse(sanitized.contains("; wv"))
        assertFalse(sanitized.contains("Version/4.0"))
        assertEquals(
            "Mozilla/5.0 (Linux; Android 15; Pixel 9 Build/AP3A) " +
                "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.135 Mobile Safari/537.36",
            sanitized,
        )
    }

    @Test
    fun shouldKeepInApp_keepsGeminiSignInAndClickedWebLinksInApp() {
        assertTrue(GeminiUrlPolicy.shouldKeepInApp("https://gemini.google.com/app"))
        assertTrue(GeminiUrlPolicy.shouldKeepInApp("https://accounts.google.com/ServiceLogin"))
        assertTrue(GeminiUrlPolicy.shouldKeepInApp("https://accounts.google.co.uk/accounts/SetSID"))
        assertTrue(GeminiUrlPolicy.shouldKeepInApp("https://www.google.com/accounts/CheckCookie"))
        assertTrue(GeminiUrlPolicy.shouldKeepInApp("https://en.wikipedia.org/wiki/Gemini"))
        assertTrue(GeminiUrlPolicy.shouldKeepInApp("https://github.com/google"))
        assertTrue(GeminiUrlPolicy.shouldKeepInApp("about:blank"))
    }

    @Test
    fun isAppDownloadUrl_detectsPlayStoreAndGeminiAppPrompts() {
        assertTrue(GeminiUrlPolicy.isAppDownloadUrl("https://play.google.com/store/apps/details?id=com.google.android.apps.bard"))
        assertTrue(GeminiUrlPolicy.isAppDownloadUrl("market://details?id=com.google.android.apps.bard"))
        assertTrue(GeminiUrlPolicy.isAppDownloadUrl("https://gemini.google.com/download"))
        assertTrue(GeminiUrlPolicy.isAppDownloadUrl("https://app.goo.gl/gemini"))
        assertTrue(GeminiUrlPolicy.isAppDownloadUrl("https://g.co/gemini/app"))
        assertTrue(
            GeminiUrlPolicy.isAppDownloadUrl(
                "intent://gemini.google.com/app#Intent;scheme=https;package=com.google.android.apps.bard;end"
            )
        )
        assertFalse(GeminiUrlPolicy.isAppDownloadUrl("https://gemini.google.com/app"))
        assertFalse(GeminiUrlPolicy.shouldKeepInApp("https://play.google.com/store/apps/details?id=com.google.android.apps.bard"))
        assertFalse(GeminiUrlPolicy.shouldKeepInApp("mailto:test@example.com"))
    }

    @Test
    fun extractSafeFallbackUrl_returnsNonDownloadFallbackOnly() {
        val safeIntent =
            "intent://gemini.google.com/app#Intent;scheme=https;package=com.google.android.apps.bard;" +
                "S.browser_fallback_url=https%3A%2F%2Fgemini.google.com%2Fapp;end"
        assertEquals(
            "https://gemini.google.com/app",
            GeminiUrlPolicy.extractSafeFallbackUrl(safeIntent),
        )

        val storeFallbackIntent =
            "intent://open#Intent;package=com.google.android.apps.bard;" +
                "S.browser_fallback_url=https%3A%2F%2Fplay.google.com%2Fstore%2Fapps%2Fdetails%3Fid%3Dcom.google.android.apps.bard;end"
        assertNull(GeminiUrlPolicy.extractSafeFallbackUrl(storeFallbackIntent))
    }

    @Test
    fun isGeminiPage_matchesGeminiHostsOnly() {
        assertTrue(GeminiUrlPolicy.isGeminiPage("https://gemini.google.com/app"))
        assertTrue(GeminiUrlPolicy.isGeminiPage("https://bard.google.com/"))
        assertFalse(GeminiUrlPolicy.isGeminiPage("https://accounts.google.com/signin"))
    }
}
