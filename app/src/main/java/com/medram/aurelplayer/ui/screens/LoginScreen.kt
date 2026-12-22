package com.medram.aurelplayer.ui.screens

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Addresses
import com.medram.aurelplayer.core.AurelLink
import com.medram.aurelplayer.core.JellyfinClient
import com.medram.aurelplayer.core.ServerLocator
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.theme.Aurel
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

private enum class Mode { WHO, SERVERS, ADVANCED, LINK, ACCOUNT, QUICK }

private const val LAN_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

/** Aurel Server (5.1.70+) answers this with the watch-link key of the selected profile, for Aurel Player only. */
private const val ACTION_LINK_PLAYER = "com.medram.aurelserver.action.LINK_PLAYER"

@Composable
fun LoginScreen() {
    val ctx = LocalContext.current
    val client = ctx.app.client
    val settings = ctx.app.settings
    val scope = rememberCoroutineScope()
    val people = ctx.app.accounts
    val accounts by people.all.collectAsState()
    var chosen by remember { mutableStateOf<Mode?>(null) }
    // Whoever has been here before comes in with one tap.
    val start = if (accounts.isEmpty()) Mode.SERVERS else Mode.WHO
    var entering by remember { mutableStateOf<Session?>(null) }
    val mode = chosen ?: start
    var link by remember { mutableStateOf("") }
    var server by rememberSaveable { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var code by remember { mutableStateOf<String?>(null) }
    var shown by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<ServerLocator.Found?>(null) }
    var profiles by remember { mutableStateOf<List<ServerLocator.Profile>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }
    var lanGranted by remember {
        mutableStateOf(Build.VERSION.SDK_INT < 37 || ctx.checkSelfPermission(LAN_PERMISSION) == PackageManager.PERMISSION_GRANTED)
    }
    val requestLan = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { lanGranted = it }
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
        coroutineContext.ensureActive()
        people.welcome(s)
    }

    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try { block() } catch (e: Exception) {
                if (e is CancellationException) throw e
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
        if (serverOnPhone && !autoTried && accounts.isEmpty() && settings.allowAutoLogin()) {
            autoTried = true
            runCatching { linker.launch(linkIntent) }.onFailure { error = errLocal }
        }
    }
    LaunchedEffect(refresh, lanGranted, mode == Mode.SERVERS) {
        if (mode != Mode.SERVERS || !lanGranted || Build.FINGERPRINT == "robolectric") return@LaunchedEffect
        searching = true
        found = emptyList()
        try {
            client.locator.discover().collect { item ->
                val local = Addresses.isLoopback(Addresses.host(item.origin))
                if (!(local && serverOnPhone) && found.none { it.serverId.equals(item.serverId, true) }) {
                    found = found + item
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (found.isEmpty()) error = errServer
        } finally { searching = false }
    }

    fun select(item: ServerLocator.Found) {
        user = ""
        password = ""
        error = null
        profiles = emptyList()
        selected = item
        chosen = Mode.ACCOUNT
    }

    LaunchedEffect(selected) {
        selected?.let { profiles = client.locator.profiles(it) }
    }

    // Entering Quick Connect creates one request at the chosen address. Leaving cancels polling.
    LaunchedEffect(mode, selected) {
        if (mode != Mode.QUICK) return@LaunchedEffect
        val item = selected ?: return@LaunchedEffect
        try {
            val srv = client.probe(item.base)
            if (!srv.serverId.equals(item.serverId, true)) throw java.io.IOException("Server changed")
            if (!client.quickConnectEnabled(srv)) {
                chosen = Mode.ACCOUNT
                error = errQuick
                return@LaunchedEffect
            }
            val (digits, secret) = client.quickConnectStart()
            require(digits.matches(Regex("[0-9]{6}")) && srv.serverId.matches(Regex("[A-Za-z0-9_-]{1,128}")))
            code = digits
            // The owner's phone says so itself where Aurel Server can; without that the number still works.
            launch { shown = ctx.app.aurel.announce(item, digits) }
            val approved = kotlinx.coroutines.withTimeoutOrNull(120_000L) {
                while (!client.quickConnectDone(secret)) delay(2000)
                true
            }
            if (approved == true) finish(client.quickConnectLogin(srv, secret))
            else {
                chosen = Mode.ACCOUNT
                error = ctx.getString(R.string.pair_timeout)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            chosen = Mode.ACCOUNT
            error = errServer
        } finally {
            code = null
            shown = false
        }
    }

    fun back() {
        if (busy) return
        error = null
        password = ""
        chosen = when (mode) {
            Mode.QUICK -> Mode.ACCOUNT
            Mode.LINK -> Mode.ADVANCED
            Mode.SERVERS -> Mode.WHO
            else -> { selected = null; Mode.SERVERS }
        }
    }
    val signedIn = client.session != null
    BackHandler(enabled = mode != start || signedIn) { if (mode != start) back() else if (entering == null) people.choosing.value = false }

    if (mode == Mode.WHO) {
        val errExpired = stringResource(R.string.who_expired)
        WhoContent(
            accounts, entering, error,
            onPick = { account ->
                error = null
                entering = account
                scope.launch {
                    val answer = people.enter(account)
                    if (answer == JellyfinClient.Welcome.REFUSED) {
                        if (account.isAurelLink) error = errGone else run {
                            select(client.probe(account.serverUrl))
                            user = account.userName
                            error = errExpired
                        }
                    }
                    entering = null
                }
            },
            // Signing in talks to another server with the same line, so the account in use steps back first.
            onAdd = { error = null; scope.launch { if (client.session != null) people.leave(); chosen = Mode.SERVERS } },
            onRemove = { scope.launch { people.remove(it) } },
        )
        return
    }

    val tv = television()
    Row(Modifier.fillMaxSize().safeDrawingPadding().imePadding(),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (tv) {
            Column(Modifier.weight(1f).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Box(Modifier.size(88.dp).background(Aurel.accent, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(AurelIcons.Play, null, tint = Aurel.accentInk, modifier = Modifier.size(50.dp))
                }
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
                Text(selected?.name ?: stringResource(R.string.login_choose_server), color = Aurel.muted, textAlign = TextAlign.Center)
            }
        }
        androidx.compose.runtime.key(mode) {
            Column(
                Modifier.widthIn(max = if (tv) 540.dp else 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (mode == Mode.SERVERS && start == Mode.WHO) {
                    TextButton(modifier = Modifier.align(Alignment.Start).tvFocus(), onClick = ::back, enabled = !busy) { Text(stringResource(R.string.back)) }
                }
                if (mode == Mode.SERVERS && !tv) {
                    Box(Modifier.size(62.dp).clip(CircleShape).background(Aurel.accent), contentAlignment = Alignment.Center) {
                        Icon(AurelIcons.Play, null, tint = Aurel.accentInk, modifier = Modifier.size(34.dp))
                    }
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
                    Text(stringResource(R.string.login_choose_server), color = Aurel.muted, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(4.dp))
                } else if (mode != Mode.SERVERS) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(modifier = Modifier.tvFocus(), onClick = ::back, enabled = !busy) { Text(stringResource(R.string.back)) }
                        Text(stringResource(when (mode) {
                            Mode.QUICK -> R.string.login_tab_quick
                            Mode.LINK -> R.string.login_tab_link
                            Mode.ADVANCED -> R.string.login_advanced
                            else -> R.string.login_sign_in
                        }), style = MaterialTheme.typography.titleLarge)
                    }
                }

                when (mode) {
                    Mode.SERVERS -> {
                        if (serverOnPhone) {
                            ConnectionCard("Aurel Server", stringResource(R.string.login_found_here), AurelIcons.Home, enabled = !busy) {
                                error = null
                                runCatching { linker.launch(linkIntent) }.onFailure { error = errLocal }
                            }
                            if (busy) CircularProgressIndicator(Modifier.size(24.dp))
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.login_nearby), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                            if (searching) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Aurel.accent)
                            else if (lanGranted) TextButton(modifier = Modifier.tvFocus(), onClick = { error = null; refresh++ }) {
                                Text(stringResource(R.string.login_refresh))
                            }
                        }
                        found.forEach { item ->
                            ConnectionCard(item.name.ifBlank { "Jellyfin" }, item.origin.substringAfter("://"),
                                AurelIcons.Library, online = true, enabled = !busy) { select(item) }
                        }
                        if (!lanGranted) {
                            PrimaryButton(stringResource(R.string.login_allow_lan), false) { requestLan.launch(LAN_PERMISSION) }
                        } else if (found.isEmpty()) {
                            Text(stringResource(if (searching) R.string.login_searching else R.string.login_no_servers),
                                color = Aurel.muted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                        }
                        TextButton(modifier = Modifier.tvFocus(), onClick = { chosen = Mode.ADVANCED; error = null }, enabled = !busy) {
                            Icon(AurelIcons.Tune, null, Modifier.size(18.dp))
                            Text(stringResource(R.string.login_advanced), Modifier.padding(horizontal = 8.dp))
                        }
                    }
                    Mode.ADVANCED -> {
                        OutlinedTextField(server, { server = it; error = null },
                            label = { Text(stringResource(R.string.login_server)) },
                            placeholder = { Text("192.168.1.10:8096") },
                            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier.fillMaxWidth())
                        PrimaryButton(stringResource(R.string.login_connect), busy, server.isNotBlank()) {
                            run { select(client.probe(server)) }
                        }
                        TextButton(modifier = Modifier.tvFocus(), onClick = { error = null; chosen = Mode.LINK }, enabled = !busy) {
                            Text(stringResource(R.string.login_tab_link))
                        }
                    }
                    Mode.LINK -> {
                        Text(stringResource(R.string.login_link_help), color = Aurel.muted)
                        OutlinedTextField(link, { link = it; error = null },
                            label = { Text(stringResource(R.string.login_link)) }, singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                            modifier = Modifier.fillMaxWidth())
                        PrimaryButton(stringResource(R.string.login_connect), busy, link.isNotBlank()) {
                            run {
                                if (!AurelLink.isAurelLink(link)) throw IllegalArgumentException(errLink)
                                finish(client.linkLogin(link))
                            }
                        }
                    }
                    Mode.ACCOUNT -> selected?.let { item ->
                        ConnectionCard(item.name.ifBlank { "Jellyfin" }, item.base.substringAfter("://"),
                            AurelIcons.Library, online = true, enabled = !busy, onClick = ::back)
                        if (profiles.isNotEmpty()) ProfileRow(profiles, user) {
                            if (!busy) { user = it; password = ""; error = null }
                        }
                        OutlinedTextField(user, { user = it; password = ""; error = null },
                            label = { Text(stringResource(R.string.login_user)) }, enabled = !busy,
                            singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(password, { password = it; error = null }, enabled = !busy,
                            label = { Text(stringResource(R.string.login_password)) }, singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                            modifier = Modifier.fillMaxWidth())
                        PrimaryButton(stringResource(R.string.login_sign_in), busy, user.isNotBlank()) {
                            run { finish(client.login(item.base, user.trim(), password, item.serverId)) }
                        }
                        OutlinedButton(onClick = { password = ""; error = null; chosen = Mode.QUICK },
                            enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).tvFocus()) {
                            Text(stringResource(R.string.login_quick_start), textAlign = TextAlign.Center)
                        }
                    }
                    Mode.QUICK -> {
                        Text(selected?.name.orEmpty(), color = Aurel.muted)
                        val digits = code
                        if (digits == null) CircularProgressIndicator(color = Aurel.accent)
                        else PairingPanel(digits, selected!!.serverId, shown)
                        TextButton(modifier = Modifier.tvFocus(), onClick = ::back) { Text(stringResource(R.string.cancel)) }
                    }
                }
                error?.let { Text(it, color = Aurel.danger, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center) }
            }
        }
    }
}

@Composable
private fun PrimaryButton(text: String, busy: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled && !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).tvFocus()) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary) else Text(text)
    }
}
