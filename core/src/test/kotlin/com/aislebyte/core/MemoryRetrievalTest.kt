package com.aislebyte.core

import org.junit.Assert.*
import org.junit.Test

class MemoryRetrievalTest {
    private fun data(vararg texts: String): StoredData {
        val messages = texts.mapIndexed { i, text -> Message("s$i", i + 1L, Role.USER, text) }
        return StoredData(messages = messages, memories = messages.mapIndexed { i, m -> Memory("m$i", "local", m.id, m.text, revision = i + 1L) }, consent = Consent(history = true, memory = true, recall = true))
    }
    @Test fun koreanParticlesAndPunctuationMatchTheSameTopic() {
        val d = data("보리차를 따뜻하게 마셔", "나는 커피를 마시지 않아")
        assertEquals(listOf("m0"), MemoryRetrieval.search(d, "보리차는? 기억나?").map { it.id })
        assertEquals(listOf("m1"), MemoryRetrieval.search(d, "커피에 대해 알려줘").map { it.id })
        assertEquals(listOf("m0"), MemoryRetrieval.search(d, "보리차에는?").map { it.id })
    }
    @Test fun englishTokensDoNotMatchInsideUnrelatedWords() {
        val d = data("I enjoy teaching", "I prefer tea", "I have a scar", "My car is blue")
        assertEquals(listOf("m1"), MemoryRetrieval.search(d, "tea?").map { it.id })
        assertEquals(listOf("m3"), MemoryRetrieval.search(d, "car").map { it.id })
    }
    @Test fun unicodeWidthAndMixedLanguageParticlesAreNormalized() {
        val d = data("Rust를 배우고 있어")
        assertEquals(listOf("m0"), MemoryRetrieval.search(d, "ＲＵＳＴ？").map { it.id })
    }
    @Test fun genericQuestionWordsCannotPullUnrelatedPreferences() {
        val d = data("나는 커피를 좋아해", "나는 산책을 좋아해")
        assertTrue(MemoryRetrieval.search(d, "나는 자전거를 좋아해").isEmpty())
        assertTrue(MemoryRetrieval.search(d, "기억나? 알려줘").isEmpty())
        assertEquals(listOf("m0"), MemoryRetrieval.search(d, "커피를 좋아해?").map { it.id })
        assertTrue(MemoryRetrieval.search(data("커피를 선호하는 편이야"), "자전거를 선호하는").isEmpty())
        assertEquals(listOf("m0"), MemoryRetrieval.search(data("선호는 함께 공부하는 친구야"), "선호는?").map { it.id })
    }
    @Test fun tiedResultsAreNewestFirstAndIndependentOfInputOrder() {
        val d = data("커피를 오전에 마셔", "커피를 오후에는 마시지 않아")
        val expected = listOf("m1", "m0")
        assertEquals(expected, MemoryRetrieval.search(d, "커피").map { it.id })
        assertEquals(expected, MemoryRetrieval.search(d.copy(memories = d.memories.reversed(), messages = d.messages.reversed()), "커피").map { it.id })
    }
    @Test fun duplicateFactsAndSourcesDoNotCrowdOutDistinctEvidence() {
        val d = data("커피를 오전에 마셔", "커피를 오후에는 마시지 않아")
        val duplicates = (1..6).map { d.memories[1].copy(id = "duplicate$it", revision = it + 2L) }
        val found = MemoryRetrieval.search(d.copy(memories = duplicates + d.memories), "커피", 2)
        assertEquals(2, found.size); assertEquals(setOf("s0", "s1"), found.map { it.sourceMessageId }.toSet())
    }
    @Test fun allThreeRecallPermissionsAreRequiredEvenForInconsistentSnapshots() {
        val d = data("보리차를 좋아해")
        for (c in listOf(d.consent.copy(history = false), d.consent.copy(memory = false), d.consent.copy(recall = false))) {
            assertTrue(MemoryRetrieval.search(d.copy(consent = c), "보리차").isEmpty())
        }
    }
    @Test fun validExplicitCorrectionSuppressesItsPreviousVersion() {
        val d = data("보리차를 좋아해", "녹차를 좋아해")
        val corrected = d.memories[1].copy(supersedes = "m0")
        val correctedData = d.copy(memories = listOf(d.memories[0], corrected))
        assertTrue(MemoryRetrieval.search(correctedData, "보리차").isEmpty())
        assertEquals(listOf(corrected), MemoryRetrieval.search(correctedData, "녹차"))
    }
    @Test fun unauthorizedOrOlderSupersessionCannotHideAUserStatement() {
        val d = data("보리차를 좋아해", "녹차를 좋아해")
        for (invalid in listOf(d.memories[1].copy(ownerId = "other", supersedes = "m0"), d.memories[1].copy(evidence = Evidence.AI_INFERENCE, supersedes = "m0"), d.memories[1].copy(revision = 0, supersedes = "m0"))) {
            assertEquals(listOf("m0"), MemoryRetrieval.search(d.copy(memories = listOf(d.memories[0], invalid)), "보리차").map { it.id })
        }
    }
    @Test fun ambiguousSourceIdsFailClosedRatherThanChoosingTheLastRecord() {
        val d = data("커피를 좋아해")
        val duplicate = d.messages.single().copy(text = "다른 합성 발언")
        assertTrue(MemoryRetrieval.search(d.copy(messages = listOf(duplicate) + d.messages), "커피").isEmpty())
    }
}
