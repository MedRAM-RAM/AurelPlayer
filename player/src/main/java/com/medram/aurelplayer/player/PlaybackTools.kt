package com.medram.aurelplayer.player

/** Per-title controls. A running timer survives episode changes, an A–B region does not. */
data class PlaybackTools(
    val repeat: Boolean = false,
    val a: Long? = null,
    val b: Long? = null,
    val sleepAtEnd: Boolean = false,
    val deadline: Long? = null,
) {
    val blocksNext get() = repeat || a != null || sleepAtEnd
    fun mark(pos: Long) = when {
        a == null -> copy(a = pos, repeat = false, sleepAtEnd = false)
        b != null -> copy(a = null, b = null)
        pos > a + 500 -> copy(b = pos)
        else -> copy(a = pos)
    }
    fun sleep(minutes: Int, now: Long) = when {
        minutes < 0 -> PlaybackTools(sleepAtEnd = true)
        minutes == 0 -> copy(deadline = null, sleepAtEnd = false)
        else -> copy(deadline = now + minutes * 60_000L, sleepAtEnd = false)
    }
    fun toggledRepeat() = copy(repeat = !repeat, a = null, b = null, sleepAtEnd = false)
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
        val standard = listOf(AUDIO, SUBS, OPTIONS, LOCK, NEXT)
        fun resolve(saved: String): List<Shortcut> {
            val items = saved.split(',').mapNotNull { id -> entries.find { it.name == id } }.distinct()
            return if (items.isEmpty()) standard else if (OPTIONS in items) items else items + OPTIONS
        }
        fun encode(items: List<Shortcut>) = items.joinToString(",") { it.name }
    }
}
