package com.example.engine.proxy

import android.os.SystemClock
import com.example.core.model.ProxyRelayNode
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class ProxyFetchResult(
    val nodes: List<ProxyRelayNode>,
    val totalParsed: Int,
    val checkedCount: Int,
)

data class ExitIpProbeResult(
    val exitIp: String,
    val latencyMs: Int,
    val requiresOuterTls: Boolean = false,
)

data class ProxyFailoverResult(
    val node: ProxyRelayNode,
    val failedOverFrom: ProxyRelayNode? = null,
    val attemptsCount: Int = 1,
)

/**
 * Fetches live public SOCKS5 and HTTPS-tunnel proxy relays from ProxyScrape v4 over direct HTTPS,
 * strictly discards HTTP/SOCKS4 relays, filters high-latency nodes, and verifies every candidate
 * end-to-end with a real strict-TLS HTTPS handshake and exit-IP check (no SSL bypass).
 */
object ProxyRelayService {
    const val MAX_LOCATIONS = 15
    const val MAX_PREFERRED_PING_MS = 1_800
    private const val FEED_URL_FAST =
        "https://api.proxyscrape.com/v4/free-proxy-list/get?request=display_proxies&proxy_format=protocolipport&format=json&timeout=1000&protocol=socks5,https"
    private const val FEED_URL_FALLBACK =
        "https://api.proxyscrape.com/v4/free-proxy-list/get?request=display_proxies&proxy_format=protocolipport&format=json&timeout=2500&protocol=socks5,https"
    private const val FEED_URL_GEONODE =
        "https://proxylist.geonode.com/api/proxy-list?limit=120&page=1&sort_by=lastChecked&sort_type=desc&protocols=socks5%2Chttps"
    private const val PROBE_PRIMARY_HOST = "api.ipify.org"
    private const val PROBE_FALLBACK_HOST = "api64.ipify.org"
    private const val PROBE_PATH = "/?format=json"
    private const val CONNECT_TIMEOUT_MS = 4_000
    private const val READ_TIMEOUT_MS = 5_500
    private const val PROBE_TIMEOUT_MS = 2_000
    private const val BATCH_SIZE = 24
    private const val MAX_COUNTRIES_TO_SCAN = 50
    private const val PER_COUNTRY_LIMIT = 4
    private const val MAX_FAILOVER_ATTEMPTS = 5

    private val IPV4_REGEX = Regex("""^(25[0-5]|2[0-4]\d|1?\d?\d)(\.(25[0-5]|2[0-4]\d|1?\d?\d)){3}$""")
    private val IPV6_REGEX = Regex("""^[0-9a-fA-F:]+$""")

    suspend fun fetchLiveLocations(
        maxLocations: Int = MAX_LOCATIONS,
    ): Result<ProxyFetchResult> = withContext(Dispatchers.IO) {
        runCatching {
            val (fastNodes, standardNodes, geoNodes) = coroutineScope {
                val fastJob = async(Dispatchers.IO) {
                    runCatching { parseProxyScrapeJson(downloadDirectJson(FEED_URL_FAST)) }.getOrDefault(emptyList())
                }
                val standardJob = async(Dispatchers.IO) {
                    runCatching { parseProxyScrapeJson(downloadDirectJson(FEED_URL_FALLBACK)) }.getOrDefault(emptyList())
                }
                val geoJob = async(Dispatchers.IO) {
                    runCatching { parseGeoNodeJson(downloadDirectJson(FEED_URL_GEONODE)) }.getOrDefault(emptyList())
                }
                Triple(fastJob.await(), standardJob.await(), geoJob.await())
            }

            val parsedAll = mergeUniqueNodes(fastNodes + geoNodes + standardNodes)

            if (parsedAll.isEmpty()) {
                error("Public relay feeds returned no SOCKS5 or HTTPS relays right now.")
            }

            val candidates = selectCandidatesForVerification(
                allNodes = parsedAll,
                maxCountries = MAX_COUNTRIES_TO_SCAN,
                perCountryLimit = PER_COUNTRY_LIMIT,
            )

            val verified = mutableListOf<ProxyRelayNode>()
            val verifiedCountries = mutableSetOf<String>()
            var checkedCount = 0

            val batches = candidates.chunked(BATCH_SIZE)
            for (batch in batches) {
                if (verifiedCountries.size >= maxLocations) break
                val pendingInBatch = batch.filter { it.countryCode !in verifiedCountries }
                if (pendingInBatch.isEmpty()) continue

                val batchResults = coroutineScope {
                    pendingInBatch.map { node ->
                        async(Dispatchers.IO) {
                            val probe = verifyNodeHttpsExitIp(node)
                            if (probe != null) {
                                node.copy(
                                    latencyMs = probe.latencyMs,
                                    isReachable = true,
                                    verifiedExitIp = probe.exitIp,
                                    requiresOuterTls = probe.requiresOuterTls,
                                )
                            } else {
                                node.copy(
                                    latencyMs = null,
                                    isReachable = false,
                                    verifiedExitIp = null,
                                )
                            }
                        }
                    }.awaitAll()
                }
                checkedCount += batchResults.size
                for (result in batchResults) {
                    if (result.isReachable && !result.verifiedExitIp.isNullOrBlank()) {
                        verified.add(result)
                        verifiedCountries.add(result.countryCode)
                    }
                }
            }

            val topLocations = pickTopUniqueCountries(
                checkedNodes = verified,
                maxLocations = maxLocations,
                maxPreferredPingMs = MAX_PREFERRED_PING_MS,
            )
            if (topLocations.isEmpty()) {
                error("No fetched SOCKS5/HTTPS relays passed live low-latency HTTPS verification on your network.")
            }

            ProxyFetchResult(
                nodes = topLocations,
                totalParsed = parsedAll.size,
                checkedCount = checkedCount,
            )
        }
    }

