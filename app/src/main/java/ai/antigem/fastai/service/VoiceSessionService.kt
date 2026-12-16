package ai.antigem.fastai.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import ai.antigem.R
import ai.antigem.fastai.data.character.Characters
import ai.antigem.fastai.data.local.AppSettings
import ai.antigem.fastai.data.local.SecureStorage
import ai.antigem.fastai.data.phone.PhoneCommandParser
import ai.antigem.fastai.data.phone.PhoneController
import ai.antigem.fastai.data.repository.ChatRepository
import ai.antigem.fastai.data.voice.GeminiLiveClient
import ai.antigem.fastai.data.voice.LiveAudioEngine
import ai.antigem.fastai.data.voice.TtsState
import ai.antigem.fastai.data.voice.VoiceManager
import ai.antigem.fastai.data.voice.VoiceSessionState
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

/**
 * Foreground service that owns a hands-free voice conversation:
 * listen (STT) → ask the user's selected AI provider → speak the reply (TTS)
 * → listen again, until stopped. Because the session lives in a foreground
 * service (microphone type), it keeps running while the app is minimised —
 * the floating avatar overlay ([AvatarOverlayService]) is shown on top of
 * other apps during that time.
 *
 * All visible state is mirrored into [VoiceSessionState] so the in-app
 * avatar and the overlay render the same thing.
 */
