package com.aislebyte.mira.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatMarkdownTest {

    @Test fun splitsFencedCodeBlocksAndProseCleanly() {
        val sample = """
            요약 결과입니다:
            ```kotlin
            fun hello() = println("MIRA")
            ```
            끝입니다.
        """.trimIndent()
        assertTrue(hasFencedCodeBlock(sample))
        val blocks = parseMarkdownBlocks(sample)
        assertEquals(3, blocks.size)
        assertEquals(MarkdownBlock.Prose("요약 결과입니다:"), blocks[0])
        assertEquals(MarkdownBlock.Code("kotlin", "fun hello() = println(\"MIRA\")"), blocks[1])
        assertEquals(MarkdownBlock.Prose("끝입니다."), blocks[2])
    }

    @Test fun formatsInlineBoldItalicCodeHeadingsAndBulletsWithoutManglingMath() {
        val sample = """
            ## 오늘 정리
            - **핵심** 내용과 *강조* 그리고 `mira --status`
            2 * 3 = 6
        """.trimIndent()
        assertFalse(hasFencedCodeBlock(sample))
        val rendered = renderInlineMarkdown(sample, Color.LightGray, Color.Black, Color.Green)
        assertTrue(rendered.text.contains("오늘 정리"))
        assertTrue(rendered.text.contains("• 핵심 내용과 강조 그리고  mira --status "))
        assertTrue(rendered.text.contains("2 * 3 = 6"))
        assertTrue(rendered.spanStyles.any { it.item.fontWeight == FontWeight.SemiBold })
        assertTrue(rendered.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
        assertTrue(rendered.spanStyles.any { it.item.fontFamily == FontFamily.Monospace })
    }

    @Test fun parsesMarkdownTablesBlockquotesAndHorizontalRules() {
        val sample = """
            > 프라이버시 요약
            ---
            | 항목 | 상태 |
            | --- | --- |
            | 대화 | 로컬 |
            | 백업 | 암호화 |
        """.trimIndent()
        assertTrue(hasMarkdownTable(sample))
        assertTrue(hasRichMarkdownBlock(sample))
        val blocks = parseMarkdownBlocks(sample)
        assertEquals(2, blocks.size)
        val prose = blocks[0] as MarkdownBlock.Prose
        val rendered = renderInlineMarkdown(prose.text, Color.LightGray, Color.Black, Color.Green)
        assertTrue(rendered.text.contains("▎ 프라이버시 요약"))
        assertTrue(rendered.text.contains("────────────"))
        val table = blocks[1] as MarkdownBlock.Table
        assertEquals(listOf("항목", "상태"), table.headers)
        assertEquals(listOf(listOf("대화", "로컬"), listOf("백업", "암호화")), table.rows)
    }
}
