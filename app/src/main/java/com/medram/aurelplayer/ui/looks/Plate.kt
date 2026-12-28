package com.medram.aurelplayer.ui.looks

import com.medram.aurelplayer.ui.screens.phoneInput

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.ui.platform.testTag
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.ui.components.Artwork
import com.medram.aurelplayer.ui.components.artworkShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.medram.aurelplayer.R
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.theme.Aurel
import kotlinx.coroutines.CancellationException

/**
 * A small window of choices. Back steps to [onBack] when there is one; a tap outside always closes it. The window itself
 * fills the screen: one that follows the size of its content is laid out without end while a text field is in it.
 */
@Composable
internal fun PlateDialog(onDismiss: () -> Unit, onBack: () -> Unit = onDismiss, casting: Boolean = false, content: @Composable () -> Unit) {
    val dismiss by rememberUpdatedState(onDismiss)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(dismissOnBackPress = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BackHandler { onBack() }
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { dismiss() } }.windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp).then(if (casting) Modifier.padding(top = if (television()) 56.dp else 36.dp).fillMaxHeight(0.58f) else Modifier), contentAlignment = if (casting) Alignment.TopEnd else Alignment.Center) {
            // A tap between the choices must not close the window. Weak TV boxes go from one page of it to the next at once.
            Box(Modifier.pointerInput(Unit) { detectTapGestures { } }.then(if (television()) Modifier else Modifier.animateContentSize(tween(240, easing = Settle)))) { content() }
        }
    }
}

/** The window's ground: what it is about, the choices, and below them [foot], which does not scroll away. */
@Composable
internal fun Plate(title: String, detail: String? = null, foot: (@Composable () -> Unit)? = null, lines: Int = 2, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.widthIn(max = 400.dp).fillMaxWidth().background(Aurel.card2, RoundedCornerShape(18.dp)).padding(10.dp)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = Aurel.text, maxLines = lines, overflow = TextOverflow.Ellipsis)
            if (!detail.isNullOrEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp), color = Aurel.muted, modifier = Modifier.padding(top = 2.dp))
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), content = content)
        if (foot != null) Box(Modifier.padding(top = 8.dp)) { foot() }
    }
}

/** The first page of the Classic menu scrolls as one sheet, even on a short screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TitleSheet(item: Item, note: String?, onDismiss: () -> Unit, choices: @Composable () -> Unit) {
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        contentWindowInsets = { WindowInsets(0) },
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        shape = shape, containerColor = Color.Transparent, contentColor = Aurel.text,
        dragHandle = null, scrimColor = Color.Black.copy(alpha = 0.45f),
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = LocalConfiguration.current.screenHeightDp.dp * 0.92f)
            .glass(shape, Aurel.card2, opacity = 0.82f).navigationBarsPadding().testTag("title-sheet")) {
            Box(Modifier.align(Alignment.CenterHorizontally).padding(vertical = 12.dp)
                .size(38.dp, 4.dp).background(Color.White.copy(alpha = 0.42f), RoundedCornerShape(2.dp)))
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp)) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Artwork(item.posterUrl ?: item.thumbUrl ?: item.backdropUrl,
                        Modifier.width(96.dp).aspectRatio(2f / 3f).clip(artworkShape))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(item.seriesName ?: item.name, Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleLarge, color = Aurel.text,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val detail = facts(item, timeWords()).wholeFacts()
                        if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall,
                            color = Aurel.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        item.overview?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                                color = Aurel.text.copy(alpha = 0.84f), maxLines = 4, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (!note.isNullOrBlank()) Text(note, Modifier.padding(12.dp), color = Aurel.text)
                Box(Modifier.padding(horizontal = 12.dp, vertical = 10.dp).fillMaxWidth().heightIn(min = 1.dp).background(Aurel.line))
                choices()
            }
        }
    }
}

/** One thing to do. */
@Composable
internal fun Entry(text: String, icon: ImageVector? = null, initial: Boolean = false, ready: Boolean = true, onClick: () -> Unit) {
    TextAction(text, onClick, Modifier.fillMaxWidth(), icon = icon, height = 50.dp, padding = 14.dp, start = true, initial = initial, ready = ready, style = MaterialTheme.typography.bodyLarge)
}

