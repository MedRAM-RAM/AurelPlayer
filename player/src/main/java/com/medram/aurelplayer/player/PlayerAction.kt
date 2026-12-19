package com.medram.aurelplayer.player

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector

/** A button of the player's button row. [cap] hides it for engines that cannot do it. */
enum class PlayerAction(
    val id: String,
    val icon: ImageVector,
    @StringRes val label: Int,
    val cap: Cap? = null,
    val defaultOn: Boolean = true,
) {
    AUDIO("audio", AurelIcons.Audio, R.string.player_audio),
    SUBTITLES("subs", AurelIcons.Subtitles, R.string.player_subtitles),
    SPEED("speed", AurelIcons.Forward, R.string.player_speed),
    ASPECT("aspect", AurelIcons.AspectRatio, R.string.player_display),
    REPEAT("repeat", AurelIcons.Repeat, R.string.player_repeat),
    SLEEP("sleep", AurelIcons.Timer, R.string.player_sleep),
    AB("ab", AurelIcons.Replay, R.string.player_ab),
    CHAPTERS("chapters", AurelIcons.Bookmark, R.string.player_chapters),
    EPISODES("episodes", AurelIcons.List, R.string.player_episodes),
    SUB_DELAY("subdelay", AurelIcons.Subtitles, R.string.player_sub_delay, Cap.SUBTITLE_DELAY),
    AUDIO_DELAY("audiodelay", AurelIcons.Audio, R.string.player_audio_delay, Cap.AUDIO_DELAY),
    BOOST("boost", AurelIcons.Volume, R.string.player_boost, Cap.VOLUME_BOOST),
    PICTURE("picture", AurelIcons.Tune, R.string.player_picture, Cap.VIDEO_ADJUST),
    EQUALIZER("eq", AurelIcons.Equalizer, R.string.player_equalizer, Cap.EQUALIZER),
    CROP("crop", AurelIcons.Crop, R.string.player_crop, Cap.CROP),
    SHADERS("shaders", AurelIcons.Sparkle, R.string.player_shaders, Cap.SHADERS),
    FRAME("frame", AurelIcons.SkipNext, R.string.player_frame_step, Cap.FRAME_STEP, defaultOn = false),
    ROTATE("rotate", AurelIcons.Rotate, R.string.player_rotate),
    MINIMIZE("mini", AurelIcons.Down, R.string.player_minimize),
    PIP("pip", AurelIcons.Pip, R.string.player_pip),
    LOCK("lock", AurelIcons.Lock, R.string.player_lock),
    SCREENSHOT("shot", AurelIcons.Camera, R.string.player_screenshot, Cap.SCREENSHOT),
    AUDIO_ONLY("audioonly", AurelIcons.Headphones, R.string.player_audio_only),
    STATS("stats", AurelIcons.Info, R.string.player_stats),
    ENGINE("engine", AurelIcons.Swap, R.string.player_engine),
    EXTERNAL("external", AurelIcons.External, R.string.player_external, defaultOn = false),
    SETTINGS("settings", AurelIcons.Settings, R.string.player_options);

    companion object {
        /** The buttons to show, in order: the saved list, or every default button. */
        fun resolve(saved: String): List<PlayerAction> {
            val ids = saved.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            if (ids.isEmpty()) return entries.filter { it.defaultOn }
            return ids.mapNotNull { id -> entries.firstOrNull { it.id == id } }.distinct()
        }

        fun serialize(list: List<PlayerAction>): String = list.joinToString(",") { it.id }
    }
}
