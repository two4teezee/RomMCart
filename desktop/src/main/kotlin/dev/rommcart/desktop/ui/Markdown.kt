package dev.rommcart.desktop.ui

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.rommcart.desktop.theme.LocalRomMCartColors
import dev.rommcart.desktop.theme.Tokens

/**
 * A deliberately small CommonMark subset, sized to what the note editor's toolbar can produce:
 * headings, emphasis, strikethrough, inline code, fenced code, blockquotes, bullet/ordered/task lists,
 * links, and horizontal rules. Underline and sub/superscript have no markdown syntax, so they use the
 * `<u>`/`<sub>`/`<sup>` HTML spelling that most markdown editors emit and round-trip.
 *
 * Tables and images are recognised but deliberately rendered as readable fallbacks (a monospace grid
 * and a link) rather than a real table layout or a fetched image.
 */
internal sealed interface MdBlock

internal data class MdHeading(val level: Int, val text: String) : MdBlock

internal data class MdParagraph(val text: String) : MdBlock

internal data class MdCodeBlock(val code: String) : MdBlock

internal data class MdQuote(val text: String) : MdBlock

internal data class MdListEntry(val text: String, val checked: Boolean?, val marker: String)

internal data class MdList(val entries: List<MdListEntry>) : MdBlock

internal data class MdTable(val rows: List<List<String>>) : MdBlock

internal data object MdRule : MdBlock

private val BULLET = Regex("^\\s*[-*+]\\s+(.*)$")
private val ORDERED = Regex("^\\s*(\\d+)[.)]\\s+(.*)$")
private val TASK = Regex("^\\[([ xX])]\\s+(.*)$")
private val RULE = Regex("^\\s*([-*_])\\s*\\1\\s*\\1[-*_\\s]*$")

/** Splits [src] into renderable blocks. Unparsed text always survives as a paragraph. */
internal fun parseMarkdown(src: String): List<MdBlock> {
    val lines = src.replace("\r\n", "\n").split('\n')
    val blocks = mutableListOf<MdBlock>()
    val paragraph = mutableListOf<String>()

    fun flushParagraph() {
        if (paragraph.isNotEmpty()) {
            blocks += MdParagraph(paragraph.joinToString("\n"))
            paragraph.clear()
        }
    }

    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        when {
            trimmed.startsWith("```") -> {
                flushParagraph()
                val code = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    code += lines[i]; i++
                }
                i++ // closing fence (or end of input)
                blocks += MdCodeBlock(code.joinToString("\n"))
                continue
            }

            trimmed.isEmpty() -> flushParagraph()

            RULE.matches(trimmed) -> { flushParagraph(); blocks += MdRule }

            trimmed.startsWith("#") -> {
                val level = trimmed.takeWhile { it == '#' }.length
                if (level in 1..6 && trimmed.length > level && trimmed[level] == ' ') {
                    flushParagraph()
                    blocks += MdHeading(level, trimmed.drop(level).trim())
                } else {
                    paragraph += line
                }
            }

            trimmed.startsWith(">") -> {
                flushParagraph()
                val quoted = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    quoted += lines[i].trim().removePrefix(">").removePrefix(" "); i++
                }
                blocks += MdQuote(quoted.joinToString("\n"))
                continue
            }

            // A table needs a header row plus the |---|---| separator underneath it.
            trimmed.startsWith("|") && i + 1 < lines.size && lines[i + 1].trim().matches(Regex("^\\|[\\s:|-]+\\|$")) -> {
                flushParagraph()
                val rows = mutableListOf<List<String>>()
                rows += splitTableRow(trimmed)
                i += 2 // header + separator
                while (i < lines.size && lines[i].trim().startsWith("|")) {
                    rows += splitTableRow(lines[i].trim()); i++
                }
                blocks += MdTable(rows)
                continue
            }

            BULLET.matches(line) || ORDERED.matches(line) -> {
                flushParagraph()
                val entries = mutableListOf<MdListEntry>()
                while (i < lines.size) {
                    val cur = lines[i]
                    val bullet = BULLET.matchEntire(cur)
                    val ordered = ORDERED.matchEntire(cur)
                    val body: String
                    val marker: String
                    when {
                        bullet != null -> { body = bullet.groupValues[1]; marker = "•" }
                        ordered != null -> { body = ordered.groupValues[2]; marker = "${ordered.groupValues[1]}." }
                        else -> break
                    }
                    val task = TASK.matchEntire(body)
                    entries += if (task != null) {
                        MdListEntry(task.groupValues[2], task.groupValues[1].lowercase() == "x", marker)
                    } else {
                        MdListEntry(body, null, marker)
                    }
                    i++
                }
                blocks += MdList(entries)
                continue
            }

            else -> paragraph += line
        }
        i++
    }
    flushParagraph()
    return blocks
}

