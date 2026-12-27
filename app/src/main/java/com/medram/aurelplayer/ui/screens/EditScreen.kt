package com.medram.aurelplayer.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.ui.LocalFoot
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Credit
import com.medram.aurelplayer.core.Details
import com.medram.aurelplayer.core.Editable
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.editable
import com.medram.aurelplayer.core.save
import com.medram.aurelplayer.core.take
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.components.ErrorBox
import com.medram.aurelplayer.ui.components.Skeleton
import com.medram.aurelplayer.ui.looks.ChoiceRow
import com.medram.aurelplayer.ui.looks.Confirm
import com.medram.aurelplayer.ui.looks.DOT
import com.medram.aurelplayer.ui.looks.GroupName
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.looks.TextAction
import com.medram.aurelplayer.ui.looks.day
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.theme.Aurel
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

/** What the server says about a title, to be put right by an administrator. Nothing is sent before Save. */
@Composable
fun EditScreen(id: String, name: String, onBack: () -> Unit) {
    val client = LocalContext.current.app.client
    val item = remember(id) { UUID.fromString(id) }
    EditContent(name, rememberLoad(item) { client.editable(item) }, { before, now -> client.save(before, now) }, onBack)
}

@Composable
internal fun EditContent(name: String, load: Loaded<Editable>, save: suspend (Editable, Details) -> Unit, onBack: () -> Unit) {
    when (val state = load.state) {
        is Load.Ok -> key(state.value) { EditForm(state.value, save, onBack) }
        else -> Column(Modifier.fillMaxSize().background(Aurel.bg)) {
            PageHeading(name, onBack)
            if (state is Load.Fail) ErrorBox(state.message, load.reload) else repeat(3) { Skeleton(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().height(120.dp)) }
        }
    }
}

