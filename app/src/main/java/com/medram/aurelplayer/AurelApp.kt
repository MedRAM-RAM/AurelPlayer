package com.medram.aurelplayer

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkRequest
import androidx.datastore.preferences.preferencesDataStore
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.medram.aurelplayer.core.JellyfinClient
import com.medram.aurelplayer.core.SettingsStore
import com.medram.aurelplayer.core.UiSettings
import com.medram.aurelplayer.core.settle
import com.medram.aurelplayer.downloads.Keeper
import com.medram.aurelplayer.player.isTelevision
import com.medram.aurelplayer.update.UpdateJob
import com.medram.aurelplayer.update.Updater
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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
    lateinit var keeper: Keeper
        private set

    /** Known before the first screen draws, so the chosen look never follows a flash of another. */
    lateinit var ui: StateFlow<UiSettings>
        private set

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(dataStore)
        client = JellyfinClient(this, getString(R.string.app_name), BuildConfig.VERSION_NAME)
        // Restore the session before the first screen draws, so a signed-in user never sees the login page.
        client.use(runBlocking { settings.currentSession() })
        ui = settings.ui.stateIn(scope, SharingStarted.Eagerly, runBlocking { settings.currentUi() })
        // The server's address follows the network: a move found by the client is saved for the next start.
        client.onSessionChanged = { s -> scope.launch { settings.saveSession(s) } }
        http = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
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
        elsewhere = Elsewhere(client, receiver.shown, main, isTelevision())
        receiver.start()
        elsewhere.start()
        keeper = Keeper(this, main)
        keeper.start()
        watchNetwork()
        updater = Updater(this, http, BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME)
        updater.restore()
        UpdateJob.schedule(this)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var check: Job? = null

    /** Checks the server's address at start and after every network change (Wi-Fi on/off, another Wi-Fi, new IP). */
    private fun watchNetwork() {
        fun changed() = synchronized(this) {
            check?.cancel()
            check = scope.launch {
                delay(1500)
                runCatching { client.checkConnection() }
                runCatching { client.settle() }
                keeper.go()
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
