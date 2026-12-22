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
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Coming
import com.medram.aurelplayer.core.Download
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Step
import com.medram.aurelplayer.core.Trouble
import com.medram.aurelplayer.core.Version
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.looks.DOT
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.screens.DownloadsContent
import com.medram.aurelplayer.ui.screens.Hold
import com.medram.aurelplayer.ui.screens.KeepEdits
import com.medram.aurelplayer.ui.screens.KeepPlate
import com.medram.aurelplayer.ui.screens.Keeps
import com.medram.aurelplayer.ui.screens.SettingsScreen
import com.medram.aurelplayer.ui.screens.Which
import com.medram.aurelplayer.ui.screens.offers
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The page of what this device keeps, and the plate a title is brought here with. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DownloadPagesTest {
    @get:Rule val rule = createComposeRule()
    private val asked = mutableListOf<String>()
    private var free = 48_200_000_000L

    private fun size(item: Item, gb: Double) = Version("v", "1080p", null, "mkv", (gb * 1_000_000_000).toLong(), 4_000_000, null, null, emptyList())
        .let { item.copy(versions = listOf(it)) }

    private val parts = SampleLibrary.episodes.mapIndexed { i, it -> size(it, 0.7 + i * 0.1) }
    private val edits = KeepEdits(
        keep = { ids, version -> asked += "keep ${names(ids)}${version?.let { " as $it" }.orEmpty()}" }, pause = { asked += "pause ${names(it)}" }, resume = { asked += "resume ${names(it)}" },
        remove = { asked += "remove ${names(it)}" }, titles = { parts }, free = { free },
    )
    private val actions = Actions({ asked += "open ${it.name}" }, { item, fromStart -> asked += "play ${item.name}${if (fromStart) " again" else ""}" }, { _, _ -> }, {})

    private fun names(ids: List<UUID>) = ids.joinToString { id -> (SampleLibrary.home.latest.flatMap { it.second } + SampleLibrary.episodes).first { it.id == id }.name }

    private fun kept(item: Item, gb: Double, done: Double = 1.0, step: Step = Step.READY, trouble: Trouble? = null) =
        (gb * 1_000_000_000).toLong().let { Download(item, "v", it, (it * done).toLong(), step, trouble, 0) }

    private val coming = listOf(
        kept(SampleLibrary.episodes[2], 0.9, 0.42, Step.WAITING), kept(SampleLibrary.episodes[3], 1.0, 0.0, Step.WAITING), kept(SampleLibrary.hero, 3.4, 0.7, Step.PAUSED),
        kept(SampleLibrary.agent, 21.0, 0.1, Step.FAILED, Trouble.SPACE),
    )
    private val here = listOf(kept(SampleLibrary.episodes[1], 0.8), kept(SampleLibrary.episodes[0], 0.7), kept(SampleLibrary.sintel, 4.1), kept(SampleLibrary.spring, 2.6))
    private var keeps by mutableStateOf(Keeps(emptyList()))

    @Before fun seed() = SampleLibrary.seed()

    private fun show(content: @Composable () -> Unit) = rule.setContent {
        AurelTheme(Look.STAGE) {
            Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                Box(if (television()) Modifier.padding(horizontal = 32.dp, vertical = 16.dp) else Modifier) { content() }
            }
        }
    }

    private fun page(all: List<Download>, hold: Hold = Hold.NONE, others: Long = 0) {
        keeps = Keeps(all, Coming(SampleLibrary.episodes[2].id, 6_500_000).takeIf { hold == Hold.NONE }, hold, free, others)
        show { DownloadsContent(keeps, actions, edits, {}) { asked += "remove others" } }
        rule.waitForIdle()
    }

    private fun plate(item: Item, season: Item? = null, kept: List<Download> = emptyList()) {
        show { PlateDialog({}) { KeepPlate(item, season, kept, edits) { asked += "done" } } }
        rule.waitForIdle()
    }

    private fun shoot(name: String, dialog: Boolean = false) = SampleLibrary.shoot(rule, name, dialog)

    private fun last() = rule.runOnIdle { asked.last() }

    @Test
    fun tellsWhatIsHereAndWhatIsOnItsWay() {
        page(coming + here)
        shoot("downloads-phone")
        rule.onNodeWithText("حلقتان$DOT⁨1.5\u00A0GB⁩").assertExists()
        rule.onNodeWithText("إيقاف الكل مؤقتًا").performClick()
        assertEquals("pause السياج, عاصفة الثلج", last())
        rule.onAllNodesWithContentDescription("إيقاف مؤقت").onFirst().performClick()
        assertEquals("pause السياج", last())
        rule.onNodeWithContentDescription("إعادة المحاولة").performClick()
        assertEquals("resume العميل 327", last())
        rule.onNodeWithText("ربيع").performScrollTo().performClick()
        assertEquals("play ربيع", last())
        rule.onNodeWithText("سينتل").performScrollTo().performTouchInput { longClick() }
        rule.waitForIdle()
        shoot("downloads-held-phone", dialog = true)
        rule.onNodeWithText("من البداية").performClick()
        assertEquals("play سينتل again", last())
    }

    @Test
    fun saysWhyNothingComes() {
        page(coming.take(2), Hold.WIFI)
        shoot("downloads-waiting-phone")
        rule.onAllNodesWithContentDescription("إيقاف مؤقت").onFirst().assertExists()
        rule.onNode(hasText("ينتظر Wi-Fi", substring = true) and hasText("السياج", substring = true)).assertExists()
    }

    @Test
    fun anEmptyPageTellsHowToFillIt() {
        page(emptyList(), others = 12_400_000_000)
        shoot("downloads-none-phone")
        rule.onNodeWithText("لا شيء محفوظ على هذا الجهاز").assertExists()
        rule.onNodeWithText("حذف ما تحفظه الحسابات الأخرى").performClick()
        rule.waitForIdle()
        shoot("downloads-others-phone", dialog = true)
        rule.onNodeWithText("حذف").performClick()
        assertEquals("remove others", last())
    }

    @Test
    @Config(qualifiers = TV)
    fun theRemoteGoesThroughThePage() {
        page(coming.take(1) + here)
        shoot("downloads-tv")
        rule.onNode(isFocused()).assertExists()
        // The title on its way has a plate of its own, what is here plays at once.
        rule.press("O")
        rule.onNodeWithText("إيقاف مؤقت").assertIsFocused()
        shoot("downloads-held-tv", dialog = true)
        rule.press("O", dialog = true)
        assertEquals("pause السياج", last())
        rule.press("DO")
        assertEquals("play ربيع", last())
        rule.press("LO")
        rule.onNode(isDialog()).assertExists()
    }

    @Test
    fun aFilmWithSeveralFilesAsksWhichOne() {
        free = 9_000_000_000
        plate(SampleLibrary.chargeWhole)
        shoot("keep-film-phone", dialog = true)
        rule.onNode(hasText("4K HDR")).assertIsNotEnabled()
        rule.onNodeWithText("1080p").performClick()
        rule.waitForIdle()
        assertEquals(listOf("keep شحنة as b", "done"), asked)
    }

    @Test
    fun aSeriesOffersWhatComesNext() {
        plate(SampleLibrary.llama, SampleLibrary.season, listOf(kept(parts[0], 0.7)))
        shoot("keep-series-phone", dialog = true)
        rule.onNodeWithText("التالي: 3 حلقات").performClick()
        rule.waitForIdle()
        assertEquals("keep طريق الجنوب, السياج, عاصفة الثلج", asked.first())
    }

    @Test
    @Config(qualifiers = TV)
    fun theRemoteBringsASeries() {
        plate(SampleLibrary.llama, SampleLibrary.season)
        shoot("keep-series-tv", dialog = true)
        rule.onNodeWithText("التالي: 3 حلقات").assertIsFocused()
        rule.press("DO", dialog = true)
        rule.runOnIdle { assertEquals("keep ${parts.joinToString { it.name }}", asked.first()) }
    }

    @Test
    fun theSettingsTellWhatIsHereAndHowItComes() {
        show { SettingsScreen(actions) }
        rule.waitForIdle()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("الحذف بعد المشاهدة"))
        shoot("settings-downloads-phone")
        rule.onNodeWithText("التنزيل عبر Wi-Fi فقط").assertExists()
        // Nothing to choose on a device with one storage.
        rule.onNodeWithText("مكان الحفظ").assertDoesNotExist()
    }

    @Test
    fun offersFollowTheViewer() {
        val two = UUID(3, 2)
        val more = (0 until 12).map { i -> parts[1].copy(id = UUID(6, i.toLong()), seasonId = two, parentIndex = 2, index = i + 1, positionMs = 0) }
        val special = parts[0].copy(id = UUID(6, 99), parentIndex = 0, played = false, seasonId = UUID(3, 0))
        val all = parts + more
        fun told(season: Item? = null, here: Set<UUID> = emptySet(), of: List<Item> = all) = offers(of, season, here).map { it.which to it.titles.size }

        assertEquals(listOf(Which.NEXT to 3, Which.NEXT to 5, Which.NEXT to 10, Which.SEASON to 5, Which.ALL to 17), told(SampleLibrary.season))
        // They go on from the last one that was watched, and leave out what is here.
        assertEquals(parts[1].id, offers(all, null, emptySet()).first().titles.first().id)
        assertEquals(parts[2].id, offers(all, null, setOf(parts[1].id)).first().titles.first().id)
        // A special is never what comes next.
        assertEquals(parts[1].id, offers(listOf(special) + all, null, emptySet()).first().titles.first().id)
        // Of a series that is over, whatever was not seen is offered, and of one that is here, nothing.
        assertEquals(listOf(Which.ALL to 5), told(of = parts.map { it.copy(played = true) }))
        assertEquals(emptyList<Any>(), told(here = all.map { it.id }.toSet()))
        // A list of films is taken as a whole.
        assertEquals(listOf(Which.ALL to 2), told(of = listOf(SampleLibrary.hero, SampleLibrary.spring)))
    }
}
