package ai.antigem.fastai.viewmodel

import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.speech.tts.TextToSpeech
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ai.antigem.fastai.data.local.AppLanguage
import ai.antigem.fastai.data.local.AppSettings
import ai.antigem.fastai.data.character.Characters
import ai.antigem.fastai.data.image.ImageService
import ai.antigem.fastai.data.local.SecureStorage
import ai.antigem.fastai.data.local.ThemeMode
import ai.antigem.fastai.data.model.ApiConfig
import ai.antigem.fastai.data.model.UserProfile
import ai.antigem.fastai.data.repository.AuthRepository
import ai.antigem.fastai.data.repository.ChatRepository
import ai.antigem.fastai.data.voice.VoiceManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** One device TTS voice offered in the character voice picker. */
data class VoiceOption(
    val name: String,
    val localeLabel: String,
    /** Gender hinted by the voice name: true = female, false = male. */
    val gender: Boolean?
)

data class SettingsUiState(
    val userProfile: UserProfile = UserProfile(
        displayName = "User",
        email = "user@fastai.com",
        plan = "Free Plan",
        responseStyle = "Balanced"
    ),
    val apiConfigs: List<ApiConfig> = emptyList(),
    val selectedConfigId: String = "",
    val speechLanguage: String = SecureStorage.SPEECH_LANGUAGE_BENGALI,
    val accountProvider: String = "",
    val isTesting: Boolean = false,
    val testResults: Map<String, String> = emptyList<Pair<String, String>>().toMap(),
    val snackBarMessage: String? = null,
    // v1.6 additions
    val characterId: String = Characters.default.id,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val appLanguage: AppLanguage = AppLanguage.ENGLISH,
    val profilePhotoPath: String? = null,
    val ttsVoices: List<VoiceOption> = emptyList(),
    val selectedVoiceName: String? = null,
    val appVersionName: String = "",
    val appVersionCode: Long = 0,
    val activeModelLabel: String = "",
    // v1.8 simple key cards (Voice=Gemini, Chat=Groq, Backup=OpenAI)
    val geminiKeySet: Boolean = false,
    val geminiVerified: Boolean = false,
    val groqKeyCount: Int = 0,
    val groqVerified: Boolean = false,
    val openAiKeySet: Boolean = false,
    val openAiVerified: Boolean = false,
    val geminiKeyError: String? = null,
    val groqKeyError: String? = null,
    val openAiKeyError: String? = null,
    // v1.9 image key cards (Cloudflare + Pollinations, both free)
    val cloudflareKeySet: Boolean = false,
    val cloudflareVerified: Boolean = false,
    val cloudflareKeyError: String? = null,
    val pollinationsKeySet: Boolean = false,
    val pollinationsVerified: Boolean = false,
    val pollinationsKeyError: String? = null,
    // v2.3 Builder key card (OpenRouter free -> Nemotron)
    val openRouterKeySet: Boolean = false,
    val openRouterVerified: Boolean = false,
    val openRouterKeyError: String? = null,
    val verifyingProvider: String? = null
)

