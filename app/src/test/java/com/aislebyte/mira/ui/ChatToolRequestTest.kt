package com.aislebyte.mira.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatToolRequestTest {
    @Test fun aPrivateReviewRequestTakesPrecedenceOverAnOptionalGame() {
        for (text in listOf("내 PDF를 요약해줘. 클라우드로 퀴즈 게임 만들어줘",
                "내 문서를 검토하고 게임 만들어줘", "Make a cloud game. Summarize my PDF.")) {
            assertEquals(text, ChatToolRequest.DOCUMENT, matchChatToolRequest(text, false))
        }
        assertNull(matchChatToolRequest("Make a game about delivering documents.", false))
    }

    @Test fun galleryToolsAndDocumentContextStayDistinct() {
        val people = "내 사진에서 같은 사람 찾아줘"
        val duplicates = "내 갤러리에서 중복 사진 찾아줘"
        assertEquals(ChatToolRequest.PERSON_PHOTOS, matchChatToolRequest(people, false))
        assertEquals(ChatToolRequest.PERSON_PHOTOS, matchChatToolRequest("인물 사진 정리해줘", false))
        assertEquals(ChatToolRequest.DUPLICATE_PHOTOS, matchChatToolRequest(duplicates, false))
        val scaled = CaptureLibrary.scaleScreenshotLines(
            listOf(
                ScreenshotTextLine(
                    text = "010-1234-5678",
                    bounds = ScreenshotBounds(100f, 200f, 400f, 260f),
                    words = listOf(ScreenshotTextWord("010-1234-5678", ScreenshotBounds(100f, 200f, 400f, 260f))),
                    blockIndex = 0,
                ),
            ),
            0.5f,
            0.5f,
        )
        assertEquals(ScreenshotBounds(50f, 100f, 200f, 130f), scaled.single().bounds)
        assertEquals(ScreenshotBounds(50f, 100f, 200f, 130f), scaled.single().words.single().bounds)
        assertEquals(TerminalCommand.Unknown("/export lst"), parseTerminalCommand("/export lst"))
        assertEquals(false, isCaptureQuestion(people))
        assertEquals(false, isCaptureQuestion(duplicates))
        assertNull(matchChatToolRequest("로그 파일 분석해줘", false))
        assertNull(matchChatToolRequest("파이썬 파일 읽어줘", false))
        assertEquals(ChatToolRequest.DOCUMENT, matchChatToolRequest("핵심 내용 요약해줘", true))
    }

    @Test fun exactDuplicateCleanupNeedsAnExplicitPhotoRequest() {
        listOf("중복 사진 정리해줘", "똑같이 저장된 사진 좀 정리해줘", "같은 사진 찾아줘", "사진 중복 확인해줘",
            "완전히 같은 사진을 보여 주세요", "내 중복된 사진들을 삭제해 줄래?", "Find duplicate photos",
            "Could you show me my exact duplicate pictures?", "Check for identical images, please.").forEach {
            assertEquals(it, ChatToolRequest.DUPLICATE_PHOTOS, matchChatToolRequest(it, false))
            assertNull(it, matchChatToolRequest(it, true))
        }
    }

    @Test fun discussionRefusalsAndUnsupportedPhotoFiltersStayInDialogue() {
        listOf("중복 사진 정리 기능의 장단점을 설명해줘", "중복 사진 정리는 싫어", "중복 사진 정리하지 마",
            "같은 사람이 나온 사진 찾아줘", "비슷한 사진 찾아줘", "어제 찍은 중복 사진 찾아줘",
            "중복 사진 중에서 스크린샷만 찾아줘", "중복 사진 찾아줘, 여행 앨범만",
            "Don't remove duplicate photos", "Find duplicate photos from yesterday",
            "Find duplicate photos only in my vacation album", "Find duplicate photos is the name of the feature").forEach {
            assertNull(it, matchChatToolRequest(it, false))
            assertNull(it, matchChatToolRequest(it, true))
        }
    }
    @Test fun routesDirectKoreanAndEnglishDocumentRequests() {
        listOf("보안 문서 검토", "이 문서 검토해줘", "PDF 요약해 줄래?", "문서 검토는 어떻게 해?",
            "첨부한 파일에서 개인정보 찾아줘", "Could you summarize this PDF?",
            "How do I review a local document?", "이 파일 봐줘", "PDF를 요약할 수 있어?",
            "Would you take a look at the attached document?").forEach {
            assertEquals(it, ChatToolRequest.DOCUMENT, matchChatToolRequest(it, documentAttached = false))
        }
        listOf("", "요약해줘", "봐줘", "첨부한 거 살펴봐줘", "Can you summarize it?", "Review", "민감정보 확인해줘").forEach {
            assertEquals(it, ChatToolRequest.DOCUMENT, matchChatToolRequest(it, documentAttached = true))
        }
    }

    @Test fun supportedMiraSettingsResolveToReadOnlyNavigation() {
        mapOf(
            "MIRA 설정 어디에 있어?" to ChatToolRequest.APP_SETTINGS,
            "대화 저장을 끄려면 어떻게 해?" to ChatToolRequest.PRIVACY,
            "기억 관리 열어줘" to ChatToolRequest.MEMORIES,
            "음성 진단 어디에서 해?" to ChatToolRequest.DIAGNOSTICS,
            "음성 대화 설정 열어줘" to ChatToolRequest.VOICE,
            "채팅 글꼴 바꿔줘" to ChatToolRequest.APPEARANCE,
            "MIRA 언어 바꾸는 법" to ChatToolRequest.LANGUAGE,
            "Where are MIRA settings?" to ChatToolRequest.APP_SETTINGS,
            "How do I turn off chat history?" to ChatToolRequest.PRIVACY,
            "Open voice diagnostics" to ChatToolRequest.DIAGNOSTICS,
            "집중 알림 브리핑 열어줘" to ChatToolRequest.BRIEFING,
            "Show notification briefing" to ChatToolRequest.BRIEFING,
            "로그에서 비밀키를 가려줘" to ChatToolRequest.SHARE_FILTER,
            "Redact my logs" to ChatToolRequest.SHARE_FILTER,
        ).forEach { (text, tool) ->
            assertEquals(text, tool, matchChatToolRequest(text, documentAttached = false))
            assertNull(text, matchChatToolRequest(text, documentAttached = true))
        }
    }

    @Test fun unrelatedNegatedQuotedAndUnsupportedRequestsRemainOutsideTheseTools() {
        listOf("PDF를 요약하는 AI 앱을 추천해줘", "보안 문서가 뭐야?", "내가 오늘 본 문서가 재미있었어",
            "이 문서 검토하지 마", "만약 PDF를 요약해줘라고 하면?", "\"이 문서 검토해줘\"",
            "와이파이 설정 열어줘", "블루투스 설정 어디야?", "My other chatbot settings are confusing",
            "Write a review of a novel", "Don't review the PDF", "Please do not summarize this PDF",
            "Please translate this document", "오늘 기분은 어때?").forEach {
            assertNull(it, matchChatToolRequest(it, documentAttached = false))
            assertNull(it, matchChatToolRequest(it, documentAttached = true))
        }
    }
}
