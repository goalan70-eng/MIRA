package com.aislebyte.mira.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.aislebyte.core.*

/** Decorative, clipped to chat content, with no input interception or canonical-data access. */
@Composable
internal fun AvatarCloseUp(visible: Boolean, ko: Boolean, modifier: Modifier = Modifier, face: SceneFace? = null) {
    if (!visible) return
    Box(modifier.fillMaxSize().clipToBounds().background(MiraPalette.Ink.copy(alpha = .88f))
        .drawWithCache {
            val shade = Brush.radialGradient(
                0.0f to Color.Transparent, .38f to Color.Transparent, 1.0f to Color.Black.copy(alpha = .83f),
                center = Offset(size.width * .5f, size.height * .46f), radius = size.maxDimension * .64f,
            )
            onDrawWithContent { drawContent(); drawRect(shade) }
        }.testTag("avatar_close_up"),
        contentAlignment = Alignment.Center) {
        val emotion = when (face) {
            SceneFace.SMILE -> Emotion.WARM
            SceneFace.ORIGINAL -> Emotion.CALM
            else -> Emotion.JEALOUS
        }
        MiraAvatar(Stage.OBSESSION, emotion, true, if (ko) "허구의 순간 이미지 연출" else "Brief fictional close-up",
            Modifier.size(240.dp).graphicsLayer { transformOrigin = TransformOrigin(.5f, .42f); scaleX = 1.8f; scaleY = 1.8f }, reducedMotion = true, horrorActive = face == null || face == SceneFace.STARE)
    }
}