class SettingsViewModel @JvmOverloads constructor(
    application: Application,
    private val authRepository: AuthRepository = AuthRepository.getInstance(),
    private val chatRepository: ChatRepository = ChatRepository(application),
    private val secureStorage: SecureStorage = SecureStorage(application)
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    // A short-lived engine instance used only to enumerate the device's TTS
    // voices for the character voice picker.
    private var voiceListTts: TextToSpeech? = null

    init {
        AppSettings.init(getApplication<Application>())
        loadData()
        loadAppInfo()
        observeAppSettings()
        loadTtsVoices()
    }

    /** Dynamic About info: real package version + the active model (B7). */
    private fun loadAppInfo() {
        val (versionName, versionCode) = try {
            val app = getApplication<Application>()
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                app.packageManager.getPackageInfo(
                    app.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                app.packageManager.getPackageInfo(app.packageName, 0)
            }
            (info.versionName ?: "") to info.longVersionCode
        } catch (_: Exception) {
            "" to 0L
        }
        _uiState.value = _uiState.value.copy(
            appVersionName = versionName,
            appVersionCode = versionCode
        )
    }

    private fun observeAppSettings() {
        viewModelScope.launch {
            AppSettings.activeCharacterId.collect { characterId ->
                _uiState.value = _uiState.value.copy(
                    characterId = characterId,
                    selectedVoiceName = AppSettings.voiceNameForCharacter(characterId)
                )
            }
        }
        viewModelScope.launch {
            AppSettings.themeMode.collect { mode ->
                _uiState.value = _uiState.value.copy(themeMode = mode)
            }
        }
        viewModelScope.launch {
            AppSettings.appLanguage.collect { language ->
                _uiState.value = _uiState.value.copy(appLanguage = language)
            }
        }
        viewModelScope.launch {
            AppSettings.profilePhotoPath.collect { path ->
                _uiState.value = _uiState.value.copy(profilePhotoPath = path)
            }
        }
    }

    private fun loadTtsVoices() {
        try {
            voiceListTts = TextToSpeech(getApplication<Application>()) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val options = runCatching { voiceListTts?.voices }.getOrNull()
                        .orEmpty()
                        .map { voice ->
                            VoiceOption(
                                name = voice.name,
                                localeLabel = voice.locale?.displayName?.ifBlank { voice.locale?.language ?: "" }
                                    ?: "",
                                gender = VoiceManager.genderOfVoice(voice)
                            )
                        }
                        .sortedWith(compareBy({ it.gender != Characters.byId(_uiState.value.characterId).femaleVoice }, { it.localeLabel }))
                    _uiState.value = _uiState.value.copy(ttsVoices = options)
                }
            }
        } catch (_: Exception) {
            // No TTS engine on the device — the picker simply stays on Auto.
        }
    }

    override fun onCleared() {
        try {
            voiceListTts?.shutdown()
        } catch (_: Exception) {}
        voiceListTts = null
        super.onCleared()
    }

    // --- v1.6 settings actions ---

    /** Selects one of the four characters as the active assistant. */
    fun setCharacter(characterId: String) {
        AppSettings.setActiveCharacterId(characterId)
        val character = Characters.byId(AppSettings.currentActiveCharacterId)
        _uiState.value = _uiState.value.copy(
            characterId = character.id,
            selectedVoiceName = AppSettings.voiceNameForCharacter(character.id),
            snackBarMessage = "Assistant character: ${character.nameEn}"
        )
    }

    /** null = Auto (best matching device voice + character pitch/rate). */
    fun setCharacterVoice(voiceName: String?) {
        AppSettings.setVoiceNameForCharacter(_uiState.value.characterId, voiceName)
        _uiState.value = _uiState.value.copy(
            selectedVoiceName = voiceName,
            snackBarMessage = if (voiceName == null) "Voice: Auto" else "Voice updated"
        )
    }

    fun setThemeMode(mode: ThemeMode) {
        AppSettings.setThemeMode(mode)
        _uiState.value = _uiState.value.copy(themeMode = mode)
    }

    fun setAppLanguage(language: AppLanguage) {
        AppSettings.setAppLanguage(language)
        _uiState.value = _uiState.value.copy(
            appLanguage = language,
            snackBarMessage = if (language == AppLanguage.BENGALI) {
                "অ্যাপের ভাষা: বাংলা"
            } else {
                "App language: English"
            }
        )
    }

    fun setProfilePhoto(path: String?) {
        AppSettings.setProfilePhotoPath(path)
        _uiState.value = _uiState.value.copy(
            profilePhotoPath = path,
            snackBarMessage = if (path != null) "Profile photo updated" else "Profile photo removed"
        )
    }

    fun loadData() {
        refreshSimpleKeyState()
        val configs = secureStorage.getApiConfigs()
        val selectedId = secureStorage.getSelectedConfigId()
        val speechLanguage = secureStorage.getSpeechLanguage()
        val provider = authRepository.getAuthProviderDescription()
        val userEmail = authRepository.getCurrentUserEmail()
        val userId = authRepository.getCurrentUserId()
        // Active model for the About section: the selected config, exactly
        // as stored — never a hardcoded placeholder.
        val activeConfig = configs.firstOrNull { it.id == selectedId } ?: configs.firstOrNull()
        val activeModelLabel = activeConfig?.let { cfg ->
            if (cfg.modelName.isNotBlank()) "${cfg.providerName} • ${cfg.modelName}" else cfg.providerName
        } ?: ""
        _uiState.value = _uiState.value.copy(activeModelLabel = activeModelLabel)

        if (userId == null || userEmail == null || authRepository.isGuestSession()) {
            // Guest / signed-out: identity is local only. Never call Firestore
            // with a guest or placeholder identity (it created junk profile
            // documents and showed a fake name/email in Settings).
            val guestProfile = UserProfile(
                uid = userId ?: "",
                email = userEmail ?: "guest@fastai.local",
                displayName = authRepository.getCurrentUserDisplayName() ?: "Guest User",
                plan = if (authRepository.isGuestSession()) "Guest Mode" else "Free Plan"
            )
            _uiState.value = _uiState.value.copy(
                userProfile = guestProfile,
                apiConfigs = configs,
                selectedConfigId = selectedId,
                speechLanguage = speechLanguage,
                accountProvider = provider
            )
            return
        }

        viewModelScope.launch {
            val displayName = authRepository.getCurrentUserDisplayName()
                ?: userEmail.substringBefore("@")
            val profile = authRepository.syncUserProfile(userId, userEmail, displayName)
            _uiState.value = _uiState.value.copy(
                userProfile = profile,
                apiConfigs = configs,
                selectedConfigId = selectedId,
                speechLanguage = speechLanguage,
                accountProvider = provider
            )
        }
    }

    fun saveConfig(config: ApiConfig) {
        // Save into the provider's existing slot (no duplicates) and, when a
        // real key was entered, make that config the active one — otherwise
        // chat keeps using whichever config was selected before (usually the
        // empty OpenAI template) and asks for a key the user already saved.
        val stored = secureStorage.saveProviderConfig(config)
        loadData()
        _uiState.value = _uiState.value.copy(
            selectedConfigId = secureStorage.getSelectedConfigId(),
            snackBarMessage = if (stored.apiKey.isNotBlank()) {
                "Saved ${stored.providerName} configuration — now active"
            } else {
                "Saved ${stored.providerName} configuration"
            }
        )
    }

    fun setSpeechLanguage(languageCode: String) {
        secureStorage.setSpeechLanguage(languageCode)
        _uiState.value = _uiState.value.copy(
            speechLanguage = languageCode,
            snackBarMessage = if (languageCode == SecureStorage.SPEECH_LANGUAGE_BENGALI) {
                "Voice language: Bengali (বাংলা)"
            } else {
                "Voice language: English (US)"
            }
        )
    }

    /** Updates the display name in Firebase Auth + Firestore (like sign-up). */
    fun updateDisplayName(newName: String) {
        val name = newName.trim()
        if (name.isBlank()) return
        val updated = _uiState.value.userProfile.copy(displayName = name)
        _uiState.value = _uiState.value.copy(userProfile = updated)
        viewModelScope.launch {
            authRepository.updateAuthDisplayName(name)
            authRepository.updateUserProfile(updated)
            _uiState.value = _uiState.value.copy(snackBarMessage = "Name updated")
        }
    }

    /**
     * Real password change: asks Firebase to email a password-reset link to
     * the signed-in account. Guests have no password, so they get an honest
     * explanation instead of a fake "link sent" message.
     */
    fun changePassword() {
        if (authRepository.isGuestSession()) {
            _uiState.value = _uiState.value.copy(
                snackBarMessage = "You're in Guest Mode — there's no password to change. Sign in with email to use this."
            )
            return
        }
        val email = authRepository.getCurrentUserEmail()
        if (email.isNullOrBlank()) {
            _uiState.value = _uiState.value.copy(
                snackBarMessage = "Password reset is only available for email accounts."
            )
            return
        }
        viewModelScope.launch {
            val result = authRepository.sendPasswordReset(email)
            _uiState.value = _uiState.value.copy(
                snackBarMessage = if (result.isSuccess) {
                    "Password reset email sent to $email"
                } else {
                    "Couldn't send the reset email: ${result.exceptionOrNull()?.message ?: "unknown error"}"
                }
            )
        }
    }

    // --- v1.8 simple key cards ---

    private fun refreshSimpleKeyState() {
        _uiState.value = _uiState.value.copy(
            geminiKeySet = secureStorage.getProviderConfig("Gemini")?.apiKey?.isNotBlank() == true,
            geminiVerified = secureStorage.isKeyVerified("Gemini"),
            groqKeyCount = SecureStorage.parseKeys(
                secureStorage.getProviderConfig("Groq")?.apiKey
            ).size,
            groqVerified = secureStorage.isKeyVerified("Groq"),
            openAiKeySet = secureStorage.getProviderConfig("OpenAI")?.apiKey?.isNotBlank() == true,
            openAiVerified = secureStorage.isKeyVerified("OpenAI"),
            geminiKeyError = secureStorage.getKeyError("Gemini"),
            groqKeyError = secureStorage.getKeyError("Groq"),
            openAiKeyError = secureStorage.getKeyError("OpenAI"),
            cloudflareKeySet = secureStorage.getProviderConfig("Cloudflare")?.let {
                it.apiKey.isNotBlank() && it.customBaseUrl.isNotBlank()
            } == true,
            cloudflareVerified = secureStorage.isKeyVerified("Cloudflare"),
            cloudflareKeyError = secureStorage.getKeyError("Cloudflare"),
            pollinationsKeySet = secureStorage.getProviderConfig("Pollinations")
                ?.apiKey?.isNotBlank() == true,
            pollinationsVerified = secureStorage.isKeyVerified("Pollinations"),
            pollinationsKeyError = secureStorage.getKeyError("Pollinations"),
            openRouterKeySet = secureStorage.getProviderConfig("OpenRouter")
                ?.apiKey?.isNotBlank() == true,
            openRouterVerified = secureStorage.isKeyVerified("OpenRouter"),
            openRouterKeyError = secureStorage.getKeyError("OpenRouter")
        )
    }

    /**
     * Saves one simple card's key(s) into the provider's existing slot
     * (existing keys/model preserved) and immediately verifies with a real
     * test call, like the screenshot's "Verified" state.
     */
    fun saveSimpleKey(providerName: String, keysText: String) {
        val stored = secureStorage.saveSimpleKey(providerName, keysText)
        refreshSimpleKeyState()
        loadData()
        if (stored.apiKey.isBlank()) {
            _uiState.value = _uiState.value.copy(
                snackBarMessage = "Paste your $providerName key first"
            )
            return
        }
        verifySimpleKey(providerName)
    }

    fun verifySimpleKey(providerName: String) {
        val stored = secureStorage.getProviderConfig(providerName) ?: return
        // Groq may hold several keys: verify the first one.
        val firstKey = SecureStorage.parseKeys(stored.apiKey).firstOrNull() ?: return
        _uiState.value = _uiState.value.copy(verifyingProvider = providerName)
        viewModelScope.launch {
            val result = chatRepository.testConfig(stored.copy(apiKey = firstKey))
            val ok = result.isSuccess
            secureStorage.setKeyVerified(providerName, ok)
            secureStorage.setKeyError(
                providerName,
                if (ok) null else result.exceptionOrNull()?.message
            )
            refreshSimpleKeyState()
            _uiState.value = _uiState.value.copy(
                verifyingProvider = null,
                snackBarMessage = if (ok) {
                    "$providerName key ঠিক আছে ✓ Verified"
                } else {
                    result.exceptionOrNull()?.message ?: "$providerName key could not be verified"
                }
            )
        }
    }

    // --- v1.9 image key cards ---

    /** Saves Cloudflare Account ID + token, then verifies (no quota used). */
    fun saveCloudflareKey(accountId: String, token: String) {
        val stored = secureStorage.saveCloudflare(accountId, token)
        refreshSimpleKeyState()
        loadData()
        if (stored.apiKey.isBlank() || stored.customBaseUrl.isBlank()) {
            _uiState.value = _uiState.value.copy(
                snackBarMessage = "Cloudflare Account ID আর API Token — দুটোই বসাও"
            )
            return
        }
        verifyImageKey("Cloudflare")
    }

    /** Saves the Pollinations sk_ key, then verifies via account balance. */
    fun savePollinationsKey(keyText: String) {
        val stored = secureStorage.saveSimpleKey("Pollinations", keyText)
        refreshSimpleKeyState()
        loadData()
        if (stored.apiKey.isBlank()) {
            _uiState.value = _uiState.value.copy(
                snackBarMessage = "Pollinations sk_ key বসাও"
            )
            return
        }
        verifyImageKey("Pollinations")
    }

    private fun verifyImageKey(providerName: String) {
        _uiState.value = _uiState.value.copy(verifyingProvider = providerName)
        viewModelScope.launch {
            val service = ImageService(getApplication<Application>())
            val result = if (providerName == "Cloudflare") {
                service.verifyCloudflare()
            } else {
                service.verifyPollinations()
            }
            val ok = result.isSuccess
            secureStorage.setKeyVerified(providerName, ok)
            secureStorage.setKeyError(
                providerName,
                if (ok) null else result.exceptionOrNull()?.message
            )
            refreshSimpleKeyState()
            _uiState.value = _uiState.value.copy(
                verifyingProvider = null,
                snackBarMessage = if (ok) {
                    result.getOrNull() ?: "$providerName key ঠিক আছে ✓ Verified"
                } else {
                    result.exceptionOrNull()?.message
                        ?: "$providerName key যাচাই হয়নি"
                }
            )
        }
    }


    /**
     * v2.3: saves the Builder OpenRouter key into the existing OpenRouter
     * slot (encrypted + account vault via saveApiConfig), pins the free
     * Nemotron model, and verifies quota-free via GET /auth/key.
     * Does NOT change the selected chat config.
     */
    fun saveOpenRouterKey(keyText: String) {
        val stored = secureStorage.saveSimpleKey("OpenRouter", keyText)
        if (stored.apiKey.isNotBlank()) {
            secureStorage.saveApiConfig(
                stored.copy(
                    modelName = ChatRepository.BUILDER_MODEL,
                    endpoint = "https://openrouter.ai/api/v1/chat/completions"
                )
            )
        }
        refreshSimpleKeyState()
        loadData()
        if (stored.apiKey.isBlank()) {
            _uiState.value = _uiState.value.copy(
                snackBarMessage = "OpenRouter key বসাও"
            )
            return
        }
        _uiState.value = _uiState.value.copy(verifyingProvider = "OpenRouter")
        viewModelScope.launch {
            val result = chatRepository.verifyOpenRouterKey(stored.apiKey)
            val ok = result.isSuccess
            secureStorage.setKeyVerified("OpenRouter", ok)
            secureStorage.setKeyError(
                "OpenRouter",
                if (ok) null else result.exceptionOrNull()?.message
            )
            refreshSimpleKeyState()
            _uiState.value = _uiState.value.copy(
                verifyingProvider = null,
                snackBarMessage = if (ok) {
                    result.getOrNull() ?: "OpenRouter key ঠিক আছে ✓ Verified"
                } else {
                    result.exceptionOrNull()?.message
                        ?: "OpenRouter key যাচাই হয়নি"
                }
            )
        }
    }

    fun deleteConfig(id: String) {
        secureStorage.deleteApiConfig(id)
        loadData()
        _uiState.value = _uiState.value.copy(
            snackBarMessage = "Configuration removed"
        )
    }

    fun toggleConfigEnabled(id: String, isEnabled: Boolean) {
        val current = _uiState.value.apiConfigs.find { it.id == id } ?: return
        val updated = current.copy(isEnabled = isEnabled)
        secureStorage.saveApiConfig(updated)
        loadData()
    }

    fun setSelectedConfig(id: String) {
        secureStorage.setSelectedConfigId(id)
        _uiState.value = _uiState.value.copy(selectedConfigId = id)
    }

    fun testConfig(config: ApiConfig) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isTesting = true)
            val result = chatRepository.testConfig(config)
            val msg = result.getOrElse { it.message ?: "Test failed" }
            val map = _uiState.value.testResults.toMutableMap()
            map[config.id] = msg
            _uiState.value = _uiState.value.copy(
                isTesting = false,
                testResults = map,
                snackBarMessage = msg
            )
        }
    }

    fun updateResponseStyle(style: String) {
        val updated = _uiState.value.userProfile.copy(responseStyle = style)
        _uiState.value = _uiState.value.copy(userProfile = updated)
        viewModelScope.launch { authRepository.updateUserProfile(updated) }
    }

    fun toggleContextMemory(enabled: Boolean) {
        val updated = _uiState.value.userProfile.copy(contextMemoryEnabled = enabled)
        _uiState.value = _uiState.value.copy(userProfile = updated)
        viewModelScope.launch { authRepository.updateUserProfile(updated) }
    }

    fun toggleNotifications(enabled: Boolean) {
        val updated = _uiState.value.userProfile.copy(notificationsEnabled = enabled)
        _uiState.value = _uiState.value.copy(userProfile = updated)
        viewModelScope.launch { authRepository.updateUserProfile(updated) }
    }

    fun toggle2FA(enabled: Boolean) {
        val updated = _uiState.value.userProfile.copy(twoFactorEnabled = enabled)
        _uiState.value = _uiState.value.copy(userProfile = updated)
        viewModelScope.launch { authRepository.updateUserProfile(updated) }
    }

    fun signOut(onComplete: () -> Unit) {
        authRepository.signOut()
        onComplete()
    }

    fun clearSnackBar() {
        _uiState.value = _uiState.value.copy(snackBarMessage = null)
    }
}
