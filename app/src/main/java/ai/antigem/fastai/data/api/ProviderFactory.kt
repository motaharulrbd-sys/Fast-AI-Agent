package ai.antigem.fastai.data.api

import ai.antigem.fastai.data.api.providers.AnthropicProvider
import ai.antigem.fastai.data.api.providers.CustomProvider
import ai.antigem.fastai.data.api.providers.DeepSeekProvider
import ai.antigem.fastai.data.api.providers.GeminiProvider
import ai.antigem.fastai.data.api.providers.GrokProvider
import ai.antigem.fastai.data.api.providers.GroqProvider
import ai.antigem.fastai.data.api.providers.MistralProvider
import ai.antigem.fastai.data.api.providers.OpenAIProvider
import ai.antigem.fastai.data.api.providers.OpenRouterProvider

object ProviderFactory {
    private val openAIProvider = OpenAIProvider()
    private val anthropicProvider = AnthropicProvider()
    private val geminiProvider = GeminiProvider()
    private val groqProvider = GroqProvider()
    private val grokProvider = GrokProvider()
    private val deepSeekProvider = DeepSeekProvider()
    private val openRouterProvider = OpenRouterProvider()
    private val mistralProvider = MistralProvider()
    private val customProvider = CustomProvider()

    fun getProvider(providerName: String): AiProvider {
        return when (providerName.trim().lowercase()) {
            "anthropic", "claude" -> anthropicProvider
            "gemini", "google" -> geminiProvider
            "groq" -> groqProvider
            "grok", "xai", "x.ai" -> grokProvider
            "deepseek" -> deepSeekProvider
            "openrouter", "open router" -> openRouterProvider
            "mistral" -> mistralProvider
            "custom", "openai-compatible", "openai compatible" -> customProvider
            else -> openAIProvider
        }
    }

    fun getAllProviders(): List<AiProvider> {
        return listOf(
            openAIProvider, anthropicProvider, geminiProvider, groqProvider,
            grokProvider, deepSeekProvider, openRouterProvider, mistralProvider,
            customProvider
        )
    }
}
