package ai.antigem.fastai.data.voice

import android.util.Base64
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.TimeUnit

/**
 * Gemini Live API client (BidiGenerateContent over WebSocket).
 *
 * Protocol summary:
 * - Connect to wss://generativelanguage.googleapis.com/ws/
 *   google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent
 *   with `?key=<user's Gemini key>` (BYOK, key stays on-device).
 * - First message is `setup`: model, AUDIO response modality, the
 *   character's prebuilt voice, personality as system instruction, and
 *   input/output transcription so the UI can show live captions and the
 *   local phone-command parser can act on what the user said.
 * - Microphone audio streams up as `realtimeInput` PCM16 16 kHz chunks;
 *   model audio streams back as inlineData PCM16 24 kHz.
 * - `serverContent.interrupted` means the user barged in: playback must
 *   flush immediately.
 *
 * Model fallback: [MODELS] is tried in order by the caller — if setup is
 * rejected/closed before `setupComplete`, the caller retries the next
 * model, so a retired preview name never bricks Live Voice.
 */
class GeminiLiveClient(
    private val apiKey: String,
    private val listener: Listener
) {
    interface Listener {
        fun onSetupComplete()
        /** Model audio chunk, PCM16 mono 24 kHz. */
        fun onAudio(pcm24k: ByteArray)
        /** What the user said (streaming transcript; [finished] at turn end). */
        fun onInputTranscript(text: String, finished: Boolean)
        /** What the model is saying (streaming transcript). */
        fun onOutputTranscript(text: String, finished: Boolean)
        /** User interrupted the model — flush playback now. */
        fun onInterrupted()
        fun onTurnComplete()
        /**
         * Connection failed/closed. [beforeSetup] = never became usable.
         * [retryable] = another model might work; false for key problems
         * (invalid / no free tier / quota), where retrying models only
         * wastes time before the same failure.
         */
        fun onError(message: String, beforeSetup: Boolean, retryable: Boolean)
        fun onClosed()
    }

    private val gson = Gson()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // streaming socket: no read timeout
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    @Volatile private var webSocket: WebSocket? = null
    @Volatile private var setupComplete = false
    @Volatile private var closedByUs = false
    @Volatile private var setupTimer: java.util.Timer? = null

    private fun cancelSetupTimer() {
        try { setupTimer?.cancel() } catch (_: Exception) {}
        setupTimer = null
    }

    val isSetupComplete: Boolean get() = setupComplete

    fun connect(model: String, voiceName: String, systemInstruction: String) {
        closedByUs = false
        setupComplete = false
        cancelSetupTimer()
        // Setup watchdog: if the server accepts the socket but never
        // answers setupComplete (bad model, silent rejection), fail over
        // to the next model / fallback instead of hanging forever on
        // "connecting" with a dead microphone.
        setupTimer = java.util.Timer().apply {
            schedule(object : java.util.TimerTask() {
                override fun run() {
                    if (!closedByUs && !setupComplete) {
                        try { webSocket?.close(1000, "setup timeout") } catch (_: Exception) {}
                        listener.onError(
                            "Gemini Live সাড়া দেয়নি (timeout)।",
                            beforeSetup = true, retryable = true
                        )
                    }
                }
            }, SETUP_TIMEOUT_MS)
        }
        val url = "wss://generativelanguage.googleapis.com/ws/" +
            "google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent" +
            "?key=${apiKey.trim()}"
        val request = Request.Builder().url(url).build()
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                ws.send(buildSetupMessage(model, voiceName, systemInstruction))
            }

            override fun onMessage(ws: WebSocket, text: String) {
                handleMessage(text)
            }

            override fun onMessage(ws: WebSocket, bytes: ByteString) {
                handleMessage(bytes.utf8())
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                if (closedByUs) return
                cancelSetupTimer()
                val code = response?.code
                val detail = when {
                    code == 403 -> "Gemini key-এর প্রজেক্টে free tier নেই (403)। " +
                        "Google AI Studio-তে নতুন প্রজেক্ট বানিয়ে নতুন ফ্রি key নাও, " +
                        "তারপর Settings → API Keys-এ বসাও।"
                    code == 401 || code == 400 ->
                        "Gemini key-টা ঠিক নেই (HTTP $code)। Settings → API Keys-এ key আবার বসাও।"
                    code == 429 ->
                        "Gemini key-এর ফ্রি লিমিট শেষ (429)। কিছুক্ষণ পরে আবার চেষ্টা করো, " +
                        "বা নতুন প্রজেক্টে আরেকটা ফ্রি key বানাও।"
                    code != null -> "Gemini Live সংযোগ হয়নি (HTTP $code)।"
                    else -> "Gemini Live সংযোগ হয়নি — ইন্টারনেট চেক করো। (${t.message ?: "network error"})"
                }
                // Key/quota failures will fail identically on every model.
                val retryable = code == null || code >= 500
                listener.onError(detail, beforeSetup = !setupComplete, retryable = retryable)
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                if (closedByUs) return
                cancelSetupTimer()
                if (!setupComplete) {
                    val lower = reason.lowercase()
                    val keyProblem = lower.contains("api key") ||
                        lower.contains("permission") || lower.contains("403") ||
                        lower.contains("free tier") || lower.contains("quota")
                    listener.onError(
                        if (keyProblem) {
                            "Gemini key দিয়ে Live চালু হয়নি। AI Studio-তে নতুন প্রজেক্টে " +
                                "নতুন ফ্রি key বানিয়ে Settings → API Keys-এ বসাও। ($code $reason)"
                        } else {
                            "Gemini Live setup হয়নি ($code $reason)।"
                        },
                        beforeSetup = true,
                        retryable = !keyProblem
                    )
                } else {
                    listener.onClosed()
                }
            }
        })
    }

    private fun buildSetupMessage(model: String, voiceName: String, systemInstruction: String): String {
        val setup = JsonObject().apply {
            addProperty("model", "models/$model")
            add("generationConfig", JsonObject().apply {
                add("responseModalities", JsonArray().apply { add("AUDIO") })
                add("speechConfig", JsonObject().apply {
                    add("voiceConfig", JsonObject().apply {
                        add("prebuiltVoiceConfig", JsonObject().apply {
                            addProperty("voiceName", voiceName)
                        })
                    })
                })
            })
            add("systemInstruction", JsonObject().apply {
                add("parts", JsonArray().apply {
                    add(JsonObject().apply { addProperty("text", systemInstruction) })
                })
            })
            // Live captions + local command parsing on the user transcript.
            add("inputAudioTranscription", JsonObject())
            add("outputAudioTranscription", JsonObject())
        }
        return JsonObject().apply { add("setup", setup) }.toString()
    }

    private fun handleMessage(text: String) {
        val root = try {
            gson.fromJson(text, JsonObject::class.java) ?: return
        } catch (_: Exception) {
            return
        }
        if (root.has("setupComplete")) {
            setupComplete = true
            cancelSetupTimer()
            listener.onSetupComplete()
            return
        }
        val serverContent = root.getAsJsonObject("serverContent") ?: return

        if (serverContent.get("interrupted")?.asBoolean == true) {
            listener.onInterrupted()
        }

        serverContent.getAsJsonObject("inputTranscription")?.let { t ->
            val txt = t.get("text")?.asString.orEmpty()
            val finished = t.get("finished")?.asBoolean ?: false
            if (txt.isNotEmpty() || finished) listener.onInputTranscript(txt, finished)
        }
        serverContent.getAsJsonObject("outputTranscription")?.let { t ->
            val txt = t.get("text")?.asString.orEmpty()
            val finished = t.get("finished")?.asBoolean ?: false
            if (txt.isNotEmpty() || finished) listener.onOutputTranscript(txt, finished)
        }

        val parts = serverContent.getAsJsonObject("modelTurn")
            ?.getAsJsonArray("parts")
        if (parts != null) {
            for (part in parts) {
                val inline = part.asJsonObject.getAsJsonObject("inlineData") ?: continue
                val data = inline.get("data")?.asString ?: continue
                try {
                    listener.onAudio(Base64.decode(data, Base64.DEFAULT))
                } catch (_: Exception) {
                    // Skip a corrupt chunk rather than killing the session.
                }
            }
        }

        if (serverContent.get("turnComplete")?.asBoolean == true) {
            listener.onTurnComplete()
        }
    }

    /** Streams one microphone chunk: PCM16 mono 16 kHz. */
    fun sendAudio(pcm16k: ByteArray) {
        val ws = webSocket ?: return
        if (!setupComplete) return
        // Current Live protocol: realtimeInput.audio (a single Blob).
        // The old realtimeInput.mediaChunks frame is DEPRECATED and
        // Gemini 3.1+/3.8 models close the socket on it
        // ("realtime_input.media_chunks is deprecated") — that silently
        // killed Live right after setup in v1.8 and dropped the session
        // back to the old STT/TTS voice.
        val msg = JsonObject().apply {
            add("realtimeInput", JsonObject().apply {
                add("audio", JsonObject().apply {
                    addProperty("mimeType", "audio/pcm;rate=16000")
                    addProperty("data", Base64.encodeToString(pcm16k, Base64.NO_WRAP))
                })
            })
        }
        ws.send(msg.toString())
    }

    /**
     * Streams one screen-share frame (JPEG) as realtime video input, so
     * the character can see the user's screen and answer about the
     * problem shown on it (v2.1). Sent ~1 frame/sec by the service.
     */
    fun sendVideoFrame(jpeg: ByteArray) {
        val ws = webSocket ?: return
        if (!setupComplete) return
        val msg = JsonObject().apply {
            add("realtimeInput", JsonObject().apply {
                add("video", JsonObject().apply {
                    addProperty("mimeType", "image/jpeg")
                    addProperty("data", Base64.encodeToString(jpeg, Base64.NO_WRAP))
                })
            })
        }
        ws.send(msg.toString())
    }

    /**
     * Sends a text turn (welcome greeting after a character switch, or a
     * phone-command confirmation for the model to speak in character).
     */
    fun sendTextTurn(text: String) {
        val ws = webSocket ?: return
        if (!setupComplete) return
        val msg = JsonObject().apply {
            add("clientContent", JsonObject().apply {
                add("turns", JsonArray().apply {
                    add(JsonObject().apply {
                        addProperty("role", "user")
                        add("parts", JsonArray().apply {
                            add(JsonObject().apply { addProperty("text", text) })
                        })
                    })
                })
                addProperty("turnComplete", true)
            })
        }
        ws.send(msg.toString())
    }

    fun close() {
        closedByUs = true
        setupComplete = false
        cancelSetupTimer()
        try {
            webSocket?.close(1000, "session ended")
        } catch (_: Exception) {}
        webSocket = null
    }

    companion object {
        /**
         * Live models tried in order. `gemini-3.8-live` is the current
         * recommended native-audio model; the older preview names keep
         * working for keys/projects that don't have it yet.
         */
        val MODELS = listOf(
            "gemini-3.8-live",
            "gemini-3.1-flash-live-preview",
            "gemini-2.5-flash-native-audio-latest",
            "gemini-2.5-flash-native-audio-preview-12-2025"
        )

        private const val SETUP_TIMEOUT_MS = 12_000L
    }
}
