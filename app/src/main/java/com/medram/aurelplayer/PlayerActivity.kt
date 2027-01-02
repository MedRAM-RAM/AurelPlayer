package com.medram.aurelplayer

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Rational
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.session.MediaSession
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.ItemKind
import com.medram.aurelplayer.core.Order
import com.medram.aurelplayer.core.Picks
import com.medram.aurelplayer.core.Source
import com.medram.aurelplayer.core.PlayerFeatures
import com.medram.aurelplayer.core.source
import com.medram.aurelplayer.player.FrameRates
import androidx.compose.runtime.CompositionLocalProvider
import com.medram.aurelplayer.player.LocalPanelGround
import com.medram.aurelplayer.player.PlayerAppearance
import com.medram.aurelplayer.ui.looks.groundOf
import com.medram.aurelplayer.player.Opening
import com.medram.aurelplayer.player.PlayRequest
import com.medram.aurelplayer.player.PlayerHost
import com.medram.aurelplayer.player.PlayerScreen
import com.medram.aurelplayer.player.PlayerViewModel
import com.medram.aurelplayer.player.R as PlayerR
import com.medram.aurelplayer.player.isTelevision
import com.medram.aurelplayer.player.rate
import com.medram.aurelplayer.ui.looks.PlateDialog
import com.medram.aurelplayer.ui.screens.DevicePlate
import com.medram.aurelplayer.ui.screens.TogetherPlate
import com.medram.aurelplayer.ui.screens.rememberTogether
import com.medram.aurelplayer.ui.theme.AurelTheme
import java.lang.ref.WeakReference
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class PlayerActivity : AurelActivity(), PlayerHost {
    companion object {
        var live: WeakReference<PlayerActivity>? = null
            private set
        val playing: Boolean get() = live?.get()?.let { !it.isFinishing && it.vm.running } == true
        const val EXTRA_ID = "item_id"
        const val EXTRA_FROM_START = "from_start"
        private const val EXTRA_START = "start"
        private const val EXTRA_FRESH = "fresh"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_LOGO = "logo"
        private const val EXTRA_PICTURE = "picture"
        private const val EXTRA_EPISODES = "episodes"
        private const val EXTRA_QUEUE = "queue"
        private const val EXTRA_VERSION = "version"
        private const val EXTRA_AUDIO = "audio"
        private const val EXTRA_SUBTITLE = "subtitle"

        /** An intent carries a megabyte at most, together with every other one on its way. */
        private const val QUEUE_LIMIT = 500

        /** Plays [item]; with a number of [episodes] it stops after that many, with a [queue] it goes on through it. */
        fun intent(
            ctx: Context, item: Item, fromStart: Boolean = false, episodes: Int = 0, queue: List<UUID> = emptyList(), picks: Picks = Picks(), startMs: Long? = null,
        ): Intent {
            val from = (queue.indexOf(item.id) - QUEUE_LIMIT / 2).coerceIn(0, (queue.size - QUEUE_LIMIT).coerceAtLeast(0))
            return Intent(ctx, PlayerActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                .putExtra(EXTRA_ID, item.id.toString()).putExtra(EXTRA_FROM_START, fromStart)
                .putExtra(EXTRA_TITLE, item.seriesName ?: item.name).putExtra(EXTRA_LOGO, item.logoUrl)
                .putExtra(EXTRA_PICTURE, item.backdropUrl ?: item.thumbUrl).putExtra(EXTRA_EPISODES, episodes)
                .putExtra(EXTRA_QUEUE, queue.drop(from).take(QUEUE_LIMIT).map { it.toString() }.toTypedArray())
                .putExtra(EXTRA_FRESH, item.kind == ItemKind.MOVIE && (startMs ?: if (fromStart) 0 else item.positionMs) == 0L)
                .putExtra(EXTRA_VERSION, picks.version).apply {
                    picks.audio?.let { putExtra(EXTRA_AUDIO, it) }
                    picks.subtitle?.let { putExtra(EXTRA_SUBTITLE, it) }
                    picks.timing?.let { putExtra("captionOffset", it.offsetMs); putExtra("captionStretch", it.stretch) }
                    startMs?.let { putExtra(EXTRA_START, it) }
                }
        }

        /** Brings a player that is open back to the front. False when there is none. */
        fun raise(from: Context): Boolean {
            if (live?.get()?.isFinishing != false) return false
            from.startActivity(Intent(from, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            return true
        }

        private fun request(intent: Intent): PlayRequest? = PlayRequest(
            item = intent.getStringExtra(EXTRA_ID).uuid() ?: return null,
            fromStart = intent.getBooleanExtra(EXTRA_FROM_START, false),
            startMs = if (intent.hasExtra(EXTRA_START)) intent.getLongExtra(EXTRA_START, 0) else null,
            opening = Opening(intent.getStringExtra(EXTRA_TITLE).orEmpty(), intent.getStringExtra(EXTRA_LOGO), intent.getStringExtra(EXTRA_PICTURE)),
            episodes = intent.getIntExtra(EXTRA_EPISODES, 0),
            queue = intent.getStringArrayExtra(EXTRA_QUEUE).orEmpty().mapNotNull { it.uuid() },
            picks = Picks(intent.getStringExtra(EXTRA_VERSION), intent.number(EXTRA_AUDIO), intent.number(EXTRA_SUBTITLE),
                com.medram.aurelplayer.core.CaptionClock.checked(intent.getLongExtra("captionOffset", Long.MIN_VALUE), intent.getDoubleExtra("captionStretch", 1.0))),
            fresh = intent.getBooleanExtra(EXTRA_FRESH, false),
        )

        private fun String?.uuid(): UUID? = this?.let { runCatching { UUID.fromString(it) }.getOrNull() }

        private fun Intent.number(key: String): Int? = if (hasExtra(key)) getIntExtra(key, 0) else null
    }

    private val vm: PlayerViewModel by viewModels {
        viewModelFactory { initializer { PlayerViewModel(application, app.client, app.settings, app.http, app.together) } }
    }
    var minimized by mutableStateOf(false)
        private set
    val miniPlayer get() = vm.player
    private var session: MediaSession? = null
    private var inPip by mutableStateOf(false)
    private var handingOver by mutableStateOf(false)
    private var gathering by mutableStateOf(false)

    private val pickSubtitle = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@registerForActivityResult
        // The next time this title plays it is still allowed to read it.
        runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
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
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30)
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val request = request(intent)
        if (request == null) { finish(); return }
        live = WeakReference(this)
        vm.start(request)
        lifecycleScope.launch { app.usage.follow({ vm.state.value }, { vm.running }) }
        if (isTelevision()) lifecycleScope.launch {
            vm.state.map { s -> s.rate.takeIf { s.settings.matchRate && !s.before } }.distinctUntilChanged().collect(::match)
        }
        lifecycleScope.launch {
            vm.state.collect { state ->
                val player = vm.player ?: return@collect
                val active = session
                if (active == null) {
                    val reopen = Intent(this@PlayerActivity, PlayerActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    val pending = android.app.PendingIntent.getActivity(this@PlayerActivity, 1, reopen,
                        android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
                    session = MediaSession.Builder(this@PlayerActivity, player)
                        .setId("playback-" + UUID.randomUUID()).setSessionActivity(pending).build()
                } else if (active.player !== player) active.setPlayer(player)
                if (!isFinishing && (state.settings.backgroundPlayback && features.backgroundPlayback || minimized)) attachService() else detachService()
            }
        }
        setContent {
            val ui by app.ui.collectAsStateWithLifecycle()
            val target by app.elsewhere.target.collectAsStateWithLifecycle()
            AurelTheme(ui.look, ui.app) {
                val playing by vm.state.collectAsStateWithLifecycle()
                PlayerAppearance(ui) {
                    CompositionLocalProvider(LocalPanelGround provides groundOf(playing.stream?.item)) { PlayerScreen(vm, this, inPip, castConnected = target != null) }
                }
                if (handingOver) HandOver()
                if (gathering) Gather()
            }
        }
    }

    /** Asks the television for the film's own number of pictures. While it changes nothing is missed. */
    private suspend fun match(rate: Float?) {
        val screen = ContextCompat.getDisplayOrDefault(this)
        val now = screen.mode
        val modes = screen.supportedModes.map { FrameRates.Mode(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate) }
        val best = if (rate == null) 0 else FrameRates.best(modes, now.modeId, rate) ?: return
        if (window.attributes.preferredDisplayModeId == best) return
        window.attributes = window.attributes.apply { preferredDisplayModeId = best }
        val player = vm.player ?: return
        if (best == 0 || best == now.modeId || !player.playWhenReady || vm.state.value.company != null) return
        player.pause()
        delay(FrameRates.CHANGE_MS)
        player.play()
    }

    private fun attachService(): Boolean {
        val active = session ?: return false
        if (PlaybackService.current === active) return true
        PlaybackService.current = active
        // Start while visible. MediaSessionService promotes itself when playback is active.
        return runCatching { startService(Intent(this, PlaybackService::class.java)) != null }
            .getOrDefault(false).also { if (!it) PlaybackService.current = null }
    }

    private fun detachService() {
        if (session == null || PlaybackService.current !== session) return
        PlaybackService.current = null
        stopService(Intent(this, PlaybackService::class.java))
    }

    override fun minimize() {
        if (!features.minimize) return
        minimized = true
        attachService()
        startActivity(Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    override fun onStart() {
        super.onStart()
        minimized = false
        vm.show()
        if (!(vm.state.value.settings.backgroundPlayback && features.backgroundPlayback)) detachService()
    }

    private var pendingShot: java.io.File? = null
    private val exportShot = registerForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")) { uri ->
        val file = pendingShot ?: return@registerForActivityResult
        pendingShot = null
        if (uri != null) {
            val saved = runCatching {
                requireNotNull(contentResolver.openOutputStream(uri)).use { out -> file.inputStream().use { it.copyTo(out) } }
            }.isSuccess
            shotResult(saved)
        }
        file.delete()
    }

    override fun screenshot() {
        if (!features.screenshot) return
        val file = vm.screenshot(java.io.File(cacheDir, "screenshots"))
        if (file != null && Build.VERSION.SDK_INT < 29) {
            pendingShot = file
            runCatching { exportShot.launch(file.name) }.onFailure {
                pendingShot = null
                file.delete()
                shotResult(false)
            }
            return
        }
        val saved = file != null && runCatching {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, file.name)
                put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= 29)
                    put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Aurel")
            }
            val uri = requireNotNull(contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
            requireNotNull(contentResolver.openOutputStream(uri)).use { out -> file.inputStream().use { it.copyTo(out) } }
        }.isSuccess
        file?.delete()
        shotResult(saved)
    }

    private fun shotResult(saved: Boolean) {
        android.widget.Toast.makeText(this, if (saved) PlayerR.string.player_screenshot_saved else PlayerR.string.player_screenshot_failed,
            android.widget.Toast.LENGTH_SHORT).show()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!intent.hasExtra(EXTRA_ID)) return
        // Another title was opened while the player is running: start over with it.
        finish()
        startActivity(intent)
    }

    override val pipSupported: Boolean
        get() = features.pip && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && packageManager.hasSystemFeature("android.software.picture_in_picture")

    override fun enterPip() {
        if (!pipSupported || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val v = vm.player?.videoSize
        val ratio = if (v != null && v.width > 0 && v.height > 0) Rational(v.width, v.height).coerceRatio() else Rational(16, 9)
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
        if (minimized || vm.state.value.settings.backgroundPlayback && features.backgroundPlayback) return
        if (vm.player?.isPlaying == true && pipSupported) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
    }

    override fun onStop() {
        super.onStop()
        if (!inPip && (isFinishing || session == null || PlaybackService.current !== session)) vm.hide()
    }

    override fun close() = finish()

    override fun finish() {
        // Closing the player leaves the others to their film; they need not wait for this device.
        if (!isFinishing && vm.state.value.company != null) app.together.stepAside()
        super.finish()
    }

    override val source: Source get() = app.client.session?.source ?: Source.JELLYFIN

    private val features get() = PlayerFeatures(isTelevision(), source, vm.state.value.stream?.local == true)
    override val canGather: Boolean get() = app.client.session != null && features.together

    override fun gather() { if (canGather) gathering = true }

    /** Others join what plays here, or this device joins them. */
    @Composable
    private fun Gather() {
        val done = { gathering = false }
        PlateDialog(done) {
            TogetherPlate(rememberTogether(onReturn = null, onDone = done) { name ->
                app.gathering.open(name, vm.state.value.stream?.item, vm.player?.currentPosition ?: 0, vm.state.value.queue.ids)
            })
        }
    }

    override val canHandOver: Boolean get() = true

    override fun handOver() { handingOver = true }

    /** Another device goes on from here, and this one closes. */
    @Composable
    private fun HandOver() {
        val scope = rememberCoroutineScope()
        var busy by remember { mutableStateOf(false) }
        var note by remember { mutableStateOf<String?>(null) }
        PlateDialog({ handingOver = false }, casting = true) {
            DevicePlate(note, busy) { device, compatible ->
                val item = vm.state.value.stream?.item ?: return@DevicePlate
                val order = vm.handOver() ?: return@DevicePlate
                busy = true
                scope.launch {
                    note = null
                    try {
                        app.elsewhere.connect(device)
                        app.elsewhere.play(device, item, order, compatible)
                        finish()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        note = getString(e.castReason())
                    } finally {
                        busy = false
                    }
                }
            }
        }
    }

    /** Does what another device asks of the player. */
    fun order(order: Order) = if (order == Order.Stop) finish() else vm.order(order)

    override fun rotate() {
        if (!features.rotate) return
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    override fun pickSubtitleFile() {
        if (!features.addFile) return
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
        vm.player?.pause()
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(url), "video/*")
            .putExtra("title", vm.state.value.title)
            .putExtra("position", vm.player?.currentPosition?.toInt() ?: 0)
        runCatching { startActivity(Intent.createChooser(view, null)) }
    }

    private fun displayName(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    override fun onDestroy() {
        if (live?.get() === this) live = null
        detachService()
        session?.release()
        session = null
        super.onDestroy()
    }
}
