package ai.antigem.fastai.data.local

import android.content.Context
import android.content.SharedPreferences
import ai.antigem.fastai.data.character.CharacterDef
import ai.antigem.fastai.data.character.Characters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Appearance choice from Settings → Appearance. */
enum class ThemeMode { DARK, LIGHT, SYSTEM }

/** App UI language (separate from the voice/speech language). */
enum class AppLanguage { ENGLISH, BENGALI }

/**
 * Process-wide, persisted app preferences that are NOT secrets: the active
 * AI character (one of the four in [Characters]), per-character TTS voice,
 * theme mode, app UI language, profile photo and the notifications
 * last-seen marker.
 *
 * Backed by a plain SharedPreferences file so it can be read synchronously
 * from anywhere — Compose UI, view models, and the voice/overlay services —
 * and mirrored into StateFlows for Compose. API keys stay in
 * [SecureStorage]; nothing sensitive lives here.
 */
object AppSettings {

    private const val PREFS_FILE = "fastai_app_prefs"
    private const val KEY_ACTIVE_CHARACTER_ID = "active_character_id"

    // Pre-character-system keys (v1.6 female/male selection). Read once for
    // migration, then left harmless in the file.
    private const val KEY_LEGACY_CHARACTER = "assistant_character"
    private const val KEY_LEGACY_VOICE_FEMALE = "tts_voice_female"
    private const val KEY_LEGACY_VOICE_MALE = "tts_voice_male"

    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_APP_LANGUAGE = "app_language"
    private const val KEY_PROFILE_PHOTO = "profile_photo_path"
    private const val KEY_NOTIF_LAST_SEEN = "notifications_last_seen"
    private const val KEY_DESIGN_V21 = "design_v21_light_applied"

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _activeCharacterId = MutableStateFlow(Characters.default.id)
    val activeCharacterId: StateFlow<String> = _activeCharacterId.asStateFlow()

    /**
     * Bumped on every character select/switch (even re-selecting the same
     * character) so the Live Voice panel can replay the entrance animation
     * via `entranceKey = activeId + switchCounter`.
     */
    private val _characterSwitchCounter = MutableStateFlow(0)
    val characterSwitchCounter: StateFlow<Int> = _characterSwitchCounter.asStateFlow()

    private val _themeMode = MutableStateFlow(ThemeMode.DARK)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _appLanguage = MutableStateFlow(AppLanguage.ENGLISH)
    val appLanguage: StateFlow<AppLanguage> = _appLanguage.asStateFlow()

    private val _profilePhotoPath = MutableStateFlow<String?>(null)
    val profilePhotoPath: StateFlow<String?> = _profilePhotoPath.asStateFlow()

    private val _notificationsLastSeen = MutableStateFlow(0L)
    val notificationsLastSeen: StateFlow<Long> = _notificationsLastSeen.asStateFlow()

