package com.convocraft.app.ai

import kotlin.jvm.Volatile
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.convocraft.app.data.model.AttachmentItem
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Turns user-selected images and PDFs into model-ready payloads.
 *
 * - Images are resized/compressed to JPEG and base64-encoded.
 * - PDFs get text extraction (PdfBox-Android) AND rendered page images (PdfRenderer)
 *   so both text-heavy and scanned/visual documents work.
 */
class DocumentProcessor(private val context: Context) {

    private val appContext = context.applicationContext

    companion object {
        private const val MAX_IMAGE_DIM_PX = 1024
        private const val MAX_PDF_RENDER_DIM_PX = 1024
        private const val JPEG_QUALITY = 72
        private const val PDF_RENDER_JPEG_QUALITY = 72
        private const val MAX_PDF_PAGES_TO_RENDER = 4
        private const val MAX_PDF_TEXT_CHARS = 30_000
        private const val MAX_PDF_PAGES_FOR_TEXT = 20
        private const val MAX_OCR_CHARS = 8_000

        @Volatile
        private var pdfBoxInitialized = false

        fun ensurePdfBoxInitialized(context: Context) {
            if (!pdfBoxInitialized) {
                synchronized(this) {
                    if (!pdfBoxInitialized) {
                        try {
                            PDFBoxResourceLoader.init(context.applicationContext)
                        } catch (_: Throwable) {
                            // Initialization failure is handled gracefully at extraction time.
                        }
                        pdfBoxInitialized = true
                    }
                }
            }
        }
    }

    suspend fun processImage(uri: Uri): AttachmentItem.ImageAttachment = withContext(Dispatchers.IO) {
        val name = queryDisplayName(uri) ?: "image.jpg"
        val mime = appContext.contentResolver.getType(uri) ?: guessMimeType(name)
        val sizeBytes = querySizeBytes(uri)

        val bitmap = decodeBitmap(uri, MAX_IMAGE_DIM_PX)
            ?: error("Couldn't read image. Try a different file.")
        try {
            val ocrText = runOnDeviceOcr(bitmap)
            val base64 = bitmap.toJpegBase64(JPEG_QUALITY)
            AttachmentItem.ImageAttachment(
                displayName = name,
                uri = uri,
                mimeType = mime,
                base64Jpeg = base64,
                widthPx = bitmap.width,
                heightPx = bitmap.height,
                sizeBytes = sizeBytes,
                ocrText = ocrText,
            )
        } finally {
            bitmap.recycle()
        }
    }

