package com.medram.aurelplayer.core

import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What a group is told by one of its players. */
interface Crew {
    /** The server's time. */
    fun now(): Long
    fun ready(place: UUID, positionMs: Long)
    fun stalled(place: UUID, positionMs: Long)
    fun excuse(on: Boolean)
}

/** The player underneath: what a [Follower] sees of it and does to it. */
interface Deck {
    val positionMs: Long
    /** Whether it could go on at once, without waiting for the network. */
    val ready: Boolean
    /** Whether it goes on by itself as soon as it can. */
    val playing: Boolean
    /** The title has come to its end. */
    val over: Boolean
    fun play()
    fun pause()
    fun seek(positionMs: Long)
    fun speed(factor: Float)
}

/** Keeps one player where its group is: does what the group is told at the moment it was told for, and evens out what drifts apart. */
class Follower(private val crew: Crew, private val deck: Deck, private val scope: CoroutineScope) {
    private var place: UUID? = null
    /** What the group does now. Null while this device is asked to get ready first. */
    private var cue: Cue? = null
    private var resting = false
    /** The others were told not to wait for this device. */
    private var excused = false
    private var motion: Job? = null
    private var settling: Job? = null
    private var watch: Job? = null
    private var jumpedAt = Long.MIN_VALUE / 2
    private var stallAt: Long? = null
    private var factor = 1f
    private val drifts = ArrayDeque<Long>()

    /** Where the group is now, when it plays. */
    private fun live(cue: Cue): Long = cue.positionMs + (crew.now() - cue.at)

    /** The title at [place] was opened here, paused; or opened anew, as after a change of quality: then the others wait for it. */
    fun opened(place: UUID) {
        if (place == this.place) {
            if (resting) return resume()
            motion?.cancel()
            even(1f)
            crew.stalled(place, deck.positionMs)
            return settle()
        }
        this.place = place
        resting = false
        cue = null
        motion?.cancel()
        even(1f)
        if (watch?.isActive != true) watch = scope.launch { while (isActive) { delay(EVERY_MS); look() } }
        settle()
    }

    /** This device cannot go on, or leaves the screen: the others do not wait for it. */
    fun rest() {
        if (place == null || resting) return
        resting = true
        motion?.cancel()
        settling?.cancel()
        even(1f)
        deck.pause()
        excuse(true)
    }

    fun resume() {
        if (!resting) return
        resting = false
        settle()
    }

    private fun excuse(on: Boolean) {
        if (on == excused) return
        excused = on
        crew.excuse(on)
    }

    /** The line to the group was lost and stands again: the group knows nothing of this device. */
    fun back() {
        excused = false
        if (resting) excuse(true) else if (place != null) settle()
    }

    fun stop() {
        place = null
        cue = null
        resting = false
        excused = false
        motion?.cancel()
        settling?.cancel()
        watch?.cancel()
        even(1f)
    }

    fun on(cue: Cue) {
        // What is said about a title that is not open yet is said again once this device is ready for it.
        if (cue.kind != Cue.Kind.STOP && cue.place != place || place == null) return
        if (cue == this.cue && motion?.isActive == true) return
        this.cue = cue
        if (resting) return
        motion?.cancel()
        when (cue.kind) {
            Cue.Kind.PLAY -> motion = scope.launch { begin(cue) }
            Cue.Kind.PAUSE -> {
                still()
                if (abs(deck.positionMs - cue.positionMs) > NEAR_MS) deck.seek(cue.positionMs)
            }
            Cue.Kind.SEEK -> {
                still()
                this.cue = null
                deck.seek(cue.positionMs)
                settle()
            }
            Cue.Kind.STOP -> still()
        }
    }

    private fun still() {
        even(1f)
        deck.pause()
    }

    private fun even(speed: Float) {
        drifts.clear()
        stallAt = null
        if (speed == factor) return
        factor = speed
        deck.speed(speed)
    }

    private suspend fun untilReady() {
        while (!deck.ready) delay(POLL_MS)
    }

    /** Says so once this device could go on. The answer is what the group does at that moment. */
    private fun settle() {
        settling?.cancel()
        settling = scope.launch {
            if (withTimeoutOrNull(PATIENCE_MS) { untilReady() } == null) {
                excuse(true)
                untilReady()
            }
            excuse(false)
            crew.ready(place ?: return@launch, deck.positionMs)
        }
    }

    private suspend fun begin(cue: Cue) {
        val late = crew.now() - cue.at
        if (deck.playing && deck.ready && late > 0 && abs(deck.positionMs - live(cue)) < LATE_MS) return
        even(1f)
        if (late > LATE_MS) return catchUp(cue)
        if (deck.playing) deck.pause()
        if (abs(deck.positionMs - cue.positionMs) > NEAR_MS) deck.seek(cue.positionMs)
        untilReady()
        val wait = cue.at - crew.now()
        if (wait < -LATE_MS) return catchUp(cue)
        if (wait > 0) delay(wait)
        deck.play()
    }

    /** Waits a little ahead of the group until it comes by. */
    private suspend fun catchUp(cue: Cue) {
        var lead = LEAD_MS
        repeat(4) {
            deck.pause()
            val goal = live(cue) + lead
            deck.seek(goal)
            jumpedAt = crew.now()
            untilReady()
            val early = goal - live(cue)
            if (early >= 0) {
                delay(early)
                deck.play()
                return
            }
            lead += LEAD_MS - early
        }
        deck.play()
    }

    private fun look() {
        val cue = cue
        if (resting || cue?.kind != Cue.Kind.PLAY || motion?.isActive == true || !deck.playing || deck.over) {
            stallAt = null
            return
        }
        val now = crew.now()
        if (!deck.ready) {
            val since = stallAt ?: now.also { stallAt = it }
            if (now - since >= STALL_MS) {
                still()
                crew.stalled(cue.place, deck.positionMs)
                settle()
            }
            return
        }
        stallAt = null
        drifts.addLast(deck.positionMs - live(cue))
        if (drifts.size < SAMPLES) return
        if (drifts.size > SAMPLES) drifts.removeFirst()
        val off = drifts.average()
        when {
            abs(off) > JUMP_MS && now - jumpedAt > REST_MS -> {
                even(1f)
                motion = scope.launch { catchUp(cue) }
            }
            abs(off) > FAST_MS -> steer(if (off > 0) 0.9f else 1.1f)
            abs(off) > DRIFT_MS || factor != 1f && abs(off) > EVEN_MS -> steer(if (off > 0) 0.95f else 1.05f)
            else -> steer(1f)
        }
    }

    private fun steer(speed: Float) {
        if (speed != factor) even(speed)
    }

    private companion object {
        const val EVERY_MS = 250L
        const val POLL_MS = 40L
        const val SAMPLES = 4
        const val NEAR_MS = 250L
        const val LATE_MS = 400L
        const val LEAD_MS = 700L
        const val STALL_MS = 1_000L
        /** The others are not held up longer than this by one device. */
        const val PATIENCE_MS = 30_000L
        const val EVEN_MS = 30.0
        const val DRIFT_MS = 120.0
        const val FAST_MS = 500.0
        const val JUMP_MS = 1_500.0
        const val REST_MS = 10_000L
    }
}
