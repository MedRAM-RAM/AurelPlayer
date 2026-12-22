package com.medram.aurelplayer.ui.screens

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The app's own icons, one family with the player's (after Lucide, ISC licence). */
internal object LibraryIcons {
    private fun outline(name: String, path: String, width: Float = 1.8f, mirror: Boolean = false) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirror).addPath(
            pathData = addPathNodes(path), stroke = SolidColor(Color.White),
            strokeLineWidth = width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        ).build()

    val Grid = outline("grid", "M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z")
    val List = outline("list", "M4 5h1M10 5h10M4 12h1M10 12h10M4 19h1M10 19h10")
    val Arrow = outline("order", "M12 20V4M5 11l7 -7 7 7")
    val Film = outline("film", "M3 4h18v16H3zM7 4v16M17 4v16M3 9h4M3 15h4M17 9h4M17 15h4")
    val TV = outline("TV", "M4 4h16q2 0 2 2v10q0 2 -2 2H4q-2 0 -2 -2V6q0 -2 2 -2M8 21h8")
    val Filter = outline("filter", "M3 6h18M7 12h10M10 18h4")
    val More = outline("more", "M12 5v0.01M12 12v0.01M12 19v0.01", width = 2.8f)
    val Shuffle = outline("shuffle", "M2 18h2.1c1.2 0 2.4 -0.6 3.1 -1.6l5.6 -8.8c0.7 -1 1.9 -1.6 3.1 -1.6H22M18 2l4 4 -4 4M2 6h2.1c1.3 0 2.5 0.7 3.2 1.8M22 18h-6.1c-1.2 0 -2.4 -0.6 -3.1 -1.6l-0.4 -0.6M18 14l4 4 -4 4")
    val Note = outline("note", "M9 18V5l11 -2v13M9 18a3 3 0 1 1 -6 0a3 3 0 0 1 6 0zM20 16a3 3 0 1 1 -6 0a3 3 0 0 1 6 0z")
    val Words = outline("words", "M4 5h16M4 10h10M4 15h16M4 20h7", mirror = true)
    val Repeat = outline("repeat", "M17 2l4 4 -4 4M3 11V9.5A3.5 3.5 0 0 1 6.5 6H21M7 22l-4 -4 4 -4M21 13v1.5a3.5 3.5 0 0 1 -3.5 3.5H3")
    val RepeatOne = outline("repeatOne", "M17 2l4 4 -4 4M3 11V9.5A3.5 3.5 0 0 1 6.5 6H21M7 22l-4 -4 4 -4M21 13v1.5a3.5 3.5 0 0 1 -3.5 3.5H3M11 10.8l1.4 -0.9v4.4")
    val ListAdd = outline("listAdd", "M3 6h13M3 12h8M3 18h8M18 11v8M14 15h8", mirror = true)
    val Layers = outline("layers", "M12 3l9 4.5 -9 4.5 -9 -4.5zM3 12l9 4.5 9 -4.5M3 16.5l9 4.5 9 -4.5")
    val File = outline("file", "M14 3H7a2 2 0 0 0 -2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2 -2V8zM14 3v5h5M9 13h6M9 17h4")
    val Trash = outline("trash", "M4 6.5h16M18 6.5v12.5a2 2 0 0 1 -2 2H8a2 2 0 0 1 -2 -2V6.5M9 6.5V5a2 2 0 0 1 2 -2h2a2 2 0 0 1 2 2v1.5")
    val Refresh = outline("refresh", "M3 12a9 9 0 0 1 9 -9a9.75 9.75 0 0 1 6.74 2.74L21 8M21 3v5h-5M21 12a9 9 0 0 1 -9 9a9.75 9.75 0 0 1 -6.74 -2.74L3 16M8 16H3v5")
    val Tag = outline("tag", "M4 3h7.2a2 2 0 0 1 1.4 0.6l7.8 7.8a2 2 0 0 1 0 2.8l-6.2 6.2a2 2 0 0 1 -2.8 0L3.6 12.6A2 2 0 0 1 3 11.2V4a1 1 0 0 1 1 -1zM8 8v0.01")
    val EyeOff = outline("eyeOff", "M10.7 5.1a10.7 10.7 0 0 1 11.2 6.6a1 1 0 0 1 0 0.7a10.7 10.7 0 0 1 -1.4 2.5M14.1 14.2a3 3 0 0 1 -4.2 -4.2M17.5 17.5a10.75 10.75 0 0 1 -15.4 -5.2a1 1 0 0 1 0 -0.7a10.75 10.75 0 0 1 4.4 -5.1M2 2l20 20")
    val Pencil = outline("pencil", "M16.5 4.5l3 3L8 19l-4 1 1 -4zM14 7l3 3")
    val Person = outline("person", "M12 12a4 4 0 1 0 0 -8a4 4 0 0 0 0 8zM5 20.5a7 7 0 0 1 14 0")
    val Clock = outline("clock", "M12 21a9 9 0 1 0 0 -18a9 9 0 0 0 0 18zM12 7.5V12l3 2")
    /** A screen with waves coming in from its corner. */
    val Elsewhere = outline("elsewhere", "M3 8V6a2 2 0 0 1 2 -2h14a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2h-5M3 12a8 8 0 0 1 8 8M3 16a4 4 0 0 1 4 4M3 20v0.01")
    val Phone = outline("phone", "M8 2.5h8a2 2 0 0 1 2 2v15a2 2 0 0 1 -2 2H8a2 2 0 0 1 -2 -2v-15a2 2 0 0 1 2 -2zM11 18.5h2")
    val Computer = outline("computer", "M5 4h14a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2V6a2 2 0 0 1 2 -2zM2 20h20")
    val Globe = outline("globe", "M12 21a9 9 0 1 0 0 -18a9 9 0 0 0 0 18zM3 12h18M12 3a14 14 0 0 1 0 18a14 14 0 0 1 0 -18z")
    val Keyboard = outline("keyboard", "M4 6h16a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2H4a2 2 0 0 1 -2 -2V8a2 2 0 0 1 2 -2zM6.5 10v0.01M10 10v0.01M14 10v0.01M17.5 10v0.01M8 14h8")
    val Pad = outline("pad", "M9 3.5h6v5.5h5.5v6H15v5.5H9V15H3.5V9H9z")
    /** The tray of the download icon with its content in place. */
    val Kept = outline("kept", "M21 15v4a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2v-4M7 9.5l4 4 6.5 -8.5")
    val Compass = outline("compass", "M12 21a9 9 0 1 0 0 -18a9 9 0 0 0 0 18zM15.6 8.4l-2 5.2 -5.2 2 2 -5.2z")
    /** A tray things arrive in. */
    val Inbox = outline("inbox", "M21.5 12h-5.5l-2 3h-4l-2 -3H2.5M5.6 5.1L2.5 12v6a2 2 0 0 0 2 2h15a2 2 0 0 0 2 -2v-6l-3.1 -6.9a2 2 0 0 0 -1.8 -1.1H7.4a2 2 0 0 0 -1.8 1.1z")
    val Server = outline("server", "M5 3.5h14a2 2 0 0 1 2 2v3a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2v-3a2 2 0 0 1 2 -2zM5 13.5h14a2 2 0 0 1 2 2v3a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2v-3a2 2 0 0 1 2 -2zM7 7v0.01M7 17v0.01")
    val Mic = outline("mic", "M12 14.5a3 3 0 0 0 3 -3V6a3 3 0 0 0 -6 0v5.5a3 3 0 0 0 3 3zM6 11.5a6 6 0 0 0 12 0M12 17.5V21")
}
