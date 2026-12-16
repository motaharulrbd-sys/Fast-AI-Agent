package ai.antigem.fastai.data.api.providers

import ai.antigem.fastai.data.api.AiProvider
import ai.antigem.fastai.data.model.ApiConfig
import com.google.gson.Gson
import com.google.gson.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class AnthropicProvider : AiProvider {
    override val providerName: String = "Anthropic"
    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override fun createChatRequest(
        config: ApiConfig,
        prompt: String,
        history: List<Pair<String, String>>
    ): Request {
        val endpoint = if (config.endpoint.isNotBlank()) config.endpoint else "https://api.anthropic.com/v1/messages"
        val messages = mutableListOf<Map<String, String>>()
        
        for ((sender, text) in history) {
            val role = if (sender.equals("USER", ignoreCase = true)) "user" else "assistant"
            messages.add(mapOf("role" to role, "content" to text))
        }
        messages.add(mapOf("role" to "user", "content" to prompt))

        val bodyJson = JsonObject().apply {
            addProperty("model", sanitizeModel(config.modelName))
            addProperty("max_tokens", 1024)
            addProperty("system", "You are Fast AI, an ultra-fast, intelligent, polite, and loyal AI assistant.")
            add("messages", gson.toJsonTree(messages))
        }

        return Request.Builder()
            .url(endpoint)
            .addHeader("x-api-key", config.apiKey.trim())
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()
    }

    override fun parseResponse(responseBody: String): String {
        return try {
            val obj = gson.fromJson(responseBody, JsonObject::class.java)
            if (obj.has("error")) {
                val errorObj = obj.getAsJsonObject("error")
                val msg = errorObj.get("message")?.asString ?: "Unknown Anthropic error"
                return "Anthropic Error: $msg"
            }
            val contentArray = obj.getAsJsonArray("content")
            if (contentArray != null && contentArray.size() > 0) {
                val first = contentArray[0].asJsonObject
                first.get("text")?.asString?.trim() ?: "No text content received"
            } else {
                "Empty response from Anthropic"
            }
        } catch (e: Exception) {
            "Failed to parse Anthropic response: ${e.message}"
        }
    }

    companion object {
        /** Maps retired Anthropic model names to supported replacements. */
        fun sanitizeModel(model: String): String = when (model.trim().lowercase()) {
            "claude-3-5-sonnet-20241022", "claude-3-5-sonnet-latest", "claude-3-sonnet-20240229" -> "claude-sonnet-4-5"
            "claude-3-5-haiku-20241022" -> "claude-haiku-4-5"
            "" -> "claude-sonnet-4-5"
            else -> model
        }
    }

    override fun createTestRequest(config: ApiConfig): Request {
        return createChatRequest(config, "Say OK", emptyList())
    }
}
