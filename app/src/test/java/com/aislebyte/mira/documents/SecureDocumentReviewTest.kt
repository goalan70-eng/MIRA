package com.aislebyte.mira.documents

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureDocumentReviewTest {
    @Test fun encryptionMarkerInContentIsNotTrailerMetadata() {
        val literal = """<< /Title (PDF /Encrypt documentation) >>
            |stream
            |BT (example /Encrypt 3 0 R) Tj ET
            |endstream
            |% /Encrypt in a comment
            |trailer << /Root 1 0 R >>""".trimMargin()
        assertFalse(hasPdfEncryptionMarker(literal.toByteArray()))
        assertTrue(hasPdfEncryptionMarker((literal + "\ntrailer << /#45ncrypt 3 0 R >>").toByteArray()))
        assertTrue(hasPdfEncryptionMarker("1 0 obj << /Type /XRef /Encrypt 3 0 R >>".toByteArray()))
    }

    @Test fun imageObjectsAreFoundWithoutAlternativeText() {
        for (marker in listOf("<< /Type /XObject /Subtype /Image /Width 2 >>", "<</Subtype/Image>>", "/Subtype\r\n/Image/BitsPerComponent 8")) {
            assertTrue(marker, hasPdfImageObject("%PDF-1.7\n$marker\nstream\n\u00ff\u0000endstream".toByteArray(Charsets.ISO_8859_1)))
        }
        for (other in listOf("<< /Subtype /Form >>", "<< /Subtype /ImageMask >>", "(Image) /Type /Page", "")) {
            assertFalse(other, hasPdfImageObject(other.toByteArray()))
        }
        assertTrue(buildDocumentReview(listOf("Body"), pdf = true, uncheckedImages = true).uncheckedImages)
        assertFalse(buildDocumentReview(listOf("Body"), pdf = true).uncheckedImages)
    }

    @Test fun summaryAndEvidenceRetainSourceLocations() {
        val first = "The release schedule depends on the final approval of the review team."
        val next = "The signed release agreement stays in local storage for review."
        val review = buildDocumentReview(listOf(first, "\n$next"), pdf = true)

        assertEquals(listOf(DocumentQuote(1, first), DocumentQuote(2, next)), review.summary)
        assertEquals(listOf(DocumentQuote(1, first), DocumentQuote(2, next)), review.evidence("release"))
        assertTrue("release" in review.keywords)
    }

    @Test fun plainTextLocationsUseOriginalLineNumbers() {
        val review = buildDocumentReview(listOf("Release date approval\n\nRelease schedule"), pdf = false)

        assertEquals(listOf(1, 3), review.evidence("release").map { it.location })
        assertTrue(review.evidence("lease").isEmpty())
    }

    @Test fun sensitiveIndicatorsReportLocationsWithoutStoringMatchedValues() {
        val review = buildDocumentReview(
            listOf("Contact example@example.org or 010-1234-5678.\nReference 900101-1234567.\nPhone 010-2345-6789."),
            pdf = false,
        )
        val indicators = review.indicators.associateBy { it.kind }

        assertEquals(listOf(1, 3), indicators.getValue(DocumentIndicatorKind.PHONE).locations)
        assertEquals(listOf(2), indicators.getValue(DocumentIndicatorKind.KOREAN_ID).locations)
        assertEquals(listOf(1), indicators.getValue(DocumentIndicatorKind.EMAIL).locations)
        assertFalse(indicators.toString().contains("example@example.org"))
    }

    @Test fun skippedScansRemainSeparateFromRecognizedAndBlankPages() {
        val review = buildDocumentReview(
            listOf("Original layer", "OCR source excerpt", "", ""),
            pdf = true,
            ocrPages = listOf(2),
            unreadOcrPages = listOf(4),
        )

        assertEquals(4, review.sourceCount)
        assertEquals(listOf(2), review.ocrPdfPages)
        assertEquals(listOf(3), review.blankPdfPages)
        assertEquals(listOf(4), review.unreadOcrPages)
        assertEquals(2, review.evidence("excerpt").single().location)
    }

    @Test fun blankPdfPagesAndStrictTextDecodingAreRecognized() {
        assertEquals(listOf(2), buildDocumentReview(listOf("First", "", "Third"), pdf = true).blankPdfPages)
        assertEquals("안녕하세요", decodePlainDocument(byteArrayOf(-1, -2) + "안녕하세요".toByteArray(Charsets.UTF_16LE)))
        assertEquals("plain", decodePlainDocument(byteArrayOf(-17, -69, -65) + "plain".toByteArray()))
        assertEquals(null, decodePlainDocument(byteArrayOf(-61, 40)))
        assertEquals(null, decodePlainDocument(byteArrayOf(65, 0, 66)))
    }
}