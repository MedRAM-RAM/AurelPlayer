package com.medram.aurelplayer.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.core.Habitat
import com.medram.aurelplayer.core.changePassword
import com.medram.aurelplayer.core.habitat
import com.medram.aurelplayer.core.keep
import com.medram.aurelplayer.core.makeSeekPictures
import com.medram.aurelplayer.core.makesSeekPictures
import com.medram.aurelplayer.core.putFace
import com.medram.aurelplayer.core.rights
import com.medram.aurelplayer.player.television
import android.app.Activity
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.medram.aurelplayer.AurelApp
import com.medram.aurelplayer.BuildConfig
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Host
import com.medram.aurelplayer.core.KeepSettings
import com.medram.aurelplayer.core.Language
import com.medram.aurelplayer.core.Look
import com.medram.aurelplayer.core.Passthrough
import com.medram.aurelplayer.core.Place
import com.medram.aurelplayer.core.Places
import com.medram.aurelplayer.core.PlaybackMode
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.Refused
import com.medram.aurelplayer.core.Step
import com.medram.aurelplayer.player.Languages
import com.medram.aurelplayer.player.LocalLineSize
import com.medram.aurelplayer.player.R as PlayerR
import com.medram.aurelplayer.player.SubtitleSample
import com.medram.aurelplayer.player.SubtitleStyleEditor
import com.medram.aurelplayer.player.displayMode
import com.medram.aurelplayer.player.isTelevision
import com.medram.aurelplayer.player.setDisplayMode
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.Actions
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.looks.DOT
import com.medram.aurelplayer.ui.looks.NameField
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.looks.TextAction
import com.medram.aurelplayer.ui.looks.attempt
import com.medram.aurelplayer.ui.looks.bytes
import com.medram.aurelplayer.ui.looks.label
import com.medram.aurelplayer.ui.looks.pictures
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.looks.title
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.update.UpdateState
import com.medram.aurelplayer.update.WhatsNewDialog
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What every subject needs. */
private class Desk(val ctx: Context, val scope: CoroutineScope, val window: SettingsWindow, val p: PlayerSettings, val actions: Actions) {
    val app: AurelApp = ctx.app

    fun save(change: (PlayerSettings) -> PlayerSettings) { scope.launch { app.settings.updatePlayer(change) } }
}

@Composable
internal fun PartContent(part: SettingsPart, actions: Actions, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val window = remember { SettingsWindow() }
    val player by ctx.app.player.collectAsState()
    val desk = Desk(ctx, scope, window, player, actions)
    Column(modifier) {
        // Stays in sight while the choices below it change it.
        if (part == SettingsPart.SUBTITLES) Sample(desk.p)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp + LocalFoot.current)) {
            when (part) {
                SettingsPart.ACCOUNT -> desk.Account()
                SettingsPart.LOOK -> desk.Appearance()
                SettingsPart.SUBTITLES -> desk.Subtitles()
                SettingsPart.PLAYBACK -> desk.Playback()
                SettingsPart.CONTROLS -> desk.Controls()
                SettingsPart.DOWNLOADS -> desk.Downloads()
                SettingsPart.APP -> desk.About()
            }
        }
    }
    window.Show()
}

