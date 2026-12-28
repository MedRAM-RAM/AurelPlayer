package com.medram.aurelplayer.core

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

enum class Passthrough { DEFAULT, OFF }

enum class PlaybackMode { AUTO, DIRECT, TRANSCODE }

/** Which player engine decodes the video. AUTO starts with ExoPlayer and moves to libmpv when it fails or cannot do something. */
enum class EngineChoice { AUTO, EXO, MPV }

/** Which design the home, title and player screens follow. CLASSIC is the interface the app had before 2.3.0. */
enum class Look { WALL, INDEX, CLASSIC }

/** What keeps a subtitle readable on a bright picture. */
enum class SubtitleEdge { OUTLINE, SHADOW, NONE }

/** The fonts that come with the app, each for Arabic and for every language in Latin letters; the last is the device's own. */
enum class Face { NASKH, AUREL, CAIRO, TAJAWAL, ALMARAI, KUFI, READEX, VAZIR, AMIRI, DEVICE }

/** Choices about the app's own screens, kept on the device. */
data class UiSettings(
    val look: Look = Look.CLASSIC,
    /** A design the player alone was given before 2.14.01; its fonts and pieces are where [player] starts from. */
    val playerLook: Look? = null,
    /** The home rows in the viewer's own order, by key; a hidden one has [HIDDEN] in front. Empty is the usual order. */
    val rows: List<String> = emptyList(),
    /** What was searched for, the newest first. */
    val searches: List<String> = emptyList(),
    /** The logo unfolds when the app is started. */
    val opening: Boolean = true,
    /** Episodes nobody has seen yet show a blurred picture and no story. */
    val veil: Boolean = false,
    /** The font of the app's own words; null leaves it to the design. */
    val face: Face? = null,
    /** The pieces chosen for the player; null as long as it goes along with the design. */
    val player: PlayerParts? = null,
    /** The pieces of the pages, the bar and the libraries. */
    val app: AppParts = AppParts(),
) {
    /** The design the player takes its fonts from. */
    val inPlayer: Look get() = playerLook ?: look

    /** Whether the player has left the design of the app. */
    val ownPlayer: Boolean get() = player != null || playerLook != null && playerLook != look

    val parts: PlayerParts get() = player ?: PlayerParts.of(inPlayer)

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
    /** Whether a finger on the timeline only shows the place, and a tap on what it shows goes there. */
    val seekPictures: Boolean = true,
    /** The same on every device, whatever font its maker put there. */
    val subtitleFace: Face = Face.NASKH,
    val subtitleSize: Float = 1f,
    val subtitleColor: Long = 0xFFFFFFFF,
    val subtitleBackground: Boolean = false,
    /** How dense the box behind the subtitles is, in percent. */
    val subtitleBoxPercent: Int = 65,
    val subtitleEdge: SubtitleEdge = SubtitleEdge.OUTLINE,
    val subtitleBold: Boolean = false,
    val subtitleBottomPercent: Int = 8,
    val audioLanguage: String = "",
    val subtitleLanguage: String = "",
    val passthrough: Passthrough = Passthrough.DEFAULT,
    val autoSkipSegments: Boolean = false,
    /** Whether the player listens for intros and credits the server knows nothing of. */
    val findIntros: Boolean = true,
    /** Whether subtitles that came without the file are brought in time with what is said, at once and without asking. */
    val syncSubtitles: Boolean = true,
    /** Whether the server's intros run before a film that starts at its beginning. */
    val cinemaIntros: Boolean = true,
    val autoNextEpisode: Boolean = true,
    val stillWatchingAfter: Int = 3, // 0 = never ask
    val doviFallback: Boolean = false,
    /** Whether a television changes to the film's own number of pictures in a second. */
    val matchRate: Boolean = false,
    val engine: EngineChoice = EngineChoice.EXO,
    /** Keep playing the sound when the screen is left (with a notification). */
    val backgroundPlayback: Boolean = false,
    /** Ids of the buttons shown in the player, in order; empty = the default set. */
    val buttons: String = "",
    /** Equalizer gains in dB for the five bands, comma separated; empty = off. */
    val equalizer: String = "",
    /** Whether the server is told what is watched on this device: where a title was left, and that it was seen. */
    val history: Boolean = true,
)

