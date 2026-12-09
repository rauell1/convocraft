package com.convocraft.app.viewmodel

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.convocraft.app.BuildConfig
import com.convocraft.app.ai.NvidiaApiClient
import com.convocraft.app.data.prefs.AppPreferences
import com.convocraft.app.data.prefs.AppSettings
import com.convocraft.app.updater.DownloadState
import com.convocraft.app.updater.GitHubReleaseUpdater
import com.convocraft.app.updater.ReleaseInfo
import com.convocraft.app.updater.UpdateCheckResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class SettingsUiState(
    val apiKeyInput: String = "",
    val isApiKeyVisible: Boolean = false,
    val isSavingApiKey: Boolean = false,
    val isTestingConnection: Boolean = false,
    val testConnectionMessage: String? = null,
    val testConnectionSuccess: Boolean = false,
    val modelApiKeyInputs: Map<String, String> = emptyMap(),
    val visibleModelKeyIds: Set<String> = emptySet(),
    val testingModelId: String? = null,
    val modelStatusMessages: Map<String, Pair<String, Boolean>> = emptyMap(),
    val isCheckingUpdate: Boolean = false,
    val updateMessage: String? = null,
    val availableUpdate: ReleaseInfo? = null,
    val updateDownloadState: DownloadState? = null,
    val downloadedApk: File? = null,
    val showUpdateDialog: Boolean = false,
)

