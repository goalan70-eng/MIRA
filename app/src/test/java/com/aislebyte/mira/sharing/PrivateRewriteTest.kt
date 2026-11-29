package com.aislebyte.mira.sharing

import org.junit.Assert.*
import org.junit.Test

class PrivateRewriteTest {
    @Test fun labeledIbansAreFlaggedAndFullyMaskedWithoutEatingTheNextField() {
        val values = listOf("DE89 3704 0044 0532 0130 00", "GB82WEST12345698765432", "GB82\u00a0WEST\u00a01234\u00a05698\u00a07654\u00a032")
        for (value in values) {
            val source = "IBAN: $value; note"
            val review = com.aislebyte.mira.documents.buildDocumentReview(listOf(source), pdf = false)
            assertEquals(listOf(com.aislebyte.mira.documents.DocumentIndicatorKind.ACCOUNT), review.indicators.map { it.kind })
            assertEquals("[Account 1]; note", PrivateRewrite.render(source, PrivateRewrite.rules(source), false))
        }
    }

    @Test fun replacesRepeatedNamesConsistentlyAndPreservesTheQuestion() {
        val source = "민서가 민서에게 보낸 오로라 견적은 얼마야?"
        val terms = PrivateRewrite.modelTerms(source, "PERSON|민서\nPROJECT|오로라")!!
        assertEquals("[담당자 1]가 [담당자 1]에게 보낸 [프로젝트 1] 견적은 얼마야?",
            PrivateRewrite.render(source, terms, true))
        assertEquals(source, PrivateRewrite.render(source, emptyList(), false))
    }

    @Test fun limitsModelOutputToExactSourceTermsAndKnownLabels() {
        val source = "Call Mina about Atlas."
        val partial = PrivateRewrite.modelTermSuggestions(source, "PERSON|Mina\nPROJECT|Unknown")!!
        assertEquals("Mina", partial.value.single().text)
        assertFalse(partial.complete)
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
        assertTrue(PrivateRewrite.accepts("가".repeat(2400)))
        assertFalse(PrivateRewrite.acceptsModelInput("가".repeat(2400)))
        assertFalse(PrivateRewrite.accepts("x".repeat(PrivateRewrite.MAX_CHARS + 1)))
        assertFalse(PrivateRewrite.accepts("a\u0000b"))
        assertFalse(PrivateRewrite.accepts(" \n "))
    }

    @Test fun masksLogCredentialsAddressesAndPrivatePathsWhileKeepingLocationsAndMessages() {
        val source = listOf(
            "01 ERROR EACCES at /home/demo/private/tool.kt:47:3",
            """02 WARN File "C:\Users\Demo User\private stuff\memo.txt", line 91""",
            "03 Authorization: Bearer demo_token_abcdefgh HTTP 401",
            """04 {"x-api-key": "fixture with spaces", "status": 403}""",
            "05 010-0000-0000 / 배송 주소: 서울특별시 강남구 테스트로 12, 101동 202호",
            "06 OPENAI_API_KEY=fixturevalueabc ECONNRESET",
            "07 token sk-proj-demoFictitiousKey98765",
            "08 build failed at Module.kt:12",
        ).joinToString("\r\n")
        val draft = PrivateRewrite.render(source, PrivateRewrite.rules(source), false)
        listOf("demo/private", "Demo User", "demo_token", "fixture", "010-0000", "테스트로", "202호",
            "demoFictitious").forEach { assertFalse(it, draft.contains(it)) }
        listOf("01 ERROR EACCES at [Path 1]:47:3", ", line 91", "Authorization: [Secret", "HTTP 401",
            """"status": 403""", "OPENAI_API_KEY=", "ECONNRESET", "08 build failed at Module.kt:12")
            .forEach { assertTrue(it, draft.contains(it)) }
        assertEquals(source.split("\r\n").size, draft.split("\r\n").size)
    }

    @Test fun scansCompleteLongLogsAndPreservesLinesForManualMasks() {
        val log = "10 INFO waiting\r\n".repeat(600) + "11 api_key=fixtureLastSecret E_TIMEOUT"
        assertTrue(PrivateRewrite.accepts(log))
        assertFalse(PrivateRewrite.acceptsModelInput(log))
        assertNull(PrivateRewrite.modelTerms(log, "NONE"))
        assertTrue(runCatching { PrivateRewrite.prompt(log) }.isFailure)
        val draft = PrivateRewrite.render(log, PrivateRewrite.rules(log), false)
        assertEquals(log.substringBeforeLast("fixtureLastSecret"), draft.substringBeforeLast("[Secret"))
        assertTrue(draft.endsWith("E_TIMEOUT"))
        val manual = "1 START\nprivate\r\ndetail\n4 END"
        val term = PrivateRewrite.manualTerm(manual, manual.indexOf("private"), manual.indexOf("\n4"))!!
        assertEquals("1 START\n[Private 1]\r\n\n4 END", PrivateRewrite.render(manual, listOf(term), false))
    }

