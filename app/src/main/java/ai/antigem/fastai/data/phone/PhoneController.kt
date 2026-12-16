package ai.antigem.fastai.data.phone

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import ai.antigem.fastai.service.FastAiAccessibilityService
import kotlinx.coroutines.delay
import java.net.URLEncoder

/**
 * Executes a [PhoneCommand] on the device and returns a [PhoneExecution]:
 * the short Bengali confirmation (or honest failure explanation) in
 * [PhoneExecution.message] to show in chat / speak in voice mode, and —
 * only for [PhoneCommand.CallCharacter] — the character id to switch to in
 * [PhoneExecution.switchCharacterId]. Intent-based commands need no special
 * permission; the deeper ones go through [FastAiAccessibilityService],
 * which the user enables once in Settings → Accessibility (see Settings →
 * Phone Control in the app).
 */
class PhoneController(private val context: Context) {

    suspend fun execute(command: PhoneCommand): PhoneExecution = try {
        when (command) {
            is PhoneCommand.OpenApp -> PhoneExecution(openApp(command))
            PhoneCommand.GoHome -> PhoneExecution(goHome())
            PhoneCommand.ExitApp -> PhoneExecution(exitApp())
            is PhoneCommand.YouTubeSearch -> PhoneExecution(youtubeSearch(command.query))
            is PhoneCommand.WebSearch -> PhoneExecution(webSearch(command.query))
            is PhoneCommand.OpenUrl -> PhoneExecution(openUrl(command.url))
            is PhoneCommand.Dial -> PhoneExecution(dial(command.number))
            is PhoneCommand.Torch -> PhoneExecution(torch(command.on))
            is PhoneCommand.OpenSettingsPage -> PhoneExecution(openSettingsPage(command.page))
            is PhoneCommand.GlobalAction -> PhoneExecution(globalAction(command.kind))
            is PhoneCommand.Scroll -> PhoneExecution(scroll(command.forward))
            is PhoneCommand.ClickText -> PhoneExecution(clickText(command.target))
            is PhoneCommand.TypeText -> PhoneExecution(typeText(command.text))
            is PhoneCommand.FacebookPost -> PhoneExecution(facebookPost(command.text))
            is PhoneCommand.CallCharacter -> callCharacter(command.characterId)
            is PhoneCommand.MessageFriend -> PhoneExecution(messageFriend(command.text))
        }
    } catch (e: Exception) {
        PhoneExecution("দুঃখিত ভাই, কাজটা করতে পারলাম না (${e.message ?: "অজানা সমস্যা"})।")
    }

    // --- Intent commands (no special permission) ---------------------------

