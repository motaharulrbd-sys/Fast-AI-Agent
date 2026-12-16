package ai.antigem.fastai.ui.screens

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import ai.antigem.fastai.ui.components.GlassImagePreviewBar
import ai.antigem.fastai.ui.components.extendBelowNavigationBar
import ai.antigem.fastai.ui.theme.BackgroundDark
import ai.antigem.fastai.ui.theme.CardBorder
import ai.antigem.fastai.ui.theme.NeonCyan
import ai.antigem.fastai.ui.theme.SurfaceDark
import ai.antigem.fastai.ui.theme.SurfaceVariantDark
import ai.antigem.fastai.ui.theme.TextPrimary
import ai.antigem.fastai.ui.theme.TextSecondary
import ai.antigem.fastai.ui.theme.TextTertiary
import ai.antigem.fastai.viewmodel.BuilderMessage
import ai.antigem.fastai.viewmodel.BuilderMode
import ai.antigem.fastai.viewmodel.WebsiteBuilderViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * v2.4 Minimal Professional Studio (user-approved plan 2026-12-12).
 * Dashboard (FAST AI Studio) → Studio workspace with bottom tabs:
 * AI Assistant (chat build/revise) / Preview or Files / Publish.
 * Hybrid publishing: manual ZIP for Netlify drag-drop, or automated
 * publish with the user's own Netlify token. All real, nothing fake.
 */
