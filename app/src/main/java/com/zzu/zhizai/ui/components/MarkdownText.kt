package com.zzu.zhizai.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal enum class TableAlignment {
    START,
    CENTER,
    END,
}

internal data class BulletItem(
    val text: String,
    val indentLevel: Int = 0,
    val checked: Boolean? = null,
)

internal data class OrderedItem(
    val number: Int,
    val text: String,
    val indentLevel: Int = 0,
)

internal sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class FencedCodeBlock(val language: String?, val code: String) : MarkdownBlock
    data class BlockQuote(val blocks: List<MarkdownBlock>) : MarkdownBlock
    data class BulletList(val items: List<BulletItem>) : MarkdownBlock
    data class OrderedList(val items: List<OrderedItem>) : MarkdownBlock
    data class Table(
        val headers: List<String>,
        val alignments: List<TableAlignment>,
        val rows: List<List<String>>,
    ) : MarkdownBlock

    data object ThematicBreak : MarkdownBlock
}

internal sealed interface InlineNode {
    data class Text(val value: String) : InlineNode
    data class Bold(val children: List<InlineNode>) : InlineNode
    data class Italic(val children: List<InlineNode>) : InlineNode
    data class BoldItalic(val children: List<InlineNode>) : InlineNode
    data class Strikethrough(val children: List<InlineNode>) : InlineNode
    data class Code(val code: String) : InlineNode
    data class Link(val labelChildren: List<InlineNode>, val url: String) : InlineNode
}

private val HeadingRegex = Regex("""^ {0,3}(#{1,6})\s+(.*)$""")
private val FenceOpenRegex = Regex("""^ {0,3}(`{3,}|~{3,})(.*)$""")
private val ThematicBreakRegex = Regex("""^ {0,3}(?:-\s*){3,}$|^ {0,3}(?:\*\s*){3,}$|^ {0,3}(?:_\s*){3,}$""")
private val BulletItemRegex = Regex("""^(\s*)([-*+•])\s+(.*)$""")
private val OrderedItemRegex = Regex("""^(\s*)(\d+)[.)]\s+(.*)$""")
private val TaskPrefixRegex = Regex("""^\[([ xX])]\s+(.*)$""")
private val TableSeparatorCellRegex = Regex("""^:?-{1,}:?$""")
private val BareUrlRegex = Regex("""https?://[^\s<>]+""")
private val TrailingUrlPunctuation = setOf('。', '，', '；', '：', '！', '？', '）', '】', '》', '、', '.', ',', ';', ':', '!', '?', ')', ']', '>')
private val EscapableChars = setOf('*', '_', '`', '~', '\\', '[', ']', '|')

