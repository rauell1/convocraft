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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Link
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.convocraft.app.data.model.ConversationMode
import com.convocraft.app.data.model.ReplyOption
import com.convocraft.app.ui.components.AttachmentTray
import com.convocraft.app.ui.components.ModeSelectorRow
import com.convocraft.app.ui.components.ReplyVariantCard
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

    LaunchedEffect(state.options.size, state.activeSessionId) {
        if (state.options.isNotEmpty()) {
            // Scroll to the results area when new options arrive.
            // Item 0 = header/input section, item 1 = results header.
            val target = 1
            if (listState.layoutInfo.totalItemsCount > target) {
                listState.animateScrollToItem(target)
            }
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
                        text = "ConvoCraft",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Say it better.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            actions = {
                IconButton(onClick = onClear) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Clear draft",
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
            ),
            windowInsets = WindowInsets(0, 0, 0, 0),
        )

        Box(modifier = Modifier.fillMaxSize()) {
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
                                    Text("Paste the message you received, or describe what you need to say…")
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

            if (state.options.isNotEmpty()) {
                item(key = "results_header") {
                    Column(modifier = Modifier.padding(top = 4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Your drafts",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            if (state.lastModelUsed.isNotBlank()) {
                                Text(
                                    text = state.lastModelUsed.substringAfterLast('/'),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (state.contextSummary.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = state.contextSummary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                itemsIndexed(
                    items = state.options,
                    key = { index, option -> "${state.activeSessionId ?: "new"}_${index}_${option.toneLabel}" },
                ) { index, option ->
                    ReplyVariantCard(
                        option = option,
                        index = index,
                        onCopy = { selected ->
                            clipboard.setText(AnnotatedString(selected.replyText))
                            scope.launch {
                                snackbarHostState.showSnackbar("Copied to clipboard")
                            }
                        },
                        onShare = { selected ->
                            shareText(context, selected.replyText)
                        },
                        onRefine = onRefine,
                    )
                }

                item(key = "results_footer") {
                    Spacer(modifier = Modifier.height(24.dp))
                }
            } else if (!state.isGenerating) {
                item(key = "empty_state") {
                    EmptyCoachState()
                }
            }
        }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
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
