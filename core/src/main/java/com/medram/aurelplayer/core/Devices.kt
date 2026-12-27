package com.medram.aurelplayer.core

import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import org.jellyfin.sdk.api.client.extensions.sessionApi
import org.jellyfin.sdk.api.client.extensions.systemApi
import org.jellyfin.sdk.api.sockets.SocketApiState
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.GeneralCommand
import org.jellyfin.sdk.model.api.GeneralCommandMessage
import org.jellyfin.sdk.model.api.GeneralCommandType
import org.jellyfin.sdk.model.api.LibraryChangedMessage
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.MessageCommand
import org.jellyfin.sdk.model.api.OutboundWebSocketMessage
import org.jellyfin.sdk.model.api.PlayCommand
import org.jellyfin.sdk.model.api.PlayMessage
import org.jellyfin.sdk.model.api.PlaystateCommand
import org.jellyfin.sdk.model.api.PlaystateMessage
import org.jellyfin.sdk.model.api.SessionInfoDto
import org.jellyfin.sdk.model.api.UserDataChangedMessage

enum class DeviceKind { TV, PHONE, BROWSER, COMPUTER }

/** What a device lets others do besides playing and pausing. */
enum class Ability {
    VOLUME, AUDIO, SUBTITLES, CAPTION_CLOCK, TV_LINK, KEYS, TEXT,
    /** The server can draw the subtitle into the picture, for a screen that shows none itself. */
    BURN,
}

/** Another app signed in to the same server that is open right now and can be controlled. */
data class Device(
    val id: String,
    val name: String,
    val app: String,
    val kind: DeviceKind,
    val user: String? = null,
    val can: Set<Ability> = emptySet(),
    val playing: NowPlaying? = null,
)

data class NowPlaying(
    val item: Item,
    val positionMs: Long,
    val paused: Boolean,
    val volume: Int? = null,
    val muted: Boolean = false,
    /** Stream indexes in use, and the file's tracks they belong to. */
    val audio: Int? = null,
    val subtitle: Int? = null,
    val sounds: List<TrackInfo> = emptyList(),
    val subtitles: List<TrackInfo> = emptyList(),
    val version: String? = null,
    /** The subtitle is part of the picture. */
    val burned: Boolean = false,
    /** The intro, the recap or the credits it is in, where this device knows of them. */
    val segment: Segment? = null,
)

/** The keys of a remote control. */
enum class RemoteKey(internal val api: GeneralCommandType) {
    UP(GeneralCommandType.MOVE_UP), DOWN(GeneralCommandType.MOVE_DOWN), LEFT(GeneralCommandType.MOVE_LEFT), RIGHT(GeneralCommandType.MOVE_RIGHT),
    OK(GeneralCommandType.SELECT), BACK(GeneralCommandType.BACK), MENU(GeneralCommandType.TOGGLE_CONTEXT_MENU),
}

/** What one device asks of another: sent with [send], heard with [orders]. */
sealed interface Order {
    /** Plays [items] from the one at [first]; without a [positionMs] where each was left. */
    data class Play(val items: List<UUID>, val first: Int = 0, val positionMs: Long? = null, val picks: Picks = Picks()) : Order
    /** Puts [items] behind what is playing, right after it or at the [end]. */
    data class Queue(val items: List<UUID>, val end: Boolean) : Order
    data object Pause : Order
    data object Resume : Order
    data object Toggle : Order
    data object Stop : Order
    data object Next : Order
    data object Previous : Order
    data object Rewind : Order
    data object Forward : Order
    data class Seek(val positionMs: Long) : Order
    data class Volume(val percent: Int) : Order
    data class VolumeStep(val up: Boolean) : Order
    /** Null turns it over. */
    data class Mute(val on: Boolean?) : Order
    data class Audio(val index: Int) : Order
    data class Subtitle(val index: Int, val forItem: UUID? = null, val clock: CaptionClock? = null, val shiftMs: Long = 0) : Order
    /** Has the subtitle drawn into the picture. Only for [Ability.BURN]. */
    data class Burn(val on: Boolean) : Order
    data class Key(val key: RemoteKey) : Order
    data class Text(val text: String, val remote: Boolean = false) : Order
    data class Message(val title: String, val text: String) : Order
    data class Open(val id: UUID) : Order
    data object Home : Order
    data object Settings : Order
    data object Search : Order
}

