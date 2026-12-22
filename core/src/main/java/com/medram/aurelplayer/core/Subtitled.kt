package com.medram.aurelplayer.core

import java.util.UUID
import org.jellyfin.sdk.model.api.SubtitlePlaybackMode
import org.jellyfin.sdk.model.api.UserConfiguration

/** What was chosen last for the subtitles of a title, with enough about it to find it again when the numbers have moved. */
data class Subtitled(
    /** Its number on the server, [Picks.NO_SUBTITLE] for none at all. */
    val index: Int? = null,
    val language: String? = null,
    val label: String = "",
    val forced: Boolean = false,
    /** A file of this device. */
    val file: String? = null,
    /** How it was brought in time with the sound: this much later, and this much longer. */
    val offsetMs: Long = 0,
    val stretch: Double = 1.0,
    /** Its timing was looked after, by the viewer or by listening, even where nothing had to be changed. */
    val timed: Boolean = false,
    /** Chosen while the server was away, which still has the one before. */
    val untold: Boolean = false,
) {
    val isNone: Boolean get() = index == Picks.NO_SUBTITLE

    internal fun line(user: UUID, id: UUID): String =
        listOf(key(user, id), index ?: "", language.orEmpty(), if (forced) 1 else 0, file.orEmpty(), offsetMs, stretch, if (timed) 1 else 0, if (untold) 1 else 0, label)
            .joinToString("\t") { it.toString().replace(breaks, " ") }

    companion object {
        /** How many choices are kept, the newest ones. */
        internal const val KEPT = 400
        private val breaks = Regex("[\\t\\n\\r]+")

        internal fun key(user: UUID, id: UUID) = "$user/$id"

        internal fun read(line: String): Subtitled? {
            val part = line.split('\t', limit = 10).takeIf { it.size == 10 } ?: return null
            return Subtitled(
                part[1].toIntOrNull(), part[2].ifEmpty { null }, part[9], part[3] == "1", part[4].ifEmpty { null }, part[5].toLongOrNull() ?: 0, part[6].toDoubleOrNull() ?: 1.0, part[7] == "1", part[8] == "1",
            )
        }
    }
}

/** What an account on the server says about languages. An Aurel server sets it for everyone who uses it. */
data class Habits(
    val audio: String? = null,
    val subtitle: String? = null,
    val mode: Mode = Mode.DEFAULT,
    /** Whether the server keeps the subtitle chosen last for each title. */
    val remembers: Boolean = true,
) {
    enum class Mode { DEFAULT, ALWAYS, FORCED, NONE, SMART }

    companion object {
        internal fun of(c: UserConfiguration) = Habits(
            c.audioLanguagePreference?.ifBlank { null }, c.subtitleLanguagePreference?.ifBlank { null },
            when (c.subtitleMode) {
                SubtitlePlaybackMode.ALWAYS -> Mode.ALWAYS
                SubtitlePlaybackMode.ONLY_FORCED -> Mode.FORCED
                SubtitlePlaybackMode.NONE -> Mode.NONE
                SubtitlePlaybackMode.SMART -> Mode.SMART
                else -> Mode.DEFAULT
            },
            c.rememberSubtitleSelections,
        )
    }
}
