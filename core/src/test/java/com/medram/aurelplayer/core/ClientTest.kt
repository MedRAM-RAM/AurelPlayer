package com.medram.aurelplayer.core

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.FakeServer.Companion.item
import com.medram.aurelplayer.core.FakeServer.Companion.list
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** What the app asks a Jellyfin server for, and what it makes of the answers. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ClientTest {
    private val server = FakeServer()
    private val user = UUID(0, 1)
    private val film = UUID(0, 2)
    private val library = UUID(0, 3)
    private val client = JellyfinClient(ApplicationProvider.getApplicationContext(), "Aurel Player", "test")

    @Before fun signIn() = client.use(Session(server.url, "Home", user, "Ram", TOKEN, "server"))

    @After fun close() {
        // A token belongs in the header, never in an address.
        server.asked.forEach { ask ->
            assertFalse(ask.path, ask.query.values.flatten().any { TOKEN in it } || TOKEN in ask.path)
            assertTrue(ask.path, ask.auth.orEmpty().contains(TOKEN))
        }
        server.close()
    }

    private fun <T> ask(block: suspend JellyfinClient.() -> T): T = runBlocking { client.block() }

    @Test fun aPlainLibraryIsListedAsItsFoldersAre() {
        server.on("GET /Items", list(item(film, "Spring")))
        val page = ask { page(Query(library)) }
        assertEquals(listOf("Spring"), page.items.map { it.name })
        val sent = server.last("/Items")
        assertEquals(library.toString().replace("-", ""), sent.one("parentid")!!.replace("-", ""))
        assertEquals("false", sent.one("recursive"))
        assertNull(sent.query["includeitemtypes"])
    }

    @Test fun musicAndLiveTelevisionAreNoLibrariesOfThisApp() {
        server.on("GET /UserViews", list(item(film, "Films", "CollectionFolder", "\"CollectionType\":\"movies\""), item(library, "Live TV", "UserView", "\"CollectionType\":\"livetv\""), item(library, "Songs", "CollectionFolder", "\"CollectionType\":\"music\"")))
        assertEquals(listOf("Films"), ask { libraries() }.map { it.name })
    }

    @Test fun narrowingLooksThroughTheWholeLibrary() {
        server.on("GET /Items", list())
        val narrow = Narrow("س", setOf("Drama", "Comedy"), setOf(1990), setOf("PG-13"), subtitles = setOf("ara"), traits = setOf(Trait.UHD, Trait.ENDED))
        assertEquals(8, narrow.count)
        ask { page(Query(library, SortBy.RUNTIME, ascending = false, filter = ItemFilter.UNPLAYED, narrow = narrow), start = 60) }
        val sent = server.last("/Items")
        assertEquals("true", sent.one("recursive"))
        assertEquals("س", sent.one("namestartswith"))
        assertEquals(setOf("Drama", "Comedy"), sent.query.getValue("genres").flatMap { it.split('|', ',') }.toSet())
        assertEquals((1990..1999).map { it.toString() }, sent.query.getValue("years").flatMap { it.split(',') })
        assertEquals("ara", sent.one("subtitlelanguages"))
        assertEquals("true", sent.one("is4k"))
        assertEquals("Ended", sent.one("seriesstatus"))
        assertEquals("IsUnplayed", sent.one("filters"))
        assertEquals("60", sent.one("startindex"))
        assertEquals("Descending", sent.one("sortorder"))
        assertEquals(setOf("Movie", "Series"), sent.query.getValue("includeitemtypes").flatMap { it.split(',') }.toSet())
    }

    @Test fun digitsAndSignsComeBeforeTheLetters() {
        server.on("GET /Items", list())
        ask { page(Query(library, narrow = Narrow(Narrow.OTHER))) }
        assertEquals("A", server.last("/Items").one("namelessthan"))
        assertNull(server.last("/Items").query["namestartswith"])
    }

    @Test fun aPersonsTitlesAndAStudiosAreFoundInEveryLibrary() {
        server.on("GET /Items", list())
        ask { page(Query(person = film, sort = SortBy.RELEASED, ascending = false)) }
        assertEquals(film.toString().replace("-", ""), server.last("/Items").one("personids")!!.replace("-", ""))
        ask { page(Query(studio = "Blender Studio")) }
        assertEquals("Blender Studio", server.last("/Items").one("studios"))
        assertEquals("true", server.last("/Items").one("recursive"))
    }

    @Test fun withoutAnAnswerAboutLanguagesTheOtherFiltersRemain() {
        server.on("GET /Items/Filters", """{"Genres":["Drama","Action"],"Years":[1994,1999,2021],"OfficialRatings":["R","G"],"Tags":[]}""")
        val old = ask { choices(library) }
        assertEquals(listOf("Action", "Drama"), old.genres)
        assertEquals(listOf(2020, 1990), old.decades)
        assertTrue(old.subtitles.isEmpty())
        server.on("GET /Items/Filters2", """{"Genres":[],"Tags":[],"AudioLanguages":[{"Name":"Japanese","Value":"jpn"}],"SubtitleLanguages":[{"Name":"Arabic","Value":"ara"},{"Name":"?","Value":""}]}""")
        assertEquals(listOf("ara" to "Arabic"), ask { choices(library) }.subtitles)
    }

    private fun me(more: String) = """{"Name":"Me","ServerId":"server","Id":"$user","HasPassword":true,"HasConfiguredPassword":true,"HasConfiguredEasyPassword":false,"EnableAutoLogin":false,"Configuration":{
        "PlayDefaultAudioTrack":true,"DisplayMissingEpisodes":false,"GroupedFolders":[],"DisplayCollectionsView":false,"EnableLocalPassword":false,"OrderedViews":[],"LatestItemsExcludes":[],"MyMediaExcludes":[],
        "HidePlayedInLatest":true,"RememberAudioSelections":true,"EnableNextEpisodeAutoPlay":true,$more}}"""

    @Test fun theAccountSaysWhichLanguagesItWants() {
        assertNull("nobody was asked yet", client.lastHabits)
        server.on("GET /Users/Me", me(""""SubtitleLanguagePreference":"ara","AudioLanguagePreference":"","SubtitleMode":"Always","RememberSubtitleSelections":false"""))
        val habits = Habits(null, "ara", Habits.Mode.ALWAYS, remembers = false)
        assertEquals(habits, ask { habits() })
        server.on("GET /Users/Me", "nonsense")
        assertEquals("What it said last holds while it says nothing", habits, ask { habits() })
        assertEquals(habits, client.lastHabits)
        client.use(Session(server.url, "Home", UUID(0, 9), "Other", TOKEN, "server"))
        assertNull("Another person has habits of their own", client.lastHabits)
    }

    @Test fun aLanguageSetHereIsSetForTheAccount() {
        server.on("GET /Users/Me", me(""""SubtitleLanguagePreference":"eng","AudioLanguagePreference":"jpn","SubtitleMode":"Default","RememberSubtitleSelections":true"""))
        server.on("POST /Users/Configuration")
        fun told() = server.asked.filter { it.path == "/Users/Configuration" }.map { it.body }
        ask { saveLanguages(PlayerSettings(), PlayerSettings(subtitleSize = 2f)) }
        assertEquals("Nothing about languages changed", emptyList<String>(), told())
        ask { saveLanguages(PlayerSettings(), PlayerSettings(subtitleLanguage = "ara")) }
        assertTrue(told().single(), told().single().let { "\"SubtitleLanguagePreference\":\"ara\"" in it && "\"AudioLanguagePreference\":\"jpn\"" in it })
        // Back to automatic: what the account had of its own stays, and only what was set here goes.
        ask { saveLanguages(PlayerSettings(subtitleLanguage = "ara"), PlayerSettings()) }
        assertEquals(1, told().size)
        ask { saveLanguages(PlayerSettings(subtitleLanguage = "eng"), PlayerSettings()) }
        assertFalse(told().last(), "\"eng\"" in told().last())
    }

    @Test fun aTitleBringsItsFilesTrailersAndCrew() {
        server.on(
            "GET /Items/$film",
            item(
                film, "Spring", more = """
                "Taglines":["","Wake up"],"Studios":[{"Name":"Blender","Id":"$library"}],"CanDelete":true,"LocalTrailerCount":1,"SpecialFeatureCount":3,
                "PremiereDate":"2019-04-04T00:00:00.0000000Z",
                "RemoteTrailers":[{"Url":"https://youtu.be/x","Name":"Trailer"},{"Url":"intent://x","Name":"No"}],
                "People":[{"Id":"$user","Name":"Andy","Role":"","Type":"Director","PrimaryImageTag":null},{"Id":"$library","Name":"Spring","Role":"Herself","Type":"Actor"}],
                "MediaSources":[${source("a", "1080p", 1920, 1080)},${source("b", "4K HDR", 3840, 1608)}]
                """,
            ),
        )
        val it = ask { item(film) }
        assertEquals("Wake up", it.tagline)
        assertEquals(listOf("Blender"), it.studios)
        assertEquals(LocalDate.of(2019, 4, 4).toEpochDay(), it.since)
        assertEquals(listOf(Trailer("Trailer", "https://youtu.be/x")), it.trailers)
        assertEquals(1 to 3, it.localTrailers to it.extras)
        assertTrue(it.canDelete)
        // The cast first, then who made it; an empty role is none.
        assertEquals(listOf("Spring", "Andy"), it.people.map { p -> p.name })
        assertEquals(Job.DIRECTOR, it.people.last().job)
        assertNull(it.people.last().role)
        assertEquals(listOf("1080p", "4K"), it.versions.map { v -> v.tech?.quality })
        assertEquals(listOf("eng", "jpn"), it.versions[1].audio.map { t -> t.language })
        assertEquals(24f, it.versions[1].video!!.fps!!, 0.1f)
    }

    @Test fun theChosenFileAndTracksArePlayed() {
        server.on("GET /Items/$film", item(film, "Spring"))
        server.on("POST /Items/$film/PlaybackInfo", """{"MediaSources":[${source("a", "1080p", 1920, 1080)},${source("b", "4K", 3840, 1608)}],"PlaySessionId":"s"}""")
        val stream = ask { stream(film, PlayerSettings(), false, Picks("b", audio = 2, subtitle = 3)) }
        assertEquals("b", stream.mediaSourceId)
        assertEquals(1, stream.audioPick)
        assertEquals(3, stream.subtitlePick)
        val body = server.last("/Items/$film/PlaybackInfo").body
        assertTrue(body, "\"MediaSourceId\":\"b\"" in body && "\"AudioStreamIndex\":2" in body && "\"SubtitleStreamIndex\":3" in body)
        val usual = ask { stream(film, PlayerSettings(), false) }
        assertEquals("a", usual.mediaSourceId)
        assertNull(usual.audioPick)
    }

    @Test fun withTheHistoryOffNothingSaysWhatIsWatched() {
        server.on("GET /Items/$film", item(film, "Spring"))
        server.on("POST /Items/$film/PlaybackInfo", """{"MediaSources":[${source("a", "1080p", 1920, 1080)}],"PlaySessionId":"s"}""")
        val stream = ask { stream(film, PlayerSettings(), false) }
        fun watch(s: StreamInfo) = ask { reportStart(s, 0); reportProgress(s, 60_000, false); reportStop(s, 90_000) }
        client.history = false
        server.asked.clear()
        watch(stream)
        assertTrue(server.asked.isEmpty())
        // What the server converts still has to be kept going and ended.
        watch(stream.copy(method = PlayMethod.TRANSCODE))
        assertEquals(listOf("POST /Sessions/Playing/Ping", "DELETE /Videos/ActiveEncodings"), server.asked.map { "${it.method} ${it.path}" })
        client.history = true
        server.asked.clear()
        watch(stream)
        assertEquals(listOf("/Sessions/Playing", "/Sessions/Playing/Progress", "/Sessions/Playing/Stopped"), server.asked.map { it.path })
    }

    @Test fun aPlaylistKeepsEveryPlaceApart() {
        val list = UUID(0, 9)
        server.on("GET /Playlists/$list/Items", list(item(film, "Spring", more = "\"PlaylistItemId\":\"one\""), item(film, "Spring", more = "\"PlaylistItemId\":\"two\"")))
        assertEquals(listOf("one", "two"), ask { playlist(list) }.map { it.entryId })
        server.on("DELETE /Playlists/$list/Items").on("POST /Playlists/$list/Items/two/Move/0").on("POST /Playlists/$list/Items")
        ask { removeFromPlaylist(list, listOf("two")) }
        assertEquals("two", server.asked.last().one("entryids"))
        ask { moveInPlaylist(list, "two", 0) }
        ask { addToPlaylist(list, listOf(film)) }
        assertEquals("POST", server.asked.last().method)
        server.on("POST /Playlists", """{"Id":"new"}""")
        assertEquals("new", ask { createPlaylist("Friday", listOf(film)) })
        val made = server.last("/Playlists").body
        assertTrue(made, "\"Name\":\"Friday\"" in made && "\"IsPublic\":false" in made)
    }

    @Test fun forgettingATitleChangesOnlyItsPosition() {
        server.on("POST /UserItems/$film/UserData", """{"PlaybackPositionTicks":0,"PlayCount":0,"IsFavorite":true,"Played":false,"Key":"k","ItemId":"$film"}""")
        ask { forget(film) }
        val sent = server.asked.last().body
        assertTrue(sent, "\"PlaybackPositionTicks\":0" in sent)
        assertFalse(sent, "\"Played\":true" in sent || "\"IsFavorite\":false" in sent || "\"Played\":false" in sent)
    }

    @Test fun anEpisodeNobodySawKeepsItsSecrets() {
        val seen = UUID(5, 1)
        val new = UUID(5, 2)
        fun episode(id: UUID, played: Boolean) = FakeServer.item(id, "One", type = "Episode", more = """"Overview":"He dies.","ImageTags":{"Primary":"t"},"UserData":{"PlaybackPositionTicks":0,"PlayCount":0,"IsFavorite":false,"Played":$played,"Key":"k","ItemId":"$id"}""")
        server.on("GET /Shows/$film/Episodes", """{"Items":[${episode(seen, true)},${episode(new, false)}],"TotalRecordCount":2,"StartIndex":0}""")
        server.on("GET /Items/$new", episode(new, false))
        assertEquals("nothing is hidden unasked", listOf("He dies.", "He dies."), ask { episodes(film, null) }.map { it.overview })
        client.veil = true
        val (first, second) = ask { episodes(film, null) }
        assertEquals("He dies.", first.overview)
        assertTrue(first.thumbUrl!!, "maxWidth=640" in first.thumbUrl!!)
        assertEquals(null, second.overview)
        // Few enough points to show colours only, and nothing asks for more of them.
        assertTrue(second.thumbUrl!!, "width=14" in second.thumbUrl!! && "maxWidth" !in second.thumbUrl!!)
        val opened = ask { item(new) }
        assertEquals("whoever opens it reads of it", "He dies.", opened.overview)
        assertTrue("width=14" in opened.thumbUrl!!)
    }

    @Test fun recommendationsSayWhatTheyComeFrom() {
        server.on(
            "GET /Movies/Recommendations",
            """[{"Items":[${item(film, "Spring")}],"RecommendationType":"SimilarToRecentlyPlayed","BaselineItemName":"Sintel","CategoryId":"$library"},
               {"Items":[],"RecommendationType":"HasLikedActor","BaselineItemName":"Someone","CategoryId":"$library"}]""",
        )
        val rows = ask { because() }
        assertEquals(listOf(Reason.WATCHED to "Sintel"), rows.map { it.reason to it.name })
    }

    private fun source(id: String, name: String, width: Int, height: Int) = """
        {"Id":"$id","Name":"$name","Protocol":"File","Type":"Default","IsRemote":false,"ReadAtNativeFramerate":false,"IgnoreDts":false,"IgnoreIndex":false,"GenPtsInput":false,
        "SupportsTranscoding":true,"SupportsDirectStream":true,"SupportsDirectPlay":true,"IsInfiniteStream":false,"RequiresOpening":false,"RequiresClosing":false,"RequiresLooping":false,
        "SupportsProbing":true,"TranscodingSubProtocol":"http","HasSegments":false,"Container":"mkv","Size":4000000000,"Bitrate":8000000,
        "MediaStreams":[${stream(0, "Video", """"Codec":"hevc","Width":$width,"Height":$height,"AverageFrameRate":23.976,"BitDepth":10""")},
        ${stream(1, "Audio", """"Codec":"eac3","Language":"eng","Channels":6""")},${stream(2, "Audio", """"Codec":"aac","Language":"jpn","Channels":2""")},
        ${stream(3, "Subtitle", """"Codec":"subrip","Language":"ara"""")}]}"""

    private fun stream(index: Int, type: String, more: String) = """
        {"Index":$index,"Type":"$type","VideoRange":"SDR","VideoRangeType":"SDR","AudioSpatialFormat":"None","IsInterlaced":false,"IsDefault":${index < 2},"IsForced":false,
        "IsHearingImpaired":false,"IsOriginal":false,"IsExternal":false,"IsTextSubtitleStream":${type == "Subtitle"},"SupportsExternalStream":true,$more}"""

    private companion object {
        const val TOKEN = "secret-token"
    }

    @Test fun whatAServerShowsBeforeAFilm() {
        server.on("GET /Items/$film/Intros", list(item(library, "Coming soon", "Trailer"), item(user, "Our cinema", "Video")))
        assertEquals(listOf(library, user), ask { intros(film) })
        assertEquals(user.toString().replace("-", ""), server.last("/Items/$film/Intros").one("userid")!!.replace("-", ""))
    }

    @Test fun theFilmBehindAYoutubeAddress() {
        val id = "aqz-KE-bpKQ"
        listOf(
            "https://www.youtube.com/watch?v=$id", "http://youtube.com/watch?app=desktop&v=$id&t=12s", "https://youtu.be/$id?si=x", "https://m.youtube.com/shorts/$id",
            "https://www.youtube-nocookie.com/embed/$id", " https://www.youtube.com/watch?v=$id#t=3 ",
        ).forEach { assertEquals(it, id, youtubeId(it)) }
        listOf("https://vimeo.com/76979871", "https://www.youtube.com/watch?v=short", "https://www.youtube.com/@Blender", "https://evil.example/watch?v=$id", "https://www.youtube.com/watch?v=${id}x")
            .forEach { assertNull(it, youtubeId(it)) }
    }
}
