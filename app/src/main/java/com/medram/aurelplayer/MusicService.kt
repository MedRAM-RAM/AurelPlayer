package com.medram.aurelplayer

import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/** Keeps the music going while the app is out of sight, with its controls among the notifications and on the lock screen. */
class MusicService : MediaSessionService() {
    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val controls = DefaultMediaNotificationProvider.Builder(this).setNotificationId(NOTE).setChannelId("music").setChannelName(R.string.music).build()
        controls.setSmallIcon(R.drawable.ic_notification)
        setMediaNotificationProvider(controls)
        app.jukebox.session?.let(::addSession) ?: stopSelf()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = app.jukebox.session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Music that plays outlives the app's card; music that rests has nothing left to wait for.
        if (app.jukebox.now.value?.on != true) app.jukebox.stop()
    }

    override fun onDestroy() {
        sessions.toList().forEach { removeSession(it) }
        super.onDestroy()
    }

    companion object {
        private const val NOTE = 7407

        /** Runs as long as there is a [session]. The system may refuse to start it for an app out of sight. */
        fun attend(context: Context, session: MediaSession?) {
            val service = Intent(context, MusicService::class.java)
            if (session == null) context.stopService(service) else runCatching { context.startService(service) }
        }
    }
}
