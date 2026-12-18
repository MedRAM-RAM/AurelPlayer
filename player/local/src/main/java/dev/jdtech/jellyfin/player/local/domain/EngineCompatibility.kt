package dev.jdtech.jellyfin.player.local.domain

/** The bundled libmpv requires API 26; never initialize it on earlier Android versions. */
internal fun compatibleBackend(requested: String, sdkInt: Int): String =
    if (requested == "mpv" && sdkInt < 26) "exoplayer" else requested
