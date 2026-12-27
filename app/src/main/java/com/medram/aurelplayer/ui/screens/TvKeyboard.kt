package com.medram.aurelplayer.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.linkable
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.ui.BackStack
import com.medram.aurelplayer.ui.Route
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Only non-sensitive fields opt in. The TV never sends the contents of a field. */
@Composable
internal fun Modifier.phoneInput(enabled: Boolean = true, edit: (String) -> Unit): Modifier {
    if (!enabled || !television()) return this
    val link = LocalContext.current.app.elsewhere.link
    val current by rememberUpdatedState(edit)
    val token = remember { arrayOf("") }
    DisposableEffect(link) { onDispose { link.blur(token[0]) } }
    return onFocusChanged {
        if (it.isFocused) {
            token[0] = UUID.randomUUID().toString()
            link.focus(token[0]) { value -> current(value) }
        } else link.blur(token[0])
    }
}

@Composable
internal fun ConnectedPages(stack: BackStack, pages: @Composable () -> Unit) {
    val far = LocalContext.current.app.elsewhere
    val target by far.target.collectAsState()
    val device = if (television()) null else target
    Column(Modifier.fillMaxSize()) {
        if (device != null) {
            val remote = Route.Remote(device.id, device.name)
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp)) {
                TextButton(modifier = Modifier.weight(1f), onClick = {
                    if (stack.top != remote) stack.push(remote)
                }) {
                    Text(stringResource(R.string.tv_remote) + " · " + device.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                TextButton(onClick = {
                    if (stack.top == remote) stack.pop()
                    far.disconnect()
                }) { Text(stringResource(R.string.cast_disconnect)) }
            }
            if (device.linkable()) PhoneKeyboard(device.name)
        }
        Box(Modifier.weight(1f).then(if (device != null) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier)) { pages() }
    }
}

@Composable
private fun PhoneKeyboard(name: String) {
    val link = LocalContext.current.app.elsewhere.link
    val id by link.keyboard.collectAsState()
    var dismissed by remember { mutableStateOf("") }
    if (id.isEmpty() || dismissed == id) return
    key(id) {
        val field = id
        var text by remember { mutableStateOf("") }
        var edited by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val focus = remember { FocusRequester() }
        suspend fun transmit(): Boolean = try {
            link.write(field, text)
            failed = false
            true
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true; false }
        LaunchedEffect(text) {
            if (edited) { delay(180); transmit() }
        }
        AlertDialog(onDismissRequest = { dismissed = field },
            title = { Text(stringResource(R.string.remote_type) + " · " + name) },
            text = {
                val keyboard = LocalSoftwareKeyboardController.current
                OutlinedTextField(text, { text = it.take(4000); edited = true },
                    Modifier.fillMaxWidth().focusRequester(focus), maxLines = 5, isError = failed)
                LaunchedEffect(Unit) { focus.requestFocus(); keyboard?.show() }
            },
            confirmButton = {
                TextButton(onClick = { scope.launch { if (!edited || transmit()) dismissed = field } }) {
                    Text(stringResource(R.string.remote_send))
                }
            })
    }
}
