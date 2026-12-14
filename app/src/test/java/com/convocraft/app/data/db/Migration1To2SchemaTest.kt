package com.convocraft.app.data.db

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Compares the hand written 1 to 2 migration with the schema Room generates while the app
 * compiles. Room refuses to open a migrated database whose tables differ from the
 * entities, so a mismatch here would otherwise only show up as a crash on users' phones.
 */
class Migration1To2SchemaTest {

    private val schemaFile = File("schemas/com.convocraft.app.data.db.AppDatabase/2.json")

    private fun normalize(sql: String) = sql.replace(Regex("\\s+"), " ").replace("( ", "(").replace(" )", ")").trim()

    @Test
    fun migrationMatchesRoomSchema() {
        assumeTrue("Room schema not generated yet", schemaFile.exists())
        val entities = Json.parseToJsonElement(schemaFile.readText())
            .jsonObject.getValue("database").jsonObject.getValue("entities").jsonArray
            .map { it.jsonObject }
        val expected = mutableSetOf<String>()
        val newTables = setOf("chat_threads", "chat_messages", "model_runs", "reply_feedback")
        entities.filter { it.string("tableName") in newTables }.forEach { entity ->
            val table = entity.string("tableName")
            expected += normalize(entity.string("createSql").replace("\${TABLE_NAME}", table))
            entity["indices"]?.jsonArray?.forEach { index ->
                expected += normalize(index.jsonObject.string("createSql").replace("\${TABLE_NAME}", table))
            }
        }
        assertEquals(4, entities.count { it.string("tableName") in newTables })
        val actual = Migration1To2.STATEMENTS.filterNot { it.startsWith("ALTER") }.map(::normalize).toSet()
        assertEquals(expected, actual)

        val sessions = entities.first { it.string("tableName") == "conversation_sessions" }
        val threadKey = sessions.getValue("fields").jsonArray.map { it.jsonObject }
            .first { it.string("columnName") == "thread_key" }
        assertEquals("TEXT", threadKey.string("affinity"))
        assertEquals("''", threadKey.string("defaultValue"))
        assertTrue(Migration1To2.STATEMENTS.first().endsWith("`thread_key` TEXT NOT NULL DEFAULT ''"))
    }

    private fun JsonObject.string(key: String) = getValue(key).jsonPrimitive.content
}
