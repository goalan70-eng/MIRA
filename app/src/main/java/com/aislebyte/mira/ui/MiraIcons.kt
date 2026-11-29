package com.aislebyte.mira.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Original 24-unit interface symbols, tinted by the control that displays them. */
internal object MiraIcons {
    private val ink = SolidColor(Color.White)

    private fun symbol(name: String, outline: String = "", solid: String = ""): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            if (outline.isNotEmpty()) addPath(
                pathData = PathParser().parsePathString(outline).toNodes(),
                stroke = ink, strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
            if (solid.isNotEmpty()) addPath(pathData = PathParser().parsePathString(solid).toNodes(), fill = ink)
        }.build()

    val Check = symbol("Check", "M4.7 12.5l4.7 4.7L19.5 7")
    val Close = symbol("Close", "M6 6l12 12M18 6L6 18")
    val Plus = symbol("Add", "M12 4.5v15M4.5 12h15")
    val Chevron = symbol("Expand", "M6.5 9.5L12 15l5.5-5.5")
    val Arrow = symbol("Forward", "M4 12h15M13 5.5l6.5 6.5-6.5 6.5")
    val Exit = symbol("Exit", "M10 4H6a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h4M9 12h11m-4.5-4.5L20 12l-4.5 4.5")
    val Send = symbol("Send", "M12 20V4.5M5.5 11L12 4.5l6.5 6.5")
    val Stop = symbol("Stop", solid = "M7.5 5.5h9a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-9a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2Z")
    val More = symbol("More", solid = "M5 10.5a1.5 1.5 0 1 0 0 3a1.5 1.5 0 1 0 0-3ZM12 10.5a1.5 1.5 0 1 0 0 3a1.5 1.5 0 1 0 0-3ZM19 10.5a1.5 1.5 0 1 0 0 3a1.5 1.5 0 1 0 0-3Z")
    val Search = symbol("Search", "M17 10.5a6.5 6.5 0 1 1-13 0a6.5 6.5 0 1 1 13 0ZM15.3 15.3l5 5")
    val Mic = symbol("Microphone", "M9 6a3 3 0 0 1 6 0v6a3 3 0 0 1-6 0ZM5.5 11.5v.5a6.5 6.5 0 0 0 13 0v-.5M12 18.5v3")
    val Speaker = symbol("Speaker", "M3 9h4l5-4v14l-5-4H3ZM15.6 8.8a4.5 4.5 0 0 1 0 6.4M18.4 5.8a8.8 8.8 0 0 1 0 12.4")
    val Chat = symbol("Chat", "M7 4.5h10a4 4 0 0 1 4 4v6a4 4 0 0 1-4 4h-6.5L5 21v-3a4 4 0 0 1-2-3.5v-6a4 4 0 0 1 4-4Z")
    val Rooms = symbol("Conversations", "M6 3.5h9a3 3 0 0 1 3 3v5a3 3 0 0 1-3 3H9L4 18v-4a3 3 0 0 1-1-2.5v-5a3 3 0 0 1 3-3ZM8.5 17.5h6l5 3v-3a3 3 0 0 0 2-3V9")
    val Copy = symbol("Copy", "M9 8h9a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H9a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2ZM4 15V5a2 2 0 0 1 2-2h9")
    val Bookmark = symbol("Bookmark", "M7 3.5h10a1.5 1.5 0 0 1 1.5 1.5v16L12 17l-6.5 4V5A1.5 1.5 0 0 1 7 3.5Z")
    val Shield = symbol("Privacy", "M12 3l8 3.5V11c0 5-3 8.3-8 10.5C7 19.3 4 16 4 11V6.5ZM8.8 11.8l2.2 2.3 4.3-4.6")
    val Spark = symbol("Spark", "M10 3c.7 4.8 2.6 7 7 8-4.4 1-6.3 3.2-7 8-.7-4.8-2.6-7-7-8 4.4-1 6.3-3.2 7-8ZM19 14.5v5m-2.5-2.5h5")
    val Settings = symbol("Settings", "M10 3h4l.6 2.3 2 .9 2.1-.8 2 3.4-1.6 1.6v3.2l1.6 1.6-2 3.4-2.1-.8-2 .9L14 21h-4l-.6-2.3-2-.9-2.1.8-2-3.4 1.6-1.6v-3.2L3.3 8.8l2-3.4 2.1.8 2-.9ZM15.2 12a3.2 3.2 0 1 1-6.4 0a3.2 3.2 0 1 1 6.4 0Z")
    val Sliders = symbol("Appearance", "M3 7h4m6 0h8M3 17h10m6 0h2M13 7a3 3 0 1 1-6 0a3 3 0 1 1 6 0ZM19 17a3 3 0 1 1-6 0a3 3 0 1 1 6 0Z")
    val Image = symbol("Image", "M6 4h12a2.5 2.5 0 0 1 2.5 2.5v11a2.5 2.5 0 0 1-2.5 2.5H6a2.5 2.5 0 0 1-2.5-2.5v-11A2.5 2.5 0 0 1 6 4ZM4 17l5-5 4 3.5 2.5-2.5 4.5 4", "M16 7.2a1.5 1.5 0 1 0 0 3a1.5 1.5 0 1 0 0-3Z")
    val Globe = symbol("Language", "M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0ZM3 12h18M12 3c-4.8 4.5-4.8 13.5 0 18 4.8-4.5 4.8-13.5 0-18Z")
    val Bell = symbol("Notifications", "M5 16c1.5-1.6 1.5-3.5 1.5-6a5.5 5.5 0 0 1 11 0c0 2.5 0 4.4 1.5 6l1 1.5H4ZM10 20a2.4 2.4 0 0 0 4 0")
    val Usage = symbol("App usage", "M4 4v16h16M8.5 15v-4M13 15V6.5M17.5 15v-6")
    val Activity = symbol("Diagnostics", "M2.5 12h4l3-7 4.3 14 3-7h4.7")
    val Info = symbol("Information", "M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0ZM12 11.5v5", "M12 7a1.1 1.1 0 1 0 0 2.2A1.1 1.1 0 1 0 12 7Z")
    val Person = symbol("Avatar", "M16 8a4 4 0 1 1-8 0a4 4 0 1 1 8 0ZM4 20c.6-4 3.3-6.3 8-6.3s7.4 2.3 8 6.3")
    val Folder = symbol("Folder", "M3 7a2 2 0 0 1 2-2h4l2.3 2.5H19a2 2 0 0 1 2 2V18a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z")
    val File = symbol("Document", "M6 3h8l4.5 4.5V20a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1ZM13.5 3.5V8h4.5M8.5 12H15m-6.5 4H14")
    val Trash = symbol("Delete", "M3.5 6.5h17M9 6V4h6v2M6 7l1 13h10l1-13M10 10v7m4-7v7")
    val Game = symbol("Game", "M8 7h8c3 0 4 2 4.8 6.5.8 4.3-.5 5.8-2.5 4.4l-3-2.4H8.7l-3 2.4c-2 1.4-3.3-.1-2.5-4.4C4 9 5 7 8 7ZM6 11.5h4m-2-2v4", "M15.3 11a1 1 0 1 0 0 2a1 1 0 1 0 0-2ZM18 9.2a1 1 0 1 0 0 2a1 1 0 1 0 0-2Z")
    val Quiz = symbol("Quiz", "M6.5 3.5h11A2 2 0 0 1 19.5 5.5v13a2 2 0 0 1-2 2h-11a2 2 0 0 1-2-2v-13a2 2 0 0 1 2-2ZM9.5 9a2.5 2.5 0 1 1 4.2 1.8c-1.2.9-1.7 1.2-1.7 2.7", "M12 15.6a1 1 0 1 0 0 2a1 1 0 1 0 0-2Z")
    val Layers = symbol("Overlay", "M3 8l9-5 9 5-9 5ZM3.5 12.5L12 17l8.5-4.5M3.5 17L12 21.5l8.5-4.5")
    val Menu = symbol("Menu", "M4 7.5h16M4 12h11M4 16.5h16")
    val Compose = symbol("NewChat", "M12 4.5H6.5a2 2 0 0 0-2 2v11a2 2 0 0 0 2 2h11a2 2 0 0 0 2-2V12M18.2 3.8a1.9 1.9 0 0 1 2.7 2.7L12 15.4l-3.6 1 1-3.6Z")
    val Terminal = symbol("Terminal", "M4 6.5h16a1.5 1.5 0 0 1 1.5 1.5v8a1.5 1.5 0 0 1-1.5 1.5H4A1.5 1.5 0 0 1 2.5 16V8A1.5 1.5 0 0 1 4 6.5ZM7.5 10l2.5 2-2.5 2M12.5 14h4")
}
