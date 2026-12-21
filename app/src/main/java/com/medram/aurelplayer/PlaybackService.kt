package com.medram.aurelplayer

import android.content.Intent
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/** The activity owns the session. Attach that same session to Media3's notification manager. */
class PlaybackService : MediaSessionService() {
    companion object {
        var current: MediaSession? = null
    }

    override fun onCreate() {
        super.onCreate()
        val session = current
        if (session == null) stopSelf() else addSession(session)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = current

    override fun onTaskRemoved(rootIntent: Intent?) {
        current?.player?.pause()
        stopSelf()
    }

    override fun onDestroy() {
        sessions.toList().forEach { removeSession(it) }
        super.onDestroy()
    }
}