    @Test fun repeatedCredentialValuesAreMaskedEvenOutsideTheirHeaders() {
        val source = "api_key=demo_orchid91\nretry value: demo_orchid91\nnot-a-match: demo_orchid912\n" +
            "Authorization: Bearer demo_iris72\nrejected: demo_iris72"
        val terms = PrivateRewrite.rules(source)
        val draft = PrivateRewrite.render(source, terms, false)
        assertEquals("api_key=[Secret 1]\nretry value: [Secret 1]\nnot-a-match: demo_orchid912\n" +
            "Authorization: [Secret 2]\nrejected: [Secret 2]", draft)
        assertEquals(source, PrivateRewrite.render(source, emptyList(), false))
    }

    @Test fun detectsEchoOfCredentialInsideAnAlreadyMaskedAddress() {
        val source = "address: demo building, api_key=test_orchid_42\ndiagnostic: test_orchid_42"
        val terms = PrivateRewrite.rules(source)
        assertEquals("address: [Address 1]\ndiagnostic: [Secret 1]", PrivateRewrite.render(source, terms, false))
        assertEquals("address: demo building, api_key=[Secret 1]\ndiagnostic: [Secret 1]",
            PrivateRewrite.render(source, terms.filter { it.kind == Kind.SECRET }, false))
    }

    @Test fun queryCredentialEndsBeforeTheNextParameterAndItsEchoIsMasked() {
        for (url in listOf("/?api_key=", "/?format=json&access_token=")) {
            val source = "GET " + url + "fixtureOrchid&lang=en\nretry: fixtureOrchid"
            assertEquals("GET " + url + "[Secret 1]&lang=en\nretry: [Secret 1]",
                PrivateRewrite.render(source, PrivateRewrite.rules(source), false))
        }
        val chain = "GET /?api_key=Orchid&access_token=Violet#help\nretry: Orchid Violet"
        assertEquals("GET /?api_key=[Secret 1]&access_token=[Secret 2]#help\nretry: [Secret 1] [Secret 2]",
            PrivateRewrite.render(chain, PrivateRewrite.rules(chain), false))
        val literal = "password=Left&Right\nretry: Left&Right"
        assertEquals("password=[Secret 1]\nretry: [Secret 1]", PrivateRewrite.render(literal, PrivateRewrite.rules(literal), false))
    }

    @Test fun standaloneCredentialLabelMasksTheNextLineAndItsEchoWithoutChangingLineEndings() {
        for (eol in listOf("\n", "\r\n", "\r")) {
            val raw = listOf("API key:", "  \"fixtureOrchid\"", "retry: fixtureOrchid", "Contact demo@example.com").joinToString(eol)
            val expected = listOf("API key:", "  \"[Secret 1]\"", "retry: [Secret 1]", "Contact [Email 1]").joinToString(eol)
            assertEquals(expected, PrivateRewrite.render(raw, PrivateRewrite.rules(raw), false))
        }
        val source = "비밀번호：\n  Left & Right  \nretry: Left & Right"
        assertEquals("비밀번호：\n  [Secret 1]  \nretry: [Secret 1]",
            PrivateRewrite.render(source, PrivateRewrite.rules(source), false))
    }

    @Test fun unquotedStackFrameMasksPrivateFilenameWithSpacesAndRetainsLocation() {
        val source = "EIO at C:\\Users\\Demo User\\Work\\Private Client Notes.kt:41:7\nnext frame"
        assertEquals("EIO at [Path 1]:41:7\nnext frame",
            PrivateRewrite.render(source, PrivateRewrite.rules(source), false))
    }

    @Test fun eachDetectedValueCanBeReviewedInALogWithThousandsOfUniqueCredentials() {
        val source = (1..1400).joinToString("\n") { "api_key=fixture$it" }
        assertTrue(PrivateRewrite.accepts(source))
        val found = PrivateRewrite.rules(source)
        assertEquals(1400, found.size)
        val draft = PrivateRewrite.render(source, found, false)
        assertFalse(draft.contains("fixture"))
        assertTrue(draft.endsWith("api_key=[Secret 1400]"))
    }

    @Test fun masksEscapedAndUnterminatedQuotedValuesAndAndroidHomePaths() {
        val source = listOf("""{"api_key": "fake\"credential"}""", """password="cut off secret""",
            "Cookie: id=sample; session=fixture", "File /storage/emulated/0/DCIM/family.png:8",
            """C:\\Users\\Test User\\repo\\app.kt:22 EIO""", "ok").joinToString("\n")
        val draft = PrivateRewrite.render(source, PrivateRewrite.rules(source), false)
        listOf("credential", "cut off", "session", "family.png", "Test User").forEach {
            assertFalse(it, draft.contains(it))
        }
        assertTrue(draft.endsWith(":22 EIO\nok"))
        assertEquals(source.lines().size, draft.lines().size)
    }
}
