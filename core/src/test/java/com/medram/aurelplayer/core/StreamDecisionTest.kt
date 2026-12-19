package com.medram.aurelplayer.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamDecisionTest {
    private val all = SourceSupport(directPlay = true, directStream = true, transcodingUrl = "/t.m3u8")
    private val transcodeOnly = SourceSupport(directPlay = false, directStream = false, transcodingUrl = "/t.m3u8")

    @Test
    fun autoPrefersDirectPlay() {
        assertEquals(PlayMethod.DIRECT_PLAY, StreamDecision.choose(all, PlaybackMode.AUTO, false))
        assertEquals(PlayMethod.TRANSCODE, StreamDecision.choose(transcodeOnly, PlaybackMode.AUTO, false))
    }

    @Test
    fun forcedTranscodeAfterFailure() {
        assertEquals(PlayMethod.TRANSCODE, StreamDecision.choose(all, PlaybackMode.AUTO, true))
        assertNull(StreamDecision.choose(SourceSupport(true, true, null), PlaybackMode.AUTO, true))
    }

    @Test
    fun directModeNeverTranscodes() {
        assertNull(StreamDecision.choose(transcodeOnly, PlaybackMode.DIRECT, false))
        assertNull(StreamDecision.fallbackAfterError(PlayMethod.DIRECT_PLAY, PlaybackMode.DIRECT, all))
    }

    @Test
    fun fallbackOnceToTranscoding() {
        assertEquals(PlayMethod.TRANSCODE, StreamDecision.fallbackAfterError(PlayMethod.DIRECT_PLAY, PlaybackMode.AUTO, all))
        assertNull(StreamDecision.fallbackAfterError(PlayMethod.TRANSCODE, PlaybackMode.AUTO, all))
    }
}