@Composable
private fun Desk.Account() {
    val session by app.settings.session.collectAsState(initial = app.client.session)
    val accounts by app.accounts.all.collectAsState()
    val asksWho by app.accounts.asksWho.collectAsState()
    val host = rememberHost()
    val words = timeWords()
    var admitting by remember { mutableStateOf(false) }
    if (admitting) AdmitDialog({ app.client.admit(it) }) { admitting = false }

    SetGroup {
        SetFact(stringResource(R.string.set_server), listOfNotNull(session?.serverName?.let(words::name), session?.displayAddress?.let(words::name)).joinToString(DOT))
        SetRow(stringResource(R.string.who_switch), session?.userName?.let(words::name)) { app.accounts.choosing.value = true }
        if (accounts.size > 1) SetSwitch(stringResource(R.string.who_ask), null, asksWho ?: ctx.isTelevision()) { v -> scope.launch { app.settings.setAsksWho(v) } }
        // A link stands for one person and cannot let anyone else in.
        if (session?.isAurelLink == false) SetRow(stringResource(R.string.admit), stringResource(R.string.admit_hint)) { admitting = true }
    }
    val name = session?.userName?.let(words::name).orEmpty()
    val aurel = host as? Host.Aurel
    SetGroup(stringResource(R.string.history), if (aurel?.guest == true) stringResource(R.string.history_own, name) else stringResource(R.string.history_note)) {
        SetSwitch(stringResource(R.string.history_save), stringResource(R.string.history_save_hint), p.history) { v -> save { it.copy(history = v) } }
        if (aurel != null && aurel.people && !aurel.guest) SetRow(stringResource(R.string.history_apart), stringResource(R.string.history_apart_hint, name)) { window.open { OwnPerson(name) } }
    }
    val direct = session?.isAurelLink == false
    val rights = rememberLoad(session?.userId, cacheKey = "rights", freshMs = 3_600_000) { app.client.rights() }
    val doing = rememberDoing()
    SetGroup(stringResource(R.string.account_title)) {
        // A link cannot change the account it stands for.
        if (direct) {
            val password = stringResource(R.string.account_password)
            val changed = stringResource(R.string.account_password_changed)
            SetRow(password) { window.open { PasswordWindow(window::close) { old, new -> window.close(); doing.run(changed) { app.client.changePassword(old, new) } } } }
        }
        val changed = stringResource(R.string.pictures_changed)
        val wrong = stringResource(R.string.pictures_wrong_file)
        val pick = rememberPicker("image/*", most = 10_000_000, onTooLarge = { doing.note = wrong }) { file ->
            if (!file.type.startsWith("image/")) doing.note = wrong else doing.run(changed) { app.client.putFace(file.bytes, file.type) }
        }
        if (pick != null) SetRow(stringResource(R.string.account_picture), stringResource(R.string.account_picture_hint), onClick = pick)
        if (direct) (rememberLoad(cacheKey = "habitat") { app.client.habitat() }.state as? Load.Ok)?.value?.let { start ->
            var habitat by remember { mutableStateOf(start) }
            fun keep(new: Habitat) {
                val old = habitat
                habitat = new
                scope.launch { if (attempt { app.client.keep(new) }) ScreenCache.put("habitat", new) else habitat = old }
            }
            SetSwitch(stringResource(R.string.account_missing), stringResource(R.string.account_missing_hint), habitat.showMissing) { keep(habitat.copy(showMissing = it)) }
            SetSwitch(stringResource(R.string.account_hide_watched), stringResource(R.string.account_hide_watched_hint), habitat.hideWatched) { keep(habitat.copy(hideWatched = it)) }
        }
        if ((rights.state as? Load.Ok)?.value?.admin == true) SetRow(stringResource(R.string.jellyfin_title), stringResource(R.string.jellyfin_hint), LibraryIcons.Server, leads = true) { actions.go(Route.Jellyfin) }
        DoingNote(doing)
    }
    SetGroup { SetRow(stringResource(R.string.set_sign_out), danger = true) { scope.launch { app.accounts.signOut() } } }
}

/** Asks for the password there is and for the new one. */
@Composable
private fun PasswordWindow(onDismiss: () -> Unit, onDone: (String, String) -> Unit) = PlateDialog(onDismiss) {
    var old by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    val fits = new.isNotEmpty() && new == again
    Plate(stringResource(R.string.account_password), stringResource(R.string.account_password_text), foot = { TextAction(stringResource(R.string.save), { onDone(old, new) }, Modifier.fillMaxWidth(), solid = true, ready = fits) }) {
        Column(Modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Secret(R.string.account_password_old, old, first = true) { old = it }
            Secret(R.string.account_password_new, new) { new = it }
            Secret(R.string.account_password_again, again) { again = it }
        }
    }
}

@Composable
private fun Secret(label: Int, value: String, first: Boolean = false, onChange: (String) -> Unit) = OutlinedTextField(
    value, onChange, Modifier.fillMaxWidth().tvFocus(initial = first, ring = false), label = { Text(stringResource(label)) }, singleLine = true, shape = RoundedCornerShape(10.dp),
    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
)

@Composable
private fun Desk.OwnPerson(name: String) {
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<Int?>(null) }
    PlateDialog({ if (!busy) window.close() }) {
        Plate(stringResource(R.string.history_apart), stringResource(R.string.history_apart_text, name)) {
            NameField(stringResource(R.string.person_name), stringResource(if (busy) R.string.person_busy else R.string.person_start), ready = !busy) { wanted ->
                busy = true
                note = null
                scope.launch {
                    try {
                        app.accounts.goOnAs(wanted)
                        window.close()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        note = (e as? Refused)?.why?.personText ?: R.string.person_failed
                    }
                    busy = false
                }
            }
            note?.let { Text(stringResource(it), Modifier.padding(horizontal = 14.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium, color = Aurel.danger) }
        }
    }
}