internal fun parseMarkdownBlocks(raw: String): List<MarkdownBlock> {
    if (raw.isEmpty()) return emptyList()
    val lines = raw.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val blocks = mutableListOf<MarkdownBlock>()
    var i = 0

    while (i < lines.size) {
        val line = lines[i]
        if (line.isBlank()) {
            i++
            continue
        }

        val fenceMatch = FenceOpenRegex.matchEntire(line)
        if (fenceMatch != null) {
            val fenceToken = fenceMatch.groupValues[1]
            val fenceChar = fenceToken[0]
            val fenceLen = fenceToken.length
            val language = fenceMatch.groupValues[2].trim().takeIf { it.isNotEmpty() }
            val closingRegex = Regex("""^ {0,3}${Regex.escape(fenceChar.toString())}{$fenceLen,}\s*$""")
            val codeLines = mutableListOf<String>()
            i++
            while (i < lines.size && !closingRegex.matches(lines[i])) {
                codeLines += lines[i]
                i++
            }
            if (i < lines.size) i++
            blocks += MarkdownBlock.FencedCodeBlock(language = language, code = codeLines.joinToString("\n"))
            continue
        }

        val headingMatch = HeadingRegex.matchEntire(line)
        if (headingMatch != null) {
            val level = headingMatch.groupValues[1].length
            val content = headingMatch.groupValues[2]
                .replace(Regex("""\s+#+\s*$"""), "")
                .trim()
            blocks += MarkdownBlock.Heading(level = level, text = content)
            i++
            continue
        }

        if (ThematicBreakRegex.matches(line)) {
            blocks += MarkdownBlock.ThematicBreak
            i++
            continue
        }

        if (i + 1 < lines.size && line.contains('|') && isTableSeparatorLine(lines[i + 1])) {
            val headers = splitTableRow(line)
            val alignments = splitTableRow(lines[i + 1]).map { parseTableAlignment(it) }
            val columnCount = headers.size
            val normalizedAlignments = List(columnCount) { idx -> alignments.getOrElse(idx) { TableAlignment.START } }
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].isNotBlank() && lines[i].contains('|')) {
                val rawCells = splitTableRow(lines[i])
                rows += List(columnCount) { idx -> rawCells.getOrElse(idx) { "" } }
                i++
            }
            blocks += MarkdownBlock.Table(headers = headers, alignments = normalizedAlignments, rows = rows)
            continue
        }

        if (isBlockQuoteLine(line)) {
            val quoteLines = mutableListOf<String>()
            while (i < lines.size && isBlockQuoteLine(lines[i])) {
                quoteLines += stripBlockQuotePrefix(lines[i])
                i++
            }
            blocks += MarkdownBlock.BlockQuote(parseMarkdownBlocks(quoteLines.joinToString("\n")))
            continue
        }

        val bulletMatch = BulletItemRegex.matchEntire(line)
        if (bulletMatch != null) {
            val items = mutableListOf<BulletItem>()
            while (i < lines.size) {
                val m = BulletItemRegex.matchEntire(lines[i]) ?: break
                val indentLevel = (m.groupValues[1].length / 2).coerceAtMost(4)
                val rawItemText = m.groupValues[3]
                val taskMatch = TaskPrefixRegex.matchEntire(rawItemText)
                if (taskMatch != null) {
                    val checked = taskMatch.groupValues[1].equals("x", ignoreCase = true)
                    items += BulletItem(text = taskMatch.groupValues[2], indentLevel = indentLevel, checked = checked)
                } else {
                    items += BulletItem(text = rawItemText, indentLevel = indentLevel, checked = null)
                }
                i++
            }
            blocks += MarkdownBlock.BulletList(items)
            continue
        }

        val orderedMatch = OrderedItemRegex.matchEntire(line)
        if (orderedMatch != null) {
            val items = mutableListOf<OrderedItem>()
            while (i < lines.size) {
                val m = OrderedItemRegex.matchEntire(lines[i]) ?: break
                val indentLevel = (m.groupValues[1].length / 2).coerceAtMost(4)
                val number = m.groupValues[2].toIntOrNull() ?: (items.size + 1)
                items += OrderedItem(number = number, text = m.groupValues[3], indentLevel = indentLevel)
                i++
            }
            blocks += MarkdownBlock.OrderedList(items)
            continue
        }

        val paragraphLines = mutableListOf<String>()
        while (i < lines.size && lines[i].isNotBlank()) {
            if (paragraphLines.isNotEmpty() && isStartOfSpecialBlock(lines, i)) {
                break
            }
            paragraphLines += lines[i]
            i++
        }
        blocks += MarkdownBlock.Paragraph(paragraphLines.joinToString("\n"))
    }

    return blocks
}

private fun isStartOfSpecialBlock(lines: List<String>, index: Int): Boolean {
    val line = lines[index]
    return FenceOpenRegex.matches(line) ||
        HeadingRegex.matches(line) ||
        ThematicBreakRegex.matches(line) ||
        isBlockQuoteLine(line) ||
        BulletItemRegex.matches(line) ||
        OrderedItemRegex.matches(line) ||
        (index + 1 < lines.size && line.contains('|') && isTableSeparatorLine(lines[index + 1]))
}

