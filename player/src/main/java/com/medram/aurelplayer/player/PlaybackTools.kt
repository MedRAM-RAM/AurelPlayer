package com.medram.aurelplayer.player

import com.medram.aurelplayer.core.PlayerFeatures

/** Per-title controls. A running timer survives episode changes, an A–B region does not. */
data class PlaybackTools(
    val repeat: Boolean = false,
    val a: Long? = null,
    val b: Long? = null,
    /** Episodes left before playback stops, this one included; 0 is no limit. */
    val episodes: Int = 0,
    val deadline: Long? = null,
) {
    val sleepAtEnd get() = episodes == 1
    val blocksNext get() = repeat || a != null || sleepAtEnd
    fun mark(pos: Long) = when {
        a == null -> copy(a = pos, repeat = false, episodes = 0)
        b != null -> copy(a = null, b = null)
        pos > a + 500 -> copy(b = pos)
        else -> copy(a = pos)
    }
    /** A negative number counts episodes instead of minutes. */
    fun sleep(minutes: Int, now: Long) = when {
        minutes < 0 -> PlaybackTools(episodes = -minutes)
        minutes == 0 -> copy(deadline = null, episodes = 0)
        else -> copy(deadline = now + minutes * 60_000L, episodes = 0)
    }
    fun toggledRepeat() = copy(repeat = !repeat, a = null, b = null, episodes = 0)
    /** What the next title takes over. */
    fun next() = PlaybackTools(episodes = (episodes - 1).coerceAtLeast(0), deadline = deadline)
    fun expired(now: Long) = deadline?.let { now >= it } == true
    fun loopStart(pos: Long) = if (b != null && pos >= b) a else null
}

data class PictureOptions(
    val adjust: VideoAdjust = VideoAdjust(),
    val shader: Shader = Shader.NONE,
    val aspect: String? = null,
    val deinterlace: Boolean = false,
    val crop: Crop? = null,
    val cropLabel: String? = null,
)

enum class Shortcut(val label: Int) {
    AUDIO(R.string.player_audio), SUBS(R.string.player_subtitles), OPTIONS(R.string.player_options),
    LOCK(R.string.player_lock), NEXT(R.string.player_next), CHAPTERS(R.string.player_chapters),
    EPISODES(R.string.player_episodes), SLEEP(R.string.player_sleep), ROTATE(R.string.player_rotate),
    MINI(R.string.player_minimize);

    companion object {
        val standard = listOf(NEXT, SUBS, AUDIO, EPISODES, OPTIONS, LOCK)
        fun resolve(saved: String): List<Shortcut> {
            val items = saved.split(',').mapNotNull { id -> entries.find { it.name == id } }.distinct()
            return if (items.isEmpty()) standard else if (OPTIONS in items) items else items + OPTIONS
        }
        fun encode(items: List<Shortcut>) = items.joinToString(",") { it.name }
    }
}

internal fun PlayerFeatures.allows(shortcut: Shortcut): Boolean = when (shortcut) {
    Shortcut.LOCK -> lock
    Shortcut.ROTATE -> rotate
    Shortcut.MINI -> minimize
    else -> true
}

/** A preset on a TV only replaces the shortcuts the viewer can edit there. */
internal fun PlayerFeatures.applyPreset(saved: List<Shortcut>, preset: List<Shortcut>): List<Shortcut> {
    val result = preset.filter { allows(it) }.toMutableList()
    saved.forEachIndexed { index, key -> if (!allows(key)) result.add(index.coerceAtMost(result.size), key) }
    return result
}
