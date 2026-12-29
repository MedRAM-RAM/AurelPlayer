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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Page
import com.medram.aurelplayer.core.Standing
import com.medram.aurelplayer.core.UiSettings
import com.medram.aurelplayer.core.Wish
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.screens.Found
import com.medram.aurelplayer.ui.screens.HomeRowsContent
import com.medram.aurelplayer.ui.screens.LibraryBrowser
import com.medram.aurelplayer.ui.screens.LibraryResults
import com.medram.aurelplayer.ui.screens.Load
import com.medram.aurelplayer.ui.screens.Loaded
import com.medram.aurelplayer.ui.screens.PersonContent
import com.medram.aurelplayer.ui.screens.PlaylistContent
import com.medram.aurelplayer.ui.screens.PlaylistEdits
import com.medram.aurelplayer.ui.screens.SearchContent
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.time.LocalDate
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The pages every look shares: library, person, playlist, search and the order of the home rows. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PagesTest {
    @get:Rule val rule = createComposeRule()
    private val opened = mutableListOf<Item>()
    private val played = mutableListOf<Pair<List<String>, String>>()
    private val went = mutableListOf<Route>()
    private val actions = Actions({ opened += it }, { item, _ -> opened += item }, { _, _ -> }, { went += it }, playAll = { items, first -> played += items.map { it.name } to first.name })
    private val films = with(SampleLibrary) { listOf(singularity, wingIt, fright, agent, coffee, elephants, bunny, spring, hero, steel, sintel, charge) }

    @Before fun seed() = SampleLibrary.seed()

    private fun show(look: Look = Look.STAGE, content: @Composable () -> Unit) = rule.setContent {
        AurelTheme(look) {
            Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                // The margins these pages get from the shell.
                Box(if (television()) Modifier.padding(horizontal = 32.dp, vertical = 16.dp) else Modifier) { content() }
            }
        }
    }

    private fun shoot(name: String, dialog: Boolean = false) = SampleLibrary.shoot(rule, name, dialog)

    private fun library() = show { LibraryBrowser("الأفلام", actions, {}, choices = { SampleLibrary.choices }, shuffle = { films }) { _, _ -> Page(films, films.size) } }

    @Test
    fun removeIndividualFiltersFromTheResults() {
        library()
        rule.onNodeWithContentDescription("تصفية").performClick()
        rule.onNodeWithText("خيال علمي").performClick()
        rule.onNodeWithText("2020–2029").performClick()
        rule.onNodeWithText("عرض النتائج").performClick()
        shoot("page-library-filters")
        rule.onNodeWithText("خيال علمي").performClick()
        rule.onNodeWithText("خيال علمي").assertDoesNotExist()
        rule.onNodeWithText("2020–2029").assertIsDisplayed().performClick()
        rule.onNodeWithText("2020–2029").assertDoesNotExist()
        rule.onNodeWithContentDescription("تصفية").assertIsDisplayed()
    }

    @Test
    fun libraryOnThePhone() {
        library()
        shoot("page-library-phone")
        rule.onNodeWithContentDescription("تصفية").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("خيال علمي").performClick()
        rule.onNodeWithText("2020–2029").performClick()
        shoot("page-filter-phone", dialog = true)
    }

    @Test
    @Config(qualifiers = TV)
    fun libraryOnTheTelevision() {
        library()
        // The remote starts on the first title, not in the row of buttons above it.
        rule.onNodeWithText(SampleLibrary.singularity.name).assertIsFocused()
        shoot("page-library-tv")
        rule.press("UUL")
        rule.onNodeWithContentDescription("تصفية").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("خيال علمي").performClick()
        rule.onNodeWithText("خيال علمي").assertIsSelected()
        shoot("page-filter-tv", dialog = true)
    }

    private val levy = Item(
        UUID(7, 0), "Colin Levy", ItemKind.PERSON, overview = "مخرج وفنان مؤثرات أمريكي، أخرج «سينتل» في استوديو Blender، ثم فيلمه الطويل الأول «Skywatch».",
        since = LocalDate.of(1987, 9, 14).toEpochDay(), place = "Sarasota, Florida", posterUrl = SampleLibrary.sintel.posterUrl,
    )

    private fun person() = show { PersonContent(levy.name, levy, LibraryResults(), actions, {}) { Page(listOf(SampleLibrary.sintel, SampleLibrary.charge, SampleLibrary.agent), 3) } }

    @Test
    fun personOnThePhone() {
        person()
        rule.onNodeWithText("الميلاد:", substring = true).assertIsDisplayed()
        shoot("page-person-phone")
        rule.onNodeWithText("سينتل").performClick()
        rule.runOnIdle { assertEquals(listOf(SampleLibrary.sintel), opened) }
    }

    @Test
    @Config(qualifiers = TV)
    fun personOnTheTelevision() {
        person()
        shoot("page-person-tv")
    }

    private val edits = mutableListOf<String>()

    private fun playlist() = show {
        PlaylistContent(
            "سهرة الخميس", Loaded(Load.Ok(SampleLibrary.evenings)) {}, actions, {},
            PlaylistEdits(move = { entry, to -> edits += "$entry to $to" }, remove = { edits += "remove $it" }, rename = { edits += "rename $it" }, delete = { edits += "delete" }),
        )
    }

    @Test
    fun aPlaylistPlaysFromTheTitleThatWasTappedAndIsRearrangedFromItsMenu() {
        playlist()
        shoot("page-playlist-phone")
        rule.onNodeWithText("مشوار القهوة").performClick()
        rule.runOnIdle { assertEquals(listOf(SampleLibrary.evenings.map { it.name } to "مشوار القهوة"), played) }
        rule.onAllNodesWithContentDescription("المزيد")[0].performClick()
        rule.waitForIdle()
        shoot("page-playlist-menu-phone", dialog = true)
        rule.onNodeWithText("تغيير الاسم").performClick()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextReplacement("سهرة الجمعة")
        rule.onNodeWithText("حفظ").performClick()
        rule.runOnIdle { assertEquals(listOf("rename سهرة الجمعة"), edits) }
    }

    @Test
    @Config(qualifiers = TV)
    fun playlistOnTheTelevision() {
        playlist()
        rule.onNodeWithText("تشغيل").assertIsFocused()
        rule.press("D")
        shoot("page-playlist-tv")
        // From a title one step aside to what can be done with it.
        rule.press("DLO")
        rule.onNodeWithText("نقل للأعلى").performScrollTo().performClick()
        rule.waitForIdle()
        rule.runOnIdle { assertEquals(listOf("e1 to 0"), edits) }
    }

    @Test
    fun homeRowsMoveAndHideAndComeBack() {
        var order by mutableStateOf(emptyList<String>())
        show { HomeRowsContent(listOf(SampleLibrary.films, SampleLibrary.shows), order, {}) { order = it } }
        shoot("page-rows-phone")
        rule.onNodeWithContentDescription("إخفاء الأفلام").performClick()
        rule.onNodeWithContentDescription("نقل المسلسلات للأعلى").performClick()
        rule.waitForIdle()
        rule.runOnIdle {
            assertEquals(listOf("resume", "recent", SampleLibrary.shows.id.toString(), UiSettings.HIDDEN + SampleLibrary.films.id, "because", "suggested", "upcoming", "favorites"), order)
        }
        shoot("page-rows-changed-phone")
        rule.onNodeWithText("الترتيب المعتاد").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(emptyList<String>(), order) }
    }

    private val found = with(SampleLibrary) { Found(listOf(sintel, spring, singularity, steel), listOf(saga), episodes.take(3), listOf(levy, levy.copy(id = UUID(7, 9), name = "Pablo Vazquez", posterUrl = null))) }

    private val world = with(SampleLibrary) { listOf(hero, wingIt, fright, coffee) }.mapIndexed { i, it ->
        Wish("tt$i", false, "${it.name} الأصلي", "${it.year}", 7.7f, posterUrl = it.posterUrl, standing = if (i == 1) Standing.HERE else Standing.NONE)
    }

    private fun search(start: String, recent: List<String> = emptyList(), asks: Boolean = false, outside: List<Wish> = emptyList(), found: Found = this.found): MutableList<String> {
        val said = mutableListOf<String>()
        var query by mutableStateOf(start)
        show {
            SearchContent(
                query, { query = it }, onSearch = { said += "search $query" }, ready = true, Loaded(Load.Ok(if (query.length < 2) null else found)) {}, actions, onBack = {},
                recent = recent, onForget = { said += "forget $it" }, suggested = films.take(6), asks = asks, outside = outside,
            )
        }
        return said
    }

    @Test
    fun anEmptySearchOffersWhatWasSearchedForBefore() {
        val said = search("", recent = listOf("سينتل", "ربيع"))
        shoot("page-search-empty-phone")
        rule.onNodeWithContentDescription("نسيان ربيع").performClick()
        rule.onNodeWithText("سينتل", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performImeAction()
        rule.runOnIdle { assertEquals(listOf("forget ربيع", "search سينتل"), said) }
    }

    @Test
    fun aSearchSortsWhatItFoundByKind() {
        search("س")
        rule.onNode(hasSetTextAction()).performTextReplacement("سين")
        rule.waitForIdle()
        shoot("page-search-phone")
        rule.onNode(hasScrollToNodeAction() and hasAnyDescendant(hasText("الكل") or hasText("أشخاص"))).performScrollToNode(hasText("أشخاص"))
        rule.onNodeWithText("أشخاص").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Pablo Vazquez").assertIsDisplayed()
        rule.onNodeWithContentDescription("ربيع", substring = true).assertDoesNotExist()
        shoot("page-search-people-phone")
        rule.onNodeWithText("Colin Levy").performClick()
        rule.runOnIdle { assertEquals(listOf(levy), opened) }
    }

    @Test
    fun aSearchGoesOnOutsideTheLibrary() {
        search("سين", asks = true, outside = world)
        val all = rule.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        all.performScrollToNode(hasText("خارج مكتبتك"))
        // What the library has already was found there.
        rule.onNodeWithText("ارتجال الأصلي").assertDoesNotExist()
        all.performScrollToNode(hasText("بطل الأصلي"))
        shoot("page-search-outside-phone")
        rule.onNodeWithText("بطل الأصلي").performClick()
        rule.runOnIdle { assertEquals("Wish(imdb=tt0, series=false, name=بطل الأصلي, stay=false)", went.last().toString()) }
    }

    @Test
    fun whatTheLibraryLacksIsFoundOutside() {
        search("بطل", asks = true, outside = world, found = Found())
        shoot("page-search-only-outside-phone")
        rule.onNodeWithText("ارتجال الأصلي").assertExists()
        rule.onNodeWithText("مشوار القهوة الأصلي").assertExists()
    }

    @Test
    fun anEmptySearchLeadsToDiscover() {
        search("", recent = listOf("سينتل"), asks = true)
        shoot("page-search-discover-phone")
        rule.onNodeWithText("اكتشف").performClick()
        rule.runOnIdle { assertEquals(Route.Discover, went.last()) }
    }

    @Test
    @Config(qualifiers = TV)
    fun outsideTheLibraryOnTheTelevision() {
        search("بطل", asks = true, outside = world, found = Found())
        shoot("page-search-only-outside-tv")
    }

    @Test
    @Config(qualifiers = TV)
    fun searchOnTheTelevision() {
        search("سين")
        shoot("page-search-tv")
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-xhdpi")
    fun searchInEnglish() {
        search("sin")
        shoot("page-search-en")
    }
}