private enum class StudioTab { ASSISTANT, WORKSPACE, PUBLISH }
private enum class PreviewDevice(val label: String, val widthDp: Int) {
    MOBILE("📱 Mobile", 380), TABLET("💻 Tablet", 700), DESKTOP("🖥 Desktop", 1100)
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebsiteBuilderScreen(
    websiteBuilderViewModel: WebsiteBuilderViewModel = viewModel(),
    onNavigateBack: () -> Unit,
    onNavigateToSettings: () -> Unit = {},
    onNavigateToApiHub: () -> Unit = onNavigateToSettings,
    initialMode: BuilderMode = BuilderMode.WEBSITE
) {
    val uiState by websiteBuilderViewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var expandedHtml by remember { mutableStateOf<String?>(null) }
    var tab by remember { mutableStateOf(StudioTab.ASSISTANT) }
    var device by remember { mutableStateOf(PreviewDevice.MOBILE) }
    var showRename by remember { mutableStateOf(false) }
    var editingFile by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showBuildInfo by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        websiteBuilderViewModel.setMode(initialMode)
        websiteBuilderViewModel.refreshKeyState()
    }
    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            websiteBuilderViewModel.clearError()
        }
    }
    LaunchedEffect(uiState.statusMessage) {
        uiState.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            websiteBuilderViewModel.clearStatus()
        }
    }
    // v2.5.1: keyboard open -> keep last builder message visible and
    // hide the bottom tab bar so the input sits directly on the
    // keyboard (attached, no floating gap).
    val imeBottomPx = WindowInsets.ime.getBottom(LocalDensity.current)
    val imeVisible = imeBottomPx > 0
    LaunchedEffect(imeVisible) {
        if (imeVisible && uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.size - 1)
        }
    }
    LaunchedEffect(uiState.messages.size, uiState.isGenerating) {
        val count = uiState.messages.size + if (uiState.isGenerating) 1 else 0
        if (count > 0) listState.animateScrollToItem(count - 1)
    }

    // v2.5: select up to 10 pictures at once; thumbnails preview above
    // the composer with a small ✕ each, no extra text inserted.
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val images = withContext(Dispatchers.IO) {
                    uris.take(10).mapNotNull { uri ->
                        runCatching {
                            val bytes = context.contentResolver
                                .openInputStream(uri)
                                ?.use { it.readBytes() } ?: return@runCatching null
                            val bitmap = BitmapFactory.decodeByteArray(
                                bytes, 0, bytes.size
                            ) ?: return@runCatching null
                            val maxSide = 800
                            val scale = minOf(
                                1f,
                                maxSide.toFloat() /
                                    maxOf(bitmap.width, bitmap.height)
                            )
                            val scaled = if (scale < 1f) Bitmap.createScaledBitmap(
                                bitmap,
                                (bitmap.width * scale).toInt().coerceAtLeast(1),
                                (bitmap.height * scale).toInt().coerceAtLeast(1),
                                true
                            ) else bitmap
                            val out = ByteArrayOutputStream()
                            scaled.compress(Bitmap.CompressFormat.JPEG, 80, out)
                            "data:image/jpeg;base64," +
                                Base64.encodeToString(
                                    out.toByteArray(), Base64.NO_WRAP
                                )
                        }.getOrNull()
                    }
                }
                if (images.isNotEmpty()) {
                    val startIndex = uiState.pendingImages.size
                    websiteBuilderViewModel.addPendingImages(
                        images.mapIndexed { i, dataUri ->
                            ai.antigem.fastai.viewmodel.BuilderPendingImage(
                                "ছবি ${startIndex + i + 1}", dataUri
                            )
                        }
                    )
                }
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = BackgroundDark,
        // v2.5.1: root Scaffold already pads system bars; counting
        // the navigation-bar inset twice made the input float above
        // the keyboard.
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        if (uiState.showDashboard) {
            StudioDashboard(
                uiState = uiState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .extendBelowNavigationBar()
                    .windowInsetsPadding(
                        WindowInsets.ime.union(WindowInsets.navigationBars)
                    ),
                onBack = onNavigateBack,
                onGenerate = { mode, prompt ->
                    tab = StudioTab.ASSISTANT
                    websiteBuilderViewModel.generateFromDashboard(mode, prompt)
                },
                onCreate = { mode ->
                    tab = StudioTab.ASSISTANT
                    websiteBuilderViewModel.newProject(mode)
                },
                onOpenProject = { project ->
                    tab = StudioTab.ASSISTANT
                    websiteBuilderViewModel.openProject(project)
                }
            )
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                // v2.5.1: reclaim root nav-bar padding, then ride
                // the IME inset so the builder input rises smoothly
                // and attaches directly above the keyboard.
                .extendBelowNavigationBar()
                .windowInsetsPadding(
                    WindowInsets.ime.union(WindowInsets.navigationBars)
                )
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            // Studio header: back to dashboard / project name / Save / Export
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircleIconButton("←") { websiteBuilderViewModel.openDashboard() }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        uiState.projectName.ifBlank { "FAST AI Studio" },
                        fontSize = 17.sp, fontWeight = FontWeight.Bold,
                        color = TextPrimary, maxLines = 1,
                        modifier = Modifier.clickable { showRename = true }
                    )
                    Text(
                        "● NVIDIA Nemotron 3 Ultra (OpenRouter free) · নাম বদলাতে চাপ দাও",
                        fontSize = 10.sp, color = NeonCyan,
                        fontWeight = FontWeight.Bold, maxLines = 1
                    )
                }
                SmallPillButton("💾 Save") {
                    websiteBuilderViewModel.saveCurrentProject()
                }
                Spacer(Modifier.width(6.dp))
                SmallPillButton("⬇ Export") {
                    uiState.currentResult?.let {
                        websiteBuilderViewModel.downloadZip(it) { }
                    } ?: websiteBuilderViewModel.saveCurrentProject()
                }
            }

            Spacer(Modifier.height(10.dp))

            // Mode selector: Website / Android App / Web App
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BuilderMode.values().forEach { mode ->
                    val selected = uiState.mode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(99.dp))
                            .background(if (selected) NeonCyan else SurfaceDark)
                            .border(
                                1.dp,
                                if (selected) NeonCyan else CardBorder,
                                RoundedCornerShape(99.dp)
                            )
                            .clickable { websiteBuilderViewModel.setMode(mode) }
                            .padding(vertical = 9.dp)
                            .testTag("builder_mode_${mode.name}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "${mode.emoji} ${mode.label}",
                            fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            color = if (selected) Color.White else TextPrimary
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            if (!uiState.hasOpenRouterKey) {
                KeyPromptCard { onNavigateToApiHub() }
                Spacer(Modifier.height(10.dp))
            }

            // v2.5: one-tap retry when a generation failed/incomplete.
            if (uiState.errorMessage != null && !uiState.isGenerating) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(NeonCyan)
                        .clickable { websiteBuilderViewModel.retryLast() }
                        .padding(vertical = 12.dp)
                        .testTag("builder_retry_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "🔄 আবার চেষ্টা করো",
                        fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
                Spacer(Modifier.height(10.dp))
            }

            // Tab content
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    StudioTab.ASSISTANT -> AssistantTab(
                        uiState = uiState,
                        listState = listState,
                        input = input,
                        onInputChange = { input = it },
                        onSend = {
                            websiteBuilderViewModel.send(input)
                            input = ""
                        },
                        onPickImage = { imagePicker.launch("image/*") },
                        onRemoveImage = {
                            websiteBuilderViewModel.removePendingImage(it)
                        },
                        onCancel = { websiteBuilderViewModel.cancelGeneration() },
                        onExpandPreview = { expandedHtml = it },
                        onDownloadZip = {
                            websiteBuilderViewModel.downloadZip(it) { }
                        },
                        onGoPublish = { tab = StudioTab.PUBLISH }
                    )
                    StudioTab.WORKSPACE -> WorkspaceTab(
                        uiState = uiState,
                        device = device,
                        onDeviceChange = { device = it },
                        onUndo = { websiteBuilderViewModel.undoVersion() },
                        onRedo = { websiteBuilderViewModel.redoVersion() },
                        onPickImage = { imagePicker.launch("image/*") },
                        onExpandPreview = { expandedHtml = it },
                        onDownloadZip = {
                            websiteBuilderViewModel.downloadZip(it) { }
                        },
                        onEditFile = { path, content ->
                            editingFile = path to content
                        },
                        onBuildInfo = { showBuildInfo = true }
                    )
                    StudioTab.PUBLISH -> PublishTab(
                        uiState = uiState,
                        onDownloadZip = {
                            uiState.currentResult?.let {
                                websiteBuilderViewModel.downloadZip(it) { }
                            }
                        },
                        onSaveToken = {
                            websiteBuilderViewModel.saveNetlifyToken(it)
                        },
                        onDeleteToken = {
                            websiteBuilderViewModel.deleteNetlifyToken()
                        },
                        onPublish = { websiteBuilderViewModel.publishToNetlify() }
                    )
                }
            }

            // Bottom navigation (mobile-first). Hidden while the
            // keyboard is open so the input bar attaches directly
            // to the keyboard instead of floating above the tabs.
            if (!imeVisible) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(SurfaceDark)
                    .border(1.dp, CardBorder, RoundedCornerShape(18.dp))
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BottomTab(
                    "💬 AI Assistant", tab == StudioTab.ASSISTANT,
                    Modifier.weight(1f)
                ) { tab = StudioTab.ASSISTANT }
                BottomTab(
                    if (uiState.mode == BuilderMode.ANDROID) "📁 Files"
                    else "👁 Preview",
                    tab == StudioTab.WORKSPACE,
                    Modifier.weight(1f)
                ) { tab = StudioTab.WORKSPACE }
                if (uiState.mode != BuilderMode.ANDROID) {
                    BottomTab(
                        "🚀 Publish", tab == StudioTab.PUBLISH,
                        Modifier.weight(1f)
                    ) { tab = StudioTab.PUBLISH }
                }
            }
            }
        }
    }

    if (showRename) {
        var name by remember { mutableStateOf(uiState.projectName) }
        AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text("প্রজেক্টের নাম") },
            text = {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    placeholder = { Text("যেমন: আমার দোকানের ওয়েবসাইট") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    websiteBuilderViewModel.renameProject(name)
                    showRename = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRename = false }) { Text("বাতিল") }
            }
        )
    }

    editingFile?.let { (path, content) ->
        var text by remember(path) { mutableStateOf(content) }
        Dialog(
            onDismissRequest = { editingFile = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BackgroundDark)
                    .padding(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        path, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        color = TextPrimary, modifier = Modifier.weight(1f),
                        maxLines = 2
                    )
                    SmallPillButton("💾 Save") {
                        websiteBuilderViewModel.updateProjectFile(path, text)
                        editingFile = null
                    }
                    Spacer(Modifier.width(6.dp))
                    CircleIconButton("✕") { editingFile = null }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    modifier = Modifier.fillMaxSize(),
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontSize = 12.sp,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = CardBorder,
                        unfocusedBorderColor = CardBorder,
                        cursorColor = NeonCyan
                    )
                )
            }
        }
    }

    if (showBuildInfo) {
        AlertDialog(
            onDismissRequest = { showBuildInfo = false },
            title = { Text("APK / AAB Build") },
            text = {
                Text(
                    "সত্যি কথা: ফোনের ভিতরে APK কম্পাইল করা যায় না, তাই " +
                        "এখানে ভুয়া Build বাটন বা ভুয়া progress দেখাব না।\n\n" +
                        "আসল উপায়: ⬇ ZIP নামিয়ে প্রজেক্টটা GitHub-এ তুলে " +
                        "GitHub Actions (ক্লাউড বিল্ড) চালালে সত্যিকারের APK " +
                        "তৈরি হবে — Fast AI অ্যাপটাও এভাবেই বিল্ড হয়। " +
                        "ZIP-এর README-তে ধাপগুলো লেখা আছে।"
                )
            },
            confirmButton = {
                TextButton(onClick = { showBuildInfo = false }) {
                    Text("বুঝেছি")
                }
            }
        )
    }

    expandedHtml?.let { html ->
        Dialog(
            onDismissRequest = { expandedHtml = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BackgroundDark)
                    .padding(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "👁 Preview", fontSize = 16.sp,
                        fontWeight = FontWeight.Bold, color = TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    CircleIconButton("✕") { expandedHtml = null }
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                ) {
                    BuilderWebView(html = html, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}

// ---------------------------------------------------------------------
// Dashboard
// ---------------------------------------------------------------------

@Composable
private fun StudioDashboard(
    uiState: ai.antigem.fastai.viewmodel.WebsiteBuilderUiState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    onGenerate: (BuilderMode, String) -> Unit,
    onCreate: (BuilderMode) -> Unit,
    onOpenProject: (ai.antigem.fastai.viewmodel.BuilderProject) -> Unit
) {
    var prompt by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(uiState.mode) }
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("studio_dashboard")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircleIconButton("←", onBack)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    "FAST AI Studio", fontSize = 21.sp,
                    fontWeight = FontWeight.Bold, color = TextPrimary
                )
                Text(
                    "● NVIDIA Nemotron 3 Ultra (OpenRouter free)",
                    fontSize = 11.sp, color = NeonCyan,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(Modifier.height(26.dp))
        Text(
            "What would you like to create today?",
            fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "আজ কী বানাতে চাও? নিচে লিখে Generate চাপ দাও — ওয়েবসাইট, " +
                "Android অ্যাপ বা ওয়েব অ্যাপ, AI বানিয়ে দেবে।",
            fontSize = 13.sp, color = TextSecondary
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BuilderMode.values().forEach { m ->
                val selected = mode == m
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(if (selected) NeonCyan else SurfaceDark)
                        .border(
                            1.dp, if (selected) NeonCyan else CardBorder,
                            RoundedCornerShape(99.dp)
                        )
                        .clickable { mode = m }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        "${m.emoji} ${m.label}", fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) Color.White else TextPrimary
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = prompt, onValueChange = { prompt = it },
            placeholder = { Text("Describe your idea… / তোমার আইডিয়া লেখো…") },
            modifier = Modifier.fillMaxWidth().testTag("studio_prompt"),
            minLines = 2, maxLines = 4,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                focusedBorderColor = NeonCyan,
                unfocusedBorderColor = CardBorder,
                cursorColor = NeonCyan
            )
        )
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(99.dp))
                .background(NeonCyan)
                .clickable { onGenerate(mode, prompt) }
                .padding(vertical = 14.dp)
                .testTag("studio_generate"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "✨ Generate", fontSize = 15.sp, fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }

        Spacer(Modifier.height(26.dp))
        Text(
            "Create a project", fontSize = 16.sp,
            fontWeight = FontWeight.Bold, color = TextPrimary
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CreateCard(
                "🌐", "Website", "Build a website with AI",
                Modifier.weight(1f)
            ) { onCreate(BuilderMode.WEBSITE) }
            CreateCard(
                "📱", "Android App", "Create Android projects",
                Modifier.weight(1f)
            ) { onCreate(BuilderMode.ANDROID) }
        }
        Spacer(Modifier.height(10.dp))
        CreateCard(
            "💻", "Web App", "Interactive tools, dashboards, games",
            Modifier.fillMaxWidth()
        ) { onCreate(BuilderMode.WEB_APP) }

        Spacer(Modifier.height(26.dp))
        Text(
            "Recent Projects", fontSize = 16.sp,
            fontWeight = FontWeight.Bold, color = TextPrimary
        )
        Spacer(Modifier.height(10.dp))
        if (uiState.projects.isEmpty()) {
            Text(
                "এখনো কোনো প্রজেক্ট নেই। উপরে আইডিয়া লিখে প্রথমটা বানাও।",
                fontSize = 13.sp, color = TextSecondary
            )
        } else {
            val fmt = remember {
                SimpleDateFormat("dd MMM, hh:mm a", Locale.ENGLISH)
            }
            uiState.projects.forEach { project ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceDark)
                        .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                        .clickable { onOpenProject(project) }
                        .padding(14.dp)
                        .testTag("recent_project_${project.id}")
                ) {
                    Text(project.mode.emoji, fontSize = 22.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            project.name, fontSize = 14.sp,
                            fontWeight = FontWeight.Bold, color = TextPrimary,
                            maxLines = 1
                        )
                        Text(
                            "${project.mode.label} Project · " +
                                fmt.format(Date(project.updatedAt)) +
                                (project.publishedUrl?.let { " · 🚀 Live" } ?: ""),
                            fontSize = 11.sp, color = TextSecondary, maxLines = 1
                        )
                    }
                    Text("›", fontSize = 20.sp, color = TextTertiary)
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun CreateCard(
    icon: String, title: String, subtitle: String,
    modifier: Modifier = Modifier, onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceDark)
            .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(16.dp)
    ) {
        Text(icon, fontSize = 26.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            title, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            color = TextPrimary
        )
        Spacer(Modifier.height(2.dp))
        Text(subtitle, fontSize = 12.sp, color = TextSecondary)
    }
}

