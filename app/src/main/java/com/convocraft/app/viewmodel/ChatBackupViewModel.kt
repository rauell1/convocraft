package com.convocraft.app.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.convocraft.app.data.backup.BackupSummary
import com.convocraft.app.data.backup.ChatBackupCrypto
import com.convocraft.app.data.backup.ChatBackupManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChatBackupUiState(
    val busy: Boolean = false,
    val message: String? = null,
    val success: Boolean = false,
)

class ChatBackupViewModel(private val manager: ChatBackupManager) : ViewModel() {

    private val state = MutableStateFlow(ChatBackupUiState())
    val uiState: StateFlow<ChatBackupUiState> = state.asStateFlow()

    fun export(uri: Uri, password: CharArray) = launchJob(password, "Backup saved") { manager.export(uri, it) }

    fun import(uri: Uri, password: CharArray) = launchJob(password, "Restored") { manager.import(uri, it) }

    fun clearMessage() = state.update { it.copy(message = null) }

    private fun launchJob(password: CharArray, verb: String, block: suspend (CharArray) -> BackupSummary) {
        if (state.value.busy) return
        state.value = ChatBackupUiState(busy = true)
        viewModelScope.launch {
            val result = runCatching { block(password) }
            password.fill('\u0000')
            state.value = result.fold(
                onSuccess = { ChatBackupUiState(message = "$verb: ${it.chats} chats, ${it.messages} messages.", success = true) },
                onFailure = { e ->
                    val text = when (e) {
                        is ChatBackupCrypto.WrongPasswordException,
                        is ChatBackupCrypto.NotABackupException -> e.message
                        is kotlinx.serialization.SerializationException -> "The backup could not be read."
                        else -> e.message ?: "Something went wrong."
                    }
                    ChatBackupUiState(message = text, success = false)
                },
            )
        }
    }
}

class ChatBackupViewModelFactory(private val manager: ChatBackupManager) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(ChatBackupViewModel::class.java)) {
            return ChatBackupViewModel(manager) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