private fun splitTableRow(line: String): List<String> =
    line.trim().removePrefix("|").removeSuffix("|").split('|').map { it.trim() }

/** Renders [markdown] as a column of blocks. [onOpenLink] receives a link's target when clicked. */
@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = Tokens.FontSm,
    color: Color? = null,
    onOpenLink: (String) -> Unit = {},
) {
    val colors = LocalRomMCartColors.current
    val body = color ?: colors.onMuted
    val blocks = remember(markdown) { parseMarkdown(markdown) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdHeading -> Text(
                    inlineAnnotated(block.text, colors.primary, onOpenLink),
                    color = colors.onBase,
                    fontSize = when (block.level) {
                        1 -> Tokens.FontXl
                        2 -> Tokens.FontLg
                        else -> Tokens.FontMd
                    },
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 2.dp),
                )

                is MdParagraph -> Text(inlineAnnotated(block.text, colors.primary, onOpenLink), color = body, fontSize = fontSize)

                is MdCodeBlock -> Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.RadiusSm)).background(colors.surface)
                        .padding(10.dp),
                ) {
                    Text(
                        block.code,
                        color = body,
                        fontSize = fontSize,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    )
                }

                // IntrinsicSize.Min lets the accent bar match the quoted text's height.
                is MdQuote -> Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    Box(Modifier.width(3.dp).fillMaxHeight().background(colors.primary.copy(alpha = 0.6f)))
                    Spacer(Modifier.width(10.dp))
                    Text(inlineAnnotated(block.text, colors.primary, onOpenLink), color = colors.onFaint, fontSize = fontSize)
                }

                is MdList -> Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    block.entries.forEach { entry ->
                        Row(verticalAlignment = Alignment.Top) {
                            when (entry.checked) {
                                null -> Text(
                                    entry.marker,
                                    color = colors.onFaint,
                                    fontSize = fontSize,
                                    modifier = Modifier.width(22.dp),
                                )
                                else -> Icon(
                                    if (entry.checked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                                    contentDescription = if (entry.checked) "Done" else "Not done",
                                    tint = if (entry.checked) colors.primary else colors.onFaint,
                                    modifier = Modifier.size(16.dp).padding(end = 6.dp),
                                )
                            }
                            Text(
                                inlineAnnotated(entry.text, colors.primary, onOpenLink),
                                color = body,
                                fontSize = fontSize,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                // Fallback rendering: a monospace grid keeps columns legible without a table layout.
                is MdTable -> Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.RadiusSm)).background(colors.surface).padding(10.dp),
                ) {
                    Column(Modifier.horizontalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val widths = (0 until (block.rows.maxOfOrNull { it.size } ?: 0)).map { col ->
                            block.rows.maxOfOrNull { it.getOrNull(col)?.length ?: 0 } ?: 0
                        }
                        block.rows.forEachIndexed { rowIndex, row ->
                            Text(
                                row.mapIndexed { col, cell -> cell.padEnd(widths.getOrElse(col) { 0 }) }.joinToString("   "),
                                color = if (rowIndex == 0) colors.onBase else body,
                                fontSize = fontSize,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (rowIndex == 0) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }

                MdRule -> Box(Modifier.fillMaxWidth().height(1.dp).background(colors.onFaint.copy(alpha = 0.3f)))
            }
        }
    }
}

/** Parses inline spans (emphasis, code, links, sub/superscript) into a styled string. */
internal fun inlineAnnotated(text: String, accent: Color, onOpenLink: (String) -> Unit): AnnotatedString =
    buildAnnotatedString { appendInline(text, accent, onOpenLink) }

