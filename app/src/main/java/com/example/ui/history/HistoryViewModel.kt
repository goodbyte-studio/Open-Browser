package com.example.ui.history

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.db.HistoryEntity
import com.example.data.db.OpenBrowserDatabase
import com.example.data.history.HistoryRange
import com.example.data.history.HistoryRepository
import java.util.Calendar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class HistoryDateBucket(val label: String) {
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    PREVIOUS_7_DAYS("Previous 7 days"),
    OLDER("Older"),
}

@Immutable
data class HistoryGroup(
    val bucket: HistoryDateBucket,
    val entries: List<HistoryEntity>,
)

@Immutable
data class HistoryUiState(
    val searchQuery: String = "",
    val groups: List<HistoryGroup> = emptyList(),
    val totalCount: Int = 0,
    val snackbarMessage: String? = null,
)

class HistoryViewModel(
    application: Application,
    private val repository: HistoryRepository,
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        repository = HistoryRepository(OpenBrowserDatabase.getInstance(application).historyDao()),
    )

    private val searchQuery = MutableStateFlow("")
    private val snackbarMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<HistoryUiState> = combine(
        repository.recentHistory,
        searchQuery,
        snackbarMessage,
    ) { entries, query, message ->
        val trimmed = query.trim().lowercase()
        val filtered = if (trimmed.isEmpty()) {
            entries
        } else {
            entries.filter {
                it.title.lowercase().contains(trimmed) ||
                    it.url.lowercase().contains(trimmed) ||
                    it.domain.lowercase().contains(trimmed)
            }
        }
        HistoryUiState(
            searchQuery = query,
            groups = groupByDate(filtered),
            totalCount = entries.size,
            snackbarMessage = message,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HistoryUiState(),
    )

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun deleteEntry(id: Long) {
        viewModelScope.launch {
            repository.deleteEntry(id)
            snackbarMessage.value = "Removed from history"
        }
    }

    fun clearRange(range: HistoryRange, onAlsoClearWebViewHistory: (() -> Unit)? = null) {
        viewModelScope.launch {
            repository.clearRange(range)
            if (range == HistoryRange.ALL_TIME) {
                onAlsoClearWebViewHistory?.invoke()
            }
            snackbarMessage.value = when (range) {
                HistoryRange.ALL_TIME -> "Browsing history cleared"
                else -> "Cleared ${range.label.lowercase()}"
            }
        }
    }

    fun consumeSnackbar() {
        snackbarMessage.value = null
    }

    companion object {
        fun groupByDate(
            entries: List<HistoryEntity>,
            nowMs: Long = System.currentTimeMillis(),
        ): List<HistoryGroup> {
            if (entries.isEmpty()) return emptyList()
            val todayStart = startOfDayMillis(nowMs)
            val yesterdayStart = todayStart - DAY_MS
            val sevenDaysStart = todayStart - 7L * DAY_MS

            val grouped = linkedMapOf<HistoryDateBucket, MutableList<HistoryEntity>>()
            for (entry in entries.sortedByDescending { it.visitedAt }) {
                val bucket = when {
                    entry.visitedAt >= todayStart -> HistoryDateBucket.TODAY
                    entry.visitedAt >= yesterdayStart -> HistoryDateBucket.YESTERDAY
                    entry.visitedAt >= sevenDaysStart -> HistoryDateBucket.PREVIOUS_7_DAYS
                    else -> HistoryDateBucket.OLDER
                }
                grouped.getOrPut(bucket) { mutableListOf() }.add(entry)
            }
            return grouped.map { (bucket, list) -> HistoryGroup(bucket, list) }
        }

        private fun startOfDayMillis(timestamp: Long): Long {
            val cal = Calendar.getInstance().apply {
                timeInMillis = timestamp
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return cal.timeInMillis
        }

        private const val DAY_MS = 24L * 60L * 60L * 1000L
    }
}
