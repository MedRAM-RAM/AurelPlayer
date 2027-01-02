package com.medram.aurelplayer.core

enum class Source { JELLYFIN, AUREL, AURELIO }

val Session.source: Source
    get() = when {
        Yts.isLink(serverUrl) -> Source.AURELIO
        isAurelLink -> Source.AUREL
        else -> Source.JELLYFIN
    }

/** Capabilities of the current screen and stream, independent of saved preferences. */
data class PlayerFeatures(val tv: Boolean, val source: Source, val local: Boolean) {
    val serverOptions = source != Source.AURELIO
    val quality = serverOptions && !local
    val together = serverOptions && !local
    val castInHeader = !tv
    val castInOptions = tv
    val lock = !tv
    val pip = !tv
    val minimize = !tv
    val rotate = !tv
    val screenshot = !tv
    val addFile = !tv
    val backgroundPlayback = !tv
    val closeButton = !tv
    val gestures = !tv
}

/** Only for playback. Always edit the original preferences in SettingsStore. */
fun PlayerSettings.forSource(source: Source?): PlayerSettings =
    if (source == Source.AURELIO) copy(playbackMode = PlaybackMode.AUTO, maxBitrateMbps = 0, cinemaIntros = false) else this
