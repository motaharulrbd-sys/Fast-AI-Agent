package ai.antigem.fastai.data.phone

/**
 * A phone-control command recognised locally from a chat message or a voice
 * utterance, BEFORE any AI call. Parsing is deliberately conservative: a
 * command needs a clear action verb (খোলো / ঢুকো / যাও / সার্চ দাও / open /
 * search / click …) next to its target, so ordinary conversation such as
 * "ফেসবুক সম্পর্কে বলো" still goes to the AI untouched.
 */
sealed class PhoneCommand {
    /**
     * Open ANY installed app. [packages] are tried in order; otherwise the
     * spoken name is fuzzy-matched against installed app labels using every
     * entry in [searchNames] (Bengali + English forms).
     */
    data class OpenApp(
        val spokenName: String,
        val displayName: String,
        val packages: List<String>,
        val searchNames: List<String> = listOf(spokenName)
    ) : PhoneCommand()

    object GoHome : PhoneCommand()

    /** Leave the current app ("বের হও / বাইর হও / বন্ধ করো / exit / close"). */
    object ExitApp : PhoneCommand()
    data class YouTubeSearch(val query: String) : PhoneCommand()
    data class WebSearch(val query: String) : PhoneCommand()
    data class OpenUrl(val url: String) : PhoneCommand()
    data class Dial(val number: String) : PhoneCommand()
    data class Torch(val on: Boolean) : PhoneCommand()
    data class OpenSettingsPage(val page: SettingsPage) : PhoneCommand()
    data class GlobalAction(val kind: GlobalKind) : PhoneCommand()
    data class Scroll(val forward: Boolean) : PhoneCommand()
    data class ClickText(val target: String) : PhoneCommand()
    data class TypeText(val text: String) : PhoneCommand()
    data class FacebookPost(val text: String) : PhoneCommand()

    /**
     * Call one of the AI characters into the live conversation
     * ("জিমিকে ডাকো" / "call Zimi"). [characterId] is one of
     * "zimi", "black_boy", "dr_jhatka", "ali_bhai". The controller only
     * reports the switch via [PhoneExecution.switchCharacterId]; the caller
     * performs the actual character change without disconnecting.
     */
    data class CallCharacter(val characterId: String) : PhoneCommand()

    /**
     * Message a friend ("বন্ধুকে মেসেজ দাও <text>" / "message my friend
     * <text>"). Opens the WhatsApp share sheet prefilled with [text]; the
     * user picks the contact and taps Send — never sent silently.
     */
    data class MessageFriend(val text: String) : PhoneCommand()

    enum class SettingsPage { MAIN, WIFI, BLUETOOTH, ACCESSIBILITY }
    enum class GlobalKind { BACK, RECENTS, NOTIFICATIONS, QUICK_SETTINGS }
}

/**
 * Result of executing a [PhoneCommand]: the Bengali [message] to show in
 * chat / speak in voice mode, plus — only for [PhoneCommand.CallCharacter] —
 * the [switchCharacterId] the caller must switch the live character to
 * (null for every other command).
 */
data class PhoneExecution(
    val message: String,
    val switchCharacterId: String? = null
)

object PhoneCommandParser {

    /** Known apps: spoken aliases (Bengali + English) → display name + candidate packages. */
    private data class KnownApp(val aliases: List<String>, val displayName: String, val packages: List<String>)