@Composable
private fun Desk.Appearance() {
    val ui by app.ui.collectAsState()
    val tv = television()
    SetGroup {
        SetRow(stringResource(R.string.set_look), stringResource(ui.look.title), LibraryIcons.Layers, leads = true) { actions.go(Route.Looks) }
        SetRow(stringResource(R.string.set_title_design),
            stringResource(ui.app.details?.layout?.label ?: R.string.design_as_it_is),
            LibraryIcons.Film, leads = true) { actions.go(Route.TitleLooks) }
        if (ui.look != Look.CLASSIC) {
            SetRow(stringResource(R.string.set_home_rows), stringResource(R.string.set_home_rows_hint), LibraryIcons.List, leads = true) { actions.go(Route.HomeRows) }
        }
        SetRow(stringResource(if (tv) R.string.set_places else R.string.set_bar),
            stringResource(R.string.player_look_own).takeIf { ui.app.plainBar() != ui.app },
            PlayerIcons.Home, leads = true) { actions.go(Route.BarLooks) }
        SetRow(stringResource(R.string.set_libraries), stringResource(R.string.player_look_own).takeIf { ui.app.plainLibraries() != ui.app },
            PlayerIcons.Shelves, leads = true) { actions.go(Route.LibraryLooks) }
        SetRow(stringResource(R.string.set_player_look), stringResource(if (ui.ownPlayer) R.string.player_look_own else R.string.player_look_same),
            PlayerIcons.Play, leads = true) { actions.go(Route.PlayerLooks) }
    }
    SetGroup {
        val language = stringResource(R.string.set_app_language)
        val languages = Language.choices(stringResource(R.string.language_device))
        val tag = Language.of(ctx)
        SetRow(language, languages.firstOrNull { it.first == tag }?.second, LibraryIcons.Globe) {
            window.pick(language, languages, tag) {
                Language.choose(ctx, it)
                (ctx as? Activity)?.recreate()
            }
        }
        val screen = stringResource(PlayerR.string.tools_television)
        val modes = listOf("auto" to stringResource(PlayerR.string.tools_system), "tv" to stringResource(PlayerR.string.tools_box), "phone" to stringResource(PlayerR.string.tools_phone))
        SetRow(screen, modes.firstOrNull { it.first == ctx.displayMode() }?.second, if (tv) LibraryIcons.TV else LibraryIcons.Phone) { window.pick(screen, modes, ctx.displayMode()) { ctx.setDisplayMode(it) } }
    }
    SetGroup {
        if (ui.look == Look.CLASSIC) SetSwitch(stringResource(R.string.set_living), checked = ui.app.living) { on ->
            scope.launch { app.settings.updateUi { it.copy(app = it.app.copy(living = on)) } }
        }
        SetSwitch(stringResource(R.string.set_opening), stringResource(R.string.set_opening_hint), ui.opening) { on -> scope.launch { app.settings.updateUi { it.copy(opening = on) } } }
        SetSwitch(stringResource(R.string.set_veil), stringResource(R.string.set_veil_hint), ui.veil) { on -> scope.launch { app.settings.updateUi { it.copy(veil = on) } } }
    }
}

private val sampleGround = Brush.linearGradient(listOf(Color(0xFF6D7F92), Color(0xFF39424F), Color(0xFF8A7256)))

