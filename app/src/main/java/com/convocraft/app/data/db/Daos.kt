package com.convocraft.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {

    // ---- Sessions ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: ConversationSessionEntity)

    @Update
    suspend fun updateSession(session: ConversationSessionEntity)

    @Query("SELECT * FROM conversation_sessions ORDER BY updated_at DESC")
    fun observeSessions(): Flow<List<ConversationSessionEntity>>

    @Query("SELECT * FROM conversation_sessions ORDER BY updated_at DESC LIMIT :limit")
    fun observeRecentSessions(limit: Int): Flow<List<ConversationSessionEntity>>

    @Query(
        """
        SELECT * FROM conversation_sessions
        WHERE user_input LIKE '%' || :query || '%'
           OR context_note LIKE '%' || :query || '%'
           OR context_summary LIKE '%' || :query || '%'
           OR (thread_key != '' AND thread_key IN (
                SELECT thread_key FROM chat_messages WHERE text LIKE '%' || :query || '%'
           ))
        ORDER BY updated_at DESC
        """,
    )
    fun searchSessions(query: String): Flow<List<ConversationSessionEntity>>

    @Query("SELECT * FROM conversation_sessions WHERE is_favorite = 1 ORDER BY updated_at DESC")
    fun observeFavoriteSessions(): Flow<List<ConversationSessionEntity>>

    @Query("SELECT * FROM conversation_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: String): ConversationSessionEntity?

    @Query("SELECT * FROM conversation_sessions WHERE id = :sessionId LIMIT 1")
    fun observeSessionById(sessionId: String): Flow<ConversationSessionEntity?>

    @Transaction
    @Query("SELECT * FROM conversation_sessions WHERE id = :sessionId LIMIT 1")
    fun observeSessionWithReplies(sessionId: String): Flow<SessionWithReplies?>

    @Transaction
    @Query("SELECT * FROM conversation_sessions ORDER BY updated_at DESC")
    fun observeSessionsWithReplies(): Flow<List<SessionWithReplies>>

    @Query("UPDATE conversation_sessions SET is_favorite = :favorite, updated_at = :updatedAt WHERE id = :sessionId")
    suspend fun setFavorite(sessionId: String, favorite: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM conversation_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: String)

    @Query("DELETE FROM conversation_sessions")
    suspend fun clearAllSessions()

    // ---- Replies ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReplies(replies: List<DraftReplyEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReply(reply: DraftReplyEntity)

    @Query("SELECT * FROM draft_replies WHERE session_id = :sessionId ORDER BY position ASC, created_at ASC")
    fun observeRepliesForSession(sessionId: String): Flow<List<DraftReplyEntity>>

    @Query("SELECT * FROM draft_replies WHERE session_id = :sessionId ORDER BY position ASC, created_at ASC")
    suspend fun getRepliesForSession(sessionId: String): List<DraftReplyEntity>

    @Query("DELETE FROM draft_replies WHERE session_id = :sessionId")
    suspend fun deleteRepliesForSession(sessionId: String)

    @Query("UPDATE conversation_sessions SET thread_key = :newKey WHERE thread_key = :oldKey")
    suspend fun moveSessionsToThread(oldKey: String, newKey: String)

    @Query("SELECT * FROM conversation_sessions")
    suspend fun getAllSessions(): List<ConversationSessionEntity>

    @Query("SELECT * FROM draft_replies")
    suspend fun getAllReplies(): List<DraftReplyEntity>

    @Upsert
    suspend fun upsertSessions(sessions: List<ConversationSessionEntity>)

    @Upsert
    suspend fun upsertReplies(replies: List<DraftReplyEntity>)

    @Query("UPDATE draft_replies SET is_copied = 1 WHERE id = :replyId")
    suspend fun markReplyCopied(replyId: String)

    @Transaction
    suspend fun replaceSessionReplies(sessionId: String, replies: List<DraftReplyEntity>) {
        deleteRepliesForSession(sessionId)
        insertReplies(replies)
    }
}

@Dao
interface PersonaDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPersona(persona: SavedPersonaEntity)

    @Update
    suspend fun updatePersona(persona: SavedPersonaEntity)

    @Query("SELECT * FROM saved_personas ORDER BY updated_at DESC")
    fun observePersonas(): Flow<List<SavedPersonaEntity>>

    @Query("SELECT * FROM saved_personas WHERE mode = :mode ORDER BY updated_at DESC")
    fun observePersonasForMode(mode: String): Flow<List<SavedPersonaEntity>>

    @Query("SELECT * FROM saved_personas WHERE id = :id LIMIT 1")
    suspend fun getPersonaById(id: String): SavedPersonaEntity?

    @Query("DELETE FROM saved_personas WHERE id = :id")
    suspend fun deletePersona(id: String)

    @Query("DELETE FROM saved_personas")
    suspend fun clearAll()

    @Query("SELECT * FROM saved_personas")
    suspend fun getAllPersonas(): List<SavedPersonaEntity>

    @Upsert
    suspend fun upsertPersonas(personas: List<SavedPersonaEntity>)
}

