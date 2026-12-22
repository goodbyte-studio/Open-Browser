package com.example

import com.example.core.model.HOME_URL
import com.example.core.model.SiteMode
import com.example.core.url.UrlResolver
import com.example.data.preferences.SitePreferencesSnapshot
import com.example.engine.DesktopIdentityProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserCoreLogicTest {

    @Test
    fun resolve_handlesUrlsDomainsLocalhostAndSearch() {
        assertEquals(HOME_URL, UrlResolver.resolve("   "))
        assertEquals("https://github.com", UrlResolver.resolve("github.com"))
        assertEquals("https://example.com/path", UrlResolver.resolve("https://example.com/path"))
        assertEquals("http://example.com", UrlResolver.resolve("http://example.com"))
        assertEquals("http://localhost:8080/app", UrlResolver.resolve("localhost:8080/app"))
        assertEquals("http://192.168.1.10", UrlResolver.resolve("192.168.1.10"))
        assertEquals(
            "https://duckduckgo.com/?q=desktop+browser+android",
            UrlResolver.resolve("desktop browser android"),
        )
    }

    @Test
    fun extractHost_normalizesWwwAndCase() {
        assertEquals("github.com", UrlResolver.extractHost("https://www.GitHub.com/features"))
        assertEquals("example.com", UrlResolver.extractHost("http://example.com"))
        assertNull(UrlResolver.extractHost(HOME_URL))
    }

    @Test
    fun sitePreferences_defaultsToDesktopAndHonorsHostOverride() {
        val prefs = SitePreferencesSnapshot(
            hostOverrides = mapOf("m.example.com" to SiteMode.MOBILE),
        )
        assertEquals(SiteMode.DESKTOP, prefs.defaultSiteMode)
        assertEquals(SiteMode.DESKTOP, prefs.resolveModeForHost("github.com"))
        assertFalse(prefs.isHostOverridden("github.com"))
        assertEquals(SiteMode.MOBILE, prefs.resolveModeForHost("m.example.com"))
        assertTrue(prefs.isHostOverridden("m.example.com"))
    }

    @Test
    fun desktopIdentity_matchesWebViewMajorVersionAndDisablesMobileFlag() {
        val profile = DesktopIdentityProvider.buildDesktopProfile("138.0.7204.46")
        assertEquals("138", profile.chromiumMajor)
        assertTrue(profile.userAgent.contains("Windows NT 10.0; Win64; x64"))
        assertTrue(profile.userAgent.contains("Chrome/138.0.0.0"))
        assertFalse(profile.userAgent.contains("Mobile"))
        assertFalse(profile.userAgentMetadata.isMobile)
        assertEquals("Windows", profile.userAgentMetadata.platform)
        assertTrue(profile.documentStartScript.contains("mobile: false"))
        assertTrue(profile.documentStartScript.contains("Win32"))
    }

    @Test
    fun extractOrigin_andNormalizeBookmarkUrl_handleTrailingSlashesAndPorts() {
        assertEquals("https://github.com", UrlResolver.extractOrigin("https://github.com/login?next=/"))
        assertEquals("http://localhost:3000", UrlResolver.extractOrigin("http://localhost:3000/dashboard"))
        assertEquals(
            "https://github.com/openai",
            UrlResolver.normalizeBookmarkUrl("https://GITHUB.com/openai/"),
        )
        assertEquals(
            "https://example.com",
            UrlResolver.normalizeBookmarkUrl("example.com/"),
        )
    }
}
