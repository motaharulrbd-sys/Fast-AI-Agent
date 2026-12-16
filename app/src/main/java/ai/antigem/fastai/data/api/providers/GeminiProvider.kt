package ai.antigem.fastai.data.api.providers

import ai.antigem.fastai.data.api.AiProvider
import ai.antigem.fastai.data.model.ApiConfig
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class GeminiProvider : AiProvider {
    override val providerName: String = "Gemini"
    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    companion object {
        const val DEFAULT_MODEL = "gemini-3.5-flash"

        /**
         * Maps retired / non-existent model names to a current working model.
         * Google retired the Gemini 1.5, 2.0 and 2.5 families for new API keys
         * (Sept–Dec 2026): those names now return HTTP 404 even though they are
         * still listed by the models endpoint, so any saved config that still
         * names one of them is transparently upgraded here.
         */
        fun sanitizeModel(model: String): String = when (model.trim().lowercase()) {
            "gemini-2.5-flash", "gemini-2.0-flash", "gemini-1.5-flash",
            "gemini-3-flash", "gemini-3.0-flash" -> DEFAULT_MODEL
            "gemini-2.5-pro", "gemini-1.5-pro", "gemini-2.0-pro" -> "gemini-3.8-flash"
            "gemini-2.5-flash-lite", "gemini-2.0-flash-lite", "gemini-1.5-flash-lite" -> "gemini-3.5-flash-lite"
            else -> model
        }
        val COMPATIBLE_MODELS = listOf(
            "gemini-3.5-flash",
            "gemini-3.8-flash",
            "gemini-3.5-flash-lite",
            "gemini-3.1-flash-lite"
        )
    }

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
    ): Request {
        val model = sanitizeModel(if (config.modelName.isNotBlank()) config.modelName.trim() else DEFAULT_MODEL)
        val key = config.apiKey.trim()
        val url = if (config.endpoint.isNotBlank() && config.endpoint.contains("generateContent")) {
            if (config.endpoint.contains("key=")) config.endpoint else "${config.endpoint}?key=$key"
        } else {
            "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$key"
        }

        val bodyJson = buildRequestBody(prompt, history, imagesBase64)

        return Request.Builder()
            .url(url)
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()
    }

    fun createStreamChatRequestWithVision(
        config: ApiConfig,
        prompt: String,
        history: List<Pair<String, String>>,
        imagesBase64: List<String> = emptyList()
    ): Request {
        val model = sanitizeModel(if (config.modelName.isNotBlank()) config.modelName.trim() else DEFAULT_MODEL)
        val key = config.apiKey.trim()
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:streamGenerateContent?alt=sse&key=$key"

        val bodyJson = buildRequestBody(prompt, history, imagesBase64)

        return Request.Builder()
            .url(url)
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()
    }

    fun createListModelsRequest(apiKey: String): Request {
        val key = apiKey.trim()
        return Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models?key=$key")
            .get()
            .build()
    }

    private fun buildRequestBody(
        prompt: String,
        history: List<Pair<String, String>>,
        imagesBase64: List<String>
    ): JsonObject {
        val contentsArray = JsonArray()

        // Multi-turn history with proper roles
        for ((sender, text) in history) {
            val role = if (sender.equals("USER", ignoreCase = true)) "user" else "model"
            val contentObj = JsonObject().apply {
                addProperty("role", role)
                val partsArray = JsonArray().apply {
                    add(JsonObject().apply { addProperty("text", text) })
                }
                add("parts", partsArray)
            }
            contentsArray.add(contentObj)
        }

        // Current message with optional vision
        val currentContent = JsonObject().apply {
            addProperty("role", "user")
            val partsArray = JsonArray()
            // v2.5: up to 10 attached pictures in one message.
            imagesBase64.filter { it.isNotBlank() }.forEach { imageBase64 ->
                val clean = if (imageBase64.contains(",")) imageBase64.substringAfter(",") else imageBase64
                val inlineDataObj = JsonObject().apply {
                    addProperty("mimeType", "image/jpeg")
                    addProperty("data", clean)
                }
                partsArray.add(JsonObject().apply { add("inlineData", inlineDataObj) })
            }
            partsArray.add(JsonObject().apply { addProperty("text", prompt) })
            add("parts", partsArray)
        }
        contentsArray.add(currentContent)

        // System Instruction for bilingual English and Bengali (বাংলা) support and markdown code block formatting
        val systemInstruction = JsonObject().apply {
            val parts = JsonArray().apply {
                add(JsonObject().apply {
                    addProperty(
                        "text",
                        "You are Fast AI, an advanced, high-speed AI assistant. " +
                                "You seamlessly support both English and Bengali (বাংলা) with native fluency. " +
                                "Always answer accurately and thoughtfully. " +
                                "Format code and technical responses in syntax-highlighted Markdown code blocks. " +
                                "When the user writes in Bengali, reply naturally and politely in standard Bengali."
                    )
                })
            }
            add("parts", parts)
        }

        val generationConfig = JsonObject().apply {
            addProperty("temperature", 0.7)
            addProperty("topP", 0.95)
            addProperty("maxOutputTokens", 4096)
        }

        return JsonObject().apply {
            add("contents", contentsArray)
            add("system_instruction", systemInstruction)
            add("generationConfig", generationConfig)
        }
    }

    override fun parseResponse(responseBody: String): String {
        return try {
            val obj = gson.fromJson(responseBody, JsonObject::class.java)
            if (obj.has("error")) {
                val errorObj = obj.getAsJsonObject("error")
                val code = errorObj.get("code")?.asInt ?: 0
                val msg = errorObj.get("message")?.asString ?: "Unknown Gemini error"
                val status = errorObj.get("status")?.asString ?: ""

                return when {
                    code == 404 || msg.contains("not found", ignoreCase = true) -> {
                        "Gemini Notice (Model Availability): The selected model was not found on this API key's v1beta endpoint. Google has retired the Gemini 1.5 / 2.0 / 2.5 models for new API keys.\n\n" +
                                "💡 Available official compatible models:\n" +
                                "• gemini-3.5-flash\n" +
                                "• gemini-3.8-flash\n" +
                                "• gemini-3.5-flash-lite\n" +
                                "• gemini-3.1-flash-lite\n\n" +
                                "Please select 'gemini-3.5-flash' in API Management."
                    }
                    code == 429 || msg.contains("quota", ignoreCase = true) || msg.contains("ResourceExhausted", ignoreCase = true) -> {
                        "Gemini Error (Rate Limit / Quota Exceeded): $msg. Please wait a moment or review your Google AI Studio quota."
                    }
                    code == 400 || code == 403 || msg.contains("API key not valid", ignoreCase = true) -> {
                        "Gemini Error (Invalid API Key): $msg. Verify your key at https://aistudio.google.com/app/apikey"
                    }
                    else -> "Gemini Error ($code - $status): $msg"
                }
            }

            val candidates = obj.getAsJsonArray("candidates")
            if (candidates != null && candidates.size() > 0) {
                val firstCandidate = candidates[0].asJsonObject
                val content = firstCandidate.getAsJsonObject("content")
                if (content != null) {
                    val parts = content.getAsJsonArray("parts")
                    if (parts != null && parts.size() > 0) {
                        val stringBuilder = StringBuilder()
                        for (i in 0 until parts.size()) {
                            val partText = parts[i].asJsonObject.get("text")?.asString
                            if (!partText.isNullOrEmpty()) {
                                stringBuilder.append(partText)
                            }
                        }
                        if (stringBuilder.isNotEmpty()) {
                            return stringBuilder.toString().trim()
                        }
                    }
                }
            }
            "Empty response from Gemini."
        } catch (e: Exception) {
            "Failed to parse Gemini response: ${e.message}"
        }
    }

    fun parseSseChunk(chunk: String): String {
        return try {
            val lines = chunk.lines()
            val textBuilder = StringBuilder()
            for (line in lines) {
                if (line.startsWith("data: ")) {
                    val jsonStr = line.removePrefix("data: ").trim()
                    if (jsonStr.isNotBlank() && jsonStr != "[DONE]") {
                        val parsed = parseResponse(jsonStr)
                        if (!parsed.startsWith("Gemini Error") && !parsed.startsWith("Gemini Notice") && parsed != "Empty response from Gemini.") {
                            textBuilder.append(parsed)
                        }
                    }
                }
            }
            textBuilder.toString()
        } catch (_: Exception) {
            ""
        }
    }

    override fun createTestRequest(config: ApiConfig): Request {
        return createChatRequest(config, "Reply with OK", emptyList())
    }
}
