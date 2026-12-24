package com.example.ui.downloads

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.db.DownloadEntity
import com.example.data.db.OpenBrowserDatabase
import com.example.data.downloads.DownloadRepository
import com.example.data.downloads.DownloadStatus
import com.example.engine.downloads.BrowserDownloadManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Immutable
data class DownloadsUiState(
    val downloads: List<DownloadEntity> = emptyList(),
    val snackbarMessage: String? = null,
) {
    val active: List<DownloadEntity> get() = downloads.filter { DownloadStatus.isActive(it.status) }
    val completed: List<DownloadEntity> get() = downloads.filter { it.status == DownloadStatus.COMPLETED }
    val failedOrCancelled: List<DownloadEntity>
        get() = downloads.filter { it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELLED }
}

class DownloadsViewModel(
    application: Application,
    private val repository: DownloadRepository,
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        repository = DownloadRepository(OpenBrowserDatabase.getInstance(application).downloadDao()),
    )

    private val _uiState = MutableStateFlow(DownloadsUiState())
    val uiState: StateFlow<DownloadsUiState> = _uiState.asStateFlow()

    private var pollingJob: Job? = null
    private val lastSamples = mutableMapOf<Long, Pair<Long, Long>>() // id -> (bytes, elapsedMs)

    init {
        viewModelScope.launch {
            repository.allDownloads.collect { items ->
                _uiState.update { it.copy(downloads = items) }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            syncActiveDownloadsOnce()
        }
    }

    fun startPolling() {
        if (pollingJob?.isActive == true) return
        pollingJob = viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                val hasActive = syncActiveDownloadsOnce()
                delay(if (hasActive) 1_000L else 3_000L)
            }
        }
    }

    fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    suspend fun syncActiveDownloadsOnce(): Boolean {
        val context = getApplication<Application>()
        val activeItems = repository.getActive()
        if (activeItems.isEmpty()) return false

        var stillActive = false
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()

        for (item in activeItems) {
            if (item.systemDownloadId <= 0L) continue
            val snapshot = BrowserDownloadManager.querySnapshot(context, item.systemDownloadId)
            if (snapshot == null) {
                repository.update(
                    item.copy(
                        status = DownloadStatus.CANCELLED,
                        speedBytesPerSec = 0L,
                        errorMessage = "Removed from system downloads",
                        updatedAt = nowWall,
                    )
                )
                lastSamples.remove(item.id)
                continue
            }

            val prev = lastSamples[item.id]
            val speed = if (
                snapshot.status == DownloadStatus.RUNNING &&
                prev != null &&
                nowElapsed > prev.second &&
                snapshot.downloadedBytes >= prev.first
            ) {
                ((snapshot.downloadedBytes - prev.first) * 1_000L) / (nowElapsed - prev.second)
            } else {
                0L
            }
            lastSamples[item.id] = snapshot.downloadedBytes to nowElapsed

            if (DownloadStatus.isActive(snapshot.status)) {
                stillActive = true
            } else {
                lastSamples.remove(item.id)
            }

            val updated = item.copy(
                status = snapshot.status,
                downloadedBytes = snapshot.downloadedBytes,
                totalBytes = snapshot.totalBytes,
                speedBytesPerSec = speed,
                localUri = snapshot.localUri ?: item.localUri,
                mimeType = snapshot.mimeType?.takeIf { it.isNotBlank() } ?: item.mimeType,
                errorMessage = snapshot.errorMessage,
                updatedAt = nowWall,
            )
            val changed = updated.status != item.status ||
                updated.downloadedBytes != item.downloadedBytes ||
                updated.totalBytes != item.totalBytes ||
                updated.speedBytesPerSec != item.speedBytesPerSec ||
                updated.localUri != item.localUri ||
                updated.mimeType != item.mimeType ||
                updated.errorMessage != item.errorMessage
            if (changed) {
                repository.update(updated)
            }
        }
        return stillActive
    }

    fun cancelDownload(item: DownloadEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            BrowserDownloadManager.removeFromSystem(getApplication(), item.systemDownloadId)
            repository.update(
                item.copy(
                    status = DownloadStatus.CANCELLED,
                    speedBytesPerSec = 0L,
                    errorMessage = "Cancelled",
                    updatedAt = System.currentTimeMillis(),
                )
            )
            lastSamples.remove(item.id)
            emitMessage("Download cancelled")
        }
    }

    fun retryDownload(item: DownloadEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val context = getApplication<Application>()
            BrowserDownloadManager.removeFromSystem(context, item.systemDownloadId)
            val result = BrowserDownloadManager.enqueue(
                context = context,
                url = item.url,
                userAgent = null,
                contentDisposition = null,
                mimeType = item.mimeType,
                explicitFileName = item.fileName,
            )
            result.onSuccess { fresh ->
                repository.update(
                    item.copy(
                        systemDownloadId = fresh.systemDownloadId,
                        status = DownloadStatus.QUEUED,
                        downloadedBytes = 0L,
                        totalBytes = -1L,
                        speedBytesPerSec = 0L,
                        localUri = null,
                        errorMessage = null,
                        updatedAt = System.currentTimeMillis(),
                    )
                )
                emitMessage("Retrying ${item.fileName}")
            }.onFailure { err ->
                emitMessage(err.message ?: "Unable to retry download")
            }
        }
    }

    fun openDownload(item: DownloadEntity) {
        val opened = BrowserDownloadManager.openDownloadedFile(getApplication(), item)
        if (!opened) {
            emitMessage("No app available to open this file")
        }
    }

    fun shareDownload(item: DownloadEntity) {
        val shared = BrowserDownloadManager.shareDownloadedFile(getApplication(), item)
        if (!shared) {
            emitMessage("Unable to share this download")
        }
    }

    fun deleteDownload(item: DownloadEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            BrowserDownloadManager.removeFromSystem(getApplication(), item.systemDownloadId)
            repository.deleteById(item.id)
            lastSamples.remove(item.id)
            emitMessage("Deleted ${item.fileName}")
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun emitMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    override fun onCleared() {
        stopPolling()
        super.onCleared()
    }
}
