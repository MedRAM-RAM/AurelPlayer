package com.medram.aurelplayer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Rights
import com.medram.aurelplayer.core.AurelLink
import com.medram.aurelplayer.core.PlaybackMode
import com.medram.aurelplayer.core.PlayerParts
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.core.UiSettings
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.looks.PlayerDesignScreen
import com.medram.aurelplayer.ui.screens.SettingsPartScreen
import com.medram.aurelplayer.ui.screens.SettingsScreen
import com.medram.aurelplayer.ui.screens.ScreenCache
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The settings: the list of subjects, and each subject. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsPagesTest {
    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()
    private val gone = mutableListOf<Route>()
    private val actions = Actions({}, { _, _ -> }, { _, _ -> }, { gone += it })

    @Before fun seed() {
        SampleLibrary.seed()
        runBlocking { app.settings.saveSession(Session("http://127.0.0.1:1/k/${"k".repeat(32)}", "المنزل", UUID(0, 1), "سلمى", "aurel-link", "server")) }
    }

    @After fun reset() = runBlocking {
        app.settings.updatePlayer { PlayerSettings() }
        app.settings.updateUi { UiSettings() }
        app.settings.clearSession()
    }

    private fun show(content: @Composable () -> Unit) {
        rule.setContent {
            AurelTheme(Look.STAGE) {
                Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                    Box(if (television()) Modifier.padding(horizontal = 32.dp, vertical = 16.dp) else Modifier) { content() }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun shoot(name: String, dialog: Boolean = false) {
        SampleLibrary.shoot(rule, name, dialog)
        assertEquals("cut off in $name", emptyList<String>(), rule.cutTexts())
    }

    /** A choice is written before it shows. */
    private fun becomes(what: (PlayerSettings) -> Boolean) {
        rule.waitUntil(5_000) { what(app.player.value) }
        rule.waitForIdle()
    }

    @Test fun aurelioAdminKeepsSavedServerChoicesOutOfTheSettings() {
        val session = Session("http://127.0.0.1:1/yts/k/", "Home", UUID(0, 1), "Guest", AurelLink.PLACEHOLDER_TOKEN, "server")
        val saved = PlayerSettings(maxBitrateMbps = 8, playbackMode = PlaybackMode.TRANSCODE, cinemaIntros = true)
        runBlocking {
            app.settings.saveSession(session)
            app.settings.updatePlayer { saved }
        }
        app.client.use(session)
        try {
            ScreenCache.put("rights", Rights(admin = true, openGroups = true))
            var page by mutableStateOf("")
            show { key(page) { if (page.isEmpty()) SettingsScreen(actions) else SettingsPartScreen(page, actions) {} } }
            fun line(id: Int) = rule.onNodeWithText(app.getString(id))
            line(R.string.devices).assertExists()
            line(R.string.together).assertDoesNotExist()
            rule.runOnIdle { page = "ACCOUNT" }
            line(R.string.set_sign_out).assertExists()
            line(R.string.jellyfin_title).assertDoesNotExist()
            rule.runOnIdle { page = "PLAYBACK" }
            line(R.string.set_cache).assertExists()
            for (id in listOf(R.string.set_playback_mode, R.string.set_max_quality, R.string.set_intros)) line(id).assertDoesNotExist()
            rule.runOnIdle { page = "CONTROLS" }
            line(R.string.seek_pictures).assertExists()
            line(R.string.seek_server).assertDoesNotExist()
            assertEquals(saved, runBlocking { app.settings.currentPlayer() })
        } finally {
            app.client.use(null)
        }
    }

    @Test @Config(qualifiers = TV) fun televisionNeverOffersTheBackgroundAudioSwitch() {
        show { SettingsPartScreen("SUBTITLES", actions) {} }
        rule.onNodeWithText(app.getString(R.string.set_passthrough)).assertExists()
        rule.onNodeWithText(app.getString(com.medram.aurelplayer.player.R.string.tools_background)).assertDoesNotExist()
    }

    @Test fun everySubjectOpensItsPage() {
        show { SettingsScreen(actions) }
        // The account is read from the device, which can take a moment.
        rule.waitUntil(5_000) { rule.onAllNodesWithText("سلمى").fetchSemanticsNodes().isNotEmpty() }
        shoot("settings-phone")
        rule.onNodeWithText("سلمى").performClick()
        rule.onNodeWithText("المظهر").performClick()
        rule.onNodeWithText("الترجمة والصوت").performScrollTo().performClick()
        assertEquals(listOf("ACCOUNT", "LOOK", "SUBTITLES"), gone.map { (it as Route.SettingsPage).part })
    }

    @Test
    @Config(qualifiers = TV)
    fun theRemoteSeesASubjectAsSoonAsItReachesIt() {
        show { SettingsScreen(actions) }
        rule.onNodeWithText("المظهر").assertIsFocused()
        rule.onNodeWithText("لغة التطبيق").assertExists()
        shoot("settings-tv")
        rule.press("D")
        shoot("settings-subtitles-tv")
        rule.onNodeWithText("شكل الترجمة").assertExists()
        rule.press("DD")
        rule.onNodeWithText("خطوة التقديم").assertExists()
        rule.press("L")
        rule.onNodeWithText("خطوة التقديم").assertIsFocused()
        rule.press("R")
        rule.onNodeWithText("التحكم").assertIsFocused()
    }

    @Test fun theHistoryCanBeSwitchedOff() {
        show { SettingsPartScreen("ACCOUNT", actions) {} }
        shoot("settings-account-phone")
        rule.onNodeWithText("حفظ ما أشاهده هنا").performScrollTo().performClick()
        becomes { !it.history }
        rule.waitUntil(5_000) { !app.client.history }
        rule.onNodeWithText("حفظ ما أشاهده هنا").assertIsOff()
    }

    @Test fun subtitlesAreStyledInOneTapOrPieceByPiece() {
        show { SettingsPartScreen("SUBTITLES", actions) {} }
        shoot("settings-subtitles-phone")
        rule.onNodeWithText("بخلفية").performClick()
        becomes { it.subtitleBackground && it.subtitleBoxPercent == 80 }
        shoot("settings-subtitles-boxed-phone")
        rule.onNodeWithText("سينمائي").performClick()
        becomes { !it.subtitleBackground }
        rule.onNodeWithText("سينمائي").assertIsSelected()
    }

    @Test fun theInterfaceAndThePlayerAreChosenApart() {
        show { SettingsPartScreen("LOOK", actions) {} }
        shoot("settings-look-phone")
        rule.onNodeWithText("المشغّل").performClick()
        assertEquals(Route.PlayerLooks, gone.single())
        rule.onNodeWithText("لغة التطبيق").performClick()
        shoot("settings-language-phone", dialog = true)
    }

    @Test fun spoilersAreHiddenWhenAsked() {
        show { SettingsPartScreen("LOOK", actions) {} }
        rule.onNodeWithText("إخفاء ما يحرق الأحداث").performScrollTo().performClick()
        rule.waitUntil(5_000) { app.ui.value.veil && app.client.veil }
        shoot("settings-veil-phone")
    }

    @Test
    @Config(qualifiers = TV)
    fun aTelevisionCanFollowTheFilm() {
        show { SettingsPartScreen("PLAYBACK", actions) {} }
        rule.onNodeWithText("مطابقة معدل إطارات الفيلم").performScrollTo().performClick()
        becomes { it.matchRate }
        shoot("settings-rate-tv")
    }

    /** The page as the app shows it, with the choices kept where the app keeps them. */
    private fun stageDesign() {
        runBlocking { app.settings.updateUi { it.copy(look = Look.STAGE) } }
        rule.waitUntil(5_000) { app.ui.value.look == Look.STAGE }
        design()
    }

    private fun design() = show { PlayerDesignScreen(null) }

    /** The button rests while the last change is still being written: a tap before that would be lost. It also rests when nothing is to change. */
    private fun apply(already: () -> Boolean = { false }) {
        rule.waitUntil(5_000) { already() || rule.onAllNodes(hasText("تطبيق") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("تطبيق").performClick()
    }

    private fun parts(what: (PlayerParts) -> Boolean) {
        apply { what(app.ui.value.parts) }
        rule.waitUntil(5_000) { what(app.ui.value.parts) }
        rule.waitForIdle()
    }

    private val sample get() = rule.onNodeWithContentDescription("شكل المشغّل كما سيظهر")

    /** The sample alone, held at one moment. */
    private fun picture(): android.graphics.Bitmap = sample.captureToImage().asAndroidBitmap()

    @Test fun everyPieceOfThePlayerIsChosenByItselfAndSeenAtOnce() {
        stageDesign()
        shoot("player-design-phone")
        val top = sample.getUnclippedBoundsInRoot().top
        val before = picture()
        rule.onAllNodesWithText("مخفي")[0].performScrollTo().performClick()
        parts { it == PlayerParts.of(Look.STAGE).copy(title = PlayerParts.Title.NONE) }
        rule.onNodeWithText("رقم الحلقة واسمها").assertDoesNotExist()
        assertFalse("the sample did not follow", before.sameAs(picture()))
        repeat(3) { rule.onNodeWithContentDescription("السماكة: أكثر").performScrollTo().performClick() }
        parts { it.bar == 7 }
        rule.onNodeWithText("مستقيمة").performScrollTo().performClick()
        rule.onNodeWithContentDescription("بنفسجي").performScrollTo().performClick()
        rule.onNodeWithText("المنقضي والمتبقي").performScrollTo().performClick()
        parts { it == PlayerParts.of(Look.STAGE).copy(title = PlayerParts.Title.NONE, bar = 7, round = false, barColor = 0xFFC4B5FF, time = PlayerParts.Time.LEFT) }
        shoot("player-design-own-phone")
        assertEquals("the sample stays in sight", top, sample.getUnclippedBoundsInRoot().top)
        rule.onNodeWithContentDescription("إعادة الشكل الأصلي").performScrollTo().performClick()
        apply()
        rule.waitUntil(5_000) { app.ui.value.player == null }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("إعادة الشكل الأصلي").assertDoesNotExist()
    }

    @Test fun theLogoTheNameOrBothEachInItsPlace() {
        // A logo's address is enough for the sample to have one.
        SampleLibrary.home.let { ScreenCache.put("home", it.copy(resume = it.resume.map { film -> film.copy(logoUrl = film.logoUrl ?: "file:///none") })) }
        stageDesign()
        rule.onNodeWithText("مكان الاسم").assertDoesNotExist()
        val logo = picture()
        rule.onNodeWithText("كلاهما").performScrollTo().performClick()
        parts { it == PlayerParts.of(Look.STAGE).copy(sign = PlayerParts.Sign.BOTH) }
        rule.onNodeWithText("تحت الشعار").performScrollTo().assertIsSelected()
        val both = picture()
        assertFalse("the name is not there", both.sameAs(logo))
        shoot("player-design-both-phone")
        // The logo's places come first, then the name's.
        rule.onAllNodesWithText("أعلى الجانب")[1].performScrollTo().performClick()
        parts { it == PlayerParts.of(Look.STAGE).copy(sign = PlayerParts.Sign.BOTH, name = PlayerParts.Title.SIDE) }
        assertFalse("the name did not move", picture().sameAs(both))
        rule.onNodeWithText("رقم الحلقة واسمها").performScrollTo().performClick()
        parts { !it.episode }
    }

    @Test fun aWholeFormOfThePlayerIsChosenByItsDrawing() {
        stageDesign()
        val seen = mutableListOf(picture())
        for ((name, form) in listOf("الأزرار وحدها" to PlayerParts.Form.PLAIN, "مع الشعارات" to PlayerParts.Form.LOGOS)) {
            rule.onNodeWithContentDescription(name).performScrollTo().performClick().assertIsSelected()
            parts { it == PlayerParts.of(form) }
            shoot("player-design-${form.name.lowercase()}-phone")
            seen += picture()
        }
        assertFalse("the two forms look alike", seen[1].sameAs(seen[2]))
        rule.onNodeWithContentDescription("بكرات فوق الفيلم").performScrollTo().performClick()
        parts { it.menu == PlayerParts.Menu.REELS }
        // Another form leaves the menu where it is.
        rule.onNodeWithContentDescription("مع الشعارات").performScrollTo().performClick()
        parts { it == PlayerParts.of(PlayerParts.Form.LOGOS).copy(menu = PlayerParts.Menu.REELS) }
    }

    @Test fun theHeadOfTheTimelineIsChosenByItsShape() {
        stageDesign()
        for (gone in listOf("نجمة", "قلب")) rule.onNodeWithContentDescription(gone).assertDoesNotExist()
        val seen = mutableListOf(picture())
        for ((name, knob) in listOf("حلقة" to PlayerParts.Knob.RING, "معيّن" to PlayerParts.Knob.DIAMOND, "خط" to PlayerParts.Knob.LINE)) {
            rule.onNodeWithContentDescription(name).performScrollTo().performClick()
            parts { it == PlayerParts.of(Look.STAGE).copy(knob = knob) }
            seen += picture()
        }
        for (a in seen.indices) for (b in 0 until a) assertFalse("two heads look alike", seen[a].sameAs(seen[b]))
        shoot("player-design-head-phone")
        rule.onNodeWithText("حجم الرأس").assertExists()
        rule.onNodeWithContentDescription("بلا رأس").performScrollTo().performClick()
        parts { it.knob == PlayerParts.Knob.NONE }
        rule.onNodeWithText("حجم الرأس").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = TV)
    fun theRemoteGoesThroughThePiecesAndNeverIntoTheSample() {
        stageDesign()
        rule.onNodeWithContentDescription("مع الشعارات").assertIsFocused()
        rule.press("DDR")
        rule.onNodeWithText("الاسم").assertIsFocused()
        shoot("player-design-tv")
        rule.press("RO")
        parts { it.sign == PlayerParts.Sign.LOGO }
        rule.press("LLLLLLRRRRRRRR")
        assertEquals("the remote left the choices", 1, rule.onAllNodes(isFocused()).fetchSemanticsNodes().size)
        rule.onNodeWithText("الشعار").assertIsFocused()
        shoot("player-design-side-tv")
    }

    @Test @Config(qualifiers = "ar-w844dp-h390dp-land-xhdpi") fun thePlayersPiecesOnAPhoneSideways() { design(); shoot("player-design-sideways") }

    private fun designIsNotCut(size: String) {
        design()
        for (n in 1..5) {
            shoot("player-design-$size-$n")
            rule.onRoot().performTouchInput { swipeUp() }
        }
    }

    @Test @Config(qualifiers = "ar-w320dp-h620dp-xhdpi") fun thePiecesFitOnASmallPhone() = designIsNotCut("small")
    @Test @Config(qualifiers = "en-w360dp-h780dp-xhdpi", fontScale = 1.3f) fun thePiecesFitInLargeEnglishLetters() = designIsNotCut("large")

    @Test fun theOtherSubjectsAreDrawn() {
        var part by mutableStateOf("PLAYBACK")
        show { key(part) { SettingsPartScreen(part, actions) {} } }
        shoot("settings-playback-phone")
        for (next in listOf("CONTROLS", "APP")) { rule.runOnIdle { part = next }; rule.waitForIdle(); shoot("settings-${next.lowercase()}-phone") }
        rule.onNodeWithText("التحقق", substring = true).assertExists()
    }

    /** Every page from top to bottom. */
    private fun nothingIsCut(size: String) {
        val pages = listOf("", "ACCOUNT", "LOOK", "SUBTITLES", "PLAYBACK", "CONTROLS", "APP")
        var part by mutableStateOf("")
        show { key(part) { if (part.isEmpty()) SettingsScreen(actions) else SettingsPartScreen(part, actions) {} } }
        for (next in pages) {
            rule.runOnIdle { part = next }
            shoot("settings-$size-${next.lowercase()}-1")
            for (n in 2..4) {
                rule.onRoot().performTouchInput { swipeUp() }
                shoot("settings-$size-${next.lowercase()}-$n")
            }
        }
    }

    @Test @Config(qualifiers = "ar-w320dp-h620dp-xhdpi") fun nothingIsCutOnASmallPhone() = nothingIsCut("small")
    @Test @Config(qualifiers = "en-w360dp-h780dp-xhdpi", fontScale = 1.3f) fun nothingIsCutInLargeEnglishLetters() = nothingIsCut("large")
}