private fun AnnotatedString.Builder.appendInline(text: String, accent: Color, onOpenLink: (String) -> Unit) {
    var i = 0
    while (i < text.length) {
        // Inline code wins over everything else, so markers inside it stay literal.
        if (text[i] == '`') {
            val end = text.indexOf('`', i + 1)
            if (end > i) {
                withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = accent.copy(alpha = 0.12f))) {
                    append(text.substring(i + 1, end))
                }
                i = end + 1
                continue
            }
        }

        // Images degrade to a labelled link rather than fetching anything.
        val image = matchLink(text, i, prefix = "![")
        if (image != null) {
            appendLink(if (image.label.isBlank()) image.target else "🖼 ${image.label}", image.target, accent, onOpenLink)
            i = image.end
            continue
        }
        val link = matchLink(text, i, prefix = "[")
        if (link != null) {
            appendLink(link.label.ifBlank { link.target }, link.target, accent, onOpenLink)
            i = link.end
            continue
        }

        val delimited = matchDelimited(text, i)
        if (delimited != null) {
            withStyle(delimited.style) { appendInline(delimited.inner, accent, onOpenLink) }
            i = delimited.end
            continue
        }

        append(text[i])
        i++
    }
}

private class LinkMatch(val label: String, val target: String, val end: Int)

/** Matches `[label](target)` (or `![label](target)` for images) starting at [start]. */
private fun matchLink(text: String, start: Int, prefix: String): LinkMatch? {
    if (!text.startsWith(prefix, start)) return null
    val labelStart = start + prefix.length
    val labelEnd = text.indexOf(']', labelStart).takeIf { it > 0 } ?: return null
    if (labelEnd + 1 >= text.length || text[labelEnd + 1] != '(') return null
    val targetEnd = text.indexOf(')', labelEnd + 2).takeIf { it > 0 } ?: return null
    return LinkMatch(text.substring(labelStart, labelEnd), text.substring(labelEnd + 2, targetEnd), targetEnd + 1)
}

private fun AnnotatedString.Builder.appendLink(label: String, target: String, accent: Color, onOpenLink: (String) -> Unit) {
    val styles = TextLinkStyles(SpanStyle(color = accent, textDecoration = TextDecoration.Underline))
    withLink(LinkAnnotation.Clickable(target, styles) { onOpenLink(target) }) { append(label) }
}

private class DelimitedMatch(val inner: String, val style: SpanStyle, val end: Int)

/** Emphasis/strikethrough plus the HTML spellings the toolbar emits for underline and sub/superscript. */
private fun matchDelimited(text: String, start: Int): DelimitedMatch? {
    data class Rule(val open: String, val close: String, val style: SpanStyle)

    val rules = listOf(
        Rule("**", "**", SpanStyle(fontWeight = FontWeight.Bold)),
        Rule("__", "__", SpanStyle(fontWeight = FontWeight.Bold)),
        Rule("~~", "~~", SpanStyle(textDecoration = TextDecoration.LineThrough)),
        Rule("<u>", "</u>", SpanStyle(textDecoration = TextDecoration.Underline)),
        Rule("<sub>", "</sub>", SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 10.sp)),
        Rule("<sup>", "</sup>", SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 10.sp)),
        Rule("*", "*", SpanStyle(fontStyle = FontStyle.Italic)),
        Rule("_", "_", SpanStyle(fontStyle = FontStyle.Italic)),
    )
    for (rule in rules) {
        if (!text.startsWith(rule.open, start)) continue
        val innerStart = start + rule.open.length
        val closeAt = text.indexOf(rule.close, innerStart)
        // An unmatched (or empty) marker is literal text, not a broken span.
        if (closeAt <= innerStart) continue
        val inner = text.substring(innerStart, closeAt)
        // Single-character emphasis only counts when it hugs the text, so arithmetic like "2 * 3 * 4"
        // and snake_case_words stay literal.
        val single = rule.open.length == 1 && (rule.open == "*" || rule.open == "_")
        if (single && (inner.first().isWhitespace() || inner.last().isWhitespace())) continue
        return DelimitedMatch(inner, rule.style, closeAt + rule.close.length)
    }
    return null
}
