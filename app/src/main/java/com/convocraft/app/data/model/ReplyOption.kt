package com.convocraft.app.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One AI-generated reply variant. The UI renders these as selectable cards.
 */
@Serializable
data class ReplyOption(
    @SerialName("toneLabel")
    val toneLabel: String = "",

    @SerialName("replyText")
    val replyText: String = "",

    @SerialName("strategyNote")
    val strategyNote: String = "",

    @SerialName("riskFlags")
    val riskFlags: List<String> = emptyList(),
)

/**
 * The coach's read on how receptive / positive the other side is.
 * score: 0 (cold, hostile, uninterested) to 100 (warm, very receptive). -1 means unknown.
 */
@Serializable
data class VibeRead(
    @SerialName("label")
    val label: String = "",

    @SerialName("score")
    val score: Int = -1,
)

/**
 * Top-level structured response expected from the model.
 */
@Serializable
data class AiReplyResponse(
    @SerialName("options")
    val options: List<ReplyOption> = emptyList(),

    @SerialName("contextSummary")
    val contextSummary: String = "",

    /** Conversational, personal message from the coach to the user. */
    @SerialName("coachMessage")
    val coachMessage: String = "",

    @SerialName("vibe")
    val vibe: VibeRead? = null,

    /** Questions the coach asks the user to personalize the next round. */
    @SerialName("followUpQuestions")
    val followUpQuestions: List<String> = emptyList(),

    /** Short tap-able next moves, e.g. "Make it funnier". */
    @SerialName("quickActions")
    val quickActions: List<String> = emptyList(),

    /** New durable facts learned about the other person, saved to their profile. */
    @SerialName("newFacts")
    val newFacts: List<String> = emptyList(),

    /** The coach's updated summary of the whole chat, kept so long chats stay coherent. */
    @SerialName("chatSummary")
    val chatSummary: String = "",
)
