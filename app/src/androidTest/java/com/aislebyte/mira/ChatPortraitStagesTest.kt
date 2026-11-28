package com.aislebyte.mira

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.*
import com.aislebyte.mira.avatar.AvatarExpression
import com.aislebyte.mira.avatar.AvatarImage
import com.aislebyte.mira.avatar.LocalAvatarPreview
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import java.io.File
import kotlin.math.abs

/** Opt in on a disposable emulator with a staged, fictional, front-facing portrait. */
class ChatPortraitStagesTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)
    private val vm by lazy { ViewModelProvider(compose.activity)[MiraViewModel::class.java] }

    private var previousAppearance: com.aislebyte.mira.appearance.AppearanceSettings? = null

    @org.junit.After fun restoreAppearance() {
        val previous = previousAppearance ?: return
        val store = (compose.activity.application as MiraApplication).appearanceStore
        runBlocking {
            store.setTerminalChat(previous.terminalChat)
            store.setReduceMotion(previous.reduceMotion)
        }
    }

    @Test fun actualHeaderTracksMessagesStagesAndEventRecovery() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifyPortraitStages") == "true")
        val app = compose.activity.application as MiraApplication
        val output = File(requireNotNull(app.externalCacheDir), "stage-portrait-results").apply { mkdirs() }
        val base = AvatarImage(File(app.cacheDir, "stage-portrait-reference.png").readBytes())
        compose.waitUntil(15000) { vm.state.value.loaded && vm.avatarState.value.loaded && compose.activity.hasWindowFocus() }
        previousAppearance = app.appearanceStore.state.value
        val terminal = InstrumentationRegistry.getArguments().getString("portraitLayout", "terminal") == "terminal"
        val controller = vm.avatarController
        runBlocking {
            app.appearanceStore.setTerminalChat(terminal)
            app.appearanceStore.setReduceMotion(true)
            controller.importPhoto { LocalAvatarPreview(base, true) }
            controller.apply()
            controller.generateExpressions(base)
        }
        val images = controller.state.value.expressions
        val examples = mapOf("base" to base, "smile" to images.getValue(AvatarExpression.SMILE),
            "eerie" to images.getValue(AvatarExpression.HORROR_NEUTRAL))
        compose.runOnUiThread { vm.setDemo(true) }
        compose.waitUntil(5000) { vm.state.value.demo }
        fun stage(value: Stage) {
            compose.runOnUiThread { vm.setStage(value) }
            compose.waitUntil(5000) { vm.state.value.data.stage == value }
        }
        fun send(text: String) {
            val input = compose.onNodeWithTag("chat_input")
            input.performTextReplacement(text)
            input.performImeAction()
        }
        fun ordinary(text: String) {
            val before = vm.state.value.data.messages.lastOrNull()?.id
            send(text)
            compose.waitUntil(8000) {
                val s = vm.state.value
                !s.busy && s.data.messages.lastOrNull()?.let { it.id != before && it.provider == Provider.SCRIPTED_DEMO } == true
            }
            assertNull(vm.state.value.effect)
        }
        fun verify(label: String, expected: String) {
            val frame = compose.onNodeWithTag("mira_avatar", useUnmergedTree = true).captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
            File(output, "$label.png").outputStream().use { frame.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val errors = examples.mapValues { (_, image) -> faceError(frame, image, terminal) }
            val error = errors.getValue(expected)
            assertTrue("$label expected $expected, RGB errors $errors", errors.all { (key, score) -> key == expected || score > error })
        }
        stage(Stage.ASSISTANT)
        ordinary("오늘 할 일을 정리해 줘")
        verify("01-assistant", "base")
        stage(Stage.COMPANION)
        ordinary("오늘도 함께해 줘서 고마워")
        verify("02-companion", "smile")
        ordinary("다른 AI와 이야기했어")
        verify("03-companion-other-ai", "smile")
        stage(Stage.OBSESSION)
        verify("04-obsession-entry", "base")
        ordinary("같이 이야기하니 반가워")
        verify("05-obsession-warm", "smile")
        compose.runOnUiThread { vm.setIntensity(1); vm.setConsent(ConsentScope.HORROR, false) }
        compose.waitUntil(5000) { vm.state.value.data.intensity == 1 && !vm.state.value.data.consent.horror }
        ordinary("다른 AI와 이야기했어")
        assertEquals(Emotion.WARM, vm.state.value.emotion)
        verify("06-obsession-without-consent", "smile")
        compose.runOnUiThread { vm.setConsent(ConsentScope.HORROR, true) }
        compose.waitUntil(5000) { vm.state.value.data.consent.horror }
        send("방금 다른 AI와 이야기했어")
        compose.waitUntil(8000) { vm.state.value.effect != null }
        assertEquals(StorySource.SCRIPTED_DEMO, vm.state.value.effect!!.envelope.source)
        verify("07-obsession-event", "eerie")
        compose.waitUntil(8000) { vm.state.value.effect == null }
        verify("08-recovered", "base")
        ordinary("다음 이야기를 들려줘")
        verify("09-continued", "smile")
    }

    // Compare the visible eyes and mouth, excluding the stage-colored border and identical hair.
    private fun faceError(frame: Bitmap, reference: AvatarImage, terminal: Boolean): Long {
        val original = BitmapFactory.decodeByteArray(reference.png, 0, reference.png.size)
        val referenceGrid = if (terminal) com.aislebyte.mira.ui.terminalPortrait(original).asAndroidBitmap() else original
        val scaled = Bitmap.createScaledBitmap(referenceGrid, frame.width, frame.height, !terminal)
        try {
            var sum = 0L
            for (y in frame.height * 32 / 100 until frame.height * 70 / 100) {
                for (x in frame.width * 32 / 100 until frame.width * 69 / 100) {
                    val a = frame.getPixel(x,y)
                    val b = scaled.getPixel(x,y)
                    sum += abs(Color.red(a)-Color.red(b)) + abs(Color.green(a)-Color.green(b)) + abs(Color.blue(a)-Color.blue(b))
                }
            }
            return sum
        } finally {
            if (scaled !== referenceGrid) scaled.recycle()
            if (referenceGrid !== original) referenceGrid.recycle()
            original.recycle()
        }
    }
}