/** Something on the server is not as the screens show it any more. */
enum class Change { WATCHED, LIBRARY }

/** At most this many titles are handed to another device: they travel in the address of the request. */
private const val MOST = 100

suspend fun JellyfinClient.localSessionId(): String? = io {
    api.sessionApi.getSessions(controllableByUserId = userId).content.firstOrNull { it.deviceId == api.deviceInfo.id }?.id
}

/** The other devices, those that play something first. */
suspend fun JellyfinClient.devices(): List<Device> = io {
    val now = System.currentTimeMillis() + clockOffset()
    api.sessionApi.getSessions(controllableByUserId = userId).content
        .filter { it.supportsMediaControl && MediaType.VIDEO in it.playableMediaTypes && !isThis(it.deviceId) }
        .mapNotNull { device(it, now) }.sortedWith(compareBy({ it.playing == null }, { it.name.lowercase() }))
}

/** One device as it is now, null when it has left. */
suspend fun JellyfinClient.device(id: String): Device? = io {
    val now = System.currentTimeMillis() + clockOffset()
    api.sessionApi.getSessions(controllableByUserId = userId).content.firstOrNull { it.id == id }?.let { device(it, now) }
}

/** True on a link of an Aurel Server from before 5.3.01: the apps on it count as one device, and none sees the others. */
suspend fun JellyfinClient.appsShareOneDevice(): Boolean {
    val link = session?.takeIf { it.isAurelLink } ?: return false
    return locator.check(link.serverUrl.substringBeforeLast("/k/"), gateway = true)?.apart == false
}

/** Older Aurel Servers sign every app that shares a link in as one device of their own. */
private fun JellyfinClient.isThis(deviceId: String?): Boolean =
    deviceId == api.deviceInfo.id || session?.takeIf { it.isAurelLink }?.let { deviceId == "aurel-web-" + AurelLink.key(it.serverUrl).take(10) } == true

/** What the server's clock is ahead of this device's, in milliseconds. Asked once for each server. */
internal suspend fun JellyfinClient.clockOffset(): Long {
    val url = session?.serverUrl.orEmpty()
    offset?.takeIf { it.first == url }?.let { return it.second }
    val found = runCatching {
        val sent = System.currentTimeMillis()
        val answer = api.systemApi.getUtcTime().content
        val got = System.currentTimeMillis()
        ((answer.requestReceptionTime.epochMs() - sent) + (answer.responseTransmissionTime.epochMs() - got)) / 2
    }.getOrElse { if (it is CancellationException) throw it else return 0 }
    offset = url to found
    return found
}

/** The server knows a position from the device's last report, at most this long ago. */
private const val REPORT_MS = 12_000L

private fun JellyfinClient.device(s: SessionInfoDto, now: Long): Device? {
    val app = s.client.orEmpty()
    val commands = s.supportedCommands.toSet()
    val state = s.playState
    return Device(
        id = s.id ?: return null,
        name = s.deviceName?.ifBlank { null } ?: app,
        app = app,
        kind = DeviceKinds.of(app, s.deviceName.orEmpty(), GeneralCommandType.MOVE_UP in commands),
        user = s.userName,
        can = buildSet {
            if (GeneralCommandType.SET_VOLUME in commands || GeneralCommandType.VOLUME_UP in commands) add(Ability.VOLUME)
            if (GeneralCommandType.SET_AUDIO_STREAM_INDEX in commands) add(Ability.AUDIO)
            if (GeneralCommandType.SET_SUBTITLE_STREAM_INDEX in commands) add(Ability.SUBTITLES)
            if (app == "Aurel Player" && (s.applicationVersion in setOf("2.14.32", "2.14.33") || (s.applicationVersion?.substringBefore('.')?.toIntOrNull() ?: 0) >= 3) &&
                GeneralCommandType.SET_SUBTITLE_STREAM_INDEX in commands) add(Ability.CAPTION_CLOCK)
            if (app == "Aurel Player" && GeneralCommandType.SEND_STRING in commands &&
                (s.applicationVersion == "2.14.33" || (s.applicationVersion?.substringBefore('.')?.toIntOrNull() ?: 0) >= 3)) add(Ability.TV_LINK)
            if (GeneralCommandType.MOVE_UP in commands && GeneralCommandType.SELECT in commands) add(Ability.KEYS)
            if (GeneralCommandType.SEND_STRING in commands) add(Ability.TEXT)
        },
        playing = s.nowPlayingItem?.let { item ->
            val streams = item.mediaStreams.orEmpty()
            NowPlaying(
                item = map(item),
                positionMs = (state?.positionTicks?.let(Segments::ticksToMs) ?: 0) +
                    if (state?.isPaused == true) 0 else (now - s.lastActivityDate.epochMs()).coerceIn(0, REPORT_MS),
                paused = state?.isPaused == true,
                volume = state?.volumeLevel,
                muted = state?.isMuted == true,
                audio = state?.audioStreamIndex,
                subtitle = state?.subtitleStreamIndex?.takeIf { it >= 0 },
                sounds = streams.filter { it.type == MediaStreamType.AUDIO }.map { track(it) },
                subtitles = streams.filter { it.type == MediaStreamType.SUBTITLE }.map { track(it) },
                version = state?.mediaSourceId,
            )
        },
    )
}

