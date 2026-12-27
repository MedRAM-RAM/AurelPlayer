package com.medram.aurelplayer.core.cast

import com.medram.aurelplayer.core.Ability
import com.medram.aurelplayer.core.Addresses
import com.medram.aurelplayer.core.Device
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.JellyfinClient
import com.medram.aurelplayer.core.LocalNetworks
import com.medram.aurelplayer.core.NowPlaying
import com.medram.aurelplayer.core.Order
import com.medram.aurelplayer.core.Picks
import com.medram.aurelplayer.core.PlayerSettings
import com.medram.aurelplayer.core.Segment
import com.medram.aurelplayer.core.Segments
import com.medram.aurelplayer.core.StreamInfo
import java.io.IOException
import java.net.Socket
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What a Chromecast or DLNA screen shows for this device. While it is [opening] it may still turn out that it cannot. */
data class Show(val device: Device, val opening: Boolean, val compatible: Boolean = false)

class ServerUnreachable : IOException("Media server unavailable")

internal class Failures {
    private var count = 0
    private var first = 0L
    fun reset() { count = 0 }
    fun failed(now: Long): Boolean {
        if (count++ == 0) first = now
        return count >= 3 && now - first >= 10_000
    }
}

/** The screen cannot show the title, not even as the server made it for it. */
class CannotShow : Exception("The screen cannot show it")

/**
 * Has a screen without the app play from the library: sends it one title after the other, does what it is asked to, and tells the
 * server how far it is, which no such screen does by itself.
 */
