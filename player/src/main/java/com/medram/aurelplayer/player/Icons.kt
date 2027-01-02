package com.medram.aurelplayer.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Material Symbols paths (Apache 2.0) drawn on a 24 grid; avoids the large icons library. */
object AurelIcons {
    private fun icon(name: String, path: String, mirror: Boolean = false): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirror)
            .addPath(pathData = addPathNodes(path), fill = SolidColor(Color.Black))
            .build()

    private fun outline(name: String, path: String, mirror: Boolean = false): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirror)
            .addPath(
                pathData = addPathNodes(path), stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            ).build()

    val Play = icon("play", "M8,5v14l11,-7z")
    val Pause = icon("pause", "M6,19h4V5H6v14zM14,5v14h4V5h-4z")
    val Back = icon("back", "M20,11H7.83l5.59,-5.59L12,4l-8,8 8,8 1.41,-1.41L7.83,13H20v-2z", mirror = true)
    val Replay = icon("replay", "M12,5V1L7,6l5,5V7c3.31,0 6,2.69 6,6s-2.69,6 -6,6 -6,-2.69 -6,-6H4c0,4.42 3.58,8 8,8s8,-3.58 8,-8 -3.58,-8 -8,-8z")
    val Rewind = icon("rewind", "M11,18V6l-8.5,6 8.5,6zM11.5,12l8.5,6V6l-8.5,6z")
    val Forward = icon("forward", "M4,18l8.5,-6L4,6v12zM13,6v12l8.5,-6L13,6z")
    val SkipNext = icon("next", "M6,18l8.5,-6L6,6v12zM16,6v12h2V6h-2z")
    val Subtitles = icon("subs", "M20,4H4c-1.1,0 -2,0.9 -2,2v12c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V6c0,-1.1 -0.9,-2 -2,-2zM4,12h4v2H4v-2zM14,18H4v-2h10v2zM20,18h-4v-2h4v2zM20,14H10v-2h10v2z")
    val Audio = icon("audio", "M12,3v9.28c-0.47,-0.17 -0.97,-0.28 -1.5,-0.28C8.01,12 6,14.01 6,16.5S8.01,21 10.5,21c2.31,0 4.2,-1.75 4.45,-4H15V6h4V3h-7z")
    val Lock = icon("lock", "M18,8h-1V6c0,-2.76 -2.24,-5 -5,-5S7,3.24 7,6v2H6c-1.1,0 -2,0.9 -2,2v10c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V10c0,-1.1 -0.9,-2 -2,-2zM12,17c-1.1,0 -2,-0.9 -2,-2s0.9,-2 2,-2 2,0.9 2,2 -0.9,2 -2,2zM15.1,8H8.9V6c0,-1.71 1.39,-3.1 3.1,-3.1 1.71,0 3.1,1.39 3.1,3.1v2z")
    val LockOpen = icon("lockopen", "M12,17c1.1,0 2,-0.9 2,-2s-0.9,-2 -2,-2 -2,0.9 -2,2 0.9,2 2,2zM18,8h-1V6c0,-2.76 -2.24,-5 -5,-5S7,3.24 7,6h1.9c0,-1.71 1.39,-3.1 3.1,-3.1 1.71,0 3.1,1.39 3.1,3.1v2H6c-1.1,0 -2,0.9 -2,2v10c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V10c0,-1.1 -0.9,-2 -2,-2zM18,20H6V10h12v10z")
    val Pip = icon("pip", "M19,7h-8v6h8V7zM21,3H3c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,1.98 2,1.98h18c1.1,0 2,-0.88 2,-1.98V5c0,-1.1 -0.9,-2 -2,-2zM21,19.01H3V4.98h18v14.03z")
    val Tune = icon("tune", "M3,17v2h6v-2H3zM3,5v2h10V5H3zM13,21v-2h8v-2h-8v-2h-2v6h2zM7,9v2H3v2h4v2h2V9H7zM21,13v-2H11v2h10zM15,9h2V7h4V5h-4V3h-2v6z")
    val Info = icon("info", "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM13,17h-2v-6h2v6zM13,9h-2V7h2v2z")
    val AspectRatio = icon("aspect", "M19,12h-2v3h-3v2h5v-5zM7,9h3V7H5v5h2V9zM21,3H3c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h18c1.1,0 2,-0.9 2,-2V5c0,-1.1 -0.9,-2 -2,-2zM21,19.01H3V4.99h18v14.02z")
    val Close = icon("close", "M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z")
    val Check = icon("check", "M9,16.17L4.83,12l-1.42,1.41L9,19 21,7l-1.41,-1.41z")
    val Home = icon("home", "M10,20v-6h4v6h5v-8h3L12,3 2,12h3v8z")
    val Search = icon("search", "M15.5,14h-0.79l-0.28,-0.27C15.41,12.59 16,11.11 16,9.5 16,5.91 13.09,3 9.5,3S3,5.91 3,9.5 5.91,16 9.5,16c1.61,0 3.09,-0.59 4.23,-1.57l0.27,0.28v0.79l5,4.99L20.49,19l-4.99,-5zM9.5,14C7.01,14 5,11.99 5,9.5S7.01,5 9.5,5 14,7.01 14,9.5 11.99,14 9.5,14z")
    val Favorite = icon("fav", "M12,21.35l-1.45,-1.32C5.4,15.36 2,12.28 2,8.5 2,5.42 4.42,3 7.5,3c1.74,0 3.41,0.81 4.5,2.09C13.09,3.81 14.76,3 16.5,3 19.58,3 22,5.42 22,8.5c0,3.78 -3.4,6.86 -8.55,11.54L12,21.35z")
    val FavoriteBorder = icon("favb", "M16.5,3c-1.74,0 -3.41,0.81 -4.5,2.09C10.91,3.81 9.24,3 7.5,3 4.42,3 2,5.42 2,8.5c0,3.78 3.4,6.86 8.55,11.54L12,21.35l1.45,-1.32C18.6,15.36 22,12.28 22,8.5 22,5.42 19.58,3 16.5,3zM12.1,18.55l-0.1,0.1 -0.1,-0.1C7.14,14.24 4,11.39 4,8.5 4,6.5 5.5,5 7.5,5c1.54,0 3.04,0.99 3.57,2.36h1.87C13.46,5.99 14.96,5 16.5,5c2,0 3.5,1.5 3.5,3.5 0,2.89 -3.14,5.74 -7.9,10.05z")
    val Library = icon("library", "M4,6H2v14c0,1.1 0.9,2 2,2h14v-2H4V6zM20,2H8c-1.1,0 -2,0.9 -2,2v12c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2zM10,9h8v2h-8zM10,12h4v2h-4zM10,6h8v2h-8z")
    val Sort = icon("sort", "M3,18h6v-2H3v2zM3,6v2h18V6H3zM3,13h12v-2H3v2z")
    val Settings = Tune
    val Watched = Check
    val Add = icon("add", "M19,13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z")
    val External = icon("external", "M19,19H5V5h7V3H5c-1.11,0 -2,0.9 -2,2v14c0,1.1 0.89,2 2,2h14c1.1,0 2,-0.9 2,-2v-7h-2v7zM14,3v2h3.59l-9.83,9.83 1.41,1.41L19,6.41V10h2V3h-7z")
    val Speed = icon("speed", "M20.38,8.57l-1.23,1.85a8,8 0 0,1 -0.22,7.58H5.07A8,8 0 0,1 15.58,6.85l1.85,-1.23A10,10 0 0,0 3.35,19a2,2 0 0,0 1.72,1h13.85a2,2 0 0,0 1.74,-1 10,10 0 0,0 -0.27,-10.44zM10.59,15.41a2,2 0 0,0 2.83,0l5.66,-8.49 -8.49,5.66a2,2 0 0,0 0,2.83z")
    val Quality = icon("quality", "M19,4H5c-1.11,0 -2,0.9 -2,2v12c0,1.1 0.89,2 2,2h14c1.1,0 2,-0.9 2,-2V6c0,-1.1 -0.9,-2 -2,-2zM11,15H9.5v-2h-2v2H6V9h1.5v2.5h2V9H11v6zM18,14c0,0.55 -0.45,1 -1,1h-0.75v1.5h-1.5V15H14c-0.55,0 -1,-0.45 -1,-1v-4c0,-0.55 0.45,-1 1,-1h3c0.55,0 1,0.45 1,1v4zM14.5,13.5h2v-3h-2v3z")
    val Rotate = icon("rotate", "M7,14H5v5h5v-2H7v-3zM5,10h2V7h3V5H5v5zM17,17h-3v2h5v-5h-2v3zM14,5v2h3v3h2V5h-5z")
    val Brightness = icon("brightness", "M20,15.31L23.31,12 20,8.69V4h-4.69L12,0.69 8.69,4H4v4.69L0.69,12 4,15.31V20h4.69L12,23.31 15.31,20H20v-4.69zM12,18V6c3.31,0 6,2.69 6,6s-2.69,6 -6,6z")
    val Volume = icon("volume", "M3,9v6h4l5,5V4L7,9H3zM16.5,12c0,-1.77 -1.02,-3.29 -2.5,-4.03v8.05c1.48,-0.73 2.5,-2.25 2.5,-4.02zM14,3.23v2.06c2.89,0.86 5,3.54 5,6.71s-2.11,5.85 -5,6.71v2.06c4.01,-0.91 7,-4.49 7,-8.77s-2.99,-7.86 -7,-8.77z")
    val VolumeOff = icon("volumeoff", "M16.5,12c0,-1.77 -1.02,-3.29 -2.5,-4.03v2.21l2.45,2.45c0.03,-0.2 0.05,-0.41 0.05,-0.63zM19,12c0,0.94 -0.2,1.82 -0.54,2.64l1.51,1.51C20.63,14.91 21,13.5 21,12c0,-4.28 -2.99,-7.86 -7,-8.77v2.06c2.89,0.86 5,3.54 5,6.71zM4.27,3L3,4.27 7.73,9H3v6h4l5,5v-6.73l4.25,4.25c-0.67,0.52 -1.42,0.93 -2.25,1.18v2.06c1.38,-0.31 2.63,-0.95 3.69,-1.81L19.73,21 21,19.73l-9,-9L4.27,3zM12,4L9.91,6.09 12,8.18V4z")
}

