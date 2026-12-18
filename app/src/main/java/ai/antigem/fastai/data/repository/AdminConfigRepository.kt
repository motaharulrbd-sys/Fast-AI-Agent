package ai.antigem.fastai.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Announcement published from the web admin panel (Firestore `config/announcement`).
 * Defaults to inactive — the app shows nothing until the admin turns it on.
 */
data class AnnouncementState(
    val active: Boolean = false,
    val title: String = "",
    val message: String = ""
)

/**
 * Feature flags published from the web admin panel (Firestore `config/features`).
 * Defaults: every feature ON, so a missing/unreachable config never breaks the app.
 */
/**
 * Auto-update published from the admin panel (Firestore `config/update`).
 * Defaults: no update — the app prompts only when a newer versionCode
 * with a download URL is published.
 */
data class UpdateState(
    val latestVersionCode: Long = 0,
    val latestVersion: String = "",
    val downloadUrl: String = "",
    val message: String = ""
)

/**
 * Telegram-join banner published from the admin panel
 * (Firestore `config/telegramBanner`). Defaults to ON with the owner's
 * channel, so the banner shows on app open even before the panel doc
 * exists / offline; the admin can edit or turn it off from the panel.
 */
data class TelegramBannerState(
    val active: Boolean = true,
    val title: String = "Telegram-এ Join করো",
    val message: String = "Fast AI-এর নতুন update আর খবর পেতে আমাদের Telegram channel-এ join করো।",
    val buttonText: String = "Join Telegram",
    val link: String = "https://t.me/apk_motaharul_pro"
)

data class FeatureFlags(
    val websiteBuilder: Boolean = true,
    val floatingAvatar: Boolean = true
)

/**
 * One admin notification shown in the in-app Notifications screen.
 * Sources: the top-level Firestore `announcements` collection
 * (title / body / createdAt), plus the panel's current `config/announcement`
 * document merged in as the newest item while it is active.
 */
data class AnnouncementItem(
    val id: String,
    val title: String,
    val body: String,
    val timestamp: Long
)

/**
 * Reads the admin-controlled remote config (announcement + feature flags) from
 * Firestore. Purely additive: if Firebase is unavailable, the user is a guest,
 * the documents don't exist yet, or the device is offline, the defaults above
 * apply and the app behaves exactly as before.
 */
class AdminConfigRepository(private val appContext: android.content.Context? = null) {

    private val firestore: FirebaseFirestore? by lazy {
        try {
            FirebaseFirestore.getInstance()
        } catch (_: Exception) {
            null
        }
    }

    private val _announcement = MutableStateFlow(AnnouncementState())
    val announcement: StateFlow<AnnouncementState> = _announcement.asStateFlow()

    private val _features = MutableStateFlow(FeatureFlags())
    val features: StateFlow<FeatureFlags> = _features.asStateFlow()

    private val _update = MutableStateFlow(UpdateState())
    val update: StateFlow<UpdateState> = _update.asStateFlow()

    private val _telegramBanner = MutableStateFlow(TelegramBannerState())
    val telegramBanner: StateFlow<TelegramBannerState> = _telegramBanner.asStateFlow()

    private val _announcements = MutableStateFlow<List<AnnouncementItem>>(emptyList())
    val announcements: StateFlow<List<AnnouncementItem>> = _announcements.asStateFlow()

    // Raw pieces merged into _announcements: collection items + the panel's
    // single current announcement (config/announcement).
    @Volatile
    private var collectionItems: List<AnnouncementItem> = emptyList()

    @Volatile
    private var currentAnnouncementItem: AnnouncementItem? = null

    private fun publishAnnouncements() {
        val merged = mutableListOf<AnnouncementItem>()
        currentAnnouncementItem?.let { merged.add(it) }
        merged.addAll(collectionItems)
        _announcements.value = merged
            .distinctBy { it.id }
            .sortedByDescending { it.timestamp }
    }

    @Volatile
    private var started = false

