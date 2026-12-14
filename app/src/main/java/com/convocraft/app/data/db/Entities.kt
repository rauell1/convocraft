package com.convocraft.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import kotlinx.serialization.Serializable

@Entity(tableName = "conversation_sessions")
@Serializable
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

    /** The chat thread this session belongs to, so History can reopen the full chat. */
    @ColumnInfo(name = "thread_key", defaultValue = "''")
    val threadKey: String = "",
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
@Serializable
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
@Serializable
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

/**
 * One coaching chat. The live chats are keyed by contact id or "scratch"; when the user
 * starts a new chat the old one is kept under an "archived_..." key instead of deleted.
 */
@Entity(
    tableName = "chat_threads",
    indices = [Index(value = ["updated_at"])],
)
@Serializable
data class ChatThreadEntity(
    @PrimaryKey
    @ColumnInfo(name = "thread_key")
    val threadKey: String,

    @ColumnInfo(name = "mode_id")
    val modeId: String = "",

    @ColumnInfo(name = "title")
    val title: String = "",

    /** "turnId_optionIndex" to +1 or -1, as JSON. */
    @ColumnInfo(name = "feedback_json")
    val feedbackJson: String = "{}",

    @ColumnInfo(name = "context_digest")
    val contextDigest: String = "",

    /** The coach's own running summary of the chat, refreshed every turn. */
    @ColumnInfo(name = "running_summary")
    val runningSummary: String = "",

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatThreadEntity::class,
            parentColumns = ["thread_key"],
            childColumns = ["thread_key"],
            onDelete = ForeignKey.CASCADE,
            onUpdate = ForeignKey.CASCADE,
        ),
    ],
    primaryKeys = ["thread_key", "seq"],
    indices = [Index(value = ["thread_key"])],
)
@Serializable
data class ChatMessageEntity(
    @ColumnInfo(name = "thread_key")
    val threadKey: String,

    /** Position in the thread, so messages always load in order. */
    @ColumnInfo(name = "seq")
    val seq: Int,

    @ColumnInfo(name = "turn_id")
    val turnId: String,

    @ColumnInfo(name = "role")
    val role: String,

    @ColumnInfo(name = "text")
    val text: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "image_uris_json")
    val imageUrisJson: String = "[]",

    @ColumnInfo(name = "attachment_labels_json")
    val attachmentLabelsJson: String = "[]",

    @ColumnInfo(name = "options_json")
    val optionsJson: String = "[]",

    @ColumnInfo(name = "vibe_json")
    val vibeJson: String = "",

    /** Model that wrote this coach message; empty for the user's own messages. */
    @ColumnInfo(name = "model")
    val model: String = "",
)

/** One request to a model: the first try, or the fallback after it failed. */
@Entity(
    tableName = "model_runs",
    indices = [Index(value = ["created_at"]), Index(value = ["model"])],
)
@Serializable
data class ModelRunEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "model")
    val model: String,

    @ColumnInfo(name = "mode")
    val mode: String,

    /** "primary" or "fallback". */
    @ColumnInfo(name = "attempt")
    val attempt: String,

    @ColumnInfo(name = "is_multimodal")
    val isMultimodal: Boolean,

    /** "success", "scrambled", "timeout", "network", "rate_limited", "rejected" or "error". */
    @ColumnInfo(name = "outcome")
    val outcome: String,

    @ColumnInfo(name = "http_code")
    val httpCode: Int = 0,

    @ColumnInfo(name = "latency_ms")
    val latencyMs: Long,

    @ColumnInfo(name = "option_count")
    val optionCount: Int = 0,

    @ColumnInfo(name = "output_chars")
    val outputChars: Int = 0,

    @ColumnInfo(name = "turn_id")
    val turnId: String = "",

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),
)

/** What the user did with one suggested reply, credited to the model that wrote it. */
@Entity(
    tableName = "reply_feedback",
    indices = [Index(value = ["model"]), Index(value = ["created_at"])],
)
@Serializable
data class ReplyFeedbackEntity(
    /** "turnId_optionIndex". */
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "turn_id")
    val turnId: String,

    @ColumnInfo(name = "option_index")
    val optionIndex: Int,

    @ColumnInfo(name = "model")
    val model: String,

    @ColumnInfo(name = "mode")
    val mode: String,

    /** +1 thumbs up, -1 thumbs down, 0 none. */
    @ColumnInfo(name = "rating")
    val rating: Int = 0,

    @ColumnInfo(name = "copied")
    val copied: Boolean = false,

    /** Copied or shared after the user changed the text. */
    @ColumnInfo(name = "edited")
    val edited: Boolean = false,

    @ColumnInfo(name = "shared")
    val shared: Boolean = false,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis(),
)
