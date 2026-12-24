package com.medram.aurelplayer

import com.medram.aurelplayer.core.AppParts
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Choices
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemFilter
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Library
import com.medram.aurelplayer.core.Narrow
import com.medram.aurelplayer.core.Page
import com.medram.aurelplayer.core.Query
import com.medram.aurelplayer.core.SortBy
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.screens.DetailContent
import com.medram.aurelplayer.ui.screens.Home
import com.medram.aurelplayer.ui.screens.HomeContent
import com.medram.aurelplayer.ui.screens.LibraryBrowser
import com.medram.aurelplayer.ui.screens.Load
import com.medram.aurelplayer.ui.screens.Loaded
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w390dp-h800dp-xhdpi")
class LibraryScreenTest {
    @get:Rule val rule = createComposeRule()

    private val film = Item(UUID.randomUUID(), "Moonrise", ItemKind.MOVIE, genres = listOf("Drama"))
    private val other = Item(UUID.randomUUID(), "Sunset", ItemKind.MOVIE)
    private val none = Actions({}, { _, _ -> }, { _, _ -> })

    @Test
    fun switchingLayoutKeepsResultsAndFiltersRestartAtZero() {
        val requests = mutableListOf<Pair<ItemFilter, Int>>()
        var opened: Item? = null
        rule.setContent {
            AurelTheme {
                LibraryBrowser("Movies", Actions({ opened = it }, { _, _ -> }, { _, _ -> }), {}) { query, start ->
                    requests += query.filter to start
                    if (query.filter == ItemFilter.ALL) Page(listOf(film), 1) else Page(emptyList(), 0)
                }
            }
        }
        rule.onNodeWithContentDescription("Show list").performClick()
        rule.onNodeWithText("Drama").assertIsDisplayed()
        rule.onNodeWithText("Moonrise").performClick()
        rule.runOnIdle { assertEquals(film, opened) }
        rule.onNodeWithText("Favourites").performScrollTo().performClick()
        rule.onNodeWithText("Favourites").assertIsSelected()
        rule.onNodeWithText("Nothing matches these choices.").assertIsDisplayed()
        rule.onNodeWithContentDescription("Show posters").assertIsDisplayed()
        assertEquals(listOf(ItemFilter.ALL to 0, ItemFilter.FAVORITES to 0), requests)
    }

    @Test
    fun sortingByRatingDefaultsToHighestFirstAndReversesWhenReselected() {
        val requests = mutableListOf<Pair<SortBy, Boolean>>()
        rule.setContent {
            AurelTheme {
                LibraryBrowser("Movies", none, {}) { query, _ ->
                    requests += query.sort to query.ascending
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
                LibraryBrowser("Movies", none, {}) { _, start ->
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
    fun choicesOfTheFilterSheetHoldWhenItClosesAndAreCounted() {
        val asked = mutableListOf<Narrow>()
        rule.setContent {
            AurelTheme {
                LibraryBrowser("Movies", none, {}, choices = { Choices(genres = listOf("Action", "Drama"), decades = listOf(2020)) }) { query, _ ->
                    asked += query.narrow
                    Page(listOf(film), 1)
                }
            }
        }
        rule.onNodeWithContentDescription("Filter").performClick()
        rule.onNodeWithText("Drama").performClick()
        rule.onNodeWithText("2020–2029").performClick()
        // Nothing is asked for while the choices still change.
        assertEquals(1, asked.size)
        rule.onNodeWithText("Show results").performClick()
        rule.runOnIdle { assertEquals(Narrow(genres = setOf("Drama"), decades = setOf(2020)), asked.last()) }
        rule.onNodeWithContentDescription("Filter, 2 chosen").performClick()
        rule.onNodeWithText("Drama").assertIsSelected().performClick()
        rule.onNodeWithText("Clear").performClick()
        rule.onNodeWithText("Show results").performClick()
        rule.onNodeWithContentDescription("Filter").assertIsDisplayed()
        rule.runOnIdle { assertEquals(Narrow(), asked.last()) }
    }

    @Test
    fun shuffleDrawsFromWhatIsShownAndPlaysItAll() {
        var from: Query? = null
        val played = mutableListOf<List<Item>>()
        val actions = Actions({}, { _, _ -> }, { _, _ -> }, playAll = { items, first -> played += items; assertEquals(items.first(), first) })
        rule.setContent {
            AurelTheme { LibraryBrowser("Movies", actions, {}, shuffle = { from = it; listOf(other, film) }) { _, _ -> Page(listOf(film), 1) } }
        }
        rule.onNodeWithText("Favourites").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Sort").performClick()
        rule.onNodeWithText("Shuffle").performClick()
        rule.runOnIdle {
            assertEquals(ItemFilter.FAVORITES, from?.filter)
            assertEquals(listOf(listOf(other, film)), played)
        }
    }

    @Test
    @Config(qualifiers = "ar-w320dp-h620dp-xhdpi")
    fun arabicLibraryOpensFromHomeWithoutArtwork() {
        val library = Library(UUID.randomUUID(), "الأفلام", "movies", null)
        var opened: String? = null
        var parts by mutableStateOf(AppParts())
        val actions = Actions({}, { _, _ -> }, { id, _ -> opened = id })
        val home = Home(emptyList(), emptyList(), listOf(library), listOf(library to listOf(film)))
        rule.setContent {
            AurelTheme(parts = parts) { HomeContent(Loaded(Load.Ok(home)) {}, actions) }
        }
        rule.onNodeWithText("المكتبات").assertDoesNotExist()
        // A bar without the library leaves the way to it here.
        rule.runOnIdle { parts = AppParts(places = AppParts.Places.FAVORITES) }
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
}
