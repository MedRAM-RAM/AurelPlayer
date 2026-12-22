package com.medram.aurelplayer.core

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.File
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsStoreTest {
    private fun store(scope: TestScope): SettingsStore {
        val file = File.createTempFile("settings", ".preferences_pb").also { it.delete() }
        return SettingsStore(PreferenceDataStoreFactory.create(scope = scope.backgroundScope) { file })
    }

    @Test
    fun whatWasAskedForIsRemembered() = runTest(UnconfinedTestDispatcher()) {
        val s = store(this)
        assertEquals(emptyList<Asked>(), s.asked.first())
        val all = listOf(Asked("tt1", false, "Rooftops\tand\nmore", 0, 5), Asked("tt2", true, "المرفأ", 13, 7))
        s.updateAsked { all }
        assertEquals("a name cannot break the lines apart", listOf(all[0].copy(name = "Rooftops and more"), all[1]), s.asked.first())
        s.saveSession(Session("http://a", "Home", UUID(0, 1), "Ram", "secret", "server"))
        s.clearSession()
        assertEquals("another library is asked anew", emptyList<Asked>(), s.asked.first())
    }

    @Test
    fun defaultsWhenEmpty() = runTest(UnconfinedTestDispatcher()) {
        val s = store(this)
        assertEquals(PlayerSettings(), s.currentPlayer())
        assertNull(s.currentSession())
    }

    @Test
    fun playerSettingsRoundTrip() = runTest(UnconfinedTestDispatcher()) {
        val s = store(this)
        s.updatePlayer { it.copy(maxBitrateMbps = 8, passthrough = Passthrough.OFF, subtitleSize = 1.4f, playbackMode = PlaybackMode.TRANSCODE) }
        val p = s.currentPlayer()
        assertEquals(8, p.maxBitrateMbps)
        assertEquals(Passthrough.OFF, p.passthrough)
        assertEquals(1.4f, p.subtitleSize)
        assertEquals(PlaybackMode.TRANSCODE, p.playbackMode)
    }

    @Test
    fun playbackToolsUseSafeDefaultsAndSurviveUpdates() = runTest(UnconfinedTestDispatcher()) {
        val s = store(this)
        assertEquals(EngineChoice.EXO, s.currentPlayer().engine)
        assertEquals(false, s.currentPlayer().backgroundPlayback)
        val expected = PlayerSettings(engine = EngineChoice.AUTO, backgroundPlayback = true,
            buttons = "AUDIO,OPTIONS", equalizer = "-2,0,2,0,0")
        s.updatePlayer { expected }
        s.updatePlayer { it.copy(cacheMb = 64) }
        assertEquals(expected.copy(cacheMb = 64), s.currentPlayer())
    }

    @Test
    fun howTitlesAreKeptIsRemembered() = runTest(UnconfinedTestDispatcher()) {
        val s = store(this)
        assertEquals(KeepSettings(wifiOnly = true, tidy = false, place = ""), s.keep.first())
        s.updateKeep { it.copy(wifiOnly = false) }
        s.updateKeep { it.copy(tidy = true, place = "/storage/card/downloads") }
        assertEquals(KeepSettings(false, true, "/storage/card/downloads"), s.keep.first())
    }

    @Test
    fun theChosenLookAndBedtimeAreKept() = runTest(UnconfinedTestDispatcher()) {
        val s = store(this)
        assertEquals(UiSettings(Look.STAGE, 23 * 60 + 30), s.currentUi())
        s.updateUi { it.copy(look = Look.CLASSIC) }
        s.updateUi { it.copy(bedtime = 15, bedtimeOnce = 1_798_000_000_000) }
        assertEquals(UiSettings(Look.CLASSIC, 15, 1_798_000_000_000), s.currentUi())
    }

    @Test
    fun sessionSaveAndClear() = runTest(UnconfinedTestDispatcher()) {
        val s = store(this)
        val session = Session("http://h:8097/k/abc", "Home", UUID.randomUUID(), "me", AurelLink.PLACEHOLDER_TOKEN)
        s.saveSession(session)
        assertEquals(session, s.currentSession())
        assertTrue(s.currentSession()!!.isAurelLink)
        s.clearSession()
        assertNull(s.currentSession())
        assertTrue(!s.allowAutoLogin())
        s.saveSession(session)
        assertTrue(s.allowAutoLogin())
    }
}
