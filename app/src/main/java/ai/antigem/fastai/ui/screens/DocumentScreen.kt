package ai.antigem.fastai.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.R
import ai.antigem.fastai.data.file.DocumentExtractor
import ai.antigem.fastai.data.file.ExtractedDocument
import ai.antigem.fastai.ui.components.GradientButton
import ai.antigem.fastai.ui.components.TopBar
import ai.antigem.fastai.ui.theme.BackgroundDark
import ai.antigem.fastai.ui.theme.CardBorder
import ai.antigem.fastai.ui.theme.NeonCyan
import ai.antigem.fastai.ui.theme.NeonPurple
import ai.antigem.fastai.ui.theme.SurfaceDark
import ai.antigem.fastai.ui.theme.SurfaceVariantDark
import ai.antigem.fastai.ui.theme.TextPrimary
import ai.antigem.fastai.ui.theme.TextSecondary
import ai.antigem.fastai.ui.theme.TextTertiary
import ai.antigem.fastai.viewmodel.ChatViewModel
import kotlinx.coroutines.launch

@Composable
fun DocumentScreen(
    chatViewModel: ChatViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToChat: () -> Unit
) {
    val chatState by chatViewModel.uiState.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val extractor = remember { DocumentExtractor(context) }

    var selectedDocument by remember { mutableStateOf<ExtractedDocument?>(null) }
    var isReadingFile by remember { mutableStateOf(false) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            isReadingFile = true
            scope.launch {
                val res = extractor.extractFromUri(uri)
                res.onSuccess { doc ->
                    selectedDocument = doc
                    isReadingFile = false
                    snackbarHostState.showSnackbar("Loaded '${doc.fileName}' (${doc.wordCount} words)")
                }.onFailure { ex ->
                    isReadingFile = false
                    snackbarHostState.showSnackbar("Failed to read file: ${ex.message}")
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopBar(
                currentModel = chatState.currentConfig?.modelName ?: "GPT-4o",
                showBackButton = true,
                onBackClick = onNavigateBack,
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
                .padding(16.dp)
                .testTag("document_screen_container")
        ) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceVariantDark),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_tools),
                        contentDescription = "Document AI",
                        tint = NeonCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Document & File Intelligence",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Extract, summarize and analyze PDFs, CSV, JSON and source code",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Upload Box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(SurfaceDark)
                    .border(1.dp, CardBorder, RoundedCornerShape(20.dp))
                    .clickable {
                        filePickerLauncher.launch(
                            arrayOf(
                                "text/*",
                                "application/pdf",
                                "application/json",
                                "text/csv",
                                "text/plain"
                            )
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                if (isReadingFile) {
                    CircularProgressIndicator(color = NeonCyan, modifier = Modifier.size(32.dp))
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_plus),
                            contentDescription = "Select File",
                            tint = NeonCyan,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (selectedDocument == null) "Tap to select PDF, TXT, CSV, or code file" else "Tap to choose a different file",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Supports up to 1MB text extraction per document",
                            color = TextTertiary,
                            fontSize = 10.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // File Information Card
            if (selectedDocument != null) {
                val doc = selectedDocument!!
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(SurfaceDark)
                        .border(1.dp, CardBorder, RoundedCornerShape(20.dp))
                        .padding(16.dp)
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = doc.fileName,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = NeonCyan,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${doc.fileSize / 1024} KB",
                                fontSize = 11.sp,
                                color = TextTertiary
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${doc.lineCount} lines • ${doc.wordCount} words • ${doc.mimeType}",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Preview box
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF070B16))
                                .padding(10.dp)
                        ) {
                            Text(
                                text = doc.textContent.take(600) + if (doc.textContent.length > 600) "..." else "",
                                color = TextSecondary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 15.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Actions
                        Text(
                            text = "Execute AI Actions on Document:",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        val actions = listOf(
                            "Summarize Document" to "Please read the following document and provide a clear executive summary with bullet points:\n\n```\n${doc.textContent.take(4000)}\n```",
                            "Extract Key Points & Action Items" to "Analyze this document and extract the top actionable points, key metrics, and takeaways:\n\n```\n${doc.textContent.take(4000)}\n```",
                            "Explain Complex Concepts" to "Explain the core concepts and findings described in this document in simple, accessible language:\n\n```\n${doc.textContent.take(4000)}\n```"
                        )

                        actions.forEach { (actionTitle, actionPrompt) ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(SurfaceVariantDark)
                                    .clickable {
                                        chatViewModel.sendMessage(actionPrompt)
                                        onNavigateToChat()
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = actionTitle,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary
                                    )
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_arrow),
                                        contentDescription = "Run",
                                        tint = NeonCyan,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