/** A picture of the library with a line of subtitles on it. */
@Composable
private fun Sample(p: PlayerSettings) {
    val picture = remember { (ScreenCache.get("home")?.value as? Home)?.pictures()?.firstOrNull()?.backdropUrl }
    Box(Modifier.fillMaxWidth().padding(top = 14.dp).height(180.dp).clip(RoundedCornerShape(16.dp)).background(sampleGround)) {
        if (picture != null) AsyncImage(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        SubtitleSample(p, Modifier.fillMaxSize())
    }
}

/** ISO 639-2/B codes, as Jellyfin stores them. */
private val languages = listOf("", "ara", "eng", "fre", "spa", "ger", "ita", "por", "tur", "rus", "jpn", "kor", "chi", "hin", "ben", "ind", "per", "urd")

/** ISO 639-2/B to a tag Locale understands, for the display name. */
private fun iso1(code: String) = when (code) {
    "ara" -> "ar"; "eng" -> "en"; "fre" -> "fr"; "spa" -> "es"; "ger" -> "de"; "ita" -> "it"; "por" -> "pt"; "tur" -> "tr"
    "rus" -> "ru"; "jpn" -> "ja"; "kor" -> "ko"; "chi" -> "zh"; "hin" -> "hi"; "ben" -> "bn"; "ind" -> "id"; "per" -> "fa"; "urd" -> "ur"; else -> code
}

@Composable
private fun Desk.Subtitles() {
    val auto = stringResource(R.string.auto)
    val names = languages.map { code -> code to if (code.isEmpty()) auto else Locale.forLanguageTag(iso1(code)).displayLanguage.ifEmpty { code } }
    val habits by produceState(app.client.lastHabits) { value = app.client.habits() }
    // Automatic is the language the account asks for, and without one the subtitles speak that of the app.
    fun name(code: String, usual: String?) = if (code.isNotEmpty()) names.firstOrNull { it.first == code }?.second ?: code else listOfNotNull(auto, Languages.displayName(usual)).joinToString(" · ")
    fun saveLanguage(change: (PlayerSettings) -> PlayerSettings) { save(change); scope.launch { app.client.saveLanguages(p, change(p)) } }
    CompositionLocalProvider(LocalLineSize provides 16.sp) {
        SetGroup(stringResource(R.string.set_subtitle_style)) { SubtitleStyleEditor(p, ::save, Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) }
    }
    SetGroup(stringResource(R.string.set_languages)) {
        val audio = stringResource(R.string.set_audio_language)
        val subs = stringResource(R.string.set_subtitle_language)
        SetRow(audio, name(p.audioLanguage, habits?.audio)) { window.pick(audio, names, p.audioLanguage) { v -> saveLanguage { it.copy(audioLanguage = v) } } }
        SetRow(subs, name(p.subtitleLanguage, habits?.subtitle ?: Locale.getDefault().language)) { window.pick(subs, names, p.subtitleLanguage) { v -> saveLanguage { it.copy(subtitleLanguage = v) } } }
        SetSwitch(stringResource(R.string.set_sync), stringResource(R.string.set_sync_hint), p.syncSubtitles) { v -> save { it.copy(syncSubtitles = v) } }
    }
    SetGroup(stringResource(PlayerR.string.tools_sound)) {
        val pass = stringResource(R.string.set_passthrough)
        val choices = listOf(Passthrough.DEFAULT to stringResource(R.string.passthrough_default), Passthrough.OFF to stringResource(R.string.passthrough_off))
        SetRow(pass, choices.first { it.first == p.passthrough }.second) { window.pick(pass, choices, p.passthrough) { v -> save { it.copy(passthrough = v) } } }
        SetSwitch(stringResource(PlayerR.string.tools_background), null, p.backgroundPlayback) { v -> save { it.copy(backgroundPlayback = v) } }
    }
}

@Composable
private fun Desk.Playback() {
    val auto = stringResource(R.string.auto)
    val noLimit = stringResource(R.string.no_limit)
    val never = stringResource(R.string.never)
    SetGroup(stringResource(R.string.set_episodes)) {
        SetSwitch(stringResource(R.string.set_auto_next), null, p.autoNextEpisode) { v -> save { it.copy(autoNextEpisode = v) } }
        SetSwitch(stringResource(R.string.set_auto_skip), stringResource(R.string.set_auto_skip_hint), p.autoSkipSegments) { v -> save { it.copy(autoSkipSegments = v) } }
        SetSwitch(stringResource(R.string.set_find_intros), stringResource(R.string.set_find_intros_hint), p.findIntros) { v -> save { it.copy(findIntros = v) } }
        SetSwitch(stringResource(R.string.set_intros), stringResource(R.string.set_intros_hint), p.cinemaIntros) { v -> save { it.copy(cinemaIntros = v) } }
        val still = stringResource(R.string.set_still_watching)
        val counts = listOf(0, 2, 3, 5).map { it to if (it == 0) never else stringResource(R.string.after_episodes, it) }
        SetRow(still, counts.firstOrNull { it.first == p.stillWatchingAfter }?.second) { window.pick(still, counts, p.stillWatchingAfter) { v -> save { it.copy(stillWatchingAfter = v) } } }
    }
    SetGroup(stringResource(R.string.set_picture)) {
        val mode = stringResource(R.string.set_playback_mode)
        val modes = listOf(PlaybackMode.AUTO to stringResource(R.string.mode_auto), PlaybackMode.DIRECT to stringResource(R.string.mode_direct), PlaybackMode.TRANSCODE to stringResource(R.string.mode_transcode))
        SetRow(mode, modes.first { it.first == p.playbackMode }.second) { window.pick(mode, modes, p.playbackMode) { v -> save { it.copy(playbackMode = v) } } }
        val quality = stringResource(R.string.set_max_quality)
        val rates = listOf(0, 60, 40, 20, 12, 8, 4, 2).map { it to if (it == 0) noLimit else "$it Mbps" }
        SetRow(quality, if (p.maxBitrateMbps == 0) noLimit else "${p.maxBitrateMbps} Mbps") { window.pick(quality, rates, p.maxBitrateMbps) { v -> save { it.copy(maxBitrateMbps = v) } } }
        val cache = stringResource(R.string.set_cache)
        val sizes = listOf(0, 64, 128, 256, 512).map { it to if (it == 0) auto else "$it MB" }
        SetRow(cache, if (p.cacheMb == 0) auto else "${p.cacheMb} MB") { window.pick(cache, sizes, p.cacheMb) { v -> save { it.copy(cacheMb = v) } } }
        SetSwitch(stringResource(R.string.set_dovi_fallback), stringResource(R.string.set_dovi_fallback_hint), p.doviFallback) { v -> save { it.copy(doviFallback = v) } }
        if (ctx.isTelevision()) SetSwitch(stringResource(R.string.set_match_rate), stringResource(R.string.set_match_rate_hint), p.matchRate) { v -> save { it.copy(matchRate = v) } }
    }
}

@Composable
private fun Desk.Controls() {
    SetGroup {
        val seek = stringResource(R.string.set_seek_step)
        val steps = listOf(5, 10, 15, 30).map { it to pluralStringResource(R.plurals.seconds, it, it) }
        SetRow(seek, steps.firstOrNull { it.first == p.seekStepSec }?.second) { window.pick(seek, steps, p.seekStepSec) { v -> save { it.copy(seekStepSec = v) } } }
        if (!ctx.isTelevision()) {
            SetSwitch(stringResource(R.string.set_gestures), stringResource(R.string.set_gestures_hint), p.gestures) { v -> save { it.copy(gestures = v) } }
            val speed = stringResource(R.string.set_long_press_speed)
            SetRow(speed, "${p.longPressSpeed}×") { window.pick(speed, listOf(1.5f, 2f, 2.5f, 3f).map { it to "$it×" }, p.longPressSpeed) { v -> save { it.copy(longPressSpeed = v) } } }
        }
    }
    SetGroup(stringResource(R.string.seek_group)) {
        // The remote seeks step by step and has no use for a second tap.
        if (!ctx.isTelevision()) SetSwitch(stringResource(R.string.seek_pictures), stringResource(R.string.seek_pictures_hint), p.seekPictures) { v -> save { it.copy(seekPictures = v) } }
        SeekPictures()
    }
}

/** The pictures come from the server, which makes them only when it is told to. */
@Composable
private fun Desk.SeekPictures() {
    val session by app.settings.session.collectAsState(initial = app.client.session)
    val rights = rememberLoad(session?.userId, cacheKey = "rights", freshMs = 3_600_000) { app.client.rights() }
    val host = rememberHost()
    if ((rights.state as? Load.Ok)?.value?.admin != true || session?.isAurelLink != false) {
        SetFact(stringResource(R.string.seek_server), stringResource(if (host is Host.Aurel) R.string.seek_server_aurel else R.string.seek_server_other))
        return
    }
    val doing = rememberDoing()
    val load = rememberLoad(cacheKey = "seek_pictures") { app.client.makesSeekPictures() }
    val makes = (load.state as? Load.Ok)?.value ?: return
    val started = stringResource(R.string.seek_server_started)
    SetSwitch(stringResource(R.string.seek_server), stringResource(R.string.seek_server_hint), makes) { on ->
        doing.run(if (on) started else null, after = { ScreenCache.put("seek_pictures", on); load.reload() }) { app.client.makeSeekPictures(on) }
    }
    DoingNote(doing)
}

@Composable
private fun Desk.Downloads() {
    val kept by app.client.downloads.list.collectAsState()
    val keep by app.settings.keep.collectAsState(initial = KeepSettings())
    val places by produceState(emptyList<Place>()) { value = withContext(Dispatchers.IO) { Places.all(ctx) } }
    val words = timeWords()
    fun update(change: (KeepSettings) -> KeepSettings) { scope.launch { app.settings.updateKeep(change) } }
    val here = kept.filter { it.step == Step.READY }
    SetGroup {
        SetRow(
            stringResource(R.string.downloads_here), leads = true,
            value = if (here.isEmpty()) stringResource(R.string.downloads_none) else pluralStringResource(R.plurals.titles_count, here.size, here.size) + DOT + words.name(bytes(here.sumOf { it.bytes })),
        ) { actions.go(Route.Downloads) }
    }
    SetGroup {
        SetSwitch(stringResource(R.string.keep_wifi), stringResource(R.string.keep_wifi_hint), keep.wifiOnly) { v -> update { it.copy(wifiOnly = v) } }
        SetSwitch(stringResource(R.string.keep_tidy), stringResource(R.string.keep_tidy_hint), keep.tidy) { v -> update { it.copy(tidy = v) } }
        // A choice only for a device with a card or a drive.
        if (places.size > 1) {
            val title = stringResource(R.string.keep_place)
            val own = stringResource(R.string.keep_place_own)
            val names = places.mapIndexed { i, it -> it.root.path to (if (i == 0) own else it.name?.let(words::name) ?: it.root.path) + DOT + stringResource(R.string.downloads_free, words.name(bytes(it.free))) }
            val chosen = app.keeper.place(places)?.root?.path.orEmpty()
            SetRow(title, names.toMap()[chosen]) { window.pick(title, names, chosen) { v -> update { it.copy(place = v) } } }
        }
    }
}

@Composable
private fun Desk.About() {
    val updater = app.updater
    val update by updater.state.collectAsState()
    SetGroup(stringResource(R.string.update_section), stringResource(R.string.update_auto_hint)) {
        val status = when (val u = update) {
            UpdateState.Checking -> stringResource(R.string.update_checking)
            UpdateState.UpToDate -> stringResource(R.string.update_latest)
            UpdateState.Offline -> stringResource(R.string.update_offline)
            is UpdateState.Available -> stringResource(R.string.update_available, u.release.name)
            is UpdateState.Downloading -> stringResource(R.string.update_downloading, u.release.name, u.percent)
            is UpdateState.Verifying -> stringResource(R.string.update_verifying, u.release.name)
            is UpdateState.Ready -> stringResource(R.string.update_ready, u.release.name)
            is UpdateState.Failed -> stringResource(R.string.update_failed, u.release.name)
            UpdateState.Idle -> stringResource(R.string.update_installed, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
        }
        val (label, action) = when (val u = update) {
            is UpdateState.Available -> stringResource(R.string.update_download) to { updater.download(u.release) }
            is UpdateState.Failed -> stringResource(R.string.update_retry) to { updater.download(u.release) }
            is UpdateState.Downloading -> stringResource(R.string.cancel) to { updater.cancel() }
            is UpdateState.Ready -> stringResource(R.string.update_install) to { (ctx as? Activity)?.let(updater::install); Unit }
            else -> stringResource(R.string.update_check) to { updater.check() }
        }
        SetRow(label, if (updater.stopped) stringResource(R.string.update_stop_hint) else status) { if (!updater.stopped) action() }
        SetSwitch(stringResource(R.string.update_beta), stringResource(R.string.update_beta_hint), updater.beta) { updater.beta = it }
        SetSwitch(stringResource(R.string.update_wifi), stringResource(R.string.update_wifi_hint), updater.wifiOnly) { updater.wifiOnly = it }
        val interval = stringResource(R.string.update_interval)
        val hours = listOf(6, 12, 24).map { it to stringResource(R.string.update_interval_value, it) }
        SetRow(interval, stringResource(R.string.update_interval_value, updater.intervalHours)) { window.pick(interval, hours, updater.intervalHours) { updater.intervalHours = it } }
        SetSwitch(stringResource(R.string.update_stop), stringResource(R.string.update_stop_hint), updater.stopped) { updater.stopped = it }
    }
    SetGroup(stringResource(R.string.set_about)) {
        SetRow(stringResource(R.string.update_whats_new_this)) { window.open { WhatsNewDialog(updater, window::close) } }
        SetFact(stringResource(R.string.set_version), BuildConfig.VERSION_NAME)
        SetSwitch(stringResource(R.string.set_usage), stringResource(R.string.set_usage_hint), app.usage.on) { app.usage.on = it }
        SetFact(stringResource(R.string.set_license), "GPL-3.0 · MedRAM")
        SetRow("Ko-fi", icon = PlayerIcons.External) {
            val link = "https://ko-fi.com/medram"
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(ctx, link, Toast.LENGTH_LONG).show()
            }
        }
    }
}
