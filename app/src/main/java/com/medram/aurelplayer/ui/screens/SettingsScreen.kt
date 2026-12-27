package com.medram.aurelplayer.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.BuildConfig
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Host
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.core.Step
import com.medram.aurelplayer.core.isHere
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.isTelevision
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.looks.DOT
import com.medram.aurelplayer.ui.looks.Ink
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.looks.title
import com.medram.aurelplayer.ui.looks.wideLook
import com.medram.aurelplayer.ui.theme.Aurel

/** What the settings are about, each on a page of its own. */
internal enum class SettingsPart(@StringRes val title: Int, val icon: ImageVector) {
    ACCOUNT(R.string.part_account, LibraryIcons.Person),
    LOOK(R.string.part_look, LibraryIcons.Layers),
    SUBTITLES(R.string.part_subtitles, PlayerIcons.Captions),
    PLAYBACK(R.string.part_playback, PlayerIcons.Play),
    CONTROLS(R.string.part_controls, PlayerIcons.Options),
    DOWNLOADS(R.string.part_downloads, PlayerIcons.Download),
    APP(R.string.part_app, PlayerIcons.Details),
}

/**
 * The settings: who is signed in, then one line per subject with how it stands. Where there is room the subject opens beside
 * the list, and a remote sees it as soon as it reaches the line.
 */
@Composable
fun SettingsScreen(actions: Actions, onBack: (() -> Unit)? = null) {
    val app = LocalContext.current.app
    val session by app.settings.session.collectAsState(initial = app.client.session)
    if (!wideLook()) {
        Column(Modifier.fillMaxSize()) {
            SettingsHeading(onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 32.dp + LocalFoot.current)) {
                Hub(session, null, actions) { actions.go(Route.SettingsPage(it.name)) }
            }
        }
        return
    }
    val tv = television()
    var open by rememberSaveable { mutableStateOf(SettingsPart.LOOK) }
    val list = remember { FocusRequester() }
    Column(Modifier.fillMaxSize()) {
        SettingsHeading(onBack)
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(
                // The scroll goes outside: inside the group it would be the child the remote comes back to, and not the line.
                Modifier.width(300.dp).fillMaxHeight().verticalScroll(rememberScrollState()).then(if (tv) Modifier.focusRestorer(list).focusGroup() else Modifier).padding(bottom = 24.dp + LocalFoot.current),
            ) { Hub(session, open, actions, list) { open = it } }
            Box(Modifier.weight(1f).fillMaxHeight().then(if (tv) Modifier.focusGroup() else Modifier)) { key(open) { PartContent(open, actions, Modifier.widthIn(max = 640.dp)) } }
        }
    }
}

/** One subject on a page of its own. */
@Composable
internal fun SettingsPartScreen(name: String, actions: Actions, onBack: () -> Unit) {
    val part = SettingsPart.entries.firstOrNull { it.name == name } ?: SettingsPart.APP
    Column(Modifier.fillMaxSize()) {
        PageHeading(stringResource(part.title), onBack)
        PartContent(part, actions, Modifier.padding(horizontal = 12.dp).widthIn(max = 640.dp))
    }
}

