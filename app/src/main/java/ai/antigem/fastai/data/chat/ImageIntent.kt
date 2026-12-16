package ai.antigem.fastai.data.chat

/**
 * Detects in-chat image requests (v2.0): the user can simply message
 * "একটা বিড়ালের ছবি বানাও" or attach a photo and say "ব্যাকগ্রাউন্ডটা
 * সমুদ্র করে দাও" — like ChatGPT/Gemini — instead of opening Image Studio.
 * Pure and unit-testable. Returns the cleaned image prompt, or null when
 * the message is ordinary chat (vision questions about an attached photo
 * must NOT be hijacked into edits).
 */
object ImageIntent {

    enum class Kind { CREATE, EDIT }

    data class Request(val kind: Kind, val prompt: String)

    // Explicit create verbs (BN + EN + Banglish). A bare "ছবি" is not
    // enough — "এই ছবিতে কী আছে?" is a vision question, not a create.
    private val createPatterns = listOf(
        Regex("""(?i)\b(generate|create|make|draw|paint|render)\b.*\b(image|picture|photo|art|drawing|illustration|poster|logo|wallpaper)\b"""),
        Regex("""(?i)\b(image|picture|photo|drawing)\b.*\b(generate|create|make|draw|banao|banaw|bana)\b"""),
        Regex("""(ছবি|ইমেজ|পোস্টার|লোগো|ওয়ালপেপার|আর্ট).{0,30}(বানাও|বানিয়ে দাও|তৈরি করো|তৈরি করে দাও|আঁকো|এঁকে দাও|জেনারেট করো|দাও)"""),
        Regex("""(বানাও|তৈরি করো|আঁকো).{0,30}(ছবি|ইমেজ|পোস্টার|লোগো|ওয়ালপেপার)"""),
        Regex("""(?i)\b(chobi|chhobi|pic|picture|image)\s+(banao|banaw|bana|tori koro|toiri koro|ako)\b"""),
        Regex("""(?i)^\s*/(image|img|draw)\b""")
    )

    // Edit verbs — only meaningful with an attached photo.
    private val editPatterns = listOf(
        Regex("""(?i)\b(edit|change|replace|remove|add|make it|turn (it|this) into|convert)\b"""),
        Regex("""(ব্যাকগ্রাউন্ড|পেছনের|পিছনের).{0,30}(বদলাও|বদলে দাও|পরিবর্তন|করে দাও|সরাও|মুছে দাও)"""),
        Regex("""(বদলাও|বদলে দাও|পরিবর্তন করো|এডিট করো|সরিয়ে দাও|মুছে দাও|যোগ করো|করে দাও)"""),
        Regex("""(?i)\b(background|bg)\b.*\b(change|replace|remove|bodo|bodle|kore)\b"""),
        Regex("""(?i)^\s*/edit\b""")
    )

    // Vision questions about an attached photo stay chat.
    private val visionQuestion = Regex(
        """(?i)(কী আছে|কি আছে|কী লেখা|কি লেখা|বর্ণনা|describe|what is|what's in|explain this|read this|পড়ে শোনাও|বুঝিয়ে বলো)"""
    )

    fun parse(text: String, hasAttachedImage: Boolean): Request? {
        val t = text.trim()
        if (t.isEmpty()) return null
        if (hasAttachedImage) {
            if (visionQuestion.containsMatchIn(t)) return null
            if (editPatterns.any { it.containsMatchIn(t) }) {
                return Request(Kind.EDIT, cleanPrompt(t))
            }
            return null
        }
        if (createPatterns.any { it.containsMatchIn(t) }) {
            return Request(Kind.CREATE, cleanPrompt(t))
        }
        return null
    }

    /** Strip the command wrapper so the image model gets the subject. */
    fun cleanPrompt(text: String): String {
        var p = text.trim()
        p = p.replace(Regex("""(?i)^\s*/(image|img|draw|edit)\s*"""), "")
        // "একটা X-এর ছবি বানাও" → keep whole sentence; image models handle
        // Bengali instructions, and stripping risks losing the subject.
        // Only drop pure filler prefixes.
        p = p.replace(Regex("""^(আমাকে|আমার জন্য|প্লিজ|please)\s+""", RegexOption.IGNORE_CASE), "")
        return p.ifBlank { text.trim() }
    }
}
