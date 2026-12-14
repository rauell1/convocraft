package com.convocraft.app.ai

import com.convocraft.app.BuildConfig
import com.convocraft.app.data.model.AiReplyResponse
import com.convocraft.app.data.model.AttachmentItem
import com.convocraft.app.data.model.ReplyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

class NvidiaApiException(
    val statusCode: Int,
    override val message: String,
    val isRetryable: Boolean = false,
    /** The model answered, but the answer could not be turned into replies. */
    val isScrambled: Boolean = false,
) : Exception(message)

/**
 * Optional request settings some models reject with HTTP 400 or 422. When that happens the
 * request is retried without one setting at a time (JSON mode first, then the thinking
 * switch), and a setting is only remembered as unsupported for a model once the retry
 * without it succeeds, so an unrelated 400 never disables anything.
 */
internal object RequestFeatures {

    data class Flags(val jsonFormat: Boolean, val thinkingSwitch: Boolean)

    private val noJsonFormat = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val noThinkingSwitch = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun initial(model: String, thinkingApplicable: Boolean): Flags {
        val key = model.trim().lowercase()
        return Flags(
            jsonFormat = key !in noJsonFormat,
            thinkingSwitch = thinkingApplicable && key !in noThinkingSwitch,
        )
    }

    /** The settings to retry with after [statusCode], or null when a retry would not help. */
    fun nextAttempt(statusCode: Int, current: Flags): Flags? {
        if (statusCode != 400 && statusCode != 422) return null
        return when {
            current.jsonFormat -> current.copy(jsonFormat = false)
            current.thinkingSwitch -> current.copy(thinkingSwitch = false)
            else -> null
        }
    }

    /** Called after a retry with [worked] succeeded where [first] was rejected. */
    fun remember(model: String, first: Flags, worked: Flags) {
        val key = model.trim().lowercase()
        if (first.jsonFormat && !worked.jsonFormat) noJsonFormat += key
        if (first.thinkingSwitch && !worked.thinkingSwitch) noThinkingSwitch += key
    }

    /** True when parsing left nothing usable, so the placeholder draft would be shown. */
    fun isScrambled(response: AiReplyResponse): Boolean =
        response.options.size == 1 &&
            response.options.first().riskFlags.contains(GENERATION_ERROR_FLAG)

    internal fun resetForTests() {
        noJsonFormat.clear()
        noThinkingSwitch.clear()
    }

    const val GENERATION_ERROR_FLAG = "Generation error"
}

data class GenerationRequest(
    val apiKey: String,
    val model: String,
    val systemPrompt: String,
    val userPrompt: String,
    val attachments: List<AttachmentItem>,
    val isMultimodal: Boolean,
    val temperature: Double = 0.7,
    val maxTokens: Int = 1024,
    val fastMode: Boolean = true,
)

data class GenerationResult(
    val response: AiReplyResponse,
    val rawContent: String,
    val modelUsed: String,
)

/**
 * Minimal NVIDIA NIM chat-completions client using the OpenAI-compatible API.
 */
