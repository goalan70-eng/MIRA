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
        assertEquals(ModelSuggestions(setOf(1, 2), false), ScreenshotPrivacy.suggestionDetails("[1,2,3]", lines))
        assertEquals(ModelSuggestions(setOf(1), false), ScreenshotPrivacy.suggestionDetails("[1,2", lines))
        assertEquals(setOf(1), ScreenshotPrivacy.parseSuggestions("[1,1]", lines))
        assertEquals(setOf(1), ScreenshotPrivacy.parseSuggestions("```json\n[1]\n```", lines))
        listOf(
            "[0]", "[3]", "[01]", "[-1]", "[+1]", "[1.0]",
            "[\u000b1]", "[1e0]", "[\"1\"]", "[[1]]", "{\"ids\":[1]}",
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

    @Test fun masksTheValueWhenOcrSplitsACredentialIntoTwoLines() {
        val lines = listOf("API key:", "synthetic_orchid_42", "Request complete", "비밀번호：", "합성예시암호",
            "Authorization: Bearer", "sample_token", "Password reset instructions", "Ordinary footer",
            "API key: already_on_this_line", "Public text")
        val chosen = ScreenshotPrivacy.ruleMatches(lines)
        assertTrue(chosen.containsAll(setOf(1, 4, 6, 9)))
        assertTrue(chosen.intersect(setOf(2, 7, 8, 10)).isEmpty())
        val unrelated = ScreenshotPrivacy.ruleMatches(lines) { _, _ -> false }
        assertTrue(unrelated.intersect(setOf(1, 4, 6)).isEmpty())
        assertTrue(9 in unrelated)
    }

    @Test fun suggestsAddressAuthenticationKeyAndPersonalPathLinesWithoutAModel() {
        val lines = listOf("HTTP 403: invalid permission", "서울 강남구 테스트로 12", "42 Maple Street, Apt 2",
            "Authorization: Basic Zml4dHVyZQ==", "X-Api-Key: synthetic-key", "trace /Users/demo/logs/build.log:9",
            """C:\Users\Demo User\work\source.kt:42""", "app/src/main/General.kt:22")
        assertEquals(setOf(1, 2, 3, 4, 5, 6), ScreenshotPrivacy.ruleMatches(lines))
    }

    @Test fun linesBeyondRuleLimitsAreCoveredAndPartialAnalysisIsExplicit() {
        val lines = List(512) { if (it == 3) "x".repeat(1200) + " secret" else "ordinary entry" } +
            listOf("tail", " ")
        assertEquals(setOf(3, 512), ScreenshotPrivacy.ruleMatches(lines))
        assertTrue(ScreenshotPrivacy.hasUnscannedLines(lines))
        assertTrue(ScreenshotPrivacy.modelLineCount(lines) < 512)
        assertFalse(ScreenshotPrivacy.hasUnscannedLines(listOf("short")))
    }
}
