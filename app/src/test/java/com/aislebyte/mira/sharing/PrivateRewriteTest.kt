package com.aislebyte.mira.sharing

import org.junit.Assert.*
import org.junit.Test

class PrivateRewriteTest {
    @Test fun replacesRepeatedNamesConsistentlyAndPreservesTheQuestion() {
        val source = "민서가 민서에게 보낸 오로라 견적은 얼마야?"
        val terms = PrivateRewrite.modelTerms(source, "PERSON|민서\nPROJECT|오로라")!!
        assertEquals("[담당자 1]가 [담당자 1]에게 보낸 [프로젝트 1] 견적은 얼마야?",
            PrivateRewrite.render(source, terms, true))
        assertEquals(source, PrivateRewrite.render(source, emptyList(), false))
    }

    @Test fun limitsModelOutputToExactSourceTermsAndKnownLabels() {
        val source = "Call Mina about Atlas."
        assertNull(PrivateRewrite.modelTerms(source, "PERSON|Mina\nPROJECT|Unknown"))
        assertNull(PrivateRewrite.modelTerms(source, "EXECUTE|Mina"))
        assertNull(PrivateRewrite.modelTerms(source, ""))
        assertTrue(PrivateRewrite.modelTerms(source, "NONE")!!.isEmpty())
    }

    @Test fun masksRuleMatchesAndWholeOverlapsWithoutLeavingFragments() {
        val source = "Contact mina@example.com or 010-1234-5678. ABCDE test."
        val terms = PrivateRewrite.rules(source) + listOf(Term("ABC", Kind.OTHER), Term("CDE", Kind.OTHER))
        val output = PrivateRewrite.render(source, terms, false)
        assertEquals("Contact [Email 1] or [Phone 1]. [Private 1] test.", output)
    }

    @Test fun contextualNamesUseWordBoundariesAndShareLabelsAcrossCaseVariants() {
        val source = "Annual JoAnn Ann2 Ann_team ÉAnn (Ann), ANN's ann. Ann에게 Mina met MINA."
        val terms = PrivateRewrite.modelTerms(source, "PERSON|Ann\nPERSON|ANN\nPERSON|Mina")!!
        assertEquals(2, terms.size)
        assertEquals("Annual JoAnn Ann2 Ann_team ÉAnn ([Person 1]), [Person 1]'s [Person 1]. [Person 1]에게 [Person 2] met [Person 2].",
            PrivateRewrite.render(source, terms, false))
        assertTrue(PrivateRewrite.modelTerms("Annual report", "PERSON|Ann")!!.isEmpty())
        val mixed = PrivateRewrite.modelTerms("Annual report for Mina", "PERSON|Ann\nPERSON|Mina")!!
        assertEquals("Annual report for [Person 1]", PrivateRewrite.render("Annual report for Mina", mixed, false))
    }

    @Test fun organizationAndProjectAliasesPreserveWordsAndExistingPlaceholders() {
        val source = "[Project 1] North Star, NORTH STAR, North Starlight. Acme ACME Acmeology"
        val terms = PrivateRewrite.modelTerms(source, "PROJECT|North Star\nORG|Acme")!!
        assertEquals("[Project 1] [Project 2], [Project 2], North Starlight. [Organization 1] [Organization 1] Acmeology",
            PrivateRewrite.render(source, terms, false))
    }

    @Test fun manualWholeNamesAndDeliberatelySelectedFragmentsUseTheirOwnRanges() {
        val source = "Annual Ann ANN ABCDE"
        val name = PrivateRewrite.manualTerm(source, 6, 11)!!
        val partial = PrivateRewrite.manualTerm(source, 0, 3)!!
        assertEquals("Annual [Private 1] [Private 1] ABCDE", PrivateRewrite.render(source, listOf(name), false))
        assertEquals("[Private 1]ual [Private 1] ANN ABCDE", PrivateRewrite.render(source, listOf(partial), false))
        val first = PrivateRewrite.manualTerm(source, 15, 18)!!
        val second = PrivateRewrite.manualTerm(source, 17, 20)!!
        assertEquals("Annual Ann ANN [Private 1]", PrivateRewrite.render(source, listOf(first, second), false))
    }

    @Test fun rejectsOversizedInputWithoutSilentlyTruncating() {
        assertTrue(PrivateRewrite.accepts("메일 한 단락"))
        assertFalse(PrivateRewrite.accepts("가".repeat(2400)))
        assertFalse(PrivateRewrite.accepts(" \n "))
    }
}
