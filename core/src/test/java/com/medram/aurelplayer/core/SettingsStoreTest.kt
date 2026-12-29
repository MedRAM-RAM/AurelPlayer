package com.medram.aurelplayer.core

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SettingsStoreTest {
    @Test fun titlePagePreferencesRoundTripAndStayIndependent() {
        val base = AppParts(corner = 14, barScale = 80, living = false)
        for (layout in AppParts.TitleLayout.entries) {
            val style = AppParts.TitleDesign(layout, PlayerParts.Size.LARGE, logo = false, pin = true, cards = true)
            val next = base.copy(details = style)
            val patched = next.patch(base.encode() + ",unknown=kept", base)
            assertTrue(patched.contains("unknown=kept"))
            assertEquals(next, AppParts.decode(patched))
            assertEquals(style, next.plainPages().plainBar().plainLibraries().details)
            assertEquals(base, AppParts.decode(base.patch(patched, next)))
        }
        assertNull(AppParts.decode("detailLayout=FUTURE,detailCover=BIG").details)
        assertEquals(AppParts.TitleDesign(AppParts.TitleLayout.GLASS),
            AppParts.decode("detailLayout=GLASS,detailLogo=bad,detailPin=bad,detailCover=bad").details)
    }

    @Test fun retiredAndUnknownLooksAreRewrittenOnce() = runTest(UnconfinedTestDispatcher()) {
        val file = File.createTempFile("migration", ".preferences_pb").also { it.delete() }
        val data = PreferenceDataStoreFactory.create(scope = backgroundScope) { file }
        val settings = SettingsStore(data)
        val key = stringPreferencesKey("look")
        assertEquals(Look.CLASSIC, settings.currentUi().look)
        for (name in listOf("STAGE", "TONIGHT", "unknown")) {
            data.edit { it[key] = name }
            assertEquals(Look.CLASSIC, settings.currentUi().look)
            assertEquals("CLASSIC", data.data.first()[key])
        }
        for (look in Look.entries) {
            data.edit { it[key] = look.name }
            assertEquals(look, SettingsStore(data).currentUi().look)
            assertEquals(look.name, data.data.first()[key])
        }
        settings.updateUi { it.copy(look = Look.INDEX) }
        assertEquals(Look.INDEX, settings.currentUi().look)
    }

    @Test fun allDesignFieldsSurviveIndependentWritesAndUnknownKeys() = runTest(UnconfinedTestDispatcher()) {
        val file = File.createTempFile("appearance", ".preferences_pb").also { it.delete() }
        val data = PreferenceDataStoreFactory.create(scope = backgroundScope) { file }
        val key = stringPreferencesKey("app_parts")
        data.edit { it[key] = "future=1,barAlign=END,bar=ISLAND,tiles=NEW" }
        val store = SettingsStore(data)
        val custom = AppParts(
            0xFF112233, 13, 0xFF004455, AppParts.Bar.FLOAT, AppParts.BarGround.PAGE, AppParts.Names.OPEN,
            120, 25, AppParts.Side.BOTTOM, AppParts.Tiles.SQUARE, PlayerParts.Size.SMALL, AppParts.TileName.NONE,
            AppParts.Titles.STILLS, PlayerParts.Size.LARGE, AppParts.Caption.NAME, false, true, 80, AppParts.TopPlaces.BOTH, living = false,
        )
        assertEquals(custom, AppParts.decode(custom.encode()))
        store.updateUi { it.copy(app = it.app.withBar(custom)) }
        assertTrue(data.data.first()[key]!!.contains("tiles=NEW"))
        store.updateUi { it.copy(app = it.app.withLibraries(custom)) }
        store.updateUi { it.copy(app = it.app.withPages(custom)) }
        store.updateUi { it.copy(look = Look.CLASSIC, playerLook = Look.INDEX) }
        assertEquals(custom, SettingsStore(data).currentUi().app)
        assertTrue(data.data.first()[key]!!.contains("future=1,barAlign=END"))
    }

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
    fun theChosenLookIsKept() = runTest(UnconfinedTestDispatcher()) {
        val s = store(this)
        assertEquals(UiSettings(Look.CLASSIC), s.currentUi())
        assertTrue(s.currentUi().app.living)
        s.updateUi { it.copy(look = Look.WALL) }
        assertEquals(UiSettings(Look.WALL), s.currentUi())
        s.updateUi { it.copy(look = Look.CLASSIC) }
        assertEquals(UiSettings(Look.CLASSIC), s.currentUi())
    }

    @Test
    fun thePlayerFollowsTheInterfaceUntilItHasALookOfItsOwn() = runTest(UnconfinedTestDispatcher()) {
        val s = store(this)
        s.updateUi { it.copy(look = Look.WALL) }
        assertEquals(Look.WALL, s.currentUi().inPlayer)
        s.updateUi { it.copy(playerLook = Look.INDEX) }
        assertEquals(Look.WALL to Look.INDEX, s.currentUi().let { it.look to it.inPlayer })
        s.updateUi { it.copy(playerLook = null) }
        assertEquals(Look.WALL, s.currentUi().inPlayer)
    }

    @Test
    fun thePiecesOfThePlayerAreKeptAndGoAgain() = runTest(UnconfinedTestDispatcher()) {
        val s = store(this)
        s.updateUi { it.copy(look = Look.WALL, playerLook = Look.INDEX) }
        assertEquals("until a piece is chosen the player looks as before", PlayerParts.of(Look.INDEX), s.currentUi().parts)
        val own = PlayerParts(
            PlayerParts.Title.NONE, PlayerParts.Size.LARGE, PlayerParts.Sign.BOTH, PlayerParts.Title.FOOT, PlayerParts.Size.MEDIUM, false, Face.AMIRI, 11, false, 0xFF7FE3FF, PlayerParts.Knob.DIAMOND, PlayerParts.Size.LARGE, PlayerParts.Time.PLAIN, false,
            PlayerParts.Ends.NONE, false, true, true, false, PlayerParts.Shade.DARK,
        )
        s.updateUi { it.copy(player = own) }
        assertEquals(own, s.currentUi().parts)
        s.updateUi { it.copy(player = null, playerLook = null) }
        assertEquals(PlayerParts.of(Look.WALL), s.currentUi().parts)
    }

    @Test
    fun ofSeveralQuickChangesNoneIsLost() = runTest(UnconfinedTestDispatcher()) {
        val s = store(this)
        List(5) { launch { s.updateUi { it.copy(player = it.parts.copy(bar = it.parts.bar + 1)) } } }.joinAll()
        List(3) { launch { s.updatePlayer { it.copy(subtitleBottomPercent = it.subtitleBottomPercent + 2) } } }.joinAll()
        assertEquals((PlayerParts.of(Look.CLASSIC).bar + 5) to 14, s.currentUi().parts.bar to s.currentPlayer().subtitleBottomPercent)
    }

    @Test
    fun aPieceThatCannotBeReadIsTheUsualOne() {
        assertEquals(PlayerParts(), PlayerParts.decode("timeSize=LARGE,ends=LARGE"))
        assertEquals(PlayerParts(bar = 14, words = false), PlayerParts.decode("title=CEILING,bar=900,words=false,round=,new=1"))
        assertEquals(PlayerParts(), PlayerParts.decode(""))
        assertEquals("the name instead of the logo, as 2.14.01 wrote it", PlayerParts(sign = PlayerParts.Sign.NAME), PlayerParts.decode("title=MIDDLE,logo=false"))
    }

    @Test
    fun subtitleStyleAndHistoryAreKept() = runTest(UnconfinedTestDispatcher()) {
        val s = store(this)
        assertTrue(s.player.first().history)
        s.updatePlayer { it.copy(subtitleEdge = SubtitleEdge.SHADOW, subtitleBold = true, subtitleBackground = true, subtitleBoxPercent = 25, history = false) }
        val p = s.player.first()
        assertEquals(listOf<Any>(SubtitleEdge.SHADOW, true, true, 25, false), listOf<Any>(p.subtitleEdge, p.subtitleBold, p.subtitleBackground, p.subtitleBoxPercent, p.history))
    }

    @Test
    fun theSubtitlesOfATitleAreRemembered() = runTest(UnconfinedTestDispatcher()) {
        val s = store(this)
        val (me, other) = UUID(0, 1) to UUID(0, 2)
        val (one, two, series) = listOf(UUID(1, 1), UUID(1, 2), UUID(2, 1))
        assertNull(s.subtitled(me, one))
        val what = Subtitled(3, "ara", "عربي\tكامل\n", offsetMs = -2_340, stretch = 25 / 23.976, timed = true, untold = true)
        s.remember(me, what, one, series)
        assertEquals("a name cannot break the lines apart", what.copy(label = "عربي كامل "), s.subtitled(me, one))
        // The episode after it takes the kind, never the number or the timing of another file.
        assertEquals(Subtitled(null, "ara", "عربي كامل "), s.subtitled(me, series))
        assertNull(s.subtitled(other, one))
        s.remember(me, Subtitled(Picks.NO_SUBTITLE), two, null)
        assertEquals("A title alone leaves the series as it was", "ara", s.subtitled(me, series)!!.language)
        assertTrue(s.subtitled(me, two)!!.isNone)
        s.remember(me, Subtitled(Picks.NO_SUBTITLE), two, series)
        assertTrue(s.subtitled(me, series)!!.isNone)
        s.remember(me, Subtitled(label = "x", file = "content://x"), one, null)
        assertEquals("content://x", s.subtitled(me, one)!!.file)
    }

    @Test
    fun onlyTheNewestSubtitlesAreKept() = runTest(UnconfinedTestDispatcher()) {
        val s = store(this)
        val me = UUID(0, 1)
        for (i in 0..Subtitled.KEPT) s.remember(me, Subtitled(i), UUID(1, i.toLong()), null)
        assertNull(s.subtitled(me, UUID(1, 0)))
        assertEquals(1, s.subtitled(me, UUID(1, 1))!!.index)
        assertEquals(Subtitled.KEPT, s.subtitled(me, UUID(1, Subtitled.KEPT.toLong()))!!.index)
    }

    @Test
    fun timingAndIntrosAreLookedAfterUntilSomebodySaysNo() = runTest(UnconfinedTestDispatcher()) {
        val s = store(this)
        assertEquals(true, s.currentPlayer().seekPictures)
        s.updatePlayer { it.copy(seekPictures = false) }
        assertEquals(false, s.currentPlayer().seekPictures)
        assertEquals(true to true, s.currentPlayer().let { it.syncSubtitles to it.findIntros })
        s.updatePlayer { it.copy(syncSubtitles = false, findIntros = false) }
        assertEquals(false to false, s.currentPlayer().let { it.syncSubtitles to it.findIntros })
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

    private val ram = Session("http://a", "Home", UUID(0, 1), "Ram", "one", "SERVER", listOf("http://a"))
    private val salma = Session("http://b/k/x", "Home", UUID(0, 2), "سلمى", "two", "server", listOf("http://b", "http://a"))

    @Test
    fun severalPeopleShareADevice() = runTest(UnconfinedTestDispatcher()) {
        val s = store(this)
        s.saveSession(ram)
        s.updateUi { it.copy(searches = listOf("spring")) }
        s.updateAsked { listOf(Asked("tt1", false, "Spring", 0, 5)) }
        s.saveSession(salma)
        assertEquals(listOf(ram, salma), s.accounts.first())
        assertEquals("one must not see what the other looked for", emptyList<String>(), s.currentUi().searches)
        assertEquals(emptyList<Asked>(), s.asked.first())
        s.updateUi { it.copy(searches = listOf("sintel")) }

        // The same person signs in anew, and finds everything again.
        val again = ram.copy(token = "three", serverId = "server")
        s.saveSession(again)
        assertEquals(listOf(again, salma), s.accounts.first())
        assertEquals(listOf("spring"), s.currentUi().searches)
        assertEquals(listOf("tt1"), s.asked.first().map { it.imdb })

        s.leaveSession()
        assertNull(s.currentSession())
        assertEquals("they stay to come back to", listOf(again, salma), s.accounts.first())
        s.saveSession(salma)
        assertEquals(listOf("sintel"), s.currentUi().searches)
        s.clearSession()
        assertEquals("signing out forgets the account", listOf(again), s.accounts.first())
        s.forget(ram)
        assertEquals(emptyList<Session>(), s.accounts.first())
    }

    @Test
    fun aServerThatMovedChangesOnlyTheAddress() = runTest(UnconfinedTestDispatcher()) {
        val s = store(this)
        s.saveSession(ram)
        s.saveSession(salma)
        val moved = ram.copy(serverUrl = "http://c", addresses = listOf("http://c", "http://a"))
        // The news comes when someone else is watching already.
        s.moveSession(moved)
        assertEquals(salma, s.currentSession())
        assertEquals(listOf(moved, salma), s.accounts.first())
        s.leaveSession()
        s.moveSession(salma.copy(serverUrl = "http://c/k/x"))
        assertNull("whoever left does not come back by it", s.currentSession())
    }

    @Test
    fun aHeadThatIsNoLongerThereBecomesTheDot() {
        val kept = PlayerParts(knob = PlayerParts.Knob.RING, knobSize = PlayerParts.Size.LARGE)
        for (gone in listOf("STAR", "HEART")) assertEquals(kept.copy(knob = PlayerParts.Knob.DOT), PlayerParts.decode(kept.encode().replace("RING", gone)))
    }

    @Test
    fun tvBarSelectionKeepsClassicAndPhonePreferences() {
        val custom = AppParts(barSide = AppParts.Side.END, barNames = AppParts.Names.NONE, corner = 12)
        for (style in AppParts.TvBar.entries) {
            val next = custom.copy(tvBar = style)
            assertEquals(next, AppParts.decode(next.patch(custom.encode(), custom)))
            assertEquals(custom, AppParts.decode(custom.patch(next.encode(), next)))
            assertEquals(next, custom.withBar(next))
            assertEquals(AppParts(corner = 12), next.plainBar())
        }
        assertEquals(custom, AppParts.decode(custom.encode() + ",tvBar=UNKNOWN"))
    }

    @Test fun classicCardSizeFollowsTheExistingChoiceUntilChanged() = runTest(UnconfinedTestDispatcher()) {
        val old = AppParts.decode("cards=SMALL")
        val large = old.withCardSize(Look.CLASSIC, PlayerParts.Size.LARGE)
        assertEquals(PlayerParts.Size.SMALL, old.cardsFor(Look.CLASSIC))
        assertEquals(large, old.withPages(large))
        assertEquals(old, old.withLibraries(large))
        assertEquals(old, large.plainPages(Look.CLASSIC))
        assertEquals(large, large.plainLibraries())
        val s = store(this)
        s.updateUi { it.copy(app = large) }
        assertEquals(large, s.currentUi().app)
        for (look in listOf(Look.WALL, Look.INDEX)) {
            assertEquals(PlayerParts.Size.SMALL, large.cardsFor(look))
            assertEquals(large.copy(cards = PlayerParts.Size.MEDIUM), large.plainPages(look))
        }
    }

    @Test
    fun thePiecesOfTheAppAreKeptAndTakenBackPageByPage() {
        val edge = AppParts.decode("bar=EDGE")
        assertEquals(AppParts.Bar.EDGE, edge.bar)
        assertEquals(edge, AppParts.decode(edge.encode()))
        assertNull(AppParts.decode(edge.plainBar().patch("bar=EDGE", edge)).bar)
        val own = AppParts(
            0xFF0B1424, 14, 0xFF7FE3FF, AppParts.Bar.FLOAT, AppParts.BarGround.WHITE, AppParts.Names.OPEN, 130, 24, AppParts.Side.BOTTOM,
            AppParts.Tiles.SQUARE, PlayerParts.Size.SMALL, AppParts.TileName.OVER, AppParts.Titles.STILLS, PlayerParts.Size.LARGE, AppParts.Caption.NAME, false, true,
        )
        assertEquals(AppParts(bar = AppParts.Bar.FLOAT), AppParts.decode("bar=ISLAND,places=BOTH,barRound=true,barAlign=END,barMark=LINE"))
        assertEquals(own, AppParts.decode(own.encode()))
        assertEquals("what was not chosen stays open", AppParts(), AppParts.decode(AppParts().encode()))
        assertEquals("unknown pieces are the usual ones", AppParts(corner = 24), AppParts.decode("corner=99,bar=WAVE,ground=red,new=1"))
        assertEquals("a size from before the steps", AppParts(barScale = 120), AppParts.decode("barSize=LARGE"))
        assertEquals("each page takes back only its own", AppParts(), own.plainBar().plainPages().plainLibraries())
        assertEquals(own.bar, own.plainPages().plainLibraries().bar)
        assertEquals(own.ground, own.plainBar().plainLibraries().ground)
        assertEquals(own.tiles, own.plainBar().plainPages().tiles)
    }
}
