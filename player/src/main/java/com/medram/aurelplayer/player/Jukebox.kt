package com.medram.aurelplayer.player

import android.app.PendingIntent
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.MediaSession
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.JellyfinClient
import com.medram.aurelplayer.core.StreamInfo
import com.medram.aurelplayer.core.coverUrl
import com.medram.aurelplayer.core.heard
import com.medram.aurelplayer.core.songUrl
import kotlin.math.pow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Call

enum class Repeat { OFF, ALL, ONE }

/** What the jukebox is at: [songs] in the order they play, and the place of the one that is heard. */
data class Tune(
    val songs: List<Item>, val at: Int,
    /** It plays, or will as soon as it can. */
    val on: Boolean,
    val waiting: Boolean = false, val shuffled: Boolean = false, val repeat: Repeat = Repeat.OFF,
    /** The song could not be played, and so could none after it. */
    val failed: Boolean = false,
    /** When the music ends by itself, on the clock; 0 for the end of this song. */
    val sleepAt: Long? = null,
) {
    val song: Item get() = songs[at]
}

/** Plays songs one after the other, whatever the screen shows and when it shows nothing. */
@OptIn(UnstableApi::class)
class Jukebox(
    private val context: Context, private val client: JellyfinClient, private val http: Call.Factory, private val scope: CoroutineScope,
    /** Where a tap on the system's own controls leads. */
    private val door: () -> PendingIntent?,
    /** Told when there is a session for the system to show, and with null when it is gone. */
    private val onSession: (MediaSession?) -> Unit,
) : Player.Listener {
    private val _now = MutableStateFlow<Tune?>(null)
    val now: StateFlow<Tune?> = _now
    var session: MediaSession? = null
        private set

    private var player: ExoPlayer? = null
    private var sleeping: Job? = null
    private var ticking: Job? = null

    /** The songs in the order they had before they were mixed. */
    private var plain: List<Item>? = null
    private var tries = 0
    private var skipped = 0

    val positionMs: Long get() = player?.currentPosition?.coerceAtLeast(0) ?: 0

    /** Plays [songs] beginning with [first], or in no order at all when they are [mixed]. */
    fun play(songs: List<Item>, first: Item? = null, positionMs: Long = 0, mixed: Boolean = false) {
        if (songs.isEmpty()) return
        val from = songs.indexOf(first).coerceAtLeast(0)
        plain = songs.takeIf { mixed }
        val order = if (!mixed) songs else if (first == null) songs.shuffled() else listOf(songs[from]) + (songs.take(from) + songs.drop(from + 1)).shuffled()
        tries = 0
        skipped = 0
        val p = player ?: build().also { player = it }
        p.setMediaItems(order.map { media(it) }, if (mixed) 0 else from, positionMs)
        p.prepare()
        p.play()
        // Asked for every time: the system may have ended the service while the music rested.
        onSession(session)
        refresh()
    }

    /** Puts [songs] right after the one that plays, or behind all others at the [end]. */
    fun add(songs: List<Item>, end: Boolean) {
        val p = player ?: return play(songs)
        val at = if (end) p.mediaItemCount else p.currentMediaItemIndex + 1
        plain = plain?.plus(songs)
        p.addMediaItems(at, songs.map { media(it) })
    }

    fun remove(at: Int) {
        val p = player ?: return
        if (p.mediaItemCount == 1) {
            stop()
            return
        }
        plain = plain?.minus(p.getMediaItemAt(at).song)
        p.removeMediaItem(at)
    }

    fun move(from: Int, to: Int) { player?.moveMediaItem(from, to) }

    fun jump(at: Int) = go { it.seekToDefaultPosition(at); it.play() }

    fun toggle() = go { if (it.playWhenReady && it.playbackState != Player.STATE_ENDED && _now.value?.failed != true) it.pause() else resume(it) }

    fun play() = go(::resume)

    fun pause() { player?.pause() }

    fun next() = go { if (it.hasNextMediaItem()) it.seekToNextMediaItem() else if (it.repeatMode == Player.REPEAT_MODE_ONE) it.seekTo(0) }

    /** Back to the start of the song, or to the one before when it has hardly begun. */
    fun previous() = go { it.seekToPrevious() }

    fun seek(positionMs: Long) = go { it.seekTo(positionMs) }

    fun repeat(how: Repeat) {
        player?.repeatMode = when (how) { Repeat.OFF -> Player.REPEAT_MODE_OFF; Repeat.ALL -> Player.REPEAT_MODE_ALL; Repeat.ONE -> Player.REPEAT_MODE_ONE }
    }

    /** Mixes all songs but the one that plays, or puts them back in their order. */
    fun shuffle(on: Boolean) {
        val p = player ?: return
        val songs = songs(p)
        val song = p.currentMediaItem?.song ?: return
        val at = p.currentMediaItemIndex
        val order = if (on) listOf(song) + (songs.take(at) + songs.drop(at + 1)).shuffled() else plain ?: return
        plain = songs.takeIf { on }
        val here = order.indexOf(song).coerceAtLeast(0)
        // The song itself stays where it is, so nothing is to be heard of it.
        if (at + 1 < p.mediaItemCount) p.removeMediaItems(at + 1, p.mediaItemCount)
        if (at > 0) p.removeMediaItems(0, at)
        p.addMediaItems(0, order.take(here).map { media(it) })
        p.addMediaItems(order.drop(here + 1).map { media(it) })
        refresh()
    }

    /** Ends the music after [ms], with the song when that is 0, or not at all. */
    fun sleep(ms: Long?) {
        val p = player ?: return
        sleeping?.cancel()
        p.pauseAtEndOfMediaItems = ms == 0L
        p.volume = loudness(p.currentMediaItem)
        val until = ms?.let { if (it == 0L) 0L else System.currentTimeMillis() + it }
        if (ms != null && ms > 0) sleeping = scope.launch {
            delay((ms - FADE_MS).coerceAtLeast(0))
            val full = p.volume
            repeat(FADE_STEPS) {
                p.volume = full * (1 - (it + 1f) / FADE_STEPS)
                delay(FADE_MS / FADE_STEPS)
            }
            p.pause()
            p.volume = loudness(p.currentMediaItem)
            _now.value = _now.value?.copy(sleepAt = null)
        }
        _now.value = _now.value?.copy(sleepAt = until)
    }

    /** Ends the music and forgets the songs. The job is done when the server knows of it. */
    fun stop(): Job? {
        val p = player ?: return null
        sleeping?.cancel()
        ticking?.cancel()
        val told = tellStop(p.currentPosition)
        onSession(null)
        session?.release()
        session = null
        player = null
        plain = null
        _now.value = null
        p.release()
        return told
    }

    private fun go(act: (ExoPlayer) -> Unit) {
        val p = player ?: return
        tries = 0
        skipped = 0
        act(p)
        if (p.playbackState == Player.STATE_IDLE) p.prepare()
        refresh()
    }

    private fun resume(p: ExoPlayer) {
        if (p.playbackState == Player.STATE_ENDED) p.seekToDefaultPosition(0)
        p.play()
        onSession(session)
    }

    private fun build(): ExoPlayer {
        // The server may move to another address while its songs wait here, so theirs is made when they are opened.
        val sources = ResolvingDataSource.Factory(OkHttpDataSource.Factory(http)) { spec ->
            val uri = spec.uri
            if (uri.scheme != SCHEME) return@Factory spec
            val id = uri.lastPathSegment.orEmpty()
            spec.withUri(Uri.parse(if (uri.host == COVER) client.coverUrl(id) else client.songUrl(id, converted = uri.host == CONVERTED)))
        }
        val p = ExoPlayer.Builder(context, DefaultRenderersFactory(context).setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON))
            .setMediaSourceFactory(DefaultMediaSourceFactory(sources))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        p.addListener(this)
        session = MediaSession.Builder(context, p).setId("music")
            .setBitmapLoader(CacheBitmapLoader(DataSourceBitmapLoader.Builder(context).setDataSourceFactory(sources).build()))
            .apply { door()?.let(::setSessionActivity) }.build()
        return p
    }

    private fun media(song: Item, converted: Boolean = false): MediaItem = MediaItem.Builder()
        .setMediaId(song.id.toString())
        .setUri("$SCHEME://${if (converted) CONVERTED else SONG}/${song.id}")
        .setMimeType(if (converted) MimeTypes.APPLICATION_M3U8 else null)
        .setTag(song)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(song.name).setArtist(song.track?.artist).setAlbumTitle(song.track?.album).setTrackNumber(song.index)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                // Other apps read this, and the address of the server is none of their business.
                .setArtworkUri(song.posterUrl?.let { Uri.parse("$SCHEME://$COVER/${song.track?.albumId ?: song.id}") })
                .build(),
        )
        .build()

    private val MediaItem.song: Item get() = localConfiguration!!.tag as Item
    private val MediaItem.converted: Boolean get() = localConfiguration?.uri?.host == CONVERTED

    private fun songs(p: Player): List<Item> = List(p.mediaItemCount) { p.getMediaItemAt(it).song }

    private fun loudness(item: MediaItem?): Float = item?.song?.track?.gain?.let { 10f.pow(it / 20) }?.coerceIn(0.1f, 1f) ?: 1f

    private fun refresh() {
        val p = player ?: return
        if (p.mediaItemCount == 0) return
        val old = _now.value
        val songs = songs(p)
        val failed = p.playerError != null && old?.failed == true
        _now.value = Tune(
            // The same list again keeps a screen that shows it from being drawn anew.
            old?.songs?.takeIf { it == songs } ?: songs, p.currentMediaItemIndex,
            on = p.playWhenReady && p.playbackState != Player.STATE_ENDED && !failed, waiting = p.playbackState == Player.STATE_BUFFERING, shuffled = plain != null,
            repeat = when (p.repeatMode) { Player.REPEAT_MODE_ALL -> Repeat.ALL; Player.REPEAT_MODE_ONE -> Repeat.ONE; else -> Repeat.OFF },
            failed = failed, sleepAt = old?.sleepAt,
        )
    }

    // What the player reports

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) refresh()
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION || oldPosition.mediaItem?.mediaId != newPosition.mediaItem?.mediaId) tellStop(oldPosition.positionMs)
        else if (reason == Player.DISCONTINUITY_REASON_SEEK) tell { client.reportProgress(it, newPosition.positionMs, player?.isPlaying != true) }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        val p = player ?: return
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) { tries = 0; skipped = 0 }
        p.volume = loudness(mediaItem)
        if (p.isPlaying) tellStart()
        refresh()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        val p = player ?: return
        ticking?.cancel()
        if (isPlaying) {
            tries = 0
            skipped = 0
            if (told == null) tellStart() else tell { client.reportProgress(it, p.currentPosition, paused = false) }
            ticking = scope.launch {
                while (true) {
                    delay(TICK_MS)
                    tell { s -> client.reportProgress(s, p.currentPosition, paused = false) }
                }
            }
        } else if (!p.playWhenReady) p.currentPosition.let { at -> tell { client.reportProgress(it, at, paused = true) } }
        refresh()
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
            player?.pauseAtEndOfMediaItems = false
            _now.value = _now.value?.copy(sleepAt = null)
        }
        refresh()
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED) tellStop(player?.duration?.takeIf { it > 0 } ?: positionMs)
        refresh()
    }

    override fun onRepeatModeChanged(repeatMode: Int) = refresh()

    override fun onPlayerError(error: PlaybackException) {
        val p = player ?: return
        val item = p.currentMediaItem ?: return
        val at = p.currentMediaItemIndex
        val from = p.currentPosition
        val gone = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode == 404
        when {
            // The network's errors are numbered from 2000, those of the file's own kind from 3000 on.
            error.errorCode in 3000..4999 && !item.converted -> {
                p.replaceMediaItem(at, media(item.song, converted = true))
                p.seekTo(at, from)
                p.prepare()
            }
            error.errorCode in 2000..2999 && !gone && tries++ < TRIES -> scope.launch {
                // Asking for anything makes the client look for a server that has moved.
                runCatching { client.item(item.song.id) }
                delay(500L * tries)
                if (player === p && p.playbackState == Player.STATE_IDLE) p.prepare()
            }
            p.hasNextMediaItem() && p.repeatMode != Player.REPEAT_MODE_ONE && skipped++ < TRIES -> {
                p.seekToNextMediaItem()
                p.prepare()
            }
            else -> {
                tellStop(from)
                _now.value = _now.value?.copy(failed = true)
            }
        }
        refresh()
    }

    // What the server is told, one after the other

    private val line = Mutex()
    private var told: StreamInfo? = null

    private fun tell(what: suspend (StreamInfo) -> Unit): Job? {
        val s = told ?: return null
        return scope.launch { line.withLock { what(s) } }
    }

    private fun tellStart() {
        val p = player ?: return
        val item = p.currentMediaItem ?: return
        told = heard(item.song, item.converted)
        val at = p.currentPosition
        tell { client.reportStart(it, at) }
    }

    private fun tellStop(positionMs: Long): Job? = tell { client.reportStop(it, positionMs) }.also { told = null }

    private companion object {
        const val SCHEME = "aurel"
        const val SONG = "song"
        const val CONVERTED = "converted"
        const val COVER = "cover"
        const val TICK_MS = 10_000L
        const val FADE_MS = 6_000L
        const val FADE_STEPS = 30
        const val TRIES = 3
    }
}
