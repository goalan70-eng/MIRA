package com.aislebyte.mira

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aislebyte.core.*
import com.aislebyte.mira.horror.HorrorTextStyle
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Authored, explicitly selected demo only. No Firebase generation or paid calls. */
@RunWith(AndroidJUnit4::class)
class AutomaticSceneDirectorUiTest {
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules:org.junit.rules.TestRule = org.junit.rules.RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)
    private val vm get()=ViewModelProvider(compose.activity)[MiraViewModel::class.java]
    private val app get()=compose.activity.application as MiraApplication
    private var oldMotion:Boolean?=null
    private var oldTerminal:Boolean?=null
    private fun ready() { compose.waitUntil(10_000) { vm.state.value.loaded && compose.activity.hasWindowFocus() } }
    @After fun restore() {
        compose.runOnUiThread { vm.setAutoDirector(false);vm.setHorrorAtmosphere(false);vm.setHorrorNotifications(false) }
        oldTerminal?.let { runBlocking { app.appearanceStore.setTerminalChat(it) } }
        oldMotion?.let { runBlocking { app.appearanceStore.setReduceMotion(it) } }
    }
    private fun configure(reduced:Boolean=false) {
        ready();oldMotion=app.appearanceStore.state.value.reduceMotion
        val layout = androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("portraitLayout")
        runBlocking {
            if (layout != null) {
                oldTerminal = app.appearanceStore.state.value.terminalChat
                app.appearanceStore.setTerminalChat(layout == "terminal")
            }
            app.appearanceStore.setReduceMotion(reduced)
        }
        compose.runOnUiThread { vm.setDemo(true) }
        if(vm.state.value.data.stage==Stage.ASSISTANT) {
            compose.runOnUiThread { vm.setStage(Stage.COMPANION) }
            compose.waitUntil(5000) { vm.state.value.data.stage==Stage.COMPANION }
        }
        compose.runOnUiThread { vm.setStage(Stage.OBSESSION);vm.setConsent(ConsentScope.HORROR,true);vm.setIntensity(2) }
        compose.waitUntil(5000) { vm.state.value.demo && vm.state.value.data.stage==Stage.OBSESSION && vm.state.value.data.intensity==2 && vm.state.value.data.consent.horror }
        compose.runOnUiThread { vm.setHorrorTextStyle(HorrorTextStyle.ECHO);vm.setHorrorUnicode(true);vm.setHorrorAtmosphere(true);vm.setAutoDirector(true) }
        compose.waitUntil(5000) { vm.state.value.directorPreferences.let { it.enabled && it.atmosphere && it.reducedMotion==reduced } }
    }
    private fun send(text:String="주말에 읽을 짧은 책을 추천해줘") {
        compose.onNodeWithTag("chat_input").performTextInput(text)
        compose.onNodeWithTag("chat_input").performImeAction()
    }
    @Test fun glitchModeTurnsTheDirectorOnWithoutGrantingCloudConsent() {
        ready();compose.runOnUiThread { vm.setChatMode(ChatMode.NORMAL) }
        compose.waitUntil(5000) { vm.state.value.data.chatMode==ChatMode.NORMAL && !vm.horrorOptions.value.autoDirector }
        val cloud=vm.state.value.data.consent.cloudStory
        compose.runOnUiThread { vm.setChatMode(ChatMode.GLITCH) }
        compose.waitUntil(5000) { vm.horrorOptions.value.let { it.autoDirector && it.closeUp && it.unicode && it.autoPortraits } &&
            vm.state.value.directorPreferences.enabled }
        assertEquals(cloud,vm.state.value.data.consent.cloudStory)
        compose.runOnUiThread { vm.setChatMode(ChatMode.NORMAL) }
        compose.waitUntil(5000) { vm.horrorOptions.value.let { !it.autoDirector && !it.closeUp && !it.autoPortraits } &&
            !vm.state.value.directorPreferences.enabled }
    }
    @Test fun explicitDemoAutomaticallyPlansPlaysAndRecoversWithCanonicalHistory() {
        configure();send()
        compose.waitUntil(5000) { vm.state.value.effect!=null }
        val active=vm.state.value.effect!!;val original=vm.state.value.data.messages
        assertEquals(EventType.DIRECTED_SCENE,active.envelope.proposal.type)
        assertEquals(StorySource.SCRIPTED_DEMO,active.envelope.source)
        assertEquals(SceneStyle.ECHO,active.envelope.proposal.scene!!.style)
        // A permitted effect is optional: assert the actual proposal, not a fixed legacy sequence.
        if (active.envelope.proposal.scene!!.steps.any { it.effect == SceneEffect.ATMOSPHERE }) {
            compose.waitUntil(5000) { compose.onAllNodesWithTag("horror_atmosphere").fetchSemanticsNodes().isNotEmpty() }
        } else compose.onNodeWithTag("horror_atmosphere").assertDoesNotExist()
        compose.onNodeWithTag("story_source_SCRIPTED_DEMO").assertIsDisplayed()
        compose.onAllNodesWithTag("message_MIRA").onLast().assertTextEquals(original.last().text)
        compose.onNodeWithTag("mode_button").assertIsDisplayed().assertHasClickAction()
        compose.waitUntil(5000) { vm.state.value.effect==null }
        compose.onNodeWithTag("horror_atmosphere").assertDoesNotExist()
        assertEquals(original,vm.state.value.data.messages)
        assertEquals(original.size,original.map { it.id }.toSet().size)
        assertFalse(vm.state.value.directorHistory.interrupted)
    }
    // Capture short beats during drawing; a synchronized test-tree query may wait until the whole scene is idle.
    private fun observeScene(first: String, second: String, send: () -> Unit): List<Message> {
        val seen = mutableListOf<Set<String>>()
        val watched = setOf(first, second)
        val bounds = mutableMapOf<String, androidx.compose.ui.geometry.Rect>()
        val captureEcho = androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("captureEcho") == "true"
        val capture = java.util.concurrent.CompletableFuture<android.graphics.Bitmap>()
        val watcher = compose.runOnUiThread {
            val window = compose.activity.window
            DrawnTags(window.decorView) { tags ->
                val visible = tags.keys.intersect(watched)
                if (visible.isNotEmpty() && seen.lastOrNull() != visible) {
                    seen += visible
                    for (tag in visible) bounds[tag] = tags.getValue(tag)
                    if (captureEcho && "horror_empty_bubble" in visible) {
                        window.decorView.postOnAnimation {
                            val bitmap = android.graphics.Bitmap.createBitmap(window.decorView.width, window.decorView.height,
                                android.graphics.Bitmap.Config.ARGB_8888)
                            android.view.PixelCopy.request(window, bitmap, { result ->
                                if (result == android.view.PixelCopy.SUCCESS) capture.complete(bitmap)
                                else { bitmap.recycle(); capture.completeExceptionally(IllegalStateException("PixelCopy result $result")) }
                            }, android.os.Handler(android.os.Looper.getMainLooper()))
                        }
                    }
                }
            }
        }
        try {
            compose.runOnUiThread(send)
            compose.waitUntil(8000) { vm.state.value.effect != null }
            val records = vm.state.value.data.messages
            compose.waitUntil(8000) { vm.state.value.effect == null }
            assertEquals(listOf(setOf(first), setOf(second)), compose.runOnUiThread { seen.toList() })
            val (from, to) = compose.runOnUiThread { bounds.getValue(first) to bounds.getValue(second) }
            if (second == "director_mark_bubble") assertTrue("Cursor should move below the reply: $from, $to", to.center.y > from.center.y)
            else {
                assertEquals("Typing and empty bubble must retain the same footprint", from.size, to.size)
                if (captureEcho) {
                    val bitmap = capture.get(3, java.util.concurrent.TimeUnit.SECONDS)
                    try {
                        java.io.File(app.cacheDir, "echo-preview.png").outputStream().use {
                            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                        }
                    } finally { bitmap.recycle() }
                }
            }
            for (tag in watched) compose.onNodeWithTag(tag, useUnmergedTree = true).assertDoesNotExist()
            return records
        } finally {
            compose.runOnUiThread { watcher.close() }
        }
    }
    @Test fun directorMovesACursorBetweenSurfacesAndRestoresTheChat() {
        configure()
        compose.runOnUiThread { vm.setHorrorTextStyle(HorrorTextStyle.SIGNAL_LOSS) }
        compose.waitUntil(5000) { vm.state.value.directorPreferences.style == SceneStyle.SIGNAL_LOSS }
        val input = compose.onNodeWithTag("chat_input")
        input.performClick().performTextInput("draft")
        compose.waitForIdle()
        val records = observeScene("director_mark_reply", "director_mark_bubble") { vm.send("다른 AI와 이야기했어") }
        compose.onNodeWithTag("signal_loss_shade").assertDoesNotExist()
        input.assertIsFocused().assertTextContains("draft")
        assertEquals(records, vm.state.value.data.messages)
    }

    @Test fun signalLossInChatRecoversWithTheDraftStillFocused() {
        configure()
        compose.runOnUiThread { vm.setAutoDirector(false); vm.setHorrorTextStyle(HorrorTextStyle.SIGNAL_LOSS) }
        compose.waitUntil(5000) { !vm.state.value.directorPreferences.enabled }
        val input = compose.onNodeWithTag("chat_input")
        input.performClick().performTextInput("draft")
        compose.waitForIdle()
        compose.runOnUiThread { vm.send("다른 AI와 이야기했어") }
        compose.waitUntil(5000) { vm.state.value.effect != null }
        val messages = vm.state.value.data.messages
        compose.waitUntil(5000) { compose.onAllNodesWithTag("signal_loss_shade").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(5000) { vm.state.value.effect == null }
        compose.onNodeWithTag("signal_loss_shade").assertDoesNotExist()
        input.assertIsFocused().assertTextContains("draft")
        assertEquals(messages, vm.state.value.data.messages)
    }

    @Test fun typingDotsLeaveAnEmptyBubbleAndOnlyOneOrdinaryReply() {
        configure()
        compose.runOnUiThread { vm.setLanguage(Language.KO) }
        compose.waitUntil(5000) { vm.state.value.data.language == Language.KO }
        // IME animations can outlast the short typing beat while Compose waits for idle.
        // Begin observing at submission. The other path tests above use the composer itself.
        val previous = vm.state.value.data.messages.size
        val records = observeScene("horror_second_typing", "horror_empty_bubble") { vm.send("다른 AI와 이야기했어") }
        assertEquals(listOf(Role.USER, Role.MIRA), records.drop(previous).map { it.role })
        assertEquals(records, vm.state.value.data.messages)
    }

    @Test fun changingCapabilitiesCancelsTheActivePlanWithoutChangingMessages() {
        configure();send();compose.waitUntil(5000) { vm.state.value.effect!=null }
        val original=vm.state.value.data.messages
        compose.runOnUiThread { vm.setHorrorAtmosphere(false) }
        compose.waitUntil(5000) { vm.state.value.effect==null }
        compose.onNodeWithTag("horror_atmosphere").assertDoesNotExist()
        assertEquals(original,vm.state.value.data.messages);assertTrue(vm.state.value.directorHistory.interrupted)
    }
    @Test fun reducedMotionSkipsDirectorAndOrdinaryDialogueContinues() {
        configure(true);val before=vm.state.value.data.messages.size
        send();compose.waitUntil(5000) { !vm.state.value.busy && vm.state.value.data.messages.size==before+2 }
        assertNull(vm.state.value.effect);compose.onNodeWithTag("horror_atmosphere").assertDoesNotExist()
        send("오늘 계획을 정리해 줘")
        compose.waitUntil(5000) { !vm.state.value.busy && vm.state.value.data.messages.size==before+4 }
        assertNull(vm.state.value.effect)
    }
}
