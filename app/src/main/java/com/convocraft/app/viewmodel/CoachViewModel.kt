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
import com.convocraft.app.ai.PersonalContext
import com.convocraft.app.ai.PromptBuilder
import com.convocraft.app.ai.ToneControls
import com.convocraft.app.ai.WebContextFetcher
import com.convocraft.app.ai.WebSearchResult
import com.convocraft.app.data.chat.ChatStore
import com.convocraft.app.data.db.ConversationDao
import com.convocraft.app.data.db.ConversationSessionEntity
import com.convocraft.app.data.db.DraftReplyEntity
import com.convocraft.app.data.db.PersonaDao
import com.convocraft.app.data.db.SavedPersonaEntity
import com.convocraft.app.data.model.AttachmentItem
import com.convocraft.app.data.model.ChatThread
import com.convocraft.app.data.model.ChatTurn
import com.convocraft.app.data.model.ConversationMode
import com.convocraft.app.data.model.ReplyOption
import com.convocraft.app.data.model.UserProfile
import com.convocraft.app.data.model.VibeRead
import com.convocraft.app.data.prefs.AppPreferences
import com.convocraft.app.data.stats.ModelUsageTracker
import com.convocraft.app.data.stats.ModelUsageTracker.Attempt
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
    // ---- Personalization + interactive coaching ----
    val profile: UserProfile = UserProfile(),
    val personas: List<SavedPersonaEntity> = emptyList(),
    val selectedPersonaId: String? = null,
    val threadKey: String = ChatStore.SCRATCH_KEY,
    val chatTurns: List<ChatTurn> = emptyList(),
    val chatInput: String = "",
    val feedback: Map<String, Int> = emptyMap(),
    val followUpQuestions: List<String> = emptyList(),
    val quickActions: List<String> = emptyList(),
    val contextDigest: String = "",
    /** The coach's running summary of this chat, refreshed every turn. */
    val chatSummary: String = "",
) {
    val selectedPersona: SavedPersonaEntity?
        get() = personas.firstOrNull { it.id == selectedPersonaId }

    val isChatActive: Boolean
        get() = chatTurns.isNotEmpty()

    /** Latest coach vibe and the one before it, for the trend arrow. */
    val latestVibe: VibeRead?
        get() = chatTurns.lastOrNull { it.role == ChatTurn.Role.COACH && it.vibe != null }?.vibe

    val previousVibe: VibeRead?
        get() = chatTurns.filter { it.role == ChatTurn.Role.COACH && it.vibe != null }
            .dropLast(1).lastOrNull()?.vibe
}

/** Actions for the personalized, interactive coaching chat. */
interface CoachChatActions {
    fun onChatInputChanged(value: String)
    fun sendChatMessage(text: String)
    fun sendTheyReplied(text: String)
    fun rateOption(turnId: String, index: Int, value: Int)
    /** The user copied or shared a suggested reply, possibly after editing it. */
    fun onReplyUsed(turnId: String, index: Int, text: String, shared: Boolean)
    fun selectPersona(personaId: String?)
    fun savePersona(id: String?, name: String, notes: String)
    fun deletePersona(id: String)
    fun saveProfile(profile: UserProfile)
    fun startNewChat()
}

