package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Because
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Library
import com.medram.aurelplayer.core.UiSettings
import com.medram.aurelplayer.core.because
import com.medram.aurelplayer.core.suggestions
import com.medram.aurelplayer.core.upcoming
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.TextAction
import com.medram.aurelplayer.ui.theme.Aurel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SIX_HOURS = 6 * 3_600_000L

/** The home rows that are not a library, by key. */
internal object Rows {
    const val RESUME = "resume"
    const val RECENT = "recent"
    const val BECAUSE = "because"
    const val SUGGESTED = "suggested"
    const val UPCOMING = "upcoming"
    const val FAVORITES = "favorites"

    /** Rows that come from one source stand together: "because:0" and "because:1" are both "because". */
    fun of(key: String) = key.substringBefore(':')
}

/**
 * Puts [all] into the viewer's [order] and leaves out what is hidden there. A row the order does not know, such as a new
 * library, follows the one it usually follows.
 */
internal fun <T> arrange(all: List<T>, order: List<String>, key: (T) -> String): List<T> {
    if (order.isEmpty()) return all
    val groups = all.groupBy { Rows.of(key(it)) }
    val known = order.map { it.removePrefix(UiSettings.HIDDEN) }
    val placed = known.filterTo(mutableListOf()) { it in groups }
    var last: String? = null
    groups.keys.forEach { row ->
        if (row !in known) placed.add(placed.indexOf(last) + 1, row)
        last = row
    }
    return placed.filter { UiSettings.HIDDEN + it !in order }.flatMap { groups.getValue(it) }
}

/** Rows the server needs longer for. They join the home page once it stands. [whole] is false when one of them failed. */
internal data class More(val because: List<Because> = emptyList(), val suggested: List<Item> = emptyList(), val upcoming: List<Item> = emptyList(), val whole: Boolean = true)

/**
 * Asks for what [order] does not hide, one after the other so a server on a phone keeps up, and only after the home page
 * itself has had its answers.
 */
@Composable
internal fun rememberMore(order: List<String>): More {
    val client = LocalContext.current.app.client
    val wanted = remember(order) { listOf(Rows.BECAUSE, Rows.SUGGESTED, Rows.UPCOMING).filter { UiSettings.HIDDEN + it !in order } }
    val key = "more:$wanted"
    // What did not come is asked for again on the next visit.
    val fresh = if ((ScreenCache.get(key)?.value as? More)?.whole == false) 0L else SIX_HOURS
    val load = rememberLoad(wanted, cacheKey = key, freshMs = fresh) {
        delay(1500)
        var whole = true
        suspend fun <T> row(name: String, ask: suspend () -> List<T>): List<T> = try {
            if (name in wanted) ask() else emptyList()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            whole = false
            emptyList()
        }
        More(row(Rows.BECAUSE) { client.because() }, row(Rows.SUGGESTED) { client.suggestions() }, row(Rows.UPCOMING) { client.upcoming() }, whole)
    }
    return (load.state as? Load.Ok)?.value ?: More()
}

private class RowChoice(val key: String, val name: String, val shown: Boolean)

/** Which rows the home page has, and in which order. */
@Composable
fun HomeRowsScreen(onBack: () -> Unit) {
    val app = LocalContext.current.app
    val scope = rememberCoroutineScope()
    val ui by app.ui.collectAsState()
    val libraries = rememberLoad(cacheKey = "libraries") { app.client.libraries() }
    HomeRowsContent((libraries.state as? Load.Ok)?.value.orEmpty(), ui.rows, onBack) { rows -> scope.launch { app.settings.updateUi { it.copy(rows = rows) } } }
}

@Composable
internal fun HomeRowsContent(libraries: List<Library>, order: List<String>, onBack: () -> Unit, onChange: (List<String>) -> Unit) {
    val usual = listOf(Rows.RESUME to stringResource(R.string.home_continue), Rows.RECENT to stringResource(R.string.home_recent)) +
        libraries.filter { it.hasTitles }.map { it.id.toString() to it.name } + listOf(
            Rows.BECAUSE to stringResource(R.string.row_because), Rows.SUGGESTED to stringResource(R.string.row_suggested),
            Rows.UPCOMING to stringResource(R.string.row_upcoming), Rows.FAVORITES to stringResource(R.string.tab_favorites),
        )
    val rows = arrange(usual, order.map { it.removePrefix(UiSettings.HIDDEN) }) { it.first }.map { (key, name) -> RowChoice(key, name, UiSettings.HIDDEN + key !in order) }
    fun save(next: List<RowChoice>) = onChange(next.map { if (it.shown) it.key else UiSettings.HIDDEN + it.key })
    fun move(from: Int, to: Int) = save(rows.toMutableList().apply { add(to, removeAt(from)) })
    Column(Modifier.fillMaxSize().background(Aurel.bg)) {
        PageHeading(stringResource(R.string.set_home_rows), onBack)
        LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxWidth(), contentPadding = PaddingValues(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 28.dp + LocalFoot.current)) {
            itemsIndexed(rows, key = { _, row -> row.key }) { i, row ->
                Row(Modifier.animateItem().fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        row.name, Modifier.weight(1f).graphicsLayer { alpha = if (row.shown) 1f else 0.5f },
                        style = MaterialTheme.typography.bodyLarge, color = Aurel.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    RowButton(PlayerIcons.Up, stringResource(R.string.row_up, row.name), on = i > 0) { move(i, i - 1) }
                    RowButton(PlayerIcons.Chevron, stringResource(R.string.row_down, row.name), on = i < rows.lastIndex) { move(i, i + 1) }
                    RowButton(if (row.shown) PlayerIcons.Eye else LibraryIcons.EyeOff, stringResource(if (row.shown) R.string.row_hide else R.string.row_show, row.name)) {
                        save(rows.map { if (it.key == row.key) RowChoice(row.key, row.name, !row.shown) else it })
                    }
                }
            }
            if (order.isNotEmpty()) item(key = "reset") { TextAction(stringResource(R.string.rows_reset), { onChange(emptyList()) }, Modifier.padding(top = 12.dp).offset(x = (-14).dp), padding = 14.dp) }
        }
    }
}

@Composable
private fun RowButton(icon: ImageVector, label: String, on: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).tvFocus()
            // Stays in the remote's way at the ends of the list, or the focus would jump to another button.
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { if (on) onClick() }.semantics { if (!on) disabled() },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = Aurel.text.copy(alpha = if (on) 1f else 0.3f), modifier = Modifier.size(22.dp)) }
}

/** Libraries whose newest titles make a home row. */
internal val Library.hasTitles: Boolean get() = type in setOf("movies", "tvshows", "homevideos", "mixed", null)
