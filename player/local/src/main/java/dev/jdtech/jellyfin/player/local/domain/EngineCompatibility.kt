package dev.jdtech.jellyfin.player.local.domain

/** The bundled libmpv requires API 26; never initialize it on earlier Android versions. */
internal fun compatibleBackend(requested: String, sdkInt: Int): String =
    if (requested == "mpv" && sdkInt < 26) "exoplayer" else requested

/** One-shot engine chosen after a playback failure; survives the activity restart. */
object EngineOverride {
    @Volatile var value: String? = null

    fun take(): String? = value.also { value = null }
}

/** Engine to use: a one-shot [override] wins, "auto" starts with ExoPlayer. */
internal fun resolveBackend(requested: String, override: String?, sdkInt: Int): String =
    compatibleBackend(override ?: if (requested == "auto") "exoplayer" else requested, sdkInt)

/** The engine to offer after [current] failed, or null when none is usable on this device. */
internal fun otherEngine(current: String, sdkInt: Int): String? =
    when (current) {
        "exoplayer" -> "mpv".takeIf { sdkInt >= 26 }
        "mpv" -> "exoplayer"
        else -> null
    }