@Composable
private fun EditForm(before: Editable, save: suspend (Editable, Details) -> Unit, onBack: () -> Unit) {
    var now by remember { mutableStateOf(before.details) }
    val window = remember { SettingsWindow() }
    val doing = rememberDoing()
    val words = timeWords()
    val locale = LocalConfiguration.current.locales[0]
    val today = remember { LocalDate.now().toEpochDay() }
    val kind = before.kind
    val person = kind == ItemKind.PERSON
    val changed = now != before.details
    val leave = {
        if (changed && !doing.busy) window.open { LeaveWindow(window::close) { window.close(); onBack() } } else onBack()
    }
    BackHandler(enabled = changed) { leave() }
    val none = stringResource(R.string.edit_empty)

    @Composable
    fun Field(title: Int, value: String?, lines: Int = 1, hint: Int? = null, keys: KeyboardType = KeyboardType.Text, shown: String? = value, fits: (String) -> Boolean = { true }, take: (String) -> Unit) {
        val label = stringResource(title)
        val help = hint?.let { stringResource(it) }
        SetRow(label, shown?.ifBlank { null }?.let(words::name) ?: none, lines = if (lines > 1) 6 else 3) {
            window.open { WordsWindow(label, value.orEmpty(), lines, help, keys, fits = fits, onDismiss = window::close) { window.close(); take(it) } }
        }
    }

    @Composable
    fun Number(title: Int, value: Int?, take: (Int?) -> Unit) =
        Field(title, value?.toString(), keys = KeyboardType.Number, fits = { it.isEmpty() || western(it).toIntOrNull()?.let { n -> n >= 0 } == true }) { take(western(it).toIntOrNull()) }

    @Composable
    fun Score(title: Int, value: Float?, most: Int, hint: Int, take: (Float?) -> Unit) =
        Field(title, value?.let { "%.1f".format(Locale.ROOT, it).removeSuffix(".0") }, hint = hint, keys = KeyboardType.Decimal, fits = { it.isEmpty() || western(it).toFloatOrNull()?.let { n -> n >= 0 && n <= most } == true }) { take(western(it).toFloatOrNull()) }

    @Composable
    fun Day(title: Int, value: Long?, take: (Long?) -> Unit) =
        Field(title, value?.let { LocalDate.ofEpochDay(it).toString() }, hint = R.string.edit_day_hint, keys = KeyboardType.Phone, shown = value?.let { day(it, locale, today) }, fits = { it.isEmpty() || dayOf(it) != null }) { take(dayOf(it)) }

    @Composable
    fun Names(title: Int, value: List<String>, take: (List<String>) -> Unit) {
        val label = stringResource(title)
        SetRow(label, value.joinToString(DOT, transform = words::name).ifEmpty { none }) { window.open { ListWindow(label, value, window::close) { window.close(); take(it) } } }
    }

    Column(Modifier.fillMaxSize().background(Aurel.bg)) {
        PageHeading(stringResource(R.string.edit_title), leave) {
            TextAction(
                stringResource(R.string.save), { doing.run(after = { ScreenCache.clear(); onBack() }) { save(before, now) } },
                height = 44.dp, solid = true, ready = changed && !doing.busy && now.name.isNotBlank(),
            )
        }
        Column(Modifier.widthIn(max = 720.dp).verticalScroll(rememberScrollState()).imePadding().padding(start = 12.dp, end = 12.dp, bottom = 32.dp + LocalFoot.current)) {
            DoingNote(doing, stringResource(R.string.edit_saving))
            SetGroup {
                Field(R.string.edit_name, now.name, fits = { it.isNotBlank() }) { now = now.copy(name = it) }
                if (!person) Field(R.string.edit_original, now.original) { now = now.copy(original = it.kept()) }
                Field(R.string.edit_sort_name, now.sortName, hint = R.string.edit_sort_name_hint) { now = now.copy(sortName = it.kept()) }
                if (kind == ItemKind.MOVIE || kind == ItemKind.SERIES) Field(R.string.edit_tagline, now.tagline) { now = now.copy(tagline = it.kept()) }
                Field(if (person) R.string.edit_life else R.string.edit_overview, now.overview, lines = 5) { now = now.copy(overview = it.kept()) }
            }
            SetGroup(stringResource(R.string.edit_when)) {
                Day(if (person) R.string.edit_born else R.string.edit_released, now.released) { now = now.copy(released = it) }
                if (person || kind == ItemKind.SERIES) Day(if (person) R.string.edit_died else R.string.edit_ended, now.ended) { now = now.copy(ended = it) }
                if (!person) Number(R.string.edit_year, now.year) { now = now.copy(year = it) }
                if (kind == ItemKind.SERIES) {
                    val label = stringResource(R.string.edit_status)
                    val states = listOf("Continuing" to R.string.edit_continuing, "Ended" to R.string.edit_over, "Unreleased" to R.string.edit_unreleased).map { it.first to stringResource(it.second) }
                    SetRow(label, states.firstOrNull { it.first == now.status }?.second ?: none) { window.pick(label, states, now.status) { now = now.copy(status = it) } }
                }
                if (kind == ItemKind.EPISODE) Number(R.string.edit_season, now.season) { now = now.copy(season = it) }
                if (kind == ItemKind.EPISODE || kind == ItemKind.SEASON) Number(if (kind == ItemKind.SEASON) R.string.edit_season else R.string.edit_episode, now.number) { now = now.copy(number = it) }
            }
            if (!person) {
                SetGroup(stringResource(R.string.edit_ratings)) {
                    Score(R.string.edit_rating, now.rating, 10, R.string.edit_rating_hint) { now = now.copy(rating = it) }
                    if (kind == ItemKind.MOVIE || kind == ItemKind.SERIES) Score(R.string.edit_critics, now.critics, 100, R.string.edit_critics_hint) { now = now.copy(critics = it) }
                    val age = stringResource(R.string.edit_age)
                    SetRow(age, now.officialRating?.let(words::name) ?: none) {
                        window.pick(age, listOf<Pair<String?, String>>(null to none) + (before.ratings + listOfNotNull(now.officialRating)).distinct().map { it to words.name(it) }, now.officialRating) { now = now.copy(officialRating = it) }
                    }
                    Field(R.string.edit_own_age, now.customRating, hint = R.string.edit_own_age_hint) { now = now.copy(customRating = it.kept()) }
                }
                SetGroup(stringResource(R.string.edit_sorting)) {
                    Names(R.string.edit_genres, now.genres) { now = now.copy(genres = it) }
                    Names(R.string.edit_tags, now.tags) { now = now.copy(tags = it) }
                    Names(R.string.edit_studios, now.studios) { now = now.copy(studios = it) }
                }
                SetGroup(stringResource(R.string.edit_people)) {
                    now.people.forEachIndexed { i, one ->
                        SetRow(words.name(one.name), one.role?.let(words::name) ?: stringResource(one.part.text)) {
                            window.open { CreditWindow(one, window::close, onRemove = { window.close(); now = now.copy(people = now.people.filterIndexed { at, _ -> at != i }) }) { window.close(); now = now.copy(people = now.people.mapIndexed { at, old -> if (at == i) it else old }) } }
                        }
                    }
                    SetRow(stringResource(R.string.edit_person_add), icon = PlayerIcons.Plus) { window.open { CreditWindow(null, window::close) { window.close(); now = now.copy(people = now.people + it) } } }
                }
            }
            if (before.sites.isNotEmpty()) SetGroup(stringResource(R.string.edit_sites), stringResource(R.string.edit_sites_note)) {
                before.sites.forEach { (site, label) ->
                    SetRow(words.name(label), now.ids[site]?.let(words::name) ?: none) {
                        window.open { WordsWindow(label, now.ids[site].orEmpty(), keys = KeyboardType.Ascii, onDismiss = window::close) { window.close(); now = now.copy(ids = if (it.isEmpty()) now.ids - site else now.ids + (site to it)) } }
                    }
                }
            }
            SetGroup(stringResource(R.string.edit_server)) {
                val language = stringResource(R.string.edit_language)
                val country = stringResource(R.string.edit_country)
                val library = stringResource(R.string.edit_as_library)
                fun named(code: String) = Locale.forLanguageTag(code).getDisplayLanguage(locale).ifBlank { code }.replaceFirstChar { it.titlecase(locale) }
                fun placed(code: String) = runCatching { Locale.Builder().setRegion(code).build().getDisplayCountry(locale) }.getOrDefault("").ifBlank { code }
                SetRow(language, now.language?.let(::named) ?: library) {
                    window.pick(language, listOf<Pair<String?, String>>(null to library) + before.languages.filter { it.first.length == 2 }.distinctBy { it.first }.map { it.first to named(it.first) }.sortedBy { it.second }, now.language) { now = now.copy(language = it) }
                }
                SetRow(country, now.country?.let(::placed) ?: library) {
                    window.pick(country, listOf<Pair<String?, String>>(null to library) + before.countries.filter { it.first.length == 2 }.distinctBy { it.first }.map { it.first to placed(it.first) }.sortedBy { it.second }, now.country) { now = now.copy(country = it) }
                }
                SetSwitch(stringResource(R.string.edit_locked), stringResource(R.string.edit_locked_hint), now.locked) { now = now.copy(locked = it) }
            }
        }
    }
    window.Show()
}

