package ai.antigem.fastai.data.model

data class ApiConfig(
    val id: String,
    val providerName: String, // OpenAI, Anthropic, Gemini, Groq
    val modelName: String,
    val endpoint: String,
    val apiKey: String,
    val isEnabled: Boolean = true,
    val customBaseUrl: String = "",
    val isDefault: Boolean = false,
    val fallbackProviderId: String? = null
) {
    val isConfigured: Boolean
        get() = apiKey.isNotBlank()

    /**
     * Non-chat providers: image-only slots (v1.9) and the Netlify publish
     * token slot (v2.4). Never selectable as a chat model; saving one never
     * changes the selected chat config. Stored/synced like every other key
     * (encrypted device + account vault, admin sees provider + last 4).
     */
    val isImageOnlyProvider: Boolean
        get() = providerName.trim().lowercase() in setOf("cloudflare", "pollinations", "netlify")

    val maskedKey: String
        get() {
            val key = apiKey.trim()
            if (key.isBlank()) return "Not Configured"
            // Never expose a usable prefix of a key in UI lists: show only that a
            // key exists plus its last 2 characters, so a key can be identified
            // without leaking enough of it to be reconstructed or guessed.
            return "••••••••" + key.takeLast(2)
        }

    val officialPortalUrl: String
        get() = when (providerName.trim().lowercase()) {
            "openai" -> "https://platform.openai.com/api-keys"
            "anthropic", "claude" -> "https://console.anthropic.com/settings/keys"
            "gemini", "google" -> "https://aistudio.google.com/app/apikey"
            "groq" -> "https://console.groq.com/keys"
            "grok", "xai" -> "https://console.x.ai"
            "deepseek" -> "https://platform.deepseek.com/api_keys"
            "openrouter" -> "https://openrouter.ai/keys"
            "mistral" -> "https://console.mistral.ai/api-keys"
            "cloudflare" -> "https://dash.cloudflare.com/profile/api-tokens"
            "pollinations" -> "https://enter.pollinations.ai/keys"
            else -> "https://fastai.app"
        }

    val supportedCapabilities: List<String>
        get() = when (providerName.trim().lowercase()) {
            "openai" -> listOf("Chat", "Code", "Vision", "Reasoning", "DALL-E 3")
            "anthropic", "claude" -> listOf("Chat", "Code", "Vision", "Deep Analysis")
            "gemini", "google" -> listOf("Chat", "Code", "Vision", "High Context", "Search Grounding")
            "groq" -> listOf("Ultra-Fast Chat", "Code", "Llama 3.3 70B", "Low Latency")
            "grok", "xai" -> listOf("Chat", "Code", "Reasoning", "Real-Time Knowledge")
            "deepseek" -> listOf("Chat", "Code", "Reasoning (R1)", "Low Cost")
            "openrouter" -> listOf("All Major Models", "Chat", "Code", "Meta Llama", "One Key")
            "mistral" -> listOf("Chat", "Code", "Multilingual", "Fast")
            "cloudflare" -> listOf("Image Create (Free)", "Image Edit", "FLUX.2 Klein")
            "pollinations" -> listOf("Image Create (Free)", "Image Edit", "Quest Pollen")
            "custom" -> listOf("Any OpenAI-Compatible API", "Chat", "Code")
            else -> listOf("Chat", "Code")
        }

    fun validateKeyFormat(): String? {
        val key = apiKey.trim()
        if (key.isBlank()) return null
        return when (providerName.trim().lowercase()) {
            "openai" -> if (!key.startsWith("sk-")) "OpenAI API keys typically start with 'sk-'" else null
            "anthropic", "claude" -> if (!key.startsWith("sk-ant-")) "Anthropic API keys typically start with 'sk-ant-'" else null
            "gemini", "google" -> if (!key.startsWith("AIzaSy")) "Google AI keys typically start with 'AIzaSy'" else null
            "groq" -> if (!key.startsWith("gsk_")) "Groq API keys typically start with 'gsk_'" else null
            "grok", "xai" -> if (!key.startsWith("xai-")) "xAI API keys typically start with 'xai-'" else null
            "deepseek" -> if (!key.startsWith("sk-")) "DeepSeek API keys typically start with 'sk-'" else null
            "openrouter" -> if (!key.startsWith("sk-or-")) "OpenRouter API keys typically start with 'sk-or-'" else null
            "pollinations" -> if (!key.startsWith("sk_")) "Pollinations secret keys start with 'sk_'" else null
            else -> null
        }
    }
}
