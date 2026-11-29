package com.aislebyte.mira

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.mira.appearance.AppearanceSettings
import com.aislebyte.mira.avatar.*
import com.aislebyte.mira.ui.AvatarPanelContent
import com.aislebyte.mira.ui.MiraTheme
import com.aislebyte.mira.ui.MiraAvatar
import com.aislebyte.mira.ui.LocalAvatarImage
import com.aislebyte.core.Stage
import com.aislebyte.core.Emotion
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AvatarPanelTest {
    @get:Rule val compose = createComposeRule()
    @Test fun directorRequiresConsentAndConfirmationForTheCurrentlySelectedSyntheticPortrait() {
        val image = AvatarImage(byteArrayOf(1), cloudGenerated = true)
        var state by mutableStateOf(AvatarCreationState(loaded = true, active = image))
        val requested = mutableListOf<AvatarImage>()
        compose.setContent { MiraTheme(AppearanceSettings()) {
            com.aislebyte.mira.ui.DirectedPortraitControl(state, true, prepare = { requested += it })
        } }
        val start = compose.onNodeWithTag("avatar_directed_portrait")
        val confirm = compose.onNodeWithTag("avatar_directed_confirm")
        start.assertIsNotEnabled()
        compose.runOnIdle { state = state.copy(consent = true) }
        start.performClick()
        compose.onNodeWithText("취소").performClick()
        compose.runOnIdle { assertTrue(requested.isEmpty()) }
        start.performClick()
        confirm.performClick()
        compose.runOnIdle {
            assertSame(image, requested.single())
            state = state.copy(active = image.copy(cloudGenerated = false))
        }
        start.assertDoesNotExist()
    }

    @Test fun syntheticGenerationPreviewsThenExplicitlyAppliesAndPersists() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "avatar-panel-${UUID.randomUUID()}")
        try {
            val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(0xff86a5b8.toInt()) }
            val generated = FileAvatarAssetStore.fromBitmap(bitmap); bitmap.recycle()
            val requests = mutableListOf<AvatarRequest>()
            val store = FileAvatarAssetStore(directory)
            val controller = AvatarController(object : AvatarGenerator {
                override suspend fun generate(request: AvatarRequest): AvatarImage { requests += request; return generated }
            }, store, { true })
            runBlocking { controller.initialize() }
            compose.setContent {
                val state by controller.state.collectAsState()
                val scope = rememberCoroutineScope()
                MiraTheme(AppearanceSettings()) {
                    Column(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalAvatarImage provides state.active) {
                        MiraAvatar(Stage.OBSESSION, Emotion.JEALOUS, true, "합성 아바타", Modifier.size(48.dp), reducedMotion = true, stateLabel = "합성 정지")
                    }
                    AvatarPanelContent(state, true, true, { scope.launch { controller.setConsent(it) } },
                        { scope.launch { controller.generate(it) } }, { scope.launch { controller.apply() } },
                        { scope.launch { controller.reset() } }, { scope.launch { controller.cancel() } }, Modifier.weight(1f))
                    }
                }
            }
            compose.onNodeWithTag("avatar_generate").performScrollTo().assertIsNotEnabled()
            compose.onNodeWithTag("avatar_description").assertDoesNotExist()
            compose.onNodeWithTag("avatar_style_WATERCOLOR").performScrollTo().performClick()
            compose.onNodeWithTag("avatar_consent").performScrollTo().performClick()
            compose.onNodeWithTag("avatar_generate").performScrollTo().performClick()
            compose.waitUntil(5000) { controller.state.value.preview != null }
            compose.onNodeWithTag("avatar_preview").performScrollTo().assertIsDisplayed()
            assertEquals(listOf(AvatarRequest(AvatarPreferences(style = AvatarStyle.WATERCOLOR))), requests)
            assertNull(runBlocking { store.load() })
            compose.onNodeWithTag("avatar_apply").performScrollTo().performClick()
            compose.waitUntil(5000) { controller.state.value.active != null }
            compose.onNodeWithTag("generated_portrait").assertIsDisplayed()
            assertArrayEquals(generated.png, runBlocking { FileAvatarAssetStore(directory).load() }!!.png)
            compose.onNodeWithTag("avatar_reset").performScrollTo().performClick()
            compose.waitUntil(5000) { controller.state.value.active == null }
            compose.onNodeWithTag("generated_portrait").assertDoesNotExist()
            assertNull(runBlocking { store.load() })
        } finally { directory.listFiles()?.forEach { it.delete() }; directory.delete() }
    }
}
