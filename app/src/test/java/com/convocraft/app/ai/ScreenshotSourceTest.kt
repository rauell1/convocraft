package com.convocraft.app.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenshotSourceTest {

    private fun guess(name: String, text: String) = PromptBuilder.inferScreenshotSource(name, text)

    @Test
    fun fileNameWins() {
        assertEquals("WhatsApp", guess("Screenshot_WhatsApp_2026.jpg", ""))
        assertEquals("Instagram DM", guess("Screenshot_20261214_Instagram.png", "today 9:41 pm"))
    }

    @Test
    fun everydayChatTextIsNotMistakenForWhatsApp() {
        // Used to be labelled WhatsApp because it contains "pm" and "today".
        assertEquals("", guess("Screenshot_1.png", "Today 8:15 PM\nhey are we still on for dinner?"))
        assertEquals("", guess("IMG_2041.jpg", "I am so tired, seen you later"))
    }

    @Test
    fun interfacePhrasesAreRecognised() {
        assertEquals("WhatsApp", guess("s.png", "Messages and calls are end-to-end encrypted. Tap to learn more."))
        assertEquals("Slack", guess("s.png", "Message #general"))
        assertEquals("Email", guess("s.png", "Subject: Offer letter"))
        assertEquals("Webpage / Article", guess("s.png", "read more at https://example.com"))
    }
}
