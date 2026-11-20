package com.aislebyte.mira.rooms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedHistorySearchTest {
    @Test fun matchesKoreanAndCompatibilityCharactersAndShowsTheMatchInALongMessage() {
        val body = "시작 ".repeat(90) + "기차 예약: ＭＩＲＡ" + " 안내".repeat(65)
        val excerpt = checkNotNull(historyExcerpt(body, "기차 예약: mira"))
        assertTrue(excerpt.startsWith("…"))
        assertTrue(excerpt.endsWith("…"))
        assertTrue(excerpt.contains("기차 예약: MIRA"))
        assertTrue(excerpt.length < 240)
    }

    @Test fun emptyUnmatchedOrOversizedQueriesHaveNoExcerpt() {
        assertNull(historyExcerpt("개인 대화", "  "))
        assertNull(historyExcerpt("개인 대화", "갤러리"))
        assertNull(historyExcerpt("abc".repeat(100), "abc".repeat(60)))
        assertEquals("Saved conversation", historyExcerpt("Saved conversation", "SAVED"))
    }
}
