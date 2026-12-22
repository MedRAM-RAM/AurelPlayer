package com.medram.aurelplayer.core

import java.io.EOFException
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.BufferedSource

/**
 * Listens to titles without playing them. The server sends their sound alone, plain and small, whatever format it is kept in:
 * ten minutes are nine megabytes and take it a few seconds.
 */
class Ear(private val client: JellyfinClient, private val http: OkHttpClient) {
    /** One thing after the other: the server has a film to send as well. */
    private val work = Mutex()

    /** Hands the sound of [id] from [fromMs] on to [heard], piece by piece, until [lengthMs] of it were heard or it ends. */
    suspend fun listen(id: UUID, version: String?, fromMs: Long, lengthMs: Long, heard: (ShortArray, Int) -> Unit): Unit = work.withLock {
        // Each stretch is an encoding of its own on the server.
        val session = UUID.randomUUID().toString().replace("-", "")
        val request = Request.Builder().url(client.soundUrl(id, version, fromMs, session)).header("Authorization", client.authHeader()).build()
        try {
            http.answer(request) { answer ->
                if (!answer.isSuccessful) throw IOException("HTTP ${answer.code}")
                val sound = answer.body.source()
                skipHeader(sound)
                val samples = ShortArray(8_192)
                var left = lengthMs * Sound.RATE / 1000
                while (left > 0) {
                    currentCoroutineContext().ensureActive()
                    // Half a sample may have come so far; the rest of it is on its way.
                    if (!sound.request(2)) break
                    val bytes = sound.readByteArray(minOf(left, samples.size.toLong(), sound.buffer.size / 2) * 2)
                    val n = bytes.size / 2
                    for (i in 0 until n) samples[i] = (bytes[2 * i + 1].toInt() shl 8 or (bytes[2 * i].toInt() and 0xff)).toShort()
                    heard(samples, n)
                    left -= n
                }
            }
        } finally {
            // The server would go on to the end of the film otherwise.
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching { http.newCall(Request.Builder().url(client.silenceUrl(session)).header("Authorization", client.authHeader()).delete().build()).execute().close() }
            }
        }
    }

    /** Some servers put the header of a sound file in front, others begin with the sound. */
    private fun skipHeader(sound: BufferedSource) {
        if (!sound.request(12) || sound.buffer.snapshot(4).utf8() != "RIFF") return
        sound.skip(12)
        try {
            while (true) {
                val name = sound.readUtf8(4)
                val size = sound.readIntLe().toLong() and 0xffffffffL
                if (name == "data") return
                sound.skip(size + (size and 1))
            }
        } catch (_: EOFException) {
            throw IOException("No sound")
        }
    }
}

/** What was found out about the intro and the credits of an episode: null while it is open, an empty range where there is none. */
private data class Known(val intro: LongRange? = null, val outro: LongRange? = null, val compared: Set<UUID> = emptySet()) {
    fun part(type: SegmentType) = if (type == SegmentType.INTRO) intro else outro

    fun with(type: SegmentType, part: LongRange) = if (type == SegmentType.INTRO) copy(intro = part) else copy(outro = part)

    val segments: List<Segment> get() = listOf(SegmentType.INTRO, SegmentType.OUTRO).mapNotNull { type ->
        part(type)?.takeIf { !it.isEmpty() }?.let { Segment(type, it.first, it.last) }
    }
}

/**
 * Finds the intro and the credits of an episode where the server knows nothing of them: they are what its sound has in common
 * with that of the episodes beside it. What was found is kept in [dir], for those as well, so the next one is known beforehand.
 */
class Recognizer(private val client: JellyfinClient, private val ear: Ear, private val dir: File) {
    private val work = Mutex()

    /** What was found out about [id] before. */
    suspend fun known(id: UUID): List<Segment> = read(id).segments

