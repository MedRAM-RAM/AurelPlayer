package com.medram.aurelplayer

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemFilter
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Page
import com.medram.aurelplayer.core.Query
import com.medram.aurelplayer.core.Shelf
import com.medram.aurelplayer.core.Track
import com.medram.aurelplayer.core.Verse
import com.medram.aurelplayer.player.Repeat
import com.medram.aurelplayer.player.Tune
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.screens.AlbumContent
import com.medram.aurelplayer.ui.screens.ArtistContent
import com.medram.aurelplayer.ui.screens.Found
import com.medram.aurelplayer.ui.screens.Knobs
import com.medram.aurelplayer.ui.screens.ListenContent
import com.medram.aurelplayer.ui.screens.Load
import com.medram.aurelplayer.ui.screens.Loaded
import com.medram.aurelplayer.ui.screens.MusicContent
import com.medram.aurelplayer.ui.screens.SearchContent
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The pages of the music library and of what is heard. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MusicPagesTest {
    @get:Rule val rule = createComposeRule()
    private val done = mutableListOf<String>()

    private fun art(name: String) = SampleLibrary.dir?.resolve("bg-$name.jpg")?.takeIf { it.isFile }?.let { Uri.fromFile(it).toString() }
    private val rima = Item(UUID(20, 1), "ريما سعيد", ItemKind.ARTIST, overview = "مغنية وكاتبة أغانٍ من المدينة القديمة.", genres = listOf("بديل"))
    private val quiet = Item(UUID(20, 2), "The Quiet Hours", ItemKind.ARTIST)
    private fun album(id: Long, name: String, year: Int, by: Item, cover: String, hash: Item) =
        Item(UUID(21, id), name, ItemKind.ALBUM, year = year, posterUrl = art(cover), hash = hash.hash, track = Track(by.name, by.id))
    private val letters = album(1, "رسائل إلى البحر", 2022, rima, "hero", SampleLibrary.hero)
    private val harbour = album(2, "Harbour Lights", 2019, rima, "singularity", SampleLibrary.singularity)
    private val moon = album(3, "Paper Moon", 2015, quiet, "spring", SampleLibrary.spring)
    private val names = listOf("الطريق إلى البحر", "نافذة", "Low Tide", "حين يعود المطر", "ليل طويل في محطة لا تتوقف عندها القطارات", "وداعًا يا صيف", "مقهى الزاوية")
    private val songs = names.mapIndexed { i, name ->
        Item(
            UUID(22, i.toLong()), name, ItemKind.SONG, index = i % 5 + 1, parentIndex = i / 5 + 1, runtimeMs = (160 + i * 37) * 1000L, posterUrl = letters.posterUrl, hash = letters.hash,
            track = Track(if (i == 2) "ريما سعيد, Omar" else rima.name, rima.id, letters.name, letters.id, words = i == 0), favorite = i == 0,
        )
    }
    private val verses = listOf("على حافة الميناء", "تركتُ ظلّي ينتظر", "وقلتُ للموج: خذني", "إلى حيث لا يصل الخبر", "", "الطريق إلى البحر طويل", "والليل أقصر من أغنية", "كلما ناديتُ باسمك", "ردّ الصدى من بعيد")
        .mapIndexed { i, text -> Verse(10_000L + i * 6_000, text) }
    private val actions = Actions(
        { done += "open ${it.name}" }, { _, _ -> }, { _, _ -> }, go = { done += "go $it" }, playAll = { all, first -> done += "play ${all.size} from ${all.indexOf(first)}" }, playMixed = { done += "mixed ${it.size}" },
    )

    @Before fun seed() = SampleLibrary.seed()

    private fun show(content: @Composable () -> Unit) {
        rule.setContent { AurelTheme(Look.STAGE) { Surface { content() } } }
        rule.waitForIdle()
    }

    private fun <T> got(value: T) = Loaded<T>(Load.Ok(value)) {}
    private fun tune(at: Int = 0, on: Boolean = true) = Tune(songs, at, on, shuffled = true, repeat = Repeat.ONE)

    private fun albumPage() = show { AlbumContent(letters, got(songs), songs[1].id, actions, {}, {}) { done += "favorite $it" } }
    private fun artistPage() = show {
        ArtistContent(rima, got(listOf(letters, harbour)), got(songs.take(3)), got(listOf(quiet)), null, actions, {}, {}, songs = { songs }, mix = { songs.take(2) }) {}
    }

    @Test fun anAlbumOnAPhone() {
        albumPage()
        SampleLibrary.shoot(rule, "album-phone")
        rule.onNodeWithText("تشغيل").performClick()
        rule.onNodeWithContentDescription("تشغيل عشوائي").performClick()
        rule.onNodeWithText("ريما سعيد").performClick()
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("وداعًا يا صيف"))
        rule.onNodeWithText("وداعًا يا صيف", useUnmergedTree = true).performClick()
        rule.runOnIdle { assertEquals(listOf("play 7 from 0", "mixed 7", "go ${Route.Artist(rima.id.toString(), rima.name)}", "play 7 from 5"), done) }
        SampleLibrary.shoot(rule, "album-phone-songs")
    }

    @Test
    @Config(qualifiers = TV)
    fun anAlbumOnATelevision() {
        albumPage()
        SampleLibrary.shoot(rule, "album-tv")
        rule.onNodeWithText("تشغيل").assertIsFocused()
        // Arabic runs from the right, so the songs lie to the left of the cover.
        rule.press("LLLLO")
        rule.runOnIdle { assertEquals(1, done.count { it.startsWith("play 7 from") }) }
    }

    @Test fun anArtistOnAPhone() {
        artistPage()
        SampleLibrary.shoot(rule, "artist-phone")
        rule.onNodeWithText("تشغيل").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("بدء مزيج منه").performClick()
        rule.waitForIdle()
        rule.runOnIdle { assertEquals(listOf("play 7 from 0", "play 2 from 0"), done) }
    }

    @Test
    @Config(qualifiers = TV)
    fun anArtistOnATelevision() {
        artistPage()
        SampleLibrary.shoot(rule, "artist-tv")
        rule.onNodeWithText("تشغيل").assertIsFocused()
    }

    private val asked = mutableListOf<Pair<Shelf, Query>>()
    private fun library() = show {
        MusicContent("الموسيقى", Query(null), null, actions, {}, shuffle = { songs }) { shelf, q, _ ->
            asked += shelf to q
            when (shelf) {
                Shelf.ALBUMS -> Page(listOf(letters, harbour, moon), 3)
                Shelf.ARTISTS -> Page(listOf(rima, quiet), 2)
                Shelf.SONGS -> Page(songs, songs.size)
                Shelf.PLAYLISTS -> Page(emptyList(), 0)
            }
        }
    }

    @Test fun theLibraryHasFourShelves() {
        library()
        SampleLibrary.shoot(rule, "music-phone")
        rule.onNodeWithText("Harbour Lights", substring = true, useUnmergedTree = true).performClick()
        rule.onNodeWithText("الأغاني").performClick()
        rule.onNodeWithText("الأغاني").assertIsSelected()
        SampleLibrary.shoot(rule, "music-phone-songs")
        rule.onNodeWithText("نافذة", useUnmergedTree = true).performClick()
        rule.onNodeWithText("المفضلة").performClick()
        rule.waitForIdle()
        rule.runOnIdle {
            assertEquals(listOf("open Harbour Lights", "play 7 from 1"), done)
            assertEquals(ItemFilter.FAVORITES, asked.last().second.filter)
            assertEquals(Shelf.SONGS, asked.last().first)
        }
    }

    @Test
    @Config(qualifiers = TV)
    fun theLibraryOnATelevision() {
        library()
        SampleLibrary.shoot(rule, "music-tv")
    }

    @Test fun theStripUnderEveryOtherPage() {
        val box = ApplicationProvider.getApplicationContext<AurelApp>().jukebox
        rule.runOnUiThread { box.play(songs) }
        show { Column { MusicBar(Route.Home) { done += "open $it" }; MusicBar(Route.Listening) {} } }
        SampleLibrary.shoot(rule, "music-strip-phone")
        rule.onNodeWithText("الطريق إلى البحر", useUnmergedTree = true).performClick()
        rule.onNodeWithContentDescription("إيقاف الموسيقى").performClick()
        rule.onNodeWithText("الطريق إلى البحر", useUnmergedTree = true).assertDoesNotExist()
        rule.runOnIdle { assertEquals(listOf("open Listening"), done) }
    }

    @Test fun aSearchFindsMusicToo() {
        val found = Found(titles = listOf(SampleLibrary.spring), music = listOf(rima, letters), songs = songs.take(2))
        show { SearchContent("ري", {}, onSearch = {}, ready = true, got(found), actions, onBack = {}, recent = emptyList(), onForget = {}, suggested = emptyList()) }
        SampleLibrary.shoot(rule, "music-search-phone")
        rule.onAllNodesWithText("الأغاني").onFirst().performClick()
        rule.onNodeWithText("نافذة", useUnmergedTree = true).performClick()
        rule.runOnIdle { assertEquals(listOf("open نافذة"), done) }
    }

    private var now by mutableStateOf(tune())
    private var at by mutableLongStateOf(24_000)
    private fun listen(words: List<Verse> = verses) = show {
        ListenContent(
            now, { at }, words,
            Knobs({ done += "toggle" }, { done += "previous" }, { done += "next" }, { done += "seek $it" }, { done += "shuffle $it" }, { done += "repeat $it" }, { done += "jump $it" }, { done += "remove $it" }, { a, b -> done += "move $a $b" }) { done += "sleep $it" },
            actions, { done += "back" },
        ) { done += "favorite $it" }
    }

    @Test fun whatIsHeardOnAPhone() {
        listen()
        SampleLibrary.shoot(rule, "listen-phone")
        rule.onNodeWithContentDescription("إيقاف مؤقت").performClick()
        rule.onNodeWithContentDescription("إيقاف العشوائي").performClick()
        rule.onNodeWithContentDescription("إيقاف التكرار").performClick()
        rule.onNodeWithText("ريما سعيد").performClick()
        rule.runOnIdle { assertEquals(listOf("toggle", "shuffle false", "repeat OFF", "go ${Route.Artist(rima.id.toString(), rima.name)}"), done) }
    }

    @Test fun theWordsFollowTheSong() {
        listen()
        rule.onNodeWithText("الكلمات").performClick()
        SampleLibrary.shoot(rule, "listen-phone-words")
        rule.onNodeWithText("الطريق إلى البحر طويل").performClick()
        rule.runOnIdle { assertEquals(listOf("seek 40000"), done) }
        now = tune(1)
        // The next song has none, so its cover comes back.
        rule.onNodeWithText("نافذة").assertIsDisplayed()
    }

    @Test fun theQueueIsChangedFromItsMenu() {
        listen()
        rule.onNodeWithText("القائمة").performClick()
        SampleLibrary.shoot(rule, "listen-phone-queue")
        rule.onNodeWithText("Low Tide", substring = true, useUnmergedTree = true).performClick()
        rule.onNodeWithText("Low Tide", substring = true).performTouchInput { longClick() }
        SampleLibrary.shoot(rule, "listen-phone-menu", dialog = true)
        rule.onNodeWithText("إزالة من القائمة").performClick()
        rule.runOnIdle { assertEquals(listOf("jump 2", "remove 2"), done) }
    }

    @Test fun theSleepTimer() {
        listen(emptyList())
        rule.onNodeWithText("مؤقت النوم").performClick()
        SampleLibrary.shoot(rule, "listen-phone-sleep", dialog = true)
        rule.onNodeWithText("عند نهاية هذه الأغنية").performClick()
        rule.runOnIdle { assertEquals(listOf("sleep 0"), done) }
    }

    @Test
    @Config(qualifiers = TV)
    fun whatIsHeardOnATelevision() {
        listen()
        SampleLibrary.shoot(rule, "listen-tv")
        rule.onNodeWithContentDescription("إيقاف مؤقت").assertIsFocused()
        rule.press("RO")
        rule.runOnIdle { assertEquals(listOf("next"), done) }
    }

    @Test
    @Config(qualifiers = LANDSCAPE)
    fun whatIsHeardOnAPhoneOnItsSide() {
        listen(emptyList())
        SampleLibrary.shoot(rule, "listen-side")
        rule.onAllNodesWithContentDescription("المزيد").onFirst().assertExists()
        rule.onNode(hasContentDescription("إيقاف مؤقت")).assertIsDisplayed()
    }
}
