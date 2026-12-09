package com.convocraft.app.data.model

import android.net.Uri
import java.util.UUID

/**
 * A user-supplied input artifact. ConvoCraft accepts text, screenshots/photos, and PDFs/reports.
 */
sealed class AttachmentItem {
    abstract val id: String
    abstract val displayName: String

    data class TextInput(
        override val id: String = UUID.randomUUID().toString(),
        override val displayName: String = "Pasted text",
        val text: String,
    ) : AttachmentItem()

    data class ImageAttachment(
        override val id: String = UUID.randomUUID().toString(),
        override val displayName: String,
        val uri: Uri,
        val mimeType: String,
        val base64Jpeg: String,
        val widthPx: Int,
        val heightPx: Int,
        val sizeBytes: Long,
        val ocrText: String = "",
    ) : AttachmentItem()

    data class PdfAttachment(
        override val id: String = UUID.randomUUID().toString(),
        override val displayName: String,
        val uri: Uri,
        val pageCount: Int,
        val extractedText: String,
        /**
         * Rendered pages as base64 JPEGs for vision-model fallback (scanned PDFs / visual reports).
         * Capped to avoid oversized requests.
         */
        val renderedPagesBase64: List<String>,
        val sizeBytes: Long,
    ) : AttachmentItem()

    data class WebLinkAttachment(
        override val id: String = UUID.randomUUID().toString(),
        override val displayName: String,
        val url: String,
        val host: String,
        val extractedText: String,
    ) : AttachmentItem()

    fun isVisual(): Boolean = when (this) {
        is ImageAttachment -> true
        is PdfAttachment -> renderedPagesBase64.isNotEmpty()
        is TextInput -> false
        is WebLinkAttachment -> false
    }

    fun hasExtractedText(): Boolean = when (this) {
        is TextInput -> text.isNotBlank()
        is PdfAttachment -> extractedText.isNotBlank()
        is ImageAttachment -> ocrText.isNotBlank()
        is WebLinkAttachment -> extractedText.isNotBlank()
    }
}
