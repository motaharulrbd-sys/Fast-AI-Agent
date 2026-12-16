package ai.antigem.fastai.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.R
import ai.antigem.fastai.data.model.ApiConfig
import ai.antigem.fastai.ui.components.GradientButton
import ai.antigem.fastai.ui.components.TopBar
import ai.antigem.fastai.ui.theme.BackgroundDark
import ai.antigem.fastai.ui.theme.CardBorder
import ai.antigem.fastai.ui.theme.NeonCyan
import ai.antigem.fastai.ui.theme.NeonPink
import ai.antigem.fastai.ui.theme.NeonPurple
import ai.antigem.fastai.ui.theme.SuccessGreen
import ai.antigem.fastai.ui.theme.SurfaceDark
import ai.antigem.fastai.ui.theme.SurfaceVariantDark
import ai.antigem.fastai.ui.theme.TextPrimary
import ai.antigem.fastai.ui.theme.TextSecondary
import ai.antigem.fastai.ui.theme.TextTertiary
import ai.antigem.fastai.viewmodel.SettingsViewModel

@Composable
fun ApiManagementScreen(
    settingsViewModel: SettingsViewModel,
    onNavigateBack: () -> Unit
) {
    val uiState by settingsViewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    var selectedProvider by remember { mutableStateOf("OpenAI") }
    var modelName by remember { mutableStateOf("gpt-4o") }
    var endpoint by remember { mutableStateOf("https://api.openai.com/v1/chat/completions") }
    var apiKey by remember { mutableStateOf("") }
    var editingId by remember { mutableStateOf<String?>(null) }
    var keyVisible by remember { mutableStateOf(false) }
    var providerDropdownExpanded by remember { mutableStateOf(false) }
    var advancedExpanded by remember { mutableStateOf(false) }

    val providerTemplates = mapOf(
        "Gemini" to Pair("gemini-3.5-flash", "https://generativelanguage.googleapis.com/v1beta/models"),
        "OpenAI" to Pair("gpt-4o", "https://api.openai.com/v1/chat/completions"),
        "Anthropic" to Pair("claude-sonnet-4-5", "https://api.anthropic.com/v1/messages"),
        "Groq" to Pair("openai/gpt-oss-20b", "https://api.groq.com/openai/v1/chat/completions"),
        "Grok" to Pair("grok-4", "https://api.x.ai/v1/chat/completions"),
        "DeepSeek" to Pair("deepseek-chat", "https://api.deepseek.com/v1/chat/completions"),
        "OpenRouter" to Pair("nvidia/nemotron-3-ultra-550b-a55b:free", "https://openrouter.ai/api/v1/chat/completions"),
        "Mistral" to Pair("mistral-large-latest", "https://api.mistral.ai/v1/chat/completions"),
        "Custom" to Pair("", "")
    )

    val quickModelOptions = mapOf(
        "Gemini" to listOf("gemini-3.5-flash", "gemini-3.8-flash", "gemini-3.5-flash-lite", "gemini-3.1-flash-lite"),
        "OpenAI" to listOf("gpt-4o", "gpt-4o-mini"),
        "Anthropic" to listOf("claude-sonnet-4-5", "claude-haiku-4-5"),
        "Groq" to listOf("openai/gpt-oss-20b", "openai/gpt-oss-120b"),
        "Grok" to listOf("grok-4", "grok-3", "grok-3-mini"),
        "DeepSeek" to listOf("deepseek-chat", "deepseek-reasoner"),
        "OpenRouter" to listOf("nvidia/nemotron-3-ultra-550b-a55b:free", "openai/gpt-4o", "anthropic/claude-sonnet-4.5", "google/gemini-3.5-flash", "meta-llama/llama-3.3-70b-instruct"),
        "Mistral" to listOf("mistral-large-latest", "mistral-medium-latest", "mistral-small-latest"),
        "Custom" to emptyList()
    )

    LaunchedEffect(uiState.snackBarMessage) {
        uiState.snackBarMessage?.let {
            snackbarHostState.showSnackbar(it)
            settingsViewModel.clearSnackBar()
        }
    }

    Scaffold(
        topBar = {
            TopBar(
                currentModel = "API Hub",
                showBackButton = true,
                onBackClick = onNavigateBack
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
                .testTag("api_management_screen")
        ) {
            // Header title
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceVariantDark),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_tools),
                        contentDescription = "API",
                        tint = NeonCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "API Keys",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Keys encrypted on this phone + saved to your account",
                        fontSize = 11.sp,
                        color = NeonCyan
                    )
                }
            }

            // v2.2.1 account key-sync status (Bengali, never silent)
            val vaultStatus by ai.antigem.fastai.data.repository.KeyVaultSync.status.collectAsState()
            vaultStatus?.let { msg ->
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceVariantDark)
                        .border(1.dp, CardBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Text(text = msg, fontSize = 12.sp, color = TextPrimary)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // v1.8 SIMPLE KEYS — the main flow. Two keys run the whole app:
            // Gemini powers Live Voice, Groq powers fast chat (several keys
            // rotate on rate limit), OpenAI is the automatic chat backup.
            Text(
                text = "FAST AI talks and chats through your own keys. Keys stay saved with your account — logout/reinstall-এর পর আবার লগইন করলেই ফিরে আসবে।",
                fontSize = 12.sp,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))

            SimpleKeyCard(
                title = "Voice — Gemini key",
                subtitle = "Powers live voice conversations.",
                statusText = when {
                    uiState.verifyingProvider == "Gemini" -> "Verifying…"
                    uiState.geminiVerified -> "✓ Verified"
                    uiState.geminiKeyError != null -> "⚠ সমস্যা আছে"
                    uiState.geminiKeySet -> "Key saved"
                    else -> "Not set"
                },
                statusOk = uiState.geminiVerified,
                statusError = uiState.geminiKeyError != null && !uiState.geminiVerified,
                helperText = when {
                    uiState.geminiVerified ->
                        "Key ঠিক আছে। Gemini Live স্মুথ ভয়েস চলবে।"
                    uiState.geminiKeyError != null -> uiState.geminiKeyError ?: ""
                    uiState.geminiKeySet ->
                        "Key সেভ আছে, কিন্তু এখনো verify হয়নি। Save চাপ দিয়ে যাচাই করো।"
                    else -> "স্মুথ লাইভ ভয়েসের জন্য Gemini key বসাও।"
                },
                saveLabel = "Save Gemini key",
                freeKeyLabel = "Get a free key at Google AI Studio ↗",
                freeKeyUrl = "https://aistudio.google.com/app/apikey",
                placeholder = "Paste your Gemini API key…",
                isVerifying = uiState.verifyingProvider == "Gemini",
                onSave = { settingsViewModel.saveSimpleKey("Gemini", it) }
            )

            Spacer(modifier = Modifier.height(12.dp))

            SimpleKeyCard(
                title = "Chat — Groq keys",
                subtitle = "Fast typed replies. Add several keys, separated by commas — they take turns if one is rate limited.",
                statusText = when {
                    uiState.verifyingProvider == "Groq" -> "Verifying…"
                    uiState.groqKeyCount == 0 -> "Not set"
                    uiState.groqVerified && uiState.groqKeyCount == 1 -> "✓ 1 key ready"
                    uiState.groqVerified -> "✓ ${uiState.groqKeyCount} keys ready"
                    uiState.groqKeyError != null -> "⚠ সমস্যা আছে"
                    else -> "${uiState.groqKeyCount} key saved"
                },
                statusOk = uiState.groqVerified,
                statusError = uiState.groqKeyError != null && !uiState.groqVerified,
                helperText = when {
                    uiState.groqVerified ->
                        "Key ঠিক আছে। Groq-এ চ্যাট দ্রুত আসবে।"
                    uiState.groqKeyError != null -> uiState.groqKeyError ?: ""
                    uiState.groqKeyCount > 0 ->
                        "Key সেভ আছে, কিন্তু এখনো verify হয়নি। Save চাপ দিয়ে যাচাই করো।"
                    else -> "দ্রুত চ্যাটের জন্য ফ্রি Groq key বসাও।"
                },
                saveLabel = "Save Groq keys",
                freeKeyLabel = "Get a free key at Groq ↗",
                freeKeyUrl = "https://console.groq.com/keys",
                placeholder = "Paste Groq key(s), comma separated…",
                isVerifying = uiState.verifyingProvider == "Groq",
                onSave = { settingsViewModel.saveSimpleKey("Groq", it) }
            )

            Spacer(modifier = Modifier.height(12.dp))

            SimpleKeyCard(
                title = "Chat backup — OpenAI key",
                subtitle = "If the Groq limit ends, chat automatically switches to ChatGPT (OpenAI).",
                statusText = when {
                    uiState.verifyingProvider == "OpenAI" -> "Verifying…"
                    uiState.openAiVerified -> "✓ Verified"
                    uiState.openAiKeyError != null -> "⚠ সমস্যা আছে"
                    uiState.openAiKeySet -> "Key saved"
                    else -> "Optional"
                },
                statusOk = uiState.openAiVerified,
                statusError = uiState.openAiKeyError != null && !uiState.openAiVerified,
                helperText = when {
                    uiState.openAiVerified ->
                        "Backup ঠিক আছে — Groq লিমিট শেষ হলে ChatGPT-তে যাবে।"
                    uiState.openAiKeyError != null -> uiState.openAiKeyError ?: ""
                    uiState.openAiKeySet ->
                        "Key সেভ আছে, কিন্তু এখনো verify হয়নি — backup নিশ্চিত না। Save চাপ দিয়ে যাচাই করো।"
                    else -> "Optional। OpenAI key-তে credit থাকলে তবেই backup চলবে।"
                },
                saveLabel = "Save OpenAI key",
                freeKeyLabel = "Get a key at OpenAI ↗",
                freeKeyUrl = "https://platform.openai.com/api-keys",
                placeholder = "Paste your OpenAI API key…",
                isVerifying = uiState.verifyingProvider == "OpenAI",
                onSave = { settingsViewModel.saveSimpleKey("OpenAI", it) }
            )

            Spacer(modifier = Modifier.height(12.dp))


            // v2.3 BUILDER key — OpenRouter free (NVIDIA Nemotron 3 Ultra)
            // powers Website Builder + App Builder + Web App builder chat.
            Text(
                text = "Builder — ওয়েবসাইট ও অ্যাপ বানানো (ফ্রি)",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "চ্যাট করে Website / Android App / Web App বানাও, " +
                    "Preview অ্যাপের ভিতরেই। নিজের ফ্রি OpenRouter key দিয়ে " +
                    "NVIDIA Nemotron 3 Ultra চলবে।",
                fontSize = 12.sp,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))

            SimpleKeyCard(
                title = "Builder — OpenRouter (free)",
                subtitle = "Website Builder + App Builder. Free model: " +
                    "NVIDIA Nemotron 3 Ultra 550B.",
                statusText = when {
                    uiState.verifyingProvider == "OpenRouter" -> "Verifying…"
                    uiState.openRouterVerified -> "✓ Verified"
                    uiState.openRouterKeyError != null -> "⚠ সমস্যা আছে"
                    uiState.openRouterKeySet -> "Key saved"
                    else -> "Not set"
                },
                statusOk = uiState.openRouterVerified,
                statusError = uiState.openRouterKeyError != null && !uiState.openRouterVerified,
                helperText = when {
                    uiState.openRouterVerified ->
                        "Key ঠিক আছে ✓ Builder চলবে। ফ্রি লিমিট: মিনিটে ২০, দিনে ৫০ বার।"
                    uiState.openRouterKeyError != null -> uiState.openRouterKeyError ?: ""
                    uiState.openRouterKeySet ->
                        "Key সেভ আছে, কিন্তু এখনো verify হয়নি। Save চাপ দিয়ে যাচাই করো।"
                    else -> "openrouter.ai-তে ফ্রি অ্যাকাউন্ট খুলে key বানিয়ে এখানে বসাও — কার্ড লাগে না।"
                },
                saveLabel = "Save OpenRouter key",
                freeKeyLabel = "ফ্রি key নাও — openrouter.ai/keys ↗",
                freeKeyUrl = "https://openrouter.ai/keys",
                placeholder = "Paste your OpenRouter key (sk-or-…)…",
                isVerifying = uiState.verifyingProvider == "OpenRouter",
                onSave = { settingsViewModel.saveOpenRouterKey(it) }
            )

            Spacer(modifier = Modifier.height(20.dp))

            // v1.9 IMAGE keys — free image create + edit in Image Studio.
            Text(
                text = "Image Studio — ছবি তৈরি ও এডিট (ফ্রি)",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "নিজের ফ্রি key দিয়ে ছবি বানাও ও এডিট করো (ব্যাকগ্রাউন্ড বদল ইত্যাদি)। " +
                    "Cloudflare-এ প্রতিদিন ফ্রি, Pollinations-এ Quest Pollen।",
                fontSize = 12.sp,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))

            CloudflareKeyCard(
                statusText = when {
                    uiState.verifyingProvider == "Cloudflare" -> "Verifying…"
                    uiState.cloudflareVerified -> "✓ Verified"
                    uiState.cloudflareKeyError != null -> "⚠ সমস্যা আছে"
                    uiState.cloudflareKeySet -> "Key saved"
                    else -> "Not set"
                },
                statusOk = uiState.cloudflareVerified,
                statusError = uiState.cloudflareKeyError != null && !uiState.cloudflareVerified,
                helperText = when {
                    uiState.cloudflareVerified ->
                        "ঠিক আছে ✓ প্রতিদিন ~৮০-৯৫টা ফ্রি ছবি তৈরি + এডিট (সকাল ৬টায় রিসেট)।"
                    uiState.cloudflareKeyError != null -> uiState.cloudflareKeyError ?: ""
                    uiState.cloudflareKeySet ->
                        "সেভ আছে, কিন্তু এখনো verify হয়নি। Save চাপ দিয়ে যাচাই করো।"
                    else -> "ফ্রি অ্যাকাউন্ট খুলে Account ID আর API Token বসাও — কার্ড লাগে না। " +
                        "Token-এর permission: Account → Workers AI → Read।"
                },
                isVerifying = uiState.verifyingProvider == "Cloudflare",
                onSave = { accountId, token ->
                    settingsViewModel.saveCloudflareKey(accountId, token)
                }
            )

            Spacer(modifier = Modifier.height(12.dp))

            SimpleKeyCard(
                title = "Image — Pollinations (free)",
                subtitle = "ছবি তৈরি + এডিট। Quests করে ফ্রি Pollen নাও (একবারের starter balance)।",
                statusText = when {
                    uiState.verifyingProvider == "Pollinations" -> "Verifying…"
                    uiState.pollinationsVerified -> "✓ Verified"
                    uiState.pollinationsKeyError != null -> "⚠ সমস্যা আছে"
                    uiState.pollinationsKeySet -> "Key saved"
                    else -> "Not set"
                },
                statusOk = uiState.pollinationsVerified,
                statusError = uiState.pollinationsKeyError != null && !uiState.pollinationsVerified,
                helperText = when {
                    uiState.pollinationsVerified ->
                        "Key ঠিক আছে ✓ Image Studio-তে Pollinations বেছে ছবি বানাও।"
                    uiState.pollinationsKeyError != null -> uiState.pollinationsKeyError ?: ""
                    uiState.pollinationsKeySet ->
                        "Key সেভ আছে, কিন্তু এখনো verify হয়নি। Save চাপ দিয়ে যাচাই করো।"
                    else -> "enter.pollinations.ai-তে ফ্রি অ্যাকাউন্ট খুলে sk_ secret key বানাও, " +
                        "তারপর Quests করে ফ্রি Pollen নাও।"
                },
                saveLabel = "Save Pollinations key",
                freeKeyLabel = "ফ্রি key নাও — enter.pollinations.ai ↗",
                freeKeyUrl = "https://enter.pollinations.ai/keys",
                placeholder = "Paste Pollinations sk_ key…",
                isVerifying = uiState.verifyingProvider == "Pollinations",
                onSave = { settingsViewModel.savePollinationsKey(it) }
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Advanced: every other provider, collapsed by default so the
            // main flow stays the three cards above.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(SurfaceDark.copy(alpha = 0.9f))
                    .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                    .clickable { advancedExpanded = !advancedExpanded }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Advanced providers",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Claude, DeepSeek, OpenRouter, Custom…",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
                Text(
                    text = if (advancedExpanded) "Hide ▲" else "Show ▼",
                    fontSize = 12.sp,
                    color = NeonCyan,
                    fontWeight = FontWeight.Bold
                )
            }

            if (advancedExpanded) {
            Spacer(modifier = Modifier.height(14.dp))

            // Configuration Form Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(SurfaceDark.copy(alpha = 0.9f))
                    .border(1.dp, CardBorder, RoundedCornerShape(22.dp))
                    .padding(16.dp)
                    .testTag("api_config_form")
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (editingId != null) "Edit AI Provider Config" else "Add / Update AI Provider",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )

                        // Direct Link to Developer Console
                        val portalUrl = when (selectedProvider.lowercase()) {
                            "openai" -> "https://platform.openai.com/api-keys"
                            "anthropic" -> "https://console.anthropic.com/settings/keys"
                            "gemini" -> "https://aistudio.google.com/app/apikey"
                            "groq" -> "https://console.groq.com/keys"
                            "grok" -> "https://console.x.ai"
                            "deepseek" -> "https://platform.deepseek.com/api_keys"
                            "openrouter" -> "https://openrouter.ai/keys"
                            "mistral" -> "https://console.mistral.ai/api-keys"
                            else -> "https://fastai.app"
                        }

                        Text(
                            text = "Get Key ↗",
                            fontSize = 11.sp,
                            color = NeonCyan,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable {
                                try {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(portalUrl))
                                    context.startActivity(intent)
                                } catch (_: Exception) {}
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Provider Dropdown
                    Text("Provider Name", fontSize = 11.sp, color = TextSecondary, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Box {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(SurfaceVariantDark)
                                .border(1.dp, CardBorder, RoundedCornerShape(14.dp))
                                .clickable { providerDropdownExpanded = true }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = selectedProvider, color = TextPrimary, fontSize = 13.sp)
                            Icon(
                                painter = painterResource(id = R.drawable.ic_arrow),
                                contentDescription = "Select",
                                tint = TextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = providerDropdownExpanded,
                            onDismissRequest = { providerDropdownExpanded = false },
                            modifier = Modifier.background(SurfaceDark).border(1.dp, CardBorder, RoundedCornerShape(12.dp))
                        ) {
                            providerTemplates.keys.forEach { p ->
                                DropdownMenuItem(
                                    text = { Text(text = p, color = TextPrimary, fontSize = 13.sp) },
                                    onClick = {
                                        selectedProvider = p
                                        val template = providerTemplates[p]
                                        if (template != null) {
                                            modelName = template.first
                                            endpoint = template.second
                                        }
                                        providerDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Model Name
                    Text("Model Name", fontSize = 11.sp, color = TextSecondary, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedTextField(
                        value = modelName,
                        onValueChange = { modelName = it },
                        modifier = Modifier.fillMaxWidth().testTag("config_model_name_input"),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NeonCyan,
                            unfocusedBorderColor = CardBorder,
                            focusedContainerColor = SurfaceVariantDark,
                            unfocusedContainerColor = SurfaceVariantDark,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )
                    // Quick Model Selection Chips
                    val currentOptions = quickModelOptions[selectedProvider] ?: emptyList()
                    if (currentOptions.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            currentOptions.take(4).forEach { option ->
                                val isChosen = modelName.equals(option, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isChosen) NeonCyan.copy(alpha = 0.25f) else SurfaceVariantDark)
                                        .border(1.dp, if (isChosen) NeonCyan else CardBorder, RoundedCornerShape(8.dp))
                                        .clickable { modelName = option }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = option.removePrefix("gemini-").removePrefix("claude-"),
                                        fontSize = 10.sp,
                                        color = if (isChosen) NeonCyan else TextSecondary,
                                        fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Endpoint
                    Text("Endpoint URL / Base URL", fontSize = 11.sp, color = TextSecondary, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedTextField(
                        value = endpoint,
                        onValueChange = { endpoint = it },
                        modifier = Modifier.fillMaxWidth().testTag("config_endpoint_input"),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NeonCyan,
                            unfocusedBorderColor = CardBorder,
                            focusedContainerColor = SurfaceVariantDark,
                            unfocusedContainerColor = SurfaceVariantDark,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // API Key
                    Text("API Key", fontSize = 11.sp, color = TextSecondary, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        modifier = Modifier.fillMaxWidth().testTag("config_api_key_input"),
                        singleLine = true,
                        visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        placeholder = {
                            Text(
                                if (editingId != null) "Leave blank to keep your existing key" else "Paste your API key here...",
                                color = TextTertiary, fontSize = 12.sp
                            )
                        },
                        trailingIcon = {
                            IconButton(onClick = { keyVisible = !keyVisible }) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_settings),
                                    contentDescription = "Toggle Visibility",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NeonCyan,
                            unfocusedBorderColor = CardBorder,
                            focusedContainerColor = SurfaceVariantDark,
                            unfocusedContainerColor = SurfaceVariantDark,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Save / Cancel row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (editingId != null) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(SurfaceVariantDark)
                                    .border(1.dp, CardBorder, RoundedCornerShape(18.dp))
                                    .clickable {
                                        editingId = null
                                        apiKey = ""
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Cancel", color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        GradientButton(
                            text = if (editingId != null) "Update Config" else "Save Config",
                            onClick = {
                                // One slot per provider: when not editing a
                                // specific card, save into the provider's
                                // existing config (e.g. the seeded template)
                                // instead of minting a duplicate id like
                                // "gemini_<timestamp>".
                                val existingForProvider = uiState.apiConfigs.firstOrNull {
                                    it.providerName.equals(selectedProvider, ignoreCase = true)
                                }
                                val targetId = editingId ?: existingForProvider?.id
                                    ?: "${selectedProvider.lowercase()}_default"
                                val existingTarget = uiState.apiConfigs.find { it.id == targetId }
                                val effectiveKey = if (apiKey.isNotBlank()) {
                                    apiKey.trim()
                                } else {
                                    // Blank field = keep the key already stored
                                    // for this config (never load it into the
                                    // form, and never wipe it on save).
                                    existingTarget?.apiKey ?: ""
                                }
                                val newConfig = ApiConfig(
                                    id = targetId,
                                    providerName = selectedProvider,
                                    modelName = modelName.trim(),
                                    endpoint = endpoint.trim(),
                                    apiKey = effectiveKey,
                                    isEnabled = true,
                                    isDefault = existingTarget?.isDefault ?: false
                                )
                                settingsViewModel.saveConfig(newConfig)
                                editingId = null
                                apiKey = ""
                            },
                            modifier = Modifier.weight(1f),
                            testTag = "save_config_button"
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Saved Configurations List Header
            Text(
                text = "Saved Provider Configurations (${uiState.apiConfigs.count { !it.isImageOnlyProvider }})",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )

            Spacer(modifier = Modifier.height(10.dp))

            // List of ApiConfigs (image-only providers live in their own
            // cards above and must never be set as the chat model)
            uiState.apiConfigs.filter { !it.isImageOnlyProvider }.forEach { config ->
                val isSelected = uiState.selectedConfigId == config.id
                val testMsg = uiState.testResults[config.id]

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(SurfaceDark)
                        .border(1.dp, if (isSelected) NeonCyan.copy(alpha = 0.8f) else CardBorder, RoundedCornerShape(20.dp))
                        .padding(14.dp)
                        .testTag("api_config_item_${config.id}")
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = config.providerName,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(NeonCyan.copy(alpha = 0.2f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text("Active", fontSize = 9.sp, color = NeonCyan, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                Text(
                                    text = "Model: ${config.modelName}",
                                    fontSize = 12.sp,
                                    color = NeonPurple,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Key: ${config.maskedKey}",
                                    fontSize = 10.sp,
                                    color = if (config.isConfigured) TextTertiary else NeonPink
                                )
                            }

                            // Switch enabled
                            Switch(
                                checked = config.isEnabled,
                                onCheckedChange = { settingsViewModel.toggleConfigEnabled(config.id, it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = TextPrimary,
                                    checkedTrackColor = NeonCyan,
                                    uncheckedThumbColor = TextSecondary,
                                    uncheckedTrackColor = SurfaceVariantDark
                                )
                            )
                        }

                        // Test feedback if present
                        if (testMsg != null) {
                            Text(
                                text = testMsg,
                                fontSize = 11.sp,
                                color = if (testMsg.startsWith("Connected")) SuccessGreen else NeonPink,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Capabilities Pills
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            config.supportedCapabilities.take(4).forEach { cap ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(SurfaceVariantDark)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(text = cap, fontSize = 9.sp, color = TextTertiary)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Actions Row: Set Active, Test, Edit, Delete
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!isSelected) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(SurfaceVariantDark)
                                        .clickable { settingsViewModel.setSelectedConfig(config.id) }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text("Set Active", fontSize = 11.sp, color = NeonCyan, fontWeight = FontWeight.Bold)
                                }
                            }

                            // Test Button
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(SurfaceVariantDark)
                                    .clickable { settingsViewModel.testConfig(config) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("test_config_${config.id}")
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Test", fontSize = 11.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                    if (uiState.isTesting) {
                                        Spacer(modifier = Modifier.width(4.dp))
                                        CircularProgressIndicator(color = NeonCyan, modifier = Modifier.size(10.dp), strokeWidth = 1.5.dp)
                                    }
                                }
                            }

                            // Edit Button
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(SurfaceVariantDark)
                                    .clickable {
                                        editingId = config.id
                                        selectedProvider = config.providerName
                                        modelName = config.modelName
                                        endpoint = config.endpoint
                                        // Privacy: never load the saved key back
                                        // into the form. Blank = keep existing key.
                                        apiKey = ""
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("edit_config_${config.id}")
                            ) {
                                Text("Edit", fontSize = 11.sp, color = TextSecondary, fontWeight = FontWeight.Medium)
                            }

                            Spacer(modifier = Modifier.weight(1f))

                            // Delete Button
                            IconButton(
                                onClick = { settingsViewModel.deleteConfig(config.id) },
                                modifier = Modifier.size(30.dp).testTag("delete_config_${config.id}")
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_more),
                                    contentDescription = "Delete",
                                    tint = Color(0xFFEF4444),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            } // end Advanced providers

            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

/**
 * One v1.8 simple key card (Voice/Gemini, Chat/Groq, Backup/OpenAI),
 * modelled on the reference screenshot: title + status chip, masked key
 * field, full-width save button (saves + verifies), helper line and a
 * free-key link. The saved key is never loaded back into the field;
 * saving with a blank field keeps the stored key and re-verifies it.
 */
@Composable
private fun SimpleKeyCard(
    title: String,
    subtitle: String,
    statusText: String,
    statusOk: Boolean,
    statusError: Boolean = false,
    helperText: String,
    saveLabel: String,
    freeKeyLabel: String,
    freeKeyUrl: String,
    placeholder: String,
    isVerifying: Boolean,
    onSave: (String) -> Unit
) {
    val context = LocalContext.current
    var keyText by remember(title) { mutableStateOf("") }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(SurfaceDark.copy(alpha = 0.9f))
            .border(1.dp, CardBorder, RoundedCornerShape(22.dp))
            .padding(16.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = statusText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        statusOk -> SuccessGreen
                        statusError -> Color(0xFFEF4444)
                        else -> TextTertiary
                    }
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = subtitle, fontSize = 12.sp, color = TextSecondary)
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = keyText,
                onValueChange = { keyText = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                placeholder = { Text(placeholder, color = TextTertiary, fontSize = 12.sp) },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NeonPurple,
                    unfocusedBorderColor = CardBorder,
                    focusedContainerColor = SurfaceVariantDark,
                    unfocusedContainerColor = SurfaceVariantDark,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                )
            )
            Spacer(modifier = Modifier.height(12.dp))
            GradientButton(
                text = if (isVerifying) "Verifying…" else saveLabel,
                onClick = {
                    onSave(keyText)
                    keyText = ""
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = helperText,
                fontSize = 12.sp,
                color = when {
                    statusOk -> SuccessGreen
                    statusError -> Color(0xFFEF4444)
                    else -> TextSecondary
                }
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = freeKeyLabel,
                fontSize = 12.sp,
                color = NeonPurple,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(freeKeyUrl)))
                    } catch (_: Exception) {}
                }
            )
        }
    }
}

/**
 * v1.9 Cloudflare image card: Account ID (plain) + API Token (masked).
 * Saved values are never loaded back; blank fields keep what is stored.
 */
@Composable
private fun CloudflareKeyCard(
    statusText: String,
    statusOk: Boolean,
    statusError: Boolean = false,
    helperText: String,
    isVerifying: Boolean,
    onSave: (String, String) -> Unit
) {
    val context = LocalContext.current
    var accountIdText by remember { mutableStateOf("") }
    var tokenText by remember { mutableStateOf("") }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(SurfaceDark.copy(alpha = 0.9f))
            .border(1.dp, CardBorder, RoundedCornerShape(22.dp))
            .padding(16.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Image — Cloudflare (free) ⭐",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = statusText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        statusOk -> SuccessGreen
                        statusError -> Color(0xFFEF4444)
                        else -> TextTertiary
                    }
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "প্রতিদিন ~৮০-৯৫টা ফ্রি ছবি — তৈরি + এডিট দুটোই। কার্ড লাগে না।",
                fontSize = 12.sp,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = accountIdText,
                onValueChange = { accountIdText = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = {
                    Text("Cloudflare Account ID বসাও…", color = TextTertiary, fontSize = 12.sp)
                },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NeonPurple,
                    unfocusedBorderColor = CardBorder,
                    focusedContainerColor = SurfaceVariantDark,
                    unfocusedContainerColor = SurfaceVariantDark,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                )
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = tokenText,
                onValueChange = { tokenText = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                placeholder = {
                    Text("Cloudflare API Token বসাও…", color = TextTertiary, fontSize = 12.sp)
                },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NeonPurple,
                    unfocusedBorderColor = CardBorder,
                    focusedContainerColor = SurfaceVariantDark,
                    unfocusedContainerColor = SurfaceVariantDark,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                )
            )
            Spacer(modifier = Modifier.height(12.dp))
            GradientButton(
                text = if (isVerifying) "Verifying…" else "Save Cloudflare key",
                onClick = {
                    onSave(accountIdText, tokenText)
                    accountIdText = ""
                    tokenText = ""
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = helperText,
                fontSize = 12.sp,
                color = when {
                    statusOk -> SuccessGreen
                    statusError -> Color(0xFFEF4444)
                    else -> TextSecondary
                }
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "ফ্রি অ্যাকাউন্ট খোলো — dash.cloudflare.com/sign-up ↗",
                fontSize = 12.sp,
                color = NeonPurple,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable {
                    try {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://dash.cloudflare.com/sign-up")
                            )
                        )
                    } catch (_: Exception) {}
                }
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "API Token বানাও — dash.cloudflare.com/profile/api-tokens ↗",
                fontSize = 12.sp,
                color = NeonPurple,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable {
                    try {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://dash.cloudflare.com/profile/api-tokens")
                            )
                        )
                    } catch (_: Exception) {}
                }
            )
        }
    }
}
