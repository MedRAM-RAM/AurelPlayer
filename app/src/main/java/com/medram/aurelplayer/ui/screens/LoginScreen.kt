package com.medram.aurelplayer.ui.screens

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.requiredSize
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.medram.aurelplayer.core.Addresses
import com.medram.aurelplayer.ServerHere
import com.medram.aurelplayer.core.AurelLink
import com.medram.aurelplayer.core.Host
import com.medram.aurelplayer.core.Language
import com.medram.aurelplayer.core.Refusal
import com.medram.aurelplayer.core.Refused
import com.medram.aurelplayer.core.JellyfinClient
import com.medram.aurelplayer.core.ServerLocator
import com.medram.aurelplayer.core.Session
import com.medram.aurelplayer.core.Yts
import com.medram.aurelplayer.player.AurelIcons
import com.medram.aurelplayer.player.television
import com.medram.aurelplayer.player.tvFocus
import com.medram.aurelplayer.ui.looks.timeWords
import com.medram.aurelplayer.ui.theme.Aurel
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

private enum class Mode { WHO, SERVERS, ADVANCED, LINK, ACCOUNT, QUICK, PERSON }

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
    val errGoneYts = stringResource(R.string.login_error_link_gone_app, "YtsTor")
    val errDown = stringResource(R.string.login_error_server_down)
    val errLocal = stringResource(R.string.login_error_local)
    val linkIntent = remember { Intent(ACTION_LINK_PLAYER).setPackage(AurelLink.SERVER_PACKAGE) }
    var autoTried by rememberSaveable { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<ServerLocator.Found>>(emptyList()) }

    val here = ctx.app.here
    val hosts = remember { here.servers }
    /** An older Aurel Server, which answers with a page of its own. */
    val oldAurel = remember {
        ServerHere.Server.AUREL !in hosts && runCatching { ctx.packageManager.resolveActivity(linkIntent, 0) != null }.getOrDefault(false)
    }
    val joiningHere by people.joiningHere.collectAsState()
    /** The server on this device that sent its owner here. */
    var wantedHost by remember { mutableStateOf<ServerHere.Server?>(null) }
    var residents by remember { mutableStateOf<List<ServerHere.Person>>(emptyList()) }
    var troubles by remember { mutableStateOf<Map<ServerHere.Server, ServerHere.Why>>(emptyMap()) }
    var starting by remember { mutableStateOf<Set<ServerHere.Server>>(emptySet()) }
    var askHere by remember { mutableStateOf(0) }
    /** Signed in with an account that may be somebody else's, and not asked yet who will watch with it. */
    var joining by remember { mutableStateOf<Session?>(null) }
    var newName by remember { mutableStateOf("") }

    /** [shared]: the account may be somebody else's, whose history would fill up with what is watched here. */
    suspend fun finish(s: Session, shared: Boolean = false) {
        coroutineContext.ensureActive()
        if (shared) {
            client.use(s)
            runCatching { ctx.app.aurel.look() }
            coroutineContext.ensureActive()
            val host = ctx.app.aurel.host.value as? Host.Aurel
            if (host != null && host.people && !host.guest) {
                joining = s
                chosen = Mode.PERSON
                return
            }
        }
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
                    e is ServerHere.Refused -> ctx.getString(e.why.text(e.server), e.server.title)
                    e is Refused -> ctx.getString(e.why.personText)
                    e.message?.contains("401") == true -> errAuth
                    e.message == "Watch link HTTP 404" || (e.message?.contains("404") == true && mode == Mode.LINK) ->
                        if (Yts.isLink(link) || Yts.isLink(server)) errGoneYts else errGone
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
    fun enterHere(person: ServerHere.Person) = run {
        try {
            if (client.session != null) people.leave()
            finish(here.enter(person) { starting += person.server })
        } finally { starting -= person.server }
    }
    fun openApp(server: ServerHere.Server) {
        runCatching { ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage(server.pkg)!!) }.onFailure { error = errServer }
    }

    LaunchedEffect(joiningHere) {
        val server = joiningHere ?: return@LaunchedEffect
        error = null
        wantedHost = server
        chosen = Mode.SERVERS
        askHere++
        people.joiningHere.value = null
    }
    LaunchedEffect(mode == Mode.SERVERS, askHere) {
        if (mode != Mode.SERVERS) return@LaunchedEffect
        val wanted = wantedHost
        val alone = wanted == null && !autoTried && accounts.isEmpty() && settings.allowAutoLogin()
        if (oldAurel && (wanted == ServerHere.Server.AUREL || alone && hosts.isEmpty())) {
            wantedHost = null
            autoTried = true
            runCatching { linker.launch(linkIntent) }.onFailure { error = errLocal }
        }
        coroutineScope {
            hosts.forEach { host ->
                launch {
                    try {
                        val there = here.people(host) { starting += host }
                        residents = (residents.filter { it.server != host } + there).sortedBy { it.server }
                        troubles -= host
                    } catch (e: ServerHere.Refused) {
                        residents = residents.filter { it.server != host }
                        troubles += host to e.why
                    } finally { starting -= host }
                    if (host == wanted) {
                        wantedHost = null
                        autoTried = true
                        // Where several people live, one of them has to say so.
                        residents.filter { it.server == host }.singleOrNull()?.let(::enterHere)
                    }
                }
            }
        }
        if (alone && hosts.isNotEmpty()) {
            autoTried = true
            if (!oldAurel && troubles.isEmpty()) residents.singleOrNull()?.let(::enterHere)
        }
    }
    // Back from the server app, where whatever was wrong may be put right.
    LifecycleEventEffect(Lifecycle.Event.ON_START) { if (troubles.isNotEmpty()) askHere++ }
    LaunchedEffect(refresh, lanGranted, mode == Mode.SERVERS) {
        if (mode != Mode.SERVERS || !lanGranted || Build.FINGERPRINT == "robolectric") return@LaunchedEffect
        searching = true
        found = emptyList()
        try {
            client.locator.discover().collect { item ->
                if (found.none { it.serverId.equals(item.serverId, true) }) {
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
        // The owner of a YtsTor lets a player in with one tap; a name and password are one step back.
        chosen = if (Yts.isRoot(item.base)) Mode.QUICK else Mode.ACCOUNT
    }

    /** Takes a sign-in link, with or without http://. The address field takes the address of a server too. */
    suspend fun connect(typed: String) {
        val address = typed.trim().let { if ("://" in it) it else "http://$it" }
        when {
            AurelLink.isAurelLink(address) -> finish(client.linkLogin(address), shared = true)
            mode == Mode.LINK || "/k/" in address -> throw IllegalArgumentException(errLink)
            else -> select(client.probe(address))
        }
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
            // 404: the owner said no, or the number is too old.
            error = if (Yts.isRoot(item.base) && e.message?.contains("404") == true) ctx.getString(R.string.pair_refused) else errServer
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
            Mode.PERSON -> {
                joining?.let { s -> scope.launch { client.end(s) } }
                joining = null
                client.use(null)
                Mode.SERVERS
            }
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
                        if (account.isAurelLink) error = if (Yts.isLink(account.serverUrl)) errGoneYts else errGone else run {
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
                House(96.dp)
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
                Text(selected?.name ?: stringResource(R.string.login_choose_server), color = Aurel.muted, textAlign = TextAlign.Center)
            }
        }
        androidx.compose.runtime.key(mode) {
            Column(
                Modifier.widthIn(max = if (tv) 540.dp else 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = com.medram.aurelplayer.ui.LocalFoot.current).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (mode == Mode.SERVERS && start == Mode.WHO) {
                    TextButton(modifier = Modifier.align(Alignment.Start).tvFocus(), onClick = ::back, enabled = !busy) { Text(stringResource(R.string.back)) }
                }
                if (mode == Mode.SERVERS && !tv) {
                    House(68.dp)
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
                            Mode.PERSON -> R.string.person_title
                            else -> R.string.login_sign_in
                        }), style = MaterialTheme.typography.titleLarge)
                    }
                }

                when (mode) {
                    Mode.SERVERS -> {
                        residents.forEach { person ->
                            ConnectionCard(person.name, stringResource(R.string.here_detail, person.server.title), AurelIcons.Home,
                                online = person.server !in starting, enabled = !busy) { enterHere(person) }
                        }
                        troubles.forEach { (host, why) ->
                            ConnectionCard(host.title, stringResource(why.text(host), host.title), AurelIcons.Home, enabled = !busy) { openApp(host) }
                        }
                        if (oldAurel) ConnectionCard("Aurel Server", stringResource(R.string.login_found_here), AurelIcons.Home, enabled = !busy) {
                            error = null
                            runCatching { linker.launch(linkIntent) }.onFailure { error = errLocal }
                        }
                        if (busy || starting.isNotEmpty()) {
                            CircularProgressIndicator(Modifier.size(24.dp))
                            if (starting.isNotEmpty()) Text(stringResource(R.string.here_starting), color = Aurel.muted, textAlign = TextAlign.Center)
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.login_nearby), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                            if (searching) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Aurel.accent)
                            else if (lanGranted) TextButton(modifier = Modifier.tvFocus(), onClick = { error = null; refresh++; askHere++ }) {
                                Text(stringResource(R.string.login_refresh))
                            }
                        }
                        // The server on this device is already above, by the people who live there.
                        val nearby = found.filterNot { item ->
                            val app = if (Yts.isRoot(item.base)) ServerHere.Server.YTSTOR else ServerHere.Server.AUREL
                            Addresses.isLoopback(Addresses.host(item.origin)) &&
                                (residents.any { it.server == app } || app == ServerHere.Server.AUREL && (oldAurel || app in hosts))
                        }
                        nearby.forEach { item ->
                            val yts = Yts.isRoot(item.base)
                            val where = item.origin.substringAfter("://")
                            ConnectionCard(item.name.ifBlank { if (yts) "YtsTor" else "Jellyfin" }, if (yts) "YtsTor · $where" else where,
                                AurelIcons.Library, online = true, enabled = !busy) { select(item) }
                        }
                        if (!lanGranted) {
                            PrimaryButton(stringResource(R.string.login_allow_lan), false) { requestLan.launch(LAN_PERMISSION) }
                        } else if (nearby.isEmpty()) {
                            Text(stringResource(if (searching) R.string.login_searching else R.string.login_no_servers),
                                color = Aurel.muted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                        }
                        TextButton(modifier = Modifier.tvFocus(), onClick = { chosen = Mode.ADVANCED; error = null }, enabled = !busy) {
                            Icon(AurelIcons.Tune, null, Modifier.size(18.dp))
                            Text(stringResource(R.string.login_advanced), Modifier.padding(horizontal = 8.dp))
                        }
                        LoginOptions()
                    }
                    Mode.PERSON -> joining?.let { s ->
                        val words = timeWords()
                        Text(stringResource(R.string.person_text, words.name(s.userName)), color = Aurel.muted, textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth())
                        ConnectionCard(s.userName, stringResource(R.string.person_same), AurelIcons.Home, enabled = !busy) { run { finish(s) } }
                        Text(stringResource(R.string.person_other), Modifier.fillMaxWidth().padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(newName, { newName = it.take(32); error = null }, enabled = !busy, singleLine = true,
                            label = { Text(stringResource(R.string.person_name)) }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), modifier = Modifier.fillMaxWidth())
                        PrimaryButton(stringResource(R.string.person_start), busy, newName.isNotBlank()) { run { people.goOnAs(newName.trim()) } }
                    }
                    Mode.ADVANCED -> {
                        OutlinedTextField(server, { server = it; error = null },
                            label = { Text(stringResource(R.string.login_server)) },
                            placeholder = { Text("192.168.1.10:8096") },
                            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier.fillMaxWidth())
                        PrimaryButton(stringResource(R.string.login_connect), busy, server.isNotBlank()) {
                            run { connect(server) }
                        }
                        TextButton(modifier = Modifier.tvFocus(), onClick = { error = null; chosen = Mode.LINK }, enabled = !busy) {
                            Text(stringResource(R.string.login_tab_link))
                        }
                    }
                    Mode.LINK -> {
                        Text(stringResource(R.string.login_link_help), color = Aurel.muted)
                        Text(stringResource(R.string.login_link_help_app, "YtsTor"), color = Aurel.muted, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(link, { link = it; error = null },
                            label = { Text(stringResource(R.string.login_link)) }, singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                            modifier = Modifier.fillMaxWidth())
                        PrimaryButton(stringResource(R.string.login_connect), busy, link.isNotBlank()) {
                            run { connect(link) }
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
                            run { finish(client.login(item.base, user.trim(), password, item.serverId), shared = true) }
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
                        else PairingPanel(digits, selected!!.serverId, shown, "YtsTor".takeIf { Yts.isRoot(selected!!.base) })
                        TextButton(modifier = Modifier.tvFocus(), onClick = ::back) { Text(stringResource(R.string.cancel)) }
                    }
                }
                error?.let { Text(it, color = Aurel.danger, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center) }
            }
        }
    }
}

