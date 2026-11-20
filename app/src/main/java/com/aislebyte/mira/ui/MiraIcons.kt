package com.aislebyte.mira.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Original 24 px line icons. No icon-font or asset download dependency. */
internal object MiraIcons {
    val Check by lazy { line("Done") { moveTo(5f, 12f); lineTo(10f, 17f); lineTo(19f, 7f) } }
    val Mic by lazy { line("Microphone") { moveTo(9f, 5f); curveTo(9f, 1f, 15f, 1f, 15f, 5f); lineTo(15f, 12f); curveTo(15f, 16f, 9f, 16f, 9f, 12f); close(); moveTo(5f, 11f); curveTo(5f, 21f, 19f, 21f, 19f, 11f); moveTo(12f, 19f); lineTo(12f, 23f) } }
    val Speaker by lazy { line("Read aloud") { moveTo(3f, 9f); lineTo(7f, 9f); lineTo(12f, 5f); lineTo(12f, 19f); lineTo(7f, 15f); lineTo(3f, 15f); close(); moveTo(16f, 8f); curveTo(19f, 10f, 19f, 14f, 16f, 16f); moveTo(19f, 5f); curveTo(24f, 9f, 24f, 15f, 19f, 19f) } }
    private fun line(name: String, draw: PathBuilder.() -> Unit): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.White), strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = draw)
    }.build()
    val Spark = line("Spark") { moveTo(12f, 3f); curveTo(12f, 9f, 9f, 12f, 3f, 12f); curveTo(9f, 12f, 12f, 15f, 12f, 21f); curveTo(12f, 15f, 15f, 12f, 21f, 12f); curveTo(15f, 12f, 12f, 9f, 12f, 3f); close() }
    val Sliders = line("Settings") { moveTo(5f, 4f); lineTo(5f, 8f); moveTo(5f, 14f); lineTo(5f, 20f); moveTo(12f, 4f); lineTo(12f, 13f); moveTo(12f, 19f); lineTo(12f, 20f); moveTo(19f, 4f); lineTo(19f, 6f); moveTo(19f, 12f); lineTo(19f, 20f); moveTo(2f, 8f); lineTo(8f, 8f); lineTo(8f, 14f); lineTo(2f, 14f); close(); moveTo(9f, 13f); lineTo(15f, 13f); lineTo(15f, 19f); lineTo(9f, 19f); close(); moveTo(16f, 6f); lineTo(22f, 6f); lineTo(22f, 12f); lineTo(16f, 12f); close() }
    val Exit = line("Exit") { moveTo(10f, 4f); lineTo(4f, 4f); lineTo(4f, 20f); lineTo(10f, 20f); moveTo(9f, 12f); lineTo(21f, 12f); moveTo(17f, 8f); lineTo(21f, 12f); lineTo(17f, 16f) }
    val Close = line("Close") { moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f) }
    val Plus = line("Add") { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(5f, 12f); lineTo(19f, 12f) }
    val Image = line("Image") {
        moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close()
        moveTo(4f, 16f); lineTo(9f, 11f); lineTo(13f, 16f); lineTo(16f, 13f); lineTo(20f, 17f)
        moveTo(15f, 8f); lineTo(15.1f, 8f)
    }
    val Send = line("Send") { moveTo(12f, 19f); lineTo(12f, 5f); moveTo(6f, 11f); lineTo(12f, 5f); lineTo(18f, 11f) }
    val Chevron = line("Choose mode") { moveTo(7f, 9f); lineTo(12f, 14f); lineTo(17f, 9f) }
    val Copy = line("Copy") { moveTo(8f, 8f); lineTo(20f, 8f); lineTo(20f, 21f); lineTo(8f, 21f); close(); moveTo(16f, 8f); lineTo(16f, 3f); lineTo(3f, 3f); lineTo(3f, 16f); lineTo(8f, 16f) }
    val Stop = line("Stop") { moveTo(7f, 7f); lineTo(17f, 7f); lineTo(17f, 17f); lineTo(7f, 17f); close() }
    val Shield = line("Private") { moveTo(12f, 3f); lineTo(20f, 6f); lineTo(20f, 12f); curveTo(20f, 17f, 16f, 20f, 12f, 22f); curveTo(8f, 20f, 4f, 17f, 4f, 12f); lineTo(4f, 6f); close(); moveTo(8f, 12f); lineTo(11f, 15f); lineTo(16f, 9f) }
    val Bookmark = line("Memory") { moveTo(6f, 4f); lineTo(18f, 4f); lineTo(18f, 21f); lineTo(12f, 17f); lineTo(6f, 21f); close() }
    val Arrow = line("Open") { moveTo(5f, 12f); lineTo(19f, 12f); moveTo(14f, 7f); lineTo(19f, 12f); lineTo(14f, 17f) }
    val Chat = line("Chat") { moveTo(5f, 4f); lineTo(19f, 4f); curveTo(21f, 4f, 22f, 6f, 22f, 8f); lineTo(22f, 14f); curveTo(22f, 16f, 20f, 18f, 18f, 18f); lineTo(10f, 18f); lineTo(4f, 22f); lineTo(4f, 17f); curveTo(2f, 16f, 2f, 14f, 2f, 12f); lineTo(2f, 8f); curveTo(2f, 6f, 3f, 4f, 5f, 4f); close(); moveTo(7f, 9f); lineTo(17f, 9f); moveTo(7f, 13f); lineTo(14f, 13f) }
}
