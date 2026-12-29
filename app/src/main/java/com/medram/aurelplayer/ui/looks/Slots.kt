package com.medram.aurelplayer.ui.looks

import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.medram.aurelplayer.R
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.player.LocalLook
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.core.Ground
import com.medram.aurelplayer.ui.theme.LocalAppParts

/** The colour a title's pages stand on: the viewer's own, the one its picture is about, or the look's own while that is not known. */
private fun groundOf(item: Item?, own: Color, chosen: Boolean): Color = if (chosen) own else Ground.of(item?.hash)?.let(::Color) ?: own

@Composable
internal fun groundOf(item: Item?): Color {
    val own = LocalLook.current.ground
    val chosen = LocalAppParts.current.ground != null
    return remember(item?.hash, own, chosen) { groundOf(item, own, chosen) }
}

/** Turns the pages' ground to the colour of the title they stand on, once the focus rests on it. */
@Composable
internal fun SceneGround(scene: Scene) {
    val ground = groundOf(rememberSettled(scene.item))
    LaunchedEffect(ground) { scene.ground.animateTo(ground, tween(450, easing = Settle)) }
}

/** What a place in a list is called. An episode has the name of its series. */
@Composable
internal fun Slot.title(): String = when (this) {
    is Slot.All -> stringResource(R.string.library_all, library.name)
    is Slot.Who -> person.name
    is Slot.Title -> item.seriesName ?: item.name
}

@Composable
internal fun Slot.line(words: TimeWords): String = when (this) {
    is Slot.Title -> facts(item, words)
    is Slot.All -> stringResource(R.string.library_all_hint)
    is Slot.Who -> person.role.orEmpty()
}

internal val Slot.wide: String? get() = when (this) {
    is Slot.Title -> item.picture
    is Slot.All -> library.imageUrl
    is Slot.Who -> person.imageUrl
}

internal val Slot.item: Item? get() = (this as? Slot.Title)?.item
