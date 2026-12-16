package ai.antigem.fastai.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import ai.antigem.fastai.data.model.ApiConfig
import com.google.firebase.auth.FirebaseAuth
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Encrypted, PER-ACCOUNT storage for API configurations.
 *
 * Privacy model:
 * - Runtime keys live in this store, encrypted with
 *   EncryptedSharedPreferences (AES256-GCM values, AES256-SIV keys, Android
 *   Keystore master key). Since v2.2.1 an AES-GCM-encrypted copy also syncs
 *   to the user's own Firestore keyVault (owner-only) so keys survive
 *   reinstall; see KeyVaultSync.
 * - Configs are namespaced by account scope (Firebase uid, guest id, or
 *   "local" before sign-in). When a different account signs in on the same
 *   device, it gets its own empty set of provider slots — it can never see
 *   or use the previous account's keys.
 * - If the device Keystore is unusable, configs fall back to process memory
 *   ONLY (never plaintext on disk) and simply don't persist across restarts.
 */
class SecureStorage(context: Context) {

    private val gson = Gson()
    private val prefs: SharedPreferences
    val isHardwareEncrypted: Boolean

    init {
        val created = createEncryptedPrefs(context)
        prefs = created.first
        isHardwareEncrypted = created.second
    }

    private fun createEncryptedPrefs(context: Context): Pair<SharedPreferences, Boolean> {
        fun build(fileName: String): SharedPreferences {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                fileName,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }
        // 1) Primary encrypted file
        try {
            return build(PREFS_FILE) to true
        } catch (_: Exception) {
            // 2) Corrupted Keystore alias / prefs file: delete and retry once
            try {
                context.deleteSharedPreferences(PREFS_FILE)
                context.deleteSharedPreferences(PREFS_FILE_FALLBACK)
            } catch (_: Exception) {}
            try {
                return build(PREFS_FILE) to true
            } catch (_: Exception) {
                // 3) Secondary encrypted file name
                try {
                    return build(PREFS_FILE_FALLBACK) to true
                } catch (_: Exception) {
                    // 4) No working Keystore: memory-only. Keys are NEVER
                    // written to disk in plaintext.
                    return InMemorySharedPreferences() to false
                }
            }
        }
    }

