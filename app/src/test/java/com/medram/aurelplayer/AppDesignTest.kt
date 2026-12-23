package com.medram.aurelplayer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.AppParts
import com.medram.aurelplayer.core.Library
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.core.UiSettings
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.BackStack
import com.medram.aurelplayer.ui.BottomBar
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.looks.BarDesignScreen
import com.medram.aurelplayer.ui.looks.LibraryDesignScreen
import com.medram.aurelplayer.ui.looks.PagesDesignScreen
import com.medram.aurelplayer.ui.screens.LibrariesContent
import com.medram.aurelplayer.ui.screens.LibraryGrid
import com.medram.aurelplayer.ui.screens.LibraryResults
import com.medram.aurelplayer.ui.screens.Load
import com.medram.aurelplayer.ui.screens.Loaded
import com.medram.aurelplayer.ui.screens.SettingsPartScreen
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The pages where the app's own look is chosen piece by piece, and what the pieces do to the pages themselves. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppDesignTest {
    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<AurelApp>()
    private val gone = mutableListOf<Route>()
    private val actions = Actions({}, { _, _ -> }, { _, _ -> }, { gone += it })

    @Before fun seed() {
        SampleLibrary.seed()
        runBlocking { app.settings.saveSession(Session("http://127.0.0.1:1/k/${"k".repeat(32)}", "المنزل", UUID(0, 1), "سلمى", "aurel-link", "server")) }
    }

    @After fun reset() = runBlocking {
        app.settings.updateUi { UiSettings() }
        app.settings.clearSession()
    }

    /** The app's own theme, which follows what is chosen. */
    private fun show(content: @Composable () -> Unit) {
        rule.setContent {
            val ui by app.ui.collectAsState()
            AurelTheme(ui.look, ui.face, ui.app) {
                Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                    Box(if (television()) Modifier.padding(horizontal = 32.dp, vertical = 16.dp) else Modifier) { content() }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun shoot(name: String) {
        SampleLibrary.shoot(rule, name, false)
        assertEquals("cut off in $name", emptyList<String>(), rule.cutTexts())
    }

    private fun pick(text: String, n: Int = 0, what: (UiSettings) -> Boolean) {
        rule.onAllNodesWithText(text)[n].performScrollTo().performClick()
        rule.waitUntil(5_000) { what(app.ui.value) }
        rule.waitForIdle()
    }

    private fun sample(words: String) = rule.onNodeWithContentDescription(words)
    private fun picture(words: String) = sample(words).captureToImage().asAndroidBitmap()

    @Test fun everySubjectHasItsPage() {
        show { SettingsPartScreen("LOOK", actions) {} }
        for (name in listOf("الواجهة", "الشريط السفلي", "المكتبات")) rule.onNodeWithText(name).performClick()
        assertEquals(listOf(Route.Looks, Route.BarLooks, Route.LibraryLooks), gone)
    }

    @Test @Config(qualifiers = TV) fun aTelevisionHasNoBarBelow() {
        show { SettingsPartScreen("LOOK", actions) {} }
        rule.onNodeWithText("المكتبات").assertExists()
        rule.onNodeWithText("الشريط السفلي").assertDoesNotExist()
    }

    @Test fun thePagesChangeInSightAndGoBack() {
        val words = "الصفحات كما ستظهر"
        show { PagesDesignScreen(null) }
        shoot("app-pages-stage-phone")
        val top = sample(words).getUnclippedBoundsInRoot().top
        val before = picture(words)
        pick("الجدار") { it.look == Look.WALL }
        shoot("app-pages-wall-phone")
        assertFalse("the arrangement is not seen", before.sameAs(picture(words)))
        val wall = picture(words)
        rule.onNodeWithContentDescription("أزرق ليلي").performScrollTo().performClick()
        rule.waitUntil(5_000) { app.ui.value.app.ground == 0xFF0B1424 }
        rule.onNodeWithContentDescription("استدارة الزوايا: أكثر").performScrollTo().performClick()
        rule.waitUntil(5_000) { app.ui.value.app.corner == 2 }
        rule.waitForIdle()
        assertFalse("the colour is not seen", wall.sameAs(picture(words)))
        assertEquals("the sample moved away", top, sample(words).getUnclippedBoundsInRoot().top)
        shoot("app-pages-blue-phone")
        pick("إعادة الشكل الأصلي") { it.app == AppParts() }
        assertEquals("the arrangement is no piece to take back", Look.WALL, app.ui.value.look)
    }

    @Test fun everyArrangementIsDrawnSmall() {
        show { PagesDesignScreen(null) }
        for ((name, look) in listOf("الفهرس" to Look.INDEX, "الليلة" to Look.TONIGHT, "الكلاسيكية" to Look.CLASSIC)) {
            pick(name) { it.look == look }
            // The names of the index run out of its page on purpose.
            SampleLibrary.shoot(rule, "app-pages-${look.name.lowercase()}-phone", false)
            assertTrue(sample("الصفحات كما ستظهر").getUnclippedBoundsInRoot().let { it.bottom > it.top })
        }
    }

    @Test fun theIndexStandsOnTheBlurredPictureOfItsTitle() {
        val words = "الصفحات كما ستظهر"
        show { PagesDesignScreen(null) }
        rule.onNodeWithText("صورة العمل مموّهة").assertDoesNotExist()
        pick("الفهرس") { it.look == Look.INDEX }
        pick("صورة العمل مموّهة") { it.app.blur }
        rule.onNodeWithText("صورة العمل مموّهة").assertIsSelected()
        SampleLibrary.shoot(rule, "app-pages-blur-phone", false)
        // A colour takes its place.
        rule.onNodeWithContentDescription("أسود").performScrollTo().performClick()
        rule.waitUntil(5_000) { app.ui.value.app.run { ground == 0xFF000000 } }
        pick("تتبع الترتيب") { it.app == AppParts() }
        assertTrue(sample(words).getUnclippedBoundsInRoot().let { it.bottom > it.top })
    }

    @Test fun theBarIsChosenPieceByPiece() {
        val words = "الشريط كما سيظهر"
        show { BarDesignScreen(null) }
        shoot("app-bar-phone")
        var last = picture(words)
        fun seen(what: String) = picture(words).let { assertFalse("$what is not seen", last.sameAs(it)); last = it }
        rule.onNodeWithText("الأطراف").assertDoesNotExist()
        pick("عائم") { it.app.bar == AppParts.Bar.FLOAT }
        seen("the floating bar")
        pick("للكل") { it.app.barNames == AppParts.Names.ALL }
        seen("the names")
        pick("كلاهما") { it.app.places == AppParts.Places.BOTH }
        seen("the fifth place")
        pick("خلفية") { it.app.barMark == AppParts.Mark.FILL }
        seen("the mark")
        shoot("app-bar-float-phone")
        pick("أبيض") { it.app.barGround == AppParts.BarGround.WHITE }
        pick("مدمج") { it.app.bar == AppParts.Bar.ISLAND }
        pick("للصفحة المفتوحة") { it.app.barNames == AppParts.Names.OPEN }
        seen("the compact bar")
        shoot("app-bar-island-phone")
        pick("إعادة الشكل الأصلي") { it.app == AppParts() }
    }

    @Test fun theLibrariesAreChosenPieceByPiece() {
        val words = "المكتبات كما ستظهر"
        show { LibraryDesignScreen(null) }
        shoot("app-libraries-phone")
        var last = picture(words)
        fun seen(what: String) = picture(words).let { assertFalse("$what is not seen", last.sameAs(it)); last = it }
        pick("مربع") { it.app.tiles == AppParts.Tiles.SQUARE }
        seen("the squares")
        pick("فوق الصورة") { it.app.tileName == AppParts.TileName.OVER }
        seen("the names on the pictures")
        pick("صور عريضة") { it.app.titles == AppParts.Titles.STILLS }
        seen("the wide pictures")
        shoot("app-libraries-stills-phone")
        pick("قائمة", 1) { it.app.titles == AppParts.Titles.LIST }
        seen("the list")
        rule.onNodeWithText("علامة المشاهدة وعدد الحلقات الباقية").assertDoesNotExist()
        shoot("app-libraries-list-phone")
    }

    @Test @Config(qualifiers = TV) fun theRemoteChoosesPagesAndNeverEntersTheSample() {
        show { PagesDesignScreen(null) }
        rule.onNodeWithText("المسرح").assertIsFocused()
        shoot("app-pages-tv")
        rule.press("LO")
        rule.waitUntil(5_000) { app.ui.value.look == Look.WALL }
        rule.waitForIdle()
        shoot("app-pages-wall-tv")
        rule.press("LLLLLLLRRRRRRRR")
        assertEquals("the remote left the choices", 1, rule.onAllNodes(isFocused()).fetchSemanticsNodes().size)
        rule.onNodeWithText("المسرح").assertIsFocused()
    }

    @Test @Config(qualifiers = TV) fun theLibrariesOnATelevision() {
        show { LibraryDesignScreen(null) }
        rule.onNodeWithText("عريض").assertIsFocused()
        shoot("app-libraries-tv")
    }

    @Test @Config(qualifiers = "ar-w320dp-h620dp-xhdpi") fun theBarFitsASmallPhone() = whole("small") { BarDesignScreen(null) }
    @Test @Config(qualifiers = "en-w360dp-h780dp-xhdpi", fontScale = 1.3f) fun theLibrariesFitLargeEnglishLetters() = whole("large") { LibraryDesignScreen(null) }
    @Test @Config(qualifiers = "ar-w844dp-h390dp-land-xhdpi") fun theBarOfAPhoneHeldSideways() { show { BarDesignScreen(null) }; shoot("app-bar-sideways") }

    private fun whole(size: String, page: @Composable () -> Unit) {
        show(page)
        for (n in 1..4) { shoot("app-design-$size-$n"); rule.onRoot().performTouchInput { swipeUp() } }
    }

    // The pieces on the pages themselves.

    private fun bar(parts: AppParts, look: Look = Look.STAGE, open: Route = Route.Home): BackStack {
        val stack = BackStack(mutableStateListOf(open))
        rule.setContent { AurelTheme(look, null, parts) { Box { Aurel.bg.let { page -> BottomBar(stack) { page } } } } }
        rule.waitForIdle()
        return stack
    }

    @Test fun bothPlacesOfTheBarLeadToTheirPages() {
        val stack = bar(AppParts(places = AppParts.Places.BOTH, barNames = AppParts.Names.ALL, bar = AppParts.Bar.ISLAND))
        rule.onNodeWithText("المفضلة").performClick()
        rule.runOnIdle { assertEquals(Route.Favorites, stack.top) }
        rule.onNodeWithText("المكتبة").performClick()
        rule.runOnIdle { assertEquals(Route.Libraries, stack.top) }
        rule.onNodeWithText("المكتبة").assertIsSelected()
    }

    @Test fun withoutChoicesTheBarGoesWithTheDesign() {
        bar(AppParts(), Look.CLASSIC)
        rule.onNodeWithText("المفضلة").assertIsDisplayed()
        rule.onNodeWithText("المكتبة").assertDoesNotExist()
    }

    @Test fun anIconAloneIsStillSaid() {
        bar(AppParts())
        rule.onNodeWithText("المكتبة").assertDoesNotExist()
        rule.onNodeWithContentDescription("المكتبة").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "ar-w320dp-h620dp-xhdpi", fontScale = 1.3f) fun fivePlacesWithNamesFitASmallPhone() {
        bar(AppParts(places = AppParts.Places.BOTH, barNames = AppParts.Names.ALL, bar = AppParts.Bar.ISLAND, barMark = AppParts.Mark.FILL))
        SampleLibrary.shoot(rule, "bar-five-small", false)
        val wide = rule.onNodeWithTag("bar").getUnclippedBoundsInRoot()
        assertTrue("the bar leaves the screen", wide.left >= 0.dp && wide.right <= 320.dp)
        assertEquals(emptyList<String>(), rule.cutTexts())
    }

    @Test fun aLibraryWithoutAWrittenNameIsStillSaid() {
        val films = Library(UUID(3, 3), "الأفلام", "movies", "file:///none")
        rule.setContent {
            AurelTheme(Look.STAGE, null, AppParts(tileName = AppParts.TileName.NONE)) { LibrariesContent(Loaded(Load.Ok(listOf(films))) {}, actions) }
        }
        rule.onNodeWithText("الأفلام").assertDoesNotExist()
        rule.onNodeWithContentDescription("الأفلام").assertIsDisplayed()
        // A sign alone would not say where it leads.
        rule.onNodeWithText("المفضلة").assertIsDisplayed()
    }

    @Test fun aCoverWithoutItsNameIsStillSaid() {
        val results = LibraryResults().apply { items += SampleLibrary.sintel; total = 1 }
        rule.setContent { AurelTheme(Look.STAGE, null, AppParts(caption = AppParts.Caption.NONE)) { LibraryGrid(results, false, actions, "", onRetry = {}) } }
        rule.onNodeWithText(SampleLibrary.sintel.name).assertDoesNotExist()
        rule.onNodeWithContentDescription(SampleLibrary.sintel.name).assertIsDisplayed()
    }
}
