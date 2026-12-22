package com.medram.aurelplayer.core

/** A player made of a clock. It needs [slow] to be ready after a jump, and its own clock may run a little off. */
internal class FakeDeck(private val clock: () -> Long, var slow: Long = 300, private val pace: Double = 1.0) : Deck {
    private var from = 0L
    private var since = clock()
    private var free = clock() + slow
    private var factor = 1f
    val jumps = mutableListOf<Long>()
    val speeds = mutableListOf<Float>()

    override var playing = false
        private set

    override val ready: Boolean get() = clock() >= free
    override val over = false

    override val positionMs: Long get() = if (playing) from + ((clock() - maxOf(since, free)).coerceAtLeast(0) * factor * pace).toLong() else from

    private fun mark(position: Long = positionMs) {
        from = position
        since = clock()
    }

    override fun play() { mark(); playing = true }
    override fun pause() { mark(); playing = false }

    override fun seek(positionMs: Long) {
        mark(positionMs)
        free = clock() + slow
        jumps += positionMs
    }

    override fun speed(factor: Float) {
        mark()
        this.factor = factor
        speeds += factor
    }

    /** The network gives nothing for [ms]. */
    fun starve(ms: Long) {
        mark()
        free = clock() + ms
    }
}