class NvidiaApiClient {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        // Never log bodies in production; headers are enough for debugging.
        level = HttpLoggingInterceptor.Level.BASIC
        redactHeader("Authorization")
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(5, 5, TimeUnit.MINUTES))
        .retryOnConnectionFailure(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .callTimeout(90, TimeUnit.SECONDS)
        .addInterceptor(loggingInterceptor)
        .build()

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val MAX_IMAGE_PARTS = 4
        private const val MAX_RETRIES = 1
        private const val MAX_SUMMARY_CHARS = 500
    }

    suspend fun generate(request: GenerationRequest): GenerationResult = withContext(Dispatchers.IO) {
        require(request.apiKey.isNotBlank()) { "NVIDIA API key is missing." }
        require(request.model.isNotBlank()) { "Model is missing." }

        var lastError: Exception? = null
        for (attempt in 0..MAX_RETRIES) {
            try {
                return@withContext executeWithFeatureFallback(request)
            } catch (e: NvidiaApiException) {
                lastError = e
                val shouldRetry = e.isRetryable && attempt < MAX_RETRIES
                if (!shouldRetry) throw e
                delay(backoffMs(attempt))
            } catch (e: SocketTimeoutException) {
                lastError = e
                if (attempt >= MAX_RETRIES) {
                    throw NvidiaApiException(
                        statusCode = 0,
                        message = "The request timed out. The model may be busy, so please try again.",
                        isRetryable = true,
                    )
                }
                delay(backoffMs(attempt))
            } catch (e: IOException) {
                lastError = e
                if (attempt >= MAX_RETRIES) {
                    throw NvidiaApiException(
                        statusCode = 0,
                        message = "Network error. Check your connection and try again.",
                        isRetryable = true,
                    )
                }
                delay(backoffMs(attempt))
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                lastError = e
                if (attempt >= MAX_RETRIES) {
                    throw NvidiaApiException(
                        statusCode = 0,
                        message = e.message?.take(200)?.ifBlank { "Unexpected error while generating replies." }
                            ?: "Unexpected error while generating replies.",
                        isRetryable = false,
                    )
                }
                delay(backoffMs(attempt))
            }
        }
        throw (lastError ?: NvidiaApiException(0, "Unknown error", false))
    }

    suspend fun testConnection(apiKey: String, model: String): String = withContext(Dispatchers.IO) {
        val resolvedModel = model.ifBlank { BuildConfig.DEFAULT_TEXT_MODEL }
        val requestBody = buildJsonObject {
            put("model", resolvedModel)
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", "Reply with the single word: OK")
                })
            })
            put("max_tokens", 8)
            put("temperature", 0)
            put("stream", false)
            if (supportsThinkingToggle(resolvedModel)) {
                put("chat_template_kwargs", buildJsonObject {
                    put("enable_thinking", false)
                })
            }
        }

        val httpRequest = Request.Builder()
            .url("${BuildConfig.NIM_BASE_URL}/chat/completions")
            .addHeader("Authorization", "Bearer ${apiKey.trim()}")
            .addHeader("Content-Type", "application/json")
            .post(json.encodeToString(JsonObject.serializer(), requestBody).toRequestBody(JSON_MEDIA_TYPE))
            .build()

        client.newCall(httpRequest).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw NvidiaApiException(
                    statusCode = response.code,
                    message = friendlyApiError(response.code, body),
                    isRetryable = response.code == 429 || response.code >= 500,
                )
            }
            val content = extractContent(body)
            if (content.isBlank()) {
                // Some models may return structured content; a 200 with a body is still success.
                return@withContext "Connected successfully."
            }
            return@withContext "Connected successfully (${model.ifBlank { BuildConfig.DEFAULT_TEXT_MODEL }})."
        }
    }

    private fun executeWithFeatureFallback(request: GenerationRequest): GenerationResult {
        val first = RequestFeatures.initial(
            model = request.model,
            thinkingApplicable = request.fastMode && supportsThinkingToggle(request.model),
        )
        var flags = first
        while (true) {
            try {
                val result = executeOnce(request, flags)
                if (flags != first) RequestFeatures.remember(request.model, first, flags)
                return result
            } catch (e: NvidiaApiException) {
                flags = RequestFeatures.nextAttempt(e.statusCode, flags) ?: throw e
            }
        }
    }

    private fun executeOnce(
        request: GenerationRequest,
        flags: RequestFeatures.Flags,
    ): GenerationResult {
        val payload = buildPayload(
            request = request,
            includeThinkingKwargs = flags.thinkingSwitch,
            includeJsonFormat = flags.jsonFormat,
        )
        val httpRequest = Request.Builder()
            .url("${BuildConfig.NIM_BASE_URL}/chat/completions")
            .addHeader("Authorization", "Bearer ${request.apiKey.trim()}")
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "text/event-stream, application/json")
            .post(json.encodeToString(JsonObject.serializer(), payload).toRequestBody(JSON_MEDIA_TYPE))
            .build()

        client.newCall(httpRequest).execute().use { response ->
            if (!response.isSuccessful) {
                val body = response.body?.string().orEmpty()
                throw NvidiaApiException(
                    statusCode = response.code,
                    message = friendlyApiError(response.code, body),
                    isRetryable = response.code == 429 || response.code >= 500,
                )
            }

            val contentType = response.header("Content-Type").orEmpty().lowercase()
            val content = if (contentType.contains("text/event-stream")) {
                readSseStream(response.body)
            } else {
                val body = response.body?.string().orEmpty()
                if (body.trimStart().startsWith("data:")) {
                    parseSseText(body)
                } else {
                    extractContent(body)
                }
            }

            if (content.isBlank()) {
                throw NvidiaApiException(
                    statusCode = response.code,
                    message = "The model returned an empty response. Try again or switch models in Settings.",
                    isRetryable = true,
                )
            }

            val parsed = parseReplyResponse(content)
            if (RequestFeatures.isScrambled(parsed)) {
                // Not retried on the same model here: the caller switches to the fallback
                // model straight away, which is faster than asking the same model again.
                throw NvidiaApiException(
                    statusCode = response.code,
                    message = "The model returned a scrambled answer. Tap send again or switch models in Settings.",
                    isScrambled = true,
                )
            }

            return GenerationResult(
                response = parsed,
                rawContent = content,
                modelUsed = request.model,
            )
        }
    }

    private fun readSseStream(body: okhttp3.ResponseBody?): String {
        if (body == null) return ""
        val sb = StringBuilder()
        body.charStream().buffered().use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                val trimmed = line.trim()
                if (!trimmed.startsWith("data:")) continue
                val data = trimmed.removePrefix("data:").trim()
                if (data == "[DONE]") break
                if (data.isBlank()) continue
                extractDeltaContent(data)?.let { sb.append(it) }
            }
        }
        return sb.toString().trim()
    }

    private fun parseSseText(raw: String): String {
        val sb = StringBuilder()
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (!trimmed.startsWith("data:")) return@forEach
            val data = trimmed.removePrefix("data:").trim()
            if (data == "[DONE]" || data.isBlank()) return@forEach
            extractDeltaContent(data)?.let { sb.append(it) }
        }
        return sb.toString().trim()
    }

    private fun extractDeltaContent(chunkJson: String): String? {
        return try {
            val root = json.parseToJsonElement(chunkJson).jsonObject
            val choices = root["choices"]?.jsonArray ?: return null
            if (choices.isEmpty()) return null
            val first = choices[0].jsonObject
            val delta = first["delta"]?.jsonObject
                ?: first["message"]?.jsonObject
                ?: return null
            val contentElement = delta["content"] ?: return null
            when (contentElement) {
                is JsonPrimitive -> contentElement.contentOrNull
                is JsonArray -> contentElement.mapNotNull { part ->
                    (part as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull
                }.joinToString("")
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun supportsThinkingToggle(model: String): Boolean {
        val lower = model.lowercase()
        return lower.contains("nemotron") || lower.contains("qwen") || lower.contains("deepseek")
    }

    private fun buildPayload(
        request: GenerationRequest,
        includeThinkingKwargs: Boolean = true,
        includeJsonFormat: Boolean = true,
    ): JsonObject {
        return buildJsonObject {
            put("model", request.model)
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", request.systemPrompt)
                })
                add(buildUserMessage(request))
            })
            put("temperature", request.temperature)
            put("top_p", 0.9)
            put("max_tokens", request.maxTokens)
            put("stream", true)
            if (includeJsonFormat) {
                put("response_format", buildJsonObject {
                    put("type", "json_object")
                })
            }
            if (includeThinkingKwargs) {
                put("chat_template_kwargs", buildJsonObject {
                    put("enable_thinking", false)
                })
            }
        }
    }

    private fun buildUserMessage(request: GenerationRequest): JsonObject {
        val imageParts = collectImageDataUrls(request.attachments)

        // Use multimodal content array when we have images; otherwise plain string.
        return if (request.isMultimodal && imageParts.isNotEmpty()) {
            buildJsonObject {
                put("role", "user")
                put("content", buildJsonArray {
                    add(buildJsonObject {
                        put("type", "text")
                        put("text", request.userPrompt)
                    })
                    imageParts.take(MAX_IMAGE_PARTS).forEach { dataUrl ->
                        add(buildJsonObject {
                            put("type", "image_url")
                            put("image_url", buildJsonObject {
                                put("url", dataUrl)
                            })
                        })
                    }
                })
            }
        } else {
            buildJsonObject {
                put("role", "user")
                put("content", request.userPrompt)
            }
        }
    }

    private fun collectImageDataUrls(attachments: List<AttachmentItem>): List<String> {
        val urls = mutableListOf<String>()
        attachments.forEach { item ->
            when (item) {
                is AttachmentItem.ImageAttachment -> {
                    urls += "data:image/jpeg;base64,${item.base64Jpeg}"
                }
                is AttachmentItem.PdfAttachment -> {
                    item.renderedPagesBase64.forEach { pageBase64 ->
                        urls += "data:image/jpeg;base64,$pageBase64"
                    }
                }
                is AttachmentItem.TextInput -> Unit
                is AttachmentItem.WebLinkAttachment -> Unit
            }
        }
        return urls.take(MAX_IMAGE_PARTS)
    }

    private fun extractContent(responseBody: String): String {
        return try {
            val root = json.parseToJsonElement(responseBody).jsonObject
            val choices = root["choices"]?.jsonArray ?: return ""
            if (choices.isEmpty()) return ""
            val first = choices[0].jsonObject
            val message = first["message"]?.jsonObject ?: return ""
            val contentElement = message["content"] ?: return ""

            when (contentElement) {
                is JsonPrimitive -> contentElement.contentOrNull.orEmpty()
                is JsonArray -> {
                    // Some models return content as an array of parts.
                    contentElement.mapNotNull { part ->
                        val obj = part as? JsonObject ?: return@mapNotNull null
                        val type = obj["type"]?.jsonPrimitive?.contentOrNull
                        when (type) {
                            "text" -> obj["text"]?.jsonPrimitive?.contentOrNull
                            else -> obj["text"]?.jsonPrimitive?.contentOrNull
                        }
                    }.joinToString("\n").trim()
                }
                is JsonObject -> {
                    contentElement["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                }
                else -> ""
            }
        } catch (_: Exception) {
            ""
        }
    }

    fun parseReplyResponse(raw: String): AiReplyResponse {
        val withoutThink = raw.replace(Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE), "").trim()
        val cleaned = stripCodeFences(withoutThink).trim()

        // Strict decode, then structural repair, then regex salvage of the replies.
        ModelJsonRepair.parse(cleaned)?.let { return normalize(it) }

        // Nothing reply-shaped in there. Never show raw JSON to the user.
        val looksLikeJson = cleaned.trimStart().startsWith("{") || cleaned.contains("\"options\"")
        if (looksLikeJson) {
            return normalize(
                AiReplyResponse(
                    contextSummary = "The coach's answer came back garbled.",
                    coachMessage = "That answer came back scrambled on my end. Tap send again and I'll redo it.",
                    options = emptyList(),
                ),
            )
        }

        // Plain prose: the model answered without JSON, so use the text as a single draft.
        val fallbackText = ModelJsonRepair.humanizeDashes(cleaned.ifBlank { raw.trim() })
        return AiReplyResponse(
            contextSummary = "Draft generated from model response.",
            options = listOf(
                ReplyOption(
                    toneLabel = "Draft",
                    replyText = fallbackText,
                    strategyNote = "The model returned unstructured text; review before sending.",
                    riskFlags = listOf("Unstructured model output"),
                ),
            ),
        )
    }

    private fun normalize(response: AiReplyResponse): AiReplyResponse {
        val cleanedOptions = response.options
            .map { option ->
                option.copy(
                    toneLabel = option.toneLabel.ifBlank { "Option" }.trim(),
                    replyText = option.replyText.trim(),
                    strategyNote = option.strategyNote.trim(),
                    riskFlags = option.riskFlags.map { it.trim() }.filter { it.isNotBlank() },
                )
            }
            .filter { it.replyText.isNotBlank() }
            .take(3)

        val finalOptions = cleanedOptions.ifEmpty {
            listOf(
                ReplyOption(
                    toneLabel = "Draft",
                    replyText = "I couldn't generate a clean draft. Please try again with a bit more context.",
                    strategyNote = "The model response was empty after parsing.",
                    riskFlags = listOf(RequestFeatures.GENERATION_ERROR_FLAG),
                ),
            )
        }

        fun cleanList(items: List<String>, max: Int, maxChars: Int): List<String> = items
            .map { it.trim().trim('"') }
            .filter { it.isNotBlank() && it.length <= maxChars }
            .distinctBy { it.lowercase() }
            .take(max)

        val vibe = response.vibe
            ?.let { it.copy(label = it.label.trim(), score = it.score.coerceIn(-1, 100)) }
            ?.takeIf { it.label.isNotBlank() || it.score >= 0 }

        return response.copy(
            contextSummary = response.contextSummary.trim(),
            options = finalOptions,
            coachMessage = response.coachMessage.trim(),
            vibe = vibe,
            followUpQuestions = cleanList(response.followUpQuestions, max = 3, maxChars = 160),
            quickActions = cleanList(response.quickActions, max = 4, maxChars = 40),
            newFacts = cleanList(response.newFacts, max = 4, maxChars = 140),
            chatSummary = response.chatSummary.trim().take(MAX_SUMMARY_CHARS),
        )
    }

    private fun stripCodeFences(text: String): String {
        val trimmed = text.trim()
        val fencePattern = Regex("^```(?:json)?\\s*([\\s\\S]*?)\\s*```$", RegexOption.IGNORE_CASE)
        val match = fencePattern.find(trimmed)
        if (match != null) return match.groupValues[1].trim()

        // Also handle cases where fences appear but with extra text around.
        if (trimmed.startsWith("```")) {
            return trimmed
                .removePrefix("```json")
                .removePrefix("```JSON")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        }
        return trimmed
    }

    private fun backoffMs(attempt: Int): Long {
        return when (attempt) {
            0 -> 1_000L
            1 -> 2_500L
            else -> 4_000L
        }
    }

    private fun friendlyApiError(code: Int, body: String): String {
        val detail = extractApiErrorDetail(body)
        return when (code) {
            400 -> "The request was rejected by the model API${detail?.let { ": $it" } ?: ". Try a shorter message or different attachment."}"
            401, 403 -> "NVIDIA API key is invalid or unauthorized. Check your key in Settings."
            404 -> "The selected model was not found. Check the model name in Settings."
            408 -> "The model request timed out. Please try again."
            413 -> "The request was too large. Try fewer/smaller attachments or a shorter message."
            422 -> "The model couldn't process this request${detail?.let { ": $it" } ?: ". Try simplifying the input."}"
            429 -> "Rate limit reached on the NVIDIA API. Wait a moment and try again."
            in 500..599 -> "NVIDIA API server error ($code). Please try again shortly."
            else -> "NVIDIA API error ($code)${detail?.let { ": $it" } ?: "."}"
        }
    }

    private fun extractApiErrorDetail(body: String): String? {
        if (body.isBlank()) return null
        return try {
            val root = json.parseToJsonElement(body).jsonObject
            val detail = root["detail"]
            when (detail) {
                is JsonPrimitive -> detail.contentOrNull?.take(180)
                is JsonObject -> detail["msg"]?.jsonPrimitive?.contentOrNull?.take(180)
                    ?: detail["message"]?.jsonPrimitive?.contentOrNull?.take(180)
                is JsonArray -> detail.firstOrNull()?.jsonObject?.get("msg")?.jsonPrimitive?.contentOrNull?.take(180)
                else -> {
                    root["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull?.take(180)
                        ?: root["message"]?.jsonPrimitive?.contentOrNull?.take(180)
                }
            }
        } catch (_: Exception) {
            null
        }
    }
}