    /**
     * Re-verifies a single SOCKS5/HTTPS relay with a real end-to-end HTTPS + exit-IP check
     * before applying it to WebView's ProxyController.
     */
    suspend fun verifySingleNode(node: ProxyRelayNode): Result<ProxyRelayNode> =
        withContext(Dispatchers.IO) {
            if (!node.isStrictSecureProtocol) {
                return@withContext Result.failure(
                    IllegalArgumentException("Only SOCKS5 and HTTPS relays are permitted.")
                )
            }
            val probe = verifyNodeHttpsExitIp(node)
                ?: return@withContext Result.failure(
                    IllegalStateException(
                        "${node.displayTitle} (${node.protocolBadge}) failed live HTTPS & exit-IP verification. Staying on Direct connection."
                    )
                )
            Result.success(
                node.copy(
                    latencyMs = probe.latencyMs,
                    isReachable = true,
                    verifiedExitIp = probe.exitIp,
                    requiresOuterTls = probe.requiresOuterTls,
                )
            )
        }

    /**
     * Verifies [primaryNode] and, if it drops or times out, automatically fails over through
     * the fastest backup relays in [backupCandidates] (same country first when available).
     */
    suspend fun verifyWithAutoFailover(
        primaryNode: ProxyRelayNode,
        backupCandidates: List<ProxyRelayNode>,
    ): Result<ProxyFailoverResult> = withContext(Dispatchers.IO) {
        val orderedQueue = buildFailoverQueue(
            primary = primaryNode,
            backups = backupCandidates,
            maxAttempts = MAX_FAILOVER_ATTEMPTS,
        )
        if (orderedQueue.isEmpty()) {
            return@withContext Result.failure(
                IllegalArgumentException("Only SOCKS5 and HTTPS relays are permitted.")
            )
        }

        var attempts = 0
        for (candidate in orderedQueue) {
            attempts++
            val probe = verifyNodeHttpsExitIp(candidate)
            if (probe != null) {
                val verified = candidate.copy(
                    latencyMs = probe.latencyMs,
                    isReachable = true,
                    verifiedExitIp = probe.exitIp,
                    requiresOuterTls = probe.requiresOuterTls,
                )
                return@withContext Result.success(
                    ProxyFailoverResult(
                        node = verified,
                        failedOverFrom = if (candidate.id != primaryNode.id) primaryNode else null,
                        attemptsCount = attempts,
                    )
                )
            }
        }
        Result.failure(
            IllegalStateException(
                "Tried $attempts verified relay(s) starting with ${primaryNode.displayTitle}, but none answered HTTPS cleanly right now."
            )
        )
    }

