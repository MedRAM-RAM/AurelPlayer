package com.medram.aurelplayer.core

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.jellyfin.sdk.api.client.util.ApiSerializer
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MediaStreamType

/** Brings titles to this device, one after the other, and goes on where it was interrupted. */
class Transfer(
    private val client: JellyfinClient,
    private val http: OkHttpClient,
    /** False while the viewer does not want this network to be used. */
    private val allowed: () -> Boolean = { true },
    /** What the rest of the device is left with, in bytes. */
    private val spare: Long = 200L * 1024 * 1024,
    private val rest: suspend (Long) -> Unit = ::delay,
) {
    /** DONE when nothing waits any more, LATER when the server or the network is not there. */
    enum class End { DONE, LATER }

    private class Refusal(val trouble: Trouble) : Exception()
    private class BadAnswer(code: Int) : IOException("HTTP $code")

    private val kept = client.downloads

    suspend fun run(): End {
        var misses = 0
        var bad = 0
        while (true) {
            val r = client.kept { next() } ?: return End.DONE
            if (!allowed()) return End.LATER
            val had = r.part.length()
            try {
                whileWanted(r.id) { bring(r) }
                misses = 0
                bad = 0
            } catch (e: Refusal) {
                fail(r, e.trouble)
            } catch (e: IOException) {
                bad = if (e is BadAnswer) bad + 1 else 0
                misses = if (r.part.length() > had + REWIND) 1 else misses + 1
                when {
                    r.dir.usableSpace < REWIND -> fail(r, Trouble.SPACE)
                    // The others must not wait for a file the server cannot give.
                    bad >= 3 -> fail(r, Trouble.SERVER).also { bad = 0 }
                    misses > 5 -> return End.LATER
                    else -> {
                        rest(minOf(30_000, 1_000L shl misses))
                        if (e !is BadAnswer) client.relocate()
                    }
                }
            } finally {
                kept.coming.value = null
            }
        }
    }

    private suspend fun fail(r: Record, trouble: Trouble) =
        kept.change(r.id) { if (it.step == Step.READY) it.copy(tries = Downloads.TRIES) else it.copy(step = Step.FAILED, trouble = trouble) }

    /** Runs [block] until it is done or the title is paused or taken away. */
    private suspend fun whileWanted(id: UUID, block: suspend () -> Unit) = coroutineScope {
        val work = launch { block() }
        val watch = launch {
            kept.list.first { all -> all.none { it.item.id == id && (it.step == Step.WAITING || it.step == Step.READY) } }
            work.cancel()
        }
        work.join()
        watch.cancel()
    }

    private suspend fun bring(r: Record) {
        kept.coming.value = Coming(r.id)
        if (r.step == Step.READY) return around(r.id)
        coroutineScope {
            // The server may need minutes to take the subtitles out of a big file. The film need not wait for that.
            val around = if (r.tries > 0) null else launch {
                try {
                    around(r.id)
                } catch (_: IOException) {
                    // The film itself tells whether the server is still there.
                }
            }
            while (!video(r.id)) rest(1_000)
            around?.join()
        }
    }

    private suspend fun giveWay() {
        while (client.busy) rest(1_000)
    }

    // ---- The film ----

    /** Brings the file, from where it broke off. False when the player needed the way to the server. */
    private suspend fun video(id: UUID): Boolean {
        giveWay()
        val r = kept.record(id) ?: return true
        val at = (r.part.length() - REWIND).coerceAtLeast(0)
        if (r.dir.usableSpace - spare < r.bytes - at) throw Refusal(Trouble.SPACE)
        val url = client.api.createUrl("/Items/{itemId}/Download", pathParameters = mapOf("itemId" to r.source), ignorePathParameters = false)
        val request = Request.Builder().url(url).header("Accept-Encoding", "identity")
        if (at > 0) {
            request.header("Range", "bytes=$at-")
            r.stamp?.let { request.header("If-Range", it) }
        }
        return http.answer(request.build()) { answer ->
            when (answer.code) {
                200, 206 -> Unit
                401, 403 -> throw Refusal(Trouble.REFUSED)
                404, 410 -> throw Refusal(Trouble.GONE)
                else -> {
                    if (answer.code == 416) r.part.delete()
                    throw BadAnswer(answer.code)
                }
            }
            // The sign-in page of a public network answers for every address.
            if (answer.header("Content-Type").orEmpty().startsWith("text/html")) throw IOException("Not the server")
            val range = answer.header("Content-Range")?.let(rangePattern::find)?.groupValues
            val from = if (answer.code == 206) range?.get(1)?.toLongOrNull() ?: throw BadAnswer(206) else 0
            val total = if (answer.code == 206) range?.get(2)?.toLongOrNull() ?: 0 else answer.body.contentLength().coerceAtLeast(0)
            if (from > at || answer.code == 206 && r.stamp == null && total != r.bytes) {
                // Another file than the one that was begun, or not the part that was asked for.
                r.part.delete()
                throw IOException("Not the same file")
            }
            val stamp = answer.header("ETag")?.takeIf { it.startsWith('"') } ?: answer.header("Last-Modified")
            if (total != r.bytes || stamp != r.stamp) kept.change(id) { it.copy(bytes = if (total > 0) total else it.bytes, stamp = stamp) }
            if (r.dir.usableSpace - spare < total - from) throw Refusal(Trouble.SPACE)
            val done = copy(id, answer, r.part, from) ?: return@answer false
            if (done < total) throw IOException("Cut off")
            if (!r.part.renameTo(r.video)) throw IOException("Cannot keep the file")
            kept.change(id) { it.copy(step = Step.READY, bytes = done) }
            true
        }
    }

    /** Writes what comes behind the first [from] bytes. Returns how long the file is then, or null when it had to give way. */
    private suspend fun copy(id: UUID, answer: Response, to: File, from: Long): Long? {
        RandomAccessFile(to, "rw").use { it.setLength(from) }
        val source = answer.body.byteStream()
        val part = ByteArray(256 * 1024)
        var done = from
        var speed = 0L
        var marked = from
        var mark = System.nanoTime()
        FileOutputStream(to, true).use { out ->
            while (true) {
                val n = source.read(part)
                if (n < 0) break
                out.write(part, 0, n)
                done += n
                kotlin.coroutines.coroutineContext.ensureActive()
                if (client.busy) return null
                val passed = System.nanoTime() - mark
                if (passed < 500_000_000) continue
                val now = (done - marked) * 1_000_000_000 / passed
                speed = if (speed == 0L) now else (speed * 3 + now) / 4
                kept.progress(id, done)
                kept.coming.value = Coming(id, speed)
                mark += passed
                marked = done
            }
            // The name of the finished file must never stand for one that is not on the storage yet.
            out.fd.sync()
        }
        return done
    }

    // ---- What belongs around it ----

    private val patient by lazy { http.newBuilder().readTimeout(6, TimeUnit.MINUTES).build() }

    /** Brings what is still missing around the film: pictures, subtitles, seek previews and the parts that can be skipped. */
    private suspend fun around(id: UUID) {
        val r = kept.record(id) ?: return
        val item = client.map(r.dto)
        val streams = r.dto.mediaSources.orEmpty().let { all -> all.firstOrNull { it.id == r.source } ?: all.firstOrNull() }?.mediaStreams.orEmpty()
        var missing = 0
        suspend fun want(url: String?, file: File, by: OkHttpClient = http) {
            if (url != null && !file.isFile && !fetch(url, file, by)) missing++
        }
        Picture.entries.forEach { want(it.url(item), r.picture(it)) }
        if (r.tries == 0) {
            val parts = client.segments(id, item)
            kept.change(id) { it.copy(segments = parts) }
        }
        val series = item.seriesId
        if (series != null && !r.series.isFile) {
            val dto = runCatching { client.dto(series) }.getOrNull()
            if (dto == null) missing++ else withContext(Dispatchers.IO) { r.series.writeText(ApiSerializer.json.encodeToString(BaseItemDto.serializer(), dto)) }
        }
        val texts = streams.filter { it.type == MediaStreamType.SUBTITLE && SubtitleFormats.isText(it.codec) }
        suspend fun words(own: Boolean) = texts.filter { it.isExternal != own }.forEach { want(client.track(it, id, r.source).deliveryUrl, r.subtitle(it.index, it.codec), patient) }
        words(own = false)
        client.trickplay(r.dto, r.source)?.let { t ->
            repeat((t.count + t.perTile - 1) / t.perTile) { want(client.trickplayUrl(id, t.width, it, r.source), r.tile(t.width, it)) }
        }
        // The film's own subtitles come last: the server has to read the whole file for them.
        words(own = true)
        kept.change(id) { it.copy(tries = if (missing == 0) Downloads.TRIES else it.tries + 1) }
    }

    /** False when the server does not have it. */
    private suspend fun fetch(url: String, to: File, by: OkHttpClient): Boolean {
        giveWay()
        return by.answer(Request.Builder().url(url).build()) { answer ->
            if (!answer.isSuccessful) return@answer false
            val fresh = File(to.path + ".new")
            fresh.outputStream().use { answer.body.byteStream().copyTo(it) }
            fresh.renameTo(to)
        }
    }

    /** Reads an answer on a thread that may wait. Cancelling cuts the connection, so that a stalled one does not hold anybody. */
    private suspend fun <T> OkHttpClient.answer(request: Request, read: suspend (Response) -> T): T = coroutineScope {
        val call = newCall(request)
        val guard = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        try {
            call.await().use { withContext(Dispatchers.IO) { read(it) } }
        } finally {
            guard.cancel()
        }
    }

    private companion object {
        /** What is brought again when a file goes on: the end of it may be missing after a power cut. */
        const val REWIND = 1024L * 1024
        val rangePattern = Regex("bytes (\\d+)-\\d+/(\\d+)")
    }
}