// ---------------------------------------------------------------------
// AI Assistant tab (chat build / revise)
// ---------------------------------------------------------------------

private fun bnDigits(n: Int): String =
    n.toString().map { c -> if (c.isDigit()) "০১২৩৪৫৬৭৮৯"[c - '0'] else c }.joinToString("")

/**
 * v2.4.1 generation loading card (user instructions 2026-12-12):
 * live blueprint/wireframe animation with shimmer sweep, smooth
 * progress bar + percentage (estimated from streamed content,
 * capped at 95% until generation really finishes), step status
 * with checkmarks, rotating positive messages + micro tips, and
 * the cancel button on the right. No raw character count, no
 * negative "slow free model" text.
 */
@Composable
private fun GenerationLoadingCard(
    progressChars: Int,
    mode: BuilderMode,
    onCancel: () -> Unit
) {
    // Estimated progress: total length is unknown while streaming,
    // so ease toward 95% as content arrives; 100% only on completion
    // (this card leaves composition then).
    val target = (1f - kotlin.math.exp(-progressChars / 9000f)).coerceIn(0.04f, 0.95f)
    val progress by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 700),
        label = "genProgress"
    )
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(3500)
            tick++
        }
    }
    var shimmer by remember { mutableStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            val start = System.currentTimeMillis()
            while (System.currentTimeMillis() - start < 1800) {
                shimmer = (System.currentTimeMillis() - start) / 1800f
                kotlinx.coroutines.delay(40)
            }
            kotlinx.coroutines.delay(500)
        }
    }
    val messages = listOf(
        "আপনার ডিজাইনটি যত্নসহকারে তৈরি হচ্ছে...",
        "রঙ আর লেআউট মিলিয়ে সাজানো হচ্ছে...",
        "প্রতিটা অংশ নিখুঁত করার চেষ্টা চলছে...",
        "আর একটু অপেক্ষা, সুন্দর কিছু আসছে..."
    )
    val tips = listOf(
        "💡 টিপস: তৈরি হওয়ার পর চ্যাটে বললেই রঙ বা ডিজাইন বদলে দেবে।",
        "💡 টিপস: নিজের ছবি পাঠালে সেটা ওয়েবসাইটে বসিয়ে দেবে।",
        "💡 টিপস: Preview-তে Mobile/Tablet/Desktop তিন ভিউই দেখা যায়।",
        "💡 টিপস: পছন্দ না হলে Undo দিয়ে আগের ভার্সনে ফিরতে পারবে।",
        "💡 টিপস: Publish ট্যাব থেকে সরাসরি লাইভ লিংক পাওয়া যায়।"
    )
    val stages = listOf(
        "ধাপ ১: লেআউট ও থিম তৈরি হচ্ছে",
        "ধাপ ২: কম্পোনেন্ট ও ফর্ম সাজানো হচ্ছে",
        "ধাপ ৩: ইন্টারঅ্যাকশন ও ফাইনাল প্রিভিউ রেডি হচ্ছে"
    )
    val activeStage = when {
        progress < 0.35f -> 0
        progress < 0.75f -> 1
        else -> 2
    }
    val accent = NeonCyan
    val blockColor = SurfaceVariantDark
    val lineColor = CardBorder
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SurfaceDark)
            .border(1.dp, CardBorder, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("generation_loading")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = accent, strokeWidth = 2.dp
            )
            Spacer(Modifier.width(10.dp))
            Text(
                messages[tick % messages.size],
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Text(
                "✕ বাতিল", fontSize = 13.sp,
                fontWeight = FontWeight.Bold, color = accent,
                modifier = Modifier.clickable { onCancel() }
            )
        }
        Spacer(Modifier.height(12.dp))
        // Live blueprint / wireframe with shimmer sweep
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(blockColor.copy(alpha = 0.35f))
        ) {
            val w = size.width
            val h = size.height
            val pad = w * 0.05f
            fun block(x: Float, y: Float, bw: Float, bh: Float, at: Float, color: Color) {
                val a = ((progress - at) / 0.12f).coerceIn(0f, 1f)
                if (a > 0f) {
                    drawRoundRect(
                        color = color.copy(alpha = a),
                        topLeft = Offset(x, y),
                        size = Size(bw, bh),
                        cornerRadius = CornerRadius(8f, 8f)
                    )
                }
            }
            // header bar + logo dot + nav pills
            block(pad, h * 0.07f, w - pad * 2, h * 0.11f, 0.02f, lineColor)
            block(pad + 8f, h * 0.095f, h * 0.06f, h * 0.06f, 0.06f, accent)
            block(w * 0.62f, h * 0.10f, w * 0.12f, h * 0.05f, 0.10f, blockColor)
            block(w * 0.78f, h * 0.10f, w * 0.12f, h * 0.05f, 0.14f, blockColor)
            // hero block + title lines
            block(pad, h * 0.24f, w - pad * 2, h * 0.26f, 0.18f, accent.copy(alpha = 0.35f))
            block(pad + 14f, h * 0.32f, w * 0.55f, h * 0.055f, 0.26f, accent)
            block(pad + 14f, h * 0.41f, w * 0.40f, h * 0.04f, 0.32f, lineColor)
            // input box + button
            block(pad, h * 0.56f, w * 0.62f, h * 0.11f, 0.40f, blockColor)
            block(w * 0.70f, h * 0.56f, w * 0.25f, h * 0.11f, 0.48f, accent)
            // cards row
            block(pad, h * 0.74f, w * 0.28f, h * 0.19f, 0.56f, blockColor)
            block(w * 0.36f, h * 0.74f, w * 0.28f, h * 0.19f, 0.64f, blockColor)
            block(w * 0.67f, h * 0.74f, w * 0.28f, h * 0.19f, 0.72f, blockColor)
            // shimmer / scanner sweep
            val sweepX = -w * 0.25f + shimmer * w * 1.5f
            drawRect(
                color = accent.copy(alpha = 0.10f),
                topLeft = Offset(sweepX, 0f),
                size = Size(w * 0.22f, h)
            )
            drawRect(
                color = accent.copy(alpha = 0.35f),
                topLeft = Offset(sweepX + w * 0.22f, 0f),
                size = Size(2.5f, h)
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(8.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(blockColor)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(8.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(accent)
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                "${bnDigits((progress * 100).toInt())}%",
                fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accent
            )
        }
        Spacer(Modifier.height(10.dp))
        stages.forEachIndexed { index, label ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 2.dp)
            ) {
                Text(
                    when {
                        index < activeStage -> "✓"
                        index == activeStage -> "●"
                        else -> "○"
                    },
                    fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    color = if (index <= activeStage) accent else TextSecondary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    label, fontSize = 12.5.sp,
                    color = if (index <= activeStage) TextPrimary else TextSecondary,
                    fontWeight = if (index == activeStage) FontWeight.SemiBold
                    else FontWeight.Normal
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            tips[tick % tips.size],
            fontSize = 11.5.sp, color = TextSecondary
        )
    }
}

