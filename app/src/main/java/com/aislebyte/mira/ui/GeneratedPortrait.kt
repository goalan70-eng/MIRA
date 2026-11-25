package com.aislebyte.mira.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.aislebyte.core.*
import com.aislebyte.mira.avatar.AvatarImage
import com.aislebyte.mira.avatar.AvatarExpression

internal val LocalAvatarImage = staticCompositionLocalOf<AvatarImage?> { null }
internal val LocalAvatarExpressions = staticCompositionLocalOf<Map<AvatarExpression, AvatarImage>> { emptyMap() }

internal fun portraitExpression(stage: Stage, emotion: Emotion, horrorActive: Boolean): AvatarExpression? = when {
    stage == Stage.ASSISTANT -> null
    stage == Stage.OBSESSION && horrorActive -> AvatarExpression.HORROR_NEUTRAL
    emotion == Emotion.WARM -> AvatarExpression.SMILE
    else -> null
}

@Composable
internal fun GeneratedPortrait(
    image: AvatarImage,
    stage: Stage,
    emotion: Emotion,
    moving: Boolean,
    description: String,
    stateLabel: String,
    modifier: Modifier,
    horrorActive: Boolean,
) {
    val expressions = LocalAvatarExpressions.current
    val expression = portraitExpression(stage, emotion, horrorActive)
    val displayImage = expressions[expression] ?: image
    val decoded = remember(image, expressions) { mutableMapOf<AvatarImage, androidx.compose.ui.graphics.ImageBitmap>() }
    val bitmap = decoded.getOrPut(displayImage) {
        requireNotNull(BitmapFactory.decodeByteArray(displayImage.png, 0, displayImage.png.size)).asImageBitmap()
    }
    val breath = if (moving) {
        val transition = rememberInfiniteTransition(label = "portrait breathing")
        val offset by transition.animateFloat(0f, 1.5f, infiniteRepeatable(tween(2600), RepeatMode.Reverse), label = "portrait breath")
        offset
    } else 0f
    val accent = if (emotion == Emotion.JEALOUS) MiraPalette.Rose else MiraPalette.accent(stage)
    val speaking = if (moving) LocalSpeechOpening.current else 0f
    Image(bitmap, description, modifier.testTag("generated_portrait").size(160.dp).graphicsLayer { translationY = breath }.clip(CircleShape).border((1f + speaking * 3f).dp, accent, CircleShape)
        .semantics { stateDescription = stateLabel }, contentScale = ContentScale.Crop)
}
