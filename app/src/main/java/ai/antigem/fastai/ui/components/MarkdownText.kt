package ai.antigem.fastai.ui.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import ai.antigem.fastai.ui.theme.BackgroundDark
import ai.antigem.fastai.ui.theme.CardBorder
import ai.antigem.fastai.ui.theme.NeonCyan
import ai.antigem.fastai.ui.theme.SurfaceVariantDark
import ai.antigem.fastai.ui.theme.TextPrimary
import ai.antigem.fastai.ui.theme.TextSecondary
import ai.antigem.fastai.ui.theme.ThemeState

/**
 * Self-contained Markdown renderer for chat replies (no external library).
 *
 * Supported blocks: headings (#..######), paragraphs, fenced code blocks
 * (``` / ~~~, with language label + Copy button), unordered/ordered lists
 * with indentation and task checkboxes, blockquotes, horizontal rules and
 * pipe tables. Supported inline styles: **bold**, *italic*, ***both***,
 * `code`, ~~strikethrough~~, [links](url), ![images](url) (shown as a
 * tappable label), <https://autolinks> and bare URLs.
 *
 * Streaming-safe: an unclosed fence renders the text received so far as a
 * code block, and unclosed emphasis/code/link markers are shown literally
 * instead of swallowing the rest of the message.
 */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = TextPrimary,
    fontSize: TextUnit = 15.sp,
    lineHeight: TextUnit = 22.sp,
    linkColor: Color? = null,
    codeBackground: Color? = null,
    onLinkClick: ((String) -> Unit)? = null
) {
    val isLight = ThemeState.isLight
    // NeonCyan is unreadable on the light palette, so links/inline code use
    // a deeper cyan there unless the caller overrides the colors.
    val effectiveLinkColor = linkColor ?: if (isLight) Color(0xFF0369A1) else NeonCyan
    val effectiveCodeBackground = codeBackground ?: SurfaceVariantDark
    val inlineCodeColor = if (isLight) Color(0xFF0F4C81) else NeonCyan
    val codeBlockBackground = if (isLight) SurfaceVariantDark else BackgroundDark

    val blocks = remember(text) { parseMarkdownBlocks(text) }

    Column(modifier = modifier) {
        blocks.forEachIndexed { index, block ->
            if (index > 0) {
                Spacer(modifier = Modifier.height(spacingBetween(blocks[index - 1], block).dp))
            }
            when (block) {
                is MarkdownBlock.Paragraph -> MarkdownInlineText(
                    text = block.text,
                    color = color,
                    fontSize = fontSize,
                    lineHeight = lineHeight,
                    linkColor = effectiveLinkColor,
                    codeColor = inlineCodeColor,
                    codeBackground = effectiveCodeBackground,
                    onLinkClick = onLinkClick
                )

                is MarkdownBlock.Heading -> {
                    val scale = if (fontSize.isSp) fontSize.value / 15f else 1f
                    val headingSize = when (block.level) {
                        1 -> 22f
                        2 -> 20f
                        3 -> 17.5f
                        4 -> 16f
                        5 -> 15f
                        else -> 14f
                    } * scale
                    MarkdownInlineText(
                        text = block.text,
                        color = if (block.level >= 6) TextSecondary else color,
                        fontSize = headingSize.sp,
                        lineHeight = (headingSize * 1.3f).sp,
                        fontWeight = FontWeight.Bold,
                        linkColor = effectiveLinkColor,
                        codeColor = inlineCodeColor,
                        codeBackground = effectiveCodeBackground,
                        onLinkClick = onLinkClick
                    )
                }

                is MarkdownBlock.CodeBlock -> MarkdownCodeBlock(
                    language = block.language,
                    code = block.code,
                    background = codeBlockBackground,
                    accentColor = effectiveLinkColor
                )

                is MarkdownBlock.ListItem -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = (block.indent * 18).dp)
                ) {
                    Text(
                        text = when (block.checked) {
                            true -> "☑"
                            false -> "☐"
                            null -> block.marker
                        },
                        color = effectiveLinkColor,
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                        fontWeight = if (block.ordered) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.width(if (block.ordered) 30.dp else 20.dp)
                    )
                    MarkdownInlineText(
                        text = block.text,
                        color = if (block.checked == true) TextSecondary else color,
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                        linkColor = effectiveLinkColor,
                        codeColor = inlineCodeColor,
                        codeBackground = effectiveCodeBackground,
                        onLinkClick = onLinkClick,
                        modifier = Modifier.weight(1f)
                    )
                }

                is MarkdownBlock.BlockQuote -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .background(
                                effectiveLinkColor.copy(alpha = 0.6f),
                                RoundedCornerShape(2.dp)
                            )
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    MarkdownText(
                        text = block.text,
                        color = TextSecondary,
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                        linkColor = effectiveLinkColor,
                        codeBackground = effectiveCodeBackground,
                        onLinkClick = onLinkClick,
                        modifier = Modifier.weight(1f)
                    )
                }

                MarkdownBlock.HorizontalRule -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .height(1.dp)
                        .background(CardBorder)
                )

                is MarkdownBlock.Table -> MarkdownTable(
                    headers = block.headers,
                    rows = block.rows,
                    color = color,
                    linkColor = effectiveLinkColor,
                    codeColor = inlineCodeColor,
                    codeBackground = effectiveCodeBackground,
                    onLinkClick = onLinkClick
                )
            }
        }
    }
}

