package com.medram.aurelplayer.update

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.medram.aurelplayer.MainActivity
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app

/**
 * The periodic background check (6, 12 or 24 hours): downloads a newer build when the network allows it and posts a
 * notification once per version, "ready to install" or "available". Nothing runs while updates are stopped.
 */
class UpdateJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread({
            run(applicationContext)
            jobFinished(params, false)
        }, "aurel-update-check").start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        const val EXTRA_OPEN_UPDATE = "open_update"
        private const val JOB_ID = 7402
        private const val CHANNEL = "updates"

        internal fun run(ctx: Context) {
            val u = ctx.app.updater
            if (u.stopped) return
            val r = runCatching { u.latest() }.getOrNull() ?: return
            u.offer(r)
            val ready = u.state.value is UpdateState.Ready || (u.networkAllowed() && u.downloadBlocking(r))
            val (what, title) = if (ready) "ready" to ctx.getString(R.string.update_notify_ready, r.name)
            else "available" to ctx.getString(R.string.update_notify_available, r.name)
            if (u.shouldNotify(r, what)) notify(ctx, title, r.notes.lineSequence().firstOrNull { it.isNotBlank() && !it.startsWith("#") }.orEmpty())
        }

        private fun notify(ctx: Context, title: String, text: String) {
            if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.update_channel), NotificationManager.IMPORTANCE_DEFAULT))
            }
            val open = Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_OPEN_UPDATE, true)
            val pi = PendingIntent.getActivity(ctx, JOB_ID, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            @Suppress("DEPRECATION")
            val b = (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, CHANNEL) else Notification.Builder(ctx))
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true)
            runCatching { nm.notify(JOB_ID, b.build()) }
        }

        /** (Re)schedules the job only when it is missing or its interval changed, so daily app opens never reset it. */
        fun schedule(c: Context) {
            val app = c.applicationContext
            val js = app.getSystemService(JobScheduler::class.java) ?: return
            if (app.app.updater.stopped) {
                js.cancel(JOB_ID)
                return
            }
            val interval = app.app.updater.intervalHours.coerceAtLeast(1) * 60L * 60L * 1000L
            val current = js.getPendingJob(JOB_ID)
            if (current != null && current.intervalMillis == interval) return
            runCatching {
                js.schedule(
                    JobInfo.Builder(JOB_ID, ComponentName(app, UpdateJob::class.java))
                        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                        .setPeriodic(interval)
                        .setPersisted(true)
                        .build(),
                )
            }
        }
    }
}
