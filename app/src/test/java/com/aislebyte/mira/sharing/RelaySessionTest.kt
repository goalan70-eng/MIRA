package com.aislebyte.mira.sharing

import org.junit.Assert.*
import org.junit.Test

class RelaySessionTest {
    @Test fun alternatesIndependentlyAndKeepsEachOriginalReviewPair() {
        for (author in RelayBot.entries) {
            val original = RelaySession.start(author, "Original claim")
            assertEquals(author.other, original.next)
            assertEquals(0, original.reviews)
            val reviewed = original.append("First critique")
            assertEquals(author, reviewed.next)
            assertEquals(1, reviewed.reviews)
            for (ko in listOf(true, false)) {
                assertTrue(reviewed.prompt(ko).contains("Original claim"))
                assertTrue(reviewed.prompt(ko).contains("First critique"))
            }
            val revised = reviewed.append("Revised answer")
            assertEquals(author.other, revised.next)
            assertFalse(revised.prompt(false).contains("Original claim"))
            assertEquals(listOf("Original claim", "First critique", "Revised answer"), revised.entries)
        }
    }

    @Test fun rejectsUrlOnlyDuplicatedAndUnboundedReturns() {
        for (url in listOf("https://g.co/gemini/share/abc", "Shared chat\nhttps://chatgpt.com/share/example", "Shared conversation: https://chatgpt.com/share/demo", "공유한 대화: https://g.co/gemini/share/demo")) {
            assertThrows(IllegalArgumentException::class.java) { RelaySession.start(RelayBot.CHATGPT, url) }
        }
        val source = "See the documentation at https://example.org for details."
        assertFalse(isRelayLink("My reasoning is explained at https://chatgpt.com/share/demo and follows below."))
        var session = RelaySession.start(RelayBot.GEMINI, source)
        assertThrows(IllegalArgumentException::class.java) { session.append(source) }
        assertThrows(IllegalArgumentException::class.java) { session.append(" ".repeat(20)) }
        for (i in 1 until RelaySession.MAX_ENTRIES) session = session.append("Entry $i")
        assertThrows(IllegalArgumentException::class.java) { session.append("Extra") }
    }
}
