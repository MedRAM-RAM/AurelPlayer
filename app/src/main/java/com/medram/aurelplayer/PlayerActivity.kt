package com.medram.aurelplayer

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.session.MediaSession
import com.medram.aurelplayer.player.PlayerHost
import com.medram.aurelplayer.player.PlayerScreen
import com.medram.aurelplayer.player.PlayerViewModel
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.util.UUID

class PlayerActivity : ComponentActivity(), PlayerHost {
    companion object {
        const val EXTRA_ID = "item_id"
        const val EXTRA_FROM_START = "from_start"

        /** The running player screen, so the mini player can bring it back or close it. */
        @Volatile var live: java.lang.ref.WeakReference<PlayerActivity>? = null
    }

    private var minimized = false

    private val vm: PlayerViewModel by viewModels {
        viewModelFactory { initializer { PlayerViewModel(application, app.client, app.settings, app.http) } }
    }
    private var session: MediaSession? = null
    private var inPip by mutableStateOf(false)

    private val pickSubtitle = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@registerForActivityResult
        vm.addSubtitle(uri, displayName(uri))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        live = java.lang.ref.WeakReference(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        }
        val id = intent.getStringExtra(EXTRA_ID)?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        if (id == null) { finish(); return }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            // Needed only to show the background-playback notification; playback works without it.
            runCatching { requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1) }
        }
        vm.start(id, intent.getBooleanExtra(EXTRA_FROM_START, false))
        setContent {
            AurelTheme {
                PlayerScreen(vm, this, inPip)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // The mini player brought this screen back: nothing to restart.
        if (!intent.hasExtra(EXTRA_ID)) return
        // Another title was opened while the player is running: start over with it.
        finish()
        startActivity(intent)
    }

    override val pipSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && packageManager.hasSystemFeature("android.software.picture_in_picture")

    override fun enterPip() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val v = vm.engine?.snapshot()
        val ratio = if (v != null && v.videoWidth > 0 && v.videoHeight > 0) Rational(v.videoWidth, v.videoHeight).coerceRatio() else Rational(16, 9)
        runCatching { enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(ratio).build()) }
    }

    private fun Rational.coerceRatio(): Rational {
        val r = toFloat()
        return when {
            r > 2.39f -> Rational(239, 100)
            r < 1 / 2.39f -> Rational(100, 239)
            else -> this
        }
    }

    override fun minimize() {
        minimized = true
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (minimized) return
        if (vm.engine?.snapshot()?.isPlaying == true && pipSupported) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
    }

    private var inBackground = false

    private fun attachSession() {
        if (session == null) session = MediaSession.Builder(this, vm.sessionPlayer).setId("aurel-player").build()
    }

    override fun onStart() {
        super.onStart()
        if (inBackground) {
            inBackground = false
            stopService(Intent(this, PlaybackService::class.java))
            vm.leaveBackground()
        }
        attachSession()
    }

    override fun onStop() {
        super.onStop()
        if (inPip) return
        // Leaving the app: keep the sound with a notification when the setting is on, otherwise pause.
        val wasMinimized = minimized
        minimized = false
        if (!isFinishing && vm.enterBackground(force = wasMinimized)) {
            inBackground = true
            session?.release()
            session = null
            runCatching { ContextCompat.startForegroundService(this, Intent(this, PlaybackService::class.java)) }
                .onFailure { inBackground = false; vm.leaveBackground(); vm.engine?.pause() }
        } else {
            vm.engine?.pause()
        }
    }

    override fun close() = finish()

    override fun toggleOrientation() {
        requestedOrientation = when (requestedOrientation) {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            else -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    override fun pickSubtitleFile() {
        runCatching { pickSubtitle.launch(arrayOf("application/x-subrip", "text/*", "application/octet-stream", "*/*")) }
    }

    override fun setBrightness(value: Float) {
        window.attributes = window.attributes.apply { screenBrightness = value }
    }

    override fun brightness(): Float = window.attributes.screenBrightness

    // Only an Aurel link may leave the app: its key is already in the path, a normal sign-in
    // would have to put the account token in the URL.
    override val externalPlayerUrl: String?
        get() = if (app.client.session?.isAurelLink == true) vm.state.value.stream?.url else null

    override fun openExternal(url: String) {
        vm.engine?.pause()
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(url), "video/*")
            .putExtra("title", vm.state.value.title)
            .putExtra("position", vm.engine?.snapshot()?.positionMs?.toInt() ?: 0)
        runCatching { startActivity(Intent.createChooser(view, null)) }
    }

    private fun displayName(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    override fun onDestroy() {
        if (live?.get() === this) live = null
        if (inBackground) stopService(Intent(this, PlaybackService::class.java))
        session?.release()
        session = null
        super.onDestroy()
    }
}
