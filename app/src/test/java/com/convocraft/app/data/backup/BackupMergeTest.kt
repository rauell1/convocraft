package com.convocraft.app.data.backup

import com.convocraft.app.data.db.ChatMessageEntity
import com.convocraft.app.data.db.ChatThreadEntity
import com.convocraft.app.data.db.ConversationSessionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupMergeTest {

    private fun thread(key: String, updated: Long) = ChatThreadEntity(threadKey = key, createdAt = 1, updatedAt = updated)
    private fun message(key: String, seq: Int) = ChatMessageEntity(key, seq, "t$seq", "user", "hi", 1)
    private fun session(id: String, key: String) = ConversationSessionEntity(id = id, mode = "m", userInput = "u", threadKey = key)

    private val payload = ChatBackupPayload(
        threads = listOf(thread("scratch", 10), thread("archived_1_abc", 5), thread("contact_1", 7)),
        messages = listOf(message("scratch", 0), message("archived_1_abc", 0), message("contact_1", 0)),
        sessions = listOf(session("s1", "scratch"), session("s2", "archived_1_abc")),
    )

    @Test
    fun newPhoneKeepsKeysAsTheyAre() {
        val plan = BackupMerge.plan(payload, emptyMap()) { error("no rename expected") }
        assertEquals(payload.threads, plan.threads)
        assertEquals(payload.sessions, plan.sessions)
    }

    @Test
    fun differentLiveChatIsFiledAsArchiveAndSessionsFollow() {
        val plan = BackupMerge.plan(payload, mapOf("scratch" to 99L)) { "archived_new" }
        assertTrue(plan.threads.any { it.threadKey == "archived_new" && it.updatedAt == 10L })
        assertTrue(plan.threads.none { it.threadKey == "scratch" })
        assertEquals("archived_new", plan.messages.first { it.turnId == "t0" && it.threadKey != "archived_1_abc" && it.threadKey != "contact_1" }.threadKey)
        assertEquals("archived_new", plan.sessions.first { it.id == "s1" }.threadKey)
    }

    @Test
    fun sameLiveChatIsSkipped() {
        val plan = BackupMerge.plan(payload, mapOf("scratch" to 10L)) { error("no rename expected") }
        assertTrue(plan.threads.none { it.threadKey == "scratch" })
        assertTrue(plan.messages.none { it.threadKey == "scratch" })
        assertEquals("scratch", plan.sessions.first { it.id == "s1" }.threadKey)
    }

    @Test
    fun archivedChatsAreOverwrittenNotDuplicated() {
        val plan = BackupMerge.plan(payload, mapOf("archived_1_abc" to 1L)) { error("no rename expected") }
        assertEquals(3, plan.threads.size)
        assertTrue(plan.threads.any { it.threadKey == "archived_1_abc" })
    }

    @Test
    fun payloadSurvivesJson() {
        val json = ChatBackupManager.json
        val text = json.encodeToString(ChatBackupPayload.serializer(), payload)
        assertEquals(payload, json.decodeFromString(ChatBackupPayload.serializer(), text))
    }
}
