package com.medram.aurelplayer.core

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerFeaturesTest {
    @Test fun allScreensSourcesAndFiles() {
        for (tv in listOf(false, true)) for (source in Source.entries) for (local in listOf(false, true)) {
            val f = PlayerFeatures(tv, source, local)
            val server = source != Source.AURELIO
            fun check(name: String, expected: Boolean, actual: Boolean) =
                assertEquals("$f $name", expected, actual)
            check("server options", server, f.serverOptions)
            check("quality", server && !local, f.quality)
            check("watch together", server && !local, f.together)
            check("cast in header", !tv, f.castInHeader)
            check("cast in options", tv, f.castInOptions)
            check("lock", !tv, f.lock)
            check("picture in picture", !tv, f.pip)
            check("minimize", !tv, f.minimize)
            check("rotate", !tv, f.rotate)
            check("screenshot", !tv, f.screenshot)
            check("subtitle file", !tv, f.addFile)
            check("background audio", !tv, f.backgroundPlayback)
            check("close", !tv, f.closeButton)
            check("gestures and long press", !tv, f.gestures)
        }
    }

    @Test fun aurelioIsAlsoALink() {
        val account = Session("https://example.invalid", "", UUID(0, 1), "", "")
        val link = account.copy(token = AurelLink.PLACEHOLDER_TOKEN)
        val aurelio = link.copy(serverUrl = account.serverUrl + "/yts/k/")
        assertTrue(aurelio.isAurelLink)
        assertEquals(Source.AURELIO, aurelio.source)
        assertEquals(Source.AUREL, link.source)
        assertEquals(Source.JELLYFIN, account.source)
    }

    @Test fun playbackOverridesDoNotTravelToAnotherAccount() {
        val saved = PlayerSettings(playbackMode = PlaybackMode.TRANSCODE, maxBitrateMbps = 8, cinemaIntros = true,
            buttons = "LOCK,ROTATE,MINI,OPTIONS", backgroundPlayback = true, audioLanguage = "eng")
        assertEquals(saved.copy(playbackMode = PlaybackMode.AUTO, maxBitrateMbps = 0, cinemaIntros = false), saved.forSource(Source.AURELIO))
        assertSame(saved, saved.forSource(Source.JELLYFIN))
        assertSame(saved, saved.forSource(Source.AUREL))
        assertEquals(8, saved.maxBitrateMbps)
        assertEquals(PlaybackMode.TRANSCODE, saved.playbackMode)
    }

    @Test fun changingDefaultsDoesNotResetExistingDesigns() {
        val usual = PlayerParts()
        assertTrue(!usual.tvButtons && !usual.toolsAbove && !usual.words)
        val saved = usual.copy(tvButtons = true, toolsAbove = true, words = true)
        assertEquals(saved, PlayerParts.decode(saved.encode()))
        assertTrue(PlayerParts.decode("form=PLAIN,words=true").words)
    }

    @Test fun thePlayerThatWasRemovedGivesWayToTheUsualOne() {
        assertEquals(PlayerParts(), PlayerParts.decode("title=FOOT,round=false,knob=LINE,timeAbove=false,form=LOGOS,menu=REELS"))
        assertEquals(PlayerParts(barColor = 7, shade = PlayerParts.Shade.DARK), PlayerParts.decode("title=FOOT,bar=9,barColor=7,shade=DARK,form=LOGOS"))
    }
}
