package com.convocraft.app.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.convocraft.app.data.db.SavedPersonaEntity
import com.convocraft.app.data.model.AttachmentItem
import com.convocraft.app.data.model.ChatTurn
import com.convocraft.app.data.model.ReplyOption
import com.convocraft.app.data.model.UserProfile
import com.convocraft.app.data.model.VibeRead

// ---------------------------------------------------------------------------
// Vibe meter
// ---------------------------------------------------------------------------

fun vibeEmoji(score: Int): String = when {
    score < 0 -> "💬"
    score < 25 -> "🥶"
    score < 45 -> "😐"
    score < 65 -> "🙂"
    score < 85 -> "😊"
    else -> "😍"
}

private fun vibeColor(score: Int): Color = when {
    score < 25 -> Color(0xFF64B5F6)
    score < 45 -> Color(0xFFFFB74D)
    score < 65 -> Color(0xFFC0CA33)
    else -> Color(0xFF66BB6A)
}

/**
 * "🙂 Warming up 52% ↓" style read on the other person, with a trend vs the previous turn.
 */
@Composable
fun VibeMeter(
    vibe: VibeRead,
    previous: VibeRead?,
    modifier: Modifier = Modifier,
) {
    val score = vibe.score
    val animated by animateFloatAsState(
        targetValue = if (score >= 0) score / 100f else 0f,
        animationSpec = tween(700),
        label = "vibe",
    )
    val delta = if (score >= 0 && previous != null && previous.score >= 0) score - previous.score else 0
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = vibeEmoji(score), style = MaterialTheme.typography.titleLarge)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = vibe.label.ifBlank { "Reading the vibe" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (score >= 0) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "$score%",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = vibeColor(score),
                )
                if (delta != 0) {
                    Icon(
                        imageVector = if (delta > 0) Icons.Outlined.ArrowUpward else Icons.Outlined.ArrowDownward,
                        contentDescription = if (delta > 0) "Vibe up" else "Vibe down",
                        tint = vibeColor(score),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        if (score >= 0) {
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { animated },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = vibeColor(score),
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Bubbles
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UserChatBubble(turn: ChatTurn, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
    ) {
        if (turn.imageUris.isNotEmpty()) {
            Box(
                modifier = Modifier.padding(start = if (turn.imageUris.size > 1) 10.dp else 0.dp),
            ) {
                if (turn.imageUris.size > 1) {
                    AsyncImage(
                        model = turn.imageUris[1],
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .offset(x = (-10).dp, y = (-4).dp)
                            .size(width = 96.dp, height = 150.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.dp, MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp))
                            .alpha(0.75f)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                }
                AsyncImage(
                    model = turn.imageUris.first(),
                    contentDescription = "Shared screenshot",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = 96.dp, height = 150.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.5.dp, MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                if (turn.imageUris.size > 1) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color.Black.copy(alpha = 0.7f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp),
                    ) {
                        Text(
                            text = "+${turn.imageUris.size - 1}",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
        if (turn.attachmentLabels.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                turn.attachmentLabels.forEach { label ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
        if (turn.text.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 4.dp),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.widthIn(max = 300.dp),
            ) {
                Text(
                    text = turn.text,
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
fun CoachChatBubble(turn: ChatTurn, modifier: Modifier = Modifier) {
    if (turn.text.isBlank()) return
    Text(
        text = turn.text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = modifier
            .fillMaxWidth()
            .padding(end = 24.dp),
    )
}

@Composable
fun TypingIndicator(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "typing")
    Row(
        modifier = modifier.padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { i ->
            val alpha by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 500, delayMillis = i * 150),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "dot$i",
            )
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .alpha(alpha)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant),
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "Reading the vibe…",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---------------------------------------------------------------------------
// Suggested reply
// ---------------------------------------------------------------------------

@Composable
fun SuggestedReplyCard(
    option: ReplyOption,
    feedback: Int,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onRate: (Int) -> Unit,
    onRefine: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showWhy by remember { mutableStateOf(false) }
    var showRefine by remember { mutableStateOf(false) }
    // Saveable so an edit survives scrolling the card off screen and back.
    var isEditing by rememberSaveable(option.replyText) { mutableStateOf(false) }
    var editedText by rememberSaveable(option.replyText) { mutableStateOf(option.replyText) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = option.toneLabel.ifBlank { "Suggested reply" },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { onRate(1) }) {
                    Icon(
                        imageVector = if (feedback > 0) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                        contentDescription = "Good suggestion",
                        tint = if (feedback > 0) Color(0xFFFFB300) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = { onRate(-1) }) {
                    Icon(
                        imageVector = if (feedback < 0) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                        contentDescription = "Bad suggestion",
                        tint = if (feedback < 0) Color(0xFFFFB300) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (isEditing) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 8.dp),
                ) {
                    OutlinedTextField(
                        value = editedText,
                        onValueChange = { editedText = it },
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodyLarge,
                        shape = RoundedCornerShape(14.dp),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = {
                                val finalText = editedText.trim().ifBlank { option.replyText }
                                editedText = finalText
                                isEditing = false
                                onCopy(finalText)
                            },
                        ) {
                            Text("Copy edited")
                        }
                        TextButton(
                            onClick = {
                                editedText = editedText.trim().ifBlank { option.replyText }
                                isEditing = false
                            },
                        ) {
                            Text("Done")
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 8.dp)
                        .clickable { onCopy(editedText) },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
                    ) {
                        Text(
                            text = editedText,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = "Copy reply",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .size(18.dp),
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (option.strategyNote.isNotBlank()) {
                    TextButton(onClick = { showWhy = !showWhy }) {
                        Text(if (showWhy) "Hide why" else "Why this works")
                    }
                }
                Box {
                    TextButton(onClick = { showRefine = true }) {
                        Text("Tweak")
                        Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    DropdownMenu(expanded = showRefine, onDismissRequest = { showRefine = false }) {
                        REFINE_ACTIONS.forEach { (label, instruction) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    showRefine = false
                                    onRefine(instruction)
                                },
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                IconButton(onClick = { isEditing = !isEditing }) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "Edit reply",
                        tint = if (isEditing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = { onShare(editedText) }) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share reply", modifier = Modifier.size(18.dp))
                }
            }
            if (showWhy && option.strategyNote.isNotBlank()) {
                Text(
                    text = option.strategyNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
            if (option.riskFlags.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "⚠ " + option.riskFlags.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
        }
    }
}

private val REFINE_ACTIONS = listOf(
    "Try another angle" to "Give me 3 completely different, fresh angles instead of this one.",
    "Shorter" to "Make it shorter and punchier.",
    "Match their vibe" to "Adapt this reply spontaneously to match the other person's exact mood and energy. Keep it natural, warm, and genuinely human, never cold or rude.",
    "Nairobi banter" to "Rewrite with natural Nairobi conversational humor and light, effortless Swahili/Sheng code-switching (like Sawa, Ati, Eeh, Kumbe, Si) only where it flows naturally.",
    "Funnier" to "Make it funnier and more playful.",
    "Bolder" to "Make it bolder and more confident.",
    "Softer" to "Make it softer and warmer.",
    "More like me" to "Rewrite it so it sounds exactly like how I text.",
)

// ---------------------------------------------------------------------------
// Chips: coach questions + quick next moves
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CoachPromptChips(
    followUpQuestions: List<String>,
    quickActions: List<String>,
    onQuestionTapped: (String) -> Unit,
    onQuickAction: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (followUpQuestions.isEmpty() && quickActions.isEmpty()) return
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (followUpQuestions.isNotEmpty()) {
            Text(
                text = "Help me personalize",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            followUpQuestions.forEach { question ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onQuestionTapped(question) },
                ) {
                    Text(
                        text = question,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            }
        }
        if (quickActions.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                quickActions.forEach { action ->
                    AssistChip(onClick = { onQuickAction(action) }, label = { Text(action) })
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Composer
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatComposer(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    pendingAttachments: List<AttachmentItem>,
    isBusy: Boolean,
    theyRepliedMode: Boolean,
    onToggleTheyReplied: () -> Unit,
    tonePresets: List<String>,
    selectedTone: String,
    onToneSelected: (String) -> Unit,
    onAddImage: () -> Unit,
    onAddPdf: () -> Unit,
    onAddLink: () -> Unit,
    onMic: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAttachMenu by remember { mutableStateOf(false) }
    var showToneMenu by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            if (pendingAttachments.isNotEmpty()) {
                val pendingImages = pendingAttachments.filterIsInstance<AttachmentItem.ImageAttachment>()
                val otherAttachments = pendingAttachments.filterNot { it is AttachmentItem.ImageAttachment }
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                ) {
                    if (pendingImages.isNotEmpty()) {
                        PendingScreenshots(
                            images = pendingImages,
                            onRemove = onRemoveAttachment,
                        )
                    }
                    if (otherAttachments.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            otherAttachments.forEach { item ->
                                InputChip(
                                    selected = false,
                                    onClick = { onRemoveAttachment(item.id) },
                                    label = { Text(item.displayName.take(22), style = MaterialTheme.typography.labelSmall) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (item is AttachmentItem.WebLinkAttachment) Icons.Outlined.Link else Icons.Outlined.Description,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(Icons.Outlined.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                                    },
                                )
                            }
                        }
                    }
                }
            }
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp, max = 160.dp),
                placeholder = { Text(if (theyRepliedMode) "Paste exactly what they said…" else placeholder) },
                shape = RoundedCornerShape(18.dp),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconButton(onClick = { showAttachMenu = true }) {
                        Icon(Icons.Outlined.Add, contentDescription = "Attach")
                    }
                    DropdownMenu(expanded = showAttachMenu, onDismissRequest = { showAttachMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Screenshots") },
                            leadingIcon = { Icon(Icons.Outlined.Image, contentDescription = null) },
                            onClick = { showAttachMenu = false; onAddImage() },
                        )
                        DropdownMenuItem(
                            text = { Text("PDF or report") },
                            leadingIcon = { Icon(Icons.Outlined.Description, contentDescription = null) },
                            onClick = { showAttachMenu = false; onAddPdf() },
                        )
                        DropdownMenuItem(
                            text = { Text("Link") },
                            leadingIcon = { Icon(Icons.Outlined.Link, contentDescription = null) },
                            onClick = { showAttachMenu = false; onAddLink() },
                        )
                    }
                }
                Box(modifier = Modifier.widthIn(max = 148.dp)) {
                    AssistChip(
                        onClick = { showToneMenu = true },
                        label = {
                            Text(
                                text = selectedTone,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingIcon = { Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                    DropdownMenu(expanded = showToneMenu, onDismissRequest = { showToneMenu = false }) {
                        tonePresets.forEach { preset ->
                            DropdownMenuItem(
                                text = { Text(preset) },
                                onClick = { showToneMenu = false; onToneSelected(preset) },
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                FilterChip(
                    selected = theyRepliedMode,
                    onClick = onToggleTheyReplied,
                    label = { Text("They said") },
                )
                Spacer(modifier = Modifier.weight(1f))
                IconButton(onClick = onMic) {
                    Icon(Icons.Outlined.Mic, contentDescription = "Speak")
                }
                val canSend = !isBusy && (value.isNotBlank() || pendingAttachments.isNotEmpty())
                IconButton(onClick = onSend, enabled = canSend) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Send,
                        contentDescription = "Send",
                        tint = if (canSend) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Contacts ("Talking to")
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PersonaPickerRow(
    personas: List<SavedPersonaEntity>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    onAdd: () -> Unit,
    onEdit: (SavedPersonaEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = "Who are you talking to?",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = selectedId == null,
                onClick = { onSelect(null) },
                label = { Text("Anyone") },
            )
            personas.forEach { persona ->
                FilterChip(
                    selected = persona.id == selectedId,
                    onClick = {
                        if (persona.id == selectedId) onEdit(persona) else onSelect(persona.id)
                    },
                    label = { Text(persona.name) },
                )
            }
            AssistChip(
                onClick = onAdd,
                label = { Text("Add person") },
                leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
            )
        }
    }
}

@Composable
fun PersonaDialog(
    initial: SavedPersonaEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, notes: String) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(initial?.personaContext.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add a person" else "Edit ${initial.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Each person gets their own chat with memory. The coach also adds facts it learns along the way.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("What should the coach know?") },
                    placeholder = { Text("Matched on Hinge, loves hiking, dry humor, we have not met yet") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 110.dp),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(name, notes) }, enabled = name.isNotBlank()) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
        shape = RoundedCornerShape(24.dp),
    )
}

// ---------------------------------------------------------------------------
// "About you" profile
// ---------------------------------------------------------------------------

@Composable
fun ProfileDialog(
    initial: UserProfile,
    onDismiss: () -> Unit,
    onSave: (UserProfile) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var about by rememberSaveable { mutableStateOf(initial.aboutMe) }
    var style by rememberSaveable { mutableStateOf(initial.textingStyle) }
    var avoid by rememberSaveable { mutableStateOf(initial.avoid) }
    var samples by rememberSaveable { mutableStateOf(initial.voiceSamples) }
    var learn by rememberSaveable { mutableStateOf(initial.learnFromPicks) }
    var clearLearned by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Make it sound like you") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = "Your coach uses this to tailor every read and every reply. Stored only on this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Your name") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = about, onValueChange = { about = it },
                    label = { Text("About you") },
                    placeholder = { Text("24, software engineer in Nairobi, into football and cooking, looking for something real") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp),
                )
                OutlinedTextField(
                    value = style, onValueChange = { style = it },
                    label = { Text("How you text") },
                    placeholder = { Text("lowercase, short lines, teasing, uses 😭 and lol, never double texts") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp),
                )
                OutlinedTextField(
                    value = avoid, onValueChange = { avoid = it },
                    label = { Text("Never do this") },
                    placeholder = { Text("cheesy pickup lines, long paragraphs, sounding needy") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = samples, onValueChange = { samples = it },
                    label = { Text("Messages you have sent (one per line)") },
                    placeholder = { Text("nooo 😭 but truthfully i deserve a nobel prize") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Learn from my picks", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Replies you copy or 👍 teach the coach your voice (${initial.learnedSamples.size} learned).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = learn, onCheckedChange = { learn = it })
                }
                if (initial.learnedSamples.isNotEmpty() || initial.dislikedSamples.isNotEmpty()) {
                    TextButton(onClick = { clearLearned = !clearLearned }) {
                        Text(if (clearLearned) "Learned voice will be reset" else "Reset learned voice")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    initial.copy(
                        name = name.trim(),
                        aboutMe = about.trim(),
                        textingStyle = style.trim(),
                        avoid = avoid.trim(),
                        voiceSamples = samples.trim(),
                        learnFromPicks = learn,
                        learnedSamples = if (clearLearned) emptyList() else initial.learnedSamples,
                        dislikedSamples = if (clearLearned) emptyList() else initial.dislikedSamples,
                    ),
                )
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        shape = RoundedCornerShape(24.dp),
    )
}

/**
 * Screenshots waiting to be sent. Several show as a stack with a +N badge; tapping the stack
 * spreads them out so any single one can be removed with its own close button.
 */
@Composable
private fun PendingScreenshots(
    images: List<AttachmentItem.ImageAttachment>,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val showAll = expanded || images.size == 1

    if (showAll) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier.horizontalScroll(rememberScrollState()),
        ) {
            images.forEach { image ->
                Box(modifier = Modifier.padding(top = 4.dp, end = 4.dp)) {
                    ScreenshotThumb(uri = image.uri, description = image.displayName)
                    RemoveBadge(
                        onClick = { onRemove(image.id) },
                        modifier = Modifier.align(Alignment.TopEnd),
                    )
                }
            }
            if (images.size > 1) {
                TextButton(onClick = { expanded = false }) { Text("Done") }
            }
        }
    } else {
        Box(
            modifier = modifier
                .padding(start = 6.dp, top = 4.dp)
                .clickable(onClickLabel = "Show all screenshots") { expanded = true },
        ) {
            AsyncImage(
                model = images[images.size - 2].uri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .offset(x = (-6).dp, y = (-3).dp)
                    .size(width = 44.dp, height = 56.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, MaterialTheme.colorScheme.surface, RoundedCornerShape(10.dp))
                    .alpha(0.75f)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            ScreenshotThumb(uri = images.last().uri, description = "${images.size} screenshots attached")
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp),
            ) {
                Text(
                    text = "+${images.size - 1}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        }
    }
}

@Composable
private fun ScreenshotThumb(uri: Any?, description: String) {
    AsyncImage(
        model = uri,
        contentDescription = description,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(width = 44.dp, height = 56.dp)
            .clip(RoundedCornerShape(10.dp))
            .border(1.5.dp, MaterialTheme.colorScheme.surface, RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

@Composable
private fun RemoveBadge(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
        modifier = modifier
            .offset(x = 4.dp, y = (-4).dp)
            .size(20.dp)
            .clickable(onClickLabel = "Remove screenshot", onClick = onClick),
    ) {
        Icon(
            imageVector = Icons.Outlined.Close,
            contentDescription = "Remove screenshot",
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(2.dp),
        )
    }
}
