package com.convocraft.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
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
}
