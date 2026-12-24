package com.example.engine.proxy

import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.example.core.model.ProxyRelayNode
import java.net.Authenticator
import java.net.PasswordAuthentication
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Wraps Chromium's [ProxyController] so Open browser routes WebView traffic through the selected
 * live or manual proxy relay, manages scoped proxy authentication credentials, and resets
 * cleanly back to direct connections when disconnected.
 */
object WebViewProxyManager {
    data class ProxyCredentials(
        val host: String,
        val port: Int,
        val username: String,
        val password: String,
    )

    private val mainExecutor = Executor { command -> command.run() }
    private val probeAuthMap = ConcurrentHashMap<String, ProxyCredentials>()
    private val authenticatorInstalled = AtomicBoolean(false)

    @Volatile
    private var activeCredentials: ProxyCredentials? = null

    fun isProxyOverrideSupported(): Boolean =
        runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE) }
            .getOrDefault(false)

    fun getActiveCredentials(): ProxyCredentials? = activeCredentials

    fun matchCredentialsForHost(host: String?): ProxyCredentials? {
        val clean = host?.trim()?.lowercase(Locale.US).orEmpty()
        if (clean.isEmpty()) return null
        val active = activeCredentials
        if (active != null && active.host.equals(clean, ignoreCase = true)) {
            return active
        }
        return null
    }

    internal fun registerProbeCredentials(node: ProxyRelayNode) {
        val user = node.username?.takeIf { it.isNotBlank() } ?: return
        val pass = node.password.orEmpty()
        ensureAuthenticatorInstalled()
        probeAuthMap["${node.host.lowercase(Locale.US)}:${node.port}"] = ProxyCredentials(
            host = node.host,
            port = node.port,
            username = user,
            password = pass,
        )
    }

    internal fun clearProbeCredentials(node: ProxyRelayNode) {
        probeAuthMap.remove("${node.host.lowercase(Locale.US)}:${node.port}")
    }

    private fun ensureAuthenticatorInstalled() {
        if (!authenticatorInstalled.compareAndSet(false, true)) return
        Authenticator.setDefault(object : Authenticator() {
            override fun getPasswordAuthentication(): PasswordAuthentication? {
                if (requestorType != RequestorType.PROXY) return null
                val reqHost = requestingHost?.trim()?.lowercase(Locale.US).orEmpty()
                val reqPort = requestingPort
                val active = activeCredentials
                if (active != null &&
                    active.host.equals(reqHost, ignoreCase = true) &&
                    (reqPort <= 0 || reqPort == active.port)
                ) {
                    return PasswordAuthentication(active.username, active.password.toCharArray())
                }
                val probeMatch = probeAuthMap["$reqHost:$reqPort"]
                if (probeMatch != null) {
                    return PasswordAuthentication(probeMatch.username, probeMatch.password.toCharArray())
                }
                return null
            }
        })
    }

    fun applyProxy(
        node: ProxyRelayNode,
        executor: Executor = mainExecutor,
        onComplete: (Result<Unit>) -> Unit,
    ) {
        if (!isProxyOverrideSupported()) {
            onComplete(Result.failure(UnsupportedOperationException("This device's WebView does not support proxy routing.")))
            return
        }
        runCatching {
            val user = node.username?.takeIf { it.isNotBlank() }
            if (user != null) {
                ensureAuthenticatorInstalled()
                activeCredentials = ProxyCredentials(
                    host = node.host,
                    port = node.port,
                    username = user,
                    password = node.password.orEmpty(),
                )
            } else {
                activeCredentials = null
            }
            val config = ProxyConfig.Builder()
                .addProxyRule(node.proxyRuleUrl)
                .addBypassRule("localhost")
                .addBypassRule("127.0.0.1")
                .addBypassRule("[::1]")
                .build()
            ProxyController.getInstance().setProxyOverride(config, executor) {
                onComplete(Result.success(Unit))
            }
        }.onFailure { err ->
            activeCredentials = null
            onComplete(Result.failure(err))
        }
    }

    fun clearProxy(
        executor: Executor = mainExecutor,
        onComplete: (Result<Unit>) -> Unit = {},
    ) {
        activeCredentials = null
        if (!isProxyOverrideSupported()) {
            onComplete(Result.success(Unit))
            return
        }
        runCatching {
            ProxyController.getInstance().clearProxyOverride(executor) {
                onComplete(Result.success(Unit))
            }
        }.onFailure { err ->
            onComplete(Result.failure(err))
        }
    }
}