@Composable
private fun AssistantTab(
    uiState: ai.antigem.fastai.viewmodel.WebsiteBuilderUiState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    input: String,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onPickImage: () -> Unit,
    onRemoveImage: (Int) -> Unit,
    onCancel: () -> Unit,
    onExpandPreview: (String) -> Unit,
    onDownloadZip: (BuilderMessage) -> Unit,
    onGoPublish: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (uiState.messages.isEmpty()) {
                item {
                    Column(modifier = Modifier.padding(top = 24.dp)) {
                        Text(
                            when (uiState.mode) {
                                BuilderMode.WEBSITE ->
                                    "কী ওয়েবসাইট বানাতে চাও, চ্যাটে বলো 👇"
                                BuilderMode.ANDROID ->
                                    "কী Android অ্যাপ বানাতে চাও, চ্যাটে বলো 👇"
                                BuilderMode.WEB_APP ->
                                    "কী ওয়েব অ্যাপ বানাতে চাও, চ্যাটে বলো 👇"
                            },
                            fontSize = 16.sp, fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "যেমন: \"আমার দোকানের ওয়েবসাইট বানাও\" — ছবি পাঠালে " +
                                "সেই ছবি বসিয়ে দেবে। তৈরি হলে Preview ট্যাবে " +
                                "দেখবে, বদলাতে চাইলে আবার চ্যাটে বলবে।",
                            fontSize = 13.sp, color = TextSecondary
                        )
                    }
                }
            }
            items(uiState.messages, key = { it.id }) { message ->
                BuilderBubble(
                    message = message,
                    onExpandPreview = onExpandPreview,
                    onDownloadZip = { onDownloadZip(message) },
                    onGoPublish = onGoPublish
                )
            }
            if (uiState.isGenerating) {
                item {
                    GenerationLoadingCard(
                        progressChars = uiState.progressChars,
                        mode = uiState.mode,
                        onCancel = onCancel
                    )
                }
            }
        }

        if (uiState.pendingImages.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            // v2.5.1 glassmorphism preview (frosted glass, clean ✕
            // badges, no extra text), same as chat.
            val pendingThumbs = remember(uiState.pendingImages) {
                uiState.pendingImages.map { img ->
                    runCatching {
                        val bytes = Base64.decode(
                            img.dataUri.substringAfter("base64,", ""),
                            Base64.DEFAULT
                        )
                        val opts = BitmapFactory.Options()
                            .apply { inSampleSize = 4 }
                        BitmapFactory.decodeByteArray(
                            bytes, 0, bytes.size, opts
                        )?.asImageBitmap()
                    }.getOrNull()
                }
            }
            GlassImagePreviewBar(
                thumbnails = pendingThumbs,
                onRemove = onRemoveImage
            )
        }

        Spacer(Modifier.height(10.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(99.dp))
                .background(SurfaceDark)
                .border(1.dp, CardBorder, RoundedCornerShape(99.dp))
                .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
        ) {
            Text(
                "＋", fontSize = 20.sp, color = TextPrimary,
                modifier = Modifier.clickable { onPickImage() }
            )
            OutlinedTextField(
                value = input,
                onValueChange = onInputChange,
                placeholder = { Text("কী বানাতে চাও লেখো…", fontSize = 14.sp) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    cursorColor = NeonCyan
                ),
                maxLines = 4,
                modifier = Modifier.weight(1f).testTag("builder_input")
            )
            Text(
                "📷", fontSize = 19.sp,
                modifier = Modifier.clickable { onPickImage() }
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (uiState.isGenerating) CardBorder else NeonCyan)
                    .clickable(enabled = !uiState.isGenerating) { onSend() }
                    .testTag("builder_send"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "↑", fontSize = 19.sp, fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}

// ---------------------------------------------------------------------
// Workspace tab: Preview (website) / Files (android)
// ---------------------------------------------------------------------

@Composable
private fun WorkspaceTab(
    uiState: ai.antigem.fastai.viewmodel.WebsiteBuilderUiState,
    device: PreviewDevice,
    onDeviceChange: (PreviewDevice) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onPickImage: () -> Unit,
    onExpandPreview: (String) -> Unit,
    onDownloadZip: (BuilderMessage) -> Unit,
    onEditFile: (String, String) -> Unit,
    onBuildInfo: () -> Unit
) {
    val result = uiState.currentResult
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
    ) {
        // Toolbar: undo/redo + version + upload + zip
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            SmallPillButton(
                "↩ Undo", enabled = uiState.canUndo, onClick = onUndo
            )
            SmallPillButton(
                "↪ Redo", enabled = uiState.canRedo, onClick = onRedo
            )
            if (uiState.versions.isNotEmpty()) {
                Text(
                    "Version ${uiState.versionIndex + 1}/${uiState.versions.size}",
                    fontSize = 11.sp, color = TextSecondary
                )
            }
            SmallPillButton("📷 ছবি যোগ করো") { onPickImage() }
            if (result != null) {
                SmallPillButton("⬇ ZIP") { onDownloadZip(result) }
            }
        }
        Spacer(Modifier.height(12.dp))

        if (result == null) {
            Text(
                "এখনো কিছু তৈরি হয়নি। AI Assistant ট্যাবে গিয়ে বলো কী বানাতে চাও।",
                fontSize = 14.sp, color = TextSecondary
            )
            return@Column
        }

        result.previewHtml?.let { html ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PreviewDevice.values().forEach { d ->
                    val selected = device == d
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(if (selected) NeonCyan else SurfaceDark)
                            .border(
                                1.dp, if (selected) NeonCyan else CardBorder,
                                RoundedCornerShape(99.dp)
                            )
                            .clickable { onDeviceChange(d) }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            d.label, fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) Color.White else TextPrimary
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = device.widthDp.dp)
                        .fillMaxWidth()
                        .height(520.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                        .testTag("studio_preview")
                ) {
                    BuilderWebView(html = html, modifier = Modifier.fillMaxSize())
                }
            }
            Spacer(Modifier.height(10.dp))
            BuilderActionButton(
                "👁 পুরো স্ক্রিনে দেখো", filled = true,
                modifier = Modifier.fillMaxWidth()
            ) { onExpandPreview(html) }
            Spacer(Modifier.height(6.dp))
            Text(
                "ডিজাইন বদলাতে AI Assistant-এ বলো — যেমন \"রঙটা নীল করো\"। " +
                    "প্রতিটা নতুন ভার্সনে Undo/Redo করা যাবে।",
                fontSize = 11.sp, color = TextTertiary
            )
        }

        result.projectFiles?.let { files ->
            Text(
                "📱 Android প্রজেক্ট — ${files.size}টা ফাইল",
                fontSize = 15.sp, fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "ফাইলে চাপ দিলে কোড দেখা ও এডিট করা যাবে। App icon / " +
                    "splash বদলাতে চাইলে AI Assistant-এ বলো — কোডে বসিয়ে দেবে।",
                fontSize = 12.sp, color = TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            files.forEach { (path, content) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceDark)
                        .border(1.dp, CardBorder, RoundedCornerShape(12.dp))
                        .clickable { onEditFile(path, content) }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text("📄", fontSize = 15.sp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        path, fontSize = 12.sp, color = TextPrimary,
                        modifier = Modifier.weight(1f), maxLines = 2
                    )
                    Text("✎", fontSize = 14.sp, color = TextTertiary)
                }
            }
            result.imageAssets.keys.forEach { name ->
                Text(
                    "🖼 app/src/main/assets/$name (তোমার ছবি)",
                    fontSize = 12.sp, color = TextSecondary,
                    modifier = Modifier.padding(vertical = 3.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BuilderActionButton(
                    "⬇ ZIP নামাও (পুরো প্রজেক্ট)", filled = true,
                    modifier = Modifier.weight(1f)
                ) { onDownloadZip(result) }
                BuilderActionButton(
                    "🔨 Build APK / AAB", filled = false,
                    modifier = Modifier.weight(1f)
                ) { onBuildInfo() }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "APK ফোনে তৈরি হবে না — ZIP ক্লাউড বিল্ডে (GitHub Actions) " +
                    "দিলে আসল APK হবে।",
                fontSize = 11.sp, color = TextTertiary
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

// ---------------------------------------------------------------------
// Publish tab: hybrid (manual ZIP + automated Netlify)
// ---------------------------------------------------------------------

@Composable
private fun PublishTab(
    uiState: ai.antigem.fastai.viewmodel.WebsiteBuilderUiState,
    onDownloadZip: () -> Unit,
    onSaveToken: (String) -> Unit,
    onDeleteToken: () -> Unit,
    onPublish: () -> Unit
) {
    val context = LocalContext.current
    var tokenInput by remember { mutableStateOf("") }
    val hasSite = uiState.currentResult?.previewHtml != null
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
    ) {
        Text(
            "🚀 Publish", fontSize = 17.sp, fontWeight = FontWeight.Bold,
            color = TextPrimary
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "দুইভাবে পাবলিশ করতে পারো — যেটা সুবিধা সেটাই বেছে নাও।",
            fontSize = 13.sp, color = TextSecondary
        )
        uiState.publishStatus?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, fontSize = 13.sp, color = NeonCyan)
        }
        uiState.publishUrl?.let { url ->
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(SurfaceDark)
                    .border(1.dp, NeonCyan, RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                Text(
                    "🌐 তোমার ওয়েবসাইট লাইভ:", fontSize = 13.sp,
                    fontWeight = FontWeight.Bold, color = TextPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(url, fontSize = 14.sp, color = NeonCyan)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BuilderActionButton(
                        "🔗 খুলে দেখো", filled = true,
                        modifier = Modifier.weight(1f)
                    ) {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                            )
                        }
                    }
                    BuilderActionButton(
                        "📋 লিংক কপি", filled = false,
                        modifier = Modifier.weight(1f)
                    ) {
                        val cm = context.getSystemService(
                            Context.CLIPBOARD_SERVICE
                        ) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("url", url))
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Manual option
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SurfaceDark)
                .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Text(
                "১) ম্যানুয়াল — নিজে পাবলিশ করো", fontSize = 15.sp,
                fontWeight = FontWeight.Bold, color = TextPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "ZIP ফাইলটা নামিয়ে Netlify-তে (app.netlify.com) লগইন করে " +
                    "ড্র্যাগ অ্যান্ড ড্রপ করলেই ওয়েবসাইট অনলাইন হয়ে যাবে।",
                fontSize = 13.sp, color = TextSecondary
            )
            Spacer(Modifier.height(12.dp))
            BuilderActionButton(
                "⬇ ZIP ডাউনলোড করো", filled = hasSite,
                modifier = Modifier.fillMaxWidth()
            ) { if (hasSite) onDownloadZip() }
            if (!hasSite) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "আগে AI Assistant-এ ওয়েবসাইটটা তৈরি করো।",
                    fontSize = 11.sp, color = TextTertiary
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Automated option
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SurfaceDark)
                .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                .padding(16.dp)
                .testTag("publish_auto_card")
        ) {
            Text(
                "২) অটোমেটেড — অ্যাপ থেকেই পাবলিশ", fontSize = 15.sp,
                fontWeight = FontWeight.Bold, color = TextPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "তোমার Netlify API token বসালে অ্যাপ সরাসরি তোমার Netlify " +
                    "অ্যাকাউন্টে ওয়েবসাইটটা পাবলিশ করে লাইভ লিংক দেবে। " +
                    "Token বানাতে: Netlify → User settings → Applications → " +
                    "Personal access tokens → New access token।",
                fontSize = 13.sp, color = TextSecondary
            )
            Spacer(Modifier.height(12.dp))
            if (uiState.hasNetlifyToken) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "🔑 Token সেভ আছে ${uiState.netlifyTokenMasked}",
                        fontSize = 13.sp, color = TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "মুছে দাও", fontSize = 12.sp, color = TextTertiary,
                        modifier = Modifier.clickable { onDeleteToken() }
                    )
                }
            } else {
                OutlinedTextField(
                    value = tokenInput, onValueChange = { tokenInput = it },
                    placeholder = { Text("Netlify API token বসাও") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("netlify_token_input"),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = NeonCyan,
                        unfocusedBorderColor = CardBorder,
                        cursorColor = NeonCyan
                    )
                )
                Spacer(Modifier.height(8.dp))
                BuilderActionButton(
                    "💾 Token সেভ করো", filled = false,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    onSaveToken(tokenInput)
                    tokenInput = ""
                }
            }
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(99.dp))
                    .background(
                        if (hasSite && !uiState.isPublishing) NeonCyan
                        else CardBorder
                    )
                    .clickable(enabled = hasSite && !uiState.isPublishing) {
                        onPublish()
                    }
                    .padding(vertical = 14.dp)
                    .testTag("publish_now_button"),
                contentAlignment = Alignment.Center
            ) {
                if (uiState.isPublishing) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color.White, strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "পাবলিশ হচ্ছে…", fontSize = 14.sp,
                            fontWeight = FontWeight.Bold, color = Color.White
                        )
                    }
                } else {
                    Text(
                        "🚀 এখনই পাবলিশ করো", fontSize = 14.sp,
                        fontWeight = FontWeight.Bold, color = Color.White
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Token এনক্রিপ্ট করে তোমার অ্যাকাউন্টেই সেভ থাকে, কাউকে " +
                    "দেখানো হয় না।",
                fontSize = 11.sp, color = TextTertiary
            )
        }
        Spacer(Modifier.height(20.dp))
    }
}

