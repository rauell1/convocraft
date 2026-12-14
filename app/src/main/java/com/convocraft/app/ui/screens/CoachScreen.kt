package com.convocraft.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.convocraft.app.data.model.ConversationMode
import com.convocraft.app.data.model.ReplyOption
import android.speech.RecognizerIntent
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AddComment
import com.convocraft.app.data.db.SavedPersonaEntity
import com.convocraft.app.data.model.ChatTurn
import com.convocraft.app.ui.components.AttachmentTray
import com.convocraft.app.ui.components.ChatComposer
import com.convocraft.app.ui.components.CoachChatBubble
import com.convocraft.app.ui.components.CoachPromptChips
import com.convocraft.app.ui.components.PersonaDialog
import com.convocraft.app.ui.components.PersonaPickerRow
import com.convocraft.app.ui.components.ProfileDialog
import com.convocraft.app.ui.components.SuggestedReplyCard
import com.convocraft.app.ui.components.TypingIndicator
import com.convocraft.app.ui.components.UserChatBubble
import com.convocraft.app.ui.components.VibeMeter
import com.convocraft.app.ui.components.ModeSelectorRow
import com.convocraft.app.viewmodel.CoachChatActions
import com.convocraft.app.viewmodel.CoachUiState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CoachScreen(
    state: CoachUiState,
    onModeSelected: (ConversationMode) -> Unit,
    onInputTextChanged: (String) -> Unit,
    onContextNoteChanged: (String) -> Unit,
    onTonePresetSelected: (String) -> Unit,
    onWarmthChanged: (Int) -> Unit,
    onDirectnessChanged: (Int) -> Unit,
    onLengthChanged: (Int) -> Unit,
    onPlayfulnessChanged: (Int) -> Unit,
    onToggleContextField: () -> Unit,
    onAddImage: (Uri) -> Unit,
    onAddPdf: (Uri) -> Unit,
    onAddLink: (String) -> Unit,
    onToggleWebSearch: () -> Unit,
    onWebSearchQueryChanged: (String) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onGenerate: () -> Unit,
    onRefine: (ReplyOption, String) -> Unit,
    onClear: () -> Unit,
    onClearError: () -> Unit,
    onClearInfo: () -> Unit,
    chat: CoachChatActions,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        uris.forEach { uri ->
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (_: Exception) {
                // Not all providers support persistable permissions; we can still read now.
            }
            onAddImage(uri)
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (_: Exception) {
                // Not all providers support persistable permissions.
            }
            onAddPdf(uri)
        }
    }

    var showToneControls by rememberSaveable { mutableStateOf(false) }
    var showAddLinkDialog by rememberSaveable { mutableStateOf(false) }
    var linkUrlInput by rememberSaveable { mutableStateOf("") }

    var showProfileDialog by rememberSaveable { mutableStateOf(false) }
    var showNewPersonDialog by rememberSaveable { mutableStateOf(false) }
    var editingPersona by remember { mutableStateOf<SavedPersonaEntity?>(null) }
    var theyRepliedMode by rememberSaveable { mutableStateOf(false) }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
        if (spoken.isNotBlank()) {
            if (state.isChatActive) {
                chat.onChatInputChanged(listOf(state.chatInput.trim(), spoken).filter { it.isNotBlank() }.joinToString(" "))
            } else {
                onInputTextChanged(listOf(state.inputText.trim(), spoken).filter { it.isNotBlank() }.joinToString(" "))
            }
        }
    }
    val startVoiceInput: () -> Unit = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Tell your coach what's going on")
        }
        try {
            speechLauncher.launch(intent)
        } catch (_: Exception) {
            scope.launch { snackbarHostState.showSnackbar("Voice input isn't available on this device.") }
        }
    }

    if (showProfileDialog) {
        ProfileDialog(
            initial = state.profile,
            onDismiss = { showProfileDialog = false },
            onSave = { profile ->
                showProfileDialog = false
                chat.saveProfile(profile)
            },
        )
    }

    if (showNewPersonDialog) {
        PersonaDialog(
            initial = null,
            onDismiss = { showNewPersonDialog = false },
            onSave = { name, notes ->
                showNewPersonDialog = false
                chat.savePersona(null, name, notes)
            },
            onDelete = null,
        )
    }

    editingPersona?.let { persona ->
        PersonaDialog(
            initial = persona,
            onDismiss = { editingPersona = null },
            onSave = { name, notes ->
                editingPersona = null
                chat.savePersona(persona.id, name, notes)
            },
            onDelete = {
                editingPersona = null
                chat.deletePersona(persona.id)
            },
        )
    }

    if (showAddLinkDialog) {
        AlertDialog(
            onDismissRequest = { showAddLinkDialog = false },
            title = { Text("Add context link") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Paste a website, article, product page, or profile link. ConvoCraft will crawl its content and use it as context for your replies.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = linkUrlInput,
                        onValueChange = { linkUrlInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("URL") },
                        placeholder = { Text("https://example.com/page") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                    )
                    if (state.recentLinks.isNotEmpty()) {
                        Text(
                            text = "Recent links",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            state.recentLinks.forEach { recent ->
                                AssistChip(
                                    onClick = {
                                        showAddLinkDialog = false
                                        linkUrlInput = ""
                                        onAddLink(recent)
                                    },
                                    label = {
                                        Text(
                                            text = recent.removePrefix("https://").removePrefix("http://").take(28),
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val url = linkUrlInput.trim()
                        if (url.isNotBlank()) {
                            showAddLinkDialog = false
                            linkUrlInput = ""
                            onAddLink(url)
                        }
                    },
                    enabled = linkUrlInput.isNotBlank(),
                ) {
                    Text("Crawl & attach")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddLinkDialog = false }) {
                    Text("Cancel")
                }
            },
            shape = RoundedCornerShape(24.dp),
        )
    }

    LaunchedEffect(state.errorMessage) {
        val message = state.errorMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            onClearError()
        }
    }

    LaunchedEffect(state.infoMessage) {
        val message = state.infoMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            onClearInfo()
        }
    }

    val chatListState = rememberLazyListState()
    LaunchedEffect(state.chatTurns.size, state.isGenerating, state.threadKey) {
        if (state.isChatActive) {
            val lastIndex = chatListState.layoutInfo.totalItemsCount - 1
            if (lastIndex >= 0) chatListState.animateScrollToItem(lastIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = state.selectedPersona?.name?.takeIf { state.isChatActive } ?: "ConvoCraft",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = when {
                            state.isChatActive -> "${state.mode.label} coach"
                            state.profile.firstName.isNotBlank() -> "Hey ${state.profile.firstName}, say it better."
                            else -> "Say it better."
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            actions = {
                IconButton(onClick = { showProfileDialog = true }) {
                    Icon(
                        imageVector = Icons.Outlined.AccountCircle,
                        contentDescription = "Your profile",
                    )
                }
                IconButton(onClick = onClear) {
                    Icon(
                        imageVector = if (state.isChatActive) Icons.Outlined.AddComment else Icons.Outlined.DeleteOutline,
                        contentDescription = if (state.isChatActive) "New chat" else "Clear draft",
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
            ),
            windowInsets = WindowInsets(0, 0, 0, 0),
        )

        Box(modifier = Modifier.fillMaxSize()) {
            if (state.isChatActive) {
                CoachChatBody(
                    state = state,
                    listState = chatListState,
                    theyRepliedMode = theyRepliedMode,
                    onToggleTheyReplied = { theyRepliedMode = !theyRepliedMode },
                    chat = chat,
                    onTonePresetSelected = onTonePresetSelected,
                    onAddImage = { imagePicker.launch(arrayOf("image/*")) },
                    onAddPdf = { pdfPicker.launch(arrayOf("application/pdf")) },
                    onAddLink = { showAddLinkDialog = true },
                    onMic = startVoiceInput,
                    onRemoveAttachment = onRemoveAttachment,
                    onSend = {
                        if (theyRepliedMode && state.chatInput.isNotBlank()) {
                            chat.sendTheyReplied(state.chatInput)
                            theyRepliedMode = false
                        } else {
                            chat.sendChatMessage(state.chatInput)
                        }
                    },
                    onRefine = onRefine,
                    onCopy = { turnId, index, text ->
                        clipboard.setText(AnnotatedString(text))
                        chat.onReplyUsed(turnId, index, text, shared = false)
                        scope.launch { snackbarHostState.showSnackbar("Copied. Go send it.") }
                    },
                    onShare = { turnId, index, text ->
                        chat.onReplyUsed(turnId, index, text, shared = true)
                        shareText(context, text)
                    },
                    onSelectPersona = chat::selectPersona,
                    onAddPersona = { showNewPersonDialog = true },
                    onEditPersona = { editingPersona = it },
                )
            } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
            item(key = "input_section") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    ModeSelectorRow(
                        selectedMode = state.mode,
                        onModeSelected = onModeSelected,
                    )

                    Text(
                        text = state.mode.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )

                    PersonaPickerRow(
                        personas = state.personas,
                        selectedId = state.selectedPersonaId,
                        onSelect = chat::selectPersona,
                        onAdd = { showNewPersonDialog = true },
                        onEdit = { editingPersona = it },
                    )

                    if (state.profile.isEmpty) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { showProfileDialog = true },
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = "Make replies sound like you",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Text(
                                    text = "Tell your coach your name, how you text, and a few real messages. Takes 30 seconds.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                        shadowElevation = 0.dp,
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            OutlinedTextField(
                                value = state.inputText,
                                onValueChange = onInputTextChanged,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp),
                                label = { Text("Message or situation") },
                                placeholder = {
                                    Text(
                                        state.selectedPersona?.let { "Paste ${it.name}'s texts or tell me what's going on…" }
                                            ?: "Paste the message you received, or describe what you need to say…",
                                    )
                                },
                                trailingIcon = {
                                    IconButton(onClick = startVoiceInput) {
                                        Icon(Icons.Outlined.Mic, contentDescription = "Speak")
                                    }
                                },
                                shape = RoundedCornerShape(16.dp),
                            )

                            AnimatedVisibility(visible = state.showContextField) {
                                Column {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    OutlinedTextField(
                                        value = state.contextNote,
                                        onValueChange = onContextNoteChanged,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(110.dp),
                                        label = { Text("Context (optional)") },
                                        placeholder = {
                                            Text("Relationship, goal, what to avoid, deadline, etc.")
                                        },
                                        shape = RoundedCornerShape(16.dp),
                                    )
                                }
                            }

                            AnimatedVisibility(visible = state.webSearchEnabled) {
                                Column {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    OutlinedTextField(
                                        value = state.webSearchQuery,
                                        onValueChange = onWebSearchQueryChanged,
                                        modifier = Modifier.fillMaxWidth(),
                                        label = { Text("Web search query (optional)") },
                                        placeholder = {
                                            Text("Leave blank to auto-search from your context/message")
                                        },
                                        singleLine = true,
                                        shape = RoundedCornerShape(16.dp),
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                AssistChip(
                                    onClick = { imagePicker.launch(arrayOf("image/*")) },
                                    label = { Text("Add screenshot") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.AddPhotoAlternate,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    colors = AssistChipDefaults.assistChipColors(),
                                )
                                AssistChip(
                                    onClick = { showAddLinkDialog = true },
                                    label = { Text("Add link") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.Link,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                )
                                AssistChip(
                                    onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                                    label = { Text("Add PDF/report") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.Description,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                )
                                FilterChip(
                                    selected = state.webSearchEnabled,
                                    onClick = onToggleWebSearch,
                                    label = { Text("Web search") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.Public,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                )
                                AssistChip(
                                    onClick = onToggleContextField,
                                    label = { Text(if (state.showContextField) "Hide context" else "Add context") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.AttachFile,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                )
                                if (state.mode == ConversationMode.FLIRTATIOUS) {
                                    AssistChip(
                                        onClick = {
                                            // Adds the request under anything already typed (a pasted bio,
                                            // a note about their story) instead of silently doing nothing.
                                            val request = OPENER_REQUEST
                                            if (!state.inputText.contains(request)) {
                                                onInputTextChanged(
                                                    listOf(state.inputText.trim(), request)
                                                        .filter { it.isNotBlank() }
                                                        .joinToString("\n\n"),
                                                )
                                            }
                                        },
                                        label = { Text("Get an opener") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.AutoAwesome,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        },
                                    )
                                }
                                AssistChip(
                                    onClick = { showToneControls = !showToneControls },
                                    label = { Text("Tone") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.Tune,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                )
                            }

                            if (state.isProcessingAttachment) {
                                Spacer(modifier = Modifier.height(12.dp))
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Processing attachment…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            if (state.attachments.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(12.dp))
                                AttachmentTray(
                                    attachments = state.attachments,
                                    onRemove = onRemoveAttachment,
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = showToneControls) {
                        ToneControlsPanel(
                            mode = state.mode,
                            selectedTone = state.tone.tonePreset,
                            warmth = state.tone.warmth,
                            directness = state.tone.directness,
                            length = state.tone.length,
                            playfulness = state.tone.playfulness,
                            onTonePresetSelected = onTonePresetSelected,
                            onWarmthChanged = onWarmthChanged,
                            onDirectnessChanged = onDirectnessChanged,
                            onLengthChanged = onLengthChanged,
                            onPlayfulnessChanged = onPlayfulnessChanged,
                        )
                    }

                    Button(
                        onClick = onGenerate,
                        enabled = !state.isGenerating && !state.isProcessingAttachment,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        if (state.isGenerating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Crafting replies…")
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Generate replies")
                        }
                    }

                    if (state.isGenerating) {
                        Text(
                            text = "Reading the context and drafting options…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }

            if (!state.isGenerating) {
                item(key = "empty_state") {
                    EmptyCoachState()
                }
            }
        }

            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .imePadding()
                    .padding(bottom = if (state.isChatActive) 150.dp else 0.dp),
            )
        }
    }
}

@Composable
private fun CoachChatBody(
    state: CoachUiState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    theyRepliedMode: Boolean,
    onToggleTheyReplied: () -> Unit,
    chat: CoachChatActions,
    onTonePresetSelected: (String) -> Unit,
    onAddImage: () -> Unit,
    onAddPdf: () -> Unit,
    onAddLink: () -> Unit,
    onMic: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onSend: () -> Unit,
    onRefine: (ReplyOption, String) -> Unit,
    onCopy: (turnId: String, index: Int, text: String) -> Unit,
    onShare: (turnId: String, index: Int, text: String) -> Unit,
    onSelectPersona: (String?) -> Unit,
    onAddPersona: () -> Unit,
    onEditPersona: (SavedPersonaEntity) -> Unit,
) {
    val lastCoachId = state.chatTurns.lastOrNull { it.role == ChatTurn.Role.COACH }?.id
    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "persona_row") {
                PersonaPickerRow(
                    personas = state.personas,
                    selectedId = state.selectedPersonaId,
                    onSelect = onSelectPersona,
                    onAdd = onAddPersona,
                    onEdit = onEditPersona,
                )
            }
            state.latestVibe?.let { vibe ->
                item(key = "vibe") {
                    VibeMeter(vibe = vibe, previous = state.previousVibe)
                }
            }
            items(items = state.chatTurns, key = { it.id }) { turn ->
                when (turn.role) {
                    ChatTurn.Role.USER -> UserChatBubble(turn = turn)
                    ChatTurn.Role.COACH -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CoachChatBubble(turn = turn)
                        val isLatest = turn.id == lastCoachId
                        val shown = if (isLatest) turn.options else turn.options.take(1)
                        shown.forEachIndexed { index, option ->
                            SuggestedReplyCard(
                                option = option,
                                feedback = state.feedback["${turn.id}_$index"] ?: 0,
                                onCopy = { text -> onCopy(turn.id, index, text) },
                                onShare = { text -> onShare(turn.id, index, text) },
                                onRate = { value -> chat.rateOption(turn.id, index, value) },
                                onRefine = { instruction -> onRefine(option, instruction) },
                                modifier = if (isLatest) Modifier else Modifier.alpha(0.7f),
                            )
                        }
                    }
                }
            }
            if (state.isGenerating) {
                item(key = "typing") { TypingIndicator() }
            } else {
                item(key = "chips") {
                    CoachPromptChips(
                        followUpQuestions = state.followUpQuestions,
                        quickActions = state.quickActions,
                        onQuestionTapped = { question -> chat.onChatInputChanged("$question ") },
                        onQuickAction = { action -> chat.sendChatMessage(action) },
                    )
                }
            }
            item(key = "bottom_space") { Spacer(modifier = Modifier.height(4.dp)) }
        }

        if (state.isProcessingAttachment) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        ChatComposer(
            value = state.chatInput,
            onValueChange = chat::onChatInputChanged,
            placeholder = state.selectedPersona?.let { "Paste ${it.name}'s texts or tell me what's going on" }
                ?: "Paste their texts or tell me what's going on",
            pendingAttachments = state.attachments,
            isBusy = state.isGenerating || state.isProcessingAttachment,
            theyRepliedMode = theyRepliedMode,
            onToggleTheyReplied = onToggleTheyReplied,
            tonePresets = state.mode.tonePresets,
            selectedTone = state.tone.tonePreset,
            onToneSelected = onTonePresetSelected,
            onAddImage = onAddImage,
            onAddPdf = onAddPdf,
            onAddLink = onAddLink,
            onMic = onMic,
            onRemoveAttachment = onRemoveAttachment,
            onSend = onSend,
            modifier = Modifier.imePadding(),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ToneControlsPanel(
    mode: ConversationMode,
    selectedTone: String,
    warmth: Int,
    directness: Int,
    length: Int,
    playfulness: Int,
    onTonePresetSelected: (String) -> Unit,
    onWarmthChanged: (Int) -> Unit,
    onDirectnessChanged: (Int) -> Unit,
    onLengthChanged: (Int) -> Unit,
    onPlayfulnessChanged: (Int) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Tone controls",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Pick a preset, then fine-tune how the reply should land.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(12.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                mode.tonePresets.forEach { preset ->
                    val selected = preset == selectedTone
                    FilterChip(
                        selected = selected,
                        onClick = { onTonePresetSelected(preset) },
                        label = { Text(preset) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            ToneSlider(
                label = "Warmth",
                value = warmth,
                valueLabel = warmthLabel(warmth),
                onValueChange = onWarmthChanged,
            )
            Spacer(modifier = Modifier.height(10.dp))
            ToneSlider(
                label = "Directness",
                value = directness,
                valueLabel = directnessLabel(directness),
                onValueChange = onDirectnessChanged,
            )
            Spacer(modifier = Modifier.height(10.dp))
            ToneSlider(
                label = "Length",
                value = length,
                valueLabel = lengthLabel(length),
                onValueChange = onLengthChanged,
            )

            if (mode == ConversationMode.FLIRTATIOUS || mode == ConversationMode.EMAIL) {
                Spacer(modifier = Modifier.height(10.dp))
                ToneSlider(
                    label = "Playfulness",
                    value = playfulness,
                    valueLabel = playfulnessLabel(playfulness),
                    onValueChange = onPlayfulnessChanged,
                )
            }
        }
    }
}

@Composable
private fun ToneSlider(
    label: String,
    value: Int,
    valueLabel: String,
    onValueChange: (Int) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.toInt()) },
            valueRange = 0f..100f,
            steps = 4,
        )
    }
}

@Composable
private fun EmptyCoachState() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 20.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "What are you replying to?",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Paste a message, add a screenshot, or drop a PDF/report. ConvoCraft reads the context and drafts replies that land.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
    }
}

private fun shareText(context: android.content.Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "Share reply"))
}

private fun warmthLabel(value: Int): String = when {
    value <= 20 -> "Cool"
    value <= 40 -> "Slightly warm"
    value <= 60 -> "Balanced"
    value <= 80 -> "Warm"
    else -> "Very warm"
}

private fun directnessLabel(value: Int): String = when {
    value <= 20 -> "Very gentle"
    value <= 40 -> "Tactful"
    value <= 60 -> "Balanced"
    value <= 80 -> "Direct"
    else -> "Very direct"
}

private fun lengthLabel(value: Int): String = when {
    value <= 20 -> "Very short"
    value <= 40 -> "Short"
    value <= 60 -> "Medium"
    value <= 80 -> "Detailed"
    else -> "Thorough"
}

private fun playfulnessLabel(value: Int): String = when {
    value <= 20 -> "Serious"
    value <= 40 -> "Light"
    value <= 60 -> "Playful"
    value <= 80 -> "Witty"
    else -> "Very playful"
}

private const val OPENER_REQUEST = "Give me 3 sharp, natural openers for this story or profile (avoid plain Hey)."
