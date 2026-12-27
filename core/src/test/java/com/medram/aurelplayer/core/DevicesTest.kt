package com.medram.aurelplayer.core

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.jellyfin.sdk.api.client.util.ApiSerializer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Playing on another device, and being told to by one. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DevicesTest {
    private val server = FakeServer()
    private val user = UUID(0, 1)
    private val film = UUID(0, 2)
    private val next = UUID(0, 3)
    private val client = JellyfinClient(ApplicationProvider.getApplicationContext(), "Aurel Player", "test")

    @Before fun signIn() = client.use(Session(server.url, "Home", user, "Ram", "secret", "server"))

    @After fun close() = server.close()

    private fun <T> ask(block: suspend JellyfinClient.() -> T): T = runBlocking { client.block() }

    private fun session(id: String, device: String, name: String, app: String, more: String = "", commands: String = "") = """{"Id":"$id","DeviceId":"$device","DeviceName":"$name","Client":"$app",
        "UserId":"$user","UserName":"Ram","LastActivityDate":"2026-12-22T10:00:00Z","LastPlaybackCheckIn":"2026-12-22T10:00:00Z","IsActive":true,"SupportsMediaControl":true,"SupportsRemoteControl":true,
        "HasCustomDeviceName":false,"PlayableMediaTypes":["Video"],"SupportedCommands":[$commands]${if (more.isEmpty()) "" else ",$more"}}"""

    @Test fun timingControlsRequireACompatibleReceiver() {
        val versions = listOf("2.14.3", "3.0.0")
        server.on("GET /Sessions", versions.joinToString(",", "[", "]") {
            session(it, it, it, "Aurel Player", "\"ApplicationVersion\":\"$it\"", "\"SetSubtitleStreamIndex\"")
        })
        assertEquals(listOf("3.0.0"), ask { devices() }.filter { Ability.CAPTION_CLOCK in it.can }.map { it.id })
    }

    @Test fun othersThatPlayComeFirstAndThisOneIsLeftOut() {
        val playing = """"PlayState":{"PositionTicks":6000000000,"CanSeek":true,"IsPaused":true,"IsMuted":false,"VolumeLevel":40,"AudioStreamIndex":1,"SubtitleStreamIndex":-1,"MediaSourceId":"a","RepeatMode":"RepeatNone","PlaybackOrder":"Default"},
            "NowPlayingItem":{"Id":"$film","Name":"Spring","Type":"Movie","MediaType":"Video","RunTimeTicks":60000000000,"MediaStreams":[${stream(0, "Video")},${stream(1, "Audio")},${stream(2, "Audio")},${stream(3, "Subtitle")}]}"""
        server.on(
            "GET /Sessions",
            "[" + listOf(
                session("s1", "browser", "Firefox", "Jellyfin Web"),
                session("s2", client.api.deviceInfo.id, "This one", "Aurel Player"),
                session("s3", "tv", "Living room", "Aurel Player", playing, """"MoveUp","MoveDown","Select","SetVolume","SetAudioStreamIndex","SendString""""),
            ).joinToString(",") + "]",
        )
        val found = ask { devices() }
        assertEquals(user.toString().replace("-", ""), server.last("/Sessions").one("controllablebyuserid")!!.replace("-", ""))
        assertEquals(listOf("Living room" to DeviceKind.TV, "Firefox" to DeviceKind.BROWSER), found.map { it.name to it.kind })
        assertEquals(setOf(Ability.KEYS, Ability.VOLUME, Ability.AUDIO, Ability.TEXT), found[0].can)
        val now = found[0].playing!!
        assertEquals("Spring", now.item.name)
        assertEquals(600_000L, now.positionMs)
        assertTrue(now.paused)
        assertEquals(40, now.volume)
        assertEquals(1, now.audio)
        assertNull(now.subtitle)
        assertEquals(listOf(1, 2), now.sounds.map { it.index })
        assertEquals(listOf(3), now.subtitles.map { it.index })
        assertNull(found[1].playing)
        assertNull(ask { device("gone") })
    }

    @Test fun aRunningFilmIsWhereItMustBeByNow() {
        // The server's clock says five seconds have gone since the device's last word, whatever the clock here says.
        server.on("GET /GetUtcTime", """{"RequestReceptionTime":"2026-12-22T10:00:05Z","ResponseTransmissionTime":"2026-12-22T10:00:05Z"}""")
        val running = """"PlayState":{"PositionTicks":6000000000,"CanSeek":true,"IsPaused":false,"IsMuted":false,"RepeatMode":"RepeatNone","PlaybackOrder":"Default"},
            "NowPlayingItem":{"Id":"$film","Name":"Spring","Type":"Movie","MediaType":"Video","RunTimeTicks":60000000000}"""
        server.on("GET /Sessions", "[${session("s3", "tv", "Living room", "Aurel Player", running)}]")
        val at = ask { device("s3") }!!.playing!!.positionMs
        assertTrue("$at", at in 604_000..609_000)
        ask { device("s3") }
        assertEquals("the clock is asked once", 1, server.asked.count { it.path == "/GetUtcTime" })
    }

    @Test fun anOlderAurelServerCountsAllAppsOfALinkAsOneDevice() {
        val key = "k".repeat(32)
        client.use(Session("${server.url}/k/$key", "Home", user, "Ram", AurelLink.PLACEHOLDER_TOKEN, "server"))
        server.on("GET /k/$key/Sessions", "[" + listOf(session("s1", "aurel-web-kkkkkkkkkk", "Aurel Web (Ram)", "Aurel Web"), session("s2", "tv", "Living room", "Jellyfin Android TV")).joinToString(",") + "]")
        assertEquals(listOf("Living room"), ask { devices() }.map { it.name })
        server.on("GET /aurel/hello", """{"Service":"Aurel Server","Id":"server","Version":"5.3.0"}""")
        assertTrue(ask { appsShareOneDevice() })
        server.on("GET /aurel/hello", """{"Service":"Aurel Server","Id":"server","Version":"5.3.01","Devices":true}""")
        assertFalse(ask { appsShareOneDevice() })
    }

    @Test fun aSeriesStandsForWhatIsLeftOfIt() {
        val series = UUID(3, 1)
        fun part(i: Int, seen: Boolean) = FakeServer.item(UUID(4, i.toLong()), "Part $i", "Episode", """"UserData":{"PlaybackPositionTicks":0,"PlayCount":0,"IsFavorite":false,"Played":$seen,"Key":"k","ItemId":"${UUID(4, i.toLong())}"}""")
        val whole = Item(series, "Dailydweebs", ItemKind.SERIES)
        server.on("GET /Shows/$series/Episodes", FakeServer.list(part(1, true), part(2, false), part(3, false)))
        assertEquals(listOf("Part 2", "Part 3"), ask { unfold(whole) }.map { it.name })
        server.on("GET /Shows/$series/Episodes", FakeServer.list(part(1, true), part(2, true)))
        assertEquals("seen to the end, it starts again", listOf("Part 1", "Part 2"), ask { unfold(whole) }.map { it.name })
        assertEquals(listOf(film), ask { unfold(Item(film, "Spring", ItemKind.MOVIE)) }.map { it.id })
    }

    private fun stream(index: Int, type: String) = """{"Index":$index,"Type":"$type","Codec":"x","IsInterlaced":false,"IsDefault":false,"IsForced":false,"IsHearingImpaired":false,"IsOriginal":false,
        "IsExternal":false,"IsTextSubtitleStream":false,"SupportsExternalStream":false,"VideoRange":"Unknown","VideoRangeType":"Unknown","AudioSpatialFormat":"None"}"""

    @Test fun aTitleGoesToAnotherDeviceWithItsPlaceAndTracks() {
        server.on("POST /Sessions/s3/Playing").on("POST /Sessions/s3/Playing/Seek").on("POST /Sessions/s3/Command").on("POST /Sessions/s3/Command/MoveUp")
        ask { send("s3", Order.Play(listOf(film, next), first = 1, positionMs = 90_000, picks = Picks("b", 2, Picks.NO_SUBTITLE))) }
        val play = server.last("/Sessions/s3/Playing")
        assertEquals("PlayNow", play.one("playcommand"))
        // What comes before the first title stays behind.
        assertEquals(listOf(next.toString().replace("-", "")), play.query.getValue("itemids").map { it.replace("-", "") })
        assertEquals("900000000", play.one("startpositionticks"))
        assertEquals("b", play.one("mediasourceid"))
        assertEquals("2", play.one("audiostreamindex"))
        assertEquals("-1", play.one("subtitlestreamindex"))
        ask { send("s3", Order.Seek(5_000)) }
        assertEquals("50000000", server.last("/Sessions/s3/Playing/Seek").one("seekpositionticks"))
        ask { send("s3", Order.Volume(130)) }
        val volume = server.last("/Sessions/s3/Command").body
        assertTrue(volume, "\"SetVolume\"" in volume && "\"Volume\":\"100\"" in volume)
        ask { send("s3", Order.Key(RemoteKey.UP)) }
        assertEquals("POST", server.last("/Sessions/s3/Command/MoveUp").method)
    }

    private fun heard(type: String, data: String): Order? =
        ApiSerializer.decodeSocketMessage("""{"MessageType":"$type","MessageId":"${UUID(5, 5)}","Data":$data}""").order()

    @Test fun whatAnotherDeviceSaysIsUnderstood() {
        val ids = """"ControllingUserId":"$user","ItemIds":["$film","$next"]"""
        assertEquals(Order.Play(listOf(film, next), 1, 90_000, Picks("b", 2, 3)), heard("Play", """{$ids,"StartPositionTicks":900000000,"PlayCommand":"PlayNow","StartIndex":1,"MediaSourceId":"b","AudioStreamIndex":2,"SubtitleStreamIndex":3}"""))
        assertEquals(Order.Play(listOf(film, next)), heard("Play", """{$ids,"PlayCommand":"PlayNow","StartIndex":0}"""))
        assertEquals(Order.Queue(listOf(film, next), end = true), heard("Play", """{$ids,"PlayCommand":"PlayLast"}"""))
        assertNull(heard("Play", """{"ControllingUserId":"$user","ItemIds":[],"PlayCommand":"PlayNow"}"""))
        assertEquals(Order.Toggle, heard("Playstate", """{"Command":"PlayPause"}"""))
        assertEquals(Order.Seek(5_000), heard("Playstate", """{"Command":"Seek","SeekPositionTicks":50000000}"""))
        assertNull(heard("Playstate", """{"Command":"Seek"}"""))
        fun general(name: String, arguments: String = "") = heard("GeneralCommand", """{"Name":"$name","ControllingUserId":"$user","Arguments":{$arguments}}""")
        assertEquals(Order.Volume(55), general("SetVolume", """"Volume":"55""""))
        assertEquals(Order.Audio(2), general("SetAudioStreamIndex", """"index":"2""""))
        assertEquals(Order.Subtitle(3, film, CaptionClock(1200, 1.04)), general("SetSubtitleStreamIndex",
            """"Index":"3","AurelItem":"$film","AurelOffset":"1200","AurelStretch":"1.04""""))
        assertNull(general("SetSubtitleStreamIndex",
            """"Index":"3","AurelItem":"$film","AurelOffset":"1200","AurelStretch":"NaN""""))
        assertEquals(Order.Subtitle(3, shiftMs = -250), general("SetSubtitleStreamIndex", """"Index":"3","AurelShift":"-250""""))
        assertEquals(Order.Subtitle(-1), general("SetSubtitleStreamIndex", """"Index":"-1""""))
        assertEquals(Order.Key(RemoteKey.OK), general("Select"))
        assertEquals(Order.Text("ربيع"), general("SendString", """"String":"ربيع""""))
        assertEquals(Order.Message("Home", "Dinner"), general("DisplayMessage", """"Header":"Home","Text":"Dinner","TimeoutMs":"5000""""))
        assertEquals(Order.Open(film), general("DisplayContent", """"ItemId":"${film.toString().replace("-", "")}","ItemName":"Spring","ItemType":"Movie""""))
        assertNull(general("TakeScreenshot"))
    }

    @Test fun aDeviceIsNamedByWhatItIs() {
        assertEquals(DeviceKind.TV, DeviceKinds.of("Jellyfin Android TV", "MiBox", keys = true))
        assertEquals(DeviceKind.TV, DeviceKinds.of("Aurel Player", "Living room", keys = true))
        assertEquals(DeviceKind.PHONE, DeviceKinds.of("Aurel Player", "Pixel 9", keys = false))
        assertEquals(DeviceKind.TV, DeviceKinds.of("Jellyfin Web", "Samsung Smart TV", keys = true))
        assertEquals(DeviceKind.BROWSER, DeviceKinds.of("Jellyfin Web", "Chrome", keys = true))
        assertEquals(DeviceKind.COMPUTER, DeviceKinds.of("Jellyfin Media Player", "Desk", keys = false))
    }
}
