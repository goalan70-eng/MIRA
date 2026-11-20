package com.aislebyte.mira.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureSearchTest {
    private fun capture(id: String, vararg lines: String) = SavedCapture(
        id = id, name = id, lines = lines.map { ScreenshotTextLine(it, null) }
    )

    @Test fun findsBothSourcesAndRespectsCurrentLibraryAfterDeletion() {
        val a = capture("one", "Parking location: B2 C-17")
        val b = capture("two", "Parking location: B1 A-05")
        val unrelated = capture("three", "Parking fees", "Payment: 3000")
        for (question in listOf("차 어디 댔더라?", "내가 선택한 캡처에서 주차 위치를 찾아줘", "Where did I park?", "What was my parking spot?",
                "지난번에 캡처한 주차 위치가 어디였지?")) {
            assertTrue(question, isCaptureQuestion(question))
            assertEquals(question, listOf(a, b), findCaptureHits(question, listOf(a, unrelated, b)).map { it.capture })
            assertEquals(listOf(CaptureHit(b, b.lines.single())), findCaptureHits(question, listOf(b)))
            assertTrue(findCaptureHits(question, emptyList()).isEmpty())
        }
    }

    @Test fun returnsOriginalValueLineWithItsBoundsWhenLabelIsAdjacent() {
        val label = ScreenshotTextLine("주차 위치", ScreenshotBounds(0f, 0f, 50f, 10f))
        val value = ScreenshotTextLine("지하 2층 C-17", ScreenshotBounds(0f, 13f, 80f, 23f), blockIndex = 3)
        val entry = SavedCapture(id = "1", name = "mall", lines = listOf(label, value))
        assertEquals(listOf(CaptureHit(entry, value)), findCaptureHits("Where is my car?", listOf(entry)))
        val distant = entry.copy(lines = listOf(label, value.copy(bounds = ScreenshotBounds(1f, 200f, 50f, 210f))))
        assertTrue(findCaptureHits("주차 위치", listOf(distant)).isEmpty())
    }

    @Test fun matchesEnglishAndKoreanReferencesAndKeepsMerchantQualifier() {
        val a = capture("호텔", "예약 번호", "AB-9812")
        val b = capture("버스", "Confirmation code: KT5902")
        assertEquals(listOf(b.lines.single(), a.lines.last()), findCaptureHits("내 예약번호 뭐였지?", listOf(b, a)).map { it.line })
        assertEquals(listOf(a.lines.last()), findCaptureHits("내 호텔 예약번호 찾아줘", listOf(a, b)).map { it.line })
        val wifi = capture("card", "Wi-Fi password: PinkPearl!")
        assertEquals(wifi.lines, findCaptureHits("와이파이 비번", listOf(wifi)).map { it.line })
    }

    @Test fun explicitTextLookupRequiresSourceTextAndRejectsMissingTerms() {
        val entry = capture("concert", "Venue: Jamsil", "Doors open 18:00")
        assertEquals(entry.lines.take(1), findCaptureHits("Find Jamsil in my screenshots", listOf(entry)).map { it.line })
        assertTrue(findCaptureHits("Find Busan in my screenshots", listOf(entry)).isEmpty())
        assertTrue(findCaptureHits("Find concert in my screenshots", listOf(entry)).isEmpty())
        val receipt = capture("receipt", "Parking fee: $3")
        assertEquals(receipt.lines, findCaptureHits("Find parking fee in my screenshot", listOf(receipt)).map { it.line })
    }

    @Test fun keepsQualifiedParkingSearchAndLeavesPrivacyActionsToRedaction() {
        val mall = capture("쇼핑몰", "주차 위치: 지하 2층 B구역")
        val hotel = capture("호텔", "Parking spot: B1 A-05")
        assertEquals(listOf(CaptureHit(hotel, hotel.lines.single())),
            findCaptureHits("지난번에 캡처한 호텔 주차 위치가 어디였지?", listOf(mall, hotel)))
        assertFalse(isCaptureQuestion("캡처에서 개인정보 찾아서 가려줘"))
        assertTrue(isChatRedactionRequest("캡처에서 개인정보 찾아서 가려줘", imageAttached = false))
    }

    @Test fun routesPersonalLookupWithoutInterceptingGeneralConversation() {
        assertTrue(isCaptureQuestion("내 예약번호 뭐였지?"))
        assertTrue(isCaptureQuestion("Find a venue in my screenshot"))
        for (text in listOf("주차하는 법 알려줘", "주차장 추천해줘", "How do I take a screenshot?",
                "스크린샷 찍는 법 알려줘", "How do parking meters work?", "What is a screenshot?", "오늘 날씨 알려줘")) {
            assertFalse(text, isCaptureQuestion(text))
        }
    }
}
