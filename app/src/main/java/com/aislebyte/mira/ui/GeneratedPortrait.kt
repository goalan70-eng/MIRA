package com.aislebyte.mira.ui

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.shape.RoundedCornerShape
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

internal const val PORTRAIT_GRID = 32

internal fun terminalPortrait(source: Bitmap): ImageBitmap {
    val side = minOf(source.width, source.height)
    val x = (source.width - side) / 2
    val y = (source.height - side) / 2
    val grid = createBitmap(PORTRAIT_GRID, PORTRAIT_GRID, Bitmap.Config.ARGB_8888)
    android.graphics.Canvas(grid).drawBitmap(source, Rect(x, y, x + side, y + side),
        Rect(0, 0, grid.width, grid.height), Paint(Paint.FILTER_BITMAP_FLAG))
    return grid.asImageBitmap()
}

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
    terminal: Boolean,
    revealEyes: Boolean,
) {
    val expressions = LocalAvatarExpressions.current
    val expression = portraitExpression(stage, emotion, horrorActive)
    val displayImage = expressions[expression] ?: image
    val decoded = remember(image, expressions) { mutableMapOf<AvatarImage, androidx.compose.ui.graphics.ImageBitmap>() }
    val bitmap = decoded.getOrPut(displayImage) {
        requireNotNull(BitmapFactory.decodeByteArray(displayImage.png, 0, displayImage.png.size)).asImageBitmap()
    }
    val breath = if (moving && !terminal) {
        val transition = rememberInfiniteTransition(label = "portrait breathing")
        val offset by transition.animateFloat(0f, 1.5f, infiniteRepeatable(tween(2600), RepeatMode.Reverse), label = "portrait breath")
        offset
    } else 0f
    val accent = if (emotion == Emotion.JEALOUS) MiraPalette.Rose else MiraPalette.accent(stage)
    val speaking = if (moving && !terminal) LocalSpeechOpening.current else 0f
    val shape = if (terminal) RoundedCornerShape(3.dp) else CircleShape
    val display = if (terminal) remember(bitmap) { terminalPortrait(bitmap.asAndroidBitmap()) } else bitmap
    Box(modifier.testTag("generated_portrait").size(160.dp).graphicsLayer { translationY = breath }
        .clip(shape).border((1f + speaking * 3f).dp, accent, shape).semantics { stateDescription = stateLabel }) {
        Image(display, description, Modifier.matchParentSize()
            .terminalScan(terminal && moving && !horrorActive && !revealEyes, accent), contentScale = ContentScale.Crop,
            filterQuality = if (terminal) FilterQuality.None else FilterQuality.Low)
        if (terminal && revealEyes) Image(bitmap, null, Modifier.matchParentSize().drawWithContent {
            clipRect(top = size.height * .34f, bottom = size.height * .48f) { this@drawWithContent.drawContent() }
        }, contentScale = ContentScale.Crop)
    }
}
