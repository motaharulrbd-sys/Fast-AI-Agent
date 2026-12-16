package ai.antigem.fastai.data.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import ai.antigem.fastai.data.character.CharacterDef
import ai.antigem.fastai.data.character.Characters
import ai.antigem.fastai.data.local.AppSettings
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class TtsState {
    IDLE, PLAYING, PAUSED
}

/** Max characters per spoken chunk — see [VoiceManager.splitForSpeech]. */
private const val MAX_CHUNK_CHARS = 200

/** Max characters in the FIRST spoken chunk, so speech starts fast. */
private const val FIRST_CHUNK_CHARS = 90

class VoiceManager(private val context: Context) : TextToSpeech.OnInitListener {

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var isTtsInitialized = false

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _recognizedText = MutableStateFlow("")
    val recognizedText: StateFlow<String> = _recognizedText.asStateFlow()

    private val _speechError = MutableStateFlow<String?>(null)
    val speechError: StateFlow<String?> = _speechError.asStateFlow()

    /**
     * FINAL recognition results, one event per utterance: the recogniser's
     * candidate list, best first. This is the only safe trigger for acting
     * on speech — [isListening] flips false at end-of-speech, BEFORE the
     * final result arrives, so keying work off it processes a truncated
     * partial ("জিমিকে") and drops the real transcript ("জিমিকে ডাকো").
     * That bug made live-voice commands silently fail. Candidates let the
     * caller try command parsing on each alternative STT heard.
     */
    private val _finalResults = MutableSharedFlow<List<String>>(extraBufferCapacity = 4)
    val finalResults: SharedFlow<List<String>> = _finalResults.asSharedFlow()

    /** Recognition errors, one event per failed utterance. */
    private val _recognitionErrors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val recognitionErrors: SharedFlow<String> = _recognitionErrors.asSharedFlow()

    private val _ttsState = MutableStateFlow(TtsState.IDLE)
    val ttsState: StateFlow<TtsState> = _ttsState.asStateFlow()

    private var activeUtteranceId: String? = null

    // Chunked-speech bookkeeping: a reply is spoken as a queue of sentence
    // chunks (see splitForSpeech). Only the FINAL chunk's onDone ends the
    // speaking state; an error on any chunk of the group aborts the group.
    private var activeGroupIds: Set<String> = emptySet()
    private var finalUtteranceId: String? = null

    // The TTS language is only re-set when it actually changes: assigning
    // `language` resets the engine's synthesis pipeline, and doing it on
    // every speak() call made playback start harshly.
    private var lastLocale: Locale? = null

    /**
     * Invoked when [speak] is called but TTS is not ready (engine still
     * initialising, init failed, or no TTS engine on the device). Callers
     * that wait for an utterance to finish (the voice session loop) use this
     * to un-block themselves instead of waiting forever.
     */
    var onSpeakSkipped: (() -> Unit)? = null

    // A welcome line asked for before the engine finished initialising
    // (character select/switch creates a short-lived VoiceManager): held
    // here and spoken from onInit instead of being dropped.
    private var pendingWelcome: String? = null

    /** Short-lived welcome speakers shut their engine down when done. */
    private var releaseAfterSpeech = false

    /** True once the TTS engine has initialised successfully. */
    val isTtsReady: Boolean
        get() = isTtsInitialized && textToSpeech != null

    init {
        AppSettings.init(context)
        try {
            textToSpeech = TextToSpeech(context.applicationContext, this)
        } catch (_: Exception) {}
    }

    // --- Character voice configuration -------------------------------------
    // The active character (Settings / Character Selection / voice command)
    // drives the spoken voice: an explicit per-character voice picked by
    // the user wins; otherwise a device voice whose name marks it as
    // female/male (matching the character) is chosen. Either way the
    // character's own pitch/rate are applied, so Zimi, Black Boy,
    // Dr. Jhatka and Ali Bhai each sound distinct.
    private var appliedVoiceKey: String? = null

