package com.medram.aurelplayer.core.cast

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.FakeServer
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.JellyfinClient
import com.medram.aurelplayer.core.Order
import com.medram.aurelplayer.core.Picks
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.SegmentType
import com.medram.aurelplayer.core.Session
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Chromecast and DLNA screens, and the server that has to hear from this device what they play. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CastingTest {
    private val server = FakeServer()
    private val cast = FakeChromecast()
    private val tv = FakeTelevision()
    private val film = UUID(0, 2)
    private val second = UUID(0, 3)
    private val client = JellyfinClient(ApplicationProvider.getApplicationContext(), "Aurel Player", "test")
    private val scope = CoroutineScope(Dispatchers.Default.limitedParallelism(1) + Job())
    private var settings = PlayerSettings()
    private var usual = Picks()
    private val casting = Casting(client, client.networks, scope, { settings }, { usual })
    private val chromecast = Screen("cast:1", "Salon", Tongue.CAST, "127.0.0.1", cast.port, "Chromecast")
    private val television by lazy { runBlocking { Screens(ApplicationProvider.getApplicationContext(), client.networks).renderer(tv.place)!! } }

    @Before fun signIn() {
        client.use(Session(server.url, "Home", UUID(0, 1), "Ram", TOKEN, "server"))
        listOf("", "/Progress", "/Stopped").forEach { server.on("POST /Sessions/Playing$it") }
        title(film, "Spring", direct = true)
        title(second, "Charge", direct = true)
    }

    @After fun close() {
        runBlocking { casting.end() }
        scope.cancel()
        cast.close()
        tv.close()
        server.close()
    }

    /** What the server says of a title. Asked for a sound, a subtitle in the picture or the plainest form, it makes one. */
    private fun title(id: UUID, name: String, direct: Boolean) {
        server.on("GET /Items/$id", FakeServer.item(id, name, more = "\"RunTimeTicks\":60000000000,\"ProductionYear\":2019"))
        server.reply("POST /Items/$id/PlaybackInfo") { ask ->
            val plain = "\"EnableDirectPlay\":true" in ask.body && direct && "\"AudioStreamIndex\":2" !in ask.body && "\"Method\":\"Encode\"" !in ask.body
            val http = "\"Protocol\":\"http\"" in ask.body
            val made = if (http) "/videos/$id/stream.ts?MediaSourceId=a&api_key=$TOKEN" else "/videos/$id/master.m3u8?MediaSourceId=a&api_key=$TOKEN&SegmentContainer=ts"
            FakeServer.Reply(
                200,
                """{"MediaSources":[{"Id":"a","Name":"a","Protocol":"File","Type":"Default","Container":"mkv","IsRemote":false,"ETag":"e","RunTimeTicks":60000000000,"ReadAtNativeFramerate":false,"IgnoreDts":false,"IgnoreIndex":false,
                "GenPtsInput":false,"SupportsTranscoding":true,"SupportsDirectStream":$plain,"SupportsDirectPlay":$plain,"IsInfiniteStream":false,"RequiresOpening":false,"RequiresClosing":false,"RequiresLooping":false,"SupportsProbing":true,
                "HasSegments":false,"UseMostCompatibleTranscodingProfile":false,"TranscodingSubProtocol":"${if (http) "http" else "hls"}","DefaultAudioStreamIndex":${if ("\"AudioStreamIndex\":2" in ask.body) 2 else 1},"TranscodingUrl":"$made",
                "MediaStreams":[${stream(0, "Video", "hevc")},${stream(1, "Audio", "aac", "eng")},${stream(2, "Audio", "ac3", "ara")},${stream(3, "Subtitle", "subrip", "ara")},${stream(4, "Subtitle", "pgssub", "eng")}]}],"PlaySessionId":"s"}""".toByteArray(),
                mapOf("Content-Type" to "application/json"),
            )
        }
    }

    private fun stream(index: Int, type: String, codec: String, language: String = "und") = """{"Codec":"$codec","Language":"$language","Type":"$type","Index":$index,"IsInterlaced":false,"IsDefault":false,"IsForced":false,"IsHearingImpaired":false,"IsOriginal":false,
        "IsExternal":false,"IsTextSubtitleStream":${codec == "subrip"},"SupportsExternalStream":true,"VideoRange":"Unknown","VideoRangeType":"Unknown","AudioSpatialFormat":"None"}"""

    private fun item(id: UUID, at: Long = 0) = Item(id, "Spring", ItemKind.MOVIE, runtimeMs = 6_000_000, positionMs = at)

    private fun play(screen: Screen, vararg ids: UUID, at: Long? = 0, picks: Picks = Picks()) = runBlocking { casting.play(screen, item(ids.first()), Order.Play(ids.toList(), positionMs = at, picks = picks)) }

    private fun send(order: Order) = runBlocking { casting.send(order) }

    private fun until(what: String, limitMs: Long = 20_000, done: () -> Boolean) {
        val end = System.currentTimeMillis() + limitMs
        while (!done()) {
            check(System.currentTimeMillis() < end) { "Never came to pass: $what" }
            Thread.sleep(20)
        }
    }

    private val playing get() = casting.now.value?.device?.playing
    private fun told(path: String) = server.asked.filter { it.path == "/Sessions/Playing$path" }

    @Test fun aMessageComesOutAsItWentIn() {
        val long = CastMessage("sender-0", "receiver-0", "urn:x-cast:com.google.cast.media", "ربيع".repeat(400))
        assertEquals(long, CastMessage.decode(long.encode()))
        assertThrows(IOException::class.java) { CastMessage.decode(long.encode().copyOf(300)) }
        assertThrows(IOException::class.java) { CastMessage.decode(byteArrayOf(0x32, -1, -1, -1, -1, -1, -1, -1, -1, 0x7f)) }
    }

    @Test fun aChromecastPlaysAndTheServerHearsOfIt() {
        play(chromecast, film, at = 90_000)
        val load = cast.last("LOAD")
        val media = load.getJSONObject("media")
        assertEquals(90.0, load.getDouble("currentTime"), 0.0)
        // The file itself, with what the screen needs to be let in, and its subtitle beside it.
        assertTrue(media.getString("contentId"), media.getString("contentId").startsWith("${server.url}/Videos/$film/stream.mkv?") && media.getString("contentId").endsWith("&ApiKey=$TOKEN"))
        assertEquals("Spring", media.getJSONObject("metadata").getString("title"))
        val lines = media.getJSONArray("tracks")
        assertEquals("a picture cannot be drawn there", 1, lines.length())
        assertTrue(lines.getJSONObject(0).getString("trackContentId").contains("/Videos/$film/a/Subtitles/3/0/Stream.vtt?ApiKey="))
        assertEquals(0, load.getJSONArray("activeTrackIds").length())
        assertEquals("900000000", Regex("\"PositionTicks\":(\\d+)").find(told("").single().body)!!.groupValues[1])
        assertEquals(40, playing!!.volume)
        assertFalse(playing!!.paused)
        assertEquals(90_000, playing!!.positionMs)

        send(Order.Pause)
        until("it rests") { playing!!.paused }
        send(Order.Seek(3_000_000))
        until("it went there") { playing!!.positionMs == 3_000_000L }
        send(Order.Volume(70))
        assertEquals(0.7, cast.last("SET_VOLUME").getJSONObject("volume").getDouble("level"), 0.001)
        // Another subtitle needs no new start.
        send(Order.Subtitle(3))
        assertEquals(4, cast.last("EDIT_TRACKS_INFO").getJSONArray("activeTrackIds").getInt(0))
        until("it shows") { playing!!.subtitle == 3 }
        assertEquals(1, cast.types().count { it == "LOAD" })

        send(Order.Stop)
        assertNull(casting.now.value)
        assertEquals("STOP", cast.types().last())
        assertEquals("30000000000", Regex("\"PositionTicks\":(\\d+)").find(told("/Stopped").single().body)!!.groupValues[1])
    }

    @Test fun anotherSoundAndADrawnSubtitleAreMadeByTheServer() {
        play(chromecast, film)
        cast.at = 60.0
        until("it is a minute in") { playing!!.positionMs == 60_000L }
        send(Order.Audio(2))
        val media = cast.last("LOAD").getJSONObject("media")
        assertTrue(media.getString("contentId"), "/master.m3u8" in media.getString("contentId"))
        assertEquals("the token is there once", 1, Regex(TOKEN).findAll(media.getString("contentId")).count())
        assertEquals("mpeg2_ts", media.getString("hlsVideoSegmentFormat"))
        assertEquals(60.0, cast.last("LOAD").getDouble("currentTime"), 0.0)
        assertEquals(2, playing!!.audio)
        send(Order.Subtitle(4))
        assertEquals(4, playing!!.subtitle)
        assertTrue(playing!!.burned)
        assertTrue("\"Method\":\"Encode\"" in server.last("/Items/$film/PlaybackInfo").body)
        assertFalse(cast.last("LOAD").getJSONObject("media").has("tracks"))
    }

    @Test fun oneTitleFollowsTheOther() {
        play(chromecast, film, second)
        cast.end("FINISHED")
        until("the next one plays") { cast.title == 2 && playing?.item?.name == "Charge" }
        assertTrue("seen to its end", "\"PositionTicks\":60000000000" in told("/Stopped").first().body)
        send(Order.Previous)
        until("back again") { cast.title == 3 }
        assertEquals("Spring", playing!!.item.name)
        settings = settings.copy(autoNextEpisode = false)
        cast.end("FINISHED")
        until("it is over") { casting.now.value == null }
        assertEquals(3, cast.title)
    }

    @Test fun anIntroIsPassedOver() {
        server.on("GET /MediaSegments/$film", """{"Items":[{"Id":"${UUID(7, 7)}","ItemId":"$film","Type":"Intro","StartTicks":600000000,"EndTicks":1200000000}],"TotalRecordCount":1,"StartIndex":0}""")
        play(chromecast, film, at = 70_000)
        until("the remote knows") { playing?.segment?.type == SegmentType.INTRO }
        send(Order.Seek(playing!!.segment!!.endMs))
        until("it is over") { playing!!.positionMs == 120_000L && playing!!.segment == null }
        settings = settings.copy(autoSkipSegments = true)
        send(Order.Seek(80_000))
        until("by itself") { cast.last("SEEK").getDouble("currentTime") == 120.0 && playing!!.positionMs == 120_000L }
    }

    @Test fun whatTheScreenTurnsDownIsMadeForIt() {
        cast.refuses = 1
        play(chromecast, film)
        val asked = server.asked.filter { it.path.endsWith("/PlaybackInfo") }
        assertTrue("\"EnableDirectPlay\":true" in asked.first().body)
        assertTrue("\"EnableDirectPlay\":false" in asked.last().body && "\"AllowVideoStreamCopy\":false" in asked.last().body)
        assertTrue("/master.m3u8" in cast.last("LOAD").getJSONObject("media").getString("contentId"))
        runBlocking { casting.end() }
        cast.refuses = 2
        assertThrows(CannotShow::class.java) { play(chromecast, film) }
        until("nothing is left of it") { casting.now.value == null }
    }

    @Test fun aLineThatWasCutIsPickedUp() {
        play(chromecast, film)
        cast.lines.forEach { it.close() }
        cast.at = 300.0
        until("it knows again where the film is") { playing?.positionMs == 300_000L }
        assertEquals(1, cast.title)
        // Somebody else takes the screen, which is then none of ours to close.
        cast.end("INTERRUPTED")
        until("it let go") { casting.now.value == null }
        assertFalse("STOP" in cast.types())
    }

    @Test fun aScreenThatIsAwayIsAnError() {
        cast.close()
        assertThrows(IOException::class.java) { play(chromecast, film) }
        until("nothing is left of it") { casting.now.value == null }
        assertTrue(told("").isEmpty())
    }

    @Test fun aTelevisionSaysWhatItIs() {
        assertEquals("Salon & TV", television.name)
        assertEquals("dlna:uuid:7", television.id)
        assertEquals("${tv.server.url}/transport", television.renderer!!.transport)
        assertEquals("mp4,m4v,mov,mkv", Dlna.containers(television.renderer!!.sinks))
        assertEquals("http://10.0.0.5:80/d.xml", Screens.location("HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=1800\r\nLocation: http://10.0.0.5:80/d.xml\r\n"))
        // An order never goes to another address than the one that was found.
        val elsewhere = """<root><device><UDN>uuid:1</UDN><friendlyName>x</friendlyName><serviceList><service><serviceType>${Screens.TRANSPORT}</serviceType><controlURL>http://10.0.0.9/x</controlURL></service></serviceList></device></root>"""
        assertNull(Screens.describe(elsewhere, "http://10.0.0.5/d.xml"))
    }

    @Test fun aTelevisionPlaysAFileWithItsSubtitle() {
        usual = Picks(subtitle = 3)
        play(television, film, at = 125_000)
        val sent = tv.last("SetAVTransportURI")
        assertTrue(sent["CurrentURI"]!!, sent["CurrentURI"]!!.startsWith("${server.url}/Videos/$film/stream.mkv?"))
        val about = sent["CurrentURIMetaData"]!!
        assertTrue(about, "http-get:*:video/x-mkv:DLNA.ORG_OP=01" in about && "<dc:title>Spring · 2019</dc:title>" in about && "/Videos/$film/a/Subtitles/3/0/Stream.srt" in about)
        assertEquals("0:02:05", tv.last("Seek")["Target"])
        assertEquals(30, playing!!.volume)
        tv.at = "0:10:00"
        until("it goes on") { playing!!.positionMs == 600_000L }
        send(Order.Seek(3_600_000))
        assertEquals("1:00:00", tv.last("Seek")["Target"])
        send(Order.Volume(25))
        assertEquals("25", tv.last("SetVolume")["DesiredVolume"])
        send(Order.Pause)
        until("it rests") { playing!!.paused }
        // Drawn into the picture the film is made on the way, and starts at nought wherever that is.
        send(Order.Burn(true))
        assertEquals(2, tv.count("SetAVTransportURI"))
        assertTrue(tv.address, "/videos/$film/stream.ts?" in tv.address && "StartTimeTicks=36000000000" in tv.address)
        assertTrue(playing!!.burned)
        assertEquals(3_600_000, playing!!.positionMs)
        tv.at = "0:00:30"
        until("its own time counts from there") { playing!!.positionMs == 3_630_000L }
        send(Order.Seek(60_000))
        assertTrue(tv.address, "StartTimeTicks=600000000" in tv.address)
    }

    @Test fun aTelevisionThatCannotGetsAnother() {
        tv.refuses = 1
        play(television, film)
        assertEquals(2, tv.count("SetAVTransportURI"))
        assertTrue(tv.address, "/videos/$film/stream.ts?" in tv.address)
        // Stopped with its own remote, far from the end.
        tv.at = "0:01:00"
        until("a minute in") { playing!!.positionMs == 60_000L }
        tv.state = "STOPPED"
        until("it let go") { casting.now.value == null }
        assertTrue("\"PositionTicks\":600000000" in told("/Stopped").last().body)
    }

    @Test fun aTelevisionComesToTheEnd() {
        play(television, film, second)
        tv.at = "1:39:50"
        until("near the end") { playing!!.positionMs == 5_990_000L }
        tv.state = "NO_MEDIA_PRESENT"
        until("the next one plays") { playing?.item?.name == "Charge" && casting.now.value?.opening == false }
        assertTrue("\"PositionTicks\":60000000000" in told("/Stopped").first().body)
    }

    @Test fun whatScreensAreTold() {
        fun codecs(model: String, careful: Boolean = false) = profile(chromecast.copy(model = model), careful, burn = false, limit = 0).transcodingProfiles.single().let { it.videoCodec to it.container }
        assertEquals("h264" to "ts", codecs("Chromecast"))
        assertEquals("h264,hevc" to "mp4", codecs("BRAVIA 4K VH2"))
        assertEquals("h264" to "ts", codecs("BRAVIA 4K VH2", careful = true))
        assertEquals(5_000_000, profile(chromecast, careful = false, burn = false, limit = 5_000_000).maxStreamingBitrate)
    }

    private companion object { const val TOKEN = "secret-token" }
}
