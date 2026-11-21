package com.aislebyte.mira.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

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

    @Test fun parkingFeesForAFloorAreNotEvidenceOfTheUsersParkingSpot() {
        val fee = capture("sign", "Parking fee for level 2: 3000 KRW", "주차장 요금: 지하 2층 3천원")
        val ticket = capture("ticket", "Parking spot: B2 C-17")
        assertEquals(listOf(ticket), findCaptureHits("Where did I park?", listOf(fee, ticket)).map { it.capture })
        assertTrue(findCaptureHits("내 차 어디 댔더라?", listOf(fee)).isEmpty())
        assertTrue(findCaptureHits("parking fee", listOf(fee)).isNotEmpty())
    }

    @Test fun abbreviatedReferenceLabelsPreserveTheOriginalCodeLine() {
        val reservation = capture("boarding", "Booking No.: AX-675")
        val order = capture("receipt", "Order No.", "DG-987")
        assertEquals(reservation.lines, findCaptureHits("내 예약번호 뭐였지?", listOf(reservation, order)).map { it.line })
        assertEquals(listOf(order.lines.last()), findCaptureHits("my order number", listOf(order, reservation)).map { it.line })
        assertTrue(findCaptureHits("my booking number", listOf(capture("note", "Booking notification: 2026"))).isEmpty())
    }

    @Test fun letterOnlyBookingReferencesUseTheirOriginalOcrAndRequireABookingLabel() {
        val inline = capture("ticket", "Booking reference: ABCDEF")
        val adjacent = capture("schedule", "예약번호", "QWERTY")
        val other = capture("other", "ABCDEF", "Booking reference: pending", "Order number: ABCDEF")
        assertEquals(listOf(inline.lines.single(), adjacent.lines.last()),
            findCaptureHits("내 예약번호 뭐였지?", listOf(inline, adjacent, other)).map { it.line })
        assertTrue(findCaptureHits("my order number", listOf(other)).isEmpty())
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

    @Test fun readsOriginalUndatedMetadataRetainingTheSourceTextAndBounds() {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeUTF("old.png")
            out.writeInt(1)
            out.writeUTF("Experiment")
            out.writeBoolean(true)
            listOf(2f, 3f, 40f, 11f).forEach(out::writeFloat)
            out.writeInt(4)
            out.writeInt(0)
        }
        val item = CaptureLibrary.decodeMetadata("legacy", bytes.toByteArray())
        assertEquals("old.png", item.name)
        assertEquals(null, item.capturedOn)
        assertEquals(ScreenshotTextLine("Experiment", ScreenshotBounds(2f, 3f, 40f, 11f), blockIndex = 4), item.lines.single())
        assertEquals(item, findCaptureHits("experiment", listOf(item)).single().capture)
        assertTrue(findCaptureHits("experiment last week", listOf(item)).isEmpty())
    }

    @Test fun calendarWeekAcrossYearsUsesCaptureDayAndCombinesOnlyNearbySourceLines() {
        val today = LocalDate.of(2027, 1, 4) // Monday
        val heading = ScreenshotTextLine("Plasma experiment", ScreenshotBounds(20f, 10f, 220f, 35f), blockIndex = 1)
        val equation = ScreenshotTextLine("E = hf", ScreenshotBounds(20f, 44f, 120f, 67f), blockIndex = 2)
        val old = SavedCapture("old", "IMG_1823.jpg", listOf(heading, equation), today.minusDays(7))
        val sunday = old.copy(id = "sunday", capturedOn = today.minusDays(1))
        val newer = old.copy(id = "new", capturedOn = today)
        val earlier = old.copy(id = "earlier", capturedOn = today.minusDays(8))
        val unknown = old.copy(id = "legacy", capturedOn = null)
        val unrelated = old.copy(id = "distant", lines = listOf(heading, equation.copy(bounds = ScreenshotBounds(20f, 340f, 120f, 364f))))
        val entries = listOf(newer, old, unknown, sunday, earlier, unrelated)
        for (question in listOf("지난주 촬영한 플라즈마 실험 공식이 있는 사진 찾아줘", "Find my photos with the plasma experiment formula from last week")) {
            assertTrue(isCaptureQuestion(question))
            val hits = findCaptureHits(question, entries, today)
            assertEquals(listOf(old, sunday), hits.map { it.capture })
            assertEquals(listOf(heading, equation), hits.first().passage)
            assertEquals(ScreenshotBounds(20f, 10f, 220f, 67f), hits.first().bounds)
            assertTrue(findCaptureHits(question, listOf(newer, earlier, unknown, unrelated), today).isEmpty())
        }
        assertEquals(listOf(unknown), findCaptureHits("플라즈마 실험 공식", listOf(unknown), today).map { it.capture })
    }

    @Test fun dateOnlyCanFindAnImageWithNoRecognizedTextAndRelatedSearchKeepsTheDateFilter() {
        val today = LocalDate.of(2026, 11, 20)
        val item = capture("note").copy(capturedOn = today.minusDays(1))
        val unknown = capture("legacy", "formula")
        val other = unknown.copy(id = "other", capturedOn = today)
        val entries = listOf(other, unknown, item)
        for (question in listOf("어제 찍은 사진 찾아줘", "Find my photos taken yesterday")) {
            val hit = findCaptureHits(question, entries, today).single()
            assertEquals(item, hit.capture)
            assertTrue(hit.passage.isEmpty())
            assertEquals(null, hit.bounds)
            assertEquals(listOf(item), captureDateCandidates(question, entries, today))
        }
        assertEquals(listOf(unknown), findCaptureHits("formula", listOf(unknown), today).map { it.capture })
        assertTrue(findCaptureHits("formula", captureDateCandidates("last week", entries, today), today).isEmpty())
    }

    @Test fun koreanDateWordsRespectAttachedParticlesAndDoNotConsumeOrderOrCalendarNouns() {
        val today = LocalDate.of(2026, 11, 20)
        val old = capture("receipt", "주문번호: AB-913").copy(capturedOn = today.minusMonths(2))
        val lastWeek = old.copy(id = "last", capturedOn = today.minusWeeks(1))
        val legacy = old.copy(id = "legacy", capturedOn = null)
        val entries = listOf(old, lastWeek, legacy)
        for (question in listOf("내 지난 주문번호 뭐였지?", "내 저번 주문 번호 찾아줘")) {
            assertTrue(question, isCaptureQuestion(question))
            assertEquals(question, entries, findCaptureHits(question, entries, today).map { it.capture })
        }
        assertEquals(entries, captureDateCandidates("지난 달력 사진 찾아줘", entries, today))
        assertEquals(listOf(lastWeek), findCaptureHits("지난 주에 찍은 사진", entries, today).map { it.capture })
        assertEquals(listOf(lastWeek), findCaptureHits("지난주의 주문번호", entries, today).map { it.capture })
    }

    @Test fun suggestedDatesCannotCreateRelatedPassagesWithoutOcrEvidence() {
        val today = LocalDate.of(2026, 11, 20)
        val empty = capture("empty").copy(capturedOn = today)
        val matching = capture("boarding", "Boarding gate Z17").copy(capturedOn = today)
        val earlier = matching.copy(id = "earlier", capturedOn = today.minusDays(1))
        val entries = listOf(empty, matching, earlier)
        val hits = findRelatedCaptureHits("오늘 찍은 비행기 사진", listOf("today", "boarding"), entries, today)
        assertEquals(listOf(CaptureHit(matching, matching.lines.single())), hits)
    }

    @Test fun exactGateNumbersAndHyphenatedCodesSurviveSearchAndDeletion() {
        val seven = capture("gate7", "Gate 7 · A-17")
        val seventeen = capture("gate17", "Gate 17 · C-17")
        val entries = listOf(seven, seventeen)
        for (query in listOf("Find gate 7 in my screenshot", "A-17 찾아줘")) {
            assertEquals(query, listOf(seven), findCaptureHits(query, entries).map { it.capture })
            assertTrue(query, findCaptureHits(query, listOf(seventeen)).isEmpty())
        }
        assertEquals(listOf(seventeen), findCaptureHits("c-17", entries).map { it.capture })
    }

    @Test fun routesPersonalLookupWithoutInterceptingGeneralConversation() {
        assertTrue(isCaptureQuestion("내 예약번호 뭐였지?"))
        assertTrue(isCaptureQuestion("Find a venue in my screenshot"))
        for (text in listOf("주차하는 법 알려줘", "주차장 추천해줘", "How do I take a screenshot?",
                "스크린샷 찍는 법 알려줘", "지난주에 사진 찍는 법 알려줘", "중복 사진 찾아줘", "Find my duplicate photos", "How do parking meters work?", "What is a screenshot?", "오늘 날씨 알려줘")) {
            assertFalse(text, isCaptureQuestion(text))
        }
    }
}
