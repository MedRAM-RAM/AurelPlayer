package com.medram.aurelplayer.core

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.FakeServer.Companion.item
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** What an administrator changes on the server: details, pictures, subtitles, which title a file is, and the server itself. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class OfficeTest {
    private val server = FakeServer()
    private val user = UUID(0, 1)
    private val film = UUID(0, 2)
    private val client = JellyfinClient(ApplicationProvider.getApplicationContext(), "Aurel Player", "test")

    @Before fun signIn() = client.use(Session(server.url, "Home", user, "Ram", "secret", "server"))

    @After fun close() {
        server.asked.forEach { ask ->
            assertTrue("${ask.path} without a sign-in", ask.auth.orEmpty().contains("secret"))
            assertFalse("the token is in the address of ${ask.path}", ask.query.any { (_, values) -> values.any { "secret" in it } })
        }
        server.close()
    }

    private fun <T> ask(block: suspend JellyfinClient.() -> T): T = runBlocking { withTimeout(20_000) { client.block() } }

    private val whole = item(
        film, "Charge", more = """"OriginalTitle":"Charge","ProductionYear":2022,"PremiereDate":"2022-12-15T00:00:00.0000000Z","CommunityRating":7.9,"CriticRating":88,"Path":"/films/Charge.mkv",
        "Taglines":["One battery","Two"],"Genres":["Action"],"Tags":["open"],"Studios":[{"Name":"Blender","Id":"00000000-0000-0000-0000-0000000000aa"}],"ProviderIds":{"Tmdb":"1","Imdb":"tt2"},"LockData":false,
        "People":[{"Name":"Ava","Id":"00000000-0000-0000-0000-0000000000bb","Role":"Guard","Type":"Actor"}]""",
    )

    private fun editable(): Editable {
        server.on("GET /Items/$film", whole)
        server.on(
            "GET /Items/$film/MetadataEditor",
            """{"ParentalRatingOptions":[{"Name":"PG-13","Value":13}],"Countries":[],"Cultures":[],"ExternalIdInfos":[{"Name":"IMDb","Key":"Imdb"}],"ContentTypeOptions":[]}""",
        )
        return ask { editable(film) }
    }

    @Test
    fun savingChangesWhatWasEditedAndSendsTheRestBackAsItCame() {
        val before = editable()
        assertEquals(listOf(Credit("Ava", "Guard", Credit.Part.ACTOR)), before.details.people)
        assertEquals(listOf("Imdb" to "IMDb"), before.sites)
        server.on("POST /Items/$film")
        ask { save(before, before.details.copy(name = " شحنة ", year = 2023, studios = listOf("Blender", "New"), people = before.details.people + Credit("Omar", null, Credit.Part.WRITER), ids = mapOf("Imdb" to "tt9"), locked = true)) }
        val sent = JSONObject(server.last("/Items/$film").body)
        assertEquals("شحنة", sent.getString("Name"))
        assertEquals(2023, sent.getInt("ProductionYear"))
        assertTrue(sent.getBoolean("LockData"))
        assertEquals("tt9", sent.getJSONObject("ProviderIds").getString("Imdb"))
        assertFalse(sent.getJSONObject("ProviderIds").has("Tmdb"))
        // Untouched, down to the second line nobody can see here.
        assertEquals("""["One battery","Two"]""", sent.getJSONArray("Taglines").toString())
        assertEquals("/films/Charge.mkv", sent.getString("Path"))
        assertEquals(88, sent.getInt("CriticRating"))
        assertTrue(sent.getString("PremiereDate").startsWith("2022-12-1"))
        assertEquals("00000000-0000-0000-0000-0000000000aa", sent.getJSONArray("Studios").getJSONObject(0).getString("Id"))
        assertEquals("Writer", sent.getJSONArray("People").getJSONObject(1).getString("Type"))
        assertEquals("Guard", sent.getJSONArray("People").getJSONObject(0).getString("Role"))
    }

    @Test
    fun aDaySurvivesTheWayToTheServerAndBack() {
        val before = editable()
        server.on("POST /Items/$film")
        val day = java.time.LocalDate.of(2024, 5, 31).toEpochDay()
        ask { save(before, before.details.copy(released = day)) }
        val sent = JSONObject(server.last("/Items/$film").body).getString("PremiereDate")
        server.on("GET /Items/$film", item(film, "Charge", more = """"PremiereDate":"$sent""""))
        assertEquals(day, ask { editable(film) }.details.released)
    }

    @Test
    fun aPictureOfThisDeviceGoesAsBase64UnderItsOwnType() {
        server.on("POST /Items/$film/Images/Primary")
        val bytes = ByteArray(5_000) { (it * 7).toByte() }
        ask { put(film, PictureKind.POSTER, bytes, "image/png") }
        val sent = server.last("/Items/$film/Images/Primary")
        assertArrayEquals(bytes, Base64.getDecoder().decode(sent.body))
        assertTrue(sent.headers["content-type"].orEmpty().startsWith("image/png"))
    }

    @Test
    fun picturesAreListedOfferedTakenAndDeleted() {
        server.on("GET /Items/$film/Images", """[{"ImageType":"Backdrop","ImageIndex":1,"ImageTag":"b","Width":1920,"Height":1080,"Size":1},{"ImageType":"Primary","ImageTag":"p","Width":400,"Height":600,"Size":1},{"ImageType":"Chapter","ImageTag":"c","Size":1}]""")
        val own = ask { pictures(film) }
        assertEquals(listOf(PictureKind.POSTER to 0, PictureKind.BACKDROP to 1), own.map { it.kind to it.index })
        assertTrue(own[1].url.contains("/Images/Backdrop/1"))
        server.on("GET /Items/$film/RemoteImages", """{"Images":[{"ProviderName":"TheMovieDb","Url":"https://image.tmdb.org/t/p/original/a.jpg","Width":2000,"Height":3000,"Language":"ar","Type":"Primary","RatingType":"Score"}],"TotalRecordCount":1,"Providers":["TheMovieDb"]}""")
        val offer = ask { offers(film, PictureKind.POSTER, everyLanguage = true) }.single()
        assertEquals("https://image.tmdb.org/t/p/w342/a.jpg", offer.preview)
        assertEquals("true", server.last("/Items/$film/RemoteImages").one("includealllanguages"))
        server.on("POST /Items/$film/RemoteImages/Download")
        ask { take(film, PictureKind.POSTER, offer) }
        assertEquals(offer.url, server.last("/Items/$film/RemoteImages/Download").one("imageurl"))
        server.on("DELETE /Items/$film/Images/Backdrop/1")
        ask { remove(film, own[1]) }
        assertEquals("DELETE", server.last("/Items/$film/Images/Backdrop/1").method)
    }

    @Test
    fun subtitlesOfThisDeviceAreSentAndDeleted() {
        server.on("POST /Videos/$film/Subtitles").on("DELETE /Videos/$film/Subtitles/3")
        ask { addSubtitle(film, "1\nمرحبا".toByteArray(), "srt", "ara", forced = true, hearingImpaired = false) }
        val sent = JSONObject(server.last("/Videos/$film/Subtitles").body)
        assertEquals("1\nمرحبا", String(Base64.getDecoder().decode(sent.getString("Data"))))
        assertEquals(listOf("srt", "ara", "true"), listOf("Format", "Language", "IsForced").map { sent.get(it).toString() })
        ask { deleteSubtitle(film, 3) }
        assertEquals("DELETE", server.last("/Videos/$film/Subtitles/3").method)
    }

    @Test
    fun aFileIsTakenForAnotherTitle() {
        server.on("POST /Items/RemoteSearch/Movie", """[{"Name":"Spring","ProductionYear":2019,"ProviderIds":{"Tmdb":"593048"},"SearchProviderName":"TheMovieDb","Artists":[],"ImageUrl":"https://image.tmdb.org/t/p/original/s.jpg"}]""")
        val match = ask { matches(film, ItemKind.MOVIE, "Spring", 2019, mapOf("Imdb" to "tt1")) }.single()
        val asked = JSONObject(server.last("/Items/RemoteSearch/Movie").body)
        assertEquals("tt1", asked.getJSONObject("SearchInfo").getJSONObject("ProviderIds").getString("Imdb"))
        server.on("POST /Items/RemoteSearch/Apply/$film")
        ask { take(film, match, pictures = false) }
        val sent = server.last("/Items/RemoteSearch/Apply/$film")
        assertEquals("false", sent.one("replaceallimages"))
        assertEquals("593048", JSONObject(sent.body).getJSONObject("ProviderIds").getString("Tmdb"))
    }

    @Test
    fun lookingAgainReplacesOnlyWhatWasAskedFor() {
        server.on("POST /Items/$film/Refresh")
        fun flags(what: Refresh): List<String?> {
            ask { refresh(film, what) }
            return server.last("/Items/$film/Refresh").let { a -> listOf("metadatarefreshmode", "replaceallmetadata", "replaceallimages").map(a::one) }
        }
        assertEquals(listOf("Default", "false", "false"), flags(Refresh.FILES))
        assertEquals(listOf("FullRefresh", "false", "false"), flags(Refresh.MISSING))
        assertEquals(listOf("FullRefresh", "true", "false"), flags(Refresh.DETAILS))
        assertEquals(listOf("FullRefresh", "true", "true"), flags(Refresh.ALL))
    }

    @Test
    fun picturesAlongTheTimelineAreMadeForFilmsAndSeriesOnly() {
        fun options(on: Boolean) = library.replace("\"EnableTrickplayImageExtraction\":false", "\"EnableTrickplayImageExtraction\":$on")
        fun folder(id: Long, type: String, on: Boolean) = """{"Name":"$type","Locations":[],"CollectionType":"$type","ItemId":"${UUID(0, id).toString().replace("-", "")}","LibraryOptions":${options(on)}}"""
        server.on("GET /Library/VirtualFolders", "[${folder(5, "movies", false)},${folder(6, "tvshows", true)},${folder(7, "music", false)}]")
        assertFalse(ask { makesSeekPictures() })
        server.on("GET /ScheduledTasks", """[{"Name":"Trickplay","State":"Idle","Id":"t1","Key":"RefreshTrickplayImages","IsHidden":false,"Triggers":[]},{"Name":"Other","State":"Idle","Id":"t2","Key":"Other","IsHidden":false,"Triggers":[]}]""")
        server.on("POST /Library/VirtualFolders/LibraryOptions").on("POST /ScheduledTasks/Running/t1")
        ask { makeSeekPictures(true) }
        val changed = server.asked.filter { it.path == "/Library/VirtualFolders/LibraryOptions" }.map { JSONObject(it.body) }
        assertEquals(listOf(UUID(0, 5).toString()), changed.map { idOf(it.getString("Id")).toString() })
        assertTrue(changed[0].getJSONObject("LibraryOptions").getBoolean("EnableTrickplayImageExtraction"))
        assertEquals("ar", changed[0].getJSONObject("LibraryOptions").getString("PreferredMetadataLanguage"))
        assertEquals("POST", server.last("/ScheduledTasks/Running/t1").method)
    }

    private val library = """{"Enabled":true,"EnablePhotos":true,"EnableRealtimeMonitor":true,"EnableLUFSScan":false,"EnableChapterImageExtraction":false,"ExtractChapterImagesDuringLibraryScan":false,
        "EnableTrickplayImageExtraction":false,"ExtractTrickplayImagesDuringLibraryScan":false,"PathInfos":[],"SaveLocalMetadata":false,"EnableInternetProviders":true,"EnableAutomaticSeriesGrouping":false,
        "EnableEmbeddedTitles":false,"EnableEmbeddedExtrasTitles":false,"EnableEmbeddedEpisodeInfos":false,"AutomaticRefreshIntervalDays":0,"PreferredMetadataLanguage":"ar","MetadataCountryCode":"SA",
        "SeasonZeroDisplayName":"Specials","DisabledLocalMetadataReaders":[],"DisabledSubtitleFetchers":[],"SubtitleFetcherOrder":[],"DisabledMediaSegmentProviders":[],"MediaSegmentProviderOrder":[],
        "SkipSubtitlesIfEmbeddedSubtitlesPresent":false,"SkipSubtitlesIfAudioTrackMatches":false,"RequirePerfectSubtitleMatch":false,"SaveSubtitlesWithMedia":true,"SaveLyricsWithMedia":false,"SaveTrickplayWithMedia":false,
        "DisabledLyricFetchers":[],"LyricFetcherOrder":[],"PreferNonstandardArtistsTag":false,"UseCustomTagDelimiters":false,"CustomTagDelimiters":[],"DelimiterWhitelist":[],"AutomaticallyAddToCollection":false,
        "AllowEmbeddedSubtitles":"AllowAll","TypeOptions":[]}"""
}
