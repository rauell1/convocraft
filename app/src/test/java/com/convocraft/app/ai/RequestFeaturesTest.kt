package com.convocraft.app.ai

import com.convocraft.app.ai.RequestFeatures.Flags
import com.convocraft.app.data.model.AiReplyResponse
import com.convocraft.app.data.model.ReplyOption
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestFeaturesTest {

    @After
    fun reset() = RequestFeatures.resetForTests()

    @Test
    fun dropsOnlyJsonModeFirstThenTheThinkingSwitch() {
        val both = Flags(jsonFormat = true, thinkingSwitch = true)
        val second = RequestFeatures.nextAttempt(400, both)
        assertEquals(Flags(jsonFormat = false, thinkingSwitch = true), second)
        val third = RequestFeatures.nextAttempt(422, second!!)
        assertEquals(Flags(jsonFormat = false, thinkingSwitch = false), third)
        assertNull(RequestFeatures.nextAttempt(400, third!!))
    }

    @Test
    fun otherErrorsAreNotRetriedWithFewerSettings() {
        val both = Flags(jsonFormat = true, thinkingSwitch = true)
        listOf(401, 403, 404, 429, 500, 200).forEach { code ->
            assertNull("code $code", RequestFeatures.nextAttempt(code, both))
        }
    }

    @Test
    fun rememberedRejectionSkipsTheFailedRequestNextTime() {
        val model = "minimaxai/minimax-m3.1-flash"
        val first = RequestFeatures.initial(model, thinkingApplicable = false)
        assertTrue(first.jsonFormat)

        RequestFeatures.remember(model, first, first.copy(jsonFormat = false))

        assertFalse(RequestFeatures.initial(model, thinkingApplicable = false).jsonFormat)
        // Other models are unaffected.
        assertTrue(RequestFeatures.initial("nvidia/nemotron-3.5-lightning-30b-a3b", true).jsonFormat)
    }

    @Test
    fun thinkingSwitchStaysOnWhenOnlyJsonModeWasRejected() {
        val model = "nvidia/nemotron-3.5-lightning-30b-a3b"
        val first = RequestFeatures.initial(model, thinkingApplicable = true)
        RequestFeatures.remember(model, first, first.copy(jsonFormat = false))
        val next = RequestFeatures.initial(model, thinkingApplicable = true)
        assertFalse(next.jsonFormat)
        assertTrue(next.thinkingSwitch)
    }

    @Test
    fun thinkingSwitchOnlyForModelsThatUseIt() {
        assertFalse(RequestFeatures.initial("minimaxai/minimax-m3.1-flash", thinkingApplicable = false).thinkingSwitch)
    }

    @Test
    fun scrambledAnswersAreDetected() {
        val client = NvidiaApiClient()
        assertTrue(RequestFeatures.isScrambled(client.parseReplyResponse("{\"options\": [{\"toneLabel\": ")))

        val good = client.parseReplyResponse(
            """{"coachMessage":"Send the second one.","options":[{"toneLabel":"Light","replyText":"haha fair","strategyNote":"Keeps it easy","riskFlags":[]}]}""",
        )
        assertFalse(RequestFeatures.isScrambled(good))

        val warned = AiReplyResponse(
            options = listOf(ReplyOption(toneLabel = "Bold", replyText = "dinner friday?", strategyNote = "", riskFlags = listOf("Could feel fast"))),
        )
        assertFalse(RequestFeatures.isScrambled(warned))
    }
}
