package com.medram.aurelplayer.core

enum class PlayMethod { DIRECT_PLAY, DIRECT_STREAM, TRANSCODE }

/** What the server allows for one media source. */
data class SourceSupport(
    val directPlay: Boolean,
    val directStream: Boolean,
    val transcodingUrl: String?,
)

object StreamDecision {
    /**
     * Chooses how to play. [forceTranscode] is set after a decoder failure (automatic fallback) or
     * by the "transcode" playback mode; a bitrate limit also needs the server to transcode.
     */
    fun choose(source: SourceSupport, mode: PlaybackMode, forceTranscode: Boolean): PlayMethod? {
        val transcode = source.transcodingUrl != null
        if (forceTranscode || mode == PlaybackMode.TRANSCODE) {
            return if (transcode) PlayMethod.TRANSCODE else null
        }
        return when {
            source.directPlay -> PlayMethod.DIRECT_PLAY
            source.directStream && mode == PlaybackMode.AUTO -> PlayMethod.DIRECT_STREAM
            mode == PlaybackMode.DIRECT -> if (source.directStream) PlayMethod.DIRECT_STREAM else null
            transcode -> PlayMethod.TRANSCODE
            else -> null
        }
    }

    /** After a playback error in automatic mode: retry once by transcoding, if not already. */
    fun fallbackAfterError(current: PlayMethod, mode: PlaybackMode, source: SourceSupport): PlayMethod? =
        if (mode != PlaybackMode.DIRECT && current != PlayMethod.TRANSCODE && source.transcodingUrl != null) {
            PlayMethod.TRANSCODE
        } else {
            null
        }
}
