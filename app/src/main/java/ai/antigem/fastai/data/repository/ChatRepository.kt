package ai.antigem.fastai.data.repository

import android.content.Context
import ai.antigem.fastai.data.api.ProviderFactory
import ai.antigem.fastai.data.api.OpenAiCompatStream
import ai.antigem.fastai.data.api.providers.GeminiProvider
import ai.antigem.fastai.data.api.providers.GroqProvider
import ai.antigem.fastai.data.api.providers.OpenAIProvider
import ai.antigem.fastai.data.api.providers.OpenRouterProvider
import ai.antigem.fastai.data.local.AppSettings
import ai.antigem.fastai.data.local.SecureStorage
import ai.antigem.fastai.data.local.db.FastAiDatabase
import ai.antigem.fastai.data.local.db.entity.ConversationEntity
import ai.antigem.fastai.data.local.db.entity.MemoryEntity
import ai.antigem.fastai.data.local.db.entity.MessageEntity
import ai.antigem.fastai.data.model.ApiConfig
import ai.antigem.fastai.data.model.ChatMessage
import ai.antigem.fastai.data.model.MessageSender
import ai.antigem.fastai.data.search.SearchResult
import ai.antigem.fastai.data.search.WebSearchService
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class ChatRepository(
    context: Context,
    private val secureStorage: SecureStorage = SecureStorage(context),
    private val database: FastAiDatabase = FastAiDatabase.getInstance(context),
    private val searchService: WebSearchService = WebSearchService()
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    init {
        // The active character's personality is read synchronously below.
        AppSettings.init(context)
    }

    private val gson = Gson()
    private var activeCall: Call? = null

    // 1. Conversation Database Flow Queries
    fun getConversationsFlow(userId: String = "local_user"): Flow<List<ConversationEntity>> {
        return database.conversationDao().getConversationsForUser(userId)
    }

    fun getMessagesFlow(conversationId: String): Flow<List<ChatMessage>> {
        return database.messageDao().getMessagesForConversation(conversationId).map { entities ->
            entities.map { it.toChatMessage() }
        }
    }

    suspend fun createConversation(
        title: String = "New Conversation",
        userId: String = "local_user",
        providerName: String? = null,
        modelName: String? = null
    ): ConversationEntity = withContext(Dispatchers.IO) {
        val entity = ConversationEntity(
            title = title,
            userId = userId,
            providerName = providerName,
            modelName = modelName
        )
        database.conversationDao().insertConversation(entity)
        entity
    }

    suspend fun renameConversation(id: String, newTitle: String) = withContext(Dispatchers.IO) {
        database.conversationDao().renameConversation(id, newTitle)
    }

    suspend fun deleteConversation(id: String) = withContext(Dispatchers.IO) {
        database.conversationDao().deleteConversationById(id)
    }

    suspend fun deleteMessage(id: String) = withContext(Dispatchers.IO) {
        database.messageDao().deleteMessageById(id)
    }

    /**
     * Stores a locally-handled exchange (a phone-control command and its
     * confirmation) without calling any AI provider, so the conversation
     * history shows what was asked and what was done.
     */
    suspend fun addLocalExchange(
        conversationId: String,
        userText: String,
        aiText: String,
        providerName: String = "Phone Control"
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        database.messageDao().insertMessages(
            listOf(
                MessageEntity(
                    conversationId = conversationId,
                    sender = "USER",
                    content = userText,
                    timestamp = now
                ),
                MessageEntity(
                    conversationId = conversationId,
                    sender = "AI",
                    content = aiText,
                    timestamp = now + 1,
                    providerName = providerName
                )
            )
        )
    }

    /** v2.0 in-chat image: store the exchange with the result file path. */
    suspend fun addImageExchange(
        conversationId: String,
        userText: String,
        aiText: String,
        providerName: String,
        imagePath: String?
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        database.messageDao().insertMessages(
            listOf(
                MessageEntity(
                    conversationId = conversationId, sender = "USER",
                    content = userText, timestamp = now
                ),
                MessageEntity(
                    conversationId = conversationId, sender = "AI",
                    content = aiText, timestamp = now + 1,
                    providerName = providerName, imageUri = imagePath
                )
            )
        )
        database.conversationDao().touchConversation(conversationId)
    }

    // 2. Personal Memories
    fun getMemoriesFlow(userId: String = "local_user"): Flow<List<MemoryEntity>> {
        return database.memoryDao().getMemoriesForUser(userId)
    }

    suspend fun addMemory(content: String, category: String = "general", userId: String = "local_user") = withContext(Dispatchers.IO) {
        database.memoryDao().insertMemory(
            MemoryEntity(content = content.trim(), category = category, userId = userId)
        )
    }

    suspend fun deleteMemory(id: String) = withContext(Dispatchers.IO) {
        database.memoryDao().deleteMemoryById(id)
    }

    suspend fun clearAllMemories(userId: String = "local_user") = withContext(Dispatchers.IO) {
        database.memoryDao().clearAllMemories(userId)
    }

    fun stopOngoingGeneration() {
        try {
            activeCall?.cancel()
        } catch (_: Exception) {}
        activeCall = null
    }

    // 3. Real AI Message Dispatch with Web Search, Memories, Vision & Multi-Provider Fallback
    suspend fun sendMessage(
        config: ApiConfig,
        prompt: String,
        conversationId: String,
        attachedImagesBase64: List<String> = emptyList(),
        enableWebSearch: Boolean = false,
        userId: String = "local_user",
        onChunk: ((String) -> Unit)? = null,
        saveUserMessage: Boolean = true,
        voiceMode: Boolean = false,
        thinkHarder: Boolean = false,
        agentConfigs: List<ApiConfig> = emptyList(),
        autoShift: Boolean = true
    ): Result<ChatMessage> = withContext(Dispatchers.IO) {
        val cleanPrompt = prompt.trim()
        // Speed: shrink attached photos before upload (max 1024px, JPEG
        // q80) — vision stays readable, upload + first token get faster.
        val attachedImagesBase64 = attachedImagesBase64.mapNotNull { compressImageBase64(it) }

        // Save User Message to Room (skipped for regenerate, where the user
        // message is already stored and must not be duplicated). History
        // building below drops the last stored message either way, because
        // that message IS the current prompt.
        if (saveUserMessage) {
            val userEntity = MessageEntity(
                conversationId = conversationId,
                sender = "USER",
                content = cleanPrompt,
                timestamp = System.currentTimeMillis()
            )
            database.messageDao().insertMessage(userEntity)
        }
        database.conversationDao().touchConversation(conversationId)

        // If NO usable key exists anywhere (selected slot, Groq, OpenAI
        // backup or Gemini), return clear setup instructions without
        // crashing or faking. A blank selected slot alone is fine in
        // v1.8 — chat routes to the simple-card keys automatically.
        val hasAnyKey = config.apiKey.isNotBlank() ||
            listOf("Groq", "OpenAI", "Gemini").any {
                secureStorage.getProviderConfig(it)?.apiKey?.isNotBlank() == true
            }
        if (!hasAnyKey) {
            val setupNotice = "⚠️ **আগে API key বসাও**\n\n" +
                    "চ্যাট চালাতে একটা key লাগবে:\n\n" +
                    "1. **Settings** ⚙️ → **API Keys** খোলো।\n" +
                    "2. Chat কার্ডে ফ্রি **Groq** key বসাও (কার্ডেই ফ্রি key-এর লিংক আছে), " +
                    "অথবা Voice কার্ডে **Gemini** key বসাও।\n" +
                    "3. **Save** চাপ দাও — সাথে সাথে চ্যাট চলবে।\n\n" +
                    "*Key শুধু তোমার ফোনেই encrypted থাকে।*"
            val aiEntity = MessageEntity(
                conversationId = conversationId,
                sender = "AI",
                content = setupNotice,
                providerName = config.providerName,
                modelName = config.modelName
            )
            database.messageDao().insertMessage(aiEntity)
            return@withContext Result.success(aiEntity.toChatMessage())
        }

        // 1. Gather Personal Memories if enabled
        val memoryContext = if (secureStorage.isMemoryEnabled()) {
            val memories = database.memoryDao().getMemoriesList(userId)
            if (memories.isNotEmpty()) {
                "\n[User Profile & Permitted Memories]:\n" + memories.take(5).joinToString("\n") { "• ${it.content}" } + "\n"
            } else ""
        } else ""

        // 1b. Active character personality: injected into every chat AI
        // request (all providers, streaming and vision alike) so the reply
        // stays in character. Only the sent prompt carries it — the stored
        // user message and history stay clean, and switching characters
        // mid-conversation simply changes the personality from the next
        // message on, with the same conversation context retained.
        val character = AppSettings.activeCharacter()
        // Live voice replies must be short: generation time and speaking
        // time both scale with length, and long answers feel like lag.
        val voiceContext = if (voiceMode) {
            " This is a LIVE VOICE conversation: reply in 1-3 short sentences, " +
                "plain spoken language, no markdown, no lists, no emoji."
        } else {
            ""
        }
        // v2.0 answer-style rules (user: replies must come organised,
        // styled to the request type like the big apps). Voice mode keeps
        // its own short plain-speech rule above and skips markdown rules.
        val styleContext = if (voiceMode) "" else
            "\n[System — answer style: organise every reply cleanly with " +
            "markdown where it helps (headings, bold, lists, tables). " +
            "Match the style to the request: if the user asks for a prompt, " +
            "reply with ONLY the prompt inside a single code block (no intro, " +
            "no explanation, nothing after it) so it can be copied in one tap. " +
            "Code always goes in a fenced code block with the language name. " +
            "Comparisons and structured data go in a table. Steps go in a " +
            "numbered list. Keep it concise: no filler, no repeating the " +
            "question, no 'Sure!' preambles. Reply in the user's language " +
            "(Bengali question → Bengali answer).]\n"
        val personalityContext = "\n[System — character personality: you are now " +
            "${character.nameEn} of FAST AI. ${character.personality} " +
            "Stay in this character for the whole reply.$voiceContext]\n" + styleContext

        // 2. Gather Web Grounding if enabled. Short conversational prompts
        // (greetings / small talk, Bangla or English) skip the search
        // entirely: the search runs sequentially BEFORE the model call, so
        // a "হ্যালো" used to wait seconds on DuckDuckGo for grounding it
        // never needed. Real questions still get grounded.
        var webGroundingContext = ""
        var searchSources: List<SearchResult> = emptyList()
        if (enableWebSearch && !ai.antigem.fastai.data.chat.ReplyCleaner.isConversationalPrompt(cleanPrompt)) {
            val searchRes = searchService.search(cleanPrompt)
            searchRes.onSuccess { list ->
                searchSources = list
                if (list.isNotEmpty()) {
                    webGroundingContext = "\n[Web Search Grounding Citations]:\n" +
                            list.joinToString("\n") { "• ${it.title}: ${it.snippet} (Source: ${it.url})" } +
                            "\nCite sources where relevant.\n"
                }
            }
        }

        // v2.2 prototype "+ menu > Think harder": real deeper-reasoning
        // instruction (prototype only simulated the toggle).
        val thinkContext = if (thinkHarder && !voiceMode)
            "\n[System — think harder: reason step by step carefully before " +
            "answering, consider alternatives and edge cases, then give the " +
            "well-structured final answer. Do not show raw chain-of-thought.]\n"
        else ""
        val enrichedPrompt = cleanPrompt + personalityContext + thinkContext + memoryContext + webGroundingContext

        // 3. Conversation history for context
        val historyList = database.messageDao().getMessagesList(conversationId)
            .dropLast(1) // exclude current user message just inserted
            // Voice keeps a shorter context window: smaller prompt, faster
            // first token, and recent turns are what matter when talking.
            .takeLast(if (voiceMode) 6 else 10)
            .map { Pair(it.sender, it.content) }

        // 4. Provider dispatch. By default ONLY the provider the user selected is
        // used, with the user's own key for that provider. Silent fallback to the
        // user's OTHER providers happens only when the user explicitly enabled
        // Auto-Route in Settings — their prompt is never sent to a different
        // provider behind their back.
        // v1.8 simple routing (user-approved design): typed chat runs on
        // Groq first (fast, streaming), rotating across every saved Groq
        // key when one is rate-limited, then automatically falls back to
        // the OpenAI backup key, then Gemini. An explicitly selected
        // Advanced provider (Claude/DeepSeek/…) with a key is respected
        // as-is. Image messages keep the selected vision provider.
        val advancedProviders = setOf("anthropic", "claude", "grok", "xai", "deepseek", "openrouter", "mistral", "custom")
        val selectedName = config.providerName.trim().lowercase()
        // The simple chain (Groq keys in rotation -> OpenAI backup ->
        // Gemini) is ALWAYS the fallback, even when an Advanced provider
        // or a vision provider is selected: a stale selected config must
        // never make chat look dead while a working Groq key sits saved
        // (v1.8 respected the advanced selection exclusively).
        val simpleChain: List<ApiConfig> = run {
                val seq = mutableListOf<ApiConfig>()
                val groqCfg = secureStorage.getProviderConfig("Groq")
                val groqKeys = SecureStorage.parseKeys(groqCfg?.apiKey)
                if (groqCfg != null && groqKeys.isNotEmpty()) {
                    val start = ((secureStorage.getGroqRotationIndex() % groqKeys.size) + groqKeys.size) % groqKeys.size
                    val ordered = groqKeys.drop(start) + groqKeys.take(start)
                    ordered.forEach { key -> seq.add(groqCfg.copy(apiKey = key, modelName = chatModelFor("Groq", groqCfg.modelName, cleanPrompt))) }
                }
                secureStorage.getProviderConfig("OpenAI")
                    ?.takeIf { it.apiKey.isNotBlank() }
                    ?.let { seq.add(it.copy(modelName = chatModelFor("OpenAI", it.modelName, cleanPrompt))) }
                secureStorage.getProviderConfig("Gemini")
                    ?.takeIf { it.apiKey.isNotBlank() }?.let { seq.add(it) }
                seq
        }
        val providerSequence: List<ApiConfig> = when {
            // AI Agents: selected agent first; on limit/error auto-shift
            // to the next agent, then the normal chain — work never stops.
            agentConfigs.isNotEmpty() && attachedImagesBase64.isEmpty() -> {
                val agents = if (autoShift) agentConfigs else listOf(agentConfigs.first())
                (agents + simpleChain)
                    .filter { it.apiKey.isNotBlank() }
                    .distinctBy { it.providerName.lowercase() + "|" + it.apiKey }
                    .ifEmpty { listOf(config) }
            }
            attachedImagesBase64.isNotEmpty() -> {
                // Vision: selected provider first, then the other
                // vision-capable simple keys (Gemini, OpenAI).
                val visionFallback = simpleChain.filter {
                    it.providerName.equals("Gemini", true) ||
                        it.providerName.equals("OpenAI", true)
                }
                (listOf(config) + visionFallback)
                    .filter { it.apiKey.isNotBlank() }
                    .distinctBy { it.providerName.lowercase() + "|" + it.apiKey }
                    .ifEmpty { listOf(config) }
            }
            selectedName in advancedProviders && config.apiKey.isNotBlank() -> {
                val seq = mutableListOf(config)
                if (secureStorage.isAutoRouteEnabled()) {
                    seq.addAll(
                        secureStorage.getApiConfigs()
                            .filter { it.isEnabled && it.apiKey.isNotBlank() && it.id != config.id }
                    )
                }
                seq.addAll(simpleChain)
                seq.distinctBy { it.providerName.lowercase() + "|" + it.apiKey }
            }
            else -> {
                val seq = mutableListOf<ApiConfig>()
                val groqCfg = secureStorage.getProviderConfig("Groq")
                val groqKeys = SecureStorage.parseKeys(groqCfg?.apiKey)
                if (groqCfg != null && groqKeys.isNotEmpty()) {
                    // Start from the key after the last rate-limited one.
                    val start = ((secureStorage.getGroqRotationIndex() % groqKeys.size) + groqKeys.size) % groqKeys.size
                    val ordered = groqKeys.drop(start) + groqKeys.take(start)
                    ordered.forEach { key -> seq.add(groqCfg.copy(apiKey = key, modelName = chatModelFor("Groq", groqCfg.modelName, cleanPrompt))) }
                }
                secureStorage.getProviderConfig("OpenAI")
                    ?.takeIf { it.apiKey.isNotBlank() }
                    ?.let { seq.add(it.copy(modelName = chatModelFor("OpenAI", it.modelName, cleanPrompt))) }
                secureStorage.getProviderConfig("Gemini")
                    ?.takeIf { it.apiKey.isNotBlank() }?.let { seq.add(it) }
                if (seq.isEmpty()) seq.add(config)
                seq
            }
        }

        var lastException: Exception? = null
        var lastProviderName: String = config.providerName
        val failures = mutableListOf<String>()
        // Mutable copy: on model_not_found (a model retired on this key)
        // one retry with the provider's other production model is
        // inserted right after the failed attempt, so a future model
        // retirement cannot kill chat outright.
        val attemptQueue = providerSequence.toMutableList()
        val modelRetriedFor = mutableSetOf<String>()
        var attemptIndex = 0
        while (attemptIndex < attemptQueue.size) {
            val activeCfg = attemptQueue[attemptIndex]
            attemptIndex++
            try {
                val provider = ProviderFactory.getProvider(activeCfg.providerName)
                val request = when {
                    attachedImagesBase64.isNotEmpty() && provider is OpenAIProvider -> {
                        provider.createChatRequestWithVision(activeCfg, enrichedPrompt, historyList, attachedImagesBase64)
                    }
                    attachedImagesBase64.isNotEmpty() && provider is GeminiProvider -> {
                        provider.createChatRequestWithVision(activeCfg, enrichedPrompt, historyList, attachedImagesBase64)
                    }
                    else -> {
                        provider.createChatRequest(activeCfg, enrichedPrompt, historyList)
                    }
                }

                // Live streaming path (Gemini): tokens are delivered to the UI as
                // they arrive via onChunk. All other providers use the one-shot
                // path below. Any streaming failure throws and is handled by the
                // same error/fallback logic as a normal request failure.
                val canStream = onChunk != null && when (provider) {
                    is GeminiProvider -> true
                    is GroqProvider, is OpenAIProvider -> attachedImagesBase64.isEmpty()
                    else -> false
                }
                if (canStream) {
                    val streamRequest = when (provider) {
                        is GeminiProvider -> provider.createStreamChatRequestWithVision(
                            activeCfg, enrichedPrompt, historyList, attachedImagesBase64
                        )
                        is GroqProvider -> provider.createStreamChatRequest(
                            activeCfg, enrichedPrompt, historyList
                        )
                        else -> (provider as OpenAIProvider).createStreamChatRequest(
                            activeCfg, enrichedPrompt, historyList
                        )
                    }
                    val streamCall = client.newCall(streamRequest)
                    activeCall = streamCall
                    val streamResponse = streamCall.execute()
                    if (!streamResponse.isSuccessful) {
                        val errBody = streamResponse.body?.string().orEmpty()
                        activeCall = null
                        throw ProviderException(
                            streamResponse.code,
                            provider.parseResponse(errBody)
                        )
                    }
                    val accumulated = StringBuilder()
                    streamResponse.body?.byteStream()?.bufferedReader()?.useLines { lines ->
                        for (line in lines) {
                            val trimmedLine = line.trim()
                            if (!trimmedLine.startsWith("data:")) continue
                            val payload = trimmedLine.removePrefix("data:").trim()
                            if (payload.isEmpty() || payload == "[DONE]") continue
                            // An error object inside the stream is NOT reply
                            // text: surface it through the error path (before
                            // any text arrived) or drop the chunk (mid-stream).
                            if (payload.contains("\"error\"")) {
                                if (accumulated.isEmpty()) {
                                    throw ProviderException(null, provider.parseResponse(payload))
                                }
                                continue
                            }
                            // Use the provider's SSE chunk parser: it extracts
                            // only real reply text and drops error/notice/empty
                            // sentinels, so they can never leak into the reply.
                            val chunkText = if (provider is GeminiProvider) {
                                provider.parseSseChunk("data: $payload")
                            } else {
                                OpenAiCompatStream.parseDelta(payload)
                            }
                            if (chunkText.isEmpty() || chunkText.startsWith("Failed to parse")) continue
                            accumulated.append(chunkText)
                            onChunk(accumulated.toString())
                        }
                    }
                    activeCall = null
                    if (accumulated.isBlank()) throw Exception("Empty streaming response from ${activeCfg.providerName}")
                    val parsed = accumulated.toString()

                    // Store the reply CLEANED: no raw URLs / DuckDuckGo
                    // search links / source footers in the body text. The
                    // sources themselves are kept in sourcesJson and shown
                    // by the UI as a neat domain-names-only row.
                    val finalContent = ai.antigem.fastai.data.chat.ReplyCleaner.clean(parsed)

                    val aiEntity = MessageEntity(
                        conversationId = conversationId,
                        sender = "AI",
                        content = finalContent,
                        providerName = activeCfg.providerName,
                        modelName = activeCfg.modelName,
                        sourcesJson = if (searchSources.isNotEmpty()) gson.toJson(searchSources) else null
                    )
                    database.messageDao().insertMessage(aiEntity)
                    database.conversationDao().touchConversation(conversationId)

                    return@withContext Result.success(aiEntity.toChatMessage())
                }

                val call = client.newCall(request)
                activeCall = call
                val response = call.execute()
                val body = response.body?.string().orEmpty()
                activeCall = null

                val parsed = provider.parseResponse(body)
                if (!response.isSuccessful) {
                    // Any HTTP failure goes through the error path (which maps
                    // it to a short friendly message) — a provider error body
                    // must never be stored as if it were the AI's reply.
                    throw ProviderException(response.code, parsed)
                }
                if (isErrorSentinel(activeCfg.providerName, parsed)) {
                    // HTTP 200 but the payload itself is a provider error.
                    throw ProviderException(response.code, parsed)
                }

                // Same cleaning as the streaming path: no raw URLs or
                // source footers in the stored body; sources live in
                // sourcesJson and render as domain names only.
                val finalContent = ai.antigem.fastai.data.chat.ReplyCleaner.clean(parsed)

                val aiEntity = MessageEntity(
                    conversationId = conversationId,
                    sender = "AI",
                    content = finalContent,
                    providerName = activeCfg.providerName,
                    modelName = activeCfg.modelName,
                    sourcesJson = if (searchSources.isNotEmpty()) gson.toJson(searchSources) else null
                )
                database.messageDao().insertMessage(aiEntity)
                database.conversationDao().touchConversation(conversationId)

                return@withContext Result.success(aiEntity.toChatMessage())
            } catch (ex: Exception) {
                val retryKey = activeCfg.providerName.lowercase() + "|" + activeCfg.apiKey.trim()
                val altModel = if (isModelNotFound(ex) && retryKey !in modelRetriedFor) {
                    alternateModelFor(activeCfg.providerName, activeCfg.modelName)
                } else null
                if (altModel != null) {
                    modelRetriedFor.add(retryKey)
                    attemptQueue.add(attemptIndex, activeCfg.copy(modelName = altModel))
                    continue
                }
                lastException = ex
                lastProviderName = activeCfg.providerName
                val reason = friendlyErrorMessage(activeCfg.providerName, ex)
                val line = "• ${activeCfg.providerName}: $reason"
                if (line !in failures) failures.add(line)
                // A rate-limited Groq key: remember to start from the NEXT
                // key next time; the loop itself already moves on to the
                // next key (and finally to the OpenAI backup) right now.
                val exCode = (ex as? ProviderException)?.httpCode
                if (activeCfg.providerName.equals("Groq", ignoreCase = true) &&
                    (exCode == 429 || ex.message?.contains("rate limit", true) == true)
                ) {
                    val keys = SecureStorage.parseKeys(
                        secureStorage.getProviderConfig("Groq")?.apiKey
                    )
                    val idx = keys.indexOf(activeCfg.apiKey.trim())
                    if (idx >= 0 && keys.isNotEmpty()) {
                        secureStorage.setGroqRotationIndex((idx + 1) % keys.size)
                    }
                }
                // OkHttp's cancellation IOException is spelled "Canceled"
                // (capital C, one l) — the old case-sensitive "canceled"
                // check never matched, so stopping a generation surfaced as
                // a big generic error message instead of a clean stop.
                if (ex.message?.contains("cancel", ignoreCase = true) == true) {
                    val cancelMsg = MessageEntity(
                        conversationId = conversationId,
                        sender = "AI",
                        content = "Generation stopped by user.",
                        providerName = activeCfg.providerName,
                        modelName = activeCfg.modelName
                    )
                    database.messageDao().insertMessage(cancelMsg)
                    return@withContext Result.success(cancelMsg.toChatMessage())
                }
            }
        }

        // Show ONE short, human-readable error — never the raw provider/HTTP
        // text. The same short message is used for the chat bubble and for
        // the failure result (which the UI shows as a one-line snackbar with
        // Retry), so the user never sees a wall of raw error text twice.
        val friendly = friendlyErrorMessage(lastProviderName, lastException)
        val errorContent = "❌ **উত্তর আসেনি**\n\n" +
                failures.joinToString("\n") +
                "\n\nSettings → API Keys-এ কার্ডগুলোর অবস্থা দেখো — " +
                "কোন key-তে সমস্যা সেখানে লেখা থাকবে।"
        val failEntity = MessageEntity(
            conversationId = conversationId,
            sender = "AI",
            content = errorContent,
            providerName = config.providerName,
            modelName = config.modelName
        )
        database.messageDao().insertMessage(failEntity)
        Result.failure(Exception(friendly))
    }


    /**
     * Fast-model default (v1.8 speed): ordinary chat runs on the fastest
     * model; clearly hard/long/coding questions auto-switch to the
     * stronger model. A custom stored model is respected for hard ones.
     */
    private fun chatModelFor(provider: String, storedModel: String, prompt: String): String {
        val hard = isHardPrompt(prompt)
        return when (provider) {
            "Groq" -> if (hard) {
                // Stored custom model respected; retired ids are mapped
                // to gpt-oss-120b by GroqProvider.sanitizeModel.
                storedModel.takeIf {
                    it.isNotBlank() && it != GroqProvider.FAST_MODEL &&
                        !it.contains("8b-instant")
                } ?: GroqProvider.STRONG_MODEL
            } else {
                GroqProvider.FAST_MODEL
            }
            "OpenAI" -> if (hard) {
                storedModel.takeIf { it.isNotBlank() && it != "gpt-4o-mini" } ?: "gpt-4o"
            } else {
                "gpt-4o-mini"
            }
            else -> storedModel
        }
    }

    /** True when the provider says the model itself is gone/unavailable
     *  on this key (retired model), as opposed to a key/quota problem. */
    private fun isModelNotFound(error: Throwable?): Boolean {
        val msg = error?.message?.lowercase() ?: return false
        val code = (error as? ProviderException)?.httpCode
        return "model_not_found" in msg ||
            ("does not exist" in msg && "model" in msg) ||
            (code == 404 && "model" in msg)
    }

    /** Other production model to retry once on model_not_found. */
    private fun alternateModelFor(provider: String, model: String): String? =
        when (provider.trim().lowercase()) {
            "groq" -> GroqProvider.alternateModel(model)
            "openai" -> when (model.trim().lowercase()) {
                "gpt-4o-mini" -> "gpt-4o"
                "gpt-4o" -> "gpt-4o-mini"
                else -> null
            }
            else -> null
        }

    private fun isHardPrompt(prompt: String): Boolean {
        if (prompt.length > 400) return true
        val p = prompt.lowercase()
        val hardHints = listOf(
            "code", "coding", "program", "function", "bug", "error", "debug",
            "algorithm", "math", "calculate", "equation", "proof", "essay",
            "analyze", "analyse", "compare", "explain in detail", "step by step",
            "কোড", "প্রোগ্রাম", "অঙ্ক", "গণিত", "হিসাব", "বিশ্লেষণ", "বিস্তারিত",
            "ধাপে ধাপে", "রচনা", "সমাধান করো"
        )
        return hardHints.any { p.contains(it) }
    }

    /** Downscale/re-encode an attached image; returns original on any failure. */
    private fun compressImageBase64(base64: String?): String? {
        if (base64.isNullOrBlank()) return base64
        return try {
            val clean = if (base64.contains(",")) base64.substringAfter(",") else base64
            val bytes = android.util.Base64.decode(clean, android.util.Base64.DEFAULT)
            val bitmap = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: return base64
            val maxDim = 1024
            val scale = minOf(1f, maxDim.toFloat() / maxOf(bitmap.width, bitmap.height))
            val scaled = if (scale < 1f) {
                android.graphics.Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                bitmap
            }
            val out = java.io.ByteArrayOutputStream()
            scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, out)
            val compressed = out.toByteArray()
            if (compressed.size < bytes.size) {
                android.util.Base64.encodeToString(compressed, android.util.Base64.NO_WRAP)
            } else {
                base64
            }
        } catch (_: Exception) {
            base64
        }
    }

    /** A provider failure, carrying the HTTP status code when there is one. */
    class ProviderException(val httpCode: Int?, message: String) : Exception(message)

    /** True when a provider's parseResponse output is an error sentinel, not reply text. */
    private fun isErrorSentinel(providerName: String, parsed: String): Boolean {
        val trimmed = parsed.trim()
        return trimmed.startsWith("Gemini Error") ||
            trimmed.startsWith("Gemini Notice") ||
            Regex("^[A-Za-z]+ Error:").containsMatchIn(trimmed)
    }

    /**
     * Maps any provider failure to a short, friendly, user-actionable
     * message. Raw HTTP bodies / provider error strings are never shown.
     */
    private fun friendlyErrorMessage(providerName: String, error: Throwable?): String {
        val raw = error?.message ?: ""
        val lower = raw.lowercase()
        val httpCode = (error as? ProviderException)?.httpCode
            ?: Regex("HTTP (\\d{3})").find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
        return when {
            // OpenAI no-credit 429 (insufficient_quota): NOT a rate limit —
            // waiting will never fix it; the account needs billing/credit.
            lower.contains("insufficient_quota") ||
                lower.contains("exceeded your current quota") ||
                lower.contains("check your plan and billing") ->
                "$providerName অ্যাকাউন্টে credit/balance নেই, তাই key কাজ করছে না। " +
                    "OpenAI-তে টাকা/credit যোগ না করলে এই key চলবে না — " +
                    "ততদিন Groq key দিয়েই চ্যাট চলবে।"
            // Gemini key whose Cloud project has no free tier (HTTP 403).
            (lower.contains("free tier") &&
                (lower.contains("not available") || lower.contains("not_available"))) ||
                lower.contains("permission_denied") ||
                lower.contains("denied access") ->
                "Gemini key-এর প্রজেক্টে free tier নেই। Google AI Studio-তে নতুন " +
                    "প্রজেক্ট বানিয়ে নতুন ফ্রি key নাও, তারপর Settings → API Keys-এ বসাও।"
            // No connectivity at all.
            error is java.net.UnknownHostException ||
                error is java.net.ConnectException ||
                error is java.net.SocketTimeoutException ||
                lower.contains("unable to resolve host") ||
                lower.contains("failed to connect") ||
                lower.contains("no address associated") ->
                "ইন্টারনেট নেই। নেটওয়ার্ক চেক করে আবার চেষ্টা করো।"
            // Key rejected.
            httpCode == 401 || httpCode == 403 ||
                lower.contains("invalid_api_key") ||
                lower.contains("api key not valid") ||
                lower.contains("invalid api key") ||
                lower.contains("incorrect api key") ||
                lower.contains("unauthorized") ->
                "$providerName key-টা ঠিক নেই / বাতিল হয়েছে। Settings → API Keys-এ " +
                    "সঠিক key আবার বসাও।"
            // Model retired / not available for this key (the app already
            // retried once with the provider's other production model).
            lower.contains("model_not_found") ||
                (lower.contains("model") && lower.contains("does not exist")) ||
                httpCode == 404 || lower.contains("model") && lower.contains("not found") ->
                "এই মডেলটা তোমার $providerName key-তে পাওয়া যাচ্ছে না " +
                    "(মডেল বন্ধ হয়ে গেছে বা key-তে access নেই)। অ্যাপ অন্য " +
                    "মডেল দিয়েও চেষ্টা করেছে — তবু না চললে অ্যাপ আপডেট করো।"
            // True rate limit / free quota exhausted for now.
            httpCode == 429 || lower.contains("quota") ||
                lower.contains("rate limit") || lower.contains("rate_limit") ||
                lower.contains("resourceexhausted") ||
                lower.contains("too many requests") ->
                when {
                    providerName.equals("Groq", true) ->
                        "Groq-এর ফ্রি লিমিট এখন শেষ। কিছুক্ষণ পরে আবার চেষ্টা করো, " +
                            "বা আরেকটা ফ্রি Groq key যোগ করো (কমা দিয়ে)।"
                    providerName.equals("OpenAI", true) ->
                        "OpenAI rate limit দিচ্ছে (429)। নতুন key-তে limit খুব কম থাকে, " +
                            "আর অ্যাকাউন্টে credit না থাকলেও এমন হয় — OpenAI-তে " +
                            "credit যোগ করলে ঠিক হবে। ততদিন Groq দিয়েই চ্যাট চলবে।"
                    else ->
                        "$providerName-এর লিমিট এখন শেষ। কিছুক্ষণ পরে আবার চেষ্টা করো।"
                }
            httpCode == 503 || httpCode == 500 ->
                "$providerName সার্ভারে সমস্যা হচ্ছে। একটু পরে আবার চেষ্টা করো।"
            else ->
                "$providerName-এর সাথে যোগাযোগ হয়নি। আবার চেষ্টা করো।"
        }
    }

    // 4. Real DALL-E 3 / Image Generation API
    suspend fun generateImage(
        prompt: String,
        config: ApiConfig
    ): Result<String> = withContext(Dispatchers.IO) {
        // DALL-E lives on OpenAI's endpoint, so it must ALWAYS use the OpenAI
        // config's key — never whatever provider happens to be selected for
        // chat. Sending a Gemini/Groq/etc. key to OpenAI can only fail.
        val openAiConfig = secureStorage.getApiConfigs().firstOrNull {
            it.providerName.trim().equals("OpenAI", ignoreCase = true) && it.apiKey.isNotBlank()
        } ?: config.takeIf {
            it.providerName.trim().equals("OpenAI", ignoreCase = true) && it.apiKey.isNotBlank()
        }
        if (openAiConfig == null) {
            return@withContext Result.failure(
                Exception("OpenAI key বসানো নেই। Image Studio-তে ফ্রি Cloudflare বেছে নাও, বা Settings → API Keys-এ OpenAI key বসাও।")
            )
        }

        try {
            val jsonMedia = "application/json; charset=utf-8".toMediaType()
            val body = JsonObject().apply {
                addProperty("model", "dall-e-3")
                addProperty("prompt", prompt)
                addProperty("n", 1)
                addProperty("size", "1024x1024")
            }

            val request = Request.Builder()
                .url("https://api.openai.com/v1/images/generations")
                .addHeader("Authorization", "Bearer ${openAiConfig.apiKey.trim()}")
                .post(body.toString().toRequestBody(jsonMedia))
                .build()

            val response = client.newCall(request).execute()
            val resBody = response.body?.string().orEmpty()

            if (!response.isSuccessful) {
                return@withContext Result.failure(
                    Exception(friendlyErrorMessage("OpenAI", ProviderException(response.code, resBody)))
                )
            }

            val json = gson.fromJson(resBody, JsonObject::class.java)
            val dataArray = json.getAsJsonArray("data")
            if (dataArray != null && dataArray.size() > 0) {
                val url = dataArray[0].asJsonObject.get("url")?.asString.orEmpty()
                Result.success(url)
            } else {
                Result.failure(Exception("No image URL returned in response."))
            }
        } catch (e: Exception) {
            Result.failure(Exception(friendlyErrorMessage("OpenAI", e)))
        }
    }

    /**
     * One-shot text generation through the user's selected provider — no
     * conversation, nothing persisted. Used by the Website Builder, which
     * needs a single large completion (the generated HTML page).
     */
    suspend fun generateText(
        config: ApiConfig,
        prompt: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (config.isImageOnlyProvider) {
            return@withContext Result.failure(
                Exception("এই provider শুধু ছবির জন্য — চ্যাটের জন্য Gemini/Groq/OpenAI key ব্যবহার করো।")
            )
        }
        if (config.apiKey.isBlank()) {
            return@withContext Result.failure(
                Exception("${config.providerName} API Key Required — add your key in the API Hub first.")
            )
        }
        try {
            val provider = ProviderFactory.getProvider(config.providerName)
            val request = provider.createChatRequest(config, prompt)
            val call = client.newCall(request)
            activeCall = call
            val response = call.execute()
            val bodyString = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return@withContext Result.failure(
                    Exception(
                        friendlyErrorMessage(
                            config.providerName,
                            ProviderException(response.code, provider.parseResponse(bodyString))
                        )
                    )
                )
            }
            val parsed = provider.parseResponse(bodyString)
            if (isErrorSentinel(config.providerName, parsed)) {
                Result.failure(Exception(friendlyErrorMessage(config.providerName, ProviderException(response.code, parsed))))
            } else {
                Result.success(parsed)
            }
        } catch (e: Exception) {
            if (e.message?.contains("cancel", ignoreCase = true) == true) {
                Result.failure(Exception("Generation stopped by user."))
            } else {
                Result.failure(Exception(friendlyErrorMessage(config.providerName, e)))
            }
        } finally {
            activeCall = null
        }
    }


    // --- v2.3 Builder (Website / Android App / Web App, chat-style) ---

    companion object {
        const val BUILDER_MODEL = "nvidia/nemotron-3-ultra-550b-a55b:free"
        const val BUILDER_MODEL_LABEL = "NVIDIA Nemotron 3 Ultra (OpenRouter free)"
    }

    private val builderClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        // Streaming: read timeout is between chunks; free Nemotron can
        // pause while reasoning, and slow generation is acceptable.
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    /**
     * Builder generation: OpenRouter Nemotron free first (streaming, live
     * char-count progress), auto-switch on error/rate-limit to the
     * existing chat chain (Groq keys in rotation -> OpenAI -> Gemini).
     * Returns raw model text + which model actually answered.
     */
    suspend fun generateBuilder(
        prompt: String,
        onProgress: (Int) -> Unit
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        val sequence = mutableListOf<Pair<ApiConfig, String>>()
        secureStorage.getProviderConfig("OpenRouter")
            ?.takeIf { it.apiKey.isNotBlank() }
            ?.let {
                sequence.add(
                    it.copy(
                        modelName = BUILDER_MODEL,
                        endpoint = "https://openrouter.ai/api/v1/chat/completions"
                    ) to BUILDER_MODEL_LABEL
                )
            }
        val groqCfg = secureStorage.getProviderConfig("Groq")
        SecureStorage.parseKeys(groqCfg?.apiKey).forEach { key ->
            if (groqCfg != null) {
                sequence.add(
                    groqCfg.copy(apiKey = key, modelName = GroqProvider.STRONG_MODEL) to
                        "Groq ${GroqProvider.STRONG_MODEL} (backup)"
                )
            }
        }
        secureStorage.getProviderConfig("OpenAI")
            ?.takeIf { it.apiKey.isNotBlank() }
            ?.let { sequence.add(it.copy(modelName = "gpt-4o") to "OpenAI gpt-4o (backup)") }
        secureStorage.getProviderConfig("Gemini")
            ?.takeIf { it.apiKey.isNotBlank() }
            ?.let { sequence.add(it to "Gemini ${it.modelName} (backup)") }

        if (sequence.isEmpty()) {
            return@withContext Result.failure(
                Exception("কোনো API key বসানো নেই। API Hub-এ OpenRouter ফ্রি key বসাও।")
            )
        }
        val failures = mutableListOf<String>()
        for ((cfg, label) in sequence) {
            try {
                onProgress(0)
                val text = if (cfg.providerName.equals("Gemini", true)) {
                    generateText(cfg, prompt).getOrThrow()
                } else {
                    streamBuilderOnce(cfg, prompt, onProgress)
                }
                if (text.isBlank()) throw Exception("Empty response")
                return@withContext Result.success(text to label)
            } catch (e: Exception) {
                if (e.message?.contains("cancel", ignoreCase = true) == true) {
                    return@withContext Result.failure(Exception("বাতিল করা হয়েছে।"))
                }
                failures.add("• ${cfg.providerName}: " + friendlyErrorMessage(cfg.providerName, e))
            }
        }
        Result.failure(
            Exception(
                "Builder উত্তর দিতে পারেনি।\n" + failures.joinToString("\n") +
                    "\nকিছুক্ষণ পরে আবার চেষ্টা করো — ফ্রি মডেলের লিমিট " +
                    "(মিনিটে ২০, দিনে ৫০) শেষ হয়ে থাকতে পারে।"
            )
        )
    }

    /**
     * v2.5 auto-continue: the model stopped mid-code (truncated output —
     * the old dead-end error). Ask it to continue EXACTLY from where it
     * stopped, sending only the tail so the request stays small, and
     * return just the continuation text for stitching.
     */
    suspend fun continueBuilder(
        previousRaw: String,
        onProgress: (Int) -> Unit
    ): Result<Pair<String, String>> {
        val tail = previousRaw.takeLast(12000)
        val prompt = """
            You were writing code and your previous reply was CUT OFF in the
            middle. Below is the END of what you already wrote.

            === END OF YOUR PREVIOUS OUTPUT ===
            $tail
            === END ===

            Continue EXACTLY from the last character above. Output ONLY the
            remaining code that completes it — do NOT repeat anything already
            written, do NOT restart, no explanation, no markdown fences.
            Finish the whole thing completely (for HTML, end with </html>).
        """.trimIndent()
        return generateBuilder(prompt, onProgress)
    }

    private fun streamBuilderOnce(
        cfg: ApiConfig,
        prompt: String,
        onProgress: (Int) -> Unit
    ): String {
        val request = when (cfg.providerName.trim().lowercase()) {
            "openrouter" -> OpenRouterProvider().createStreamChatRequest(cfg, prompt)
            "groq" -> GroqProvider().createStreamChatRequest(cfg, prompt, emptyList())
            else -> OpenAIProvider().createStreamChatRequest(cfg, prompt, emptyList())
        }
        val call = builderClient.newCall(request)
        activeCall = call
        try {
            val response = call.execute()
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty()
                val parsed = ProviderFactory.getProvider(cfg.providerName).parseResponse(errBody)
                throw ProviderException(response.code, parsed)
            }
            val accumulated = StringBuilder()
            response.body?.byteStream()?.bufferedReader()?.useLines { lines ->
                for (line in lines) {
                    val trimmed = line.trim()
                    if (!trimmed.startsWith("data:")) continue
                    val payload = trimmed.removePrefix("data:").trim()
                    if (payload.isEmpty() || payload == "[DONE]") continue
                    if (payload.contains("\"error\"") && accumulated.isEmpty()) {
                        throw ProviderException(
                            null,
                            ProviderFactory.getProvider(cfg.providerName).parseResponse(payload)
                        )
                    }
                    val chunk = OpenAiCompatStream.parseDelta(payload)
                    if (chunk.isNotEmpty()) {
                        accumulated.append(chunk)
                        onProgress(accumulated.length)
                    }
                }
            }
            return accumulated.toString()
        } finally {
            activeCall = null
        }
    }

    /**
     * Quota-free OpenRouter key verify: GET /auth/key returns key info
     * without consuming any model quota.
     */
    suspend fun verifyOpenRouterKey(apiKey: String): Result<String> =
        withContext(Dispatchers.IO) {
            val key = apiKey.trim()
            if (key.isBlank()) {
                return@withContext Result.failure(Exception("OpenRouter key বসাও।"))
            }
            try {
                val request = Request.Builder()
                    .url("https://openrouter.ai/api/v1/auth/key")
                    .addHeader("Authorization", "Bearer $key")
                    .get()
                    .build()
                val response = client.newCall(request).execute()
                val body = response.body?.string().orEmpty()
                when {
                    response.isSuccessful ->
                        Result.success("OpenRouter key ঠিক আছে ✓ Builder চলবে (Nemotron free)।")
                    response.code == 401 || response.code == 403 ->
                        Result.failure(
                            Exception("OpenRouter key-টা ঠিক নেই। openrouter.ai/keys থেকে নতুন ফ্রি key বানিয়ে বসাও।")
                        )
                    response.code == 429 ->
                        Result.failure(
                            Exception("OpenRouter লিমিট দিচ্ছে (429)। কিছুক্ষণ পরে আবার Save চাপ দাও।")
                        )
                    else ->
                        Result.failure(
                            Exception("OpenRouter যাচাই হয়নি (HTTP ${response.code})। আবার চেষ্টা করো।")
                        )
                }
            } catch (e: Exception) {
                Result.failure(Exception(friendlyErrorMessage("OpenRouter", e)))
            }
        }

    suspend fun testConfig(config: ApiConfig): Result<String> = withContext(Dispatchers.IO) {
        if (config.isImageOnlyProvider) {
            // Image-only slots verify through ImageService (quota-free
            // account checks) from their Settings cards, never through a
            // chat completion — and their key must never be sent to a
            // chat provider endpoint.
            return@withContext Result.failure(
                Exception("এই key ছবির জন্য — Settings → API Keys কার্ড থেকে verify করো।")
            )
        }
        if (config.apiKey.isBlank()) {
            return@withContext Result.failure(Exception("API Key is empty. Please enter your key."))
        }
        try {
            val startTime = System.currentTimeMillis()
            val provider = ProviderFactory.getProvider(config.providerName)
            // Verify with the cheapest/fastest model: a key that works
            // must verify even if the stored chat model is unavailable
            // on this account.
            val testConfig = when (config.providerName.trim().lowercase()) {
                "openai" -> config.copy(modelName = "gpt-4o-mini")
                "groq" -> config.copy(modelName = GroqProvider.FAST_MODEL)
                else -> config
            }
            // One retry with the other production model if the verify
            // model itself is retired/unavailable on this key.
            var attemptCfg = testConfig
            var retried = false
            var result: Result<String>
            while (true) {
                val request = provider.createTestRequest(attemptCfg)
                val response = client.newCall(request).execute()
                val latency = System.currentTimeMillis() - startTime
                val bodyString = response.body?.string().orEmpty()
                val parsed = provider.parseResponse(bodyString)
                if (response.isSuccessful && !isErrorSentinel(config.providerName, parsed)) {
                    result = Result.success("Connected! Latency: ${latency}ms")
                    break
                }
                val failure = ProviderException(response.code, parsed)
                val alt = if (!retried && isModelNotFound(failure)) {
                    alternateModelFor(config.providerName, attemptCfg.modelName)
                } else null
                if (alt == null) {
                    result = Result.failure(
                        Exception(friendlyErrorMessage(config.providerName, failure))
                    )
                    break
                }
                retried = true
                attemptCfg = attemptCfg.copy(modelName = alt)
            }
            result
        } catch (e: Exception) {
            Result.failure(Exception(friendlyErrorMessage(config.providerName, e)))
        }
    }

    private fun MessageEntity.toChatMessage(): ChatMessage {
        // Stored search sources → domain names for the neat Sources row.
        val domains = if (sourcesJson.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching {
                val type = object : com.google.gson.reflect.TypeToken<List<SearchResult>>() {}.type
                val parsed: List<SearchResult> = gson.fromJson(sourcesJson, type)
                parsed.mapNotNull { ai.antigem.fastai.data.chat.ReplyCleaner.domainOf(it.url) }.distinct()
            }.getOrDefault(emptyList())
        }
        return ChatMessage(
            id = id,
            sender = if (sender == "USER") MessageSender.USER else MessageSender.AI,
            content = content,
            timestamp = timestamp,
            providerName = providerName,
            modelName = modelName,
            sourceDomains = domains,
            imagePath = imageUri
        )
    }
}