private fun isBlockQuoteLine(line: String): Boolean = Regex("""^ {0,3}>.*""").matches(line)

private fun stripBlockQuotePrefix(line: String): String {
    val afterIndent = line.replaceFirst(Regex("""^ {0,3}>"""), "")
    return if (afterIndent.startsWith(' ')) afterIndent.substring(1) else afterIndent
}

private fun isTableSeparatorLine(line: String): Boolean {
    if (!line.contains('|') && !line.contains('-')) return false
    val cells = splitTableRow(line)
    if (cells.isEmpty()) return false
    return cells.all { TableSeparatorCellRegex.matches(it) }
}

private fun parseTableAlignment(cell: String): TableAlignment {
    val t = cell.trim()
    val left = t.startsWith(':')
    val right = t.endsWith(':')
    return when {
        left && right -> TableAlignment.CENTER
        right -> TableAlignment.END
        else -> TableAlignment.START
    }
}

internal fun splitTableRow(line: String): List<String> {
    var trimmed = line.trim()
    if (trimmed.startsWith('|')) {
        trimmed = trimmed.substring(1)
    }
    if (trimmed.endsWith('|') && !isEscapedAt(trimmed, trimmed.lastIndex)) {
        trimmed = trimmed.substring(0, trimmed.lastIndex)
    }

    val cells = mutableListOf<String>()
    val current = StringBuilder()
    var idx = 0
    while (idx < trimmed.length) {
        val ch = trimmed[idx]
        if (ch == '\\' && idx + 1 < trimmed.length && trimmed[idx + 1] == '|') {
            current.append('|')
            idx += 2
        } else if (ch == '|') {
            cells += current.toString().trim()
            current.setLength(0)
            idx++
        } else {
            current.append(ch)
            idx++
        }
    }
    cells += current.toString().trim()
    return cells
}

private fun isEscapedAt(text: String, index: Int): Boolean {
    var backslashes = 0
    var p = index - 1
    while (p >= 0 && text[p] == '\\') {
        backslashes++
        p--
    }
    return backslashes % 2 == 1
}

private fun isAsciiAlphaNum(ch: Char): Boolean = ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9'

private fun canOpenUnderscore(text: String, start: Int): Boolean {
    return start == 0 || !isAsciiAlphaNum(text[start - 1])
}

private fun canCloseUnderscore(text: String, endExclusive: Int): Boolean {
    return endExclusive >= text.length || !isAsciiAlphaNum(text[endExclusive])
}

private fun findClosingDelimiter(
    text: String,
    delimiter: String,
    fromIndex: Int,
    checkWordBoundary: Boolean,
): Int {
    val len = delimiter.length
    var idx = fromIndex
    while (idx <= text.length - len) {
        if (text[idx] == '\\' && idx + 1 < text.length) {
            idx += 2
            continue
        }
        if (text[idx] == '`') {
            var tickCount = 0
            while (idx + tickCount < text.length && text[idx + tickCount] == '`') tickCount++
            val closing = findClosingBackticks(text, tickCount, idx + tickCount)
            if (closing != -1) {
                idx = closing + tickCount
                continue
            }
            idx += tickCount
            continue
        }
        if (text.startsWith(delimiter, idx)) {
            val endExclusive = idx + len
            val precededBySpace = idx > fromIndex && text[idx - 1].isWhitespace()
            val boundaryOk = !checkWordBoundary || canCloseUnderscore(text, endExclusive)
            if (!precededBySpace && boundaryOk && idx > fromIndex) {
                return idx
            }
        }
        idx++
    }
    return -1
}

private fun findClosingBackticks(text: String, count: Int, fromIndex: Int): Int {
    var idx = fromIndex
    while (idx < text.length) {
        if (text[idx] == '`') {
            var run = 0
            while (idx + run < text.length && text[idx + run] == '`') run++
            if (run == count) return idx
            idx += run
        } else {
            idx++
        }
    }
    return -1
}

