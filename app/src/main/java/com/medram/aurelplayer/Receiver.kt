package com.medram.aurelplayer

import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inspector.WindowInspector
import android.widget.Toast
import androidx.activity.findViewTreeOnBackPressedDispatcherOwner
import com.medram.aurelplayer.core.Change
import com.medram.aurelplayer.core.Order
import com.medram.aurelplayer.core.RemoteKey
import com.medram.aurelplayer.core.announce
import com.medram.aurelplayer.core.changes
import com.medram.aurelplayer.core.connected
import com.medram.aurelplayer.core.orders
import com.medram.aurelplayer.core.unfold
import com.medram.aurelplayer.player.isTelevision
import com.medram.aurelplayer.ui.Route
import com.medram.aurelplayer.ui.looks.attempt
import com.medram.aurelplayer.ui.route
import java.lang.ref.WeakReference
import kotlin.concurrent.thread
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch

/** How long the line to the server outlives the app on screen: turning the screen or a quick look elsewhere costs nothing. */
private const val LINGER_MS = 20_000L

/**
 * Makes this device one that others can play on and steer. The line to the server stands while the app is on screen or its
 * player runs, and tells as well when something in the library has changed.
 */
class Receiver(private val app: AurelApp, private val scope: CoroutineScope) : Application.ActivityLifecycleCallbacks {
    private val started = MutableStateFlow(0)
    private var front: WeakReference<Activity>? = null
    private val _pages = MutableSharedFlow<Route>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val _changes = MutableSharedFlow<Change>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** What of the app is on screen. */
    internal val screen: Activity? get() = front?.get()

    /** The app is on screen. */
    val shown: StateFlow<Boolean> = started.map { it > 0 }.stateIn(scope, SharingStarted.Eagerly, false)

    /** Pages another device asks this one to show. */
    val pages: SharedFlow<Route> = _pages
    val changes: SharedFlow<Change> = _changes

    /** Words written on another device for the search page, which takes them. */
    val typed = MutableStateFlow<String?>(null)

