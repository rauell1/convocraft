package com.convocraft.app.data.model

import kotlinx.serialization.Serializable

/**
 * Everything ConvoCraft knows about the user so every draft sounds like them.
 * Stored locally as JSON in DataStore; never leaves the device except as part of a prompt.
 */
@Serializable
data class UserProfile(
    val name: String = "",
    val aboutMe: String = "",
    val textingStyle: String = "",
    val avoid: String = "",
    val voiceSamples: String = "",
    val learnFromPicks: Boolean = true,
    val learnedSamples: List<String> = emptyList(),
    /** Drafts the user gave a thumbs down; the coach steers away from these. */
    val dislikedSamples: List<String> = emptyList(),
) {
    val firstName: String
        get() = name.trim().substringBefore(' ')

    val isEmpty: Boolean
        get() = name.isBlank() && aboutMe.isBlank() && textingStyle.isBlank() &&
            avoid.isBlank() && voiceSamples.isBlank() && learnedSamples.isEmpty()

    companion object {
        const val MAX_LEARNED_SAMPLES = 6
        const val MAX_SAMPLE_CHARS = 400
    }
}

/**
 * One turn of the back-and-forth between the user and their coach.
 * Coach turns carry the suggested replies and the vibe read for that moment.
 */
@Serializable
data class ChatTurn(
    val id: String,
    val role: Role,
    val text: String,
    val createdAt: Long = System.currentTimeMillis(),
    /** Image URIs (as strings) the user attached on this turn, for thumbnails. */
    val imageUris: List<String> = emptyList(),
    /** Short labels for non-image attachments sent on this turn ("PDF: offer.pdf"). */
    val attachmentLabels: List<String> = emptyList(),
    val options: List<ReplyOption> = emptyList(),
    val vibe: VibeRead? = null,
    /** Model that wrote a coach turn, so feedback on its replies is credited correctly. */
    val model: String = "",
) {
    @Serializable
    enum class Role { USER, COACH }
}

/**
 * A persisted coaching thread. One per contact (persona) or one for the unnamed scratch chat.
 */
@Serializable
data class ChatThread(
    val key: String,
    val modeId: String = "",
    val turns: List<ChatTurn> = emptyList(),
    /** "turnId_optionIndex" to +1 (liked) or -1 (disliked). */
    val feedback: Map<String, Int> = emptyMap(),
    /** Extracted text of screenshots/PDFs/links sent earlier, so later turns keep the context. */
    val contextDigest: String = "",
    /** The coach's running summary of the whole chat, sent once older turns drop out. */
    val summary: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
)