class Casting(
    private val client: JellyfinClient, private val nets: LocalNetworks, private val scope: CoroutineScope,
    private val settings: () -> PlayerSettings,
    /** The sound and the subtitle a title begins with when nobody picked any. */
    private val usual: suspend (StreamInfo) -> Picks,
    /** The way to a screen. */
    private val beam: (Screen) -> Beam = { screen ->
        if (screen.tongue == Tongue.DLNA) Dlna(screen.renderer!!, Soap(nets))
        else Chromecast { Chromecast.socket(screen.host, screen.port, nets.networkFor(screen.host)?.socketFactory?.createSocket() ?: Socket()) }
    },
) {
    private val _now = MutableStateFlow<Show?>(null)
    val now: StateFlow<Show?> = _now.asStateFlow()
    @Volatile private var work: Work? = null
    val failures = kotlinx.coroutines.flow.MutableSharedFlow<Exception>(extraBufferCapacity = 4)

    fun departed(id: String) {
        val current = work?.takeIf { it.screen.id == id } ?: return
        current.departed = true
        current.job.cancel()
    }

    /** Checks that the receiver responds, without stopping or starting its media. */
    suspend fun connect(screen: Screen) {
        suspend fun probe() {
            val connection = beam(screen)
            try { connection.probe() } finally { connection.close() }
        }
        if (screen.tongue == Tongue.CAST) retryTimeout { probe() } else probe()
    }

    /** Plays on [screen] and comes back once the film runs there. What goes wrong until then is thrown. */
    suspend fun play(screen: Screen, first: Item, order: Order.Play, compatible: Boolean = false) {
        val before = work
        // A screen that is in use takes the next title without being closed first.
        if (before != null && before.screen.id == screen.id && before.running.isCompleted && before.job.isActive) return send(order)
        work = null
        before?.job?.cancelAndJoin()
        val next = Work(screen, first, order, compatible)
        work = next
        next.job.start()
        next.running.await()
    }

    /** Does what is asked of the screen in use. */
    suspend fun send(order: Order) {
        val at = work ?: return
        // Nobody waits for a title that is not wanted any more.
        if (order == Order.Stop) return end()
        val ask = Ask(order)
        at.asks.send(ask)
        ask.done.await()
    }

    /** Stops the film on the screen and lets go of it. */
    suspend fun end() {
        val at = work ?: return
        work = null
        at.job.cancelAndJoin()
    }

    private class Ask(val order: Order) { val done = CompletableDeferred<Unit>() }

    /** One screen, from the first title sent to it until it is let go. Everything happens in [job], one after the other. */
    private inner class Work(val screen: Screen, first: Item, order: Order.Play, compatible: Boolean) {
        @Volatile var departed = false
        val asks = Channel<Ask>(Channel.UNLIMITED)
        val running = CompletableDeferred<Unit>()
        private val beam = this@Casting.beam(screen)
        private var ids: List<UUID> = order.items
        private var at = order.first.coerceIn(0, (ids.size - 1).coerceAtLeast(0))
        private var item = first
        private var picks = order.picks
        private var start = order.positionMs ?: first.positionMs
        private var feed: Feed? = null
        private var media: LocalMedia? = null
        private var told = Told(Stage.WAITING)
        private var burn = false
        /** The screen turned down what it said it knows, so it gets the plainest there is. */
        private var careful = compatible
        private var toldAt = 0L
        /** The part the film was in at the last look, so that it is passed over once. */
        private var skipped: Segment? = null
        /** How many titles followed by themselves since somebody last touched the remote. */
        private var alone = 0

        val job: Job = scope.launch(start = CoroutineStart.LAZY) {
            var stopped = true
            try {
                show(opening = true)
                open(start)
                running.complete(Unit)
                stopped = watch()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                castLog("Playback stopped", e)
                if (!running.completeExceptionally(e)) failures.tryEmit(e)
            } finally {
                withContext(NonCancellable) {
                    closeMedia()
                    withTimeoutOrNull(6_000) {
                        report(over = true)
                        // A screen that somebody else took is none of ours.
                        if (stopped && !departed) quietly { beam.stop() }
                    }
                    beam.close()
                }
                running.completeExceptionally(if (departed) IOException("Device left") else CancellationException("Let go"))
                while (true) (asks.tryReceive().getOrNull() ?: break).done.complete(Unit)
                if (work === this@Work || work == null) {
                    work = null
                    _now.value = null
                }
            }
        }

        private fun position() = told.positionMs + (feed?.skippedMs ?: 0)

        private fun show(opening: Boolean = told.stage == Stage.WAITING) {
            val s = feed?.stream
            val playing = NowPlaying(
                item, if (feed == null) start else position(), paused = told.stage != Stage.PLAYING, volume = told.volume, muted = told.muted, audio = feed?.audio, subtitle = feed?.subtitle,
                sounds = s?.audio.orEmpty(), subtitles = s?.subtitles.orEmpty(), version = s?.mediaSourceId, burned = feed?.burned == true,
                segment = s?.let { Segments.active(it.segments, position()) },
            )
            val can = if (told.volume == null && feed != null) screen.device.can - Ability.VOLUME else screen.device.can
            _now.value = Show(screen.device.copy(playing = playing, can = can), opening, careful)
        }

        private suspend fun closeMedia() = withContext(Dispatchers.IO) {
            media?.close()
            media = null
        }

        private suspend fun forScreen(reel: Reel): Reel {
            val session = client.session ?: throw IOException("Signed out")
            if (!session.isAurelLink || !Addresses.isLoopback(Addresses.host(session.serverUrl))) return reel
            return withContext(Dispatchers.IO) {
                val local = nets.addressTo(screen.host)
                val serving = LocalMedia(local, screen.host, session.serverUrl, client.authHeader())
                media = serving
                serving.publish(reel, screen.renderer)
            }
        }

        /** Sends the title from [fromMs] on and waits until it runs. What the screen turns down is sent again in the plainest form. */
        private suspend fun open(fromMs: Long) {
            report(over = true)
            feed = null
            start = fromMs
            while (true) {
                closeMedia()
                val next = try { client.feed(ids[at], screen, settings(), picks, fromMs, careful, burn, usual) }
                catch (e: IOException) { castLog("Media server", e); throw ServerUnreachable() }
                item = next.stream.item
                told = Told(Stage.WAITING, next.reel.startMs, told.volume, told.muted)
                val reel = forScreen(next.reel)
                feed = next
                show(opening = true)
                val started = try {
                    if (screen.tongue == Tongue.CAST) retryTimeout { beam.load(reel) } else beam.load(reel)
                    begins()
                } catch (e: Unwilling) {
                    castLog("Media refused", e)
                    false
                } catch (e: java.io.InterruptedIOException) {
                    castLog("Start timeout", e)
                    false
                }
                if (started) break
                if (media?.unavailable == true) throw ServerUnreachable()
                feed = null
                if (careful) throw CannotShow()
                careful = true
            }
            // Turning to another sound or subtitle later begins with what this title has now.
            picks = Picks(feed!!.stream.mediaSourceId, feed!!.audio, feed!!.subtitle ?: Picks.NO_SUBTITLE, picks.timing?.takeIf { picks.subtitle == feed!!.subtitle })
            show()
            report(began = true)
        }

        /** False when the screen cannot show it. */
        private suspend fun begins(): Boolean = withTimeoutOrNull(OPENING_MS) {
            while (true) {
                told = beam.told()
                when (told.stage) {
                    Stage.PLAYING, Stage.PAUSED, Stage.ENDED -> return@withTimeoutOrNull true
                    Stage.FAILED -> return@withTimeoutOrNull false
                    Stage.GONE, Stage.STOPPED -> throw IOException("The screen went to something else")
                    Stage.WAITING -> delay(LOOK_MS)
                }
            }
            @Suppress("UNREACHABLE_CODE") false
        } ?: false

        /** Follows the film to its end. False when the screen went over to something else by itself. */
        private suspend fun watch(): Boolean {
            val silent = Failures()
            while (true) {
                val ask = withTimeoutOrNull(LOOK_MS) { asks.receive() }
                if (ask != null) try {
                    alone = 0
                    follow(ask.order)
                    ask.done.complete(Unit)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ask.done.completeExceptionally(e)
                    // Without a title nothing is left to follow.
                    if (feed == null) throw e
                }
                try {
                    told = beam.told()
                    silent.reset()
                } catch (e: IOException) {
                    castLog("Receiver status", e)
                    if (silent.failed(System.nanoTime() / 1_000_000)) {
                        departed = true
                        throw e
                    }
                    continue
                }
                val end = item.runtimeMs ?: 0
                val over = told.stage == Stage.ENDED || told.stage == Stage.STOPPED && end > 0 && position() > end - NEARLY_MS
                when {
                    over -> {
                        if (end > 0) told = told.copy(positionMs = end - feed!!.skippedMs)
                        if (!goOn()) return true
                    }
                    told.stage == Stage.GONE || told.stage == Stage.STOPPED -> return false
                    told.stage == Stage.FAILED -> if (careful) throw CannotShow() else {
                        careful = true
                        open(position())
                    }
                    else -> {
                        val part = Segments.active(feed!!.stream.segments, position())
                        if (part != null && part != skipped && told.stage == Stage.PLAYING && settings().autoSkipSegments) go(part.endMs)
                        skipped = part
                        report()
                    }
                }
                show()
            }
        }

        /** The next title by itself, for as long as the player on this device would do the same. */
        private suspend fun goOn(): Boolean {
            val s = settings()
            if (at + 1 >= ids.size || !s.autoNextEpisode || s.stillWatchingAfter > 0 && alone >= s.stillWatchingAfter) return false
            alone++
            turn(at + 1)
            return true
        }

        private suspend fun turn(to: Int, fromMs: Long? = null, with: Picks = Picks()) {
            report(over = true)
            feed = null
            at = to
            // Another title has other tracks, and what one could not show says nothing of the next.
            picks = with
            burn = false
            careful = false
            told = Told(Stage.WAITING, 0, told.volume, told.muted)
            item = client.item(ids[at])
            start = fromMs ?: if (item.played) 0 else item.positionMs
            show(opening = true)
            open(start)
        }

        private suspend fun follow(order: Order) {
            val now = feed ?: return
            when (order) {
                Order.Pause -> beam.pause()
                Order.Resume -> beam.play()
                Order.Toggle -> if (told.stage == Stage.PAUSED) beam.play() else beam.pause()
                is Order.Seek -> go(order.positionMs)
                Order.Rewind -> go(position() - settings().seekStepSec * 1000L)
                Order.Forward -> go(position() + settings().seekStepSec * 1000L)
                is Order.Volume -> beam.volume(order.percent)
                is Order.VolumeStep -> beam.volume(((told.volume ?: 50) + if (order.up) 5 else -5).coerceIn(0, 100))
                is Order.Mute -> beam.mute(order.on ?: !told.muted)
                is Order.Audio -> if (order.index != now.audio) {
                    picks = picks.copy(audio = order.index)
                    open(position())
                }
                is Order.Subtitle -> subtitle(now, order.index.takeIf { it >= 0 })
                is Order.Burn -> if (order.on != burn) {
                    burn = order.on
                    if (now.subtitle != null) open(position())
                }
                Order.Next -> if (at + 1 < ids.size) turn(at + 1)
                // As on any player: first back to where the title begins, then to the one before.
                Order.Previous -> if (at > 0 && position() < BEGINNING_MS) turn(at - 1) else go(0)
                is Order.Queue -> ids = if (order.end) ids + order.items else ids.take(at + 1) + order.items + ids.drop(at + 1)
                is Order.Play -> {
                    ids = order.items
                    turn(order.first.coerceIn(0, ids.size - 1), order.positionMs, order.picks)
                }
                else -> Unit
            }
        }

        private suspend fun go(toMs: Long) {
            val to = toMs.coerceIn(0, item.runtimeMs?.takeIf { it > 0 } ?: Long.MAX_VALUE)
            // What the server makes meanwhile has no other places to go to: it is made anew from there.
            if (feed!!.free) beam.seek(to) else open(to)
        }

        private suspend fun subtitle(now: Feed, index: Int?) {
            if (index == now.subtitle) return
            picks = picks.copy(subtitle = index ?: Picks.NO_SUBTITLE, timing = null)
            val drawn = index == null || now.reel.lines.any { it.index == index }
            if (!now.burned && drawn && beam.lines(index)) feed = Feed(now.stream, now.reel, now.audio, index, false, now.skippedMs)
            else {
                val paused = told.stage == Stage.PAUSED
                val fresh = try { beam.told() } catch (_: IOException) { told }
                if (fresh.stage == Stage.PAUSED || fresh.stage == Stage.PLAYING) told = fresh
                open(position())
                if (paused) beam.pause()
            }
        }

        /** Tells the server, now and then or because something [began] or is [over]. */
        private suspend fun report(began: Boolean = false, over: Boolean = false) {
            val now = feed ?: return
            val clock = System.nanoTime() / 1_000_000
            if (!began && !over && clock - toldAt < REPORT_MS) return
            toldAt = clock
            val at = position()
            when {
                over -> client.reportStop(now.stream, at)
                began -> client.reportStart(now.stream, at, now.audio, now.subtitle, told.volume)
                else -> client.reportProgress(now.stream, at, told.stage != Stage.PLAYING, now.audio, now.subtitle, told.volume)
            }
        }
    }

    private suspend fun quietly(block: suspend () -> Unit) = try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { castLog("Playback cleanup", e) }

    private companion object {
        const val LOOK_MS = 2_000L
        const val OPENING_MS = 45_000L
        const val REPORT_MS = 10_000L
        /** This close to its end a title counts as seen to it. */
        const val NEARLY_MS = 15_000L
        const val BEGINNING_MS = 10_000L
    }
}