/** [open] is the subject shown beside the list, null where each opens on a page of its own. */
@Composable
private fun Hub(session: Session?, open: SettingsPart?, actions: Actions, first: FocusRequester? = null, onOpen: (SettingsPart) -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.app
    val words = timeWords()
    val ui by app.ui.collectAsState()
    val host = rememberHost()
    val kept by app.client.downloads.list.collectAsState()
    val here = kept.count { it.step == Step.READY }
    val step = app.player.collectAsState().value.seekStepSec
    // Where the remote starts. Following [open] would pull it back while it moves on.
    val start = remember { open }

    @Composable
    fun line(part: SettingsPart, value: String?) = SetRow(
        stringResource(part.title), value, part.icon, leads = open == null, lit = part == open, lines = 2,
        modifier = (if (part == SettingsPart.LOOK && first != null) Modifier.focusRequester(first) else Modifier).then(if (open != null && television()) Modifier.onFocusChanged { if (it.isFocused) onOpen(part) } else Modifier),
        initial = television() && part == start,
    ) { onOpen(part) }

    if (session != null) Profile(session, open == SettingsPart.ACCOUNT, if (open != null && television()) Modifier.onFocusChanged { if (it.isFocused) onOpen(SettingsPart.ACCOUNT) } else Modifier) { onOpen(SettingsPart.ACCOUNT) }
    SetGroup {
        line(SettingsPart.LOOK, stringResource(ui.look.title))
        line(SettingsPart.SUBTITLES, stringResource(R.string.part_subtitles_hint))
        line(SettingsPart.PLAYBACK, stringResource(R.string.part_playback_hint))
        // A remote has no gestures, only the step it seeks by.
        line(SettingsPart.CONTROLS, if (ctx.isTelevision()) stringResource(R.string.set_seek_step) + DOT + pluralStringResource(R.plurals.seconds, step, step) else stringResource(R.string.part_controls_hint))
        // With the server on this very device there is nothing to download.
        if (!app.client.isHere || kept.isNotEmpty()) line(SettingsPart.DOWNLOADS, if (here == 0) stringResource(R.string.downloads_none) else pluralStringResource(R.plurals.titles_count, here, here))
    }
    SetGroup {
        SetRow(stringResource(R.string.devices), stringResource(R.string.devices_hint), PlayerIcons.Cast, leads = open == null, lines = 2) { actions.go(Route.Devices) }
        SetRow(stringResource(R.string.together), stringResource(R.string.together_short), PlayerIcons.People, leads = open == null, lines = 2) { actions.go(Route.Together) }
        val version = when (host) {
            is Host.Aurel -> stringResource(R.string.server_version, words.name(host.version))
            is Host.Old -> stringResource(R.string.server_old, words.name(host.version))
            Host.Jellyfin, Host.Unknown -> null
        }
        if (version != null) SetRow("Aurel Server", version, LibraryIcons.Server, leads = open == null, lines = 2) { actions.go(Route.Server) }
    }
    SetGroup { line(SettingsPart.APP, stringResource(R.string.set_version) + " " + words.name(BuildConfig.VERSION_NAME)) }
}

/** Who is signed in, and where. */
@Composable
private fun Profile(session: Session, lit: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val ink = if (focused) Ink else Color.White
    val words = timeWords()
    Row(
        modifier.fillMaxWidth().padding(top = if (wideLook()) 14.dp else 6.dp).clip(RoundedCornerShape(16.dp)).background(if (focused) Color.White else if (lit) Aurel.card2 else Aurel.card)
            .tvFocus(ring = false).clickable(touches, indication = null, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(if (focused) Color(0xFFE4E4E7) else Color(0xFF2A2A30)), contentAlignment = Alignment.Center) {
            Text(session.userName.trim().take(1).uppercase(), style = MaterialTheme.typography.titleLarge, color = ink)
            AsyncImage(session.picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Column(Modifier.weight(1f)) {
            Text(session.userName, style = MaterialTheme.typography.titleMedium, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(stringResource(R.string.part_account), words.name(session.serverName)).filter { it.isNotBlank() }.joinToString(DOT), style = MaterialTheme.typography.bodySmall, color = if (focused) Ink.copy(alpha = 0.74f) else Aurel.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (!wideLook()) Icon(PlayerIcons.Back, null, tint = Aurel.dim, modifier = Modifier.size(18.dp).graphicsLayer { scaleX = -1f })
    }
}

@Composable
private fun SettingsHeading(onBack: (() -> Unit)?) {
    val window = remember { SettingsWindow() }
    val ctx = LocalContext.current
    val actions: @Composable () -> Unit = {
        androidx.compose.material3.TextButton(modifier = Modifier.tvFocus(), onClick = { window.open { FeedbackDialog(window::close) } }) {
            Text(stringResource(R.string.feedback_title), maxLines = 1)
        }
        androidx.compose.material3.TextButton(modifier = Modifier.tvFocus(), onClick = {
            try {
                ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://ko-fi.com/medram")))
            } catch (_: android.content.ActivityNotFoundException) {
                android.widget.Toast.makeText(ctx, "https://ko-fi.com/medram", android.widget.Toast.LENGTH_LONG).show()
            }
        }) { Text("Ko-fi") }
    }
    val title = stringResource(R.string.tab_settings)
    if (wideLook()) PageHeading(title, onBack, end = actions) else {
        PageHeading(title, onBack)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { actions() }
    }
    window.Show()
}
