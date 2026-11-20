package com.aislebyte.mira.ui

import java.text.BreakIterator
import java.util.Locale

internal enum class ScreenshotTextUnit { LINE, SENTENCE, WORD }

internal data class ScreenshotTextPiece(val id: Int, val text: String, val bounds: ScreenshotBounds)

internal data class ScreenshotTextSegment(val text: String, val pieceIds: Set<Int>)

internal class ScreenshotTextSegments(
    val pieces: List<ScreenshotTextPiece>,
    /** One entry per input OCR line, including entries with no usable geometry. */
    val lines: List<ScreenshotTextSegment>,
    private val sentences: List<ScreenshotTextSegment>,
    private val words: List<ScreenshotTextSegment>,
) {
    fun units(unit: ScreenshotTextUnit): List<ScreenshotTextSegment> = when (unit) {
        ScreenshotTextUnit.LINE -> lines.filter { it.pieceIds.isNotEmpty() }
        ScreenshotTextUnit.SENTENCE -> sentences
        ScreenshotTextUnit.WORD -> words
    }
}

internal fun buildScreenshotTextSegments(lines: List<ScreenshotTextLine>, ko: Boolean): ScreenshotTextSegments {
    val pieces = mutableListOf<ScreenshotTextPiece>()
    val wordSegments = mutableListOf<ScreenshotTextSegment>()
    val positioned = lines.map { line ->
        val words = locateWords(line, pieces.size)
        val regions = words ?: locateWholeLine(line, pieces.size)
        pieces += regions.map { it.piece }
        words?.forEach { word -> wordSegments += ScreenshotTextSegment(word.piece.text, setOf(word.piece.id)) }
        PositionedLine(line, regions)
    }
    val sentences = buildList {
        val block = mutableListOf<PositionedLine>()
        for (line in positioned) {
            if (line.regions.isEmpty() || block.firstOrNull()?.line?.blockIndex != line.line.blockIndex) {
                addAll(segmentBlock(block, ko))
                block.clear()
            }
            if (line.regions.isNotEmpty()) block += line
        }
        addAll(segmentBlock(block, ko))
    }
    return ScreenshotTextSegments(
        pieces,
        positioned.map { ScreenshotTextSegment(it.line.text, it.regions.mapTo(linkedSetOf()) { p -> p.piece.id }) },
        sentences,
        wordSegments,
    )
}

private data class PositionedPiece(val piece: ScreenshotTextPiece, val start: Int, val end: Int)
private data class PositionedLine(val line: ScreenshotTextLine, val regions: List<PositionedPiece>)

private fun locateWords(line: ScreenshotTextLine, firstId: Int): List<PositionedPiece>? = buildList {
    var end = 0
    for (word in line.words) {
        val text = word.text.trim()
        if (text.isEmpty()) continue
        val bounds = word.bounds?.takeIf(ScreenshotBounds::usable) ?: return null
        val start = line.text.indexOf(text, end)
        // Never attribute a nearby box to unlocated text, including skipped punctuation.
        if (start < 0 || line.text.substring(end, start).any { !it.isWhitespace() }) return null
        end = start + text.length
        add(PositionedPiece(ScreenshotTextPiece(firstId + size, text, bounds), start, end))
    }
    if (isEmpty() || line.text.substring(end).any { !it.isWhitespace() }) return null
}

private fun locateWholeLine(line: ScreenshotTextLine, id: Int): List<PositionedPiece> {
    val bounds = line.bounds?.takeIf(ScreenshotBounds::usable) ?: return emptyList()
    if (line.text.isBlank()) return emptyList()
    return listOf(PositionedPiece(ScreenshotTextPiece(id, line.text, bounds), 0, line.text.length))
}

private fun ScreenshotBounds.usable(): Boolean =
    hasArea && left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite()

private fun segmentBlock(lines: List<PositionedLine>, ko: Boolean): List<ScreenshotTextSegment> {
    if (lines.isEmpty()) return emptyList()
    val blockText = StringBuilder()
    val regions = mutableListOf<PositionedPiece>()
    for ((line, located) in lines) {
        if (blockText.isNotEmpty()) blockText.append(' ')
        val offset = blockText.length
        blockText.append(line.text)
        regions += located.map { it.copy(start = it.start + offset, end = it.end + offset) }
    }
    val text = blockText.toString()
    val breaks = BreakIterator.getSentenceInstance(if (ko) Locale.KOREAN else Locale.ENGLISH)
    breaks.setText(text)

    return buildList {
        var start = breaks.first()
        var firstRegion = 0
        var nextRegion = 0
        var end = breaks.next()
        while (end != BreakIterator.DONE) {
            while (nextRegion < regions.size && regions[nextRegion].end <= end) nextRegion++
            // One OCR box cannot cover two independent selections. Keep those fragments together.
            val cutsRegion = nextRegion < regions.size && regions[nextRegion].start < end
            if (!cutsRegion) {
                if (firstRegion < nextRegion) {
                    val ids = regions.subList(firstRegion, nextRegion).mapTo(linkedSetOf()) { it.piece.id }
                    add(ScreenshotTextSegment(text.substring(start, end).trim(), ids))
                }
                start = end
                firstRegion = nextRegion
            }
            end = breaks.next()
        }
    }
}
