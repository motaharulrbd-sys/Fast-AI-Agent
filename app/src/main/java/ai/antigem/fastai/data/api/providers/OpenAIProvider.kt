package ai.antigem.fastai.data.api.providers

import ai.antigem.fastai.data.api.AiProvider
import ai.antigem.fastai.data.model.ApiConfig
import com.google.gson.Gson
import com.google.gson.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class OpenAIProvider : AiProvider {
    override val providerName: String = "OpenAI"
    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override fun createChatRequest(
        config: ApiConfig,
        prompt: String,
        history: List<Pair<String, String>>
    ): Request {
        return createChatRequestWithVision(config, prompt, history, emptyList())
    }

    fun createChatRequestWithVision(
        config: ApiConfig,
        prompt: String,
        history: List<Pair<String, String>>,
        imagesBase64: List<String> = emptyList()
    ): Request = buildRequest(config, prompt, history, imagesBase64, stream = false)

    /** Streaming variant (SSE): reply text arrives token by token. */
    fun createStreamChatRequest(
        config: ApiConfig,
        prompt: String,
        history: List<Pair<String, String>>
    ): Request = buildRequest(config, prompt, history, emptyList(), stream = true)

    private fun buildRequest(
        config: ApiConfig,
        prompt: String,
        history: List<Pair<String, String>>,
        imagesBase64: List<String>,
        stream: Boolean
    ): Request {
        val endpoint = if (config.endpoint.isNotBlank()) config.endpoint else "https://api.openai.com/v1/chat/completions"
        val messages = mutableListOf<Map<String, Any>>()
        messages.add(mapOf("role" to "system", "content" to "You are Fast AI, an ultra-fast, intelligent, polite, and loyal AI assistant."))

        for ((sender, text) in history) {
            val role = if (sender.equals("USER", ignoreCase = true)) "user" else "assistant"
            messages.add(mapOf("role" to role, "content" to text))
        }

        val cleanImages = imagesBase64.filter { it.isNotBlank() }
        if (cleanImages.isEmpty()) {
            messages.add(mapOf("role" to "user", "content" to prompt))
        } else {
            // v2.5: up to 10 attached pictures in one message.
            val contentList = mutableListOf<Map<String, Any>>(
                mapOf("type" to "text", "text" to prompt)
            )
            cleanImages.forEach { imageBase64 ->
                val cleanBase64 = if (imageBase64.contains(",")) imageBase64.substringAfter(",") else imageBase64
                contentList.add(
                    mapOf(
                        "type" to "image_url",
                        "image_url" to mapOf("url" to "data:image/jpeg;base64,$cleanBase64")
                    )
                )
            }
            messages.add(mapOf("role" to "user", "content" to contentList))
        }

        val bodyJson = JsonObject().apply {
            addProperty("model", if (config.modelName.isNotBlank()) config.modelName else "gpt-4o")
            add("messages", gson.toJsonTree(messages))
            addProperty("temperature", 0.7)
            if (stream) addProperty("stream", true)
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
                val msg = errorObj.get("message")?.asString ?: "Unknown OpenAI error"
                // Keep the machine code (insufficient_quota,
                // rate_limit_exceeded, invalid_api_key…) — without it a
                // no-credit 429 looks exactly like a rate limit.
                val code = errorObj.get("code")?.takeIf { it.isJsonPrimitive }?.asString
                    ?: errorObj.get("type")?.takeIf { it.isJsonPrimitive }?.asString
                return if (code.isNullOrBlank()) "OpenAI Error: $msg"
                else "OpenAI Error [$code]: $msg"
            }
            val choices = obj.getAsJsonArray("choices")
            if (choices != null && choices.size() > 0) {
                val firstChoice = choices[0].asJsonObject
                val message = firstChoice.getAsJsonObject("message")
                message.get("content")?.asString?.trim() ?: "No response text received"
            } else {
                "Empty response from OpenAI"
            }
        } catch (e: Exception) {
            "Failed to parse OpenAI response: ${e.message}"
        }
    }

    override fun createTestRequest(config: ApiConfig): Request {
        return createChatRequest(config, "Say OK", emptyList())
    }
}