class SettingsStore(private val store: DataStore<Preferences>) {
    private object K {
        val signedOut = booleanPreferencesKey("signed_out")
        val accounts = stringPreferencesKey("accounts")
        val asksWho = booleanPreferencesKey("asks_who")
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
        val subFace = stringPreferencesKey("subtitle_face")
        val subSize = floatPreferencesKey("subtitle_size")
        val subColor = longPreferencesKey("subtitle_color")
        val subBg = booleanPreferencesKey("subtitle_background")
        val subBox = intPreferencesKey("subtitle_box")
        val subEdge = stringPreferencesKey("subtitle_edge")
        val subBold = booleanPreferencesKey("subtitle_bold")
        val history = booleanPreferencesKey("history")
        val subBottom = intPreferencesKey("subtitle_bottom")
        val audioLang = stringPreferencesKey("audio_language")
        val subLang = stringPreferencesKey("subtitle_language")
        val passthrough = stringPreferencesKey("passthrough")
        val autoSkip = booleanPreferencesKey("auto_skip_segments")
        val findIntros = booleanPreferencesKey("find_intros")
        val seekPictures = booleanPreferencesKey("seek_pictures")
        val syncSubtitles = booleanPreferencesKey("sync_subtitles")
        val intros = booleanPreferencesKey("cinema_intros")
        val autoNext = booleanPreferencesKey("auto_next")
        val stillWatching = intPreferencesKey("still_watching_after")
        val dovi = booleanPreferencesKey("dovi_fallback")
        val engine = stringPreferencesKey("engine")
        val background = booleanPreferencesKey("background_playback")
        val buttons = stringPreferencesKey("player_buttons")
        val equalizer = stringPreferencesKey("player_equalizer")
        val look = stringPreferencesKey("look")
        val playerLook = stringPreferencesKey("player_look")
        val playerParts = stringPreferencesKey("player_parts")
        val appParts = stringPreferencesKey("app_parts")
        val rows = stringPreferencesKey("home_rows")
        val searches = stringPreferencesKey("searches")
        val opening = booleanPreferencesKey("opening")
        val veil = booleanPreferencesKey("veil")
        val matchRate = booleanPreferencesKey("match_rate")
        val face = stringPreferencesKey("face")
        val asked = stringPreferencesKey("asked")
        val subtitled = stringPreferencesKey("subtitled")
        val keepWifi = booleanPreferencesKey("keep_wifi_only")
        val keepTidy = booleanPreferencesKey("keep_tidy")
        val keepPlace = stringPreferencesKey("keep_place")
    }

    val session: Flow<Session?> = store.data.map(::current)

    private fun current(p: Preferences): Session? {
        val url = p[K.server] ?: return null
        val token = p[K.token] ?: return null
        val id = p[K.userId]?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: return null
        return Session(
            url, p[K.serverName].orEmpty(), id, p[K.userName].orEmpty(), token,
            serverId = p[K.serverId].orEmpty(),
            addresses = p[K.addresses].orEmpty().split('\n').filter { it.isNotBlank() },
        )
    }

    val player: Flow<PlayerSettings> = store.data.map(::readPlayer)

