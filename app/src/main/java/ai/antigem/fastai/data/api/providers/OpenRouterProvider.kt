package ai.antigem.fastai.data.api.providers

import ai.antigem.fastai.data.api.AiProvider
import ai.antigem.fastai.data.model.ApiConfig
import com.google.gson.Gson
import com.google.gson.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * OpenRouter. One user-owned OpenRouter key gives access to nearly all major
 * models (OpenAI, Anthropic, Google, Meta Llama, Mistral, xAI and more) via a
 * single OpenAI-compatible endpoint. Model is chosen by its OpenRouter slug,
 * e.g. "openai/gpt-4o", "anthropic/claude-sonnet-4.5",
 * "meta-llama/llama-3.3-70b-instruct".
 */
class OpenRouterProvider : AiProvider {
    override val providerName: String = "OpenRouter"
    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override fun createChatRequest(
        config: ApiConfig,
        prompt: String,
        history: List<Pair<String, String>>
    ): Request = buildRequest(config, prompt, history, stream = false)

    /** SSE streaming variant (Builder: long code generation, live progress). */
    fun createStreamChatRequest(
        config: ApiConfig,
        prompt: String,
        history: List<Pair<String, String>> = emptyList()
    ): Request = buildRequest(config, prompt, history, stream = true)

    private fun buildRequest(
        config: ApiConfig,
        prompt: String,
        history: List<Pair<String, String>>,
        stream: Boolean
    ): Request {
        val endpoint = if (config.endpoint.isNotBlank()) config.endpoint else "https://openrouter.ai/api/v1/chat/completions"
        val messages = mutableListOf<Map<String, String>>()
        messages.add(mapOf("role" to "system", "content" to "You are Fast AI, an ultra-fast, intelligent, polite, and loyal AI assistant."))

        for ((sender, text) in history) {
            val role = if (sender.equals("USER", ignoreCase = true)) "user" else "assistant"
            messages.add(mapOf("role" to role, "content" to text))
        }
        messages.add(mapOf("role" to "user", "content" to prompt))

        val bodyJson = JsonObject().apply {
            addProperty("model", if (config.modelName.isNotBlank()) config.modelName else "openai/gpt-4o")
            add("messages", gson.toJsonTree(messages))
            addProperty("temperature", 0.4)
            // Builder needs one large completion; cap keeps free-tier
            // requests sane while leaving room for a full project.
            addProperty("max_tokens", 16000)
            if (stream) addProperty("stream", true)
            // Nemotron is a reasoning model: keep reasoning out of the
            // reply so the output is pure code, not thinking text.
            add("reasoning", JsonObject().apply { addProperty("exclude", true) })
        }

        return Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer ${config.apiKey.trim()}")
            .addHeader("Content-Type", "application/json")
            .addHeader("X-Title", "Fast AI")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()
    }

    override fun parseResponse(responseBody: String): String {
        return try {
            val obj = gson.fromJson(responseBody, JsonObject::class.java)
            if (obj.has("error")) {
                val errorObj = obj.getAsJsonObject("error")
                val msg = errorObj.get("message")?.asString ?: "Unknown OpenRouter error"
                return "OpenRouter Error: $msg"
            }
            val choices = obj.getAsJsonArray("choices")
            if (choices != null && choices.size() > 0) {
                val firstChoice = choices[0].asJsonObject
                val message = firstChoice.getAsJsonObject("message")
                message.get("content")?.asString?.trim() ?: "No content"
            } else {
                "Empty response from OpenRouter"
            }
        } catch (e: Exception) {
            "Failed to parse OpenRouter response: ${e.message}"
        }
    }

    override fun createTestRequest(config: ApiConfig): Request {
        return createChatRequest(config, "Say OK", emptyList())
    }
}