private fun String.kept() = ifEmpty { null }

/** [text] with the digits and the decimal point a program reads: a phone set to Arabic may type its own. */
internal fun western(text: String): String = text.trim().map { c -> Character.digit(c, 10).takeIf { it >= 0 }?.digitToChar() ?: if (c == ',' || c == '٫') '.' else c }.joinToString("")

/** A day written as year, month and day with anything between them. */
internal fun dayOf(text: String): Long? {
    val parts = Regex("(\\d{4})\\D*(\\d{1,2})\\D+(\\d{1,2})|(\\d{4})(\\d{2})(\\d{2})").matchEntire(western(text))?.groupValues?.drop(1)?.filter { it.isNotEmpty() }?.map { it.toInt() } ?: return null
    return runCatching { LocalDate.of(parts[0], parts[1], parts[2]).toEpochDay() }.getOrNull()
}

private val Credit.Part.text: Int
    get() = when (this) {
        Credit.Part.ACTOR -> R.string.part_actor
        Credit.Part.GUEST -> R.string.part_guest
        Credit.Part.DIRECTOR -> R.string.part_director
        Credit.Part.WRITER -> R.string.part_writer
        Credit.Part.CREATOR -> R.string.part_creator
        Credit.Part.PRODUCER -> R.string.part_producer
        Credit.Part.COMPOSER -> R.string.part_composer
        Credit.Part.OTHER -> R.string.part_other
    }

@Composable
private fun LeaveWindow(onDismiss: () -> Unit, onLeave: () -> Unit) = PlateDialog(onDismiss) {
    Confirm(stringResource(R.string.edit_leave), stringResource(R.string.edit_leave_text), null, stringResource(R.string.edit_leave_yes), ready = true, out = stringResource(R.string.edit_leave_no), onCancel = onDismiss, onConfirm = onLeave)
}

/** Someone in the title: the name, the part, and whom an actor plays. */
@Composable
private fun CreditWindow(start: Credit?, onDismiss: () -> Unit, onRemove: (() -> Unit)? = null, onDone: (Credit) -> Unit) = PlateDialog(onDismiss) {
    var name by remember { mutableStateOf(start?.name.orEmpty()) }
    var role by remember { mutableStateOf(start?.role.orEmpty()) }
    var part by remember { mutableStateOf(start?.part ?: Credit.Part.ACTOR) }
    Plate(
        stringResource(if (start == null) R.string.edit_person_add else R.string.edit_person),
        foot = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onRemove != null) TextAction(stringResource(R.string.edit_person_remove), onRemove, Modifier.weight(1f))
                TextAction(stringResource(R.string.edit_take), { onDone(Credit(name.trim(), role.trim().kept(), part)) }, Modifier.weight(1f), solid = true, ready = name.isNotBlank())
            }
        },
    ) {
        Column(Modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth().phoneInput { name = it }.tvFocus(initial = start == null, ring = false), label = { Text(stringResource(R.string.edit_name)) }, singleLine = true, shape = RoundedCornerShape(10.dp), keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Next))
            OutlinedTextField(role, { role = it }, Modifier.fillMaxWidth().phoneInput { role = it }.tvFocus(ring = false), label = { Text(stringResource(R.string.edit_role)) }, singleLine = true, shape = RoundedCornerShape(10.dp), keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Done))
        }
        GroupName(stringResource(R.string.edit_part))
        Credit.Part.entries.forEach { ChoiceRow(stringResource(it.text), it == part) { part = it } }
    }
}
