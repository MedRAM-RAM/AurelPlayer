package com.medram.aurelplayer

import com.medram.aurelplayer.ui.looks.LookShell
import com.medram.aurelplayer.ui.looks.applyDesign
import com.medram.aurelplayer.ui.Footed
import com.medram.aurelplayer.ui.PageOf
import com.medram.aurelplayer.ui.LocalFoot
import androidx.compose.foundation.layout.fillMaxSize
import com.medram.aurelplayer.ui.ClassicShell
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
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
import androidx.compose.ui.test.assertIsNotEnabled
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
import com.medram.aurelplayer.core.PlayerParts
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
import com.medram.aurelplayer.ui.looks.TitleDesignScreen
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
        rule.onNodeWithText(app.getString(R.string.design_apply)).performClick()
        rule.waitUntil(5_000) { what(app.ui.value) }
        rule.waitForIdle()
    }

    private fun sample(words: String) = rule.onNodeWithContentDescription(words)
    private fun picture(words: String) = sample(words).captureToImage().asAndroidBitmap()

    @Test fun applyCommitsAndDiscardLeavesTheStoredLookAlone() {
        val stack = BackStack(mutableStateListOf(Route.Settings, Route.Looks))
        show { PagesDesignScreen(null, stack) }
        val apply = rule.onNodeWithText("تطبيق")
        apply.assertIsNotEnabled()
        rule.onNodeWithText("الفهرس").performClick()
        rule.waitForIdle()
        assertEquals(Look.CLASSIC, runBlocking { app.settings.currentUi().look })
        apply.performClick()
        rule.waitUntil(5000) { app.ui.value.look == Look.INDEX }
        apply.assertIsNotEnabled()
        rule.onNodeWithText("الجدار").performClick()
        rule.runOnIdle { stack.selectTab(Route.Home) }
        rule.onNodeWithText("تجاهل").performClick()
        rule.runOnIdle { assertEquals(Route.Home, stack.top) }
        assertEquals(Look.INDEX, runBlocking { app.settings.currentUi().look })
    }

    @Test fun previewAndApplyTitlePages() {
        show { TitleDesignScreen(null) }
        rule.onNodeWithText("تطبيق").assertIsNotEnabled()
        rule.onNodeWithText("بانوراما").performClick().assertIsSelected()
        rule.onNodeWithText("زجاج").performClick().assertIsSelected()
        rule.onNodeWithText(app.getString(R.string.size_large)).performScrollTo().performClick()
        for (option in listOf(R.string.detail_logo, R.string.detail_cards, R.string.detail_pin)) {
            rule.onNodeWithText(app.getString(option)).performScrollTo().performClick()
        }
        assertEquals(null, runBlocking { app.settings.currentUi() }.app.details)
        SampleLibrary.shoot(rule, "title-editor")
        rule.onNodeWithText("تطبيق").performClick()
        val expected = AppParts.TitleDesign(AppParts.TitleLayout.GLASS, PlayerParts.Size.LARGE, logo = false, pin = true, cards = true)
        rule.waitUntil(5000) { app.ui.value.app.details == expected }
        assertEquals(expected, runBlocking { app.settings.currentUi() }.app.details)
        rule.onNodeWithText(app.getString(R.string.player_look_reset)).performScrollTo().performClick()
        rule.onNodeWithText("تطبيق").performClick()
        rule.waitUntil(5000) { app.ui.value.app.details == null }
    }

    @Test @Config(qualifiers = TV) fun titlePagesWithRemote() {
        show { TitleDesignScreen(null) }
        rule.onNodeWithText("سينما").assertIsFocused()
        rule.press("LO")
        rule.onNodeWithText("زجاج").assertIsSelected()
        rule.onNodeWithText(app.getString(R.string.detail_pin)).assertDoesNotExist()
        SampleLibrary.shoot(rule, "title-editor-tv")
    }

    @Test fun everySubjectHasItsPage() {
        show { SettingsPartScreen("LOOK", actions) {} }
        for (name in listOf("الواجهة", "صفحة العرض", "الشريط السفلي", "المكتبات")) rule.onNodeWithText(name).performClick()
        assertEquals(listOf(Route.Looks, Route.TitleLooks, Route.BarLooks, Route.LibraryLooks), gone)
    }

    @Test @Config(qualifiers = TV) fun aTelevisionHasItsBarUnderAnotherName() {
        show { SettingsPartScreen("LOOK", actions) {} }
        rule.onNodeWithText("الشريط السفلي").assertDoesNotExist()
        rule.onNodeWithText("شريط التطبيق").performClick()
        assertEquals(listOf<Route>(Route.BarLooks), gone)
    }

    @Test @Config(qualifiers = TV) fun theBarOfATelevisionStandsOnAnySide() {
        val words = "الشريط كما سيظهر"
        runBlocking { app.settings.updateUi { UiSettings(look = Look.CLASSIC) } }
        show { BarDesignScreen(null) }
        shoot("app-bar-tv")
        var last = picture(words)
        fun seen(what: String) = picture(words).let { assertFalse("$what is not seen", last.sameAs(it)); last = it }
        for ((name, side) in listOf("أسفل" to AppParts.Side.BOTTOM, "أعلى" to AppParts.Side.TOP, "يسار" to AppParts.Side.END)) {
            pick(name) { it.app.barSide == side }
            seen(name)
        }
        pick("أسفل") { it.app.barSide == AppParts.Side.BOTTOM }
        pick("عائم") { it.app.bar == AppParts.Bar.FLOAT }
        seen("the floating bar")
        rule.onNodeWithContentDescription("الحجم: أكثر").performScrollTo().performClick()
        rule.onNodeWithText(app.getString(R.string.design_apply)).performClick()
        rule.waitUntil(5_000) { app.ui.value.app.barScale == 110 }
        rule.waitForIdle()
        seen("the size")
        shoot("app-bar-floating-tv")
    }

    @Test @Config(qualifiers = TV) fun televisionBarStylesCanBePreviewedAndApplied() {
        runBlocking { app.settings.updateUi { UiSettings(look = Look.WALL) } }
        rule.waitUntil(5_000) { app.ui.value.look == Look.WALL }
        show { BarDesignScreen(null) }
        rule.onNodeWithText("الموضع").assertDoesNotExist()
        val preview = "الشريط كما سيظهر"
        var before = picture(preview)
        for ((name, style) in listOf("جانبي متوسّع" to AppParts.TvBar.SIDE, "سفلي عائم" to AppParts.TvBar.FLOATING, "علوي مصغّر" to AppParts.TvBar.TOP)) {
            pick(name) { it.app.tvBar == style }
            val after = picture(preview)
            assertFalse(name, before.sameAs(after))
            before = after
        }
        rule.onNodeWithContentDescription("الحجم: أكثر").performScrollTo().performClick()
        rule.onNodeWithText(app.getString(R.string.design_apply)).performClick()
        rule.waitUntil(5_000) { app.ui.value.app.barScale == 110 }
        shoot("app-bar-stage-tv")
    }

    @Test fun thePagesChangeInSightAndGoBack() {
        val words = "الصفحات كما ستظهر"
        show { PagesDesignScreen(null) }
        pick("الفهرس") { it.look == Look.INDEX }
        val top = sample(words).getUnclippedBoundsInRoot().top
        val before = picture(words)
        pick("الجدار") { it.look == Look.WALL }
        shoot("app-pages-wall-phone")
        assertFalse("the arrangement is not seen", before.sameAs(picture(words)))
        val wall = picture(words)
        rule.onNodeWithContentDescription("أزرق ليلي").performScrollTo().performClick()
        rule.onNodeWithText(app.getString(R.string.design_apply)).performClick()
        rule.waitUntil(5_000) { app.ui.value.app.ground == 0xFF0B1424 }
        rule.onNodeWithContentDescription("استدارة الزوايا: أكثر").performScrollTo().performClick()
        rule.onNodeWithText(app.getString(R.string.design_apply)).performClick()
        rule.waitUntil(5_000) { app.ui.value.app.corner == 2 }
        rule.waitForIdle()
        assertFalse("the colour is not seen", wall.sameAs(picture(words)))
        assertEquals("the sample moved away", top, sample(words).getUnclippedBoundsInRoot().top)
        shoot("app-pages-blue-phone")
        pick("إعادة الشكل الأصلي") { it.app == AppParts() }
        assertEquals("the arrangement is no piece to take back", Look.WALL, app.ui.value.look)
    }

    @Test fun posterAndWideCardSizeInTheInterfaceEditor() {
        show { PagesDesignScreen(null) }
        val words = "الصفحات كما ستظهر"
        val normal = picture(words)
        rule.onNodeWithText(app.getString(R.string.pages_card_size)).performScrollTo()
        pick("كبير") { it.app.classicCards == PlayerParts.Size.LARGE }
        assertFalse(normal.sameAs(picture(words)))
        SampleLibrary.shoot(rule, "classic-cards-large")
        pick("صغير") { it.app.classicCards == PlayerParts.Size.SMALL }
        assertEquals(PlayerParts.Size.SMALL, runBlocking { app.settings.currentUi().app.cardsFor(Look.CLASSIC) })
    }

    @Test fun everyArrangementIsDrawnSmall() {
        show { PagesDesignScreen(null) }
        for ((name, look) in listOf("الفهرس" to Look.INDEX, "الكلاسيكية" to Look.CLASSIC)) {
            pick(name) { it.look == look }
            // The names of the index run out of its page on purpose.
            SampleLibrary.shoot(rule, "app-pages-${look.name.lowercase()}-phone", false)
            assertTrue(sample("الصفحات كما ستظهر").getUnclippedBoundsInRoot().let { it.bottom > it.top })
        }
    }

    @Test @Config(qualifiers = TV) fun blurRtl() = blurRange(true)
    @Test @Config(qualifiers = "en-w960dp-h540dp-land-television-xhdpi") fun blurLtr() = blurRange(false)

    private fun blurRange(rtl: Boolean) {
        runBlocking { app.settings.updateUi { it.copy(look = Look.INDEX) } }
        rule.waitUntil(5000) { app.ui.value.look == Look.INDEX }
        show { PagesDesignScreen(null) }
        val suffix = if (rtl) "rtl" else "ltr"
        fun adjust(label: String, step: Int, count: Int) {
            repeat(count) {
                val next = app.ui.value.app.blurAmount + step
                rule.onNodeWithContentDescription(label).performScrollTo().performClick()
                rule.onNodeWithText(app.getString(R.string.design_apply)).performClick()
                rule.waitUntil(5000) { app.ui.value.app.blurAmount == next }
                rule.waitForIdle()
            }
            rule.waitForIdle()
            SampleLibrary.shoot(rule, "blur-${app.ui.value.app.blurAmount}-$suffix", false)
        }
        adjust(if (rtl) "تمويه الخلفية: أقل" else "Background blur: less", -10, 5)
        adjust(if (rtl) "تمويه الخلفية: أكثر" else "Background blur: more", 10, 10)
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
        rule.onNodeWithText(app.getString(R.string.design_apply)).performClick()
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
        pick("بعرض الشاشة") { it.app.bar == AppParts.Bar.EDGE }
        seen("the edge bar")
        pick("عائم") { it.app.bar == AppParts.Bar.FLOAT }
        seen("the floating bar")
        pick("مخفية") { it.app.barNames == AppParts.Names.NONE }
        seen("hiding names")
        pick("للكل") { it.app.barNames == AppParts.Names.ALL }
        seen("the names")
        shoot("app-bar-float-phone")
        pick("أبيض") { it.app.barGround == AppParts.BarGround.WHITE }
        pick("للصفحة المفتوحة") { it.app.barNames == AppParts.Names.OPEN }
        seen("the floating bar")
        rule.onNodeWithContentDescription("البعد عن الحافة: أكثر").performScrollTo().performClick()
        rule.onNodeWithText(app.getString(R.string.design_apply)).performClick()
        rule.waitUntil(5_000) { app.ui.value.app.barLift == 15 }
        rule.waitForIdle()
        seen("the distance")
        rule.onNodeWithContentDescription("الحجم: أقل").performScrollTo().performClick()
        rule.onNodeWithText(app.getString(R.string.design_apply)).performClick()
        rule.waitUntil(5_000) { app.ui.value.app.barScale == 90 }
        rule.waitForIdle()
        seen("the size")
        shoot("app-bar-floating-phone")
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
        runBlocking { app.settings.updateUi { UiSettings(look = Look.WALL) } }
        rule.waitUntil(5_000) { app.ui.value.look == Look.WALL }
        show { PagesDesignScreen(null) }
        rule.onNodeWithText("الجدار").assertIsFocused()
        shoot("app-pages-tv")
        rule.press("LO")
        rule.onNodeWithText(app.getString(R.string.design_apply)).performClick()
        rule.waitUntil(5_000) { app.ui.value.look == Look.INDEX }
        rule.waitForIdle()
        // Index intentionally scrolls names beyond the sample viewport.
        SampleLibrary.shoot(rule, "app-pages-index-tv", false)
        rule.press("LLLLLLLRRRRRRRR")
        assertEquals("the remote left the choices", 1, rule.onAllNodes(isFocused()).fetchSemanticsNodes().size)
        rule.onNodeWithText("الجدار").assertIsFocused()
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

    private fun bar(parts: AppParts, look: Look = Look.WALL, open: Route = Route.Home): BackStack {
        val stack = BackStack(mutableStateListOf(open))
        rule.setContent { AurelTheme(look, null, parts) { Box { Aurel.bg.let { page -> BottomBar(stack) { page } } } } }
        rule.waitForIdle()
        return stack
    }

    /** The whole app in one arrangement, with a floating bar lying over it. */
    private fun shell(look: Look) {
        val stack = BackStack(mutableStateListOf(Route.Home))
        rule.setContent {
            AurelTheme(look, null, AppParts(bar = AppParts.Bar.FLOAT, barLift = 20)) {
                Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                    val saved = rememberSaveableStateHolder()
                    if (look == Look.CLASSIC) ClassicShell(stack, actions, saved, false) {} else LookShell(stack, actions, saved, false) {}
                }
            }
        }
        rule.waitForIdle()
    }

    @Test fun staleDraftDoesNotOverwriteOtherEditors() = runBlocking {
        val draft = UiSettings(app = AppParts(barLift = 35))
        app.settings.updateUi { it.copy(app = it.app.copy(corner = 12, tiles = AppParts.Tiles.LIST), playerLook = Look.INDEX) }
        app.saveDesign { it.applyDesign(R.string.set_bar, draft) }.await()
        val stored = app.settings.currentUi()
        assertEquals(AppParts(barLift = 35, corner = 12, tiles = AppParts.Tiles.LIST), stored.app)
        assertEquals(Look.INDEX, stored.playerLook)
    }

    @Test fun floatingWithPlayback() {
        val stack = BackStack(mutableStateListOf(Route.Home))
        val playing = androidx.compose.runtime.mutableStateOf(false)
        var foot = 0.dp
        rule.setContent {
            AurelTheme(Look.WALL, null, AppParts(bar = AppParts.Bar.FLOAT, barGround = AppParts.BarGround.PAGE)) {
                val page = Aurel.bg
                Surface(Modifier.fillMaxSize(), color = page) {
                    Footed(stack, { page }, strips = {
                        if (playing.value) Strip("Sintel", null, true, 0.4f, "Close", onOpen = {}, onToggle = {}, onClose = {})
                    }) {
                        foot = LocalFoot.current
                        PageOf(stack.top, stack, actions)
                    }
                }
            }
        }
        for ((name, route) in listOf("home" to Route.Home, "library" to Route.Libraries,
            "title" to Route.Detail(SampleLibrary.sintel.id.toString()), "settings" to Route.Settings)) {
            rule.runOnIdle { stack.selectTab(route); playing.value = false }
            rule.waitForIdle()
            val base = foot
            val bounds = rule.onNodeWithTag("bar").getUnclippedBoundsInRoot()
            SampleLibrary.shoot(rule, "floating-$name")
            rule.runOnIdle { playing.value = true }
            rule.waitForIdle()
            SampleLibrary.shoot(rule, "floating-$name-mini")
            assertTrue(foot > base)
            assertEquals(bounds, rule.onNodeWithTag("bar").getUnclippedBoundsInRoot())
        }
    }

    @Test fun thePageGoesOnBehindAFloatingBar() {
        shell(Look.CLASSIC)
        SampleLibrary.shoot(rule, "foot-classic", false)
        repeat(4) { rule.onRoot().performTouchInput { swipeUp() }; rule.waitForIdle() }
        SampleLibrary.shoot(rule, "foot-classic-end", false)
        val bar = rule.onNodeWithTag("bar").getUnclippedBoundsInRoot()
        val screen = rule.onRoot().getUnclippedBoundsInRoot()
        assertEquals("the distance that was chosen", 20f, (screen.bottom - bar.bottom).value, 1f)
        val last = rule.onAllNodesWithText("2017").fetchSemanticsNodes().maxOf { it.boundsInRoot.bottom } / rule.density.density
        assertTrue("the end of the page stays hidden: $last under ${bar.top}", last <= bar.top.value)
    }

    @Test fun theWallIsClearOfAFloatingBar() { shell(Look.WALL); SampleLibrary.shoot(rule, "foot-wall", false) }
    @Test fun theIndexIsClearOfAFloatingBar() { shell(Look.INDEX); SampleLibrary.shoot(rule, "foot-index", false) }

    @Test fun libraryReplacesFavoritesInTheBar() {
        val stack = bar(AppParts(barNames = AppParts.Names.ALL, bar = AppParts.Bar.FLOAT))
        rule.onNodeWithText("المفضلة").assertDoesNotExist()
        rule.onNodeWithText("المكتبة").performClick()
        rule.runOnIdle { assertEquals(Route.Libraries, stack.top) }
        rule.onNodeWithText("المكتبة").assertIsSelected()
    }

    @Test fun withoutChoicesTheBarGoesWithTheDesign() {
        bar(AppParts(), Look.CLASSIC)
        rule.onNodeWithText("المفضلة").assertDoesNotExist()
        // Home leads to the libraries from the bar only.
        rule.onNodeWithText("المكتبة").assertIsDisplayed()
    }

    @Test fun anIconAloneIsStillSaid() {
        bar(AppParts())
        rule.onNodeWithText("المكتبة").assertDoesNotExist()
        rule.onNodeWithContentDescription("المكتبة").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "ar-w320dp-h620dp-xhdpi", fontScale = 1.3f) fun fourPlacesWithNamesFitASmallPhone() {
        bar(AppParts(barNames = AppParts.Names.ALL, bar = AppParts.Bar.FLOAT))
        SampleLibrary.shoot(rule, "bar-four-small", false)
        val wide = rule.onNodeWithTag("bar").getUnclippedBoundsInRoot()
        assertTrue("the bar leaves the screen", wide.left >= 0.dp && wide.right <= 320.dp)
        assertEquals(emptyList<String>(), rule.cutTexts())
    }

    @Test fun aLibraryWithoutAWrittenNameIsStillSaid() {
        val films = Library(UUID(3, 3), "الأفلام", "movies", "file:///none")
        rule.setContent {
            AurelTheme(Look.WALL, null, AppParts(tileName = AppParts.TileName.NONE)) { LibrariesContent(Loaded(Load.Ok(listOf(films))) {}, actions) }
        }
        rule.onNodeWithText("الأفلام").assertDoesNotExist()
        rule.onNodeWithContentDescription("الأفلام").assertIsDisplayed()
        // A sign alone would not say where it leads.
        rule.onNodeWithText("المفضلة").assertIsDisplayed()
    }

    @Test fun aCoverWithoutItsNameIsStillSaid() {
        val results = LibraryResults().apply { items += SampleLibrary.sintel; total = 1 }
        rule.setContent { AurelTheme(Look.WALL, null, AppParts(caption = AppParts.Caption.NONE)) { LibraryGrid(results, false, actions, "", onRetry = {}) } }
        rule.onNodeWithText(SampleLibrary.sintel.name).assertDoesNotExist()
        rule.onNodeWithContentDescription(SampleLibrary.sintel.name).assertIsDisplayed()
    }

    @Test @Config(qualifiers = "ar-w390dp-h844dp-xhdpi") fun editorsarPhone() = editors("arPhone")

    @Test @Config(qualifiers = "en-w390dp-h844dp-xhdpi") fun editorsenPhone() = editors("enPhone")

    @Test @Config(qualifiers = "ar-w960dp-h540dp-land-television-xhdpi") fun editorsarTV() = editors("arTV")

    @Test @Config(qualifiers = "en-w960dp-h540dp-land-television-xhdpi") fun editorsenTV() = editors("enTV")

    @Test fun editorCoordinates() {
        val page = androidx.compose.runtime.mutableStateOf(0)
        show {
            androidx.compose.runtime.key(page.value) {
                when (page.value) {
                    0 -> PagesDesignScreen(null)
                    1 -> BarDesignScreen(null)
                    2 -> LibraryDesignScreen(null)
                    else -> com.medram.aurelplayer.ui.looks.PlayerDesignScreen(null)
                }
            }
        }
        val cases = listOf(
            Triple("pages", "الفهرس", listOf("الألوان", "الصور", "الخط")),
            Triple("bar", "بعرض الشاشة", listOf("الشكل", "الأزرار")),
            Triple("libraries", "قائمة", listOf("داخل المكتبة")),
            Triple("player", "مخفي", listOf("شريط التقدّم", "الوقت", "الأزرار")),
        )
        cases.forEachIndexed { i, (name, choice, labels) ->
            rule.runOnIdle { page.value = i }
            rule.waitForIdle()
            val chip = rule.onAllNodesWithText(choice)[0].performScrollTo()
            fun positions() = labels.map { rule.onAllNodesWithText(it)[0].getUnclippedBoundsInRoot().top }
            SampleLibrary.shoot(rule, "editor-$name-before")
            val before = positions()
            chip.performClick()
            rule.waitForIdle()
            SampleLibrary.shoot(rule, "editor-$name-after")
            assertEquals(name, before, positions())
        }
    }

    private fun editors(size: String) {
        val current = androidx.compose.runtime.mutableStateOf(0)
        show {
            androidx.compose.runtime.key(current.value) {
                when (current.value) {
                    0 -> PagesDesignScreen(null)
                    1 -> BarDesignScreen(null)
                    2 -> LibraryDesignScreen(null)
                    else -> com.medram.aurelplayer.ui.looks.PlayerDesignScreen(null)
                }
            }
        }
        listOf("pages", "bar", "libraries", "player").forEachIndexed { i, name ->
            rule.runOnIdle { current.value = i }
            rule.waitForIdle()
            rule.onNodeWithText(app.getString(R.string.design_apply)).assertIsDisplayed()
            SampleLibrary.shoot(rule, "apply-$size-$name", false)
        }
    }
}
