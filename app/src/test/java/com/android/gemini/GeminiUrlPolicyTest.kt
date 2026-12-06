package com.android.gemini

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun shouldKeepInApp_allowsGeminiAndGoogleAuthUrls() {
        assertTrue(GeminiUrlPolicy.shouldKeepInApp("https://gemini.google.com/app"))
        assertTrue(GeminiUrlPolicy.shouldKeepInApp("https://gemini.google.com/u/1/app/abc123"))
        assertTrue(GeminiUrlPolicy.shouldKeepInApp("https://accounts.google.com/ServiceLogin"))
        assertTrue(GeminiUrlPolicy.shouldKeepInApp("https://consent.google.com/m"))
        assertTrue(GeminiUrlPolicy.shouldKeepInApp("https://myaccount.google.com/"))
        assertTrue(GeminiUrlPolicy.shouldKeepInApp("about:blank"))
    }

    @Test
    fun shouldKeepInApp_rejectsExternalWebsites() {
        assertFalse(GeminiUrlPolicy.shouldKeepInApp("https://en.wikipedia.org/wiki/Gemini"))
        assertFalse(GeminiUrlPolicy.shouldKeepInApp("https://github.com/google"))
        assertFalse(GeminiUrlPolicy.shouldKeepInApp("https://example.com"))
        assertFalse(GeminiUrlPolicy.shouldKeepInApp("mailto:test@example.com"))
    }

    @Test
    fun isExternalHttpUrl_identifiesExternalHttpLinks() {
        assertTrue(GeminiUrlPolicy.isExternalHttpUrl("https://example.com/article"))
        assertFalse(GeminiUrlPolicy.isExternalHttpUrl("https://gemini.google.com/app"))
        assertFalse(GeminiUrlPolicy.isExternalHttpUrl("tel:+15551234567"))
    }
}