    private fun readPlayer(p: Preferences): PlayerSettings {
        val d = PlayerSettings()
        return PlayerSettings(
            playbackMode = p[K.mode]?.let { runCatching { PlaybackMode.valueOf(it) }.getOrNull() } ?: d.playbackMode,
            maxBitrateMbps = p[K.bitrate] ?: d.maxBitrateMbps,
            cacheMb = p[K.cache] ?: d.cacheMb,
            seekStepSec = p[K.seek] ?: d.seekStepSec,
            gestures = p[K.gestures] ?: d.gestures,
            longPressSpeed = p[K.speed] ?: d.longPressSpeed,
            subtitleFace = face(p[K.subFace]) ?: d.subtitleFace,
            subtitleSize = p[K.subSize] ?: d.subtitleSize,
            subtitleColor = p[K.subColor] ?: d.subtitleColor,
            subtitleBackground = p[K.subBg] ?: d.subtitleBackground,
            subtitleBoxPercent = p[K.subBox] ?: d.subtitleBoxPercent,
            subtitleEdge = p[K.subEdge]?.let { runCatching { SubtitleEdge.valueOf(it) }.getOrNull() } ?: d.subtitleEdge,
            subtitleBold = p[K.subBold] ?: d.subtitleBold,
            subtitleBottomPercent = p[K.subBottom] ?: d.subtitleBottomPercent,
            audioLanguage = p[K.audioLang] ?: d.audioLanguage,
            subtitleLanguage = p[K.subLang] ?: d.subtitleLanguage,
            passthrough = p[K.passthrough]?.let { runCatching { Passthrough.valueOf(it) }.getOrNull() } ?: d.passthrough,
            autoSkipSegments = p[K.autoSkip] ?: d.autoSkipSegments,
            findIntros = p[K.findIntros] ?: d.findIntros,
            seekPictures = p[K.seekPictures] ?: d.seekPictures,
            syncSubtitles = p[K.syncSubtitles] ?: d.syncSubtitles,
            cinemaIntros = p[K.intros] ?: d.cinemaIntros,
            autoNextEpisode = p[K.autoNext] ?: d.autoNextEpisode,
            stillWatchingAfter = p[K.stillWatching] ?: d.stillWatchingAfter,
            doviFallback = p[K.dovi] ?: d.doviFallback,
            matchRate = p[K.matchRate] ?: d.matchRate,
            engine = p[K.engine]?.let { runCatching { EngineChoice.valueOf(it) }.getOrNull() } ?: d.engine,
            buttons = p[K.buttons] ?: d.buttons,
            equalizer = p[K.equalizer] ?: d.equalizer,
            backgroundPlayback = p[K.background] ?: d.backgroundPlayback,
            history = p[K.history] ?: d.history,
        )
    }

    val ui: Flow<UiSettings> = store.data.onStart {
        store.edit { preferences ->
            for (key in listOf(K.look, K.playerLook)) {
                val saved = preferences[key] ?: continue
                if (look(saved) == null) preferences[key] = Look.CLASSIC.name
            }
        }
    }.map(::readUi)

    private fun readUi(p: Preferences): UiSettings {
        val d = UiSettings()
        return UiSettings(
            look = look(p[K.look]) ?: d.look,
            playerLook = look(p[K.playerLook]),
            rows = p[K.rows].lines(),
            searches = p[K.searches].lines(),
            opening = p[K.opening] ?: d.opening,
            veil = p[K.veil] ?: d.veil,
            face = face(p[K.face]),
            player = p[K.playerParts]?.let(PlayerParts::decode),
            app = p[K.appParts]?.let(AppParts::decode) ?: d.app,
        )
    }

    private fun face(name: String?): Face? = Face.entries.firstOrNull { it.name == name }

    private fun look(name: String?): Look? = name?.let { runCatching { Look.valueOf(it) }.getOrNull() }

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

    /** The last choice of [user] for the subtitles of a title or a series. */
    suspend fun subtitled(user: UUID, id: UUID): Subtitled? {
        val key = Subtitled.key(user, id) + "\t"
        return store.data.first()[K.subtitled].lines().firstOrNull { it.startsWith(key) }?.let(Subtitled::read)
    }

    /** Remembers a choice for a title, and for the episodes after it in its [series]. */
    suspend fun remember(user: UUID, what: Subtitled, title: UUID, series: UUID?) {
        val new = listOfNotNull(what.line(user, title), series?.let { Subtitled(what.index.takeIf { _ -> what.isNone }, what.language, what.label, what.forced).line(user, it) })
        val gone = listOfNotNull(title, series).map { Subtitled.key(user, it) + "\t" }
        store.edit { p -> p[K.subtitled] = (new + p[K.subtitled].lines().filterNot { line -> gone.any(line::startsWith) }).take(Subtitled.KEPT).joinToString("\n") }
    }

