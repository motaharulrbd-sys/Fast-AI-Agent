package ai.antigem.fastai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.R
import ai.antigem.fastai.data.local.SecureStorage
import ai.antigem.fastai.ui.components.TopBar
import ai.antigem.fastai.ui.theme.BackgroundDark
import ai.antigem.fastai.ui.theme.CardBorder
import ai.antigem.fastai.ui.theme.FastAiGradient
import ai.antigem.fastai.ui.theme.NeonCyan
import ai.antigem.fastai.ui.theme.NeonPurple
import ai.antigem.fastai.ui.theme.SurfaceDark
import ai.antigem.fastai.ui.theme.SurfaceVariantDark
import ai.antigem.fastai.ui.theme.TextPrimary
import ai.antigem.fastai.ui.theme.TextSecondary
import ai.antigem.fastai.ui.theme.TextTertiary
import ai.antigem.fastai.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settingsViewModel: SettingsViewModel,
    onNavigateToApiManagement: () -> Unit,
    onNavigateToMemory: () -> Unit = {},
    onNavigateToHelpCenter: () -> Unit = {},
    onNavigateToNotifications: () -> Unit = {},
    onNavigateToCharacters: () -> Unit = {},
    onNavigate: (String) -> Unit = {},
    unreadNotifications: Int = 0,
    onNavigateBack: () -> Unit,
    onLoggedOut: () -> Unit
) {
    val uiState by settingsViewModel.uiState.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val strings = ai.antigem.fastai.ui.i18n.appStrings()
    val context = androidx.compose.ui.platform.LocalContext.current
    val activeCharacter = ai.antigem.fastai.data.character.Characters.byId(uiState.characterId)
    val bengaliUi = uiState.appLanguage == ai.antigem.fastai.data.local.AppLanguage.BENGALI

    var showAccountInfo by remember { mutableStateOf(false) }
    var showEditName by remember { mutableStateOf(false) }
    var showLanguagePicker by remember { mutableStateOf(false) }
    var showAppLanguagePicker by remember { mutableStateOf(false) }
    var showAppearancePicker by remember { mutableStateOf(false) }
    var showVoicePicker by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var infoDialog by remember { mutableStateOf<Pair<String, String>?>(null) }
    var nameInput by remember { mutableStateOf("") }

    // Profile photo picker: copies the chosen image into internal storage
    // (filesDir/profile/) so it survives restarts, and persists its path.
    val photoPickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val path = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    try {
                        val dir = java.io.File(context.filesDir, "profile").apply { mkdirs() }
                        // Remove the previous photo file.
                        dir.listFiles()?.forEach { it.delete() }
                        val file = java.io.File(dir, "profile_photo_${System.currentTimeMillis()}.jpg")
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            file.outputStream().use { output -> input.copyTo(output) }
                        }
                        file.absolutePath
                    } catch (_: Exception) {
                        null
                    }
                }
                if (path != null) {
                    settingsViewModel.setProfilePhoto(path)
                } else {
                    snackbarHostState.showSnackbar("Could not load that image")
                }
            }
        }
    }

    LaunchedEffect(uiState.snackBarMessage) {
        uiState.snackBarMessage?.let {
            snackbarHostState.showSnackbar(it)
            settingsViewModel.clearSnackBar()
        }
    }

    if (showAccountInfo) {
        AlertDialog(
            onDismissRequest = { showAccountInfo = false },
            title = { Text("Account Information") },
            text = {
                Column {
                    AccountInfoLine("Name", uiState.userProfile.displayName)
                    AccountInfoLine("Email", uiState.userProfile.email)
                    AccountInfoLine("Sign-in method", uiState.accountProvider.ifBlank { "—" })
                    AccountInfoLine("Plan", uiState.userProfile.plan)
                    AccountInfoLine("User ID", uiState.userProfile.uid.ifBlank { "—" })
                }
            },
            confirmButton = {
                TextButton(onClick = { showAccountInfo = false }) { Text("Close") }
            }
        )
    }

    if (showEditName) {
        AlertDialog(
            onDismissRequest = { showEditName = false },
            title = { Text("Edit Display Name") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    singleLine = true,
                    label = { Text("Display name") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    settingsViewModel.updateDisplayName(nameInput)
                    showEditName = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showEditName = false }) { Text("Cancel") }
            }
        )
    }

    if (showLanguagePicker) {
        AlertDialog(
            onDismissRequest = { showLanguagePicker = false },
            title = { Text("Voice Language") },
            text = {
                Column {
                    Text(
                        text = "Language used for speech recognition in voice chat and dictation.",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    LanguageOptionRow(
                        label = "বাংলা (Bengali)",
                        selected = uiState.speechLanguage == SecureStorage.SPEECH_LANGUAGE_BENGALI,
                        onClick = {
                            settingsViewModel.setSpeechLanguage(SecureStorage.SPEECH_LANGUAGE_BENGALI)
                            showLanguagePicker = false
                        }
                    )
                    LanguageOptionRow(
                        label = "English (US)",
                        selected = uiState.speechLanguage == SecureStorage.SPEECH_LANGUAGE_ENGLISH,
                        onClick = {
                            settingsViewModel.setSpeechLanguage(SecureStorage.SPEECH_LANGUAGE_ENGLISH)
                            showLanguagePicker = false
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguagePicker = false }) { Text("Close") }
            }
        )
    }

    if (showAppLanguagePicker) {
        AlertDialog(
            onDismissRequest = { showAppLanguagePicker = false },
            title = { Text(strings.appLanguage) },
            text = {
                Column {
                    Text(
                        text = "Language of the app interface (menus, buttons, labels). This is separate from the voice language.",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    LanguageOptionRow(
                        label = "English",
                        selected = uiState.appLanguage == ai.antigem.fastai.data.local.AppLanguage.ENGLISH,
                        onClick = {
                            settingsViewModel.setAppLanguage(ai.antigem.fastai.data.local.AppLanguage.ENGLISH)
                            showAppLanguagePicker = false
                        }
                    )
                    LanguageOptionRow(
                        label = "বাংলা (Bengali)",
                        selected = uiState.appLanguage == ai.antigem.fastai.data.local.AppLanguage.BENGALI,
                        onClick = {
                            settingsViewModel.setAppLanguage(ai.antigem.fastai.data.local.AppLanguage.BENGALI)
                            showAppLanguagePicker = false
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showAppLanguagePicker = false }) { Text("Close") }
            }
        )
    }

    if (showAppearancePicker) {
        AlertDialog(
            onDismissRequest = { showAppearancePicker = false },
            title = { Text(strings.appearance) },
            text = {
                Column {
                    LanguageOptionRow(
                        label = "🌙 Dark (Fast AI Neon)",
                        selected = uiState.themeMode == ai.antigem.fastai.data.local.ThemeMode.DARK,
                        onClick = {
                            settingsViewModel.setThemeMode(ai.antigem.fastai.data.local.ThemeMode.DARK)
                            showAppearancePicker = false
                        }
                    )
                    LanguageOptionRow(
                        label = "☀️ Light",
                        selected = uiState.themeMode == ai.antigem.fastai.data.local.ThemeMode.LIGHT,
                        onClick = {
                            settingsViewModel.setThemeMode(ai.antigem.fastai.data.local.ThemeMode.LIGHT)
                            showAppearancePicker = false
                        }
                    )
                    LanguageOptionRow(
                        label = "🔄 System (Auto)",
                        selected = uiState.themeMode == ai.antigem.fastai.data.local.ThemeMode.SYSTEM,
                        onClick = {
                            settingsViewModel.setThemeMode(ai.antigem.fastai.data.local.ThemeMode.SYSTEM)
                            showAppearancePicker = false
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showAppearancePicker = false }) { Text("Close") }
            }
        )
    }

    if (showVoicePicker) {
        AlertDialog(
            onDismissRequest = { showVoicePicker = false },
            title = { Text("${strings.assistantVoice} — ${activeCharacter.nameEn}") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = "Voice used when ${activeCharacter.nameEn} speaks. \"Auto\" picks the best matching device voice with ${activeCharacter.nameEn}'s pitch and speed.",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    LanguageOptionRow(
                        label = "Auto (recommended)",
                        selected = uiState.selectedVoiceName == null,
                        onClick = {
                            settingsViewModel.setCharacterVoice(null)
                            showVoicePicker = false
                        }
                    )
                    uiState.ttsVoices.forEach { voice ->
                        val genderTag = when (voice.gender) {
                            true -> " • Female"
                            false -> " • Male"
                            else -> ""
                        }
                        LanguageOptionRow(
                            label = "${voice.name}${if (voice.localeLabel.isNotBlank()) " (${voice.localeLabel})" else ""}$genderTag",
                            selected = uiState.selectedVoiceName == voice.name,
                            onClick = {
                                settingsViewModel.setCharacterVoice(voice.name)
                                showVoicePicker = false
                            }
                        )
                    }
                    if (uiState.ttsVoices.isEmpty()) {
                        Text(
                            text = "No device voices found — Auto will use the character pitch/rate on the default voice.",
                            fontSize = 11.sp,
                            color = TextTertiary
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVoicePicker = false }) { Text("Close") }
            }
        )
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = { Text(strings.about) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    ai.antigem.fastai.data.brand.BrandLogo(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(18.dp))
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    AccountInfoLine("App version", "v${uiState.appVersionName}")
                    AccountInfoLine("Build number", uiState.appVersionCode.toString())
                    AccountInfoLine(
                        "Active model",
                        uiState.activeModelLabel.ifBlank { "No model configured yet" }
                    )
                    AccountInfoLine(
                        "Assistant character",
                        if (bengaliUi) {
                            "${activeCharacter.nameBn} (${activeCharacter.nameEn})"
                        } else {
                            activeCharacter.nameEn
                        }
                    )
                    Text(
                        text = "Fast AI — Your Smart AI Assistant. Chats run on your own API keys (BYOK); keys stay encrypted on this device.",
                        fontSize = 12.sp,
                        color = TextSecondary,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showAbout = false }) { Text("Close") }
            }
        )
    }

    infoDialog?.let { (title, body) ->
        AlertDialog(
            onDismissRequest = { infoDialog = null },
            title = { Text(title) },
            text = { Text(body, fontSize = 13.sp, color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = { infoDialog = null }) { Text("OK") }
            }
        )
    }

    Scaffold(
        topBar = {
            TopBar(
                currentModel = "GPT-4o",
                showBackButton = true,
                onBackClick = onNavigateBack,
                onNotificationClick = onNavigateToNotifications,
                showNotificationDot = unreadNotifications > 0
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = BackgroundDark
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("settings_screen_container")
        ) {
            // Screen Header Title & Subtitle
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceVariantDark),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_settings),
                        contentDescription = "Settings",
                        tint = NeonCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = strings.settingsTitle,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary
                    )
                    Text(
                        text = strings.settingsSubtitle,
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // v2.2 prototype Settings: AI Tools first, exactly as demo.
            Text(
                text = "AI Tools", fontSize = 18.sp, fontWeight = FontWeight.Bold,
                color = TextPrimary, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
            )
            listOf(
                Triple(">_", "Terminal", "terminal"),
                Triple("▭", "Linux Server", "linux_server"),
                Triple("⌨️", "Code Editor", "code_editor"),
                Triple("✦", "AI Agents", "ai_agents"),
                Triple("🖼", "Image Generator", "image_studio"),
                Triple("💻", "Code Assistant", "coding"),
                Triple("✍", "Content Writer", "writer"),
                Triple("🔎", "AI Research", "research"),
                Triple("🌐", "Website Builder", "website_builder"),
                Triple("📱", "App Builder", "app_builder"),
                Triple("🎙", "Live Voice Call", "voice")
            ).forEach { (icon, label, route) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceDark)
                        .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                        .clickable { onNavigate(route) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = icon, fontSize = 24.sp, modifier = Modifier.width(44.dp))
                    Text(
                        text = label, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        color = TextPrimary, modifier = Modifier.weight(1f)
                    )
                    Text(text = "›", fontSize = 18.sp, color = TextSecondary)
                }
            }
            Spacer(modifier = Modifier.height(14.dp))

            // SECTION 1: ACCOUNT
            SettingsSectionHeader(title = strings.sectionAccount, subtitle = "Manage your profile and account details")
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(SurfaceDark.copy(alpha = 0.9f))
                    .border(1.dp, CardBorder, RoundedCornerShape(22.dp))
                    .padding(14.dp)
            ) {
                Column {
                    // Profile card header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(FastAiGradient)
                                .padding(1.5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(BackgroundDark),
                                contentAlignment = Alignment.Center
                            ) {
                                val photoBitmap = ai.antigem.fastai.data.brand.rememberProfilePhotoBitmap(uiState.profilePhotoPath)
                                if (photoBitmap != null) {
                                    androidx.compose.foundation.Image(
                                        bitmap = photoBitmap.asImageBitmap(),
                                        contentDescription = "Profile photo",
                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                                    )
                                } else {
                                    Text(
                                        text = uiState.userProfile.displayName.trim().firstOrNull()?.uppercase() ?: "U",
                                        color = NeonCyan,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "${uiState.userProfile.displayName} 👑",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                            }
                            Text(
                                text = uiState.userProfile.email,
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                            Box(
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(NeonCyan.copy(alpha = 0.15f))
                                    .border(0.5.dp, NeonCyan.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = uiState.userProfile.plan,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NeonCyan
                                )
                            }
                        }

                        // View Profile Button — opens the real account dialog
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(SurfaceVariantDark)
                                .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
                                .clickable { showAccountInfo = true }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "View Profile >",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(CardBorder))
                    Spacer(modifier = Modifier.height(8.dp))

                    SettingsRow(
                        title = strings.accountInformation,
                        subtitle = "Name, email, sign-in method and more",
                        onClick = { showAccountInfo = true }
                    )
                    SettingsRow(
                        title = strings.changePhoto,
                        subtitle = "Pick a profile picture from your gallery",
                        badge = "Choose >",
                        onClick = { photoPickerLauncher.launch("image/*") }
                    )
                    SettingsRow(
                        title = strings.editDisplayName,
                        subtitle = "Change the name shown in the app",
                        badge = "Edit >",
                        onClick = {
                            nameInput = uiState.userProfile.displayName
                            showEditName = true
                        }
                    )
                    SettingsRow(
                        title = "Subscription & Plans",
                        subtitle = "Your current plan",
                        badge = uiState.userProfile.plan,
                        onClick = {
                            infoDialog = "Subscription & Plans" to
                                "You're on the ${uiState.userProfile.plan}. Fast AI has no paid subscription in this version — you bring your own API keys (BYOK), so you only pay your AI provider for what you use."
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // SECTION 2: AI & MODEL
            SettingsSectionHeader(title = strings.sectionAiModel, subtitle = "Voice key (Gemini) + Chat keys (Groq / OpenAI)")
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(SurfaceDark.copy(alpha = 0.9f))
                    .border(1.dp, CardBorder, RoundedCornerShape(22.dp))
                    .padding(14.dp)
            ) {
                Column {
                    SettingsRow(
                        title = "API Keys",
                        subtitle = "Voice: Gemini • Chat: Groq • Backup: OpenAI",
                        badge = "Keys >",
                        badgeColor = NeonCyan,
                        onClick = onNavigateToApiManagement
                    )
                    SettingsRow(
                        title = "Response Style",
                        subtitle = "Normal, Creative, Professional, etc.",
                        badge = uiState.userProfile.responseStyle,
                        onClick = {
                            val next = when (uiState.userProfile.responseStyle) {
                                "Balanced" -> "Creative"
                                "Creative" -> "Precise"
                                else -> "Balanced"
                            }
                            settingsViewModel.updateResponseStyle(next)
                        }
                    )
                    SettingsToggleRow(
                        title = "Context & Memory",
                        subtitle = "Enable long-term memory for better results",
                        checked = uiState.userProfile.contextMemoryEnabled,
                        onCheckedChange = { settingsViewModel.toggleContextMemory(it) }
                    )
                    SettingsRow(
                        title = "Manage Memories",
                        subtitle = "View and manage personal context facts",
                        badge = "View >",
                        badgeColor = NeonPurple,
                        onClick = onNavigateToMemory
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // SECTION: AI CHARACTER — the four named characters. Tapping
            // one makes it the active assistant everywhere (chat
            // personality, Live Voice, overlay) and speaks its welcome.
            SettingsSectionHeader(title = strings.sectionCharacter, subtitle = "Choose who assists you in chat & Live Voice")
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(SurfaceDark.copy(alpha = 0.9f))
                    .border(1.dp, CardBorder, RoundedCornerShape(22.dp))
                    .padding(14.dp)
            ) {
                Column {
                    ai.antigem.fastai.data.character.Characters.all.chunked(2).forEach { rowCharacters ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowCharacters.forEach { character ->
                                CharacterCard(
                                    character = character,
                                    bengaliUi = bengaliUi,
                                    selected = uiState.characterId == character.id,
                                    onClick = {
                                        // No phone-TTS welcome: the greeting is
                                        // spoken only by the Gemini Live voice
                                        // when Live connects (user: old voices
                                        // must not come at all).
                                        settingsViewModel.setCharacter(character.id)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (rowCharacters.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    SettingsRow(
                        title = strings.allCharacters,
                        subtitle = "Animated previews, entrance & welcome",
                        badge = "${activeCharacter.nameEn} >",
                        badgeColor = NeonCyan,
                        onClick = onNavigateToCharacters
                    )
                    SettingsRow(
                        title = "${strings.assistantVoice} — ${activeCharacter.nameEn}",
                        subtitle = "Spoken voice for ${activeCharacter.nameEn} only",
                        badge = (uiState.selectedVoiceName ?: "Auto") + " >",
                        badgeColor = NeonCyan,
                        onClick = { showVoicePicker = true }
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // SECTION: PHONE CONTROL (v1.7)
            SettingsSectionHeader(
                title = strings.sectionPhoneControl,
                subtitle = "Voice/chat commands that control the phone"
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(SurfaceDark.copy(alpha = 0.9f))
                    .border(1.dp, CardBorder, RoundedCornerShape(22.dp))
                    .padding(14.dp)
            ) {
                // Live-checked: re-read while this screen is open so the
                // status flips right after the user returns from the
                // system Accessibility settings.
                var accessibilityOn by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    while (true) {
                        accessibilityOn =
                            ai.antigem.fastai.service.FastAiAccessibilityService.isEnabled(context)
                        kotlinx.coroutines.delay(1500)
                    }
                }
                Column {
                    SettingsRow(
                        title = if (accessibilityOn) {
                            strings.phoneControlStatusOn
                        } else {
                            strings.phoneControlStatusOff
                        },
                        subtitle = strings.phoneControlExplain,
                        badge = if (accessibilityOn) "On" else "Off >",
                        badgeColor = if (accessibilityOn) NeonCyan else TextPrimary,
                        onClick = {
                            try {
                                context.startActivity(
                                    android.content.Intent(
                                        android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS
                                    )
                                )
                            } catch (_: Exception) {}
                        }
                    )
                    if (!accessibilityOn) {
                        SettingsRow(
                            title = strings.phoneControlEnable,
                            subtitle = "Settings → Accessibility → Fast AI → On",
                            badge = "Open >",
                            badgeColor = NeonCyan,
                            onClick = {
                                try {
                                    context.startActivity(
                                        android.content.Intent(
                                            android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS
                                        )
                                    )
                                } catch (_: Exception) {}
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // SECTION 3: APP PREFERENCES
            SettingsSectionHeader(title = strings.sectionPreferences, subtitle = "Personalize your Fast AI experience")
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(SurfaceDark.copy(alpha = 0.9f))
                    .border(1.dp, CardBorder, RoundedCornerShape(22.dp))
                    .padding(14.dp)
            ) {
                Column {
                    SettingsRow(
                        title = strings.appearance,
                        subtitle = strings.appearanceSubtitle,
                        badge = when (uiState.themeMode) {
                            ai.antigem.fastai.data.local.ThemeMode.DARK -> "🌙 Dark >"
                            ai.antigem.fastai.data.local.ThemeMode.LIGHT -> "☀️ Light >"
                            ai.antigem.fastai.data.local.ThemeMode.SYSTEM -> "🔄 System >"
                        },
                        onClick = { showAppearancePicker = true }
                    )
                    SettingsRow(
                        title = strings.appLanguage,
                        subtitle = "Interface language (menus & labels)",
                        badge = if (uiState.appLanguage == ai.antigem.fastai.data.local.AppLanguage.BENGALI) "বাংলা >" else "English >",
                        onClick = { showAppLanguagePicker = true }
                    )
                    SettingsRow(
                        title = strings.voiceLanguage,
                        subtitle = "Speech recognition language for voice input",
                        badge = if (uiState.speechLanguage == SecureStorage.SPEECH_LANGUAGE_BENGALI) "বাংলা >" else "English >",
                        onClick = { showLanguagePicker = true }
                    )
                    SettingsToggleRow(
                        title = strings.notifications,
                        subtitle = "Chat alerts, updates and more",
                        checked = uiState.userProfile.notificationsEnabled,
                        onCheckedChange = { settingsViewModel.toggleNotifications(it) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // SECTION 4: SECURITY & PRIVACY
            SettingsSectionHeader(title = strings.sectionSecurity, subtitle = "Keep your data safe and secure")
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(SurfaceDark.copy(alpha = 0.9f))
                    .border(1.dp, CardBorder, RoundedCornerShape(22.dp))
                    .padding(14.dp)
            ) {
                Column {
                    SettingsRow(
                        title = "Privacy Settings",
                        subtitle = "Data usage, tracking and permissions",
                        onClick = {
                            infoDialog = "Privacy Settings" to
                                "Your API keys are stored only on this device, encrypted with Android Keystore (AES256-GCM), and are sent only to the AI provider you choose. Chat history and memories are stored locally on your device. The admin panel can see only that a key exists (provider + last characters) — never the key itself."
                        }
                    )
                    SettingsRow(
                        title = "Change Password",
                        subtitle = "Email yourself a password reset link",
                        onClick = { settingsViewModel.changePassword() }
                    )
                    SettingsToggleRow(
                        title = "Two-Factor Authentication",
                        subtitle = "Add extra security to your account",
                        checked = uiState.userProfile.twoFactorEnabled,
                        onCheckedChange = { settingsViewModel.toggle2FA(it) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // SECTION 5: SUPPORT & ABOUT
            SettingsSectionHeader(title = strings.sectionSupport, subtitle = "Help, feedback and app information")
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(SurfaceDark.copy(alpha = 0.9f))
                    .border(1.dp, CardBorder, RoundedCornerShape(22.dp))
                    .padding(14.dp)
            ) {
                Column {
                    SettingsRow(
                        title = strings.notifications,
                        subtitle = "Announcements from the Fast AI team",
                        badge = if (unreadNotifications > 0) "$unreadNotifications new >" else "View >",
                        badgeColor = if (unreadNotifications > 0) NeonCyan else TextPrimary,
                        onClick = onNavigateToNotifications
                    )
                    SettingsRow(
                        title = strings.helpCenter,
                        subtitle = "FAQs, guides and support",
                        onClick = onNavigateToHelpCenter
                    )
                    SettingsRow(
                        title = "Send Feedback",
                        subtitle = "Share your thoughts with us",
                        onClick = {
                            infoDialog = "Send Feedback" to
                                "In-app feedback isn't collected in this version. If something isn't working, note what you tapped and what happened — that helps the developer reproduce and fix it."
                        }
                    )
                    SettingsRow(
                        title = strings.about,
                        subtitle = "Version, build and active model",
                        badge = "v${uiState.appVersionName} >",
                        onClick = { showAbout = true }
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // v2.2 prototype Settings: More (Subscription removed per user).
            Text(
                text = "More", fontSize = 18.sp, fontWeight = FontWeight.Bold,
                color = TextPrimary, modifier = Modifier.padding(bottom = 8.dp)
            )
            listOf(
                Triple("👤", "Profile", "profile"),
                Triple("🔔", "Notifications", "notifications"),
                Triple("🧩", "Memory", "memory"),
                Triple("🔌", "API Hub", "api_management"),
                Triple("❓", "Help Center", "help_center"),
                Triple("🔒", "Privacy Policy", "privacy"),
                Triple("ℹ️", "About App", "about")
            ).forEach { (icon, label, route) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceDark)
                        .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                        .clickable { onNavigate(route) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = icon, fontSize = 24.sp, modifier = Modifier.width(44.dp))
                    Text(
                        text = label, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        color = TextPrimary, modifier = Modifier.weight(1f)
                    )
                    Text(text = "›", fontSize = 18.sp, color = TextSecondary)
                }
            }
            Spacer(modifier = Modifier.height(18.dp))

            // Red Log Out Button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF2B1019))
                    .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.5f), RoundedCornerShape(22.dp))
                    .clickable {
                        settingsViewModel.signOut {
                            onLoggedOut()
                        }
                    }
                    .testTag("logout_button"),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_arrow),
                        contentDescription = "Log Out",
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = strings.logOut,
                        color = Color(0xFFEF4444),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun CharacterCard(
    character: ai.antigem.fastai.data.character.CharacterDef,
    bengaliUi: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = Color(character.primaryColor)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) SurfaceVariantDark else BackgroundDark)
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) accent else CardBorder,
                RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onClick)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ai.antigem.fastai.ui.components.AnimatedCharacter(
            character = character,
            state = ai.antigem.fastai.ui.components.VoiceUiState.IDLE,
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .clip(RoundedCornerShape(12.dp)),
            entranceKey = character.id,
            showName = false,
            compact = true
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = if (bengaliUi) character.nameBn else character.nameEn,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) accent else TextPrimary
        )
        Text(
            text = if (bengaliUi) character.roleBn else character.roleEn,
            fontSize = 10.sp,
            color = TextSecondary
        )
        if (selected) {
            Text(text = "✓ Selected", fontSize = 10.sp, color = accent, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun AccountInfoLine(label: String, value: String) {
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextTertiary
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = TextPrimary
        )
    }
}

@Composable
private fun LanguageOptionRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) SurfaceVariantDark else Color.Transparent)
            .border(1.dp, if (selected) NeonCyan else CardBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) NeonCyan else TextPrimary
        )
        if (selected) {
            Text(text = "✓", fontSize = 13.sp, color = NeonCyan, fontWeight = FontWeight.Bold)
        }
    }
    Spacer(modifier = Modifier.height(8.dp))
}

@Composable
private fun SettingsSectionHeader(title: String, subtitle: String) {
    Column(modifier = Modifier.padding(bottom = 6.dp)) {
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )
        Text(
            text = subtitle,
            fontSize = 11.sp,
            color = TextTertiary
        )
    }
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String,
    badge: String? = null,
    badgeColor: Color = TextPrimary,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = TextSecondary
            )
        }

        if (badge != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceVariantDark)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = badge,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = badgeColor
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
        }

        Icon(
            painter = painterResource(id = R.drawable.ic_arrow),
            contentDescription = "Navigate",
            tint = TextTertiary,
            modifier = Modifier.size(14.dp)
        )
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = TextSecondary
            )
        }

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = TextPrimary,
                checkedTrackColor = NeonCyan,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = SurfaceVariantDark
            )
        )
    }
}
