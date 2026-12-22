package com.medram.aurelplayer.player

import com.medram.aurelplayer.core.Ear
import com.medram.aurelplayer.core.SpeechMeter
import com.medram.aurelplayer.core.StreamInfo
import com.medram.aurelplayer.core.Talk
import com.medram.aurelplayer.core.Timing
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** How the timing of the chosen subtitles was looked after. */
enum class Sync { NONE, LISTENING, MOVED, RIGHT, UNSURE }

/** Finds out when subtitles have to be shown by listening to when somebody speaks. What was heard of a title is kept for the next ones tried with it. */
internal class SubtitleListener(private val ear: Ear) {
    private val work = Mutex()
    private var title: Pair<UUID, String?>? = null
    private val talk = HashMap<Long, Talk>()

    /** The right timing of [lines] in [s], or null when it is not certain. [heard] is told how far the listening is. */
    suspend fun find(s: StreamInfo, durationMs: Long, lines: List<LongRange>, heard: (Float) -> Unit): Timing? = withContext(Dispatchers.Default) {
        work.withLock {
            val now = s.item.id to s.mediaSourceId
            if (title != now) talk.clear()
            title = now
            Timing.by(lines, durationMs, heard) { from, length ->
                talk[from] ?: SpeechMeter().let { meter ->
                    ear.listen(s.item.id, s.mediaSourceId, from, length, meter::add)
                    Talk(from, meter.curve())
                }.also { talk[from] = it }
            }
        }
    }
}

/** When something is said, going by the subtitles: without what only describes a sound, and as one where lines are shown together. */
internal fun <T> spoken(lines: List<Timed<T>>, text: (T) -> String): List<LongRange> {
    val out = ArrayList<LongRange>()
    for (l in lines) {
        if (l.endMs <= l.startMs || sounds.replace(text(l.value), "").none(Char::isLetter)) continue
        val last = out.lastOrNull()
        if (last != null && l.startMs < last.last) out[out.size - 1] = last.first..maxOf(last.last, l.endMs) else out += l.startMs..l.endMs
    }
    return out
}

/** "[door closes]", "(sighs)", "♪ song ♪". */
private val sounds = Regex("\\[[^]]*]|\\([^)]*\\)|[♪♫#][^♪♫#]*[♪♫#]?")
