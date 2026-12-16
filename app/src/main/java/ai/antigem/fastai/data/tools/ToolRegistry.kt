package ai.antigem.fastai.data.tools

import java.security.SecureRandom
import kotlin.math.roundToInt

interface FastAiTool {
    val id: String
    val name: String
    val description: String
    val category: String
    val inputHint: String
    suspend fun execute(input: String): ToolResult
}

data class ToolResult(
    val isSuccess: Boolean,
    val output: String,
    val error: String? = null
)

object ToolRegistry {

    private val tools = listOf(
        CalculatorTool(),
        UnitConverterTool(),
        PasswordGeneratorTool(),
        TextSummarizerTool(),
        TranslatorTool(),
        RegexExplainerTool(),
        CodeFormatterTool()
    )

    fun getAllTools(): List<FastAiTool> = tools

    fun getToolById(id: String): FastAiTool? = tools.find { it.id == id }
}

class CalculatorTool : FastAiTool {
    override val id: String = "calculator"
    override val name: String = "Scientific Calculator"
    override val description: String = "Evaluates basic and algebraic mathematical expressions."
    override val category: String = "Math"
    override val inputHint: String = "e.g. 15 * 40 / 2 + 18.5"

    override suspend fun execute(input: String): ToolResult {
        val clean = input.replace(" ", "")
        return try {
            val result = evaluateSimpleMath(clean)
            ToolResult(true, "Result: $result\nExpression: $input")
        } catch (e: Exception) {
            ToolResult(false, "", "Error evaluating expression: ${e.message}")
        }
    }

    private fun evaluateSimpleMath(expr: String): Double {
        // Simple recursive / operator evaluator for basic expressions
        return object : Any() {
            var pos = -1
            var ch = 0

            fun nextChar() {
                ch = if (++pos < expr.length) expr[pos].code else -1
            }

            fun eat(charToEat: Int): Boolean {
                while (ch == ' '.code) nextChar()
                if (ch == charToEat) {
                    nextChar()
                    return true
                }
                return false
            }

            fun parse(): Double {
                nextChar()
                val x = parseExpression()
                if (pos < expr.length) throw RuntimeException("Unexpected: " + ch.toChar())
                return x
            }

            fun parseExpression(): Double {
                var x = parseTerm()
                while (true) {
                    if (eat('+'.code)) x += parseTerm()
                    else if (eat('-'.code)) x -= parseTerm()
                    else return x
                }
            }

            fun parseTerm(): Double {
                var x = parseFactor()
                while (true) {
                    if (eat('*'.code)) x *= parseFactor()
                    else if (eat('/'.code)) {
                        val divisor = parseFactor()
                        if (divisor == 0.0) throw ArithmeticException("Division by zero")
                        x /= divisor
                    } else if (eat('^'.code)) {
                        x = Math.pow(x, parseFactor())
                    } else return x
                }
            }

            fun parseFactor(): Double {
                if (eat('+'.code)) return parseFactor()
                if (eat('-'.code)) return -parseFactor()
                var x: Double
                val startPos = pos
                if (eat('('.code)) {
                    x = parseExpression()
                    eat(')'.code)
                } else if ((ch in '0'.code..'9'.code) || ch == '.'.code) {
                    while ((ch in '0'.code..'9'.code) || ch == '.'.code) nextChar()
                    x = expr.substring(startPos, pos).toDouble()
                } else {
                    throw RuntimeException("Unexpected token: " + ch.toChar())
                }
                return x
            }
        }.parse()
    }
}

class UnitConverterTool : FastAiTool {
    override val id: String = "unit_converter"
    override val name: String = "Unit Converter"
    override val description: String = "Converts between units of length, temperature, and weight."
    override val category: String = "Utility"
    override val inputHint: String = "e.g. 100 km to miles, 32 C to F, 5 kg to lbs"

    override suspend fun execute(input: String): ToolResult {
        val lower = input.lowercase().trim()
        return try {
            when {
                lower.contains("km to miles") -> {
                    val num = lower.substringBefore("km").trim().toDouble()
                    val res = (num * 0.621371 * 100).roundToInt() / 100.0
                    ToolResult(true, "$num km = $res miles")
                }
                lower.contains("miles to km") -> {
                    val num = lower.substringBefore("miles").trim().toDouble()
                    val res = (num * 1.60934 * 100).roundToInt() / 100.0
                    ToolResult(true, "$num miles = $res km")
                }
                lower.contains("c to f") -> {
                    val num = lower.substringBefore("c").trim().toDouble()
                    // Parentheses matter: (num * 9 / 5 + 32 * 10) computed
                    // num*9/5 + 320, so 25°C came out as 36.5°F instead of 77°F.
                    val res = ((num * 9 / 5 + 32) * 10).roundToInt() / 10.0
                    ToolResult(true, "$num °C = $res °F")
                }
                lower.contains("f to c") -> {
                    val num = lower.substringBefore("f").trim().toDouble()
                    val res = ((num - 32) * 5 / 9 * 10).roundToInt() / 10.0
                    ToolResult(true, "$num °F = $res °C")
                }
                lower.contains("kg to lbs") -> {
                    val num = lower.substringBefore("kg").trim().toDouble()
                    val res = (num * 2.20462 * 100).roundToInt() / 100.0
                    ToolResult(true, "$num kg = $res lbs")
                }
                lower.contains("lbs to kg") -> {
                    val num = lower.substringBefore("lbs").trim().toDouble()
                    val res = (num / 2.20462 * 100).roundToInt() / 100.0
                    ToolResult(true, "$num lbs = $res kg")
                }
                else -> {
                    ToolResult(
                        false,
                        "",
                        "Format not recognized. Try: '100 km to miles', '25 C to F', or '70 kg to lbs'."
                    )
                }
            }
        } catch (e: Exception) {
            ToolResult(false, "", "Conversion error: ${e.message}")
        }
    }
}

