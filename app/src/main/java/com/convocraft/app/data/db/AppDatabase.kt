package com.convocraft.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import kotlin.jvm.Volatile

@Database(
    entities = [
        ConversationSessionEntity::class,
        DraftReplyEntity::class,
        SavedPersonaEntity::class,
        ChatThreadEntity::class,
        ChatMessageEntity::class,
        ModelRunEntity::class,
        ReplyFeedbackEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun conversationDao(): ConversationDao
    abstract fun personaDao(): PersonaDao
    abstract fun chatDao(): ChatDao
    abstract fun statsDao(): StatsDao

    companion object {
        const val NAME = "convocraft.db"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: build(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun build(appContext: Context): AppDatabase {
            DatabaseSecurity.loadLibrary()
            val rawKey = DatabaseSecurity.rawKey(appContext)
            val encrypted = DatabaseSecurity.prepare(appContext, NAME, rawKey)

            val builder = Room.databaseBuilder(appContext, AppDatabase::class.java, NAME)
                .addMigrations(MIGRATION_1_2)
                .fallbackToDestructiveMigration()
            if (encrypted) {
                builder.openHelperFactory(SupportOpenHelperFactory(rawKey.toByteArray(Charsets.US_ASCII)))
            }
            return builder.build()
        }

        /** v2 adds the chat archive and model stats, and links History sessions to chats. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                Migration1To2.STATEMENTS.forEach(db::execSQL)
            }
        }
    }
}