class VoiceSessionService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var voiceManager: VoiceManager
    private lateinit var repository: ChatRepository
    private lateinit var secureStorage: SecureStorage

    private var sessionJob: Job? = null
    private var conversationId: String? = null
    private var initFailed = false
    private var processing = false
    private var wasListening = false
    private var wasSpeaking = false
    private var lastHandledText = ""
    private var consecutiveErrors = 0
    private var stopAfterSpeech = false

    // --- Gemini Live (v1.8) ---
    private var liveClient: GeminiLiveClient? = null
    private var liveAudio: LiveAudioEngine? = null
    private var liveMode = false
    private var liveModelIndex = 0
    private var liveCharacterId: String? = null
    private var liveGreetOnSetup = false
    private var fallbackStarted = false
    private val liveInputTranscript = StringBuilder()
    private val liveOutputTranscript = StringBuilder()
    private var liveLastUserTurn = ""
    private var liveSkipNextModelSave = false
    private var liveUserTurnHandled = false

    // --- Screen share (v2.1) ---
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureJob: Job? = null
    @Volatile private var latestFrameJpeg: ByteArray? = null
    @Volatile private var latestFrameAtMs: Long = 0L

    private fun startListeningIfNotMuted() {
        if (!VoiceSessionState.isMuted.value) {
            voiceManager.startListening(secureStorage.getSpeechLanguage())
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        // Defensive init: this service is started with startForegroundService,
        // so ANY exception escaping onCreate/onStartCommand kills the whole
        // app process (the user sees the app vanish back to the launcher).
        // If a collaborator cannot be built on this device, mark the init as
        // failed and let onStartCommand stop the service quietly instead.
        try {
            AppSettings.init(applicationContext)
            voiceManager = VoiceManager(applicationContext)
            repository = ChatRepository(applicationContext)
            secureStorage = SecureStorage(applicationContext)
            // If TTS is not ready/failed, speak() is a no-op and no utterance
            // callback will ever arrive — without this fallback the session
            // would sit in `processing` forever. Skip the spoken reply and
            // resume the loop instead.
            voiceManager.onSpeakSkipped = {
                if (VoiceSessionState.isSessionActive.value) {
                    if (stopAfterSpeech) {
                        stopSession()
                        stopSelf()
                    } else {
                        processing = false
                        VoiceSessionState.setStatus("Listening…")
                        updateNotification("Listening…")
                        startListeningIfNotMuted()
                    }
                }
            }
            createNotificationChannel()
        } catch (_: Exception) {
            initFailed = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SCREEN_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                @Suppress("DEPRECATION")
                val data = intent.getParcelableExtra<Intent>(EXTRA_RESULT_DATA)
                if (data != null && VoiceSessionState.isSessionActive.value) {
                    startScreenCapture(resultCode, data)
                } else {
                    VoiceSessionState.setAssistantCaption(
                        "স্ক্রিন শেয়ার শুরু হয়নি — আগে লাইভ ভয়েস চালু করে আবার চেষ্টা করো।"
                    )
                }
                return START_NOT_STICKY
            }
            ACTION_MUTE -> {
                val muted = intent.getBooleanExtra(EXTRA_MUTED, false)
                VoiceSessionState.setMuted(muted)
                if (muted) {
                    runCatching { voiceManager.stopListening() }
                    VoiceSessionState.setStatus("Muted")
                } else if (VoiceSessionState.isSessionActive.value && !liveMode) {
                    VoiceSessionState.setStatus("Listening…")
                    startListeningIfNotMuted()
                }
                return START_NOT_STICKY
            }
            ACTION_SCREEN_STOP -> {
                stopScreenCapture()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                stopSession()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                if (!enterForeground()) {
                    // Foreground entry failed — most commonly because the
                    // microphone permission is not held at this instant:
                    // on Android 14+ (targetSdk 34+) startForeground with
                    // the microphone type throws a SecurityException in
                    // that case, and an uncaught exception here crashes
                    // the entire app back to the launcher. Stop quietly
                    // and let the user retry from the chat screen instead.
                    VoiceSessionState.setSessionActive(false)
                    VoiceSessionState.setStatus("Microphone permission is required for voice chat.")
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (!VoiceSessionState.isSessionActive.value) {
                    beginSession()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun beginSession() {
        VoiceSessionState.setSessionActive(true)
        VoiceSessionState.setUserCaption("")
        VoiceSessionState.setAssistantCaption("")
        VoiceSessionState.setStatus("Listening…")
        lastHandledText = ""
        consecutiveErrors = 0
        processing = false
        liveModelIndex = 0
        fallbackStarted = false
        VoiceSessionState.setLiveNote("")

        // Floating avatar overlay (only if the user granted draw-over-apps).
        if (Settings.canDrawOverlays(this)) {
            try {
                startService(Intent(this, AvatarOverlayService::class.java))
            } catch (_: Exception) {}
        }

        sessionJob = scope.launch {
            // Ensure a conversation exists for this voice session.
            try {
                val uid = try {
                    FirebaseAuth.getInstance().currentUser?.uid
                } catch (_: Exception) {
                    null
                } ?: "local_user"
                conversationId = repository.createConversation(
                    title = "Voice Chat",
                    userId = uid
                ).id
            } catch (_: Exception) {
                conversationId = null
            }

            launch { observeCharacterSwitches() }
            val geminiKey = secureStorage.getProviderConfig("Gemini")?.apiKey?.trim().orEmpty()
            if (geminiKey.isNotBlank()) {
                // Real-time Gemini Live voice (smooth, interruptible).
                // Greeting is spoken ONLY by the Live voice after connect;
                // caption shows it while connecting. No phone-TTS at all.
                VoiceSessionState.setAssistantCaption(AppSettings.activeCharacter().welcome)
                startGeminiLive(geminiKey, greet = true)
            } else {
                VoiceSessionState.setLiveNote(
                    "⚠ Gemini key বসানো নেই — সাধারণ ভয়েস মোডে চলছে। " +
                        "স্মুথ লাইভ ভয়েসের জন্য Settings → API Keys-এ Gemini key বসাও।"
                )
                startFallbackLoop()
            }
        }
    }


    /** Fallback STT/TTS loop (no Gemini key, or Live unavailable). */
    private fun startFallbackLoop() {
        if (fallbackStarted || !VoiceSessionState.isSessionActive.value) return
        fallbackStarted = true
        liveMode = false
        VoiceSessionState.setGeminiLive(false)
        scope.launch {
            launch { observeListening() }
            launch { observeFinalResults() }
            launch { observeRecognitionErrors() }
            launch { observeSpeaking() }
            launch { observeCaptions() }
            startListeningIfNotMuted()
        }
    }

    /**
     * Character switched from the UI (selection screen / Settings) while a
     * Live session runs: reopen Gemini Live with the new character's voice
     * and personality and let it greet — no re-tap needed. Switches made
     * by voice command land here too (the parser path sets AppSettings).
     */
    private suspend fun observeCharacterSwitches() {
        AppSettings.activeCharacterId.collect { id ->
            if (!VoiceSessionState.isSessionActive.value || !liveMode) return@collect
            val normalized = Characters.byId(id).id
            if (normalized != liveCharacterId) {
                val key = secureStorage.getProviderConfig("Gemini")?.apiKey?.trim().orEmpty()
                if (key.isNotBlank()) {
                    liveModelIndex = 0
                    startGeminiLive(key, greet = true)
                }
            }
        }
    }

    private fun liveSystemInstruction(): String {
        val character = AppSettings.activeCharacter()
        return character.personality +
            " You are in a LIVE VOICE conversation inside the FAST AI app. " +
            "Reply in short, natural spoken sentences (1-3), mainly in Bengali " +
            "mixed with simple English, no markdown, no lists, no emoji. " +
            "The app itself executes phone commands (opening apps, calling " +
            "another character by name, going home): if the user gives such a " +
            "command, stay silent and let the app handle it. " +
            "If the user shares their screen, you receive live screen frames: " +
            "look at what is on the screen, explain the problem you see and " +
            "guide the user step by step in Bengali."
    }

    private fun startGeminiLive(apiKey: String, greet: Boolean) {
        // Old phone-TTS voice must never overlap Live: flush its queue.
        try { voiceManager.stopSpeaking() } catch (_: Exception) {}
        liveUserTurnHandled = false
        // Tear down any previous Live attempt (model fallback / switch).
        try { liveClient?.close() } catch (_: Exception) {}
        try { liveAudio?.release() } catch (_: Exception) {}
        liveMode = true
        liveGreetOnSetup = greet
        liveCharacterId = AppSettings.activeCharacter().id
        liveInputTranscript.clear()
        liveOutputTranscript.clear()
        VoiceSessionState.setStatus("Gemini Live সংযোগ হচ্ছে…")
        VoiceSessionState.setLiveNote("Gemini Live সংযোগ হচ্ছে…")
        updateNotification("Gemini Live connecting…")

        val audio = LiveAudioEngine(
            scope = scope,
            onMicChunk = { chunk -> if (!VoiceSessionState.isMuted.value) liveClient?.sendAudio(chunk) },
            onPlaybackActiveChanged = { active ->
                VoiceSessionState.setSpeaking(active)
                if (active) updateNotification("Speaking…")
                else if (liveMode) updateNotification("Listening…")
            },
            // v2.5: loudspeaker playback + volume boost + lip-sync level.
            onPlaybackLevel = { level -> VoiceSessionState.setPlaybackLevel(level) },
            appContext = applicationContext
        )
        liveAudio = audio

        val client = GeminiLiveClient(apiKey, object : GeminiLiveClient.Listener {
            override fun onSetupComplete() {
                scope.launch {
                    if (!VoiceSessionState.isSessionActive.value || !liveMode) return@launch
                    VoiceSessionState.setGeminiLive(true)
                    VoiceSessionState.setListening(true)
                    VoiceSessionState.setLiveNote(
                        "🟢 Gemini Live connected — স্মুথ রিয়েল-টাইম ভয়েস চলছে।"
                    )
                    VoiceSessionState.setStatus("Listening…")
                    updateNotification("Listening…")
                    audio.startPlayback()
                    if (!audio.startCapture()) {
                        liveFailed("Microphone could not start for Gemini Live.")
                        return@launch
                    }
                    if (liveGreetOnSetup) {
                        liveGreetOnSetup = false
                        val character = AppSettings.activeCharacter()
                        liveSkipNextModelSave = true
                        liveClient?.sendTextTurn(
                            "You have just arrived after being called by name. " +
                                "Greet the user warmly in character, saying: \"${character.welcome}\""
                        )
                    }
                }
            }

            override fun onAudio(pcm24k: ByteArray) {
                audio.enqueueAudio(pcm24k)
            }

            override fun onInputTranscript(text: String, finished: Boolean) {
                scope.launch {
                    if (!liveMode) return@launch
                    if (text.isNotEmpty()) {
                        // New user turn after a completed model turn: the
                        // accumulator was reset on turnComplete, so append.
                        liveInputTranscript.append(text)
                        VoiceSessionState.setUserCaption(liveInputTranscript.toString().trim())
                    }
                    if (finished) {
                        val turn = liveInputTranscript.toString().trim()
                        if (turn.isNotBlank() && !liveUserTurnHandled) {
                            liveUserTurnHandled = true
                            handleLiveUserTurn(turn)
                        }
                    }
                }
            }

            override fun onOutputTranscript(text: String, finished: Boolean) {
                scope.launch {
                    if (!liveMode) return@launch
                    if (text.isNotEmpty()) {
                        liveOutputTranscript.append(text)
                        VoiceSessionState.setAssistantCaption(
                            liveOutputTranscript.toString().trim()
                        )
                    }
                }
            }

            override fun onInterrupted() {
                audio.flushPlayback()
                VoiceSessionState.setSpeaking(false)
            }

            override fun onTurnComplete() {
                scope.launch {
                    if (!liveMode) return@launch
                    // The inputTranscription "finished" flag does not
                    // arrive on every Live model. If it never came, run
                    // the local command parser NOW on the accumulated
                    // user transcript — otherwise phone commands spoken
                    // in Live ("YouTube open করো") never execute.
                    val pendingTurn = liveInputTranscript.toString().trim()
                    if (pendingTurn.isNotBlank() && !liveUserTurnHandled) {
                        liveUserTurnHandled = true
                        handleLiveUserTurn(pendingTurn)
                    }
                    liveUserTurnHandled = false
                    val userText = liveLastUserTurn
                    val aiText = liveOutputTranscript.toString().trim()
                    if (aiText.isNotBlank()) {
                        VoiceSessionState.setLastResponse(aiText)
                    }
                    if (!liveSkipNextModelSave && userText.isNotBlank() && aiText.isNotBlank()) {
                        conversationId?.let { convId ->
                            try {
                                repository.addLocalExchange(
                                    convId, userText, aiText, providerName = "Gemini Live"
                                )
                            } catch (_: Exception) {}
                        }
                    }
                    liveSkipNextModelSave = false
                    liveLastUserTurn = ""
                    liveInputTranscript.clear()
                    liveOutputTranscript.clear()
                    VoiceSessionState.setStatus("Listening…")
                }
            }

            override fun onError(message: String, beforeSetup: Boolean, retryable: Boolean) {
                scope.launch {
                    if (!VoiceSessionState.isSessionActive.value || !liveMode) return@launch
                    if (beforeSetup && retryable &&
                        liveModelIndex < GeminiLiveClient.MODELS.lastIndex
                    ) {
                        // Retired/unavailable model name: try the next one.
                        liveModelIndex++
                        startGeminiLive(apiKey, greet = liveGreetOnSetup)
                    } else {
                        liveFailed(message)
                    }
                }
            }

            override fun onClosed() {
                scope.launch {
                    if (!VoiceSessionState.isSessionActive.value || !liveMode) return@launch
                    liveFailed("Gemini Live সংযোগ বন্ধ হয়ে গেছে।")
                }
            }
        })
        liveClient = client
        val model = GeminiLiveClient.MODELS[liveModelIndex.coerceIn(0, GeminiLiveClient.MODELS.lastIndex)]
        client.connect(
            model = model,
            voiceName = Characters.liveVoiceNameFor(liveCharacterId),
            systemInstruction = liveSystemInstruction()
        )
    }

    /** Live unavailable: explain in Bengali and continue on STT/TTS. */
    private fun liveFailed(reason: String) {
        try { liveClient?.close() } catch (_: Exception) {}
        try { liveAudio?.release() } catch (_: Exception) {}
        liveClient = null
        liveAudio = null
        liveMode = false
        VoiceSessionState.setGeminiLive(false)
        VoiceSessionState.setSpeaking(false)
        val note = "⚠ Gemini Live চালু হয়নি — সাধারণ ভয়েস মোডে চলছে। $reason"
        VoiceSessionState.setLiveNote(note)
        VoiceSessionState.setAssistantCaption(note)
        VoiceSessionState.setStatus("Listening…")
        updateNotification("Listening…")
        startFallbackLoop()
    }

    /**
     * A finished user turn in Live mode: phone/character commands run
     * locally exactly like the fallback path; normal conversation is left
     * to Gemini (audio already streaming) and only recorded here.
     */
    private suspend fun handleLiveUserTurn(text: String) {
        liveLastUserTurn = text
        val command = PhoneCommandParser.parse(text)
        if (command == null) return
        val execution = PhoneController(applicationContext).execute(command)
        val switchId = execution.switchCharacterId
        if (switchId != null) {
            // Observer reopens Live with the new voice + greeting.
            liveSkipNextModelSave = true
            conversationId?.let { convId ->
                try {
                    repository.addLocalExchange(
                        convId, text,
                        Characters.byId(switchId).welcome,
                        providerName = Characters.byId(switchId).nameEn
                    )
                } catch (_: Exception) {}
            }
            AppSettings.setActiveCharacterId(switchId)
        } else {
            liveSkipNextModelSave = true
            conversationId?.let { convId ->
                try {
                    repository.addLocalExchange(convId, text, execution.message)
                } catch (_: Exception) {}
            }
            // Let the character confirm in its own Live voice.
            liveClient?.sendTextTurn(
                "[The app just executed the user's phone command. Result: " +
                    "${execution.message} Briefly confirm this to the user " +
                    "in Bengali, in character, one short sentence.]"
            )
        }
        liveLastUserTurn = ""
    }

    /** Mirror the listening flag into session state + notification. */
    private suspend fun observeListening() {
        voiceManager.isListening.collectLatest { listening ->
            VoiceSessionState.setListening(listening)
            if (listening) {
                wasListening = true
                updateNotification("Listening…")
            } else {
                wasListening = false
            }
        }
    }

    /**
     * FINAL STT results → act. This replaces the old isListening-edge
     * trigger, which fired at end-of-speech on a truncated partial and
     * then dropped the real final transcript — live commands like
     * "জিমিকে ডাকো" / "YouTube open করো" therefore never executed and
     * fell through to a slow AI round-trip instead.
     *
     * Every candidate STT heard is tried against the local command
     * parser first; only if none is a command does the best candidate
     * go to the AI.
     */
    private suspend fun observeFinalResults() {
        voiceManager.finalResults.collect { candidates ->
            if (!VoiceSessionState.isSessionActive.value || processing) return@collect
            val best = candidates.firstOrNull()?.trim().orEmpty()
            if (best.isBlank()) return@collect
            consecutiveErrors = 0
            lastHandledText = best
            val commandCandidate = candidates.firstOrNull {
                PhoneCommandParser.parse(it.trim()) != null
            }
            processUserText((commandCandidate ?: best).trim())
        }
    }

    /** Recognition failed → listen again; give up after repeated failures. */
    private suspend fun observeRecognitionErrors() {
        voiceManager.recognitionErrors.collect { error ->
            if (!VoiceSessionState.isSessionActive.value || processing) return@collect
            consecutiveErrors++
            if (consecutiveErrors >= MAX_CONSECUTIVE_ERRORS) {
                VoiceSessionState.setStatus("Voice error: $error")
                stopSession()
                stopSelf()
                return@collect
            }
            delay(250)
            if (VoiceSessionState.isSessionActive.value && !processing) {
                startListeningIfNotMuted()
            }
        }
    }

    /**
     * Live user caption: partial recognition results stream into
     * [VoiceSessionState.userCaption] so the Live Voice panel shows the
     * words as they are spoken. Blank resets (a fresh listen) keep the
     * last caption on screen until new words arrive.
     */
    private suspend fun observeCaptions() {
        voiceManager.recognizedText.collectLatest { partial ->
            if (VoiceSessionState.isSessionActive.value && partial.isNotBlank()) {
                VoiceSessionState.setUserCaption(partial.trim())
            }
        }
    }

    /** TTS finished → resume listening (or stop, if a stop was queued). */
    private suspend fun observeSpeaking() {
        voiceManager.ttsState.collectLatest { state ->
            val speaking = state == TtsState.PLAYING
            VoiceSessionState.setSpeaking(speaking)
            if (speaking) {
                wasSpeaking = true
                updateNotification("Speaking…")
            } else if (wasSpeaking) {
                wasSpeaking = false
                if (!VoiceSessionState.isSessionActive.value) return@collectLatest
                if (stopAfterSpeech) {
                    stopSession()
                    stopSelf()
                    return@collectLatest
                }
                processing = false
                delay(180)
                if (VoiceSessionState.isSessionActive.value) {
                    VoiceSessionState.setStatus("Listening…")
                    startListeningIfNotMuted()
                }
            }
        }
    }

    /** Back to listening after a caption-only turn (no TTS to wait for). */
    private fun resumeListening() {
        processing = false
        if (VoiceSessionState.isSessionActive.value && !liveMode) {
            VoiceSessionState.setStatus("Listening…")
            updateNotification("Listening…")
            startListeningIfNotMuted()
        }
    }

    private suspend fun processUserText(text: String) {
        processing = true
        VoiceSessionState.setUserCaption(text)
        VoiceSessionState.setAssistantCaption("")
        VoiceSessionState.setStatus("Thinking…")
        updateNotification("Thinking…")

        // Phone control first: a clear command ("ফেসবুকে ঢুকো", "বের হও",
        // "ইউটিউবে গান সার্চ দাও", …) runs locally and instantly — it works
        // even without an API key. The confirmation is spoken, and the
        // session keeps listening afterwards (observeSpeaking resumes it).
        val command = PhoneCommandParser.parse(text)
        if (command != null) {
            VoiceSessionState.setStatus("কাজ করছি…")
            updateNotification("কাজ করছি…")
            val execution = PhoneController(applicationContext).execute(command)
            val switchId = execution.switchCharacterId
            if (switchId != null) {
                // Call a character mid-session: switch WITHOUT
                // disconnecting — same session, same conversation/context.
                // The panel crossfades to the new character (entrance
                // replays via the switch counter) and the welcome is
                // spoken in the new character's voice; observeSpeaking
                // then resumes listening as usual.
                AppSettings.setActiveCharacterId(switchId)
                val character = Characters.byId(AppSettings.currentActiveCharacterId)
                val aiText = if (execution.message.isBlank() ||
                    execution.message == character.welcome
                ) {
                    character.welcome
                } else {
                    "${execution.message}\n\n${character.welcome}"
                }
                conversationId?.let { convId ->
                    try {
                        repository.addLocalExchange(
                            convId, text, aiText, providerName = character.nameEn
                        )
                    } catch (_: Exception) {}
                }
                VoiceSessionState.setLastResponse(character.welcome)
                VoiceSessionState.setAssistantCaption(character.welcome)
                resumeListening()
            } else {
                val reply = execution.message
                conversationId?.let { convId ->
                    try {
                        repository.addLocalExchange(convId, text, reply)
                    } catch (_: Exception) {}
                }
                VoiceSessionState.setLastResponse(reply)
                VoiceSessionState.setAssistantCaption(reply)
                resumeListening()
            }
            return
        }

        val config = secureStorage.getSelectedConfig()
        val hasAnyKey = config?.apiKey?.isNotBlank() == true ||
            listOf("Groq", "OpenAI", "Gemini").any {
                secureStorage.getProviderConfig(it)?.apiKey?.isNotBlank() == true
            }
        if (config == null || !hasAnyKey) {
            // Silent Bengali caption only — no old TTS voice. Phone
            // commands above already ran locally without any key, and
            // listening continues so the next command still works.
            VoiceSessionState.setStatus("Settings → API Keys-এ key বসাও।")
            VoiceSessionState.setAssistantCaption(
                "কথা বলার জন্য Settings-এর API Keys-এ Gemini বা Groq key বসাও। " +
                    "ফোনের কমান্ড (অ্যাপ খোলা, সার্চ) key ছাড়াই চলবে।"
            )
            resumeListening()
            return
        }
        val convId = conversationId
        if (convId == null) {
            VoiceSessionState.setAssistantCaption("দুঃখিত ভাই, কথোপকথন শুরু করতে পারলাম না।")
            resumeListening()
            return
        }

        // The active character's personality system prompt is injected
        // into this request inside ChatRepository, and VoiceManager speaks
        // the reply with the active character's voice/pitch/rate — so a
        // mid-session character switch changes both from the next turn on.
        // Screen share fallback: attach the latest screen frame so a
        // vision-capable key (Gemini/OpenAI) can see the user's problem.
        val screenFrame = if (VoiceSessionState.isScreenSharing.value &&
            System.currentTimeMillis() - latestFrameAtMs < 6_000L
        ) {
            latestFrameJpeg?.let {
                android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP)
            }
        } else {
            null
        }
        val result = repository.sendMessage(
            config = config,
            prompt = if (screenFrame != null) {
                "[User is sharing their phone screen; the attached image is " +
                    "their current screen. Look at it and answer about what " +
                    "is shown.]\n$text"
            } else {
                text
            },
            conversationId = convId,
            attachedImagesBase64 = listOfNotNull(screenFrame),
            // Live voice: short spoken replies, smaller history — the
            // answer generates and starts speaking much sooner. Web
            // search stays off in voice (enableWebSearch defaults false).
            voiceMode = true
        )
        result.onSuccess { message ->
            // Caption only: smooth voice comes from Gemini Live; the
            // old phone-TTS voice is not used in voice sessions.
            VoiceSessionState.setLastResponse(message.content)
            VoiceSessionState.setAssistantCaption(message.content)
            resumeListening()
        }.onFailure {
            VoiceSessionState.setAssistantCaption("দুঃখিত ভাই, সমস্যা হয়েছে। আবার বলো।")
            resumeListening()
        }
    }

    private fun stopSession() {
        stopScreenCapture()
        try { liveClient?.close() } catch (_: Exception) {}
        try { liveAudio?.release() } catch (_: Exception) {}
        liveClient = null
        liveAudio = null
        liveMode = false
        fallbackStarted = false
        liveModelIndex = 0
        try {
            voiceManager.stopListening()
            voiceManager.stopSpeaking()
        } catch (_: Exception) {}
        sessionJob?.cancel()
        sessionJob = null
        processing = false
        stopAfterSpeech = false
        VoiceSessionState.setSessionActive(false)
        VoiceSessionState.setStatus("")
        try {
            stopService(Intent(this, AvatarOverlayService::class.java))
        } catch (_: Exception) {}
    }

    /**
     * v2.1 screen share: capture the user's screen (MediaProjection,
     * permission granted by the system dialog in ChatScreen) at ~1
     * frame/sec, JPEG-compressed. Frames go to Gemini Live as realtime
     * video input when Live is connected; in fallback mode the latest
     * frame is attached to the next voice turn as a vision image.
     * Honest Bengali errors, never silent.
     */
    private fun startScreenCapture(resultCode: Int, data: Intent) {
        stopScreenCapture()
        try {
            // Android 14+: the foreground service must declare the
            // mediaProjection type before the projection is used.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this, NOTIFICATION_ID,
                    buildNotification("Screen sharing…"),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            }
            val manager = getSystemService(MediaProjectionManager::class.java)
            val projection = manager?.getMediaProjection(resultCode, data)
            if (projection == null) {
                VoiceSessionState.setAssistantCaption(
                    "স্ক্রিন শেয়ার চালু হয়নি — অনুমতি পাওয়া যায়নি। আবার চেষ্টা করো।"
                )
                return
            }
            mediaProjection = projection
            projection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    scope.launch { stopScreenCapture() }
                }
            }, null)

            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            (getSystemService(WindowManager::class.java))?.defaultDisplay
                ?.getRealMetrics(metrics)
            val srcW = if (metrics.widthPixels > 0) metrics.widthPixels else 720
            val srcH = if (metrics.heightPixels > 0) metrics.heightPixels else 1280
            val targetW = 720
            val targetH = (srcH.toFloat() * targetW / srcW).toInt().coerceIn(360, 1600)
            val reader = ImageReader.newInstance(targetW, targetH, PixelFormat.RGBA_8888, 2)
            imageReader = reader
            val thread = HandlerThread("fastai-screen").apply { start() }
            captureThread = thread
            virtualDisplay = projection.createVirtualDisplay(
                "FastAI-ScreenShare", targetW, targetH, metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface, null, Handler(thread.looper)
            )
            VoiceSessionState.setScreenSharing(true)
            VoiceSessionState.setAssistantCaption(
                if (liveMode) {
                    "🖥 স্ক্রিন শেয়ার চলছে — আমি তোমার স্ক্রিন দেখতে পাচ্ছি। " +
                        "সমস্যাটা দেখিয়ে বলো, আমি বুঝিয়ে দিচ্ছি।"
                } else {
                    "🖥 স্ক্রিন শেয়ার চলছে — প্রশ্ন বললেই স্ক্রিনের ছবি দেখে উত্তর দেব " +
                        "(Gemini/OpenAI vision key লাগবে)।"
                }
            )
            updateNotification("Screen sharing…")
            captureJob = scope.launch(Dispatchers.IO) {
                while (VoiceSessionState.isScreenSharing.value) {
                    try {
                        val image = reader.acquireLatestImage()
                        if (image != null) {
                            val jpeg = imageToJpeg(image, targetW, targetH)
                            image.close()
                            if (jpeg != null) {
                                latestFrameJpeg = jpeg
                                latestFrameAtMs = System.currentTimeMillis()
                                if (liveMode) {
                                    liveClient?.sendVideoFrame(jpeg)
                                }
                            }
                        }
                    } catch (_: Exception) {
                        // A dropped frame must never kill the session.
                    }
                    delay(1000L)
                }
            }
        } catch (e: Exception) {
            stopScreenCapture()
            VoiceSessionState.setAssistantCaption(
                "স্ক্রিন শেয়ার চালু হয়নি (${e.message ?: "error"})। " +
                    "আবার চেষ্টা করো, বা Settings-এ অনুমতি চেক করো।"
            )
        }
    }

    private fun imageToJpeg(
        image: android.media.Image, width: Int, height: Int
    ): ByteArray? {
        return try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * width
            val bitmap = Bitmap.createBitmap(
                width + rowPadding / pixelStride, height, Bitmap.Config.ARGB_8888
            )
            bitmap.copyPixelsFromBuffer(buffer)
            val cropped = if (rowPadding == 0) bitmap
            else Bitmap.createBitmap(bitmap, 0, 0, width, height)
            val out = ByteArrayOutputStream()
            cropped.compress(Bitmap.CompressFormat.JPEG, 60, out)
            if (cropped !== bitmap) cropped.recycle()
            bitmap.recycle()
            out.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    private fun stopScreenCapture() {
        val wasSharing = VoiceSessionState.isScreenSharing.value
        VoiceSessionState.setScreenSharing(false)
        captureJob?.cancel()
        captureJob = null
        try { virtualDisplay?.release() } catch (_: Exception) {}
        virtualDisplay = null
        try { imageReader?.close() } catch (_: Exception) {}
        imageReader = null
        try { mediaProjection?.stop() } catch (_: Exception) {}
        mediaProjection = null
        try { captureThread?.quitSafely() } catch (_: Exception) {}
        captureThread = null
        latestFrameJpeg = null
        if (wasSharing && VoiceSessionState.isSessionActive.value) {
            VoiceSessionState.setAssistantCaption("স্ক্রিন শেয়ার বন্ধ করা হয়েছে।")
            updateNotification("Listening…")
        }
    }

    override fun onDestroy() {
        stopSession()
        try {
            voiceManager.release()
        } catch (_: Exception) {}
        scope.cancel()
        super.onDestroy()
    }

    // --- Notification plumbing ---

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Voice Chat Session",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Shown while a Fast AI voice chat is running" }
            manager?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(status: String): Notification {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val contentPending = launchIntent?.let {
            PendingIntent.getActivity(
                this, 0, it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        val stopIntent = Intent(this, VoiceSessionService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this, 1, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_fastai)
            .apply {
                ai.antigem.fastai.data.brand.BrandImages.logoBitmap(this@VoiceSessionService)
                    ?.let { setLargeIcon(it) }
            }
            .setContentTitle("Fast AI Voice Chat")
            .setContentText(status)
            .setOngoing(true)
            .setContentIntent(contentPending)
            .addAction(R.drawable.ic_voice, "Stop", stopPending)
            .build()
    }

    private fun updateNotification(status: String) {
        try {
            val manager = getSystemService(NotificationManager::class.java)
            manager?.notify(NOTIFICATION_ID, buildNotification(status))
        } catch (_: Exception) {}
    }

    /**
     * Enters the foreground without ever crashing the process; returns false
     * when the foreground state could not be reached (init failure, or the
     * microphone permission is not currently held — Android 14+ rejects a
     * microphone-type foreground start without RECORD_AUDIO with a
     * SecurityException), so the caller can stop the service quietly.
     */
    private fun enterForeground(): Boolean {
        if (initFailed) return false
        val hasMic = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) return false
        return try {
            startForegroundCompat(buildNotification("Listening…"))
            true
        } catch (_: Exception) {
            // Retry once with the manifest-declared foreground type (no
            // explicit type argument); if that fails too, give up quietly.
            try {
                startForeground(NOTIFICATION_ID, buildNotification("Listening…"))
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val ACTION_START = "ai.antigem.fastai.action.VOICE_START"
        const val ACTION_STOP = "ai.antigem.fastai.action.VOICE_STOP"
        const val ACTION_SCREEN_START = "ai.antigem.fastai.action.SCREEN_START"
        const val ACTION_SCREEN_STOP = "ai.antigem.fastai.action.SCREEN_STOP"
        const val ACTION_MUTE = "ai.antigem.fastai.action.VOICE_MUTE"
        const val EXTRA_MUTED = "muted"
        private const val EXTRA_RESULT_CODE = "screen_result_code"
        private const val EXTRA_RESULT_DATA = "screen_result_data"
        private const val CHANNEL_ID = "voice_session"
        private const val NOTIFICATION_ID = 4201
        private const val MAX_CONSECUTIVE_ERRORS = 5

        fun start(context: Context) {
            val intent = Intent(context, VoiceSessionService::class.java).apply {
                action = ACTION_START
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                // startForegroundService throws (e.g.
                // ForegroundServiceStartNotAllowedException) when the app is
                // momentarily not in an eligible state — for example while
                // returning from the system overlay-permission Settings
                // screen on some OEM ROMs. Swallow it: the session simply
                // does not start and the user can tap Voice again, instead
                // of the whole app crashing to the launcher.
            }
        }

        /** Starts screen share; [data] is the MediaProjection consent result. */
        fun startScreenShare(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, VoiceSessionService::class.java).apply {
                action = ACTION_SCREEN_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {}
        }

        fun stopScreenShare(context: Context) {
            val intent = Intent(context, VoiceSessionService::class.java).apply {
                action = ACTION_SCREEN_STOP
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {}
        }

        fun setMuted(context: Context, muted: Boolean) {
            VoiceSessionState.setMuted(muted)
            val intent = Intent(context, VoiceSessionService::class.java).apply {
                action = ACTION_MUTE
                putExtra(EXTRA_MUTED, muted)
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {}
        }

        fun stop(context: Context) {
            val intent = Intent(context, VoiceSessionService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {}
        }
    }
}
