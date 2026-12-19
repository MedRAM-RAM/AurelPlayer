package com.medram.aurelplayer.player

import android.net.Uri
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** Lets a media session and its notification control any [PlaybackEngine], not only ExoPlayer. */
@UnstableApi
class EngineSessionPlayer(private val engine: () -> PlaybackEngine?) : SimpleBasePlayer(Looper.getMainLooper()) {
    @Volatile var title: String = ""
    @Volatile var artist: String? = null
    @Volatile var artworkUrl: String? = null
    @Volatile var hasNext: Boolean = false
    var onNext: (() -> Unit)? = null

    /** Call when the engine's state changed; the session reads [getState] again. */
    fun refresh() = invalidateState()

    override fun getState(): State {
        val e = engine()
        val snap = e?.snapshot()
        val commands = Player.Commands.Builder()
            .addAll(
                Player.COMMAND_PLAY_PAUSE, Player.COMMAND_STOP, Player.COMMAND_PREPARE,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, Player.COMMAND_SEEK_BACK, Player.COMMAND_SEEK_FORWARD,
                Player.COMMAND_GET_CURRENT_MEDIA_ITEM, Player.COMMAND_GET_METADATA, Player.COMMAND_GET_TIMELINE,
                Player.COMMAND_SET_SPEED_AND_PITCH,
            )
            .apply { if (hasNext) add(Player.COMMAND_SEEK_TO_NEXT) }
            .build()
        val item = MediaItem.Builder()
            .setMediaId("aurel")
            .setMediaMetadata(
                MediaMetadata.Builder().setTitle(title).setArtist(artist).setArtworkUri(artworkUrl?.let(Uri::parse)).build(),
            )
            .build()
        val data = MediaItemData.Builder("aurel")
            .setMediaItem(item)
            .setDurationUs(snap?.durationMs?.takeIf { it > 0 }?.let { it * 1000 } ?: C.TIME_UNSET)
            .setIsSeekable(true)
            .build()
        return State.Builder()
            .setAvailableCommands(commands)
            .setPlayWhenReady(snap?.isPlaying == true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(if (e == null) Player.STATE_IDLE else Player.STATE_READY)
            .setPlaylist(listOf(data))
            .setCurrentMediaItemIndex(0)
            .setContentPositionMs(snap?.positionMs ?: 0)
            .setPlaybackParameters(androidx.media3.common.PlaybackParameters(snap?.speed ?: 1f))
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady) engine()?.play() else engine()?.pause()
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val e = engine()
        when (seekCommand) {
            Player.COMMAND_SEEK_BACK -> e?.seekBack()
            Player.COMMAND_SEEK_FORWARD -> e?.seekForward()
            Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> onNext?.invoke()
            else -> if (positionMs != C.TIME_UNSET) e?.seekTo(positionMs)
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlaybackParameters(playbackParameters: androidx.media3.common.PlaybackParameters): ListenableFuture<*> {
        engine()?.setSpeed(playbackParameters.speed)
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        engine()?.pause()
        return Futures.immediateVoidFuture()
    }

    override fun handlePrepare(): ListenableFuture<*> = Futures.immediateVoidFuture()
}

/** The player the background service shows; set by the player screen's view model. */
object PlaybackHolder {
    @Volatile var player: EngineSessionPlayer? = null
}