    companion object {
        private const val PREFS_FILE = "fast_ai_secure_prefs_v2"
        private const val PREFS_FILE_FALLBACK = "fast_ai_secure_prefs_v2_fallback"

        // Legacy (pre-per-account) global keys, migrated once then deleted.
        private const val LEGACY_KEY_CONFIGS = "ai_api_configs"
        private const val LEGACY_KEY_SELECTED = "selected_config_id"

        private const val KEY_MEMORY_ENABLED = "setting_memory_enabled"
        private const val KEY_AUTO_ROUTE = "setting_auto_route_enabled"
        private const val KEY_WEB_SEARCH_ENABLED = "setting_web_search_enabled"
        private const val KEY_SPEECH_LANGUAGE = "setting_speech_language"

        /** Speech-recognition languages offered in Settings. */
        const val SPEECH_LANGUAGE_BENGALI = "bn-BD"
        const val SPEECH_LANGUAGE_ENGLISH = "en-US"

        /**
         * Account id override for sessions that have no Firebase user
         * (guest mode). Set by the auth layer on guest sign-in, cleared on
         * sign-out and on any Firebase sign-in.
         */
        @Volatile
        private var accountOverride: String? = null

        fun setAccountOverride(accountId: String?) {
            accountOverride = accountId?.takeIf { it.isNotBlank() }
        }

        /**
         * The account scope that owns the currently visible API configs:
         * explicit override (guest) → signed-in Firebase uid → "local".
         */
        fun currentAccountScope(): String {
            accountOverride?.let { return sanitizeScope(it) }
            try {
                FirebaseAuth.getInstance().currentUser?.uid?.let { return sanitizeScope(it) }
            } catch (_: Exception) {
                // Firebase not initialized/configured — fall through to local.
            }
            return "local"
        }

        private fun sanitizeScope(raw: String): String =
            raw.trim().replace(Regex("[^A-Za-z0-9_\\-]"), "_").ifBlank { "local" }

        /**
         * Splits a stored/entered key field into individual keys. The Groq
         * card accepts several keys separated by commas, semicolons or
         * newlines (rotated on rate limit); a single existing key parses to
         * itself, so pre-v1.8 installs need no migration.
         */
        fun parseKeys(raw: String?): List<String> =
            raw.orEmpty().split(',', ';', '\n', '\r')
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()

        /** Empty-key templates for every supported provider. No key is ever pre-filled. */
        fun providerTemplates(): List<ApiConfig> = listOf(
            ApiConfig(id = "openai_default", providerName = "OpenAI", modelName = "gpt-4o", endpoint = "https://api.openai.com/v1/chat/completions", apiKey = "", isEnabled = true, isDefault = true),
            ApiConfig(id = "anthropic_default", providerName = "Anthropic", modelName = "claude-sonnet-4-5", endpoint = "https://api.anthropic.com/v1/messages", apiKey = "", isEnabled = true),
            ApiConfig(id = "gemini_default", providerName = "Gemini", modelName = "gemini-3.5-flash", endpoint = "https://generativelanguage.googleapis.com/v1beta/models", apiKey = "", isEnabled = true),
            ApiConfig(id = "groq_default", providerName = "Groq", modelName = "openai/gpt-oss-20b", endpoint = "https://api.groq.com/openai/v1/chat/completions", apiKey = "", isEnabled = true),
            ApiConfig(id = "grok_default", providerName = "Grok", modelName = "grok-4", endpoint = "https://api.x.ai/v1/chat/completions", apiKey = "", isEnabled = true),
            ApiConfig(id = "deepseek_default", providerName = "DeepSeek", modelName = "deepseek-chat", endpoint = "https://api.deepseek.com/v1/chat/completions", apiKey = "", isEnabled = true),
            ApiConfig(id = "openrouter_default", providerName = "OpenRouter", modelName = "nvidia/nemotron-3-ultra-550b-a55b:free", endpoint = "https://openrouter.ai/api/v1/chat/completions", apiKey = "", isEnabled = true),
            ApiConfig(id = "mistral_default", providerName = "Mistral", modelName = "mistral-large-latest", endpoint = "https://api.mistral.ai/v1/chat/completions", apiKey = "", isEnabled = true),
            ApiConfig(id = "custom_default", providerName = "Custom", modelName = "", endpoint = "", apiKey = "", isEnabled = true),
            // v1.9 image-only slots. isEnabled=false on purpose: chat model
            // pickers and auto-route only consider enabled configs, so these
            // can never be selected for chat. Cloudflare's Account ID lives
            // in customBaseUrl, its API token in apiKey.
            ApiConfig(id = "cloudflare_default", providerName = "Cloudflare", modelName = "@cf/black-forest-labs/flux-2-klein-4b", endpoint = "https://api.cloudflare.com/client/v4/accounts", apiKey = "", isEnabled = false),
            ApiConfig(id = "pollinations_default", providerName = "Pollinations", modelName = "black-forest-labs/flux.2-klein-4b", endpoint = "https://gen.pollinations.ai/v1", apiKey = "", isEnabled = false),
            // v2.4 Netlify publish token slot (hybrid publishing). Same
            // treatment as image-only slots: isEnabled=false + non-chat
            // provider, so it can never be picked as a chat model. The
            // personal access token lives in apiKey, encrypted + vault-synced.
            ApiConfig(id = "netlify_default", providerName = "Netlify", modelName = "", endpoint = "https://api.netlify.com/api/v1", apiKey = "", isEnabled = false)
        )
    }

    private fun configsKey(scope: String) = "acct.$scope.configs"
    private fun selectedKey(scope: String) = "acct.$scope.selected_config_id"

    /**
     * Makes sure the given account scope has a config list: seeds empty-key
     * templates on first use, migrates the legacy global (pre-per-account)
     * list into the first scope that claims it and deletes the global copy,
     * and appends any provider slots introduced by newer app versions —
     * without ever touching keys the user already saved in this scope.
     */
    private fun ensureScopeReady(scope: String) {
        val key = configsKey(scope)
        if (prefs.contains(key)) {
            // Append provider slots added in newer versions (empty keys only).
            val existing = readConfigs(key)
            val existingProviders = existing.map { it.providerName.trim().lowercase() }.toSet()
            val missing = providerTemplates().filter { it.providerName.trim().lowercase() !in existingProviders }
            if (missing.isNotEmpty()) {
                writeConfigs(key, existing + missing)
            }
            return
        }
        val legacyJson = prefs.getString(LEGACY_KEY_CONFIGS, null)
        if (legacyJson != null) {
            // One-time migration: the pre-existing keys belong to the account
            // that is active right now (in practice the device owner's main
            // account). Move them into this scope and erase the shared copy so
            // no later account on this device can inherit them.
            prefs.edit()
                .putString(key, legacyJson)
                .remove(LEGACY_KEY_CONFIGS)
                .apply()
            val legacySelected = prefs.getString(LEGACY_KEY_SELECTED, null)
            if (legacySelected != null) {
                prefs.edit()
                    .putString(selectedKey(scope), legacySelected)
                    .remove(LEGACY_KEY_SELECTED)
                    .apply()
            }
        } else {
            writeConfigs(key, providerTemplates())
            prefs.edit().putString(selectedKey(scope), "openai_default").apply()
        }
    }

