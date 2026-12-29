package com.medram.aurelplayer.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.Choices
import com.medram.aurelplayer.core.Narrow
import com.medram.aurelplayer.core.Trait
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.ui.components.Chip
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.components.rememberLanding
import com.medram.aurelplayer.ui.looks.GroupName
import com.medram.aurelplayer.ui.looks.Settle
import com.medram.aurelplayer.ui.looks.TextAction
import com.medram.aurelplayer.ui.looks.languageName
import com.medram.aurelplayer.ui.looks.wideLook
import com.medram.aurelplayer.ui.theme.Aurel

private val latin = ('A'..'Z').map(Char::toString)
private val arabic = "اأإآبتثجحخدذرزسشصضطظعغفقكلمنهوي".map(Char::toString)

/**
 * What a library can be narrowed by: from the bottom on a phone, at the end side of a wide screen. The choices hold as soon
 * as it closes, however it closes. Continuing and ended are asked only of [series].
 */
@Composable
internal fun NarrowSheet(choices: Loaded<Choices>, start: Narrow, series: Boolean, onDone: (Narrow) -> Unit) {
    var narrow by remember { mutableStateOf(start) }
    SideSheet(narrow.count > 0, { narrow = Narrow() }, stringResource(R.string.narrow_show), { onDone(narrow) }) { Groups(choices, narrow, series, it) { new -> narrow = new } }
}

/** The filters of a page: from the bottom on a phone, at the end side of a wide screen. [show] names the button that closes it, which any way out does too. */
@Composable
internal fun SideSheet(chosen: Boolean, onClear: () -> Unit, show: String, onDone: () -> Unit, groups: @Composable (Modifier) -> Unit) {
    val done by rememberUpdatedState(onDone)
    val wide = wideLook()
    val open = remember { MutableTransitionState(false).apply { targetState = true } }
    Dialog({ done() }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { done() } }) {
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            AnimatedVisibility(
                open, Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter),
                enter = fadeIn(tween(160)) + if (wide) slideInHorizontally(tween(360, easing = Settle)) { if (rtl) -it / 3 else it / 3 } else slideInVertically(tween(360, easing = Settle)) { it / 3 },
            ) {
                val tall = (LocalConfiguration.current.screenHeightDp * 0.82f).dp
                Column(
                    (if (wide) Modifier.fillMaxHeight().width(420.dp) else Modifier.fillMaxWidth().heightIn(max = tall))
                        .background(Aurel.card2, if (wide) RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp) else RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                        // A tap between the choices must not close the sheet.
                        .pointerInput(Unit) { detectTapGestures { } }
                        .windowInsetsPadding(WindowInsets.safeDrawing),
                ) {
                    Text(
                        stringResource(R.string.narrow), Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 4.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge, color = Aurel.text,
                    )
                    groups(Modifier.weight(1f, fill = false))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextAction(stringResource(R.string.narrow_clear), onClear, Modifier.weight(1f), ready = chosen)
                        TextAction(show, { done() }, Modifier.weight(1.6f), solid = true)
                    }
                }
            }
        }
    }
}

/** A filter can be removed without opening the sheet or disturbing sort and watched status. */
@Composable
internal fun AppliedFilters(value: Narrow, change: (Narrow) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val audio = stringResource(R.string.narrow_audio)
    val subs = stringResource(R.string.narrow_subtitles)
    LazyRow(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        fun filter(key: String, label: @Composable () -> String, remove: () -> Narrow) {
            item(key = key) {
                Chip(label(), on = false, role = Role.Button, end = PlayerIcons.Close,
                    modifier = Modifier.background(Aurel.card2, CircleShape)) { change(remove()) }
            }
        }
        if (value.count > 1) item(key = "clear") {
            Chip(stringResource(R.string.narrow_clear), on = false, role = Role.Button) { change(Narrow()) }
        }
        value.letter?.let { filter("letter", { it }) { value.copy(letter = null) } }
        value.genres.forEach { filter("genre:$it", { it }) { value.copy(genres = value.genres - it) } }
        value.decades.forEach { filter("decade:$it", { "$it–${it + 9}" }) { value.copy(decades = value.decades - it) } }
        value.traits.forEach { filter("trait:$it", { stringResource(it.label) }) { value.copy(traits = value.traits - it) } }
        value.ratings.forEach { filter("rating:$it", { it }) { value.copy(ratings = value.ratings - it) } }
        value.audio.forEach { filter("audio:$it", { "$audio · ${languageName(it, locale)}" }) { value.copy(audio = value.audio - it) } }
        value.subtitles.forEach { filter("subs:$it", { "$subs · ${languageName(it, locale)}" }) { value.copy(subtitles = value.subtitles - it) } }
    }
}

