package ai.antigem.fastai.data.api

import ai.antigem.fastai.data.model.ApiConfig
import okhttp3.Request

interface AiProvider {
    val providerName: String
    fun createChatRequest(config: ApiConfig, prompt: String, history: List<Pair<String, String>> = emptyList()): Request
    fun parseResponse(responseBody: String): String
    fun createTestRequest(config: ApiConfig): Request
}
