package com.medram.aurelplayer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.FakeServer
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.screens.EditScreen
import com.medram.aurelplayer.ui.screens.IdentifyScreen
import com.medram.aurelplayer.ui.screens.JellyfinScreen
import com.medram.aurelplayer.ui.screens.PicturesScreen
import com.medram.aurelplayer.ui.screens.ScreenCache
import com.medram.aurelplayer.ui.screens.SettingsPartScreen
import com.medram.aurelplayer.ui.screens.SubtitlesScreen
import com.medram.aurelplayer.ui.screens.dayOf
import com.medram.aurelplayer.ui.screens.western
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What an administrator does on the server from the app, against a server that notes what it was told. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ManageTest {
    @get:Rule(order = 0) val language = DeviceLanguage()
    @get:Rule(order = 1) val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()
    private val server = FakeServer()
    private val film = SampleLibrary.charge
    private val id = film.id.toString()
    private var left = 0
    private val gone = mutableListOf<Route>()
    private val actions = Actions({}, { _, _ -> }, { _, _ -> }, { gone += it })

    @Before fun signIn() {
        SampleLibrary.seed()
        app.client.use(Session(server.url, "Home", UUID(0, 1), "Ram", "secret", "server"))
        server.on(
            "GET /Items/$id",
            FakeServer.item(
                film.id, "شحنة", more = """"OriginalTitle":"Charge","ProductionYear":2022,"PremiereDate":"2022-12-15T00:00:00.0000000Z","CommunityRating":7.9,"CriticRating":88,"OfficialRating":"PG-13",
                "Overview":"رجل يبحث عن بطاريات في مصنع مهجور.","Genres":["خيال علمي"],"ProviderIds":{"Imdb":"tt2"},"LockData":false,"PreferredMetadataCountryCode":"??",
                "People":[{"Name":"Colin Levy","Id":"${UUID(7, 0)}","Role":"","Type":"Director"}]""",
            ),
        ).on("GET /Items/$id/MetadataEditor", """{"ParentalRatingOptions":[{"Name":"PG-13","Value":13}],"Countries":[],"Cultures":[],"ExternalIdInfos":[{"Name":"IMDb","Key":"Imdb"}],"ContentTypeOptions":[]}""")
    }

    @After fun signOut() {
        // Neither the account nor what it may do is for the tests that follow.
        runBlocking { app.settings.clearSession() }
        ScreenCache.clear()
        app.client.use(null)
        server.close()
    }

    private fun show(content: @Composable () -> Unit) = rule.setContent {
        AurelTheme(Look.CLASSIC) {
            Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                Box(if (television()) Modifier.padding(horizontal = 32.dp, vertical = 16.dp) else Modifier) { content() }
            }
        }
    }

    private fun await(text: String) = rule.waitUntil(8_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun told(call: String) = rule.waitUntil(8_000) { server.asked.any { "${it.method} ${it.path}" == call } }
    private fun tap(text: String) { rule.onAllNodesWithText(text).onFirst().performScrollTo().performClick(); rule.waitForIdle() }
    private fun press(text: String) { rule.onAllNodesWithText(text).onFirst().performClick(); rule.waitForIdle() }
    private fun shoot(name: String, dialog: Boolean = false) = SampleLibrary.shoot(rule, name, dialog)

    @Test fun whatIsEditedIsSaved() {
        server.on("POST /Items/$id")
        show { EditScreen(id, "شحنة") { left++ } }
        await("Charge")
        shoot("edit-phone")
        tap("السنة")
        rule.onNode(hasSetTextAction()).performTextReplacement("٢٠٢٣")
        shoot("edit-year-phone", dialog = true)
        press("موافق")
        tap("حفظ تعديلاتي من الاستبدال")
        shoot("edit-changed-phone")
        press("حفظ")
        told("POST /Items/$id")
        val sent = JSONObject(server.last("/Items/$id").body)
        assertEquals(2023, sent.getInt("ProductionYear"))
        assertEquals(true, sent.getBoolean("LockData"))
        assertEquals("Charge", sent.getString("OriginalTitle"))
        rule.waitUntil(8_000) { left == 1 }
    }

    @Test @Config(qualifiers = TV) fun theRemoteReachesEveryFieldOfTheEditor() {
        show { EditScreen(id, "شحنة") {} }
        await("Charge")
        shoot("edit-tv")
        repeat(12) { rule.press("D") }
        rule.onNode(isFocused()).assertIsDisplayed()
        shoot("edit-low-tv")
    }

    @Test fun daysAndNumbersAreReadAsPeopleWriteThem() {
        assertEquals(LocalDate.of(2024, 5, 31).toEpochDay(), dayOf("2024-05-31"))
        assertEquals(LocalDate.of(2024, 5, 31).toEpochDay(), dayOf("٢٠٢٤-٥-٣١"))
        assertNull(dayOf("2024-13-01"))
        assertNull(dayOf("غدًا"))
        assertEquals("7.5", western("٧٫٥"))
    }

    private fun pictures() {
        server.on("GET /Items/$id/Images", """[{"ImageType":"Primary","ImageTag":"p","Width":1000,"Height":1500,"Size":1}]""")
        val offers = (1..5).joinToString(",") { """{"ProviderName":"TheMovieDb","Url":"${server.url}/a$it.jpg","Width":2000,"Height":3000,"Language":"ar","Type":"Primary","RatingType":"Score"}""" }
        server.on("GET /Items/$id/RemoteImages", """{"Images":[$offers],"TotalRecordCount":5,"Providers":["TheMovieDb"]}""").on("POST /Items/$id/RemoteImages/Download").on("DELETE /Items/$id/Images/Primary")
    }

    @Test fun anOfferedPictureTakesThePlaceOfTheOldOne() {
        pictures()
        show { PicturesScreen(id, "شحنة") {} }
        await("من الإنترنت")
        told("GET /Items/$id/RemoteImages")
        await("2000×3000")
        shoot("pictures-phone")
        rule.onAllNodesWithText("2000×3000", substring = true).onFirst().performClick()
        shoot("pictures-offer-phone", dialog = true)
        press("استخدامها")
        told("POST /Items/$id/RemoteImages/Download")
        assertEquals("${server.url}/a1.jpg", server.last("/Items/$id/RemoteImages/Download").one("imageurl"))
        await("تغيّرت الصورة")
    }

    @Test @Config(qualifiers = TV) fun picturesOnATelevision() {
        pictures()
        show { PicturesScreen(id, "شحنة") {} }
        await("من الإنترنت")
        told("GET /Items/$id/RemoteImages")
        shoot("pictures-tv")
        rule.press("DDD")
        rule.onNode(isFocused()).assertIsDisplayed()
        shoot("pictures-low-tv")
    }

    @Test fun theRightTitleIsFoundAndTaken() {
        server.on("POST /Items/RemoteSearch/Movie", """[{"Name":"Charge","ProductionYear":2022,"Overview":"A man looks for batteries.","ProviderIds":{"Tmdb":"1"},"SearchProviderName":"TheMovieDb","Artists":[]},{"Name":"The Charge","ProductionYear":1999,"ProviderIds":{"Tmdb":"9"},"SearchProviderName":"TheMovieDb","Artists":[]}]""")
            .on("POST /Items/RemoteSearch/Apply/$id")
        show { IdentifyScreen(id, "شحنة") { left++ } }
        await("معرّف IMDb")
        shoot("identify-phone")
        await("The Charge")
        shoot("identify-found-phone")
        rule.onAllNodesWithText("The Charge", substring = true).onFirst().performScrollTo().performClick()
        shoot("identify-take-phone", dialog = true)
        press("اختيار")
        told("POST /Items/RemoteSearch/Apply/$id")
        assertEquals("9", JSONObject(server.last("/Items/RemoteSearch/Apply/$id").body).getJSONObject("ProviderIds").getString("Tmdb"))
    }

    private fun subtitles() {
        val file = """"MediaSources":[{"Id":"a","Protocol":"File","Type":"Default","Name":"1080p","Container":"mkv","Size":100,"IsRemote":false,"ReadAtNativeFramerate":false,"IgnoreDts":false,"IgnoreIndex":false,"GenPtsInput":false,"SupportsTranscoding":true,
            "SupportsDirectStream":true,"SupportsDirectPlay":true,"IsInfiniteStream":false,"RequiresOpening":false,"RequiresClosing":false,"RequiresLooping":false,"SupportsProbing":true,"HasSegments":true,"UseMostCompatibleTranscodingProfile":false,
            "TranscodingSubProtocol":"http","MediaStreams":[${track(2, "eng", "English - SUBRIP", false)},${track(3, "ara", "العربية - SUBRIP", true)}]}]"""
        server.on("GET /Items/$id", FakeServer.item(film.id, "شحنة", more = """"RunTimeTicks":60000000000,$file"""))
        listOf("ara", "eng").forEach { server.on("GET /Items/$id/RemoteSearch/Subtitles/$it", """[{"ThreeLetterISOLanguageName":"$it","Id":"x_$it","ProviderName":"Open Subtitles","Name":"Charge.2022.1080p.WEB.$it","Format":"srt","CommunityRating":8.5,"DownloadCount":5120,"IsHashMatch":true}]""") }
        server.on("POST /Items/$id/RemoteSearch/Subtitles/x_ara").on("DELETE /Videos/$id/Subtitles/3").on("GET /Localization/Cultures", "[]")
        ScreenCache.clear()
    }

    private fun track(index: Int, language: String, name: String, external: Boolean) =
        """{"Index":$index,"Type":"Subtitle","Codec":"subrip","Language":"$language","DisplayTitle":"$name","IsDefault":false,"IsForced":false,"IsExternal":$external,"IsInterlaced":false,"IsTextSubtitleStream":true,"SupportsExternalStream":true,"IsHearingImpaired":false,"VideoRange":"Unknown","VideoRangeType":"Unknown","AudioSpatialFormat":"None","IsOriginal":false}"""

    @Test fun aSubtitleIsLookedForTakenAndDeleted() {
        subtitles()
        show { SubtitlesScreen(id, "شحنة") {} }
        await("داخل ملف الفيديو")
        rule.waitUntil(8_000) { rule.onAllNodesWithText("Charge.2022.1080p.WEB.ara", substring = true).fetchSemanticsNodes().isNotEmpty() || rule.onAllNodesWithText("العربية").fetchSemanticsNodes().isNotEmpty() }
        shoot("subtitles-phone")
        if (rule.onAllNodesWithText("Charge.2022.1080p.WEB.ara", substring = true).fetchSemanticsNodes().isEmpty()) tap("العربية")
        await("Charge.2022.1080p.WEB.ara")
        shoot("subtitles-found-phone")
        rule.onNodeWithText("Charge.2022.1080p.WEB.ara", substring = true).performScrollTo().performClick()
        told("POST /Items/$id/RemoteSearch/Subtitles/x_ara")
        await("أُضيفت إلى العمل")
        rule.onAllNodesWithText("ملف مستقل", substring = true).onFirst().performScrollTo().performClick()
        shoot("subtitles-delete-phone", dialog = true)
        press("حذف")
        told("DELETE /Videos/$id/Subtitles/3")
    }

    @Test @Config(qualifiers = TV) fun subtitlesOnATelevision() {
        subtitles()
        show { SubtitlesScreen(id, "شحنة") {} }
        await("داخل ملف الفيديو")
        shoot("subtitles-tv")
        rule.press("DDD")
        rule.onNode(isFocused()).assertIsDisplayed()
    }

    private fun office() {
        server.on("GET /System/Info", """{"ServerName":"المنزل","Version":"10.11.4","HasPendingRestart":false,"IsShuttingDown":false,"SupportsLibraryMonitor":true,"WebSocketPortNumber":8096,"CanSelfRestart":true,"CanLaunchWebBrowser":false,"HasUpdateAvailable":false,"CastReceiverApplications":[]}""")
            .on("GET /Items/Counts", """{"MovieCount":214,"SeriesCount":31,"EpisodeCount":1204,"ArtistCount":0,"ProgramCount":0,"TrailerCount":0,"SongCount":0,"AlbumCount":0,"MusicVideoCount":0,"BoxSetCount":0,"BookCount":0,"ItemCount":0}""")
            .on("GET /Sessions", "[]")
            .on("GET /ScheduledTasks", """[{"Name":"Scan Media Library","State":"Idle","Id":"t1","Key":"RefreshLibrary","Category":"Library","IsHidden":false,"Triggers":[]},{"Name":"Generate Trickplay Images","State":"Running","CurrentProgressPercentage":42.4,"Id":"t2","Key":"RefreshTrickplayImages","Category":"Library","IsHidden":false,"Triggers":[]}]""")
            .on("GET /System/ActivityLog/Entries", """{"Items":[{"Id":1,"Name":"Ram is online from Pixel","Type":"SessionStarted","Date":"2026-01-01T10:00:00.0000000Z","UserId":"${UUID(0, 1)}","Severity":"Information"}],"TotalRecordCount":1,"StartIndex":0}""")
            .on("POST /Library/Refresh").on("POST /ScheduledTasks/Running/t1")
    }

    @Test fun theServerIsSeenAndToldWhatToDo() {
        office()
        show { JellyfinScreen(actions) {} }
        await("10.11.4")
        await("42%")
        shoot("jellyfin-phone")
        tap("البحث عن ملفات جديدة")
        told("POST /Library/Refresh")
        rule.onNodeWithText("Scan Media Library", substring = true).performScrollTo().performClick()
        press("تشغيل الآن")
        told("POST /ScheduledTasks/Running/t1")
    }

    @Test @Config(qualifiers = TV) fun theServerOnATelevision() {
        office()
        show { JellyfinScreen(actions) {} }
        await("10.11.4")
        await("42%")
        shoot("jellyfin-tv")
    }

    @Test fun theLookBeforeTheJumpIsAChoice() {
        show { SettingsPartScreen("CONTROLS", actions) {} }
        rule.onNodeWithText("المعاينة قبل الانتقال").performScrollTo().assertIsOn()
        shoot("settings-controls-seek-phone")
        rule.onNodeWithText("المعاينة قبل الانتقال").performClick()
        rule.waitUntil(5_000) { !app.player.value.seekPictures }
        rule.onNodeWithText("المعاينة قبل الانتقال").assertIsOff()
        // Nobody of this app may switch them on through another's link, so it says where.
        rule.onAllNodesWithText("صور شريط التقدم").assertCountEquals(1)
    }

    @Test fun theAccountOfTheServerIsInTheSettings() {
        server.on("POST /Users/Password")
        runBlocking { app.settings.saveSession(app.client.session!!) }
        show { SettingsPartScreen("ACCOUNT", actions) {} }
        await("تغيير كلمة المرور")
        shoot("settings-account-jellyfin-phone")
        tap("تغيير كلمة المرور")
        shoot("settings-password-phone", dialog = true)
    }
}
