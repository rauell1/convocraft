package com.convocraft.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "conversation_sessions")
data class ConversationSessionEntity(
    @PrimaryKey
    val id: String,

    @ColumnInfo(name = "mode")
    val mode: String,

    @ColumnInfo(name = "user_input")
    val userInput: String,

    @ColumnInfo(name = "context_note")
    val contextNote: String = "",

    @ColumnInfo(name = "attachment_summary")
    val attachmentSummary: String = "",

    @ColumnInfo(name = "context_summary")
    val contextSummary: String = "",

    @ColumnInfo(name = "selected_tone")
    val selectedTone: String = "",

    @ColumnInfo(name = "is_favorite")
    val isFavorite: Boolean = false,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "draft_replies",
    foreignKeys = [
        ForeignKey(
            entity = ConversationSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE,
            onUpdate = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["session_id"]),
        Index(value = ["created_at"]),
    ],
)
data class DraftReplyEntity(
    @PrimaryKey
    val id: String,

    @ColumnInfo(name = "session_id")
    val sessionId: String,

    @ColumnInfo(name = "tone_label")
    val toneLabel: String,

    @ColumnInfo(name = "reply_text")
    val replyText: String,

    @ColumnInfo(name = "strategy_note")
    val strategyNote: String = "",

    /**
     * JSON-encoded list of strings.
     */
    @ColumnInfo(name = "risk_flags_json")
    val riskFlagsJson: String = "[]",

    @ColumnInfo(name = "position")
    val position: Int = 0,

    @ColumnInfo(name = "is_copied")
    val isCopied: Boolean = false,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),
)

/**
 * Saved persona / contact profile / reusable template context.
 * Lets the user keep context like "My manager, prefers concise updates" for quick reuse.
 */
@Entity(tableName = "saved_personas")
data class SavedPersonaEntity(
    @PrimaryKey
    val id: String,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "mode")
    val mode: String,

    @ColumnInfo(name = "persona_context")
    val personaContext: String,

    @ColumnInfo(name = "default_tone")
    val defaultTone: String = "",

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * Convenience relation for history/detail screens.
 */
data class SessionWithReplies(
    @Embedded
    val session: ConversationSessionEntity,

    @Relation(
        parentColumn = "id",
        entityColumn = "session_id",
    )
    val replies: List<DraftReplyEntity> = emptyList(),
)
