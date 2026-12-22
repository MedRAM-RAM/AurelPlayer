package com.medram.aurelplayer.player

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.medram.aurelplayer.core.Cue
import com.medram.aurelplayer.core.PartyState
import com.medram.aurelplayer.core.Together
import kotlin.math.abs
import kotlinx.coroutines.delay

/** The group a title plays with. */
data class Company(
    val name: String,
    /** The others in it. */
    val people: List<String>,
    /** Somebody's device is not ready yet, and everyone waits for it. */
    val waiting: Boolean = false,
)

@Composable
internal fun Company.line(): String =
    if (people.isEmpty()) "\u2068$name\u2069" else stringResource(R.string.player_with, people.joinToString(stringResource(R.string.player_names)) { "\u2068$it\u2069" })

/** Tells why the film stands still; a moment that is over at once is not worth a word. */
@Composable
internal fun WaitingNote(waiting: Boolean, modifier: Modifier) {
    val shown by produceState(false, waiting) {
        if (waiting) delay(900)
        value = waiting
    }
    AnimatedVisibility(shown, modifier, enter = fadeIn(tween(200)), exit = fadeOut(tween(150))) {
        Text(
            stringResource(R.string.player_waiting), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium,
            style = TextStyle(shadow = Shadow(Color(0xCC000000), blurRadius = 6f)),
        )
    }
}

/**
 * The player as the screen, the remote and the notification see it in a group: what is pressed here is asked of the group,
 * and happens on every device once the group says so.
 */
@OptIn(UnstableApi::class)
internal class GroupPlayer(private val own: Player, private val together: Together, private val stepMs: () -> Long) : ForwardingPlayer(own) {
    /** Where the group was asked to go. The time shown stays there until it does. */
    private var asked: Long? = null
    private var askedAt = 0L

    override fun play() = if (together.away) own.play() else together.resume()
    override fun pause() = if (together.away) own.pause() else together.pause()
    override fun setPlayWhenReady(playWhenReady: Boolean) = if (playWhenReady) play() else pause()
    override fun stop() = pause()

    override fun isPlaying(): Boolean = own.isPlaying || together.party.value?.state == PartyState.PLAYING

    override fun getCurrentPosition(): Long = asked?.takeIf { SystemClock.elapsedRealtime() - askedAt < PATIENCE_MS } ?: own.currentPosition

    override fun seekTo(positionMs: Long) {
        val end = own.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        val goal = positionMs.coerceIn(0, end)
        if (together.away) return own.seekTo(goal)
        asked = goal
        askedAt = SystemClock.elapsedRealtime()
        together.seek(goal)
    }

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) = seekTo(positionMs)
    override fun seekBack() = seekTo(currentPosition - stepMs())
    override fun seekForward() = seekTo(currentPosition + stepMs())

    // Everyone watches at the same speed.
    override fun setPlaybackSpeed(speed: Float) = Unit
    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) = Unit
    override fun getPlaybackParameters(): PlaybackParameters = PlaybackParameters.DEFAULT

    fun heard(cue: Cue) {
        val goal = asked ?: return
        if (cue.kind == Cue.Kind.SEEK && abs(cue.positionMs - goal) < 500) asked = null
    }

    private companion object {
        const val PATIENCE_MS = 3_000L
    }
}
