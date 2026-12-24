package com.example.engine.downloads

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import com.example.data.db.DownloadEntity
import com.example.data.downloads.DownloadStatus

data class SystemDownloadSnapshot(
    val systemId: Long,
    val status: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val localUri: String?,
    val mimeType: String?,
    val errorMessage: String?,
)

/**
 * Native Android [DownloadManager] wrapper using scoped storage (Environment.DIRECTORY_DOWNLOADS).
 * Requires no broad storage permissions on Android 10+ and persists downloads across app restarts.
 */
object BrowserDownloadManager {

    private val unsafeFilenameChars = Regex("""[/\\:*?"<>|\u0000-\u001F]""")

    fun sanitizeFileName(rawName: String?, fallbackUrl: String, mimeType: String?): String {
        val guessed = runCatching {
            URLUtil.guessFileName(fallbackUrl, null, mimeType)
        }.getOrNull()
        val candidate = rawName?.takeIf { it.isNotBlank() } ?: guessed ?: "download"
        val cleaned = candidate
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace("..", "_")
            .replace(unsafeFilenameChars, "_")
            .trim()
            .trim('.')
            .take(120)
        return cleaned.ifEmpty { "download_${System.currentTimeMillis()}" }
    }

    fun resolveMimeType(fileName: String, serverMimeType: String?): String {
        val trimmed = serverMimeType?.trim()?.lowercase().orEmpty()
        if (trimmed.isNotEmpty() && trimmed != "application/octet-stream" && trimmed.contains('/')) {
            return trimmed
        }
        val ext = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        val guessed = if (ext.isNotEmpty()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        } else {
            null
        }
        return guessed ?: if (trimmed.isNotEmpty()) trimmed else "application/octet-stream"
    }

