package com.medram.aurelplayer.downloads

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.medram.aurelplayer.MainActivity
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Coming
import com.medram.aurelplayer.core.Download
import com.medram.aurelplayer.core.Item
import com.medram.aurelplayer.core.Step
import com.medram.aurelplayer.core.Trouble
import com.medram.aurelplayer.ui.looks.bytes
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

/** Keeps the app alive while titles come to this device, and shows how far they are. */
class DownloadService : Service() {
    private val scope = MainScope()
    private val kept get() = app.client.downloads
    private var work: Job? = null
    private var started = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        started = startId
        if (!stand()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == PAUSE) scope.launch { app.keeper.pause(kept.list.value.map { it.item.id }) }
        if (work?.isActive != true) work = scope.launch { bring() }
        return START_STICKY
    }

    /** False when the system does not let the app work in the background right now. */
    private fun stand(): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, DownloadNotes.PROGRESS, DownloadNotes.progress(this, kept.list.value, kept.active.value), type)
        true
    } catch (_: IllegalStateException) {
        false
    } catch (_: SecurityException) {
        false
    }

    private suspend fun bring() {
        val news = scope.launch {
            combine(kept.list, kept.active) { list, active -> list to active }.conflate().collect { (list, active) ->
                DownloadNotes.post(this@DownloadService, DownloadNotes.PROGRESS, DownloadNotes.progress(this@DownloadService, list, active))
                delay(1_000)
            }
        }
        val awake = getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "aurel:downloads")?.apply { setReferenceCounted(false) }
        try {
            // A title that is asked for while the last one ends comes with a start of its own.
            do {
                awake?.acquire(HOURS_6)
                app.keeper.serve()
            } while (!stopSelfResult(started))
        } finally {
            news.cancel()
            awake?.release()
        }
    }

    /** Android 15 and later let such a service run for six hours, until the app is opened again. The job goes on from there. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        app.keeper.spent = true
        stopSelf()
    }

    override fun onDestroy() {
        val cut = work?.isActive == true
        scope.cancel()
        if (cut) app.keeper.handOver()
        super.onDestroy()
    }

    companion object {
        private const val PAUSE = "pause"
        private const val HOURS_6 = 6 * 3_600_000L

        /** False when the app is in the background, where the system allows no such start. */
        fun start(ctx: Context): Boolean = runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, DownloadService::class.java)) }.isSuccess

        internal fun pausing(ctx: Context): PendingIntent =
            PendingIntent.getService(ctx, 1, Intent(ctx, DownloadService::class.java).setAction(PAUSE), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}

/** What the system's notifications say about the downloads. */
internal object DownloadNotes {
    const val PROGRESS = 7403
    private const val READY = 7404
    private const val FAILED = 7405
    private const val CHANNEL = "downloads"

    private fun builder(ctx: Context): NotificationCompat.Builder {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL, ctx.getString(R.string.downloads), NotificationManager.IMPORTANCE_LOW)
            ctx.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
        val open = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_OPEN_DOWNLOADS, true)
        return NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setSilent(true)
            .setContentIntent(PendingIntent.getActivity(ctx, PROGRESS, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    }

    fun progress(ctx: Context, all: List<Download>, coming: Coming?): Notification {
        val now = all.find { it.item.id == coming?.id }
        val waiting = all.count { it.step == Step.WAITING && it !== now }
        val b = builder(ctx).setOngoing(true).setShowWhen(false).setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentTitle(now?.item?.let(::name) ?: ctx.getString(R.string.downloads))
            .addAction(0, ctx.getString(R.string.download_pause), DownloadService.pausing(ctx))
        if (now != null && now.step != Step.READY) {
            val known = now.bytes > 0
            b.setProgress(100, (now.progress * 100).toInt(), !known)
            if (known) b.setContentText(ctx.getString(R.string.download_amount, bytes(now.done), bytes(now.bytes)))
        }
        if (waiting > 0) b.setSubText(ctx.resources.getQuantityString(R.plurals.downloads_waiting, waiting, waiting))
        return b.build()
    }

    /** Says what came while the app was perhaps closed, and what did not. */
    fun done(ctx: Context, ready: List<Download>, failed: List<Download>) {
        if (ready.isNotEmpty()) post(ctx, READY, builder(ctx).setAutoCancel(true).setContentTitle(ctx.getString(R.string.download_ready)).setContentText(names(ctx, ready)).build())
        if (failed.isNotEmpty()) {
            val why = failed.firstNotNullOfOrNull { it.trouble } ?: Trouble.SERVER
            post(ctx, FAILED, builder(ctx).setAutoCancel(true).setContentTitle(ctx.getString(R.string.download_failed, names(ctx, failed))).setContentText(ctx.getString(why.text)).build())
        }
    }

    fun post(ctx: Context, id: Int, note: Notification) {
        if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        runCatching { ctx.getSystemService(NotificationManager::class.java)?.notify(id, note) }
    }

    private fun names(ctx: Context, all: List<Download>): String = all.joinToString(ctx.getString(R.string.list_separator), limit = 3) { name(it.item) }

    private fun name(item: Item): String = item.seriesName?.let { listOfNotNull(it, item.episodeLabel).joinToString(" ") } ?: item.name
}

/** The reason in words. */
internal val Trouble.text: Int
    get() = when (this) {
        Trouble.SPACE -> R.string.trouble_space
        Trouble.REFUSED -> R.string.trouble_refused
        Trouble.GONE -> R.string.trouble_gone
        Trouble.SERVER -> R.string.trouble_server
    }
