package com.aislebyte.mira.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.aislebyte.mira.horror.*

/** Static, decorative shapes: no flashing loop, input interception or data mutation. */
@Composable
internal fun HorrorAtmosphere(frame: HorrorVisualFrame, ko: Boolean, modifier: Modifier = Modifier) {
    if (frame.artifact == ScreenArtifact.NONE) return
    val rose = MiraPalette.Rose.copy(alpha = .10f)
    val lavender = MiraPalette.Lavender.copy(alpha = .08f)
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
                ScreenArtifact.NONE -> Unit
            }
        }
        frame.caption?.let { caption ->
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp)
                .background(MiraPalette.Panel.copy(alpha = .92f), RoundedCornerShape(12.dp)).padding(12.dp)) {
                Text(if (ko) "허구의 잔향" else "Fictional echo", color = MiraPalette.Muted, style = MaterialTheme.typography.labelSmall)
                Text(caption, color = MiraPalette.Text, style = MaterialTheme.typography.bodySmall, maxLines = 2)
            }
        }
    }
}
