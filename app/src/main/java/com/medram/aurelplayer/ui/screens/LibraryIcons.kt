package com.medram.aurelplayer.ui.screens

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

internal object LibraryIcons {
    private fun outline(name: String, path: String) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
            pathData = addPathNodes(path), stroke = SolidColor(Color.White),
            strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        ).build()

    val Grid = outline("grid", "M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z")
    val List = outline("list", "M4 5h1M10 5h10M4 12h1M10 12h10M4 19h1M10 19h10")
    val Arrow = outline("order", "M12 20V4M5 11l7 -7 7 7")
    val Film = outline("film", "M3 4h18v16H3zM7 4v16M17 4v16M3 9h4M3 15h4M17 9h4M17 15h4")
    val TV = outline("TV", "M4 4h16q2 0 2 2v10q0 2 -2 2H4q-2 0 -2 -2V6q0 -2 2 -2M8 21h8")
}