@Composable
private fun Groups(choices: Loaded<Choices>, narrow: Narrow, series: Boolean, modifier: Modifier, onChange: (Narrow) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val known = (choices.state as? Load.Ok)?.value
    val landing = rememberLanding(true)
    val letters = remember(locale) { (if (locale.language == "ar") arabic + latin else latin + arabic) + Narrow.OTHER }
    val traits = remember(series) { if (series) Trait.entries else listOf(Trait.UHD, Trait.SUBTITLED) }
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 8.dp)) {
        item(key = "letter") {
            GroupName(stringResource(R.string.narrow_letter), Modifier.padding(horizontal = 10.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                items(letters, key = { it }) { letter ->
                    val on = narrow.letter == letter
                    Chip(letter, on, if (letter == letters.first()) Modifier.focusRequester(landing) else Modifier) { onChange(narrow.copy(letter = letter.takeUnless { on })) }
                }
            }
        }
        if (known == null && choices.state is Load.Loading) item(key = "waiting") {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(3) { Skeleton(Modifier.fillMaxWidth(0.9f - it * 0.15f).height(30.dp)) }
            }
        }
        if (known != null) {
            group(R.string.narrow_genre, known.genres, narrow.genres, { it }) { onChange(narrow.copy(genres = it)) }
            group(R.string.narrow_decade, known.decades, narrow.decades, { "$it–${it + 9}" }) { onChange(narrow.copy(decades = it)) }
        }
        group(R.string.narrow_more, traits, narrow.traits, { stringResource(it.label) }) { onChange(narrow.copy(traits = it)) }
        if (known != null) {
            group(R.string.narrow_rating, known.ratings, narrow.ratings, { it }) { onChange(narrow.copy(ratings = it)) }
            group(R.string.narrow_audio, known.audio.map { it.first }, narrow.audio, { languageName(it, locale) }) { onChange(narrow.copy(audio = it)) }
            group(R.string.narrow_subtitles, known.subtitles.map { it.first }, narrow.subtitles, { languageName(it, locale) }) { onChange(narrow.copy(subtitles = it)) }
        }
    }
}

/** One kind of choice: any number of them may be on. The remote starts at the [first] one. */
internal fun <T> LazyListScope.group(name: Int, all: List<T>, chosen: Set<T>, label: @Composable (T) -> String, first: Modifier = Modifier, onChange: (Set<T>) -> Unit) {
    if (all.isEmpty()) return
    item(key = name, contentType = "group") {
        GroupName(stringResource(name), Modifier.padding(horizontal = 10.dp))
        FlowRow(Modifier.padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            all.forEachIndexed { i, choice -> Chip(label(choice), choice in chosen, if (i == 0) first else Modifier) { onChange(if (choice in chosen) chosen - choice else chosen + choice) } }
        }
    }
}

private val Trait.label: Int
    get() = when (this) {
        Trait.UHD -> R.string.trait_uhd
        Trait.SUBTITLED -> R.string.trait_subtitled
        Trait.CONTINUING -> R.string.trait_continuing
        Trait.ENDED -> R.string.trait_ended
    }
