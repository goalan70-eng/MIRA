package com.aislebyte.mira.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.aislebyte.mira.horror.*
import com.aislebyte.core.SceneRules

/** Draw above chat without installing a pointer handler, focus target or window flags. */
@Composable
internal fun SignalLossShade(frame: HorrorVisualFrame, opacity: Float, modifier: Modifier = Modifier) {
    if (frame.artifact != ScreenArtifact.SCANLINES || opacity <= 0f) return
    Canvas(modifier.testTag("signal_loss_shade").clearAndSetSemantics {}) {
        drawRect(androidx.compose.ui.graphics.Color.Black, alpha = opacity)
    }
}

/** Static, decorative shapes: no flashing loop, input interception or data mutation. */
@Composable
internal fun HorrorAtmosphere(frame: HorrorVisualFrame, modifier: Modifier = Modifier) {
    if (frame.artifact == ScreenArtifact.NONE) return
    val rose = MiraPalette.Rose.copy(alpha = .10f)
    val lavender = MiraPalette.Lavender.copy(alpha = .08f)
    val ink = MiraPalette.Lavender.copy(alpha = .46f)
    Box(modifier.fillMaxSize().clipToBounds().testTag("horror_atmosphere").clearAndSetSemantics {}) {
        Canvas(Modifier.fillMaxSize()) {
            when (frame.artifact) {
                ScreenArtifact.FRACTURE_BANDS -> {
                    for (fraction in listOf(.24f, .49f, .73f)) {
                        drawRect(lavender, Offset(0f, size.height * fraction), Size(size.width, 5.dp.toPx()))
                        drawLine(rose, Offset(size.width * .12f, size.height * fraction), Offset(size.width, size.height * fraction), 1.dp.toPx())
                    }
                }
                ScreenArtifact.AFTERIMAGE -> {
                    val inset = 6.dp.toPx()
                    if (size.width > inset * 4 && size.height > inset * 4) {
                        drawRect(rose, Offset(inset, inset * 2), Size(size.width - inset * 3, size.height - inset * 3), style = Stroke(2.dp.toPx()))
                        drawRect(lavender, Offset(inset * 2, inset), Size(size.width - inset * 3, size.height - inset * 3), style = Stroke(2.dp.toPx()))
                    }
                }
                ScreenArtifact.SCANLINES -> {
                    // Bound drawing work even on a very tall display.
                    val spacing = maxOf(12.dp.toPx(), size.height / 96f)
                    repeat(minOf(96, (size.height / spacing).toInt())) { n ->
                        val y = n * spacing
                        drawLine(lavender, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                    }
                }
                ScreenArtifact.EDGE_SHADOW -> drawRect(androidx.compose.ui.graphics.Brush.radialGradient(
                    0f to androidx.compose.ui.graphics.Color.Transparent,
                    .48f to androidx.compose.ui.graphics.Color.Transparent,
                    1f to androidx.compose.ui.graphics.Color.Black.copy(alpha = .72f),
                    center = center, radius = size.maxDimension * .62f,
                ))
                ScreenArtifact.NONE -> Unit
            }
            frame.motif?.let { pixels ->
                val side = SceneRules.MOTIF_SIDE
                val cell = minOf(6.dp.toPx(), size.minDimension / (2 * side))
                val origin = Offset(size.width - (side + 2) * cell, 2 * cell)
                pixels.forEachIndexed { index, pixel ->
                    if (pixel == 'X') drawRect(ink, origin + Offset((index % side) * cell, (index / side) * cell), Size(cell, cell))
                }
            }
        }
    }
}
