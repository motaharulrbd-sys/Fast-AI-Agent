package ai.antigem.fastai.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import ai.antigem.R
import ai.antigem.fastai.data.local.SecureStorage
import ai.antigem.fastai.data.model.ChatMessage
import ai.antigem.fastai.data.model.MessageSender
import ai.antigem.fastai.data.repository.AnnouncementState
import ai.antigem.fastai.data.voice.TtsState
import ai.antigem.fastai.data.voice.VoiceManager
import ai.antigem.fastai.data.voice.VoiceSessionState
import ai.antigem.fastai.service.VoiceSessionService
import ai.antigem.fastai.ui.components.AvatarView
import ai.antigem.fastai.ui.components.FastAiMascot
import ai.antigem.fastai.ui.components.GlassImagePreviewBar
import ai.antigem.fastai.ui.components.extendBelowNavigationBar
import ai.antigem.fastai.ui.components.MascotState
import ai.antigem.fastai.ui.components.MessageBubble
import ai.antigem.fastai.ui.components.TopBar
import ai.antigem.fastai.ui.theme.BackgroundDark
import ai.antigem.fastai.ui.theme.CardBorder
import ai.antigem.fastai.ui.theme.FastAiGradient
import ai.antigem.fastai.ui.theme.NeonCyan
import ai.antigem.fastai.ui.theme.NeonPink
import ai.antigem.fastai.ui.theme.NeonPurple
import ai.antigem.fastai.ui.theme.SuccessGreen
import ai.antigem.fastai.ui.theme.SurfaceDark
import ai.antigem.fastai.ui.theme.SurfaceVariantDark
import ai.antigem.fastai.ui.theme.TextPrimary
import ai.antigem.fastai.ui.theme.TextSecondary
import ai.antigem.fastai.ui.theme.TextTertiary
import ai.antigem.fastai.viewmodel.ChatViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ChatScreen(
    chatViewModel: ChatViewModel,
    onNavigateToSettings: () -> Unit,
    onNavigateToApiManagement: () -> Unit,
    voiceAvatarEnabled: Boolean = true,
    announcement: AnnouncementState = AnnouncementState(),
    onNavigateToNotifications: () -> Unit = {},
    onNavigateToCharacters: () -> Unit = {},
    onNavigateToImageStudio: () -> Unit = {},
    onNavigateToTools: () -> Unit = {},
    unreadNotifications: Int = 0,
    onNavigate: (String) -> Unit = {}
) {
    val appStrings = ai.antigem.fastai.ui.i18n.appStrings()
    val uiState by chatViewModel.uiState.collectAsState()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    val voiceManager = remember { VoiceManager(context) }
    val secureStorage = remember { SecureStorage(context) }
    val isListening by voiceManager.isListening.collectAsState()
    val recognizedSpeech by voiceManager.recognizedText.collectAsState()
    val ttsState by voiceManager.ttsState.collectAsState()

    var inputText by remember { mutableStateOf("") }
    var showAttachMenu by remember { mutableStateOf(false) }
    var drawerSearch by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    val currentModel = uiState.currentConfig?.modelName ?: "GPT-4o"

    // v2.5 multi-image picker (user request): select up to 10 pictures
    // at once. Thumbnails appear above the composer with a small ✕ on
    // each; selecting adds NO text to the input and no popup message.
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val images = withContext(Dispatchers.IO) {
                    uris.take(10).mapNotNull { uri ->
                        runCatching {
                            val bytes = context.contentResolver
                                .openInputStream(uri)?.use { it.readBytes() }
                            bytes?.let {
                                android.util.Base64.encodeToString(
                                    it, android.util.Base64.NO_WRAP
                                )
                            }
                        }.getOrNull()
                    }
                }
                if (images.isNotEmpty()) {
                    chatViewModel.addAttachedImages(images)
                }
            }
        }
    }

    // v2.2 prototype + menu: Camera (take photo -> attach) and Files
    // (image -> attach; text file -> load into composer).
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            scope.launch {
                val base64 = withContext(Dispatchers.IO) {
                    val out = java.io.ByteArrayOutputStream()
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out)
                    android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
                }
                chatViewModel.setAttachedImage(base64)
            }
        }
    }
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val mime = context.contentResolver.getType(uri) ?: ""
                    if (mime.startsWith("image/")) {
                        val base64 = withContext(Dispatchers.IO) {
                            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            bytes?.let { android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP) }
                        }
                        if (base64 != null) chatViewModel.addAttachedImages(listOf(base64))
                    } else {
                        val text = withContext(Dispatchers.IO) {
                            context.contentResolver.openInputStream(uri)?.use {
                                it.readBytes().take(20000).toByteArray()
                                    .toString(Charsets.UTF_8)
                            }
                        }
                        if (!text.isNullOrBlank()) {
                            inputText = text
                            snackbarHostState.showSnackbar("ফাইল লোড হয়েছে — পাঠানোর আগে দেখে নাও")
                        } else {
                            snackbarHostState.showSnackbar("এই ফাইলটা পড়া যায়নি")
                        }
                    }
                } catch (_: Exception) {
                    snackbarHostState.showSnackbar("ফাইল পড়া যায়নি")
                }
            }
        }
    }

    // Permission launcher for voice dictation
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            voiceManager.startListening(secureStorage.getSpeechLanguage())
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Microphone permission required for voice dictation.")
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            voiceManager.release()
        }
    }

    // --- Floating-avatar voice session (foreground service + overlay) ---
    val voiceSessionActive by VoiceSessionState.isSessionActive.collectAsState()
    val voiceSpeaking by VoiceSessionState.isSpeaking.collectAsState()
    val voiceListening by VoiceSessionState.isListening.collectAsState()
    val voiceStatus by VoiceSessionState.statusText.collectAsState()
    val liveNote by VoiceSessionState.liveNote.collectAsState()
    val isGeminiLive by VoiceSessionState.isGeminiLive.collectAsState()
    val isScreenSharing by VoiceSessionState.isScreenSharing.collectAsState()
    val playbackLevel by VoiceSessionState.playbackLevel.collectAsState()

    // v2.5 home mascot state: thinking while waiting, speaking while the
    // reply streams / TTS plays, happy briefly after a reply lands,
    // listening while the user types or dictates, idle otherwise.
    var mascotHappy by remember { mutableStateOf(false) }
    var wasSending by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.isSending) {
        if (uiState.isSending) {
            wasSending = true
        } else if (wasSending) {
            wasSending = false
            mascotHappy = true
            kotlinx.coroutines.delay(2000)
            mascotHappy = false
        }
    }
    val mascotState = when {
        voiceSessionActive && voiceSpeaking -> MascotState.SPEAKING
        voiceSessionActive && voiceListening -> MascotState.LISTENING
        uiState.isSending && !uiState.streamingText.isNullOrBlank() ->
            MascotState.SPEAKING
        uiState.isSending -> MascotState.THINKING
        ttsState == TtsState.PLAYING -> MascotState.SPEAKING
        mascotHappy -> MascotState.HAPPY
        isListening || inputText.isNotBlank() -> MascotState.LISTENING
        else -> MascotState.IDLE
    }

    // v2.1 screen share: system consent dialog, then the service captures.
    val screenShareLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == android.app.Activity.RESULT_OK && data != null) {
            VoiceSessionService.startScreenShare(context, result.resultCode, data)
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(
                    "স্ক্রিন শেয়ারের অনুমতি দেওয়া হয়নি।"
                )
            }
        }
    }
    var showOverlayPrompt by remember { mutableStateOf(false) }

    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        // Whether granted or not, start the session: without the permission
        // the avatar simply stays in-app instead of floating.
        VoiceSessionService.start(context)
    }

    val voiceSessionPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            if (!Settings.canDrawOverlays(context)) {
                showOverlayPrompt = true
            } else {
                VoiceSessionService.start(context)
            }
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Microphone permission required for voice chat.")
            }
        }
    }

    fun startVoiceSession() {
        val hasMic = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            voiceSessionPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else if (!Settings.canDrawOverlays(context)) {
            showOverlayPrompt = true
        } else {
            VoiceSessionService.start(context)
        }
    }

    // Centre mic button in the bottom bar asks (via VoiceSessionState) for a
    // voice session toggle. Run it through exactly the same flow as the
    // "🎙 Voice" pill above: stop if a session is live, otherwise start with
    // the mic/overlay permission handling.
    val voiceStartRequested by VoiceSessionState.voiceStartRequested.collectAsState()
    LaunchedEffect(voiceStartRequested) {
        if (voiceStartRequested) {
            VoiceSessionState.consumeVoiceStartRequest()
            if (voiceSessionActive) {
                VoiceSessionService.stop(context)
            } else {
                startVoiceSession()
            }
        }
    }

    if (showOverlayPrompt) {
        AlertDialog(
            onDismissRequest = { showOverlayPrompt = false },
            title = { Text("Floating avatar permission") },
            text = {
                Text(
                    "To keep the Fast AI avatar floating on screen after you leave the app, allow \"Display over other apps\". You can also continue without it — the avatar will stay inside the app and voice chat will still run in the background."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showOverlayPrompt = false
                    try {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                        overlayPermissionLauncher.launch(intent)
                    } catch (_: Exception) {
                        // Some OEM ROMs (HyperOS/MIUI) cannot resolve the
                        // package-specific overlay settings intent and throw
                        // ActivityNotFoundException, which crashed the app.
                        // Fall back to starting the session without the
                        // floating overlay — voice chat still works in-app.
                        VoiceSessionService.start(context)
                    }
                }) { Text("Grant permission") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showOverlayPrompt = false
                    VoiceSessionService.start(context)
                }) { Text("Continue without") }
            }
        )
    }

    // Update input text as speech is recognized
    // Refresh provider configs every time chat is opened, so keys just saved
    // in the API Hub take effect immediately.
    LaunchedEffect(Unit) {
        chatViewModel.loadConfigs()
    }

    LaunchedEffect(recognizedSpeech) {
        if (recognizedSpeech.isNotBlank()) {
            inputText = recognizedSpeech
        }
    }

    // Auto-scroll to bottom on message updates
    LaunchedEffect(uiState.messages.size) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.size - 1)
        }
    }

    // v2.5.1: when the keyboard opens, keep the last message visible
    // above the input bar instead of hidden behind the keyboard.
    val imeBottomPx = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(imeBottomPx > 0) {
        if (imeBottomPx > 0 && uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.size - 1)
        }
    }

    // Keep the live streaming bubble visible while tokens arrive
    LaunchedEffect(uiState.streamingText) {
        if (uiState.isSending && !uiState.streamingText.isNullOrBlank() && uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.size)
        }
    }

    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let {
            val result = snackbarHostState.showSnackbar(
                message = it,
                actionLabel = "Retry",
                duration = androidx.compose.material3.SnackbarDuration.Long
            )
            if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                chatViewModel.retryLastMessage()
            }
            chatViewModel.clearError()
        }
    }

    renameTarget?.let { (convId, oldTitle) ->
        var newTitle by remember(convId) { mutableStateOf(oldTitle) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename chat") },
            text = {
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newTitle.isNotBlank()) {
                        chatViewModel.renameConversation(convId, newTitle.trim())
                    }
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            // v2.2.1: NOT ModalDrawerSheet - it wraps content in a
            // verticalScroll column (infinite height), which broke the
            // weight(1f) list and pushed the bottom Settings/Search/New
            // row below the screen (user screenshot: "সেটিং অপশন কই?").
            // Plain full-height column = finite height, bottom row pinned
            // like the prototype's sticky .dbot.
            Column(
                modifier = Modifier
                    .width(320.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp))
                    .background(BackgroundDark)
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // v2.2: drawer EXACTLY as the user's prototype:
                // "FAST AI" title, TABS, MORE, SIDE CHATS (real chats),
                // bottom row Settings / Search / New chat.
                // (Premium item removed per user order.)
                var showDrawerSearch by remember { mutableStateOf(false) }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = "FAST AI",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier.padding(start = 6.dp, top = 16.dp, bottom = 4.dp)
                    )
                    fun go(route: String) {
                        scope.launch { drawerState.close() }
                        onNavigate(route)
                    }
                    @Composable
                    fun DrawerLabel(text: String) {
                        Text(
                            text = text,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextTertiary,
                            letterSpacing = 0.5.sp,
                            modifier = Modifier.padding(start = 6.dp, top = 16.dp, bottom = 4.dp)
                        )
                    }
                    @Composable
                    fun DrawerRow(icon: String, label: String, onClick: () -> Unit) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onClick() }
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = icon, fontSize = 18.sp, modifier = Modifier.width(38.dp))
                            Text(text = label, fontSize = 16.sp, color = TextPrimary)
                        }
                    }
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        item {
                    DrawerLabel("TABS")
                    DrawerRow("💬", "Main chat") { scope.launch { drawerState.close() } }
                    DrawerRow("🎙", "Live Voice") {
                        scope.launch { drawerState.close() }
                        if (!voiceSessionActive) startVoiceSession()
                    }
                    DrawerRow("🕐", "History") { go("history") }
                    DrawerRow("🔖", "Saved chats") { go("history") }
                    DrawerRow("🧠", "Memory") { go("memory") }
                    DrawerLabel("MORE")
                    DrawerRow(">_", "Terminal") { go("terminal") }
                    DrawerRow("▭", "Linux Server") { go("linux_server") }
                    DrawerRow("⌨️", "Code Editor") { go("code_editor") }
                    DrawerRow("✦", "AI Agents") { go("ai_agents") }
                    DrawerRow("🖼", "Image Generator") { go("image_studio") }
                    DrawerRow("💻", "Code Assistant") { go("coding") }
                    DrawerRow("✍", "Content Writer") { go("writer") }
                    DrawerRow("🔎", "AI Research") { go("research") }
                    DrawerRow("🌐", "Website Builder") { go("website_builder") }
                    DrawerRow("📱", "App Builder") { go("app_builder") }
                    DrawerRow("🌐", "AI Models") { go("models") }
                    DrawerRow("🔌", "API Hub") { go("api_management") }
                    DrawerLabel("SIDE CHATS")
                    if (showDrawerSearch) {
                        OutlinedTextField(
                            value = drawerSearch,
                            onValueChange = { drawerSearch = it },
                            placeholder = { Text("Search", fontSize = 14.sp) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                        )
                    }
                        }
                    val sideChats = uiState.conversations.filter {
                        drawerSearch.isBlank() ||
                            it.title.contains(drawerSearch, ignoreCase = true)
                    }
                        items(sideChats) { conv ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (conv.id == uiState.currentConversationId)
                                            SurfaceVariantDark else Color.Transparent
                                    )
                                    .clickable {
                                        chatViewModel.selectConversation(conv.id)
                                        scope.launch { drawerState.close() }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(text = "💬", fontSize = 16.sp, modifier = Modifier.width(38.dp))
                                Text(
                                    text = conv.title.ifBlank { "New Chat" },
                                    fontSize = 15.sp,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "✎", fontSize = 13.sp, color = TextTertiary,
                                    modifier = Modifier
                                        .clickable { renameTarget = conv.id to conv.title }
                                        .padding(5.dp)
                                )
                                Text(
                                    text = "🗑", fontSize = 12.sp, color = TextTertiary,
                                    modifier = Modifier
                                        .clickable { chatViewModel.deleteConversation(conv.id) }
                                        .padding(5.dp)
                                )
                            }
                        }
                        if (sideChats.isEmpty()) {
                            item {
                                Text(
                                    text = "এখনো কোনো chat নেই",
                                    fontSize = 13.sp, color = TextTertiary,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                    // Bottom row: Settings / Search / New chat (prototype .dbot)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .shadow(2.dp, CircleShape)
                                .clip(CircleShape)
                                .background(SurfaceDark)
                                .clickable { go("settings") },
                            contentAlignment = Alignment.Center
                        ) { Text(text = "⚙", fontSize = 19.sp, color = TextPrimary) }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(99.dp))
                                .background(SurfaceDark)
                                .border(1.dp, CardBorder, RoundedCornerShape(99.dp))
                                .clickable { showDrawerSearch = !showDrawerSearch }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = "🔍  Search", fontSize = 15.sp, color = TextSecondary)
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .shadow(2.dp, CircleShape)
                                .clip(CircleShape)
                                .background(SurfaceDark)
                                .clickable {
                                    chatViewModel.createNewConversation()
                                    scope.launch { drawerState.close() }
                                },
                            contentAlignment = Alignment.Center
                        ) { Text(text = "✎", fontSize = 19.sp, color = TextPrimary) }
                    }
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                // v2.2 prototype top bar: menu (white circle) / spacer /
                // new chat (white circle). Get Plus chip removed per user
                // order — replaced with nothing. No logo/model/bell/avatar.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BackgroundDark)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .shadow(2.dp, CircleShape)
                            .clip(CircleShape)
                            .background(SurfaceDark)
                            .clickable { scope.launch { drawerState.open() } }
                            .testTag("top_bar_menu_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_menu),
                            contentDescription = "Menu",
                            tint = TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .shadow(2.dp, CircleShape)
                            .clip(CircleShape)
                            .background(SurfaceDark)
                            .clickable { chatViewModel.createNewConversation() }
                            .testTag("top_bar_new_chat_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_chat),
                            contentDescription = "New chat",
                            tint = TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = BackgroundDark,
            // v2.5.1: the root Scaffold (FastAiApp) already pads for
            // the system bars; without this the navigation-bar inset
            // was counted twice and the input bar floated above the
            // keyboard with a gap.
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    // v2.5.1: reclaim the root's navigation-bar bottom
                    // padding so the bottom section can sit directly
                    // on the keyboard (IME inset already covers the
                    // navigation-bar area).
                    .extendBelowNavigationBar()
                    .background(BackgroundDark)
                    .testTag("chat_screen_container")
            ) {
                // Admin announcement banner (Firestore config/announcement)
                if (announcement.active && (announcement.title.isNotBlank() || announcement.message.isNotBlank())) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(SurfaceDark)
                            .border(1.dp, NeonCyan, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("chat_announcement_banner")
                    ) {
                        if (announcement.title.isNotBlank()) {
                            Text(
                                text = "📢 ${announcement.title}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                        }
                        if (announcement.message.isNotBlank()) {
                            Text(
                                text = announcement.message,
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                        }
                    }
                }

                // No usable key anywhere: say so up front (Bengali) with
                // a one-tap route to the key cards, instead of a chat
                // that silently never replies.
                if (!uiState.hasUsableKey) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFFEF4444).copy(alpha = 0.12f))
                            .border(1.dp, Color(0xFFEF4444), RoundedCornerShape(16.dp))
                            .clickable { onNavigateToApiManagement() }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("no_key_banner")
                    ) {
                        Text(
                            text = "⚠ এখনো কোনো API key বসানো নেই — চ্যাট উত্তর দেবে না। " +
                                "এখানে চাপ দিয়ে ফ্রি Groq key বসাও।",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                    }
                }

                // v2.5.1 home layout (user request 2026-12-13):
                // mascot at the TOP CENTER (below the top bar),
                // quick actions (Learn something / Create an image /
                // Write or edit) down near the input bar within
                // thumb reach. Same tap behaviour as before.
                if (uiState.messages.isEmpty()) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        // Shrink the mascot when space is tight (e.g.
                        // keyboard open) so nothing is pushed off.
                        val mascotSize = when {
                            maxHeight < 380.dp -> 96.dp
                            maxHeight < 520.dp -> 132.dp
                            else -> 168.dp
                        }
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Spacer(modifier = Modifier.height(6.dp))
                            FastAiMascot(
                                state = mascotState,
                                speakingLevel = playbackLevel,
                                modifier = Modifier
                                    .size(mascotSize)
                                    .testTag("home_mascot")
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = 14.dp, end = 14.dp,
                                        bottom = 4.dp
                                    )
                            ) {
                                @Composable
                                fun SuggestionRow(icon: String, label: String, onClick: () -> Unit) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onClick() }
                                            .padding(horizontal = 6.dp, vertical = 13.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(text = icon, fontSize = 22.sp, modifier = Modifier.width(42.dp))
                                        Text(text = label, fontSize = 18.sp, color = TextPrimary)
                                    }
                                }
                                SuggestionRow("🎓", "Learn something") {
                                    chatViewModel.sendMessage("Explain how black holes work")
                                }
                                SuggestionRow("🖼", "Create an image") {
                                    onNavigate("image_studio")
                                }
                                SuggestionRow("✍", "Write or edit") {
                                    onNavigate("writer")
                                }
                            }
                        }
                    }
                } else {
                // Chat Messages List
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Dynamic Chat Messages
                    items(uiState.messages) { message ->
                        val isLastAiMessage = message.sender == MessageSender.AI &&
                            message.id == uiState.messages.lastOrNull { it.sender == MessageSender.AI }?.id
                        Column {
                            MessageBubble(
                                message = message,
                                onCopyClick = { text ->
                                    clipboardManager.setText(AnnotatedString(text))
                                    Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                                }
                            )

                            // Inline generated/edited image (v2.0)
                            if (message.imagePath != null) {
                                val bmp = remember(message.imagePath) {
                                    runCatching {
                                        android.graphics.BitmapFactory.decodeFile(message.imagePath)
                                    }.getOrNull()
                                }
                                if (bmp != null) {
                                    Column(
                                        modifier = Modifier.padding(
                                            start = 52.dp, end = 16.dp, top = 4.dp
                                        )
                                    ) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "Generated image",
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(16.dp))
                                                .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                                        )
                                        Row(
                                            modifier = Modifier.padding(top = 4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            Text(
                                                text = "⬇ Save",
                                                fontSize = 12.sp,
                                                color = NeonCyan,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier
                                                    .clickable {
                                                        val ok = saveChatImageToGallery(
                                                            context, message.imagePath
                                                        )
                                                        Toast.makeText(
                                                            context,
                                                            if (ok) "Gallery-তে সেভ হয়েছে" else "সেভ হয়নি",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                    .padding(4.dp)
                                            )
                                            Text(
                                                text = "↗ Share",
                                                fontSize = 12.sp,
                                                color = NeonCyan,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier
                                                    .clickable {
                                                        shareChatImage(context, message.imagePath)
                                                    }
                                                    .padding(4.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // Message actions (v2.0): copy / share / listen /
                            // regenerate / edit / delete — tidy text row.
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = if (message.sender == MessageSender.AI) 52.dp else 16.dp,
                                        end = 16.dp, top = 2.dp, bottom = 2.dp
                                    ),
                                horizontalArrangement = if (message.sender == MessageSender.AI) {
                                    Arrangement.Start
                                } else {
                                    Arrangement.End
                                }
                            ) {
                                if (message.sender == MessageSender.AI) {
                                    ActionText("⧉ Copy") {
                                        clipboardManager.setText(AnnotatedString(message.content))
                                        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    ActionText("↗ Share") {
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, message.content)
                                        }
                                        context.startActivity(
                                            Intent.createChooser(intent, "Share")
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    ActionText(
                                        if (ttsState == TtsState.PLAYING) "⏹ Stop" else "🔊 Listen"
                                    ) {
                                        if (ttsState == TtsState.PLAYING) {
                                            voiceManager.stopSpeaking()
                                        } else {
                                            voiceManager.speak(message.content)
                                        }
                                    }
                                    if (isLastAiMessage && !uiState.isSending) {
                                        Spacer(modifier = Modifier.width(12.dp))
                                        ActionText("↻ Regenerate") {
                                            chatViewModel.regenerateResponse()
                                        }
                                    }
                                } else {
                                    ActionText("✎ Edit") { inputText = message.content }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    ActionText("🗑 Delete") {
                                        chatViewModel.deleteMessage(message.id)
                                    }
                                }
                            }
                        }
                    }

                    // Live streaming bubble: shows tokens as they arrive (Gemini).
                    if (uiState.isSending && !uiState.streamingText.isNullOrBlank()) {
                        item {
                            MessageBubble(
                                message = ChatMessage(
                                    sender = MessageSender.AI,
                                    content = ai.antigem.fastai.data.chat.ReplyCleaner.clean(uiState.streamingText!!)
                                ),
                                onCopyClick = {}
                            )
                        }
                    }

                    if (uiState.isSending) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(
                                        color = NeonCyan,
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = if (uiState.isGeneratingImage) {
                                            "🎨 ছবি তৈরি হচ্ছে..."
                                        } else {
                                            "Fast AI is thinking..."
                                        },
                                        fontSize = 12.sp,
                                        color = NeonCyan,
                                        fontWeight = FontWeight.Medium
                                    )
                                }

                                // Stop Generation Button
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF2B1019))
                                        .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                        .clickable { chatViewModel.stopGeneration() }
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("⏹ Stop", color = Color(0xFFEF4444), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
                }

                // v2.5.1 bottom section (preview + input bar) rides
                // the IME inset: windowInsetsPadding(ime ∪ navBars)
                // follows the keyboard animation, so the input bar
                // rises smoothly and sits directly on top of the
                // keyboard — attached, no floating gap, never hidden
                // underneath. Keyboard closed: it sits above the
                // system navigation bar as before.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BackgroundDark)
                        .windowInsetsPadding(
                            WindowInsets.ime.union(WindowInsets.navigationBars)
                        )
                ) {
                // v2.5.1 glassmorphism preview of attached pictures
                // (up to 10): frosted-glass bar, thumbnails with a
                // clean ✕ badge each, no extra text.
                if (uiState.attachedImagesBase64.isNotEmpty() ||
                    uiState.imageMode != null
                ) {
                    val attachedThumbs = remember(uiState.attachedImagesBase64) {
                        uiState.attachedImagesBase64.map { base64 ->
                            runCatching {
                                val bytes = android.util.Base64.decode(
                                    base64, android.util.Base64.DEFAULT
                                )
                                val opts = android.graphics.BitmapFactory.Options()
                                    .apply { inSampleSize = 8 }
                                android.graphics.BitmapFactory.decodeByteArray(
                                    bytes, 0, bytes.size, opts
                                )?.asImageBitmap()
                            }.getOrNull()
                        }
                    }
                    GlassImagePreviewBar(
                        thumbnails = attachedThumbs,
                        onRemove = { index ->
                            chatViewModel.removeAttachedImage(index)
                        },
                        modifier = Modifier.padding(
                            horizontal = 12.dp, vertical = 6.dp
                        ),
                        trailing = {
                            if (uiState.imageMode != null) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(NeonCyan.copy(alpha = 0.18f))
                                        .border(0.5.dp, NeonCyan, RoundedCornerShape(12.dp))
                                        .clickable { chatViewModel.setImageMode(null) }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = if (uiState.imageMode == "edit") {
                                            "🎨 ছবি এডিট ✕"
                                        } else {
                                            "🎨 ছবি তৈরি ✕"
                                        },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = NeonCyan
                                    )
                                }
                            }
                        }
                    )
                }

                // Agents exactly as in FastCode: the original logos in a row on screen
                // (small name below, ring on the chosen one), no chip/arrow.
                // Tapping a logo opens that agent's real
                // chat in FastCode (the agent runs inside the phone's Linux there).
                ai.antigem.ui.components.AgentPicker(
                    selected = when (ai.antigem.fastai.data.devtools.AiAgents.selectedName(context)) {
                        "Antigravity" -> ai.antigem.domain.model.AgentKind.AGY
                        "OpenCode" -> ai.antigem.domain.model.AgentKind.OPENCODE
                        "Codex" -> ai.antigem.domain.model.AgentKind.CODEX
                        "DeepSeek" -> ai.antigem.domain.model.AgentKind.DSH
                        else -> ai.antigem.domain.model.AgentKind.CLAUDE
                    },
                    onSelect = { agent ->
                        ai.antigem.fastai.data.devtools.AiAgents.setSelected(
                            context,
                            when (agent) {
                                ai.antigem.domain.model.AgentKind.AGY -> "Antigravity"
                                ai.antigem.domain.model.AgentKind.OPENCODE -> "OpenCode"
                                ai.antigem.domain.model.AgentKind.CODEX -> "Codex"
                                ai.antigem.domain.model.AgentKind.DSH -> "DeepSeek"
                                else -> "Claude Code"
                            }
                        )
                        onNavigate("ai_agents")
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                    agents = listOf(
                        ai.antigem.domain.model.AgentKind.AGY,
                        ai.antigem.domain.model.AgentKind.CLAUDE,
                        ai.antigem.domain.model.AgentKind.OPENCODE,
                        ai.antigem.domain.model.AgentKind.CODEX,
                        ai.antigem.domain.model.AgentKind.DSH
                    )
                )

                // Input Bar at bottom: + icon, text field, image icon, mic, gradient send button.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = 12.dp, vertical = 6.dp
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(SurfaceDark)
                            .border(1.dp, CardBorder, RoundedCornerShape(99.dp))
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // + attach menu (v2.0): tools tucked inside, like
                        // ChatGPT/Gemini — photo, create, edit, search, live.
                        Box {
                            IconButton(
                                onClick = { showAttachMenu = true },
                                modifier = Modifier.size(34.dp).testTag("chat_input_plus_button")
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_plus),
                                    contentDescription = "Attach / tools",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            // v2.2 prototype + menu (.pm): Camera / Photos /
                            // Files / Plugins / Think harder — exactly.
                            DropdownMenu(
                                expanded = showAttachMenu,
                                onDismissRequest = { showAttachMenu = false },
                                modifier = Modifier
                                    .background(SurfaceDark)
                                    .width(270.dp)
                            ) {
                                @Composable
                                fun PlusRow(icon: String, label: String, onClick: () -> Unit) {
                                    DropdownMenuItem(
                                        text = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(44.dp)
                                                        .clip(CircleShape)
                                                        .background(SurfaceVariantDark),
                                                    contentAlignment = Alignment.Center
                                                ) { Text(text = icon, fontSize = 19.sp) }
                                                Spacer(modifier = Modifier.width(14.dp))
                                                Text(text = label, fontSize = 17.sp, color = TextPrimary)
                                            }
                                        },
                                        onClick = onClick
                                    )
                                }
                                PlusRow("📷", "Camera") {
                                    showAttachMenu = false
                                    cameraLauncher.launch(null)
                                }
                                PlusRow("🖼", "Photos") {
                                    showAttachMenu = false
                                    imagePickerLauncher.launch("image/*")
                                }
                                PlusRow("📎", "Files") {
                                    showAttachMenu = false
                                    filePickerLauncher.launch("*/*")
                                }
                                PlusRow("🔌", "Plugins") {
                                    showAttachMenu = false
                                    onNavigate("settings")
                                }
                                PlusRow(
                                    "💡",
                                    if (uiState.thinkHarder) "Think harder ✓" else "Think harder"
                                ) {
                                    showAttachMenu = false
                                    chatViewModel.toggleThinkHarder()
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            if (!uiState.thinkHarder) "Think harder: on" else "Think harder: off"
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        // Text Field
                        Box(modifier = Modifier.weight(1f)) {
                            if (inputText.isEmpty()) {
                                Text(
                                    text = when {
                                        isListening -> "Listening..."
                                        uiState.imageMode == "create" -> "কেমন ছবি চাও লিখো..."
                                        uiState.imageMode == "edit" -> "কী বদলাতে চাও লিখো..."
                                        else -> "Ask FAST AI"
                                    },
                                    color = if (isListening) NeonCyan else TextTertiary,
                                    fontSize = 13.sp
                                )
                            }
                            BasicTextField(
                                value = inputText,
                                onValueChange = { inputText = it },
                                textStyle = TextStyle(
                                    color = TextPrimary,
                                    fontSize = 14.sp
                                ),
                                cursorBrush = SolidColor(NeonCyan),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("chat_input_text_field")
                            )
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        // Mic Dictation Button
                        IconButton(
                            onClick = {
                                if (isListening) {
                                    voiceManager.stopListening()
                                } else {
                                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                        voiceManager.startListening(secureStorage.getSpeechLanguage())
                                    } else {
                                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_voice),
                                contentDescription = "Dictate Speech",
                                tint = if (isListening) NeonPink else TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        // v2.2 prototype green voice button (.vbtn):
                        // text/attachment present -> send; empty -> Live Voice.
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(NeonCyan)
                                .clickable {
                                    if (inputText.isNotBlank() || uiState.attachedImagesBase64.isNotEmpty()) {
                                        val textToSend = inputText
                                        inputText = ""
                                        if (uiState.imageMode != null) {
                                            chatViewModel.sendImageRequest(textToSend)
                                        } else {
                                            chatViewModel.sendMessage(textToSend)
                                        }
                                    } else if (voiceSessionActive) {
                                        VoiceSessionService.stop(context)
                                    } else {
                                        startVoiceSession()
                                    }
                                }
                                .testTag("chat_voice_send_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (inputText.isNotBlank() ||
                                    uiState.attachedImagesBase64.isNotEmpty()
                                ) "↑" else "〰",
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                }
            }
        }

        // v2.2 prototype Live Voice screen (full screen, exactly as demo):
        // top menu / sliders (character switch), green orb character,
        // "Listening…", timer, "Voice: <name>", bottom pill + mute + end.
        // Screen-share button added here per user order.
        if (voiceSessionActive) {
            val activeCharacterId by
                ai.antigem.fastai.data.local.AppSettings.activeCharacterId.collectAsState()
            val switchCounter by
                ai.antigem.fastai.data.local.AppSettings.characterSwitchCounter.collectAsState()
            val activeCharacter =
                ai.antigem.fastai.data.character.Characters.byId(activeCharacterId)
            val userCaption by VoiceSessionState.userCaption.collectAsState()
            val assistantCaption by VoiceSessionState.assistantCaption.collectAsState()
            val isMuted by VoiceSessionState.isMuted.collectAsState()
            var elapsedSec by remember { mutableStateOf(0) }
            LaunchedEffect(voiceSessionActive) {
                elapsedSec = 0
                while (true) {
                    kotlinx.coroutines.delay(1000)
                    elapsedSec++
                }
            }
            val voiceUiState = when {
                isMuted -> ai.antigem.fastai.ui.components.VoiceUiState.PROCESSING
                voiceListening -> ai.antigem.fastai.ui.components.VoiceUiState.LISTENING
                voiceSpeaking -> ai.antigem.fastai.ui.components.VoiceUiState.SPEAKING
                else -> ai.antigem.fastai.ui.components.VoiceUiState.PROCESSING
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BackgroundDark)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .testTag("voice_screen"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .shadow(2.dp, CircleShape)
                            .clip(CircleShape)
                            .background(SurfaceDark)
                            .clickable { scope.launch { drawerState.open() } },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_menu),
                            contentDescription = "Menu",
                            tint = TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    // v2.5: mascot companion on the Live Voice screen —
                    // lip-syncs with the real playback amplitude.
                    FastAiMascot(
                        state = mascotState,
                        speakingLevel = playbackLevel,
                        modifier = Modifier
                            .size(56.dp)
                            .testTag("live_mascot")
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .shadow(2.dp, CircleShape)
                            .clip(CircleShape)
                            .background(SurfaceDark)
                            .clickable { onNavigateToCharacters() },
                        contentAlignment = Alignment.Center
                    ) { Text(text = "🎚", fontSize = 19.sp) }
                }
                Spacer(modifier = Modifier.height(48.dp))
                // Green orb with the alive animated character inside.
                Box(
                    modifier = Modifier
                        .size(240.dp)
                        .clip(CircleShape)
                        .background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(Color(0xFF00B967), Color(0xFFD9F5E6), Color(0xFFA7E3C3))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    androidx.compose.animation.AnimatedContent(
                        targetState = activeCharacter,
                        transitionSpec = {
                            (androidx.compose.animation.fadeIn(
                                androidx.compose.animation.core.tween(450)
                            ) + androidx.compose.animation.scaleIn(
                                initialScale = 0.92f,
                                animationSpec = androidx.compose.animation.core.tween(450)
                            )) togetherWith androidx.compose.animation.fadeOut(
                                androidx.compose.animation.core.tween(300)
                            )
                        },
                        label = "character_switch"
                    ) { character ->
                        ai.antigem.fastai.ui.components.AnimatedCharacter(
                            character = character,
                            state = voiceUiState,
                            modifier = Modifier.size(210.dp),
                            entranceKey = "${character.id}-$switchCounter",
                            showName = false,
                            compact = true
                        )
                    }
                }
                Spacer(modifier = Modifier.height(34.dp))
                Text(
                    text = when {
                        isMuted -> "Muted"
                        voiceSpeaking -> "Speaking…"
                        voiceListening -> "Listening…"
                        else -> voiceStatus.ifBlank { "Listening…" }
                    },
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = "%02d:%02d".format(elapsedSec / 60, elapsedSec % 60),
                    fontSize = 20.sp,
                    color = TextSecondary
                )
                Text(
                    text = "Voice: ${activeCharacter.nameEn}",
                    fontSize = 14.sp,
                    color = TextSecondary
                )
                if (liveNote.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isGeminiLive) SuccessGreen.copy(alpha = 0.15f)
                                else Color(0xFFEF4444).copy(alpha = 0.12f)
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("live_status_banner")
                    ) {
                        Text(text = liveNote, fontSize = 12.sp, color = TextPrimary)
                    }
                }
                if (userCaption.isNotBlank() || assistantCaption.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(SurfaceDark)
                            .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("live_captions")
                    ) {
                        if (userCaption.isNotBlank()) {
                            Text(
                                text = "${appStrings.captionYou}: $userCaption",
                                fontSize = 13.sp, color = TextPrimary, maxLines = 3
                            )
                        }
                        if (assistantCaption.isNotBlank()) {
                            Text(
                                text = "${activeCharacter.nameEn}: $assistantCaption",
                                fontSize = 13.sp, color = NeonCyan, maxLines = 4
                            )
                        }
                    }
                }
                if (isScreenSharing) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "🔴 স্ক্রিন শেয়ার চলছে — character তোমার স্ক্রিন দেখতে পাচ্ছে",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFEF4444),
                        modifier = Modifier.testTag("screen_share_indicator")
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                // Screen share (user order) — inside the voice screen.
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(
                            if (isScreenSharing) Color(0xFFEF4444).copy(alpha = 0.15f)
                            else SurfaceDark
                        )
                        .border(
                            1.dp,
                            if (isScreenSharing) Color(0xFFEF4444) else CardBorder,
                            RoundedCornerShape(99.dp)
                        )
                        .clickable {
                            if (isScreenSharing) {
                                VoiceSessionService.stopScreenShare(context)
                            } else {
                                val manager = context.getSystemService(
                                    android.media.projection.MediaProjectionManager::class.java
                                )
                                if (manager != null) {
                                    screenShareLauncher.launch(
                                        manager.createScreenCaptureIntent()
                                    )
                                }
                            }
                        }
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                        .testTag("screen_share_button")
                ) {
                    Text(
                        text = if (isScreenSharing) "⏹ স্ক্রিন বন্ধ করো" else "🖥 স্ক্রিন শেয়ার",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isScreenSharing) Color(0xFFEF4444) else TextPrimary
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                // Bottom bar: pill + mute + end (prototype .bar2)
                Row(
                    modifier = Modifier.fillMaxWidth().imePadding(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(SurfaceDark)
                            .border(1.dp, CardBorder, RoundedCornerShape(99.dp))
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "+", fontSize = 20.sp, color = TextSecondary)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(text = "Ask FAST AI", fontSize = 15.sp, color = TextTertiary)
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .shadow(2.dp, CircleShape)
                            .clip(CircleShape)
                            .background(if (isMuted) Color(0xFFDDDDDD) else SurfaceDark)
                            .clickable {
                                VoiceSessionService.setMuted(context, !isMuted)
                            }
                            .testTag("voice_mute_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = if (isMuted) "🔇" else "🎙", fontSize = 19.sp)
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .shadow(2.dp, CircleShape)
                            .clip(CircleShape)
                            .background(Color(0xFF111111))
                            .clickable { VoiceSessionService.stop(context) }
                            .testTag("voice_end_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "✕", fontSize = 19.sp,
                            color = Color.White, fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun ActionText(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        fontSize = 11.sp,
        color = NeonCyan,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(4.dp)
    )
}

/** Save an in-chat result image (local file) into Pictures/FastAI. */
private fun saveChatImageToGallery(
    context: android.content.Context,
    path: String
): Boolean {
    return try {
        val file = java.io.File(path)
        if (!file.exists()) return false
        val mime = when (file.extension.lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            else -> "image/png"
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            val values = android.content.ContentValues().apply {
                put(
                    android.provider.MediaStore.Images.Media.DISPLAY_NAME,
                    "FastAI_${System.currentTimeMillis()}.${file.extension}"
                )
                put(android.provider.MediaStore.Images.Media.MIME_TYPE, mime)
                put(
                    android.provider.MediaStore.Images.Media.RELATIVE_PATH,
                    android.os.Environment.DIRECTORY_PICTURES + "/FastAI"
                )
                put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(
                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
            ) ?: return false
            context.contentResolver.openOutputStream(uri)?.use {
                it.write(file.readBytes())
            } ?: return false
            values.clear()
            values.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
            true
        } else {
            val dir = context.getExternalFilesDir(
                android.os.Environment.DIRECTORY_PICTURES
            ) ?: return false
            file.copyTo(java.io.File(dir, file.name), overwrite = true)
            true
        }
    } catch (_: Exception) {
        false
    }
}

private fun shareChatImage(context: android.content.Context, path: String) {
    try {
        val src = java.io.File(path)
        if (!src.exists()) return
        val dir = java.io.File(context.cacheDir, "shared_images").apply { mkdirs() }
        val file = java.io.File(dir, src.name)
        src.copyTo(file, overwrite = true)
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context, context.packageName + ".fileprovider", file
        )
        val mime = when (src.extension.lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            else -> "image/png"
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "ছবি Share করো"))
    } catch (_: Exception) {
        Toast.makeText(context, "Share হয়নি", Toast.LENGTH_SHORT).show()
    }
}