class SettingsViewModel(
    private val appPreferences: AppPreferences,
    private val nvidiaApiClient: NvidiaApiClient,
    private val updater: GitHubReleaseUpdater,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = appPreferences.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppSettings(),
    )

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        // Pre-fill the global and per-model API key fields once (masked by default in UI).
        viewModelScope.launch {
            val key = appPreferences.getNvidiaApiKey()
            val perModelKeys = appPreferences.getAllModelApiKeys()
            _uiState.update {
                it.copy(
                    apiKeyInput = key,
                    modelApiKeyInputs = perModelKeys,
                )
            }
        }
    }

    private fun normalizeModelKey(modelId: String): String = modelId.trim().lowercase()

    fun onModelApiKeyChanged(modelId: String, value: String) {
        val k = normalizeModelKey(modelId)
        if (k.isBlank()) return
        _uiState.update { state ->
            state.copy(
                modelApiKeyInputs = state.modelApiKeyInputs + (k to value),
                modelStatusMessages = state.modelStatusMessages - k,
            )
        }
    }

    fun toggleModelApiKeyVisibility(modelId: String) {
        val k = normalizeModelKey(modelId)
        if (k.isBlank()) return
        _uiState.update { state ->
            val updated = if (k in state.visibleModelKeyIds) {
                state.visibleModelKeyIds - k
            } else {
                state.visibleModelKeyIds + k
            }
            state.copy(visibleModelKeyIds = updated)
        }
    }

    fun saveModelApiKey(modelId: String) {
        val trimmedModel = modelId.trim()
        val k = normalizeModelKey(trimmedModel)
        if (k.isBlank()) return
        val keyValue = _uiState.value.modelApiKeyInputs[k].orEmpty().trim()
        viewModelScope.launch {
            try {
                appPreferences.setModelApiKey(trimmedModel, keyValue)
                val msg = if (keyValue.isBlank()) {
                    "Cleared custom key (will use default key)."
                } else {
                    "Saved key for ${trimmedModel.substringAfterLast('/')}."
                }
                _uiState.update { state ->
                    state.copy(
                        modelApiKeyInputs = state.modelApiKeyInputs + (k to keyValue),
                        modelStatusMessages = state.modelStatusMessages + (k to (msg to true)),
                    )
                }
            } catch (e: Exception) {
                _uiState.update { state ->
                    state.copy(
                        modelStatusMessages = state.modelStatusMessages + (
                            k to ("Couldn't save key: ${e.message ?: "unknown error"}" to false)
                        ),
                    )
                }
            }
        }
    }

    fun testModelConnection(modelId: String) {
        val trimmedModel = modelId.trim()
        val k = normalizeModelKey(trimmedModel)
        if (k.isBlank()) return

        viewModelScope.launch {
            val perModelInput = _uiState.value.modelApiKeyInputs[k].orEmpty().trim()
            if (perModelInput.isNotBlank()) {
                appPreferences.setModelApiKey(trimmedModel, perModelInput)
            }
            val effectiveKey = perModelInput.ifBlank {
                _uiState.value.apiKeyInput.trim().ifBlank { appPreferences.getEffectiveApiKey(trimmedModel) }
            }
            if (effectiveKey.isBlank()) {
                _uiState.update { state ->
                    state.copy(
                        modelStatusMessages = state.modelStatusMessages + (
                            k to ("Paste an API key for this model or set a default key below." to false)
                        ),
                    )
                }
                return@launch
            }

            _uiState.update { state ->
                state.copy(
                    testingModelId = k,
                    modelStatusMessages = state.modelStatusMessages - k,
                )
            }
            try {
                val message = nvidiaApiClient.testConnection(apiKey = effectiveKey, model = trimmedModel)
                _uiState.update { state ->
                    state.copy(
                        testingModelId = null,
                        modelStatusMessages = state.modelStatusMessages + (k to (message to true)),
                    )
                }
            } catch (e: Exception) {
                _uiState.update { state ->
                    state.copy(
                        testingModelId = null,
                        modelStatusMessages = state.modelStatusMessages + (
                            k to ((e.message ?: "Connection test failed.") to false)
                        ),
                    )
                }
            }
        }
    }

    fun onApiKeyInputChanged(value: String) {
        _uiState.update {
            it.copy(
                apiKeyInput = value,
                testConnectionMessage = null,
            )
        }
    }

    fun toggleApiKeyVisibility() {
        _uiState.update { it.copy(isApiKeyVisible = !it.isApiKeyVisible) }
    }

    fun saveApiKey() {
        val key = _uiState.value.apiKeyInput.trim()
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingApiKey = true, testConnectionMessage = null) }
            try {
                appPreferences.setNvidiaApiKeyAndMark(key)
                _uiState.update {
                    it.copy(
                        isSavingApiKey = false,
                        testConnectionMessage = if (key.isBlank()) "API key cleared." else "API key saved securely on this device.",
                        testConnectionSuccess = key.isNotBlank(),
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSavingApiKey = false,
                        testConnectionMessage = "Couldn't save API key: ${e.message ?: "unknown error"}",
                        testConnectionSuccess = false,
                    )
                }
            }
        }
    }

    fun clearApiKey() {
        viewModelScope.launch {
            appPreferences.clearNvidiaApiKey()
            _uiState.update {
                it.copy(
                    apiKeyInput = "",
                    testConnectionMessage = "API key cleared.",
                    testConnectionSuccess = false,
                )
            }
        }
    }

    fun testConnection() {
        val key = _uiState.value.apiKeyInput.trim()
        if (key.isBlank()) {
            _uiState.update {
                it.copy(
                    testConnectionMessage = "Enter your NVIDIA API key first.",
                    testConnectionSuccess = false,
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isTestingConnection = true,
                    testConnectionMessage = null,
                    testConnectionSuccess = false,
                )
            }
            try {
                // Save first so the key is available app-wide.
                appPreferences.setNvidiaApiKeyAndMark(key)
                val model = settings.value.textModel
                val message = nvidiaApiClient.testConnection(apiKey = key, model = model)
                _uiState.update {
                    it.copy(
                        isTestingConnection = false,
                        testConnectionMessage = message,
                        testConnectionSuccess = true,
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isTestingConnection = false,
                        testConnectionMessage = e.message ?: "Connection test failed.",
                        testConnectionSuccess = false,
                    )
                }
            }
        }
    }

    fun setTextModel(value: String) {
        viewModelScope.launch { appPreferences.setTextModel(value) }
    }

    fun setVisionModel(value: String) {
        viewModelScope.launch { appPreferences.setVisionModel(value) }
    }

    fun setFallbackTextModel(value: String) {
        viewModelScope.launch { appPreferences.setFallbackTextModel(value) }
    }

    fun resetModelDefaults() {
        viewModelScope.launch { appPreferences.resetModelDefaults() }
    }

    fun setRedactPii(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setRedactPii(enabled) }
    }

    fun setFastMode(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setFastMode(enabled) }
    }

    fun checkForUpdates(manual: Boolean = true) {
        if (_uiState.value.isCheckingUpdate) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCheckingUpdate = true,
                    updateMessage = if (manual) "Checking for updates…" else it.updateMessage,
                )
            }
            when (val result = updater.checkForUpdate()) {
                is UpdateCheckResult.UpdateAvailable -> {
                    _uiState.update {
                        it.copy(
                            isCheckingUpdate = false,
                            availableUpdate = result.release,
                            updateMessage = "Update available: v${result.release.versionName}",
                            showUpdateDialog = true,
                            updateDownloadState = null,
                            downloadedApk = null,
                        )
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    _uiState.update {
                        it.copy(
                            isCheckingUpdate = false,
                            availableUpdate = null,
                            updateMessage = if (manual) "You're up to date (v${result.currentVersion})." else null,
                            showUpdateDialog = false,
                        )
                    }
                }
                is UpdateCheckResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isCheckingUpdate = false,
                            updateMessage = if (manual) result.message else it.updateMessage,
                        )
                    }
                }
            }
            appPreferences.setLastUpdateCheckMs(System.currentTimeMillis())
        }
    }

    fun dismissUpdateDialog() {
        if (_uiState.value.updateDownloadState is DownloadState.Progress) return
        _uiState.update { it.copy(showUpdateDialog = false) }
    }

    fun openUpdateDialog() {
        if (_uiState.value.availableUpdate != null) {
            _uiState.update { it.copy(showUpdateDialog = true) }
        }
    }

    fun downloadUpdate() {
        val release = _uiState.value.availableUpdate ?: return
        val asset = release.apkAsset ?: run {
            _uiState.update { it.copy(updateMessage = "No APK asset found on the release.") }
            return
        }
        if (_uiState.value.updateDownloadState is DownloadState.Progress) return

        viewModelScope.launch {
            updater.downloadApk(asset).collect { state ->
                _uiState.update {
                    it.copy(
                        updateDownloadState = state,
                        downloadedApk = (state as? DownloadState.Completed)?.apkFile ?: it.downloadedApk,
                        updateMessage = when (state) {
                            is DownloadState.Progress -> "Downloading update…"
                            is DownloadState.Completed -> "Download complete. Ready to install."
                            is DownloadState.Failed -> state.message
                        },
                    )
                }
            }
        }
    }

    fun getUpdater(): GitHubReleaseUpdater = updater

    fun consumeUpdateMessage() {
        _uiState.update { it.copy(updateMessage = null) }
    }
}

class SettingsViewModelFactory(
    private val appPreferences: AppPreferences,
    private val nvidiaApiClient: NvidiaApiClient,
    private val updater: GitHubReleaseUpdater,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(SettingsViewModel::class.java)) {
            return SettingsViewModel(
                appPreferences = appPreferences,
                nvidiaApiClient = nvidiaApiClient,
                updater = updater,
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
