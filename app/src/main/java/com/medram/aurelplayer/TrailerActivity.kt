package com.medram.aurelplayer

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Color as Paint
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.medram.aurelplayer.core.youtubeId
import com.medram.aurelplayer.player.PlayerIcons
import com.medram.aurelplayer.player.isTelevision
import com.medram.aurelplayer.ui.looks.PageHeading
import com.medram.aurelplayer.ui.looks.TextAction
import com.medram.aurelplayer.ui.theme.Aurel
import com.medram.aurelplayer.ui.theme.AurelTheme

/** Why a trailer does not play here. */
internal enum class Trouble(val text: Int) {
    LOST(R.string.trailer_lost),
    GONE(R.string.trailer_gone),
    CLOSED(R.string.trailer_closed);

    companion object {
        /** What YouTube's player reports: its error numbers, and 0 for a player that never came. */
        fun of(code: Int): Trouble = when (code) {
            0, 5 -> LOST
            2, 100 -> GONE
            else -> CLOSED
        }
    }
}

/** Shows a trailer in YouTube's own player, which nothing may cover or replace. */
class TrailerActivity : ComponentActivity() {
    internal var page by mutableStateOf<WebView?>(null)
        private set
    private var trouble by mutableStateOf<Trouble?>(null)
    private var outside by mutableStateOf(true)

    /** The film as large as the screen, asked for with the player's own button. */
    private var whole by mutableStateOf<View?>(null)
    private var onWholeOver: WebChromeClient.CustomViewCallback? = null
    private val film by lazy { intent.getStringExtra(EXTRA_ID).orEmpty() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app.jukebox.pause()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        load()
        setContent {
            val ui by app.ui.collectAsStateWithLifecycle()
            AurelTheme(ui.look) {
                BackHandler(whole != null) { leaveWhole() }
                TrailerContent(
                    intent.getStringExtra(EXTRA_NAME).orEmpty(), whole ?: page, trouble, outside, bars = ::bars, onBack = ::finish,
                    onRetry = ::load, onOutside = { if (outside(watchPage(film))) finish() else outside = false },
                )
            }
        }
    }

