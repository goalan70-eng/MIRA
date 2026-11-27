package com.aislebyte.mira.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatRedactionRequestTest {
    @Test
    fun recognizesKoreanAndEnglishPrivacyCommands() {
        listOf(
            "개인정보 가려줘",
            "이미지에 있는 개인 정보를 거려달라!",
            "민감 정보를 모자이크해 주세요.",
            "Please redact the personal information in this screenshot.",
            "Mask PII, please.",
        ).forEach { assertTrue(it, isChatRedactionRequest(it, imageAttached = false)) }
    }

    @Test
    fun shortImageRequestsRequireAnAttachment() {
        listOf("가려줘", "이 사진 가려 줘", "redact", "please hide this image").forEach {
            assertTrue(it, isChatRedactionRequest(it, imageAttached = true))
            assertFalse(it, isChatRedactionRequest(it, imageAttached = false))
        }
    }

    @Test
    fun acceptsCommonEditsForAnAttachedPhoto() {
        listOf("사진 속 개인정보 지워줘", "첨부한 주소 삭제해 주세요", "전화번호 가려줘").forEach {
            assertTrue(it, isChatRedactionRequest(it, imageAttached = true))
            assertFalse(it, isChatRedactionRequest(it, imageAttached = false))
        }
    }

    @Test
    fun acceptsEnglishPhotoEditsAndKeepsAccountErasureSeparate() {
        listOf("Hide my phone number", "Hide my email", "Can you blur my phone number?", "Could you please hide my e-mail?", "Erase the address from this photo", "Remove personal information from the screenshot")
            .forEach {
                assertTrue(it, isChatRedactionRequest(it, imageAttached = true))
                assertFalse(it, isChatRedactionRequest(it, imageAttached = false))
            }
        assertFalse(isChatRedactionRequest("Delete my personal information", imageAttached = true))
    }

    @Test
    fun questionsQuotesAndDataDeletionStayOutOfImageRedaction() {
        listOf(
            "개인정보 보호가 왜 중요해?",
            "개인정보 가려줘 라고 말했어",
            "내 개인정보 삭제해줘",
            "왜 개인정보를 가려?",
            "개인정보를 가리지 마",
            "“개인정보 가려줘”",
            "Do not redact the personal information", "Can you explain how to hide my email?", "Can you not hide my email?",
            "why redact PII?",
            "open Wi-Fi settings",
        ).forEach { assertFalse(it, isChatRedactionRequest(it, imageAttached = true)) }
    }
}
