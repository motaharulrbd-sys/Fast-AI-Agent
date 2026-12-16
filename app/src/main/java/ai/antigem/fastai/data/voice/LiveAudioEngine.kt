package ai.antigem.fastai.data.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicLong

/**
 * Raw PCM audio plumbing for Gemini Live:
 * - Capture: microphone PCM16 mono 16 kHz, ~100 ms chunks, with echo
 *   cancellation / noise suppression when the device offers them (the
 *   model's own voice must not feed back into the mic).
 * - Playback: model PCM16 mono 24 kHz streamed into an AudioTrack queue;
 *   [flushPlayback] drops everything queued (barge-in interruption).
 *
 * [onPlaybackActiveChanged] reports whether model audio is actually
 * coming out of the speaker, so the character's speaking animation and
 * mouth follow the real voice.
 */
class LiveAudioEngine(
    private val scope: CoroutineScope,
    private val onMicChunk: (ByteArray) -> Unit,
    private val onPlaybackActiveChanged: (Boolean) -> Unit,
    /** v2.5: real playback amplitude 0..1 for mascot lip-sync. */
    private val onPlaybackLevel: (Float) -> Unit = {},
    private val appContext: Context? = null
) {
    private var recorder: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var captureJob: Job? = null

    private var track: AudioTrack? = null
    private val playbackQueue = ConcurrentLinkedQueue<ByteArray>()
    private var playbackJob: Job? = null
    @Volatile private var playbackActive = false
    private val lastAudioAtMs = AtomicLong(0)
    // v2.5 volume boost: remember the user's media volume so the
    // in-call boost can be undone when playback stops.
    private var savedMusicVolume: Int = -1

    @SuppressLint("MissingPermission") // caller holds RECORD_AUDIO (checked in service)
    fun startCapture(): Boolean {
        if (captureJob?.isActive == true) return true
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_IN,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) return false
        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE_IN,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer, CHUNK_BYTES * 4)
            )
        } catch (_: Exception) {
            return false
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            try { record.release() } catch (_: Exception) {}
            return false
        }
        recorder = record
        try {
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(record.audioSessionId)
                    ?.apply { enabled = true }
            }
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(record.audioSessionId)
                    ?.apply { enabled = true }
            }
        } catch (_: Exception) {
            // Effects are best-effort; capture works without them.
        }
        try {
            record.startRecording()
        } catch (_: Exception) {
            stopCapture()
            return false
        }
        captureJob = scope.launch(Dispatchers.IO) {
            val buffer = ByteArray(CHUNK_BYTES)
            while (isActive) {
                val read = try {
                    record.read(buffer, 0, buffer.size)
                } catch (_: Exception) {
                    -1
                }
                if (read > 0) {
                    onMicChunk(buffer.copyOf(read))
                } else if (read < 0) {
                    break
                }
            }
        }
        return true
    }

    fun stopCapture() {
        captureJob?.cancel()
        captureJob = null
        try { recorder?.stop() } catch (_: Exception) {}
        try { recorder?.release() } catch (_: Exception) {}
        recorder = null
        try { echoCanceler?.release() } catch (_: Exception) {}
        try { noiseSuppressor?.release() } catch (_: Exception) {}
        echoCanceler = null
        noiseSuppressor = null
    }

    fun startPlayback() {
        if (playbackJob?.isActive == true) return
        val minBuffer = AudioTrack.getMinBufferSize(
            SAMPLE_RATE_OUT,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        // v2.5 VOLUME FIX: playback used USAGE_VOICE_COMMUNICATION,
        // which routes to the quiet earpiece/voice-call stream — the
        // user could barely hear the character in live calls. Play on
        // the loudspeaker media stream instead (mic capture keeps
        // VOICE_COMMUNICATION + AEC, so echo control still applies),
        // boost media volume for the call, and apply soft-clipped PCM
        // gain in the playback loop below.
        boostMediaVolume()
        val audioTrack = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE_OUT)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuffer, SAMPLE_RATE_OUT)) // ~0.5 s
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (_: Exception) {
            return
        }
        track = audioTrack
        try {
            audioTrack.setVolume(1.0f)
            audioTrack.play()
        } catch (_: Exception) {}
        playbackJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val chunk = playbackQueue.poll()
                if (chunk != null) {
                    setPlaybackActive(true)
                    // Gain + amplitude for lip-sync (v2.5).
                    val boosted = applyGain(chunk)
                    onPlaybackLevel(boosted.second)
                    try {
                        audioTrack.write(boosted.first, 0, boosted.first.size)
                    } catch (_: Exception) {
                        break
                    }
                    lastAudioAtMs.set(System.currentTimeMillis())
                } else {
                    // Queue drained: keep "speaking" briefly so the mouth
                    // doesn't flicker between network chunks.
                    if (playbackActive &&
                        System.currentTimeMillis() - lastAudioAtMs.get() > 350
                    ) {
                        setPlaybackActive(false)
                        onPlaybackLevel(0f)
                    }
                    delay(20)
                }
            }
        }
    }

    fun enqueueAudio(pcm24k: ByteArray) {
        if (pcm24k.isNotEmpty()) playbackQueue.add(pcm24k)
    }

    /** Barge-in: drop queued model audio and silence the track at once. */
    fun flushPlayback() {
        playbackQueue.clear()
        try {
            track?.pause()
            track?.flush()
            track?.play()
        } catch (_: Exception) {}
        setPlaybackActive(false)
        onPlaybackLevel(0f)
    }

    fun stopPlayback() {
        playbackJob?.cancel()
        playbackJob = null
        playbackQueue.clear()
        try { track?.stop() } catch (_: Exception) {}
        try { track?.release() } catch (_: Exception) {}
        track = null
        setPlaybackActive(false)
        onPlaybackLevel(0f)
        restoreMediaVolume()
    }

    /**
     * v2.5 in-call volume boost: if media volume is below ~80% of max,
     * raise it for the live call (user could not hear the voice) and
     * remember the old value to restore afterwards. Never lowers a
     * volume the user already set high.
     */
    private fun boostMediaVolume() {
        val ctx = appContext ?: return
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val target = (max * 0.85f).toInt().coerceAtLeast(1)
            if (current < target) {
                savedMusicVolume = current
                am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            }
        } catch (_: Exception) {
            // Best-effort: gain below still helps.
        }
    }

    private fun restoreMediaVolume() {
        val ctx = appContext ?: return
        val saved = savedMusicVolume
        if (saved < 0) return
        savedMusicVolume = -1
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.setStreamVolume(AudioManager.STREAM_MUSIC, saved, 0)
        } catch (_: Exception) {}
    }

    /**
     * Applies [GAIN] to PCM16 samples with soft clipping (tanh-style
     * knee) so quiet model audio becomes clearly audible without harsh
     * distortion, and returns the chunk RMS level 0..1 for lip-sync.
     */
    private fun applyGain(pcm: ByteArray): Pair<ByteArray, Float> {
        val out = ByteArray(pcm.size)
        var sumSquares = 0.0
        var count = 0
        var i = 0
        while (i + 1 < pcm.size) {
            val sample = (pcm[i].toInt() and 0xFF) or (pcm[i + 1].toInt() shl 8)
            val normalized = sample / 32768f
            sumSquares += (normalized * normalized).toDouble()
            count++
            val boosted = normalized * GAIN
            // Soft knee above 0.7 to avoid clipping distortion.
            val clipped = when {
                boosted > 0.7f -> 0.7f + (boosted - 0.7f) /
                    (1f + (boosted - 0.7f) * 2.2f)
                boosted < -0.7f -> -0.7f + (boosted + 0.7f) /
                    (1f - (boosted + 0.7f) * 2.2f)
                else -> boosted
            }.coerceIn(-1f, 1f)
            val value = (clipped * 32767f).toInt()
            out[i] = (value and 0xFF).toByte()
            out[i + 1] = ((value shr 8) and 0xFF).toByte()
            i += 2
        }
        val rms = if (count > 0) kotlin.math.sqrt(sumSquares / count).toFloat() else 0f
        // Speech RMS is small; scale into a lively 0..1 mouth range.
        val level = (rms * 4.5f).coerceIn(0f, 1f)
        return out to level
    }

    fun release() {
        stopCapture()
        stopPlayback()
    }

    private fun setPlaybackActive(active: Boolean) {
        if (playbackActive != active) {
            playbackActive = active
            onPlaybackActiveChanged(active)
        }
    }

    companion object {
        const val SAMPLE_RATE_IN = 16000
        const val SAMPLE_RATE_OUT = 24000
        /** 100 ms of PCM16 mono 16 kHz. */
        const val CHUNK_BYTES = 3200
        /** v2.5 playback gain (soft-clipped) for clear live-call volume. */
        const val GAIN = 2.1f
    }
}
