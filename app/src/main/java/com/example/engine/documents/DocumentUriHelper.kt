package com.example.engine.documents

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.example.core.model.DocumentViewerRequest

object DocumentUriHelper {
    fun resolveDisplayName(context: Context, uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            val name = cursor.getString(idx)
                            if (!name.isNullOrBlank()) return name
                        }
                    }
                }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "Document"
    }

    fun buildRequest(context: Context, uri: Uri, fallbackName: String? = null, fallbackMime: String? = null): DocumentViewerRequest {
        val name = fallbackName?.takeIf { it.isNotBlank() } ?: resolveDisplayName(context, uri)
        val mime = fallbackMime?.takeIf { it.isNotBlank() }
            ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
        return DocumentViewerRequest(
            uriString = uri.toString(),
            displayName = name,
            mimeType = mime,
        )
    }

    fun openExternally(context: Context, request: DocumentViewerRequest): Boolean {
        val uri = runCatching { Uri.parse(request.uriString) }.getOrNull() ?: return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, request.mimeType ?: "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, request.displayName).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            true
        }.getOrDefault(false)
    }

    fun shareDocument(context: Context, request: DocumentViewerRequest): Boolean {
        val uri = runCatching { Uri.parse(request.uriString) }.getOrNull() ?: return false
        return runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = request.mimeType ?: "*/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, request.displayName).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            true
        }.getOrDefault(false)
    }
}
