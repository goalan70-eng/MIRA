package com.aislebyte.mira.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

internal sealed interface MarkdownBlock {
    data class Prose(val text: String) : MarkdownBlock
    data class Code(val language: String?, val code: String) : MarkdownBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
}

private val codeFenceRegex = Regex("""```([A-Za-z0-9_+#.-]*)\r?\n([\s\S]*?)```""")
private val headingRegex = Regex("""^(#{1,3})\s+(.+)$""")
private val bulletRegex = Regex("""^(\s*)[-*]\s+(.+)$""")
private val quoteRegex = Regex("""^>\s?(.*)$""")
private val ruleRegex = Regex("""^\s*(?:---+|\*\*\*+)\s*$""")
private val tableSeparatorRegex = Regex("""^\s*\|?(?:\s*:?-{3,}:?\s*\|)+\s*:?-{3,}:?\s*\|?\s*$""")
private val inlineTokenRegex = Regex("""`([^`\r\n]+)`|\*\*([^\r\n*](?:[^\r\n]*?[^\r\n*])?)\*\*|(?<!\*)\*([^\s*\r\n](?:[^\r\n*]*?[^\s*\r\n])?)\*(?!\*)""")

internal fun hasFencedCodeBlock(text: String): Boolean = codeFenceRegex.containsMatchIn(text)

internal fun hasMarkdownTable(text: String): Boolean {
    val lines = text.lines()
    for (i in 0 until lines.lastIndex) {
        if (lines[i].contains('|') && tableSeparatorRegex.matches(lines[i + 1])) return true
    }
    return false
}

internal fun hasRichMarkdownBlock(text: String): Boolean = hasFencedCodeBlock(text) || hasMarkdownTable(text)

private fun splitTableRow(line: String): List<String> =
    line.trim().removePrefix("|").removeSuffix("|").split('|').map(String::trim)

internal fun parseMarkdownBlocks(text: String): List<MarkdownBlock> {
    if (!hasRichMarkdownBlock(text)) return listOf(MarkdownBlock.Prose(text))
    val coarse = mutableListOf<MarkdownBlock>()
    var cursor = 0
    for (match in codeFenceRegex.findAll(text)) {
        val before = text.substring(cursor, match.range.first).trim('\r', '\n')
        if (before.isNotEmpty()) coarse += MarkdownBlock.Prose(before)
        val lang = match.groupValues[1].trim().ifEmpty { null }
        val code = match.groupValues[2].trimEnd('\r', '\n')
        coarse += MarkdownBlock.Code(lang, code)
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        val tail = text.substring(cursor).trim('\r', '\n')
        if (tail.isNotEmpty()) coarse += MarkdownBlock.Prose(tail)
    }

    val finalBlocks = mutableListOf<MarkdownBlock>()
    for (block in coarse) {
        if (block !is MarkdownBlock.Prose || !hasMarkdownTable(block.text)) {
            finalBlocks += block
            continue
        }
        val lines = block.text.lines()
        val proseBuffer = mutableListOf<String>()
        fun flushProse() {
            val joined = proseBuffer.joinToString("\n").trim('\r', '\n')
            if (joined.isNotEmpty()) finalBlocks += MarkdownBlock.Prose(joined)
            proseBuffer.clear()
        }
        var idx = 0
        while (idx < lines.size) {
            if (idx + 1 < lines.size && lines[idx].contains('|') && tableSeparatorRegex.matches(lines[idx + 1])) {
                val headers = splitTableRow(lines[idx])
                if (headers.size >= 2) {
                    flushProse()
                    idx += 2
                    val rows = mutableListOf<List<String>>()
                    while (idx < lines.size && lines[idx].contains('|') && lines[idx].isNotBlank()) {
                        val cells = splitTableRow(lines[idx])
                        rows += List(headers.size) { col -> cells.getOrElse(col) { "" } }
                        idx++
                    }
                    finalBlocks += MarkdownBlock.Table(headers, rows)
                    continue
                }
            }
            proseBuffer += lines[idx]
            idx++
        }
        flushProse()
    }
    return finalBlocks.ifEmpty { listOf(MarkdownBlock.Prose(text)) }
}

internal fun renderInlineMarkdown(
    text: String,
    codeBackground: Color,
    codeForeground: Color,
    accentColor: Color,
): AnnotatedString = buildAnnotatedString {
    val lines = text.split('\n')
    lines.forEachIndexed { lineIdx, rawLine ->
        if (lineIdx > 0) append('\n')
        val line = rawLine.trimEnd('\r')
        if (ruleRegex.matches(line)) {
            withStyle(SpanStyle(color = accentColor)) {
                append("────────────")
            }
            return@forEachIndexed
        }
        val heading = headingRegex.matchEntire(line)
        if (heading != null) {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                appendInlineSpans(heading.groupValues[2], codeBackground, codeForeground)
            }
            return@forEachIndexed
        }
        val quote = quoteRegex.matchEntire(line)
        if (quote != null) {
            withStyle(SpanStyle(color = accentColor, fontWeight = FontWeight.Bold)) {
                append("▎ ")
            }
            withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                appendInlineSpans(quote.groupValues[1], codeBackground, codeForeground)
            }
            return@forEachIndexed
        }
        val bullet = bulletRegex.matchEntire(line)
        if (bullet != null) {
            val indent = bullet.groupValues[1]
            append(indent)
            withStyle(SpanStyle(color = accentColor, fontWeight = FontWeight.Bold)) {
                append("• ")
            }
            appendInlineSpans(bullet.groupValues[2], codeBackground, codeForeground)
            return@forEachIndexed
        }
        appendInlineSpans(line, codeBackground, codeForeground)
    }
}

