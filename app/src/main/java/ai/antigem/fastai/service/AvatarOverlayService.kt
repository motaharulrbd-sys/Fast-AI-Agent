package ai.antigem.fastai.service

import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import ai.antigem.fastai.data.voice.VoiceSessionState
import ai.antigem.fastai.ui.components.AvatarView
import ai.antigem.fastai.ui.theme.FastAiTheme

/**
 * Lifecycle owner that lets a [ComposeView] live inside a plain Service
 * (the overlay has no Activity to borrow a lifecycle from).
 */
private class OverlayLifecycleOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry

    private val store = ViewModelStore()
    override val viewModelStore: ViewModelStore get() = store

    private val savedStateController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    fun onCreate() {
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    fun onStart() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }
}

/**
 * Draws the Fast AI avatar on top of other apps (TYPE_APPLICATION_OVERLAY)
 * while a voice session is running and the app itself is in the background.
 * The bubble is draggable; tapping it brings the app back to the front.
 * Started/stopped by [VoiceSessionService]; does nothing without the
 * draw-over-other-apps permission.
 */
class AvatarOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var overlayView: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private lateinit var params: WindowManager.LayoutParams

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ai.antigem.fastai.data.local.AppSettings.init(this)
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        val wm = getSystemService(WindowManager::class.java) ?: run {
            stopSelf()
            return
        }
        windowManager = wm

        val owner = OverlayLifecycleOwner()
        lifecycleOwner = owner
        owner.onCreate()
        owner.onStart()

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 240
        }

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                FastAiTheme {
                    val sessionActive by VoiceSessionState.isSessionActive.collectAsState()
                    val appInForeground by VoiceSessionState.appInForeground.collectAsState()
                    val speaking by VoiceSessionState.isSpeaking.collectAsState()
                    val listening by VoiceSessionState.isListening.collectAsState()

                    // The overlay only takes over while the app is backgrounded;
                    // inside the app the ChatScreen shows the same avatar.
                    if (sessionActive && !appInForeground) {
                        Box(
                            modifier = Modifier
                                .pointerInput(Unit) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        params.x += dragAmount.x.toInt()
                                        params.y += dragAmount.y.toInt()
                                        try {
                                            windowManager?.updateViewLayout(overlayView, params)
                                        } catch (_: Exception) {}
                                    }
                                }
                                .pointerInput(Unit) {
                                    detectTapGestures {
                                        packageManager.getLaunchIntentForPackage(packageName)?.let { intent ->
                                            intent.addFlags(
                                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                                            )
                                            try {
                                                startActivity(intent)
                                            } catch (_: Exception) {}
                                        }
                                    }
                                }
                        ) {
                            // The active named character as a small
                            // circular bubble with a glow border that
                            // follows the session state (primary colour
                            // idle/listening, accent while speaking).
                            // Artwork is decoded straight from assets —
                            // the Compose rememberCharacterBitmap loader
                            // is not usable for this service bubble's
                            // cache — with the orb as fallback.
                            val activeCharacterId by
                                ai.antigem.fastai.data.local.AppSettings.activeCharacterId
                                    .collectAsState()
                            val character = ai.antigem.fastai.data.character.Characters
                                .byId(activeCharacterId)
                            val charBitmap = androidx.compose.runtime.remember(character.id) {
                                decodeCharacterArtwork(character.assetName)
                            }
                            val glowColor = androidx.compose.ui.graphics.Color(
                                if (speaking) character.accentColor else character.primaryColor
                            )
                            if (charBitmap != null) {
                                androidx.compose.foundation.Image(
                                    bitmap = charBitmap.asImageBitmap(),
                                    contentDescription = character.nameEn,
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    modifier = Modifier
                                        .size(110.dp)
                                        .clip(androidx.compose.foundation.shape.CircleShape)
                                        .border(
                                            if (speaking || listening) 3.dp else 2.dp,
                                            glowColor,
                                            androidx.compose.foundation.shape.CircleShape
                                        )
                                )
                            } else {
                                AvatarView(
                                    isSpeaking = speaking,
                                    isListening = listening,
                                    modifier = Modifier.size(110.dp)
                                )
                            }
                        }
                    } else {
                        // Keep the window attached but effectively invisible.
                        Box(modifier = Modifier.size(1.dp))
                    }
                }
            }
        }
        overlayView = view
        try {
            wm.addView(view, params)
        } catch (_: Exception) {
            stopSelf()
        }
    }

    /**
     * Decodes `assets/characters/<assetName>.jpg` (CI-decoded), falling
     * back to the `.jpg.b64` text asset. Returns null on any failure so
     * the caller can show the orb instead.
     */
    private fun decodeCharacterArtwork(assetName: String): android.graphics.Bitmap? {
        val assets = applicationContext.assets
        runCatching {
            assets.open("characters/$assetName.jpg").use { stream ->
                android.graphics.BitmapFactory.decodeStream(stream)
            }
        }.getOrNull()?.let { return it }
        return runCatching {
            val b64 = assets.open("characters/$assetName.jpg.b64")
                .bufferedReader().use { it.readText() }
            val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }

    override fun onDestroy() {
        try {
            overlayView?.let { windowManager?.removeViewImmediate(it) }
        } catch (_: Exception) {}
        overlayView = null
        lifecycleOwner?.onDestroy()
        lifecycleOwner = null
        super.onDestroy()
    }
}
