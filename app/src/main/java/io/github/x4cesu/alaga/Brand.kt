package io.github.x4cesu.alaga

import androidx.compose.ui.graphics.Color
import io.github.x4cesu.alaga.kit.AppColors

/** What makes this app itself. Colours come from design/DESIGN.md. */
object Brand {
    const val NAME = "Alaga"
    const val FILE_ENDING = "alaga"

    val light = AppColors(
        background = Color(0xFFFFFFFF), bar = Color(0xFFFFF4CF), ink = Color(0xFF14273F), soft = Color(0xFF53637A), line = Color(0xFFDCE1E8),
        main = Color(0xFF1D3557), onMain = Color(0xFFFFFFFF), highlight = Color(0xFFFFC73A), bad = Color(0xFFB3261E),
    )
    val dark = AppColors(
        background = Color(0xFF000000), bar = Color(0xFF141C27), ink = Color(0xFFF2F5FA), soft = Color(0xFFA6B3C4), line = Color(0xFF2A3645),
        main = Color(0xFFFFC73A), onMain = Color(0xFF1A1400), highlight = Color(0xFFFFC73A), bad = Color(0xFFFF9D94),
    )
}
