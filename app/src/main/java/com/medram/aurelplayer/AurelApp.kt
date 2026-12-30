package com.medram.aurelplayer

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkRequest
import android.provider.Settings
import androidx.datastore.preferences.preferencesDataStore
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.medram.aurelplayer.core.AurelServer
import com.medram.aurelplayer.core.JellyfinClient
import com.medram.aurelplayer.core.Language
import com.medram.aurelplayer.core.Picks
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.SettingsStore
import com.medram.aurelplayer.core.StreamInfo
import com.medram.aurelplayer.core.Together
import com.medram.aurelplayer.core.UiSettings
import com.medram.aurelplayer.core.cast.Casting
import com.medram.aurelplayer.core.cast.Screens
import com.medram.aurelplayer.core.settle
import com.medram.aurelplayer.downloads.Keeper
import com.medram.aurelplayer.player.Languages
import com.medram.aurelplayer.player.SubtitleChoice
import com.medram.aurelplayer.player.SubtitleOption
import com.medram.aurelplayer.player.isTelevision
import com.medram.aurelplayer.stats.Usage
import com.medram.aurelplayer.ui.screens.ScreenCache
import com.medram.aurelplayer.update.UpdateJob
import com.medram.aurelplayer.update.Updater
import com.medram.aurelplayer.wishes.Asks
import com.medram.aurelplayer.wishes.tellAsked
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient

private val Context.dataStore by preferencesDataStore("aurel")

/** Manual dependency graph: one client, one settings store, one HTTP client for video and images. */
class AurelApp : Application(), SingletonImageLoader.Factory {
    lateinit var settings: SettingsStore
        private set
    lateinit var client: JellyfinClient
        private set
    lateinit var http: OkHttpClient
        private set
    lateinit var updater: Updater
        private set

    lateinit var receiver: Receiver
        private set
    lateinit var elsewhere: Elsewhere
        private set
    lateinit var screens: Screens
        private set
    lateinit var casting: Casting
        private set
    lateinit var keeper: Keeper
        private set
    lateinit var together: Together
        private set
    lateinit var gathering: Gathering
        private set
    lateinit var accounts: Accounts
        private set
    lateinit var here: ServerHere
        private set

    /** Aurel Server's own side of the library, where one runs it. */
    lateinit var aurel: AurelServer
        private set
    lateinit var asks: Asks
        private set

    /** The anonymous statistics and their switch. */
    lateinit var usage: Usage
        private set

    /** Known before the first screen draws, so the chosen look never follows a flash of another. */
    lateinit var ui: StateFlow<UiSettings>
        private set

    /** What is set for playing, as early as [ui]. */
    lateinit var player: StateFlow<PlayerSettings>
        private set

