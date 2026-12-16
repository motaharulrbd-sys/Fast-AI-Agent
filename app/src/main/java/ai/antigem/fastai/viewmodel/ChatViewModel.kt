package ai.antigem.fastai.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ai.antigem.fastai.data.character.Characters
import ai.antigem.fastai.data.local.AppSettings
import ai.antigem.fastai.data.local.SecureStorage
import ai.antigem.fastai.data.local.db.entity.ConversationEntity
import ai.antigem.fastai.data.local.db.entity.MemoryEntity
import ai.antigem.fastai.data.model.ApiConfig
import ai.antigem.fastai.data.model.ChatMessage
import ai.antigem.fastai.data.model.MessageSender
import ai.antigem.fastai.data.chat.ImageIntent
import ai.antigem.fastai.data.image.ImageProviderChoice
import ai.antigem.fastai.data.image.ImageService
import ai.antigem.fastai.data.image.ImageStudioException
import ai.antigem.fastai.data.phone.PhoneCommandParser
import ai.antigem.fastai.data.phone.PhoneController
import ai.antigem.fastai.data.repository.AuthRepository
import ai.antigem.fastai.data.repository.ChatRepository
import ai.antigem.fastai.data.voice.VoiceManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

data class ChatUiState(
    val conversations: List<ConversationEntity> = emptyList(),
    val currentConversationId: String? = null,
    val currentConversationTitle: String = "Fast AI Chat",
    val messages: List<ChatMessage> = emptyList(),
    val isSending: Boolean = false,
    val currentConfig: ApiConfig? = null,
    val availableConfigs: List<ApiConfig> = emptyList(),
    val isWebSearchEnabled: Boolean = false,
    /** v2.5: up to 10 attached pictures (multi-select). */
    val attachedImagesBase64: List<String> = emptyList(),
    val lastFailedPrompt: String? = null,
    val editingPrompt: String? = null,
    val searchQuery: String = "",
    val errorMessage: String? = null,
    val userDisplayName: String = "",
    val activeTab: String = "New Chat",
    val memories: List<MemoryEntity> = emptyList(),
    val isMemoryEnabled: Boolean = true,
    val streamingText: String? = null,
    /** Any saved key chat can actually route to (Groq/OpenAI/Gemini/selected). */
    val hasUsableKey: Boolean = true,
    /** v2.0 composer image mode: null, "create" or "edit". */
    val imageMode: String? = null,
    val isGeneratingImage: Boolean = false,
    /** v2.2 prototype + menu: Think harder toggle. */
    val thinkHarder: Boolean = false
)

