package com.aislebyte.mira

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import android.net.ConnectivityManager
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.mira.ui.CaptureExcerptSourceBounds
import com.aislebyte.mira.ui.CaptureHighlightSourceBounds
import com.aislebyte.mira.ui.CaptureLibrary
import com.aislebyte.mira.ui.CaptureLibraryPanel
import com.aislebyte.mira.ui.MiraCopy
import kotlinx.coroutines.CompletableDeferred
import com.aislebyte.mira.ui.findCaptureHits
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID

class CaptureLibraryOfflineTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MiraApplication
    private val resolver get() = app.contentResolver

    private fun fixture(name: String, line: String, photoDay: LocalDate? = null): Uri {
        val collection = if (photoDay == null) MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = requireNotNull(resolver.insert(collection, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, if (photoDay == null) "image/png" else "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, if (photoDay == null) "Download" else "Pictures")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }))
        val bitmap = Bitmap.createBitmap(1100, 620, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 60f }
            canvas.drawText(if (photoDay == null) "Arrival receipt" else "Plasma experiment", 60f, if (photoDay == null) 110f else 340f, paint)
            canvas.drawText(line, 60f, 420f, paint)
            val format = if (photoDay == null) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            requireNotNull(resolver.openOutputStream(uri)).use { check(bitmap.compress(format, 100, it)) }
            if (photoDay != null) requireNotNull(resolver.openFileDescriptor(uri, "rw")).use {
                val exif = ExifInterface(it.fileDescriptor)
                exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, photoDay.format(DateTimeFormatter.ofPattern("uuuu:MM:dd")) + " 14:30:00")
                exif.saveAttributes()
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            return uri
        } finally { bitmap.recycle() }
    }

    private fun openLibrary() {
        compose.onNodeWithTag("chat_tools").performClick()
        compose.onNodeWithTag("chat_open_captures").performClick()
        compose.waitUntil(15000) { compose.onAllNodes(hasTestTag("capture_add") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun removeFromResults(id: String) {
        val body = compose.onNodeWithTag("capture_body")
        // Storage deletion completes before the asynchronous lookup publishes the new lazy-list keys.
        compose.waitUntil(15_000) {
            body.fetchSemanticsNode().config[SemanticsProperties.IndexForKey](id) >= 0
        }
        body.performScrollToKey(id)
        val button = hasTestTag("capture_remove_$id") and isEnabled()
        compose.waitUntil(10_000) { compose.onAllNodes(button).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(button).performScrollTo().performClick()
    }

    private fun send(question: String) {
        compose.onNodeWithTag("chat_input").performTextReplacement(question)
        compose.onNodeWithTag("chat_input").performImeAction()
    }

    @Test fun relatedTermSearchOnlyDisplaysCurrentOcrAndDropsPendingResultsAfterRemoval() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifyOfflineCaptures") == "true")
        assertNull(app.getSystemService(ConnectivityManager::class.java).activeNetwork)
        val library = app.captureLibrary
        runBlocking { library.load() }
        check(library.entries.value.isEmpty()) { "Requires an empty test library" }
        val name = "MiraRelated-" + UUID.randomUUID().toString().take(8) + ".png"
        val uri = fixture(name, "Boarding gate: Z17")
        val requestStarted = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        try {
            compose.activityRule.scenario.onActivity { activity ->
                activity.setContent {
                    CaptureLibraryPanel(library, null, MiraCopy(true), suggestTerms = { query ->
                        if (query == "두번째 질문") {
                            requestStarted.complete(Unit)
                            release.await()
                        }
                        listOf("boarding gate")
                    }) {}
                }
            }
            compose.waitUntil(10000) { compose.onAllNodes(hasTestTag("capture_add") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("capture_add").performClick()
            compose.pickFromDownloads(name)
            compose.waitUntil(45000) { library.entries.value.isNotEmpty() }
            val item = library.entries.value.single()
            compose.onNodeWithTag("capture_query").performTextReplacement("비행기는 어디에서 타지")
            compose.onNodeWithTag("capture_query").performImeAction()
            compose.waitUntil(15000) { compose.onNodeWithTag("capture_suggest_terms").isDisplayed() }
            compose.onNodeWithTag("capture_suggest_terms").performClick()
            compose.waitUntil(15000) { compose.onNodeWithTag("capture_related_results").isDisplayed() }
            compose.onNodeWithTag("capture_hit_" + item.id).assertTextContains("Z17", substring = true)
            compose.onNodeWithTag("capture_query").performTextReplacement("두번째 질문")
            compose.onNodeWithTag("capture_query").performImeAction()
            compose.waitUntil(15000) { compose.onNodeWithTag("capture_suggest_terms").isDisplayed() }
            compose.onNodeWithTag("capture_suggest_terms").performClick()
            compose.waitUntil(10000) { requestStarted.isCompleted }
            runBlocking { library.remove(item.id) }
            release.complete(Unit)
            compose.waitUntil(10000) { compose.onNodeWithTag("capture_empty").isDisplayed() }
            compose.onNodeWithTag("capture_related_results").assertDoesNotExist()
            compose.onNodeWithTag("capture_highlight", useUnmergedTree = true).assertDoesNotExist()
            compose.onNodeWithTag("capture_hit_" + item.id).assertDoesNotExist()
        } finally {
            release.complete(Unit)
            runBlocking { library.entries.value.filter { it.name == name }.forEach { library.remove(it.id) } }
            resolver.delete(uri, null, null)
        }
    }

    @Test fun selectedNotePhotoUsesOriginalCaptureWeekAndHighlightsThePassageOffline() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifyOfflineCaptures") == "true")
        assertNull(app.getSystemService(ConnectivityManager::class.java).activeNetwork)
        val library = app.captureLibrary
        runBlocking { library.load() }
        check(library.entries.value.isEmpty()) { "Requires an empty test library" }
        val today = LocalDate.now()
        val photoDay = today.with(DayOfWeek.MONDAY).minusDays(2)
        val name = "LabNote-" + UUID.randomUUID().toString().take(8) + ".jpg"
        val uri = fixture(name, "Formula: E = hf", photoDay)
        val question = "지난주 촬영한 플라즈마 실험 공식이 있는 사진 찾아줘"
        try {
            // The other picker tests exercise DocumentsUI. Use this fixture's single owned Images row for EXIF/OCR.
            runBlocking { library.add(uri) }
            val item = library.entries.value.single()
            assertEquals(photoDay, item.capturedOn)
            val hit = runBlocking {
                val restored = CaptureLibrary(app)
                restored.load()
                findCaptureHits(question, restored.entries.value, today).single()
            }
            assertEquals(2, hit.passage.size)
            val vm = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
            compose.waitUntil(15000) { vm.state.value.loaded }
            send(question)
            compose.waitUntil(15000) { compose.onAllNodesWithTag("capture_highlight", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("capture_hit_" + item.id).assertTextContains("Plasma", substring = true)
            compose.onNodeWithTag("capture_hit_" + item.id).assertTextContains("Formula", substring = true)
            val box = compose.onNodeWithTag("capture_highlight", useUnmergedTree = true).fetchSemanticsNode().config[CaptureHighlightSourceBounds]
            assertEquals(hit.bounds, box)
            val crop = compose.onNodeWithTag("capture_excerpt", useUnmergedTree = true).fetchSemanticsNode().config[CaptureExcerptSourceBounds]
            assertTrue(crop.top <= box.top && crop.bottom >= box.bottom && crop.left <= box.left && crop.right >= box.right)
            compose.onNodeWithTag("capture_redact").performScrollTo().performClick()
            compose.waitUntil(20000) { compose.onNodeWithTag("redaction_ready").isDisplayed() }
            compose.onNodeWithTag("redaction_close").performClick()
            compose.onNodeWithTag("capture_library").assertIsDisplayed()
            removeFromResults(item.id)
            compose.waitUntil(10000) { library.entries.value.isEmpty() }
            runBlocking {
                val restored = CaptureLibrary(app)
                restored.load()
                assertTrue(findCaptureHits(question, restored.entries.value, today).isEmpty())
                assertNull(restored.image(item.id))
            }
            assertNull(app.getSystemService(ConnectivityManager::class.java).activeNetwork)
        } finally {
            runBlocking { library.entries.value.filter { it.name == name }.forEach { library.remove(it.id) } }
            resolver.delete(uri, null, null)
        }
    }

    @Test fun explicitlySelectedScreenshotIsSearchableAndRemovableWithNoNetwork() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifyOfflineCaptures") == "true")
        assertEquals(1, Settings.Global.getInt(resolver, Settings.Global.AIRPLANE_MODE_ON))
        assertNull(app.getSystemService(ConnectivityManager::class.java).activeNetwork)
        val vm = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
        compose.waitUntil(15000) { vm.state.value.loaded }
        val library = app.captureLibrary
        runBlocking { library.load() }
        check(library.entries.value.isEmpty()) { "Requires a dedicated test profile with an empty capture library" }
        val history = vm.state.value.data.messages
        val name = "MiraCapture-" + UUID.randomUUID().toString().take(8) + ".png"
        val selected = fixture(name, "Parking location: B2 C-17")
        val otherName = "Other-" + name
        val other = fixture(otherName, "Parking location: B1 A-05")
        val question = "차 어디 댔더라?"
        try {
            openLibrary()
            compose.onNodeWithTag("capture_add").performClick()
            compose.pickFromDownloads(name)
            compose.waitUntil(45000) { library.entries.value.isNotEmpty() }
            val item = library.entries.value.single()
            assertEquals(name, item.name)
            compose.onNodeWithTag("capture_close").performClick()
            send(question)
            compose.waitUntil(15000) { compose.onAllNodesWithTag("capture_highlight", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("capture_hit_" + item.id).assertExists()
            val bounds = compose.onNodeWithTag("capture_highlight", useUnmergedTree = true).fetchSemanticsNode().config[CaptureHighlightSourceBounds]
            val excerpt = compose.onNodeWithTag("capture_excerpt", useUnmergedTree = true).fetchSemanticsNode().config[CaptureExcerptSourceBounds]
            assertTrue(excerpt.top in 300f..bounds.top && excerpt.bottom in bounds.bottom..480f)
            assertTrue(excerpt.left <= bounds.left && excerpt.right >= bounds.right)
            assertTrue("Highlight should surround the parking text on the lower half", bounds.top in 340f..400f && bounds.bottom in 404f..442f && bounds.left in 45f..90f)
            assertEquals(history, vm.state.value.data.messages)
            val restored = CaptureLibrary(app)
            runBlocking {
                restored.load()
                val result = findCaptureHits(question, restored.entries.value).single()
                assertTrue(result.passage.single().text.contains("C-17"))
                val original = requireNotNull(restored.image(result.capture.id))
                try { assertEquals(1100, original.width); assertEquals(620, original.height) } finally { original.recycle() }
            }
            compose.onNodeWithTag("capture_close").performClick()
            openLibrary()
            compose.onNodeWithTag("capture_add").performClick()
            compose.pickFromDownloads(otherName)
            compose.waitUntil(45000) { library.entries.value.size == 2 }
            val alternative = library.entries.value.single { it.name == otherName }
            compose.onNodeWithTag("capture_close").performClick()
            send(question)
            val alternateHit = hasTestTag("capture_hit_" + alternative.id)
            compose.waitUntil(15000) { compose.onAllNodes(alternateHit).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("capture_highlight", useUnmergedTree = true).assertDoesNotExist()
            compose.onNode(alternateHit).performClick()
            compose.waitUntil(10000) { compose.onAllNodesWithTag("capture_highlight", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            removeFromResults(alternative.id)
            compose.waitUntil(10000) { library.entries.value.singleOrNull()?.id == item.id }
            compose.onNodeWithTag("capture_hit_" + alternative.id).assertDoesNotExist()
            removeFromResults(item.id)
            compose.waitUntil(10000) { library.entries.value.isEmpty() }
            compose.onNodeWithTag("capture_close").performClick()
            send(question)
            compose.waitUntil(15000) { compose.onNodeWithTag("capture_empty").isDisplayed() }
            compose.onNodeWithTag("capture_highlight", useUnmergedTree = true).assertDoesNotExist()
            compose.onNodeWithTag("capture_hit_" + item.id).assertDoesNotExist()
            runBlocking {
                val reopened = CaptureLibrary(app)
                reopened.load()
                assertTrue(findCaptureHits(question, reopened.entries.value).isEmpty())
                assertNull(reopened.image(item.id))
            }
            assertEquals(history, vm.state.value.data.messages)
            for (source in listOf(selected, other)) requireNotNull(resolver.openInputStream(source)).use { assertTrue(it.read() != -1) }
            assertNull(app.getSystemService(ConnectivityManager::class.java).activeNetwork)
        } finally {
            runBlocking { library.entries.value.filter { it.name == name || it.name == otherName }.forEach { library.remove(it.id) } }
            resolver.delete(selected, null, null)
            resolver.delete(other, null, null)
        }
    }
}
