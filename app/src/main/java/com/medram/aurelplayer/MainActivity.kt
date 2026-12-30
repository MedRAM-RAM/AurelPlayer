package com.medram.aurelplayer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.medram.aurelplayer.ui.AurelRoot
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.Opening
import com.medram.aurelplayer.ui.OpeningState
import com.medram.aurelplayer.ui.Titled
import com.medram.aurelplayer.ui.screens.homeAhead
import com.medram.aurelplayer.ui.theme.AurelTheme
import com.medram.aurelplayer.update.UpdateJob
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.serializer.toUUIDOrNull

private const val SAVED_BY = "version"

class MainActivity : AurelActivity() {
    private lateinit var opening: OpeningState

    /** The update notification was tapped: the update details open once the app has drawn. */
    private var openUpdate by mutableStateOf(false)

    /** So was the one about downloads. */
    private var openDownloads by mutableStateOf(false)

    /** A title to open: one that has come, or one that Aurel Server on this device sends here. */
    private var openTitle by mutableStateOf<Titled?>(null)
    /** The remote control of the screen a notification speaks of. */
    private var openRemote by mutableStateOf<Route.Remote?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        // The open pages are kept in a form that only the version that wrote it can read. An update starts afresh.
        super.onCreate(savedInstanceState?.takeIf { it.getInt(SAVED_BY) == BuildConfig.VERSION_CODE })
        // The window came with the first picture of the opening on it.
        window.setBackgroundDrawableResource(R.color.aurel_bg)
        opening = OpeningState(savedInstanceState == null && app.opens(intent))
        if (!opening.over) {
            // The system's own picture is that same one, so it goes at once instead of fading.
            if (Build.VERSION.SDK_INT >= 31) splashScreen.setOnExitAnimationListener { it.remove() }
            lifecycleScope.launch { app.client.homeAhead() }
        }
        openUpdate = intent.getBooleanExtra(UpdateJob.EXTRA_OPEN_UPDATE, false)
        openDownloads = savedInstanceState == null && intent.getBooleanExtra(EXTRA_OPEN_DOWNLOADS, false)
        if (savedInstanceState == null) {
            openRemote = intent.remote()
            openTitle = intent.title()
            if (intent.getBooleanExtra(EXTRA_LINK_HERE, false)) app.accounts.joinHere(intent.getStringExtra(EXTRA_LINK_SERVER))
        }
        askNotificationsOnce()
        setContent {
            val ui by app.ui.collectAsState()
            AurelTheme(ui.look, ui.app) {
                Opening(opening) {
                    Startup(opening.over, intent.action == Intent.ACTION_MAIN) {
                    Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                        AurelRoot(
                            openUpdate = openUpdate, onUpdateOpened = { openUpdate = false }, openDownloads = openDownloads, onDownloadsOpened = { openDownloads = false },
                            openTitle = openTitle, onTitleOpened = { openTitle = null }, openRemote = openRemote, onRemoteOpened = { openRemote = null },
                        )
                    }
                    }
                }
            }
        }
    }

    /** Set while a page steers another device: the volume keys are that device's then. */
    var onVolumeKey: ((up: Boolean) -> Unit)? = null

    /** The key that cut the opening short; its release is nothing for the page that comes. */
    private var cut = KeyEvent.KEYCODE_UNKNOWN

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val turn = onVolumeKey
        val volume = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (!volume && (!opening.over || event.keyCode == cut)) {
            if (event.action == KeyEvent.ACTION_DOWN && !opening.over) {
                cut = event.keyCode
                opening.hurry()
            }
            if (event.action == KeyEvent.ACTION_UP) cut = KeyEvent.KEYCODE_UNKNOWN
            return true
        }
        if (turn == null || !volume) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN) turn(event.keyCode == KeyEvent.KEYCODE_VOLUME_UP)
        return true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(SAVED_BY, BuildConfig.VERSION_CODE)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(UpdateJob.EXTRA_OPEN_UPDATE, false)) openUpdate = true
        if (intent.getBooleanExtra(EXTRA_OPEN_DOWNLOADS, false)) openDownloads = true
        intent.title()?.let { openTitle = it }
        intent.remote()?.let { openRemote = it }
        if (intent.getBooleanExtra(EXTRA_LINK_HERE, false)) app.accounts.joinHere(intent.getStringExtra(EXTRA_LINK_SERVER))
    }

    override fun onResume() {
        super.onResume()
        // Back from the "install unknown apps" setting, or from a background download: show the current state.
        app.updater.checkIfDue()
        app.keeper.seen()
        // The owner may have allowed this account more meanwhile, or started the server.
        app.lookAround()
    }

    /** Update notifications need the permission on Android 13+; asked once. */
    private fun askNotificationsOnce() {
        if (Build.VERSION.SDK_INT < 33) return
        val prefs = getSharedPreferences("updates", MODE_PRIVATE)
        if (prefs.getBoolean("asked_notifications", false)) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        prefs.edit().putBoolean("asked_notifications", true).apply()
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
    }

    /** Any app can send this, so nothing but a well-formed id is taken from it, and all it does is open a page. */
    private fun Intent.title(): Titled? {
        val item = runCatching { getStringExtra(EXTRA_ITEM) }.getOrNull()?.toUUIDOrNull() ?: return null
        return Titled(item, getStringExtra(EXTRA_SERVER)?.takeIf { it.isNotEmpty() })
    }

    private fun Intent.remote(): Route.Remote? = getStringExtra(EXTRA_REMOTE)?.takeIf { getStringExtra(EXTRA_REMOTE_NAME) != null }?.let { Route.Remote(it, getStringExtra(EXTRA_REMOTE_NAME)!!) }

    companion object {
        /** Aurel Server on this device opens a title of its library here: the title's id as `item`, its own as `server`. */
        const val EXTRA_ITEM = "item"
        const val EXTRA_SERVER = "server"
        /** Aurel Server on this device sends its owner here to be signed in. */
        const val EXTRA_LINK_HERE = "link_here"
        /** The package of the server that sends; Aurel Server sends none. */
        const val EXTRA_LINK_SERVER = "link_server"
        const val EXTRA_OPEN_DOWNLOADS = "open_downloads"
        const val EXTRA_REMOTE = "remote"
        const val EXTRA_REMOTE_NAME = "remote_name"
    }
}