// ---------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------

@Composable
private fun KeyPromptCard(onOpenApiHub: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceVariantDark)
            .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Column {
            Text(
                "🔑 Builder চালাতে OpenRouter ফ্রি key লাগবে",
                fontSize = 14.sp, fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "API Hub-এ \"Builder — OpenRouter (free)\" কার্ডে নিজের " +
                    "ফ্রি key বসাও। টাকা লাগে না, key তোমার অ্যাকাউন্টেই সেভ থাকবে।",
                fontSize = 12.sp, color = TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(NeonCyan)
                    .clickable { onOpenApiHub() }
                    .padding(horizontal = 16.dp, vertical = 9.dp)
            ) {
                Text(
                    "API Hub-এ যাও →", fontSize = 13.sp,
                    fontWeight = FontWeight.Bold, color = Color.White
                )
            }
        }
    }
}

@Composable
private fun CircleIconButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .shadow(2.dp, CircleShape)
            .clip(CircleShape)
            .background(SurfaceDark)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { Text(label, fontSize = 18.sp, color = TextPrimary) }
}

@Composable
private fun SmallPillButton(
    label: String, enabled: Boolean = true, onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(SurfaceDark)
            .border(1.dp, CardBorder, RoundedCornerShape(99.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            label, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            color = if (enabled) TextPrimary else TextTertiary
        )
    }
}

