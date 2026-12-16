package ai.antigem.fastai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.fastai.ui.components.TopBar
import ai.antigem.fastai.ui.i18n.appStrings
import ai.antigem.fastai.ui.theme.BackgroundDark
import ai.antigem.fastai.ui.theme.CardBorder
import ai.antigem.fastai.ui.theme.NeonCyan
import ai.antigem.fastai.ui.theme.SurfaceDark
import ai.antigem.fastai.ui.theme.SurfaceVariantDark
import ai.antigem.fastai.ui.theme.TextPrimary
import ai.antigem.fastai.ui.theme.TextSecondary
import ai.antigem.fastai.ui.theme.TextTertiary

private data class FaqItem(val question: String, val answer: String)
private data class FaqSection(val title: String, val items: List<FaqItem>)

private val HELP_SECTIONS = listOf(
    FaqSection(
        "Getting Started & Account",
        listOf(
            FaqItem(
                "How do I create an account?",
                "Open the app and choose Sign Up, enter your name, email and a password, then verify your email from the link we send. You can also continue in Guest Mode to look around first — your chats stay on this device."
            ),
            FaqItem(
                "I forgot my password. What now?",
                "Go to Settings → Security & Privacy → Change Password. We email a password-reset link to your account email; follow it to set a new password. Guest accounts have no password."
            ),
            FaqItem(
                "How do I change my profile photo and name?",
                "Settings → Account: tap \"Change Photo\" to pick a picture from your gallery (it is stored only on this device), and \"Edit Display Name\" to change the name shown in the app."
            )
        )
    ),
    FaqSection(
        "API Keys & Models",
        listOf(
            FaqItem(
                "Why does the app ask for an API key?",
                "Fast AI is BYOK (Bring Your Own Key): it has no built-in key, so chats run on your own provider account and only you pay your provider for what you use. Keys are encrypted on your device with Android Keystore and are never uploaded."
            ),
            FaqItem(
                "How do I add an API key?",
                "Settings → AI Model Selection (API Hub), pick a provider, paste your key and tap Save — that provider becomes active right away. Get a key from the provider's own console (for Gemini: Google AI Studio; create the key in a NEW project if the old one has no free tier)."
            ),
            FaqItem(
                "My key was rejected — what should I check?",
                "Make sure you copied the whole key with no spaces, that the key belongs to the provider you selected, and that the project has quota/free tier left. If it still fails, create a fresh key in the provider's console and paste it again."
            ),
            FaqItem(
                "How do I switch models?",
                "Tap the model pill at the top of Home or Chat and pick any model you have a key for, or use Settings → AI Model Selection."
            )
        )
    ),
    FaqSection(
        "Voice & Live Chat",
        listOf(
            FaqItem(
                "How do I start a voice conversation?",
                "In Chat, tap the 🎙 Voice pill (or the big mic button in the bottom bar) and allow the microphone permission. Fast AI listens, answers with your selected model and speaks the reply, then listens again — hands-free."
            ),
            FaqItem(
                "How do I change the assistant character and voice?",
                "Settings → AI Character: choose the Female or Male Assistant. The spoken voice follows the character — a matching device voice is used when available, and you can pick a specific voice under the character options. Your choice is saved across restarts."
            ),
            FaqItem(
                "The avatar floats over other apps — is that normal?",
                "Yes. During a voice session the character can float so the conversation continues while you use other apps. It needs the \"Display over other apps\" permission; without it, voice still works inside the app. You can stop the session any time from the Voice pill or the notification."
            ),
            FaqItem(
                "Voice replies sound choppy on my phone",
                "Replies are spoken sentence-by-sentence so the speech engine can keep up. If it still stutters, close other heavy apps and check that your TTS engine (Google Speech Services) is up to date in the Play Store."
            )
        )
    ),
    FaqSection(
        "Billing & Plans",
        listOf(
            FaqItem(
                "Is Fast AI free?",
                "Yes — this version is free and has no paid subscription. You only pay your own AI provider for your API usage (most providers have a free tier). There is no premium plan and nothing to buy in the app."
            )
        )
    ),
    FaqSection(
        "Troubleshooting",
        listOf(
            FaqItem(
                "Replies are slow",
                "Turn Web Search OFF for everyday chat — search grounding waits for the web before answering. Short greetings skip search automatically. Also check your internet connection; streaming replies (Gemini) appear word-by-word once the model starts."
            ),
            FaqItem(
                "The app says my Gemini key has no free tier",
                "That message comes from Google: the Cloud project behind that key has no free tier. Create a new API key in Google AI Studio inside a NEW project and paste it in the API Hub."
            ),
            FaqItem(
                "Web search results look messy in replies",
                "Replies are cleaned automatically: raw links are removed and sources are shown as a short \"Sources\" line with site names only. If a reply still looks wrong, use ↻ Regenerate under the message."
            ),
            FaqItem(
                "Notifications and announcements",
                "Admin announcements appear under the bell icon and in Settings → Notifications. A red dot means there is something you have not seen yet."
            )
        )
    )
)

/**
 * Full Help Center: searchable, sectioned FAQ with expandable answers.
 * Replaces the old one-paragraph popup behind Settings → Help Center.
 */
@Composable
fun HelpCenterScreen(
    onNavigateBack: () -> Unit
) {
    val strings = appStrings()
    var query by remember { mutableStateOf("") }
    var expandedKey by remember { mutableStateOf<String?>(null) }

    val normalizedQuery = query.trim().lowercase()
    val visibleSections = HELP_SECTIONS.mapNotNull { section ->
        val items = if (normalizedQuery.isEmpty()) {
            section.items
        } else {
            section.items.filter {
                it.question.lowercase().contains(normalizedQuery) ||
                    it.answer.lowercase().contains(normalizedQuery)
            }
        }
        if (items.isEmpty()) null else section.copy(items = items)
    }

    Scaffold(
        topBar = {
            TopBar(
                showBackButton = true,
                onBackClick = onNavigateBack
            )
        },
        containerColor = BackgroundDark
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                text = strings.helpTitle,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = TextPrimary
            )
            Text(
                text = "Guides and answers to common questions.",
                fontSize = 11.sp,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))

            // Search box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(SurfaceDark)
                    .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 11.dp)
            ) {
                if (query.isEmpty()) {
                    Text(text = "Search help…", color = TextTertiary, fontSize = 13.sp)
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    textStyle = TextStyle(color = TextPrimary, fontSize = 13.sp),
                    cursorBrush = SolidColor(NeonCyan),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (visibleSections.isEmpty()) {
                Text(
                    text = "No results for \"$query\". Try different words.",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }

            LazyColumn(modifier = Modifier.weight(1f)) {
                visibleSections.forEach { section ->
                    item(key = "section_${section.title}") {
                        Text(
                            text = section.title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = NeonCyan,
                            modifier = Modifier.padding(top = 10.dp, bottom = 6.dp)
                        )
                    }
                    items(section.items, key = { "${section.title}_${it.question}" }) { faq ->
                        val key = "${section.title}_${faq.question}"
                        val expanded = expandedKey == key
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(SurfaceDark.copy(alpha = 0.9f))
                                .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                                .clickable { expandedKey = if (expanded) null else key }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = faq.question,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = if (expanded) "−" else "+",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NeonCyan
                                )
                            }
                            if (expanded) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = faq.answer,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }
}
