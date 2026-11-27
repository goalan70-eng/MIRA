package com.aislebyte.mira

import android.content.ClipboardManager
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.provider.MediaStore
import android.content.res.Resources
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import android.accessibilityservice.AccessibilityService
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.DeviceSetting
import com.aislebyte.core.DeviceSettingsHelp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceSettingsGuideUiTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: TestRule = RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)

    @Test
    fun aodCopiesTermOpensNativeSearchAndReturnsToGuide() {
        send("화면이 꺼져도 시계가 보이게 하고 싶어")
        compose.waitUntil(10_000) { compose.onNodeWithTag("settings_help").isDisplayed() }
        compose.onNodeWithTag("settings_search_copy").performScrollTo().performClick()
        waitForGuideWindow()
        compose.runOnUiThread {
            val clipboard = compose.activity.getSystemService(ClipboardManager::class.java)
            val ko = Resources.getSystem().configuration.locales[0].language == "ko"
            assertEquals(
                DeviceSettingsHelp.searchTerm(DeviceSetting.AOD, ko, Build.MANUFACTURER),
                clipboard.primaryClip?.getItemAt(0)?.text?.toString(),
            )
        }

        withNativeSettings("settings_search_open") { root ->
            root.hasEditableField()
        }
        compose.onNodeWithTag("settings_help").assertIsDisplayed()
    }

    @Test
    fun wifiOpensNativeSettingsWithoutAddingChatTurns() {
        val vm = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
        compose.waitUntil(10_000) { vm.state.value.loaded }
        val originalMessages = vm.state.value.data.messages
        send("와이파이 설정 열어줘")
        withNativeSettings("settings_direct_open") { root -> !root.hasEditableField() }
        compose.onNodeWithTag("settings_help").assertIsDisplayed()
        assertEquals(originalMessages, vm.state.value.data.messages)
    }

    @Test
    fun picksScreenshotAndHighlightsUsbDebugging() = withTestScreenshot("USB debugging") {
        send("USB 디버깅 설정 열어줘")
        withNativeSettings("settings_about_phone_open") { root -> !root.hasEditableField() }
        compose.onNodeWithTag("settings_screenshot_open").performScrollTo().performClick()
        compose.onNodeWithTag("settings_screenshot_guide").assertIsDisplayed()
        pickTestScreenshot("settings_screenshot_pick")
        compose.waitUntil(25_000) {
            compose.onAllNodesWithTag("settings_screenshot_highlight", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("settings_screenshot_highlight", useUnmergedTree = true)
            .performScrollTo().assertIsDisplayed()
    }

    @Test
    fun redactionFindsEmailAndSharesOnlyAfterASelection() = withTestScreenshot("alice@example.com") {
        compose.waitUntil(10_000) { compose.onNodeWithTag("settings_button").isDisplayed() }
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("settings_privacy").performScrollTo().performClick()
        compose.onNodeWithTag("settings_redact_screenshot").performScrollTo().performClick()
        compose.onNodeWithTag("redaction_share").assertIsNotEnabled()
        pickTestScreenshot("redaction_pick")
        waitForRedactionCandidate()
        val candidate = compose.onAllNodesWithTag("redaction_candidate").onFirst()
        candidate.performClick()
        compose.onNodeWithTag("redaction_share").assertIsNotEnabled()
        scrollRedactionTo("redaction_manual")
        compose.onNodeWithTag("redaction_manual").performClick()
        scrollRedactionTo("redaction_preview")
        compose.onNodeWithTag("redaction_preview").performTouchInput {
            swipe(center - Offset(80f, 25f), center + Offset(80f, 25f))
        }
        compose.onNodeWithTag("redaction_share").assertIsEnabled().performClick()
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        compose.waitUntil(10_000) {
            val pkg = automation.rootInActiveWindow?.packageName?.toString().orEmpty()
            pkg == "android" || "intentresolver" in pkg
        }
        automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
    }

    @Test
    fun splitCredentialValueIsSelectedAndCanBeReviewedBeforeSharing() = withTestScreenshot("API key:\nOrchidExample") {
        compose.waitUntil(10_000) { compose.onNodeWithTag("settings_button").isDisplayed() }
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("settings_privacy").performScrollTo().performClick()
        compose.onNodeWithTag("settings_redact_screenshot").performScrollTo().performClick()
        pickTestScreenshot("redaction_pick")
        waitForRedactionCandidate()
        val value = hasTestTag("redaction_candidate") and hasText("OrchidExample")
        compose.onNodeWithTag("redaction_body").performScrollToNode(value)
        compose.onNodeWithTag("redaction_share").assertIsEnabled()
        compose.onNode(value).performClick()
        compose.onNodeWithTag("redaction_share").assertIsNotEnabled()
        compose.onNode(value).performClick()
        compose.onNodeWithTag("redaction_share").assertIsEnabled()
    }

    @Test
    fun terminalPhotoGridKeepsLandscapeAndPortraitEdgesInColor() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = java.io.File.createTempFile("attachment-grid-", ".png", context.cacheDir)
        try {
            for ((width, height) in listOf(192 to 96, 96 to 192)) {
                val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = Canvas(image)
                    canvas.drawColor(Color.BLUE)
                    canvas.drawRect(0f, 0f, width / 2f, height.toFloat(), Paint().apply { color = Color.RED })
                    file.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                } finally { image.recycle() }
                val preview = kotlinx.coroutines.runBlocking {
                    com.aislebyte.mira.ui.decodeLocalImage(context.contentResolver, android.net.Uri.fromFile(file), 48)
                }
                try {
                    assertEquals(width / 4, preview.width)
                    assertEquals(height / 4, preview.height)
                    assertEquals(Color.RED, preview.getPixel(0, 0))
                    assertEquals(Color.BLUE, preview.getPixel(preview.width - 1, preview.height - 1))
                } finally { preview.recycle() }
            }
        } finally { file.delete() }
    }

    @Test
    fun chatAttachmentOpensRedactionAndKeepsTheEditThroughRecreation() = withTestScreenshot("alice@example.com") {
        val vm = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
        compose.waitUntil(10_000) { vm.state.value.loaded && compose.onNodeWithTag("chat_tools").isDisplayed() }
        val original = vm.state.value.data.messages
        pickTestScreenshot("chat_attach_image")
        compose.waitUntil(10_000) { compose.onNodeWithTag("chat_attachment").isDisplayed() }
        compose.onNodeWithTag("chat_input").performTextInput("사진 속 개인정보 지워줘")
        compose.onNodeWithTag("send_button").performClick()
        waitForRedactionCandidate()
        compose.onNodeWithTag("redaction_share").assertIsEnabled()
        compose.onAllNodesWithTag("redaction_candidate").onFirst().performClick().assertIsOff()
        compose.activityRule.scenario.recreate()
        waitForRedactionCandidate()
        compose.onAllNodesWithTag("redaction_candidate").onFirst().assertIsOff()
        compose.onNodeWithTag("redaction_share").assertIsNotEnabled()
        assertEquals(original, vm.state.value.data.messages)
        compose.onNodeWithTag("redaction_close").performClick()
        compose.onNodeWithTag("chat_attachment").assertDoesNotExist()
    }

    @Test
    fun welcomePhotoOpensPickerAndRedactsWithoutSending() = withTestScreenshot("hello@example.com") {
        val vm = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
        compose.waitUntil(10_000) { vm.state.value.loaded && compose.onNodeWithTag("starter_redact_photo").isDisplayed() }
        val original = vm.state.value.data.messages
        pickTestScreenshot("starter_redact_photo")
        waitForRedactionCandidate()
        compose.onNodeWithTag("redaction_share").assertIsEnabled()
        compose.onNodeWithTag("redaction_close").performClick()
        compose.onNodeWithTag("starter_redact_photo").assertIsDisplayed()
        compose.onNodeWithTag("chat_attachment").assertDoesNotExist()
        assertEquals(original, vm.state.value.data.messages)
    }

    @Test
    fun attachedImageCanOpenRedactionWithoutTyping() = withTestScreenshot("bob@example.com") {
        val vm = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
        compose.waitUntil(10_000) { vm.state.value.loaded && compose.onNodeWithTag("chat_tools").isDisplayed() }
        val original = vm.state.value.data.messages
        pickTestScreenshot("chat_attach_image")
        compose.waitUntil(10_000) { compose.onNodeWithTag("chat_attachment").isDisplayed() }
        compose.onNodeWithTag("send_button").assertIsEnabled().performClick()
        waitForRedactionCandidate()
        compose.onNodeWithTag("redaction_share").assertIsEnabled()
        assertEquals(original, vm.state.value.data.messages)
    }

    @Test
    fun attachedImageAlsoAcceptsAnEnglishRequest() = withTestScreenshot("english@example.com") {
        compose.waitUntil(10_000) { compose.onNodeWithTag("chat_tools").isDisplayed() }
        pickTestScreenshot("chat_attach_image")
        compose.waitUntil(10_000) { compose.onNodeWithTag("chat_attachment").isDisplayed() }
        send("Hide the email address")
        waitForRedactionCandidate()
        compose.onNodeWithTag("redaction_share").assertIsEnabled()
    }

    @Test
    fun removingChatImageAndRequestingPrivacyOffersAnEmptyImagePicker() = withTestScreenshot("charlie@example.com") {
        compose.waitUntil(10_000) { compose.onNodeWithTag("chat_tools").isDisplayed() }
        pickTestScreenshot("chat_attach_image")
        compose.waitUntil(10_000) { compose.onNodeWithTag("terminal_photo_preview").isDisplayed() }
        compose.onNodeWithTag("terminal_photo_preview").performClick()
        compose.onNodeWithTag("terminal_photo_detail").assertIsDisplayed()
        compose.onNodeWithTag("terminal_photo_close").performClick()
        compose.onNodeWithTag("chat_attachment_remove").performClick()
        compose.onNodeWithTag("terminal_photo_preview").assertDoesNotExist()
        compose.onNodeWithTag("chat_attachment").assertDoesNotExist()
        send("개인정보 가려줘")
        compose.onNodeWithTag("redaction_pick").assertIsEnabled()
        compose.onNodeWithTag("redaction_share").assertIsNotEnabled()
    }

    @Test
    fun chatImageTextCanBeSelectedByWordSentenceAndLine() = withTestScreenshot("The sky is blue. Stay calm.") {
        compose.waitUntil(10_000) { compose.onNodeWithTag("chat_tools").isDisplayed() }
        pickTestScreenshot("chat_attach_image")
        compose.waitUntil(10_000) { compose.onNodeWithTag("chat_attachment").isDisplayed() }
        send("가려줘")
        waitForRedactionReady()
        compose.onNodeWithTag("redaction_share").assertIsNotEnabled()

        scrollRedactionTo("redaction_unit_WORD")
        compose.onNodeWithTag("redaction_unit_WORD").performClick()
        val word = hasTestTag("redaction_segment") and hasText("sky")
        compose.onNodeWithTag("redaction_body").performScrollToNode(word)
        compose.onNode(word).assertIsOff().performClick()
        compose.onNodeWithTag("redaction_share").assertIsEnabled()

        scrollRedactionTo("redaction_unit_SENTENCE")
        compose.onNodeWithTag("redaction_unit_SENTENCE").performClick()
        val first = hasTestTag("redaction_segment") and hasText("The sky is blue.")
        compose.onNodeWithTag("redaction_body").performScrollToNode(first)
        assertEquals(ToggleableState.Indeterminate, compose.onNode(first).fetchSemanticsNode().config[SemanticsProperties.ToggleableState])
        val second = hasTestTag("redaction_segment") and hasText("Stay calm.")
        compose.onNodeWithTag("redaction_body").performScrollToNode(second)
        compose.onNode(second).assertIsOff().performClick()

        scrollRedactionTo("redaction_cover_BACKGROUND")
        compose.onNodeWithTag("redaction_cover_BACKGROUND").performClick().assertIsSelected()
        scrollRedactionTo("redaction_unit_LINE")
        compose.onNodeWithTag("redaction_unit_LINE").performClick()
        scrollRedactionTo("redaction_segment")
        assertEquals(ToggleableState.Indeterminate,
            compose.onAllNodesWithTag("redaction_segment").onFirst().fetchSemanticsNode().config[SemanticsProperties.ToggleableState])
        scrollRedactionTo("redaction_clear")
        compose.onNodeWithTag("redaction_clear").performClick()
        compose.onNodeWithTag("redaction_share").assertIsNotEnabled()
    }

    @Test
    fun photoCleanupIsHiddenUntilTheUserDisclosesABreakup() {
        val vm = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
        compose.waitUntil(10_000) { vm.state.value.loaded && compose.onNodeWithTag("settings_button").isDisplayed() }
        compose.onNodeWithTag("breakup_photo_offer").assertDoesNotExist()
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("settings_privacy").performScrollTo().performClick()
        compose.onNodeWithTag("settings_person_photo_cleanup").assertDoesNotExist()
        compose.onNodeWithTag("settings_close").performClick()

        val otherPerson = "친구가 여자친구랑 헤어졌어"
        send(otherPerson)
        compose.waitUntil(10_000) { vm.state.value.data.messages.any { it.text == otherPerson } && !vm.state.value.busy }
        compose.onNodeWithTag("breakup_photo_offer").assertDoesNotExist()

        send("나 연인과 헤어졌어")
        compose.waitUntil(10_000) { compose.onNodeWithTag("breakup_photo_open").isDisplayed() }
        compose.onNodeWithTag("person_photo_cleanup").assertDoesNotExist()
        compose.onNodeWithTag("breakup_photo_dismiss").performClick()
        compose.onNodeWithTag("breakup_photo_offer").assertDoesNotExist()

        send("애인이랑 헤어졌어요")
        compose.waitUntil(10_000) { compose.onNodeWithTag("breakup_photo_open").isDisplayed() }
        compose.onNodeWithTag("breakup_photo_open").performClick()
        compose.onNodeWithTag("person_photo_reference").assertIsEnabled()
        compose.onNodeWithTag("person_photo_candidates").assertDoesNotExist()
        compose.onNodeWithTag("person_photo_progress").assertDoesNotExist()
        compose.onNodeWithTag("person_photo_trash").assertIsNotEnabled()
        compose.onNodeWithTag("person_photo_close").performClick()
        compose.onNodeWithTag("breakup_photo_offer").assertDoesNotExist()
    }

    private fun waitForRedactionCandidate() {
        waitForRedactionReady()
        scrollRedactionTo("redaction_candidate")
    }

    private fun waitForRedactionReady() {
        compose.waitUntil(35_000) {
            compose.onAllNodesWithTag("redaction_ready").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun scrollRedactionTo(tag: String) {
        compose.onNodeWithTag("redaction_body").performScrollToNode(hasTestTag(tag))
    }

    private fun withTestScreenshot(label: String, exercise: () -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val resolver = instrumentation.targetContext.contentResolver
        val name = "MIRA-settings-guide-test-${System.currentTimeMillis()}.png"
        val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures")
            put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis())
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }))
        try {
            val image = Bitmap.createBitmap(1000, 480, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(image)
                canvas.drawColor(Color.WHITE)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.BLACK
                    textSize = 72f
                }
                label.lines().forEachIndexed { index, line ->
                    canvas.drawText(line, 65f, 170f + index * 84f, paint)
                }
                checkNotNull(resolver.openOutputStream(uri)).use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                image.recycle()
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)

            exercise()
        } finally {
            resolver.delete(uri, null, null)
        }
    }

    private fun pickTestScreenshot(button: String) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        if (button == "chat_attach_image") compose.onNodeWithTag("chat_tools").performClick()
        val picker = compose.onNodeWithTag(button)
        if (!picker.isDisplayed()) picker.performScrollTo()
        picker.performClick()
        var thumbnail: AccessibilityNodeInfo? = null
        compose.waitUntil(10_000) {
            thumbnail = automation.rootInActiveWindow?.findPickerImage()
            thumbnail != null
        }
        check(thumbnail?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
    }

    private fun AccessibilityNodeInfo.findPickerImage(): AccessibilityNodeInfo? {
        val pickerPackage = packageName?.toString().orEmpty()
        val oldPickerThumbnail = "providers.media" in pickerPackage &&
            viewIdResourceName?.substringAfterLast('/') == "icon_thumbnail"
        val newPickerThumbnail = "photopicker" in pickerPackage &&
            contentDescription?.toString()?.let { it.startsWith("Photo taken on ") || "촬영" in it } == true
        if (oldPickerThumbnail || newPickerThumbnail) {
            return generateSequence(this) { it.parent }.firstOrNull { it.isClickable }
        }
        return (0 until childCount).firstNotNullOfOrNull { getChild(it)?.findPickerImage() }
    }

    private fun send(text: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("chat_input").fetchSemanticsNodes().isNotEmpty() &&
                compose.activity.hasWindowFocus()
        }
        compose.onNodeWithTag("chat_input").performTextInput(text)
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("send_button").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("send_button").performClick()
    }

    private fun withNativeSettings(button: String, verify: (AccessibilityNodeInfo) -> Boolean) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        compose.onNodeWithTag(button).performScrollTo().performClick()
        try {
            compose.waitUntil(10_000) {
                val root = automation.rootInActiveWindow
                root != null && root.isSettingsWindow() && verify(root)
            }
        } finally {
            // Settings search may first close the keyboard before returning to MIRA.
            for (attempt in 1..3) {
                if (automation.rootInActiveWindow?.isSettingsWindow() != true) break
                automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                try {
                    waitForGuideWindow(timeoutMillis = 2_000)
                    break
                } catch (_: ComposeTimeoutException) {
                    // Check the current window before sending another back action.
                }
            }
        }
        waitForGuideWindow()
    }

    private fun waitForGuideWindow(timeoutMillis: Long = 10_000) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        compose.waitUntil(timeoutMillis) {
            instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString() ==
                instrumentation.targetContext.packageName
        }
    }

    private fun AccessibilityNodeInfo.isSettingsWindow(): Boolean =
        packageName?.toString() in setOf("com.android.settings", "com.google.android.settings.intelligence")

    private fun AccessibilityNodeInfo.hasEditableField(): Boolean =
        isEditable || (0 until childCount).any { getChild(it)?.hasEditableField() == true }
}