    fun start() {
        if (started) return
        started = true
        val db = firestore
        if (db == null) {
            // No google-services.json for ai.fastcod yet: the Firebase SDK cannot
            // start, but auto-update must still reach the user. Read the admin
            // panel's config/update over the Firestore REST API with the public
            // web config in assets/fastai-remote.json (same values as the panel).
            // Needs the Firestore rule that lets anyone read config/update
            // (fast-ai-firestore.rules in the repo root); any failure is silent.
            fetchUpdateViaRest()
            return
        }
        try {
            db.collection("config").document("announcement")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null && snapshot.exists()) {
                        val state = AnnouncementState(
                            active = snapshot.getBoolean("active") ?: false,
                            title = snapshot.getString("title") ?: "",
                            message = snapshot.getString("message") ?: ""
                        )
                        _announcement.value = state
                        currentAnnouncementItem = if (state.active &&
                            (state.title.isNotBlank() || state.message.isNotBlank())
                        ) {
                            AnnouncementItem(
                                id = "config_announcement",
                                title = state.title.ifBlank { "Announcement" },
                                body = state.message,
                                timestamp = parseTimestamp(snapshot.get("updatedAt"))
                                    ?: System.currentTimeMillis()
                            )
                        } else {
                            null
                        }
                    } else {
                        _announcement.value = AnnouncementState()
                        currentAnnouncementItem = null
                    }
                    publishAnnouncements()
                }
            // Notification history: top-level `announcements` collection.
            db.collection("announcements")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) {
                        collectionItems = snapshot.documents.mapNotNull { doc ->
                            val title = doc.getString("title").orEmpty()
                            val body = doc.getString("body")
                                ?: doc.getString("message").orEmpty()
                            if (title.isBlank() && body.isBlank()) {
                                null
                            } else {
                                AnnouncementItem(
                                    id = doc.id,
                                    title = title.ifBlank { "Announcement" },
                                    body = body,
                                    timestamp = parseTimestamp(doc.get("createdAt")) ?: 0L
                                )
                            }
                        }
                    }
                    publishAnnouncements()
                }
            db.collection("config").document("features")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null && snapshot.exists()) {
                        _features.value = FeatureFlags(
                            websiteBuilder = snapshot.getBoolean("websiteBuilder") ?: true,
                            floatingAvatar = snapshot.getBoolean("floatingAvatar") ?: true
                        )
                    } else {
                        _features.value = FeatureFlags()
                    }
                }
            db.collection("config").document("update")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null && snapshot.exists()) {
                        _update.value = UpdateState(
                            latestVersionCode = snapshot.getLong("latestVersionCode") ?: 0,
                            latestVersion = snapshot.getString("latestVersion") ?: "",
                            downloadUrl = snapshot.getString("downloadUrl") ?: "",
                            message = snapshot.getString("message") ?: ""
                        )
                    } else {
                        _update.value = UpdateState()
                    }
                }
            db.collection("config").document("telegramBanner")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null && snapshot.exists()) {
                        val d = TelegramBannerState()
                        _telegramBanner.value = TelegramBannerState(
                            active = snapshot.getBoolean("active") ?: d.active,
                            title = snapshot.getString("title")?.ifBlank { d.title } ?: d.title,
                            message = snapshot.getString("message")?.ifBlank { d.message } ?: d.message,
                            buttonText = snapshot.getString("buttonText")?.ifBlank { d.buttonText } ?: d.buttonText,
                            link = snapshot.getString("link")?.ifBlank { d.link } ?: d.link
                        )
                    }
                }
        } catch (_: Exception) {
            // Offline / not signed in / rules not deployed yet — defaults stay.
        }
    }

    private fun fetchUpdateViaRest() {
        val context = appContext ?: return
        Thread {
            try {
                val config = org.json.JSONObject(
                    context.assets.open("fastai-remote.json").bufferedReader().use { it.readText() }
                )
                val projectId = config.optString("firebaseProjectId")
                val apiKey = config.optString("firebaseApiKey")
                if (projectId.isBlank() || apiKey.isBlank()) return@Thread
                fun fetchFields(doc: String): org.json.JSONObject? {
                    val url = java.net.URL(
                        "https://firestore.googleapis.com/v1/projects/" + projectId +
                            "/databases/(default)/documents/config/" + doc + "?key=" + apiKey
                    )
                    val conn = url.openConnection() as java.net.HttpURLConnection
                    conn.connectTimeout = 15000
                    conn.readTimeout = 15000
                    if (conn.responseCode !in 200..299) return null
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    return org.json.JSONObject(body).optJSONObject("fields")
                }
                fetchFields("update")?.let { fields ->
                    fun str(name: String): String =
                        fields.optJSONObject(name)?.optString("stringValue") ?: ""
                    fun num(name: String): Long =
                        fields.optJSONObject(name)?.optString("integerValue")?.toLongOrNull() ?: 0L
                    _update.value = UpdateState(
                        latestVersionCode = num("latestVersionCode"),
                        latestVersion = str("latestVersion"),
                        downloadUrl = str("downloadUrl"),
                        message = str("message")
                    )
                }
                // Telegram banner: same public-read route as config/update
                // (rule in fast-ai-firestore.rules). Until that rule is
                // published this silently keeps the built-in defaults.
                fetchFields("telegramBanner")?.let { fields ->
                    val d = TelegramBannerState()
                    fun str(name: String, fallback: String): String =
                        fields.optJSONObject(name)?.optString("stringValue")
                            ?.ifBlank { fallback } ?: fallback
                    _telegramBanner.value = TelegramBannerState(
                        active = fields.optJSONObject("active")
                            ?.optBoolean("booleanValue", d.active) ?: d.active,
                        title = str("title", d.title),
                        message = str("message", d.message),
                        buttonText = str("buttonText", d.buttonText),
                        link = str("link", d.link)
                    )
                }
            } catch (_: Exception) {
                // Offline / rule not published yet — defaults stay, app unchanged.
            }
        }.start()
    }

    /** Firestore timestamps arrive as Timestamp, Date, Number or ISO string. */
    private fun parseTimestamp(value: Any?): Long? = when (value) {
        is com.google.firebase.Timestamp -> value.toDate().time
        is java.util.Date -> value.time
        is Number -> value.toLong()
        is String -> runCatching { java.time.Instant.parse(value).toEpochMilli() }.getOrNull()
        else -> null
    }
}