class CoachViewModel(
    private val appPreferences: AppPreferences,
    private val documentProcessor: DocumentProcessor,
    private val webContextFetcher: WebContextFetcher,
    private val nvidiaApiClient: NvidiaApiClient,
    private val conversationDao: ConversationDao,
    private val personaDao: PersonaDao,
    private val chatStore: ChatStore,
    private val usageTracker: ModelUsageTracker,
) : ViewModel(), CoachChatActions {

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
            restoreThread(ChatStore.SCRATCH_KEY, personaId = null)
        }
        viewModelScope.launch {
            appPreferences.profileFlow.collect { profile ->
                _uiState.update { it.copy(profile = profile) }
            }
        }
        viewModelScope.launch {
            personaDao.observePersonas().collect { personas ->
                _uiState.update { state ->
                    state.copy(
                        personas = personas,
                        selectedPersonaId = state.selectedPersonaId?.takeIf { id -> personas.any { it.id == id } },
                    )
                }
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
        startNewChat()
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

    /** Kicks off a thread from the start form (message box + attachments). */
    fun generateReplies() {
        val state = _uiState.value
        val hasInput = state.inputText.isNotBlank() || state.attachments.isNotEmpty()
        if (!hasInput) {
            _uiState.update { it.copy(errorMessage = "Add a message, screenshot, or document first.") }
            return
        }
        runTurn(state.inputText.trim().ifBlank { "Here's the conversation. What's going on and what should I send?" })
    }

    fun refineReply(option: ReplyOption, instruction: String) {
        runTurn("Rework this one: \"${option.replyText.take(400)}\". $instruction")
    }

    override fun onChatInputChanged(value: String) {
        _uiState.update { it.copy(chatInput = value, errorMessage = null) }
    }

    override fun sendChatMessage(text: String) {
        val clean = text.trim()
        val state = _uiState.value
        if (clean.isBlank() && state.attachments.isEmpty()) return
        runTurn(clean.ifBlank { "Here's what they sent. What do I say next?" })
    }

    override fun sendTheyReplied(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        runTurn("They replied: \"$clean\". What should I send next?")
    }

    override fun rateOption(turnId: String, index: Int, value: Int) {
        val state = _uiState.value
        val key = "${turnId}_$index"
        val current = state.feedback[key] ?: 0
        val next = if (current == value) 0 else value
        val turn = state.chatTurns.firstOrNull { it.id == turnId } ?: return
        val option = turn.options.getOrNull(index) ?: return
        _uiState.update {
            it.copy(
                feedback = if (next == 0) it.feedback - key else it.feedback + (key to next),
                infoMessage = when (next) {
                    1 -> "Noted. More like this."
                    -1 -> "Got it. I'll steer away from that style."
                    else -> null
                },
            )
        }
        viewModelScope.launch {
            when (next) {
                1 -> appPreferences.addLearnedSample(option.replyText)
                -1 -> appPreferences.addDislikedSample(option.replyText)
            }
            usageTracker.recordRating(
                turnId = turnId,
                index = index,
                model = turn.model.ifBlank { state.lastModelUsed },
                mode = state.mode.id,
                rating = next,
            )
            saveCurrentThread()
        }
    }

    override fun onReplyUsed(turnId: String, index: Int, text: String, shared: Boolean) {
        val state = _uiState.value
        val turn = state.chatTurns.firstOrNull { it.id == turnId }
        val original = turn?.options?.getOrNull(index)?.replyText.orEmpty()
        val clean = text.trim()
        viewModelScope.launch {
            if (clean.isNotBlank()) appPreferences.addLearnedSample(clean)
            if (turn != null) {
                usageTracker.recordUse(
                    turnId = turnId,
                    index = index,
                    model = turn.model.ifBlank { state.lastModelUsed },
                    mode = state.mode.id,
                    edited = clean != original.trim(),
                    shared = shared,
                )
            }
        }
    }

    override fun selectPersona(personaId: String?) {
        val state = _uiState.value
        if (state.isGenerating) return
        val newKey = personaId ?: ChatStore.SCRATCH_KEY
        if (newKey == state.threadKey && personaId == state.selectedPersonaId) return
        viewModelScope.launch {
            saveCurrentThread()
            restoreThread(newKey, personaId)
        }
    }

    override fun savePersona(id: String?, name: String, notes: String) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val existing = id?.let { personaDao.getPersonaById(it) }
            val entity = SavedPersonaEntity(
                id = existing?.id ?: UUID.randomUUID().toString(),
                name = cleanName,
                mode = existing?.mode ?: _uiState.value.mode.id,
                personaContext = notes.trim(),
                defaultTone = existing?.defaultTone ?: _uiState.value.tone.tonePreset,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
            )
            personaDao.upsertPersona(entity)
            if (existing == null) {
                saveCurrentThread()
                restoreThread(entity.id, entity.id)
            }
        }
    }

    override fun deletePersona(id: String) {
        viewModelScope.launch {
            personaDao.deletePersona(id)
            chatStore.delete(id)
            if (_uiState.value.selectedPersonaId == id) {
                restoreThread(ChatStore.SCRATCH_KEY, personaId = null)
            }
        }
    }

    override fun saveProfile(profile: UserProfile) {
        viewModelScope.launch {
            appPreferences.saveProfile(profile)
            _uiState.update { it.copy(infoMessage = "Profile saved. Drafts will sound more like you.") }
        }
    }

    override fun startNewChat() {
        val state = _uiState.value
        if (state.isGenerating) return
        // Keep the finished chat in the archive (History can reopen it) instead of deleting it.
        viewModelScope.launch {
            saveCurrentThread()
            chatStore.archive(state.threadKey, title = threadTitle(state))
        }
        _uiState.update {
            CoachUiState(
                mode = it.mode,
                tone = it.tone,
                showContextField = it.showContextField,
                webSearchEnabled = it.webSearchEnabled,
                recentLinks = it.recentLinks,
                profile = it.profile,
                personas = it.personas,
                selectedPersonaId = it.selectedPersonaId,
                threadKey = it.threadKey,
            )
        }
    }

    private suspend fun restoreThread(key: String, personaId: String?) {
        val thread = chatStore.load(key)
        val persona = personaId?.let { id -> _uiState.value.personas.firstOrNull { it.id == id } ?: personaDao.getPersonaById(id) }
        _uiState.update { state ->
            val mode = thread?.modeId?.takeIf { it.isNotBlank() }?.let { ConversationMode.fromId(it) }
                ?: persona?.mode?.let { ConversationMode.fromId(it) }
                ?: state.mode
            val lastCoach = thread?.turns?.lastOrNull { it.role == ChatTurn.Role.COACH }
            state.copy(
                mode = mode,
                tone = if (mode != state.mode) state.tone.copy(tonePreset = mode.defaultTone) else state.tone,
                threadKey = key,
                selectedPersonaId = personaId,
                chatTurns = thread?.turns.orEmpty(),
                feedback = thread?.feedback.orEmpty(),
                contextDigest = thread?.contextDigest.orEmpty(),
                chatSummary = thread?.summary.orEmpty(),
                options = lastCoach?.options.orEmpty(),
                followUpQuestions = emptyList(),
                quickActions = emptyList(),
                chatInput = "",
                inputText = "",
                attachments = emptyList(),
                activeSessionId = null,
                errorMessage = null,
            )
        }
    }

    private suspend fun saveCurrentThread() {
        val state = _uiState.value
        if (state.chatTurns.isEmpty()) return
        chatStore.save(
            ChatThread(
                key = state.threadKey,
                modeId = state.mode.id,
                turns = state.chatTurns,
                feedback = state.feedback,
                contextDigest = state.contextDigest,
                summary = state.chatSummary,
            ),
            title = threadTitle(state),
        )
    }

    /** A short name for the chat in the archive: the contact, or how the chat started. */
    private fun threadTitle(state: CoachUiState): String {
        val persona = state.selectedPersona?.name
        if (!persona.isNullOrBlank()) return persona
        val first = state.chatTurns.firstOrNull { it.role == ChatTurn.Role.USER }?.text.orEmpty()
        return first.lineSequence().firstOrNull().orEmpty().take(60)
    }

    /**
     * One round of the coaching conversation: the user says something (and/or attaches
     * screenshots), the coach reads the situation and answers with a personal message,
     * a vibe read, and fresh suggested replies.
     */
    private fun runTurn(userText: String) {
        val state = _uiState.value
        if (state.isGenerating) return

        viewModelScope.launch {
            val settings = appPreferences.getSettings()
            val pending = state.attachments
            val history = state.chatTurns
            val isFirstTurn = history.isEmpty()

            val digestAttachment = state.contextDigest.takeIf { it.isNotBlank() }?.let {
                AttachmentItem.TextInput(displayName = "Earlier screenshots and context in this thread", text = it)
            }
            val requestAttachments = listOfNotNull(digestAttachment) + pending

            val route = ModelRouter.route(requestAttachments, settings)
            val apiKey = appPreferences.getEffectiveApiKey(route.model)
            if (apiKey.isBlank()) {
                _uiState.update {
                    it.copy(errorMessage = "Add an NVIDIA API key for ${friendlyModelName(route.model)} (or a default key) in Settings.")
                }
                return@launch
            }

            val userTurn = ChatTurn(
                id = UUID.randomUUID().toString(),
                role = ChatTurn.Role.USER,
                text = userText,
                imageUris = pending.filterIsInstance<AttachmentItem.ImageAttachment>().map { it.uri.toString() },
                attachmentLabels = pending.filterNot { it is AttachmentItem.ImageAttachment }.map { labelFor(it) },
            )

            // Optimistic: show the user's message right away with a typing indicator.
            _uiState.update {
                it.copy(
                    isGenerating = true,
                    errorMessage = null,
                    infoMessage = null,
                    chatTurns = history + userTurn,
                    chatInput = "",
                    attachments = emptyList(),
                    followUpQuestions = emptyList(),
                    quickActions = emptyList(),
                )
            }

            try {
                val redactedUserText = maybeRedact(userText, settings.redactPii)
                val redactedContext = maybeRedact(state.contextNote, settings.redactPii)
                val redactedAttachments = redactAttachments(requestAttachments, settings.redactPii)
                val anchorInput = if (isFirstTurn) {
                    redactedUserText
                } else {
                    maybeRedact(history.firstOrNull { it.role == ChatTurn.Role.USER }?.text.orEmpty(), settings.redactPii)
                }

                val webResults = maybeSearchWeb(state, anchorInput, redactedContext, redactedAttachments)

                val persona = state.selectedPersona
                val personal = PersonalContext(
                    profile = state.profile,
                    personaName = persona?.name.orEmpty(),
                    personaContext = maybeRedact(persona?.personaContext.orEmpty(), settings.redactPii),
                )
                val systemPrompt = PromptBuilder.buildSystemPrompt(state.mode, personal)
                val userPrompt = PromptBuilder.buildUserPrompt(
                    mode = state.mode,
                    userInput = anchorInput,
                    contextNote = redactedContext,
                    tone = state.tone,
                    attachments = redactedAttachments,
                    webSearchResults = webResults,
                    chatHistory = if (isFirstTurn) emptyList() else history.map { turn ->
                        turn.copy(text = maybeRedact(turn.text, settings.redactPii))
                    },
                    latestUserTurn = if (isFirstTurn) null else redactedUserText,
                    previousOptions = state.options.map { it.replyText },
                    chatSummary = if (isFirstTurn) "" else maybeRedact(state.chatSummary, settings.redactPii),
                )

                val startedMs = System.currentTimeMillis()
                val maxTokens = when {
                    !settings.fastMode -> 2200
                    route.isMultimodal -> 1200
                    state.tone.length >= 75 -> 1300
                    else -> 1100
                }

                val coachTurnId = UUID.randomUUID().toString()
                val result = generateWithOptionalFallback(
                    settings = settings,
                    mode = state.mode.id,
                    turnId = coachTurnId,
                    route = route,
                    primaryApiKey = apiKey,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    attachments = redactedAttachments,
                    temperature = 0.75,
                    maxTokens = maxTokens,
                )
                val elapsedSec = (System.currentTimeMillis() - startedMs) / 1000.0
                val response = result.response

                val coachTurn = ChatTurn(
                    id = coachTurnId,
                    role = ChatTurn.Role.COACH,
                    text = response.coachMessage.ifBlank { response.contextSummary },
                    options = response.options,
                    vibe = response.vibe,
                    model = result.modelUsed,
                )

                val newDigest = buildDigest(state.contextDigest, pending)
                val sessionId = state.activeSessionId ?: UUID.randomUUID().toString()
                val sessionInput = if (isFirstTurn) userText else state.inputText.ifBlank {
                    history.firstOrNull { it.role == ChatTurn.Role.USER }?.text.orEmpty()
                }
                persistSession(
                    sessionId = sessionId,
                    state = state.copy(inputText = sessionInput, attachments = pending),
                    options = response.options,
                    contextSummary = response.contextSummary.ifBlank { state.contextSummary },
                )

                if (persona != null && response.newFacts.isNotEmpty()) {
                    rememberFacts(persona, response.newFacts)
                }

                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        chatTurns = it.chatTurns + coachTurn,
                        options = response.options,
                        contextSummary = response.contextSummary.ifBlank { it.contextSummary },
                        followUpQuestions = response.followUpQuestions,
                        quickActions = response.quickActions,
                        contextDigest = newDigest,
                        chatSummary = response.chatSummary.ifBlank { it.chatSummary },
                        lastModelUsed = result.modelUsed,
                        activeSessionId = sessionId,
                        inputText = if (isFirstTurn) "" else it.inputText,
                        infoMessage = if (elapsedSec > 12) {
                            String.format("Took %.0fs on %s.", elapsedSec, friendlyModelName(result.modelUsed))
                        } else {
                            null
                        },
                    )
                }
                saveCurrentThread()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                val message = when (e) {
                    is NvidiaApiException -> e.message
                    else -> e.message?.take(200) ?: "Something went wrong. Please try again."
                }
                // Roll back the optimistic turn so the user can retry without losing anything.
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        chatTurns = it.chatTurns.filterNot { turn -> turn.id == userTurn.id },
                        chatInput = if (isFirstTurn) it.chatInput else userText,
                        attachments = pending + it.attachments,
                        errorMessage = message,
                    )
                }
            }
        }
    }

    private suspend fun rememberFacts(persona: SavedPersonaEntity, facts: List<String>) {
        val existing = persona.personaContext
        val fresh = facts.filterNot { fact -> existing.contains(fact, ignoreCase = true) }
        if (fresh.isEmpty()) return
        val updatedNotes = buildString {
            append(existing.trim())
            fresh.forEach { fact ->
                if (isNotEmpty()) append('\n')
                append("- ").append(fact)
            }
        }.takeLast(2000)
        personaDao.upsertPersona(persona.copy(personaContext = updatedNotes, updatedAt = System.currentTimeMillis()))
        _uiState.update {
            it.copy(infoMessage = "Remembered about ${persona.name}: ${fresh.first()}")
        }
    }

    private fun buildDigest(previous: String, sent: List<AttachmentItem>): String {
        val added = sent.mapNotNull { item ->
            val text = when (item) {
                is AttachmentItem.ImageAttachment -> item.ocrText
                is AttachmentItem.PdfAttachment -> item.extractedText.take(3000)
                is AttachmentItem.TextInput -> item.text
                is AttachmentItem.WebLinkAttachment -> item.extractedText.take(2000)
            }.trim()
            text.takeIf { it.isNotBlank() }?.let { "[${item.displayName}]\n$it" }
        }
        if (added.isEmpty()) return previous
        return (listOf(previous).filter { it.isNotBlank() } + added).joinToString("\n\n").takeLast(8000)
    }

    private fun labelFor(item: AttachmentItem): String = when (item) {
        is AttachmentItem.ImageAttachment -> "Image: ${item.displayName}"
        is AttachmentItem.PdfAttachment -> "PDF: ${item.displayName}"
        is AttachmentItem.TextInput -> "Text note"
        is AttachmentItem.WebLinkAttachment -> "Link: ${item.host}"
    }

    /**
     * Opens the full saved chat behind a History entry, when there is one. Returns false for
     * entries made before the chat archive existed, which load the old way.
     */
    private suspend fun resumeArchivedChat(session: ConversationSessionEntity): Boolean {
        val key = session.threadKey.ifBlank { return false }
        val thread = chatStore.load(key) ?: return false
        if (thread.turns.isEmpty()) return false
        saveCurrentThread()
        val personaId = key.takeIf { k -> _uiState.value.personas.any { it.id == k } || personaDao.getPersonaById(k) != null }
        restoreThread(key, personaId)
        _uiState.update {
            it.copy(
                activeSessionId = session.id,
                contextNote = session.contextNote,
                showContextField = session.contextNote.isNotBlank(),
                infoMessage = "Chat reopened from your archive.",
            )
        }
        return true
    }

    fun loadSession(sessionId: String) {
        viewModelScope.launch {
            try {
                val session = conversationDao.getSessionById(sessionId) ?: return@launch
                if (resumeArchivedChat(session)) return@launch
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
                saveCurrentThread()
                val loadedTurns = buildList {
                    if (session.userInput.isNotBlank() || session.attachmentSummary.isNotBlank()) {
                        add(
                            ChatTurn(
                                id = "${session.id}_u",
                                role = ChatTurn.Role.USER,
                                text = session.userInput.ifBlank { "(Shared ${session.attachmentSummary})" },
                                createdAt = session.createdAt,
                            ),
                        )
                    }
                    add(
                        ChatTurn(
                            id = "${session.id}_c",
                            role = ChatTurn.Role.COACH,
                            text = session.contextSummary.ifBlank { "Here's where we left off." },
                            createdAt = session.updatedAt,
                            options = options,
                        ),
                    )
                }
                _uiState.update {
                    it.copy(
                        threadKey = "session_${session.id}",
                        selectedPersonaId = null,
                        chatTurns = loadedTurns,
                        feedback = emptyMap(),
                        contextDigest = "",
                        followUpQuestions = emptyList(),
                        quickActions = emptyList(),
                        chatInput = "",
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
            threadKey = state.threadKey,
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
        mode: String,
        turnId: String,
        route: ModelRouter.RouteDecision,
        primaryApiKey: String,
        systemPrompt: String,
        userPrompt: String,
        attachments: List<AttachmentItem>,
        temperature: Double,
        maxTokens: Int,
    ): com.convocraft.app.ai.GenerationResult {
        fun requestFor(apiKey: String, model: String) = GenerationRequest(
            apiKey = apiKey,
            model = model,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            attachments = attachments,
            isMultimodal = route.isMultimodal,
            temperature = temperature,
            maxTokens = maxTokens,
            fastMode = settings.fastMode,
        )

        // Every attempt is timed and recorded for the Models tab.
        suspend fun attempt(apiKey: String, model: String, kind: Attempt): com.convocraft.app.ai.GenerationResult {
            val started = System.currentTimeMillis()
            return try {
                nvidiaApiClient.generate(requestFor(apiKey, model)).also { result ->
                    usageTracker.recordSuccess(
                        model = model,
                        mode = mode,
                        attempt = kind,
                        isMultimodal = route.isMultimodal,
                        latencyMs = System.currentTimeMillis() - started,
                        optionCount = result.response.options.size,
                        outputChars = result.rawContent.length,
                        turnId = turnId,
                    )
                }
            } catch (e: NvidiaApiException) {
                usageTracker.recordFailure(
                    model = model,
                    mode = mode,
                    attempt = kind,
                    isMultimodal = route.isMultimodal,
                    latencyMs = System.currentTimeMillis() - started,
                    error = e,
                    turnId = turnId,
                )
                throw e
            }
        }

        return try {
            attempt(primaryApiKey, route.model, Attempt.PRIMARY)
        } catch (primaryError: NvidiaApiException) {
            val fallbackModel = ModelRouter.fallbackTextModel(settings)
            val fallbackKey = if (ModelRouter.canFallback(route, fallbackModel)) {
                appPreferences.getEffectiveApiKey(fallbackModel)
            } else {
                ""
            }
            when {
                fallbackKey.isNotBlank() -> attempt(fallbackKey, fallbackModel, Attempt.FALLBACK)
                // No usable fallback: a scrambled answer is usually a one-off, so ask the
                // same model once more before giving up.
                primaryError.isScrambled -> attempt(primaryApiKey, route.model, Attempt.PRIMARY)
                else -> throw primaryError
            }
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
    private val personaDao: PersonaDao,
    private val chatStore: ChatStore,
    private val usageTracker: ModelUsageTracker,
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
                personaDao = personaDao,
                chatStore = chatStore,
                usageTracker = usageTracker,
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
