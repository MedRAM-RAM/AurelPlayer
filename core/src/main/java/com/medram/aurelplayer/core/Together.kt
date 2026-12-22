package com.medram.aurelplayer.core

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.extensions.syncPlayApi
import org.jellyfin.sdk.api.client.extensions.systemApi
import org.jellyfin.sdk.model.api.BufferRequestDto
import org.jellyfin.sdk.model.api.GroupInfoDto
import org.jellyfin.sdk.model.api.GroupQueueMode
import org.jellyfin.sdk.model.api.GroupStateType
import org.jellyfin.sdk.model.api.IgnoreWaitRequestDto
import org.jellyfin.sdk.model.api.JoinGroupRequestDto
import org.jellyfin.sdk.model.api.NewGroupRequestDto
import org.jellyfin.sdk.model.api.NextItemRequestDto
import org.jellyfin.sdk.model.api.PingRequestDto
import org.jellyfin.sdk.model.api.PlayRequestDto
import org.jellyfin.sdk.model.api.PreviousItemRequestDto
import org.jellyfin.sdk.model.api.QueueRequestDto
import org.jellyfin.sdk.model.api.ReadyRequestDto
import org.jellyfin.sdk.model.api.SeekRequestDto
import org.jellyfin.sdk.model.api.SendCommandType
import org.jellyfin.sdk.model.api.SetPlaylistItemRequestDto
import org.jellyfin.sdk.model.api.SyncPlayCommandMessage
import org.jellyfin.sdk.model.api.SyncPlayGroupDoesNotExistUpdate
import org.jellyfin.sdk.model.api.SyncPlayGroupJoinedUpdate
import org.jellyfin.sdk.model.api.SyncPlayGroupLeftUpdate
import org.jellyfin.sdk.model.api.SyncPlayGroupUpdateMessage
import org.jellyfin.sdk.model.api.SyncPlayLibraryAccessDeniedUpdate
import org.jellyfin.sdk.model.api.SyncPlayNotInGroupUpdate
import org.jellyfin.sdk.model.api.SyncPlayPlayQueueUpdate
import org.jellyfin.sdk.model.api.SyncPlayStateUpdate
import org.jellyfin.sdk.model.api.SyncPlayUserJoinedUpdate
import org.jellyfin.sdk.model.api.SyncPlayUserLeftUpdate

enum class PartyState { IDLE, WAITING, PAUSED, PLAYING }

/** People who watch the same thing at the same time, each on a device of their own. */
data class Party(val id: UUID, val name: String, val people: List<String>, val state: PartyState = PartyState.IDLE)

/** One title in a group's list. A title can stand there twice, so its [place] has an id of its own. */
data class Turn(val item: UUID, val place: UUID)

/** What a group watches, and where in the title it begins. */
data class Programme(val turns: List<Turn>, val at: Int, val startMs: Long) {
    val now: Turn? get() = turns.getOrNull(at)
}

/** What every player of the group does at the same moment: [at], by the server's clock. */
data class Cue(val kind: Kind, val place: UUID, val positionMs: Long, val at: Long) {
    enum class Kind { PLAY, PAUSE, SEEK, STOP }
}

sealed interface PartyNews {
    data class Came(val name: String) : PartyNews
    data class Went(val name: String) : PartyNews
    /** The line to the group was lost and stands again. */
    data object Back : PartyNews
    /** The group is no more. */
    data object Over : PartyNews
    /** Someone in the group may not see the title. */
    data object Refused : PartyNews
    /** Something asked of the group did not get there. */
    data object Unheard : PartyNews
}