private fun spacingBetween(previous: MarkdownBlock, current: MarkdownBlock): Int = when {
    previous is MarkdownBlock.ListItem && current is MarkdownBlock.ListItem -> 3
    current is MarkdownBlock.Heading -> 14
    previous is MarkdownBlock.Heading -> 6
    else -> 9
}

@Composable
private fun MarkdownInlineText(
    text: String,
    color: Color,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    linkColor: Color,
    codeColor: Color,
    codeBackground: Color,
    onLinkClick: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Normal
) {
    val annotated = remember(text, linkColor, codeColor, codeBackground) {
        buildInlineAnnotatedString(text, linkColor, codeColor, codeBackground)
    }
    val uriHandler = LocalUriHandler.current
    ClickableText(
        text = annotated,
        style = TextStyle(
            color = color,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = fontWeight
        ),
        modifier = modifier,
        onClick = { offset ->
            annotated.getStringAnnotations(URL_ANNOTATION_TAG, offset, offset)
                .firstOrNull()
                ?.let { annotation ->
                    if (onLinkClick != null) {
                        onLinkClick(annotation.item)
                    } else {
                        try {
                            uriHandler.openUri(annotation.item)
                        } catch (e: Exception) {
                            // No browser / bad URL: ignore the tap.
                        }
                    }
                }
        }
    )
}

@Composable
private fun MarkdownCodeBlock(
    language: String,
    code: String,
    background: Color,
    accentColor: Color
) {
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 2.dp)
        ) {
            Text(
                text = language.ifBlank { "code" },
                color = TextSecondary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "Copy",
                color = accentColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clickable {
                        clipboardManager.setText(AnnotatedString(code))
                        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        SelectionContainer {
            Text(
                text = code,
                color = TextPrimary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 12.dp)
            )
        }
    }
}

