package com.medram.aurelplayer.wishes

import android.Manifest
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
import androidx.core.app.NotificationCompat
import com.medram.aurelplayer.AurelApp
import com.medram.aurelplayer.MainActivity
import com.medram.aurelplayer.R
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Asked
import com.medram.aurelplayer.core.AurelServer
import com.medram.aurelplayer.core.Awaited
import com.medram.aurelplayer.core.Change
import com.medram.aurelplayer.core.Part
import com.medram.aurelplayer.core.SettingsStore
import com.medram.aurelplayer.core.Wish
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Asking stops being worth a look after this long. */
private const val DAYS_60 = 60 * 86_400_000L

/**
 * What this device asked Aurel Server for, and the word that it has come. The library tells of new titles while the app is
 * open; while it is closed a job looks now and then, only as long as something is awaited.
 */
class Asks(
    private val aurel: AurelServer, private val settings: SettingsStore, private val now: () -> Long = System::currentTimeMillis,
    private val tell: (Asked, UUID) -> Unit,
) {
    private val checking = Mutex()

    /** Goes on when the page it was asked from is left: the server may take a minute to answer, and does it all the same. */
    suspend fun ask(wish: Wish, had: Int, part: Part, seasons: List<Int>, quiet: Boolean = false) = withContext(NonCancellable) {
        aurel.ask(wish, part, seasons, quiet)
        settings.updateAsked { all -> all.filter { it.imdb != wish.imdb } + Asked(wish.imdb, wish.series, wish.name, had, now()) }
    }

    suspend fun takeBack(imdb: String) = withContext(NonCancellable) {
        aurel.takeBack(imdb)
        settings.updateAsked { all -> all.filter { it.imdb != imdb } }
    }

    /** Looks what has come, and tells it once. */
    suspend fun check() = checking.withLock {
        val asked = settings.asked.first()
        if (asked.isEmpty()) return@withLock
        val waiting = aurel.awaited()
        // Without an answer from all of the server, a title that is not named may only be hidden.
        if (!waiting.whole) return@withLock
        val done = asked.filter { it.at < now() - DAYS_60 }.toMutableList()
        for (ask in asked - done.toSet()) {
            val item = if (come(ask, waiting.items.find { it.imdb == ask.imdb })) aurel.item(ask.imdb) else null
            if (item != null) {
                tell(ask, item)
                done += ask
            }
        }
        if (done.isNotEmpty()) settings.updateAsked { it - done.toSet() }
    }

    /** Whether more of it is there than before it was asked for. [still] is what the server says it lacks of it. */
    private suspend fun come(ask: Asked, still: Awaited?): Boolean = when {
        !ask.series -> still == null
        still != null -> still.have > ask.had
        // A whole series is no longer waited for, but neither is one the server has only just added to its lists.
        else -> ask.had == 0 || aurel.title(ask.imdb, true).seasons.sumOf { it.have } > ask.had
    }

    /** Looks whenever the library has changed, and lets the job stand by while something is awaited. */
    internal fun start(app: AurelApp, scope: CoroutineScope, changes: SharedFlow<Change>) {
        scope.launch { settings.asked.map { it.isNotEmpty() }.distinctUntilChanged().collect { if (it) AskedJob.schedule(app) else AskedJob.cancel(app) } }
        scope.launch {
            changes.conflate().collect {
                // A film is announced before its data is whole, and a season comes one episode at a time.
                delay(10_000)
                quietly()
                delay(20_000)
            }
        }
    }

    /** False when it could not look. */
    suspend fun quietly(): Boolean = try {
        check()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }
}

/** Looks for what was asked for while the app is closed. */
class AskedJob : JobService() {
    private val scope = MainScope()
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = scope.launch {
            app.asks.quietly()
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return false
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    internal companion object {
        const val ID = 7406

        fun schedule(ctx: Context) {
            val jobs = ctx.getSystemService(JobScheduler::class.java) ?: return
            if (jobs.getPendingJob(ID) != null) return
            val job = JobInfo.Builder(ID, ComponentName(ctx, AskedJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(3_600_000L).setPersisted(true).build()
            runCatching { jobs.schedule(job) }
        }

        fun cancel(ctx: Context) {
            ctx.getSystemService(JobScheduler::class.java)?.cancel(ID)
        }
    }
}

/** Says that a title has come. A tap opens its page. */
internal fun tellAsked(ctx: Context, asked: Asked, item: UUID) {
    if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
    val notes = ctx.getSystemService(NotificationManager::class.java) ?: return
    if (Build.VERSION.SDK_INT >= 26) notes.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.asked_channel), NotificationManager.IMPORTANCE_DEFAULT))
    val open = Intent(ctx, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra(MainActivity.EXTRA_ITEM, item.toString()).putExtra(MainActivity.EXTRA_SERVER, ctx.app.client.session?.serverId)
    val note = NotificationCompat.Builder(ctx, CHANNEL)
        .setSmallIcon(R.drawable.ic_notification).setAutoCancel(true)
        .setContentTitle(asked.name).setContentText(ctx.getString(if (asked.series) R.string.asked_ready_part else R.string.asked_ready))
        // Each title has an intent of its own, or the last one would be opened by all of them.
        .setContentIntent(PendingIntent.getActivity(ctx, asked.imdb.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    runCatching { notes.notify(asked.imdb, AskedJob.ID, note.build()) }
}

private const val CHANNEL = "asked"