    fun isAllowedDownloadUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.trim().lowercase()
        return lower.startsWith("https://") || lower.startsWith("http://")
    }

    fun enqueue(
        context: Context,
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        explicitFileName: String? = null,
    ): Result<DownloadEntity> {
        if (!isAllowedDownloadUrl(url)) {
            return Result.failure(IllegalArgumentException("Only HTTP and HTTPS downloads are supported"))
        }

        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
            ?: return Result.failure(IllegalStateException("Android DownloadManager is unavailable"))

        val rawGuessed = runCatching {
            URLUtil.guessFileName(url, contentDisposition, mimeType)
        }.getOrNull()
        val safeFileName = sanitizeFileName(explicitFileName ?: rawGuessed, url, mimeType)
        val finalMime = resolveMimeType(safeFileName, mimeType)

        return runCatching {
            val uri = Uri.parse(url)
            val request = DownloadManager.Request(uri).apply {
                setTitle(safeFileName)
                setDescription("Downloading via Open browser")
                setMimeType(finalMime)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(true)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, safeFileName)

                if (!userAgent.isNullOrBlank()) {
                    addRequestHeader("User-Agent", userAgent)
                }

                // Forward cookies for authenticated downloads without logging or persisting cookie values
                val cookie = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
                if (!cookie.isNullOrBlank()) {
                    addRequestHeader("Cookie", cookie)
                }
            }

            val systemId = dm.enqueue(request)
            val now = System.currentTimeMillis()
            DownloadEntity(
                systemDownloadId = systemId,
                url = url,
                fileName = safeFileName,
                mimeType = finalMime,
                localUri = null,
                totalBytes = -1L,
                downloadedBytes = 0L,
                speedBytesPerSec = 0L,
                status = DownloadStatus.QUEUED,
                errorMessage = null,
                createdAt = now,
                updatedAt = now,
            )
        }
    }

    fun querySnapshot(context: Context, systemDownloadId: Long): SystemDownloadSnapshot? {
        if (systemDownloadId <= 0L) return null
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return null
        return runCatching {
            val query = DownloadManager.Query().setFilterById(systemDownloadId)
            dm.query(query)?.use { cursor ->
                if (!cursor.moveToFirst()) return null
                parseCursor(systemDownloadId, cursor)
            }
        }.getOrNull()
    }

    private fun parseCursor(systemId: Long, cursor: Cursor): SystemDownloadSnapshot {
        val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
        val reasonIdx = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)
        val downloadedIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
        val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
        val uriIdx = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
        val mimeIdx = cursor.getColumnIndex(DownloadManager.COLUMN_MEDIA_TYPE)

        val dmStatus = if (statusIdx >= 0) cursor.getInt(statusIdx) else DownloadManager.STATUS_PENDING
        val reason = if (reasonIdx >= 0) cursor.getInt(reasonIdx) else 0
        val downloaded = if (downloadedIdx >= 0) cursor.getLong(downloadedIdx).coerceAtLeast(0L) else 0L
        val total = if (totalIdx >= 0) cursor.getLong(totalIdx) else -1L
        val localUri = if (uriIdx >= 0) cursor.getString(uriIdx) else null
        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null

        val mappedStatus = when (dmStatus) {
            DownloadManager.STATUS_PENDING -> DownloadStatus.QUEUED
            DownloadManager.STATUS_RUNNING -> DownloadStatus.RUNNING
            DownloadManager.STATUS_PAUSED -> DownloadStatus.PAUSED
            DownloadManager.STATUS_SUCCESSFUL -> DownloadStatus.COMPLETED
            DownloadManager.STATUS_FAILED -> DownloadStatus.FAILED
            else -> DownloadStatus.QUEUED
        }

        val message = when (dmStatus) {
            DownloadManager.STATUS_PAUSED -> pausedReasonMessage(reason)
            DownloadManager.STATUS_FAILED -> failedReasonMessage(reason)
            else -> null
        }

        return SystemDownloadSnapshot(
            systemId = systemId,
            status = mappedStatus,
            downloadedBytes = downloaded,
            totalBytes = total,
            localUri = localUri,
            mimeType = mime,
            errorMessage = message,
        )
    }

    private fun pausedReasonMessage(reason: Int): String = when (reason) {
        DownloadManager.PAUSED_WAITING_FOR_NETWORK -> "Waiting for network"
        DownloadManager.PAUSED_WAITING_TO_RETRY -> "Paused — retrying automatically"
        DownloadManager.PAUSED_QUEUED_FOR_WIFI -> "Waiting for Wi-Fi"
        else -> "Paused by Android system"
    }

    private fun failedReasonMessage(reason: Int): String = when (reason) {
        DownloadManager.ERROR_CANNOT_RESUME -> "Cannot resume interrupted download"
        DownloadManager.ERROR_DEVICE_NOT_FOUND -> "Storage unavailable"
        DownloadManager.ERROR_FILE_ALREADY_EXISTS -> "File already exists"
        DownloadManager.ERROR_HTTP_DATA_ERROR -> "HTTP data error"
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Not enough storage space"
        DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "Too many redirects"
        DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> "Server returned an error"
        in 400..599 -> "HTTP error $reason"
        else -> "Download failed"
    }

    fun removeFromSystem(context: Context, systemDownloadId: Long): Int {
        if (systemDownloadId <= 0L) return 0
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return 0
        return runCatching { dm.remove(systemDownloadId) }.getOrDefault(0)
    }

    fun openDownloadedFile(context: Context, entity: DownloadEntity): Boolean {
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
        val contentUri = runCatching {
            if (entity.systemDownloadId > 0L) dm?.getUriForDownloadedFile(entity.systemDownloadId) else null
        }.getOrNull() ?: entity.localUri?.let { Uri.parse(it) } ?: return false

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, entity.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    fun shareDownloadedFile(context: Context, entity: DownloadEntity): Boolean {
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
        val contentUri = runCatching {
            if (entity.systemDownloadId > 0L) dm?.getUriForDownloadedFile(entity.systemDownloadId) else null
        }.getOrNull() ?: return false

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = entity.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, entity.fileName).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }
}
