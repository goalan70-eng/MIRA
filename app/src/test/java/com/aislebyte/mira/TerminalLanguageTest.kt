package com.aislebyte.mira

import com.aislebyte.core.Language
import com.aislebyte.mira.ui.greetingLanguage
import com.aislebyte.mira.ui.requestedTerminalLanguage
import org.junit.Assert.*
import org.junit.Test

class TerminalLanguageTest {
    @Test fun firstGreetingRecognizesEnglishAndKoreanAndLeavesAmbiguityToUser() {
        for (s in listOf("안녕하세요!", "미라야, 반가워", "안녕 MIRA")) assertEquals(s, Language.KO, greetingLanguage(s))
        for (s in listOf("HELLO, MIRA", "Hi!", "Good morning.", "Hello, 미라!", "Hey 미라야")) assertEquals(s, Language.EN, greetingLanguage(s))
        for (s in listOf("MIRA", "👋", "OK", "こんにちは", "Hi, 안녕", "Comment traduire 'hello' en français ?", "How do I say hello?", "Comment traduire ‘안녕’ ?", "미라야", "this")) assertNull(s, greetingLanguage(s))
    }
    @Test fun explicitCommandsWorkInBothDirectionsWithoutMatchingOrdinaryDialogue() {
        for (s in listOf("한글로 대화하고 싶어", "한국어로 바꿔줘", "한국어로 대화해요", "I'd like to speak Korean", "Let's speak in Korean", "Switch to Korean, please."))
            assertEquals(s, Language.KO, requestedTerminalLanguage(s))
        for (s in listOf("영어로 대화하고 싶어", "영어로 말해 주세요", "I want to chat in English", "Please reply in English.", "Let's speak English!"))
            assertEquals(s, Language.EN, requestedTerminalLanguage(s))
        for (s in listOf("영어로 대화하고 싶다는 말을 번역해줘", "영어로 대화하고 싶지 않아", "How do I say 'switch to Korean'?", "Hello", "I study English", "Do you speak English?", "Can you speak English?", "I want to speak English at work"))
            assertNull(s, requestedTerminalLanguage(s))
    }
}