class ChatViewModel @JvmOverloads constructor(
    application: Application,
    private val chatRepository: ChatRepository = ChatRepository(application),
    private val secureStorage: SecureStorage = SecureStorage(application),
    private val authRepository: AuthRepository = AuthRepository.getInstance()
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    /**
     * The account that owns the conversations/memories currently shown.
     * Conversations and memories are stored per user id in Room; using the
     * wrong id makes a signed-in user's history appear empty, so EVERY
     * repository call in this ViewModel passes this id explicitly.
     */
    private var currentUserId: String = authRepository.getCurrentUserId() ?: LOCAL_USER_ID

    private var conversationsJob: Job? = null
    private var messagesJob: Job? = null
    private var memoriesJob: Job? = null
    private var autoCreateInFlight = false

    init {
        loadConfigs()
        observeConversations()
        observeMemories()
        _uiState.value = _uiState.value.copy(
            isWebSearchEnabled = secureStorage.isWebSearchEnabled(),
            isMemoryEnabled = secureStorage.isMemoryEnabled(),
            userDisplayName = authRepository.getCurrentUserDisplayName() ?: ""
        )
    }

    private fun observeConversations() {
        conversationsJob?.cancel()
        conversationsJob = viewModelScope.launch {
            chatRepository.getConversationsFlow(currentUserId).collectLatest { list ->
                _uiState.value = _uiState.value.copy(conversations = list)
                if (list.isNotEmpty() && _uiState.value.currentConversationId == null) {
                    selectConversation(list.first().id)
                } else if (list.isEmpty() && _uiState.value.currentConversationId == null && !autoCreateInFlight) {
                    autoCreateInFlight = true
                    createNewConversation("Welcome to Fast AI")
                }
            }
        }
    }

    private fun observeMemories() {
        memoriesJob?.cancel()
        memoriesJob = viewModelScope.launch {
            chatRepository.getMemoriesFlow(currentUserId).collectLatest { list ->
                _uiState.value = _uiState.value.copy(memories = list)
            }
        }
    }

    fun loadConfigs() {
        val configs = secureStorage.getApiConfigs()
        val selected = secureStorage.getSelectedConfig()
        _uiState.value = _uiState.value.copy(
            availableConfigs = configs,
            currentConfig = selected,
            hasUsableKey = selected?.apiKey?.isNotBlank() == true ||
                listOf("Groq", "OpenAI", "Gemini").any {
                    secureStorage.getProviderConfig(it)?.apiKey?.isNotBlank() == true
                }
        )
    }

    fun selectConversation(id: String) {
        val conv = _uiState.value.conversations.find { it.id == id }
        _uiState.value = _uiState.value.copy(
            currentConversationId = id,
            currentConversationTitle = conv?.title ?: "Chat"
        )
        // Cancel the previous collector: stacked message collectors from
        // earlier selections used to overwrite the current conversation's
        // messages with another conversation's.
        messagesJob?.cancel()
        messagesJob = viewModelScope.launch {
            chatRepository.getMessagesFlow(id).collectLatest { msgs ->
                if (_uiState.value.currentConversationId == id) {
                    _uiState.value = _uiState.value.copy(messages = msgs)
                }
            }
        }
    }

    fun createNewConversation(title: String = "New Chat") {
        viewModelScope.launch {
            val conv = chatRepository.createConversation(
                title = title,
                userId = currentUserId,
                providerName = _uiState.value.currentConfig?.providerName,
                modelName = _uiState.value.currentConfig?.modelName
            )
            autoCreateInFlight = false
            selectConversation(conv.id)
            _uiState.value = _uiState.value.copy(activeTab = "New Chat")
        }
    }

    fun renameConversation(id: String, newTitle: String) {
        viewModelScope.launch {
            chatRepository.renameConversation(id, newTitle)
        }
    }

    fun deleteConversation(id: String) {
        viewModelScope.launch {
            chatRepository.deleteConversation(id)
            if (_uiState.value.currentConversationId == id) {
                _uiState.value = _uiState.value.copy(currentConversationId = null, messages = emptyList())
            }
            val remaining = _uiState.value.conversations.filterNot { it.id == id }
            if (remaining.isNotEmpty()) {
                selectConversation(remaining.first().id)
            } else {
                createNewConversation()
            }
        }
    }

    fun deleteMessage(id: String) {
        viewModelScope.launch {
            chatRepository.deleteMessage(id)
        }
    }

    fun toggleWebSearch() {
        val next = !_uiState.value.isWebSearchEnabled
        secureStorage.setWebSearchEnabled(next)
        _uiState.value = _uiState.value.copy(isWebSearchEnabled = next)
    }

    fun toggleMemory(enabled: Boolean) {
        secureStorage.setMemoryEnabled(enabled)
        _uiState.value = _uiState.value.copy(isMemoryEnabled = enabled)
    }

    fun addPersonalMemory(content: String, category: String = "preference") {
        viewModelScope.launch {
            chatRepository.addMemory(content, category, currentUserId)
        }
    }

    fun deletePersonalMemory(id: String) {
        viewModelScope.launch {
            chatRepository.deleteMemory(id)
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            chatRepository.clearAllMemories(currentUserId)
        }
    }

    /** Adds pictures (multi-select), capped at [MAX_ATTACHED_IMAGES]. */
    fun addAttachedImages(images: List<String>) {
        if (images.isEmpty()) return
        val merged = (_uiState.value.attachedImagesBase64 + images)
            .take(MAX_ATTACHED_IMAGES)
        _uiState.value = _uiState.value.copy(attachedImagesBase64 = merged)
    }

    /** Single-picture attach (camera / image studio): replaces the set. */
    fun setAttachedImage(base64: String?) {
        _uiState.value = _uiState.value.copy(
            attachedImagesBase64 = listOfNotNull(base64)
        )
    }

    fun removeAttachedImage(index: Int) {
        _uiState.value = _uiState.value.copy(
            attachedImagesBase64 = _uiState.value.attachedImagesBase64
                .filterIndexed { i, _ -> i != index }
        )
    }

    fun selectConfig(config: ApiConfig) {
        secureStorage.setSelectedConfigId(config.id)
        _uiState.value = _uiState.value.copy(currentConfig = config)
    }

    fun selectTab(tab: String) {
        _uiState.value = _uiState.value.copy(activeTab = tab)
    }

    fun stopGeneration() {
        chatRepository.stopOngoingGeneration()
        _uiState.value = _uiState.value.copy(isSending = false, streamingText = null)
    }

    fun retryLastMessage() {
        val prompt = _uiState.value.lastFailedPrompt
        if (!prompt.isNullOrBlank()) {
            sendMessage(prompt)
        }
    }

    /**
     * True regenerate: removes the trailing AI reply and re-runs the last
     * user prompt WITHOUT storing the user message a second time (the old
     * implementation simply sent the prompt again, duplicating it in the
     * conversation and in the history sent to the provider).
     */
    fun regenerateResponse() {
        if (_uiState.value.isSending) return
        val messages = _uiState.value.messages
        val lastUserIndex = messages.indexOfLast { it.sender == MessageSender.USER }
        if (lastUserIndex < 0) return
        val lastUserMsg = messages[lastUserIndex]
        val trailingAi = messages.drop(lastUserIndex + 1).filter { it.sender == MessageSender.AI }
        viewModelScope.launch {
            trailingAi.forEach { chatRepository.deleteMessage(it.id) }
            sendMessageInternal(lastUserMsg.content, saveUserMessage = false)
        }
    }

    fun setEditingPrompt(prompt: String?) {
        _uiState.value = _uiState.value.copy(editingPrompt = prompt)
    }

    fun setSearchQuery(query: String) {
        _uiState.value = _uiState.value.copy(searchQuery = query)
    }

    fun sendMessage(text: String) {
        sendMessageInternal(text, saveUserMessage = true)
    }

    private fun sendMessageInternal(text: String, saveUserMessage: Boolean) {
        val trimmed = text.trim()
        val images = _uiState.value.attachedImagesBase64
        val image = images.firstOrNull()
        if ((trimmed.isBlank() && images.isEmpty()) || _uiState.value.isSending) return

        // Re-read from encrypted storage so a key the user just pasted in the
        // API Hub is used immediately, without needing an app restart.
        // AI Agents: selected agent runs on the user's own key for its
        // provider; auto-shift order passed to the repository.
        val agentConfigs = ai.antigem.fastai.data.devtools.AiAgents
            .ordered(getApplication())
            .mapNotNull { agent ->
                secureStorage.getProviderConfig(agent.providerName)
                    ?.takeIf { it.apiKey.isNotBlank() }
            }
        val config = agentConfigs.firstOrNull()
            ?: secureStorage.getSelectedConfig() ?: _uiState.value.currentConfig ?: ApiConfig(
            id = "default",
            providerName = "OpenAI",
            modelName = "gpt-4o",
            endpoint = "https://api.openai.com/v1/chat/completions",
            apiKey = ""
        )

        _uiState.value = _uiState.value.copy(
            isSending = true,
            errorMessage = null,
            lastFailedPrompt = trimmed,
            attachedImagesBase64 = emptyList()
        )

        viewModelScope.launch {
            // Resolve the target conversation INSIDE the coroutine. The old
            // code called createNewConversation() and returned when no
            // conversation was selected yet, silently swallowing the user's
            // first message.
            val conversationId = _uiState.value.currentConversationId ?: run {
                val conv = chatRepository.createConversation(
                    title = trimmed.take(30).ifBlank { "New Chat" },
                    userId = currentUserId,
                    providerName = config.providerName,
                    modelName = config.modelName
                )
                selectConversation(conv.id)
                conv.id
            }

            // Auto-title from the first message
            if (saveUserMessage && _uiState.value.messages.isEmpty() && trimmed.isNotBlank()) {
                renameConversation(conversationId, trimmed.take(28))
            }

            // v2.0 in-chat image: "ছবি বানাও" / attached photo + edit
            // instruction runs the image providers inline, like big apps.
            if (saveUserMessage) {
                val imageRequest = ImageIntent.parse(trimmed, images.isNotEmpty())
                if (imageRequest != null) {
                    _uiState.value = _uiState.value.copy(isGeneratingImage = true)
                    runImageRequest(
                        conversationId, trimmed, imageRequest.kind,
                        imageRequest.prompt, image
                    )
                    _uiState.value = _uiState.value.copy(
                        isSending = false, isGeneratingImage = false,
                        streamingText = null, lastFailedPrompt = null
                    )
                    return@launch
                }
            }

            // Phone control: a clear command ("ফেসবুকে ঢুকো", "ইউটিউবে গান
            // সার্চ দাও", "জিমিকে ডাকো", …) is executed locally and
            // instantly — no AI call, no API key needed. Anything else
            // falls through to the AI.
            if (saveUserMessage && images.isEmpty()) {
                val command = PhoneCommandParser.parse(trimmed)
                if (command != null) {
                    val execution = PhoneController(getApplication()).execute(command)
                    val switchId = execution.switchCharacterId
                    if (switchId != null) {
                        // Call a character: switch the active character in
                        // the SAME conversation (context retained), store
                        // the welcome exchange and speak the welcome in
                        // the new character's voice.
                        AppSettings.init(getApplication())
                        AppSettings.setActiveCharacterId(switchId)
                        val character = Characters.byId(AppSettings.currentActiveCharacterId)
                        val aiText = if (execution.message.isBlank() ||
                            execution.message == character.welcome
                        ) {
                            character.welcome
                        } else {
                            "${execution.message}\n\n${character.welcome}"
                        }
                        chatRepository.addLocalExchange(
                            conversationId, trimmed, aiText,
                            providerName = character.nameEn
                        )
                        // No phone-TTS welcome (old voice): greeting is
                        // spoken only by the Gemini Live voice in Live.
                    } else {
                        chatRepository.addLocalExchange(
                            conversationId, trimmed, execution.message
                        )
                    }
                    _uiState.value = _uiState.value.copy(
                        isSending = false,
                        streamingText = null,
                        lastFailedPrompt = null
                    )
                    return@launch
                }
            }

            val result = chatRepository.sendMessage(
                config = config,
                prompt = trimmed,
                conversationId = conversationId,
                attachedImagesBase64 = images,
                enableWebSearch = _uiState.value.isWebSearchEnabled,
                userId = currentUserId,
                onChunk = { partial ->
                    _uiState.value = _uiState.value.copy(streamingText = partial)
                },
                saveUserMessage = saveUserMessage,
                thinkHarder = _uiState.value.thinkHarder,
                agentConfigs = agentConfigs,
                autoShift = ai.antigem.fastai.data.devtools.AiAgents
                    .autoShift(getApplication())
            )

            result.onSuccess {
                _uiState.value = _uiState.value.copy(
                    isSending = false,
                    streamingText = null,
                    lastFailedPrompt = null
                )
            }.onFailure { ex ->
                _uiState.value = _uiState.value.copy(
                    isSending = false,
                    streamingText = null,
                    errorMessage = ex.message ?: "Failed to receive response"
                )
            }
        }
    }

    fun toggleThinkHarder() {
        _uiState.value = _uiState.value.copy(thinkHarder = !_uiState.value.thinkHarder)
    }

    fun setImageMode(mode: String?) {
        _uiState.value = _uiState.value.copy(imageMode = mode)
    }

    /** v2.0: explicit Create/Edit from the composer + menu. */
    fun sendImageRequest(prompt: String) {
        val mode = _uiState.value.imageMode ?: return
        val trimmed = prompt.trim()
        if (trimmed.isBlank() || _uiState.value.isSending) return
        val attached = _uiState.value.attachedImagesBase64.firstOrNull()
        _uiState.value = _uiState.value.copy(
            isSending = true, isGeneratingImage = true,
            errorMessage = null, imageMode = null, attachedImagesBase64 = emptyList()
        )
        viewModelScope.launch {
            val conversationId = ensureConversation(trimmed)
            runImageRequest(
                conversationId, trimmed,
                if (mode == "edit") ImageIntent.Kind.EDIT else ImageIntent.Kind.CREATE,
                trimmed, attached
            )
            _uiState.value = _uiState.value.copy(
                isSending = false, isGeneratingImage = false, streamingText = null
            )
        }
    }

    private suspend fun ensureConversation(firstText: String): String {
        _uiState.value.currentConversationId?.let { return it }
        val conv = chatRepository.createConversation(
            title = firstText.take(28).ifBlank { "New Chat" },
            userId = currentUserId,
            providerName = "Fast AI", modelName = ""
        )
        selectConversation(conv.id)
        return conv.id
    }

    /**
     * In-chat image create/edit on the user's own free keys (v1.9
     * providers): Cloudflare first (daily free), then Pollinations,
     * then paid OpenAI. Result is saved to app storage and shown inline
     * in the chat with Save/Share. Errors are Bengali, never silent.
     */
    private suspend fun runImageRequest(
        conversationId: String,
        userText: String,
        kind: ImageIntent.Kind,
        prompt: String,
        attachedBase64: String?
    ) {
        val service = ImageService(getApplication())
        val choice = listOf(
            ImageProviderChoice.CLOUDFLARE,
            ImageProviderChoice.POLLINATIONS,
            ImageProviderChoice.OPENAI
        ).firstOrNull { service.hasKey(it) }
        if (choice == null) {
            chatRepository.addImageExchange(
                conversationId, userText,
                "⚠️ ছবি বানাতে ফ্রি image key লাগবে। Settings → API Keys → " +
                    "\"Image — Cloudflare (free)\" কার্ডে ফ্রি Account ID + Token বসাও " +
                    "(কার্ডেই সাইন আপের লিংক আছে), তারপর আবার বলো।",
                "Image", null
            )
            return
        }
        val result = if (kind == ImageIntent.Kind.EDIT) {
            val bitmap = attachedBase64?.let {
                runCatching {
                    val bytes = android.util.Base64.decode(it, android.util.Base64.DEFAULT)
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }.getOrNull()
            }
            if (bitmap == null) {
                chatRepository.addImageExchange(
                    conversationId, userText,
                    "ছবি এডিট করতে আগে + বাটন দিয়ে একটা ছবি attach করো, তারপর কী বদলাতে চাও লিখো।",
                    "Image", null
                )
                return
            }
            service.edit(choice, prompt, bitmap, 1024, 1024)
        } else {
            service.generate(choice, prompt, 1024, 1024)
        }
        result.onSuccess { img ->
            val ext = when (img.mimeType) {
                "image/jpeg" -> "jpg"; "image/webp" -> "webp"; else -> "png"
            }
            val dir = java.io.File(getApplication<android.app.Application>().filesDir, "chat_images")
                .apply { mkdirs() }
            val file = java.io.File(dir, "img_${System.currentTimeMillis()}.$ext")
            runCatching { file.writeBytes(img.bytes) }
            val verb = if (kind == ImageIntent.Kind.EDIT) "এডিট করা ছবি" else "ছবি তৈরি"
            chatRepository.addImageExchange(
                conversationId, userText,
                "🎨 $verb — ${img.providerLabel} (${img.modelLabel})",
                img.providerLabel,
                if (file.exists()) file.absolutePath else null
            )
        }.onFailure { ex ->
            val msg = (ex as? ImageStudioException)?.message
                ?: "ছবি বানানো যায়নি। আবার চেষ্টা করো।"
            chatRepository.addImageExchange(
                conversationId, userText, "❌ $msg", choice.label, null
            )
        }
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }

    fun clearSession() {
        conversationsJob?.cancel()
        messagesJob?.cancel()
        memoriesJob?.cancel()
        currentUserId = LOCAL_USER_ID
        _uiState.value = ChatUiState(
            availableConfigs = secureStorage.getApiConfigs(),
            currentConfig = secureStorage.getSelectedConfig(),
            isWebSearchEnabled = secureStorage.isWebSearchEnabled(),
            isMemoryEnabled = secureStorage.isMemoryEnabled(),
            userDisplayName = ""
        )
    }

    /**
     * Switches chat history, memories and (via SecureStorage scoping) API
     * keys to the given account. Called by FastAiApp after every successful
     * sign-in. Previously a second, competing conversations collector was
     * launched for the real uid while the init collector for "local_user"
     * kept running and overwrote it.
     */
    fun setUserId(userId: String) {
        if (userId.isBlank()) return
        currentUserId = userId
        _uiState.value = _uiState.value.copy(
            currentConversationId = null,
            messages = emptyList(),
            userDisplayName = authRepository.getCurrentUserDisplayName()
                ?: _uiState.value.userDisplayName
        )
        autoCreateInFlight = false
        loadConfigs()
        observeConversations()
        observeMemories()
    }

    companion object {
        private const val LOCAL_USER_ID = "local_user"
        const val MAX_ATTACHED_IMAGES = 10
    }
}
