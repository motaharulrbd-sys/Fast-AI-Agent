package ai.antigem.fastai.ui.screens

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import ai.antigem.R
import ai.antigem.fastai.data.image.GeneratedImage
import ai.antigem.fastai.data.image.ImageErrors
import ai.antigem.fastai.data.image.ImageProviderChoice
import ai.antigem.fastai.data.image.ImageService
import ai.antigem.fastai.data.image.ImageStudioException
import ai.antigem.fastai.ui.components.GradientButton
import ai.antigem.fastai.ui.components.TopBar
import ai.antigem.fastai.ui.theme.BackgroundDark
import ai.antigem.fastai.ui.theme.CardBorder
import ai.antigem.fastai.ui.theme.FastAiGradient
import ai.antigem.fastai.ui.theme.NeonCyan
import ai.antigem.fastai.ui.theme.NeonPink
import ai.antigem.fastai.ui.theme.SurfaceDark
import ai.antigem.fastai.ui.theme.SurfaceVariantDark
import ai.antigem.fastai.ui.theme.TextPrimary
import ai.antigem.fastai.ui.theme.TextSecondary
import ai.antigem.fastai.ui.theme.TextTertiary
import ai.antigem.fastai.viewmodel.ChatViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * v1.9 Image Studio: Create (prompt → image) and Edit (photo + prompt →
 * edited image, e.g. background change) on the user's own free keys —
 * Cloudflare (default, daily free) or Pollinations (Quest Pollen) — with
 * paid OpenAI kept as an option. Vision analysis tab kept from before.
 */