@Composable
private fun MarkdownTable(
    headers: List<String>,
    rows: List<List<String>>,
    color: Color,
    linkColor: Color,
    codeColor: Color,
    codeBackground: Color,
    onLinkClick: ((String) -> Unit)?
) {
    val columnCount = headers.size
    // Wide tables scroll horizontally with fixed-width cells; narrow ones
    // share the bubble width evenly.
    val fixedCellWidth = if (columnCount > 3) 130.dp else null
    val tableModifier = if (fixedCellWidth != null) {
        Modifier.horizontalScroll(rememberScrollState())
    } else {
        Modifier.fillMaxWidth()
    }
    Column(
        modifier = tableModifier
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, CardBorder, RoundedCornerShape(8.dp))
    ) {
        @Composable
        fun TableRow(cells: List<String>, isHeader: Boolean, rowIndex: Int) {
            Row(
                modifier = Modifier
                    .then(
                        if (fixedCellWidth != null) {
                            Modifier.width(fixedCellWidth * columnCount)
                        } else {
                            Modifier.fillMaxWidth()
                        }
                    )
                    .background(
                        when {
                            isHeader -> SurfaceVariantDark
                            rowIndex % 2 == 1 -> SurfaceVariantDark.copy(alpha = 0.35f)
                            else -> Color.Transparent
                        }
                    )
            ) {
                cells.forEach { cell ->
                    MarkdownInlineText(
                        text = cell,
                        color = color,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        fontWeight = if (isHeader) FontWeight.Bold else FontWeight.Normal,
                        linkColor = linkColor,
                        codeColor = codeColor,
                        codeBackground = codeBackground,
                        onLinkClick = onLinkClick,
                        modifier = (if (fixedCellWidth != null) {
                            Modifier.width(fixedCellWidth)
                        } else {
                            Modifier.weight(1f)
                        }).padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            }
        }

        TableRow(headers, isHeader = true, rowIndex = 0)
        rows.forEachIndexed { index, row ->
            Box(
                modifier = Modifier
                    .then(
                        if (fixedCellWidth != null) {
                            Modifier.width(fixedCellWidth * columnCount)
                        } else {
                            Modifier.fillMaxWidth()
                        }
                    )
                    .height(1.dp)
                    .background(CardBorder)
            )
            TableRow(row, isHeader = false, rowIndex = index)
        }
    }
}

// ---------------------------------------------------------------------------
// Block parser
// ---------------------------------------------------------------------------

internal sealed interface MarkdownBlock {
    data class Paragraph(val text: String) : MarkdownBlock
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
    data class ListItem(
        val ordered: Boolean,
        val marker: String,
        val indent: Int,
        val text: String,
        val checked: Boolean? = null
    ) : MarkdownBlock

    data class BlockQuote(val text: String) : MarkdownBlock
    data object HorizontalRule : MarkdownBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
}

private val HEADING_REGEX = Regex("""^ {0,3}(#{1,6})(?:[ \t]+(.*?))?[ \t]*$""")
private val HRULE_REGEX = Regex("""^ {0,3}([-*_])(?:[ \t]*\1){2,}[ \t]*$""")
private val LIST_ITEM_REGEX = Regex("""^([ \t]*)([-*+]|\d{1,3}[.)])[ \t]+(.*)$""")
private val TABLE_SEPARATOR_CELL_REGEX = Regex(""":?-+:?""")
private val CHECKBOX_REGEX = Regex("""^\[([ xX])\][ \t]+(.*)$""")

internal fun parseMarkdownBlocks(markdown: String): List<MarkdownBlock> {
    val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split("\n")
    val blocks = mutableListOf<MarkdownBlock>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        if (trimmed.isEmpty()) {
            i++
            continue
        }

        // Fenced code block. An unclosed fence (streaming) simply runs to
        // the end of the text received so far.
        val fence = fenceMarker(trimmed)
        if (fence != null) {
            val language = trimmed.drop(fence.length).trim()
                .substringBefore(' ').substringBefore('\t')
            val codeLines = mutableListOf<String>()
            var j = i + 1
            var closed = false
            while (j < lines.size) {
                val candidate = lines[j].trim()
                if (candidate.startsWith(fence) &&
                    candidate.drop(fence.length).all { it == fence[0] || it == ' ' || it == '\t' }
                ) {
                    closed = true
                    break
                }
                codeLines.add(lines[j])
                j++
            }
            blocks.add(
                MarkdownBlock.CodeBlock(
                    language = language,
                    code = codeLines.joinToString("\n").trimEnd('\n')
                )
            )
            i = if (closed) j + 1 else lines.size
            continue
        }

        val heading = HEADING_REGEX.matchEntire(line)
        if (heading != null) {
            val level = heading.groupValues[1].length
            val text = heading.groupValues[2]
                .replace(Regex("""[ \t]+#+[ \t]*$"""), "")
                .trim()
            blocks.add(MarkdownBlock.Heading(level, text))
            i++
            continue
        }

        if (HRULE_REGEX.matches(line)) {
            blocks.add(MarkdownBlock.HorizontalRule)
            i++
            continue
        }

        // Pipe table: header row + --- separator row + body rows.
        if (line.contains('|') && i + 1 < lines.size && isTableSeparator(lines[i + 1])) {
            val headers = splitTableRow(line)
            val separatorCells = splitTableRow(lines[i + 1])
            if (headers.isNotEmpty() && headers.size == separatorCells.size) {
                val rows = mutableListOf<List<String>>()
                var j = i + 2
                while (j < lines.size && lines[j].isNotBlank() && lines[j].contains('|')) {
                    val cells = splitTableRow(lines[j])
                    rows.add(
                        List(headers.size) { index -> cells.getOrElse(index) { "" } }
                    )
                    j++
                }
                blocks.add(MarkdownBlock.Table(headers, rows))
                i = j
                continue
            }
        }

        if (trimmed.startsWith(">")) {
            val quoteLines = mutableListOf<String>()
            var j = i
            while (j < lines.size && lines[j].trimStart().startsWith(">")) {
                quoteLines.add(lines[j].trimStart().removePrefix(">").removePrefix(" "))
                j++
            }
            blocks.add(MarkdownBlock.BlockQuote(quoteLines.joinToString("\n").trim()))
            i = j
            continue
        }

        val listItem = LIST_ITEM_REGEX.matchEntire(line)
        if (listItem != null) {
            val indentSpaces = listItem.groupValues[1].sumOf { if (it == '\t') 4 else 1 }
            val rawMarker = listItem.groupValues[2]
            val ordered = rawMarker[0].isDigit()
            var itemText = listItem.groupValues[3].trim()
            var checked: Boolean? = null
            val checkbox = CHECKBOX_REGEX.matchEntire(itemText)
            if (checkbox != null) {
                checked = checkbox.groupValues[1].lowercase() == "x"
                itemText = checkbox.groupValues[2].trim()
            }
            // Indented continuation lines belong to this item.
            var j = i + 1
            while (j < lines.size) {
                val next = lines[j]
                if (next.isBlank() || !next.startsWith("  ") && !next.startsWith("\t")) break
                if (startsNewBlock(lines, j)) break
                itemText += " " + next.trim()
                j++
            }
            blocks.add(
                MarkdownBlock.ListItem(
                    ordered = ordered,
                    marker = if (ordered) rawMarker.replace(')', '.') else "•",
                    indent = (indentSpaces / 2).coerceAtMost(4),
                    text = itemText,
                    checked = checked
                )
            )
            i = j
            continue
        }

        // Paragraph: consume until a blank line or another block starts.
        // Single line breaks are kept (chat replies use them meaningfully).
        val paragraphLines = mutableListOf(line.trim())
        var j = i + 1
        while (j < lines.size && lines[j].isNotBlank() && !startsNewBlock(lines, j)) {
            paragraphLines.add(lines[j].trim())
            j++
        }
        blocks.add(MarkdownBlock.Paragraph(paragraphLines.joinToString("\n")))
        i = j
    }
    return blocks
}

