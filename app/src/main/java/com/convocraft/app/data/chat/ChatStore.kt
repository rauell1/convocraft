package com.convocraft.app.data.chat

import android.content.Context
import android.util.Log
import com.convocraft.app.data.db.ChatDao
import com.convocraft.app.data.db.ChatMessageEntity
import com.convocraft.app.data.db.ChatThreadEntity
import com.convocraft.app.data.db.ConversationDao
import com.convocraft.app.data.model.ChatThread
import com.convocraft.app.data.model.ChatTurn
import com.convocraft.app.data.model.ReplyOption
import com.convocraft.app.data.model.VibeRead
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * The chat archive. Every coaching chat is kept in full in the encrypted database: no
 * message limit, and starting a new chat archives the old one instead of deleting it.
 *
 * Chats saved by older versions as JSON files are moved in on first use and the files
 * deleted, so all chat history ends up in one place.
 */
class ChatStore(
    context: Context,
    private val chatDao: ChatDao,
    private val conversationDao: ConversationDao,
) {

    private val legacyDir = File(context.applicationContext.filesDir, "chat_threads")

    suspend fun load(key: String): ChatThread? = withContext(Dispatchers.IO) {
        val thread = chatDao.getThread(key)
        if (thread != null) {
            return@withContext ChatArchiveMapper.toThread(thread, chatDao.getMessages(key))
        }
        importLegacyFile(key)
    }

    suspend fun save(thread: ChatThread, title: String = "") = withContext(Dispatchers.IO) {
        try {
            val existing = chatDao.getThread(thread.key)
            val (entity, messages) = ChatArchiveMapper.toEntities(
                thread = thread,
                title = title.ifBlank { existing?.title.orEmpty() },
                createdAt = existing?.createdAt ?: thread.turns.firstOrNull()?.createdAt ?: System.currentTimeMillis(),
            )
            chatDao.saveThread(entity, messages)
        } catch (e: Exception) {
            // Persistence is best effort; the live session keeps working.
            Log.w(TAG, "Could not save chat ${thread.key}", e)
        }
    }

    /**
     * Keeps the chat at [key] in the archive under a new key, so [key] can start fresh.
     * History entries that pointed at it follow it. Returns the archive key, or null when
     * there was nothing to archive.
     */
    suspend fun archive(key: String, title: String): String? = withContext(Dispatchers.IO) {
        if (chatDao.getThread(key) == null) return@withContext null
        val archivedKey = "archived_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"
        chatDao.renameThread(oldKey = key, newKey = archivedKey, title = title)
        conversationDao.moveSessionsToThread(oldKey = key, newKey = archivedKey)
        archivedKey
    }

    suspend fun delete(key: String) = withContext(Dispatchers.IO) {
        chatDao.deleteThread(key)
        legacyFileFor(key).delete()
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        chatDao.clearAll()
        legacyDir.listFiles()?.forEach { it.delete() }
    }

    /** Moves every chat left over from the old file storage into the archive. */
    suspend fun importLegacyFiles() = withContext(Dispatchers.IO) {
        val files = legacyDir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return@withContext
        files.forEach { file -> importFile(file) }
        if (legacyDir.listFiles().isNullOrEmpty()) legacyDir.delete()
    }

    private suspend fun importLegacyFile(key: String): ChatThread? {
        val file = legacyFileFor(key)
        if (!file.exists()) return null
        return importFile(file)
    }

    private suspend fun importFile(file: File): ChatThread? {
        val thread = try {
            ChatArchiveMapper.json.decodeFromString(ChatThread.serializer(), file.readText())
        } catch (e: Exception) {
            Log.w(TAG, "Skipping unreadable chat file ${file.name}", e)
            file.delete()
            return null
        }
        return try {
            if (chatDao.getThread(thread.key) == null) {
                val (entity, messages) = ChatArchiveMapper.toEntities(
                    thread = thread,
                    title = "",
                    createdAt = thread.turns.firstOrNull()?.createdAt ?: thread.updatedAt,
                )
                chatDao.saveThread(entity, messages)
            }
            file.delete()
            thread
        } catch (e: Exception) {
            Log.w(TAG, "Could not import chat file ${file.name}", e)
            thread
        }
    }

    private fun legacyFileFor(key: String): File {
        val safe = key.replace(Regex("[^A-Za-z0-9_-]"), "_").take(80).ifBlank { "scratch" }
        return File(legacyDir, "$safe.json")
    }

    companion object {
        const val SCRATCH_KEY = "scratch"
        private const val TAG = "ChatStore"
    }
}

/** Converts between the in-memory chat models and the archive rows. Pure, so it is unit tested. */
object ChatArchiveMapper {

    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private val stringList = ListSerializer(String.serializer())
    private val optionList = ListSerializer(ReplyOption.serializer())
    private val feedbackMap = MapSerializer(String.serializer(), Int.serializer())

    fun toEntities(
        thread: ChatThread,
        title: String,
        createdAt: Long,
    ): Pair<ChatThreadEntity, List<ChatMessageEntity>> {
        val entity = ChatThreadEntity(
            threadKey = thread.key,
            modeId = thread.modeId,
            title = title,
            feedbackJson = json.encodeToString(feedbackMap, thread.feedback),
            contextDigest = thread.contextDigest,
            runningSummary = thread.summary,
            createdAt = createdAt,
            updatedAt = thread.updatedAt,
        )
        val messages = thread.turns.mapIndexed { index, turn ->
            ChatMessageEntity(
                threadKey = thread.key,
                seq = index,
                turnId = turn.id,
                role = turn.role.name,
                text = turn.text,
                createdAt = turn.createdAt,
                imageUrisJson = json.encodeToString(stringList, turn.imageUris),
                attachmentLabelsJson = json.encodeToString(stringList, turn.attachmentLabels),
                optionsJson = json.encodeToString(optionList, turn.options),
                vibeJson = turn.vibe?.let { json.encodeToString(VibeRead.serializer(), it) }.orEmpty(),
                model = turn.model,
            )
        }
        return entity to messages
    }

    fun toThread(entity: ChatThreadEntity, messages: List<ChatMessageEntity>): ChatThread = ChatThread(
        key = entity.threadKey,
        modeId = entity.modeId,
        turns = messages.sortedBy { it.seq }.map { toTurn(it) },
        feedback = decode(entity.feedbackJson, feedbackMap) ?: emptyMap(),
        contextDigest = entity.contextDigest,
        summary = entity.runningSummary,
        updatedAt = entity.updatedAt,
    )

    private fun toTurn(m: ChatMessageEntity): ChatTurn = ChatTurn(
        id = m.turnId,
        role = runCatching { ChatTurn.Role.valueOf(m.role) }.getOrDefault(ChatTurn.Role.USER),
        text = m.text,
        createdAt = m.createdAt,
        imageUris = decode(m.imageUrisJson, stringList).orEmpty(),
        attachmentLabels = decode(m.attachmentLabelsJson, stringList).orEmpty(),
        options = decode(m.optionsJson, optionList).orEmpty(),
        vibe = m.vibeJson.takeIf { it.isNotBlank() }?.let { decode(it, VibeRead.serializer()) },
        model = m.model,
    )

    private fun <T> decode(text: String, serializer: kotlinx.serialization.KSerializer<T>): T? =
        try {
            json.decodeFromString(serializer, text)
        } catch (_: Exception) {
            null
        }
}
