package com.medram.aurelplayer.ui

import android.os.Parcelable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import kotlinx.parcelize.Parcelize

sealed interface Route : Parcelable {
    @Parcelize data object Home : Route
    @Parcelize data object Search : Route
    @Parcelize data object Favorites : Route
    @Parcelize data object Settings : Route
    @Parcelize data object Libraries : Route
    @Parcelize data object Looks : Route
    @Parcelize data class Library(val id: String, val name: String) : Route
    @Parcelize data class Detail(val id: String) : Route
}

/** A plain back stack: tabs replace the stack, everything else is pushed. */
class BackStack(val entries: SnapshotStateList<Route>) {
    val top: Route get() = entries.last()
    val tab: Route get() = entries.first()

    fun push(r: Route) { entries.add(r) }

    fun pop(): Boolean = if (entries.size > 1) { entries.removeAt(entries.lastIndex); true } else false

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
