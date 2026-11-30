package com.aislebyte.mira

import androidx.activity.compose.setContent
import androidx.compose.runtime.rememberCoroutineScope
import com.aislebyte.mira.photos.PhotoQuizRules
import com.aislebyte.mira.photos.QuizFocus
import com.aislebyte.mira.ui.MiraCopy
import com.aislebyte.mira.ui.PhotoQuizPanel
import com.aislebyte.mira.ui.PhotoQuizProgress
import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.ExifInterface
import android.net.ConnectivityManager
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.Language
import com.aislebyte.mira.photos.buildPhotoQuiz
import com.aislebyte.mira.ui.prepareQuiz
import com.aislebyte.mira.photos.randomQuizPhotos
import com.aislebyte.mira.photos.personPhotoGalleryAccess
import com.aislebyte.mira.photos.PersonPhotoGalleryAccess
import com.aislebyte.mira.photos.readQuizPhoto
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.tasks.TaskCompletionSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import java.time.LocalDate
import java.util.UUID

class PhotoQuizOfflineTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as MiraApplication
    private val resolver = app.contentResolver

    private fun offline() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifyOfflineQuiz") == "true")
        assertEquals(1, Settings.Global.getInt(resolver, Settings.Global.AIRPLANE_MODE_ON))
        assertNull(app.getSystemService(ConnectivityManager::class.java).activeNetwork)
        assertFalse(app.hasCloudConnection())
    }

    private fun fixture(name: String, scenic: Boolean = true, distant: Boolean = false, cameraDate: String? = "2024:04:18 00:05:00", captureZone: String? = null): Uri {
        val uri = requireNotNull(resolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Download")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }))
        try {
            requireNotNull(resolver.openOutputStream(uri)).use { output ->
                if (scenic) {
                    instrumentation.context.assets.open("travel-temple.jpg").use { it.copyTo(output) }
                } else {
                    val bitmap = Bitmap.createBitmap(240, 180, Bitmap.Config.ARGB_8888)
                    try {
                        bitmap.eraseColor(android.graphics.Color.WHITE)
                        check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output))
                    } finally { bitmap.recycle() }
                }
            }
            requireNotNull(resolver.openFileDescriptor(uri, "rw")).use { fd ->
                ExifInterface(fd.fileDescriptor).apply {
                    setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, cameraDate)
                    setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, captureZone)
                    setAttribute(ExifInterface.TAG_GPS_LATITUDE, if (distant) "33/1,27/1,29/1" else "37/1,34/1,0/1")
                    setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
                    setAttribute(ExifInterface.TAG_GPS_LONGITUDE, if (distant) "126/1,56/1,31/1" else "126/1,58/1,41/1")
                    setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "E")
                    saveAttributes()
                }
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            return uri
        } catch (error: Throwable) {
            resolver.delete(uri, null, null)
            throw error
        }
    }

    private fun shellCommand(command: String): String =
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .bufferedReader().use { it.readText() }

    @Test fun failedPhotoKeepsBothNeighborsAndReleasesItsPreview() {
        val rows = mutableListOf<Uri>()
        try {
            repeat(3) { rows += fixture("IMG-${UUID.randomUUID()}.jpg") }
            val images = rows.map { ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentUris.parseId(it)) }
            val seen = mutableListOf<Bitmap>()
            val round = runBlocking {
                prepareQuiz(app, images, 0, false, false) { _, bitmap ->
                    seen += bitmap
                    if (seen.size == 2) throw IllegalStateException("Fixture label failure")
                    Tasks.forResult(true)
                }
            }
            assertEquals(setOf(images.first().toString(), images.last().toString()), round.questions.map { it.question.photo.id }.toSet())
            assertEquals(1, round.unusable)
            assertTrue(seen[1].isRecycled)
            assertFalse(seen[0].isRecycled)
            assertFalse(seen[2].isRecycled)
            runBlocking {
                val started = CompletableDeferred<Bitmap>()
                val pending = TaskCompletionSource<Boolean>()
                val preparation = launch {
                    prepareQuiz(app, images, 0, false, false) { _, bitmap ->
                        started.complete(bitmap)
                        pending.task
                    }
                    fail("Cancelled round was published")
                }
                val preview = withTimeout(10_000) { started.await() }
                withTimeout(3_000) { preparation.cancelAndJoin() }
                assertFalse(preview.isRecycled)
                pending.setResult(true)
                assertTrue(preview.isRecycled)

                val stalled = TaskCompletionSource<Boolean>()
                var calls = 0
                val partial = prepareQuiz(app, images, 0, false, false, classificationTimeoutMs = 50) { _, _ ->
                    if (++calls == 1) Tasks.forResult(true) else stalled.task
                }
                assertTrue(partial.classificationTimedOut)
                assertEquals(1, partial.questions.size)
                assertEquals(2, calls)
                stalled.setResult(false)

                val slowPhoto = TaskCompletionSource<Boolean>()
                var checked = 0
                val automatic = prepareQuiz(app, images, 0, false, false, classificationTimeoutMs = 50,
                    allowGeneralPhotoFallback = true) { _, _ ->
                    if (++checked == 2) slowPhoto.task else Tasks.forResult(true)
                }
                slowPhoto.setResult(false)
                assertTrue(automatic.classificationTimedOut)
                assertEquals(3, checked)
                assertEquals(
                    setOf(images.first().toString(), images.last().toString()),
                    automatic.questions.map { it.question.photo.id }.toSet(),
                )
            }
        } finally {
            rows.forEach { resolver.delete(it, null, null) }
        }
    }

    @Test fun stalledClassifierCannotHoldPickedPhotosPastTheScanBudget() {
        val rows = mutableListOf<Uri>()
        try {
            repeat(6) { rows += fixture("IMG-${UUID.randomUUID()}.jpg") }
            val images = rows.map { ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentUris.parseId(it)) }
            val stalled = TaskCompletionSource<Boolean>()
            var calls = 0
            val round = runBlocking {
                withTimeout(10_000) {
                    prepareQuiz(app, images, 0, false, false, classificationTimeoutMs = 600,
                        allowGeneralPhotoFallback = true, scanBudgetMs = 1_500) { _, _ ->
                        calls++
                        stalled.task
                    }
                }
            }
            stalled.setResult(false)
            assertTrue(round.classificationTimedOut)
            assertTrue(round.questions.isEmpty())
            assertTrue("The budget must stop the remaining photos, attempted $calls", calls in 1..3)
        } finally {
            rows.forEach { resolver.delete(it, null, null) }
        }
    }

    @Test fun mediaTimestampAloneCannotSetTravelQuizDay() {
        val instant = java.time.Instant.parse("2026-07-11T06:30:00Z")
        for (offset in listOf(null, "-07:00", "+09:00")) {
            val row = fixture("IMG-${UUID.randomUUID()}.jpg", cameraDate = null, captureZone = offset)
            try {
                val image = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentUris.parseId(row))
                // Android owns DATE_TAKEN. Use a fixed gallery instant with the actual selected JPEG and EXIF.
                var requested: Uri? = null
                val photo = runBlocking {
                    readQuizPhoto(app, image, includeLocation = false) { requested = it; instant }
                }
                assertEquals(if (offset == null) null else image, requested)
                val expected = when (offset) {
                    "-07:00" -> LocalDate.of(2026, 7, 10)
                    "+09:00" -> LocalDate.of(2026, 7, 11)
                    else -> null
                }
                assertEquals(expected, photo?.date)
            } finally { resolver.delete(row, null, null) }
        }
    }

    @Test fun distantGpsExplainsDateOnlyWhenLocationWasRequested() {
        assumeTrue(app.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED)
        val row = fixture("IMG-${UUID.randomUUID()}.jpg", distant = true)
        val image = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentUris.parseId(row))
        try {
            for (location in listOf(true, false)) {
                val round = runBlocking { prepareQuiz(app, listOf(image), 0, location, false) { _, _ -> Tasks.forResult(true) } }
                assertEquals(if (location) 1 else 0, round.unmatchedLocation)
                assertEquals(0, round.missingLocation)
                val prompt = round.questions.single().question.prompt
                assertTrue(prompt.equals("When was this photo taken?", ignoreCase = true) || prompt.contains("date", ignoreCase = true))
                assertFalse(prompt.contains("where", ignoreCase = true))
            }
        } finally { resolver.delete(row, null, null) }
    }

    @Test fun mixedTravelRoundClassifiesPixelsAndKeepsOnlyTheTravelPhotoOffline() {
        offline()
        val id = UUID.randomUUID().toString().take(8)
        val sources = mutableListOf<Uri>()
        fun add(name: String, scenic: Boolean): Uri {
            val row = fixture(name + "-" + id + ".jpg", scenic)
            sources += row
            return ContentUris.withAppendedId(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentUris.parseId(row))
        }
        try {
            val scene = add("IMG", true)
            val screenshot = add("Screenshot", true)
            val receipt = add("영수증", true)
            val plain = add("Jeju-beach-vacation", false)
            val rejected = listOf(screenshot, receipt, plain)
            val round = runBlocking { prepareQuiz(app, rejected + scene, 0, false, true) }
            assertEquals(listOf(scene.toString()), round.questions.map { it.question.photo.id })
            assertEquals(3, round.unusable)
            assertEquals(LocalDate.of(2024, 4, 18), round.questions.single().question.photo.date)
            assertNull(round.questions.single().question.photo.latitude)
            val extra = add("IMG-extra", true)
            val limited = runBlocking { prepareQuiz(app, rejected + listOf(scene, scene, extra), 0, false, false, 1) }
            assertEquals(1, limited.questions.size)
            assertEquals(3, limited.unusable)
            val short = runBlocking { prepareQuiz(app, listOf(scene, scene, extra), 0, false, false, 5) }
            assertEquals(2, short.questions.size)
            assertEquals(5, short.requested)
            val empty = runBlocking { prepareQuiz(app, rejected, 0, false, false) }
            assertTrue(empty.questions.isEmpty())
        } finally { sources.forEach { resolver.delete(it, null, null) } }
    }

    @Test fun roundNeverExceedsTenWhenElevenTravelPhotosQualify() {
        offline()
        val sources = mutableListOf<Uri>()
        try {
            val uris = (1..11).map { n ->
                val uri = fixture("IMG-quiz-$n-${UUID.randomUUID()}.jpg")
                sources += uri
                ContentUris.withAppendedId(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentUris.parseId(uri))
            }
            val round = runBlocking { prepareQuiz(app, uris, 0, false, false, 10) }
            assertEquals(10, round.questions.size)
            assertEquals(10, round.questions.map { it.question.photo.id }.distinct().size)
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { prepareQuiz(app, uris, 0, false, false, 11) }
            }
        } finally { sources.forEach { resolver.delete(it, null, null) } }
    }

    @Test fun deniedLocationPermissionKeepsOnlyTheOriginalCaptureDate() {
        offline()
        assumeTrue("Run with photo location permission denied", app.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_DENIED)
        if (personPhotoGalleryAccess(app) == PersonPhotoGalleryAccess.NONE) {
            assertTrue(runBlocking { randomQuizPhotos(app, 12).isEmpty() })
        }
        val source = fixture("QuizDenied-" + UUID.randomUUID().toString().take(8) + ".jpg")
        try {
            val uri = ContentUris.withAppendedId(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentUris.parseId(source))
            val result = runBlocking { readQuizPhoto(app, uri, includeLocation = true) }
            val photo = requireNotNull(result)
            assertEquals(LocalDate.of(2024, 4, 18), photo.date)
            assertNull(photo.latitude)
            assertNull(photo.longitude)
            val question = buildPhotoQuiz(listOf(photo), true).single()
            assertEquals(4, question.choices.distinct().size)
            assertFalse(question.answer.contains("서울"))
        } finally { resolver.delete(source, null, null) }
    }

    @Test fun directorChoosesRulesBeforePhotosAndNeverReceivesAnswersOrResults() {
        offline()
        assumeTrue("Run with full access in a test gallery", personPhotoGalleryAccess(app) == PersonPhotoGalleryAccess.FULL)
        val source = fixture("IMG-rule-" + UUID.randomUUID().toString().take(8) + ".jpg")
        val progress = PhotoQuizProgress("1")
        var calls = 0
        try {
            compose.runOnIdle {
                compose.activity.setContent {
                    PhotoQuizPanel(MiraCopy(false), progress, rememberCoroutineScope(), {}, suggestRules = {
                        calls++
                        PhotoQuizRules(QuizFocus.PLACE, 2)
                    })
                }
            }
            fun click(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()
            compose.runOnIdle { assertEquals(0, calls) }
            click("quiz_request_rules")
            compose.onNodeWithTag("quiz_active_rules").assertTextEquals("Places first · 2 choices")
            compose.onNodeWithTag("quiz_location").assertIsOff()
            click("quiz_random")
            compose.waitUntil(20_000) { progress.round.value != null }
            compose.onNodeWithTag("quiz_option_2").assertDoesNotExist()
            compose.onNodeWithTag("quiz_request_rules").assertDoesNotExist()
            val q = compose.runOnIdle { progress.round.value!!.questions.single().question }
            assertNull(q.photo.latitude)
            assertTrue(q.prompt.equals("When was this photo taken?", ignoreCase = true) || q.prompt.contains("capture date", ignoreCase = true))
            assertFalse(q.prompt.contains("where", ignoreCase = true))
            assertEquals(2, q.choices.size)
            click("quiz_option_" + q.choices.indexOf(q.answer))
            click("quiz_next")
            compose.onNodeWithTag("quiz_result").assertTextContains("1 of 1", substring = true)
            click("quiz_restart")
            click("quiz_option_" + q.choices.indexOfFirst { it != q.answer })
            click("quiz_next")
            compose.onNodeWithTag("quiz_result").assertTextContains("0 of 1", substring = true)
            click("quiz_reselect")
            compose.runOnIdle { assertEquals(1, calls) }
        } finally { resolver.delete(source, null, null) }
    }

    @Test fun randomRoundDrawsFromPermittedGalleryWithoutLocationOrNetwork() {
        offline()
        assumeTrue("Run with full access in a test gallery", personPhotoGalleryAccess(app) == PersonPhotoGalleryAccess.FULL)
        val source = fixture("QuizRandom-" + UUID.randomUUID().toString().take(8) + ".jpg")
        try {
            val chosen = runBlocking { randomQuizPhotos(app, 12) }
            assertTrue(chosen.isNotEmpty() && chosen.size <= 12)
            assertEquals(chosen.size, chosen.distinct().size)
            if (chosen.size < 12) assertTrue(chosen.any { ContentUris.parseId(it) == ContentUris.parseId(source) })
            val vm = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
            compose.waitUntil(15000) { vm.state.value.loaded }
            val history = vm.state.value.data.messages
            compose.onNodeWithTag("chat_tools").performClick()
            compose.onNodeWithTag("chat_open_photo_quiz").performClick()
            compose.onNodeWithTag("quiz_location").assertIsOff()
            compose.onNodeWithTag("quiz_question_count").performTextReplacement("1")
            compose.onNodeWithTag("quiz_random").performScrollTo().performClick()
            compose.waitUntil(20000) { compose.onAllNodesWithTag("quiz_prompt").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("quiz_option_0").performScrollTo().performClick()
            compose.onNodeWithTag("quiz_feedback").assertExists()
            compose.onNodeWithTag("quiz_close").performClick()
            assertEquals(history, vm.state.value.data.messages)
        } finally { resolver.delete(source, null, null) }
    }

    @Test fun selectedPhotoPlaysThroughChatWithLocationAndThroughMenuWithoutIt() {
        offline()
        assumeTrue("Run with photo location permission granted", app.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED)
        if (android.os.Build.VERSION.SDK_INT >= 33) assertEquals(PackageManager.PERMISSION_DENIED, app.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES))
        val name = "Quiz-" + UUID.randomUUID().toString().take(8) + ".jpg"
        val original = fixture("Seed-" + name)
        // Create the selectable photo as another Android identity, just like a camera app would.
        val downloads = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        var foreign: Uri? = null
        try {
            shellCommand("content insert --uri $downloads --bind _display_name:s:$name --bind mime_type:s:image/jpeg --bind relative_path:s:Download")
            val row = shellCommand("content query --uri $downloads --projection _id --where _display_name='$name'")
            val id = requireNotNull(Regex("""_id=(\d+)""").find(row)).groupValues[1].toLong()
            foreign = ContentUris.withAppendedId(downloads, id)
            val (output, input) = instrumentation.uiAutomation.executeShellCommandRw("content write --uri $foreign")
            android.os.ParcelFileDescriptor.AutoCloseInputStream(output).use { result ->
                android.os.ParcelFileDescriptor.AutoCloseOutputStream(input).use { target ->
                    requireNotNull(resolver.openInputStream(original)).use { it.copyTo(target) }
                }
                result.readBytes()
            }
            val photoUri = ContentUris.withAppendedId(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentUris.parseId(original))
            val vm = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
            compose.waitUntil(15000) { vm.state.value.loaded }
            compose.runOnUiThread { vm.setLanguage(Language.EN) }
            compose.waitUntil(10000) { vm.state.value.data.language == Language.EN }
            val history = vm.state.value.data.messages
            for (location in listOf(true, false)) {
                val photo = runBlocking { requireNotNull(readQuizPhoto(app, photoUri, location)) }
                assertEquals(LocalDate.of(2024,4,18), photo.date)
                if (location) {
                    assertEquals(37.5667, requireNotNull(photo.latitude), 0.001)
                    assertEquals(126.978, requireNotNull(photo.longitude), 0.001)
                    val gpsOnly = buildPhotoQuiz(listOf(photo.copy(date = null)), false).single()
                    assertEquals("Seoul", gpsOnly.answer)
                    assertEquals(4, gpsOnly.choices.distinct().size)
                    assertFalse(gpsOnly.choices.any { "°" in it })
                    compose.onNodeWithTag("chat_input").performTextReplacement("Make a 10-question quiz from my photos")
                    compose.onNodeWithTag("chat_input").performImeAction()
                    compose.onNodeWithTag("quiz_location").performClick()
                    compose.onNodeWithTag("quiz_location").assertIsOn()
                } else {
                    assertNull(photo.latitude)
                    assertNull(photo.longitude)
                    compose.onNodeWithTag("chat_tools").performClick()
                    compose.onNodeWithTag("chat_open_photo_quiz").performClick()
                    compose.onNodeWithTag("quiz_location").assertIsOff()
                }
                val countField = compose.onNodeWithTag("quiz_question_count")
                countField.assertTextContains(if (location) "10" else "5")
                for (invalid in listOf("", "0", "11", "12", "2a")) {
                    countField.performTextReplacement(invalid)
                    compose.onNodeWithTag("quiz_choose").assertIsNotEnabled()
                    compose.onNodeWithTag("quiz_random").assertIsNotEnabled()
                }
                countField.performTextReplacement(if (location) "10" else "1")
                val answer = buildPhotoQuiz(listOf(photo), false).single().answer
                val beforePicker = compose.activity
                compose.onNodeWithTag("quiz_choose").performScrollTo().performClick()
                if (location) {
                    compose.waitUntil(10000) {
                        instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString()
                            ?.contains("documentsui", ignoreCase = true) == true
                    }
                    instrumentation.runOnMainSync { beforePicker.recreate() }
                }
                compose.pickFromDownloads(name)
                compose.waitUntil(20000) { compose.onAllNodesWithTag("quiz_prompt").fetchSemanticsNodes().isNotEmpty() }
                if (location) assertNotSame(beforePicker, compose.activity)
                if (location) compose.onNodeWithTag("quiz_short_round").assertTextContains("You requested 10", substring = true)
                else compose.onNodeWithTag("quiz_short_round").assertDoesNotExist()
                compose.onNodeWithText("Question 1 of 1").assertExists()
                val options = (0..3).map { compose.onNodeWithTag("quiz_option_" + it) }
                options.forEach { it.assertExists() }
                val correctOption = (0..3).map { hasTestTag("quiz_option_" + it) and hasText(answer) }
                    .single { compose.onAllNodes(it).fetchSemanticsNodes().isNotEmpty() }
                compose.onNode(correctOption).performScrollTo().performClick()
                compose.activityRule.scenario.recreate()
                compose.waitUntil(15000) { compose.onAllNodesWithTag("quiz_feedback").fetchSemanticsNodes().isNotEmpty() }
                compose.onNode(correctOption).assertIsNotEnabled()
                compose.onNodeWithTag("quiz_feedback").assertTextContains("Correct!", substring = true)
                compose.onNodeWithTag("quiz_next").performScrollTo().performClick()
                compose.onNodeWithTag("quiz_result").assertTextContains("1 of 1", substring = true)
                val retry = compose.onNodeWithTag("quiz_restart")
                retry.assertTextEquals("Retry this round").performScrollTo().performClick()
                compose.onNodeWithTag("quiz_prompt").assertExists()
                compose.onNodeWithTag("quiz_feedback").assertDoesNotExist()
                compose.onNode(correctOption).assertIsEnabled()
                val wrong = options.first { !it.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].any { text -> text.text == answer } }
                wrong.performScrollTo().performClick()
                compose.onNodeWithTag("quiz_next").performScrollTo().performClick()
                compose.onNodeWithTag("quiz_result").assertTextContains("0 of 1", substring = true)
                compose.onNodeWithTag("quiz_reselect").assertTextEquals("New quiz").performScrollTo().performClick()
                compose.onNodeWithTag("quiz_choose").assertIsEnabled()
                compose.onNodeWithTag("quiz_random").assertIsEnabled()
                compose.onNodeWithTag("quiz_location").assertIsOff()
                compose.onNodeWithTag("quiz_prompt").assertDoesNotExist()
                compose.onNodeWithTag("quiz_close").performClick()
                assertEquals(history, vm.state.value.data.messages)
            }
            assertNull(app.getSystemService(ConnectivityManager::class.java).activeNetwork)
            requireNotNull(resolver.openInputStream(original)).use { assertTrue(it.read() >= 0) }
        } finally {
            foreign?.let { shellCommand("content delete --uri $it") }
            resolver.delete(original, null, null)
        }
    }
}
