package com.medram.aurelplayer.player

import com.medram.aurelplayer.core.EngineChoice
import com.medram.aurelplayer.core.PlayMethod

/** Which engine plays a stream. */
object EngineRules {
    /** Subtitle formats ExoPlayer draws poorly (styled ASS) or not at all (bitmap subtitles). */
    private val heavySubtitles = setOf("ass", "ssa", "pgs", "pgssub", "hdmv_pgs_subtitle", "dvdsub", "dvd_subtitle", "vobsub")

    fun pick(choice: EngineChoice, mpvAvailable: Boolean, method: PlayMethod, subtitleCodecs: List<String?>): EngineKind = when {
        !mpvAvailable -> EngineKind.EXO
        choice == EngineChoice.EXO -> EngineKind.EXO
        choice == EngineChoice.MPV -> EngineKind.MPV
        // A server transcode is already plain H.264 + AAC in HLS: ExoPlayer is the lighter choice.
        method == PlayMethod.TRANSCODE -> EngineKind.EXO
        subtitleCodecs.any { it?.lowercase() in heavySubtitles } -> EngineKind.MPV
        else -> EngineKind.EXO
    }

    /**
     * After ExoPlayer failed: libmpv gets one try in automatic mode before the server is asked to convert the file.
     * Returns null when the error should go to the normal fallback.
     */
    fun afterError(choice: EngineChoice, mpvAvailable: Boolean, failed: EngineKind, alreadyTriedMpv: Boolean): EngineKind? =
        if (mpvAvailable && choice == EngineChoice.AUTO && failed == EngineKind.EXO && !alreadyTriedMpv) EngineKind.MPV else null
}
