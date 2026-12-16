package ai.antigem.fastai.data.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shared, process-wide state for the floating-avatar voice session.
 *
 * Written by [ai.antigem.fastai.service.VoiceSessionService] (which owns the
 * microphone/TTS loop) and read by the in-app avatar in ChatScreen and by the
 * system overlay in [ai.antigem.fastai.service.AvatarOverlayService], so all
 * three stay in sync without direct references to each other.
 */
object VoiceSessionState {

    private val _isSessionActive = MutableStateFlow(false)
    val isSessionActive: StateFlow<Boolean> = _isSessionActive.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _statusText = MutableStateFlow("")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    private val _lastResponse = MutableStateFlow("")
    val lastResponse: StateFlow<String> = _lastResponse.asStateFlow()

    /**
     * Live captions for the Live Voice panel: what the user is saying
     * (partial speech-recognition results, then the final text) and what
     * the active character is replying, shown while the conversation runs.
     */
    private val _userCaption = MutableStateFlow("")
    val userCaption: StateFlow<String> = _userCaption.asStateFlow()

    private val _assistantCaption = MutableStateFlow("")
    val assistantCaption: StateFlow<String> = _assistantCaption.asStateFlow()

    /**
     * True while the session runs on Gemini Live (real-time audio) rather
     * than the fallback STT/TTS loop. Shown as a small "Gemini Live" chip.
     */
    private val _isGeminiLive = MutableStateFlow(false)
    val isGeminiLive: StateFlow<Boolean> = _isGeminiLive.asStateFlow()

    fun setGeminiLive(live: Boolean) {
        _isGeminiLive.value = live
    }

    /**
     * Persistent one-line live status for the panel banner:
     * "🟢 Gemini Live connected…" or the Bengali reason Live could not
     * start and the session fell back to the normal voice. Unlike
     * [statusText] (Listening/Speaking) this is never overwritten by the
     * loop, so the user can always see which voice is actually running.
     */
    private val _liveNote = MutableStateFlow("")
    val liveNote: StateFlow<String> = _liveNote.asStateFlow()

    fun setLiveNote(note: String) {
        _liveNote.value = note
    }

    /**
     * v2.1 screen share: true while the user's screen is being captured
     * (MediaProjection) and frames are sent to the character — Gemini
     * Live video input, or attached to the next fallback vision turn.
     * The live panel shows a clear privacy indicator while this is true.
     */
    private val _isScreenSharing = MutableStateFlow(false)
    val isScreenSharing: StateFlow<Boolean> = _isScreenSharing.asStateFlow()

    fun setScreenSharing(sharing: Boolean) {
        _isScreenSharing.value = sharing
    }

    /** v2.2 prototype voice screen mute button: mic input paused. */
    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    fun setMuted(muted: Boolean) {
        _isMuted.value = muted
    }

    /**
     * v2.5: real Gemini Live playback amplitude (0..1), updated per audio
     * chunk by LiveAudioEngine. Drives the home/live mascot lip-sync so
     * the mouth follows the actual voice, not a fake rhythm.
     */
    private val _playbackLevel = MutableStateFlow(0f)
    val playbackLevel: StateFlow<Float> = _playbackLevel.asStateFlow()

    fun setPlaybackLevel(level: Float) {
        _playbackLevel.value = level.coerceIn(0f, 1f)
    }

    /** True while any app activity is in the foreground (set from FastAiApp). */
    private val _appInForeground = MutableStateFlow(true)
    val appInForeground: StateFlow<Boolean> = _appInForeground.asStateFlow()

    /**
     * One-shot request to toggle the voice session, set by UI elements that
     * live outside ChatScreen (e.g. the bottom bar's centre mic button).
     * ChatScreen observes this and runs its normal start/stop flow (mic +
     * overlay permission handling included), then consumes the request.
     */
    private val _voiceStartRequested = MutableStateFlow(false)
    val voiceStartRequested: StateFlow<Boolean> = _voiceStartRequested.asStateFlow()

    fun requestVoiceStart() {
        _voiceStartRequested.value = true
    }

    fun consumeVoiceStartRequest() {
        _voiceStartRequested.value = false
    }

    fun setSessionActive(active: Boolean) {
        if (!active) _isMuted.value = false
        _isSessionActive.value = active
        if (!active) {
            _isSpeaking.value = false
            _isListening.value = false
            _isGeminiLive.value = false
            _liveNote.value = ""
            _isScreenSharing.value = false
            _playbackLevel.value = 0f
            _userCaption.value = ""
            _assistantCaption.value = ""
        }
    }

    fun setUserCaption(text: String) {
        _userCaption.value = text
    }

    fun setAssistantCaption(text: String) {
        _assistantCaption.value = text
    }

    fun setSpeaking(speaking: Boolean) {
        _isSpeaking.value = speaking
    }

    fun setListening(listening: Boolean) {
        _isListening.value = listening
    }

    fun setStatus(text: String) {
        _statusText.value = text
    }

    fun setLastResponse(text: String) {
        _lastResponse.value = text
    }

    fun setAppInForeground(inForeground: Boolean) {
        _appInForeground.value = inForeground
    }
}
