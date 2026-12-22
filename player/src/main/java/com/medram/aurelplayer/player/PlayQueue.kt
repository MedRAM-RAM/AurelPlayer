package com.medram.aurelplayer.player

import com.medram.aurelplayer.core.Picks
import java.util.UUID

/** What to play: a title, from where, and what follows it. */
data class PlayRequest(
    val item: UUID,
    val fromStart: Boolean = false,
    /** Where to begin when another device names the place; it goes before [fromStart]. */
    val startMs: Long? = null,
    /** What the page that starts it already shows, so the player opens with it instead of a black screen. */
    val opening: Opening = Opening(),
    /** Playback stops by itself after this many episodes; 0 is no limit. */
    val episodes: Int = 0,
    /** Titles to play one after the other, [item] among them. Without any, an episode is followed by the next of its series. */
    val queue: List<UUID> = emptyList(),
    val picks: Picks = Picks(),
    /** It starts at its beginning, so what the server shows before a film may come first. */
    val fresh: Boolean = false,
)

/** Titles that play one after the other. One can stand in it twice, so it counts places, not titles. */
data class PlayQueue(val ids: List<UUID> = emptyList(), val at: Int = 0) {
    /** What is still to come. */
    val rest: List<UUID> get() = ids.drop(at + 1)

    /** The queue once [id] plays instead: its next place, or an earlier one. A title from outside ends the queue. */
    fun to(id: UUID): PlayQueue {
        val later = rest.indexOf(id)
        val place = if (later >= 0) at + 1 + later else ids.indexOf(id)
        return if (place >= 0) copy(at = place) else PlayQueue()
    }

    /** The queue with [more] behind it, or right after what is playing. What plays without a queue is its first title. */
    fun plus(more: List<UUID>, playing: UUID, end: Boolean): PlayQueue {
        val all = ids.ifEmpty { listOf(playing) }
        val place = if (end) all.size else at + 1
        return PlayQueue(all.take(place) + more + all.drop(place), at)
    }

    companion object {
        fun of(request: PlayRequest) = PlayQueue(request.queue, request.queue.indexOf(request.item).coerceAtLeast(0))
            .takeIf { request.item in request.queue } ?: PlayQueue()
    }
}
