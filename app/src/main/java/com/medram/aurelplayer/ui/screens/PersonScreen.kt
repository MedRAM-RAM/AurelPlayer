package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Page
import com.medram.aurelplayer.core.Query
import com.medram.aurelplayer.core.SortBy
import com.medram.aurelplayer.core.page
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.components.SectionTitle
import com.medram.aurelplayer.ui.components.artworkShape
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.Story
import com.medram.aurelplayer.ui.looks.TitleMenu
import com.medram.aurelplayer.ui.looks.day
import com.medram.aurelplayer.ui.theme.Aurel
import java.time.LocalDate
import java.util.UUID

private const val HOUR = 3_600_000L

/** Someone from a title's cast or crew: who they are, and what the library has of them. */
@Composable
fun PersonScreen(id: String, name: String, actions: Actions, onBack: () -> Unit) {
    val client = LocalContext.current.app.client
    val person = remember(id) { UUID.fromString(id) }
    val about = rememberLoad(person, cacheKey = "item:$person", freshMs = HOUR) { client.item(person) }
    val query = remember(person) { Query(person = person, sort = SortBy.RELEASED, ascending = false) }
    val known = (about.state as? Load.Ok)?.value
    var menu by remember { mutableStateOf(false) }
    if (menu) TitleMenu(known ?: Item(person, name, ItemKind.PERSON), actions, onChanged = about.reload) { menu = false }
    PersonContent(known?.name ?: name, known, remember(person) { ScreenCache.obtain("person:$person") { LibraryResults() } }, actions, onBack, onMenu = { menu = true }) { client.page(query, it) }
}

@Composable
internal fun PersonContent(name: String, about: Item?, results: LibraryResults, actions: Actions, onBack: () -> Unit, onMenu: () -> Unit = {}, loadPage: suspend (Int) -> Page) {
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(results, attempt) {
        results.catchUp()
        results.collectPages(loadPage)
    }
    Column(Modifier.fillMaxSize().background(Aurel.bg)) {
        PageHeading(name, onBack) { RowButton(LibraryIcons.More, stringResource(R.string.more), onMenu) }
        val empty = stringResource(R.string.empty)
        BoxWithConstraints {
            // Beside the titles where there is room, so that it stays in sight while they are walked through.
            if (maxWidth >= 720.dp) Row {
                Column(Modifier.padding(start = 16.dp, top = 14.dp, end = 12.dp).width(236.dp)) {
                    Portrait(name, about, 132.dp)
                    About(about, lines = 5, Modifier.padding(top = 14.dp))
                }
                LibraryGrid(results, list = false, actions, empty, onRetry = { attempt++ }, Modifier.weight(1f))
            } else LibraryGrid(results, list = false, actions, empty, onRetry = { attempt++ }) {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        Portrait(name, about, 112.dp)
                        About(about, lines = 5, Modifier.weight(1f).padding(top = 2.dp))
                    }
                    SectionTitle(stringResource(R.string.person_titles), Modifier.offset(x = (-16).dp))
                }
            }
        }
    }
}

@Composable
private fun Portrait(name: String, about: Item?, width: Dp) {
    Box(Modifier.width(width).aspectRatio(2f / 3f).clip(artworkShape).background(Aurel.card), contentAlignment = Alignment.Center) {
        Text(name.take(1), style = MaterialTheme.typography.displaySmall, color = Aurel.dim)
        about?.posterUrl?.let { AsyncImage(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
    }
}

/** When and where someone was born, and who they are. */
@Composable
private fun About(about: Item?, lines: Int, modifier: Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    val today = remember { LocalDate.now().toEpochDay() }
    Column(modifier) {
        listOfNotNull(
            about?.since?.let { stringResource(R.string.person_born, day(it, locale, today)) }, about?.until?.let { stringResource(R.string.person_died, day(it, locale, today)) }, about?.place,
        ).forEach { Text(it, style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 24.sp), color = Aurel.text) }
        about?.overview?.takeIf { it.isNotBlank() }?.let { Story(it, lines = lines) }
    }
}
