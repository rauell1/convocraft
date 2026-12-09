package com.convocraft.app.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.convocraft.app.ai.DocumentProcessor
import com.convocraft.app.ai.GenerationRequest
import com.convocraft.app.ai.ModelRouter
import com.convocraft.app.ai.NvidiaApiClient
import com.convocraft.app.ai.NvidiaApiException
import com.convocraft.app.ai.PromptBuilder
import com.convocraft.app.ai.ToneControls
import com.convocraft.app.ai.WebContextFetcher
import com.convocraft.app.ai.WebSearchResult
import com.convocraft.app.data.db.ConversationDao
import com.convocraft.app.data.db.ConversationSessionEntity
import com.convocraft.app.data.db.DraftReplyEntity
import com.convocraft.app.data.model.AttachmentItem
import com.convocraft.app.data.model.ConversationMode
import com.convocraft.app.data.model.ReplyOption
import com.convocraft.app.data.prefs.AppPreferences
import com.convocraft.app.privacy.PiiRedactor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

data class CoachUiState(
    val mode: ConversationMode = ConversationMode.PROFESSIONAL,
    val tone: ToneControls = ToneControls(tonePreset = ConversationMode.PROFESSIONAL.defaultTone),
    val inputText: String = "",
    val contextNote: String = "",
    val attachments: List<AttachmentItem> = emptyList(),
    val isProcessingAttachment: Boolean = false,
    val isGenerating: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val options: List<ReplyOption> = emptyList(),
    val contextSummary: String = "",
    val lastModelUsed: String = "",
    val activeSessionId: String? = null,
    val showContextField: Boolean = false,
    val webSearchEnabled: Boolean = false,
    val webSearchQuery: String = "",
    val recentLinks: List<String> = emptyList(),
)

