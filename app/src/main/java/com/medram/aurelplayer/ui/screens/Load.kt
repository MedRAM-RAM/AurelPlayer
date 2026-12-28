package com.medram.aurelplayer.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.medram.aurelplayer.app
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ok<T>(val value: T) : Load<T>
    data class Fail(val message: String?) : Load<Nothing>
}

class Loaded<T>(val state: Load<T>, val reload: () -> Unit)

/**
 * What the screens loaded, kept for the whole process (newest 200 entries), so going back to a page shows it at once
 * instead of loading it again. Cleared on sign-out.
 */
object ScreenCache {
    class Entry(val value: Any?, val at: Long)

    private val map = object : LinkedHashMap<String, Entry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > 200
    }
    private val objects = object : LinkedHashMap<String, Any>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Any>?) = size > 12
    }

    @Synchronized fun get(key: String): Entry? = map[key]

    @Synchronized fun put(key: String, value: Any?) {
        map[key] = Entry(value, System.currentTimeMillis())
    }

    /** Shows [value] until the real answer arrives: a title opened from a row is drawn at once from what the row knew. */
    @Synchronized fun seed(key: String, value: Any?) {
        if (key !in map) map[key] = Entry(value, 0)
    }

    /** A live object (a library's loaded pages and scroll position) kept between visits. */
    @Suppress("UNCHECKED_CAST")
    @Synchronized fun <T : Any> obtain(key: String, create: () -> T): T = objects.getOrPut(key, create) as T

    @Synchronized fun clear() {
        map.clear()
        objects.clear()
    }
}

/**
 * Runs [block] when [keys] change or on [Loaded.reload]; keeps the last value while reloading. With a [cacheKey] the
 * last result shows at once on the next visit and is refreshed quietly when older than [freshMs]; a failed refresh
 * keeps the cached result on screen.
 */
@Suppress("UNCHECKED_CAST")
@Composable
fun <T> rememberLoad(vararg keys: Any?, cacheKey: String? = null, freshMs: Long = 30_000, block: suspend () -> T): Loaded<T> {
    var tick by remember { mutableIntStateOf(0) }
    val initial: Load<T> = remember(cacheKey) { cacheKey?.let(ScreenCache::get)?.let { Load.Ok(it.value as T) } ?: Load.Loading }
    val state by produceState(initial, *keys, cacheKey, tick) {
        val cached = cacheKey?.let(ScreenCache::get)
        if (cached != null) {
            value = Load.Ok(cached.value as T)
            if (tick == 0 && System.currentTimeMillis() - cached.at < freshMs) return@produceState
        }
        value = try {
            val v = block()
            // A block that takes failures for "nothing found" also ends when the page is left; that is no answer to keep.
            ensureActive()
            cacheKey?.let { ScreenCache.put(it, v) }
            Load.Ok(v)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (cached != null) Load.Ok(cached.value as T) else Load.Fail(e.message ?: e.javaClass.simpleName)
        }
    }
    return Loaded(state) { tick++ }
}

/** Calls [reload] when the server says that something in the library, or what was watched of it, has changed. */
@Composable
internal fun ReloadOnChange(reload: () -> Unit) {
    val latest by rememberUpdatedState(reload)
    val menu = com.medram.aurelplayer.ui.LocalCardMenu.current
    LaunchedEffect(menu) { menu?.changes?.collect { latest() } }
    val changes = LocalContext.current.app.receiver.changes
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(changes, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // News comes in bursts, and loading a page is work for a server that is a phone.
            changes.conflate().collect {
                delay(2_000)
                latest()
                delay(8_000)
            }
        }
    }
}

/** For a page that shows what this device has while the server is gone: looks for it now and then, and calls [reload] when it is back. */
@Composable
internal fun ReloadOnline(reload: () -> Unit) {
    val latest by rememberUpdatedState(reload)
    val client = LocalContext.current.app.client
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(client, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch {
                while (true) {
                    delay(15_000)
                    if (!client.online.value) client.knock()
                }
            }
            client.online.collect { if (it) latest() }
        }
    }
}

/**
 * Calls [reload] when the player or another app gives this screen back: positions and watched marks have moved on. The
 * short wait lets the player's last report reach the server first.
 */
@Composable
internal fun ReloadOnReturn(reload: () -> Unit) {
    val latest by rememberUpdatedState(reload)
    val away = remember { booleanArrayOf(false) }
    var returns by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { away[0] = true }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (away[0]) {
            away[0] = false
            returns++
        }
    }
    LaunchedEffect(returns) {
        if (returns > 0) {
            delay(600)
            latest()
        }
    }
}
