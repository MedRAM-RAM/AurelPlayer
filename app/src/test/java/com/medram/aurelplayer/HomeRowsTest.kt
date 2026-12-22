package com.medram.aurelplayer

import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.route
import com.medram.aurelplayer.ui.screens.arrange
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeRowsTest {
    private fun arranged(vararg order: String) = arrange(listOf("resume", "recent", "films", "because:0", "because:1", "favorites"), order.toList()) { it }

    @Test
    fun withoutAnOrderNothingMoves() = assertEquals(listOf("resume", "recent", "films", "because:0", "because:1", "favorites"), arranged())

    @Test
    fun rowsOfOneSourceMoveAndHideTogether() {
        assertEquals(listOf("because:0", "because:1", "resume", "recent", "films", "favorites"), arranged("because", "resume", "recent", "films", "favorites"))
        assertEquals(listOf("resume", "recent", "films", "favorites"), arranged("resume", "recent", "films", "-because", "favorites"))
    }

    @Test
    fun aRowTheOrderDoesNotKnowFollowsItsUsualNeighbour() {
        assertEquals(listOf("favorites", "recent", "films", "because:0", "because:1", "resume"), arranged("favorites", "recent", "resume"))
        // Also when that neighbour is hidden.
        assertEquals(listOf("favorites", "films", "because:0", "because:1", "resume"), arranged("favorites", "-recent", "resume"))
        // And at the very top when it is usually the first.
        assertEquals(listOf("resume", "favorites", "recent", "films", "because:0", "because:1"), arranged("favorites", "recent", "films", "because"))
    }

    @Test
    fun rowsThatAreNotThereNowKeepTheirPlaceWithoutAGap() = assertEquals(listOf("films", "because:0", "because:1", "favorites", "resume", "recent"), arranged("gone", "films", "upcoming", "resume"))

    @Test
    fun everyKindOfTitleLeadsToItsOwnPage() {
        val series = UUID(1, 1)
        val season = UUID(1, 2)
        val id = UUID(1, 3)
        assertEquals(Route.Detail(id.toString()), Item(id, "Film", ItemKind.MOVIE).route())
        assertEquals(Route.Detail(series.toString(), id.toString()), Item(id, "Season 2", ItemKind.SEASON, seriesId = series).route())
        assertEquals(Route.Detail(series.toString(), season.toString()), Item(id, "Not here yet", ItemKind.EPISODE, seriesId = series, seasonId = season, missing = true).route())
        assertEquals(Route.Playlist(id.toString(), "Evening"), Item(id, "Evening", ItemKind.PLAYLIST).route())
        assertEquals(Route.Person(id.toString(), "Colin Levy"), Item(id, "Colin Levy", ItemKind.PERSON).route())
    }
}