/** The SDK hands times over in this device's time zone. */
internal fun LocalDateTime.epochMs(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

object DeviceKinds {
    private val tv = Regex("(?i)\\b(tv|androidtv|webos|tizen|roku|kodi|shield|chromecast|bravia|fire)\\b")

    /** A guess from the names; an app that wants to be steered with arrow keys stands on a television. */
    fun of(app: String, device: String, keys: Boolean): DeviceKind = when {
        app.contains("Web", ignoreCase = true) && !tv.containsMatchIn("$app $device") -> DeviceKind.BROWSER
        keys && app == "Aurel Player" || tv.containsMatchIn("$app $device") -> DeviceKind.TV
        listOf("Media Player", "Desktop", "mpv", "Windows", "Theater").any { app.contains(it, ignoreCase = true) } -> DeviceKind.COMPUTER
        else -> DeviceKind.PHONE
    }
}

/** Asks [device] for something. */
suspend fun JellyfinClient.send(device: String, order: Order) = io {
    val sessions = api.sessionApi
    suspend fun state(command: PlaystateCommand, ticks: Long? = null) =
        sessions.sendPlaystateCommand(sessionId = device, command = command, seekPositionTicks = ticks, controllingUserId = userId.toString())
    suspend fun plain(command: GeneralCommandType) = sessions.sendGeneralCommand(device, command)
    suspend fun full(command: GeneralCommandType, name: String, value: String) =
        sessions.sendFullGeneralCommand(device, GeneralCommand(name = command, controllingUserId = userId, arguments = mapOf(name to value)))
    when (order) {
        is Order.Play -> {
            val from = order.first.coerceIn(0, (order.items.size - 1).coerceAtLeast(0))
            sessions.play(
                sessionId = device, playCommand = PlayCommand.PLAY_NOW, itemIds = order.items.drop(from).take(MOST),
                startPositionTicks = order.positionMs?.let(Segments::msToTicks), mediaSourceId = order.picks.version,
                audioStreamIndex = order.picks.audio, subtitleStreamIndex = order.picks.subtitle,
            )
        }
        is Order.Queue -> sessions.play(sessionId = device, playCommand = if (order.end) PlayCommand.PLAY_LAST else PlayCommand.PLAY_NEXT, itemIds = order.items.take(MOST))
        Order.Pause -> state(PlaystateCommand.PAUSE)
        Order.Resume -> state(PlaystateCommand.UNPAUSE)
        Order.Toggle -> state(PlaystateCommand.PLAY_PAUSE)
        Order.Stop -> state(PlaystateCommand.STOP)
        Order.Next -> state(PlaystateCommand.NEXT_TRACK)
        Order.Previous -> state(PlaystateCommand.PREVIOUS_TRACK)
        Order.Rewind -> state(PlaystateCommand.REWIND)
        Order.Forward -> state(PlaystateCommand.FAST_FORWARD)
        is Order.Seek -> state(PlaystateCommand.SEEK, Segments.msToTicks(order.positionMs))
        is Order.Volume -> full(GeneralCommandType.SET_VOLUME, "Volume", order.percent.coerceIn(0, 100).toString())
        is Order.VolumeStep -> plain(if (order.up) GeneralCommandType.VOLUME_UP else GeneralCommandType.VOLUME_DOWN)
        is Order.Mute -> plain(when (order.on) { true -> GeneralCommandType.MUTE; false -> GeneralCommandType.UNMUTE; null -> GeneralCommandType.TOGGLE_MUTE })
        is Order.Audio -> full(GeneralCommandType.SET_AUDIO_STREAM_INDEX, "Index", order.index.toString())
        is Order.Subtitle -> {
            val args = mutableMapOf("Index" to order.index.toString())
            order.forItem?.let { args["AurelItem"] = it.toString() }
            order.clock?.let {
                args["AurelOffset"] = it.offsetMs.toString()
                args["AurelStretch"] = it.stretch.toString()
            }
            if (order.shiftMs != 0L) args["AurelShift"] = order.shiftMs.toString()
            sessions.sendFullGeneralCommand(device, GeneralCommand(name = GeneralCommandType.SET_SUBTITLE_STREAM_INDEX,
                controllingUserId = userId, arguments = args))
        }
        is Order.Burn -> Unit
        is Order.Key -> plain(order.key.api)
        is Order.Text -> full(GeneralCommandType.SEND_STRING, if (order.remote) "AurelRemote" else "String", order.text)
        is Order.Message -> sessions.sendMessageCommand(device, MessageCommand(header = order.title, text = order.text, timeoutMs = 5000))
        is Order.Open -> sessions.displayContent(sessionId = device, itemType = BaseItemKind.VIDEO, itemId = order.id.toString(), itemName = "")
        Order.Home -> plain(GeneralCommandType.GO_HOME)
        Order.Settings -> plain(GeneralCommandType.GO_TO_SETTINGS)
        Order.Search -> plain(GeneralCommandType.GO_TO_SEARCH)
    }
    Unit
}

/** Tells the server that this device can be controlled, with arrow [keys] too when it stands on a television. */
suspend fun JellyfinClient.announce(keys: Boolean) = quiet {
    api.sessionApi.postCapabilities(
        playableMediaTypes = listOf(MediaType.VIDEO, MediaType.AUDIO),
        supportedCommands = buildList {
            add(GeneralCommandType.VOLUME_UP); add(GeneralCommandType.VOLUME_DOWN)
            add(GeneralCommandType.MUTE); add(GeneralCommandType.UNMUTE); add(GeneralCommandType.TOGGLE_MUTE); add(GeneralCommandType.SET_VOLUME)
            add(GeneralCommandType.SET_AUDIO_STREAM_INDEX); add(GeneralCommandType.SET_SUBTITLE_STREAM_INDEX)
            add(GeneralCommandType.DISPLAY_MESSAGE); add(GeneralCommandType.DISPLAY_CONTENT); add(GeneralCommandType.SEND_STRING)
            add(GeneralCommandType.GO_HOME); add(GeneralCommandType.GO_TO_SETTINGS); add(GeneralCommandType.GO_TO_SEARCH)
            add(GeneralCommandType.PLAY); add(GeneralCommandType.PLAY_STATE); add(GeneralCommandType.PLAY_NEXT)
            if (keys) RemoteKey.entries.forEach { add(it.api) }
        },
        supportsMediaControl = true,
        supportsPersistentIdentifier = true,
    )
}

/** Whether the server can reach this device right now. */
val JellyfinClient.connected: Flow<Boolean> get() = api.webSocket.state.map { it is SocketApiState.Connected }.distinctUntilChanged()

/** What other devices ask of this one. The connection to the server stands for as long as someone listens. */
fun JellyfinClient.orders(): Flow<Order> = merge(
    api.webSocket.subscribe(PlayMessage::class), api.webSocket.subscribe(PlaystateMessage::class), api.webSocket.subscribe(GeneralCommandMessage::class),
).mapNotNull { it.order() }

fun JellyfinClient.changes(): Flow<Change> = merge(
    api.webSocket.subscribe(UserDataChangedMessage::class).map { Change.WATCHED }, api.webSocket.subscribe(LibraryChangedMessage::class).map { Change.LIBRARY },
)

/** Null for what this app cannot do, and for an order that does not say enough. */
internal fun OutboundWebSocketMessage.order(): Order? = when (this) {
    is PlayMessage -> data?.let { ask ->
        val items = ask.itemIds.orEmpty()
        when {
            items.isEmpty() -> null
            ask.playCommand == PlayCommand.PLAY_NEXT || ask.playCommand == PlayCommand.PLAY_LAST -> Order.Queue(items, end = ask.playCommand == PlayCommand.PLAY_LAST)
            else -> Order.Play(
                if (ask.playCommand == PlayCommand.PLAY_SHUFFLE) items.shuffled() else items, (ask.startIndex ?: 0).coerceIn(0, items.size - 1),
                ask.startPositionTicks?.let(Segments::ticksToMs), Picks(ask.mediaSourceId, ask.audioStreamIndex, ask.subtitleStreamIndex),
            )
        }
    }
    is PlaystateMessage -> when (data?.command) {
        PlaystateCommand.STOP -> Order.Stop
        PlaystateCommand.PAUSE -> Order.Pause
        PlaystateCommand.UNPAUSE -> Order.Resume
        PlaystateCommand.PLAY_PAUSE -> Order.Toggle
        PlaystateCommand.NEXT_TRACK -> Order.Next
        PlaystateCommand.PREVIOUS_TRACK -> Order.Previous
        PlaystateCommand.REWIND -> Order.Rewind
        PlaystateCommand.FAST_FORWARD -> Order.Forward
        PlaystateCommand.SEEK -> data?.seekPositionTicks?.let { Order.Seek(Segments.ticksToMs(it)) }
        null -> null
    }
    is GeneralCommandMessage -> data?.order()
    else -> null
}

private fun GeneralCommand.order(): Order? {
    // Jellyfin's own apps do not agree on how the names are written.
    fun said(name: String) = arguments.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.takeIf(String::isNotBlank)
    return when (name) {
        GeneralCommandType.VOLUME_UP -> Order.VolumeStep(up = true)
        GeneralCommandType.VOLUME_DOWN -> Order.VolumeStep(up = false)
        GeneralCommandType.MUTE -> Order.Mute(true)
        GeneralCommandType.UNMUTE -> Order.Mute(false)
        GeneralCommandType.TOGGLE_MUTE -> Order.Mute(null)
        GeneralCommandType.SET_VOLUME -> said("Volume")?.toDoubleOrNull()?.let { Order.Volume(it.toInt().coerceIn(0, 100)) }
        GeneralCommandType.SET_AUDIO_STREAM_INDEX -> said("Index")?.toIntOrNull()?.let(Order::Audio)
        GeneralCommandType.SET_SUBTITLE_STREAM_INDEX -> said("Index")?.toIntOrNull()?.let { index ->
            val item = said("AurelItem")?.let(::uuid)
            val clock = CaptionClock.checked(said("AurelOffset")?.toLongOrNull(), said("AurelStretch")?.toDoubleOrNull())
            val shift = said("AurelShift")?.toLongOrNull()?.takeIf { it in -5000L..5000L } ?: 0L
            if (said("AurelItem") != null && (item == null || clock == null)) null
            else Order.Subtitle(index, item, clock, shift)
        }
        GeneralCommandType.DISPLAY_MESSAGE -> said("Text")?.let { Order.Message(said("Header").orEmpty(), it) }
        GeneralCommandType.DISPLAY_CONTENT -> said("ItemId")?.let(::uuid)?.let(Order::Open)
        GeneralCommandType.SEND_STRING -> said("AurelRemote")?.let { Order.Text(it, true) } ?: said("String")?.let { Order.Text(it) }
        GeneralCommandType.GO_HOME -> Order.Home
        GeneralCommandType.GO_TO_SETTINGS -> Order.Settings
        GeneralCommandType.GO_TO_SEARCH -> Order.Search
        else -> RemoteKey.entries.firstOrNull { it.api == name }?.let(Order::Key)
    }
}

/** Jellyfin writes an id with or without its dashes. */
internal fun uuid(text: String): UUID? = runCatching {
    UUID.fromString(if (text.length == 32) text.replace(Regex("(.{8})(.{4})(.{4})(.{4})(.{12})"), "$1-$2-$3-$4-$5") else text)
}.getOrNull()