@Composable
private fun BottomTab(
    label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) NeonCyan else Color.Transparent)
            .clickable { onClick() }
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            color = if (selected) Color.White else TextSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun BuilderBubble(
    message: BuilderMessage,
    onExpandPreview: (String) -> Unit,
    onDownloadZip: () -> Unit,
    onGoPublish: () -> Unit
) {
    if (message.fromUser) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .clip(RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp))
                    .background(NeonCyan)
                    .padding(horizontal = 14.dp, vertical = 11.dp)
            ) {
                Text(message.text, fontSize = 14.sp, color = Color.White)
                if (message.imageNames.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "📷 " + message.imageNames.joinToString(", "),
                        fontSize = 12.sp, color = Color.White
                    )
                }
            }
        }
        return
    }
    Column(modifier = Modifier.fillMaxWidth(0.94f)) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp))
                .background(SurfaceDark)
                .border(1.dp, CardBorder, RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp))
                .padding(horizontal = 14.dp, vertical = 11.dp)
        ) {
            Column {
                Text(message.text, fontSize = 14.sp, color = TextPrimary)
                message.modelLabel?.let {
                    Spacer(Modifier.height(5.dp))
                    Text("— $it", fontSize = 11.sp, color = TextTertiary)
                }
            }
        }

        message.previewHtml?.let { html ->
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(SurfaceDark)
                    .border(1.dp, CardBorder, RoundedCornerShape(18.dp))
                    .padding(10.dp)
                    .testTag("builder_preview_card")
            ) {
                Text(
                    "👁 Preview", fontSize = 13.sp,
                    fontWeight = FontWeight.Bold, color = TextPrimary
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
                ) {
                    BuilderWebView(html = html, modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BuilderActionButton(
                        "👁 বড় করে দেখো", filled = false,
                        modifier = Modifier.weight(1f)
                    ) { onExpandPreview(html) }
                    BuilderActionButton(
                        "⬇ ZIP নামাও", filled = false,
                        modifier = Modifier.weight(1f)
                    ) { onDownloadZip() }
                }
                Spacer(Modifier.height(8.dp))
                BuilderActionButton(
                    "🚀 পাবলিশ করো (ZIP / Netlify token)", filled = true,
                    modifier = Modifier.fillMaxWidth()
                ) { onGoPublish() }
            }
        }

        message.projectFiles?.let { files ->
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(SurfaceDark)
                    .border(1.dp, CardBorder, RoundedCornerShape(18.dp))
                    .padding(14.dp)
                    .testTag("builder_project_card")
            ) {
                Text(
                    "📱 Android প্রজেক্ট — ${files.size}টা ফাইল",
                    fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    files.keys.forEach { path ->
                        Text(
                            "✓ $path", fontSize = 12.sp, color = TextSecondary,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                    message.imageAssets.keys.forEach { name ->
                        Text(
                            "✓ app/src/main/assets/$name (তোমার ছবি)",
                            fontSize = 12.sp, color = TextSecondary,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                BuilderActionButton(
                    "⬇ ZIP নামাও (পুরো প্রজেক্ট)", filled = true,
                    modifier = Modifier.fillMaxWidth()
                ) { onDownloadZip() }
                Spacer(Modifier.height(6.dp))
                Text(
                    "APK ফোনে তৈরি হবে না — ZIP ক্লাউড বিল্ডে দিলে APK হবে।",
                    fontSize = 11.sp, color = TextTertiary
                )
            }
        }
    }
}

@Composable
private fun BuilderActionButton(
    label: String,
    filled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(99.dp))
            .background(if (filled) NeonCyan else SurfaceVariantDark)
            .border(
                1.dp,
                if (filled) NeonCyan else CardBorder,
                RoundedCornerShape(99.dp)
            )
            .clickable { onClick() }
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            color = if (filled) Color.White else TextPrimary
        )
    }
}

/**
 * Generated-content WebView. JS on (generated sites/apps need it), but
 * no JS bridge, no file/content access — generated code can never reach
 * app data or API keys.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BuilderWebView(html: String, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { context ->
            WebView(context).apply {
                webViewClient = WebViewClient()
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.allowFileAccessFromFileURLs = false
                settings.allowUniversalAccessFromFileURLs = false
            }
        },
        update = { webView ->
            if (webView.tag != html.hashCode()) {
                webView.tag = html.hashCode()
                webView.loadDataWithBaseURL(
                    "about:blank", html, "text/html", "UTF-8", null
                )
            }
        },
        modifier = modifier
    )
}
