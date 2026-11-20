package com.aislebyte.mira.photos

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BreakupDisclosureTest {
    @Test fun recognizesDirectKoreanAndEnglishBreakups() {
        listOf(
            "연인과 헤어졌어",
            "나 오늘 여자친구랑 헤어졌어요.",
            "사실 오래 만난 남자친구와 헤어졌어. 마음이 힘들어.",
            "나 헤어졌어",
            "애인과 이별했어요",
            "남친이랑 끝났어",
            "I just broke up with my girlfriend.",
            "My partner and I broke up last night.",
            "My boyfriend broke up with me.",
            "We broke up. I feel lost.",
        ).forEach { assertTrue(it, isPersonalBreakupDisclosure(it)) }
    }

    @Test fun leavesOtherPeoplesStoriesQuestionsAndUnrelatedChatAlone() {
        listOf(
            "친구가 여친이랑 헤어졌어",
            "주인공은 남친과 헤어졌어.",
            "친구랑 헤어졌어",
            "애인이랑 헤어졌어?",
            "애인이랑 헤어지고 싶어",
            "연인과 헤어진 적 없어",
            "만약 연인과 헤어졌다면?",
            "소설 대사야. 나 여자친구랑 헤어졌어.",
            "친구가 ‘나 헤어졌어’라고 했어.",
            "“여자친구랑 헤어졌어”를 번역해줘",
            "I might break up with my partner.",
            "My sister broke up with her boyfriend.",
            "Imagine this. I just broke up.",
            "Did you break up with your boyfriend?",
            "오늘 뭐 할까?",
        ).forEach { assertFalse(it, isPersonalBreakupDisclosure(it)) }
    }
}