    private fun MutablePreferences.forgetSubtitled(user: UUID) { this[K.subtitled]?.let { all -> this[K.subtitled] = all.lines().filterNot { it.startsWith("$user/") }.joinToString("\n") } }

    suspend fun currentSession(): Session? = session.first()

    suspend fun currentUi(): UiSettings = ui.first()

    /** Reads and writes in one go, so of several quick changes none is lost. */
    suspend fun updateUi(change: (UiSettings) -> UiSettings) {
        store.edit { p ->
            val current = readUi(p)
            val next = change(current)
            if (current.look != next.look) p[K.look] = next.look.name
            if (current.playerLook != next.playerLook) next.playerLook.let { if (it == null) p.remove(K.playerLook) else p[K.playerLook] = it.name }
            if (current.rows != next.rows) p[K.rows] = next.rows.joinToString("\n")
            if (current.searches != next.searches) p[K.searches] = next.searches.joinToString("\n")
            if (current.opening != next.opening) p[K.opening] = next.opening
            if (current.veil != next.veil) p[K.veil] = next.veil
            if (current.face != next.face) next.face.let { if (it == null) p.remove(K.face) else p[K.face] = it.name }
            if (current.player != next.player) next.player.let { if (it == null) p.remove(K.playerParts) else p[K.playerParts] = it.encode() }
            if (current.app != next.app) p[K.appParts] = next.app.patch(p[K.appParts], current.app)
        }
    }

    private val breaks = Regex("\\s+")

    private fun String?.lines(): List<String> = this?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()

    suspend fun currentPlayer(): PlayerSettings = player.first()

    suspend fun allowAutoLogin(): Boolean = store.data.first()[K.signedOut] != true

    /** Everyone who has signed in on this device and not signed out, in that order. */
    val accounts: Flow<List<Session>> = store.data.map { p -> records(p).map { it.session } }

    /** Whether the app asks who is watching when it opens; null as long as nobody chose. */
    val asksWho: Flow<Boolean?> = store.data.map { it[K.asksWho] }

    suspend fun setAsksWho(on: Boolean) { store.edit { it[K.asksWho] = on } }

    /** Goes on as [s]. What the one before looked for and asked for is kept with that account. */
    suspend fun saveSession(s: Session) {
        store.edit { p ->
            val all = stashed(p)
            val mine = all.firstOrNull { it.session.isSameAccount(s) }
            keep(p, if (mine == null) all + Record(s) else all.map { if (it === mine) it.copy(session = s) else it })
            p.remove(K.signedOut)
            p.write(s)
            p[K.searches] = mine?.searches.orEmpty()
            p[K.asked] = mine?.asked.orEmpty()
        }
    }

    /** Remembers the new address of an account that is still in use; one that was left meanwhile does not come back. */
    suspend fun moveSession(s: Session) {
        store.edit { p ->
            val all = records(p).map { if (it.session.isSameAccount(s)) it.copy(session = s) else it }
            if (current(p)?.isSameAccount(s) == true) p.write(s)
            keep(p, all)
        }
    }

    /** Nobody is signed in then, and the account stays to come back to. */
    suspend fun leaveSession() {
        store.edit { p ->
            keep(p, stashed(p))
            p.clearCurrent()
        }
    }

    /** Signs out: the account is forgotten with what it looked for and asked for. */
    suspend fun clearSession() {
        store.edit { p ->
            val gone = current(p)
            keep(p, records(p).filterNot { gone != null && it.session.isSameAccount(gone) })
            gone?.let { p.forgetSubtitled(it.userId) }
            p.clearCurrent()
        }
    }

    /** Forgets an account that is not in use. */
    suspend fun forget(s: Session) {
        store.edit { p ->
            keep(p, records(p).filterNot { it.session.isSameAccount(s) })
            p.forgetSubtitled(s.userId)
        }
    }