    internal fun buildFailoverQueue(
        primary: ProxyRelayNode,
        backups: List<ProxyRelayNode>,
        maxAttempts: Int = MAX_FAILOVER_ATTEMPTS,
    ): List<ProxyRelayNode> {
        val queue = mutableListOf<ProxyRelayNode>()
        if (primary.isStrictSecureProtocol) {
            queue.add(primary)
        }
        if (primary.isCustom) {
            // Do not silently route a manual/private server onto unrelated public relays
            return queue
        }
        val sortedBackups = backups
            .filter { it.isStrictSecureProtocol && !it.isCustom && it.id != primary.id }
            .sortedWith(
                compareByDescending<ProxyRelayNode> { it.countryCode == primary.countryCode }
                    .thenBy { it.latencyMs ?: Int.MAX_VALUE }
                    .thenBy { protocolRank(it.normalizedProtocol) }
            )
        for (candidate in sortedBackups) {
            if (queue.size >= maxAttempts) break
            queue.add(candidate)
        }
        return queue
    }

    /**
     * Fetches the fastest live relay matching a specific ISO-2 country code (used by Mock Location
     * Country IP Sync when not already present in the cached list).
     */
    suspend fun fetchBestForCountry(countryCode: String): Result<ProxyRelayNode> =
        withContext(Dispatchers.IO) {
            val targetIso = countryCode.trim().uppercase(Locale.US)
            if (targetIso.length != 2) {
                return@withContext Result.failure(IllegalArgumentException("Invalid country code."))
            }
            val (scrapeNodes, geoNodes) = coroutineScope {
                val sJob = async(Dispatchers.IO) {
                    runCatching {
                        parseProxyScrapeJson(downloadDirectJson("$FEED_URL_FALLBACK&country=$targetIso"))
                    }.getOrDefault(emptyList())
                }
                val gJob = async(Dispatchers.IO) {
                    runCatching {
                        parseGeoNodeJson(
                            downloadDirectJson(
                                "https://proxylist.geonode.com/api/proxy-list?limit=40&page=1&sort_by=lastChecked&sort_type=desc&protocols=socks5%2Chttps&country=$targetIso"
                            )
                        )
                    }.getOrDefault(emptyList())
                }
                sJob.await() to gJob.await()
            }
            val candidates = mergeUniqueNodes(scrapeNodes + geoNodes)
                .filter { it.countryCode == targetIso && it.isStrictSecureProtocol }
                .sortedWith(
                    compareBy<ProxyRelayNode> { it.latencyMs ?: Int.MAX_VALUE }
                        .thenBy { protocolRank(it.normalizedProtocol) }
                )
                .take(12)
            if (candidates.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("No live SOCKS5/HTTPS relays found for ${ProxyRelayNode.resolveCountryName(targetIso)} right now.")
                )
            }
            val verified = coroutineScope {
                candidates.map { node ->
                    async(Dispatchers.IO) {
                        val probe = verifyNodeHttpsExitIp(node)
                        probe?.let {
                            node.copy(
                                latencyMs = it.latencyMs,
                                isReachable = true,
                                verifiedExitIp = it.exitIp,
                                requiresOuterTls = it.requiresOuterTls,
                            )
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            val best = verified.minByOrNull { it.latencyMs ?: Int.MAX_VALUE }
                ?: return@withContext Result.failure(
                    IllegalStateException("No ${ProxyRelayNode.resolveCountryName(targetIso)} relay passed live HTTPS verification.")
                )
            Result.success(best)
        }

    internal fun mergeUniqueNodes(nodes: List<ProxyRelayNode>): List<ProxyRelayNode> {
        val byEndpoint = linkedMapOf<String, ProxyRelayNode>()
        for (node in nodes) {
            if (!node.isStrictSecureProtocol) continue
            val key = "${node.normalizedProtocol}://${node.host}:${node.port}"
            val existing = byEndpoint[key]
            if (existing == null) {
                byEndpoint[key] = node
            } else {
                val existingPing = existing.latencyMs ?: Int.MAX_VALUE
                val newPing = node.latencyMs ?: Int.MAX_VALUE
                if (newPing < existingPing) {
                    byEndpoint[key] = node
                }
            }
        }
        return byEndpoint.values.toList()
    }

    private fun downloadDirectJson(urlString: String): String {
        val url = URL(urlString)
        val conn = (url.openConnection(Proxy.NO_PROXY) as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "OpenBrowserAndroid/1.0")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                error("Public relay feed returned HTTP $code.")
            }
            return BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use {
                it.readText()
            }
        } finally {
            conn.disconnect()
        }
    }

    internal fun parseProxyScrapeJson(rawJson: String): List<ProxyRelayNode> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return emptyList()
        val proxiesArray: JSONArray = when {
            trimmed.startsWith("{") -> {
                val root = JSONObject(trimmed)
                root.optJSONArray("proxies") ?: return emptyList()
            }
            trimmed.startsWith("[") -> JSONArray(trimmed)
            else -> return emptyList()
        }

        val seenKeys = mutableSetOf<String>()
        val results = mutableListOf<ProxyRelayNode>()

        for (i in 0 until proxiesArray.length()) {
            val obj = proxiesArray.optJSONObject(i) ?: continue
            val isAlive = if (obj.has("alive")) obj.optBoolean("alive", true) else true
            if (!isAlive) continue

            val ip = obj.optString("ip").trim().ifEmpty {
                obj.optString("host").trim()
            }
            val port = obj.optInt("port", -1)
            if (ip.isEmpty() || port !in 1..65535) continue

            // Strictly allow SOCKS5 and HTTPS relays only
            val protocol = obj.optString("protocol").trim().lowercase(Locale.US)
            if (protocol !in ProxyRelayNode.STRICT_PROTOCOLS) continue

            val ipData = obj.optJSONObject("ip_data")
            val countryCode = ipData?.optString("countryCode")?.trim()?.uppercase(Locale.US)
                ?.takeIf { it.length == 2 }
                ?: obj.optString("country").trim().uppercase(Locale.US).takeIf { it.length == 2 }
                ?: continue
            val countryName = ipData?.optString("country")?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: ProxyRelayNode.resolveCountryName(countryCode)

            val dedupeKey = "$protocol://$ip:$port"
            if (!seenKeys.add(dedupeKey)) continue

            val reportedTimeout = obj.optDouble("timeout", Double.NaN)
                .takeIf { it.isFinite() && it > 0.0 }
                ?.toInt()
            val uptime = obj.optDouble("uptime", Double.NaN)
                .takeIf { it.isFinite() }

            results.add(
                ProxyRelayNode(
                    id = dedupeKey,
                    protocol = protocol,
                    host = ip,
                    port = port,
                    countryCode = countryCode,
                    countryName = countryName,
                    latencyMs = reportedTimeout,
                    isReachable = false,
                    uptimePercent = uptime,
                    verifiedExitIp = null,
                )
            )
        }
        return results
    }

