package com.convocraft.app.ai

import com.convocraft.app.data.model.ChatTurn
import com.convocraft.app.data.model.ConversationMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FallbackAndContextTest {

    private val text = ModelRouter.RouteDecision("nvidia/nemotron-3.5-lightning-30b-a3b", isMultimodal = false, reason = "")
    private val vision = ModelRouter.RouteDecision("nvidia/nemotron-3.5-super-vl-120b-a12b", isMultimodal = true, reason = "")

    @Test
    fun visionFallbackTakesOverScreenshotRequests() {
        assertTrue(ModelRouter.canFallback(vision, "minimaxai/minimax-m3.1-flash"))
        assertTrue(ModelRouter.canFallback(text, "minimaxai/minimax-m3.1-flash"))
    }

    @Test
    fun textOnlyFallbackDoesNotGetScreenshots() {
        assertFalse(ModelRouter.canFallback(vision, "nvidia/nemotron-3.5-lightning-30b-a3b"))
        assertFalse(ModelRouter.canFallback(vision, "some/custom-model"))
        assertTrue(ModelRouter.canFallback(text, "some/custom-model"))
    }

    @Test
    fun noFallbackToTheSameOrABlankModel() {
        assertFalse(ModelRouter.canFallback(vision, " NVIDIA/nemotron-3.5-super-vl-120b-a12b "))
        assertFalse(ModelRouter.canFallback(text, ""))
    }

    private fun followUp(history: List<ChatTurn>) = PromptBuilder.buildUserPrompt(
        mode = ConversationMode.FLIRTATIOUS,
        userInput = "She's a coworker I met at the Nairobi conference, we've been texting a week.",
        contextNote = "",
        tone = ToneControls(tonePreset = "Spontaneous & adaptive"),
        attachments = emptyList(),
        chatHistory = history,
        latestUserTurn = "She just said: lol you're trouble",
    )

    @Test
    fun longChatsKeepTheOriginalSituation() {
        val history = listOf(ChatTurn("0", ChatTurn.Role.USER, "She's a coworker I met at the Nairobi conference, we've been texting a week.")) +
            (1..8).map { i ->
                ChatTurn("$i", if (i % 2 == 0) ChatTurn.Role.USER else ChatTurn.Role.COACH, "turn $i")
            }
        val prompt = followUp(history)
        assertTrue(prompt.contains("ORIGINAL SITUATION"))
        assertTrue(prompt.contains("Nairobi conference"))
    }

    @Test
    fun shortChatsDoNotRepeatTheOpeningMessage() {
        val opening = "She's a coworker I met at the Nairobi conference, we've been texting a week."
        val history = listOf(
            ChatTurn("0", ChatTurn.Role.USER, opening),
            ChatTurn("1", ChatTurn.Role.COACH, "She sounds into you."),
        )
        val prompt = followUp(history)
        assertFalse(prompt.contains("ORIGINAL SITUATION"))
        assertEquals(1, Regex("Nairobi conference").findAll(prompt).count())
    }
}