class CoachViewModel(
    private val appPreferences: AppPreferences,
    private val documentProcessor: DocumentProcessor,
    private val webContextFetcher: WebContextFetcher,
    private val nvidiaApiClient: NvidiaApiClient,
    private val conversationDao: ConversationDao,
) : ViewModel() {

    private val _uiState = MutableStateFlow(CoachUiState())
    val uiState: StateFlow<CoachUiState> = _uiState.asStateFlow()

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    init {
        viewModelScope.launch {
            val settings = appPreferences.getSettings()
            _uiState.update { state ->
                val mode = settings.defaultMode
                state.copy(
                    mode = mode,
                    tone = state.tone.copy(tonePreset = mode.defaultTone),
                    recentLinks = settings.recentLinks,
                )
            }
        }
    }

    fun onModeSelected(mode: ConversationMode) {
        _uiState.update { state ->
            state.copy(
                mode = mode,
                tone = if (state.tone.tonePreset in state.mode.tonePresets || state.tone.tonePreset == state.mode.defaultTone) {
                    state.tone.copy(tonePreset = mode.defaultTone)
                } else {
                    state.tone.copy(tonePreset = mode.defaultTone)
                },
                errorMessage = null,
            )
        }
    }

    fun onInputTextChanged(value: String) {
        _uiState.update { it.copy(inputText = value, errorMessage = null) }
    }

    fun onContextNoteChanged(value: String) {
        _uiState.update { it.copy(contextNote = value) }
    }

    fun onTonePresetSelected(preset: String) {
        _uiState.update { it.copy(tone = it.tone.copy(tonePreset = preset)) }
    }

    fun onWarmthChanged(value: Int) {
        _uiState.update { it.copy(tone = it.tone.copy(warmth = value.coerceIn(0, 100))) }
    }

    fun onDirectnessChanged(value: Int) {
        _uiState.update { it.copy(tone = it.tone.copy(directness = value.coerceIn(0, 100))) }
    }

    fun onLengthChanged(value: Int) {
        _uiState.update { it.copy(tone = it.tone.copy(length = value.coerceIn(0, 100))) }
    }

    fun onPlayfulnessChanged(value: Int) {
        _uiState.update { it.copy(tone = it.tone.copy(playfulness = value.coerceIn(0, 100))) }
    }

    fun toggleContextField() {
        _uiState.update { it.copy(showContextField = !it.showContextField) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun clearInfo() {
        _uiState.update { it.copy(infoMessage = null) }
    }

    fun removeAttachment(id: String) {
        _uiState.update { state ->
            state.copy(attachments = state.attachments.filterNot { it.id == id })
        }
    }

    fun clearDraft() {
        _uiState.update {
            CoachUiState(
                mode = it.mode,
                tone = ToneControls(tonePreset = it.mode.defaultTone),
                showContextField = it.showContextField,
                webSearchEnabled = it.webSearchEnabled,
                recentLinks = it.recentLinks,
            )
        }
    }

    fun toggleWebSearch() {
        _uiState.update { it.copy(webSearchEnabled = !it.webSearchEnabled) }
    }

    fun onWebSearchQueryChanged(query: String) {
        _uiState.update { it.copy(webSearchQuery = query) }
    }

    fun addWebLink(rawUrl: String) {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingAttachment = true, errorMessage = null) }
            try {
                val attachment = webContextFetcher.crawlUrl(trimmed)
                appPreferences.addRecentLink(attachment.url)
                val updatedRecent = (listOf(attachment.url) + _uiState.value.recentLinks
                    .filterNot { it.equals(attachment.url, ignoreCase = true) }).take(5)
                _uiState.update { state ->
                    state.copy(
                        attachments = state.attachments.filterNot {
                            it is AttachmentItem.WebLinkAttachment && it.url.equals(attachment.url, ignoreCase = true)
                        } + attachment,
                        recentLinks = updatedRecent,
                        isProcessingAttachment = false,
                        infoMessage = "Link crawled: ${attachment.displayName}",
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isProcessingAttachment = false,
                        errorMessage = e.message ?: "Couldn't crawl that link.",
                    )
                }
            }
        }
    }

    fun consumeSharedContent(text: String?, imageUris: List<Uri>, pdfUris: List<Uri>) {
        if (!text.isNullOrBlank()) {
            val trimmed = text.trim()
            val looksLikeSingleUrl = !trimmed.contains('\n') &&
                !trimmed.contains(' ') &&
                (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true))
            if (looksLikeSingleUrl) {
                addWebLink(trimmed)
            } else {
                _uiState.update { state ->
                    val merged = if (state.inputText.isBlank()) trimmed else state.inputText + "\n\n" + trimmed
                    state.copy(inputText = merged, errorMessage = null)
                }
            }
        }
        imageUris.forEach { addImageAttachment(it) }
        pdfUris.forEach { addPdfAttachment(it) }
    }

    fun addImageAttachment(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingAttachment = true, errorMessage = null) }
            try {
                val attachment = documentProcessor.processImage(uri)
                _uiState.update { state ->
                    state.copy(
                        attachments = state.attachments + attachment,
                        isProcessingAttachment = false,
                        infoMessage = "Image attached: ${attachment.displayName}",
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isProcessingAttachment = false,
                        errorMessage = e.message ?: "Couldn't attach the image.",
                    )
                }
            }
        }
    }

    fun addPdfAttachment(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingAttachment = true, errorMessage = null) }
            try {
                val attachment = documentProcessor.processPdf(uri)
                val info = buildString {
                    append("PDF attached: ${attachment.displayName}")
                    if (attachment.extractedText.isBlank() && attachment.renderedPagesBase64.isNotEmpty()) {
                        append(" (scanned, using visual analysis)")
                    }
                }
                _uiState.update { state ->
                    state.copy(
                        attachments = state.attachments + attachment,
                        isProcessingAttachment = false,
                        infoMessage = info,
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isProcessingAttachment = false,
                        errorMessage = e.message ?: "Couldn't read the PDF.",
                    )
                }
            }
        }
    }

    fun generateReplies() {
        val state = _uiState.value
        if (state.isGenerating) return

        val hasInput = state.inputText.isNotBlank() || state.attachments.isNotEmpty()
        if (!hasInput) {
            _uiState.update { it.copy(errorMessage = "Add a message, screenshot, or document first.") }
            return
        }

        viewModelScope.launch {
            val settings = appPreferences.getSettings()
            val route = ModelRouter.route(state.attachments, settings)
            val apiKey = appPreferences.getEffectiveApiKey(route.model)
            if (apiKey.isBlank()) {
                _uiState.update {
                    it.copy(errorMessage = "Add an NVIDIA API key for ${friendlyModelName(route.model)} (or a default key) in Settings.")
                }
                return@launch
            }

            _uiState.update { it.copy(isGenerating = true, errorMessage = null, infoMessage = null) }

            try {
                val redactedInput = maybeRedact(state.inputText, settings.redactPii)
                val redactedContext = maybeRedact(state.contextNote, settings.redactPii)
                val redactedAttachments = redactAttachments(state.attachments, settings.redactPii)

                val webResults = maybeSearchWeb(state, redactedInput, redactedContext, redactedAttachments)

                val systemPrompt = PromptBuilder.buildSystemPrompt(state.mode)
                val userPrompt = PromptBuilder.buildUserPrompt(
                    mode = state.mode,
                    userInput = redactedInput,
                    contextNote = redactedContext,
                    tone = state.tone,
                    attachments = redactedAttachments,
                    refineInstruction = null,
                    previousReply = null,
                    webSearchResults = webResults,
                )

                val startedMs = System.currentTimeMillis()
                val maxTokens = when {
                    !settings.fastMode -> 2200
                    route.isMultimodal -> 1200
                    state.tone.length >= 75 -> 1300
                    else -> 1024
                }

                val result = generateWithOptionalFallback(
                    settings = settings,
                    route = route,
                    primaryApiKey = apiKey,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    attachments = redactedAttachments,
                    temperature = 0.7,
                    maxTokens = maxTokens,
                )
                val elapsedSec = (System.currentTimeMillis() - startedMs) / 1000.0

                val sessionId = state.activeSessionId ?: UUID.randomUUID().toString()
                persistSession(
                    sessionId = sessionId,
                    state = state,
                    options = result.response.options,
                    contextSummary = result.response.contextSummary,
                )

                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        options = result.response.options,
                        contextSummary = result.response.contextSummary,
                        lastModelUsed = result.modelUsed,
                        activeSessionId = sessionId,
                        infoMessage = String.format(
                            "Drafted %d options using %s (%.1fs).",
                            result.response.options.size,
                            friendlyModelName(result.modelUsed),
                            elapsedSec,
                        ),
                    )
                }
            } catch (e: NvidiaApiException) {
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        errorMessage = e.message,
                    )
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        errorMessage = e.message?.take(200) ?: "Something went wrong. Please try again.",
                    )
                }
            }
        }
    }

    fun refineReply(option: ReplyOption, instruction: String) {
        val state = _uiState.value
        if (state.isGenerating) return

        viewModelScope.launch {
            val settings = appPreferences.getSettings()
            val route = ModelRouter.route(state.attachments, settings)
            val apiKey = appPreferences.getEffectiveApiKey(route.model)
            if (apiKey.isBlank()) {
                _uiState.update {
                    it.copy(errorMessage = "Add an NVIDIA API key for ${friendlyModelName(route.model)} (or a default key) in Settings.")
                }
                return@launch
            }

            _uiState.update { it.copy(isGenerating = true, errorMessage = null, infoMessage = null) }

            try {
                val redactedInput = maybeRedact(state.inputText, settings.redactPii)
                val redactedContext = maybeRedact(state.contextNote, settings.redactPii)
                val redactedAttachments = redactAttachments(state.attachments, settings.redactPii)

                val webResults = maybeSearchWeb(state, redactedInput, redactedContext, redactedAttachments)

                val systemPrompt = PromptBuilder.buildSystemPrompt(state.mode)
                val userPrompt = PromptBuilder.buildUserPrompt(
                    mode = state.mode,
                    userInput = redactedInput,
                    contextNote = redactedContext,
                    tone = state.tone,
                    attachments = redactedAttachments,
                    refineInstruction = instruction,
                    previousReply = option.replyText,
                    webSearchResults = webResults,
                )

                val startedMs = System.currentTimeMillis()
                val maxTokens = if (settings.fastMode) 960 else 1800

                val result = generateWithOptionalFallback(
                    settings = settings,
                    route = route,
                    primaryApiKey = apiKey,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    attachments = redactedAttachments,
                    temperature = 0.65,
                    maxTokens = maxTokens,
                )
                val elapsedSec = (System.currentTimeMillis() - startedMs) / 1000.0

                val sessionId = state.activeSessionId ?: UUID.randomUUID().toString()
                persistSession(
                    sessionId = sessionId,
                    state = state,
                    options = result.response.options,
                    contextSummary = result.response.contextSummary.ifBlank { state.contextSummary },
                )

                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        options = result.response.options,
                        contextSummary = result.response.contextSummary.ifBlank { it.contextSummary },
                        lastModelUsed = result.modelUsed,
                        activeSessionId = sessionId,
                        infoMessage = String.format(
                            "Refined draft (%s) in %.1fs.",
                            instruction.substringBefore('.'),
                            elapsedSec,
                        ),
                    )
                }
            } catch (e: NvidiaApiException) {
                _uiState.update { it.copy(isGenerating = false, errorMessage = e.message) }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        errorMessage = e.message?.take(200) ?: "Couldn't refine the reply.",
                    )
                }
            }
        }
    }

    fun loadSession(sessionId: String) {
        viewModelScope.launch {
            try {
                val session = conversationDao.getSessionById(sessionId) ?: return@launch
                val replies = conversationDao.getRepliesForSession(sessionId)
                val mode = ConversationMode.fromId(session.mode)
                val options = replies.map { entity ->
                    ReplyOption(
                        toneLabel = entity.toneLabel,
                        replyText = entity.replyText,
                        strategyNote = entity.strategyNote,
                        riskFlags = decodeRiskFlags(entity.riskFlagsJson),
                    )
                }
                _uiState.update {
                    it.copy(
                        mode = mode,
                        tone = it.tone.copy(tonePreset = session.selectedTone.ifBlank { mode.defaultTone }),
                        inputText = session.userInput,
                        contextNote = session.contextNote,
                        attachments = emptyList(), // attachments are not persisted as files; summary is in history
                        options = options,
                        contextSummary = session.contextSummary,
                        activeSessionId = session.id,
                        showContextField = session.contextNote.isNotBlank(),
                        errorMessage = null,
                        infoMessage = if (session.attachmentSummary.isNotBlank()) {
                            "Loaded session. Original attachments (${session.attachmentSummary}) aren't stored locally."
                        } else {
                            "Session loaded."
                        },
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(errorMessage = "Couldn't load that session.")
                }
            }
        }
    }

    private suspend fun persistSession(
        sessionId: String,
        state: CoachUiState,
        options: List<ReplyOption>,
        contextSummary: String,
    ) {
        val now = System.currentTimeMillis()
        val existing = conversationDao.getSessionById(sessionId)
        val session = ConversationSessionEntity(
            id = sessionId,
            mode = state.mode.id,
            userInput = state.inputText,
            contextNote = state.contextNote,
            attachmentSummary = summarizeAttachments(state.attachments),
            contextSummary = contextSummary,
            selectedTone = state.tone.tonePreset,
            isFavorite = existing?.isFavorite ?: false,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
        )
        conversationDao.upsertSession(session)

        val replyEntities = options.mapIndexed { index, option ->
            DraftReplyEntity(
                id = "${sessionId}_$index",
                sessionId = sessionId,
                toneLabel = option.toneLabel,
                replyText = option.replyText,
                strategyNote = option.strategyNote,
                riskFlagsJson = json.encodeToString(option.riskFlags),
                position = index,
                createdAt = now,
            )
        }
        conversationDao.replaceSessionReplies(sessionId, replyEntities)
    }

    private fun summarizeAttachments(attachments: List<AttachmentItem>): String {
        if (attachments.isEmpty()) return ""
        return attachments.joinToString(", ") { item ->
            when (item) {
                is AttachmentItem.ImageAttachment -> "Image: ${item.displayName}"
                is AttachmentItem.PdfAttachment -> "PDF: ${item.displayName} (${item.pageCount}p)"
                is AttachmentItem.TextInput -> "Text note"
                is AttachmentItem.WebLinkAttachment -> "Link: ${item.host}"
            }
        }
    }

    private fun maybeRedact(text: String, enabled: Boolean): String {
        if (!enabled || text.isBlank()) return text
        return PiiRedactor.redact(text).redactedText
    }

    private fun redactAttachments(attachments: List<AttachmentItem>, enabled: Boolean): List<AttachmentItem> {
        if (!enabled) return attachments
        return attachments.map { item ->
            when (item) {
                is AttachmentItem.PdfAttachment -> item.copy(
                    extractedText = PiiRedactor.redact(item.extractedText).redactedText,
                )
                is AttachmentItem.TextInput -> item.copy(
                    text = PiiRedactor.redact(item.text).redactedText,
                )
                is AttachmentItem.ImageAttachment -> if (item.ocrText.isNotBlank()) {
                    item.copy(ocrText = PiiRedactor.redact(item.ocrText).redactedText)
                } else {
                    item
                }
                is AttachmentItem.WebLinkAttachment -> item
            }
        }
    }

    private suspend fun maybeSearchWeb(
        state: CoachUiState,
        redactedInput: String,
        redactedContext: String,
        attachments: List<AttachmentItem>,
    ): List<WebSearchResult> {
        if (!state.webSearchEnabled) return emptyList()
        val query = state.webSearchQuery.trim()
            .ifBlank { redactedContext.trim().take(120) }
            .ifBlank { redactedInput.trim().take(120) }
            .ifBlank {
                attachments.filterIsInstance<AttachmentItem.ImageAttachment>()
                    .firstOrNull { it.ocrText.isNotBlank() }
                    ?.ocrText
                    ?.lineSequence()
                    ?.filter { it.isNotBlank() }
                    ?.take(3)
                    ?.joinToString(" ")
                    ?.take(120)
                    .orEmpty()
            }
        if (query.isBlank()) return emptyList()
        return try {
            webContextFetcher.searchWeb(query = query, maxResults = 5)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun decodeRiskFlags(raw: String): List<String> {
        return try {
            json.decodeFromString<List<String>>(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun generateWithOptionalFallback(
        settings: com.convocraft.app.data.prefs.AppSettings,
        route: ModelRouter.RouteDecision,
        primaryApiKey: String,
        systemPrompt: String,
        userPrompt: String,
        attachments: List<AttachmentItem>,
        temperature: Double,
        maxTokens: Int,
    ): com.convocraft.app.ai.GenerationResult {
        return try {
            nvidiaApiClient.generate(
                GenerationRequest(
                    apiKey = primaryApiKey,
                    model = route.model,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    attachments = attachments,
                    isMultimodal = route.isMultimodal,
                    temperature = temperature,
                    maxTokens = maxTokens,
                    fastMode = settings.fastMode,
                ),
            )
        } catch (primaryError: NvidiaApiException) {
            val fallbackModel = ModelRouter.fallbackTextModel(settings)
            val canFallback = !route.isMultimodal &&
                fallbackModel.isNotBlank() &&
                !fallbackModel.equals(route.model, ignoreCase = true)
            if (!canFallback) throw primaryError

            val fallbackKey = appPreferences.getEffectiveApiKey(fallbackModel)
            if (fallbackKey.isBlank()) throw primaryError

            nvidiaApiClient.generate(
                GenerationRequest(
                    apiKey = fallbackKey,
                    model = fallbackModel,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    attachments = attachments,
                    isMultimodal = false,
                    temperature = temperature,
                    maxTokens = maxTokens,
                    fastMode = settings.fastMode,
                ),
            )
        }
    }

    private fun friendlyModelName(model: String): String {
        return model.substringAfterLast('/').ifBlank { model }
    }
}

class CoachViewModelFactory(
    private val appPreferences: AppPreferences,
    private val documentProcessor: DocumentProcessor,
    private val webContextFetcher: WebContextFetcher,
    private val nvidiaApiClient: NvidiaApiClient,
    private val conversationDao: ConversationDao,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(CoachViewModel::class.java)) {
            return CoachViewModel(
                appPreferences = appPreferences,
                documentProcessor = documentProcessor,
                webContextFetcher = webContextFetcher,
                nvidiaApiClient = nvidiaApiClient,
                conversationDao = conversationDao,
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
