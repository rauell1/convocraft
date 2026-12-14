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

    data class ModelPreset(
        val id: String,
        val label: String,
        val supportsVision: Boolean = false,
    )

    val PRESETS: List<ModelPreset> = listOf(
        ModelPreset(
            id = "nvidia/nemotron-3.5-lightning-30b-a3b",
            label = "Nemotron 3.5 Lightning 30B",
            supportsVision = false,
        ),
        ModelPreset(
            id = "nvidia/nemotron-3.5-super-vl-120b-a12b",
            label = "Nemotron 3.5 Super VL 120B",
            supportsVision = true,
        ),
        ModelPreset(
            id = "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning",
            label = "Nemotron 3 Nano Omni 30B",
            supportsVision = true,
        ),
        ModelPreset(
            id = "minimaxai/minimax-m3.1-flash",
            label = "MiniMax M3.1 Flash",
            supportsVision = true,
        ),
    )

    /**
     * Models NVIDIA has retired (the API answers "DEGRADED function cannot be invoked").
     * A saved setting that still points at one of these is swapped for the current default.
     */
    val RETIRED_MODELS: Set<String> = setOf(
        "nvidia/nemotron-3.5-bolt-e4b",
        "mistralai/mistral-large-4-1t-a52b",
    )

    fun isRetired(modelId: String): Boolean = modelId.trim().lowercase() in RETIRED_MODELS

    /** Returns [modelId], or [default] when it is blank or a retired model. */
    fun replaceRetired(modelId: String?, default: String): String {
        val id = modelId?.trim().orEmpty()
        return if (id.isBlank() || isRetired(id)) default else id
    }

    data class RouteDecision(
        val model: String,
        val isMultimodal: Boolean,
        val reason: String,
    )

    private const val MIN_OCR_CHARS_FOR_FAST_TEXT = 20

    fun route(attachments: List<AttachmentItem>, settings: AppSettings): RouteDecision {
        val images = attachments.filterIsInstance<AttachmentItem.ImageAttachment>()
        val pdfs = attachments.filterIsInstance<AttachmentItem.PdfAttachment>()

        val hasImages = images.isNotEmpty()
        val hasPdf = pdfs.isNotEmpty()
        val hasPdfPages = pdfs.any { it.renderedPagesBase64.isNotEmpty() }

        // In Fast Mode, if every screenshot has readable on-device OCR text (and any PDF has extracted text),
        // route directly to the ultra-fast text model instead of uploading images to the 120B vision model.
        val allImagesHaveOcr = images.all { it.ocrText.trim().length >= MIN_OCR_CHARS_FOR_FAST_TEXT }
        val allPdfsHaveText = pdfs.all { it.extractedText.trim().length >= MIN_OCR_CHARS_FOR_FAST_TEXT }
        if (settings.fastMode && (hasImages || hasPdf) && allImagesHaveOcr && allPdfsHaveText) {
            return RouteDecision(
                model = settings.textModel.ifBlank { BuildConfig.DEFAULT_TEXT_MODEL },
                isMultimodal = false,
                reason = "Fast on-device OCR routed to text model",
            )
        }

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

    fun supportsVision(modelId: String): Boolean =
        PRESETS.firstOrNull { it.id.equals(modelId.trim(), ignoreCase = true) }?.supportsVision == true

    /**
     * Whether [fallbackModel] can take over a request routed by [route]: it must be set,
     * differ from the model that failed, and read images when the request carries them.
     */
    fun canFallback(route: RouteDecision, fallbackModel: String): Boolean {
        val fallback = fallbackModel.trim()
        if (fallback.isBlank()) return false
        if (fallback.equals(route.model.trim(), ignoreCase = true)) return false
        return !route.isMultimodal || supportsVision(fallback)
    }

    fun fallbackTextModel(settings: AppSettings): String {
        return settings.fallbackTextModel.ifBlank { BuildConfig.FALLBACK_TEXT_MODEL }
    }
}