    private fun readConfigs(key: String): List<ApiConfig> {
        val json = prefs.getString(key, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<ApiConfig>>() {}.type
            gson.fromJson<List<ApiConfig>>(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeConfigs(key: String, configs: List<ApiConfig>) {
        prefs.edit().putString(key, gson.toJson(configs)).apply()
    }

    fun getApiConfigs(): List<ApiConfig> {
        val scope = currentAccountScope()
        ensureScopeReady(scope)
        return readConfigs(configsKey(scope))
    }

    fun saveApiConfig(config: ApiConfig) {
        val scope = currentAccountScope()
        ensureScopeReady(scope)
        val key = configsKey(scope)
        val list = readConfigs(key).toMutableList()
        val index = list.indexOfFirst { it.id == config.id }
        if (index >= 0) {
            list[index] = config
        } else {
            list.add(config)
        }
        writeConfigs(key, list)
        setKeyUpdatedAt(config.providerName, System.currentTimeMillis())
        // Admin-panel metadata only (provider + hasKey + masked suffix).
        ai.antigem.fastai.data.repository.KeyStatusSync.onConfigSaved(config)
        // v2.2.1: encrypted copy to the user's own account vault so the key
        // survives logout / reinstall / new phone (owner-only rules).
        ai.antigem.fastai.data.repository.KeyVaultSync.onConfigSaved(config)
    }

    /**
     * Saves a config as THE slot for its provider: if a config for the same
     * provider already exists (e.g. the seeded `gemini_default` template),
     * that slot is updated in place — never duplicated under a fresh id.
     * When the saved config carries a non-empty API key it also becomes the
     * selected/active config, so chat uses it immediately. Returns the
     * config as stored (with the resolved slot id).
     */
    fun saveProviderConfig(config: ApiConfig): ApiConfig {
        val scope = currentAccountScope()
        ensureScopeReady(scope)
        val existing = readConfigs(configsKey(scope)).firstOrNull {
            it.providerName.trim().equals(config.providerName.trim(), ignoreCase = true)
        }
        val resolved = if (existing != null && existing.id != config.id) {
            config.copy(id = existing.id, isDefault = existing.isDefault)
        } else {
            config
        }
        saveApiConfig(resolved)
        if (resolved.apiKey.isNotBlank() && !resolved.isImageOnlyProvider) {
            setSelectedConfigId(resolved.id)
        }
        return resolved
    }

    fun deleteApiConfig(id: String) {
        val scope = currentAccountScope()
        ensureScopeReady(scope)
        val key = configsKey(scope)
        val removedProvider = readConfigs(key).firstOrNull { it.id == id }?.providerName
        val list = readConfigs(key).filterNot { it.id == id }
        writeConfigs(key, list)
        if (removedProvider != null) {
            setKeyUpdatedAt(removedProvider, System.currentTimeMillis())
            ai.antigem.fastai.data.repository.KeyStatusSync.onConfigDeleted(removedProvider)
            ai.antigem.fastai.data.repository.KeyVaultSync.onConfigDeleted(removedProvider)
        }
        if (getSelectedConfigId() == id) {
            val nextId = list.firstOrNull { it.isEnabled }?.id ?: list.firstOrNull()?.id ?: ""
            setSelectedConfigId(nextId)
        }
    }

    fun getSelectedConfig(): ApiConfig? {
        val configs = getApiConfigs()
        val id = getSelectedConfigId()
        return configs.firstOrNull { it.id == id && it.isEnabled }
            ?: configs.firstOrNull { it.isDefault && it.isEnabled }
            ?: configs.firstOrNull { it.isEnabled }
            ?: configs.firstOrNull()
    }

    fun getSelectedConfigId(): String {
        val scope = currentAccountScope()
        ensureScopeReady(scope)
        return prefs.getString(selectedKey(scope), "") ?: ""
    }

    fun setSelectedConfigId(id: String) {
        val scope = currentAccountScope()
        ensureScopeReady(scope)
        prefs.edit().putString(selectedKey(scope), id).apply()
    }

    fun isMemoryEnabled(): Boolean = prefs.getBoolean(KEY_MEMORY_ENABLED, true)

    fun setMemoryEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MEMORY_ENABLED, enabled).apply()
    }

    fun isAutoRouteEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_ROUTE, false)

