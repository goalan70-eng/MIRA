package com.aislebyte.mira.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenshotTextSegmentsTest {
    @Test
    fun unitsShareStablePiecesAndKeepIdenticalWordsSeparate() {
        val words = listOf(word("Name", 0), word("Name", 24))
        val document = buildScreenshotTextSegments(listOf(line("Name Name", words)), ko = false)

        assertEquals(listOf(0, 1), document.pieces.map { it.id })
        assertEquals(words.map { it.bounds }, document.pieces.map { it.bounds })
        assertEquals(listOf(ScreenshotTextSegment("Name Name", setOf(0, 1))), document.lines)
        assertEquals(listOf(setOf(0), setOf(1)), document.units(ScreenshotTextUnit.WORD).map { it.pieceIds })
        assertEquals(document.lines, document.units(ScreenshotTextUnit.SENTENCE))
    }

    @Test
    fun separatesSentencesInAnEnglishLineWithoutSplittingTheWordRegions() {
        val document = buildScreenshotTextSegments(
            listOf(line("Name hidden. Phone visible.", listOf(
                word("Name", 0), word("hidden.", 24), word("Phone", 70), word("visible.", 100),
            ))),
            ko = false,
        )

        assertEquals(
            listOf(ScreenshotTextSegment("Name hidden.", setOf(0, 1)), ScreenshotTextSegment("Phone visible.", setOf(2, 3))),
            document.units(ScreenshotTextUnit.SENTENCE),
        )
    }

    @Test
    fun separatesKoreanSentences() {
        val document = buildScreenshotTextSegments(
            listOf(line("주소입니다. 전화번호입니다.", listOf(word("주소입니다.", 0), word("전화번호입니다.", 24)))),
            ko = true,
        )

        assertEquals(
            listOf(ScreenshotTextSegment("주소입니다.", setOf(0)), ScreenshotTextSegment("전화번호입니다.", setOf(1))),
            document.units(ScreenshotTextUnit.SENTENCE),
        )
    }

    @Test
    fun wrapsWithinAnOcrBlockWithoutCombiningDifferentBlocks() {
        val document = buildScreenshotTextSegments(
            listOf(
                line("My address", listOf(word("My", 0), word("address", 24)), block = 0),
                line("is private.", listOf(word("is", 0), word("private.", 24)), block = 0),
                line("Another label", listOf(word("Another", 0), word("label", 24)), block = 1),
            ),
            ko = false,
        )

        assertEquals(
            listOf(
                ScreenshotTextSegment("My address is private.", setOf(0, 1, 2, 3)),
                ScreenshotTextSegment("Another label", setOf(4, 5)),
            ),
            document.units(ScreenshotTextUnit.SENTENCE),
        )
    }

    @Test
    fun fallsBackToSelectableEntireLineWhenWordGeometryCannotCoverItsText() {
        val input = listOf(
            line("One. Two.", emptyList()),
            line("email not localizable", listOf(word("email", 0), ScreenshotTextWord("not", null), word("localizable", 80)), block = 1),
            ScreenshotTextLine("No geometry", null, blockIndex = 2),
        )
        val document = buildScreenshotTextSegments(input, ko = false)

        assertEquals(listOf(setOf(0), setOf(1), emptySet()), document.lines.map { it.pieceIds })
        assertEquals(listOf(input[0].bounds, input[1].bounds), document.pieces.map { it.bounds })
        assertEquals(listOf("One. Two.", "email not localizable"), document.units(ScreenshotTextUnit.SENTENCE).map { it.text })
        assertTrue(document.units(ScreenshotTextUnit.WORD).isEmpty())
        assertEquals(2, document.units(ScreenshotTextUnit.LINE).size)
    }

    @Test
    fun keepsLocatedWordsWhenTheLineBoxIsMissing() {
        val word = word("Found", 24)
        val document = buildScreenshotTextSegments(
            listOf(ScreenshotTextLine("Found", null, words = listOf(word))),
            ko = false,
        )

        assertEquals(listOf(word.bounds), document.pieces.map { it.bounds })
        assertEquals(listOf(ScreenshotTextSegment("Found", setOf(0))), document.units(ScreenshotTextUnit.WORD))
    }

    private fun line(text: String, words: List<ScreenshotTextWord>, block: Int = 0) =
        ScreenshotTextLine(text, ScreenshotBounds(0f, 0f, 180f, 20f), words = words, blockIndex = block)

    private fun word(text: String, x: Int) = ScreenshotTextWord(
        text,
        ScreenshotBounds(x.toFloat(), 4f, x + 16f, 16f),
    )
}