    private fun applyVoiceConfig() {
        val tts = textToSpeech ?: return
        if (!isTtsInitialized) return
        val character = Characters.byId(AppSettings.currentActiveCharacterId)
        val storedName = AppSettings.voiceNameForCharacter(character.id)
        val key = "${character.id}|${storedName.orEmpty()}|${character.pitch}|${character.rate}"
        if (key == appliedVoiceKey) return
        appliedVoiceKey = key
        try {
            val voices = runCatching { tts.voices }.getOrNull().orEmpty()
            val chosen: Voice? =
                storedName?.let { name -> voices.firstOrNull { it.name == name } }
                    ?: pickGenderedVoice(voices, character.femaleVoice)
            if (chosen != null) {
                tts.voice = chosen
            }
            tts.setPitch(character.pitch)
            tts.setSpeechRate(character.rate)
        } catch (_: Exception) {
            // Voice/pitch are best-effort: a broken engine must never break speech.
            runCatching {
                tts.setPitch(character.pitch)
                tts.setSpeechRate(character.rate)
            }
        }
    }

    companion object {
        /** Gender hinted by a TTS voice name ("…#female_1…", "…-male"): true = female. */
        fun genderOfVoice(voice: Voice): Boolean? {
            val name = voice.name.lowercase()
            return when {
                name.contains("female") -> true
                name.contains("male") -> false
                else -> null
            }
        }

        /** Device voices matching the wanted gender, best (Bengali, then English) first. */
        fun pickGenderedVoice(voices: Set<Voice>, female: Boolean): Voice? {
            val matching = voices.filter { genderOfVoice(it) == female }
            if (matching.isEmpty()) return null
            // Prefer Bengali, then English voices — the app speaks both.
            return matching.sortedWith(
                compareByDescending<Voice> {
                    when (it.locale?.language) {
                        "bn" -> 2
                        "en" -> 1
                        else -> 0
                    }
                }
            ).first()
        }

        /**
         * Speaks [character]'s welcome dialogue in that character's voice.
         * The caller sets the character active first (AppSettings), so the
         * voice configuration resolves to this character. Uses a
         * short-lived engine that queues the line until TTS init finishes
         * and shuts itself down afterwards — safe to call from any screen
         * that does not own a VoiceManager.
         */
        fun speakWelcome(context: Context, character: CharacterDef) {
            AppSettings.init(context)
            val manager = VoiceManager(context.applicationContext)
            manager.releaseAfterSpeech = true
            manager.speak(
                character.welcome,
                utteranceId = "welcome_${character.id}_${System.currentTimeMillis()}",
                queueIfNotReady = true
            )
        }
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            // Engine failed: a queued welcome will never play.
            if (pendingWelcome != null) {
                pendingWelcome = null
                onSpeakSkipped?.invoke()
                if (releaseAfterSpeech) release()
            }
            return
        }
        if (status == TextToSpeech.SUCCESS) {
            isTtsInitialized = true
            // v2.5 volume fix (fallback voice): speak on the loudspeaker
            // media stream explicitly, never the quiet earpiece/call
            // stream — the user could barely hear the live voice.
            try {
                textToSpeech?.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
            } catch (_: Exception) {}
            applyVoiceConfig()
            textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _ttsState.value = TtsState.PLAYING
                }

                override fun onDone(utteranceId: String?) {
                    // With chunked speech only the FINAL chunk ends the
                    // speaking state — an intermediate chunk finishing just
                    // means the engine rolls on to the next queued chunk.
                    if (finalUtteranceId == null || utteranceId == finalUtteranceId) {
                        _ttsState.value = TtsState.IDLE
                        activeUtteranceId = null
                        activeGroupIds = emptySet()
                        finalUtteranceId = null
                        if (releaseAfterSpeech) release()
                    }
                }