    private fun launch(intent: Intent): Boolean = try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }

    private fun openApp(command: PhoneCommand.OpenApp): String {
        // Camera has no single package; use the capture intent.
        if (command.displayName == "ক্যামেরা" && command.packages.isEmpty()) {
            return if (launch(Intent(MediaStore.ACTION_IMAGE_CAPTURE))) {
                "ক্যামেরা খুলে দিলাম ✅"
            } else {
                "ক্যামেরা খুলতে পারলাম না ভাই।"
            }
        }
        for (pkg in command.packages) {
            val intent = context.packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null && launch(intent)) {
                return "${command.displayName} খুলে দিলাম ✅"
            }
        }
        // Fallback: fuzzy-match the spoken name (every known form of it)
        // against the labels of ALL installed apps.
        val match = findInstalledApp(command.searchNames)
        if (match != null) {
            val intent = context.packageManager.getLaunchIntentForPackage(match.first)
            if (intent != null && launch(intent)) {
                return "${match.second} খুলে দিলাম ✅"
            }
        }
        return "ভাই, “${command.displayName}” অ্যাপটা এই ফোনে খুঁজে পেলাম না — হয়তো ইনস্টল করা নেই।"
    }

    /**
     * Returns (packageName, label) of the best match among ALL installed
     * launcher apps, or null. Matching is transliteration-insensitive:
     * besides exact/prefix/substring label matches, names are compared by
     * their consonant skeleton (vowels, spaces and punctuation stripped,
     * lowercased), so imperfect speech recognition — "watsap", "bkash"
     * heard as "bikash", "tik tok" vs "TikTok" — still finds the app.
     */
    private fun findInstalledApp(spokenNames: List<String>): Pair<String, String>? {
        val needles = spokenNames.map { it.lowercase().trim() }.filter { it.isNotBlank() }
        if (needles.isEmpty()) return null
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.queryIntentActivities(
                    mainIntent,
                    PackageManager.ResolveInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.queryIntentActivities(mainIntent, 0)
            }
        } catch (_: Exception) {
            return null
        }
        var best: Pair<String, String>? = null
        var bestScore = 0
        for (info in activities) {
            val label = info.loadLabel(context.packageManager)?.toString() ?: continue
            val lower = label.lowercase()
            val labelSkeleton = skeleton(lower)
            var score = 0
            for (needle in needles) {
                val needleSkeleton = skeleton(needle)
                val s = when {
                    lower == needle -> 100
                    lower.startsWith(needle) -> 80
                    lower.contains(needle) || needle.contains(lower) -> 60
                    needleSkeleton.length >= 3 && labelSkeleton == needleSkeleton -> 50
                    needleSkeleton.length >= 3 &&
                        (labelSkeleton.startsWith(needleSkeleton) ||
                            needleSkeleton.startsWith(labelSkeleton)) -> 40
                    needleSkeleton.length >= 4 && labelSkeleton.contains(needleSkeleton) -> 30
                    else -> 0
                }
                if (s > score) score = s
            }
            if (score > bestScore) {
                bestScore = score
                best = info.activityInfo.packageName to label
            }
        }
        return best
    }

    /** Consonant skeleton: lowercase letters/digits only, vowels removed. */
    private fun skeleton(s: String): String =
        s.lowercase().filter { it.isLetterOrDigit() && it !in "aeiou" }

    private fun goHome(): String {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return if (launch(intent)) "হোম স্ক্রিনে নিয়ে এলাম ✅" else "হোম স্ক্রিনে যেতে পারলাম না ভাই।"
    }

    /** Leaves whatever app is in front ("বের হও / বন্ধ করো / exit"). */
    private fun exitApp(): String {
        // Accessibility Home is the cleanest exit from any app; the intent
        // route is the fallback when the permission is not granted.
        if (accessibilityOrNull()?.globalHome() == true) return "বের হয়ে এলাম ✅"
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return if (launch(intent)) "বের হয়ে এলাম ✅" else "বের হতে পারলাম না ভাই।"
    }

    private fun youtubeSearch(query: String): String {
        val searchIntent = Intent(Intent.ACTION_SEARCH).apply {
            setPackage("com.google.android.youtube")
            putExtra(SearchManager.QUERY, query)
        }
        if (launch(searchIntent)) return "ইউটিউবে “$query” সার্চ করে দিলাম ✅"
        val url = "https://www.youtube.com/results?search_query=" +
            URLEncoder.encode(query, "UTF-8")
        return if (launch(Intent(Intent.ACTION_VIEW, Uri.parse(url)))) {
            "ইউটিউবে “$query” সার্চ করে দিলাম ✅"
        } else {
            "ইউটিউব খুলতে পারলাম না ভাই।"
        }
    }

    private fun webSearch(query: String): String {
        val searchIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
            putExtra(SearchManager.QUERY, query)
        }
        if (launch(searchIntent)) return "“$query” সার্চ করে দিলাম ✅"
        val url = "https://www.google.com/search?q=" + URLEncoder.encode(query, "UTF-8")
        return if (launch(Intent(Intent.ACTION_VIEW, Uri.parse(url)))) {
            "“$query” সার্চ করে দিলাম ✅"
        } else {
            "সার্চ করতে পারলাম না ভাই।"
        }
    }

    private fun openUrl(url: String): String =
        if (launch(Intent(Intent.ACTION_VIEW, Uri.parse(url)))) {
            "লিংকটা খুলে দিলাম ✅"
        } else {
            "লিংকটা খুলতে পারলাম না ভাই।"
        }

    private fun dial(number: String): String =
        if (launch(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))) {
            "$number নম্বরটা ডায়ালারে তুলে দিলাম — কল বাটনে চাপ দিলেই কল যাবে ✅"
        } else {
            "ডায়ালার খুলতে পারলাম না ভাই।"
        }

    /**
     * Calling a character does nothing on the device itself: the caller
     * reads [PhoneExecution.switchCharacterId] and swaps the live character
     * (without disconnecting the voice session).
     */
    private fun callCharacter(characterId: String): PhoneExecution {
        val calledName = when (characterId) {
            "zimi" -> "জিমিকে"
            "black_boy" -> "ব্ল্যাক বয়কে"
            "dr_jhatka" -> "ডক্টর ঝাটকাকে"
            "ali_bhai" -> "আলী ভাইকে"
            else -> "$characterId-কে"
        }
        return PhoneExecution(
            message = "$calledName ডাকছি ✅",
            switchCharacterId = characterId
        )
    }

    /**
     * Opens WhatsApp's share sheet prefilled with [text] (personal WhatsApp
     * first, WhatsApp Business as fallback). The user picks the friend and
     * taps Send themselves — Fast AI never sends a message silently.
     */
    private fun messageFriend(text: String): String {
        for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                setPackage(pkg)
            }
            if (launch(intent)) {
                return "WhatsApp খুলে দিলাম, বন্ধুকে বেছে Send চাপ দাও ✅"
            }
        }
        return "ভাই, এই ফোনে WhatsApp নেই — তাই মেসেজটা পাঠাতে পারলাম না।"
    }

    private fun torch(on: Boolean): String {
        return try {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return "এই ফোনে টর্চ খুঁজে পেলাম না ভাই।"
            manager.setTorchMode(cameraId, on)
            if (on) "টর্চ জ্বালিয়ে দিলাম 🔦" else "টর্চ বন্ধ করে দিলাম ✅"
        } catch (_: Exception) {
            "টর্চটা নিয়ন্ত্রণ করতে পারলাম না ভাই।"
        }
    }

    private fun openSettingsPage(page: PhoneCommand.SettingsPage): String {
        val (action, label) = when (page) {
            PhoneCommand.SettingsPage.MAIN -> Settings.ACTION_SETTINGS to "সেটিংস"
            PhoneCommand.SettingsPage.WIFI -> Settings.ACTION_WIFI_SETTINGS to "ওয়াইফাই সেটিংস"
            PhoneCommand.SettingsPage.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS to "ব্লুটুথ সেটিংস"
            PhoneCommand.SettingsPage.ACCESSIBILITY ->
                Settings.ACTION_ACCESSIBILITY_SETTINGS to "Accessibility সেটিংস"
        }
        return if (launch(Intent(action))) {
            "$label খুলে দিলাম ✅"
        } else {
            "$label খুলতে পারলাম না ভাই।"
        }
    }

    // --- Accessibility commands (user grants once) -------------------------

    private fun accessibilityOrNull(): FastAiAccessibilityService? =
        FastAiAccessibilityService.instance

    private fun needsAccessibility(): String =
        "ভাই, এই কাজটার জন্য একবার Accessibility পারমিশন চালু করতে হবে। " +
            "Fast AI-এর Settings → Phone Control → “Accessibility পারমিশন চালু করো” বাটনে চাপ দিয়ে " +
            "Fast AI-কে অন করে দাও, তারপর আবার বলো — আমি করে দেবো।"

    private fun globalAction(kind: PhoneCommand.GlobalKind): String {
        // Home and notifications also have intent fallbacks where possible.
        val service = accessibilityOrNull()
        return when (kind) {
            PhoneCommand.GlobalKind.BACK ->
                if (service?.globalBack() == true) "পিছনে গেলাম ✅" else needsAccessibility()
            PhoneCommand.GlobalKind.RECENTS ->
                if (service?.globalRecents() == true) "রিসেন্ট অ্যাপ দেখালাম ✅" else needsAccessibility()
            PhoneCommand.GlobalKind.NOTIFICATIONS ->
                if (service?.globalNotifications() == true) "নোটিফিকেশন খুলে দিলাম ✅" else needsAccessibility()
            PhoneCommand.GlobalKind.QUICK_SETTINGS ->
                if (service?.globalQuickSettings() == true) "কুইক সেটিংস খুলে দিলাম ✅" else needsAccessibility()
        }
    }

    private fun scroll(forward: Boolean): String {
        val service = accessibilityOrNull() ?: return needsAccessibility()
        return if (service.scroll(forward)) {
            if (forward) "নিচে স্ক্রল করলাম ✅" else "উপরে স্ক্রল করলাম ✅"
        } else {
            "ভাই, এই স্ক্রিনে স্ক্রল করার মতো কিছু পেলাম না।"
        }
    }

    private fun clickText(target: String): String {
        val service = accessibilityOrNull() ?: return needsAccessibility()
        return if (service.clickByText(listOf(target))) {
            "“$target”-এ ক্লিক করে দিলাম ✅"
        } else {
            "ভাই, স্ক্রিনে “$target” লেখাটা খুঁজে পেলাম না।"
        }
    }

    private fun typeText(text: String): String {
        val service = accessibilityOrNull() ?: return needsAccessibility()
        return if (service.typeText(text)) {
            "লিখে দিলাম ✅"
        } else {
            "ভাই, লেখার জায়গা (টেক্সট বক্স) খুঁজে পেলাম না — আগে যেখানে লিখতে চাও সেখানে একবার ট্যাপ করো।"
        }
    }

    /**
     * Best-effort Facebook text post: open Facebook → tap the composer entry
     * → type the text → STOP. The user reviews and taps Post themselves;
     * Fast AI never posts silently. Every failed step is reported exactly.
     * (Photo-upload automation is intentionally not attempted in this pass.)
     */
    private suspend fun facebookPost(text: String): String {
        val service = accessibilityOrNull()
            ?: return "ভাই, ফেসবুকে পোস্ট করতে Accessibility পারমিশন লাগবে। " +
                "Fast AI-এর Settings → Phone Control থেকে একবার চালু করে দাও, তারপর আবার বলো।"

        val fbIntent = context.packageManager.getLaunchIntentForPackage("com.facebook.katana")
            ?: context.packageManager.getLaunchIntentForPackage("com.facebook.lite")
            ?: return "ভাই, এই ফোনে ফেসবুক অ্যাপটা খুঁজে পেলাম না।"
        if (!launch(fbIntent)) return "ফেসবুক খুলতে পারলাম না ভাই।"

        // Wait for the feed + composer entry to appear.
        val composerNeedles = listOf(
            "What's on your mind", "what's on your mind",
            "আপনার মনে কী আছে", "মনে কী আছে", "কী ভাবছেন",
            "Create a post", "পোস্ট তৈরি করুন", "Write something", "কিছু লিখুন"
        )
        var composerClicked = false
        for (attempt in 0 until 12) {
            if (service.clickByText(composerNeedles)) {
                composerClicked = true
                break
            }
            delay(700)
        }
        if (!composerClicked) {
            return "ভাই, ফেসবুক খুলেছি কিন্তু পোস্ট লেখার জায়গাটা (What's on your mind) খুঁজে পেলাম না — " +
                "হয়তো লগইন করা নেই, বা ফেসবুকের ডিজাইন বদলে গেছে। তুমি নিজে ওখানে ট্যাপ করে আবার বলো “লিখো …”, আমি লিখে দেবো।"
        }

        // Wait for the composer text field, then type.
        delay(1200)
        var typed = false
        for (attempt in 0 until 8) {
            if (service.typeText(text)) {
                typed = true
                break
            }
            delay(600)
        }
        if (!typed) {
            return "ভাই, পোস্টের বক্স খুলেছি কিন্তু লিখতে পারলাম না। তুমি বক্সটাতে একবার ট্যাপ করে বলো “লিখো …”, আমি লিখে দেবো।"
        }

        return "পোস্টটা লিখে দিলাম ✅ এখন তুমি দেখে নিয়ে নিজে Post বাটনে চাপ দাও — আমি নিজে থেকে পোস্ট করি না।"
    }
}
