package ai.antigem.fastai.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.fastai.data.brand.rememberProfilePhotoBitmap
import ai.antigem.fastai.data.character.Characters
import ai.antigem.fastai.data.model.MessageSender
import ai.antigem.fastai.ui.components.MarkdownText
import ai.antigem.fastai.ui.theme.BackgroundDark
import ai.antigem.fastai.ui.theme.CardBorder
import ai.antigem.fastai.ui.theme.NeonCyan
import ai.antigem.fastai.ui.theme.SurfaceDark
import ai.antigem.fastai.ui.theme.SurfaceVariantDark
import ai.antigem.fastai.ui.theme.TextPrimary
import ai.antigem.fastai.ui.theme.TextSecondary
import ai.antigem.fastai.ui.theme.TextTertiary
import ai.antigem.fastai.viewmodel.ChatViewModel
import ai.antigem.fastai.viewmodel.SettingsViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * v2.2 prototype screens (user's supplied design demo), wired to real data:
 * Writer/Research send through [ChatViewModel.sendMessage] and render the
 * real streaming/final reply; Models lists the real saved API configs;
 * History lists real Room conversations; Profile shows the real account.
 * No Premium, no fake entries anywhere.
 */

// ---------------------------------------------------------------------------
// Shared prototype building blocks
// ---------------------------------------------------------------------------

/** Prototype hd(): white circle back button (44dp, shadow) + 21sp bold title. */
@Composable
private fun ProtoHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .shadow(4.dp, CircleShape)
                .clip(CircleShape)
                .background(SurfaceDark)
                .clickable { onBack() },
            contentAlignment = Alignment.Center
        ) {
            Text(text = "‹", color = TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = title,
            color = TextPrimary,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ProtoScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    Scaffold(containerColor = BackgroundDark) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            ProtoHeader(title = title, onBack = onBack)
            Spacer(modifier = Modifier.height(18.dp))
            content()
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

/** White card, 1dp line border, radius 16, padding 14. */
@Composable
private fun ProtoCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceDark)
            .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        content()
    }
}

/** Green pill primary button, full width, ~50dp. */
@Composable
private fun ProtoPrimaryButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(if (enabled) NeonCyan else SurfaceVariantDark)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (enabled) Color.White else TextTertiary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/** Outline pill button. */
@Composable
private fun ProtoOutlineButton(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(SurfaceDark)
            .border(1.dp, CardBorder, RoundedCornerShape(99.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

/** Selectable pill chip: selected = green bg, white text. */
@Composable
private fun ProtoChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(if (selected) NeonCyan else SurfaceDark)
            .border(
                1.dp,
                if (selected) NeonCyan else CardBorder,
                RoundedCornerShape(99.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 9.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else TextPrimary,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

/** White input, 1dp border, radius 14. */
@Composable
private fun ProtoInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    minLines: Int = 1
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp, lineHeight = 21.sp),
        cursorBrush = SolidColor(NeonCyan),
        minLines = minLines,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceDark)
            .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) {
                    Text(text = placeholder, color = TextTertiary, fontSize = 15.sp)
                }
                inner()
            }
        }
    )
}

/**
 * Real AI output card shared by Writer/Research. Shows the live streaming
 * text while sending, then the newest AI reply that arrived after the
 * request was made ([baselineAiId] is the last AI message id at tap time,
 * so an older reply from the current chat is never shown as new output).
 */