                override fun onError(utteranceId: String?) {
                    // An error on any chunk of the active group aborts the
                    // whole group: the remaining queued chunks would play
                    // with a hole in the middle, and waiting for the final
                    // chunk's callback could stall the session forever.
                    if (utteranceId != null && utteranceId in activeGroupIds) {
                        try {
                            textToSpeech?.stop()
                        } catch (_: Exception) {}
                        _ttsState.value = TtsState.IDLE
                        activeUtteranceId = null
                        activeGroupIds = emptySet()
                        finalUtteranceId = null
                    } else if (activeGroupIds.isEmpty()) {
                        _ttsState.value = TtsState.IDLE
                        activeUtteranceId = null
                    }
                    if (releaseAfterSpeech && _ttsState.value == TtsState.IDLE) release()
                }
            })
            pendingWelcome?.let { welcome ->
                pendingWelcome = null
                speak(welcome, utteranceId = "welcome_queued_${System.currentTimeMillis()}")
            }
        }
    }

    /**
     * The recogniser is created ONCE and reused across utterances.
     * Destroying + recreating it every turn (the old behaviour) added a
     * noticeable dead pause before each listen and provoked
     * ERROR_RECOGNIZER_BUSY on modest phones.
     */
    private fun recognizer(): SpeechRecognizer? {
        speechRecognizer?.let { return it }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return null
        val created = try {
            SpeechRecognizer.createSpeechRecognizer(context)
        } catch (_: Exception) {
            null
        } ?: return null
        created.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _isListening.value = true
            }

            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}

            // End-of-speech is NOT the result: the final transcript arrives
            // in onResults a moment later. _isListening stays true until
            // then — flipping it here was the bug that made the voice
            // session act on truncated partials and drop final results.
            override fun onEndOfSpeech() {}

            override fun onError(error: Int) {
                _isListening.value = false
                val errorMsg = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                    SpeechRecognizer.ERROR_CLIENT -> "Client side error"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
                    SpeechRecognizer.ERROR_NETWORK -> "Network error"
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout"
                    SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognition service busy"
                    SpeechRecognizer.ERROR_SERVER -> "Server error"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected"
                    else -> "Speech recognition error: $error"
                }
                _speechError.value = errorMsg
                _recognitionErrors.tryEmit(errorMsg)
            }

            override fun onResults(results: Bundle?) {
                _isListening.value = false
                val matches = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.map { it.trim() }
                    ?.filter { it.isNotBlank() }
                    ?.distinct()
                    .orEmpty()
                if (matches.isNotEmpty()) {
                    _recognizedText.value = matches[0]
                    _finalResults.tryEmit(matches)
                } else {
                    _recognitionErrors.tryEmit("No speech recognized")
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (!matches.isNullOrEmpty()) {
                    _recognizedText.value = matches[0]
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        speechRecognizer = created
        return created
    }

    fun startListening(languageCode: String = "bn-BD") {
        val recognizer = recognizer()
        if (recognizer == null) {
            _speechError.value = "Speech recognition is not available on this device."
            _recognitionErrors.tryEmit("Speech recognition is not available on this device.")
            return
        }

        _recognizedText.value = ""
        _speechError.value = null

        try {
            // Cancel any in-flight utterance first; the instance is reused.
            try {
                recognizer.cancel()
            } catch (_: Exception) {}
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageCode)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                // Several candidates: the caller can command-parse each
                // alternative STT heard, not just its best guess.
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 4)
                // Shorter end-of-speech silence than the recogniser default
                // (~1.5-2s of dead air after every sentence): final results
                // land much sooner, which is most of the felt slowness.
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 800L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 550L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 300L)
            }
            recognizer.startListening(intent)
        } catch (e: Exception) {
            _speechError.value = "Failed to start speech recognizer: ${e.message}"
            _isListening.value = false
            _recognitionErrors.tryEmit("Failed to start speech recognizer")
        }
    }

    fun stopListening() {
        try {
            speechRecognizer?.cancel()
        } catch (_: Exception) {}
        _isListening.value = false
    }

    fun speak(
        text: String,
        utteranceId: String = "utt_${System.currentTimeMillis()}",
        queueIfNotReady: Boolean = false
    ) {
        val tts = textToSpeech
        if (!isTtsInitialized || tts == null) {
            if (queueIfNotReady && tts != null) {
                // Engine still initialising: hold the line for onInit.
                pendingWelcome = text
                return
            }
            // TTS unavailable: no utterance will ever start or finish, so
            // notify the caller to skip the speaking step instead of stalling.
            onSpeakSkipped?.invoke()
            if (releaseAfterSpeech) release()
            return
        }

        stopSpeaking()
        activeUtteranceId = utteranceId

        // The character (and its voice) may have changed in Settings since
        // the engine initialised — re-apply (cheap; no-ops when unchanged).
        applyVoiceConfig()

        // Detect language — but only re-assign it when it changes, because
        // setting `language` resets the engine's synthesis pipeline.
        val isBengali = text.any { it.code in 0x0980..0x09FF }
        val locale = if (isBengali) Locale("bn", "BD") else Locale.US
        if (locale != lastLocale) {
            tts.language = locale
            lastLocale = locale
        }

        // Strip code blocks, markdown and emoji for clean, fast speech
        // (the engine otherwise reads emoji names aloud, slowly).
        val clean = text.replace(Regex("```[\\s\\S]*?```"), "Code snippet omitted.")
            .replace(Regex("[#*_~`]"), "")
            .replace(
                Regex("[\\u2600-\\u27BF\\uD83C-\\uDBFF\\uDC00-\\uDFFF\\uFE0F]"),
                ""
            )
            .replace(Regex("[ \\t]+"), " ")
            .trim()

        // Speak the reply as a QUEUE of sentence chunks instead of one giant
        // utterance. A single very long utterance makes the on-device engine
        // stutter and break up (synthesis buffer underruns on modest phones);
        // queued sentence chunks let the engine synthesise ahead while the
        // previous chunk is still playing, so playback flows smoothly.
        val chunks = splitForSpeech(clean)
        if (chunks.isEmpty()) {
            activeUtteranceId = null
            onSpeakSkipped?.invoke()
            if (releaseAfterSpeech) release()
            return
        }
        val ids = chunks.indices.map { "${utteranceId}_$it" }
        activeGroupIds = ids.toSet()
        finalUtteranceId = ids.last()
        _ttsState.value = TtsState.PLAYING
        // Full utterance volume (v2.5): never speak at a reduced level.
        val volumeParams = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        chunks.forEachIndexed { index, chunk ->
            val mode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val result = tts.speak(chunk, mode, volumeParams, ids[index])
            if (result == TextToSpeech.ERROR && index == 0) {
                // The engine refused the first utterance outright: no
                // callback will ever fire, so the state would stay PLAYING
                // forever and any caller waiting for the utterance to end
                // (the voice-session loop) would stall. Route it through
                // the same skip path as a missing engine.
                activeGroupIds = emptySet()
                finalUtteranceId = null
                activeUtteranceId = null
                _ttsState.value = TtsState.IDLE
                onSpeakSkipped?.invoke()
                if (releaseAfterSpeech) release()
                return
            }
        }
    }

    /**
     * Splits [text] into speakable chunks at sentence boundaries (Bengali
     * danda ।, ., !, ?, … and newlines). Very short fragments are merged
     * into the previous chunk so the engine is not fed confetti, and any
     * over-long sentence is cut at a comma/space so no single utterance is
     * big enough to make the engine stutter.
     */
    private fun splitForSpeech(text: String): List<String> {
        val raw = text.split(Regex("(?<=[।.!?…])\\s+|\\n+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val merged = mutableListOf<String>()
        for (part in raw) {
            if (merged.isNotEmpty() && (part.length < 40 || merged.last().length < 40) &&
                merged.last().length + part.length + 1 <= MAX_CHUNK_CHARS
            ) {
                merged[merged.lastIndex] = merged.last() + " " + part
            } else {
                merged.add(part)
            }
        }
        val result = mutableListOf<String>()
        for (chunk in merged) {
            var rest = chunk
            while (rest.isNotEmpty()) {
                // The FIRST chunk is capped much smaller: speech can only
                // start once the engine has synthesised it, so a short
                // first chunk means the voice starts almost immediately
                // while the rest synthesises behind playback.
                val cap = if (result.isEmpty()) FIRST_CHUNK_CHARS else MAX_CHUNK_CHARS
                if (rest.length <= cap) {
                    result.add(rest)
                    rest = ""
                } else {
                    val cut = rest.lastIndexOfAny(charArrayOf(',', '،', ' ', ';'), cap)
                    if (cut < cap / 2) {
                        result.add(rest.substring(0, cap).trim())
                        rest = rest.substring(cap).trim()
                    } else {
                        result.add(rest.substring(0, cut + 1).trim())
                        rest = rest.substring(cut + 1).trim()
                    }
                }
            }
        }
        return result
    }

    fun stopSpeaking() {
        try {
            textToSpeech?.stop()
        } catch (_: Exception) {}
        _ttsState.value = TtsState.IDLE
        activeUtteranceId = null
        activeGroupIds = emptySet()
        finalUtteranceId = null
    }

    fun release() {
        stopListening()
        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {}
        speechRecognizer = null
        stopSpeaking()
        try {
            textToSpeech?.shutdown()
        } catch (_: Exception) {}
    }
}
