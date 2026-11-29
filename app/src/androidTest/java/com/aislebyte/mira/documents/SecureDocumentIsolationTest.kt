package com.aislebyte.mira.documents

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SecureDocumentIsolationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun syntheticPlainTextCrossesOnlyTheIsolatedReader() {
        val info = context.packageManager.getServiceInfo(ComponentName(context, SecureDocumentService::class.java), 0)
        assertFalse(info.exported)
        assertTrue(info.flags and ServiceInfo.FLAG_ISOLATED_PROCESS != 0)

        val expected = "Private demo text\n안녕하세요."
        val output = usingFile(".txt", { it.writeText(expected) })
        assertTrue(output is DocumentExtraction.Content)
        output as DocumentExtraction.Content
        assertFalse(output.pdf)
        assertEquals(listOf(expected), output.sources)
    }

    @Test fun syntheticPdfPreservesItsSourcePage() {
        assumeTrue(Build.VERSION.SDK_INT >= 35)
        val output = usingFile(".pdf", { outputFile ->
            withPdfDocument { pdf ->
                val blank = pdf.startPage(PdfDocument.PageInfo.Builder(260, 120, 1).create())
                pdf.finishPage(blank)
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(260, 120, 2).create())
                page.canvas.drawText("Synthetic review evidence", 16f, 36f, Paint().apply { textSize = 14f })
                pdf.finishPage(page)
                outputFile.outputStream().use(pdf::writeTo)
            }
        })
        assertTrue(output is DocumentExtraction.Content)
        output as DocumentExtraction.Content
        assertTrue(output.pdf)
        assertFalse("A PDF without images needs no image caveat", output.uncheckedImages)
        val review = buildDocumentReview(output.sources, pdf = true)
        assertEquals(listOf(1), review.blankPdfPages)
        assertEquals(2, review.evidence("synthetic").single().location)
    }

    @Test fun encryptedAndTextlessPdfStayUnavailable() {
        assumeTrue(Build.VERSION.SDK_INT >= 35)
        val encrypted = usingFile(".pdf", { it.writeText("%PDF-1.7\ntrailer<</#45ncrypt 1 0 R>>\n%%EOF") })
        assertEquals(DocumentIssue.ENCRYPTED_PDF, (encrypted as DocumentExtraction.Failure).issue)

        val scanned = usingFile(".pdf", { outputFile ->
            withPdfDocument { pdf ->
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(260, 120, 1).create())
                page.canvas.drawRect(16f, 16f, 240f, 100f, Paint())
                pdf.finishPage(page)
                outputFile.outputStream().use(pdf::writeTo)
            }
        })
        assertEquals(DocumentIssue.NO_TEXT, (scanned as DocumentExtraction.Failure).issue)
    }

    @Test fun numberedScanSuppliesKoreanAndEnglishEvidenceAtTheCorrectPage() {
        assumeTrue(Build.VERSION.SDK_INT >= 35)
        val output = usingFile(".pdf", { outputFile ->
            withPdfDocument { pdf ->
                val plain = pdf.startPage(PdfDocument.PageInfo.Builder(480, 180, 1).create())
                plain.canvas.drawText("Original text layer", 24f, 44f, Paint().apply { textSize = 28f })
                pdf.finishPage(plain)
                val image = Bitmap.createBitmap(480, 180, Bitmap.Config.ARGB_8888)
                val scan = pdf.startPage(PdfDocument.PageInfo.Builder(480, 180, 2).create())
                try {
                    val scanCanvas = Canvas(image)
                    scanCanvas.drawColor(Color.WHITE)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 34f; color = Color.BLACK }
                    scanCanvas.drawText("Orchard evidence", 20f, 54f, paint)
                    scanCanvas.drawText("보안 문서 확인", 20f, 115f, paint)
                    scan.canvas.drawBitmap(image, 0f, 0f, null)
                    scan.canvas.drawText("2", 455f, 170f, Paint().apply { textSize = 12f })
                    pdf.finishPage(scan)
                    outputFile.outputStream().use(pdf::writeTo)
                } finally {
                    image.recycle()
                }
            }
        })
        assertTrue(output is DocumentExtraction.Content)
        output as DocumentExtraction.Content
        assertTrue(output.sources[0].contains("Original text layer"))
        assertTrue(output.sources[1].replace(" ", "").contains("보안문서확인"))
        assertTrue(output.sources[1].lineSequence().any { it.trim() == "2" })
        val review = buildDocumentReview(output.sources, output.pdf, output.ocrPages, output.unreadOcrPages)
        assertEquals(listOf(2), review.ocrPdfPages)
        assertTrue(review.unreadOcrPages.isEmpty())
        assertEquals(2, review.evidence("orchard").single().location)
    }

    @Test fun untaggedImagesBesideBodyTextAreReportedAsUnchecked() {
        assumeTrue(Build.VERSION.SDK_INT >= 35)
        val image = Bitmap.createBitmap(200, 60, Bitmap.Config.ARGB_8888)
        val output = try {
            Canvas(image).apply {
                drawColor(Color.WHITE)
                drawText("Scanned part", 10f, 40f, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 28f; color = Color.BLACK })
            }
            usingFile(".pdf", { outputFile ->
                withPdfDocument { pdf ->
                    for (number in 1..2) {
                        val page = pdf.startPage(PdfDocument.PageInfo.Builder(260, 160, number).create())
                        page.canvas.drawText("Digital body $number", 16f, 30f, Paint().apply { textSize = 14f })
                        page.canvas.drawBitmap(image, 20f, 60f, null)
                        pdf.finishPage(page)
                    }
                    outputFile.outputStream().use(pdf::writeTo)
                }
            })
        } finally {
            image.recycle()
        }
        assertTrue(output is DocumentExtraction.Content)
        output as DocumentExtraction.Content
        assertTrue("An image the reader did not recognize must be disclosed", output.uncheckedImages)
        assertTrue(output.sources[1].contains("Digital body 2"))
    }

    @Test fun chooserRequestsOnlyLocalReadAccessAndRejectsOtherProviders() = runBlocking {
        val intent = ChooseLocalDocument().createIntent(context, Unit)
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.action)
        assertTrue(intent.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false))
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertFalse(intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0)
        assertFalse(intent.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION != 0)

        val result = reviewLocalDocument(context, Uri.parse("content://example.invalid/documents/document/hidden"))
        assertEquals(DocumentIssue.LOCAL_FILES_ONLY, (result as DocumentReviewResult.Failure).issue)
        val ungrantedShare = reviewLocalDocument(
            context, Uri.parse("content://example.invalid/document/hidden"), acceptedShare = true,
        )
        assertEquals(DocumentIssue.LOCAL_FILES_ONLY, (ungrantedShare as DocumentReviewResult.Failure).issue)

        val mediaAuthority = "com.android.providers.media.documents"
        if (context.packageManager.resolveContentProvider(mediaAuthority, 0) != null) {
            val missing = reviewLocalDocument(context, Uri.parse("content://$mediaAuthority/document/document:0"))
            assertEquals(DocumentIssue.INVALID_FILE, (missing as DocumentReviewResult.Failure).issue)
        }
    }

    private inline fun withPdfDocument(write: (PdfDocument) -> Unit) {
        val pdf = PdfDocument()
        try {
            write(pdf)
        } finally {
            pdf.close()
        }
    }

    private fun usingFile(extension: String, write: (File) -> Unit): DocumentExtraction = runBlocking {
        val file = File.createTempFile("synthetic_document_test", extension, context.cacheDir)
        try {
            write(file)
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use {
                withTimeout(DOCUMENT_TIMEOUT_MS) { readDocumentInIsolation(context, it) }
            }
        } finally {
            file.delete()
        }
    }
}