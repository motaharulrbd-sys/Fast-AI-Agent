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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.R
import ai.antigem.fastai.ui.components.SearchBar
import ai.antigem.fastai.ui.components.ToolCard
import ai.antigem.fastai.ui.components.TopBar
import ai.antigem.fastai.ui.theme.BackgroundDark
import ai.antigem.fastai.ui.theme.CardBorder
import ai.antigem.fastai.ui.theme.FastAiGradient
import ai.antigem.fastai.ui.theme.NeonCyan
import ai.antigem.fastai.ui.theme.NeonPink
import ai.antigem.fastai.ui.theme.NeonPurple
import ai.antigem.fastai.ui.theme.SurfaceDark
import ai.antigem.fastai.ui.theme.SurfaceVariantDark
import ai.antigem.fastai.ui.theme.TextPrimary
import ai.antigem.fastai.ui.theme.TextSecondary
import ai.antigem.fastai.ui.theme.TextTertiary
import ai.antigem.fastai.data.repository.AnnouncementState
import ai.antigem.fastai.data.voice.VoiceSessionState
import ai.antigem.fastai.viewmodel.ChatViewModel
import ai.antigem.fastai.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    chatViewModel: ChatViewModel,
    settingsViewModel: SettingsViewModel,
    onNavigateToChat: () -> Unit,
    onNavigateToTools: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToApiManagement: () -> Unit,
    onNavigateToCoding: () -> Unit = {},
    onNavigateToImageStudio: () -> Unit = {},
    onNavigateToDocument: () -> Unit = {},
    onNavigateToMemory: () -> Unit = {},
    announcement: AnnouncementState = AnnouncementState(),
    onNavigateToWebsiteBuilder: () -> Unit = {},
    onNavigateToNotifications: () -> Unit = {},
    unreadNotifications: Int = 0
) {
    val chatState by chatViewModel.uiState.collectAsState()
    val settingsState by settingsViewModel.uiState.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val strings = ai.antigem.fastai.ui.i18n.appStrings()

    var searchQuery by remember { mutableStateOf("") }
    val currentModel = chatState.currentConfig?.modelName ?: "GPT-4o"

    Scaffold(
        topBar = {
            TopBar(
                currentModel = currentModel,
                // Real stored model names, like ChatScreen: the old hardcoded
                // display names ("Claude 3.5", "Gemini 1.5", …) never equal a
                // stored config's modelName ("claude-sonnet-4-5", …), so every
                // selection missed the lookup below and bounced the user to
                // the API Hub instead of switching models.
                availableModels = chatState.availableConfigs
                    .filter { it.isEnabled && it.modelName.isNotBlank() }
                    .map { it.modelName }
                    .distinct()
                    .ifEmpty { listOf(currentModel) },
                onModelSelected = { modelName ->
                    val found = chatState.availableConfigs.find { it.modelName == modelName }
                    if (found != null) {
                        chatViewModel.selectConfig(found)
                    } else {
                        onNavigateToApiManagement()
                    }
                },
                // No onMenuClick: TopBar's default opens the app navigation
                // drawer (it used to just show a snackbar here).
                onNotificationClick = onNavigateToNotifications,
                showNotificationDot = unreadNotifications > 0,
                onProfileClick = onNavigateToSettings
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
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .testTag("home_screen_content")
        ) {
            // Admin announcement banner (Firestore config/announcement,
            // controlled from the web admin panel; hidden unless active)
            if (announcement.active && (announcement.title.isNotBlank() || announcement.message.isNotBlank())) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceDark)
                        .border(1.dp, NeonCyan, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("announcement_banner")
                ) {
                    if (announcement.title.isNotBlank()) {
                        Text(
                            text = "📢 ${announcement.title}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }
                    if (announcement.message.isNotBlank()) {
                        Text(
                            text = announcement.message,
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Hero Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                Color(0xFF0D1733),
                                Color(0xFF131138),
                                Color(0xFF1F0D33)
                            )
                        )
                    )
                    .border(
                        1.dp,
                        Brush.linearGradient(listOf(NeonCyan.copy(alpha = 0.5f), NeonPurple.copy(alpha = 0.5f))),
                        RoundedCornerShape(24.dp)
                    )
                    .padding(18.dp)
                    .testTag("hero_welcome_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Hello, ${settingsState.userProfile.displayName} 👋",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NeonCyan
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = strings.homeWelcome,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = TextPrimary,
                            lineHeight = 28.sp
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Your all-in-one AI assistant for chat, writing, coding, image, and more...",
                            fontSize = 11.sp,
                            color = TextSecondary,
                            lineHeight = 15.sp,
                            maxLines = 3
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        // Gradient "Start Chatting →" button
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(FastAiGradient)
                                .clickable { onNavigateToChat() }
                                .padding(horizontal = 16.dp, vertical = 9.dp)
                                .testTag("start_chatting_hero_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = strings.homeStartChatting,
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // Hero Art / Logo — high-resolution brand asset
                    ai.antigem.fastai.data.brand.BrandLogo(
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(105.dp)
                            .shadow(16.dp, RoundedCornerShape(20.dp), ambientColor = NeonCyan, spotColor = NeonPink)
                            .clip(RoundedCornerShape(20.dp))
                            .border(1.5.dp, NeonCyan.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Search Bar
            SearchBar(
                query = searchQuery,
                placeholder = strings.homeSearchPlaceholder,
                onQueryChange = { searchQuery = it },
                onFilterClick = { onNavigateToTools() }
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Section "AI Tools & Features" Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = strings.homeToolsTitle,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = "View All →",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = NeonCyan,
                    modifier = Modifier.clickable { onNavigateToTools() }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 3x2 Grid of ToolCards
            val tools = listOf(
                Triple("AI Chat", "Get instant answers", R.drawable.ic_chat),
                Triple("AI Image Generator", "Create stunning images", R.drawable.ic_image),
                Triple("Code Assistant", "Write & debug code", R.drawable.ic_code),
                Triple("Voice Assistant", "Speak & get results", R.drawable.ic_voice),
                Triple("Content Writer", "Write anything", R.drawable.ic_write),
                Triple("More Tools", "Explore all tools", R.drawable.ic_more)
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (i in tools.indices step 2) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val first = tools[i]
                        ToolCard(
                            title = first.first,
                            subtitle = first.second,
                            iconRes = first.third,
                            onClick = {
                                when (first.first) {
                                    "AI Chat" -> onNavigateToChat()
                                    "AI Image Generator" -> onNavigateToImageStudio()
                                    "Code Assistant" -> onNavigateToCoding()
                                    "Voice Assistant" -> {
                                        VoiceSessionState.requestVoiceStart()
                                        onNavigateToChat()
                                    }
                                    "Content Writer" -> {
                                        chatViewModel.sendMessage("Write an engaging and creative article on the future of artificial intelligence")
                                        onNavigateToChat()
                                    }
                                    else -> onNavigateToTools()
                                }
                            },
                            modifier = Modifier.weight(1f),
                            testTag = "home_tool_${i}"
                        )

                        if (i + 1 < tools.size) {
                            val second = tools[i + 1]
                            ToolCard(
                                title = second.first,
                                subtitle = second.second,
                                iconRes = second.third,
                                onClick = {
                                    when (second.first) {
                                        "AI Chat" -> onNavigateToChat()
                                        "AI Image Generator" -> onNavigateToImageStudio()
                                        "Code Assistant" -> onNavigateToCoding()
                                        "Voice Assistant" -> {
                                            VoiceSessionState.requestVoiceStart()
                                            onNavigateToChat()
                                        }
                                        "Content Writer" -> {
                                            chatViewModel.sendMessage("Write an engaging and creative article on the future of artificial intelligence")
                                            onNavigateToChat()
                                        }
                                        else -> onNavigateToTools()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                testTag = "home_tool_${i + 1}"
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Section "Recent Chats"
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_chat),
                        contentDescription = "Recent Chats",
                        tint = NeonCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.homeRecentChats,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
                Text(
                    text = "View All →",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = NeonCyan,
                    modifier = Modifier.clickable { onNavigateToChat() }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Recent Conversations from Room Database
            if (chatState.conversations.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(SurfaceDark.copy(alpha = 0.85f))
                        .border(1.dp, CardBorder, RoundedCornerShape(18.dp))
                        .clickable { onNavigateToChat() }
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No conversations yet. Tap here to start chatting with Fast AI!",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            } else {
                chatState.conversations.take(3).forEach { conversation ->
                    val diff = System.currentTimeMillis() - conversation.updatedAt
                    val formattedTime = when {
                        diff < 60_000 -> "Just now"
                        diff < 3600_000 -> "${diff / 60_000}m ago"
                        diff < 86400_000 -> "${diff / 3600_000}h ago"
                        else -> "${diff / 86400_000}d ago"
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(SurfaceDark.copy(alpha = 0.85f))
                            .border(1.dp, CardBorder, RoundedCornerShape(18.dp))
                            .clickable {
                                chatViewModel.selectConversation(conversation.id)
                                onNavigateToChat()
                            }
                            .padding(12.dp)
                            .testTag("recent_chat_row_${conversation.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(SurfaceVariantDark),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_chat),
                                contentDescription = conversation.title,
                                tint = NeonCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = conversation.title,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 1
                            )
                            Text(
                                text = "${conversation.providerName ?: "AI"} • ${conversation.modelName ?: "Active Model"}",
                                fontSize = 11.sp,
                                color = TextSecondary,
                                maxLines = 1
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Text(
                            text = formattedTime,
                            fontSize = 10.sp,
                            color = TextTertiary
                        )

                        Spacer(modifier = Modifier.width(6.dp))

                        Icon(
                            painter = painterResource(id = R.drawable.ic_arrow),
                            contentDescription = "Open",
                            tint = TextTertiary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
