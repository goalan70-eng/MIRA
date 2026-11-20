package com.aislebyte.mira

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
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

    private fun share() {
        compose.activityRule.scenario.onActivity { activity ->
            activity.startActivity(intent(source).setClass(activity, MainActivity::class.java))
        }
        waitTag("rewrite_open")
        compose.onNodeWithTag("rewrite_open").performClick()
        waitTag("rewrite_preview")
    }

    @Test fun receivesPlainTextButNeverTreatsStreamsIntentsOrConflictingClipsAsAPassage() {
        assertEquals(source, readSharedParagraph(intent(source)))
        assertEquals(source, readSharedParagraph(Intent(Intent.ACTION_SEND).setType("text/plain").apply {
            clipData = ClipData.newPlainText("", source)
        }))
        assertNull(readSharedParagraph(intent(source).apply { clipData = ClipData.newPlainText("", "other") }))
        assertNull(readSharedParagraph(intent(source).putExtra(Intent.EXTRA_STREAM, Uri.parse("content://provider/document/1"))))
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
        val preview = compose.onNodeWithTag("rewrite_preview").fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        assertFalse(preview.contains("Ask Ann "))
        assertFalse(preview.contains("ANN"))
        assertTrue(preview.endsWith("in the Annual report."))
        assertFalse(preview.contains("010-1234-5678"))
        assertTrue(preview.contains("about invoice"))
        compose.waitUntil(25000) { SemanticsProperties.Disabled !in compose.onNodeWithTag("rewrite_copy").fetchSemanticsNode().config }
        compose.onNodeWithTag("rewrite_copy").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithTag("rewrite_preview").fetchSemanticsNodes().isEmpty() }
        compose.activityRule.scenario.onActivity {
            val clipboard = it.getSystemService(ClipboardManager::class.java)
            try {
                assertEquals(preview, clipboard.primaryClip?.getItemAt(0)?.text?.toString())
                assertTrue(clipboard.primaryClipDescription?.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true)
            } finally { clipboard.clearPrimaryClip() }
        }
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
