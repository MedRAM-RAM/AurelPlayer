package com.medram.aurelplayer

import android.content.Intent
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.medram.aurelplayer.player.PlaybackHolder

/**
 * Keeps the sound playing, with a notification, while the player screen is in the background.
 * The player itself lives in the screen's view model; this service only shows and controls it.
 */
@UnstableApi
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val player = PlaybackHolder.player
        if (player == null) {
            stopSelf()
            return
        }
        session = MediaSession.Builder(this, player).setId("aurel-background").build().also { addSession(it) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // The app was swiped away: stop the sound too.
        PlaybackHolder.player?.let { if (it.isPlaying) it.pause() }
        stopSelf()
    }

    override fun onDestroy() {
        session?.release()
        session = null
        super.onDestroy()
    }
}
