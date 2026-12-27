package com.medram.aurelplayer.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.looks.Entry
import com.medram.aurelplayer.ui.looks.Plate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.looks.TextAction
import com.medram.aurelplayer.ui.looks.attempt
import com.medram.aurelplayer.ui.theme.Aurel
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A file of this device that was picked to be sent to the server. */
internal class Picked(val name: String, val type: String, val bytes: ByteArray) {
    val ending: String get() = name.substringAfterLast('.', "").lowercase()
}

/** Opens Android's own file window for one of [types]; null where there is none, as on most televisions. What is larger than [most] is not read. */
@Composable
internal fun rememberPicker(vararg types: String, most: Long, onTooLarge: () -> Unit, onPicked: (Picked) -> Unit): (() -> Unit)? {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val picked by rememberUpdatedState(onPicked)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val file = withContext(Dispatchers.IO) { runCatching { ctx.read(uri, most) }.getOrNull() }
            if (file == null) onTooLarge() else picked(file)
        }
    }
    if (television()) return null
    return { try { launcher.launch(arrayOf(*types)) } catch (_: ActivityNotFoundException) { } }
}

private fun Context.read(uri: Uri, most: Long): Picked? {
    val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()
    val bytes = contentResolver.openInputStream(uri)?.use { from ->
        val out = ByteArrayOutputStream()
        val part = ByteArray(64 * 1024)
        while (true) {
            val n = from.read(part)
            if (n < 0) break
            out.write(part, 0, n)
            if (out.size() > most) return null
        }
        out.toByteArray()
    } ?: return null
    return Picked(name, contentResolver.getType(uri).orEmpty(), bytes)
}

/** Asks for some words, which may be none at all. [fits] says whether what was typed can be kept, [hint] how it is written. */
@Composable
internal fun WordsWindow(
    title: String, start: String, lines: Int = 1, hint: String? = null, keys: KeyboardType = KeyboardType.Text, secret: Boolean = false, fits: (String) -> Boolean = { true },
    confirm: String = stringResource(R.string.edit_take), onDismiss: () -> Unit, onDone: (String) -> Unit,
) = PlateDialog(onDismiss) {
    var text by remember { mutableStateOf(start) }
    val done = { if (fits(text.trim())) onDone(text.trim()) }
    Plate(title, hint, foot = { TextAction(confirm, done, Modifier.fillMaxWidth(), solid = true, ready = fits(text.trim())) }) {
        OutlinedTextField(
            text, { text = it }, Modifier.fillMaxWidth().phoneInput(!secret && keys == KeyboardType.Text) { text = it }.padding(horizontal = 14.dp).tvFocus(initial = true, ring = false).semantics { contentDescription = title },
            singleLine = lines == 1, minLines = lines, maxLines = lines.coerceAtLeast(1) * 2, shape = RoundedCornerShape(10.dp),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(if (keys == KeyboardType.Text) KeyboardCapitalization.Sentences else KeyboardCapitalization.None, keyboardType = keys, imeAction = if (lines == 1) ImeAction.Done else ImeAction.Default),
            keyboardActions = KeyboardActions { done() },
        )
    }
}

/** Takes entries off a list and adds new ones. */
@Composable
internal fun ListWindow(title: String, start: List<String>, onDismiss: () -> Unit, onDone: (List<String>) -> Unit) = PlateDialog(onDismiss) {
    var list by remember { mutableStateOf(start) }
    var text by remember { mutableStateOf("") }
    fun add() {
        val new = text.split(',', '،').map { it.trim() }.filter { it.isNotEmpty() && it !in list }
        list = list + new
        text = ""
    }
    // A name that was typed and not added yet is meant as well.
    Plate(title, foot = { TextAction(stringResource(R.string.edit_take), { add(); onDone(list) }, Modifier.fillMaxWidth(), solid = true) }) {
        OutlinedTextField(
            text, { text = it }, Modifier.fillMaxWidth().phoneInput { text = it }.padding(horizontal = 14.dp).tvFocus(initial = true, ring = false), label = { Text(stringResource(R.string.edit_add)) }, singleLine = true, shape = RoundedCornerShape(10.dp),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { add() },
        )
        list.forEach { entry -> Entry(entry, PlayerIcons.Close) { list = list - entry } }
    }
}

/** A quiet line of words on a page. */
@Composable
internal fun Note(text: String, danger: Boolean = false) =
    Text(text, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 23.sp), color = if (danger) Aurel.danger else Aurel.muted)

/** One thing a page about the server does at a time: whether it is at it, and what came of it. */
@Stable
internal class Doing(private val scope: CoroutineScope, private val refused: String) {
    var busy by mutableStateOf(false)
        private set
    var note by mutableStateOf<String?>(null)
    var failed by mutableStateOf(false)
        private set

    /** Runs [work] unless something runs already. [after] follows only when it went well. */
    fun run(said: String? = null, after: () -> Unit = {}, work: suspend () -> Unit) {
        if (busy) return
        busy = true
        note = null
        scope.launch {
            failed = !attempt(work)
            busy = false
            note = if (failed) refused else said
            if (!failed) after()
        }
    }
}

@Composable
internal fun rememberDoing(): Doing {
    val scope = rememberCoroutineScope()
    val refused = stringResource(R.string.menu_failed)
    return remember { Doing(scope, refused) }
}

/** What [doing] is at, where its page says so. */
@Composable
internal fun DoingNote(doing: Doing, busy: String = stringResource(R.string.manage_busy)) {
    if (doing.busy) Note(busy) else doing.note?.let { Note(it, danger = doing.failed) }
}
