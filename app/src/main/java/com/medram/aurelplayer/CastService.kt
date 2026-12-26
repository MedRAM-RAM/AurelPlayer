package com.medram.aurelplayer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.medram.aurelplayer.core.Order
import com.medram.aurelplayer.core.cast.Show
import com.medram.aurelplayer.downloads.DownloadNotes
import com.medram.aurelplayer.player.R as PlayerR
import com.medram.aurelplayer.ui.looks.attempt
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

/**
 * Keeps the app alive while a Chromecast or DLNA screen plays for it: the server hears from here how far the film is, and the next
 * episode is sent from here. Its note holds the controls.
 */
class CastService : Service() {
    private val scope = MainScope()
    private var awake: PowerManager.WakeLock? = null
    private var wifi: android.net.wifi.WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val now = app.casting.now.value
        // The system wants to see the note first, even when the film is over by now.
        if (!stand(now) || now == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            TOGGLE -> scope.launch { attempt { app.casting.send(Order.Toggle) } }
            STOP -> scope.launch { app.casting.end() }
        }
        if (awake == null) {
            @Suppress("DEPRECATION")
            wifi = try {
                applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)
                    ?.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "aurel:cast")?.apply { acquire() }
            } catch (e: SecurityException) {
                android.util.Log.w("AurelCast", "Wi-Fi lock unavailable")
                null
            }
            awake = getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "aurel:cast")?.apply { setReferenceCounted(false); acquire() }
            scope.launch {
                app.casting.now.distinctUntilChangedBy { it?.let { s -> listOf(s.device.playing?.item?.id, s.device.playing?.paused, s.opening) } }.collect {
                    if (it == null) stopSelf() else DownloadNotes.post(this@CastService, NOTE, note(it))
                }
            }
        }
        return START_STICKY
    }

    private fun stand(now: Show?): Boolean = runCatching {
        ServiceCompat.startForeground(this, NOTE, note(now), if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0)
    }.onFailure { android.util.Log.w("AurelCast", "Foreground notification: ${it.javaClass.simpleName}") }.isSuccess

    private fun note(now: Show?): Notification {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.cast_channel), NotificationManager.IMPORTANCE_LOW))
        }
        val b = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notification).setSilent(true).setOngoing(true).setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT).setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        val device = now?.device ?: return b.setContentTitle(getString(R.string.cast_channel)).build()
        val item = device.playing?.item
        val open = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_REMOTE, device.id).putExtra(MainActivity.EXTRA_REMOTE_NAME, device.name)
        b.setContentTitle(item?.seriesName?.let { listOfNotNull(it, item.episodeLabel).joinToString(" ") } ?: item?.name)
            .setContentText(getString(if (now.opening) R.string.elsewhere_opening else R.string.elsewhere_on, device.name))
            .setContentIntent(PendingIntent.getActivity(this, NOTE, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        if (!now.opening) b.addAction(0, getString(if (device.playing?.paused == true) PlayerR.string.player_play else PlayerR.string.player_pause), asking(TOGGLE))
        return b.addAction(0, getString(R.string.remote_stop), asking(STOP)).build()
    }

    private fun asking(what: String) =
        PendingIntent.getService(this, 0, Intent(this, CastService::class.java).setAction(what), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    override fun onDestroy() {
        awake?.takeIf { it.isHeld }?.release()
        wifi?.takeIf { it.isHeld }?.release()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TOGGLE = "toggle"
        private const val STOP = "stop"
        private const val CHANNEL = "cast"
        private const val NOTE = 7410

        /** A film is only ever sent while the app is on screen, where the system allows such a start. */
        fun start(ctx: Context) {
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, CastService::class.java)) }
                .onFailure { android.util.Log.w("AurelCast", "Start service: ${it.javaClass.simpleName}") }
        }
    }
}
