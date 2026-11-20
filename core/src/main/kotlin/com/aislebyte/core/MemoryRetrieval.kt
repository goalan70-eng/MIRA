package com.aislebyte.core

import java.text.Normalizer
import java.util.Locale

/** Deterministic local lexical recall. No embedding, model call or inferred fact extraction. */
object MemoryRetrieval {
    private val words = Regex("[\\p{L}\\p{N}]+(?:['’][\\p{L}\\p{N}]+)*(?:[+#]+)?")
    // Deliberately limited: not a general Korean morphological analyzer.
    // Avoid stripping 이/가/도, which are also common endings of nouns.
    private val particles = listOf("으로", "에서", "에게", "한테", "까지", "부터", "처럼", "보다", "은", "는", "을", "를", "에")
    private val noise = setOf(
        "나", "나는", "내", "내가", "저", "저는", "제가", "너", "넌", "기억", "기억나", "기억해", "기억하니", "기억하나요",
        "알려줘", "알려줄래", "전에", "예전", "이전", "무엇", "무슨", "어떤", "뭐", "뭘", "대해", "관해", "좀",
        "좋아해", "좋아하는", "좋아하", "좋아", "선호하는", "말했지", "말했어", "있어", "있지",
        "i", "my", "me", "mine", "you", "your", "what", "which", "is", "was", "do", "did", "does", "am", "are",
        "have", "has", "had", "the", "a", "an", "and", "or", "to", "of", "about", "remember", "recall", "tell", "please",
        "like", "liked", "love", "loved", "favorite", "prefer", "not", "never", "don't", "didn't", "can't", "cannot",
    )
    private fun normalized(text: String) = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT).replace('’', '\'')
    private fun terms(text: String): Set<String> = words.findAll(normalized(text)).map { match ->
        var word = match.value
        if (word !in noise) repeat(2) {
            val particle = particles.firstOrNull { word.endsWith(it) && word.length - it.length >= 2 }
            if (particle != null) word = word.dropLast(particle.length)
        }
        word
    }.filter { it.length >= 2 && it !in noise }.toSet()

    fun search(data: StoredData, query: String, limit: Int = 4): List<Memory> {
        val maximum = limit.coerceIn(0, 8)
        if (!data.consent.history || !data.consent.memory || !data.consent.recall || maximum == 0) return emptyList()
        val queryTerms = terms(query)
        if (queryTerms.isEmpty()) return emptyList()
        val evidence = data.activeMemoryEvidence
        return evidence.memories.values.asSequence()
            .map { it to terms(it.text).intersect(queryTerms).size }.filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<Memory, Int>> { it.second }
                .thenByDescending { it.first.revision }
                .thenByDescending { evidence.sources[it.first.sourceMessageId]?.turn ?: Long.MIN_VALUE }
                .thenBy { it.first.id })
            .map { it.first }
            .distinctBy { it.sourceMessageId }
            .distinctBy { normalized(it.text).trim().replace(Regex("\\s+"), " ") }
            .take(maximum).toList()
    }

    internal data class RecallEvidence(val sources: Map<String, Message>, val memories: Map<String, Memory>)

    internal fun activeEvidence(data: StoredData): RecallEvidence {
        if (!data.consent.history || !data.consent.memory || !data.consent.recall || data.memories.isEmpty()) {
            return RecallEvidence(emptyMap(), emptyMap())
        }
        val sources = data.messages.groupBy { it.id }.mapNotNull { (id, records) -> records.singleOrNull()?.let { id to it } }.toMap()
        val candidates = data.memories.groupBy { it.id }.values.mapNotNull { it.singleOrNull() }.filter { memory ->
            val source = sources[memory.sourceMessageId]
            memory.id.isNotBlank() && memory.sourceMessageId.isNotBlank() && memory.text.isNotBlank() && memory.revision >= 0 &&
                memory.ownerId == data.ownerId && memory.evidence == Evidence.USER_STATEMENT &&
                source != null && source.isMemorySource && source.text == memory.text
        }
        val byId = candidates.associateBy { it.id }
        val superseded = candidates.mapNotNull { replacement ->
            replacement.supersedes?.takeIf { oldId -> byId[oldId]?.let { replacement.revision > it.revision } == true }
        }.toSet()
        return RecallEvidence(sources, byId - superseded)
    }
}
