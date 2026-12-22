package com.medram.aurelplayer.core

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class Passthrough { DEFAULT, OFF }

enum class PlaybackMode { AUTO, DIRECT, TRANSCODE }

/** Which player engine decodes the video. AUTO starts with ExoPlayer and moves to libmpv when it fails or cannot do something. */
enum class EngineChoice { AUTO, EXO, MPV }

/** Which design the home, title and player screens follow. CLASSIC is the interface the app had before 2.3.0. */
enum class Look { STAGE, WALL, INDEX, TONIGHT, CLASSIC }

/** Choices about the app's own screens, kept on the device. */
data class UiSettings(
    val look: Look = Look.STAGE,
    /** The usual bedtime in minutes after midnight, for the tonight look. */
    val bedtime: Int = 23 * 60 + 30,
    /** A bedtime set for one day, as a moment in time; it counts until it has passed. See [Bedtime]. */
    val bedtimeOnce: Long = 0,
    /** The home rows in the viewer's own order, by key; a hidden one has [HIDDEN] in front. Empty is the usual order. */
    val rows: List<String> = emptyList(),
    /** What was searched for, the newest first. */
    val searches: List<String> = emptyList(),
) {
    companion object {
        const val HIDDEN = "-"
    }
}

/** A title this device asked Aurel Server for, remembered until it is there. [had] is how many of its episodes were there before. */
data class Asked(val imdb: String, val series: Boolean, val name: String, val had: Int = 0, val at: Long = 0)

/** How titles are kept on this device for when the server is away. */
data class KeepSettings(
    /** Titles come over Wi-Fi only, or over the home network when the server is on it. */
    val wifiOnly: Boolean = true,
    /** Takes a title away once it was watched to its end. */
    val tidy: Boolean = false,
    /** The folder of the storage they go to, see [Places]; empty is the device's own. */
    val place: String = "",
)

/** Player options kept on the device. */
data class PlayerSettings(
    val playbackMode: PlaybackMode = PlaybackMode.AUTO,
    val maxBitrateMbps: Int = 0, // 0 = no limit
    val cacheMb: Int = 0, // 0 = automatic
    val seekStepSec: Int = 10,
    val gestures: Boolean = true,
    val longPressSpeed: Float = 2f,
    val subtitleSize: Float = 1f,
    val subtitleColor: Long = 0xFFFFFFFF,
    val subtitleBackground: Boolean = false,
    val subtitleBottomPercent: Int = 8,
    val audioLanguage: String = "",
    val subtitleLanguage: String = "",
    val passthrough: Passthrough = Passthrough.DEFAULT,
    val autoSkipSegments: Boolean = false,
    /** Whether the server's intros run before a film that starts at its beginning. */
    val cinemaIntros: Boolean = true,
    val autoNextEpisode: Boolean = true,
    val stillWatchingAfter: Int = 3, // 0 = never ask
    val doviFallback: Boolean = false,
    val engine: EngineChoice = EngineChoice.EXO,
    /** Keep playing the sound when the screen is left (with a notification). */
    val backgroundPlayback: Boolean = false,
    /** Ids of the buttons shown in the player, in order; empty = the default set. */
    val buttons: String = "",
    /** Equalizer gains in dB for the five bands, comma separated; empty = off. */
    val equalizer: String = "",
)