    fun setAutoRouteEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_ROUTE, enabled).apply()
    }

    fun isWebSearchEnabled(): Boolean = prefs.getBoolean(KEY_WEB_SEARCH_ENABLED, false)

    fun setWebSearchEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WEB_SEARCH_ENABLED, enabled).apply()
    }

    /** Speech-recognition language for voice sessions and dictation. */
    fun getSpeechLanguage(): String =
        prefs.getString(KEY_SPEECH_LANGUAGE, SPEECH_LANGUAGE_BENGALI) ?: SPEECH_LANGUAGE_BENGALI

    fun setSpeechLanguage(languageCode: String) {
        prefs.edit().putString(KEY_SPEECH_LANGUAGE, languageCode).apply()
    }

    // --- v1.8 simplified keys -------------------------------------------------
    // The main flow is three cards: Voice (Gemini), Chat (Groq, several keys),
    // Chat backup (OpenAI). They read/write the SAME per-provider slots as the
    // Advanced list, so existing saved keys carry over untouched (migration is
    // inherent: nothing is moved or rewritten). Groq's slot may hold several
    // comma-separated keys; every other provider holds one.

    /** The stored config slot for a provider name (case-insensitive), if any. */
    fun getProviderConfig(providerName: String): ApiConfig? =
        getApiConfigs().firstOrNull { it.providerName.trim().equals(providerName.trim(), ignoreCase = true) }

    /**
     * Saves the key text for one of the simple cards into that provider's
     * existing slot, preserving its model/endpoint/enabled state. Blank text
     * keeps the stored key (the form never loads a saved key back). Changing
     * the key clears the verified flag until a fresh test passes.
     */
    fun saveSimpleKey(providerName: String, keysText: String): ApiConfig {
        val existing = getProviderConfig(providerName)
            ?: providerTemplates().first { it.providerName.equals(providerName, ignoreCase = true) }
        val newKeys = parseKeys(keysText)
        val effective = if (newKeys.isEmpty()) existing.apiKey else newKeys.joinToString(", ")
        val updated = existing.copy(
            apiKey = effective,
            // Image-only slots must stay disabled for chat (see templates).
            isEnabled = !existing.isImageOnlyProvider
        )
        saveApiConfig(updated)
        if (effective != existing.apiKey) {
            setKeyVerified(providerName, false)
            setKeyError(providerName, null)
        }
        return updated
    }

    /**
     * Saves the Cloudflare image card: Account ID (customBaseUrl) + API
     * token (apiKey) into the Cloudflare slot, encrypted per-account like
     * every other key. Blank fields keep the stored values (the form never
     * loads a saved token back). Changing either clears the verified flag.
     */
    fun saveCloudflare(accountId: String, token: String): ApiConfig {
        val existing = getProviderConfig("Cloudflare")
            ?: providerTemplates().first { it.providerName == "Cloudflare" }
        val newAccount = accountId.trim().ifBlank { existing.customBaseUrl }
        val newToken = token.trim().ifBlank { existing.apiKey }
        val updated = existing.copy(
            apiKey = newToken,
            customBaseUrl = newAccount,
            isEnabled = false
        )
        saveApiConfig(updated)
        if (newAccount != existing.customBaseUrl || newToken != existing.apiKey) {
            setKeyVerified("Cloudflare", false)
            setKeyError("Cloudflare", null)
        }
        return updated
    }

    private fun verifiedKey(scope: String, providerName: String) =
        "acct.$scope.verified.${providerName.trim().lowercase()}"

    fun isKeyVerified(providerName: String): Boolean =
        prefs.getBoolean(verifiedKey(currentAccountScope(), providerName), false)

    fun setKeyVerified(providerName: String, verified: Boolean) {
        prefs.edit().putBoolean(verifiedKey(currentAccountScope(), providerName), verified).apply()
    }

    private fun keyErrorKey(scope: String, providerName: String) =
        "acct.$scope.keyerror.${providerName.trim().lowercase()}"

    /** Last verify failure (Bengali, user-facing) for a simple-card key. */
    fun getKeyError(providerName: String): String? =
        prefs.getString(keyErrorKey(currentAccountScope(), providerName), null)
            ?.takeIf { it.isNotBlank() }

    fun setKeyError(providerName: String, error: String?) {
        val editor = prefs.edit()
        if (error.isNullOrBlank()) {
            editor.remove(keyErrorKey(currentAccountScope(), providerName))
        } else {
            editor.putString(keyErrorKey(currentAccountScope(), providerName), error)
        }
        editor.apply()
    }

    /** Next Groq key to try first; advances after a rate-limit rotation. */
    fun getGroqRotationIndex(): Int =
        prefs.getInt("acct.${currentAccountScope()}.groq_rotation", 0)

    fun setGroqRotationIndex(index: Int) {
        prefs.edit().putInt("acct.${currentAccountScope()}.groq_rotation", index).apply()
    }

    // --- v2.2.1 account key vault -------------------------------------------
    private fun keyUpdatedKey(scope: String, providerName: String) =
        "acct.$scope.keyupdated.${providerName.trim().lowercase()}"

    /** When this provider's key was last saved/deleted on this device. */
    fun getKeyUpdatedAt(providerName: String): Long =
        prefs.getLong(keyUpdatedKey(currentAccountScope(), providerName), 0L)

    fun setKeyUpdatedAt(providerName: String, millis: Long) {
        prefs.edit().putLong(keyUpdatedKey(currentAccountScope(), providerName), millis).apply()
    }

    /**
     * Applies a config restored from the account vault WITHOUT re-uploading
     * it (KeyVaultSync suppresses its own hook); keeps the remote timestamp
     * so newest-wins comparisons stay correct.
     */
    fun applyRestoredConfig(config: ApiConfig, updatedAtMillis: Long) {
        val scope = currentAccountScope()
        ensureScopeReady(scope)
        val key = configsKey(scope)
        val list = readConfigs(key).toMutableList()
        val index = list.indexOfFirst {
            it.providerName.trim().equals(config.providerName.trim(), ignoreCase = true)
        }
        val resolved = if (index >= 0) config.copy(id = list[index].id, isDefault = list[index].isDefault) else config
        if (index >= 0) list[index] = resolved else list.add(resolved)
        writeConfigs(key, list)
        setKeyUpdatedAt(config.providerName, updatedAtMillis)
        ai.antigem.fastai.data.repository.KeyStatusSync.onConfigSaved(resolved)
    }

    private fun saveAllConfigs(configs: List<ApiConfig>) {
        val scope = currentAccountScope()
        writeConfigs(configsKey(scope), configs)
    }
}

