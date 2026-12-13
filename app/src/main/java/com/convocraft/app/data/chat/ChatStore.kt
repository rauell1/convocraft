package com.convocraft.app.data.chat

import android.content.Context
import com.convocraft.app.data.model.ChatThread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Stores one coaching thread per contact as a small JSON file in app-private storage,
 * so reopening a contact continues the conversation with full memory.
 */
class ChatStore(context: Context) {

    private val dir = File(context.applicationContext.filesDir, "chat_threads").apply { mkdirs() }

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private fun fileFor(key: String): File {
        val safe = key.replace(Regex("[^A-Za-z0-9_-]"), "_").take(80).ifBlank { "scratch" }
        return File(dir, "$safe.json")
    }

    suspend fun load(key: String): ChatThread? = withContext(Dispatchers.IO) {
        val file = fileFor(key)
        if (!file.exists()) return@withContext null
        try {
            json.decodeFromString(ChatThread.serializer(), file.readText())
        } catch (_: Exception) {
            null
        }
    }

    suspend fun save(thread: ChatThread) = withContext(Dispatchers.IO) {
        try {
            val trimmed = thread.copy(turns = thread.turns.takeLast(MAX_TURNS))
            val file = fileFor(thread.key)
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.encodeToString(ChatThread.serializer(), trimmed))
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        } catch (_: Exception) {
            // Persistence is best effort; the live session keeps working.
        }
    }

    suspend fun delete(key: String) = withContext(Dispatchers.IO) {
        fileFor(key).delete()
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        dir.listFiles()?.forEach { it.delete() }
    }

    companion object {
        const val SCRATCH_KEY = "scratch"
        private const val MAX_TURNS = 60
    }
}
