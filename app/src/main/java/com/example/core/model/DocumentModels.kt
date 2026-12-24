package com.example.core.model

import androidx.compose.runtime.Immutable
import java.util.Locale

enum class DocumentKind {
    PDF,
    DOCX,
    LEGACY_DOC,
    UNSUPPORTED,
}

@Immutable
data class DocumentViewerRequest(
    val uriString: String,
    val displayName: String,
    val mimeType: String? = null,
) {
    val kind: DocumentKind
        get() = detectKind(displayName = displayName, mimeType = mimeType)

    companion object {
        const val MIME_PDF = "application/pdf"
        const val MIME_DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        const val MIME_DOC = "application/msword"

        val PICKER_MIME_TYPES = arrayOf(MIME_PDF, MIME_DOCX, MIME_DOC)

        fun detectKind(displayName: String?, mimeType: String?): DocumentKind {
            val cleanMime = mimeType?.lowercase(Locale.US)?.substringBefore(';')?.trim().orEmpty()
            val cleanName = displayName?.lowercase(Locale.US)?.trim().orEmpty()
            return when {
                cleanMime == MIME_PDF || cleanName.endsWith(".pdf") -> DocumentKind.PDF
                cleanMime == MIME_DOCX || cleanName.endsWith(".docx") -> DocumentKind.DOCX
                cleanMime == MIME_DOC || cleanName.endsWith(".doc") -> DocumentKind.LEGACY_DOC
                else -> DocumentKind.UNSUPPORTED
            }
        }

        fun isViewableInApp(displayName: String?, mimeType: String?): Boolean {
            return detectKind(displayName, mimeType) in setOf(
                DocumentKind.PDF,
                DocumentKind.DOCX,
                DocumentKind.LEGACY_DOC,
            )
        }
    }
}
