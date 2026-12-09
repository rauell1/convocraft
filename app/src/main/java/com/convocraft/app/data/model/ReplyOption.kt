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
 * Top-level structured response expected from the model.
 */
@Serializable
data class AiReplyResponse(
    @SerialName("options")
    val options: List<ReplyOption> = emptyList(),

    @SerialName("contextSummary")
    val contextSummary: String = "",
)
