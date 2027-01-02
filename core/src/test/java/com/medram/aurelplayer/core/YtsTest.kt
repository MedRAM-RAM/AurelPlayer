package com.medram.aurelplayer.core

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.cast.Screen
import com.medram.aurelplayer.core.cast.Tongue
import com.medram.aurelplayer.core.cast.feed
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A YtsTor link, answered by its own protocol: nothing a Jellyfin server has is ever asked of it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class YtsTest {
    private val server = FakeServer()
    private val client = JellyfinClient(ApplicationProvider.getApplicationContext(), "Aurel Player", "test")
    private val key = "a".repeat(32)
    private val base = "/yts/k/$key"
    private val film = "0123456789abcdef0123456789abcdef"
    private val link = "${server.url}$base"

    private val hello = """{"Service":"YtsTor","Id":"server1","ServerName":"Phone","Version":"1.1.03","Devices":true,"Api":4}"""
    private fun library(position: Long) = """{"nodes":[
        {"id":"${"1".repeat(32)}","kind":"folder","name":"Movies","added":0},
        {"id":"${"2".repeat(32)}","kind":"folder","name":"Shows","added":0},
        {"id":"$film","kind":"movie","name":"Film","added":5,"parent":"${"1".repeat(32)}","year":2020,"imdb":"tt1","pictured":true,"genres":["Drama"],
         "position":$position,"last":9,
         "media":{"name":"Film.mkv","size":1000,"ms":3600000,"tracks":[{"k":"Video","c":"h264","w":1920,"h":1080},{"k":"Audio","c":"aac","l":"eng","n":2}],
                  "subs":[{"format":"srt","language":"ara"}]}}]}"""

    init {
        server.on("GET /yts/aurel/hello", hello).on("GET $base/aurel/hello", hello)
            .on("GET $base/v1/me", """{"id":"${"3".repeat(32)}","name":"Sara","admin":false,"hasPassword":true,"serverId":"server1","serverName":"Phone"}""")
            .on("GET $base/v1/library", library(600_000_000))
            .on("GET $base/v1/node/$film", org.json.JSONObject(library(600_000_000)).getJSONArray("nodes").getJSONObject(2).toString())
            .on("POST $base/v1/state/$film")
            .on("POST $base/v1/state/${"4".repeat(32)}")
            .on("POST /yts/v1/signin", """{"key":"$key","serverId":"server1"}""")
    }

    @After fun close() {
        // Nothing of another server's protocol reaches YtsTor.
        // (A typed address is first asked who it is, as any address is.)
        for (ask in server.asked.filter { it.path != "/System/Info/Public" }) assertTrue(ask.path, ask.path.startsWith("/yts/v1/") || ask.path.startsWith("$base/v1/") || ask.path.endsWith("/aurel/hello"))
        server.close()
    }

    @Test fun aLinkSignsInAndTheLibraryIsRead() = runBlocking {
        client.use(client.linkLogin(link))
        assertEquals("Sara", client.session!!.userName)
        assertEquals(listOf("Movies", "Shows"), client.libraries().map { it.name })
        val movie = client.resume().single()
        assertEquals("Film", movie.name)
        assertEquals(60_000L, movie.positionMs)
        assertEquals("$link/v1/picture/$film/primary", movie.posterUrl)
    }

    @Test fun theFilmPlaysFromItsFileAndWhereItStoodIsKept() = runBlocking {
        client.use(client.linkLogin(link))
        val id = client.resume().single().id
        val stream = client.stream(id, PlayerSettings(), forceTranscode = false)
        assertEquals("$link/v1/file/$film", stream.url)
        assertEquals("$link/v1/sub/$film/0.srt", stream.subtitles.single().deliveryUrl)
        client.reportStop(stream, 120_000)
        val sent = org.json.JSONObject(server.last("$base/v1/state/$film").body)
        assertEquals(1_200_000_000L, sent.getLong("position"))
        assertTrue(sent.getBoolean("stopped"))
    }

    @Test fun savedTranscodingIsIgnoredHereAndOnAnotherScreen() = runBlocking {
        client.use(client.linkLogin(link))
        assertEquals(Source.AURELIO, client.session?.source)
        val id = client.resume().single().id
        val saved = PlayerSettings(playbackMode = PlaybackMode.TRANSCODE, maxBitrateMbps = 2)
        assertEquals(PlayMethod.DIRECT_PLAY, client.stream(id, saved, forceTranscode = false).method)
        for (tongue in Tongue.entries) {
            val screen = Screen("test", "Living room", tongue, "127.0.0.1", 8009)
            val feed = client.feed(id, screen, saved, Picks(), 0L, careful = true, burn = false) { Picks() }
            assertEquals(PlayMethod.DIRECT_PLAY, feed.stream.method)
        }
        assertEquals(PlaybackMode.TRANSCODE, saved.playbackMode)
        assertEquals(2, saved.maxBitrateMbps)
    }

    /** The phone reads its library from the storage the film comes from. */
    @Test fun aFilmThatPlaysNeverAsksForTheLibrary() = runBlocking {
        client.use(client.linkLogin(link))
        val stream = client.stream(client.resume().single().id, PlayerSettings(), forceTranscode = false)
        val before = server.asked.count { it.path == "$base/v1/library" }
        assertEquals(1, before)
        client.reportStart(stream, 0, null, null, null)
        repeat(3) { client.reportProgress(stream, 10_000L * it, false) }
        assertEquals(before, server.asked.count { it.path == "$base/v1/library" })
        assertEquals(200_000_000L, org.json.JSONObject(server.last("$base/v1/state/$film").body).getLong("position"))
    }

    @Test fun aTitleAndAShowAreShown() = runBlocking {
        server.on("GET $base/v1/library", """{"nodes":[{"id":"${"1".repeat(32)}","kind":"folder","name":"Movies","added":0},
            {"id":"${"2".repeat(32)}","kind":"folder","name":"Shows","added":0},
            {"id":"${"4".repeat(32)}","kind":"series","name":"Show","added":1,"parent":"${"2".repeat(32)}","cast":["Ann"],"directors":[],"genres":[]},
            {"id":"${"5".repeat(32)}","kind":"season","name":"Season 1","added":1,"season":1,"parent":"${"4".repeat(32)}","series":"${"4".repeat(32)}"},
            {"id":"${"6".repeat(32)}","kind":"episode","name":"One","added":1,"season":1,"episode":1,"parent":"${"5".repeat(32)}","series":"${"4".repeat(32)}","media":{"name":"a.mkv","size":1,"subs":[]}}]}""")
        client.use(client.linkLogin(link))
        fun id(c: Char) = UUID.fromString("$c".repeat(8) + "-" + "$c".repeat(4) + "-" + "$c".repeat(4) + "-" + "$c".repeat(4) + "-" + "$c".repeat(12))
        assertEquals("Show", client.item(id('4')).name)
        assertEquals(listOf("Season 1"), client.seasons(id('4')).map { it.name })
        assertEquals(listOf("One"), client.episodes(id('4'), id('5')).map { it.name })
        client.setPlayed(id('4'), true)
        assertTrue(org.json.JSONObject(server.last("$base/v1/state/${"4".repeat(32)}").body).getBoolean("played"))
    }

    @Test fun aNameAndPasswordSignInToAServerFoundByItsAddress() = runBlocking {
        val found = client.probe(server.url)
        assertEquals("${server.url}/yts", found.base)
        val session = client.login(found.base, "Sara", "secret", found.serverId)
        assertEquals(link, session.serverUrl)
        assertTrue(session.isAurelLink)
    }

    @Test fun theOwnerLetsAPlayerInByItsNumber() = runBlocking {
        val found = client.probe(server.url)
        assertTrue("a YtsTor from before has no numbers", !client.quickConnectEnabled(found))
        server.on("GET /yts/aurel/hello", hello.replace("\"Api\"", "\"Protocol\":2,\"Api\""))
            .on("POST /yts/v1/pair", """{"code":"482913","secret":"s1"}""").on("GET /yts/v1/pair/s1", """{"approved":false}""")
        assertTrue(client.quickConnectEnabled(found))
        val (code, secret) = client.quickConnectStart()
        assertEquals("482913", code)
        assertTrue(org.json.JSONObject(server.last("/yts/v1/pair").body).getString("device").isNotBlank())
        assertTrue(!client.quickConnectDone(secret))
        server.on("GET /yts/v1/pair/s1", """{"approved":true,"key":"$key","serverId":"server1"}""")
        assertTrue(client.quickConnectDone(secret))
        val session = client.quickConnectLogin(found, secret)
        assertEquals(link, session.serverUrl)
        assertEquals("Sara", session.userName)
    }

    @Test fun partsToSkipChaptersAndSeekPicturesComeFromThePhone() = runBlocking {
        val node = org.json.JSONObject(library(0)).getJSONArray("nodes").getJSONObject(2)
            .put("segments", org.json.JSONArray("""[{"type":"Intro","start":30000,"end":90000}]"""))
            .put("chapters", org.json.JSONArray("""[{"name":"Credits","ms":3500000}]"""))
            .put("trickplay", org.json.JSONObject("""{"width":320,"height":180,"tileW":10,"tileH":10,"count":360,"interval":10000}"""))
        server.on("GET $base/v1/node/$film", node.toString())
        client.use(client.linkLogin(link))
        val stream = client.stream(client.resume().single().id, PlayerSettings(), forceTranscode = false)
        assertEquals(listOf(Segment(SegmentType.INTRO, 30_000, 90_000), Segment(SegmentType.OUTRO, 3_500_000, 3_600_000)), stream.segments)
        assertEquals(360, stream.trickplay!!.count)
        assertEquals("$link/v1/trickplay/$film/2", client.preview(stream, 2))
    }

    @Test fun subtitlesAreSearchedAndAddedOnThePhone() = runBlocking {
        server.on("GET $base/v1/subsearch/$film/ara", """{"subtitles":[{"id":"abc","name":"SubDL 1","provider":"SubDL","language":"ara"}]}""")
            .on("POST $base/v1/subadd/$film")
        client.use(client.linkLogin(link))
        val id = client.resume().single().id
        val found = client.searchSubtitles(id, "ara").single()
        assertEquals("SubDL", found.provider)
        client.downloadSubtitle(id, found.id)
        assertEquals("abc", org.json.JSONObject(server.last("$base/v1/subadd/$film").body).getString("id"))
    }

    @Test fun onlyAddressesOfALinkAreRewritten() {
        val other = "http://h:8096/Videos/$film/stream?static=true"
        assertEquals(other, Yts.media(other))
        assertEquals("$link/v1/file/$film", Yts.media("$link/Items/${UUID(1, 2)}/Download".replace(UUID(1, 2).toString(), film)))
        assertEquals("$link/v1/sub/$film/1.vtt", Yts.media("$link/Videos/$film/$film/Subtitles/101/0/Stream.vtt"))
    }
}