/** Returns the fence run ("```", "~~~", ...) if [trimmed] opens a fence. */
private fun fenceMarker(trimmed: String): String? {
    if (trimmed.length < 3) return null
    val markerChar = trimmed[0]
    if (markerChar != '`' && markerChar != '~') return null
    var count = 0
    while (count < trimmed.length && trimmed[count] == markerChar) count++
    if (count < 3) return null
    // A backtick fence's info string may not contain backticks; such a line
    // is inline code, not a fence.
    if (markerChar == '`' && trimmed.drop(count).contains('`')) return null
    return trimmed.take(count)
}

private fun startsNewBlock(lines: List<String>, index: Int): Boolean {
    val line = lines[index]
    val trimmed = line.trim()
    if (trimmed.isEmpty()) return true
    if (fenceMarker(trimmed) != null) return true
    if (HEADING_REGEX.matches(line)) return true
    if (HRULE_REGEX.matches(line)) return true
    if (trimmed.startsWith(">")) return true
    if (LIST_ITEM_REGEX.matches(line)) return true
    if (line.contains('|') && index + 1 < lines.size && isTableSeparator(lines[index + 1]) &&
        splitTableRow(line).size == splitTableRow(lines[index + 1]).size
    ) {
        return true
    }
    return false
}

private fun isTableSeparator(line: String): Boolean {
    val trimmed = line.trim()
    if (!trimmed.contains('-')) return false
    if (!trimmed.all { it == '|' || it == ':' || it == '-' || it == ' ' || it == '\t' }) {
        return false
    }
    val cells = splitTableRow(line)
    return cells.isNotEmpty() && cells.all { TABLE_SEPARATOR_CELL_REGEX.matches(it) }
}

