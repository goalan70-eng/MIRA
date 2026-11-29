package com.aislebyte.mira

import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.mira.sharing.*
import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class RelayFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun waitFor(tag: String) = compose.waitUntil(15000) {
        compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }

    private fun share(text: String) {
        compose.activityRule.scenario.onActivity {
            it.startActivity(Intent(it, MainActivity::class.java).setAction(Intent.ACTION_SEND)
                .setType("text/plain").putExtra(Intent.EXTRA_TEXT, text))
        }
        waitFor("shared_open_relay")
        compose.onNodeWithTag("shared_open_relay").performClick()
        waitFor("relay_save")
    }

    @Test fun tooLongPasteWarningDoesNotOutliveItsEditor() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = RelayStore(context)
        assumeTrue(store.load() == null)
        val original = "Synthetic relay original 18273"
        val tooLong = "a".repeat(PrivateRewrite.MAX_CHARS + 1)
        val warning = hasText("too long to paste", substring = true) or hasText("붙여넣지 못했어요", substring = true)
        fun reopenEditor() {
            compose.onNodeWithTag("relay_add_result").performScrollTo().performClick()
            waitFor("relay_input")
        }
        try {
            share(original)
            compose.onNodeWithTag("relay_input").performTextReplacement(tooLong)
            compose.onNode(warning).assertExists()
            compose.onNodeWithTag("relay_save").performScrollTo().performClick()
            waitFor("relay_add_result")
            reopenEditor()
            compose.onNode(warning).assertDoesNotExist()
            compose.onNodeWithTag("relay_input").performTextReplacement(tooLong)
            compose.onNode(warning).assertExists()
            compose.onNode((hasText("Back to review") or hasText("검토 기록으로")) and hasClickAction())
                .performScrollTo().performClick()
            reopenEditor()
            compose.onNode(warning).assertDoesNotExist()
        } finally {
            store.load()?.takeIf { it.entries.first() == original }?.let { store.replace(it, null) }
        }
    }

    @Test fun sharedAnswersRemainSeparateAndResumeAfterRecreation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = RelayStore(context)
        assumeTrue(store.load() == null)
        val original = "Synthetic relay original 42719"
        val review = "Synthetic relay critique 49375"
        try {
            share("Shared conversation: https://chatgpt.com/share/example")
            compose.onNodeWithTag("relay_save").assertIsNotEnabled()
            compose.onNodeWithTag("relay_input").performTextReplacement(original)
            compose.onNodeWithTag("relay_save").performScrollTo().performClick()
            waitFor("relay_show_prompt")
            val first = requireNotNull(store.load())
            val dispatch = relayIntent(first.next, first.prompt(false))
            assertEquals("com.google.android.apps.bard", dispatch.`package`)
            assertEquals("text/plain", dispatch.type)
            assertTrue(dispatch.getStringExtra(Intent.EXTRA_TEXT)!!.contains(original))
            val file = File(context.noBackupFilesDir, "answer-relay-v1.bin")
            assertFalse(file.readBytes().toString(Charsets.ISO_8859_1).contains(original))

            // Copying opens the target, or the Google app for Gemini, and would cover MIRA.
            val launchable = listOf(first.next.packageName, "com.google.android.googlequicksearchbox")
                .any { context.packageManager.getLaunchIntentForPackage(it) != null }
            if (dispatch.resolveActivity(context.packageManager) == null && !launchable) {
                compose.onNodeWithTag("relay_show_prompt").performScrollTo().performClick()
                compose.onNodeWithTag("relay_share").performScrollTo().performClick()
                // Without the target app, sharing opens the system chooser over MIRA.
                val instrumentation = InstrumentationRegistry.getInstrumentation()
                compose.waitUntil(15000) {
                    instrumentation.uiAutomation.rootInActiveWindow?.packageName?.contains("intentresolver") == true
                }
                instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                waitFor("relay_copy")
                compose.onNodeWithTag("relay_copy").performScrollTo().performClick()
                // Android hides the clipboard until the app has window focus again.
                compose.waitUntil(15000) {
                    compose.activity.getSystemService(android.content.ClipboardManager::class.java).primaryClip != null
                }
                compose.runOnIdle {
                    val clip = compose.activity.getSystemService(android.content.ClipboardManager::class.java).primaryClip
                    val copied = clip!!.getItemAt(0).text.toString()
                    assertTrue(copied == first.prompt(true) || copied == first.prompt(false))
                    assertTrue(clip.description.extras.getBoolean("android.content.extra.IS_SENSITIVE"))
                }
                assertEquals(1, store.load()!!.entries.size)
            }
            compose.activityRule.scenario.recreate()
            waitFor("relay_show_prompt")
            share(review)
            compose.onNodeWithTag("relay_input").performTextReplacement(review + " edited")
            compose.activityRule.scenario.recreate()
            waitFor("relay_input")
            compose.onNodeWithTag("relay_input").assertTextContains(review + " edited")
            assertEquals(1, store.load()!!.entries.size)
            compose.onNodeWithTag("relay_input").performTextReplacement(review)
            compose.onNodeWithTag("relay_save").performScrollTo().performClick()
            waitFor("relay_show_prompt")
            compose.onNodeWithTag("relay_show_prompt").performScrollTo().performClick()
            waitFor("relay_share")
            val second = requireNotNull(store.load())
            assertEquals(listOf(original, review), second.entries)
            assertEquals(RelayBot.CHATGPT, second.next)
            assertThrows(IllegalStateException::class.java) { store.replace(first, null) }
            assertTrue(second.prompt(true).contains(review))
            share("Synthetic revised answer")
            compose.onNodeWithTag("relay_save").performScrollTo().performClick()
            waitFor("relay_show_prompt")
            assertEquals(3, store.load()!!.entries.size)
            compose.onNodeWithTag("relay_delete").performScrollTo().performClick()
            compose.onNodeWithTag("relay_confirm_delete").performScrollTo().performClick()
            waitFor("relay_save")
            assertNull(store.load())
        } finally {
            store.load()?.takeIf { it.entries.first() == original }?.let { store.replace(it, null) }
        }
    }
}