@Composable
fun ImageStudioScreen(
    chatViewModel: ChatViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToChat: () -> Unit,
    onNavigateToApiKeys: () -> Unit = onNavigateToSettings
) {
    val chatState by chatViewModel.uiState.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val imageService = remember { ImageService(context) }

    var selectedTab by remember { mutableStateOf("Create") } // Create | Edit | Vision
    var provider by remember { mutableStateOf(ImageProviderChoice.CLOUDFLARE) }
    var sizeChoice by remember { mutableStateOf("Square") } // Square | Portrait | Landscape
    var prompt by remember { mutableStateOf("") }
    var editPrompt by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<GeneratedImage?>(null) }
    var resultBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isWorking by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var errorNeedsKey by remember { mutableStateOf(false) }

    // Edit / Vision source photo
    var selectedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var visionQuestion by remember {
        mutableStateOf("Analyze this image in detail and describe its core components.")
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                try {
                    selectedBitmap = withContext(Dispatchers.IO) {
                        decodeSampled(context, uri, maxDim = 1600)
                    }
                    if (selectedBitmap == null) {
                        Toast.makeText(
                            context, "ছবিটা পড়া যায়নি। অন্য ছবি বেছে নাও।",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(
                        context, "ছবি লোড হয়নি: ${e.message}", Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    fun sizePx(): Pair<Int, Int> = when (sizeChoice) {
        "Portrait" -> 768 to 1024
        "Landscape" -> 1024 to 768
        else -> 1024 to 1024
    }

    fun runImage(editMode: Boolean) {
        val text = if (editMode) editPrompt.trim() else prompt.trim()
        if (text.isBlank()) {
            errorText = if (editMode) {
                "কী বদলাতে চাও লিখো — যেমন: background change to a beach at sunset"
            } else {
                "ছবির বর্ণনা লিখো — যেমন: a cat sitting on a rooftop at sunset"
            }
            errorNeedsKey = false
            return
        }
        if (editMode && selectedBitmap == null) {
            errorText = "আগে একটা ছবি বেছে নাও, তারপর কী বদলাবে লিখো।"
            errorNeedsKey = false
            return
        }
        if (!imageService.hasKey(provider)) {
            errorText = ImageErrors.missingKey(provider)
            errorNeedsKey = true
            return
        }
        errorText = null
        errorNeedsKey = false
        isWorking = true
        val (w, h) = sizePx()
        val source = selectedBitmap
        scope.launch {
            val res = if (editMode && source != null) {
                imageService.edit(provider, text, source, w, h)
            } else {
                imageService.generate(provider, text, w, h)
            }
            isWorking = false
            res.onSuccess { img ->
                result = img
                resultBitmap = withContext(Dispatchers.IO) {
                    BitmapFactory.decodeByteArray(img.bytes, 0, img.bytes.size)
                }
                snackbarHostState.showSnackbar("ছবি তৈরি ✓")
            }.onFailure { ex ->
                errorText = ex.message ?: "ছবি হয়নি। আবার চেষ্টা করো।"
                errorNeedsKey = (ex as? ImageStudioException)?.needsKey == true
            }
        }
    }

    Scaffold(
        topBar = {
            TopBar(
                currentModel = chatState.currentConfig?.modelName ?: "Image Studio",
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
                .testTag("image_studio_container")
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceVariantDark),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_image),
                        contentDescription = "Image Studio",
                        tint = NeonCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Image Studio",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "ফ্রি key দিয়ে ছবি তৈরি ও এডিট — নিজের অ্যাকাউন্টে",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Tabs: Create / Edit / Vision
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(SurfaceDark)
                    .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                listOf(
                    "Create" to "তৈরি করো",
                    "Edit" to "এডিট করো",
                    "Vision" to "Vision"
                ).forEach { (tab, label) ->
                    val isSelected = selectedTab == tab
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .clip(RoundedCornerShape(14.dp))
                            .then(
                                if (isSelected) Modifier.background(FastAiGradient)
                                else Modifier.background(Color.Transparent)
                            )
                            .clickable { selectedTab = tab },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) TextPrimary else TextSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (selectedTab == "Vision") {
                VisionSection(
                    selectedBitmap = selectedBitmap,
                    visionQuestion = visionQuestion,
                    onQuestionChange = { visionQuestion = it },
                    onPickPhoto = { photoPickerLauncher.launch("image/*") },
                    onSend = {
                        val bitmap = selectedBitmap
                        if (bitmap == null) {
                            scope.launch {
                                snackbarHostState.showSnackbar("আগে একটা ছবি বেছে নাও।")
                            }
                            return@VisionSection
                        }
                        scope.launch {
                            val base64 = withContext(Dispatchers.IO) {
                                val out = ByteArrayOutputStream()
                                bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
                                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                            }
                            chatViewModel.setAttachedImage(base64)
                            chatViewModel.sendMessage(visionQuestion)
                            onNavigateToChat()
                        }
                    }
                )
            } else {
                val editMode = selectedTab == "Edit"

                // Provider selector
                Text(
                    text = "Provider বেছে নাও",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                ImageProviderChoice.values().forEach { choice ->
                    val isSelected = provider == choice
                    val keySet = imageService.hasKey(choice)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isSelected) NeonCyan.copy(alpha = 0.15f) else SurfaceDark
                            )
                            .border(
                                1.dp,
                                if (isSelected) NeonCyan else CardBorder,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable { provider = choice }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = choice.label,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                Text(
                                    text = choice.hintBn,
                                    fontSize = 11.sp,
                                    color = TextSecondary
                                )
                            }
                            Text(
                                text = if (keySet) "key আছে ✓" else "key নেই",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (keySet) NeonCyan else NeonPink
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Size selector
                Text(
                    text = "ছবির সাইজ",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "Square" to "Square 1:1",
                        "Portrait" to "Portrait 3:4",
                        "Landscape" to "Landscape 4:3"
                    ).forEach { (value, label) ->
                        val isSelected = sizeChoice == value
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) NeonCyan.copy(alpha = 0.2f)
                                    else SurfaceVariantDark
                                )
                                .border(
                                    1.dp,
                                    if (isSelected) NeonCyan else CardBorder,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable { sizeChoice = value }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) NeonCyan else TextSecondary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (editMode) {
                    Text(
                        text = "যে ছবিটা এডিট করবে",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(SurfaceDark)
                            .border(1.dp, CardBorder, RoundedCornerShape(20.dp))
                            .clickable { photoPickerLauncher.launch("image/*") },
                        contentAlignment = Alignment.Center
                    ) {
                        if (selectedBitmap != null) {
                            Image(
                                bitmap = selectedBitmap!!.asImageBitmap(),
                                contentDescription = "এডিটের ছবি",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_image),
                                    contentDescription = "ছবি বেছে নাও",
                                    tint = NeonCyan,
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "গ্যালারি থেকে ছবি বেছে নিতে ট্যাপ করো",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                    if (selectedBitmap != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "অন্য ছবি বেছে নাও",
                            fontSize = 12.sp,
                            color = NeonCyan,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable {
                                photoPickerLauncher.launch("image/*")
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                Text(
                    text = if (editMode) "কী বদলাতে চাও?" else "ছবির বর্ণনা লিখো",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(96.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceDark)
                        .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                        .padding(12.dp)
                ) {
                    val value = if (editMode) editPrompt else prompt
                    if (value.isEmpty()) {
                        Text(
                            text = if (editMode) {
                                "e.g. change the background to a beach at sunset, keep the person same"
                            } else {
                                "e.g. a futuristic Dhaka street with neon lights, photorealistic"
                            },
                            color = TextTertiary,
                            fontSize = 12.sp
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = { if (editMode) editPrompt = it else prompt = it },
                        textStyle = TextStyle(color = TextPrimary, fontSize = 13.sp),
                        cursorBrush = SolidColor(NeonCyan),
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                GradientButton(
                    text = when {
                        isWorking -> "ছবি হচ্ছে… একটু অপেক্ষা করো"
                        editMode -> "ছবি এডিট করো"
                        else -> "ছবি তৈরি করো"
                    },
                    isLoading = isWorking,
                    enabled = !isWorking,
                    onClick = { runImage(editMode) },
                    testTag = "generate_image_button"
                )

                if (isWorking) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            color = NeonCyan,
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${provider.providerName}-এ পাঠানো হয়েছে…",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }

                if (errorText != null) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(NeonPink.copy(alpha = 0.12f))
                            .border(1.dp, NeonPink.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                            .padding(12.dp)
                    ) {
                        Column {
                            Text(
                                text = errorText ?: "",
                                fontSize = 12.sp,
                                color = TextPrimary
                            )
                            if (errorNeedsKey) {
                                Spacer(modifier = Modifier.height(10.dp))
                                GradientButton(
                                    text = "Settings → API Keys-এ যাও",
                                    onClick = onNavigateToApiKeys,
                                    modifier = Modifier.fillMaxWidth(),
                                    testTag = "image_go_settings_button"
                                )
                            }
                        }
                    }
                }

                val img = result
                val bmp = resultBitmap
                if (img != null && bmp != null) {
                    Spacer(modifier = Modifier.height(18.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(SurfaceDark)
                            .border(1.dp, CardBorder, RoundedCornerShape(20.dp))
                            .padding(12.dp)
                    ) {
                        Column {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "তৈরি ছবি",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(
                                        bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)
                                    )
                                    .clip(RoundedCornerShape(16.dp)),
                                contentScale = ContentScale.Fit
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "${img.providerLabel} • ${img.modelLabel} • ${bmp.width}×${bmp.height}",
                                fontSize = 11.sp,
                                color = NeonCyan,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                GradientButton(
                                    text = "গ্যালারিতে সেভ",
                                    onClick = {
                                        scope.launch {
                                            val ok = withContext(Dispatchers.IO) {
                                                saveToGallery(context, img)
                                            }
                                            snackbarHostState.showSnackbar(
                                                if (ok) "গ্যালারিতে সেভ হয়েছে ✓ (Pictures/FastAI)"
                                                else "সেভ হয়নি। আবার চেষ্টা করো।"
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    testTag = "save_image_button"
                                )
                                GradientButton(
                                    text = "Share করো",
                                    onClick = {
                                        scope.launch {
                                            val shared = withContext(Dispatchers.IO) {
                                                shareImage(context, img)
                                            }
                                            if (!shared) {
                                                snackbarHostState.showSnackbar(
                                                    "Share হয়নি। আগে গ্যালারিতে সেভ করে নাও।"
                                                )
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    testTag = "share_image_button"
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun VisionSection(
    selectedBitmap: Bitmap?,
    visionQuestion: String,
    onQuestionChange: (String) -> Unit,
    onPickPhoto: () -> Unit,
    onSend: () -> Unit
) {
    Text(
        text = "Select Image to Inspect",
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = TextSecondary
    )
    Spacer(modifier = Modifier.height(6.dp))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(SurfaceDark)
            .border(1.dp, CardBorder, RoundedCornerShape(20.dp))
            .clickable { onPickPhoto() },
        contentAlignment = Alignment.Center
    ) {
        if (selectedBitmap != null) {
            Image(
                bitmap = selectedBitmap.asImageBitmap(),
                contentDescription = "Selected Picture",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_image),
                    contentDescription = "Pick Image",
                    tint = NeonCyan,
                    modifier = Modifier.size(36.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Tap to pick photo from gallery",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            }
        }
    }
    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = "Question or Analysis Goal",
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = TextSecondary
    )
    Spacer(modifier = Modifier.height(4.dp))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceDark)
            .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
            .padding(10.dp)
    ) {
        BasicTextField(
            value = visionQuestion,
            onValueChange = onQuestionChange,
            textStyle = TextStyle(color = TextPrimary, fontSize = 12.sp),
            cursorBrush = SolidColor(NeonCyan),
            modifier = Modifier.fillMaxSize()
        )
    }
    Spacer(modifier = Modifier.height(14.dp))
    GradientButton(
        text = "Send to Vision AI Model",
        onClick = onSend,
        testTag = "send_vision_button"
    )
}

/** Sampled decode so a huge gallery photo cannot OOM the app. */
private fun decodeSampled(context: Context, uri: Uri, maxDim: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxDim) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, opts)
    }
}

private fun imageFileName(img: GeneratedImage): String {
    val ext = when (img.mimeType) {
        "image/jpeg" -> "jpg"
        "image/webp" -> "webp"
        else -> "png"
    }
    return "FastAI_${System.currentTimeMillis()}.$ext"
}

private fun saveToGallery(context: Context, img: GeneratedImage): Boolean {
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, imageFileName(img))
                put(MediaStore.Images.Media.MIME_TYPE, img.mimeType)
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/FastAI"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
            ) ?: return false
            context.contentResolver.openOutputStream(uri)?.use { it.write(img.bytes) }
                ?: return false
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
            true
        } else {
            // Pre-Android-10 without a storage permission: app pictures dir.
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                ?: return false
            File(dir, imageFileName(img)).writeBytes(img.bytes)
            true
        }
    } catch (_: Exception) {
        false
    }
}

private fun shareImage(context: Context, img: GeneratedImage): Boolean {
    return try {
        val dir = File(context.cacheDir, "shared_images").apply { mkdirs() }
        val file = File(dir, imageFileName(img))
        file.writeBytes(img.bytes)
        val uri = FileProvider.getUriForFile(
            context, context.packageName + ".fileprovider", file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = img.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "ছবি Share করো"))
        true
    } catch (_: Exception) {
        false
    }
}
