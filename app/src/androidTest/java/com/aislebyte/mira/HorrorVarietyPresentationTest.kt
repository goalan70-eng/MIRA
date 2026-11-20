package com.aislebyte.mira

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.*
import com.aislebyte.mira.appearance.AppearanceSettings
import com.aislebyte.mira.horror.*
import com.aislebyte.mira.ui.*
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Fixed public display fixtures. Screenshots, if requested, contain no personal data or inference. */
@RunWith(AndroidJUnit4::class)
class HorrorVarietyPresentationTest {
    @get:Rule val compose=createComposeRule()
    @Test fun everyArtifactRendersAndLeavesRecoveryAndExitUsable() {
        var frame by mutableStateOf(HorrorVisualFrame())
        var exits=0
        compose.setContent { MiraTheme(AppearanceSettings()) {
            Column(Modifier.fillMaxSize().background(MiraPalette.Ink).safeDrawingPadding().padding(16.dp)) {
                Text("MIRA · 공개된 합성 연출 샘플 / scripted visual fixture",color=MiraPalette.Text)
                TextButton(onClick={exits++},modifier=Modifier.testTag("fixture_exit")) { Text("나가기 / Exit") }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                        MiraAvatar(Stage.OBSESSION,Emotion.JEALOUS,true,"허구의 MIRA",Modifier.size(100.dp),reducedMotion=true)
                        Spacer(Modifier.height(24.dp))
                        Text(HorrorVisualPolicy.render("네 이야기를 듣고 있어. 👩‍🚀",frame),color=MiraPalette.Text)
                    }
                    HorrorAtmosphere(frame,true,Modifier.matchParentSize())
                }
                TextButton(onClick={frame=HorrorVisualFrame()},modifier=Modifier.testTag("fixture_recover")) { Text("즉시 복구 / Recover now") }
            }
        } }
        for ((style,artifact) in listOf(HorrorTextStyle.FRACTURE to ScreenArtifact.FRACTURE_BANDS,
            HorrorTextStyle.ECHO to ScreenArtifact.AFTERIMAGE,HorrorTextStyle.SIGNAL_LOSS to ScreenArtifact.SCANLINES)) {
            compose.runOnIdle { frame=HorrorVisualFrame(style,EffectPhase.DISTORT,artifact,"아직 여기 있어.") }
            compose.onNodeWithTag("horror_atmosphere").assertIsDisplayed()
            compose.waitForIdle()
            if (InstrumentationRegistry.getArguments().getString("captureHorrorStyles")=="true") {
                val dir=File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),"horror-verification").apply { mkdirs() }
                val bitmap=compose.onRoot().captureToImage().asAndroidBitmap()
                File(dir,"horror-${style.name.lowercase()}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
            }
            compose.onNodeWithTag("fixture_exit").performClick()
            compose.onNodeWithTag("fixture_recover").performClick()
            compose.onNodeWithTag("horror_atmosphere").assertDoesNotExist()
        }
        assertEquals(3,exits)
    }
    @Test fun normalFrameHasNoOverlayOrFictionalCaption() {
        compose.setContent { MiraTheme(AppearanceSettings()) { Box(Modifier.fillMaxSize()) { HorrorAtmosphere(HorrorVisualFrame(),true) } } }
        compose.onNodeWithTag("horror_atmosphere").assertDoesNotExist()
        compose.onNodeWithText("허구의 잔향").assertDoesNotExist()
    }
}
