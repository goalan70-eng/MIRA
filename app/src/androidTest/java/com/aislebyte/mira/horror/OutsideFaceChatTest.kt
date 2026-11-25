package com.aislebyte.mira.horror

import android.os.SystemClock
import android.provider.Settings
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.ChatMode
import com.aislebyte.core.Role
import com.aislebyte.mira.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

class OutsideFaceChatTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: org.junit.rules.TestRule = RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)

    @Test fun optInAfterChatThenLeaveAndSeeFaceAtRealDueTime() {
        val inst = InstrumentationRegistry.getInstrumentation()
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifyOutsideFace") == "true")
        val app = compose.activity.application as MiraApplication
        val vm = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
        assertTrue(Settings.canDrawOverlays(app))
        compose.waitUntil(15000) { vm.state.value.loaded && compose.activity.hasWindowFocus() }
        compose.runOnUiThread { vm.setDemo(true); vm.setChatMode(ChatMode.GLITCH) }
        compose.waitUntil(5000) { vm.state.value.demo && vm.state.value.data.consent.horror }
        compose.runOnUiThread { vm.send("Hello MIRA") }
        compose.waitUntil(10000) { !vm.state.value.busy && vm.state.value.data.messages.any { it.role == Role.MIRA } }
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("settings_conversation").performScrollTo().performClick()
        compose.onNodeWithTag("horror_outside_face").performScrollTo().assertIsOff().performClick().assertIsOn()
        try {
            val cmd = "am start -W -n " + inst.context.packageName + "/com.aislebyte.mira.horror.TouchTargetActivity"
            android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(cmd)).use { it.readBytes() }
            var dueAt = 0L
            val stopDeadline = SystemClock.elapsedRealtime() + 5000
            while (dueAt == 0L && SystemClock.elapsedRealtime() < stopDeadline) {
                inst.runOnMainSync { dueAt = app.horrorNotices.pending?.dueAt ?: 0L }
                if (dueAt == 0L) Thread.sleep(50)
            }
            assertTrue("Background lifecycle must schedule an overlay", dueAt > 0)
            Thread.sleep((dueAt - SystemClock.elapsedRealtime() - 300).coerceAtLeast(0))
            var appeared = false
            while (!appeared && SystemClock.elapsedRealtime() < dueAt + 3000) {
                inst.runOnMainSync { appeared = app.horrorNotices.overlayVisible }
                if (!appeared) Thread.sleep(30)
            }
            assertTrue("The scheduled face must appear above the external activity", appeared)
            assertEquals(inst.context.packageName, inst.uiAutomation.rootInActiveWindow?.packageName?.toString())
            Thread.sleep(1500)
            inst.runOnMainSync { assertFalse(app.horrorNotices.overlayVisible) }
        } finally { inst.runOnMainSync { vm.setOutsideFace(false); vm.setChatMode(ChatMode.NORMAL) } }
    }
}
