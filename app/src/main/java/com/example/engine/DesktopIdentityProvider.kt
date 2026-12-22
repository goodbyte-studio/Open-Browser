package com.example.engine

import androidx.webkit.UserAgentMetadata

/**
 * Coordinates multi-layer desktop browser identity so websites receive consistent desktop signals
 * across User-Agent, Client Hints (Sec-CH-UA-*), and early read-only JavaScript APIs.
 */
data class DesktopIdentityProfile(
    val chromiumMajor: String,
    val chromiumFullVersion: String,
    val userAgent: String,
    val userAgentMetadata: UserAgentMetadata,
    val documentStartScript: String,
)

object DesktopIdentityProvider {

    private const val DESKTOP_PLATFORM_UA = "Windows NT 10.0; Win64; x64"
    private const val DESKTOP_PLATFORM_HINT = "Windows"
    private const val DESKTOP_PLATFORM_VERSION = "15.0.0"
    private const val DESKTOP_JS_PLATFORM = "Win32"
    private const val FALLBACK_MAJOR = "136"
    private const val FALLBACK_FULL = "136.0.0.0"

    fun buildDesktopProfile(rawWebViewVersion: String?): DesktopIdentityProfile {
        val fullVersion = sanitizeFullVersion(rawWebViewVersion)
        val majorVersion = fullVersion.substringBefore('.').ifBlank { FALLBACK_MAJOR }
        val uaVersion = "$majorVersion.0.0.0"

        val userAgent =
            "Mozilla/5.0 ($DESKTOP_PLATFORM_UA) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/$uaVersion Safari/537.36"

        val notABrand = UserAgentMetadata.BrandVersion.Builder()
            .setBrand("Not.A/Brand")
            .setMajorVersion("99")
            .setFullVersion("99.0.0.0")
            .build()

        val chromiumBrand = UserAgentMetadata.BrandVersion.Builder()
            .setBrand("Chromium")
            .setMajorVersion(majorVersion)
            .setFullVersion(fullVersion)
            .build()

        val chromeBrand = UserAgentMetadata.BrandVersion.Builder()
            .setBrand("Google Chrome")
            .setMajorVersion(majorVersion)
            .setFullVersion(fullVersion)
            .build()

        val metadata = UserAgentMetadata.Builder()
            .setBrandVersionList(listOf(notABrand, chromiumBrand, chromeBrand))
            .setFullVersion(fullVersion)
            .setPlatform(DESKTOP_PLATFORM_HINT)
            .setPlatformVersion(DESKTOP_PLATFORM_VERSION)
            .setArchitecture("x86")
            .setBitness(64)
            .setModel("")
            .setMobile(false)
            .setWow64(false)
            .build()

        val script = buildDocumentStartScript(majorVersion, fullVersion)

        return DesktopIdentityProfile(
            chromiumMajor = majorVersion,
            chromiumFullVersion = fullVersion,
            userAgent = userAgent,
            userAgentMetadata = metadata,
            documentStartScript = script,
        )
    }

    /**
     * Parses a safe major.minor.build.patch version string from WebView package metadata.
     */
    fun sanitizeFullVersion(rawVersion: String?): String {
        val trimmed = rawVersion?.trim().orEmpty()
        val match = Regex("""\d+\.\d+\.\d+\.\d+""").find(trimmed)
        if (match != null) return match.value
        val majorOnly = Regex("""^\d+""").find(trimmed)?.value
        return if (!majorOnly.isNullOrBlank()) "$majorOnly.0.0.0" else FALLBACK_FULL
    }

    /**
     * Aligns common read-only desktop JS properties before page scripts execute, while preserving
     * native touch scrolling and pinch-to-zoom on Android smartphones.
     */
    private fun buildDocumentStartScript(majorVersion: String, fullVersion: String): String {
        return """
            (function() {
              try {
                if (window.__openBrowserDesktopApplied) return;
                window.__openBrowserDesktopApplied = true;

                const defineGetter = function(target, prop, value) {
                  try {
                    Object.defineProperty(target, prop, {
                      get: function() { return value; },
                      configurable: true
                    });
                  } catch (_) {}
                };

                defineGetter(Navigator.prototype, 'platform', '$DESKTOP_JS_PLATFORM');
                defineGetter(Navigator.prototype, 'vendor', 'Google Inc.');

                const desktopBrands = [
                  { brand: 'Not.A/Brand', version: '99' },
                  { brand: 'Chromium', version: '$majorVersion' },
                  { brand: 'Google Chrome', version: '$majorVersion' }
                ];
                const fullVersionList = [
                  { brand: 'Not.A/Brand', version: '99.0.0.0' },
                  { brand: 'Chromium', version: '$fullVersion' },
                  { brand: 'Google Chrome', version: '$fullVersion' }
                ];

                const uaDataObj = {
                  brands: desktopBrands,
                  mobile: false,
                  platform: '$DESKTOP_PLATFORM_HINT',
                  getHighEntropyValues: function(hints) {
                    const out = {
                      brands: desktopBrands,
                      mobile: false,
                      platform: '$DESKTOP_PLATFORM_HINT'
                    };
                    if (Array.isArray(hints)) {
                      if (hints.includes('architecture')) out.architecture = 'x86';
                      if (hints.includes('bitness')) out.bitness = '64';
                      if (hints.includes('model')) out.model = '';
                      if (hints.includes('platformVersion')) out.platformVersion = '$DESKTOP_PLATFORM_VERSION';
                      if (hints.includes('uaFullVersion')) out.uaFullVersion = '$fullVersion';
                      if (hints.includes('fullVersionList')) out.fullVersionList = fullVersionList;
                      if (hints.includes('wow64')) out.wow64 = false;
                      if (hints.includes('formFactors')) out.formFactors = ['Desktop'];
                    }
                    return Promise.resolve(out);
                  },
                  toJSON: function() {
                    return {
                      brands: desktopBrands,
                      mobile: false,
                      platform: '$DESKTOP_PLATFORM_HINT'
                    };
                  }
                };

                defineGetter(Navigator.prototype, 'userAgentData', uaDataObj);
              } catch (_) {}
            })();
        """.trimIndent()
    }
}
