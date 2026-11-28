package com.aislebyte.mira.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.aislebyte.core.*
import com.aislebyte.mira.avatar.AvatarExpression
import kotlinx.coroutines.delay
import kotlin.random.Random

/** Original vector fallback, or the user's explicitly selected generated portrait. */
@Composable
fun MiraAvatar(
    stage: Stage,
    emotion: Emotion,
    frozen: Boolean,
    description: String,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = false,
    stateLabel: String = emotion.name.lowercase(),
    horrorActive: Boolean = false,
    terminal: Boolean = false,
    revealEyes: Boolean = false,
) {
    // Terminal portraits keep their selected expression while their only idle motion is scanning.
    val faceEmotion = if (terminal && !horrorActive && !revealEyes && emotion != Emotion.WARM) Emotion.CALM else emotion
    LocalAvatarImage.current?.let { image ->
        GeneratedPortrait(image, stage, faceEmotion, !reducedMotion && !frozen, description, stateLabel, modifier, horrorActive, terminal, revealEyes)
        return
    }
    val expression = portraitExpression(stage, faceEmotion, horrorActive)
    val eerie = expression == AvatarExpression.HORROR_NEUTRAL
    val accent = MiraPalette.accent(stage)
    val moving = !terminal && !reducedMotion && !frozen
    val opening = if (moving) LocalSpeechOpening.current.coerceIn(0f, 1f) else 0f
    val breath = if (moving) {
        val transition = rememberInfiniteTransition(label = "mira breathing")
        val value by transition.animateFloat(0f, 2.2f, infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath")
        value
    } else 0f
    var blink by remember { mutableStateOf(false) }
    LaunchedEffect(moving) {
        blink = false
        if (moving) while (true) {
            delay(Random.nextLong(2700, 6200)); blink = true; delay(130); blink = false
        }
    }
    val grid = remember(terminal) { if (terminal) ImageBitmap(PORTRAIT_GRID, PORTRAIT_GRID) else null }
    val raster = remember(grid) { grid?.let { androidx.compose.ui.graphics.Canvas(it) } }
    val rasterScope = remember { CanvasDrawScope() }
    val drawFace: DrawScope.() -> Unit = {
        val unit = minOf(size.width, size.height) / 200f
        val hairTop = when (stage) { Stage.ASSISTANT -> Color(0xFF9DBFC2); Stage.COMPANION -> Color(0xFFB6ABCF); Stage.OBSESSION -> Color(0xFF857DAA) }
        val hairDark = when (stage) { Stage.ASSISTANT -> Color(0xFF3C6676); Stage.COMPANION -> Color(0xFF655B87); Stage.OBSESSION -> Color(0xFF343953) }
        val iris = if (eerie) Color(0xFFB87593) else Color(0xFF5A7F92)
        withTransform({ translate((size.width - unit * 200) / 2, (size.height - unit * 200) / 2); scale(unit, unit, pivot = Offset.Zero) }) {
            drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = .14f), Color.Transparent), Offset(100f, 103f), 97f), 97f, Offset(100f, 103f))
            drawCircle(accent.copy(alpha = .15f), 83f, Offset(100f, 103f), style = Stroke(.8f))
            drawArc(accent.copy(alpha = .4f), 208f, 75f, false, Offset(14f, 17f), Size(172f, 172f), style = Stroke(1f))
            for (star in listOf(Offset(30f, 40f), Offset(170f, 64f), Offset(155f, 24f))) {
                drawLine(accent.copy(alpha = .65f), star - Offset(3f, 0f), star + Offset(3f, 0f), .8f)
                drawLine(accent.copy(alpha = .65f), star - Offset(0f, 3f), star + Offset(0f, 3f), .8f)
            }
            withTransform({ translate(0f, breath) }) {
                val backHair = Path().apply {
                    moveTo(101f, 27f); cubicTo(64f, 20f, 43f, 48f, 44f, 87f)
                    cubicTo(45f, 131f, 47f, 151f, 31f, 180f); cubicTo(51f, 191f, 66f, 183f, 78f, 172f)
                    lineTo(129f, 173f); cubicTo(143f, 187f, 163f, 185f, 173f, 175f)
                    cubicTo(154f, 149f, 164f, 112f, 158f, 72f); cubicTo(153f, 37f, 132f, 24f, 101f, 27f); close()
                }
                drawPath(backHair, Brush.linearGradient(listOf(hairTop, hairDark), Offset(80f, 27f), Offset(126f, 187f)))
                val shoulders = Path().apply {
                    moveTo(43f, 205f); lineTo(48f, 175f); cubicTo(52f, 157f, 77f, 150f, 90f, 149f)
                    lineTo(114f, 149f); cubicTo(137f, 153f, 153f, 162f, 158f, 181f); lineTo(163f, 205f); close()
                }
                drawPath(shoulders, Brush.verticalGradient(listOf(Color(0xFFE5E4EC), Color(0xFF9AA6BF)), 151f, 205f))
                drawRoundRect(Color(0xFFE5BFB5), Offset(91f, 126f), Size(23f, 34f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f))
                val face = Path().apply {
                    moveTo(67f, 65f); cubicTo(72f, 44f, 132f, 43f, 139f, 69f)
                    lineTo(138f, 104f); cubicTo(135f, 125f, 119f, 141f, 103f, 143f)
                    cubicTo(85f, 141f, 68f, 124f, 65f, 103f); close()
                }
                drawPath(face, Brush.verticalGradient(listOf(Color(0xFFFFE9DB), Color(0xFFF1D0C4)), 60f, 144f))
                drawOval(Color(0x14CE8290), Offset(69f, 104f), Size(21f, 11f))
                drawOval(Color(0x14CE8290), Offset(119f, 104f), Size(20f, 11f))
                for (eyeX in listOf(84f, 122f)) {
                    if (blink && moving && !eerie) {
                        val lid = Path().apply { moveTo(eyeX - 10f, 93f); quadraticTo(eyeX, 99f, eyeX + 10f, 92f) }
                        drawPath(lid, hairDark, style = Stroke(2f))
                    } else {
                        val eye = Path().apply { moveTo(eyeX - 11f, 92f); quadraticTo(eyeX, if (eerie) 88f else 83f, eyeX + 11f, 92f); quadraticTo(eyeX + 1f, 103f, eyeX - 11f, 92f); close() }
                        drawPath(eye, Color(0xFFFFFCF2))
                        drawOval(iris, Offset(eyeX - 5f, 86f), Size(10f, 15f))
                        drawOval(hairDark, Offset(eyeX - 2f, 88f), Size(4f, 10f))
                        drawCircle(Color.White.copy(alpha = if (eerie) .34f else .95f), 2.2f, Offset(eyeX - 2f, 89f))
                        val upper = Path().apply { moveTo(eyeX - 12f, 91f); quadraticTo(eyeX - 1f, if (eerie) 86f else 81f, eyeX + 11f, 91f) }
                        drawPath(upper, hairDark, style = Stroke(2.1f))
                        drawLine(hairDark, Offset(eyeX - 11f, 91f), Offset(eyeX - 14f, 89f), 1.4f)
                    }
                    drawLine(hairDark.copy(alpha = .55f), Offset(eyeX - 8f, 79f), Offset(eyeX + 7f, 79f), 1.5f)
                }
                drawLine(Color(0xFFCD9D95).copy(alpha = .6f), Offset(103f, 102f), Offset(101f, 110f), .9f)
                val mouth = Path().apply {
                    if (terminal && expression == AvatarExpression.SMILE) {
                        moveTo(93f, 120f); quadraticTo(103f, 134f, 113f, 119f)
                    } else {
                        moveTo(96f, 122f); quadraticTo(103f, if (expression == AvatarExpression.SMILE) 129f else 125f, 110f, 121f)
                    }
                }
                if (opening > 0f) drawOval(Color(0xFF9F6578), Offset(97f, 121f), Size(12f, 2f + 8f * opening))
                else drawPath(mouth, Color(0xFFB87F87), style = Stroke(1.5f))
                val bangs = Path().apply {
                    moveTo(48f, 87f); cubicTo(46f, 44f, 68f, 25f, 101f, 29f)
                    cubicTo(131f, 22f, 155f, 43f, 155f, 85f)
                    cubicTo(137f, 80f, 132f, 65f, 120f, 52f)
                    cubicTo(112f, 75f, 94f, 79f, 82f, 83f)
                    lineTo(90f, 64f); cubicTo(77f, 80f, 61f, 83f, 48f, 87f); close()
                }
                drawPath(bangs, Brush.linearGradient(listOf(hairTop, hairDark.copy(alpha = .94f)), Offset(77f, 31f), Offset(150f, 110f)))
                val strand = Path().apply { moveTo(68f, 46f); cubicTo(56f, 69f, 55f, 113f, 61f, 149f); moveTo(145f, 72f); cubicTo(149f, 111f, 142f, 145f, 151f, 169f) }
                drawPath(strand, accent.copy(alpha = .38f), style = Stroke(1.2f))
                val collar = Path().apply { moveTo(81f, 150f); lineTo(102f, 165f); lineTo(91f, 178f); lineTo(75f, 154f); close(); moveTo(119f, 150f); lineTo(102f, 165f); lineTo(114f, 179f); lineTo(133f, 156f); close() }
                drawPath(collar, Color(0xFFF5F1EB))
                drawLine(hairDark.copy(alpha = .65f), Offset(102f, 165f), Offset(102f, 201f), 1f)
                drawCircle(hairDark, 4f, Offset(102f, 173f)); drawCircle(accent, 2f, Offset(102f, 173f))
                drawLine(accent, Offset(139f, 61f), Offset(151f, 65f), 2.4f)
                drawLine(accent, Offset(139f, 66f), Offset(150f, 70f), 2.4f)
                if (faceEmotion == Emotion.LISTENING) drawArc(accent.copy(alpha = .7f), -55f, 110f, false, Offset(154f, 88f), Size(13f, 22f), style = Stroke(1.5f))
            }
        }
    }
    Canvas(modifier.size(160.dp).clipToBounds()
        .terminalScan(terminal && !reducedMotion && !frozen && !horrorActive && !revealEyes, accent)
        .semantics { contentDescription = description; stateDescription = stateLabel }) {
        if (grid == null || raster == null) {
            drawFace()
        } else {
            rasterScope.draw(this, layoutDirection, raster, Size(PORTRAIT_GRID.toFloat(), PORTRAIT_GRID.toFloat())) {
                drawRect(Color.Transparent, blendMode = BlendMode.Clear)
                drawFace()
            }
            drawImage(grid, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.None)
        }
    }
}