/** The server's clock as this device sees it. The answer that travelled the shortest way is the most exact one. */
class ServerClock(private val running: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private class Sample(val offset: Long, val delay: Long)

    private val samples = ArrayDeque<Sample>()
    private val best: Sample? get() = samples.minByOrNull { it.delay }

    /** What a word to the server takes, one way. */
    val ping: Long get() = (best?.delay ?: 0) / 2

    val known: Boolean get() = samples.isNotEmpty()

    fun now(): Long = running() + (best?.offset ?: 0)

    /** The server got a question that left at [sent] at its own time [received], answered at [answered], and that was here at [got]. */
    fun learn(sent: Long, received: Long, answered: Long, got: Long) {
        samples.addLast(Sample(((received - sent) + (answered - got)) / 2, (got - sent) - (answered - received)))
        while (samples.size > 8) samples.removeFirst()
    }

    fun forget() = samples.clear()

    internal suspend fun ask(client: JellyfinClient) {
        val sent = running()
        val answer = client.api.systemApi.getUtcTime().content
        learn(sent, answer.requestReceptionTime.epochMs(), answer.responseTransmissionTime.epochMs(), running())
    }
}

/** A longer absence ends the evening for this device: nobody wants to be pulled into a film hours later. */
private const val FORGET_MS = 10 * 60_000L
private const val ANSWER_MS = 6_000L
private const val MOST = 500

