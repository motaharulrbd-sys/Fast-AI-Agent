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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.fastai.data.voice.VoiceSessionState
import ai.antigem.fastai.ui.theme.BackgroundDark
import ai.antigem.fastai.ui.theme.CardBorder
import ai.antigem.fastai.ui.theme.SurfaceDark
import ai.antigem.fastai.ui.theme.TextPrimary
import ai.antigem.fastai.viewmodel.ChatViewModel

/**
 * v2.4 Minimal Professional Studio: separate minimal Website Builder /
 * Android App Builder cards on top (open the FAST AI Studio dashboard),
 * then the 2-column tools grid. All wired to real screens.
 */
@Composable
fun ToolsScreen(
    chatViewModel: ChatViewModel,
    onNavigateToChat: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToCoding: () -> Unit = {},
    onNavigateToImageStudio: () -> Unit = {},
    onNavigateToDocument: () -> Unit = {},
    onNavigateToMemory: () -> Unit = {},
    onNavigateToWebsiteBuilder: () -> Unit = {},
    websiteBuilderEnabled: Boolean = true,
    onNavigate: (String) -> Unit = {}
) {
    val tools: List<Triple<String, String, () -> Unit>> = listOf(
        Triple(">_ ", "Terminal") { onNavigate("terminal") },
        Triple("▭", "Linux Server") { onNavigate("linux_server") },
        Triple("⌨️", "Code Editor") { onNavigate("code_editor") },
        Triple("✦", "AI Agents") { onNavigate("ai_agents") },
        Triple("💬", "AI Chat") { onNavigateToChat() },
        Triple("🖼️", "Image Generator") { onNavigateToImageStudio() },
        Triple("</>", "Code Assistant") { onNavigateToCoding() },
        Triple("✍️", "Content Writer") { onNavigate("writer") },
        Triple("🔎", "AI Research") { onNavigate("research") },
        Triple("🎙️", "Live Voice") {
            onNavigateToChat()
            VoiceSessionState.requestVoiceStart()
        },
        Triple("🧩", "Memory") { onNavigateToMemory() },
        Triple("🔌", "API Hub") { onNavigate("api_management") }
    )
    Scaffold(containerColor = BackgroundDark) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .testTag("tools_screen_content")
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .shadow(2.dp, CircleShape)
                        .clip(CircleShape)
                        .background(SurfaceDark)
                        .clickable { onNavigateToChat() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "←", fontSize = 19.sp, color = TextPrimary)
                }
                Spacer(modifier = Modifier.size(10.dp))
                Text(
                    text = "Tools",
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            // v2.4 Studio: separate minimal builder cards
            Text(
                text = "FAST AI Studio",
                fontSize = 15.sp, fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StudioToolCard(
                    "🌐", "Website Builder", "Build a website with AI",
                    Modifier.weight(1f)
                ) { onNavigateToWebsiteBuilder() }
                StudioToolCard(
                    "📱", "Android App Builder", "Create Android projects",
                    Modifier.weight(1f)
                ) { onNavigate("app_builder") }
            }
            Spacer(modifier = Modifier.height(10.dp))
            StudioToolCard(
                "💻", "Web App Builder",
                "Interactive tools, dashboards, games",
                Modifier.fillMaxWidth()
            ) { onNavigateToWebsiteBuilder() }
            Spacer(modifier = Modifier.height(20.dp))
            tools.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    pair.forEach { (icon, label, action) ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(SurfaceDark)
                                .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                                .clickable { action() }
                                .padding(14.dp)
                                .testTag("tool_item_${label.replace(" ", "_")}"),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(text = icon, fontSize = 26.sp)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = label,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun StudioToolCard(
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
            .testTag("tool_item_${title.replace(" ", "_")}")
    ) {
        Text(text = icon, fontSize = 26.sp)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = title, fontSize = 15.sp,
            fontWeight = FontWeight.Bold, color = TextPrimary
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle, fontSize = 12.sp,
            color = ai.antigem.fastai.ui.theme.TextSecondary
        )
    }
}