@Dao
interface ChatDao {

    @Upsert
    suspend fun upsertThread(thread: ChatThreadEntity)

    @Upsert
    suspend fun upsertMessages(messages: List<ChatMessageEntity>)

    @Query("SELECT * FROM chat_threads WHERE thread_key = :key LIMIT 1")
    suspend fun getThread(key: String): ChatThreadEntity?

    @Query("SELECT * FROM chat_messages WHERE thread_key = :key ORDER BY seq ASC")
    suspend fun getMessages(key: String): List<ChatMessageEntity>

    @Query("DELETE FROM chat_messages WHERE thread_key = :key AND seq >= :fromSeq")
    suspend fun deleteMessagesFrom(key: String, fromSeq: Int)

    @Query("UPDATE chat_threads SET thread_key = :newKey, title = :title, updated_at = :updatedAt WHERE thread_key = :oldKey")
    suspend fun renameThread(oldKey: String, newKey: String, title: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM chat_threads WHERE thread_key = :key")
    suspend fun deleteThread(key: String)

    @Query("DELETE FROM chat_threads")
    suspend fun clearAll()

    @Query("SELECT * FROM chat_threads ORDER BY updated_at DESC")
    suspend fun getAllThreads(): List<ChatThreadEntity>

    @Query("SELECT * FROM chat_messages ORDER BY thread_key, seq")
    suspend fun getAllMessages(): List<ChatMessageEntity>

    @Query("SELECT COUNT(*) FROM chat_messages")
    suspend fun countMessages(): Int

    /** Writes a whole thread; messages past the end of [messages] are removed. */
    @Transaction
    suspend fun saveThread(thread: ChatThreadEntity, messages: List<ChatMessageEntity>) {
        upsertThread(thread)
        upsertMessages(messages)
        deleteMessagesFrom(thread.threadKey, messages.size)
    }
}

@Dao
interface StatsDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRun(run: ModelRunEntity)

    @Upsert
    suspend fun upsertFeedback(feedback: ReplyFeedbackEntity)

    @Query("SELECT * FROM reply_feedback WHERE id = :id LIMIT 1")
    suspend fun getFeedback(id: String): ReplyFeedbackEntity?

    @Query("SELECT * FROM model_runs WHERE created_at >= :since ORDER BY created_at ASC")
    fun observeRuns(since: Long): Flow<List<ModelRunEntity>>

    @Query("SELECT * FROM reply_feedback WHERE created_at >= :since")
    fun observeFeedback(since: Long): Flow<List<ReplyFeedbackEntity>>

    @Query("SELECT * FROM model_runs ORDER BY created_at ASC")
    suspend fun getAllRuns(): List<ModelRunEntity>

    @Query("SELECT * FROM reply_feedback")
    suspend fun getAllFeedback(): List<ReplyFeedbackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRuns(runs: List<ModelRunEntity>)

    @Upsert
    suspend fun upsertFeedbackList(items: List<ReplyFeedbackEntity>)

    @Query("DELETE FROM model_runs")
    suspend fun clearRuns()

    @Query("DELETE FROM reply_feedback")
    suspend fun clearFeedback()
}