class SettingsStore(private val store: DataStore<Preferences>) {
    private object K {
        val signedOut = booleanPreferencesKey("signed_out")
        val server = stringPreferencesKey("server_url")
        val serverName = stringPreferencesKey("server_name")
        val userId = stringPreferencesKey("user_id")
        val userName = stringPreferencesKey("user_name")
        val token = stringPreferencesKey("token")
        val serverId = stringPreferencesKey("server_id")
        val addresses = stringPreferencesKey("server_addresses")
        val mode = stringPreferencesKey("playback_mode")
        val bitrate = intPreferencesKey("max_bitrate_mbps")
        val cache = intPreferencesKey("cache_mb")
        val seek = intPreferencesKey("seek_step_sec")
        val gestures = booleanPreferencesKey("gestures")
        val speed = floatPreferencesKey("long_press_speed")
        val subSize = floatPreferencesKey("subtitle_size")
        val subColor = longPreferencesKey("subtitle_color")
        val subBg = booleanPreferencesKey("subtitle_background")
        val subBottom = intPreferencesKey("subtitle_bottom")
        val audioLang = stringPreferencesKey("audio_language")
        val subLang = stringPreferencesKey("subtitle_language")
        val passthrough = stringPreferencesKey("passthrough")
        val autoSkip = booleanPreferencesKey("auto_skip_segments")
        val intros = booleanPreferencesKey("cinema_intros")
        val autoNext = booleanPreferencesKey("auto_next")
        val stillWatching = intPreferencesKey("still_watching_after")
        val dovi = booleanPreferencesKey("dovi_fallback")
        val engine = stringPreferencesKey("engine")
        val background = booleanPreferencesKey("background_playback")
        val buttons = stringPreferencesKey("player_buttons")
        val equalizer = stringPreferencesKey("player_equalizer")
        val look = stringPreferencesKey("look")
        val bedtime = intPreferencesKey("bedtime")
        val bedtimeOnce = longPreferencesKey("bedtime_once")
        val rows = stringPreferencesKey("home_rows")
        val searches = stringPreferencesKey("searches")
        val asked = stringPreferencesKey("asked")
        val keepWifi = booleanPreferencesKey("keep_wifi_only")
        val keepTidy = booleanPreferencesKey("keep_tidy")
        val keepPlace = stringPreferencesKey("keep_place")
    }

    val session: Flow<Session?> = store.data.map { p ->
        val url = p[K.server] ?: return@map null
        val token = p[K.token] ?: return@map null
        val id = p[K.userId]?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: return@map null
        Session(
            url, p[K.serverName].orEmpty(), id, p[K.userName].orEmpty(), token,
            serverId = p[K.serverId].orEmpty(),
            addresses = p[K.addresses].orEmpty().split('\n').filter { it.isNotBlank() },
        )
    }

    val player: Flow<PlayerSettings> = store.data.map { p ->
        val d = PlayerSettings()
        PlayerSettings(
            playbackMode = p[K.mode]?.let { runCatching { PlaybackMode.valueOf(it) }.getOrNull() } ?: d.playbackMode,
            maxBitrateMbps = p[K.bitrate] ?: d.maxBitrateMbps,
            cacheMb = p[K.cache] ?: d.cacheMb,
            seekStepSec = p[K.seek] ?: d.seekStepSec,
            gestures = p[K.gestures] ?: d.gestures,
            longPressSpeed = p[K.speed] ?: d.longPressSpeed,
            subtitleSize = p[K.subSize] ?: d.subtitleSize,
            subtitleColor = p[K.subColor] ?: d.subtitleColor,
            subtitleBackground = p[K.subBg] ?: d.subtitleBackground,
            subtitleBottomPercent = p[K.subBottom] ?: d.subtitleBottomPercent,
            audioLanguage = p[K.audioLang] ?: d.audioLanguage,
            subtitleLanguage = p[K.subLang] ?: d.subtitleLanguage,
            passthrough = p[K.passthrough]?.let { runCatching { Passthrough.valueOf(it) }.getOrNull() } ?: d.passthrough,
            autoSkipSegments = p[K.autoSkip] ?: d.autoSkipSegments,
            cinemaIntros = p[K.intros] ?: d.cinemaIntros,
            autoNextEpisode = p[K.autoNext] ?: d.autoNextEpisode,
            stillWatchingAfter = p[K.stillWatching] ?: d.stillWatchingAfter,
            doviFallback = p[K.dovi] ?: d.doviFallback,
            engine = p[K.engine]?.let { runCatching { EngineChoice.valueOf(it) }.getOrNull() } ?: d.engine,
            buttons = p[K.buttons] ?: d.buttons,
            equalizer = p[K.equalizer] ?: d.equalizer,
            backgroundPlayback = p[K.background] ?: d.backgroundPlayback,
        )
    }

    val ui: Flow<UiSettings> = store.data.map { p ->
        val d = UiSettings()
        UiSettings(
            look = p[K.look]?.let { runCatching { Look.valueOf(it) }.getOrNull() } ?: d.look,
            bedtime = p[K.bedtime]?.coerceIn(0, 24 * 60 - 1) ?: d.bedtime,
            bedtimeOnce = p[K.bedtimeOnce] ?: d.bedtimeOnce,
            rows = p[K.rows].lines(),
            searches = p[K.searches].lines(),
        )
    }