private fun splitTableRow(line: String): List<String> {
    var trimmed = line.trim()
    if (trimmed.startsWith("|")) trimmed = trimmed.drop(1)
    if (trimmed.endsWith("|") && !trimmed.endsWith("\\|")) trimmed = trimmed.dropLast(1)
    val cells = mutableListOf<String>()
    val current = StringBuilder()
    var i = 0
    while (i < trimmed.length) {
        val c = trimmed[i]
        if (c == '\\' && i + 1 < trimmed.length && trimmed[i + 1] == '|') {
            current.append('|')
            i += 2
        } else if (c == '|') {
            cells.add(current.toString().trim())
            current.clear()
            i++
        } else {
            current.append(c)
            i++
        }
    }
    cells.add(current.toString().trim())
    return cells
}

// ---------------------------------------------------------------------------
// Inline parser
// ---------------------------------------------------------------------------

private const val URL_ANNOTATION_TAG = "URL"
private val LINKABLE_SCHEMES = setOf("http", "https", "mailto", "tel")

internal fun buildInlineAnnotatedString(
    text: String,
    linkColor: Color,
    codeColor: Color,
    codeBackground: Color
): AnnotatedString = buildAnnotatedString {
    appendInline(text, SpanStyle(), linkColor, codeColor, codeBackground)
}

