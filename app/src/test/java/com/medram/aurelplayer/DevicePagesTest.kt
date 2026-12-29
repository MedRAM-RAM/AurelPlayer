package com.medram.aurelplayer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Ability
import com.medram.aurelplayer.core.Device
import com.medram.aurelplayer.core.DeviceKind
import com.medram.aurelplayer.core.FakeServer
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.NowPlaying
import com.medram.aurelplayer.core.Order
import com.medram.aurelplayer.core.Picks
import com.medram.aurelplayer.core.RemoteKey
import com.medram.aurelplayer.core.Segment
import com.medram.aurelplayer.core.SegmentType
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.core.TrackInfo
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.screens.DevicesContent
import com.medram.aurelplayer.ui.screens.Load
import com.medram.aurelplayer.ui.screens.Loaded
import com.medram.aurelplayer.ui.screens.RemoteContent
import com.medram.aurelplayer.ui.screens.gather
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The list of other devices and the remote control for one of them. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DevicePagesTest {
    @get:Rule val rule = createComposeRule()
    private val asked = mutableListOf<Order>()
    private var here: Pair<Item, Long>? = null
    private var seen by mutableStateOf<Seen?>(null)

    private val everything = setOf(Ability.VOLUME, Ability.AUDIO, Ability.SUBTITLES, Ability.KEYS, Ability.TEXT)
    private val film = NowPlaying(
        SampleLibrary.charge, 64 * 60_000L, paused = true, volume = 60, audio = 1, subtitle = 3, version = "a",
        sounds = listOf(TrackInfo(1, "العربية - AAC - Stereo", "ara", "aac"), TrackInfo(2, "English - TrueHD - 5.1", "eng", "truehd")), subtitles = listOf(TrackInfo(3, "العربية - SUBRIP", "ara", "subrip")),
    )
    private val tv = Device("tv", "تلفاز الصالة", "Aurel Player", DeviceKind.TV, "Ram", everything, film)
    private val browser = Device("web", "Firefox", "Jellyfin Web", DeviceKind.BROWSER, "Ram")

    @Before fun seed() = SampleLibrary.seed()

    private fun show(content: @Composable () -> Unit) = rule.setContent {
        AurelTheme(Look.STAGE) {
            Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                Box(if (television()) Modifier.padding(horizontal = 32.dp, vertical = 16.dp) else Modifier) { content() }
            }
        }
    }

    private fun remote(device: Device, contact: Contact = Contact.HERE, refused: Boolean = false) {
        seen = Seen(device, contact)
        show { RemoteContent("تلفاز الصالة", seen, refused, 10, { asked += it; seen = seen?.after(it) }, { asked += Order.VolumeStep(it) }, {}) { playing, at -> here = playing.item to at } }
        rule.waitForIdle()
    }

    private fun shoot(name: String, dialog: Boolean = false) = SampleLibrary.shoot(rule, name, dialog)

    private fun last() = rule.runOnIdle { asked.last() }

    @Test
    fun steersWhatTheTelevisionPlays() {
        remote(tv)
        shoot("remote-phone")
        rule.onNodeWithContentDescription("تشغيل").performClick()
        assertEquals(Order.Resume, last())
        rule.onNodeWithContentDescription("إيقاف مؤقت").performClick()
        assertEquals(Order.Pause, last())
        rule.onNodeWithContentDescription("موضع التشغيل").performSemanticsAction(SemanticsActions.SetProgress) { it(0.5f) }
        assertEquals(Order.Seek(52 * 60_000L), last())
        rule.onNodeWithContentDescription("مستوى الصوت").performSemanticsAction(SemanticsActions.SetProgress) { it(0.25f) }
        assertEquals(Order.Volume(25), last())
        rule.onNodeWithContentDescription("كتم الصوت").performClick()
        assertEquals(Order.Mute(true), last())
        rule.onNodeWithText("الترجمة").performScrollTo().performClick()
        rule.waitForIdle()
        shoot("remote-subtitles-phone", dialog = true)
        rule.onNodeWithText("بلا ترجمة").performClick()
        assertEquals(Order.Subtitle(Picks.NO_SUBTITLE), last())
        rule.onNodeWithText("أكمل هنا").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(SampleLibrary.charge to 52 * 60_000L, here) }
        rule.onNodeWithText("إيقاف").performScrollTo().performClick()
        assertEquals(Order.Stop, last())
        // Nothing plays any more, so the arrows of the television take the picture's place.
        rule.onNodeWithContentDescription("أعلى").assertIsDisplayed()
    }

    @Test
    fun anIntroIsSkippedFromHere() {
        remote(tv.copy(playing = film.copy(segment = Segment(SegmentType.INTRO, 63 * 60_000L, 65 * 60_000L))))
        shoot("remote-intro-phone")
        rule.onNodeWithText("تخطي المقدمة").performScrollTo().performClick()
        assertEquals(Order.Seek(65 * 60_000L), last())
        rule.onNodeWithText("تخطي المقدمة").assertDoesNotExist()
    }

    @Test
    fun theArrowsTakeThePlaceOfThePicture() {
        remote(tv)
        rule.onNodeWithText("الأسهم").performScrollTo().performClick()
        rule.waitForIdle()
        shoot("remote-arrows-phone")
        rule.onNodeWithContentDescription("يمين").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(Order.Key(RemoteKey.RIGHT), last())
        rule.onNodeWithContentDescription("موافق").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(Order.Key(RemoteKey.OK), last())
        rule.onNodeWithText("كتابة").performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performTextInput("ربيع")
        rule.waitForIdle()
        shoot("remote-type-phone", dialog = true)
        rule.onNodeWithText("إرسال").performClick()
        assertEquals(Order.Text("ربيع"), last())
    }

    @Test
    fun saysWhenThereIsNothingToSteer() {
        remote(browser)
        shoot("remote-idle-phone")
        rule.onNodeWithText("لا يعرض شيئًا الآن").assertIsDisplayed()
        rule.runOnIdle { seen = Seen(browser, Contact.GONE) }
        rule.onNodeWithText("لم يعد هذا الجهاز متصلًا").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = LANDSCAPE)
    fun onAPhoneOnItsSide() {
        remote(tv, refused = true)
        shoot("remote-landscape")
        rule.onNodeWithText("إيقاف").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = TV)
    fun fromTheTelevision() {
        remote(tv)
        rule.onNodeWithContentDescription("موضع التشغيل").assertIsFocused()
        shoot("remote-tv")
    }

    private var list by mutableStateOf<Load<List<Device>>>(Load.Ok(listOf(tv, browser)))

    @Test
    fun listsTheOtherDevices() {
        show { DevicesContent(Loaded(list) {}, {}, {}) }
        rule.waitForIdle()
        shoot("devices-phone")
        rule.onNodeWithText("يعرض", substring = true).assertIsDisplayed()
        rule.runOnIdle { list = Load.Ok(emptyList()) }
        rule.onNodeWithText("لم يُعثر على جهاز آخر").assertIsDisplayed()
        shoot("devices-none-phone")
    }

    @Test
    fun screensStandBehindTheAppsAndNeverMoveThem() {
        val cast = Device("cast:1", "Chromecast الصالة", "Chromecast", DeviceKind.TV)
        val dlna = Device("dlna:1", "BRAVIA 4K", "DLNA", DeviceKind.TV)
        val places = mutableListOf<String>()
        fun all(server: Load<List<Device>>, near: List<Device>, searched: Boolean = false) = gather(server, near, searched, places)
        assertEquals("nothing yet says nothing", Load.Loading, all(Load.Ok(emptyList()), emptyList()))
        assertEquals(emptyList<Device>(), (all(Load.Ok(emptyList()), emptyList(), searched = true) as Load.Ok).value)
        assertEquals(listOf(cast), (all(Load.Fail("away"), listOf(cast)) as Load.Ok).value)
        list = all(Load.Ok(listOf(tv, browser)), listOf(dlna, cast))
        assertEquals("Aurel Player on a TV comes first, others keep their order", listOf(tv, cast, browser, dlna), (list as Load.Ok).value)
        show { DevicesContent(Loaded(list) {}, {}, {}) }
        rule.waitForIdle()
        shoot("devices-screens-phone")
        rule.onNodeWithText("BRAVIA 4K").assertIsDisplayed()
    }

    @Test
    fun aDlnaScreenCanHaveItsSubtitleDrawn() {
        remote(tv.copy(app = "DLNA", can = setOf(Ability.VOLUME, Ability.AUDIO, Ability.SUBTITLES, Ability.BURN)))
        rule.onNodeWithText("الترجمة").performScrollTo().performClick()
        rule.waitForIdle()
        shoot("remote-burn-phone", dialog = true)
        rule.onNodeWithText("كتابتها داخل الصورة").performClick()
        assertEquals(Order.Burn(true), last())
    }

    @Test
    @Config(qualifiers = TV)
    fun listsTheOtherDevicesOnTheTelevision() {
        show { DevicesContent(Loaded(list) {}, {}, {}) }
        rule.waitForIdle()
        shoot("devices-tv")
    }
}