private fun findLinkCloseBracket(text: String, openBracketIndex: Int): Int {
    var depth = 0
    var idx = openBracketIndex
    while (idx < text.length) {
        val ch = text[idx]
        if (ch == '\\' && idx + 1 < text.length) {
            idx += 2
            continue
        }
        if (ch == '`') {
            var run = 0
            while (idx + run < text.length && text[idx + run] == '`') run++
            val closing = findClosingBackticks(text, run, idx + run)
            idx = if (closing != -1) closing + run else idx + run
            continue
        }
        if (ch == '[') depth++
        if (ch == ']') {
            depth--
            if (depth == 0) return idx
        }
        idx++
    }
    return -1
}

private fun findLinkCloseParen(text: String, openParenIndex: Int): Int {
    var depth = 0
    var idx = openParenIndex
    while (idx < text.length) {
        val ch = text[idx]
        if (ch == '\\' && idx + 1 < text.length) {
            idx += 2
            continue
        }
        if (ch == '(') depth++
        if (ch == ')') {
            depth--
            if (depth == 0) return idx
        }
        idx++
    }
    return -1
}

private fun MutableList<InlineNode>.appendText(value: String) {
    if (value.isEmpty()) return
    val last = lastOrNull()
    if (last is InlineNode.Text) {
        this[lastIndex] = InlineNode.Text(last.value + value)
    } else {
        add(InlineNode.Text(value))
    }
}

