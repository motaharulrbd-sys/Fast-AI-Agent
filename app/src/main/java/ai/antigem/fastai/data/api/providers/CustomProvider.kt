package ai.antigem.fastai.data.api.providers

import ai.antigem.fastai.data.api.AiProvider
import ai.antigem.fastai.data.model.ApiConfig
import com.google.gson.Gson
import com.google.gson.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Generic OpenAI-compatible provider (Bring Your Own Key).
 *
 * The user enters any OpenAI-compatible base URL (stored in the config's
 * endpoint field, or customBaseUrl), their own API key, and any model name.
 * This covers any present or future provider that speaks the OpenAI chat
 * completions format — e.g. DeepSeek, Together, Fireworks, Perplexity,
 * local servers (LM Studio / Ollama OpenAI mode), and more.
 *
 * URL handling: if the entered URL already ends with "/chat/completions" it
 * is used as-is; otherwise "/chat/completions" is appended to the base URL.
 */
class CustomProvider : AiProvider {
    override val providerName: String = "Custom"
    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun resolveEndpoint(config: ApiConfig): String {
        val base = config.customBaseUrl.ifBlank { config.endpoint }.trim().trimEnd('/')
        if (base.isBlank()) return ""
        return if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
    }

    override fun createChatRequest(
        config: ApiConfig,
        prompt: String,
        history: List<Pair<String, String>>
    ): Request {
        val endpoint = resolveEndpoint(config)
        val messages = mutableListOf<Map<String, String>>()
        messages.add(mapOf("role" to "system", "content" to "You are Fast AI, an ultra-fast, intelligent, polite, and loyal AI assistant."))

        for ((sender, text) in history) {
            val role = if (sender.equals("USER", ignoreCase = true)) "user" else "assistant"
            messages.add(mapOf("role" to role, "content" to text))
        }
        messages.add(mapOf("role" to "user", "content" to prompt))

        val bodyJson = JsonObject().apply {
            addProperty("model", config.modelName.trim())
            add("messages", gson.toJsonTree(messages))
            addProperty("temperature", 0.7)
        }

        val builder = Request.Builder()
            .url(endpoint)
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
        if (config.apiKey.isNotBlank()) {
            builder.addHeader("Authorization", "Bearer ${config.apiKey.trim()}")
        }
        return builder.build()
    }

    override fun parseResponse(responseBody: String): String {
        return try {
            val obj = gson.fromJson(responseBody, JsonObject::class.java)
            if (obj.has("error")) {
                val errorObj = obj.getAsJsonObject("error")
                val msg = if (errorObj.has("message")) errorObj.get("message")?.asString else errorObj.toString()
                return "Custom Error: ${msg ?: "Unknown error"}"
            }
            val choices = obj.getAsJsonArray("choices")
            if (choices != null && choices.size() > 0) {
                val firstChoice = choices[0].asJsonObject
                val message = firstChoice.getAsJsonObject("message")
                message.get("content")?.asString?.trim() ?: "No content"
            } else {
                "Empty response from Custom provider"
            }
        } catch (e: Exception) {
            "Failed to parse Custom provider response: ${e.message}"
        }
    }

    override fun createTestRequest(config: ApiConfig): Request {
        return createChatRequest(config, "Say OK", emptyList())
    }
}
