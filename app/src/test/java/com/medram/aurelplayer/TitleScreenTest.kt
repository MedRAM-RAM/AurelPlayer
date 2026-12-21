package com.medram.aurelplayer

import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.screens.DetailContent
import com.medram.aurelplayer.ui.screens.Load
import com.medram.aurelplayer.ui.screens.Loaded
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w390dp-h800dp-xhdpi")
class TitleScreenTest {
    @get:Rule val rule = createComposeRule()

    private val series = Item(UUID.randomUUID(), "The crossing", ItemKind.SERIES)
    private val episode = Item(UUID.randomUUID(), "Arrival", ItemKind.EPISODE, parentIndex = 1, index = 1)
    private val plays = mutableListOf<Pair<UUID, Boolean>>()
    private val actions = Actions({}, { item, fromStart -> plays += item.id to fromStart }, { _, _ -> })

    @Test
    fun seasonChangeDisablesPlaybackUntilNewEpisodesArrive() {
        val first = Item(UUID.randomUUID(), "Winter", ItemKind.SEASON)
        val second = Item(UUID.randomUUID(), "Summer", ItemKind.SEASON)
        val next = episode.copy(id = UUID.randomUUID(), name = "June", parentIndex = 2)
        val request = CompletableDeferred<List<Item>>()
        rule.setContent {
            AurelTheme {
                DetailContent(
                    Loaded(Load.Ok(series)) {}, actions, {},
                    seasonsFor = { listOf(first, second) },
                    episodesFor = { _, id -> if (id == first.id) listOf(episode) else request.await() },
                    similarFor = { emptyList() },
                )
            }
        }
        rule.onNodeWithContentDescription("Play S1:E1").assertIsDisplayed()
        rule.onNodeWithText("Summer").performClick().assertIsSelected()
        rule.onNodeWithContentDescription("Play").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Play S1:E1").assertDoesNotExist()
        rule.runOnIdle { request.complete(listOf(next)) }
        rule.onNodeWithContentDescription("Play S2:E1").performClick()
        rule.runOnIdle { assertEquals(listOf(next.id to false), plays) }
    }

    @Test
    fun retryLoadsEpisodesEvenWithoutSeasonFoldersAndSkipsWatchedEpisodes() {
        var calls = 0
        val second = episode.copy(id = UUID.randomUUID(), name = "Island", index = 2)
        rule.setContent {
            AurelTheme {
                DetailContent(
                    Loaded(Load.Ok(series)) {}, actions, {},
                    seasonsFor = { if (++calls == 1) error("Offline") else emptyList() },
                    episodesFor = { _, id ->
                        check(id == null)
                        listOf(episode.copy(played = true), second)
                    },
                    similarFor = { emptyList() },
                )
            }
        }
        rule.onNodeWithText("Retry").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Play S1:E2").performClick()
        rule.runOnIdle { assertEquals(listOf(second.id to false), plays) }
    }

    @Test
    @Config(qualifiers = "ar-w320dp-h620dp-xhdpi")
    fun arabicMovieOffersResumeAndRestartAndAnnouncesFavouriteState() {
        val movie = Item(
            UUID.randomUUID(), "آخر الشتاء", ItemKind.MOVIE, year = 2026, rating = 8.7f,
            runtimeMs = 7_200_000, positionMs = 3_661_000, favorite = true, resolution = "1920×1080",
        )
        rule.setContent {
            AurelTheme {
                Surface {
                    DetailContent(Loaded(Load.Ok(movie)) {}, actions, {}, similarFor = { emptyList() })
                }
            }
        }
        rule.onNodeWithText("1920×1080").assertIsDisplayed()
        rule.onNodeWithText("متابعة من 1:01:01").assertDoesNotExist()
        rule.onNodeWithText("التشغيل من البداية").assertDoesNotExist()
        rule.onNodeWithContentDescription("المفضلة").assertIsOn()
        rule.onNodeWithContentDescription("متابعة من 1:01:01").assertIsDisplayed().performClick()
        rule.onNodeWithContentDescription("التشغيل من البداية").assertIsDisplayed().performClick()
        rule.runOnIdle { assertEquals(listOf(movie.id to false, movie.id to true), plays) }
    }
}
