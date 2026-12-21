package com.medram.aurelplayer.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ok<T>(val value: T) : Load<T>
    data class Fail(val message: String?) : Load<Nothing>
}

class Loaded<T>(val state: Load<T>, val reload: () -> Unit)

/**
 * What the screens loaded, kept for the whole process (newest 64 entries), so going back to a page shows it at once
 * instead of loading it again. Cleared on sign-out.
 */
object ScreenCache {
    class Entry(val value: Any?, val at: Long)

    private val map = object : LinkedHashMap<String, Entry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > 64
    }
    private val objects = object : LinkedHashMap<String, Any>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Any>?) = size > 12
    }

    @Synchronized fun get(key: String): Entry? = map[key]

    @Synchronized fun put(key: String, value: Any?) {
        map[key] = Entry(value, System.currentTimeMillis())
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
