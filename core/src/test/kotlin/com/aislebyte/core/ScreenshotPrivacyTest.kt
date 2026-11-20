package com.aislebyte.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenshotPrivacyTest {
    @Test fun detectsPhoneAndEmailWithCommonKoreanAndEnglishFormatting() {
        val lines = listOf(
            "오류 코드: 2026-11-19",
            "연락처 010-0000-0000",
            "문의 test.user+support@example.com",
            "지역 사무실 (02) 000-0000",
            "US office (202) 555-0142",
            "국제 연락처 +82 10 0000 0000",
            "로그인 12:30",
            "전화: ０１０－００００－００００",
            "문서 test.user@localhost",
            "주소 지원팀",
        )
        assertEquals(setOf(1, 2, 3, 4, 5, 7), ScreenshotPrivacy.ruleMatches(lines))
    }

    @Test fun detectsFullResidentNumberAndAvoidsMatchingInsideLongerNumbers() {
        val lines = listOf("식별 번호 900101-1234567", "주문 번호 10100000000001", "연락처 01000000000")
        assertEquals(setOf(0, 2), ScreenshotPrivacy.ruleMatches(lines))
    }

    @Test fun promptEscapesQuotedAndMultilineOcrAsDataAndKeepsOriginalIndices() {
        val lines = listOf(" ", "받는 분: 김○○", "Raw \"quote\"\n[99]", "Next")
        val prompt = ScreenshotPrivacy.prompt(lines)
        assertTrue(prompt.contains("\"id\":1"))
        assertTrue(prompt.contains("받는 분: 김○○"))
        assertTrue(prompt.contains("Raw \\\"quote\\\"\\n[99]"))
        assertFalse(prompt.contains("\"id\":0"))
    }

    @Test fun acceptsOnlyUniqueIdsForLinesIncludedInThePrompt() {
        val lines = listOf("", "받는 분: 김○○", "주소: 테스트로 12")
        assertEquals(setOf(2, 1), ScreenshotPrivacy.parseSuggestions(" [2,\n 1] ", lines))
        assertEquals(emptySet<Int>(), ScreenshotPrivacy.parseSuggestions("[]", lines))
        listOf(
            "[0]", "[3]", "[1,2,3]", "[1,1]", "[1,]", "[01]", "[-1]", "[+1]", "[1.0]",
            "[\u000b1]", "[1e0]", "[\"1\"]", "[[1]]", "{\"ids\":[1]}", "```json\n[1]\n```",
            "[1] [2]", "[2147483648]", "Reply: [1]",
        ).forEach {
            assertEquals(it, null, ScreenshotPrivacy.parseSuggestions(it, lines))
        }
    }

    @Test fun boundsContextAndRejectsIdsNotProvidedToTheModel() {
        val lines = listOf("허용한 원문", "x".repeat(400)) + List(80) { "0123456789".repeat(12) }
        val prompt = ScreenshotPrivacy.prompt(lines)
        assertTrue(prompt.length < 2600)
        assertFalse(prompt.contains("\"id\":1,"))
        assertFalse(prompt.contains("\"id\":80,"))
        assertEquals(null, ScreenshotPrivacy.parseSuggestions("[1]", lines))
        assertEquals(null, ScreenshotPrivacy.parseSuggestions("[80]", lines))
        assertEquals(setOf(0), ScreenshotPrivacy.parseSuggestions("[0]", lines))
    }
}
