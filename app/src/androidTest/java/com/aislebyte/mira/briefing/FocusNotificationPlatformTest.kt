package com.aislebyte.mira.briefing

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt in on a dedicated emulator with no existing briefing content. */
@RunWith(AndroidJUnit4::class)
class FocusNotificationPlatformTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val automation get() = instrumentation.uiAutomation
    private val context get() = instrumentation.targetContext

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).bufferedReader().use { it.readText() }

    private fun awaitState(description: String, block: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 12_000
        while (!block()) {
            if (SystemClock.elapsedRealtime() >= end) fail(description)
            SystemClock.sleep(75)
        }
    }

    @Test fun actualShellNotificationHonorsSourceSelectionAndRevocation() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifyFocusNotifications") == "true")
        val focus = FocusBriefing.get(context)
        val initial = focus.state.value
        assumeTrue("Use a dedicated device with an empty briefing", initial.entries.isEmpty() && !initial.classifying)
        val manager = context.getSystemService(NotificationManager::class.java)
        val component = ComponentName(context, FocusNotificationListener::class.java)
        val originalAccess = manager.isNotificationListenerAccessGranted(component)
        val target = component.flattenToShortString()
        val pkg = instrumentation.context.packageName
        val receiver = ComponentName(pkg, FocusFixtureReceiver::class.java.name).flattenToShortString()
        val tag = "focus_fixture_${SystemClock.elapsedRealtime()}"
        val permission = Manifest.permission.POST_NOTIFICATIONS
        fun fixture(operation: String): Int {
            val response = shell("am broadcast --user current --include-stopped-packages --receiver-foreground " +
                "-n $receiver --es operation $operation --es tag $tag")
            return Regex("""Broadcast completed: result=(\d+)""").find(response)?.groupValues?.get(1)?.toInt()
                ?.takeIf { it in FocusFixtureReceiver.OK..FocusFixtureReceiver.SECOND }
                ?: error("Test publisher did not acknowledge $operation")
        }
        val originalPermission = fixture("permission") == FocusFixtureReceiver.OK
        val originalChannel = fixture("channel") == FocusFixtureReceiver.OK
        fun has(operation: String) = focus.state.value.entries.any { it.packageName == pkg &&
            it.title == FocusFixtureReceiver.TITLE && it.text == FocusFixtureReceiver.body(operation) }
        fun untilDelivered(operation: String) {
            var nextPost = 0L
            awaitState("Android did not deliver the synthetic notification to MIRA") {
                if (has(operation)) return@awaitState true
                val now = SystemClock.elapsedRealtime()
                if (now >= nextPost) {
                    assertEquals(FocusFixtureReceiver.OK, fixture(operation))
                    nextPost = now + 1000
                }
                false
            }
        }
        try {
            if (!originalPermission) shell("pm grant $pkg $permission")
            assertEquals(FocusFixtureReceiver.OK, fixture("permission"))
            focus.setEnabled(false)
            focus.setSelectedPackages(setOf(pkg))
            if (!originalAccess) shell("cmd notification allow_listener $target")
            awaitState("Android did not grant listener access") { manager.isNotificationListenerAccessGranted(component) }
            focus.setEnabled(true)
            untilDelivered("first")
            assertEquals(FocusFixtureReceiver.FIRST, fixture("status"))

            focus.setSelectedPackages(emptySet())
            assertTrue(focus.state.value.entries.isEmpty())
            assertEquals(FocusFixtureReceiver.OK, fixture("excluded"))
            awaitState("Publisher did not update its own notification") { fixture("status") == FocusFixtureReceiver.EXCLUDED }
            SystemClock.sleep(500)
            assertTrue(focus.state.value.entries.isEmpty())

            focus.setSelectedPackages(setOf(pkg))
            untilDelivered("second")
            shell("cmd notification disallow_listener $target")
            awaitState("Revocation did not clear the briefing") {
                !manager.isNotificationListenerAccessGranted(component) &&
                    !focus.state.value.accessGranted && focus.state.value.entries.isEmpty()
            }
            assertEquals("Source notification must still exist", FocusFixtureReceiver.SECOND, fixture("status"))
        } finally {
            try {
                focus.setEnabled(false)
                assertEquals(FocusFixtureReceiver.OK, fixture("cancel"))
                awaitState("Publisher did not cancel its synthetic notification") { fixture("status") == FocusFixtureReceiver.ABSENT }
                if (!originalChannel) fixture("remove_channel")
            } finally {
                try {
                    if (manager.isNotificationListenerAccessGranted(component) != originalAccess) {
                        val action = if (originalAccess) "allow_listener" else "disallow_listener"
                        shell("cmd notification $action $target")
                    }
                    focus.setSelectedPackages(initial.selectedPackages)
                    focus.setEnabled(initial.enabled)
                    focus.refreshAccess()
                } finally {
                    if (!originalPermission) {
                        shell("pm revoke $pkg $permission")
                        assertEquals(FocusFixtureReceiver.ABSENT, fixture("permission"))
                    }
                }
            }
        }
    }
}
