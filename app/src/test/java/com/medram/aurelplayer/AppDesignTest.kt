package com.medram.aurelplayer

import androidx.compose.ui.test.onAllNodesWithContentDescription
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
import androidx.compose.ui.graphics.Color
import com.medram.aurelplayer.ui.screens.ScreenCache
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
import com.medram.aurelplayer.core.AppParts.TitleLayout
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.PlayerParts
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.core.UiSettings
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.BackStack
import com.medram.aurelplayer.ui.BottomBar
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.looks.PagesDesignScreen
import com.medram.aurelplayer.ui.looks.TitleDesignScreen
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
            AurelTheme(ui.look, ui.app) {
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
        rule.onAllNodesWithContentDescription(text)[n].performScrollTo().performClick()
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
        rule.onNodeWithContentDescription("الفهرس").performClick()
        rule.waitForIdle()
        assertEquals(Look.CLASSIC, runBlocking { app.settings.currentUi().look })
        apply.performClick()
        rule.waitUntil(5000) { app.ui.value.look == Look.INDEX }
        apply.assertIsNotEnabled()
        rule.onNodeWithContentDescription("الجدار").performClick()
        rule.runOnIdle { stack.selectTab(Route.Home) }
        rule.onNodeWithText("تجاهل").performClick()
        rule.runOnIdle { assertEquals(Route.Home, stack.top) }
        assertEquals(Look.INDEX, runBlocking { app.settings.currentUi().look })
    }

    @Test fun previewAndApplyTitlePages() {
        show { TitleDesignScreen(null) }
        rule.onNodeWithText("تطبيق").assertIsNotEnabled()
        rule.onNodeWithContentDescription("سينما").assertIsSelected()
        rule.onNodeWithContentDescription("بانوراما").performClick().assertIsSelected()
        assertEquals(TitleLayout.CINEMA, runBlocking { app.settings.currentUi() }.app.layout)
        SampleLibrary.shoot(rule, "title-editor")
        rule.onNodeWithText("تطبيق").performClick()
        rule.waitUntil(5000) { app.ui.value.app.layout == TitleLayout.PANORAMA }
        assertEquals(AppParts(layout = TitleLayout.PANORAMA), runBlocking { app.settings.currentUi() }.app)
    }

    @Test @Config(qualifiers = TV) fun titlePagesWithRemote() {
        show { TitleDesignScreen(null) }
        rule.onNodeWithContentDescription("سينما").assertIsFocused()
        rule.press("LO")
        rule.onNodeWithContentDescription("بانوراما").assertIsSelected()
        SampleLibrary.shoot(rule, "title-editor-tv")
    }

    @Test fun everySubjectHasItsPage() {
        show { SettingsPartScreen("LOOK", actions) {} }
        for (name in listOf("الواجهة", "صفحة العرض", "المشغّل")) rule.onNodeWithText(name).performClick()
        assertEquals(listOf(Route.Looks, Route.TitleLooks, Route.PlayerLooks), gone)
        // The classic home has nothing to order.
        rule.onNodeWithText(app.getString(R.string.set_home_rows)).assertDoesNotExist()
    }

    @Test fun oneSwitchForMovementInEveryDesign() {
        show { SettingsPartScreen("LOOK", actions) {} }
        for (look in Look.entries) {
            runBlocking { app.settings.updateUi { UiSettings(look = look) } }
            rule.waitUntil(5_000) { app.ui.value == UiSettings(look = look) }
            rule.onNodeWithText("الحركة").performScrollTo().performClick()
            rule.waitUntil(5_000) { !app.ui.value.app.living }
        }
    }



    @Test @Config(qualifiers = TV) fun televisionBarStylesCanBePreviewedAndApplied() {
        show { PagesDesignScreen(null) }
        rule.onNodeWithContentDescription("خط ضوء").assertDoesNotExist()
        val preview = "الصفحات كما ستظهر"
        var before = picture(preview)
        for ((name, style) in listOf("جانبي متوسّع" to AppParts.TvBar.SIDE, "سفلي عائم" to AppParts.TvBar.FLOATING, "صور" to AppParts.TvBar.PICTURES, "علوي مصغّر" to AppParts.TvBar.TOP)) {
            pick(name) { it.app.tvBar == style }
            val after = picture(preview)
            assertFalse(name, before.sameAs(after))
            before = after
        }
        shoot("app-bar-stage-tv")
    }

    @Test fun theBarAndTheLibraryAreOnTheSamePage() {
        val words = "الصفحات كما ستظهر"
        show { PagesDesignScreen(null) }
        var last = picture(words)
        fun seen(what: String) = picture(words).let { assertFalse("$what is not seen", last.sameAs(it)); last = it }
        pick("خط ضوء") { it.app.bar == AppParts.Bar.LIGHT }
        seen("the edge bar")
        pick("صور عريضة") { it.app.titles == AppParts.Titles.STILLS }
        seen("the wide pictures")
        pick("قائمة") { it.app.titles == AppParts.Titles.LIST }
        seen("the list")
        shoot("app-pages-list-phone")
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
        rule.onNodeWithContentDescription("كبير").performScrollTo()
        pick("كبير") { it.app.cards == PlayerParts.Size.LARGE }
        assertFalse(normal.sameAs(picture(words)))
        SampleLibrary.shoot(rule, "classic-cards-large")
        pick("صغير") { it.app.cards == PlayerParts.Size.SMALL }
        assertEquals(PlayerParts.Size.SMALL, runBlocking { app.settings.currentUi().app.cards })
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






    @Test @Config(qualifiers = TV) fun theRemoteChoosesPagesAndNeverEntersTheSample() {
        runBlocking { app.settings.updateUi { UiSettings(look = Look.WALL) } }
        rule.waitUntil(5_000) { app.ui.value.look == Look.WALL }
        show { PagesDesignScreen(null) }
        rule.onNodeWithContentDescription("الجدار").assertIsFocused()
        shoot("app-pages-tv")
        rule.press("LO")
        rule.onNodeWithText(app.getString(R.string.design_apply)).performClick()
        rule.waitUntil(5_000) { app.ui.value.look == Look.INDEX }
        rule.waitForIdle()
        // Index intentionally scrolls names beyond the sample viewport.
        SampleLibrary.shoot(rule, "app-pages-index-tv", false)
        rule.press("LLLLLLLRRRRRRRR")
        assertEquals("the remote left the choices", 1, rule.onAllNodes(isFocused()).fetchSemanticsNodes().size)
        rule.onNodeWithContentDescription("الكلاسيكية").assertIsFocused()
    }



    @Test @Config(qualifiers = "ar-w320dp-h620dp-xhdpi") fun thePageFitsASmallPhone() = whole("small") { PagesDesignScreen(null) }
    @Test @Config(qualifiers = "en-w360dp-h780dp-xhdpi", fontScale = 1.3f) fun thePageFitsLargeEnglishLetters() = whole("large") { PagesDesignScreen(null) }
    @Test @Config(qualifiers = "ar-w844dp-h390dp-land-xhdpi") fun thePageOfAPhoneHeldSideways() { show { PagesDesignScreen(null) }; shoot("app-pages-sideways") }

    private fun whole(size: String, page: @Composable () -> Unit) {
        show(page)
        for (n in 1..4) { shoot("app-design-$size-$n"); rule.onRoot().performTouchInput { swipeUp() } }
    }

    // The pieces on the pages themselves.

    private fun bar(parts: AppParts, look: Look = Look.WALL, open: Route = Route.Home): BackStack {
        val stack = BackStack(mutableStateListOf(open))
        rule.setContent { AurelTheme(look, parts) { Box { Aurel.bg.let { page -> BottomBar(stack) { page } } } } }
        rule.waitForIdle()
        return stack
    }

    /** The whole app in one arrangement, with a floating bar lying over it. */
    private fun shell(look: Look) {
        val stack = BackStack(mutableStateListOf(Route.Home))
        rule.setContent {
            AurelTheme(look, AppParts()) {
                Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                    val saved = rememberSaveableStateHolder()
                    if (look == Look.CLASSIC) ClassicShell(stack, actions, saved, false) {} else LookShell(stack, actions, saved, false) {}
                }
            }
        }
        rule.waitForIdle()
    }

    @Test fun staleDraftDoesNotOverwriteOtherEditors() = runBlocking {
        val draft = UiSettings(look = Look.WALL, app = AppParts(ground = 0xFF000000))
        app.settings.updateUi { it.copy(player = PlayerParts.of(Look.INDEX), app = it.app.copy(layout = TitleLayout.PANORAMA, living = false)) }
        app.saveDesign { it.applyDesign(R.string.set_look, draft) }.await()
        val stored = app.settings.currentUi()
        assertEquals(Look.WALL, stored.look)
        assertEquals(AppParts(ground = 0xFF000000, layout = TitleLayout.PANORAMA, living = false), stored.app)
        assertEquals(PlayerParts.of(Look.INDEX), stored.player)
    }

    @Test fun floatingWithPlayback() {
        val stack = BackStack(mutableStateListOf(Route.Home))
        val playing = androidx.compose.runtime.mutableStateOf(false)
        var foot = 0.dp
        rule.setContent {
            AurelTheme(Look.WALL, AppParts()) {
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
        assertEquals("the distance of every design", 10f, (screen.bottom - bar.bottom).value, 1f)
        val last = rule.onAllNodesWithText("2017").fetchSemanticsNodes().maxOf { it.boundsInRoot.bottom } / rule.density.density
        assertTrue("the end of the page stays hidden: $last under ${bar.top}", last <= bar.top.value)
    }

    /** The colour of the featured title once stayed behind the settings until the home page was gone. */
    @Test fun theColourOfHomeLeavesWithTheTap() {
        val sintel = SampleLibrary.sintel.copy(backdropUrl = "http://127.0.0.1:1/b.jpg")
        ScreenCache.put("home", SampleLibrary.home.copy(latest = listOf(SampleLibrary.films to listOf(sintel))))
        shell(Look.CLASSIC)
        val plain = Color(0xFF09090B)
        fun corner() = rule.onRoot().captureToImage().asAndroidBitmap().let { Color(it.getPixel(it.width - 4, it.height * 3 / 4)) }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
        assertTrue("home has no colour of its own", corner() != plain)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("الإعدادات").performClick()
        // Each step draws, as a screen does: what is drawn is what the next colour starts from.
        val seen = List(6) { rule.mainClock.advanceTimeBy(50); corner() }
        assertEquals("the colour stays: $seen", plain, seen.last())
    }

    @Test fun theWallIsClearOfAFloatingBar() { shell(Look.WALL); SampleLibrary.shoot(rule, "foot-wall", false) }
    @Test fun theIndexIsClearOfAFloatingBar() { shell(Look.INDEX); SampleLibrary.shoot(rule, "foot-index", false) }

    @Test fun libraryReplacesFavoritesInTheBar() {
        val stack = bar(AppParts())
        rule.onNodeWithContentDescription("المفضلة").assertDoesNotExist()
        rule.onNodeWithContentDescription("المكتبة").performClick()
        rule.runOnIdle { assertEquals(Route.Libraries, stack.top) }
        rule.onNodeWithContentDescription("المكتبة").assertIsSelected()
    }

    @Test fun withoutChoicesTheBarGoesWithTheDesign() {
        bar(AppParts(), Look.CLASSIC)
        rule.onNodeWithContentDescription("المفضلة").assertDoesNotExist()
        // Home leads to the libraries from the bar only.
        rule.onNodeWithContentDescription("المكتبة").assertIsDisplayed()
    }


    @Test @Config(qualifiers = "ar-w320dp-h620dp-xhdpi", fontScale = 1.3f) fun fourPlacesWithNamesFitASmallPhone() {
        bar(AppParts())
        SampleLibrary.shoot(rule, "bar-four-small", false)
        val wide = rule.onNodeWithTag("bar").getUnclippedBoundsInRoot()
        assertTrue("the bar leaves the screen", wide.left >= 0.dp && wide.right <= 320.dp)
        assertEquals(emptyList<String>(), rule.cutTexts())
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
                    1 -> TitleDesignScreen(null)
                    else -> com.medram.aurelplayer.ui.looks.PlayerDesignScreen(null)
                }
            }
        }
        val cases = listOf(
            Triple("pages", "الفهرس", listOf("تحدده الواجهة", "ملصقات")),
            Triple("titles", "بانوراما", listOf("سينما")),
            Triple("player", "مخفي", listOf("شريط التقدّم", "الوقت", "الأزرار")),
        )
        cases.forEachIndexed { i, (name, choice, labels) ->
            rule.runOnIdle { page.value = i }
            rule.waitForIdle()
            fun node(words: String) = if (name == "player") rule.onAllNodesWithText(words)[0] else rule.onNodeWithContentDescription(words)
            val chip = node(choice).apply { if (name != "titles") performScrollTo() }
            fun positions() = labels.map { node(it).getUnclippedBoundsInRoot().top }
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
                    1 -> TitleDesignScreen(null)
                    else -> com.medram.aurelplayer.ui.looks.PlayerDesignScreen(null)
                }
            }
        }
        listOf("pages", "titles", "player").forEachIndexed { i, name ->
            rule.runOnIdle { current.value = i }
            rule.waitForIdle()
            rule.onNodeWithText(app.getString(R.string.design_apply)).assertIsDisplayed()
            SampleLibrary.shoot(rule, "apply-$size-$name", false)
        }
    }
}
