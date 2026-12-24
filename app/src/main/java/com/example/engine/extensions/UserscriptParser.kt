package com.example.engine.extensions

import com.example.core.url.UrlResolver
import com.example.data.db.UserscriptEntity

data class ParsedUserscriptMetadata(
    val name: String = "",
    val version: String = "1.0",
    val description: String = "",
    val author: String = "",
    val matches: List<String> = emptyList(),
    val grants: List<String> = emptyList(),
)

data class BuiltInUserscriptTemplate(
    val key: String,
    val title: String,
    val subtitle: String,
    val scopeLabel: String,
    val code: String,
)

/**
 * Parses ==UserScript== headers, validates allowed origin rules for AndroidX WebKit
 * document-start injection, and wraps scripts in an isolated strict-mode IIFE with no
 * privileged native JavaScriptInterface bridge.
 */
object UserscriptParser {

    private val headerLineRegex = Regex("""^\s*//\s*@([a-zA-Z-]+)\s+(.+?)\s*$""")
    private val headerBlockRegex = Regex(
        """//\s*==UserScript==([\s\S]*?)//\s*==/UserScript==""",
        RegexOption.IGNORE_CASE,
    )

    fun parseMetadata(rawScript: String): ParsedUserscriptMetadata {
        val headerBody = headerBlockRegex.find(rawScript)?.groupValues?.getOrNull(1)
            ?: return ParsedUserscriptMetadata()

        var name = ""
        var version = "1.0"
        var description = ""
        var author = ""
        val matches = mutableListOf<String>()
        val grants = mutableListOf<String>()

        for (line in headerBody.lines()) {
            val match = headerLineRegex.matchEntire(line) ?: continue
            val key = match.groupValues[1].lowercase()
            val value = match.groupValues[2].trim()
            if (value.isEmpty()) continue
            when (key) {
                "name" -> if (name.isEmpty()) name = value
                "version" -> version = value
                "description" -> if (description.isEmpty()) description = value
                "author" -> if (author.isEmpty()) author = value
                "match", "include" -> matches.add(value)
                "grant" -> grants.add(value)
            }
        }

        return ParsedUserscriptMetadata(
            name = name,
            version = version,
            description = description,
            author = author,
            matches = matches.distinct(),
            grants = grants.distinct(),
        )
    }

    /**
     * Converts user-supplied `@match` patterns into AndroidX WebKit `allowedOriginRules`
     * strings (exact host with optional port, or leading wildcard subdomain).
     * Rejects non-HTTP(S) schemes such as `file:`, `javascript:`, `chrome:`, or `data:`.
     */
    fun validateOriginRules(rawPatterns: List<String>): List<String> {
        val rules = linkedSetOf<String>()
        for (raw in rawPatterns) {
            val pattern = raw.trim()
            if (pattern.isEmpty()) continue
            if (pattern == "*" || pattern == "*://*/*" || pattern == "<all_urls>") {
                rules.add("https://*")
                rules.add("http://*")
                continue
            }

            val scheme = when {
                pattern.startsWith("https://", ignoreCase = true) -> "https"
                pattern.startsWith("http://", ignoreCase = true) -> "http"
                pattern.startsWith("*://") -> "*"
                else -> continue
            }

            val remainder = pattern.substringAfter("://")
            val authority = remainder.substringBefore('/').trim().lowercase()
            if (authority.isEmpty() || authority.contains(' ') || authority.contains('@')) continue
            if (authority == "*") {
                if (scheme == "*") {
                    rules.add("https://*")
                    rules.add("http://*")
                } else {
                    rules.add("$scheme://*")
                }
                continue
            }

            // Allow valid hostnames and single leading wildcard subdomain (*.example.com)
            val validHost = Regex("""^(\*\.)?[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)*(:\d{1,5})?$""")
            if (!validHost.matches(authority)) continue

            if (scheme == "*") {
                rules.add("https://$authority")
                rules.add("http://$authority")
            } else {
                rules.add("$scheme://$authority")
            }
        }
        return rules.toList()
    }

    fun matchesUrl(url: String, originRules: List<String>): Boolean {
        val cleanOrigin = UrlResolver.extractOrigin(url) ?: return false
        val scheme = cleanOrigin.substringBefore("://").lowercase()
        val hostPort = cleanOrigin.substringAfter("://").lowercase()
        val host = hostPort.substringBefore(':')

        return originRules.any { rule ->
            val rScheme = rule.substringBefore("://").lowercase()
            val rAuth = rule.substringAfter("://").lowercase()
            if (rScheme != scheme) return@any false
            when {
                rAuth == "*" -> true
                rAuth.startsWith("*.") -> {
                    val base = rAuth.removePrefix("*.")
                    host == base || host.endsWith(".$base")
                }
                else -> hostPort == rAuth || host == rAuth.substringBefore(':')
            }
        }
    }

