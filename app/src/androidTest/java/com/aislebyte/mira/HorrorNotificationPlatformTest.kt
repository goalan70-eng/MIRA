package com.aislebyte.mira

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.Stage
import com.aislebyte.mira.horror.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Dedicated test-device opt-in. The host restores notification permission after the suite. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion=33)
class HorrorNotificationPlatformTest {
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private var notices:AndroidHorrorNotices?=null
    private var now=0L
    private val gate=NoticeGate(true,Stage.OBSESSION,true,2,true,true,true)
    @Before fun prepare() {
        assumeTrue("Notification platform tests need a dedicated test device",InstrumentationRegistry.getArguments().getString("verifyHorrorNotifications")=="true")
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName,Manifest.permission.POST_NOTIFICATIONS)
        now=SystemClock.elapsedRealtime()
        notices=AndroidHorrorNotices(context) { now }.also { it.sync(gate) }
    }
    private fun awaitNotification(manager: NotificationManager, present: Boolean) {
        val deadline=SystemClock.elapsedRealtime()+5000
        while (manager.activeNotifications.any { it.id==AndroidHorrorNotices.NOTIFICATION_ID } != present) {
            if (SystemClock.elapsedRealtime()>=deadline) fail("Android notification service did not reach the expected state")
            Thread.sleep(25)
        }
    }
    @After fun clearNotices() { notices?.let { it.enter();awaitNotification(context.getSystemService(NotificationManager::class.java),false) } }
    @Test fun nativeNotificationPostsAuthoredCopyOnceAndForegroundClearsIt() {
        val subject=notices!!
        subject.sync(gate.copy(directed = true))
        assertTrue(subject.canPost());assertTrue(subject.leave(NoticeSituation.JEALOUS_ECHO, outlets = setOf(com.aislebyte.core.SceneOutlet.NOTICE)))
        val ticket=subject.pending!!
        now=ticket.dueAt-500
        assertFalse(subject.deliver(ticket.id))
        assertEquals(ticket.id, subject.pending?.id)
        now=ticket.dueAt
        assertTrue(subject.deliver(ticket.id));assertFalse(subject.deliver(ticket.id))
        val manager=context.getSystemService(NotificationManager::class.java)
        awaitNotification(manager,true)
        val active=manager.activeNotifications.single { it.id==AndroidHorrorNotices.NOTIFICATION_ID }
        assertEquals(HorrorNoticeCopy.title(ticket.language),active.notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals(HorrorNoticeCopy.body(ticket.situation,ticket.language),active.notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertNull(active.notification.fullScreenIntent)
        subject.enter();awaitNotification(manager,false)
        instrumentation.sendStatus(0,Bundle().apply { putBoolean("horror_native_notification_verified",true);putBoolean("horror_gemini_called",false) })
    }
    @Test fun revokedConsentPreventsDeliveryAndReceiverIsUnexported() {
        val subject=notices!!;assertTrue(subject.leave(NoticeSituation.USAGE_ECHO))
        val ticket=subject.pending!!;subject.sync(gate.copy(horror=false));now=ticket.dueAt
        assertFalse(subject.deliver(ticket.id))
        awaitNotification(context.getSystemService(NotificationManager::class.java),false)
        val receiver=context.packageManager.getReceiverInfo(ComponentName(context,HorrorNoticeReceiver::class.java),PackageManager.ComponentInfoFlags.of(0))
        assertFalse(receiver.exported)
    }
}