private fun AnnotatedString.Builder.appendInline(
    text: String,
    inherited: SpanStyle,
    linkColor: Color,
    codeColor: Color,
    codeBackground: Color
) {
    val linkStyle = SpanStyle(
        color = linkColor,
        textDecoration = TextDecoration.Underline
    )
    var i = 0
    var literalStart = 0

    fun flushLiteral(end: Int) {
        if (end > literalStart) {
            withStyle(inherited) { append(text.substring(literalStart, end)) }
        }
    }

    // Emits styled inner content (parsed recursively) and advances past it.
    fun emitStyled(
        start: Int,
        endExclusive: Int,
        inner: String,
        extraStyle: SpanStyle
    ) {
        flushLiteral(start)
        appendInline(inner, inherited.merge(extraStyle), linkColor, codeColor, codeBackground)
        i = endExclusive
        literalStart = i
    }

    fun emitLink(start: Int, endExclusive: Int, label: String, url: String) {
        flushLiteral(start)
        val linkable = isLinkableUrl(url)
        if (linkable) pushStringAnnotation(URL_ANNOTATION_TAG, normalizeUrl(url))
        appendInline(label, inherited.merge(linkStyle), linkColor, codeColor, codeBackground)
        if (linkable) pop()
        i = endExclusive
        literalStart = i
    }

    while (i < text.length) {
        val c = text[i]
        val rest = text.substring(i)
        when {
            // Backslash escape of punctuation: \* \` \[ etc.
            c == '\\' && i + 1 < text.length && text[i + 1] in "\\`*_{}[]()#+-.!|~>" -> {
                flushLiteral(i)
                withStyle(inherited) { append(text[i + 1].toString()) }
                i += 2
                literalStart = i
            }

            // <br> from HTML-ish replies becomes a line break.
            c == '<' && (rest.startsWith("<br>", true) ||
                rest.startsWith("<br/>", true) || rest.startsWith("<br />", true)) -> {
                flushLiteral(i)
                withStyle(inherited) { append("\n") }
                i += when {
                    rest.startsWith("<br />", true) -> 6
                    rest.startsWith("<br/>", true) -> 5
                    else -> 4
                }
                literalStart = i
            }

            // Autolink <https://example.com>
            c == '<' && (rest.startsWith("<http://", true) ||
                rest.startsWith("<https://", true) || rest.startsWith("<mailto:", true)) -> {
                val close = text.indexOf('>', i)
                if (close > i + 1) {
                    val url = text.substring(i + 1, close).trim()
                    emitLink(i, close + 1, url, url)
                } else {
                    i++
                }
            }

            // Inline code `code` (run of backticks closed by the same run).
            c == '`' -> {
                var runLength = 0
                while (i + runLength < text.length && text[i + runLength] == '`') runLength++
                val delimiter = "`".repeat(runLength)
                val close = text.indexOf(delimiter, i + runLength)
                if (close >= 0) {
                    var content = text.substring(i + runLength, close).replace('\n', ' ')
                    if (content.length > 2 && content.startsWith(" ") &&
                        content.endsWith(" ") && content.isNotBlank()
                    ) {
                        content = content.substring(1, content.length - 1)
                    }
                    flushLiteral(i)
                    withStyle(
                        inherited.merge(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 0.92.em,
                                color = codeColor,
                                background = codeBackground
                            )
                        )
                    ) { append(content) }
                    i = close + runLength
                    literalStart = i
                } else {
                    // Unclosed (streaming): keep the backticks literal.
                    i += runLength
                }
            }

            // Image ![alt](url) — shown as a tappable label.
            c == '!' && i + 1 < text.length && text[i + 1] == '[' -> {
                val link = parseLinkTarget(text, i + 1)
                if (link != null) {
                    val label = link.first.ifBlank { "image" }
                    emitLink(i, link.third, "🖼 $label", link.second)
                } else {
                    i++
                }
            }

            // Link [text](url)
            c == '[' -> {
                val link = parseLinkTarget(text, i)
                if (link != null && link.first.isNotEmpty()) {
                    emitLink(i, link.third, link.first, link.second)
                } else {
                    i++
                }
            }

            // Bold-italic ***text*** / ___text___
            (rest.startsWith("***") || rest.startsWith("___")) &&
                isEmphasisBoundary(text, i, rest[0]) -> {
                val delimiter = rest.take(3)
                val close = text.indexOf(delimiter, i + 3)
                val inner = if (close > i + 3) text.substring(i + 3, close) else null
                if (inner != null && isValidEmphasisContent(inner)) {
                    emitStyled(
                        i, close + 3, inner,
                        SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)
                    )
                } else {
                    i += 3
                }
            }

            // Bold **text** / __text__
            (rest.startsWith("**") || rest.startsWith("__")) &&
                isEmphasisBoundary(text, i, rest[0]) -> {
                val delimiter = rest.take(2)
                val close = findBoldClose(text, i + 2, delimiter)
                val inner = if (close > i + 2) text.substring(i + 2, close) else null
                if (inner != null && isValidEmphasisContent(inner)) {
                    emitStyled(
                        i, close + 2, inner,
                        SpanStyle(fontWeight = FontWeight.Bold)
                    )
                } else {
                    // Unclosed (streaming): literal **, don't swallow the rest.
                    i += 2
                }
            }

            // Strikethrough ~~text~~
            rest.startsWith("~~") -> {
                val close = text.indexOf("~~", i + 2)
                val inner = if (close > i + 2) text.substring(i + 2, close) else null
                if (inner != null && isValidEmphasisContent(inner)) {
                    emitStyled(
                        i, close + 2, inner,
                        SpanStyle(textDecoration = TextDecoration.LineThrough)
                    )
                } else {
                    i += 2
                }
            }

            // Italic *text* / _text_
            (c == '*' || c == '_') && isEmphasisBoundary(text, i, c) -> {
                val close = findItalicClose(text, i + 1, c)
                val inner = if (close > i + 1) text.substring(i + 1, close) else null
                if (inner != null && isValidEmphasisContent(inner)) {
                    emitStyled(
                        i, close + 1, inner,
                        SpanStyle(fontStyle = FontStyle.Italic)
                    )
                } else {
                    i++
                }
            }

            // Bare URL https://… / www.…
            (rest.startsWith("https://", true) || rest.startsWith("http://", true) ||
                rest.startsWith("www.", true)) && isUrlBoundary(text, i) -> {
                var end = i
                while (end < text.length && !text[end].isWhitespace() &&
                    text[end] != '<' && text[end] != '>' && text[end] != '"'
                ) {
                    end++
                }
                val url = trimUrlTrailingPunctuation(text.substring(i, end))
                if (url.length > 4 && url.contains('.')) {
                    emitLink(i, i + url.length, url, url)
                } else {
                    i++
                }
            }

            else -> i++
        }
    }
    flushLiteral(text.length)
}