    private val KNOWN_APPS = listOf(
        KnownApp(listOf("ফেসবুক", "facebook", "fb"), "ফেসবুক", listOf("com.facebook.katana", "com.facebook.lite")),
        KnownApp(listOf("মেসেঞ্জার", "messenger"), "মেসেঞ্জার", listOf("com.facebook.orca")),
        KnownApp(listOf("হোয়াটসঅ্যাপ", "হোয়াটস অ্যাপ", "whatsapp", "whats app", "watsapp"), "হোয়াটসঅ্যাপ", listOf("com.whatsapp", "com.whatsapp.w4b")),
        KnownApp(listOf("ইউটিউব", "youtube", "you tube"), "ইউটিউব", listOf("com.google.android.youtube")),
        KnownApp(listOf("টিকটক", "tiktok", "tik tok"), "টিকটক", listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")),
        KnownApp(listOf("ইনস্টাগ্রাম", "instagram", "insta"), "ইনস্টাগ্রাম", listOf("com.instagram.android")),
        KnownApp(listOf("টেলিগ্রাম", "telegram"), "টেলিগ্রাম", listOf("org.telegram.messenger")),
        KnownApp(listOf("ক্রোম", "chrome"), "ক্রোম", listOf("com.android.chrome")),
        KnownApp(listOf("জিমেইল", "gmail"), "জিমেইল", listOf("com.google.android.gm")),
        KnownApp(listOf("গুগল ম্যাপস", "ম্যাপস", "google maps", "maps"), "ম্যাপস", listOf("com.google.android.apps.maps")),
        KnownApp(listOf("ক্যামেরা", "camera"), "ক্যামেরা", emptyList()),
        KnownApp(listOf("গ্যালারি", "ফটোস", "gallery", "photos"), "গ্যালারি", listOf("com.google.android.apps.photos")),
        KnownApp(listOf("প্লে স্টোর", "play store"), "প্লে স্টোর", listOf("com.android.vending")),
        KnownApp(listOf("ইমো", "imo"), "ইমো", listOf("com.imo.android.imoim")),
        KnownApp(listOf("বিকাশ", "bkash"), "বিকাশ", listOf("com.bKash.customerapp")),
        KnownApp(listOf("নগদ", "nagad"), "নগদ", listOf("com.konasl.nagad")),
        KnownApp(listOf("রকেট", "rocket"), "রকেট", listOf("com.dbbl.mbs.apps.main")),
        KnownApp(listOf("পাঠাও", "pathao"), "পাঠাও", listOf("com.pathao.user")),
        KnownApp(listOf("দারাজ", "daraz"), "দারাজ", listOf("com.daraz.android")),
        // No single package across phones — resolved by installed-label search.
        KnownApp(listOf("ক্যালকুলেটর", "calculator"), "ক্যালকুলেটর", emptyList()),
        KnownApp(listOf("ঘড়ি", "clock"), "ঘড়ি", emptyList()),
        KnownApp(listOf("ফাইলস", "ফাইল ম্যানেজার", "files", "file manager"), "ফাইলস", emptyList()),
        KnownApp(listOf("মেসেজ", "messages"), "মেসেজ", emptyList()),
        KnownApp(listOf("নোটস", "notes", "keep notes"), "নোটস", emptyList()),
        KnownApp(listOf("ক্যালেন্ডার", "calendar"), "ক্যালেন্ডার", emptyList())
    )

    private val OPEN_VERBS = listOf(
        "খোলো", "খুলো", "খুলে দাও", "খুলে দে", "ওপেন করো", "ওপেন করে দাও", "ওপেন",
        "চালু করো", "চালু করে দাও", "ঢুকো", "যাও", "নিয়ে যাও",
        "open", "launch", "start", "go to",
        // Banglish (STT set to English hears Bengali verbs transliterated).
        "kholo", "khule dao", "open koro", "open kore dao", "chalu koro", "dhuko"
    )

    private val QUESTION_WORDS = listOf(
        "কী", "কি ", "কেন", "কীভাবে", "কিভাবে", "কখন", "কোথায়", "কে ",
        "how", "why", "what", "when", "where", "who"
    )

    /**
     * Character-call phrases → character id. Deliberately conservative: the
     * WHOLE utterance must be the character's name plus a call verb
     * (ডাকো / আনো / আসো / call / come), so talk ABOUT a character —
     * "জিমি কে", "জিমি সম্পর্কে বলো", "আলী ভাই কেমন আছে",
     * "ঝাটকা মানে কী", "who is Zimi" — stays conversation for the AI.
     */
    // Name forms per character: Bengali script (attached or spaced object
    // marker কে), English and Banglish — real STT output varies all three
    // ways ("জিমিকে ডাকো" / "জিমি কে ডাকো" / "jimike dako" / "call Zimi").
    // A call verb (ডাকো/আনো/আসো/dako/ano/aso/call/come) is always
    // required, so "জিমি কে" (who is Zimi) never matches.
    private fun characterCallPatterns(name: String): List<Regex> {
        val verb = """(?:ডাকো|ডাক|আনো|আসো|dako|ano|aso)"""
        return listOf(
            Regex("""^$name\s*(?:কে|ke)?\s+$verb$"""),
            Regex("""^(?:call|ডাকো)\s+$name\s*(?:কে|ke)?$"""),
            Regex("""^$name\s+come(?:\s+here)?$""")
        )
    }

    private val CHARACTER_CALLS: List<Pair<String, List<Regex>>> = listOf(
        "zimi" to characterCallPatterns("""(?:জিমি|zimi|jimi|jimmy)"""),
        "black_boy" to characterCallPatterns("""(?:ব্ল্যাক\s*বয়|black\s*boy)"""),
        "dr_jhatka" to characterCallPatterns(
            """(?:(?:ডক্টর|ডাঃ|ডা\.?|doctor|dr\.?)\s*)?(?:ঝাটকা|jhatka|jhataka)"""
        ),
        "ali_bhai" to characterCallPatterns("""(?:আলী\s*ভাই|আলী|ali\s*bhai|ali)""")
    )

    /**
     * Whole-utterance home command: হোমপেজ / হোম স্ক্রিন / হোমে / homepage /
     * home screen, optional locative (এ/তে/-এ) and optional go-verb
     * (যাও/আসো/নিয়ে যাও/jao/aso). Bare "হোম"/"home" also counts — in a
     * live session that is a command, not conversation.
     */
    private val HOME_PATTERN = Regex(
        """^(?:হোম\s*পেজ|হোম\s*স্ক্রিন|মেইন\s*স্ক্রিন|হোম|home\s*page|homepage|home\s*screen|main\s*screen|home)""" +
            """\s*(?:-?\s*(?:এ|তে|ে|e|te))?\s*(?:যাও|আসো|নিয়ে\s+যাও|jao|aso)?$"""
    )

    /** Spoken fillers stripped from the command copy (see parse()). */
    private val LEADING_FILLERS = listOf(
        "ভাই", "এই", "ওই", "হ্যালো", "আচ্ছা", "শোনো", "দেখো",
        "hello", "hey", "please", "প্লিজ", "ok", "ওকে"
    )
    // Note: trailing "না" is deliberately NOT a filler — "খোলো না" can mean
    // "don't open", so it must never be stripped into a command.
    private val TRAILING_FILLERS = listOf("তো", "প্লিজ", "please", "ভাই")

    private fun stripFillers(text: String): String {
        var t = text.replace(Regex("""\s+"""), " ").trim()
        var changed = true
        while (changed) {
            changed = false
            for (f in LEADING_FILLERS) {
                if (t == f) return t
                if (t.startsWith("$f ") || t.startsWith("$f,")) {
                    t = t.removePrefix(f).trim().trimStart(',').trim()
                    changed = true
                }
            }
            for (f in TRAILING_FILLERS) {
                if (t.endsWith(" $f")) {
                    t = t.removeSuffix(" $f").trim()
                    changed = true
                }
            }
        }
        return t
    }

    /**
     * Message-a-friend prefixes; group 1 is the message body, which must be
     * non-empty — a bare "মেসেজ দাও" / "send a message" is not a command.
     * Talk about messaging ("মেসেজ সম্পর্কে বলো",
     * "কীভাবে মেসেজ দিতে হয়") matches none of these and stays with the AI.
     */
    private val MESSAGE_FRIEND_PATTERNS = listOf(
        Regex("""^বন্ধুকে\s+মেসেজ\s+(?:দাও|পাঠাও)\s*[:：]?\s*(.+)$"""),
        // Locative suffix is "ে" attached (হোয়াটসঅ্যাপে) or "এ" after a
        // hyphen/space (WhatsApp-এ) — accept both forms.
        Regex("""^(?:whatsapp|হোয়াটসঅ্যাপ|হোয়াটস\s*অ্যাপ)(?:\s*-?\s*(?:এ|ে|তে))?\s+মেসেজ\s+(?:দাও|পাঠাও)\s*[:：]?\s*(.+)$"""),
        Regex("""^message\s+my\s+friend\s*[:：]?\s*(.+)$"""),
        Regex("""^send\s+a\s+message(?:\s+to\s+my\s+friend)?\s*[:：]?\s*(.+)$""")
    )

    /** Returns a command, or null when the text is ordinary conversation for the AI. */
    fun parse(raw: String): PhoneCommand? {
        // Trailing danda is a sentence ender, not part of a post/typed text.
        val original = raw.trim().trimEnd('।').trim()
        if (original.isBlank()) return null
        // Normalised copy for matching: lowercase Latin, no trailing
        // punctuation, no zero-width joiners (STT sometimes emits them),
        // whitespace collapsed.
        val text = original.lowercase()
            .replace("\u200C", "").replace("\u200D", "").replace("\uFEFF", "")
            .trim().trimEnd('।', '.', '!', '?', ',', ' ')
        // Command copy with spoken fillers stripped ("ভাই জিমিকে ডাকো তো",
        // "please open youtube") — used by the anchored command rules
        // (character call, home, exit, open-app) so natural speech still
        // matches. Body-carrying rules (post/message/type) use [text] so
        // their payload is never trimmed.
        val cmdText = stripFillers(text)

        // 0. Call an AI character ("জিমিকে ডাকো" / "call Zimi"). Checked
        //    before everything else — especially the generic open-app rules
        //    below — so "জিমি আসো" can never be read as opening an app.
        //    Anchored whole-utterance patterns keep talk about a character
        //    ("জিমি কে", "who is Zimi") with the AI.
        for ((characterId, patterns) in CHARACTER_CALLS) {
            if (patterns.any { it.matches(cmdText) }) {
                return PhoneCommand.CallCharacter(characterId)
            }
        }

        // 0b. Message a friend ("বন্ধুকে মেসেজ দাও <text>" /
        //     "message my friend <text>"). Before the URL/search/open-app
        //     rules so the message body is taken verbatim. No body after
        //     the command words ("মেসেজ দাও" alone) → not a command; it
        //     falls through and ends as null for the AI.
        for (pattern in MESSAGE_FRIEND_PATTERNS) {
            pattern.find(text)?.let { m ->
                val body = original.substring(original.length - m.groupValues[1].length).trim()
                if (body.isNotBlank() && body.lowercase() != "to my friend") {
                    return PhoneCommand.MessageFriend(body)
                }
            }
        }

        // 1. Explicit URL → browser.
        Regex("""(https?://\S+|www\.\S+)""").find(text)?.let { m ->
            val url = m.value.trimEnd('।', '.', ',', ')')
            return PhoneCommand.OpenUrl(if (url.startsWith("www.")) "https://$url" else url)
        }

        // 2. Facebook text post: "ফেসবুকে পোস্ট করো <text>" / "post on facebook <text>".
        Regex("""^(?:ফেসবুকে|facebook(?:\s*-?\s*এ)?)\s*(?:পোস্ট|post)\s*(?:করো|দাও|কর|দে)?\s*[:：]?\s*(.+)$""")
            .find(text)?.let { m ->
                val body = original.substring(original.length - m.groupValues[1].length).trim()
                if (body.isNotBlank()) return PhoneCommand.FacebookPost(body)
            }
        Regex("""^post\s+(?:on\s+)?facebook\s*[:：]?\s*(.+)$""").find(text)?.let { m ->
            val body = original.substring(original.length - m.groupValues[1].length).trim()
            if (body.isNotBlank()) return PhoneCommand.FacebookPost(body)
        }

        // 3. YouTube search: "ইউটিউবে <q> সার্চ দাও" / "search <q> on youtube".
        if ((text.contains("ইউটিউব") || text.contains("youtube")) &&
            (text.contains("সার্চ") || text.contains("search"))
        ) {
            val query = extractSearchQuery(text, listOf("on youtube", "ইউটিউবে", "ইউটিউব", "youtube"))
            if (query.isNotBlank() && !looksLikeQuestion(query)) return PhoneCommand.YouTubeSearch(query)
        }

        // 4. Web search: "<q> সার্চ দাও" / "সার্চ দাও <q>" / "search for <q>".
        if (text.contains("সার্চ") || text.contains("search")) {
            val query = extractSearchQuery(text, listOf("গুগলে", "গুগল", "google"))
            if (query.isNotBlank() && !looksLikeQuestion(query)) return PhoneCommand.WebSearch(query)
        }

        // 5. Call: "কল করো 017…" / "<number> কল করো" / "call 017…".
        if (text.contains("কল করো") || text.contains("কল দাও") || text.contains("ফোন করো") ||
            Regex("""\bcall\b""").containsMatchIn(text)
        ) {
            val digits = toLatinDigits(text)
            Regex("""(\+?\d[\d\s-]{4,}\d)""").find(digits)?.let { m ->
                val number = m.value.replace(" ", "").replace("-", "")
                if (number.count { it.isDigit() } >= 5) return PhoneCommand.Dial(number)
            }
        }

        // 6. Flashlight.
        if (text.contains("টর্চ") || text.contains("ফ্ল্যাশলাইট") ||
            text.contains("flashlight") || text.contains("torch")
        ) {
            when {
                containsAny(text, listOf("জ্বালাও", "জ্বালা", "চালু", "turn on", " on")) ->
                    return PhoneCommand.Torch(on = true)
                containsAny(text, listOf("বন্ধ", "নিভাও", "নিভা", "turn off", " off")) ->
                    return PhoneCommand.Torch(on = false)
            }
        }

        // 7. Home screen: "হোমপেজে যাও" / "হোম স্ক্রিনে আসো" / "homepage-এ
        //    যাও" / "go home". Anchored so "হোমওয়ার্ক করো" (homework) and
        //    talk about home stay conversation; checked before the generic
        //    open-app rule so "হোমপেজে যাও" is never read as an app name.
        if (HOME_PATTERN.matches(cmdText) || cmdText.contains("go home")) {
            return PhoneCommand.GoHome
        }

        // 7b. Leave the current app: "বের হও / বাইর হও / বন্ধ করো / exit / close".
        //     (Torch-off was already handled above, so "টর্চ বন্ধ করো" is safe.)
        if (containsAny(
                cmdText,
                listOf(
                    "বের হও", "বাইর হও", "বের হয়ে যাও", "বের হয়ে আসো", "বাইরে যাও",
                    "ber hoye jao", "ber hao"
                )
            ) ||
            cmdText in listOf(
                "exit", "close", "close app", "close it", "বন্ধ করো", "বন্ধ করে দাও",
                "অ্যাপ বন্ধ করো", "অ্যাপটা বন্ধ করো", "এটা বন্ধ করো", "এই অ্যাপ বন্ধ করো",
                "bondho koro", "exit koro"
            )
        ) {
            return PhoneCommand.ExitApp
        }

        // 8. Accessibility global actions.
        if (containsAny(text, listOf("পিছনে যাও", "পেছনে যাও", "ব্যাক করো", "go back")) || text == "back") {
            return PhoneCommand.GlobalAction(PhoneCommand.GlobalKind.BACK)
        }
        if (containsAny(text, listOf("রিসেন্ট অ্যাপ", "রিসেন্টস", "recent apps", "recents"))) {
            return PhoneCommand.GlobalAction(PhoneCommand.GlobalKind.RECENTS)
        }
        if ((text.contains("নোটিফিকেশন") || text.contains("notification")) &&
            containsAny(text, listOf("খোলো", "দেখাও", "open", "show"))
        ) {
            return PhoneCommand.GlobalAction(PhoneCommand.GlobalKind.NOTIFICATIONS)
        }
        if (containsAny(text, listOf("কুইক সেটিংস", "quick settings"))) {
            return PhoneCommand.GlobalAction(PhoneCommand.GlobalKind.QUICK_SETTINGS)
        }

        // 9. Scroll.
        if (text.contains("স্ক্রল") || text.contains("scroll")) {
            return when {
                containsAny(text, listOf("নিচে", "down")) -> PhoneCommand.Scroll(forward = true)
                containsAny(text, listOf("উপরে", "up")) -> PhoneCommand.Scroll(forward = false)
                else -> PhoneCommand.Scroll(forward = true)
            }
        }

        // 10. Type into the focused field: "লিখো <text>" / "টাইপ করো <text>" / "type <text>".
        //     Creative-writing requests ("লিখো একটা কবিতা") stay with the AI.
        Regex("""^(?:লিখো|টাইপ করো|type)\s*[:：]?\s*(.+)$""").find(text)?.let { m ->
            val body = original.substring(original.length - m.groupValues[1].length).trim()
            val creative = listOf("কবিতা", "গল্প", "চিঠি", "রচনা", "poem", "story", "essay", "letter")
            if (body.isNotBlank() && creative.none { body.lowercase().contains(it) }) {
                return PhoneCommand.TypeText(body)
            }
            return null
        }

        // 11. Click by visible text: "«text»-এ ক্লিক করো" / "click <text>".
        Regex("""^(?:click(?:\s+on)?)\s+["“]?(.+?)["”]?$""").find(text)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotBlank()) return PhoneCommand.ClickText(target)
        }
        if (text.contains("ক্লিক") || text.contains("ট্যাপ")) {
            val target = text
                .replace(Regex("""\s*-?\s*(এ|তে)?\s*(ক্লিক|ট্যাপ)\s*(করো|কর|দাও)?\s*$"""), "")
                .trim().trim('"', '“', '”')
            if (target.isNotBlank() && target != text) return PhoneCommand.ClickText(target)
        }

