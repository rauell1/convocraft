package com.convocraft.app.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.convocraft.app.data.db.AppDatabase
import com.convocraft.app.data.db.ChatMessageEntity
import com.convocraft.app.data.db.ChatThreadEntity
import com.convocraft.app.data.db.ConversationSessionEntity
import com.convocraft.app.data.db.DraftReplyEntity
import com.convocraft.app.data.db.ModelRunEntity
import com.convocraft.app.data.db.ReplyFeedbackEntity
import com.convocraft.app.data.db.SavedPersonaEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

/** Everything a backup holds. Bump [VERSION] when the shape changes. */
@Serializable
data class ChatBackupPayload(
    val version: Int = VERSION,
    val exportedAt: Long = System.currentTimeMillis(),
    val threads: List<ChatThreadEntity> = emptyList(),
    val messages: List<ChatMessageEntity> = emptyList(),
    val sessions: List<ConversationSessionEntity> = emptyList(),
    val replies: List<DraftReplyEntity> = emptyList(),
    val personas: List<SavedPersonaEntity> = emptyList(),
    val runs: List<ModelRunEntity> = emptyList(),
    val feedback: List<ReplyFeedbackEntity> = emptyList(),
) {
    companion object {
        const val VERSION = 1
    }
}

data class BackupSummary(val chats: Int, val messages: Int)

/**
 * Exports the whole archive to one password protected file the user keeps (Drive, a PC,
 * another phone), and merges such a file back in. The database key never leaves the
 * phone, so this file is the way chats move to a new device.
 */
class ChatBackupManager(
    private val context: Context,
    private val database: AppDatabase,
) {

    suspend fun export(uri: Uri, password: CharArray): BackupSummary = withContext(Dispatchers.IO) {
        val payload = database.withTransaction {
            ChatBackupPayload(
                threads = database.chatDao().getAllThreads(),
                messages = database.chatDao().getAllMessages(),
                sessions = database.conversationDao().getAllSessions(),
                replies = database.conversationDao().getAllReplies(),
                personas = database.personaDao().getAllPersonas(),
                runs = database.statsDao().getAllRuns(),
                feedback = database.statsDao().getAllFeedback(),
            )
        }
        val bytes = ChatBackupCrypto.encrypt(json.encodeToString(ChatBackupPayload.serializer(), payload).toByteArray(), password)
        val stream = context.contentResolver.openOutputStream(uri, "wt")
            ?: error("Could not open the chosen file for writing.")
        stream.use { it.write(bytes) }
        BackupSummary(chats = payload.threads.size, messages = payload.messages.size)
    }

    suspend fun import(uri: Uri, password: CharArray): BackupSummary = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openInputStream(uri)
            ?: error("Could not open the chosen file.")
        val data = stream.use { it.readBytes() }
        val payload = json.decodeFromString(ChatBackupPayload.serializer(), ChatBackupCrypto.decrypt(data, password).decodeToString())
        if (payload.version > ChatBackupPayload.VERSION) {
            error("This backup comes from a newer version of ConvoCraft. Update the app first.")
        }
        database.withTransaction {
            val existing = database.chatDao().getAllThreads().associate { it.threadKey to it.updatedAt }
            val plan = BackupMerge.plan(payload, existing) { "archived_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}" }
            database.conversationDao().upsertSessions(plan.sessions)
            val sessionIds = plan.sessions.mapTo(HashSet()) { it.id }
            database.conversationDao().upsertReplies(payload.replies.filter { it.sessionId in sessionIds })
            database.personaDao().upsertPersonas(payload.personas)
            val messagesByThread = plan.messages.groupBy { it.threadKey }
            plan.threads.forEach { thread ->
                database.chatDao().saveThread(thread, messagesByThread[thread.threadKey].orEmpty().sortedBy { it.seq })
            }
            database.statsDao().insertRuns(payload.runs)
            database.statsDao().upsertFeedbackList(payload.feedback)
        }
        BackupSummary(chats = payload.threads.size, messages = payload.messages.size)
    }

    companion object {
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}

/** How imported chats fit next to the ones already on this phone. Pure, for testing. */
object BackupMerge {

    data class Plan(
        val threads: List<ChatThreadEntity>,
        val messages: List<ChatMessageEntity>,
        val sessions: List<ConversationSessionEntity>,
    )

    /**
     * Archived chats have unique keys, so importing the same file twice just overwrites
     * them. A live chat (a contact's or the scratch chat) that already exists here keeps
     * the phone's copy; the imported one is filed under a new archived key instead, unless
     * it is the very same chat (same key and last update), which is skipped.
     *
     * @param existing thread key to last update time, for the chats already on the phone.
     */
    fun plan(payload: ChatBackupPayload, existing: Map<String, Long>, newArchiveKey: () -> String): Plan {
        val live = payload.threads.filter { it.threadKey in existing && !it.threadKey.startsWith(ARCHIVED_PREFIX) }
        val unchanged = live.filter { existing[it.threadKey] == it.updatedAt }.mapTo(HashSet()) { it.threadKey }
        val renames = live.filterNot { it.threadKey in unchanged }.associate { it.threadKey to newArchiveKey() }
        return Plan(
            threads = payload.threads
                .filterNot { it.threadKey in unchanged }
                .map { t -> renames[t.threadKey]?.let { t.copy(threadKey = it) } ?: t },
            messages = payload.messages
                .filterNot { it.threadKey in unchanged }
                .map { m -> renames[m.threadKey]?.let { m.copy(threadKey = it) } ?: m },
            sessions = payload.sessions.map { s -> renames[s.threadKey]?.let { s.copy(threadKey = it) } ?: s },
        )
    }

    const val ARCHIVED_PREFIX = "archived_"
}
