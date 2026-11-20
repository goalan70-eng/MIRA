package com.aislebyte.core

import org.junit.Assert.*
import org.junit.Test

class MemoryPromptTest {
    private fun prompt(memories: List<Memory>) = DialoguePrompt.build(DialogueContext(Stage.COMPANION, Language.KO,
        listOf(Message("now", 100, Role.USER, "보리차는 기억나?")), memories, false))
    @Test fun oversizedEvidenceIsSkippedAndLaterCompleteStatementsStillFit() {
        val memories = (1..3).map { Memory("long$it", "local", "source$it", "OVERSIZED_EVIDENCE_$it " + "긴 진술 ".repeat(300)) } +
            Memory("short", "local", "old-source", "보리차를 따뜻하게 마셔")
        val p = prompt(memories)
        assertTrue(p.contains("보리차를 따뜻하게 마셔")); assertTrue(p.contains("old-source"))
        assertFalse(p.contains("OVERSIZED_EVIDENCE"))
        assertTrue(p.toByteArray(Charsets.UTF_8).size <= 3072)
    }
    @Test fun aSourceReferenceMustBeCompleteRatherThanAliasedByTruncation() {
        val p = prompt(listOf(Memory("source-ref-test", "local", "x".repeat(200), "REFERENCE_ALIAS_SENTINEL")))
        assertFalse(p.contains("REFERENCE_ALIAS_SENTINEL"))
    }
}
