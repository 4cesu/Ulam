package io.github.x4cesu.ulam

import androidx.compose.ui.graphics.Color
import io.github.x4cesu.ulam.kit.AppColors

/** What makes this app itself. Colours come from design/DESIGN.md. */
object Brand {
    const val NAME = "Ulam"
    const val FILE_ENDING = "ulam"

    val light = AppColors(
        background = Color(0xFFFFF9E8), bar = Color(0xFFFFFFFF), ink = Color(0xFF123B2D), soft = Color(0xFF54705F), line = Color(0xFFDDE0C5),
        main = Color(0xFF1F6B52), onMain = Color(0xFFFFFFFF), highlight = Color(0xFFE2572B), bad = Color(0xFFA8330F),
    )
    val dark = AppColors(
        background = Color(0xFF000000), bar = Color(0xFF0F1B16), ink = Color(0xFFF4F7EC), soft = Color(0xFFA5BAAC), line = Color(0xFF273A31),
        main = Color(0xFF7FD3B0), onMain = Color(0xFF04291C), highlight = Color(0xFFFF8F66), bad = Color(0xFFFFA585),
    )
}
