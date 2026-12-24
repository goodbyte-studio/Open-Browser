package com.example.engine.webview

import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.compose.runtime.Immutable
import com.example.core.url.UrlResolver
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

@Immutable
data class StoredSiteInfo(
    val origin: String,
    val host: String,
    val storageUsageBytes: Long,
    val hasCookies: Boolean,
    val lastVisitedAt: Long,
)

/**
 * Manages Chromium WebView's app-private persistent cookies, WebStorage origins,
 * and best-effort per-website logout/data clearing.
 */
object WebStorageSessionManager {

    private const val EXPIRED_COOKIE_SUFFIX =
        "=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/"

    fun ensurePersistentCookiesEnabled() {
        runCatching {
            val manager = CookieManager.getInstance()
            manager.setAcceptCookie(true)
        }
    }

    fun flushCookies() {
        runCatching {
            CookieManager.getInstance().flush()
        }
    }

    fun hasCookies(origin: String): Boolean {
        return runCatching {
            !CookieManager.getInstance().getCookie(origin).isNullOrBlank()
        }.getOrDefault(false)
    }

    fun clearAllCookies(onComplete: (() -> Unit)? = null) {
        runCatching {
            val manager = CookieManager.getInstance()
            manager.removeAllCookies {
                manager.flush()
                onComplete?.invoke()
            }
        }.onFailure {
            onComplete?.invoke()
        }
    }

    suspend fun clearAllCookiesAndWait() = suspendCancellableCoroutine<Unit> { continuation ->
        clearAllCookies {
            if (continuation.isActive) {
                continuation.resume(Unit)
            }
        }
    }

    fun clearSessionCookies(onComplete: (() -> Unit)? = null) {
        runCatching {
            val manager = CookieManager.getInstance()
            manager.removeSessionCookies {
                manager.flush()
                onComplete?.invoke()
            }
        }.onFailure {
            onComplete?.invoke()
        }
    }

    fun clearAllWebStorage() {
        runCatching {
            WebStorage.getInstance().deleteAllData()
        }
    }

    suspend fun getWebStorageUsageByOrigin(): Map<String, Long> =
        suspendCancellableCoroutine { continuation ->
            runCatching {
                WebStorage.getInstance().getOrigins { originsMap ->
                    val result = buildMap {
                        originsMap?.forEach { (key, value) ->
                            val originObj = value as? WebStorage.Origin
                            val usage = originObj?.usage ?: 0L
                            val cleanOrigin = key?.toString()?.trimEnd('/').orEmpty()
                            if (cleanOrigin.startsWith("http")) {
                                put(cleanOrigin, usage)
                            }
                        }
                    }
                    if (continuation.isActive) {
                        continuation.resume(result)
                    }
                }
            }.onFailure {
                if (continuation.isActive) {
                    continuation.resume(emptyMap())
                }
            }
        }

    /**
     * Clears WebStorage (localStorage, IndexedDB, Cache API) and expires all cookies readable
     * through Android's CookieManager for the given origin.
     * Note: Server-set HttpOnly cookies inaccessible to getCookie() may require Clear cookies.
     */
    fun clearDataForOrigin(origin: String) {
        val cleanOrigin = origin.trimEnd('/')
        if (cleanOrigin.isEmpty()) return

        runCatching {
            WebStorage.getInstance().deleteOrigin(cleanOrigin)
            WebStorage.getInstance().deleteOrigin("$cleanOrigin/")
        }

        runCatching {
            val cookieManager = CookieManager.getInstance()
            val rawCookies = cookieManager.getCookie(cleanOrigin)
            if (!rawCookies.isNullOrBlank()) {
                val host = UrlResolver.extractHost(cleanOrigin)
                val cookieNames = rawCookies
                    .split(';')
                    .mapNotNull { segment ->
                        segment.trim().substringBefore('=', missingDelimiterValue = "")
                            .trim()
                            .takeIf { it.isNotEmpty() }
                    }
                    .distinct()

                val domainTargets = buildSet {
                    if (!host.isNullOrBlank()) {
                        add(host)
                        add("www.$host")
                        val parts = host.split('.')
                        if (parts.size >= 2) {
                            add(".${parts.takeLast(2).joinToString(".")}")
                        }
                    }
                }

                for (name in cookieNames) {
                    cookieManager.setCookie(cleanOrigin, "$name$EXPIRED_COOKIE_SUFFIX")
                    for (domain in domainTargets) {
                        cookieManager.setCookie(
                            cleanOrigin,
                            "$name$EXPIRED_COOKIE_SUFFIX; Domain=$domain",
                        )
                    }
                }
            }
            cookieManager.flush()
        }
    }
}

object FaviconUtils {
    private const val MAX_ICON_PX = 64

    fun bitmapToCompressedBytes(bitmap: Bitmap): ByteArray? {
        return runCatching {
            val scaled = if (bitmap.width > MAX_ICON_PX || bitmap.height > MAX_ICON_PX) {
                Bitmap.createScaledBitmap(bitmap, MAX_ICON_PX, MAX_ICON_PX, true)
            } else {
                bitmap
            }
            val stream = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.PNG, 90, stream)
            if (scaled !== bitmap) {
                scaled.recycle()
            }
            stream.toByteArray().takeIf { it.size <= 32_768 }
        }.getOrNull()
    }
}
