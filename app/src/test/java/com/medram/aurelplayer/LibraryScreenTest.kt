package com.medram.aurelplayer

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemFilter
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Library
import com.medram.aurelplayer.core.Page
import com.medram.aurelplayer.core.SortBy
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.components.blurPoster
import com.medram.aurelplayer.ui.screens.DetailContent
import com.medram.aurelplayer.ui.screens.Home
import com.medram.aurelplayer.ui.screens.HomeContent
import com.medram.aurelplayer.ui.screens.LibraryBrowser
import com.medram.aurelplayer.ui.screens.Load
import com.medram.aurelplayer.ui.screens.Loaded
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w390dp-h800dp-xhdpi")
class LibraryScreenTest {
    @get:Rule val rule = createComposeRule()

    private val film = Item(UUID.randomUUID(), "Moonrise", ItemKind.MOVIE, genres = listOf("Drama"))
    private val other = Item(UUID.randomUUID(), "Sunset", ItemKind.MOVIE)

    @Test
    fun switchingLayoutKeepsResultsAndFiltersRestartAtZero() {
        val requests = mutableListOf<Pair<ItemFilter, Int>>()
        var opened: Item? = null
        rule.setContent {
            AurelTheme {
                LibraryBrowser("Movies", {}, { opened = it }) { _, _, filter, start ->
                    requests += filter to start
                    if (filter == ItemFilter.ALL) Page(listOf(film), 1) else Page(emptyList(), 0)
                }
            }
        }
        rule.onNodeWithContentDescription("Show list").performClick()
        rule.onNodeWithText("Drama").assertIsDisplayed()
        rule.onNodeWithText("Moonrise").performClick()
        rule.runOnIdle { assertEquals(film, opened) }
        rule.onNodeWithText("Favourites").performScrollTo().performClick()
        rule.onNodeWithText("Favourites").assertIsSelected()
        rule.onNodeWithText("Nothing here yet").assertIsDisplayed()
        rule.onNodeWithContentDescription("Show posters").assertIsDisplayed()
        assertEquals(listOf(ItemFilter.ALL to 0, ItemFilter.FAVORITES to 0), requests)
    }

    @Test
    fun sortingByRatingDefaultsToHighestFirstAndReversesWhenReselected() {
        val requests = mutableListOf<Pair<SortBy, Boolean>>()
        rule.setContent {
            AurelTheme {
                LibraryBrowser("Movies", {}, {}) { sort, ascending, _, _ ->
                    requests += sort to ascending
                    Page(listOf(film), 1)
                }
            }
        }
        repeat(2) {
            rule.onNodeWithContentDescription("Sort").performClick()
            rule.onNodeWithText("Rating").performClick()
            rule.waitForIdle()
        }
        assertEquals(listOf(SortBy.NAME to true, SortBy.RATING to false, SortBy.RATING to true), requests)
    }

    @Test
    fun nextPageCanRetryWithoutClearingCardsOrDuplicatingKeys() {
        val offsets = mutableListOf<Int>()
        rule.setContent {
            AurelTheme {
                LibraryBrowser("Movies", {}, {}) { _, _, _, start ->
                    offsets += start
                    when (offsets.size) {
                        1 -> Page(listOf(film), 3)
                        2 -> error("Offline")
                        else -> Page(listOf(film, other), 3)
                    }
                }
            }
        }
        rule.onNodeWithText("Moonrise").assertIsDisplayed()
        rule.onNodeWithText("Retry").performClick()
        rule.onNodeWithText("Moonrise").assertIsDisplayed()
        rule.onNodeWithText("Sunset").assertIsDisplayed()
        assertEquals(listOf(0, 1, 1), offsets)
    }

    @Test
    @Config(qualifiers = "ar-w320dp-h620dp-xhdpi")
    fun arabicLibraryOpensFromHomeWithoutArtwork() {
        val library = Library(UUID.randomUUID(), "الأفلام", "movies", null)
        var opened: String? = null
        val actions = Actions({}, { _, _ -> }, { id, _ -> opened = id })
        val home = Home(emptyList(), emptyList(), listOf(library), listOf(library to listOf(film)))
        rule.setContent {
            AurelTheme { HomeContent(Loaded(Load.Ok(home)) {}, actions) }
        }
        rule.onNodeWithText("المكتبات").assertIsDisplayed()
        rule.onNodeWithText("الأفلام").performClick()
        rule.runOnIdle { assertEquals(library.id.toString(), opened) }
    }

    @Test
    fun detailPreservesTheRatingAndPlaybackWithoutImages() {
        val episode = film.copy(kind = ItemKind.EPISODE, index = 3, rating = 8.7f)
        var played: Item? = null
        val actions = Actions({}, { item, _ -> played = item }, { _, _ -> })
        rule.setContent {
            AurelTheme { DetailContent(Loaded(Load.Ok(episode)) {}, actions, {}) }
        }
        rule.onNodeWithText("Moonrise").assertIsDisplayed()
        rule.onNodeWithText("8.7").assertIsDisplayed()
        rule.onNodeWithContentDescription("Play").performClick()
        rule.runOnIdle { assertEquals(episode, played) }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun backgroundBlendsColoursWithoutChangingThePoster() {
        val pixels = IntArray(96 * 128) { if (it % 96 < 48) Color.RED else Color.BLUE }
        val poster = Bitmap.createBitmap(pixels, 96, 128, Bitmap.Config.ARGB_8888)
        val background = blurPoster(poster)
        val left = background.getPixel(0, 0)
        val right = background.getPixel(background.width - 1, 0)
        val middle = background.getPixel(background.width / 2, background.height / 2)
        assertTrue(Color.red(left) > Color.blue(left))
        assertTrue(Color.blue(right) > Color.red(right))
        assertTrue(Color.red(middle) > 0 && Color.blue(middle) > 0)
        assertEquals(Color.RED, poster.getPixel(47, 0))
        assertEquals(Color.BLUE, poster.getPixel(48, 0))
    }
}
