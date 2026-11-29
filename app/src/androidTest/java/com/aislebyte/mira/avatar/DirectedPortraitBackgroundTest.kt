package com.aislebyte.mira.avatar

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.ActivityManager
import android.app.NotificationManager
import android.os.Build
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.mira.MainActivity
import com.aislebyte.mira.MiraApplication
import com.aislebyte.mira.MiraViewModel
import com.aislebyte.mira.data.KeystoreCipher
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Fake director and in-memory images only: no model is called and no stored avatar changes. */
@RunWith(AndroidJUnit4::class)
class DirectedPortraitBackgroundTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as MiraApplication
    private val notifications = app.getSystemService(NotificationManager::class.java)
    private val source = AvatarImage(byteArrayOf(1), cloudGenerated = true)
    private val altered = AvatarImage(byteArrayOf(2))

    private class Store(private val face: AvatarImage) : AvatarAssetStore, AvatarExpressionStore {
        @Volatile var pack = emptyMap<AvatarExpression, AvatarImage>()
        override suspend fun load() = face
        override suspend fun save(image: AvatarImage) = Unit
        override suspend fun clear() = Unit
        override suspend fun loadExpressions(reference: AvatarImage) = pack
        override suspend fun saveExpressions(reference: AvatarImage, images: Map<AvatarExpression, AvatarImage>) { pack = images }
    }

    @Test fun requestedPortraitFinishesAfterTheUserLeaves() = verify { model, controller, store, release ->
        instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        await { scenario.state == Lifecycle.State.CREATED }
        // Everything that used to cancel it: backgrounding, the chat stop action and a room change.
        withContext(Dispatchers.Main) {
            model.onForeground(); model.onBackground(); model.cancel(); model.cancelAvatar(); model.parkRoom()
        }
        delay(2_000)
        assertTrue(controller.state.value.directing)
        assertTrue("The request must stay in a foreground service", serviceRunningInForeground())
        release.complete(Unit)
        await { !app.directedPortraits.active.value }
        assertSame(altered, store.pack[AvatarExpression.HORROR_NEUTRAL])
        await { !noticeShown() && !serviceRunningInForeground() }
    }

    @Test fun cancelActionOnTheNoticeStopsTheRequest() = verify { _, controller, store, _ ->
        val notice = notifications.activeNotifications.single { it.id == DirectedPortraitService.NOTIFICATION_ID }.notification
        notice.actions.single().actionIntent.send()
        await { !app.directedPortraits.active.value }
        assertFalse(controller.state.value.directing)
        assertEquals(AvatarNotice.CANCELLED, controller.state.value.notice)
        assertTrue(store.pack.isEmpty())
        await { !noticeShown() && !serviceRunningInForeground() }
    }

    private lateinit var scenario: ActivityScenario<MainActivity>

    private fun verify(
        body: suspend (MiraViewModel, AvatarController, Store, CompletableDeferred<Unit>) -> Unit,
    ) {
        if (Build.VERSION.SDK_INT >= 33) instrumentation.uiAutomation.grantRuntimePermission(
            app.packageName, Manifest.permission.POST_NOTIFICATIONS)
        val release = CompletableDeferred<Unit>()
        val store = Store(source)
        val controller = AvatarController(object : AvatarGenerator {
            override suspend fun generate(request: AvatarRequest): AvatarImage = error("unused")
        }, store, { true }, expressionStore = store, portraitDirector = object : HorrorPortraitDirector {
            override suspend fun invent() = "The reflection leans outward while its shadow remains perfectly still."
            override suspend fun render(reference: AvatarImage, idea: PortraitIdea): AvatarImage { release.await(); return altered }
        })
        val room = UUID.randomUUID().toString().replace("-", "")
        val owner = ViewModelStore()
        try {
            ActivityScenario.launch(MainActivity::class.java).use { launched ->
                scenario = launched
                runBlocking {
                    controller.initialize(); controller.setConsent(true)
                    lateinit var model: MiraViewModel
                    withContext(Dispatchers.Main) {
                        model = ViewModelProvider(owner, object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T = MiraViewModel(app, room, controller) as T
                        })[MiraViewModel::class.java]
                        model.prepareDirectedPortrait(source)
                    }
                    await { controller.state.value.directing && noticeShown() && serviceRunningInForeground() }
                    body(model, controller, store, release)
                }
            }
        } finally {
            instrumentation.runOnMainSync { app.directedPortraits.cancel(); owner.clear() }
            app.deleteDatabase("mira-room-$room.db")
            KeystoreCipher("mira_fields_room_$room").deleteKey()
        }
    }

    private fun noticeShown() = notifications.activeNotifications.any { it.id == DirectedPortraitService.NOTIFICATION_ID }

    @Suppress("DEPRECATION") // Still reports this app's own services.
    private fun serviceRunningInForeground() = app.getSystemService(ActivityManager::class.java)
        .getRunningServices(Int.MAX_VALUE)
        .any { it.service.className == DirectedPortraitService::class.java.name && it.foreground }

    private suspend fun await(predicate: () -> Boolean) = withTimeout(10_000L) {
        while (!predicate()) delay(50)
    }
}
