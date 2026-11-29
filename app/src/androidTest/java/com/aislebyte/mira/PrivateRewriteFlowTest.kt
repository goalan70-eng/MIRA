package com.aislebyte.mira

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.view.inspector.WindowInspector
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import com.aislebyte.mira.sharing.readSharedParagraph
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PrivateRewriteFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val source = "Ask Ann about invoice 010-1234-5678 for ANN in the Annual report."
    private fun intent(text: String) = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    private fun waitTag(tag: String) = compose.waitUntil(15000) {
        compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }

    private fun share(text: String = source) {
        compose.activityRule.scenario.onActivity { activity ->
            activity.startActivity(intent(text).setClass(activity, MainActivity::class.java))
        }
        waitTag("rewrite_open")
        compose.onNodeWithTag("rewrite_open").performClick()
        waitTag("rewrite_preview")
    }

    @Test fun receivesPlainTextButNeverTreatsStreamsIntentsOrConflictingClipsAsAPassage() {
        val log = "untrusted log\n".repeat(500) + "END"
        assertEquals(log, readSharedParagraph(intent(log)))
        assertEquals("", readSharedParagraph(intent("x".repeat(32_001))))
        assertEquals(source, readSharedParagraph(intent(source)))
        assertEquals(source, readSharedParagraph(Intent(Intent.ACTION_SEND).setType("text/plain").apply {
            clipData = ClipData.newPlainText("", source)
        }))
        assertNull(readSharedParagraph(intent(source).apply { clipData = ClipData.newPlainText("", "other") }))
        assertNull(readSharedParagraph(intent(source).putExtra(Intent.EXTRA_STREAM, Uri.parse("content://provider/document/1"))))
        val thumbnail = Uri.parse("content://provider/image/1")
        assertEquals(source, readSharedParagraph(intent(source).putExtra(Intent.EXTRA_STREAM, thumbnail)) { it == thumbnail })
        assertNull(readSharedParagraph(intent(source).apply { clipData = ClipData.newIntent("", Intent(Intent.ACTION_VIEW)) }))
        assertNull(readSharedParagraph(intent(source).setAction(Intent.ACTION_SEND_MULTIPLE)))
    }

    @Test fun manualSelectionAndPatternMaskingCopyOnlyTheReviewedDraft() {
        share()
        val start = source.indexOf("Ann")
        compose.onNodeWithTag("rewrite_original").performSemanticsAction(SemanticsActions.SetSelection) {
            it(start, start + "Ann".length, false)
        }
        compose.onNodeWithTag("rewrite_add").performScrollTo().performClick()
        compose.waitUntil(25000) { SemanticsProperties.Disabled !in compose.onNodeWithTag("rewrite_copy").fetchSemanticsNode().config }
        val preview = compose.onNodeWithTag("rewrite_preview").fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        assertFalse(preview.contains("Ask Ann "))
        assertFalse(preview.contains("ANN"))
        assertTrue(preview.endsWith("in the Annual report."))
        assertFalse(preview.contains("010-1234-5678"))
        assertTrue(preview.contains("about invoice"))
        compose.onNodeWithTag("rewrite_copy").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("rewrite_preview").fetchSemanticsNodes().isEmpty() }
        // Removing the Compose dialog and transferring native window focus are separate events.
        // Android may return null to a clipboard reader until this app regains focus.
        val clipboard = compose.activity.getSystemService(ClipboardManager::class.java)
        var copied: ClipData? = null
        try {
            compose.waitUntil(10_000) {
                compose.runOnUiThread {
                    if (WindowInspector.getGlobalWindowViews().any { it.hasWindowFocus() }) {
                        copied = clipboard.primaryClip
                    }
                }
                copied != null
            }
            val clip = requireNotNull(copied)
            assertEquals(preview, clip.getItemAt(0).text?.toString())
            assertTrue(clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true)
        } finally {
            compose.runOnUiThread { clipboard.clearPrimaryClip() }
        }
    }

    @Test fun manuallyReselectingAnAuthorizationHeaderKeepsItsBareTokenMasked() {
        val value = "Basic example_token=="
        val log = "Authorization: $value\nRetry: example_token=="
        share(log)
        val start = log.indexOf(value)
        compose.onNodeWithTag("rewrite_original").performSemanticsAction(SemanticsActions.SetSelection) {
            it(start, start + value.length, false)
        }
        compose.onNodeWithTag("rewrite_add").performScrollTo().performClick()
        val preview = compose.onNodeWithTag("rewrite_preview").fetchSemanticsNode()
            .config[SemanticsProperties.Text].single().text
        assertFalse(preview.contains("example_token"))
        assertTrue(preview.contains("Retry: ["))
    }

    @Test fun sharedLogMasksQueryAndMultilineCredentialsBeforeCopyIsEnabled() {
        share("GET /?api_key=FixtureOrchid&lang=ko\nAPI key:\nFixtureViolet\nretry: FixtureOrchid FixtureViolet")
        compose.waitUntil(25_000) {
            SemanticsProperties.Disabled !in compose.onNodeWithTag("rewrite_copy").fetchSemanticsNode().config
        }
        val preview = compose.onNodeWithTag("rewrite_preview").fetchSemanticsNode()
            .config[SemanticsProperties.Text].single().text
        assertFalse(preview.contains("FixtureOrchid"))
        assertFalse(preview.contains("FixtureViolet"))
        assertTrue(preview.contains("&lang=ko\nAPI key:\n"))
        assertEquals(4, preview.lines().size)
    }

    @Test fun reviewsLongLogPagesAndMasksTheLastCredentialWithoutAModel() {
        val log = "20 INFO remote operation still waiting\n".repeat(65) +
            "66 ERROR api_key=syntheticLastCredential HTTP 403"
        share(log)
        val next = compose.onNodeWithTag("rewrite_preview_next")
        repeat(2) { next.performScrollTo().performClick() }
        val page = compose.onNodeWithTag("rewrite_preview").fetchSemanticsNode()
            .config[SemanticsProperties.Text].single().text
        assertTrue(page.contains("66 ERROR api_key="))
        assertTrue(page.endsWith("HTTP 403"))
        assertFalse(page.contains("syntheticLastCredential"))
        compose.onNodeWithTag("rewrite_copy").assertIsEnabled()
    }

    @Test fun backgroundDiscardsSharedOriginalAndPreview() {
        share()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.onNodeWithTag("rewrite_preview").assertDoesNotExist()
        compose.onNodeWithTag("rewrite_open").assertDoesNotExist()
        compose.onNodeWithText(source).assertDoesNotExist()
    }
}
