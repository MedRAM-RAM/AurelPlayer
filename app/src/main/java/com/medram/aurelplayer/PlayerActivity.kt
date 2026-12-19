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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import kotlinx.coroutines.delay

class PlayerActivity : ComponentActivity(), PlayerHost {
    companion object {
        const val EXTRA_ID = "item_id"
        const val EXTRA_FROM_START = "from_start"
    }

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
        vm.start(id, intent.getBooleanExtra(EXTRA_FROM_START, false))
        setContent {
            AurelTheme {
                LaunchedEffect(vm.engine) {
                    // The engine is built after the stream is known, and replaced when the engine changes.
                    session?.release()
                    session = null
                    val sp = vm.engine?.sessionPlayer
                    if (sp != null) session = MediaSession.Builder(this@PlayerActivity, sp).build()
                }
                PlayerScreen(vm, this, inPip)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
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

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (vm.engine?.snapshot()?.isPlaying == true && pipSupported) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
    }

    override fun onStop() {
        super.onStop()
        // Leaving the app (not into picture in picture) pauses, so audio never plays from a hidden screen.
        if (!inPip) vm.engine?.pause()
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
        session?.release()
        session = null
        super.onDestroy()
    }
}
