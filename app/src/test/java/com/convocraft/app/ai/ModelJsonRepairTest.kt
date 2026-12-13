package com.convocraft.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Real malformed outputs seen from models. The app must never show raw JSON to the user.
 */
class ModelJsonRepairTest {

    // Verbatim model output: a stray "}" after followUpQuestions closes the root object early,
    // quickActions is a single comma separated string, and the text uses em dashes.
    private val strayBraceOutput = """{"contextSummary":"User wants to DM a woman he doesn't know after seeing her engage with a social post about healthy eating.","coachMessage":"No prior interaction means a cold DM, so keep it low-stakes and specific to her post rather than generic compliments. She engaged with content about clean eating vs. dieting, which gives you a real hook. I'd go with option 1 — it references her take, introduces yourself, and invites her to reply without pressure. Since you haven't interacted before, don't lead with looks; lead with curiosity about her perspective.","vibe":{"label":"Unknown, cold approach","score":-1},"followUpQuestions":["Do you know her name, or just her handle?","Is this Instagram, TikTok, or another app?","What exactly did she comment or engage with on that post?"]},"quickActions":"Reference her post, Introduce yourself, Ask an open question","newFacts":[],"options":[{"toneLabel":"Playful & warm","replyText":"saw your take on that healthy eating post and honestly? you might be right. i'm gilbert, what's your name?","strategyNote":"References her actual engagement, keeps it light, and gives her an easy way to respond without pressure.","riskFlags":[]},{"toneLabel":"Direct & confident","replyText":"not gonna lie, i saw your post and had to say hi. you seem like someone i'd actually want to meet. what's your week looking like?","strategyNote":"Clear interest plus a low-pressure invitation to keep talking about scheduling.","riskFlags":[]},{"toneLabel":"Bold & honest","replyText":"okay i'll just say it — you caught my eye from that post. i'm shooting my shot, no pressure. coffee this week or am i dreaming?","strategyNote":"Owns the cold DM directly while explicitly removing pressure so she can say no comfortably.","riskFlags":["Cold DM from a stranger can feel sudden; keep it respectful if she doesn't reply."]}]}"""

    @Test
    fun repairsPrematureRootClose() {
        val parsed = ModelJsonRepair.parse(strayBraceOutput)
        assertNotNull(parsed)
        parsed!!
        assertEquals(3, parsed.options.size)
        assertEquals("Playful & warm", parsed.options[0].toneLabel)
        assertTrue(parsed.options[0].replyText.startsWith("saw your take"))
        assertEquals(3, parsed.followUpQuestions.size)
        assertEquals("Unknown, cold approach", parsed.vibe?.label)
        assertTrue(parsed.coachMessage.startsWith("No prior interaction"))
    }

    @Test
    fun splitsQuickActionsGivenAsOneString() {
        val parsed = ModelJsonRepair.parse(strayBraceOutput)!!
        assertEquals(listOf("Reference her post", "Introduce yourself", "Ask an open question"), parsed.quickActions)
    }

    @Test
    fun removesEmAndEnDashes() {
        val parsed = ModelJsonRepair.parse(strayBraceOutput)!!
        val all = parsed.coachMessage + parsed.options.joinToString { it.replyText }
        assertFalse(all.contains("\u2014"))
        assertFalse(all.contains("\u2013"))
        assertTrue(parsed.options[2].replyText.startsWith("okay i'll just say it, you caught my eye"))
        assertEquals("pages 3-5", ModelJsonRepair.humanizeDashes("pages 3\u20135"))
    }

    @Test
    fun repairsMissingClosersAndTrailingCommas() {
        val truncated = """{"coachMessage":"hi","options":[{"toneLabel":"A","replyText":"hello there",}"""
        val parsed = ModelJsonRepair.parse(truncated)
        assertEquals("hello there", parsed?.options?.first()?.replyText)
    }

    @Test
    fun repairsArrayClosedWithBrace() {
        val bad = """{"followUpQuestions":["a?","b?"},"options":[{"replyText":"yo"}]}"""
        val parsed = ModelJsonRepair.parse(bad)
        assertEquals("yo", parsed?.options?.first()?.replyText)
        assertEquals(listOf("a?", "b?"), parsed?.followUpQuestions)
    }

    @Test
    fun salvagesRepliesFromHopelessJson() {
        val hopeless = """Sure! {"coachMessage": "go with the first", "options": [ {"toneLabel": "Chill", "replyText": "hey, how was the gym?"} {"replyText": "you up for coffee?" """
        val parsed = ModelJsonRepair.parse(hopeless)
        assertNotNull(parsed)
        assertEquals(listOf("hey, how was the gym?", "you up for coffee?"), parsed!!.options.map { it.replyText })
        assertEquals("Chill", parsed.options.first().toneLabel)
        assertEquals("go with the first", parsed.coachMessage)
    }

    @Test
    fun returnsNullWhenThereIsNoReply() {
        assertEquals(null, ModelJsonRepair.parse("I'm sorry, I can't help with that."))
    }

    @Test
    fun validJsonStillParses() {
        val ok = """{"contextSummary":"x","options":[{"toneLabel":"A","replyText":"hello"}],"quickActions":["Shorter"]}"""
        val parsed = ModelJsonRepair.parse(ok)!!
        assertEquals("hello", parsed.options.first().replyText)
        assertEquals(listOf("Shorter"), parsed.quickActions)
    }
}
