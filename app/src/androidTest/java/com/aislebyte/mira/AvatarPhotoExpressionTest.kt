package com.aislebyte.mira

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.Emotion
import com.aislebyte.core.Stage
import com.aislebyte.mira.avatar.*
import com.aislebyte.mira.ui.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AvatarPhotoExpressionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun faceBoundsCenterOnDetectedLandmarksAndStayInsideImage() {
        val face = AvatarFaceCropper.Face(96f, 120f, 30f)
        val crop = AvatarFaceCropper.cropBounds(400, 300, face)
        assertEquals(141, crop.width())
        assertEquals(crop.width(), crop.height())
        assertEquals(96, crop.centerX())
        val edge = AvatarFaceCropper.cropBounds(400, 300, face.copy(x = 395f, y = 290f))
        assertEquals(400, edge.right)
        assertEquals(300, edge.bottom)
    }

    @Test fun platformDetectorFallbackCreatesACircularPngWithoutOriginalCorners() {
        val bitmap = Bitmap.createBitmap(256, 180, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val preview = try { AvatarFaceCropper.portrait(bitmap) } finally { bitmap.recycle() }
        assertFalse(preview.faceDetected)
        val round = BitmapFactory.decodeByteArray(preview.image.png, 0, preview.image.png.size)
        try {
            assertEquals(512, round.width)
            assertEquals(512, round.height)
            assertEquals(Color.TRANSPARENT, round.getPixel(0, 0))
            assertEquals(Color.BLUE, round.getPixel(256, 256))
        } finally { round.recycle() }
    }

    @Test fun photoUriCanBeDecodedAndCroppedOnTheDevice() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val input = File.createTempFile("avatar-photo-", ".png", context.cacheDir)
        try {
            val original = portrait(Color.MAGENTA)
            input.writeBytes(original.png)
            val source = AvatarFaceCropper.decodePhoto(context.contentResolver, Uri.fromFile(input))
            val crop = try { AvatarFaceCropper.manualPortrait(source, AvatarCrop()) }
                finally { source.recycle() }
            assertFalse(crop.faceDetected)
            assertArrayEquals(original.png, input.readBytes())
            val preview = BitmapFactory.decodeByteArray(crop.image.png, 0, crop.image.png.size)
            try {
                assertEquals(Color.MAGENTA, preview.getPixel(256, 256))
                assertEquals(Color.TRANSPARENT, preview.getPixel(0, 0))
            } finally { preview.recycle() }
        } finally { input.delete() }
    }

    @Test fun cloudCropPrefersTheFaceOverTheLargerBackgroundCandidate() {
        val photographedFace = AvatarFaceCropper.Face(224.05f, 104.03f, 40.01f, .5188f)
        val background = AvatarFaceCropper.Face(398.81f, 223f, 42.875f, .5051f)
        assertEquals(photographedFace, AvatarFaceCropper.chooseFace(512, 512, listOf(background, photographedFace)))
        assertNull(AvatarFaceCropper.chooseFace(512, 512, listOf(photographedFace.copy(confidence = .2f))))
        val closeMatch = photographedFace.copy(x = 225f)
        assertNull(AvatarFaceCropper.chooseFace(512, 512, listOf(photographedFace, closeMatch)))
    }

    @Test fun manualCropUsesDraggedAndZoomedFramingForTheSavedCircle() {
        val source = Bitmap.createBitmap(400, 240, Bitmap.Config.ARGB_8888)
        Canvas(source).apply {
            drawColor(Color.BLUE)
            drawRect(0f, 0f, 198f, 240f, Paint().apply { color = Color.RED })
        }
        var confirmed: AvatarCrop? = null
        compose.setContent {
            MiraTheme { AvatarCropDialog(source, true, false, {}, { confirmed = it }) }
        }
        compose.onNodeWithTag("avatar_crop_zoom").performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
        compose.onNodeWithTag("avatar_crop_frame").performTouchInput {
            swipe(Offset(width * .20f, height * .5f), Offset(width * .90f, height * .5f), 550)
        }
        compose.onNodeWithTag("avatar_crop_confirm").performClick()
        val selection = requireNotNull(confirmed)
        assertEquals(2f, selection.zoom, .01f)
        assertTrue(selection.bounds(source.width, source.height).centerX() < 175)
        val output = AvatarFaceCropper.manualPortrait(source, selection).image
        val bitmap = BitmapFactory.decodeByteArray(output.png, 0, output.png.size)
        try {
            assertEquals(Color.RED, bitmap.getPixel(256, 256))
            assertEquals(Color.TRANSPARENT, bitmap.getPixel(0, 0))
        } finally { bitmap.recycle() }
    }

    @Test fun expressionPackSurvivesReopenAndIsRemovedWhenBaseChanges() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "expression-test-" + UUID.randomUUID())
        val store = FileAvatarAssetStore(directory)
        val base = portrait(Color.BLUE)
        val smile = portrait(Color.GREEN)
        val other = portrait(Color.RED)
        try {
            store.save(base)
            val variants = mapOf(
                AvatarExpression.SMILE to smile,
                AvatarExpression.HORROR_NEUTRAL to portrait(Color.MAGENTA),
            )
            store.saveExpressions(base, variants)
            val reopened = FileAvatarAssetStore(directory)
            val saved = reopened.loadExpressions(base)
            assertEquals(variants.keys, saved.keys)
            variants.forEach { (expression, image) ->
                assertArrayEquals(image.png, saved.getValue(expression).png)
            }
            assertTrue(reopened.loadExpressions(other).isEmpty())
            store.save(other)
            assertTrue(reopened.loadExpressions(base).isEmpty())
            store.saveExpressions(other, mapOf(AvatarExpression.SMILE to smile))
            store.clear()
            assertNull(reopened.load())
            assertTrue(reopened.loadExpressions(other).isEmpty())
        } finally {
            directory.listFiles()?.forEach { it.delete() }
            directory.delete()
        }
    }

    @Test fun legacyExpressionsAreEncryptedAndKeepOnlyRealVariants() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "legacy-expression-test-" + UUID.randomUUID())
        val store = FileAvatarAssetStore(directory)
        val base = portrait(Color.BLUE)
        val smile = portrait(Color.GREEN)
        val horror = portrait(Color.MAGENTA)
        try {
            store.save(base)
            val variants = mapOf("SMILE" to smile, "LISTENING" to portrait(Color.YELLOW), "THINKING" to portrait(Color.CYAN),
                "NEUTRAL" to portrait(Color.GRAY), "HORROR_NEUTRAL" to horror)
            val pack = File(directory, "selected-avatar-expressions.bin")
            DataOutputStream(pack.outputStream()).use { output ->
                output.writeInt(1)
                output.write(MessageDigest.getInstance("SHA-256").digest(base.png))
                output.writeInt(variants.size)
                variants.forEach { (name, image) ->
                    output.writeUTF(name)
                    output.writeInt(image.png.size)
                    output.write(image.png)
                }
            }
            val legacy = pack.readBytes()
            val saved = store.loadExpressions(base)
            val migrated = pack.readBytes()
            assertFalse(legacy.contentEquals(migrated))
            assertEquals(saved.keys, FileAvatarAssetStore(directory).loadExpressions(base).keys)
            assertEquals(setOf(AvatarExpression.SMILE, AvatarExpression.HORROR_NEUTRAL), saved.keys)
            assertArrayEquals(smile.png, saved.getValue(AvatarExpression.SMILE).png)
            assertArrayEquals(horror.png, saved.getValue(AvatarExpression.HORROR_NEUTRAL).png)
            assertArrayEquals(migrated, pack.readBytes())

            // Installations from the previous release already encrypted the full pack.
            val cipher = com.aislebyte.mira.data.KeystoreCipher("mira_avatar_assets_v1")
            val oldEncrypted = cipher.encrypt(legacy, pack.name)
            pack.writeBytes(oldEncrypted)
            val reopened = FileAvatarAssetStore(directory)
            assertEquals(saved.keys, reopened.loadExpressions(base).keys)
            val compact = pack.readBytes()
            assertFalse(oldEncrypted.contentEquals(compact))
            assertArrayEquals(smile.png, reopened.loadExpressions(base).getValue(AvatarExpression.SMILE).png)
            assertArrayEquals(base.png, requireNotNull(reopened.load()).png)
            assertArrayEquals(compact, pack.readBytes())
        } finally {
            directory.listFiles()?.forEach { it.delete() }
            directory.delete()
        }
    }

    @Test fun retryConfirmationShowsAndSubmitsOnlyMissingExpressions() {
        val base = portrait(Color.BLUE)
        val state = AvatarCreationState(loaded = true, active = base, expressions = mapOf(
            AvatarExpression.SMILE to portrait(Color.GREEN),
        ))
        var request: Pair<AvatarImage, List<AvatarExpression>>? = null
        compose.setContent {
            MiraTheme {
                Column {
                    AvatarExpressionControls(state, available = true, ko = true) { reference, targets ->
                        request = reference to targets
                    }
                }
            }
        }
        compose.onNodeWithTag("avatar_expressions_open").performClick()
        compose.onNodeWithText("표정 1장을 만들까요?").assertIsDisplayed()
        compose.onNodeWithText("공포스러운 무표정").assertIsDisplayed()
        compose.onNodeWithText("기기 안에서", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("avatar_expressions_confirm").performClick()
        compose.runOnIdle {
            assertEquals(base to listOf(AvatarExpression.HORROR_NEUTRAL), request)
        }
    }

    @Test fun generatedPortraitDisplaysStoredExpressionAndFallsBackForMissingExpression() {
        val base = portrait(Color.BLUE)
        val smile = portrait(Color.GREEN)
        val emotion = mutableStateOf(Emotion.WARM)
        compose.setContent {
            MiraTheme {
                CompositionLocalProvider(LocalAvatarImage provides base,
                    LocalAvatarExpressions provides mapOf(AvatarExpression.SMILE to smile)) {
                    MiraAvatar(Stage.COMPANION, emotion.value, false, "MIRA",
                        Modifier.size(80.dp).testTag("expression_avatar"), reducedMotion = true)
                }
            }
        }
        fun displayedColor(): Int {
            val pixels = compose.onNodeWithTag("expression_avatar").captureToImage().toPixelMap()
            return pixels[pixels.width / 2, pixels.height / 2].toArgb()
        }
        assertEquals(Color.GREEN, displayedColor())
        compose.runOnIdle { emotion.value = Emotion.THINKING }
        assertEquals(Color.BLUE, displayedColor())
    }

    @Test fun eerieNeutralAppearsOnlyDuringStageThreeHorrorAndThenReturnsToOriginal() {
        val base = portrait(Color.BLUE)
        val expressions = mapOf(
            AvatarExpression.HORROR_NEUTRAL to portrait(Color.MAGENTA),
        )
        val stage = mutableStateOf(Stage.ASSISTANT)
        val emotion = mutableStateOf(Emotion.CALM)
        val horrorActive = mutableStateOf(false)
        compose.setContent {
            MiraTheme {
                CompositionLocalProvider(LocalAvatarImage provides base, LocalAvatarExpressions provides expressions) {
                    MiraAvatar(stage.value, emotion.value, false, "MIRA",
                        Modifier.size(80.dp).testTag("expression_avatar"), reducedMotion = true,
                        horrorActive = horrorActive.value)
                }
            }
        }
        fun assertDisplayedColor(expected: Int) {
            val pixels = compose.onNodeWithTag("expression_avatar").captureToImage().toPixelMap()
            assertEquals(expected, pixels[pixels.width / 2, pixels.height / 2].toArgb())
        }
        assertDisplayedColor(Color.BLUE)
        compose.runOnIdle { stage.value = Stage.COMPANION; emotion.value = Emotion.LISTENING }
        assertDisplayedColor(Color.BLUE)
        compose.runOnIdle { emotion.value = Emotion.THINKING }
        assertDisplayedColor(Color.BLUE)
        compose.runOnIdle { horrorActive.value = true; emotion.value = Emotion.JEALOUS }
        assertDisplayedColor(Color.BLUE)
        compose.runOnIdle { stage.value = Stage.OBSESSION; horrorActive.value = false }
        assertDisplayedColor(Color.BLUE)
        compose.runOnIdle { horrorActive.value = true }
        assertDisplayedColor(Color.MAGENTA)
        compose.runOnIdle { horrorActive.value = false; emotion.value = Emotion.CALM }
        assertDisplayedColor(Color.BLUE)
    }


    @Test fun terminalScanMovesAcrossAStillPortraitInEachConversationState() {
        val pattern = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(64 * 64) { Color.rgb(it % 64 * 4, it / 64 * 4, 80) }
        pattern.setPixels(pixels, 0, 64, 0, 0, 64, 64)
        val photo = try { FileAvatarAssetStore.fromBitmap(pattern) } finally { pattern.recycle() }
        val smile = portrait(Color.GREEN)
        val selected = mutableStateOf<AvatarImage?>(photo)
        val emotion = mutableStateOf(Emotion.CALM)
        val freeze = mutableStateOf(false)
        val reduced = mutableStateOf(true)
        val speech = mutableStateOf(0f)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MiraTheme {
                CompositionLocalProvider(LocalAvatarImage provides selected.value, LocalSpeechOpening provides speech.value,
                    LocalAvatarExpressions provides mapOf(AvatarExpression.SMILE to smile)) {
                    MiraAvatar(Stage.COMPANION, emotion.value, freeze.value, "MIRA",
                        Modifier.size(120.dp).testTag("live_face"), terminal = true, reducedMotion = reduced.value)
                }
            }
        }
        fun frame() = compose.onNodeWithTag("live_face").captureToImage().toPixelMap()
        for (source in listOf(photo, null)) {
            selected.value = source
            reduced.value = true
            emotion.value = Emotion.CALM
            speech.value = 0f
            compose.mainClock.advanceTimeBy(64)
            val neutral = frame()
            emotion.value = Emotion.WARM
            compose.mainClock.advanceTimeBy(64)
            val warm = frame()
            emotion.value = Emotion.CALM
            var still = neutral
            fun changedRows(): List<Int> {
                val current = frame()
                return (0 until still.height).filter { y ->
                    (0 until still.width).any { x -> current[x, y] != still[x, y] }
                }
            }
            reduced.value = false
            var lastRow = -1
            for (phase in listOf(Emotion.CALM, Emotion.LISTENING, Emotion.THINKING, Emotion.WARM)) {
                still = if (phase == Emotion.WARM) warm else neutral
                emotion.value = phase
                speech.value = 1f
                compose.mainClock.advanceTimeBy(576)
                val rows = changedRows()
                assertTrue("Only a narrow scan band changes during $phase", rows.isNotEmpty() &&
                    rows.last() - rows.first() < still.height / 32 + 3)
                assertTrue("Scan continues down through $phase", rows.first() > lastRow)
                lastRow = rows.last()
            }
            freeze.value = true
            compose.mainClock.advanceTimeBy(64)
            assertTrue(changedRows().isEmpty())
            freeze.value = false
            reduced.value = true
            compose.mainClock.advanceTimeBy(960)
            assertTrue(changedRows().isEmpty())
        }
    }

    @Test fun terminalPortraitKeepsColorAndRestoresTheSameGridAfterEyeDetail() {
        val stripes = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val colors = IntArray(128 * 128) { if (it % 2 == 0) Color.BLUE else Color.GREEN }
        stripes.setPixels(colors, 0, 128, 0, 0, 128, 128)
        val image = try { FileAvatarAssetStore.fromBitmap(stripes) } finally { stripes.recycle() }
        val detail = mutableStateOf(false)
        compose.setContent {
            MiraTheme {
                CompositionLocalProvider(LocalAvatarImage provides image) {
                    MiraAvatar(Stage.OBSESSION, Emotion.CALM, true, "MIRA",
                        Modifier.size(120.dp).testTag("terminal_face"), terminal = true, revealEyes = detail.value)
                }
            }
        }
        fun row(fraction: Float): List<Int> {
            val pixels = compose.onNodeWithTag("terminal_face").captureToImage().toPixelMap()
            return (pixels.width / 4 until pixels.width * 3 / 4).map { pixels[it, (pixels.height * fraction).toInt()].toArgb() }
        }
        val eyes = row(.41f)
        assertTrue(eyes.any { Color.blue(it) > Color.red(it) || Color.green(it) > Color.red(it) })
        val cheeks = row(.62f)
        compose.runOnIdle { detail.value = true }
        assertNotEquals(eyes, row(.41f))
        assertEquals(cheeks, row(.62f))
        compose.runOnIdle { detail.value = false }
        assertEquals(eyes, row(.41f))
    }

    @Test fun editedAvatarKeepsBackgroundHairClothesAndFaceShapeFromReference() {
        val skin = Color.rgb(220, 174, 143)
        val reference = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).apply { eraseColor(skin) }
        val edited = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).apply { eraseColor(skin) }
        fun rect(bitmap: Bitmap, left: Float, top: Float, right: Float, bottom: Float, color: Int) {
            Canvas(bitmap).drawRect(left, top, right, bottom, Paint().apply { this.color = color })
        }
        try {
            rect(reference, 0f, 0f, 128f, 32f, Color.DKGRAY)
            rect(reference, 0f, 32f, 23f, 98f, Color.BLUE)
            rect(reference, 0f, 98f, 128f, 128f, Color.GREEN)
            reference.setPixel(0, 0, Color.TRANSPARENT)
            rect(edited, 0f, 0f, 256f, 64f, Color.MAGENTA)
            rect(edited, 0f, 64f, 46f, 196f, Color.RED)
            rect(edited, 0f, 196f, 256f, 256f, Color.YELLOW)
            rect(edited, 94f, 92f, 102f, 102f, Color.BLACK)
            rect(edited, 122f, 150f, 136f, 160f, Color.RED)
            rect(edited, 125f, 96f, 134f, 104f, Color.WHITE)
            val image = AvatarExpressionComposer.compose(reference, edited)
            val output = requireNotNull(BitmapFactory.decodeByteArray(image.png, 0, image.png.size))
            try {
                assertEquals(Color.BLACK, output.getPixel(49, 48))
                assertEquals(Color.RED, output.getPixel(64, 77))
                for ((x, y) in listOf(0 to 0, 48 to 18, 18 to 55, 63 to 50, 64 to 63, 64 to 110, 110 to 70)) {
                    assertEquals("pixel at ($x, $y)", reference.getPixel(x, y), output.getPixel(x, y))
                }
            } finally { output.recycle() }
        } finally {
            reference.recycle()
            edited.recycle()
        }
    }

    @Test fun mismatchedFaceIsRejectedBeforeCompositing() {
        val reference = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val edited = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
        try {
            assertThrows(IllegalArgumentException::class.java) { AvatarExpressionComposer.compose(reference, edited) }
        } finally {
            reference.recycle()
            edited.recycle()
        }
    }

    private fun portrait(color: Int): AvatarImage {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        return try { FileAvatarAssetStore.fromBitmap(bitmap) } finally { bitmap.recycle() }
    }
}