/**
 * Parses `[label](url "optional title")` starting at the `[` ([openBracket]).
 * Returns (label, url, index just past the closing paren), or null.
 */
private fun parseLinkTarget(text: String, openBracket: Int): Triple<String, String, Int>? {
    val closeBracket = text.indexOf(']', openBracket + 1)
    if (closeBracket < 0 || closeBracket + 1 >= text.length ||
        text[closeBracket + 1] != '('
    ) {
        return null
    }
    // Find the matching ')' allowing balanced parens inside the URL.
    var depth = 0
    var j = closeBracket + 1
    while (j < text.length) {
        when (text[j]) {
            '(' -> depth++
            ')' -> {
                depth--
                if (depth == 0) break
            }
            '\n' -> return null
        }
        j++
    }
    if (j >= text.length || depth != 0) return null
    val inside = text.substring(closeBracket + 2, j).trim()
    if (inside.isEmpty()) return null
    val url = if (inside.startsWith("<")) {
        val angleClose = inside.indexOf('>')
        if (angleClose < 0) return null
        inside.substring(1, angleClose)
    } else {
        inside.substringBefore(' ').substringBefore('\t').trim()
    }
    if (url.isEmpty()) return null
    val label = text.substring(openBracket + 1, closeBracket)
    return Triple(label, url, j + 1)
}

private fun isLinkableUrl(url: String): Boolean {
    if (url.startsWith("www.", true)) return true
    val scheme = url.substringBefore(':', "").lowercase()
    return scheme in LINKABLE_SCHEMES
}

private fun normalizeUrl(url: String): String =
    if (url.startsWith("www.", true)) "https://$url" else url

private fun trimUrlTrailingPunctuation(url: String): String {
    var result = url
    while (result.isNotEmpty()) {
        val last = result.last()
        val shouldTrim = when (last) {
            '.', ',', ';', ':', '!', '?', '*', '~', '\'', '।' -> true
            ')' -> result.count { it == ')' } > result.count { it == '(' }
            ']' -> result.count { it == ']' } > result.count { it == '[' }
            '}' -> result.count { it == '}' } > result.count { it == '{' }
            else -> false
        }
        if (!shouldTrim) break
        result = result.dropLast(1)
    }
    return result
}

/**
 * Underscore emphasis must sit on word boundaries so snake_case_names and
 * file_names stay literal. Asterisk emphasis has no such restriction.
 */
private fun isEmphasisBoundary(text: String, index: Int, marker: Char): Boolean {
    if (marker != '_') return true
    if (index == 0) return true
    val previous = text[index - 1]
    return !previous.isLetterOrDigit() && previous != '_'
}

private fun isUrlBoundary(text: String, index: Int): Boolean {
    if (index == 0) return true
    val previous = text[index - 1]
    return !previous.isLetterOrDigit() && previous != '/' && previous != '@'
}

private fun isValidEmphasisContent(inner: String): Boolean =
    inner.isNotBlank() && !inner.startsWith(" ") && !inner.endsWith(" ") &&
        !inner.contains("\n\n")

private fun findBoldClose(text: String, from: Int, delimiter: String): Int {
    var searchFrom = from
    while (true) {
        val close = text.indexOf(delimiter, searchFrom)
        if (close < 0) return -1
        // For __ the closing marker also needs a word boundary after it.
        if (delimiter[0] == '_') {
            val after = close + delimiter.length
            if (after < text.length &&
                (text[after].isLetterOrDigit() || text[after] == '_')
            ) {
                searchFrom = close + 1
                continue
            }
        }
        return close
    }
}

private fun findItalicClose(text: String, from: Int, marker: Char): Int {
    var j = from
    while (j < text.length) {
        if (text[j] == marker) {
            val partOfDouble = (j + 1 < text.length && text[j + 1] == marker) ||
                (j > from && text[j - 1] == marker)
            val boundaryOk = marker != '_' || j + 1 >= text.length ||
                (!text[j + 1].isLetterOrDigit() && text[j + 1] != '_')
            if (!partOfDouble && boundaryOk) return j
        }
        if (text[j] == '\n' && j + 1 < text.length && text[j + 1] == '\n') return -1
        j++
    }
    return -1
}