private fun AnnotatedString.Builder.appendInlineSpans(
    line: String,
    codeBackground: Color,
    codeForeground: Color,
) {
    var cursor = 0
    for (match in inlineTokenRegex.findAll(line)) {
        if (match.range.first > cursor) {
            append(line.substring(cursor, match.range.first))
        }
        val codeGroup = match.groups[1]?.value
        val boldGroup = match.groups[2]?.value
        val italicGroup = match.groups[3]?.value
        when {
            codeGroup != null -> withStyle(
                SpanStyle(
                    fontFamily = FontFamily.Monospace,
                    background = codeBackground,
                    color = codeForeground,
                ),
            ) {
                append(" $codeGroup ")
            }
            boldGroup != null -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                append(boldGroup)
            }
            italicGroup != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                append(italicGroup)
            }
        }
        cursor = match.range.last + 1
    }
    if (cursor < line.length) {
        append(line.substring(cursor))
    }
}

@Composable
internal fun MarkdownCodeBlockCard(
    language: String?,
    code: String,
    terminal: Boolean,
    t: MiraCopy,
) {
    val context = LocalContext.current
    var copied by remember(code) { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1800); copied = false } }
    val shape = RoundedCornerShape(if (terminal) 2.dp else 12.dp)
    Surface(
        shape = shape,
        color = MiraPalette.Panel,
        border = BorderStroke(if (terminal) 1.dp else .5.dp, MiraPalette.Line),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("markdown_code_block"),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(MiraPalette.Elevated)
                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    language?.lowercase() ?: "code",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = if (terminal) MiraPalette.Sage else MiraPalette.Muted,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        val clip = ClipData.newPlainText("MIRA code", code)
                        if (Build.VERSION.SDK_INT >= 33) {
                            clip.description.extras = PersistableBundle().apply {
                                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                            }
                        }
                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                        copied = true
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .testTag("copy_code_block")
                        .semantics { if (copied) liveRegion = LiveRegionMode.Polite },
                ) {
                    Icon(
                        if (copied) MiraIcons.Check else MiraIcons.Copy,
                        null,
                        Modifier.size(14.dp),
                        tint = if (copied) MiraPalette.Sage else MiraPalette.Muted,
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        if (copied) t("복사됨", "Copied") else t("복사", "Copy"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = if (terminal) FontFamily.Monospace else MaterialTheme.typography.labelSmall.fontFamily,
                        ),
                        color = if (copied) MiraPalette.Sage else MiraPalette.Muted,
                    )
                }
            }
            HorizontalDivider(thickness = .5.dp, color = MiraPalette.Line.copy(alpha = .7f))
            SelectionContainer {
                Text(
                    code,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        lineHeight = MaterialTheme.typography.bodySmall.fontSize * 1.55f,
                    ),
                    color = MiraPalette.Text,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
internal fun MarkdownTableCard(
    headers: List<String>,
    rows: List<List<String>>,
    terminal: Boolean,
) {
    val appearance = LocalAppearanceSettings.current
    val bodyFont = terminalFontFamily(appearance)
    val shape = RoundedCornerShape(if (terminal) 2.dp else 12.dp)
    val codeBg = MiraPalette.Elevated
    val codeFg = MiraPalette.Text
    val accent = if (terminal) MiraPalette.Sage else MiraPalette.Muted
    Surface(
        shape = shape,
        color = MiraPalette.Panel,
        border = BorderStroke(if (terminal) 1.dp else .5.dp, MiraPalette.Line),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("markdown_table"),
    ) {
        SelectionContainer {
            Column(Modifier.horizontalScroll(rememberScrollState())) {
                Row(
                    Modifier.background(MiraPalette.Elevated).padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    headers.forEach { header ->
                        Text(
                            renderInlineMarkdown(header, codeBg, codeFg, accent),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = bodyFont,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MiraPalette.Text,
                            modifier = Modifier.widthIn(min = 76.dp, max = 180.dp),
                        )
                    }
                }
                rows.forEach { row ->
                    HorizontalDivider(thickness = .5.dp, color = MiraPalette.Line.copy(alpha = .6f))
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        row.forEach { cell ->
                            Text(
                                renderInlineMarkdown(cell, codeBg, codeFg, accent),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = bodyFont),
                                color = MiraPalette.Text,
                                modifier = Modifier.widthIn(min = 76.dp, max = 180.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MarkdownMessageBody(
    text: String,
    style: TextStyle,
    terminal: Boolean,
    t: MiraCopy,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(text) { parseMarkdownBlocks(text) }
    val codeBg = MiraPalette.Elevated
    val codeFg = MiraPalette.Text
    val accent = if (terminal) MiraPalette.Sage else MiraPalette.Muted
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Prose -> {
                    val annotated = remember(block.text, codeBg, codeFg, accent) {
                        renderInlineMarkdown(block.text, codeBg, codeFg, accent)
                    }
                    SelectionContainer {
                        Text(annotated, style = style)
                    }
                }
                is MarkdownBlock.Code -> MarkdownCodeBlockCard(block.language, block.code, terminal, t)
                is MarkdownBlock.Table -> MarkdownTableCard(block.headers, block.rows, terminal)
            }
        }
    }
}
