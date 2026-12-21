package com.medram.aurelplayer.ui.screens

import android.app.Activity
import androidx.compose.ui.graphics.asImageBitmap
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.AurelLink
import com.medram.aurelplayer.core.Addresses
import com.medram.aurelplayer.core.ServerLocator
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.ui.theme.Aurel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Mode { LINK, ACCOUNT, QUICK }

/** Aurel Server (5.1.70+) answers this with the watch-link key of its main user, for Aurel Player only. */
private const val ACTION_LINK_PLAYER = "com.medram.aurelserver.action.LINK_PLAYER"

@Composable
fun LoginScreen() {
    val ctx = LocalContext.current
    val client = ctx.app.client
    val settings = ctx.app.settings
    val scope = rememberCoroutineScope()
    var mode by rememberSaveable { mutableStateOf(Mode.LINK) }
    var link by rememberSaveable { mutableStateOf("") }
    var server by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var code by remember { mutableStateOf<String?>(null) }
    var quickJob by remember { mutableStateOf<Job?>(null) }
    val errLink = stringResource(R.string.login_error_link)
    val errServer = stringResource(R.string.login_error_server)
    val errAuth = stringResource(R.string.login_error_auth)
    val errQuick = stringResource(R.string.login_error_quick)
    val errGone = stringResource(R.string.login_error_link_gone)
    val errDown = stringResource(R.string.login_error_server_down)
    val errLocal = stringResource(R.string.login_error_local)
    val linkIntent = remember { Intent(ACTION_LINK_PLAYER).setPackage(AurelLink.SERVER_PACKAGE) }
    val serverOnPhone = remember { runCatching { ctx.packageManager.resolveActivity(linkIntent, 0) != null }.getOrDefault(false) }
    var autoTried by rememberSaveable { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<ServerLocator.Found>>(emptyList()) }

    suspend fun finish(s: Session) {
        client.use(s)
        settings.saveSession(s)
    }

    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try { block() } catch (e: Exception) {
                error = when {
                    e is IllegalArgumentException -> e.message
                    e.message?.contains("401") == true -> errAuth
                    e.message == "Watch link HTTP 404" || (e.message?.contains("404") == true && mode == Mode.LINK) -> errGone
                    e.message?.contains("503") == true -> errDown
                    else -> errServer
                }
            } finally { busy = false }
        }
    }

    // Aurel Server on this phone: it hands over its watch link and the player signs in through 127.0.0.1, which keeps
    // working without Wi-Fi or internet and whatever the phone's address becomes.
    val linker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val key = r.data?.getStringExtra("key")
        if (r.resultCode == Activity.RESULT_OK && key != null) {
            val port = r.data?.getIntExtra("port", AurelLink.GATEWAY_PORT) ?: AurelLink.GATEWAY_PORT
            val id = r.data?.getStringExtra("serverId").orEmpty()
            if (port in 1..65535) run { finish(client.linkLogin(AurelLink.local(key, port), id)) }
            else error = errLocal
        } else if (r.data?.getStringExtra("error") != null) {
            error = if (r.data?.getStringExtra("error") == "down") errDown else errLocal
        }
    }
    LaunchedEffect(Unit) {
        if (serverOnPhone && !autoTried && settings.allowAutoLogin()) {
            autoTried = true
            runCatching { linker.launch(linkIntent) }.onFailure { error = errLocal }
        }
    }
    LaunchedEffect(Unit) {
        if (Build.FINGERPRINT != "robolectric") found = runCatching { client.locator.discover() }.getOrDefault(emptyList())
        found.firstOrNull()?.let { if (server.isBlank()) server = it.origin }
    }

    Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 460.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(64.dp).clip(CircleShape).background(Aurel.accent), contentAlignment = Alignment.Center) {
                Icon(AurelIcons.Play, null, tint = Aurel.accentInk, modifier = Modifier.size(34.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
            Text(
                stringResource(R.string.login_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp, bottom = 24.dp),
            )
            if (serverOnPhone) {
                PrimaryButton(stringResource(R.string.login_this_phone), busy) { runCatching { linker.launch(linkIntent) }.onFailure { error = errLocal } }
                Spacer(Modifier.height(20.dp))
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Mode.entries.forEachIndexed { i, m ->
                    SegmentedButton(
                        selected = mode == m,
                        onClick = { if (!busy && mode != m) { quickJob?.cancel(); code = null; mode = m; error = null } },
                        shape = SegmentedButtonDefaults.itemShape(i, Mode.entries.size),
                        label = { Text(stringResource(when (m) { Mode.LINK -> R.string.login_tab_link; Mode.ACCOUNT -> R.string.login_tab_account; Mode.QUICK -> R.string.login_tab_quick }), maxLines = 1, fontSize = 13.sp) },
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            when (mode) {
                Mode.LINK -> {
                    Text(stringResource(R.string.login_link_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = link, onValueChange = { link = it },
                        label = { Text(stringResource(R.string.login_link)) },
                        placeholder = { Text("http://192.168.1.10:8097/k/…") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton(stringResource(R.string.login_connect), busy) {
                        run {
                            if (!AurelLink.isAurelLink(link)) throw IllegalArgumentException(errLink)
                            finish(client.linkLogin(link))
                        }
                    }
                }
                Mode.ACCOUNT -> {
                    FoundServers(found) { server = it }
                    ServerField(server) { server = it }
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(user, { user = it }, label = { Text(stringResource(R.string.login_user)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        password, { password = it }, label = { Text(stringResource(R.string.login_password)) }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton(stringResource(R.string.login_sign_in), busy) { run { finish(client.login(server, user, password)) } }
                }
                Mode.QUICK -> {
                    FoundServers(found) { server = it }
                    ServerField(server) { server = it }
                    Spacer(Modifier.height(16.dp))
                    code?.let {
                        val qr = remember(it) {
                            val matrix = com.google.zxing.qrcode.QRCodeWriter().encode(
                                "aurel://pair/$it", com.google.zxing.BarcodeFormat.QR_CODE, 480, 480)
                            val pixels = IntArray(480 * 480) { i ->
                                if (matrix[i % 480, i / 480]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
                            }
                            android.graphics.Bitmap.createBitmap(pixels, 480, 480, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
                        }
                        androidx.compose.foundation.Image(qr, null, Modifier.size(184.dp))
                        Text(stringResource(R.string.scan_pair), textAlign = TextAlign.Center)
                        Text(stringResource(R.string.login_quick_code), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                        Text(it, style = MaterialTheme.typography.displaySmall, color = Aurel.accent, modifier = Modifier.padding(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(stringResource(R.string.login_quick_waiting), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { quickJob?.cancel(); code = null }) { Text(stringResource(R.string.cancel)) }
                    } ?: PrimaryButton(stringResource(R.string.login_quick_start), busy) {
                        run {
                            val srv = client.probe(server)
                            if (!client.quickConnectEnabled(srv)) throw IllegalArgumentException(errQuick)
                            val (c, secret) = client.quickConnectStart()
                            code = c
                            quickJob = scope.launch {
                                try {
                                    val approved = kotlinx.coroutines.withTimeoutOrNull(120_000L) {
                                        while (!client.quickConnectDone(secret)) delay(2000)
                                        true
                                    }
                                    if (approved == null) {
                                        error = ctx.getString(R.string.pair_timeout)
                                        return@launch
                                    }
                                    finish(client.quickConnectLogin(srv, secret))
                                } catch (e: Exception) {
                                    if (e !is kotlinx.coroutines.CancellationException) error = errServer
                                } finally { if (code == c) code = null }
                            }
                        }
                    }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp)) }
        }
    }
}

/** Aurel servers found on this phone and its network: a tap fills the address. */
@Composable
private fun FoundServers(found: List<ServerLocator.Found>, onPick: (String) -> Unit) {
    if (found.isEmpty()) return
    Text(stringResource(R.string.login_found), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth())
    found.forEach { f ->
        val host = Addresses.host(f.origin)
        val where = if (Addresses.isLoopback(host)) stringResource(R.string.login_found_here) else host
        TextButton(onClick = { onPick(f.origin) }, modifier = Modifier.fillMaxWidth()) {
            Text(f.name.ifBlank { "Aurel Server" } + " · " + where, maxLines = 1, modifier = Modifier.fillMaxWidth())
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun ServerField(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange,
        label = { Text(stringResource(R.string.login_server)) },
        placeholder = { Text("192.168.1.10:8096") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun PrimaryButton(text: String, busy: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary) else Text(text)
    }
}
