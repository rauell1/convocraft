package com.convocraft.app.data.db

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import net.zetetic.database.sqlcipher.SQLiteDatabase
import java.io.File
import java.security.SecureRandom

/**
 * Keeps the database encrypted with SQLCipher.
 *
 * The key is 32 random bytes made on first launch and kept in EncryptedSharedPreferences,
 * which is locked by the Android Keystore, so it never leaves the phone. It is passed to
 * SQLCipher in raw key form (x'...'), which skips the passphrase stretching step and keeps
 * opening the database fast.
 */
internal object DatabaseSecurity {

    private const val TAG = "DatabaseSecurity"
    private const val KEY_PREFS = "convocraft_db_key"
    private const val KEY_NAME = "sqlcipher_raw_key_v1"
    private val SQLITE_PLAIN_HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

    @Volatile
    private var libraryLoaded = false

    fun loadLibrary() {
        if (libraryLoaded) return
        synchronized(this) {
            if (!libraryLoaded) {
                System.loadLibrary("sqlcipher")
                libraryLoaded = true
            }
        }
    }

    /** The raw key in SQLCipher's x'HEX' form, created on first use. */
    @Synchronized
    fun rawKey(context: Context): String {
        val prefs = keyPrefs(context)
        val stored = prefs.getString(KEY_NAME, null)
        if (stored != null && isValidRawKey(stored)) return stored
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val created = toRawKey(bytes)
        prefs.edit().putString(KEY_NAME, created).commit()
        return created
    }

    fun toRawKey(bytes: ByteArray): String =
        "x'" + bytes.joinToString("") { "%02X".format(it.toInt() and 0xFF) } + "'"

    fun isValidRawKey(value: String): Boolean =
        value.length == 67 && value.startsWith("x'") && value.endsWith("'") &&
            value.substring(2, 66).all { it in '0'..'9' || it in 'A'..'F' || it in 'a'..'f' }

    /** True when [file] is an ordinary, unencrypted SQLite database. */
    fun isPlaintext(file: File): Boolean {
        if (!file.exists() || file.length() < SQLITE_PLAIN_HEADER.size) return false
        val header = ByteArray(SQLITE_PLAIN_HEADER.size)
        file.inputStream().use { input ->
            if (input.read(header) != header.size) return false
        }
        return header.contentEquals(SQLITE_PLAIN_HEADER)
    }

    /**
     * Prepares the database file before Room opens it. Returns true when Room should open it
     * with the key, false when the one-time encryption failed and this launch should keep
     * using the old unencrypted file (it is retried on the next launch).
     */
    fun prepare(context: Context, dbName: String, rawKey: String): Boolean {
        val db = context.getDatabasePath(dbName)
        if (!db.exists()) return true
        if (isPlaintext(db)) {
            return try {
                encryptInPlace(db, rawKey)
                true
            } catch (e: Exception) {
                Log.w(TAG, "Could not encrypt the database yet; will retry next launch", e)
                File(db.parentFile, db.name + ".encrypting").delete()
                false
            }
        }
        if (!canOpen(db, rawKey)) {
            // Encrypted with a key this install no longer has (for example the key store was
            // reset). The data cannot be read by anyone, so start a fresh database.
            Log.w(TAG, "Database key mismatch; starting a fresh encrypted database")
            deleteDatabaseFiles(db)
        }
        return true
    }

    private fun encryptInPlace(db: File, rawKey: String) {
        val target = File(db.parentFile, db.name + ".encrypting")
        target.delete()
        val plain = SQLiteDatabase.openDatabase(db.path, "", null, SQLiteDatabase.OPEN_READWRITE, null, null)
        try {
            val version = plain.rawQuery("PRAGMA user_version", emptyArray<String>()).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
            plain.rawExecSQL("ATTACH DATABASE '${target.path}' AS encrypted KEY \"$rawKey\"")
            plain.rawExecSQL("SELECT sqlcipher_export('encrypted')")
            plain.rawExecSQL("PRAGMA encrypted.user_version = $version")
            plain.rawExecSQL("DETACH DATABASE encrypted")
        } finally {
            plain.close()
        }
        deleteDatabaseFiles(db)
        if (!target.renameTo(db)) {
            target.copyTo(db, overwrite = true)
            target.delete()
        }
    }

    private fun canOpen(db: File, rawKey: String): Boolean = try {
        SQLiteDatabase.openDatabase(db.path, rawKey, null, SQLiteDatabase.OPEN_READONLY, null, null).use { opened ->
            opened.rawQuery("SELECT count(*) FROM sqlite_master", emptyArray<String>()).use { it.moveToFirst() }
        }
    } catch (_: Exception) {
        false
    }

    private fun deleteDatabaseFiles(db: File) {
        listOf("", "-wal", "-shm", "-journal").forEach { suffix ->
            File(db.parentFile, db.name + suffix).delete()
        }
    }

    private fun keyPrefs(context: Context): SharedPreferences = try {
        encryptedPrefs(context)
    } catch (e: Exception) {
        // The keystore entry is unusable. Recreate it; a new key means old encrypted data is
        // unreadable, which prepare() detects and resets instead of crashing on every launch.
        Log.w(TAG, "Key store unavailable; recreating the database key", e)
        context.deleteSharedPreferences(KEY_PREFS)
        try {
            encryptedPrefs(context)
        } catch (e2: Exception) {
            Log.w(TAG, "Key store still unavailable; keeping the key in app-private storage", e2)
            context.getSharedPreferences(KEY_PREFS + "_fallback", Context.MODE_PRIVATE)
        }
    }

    private fun encryptedPrefs(context: Context): SharedPreferences = EncryptedSharedPreferences.create(
        context,
        KEY_PREFS,
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )
}