/** One thing to do that takes a second line to tell what it means. [end] is drawn in the ink of the line. */
@Composable
internal fun LongEntry(
    text: String, detail: String?, icon: ImageVector? = null, initial: Boolean = false, ready: Boolean = true, modifier: Modifier = Modifier, end: (@Composable (Color) -> Unit)? = null, onClick: () -> Unit,
) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val pressed by touches.collectIsPressedAsState()
    val ink = if (focused) Ink else Color.White
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = if (focused) 1f else if (pressed) 0.14f else 0f))
            .tvFocus(initial = initial, ring = false).clickable(touches, indication = null, role = Role.Button) { if (ready) onClick() }
            .semantics { if (!ready) disabled() }.graphicsLayer { alpha = if (ready) 1f else 0.45f }.padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = ink, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = ink)
            if (!detail.isNullOrBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = if (focused) Ink.copy(alpha = 0.74f) else Aurel.muted)
        }
        end?.invoke(ink)
    }
}

/** The name of a group of choices. */
@Composable
internal fun GroupName(text: String, modifier: Modifier = Modifier) {
    Text(
        text, modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall, color = Aurel.muted, fontWeight = FontWeight.SemiBold,
    )
}

/** One of several, the chosen one with a tick; [many] of them can be chosen together. White with dark words under the remote, like every other choice. */
@Composable
internal fun ChoiceRow(text: String, selected: Boolean, detail: String? = null, initial: Boolean = false, many: Boolean = false, ready: Boolean = true, font: FontFamily? = null, onClick: () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val pressed by touches.collectIsPressedAsState()
    val ink = if (focused) Ink else Color.White
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = if (focused) 1f else if (pressed) 0.14f else 0f))
            .tvFocus(initial = initial, ring = false).then(
                if (many) Modifier.toggleable(selected, touches, indication = null, role = Role.Checkbox) { if (ready) onClick() }
                else Modifier.selectable(selected, touches, indication = null, role = Role.RadioButton) { if (ready) onClick() },
            )
            .semantics { if (!ready) disabled() }.graphicsLayer { alpha = if (ready) 1f else 0.45f }.padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = ink, fontFamily = font)
            if (!detail.isNullOrBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = if (focused) Ink.copy(alpha = 0.74f) else Aurel.muted)
        }
        if (selected) Icon(PlayerIcons.Check, null, tint = ink, modifier = Modifier.size(20.dp))
    }
}

/** Asks for a name, or for a number of so many [digits]. */
@Composable
internal fun NameField(label: String, confirm: String, start: String = "", ready: Boolean = true, digits: Int = 0, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(start) }
    val whole = if (digits > 0) name.length == digits else name.isNotBlank()
    val done = { if (whole && ready) onDone(name.trim()) }
    Column(Modifier.padding(horizontal = 14.dp)) {
        OutlinedTextField(
            name, { name = if (digits > 0) it.mapNotNull { c -> Character.digit(c, 10).takeIf { d -> d >= 0 } }.take(digits).joinToString("") else it }, Modifier.fillMaxWidth().phoneInput(ready && digits == 0) { name = it }.tvFocus(initial = true, ring = false), label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(10.dp),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, keyboardType = if (digits > 0) KeyboardType.Number else KeyboardType.Text, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { done() },
        )
        TextAction(confirm, done, Modifier.padding(top = 12.dp, bottom = 6.dp).fillMaxWidth(), solid = true, ready = whole && ready)
    }
}

/** Asks before something that cannot be undone. The remote starts on the way [out]. */
@Composable
internal fun Confirm(title: String, text: String, note: String?, action: String, ready: Boolean, out: String = stringResource(R.string.cancel), onCancel: () -> Unit, onConfirm: () -> Unit) {
    Plate(
        title, listOfNotNull(text, note).joinToString("\n"),
        foot = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextAction(out, onCancel, Modifier.weight(1f), initial = true, solid = true)
                TextAction(action, onConfirm, Modifier.weight(1f), ready = ready)
            }
        },
    ) {}
}

/** Runs [block] and says whether it went well. */
internal suspend fun attempt(block: suspend () -> Unit): Boolean = try {
    block()
    true
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    false
}
