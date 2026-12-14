package com.convocraft.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.convocraft.app.BuildConfig
import com.convocraft.app.ai.ModelRouter
import com.convocraft.app.data.prefs.AppSettings
import com.convocraft.app.updater.GitHubReleaseUpdater
import com.convocraft.app.viewmodel.SettingsUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    uiState: SettingsUiState,
    updater: GitHubReleaseUpdater,
    onApiKeyInputChanged: (String) -> Unit,
    onToggleApiKeyVisibility: () -> Unit,
    onSaveApiKey: () -> Unit,
    onClearApiKey: () -> Unit,
    onTestConnection: () -> Unit,
    onTextModelChanged: (String) -> Unit,
    onVisionModelChanged: (String) -> Unit,
    onFallbackModelChanged: (String) -> Unit,
    onModelApiKeyChanged: (String, String) -> Unit,
    onToggleModelApiKeyVisibility: (String) -> Unit,
    onSaveModelApiKey: (String) -> Unit,
    onTestModelConnection: (String) -> Unit,
    onResetModelDefaults: () -> Unit,
    onFastModeChanged: (Boolean) -> Unit,
    onRedactPiiChanged: (Boolean) -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    modifier: Modifier = Modifier,
    backupSection: @Composable () -> Unit = {},
) {
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Keys, models, privacy, updates",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
            ),
            windowInsets = WindowInsets(0, 0, 0, 0),
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "models") {
                SettingsSectionCard(
                    title = "Models & per-model API keys",
                    subtitle = "Assign a model ID and its dedicated nvapi-... key side by side. Leave a model's key blank to use the default key below.",
                ) {
                    ModelWithApiKeyEditor(
                        roleTitle = "Text model (fast text drafts)",
                        modelId = settings.textModel,
                        onModelIdChanged = onTextModelChanged,
                        presets = ModelRouter.PRESETS,
                        uiState = uiState,
                        onApiKeyChanged = onModelApiKeyChanged,
                        onToggleVisibility = onToggleModelApiKeyVisibility,
                        onSaveKey = onSaveModelApiKey,
                        onTestModel = onTestModelConnection,
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp))

                    ModelWithApiKeyEditor(
                        roleTitle = "Vision model (screenshots, photos, PDFs)",
                        modelId = settings.visionModel,
                        onModelIdChanged = onVisionModelChanged,
                        presets = ModelRouter.PRESETS.filter { it.supportsVision } +
                            ModelRouter.PRESETS.filterNot { it.supportsVision },
                        uiState = uiState,
                        onApiKeyChanged = onModelApiKeyChanged,
                        onToggleVisibility = onToggleModelApiKeyVisibility,
                        onSaveKey = onSaveModelApiKey,
                        onTestModel = onTestModelConnection,
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp))

                    ModelWithApiKeyEditor(
                        roleTitle = "Fallback text model",
                        modelId = settings.fallbackTextModel,
                        onModelIdChanged = onFallbackModelChanged,
                        presets = ModelRouter.PRESETS,
                        uiState = uiState,
                        onApiKeyChanged = onModelApiKeyChanged,
                        onToggleVisibility = onToggleModelApiKeyVisibility,
                        onSaveKey = onSaveModelApiKey,
                        onTestModel = onTestModelConnection,
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Fast responses",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Uses on-device OCR to read chat screenshots instantly with your fast text model, and disables hidden thinking tokens. Turn off to send full images to the vision model.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = settings.fastMode,
                            onCheckedChange = onFastModeChanged,
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(onClick = onResetModelDefaults) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reset model defaults")
                    }
                }
            }

            item(key = "api_key") {
                SettingsSectionCard(
                    title = "Default NVIDIA API key (fallback)",
                    subtitle = "Used for any model that does not have its own key assigned above. Stored locally in encrypted storage.",
                ) {
                    OutlinedTextField(
                        value = uiState.apiKeyInput,
                        onValueChange = onApiKeyInputChanged,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("API key") },
                        placeholder = { Text("nvapi-…") },
                        leadingIcon = {
                            Icon(imageVector = Icons.Outlined.Key, contentDescription = null)
                        },
                        trailingIcon = {
                            IconButton(onClick = onToggleApiKeyVisibility) {
                                Icon(
                                    imageVector = if (uiState.isApiKeyVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = if (uiState.isApiKeyVisible) "Hide key" else "Show key",
                                )
                            }
                        },
                        visualTransformation = if (uiState.isApiKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Button(
                            onClick = onSaveApiKey,
                            enabled = !uiState.isSavingApiKey,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Save,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save")
                        }

                        OutlinedButton(
                            onClick = onTestConnection,
                            enabled = !uiState.isTestingConnection,
                        ) {
                            if (uiState.isTestingConnection) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Testing…")
                            } else {
                                Text("Test connection")
                            }
                        }

                        TextButton(onClick = onClearApiKey) {
                            Text("Clear")
                        }
                    }

                    if (!uiState.testConnectionMessage.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        StatusMessage(
                            message = uiState.testConnectionMessage,
                            success = uiState.testConnectionSuccess,
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Get a free key at build.nvidia.com. ConvoCraft calls NVIDIA's OpenAI-compatible endpoint directly from your device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "privacy") {
                SettingsSectionCard(
                    title = "Privacy",
                    subtitle = "Control what leaves your device.",
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Redact sensitive info before sending",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Masks emails, phone numbers, card numbers, and common ID patterns in text before calling the AI. Images/PDF pages are still sent when visual analysis is needed.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = settings.redactPii,
                            onCheckedChange = onRedactPiiChanged,
                        )
                    }
                }
            }

            item(key = "updates") {
                SettingsSectionCard(
                    title = "App updates",
                    subtitle = "ConvoCraft checks GitHub Releases for new APKs.",
                ) {
                    InfoRow(label = "Installed version", value = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    Spacer(modifier = Modifier.height(6.dp))
                    InfoRow(label = "Update source", value = "${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}")
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = onCheckForUpdates,
                            enabled = !uiState.isCheckingUpdate,
                        ) {
                            if (uiState.isCheckingUpdate) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Checking…")
                            } else {
                                Text("Check for updates")
                            }
                        }

                        if (uiState.availableUpdate != null && !uiState.showUpdateDialog) {
                            OutlinedButton(onClick = onOpenUpdateDialog) {
                                Text("View update")
                            }
                        }
                    }

                    if (!uiState.updateMessage.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = uiState.updateMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (!updater.isConfigured()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        StatusMessage(
                            message = "Update checks are not configured for this build. Set githubOwner/githubRepo in gradle.properties or use the GitHub Actions release build.",
                            success = false,
                        )
                    }
                }
            }

            item(key = "backup") {
                backupSection()
            }

            item(key = "about") {
                SettingsSectionCard(
                    title = "About",
                    subtitle = "ConvoCraft helps you say the right thing, in the right tone.",
                ) {
                    Text(
                        text = "Modes: Professional / Workplace, Business & Negotiations, Formal & Casual Emails, Flirtatious / Dating.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Inputs: typed messages, chat screenshots, photos, PDFs, and long reports.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Built with Kotlin, Jetpack Compose, Room, and NVIDIA NIM.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                context.startActivity(updater.openUrlIntent(updater.websiteUrl()))
                            },
                        ) {
                            Text("Website")
                        }
                        OutlinedButton(
                            onClick = {
                                context.startActivity(updater.openUrlIntent(updater.releasesPageUrl()))
                            },
                        ) {
                            Text("Releases")
                        }
                    }
                }
            }

            item(key = "bottom") {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun ModelWithApiKeyEditor(
    roleTitle: String,
    modelId: String,
    onModelIdChanged: (String) -> Unit,
    presets: List<ModelRouter.ModelPreset>,
    uiState: SettingsUiState,
    onApiKeyChanged: (String, String) -> Unit,
    onToggleVisibility: (String) -> Unit,
    onSaveKey: (String) -> Unit,
    onTestModel: (String) -> Unit,
) {
    val normalizedKey = modelId.trim().lowercase()
    val apiKeyValue = uiState.modelApiKeyInputs[normalizedKey].orEmpty()
    val isVisible = normalizedKey in uiState.visibleModelKeyIds
    val isTesting = uiState.testingModelId == normalizedKey
    val status = uiState.modelStatusMessages[normalizedKey]

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = roleTitle,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            presets.forEach { preset ->
                val selected = modelId.trim().equals(preset.id, ignoreCase = true)
                FilterChip(
                    selected = selected,
                    onClick = { onModelIdChanged(preset.id) },
                    label = {
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            OutlinedTextField(
                value = modelId,
                onValueChange = onModelIdChanged,
                modifier = Modifier.weight(1.15f),
                label = { Text("Model name") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
            )
            OutlinedTextField(
                value = apiKeyValue,
                onValueChange = { onApiKeyChanged(modelId, it) },
                modifier = Modifier.weight(0.85f),
                label = { Text("API key") },
                placeholder = { Text("nvapi-...") },
                trailingIcon = {
                    IconButton(onClick = { onToggleVisibility(modelId) }) {
                        Icon(
                            imageVector = if (isVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (isVisible) "Hide key" else "Show key",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
                visualTransformation = if (isVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = { onSaveKey(modelId) },
                enabled = modelId.isNotBlank(),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Save,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Save key")
            }

            TextButton(
                onClick = { onTestModel(modelId) },
                enabled = modelId.isNotBlank() && !isTesting,
            ) {
                if (isTesting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Testing...")
                } else {
                    Text("Test model")
                }
            }
        }

        if (status != null) {
            Spacer(modifier = Modifier.height(6.dp))
            StatusMessage(message = status.first, success = status.second)
        }
    }
}

@Composable
internal fun SettingsSectionCard(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
internal fun StatusMessage(
    message: String,
    success: Boolean,
) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(
            imageVector = if (success) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
            contentDescription = null,
            tint = if (success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = if (success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
