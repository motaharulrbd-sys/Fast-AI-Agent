package ai.antigem.fastai.viewmodel

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ai.antigem.fastai.data.local.SecureStorage
import ai.antigem.fastai.data.repository.ChatRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody

/** v2.3 Builder modes — top selector in the builder chat. */
enum class BuilderMode(val label: String, val emoji: String) {
    WEBSITE("Website", "🌐"),
    ANDROID("Android App", "📱"),
    WEB_APP("Web App", "💻")
}

data class BuilderMessage(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val mode: BuilderMode,
    val imageNames: List<String> = emptyList(),
    val previewHtml: String? = null,
    val projectFiles: Map<String, String>? = null,
    val imageAssets: Map<String, String> = emptyMap(),
    val modelLabel: String? = null
)

data class BuilderPendingImage(val name: String, val dataUri: String)

/** v2.4: a saved builder project (Recent Projects, reopen to continue). */
data class BuilderProject(
    val id: String,
    val name: String,
    val mode: BuilderMode,
    val prompt: String = "",
    val html: String? = null,
    val projectFiles: Map<String, String>? = null,
    val imageAssets: Map<String, String> = emptyMap(),
    val publishedUrl: String? = null,
    val netlifySiteId: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

data class WebsiteBuilderUiState(
    val mode: BuilderMode = BuilderMode.WEBSITE,
    val messages: List<BuilderMessage> = emptyList(),
    val pendingImages: List<BuilderPendingImage> = emptyList(),
    val isGenerating: Boolean = false,
    val progressChars: Int = 0,
    val hasOpenRouterKey: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    // v2.4 Minimal Studio
    val showDashboard: Boolean = true,
    val projects: List<BuilderProject> = emptyList(),
    val currentProjectId: String? = null,
    val projectName: String = "",
    val versions: List<BuilderMessage> = emptyList(),
    val versionIndex: Int = -1,
    val hasNetlifyToken: Boolean = false,
    val netlifyTokenMasked: String = "",
    val isPublishing: Boolean = false,
    val publishUrl: String? = null,
    val publishStatus: String? = null
) {
    /** Result currently shown in Preview/Files (undo/redo aware). */
    val currentResult: BuilderMessage?
        get() = versions.getOrNull(versionIndex)
            ?: messages.lastOrNull { it.previewHtml != null || it.projectFiles != null }
    val canUndo: Boolean get() = versionIndex > 0
    val canRedo: Boolean get() = versionIndex >= 0 && versionIndex < versions.size - 1
}

/**
 * v2.3 Builder: chat-style Website / Android App / Web App builder
 * (user-approved demo 2026-12-12). Chat to build iteratively, attach
 * pictures (embedded into the generated site / app assets), Preview
 * card inside the chat, ZIP export. Runs on the user's own OpenRouter
 * free key with NVIDIA Nemotron 3 Ultra; auto-switches to the Groq /
 * OpenAI / Gemini chat chain on error or rate limit.
 */
class WebsiteBuilderViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext: Context = application.applicationContext
    private val secureStorage = SecureStorage(appContext)
    private val repository = ChatRepository(appContext)

    private val _uiState = MutableStateFlow(WebsiteBuilderUiState())
    val uiState: StateFlow<WebsiteBuilderUiState> = _uiState.asStateFlow()

    private var nextId = 1L
    private var generationJob: Job? = null
    @Volatile private var cancelled = false

    init {
        refreshKeyState()
        loadProjects()
    }

    fun refreshKeyState() {
        val has = secureStorage.getProviderConfig("OpenRouter")
            ?.apiKey?.isNotBlank() == true
        val netlifyToken = secureStorage.getProviderConfig("Netlify")
            ?.apiKey?.trim().orEmpty()
        _uiState.value = _uiState.value.copy(
            hasOpenRouterKey = has,
            hasNetlifyToken = netlifyToken.isNotBlank(),
            netlifyTokenMasked = if (netlifyToken.isBlank()) ""
            else "••••••••" + netlifyToken.takeLast(2)
        )
    }

    // ---- v2.4 Studio: dashboard, projects, undo/redo ----

    fun openDashboard() {
        if (_uiState.value.isGenerating) return
        loadProjects()
        _uiState.value = _uiState.value.copy(showDashboard = true)
    }

    fun newProject(mode: BuilderMode) {
        if (_uiState.value.isGenerating) return
        _uiState.value = _uiState.value.copy(
            mode = mode, messages = emptyList(), pendingImages = emptyList(),
            showDashboard = false, currentProjectId = null, projectName = "",
            versions = emptyList(), versionIndex = -1,
            publishUrl = null, publishStatus = null,
            errorMessage = null, statusMessage = null
        )
        refreshKeyState()
    }

    /** Dashboard Generate: start a fresh project with this prompt. */
    fun generateFromDashboard(mode: BuilderMode, prompt: String) {
        newProject(mode)
        if (prompt.isNotBlank()) send(prompt)
    }

    fun openProject(project: BuilderProject) {
        if (_uiState.value.isGenerating) return
        val result = BuilderMessage(
            id = nextId++, fromUser = false, mode = project.mode,
            text = "📂 \"${project.name}\" প্রজেক্ট খোলা হয়েছে। বদলাতে চাইলে " +
                "AI Assistant-এ বলো, Preview/Files ট্যাবে দেখো।",
            previewHtml = project.html,
            projectFiles = project.projectFiles,
            imageAssets = project.imageAssets
        )
        val msgs = mutableListOf<BuilderMessage>()
        if (project.prompt.isNotBlank()) {
            msgs.add(
                BuilderMessage(
                    id = nextId++, fromUser = true,
                    text = project.prompt, mode = project.mode
                )
            )
        }
        msgs.add(result)
        _uiState.value = _uiState.value.copy(
            mode = project.mode, messages = msgs, pendingImages = emptyList(),
            showDashboard = false, currentProjectId = project.id,
            projectName = project.name,
            versions = listOf(result), versionIndex = 0,
            publishUrl = project.publishedUrl, publishStatus = null,
            errorMessage = null, statusMessage = null
        )
        refreshKeyState()
    }

    fun renameProject(name: String) {
        val clean = name.trim().take(60)
        if (clean.isBlank()) return
        _uiState.value = _uiState.value.copy(projectName = clean)
        persistCurrentProject()
    }

    fun saveCurrentProject() {
        if (persistCurrentProject()) {
            _uiState.value = _uiState.value.copy(
                statusMessage = "✅ প্রজেক্ট সেভ হয়েছে — Recent Projects-এ পাবে।"
            )
        } else {
            _uiState.value = _uiState.value.copy(
                statusMessage = "সেভ করার মতো তৈরি প্রজেক্ট এখনো নেই।"
            )
        }
    }

    fun undoVersion() {
        val s = _uiState.value
        if (s.canUndo) _uiState.value = s.copy(versionIndex = s.versionIndex - 1)
    }

    fun redoVersion() {
        val s = _uiState.value
        if (s.canRedo) _uiState.value = s.copy(versionIndex = s.versionIndex + 1)
    }

    /** Edit one generated Android project file in place (Files tab). */
    fun updateProjectFile(path: String, content: String) {
        val s = _uiState.value
        val current = s.currentResult ?: return
        val files = current.projectFiles ?: return
        if (path !in files) return
        val updated = current.copy(projectFiles = files + (path to content))
        val newVersions = s.versions.toMutableList()
        if (s.versionIndex in newVersions.indices) {
            newVersions[s.versionIndex] = updated
        }
        _uiState.value = s.copy(
            versions = newVersions,
            messages = s.messages.map { if (it.id == current.id) updated else it },
            statusMessage = "✅ $path সেভ হয়েছে।"
        )
        persistCurrentProject()
    }

    private fun projectsFile(): File =
        File(appContext.filesDir, "builder_projects.json")

    private fun loadProjects() {
        val list = runCatching {
            val file = projectsFile()
            if (!file.exists()) emptyList()
            else {
                val type = object :
                    com.google.gson.reflect.TypeToken<List<BuilderProject>>() {}.type
                com.google.gson.Gson().fromJson<List<BuilderProject>>(
                    file.readText(), type
                ) ?: emptyList()
            }
        }.getOrDefault(emptyList())
        _uiState.value = _uiState.value.copy(
            projects = list.sortedByDescending { it.updatedAt }
        )
    }

    /** Upserts the current result into Recent Projects. Returns success. */
    private fun persistCurrentProject(): Boolean {
        val s = _uiState.value
        val result = s.currentResult ?: return false
        if (result.previewHtml == null && result.projectFiles == null) return false
        val firstPrompt = s.messages.firstOrNull { it.fromUser }?.text.orEmpty()
        val name = s.projectName.ifBlank {
            firstPrompt.trim().take(40).ifBlank {
                when (s.mode) {
                    BuilderMode.WEBSITE -> "My Website"
                    BuilderMode.ANDROID -> "My Android App"
                    BuilderMode.WEB_APP -> "My Web App"
                }
            }
        }
        val id = s.currentProjectId ?: "p${System.currentTimeMillis()}"
        val existing = s.projects.firstOrNull { it.id == id }
        val project = BuilderProject(
            id = id, name = name, mode = s.mode,
            prompt = firstPrompt,
            html = result.previewHtml,
            projectFiles = result.projectFiles,
            imageAssets = result.imageAssets,
            publishedUrl = s.publishUrl ?: existing?.publishedUrl,
            netlifySiteId = existing?.netlifySiteId,
            updatedAt = System.currentTimeMillis()
        )
        val updated = (listOf(project) + s.projects.filter { it.id != id })
            .take(20)
        runCatching {
            projectsFile().writeText(com.google.gson.Gson().toJson(updated))
        }
        _uiState.value = _uiState.value.copy(
            projects = updated, currentProjectId = id, projectName = name
        )
        return true
    }

    fun setMode(mode: BuilderMode) {
        if (_uiState.value.isGenerating) return
        _uiState.value = _uiState.value.copy(mode = mode)
    }

    fun addPendingImage(name: String, dataUri: String) {
        addPendingImages(listOf(BuilderPendingImage(name, dataUri)))
    }

    /** v2.5: multi-select up to 10 pictures at once. */
    fun addPendingImages(images: List<BuilderPendingImage>) {
        if (images.isEmpty()) return
        val current = _uiState.value.pendingImages
        val merged = (current + images).take(MAX_PENDING_IMAGES)
        _uiState.value = _uiState.value.copy(
            pendingImages = merged,
            errorMessage = if (current.size + images.size > MAX_PENDING_IMAGES) {
                "একবারে সর্বোচ্চ ১০টা ছবি দেওয়া যাবে — প্রথম ১০টাই নেওয়া হয়েছে।"
            } else {
                _uiState.value.errorMessage
            }
        )
    }

    /** Same completeness gates buildReply applies, checked early so an
     *  incomplete reply can auto-continue instead of dead-ending. */
    private fun isBuildComplete(mode: BuilderMode, raw: String): Boolean =
        when (mode) {
            BuilderMode.ANDROID -> {
                val files = parseProjectFiles(raw)
                files.size >= 4 &&
                    files.keys.any { it.endsWith("AndroidManifest.xml") } &&
                    files.keys.any { it.endsWith("MainActivity.kt") }
            }
            else -> extractHtml(raw) != null
        }

    fun removePendingImage(index: Int) {
        _uiState.value = _uiState.value.copy(
            pendingImages = _uiState.value.pendingImages.filterIndexed { i, _ -> i != index }
        )
    }

    fun clearChat() {
        if (_uiState.value.isGenerating) return
        _uiState.value = _uiState.value.copy(
            messages = emptyList(), pendingImages = emptyList(),
            currentProjectId = null, projectName = "",
            versions = emptyList(), versionIndex = -1,
            publishUrl = null, publishStatus = null,
            errorMessage = null, statusMessage = null
        )
    }

    fun cancelGeneration() {
        cancelled = true
        repository.stopOngoingGeneration()
        generationJob?.cancel()
        _uiState.value = _uiState.value.copy(
            isGenerating = false, progressChars = 0,
            statusMessage = "বাতিল করা হয়েছে।"
        )
    }

    private var lastRequest: Triple<BuilderMode, String, List<BuilderPendingImage>>? =
        null

    /** v2.5 one-tap retry after a failed/incomplete generation. */
    fun retryLast() {
        val (mode, prompt, images) = lastRequest ?: return
        if (_uiState.value.isGenerating) return
        _uiState.value = _uiState.value.copy(
            mode = mode, pendingImages = images, errorMessage = null
        )
        sendInternal(prompt, addUserMessage = false)
    }

    fun send(text: String) = sendInternal(text, addUserMessage = true)

    private fun sendInternal(text: String, addUserMessage: Boolean) {
        val prompt = text.trim()
        val state = _uiState.value
        if (state.isGenerating) return
        if (prompt.isEmpty() && state.pendingImages.isEmpty()) return
        refreshKeyState()
        if (!_uiState.value.hasOpenRouterKey) {
            _uiState.value = _uiState.value.copy(
                errorMessage = "আগে API Hub-এ OpenRouter ফ্রি key বসাও — " +
                    "Builder ওই key দিয়েই চলবে (Nemotron free, টাকা লাগে না)।"
            )
            return
        }
        val mode = state.mode
        val images = state.pendingImages
        lastRequest = Triple(mode, prompt, images)
        val userMessage = BuilderMessage(
            id = nextId++, fromUser = true,
            text = prompt.ifBlank { "এই ছবিগুলো বসিয়ে বানাও" },
            mode = mode, imageNames = images.map { it.name }
        )
        _uiState.value = state.copy(
            messages = if (addUserMessage) {
                state.messages + userMessage
            } else {
                state.messages
            },
            pendingImages = emptyList(),
            isGenerating = true, progressChars = 0,
            errorMessage = null, statusMessage = null
        )
        cancelled = false
        val fullPrompt = buildPrompt(mode, prompt, images)
        generationJob = viewModelScope.launch {
            var result = repository.generateBuilder(fullPrompt) { chars ->
                _uiState.value = _uiState.value.copy(progressChars = chars)
            }
            // v2.5 auto-continue: incomplete/truncated code no longer
            // dead-ends. Automatically ask the model to continue from
            // where it stopped and stitch, up to 3 times.
            var continueAttempts = 0
            while (!cancelled && continueAttempts < 3) {
                val (rawSoFar, labelSoFar) = result.getOrNull() ?: break
                if (isBuildComplete(mode, rawSoFar)) break
                continueAttempts++
                val baseChars = rawSoFar.length
                val continuation = repository.continueBuilder(rawSoFar) { chars ->
                    _uiState.value = _uiState.value.copy(
                        progressChars = baseChars + chars
                    )
                }.getOrNull()?.first ?: break
                val cleaned = continuation.trim()
                    .removePrefix("```html").removePrefix("```kotlin")
                    .removePrefix("```xml").removePrefix("```")
                    .removeSuffix("```").trim()
                if (cleaned.isBlank()) break
                result = Result.success((rawSoFar + cleaned) to labelSoFar)
            }
            if (cancelled) return@launch
            result.onSuccess { (raw, modelLabel) ->
                val reply = buildReply(mode, raw, images, modelLabel)
                val hasResult = reply.previewHtml != null ||
                    reply.projectFiles != null
                val cur = _uiState.value
                // v2.4: every successful generation is a new version
                // (Undo/Redo) and auto-saves into Recent Projects.
                val newVersions = if (hasResult) {
                    cur.versions.take(cur.versionIndex + 1) + reply
                } else cur.versions
                _uiState.value = cur.copy(
                    isGenerating = false, progressChars = 0,
                    messages = cur.messages + reply,
                    versions = newVersions,
                    versionIndex = if (hasResult) newVersions.size - 1
                    else cur.versionIndex,
                    publishStatus = if (hasResult &&
                        reply.previewHtml != null
                    ) "🚀 তৈরি! পাবলিশ করতে চাইলে Publish ট্যাবে যাও — " +
                        "ZIP নামিয়ে নিজে Netlify-তে তুলতে পারো, অথবা " +
                        "Netlify token দিয়ে অ্যাপ থেকেই সরাসরি পাবলিশ করো।"
                    else cur.publishStatus,
                    errorMessage = if (!hasResult) reply.text else null
                )
                if (hasResult) persistCurrentProject()
            }.onFailure { e ->
                _uiState.value = _uiState.value.copy(
                    isGenerating = false, progressChars = 0,
                    errorMessage = e.message ?: "Builder উত্তর দিতে পারেনি। আবার চেষ্টা করো।"
                )
            }
        }
    }

    private fun buildReply(
        mode: BuilderMode, raw: String,
        images: List<BuilderPendingImage>, modelLabel: String
    ): BuilderMessage {
        return when (mode) {
            BuilderMode.WEBSITE, BuilderMode.WEB_APP -> {
                val html = extractHtml(raw)
                if (html == null) {
                    BuilderMessage(
                        id = nextId++, fromUser = false, mode = mode,
                        text = "⚠ মডেল কয়েকবার চেষ্টা করেও সম্পূর্ণ ওয়েবসাইট দিতে পারেনি। " +
                            "আবার চেষ্টা করো, বা নির্দেশটা একটু ছোট করে বলো।",
                        modelLabel = modelLabel
                    )
                } else {
                    BuilderMessage(
                        id = nextId++, fromUser = false, mode = mode,
                        text = "✅ হয়ে গেছে! নিচে Preview দেখো। বদলাতে চাইলে " +
                            "চ্যাটে বলো, পছন্দ হলে ZIP নামিয়ে নাও।",
                        previewHtml = embedImages(html, images),
                        modelLabel = modelLabel
                    )
                }
            }
            BuilderMode.ANDROID -> {
                val files = parseProjectFiles(raw)
                val complete = files.size >= 4 &&
                    files.keys.any { it.endsWith("AndroidManifest.xml") } &&
                    files.keys.any { it.endsWith("MainActivity.kt") }
                if (!complete) {
                    BuilderMessage(
                        id = nextId++, fromUser = false, mode = mode,
                        text = "⚠ মডেল কয়েকবার চেষ্টা করেও সম্পূর্ণ Android প্রজেক্ট দিতে পারেনি " +
                            "(${files.size}টা ফাইল পাওয়া গেছে)। অসম্পূর্ণ কোডকে " +
                            "সম্পূর্ণ বলছি না — আবার চেষ্টা করো।",
                        modelLabel = modelLabel
                    )
                } else {
                    val assets = images.mapIndexed { i, img ->
                        "image${i + 1}.jpg" to img.dataUri.substringAfter("base64,", "")
                    }.toMap()
                    BuilderMessage(
                        id = nextId++, fromUser = false, mode = mode,
                        text = "✅ Android প্রজেক্ট তৈরি (${files.size}টা ফাইল)। " +
                            "নিচে ফাইলের তালিকা দেখো, ZIP নামিয়ে নাও। " +
                            "APK ফোনে তৈরি হবে না — ZIP-এর কোড ক্লাউড বিল্ডে " +
                            "(GitHub Actions) দিলে APK হবে।",
                        projectFiles = files, imageAssets = assets,
                        modelLabel = modelLabel
                    )
                }
            }
        }
    }

    /**
     * Replaces {{IMAGE_n}} placeholders with attached pictures as data
     * URIs. A picture the model forgot is still placed in a gallery
     * before </body> so user pictures are never lost.
     */
    private fun embedImages(html: String, images: List<BuilderPendingImage>): String {
        if (images.isEmpty()) return html
        var out = html
        val missing = mutableListOf<BuilderPendingImage>()
        images.forEachIndexed { i, img ->
            val placeholder = "{{IMAGE_${i + 1}}}"
            if (out.contains(placeholder)) out = out.replace(placeholder, img.dataUri)
            else missing.add(img)
        }
        if (missing.isNotEmpty()) {
            val gallery = buildString {
                append("<section style=\"padding:16px;display:flex;flex-wrap:wrap;gap:12px;justify-content:center\">")
                missing.forEach { img ->
                    append("<img src=\"").append(img.dataUri)
                        .append("\" alt=\"\" style=\"max-width:100%;border-radius:16px\">")
                }
                append("</section>")
            }
            val idx = out.lastIndexOf("</body>", ignoreCase = true)
            out = if (idx >= 0) out.substring(0, idx) + gallery + out.substring(idx)
            else out + gallery
        }
        return out
    }

    private fun buildPrompt(
        mode: BuilderMode, request: String,
        images: List<BuilderPendingImage>
    ): String {
        val history = _uiState.value.messages
            .filter { it.fromUser }.takeLast(6)
            .joinToString("\n") { "- ${it.text}" }
        val previous = _uiState.value.messages.lastOrNull {
            !it.fromUser && it.mode == mode &&
                (it.previewHtml != null || it.projectFiles != null)
        }
        val imageRules = if (images.isEmpty()) "" else buildString {
            append("\nATTACHED PICTURES: the user attached ${images.size} picture(s). ")
            when (mode) {
                BuilderMode.ANDROID -> append(
                    "They will be saved as app/src/main/assets/image1.jpg, " +
                        "image2.jpg, ... Reference them from code by those asset " +
                        "names (load via assets.open). Never invent image URLs."
                )
                else -> append(
                    "Use EXACTLY these placeholders as the img src values, in order: " +
                        images.indices.joinToString(", ") { "{{IMAGE_${it + 1}}}" } +
                        ". Example: <img src=\"{{IMAGE_1}}\">. The app replaces " +
                        "them with the real pictures. Never invent image URLs."
                )
            }
        }
        val previousBlock = when {
            previous == null -> ""
            previous.previewHtml != null ->
                "\nCURRENT VERSION (apply the new request to this, return the FULL updated file):\n" +
                    stripDataUris(previous.previewHtml).take(60000)
            previous.projectFiles != null ->
                "\nCURRENT PROJECT FILES (apply the new request, return ALL files again):\n" +
                    previous.projectFiles.entries.joinToString("\n") {
                        "===FILE: ${it.key}===\n${it.value}"
                    }.take(60000)
            else -> ""
        }
        val modeRules = when (mode) {
            BuilderMode.WEBSITE -> """
                You are an expert web developer. Build a complete, modern,
                fully self-contained WEBSITE (landing/business/personal page).
                STRICT: reply with ONLY one HTML file, starting <!DOCTYPE html>
                and ending </html>. No explanations, no markdown fences.
                All CSS in <style>, all JS in <script>, same file.
                Mobile-friendly, responsive, beautiful, real-looking content
                in the user's language (Bengali if they wrote Bengali).
                No external files or image URLs; inline SVG/CSS for visuals.
            """.trimIndent()
            BuilderMode.WEB_APP -> """
                You are an expert web app developer. Build a complete,
                working single-file WEB APP (interactive tool/dashboard/game
                as requested) with real working JavaScript logic — buttons
                must actually work, state must update, no fake placeholders.
                STRICT: reply with ONLY one HTML file, starting <!DOCTYPE html>
                and ending </html>. No explanations, no markdown fences.
                All CSS in <style>, all JS in <script>, same file.
                Mobile-friendly, beautiful, labels in the user's language.
                No external files or image URLs; inline SVG/CSS for visuals.
            """.trimIndent()
            BuilderMode.ANDROID -> """
                You are an expert Android developer (Kotlin + Jetpack Compose).
                Build a COMPLETE Android Studio project for the requested app.
                STRICT OUTPUT FORMAT — only files, no explanations, no fences:
                ===FILE: settings.gradle.kts===
                <content>
                ===FILE: build.gradle.kts===
                <content>
                ===FILE: app/build.gradle.kts===
                <content>
                ===FILE: app/src/main/AndroidManifest.xml===
                <content>
                ===FILE: app/src/main/java/com/example/app/MainActivity.kt===
                <content>
                (add more ===FILE: path=== blocks as needed, end with ===END===)
                Use compileSdk 35, minSdk 26, Compose Material3, package
                com.example.app. Every referenced file/class must exist.
                UI text in the user's language. Never claim an APK was built.
            """.trimIndent()
        }
        return buildString {
            append(modeRules)
            append(imageRules)
            if (history.isNotBlank()) {
                append("\n\nEarlier requests in this builder chat:\n").append(history)
            }
            append(previousBlock)
            append("\n\nNew request: \"").append(request).append("\"")
        }
    }

    private fun stripDataUris(html: String): String {
        var counter = 0
        return Regex("data:image/[^\"'\\s]+").replace(html) {
            counter++; "{{IMAGE_$counter}}"
        }
    }

    private fun extractHtml(raw: String): String? {
        var text = raw.trim()
        if (text.startsWith("```")) {
            text = text.removePrefix("```html").removePrefix("```").trim()
            if (text.endsWith("```")) text = text.removeSuffix("```").trim()
        }
        val start = text.indexOf("<!DOCTYPE html>", ignoreCase = true)
            .takeIf { it >= 0 } ?: text.indexOf("<html", ignoreCase = true)
        val end = text.lastIndexOf("</html>", ignoreCase = true)
        if (start < 0 || end < 0 || end <= start) return null
        return text.substring(start, end + "</html>".length)
    }

    private fun parseProjectFiles(raw: String): Map<String, String> {
        val files = linkedMapOf<String, String>()
        val marker = Regex("===FILE:\\s*([^=\\n]+?)\\s*===")
        val matches = marker.findAll(raw).toList()
        matches.forEachIndexed { i, match ->
            val path = match.groupValues[1].trim().removePrefix("/")
            if (path.contains("..") || path.isBlank()) return@forEachIndexed
            val contentStart = match.range.last + 1
            val contentEnd = if (i + 1 < matches.size) matches[i + 1].range.first
            else raw.indexOf("===END===", contentStart).takeIf { it >= 0 } ?: raw.length
            var content = raw.substring(contentStart, contentEnd).trim()
            if (content.startsWith("```")) {
                content = content.substringAfter("\n", content)
                if (content.endsWith("```")) content = content.removeSuffix("```").trim()
            }
            if (content.isNotBlank()) files[path] = content
        }
        return files
    }

    /** ZIP export (single file) into Downloads. */
    fun downloadZip(message: BuilderMessage, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) { writeZip(message) }
            _uiState.value = _uiState.value.copy(statusMessage = outcome)
            onDone(outcome)
        }
    }

    /** Builds the export ZIP in memory (shared by download + publish). */
    private fun buildZipBytes(message: BuilderMessage): Pair<String, ByteArray>? {
        val (fileName, entries) = zipEntries(message) ?: return null
        val baos = java.io.ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            entries.forEach { (path, bytes) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return fileName to baos.toByteArray()
    }

    private fun zipEntries(
        message: BuilderMessage
    ): Pair<String, List<Pair<String, ByteArray>>>? {
        return when {
            message.previewHtml != null -> {
                val name = if (message.mode == BuilderMode.WEB_APP)
                    "fastai-webapp.zip" else "fastai-website.zip"
                name to listOf(
                    "index.html" to message.previewHtml.toByteArray(Charsets.UTF_8),
                    "README.txt" to (
                        "Fast AI Builder দিয়ে তৈরি। index.html একটাই ফাইল — " +
                            "Netlify Drop / GitHub Pages / Vercel-এ আপলোড করলেই " +
                            "অনলাইন হবে। ছবি ফাইলের ভিতরেই বসানো আছে।"
                        ).toByteArray(Charsets.UTF_8)
                )
            }
            message.projectFiles != null -> {
                val list = message.projectFiles.map {
                    it.key to it.value.toByteArray(Charsets.UTF_8)
                }.toMutableList()
                message.imageAssets.forEach { (name, base64) ->
                    runCatching {
                        list.add(
                            "app/src/main/assets/$name" to
                                Base64.decode(base64, Base64.DEFAULT)
                        )
                    }
                }
                list.add(
                    "README.txt" to (
                        "Fast AI Builder দিয়ে তৈরি Android প্রজেক্ট (Kotlin + Compose)।\n" +
                            "APK ফোনে তৈরি হয়নি। Android Studio-তে খুলে Run করো, " +
                            "অথবা GitHub-এ তুলে Actions দিয়ে ক্লাউড বিল্ডে APK বানাও।"
                        ).toByteArray(Charsets.UTF_8)
                )
                "fastai-android-app.zip" to list
            }
            else -> return null
        }
    }

    private fun writeZip(message: BuilderMessage): String {
        val (fileName, zipBytes) = buildZipBytes(message)
            ?: return "ZIP বানানোর মতো কিছু নেই।"
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = appContext.contentResolver.insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
                ) ?: return "Downloads খোলা যায়নি — ZIP হয়নি।"
                appContext.contentResolver.openOutputStream(uri)?.use { it.write(zipBytes) }
                    ?: return "Downloads-এ লেখা যায়নি — ZIP হয়নি।"
                "✅ $fileName Downloads-এ সেভ হয়েছে।"
            } else {
                val dir = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: appContext.filesDir
                val file = File(dir, fileName)
                FileOutputStream(file).use { it.write(zipBytes) }
                "✅ $fileName সেভ হয়েছে: ${file.absolutePath}"
            }
        } catch (e: Exception) {
            "ZIP হয়নি: ${e.message}"
        }
    }

    // ---- v2.4 hybrid publishing: automated Netlify deploy ----

    /**
     * Saves the user's Netlify personal access token in the Netlify slot:
     * encrypted on device + account vault, masked in UI, admin last-4 only.
     * Never logged or shown in full.
     */
    fun saveNetlifyToken(token: String) {
        val clean = token.trim()
        if (clean.isBlank()) {
            _uiState.value = _uiState.value.copy(
                errorMessage = "Netlify token খালি — token বসিয়ে আবার চেষ্টা করো।"
            )
            return
        }
        secureStorage.saveProviderConfig(
            ai.antigem.fastai.data.model.ApiConfig(
                id = "netlify_default", providerName = "Netlify",
                modelName = "", endpoint = "https://api.netlify.com/api/v1",
                apiKey = clean, isEnabled = false
            )
        )
        refreshKeyState()
        _uiState.value = _uiState.value.copy(
            statusMessage = "✅ Netlify token সেভ হয়েছে (এনক্রিপ্ট করে রাখা)।"
        )
    }

    fun deleteNetlifyToken() {
        secureStorage.getProviderConfig("Netlify")?.let {
            secureStorage.deleteApiConfig(it.id)
        }
        refreshKeyState()
        _uiState.value = _uiState.value.copy(
            statusMessage = "Netlify token মুছে দেওয়া হয়েছে।"
        )
    }

    /**
     * Publishes the current website/web-app result to the user's own
     * Netlify account: creates a site if this project has none yet, then
     * deploys the same ZIP the manual option downloads. Returns the live
     * URL in state. Honest Bengali errors; token never logged.
     */
    fun publishToNetlify() {
        val state = _uiState.value
        if (state.isPublishing) return
        val result = state.currentResult
        if (result?.previewHtml == null) {
            _uiState.value = state.copy(
                errorMessage = "আগে একটা ওয়েবসাইট তৈরি করো, তারপর পাবলিশ করা যাবে।"
            )
            return
        }
        val token = secureStorage.getProviderConfig("Netlify")
            ?.apiKey?.trim().orEmpty()
        if (token.isBlank()) {
            _uiState.value = state.copy(
                errorMessage = "আগে তোমার Netlify API token বসাও — " +
                    "Netlify-তে লগইন করে User settings → Applications → " +
                    "Personal access tokens থেকে বানাতে পারবে।"
            )
            return
        }
        val zip = buildZipBytes(result)
        if (zip == null) {
            _uiState.value = state.copy(
                errorMessage = "পাবলিশ করার মতো ফাইল তৈরি হয়নি।"
            )
            return
        }
        _uiState.value = state.copy(
            isPublishing = true, publishStatus = "🚀 Netlify-তে পাবলিশ হচ্ছে…",
            errorMessage = null
        )
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching { netlifyPublish(token, zip.second) }
            }
            outcome.onSuccess { (siteId, url) ->
                // Remember site + URL on the project for re-publish.
                val s = _uiState.value
                val projects = s.projects.map {
                    if (it.id == s.currentProjectId) it.copy(
                        publishedUrl = url, netlifySiteId = siteId,
                        updatedAt = System.currentTimeMillis()
                    ) else it
                }
                runCatching {
                    projectsFile().writeText(
                        com.google.gson.Gson().toJson(projects)
                    )
                }
                _uiState.value = s.copy(
                    isPublishing = false, projects = projects,
                    publishUrl = url,
                    publishStatus = "✅ পাবলিশ হয়ে গেছে! লাইভ লিংক নিচে।"
                )
            }.onFailure { e ->
                _uiState.value = _uiState.value.copy(
                    isPublishing = false,
                    publishStatus = null,
                    errorMessage = e.message
                        ?: "পাবলিশ হয়নি। আবার চেষ্টা করো।"
                )
            }
        }
    }

    /** Netlify API: create site (if needed) + deploy ZIP + wait ready. */
    private fun netlifyPublish(token: String, zipBytes: ByteArray): Pair<String, String> {
        val client = okhttp3.OkHttpClient.Builder()
            .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        fun request(
            method: String, url: String,
            body: okhttp3.RequestBody? = null
        ): Pair<Int, String> {
            val builder = okhttp3.Request.Builder().url(url)
                .header("Authorization", "Bearer $token")
            when (method) {
                "POST" -> builder.post(
                    body ?: ByteArray(0).toRequestBody(null)
                )
                else -> builder.get()
            }
            client.newCall(builder.build()).execute().use { resp ->
                return resp.code to (resp.body?.string() ?: "")
            }
        }
        fun bengaliError(code: Int, what: String): Exception = Exception(
            when (code) {
                401, 403 -> "Netlify token ঠিক নেই বা মেয়াদ শেষ — " +
                    "নতুন token বানিয়ে আবার বসাও।"
                429 -> "Netlify rate limit — কিছুক্ষণ পর আবার চেষ্টা করো। " +
                    "চাইলে ZIP নামিয়ে নিজে ড্র্যাগ-ড্রপ করে পাবলিশ করতে পারো।"
                else -> "$what হয়নি (Netlify error $code)। " +
                    "আবার চেষ্টা করো, অথবা ZIP নামিয়ে নিজে পাবলিশ করো।"
            }
        )

        val existingSiteId = _uiState.value.projects
            .firstOrNull { it.id == _uiState.value.currentProjectId }
            ?.netlifySiteId
        var siteId = existingSiteId
        var siteName: String? = null
        if (siteId == null) {
            val slug = _uiState.value.projectName.lowercase()
                .replace(Regex("[^a-z0-9]+"), "-").trim('-')
                .take(24).ifBlank { "site" }
            var lastCode = 0
            for (attempt in 0..2) {
                val suffix = (1000..9999).random()
                val name = "fastai-$slug-$suffix"
                val (code, body) = request(
                    "POST", "https://api.netlify.com/api/v1/sites",
                    "{\"name\":\"$name\"}".toRequestBody(
                        "application/json".toMediaTypeOrNull()
                    )
                )
                if (code in 200..299) {
                    val json = org.json.JSONObject(body)
                    siteId = json.optString("id")
                    siteName = json.optString("name", name)
                    break
                }
                lastCode = code
                if (code != 422) throw bengaliError(code, "Netlify সাইট তৈরি")
            }
            if (siteId.isNullOrBlank()) throw bengaliError(lastCode, "Netlify সাইট তৈরি")
        }

        val (deployCode, deployBody) = request(
            "POST", "https://api.netlify.com/api/v1/sites/$siteId/deploys",
            zipBytes.toRequestBody("application/zip".toMediaTypeOrNull())
        )
        if (deployCode !in 200..299) throw bengaliError(deployCode, "পাবলিশ")
        val deployJson = org.json.JSONObject(deployBody)
        val deployId = deployJson.optString("id")
        var state = deployJson.optString("state")
        var sslUrl = deployJson.optString("ssl_url")
        var tries = 0
        while (state != "ready" && state != "error" && tries < 30) {
            Thread.sleep(2000)
            tries++
            val (code, body) = request(
                "GET", "https://api.netlify.com/api/v1/deploys/$deployId"
            )
            if (code !in 200..299) break
            val json = org.json.JSONObject(body)
            state = json.optString("state")
            sslUrl = json.optString("ssl_url", sslUrl)
        }
        if (state == "error") {
            throw Exception(
                "Netlify deploy error হয়েছে। আবার চেষ্টা করো, অথবা ZIP " +
                    "নামিয়ে নিজে ড্র্যাগ-ড্রপ করে পাবলিশ করো।"
            )
        }
        val url = when {
            sslUrl.isNotBlank() -> sslUrl
            !siteName.isNullOrBlank() -> "https://$siteName.netlify.app"
            else -> "https://app.netlify.com"
        }
        return siteId!! to url
    }

    companion object {
        const val MAX_PENDING_IMAGES = 10
    }

    fun clearError() { _uiState.value = _uiState.value.copy(errorMessage = null) }
    fun clearStatus() { _uiState.value = _uiState.value.copy(statusMessage = null) }
}