    override fun onCreate() {
        super.onCreate()
        Language.apply(this)
        settings = SettingsStore(dataStore)
        client = JellyfinClient(this, getString(R.string.app_name), BuildConfig.VERSION_NAME)
        // Restore the session before the first screen draws, so a signed-in user never sees the login page.
        client.use(runBlocking { settings.currentSession() })
        ui = settings.ui.stateIn(scope, SharingStarted.Eagerly, runBlocking { settings.currentUi() })
        accounts = Accounts(this, scope)
        here = ServerHere(this, client)
        player = settings.player.stateIn(scope, SharingStarted.Eagerly, runBlocking { settings.player.first() })
        client.history = player.value.history
        scope.launch { player.collect { client.history = it.history } }
        client.veil = ui.value.veil
        scope.launch {
            ui.map { it.veil }.distinctUntilChanged().drop(1).collect {
                client.veil = it
                ScreenCache.clear()
            }
        }
        // The server's address follows the network: a move found by the client is saved for the next start.
        client.onSessionChanged = { s -> scope.launch { settings.moveSession(s) } }
        http = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(com.medram.aurelplayer.core.YtsBridge())
            .addInterceptor { chain ->
                val req = chain.request()
                val base = client.session?.serverUrl
                // Only our own server gets the credential header.
                if (base != null && req.url.toString().startsWith(base) && req.header("Authorization") == null) {
                    chain.proceed(req.newBuilder().header("Authorization", client.authHeader()).build())
                } else {
                    chain.proceed(req)
                }
            }
            .build()
        val main = MainScope()
        receiver = Receiver(this, main)
        together = Together(client, main)
        screens = Screens(this, client.networks)
        casting = Casting(client, client.networks, main, { player.value }, ::beginning)
        elsewhere = Elsewhere(client, receiver.shown, main, isTelevision(), screens, casting)
        main.launch {
            casting.now.map { it != null }.distinctUntilChanged().collectLatest { active ->
                if (active) screens.look().collect {}
            }
        }
        main.launch {
            screens.departed.collect { id ->
                casting.departed(id)
                if (elsewhere.target.value?.id == id) elsewhere.disconnect()
            }
        }
        main.launch {
            casting.now.map { it?.compatible == true }.distinctUntilChanged().collect {
                if (it) android.widget.Toast.makeText(this@AurelApp, R.string.cast_compatible, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        main.launch {
            casting.failures.collect { android.widget.Toast.makeText(this@AurelApp, it.castReason(), android.widget.Toast.LENGTH_LONG).show() }
        }
        main.launch { casting.now.map { it != null }.distinctUntilChanged().collect { if (it) CastService.start(this@AurelApp) } }
        gathering = Gathering(this, together, main)
        receiver.start()
        gathering.start()
        elsewhere.start()
        keeper = Keeper(this, main)
        keeper.start()
        aurel = AurelServer(client)
        asks = Asks(aurel, settings) { asked, item -> tellAsked(this, asked, item) }
        asks.start(this, scope, receiver.changes)
        // Whoever signs in next may have another server, or other rights on this one.
        scope.launch { settings.session.map { it?.serverId to it?.userId }.distinctUntilChanged().collect { elsewhere.link.resetPeers(); elsewhere.disconnect(); lookAround() } }
        watchNetwork()
        updater = Updater(this, http, BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME)
        updater.restore()
        UpdateJob.schedule(this)
        usage = Usage(this, scope)
        usage.start()
    }

    /** The sound and the subtitle a title begins with on another screen: those it would begin with here. */
    private suspend fun beginning(s: StreamInfo): Picks {
        val set = player.value
        val audio = s.audio.firstOrNull { set.audioLanguage.isNotBlank() && Languages.same(it.language, set.audioLanguage) }
        val heard = if (audio == null) s else s.copy(audioPick = s.audio.indexOf(audio))
        val user = client.session?.userId ?: return Picks()
        val option = SubtitleChoice.begin(
            heard, SubtitleOption.of(s.subtitles), settings.subtitled(user, s.item.id), s.item.seriesId?.let { settings.subtitled(user, it) }, set, Locale.getDefault().language,
        )
        return Picks(audio = audio?.index, subtitle = option?.key?.removePrefix("s:")?.toIntOrNull())
    }

    private var opened = false

    /** Whether the opening runs for [intent]: at the first start from the launcher, unless someone would rather not see it. */
    fun opens(intent: Intent): Boolean {
        if (opened) return false
        opened = true
        val still = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        return ui.value.app.living && !still && intent.action == Intent.ACTION_MAIN && intent.extras?.isEmpty != false
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        Language.apply(this)
    }

    internal fun saveDesign(change: (UiSettings) -> UiSettings) = scope.async { settings.updateUi(change) }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var check: Job? = null

    private var around: Job? = null

    /** Finds out what runs the library and whether something that was asked for has come. */
    fun lookAround() = synchronized(this) {
        around?.cancel()
        around = scope.launch {
            // At the start this is wanted from several sides at once.
            delay(300)
            runCatching { aurel.look() }
            asks.quietly()
        }
    }

    /** Checks the server's address at start and after every network change (Wi-Fi on/off, another Wi-Fi, new IP). */
    private fun watchNetwork() {
        fun changed() = synchronized(this) {
            check?.cancel()
            check = scope.launch {
                delay(1500)
                runCatching { client.checkConnection() }
                runCatching { client.settle() }
                keeper.go()
                lookAround()
            }
        }
        changed()
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        runCatching {
            cm.registerNetworkCallback(NetworkRequest.Builder().build(), object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = changed()
                override fun onLost(network: Network) = changed()
                override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) = changed()
            })
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { http })) }
            .crossfade(180)
            .build()
}

val Context.app: AurelApp get() = applicationContext as AurelApp