internal fun parseInlineMarkdown(text: String): List<InlineNode> {
    if (text.isEmpty()) return emptyList()
    val result = mutableListOf<InlineNode>()
    var i = 0

    while (i < text.length) {
        val ch = text[i]

        // 1. Backslash escapes
        if (ch == '\\' && i + 1 < text.length && text[i + 1] in EscapableChars) {
            result.appendText(text[i + 1].toString())
            i += 2
            continue
        }

        // 2. Inline code spans
        if (ch == '`') {
            var tickCount = 0
            while (i + tickCount < text.length && text[i + tickCount] == '`') tickCount++
            val closeIdx = findClosingBackticks(text, tickCount, i + tickCount)
            if (closeIdx != -1) {
                var code = text.substring(i + tickCount, closeIdx)
                if (code.length >= 2 && code.startsWith(' ') && code.endsWith(' ') && code.any { it != ' ' }) {
                    code = code.substring(1, code.length - 1)
                }
                result += InlineNode.Code(code)
                i = closeIdx + tickCount
                continue
            }
            result.appendText(text.substring(i, i + tickCount))
            i += tickCount
            continue
        }

        // 3. Inline links [label](url)
        if (ch == '[') {
            val closeBracket = findLinkCloseBracket(text, i)
            if (closeBracket != -1 && closeBracket + 1 < text.length && text[closeBracket + 1] == '(') {
                val closeParen = findLinkCloseParen(text, closeBracket + 1)
                if (closeParen != -1) {
                    val label = text.substring(i + 1, closeBracket)
                    val url = text.substring(closeBracket + 2, closeParen).trim()
                    if (url.isNotEmpty()) {
                        result += InlineNode.Link(labelChildren = parseInlineMarkdown(label), url = url)
                        i = closeParen + 1
                        continue
                    }
                }
            }
        }

        // 4. Bare URLs
        if (ch == 'h' && (text.startsWith("https://", i) || text.startsWith("http://", i))) {
            val match = BareUrlRegex.matchAt(text, i)
            if (match != null) {
                var url = match.value
                while (url.isNotEmpty() && url.last() in TrailingUrlPunctuation) {
                    if (url.last() == ')' && url.count { it == '(' } >= url.count { it == ')' }) {
                        break
                    }
                    url = url.dropLast(1)
                }
                if (url.isNotEmpty()) {
                    result += InlineNode.Link(labelChildren = listOf(InlineNode.Text(url)), url = url)
                    i += url.length
                    continue
                }
            }
        }

        // 5. Bold + Italic (*** / ___)
        if (text.startsWith("***", i) || (text.startsWith("___", i) && canOpenUnderscore(text, i))) {
            val delim = text.substring(i, i + 3)
            val isUnderscore = delim[0] == '_'
            val close = findClosingDelimiter(text, delim, i + 3, checkWordBoundary = isUnderscore)
            if (close != -1) {
                val inner = text.substring(i + 3, close)
                if (inner.isNotBlank() && !inner[0].isWhitespace()) {
                    result += InlineNode.BoldItalic(parseInlineMarkdown(inner))
                    i = close + 3
                    continue
                }
            }
        }

        // 6. Bold (** / __)
        if (text.startsWith("**", i) || (text.startsWith("__", i) && canOpenUnderscore(text, i))) {
            val delim = text.substring(i, i + 2)
            val isUnderscore = delim[0] == '_'
            val close = findClosingDelimiter(text, delim, i + 2, checkWordBoundary = isUnderscore)
            if (close != -1) {
                val inner = text.substring(i + 2, close)
                if (inner.isNotBlank() && !inner[0].isWhitespace()) {
                    result += InlineNode.Bold(parseInlineMarkdown(inner))
                    i = close + 2
                    continue
                }
            }
        }

        // 7. Strikethrough (~~)
        if (text.startsWith("~~", i)) {
            val close = findClosingDelimiter(text, "~~", i + 2, checkWordBoundary = false)
            if (close != -1) {
                val inner = text.substring(i + 2, close)
                if (inner.isNotBlank() && !inner[0].isWhitespace()) {
                    result += InlineNode.Strikethrough(parseInlineMarkdown(inner))
                    i = close + 2
                    continue
                }
            }
        }

        // 8. Italic (* / _)
        if (ch == '*' || (ch == '_' && canOpenUnderscore(text, i))) {
            val delim = ch.toString()
            val isUnderscore = ch == '_'
            val close = findClosingDelimiter(text, delim, i + 1, checkWordBoundary = isUnderscore)
            if (close != -1) {
                val inner = text.substring(i + 1, close)
                if (inner.isNotBlank() && !inner[0].isWhitespace()) {
                    result += InlineNode.Italic(parseInlineMarkdown(inner))
                    i = close + 1
                    continue
                }
            }
        }

        result.appendText(ch.toString())
        i++
    }

    return result
}

private fun isSafeLinkUrl(url: String): Boolean {
    val lower = url.trim().lowercase()
    return lower.startsWith("https://") || lower.startsWith("http://") || lower.startsWith("mailto:")
}

private fun buildInlineAnnotatedString(
    text: String,
    scheme: ColorScheme,
    baseFontSize: TextUnit,
): AnnotatedString {
    val nodes = parseInlineMarkdown(text)
    val linkStyle = SpanStyle(
        color = scheme.primary,
        textDecoration = TextDecoration.Underline,
    )
    val codeStyle = SpanStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = baseFontSize * 0.9f,
        background = scheme.surfaceContainerHighest.copy(alpha = 0.85f),
    )

    return buildAnnotatedString {
        fun appendNodes(items: List<InlineNode>) {
            items.forEach { node ->
                when (node) {
                    is InlineNode.Text -> append(node.value)
                    is InlineNode.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        appendNodes(node.children)
                    }
                    is InlineNode.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        appendNodes(node.children)
                    }
                    is InlineNode.BoldItalic -> withStyle(
                        SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic),
                    ) {
                        appendNodes(node.children)
                    }
                    is InlineNode.Strikethrough -> withStyle(
                        SpanStyle(textDecoration = TextDecoration.LineThrough),
                    ) {
                        appendNodes(node.children)
                    }
                    is InlineNode.Code -> withStyle(codeStyle) {
                        append(node.code)
                    }
                    is InlineNode.Link -> {
                        if (isSafeLinkUrl(node.url)) {
                            withLink(
                                LinkAnnotation.Url(
                                    url = node.url.trim(),
                                    styles = TextLinkStyles(style = linkStyle),
                                ),
                            ) {
                                appendNodes(node.labelChildren)
                            }
                        } else {
                            withStyle(linkStyle) {
                                appendNodes(node.labelChildren)
                            }
                        }
                    }
                }
            }
        }
        appendNodes(nodes)
    }
}