    val keep: Flow<KeepSettings> = store.data.map { p ->
        val d = KeepSettings()
        KeepSettings(p[K.keepWifi] ?: d.wifiOnly, p[K.keepTidy] ?: d.tidy, p[K.keepPlace] ?: d.place)
    }

    suspend fun updateKeep(change: (KeepSettings) -> KeepSettings) {
        val next = change(keep.first())
        store.edit { p ->
            p[K.keepWifi] = next.wifiOnly
            p[K.keepTidy] = next.tidy
            p[K.keepPlace] = next.place
        }
    }

    val asked: Flow<List<Asked>> = store.data.map { p ->
        p[K.asked].lines().mapNotNull { line ->
            val part = line.split('\t', limit = 5)
            if (part.size < 5) null else Asked(part[0], part[1] == "series", part[4], part[2].toIntOrNull() ?: 0, part[3].toLongOrNull() ?: 0)
        }
    }

    suspend fun updateAsked(change: (List<Asked>) -> List<Asked>) {
        val next = change(asked.first())
        store.edit { p ->
            p[K.asked] = next.joinToString("\n") { listOf(it.imdb, if (it.series) "series" else "movie", it.had, it.at, it.name.replace(breaks, " ")).joinToString("\t") }
        }
    }

    suspend fun currentSession(): Session? = session.first()

    suspend fun currentUi(): UiSettings = ui.first()

    suspend fun updateUi(change: (UiSettings) -> UiSettings) {
        val next = change(currentUi())
        store.edit { p ->
            p[K.look] = next.look.name
            p[K.bedtime] = next.bedtime
            p[K.bedtimeOnce] = next.bedtimeOnce
            p[K.rows] = next.rows.joinToString("\n")
            p[K.searches] = next.searches.joinToString("\n")
        }
    }

    private val breaks = Regex("\\s+")

    private fun String?.lines(): List<String> = this?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()

    suspend fun currentPlayer(): PlayerSettings = player.first()

    suspend fun allowAutoLogin(): Boolean = store.data.first()[K.signedOut] != true

    suspend fun saveSession(s: Session) {
        store.edit { p ->
            p.remove(K.signedOut)
            p[K.server] = s.serverUrl
            p[K.serverName] = s.serverName
            p[K.userId] = s.userId.toString()
            p[K.userName] = s.userName
            p[K.token] = s.token
            p[K.serverId] = s.serverId
            p[K.addresses] = s.addresses.joinToString("\n")
        }
    }

    suspend fun clearSession() {
        store.edit { p ->
            p[K.signedOut] = true
            p.remove(K.server)
            p.remove(K.serverName)
            p.remove(K.userId)
            p.remove(K.userName)
            p.remove(K.token)
            p.remove(K.serverId)
            p.remove(K.addresses)
            // The next account must not see what this one looked for or asked for.
            p.remove(K.searches)
            p.remove(K.asked)
        }
    }

    suspend fun updatePlayer(change: (PlayerSettings) -> PlayerSettings) {
        val next = change(currentPlayer())
        store.edit { p ->
            p[K.mode] = next.playbackMode.name
            p[K.bitrate] = next.maxBitrateMbps
            p[K.cache] = next.cacheMb
            p[K.seek] = next.seekStepSec
            p[K.gestures] = next.gestures
            p[K.speed] = next.longPressSpeed
            p[K.subSize] = next.subtitleSize
            p[K.subColor] = next.subtitleColor
            p[K.subBg] = next.subtitleBackground
            p[K.subBottom] = next.subtitleBottomPercent
            p[K.audioLang] = next.audioLanguage
            p[K.subLang] = next.subtitleLanguage
            p[K.passthrough] = next.passthrough.name
            p[K.autoSkip] = next.autoSkipSegments
            p[K.intros] = next.cinemaIntros
            p[K.autoNext] = next.autoNextEpisode
            p[K.stillWatching] = next.stillWatchingAfter
            p[K.dovi] = next.doviFallback
            p[K.engine] = next.engine.name
            p[K.buttons] = next.buttons
            p[K.equalizer] = next.equalizer
            p[K.background] = next.backgroundPlayback
        }
    }
}