        // 12. Settings pages.
        val wantsSettings = containsAny(text, listOf("সেটিংস", "সেটিং", "settings", "setting", "খোলো", "open", "চালু", "বন্ধ"))
        if (wantsSettings && containsAny(text, listOf("ওয়াইফাই", "wifi", "wi-fi"))) {
            return PhoneCommand.OpenSettingsPage(PhoneCommand.SettingsPage.WIFI)
        }
        if (wantsSettings && containsAny(text, listOf("ব্লুটুথ", "bluetooth"))) {
            return PhoneCommand.OpenSettingsPage(PhoneCommand.SettingsPage.BLUETOOTH)
        }
        if (containsAny(text, listOf("accessibility", "অ্যাক্সেসিবিলিটি")) &&
            containsAny(text, listOf("সেটিংস", "সেটিং", "settings", "setting", "খোলো", "open", "পারমিশন", "permission", "চালু"))
        ) {
            return PhoneCommand.OpenSettingsPage(PhoneCommand.SettingsPage.ACCESSIBILITY)
        }
        if ((text.contains("সেটিংস") || text.contains("সেটিং") ||
                text.contains("settings") || text.contains("setting")) &&
            containsAny(text, listOf("খোলো", "খুলো", "open", "যাও"))
        ) {
            return PhoneCommand.OpenSettingsPage(PhoneCommand.SettingsPage.MAIN)
        }

