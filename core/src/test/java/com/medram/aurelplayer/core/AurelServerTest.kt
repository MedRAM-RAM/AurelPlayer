package com.medram.aurelplayer.core

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** What Aurel Server is asked beside Jellyfin, and how its answers are read. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AurelServerTest {
    private val server = FakeServer()
    private val user = UUID(0, 1)
    private val client = JellyfinClient(ApplicationProvider.getApplicationContext(), "Aurel Player", "test")
    private val aurel = AurelServer(client, Addresses.port(server.url, 0))
    private val key = "k".repeat(32)

    @After fun close() = server.close()

    private fun account() = client.use(Session(server.url, "Home", user, "Ram", "secret", "server"))

    private fun link() = client.use(Session("${server.url}/k/$key", "Home", user, "Ram", AurelLink.PLACEHOLDER_TOKEN, "server"))

    private fun hello(more: String = "\"Api\":2", id: String = "server") = server.on("GET /aurel/hello", """{"Service":"Aurel Server","Name":"Home","Id":"$id","Version":"5.3.02",$more}""")

    private fun info(request: Boolean = true, manage: Boolean = false, path: String = "/aurel/api/info") =
        server.on("GET $path", """{"userId":"$user","userName":"Ram","version":"5.3.02","api":2,"request":$request,"manage":$manage}""")

    private fun <T> ask(block: suspend AurelServer.() -> T): T = runBlocking { aurel.block() }

    private fun refusal(block: suspend AurelServer.() -> Unit): Refusal? = try {
        ask(block)
        null
    } catch (e: Refused) {
        e.why
    }

    @Test fun anAccountShowsItsTokenOnlyToItsOwnServersGateway() {
        account()
        hello()
        info(manage = true)
        ask { look() }
        assertEquals(Host.Aurel("5.3.02", asks = true, rules = true), aurel.host.value)
        assertNull("the question who it is carries no token", server.last("/aurel/hello").auth)
        assertTrue(server.last("/aurel/api/info").auth!!.contains("secret"))
    }

    @Test fun onlyWhoRulesANewServerPicksCopiesByHand() {
        account()
        hello("\"Api\":4")
        info(manage = true)
        ask { look() }
        assertTrue((aurel.host.value as Host.Aurel).picks)
        info(manage = false)
        ask { look() }
        assertFalse((aurel.host.value as Host.Aurel).picks)
    }

    @Test fun aPersonOfTheirOwnGetsALinkOnTheSameGateway() {
        account()
        hello()
        server.on("GET /aurel/api/info", """{"userId":"$user","userName":"Ram","version":"5.4.01","api":3,"request":true,"manage":false,"people":true,"guest":false}""")
        server.on("POST /aurel/api/person", """{"key":"$key","user":"Salma","port":8097}""")
        ask { look() }
        assertEquals(Host.Aurel("5.4.01", asks = true, rules = false, people = true), aurel.host.value)
        assertEquals("${server.url}/k/$key", ask { person("Salma") })
        assertEquals("Salma", JSONObject(server.last("/aurel/api/person").body).getString("name"))
    }

    @Test fun aGatewayOfAnotherServerIsShownNothing() {
        account()
        hello(id = "neighbour")
        info()
        server.on("GET /System/Info/Public", """{"Id":"server","ServerName":"Home"}""")
        ask { look() }
        assertEquals(Host.Jellyfin, aurel.host.value)
        assertTrue(server.asked.none { it.path.startsWith("/aurel/api") })
        assertTrue(server.asked.none { it.auth?.contains("secret") == true })
    }

    @Test fun behindAnEncryptedAddressNoGatewayIsLookedFor() {
        client.use(Session("https://127.0.0.1:1", "Home", user, "Ram", "secret", "server"))
        hello()
        ask { look() }
        assertEquals(Host.Jellyfin, aurel.host.value)
        assertTrue(server.asked.isEmpty())
    }

    @Test fun anOlderAurelServerIsToldApart() {
        account()
        hello(more = "\"Devices\":true")
        ask { look() }
        assertEquals(Host.Old("5.3.02"), aurel.host.value)
    }

    @Test fun whatWasKnownStaysWhileTheServerIsAwayAndGoesWithTheAccount() {
        account()
        hello()
        info(request = false)
        ask { look() }
        val known = Host.Aurel("5.3.02", asks = false, rules = false)
        assertEquals(known, aurel.host.value)
        server.close()
        ask { look() }
        assertEquals(known, aurel.host.value)
        client.use(null)
        ask { look() }
        assertEquals(Host.Unknown, aurel.host.value)
    }

    @Test fun aLinkIsAskedThroughItsOwnAddress() {
        link()
        hello()
        info(path = "/k/$key/aurel/api/info")
        server.on("GET /k/$key/aurel/api/downloads", """{"items":[],"unavailable":["sonarr"]}""")
        ask { look() }
        assertEquals(Host.Aurel("5.3.02", asks = true, rules = false), aurel.host.value)
        assertEquals(Arrivals(whole = false), ask { arrivals() })
        assertTrue(server.last("/k/$key/aurel/api/downloads").auth!!.contains(AurelLink.PLACEHOLDER_TOKEN))
    }

    @Test fun aSilentGatewayBesideAJellyfinDoesNotMeanThatTheServerIsAway() {
        account()
        val elsewhere = AurelServer(client, 1)
        try {
            runBlocking { elsewhere.arrivals() }
            fail("nobody listens there")
        } catch (_: java.io.IOException) {
        }
        assertTrue(client.online.value)
    }

    @Test fun listsComeInPages() {
        account()
        server.on(
            "GET /aurel/api/discover",
            """{"items":[{"imdb":"tt0111161","type":"movie","name":"Spring","poster":"https://pictures.test/p.jpg","background":"","year":"1994","rating":"9.3","genres":["Drama"],
                "description":"A story.","state":"available"},{"imdb":"","type":"movie","name":"Nobody"}],"next":100}""",
        )
        val page = ask { discover(series = false, Catalog.RATED, "Sci-Fi & more", from = 50) }
        val q = server.last("/aurel/api/discover")
        assertEquals(listOf("movie", "imdbRating", "Sci-Fi & more", "50", "1"), listOf("type", "list", "genre", "skip", "page").map(q::one))
        assertEquals(100, page.next)
        assertEquals(Wish("tt0111161", false, "Spring", "1994", 9.3f, listOf("Drama"), "A story.", "https://pictures.test/p.jpg", null, Standing.HERE), page.items.single())
        ask { discover(series = true, Catalog.POPULAR) }
        assertNull(server.last("/aurel/api/discover").query["skip"])
    }

    @Test fun aSearchMixesFilmsAndSeriesByRankAndLivesWithHalfAnAnswer() {
        account()
        fun items(vararg names: String) = names.joinToString(",", """{"items":[""", "]}") { """{"imdb":"tt00000$it","type":"${if (it.startsWith("f")) "movie" else "series"}","name":"$it"}""" }
        server.reply("GET /aurel/api/discover") { q -> FakeServer.Reply(200, (if (q.one("type") == "movie") items("f1", "f2", "f3") else items("s1")).toByteArray()) }
        assertEquals(listOf("f1", "s1", "f2", "f3"), ask { find("spring") }.map { it.name })
        assertEquals("spring", server.last("/aurel/api/discover").one("search"))
        server.reply("GET /aurel/api/discover") { q -> if (q.one("type") == "movie") FakeServer.Reply(502, """{"reason":"no_internet"}""".toByteArray()) else FakeServer.Reply(200, items("s1").toByteArray()) }
        assertEquals(listOf("s1"), ask { find("spring") }.map { it.name })
        server.reply("GET /aurel/api/discover") { FakeServer.Reply(502, """{"reason":"no_internet"}""".toByteArray()) }
        assertEquals(Refusal.NO_INTERNET, refusal { find("spring") })
    }

    @Test fun aTitleTellsAllThatIsKnownOfIt() {
        account()
        val item = "0123456789abcdef0123456789abcdef"
        server.on(
            "GET /aurel/api/title",
            """{"imdb":"tt0903747","type":"series","state":"wanted","added":true,"name":"Rooftops","year":"2008–2013","description":"","rating":"9.5","minutes":47,"certification":"TV-MA",
                "genres":["Crime"],"cast":["Ada","Bo"],"directors":[],"trailer":"XZ8daibM3AE","poster":"","background":"","logo":"","status":"ended","item":"$item","next":"2026-12-28T02:00:00Z",
                "seasons":[{"number":1,"total":7,"aired":7,"have":7,"wanted":true,"year":"2008"},{"number":2,"total":13,"aired":5,"have":2,"wanted":true,"year":"2009"},{"number":3,"total":0,"aired":0,"have":0,"wanted":false,"year":""}]}""",
        )
        val d = ask { title("tt0903747", series = true) }
        assertEquals("series" to "tt0903747", server.last("/aurel/api/title").let { it.one("type") to it.one("imdb") })
        assertEquals(Standing.WANTED, d.wish.standing)
        assertEquals("01234567-89ab-cdef-0123-456789abcdef", d.item.toString())
        assertEquals(java.time.Instant.parse("2026-12-28T02:00:00Z").toEpochMilli(), d.next)
        assertTrue(d.ended && d.added)
        assertEquals(listOf(true, false, false), d.seasons.map { it.here })
        assertEquals("XZ8daibM3AE", d.trailer)
        assertNull(d.logoUrl)
    }

    @Test fun aFilmKnowsWhenItComesHome() {
        account()
        server.on("GET /aurel/api/title", """{"imdb":"tt1","type":"movie","name":"Tomorrow","state":"none","trailer":"no trailer here!","ready":false,"cinema":"2026-12-01","home":"2027-01-05","item":""}""")
        val d = ask { title("tt1", series = false) }
        assertFalse(d.ready)
        assertEquals(LocalDate.of(2027, 1, 5).toEpochDay(), d.home)
        assertNull(d.item)
        assertNull("only an id leads to a trailer", d.trailer)
    }

    @Test fun aRequestNamesWhatIsWantedOfASeries() {
        account()
        server.on("POST /aurel/api/request", """{"ok":true,"id":4,"state":"wanted"}""")
        fun sent() = JSONObject(server.last("/aurel/api/request").body)
        ask { ask(Wish("tt1", series = false, name = "Spring", year = "2020")) }
        assertEquals(setOf("imdb", "type", "name", "year"), sent().keys().asSequence().toSet())
        ask { ask(Wish("tt2", series = true, name = "Rooftops"), Part.LATEST) }
        assertEquals("latest", sent().getString("what"))
        ask { ask(Wish("tt2", series = true, name = "Rooftops"), seasons = listOf(2, 4)) }
        assertEquals("[2,4]", sent().getJSONArray("seasons").toString())
        assertFalse(sent().has("what"))
    }

    @Test fun aRefusalSaysWhy() {
        account()
        server.reply("POST /aurel/api/request") { FakeServer.Reply(403, """{"error":"This person may not ask for titles.","reason":"not_allowed"}""".toByteArray()) }
        assertEquals(Refusal.NOT_ALLOWED, refusal { ask(Wish("tt1", false, "Spring")) })
        assertEquals("an answer without a reason", Refusal.FAILED, refusal { takeBack("tt1") })
    }

    @Test fun whatIsOnItsWay() {
        account()
        server.on(
            "GET /aurel/api/downloads",
            """{"items":[
                {"id":7,"service":"radarr","type":"movie","imdb":"tt1","title":"Spring","sub":"2020","season":0,"episodes":[],"poster":"https://pictures.test/p.jpg","progress":42.5,"size":2000,"left":1150,
                 "status":"downloading","state":"downloading","timeleft":"00:12:34","warning":false},
                {"id":8,"service":"sonarr","type":"series","imdb":"tt2","title":"Rooftops","sub":"S01E02 The \"door\"","season":1,"episodes":[2],"poster":"","progress":0,"size":0,"left":0,"status":"queued","state":"downloading","timeleft":"","warning":false},
                {"id":9,"service":"sonarr","type":"series","imdb":"tt2","title":"Rooftops","sub":"S02E01-E10","season":2,"episodes":[1,2],"poster":"","progress":100,"size":10,"left":0,"status":"completed","state":"importPending","timeleft":"1.02:00:00","warning":true}
            ],"unavailable":[]}""",
        )
        val all = ask { arrivals() }
        assertTrue(all.whole)
        assertEquals(listOf(Stage.MOVING, Stage.WAITING, Stage.STUCK), all.items.map { it.stage })
        assertEquals(0.425f, all.items[0].progress, 0.0001f)
        assertEquals((12 * 60 + 34) * 1000L, all.items[0].leftMs)
        assertEquals("2020", all.items[0].year)
        assertEquals("The \"door\"", all.items[1].episode)
        assertNull(all.items[1].leftMs)
        assertNull("a season has no name of an episode", all.items[2].episode)
        assertEquals(26 * 3_600_000L, all.items[2].leftMs)
        server.on("POST /aurel/api/another", """{"ok":true}""")
        ask { another(all.items[1]) }
        assertEquals("""{"service":"sonarr","id":8}""", server.last("/aurel/api/another").body)
    }

    @Test fun theStagesOfADownload() {
        fun stage(status: String, state: String = "downloading", warning: Boolean = false) = WishAnswers.stage(status, state, warning)
        assertEquals(Stage.PAUSED, stage("paused"))
        assertEquals(Stage.SORTING, stage("completed"))
        assertEquals(Stage.SORTING, stage("completed", "importing"))
        assertEquals(Stage.STUCK, stage("completed", "importBlocked"))
        assertEquals(Stage.STUCK, stage("downloading", warning = true))
        assertEquals(Stage.STUCK, stage("downloadClientUnavailable"))
        assertEquals(Stage.WAITING, stage("delay"))
    }

    @Test fun whatIsWaitedFor() {
        account()
        server.on(
            "GET /aurel/api/wanted",
            """{"items":[{"service":"radarr","type":"movie","imdb":"tt1","title":"Tomorrow","year":"2027","poster":"","added":"2026-12-20T10:00:00Z","status":"announced","ready":false,"home":"2027-01-05","cinema":"2026-11-20"},
                {"service":"sonarr","type":"series","imdb":"tt2","title":"Rooftops","year":"2008","poster":"","added":"","status":"continuing","have":3,"aired":10,"next":"2026-12-28T02:00:00Z"}],"unavailable":["radarr"]}""",
        )
        val all = ask { awaited() }
        assertFalse(all.whole)
        assertEquals(LocalDate.of(2027, 1, 5).toEpochDay(), all.items[0].home)
        assertEquals(LocalDate.of(2026, 11, 20).toEpochDay(), all.items[0].cinema)
        assertFalse(all.items[0].ready)
        assertEquals(3 to 10, all.items[1].have to all.items[1].aired)
        assertTrue(all.items[1].next!! > 0)
    }

    @Test fun aReleaseIsPickedByHand() {
        account()
        server.on(
            "GET /aurel/api/releases",
            """{"items":[{"guid":"a","indexerId":3,"site":"Site","title":"Spring.2019.1080p","quality":"WEBDL-1080p","lines":1080,"source":"webdl","size":2000000000,"hours":30,"protocol":"torrent","score":5,
                "languages":["English"],"whole":false,"episodes":[],"fits":false,"why":["Not wanted"],"seeders":12,"leechers":1},{"guid":"n","indexerId":4,"title":"Spring","protocol":"usenet"},{"title":"no id"}]}""",
        )
        server.on("POST /aurel/api/grab", """{"ok":true}""")
        server.on("POST /aurel/api/request", """{"ok":true}""")
        val all = ask { releases("tt1", 2, 5) }
        assertTrue(server.last("/aurel/api/releases").let { it.query.toString() }.let { "tt1" in it && "2" in it && "5" in it })
        assertEquals(listOf("a", "n"), all.map { it.guid })
        assertEquals(Release("a", 3, "Spring.2019.1080p", "Site", "WEBDL-1080p", 1080, "webdl", 2_000_000_000, 30, 12, 1, true, 5, listOf("English"), fits = false, why = listOf("Not wanted")), all[0])
        assertEquals(null to false, all[1].seeders to all[1].torrent)
        ask { grab("tt1", all[0]) }
        assertEquals("""{"imdb":"tt1","guid":"a","indexerId":3}""", server.last("/aurel/api/grab").body)
        ask { ask(Wish("tt1", false, "Spring", "2019"), quiet = true) }
        assertTrue(JSONObject(server.last("/aurel/api/request").body).getBoolean("quiet"))
    }

    @Test fun howTheServerIsDoing() {
        account()
        server.on("GET /aurel/api/status", """{"services":[{"id":"radarr","state":"on"},{"id":"transmission","state":"off"},{"id":"sonarr","state":"starting"}],"version":"5.3.02","free":5000,"total":9000}""")
        server.on("POST /aurel/api/start", """{"ok":true}""")
        val s = ask { status() }
        assertEquals(listOf(Running.ON, Running.OFF, Running.STARTING), s.parts.map { it.running })
        assertEquals(5000L to 9000L, s.free to s.total)
        ask { start("transmission") }
        assertEquals("""{"service":"transmission"}""", server.last("/aurel/api/start").body)
    }

    @Test fun theNumberToSignInWithIsShownToTheOwner() {
        hello()
        server.on("POST /aurel/pair", """{"shown":true}""")
        val found = ServerLocator.Found(server.url, "server", "Home")
        assertTrue(ask { announce(found, "123456") })
        val sent = server.last("/aurel/pair")
        assertEquals("123456", JSONObject(sent.body).getString("code"))
        assertTrue(JSONObject(sent.body).getString("device").isNotEmpty())
        assertTrue(sent.headers["content-type"]!!.startsWith("application/json"))
        assertNull(sent.auth)
        hello(more = "\"Devices\":true")
        assertFalse("an older one does not know the call", ask { announce(found, "123456") })
        hello(id = "neighbour")
        assertFalse(ask { announce(found, "123456") })
        assertEquals(1, server.asked.count { it.path == "/aurel/pair" })
    }

    @Test fun lengthsAndDaysAreRead() {
        assertEquals(1_000L, WishAnswers.length("00:00:01.5000000"))
        assertNull(WishAnswers.length("soon"))
        assertNull(WishAnswers.length(null))
        assertNull(WishAnswers.day("2027-13-40"))
        assertNull(WishAnswers.time("tomorrow"))
    }
}
