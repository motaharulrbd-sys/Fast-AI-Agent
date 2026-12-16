package ai.antigem.fastai.ui.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import ai.antigem.fastai.data.local.AppLanguage
import ai.antigem.fastai.data.local.AppSettings

/**
 * The translatable "chrome" of the app: bottom-nav labels, Settings labels,
 * Home titles/buttons, drawer items and the Live Voice screen labels.
 *
 * Two app languages are supported — English and বাংলা (Bengali) — chosen in
 * Settings → App Language. This is deliberately separate from the *voice*
 * language (speech recognition), which lives in SecureStorage. Deep content
 * (FAQ bodies, provider names, chat messages) stays in its original language;
 * this table covers the main UI chrome only.
 */
data class AppStrings(
    val navHome: String,
    val navChat: String,
    val navTools: String,
    val navSettings: String,
    val drawerApiHub: String,
    val drawerMemory: String,
    val drawerNotifications: String,
    val drawerHelp: String,
    val settingsTitle: String,
    val settingsSubtitle: String,
    val sectionAccount: String,
    val sectionAiModel: String,
    val sectionCharacter: String,
    val sectionPhoneControl: String,
    val sectionPreferences: String,
    val sectionSecurity: String,
    val sectionSupport: String,
    val accountInformation: String,
    val editDisplayName: String,
    val changePhoto: String,
    val appearance: String,
    val appearanceSubtitle: String,
    val appLanguage: String,
    val voiceLanguage: String,
    val notifications: String,
    val helpCenter: String,
    val about: String,
    val logOut: String,
    val drawerCharacters: String,
    val allCharacters: String,
    val assistantVoice: String,
    val captionYou: String,
    val homeWelcome: String,
    val homeToolsTitle: String,
    val homeRecentChats: String,
    val homeStartChatting: String,
    val homeSearchPlaceholder: String,
    val voiceListening: String,
    val voiceSpeaking: String,
    val voiceThinking: String,
    val voiceLive: String,
    val voiceStop: String,
    val notificationsTitle: String,
    val helpTitle: String,
    val sources: String,
    val phoneControlStatusOn: String,
    val phoneControlStatusOff: String,
    val phoneControlEnable: String,
    val phoneControlExplain: String
) {
    companion object {
        fun of(language: AppLanguage): AppStrings = when (language) {
            AppLanguage.ENGLISH -> AppStrings(
                navHome = "Home",
                navChat = "Chat",
                navTools = "Tools",
                navSettings = "Settings",
                drawerApiHub = "API Hub",
                drawerMemory = "Memory",
                drawerNotifications = "Notifications",
                drawerHelp = "Help Center",
                settingsTitle = "Settings",
                settingsSubtitle = "Customize your experience and make Fast AI work for you.",
                sectionAccount = "Account",
                sectionAiModel = "API Keys & Model",
                sectionCharacter = "Voice & Character",
                sectionPhoneControl = "Phone Control",
                sectionPreferences = "Appearance, Language & Notifications",
                sectionSecurity = "Security & Privacy",
                sectionSupport = "Help & About",
                accountInformation = "Account Information",
                editDisplayName = "Edit Display Name",
                changePhoto = "Change Photo",
                appearance = "Appearance",
                appearanceSubtitle = "Light, Dark, or follow system",
                appLanguage = "App Language",
                voiceLanguage = "Voice Language",
                notifications = "Notifications",
                helpCenter = "Help Center",
                about = "About Fast AI",
                logOut = "Log Out",
                drawerCharacters = "Characters",
                allCharacters = "All Characters",
                assistantVoice = "Assistant Voice",
                captionYou = "You",
                homeWelcome = "Welcome to\nFast AI",
                homeToolsTitle = "AI Tools & Features",
                homeRecentChats = "Recent Chats",
                homeStartChatting = "Start Chatting  →",
                homeSearchPlaceholder = "Search AI tools, features, or ask anything...",
                voiceListening = "Listening…",
                voiceSpeaking = "Speaking…",
                voiceThinking = "Thinking…",
                voiceLive = "Voice chat is live",
                voiceStop = "⏹ Stop Voice Chat",
                notificationsTitle = "Notifications",
                helpTitle = "Help Center",
                sources = "Sources",
                phoneControlStatusOn = "Accessibility permission: On ✅",
                phoneControlStatusOff = "Accessibility permission: Off",
                phoneControlEnable = "Turn on Accessibility permission",
                phoneControlExplain = "With this on, Fast AI can act inside any app on your command — tap a button you name, type what you dictate, scroll, go back. Opening apps, YouTube search, calls and the torch work without it. It acts only when you give a command."
            )
            AppLanguage.BENGALI -> AppStrings(
                navHome = "হোম",
                navChat = "চ্যাট",
                navTools = "টুলস",
                navSettings = "সেটিংস",
                drawerApiHub = "API হাব",
                drawerMemory = "মেমরি",
                drawerNotifications = "নোটিফিকেশন",
                drawerHelp = "হেল্প সেন্টার",
                settingsTitle = "সেটিংস",
                settingsSubtitle = "আপনার অভিজ্ঞতা সাজান এবং Fast AI-কে নিজের মতো করে নিন।",
                sectionAccount = "অ্যাকাউন্ট",
                sectionAiModel = "API Keys ও মডেল",
                sectionCharacter = "ভয়েস ও ক্যারেক্টার",
                sectionPhoneControl = "ফোন কন্ট্রোল",
                sectionPreferences = "থিম, ভাষা ও নোটিফিকেশন",
                sectionSecurity = "নিরাপত্তা ও গোপনীয়তা",
                sectionSupport = "হেল্প ও সম্পর্কে",
                accountInformation = "অ্যাকাউন্ট তথ্য",
                editDisplayName = "নাম পরিবর্তন",
                changePhoto = "ছবি বদলান",
                appearance = "অ্যাপিয়ারেন্স",
                appearanceSubtitle = "লাইট, ডার্ক, অথবা সিস্টেম অনুযায়ী",
                appLanguage = "অ্যাপের ভাষা",
                voiceLanguage = "ভয়েস ভাষা",
                notifications = "নোটিফিকেশন",
                helpCenter = "হেল্প সেন্টার",
                about = "Fast AI সম্পর্কে",
                logOut = "লগ আউট",
                drawerCharacters = "ক্যারেক্টার",
                allCharacters = "সব ক্যারেক্টার",
                assistantVoice = "অ্যাসিস্ট্যান্ট ভয়েস",
                captionYou = "তুমি",
                homeWelcome = "Fast AI-তে\nস্বাগতম",
                homeToolsTitle = "AI টুলস ও ফিচার",
                homeRecentChats = "সাম্প্রতিক চ্যাট",
                homeStartChatting = "চ্যাট শুরু করুন  →",
                homeSearchPlaceholder = "AI টুলস, ফিচার খুঁজুন বা যেকোনো প্রশ্ন করুন...",
                voiceListening = "শুনছি…",
                voiceSpeaking = "বলছি…",
                voiceThinking = "ভাবছি…",
                voiceLive = "ভয়েস চ্যাট চলছে",
                voiceStop = "⏹ ভয়েস চ্যাট বন্ধ করুন",
                notificationsTitle = "নোটিফিকেশন",
                helpTitle = "হেল্প সেন্টার",
                sources = "সূত্র",
                phoneControlStatusOn = "Accessibility পারমিশন: চালু আছে ✅",
                phoneControlStatusOff = "Accessibility পারমিশন: বন্ধ আছে",
                phoneControlEnable = "Accessibility পারমিশন চালু করো",
                phoneControlExplain = "এটা চালু থাকলে Fast AI তোমার কমান্ডে যেকোনো অ্যাপের ভিতরে কাজ করতে পারবে — নাম বলা বাটনে ক্লিক, বলা লেখা টাইপ, স্ক্রল, পিছনে যাওয়া। অ্যাপ খোলা, ইউটিউব সার্চ, কল আর টর্চ এটা ছাড়াই চলবে। শুধু তুমি কমান্ড দিলেই কাজ করে।"
            )
        }
    }
}

/** The current app's string table; recomposes when the app language changes. */
@Composable
fun appStrings(): AppStrings {
    val language by AppSettings.appLanguage.collectAsState()
    return AppStrings.of(language)
}
