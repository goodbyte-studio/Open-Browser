package com.example.engine.diagnostics

import androidx.compose.runtime.Immutable

enum class DetectionCategory(val label: String) {
    JS_API("JS API"),
    IFRAME_GUARD("Frame"),
    CSS_MEDIA("CSS"),
    HEADER_REDIRECT("Network"),
    DOM_BLOCK_SIGNAL("Block Alert"),
    LOCATION("Location"),
}

enum class DetectionSeverity(val label: String) {
    SPOOFED("Desktop"),
    REWRITTEN("Rewritten"),
    WARNING("Warning"),
    LEAK("Leak / Block"),
}

enum class DetectionLogFilter(val label: String) {
    ALL("All"),
    WARNINGS_LEAKS("Risks"),
    JS_APIS("APIs"),
    LOCATION("Location"),
    FRAMES_CSS("Frames & CSS"),
    HEADERS_REDIRECTS("Network"),
}

@Immutable
data class DetectionLogEntry(
    val key: String,
    val category: DetectionCategory,
    val severity: DetectionSeverity,
    val frame: String,
    val target: String,
    val observedValue: String,
    val detail: String = "",
    val caller: String = "",
    val hitCount: Int = 1,
    val timestampMs: Long = System.currentTimeMillis(),
)

object DetectionLogMerger {
    const val MAX_ENTRIES_PER_TAB = 350

    fun merge(
        existing: List<DetectionLogEntry>,
        incoming: List<DetectionLogEntry>,
        maxEntries: Int = MAX_ENTRIES_PER_TAB,
    ): List<DetectionLogEntry> {
        if (incoming.isEmpty()) return existing
        val map = LinkedHashMap<String, DetectionLogEntry>(existing.size + incoming.size)
        for (item in existing) {
            map[item.key] = item
        }
        for (item in incoming) {
            val prev = map[item.key]
            if (prev != null) {
                map[item.key] = prev.copy(
                    severity = pickHigherSeverity(prev.severity, item.severity),
                    observedValue = item.observedValue.ifBlank { prev.observedValue },
                    detail = item.detail.ifBlank { prev.detail },
                    caller = item.caller.ifBlank { prev.caller },
                    hitCount = prev.hitCount + item.hitCount.coerceAtLeast(1),
                    timestampMs = maxOf(prev.timestampMs, item.timestampMs),
                )
            } else {
                map[item.key] = item
            }
        }
        val list = map.values.toList()
        return if (list.size > maxEntries) {
            list.takeLast(maxEntries)
        } else {
            list
        }
    }

    private fun pickHigherSeverity(a: DetectionSeverity, b: DetectionSeverity): DetectionSeverity {
        return if (a.ordinal >= b.ordinal) a else b
    }
}
