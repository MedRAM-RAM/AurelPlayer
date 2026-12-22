package com.medram.aurelplayer.ui.screens

import com.medram.aurelplayer.player.television
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import com.medram.aurelplayer.ui.theme.Aurel
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.ItemFilter
import com.medram.aurelplayer.core.Page
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.components.EmptyBox
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.Poster
import com.medram.aurelplayer.ui.components.Skeleton
import kotlinx.coroutines.delay

@Composable
fun SearchScreen(actions: Actions, onBack: (() -> Unit)? = null) {
    val client = LocalContext.current.app.client
    var query by rememberSaveable { mutableStateOf("") }
    var debounced by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(query) { delay(400); debounced = query.trim() }
    val load = rememberLoad<Page?>(debounced, cacheKey = "search:$debounced") { if (debounced.length < 2) null else client.items(null, search = debounced, limit = 60) }
    Column(Modifier.fillMaxSize().then(if (onBack == null) Modifier.windowInsetsPadding(WindowInsets.statusBars) else Modifier)) {
        if (onBack != null) PageHeading(stringResource(R.string.tab_search), onBack)
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            leadingIcon = { Icon(AurelIcons.Search, null) },
            placeholder = { Text(stringResource(R.string.search_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Aurel.card, unfocusedContainerColor = Aurel.card,
                focusedBorderColor = if (television()) Aurel.accent else Aurel.line2, unfocusedBorderColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
        ResultGrid(load, actions, emptyText = if (debounced.length < 2) stringResource(R.string.search_start) else stringResource(R.string.search_none))
    }
}

@Composable
fun FavoritesScreen(actions: Actions, onBack: (() -> Unit)? = null) {
    val client = LocalContext.current.app.client
    val load = rememberLoad<Page?>(Unit, cacheKey = "favorites", freshMs = 0) { client.items(null, filter = ItemFilter.FAVORITES, limit = 200) }
    Column(Modifier.fillMaxSize()) {
        PageHeading(stringResource(R.string.tab_favorites), onBack)
        ResultGrid(load, actions, stringResource(R.string.favorites_empty))
    }
}

@Composable
private fun ResultGrid(load: Loaded<Page?>, actions: Actions, emptyText: String) {
    when (val s = load.state) {
        is Load.Fail -> ErrorBox(s.message, load.reload)
        Load.Loading -> LazyVerticalGrid(GridCells.Adaptive(if (television()) 138.dp else 104.dp), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            items(12, contentType = { "placeholder" }) { Skeleton(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) }
        }
        is Load.Ok -> {
            val items = s.value?.items.orEmpty()
            if (items.isEmpty()) {
                EmptyBox(emptyText)
            } else {
                LazyVerticalGrid(GridCells.Adaptive(if (television()) 138.dp else 104.dp), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(items, key = { it.id }, contentType = { "poster" }) { Poster(it, { actions.open(it) }, width = Dp.Unspecified, modifier = Modifier.fillMaxWidth()) }
                }
            }
        }
    }
}