/**
 * Last-resort SharedPreferences that lives only in process memory. Used only
 * when the device Keystore cannot create an EncryptedSharedPreferences at
 * all, so API keys are never persisted to disk in plaintext.
 */
private class InMemorySharedPreferences : SharedPreferences {
    private val map = mutableMapOf<String, Any?>()

    override fun getAll(): MutableMap<String, *> = HashMap(map)
    override fun getString(key: String, defValue: String?): String? = map[key] as? String ?: defValue
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
        (map[key] as? Set<String>)?.toMutableSet() ?: defValues
    override fun getInt(key: String, defValue: Int): Int = map[key] as? Int ?: defValue
    override fun getLong(key: String, defValue: Long): Long = map[key] as? Long ?: defValue
    override fun getFloat(key: String, defValue: Float): Float = map[key] as? Float ?: defValue
    override fun getBoolean(key: String, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
    override fun contains(key: String): Boolean = map.containsKey(key)
    override fun edit(): SharedPreferences.Editor = Editor()
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

    inner class Editor : SharedPreferences.Editor {
        private val pending = mutableMapOf<String, Any?>()
        private val removals = mutableSetOf<String>()
        private var clearAll = false

        override fun putString(key: String, value: String?) = apply { pending[key] = value }
        override fun putStringSet(key: String, values: MutableSet<String>?) = apply { pending[key] = values }
        override fun putInt(key: String, value: Int) = apply { pending[key] = value }
        override fun putLong(key: String, value: Long) = apply { pending[key] = value }
        override fun putFloat(key: String, value: Float) = apply { pending[key] = value }
        override fun putBoolean(key: String, value: Boolean) = apply { pending[key] = value }
        override fun remove(key: String) = apply { removals.add(key) }
        override fun clear() = apply { clearAll = true }
        override fun commit(): Boolean { apply(); return true }
        override fun apply() {
            if (clearAll) map.clear()
            removals.forEach { map.remove(it) }
            pending.forEach { (k, v) -> if (v == null) map.remove(k) else map[k] = v }
        }
    }
}