/** The group this device watches with, if any. What is asked of the group comes back as a [Cue] to all of its devices. */
class Together(private val client: JellyfinClient, private val scope: CoroutineScope, private val clock: ServerClock = ServerClock()) : Crew {
    private val _party = MutableStateFlow<Party?>(null)
    private val _programme = MutableStateFlow<Programme?>(null)
    private val _aside = MutableStateFlow(false)
    private val _cues = MutableSharedFlow<Cue>(extraBufferCapacity = 32, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val _news = MutableSharedFlow<PartyNews>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val party: StateFlow<Party?> = _party.asStateFlow()
    val programme: StateFlow<Programme?> = _programme.asStateFlow()
    val cues: SharedFlow<Cue> = _cues.asSharedFlow()
    val news: SharedFlow<PartyNews> = _news.asSharedFlow()

    /** The player was closed here: the others go on, and this device stays in the group without playing. */
    val aside: StateFlow<Boolean> = _aside.asStateFlow()

    override fun now(): Long = clock.now()

    private var whose: Pair<String, UUID>? = null
    @Volatile private var lost: Long? = null

    /** The line to the group is down: it neither hears this device nor tells it anything. */
    val away: Boolean get() = lost != null

    /** What leaves this device leaves in the order it was asked for. */
    private val door = Mutex()

    /** Hears the group for as long as the line to the server stands. */
    suspend fun listen() = coroutineScope {
        val me = client.session?.let { it.serverId to it.userId }
        if (me != whose) forget()
        whose = me
        launch { client.connected.collect { if (it) returned() else dropped() } }
        launch { party.map { it?.id }.distinctUntilChanged().collectLatest { if (it != null) keepTime() } }
        try {
            merge(client.api.webSocket.subscribe(SyncPlayGroupUpdateMessage::class), client.api.webSocket.subscribe(SyncPlayCommandMessage::class)).collect {
                when (it) {
                    is SyncPlayGroupUpdateMessage -> heard(it)
                    is SyncPlayCommandMessage -> heard(it)
                    else -> Unit
                }
            }
        } finally {
            dropped()
        }
    }

    private fun dropped() {
        if (_party.value != null && lost == null) lost = System.nanoTime() / 1_000_000
    }

    /** The server puts whoever it cannot reach out of the group at once. */
    private suspend fun returned() {
        val since = lost ?: return
        val group = _party.value ?: return
        lost = null
        if (System.nanoTime() / 1_000_000 - since > FORGET_MS) return forget()
        try {
            enter(group.id)
            if (_aside.value) excuse(true)
            _news.tryEmit(PartyNews.Back)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            forget()
            _news.tryEmit(PartyNews.Over)
        }
    }

    private suspend fun keepTime() {
        while (true) {
            quiet { clock.ask(client); client.api.syncPlayApi.syncPlayPing(PingRequestDto(clock.ping)) }
            delay(20_000)
        }
    }

    private fun heard(message: SyncPlayCommandMessage) {
        val word = message.data ?: return
        if (word.groupId != _party.value?.id) return
        val kind = when (word.command) {
            SendCommandType.UNPAUSE -> Cue.Kind.PLAY
            SendCommandType.PAUSE -> Cue.Kind.PAUSE
            SendCommandType.SEEK -> Cue.Kind.SEEK
            SendCommandType.STOP -> Cue.Kind.STOP
        }
        _cues.tryEmit(Cue(kind, word.playlistItemId, Segments.ticksToMs(word.positionTicks ?: 0), word.`when`.epochMs()))
    }

    private fun heard(message: SyncPlayGroupUpdateMessage) {
        when (val word = message.data) {
            is SyncPlayGroupJoinedUpdate -> {
                if (_party.value?.id != word.groupId) _programme.value = null
                _party.value = word.data.party()
            }
            is SyncPlayGroupLeftUpdate -> if (word.groupId == _party.value?.id) forget()
            is SyncPlayNotInGroupUpdate -> forget()
            is SyncPlayGroupDoesNotExistUpdate -> { forget(); _news.tryEmit(PartyNews.Over) }
            is SyncPlayLibraryAccessDeniedUpdate -> _news.tryEmit(PartyNews.Refused)
            is SyncPlayStateUpdate -> _party.value = _party.value?.copy(state = word.data.state.ours())
            is SyncPlayUserJoinedUpdate -> { count(); _news.tryEmit(PartyNews.Came(word.data)) }
            is SyncPlayUserLeftUpdate -> { count(); _news.tryEmit(PartyNews.Went(word.data)) }
            is SyncPlayPlayQueueUpdate -> if (word.groupId == _party.value?.id) {
                _programme.value = word.data.let { Programme(it.playlist.map { turn -> Turn(turn.itemId, turn.playlistItemId) }, it.playingItemIndex, Segments.ticksToMs(it.startPositionTicks)) }
            }
            else -> Unit
        }
    }

    /** Whoever comes back after a lost line is told as new, so the names are asked for and not counted here. */
    private fun count() {
        val id = _party.value?.id ?: return
        scope.launch {
            quiet {
                val people = client.api.syncPlayApi.syncPlayGetGroup(id).content.participants
                _party.value = _party.value?.takeIf { it.id == id }?.copy(people = people)
            }
        }
    }

    private fun forget() {
        _party.value = null
        _programme.value = null
        _aside.value = false
        lost = null
    }

    /** The groups that are open on the server. */
    suspend fun groups(): List<Party> = client.io { client.api.syncPlayApi.syncPlayGetGroups().content.map { it.party() } }

    suspend fun open(name: String) {
        ready()
        val group = client.io(retry = false) { client.api.syncPlayApi.syncPlayCreateGroup(NewGroupRequestDto(name)).content }
        if (_party.value?.id != group.groupId) {
            _programme.value = null
            _party.value = group.party()
        }
        _aside.value = false
    }

    suspend fun join(id: UUID) {
        ready()
        _aside.value = false
        enter(id)
    }

    /** The group speaks through the open line only, and its times mean nothing without the server's clock. */
    private suspend fun ready() {
        withTimeoutOrNull(ANSWER_MS) { client.connected.first { it } } ?: throw java.io.IOException("No line to the server")
        clock.forget()
        repeat(4) { client.io(retry = false) { clock.ask(client) } }
    }

    private suspend fun enter(id: UUID) = coroutineScope {
        // The answer can be here before the request has returned.
        val answer = async(start = CoroutineStart.UNDISPATCHED) {
            client.api.webSocket.subscribe(SyncPlayGroupUpdateMessage::class).map { it.data }.first { it is SyncPlayGroupJoinedUpdate && it.groupId == id || it is SyncPlayGroupDoesNotExistUpdate || it is SyncPlayLibraryAccessDeniedUpdate }
        }
        client.io(retry = false) { client.api.syncPlayApi.syncPlayJoinGroup(JoinGroupRequestDto(id)) }
        val said = withTimeoutOrNull(ANSWER_MS) { answer.await() }
        answer.cancel()
        if (said !is SyncPlayGroupJoinedUpdate) throw java.io.IOException("Not let in")
    }

    suspend fun leave() {
        forget()
        try {
            client.io(retry = false) { client.api.syncPlayApi.syncPlayLeaveGroup() }
        } catch (e: InvalidStatusException) {
            // Out already.
        }
    }

    /** Everyone watches [items] from the one at [at]. False when the group did not take it up. */
    suspend fun play(items: List<UUID>, at: Int, positionMs: Long): Boolean {
        val from = (at - MOST / 2).coerceIn(0, (items.size - MOST).coerceAtLeast(0))
        val before = _programme.value
        comeBack()
        client.io(retry = false) {
            client.api.syncPlayApi.syncPlaySetNewQueue(PlayRequestDto(playingQueue = items.drop(from).take(MOST), playingItemPosition = at - from, startPositionTicks = Segments.msToTicks(positionMs)))
        }
        return withTimeoutOrNull(ANSWER_MS) { programme.first { it != null && it.now?.place != before?.now?.place } } != null
    }

    private fun ask(block: suspend () -> Unit) {
        scope.launch {
            door.withLock {
                try {
                    client.io(retry = false) { block() }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (_party.value != null) _news.tryEmit(PartyNews.Unheard)
                }
            }
        }
    }

    private val api get() = client.api.syncPlayApi

    fun resume() = ask { api.syncPlayUnpause() }

    fun pause() = ask { api.syncPlayPause() }

    fun seek(positionMs: Long) = ask { api.syncPlaySeek(SeekRequestDto(Segments.msToTicks(positionMs))) }

    /** Several devices reach the end of a title together: the server moves on once from [turn]. */
    fun next(turn: Turn) = ask { api.syncPlayNextItem(NextItemRequestDto(turn.place)) }

    fun previous(turn: Turn) = ask { api.syncPlayPreviousItem(PreviousItemRequestDto(turn.place)) }

    fun turnTo(turn: Turn) = ask { api.syncPlaySetPlaylistItem(SetPlaylistItemRequestDto(turn.place)) }

    fun queue(items: List<UUID>, end: Boolean) = ask { api.syncPlayQueue(QueueRequestDto(items.take(MOST), if (end) GroupQueueMode.QUEUE else GroupQueueMode.QUEUE_NEXT)) }

    /** This device could go on from [positionMs]. */
    override fun ready(place: UUID, positionMs: Long) {
        val at = now().local()
        ask { api.syncPlayReady(ReadyRequestDto(`when` = at, positionTicks = Segments.msToTicks(positionMs), isPlaying = false, playlistItemId = place)) }
    }

    /** This device has to wait for the network at [positionMs], and the others with it. */
    override fun stalled(place: UUID, positionMs: Long) {
        val at = now().local()
        ask { api.syncPlayBuffering(BufferRequestDto(`when` = at, positionTicks = Segments.msToTicks(positionMs), isPlaying = false, playlistItemId = place)) }
    }

    /** Whether the others go on without waiting for this device. */
    override fun excuse(on: Boolean) = ask { api.syncPlaySetIgnoreWait(IgnoreWaitRequestDto(on)) }

    fun stepAside() {
        if (_party.value == null || _aside.value) return
        _aside.value = true
        excuse(true)
    }

    fun comeBack() {
        if (!_aside.value) return
        _aside.value = false
        excuse(false)
    }

    private suspend fun quiet(block: suspend () -> Unit) {
        try {
            client.io(retry = false) { block() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }
}

private fun GroupStateType.ours() = when (this) {
    GroupStateType.IDLE -> PartyState.IDLE
    GroupStateType.WAITING -> PartyState.WAITING
    GroupStateType.PAUSED -> PartyState.PAUSED
    GroupStateType.PLAYING -> PartyState.PLAYING
}

private fun GroupInfoDto.party() = Party(groupId, groupName, participants, state.ours())

/** The SDK takes times in this device's time zone. */
private fun Long.local(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(this), ZoneId.systemDefault())
