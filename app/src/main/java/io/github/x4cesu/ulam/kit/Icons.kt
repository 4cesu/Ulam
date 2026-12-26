package io.github.x4cesu.ulam.kit

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** One drawn set: 24 dp, one stroke width, round ends. */
object AppIcons {
    val Sparkle = icon("M12 3l2.200 6.800L21 12l-6.800 2.200L12 21l-2.200-6.800L3 12l6.800-2.200z")
    val Pot = icon("M5 10h14v7a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3zM3 10h18M9 6h6")
    val Book = icon("M6 3h12v18l-3-2-3 2-3-2-3 2zM9 8h6M9 12h6")
    val Heart = icon("M12 20C5 15 3 11.500 3 8.500A4.500 4.500 0 0 1 12 7a4.500 4.500 0 0 1 9 1.500c0 3-2 6.500-9 11.500z")
    val HeartFull = icon("M12 20C5 15 3 11.500 3 8.500A4.500 4.500 0 0 1 12 7a4.500 4.500 0 0 1 9 1.500c0 3-2 6.500-9 11.500z", filled = true)
    val Filter = icon("M4 6h16M7 12h10M10 18h4")
    val Dice = icon("M5 5h14v14H5zM9 9h.01M15 9h.01M12 12h.01M9 15h.01M15 15h.01")
    val Cart = icon("M3 4h2l2.500 11h10l2-8H6M9 19.500h.01M16 19.500h.01")
    val Box = icon("M3 4h18v4H3zM5 8v12h14V8M10 12h4")
    val Home = icon("M3 11l9-8 9 8v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z")
    val List = icon("M8 6h13M8 12h13M8 18h13M3 6h.01M3 12h.01M3 18h.01")
    val Calendar = icon("M4 5h16v16H4zM4 10h16M8 3v4M16 3v4")
    val Chart = icon("M4 20V10M10 20V4M16 20v-7M21 20H3")
    val More = icon("M4 12a1 1 0 1 0 2 0 1 1 0 0 0-2 0M11 12a1 1 0 1 0 2 0 1 1 0 0 0-2 0M18 12a1 1 0 1 0 2 0 1 1 0 0 0-2 0")
    val Minus = icon("M5 12h14")
    val Up = icon("M12 19V6M6 12l6-6 6 6")
    val Plus = icon("M12 5v14M5 12h14")
    val Eye = icon("M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12zM12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6")
    val EyeOff = icon("M4 4l16 16M9.5 5.400A10 10 0 0 1 12 5c6 0 10 7 10 7a18 18 0 0 1-3 3.600M6 7.500A17 17 0 0 0 2 12s4 7 10 7a10 10 0 0 0 4.500-1")
    val Close = icon("M6 6l12 12M18 6L6 18")
    val Back = icon("M15 5l-7 7 7 7")
    val Next = icon("M9 5l7 7-7 7")
    val Erase = icon("M9 5h12v14H9l-6-7zM12 9l5 6M17 9l-5 6")
    val Search = icon("M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14M16 16l5 5")
    val Check = icon("M5 13l4 4L19 7")
    val Lock = icon("M5 11h14v10H5zM8 11V7a4 4 0 0 1 8 0v4")
    val Transfer = icon("M4 8h15l-4-4M20 16H5l4 4")
    val Tag = icon("M3 4h9l9 9-8 8-10-9zM7.500 8.500h.01")
    val Bell = icon("M6 17V11a6 6 0 0 1 12 0v6l2 1H4zM10 21h4")
    val Folder = icon("M3 6h7l2 3h9v10H3z")
    val People = icon("M9 5a3 3 0 1 0 0 6 3 3 0 0 0 0-6M3 20c0-8 12-8 12 0M16 6a3 3 0 0 1 0 5M17 14c3 1 4 3 4 6")
    val Camera = icon("M3 8h4l2-3h6l2 3h4v11H3zM12 10a3.500 3.500 0 1 0 0 7 3.500 3.500 0 0 0 0-7")
    val Trash = icon("M4 7h16M9 7V4h6v3M6 7l1 14h10l1-14")
    val Edit = icon("M4 20l1-5L16 4l4 4L9 19z")
    val Share = icon("M12 15V3M8 7l4-4 4 4M5 12v9h14v-9")

    fun icon(data: String, filled: Boolean = false): ImageVector = ImageVector.Builder("icon", 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = addPathNodes(data),
        fill = if (filled) SolidColor(Color.Black) else null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()
}