    /** Idempotent: safe to call from MainActivity, services and view models. */
    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val p = context.applicationContext
                .getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
            prefs = p
            _activeCharacterId.value = resolveInitialCharacterId(p)
            // v2.1: the user's supplied design is the light ChatGPT/Claude
            // layout — apply Light once on first run of this version so
            // the new design is actually seen; afterwards the user's own
            // Appearance choice always wins.
            if (!p.getBoolean(KEY_DESIGN_V21, false)) {
                p.edit()
                    .putBoolean(KEY_DESIGN_V21, true)
                    .putString(KEY_THEME_MODE, ThemeMode.LIGHT.name)
                    .apply()
            }
            _themeMode.value = runCatching {
                ThemeMode.valueOf(p.getString(KEY_THEME_MODE, ThemeMode.LIGHT.name)!!)
            }.getOrDefault(ThemeMode.LIGHT)
            _appLanguage.value = runCatching {
                AppLanguage.valueOf(p.getString(KEY_APP_LANGUAGE, AppLanguage.ENGLISH.name)!!)
            }.getOrDefault(AppLanguage.ENGLISH)
            _profilePhotoPath.value = p.getString(KEY_PROFILE_PHOTO, null)?.takeIf { it.isNotBlank() }
            _notificationsLastSeen.value = p.getLong(KEY_NOTIF_LAST_SEEN, 0L)
        }
    }

    /**
     * The persisted active character, migrating the old v1.6 female/male
     * choice exactly once: if the new key is absent, female → Zimi and
     * male → Black Boy, and the result is written back under the new key.
     */
    private fun resolveInitialCharacterId(p: SharedPreferences): String {
        val stored = p.getString(KEY_ACTIVE_CHARACTER_ID, null)
        if (!stored.isNullOrBlank()) return normalizeCharacterId(stored)
        val migrated = when (p.getString(KEY_LEGACY_CHARACTER, null)) {
            "MALE" -> Characters.blackBoy.id
            else -> Characters.zimi.id
        }
        p.edit().putString(KEY_ACTIVE_CHARACTER_ID, migrated).apply()
        return migrated
    }

    /**
     * Character ids are hyphenated ("black-boy"); some callers (the phone
     * command parser) spell them with underscores ("black_boy"). Normalise
     * so a switch request can never silently fall back to the default.
     */
    fun normalizeCharacterId(id: String): String =
        Characters.byId(id.trim().lowercase().replace('_', '-')).id

    private fun edit(block: (SharedPreferences.Editor) -> Unit) {
        val p = prefs ?: return
        val editor = p.edit()
        block(editor)
        editor.apply()
    }

    // --- Active character + per-character voice ---

    /** Synchronous getter for services / non-Compose callers. */
    val currentActiveCharacterId: String get() = _activeCharacterId.value

    /** The active character definition (never null; falls back to Zimi). */
    fun activeCharacter(): CharacterDef = Characters.byId(_activeCharacterId.value)

    fun setActiveCharacterId(id: String) {
        val normalized = normalizeCharacterId(id)
        _activeCharacterId.value = normalized
        _characterSwitchCounter.value += 1
        edit { it.putString(KEY_ACTIVE_CHARACTER_ID, normalized) }
    }

    private fun voiceKeyFor(characterId: String) = "tts_voice_char_$characterId"

    /**
     * The TTS voice name the user picked for [characterId], or null for
     * auto. Falls back to the legacy v1.6 female/male picks for Zimi /
     * Black Boy so an existing user's voice choice survives the upgrade.
     */
    fun voiceNameForCharacter(characterId: String): String? {
        val p = prefs ?: return null
        val id = normalizeCharacterId(characterId)
        p.getString(voiceKeyFor(id), null)?.takeIf { it.isNotBlank() }?.let { return it }
        val legacyKey = when (id) {
            Characters.zimi.id -> KEY_LEGACY_VOICE_FEMALE
            Characters.blackBoy.id -> KEY_LEGACY_VOICE_MALE
            else -> null
        }
        return legacyKey?.let { p.getString(it, null)?.takeIf { name -> name.isNotBlank() } }
    }

    fun setVoiceNameForCharacter(characterId: String, voiceName: String?) {
        val id = normalizeCharacterId(characterId)
        edit { editor ->
            if (voiceName.isNullOrBlank()) editor.remove(voiceKeyFor(id))
            else editor.putString(voiceKeyFor(id), voiceName)
        }
    }

    // --- Theme ---

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        edit { it.putString(KEY_THEME_MODE, mode.name) }
    }

    // --- App language ---

    fun setAppLanguage(language: AppLanguage) {
        _appLanguage.value = language
        edit { it.putString(KEY_APP_LANGUAGE, language.name) }
    }

    // --- Profile photo ---

    fun setProfilePhotoPath(path: String?) {
        _profilePhotoPath.value = path?.takeIf { it.isNotBlank() }
        edit { editor ->
            if (path.isNullOrBlank()) editor.remove(KEY_PROFILE_PHOTO)
            else editor.putString(KEY_PROFILE_PHOTO, path)
        }
    }

    // --- Notifications ---

    fun setNotificationsLastSeen(timestamp: Long) {
        _notificationsLastSeen.value = timestamp
        edit { it.putLong(KEY_NOTIF_LAST_SEEN, timestamp) }
    }
}
