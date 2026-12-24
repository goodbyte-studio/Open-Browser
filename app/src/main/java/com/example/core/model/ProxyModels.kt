package com.example.core.model

import androidx.compose.runtime.Immutable
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

enum class ProxyLatencyFilter(
    val label: String,
    val maxLatencyMs: Int?,
) {
    FAST_400("Fast < 400 ms", 400),
    BALANCED_900("Balanced < 900 ms", 900),
    ALL("All verified", null),
}

@Immutable
data class ProxyRelayNode(
    val id: String,
    val protocol: String,
    val host: String,
    val port: Int,
    val countryCode: String,
    val countryName: String,
    val latencyMs: Int? = null,
    val isReachable: Boolean = false,
    val uptimePercent: Double? = null,
    val verifiedExitIp: String? = null,
    val requiresOuterTls: Boolean = false,
    val isCustom: Boolean = false,
    val customLabel: String = "",
    val username: String? = null,
    val password: String? = null,
) {
    val normalizedProtocol: String
        get() = protocol.lowercase(Locale.US)

    val isStrictSecureProtocol: Boolean
        get() = normalizedProtocol in STRICT_PROTOCOLS

    val displayTitle: String
        get() = if (isCustom && customLabel.isNotBlank()) customLabel else countryName

    val hasCredentials: Boolean
        get() = !username.isNullOrBlank()

    val proxyRuleUrl: String
        get() {
            val scheme = when (normalizedProtocol) {
                "socks5" -> "socks5"
                "socks4" -> "socks4"
                // ProxyScrape "https" entries are typically HTTP-CONNECT tunnels over TCP
                // supporting end-to-end HTTPS; Chromium expects http:// unless the proxy port
                // itself terminates TLS (requiresOuterTls == true).
                "https" -> if (requiresOuterTls) "https" else "http"
                else -> "http"
            }
            val formattedHost = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
            return "$scheme://$formattedHost:$port"
        }

    val protocolBadge: String
        get() = when (normalizedProtocol) {
            "socks5" -> "SOCKS5"
            "socks4" -> "SOCKS4"
            "https" -> if (requiresOuterTls) "HTTPS" else "HTTPS Tunnel"
            else -> "HTTP"
        }

    val displayEndpoint: String
        get() = "$host:$port"

    fun toJsonObject(includeCredentials: Boolean = true): JSONObject = JSONObject().apply {
        put("id", id)
        put("protocol", normalizedProtocol)
        put("host", host)
        put("port", port)
        put("countryCode", countryCode.uppercase(Locale.US))
        put("countryName", countryName)
        latencyMs?.let { put("latencyMs", it) }
        put("isReachable", isReachable)
        uptimePercent?.let { put("uptime", it) }
        verifiedExitIp?.takeIf { it.isNotBlank() }?.let { put("verifiedExitIp", it) }
        put("requiresOuterTls", requiresOuterTls)
        if (isCustom) {
            put("isCustom", true)
            if (customLabel.isNotBlank()) put("customLabel", customLabel)
            if (includeCredentials) {
                username?.takeIf { it.isNotBlank() }?.let { put("username", it) }
                password?.takeIf { it.isNotEmpty() }?.let { put("password", it) }
            }
        }
    }

    companion object {
        val STRICT_PROTOCOLS: Set<String> = setOf("socks5", "https")
        private val HOST_CHAR_REGEX = Regex("""^[A-Za-z0-9.\-:\[\]]+$""")

        sealed interface ManualValidationResult {
            data class Valid(val node: ProxyRelayNode) : ManualValidationResult
            data class Invalid(val errorMessage: String) : ManualValidationResult
        }

        fun validateManualInput(
            protocol: String,
            rawHost: String,
            rawPort: String,
            rawLabel: String = "",
            rawCountryCode: String = "CUSTOM",
            rawUsername: String = "",
            rawPassword: String = "",
            existingId: String? = null,
        ): ManualValidationResult {
            val cleanProto = protocol.trim().lowercase(Locale.US)
            if (cleanProto !in STRICT_PROTOCOLS) {
                return ManualValidationResult.Invalid("Choose SOCKS5 or HTTPS protocol.")
            }
            val cleanHost = rawHost.trim()
                .removePrefix("http://")
                .removePrefix("https://")
                .removePrefix("socks5://")
                .substringBefore('/')
                .trim('[', ']')
            if (cleanHost.isEmpty() || cleanHost.length > 253 || !HOST_CHAR_REGEX.matches(cleanHost)) {
                return ManualValidationResult.Invalid("Enter a valid server hostname or IP address.")
            }
            val port = rawPort.trim().toIntOrNull()
            if (port == null || port !in 1..65535) {
                return ManualValidationResult.Invalid("Enter a valid port between 1 and 65535.")
            }
            val cleanUsername = rawUsername.trim().take(128).takeIf { it.isNotEmpty() }
            val cleanPassword = rawPassword.takeIf { it.isNotEmpty() }?.take(256)
            if (cleanPassword != null && cleanUsername == null) {
                return ManualValidationResult.Invalid("Enter a username when specifying a password.")
            }
            val cleanLabel = rawLabel.trim().take(48).ifBlank { cleanHost }
            val cleanIso = rawCountryCode.trim().uppercase(Locale.US)
                .takeIf { it.length == 2 } ?: "CS"
            val id = existingId?.takeIf { it.isNotBlank() }
                ?: "custom:$cleanProto://$cleanHost:$port:${System.currentTimeMillis()}"
            return ManualValidationResult.Valid(
                ProxyRelayNode(
                    id = id,
                    protocol = cleanProto,
                    host = cleanHost,
                    port = port,
                    countryCode = cleanIso,
                    countryName = cleanLabel,
                    latencyMs = null,
                    isReachable = false,
                    verifiedExitIp = null,
                    requiresOuterTls = false,
                    isCustom = true,
                    customLabel = cleanLabel,
                    username = cleanUsername,
                    password = cleanPassword,
                )
            )
        }

        fun fromJsonObject(obj: JSONObject?): ProxyRelayNode? {
            if (obj == null) return null
            val host = obj.optString("host").trim()
            val port = obj.optInt("port", -1)
            val protocol = obj.optString("protocol").trim().lowercase(Locale.US)
            val countryCode = obj.optString("countryCode").trim().uppercase(Locale.US)
            if (host.isEmpty() || port !in 1..65535 || countryCode.isEmpty()) return null
            if (protocol !in setOf("http", "https", "socks4", "socks5")) return null
            val countryName = obj.optString("countryName").trim()
                .ifEmpty { resolveCountryName(countryCode) }
            val latency = if (obj.has("latencyMs") && !obj.isNull("latencyMs")) {
                obj.optInt("latencyMs", -1).takeIf { it >= 0 }
            } else {
                null
            }
            val uptime = if (obj.has("uptime") && !obj.isNull("uptime")) {
                obj.optDouble("uptime", Double.NaN).takeIf { it.isFinite() }
            } else {
                null
            }
            val verifiedExitIp = if (obj.has("verifiedExitIp") && !obj.isNull("verifiedExitIp")) {
                obj.optString("verifiedExitIp").trim().takeIf { it.isNotEmpty() }
            } else {
                null
            }
            val requiresOuterTls = obj.optBoolean("requiresOuterTls", false)
            val isCustom = obj.optBoolean("isCustom", false)
            val customLabel = obj.optString("customLabel", "").trim()
            val username = if (obj.has("username") && !obj.isNull("username")) {
                obj.optString("username").trim().takeIf { it.isNotEmpty() }
            } else {
                null
            }
            val password = if (obj.has("password") && !obj.isNull("password")) {
                obj.optString("password").takeIf { it.isNotEmpty() }
            } else {
                null
            }
            val id = obj.optString("id").ifBlank { "$protocol://$host:$port" }
            return ProxyRelayNode(
                id = id,
                protocol = protocol,
                host = host,
                port = port,
                countryCode = countryCode,
                countryName = countryName,
                latencyMs = latency,
                isReachable = obj.optBoolean("isReachable", latency != null),
                uptimePercent = uptime,
                verifiedExitIp = verifiedExitIp,
                requiresOuterTls = requiresOuterTls,
                isCustom = isCustom,
                customLabel = customLabel,
                username = username,
                password = password,
            )
        }

        fun toJsonArrayString(nodes: List<ProxyRelayNode>, includeCredentials: Boolean = true): String {
            val array = JSONArray()
            for (node in nodes) {
                array.put(node.toJsonObject(includeCredentials = includeCredentials))
            }
            return array.toString()
        }

        fun fromJsonArrayString(raw: String?): List<ProxyRelayNode> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(raw)
                buildList {
                    for (i in 0 until array.length()) {
                        fromJsonObject(array.optJSONObject(i))?.let { add(it) }
                    }
                }
            }.getOrDefault(emptyList())
        }

        fun resolveCountryName(isoCode: String): String {
            val clean = isoCode.trim().uppercase(Locale.US)
            if (clean == "CS") return "Custom Server"
            if (clean.length != 2) return clean.ifEmpty { "Unknown" }
            val name = runCatching {
                Locale("", clean).getDisplayCountry(Locale.ENGLISH)
            }.getOrNull().orEmpty()
            return name.ifBlank { clean }
        }
    }
}

enum class ProxyConnectionStatus {
    DIRECT,
    CONNECTING,
    CONNECTED,
    UNSUPPORTED,
    ERROR,
}
