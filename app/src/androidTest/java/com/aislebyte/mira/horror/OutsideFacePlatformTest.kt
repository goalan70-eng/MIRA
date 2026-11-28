package com.aislebyte.mira.horror

import android.app.Activity
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.*
import android.view.inspector.WindowInspector
import androidx.core.view.doOnPreDraw
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import android.widget.Button
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.Stage
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

// Runs in the instrumentation APK's own process and UID as an ordinary foreground app.
class TouchTargetActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(Button(this).apply {
            text = "Ready"
            setOnClickListener { text = "Received touch" }
        })
    }
}

class OutsideFacePlatformTest {
    @Test fun overlayPassesTouchToOtherAppAndExpiresWithoutANotification() {
        val inst = InstrumentationRegistry.getInstrumentation()
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifyOutsideFace") == "true")
        val app = inst.targetContext
        assertTrue(Settings.canDrawOverlays(app))
        val automation = inst.uiAutomation
        val pkg = inst.context.packageName
        automation.executeShellCommand("am start -W -n $pkg/com.aislebyte.mira.horror.TouchTargetActivity").use {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
        }
        val started = SystemClock.elapsedRealtime()
        while (automation.rootInActiveWindow?.findAccessibilityNodeInfosByText("Ready").isNullOrEmpty() &&
            SystemClock.elapsedRealtime() - started < 5000) Thread.sleep(50)
        val target = requireNotNull(automation.rootInActiveWindow)
        assertEquals(pkg, target.packageName.toString())
        var now = SystemClock.elapsedRealtime()
        val notices = AndroidHorrorNotices(app) { now }
        val drawn = CountDownLatch(1)
        val removed = CountDownLatch(1)
        var firstFrame = 0L
        var lastFrame = 0L
        val faceBounds = android.graphics.Rect()
        val usable = android.graphics.Rect()
        try {
            inst.runOnMainSync {
                val display = app.getSystemService(android.hardware.display.DisplayManager::class.java)
                    .getDisplay(Display.DEFAULT_DISPLAY)
                val context = app.createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
                val metrics = context.getSystemService(WindowManager::class.java).currentWindowMetrics
                usable.set(metrics.bounds)
                usable.inset(metrics.windowInsets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()))
                notices.sync(NoticeGate(loaded = true, stage = Stage.OBSESSION, horror = true,
                    intensity = 2, hasDialogue = true, overlayAllowed = true, directed = true))
                assertTrue(notices.leave(NoticeSituation.CHECK_IN, outlets = setOf(com.aislebyte.core.SceneOutlet.FACE)))
                val ticket = requireNotNull(notices.pending)
                now = ticket.dueAt
                assertTrue(notices.deliver(ticket.id))
                val root = WindowInspector.getGlobalWindowViews().single {
                    (it.layoutParams as? WindowManager.LayoutParams)?.title == "MIRA outside face"
                }
                root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) = Unit
                    override fun onViewDetachedFromWindow(v: View) {
                        lastFrame = SystemClock.uptimeMillis()
                        removed.countDown()
                    }
                })
                root.doOnPreDraw {
                    firstFrame = SystemClock.uptimeMillis()
                    val pos = IntArray(2)
                    root.getLocationOnScreen(pos)
                    faceBounds.set(pos[0], pos[1], pos[0] + root.width, pos[1] + root.height)
                    drawn.countDown()
                }
                assertFalse(notices.deliver(ticket.id))
            }
            assertTrue("Jump scare did not draw", drawn.await(3, TimeUnit.SECONDS))
            assertTrue("Expected near-full width: $faceBounds within $usable",
                faceBounds.width().toFloat() / usable.width() in 0.94f..0.98f)
            assertTrue("Expected near-full height: $faceBounds within $usable",
                faceBounds.height().toFloat() / usable.height() in 0.94f..0.98f)
            assertTrue(usable.contains(faceBounds))
            val x = faceBounds.exactCenterX()
            val y = faceBounds.exactCenterY()
            val time = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(time, SystemClock.uptimeMillis(), action, x, y, 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                try { assertTrue(automation.injectInputEvent(event, true)) } finally { event.recycle() }
            }
            assertTrue("Jump scare did not close", removed.await(2, TimeUnit.SECONDS))
            val duration = lastFrame - firstFrame
            inst.sendStatus(0, Bundle().apply {
                putString("outside_face_area", "${faceBounds.width()}x${faceBounds.height()} / ${usable.width()}x${usable.height()}")
                putLong("outside_face_duration_ms", duration)
            })
            assertTrue("Visible for $duration ms", duration in 950L..1200L)
            assertFalse(automation.rootInActiveWindow?.findAccessibilityNodeInfosByText("Received touch").isNullOrEmpty())
            inst.runOnMainSync { assertFalse(notices.overlayVisible) }
        } finally { inst.runOnMainSync { notices.enter() } }
    }
}
