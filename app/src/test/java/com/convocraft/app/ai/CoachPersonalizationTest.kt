package com.convocraft.app.ai

import com.convocraft.app.data.model.ChatTurn
import com.convocraft.app.data.model.ConversationMode
import com.convocraft.app.data.model.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachPersonalizationTest {

    private val client = NvidiaApiClient()

    @Test
    fun parsesFullInteractiveResponse() {
        val raw = """
            {"contextSummary":"She is teasing after a smooth line.",
             "coachMessage":"Roy, she's playing along and throwing your line back at you.",
             "vibe":{"label":"Warming up","score":52},
             "followUpQuestions":["Have you two met in person?"],
             "quickActions":["Make it funnier","Suggest a date"],
             "newFacts":["Moved to Canada this summer"],
             "options":[{"toneLabel":"Playful","replyText":"\"Bae\" then \"Bro\"?? pick a struggle","strategyNote":"Teases the contradiction.","riskFlags":[]}]}
        """.trimIndent()
        val parsed = client.parseReplyResponse(raw)
        assertEquals(1, parsed.options.size)
        assertEquals("Warming up", parsed.vibe?.label)
        assertEquals(52, parsed.vibe?.score)
        assertEquals(listOf("Make it funnier", "Suggest a date"), parsed.quickActions)
        assertEquals(listOf("Moved to Canada this summer"), parsed.newFacts)
        assertTrue(parsed.coachMessage.startsWith("Roy"))
    }

    @Test
    fun toleratesVibeAsStringAndScoreAsText() {
        val raw = """
            {"vibe":"Cooling off","quickActions":"Pull back",
             "options":[{"toneLabel":"Safe","replyText":"all good, talk soon"}]}
        """.trimIndent()
        val parsed = client.parseReplyResponse(raw)
        assertEquals("all good, talk soon", parsed.options.first().replyText)
        assertEquals("Cooling off", parsed.vibe?.label)
        assertEquals(-1, parsed.vibe?.score)
        assertEquals(listOf("Pull back"), parsed.quickActions)

        val raw2 = """{"vibe":{"label":"Hot","score":"88%"},"options":[{"replyText":"hey"}]}"""
        assertEquals(88, client.parseReplyResponse(raw2).vibe?.score)
    }

    @Test
    fun oldStyleResponseStillParses() {
        val raw = """{"contextSummary":"x","options":[{"toneLabel":"A","replyText":"hello"}]}"""
        val parsed = client.parseReplyResponse(raw)
        assertEquals("hello", parsed.options.first().replyText)
        assertEquals(null, parsed.vibe)
        assertTrue(parsed.followUpQuestions.isEmpty())
    }

    @Test
    fun systemPromptCarriesProfileVoiceAndContact() {
        val profile = UserProfile(
            name = "Roy Okola",
            textingStyle = "lowercase, short, teasing",
            voiceSamples = "nooo 😭 but truthfully i deserve a nobel prize",
            learnedSamples = listOf("for discovering you"),
            dislikedSamples = listOf("Greetings, fair lady"),
        )
        val prompt = PromptBuilder.buildSystemPrompt(
            ConversationMode.FLIRTATIOUS,
            PersonalContext(profile = profile, personaName = "Sonia", personaContext = "Moved to Canada"),
        )
        assertTrue(prompt.contains("call them Roy"))
        assertTrue(prompt.contains("lowercase, short, teasing"))
        assertTrue(prompt.contains("nobel prize"))
        assertTrue(prompt.contains("for discovering you"))
        assertTrue(prompt.contains("REJECTED"))
        assertTrue(prompt.contains("Sonia"))
        assertTrue(prompt.contains("coachMessage"))
        assertFalse(prompt.contains("—"))
    }

    @Test
    fun userPromptIncludesChatHistoryOnlyForFollowUps() {
        val tone = ToneControls(tonePreset = "Flirty")
        val first = PromptBuilder.buildUserPrompt(
            mode = ConversationMode.FLIRTATIOUS,
            userInput = "she said broo chill",
            contextNote = "",
            tone = tone,
            attachments = emptyList(),
        )
        assertFalse(first.contains("LATEST MESSAGE FROM THE USER"))

        val followUp = PromptBuilder.buildUserPrompt(
            mode = ConversationMode.FLIRTATIOUS,
            userInput = "she said broo chill",
            contextNote = "",
            tone = tone,
            attachments = emptyList(),
            chatHistory = listOf(
                ChatTurn(id = "1", role = ChatTurn.Role.USER, text = "she said broo chill"),
                ChatTurn(id = "2", role = ChatTurn.Role.COACH, text = "She's teasing you."),
            ),
            latestUserTurn = "They replied: \"Distance is not a barrier\"",
            previousOptions = listOf("pick a struggle"),
        )
        assertTrue(followUp.contains("COACH (you): She's teasing you."))
        assertTrue(followUp.contains("Distance is not a barrier"))
        assertTrue(followUp.contains("pick a struggle"))
        assertNotNull(followUp)
    }
}
