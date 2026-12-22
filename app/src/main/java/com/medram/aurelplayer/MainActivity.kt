package com.medram.aurelplayer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.medram.aurelplayer.ui.AurelRoot
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.Titled
import com.medram.aurelplayer.ui.theme.AurelTheme
import com.medram.aurelplayer.update.UpdateJob
import org.jellyfin.sdk.model.serializer.toUUIDOrNull

private const val SAVED_BY = "version"

class MainActivity : ComponentActivity() {
    /** The update notification was tapped: the update details open once the app has drawn. */
    private var openUpdate by mutableStateOf(false)

    /** A page that a note leads to: the downloads, or the music that plays. */
    private var openPage by mutableStateOf<Route?>(null)

    /** A title to open: one that has come, or one that Aurel Server on this device sends here. */
    private var openTitle by mutableStateOf<Titled?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        // The open pages are kept in a form that only the version that wrote it can read. An update starts afresh.
        super.onCreate(savedInstanceState?.takeIf { it.getInt(SAVED_BY) == BuildConfig.VERSION_CODE })
        openUpdate = intent.getBooleanExtra(UpdateJob.EXTRA_OPEN_UPDATE, false)
        if (savedInstanceState == null) {
            openPage = intent.page()
            openTitle = intent.title()
        }
        askNotificationsOnce()
        setContent {
            val ui by app.ui.collectAsState()
            AurelTheme(ui.look) {
                Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                    AurelRoot(
                        openUpdate = openUpdate, onUpdateOpened = { openUpdate = false }, openPage = openPage, onPageOpened = { openPage = null },
                        openTitle = openTitle, onTitleOpened = { openTitle = null },
                    )
                }
            }
        }
    }

    /** Set while a page steers another device: the volume keys are that device's then. */
    var onVolumeKey: ((up: Boolean) -> Unit)? = null

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val turn = onVolumeKey
        if (turn == null || event.keyCode != KeyEvent.KEYCODE_VOLUME_UP && event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return super.dispatchKeyEvent(event)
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
        intent.page()?.let { openPage = it }
        intent.title()?.let { openTitle = it }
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

    private fun Intent.page(): Route? = when {
        getBooleanExtra(EXTRA_OPEN_DOWNLOADS, false) -> Route.Downloads
        getBooleanExtra(EXTRA_OPEN_MUSIC, false) -> Route.Listening.takeIf { app.jukebox.now.value != null }
        else -> null
    }

    /** Any app can send this, so nothing but a well-formed id is taken from it, and all it does is open a page. */
    private fun Intent.title(): Titled? {
        val item = runCatching { getStringExtra(EXTRA_ITEM) }.getOrNull()?.toUUIDOrNull() ?: return null
        return Titled(item, getStringExtra(EXTRA_SERVER)?.takeIf { it.isNotEmpty() })
    }

    companion object {
        /** Aurel Server on this device opens a title of its library here: the title's id as `item`, its own as `server`. */
        const val EXTRA_ITEM = "item"
        const val EXTRA_SERVER = "server"
        const val EXTRA_OPEN_DOWNLOADS = "open_downloads"
        const val EXTRA_OPEN_MUSIC = "open_music"
    }
}