    private suspend fun runOnDeviceOcr(bitmap: Bitmap): String {
        return try {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val image = InputImage.fromBitmap(bitmap, 0)
            val imgWidth = bitmap.width.toFloat().coerceAtLeast(1f)
            val isPortrait = bitmap.height > bitmap.width
            val text = suspendCancellableCoroutine<String> { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        val ordered = result.textBlocks
                            .sortedWith(compareBy({ it.boundingBox?.top ?: 0 }, { it.boundingBox?.left ?: 0 }))
                            .mapNotNull { block ->
                                val raw = block.text.trim()
                                if (raw.isBlank()) return@mapNotNull null
                                val box = block.boundingBox
                                if (isPortrait && box != null) {
                                    val leftRatio = box.left / imgWidth
                                    val rightRatio = box.right / imgWidth
                                    val prefix = when {
                                        leftRatio >= 0.16f && rightRatio >= 0.80f -> "[ME] "
                                        leftRatio <= 0.22f && rightRatio <= 0.85f -> "[THEM] "
                                        else -> ""
                                    }
                                    prefix + raw
                                } else {
                                    raw
                                }
                            }
                            .joinToString("\n")
                            .trim()
                        if (cont.isActive) cont.resume(ordered.take(MAX_OCR_CHARS))
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume("")
                    }
            }
            recognizer.close()
            text
        } catch (_: Throwable) {
            ""
        }
    }

    suspend fun processPdf(uri: Uri): AttachmentItem.PdfAttachment = withContext(Dispatchers.IO) {
        ensurePdfBoxInitialized(appContext)
        val name = queryDisplayName(uri) ?: "document.pdf"
        val sizeBytes = querySizeBytes(uri)

        val extractedText = extractPdfText(uri)
        val renderedPages = renderPdfPages(uri)

        val pageCount = queryPdfPageCount(uri).takeIf { it > 0 }
            ?: max(renderedPages.size, if (extractedText.isNotBlank()) 1 else 0)

        AttachmentItem.PdfAttachment(
            displayName = name,
            uri = uri,
            pageCount = pageCount,
            extractedText = extractedText,
            renderedPagesBase64 = renderedPages,
            sizeBytes = sizeBytes,
        )
    }

    // ---- Image helpers ----

    private fun decodeBitmap(uri: Uri, maxDim: Int): Bitmap? {
        // First pass: bounds
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openInputStream(uri)?.use {
            android.graphics.BitmapFactory.decodeStream(it, null, bounds)
        }
        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 0 || srcH <= 0) {
            // Fallback: try decoding directly
            return openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it)
            }?.let { scaleBitmap(it, maxDim) }
        }

        var sample = 1
        var halfW = srcW / 2
        var halfH = srcH / 2
        while ((halfW / sample) >= maxDim && (halfH / sample) >= maxDim) {
            sample *= 2
        }

        val opts = android.graphics.BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = openInputStream(uri)?.use {
            android.graphics.BitmapFactory.decodeStream(it, null, opts)
        } ?: return null

        // Fix orientation for common camera images.
        val rotated = applyExifRotation(uri, decoded)
        return scaleBitmap(rotated, maxDim)
    }

    private fun applyExifRotation(uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = try {
            openInputStream(uri)?.use { input ->
                val exif = androidx.exifinterface.media.ExifInterface(input)
                exif.getAttributeInt(
                    androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION,
                    androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL,
                )
            } ?: androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL
        } catch (_: Throwable) {
            androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL
        }

        val degrees = when (orientation) {
            androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return bitmap

        val matrix = Matrix().apply { postRotate(degrees) }
        return try {
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated != bitmap) bitmap.recycle()
            rotated
        } catch (_: Throwable) {
            bitmap
        }
    }

    private fun scaleBitmap(source: Bitmap, maxDim: Int): Bitmap {
        val w = source.width
        val h = source.height
        val largest = max(w, h)
        if (largest <= maxDim) return source
        val scale = maxDim.toFloat() / largest.toFloat()
        val newW = (w * scale).roundToInt().coerceAtLeast(1)
        val newH = (h * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(source, newW, newH, true)
        if (scaled != source) source.recycle()
        return scaled
    }

    private fun Bitmap.toJpegBase64(quality: Int): String {
        val out = ByteArrayOutputStream()
        this.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    // ---- PDF helpers ----

    private fun extractPdfText(uri: Uri): String {
        return try {
            openInputStream(uri)?.use { input ->
                PDDocument.load(input).use { doc ->
                    val stripper = PDFTextStripper().apply {
                        startPage = 1
                        endPage = min(doc.numberOfPages, MAX_PDF_PAGES_FOR_TEXT)
                    }
                    val raw = stripper.getText(doc).orEmpty()
                    normalizeExtractedText(raw)
                }
            }.orEmpty()
        } catch (_: Throwable) {
            // If PdfBox can't parse this PDF, we still have rendered pages for vision.
            ""
        }
    }

    private fun normalizeExtractedText(text: String): String {
        val normalized = text
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
        if (normalized.length <= MAX_PDF_TEXT_CHARS) return normalized
        return normalized.take(MAX_PDF_TEXT_CHARS) + "\n\n[Text truncated for length; remaining pages were still rendered for visual analysis.]"
    }

    private fun queryPdfPageCount(uri: Uri): Int {
        return try {
            appContext.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                PdfRenderer(pfd).use { renderer -> renderer.pageCount }
            } ?: 0
        } catch (_: Throwable) {
            0
        }
    }

    private fun renderPdfPages(uri: Uri): List<String> {
        return try {
            val pfd = appContext.contentResolver.openFileDescriptor(uri, "r") ?: return emptyList()
            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    if (renderer.pageCount <= 0) return emptyList()
                    val pagesToRender = min(renderer.pageCount, MAX_PDF_PAGES_TO_RENDER)
                    val result = ArrayList<String>(pagesToRender)
                    for (index in 0 until pagesToRender) {
                        renderer.openPage(index).use { page ->
                            val bitmap = renderPageToBitmap(page, MAX_PDF_RENDER_DIM_PX)
                            try {
                                result.add(bitmap.toJpegBase64(PDF_RENDER_JPEG_QUALITY))
                            } finally {
                                bitmap.recycle()
                            }
                        }
                    }
                    result
                }
            }
        } catch (_: Throwable) {
            // Rendering failed; text extraction may still be available.
            emptyList()
        }
    }

    private fun renderPageToBitmap(page: PdfRenderer.Page, maxDim: Int): Bitmap {
        val srcW = page.width
        val srcH = page.height
        val largest = max(srcW, srcH).coerceAtLeast(1)
        val scale = min(1.0f, maxDim.toFloat() / largest.toFloat())
        val outW = (srcW * scale).roundToInt().coerceAtLeast(1)
        val outH = (srcH * scale).roundToInt().coerceAtLeast(1)

        val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        // White background so transparent PDF pages render legibly.
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        return bitmap
    }

    // ---- URI helpers ----

    private fun openInputStream(uri: Uri): InputStream? {
        return try {
            appContext.contentResolver.openInputStream(uri)
        } catch (_: Throwable) {
            null
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        } catch (_: Throwable) {
            null
        } ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun querySizeBytes(uri: Uri): Long {
        return try {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getLong(idx) else 0L
            } ?: 0L
        } catch (_: Throwable) {
            0L
        }
    }

    private fun guessMimeType(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".gif") -> "image/gif"
            lower.endsWith(".heic") -> "image/heic"
            lower.endsWith(".pdf") -> "application/pdf"
            else -> "image/jpeg"
        }
    }
}