        // 13. Open a known app by alias + action verb.
        if (OPEN_VERBS.any { cmdText.contains(it) }) {
            for (app in KNOWN_APPS) {
                if (app.aliases.any { alias -> cmdText.contains(alias) }) {
                    return PhoneCommand.OpenApp(
                        spokenName = app.aliases.first(),
                        displayName = app.displayName,
                        packages = app.packages,
                        searchNames = app.aliases
                    )
                }
            }
        }

        // 14. Generic open of ANY installed app by spoken name:
        //     "<name> অ্যাপ খোলো", "<name> খোলো", "<name>-এ যাও/ঢুকো",
        //     "open <name>" — fuzzy-matched against installed app labels.
        Regex("""^(.+?)\s*(?:অ্যাপ\s*)?(?:খোলো|খুলো|খুলে দাও|ওপেন করো|ওপেন করে দাও|চালু করো|চালু করে দাও)$""")
            .find(cmdText)?.let { m ->
                val name = m.groupValues[1].trim()
                if (isPlausibleAppName(name)) return PhoneCommand.OpenApp(name, name, emptyList())
            }
        Regex("""^(.+?)\s*(?:app\s*)?(?:kholo|khule dao|open koro|open kore dao|chalu koro)$""")
            .find(cmdText)?.let { m ->
                val name = m.groupValues[1].trim()
                if (isPlausibleAppName(name)) return PhoneCommand.OpenApp(name, name, emptyList())
            }
        Regex("""^open\s+(?:the\s+)?(.+?)(?:\s+app)?$""").find(cmdText)?.let { m ->
            val name = m.groupValues[1].trim()
            if (isPlausibleAppName(name)) return PhoneCommand.OpenApp(name, name, emptyList())
        }
        Regex("""^(.+?)(?:\s*-?\s*(?:এ|তে))?\s+(?:যাও|ঢুকো)$""").find(cmdText)?.let { m ->
            val name = m.groupValues[1].trim().removeSuffix("-").trim()
            if (isPlausibleAppName(name) && name !in NON_APP_PLACES) {
                return PhoneCommand.OpenApp(name, name, emptyList())
            }
        }
        Regex("""^(.+?)(?:\s*-?\s*(?:e|te))?\s+(?:jao|dhuko)$""").find(cmdText)?.let { m ->
            val name = m.groupValues[1].trim().removeSuffix("-").trim()
            if (isPlausibleAppName(name) && name !in NON_APP_PLACES) {
                return PhoneCommand.OpenApp(name, name, emptyList())
            }
        }

