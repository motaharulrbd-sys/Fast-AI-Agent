package ai.antigem.fastai.data.api.providers

import ai.antigem.fastai.data.api.AiProvider
import ai.antigem.fastai.data.model.ApiConfig
import com.google.gson.Gson
import com.google.gson.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class GroqProvider : AiProvider {
    override val providerName: String = "Groq"
    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override fun createChatRequest(
        config: ApiConfig,
        prompt: String,
        history: List<Pair<String, String>>
    ): Request = buildRequest(config, prompt, history, stream = false)

    /** Streaming variant (SSE): reply text arrives token by token. */
    fun createStreamChatRequest(
        config: ApiConfig,
        prompt: String,
        history: List<Pair<String, String>>
    ): Request = buildRequest(config, prompt, history, stream = true)

    private fun buildRequest(
        config: ApiConfig,
        prompt: String,
        history: List<Pair<String, String>>,
        stream: Boolean
    ): Request {
        val endpoint = if (config.endpoint.isNotBlank()) config.endpoint else "https://api.groq.com/openai/v1/chat/completions"
        val messages = mutableListOf<Map<String, String>>()
        messages.add(mapOf("role" to "system", "content" to "You are Fast AI, an ultra-fast, intelligent, polite, and loyal AI assistant."))

        for ((sender, text) in history) {
            val role = if (sender.equals("USER", ignoreCase = true)) "user" else "assistant"
            messages.add(mapOf("role" to role, "content" to text))
        }
        messages.add(mapOf("role" to "user", "content" to prompt))

        val bodyJson = JsonObject().apply {
            addProperty("model", sanitizeModel(config.modelName))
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
                val msg = errorObj.get("message")?.asString ?: "Unknown Groq error"
                val code = errorObj.get("code")?.takeIf { it.isJsonPrimitive }?.asString
                    ?: errorObj.get("type")?.takeIf { it.isJsonPrimitive }?.asString
                return if (code.isNullOrBlank()) "Groq Error: $msg"
                else "Groq Error [$code]: $msg"
            }
            val choices = obj.getAsJsonArray("choices")
            if (choices != null && choices.size() > 0) {
                val firstChoice = choices[0].asJsonObject
                val message = firstChoice.getAsJsonObject("message")
                message.get("content")?.asString?.trim() ?: "No content"
            } else {
                "Empty response from Groq"
            }
        } catch (e: Exception) {
            "Failed to parse Groq response: ${e.message}"
        }
    }

    companion object {
        // Groq shut down the Llama 3.1/3.3 models for free/developer tier
        // on 2026-08-16 (Enterprise-only now). Current production models:
        const val FAST_MODEL = "openai/gpt-oss-20b"
        const val STRONG_MODEL = "openai/gpt-oss-120b"

        /** Maps retired Groq model names to their supported replacements. */
        fun sanitizeModel(model: String): String = when (model.trim().lowercase()) {
            // Retired strong models -> gpt-oss-120b
            "llama-3.3-70b-versatile", "llama-3-70b-versatile", "llama3-70b-8192",
            "mixtral-8x7b-32768", "qwen3-32b", "qwen/qwen3-32b",
            "meta-llama/llama-4-maverick-17b-128e-instruct",
            "moonshotai/kimi-k2-instruct", "kimi-k2-instruct" -> STRONG_MODEL
            // Retired fast models -> gpt-oss-20b
            "llama-3.1-8b-instant", "llama-3-8b-instant", "llama3-8b-8192",
            "llama-3.1-8b", "meta-llama/llama-4-scout-17b-16e-instruct",
            "" -> FAST_MODEL
            else -> model
        }

        /** The other production model, for one automatic retry if a model
         *  is retired/unavailable on the key (model_not_found). */
        fun alternateModel(model: String): String? = when (sanitizeModel(model)) {
            FAST_MODEL -> STRONG_MODEL
            STRONG_MODEL -> FAST_MODEL
            else -> null
        }
    }

    override fun createTestRequest(config: ApiConfig): Request {
        return createChatRequest(config, "Say OK", emptyList())
    }
}
