package com.aislebyte.mira

import android.content.ContentValues
import android.graphics.Rect
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.mira.ui.ChatAttachment
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatToolRequestUiTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)
    private val vm get() = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
    private val automation get() = InstrumentationRegistry.getInstrumentation().uiAutomation

    @Test fun cloudAdventureRequestOpensEditableGameBriefOutsidePrivateHistory() {
        ready()
        val before = vm.state.value.data.messages
        val brief = "클라우드로 등대 대화형 모험 만들어줘"
        send(brief)
        compose.onNodeWithTag("genre_STORY").assertIsSelected()
        if (vm.cloudGamesConfigured) {
            compose.onNodeWithTag("game_cloud").assertIsSelected()
            compose.onNodeWithTag("game_create").assertIsNotEnabled()
            compose.onNodeWithText(brief).assertDoesNotExist()
        } else {
            compose.onNodeWithTag("game_notice").assertExists()
            compose.onNodeWithTag("game_theme").performScrollTo().assertTextContains(brief)
        }
        compose.onNodeWithTag("game_close").performClick()
        assertEquals(before, vm.state.value.data.messages)
    }

    @Test fun privateDocumentReviewTakesPrecedenceOverGameDirection() {
        ready()
        val before = vm.state.value.data.messages
        send("내 PDF를 요약해줘. 클라우드로 퀴즈 게임 만들어줘")
        compose.onNodeWithTag("secure_document_choose").assertIsDisplayed()
        compose.onNodeWithTag("game_cloud").assertDoesNotExist()
        assertEquals(before, vm.state.value.data.messages)
    }

    @Test fun textRequestOpensSecureReviewAndAsksForAFile() {
        ready()
        val before = vm.state.value.data.messages
        send("PDF를 요약할 수 있어?")
        compose.onNodeWithTag("secure_document_choose").assertIsDisplayed()
        compose.onNodeWithTag("secure_document_close").performClick()
        assertEquals(before, vm.state.value.data.messages)
    }

    @Test fun settingsRequestOpensDataControlsWithoutTogglingConsent() {
        ready()
        val before = vm.state.value.data
        send("대화 저장을 끄려면 어떻게 해?")
        compose.onNodeWithTag("consent_history").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("settings_home").assertIsDisplayed()
        assertEquals(before.consent, vm.state.value.data.consent)
        assertEquals(before.messages, vm.state.value.data.messages)
    }

    @Test fun unsupportedDraftAndUnexpectedProviderCannotReachDialogue() {
        ready()
        val before = vm.state.value.data.messages
        val unexpected = ChatAttachment.Document(Uri.parse("content://example.invalid/document/fixture"))
        compose.runOnIdle { vm.chatAttachment.value = unexpected }
        send("오늘 기분은 어때?")
        compose.onNodeWithTag("chat_attachment").assertIsDisplayed()
        compose.onNodeWithTag("secure_document_panel").assertDoesNotExist()
        assertEquals("오늘 기분은 어때?", vm.chatDraft.value)
        assertEquals(before, vm.state.value.data.messages)

        compose.onNodeWithTag("chat_input").performTextReplacement("요약해줘")
        compose.onNodeWithTag("send_button").performClick()
        compose.waitUntil(10_000) {
            val localFileGuidance = listOf("from internal storage or Downloads", "내부 저장소나 다운로드 폴더의 파일")
            localFileGuidance.any { compose.onAllNodesWithText(it, substring = true).fetchSemanticsNodes().isNotEmpty() }
        }
        assertEquals(before, vm.state.value.data.messages)
    }

    @Test fun selectsLocalTxtAndReviewsItFromChatWithoutAddingATurn() {
        ready()
        val before = vm.state.value.data.messages
        val name = "MiraChatFixture-" + UUID.randomUUID().toString().take(8) + ".txt"
        val sample = "Synthetic attached text for secure review."
        val resolver = compose.activity.contentResolver
        val downloads = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val fixture = requireNotNull(resolver.insert(downloads, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Download")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }))
        try {
            requireNotNull(resolver.openOutputStream(fixture)).use { it.write(sample.encodeToByteArray()) }
            resolver.update(fixture, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            compose.onNodeWithTag("chat_tools").performClick()
            compose.onNodeWithTag("chat_attach_document").performClick()
            compose.pickFromDownloads(name)
            compose.waitUntil(10_000) {
                automation.rootInActiveWindow?.packageName?.toString() == compose.activity.packageName &&
                    vm.chatAttachment.value is ChatAttachment.Document
            }
            waitForTag("chat_attachment")
            val attachment = vm.chatAttachment.value as ChatAttachment.Document
            assertEquals("com.android.providers.downloads.documents", attachment.uri.authority)
            send("이 첨부 문서 요약해줘")
            waitForTag("secure_document_panel")
            try {
                compose.waitUntil(15_000) { compose.onAllNodesWithText(sample).fetchSemanticsNodes().isNotEmpty() }
            } catch (timeout: ComposeTimeoutException) {
                throw AssertionError(compose.onNodeWithTag("secure_document_panel").printToString(maxDepth = 6), timeout)
            }
            compose.onNodeWithText(sample).assertIsDisplayed()
            compose.onNodeWithTag("secure_document_close").performClick()
            compose.onNodeWithTag("chat_attachment").assertDoesNotExist()
            assertEquals(before, vm.state.value.data.messages)
        } finally {
            resolver.delete(fixture, null, null)
        }
    }

    private fun ready() {
        compose.waitUntil(10_000) { vm.state.value.loaded }
        waitForTag("chat_input")
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun send(text: String) {
        compose.onNodeWithTag("chat_input").performTextInput(text)
        compose.onNodeWithTag("send_button").assertIsEnabled().performClick()
    }

}

internal fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.pickFromDownloads(name: String) {
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    fun root() = automation.rootInActiveWindow?.takeIf { it.packageName?.contains("documentsui") == true }
    fun document() = root()?.firstMatch {
        it.text?.toString() == name || it.contentDescription?.toString()?.startsWith("$name,") == true
    }
    fun roots() = root()?.firstMatch { node ->
        node.isVisibleToUser && node.isClickable && (
            node.contentDescription?.toString()?.lowercase() in
                setOf("show roots", "open navigation drawer", "탐색 메뉴 열기", "루트 표시") ||
            (node.className == "android.widget.ImageButton" &&
                node.parent?.viewIdResourceName?.substringAfterLast('/') == "toolbar" &&
                node.viewIdResourceName == null)
        )
    }
    // Select the actual local Downloads root even when the fixture is visible in Recents.
    val downloadLabels = setOf("Downloads", "Download", "다운로드")
    fun downloadsLabel() = root()?.firstMatch { it.isVisibleToUser && it.text?.toString() in downloadLabels }
    fun downloadsRoot() = downloadsLabel()?.let { label ->
        val parents = generateSequence(label) { it.parent }
        if (parents.none { it.viewIdResourceName?.substringAfterLast('/') in setOf("roots_list", "container_roots") }) null
        else generateSequence(label) { it.parent }.firstOrNull { it.isClickable }
    }
    // A restored Downloads folder or an already-open drawer does not require a navigation button.
    try {
        waitUntil(15_000) { downloadsLabel() != null || roots() != null }
    } catch (timeout: ComposeTimeoutException) {
        val window = automation.rootInActiveWindow
        throw AssertionError("Downloads picker unavailable (window package=" + window?.packageName + ", class=" + window?.className + ")", timeout)
    }
    if (downloadsRoot() != null) {
        check(downloadsRoot()?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
    } else if (downloadsLabel() == null) {
        var drawerClick = 0L
        waitUntil(15_000) {
            if (downloadsLabel() != null) true else {
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - drawerClick >= 1500L && roots()?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) drawerClick = now
                false
            }
        }
        val destination = generateSequence(downloadsLabel()) { it.parent }.firstOrNull { it.isClickable }
        check(destination?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
    }
    waitUntil(15_000) { document() != null }
    val targetPackage = InstrumentationRegistry.getInstrumentation().targetContext.packageName
    var lastClick = 0L
    waitUntil(15_000) {
        if (automation.rootInActiveWindow?.packageName?.toString() == targetPackage) return@waitUntil true
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastClick >= 1200L) {
            val confirm = root()?.firstMatch {
                it.isVisibleToUser && it.isEnabled && it.isClickable &&
                    it.text?.toString()?.lowercase() in setOf("open", "열기", "select", "선택")
            }
            val node = confirm ?: document()
            if (node != null && node.isVisibleToUser) {
                val target = generateSequence(node) { it.parent }.firstOrNull { it.isClickable } ?: node
                if (!target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    val bounds = Rect().also { node.getBoundsInScreen(it) }
                    if (!bounds.isEmpty) shell("input tap " + bounds.centerX() + " " + bounds.centerY())
                }
                lastClick = now
            }
        }
        false
    }
}

private fun shell(command: String) {
    ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)).use { it.readBytes() }
}

private fun AccessibilityNodeInfo.firstMatch(predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? =
    if (predicate(this)) this else (0 until childCount).firstNotNullOfOrNull { getChild(it)?.firstMatch(predicate) }