private fun estimateDisplayWidthUnits(text: String): Int {
    var units = 0
    for (ch in text) {
        units += if (ch.code > 0x7F) 2 else 1
    }
    return units
}

private fun computeTableColumnWidths(table: MarkdownBlock.Table): List<Dp> {
    val colCount = table.headers.size
    return List(colCount) { col ->
        var maxUnits = estimateDisplayWidthUnits(table.headers[col])
        table.rows.forEach { row ->
            val u = estimateDisplayWidthUnits(row.getOrElse(col) { "" })
            if (u > maxUnits) maxUnits = u
        }
        val rawDp = maxUnits * 7.5f + 22f
        rawDp.coerceIn(64f, 180f).dp
    }
}

@Composable
fun MarkdownText(
    markdown: String,
    color: Color,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 13.5.sp,
    lineHeight: TextUnit = 20.sp,
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val scheme = MaterialTheme.colorScheme

    SelectionContainer(modifier = modifier) {
        MarkdownBlocksColumn(
            blocks = blocks,
            color = color,
            scheme = scheme,
            fontSize = fontSize,
            lineHeight = lineHeight,
        )
    }
}

@Composable
private fun MarkdownBlocksColumn(
    blocks: List<MarkdownBlock>,
    color: Color,
    scheme: ColorScheme,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        blocks.forEachIndexed { index, block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val (size, weight, topPad) = when (block.level) {
                        1 -> Triple(16.5.sp, FontWeight.Bold, if (index == 0) 0.dp else 4.dp)
                        2 -> Triple(15.sp, FontWeight.Bold, if (index == 0) 0.dp else 3.dp)
                        3 -> Triple(14.sp, FontWeight.SemiBold, if (index == 0) 0.dp else 2.dp)
                        else -> Triple(fontSize, FontWeight.SemiBold, if (index == 0) 0.dp else 1.dp)
                    }
                    val annotated = remember(block.text, scheme, size) {
                        buildInlineAnnotatedString(block.text, scheme, size)
                    }
                    Text(
                        text = annotated,
                        color = color,
                        fontSize = size,
                        fontWeight = weight,
                        lineHeight = size * 1.38f,
                        modifier = Modifier.padding(top = topPad),
                    )
                }

                is MarkdownBlock.Paragraph -> {
                    val annotated = remember(block.text, scheme, fontSize) {
                        buildInlineAnnotatedString(block.text, scheme, fontSize)
                    }
                    Text(
                        text = annotated,
                        color = color,
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                    )
                }

                is MarkdownBlock.FencedCodeBlock -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = scheme.surfaceContainerHighest.copy(alpha = 0.72f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            if (!block.language.isNullOrBlank()) {
                                Text(
                                    text = block.language,
                                    color = scheme.onSurfaceVariant,
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(bottom = 4.dp),
                                )
                            }
                            Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                Text(
                                    text = block.code,
                                    color = color,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }
                    }
                }

                is MarkdownBlock.BlockQuote -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = scheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .background(scheme.primary.copy(alpha = 0.65f)),
                            )
                            MarkdownBlocksColumn(
                                blocks = block.blocks,
                                color = color.copy(alpha = 0.90f),
                                scheme = scheme,
                                fontSize = fontSize,
                                lineHeight = lineHeight,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            )
                        }
                    }
                }

                is MarkdownBlock.BulletList -> {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        block.items.forEach { item ->
                            val marker = when (item.checked) {
                                true -> "☑"
                                false -> "☐"
                                null -> if (item.indentLevel % 2 == 0) "•" else "◦"
                            }
                            val annotated = remember(item.text, scheme, fontSize) {
                                buildInlineAnnotatedString(item.text, scheme, fontSize)
                            }
                            Row(
                                modifier = Modifier.padding(start = (item.indentLevel * 14).dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Text(
                                    text = marker,
                                    color = if (item.checked == true) scheme.primary else color,
                                    fontSize = fontSize,
                                    lineHeight = lineHeight,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.width(16.dp),
                                )
                                Text(
                                    text = annotated,
                                    color = color,
                                    fontSize = fontSize,
                                    lineHeight = lineHeight,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                        }
                    }
                }

                is MarkdownBlock.OrderedList -> {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        block.items.forEach { item ->
                            val annotated = remember(item.text, scheme, fontSize) {
                                buildInlineAnnotatedString(item.text, scheme, fontSize)
                            }
                            Row(
                                modifier = Modifier.padding(start = (item.indentLevel * 14).dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Text(
                                    text = "${item.number}.",
                                    color = color,
                                    fontSize = fontSize,
                                    lineHeight = lineHeight,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(end = 5.dp),
                                )
                                Text(
                                    text = annotated,
                                    color = color,
                                    fontSize = fontSize,
                                    lineHeight = lineHeight,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                        }
                    }
                }

                is MarkdownBlock.Table -> {
                    val colWidths = remember(block) { computeTableColumnWidths(block) }
                    val tableFontSize = 12.sp
                    val tableLineHeight = 16.5.sp
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = scheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            Column {
                                Row(
                                    modifier = Modifier
                                        .background(scheme.surfaceContainerHigh.copy(alpha = 0.75f))
                                        .padding(vertical = 6.dp),
                                ) {
                                    block.headers.forEachIndexed { col, header ->
                                        val align = block.alignments.getOrElse(col) { TableAlignment.START }.toTextAlign()
                                        val annotated = remember(header, scheme, tableFontSize) {
                                            buildInlineAnnotatedString(header, scheme, tableFontSize)
                                        }
                                        Text(
                                            text = annotated,
                                            color = color,
                                            fontSize = tableFontSize,
                                            lineHeight = tableLineHeight,
                                            fontWeight = FontWeight.Bold,
                                            textAlign = align,
                                            modifier = Modifier
                                                .width(colWidths[col])
                                                .padding(horizontal = 8.dp),
                                        )
                                    }
                                }
                                block.rows.forEach { row ->
                                    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.45f))
                                    Row(modifier = Modifier.padding(vertical = 6.dp)) {
                                        block.headers.indices.forEach { col ->
                                            val cellText = row.getOrElse(col) { "" }
                                            val align = block.alignments.getOrElse(col) { TableAlignment.START }.toTextAlign()
                                            val annotated = remember(cellText, scheme, tableFontSize) {
                                                buildInlineAnnotatedString(cellText, scheme, tableFontSize)
                                            }
                                            Text(
                                                text = annotated,
                                                color = color,
                                                fontSize = tableFontSize,
                                                lineHeight = tableLineHeight,
                                                textAlign = align,
                                                modifier = Modifier
                                                    .width(colWidths[col])
                                                    .padding(horizontal = 8.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                MarkdownBlock.ThematicBreak -> {
                    Spacer(Modifier.height(2.dp))
                    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
                    Spacer(Modifier.height(2.dp))
                }
            }
        }
    }
}

private fun TableAlignment.toTextAlign(): TextAlign = when (this) {
    TableAlignment.START -> TextAlign.Start
    TableAlignment.CENTER -> TextAlign.Center
    TableAlignment.END -> TextAlign.End
}
