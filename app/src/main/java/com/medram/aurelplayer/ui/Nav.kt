package com.medram.aurelplayer.ui

import android.os.Parcelable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import kotlinx.parcelize.Parcelize

sealed interface Route : Parcelable {
    @Parcelize data object Home : Route
    @Parcelize data object Search : Route
    @Parcelize data object Favorites : Route
    @Parcelize data object Settings : Route
    @Parcelize data object Libraries : Route
    @Parcelize data object Looks : Route
    @Parcelize data object HomeRows : Route
    @Parcelize data object Devices : Route
    @Parcelize data object Together : Route
    @Parcelize data object Downloads : Route
    /** The music that plays. */
    @Parcelize data object Listening : Route
    @Parcelize data class Album(val id: String, val name: String) : Route
    @Parcelize data class Artist(val id: String, val name: String) : Route
    /** Films and series outside the library. */
    @Parcelize data object Discover : Route
    /** What was asked for and what is on its way. */
    @Parcelize data object Requests : Route
    /** How Aurel Server is doing. */
    @Parcelize data object Server : Route
    /**
     * A title to ask for, known by its IMDb id. One that turns out to be in the library opens there instead, unless the page
     * is to [stay]: there may be more of a series to ask for.
     */
    @Parcelize data class Wish(val imdb: String, val series: Boolean, val name: String, val stay: Boolean = false) : Route
    /** The remote control for the device with this session [id]. */
    @Parcelize data class Remote(val id: String, val name: String) : Route
    @Parcelize data class Library(val id: String, val name: String) : Route
    /** A title's page; a series opens at [season] when one is named. */
    @Parcelize data class Detail(val id: String, val season: String? = null) : Route
    @Parcelize data class Playlist(val id: String, val name: String) : Route
    @Parcelize data class Person(val id: String, val name: String) : Route
    /** Everything of one genre or studio. */
    @Parcelize data class Listing(val name: String, val studio: Boolean) : Route
}

/** The page that shows this. */
internal fun Item.route(): Route = when {
    kind == ItemKind.PLAYLIST -> Route.Playlist(id.toString(), name)
    kind == ItemKind.FOLDER -> Route.Library(id.toString(), name)
    kind == ItemKind.PERSON -> Route.Person(id.toString(), name)
    kind == ItemKind.ALBUM -> Route.Album(id.toString(), name)
    kind == ItemKind.ARTIST -> Route.Artist(id.toString(), name)
    // A song has no page of its own.
    kind == ItemKind.SONG -> track?.albumId?.let { Route.Album(it.toString(), track?.album.orEmpty()) } ?: Route.Listening
    // A season is a part of its series' page, and so is an episode without a file.
    kind == ItemKind.SEASON && seriesId != null -> Route.Detail(seriesId.toString(), id.toString())
    missing && seriesId != null -> Route.Detail(seriesId.toString(), seasonId?.toString())
    else -> Route.Detail(id.toString())
}

/** A plain back stack: tabs replace the stack, everything else is pushed. */
class BackStack(val entries: SnapshotStateList<Route>) {
    val top: Route get() = entries.last()
    val tab: Route get() = entries.first()

    fun push(r: Route) { entries.add(r) }

    fun pop(): Boolean = if (entries.size > 1) { entries.removeAt(entries.lastIndex); true } else false

    /** Puts [r] in the place of [old], if that is still the open page. */
    fun swap(old: Route, r: Route) {
        if (top == old) entries[entries.lastIndex] = r
    }

    fun selectTab(r: Route) {
        entries.clear()
        entries.add(r)
    }
}

@Composable
fun rememberBackStack(): BackStack {
    val list = rememberSaveable(
        saver = listSaver<SnapshotStateList<Route>, Route>(save = { it.toList() }, restore = { mutableStateListOf<Route>().apply { addAll(it) } }),
    ) { mutableStateListOf<Route>(Route.Home) }
    return remember(list) { BackStack(list) }
}
