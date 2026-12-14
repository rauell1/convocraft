package com.convocraft.app.data.chat

import com.convocraft.app.data.model.ChatThread
import com.convocraft.app.data.model.ChatTurn
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatArchiveMapperTest {

    @Test
    fun threadSurvivesTheDatabaseRoundTrip() {
        val thread = ChatThread(
            key = "contact_7",
            modeId = "dating",
            turns = listOf(
                ChatTurn(id = "u1", role = ChatTurn.Role.USER, text = "She said hi", createdAt = 1, imageUris = listOf("content://x/1"), attachmentLabels = listOf("PDF: a.pdf")),
                ChatTurn(id = "c1", role = ChatTurn.Role.COACH, text = "Say hi back", createdAt = 2, model = "vendor/model-a"),
            ),
            feedback = mapOf("c1_0" to 1, "c1_1" to -1),
            contextDigest = "digest",
            summary = "They are getting to know each other.",
            updatedAt = 3,
        )
        val (entity, messages) = ChatArchiveMapper.toEntities(thread, title = "Sam", createdAt = 1)
        assertEquals(listOf(0, 1), messages.map { it.seq })
        assertEquals("Sam", entity.title)
        // Messages may come back in any order from a query; seq restores it.
        assertEquals(thread, ChatArchiveMapper.toThread(entity, messages.reversed()))
    }

    @Test
    fun damagedJsonColumnsFallBackToEmpty() {
        val (entity, messages) = ChatArchiveMapper.toEntities(
            ChatThread(key = "k", turns = listOf(ChatTurn(id = "a", role = ChatTurn.Role.USER, text = "x", createdAt = 1))),
            title = "",
            createdAt = 1,
        )
        val broken = messages.map { it.copy(optionsJson = "{not json", imageUrisJson = "") }
        val back = ChatArchiveMapper.toThread(entity.copy(feedbackJson = "oops"), broken)
        assertEquals(emptyMap<String, Int>(), back.feedback)
        assertEquals(emptyList<String>(), back.turns.single().imageUris)
    }
}
