package com.aislebyte.mira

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

    private fun fixture(name: String, scenic: Boolean = true, cameraDate: String? = "2024:04:18 00:05:00", captureZone: String? = null): Uri {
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
                    setAttribute(ExifInterface.TAG_GPS_LATITUDE, "37/1,34/1,0/1")
                    setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
                    setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "126/1,58/1,41/1")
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
            val empty = runBlocking { prepareQuiz(app, rejected, 0, false, false) }
            assertTrue(empty.questions.isEmpty())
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
            compose.runOnUiThread { vm.setLanguage(Language.KO) }
            compose.waitUntil(10000) { vm.state.value.data.language == Language.KO }
            val history = vm.state.value.data.messages
            for (location in listOf(true, false)) {
                val photo = runBlocking { requireNotNull(readQuizPhoto(app, photoUri, location)) }
                assertEquals(LocalDate.of(2024,4,18), photo.date)
                if (location) {
                    assertEquals(37.5667, requireNotNull(photo.latitude), 0.001)
                    assertEquals(126.978, requireNotNull(photo.longitude), 0.001)
                    compose.onNodeWithTag("chat_input").performTextReplacement("내 여행 사진으로 퀴즈 내줘")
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
                val answer = buildPhotoQuiz(listOf(photo), true).single().answer
                compose.onNodeWithTag("quiz_choose").performClick()
                compose.pickFromDownloads(name)
                compose.waitUntil(20000) { compose.onAllNodesWithTag("quiz_prompt").fetchSemanticsNodes().isNotEmpty() }
                val options = (0..3).map { compose.onNodeWithTag("quiz_option_" + it) }
                options.forEach { it.assertExists() }
                val correctOption = (0..3).map { hasTestTag("quiz_option_" + it) and hasText(answer) }
                    .single { compose.onAllNodes(it).fetchSemanticsNodes().isNotEmpty() }
                compose.onNode(correctOption).performScrollTo().performClick()
                compose.onNodeWithTag("quiz_feedback").assertTextContains("정답이에요", substring = true)
                compose.onNodeWithTag("quiz_next").performScrollTo().performClick()
                compose.onNodeWithTag("quiz_result").assertExists()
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
