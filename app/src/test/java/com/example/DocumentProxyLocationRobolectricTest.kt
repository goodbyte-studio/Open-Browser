package com.example

import android.net.http.SslError
import com.example.core.model.BrowserIdentityPreset
import com.example.core.model.BrowserIdentitySelection
import com.example.core.model.DocumentKind
import com.example.core.model.DocumentViewerRequest
import com.example.core.model.LocationPreset
import com.example.core.model.ProxyRelayNode
import com.example.data.preferences.DataStoreSitePreferencesRepository
import com.example.engine.documents.DocxBlock
import com.example.engine.documents.DocxParser
import com.example.engine.geolocation.GeolocationOverrideProvider
import com.example.engine.geolocation.LocationGeocodingService
import com.example.engine.proxy.ProxyRelayService
import com.example.engine.webview.AndroidWebViewEngine
import com.example.ui.location.WebMercatorMath
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DocumentProxyLocationRobolectricTest {

    @Test
    fun documentKindDetection_classifiesPdfDocxLegacyDocAndOther() {
        assertEquals(DocumentKind.PDF, DocumentViewerRequest.detectKind("report.pdf", null))
        assertEquals(DocumentKind.PDF, DocumentViewerRequest.detectKind("file", "application/pdf"))
        assertEquals(DocumentKind.DOCX, DocumentViewerRequest.detectKind("notes.DOCX", null))
        assertEquals(
            DocumentKind.DOCX,
            DocumentViewerRequest.detectKind("notes", DocumentViewerRequest.MIME_DOCX),
        )
        assertEquals(DocumentKind.LEGACY_DOC, DocumentViewerRequest.detectKind("old.doc", null))
        assertEquals(DocumentKind.UNSUPPORTED, DocumentViewerRequest.detectKind("sheet.xlsx", "application/octet-stream"))
    }

    @Test
    fun docxParser_extractsHeadingsBoldBulletsAndTables() {
        val sampleXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p>
                  <w:pPr><w:pStyle w:val="Heading1"/></w:pPr>
                  <w:r><w:t>Project Brief</w:t></w:r>
                </w:p>
                <w:p>
                  <w:r><w:t>Hello </w:t></w:r>
                  <w:r><w:rPr><w:b/></w:rPr><w:t>world</w:t></w:r>
                </w:p>
                <w:p>
                  <w:pPr><w:numPr/></w:pPr>
                  <w:r><w:t>First item</w:t></w:r>
                </w:p>
                <w:tbl>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t>Col A</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>Col B</w:t></w:r></w:p></w:tc>
                  </w:tr>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t>1</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>2</w:t></w:r></w:p></w:tc>
                  </w:tr>
                </w:tbl>
              </w:body>
            </w:document>
        """.trimIndent()

        val zipBytes = buildDocxZipBytes(sampleXml)
        val result = DocxParser.parseStream(ByteArrayInputStream(zipBytes))
        assertTrue(result.isSuccess)
        val doc = result.getOrThrow()
        assertFalse(doc.truncated)
        assertEquals(4, doc.blocks.size)

        val heading = doc.blocks[0] as DocxBlock.Heading
        assertEquals(1, heading.level)
        assertEquals("Project Brief", heading.text)

        val paragraph = doc.blocks[1] as DocxBlock.Paragraph
        assertEquals(2, paragraph.runs.size)
        assertEquals("Hello ", paragraph.runs[0].text)
        assertFalse(paragraph.runs[0].isBold)
        assertEquals("world", paragraph.runs[1].text)
        assertTrue(paragraph.runs[1].isBold)

        val bullet = doc.blocks[2] as DocxBlock.Paragraph
        assertTrue(bullet.isBullet)
        assertEquals("First item", bullet.runs.joinToString("") { it.text })

        val table = doc.blocks[3] as DocxBlock.Table
        assertEquals(listOf(listOf("Col A", "Col B"), listOf("1", "2")), table.rows)
    }

    @Test
    fun docxParser_enforcesDecompressionSizeLimit() {
        val largeXml = "x".repeat(2048)
        val zipBytes = buildDocxZipBytes(largeXml)
        val error = runCatching {
            DocxParser.extractDocumentXml(ByteArrayInputStream(zipBytes), maxBytes = 128)
        }.exceptionOrNull()
        assertNotNull(error)
        assertTrue(error!!.message.orEmpty().contains("limit", ignoreCase = true))
    }

    @Test
    fun proxyRelayService_strictlyFiltersSocks5HttpsAndDeduplicates15Countries() {
        val countries = listOf(
            "US", "DE", "JP", "GB", "CA", "FR", "NL", "SG", "AU", "BR",
            "IN", "SE", "CH", "ES", "IT", "PL", "KR", "MX",
        )
        val jsonEntries = buildString {
            append("""{"proxies":[""")
            countries.forEachIndexed { idx, code ->
                if (idx > 0) append(',')
                // Plain HTTP and SOCKS4 must be strictly rejected
                append(
                    """{"alive":true,"protocol":"http","ip":"10.0.$idx.1","port":8080,"timeout":50,"uptime":99,"ip_data":{"countryCode":"$code","country":"Country $code"}},"""
                )
                append(
                    """{"alive":true,"protocol":"socks4","ip":"10.0.$idx.3","port":1081,"timeout":40,"uptime":99,"ip_data":{"countryCode":"$code","country":"Country $code"}},"""
                )
                // Add one HTTPS and one SOCKS5 per country
                append(
                    """{"alive":true,"protocol":"https","ip":"10.0.$idx.4","port":8443,"timeout":300,"uptime":90,"ip_data":{"countryCode":"$code","country":"Country $code"}},"""
                )
                append(
                    """{"alive":true,"protocol":"socks5","ip":"10.0.$idx.2","port":1080,"timeout":250,"uptime":95,"ip_data":{"countryCode":"$code","country":"Country $code"}}"""
                )
            }
            // Add malformed and dead entries
            append(
                """,{"alive":false,"protocol":"socks5","ip":"1.2.3.4","port":1080,"ip_data":{"countryCode":"ZZ"}},"""
            )
            append(
                """{"alive":true,"protocol":"ftp","ip":"1.2.3.5","port":21,"ip_data":{"countryCode":"US"}},"""
            )
            append(
                """{"alive":true,"protocol":"https","ip":"1.2.3.6","port":99999,"ip_data":{"countryCode":"US"}}"""
            )
            append("]}")
        }

        val parsed = ProxyRelayService.parseProxyScrapeJson(jsonEntries)
        assertEquals(countries.size * 2, parsed.size)
        assertTrue(parsed.all { it.normalizedProtocol in setOf("socks5", "https") })
        assertFalse(parsed.any { it.normalizedProtocol == "http" || it.normalizedProtocol == "socks4" })

        val simulatedVerified = parsed.map {
            it.copy(isReachable = true, verifiedExitIp = "203.0.113.10")
        }
        val top15 = ProxyRelayService.pickTopUniqueCountries(simulatedVerified, maxLocations = 15)
        assertEquals(15, top15.size)
        assertEquals(15, top15.map { it.countryCode }.toSet().size)
        assertTrue(top15.all { it.normalizedProtocol == "socks5" })
        assertTrue(top15.all { it.verifiedExitIp == "203.0.113.10" })

        // Unverified reachable nodes without an exit IP must be excluded
        val unverifiedOnly = parsed.map { it.copy(isReachable = true, verifiedExitIp = null) }
        assertTrue(ProxyRelayService.pickTopUniqueCountries(unverifiedOnly).isEmpty())
    }

    @Test
    fun proxyRelayService_parsesExitIpJsonAndRejectsMalformedOrLoopback() {
        assertEquals("203.0.113.42", ProxyRelayService.parseExitIpJson("""{"ip":"203.0.113.42"}"""))
        assertEquals("2001:db8::1", ProxyRelayService.parseExitIpJson("""{"ip":"2001:db8::1"}"""))
        assertNull(ProxyRelayService.parseExitIpJson("""{"ip":"127.0.0.1"}"""))
        assertNull(ProxyRelayService.parseExitIpJson("""{"ip":"::1"}"""))
        assertNull(ProxyRelayService.parseExitIpJson("""{"ip":"not-an-ip"}"""))
        assertNull(ProxyRelayService.parseExitIpJson("""<html>blocked</html>"""))
        assertNull(ProxyRelayService.parseExitIpJson("""{}"""))
    }

    @Test
    fun locationPresetAndGeolocationScript_validateAndGenerateOverride() {
        assertNull(LocationPreset.validateCoordinates("95.0", "10.0", "10"))
        assertNull(LocationPreset.validateCoordinates("10.0", "-190.0", "10"))
        assertNull(LocationPreset.validateCoordinates("NaN", "10.0", "10"))
        assertNull(LocationPreset.validateCoordinates("10.0", "10.0", "0"))

        val valid = LocationPreset.validateCoordinates("37.4220", "-122.0841", "15")
        assertNotNull(valid)
        val preset = LocationPreset(
            id = "office-1",
            name = "Office",
            latitude = valid!!.first,
            longitude = valid.second,
            accuracyMeters = valid.third,
        )
        val script = GeolocationOverrideProvider.buildOverrideScript(preset)
        assertNotNull(script)
        assertTrue(script!!.contains("37.422"))
        assertTrue(script.contains("-122.0841"))
        assertTrue(script.contains("Geolocation.prototype"))
        assertTrue(script.contains("navigator.permissions.query"))
        assertTrue(script.contains("state: 'granted'"))
        assertTrue(script.contains("toJSON"))
        assertTrue(script.contains("getCurrentPosition"))
        assertTrue(script.contains("watchPosition"))
        assertTrue(script.contains("clearWatch"))

        val badPreset = preset.copy(latitude = Double.NaN)
        assertNull(GeolocationOverrideProvider.buildOverrideScript(badPreset))

        val disableScript = GeolocationOverrideProvider.buildDisableScript()
        assertTrue(disableScript.contains("enabled = false"))
        assertTrue(disableScript.contains("__openBrowserOrigPermQuery"))
        assertTrue(disableScript.contains("protoGet"))
    }

    @Test
    fun nominatimGeocodingParser_parsesPinCodesAddressesAndSkipsInvalid() {
        val sample = """
            [
              {
                "lat": "12.9716",
                "lon": "77.5946",
                "display_name": "560001, Bengaluru, Karnataka, India",
                "address": {
                  "postcode": "560001",
                  "city": "Bengaluru",
                  "state": "Karnataka",
                  "country": "India"
                }
              },
              {
                "lat": "999.0",
                "lon": "10.0",
                "display_name": "Invalid Latitude"
              },
              {
                "lat": "37.7955",
                "lon": "-122.3937",
                "name": "Ferry Building",
                "display_name": "Ferry Building, San Francisco, California, USA",
                "address": {
                  "city": "San Francisco",
                  "state": "California",
                  "country": "USA"
                }
              }
            ]
        """.trimIndent()

        val places = LocationGeocodingService.parseNominatimJson(sample)
        assertEquals(2, places.size)
        assertEquals("560001", places[0].shortName)
        assertEquals(12.9716, places[0].latitude, 0.0001)
        assertEquals(77.5946, places[0].longitude, 0.0001)
        assertTrue(places[0].subtitle.contains("Bengaluru"))

        assertEquals("Ferry Building", places[1].shortName)
        assertTrue(places[1].subtitle.contains("San Francisco"))
        assertTrue(LocationGeocodingService.parseNominatimJson("{}").isEmpty())
    }

    @Test
    fun webMercatorMath_roundTripsCoordinatesAndClampsBounds() {
        val testPoints = listOf(
            28.6139 to 77.2090,
            37.7749 to -122.4194,
            -33.8688 to 151.2093,
            0.0 to 0.0,
        )
        for ((lat, lng) in testPoints) {
            val (wx, wy) = WebMercatorMath.latLngToWorldPx(lat, lng, 13.0)
            val (rtLat, rtLng) = WebMercatorMath.worldPxToLatLng(wx, wy, 13.0)
            assertEquals(lat, rtLat, 0.00001)
            assertEquals(lng, rtLng, 0.00001)
        }
        assertEquals(WebMercatorMath.MAX_LAT, WebMercatorMath.clampLat(95.0), 0.0001)
        assertEquals(-WebMercatorMath.MAX_LAT, WebMercatorMath.clampLat(-95.0), 0.0001)
        assertEquals(-179.0, WebMercatorMath.wrapLng(181.0), 0.0001)
    }

    @Test
    fun dataStore_persistsLocationPresetsAndProxyMetadata() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val repo = DataStoreSitePreferencesRepository(context)

        val office = LocationPreset(
            id = "preset_office",
            name = "Office HQ",
            latitude = 28.6139,
            longitude = 77.2090,
            accuracyMeters = 10f,
        )
        repo.saveLocationPreset(office, makeActive = true)
        repo.setMockLocationEnabled(true)

        val node = ProxyRelayNode(
            id = "socks5://198.51.100.2:1080",
            protocol = "socks5",
            host = "198.51.100.2",
            port = 1080,
            countryCode = "DE",
            countryName = "Germany",
            latencyMs = 142,
            isReachable = true,
        )
        repo.saveCachedProxyNodes(listOf(node))
        repo.setProxyRelayState(enabled = true, node = node)

        val snapshot = repo.preferences.first()
        assertTrue(snapshot.mockLocationEnabled)
        assertEquals("preset_office", snapshot.activeLocationPresetId)
        assertEquals(1, snapshot.locationPresets.size)
        assertEquals("Office HQ", snapshot.locationPresets.first().name)
        assertTrue(snapshot.proxyRelayEnabled)
        assertEquals("DE", snapshot.selectedProxyNode?.countryCode)
        assertEquals(1, snapshot.cachedProxyNodes.size)

        // Deleting active preset cleanly disables mock location override
        repo.deleteLocationPreset("preset_office")
        val afterDelete = repo.preferences.first()
        assertFalse(afterDelete.mockLocationEnabled)
        assertNull(afterDelete.activeLocationPresetId)
        assertTrue(afterDelete.locationPresets.isEmpty())
    }

    @Test
    fun proxyRelayNode_andFailoverQueue_handleHttpConnectAndLowPingFiltering() {
        val tunnelNode = ProxyRelayNode(
            id = "https://198.51.100.10:8080",
            protocol = "https",
            host = "198.51.100.10",
            port = 8080,
            countryCode = "US",
            countryName = "United States",
            latencyMs = 950,
            isReachable = true,
            verifiedExitIp = "198.51.100.10",
            requiresOuterTls = false,
        )
        assertEquals("http://198.51.100.10:8080", tunnelNode.proxyRuleUrl)
        assertEquals("HTTPS Tunnel", tunnelNode.protocolBadge)

        val tlsWrappedNode = tunnelNode.copy(requiresOuterTls = true)
        assertEquals("https://198.51.100.10:8080", tlsWrappedNode.proxyRuleUrl)
        assertEquals("HTTPS", tlsWrappedNode.protocolBadge)

        val socksNode = tunnelNode.copy(
            id = "socks5://198.51.100.11:1080",
            protocol = "socks5",
            host = "198.51.100.11",
            port = 1080,
        )
        assertEquals("socks5://198.51.100.11:1080", socksNode.proxyRuleUrl)

        val slowSameCountry = tunnelNode.copy(
            id = "socks5://198.51.100.20:1080",
            protocol = "socks5",
            latencyMs = 1400,
        )
        val fastSameCountry = tunnelNode.copy(
            id = "socks5://198.51.100.21:1080",
            protocol = "socks5",
            latencyMs = 320,
        )
        val fastOtherCountry = tunnelNode.copy(
            id = "socks5://203.0.113.30:1080",
            protocol = "socks5",
            countryCode = "DE",
            countryName = "Germany",
            latencyMs = 150,
        )
        val queue = ProxyRelayService.buildFailoverQueue(
            primary = tunnelNode,
            backups = listOf(fastOtherCountry, slowSameCountry, fastSameCountry),
            maxAttempts = 3,
        )
        assertEquals(
            listOf(tunnelNode.id, fastSameCountry.id, slowSameCountry.id),
            queue.map { it.id },
        )

        val highPingUs = tunnelNode.copy(
            id = "socks5://198.51.100.50:1080",
            protocol = "socks5",
            latencyMs = 2600,
        )
        val picked = ProxyRelayService.pickTopUniqueCountries(
            checkedNodes = listOf(highPingUs, fastOtherCountry),
            maxLocations = 15,
            maxPreferredPingMs = 1800,
        )
        assertEquals(listOf(fastOtherCountry.id), picked.map { it.id })
    }

    @Test
    fun locationPresetAndGeocoding_preserveCountryCodeAndActivateAtomically() = runBlocking {
        val nominatimJson = """
            [
              {
                "lat": "28.6139",
                "lon": "77.2090",
                "display_name": "New Delhi, Delhi, India",
                "address": {
                  "city": "New Delhi",
                  "state": "Delhi",
                  "country": "India",
                  "country_code": "in"
                }
              }
            ]
        """.trimIndent()
        val parsedPlaces = LocationGeocodingService.parseNominatimJson(nominatimJson)
        assertEquals(1, parsedPlaces.size)
        assertEquals("IN", parsedPlaces[0].countryCode)

        val preset = LocationPreset(
            id = "preset_delhi",
            name = "New Delhi",
            latitude = 28.6139,
            longitude = 77.2090,
            accuracyMeters = 10f,
            countryCode = "in",
        )
        assertEquals("IN", preset.normalizedCountryCode)

        val context = RuntimeEnvironment.getApplication()
        val repo = DataStoreSitePreferencesRepository(context)
        repo.setMockLocationEnabled(false)
        repo.saveLocationPreset(preset, makeActive = true, autoEnable = true)
        val afterAutoEnable = repo.preferences.first()
        assertTrue(afterAutoEnable.mockLocationEnabled)
        assertEquals("preset_delhi", afterAutoEnable.activeLocationPresetId)
        assertEquals("IN", afterAutoEnable.locationPresets.first { it.id == "preset_delhi" }.normalizedCountryCode)

        repo.setMockLocationEnabled(false)
        repo.activateLocationPreset("preset_delhi")
        val afterActivate = repo.preferences.first()
        assertTrue(afterActivate.mockLocationEnabled)
        assertEquals("preset_delhi", afterActivate.activeLocationPresetId)
    }

    @Test
    fun sslErrorHelpers_filterSubresourcesAndDescribeUntrustedAuthority() {
        assertTrue(
            AndroidWebViewEngine.isMainFrameSslError(
                failingUrl = "https://example.com/",
                mainFrameUrl = "https://example.com",
            )
        )
        assertTrue(
            AndroidWebViewEngine.isMainFrameSslError(
                failingUrl = "https://example.com/login?next=1",
                mainFrameUrl = "https://example.com/login",
            )
        )
        assertFalse(
            AndroidWebViewEngine.isMainFrameSslError(
                failingUrl = "https://ads.thirdparty.example/tracker.js",
                mainFrameUrl = "https://example.com/",
            )
        )
        assertFalse(
            AndroidWebViewEngine.isMainFrameSslError(
                failingUrl = "https://example.com/assets/logo.png",
                mainFrameUrl = "https://example.com/home",
            )
        )
        assertTrue(
            AndroidWebViewEngine.describeSslError(SslError.SSL_UNTRUSTED)
                .contains("ERR_CERT_AUTHORITY_INVALID")
        )
        assertTrue(
            AndroidWebViewEngine.describeSslError(SslError.SSL_EXPIRED)
                .contains("ERR_CERT_DATE_INVALID")
        )
        assertTrue(
            AndroidWebViewEngine.describeSslError(SslError.SSL_DATE_INVALID)
                .contains("ERR_CERT_DATE_INVALID")
        )
    }

    @Test
    fun dataStore_persistsTrackerBlockingDefaultsAndPerHostOverrides() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val repo = DataStoreSitePreferencesRepository(context)

        // Default is enabled
        val initial = repo.preferences.first()
        assertTrue(initial.trackerBlockingEnabled)
        assertTrue(initial.resolveTrackerBlockingForHost("portal.example.com"))
        assertFalse(initial.isTrackerHostOverridden("portal.example.com"))

        // Override single host to false while keeping global default true
        repo.setTrackerHostOverride("portal.example.com", false)
        val afterHostDisable = repo.preferences.first()
        assertFalse(afterHostDisable.resolveTrackerBlockingForHost("portal.example.com"))
        assertTrue(afterHostDisable.isTrackerHostOverridden("portal.example.com"))
        assertTrue(afterHostDisable.resolveTrackerBlockingForHost("other.example.com"))

        // Changing global default respects existing host override
        repo.setTrackerBlockingDefault(false)
        repo.setTrackerHostOverride("bank.example.com", true)
        val mixed = repo.preferences.first()
        assertFalse(mixed.trackerBlockingEnabled)
        assertFalse(mixed.resolveTrackerBlockingForHost("other.example.com"))
        assertTrue(mixed.resolveTrackerBlockingForHost("bank.example.com"))

        // clearAllOverrides resets both desktop and tracker per-host overrides
        repo.clearAllOverrides()
        val cleared = repo.preferences.first()
        assertTrue(cleared.trackerHostOverrides.isEmpty())
        assertFalse(cleared.isTrackerHostOverridden("bank.example.com"))
    }

    @Test
    fun manualProxyValidation_multiSourceGeoNodeParsingAndDeduplication() {
        val invalidHost = ProxyRelayNode.validateManualInput("socks5", "bad host!", "1080")
        assertTrue(invalidHost is ProxyRelayNode.Companion.ManualValidationResult.Invalid)

        val invalidPort = ProxyRelayNode.validateManualInput("https", "proxy.example.com", "70000")
        assertTrue(invalidPort is ProxyRelayNode.Companion.ManualValidationResult.Invalid)

        val invalidAuth = ProxyRelayNode.validateManualInput(
            protocol = "socks5",
            rawHost = "proxy.example.com",
            rawPort = "1080",
            rawPassword = "secret-only-no-user",
        )
        assertTrue(invalidAuth is ProxyRelayNode.Companion.ManualValidationResult.Invalid)

        val valid = ProxyRelayNode.validateManualInput(
            protocol = "socks5",
            rawHost = "2001:db8::5",
            rawPort = "1080",
            rawLabel = "Home Wire",
            rawUsername = "alice",
            rawPassword = "pw",
        ) as ProxyRelayNode.Companion.ManualValidationResult.Valid
        assertEquals("Home Wire", valid.node.displayTitle)
        assertEquals("socks5://[2001:db8::5]:1080", valid.node.proxyRuleUrl)
        assertTrue(valid.node.isCustom)
        assertTrue(valid.node.hasCredentials)

        // Ensure logs/non-credential exports strip username/password while retaining config serialization when requested
        val redactedJson = valid.node.toJsonObject(includeCredentials = false)
        assertFalse(redactedJson.has("username"))
        assertFalse(redactedJson.has("password"))

        val geoJson = """
            {
              "data": [
                {"ip":"198.51.100.40","port":"1080","protocols":["socks5"],"country":"SG","latency":210,"upTime":99.5},
                {"ip":"198.51.100.41","port":"80","protocols":["http"],"country":"SG","latency":90}
              ]
            }
        """.trimIndent()
        val geoNodes = ProxyRelayService.parseGeoNodeJson(geoJson)
        assertEquals(1, geoNodes.size)
        assertEquals("SG", geoNodes.first().countryCode)
        assertEquals("socks5", geoNodes.first().normalizedProtocol)

        val merged = ProxyRelayService.mergeUniqueNodes(
            geoNodes + listOf(
                geoNodes.first().copy(latencyMs = 150),
                valid.node.copy(protocol = "https", host = "198.51.100.55", port = 443, countryCode = "JP", isCustom = false),
            ),
        )
        assertEquals(2, merged.size)
        assertEquals(150, merged.first { it.host == "198.51.100.40" }.latencyMs)
    }

    @Test
    fun dataStore_persistsCustomProxyServersAndMultiOsHostIdentityOverrides() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val repo = DataStoreSitePreferencesRepository(context)

        val customServer = (ProxyRelayNode.validateManualInput(
            protocol = "https",
            rawHost = "edge.example.net",
            rawPort = "8443",
            rawLabel = "Fast Edge",
            rawUsername = "u1",
            rawPassword = "p1",
        ) as ProxyRelayNode.Companion.ManualValidationResult.Valid).node
        repo.saveCustomProxyNode(customServer)

        val macOverride = BrowserIdentitySelection(preset = BrowserIdentityPreset.MACOS)
        val iphoneOverride = BrowserIdentitySelection(preset = BrowserIdentityPreset.IPHONE)
        repo.setDefaultIdentity(BrowserIdentitySelection(preset = BrowserIdentityPreset.LINUX))
        repo.setHostIdentityOverride("work.example.com", macOverride)
        repo.setHostIdentityOverride("mobile.example.com", iphoneOverride)

        val snap = repo.preferences.first()
        assertEquals(1, snap.customProxyNodes.size)
        assertEquals("Fast Edge", snap.customProxyNodes.first().displayTitle)
        assertEquals("u1", snap.customProxyNodes.first().username)
        assertEquals(BrowserIdentityPreset.LINUX, snap.defaultIdentitySelection.preset)
        assertEquals(BrowserIdentityPreset.MACOS, snap.resolveIdentityForHost("WORK.example.com").preset)
        assertEquals(BrowserIdentityPreset.IPHONE, snap.resolveIdentityForHost("mobile.example.com").preset)

        repo.deleteCustomProxyNode(customServer.id)
        repo.clearAllOverrides()
        val cleared = repo.preferences.first()
        assertTrue(cleared.customProxyNodes.isEmpty())
        assertTrue(cleared.hostIdentityOverrides.isEmpty())
        assertEquals(BrowserIdentityPreset.LINUX, cleared.resolveIdentityForHost("work.example.com").preset)
    }

    private fun buildDocxZipBytes(xmlContent: String): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zip ->
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(xmlContent.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return bos.toByteArray()
    }
}