    fun summarizePermissions(grants: List<String>, validatedRules: List<String>): String {
        val scope = if (validatedRules.contains("https://*") || validatedRules.contains("http://*")) {
            "Runs on all HTTP/HTTPS websites"
        } else {
            "Runs only on: ${validatedRules.joinToString(", ")}"
        }
        val unsupportedGrants = grants.filter { !it.equals("none", ignoreCase = true) }
        return if (unsupportedGrants.isEmpty()) {
            "$scope · DOM access only (no native Android bridge)"
        } else {
            "$scope · Note: GM/chrome APIs (${unsupportedGrants.joinToString(", ")}) are NOT supported"
        }
    }

    fun wrapForIsolatedExecution(scriptCode: String): String {
        return """
            (function() {
              'use strict';
              try {
                $scriptCode
              } catch (_openBrowserScriptErr) {
                console.warn('[OpenBrowser Userscript Error]', _openBrowserScriptErr);
              }
            })();
        """.trimIndent()
    }

    fun toActiveUserscript(entity: UserscriptEntity): ActiveUserscript? {
        val patterns = entity.matchPatterns
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val validated = validateOriginRules(patterns)
        if (validated.isEmpty()) return null
        return ActiveUserscript(
            id = entity.id,
            name = entity.name,
            allowedOriginRules = validated.toSet(),
            wrappedCode = wrapForIsolatedExecution(entity.scriptCode),
            rawCode = entity.scriptCode,
            matchPatterns = validated,
        )
    }
}

object BuiltInUserscripts {
    val catalog: List<BuiltInUserscriptTemplate> = listOf(
        BuiltInUserscriptTemplate(
            key = "scroll_to_top",
            title = "Back to Top Button",
            subtitle = "Adds a subtle floating button after scrolling down long pages.",
            scopeLabel = "All HTTP/HTTPS sites",
            code = """
                // ==UserScript==
                // @name         Back to Top Button
                // @version      1.0
                // @description  Shows a clean floating button to jump smoothly back to the top of long pages.
                // @author       Open browser
                // @match        *://*/*
                // @grant        none
                // ==/UserScript==
                window.addEventListener('DOMContentLoaded', function() {
                  if (document.getElementById('ob-scroll-top-btn')) return;
                  var btn = document.createElement('button');
                  btn.id = 'ob-scroll-top-btn';
                  btn.type = 'button';
                  btn.textContent = '↑ Top';
                  btn.setAttribute('aria-label', 'Scroll to top');
                  btn.style.cssText = 'position:fixed;right:16px;bottom:20px;z-index:2147483640;' +
                    'padding:8px 12px;border-radius:18px;border:1px solid rgba(0,0,0,0.18);' +
                    'background:rgba(24,28,36,0.88);color:#fff;font:600 12px sans-serif;' +
                    'cursor:pointer;display:none;box-shadow:0 2px 8px rgba(0,0,0,0.25);';
                  btn.onclick = function() { window.scrollTo({ top: 0, behavior: 'smooth' }); };
                  document.body.appendChild(btn);
                  window.addEventListener('scroll', function() {
                    btn.style.display = window.scrollY > 500 ? 'block' : 'none';
                  }, { passive: true });
                });
            """.trimIndent(),
        ),
        BuiltInUserscriptTemplate(
            key = "wiki_clean_reading",
            title = "Wikipedia Clean Reading Width",
            subtitle = "Centers article text comfortably on wide desktop-mode pages.",
            scopeLabel = "wikipedia.org",
            code = """
                // ==UserScript==
                // @name         Wikipedia Clean Reading Width
                // @version      1.0
                // @description  Applies comfortable line width and spacing on Wikipedia desktop articles.
                // @author       Open browser
                // @match        https://*.wikipedia.org/*
                // @grant        none
                // ==/UserScript==
                window.addEventListener('DOMContentLoaded', function() {
                  var style = document.createElement('style');
                  style.textContent = '#bodyContent, .mw-parser-output { max-width: 78ch; line-height: 1.65; }';
                  document.head.appendChild(style);
                });
            """.trimIndent(),
        ),
    )
}