/** Another device in the frame around every page, and in the menu of a title. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ElsewhereBarTest : LookTest(Look.STAGE) {
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()
    private val server = FakeServer()
    private val user = UUID(0, 1)
    private val film = SampleLibrary.charge

    @Before fun signIn() = app.client.use(Session(server.url, "Home", user, "Ram", "secret", "server"))

    @After fun signOut() {
        rule.runOnIdle { app.elsewhere.leave() }
        app.client.use(null)
        server.close()
    }

    private fun tv(playing: NowPlaying? = null) = Device("tv", "تلفاز الصالة", "Aurel Player", DeviceKind.TV, "Ram", setOf(Ability.VOLUME), playing)

    @Test
    fun theStripLeadsToTheRemote() {
        open()
        rule.runOnIdle { app.elsewhere.follow(tv(NowPlaying(film, 64 * 60_000L, paused = true))) }
        rule.waitForIdle()
        shoot("elsewhere-bar-phone")
        rule.onNodeWithText("على تلفاز الصالة", substring = true).performClick()
        rule.waitForIdle()
        rule.runOnIdle { assertEquals(Route.Remote("tv", "تلفاز الصالة"), stack.top) }
        // The page shows the same film, so the strip makes way for it.
        rule.onNodeWithText("على تلفاز الصالة", substring = true).assertDoesNotExist()
        back()
        rule.onNodeWithContentDescription("إخفاء").performClick()
        rule.runOnIdle { assertNull(app.elsewhere.seen.value) }
    }

    @Test
    fun aTitleIsSentToTheTelevisionFromItsMenu() {
        server.on(
            "GET /Sessions",
            """[{"Id":"tv","DeviceId":"other","DeviceName":"تلفاز الصالة","Client":"Aurel Player","UserId":"$user","UserName":"Ram","LastActivityDate":"2026-12-22T10:00:00Z","LastPlaybackCheckIn":"2026-12-22T10:00:00Z",
            "IsActive":true,"SupportsMediaControl":true,"SupportsRemoteControl":true,"HasCustomDeviceName":false,"PlayableMediaTypes":["Video"],"SupportedCommands":["MoveUp","Select"]}]""",
        ).on("POST /Sessions/tv/Playing")
        open()
        openPage(film)
        rule.onNodeWithContentDescription("المزيد").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("تشغيل على جهاز آخر").performScrollTo().performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("تلفاز الصالة").fetchSemanticsNodes().isNotEmpty() }
        shoot("elsewhere-pick-phone", dialog = true)
        rule.onNodeWithText("تلفاز الصالة").performClick()
        rule.waitUntil(10_000) { app.elsewhere.seen.value != null }
        assertEquals((film.positionMs * 10_000).toString(), server.last("/Sessions/tv/Playing").one("startpositionticks"))
        rule.waitForIdle()
        rule.onNode(isDialog()).assertDoesNotExist()
        rule.onNodeWithText("يفتح على تلفاز الصالة", substring = true).assertIsDisplayed()
    }
}