        return null
    }

    /** Places, not apps — "বাড়িতে যাও" must stay conversation, not an app launch. */
    private val NON_APP_PLACES = setOf(
        "বাড়ি", "বাসা", "স্কুল", "কলেজ", "অফিস", "বাজার", "ঢাকা", "গ্রাম",
        "হোমপেজ", "হোম পেজ", "হোমস্ক্রিন", "হোম স্ক্রিন", "হোম",
        "home", "homepage", "home page", "school", "office", "market",
        "bari", "basha", "gram", "bazar"
    )

    private fun isPlausibleAppName(name: String): Boolean {
        if (name.isBlank() || name.length > 40) return false
        if (name.split(Regex("""\s+""")).size > 3) return false
        return !looksLikeQuestion(name)
    }

    private fun looksLikeQuestion(s: String): Boolean =
        QUESTION_WORDS.any { s.contains(it) }

    private fun containsAny(text: String, needles: List<String>): Boolean =
        needles.any { text.contains(it) }

    /**
     * Strips the search machinery ("সার্চ দাও", "search for", platform words)
     * leaving just the query, whichever side of the verb it was spoken on.
     */
    private fun extractSearchQuery(text: String, platformWords: List<String>): String {
        var q = text
        for (w in platformWords) q = q.replace(w, " ")
        q = q.replace(Regex("""\bsearch\s+for\b"""), " ")
            .replace(Regex("""\bsearch\b"""), " ")
            .replace("সার্চ দাও", " ")
            .replace("সার্চ করো", " ")
            .replace("সার্চ", " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trim('-', ':', ' ')
        // Trailing filler verbs left over from "<q> সার্চ দাও" style phrasing.
        q = q.replace(Regex("""\s+(দাও|করো|কর)$"""), "").trim()
        return q
    }

    private fun toLatinDigits(s: String): String {
        val bn = "০১২৩৪৫৬৭৮৯"
        return buildString(s.length) {
            for (c in s) {
                val i = bn.indexOf(c)
                append(if (i >= 0) ('0' + i) else c)
            }
        }
    }
}