    /** Listens to [item] and the episodes beside it until the [wanted] parts are known. Each is told to [found] at once: the intro may be on. */
    suspend fun look(item: Item, wanted: Set<SegmentType>, found: (List<Segment>) -> Unit): Unit = work.withLock {
        val before = read(item.id)
        val open = wanted.filter { before.part(it) == null }
        if (open.isEmpty() || item.kind != ItemKind.EPISODE || !item.lasts()) return found(before.segments)
        val next = client.following(item, NEIGHBOURS)
        val beside = (next.take(1) + listOfNotNull(client.previousEpisode(item)) + next.drop(1)).distinctBy { it.id }
            .filter { it.seasonId == item.seasonId && it.isPlayable && it.lasts() && it.id !in before.compared }
        for (other in beside.take(NEIGHBOURS - before.compared.size)) {
            for (type in open) if (read(item.id).part(type) == null && compare(item, other, type)) found(read(item.id).segments)
            change(item.id) { it.copy(compared = it.compared + other.id) }
        }
        // Two episodes that have nothing in common with it are enough to stop asking.
        if (read(item.id).compared.size >= NEIGHBOURS) for (type in open) change(item.id) { if (it.part(type) == null) it.with(type, LongRange.EMPTY) else it }
    }

    private fun Item.lasts() = (runtimeMs ?: 0) >= SHORTEST_MS

    private suspend fun compare(item: Item, other: Item, type: SegmentType): Boolean {
        val (mine, from) = print(item, type)
        val (theirs, there) = print(other, type)
        val both = withContext(Dispatchers.Default) { Refrain.of(mine, theirs) } ?: return false
        change(item.id) { it.with(type, inside(item, type, both.first, from)) }
        change(other.id) { if (it.part(type) == null) it.with(type, inside(other, type, both.second, there)) else it }
        return true
    }

    /** Where in the episode [part] is. Credits that run until its last seconds run to its end. */
    private fun inside(item: Item, type: SegmentType, part: LongRange, from: Long): LongRange {
        val end = item.runtimeMs ?: Long.MAX_VALUE
        val last = from + part.last
        return from + part.first..if (type == SegmentType.OUTRO && last > end - LAST_MS) end else last
    }

    /** What the beginning or the end of an episode sounds like, and from where on. */
    private suspend fun print(item: Item, type: SegmentType): Pair<IntArray, Long> {
        val runtime = item.runtimeMs ?: 0
        val length = if (type == SegmentType.INTRO) (runtime * 3 / 10).coerceIn(FIRST_MS / 2, FIRST_MS) else (runtime / 4).coerceAtMost(TAIL_MS)
        val from = if (type == SegmentType.INTRO) 0 else runtime - length
        val file = File(dir, "${item.id}.${type.name.lowercase(Locale.ROOT)}")
        withContext(Dispatchers.IO) { runCatching { file.takeIf { it.isFile }?.readBytes() }.getOrNull() }?.let { bytes ->
            return IntArray(bytes.size / 4).also { ByteBuffer.wrap(bytes).asIntBuffer().get(it) } to from
        }
        val print = SoundPrint()
        ear.listen(item.id, null, from, length, print::add)
        val words = print.words()
        write(file) { it.writeBytes(ByteBuffer.allocate(words.size * 4).also { b -> b.asIntBuffer().put(words) }.array()) }
        return words to from
    }

    private suspend fun read(id: UUID): Known = withContext(Dispatchers.IO) {
        val lines = runCatching { File(dir, "$id.parts").readLines() }.getOrNull() ?: return@withContext Known()
        fun range(line: String?) = line.orEmpty().split(' ').mapNotNull { it.toLongOrNull() }.takeIf { it.size == 2 }?.let { it[0]..it[1] }
        Known(range(lines.getOrNull(0)), range(lines.getOrNull(1)), lines.drop(2).mapNotNull { runCatching { UUID.fromString(it) }.getOrNull() }.toSet())
    }

    private suspend fun change(id: UUID, change: (Known) -> Known) {
        val next = change(read(id))
        val lines = listOf(next.intro, next.outro).map { r -> r?.let { "${it.first} ${it.last}" }.orEmpty() } + next.compared
        write(File(dir, "$id.parts")) { it.writeText(lines.joinToString("\n")) }
    }

    /** Writes a small file. What was not needed for longest goes when there are too many. */
    private suspend fun write(file: File, how: (File) -> Unit) = withContext(Dispatchers.IO) {
        runCatching {
            dir.mkdirs()
            how(file)
            dir.listFiles()?.takeIf { it.size > KEPT }?.sortedBy { it.lastModified() }?.dropLast(KEPT * 3 / 4)?.forEach { it.delete() }
        }
        Unit
    }

    private companion object {
        const val SHORTEST_MS = 8 * 60_000L
        const val FIRST_MS = 10 * 60_000L
        const val TAIL_MS = 7 * 60_000L
        const val LAST_MS = 8_000L
        const val NEIGHBOURS = 2
        const val KEPT = 600
    }
}
