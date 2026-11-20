package com.aislebyte.mira.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.aislebyte.core.*

/** Decorative, clipped to chat content, with no input interception or canonical-data access. */
@Composable
internal fun AvatarCloseUp(visible: Boolean, ko: Boolean, modifier: Modifier = Modifier) {
    if (!visible) return
    Box(modifier.fillMaxSize().clipToBounds().background(MiraPalette.Ink.copy(alpha = .88f)).testTag("avatar_close_up"),
        contentAlignment = Alignment.Center) {
        MiraAvatar(Stage.OBSESSION, Emotion.JEALOUS, true, if (ko) "허구의 순간 이미지 연출" else "Brief fictional close-up",
            Modifier.size(240.dp).graphicsLayer { scaleX = 1.8f; scaleY = 1.8f }, reducedMotion = true, horrorActive = true)
    }
}