    fun start() {
        app.registerActivityLifecycleCallbacks(this)
        scope.launch {
            combine(awake(), app.settings.session) { on, session -> session.takeIf { on } }.distinctUntilChanged().collectLatest { if (it != null) listen() }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun awake(): Flow<Boolean> = shown.transformLatest { on ->
        if (!on) do delay(LINGER_MS) while (PlayerActivity.playing)
        emit(on)
    }.distinctUntilChanged()

    private suspend fun listen() = coroutineScope {
        val client = app.client
        launch { client.connected.collect { if (it) client.announce(keys = app.isTelevision()) } }
        launch { client.changes().collect(_changes::emit) }
        launch { app.together.listen() }
        var pending: Order.Subtitle? = null
        var expires = 0L
        client.orders().collect { command ->
            if (command is Order.Text && command.remote) {
                app.elsewhere.link.receive(command.text)?.let { next -> launch { attempt { follow(next) } } }
            } else if (command is Order.Subtitle && command.forItem != null) {
                pending = command
                expires = android.os.SystemClock.elapsedRealtime() + 15000
            } else {
                val next = if (command is Order.Play) {
                    val timing = pending?.takeIf { it.forItem == command.items.getOrNull(command.first) &&
                        it.index == command.picks.subtitle && android.os.SystemClock.elapsedRealtime() < expires }
                    pending = null
                    command.copy(picks = command.picks.copy(timing = timing?.clock))
                } else command
                launch { attempt { follow(next) } }
            }
        }
    }

    internal suspend fun follow(order: Order) {
        val player = PlayerActivity.live?.get()?.takeUnless { it.isFinishing }
        when (order) {
            is Order.Play -> play(order)
            is Order.Queue -> if (player != null) player.order(order) else play(Order.Play(order.items))
            is Order.Volume, is Order.VolumeStep, is Order.Mute -> volume(order)
            is Order.Key -> front?.get()?.let { press(it, order.key) }
            is Order.Text -> { typed.value = order.text; show(Route.Search) }
            is Order.Message -> Toast.makeText(app, listOf(order.title, order.text).filter { it.isNotBlank() }.joinToString("\n"), Toast.LENGTH_LONG).show()
            // Others tell every page they turn to; none of them is worth the film that plays here.
            is Order.Open -> if (front?.get() !is PlayerActivity) _pages.emit(app.client.item(order.id).route())
            Order.Home -> show(Route.Home)
            Order.Settings -> show(Route.Settings)
            Order.Search -> show(Route.Search)
            // What this device has another screen play counts as played by it, so that is what is meant.
            else -> if (player != null) player.order(order) else app.casting.send(order)
        }
    }

    private fun show(page: Route) {
        (front?.get() as? PlayerActivity)?.finish()
        _pages.tryEmit(page)
    }

    private suspend fun play(order: Order.Play) {
        val asked = app.client.item(order.items.getOrNull(order.first) ?: return)
        // A series or a list stands for its titles, and goes on where it was left.
        val titles = app.client.unfold(asked)
        val item = titles.firstOrNull() ?: return
        val queue = if (asked.isPlayable) order.items else titles.map { it.id }
        if (app.gathering.play(item, order.positionMs ?: item.positionMs, queue)) return
        val from = front?.get() ?: return
        from.startActivity(PlayerActivity.intent(from, item, startMs = order.positionMs, queue = queue.takeIf { it.size > 1 }.orEmpty(), picks = order.picks))
    }

    private fun volume(order: Order) {
        val sound = app.getSystemService(AudioManager::class.java) ?: return
        val stream = AudioManager.STREAM_MUSIC
        val show = AudioManager.FLAG_SHOW_UI
        when (order) {
            is Order.Volume -> sound.setStreamVolume(stream, (sound.getStreamMaxVolume(stream) * order.percent / 100f).roundToInt(), show)
            is Order.VolumeStep -> sound.adjustStreamVolume(stream, if (order.up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, show)
            is Order.Mute -> sound.adjustStreamVolume(
                stream, when (order.on) { true -> AudioManager.ADJUST_MUTE; false -> AudioManager.ADJUST_UNMUTE; null -> AudioManager.ADJUST_TOGGLE_MUTE }, show,
            )
            else -> Unit
        }
    }

    override fun onActivityStarted(activity: Activity) {
        front = WeakReference(activity)
        started.value++
    }

    override fun onActivityResumed(activity: Activity) { front = WeakReference(activity) }

    override fun onActivityStopped(activity: Activity) {
        started.value--
        if (front?.get() === activity) front = null
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}

/** Presses [key] in the window of this app that has the focus, as the television's own remote would. */
internal fun press(activity: Activity, key: RemoteKey) {
    val code = when (key) {
        RemoteKey.UP -> KeyEvent.KEYCODE_DPAD_UP
        RemoteKey.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
        RemoteKey.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
        RemoteKey.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
        RemoteKey.OK -> KeyEvent.KEYCODE_DPAD_CENTER
        RemoteKey.BACK -> KeyEvent.KEYCODE_BACK
        RemoteKey.MENU -> KeyEvent.KEYCODE_MENU
    }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
        // The system still takes keys for an app's own windows from it here, and finds the right window itself.
        thread(name = "remote key") { runCatching { Instrumentation().sendKeyDownUpSync(code) } }
        return
    }
    val window: View = WindowInspector.getGlobalWindowViews().lastOrNull { it.hasWindowFocus() } ?: activity.window.decorView
    // Newer systems lead Back past the keys.
    if (key == RemoteKey.BACK) window.findViewTreeOnBackPressedDispatcherOwner()?.let { return it.onBackPressedDispatcher.onBackPressed() }
    val now = SystemClock.uptimeMillis()
    for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
        window.dispatchKeyEvent(KeyEvent(now, now, action, code, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0))
    }
}