    private fun load() {
        close()
        trouble = null
        // A television may come without a browser, or be in the middle of updating it.
        page = runCatching(::browser).getOrNull()
        if (page == null) trouble = Trouble.CLOSED
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun browser() = WebView(this).apply {
        setBackgroundColor(Paint.BLACK)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        addJavascriptInterface(Ear(), "Aurel")
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                if (request.hasGesture() && request.url.scheme == "https") outside(request.url)
                return true
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                close()
                trouble = Trouble.LOST
                return true
            }
        }
        webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                whole = view
                onWholeOver = callback
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }

            override fun onHideCustomView() {
                whole = null
                onWholeOver = null
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
        // YouTube turns away an app that does not name itself this way.
        val origin = "https://$packageName"
        val html = assets.open("trailer.html").bufferedReader().use { it.readText() }
            .replace("{id}", film).replace("{origin}", origin).replace("{fs}", if (isTelevision()) "0" else "1")
            .replace("{language}", resources.configuration.locales[0].language.filter(Char::isLetter))
        loadDataWithBaseURL(origin, html, "text/html", "utf-8", null)
    }

    /** Hears the page; it calls from a thread of its own. */
    private inner class Ear {
        @JavascriptInterface
        fun state(state: Int) {
            if (state == ENDED) runOnUiThread { finish() }
        }

        @JavascriptInterface
        fun failed(code: Int) = runOnUiThread {
            if (isFinishing) return@runOnUiThread
            leaveWhole()
            close()
            trouble = Trouble.of(code)
        }
    }

    private fun leaveWhole() { onWholeOver?.onCustomViewHidden() }

    private fun outside(uri: Uri) = runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri)) }.isSuccess

    private fun bars(shown: Boolean) = WindowInsetsControllerCompat(window, window.decorView).run {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (shown) show(WindowInsetsCompat.Type.systemBars()) else hide(WindowInsetsCompat.Type.systemBars())
    }

    private var steeredAt = -STEER_MS

    /**
     * The remote plays, pauses and skips. Up and down walk through the player's own buttons, as an advertisement has one to
     * skip it; for a moment after that, all keys are the player's.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val page = page ?: return super.dispatchKeyEvent(event)
        if (event.keyCode == KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        val now = SystemClock.elapsedRealtime()
        val steers = event.keyCode == KeyEvent.KEYCODE_DPAD_UP || event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN || event.keyCode == KeyEvent.KEYCODE_TAB
        val steering = now - steeredAt < STEER_MS
        val order = order(event.keyCode, steering)
        if (steers || steering && order == null) {
            steeredAt = now
            page.requestFocus()
            return super.dispatchKeyEvent(event)
        }
        if (order == null) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN && (event.repeatCount == 0 || order.startsWith("skip"))) {
            if (order == STOP) finish() else page.evaluateJavascript(order, null)
        }
        return true
    }

    override fun onStart() {
        super.onStart()
        page?.onResume()
    }

    override fun onStop() {
        page?.evaluateJavascript("pause()", null)
        page?.onPause()
        super.onStop()
    }

    override fun onDestroy() {
        close()
        super.onDestroy()
    }

    private fun close() {
        val old = page ?: return
        page = null
        // Compose lets go of the view with its next frame; a view that is destroyed must not be on screen.
        (old.parent as? ViewGroup)?.removeView(old)
        old.destroy()
    }

    companion object {
        private const val EXTRA_ID = "id"
        private const val EXTRA_NAME = "name"
        private const val ENDED = 0
        private const val STEER_MS = 5_000L
        private const val STOP = "stop"

        internal fun order(key: Int, steering: Boolean): String? = when (key) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> "toggle()"
            KeyEvent.KEYCODE_MEDIA_PLAY -> "play()"
            KeyEvent.KEYCODE_MEDIA_PAUSE -> "pause()"
            KeyEvent.KEYCODE_MEDIA_REWIND -> "skip(-10)"
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> "skip(10)"
            KeyEvent.KEYCODE_MEDIA_STOP -> STOP
            else -> if (steering) null else when (key) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_SPACE -> "toggle()"
                KeyEvent.KEYCODE_DPAD_LEFT -> "skip(-10)"
                KeyEvent.KEYCODE_DPAD_RIGHT -> "skip(10)"
                else -> null
            }
        }

        private fun watchPage(id: String) = "https://www.youtube.com/watch?v=$id".toUri()

        /** Shows the trailer at [url] in the app; one from elsewhere than YouTube opens outside. False when nothing on the device can. */
        fun open(from: Context, url: String, name: String): Boolean {
            val id = youtubeId(url)
            val here = id != null && from.packageManager.hasSystemFeature(PackageManager.FEATURE_WEBVIEW)
            val intent = if (here) Intent(from, TrailerActivity::class.java).putExtra(EXTRA_ID, id).putExtra(EXTRA_NAME, name) else Intent(Intent.ACTION_VIEW, url.toUri())
            return runCatching { from.startActivity(intent) }.isSuccess
        }
    }
}

/** The player with the title above it where there is room, and alone on a wide screen: nothing lies over it. */
@Composable
internal fun TrailerContent(
    name: String, film: View?, trouble: Trouble?, outside: Boolean, bars: (Boolean) -> Unit, onBack: () -> Unit, onRetry: () -> Unit, onOutside: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val wide = maxHeight < maxWidth * 9 / 16 + 200.dp
        LaunchedEffect(wide) { bars(!wide) }
        if (film != null) key(film) {
            AndroidView({ film }, Modifier.align(Alignment.Center).then(if (wide) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9)))
        }
        if (!wide) Box(Modifier.statusBarsPadding()) { PageHeading(name, onBack) }
        if (trouble != null) Column(
            Modifier.align(Alignment.Center).widthIn(max = 420.dp).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(trouble.text), style = MaterialTheme.typography.titleMedium, color = Aurel.text, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 12.dp))
            val again = trouble == Trouble.LOST
            if (again) TextAction(stringResource(R.string.retry), onRetry, Modifier.fillMaxWidth(), solid = true, initial = true)
            if (outside) TextAction(stringResource(R.string.trailer_outside), onOutside, Modifier.fillMaxWidth(), icon = PlayerIcons.External, solid = !again, initial = !again)
            else Text(stringResource(R.string.menu_no_app), style = MaterialTheme.typography.bodyMedium, color = Aurel.muted, textAlign = TextAlign.Center)
        }
    }
}
