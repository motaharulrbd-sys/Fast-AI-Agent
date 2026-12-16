package ai.antigem.fastai.data.api.providers

import ai.antigem.fastai.data.api.AiProvider
import ai.antigem.fastai.data.model.ApiConfig
import com.google.gson.Gson
import com.google.gson.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Mistral AI. Uses the user's own Mistral API key (Bring Your Own Key).
 * Mistral exposes an OpenAI-compatible chat completions endpoint.
 */
class MistralProvider : AiProvider {
    override val providerName: String = "Mistral"
    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override fun createChatRequest(
        config: ApiConfig,
        prompt: String,
        history: List<Pair<String, String>>
    ): Request {
        val endpoint = if (config.endpoint.isNotBlank()) config.endpoint else "https://api.mistral.ai/v1/chat/completions"
        val messages = mutableListOf<Map<String, String>>()
        messages.add(mapOf("role" to "system", "content" to "You are Fast AI, an ultra-fast, intelligent, polite, and loyal AI assistant."))

        for ((sender, text) in history) {
            val role = if (sender.equals("USER", ignoreCase = true)) "user" else "assistant"
            messages.add(mapOf("role" to role, "content" to text))
        }
        messages.add(mapOf("role" to "user", "content" to prompt))

        val bodyJson = JsonObject().apply {
            addProperty("model", if (config.modelName.isNotBlank()) config.modelName else "mistral-large-latest")
            add("messages", gson.toJsonTree(messages))
            addProperty("temperature", 0.7)
        }

        return Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer ${config.apiKey.trim()}")
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()
    }

    override fun parseResponse(responseBody: String): String {
        return try {
            val obj = gson.fromJson(responseBody, JsonObject::class.java)
            if (obj.has("error")) {
                val errorObj = obj.getAsJsonObject("error")
                val msg = if (errorObj.has("message")) errorObj.get("message")?.asString else errorObj.toString()
                return "Mistral Error: ${msg ?: "Unknown Mistral error"}"
            }
            val choices = obj.getAsJsonArray("choices")
            if (choices != null && choices.size() > 0) {
                val firstChoice = choices[0].asJsonObject
                val message = firstChoice.getAsJsonObject("message")
                message.get("content")?.asString?.trim() ?: "No content"
            } else {
                "Empty response from Mistral"
            }
        } catch (e: Exception) {
            "Failed to parse Mistral response: ${e.message}"
        }
    }

    override fun createTestRequest(config: ApiConfig): Request {
        return createChatRequest(config, "Say OK", emptyList())
    }
}
