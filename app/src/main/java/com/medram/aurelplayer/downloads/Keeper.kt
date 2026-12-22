package com.medram.aurelplayer.downloads

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import com.medram.aurelplayer.AurelApp
import com.medram.aurelplayer.app
import com.medram.aurelplayer.core.Download
import com.medram.aurelplayer.core.KeepSettings
import com.medram.aurelplayer.core.Place
import com.medram.aurelplayer.core.Step
import com.medram.aurelplayer.core.Transfer
import com.medram.aurelplayer.core.isNear
import com.medram.aurelplayer.core.keep
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/**
 * Decides when titles come to this device. There is one transfer at a time. A service keeps the app alive while it runs;
 * what is left when the network goes away, or the device is restarted, a job brings as soon as that is possible again.
 */
class Keeper(private val app: AurelApp, private val scope: CoroutineScope) {
    private val client = app.client
    private val kept = client.downloads
    private val transfer = Transfer(client, app.http, ::allowed)
    private val running = Mutex()

    @Volatile private var choices = KeepSettings()

    /** The system has ended the service for having run too long. It may only start again once the app was opened. */
    @Volatile internal var spent = false

    fun start() {
        scope.launch {
            app.settings.keep.collect {
                choices = it
                kept.tidy = it.tidy
                go()
            }
        }
        scope.launch { app.settings.session.map { it?.userId }.distinctUntilChanged().collect { go() } }
    }

    /** Goes through with what a page asked for even when that page is left meanwhile. */
    private suspend fun surely(work: suspend () -> Unit) = scope.async { work() }.await()

    /** Puts titles in line, on the storage that was chosen for them. */
    suspend fun keep(ids: List<UUID>, version: String? = null) = surely {
        client.keep(ids, version, choices.place.takeIf { it.isNotEmpty() }?.let(::File))
        go()
    }

    /** The storage that new titles go to. */
    fun place(all: List<Place>): Place? = all.find { it.root.path == choices.place } ?: all.firstOrNull()

    suspend fun pause(ids: List<UUID>) = surely { kept.pause(ids) }

    suspend fun resume(ids: List<UUID>) = surely {
        kept.resume(ids)
        go()
    }

    suspend fun remove(ids: List<UUID>) = surely { kept.remove(ids) }

    /** Frees the space that titles of other accounts take. */
    suspend fun removeOthers() = surely { kept.removeOthers() }

    /** False while titles have to wait for a network that costs nothing. */
    fun allowed(): Boolean =
        !choices.wifiOnly || client.isNear || app.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered != true

    /** Brings what waits: now if that is possible, or else as soon as it is. */
    fun go() {
        scope.launch {
            kept.open(client.session?.userId)
            if (!kept.pending()) {
                if (!running.isLocked) DownloadJob.cancel(app)
                return@launch
            }
            if (allowed() && client.online.value && !spent && DownloadService.start(app)) return@launch
            if (!running.isLocked) DownloadJob.schedule(app, choices.wifiOnly)
        }
    }

    /** The app is on the screen. */
    fun seen() {
        spent = false
        go()
    }

    /** The service's turn. The job, should it be at work, stops for it, and stands by in case the service is ended. */
    internal suspend fun serve() {
        DownloadJob.schedule(app, choices.wifiOnly, afterMs = 15 * 60_000L)
        running.lock()
        work()
        if (kept.pending()) handOver() else DownloadJob.cancel(app)
    }

    /** The service ends before everything is here. */
    internal fun handOver() = DownloadJob.schedule(app, choices.wifiOnly)

    /** The job's turn. False when something is left. */
    internal suspend fun fillIn(): Boolean {
        if (!running.tryLock()) return false
        work()
        return !kept.pending()
    }

    private suspend fun work() {
        fun those(step: Step) = kept.list.value.filter { it.step == step }.map { it.item.id }.toSet()
        try {
            kept.open(client.session?.userId)
            val ready = those(Step.READY)
            val failed = those(Step.FAILED)
            withContext(Dispatchers.IO) { transfer.run() }
            fun new(step: Step, old: Set<UUID>): List<Download> = kept.list.value.filter { it.step == step && it.item.id !in old }
            DownloadNotes.done(app, new(Step.READY, ready), new(Step.FAILED, failed))
        } finally {
            running.unlock()
        }
    }
}

/** Goes on with the downloads while the app is closed. The system lets it run for some minutes at a time. */
class DownloadJob : JobService() {
    private val scope = MainScope()
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = scope.launch {
            val done = app.keeper.fillIn()
            jobFinished(params, !done)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    internal companion object {
        const val ID = 7403

        fun schedule(ctx: Context, wifiOnly: Boolean, afterMs: Long = 0) {
            val job = JobInfo.Builder(ID, ComponentName(ctx, DownloadJob::class.java))
                .setRequiredNetworkType(if (wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY)
                .setMinimumLatency(afterMs)
                .setBackoffCriteria(10 * 60_000L, JobInfo.BACKOFF_POLICY_LINEAR)
                .setPersisted(true)
                .build()
            runCatching { ctx.getSystemService(JobScheduler::class.java)?.schedule(job) }
        }

        fun cancel(ctx: Context) {
            ctx.getSystemService(JobScheduler::class.java)?.cancel(ID)
        }
    }
}
