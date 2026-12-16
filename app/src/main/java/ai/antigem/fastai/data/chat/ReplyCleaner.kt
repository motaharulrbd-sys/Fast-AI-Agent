package ai.antigem.fastai.data.chat

import java.net.URI

/**
 * Cleans assistant reply text for display.
 *
 * Web-search grounding used to leak raw machinery into replies: DuckDuckGo
 * search URLs, markdown citation links and a trailing "**Sources:**" block
 * full of raw URLs. [clean] removes raw URLs and raw source/search lines
 * from the body text; [sourceDomains] extracts just the domain names so the
 * UI can show a neat "সূত্র / Sources: example.com" row instead.
 *
 * Fenced code blocks are left untouched — a URL inside code is content the
 * user asked for, not search clutter.
 */
object ReplyCleaner {

    private val markdownLink = Regex("""\[([^\]]*)\]\((https?://[^)\s]+)\)""")
    private val bareUrl = Regex("""https?://[^\s)\]]+""")
    private val sourcesHeader = Regex("""^\s*\**\s*(sources?|references?|সূত্র)\s*:?\s*\**\s*$""", RegexOption.IGNORE_CASE)

    /** Domain names (no scheme, no path, no "www.") found in [text], in order, de-duplicated. */
    fun sourceDomains(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val domains = LinkedHashSet<String>()
        for (match in bareUrl.findAll(text)) {
            domainOf(match.value)?.let { domains.add(it) }
        }
        return domains.toList()
    }

    fun domainOf(url: String): String? {
        return try {
            val host = URI(url.trim().trimEnd('.', ',', ';', ':')).host ?: return null
            host.removePrefix("www.").takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Returns [text] with raw URLs and raw source lines removed:
     * - markdown links `[label](url)` become just `label`
     * - bare URLs are deleted
     * - a trailing Sources/References block (header + its bullet lines) is cut
     * - bullet lines that contained nothing but a link are dropped
     * - runs of blank lines collapse to one
     */
    fun clean(text: String): String {
        if (text.isBlank()) return text
        // Split out fenced code blocks and only clean the prose between them.
        val parts = text.split("```")
        val cleaned = parts.mapIndexed { index, part ->
            if (index % 2 == 1) part else cleanProse(part)
        }
        return cleaned.joinToString("```").trim()
    }

    private fun cleanProse(text: String): String {
        val lines = text.lines()
        val out = mutableListOf<String>()
        var inSourcesBlock = false
        for (rawLine in lines) {
            val line = rawLine.trimEnd()
            if (sourcesHeader.matches(line.trim())) {
                // Everything from a trailing "Sources:" header onward is the
                // raw citation block — the UI renders domains separately.
                inSourcesBlock = true
                continue
            }
            if (inSourcesBlock) {
                // Skip the citation bullets; a clearly new paragraph/heading
                // ends the block (defensive — footers are normally last).
                val t = line.trim()
                if (t.isEmpty() || t.startsWith("•") || t.startsWith("-") || t.startsWith("*") ||
                    bareUrl.containsMatchIn(t)
                ) {
                    continue
                }
                inSourcesBlock = false
            }
            var cleaned = markdownLink.replace(line) { it.groupValues[1] }
            cleaned = bareUrl.replace(cleaned, "")
            // A bullet/line that held only a link is now empty scaffolding.
            val stripped = cleaned.trim().trim('•', '-', '*', ' ', ':', '—')
            if (stripped.isEmpty() && bareUrl.containsMatchIn(line)) continue
            out.add(cleaned.trimEnd())
        }
        return out.joinToString("\n")
            .replace(Regex("""[ \t]{2,}"""), " ")
            .replace(Regex("""\n{3,}"""), "\n\n")
    }

    /**
     * True for short conversational prompts (greetings, thanks, small talk)
     * in Bangla or English. Used to skip the blocking web-search pre-step so
     * a "হ্যালো" gets an instant reply instead of waiting on DuckDuckGo.
     * Only applies to short prompts (< 60 chars) — anything longer, or
     * anything that looks like a real question, still gets search grounding.
     */
    fun isConversationalPrompt(prompt: String): Boolean {
        val p = prompt.trim()
        if (p.isEmpty() || p.length >= 60) return false
        // Real questions usually carry a question mark or a question word —
        // never skip search for those.
        val lower = p.lowercase()
        val questionWords = listOf(
            "?", "কি", "কী", "কেন", "কখন", "কোথায়", "কিভাবে", "কীভাবে", "কার",
            "what", "why", "when", "where", "how", "who", "which", "news", "খবর"
        )
        if (questionWords.any { lower.contains(it) }) return false
        val patterns = listOf(
            // Bangla small talk
            "হ্যালো", "হাই", "হে", "আসসালামু", "সালাম", "কেমন আছ", "কেমন আছেন", "কেমন আছো",
            "ধন্যবাদ", "শুকরিয়া", "শুভ সকাল", "শুভ রাত্রি", "শুভ বিকাল", "বিদায়", "বাই",
            "ওকে", "আচ্ছা", "হুম", "ঠিক আছে", "ভালো আছি", "আলহামদুলিল্লাহ",
            // English small talk
            "hi", "hello", "hey", "thanks", "thank you", "thx", "bye", "goodbye",
            "good morning", "good night", "good evening", "ok", "okay", "hmm",
            "how are you", "what's up", "whats up", "nice", "great", "cool", "awesome"
        )
        val normalized = lower.trim('.', '!', ',', ' ', '।')
        return patterns.any { pat ->
            normalized == pat || normalized.startsWith("$pat ") || normalized.startsWith("$pat,") ||
                normalized.startsWith("$pat!") || p.startsWith(pat)
        }
    }
}
