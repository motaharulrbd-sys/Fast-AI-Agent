package ai.antigem.fastai.data.api

import com.google.gson.Gson
import com.google.gson.JsonObject

/**
 * Shared SSE parsing for OpenAI-compatible streaming endpoints (Groq,
 * OpenAI, and friends). Each `data:` line carries
 * `choices[0].delta.content`; anything else (error objects, role-only
 * deltas, keep-alives) yields "" so it can never leak into the reply.
 */
object OpenAiCompatStream {
    private val gson = Gson()

    /** Extracts the text delta from one SSE payload (without the `data:` prefix). */
    fun parseDelta(payload: String): String {
        val trimmed = payload.trim()
        if (trimmed.isEmpty() || trimmed == "[DONE]") return ""
        return try {
            val obj = gson.fromJson(trimmed, JsonObject::class.java) ?: return ""
            if (obj.has("error")) return ""
            val choices = obj.getAsJsonArray("choices") ?: return ""
            if (choices.size() == 0) return ""
            val first = choices[0].asJsonObject
            val delta = first.getAsJsonObject("delta")
                ?: first.getAsJsonObject("message")
                ?: return ""
            delta.get("content")?.takeIf { it.isJsonPrimitive }?.asString ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    /** True when an SSE payload is a provider error object. */
    fun isErrorPayload(payload: String): Boolean =
        payload.contains("\"error\"")
}