/**
 * The player's own icons: one family of 1.8 px rounded strokes on a 24 grid (after Lucide, ISC licence),
 * with filled play and pause so the main button reads at a glance.
 */
object PlayerIcons {
    private fun stroke(name: String, path: String, mirror: Boolean = false, width: Float = 1.8f): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirror)
            .addPath(
                pathData = addPathNodes(path), stroke = SolidColor(Color.Black),
                strokeLineWidth = width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            ).build()

    private fun fill(name: String, path: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(pathData = addPathNodes(path), fill = SolidColor(Color.Black))
            .build()

    val Back = stroke("pBack", "M15 18l-6 -6 6 -6", mirror = true)
    val Play = fill("pPlay", "M7.5 4.6v14.8a1.3 1.3 0 0 0 2 1.1l11 -7.4a1.3 1.3 0 0 0 0 -2.2l-11 -7.4a1.3 1.3 0 0 0 -2 1.1z")
    val Pause = fill(
        "pPause",
        "M7.5 4h2a1.5 1.5 0 0 1 1.5 1.5v13a1.5 1.5 0 0 1 -1.5 1.5h-2a1.5 1.5 0 0 1 -1.5 -1.5v-13a1.5 1.5 0 0 1 1.5 -1.5z" +
            "M14.5 4h2a1.5 1.5 0 0 1 1.5 1.5v13a1.5 1.5 0 0 1 -1.5 1.5h-2a1.5 1.5 0 0 1 -1.5 -1.5v-13a1.5 1.5 0 0 1 1.5 -1.5z",
    )
    /** A circle opening at the top with an arrow turning back; mirrored for forward. */
    val SeekBack = stroke("pSeek", "M3 12a9 9 0 1 0 9 -9a9.75 9.75 0 0 0 -6.74 2.74L3 8M3 3v5h5", width = 1.6f)
    val Next = stroke("pNext", "M6 5.5v13l10 -6.5zM19 5v14")
    val Lock = stroke("pLock", "M6 11h12a2 2 0 0 1 2 2v7a2 2 0 0 1 -2 2H6a2 2 0 0 1 -2 -2v-7a2 2 0 0 1 2 -2zM8 11V7a4 4 0 0 1 8 0v4M12 15.5v2")
    val Unlock = stroke("pUnlock", "M6 11h12a2 2 0 0 1 2 2v7a2 2 0 0 1 -2 2H6a2 2 0 0 1 -2 -2v-7a2 2 0 0 1 2 -2zM8 11V7a4 4 0 0 1 7.75 -1.4M12 15.5v2")
    val Captions = stroke("pCaptions", "M5 5h14a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2V7a2 2 0 0 1 2 -2zM7 15h4M14 15h3M7 11h2M12 11h5")
    val Audio = stroke("pAudio", "M2 10v4M6 6v12M10 3v18M14 8v8M18 5v14M22 10v4")
    val Options = stroke("pOptions", "M20 7h-9M14 17H5M17 20a3 3 0 1 0 0 -6a3 3 0 0 0 0 6zM7 10a3 3 0 1 0 0 -6a3 3 0 0 0 0 6z")
    val Aspect = stroke("pAspect", "M8 3H5a2 2 0 0 0 -2 2v3M21 8V5a2 2 0 0 0 -2 -2h-3M3 16v3a2 2 0 0 0 2 2h3M16 21h3a2 2 0 0 0 2 -2v-3")
    val Pip = stroke("pPip", "M21 10V6a2 2 0 0 0 -2 -2H5a2 2 0 0 0 -2 2v12a2 2 0 0 0 2 2h5M15 13h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1v-5a1 1 0 0 1 1 -1z")
    val Equalizer = stroke("pEqualizer", "M4 21v-7M4 10V3M12 21v-9M12 8V3M20 21v-5M20 12V3M2 14h4M10 8h4M18 16h4")
    val Clock = stroke("pClock", "M12 22a10 10 0 1 0 0 -20a10 10 0 1 0 0 20M12 6v6l4 2")
    val Episodes = stroke("pEpisodes", "M3 9h18v12H3zM6 6h12M9 3h6M10 12l5 3-5 3z")
    val Timing = stroke("pTiming", "M12 22a8 8 0 1 0 0 -16a8 8 0 0 0 0 16zM12 10v4l2.5 2M10 2h4M19 6l1.5 -1.5")
    val Listen = stroke("pListen", "M6 8.5a6.5 6.5 0 1 1 13 0c0 6 -6 6 -6 10a3.5 3.5 0 1 1 -7 0M15 8.5a2.5 2.5 0 0 0 -5 0v1a2 2 0 1 1 0 4")
    val Style = stroke("pStyle", "M4 7V5h11v2M9.5 5v14M7.5 19h4M14 13v-1.5h7V13M17.5 11.5V19M16 19h3")
    val Search = stroke("pSearch", "M11 19a8 8 0 1 0 0 -16a8 8 0 0 0 0 16zM21 21l-4.35 -4.35")
    val AddFile = stroke("pAddFile", "M14 3H7a2 2 0 0 0 -2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2 -2V8zM14 3v5h5M12 18v-6M9 15h6")
    val Details = stroke("pDetails", "M12 22a10 10 0 1 0 0 -20a10 10 0 0 0 0 20zM12 16.5v-5M12 7.5v0.01", width = 2f)
    val CastConnected = fill("castConnected", "M2 7V6Q2 4 4 4H20Q22 4 22 6V18Q22 20 20 20H15A13 13 0 0 0 2 7ZM2 9A11 11 0 0 1 13 20H11A9 9 0 0 0 2 11ZM2 13A7 7 0 0 1 9 20H7A5 5 0 0 0 2 15ZM2 17A3 3 0 0 1 5 20H2Z")
    val Cast = stroke("cast", "M2 7V6Q2 4 4 4H20Q22 4 22 6V18Q22 20 20 20H15M2 10A10 10 0 0 1 12 20M2 14A6 6 0 0 1 8 20M2 18A2 2 0 0 1 4 20")
    val People = stroke(
        "people",
        "M16 21v-2a4 4 0 0 0 -4 -4H6a4 4 0 0 0 -4 4v2M9 11a4 4 0 1 0 0 -8a4 4 0 0 0 0 8zM22 21v-2a4 4 0 0 0 -3 -3.87M16 3.13a4 4 0 0 1 0 7.75",
    )
    val Close = stroke("pClose", "M18 6L6 18M6 6l12 12", width = 2f)
    val Check = stroke("pCheck", "M20 6L9 17l-5 -5", width = 2.2f)
    val Minus = stroke("pMinus", "M5 12h14", width = 2f)
    val Plus = stroke("pPlus", "M12 5v14M5 12h14", width = 2f)
    val Reset = stroke("pReset", "M3 12a9 9 0 1 0 9 -9a9.75 9.75 0 0 0 -6.74 2.74L3 8M3 3v5h5")
    val Download = stroke("pDownload", "M21 15v4a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2v-4M7 10l5 5 5 -5M12 15V3")
    val Chevron = stroke("pChevron", "M6 9l6 6 6 -6", width = 2f)
    val External = stroke("pExternal", "M15 3h6v6M10 14L21 3M18 13v6a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2V8a2 2 0 0 1 2 -2h6")
    val Brightness = stroke("pSun", "M12 16a4 4 0 1 0 0 -8a4 4 0 0 0 0 8zM12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M6.34 17.66l-1.41 1.41M19.07 4.93l-1.41 1.41")
    val Volume = stroke("pVolume", "M11 4.7a0.7 0.7 0 0 0 -1.2 -0.5L6.4 7.6A1.4 1.4 0 0 1 5.4 8H3a1 1 0 0 0 -1 1v6a1 1 0 0 0 1 1h2.4a1.4 1.4 0 0 1 1 0.4l3.4 3.4a0.7 0.7 0 0 0 1.2 -0.5zM16 9a5 5 0 0 1 0 6M19.4 18.4a9 9 0 0 0 0 -12.8")
    val VolumeOff = stroke("pMute", "M11 4.7a0.7 0.7 0 0 0 -1.2 -0.5L6.4 7.6A1.4 1.4 0 0 1 5.4 8H3a1 1 0 0 0 -1 1v6a1 1 0 0 0 1 1h2.4a1.4 1.4 0 0 1 1 0.4l3.4 3.4a0.7 0.7 0 0 0 1.2 -0.5zM22 9l-6 6M16 9l6 6")
    val Star = fill("pStar", "M12 2.5l2.9 6 6.6 0.9 -4.8 4.6 1.2 6.5L12 17.4l-5.9 3.1 1.2 -6.5 -4.8 -4.6 6.6 -0.9z")
    val Stats = stroke("pStats", "M3 3v18h18M7 16v-4M12 16V8M17 16v-7")
    val Home = stroke("pHome", "M4 11L12 4l8 7M6 9.5V19h12V9.5")
    val Shelves = stroke(
        "pShelves",
        "M5 4h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1H5a1 1 0 0 1 -1 -1V5a1 1 0 0 1 1 -1zM14 4h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1V5a1 1 0 0 1 1 -1z" +
            "M5 13h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1H5a1 1 0 0 1 -1 -1v-5a1 1 0 0 1 1 -1zM14 13h5a1 1 0 0 1 1 1v5a1 1 0 0 1 -1 1h-5a1 1 0 0 1 -1 -1v-5a1 1 0 0 1 1 -1z",
    )
    private const val HEART = "M12 20s-7.5 -4.5 -7.5 -10.2a4.2 4.2 0 0 1 7.5 -2.6a4.2 4.2 0 0 1 7.5 2.6C19.5 15.5 12 20 12 20z"
    val Heart = stroke("pHeart", HEART)
    val HeartFilled = fill("pHeartFilled", HEART)
    val Eye = stroke("pEye", "M2 12Q6 5 12 5Q18 5 22 12Q18 19 12 19Q6 19 2 12Z M15 12a3 3 0 1 1 -6 0a3 3 0 1 1 6 0")
    val Up = stroke("pUp", "M6 15l6 -6 6 6", width = 2f)
    val Moon = stroke("pMoon", "M19 14.5A7.5 7.5 0 0 1 9.5 5a7.5 7.5 0 1 0 9.5 9.5z")
}
