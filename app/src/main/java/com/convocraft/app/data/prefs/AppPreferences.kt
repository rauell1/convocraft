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
import com.convocraft.app.ai.ModelRouter
import com.convocraft.app.data.model.ConversationMode
import com.convocraft.app.data.model.UserProfile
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
        val FAST_MODE = booleanPreferencesKey("fast_mode")
        val DEFAULT_MODE = stringPreferencesKey("default_mode")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val HAS_SEEN_ONBOARDING = booleanPreferencesKey("has_seen_onboarding")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val RECENT_LINKS = stringPreferencesKey("recent_links")
        val USER_PROFILE_JSON = stringPreferencesKey("user_profile_json")
    }

    companion object {
        private const val SECURE_PREFS_NAME = "convocraft_secure_prefs"
        private const val KEY_NVIDIA_API_KEY = "nvidia_api_key"
        private const val MODEL_KEY_PREFIX = "model_api_key::"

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

    // ---- API keys (secure, global fallback + per-model overrides) ----

    private fun modelKeyPrefName(modelId: String): String {
        return MODEL_KEY_PREFIX + modelId.trim().lowercase()
    }

    suspend fun setNvidiaApiKey(value: String) = withContext(Dispatchers.IO) {
        securePrefs.edit().putString(KEY_NVIDIA_API_KEY, value.trim()).apply()
    }

    suspend fun getNvidiaApiKey(): String = withContext(Dispatchers.IO) {
        securePrefs.getString(KEY_NVIDIA_API_KEY, "").orEmpty().trim()
    }

    suspend fun setModelApiKey(modelId: String, value: String) {
        val normalized = modelId.trim()
        if (normalized.isBlank()) return
        val trimmed = value.trim()
        withContext(Dispatchers.IO) {
            val editor = securePrefs.edit()
            if (trimmed.isBlank()) {
                editor.remove(modelKeyPrefName(normalized))
            } else {
                editor.putString(modelKeyPrefName(normalized), trimmed)
            }
            editor.apply()
        }
        refreshHasAnyApiKeyMarker()
    }

    suspend fun getModelApiKey(modelId: String): String = withContext(Dispatchers.IO) {
        val normalized = modelId.trim()
        if (normalized.isBlank()) return@withContext ""
        securePrefs.getString(modelKeyPrefName(normalized), "").orEmpty().trim()
    }

    /**
     * Resolves the API key for a given model: uses the model-specific key if assigned,
     * otherwise falls back to the default global NVIDIA API key.
     */
    suspend fun getEffectiveApiKey(modelId: String): String = withContext(Dispatchers.IO) {
        val normalized = modelId.trim()
        if (normalized.isNotBlank()) {
            val perModel = securePrefs.getString(modelKeyPrefName(normalized), "").orEmpty().trim()
            if (perModel.isNotBlank()) return@withContext perModel
        }
        securePrefs.getString(KEY_NVIDIA_API_KEY, "").orEmpty().trim()
    }

    suspend fun getAllModelApiKeys(): Map<String, String> = withContext(Dispatchers.IO) {
        securePrefs.all.entries
            .filter { (k, v) -> k.startsWith(MODEL_KEY_PREFIX) && v is String && v.isNotBlank() }
            .associate { (k, v) -> k.removePrefix(MODEL_KEY_PREFIX) to (v as String).trim() }
    }

    private suspend fun hasAnyStoredApiKey(): Boolean = withContext(Dispatchers.IO) {
        val global = securePrefs.getString(KEY_NVIDIA_API_KEY, "").orEmpty().trim()
        if (global.isNotBlank()) return@withContext true
        securePrefs.all.entries.any { (k, v) ->
            k.startsWith(MODEL_KEY_PREFIX) && v is String && v.isNotBlank()
        }
    }

    private suspend fun refreshHasAnyApiKeyMarker() {
        val hasAny = hasAnyStoredApiKey()
        appContext.dataStore.edit { it[hasApiKeyKey] = hasAny }
    }

    fun observeNvidiaApiKey(): Flow<String> {
        return observeHasApiKey().map { has ->
            if (has) getNvidiaApiKey() else ""
        }
    }

    private val hasApiKeyKey = booleanPreferencesKey("has_api_key")

    fun observeHasApiKey(): Flow<Boolean> = appContext.dataStore.data.map { prefs ->
        prefs[hasApiKeyKey] ?: hasAnyStoredApiKeySync()
    }

    private fun hasAnyStoredApiKeySync(): Boolean {
        val global = securePrefs.getString(KEY_NVIDIA_API_KEY, "").orEmpty().trim()
        if (global.isNotBlank()) return true
        return securePrefs.all.entries.any { (k, v) ->
            k.startsWith(MODEL_KEY_PREFIX) && v is String && v.isNotBlank()
        }
    }

    suspend fun setNvidiaApiKeyAndMark(value: String) {
        setNvidiaApiKey(value)
        refreshHasAnyApiKeyMarker()
    }

    suspend fun clearNvidiaApiKey() {
        withContext(Dispatchers.IO) {
            securePrefs.edit().remove(KEY_NVIDIA_API_KEY).apply()
        }
        refreshHasAnyApiKeyMarker()
    }

    // ---- Non-sensitive settings ----

    val settingsFlow: Flow<AppSettings> = appContext.dataStore.data.map { prefs ->
        AppSettings(
            textModel = ModelRouter.replaceRetired(prefs[Keys.TEXT_MODEL], BuildConfig.DEFAULT_TEXT_MODEL),
            visionModel = ModelRouter.replaceRetired(prefs[Keys.VISION_MODEL], BuildConfig.DEFAULT_VISION_MODEL),
            fallbackTextModel = ModelRouter.replaceRetired(
                prefs[Keys.FALLBACK_TEXT_MODEL],
                BuildConfig.FALLBACK_TEXT_MODEL,
            ),
            redactPii = prefs[Keys.REDACT_PII] ?: true,
            fastMode = prefs[Keys.FAST_MODE] ?: true,
            defaultMode = ConversationMode.fromId(prefs[Keys.DEFAULT_MODE]),
            lastUpdateCheckMs = prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L,
            hasSeenOnboarding = prefs[Keys.HAS_SEEN_ONBOARDING] ?: false,
            hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
            hasApiKey = prefs[hasApiKeyKey] ?: hasAnyStoredApiKeySync(),
            recentLinks = prefs[Keys.RECENT_LINKS]
                ?.lineSequence()
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() }
                ?.toList()
                .orEmpty(),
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

    suspend fun setFastMode(enabled: Boolean) {
        appContext.dataStore.edit { it[Keys.FAST_MODE] = enabled }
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

    suspend fun addRecentLink(url: String) {
        val clean = url.trim()
        if (clean.isBlank()) return
        appContext.dataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_LINKS]
                ?.lineSequence()
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() && !it.equals(clean, ignoreCase = true) }
                ?.toList()
                .orEmpty()
            val updated = (listOf(clean) + current).take(5)
            prefs[Keys.RECENT_LINKS] = updated.joinToString("\n")
        }
    }

    // ---- Personalization profile ----

    private val profileJson = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private fun decodeProfile(raw: String?): UserProfile {
        if (raw.isNullOrBlank()) return UserProfile()
        return try {
            profileJson.decodeFromString(UserProfile.serializer(), raw)
        } catch (_: Exception) {
            UserProfile()
        }
    }

    val profileFlow: Flow<UserProfile> = appContext.dataStore.data.map { prefs ->
        decodeProfile(prefs[Keys.USER_PROFILE_JSON])
    }

    suspend fun getProfile(): UserProfile = profileFlow.first()

    suspend fun saveProfile(profile: UserProfile) {
        appContext.dataStore.edit { prefs ->
            prefs[Keys.USER_PROFILE_JSON] = profileJson.encodeToString(UserProfile.serializer(), profile)
        }
    }

    /**
     * Remembers a reply the user actually picked (copied or shared) so future drafts
     * can mirror their real voice. Keeps the most recent few, newest first.
     */
    suspend fun addLearnedSample(text: String) {
        val clean = text.trim().take(UserProfile.MAX_SAMPLE_CHARS)
        if (clean.isBlank()) return
        appContext.dataStore.edit { prefs ->
            val current = decodeProfile(prefs[Keys.USER_PROFILE_JSON])
            if (!current.learnFromPicks) return@edit
            val updated = current.copy(
                learnedSamples = (listOf(clean) + current.learnedSamples.filterNot { it == clean })
                    .take(UserProfile.MAX_LEARNED_SAMPLES),
            )
            prefs[Keys.USER_PROFILE_JSON] = profileJson.encodeToString(UserProfile.serializer(), updated)
        }
    }

    suspend fun addDislikedSample(text: String) {
        val clean = text.trim().take(UserProfile.MAX_SAMPLE_CHARS)
        if (clean.isBlank()) return
        appContext.dataStore.edit { prefs ->
            val current = decodeProfile(prefs[Keys.USER_PROFILE_JSON])
            val updated = current.copy(
                dislikedSamples = (listOf(clean) + current.dislikedSamples.filterNot { it == clean }).take(5),
                learnedSamples = current.learnedSamples.filterNot { it == clean },
            )
            prefs[Keys.USER_PROFILE_JSON] = profileJson.encodeToString(UserProfile.serializer(), updated)
        }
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
    val fastMode: Boolean = true,
    val defaultMode: ConversationMode = ConversationMode.PROFESSIONAL,
    val lastUpdateCheckMs: Long = 0L,
    val hasSeenOnboarding: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val hasApiKey: Boolean = false,
    val recentLinks: List<String> = emptyList(),
)