class PasswordGeneratorTool : FastAiTool {
    override val id: String = "password_generator"
    override val name: String = "Secure Password Generator"
    override val description: String = "Generates cryptographically strong random passwords."
    override val category: String = "Security"
    override val inputHint: String = "Length (default: 16)"

    override suspend fun execute(input: String): ToolResult {
        val length = input.trim().toIntOrNull()?.coerceIn(8, 64) ?: 16
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789!@#$%^&*()-_=+"
        val random = SecureRandom()
        val pwd = (1..length).map { chars[random.nextInt(chars.length)] }.joinToString("")
        return ToolResult(true, "Generated Password ($length chars):\n$pwd")
    }
}

class TextSummarizerTool : FastAiTool {
    override val id: String = "summarizer"
    override val name: String = "Instant Text Summarizer"
    override val description: String = "Extracts key sentences and metrics from paragraph text."
    override val category: String = "Writing"
    override val inputHint: String = "Paste text to summarize..."

    override suspend fun execute(input: String): ToolResult {
        val sentences = input.split(Regex("(?<=[.!?])\\s+")).filter { it.isNotBlank() }
        if (sentences.isEmpty()) return ToolResult(false, "", "No text provided to summarize.")
        val count = (sentences.size / 2).coerceAtLeast(1).coerceAtMost(4)
        val summary = sentences.take(count).map { "• ${it.trim()}" }.joinToString("\n")
        val wordCount = input.split(Regex("\\s+")).count { it.isNotBlank() }
        return ToolResult(true, "Summary ($wordCount words analyzed):\n$summary")
    }
}

class TranslatorTool : FastAiTool {
    override val id: String = "translator"
    override val name: String = "Bilingual Dictionary & Quick Translator"
    override val description: String = "Quick bilingual phrases and translations between English and Bengali."
    override val category: String = "Language"
    override val inputHint: String = "e.g. Hello, How are you?, Thank you, Good morning"

    private val phrases = mapOf(
        "hello" to "হ্যালো (Hyālō) / আসসালামু আলাইকুম (Assalamu Alaikum)",
        "how are you" to "আপনি কেমন আছেন? (Apni kemon achen?)",
        "thank you" to "ধন্যবাদ (Dhonnobad)",
        "good morning" to "শুভ সকাল (Shubho shokal)",
        "good night" to "শুভ রাত্রি (Shubho ratri)",
        "welcome" to "স্বাগতম (Shwagotom)",
        "goodbye" to "বিদায় (Biday)",
        "yes" to "হ্যাঁ (Hya)",
        "no" to "না (Na)",
        "please" to "দয়া করে (Doya kore)"
    )

    override suspend fun execute(input: String): ToolResult {
        val key = input.trim().lowercase().replace(Regex("[^a-z ]"), "")
        val match = phrases.entries.find { it.key.contains(key) || key.contains(it.key) }
        return if (match != null) {
            ToolResult(true, "English: ${match.key.replaceFirstChar { it.uppercase() }}\nBengali: ${match.value}")
        } else {
            ToolResult(true, "For complex sentences, Fast AI Chat directly translates using your selected AI model (Gemini, Claude, GPT-4o, Groq) with full idiomatic phrasing!")
        }
    }
}

class RegexExplainerTool : FastAiTool {
    override val id: String = "regex_explainer"
    override val name: String = "Regex Deconstructor"
    override val description: String = "Explains regex patterns and common tokens."
    override val category: String = "Code"
    override val inputHint: String = "e.g. ^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$"

    override suspend fun execute(input: String): ToolResult {
        val clean = input.trim()
        val explanations = mutableListOf<String>()
        if (clean.startsWith("^")) explanations.add("• '^': Asserts the start of the string.")
        if (clean.endsWith("$")) explanations.add("• '$': Asserts the end of the string.")
        if (clean.contains("\\d")) explanations.add("• '\\d': Matches any digit (0-9).")
        if (clean.contains("\\w")) explanations.add("• '\\w': Matches any word character (letters, digits, underscore).")
        if (clean.contains("\\s")) explanations.add("• '\\s': Matches any whitespace character.")
        if (clean.contains("+")) explanations.add("• '+': Matches 1 or more times.")
        if (clean.contains("*")) explanations.add("• '*': Matches 0 or more times.")
        if (clean.contains("?")) explanations.add("• '?': Matches 0 or 1 time (optional).")
        if (clean.contains("@")) explanations.add("• '@': Matches literal email '@' character.")

        val out = if (explanations.isNotEmpty()) {
            "Pattern: $clean\nTokens detected:\n" + explanations.joinToString("\n")
        } else {
            "Pattern: $clean\nRegular expression received. Ready for syntax validation."
        }
        return ToolResult(true, out)
    }
}

class CodeFormatterTool : FastAiTool {
    override val id: String = "json_validator"
    override val name: String = "JSON Formatter & Validator"
    override val description: String = "Validates JSON structure and beautifies indentation."
    override val category: String = "Code"
    override val inputHint: String = "Paste raw JSON here..."

    override suspend fun execute(input: String): ToolResult {
        return try {
            val json = com.google.gson.JsonParser.parseString(input)
            val pretty = com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(json)
            ToolResult(true, "Valid JSON (Beautified):\n$pretty")
        } catch (e: Exception) {
            ToolResult(false, "", "Invalid JSON syntax: ${e.message}")
        }
    }
}