@Composable
private fun AiOutputCard(
    requested: Boolean,
    baselineAiId: String?,
    isSending: Boolean,
    streamingText: String?,
    latestAiId: String?,
    latestAiContent: String?,
    errorMessage: String?,
    progressText: String,
    emptyText: String
) {
    ProtoCard {
        when {
            isSending && requested -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        color = NeonCyan,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(text = progressText, color = TextSecondary, fontSize = 14.sp)
                }
                val partial = streamingText?.takeIf { it.isNotBlank() }
                if (partial != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    SelectionContainer {
                        MarkdownText(text = partial, fontSize = 15.sp)
                    }
                }
            }
            requested && latestAiContent != null && latestAiId != baselineAiId -> {
                SelectionContainer {
                    MarkdownText(text = latestAiContent, fontSize = 15.sp)
                }
            }
            requested && !errorMessage.isNullOrBlank() -> {
                Text(text = errorMessage, color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp)
            }
            else -> {
                Text(text = emptyText, color = TextTertiary, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 1. Content Writer
// ---------------------------------------------------------------------------

@Composable
fun WriterScreen(chatViewModel: ChatViewModel, onBack: () -> Unit) {
    val uiState by chatViewModel.uiState.collectAsState()
    val types = listOf("Blog", "Email", "Ad copy")
    var selectedType by remember { mutableStateOf(types[0]) }
    var topic by remember { mutableStateOf("Launching our new AI app") }
    var requested by remember { mutableStateOf(false) }
    var baselineAiId by remember { mutableStateOf<String?>(null) }

    val latestAi = uiState.messages.lastOrNull { it.sender == MessageSender.AI }

    ProtoScaffold(title = "Content Writer", onBack = onBack) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            types.forEach { type ->
                ProtoChip(label = type, selected = selectedType == type) { selectedType = type }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        ProtoInput(
            value = topic,
            onValueChange = { topic = it },
            placeholder = "কী নিয়ে লিখবো?",
            minLines = 2
        )
        Spacer(modifier = Modifier.height(14.dp))
        ProtoPrimaryButton(
            text = "Write ✍️",
            enabled = topic.isNotBlank() && !uiState.isSending
        ) {
            baselineAiId = latestAi?.id
            requested = true
            chatViewModel.sendMessage(
                "Write a ${selectedType.lowercase(Locale.US)} about: ${topic.trim()}"
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        AiOutputCard(
            requested = requested,
            baselineAiId = baselineAiId,
            isSending = uiState.isSending,
            streamingText = uiState.streamingText,
            latestAiId = latestAi?.id,
            latestAiContent = latestAi?.content,
            errorMessage = uiState.errorMessage,
            progressText = "লিখছে...",
            emptyText = "উপরে topic লিখে Write চাপ দাও — লেখাটা এখানে আসবে।"
        )
    }
}

// ---------------------------------------------------------------------------
// 2. AI Research
// ---------------------------------------------------------------------------

@Composable
fun ResearchScreen(chatViewModel: ChatViewModel, onBack: () -> Unit) {
    val uiState by chatViewModel.uiState.collectAsState()
    var topic by remember { mutableStateOf("Future of on-device AI") }
    var requested by remember { mutableStateOf(false) }
    var baselineAiId by remember { mutableStateOf<String?>(null) }

    val latestAi = uiState.messages.lastOrNull { it.sender == MessageSender.AI }

    ProtoScaffold(title = "AI Research", onBack = onBack) {
        ProtoInput(
            value = topic,
            onValueChange = { topic = it },
            placeholder = "কোন বিষয়ে research করবো?",
            minLines = 2
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = if (uiState.isWebSearchEnabled) {
                "🌐 Web search on — live তথ্য দিয়ে research হবে।"
            } else {
                "🌐 Start করলে web search on হয়ে live তথ্য দিয়ে research হবে।"
            },
            color = TextSecondary,
            fontSize = 13.sp
        )
        Spacer(modifier = Modifier.height(14.dp))
        ProtoPrimaryButton(
            text = "Start Research 🔎",
            enabled = topic.isNotBlank() && !uiState.isSending
        ) {
            if (!uiState.isWebSearchEnabled) chatViewModel.toggleWebSearch()
            baselineAiId = latestAi?.id
            requested = true
            chatViewModel.sendMessage(
                "Do a structured research summary on: ${topic.trim()}. " +
                    "Use clear headings: Overview, Key findings, Pros and cons, " +
                    "Latest developments, and Conclusion. Keep it factual and organized."
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        AiOutputCard(
            requested = requested,
            baselineAiId = baselineAiId,
            isSending = uiState.isSending,
            streamingText = uiState.streamingText,
            latestAiId = latestAi?.id,
            latestAiContent = latestAi?.content,
            errorMessage = uiState.errorMessage,
            progressText = "Research করছে...",
            emptyText = "উপরে বিষয় লিখে Start Research চাপ দাও — report এখানে আসবে।"
        )
    }
}

// ---------------------------------------------------------------------------
// 3. AI Models
// ---------------------------------------------------------------------------

@Composable
fun ModelsScreen(
    chatViewModel: ChatViewModel,
    onBack: () -> Unit,
    onOpenApiHub: () -> Unit
) {
    val uiState by chatViewModel.uiState.collectAsState()

    LaunchedEffect(Unit) { chatViewModel.loadConfigs() }

    // Real saved configs only; image-only providers are never chat models.
    val configs = uiState.availableConfigs.filter {
        it.isEnabled && it.modelName.isNotBlank() && !it.isImageOnlyProvider
    }
    val initialColors = listOf(
        Color(0xFF0FB86A), Color(0xFF2563EB), Color(0xFF7C3AED),
        Color(0xFFDB2777), Color(0xFFEA580C), Color(0xFF0891B2)
    )

    ProtoScaffold(title = "AI Models", onBack = onBack) {
        Text(
            text = "Pick the engine for your chats.",
            color = TextSecondary,
            fontSize = 15.sp
        )
        Spacer(modifier = Modifier.height(16.dp))

        if (configs.isEmpty()) {
            ProtoCard {
                Text(
                    text = "এখনো কোনো model ready নেই।",
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "নিজের free API key বসালেই এখানে model গুলো দেখাবে, " +
                        "আর chat-এ সেটাই ব্যবহার হবে।",
                    color = TextSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            ProtoPrimaryButton(text = "API Hub-এ key বসাও", onClick = onOpenApiHub)
        } else {
            configs.forEach { config ->
                val isCurrent = uiState.currentConfig?.id == config.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceDark)
                        .border(
                            1.dp,
                            if (isCurrent) NeonCyan else CardBorder,
                            RoundedCornerShape(16.dp)
                        )
                        .clickable { chatViewModel.selectConfig(config) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(
                                initialColors[
                                    (config.providerName.hashCode() and Int.MAX_VALUE) %
                                        initialColors.size
                                ]
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = config.providerName.trim().firstOrNull()
                                ?.uppercase() ?: "?",
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = config.providerName,
                            color = TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = config.modelName,
                            color = TextSecondary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isCurrent) {
                        Text(
                            text = "✔",
                            color = NeonCyan,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 4. Chat History
// ---------------------------------------------------------------------------

@Composable
fun HistoryScreen(
    chatViewModel: ChatViewModel,
    onBack: () -> Unit,
    onOpenChat: () -> Unit
) {
    val uiState by chatViewModel.uiState.collectAsState()
    var selectedTab by remember { mutableStateOf("All") }
    val dateFormat = remember {
        SimpleDateFormat("d MMM yyyy, h:mm a", Locale.US)
    }

    // ConversationEntity has no saved flag; "Saved" = ★-titled chats only.
    val shown = if (selectedTab == "Saved") {
        uiState.conversations.filter { it.title.trimStart().startsWith("★") }
    } else {
        uiState.conversations
    }

    ProtoScaffold(title = "Chat History", onBack = onBack) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All", "Saved").forEach { tab ->
                ProtoChip(label = tab, selected = selectedTab == tab) { selectedTab = tab }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))

        if (shown.isEmpty()) {
            ProtoCard {
                Text(
                    text = if (selectedTab == "Saved") {
                        "এখনো saved chat নেই।"
                    } else {
                        "এখনো কোনো chat নেই।"
                    },
                    color = TextSecondary,
                    fontSize = 15.sp,
                    lineHeight = 21.sp
                )
            }
        } else {
            shown.forEach { conversation ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceDark)
                        .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                        .clickable {
                            chatViewModel.selectConversation(conversation.id)
                            onOpenChat()
                        }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(SurfaceVariantDark),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "💬", fontSize = 19.sp)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = conversation.title.ifBlank { "New Chat" },
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = dateFormat.format(Date(conversation.updatedAt)),
                            color = TextTertiary,
                            fontSize = 12.sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable {
                                chatViewModel.deleteConversation(conversation.id)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "🗑", fontSize = 17.sp)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 5. Voice Call History
// ---------------------------------------------------------------------------

@Composable
fun CallHistoryScreen(onBack: () -> Unit) {
    // No call log is stored anywhere in the app yet — honest empty state.
    ProtoScaffold(title = "Voice Call History", onBack = onBack) {
        ProtoCard {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "🎙️", fontSize = 36.sp)
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "এখনো কোনো voice call history নেই।\n" +
                            "Live Voice-এ কথা বললে এখানে দেখাবে।",
                        color = TextSecondary,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 6. Profile
// ---------------------------------------------------------------------------

@Composable
fun ProfileScreen(
    settingsViewModel: SettingsViewModel,
    chatViewModel: ChatViewModel,
    onBack: () -> Unit,
    onEditProfile: () -> Unit
) {
    val settingsState by settingsViewModel.uiState.collectAsState()
    val chatState by chatViewModel.uiState.collectAsState()
    val profile = settingsState.userProfile
    val photoBitmap = rememberProfilePhotoBitmap(settingsState.profilePhotoPath)
    // Only the open conversation's messages are in memory, so this count is
    // honestly labelled as current-chat images.
    val imageCount = chatState.messages.count { !it.imagePath.isNullOrBlank() }

    ProtoScaffold(title = "Profile", onBack = onBack) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .shadow(4.dp, CircleShape)
                    .clip(CircleShape)
                    .background(SurfaceDark)
                    .border(1.dp, CardBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (photoBitmap != null) {
                    Image(
                        bitmap = photoBitmap.asImageBitmap(),
                        contentDescription = "Profile photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                    )
                } else {
                    Text(
                        text = profile.displayName.trim().firstOrNull()
                            ?.uppercase() ?: "U",
                        color = NeonCyan,
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = profile.displayName.ifBlank { "Fast AI User" },
                color = TextPrimary,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            if (profile.email.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = profile.email,
                    color = TextSecondary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
            }
        }

        Spacer(modifier = Modifier.height(22.dp))
        ProtoCard {
            ProfileStatRow(
                emoji = "💬",
                label = "Chats",
                value = chatState.conversations.size.toString()
            )
            Spacer(modifier = Modifier.height(14.dp))
            ProfileStatRow(
                emoji = "🎙️",
                label = "Characters",
                value = Characters.all.size.toString()
            )
            Spacer(modifier = Modifier.height(14.dp))
            ProfileStatRow(
                emoji = "🖼️",
                label = "Images (current chat)",
                value = imageCount.toString()
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        ProtoOutlineButton(text = "Edit Profile", onClick = onEditProfile)
    }
}

@Composable
private fun ProfileStatRow(emoji: String, label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = emoji, fontSize = 19.sp)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            color = TextPrimary,
            fontSize = 15.sp,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            color = TextSecondary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

// ---------------------------------------------------------------------------
// 7. Privacy Policy
// ---------------------------------------------------------------------------

@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    ProtoScaffold(title = "Privacy Policy", onBack = onBack) {
        PrivacyCard(
            title = "🔑 তোমার API key, তোমার ফোনেই",
            body = "Fast AI BYOK (Bring Your Own Key) — প্রত্যেকে নিজের free API key " +
                "ব্যবহার করে। Key গুলো ফোনে encrypted অবস্থায় থাকে, আমাদের কোনো " +
                "server-এ পাঠানো হয় না, আর admin-ও কারো key দেখতে পায় না " +
                "(শুধু provider আর শেষ কয়েকটা character দেখা যায়)।"
        )
        Spacer(modifier = Modifier.height(12.dp))
        PrivacyCard(
            title = "💬 Chat ও memory",
            body = "Chat history ফোনের local database-এ থাকে। Memory চালু থাকলে " +
                "AI তোমার পছন্দ মনে রাখে যাতে উত্তর ভালো হয় — Memory screen থেকে " +
                "যেকোনো সময় দেখতে, মুছতে বা পুরোপুরি বন্ধ করতে পারো।"
        )
        Spacer(modifier = Modifier.height(12.dp))
        PrivacyCard(
            title = "🎙️ Voice ও screen share",
            body = "Live Voice-এ microphone শুধু call চলার সময়ই ব্যবহার হয়। " +
                "Screen share চালু করলে Android নিজে permission চাইবে, আর share " +
                "চলার সময় indicator দেখাবে — তুমি বন্ধ করলেই sharing থেমে যাবে। " +
                "তুমি যা দেখাও, শুধু সেটাই AI দেখে।"
        )
        Spacer(modifier = Modifier.height(12.dp))
        PrivacyCard(
            title = "🗑️ Data মুছে ফেলা",
            body = "যেকোনো chat Chat History থেকে মুছে ফেলা যায়, memory-ও আলাদা করে " +
                "মোছা যায়। App uninstall করলে ফোনে থাকা key, chat আর memory সব " +
                "মুছে যায়।"
        )
        Spacer(modifier = Modifier.height(12.dp))
        PrivacyCard(
            title = "🌐 Third-party AI provider",
            body = "তুমি যে provider-এর key ব্যবহার করো (যেমন Gemini, Groq, OpenAI), " +
                "তোমার message উত্তর পাওয়ার জন্য সরাসরি সেই provider-এর কাছেই যায় — " +
                "তাদের নিজস্ব privacy policy সেখানে প্রযোজ্য।"
        )
    }
}

@Composable
private fun PrivacyCard(title: String, body: String) {
    ProtoCard {
        Text(
            text = title,
            color = TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = body,
            color = TextSecondary,
            fontSize = 14.sp,
            lineHeight = 21.sp
        )
    }
}

// ---------------------------------------------------------------------------
// 8. About
// ---------------------------------------------------------------------------

@Composable
fun AboutScreen(onBack: () -> Unit) {
    ProtoScaffold(title = "About", onBack = onBack) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(24.dp))
            ai.antigem.fastai.data.brand.BrandLogo(
                modifier = Modifier
                    .size(96.dp)
                    .shadow(6.dp, RoundedCornerShape(24.dp))
                    .clip(RoundedCornerShape(24.dp))
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "FAST AI",
                color = TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Version 2.6.0",
                color = TextSecondary,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = "সব AI এক অ্যাপে — নিজের free API key দিয়ে chat, live voice " +
                    "character, image তৈরি ও edit, code, লেখা আর research। " +
                    "তোমার key তোমার ফোনেই থাকে, খরচও তোমার নিয়ন্ত্রণে।",
                color = TextSecondary,
                fontSize = 15.sp,
                lineHeight = 23.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 9. Onboarding
// ---------------------------------------------------------------------------

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val pages = listOf(
        Triple(
            "🧠",
            "Many Models, One App",
            "Switch between ChatGPT, Gemini, Grok and Muse in a tap."
        ),
        Triple(
            "🎙️",
            "Talk Live",
            "Natural voice calls with an animated AI companion."
        ),
        Triple(
            "🎨",
            "Create Anything",
            "Generate images, code, articles and research."
        )
    )
    var page by remember { mutableIntStateOf(0) }
    val (emoji, title, subtitle) = pages[page]

    Scaffold(containerColor = BackgroundDark) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(140.dp)
                    .shadow(6.dp, CircleShape)
                    .clip(CircleShape)
                    .background(SurfaceDark)
                    .border(1.dp, CardBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(text = emoji, fontSize = 62.sp)
            }
            Spacer(modifier = Modifier.height(30.dp))
            Text(
                text = title,
                color = TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = subtitle,
                color = TextSecondary,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(30.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pages.indices.forEach { index ->
                    Box(
                        modifier = Modifier
                            .size(if (index == page) 10.dp else 8.dp)
                            .clip(CircleShape)
                            .background(if (index == page) NeonCyan else CardBorder)
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            ProtoPrimaryButton(
                text = if (page == pages.lastIndex) "Get Started" else "Next"
            ) {
                if (page == pages.lastIndex) onDone() else page++
            }
            Spacer(modifier = Modifier.height(12.dp))
            ProtoOutlineButton(text = "Skip", onClick = onDone)
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