    private data class Record(val session: Session, val searches: String = "", val asked: String = "")

    private fun MutablePreferences.write(s: Session) {
        this[K.server] = s.serverUrl
        this[K.serverName] = s.serverName
        this[K.userId] = s.userId.toString()
        this[K.userName] = s.userName
        this[K.token] = s.token
        this[K.serverId] = s.serverId
        this[K.addresses] = s.addresses.joinToString("\n")
    }

    private fun MutablePreferences.clearCurrent() {
        this[K.signedOut] = true
        listOf(K.server, K.serverName, K.userId, K.userName, K.token, K.serverId, K.addresses, K.searches, K.asked).forEach { remove(it) }
    }

    private fun records(p: Preferences): List<Record> {
        val kept = runCatching {
            val all = JSONArray(p[K.accounts] ?: "[]")
            List(all.length()) { all.getJSONObject(it) }.map { o ->
                Record(
                    Session(
                        o.getString("url"), o.optString("server"), UUID.fromString(o.getString("user")), o.optString("name"), o.getString("token"), o.optString("id"),
                        o.optString("addresses").split('\n').filter { it.isNotBlank() },
                    ),
                    o.optString("searches"), o.optString("asked"),
                )
            }
        }.getOrDefault(emptyList())
        // Whoever signed in before there was a list belongs to it as well.
        val now = current(p)
        return if (now == null || kept.any { it.session.isSameAccount(now) }) kept else kept + Record(now)
    }

    /** The accounts, the one in use with what it looked for and asked for until now. */
    private fun stashed(p: Preferences): List<Record> {
        val now = current(p)
        return records(p).map { if (now != null && it.session.isSameAccount(now)) Record(now, p[K.searches].orEmpty(), p[K.asked].orEmpty()) else it }
    }

    private fun keep(p: MutablePreferences, all: List<Record>) {
        p[K.accounts] = JSONArray(all.map { (s, searches, asked) ->
            JSONObject().put("url", s.serverUrl).put("server", s.serverName).put("user", s.userId.toString()).put("name", s.userName).put("token", s.token)
                .put("id", s.serverId).put("addresses", s.addresses.joinToString("\n")).put("searches", searches).put("asked", asked)
        }).toString()
    }

    suspend fun updatePlayer(change: (PlayerSettings) -> PlayerSettings) {
        store.edit { p ->
            val next = change(readPlayer(p))
            p[K.mode] = next.playbackMode.name
            p[K.bitrate] = next.maxBitrateMbps
            p[K.cache] = next.cacheMb
            p[K.seek] = next.seekStepSec
            p[K.gestures] = next.gestures
            p[K.speed] = next.longPressSpeed
            p[K.subFace] = next.subtitleFace.name
            p[K.subSize] = next.subtitleSize
            p[K.subColor] = next.subtitleColor
            p[K.subBg] = next.subtitleBackground
            p[K.subBox] = next.subtitleBoxPercent
            p[K.subEdge] = next.subtitleEdge.name
            p[K.subBold] = next.subtitleBold
            p[K.subBottom] = next.subtitleBottomPercent
            p[K.audioLang] = next.audioLanguage
            p[K.subLang] = next.subtitleLanguage
            p[K.passthrough] = next.passthrough.name
            p[K.autoSkip] = next.autoSkipSegments
            p[K.findIntros] = next.findIntros
            p[K.seekPictures] = next.seekPictures
            p[K.syncSubtitles] = next.syncSubtitles
            p[K.intros] = next.cinemaIntros
            p[K.autoNext] = next.autoNextEpisode
            p[K.stillWatching] = next.stillWatchingAfter
            p[K.dovi] = next.doviFallback
            p[K.matchRate] = next.matchRate
            p[K.engine] = next.engine.name
            p[K.buttons] = next.buttons
            p[K.equalizer] = next.equalizer
            p[K.background] = next.backgroundPlayback
            p[K.history] = next.history
        }
    }
}
