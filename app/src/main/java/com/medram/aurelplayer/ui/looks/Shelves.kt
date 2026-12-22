package com.medram.aurelplayer.ui.looks

import com.medram.aurelplayer.core.Because
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Library
import com.medram.aurelplayer.core.Person
import com.medram.aurelplayer.ui.screens.Home
import com.medram.aurelplayer.ui.screens.More
import com.medram.aurelplayer.ui.screens.Rows

/** One named row of titles. A row with a [library] ends in the door to all of it; [slots] is for rows of something else. */
internal data class Shelf(val key: String, val name: String, val items: List<Item>, val library: Library? = null, private val slots: List<Slot>? = null) {
    fun slots(): List<Slot> = slots ?: (items.map(Slot::Title) + listOfNotNull(library?.let(Slot::All)))
}

/** One place in a row. */
internal sealed interface Slot {
    val id: String

    data class Title(val item: Item) : Slot { override val id get() = item.id.toString() }
    data class All(val library: Library) : Slot { override val id get() = "all" }
    data class Who(val person: Person) : Slot { override val id get() = "${person.id}:${person.role}" }
}

internal class ShelfNames(
    val resume: String, val recent: String, val favorites: String, val suggested: String = "", val upcoming: String = "",
    /** The words for why titles are recommended, with a place for the title's or the person's name. */
    val because: (Because) -> String = { it.name },
)

/**
 * The home rows in their usual order: what is unfinished, what is new, each library, what the server recommends, the
 * favourites. A title shown as new is not repeated in its library's row unless that would leave the row nearly empty.
 */
internal fun shelves(home: Home, names: ShelfNames, more: More = More()): List<Shelf> {
    val recent = recent(home.latest.map { it.second })
    val shown = recent.mapTo(hashSetOf()) { it.id }
    val single = home.latest.count { it.second.isNotEmpty() } == 1
    return buildList {
        add(Shelf(Rows.RESUME, names.resume, unfinished(home.resume, home.nextUp)))
        if (!single) add(Shelf(Rows.RECENT, names.recent, recent))
        home.latest.forEach { (library, items) ->
            val rest = items.filter { it.id !in shown }
            add(Shelf(library.id.toString(), library.name, if (!single && rest.size >= 5) rest else items, library))
        }
        more.because.forEachIndexed { i, it -> add(Shelf("${Rows.BECAUSE}:$i", names.because(it), it.items)) }
        add(Shelf(Rows.SUGGESTED, names.suggested, more.suggested))
        add(Shelf(Rows.UPCOMING, names.upcoming, more.upcoming))
        add(Shelf(Rows.FAVORITES, names.favorites, home.favorites))
    }.filter { it.items.isNotEmpty() }
}

/** Unfinished titles, then the next episode of each series that has none unfinished. */
internal fun unfinished(resume: List<Item>, nextUp: List<Item>): List<Item> {
    val series = resume.mapNotNullTo(hashSetOf()) { it.seriesId }
    val ids = resume.mapTo(hashSetOf()) { it.id }
    return resume + nextUp.filter { it.id !in ids && it.seriesId !in series }
}

/** The newest of every library in turns, so a big import into one of them does not push the others out. */
internal fun recent(latest: List<List<Item>>, limit: Int = 12): List<Item> =
    latest.flatMap { it.withIndex() }.sortedBy { it.index }.map { it.value }.distinctBy { it.id }.take(limit)
