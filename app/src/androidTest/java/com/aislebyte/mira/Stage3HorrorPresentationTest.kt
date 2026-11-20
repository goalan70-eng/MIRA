package com.aislebyte.mira

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aislebyte.mira.appearance.AppearanceSettings
import com.aislebyte.mira.avatar.AvatarImage
import com.aislebyte.mira.ui.*
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Stage3HorrorPresentationTest {
    @get:Rule val compose=createComposeRule()
    @Test fun closeUpUsesCurrentSelectedPortraitWithoutChangingItsBytes() {
        val bitmap=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.DKGRAY) }
        val bytes=ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }.toByteArray()
        bitmap.recycle()
        val image=AvatarImage(bytes);val before=bytes.copyOf()
        compose.setContent { MiraTheme(AppearanceSettings()) { CompositionLocalProvider(LocalAvatarImage provides image) {
            Box(Modifier.size(240.dp)) { AvatarCloseUp(true,true) }
        } } }
        compose.onNodeWithTag("avatar_close_up").assertIsDisplayed()
        compose.onNodeWithTag("generated_portrait",useUnmergedTree=true).assertExists()
        assertArrayEquals(before,image.png)
    }
    @Test fun closeUpLeavesOutsideRecoveryAndExitControlsUsable() {
        var visible by mutableStateOf(true);var exits=0
        compose.setContent { MiraTheme(AppearanceSettings()) {
            Column(Modifier.fillMaxSize()) {
                TextButton(onClick={exits++},modifier=Modifier.testTag("synthetic_exit")) { Text("Exit") }
                Box(Modifier.weight(1f)) { AvatarCloseUp(visible,true) }
                TextButton(onClick={visible=false},modifier=Modifier.testTag("synthetic_recover")) { Text("Recover now") }
            }
        } }
        compose.onNodeWithTag("avatar_close_up").assertExists()
        compose.onNodeWithTag("synthetic_exit").performClick();assertEquals(1,exits)
        compose.onNodeWithTag("synthetic_recover").performClick()
        compose.onNodeWithTag("avatar_close_up").assertDoesNotExist()
    }
}
