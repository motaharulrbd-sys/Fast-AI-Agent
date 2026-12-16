package ai.antigem.data.remote

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * FastCode remote control (admin panel) — added 2026-12-14.
 *
 * Reads Firestore document `config/app` over plain REST, so the app needs NO
 * Firebase SDK and NO google-services.json: it compiles and runs exactly as
 * before until the owner fills `assets/fastcode-remote.json` with his own
 * Firebase project id + Web API key (see SETUP-BN.md). Empty config = OFF.
 *
 * Firestore rules must allow public read of config/app only; writes stay
 * admin-only (rules in SETUP-BN.md). The Web API key is not a secret.
 */
data class FastCodeRemoteConfig(
    val minVersionCode: Int = 0,
    val latestVersion: String = "",
    val downloadUrl: String = "",
    val message: String = "",
    val forceUpdate: Boolean = false,
    val maintenanceMode: Boolean = false,
    val announcement: String = "",
    val featureFlags: Map<String, Boolean> = emptyMap(),
    /** true when this copy came from a fresh network fetch, false from cache */
    val fresh: Boolean = false
) {
    fun flag(name: String, default: Boolean = true): Boolean = featureFlags[name] ?: default
}

object FastCodeRemote {
    private const val PREFS = "fastcode_remote"
    private const val KEY_CACHE = "config_cache_json"

    @Volatile
    var current: FastCodeRemoteConfig? = null
        private set

    private fun localSettings(context: Context): Pair<String, String>? = try {
        val text = context.assets.open("fastcode-remote.json").bufferedReader().use { it.readText() }
        val json = JSONObject(text)
        val projectId = json.optString("firebaseProjectId").trim()
        val apiKey = json.optString("firebaseApiKey").trim()
        if (projectId.isEmpty() || apiKey.isEmpty()) null else projectId to apiKey
    } catch (_: Exception) {
        null
    }

    /** Cached config (for the force-update block when offline); null if none/disabled. */
    fun cached(context: Context): FastCodeRemoteConfig? {
        if (localSettings(context) == null) return null
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_CACHE, null)
            ?: return null
        return try {
            parse(JSONObject(raw), fresh = false)
        } catch (_: Exception) {
            null
        }
    }

    /** Fetch config/app from Firestore. Returns null when disabled or unreachable. */
    suspend fun fetch(context: Context): FastCodeRemoteConfig? = withContext(Dispatchers.IO) {
        val (projectId, apiKey) = localSettings(context) ?: return@withContext null
        try {
            val url = URL(
                "https://firestore.googleapis.com/v1/projects/$projectId" +
                    "/databases/(default)/documents/config/app?key=$apiKey"
            )
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                requestMethod = "GET"
            }
            try {
                if (conn.responseCode != 200) return@withContext null
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val fields = JSONObject(body).optJSONObject("fields") ?: return@withContext null
                val config = parse(fields, fresh = true)
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putString(KEY_CACHE, fields.toString()).apply()
                current = config
                config
            } finally {
                conn.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }

    // Firestore REST wraps values: {"stringValue": "..."}, {"integerValue": "3"},
    // {"booleanValue": true}, {"mapValue": {"fields": {...}}}
    private fun parse(fields: JSONObject, fresh: Boolean): FastCodeRemoteConfig {
        fun str(name: String): String =
            fields.optJSONObject(name)?.optString("stringValue", "") ?: ""
        fun int(name: String): Int =
            fields.optJSONObject(name)?.optString("integerValue", "0")?.toIntOrNull() ?: 0
        fun bool(name: String): Boolean =
            fields.optJSONObject(name)?.optBoolean("booleanValue", false) ?: false
        val flags = mutableMapOf<String, Boolean>()
        val flagFields = fields.optJSONObject("featureFlags")
            ?.optJSONObject("mapValue")?.optJSONObject("fields")
        if (flagFields != null) {
            val keys = flagFields.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                flags[key] = flagFields.optJSONObject(key)?.optBoolean("booleanValue", true) ?: true
            }
        }
        return FastCodeRemoteConfig(
            minVersionCode = int("minVersionCode"),
            latestVersion = str("latestVersion"),
            downloadUrl = str("downloadUrl"),
            message = str("message"),
            forceUpdate = bool("forceUpdate"),
            maintenanceMode = bool("maintenanceMode"),
            announcement = str("announcement"),
            featureFlags = flags,
            fresh = fresh
        )
    }
}
