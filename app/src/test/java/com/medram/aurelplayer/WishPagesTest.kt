package com.medram.aurelplayer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Arrival
import com.medram.aurelplayer.core.Arrivals
import com.medram.aurelplayer.core.Awaited
import com.medram.aurelplayer.core.AwaitedList
import com.medram.aurelplayer.core.Host
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Refusal
import com.medram.aurelplayer.core.Refused
import com.medram.aurelplayer.core.Running
import com.medram.aurelplayer.core.ServerPart
import com.medram.aurelplayer.core.ServerStatus
import com.medram.aurelplayer.core.Stage
import com.medram.aurelplayer.core.Standing
import com.medram.aurelplayer.core.Wish
import com.medram.aurelplayer.core.WishDetails
import com.medram.aurelplayer.core.WishSeason
import com.medram.aurelplayer.core.Wishes
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.looks.DOT
import com.medram.aurelplayer.ui.looks.wallClock
import com.medram.aurelplayer.ui.screens.DiscoverContent
import com.medram.aurelplayer.ui.screens.LibrariesContent
import com.medram.aurelplayer.ui.screens.Load
import com.medram.aurelplayer.ui.screens.Loaded
import com.medram.aurelplayer.ui.screens.PairingPanel
import com.medram.aurelplayer.ui.screens.RequestsContent
import com.medram.aurelplayer.ui.screens.ServerContent
import com.medram.aurelplayer.ui.screens.Shelved
import com.medram.aurelplayer.ui.screens.WishContent
import com.medram.aurelplayer.ui.screens.WishEdits
import com.medram.aurelplayer.ui.screens.WishResults
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The pages for titles outside the library: finding them, asking for them and following them until they are here. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WishPagesTest {
    @get:Rule val rule = createComposeRule()
    private val asked = mutableListOf<String>()
    private var refuse: Refusal? = null
    private val owner = Host.Aurel("5.3.02", asks = true, rules = true)
    private val guest = Host.Aurel("5.3.02", asks = true, rules = false)
    private val actions = Actions({ asked += "open ${it.name}" }, { _, _ -> }, { _, _ -> }, { asked += "$it" })

    private fun note(what: String) {
        refuse?.let { throw Refused(it) }
        asked += what
    }

    private val edits = WishEdits(
        ask = { wish, had, part, seasons -> note("ask ${wish.name} $had ${seasons.ifEmpty { part }}") }, searchAgain = { note("search $it") }, takeBack = { note("take back $it") },
        another = { note("another ${it.id}") }, cancel = { note("cancel ${it.id}") },
    )

    private fun wish(item: Item, year: String = "${item.year}", standing: Standing = Standing.NONE, series: Boolean = false) = Wish(
        "tt${item.name.hashCode().toUInt()}", series, item.name, year, 8.4f, listOf("Drama", "Sci-Fi"), item.overview.orEmpty(), item.posterUrl, item.backdropUrl, standing,
    )

    private val film = WishDetails(
        wish(SampleLibrary.singularity), minutes = 132, certification = "PG-13", cast = listOf("Colin Levy", "Hjalti Hjálmarsson", "Beau Gerbrands"), directors = listOf("Pablo Vazquez"), trailer = "UXqq0ZvbOnk",
        logoUrl = SampleLibrary.singularity.logoUrl,
    )
    private val series = WishDetails(
        wish(SampleLibrary.llama, "2013–2024", series = true), certification = "TV-G", cast = listOf("Pablo Vazquez"), trailer = "UXqq0ZvbOnk", logoUrl = SampleLibrary.llama.logoUrl,
        seasons = listOf(WishSeason(1, 10, 10, 0, false, "2013"), WishSeason(2, 8, 8, 0, false, "2016"), WishSeason(3, 8, 3, 0, false, "2024")),
    )
    private var details by mutableStateOf(film)
    private var coming by mutableStateOf(emptyList<Arrival>())

    @Before fun seed() {
        SampleLibrary.seed()
        val at = LocalDate.of(2026, 12, 22).atTime(20, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        wallClock = { at }
    }

    @After fun freeClock() { wallClock = System::currentTimeMillis }

    private fun show(look: Look = Look.STAGE, own: Boolean = false, content: @Composable () -> Unit) {
        rule.setContent {
            AurelTheme(look) {
                Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                    Box(if (television() && !own) Modifier.padding(horizontal = 32.dp, vertical = 16.dp) else Modifier) { content() }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun page(shown: WishDetails, host: Host = owner, look: Look = Look.STAGE, whole: Boolean = true, failure: String? = null, stay: Boolean = false) {
        details = shown
        show(look, own = true) { WishContent(details, whole, failure, coming, host, stay, edits, actions, { asked += "reload" }) {} }
    }

    private fun shoot(name: String, dialog: Boolean = false) = SampleLibrary.shoot(rule, name, dialog)
    private fun last() = rule.runOnIdle { asked.last() }
    private fun inWindow(text: String) = rule.onNode(hasText(text) and hasAnyAncestor(isDialog()))

    // ---- Finding ----

    private val world = with(SampleLibrary) { listOf(singularity, wingIt, fright, agent, coffee, elephants, bunny, spring, hero, steel, sintel, charge) }
        .mapIndexed { i, it -> wish(it, standing = if (i == 2) Standing.HERE else if (i == 4) Standing.WANTED else Standing.NONE) }

    private fun discover(answer: suspend (Shelved, Int) -> Wishes = { _, from -> Wishes(if (from == 0) world else emptyList()) }): () -> Shelved {
        var shelf by mutableStateOf(Shelved())
        val all = mutableMapOf<Shelved, WishResults>()
        show { DiscoverContent(shelf, { shelf = it }, all.getOrPut(shelf) { WishResults() }, actions, {}) { from -> answer(shelf, from) } }
        rule.waitForIdle()
        return { shelf }
    }

    @Test
    fun discoverLeadsToATitle() {
        discover()
        shoot("discover-phone")
        rule.onAllNodesWithContentDescription("في المكتبة", useUnmergedTree = true).onFirst().assertExists()
        rule.onAllNodesWithContentDescription("مطلوب", useUnmergedTree = true).onFirst().assertExists()
        rule.onNodeWithText("ارتجال").performClick()
        assertEquals("Wish(imdb=${world[1].imdb}, series=false, name=ارتجال, stay=false)", last())
    }

    @Test
    fun theListsAreNarrowedByGenreOrYear() {
        val shelf = discover()
        rule.onNodeWithText("النوع").performClick()
        rule.waitForIdle()
        shoot("discover-genre-phone", dialog = true)
        inWindow("رعب").performClick()
        rule.waitForIdle()
        assertEquals(Shelved(genre = "Horror"), shelf())
        // The best of a genre, and the same for series.
        rule.onNodeWithText("الأعلى تقييمًا").performClick()
        rule.onNodeWithText("مسلسلات").performClick()
        rule.waitForIdle()
        assertEquals("series=true, catalog=RATED, genre=Horror, year=null", "$${shelf()}".substringAfter('(').removeSuffix(")"))
        rule.onNodeWithText("الجديد").assertDoesNotExist()
        rule.onNodeWithText("السنة").performClick()
        rule.waitForIdle()
        shoot("discover-year-phone", dialog = true)
        inWindow("2019").performClick()
        rule.waitForIdle()
        assertEquals("2019", shelf().word)
        rule.onNodeWithText("رعب").assertDoesNotExist()
        rule.onAllNodesWithText("2019").onFirst().assertIsSelected()
        // Back to the lists by name the year is gone, and the genre is still there.
        rule.onNodeWithText("الشائع").performClick()
        rule.waitForIdle()
        assertEquals("Horror", shelf().word)
    }

    @Test
    fun theNextPageComesWhileScrolling() {
        val starts = mutableListOf<Int>()
        discover { _, from ->
            starts += from
            Wishes((from until from + 40).map { Wish("tt$it", false, "عنوان $it") }, (from + 40).takeIf { it < 120 })
        }
        assertEquals(listOf(0), starts)
        rule.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("عنوان", substring = true))).performScrollToNode(hasText("عنوان 30", substring = true))
        rule.waitForIdle()
        assertEquals(listOf(0, 40), starts)
    }

    @Test
    fun aListThatFailsSaysWhyAndIsAskedAgain() {
        var broken = true
        discover { _, _ -> if (broken) error("لا يوجد إنترنت عند الخادم.") else Wishes(world) }
        rule.onNodeWithText("لا يوجد إنترنت عند الخادم.").assertExists()
        broken = false
        rule.onNodeWithText("إعادة المحاولة").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("ارتجال").assertExists()
    }

    @Test
    @Config(qualifiers = TV)
    fun theRemoteWalksTheLists() {
        val shelf = discover()
        rule.onNodeWithText("التفرّد").assertIsFocused()
        shoot("discover-tv")
        rule.press("U")
        rule.press("O")
        rule.waitForIdle()
        shoot("discover-chips-tv")
        rule.onNodeWithText("الشائع").assertIsFocused()
        rule.press("LO")
        rule.waitForIdle()
        assertEquals("RATED", shelf().catalog.name)
        // The list changes under the chip, which keeps the remote.
        rule.onNodeWithText("الأعلى تقييمًا").assertIsFocused()
    }

    // ---- Asking ----

    @Test
    fun aFilmIsAskedForAtOnce() {
        page(film)
        shoot("wish-film-phone")
        rule.onNodeWithText("طلب الفيلم").performClick()
        rule.waitForIdle()
        assertEquals(listOf("ask التفرّد 0 ALL", "reload"), asked.toList())
        rule.onNodeWithText("طُلب. تجده في «الطلبات» حتى يصل.").assertExists()
        rule.runOnIdle { details = film.copy(wish = film.wish.copy(standing = Standing.WANTED)) }
        rule.onNodeWithText("متابعة الطلب").performClick()
        assertEquals("Requests", last())
        rule.onNodeWithText("إلغاء الطلب").performClick()
        rule.waitForIdle()
        rule.onNode(hasText("يتوقف البحث عن «التفرّد»، ويبقى في المكتبة ما وصل منه.")).assertExists()
    }

    @Test
    fun aRefusalIsPutIntoWords() {
        refuse = Refusal.OFF
        page(film)
        rule.onNodeWithText("طلب الفيلم").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("الخدمة المسؤولة عن ذلك متوقفة. شغّلها من Aurel Server ثم أعد المحاولة.").assertExists()
        rule.onNodeWithText("طلب الفيلم").assertExists()
    }

    @Test
    fun aDownloadIsFollowedOnTheTitlesPage() {
        coming = listOf(Arrival(4, "radarr", false, film.wish.imdb, film.wish.name, progress = 0.42f, bytes = 4_200_000_000, leftMs = 12 * 60_000L, stage = Stage.MOVING))
        page(film.copy(wish = film.wish.copy(standing = Standing.WANTED)), guest)
        shoot("wish-coming-phone")
        rule.onNodeWithText("42%${DOT}باقي 12 د$DOT⁨4.2\u00A0GB⁩").assertExists()
        // Only the owner takes a request back.
        rule.onNodeWithText("إلغاء الطلب").assertDoesNotExist()
        rule.onNodeWithText("بحث من جديد").performClick()
        rule.waitForIdle()
        assertEquals("search ${film.wish.imdb}", asked.first())
    }

    @Test
    fun aFilmThatIsNotOutSaysWhen() {
        page(film.copy(ready = false, home = LocalDate.of(2027, 3, 3).toEpochDay()))
        rule.onNodeWithText("يصدر للمنازل في 3 مارس 2027").assertExists()
    }

    @Test
    fun aSeriesIsAskedForInParts() {
        page(series)
        shoot("wish-series-phone")
        rule.onNodeWithText("طلب المسلسل").performClick()
        rule.waitForIdle()
        shoot("wish-parts-phone", dialog = true)
        inWindow("أحدث موسم").assertExists()
        inWindow("اختيار مواسم").performClick()
        rule.waitForIdle()
        inWindow("الموسم 1").performClick()
        inWindow("الموسم 3").performClick().assertIsOn()
        shoot("wish-seasons-phone", dialog = true)
        inWindow("طلب موسمين").performClick()
        rule.waitForIdle()
        assertEquals("ask كامينانديس 0 [1, 3]", asked.first())
    }

    @Test
    fun whatIsHereOfASeriesIsNotAskedForAgain() {
        val some = series.copy(
            wish = series.wish.copy(standing = Standing.WANTED), item = UUID(0, 5),
            seasons = listOf(WishSeason(1, 10, 10, 10, true, "2013"), WishSeason(2, 8, 8, 3, true, "2016"), WishSeason(3, 8, 3, 0, false, "2024")), next = LocalDate.of(2026, 12, 27).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        )
        page(some, stay = true)
        shoot("wish-more-phone")
        rule.onNodeWithText("في المكتبة 13 من 21${DOT}الحلقة القادمة 27 ديسمبر").assertExists()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("الموسم 3"))
        rule.onNodeWithText("الموسم 3").performClick()
        rule.waitForIdle()
        inWindow("طلب هذا الموسم").performClick()
        rule.waitForIdle()
        assertEquals("ask كامينانديس 13 [3]", asked.first())
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("طلب المزيد"))
        rule.onNodeWithText("طلب المزيد").performClick()
        rule.waitForIdle()
        inWindow("الموسم 1").assertIsNotEnabled()
        inWindow("الموسم 2").assertIsNotEnabled()
    }

    @Test
    fun whoMayNotAskOnlyReads() {
        page(film, Host.Aurel("5.3.02", asks = false, rules = false))
        rule.onNodeWithText("طلب الفيلم").assertDoesNotExist()
        rule.onNodeWithText("الإعلان").assertExists()
    }

    @Test
    @Config(qualifiers = TV)
    fun theRemoteAsksForASeries() {
        page(series)
        rule.onNodeWithText("طلب المسلسل").assertIsFocused()
        shoot("wish-series-tv")
        rule.press("O")
        rule.waitForIdle()
        shoot("wish-parts-tv", dialog = true)
        inWindow("كل المواسم").assertIsFocused()
        rule.press("O", dialog = true)
        rule.waitForIdle()
        assertEquals("ask كامينانديس 0 ALL", asked.first())
        rule.press("DDDD")
        rule.waitForIdle()
        shoot("wish-seasons-tv")
        rule.onNodeWithText("الموسم 3").assertIsFocused()
        rule.press("UUUU")
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        shoot("wish-back-up-tv")
        rule.onNodeWithText("طلب المسلسل").assertIsFocused()
    }

    /** What the lists really have: long English stories, and names without a logo. */
    private val foreign = film.copy(
        wish = film.wish.copy(
            name = "The Assassination of Jesse James by the Coward Robert Ford", year = "2007", genres = listOf("Biography", "Crime", "Drama"),
            overview = "Robert Ford, who has idolized Jesse James since childhood, tries hard to join the reforming gang of the Missouri outlaw, but gradually becomes resentful of the bandit leader. " +
                "As the gang falls apart and the reward grows, the two men watch each other across one long winter.",
        ),
        logoUrl = null, minutes = 160,
    )

    @Test fun aLongNameAndStoryFitAPhone() {
        page(foreign)
        shoot("wish-long-phone")
    }

    @Test @Config(qualifiers = TV) fun aLongNameAndStoryFitATelevision() {
        page(foreign)
        shoot("wish-long-tv")
    }

    @Test @Config(qualifiers = LANDSCAPE) fun aLongNameAndStoryFitAPhoneOnItsSide() {
        page(foreign, look = Look.WALL)
        shoot("wish-long-landscape")
        rule.onNodeWithText("طلب الفيلم").assertIsDisplayed()
        rule.onNodeWithText("الإعلان").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "en-w390dp-h844dp-xhdpi") fun theSameInEnglish() {
        page(series.copy(wish = series.wish.copy(standing = Standing.WANTED), seasons = series.seasons.map { it.copy(have = 1) }), stay = true)
        shoot("wish-more-en-phone")
        rule.onNodeWithText("In the library: 3 of 21").assertExists()
    }

    @Test
    fun everyLookSetsThePageItsOwnWay() {
        var look by mutableStateOf(Look.WALL)
        rule.setContent {
            AurelTheme(look) { Surface { WishContent(series, true, null, emptyList(), owner, false, edits, actions, {}) {} } }
        }
        for (each in listOf(Look.WALL, Look.INDEX, Look.TONIGHT, Look.CLASSIC)) {
            rule.runOnIdle { look = each }
            rule.waitForIdle()
            shoot("wish-${each.name.lowercase()}-phone")
            rule.onNodeWithText("طلب المسلسل").assertExists()
        }
    }

    // ---- Following ----

    private val onTheWay = listOf(
        Arrival(1, "radarr", false, "tt1", "التفرّد", "2026", progress = 0.42f, bytes = 4_200_000_000, leftMs = 12 * 60_000L, stage = Stage.MOVING, posterUrl = SampleLibrary.singularity.posterUrl),
        Arrival(2, "sonarr", true, "tt2", "كامينانديس", season = 2, episodes = (1..8).toList(), progress = 0.1f, bytes = 9_800_000_000, stage = Stage.WAITING, posterUrl = SampleLibrary.llama.posterUrl),
        Arrival(3, "sonarr", true, "tt3", "يوميات دويبز", season = 1, episodes = listOf(4), episode = "الفناء", progress = 0.7f, stage = Stage.STUCK, posterUrl = SampleLibrary.dweebs.posterUrl),
    )
    private val waitedFor = listOf(
        Awaited(false, "tt4", "ربيع", "2019", SampleLibrary.spring.posterUrl, ready = false, home = LocalDate.of(2027, 3, 3).toEpochDay()),
        Awaited(true, "tt5", "العميل 327", posterUrl = SampleLibrary.agent.posterUrl, have = 12, aired = 30),
        Awaited(true, "tt2", "كامينانديس", have = 0, aired = 10),
        Awaited(false, "tt6", "مشوار القهوة", posterUrl = SampleLibrary.coffee.posterUrl),
    )

    private fun requests(coming: List<Arrival> = onTheWay, waiting: List<Awaited>? = waitedFor, host: Host = owner, whole: Boolean = true) = show {
        RequestsContent(
            Loaded(Load.Ok(Arrivals(coming, whole))) { asked += "arrivals" }, waiting?.let { Loaded(Load.Ok(AwaitedList(it))) { asked += "awaited" } }, host, edits, actions,
        ) {}
    }

    @Test
    fun requestsTellWhatIsOnItsWay() {
        requests()
        shoot("requests-phone")
        rule.onNodeWithText("الموسم 2${DOT}الحلقات 1–8", substring = true).assertExists()
        // On its way already, so it is not named again below.
        rule.onNodeWithText("كامينانديس").assertExists()
        rule.onNodeWithText("في المكتبة 12 من 30").assertExists()
        rule.onNodeWithText("كامينانديس").performClick()
        rule.waitForIdle()
        shoot("requests-held-phone", dialog = true)
        inWindow("البحث عن نسخة أخرى").performClick()
        rule.waitForIdle()
        assertEquals(listOf("another 2", "arrivals", "awaited"), asked.toList())
        rule.onNode(isDialog()).assertDoesNotExist()
        rule.onNodeWithText("ربيع").performClick()
        assertEquals("Wish(imdb=tt4, series=false, name=ربيع, stay=false)", last())
    }

    @Test
    fun aGuestOnlyLooksForItAgain() {
        requests(host = guest)
        rule.onNodeWithText("التفرّد").performClick()
        assertEquals("Wish(imdb=tt1, series=false, name=التفرّد, stay=false)", last())
        rule.onNodeWithText("مشوار القهوة").performTouchInput { longClick() }
        rule.waitForIdle()
        inWindow("إلغاء الطلب").assertDoesNotExist()
        inWindow("البحث من جديد").performClick()
        rule.waitForIdle()
        assertEquals("search tt6", asked[1])
        rule.onNode(hasText("يُبحث عنه الآن", substring = true)).assertExists()
    }

    @Test
    fun aRequestIsTakenBackAfterAskingOnce() {
        requests()
        rule.onNodeWithText("مشوار القهوة").performTouchInput { longClick() }
        rule.waitForIdle()
        inWindow("إلغاء الطلب").performClick()
        rule.waitForIdle()
        shoot("requests-take-back-phone", dialog = true)
        assertEquals(emptyList<String>(), asked.toList())
        rule.onAllNodesWithText("إلغاء الطلب").onLast().performClick()
        rule.waitForIdle()
        assertEquals("take back tt6", asked.first())
    }

    @Test
    fun emptyRequestsLeadToDiscover() {
        requests(emptyList(), emptyList(), whole = false)
        shoot("requests-none-phone")
        rule.onNodeWithText("جزء من الخادم لم يجب، فقد ينقص شيء هنا.").assertExists()
        rule.onNodeWithText("اكتشف").performClick()
        assertEquals("Discover", last())
    }

    @Test
    @Config(qualifiers = TV)
    fun theRemoteWalksTheRequests() {
        requests()
        rule.onNodeWithText("التفرّد").assertIsFocused()
        shoot("requests-tv")
        rule.press("O")
        rule.waitForIdle()
        inWindow("التفاصيل").assertIsFocused()
        shoot("requests-held-tv", dialog = true)
    }

    // ---- The server ----

    private val status = ServerStatus(
        "5.3.02", listOf(ServerPart("radarr", Running.ON), ServerPart("sonarr", Running.ON), ServerPart("prowlarr", Running.OFF), ServerPart("transmission", Running.STARTING)), 48_200_000_000, 256_000_000_000,
    )

    @Test
    fun theServerShowsItsRoomAndStartsAService() {
        show { ServerContent(owner, status, actions, { asked += "open server" }, {}) { note("start $it") } }
        shoot("server-phone")
        rule.onNodeWithText("المتاح ⁨48.2\u00A0GB⁩ من ⁨256.0\u00A0GB⁩").assertExists()
        rule.onNodeWithText("الأفلام").performClick()
        rule.waitForIdle()
        assertEquals("one that runs is left alone", emptyList<String>(), asked.toList())
        rule.onNodeWithText("مواقع البحث").performClick()
        rule.waitForIdle()
        assertEquals("start prowlarr", last())
        rule.onNodeWithText("الطلبات").performClick()
        assertEquals("Requests", last())
        rule.onNodeWithText("فتح Aurel Server").performClick()
        assertEquals("open server", last())
    }

    @Test
    fun anOldServerIsToldToUpdate() {
        show { ServerContent(Host.Old("5.3.01"), null, actions, {}, {}) {} }
        shoot("server-old-phone")
        rule.onNode(hasText("5.3.02 أو أحدث", substring = true)).assertExists()
        rule.onNodeWithText("اكتشف").assertDoesNotExist()
    }

    @Test
    fun theLibraryAndItsPairingKnowTheServer() {
        var page by mutableStateOf(0)
        show {
            if (page == 0) LibrariesContent(Loaded(Load.Ok(SampleLibrary.home.libraries)) {}, actions, owner)
            else Column(Modifier.padding(16.dp)) { PairingPanel("482913", "server", shown = true) }
        }
        shoot("libraries-asks-phone")
        rule.onNodeWithText("اكتشف").performClick()
        rule.onNodeWithText("الطلبات").performClick()
        assertEquals(listOf("Discover", "Requests"), rule.runOnIdle { asked.toList() })
        page = 1
        rule.waitForIdle()
        shoot("pairing-shown-phone")
        rule.onNodeWithText("Aurel Server", substring = true).assertExists()
    }

    @Test
    @Config(qualifiers = TV)
    fun theServerOnATelevision() {
        show { ServerContent(owner, status, actions, null, {}) { note("start $it") } }
        rule.onNodeWithText("الطلبات").assertIsFocused()
        // Looking for something new is for the phone.
        rule.onNodeWithText("اكتشف").assertDoesNotExist()
        shoot("server-tv")
    }
}