private fun ServerHere.Why.text(server: ServerHere.Server): Int =
    when (this) {
        ServerHere.Why.OFF -> if (server == ServerHere.Server.AUREL) R.string.here_off else R.string.here_off_app
        ServerHere.Why.GATEWAY -> R.string.here_gateway
        ServerHere.Why.NO_USER -> R.string.here_no_user
        ServerHere.Why.CALLER -> R.string.here_caller
        ServerHere.Why.SLOW -> R.string.here_slow
        ServerHere.Why.FAILED -> if (server == ServerHere.Server.AUREL) R.string.login_error_local else R.string.here_off_app
    }

/** Why nobody new could be added. */
internal val Refusal.personText: Int
    get() = when (this) {
        Refusal.NOT_ALLOWED -> R.string.person_not_allowed
        Refusal.TOO_MANY -> R.string.person_too_many
        Refusal.BAD_NAME -> R.string.person_bad_name
        else -> R.string.person_failed
    }

/** The house of the launcher icon, [size] wide. A launcher asks for a lot of empty space around it, which is not wanted here. */
@Composable
private fun House(size: Dp) = Box(Modifier.size(size), contentAlignment = Alignment.Center) {
    Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(size * 108 / 48))
}

@Composable
private fun LoginOptions() {
    val ctx = LocalContext.current
    val window = remember { SettingsWindow() }
    val title = stringResource(R.string.set_app_language)
    val choices = Language.choices(stringResource(R.string.language_device))
    val current = Language.of(ctx)
    TextButton(modifier = Modifier.tvFocus(), onClick = {
        window.pick(title, choices, current) { tag ->
            if (tag != current) {
                Language.choose(ctx, tag)
                (ctx as? Activity)?.recreate()
            }
        }
    }) {
        Icon(LibraryIcons.Globe, null, Modifier.size(18.dp))
        Text(title, Modifier.padding(horizontal = 8.dp))
    }
    window.Show()
}

@Composable
private fun PrimaryButton(text: String, busy: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled && !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).tvFocus(frame = true, corner = 26.dp)) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary) else Text(text)
    }
}
