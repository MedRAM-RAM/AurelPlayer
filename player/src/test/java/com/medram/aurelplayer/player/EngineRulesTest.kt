package com.medram.aurelplayer.player

import com.medram.aurelplayer.core.EngineChoice
import com.medram.aurelplayer.core.PlayMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EngineRulesTest {
    @Test
    fun autoUsesExoUnlessSubtitlesAreHeavy() {
        assertEquals(EngineKind.EXO, EngineRules.pick(EngineChoice.AUTO, true, PlayMethod.DIRECT_PLAY, listOf("subrip", "srt")))
        assertEquals(EngineKind.MPV, EngineRules.pick(EngineChoice.AUTO, true, PlayMethod.DIRECT_PLAY, listOf("subrip", "ASS")))
        assertEquals(EngineKind.MPV, EngineRules.pick(EngineChoice.AUTO, true, PlayMethod.DIRECT_STREAM, listOf("hdmv_pgs_subtitle")))
    }

    @Test
    fun transcodeStaysOnExoInAuto() {
        assertEquals(EngineKind.EXO, EngineRules.pick(EngineChoice.AUTO, true, PlayMethod.TRANSCODE, listOf("ass")))
    }

    @Test
    fun explicitChoiceWinsAndMissingMpvFallsBack() {
        assertEquals(EngineKind.MPV, EngineRules.pick(EngineChoice.MPV, true, PlayMethod.TRANSCODE, emptyList()))
        assertEquals(EngineKind.EXO, EngineRules.pick(EngineChoice.EXO, true, PlayMethod.DIRECT_PLAY, listOf("ass")))
        assertEquals(EngineKind.EXO, EngineRules.pick(EngineChoice.MPV, false, PlayMethod.DIRECT_PLAY, emptyList()))
    }

    @Test
    fun mpvGetsOneTryAfterExoFails() {
        assertEquals(EngineKind.MPV, EngineRules.afterError(EngineChoice.AUTO, true, EngineKind.EXO, false))
        assertNull(EngineRules.afterError(EngineChoice.AUTO, true, EngineKind.EXO, true))
        assertNull(EngineRules.afterError(EngineChoice.EXO, true, EngineKind.EXO, false))
        assertNull(EngineRules.afterError(EngineChoice.AUTO, true, EngineKind.MPV, false))
    }
}
