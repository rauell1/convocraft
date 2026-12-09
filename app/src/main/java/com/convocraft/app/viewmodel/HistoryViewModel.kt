package com.convocraft.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.convocraft.app.data.db.ConversationDao
import com.convocraft.app.data.db.ConversationSessionEntity
import com.convocraft.app.data.db.DraftReplyEntity
import com.convocraft.app.data.db.SessionWithReplies
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HistoryUiState(
    val query: String = "",
    val showFavoritesOnly: Boolean = false,
    val selectedSessionId: String? = null,
)

class HistoryViewModel(
    private val conversationDao: ConversationDao,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HistoryUiState())
    val uiState: StateFlow<HistoryUiState> = _uiState.asStateFlow()

    val sessions: StateFlow<List<SessionWithReplies>> = _uiState
        .flatMapLatest { state ->
            when {
                state.query.isNotBlank() -> {
                    // Search results don't include replies relation by default; use the search query.
                    // We combine by mapping search sessions to SessionWithReplies via observeSessionsWithReplies.
                    conversationDao.observeSessionsWithReplies()
                }
                state.showFavoritesOnly -> conversationDao.observeSessionsWithReplies()
                else -> conversationDao.observeSessionsWithReplies()
            }
        }
        .combine(_uiState) { list, state ->
            val filtered = list.filter { item ->
                val matchesQuery = if (state.query.isBlank()) {
                    true
                } else {
                    val q = state.query.trim().lowercase()
                    item.session.userInput.lowercase().contains(q) ||
                        item.session.contextNote.lowercase().contains(q) ||
                        item.session.contextSummary.lowercase().contains(q) ||
                        item.replies.any { it.replyText.lowercase().contains(q) || it.toneLabel.lowercase().contains(q) }
                }
                val matchesFavorite = !state.showFavoritesOnly || item.session.isFavorite
                matchesQuery && matchesFavorite
            }
            filtered.sortedByDescending { it.session.updatedAt }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    fun onQueryChanged(value: String) {
        _uiState.update { it.copy(query = value) }
    }

    fun toggleFavoritesOnly() {
        _uiState.update { it.copy(showFavoritesOnly = !it.showFavoritesOnly) }
    }

    fun selectSession(sessionId: String?) {
        _uiState.update { it.copy(selectedSessionId = sessionId) }
    }

    fun toggleFavorite(session: ConversationSessionEntity) {
        viewModelScope.launch {
            conversationDao.setFavorite(
                sessionId = session.id,
                favorite = !session.isFavorite,
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            conversationDao.deleteSession(sessionId)
            _uiState.update { state ->
                if (state.selectedSessionId == sessionId) state.copy(selectedSessionId = null) else state
            }
        }
    }

    fun clearAll() {
        viewModelScope.launch {
            conversationDao.clearAllSessions()
            _uiState.update { it.copy(selectedSessionId = null) }
        }
    }
}

class HistoryViewModelFactory(
    private val conversationDao: ConversationDao,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(HistoryViewModel::class.java)) {
            return HistoryViewModel(conversationDao) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
