package ai.antigem.fastai.data.model

data class ChatMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val sender: MessageSender,
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val providerName: String? = null,
    val modelName: String? = null,
    /** Domain names of web-search sources for this reply (display only). */
    val sourceDomains: List<String> = emptyList(),
    /** Local file path of an in-chat generated/edited image (v2.0). */
    val imagePath: String? = null
)

enum class MessageSender {
    USER, AI
}