    internal fun parseGeoNodeJson(rawJson: String): List<ProxyRelayNode> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("{")) return emptyList()
        val root = runCatching { JSONObject(trimmed) }.getOrNull() ?: return emptyList()
        val dataArray = root.optJSONArray("data") ?: return emptyList()

        val seenKeys = mutableSetOf<String>()
        val results = mutableListOf<ProxyRelayNode>()

        for (i in 0 until dataArray.length()) {
            val obj = dataArray.optJSONObject(i) ?: continue
            val ip = obj.optString("ip").trim()
            val port = obj.optString("port").trim().toIntOrNull() ?: obj.optInt("port", -1)
            if (ip.isEmpty() || port !in 1..65535) continue

            val countryCode = obj.optString("country").trim().uppercase(Locale.US)
            if (countryCode.length != 2) continue

            val protosArr = obj.optJSONArray("protocols") ?: continue
            val validProtos = buildList {
                for (p in 0 until protosArr.length()) {
                    val proto = protosArr.optString(p).trim().lowercase(Locale.US)
                    if (proto in ProxyRelayNode.STRICT_PROTOCOLS) add(proto)
                }
            }
            val chosenProto = validProtos.minByOrNull { protocolRank(it) } ?: continue
            val dedupeKey = "$chosenProto://$ip:$port"
            if (!seenKeys.add(dedupeKey)) continue

            val latency = obj.optDouble("latency", Double.NaN)
                .takeIf { it.isFinite() && it > 0.0 }
                ?.toInt()
            val uptime = obj.optDouble("upTime", Double.NaN)
                .takeIf { it.isFinite() }

            results.add(
                ProxyRelayNode(
                    id = dedupeKey,
                    protocol = chosenProto,
                    host = ip,
                    port = port,
                    countryCode = countryCode,
                    countryName = ProxyRelayNode.resolveCountryName(countryCode),
                    latencyMs = latency,
                    isReachable = false,
                    uptimePercent = uptime,
                    verifiedExitIp = null,
                )
            )
        }
        return results
    }

    internal fun selectCandidatesForVerification(
        allNodes: List<ProxyRelayNode>,
        maxCountries: Int = MAX_COUNTRIES_TO_SCAN,
        perCountryLimit: Int = PER_COUNTRY_LIMIT,
    ): List<ProxyRelayNode> {
        val sorted = allNodes
            .filter { it.isStrictSecureProtocol }
            .sortedWith(
                compareBy<ProxyRelayNode> { it.latencyMs ?: Int.MAX_VALUE }
                    .thenBy { protocolRank(it.normalizedProtocol) }
                    .thenByDescending { it.uptimePercent ?: -1.0 }
            )
        val grouped = linkedMapOf<String, MutableList<ProxyRelayNode>>()
        for (node in sorted) {
            val bucket = grouped[node.countryCode]
            if (bucket == null) {
                if (grouped.size >= maxCountries) continue
                grouped[node.countryCode] = mutableListOf(node)
            } else if (bucket.size < perCountryLimit) {
                bucket.add(node)
            }
        }
        // Round-robin across countries so early parallel batches cover diverse countries immediately
        val interleaved = mutableListOf<ProxyRelayNode>()
        var round = 0
        while (true) {
            var added = false
            for (bucket in grouped.values) {
                if (round < bucket.size) {
                    interleaved.add(bucket[round])
                    added = true
                }
            }
            if (!added) break
            round++
        }
        return interleaved
    }

    internal fun pickTopUniqueCountries(
        checkedNodes: List<ProxyRelayNode>,
        maxLocations: Int = MAX_LOCATIONS,
        maxPreferredPingMs: Int = MAX_PREFERRED_PING_MS,
    ): List<ProxyRelayNode> {
        val reachableAll = checkedNodes
            .filter {
                it.isStrictSecureProtocol &&
                    it.isReachable &&
                    it.latencyMs != null &&
                    !it.verifiedExitIp.isNullOrBlank()
            }
        val lowLatencyPool = reachableAll.filter { (it.latencyMs ?: Int.MAX_VALUE) <= maxPreferredPingMs }
        val reachable = (if (lowLatencyPool.isNotEmpty()) lowLatencyPool else reachableAll)
            .sortedWith(
                compareBy<ProxyRelayNode> { it.latencyMs ?: Int.MAX_VALUE }
                    .thenBy { protocolRank(it.normalizedProtocol) }
            )
        val chosen = linkedMapOf<String, ProxyRelayNode>()
        for (node in reachable) {
            val existing = chosen[node.countryCode]
            if (existing == null) {
                if (chosen.size >= maxLocations) break
                chosen[node.countryCode] = node
            } else {
                val existingPing = existing.latencyMs ?: Int.MAX_VALUE
                val nextPing = node.latencyMs ?: Int.MAX_VALUE
                if (nextPing < existingPing ||
                    (nextPing == existingPing &&
                        protocolRank(node.normalizedProtocol) < protocolRank(existing.normalizedProtocol))
                ) {
                    chosen[node.countryCode] = node
                }
            }
        }
        return chosen.values.sortedBy { it.latencyMs ?: Int.MAX_VALUE }.take(maxLocations)
    }

    internal fun protocolRank(protocol: String): Int = when (protocol.lowercase(Locale.US)) {
        "socks5" -> 0
        "https" -> 1
        else -> 99
    }

    internal fun parseExitIpJson(rawJson: String): String? {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("{")) return null
        val ip = runCatching {
            JSONObject(trimmed).optString("ip").trim()
        }.getOrNull().orEmpty()
        return ip.takeIf { isValidPublicIpLiteral(it) }
    }

    internal fun isValidPublicIpLiteral(value: String): Boolean {
        val clean = value.trim()
        if (clean.isEmpty() || clean.length > 45) return false
        val isV4 = IPV4_REGEX.matches(clean)
        val isV6 = clean.contains(':') && IPV6_REGEX.matches(clean) &&
            runCatching { InetAddress.getByName(clean) }.isSuccess
        if (!isV4 && !isV6) return false
        val lower = clean.lowercase(Locale.US)
        if (lower == "127.0.0.1" || lower == "0.0.0.0" || lower == "::1" || lower == "::") return false
        return true
    }

    private fun verifyNodeHttpsExitIp(node: ProxyRelayNode): ExitIpProbeResult? {
        if (!node.isStrictSecureProtocol) return null
        val targets = listOf(PROBE_PRIMARY_HOST, PROBE_FALLBACK_HOST)
        for (targetHost in targets) {
            val result = when (node.normalizedProtocol) {
                "socks5" -> probeSocks5Https(node, targetHost)
                "https" -> {
                    // ProxyScrape "https" relays are almost always plain-TCP HTTP CONNECT tunnels
                    // carrying end-to-end encrypted HTTPS. Probe plain CONNECT first, then outer TLS.
                    probeHttpConnectTunnel(node, targetHost, useOuterTls = false)
                        ?: probeHttpConnectTunnel(node, targetHost, useOuterTls = true)
                }
                else -> null
            }
            if (result != null) return result
        }
        return null
    }

    private fun probeSocks5Https(
        node: ProxyRelayNode,
        targetHost: String,
    ): ExitIpProbeResult? {
        val start = SystemClock.elapsedRealtime()
        var conn: HttpsURLConnection? = null
        if (node.hasCredentials) {
            WebViewProxyManager.registerProbeCredentials(node)
        }
        return try {
            val proxy = Proxy(
                Proxy.Type.SOCKS,
                InetSocketAddress.createUnresolved(node.host, node.port),
            )
            val url = URL("https://$targetHost$PROBE_PATH")
            conn = (url.openConnection(proxy) as HttpsURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = PROBE_TIMEOUT_MS
                readTimeout = PROBE_TIMEOUT_MS
                useCaches = false
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Connection", "close")
                setRequestProperty("User-Agent", "OpenBrowserAndroid/1.0")
            }
            val code = conn.responseCode
            if (code !in 200..299) return null
            val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use {
                it.readText()
            }
            val exitIp = parseExitIpJson(body) ?: return null
            val latency = (SystemClock.elapsedRealtime() - start).toInt().coerceAtLeast(1)
            ExitIpProbeResult(exitIp = exitIp, latencyMs = latency, requiresOuterTls = false)
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
            if (node.hasCredentials) {
                WebViewProxyManager.clearProbeCredentials(node)
            }
        }
    }

    private fun probeHttpConnectTunnel(
        node: ProxyRelayNode,
        targetHost: String,
        useOuterTls: Boolean,
    ): ExitIpProbeResult? {
        val start = SystemClock.elapsedRealtime()
        val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
        return try {
            Socket().use { rawSocket ->
                rawSocket.soTimeout = PROBE_TIMEOUT_MS
                rawSocket.connect(InetSocketAddress(node.host, node.port), PROBE_TIMEOUT_MS)

                val tunnelSocket: Socket = if (useOuterTls) {
                    (sslFactory.createSocket(rawSocket, node.host, node.port, true) as SSLSocket).also { tls ->
                        tls.soTimeout = PROBE_TIMEOUT_MS
                        verifyHostnameStrict(tls, node.host)
                        tls.startHandshake()
                    }
                } else {
                    rawSocket
                }

                try {
                    val out = tunnelSocket.outputStream
                    val authHeader = buildProxyBasicAuthHeader(node.username, node.password)
                    val connectReq = buildString {
                        append("CONNECT ").append(targetHost).append(":443 HTTP/1.1\r\n")
                        append("Host: ").append(targetHost).append(":443\r\n")
                        if (authHeader != null) {
                            append("Proxy-Authorization: Basic ").append(authHeader).append("\r\n")
                        }
                        append("User-Agent: OpenBrowserAndroid/1.0\r\n")
                        append("Connection: keep-alive\r\n\r\n")
                    }
                    out.write(connectReq.toByteArray(Charsets.US_ASCII))
                    out.flush()

                    val proxyIn = BufferedInputStream(tunnelSocket.inputStream)
                    val statusLine = readAsciiLine(proxyIn) ?: return null
                    if (!statusLine.startsWith("HTTP/1.1 200") && !statusLine.startsWith("HTTP/1.0 200")) {
                        return null
                    }
                    // Consume CONNECT response headers up to blank line
                    var headerCount = 0
                    while (headerCount++ < 64) {
                        val line = readAsciiLine(proxyIn) ?: return null
                        if (line.isEmpty()) break
                    }

                    // Inner strict TLS session to api.ipify.org inside the CONNECT tunnel
                    (sslFactory.createSocket(tunnelSocket, targetHost, 443, false) as SSLSocket).use { targetTls ->
                        targetTls.soTimeout = PROBE_TIMEOUT_MS
                        verifyHostnameStrict(targetTls, targetHost)
                        targetTls.startHandshake()

                        val httpGet = buildString {
                            append("GET ").append(PROBE_PATH).append(" HTTP/1.1\r\n")
                            append("Host: ").append(targetHost).append("\r\n")
                            append("Accept: application/json\r\n")
                            append("User-Agent: OpenBrowserAndroid/1.0\r\n")
                            append("Connection: close\r\n\r\n")
                        }
                        targetTls.outputStream.write(httpGet.toByteArray(Charsets.US_ASCII))
                        targetTls.outputStream.flush()

                        val responseText = BufferedReader(
                            InputStreamReader(targetTls.inputStream, Charsets.UTF_8)
                        ).use { reader ->
                            val sb = StringBuilder()
                            val buf = CharArray(1024)
                            while (sb.length < 8192) {
                                val read = reader.read(buf)
                                if (read <= 0) break
                                sb.append(buf, 0, read)
                            }
                            sb.toString()
                        }
                        val headerBodySplit = responseText.indexOf("\r\n\r\n")
                        if (headerBodySplit < 0) return null
                        val headerPart = responseText.substring(0, headerBodySplit)
                        if (!headerPart.startsWith("HTTP/1.1 200") && !headerPart.startsWith("HTTP/1.0 200")) {
                            return null
                        }
                        val rawBody = responseText.substring(headerBodySplit + 4)
                        val bodyJsonStart = rawBody.indexOf('{')
                        val bodyJsonEnd = rawBody.lastIndexOf('}')
                        if (bodyJsonStart < 0 || bodyJsonEnd <= bodyJsonStart) return null
                        val exitIp = parseExitIpJson(rawBody.substring(bodyJsonStart, bodyJsonEnd + 1))
                            ?: return null
                        val latency = (SystemClock.elapsedRealtime() - start).toInt().coerceAtLeast(1)
                        ExitIpProbeResult(
                            exitIp = exitIp,
                            latencyMs = latency,
                            requiresOuterTls = useOuterTls,
                        )
                    }
                } finally {
                    if (useOuterTls) {
                        runCatching { tunnelSocket.close() }
                    }
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun buildProxyBasicAuthHeader(username: String?, password: String?): String? {
        val cleanUser = username?.takeIf { it.isNotBlank() } ?: return null
        val bytes = "$cleanUser:${password.orEmpty()}".toByteArray(Charsets.UTF_8)
        return encodeBase64(bytes)
    }

    private fun encodeBase64(input: ByteArray): String {
        val table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val sb = StringBuilder(((input.size + 2) / 3) * 4)
        var i = 0
        while (i < input.size) {
            val b0 = input[i].toInt() and 0xFF
            val b1 = if (i + 1 < input.size) input[i + 1].toInt() and 0xFF else -1
            val b2 = if (i + 2 < input.size) input[i + 2].toInt() and 0xFF else -1
            sb.append(table[b0 shr 2])
            sb.append(table[((b0 and 0x03) shl 4) or (if (b1 >= 0) b1 shr 4 else 0)])
            sb.append(if (b1 >= 0) table[((b1 and 0x0F) shl 2) or (if (b2 >= 0) b2 shr 6 else 0)] else '=')
            sb.append(if (b2 >= 0) table[b2 and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }

    private fun verifyHostnameStrict(socket: SSLSocket, host: String) {
        val params = socket.sslParameters
        params.endpointIdentificationAlgorithm = "HTTPS"
        socket.sslParameters = params
        // Ensure SNI is attached for virtual-hosted targets
        runCatching {
            val sniHost = javax.net.ssl.SNIHostName(host)
            val updated = socket.sslParameters
            updated.serverNames = listOf(sniHost)
            socket.sslParameters = updated
        }
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        while (sb.length < 4096) {
            val b = input.read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) {
                return sb.toString().trimEnd('\r')
            }
            sb.append(b.toChar())
        }
        return null
    }
}
