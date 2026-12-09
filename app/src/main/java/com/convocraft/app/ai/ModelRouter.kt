package com.convocraft.app.ai

import com.convocraft.app.BuildConfig
import com.convocraft.app.data.model.AttachmentItem
import com.convocraft.app.data.prefs.AppSettings

/**
 * Routes requests to the appropriate NVIDIA NIM model.
 *
 * - Text-only inputs -> fast text model ("Lightning 30B" class).
 * - Inputs containing images or PDFs/reports -> multimodal vision model ("Super VL 120B" class).
 */
object ModelRouter {

    data class RouteDecision(
        val model: String,
        val isMultimodal: Boolean,
        val reason: String,
    )

    fun route(attachments: List<AttachmentItem>, settings: AppSettings): RouteDecision {
        val hasImages = attachments.any { it is AttachmentItem.ImageAttachment }
        val hasPdfPages = attachments.any { it is AttachmentItem.PdfAttachment && it.renderedPagesBase64.isNotEmpty() }
        val hasPdf = attachments.any { it is AttachmentItem.PdfAttachment }

        val needsVision = hasImages || hasPdfPages || hasPdf

        return if (needsVision) {
            RouteDecision(
                model = settings.visionModel.ifBlank { BuildConfig.DEFAULT_VISION_MODEL },
                isMultimodal = true,
                reason = when {
                    hasImages && hasPdf -> "Images and PDF/report attachments detected"
                    hasImages -> "Image/screenshot attachments detected"
                    hasPdfPages -> "PDF/report with rendered pages detected"
                    else -> "PDF/report attachment detected"
                },
            )
        } else {
            RouteDecision(
                model = settings.textModel.ifBlank { BuildConfig.DEFAULT_TEXT_MODEL },
                isMultimodal = false,
                reason = "Text-only input",
            )
        }
    }

    fun fallbackTextModel(settings: AppSettings): String {
        return settings.fallbackTextModel.ifBlank { BuildConfig.FALLBACK_TEXT_MODEL }
    }
}
