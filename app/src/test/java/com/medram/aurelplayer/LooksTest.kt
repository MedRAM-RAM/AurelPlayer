package com.medram.aurelplayer

import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Library
import com.medram.aurelplayer.ui.looks.Places
import com.medram.aurelplayer.ui.looks.ShelfNames
import com.medram.aurelplayer.ui.looks.Slot
import com.medram.aurelplayer.ui.looks.Strip
import com.medram.aurelplayer.ui.looks.TimeWords
import com.medram.aurelplayer.ui.looks.facts
import com.medram.aurelplayer.ui.looks.shelves
import com.medram.aurelplayer.ui.looks.sized
import com.medram.aurelplayer.ui.screens.Home
import java.util.Calendar
import java.util.TimeZone
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LooksTest {
    private val names = ShelfNames("Continue", "New", "Favourites")
    private fun film(name: String, id: UUID = UUID.randomUUID()) = Item(id, name, ItemKind.MOVIE)
    private fun library(name: String) = Library(UUID.randomUUID(), name, null, null)
    private val words = TimeWords("%1\$d h %2\$d min", "%1\$d h", "%1\$d min", "%1\$s left")

    @Test
    fun rowsKeepTheirOrderAndEmptyOnesDisappear() {
        val films = library("Films")
        val shows = library("Shows")
        val rows = shelves(Home(listOf(film("a")), emptyList(), listOf(films, shows), listOf(films to List(9) { film("f$it") }, shows to List(3) { film("s$it") })), names)
        assertEquals(listOf("Continue", "New", "Films", "Shows"), rows.map { it.name })
        // Six films are already in "New", so the films row goes on with the others only when enough are left.
        assertEquals(9, rows[1].items.size.coerceAtMost(9))
        assertEquals(3, rows[3].items.size)
        assertEquals(Slot.All(films), rows[2].slots().last())
        assertTrue(rows[0].slots().all { it is Slot.Title })
    }

    @Test
    fun aSingleLibraryIsNotShownTwice() {
        val films = library("Films")
        val rows = shelves(Home(emptyList(), emptyList(), listOf(films), listOf(films to List(20) { film("f$it") })), names)
        assertEquals(listOf("Films"), rows.map { it.name })
        assertEquals(20, rows.single().items.size)
    }

    @Test
    fun theNextEpisodeWaitsWhileOneOfItsSeriesIsUnfinished() {
        val series = UUID.randomUUID()
        val started = Item(UUID.randomUUID(), "E2", ItemKind.EPISODE, seriesId = series)
        val next = Item(UUID.randomUUID(), "E3", ItemKind.EPISODE, seriesId = series)
        val other = Item(UUID.randomUUID(), "E1", ItemKind.EPISODE, seriesId = UUID.randomUUID())
        val row = shelves(Home(listOf(started), listOf(next, other), emptyList(), emptyList()), names).single()
        assertEquals(listOf(started, other), row.items)
    }

    @Test
    fun longRowsTurnRoundAndShortOnesStop() {
        assertEquals(-1, Strip.step(0, -1, 7))
        assertEquals(0, Strip.step(0, -1, 3))
        assertEquals(2, Strip.step(2, 1, 3))
        for (size in 1..12) for (at in -9..9) {
            val shown = Strip.window(if (size <= Strip.LOOP) 0 else at, size).map { it.mod(size) }
            assertEquals("size $size at $at", shown.size, shown.toSet().size)
            assertTrue(shown.size == minOf(size, 9))
        }
    }

    @Test
    fun aTitleIsFoundAgainByTheShortestWay() {
        assertEquals(6, Strip.toward(5, 6, 7))
        assertEquals(-1, Strip.toward(0, 6, 7))
        assertEquals(14, Strip.toward(13, 0, 7))
        assertEquals(2, Strip.toward(0, 2, 3))
    }

    @Test
    fun aRowStaysOnItsTitleWhenTheListIsReordered() {
        val places = Places()
        val ids = listOf("a", "b", "c", "d", "e", "f")
        assertEquals(0, places.at("row", ids))
        places.put("row", ids, 2)
        assertEquals(2, places.at("row", ids))
        // "c" was just watched and moved to the front.
        assertEquals(0, places.at("row", listOf("c", "a", "b", "d", "e", "f")).mod(6))
        // "c" was finished and left the row: the place stays where it was.
        assertEquals(2, places.at("row", listOf("a", "b", "d", "e", "f")))
        assertEquals(1, places.at("row", listOf("a", "b")))
        assertEquals(0, places.at("row", emptyList()))
    }

    @Test
    fun theFocusedFrameIsLargeAndItsNeighboursStepAside() {
        val s = Strip()
        assertEquals(0f, s.x(0f), 0f)
        assertEquals(192f, s.x(1f), 0f)
        assertEquals(-358f, s.x(-2f), 0f)
        assertEquals(1.3f, s.scale(0f), 0.001f)
        assertEquals(1f, s.scale(3f), 0.001f)
        assertEquals(1f, s.alpha(0f, 9), 0.001f)
        assertEquals(0.72f, s.alpha(2f, 3), 0.001f)
        // Just before it moves to the other side a frame has faded out.
        assertEquals(0f, s.alpha(3.5f, 7), 0.001f)
    }

    @Test
    fun factsNameWhatIsLeftOnlyOnceStarted() {
        val movie = film("x").copy(year = 2022, runtimeMs = 104 * 60_000L, genres = listOf("Science fiction", "Drama"))
        assertEquals("2022 · 1 h 44 min · Science fiction", facts(movie, words))
        assertEquals("2022 · 1 h 44 min · Science fiction · 40 min left", facts(movie.copy(positionMs = 64 * 60_000L), words))
        val episode = Item(UUID.randomUUID(), "Arrival", ItemKind.EPISODE, parentIndex = 1, index = 3, runtimeMs = 60 * 60_000L)
        assertEquals("S1:E3 · Arrival · 1 h", facts(episode, words))
    }

    @Test
    fun picturesAreAskedForAtTheSizeTheyAreShown() {
        assertEquals("http://h/Items/1/Images/Backdrop?maxWidth=400&tag=a", sized("http://h/Items/1/Images/Backdrop?maxWidth=1280&tag=a", 400))
        assertEquals("file:///a.jpg", sized("file:///a.jpg", 400))
    }

}
