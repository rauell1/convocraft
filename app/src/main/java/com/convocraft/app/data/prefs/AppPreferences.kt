package com.convocraft.app.data.prefs

import kotlin.jvm.Volatile
import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.convocraft.app.BuildConfig
import com.convocraft.app.data.model.ConversationMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "convocraft_prefs")

/**
 * Central preferences store.
 *
 * - The NVIDIA API key is stored in EncryptedSharedPreferences (Android Keystore-backed).
 * - Non-sensitive settings are stored in DataStore Preferences.
 */
class AppPreferences private constructor(private val context: Context) {

    private val appContext = context.applicationContext

    private val securePrefs: SharedPreferences by lazy {
        createSecurePrefs(appContext)
    }

    // ---- Keys ----
    private object Keys {
        val TEXT_MODEL = stringPreferencesKey("text_model")
        val VISION_MODEL = stringPreferencesKey("vision_model")
        val FALLBACK_TEXT_MODEL = stringPreferencesKey("fallback_text_model")
        val REDACT_PII = booleanPreferencesKey("redact_pii")
        val DEFAULT_MODE = stringPreferencesKey("default_mode")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val HAS_SEEN_ONBOARDING = booleanPreferencesKey("has_seen_onboarding")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
    }

    companion object {
        private const val SECURE_PREFS_NAME = "convocraft_secure_prefs"
        private const val KEY_NVIDIA_API_KEY = "nvidia_api_key"

        @Volatile
        private var INSTANCE: AppPreferences? = null

        fun getInstance(context: Context): AppPreferences {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AppPreferences(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun createSecurePrefs(context: Context): SharedPreferences {
            return try {
                val masterKey = MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    context,
                    SECURE_PREFS_NAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                )
            } catch (_: Exception) {
                // Fallback for rare Keystore issues (e.g., corrupted key after backup restore).
                // We use a plain prefs file as a last resort; the API key can be re-entered.
                context.getSharedPreferences(SECURE_PREFS_NAME + "_fallback", Context.MODE_PRIVATE)
            }
        }
    }

    // ---- API key (secure) ----

    suspend fun setNvidiaApiKey(value: String) = withContext(Dispatchers.IO) {
        securePrefs.edit().putString(KEY_NVIDIA_API_KEY, value.trim()).apply()
    }

    suspend fun getNvidiaApiKey(): String = withContext(Dispatchers.IO) {
        securePrefs.getString(KEY_NVIDIA_API_KEY, "").orEmpty().trim()
    }

    fun observeNvidiaApiKey(): Flow<String> {
        // EncryptedSharedPreferences doesn't expose a Flow, so we mirror through DataStore
        // by also storing a "has key" flag. For actual reads we go to secure storage.
        // Simpler: expose a flow derived from a small DataStore marker updated on set.
        return observeHasApiKey().map { has ->
            if (has) getNvidiaApiKey() else ""
        }
    }

    private val hasApiKeyKey = booleanPreferencesKey("has_api_key")

    fun observeHasApiKey(): Flow<Boolean> = appContext.dataStore.data.map { prefs ->
        prefs[hasApiKeyKey] ?: securePrefs.contains(KEY_NVIDIA_API_KEY) &&
            !securePrefs.getString(KEY_NVIDIA_API_KEY, "").isNullOrBlank()
    }

    suspend fun setNvidiaApiKeyAndMark(value: String) {
        setNvidiaApiKey(value)
        appContext.dataStore.edit { it[hasApiKeyKey] = value.isNotBlank() }
    }

    suspend fun clearNvidiaApiKey() {
        withContext(Dispatchers.IO) {
            securePrefs.edit().remove(KEY_NVIDIA_API_KEY).apply()
        }
        appContext.dataStore.edit { it[hasApiKeyKey] = false }
    }

    // ---- Non-sensitive settings ----

    val settingsFlow: Flow<AppSettings> = appContext.dataStore.data.map { prefs ->
        AppSettings(
            textModel = prefs[Keys.TEXT_MODEL] ?: BuildConfig.DEFAULT_TEXT_MODEL,
            visionModel = prefs[Keys.VISION_MODEL] ?: BuildConfig.DEFAULT_VISION_MODEL,
            fallbackTextModel = prefs[Keys.FALLBACK_TEXT_MODEL] ?: BuildConfig.FALLBACK_TEXT_MODEL,
            redactPii = prefs[Keys.REDACT_PII] ?: true,
            defaultMode = ConversationMode.fromId(prefs[Keys.DEFAULT_MODE]),
            lastUpdateCheckMs = prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L,
            hasSeenOnboarding = prefs[Keys.HAS_SEEN_ONBOARDING] ?: false,
            hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
            hasApiKey = prefs[hasApiKeyKey] ?: securePrefs.contains(KEY_NVIDIA_API_KEY) &&
                !securePrefs.getString(KEY_NVIDIA_API_KEY, "").isNullOrBlank(),
        )
    }

    suspend fun getSettings(): AppSettings = settingsFlow.first()

    suspend fun setTextModel(value: String) {
        appContext.dataStore.edit { it[Keys.TEXT_MODEL] = value.trim() }
    }

    suspend fun setVisionModel(value: String) {
        appContext.dataStore.edit { it[Keys.VISION_MODEL] = value.trim() }
    }

    suspend fun setFallbackTextModel(value: String) {
        appContext.dataStore.edit { it[Keys.FALLBACK_TEXT_MODEL] = value.trim() }
    }

    suspend fun setRedactPii(enabled: Boolean) {
        appContext.dataStore.edit { it[Keys.REDACT_PII] = enabled }
    }

    suspend fun setDefaultMode(mode: ConversationMode) {
        appContext.dataStore.edit { it[Keys.DEFAULT_MODE] = mode.id }
    }

    suspend fun setLastUpdateCheckMs(value: Long) {
        appContext.dataStore.edit { it[Keys.LAST_UPDATE_CHECK_MS] = value }
    }

    suspend fun setHasSeenOnboarding(value: Boolean) {
        appContext.dataStore.edit { it[Keys.HAS_SEEN_ONBOARDING] = value }
    }

    suspend fun setHapticsEnabled(value: Boolean) {
        appContext.dataStore.edit { it[Keys.HAPTICS_ENABLED] = value }
    }

    suspend fun resetModelDefaults() {
        appContext.dataStore.edit {
            it[Keys.TEXT_MODEL] = BuildConfig.DEFAULT_TEXT_MODEL
            it[Keys.VISION_MODEL] = BuildConfig.DEFAULT_VISION_MODEL
            it[Keys.FALLBACK_TEXT_MODEL] = BuildConfig.FALLBACK_TEXT_MODEL
        }
    }
}

data class AppSettings(
    val textModel: String = BuildConfig.DEFAULT_TEXT_MODEL,
    val visionModel: String = BuildConfig.DEFAULT_VISION_MODEL,
    val fallbackTextModel: String = BuildConfig.FALLBACK_TEXT_MODEL,
    val redactPii: Boolean = true,
    val defaultMode: ConversationMode = ConversationMode.PROFESSIONAL,
    val lastUpdateCheckMs: Long = 0L,
    val hasSeenOnboarding: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val hasApiKey: Boolean = false,
)
