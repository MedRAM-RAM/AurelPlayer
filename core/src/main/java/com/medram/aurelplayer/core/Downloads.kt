package com.medram.aurelplayer.core

import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.api.client.util.ApiSerializer
import org.jellyfin.sdk.model.api.BaseItemDto
import org.json.JSONArray
import org.json.JSONObject

/** Where a title stands on its way to this device. */
enum class Step { WAITING, PAUSED, FAILED, READY }

/** Why a title did not come. */
enum class Trouble { SPACE, REFUSED, GONE, SERVER }

/** A title kept on this device, or on its way here. */
data class Download(
    /** With the pictures that are here and the viewer's place in it as this device knows it. */
    val item: Item,
    /** The version of the title that is kept. */
    val source: String,
    /** The size of its file, 0 when the server did not tell, and how much of it is here. */
    val bytes: Long,
    val done: Long = 0,
    val step: Step = Step.WAITING,
    val trouble: Trouble? = null,
    val added: Long = 0,
) {
    val progress: Float get() = if (step == Step.READY) 1f else if (bytes > 0) (done.toFloat() / bytes).coerceIn(0f, 1f) else 0f
}

/** The title that is coming right now. [speed] is in bytes a second, 0 until it is known. */
data class Coming(val id: UUID, val speed: Long = 0)

/** All that is known of a kept title, as its folder holds it. */
internal data class Record(
    val dir: File,
    val dto: BaseItemDto,
    val user: UUID,
    val source: String,
    val bytes: Long,
    val added: Long,
    val step: Step = Step.WAITING,
    val trouble: Trouble? = null,
    /** The server's mark of the file, so that a part of it is never continued with another file's bytes. */
    val stamp: String? = null,
    val segments: List<Segment> = emptyList(),
    /** How often what belongs around the video was asked for. */
    val tries: Int = 0,
    val positionMs: Long = 0,
    val played: Boolean = false,
    /** When it was watched here without the server knowing, or null when it knows. */
    val seen: Long? = null,
) {
    val id: UUID get() = dto.id
    val video get() = File(dir, "video")
    val part get() = File(dir, "video.part")
    fun picture(kind: Picture) = File(dir, kind.file)
    fun subtitle(index: Int, codec: String?) = File(dir, "subtitle-$index.${SubtitleFormats.extension(codec)}")
    fun tile(width: Int, n: Int) = File(dir, "preview-$width-$n")
    val series get() = File(dir, "series.json")
}

internal enum class Picture(val file: String, val url: (Item) -> String?) {
    POSTER("poster", { it.posterUrl }),
    // A title without a picture of its own shows its backdrop; that one is kept anyway.
    THUMB("thumb", { item -> item.thumbUrl.takeIf { it != item.backdropUrl } }),
    BACKDROP("backdrop", { it.backdropUrl }),
    LOGO("logo", { it.logoUrl }),
}

/** How far a title was watched here that is not kept any more, while the server still has to hear of it. */
internal data class Note(val id: UUID, val user: UUID, val positionMs: Long, val played: Boolean, val seen: Long)

/**
 * The titles kept on this device. Each has a folder of its own with the original file, its subtitles, pictures and seek
 * previews, and what the server said about it. The folders are all there is: nothing else remembers what is kept.
 */
class Downloads internal constructor(private val roots: () -> List<File>, private val show: (BaseItemDto) -> Item) {
    private class Entry(val record: Record, val shown: Download)

    private val entries = LinkedHashMap<UUID, Entry>()
    private var owner: UUID? = null
    private val _list = MutableStateFlow<List<Download>>(emptyList())

    /** What is here or on its way, in the order it was asked for. */
    val list: StateFlow<List<Download>> = _list.asStateFlow()

    internal val coming = MutableStateFlow<Coming?>(null)
    val active: StateFlow<Coming?> = coming.asStateFlow()

    /** Takes a title away once it was watched here to its end. */
    @Volatile var tidy = false

    private suspend fun <T> locked(block: () -> T): T = withContext(Dispatchers.IO) { synchronized(entries, block) }

    private fun folders() = roots().flatMap { it.listFiles().orEmpty().toList() }.filter { it.isDirectory }

    /** Shows what [user] keeps here. What others keep stays where it is. */
    suspend fun open(user: UUID?) = locked {
        if (user == owner) return@locked
        owner = user
        entries.clear()
        if (user != null) folders().mapNotNull(::read).filter { it.user == user }.sortedBy { it.added }.forEach(::put)
        publish()
    }

    /** How much space the titles take that other users of this device keep. */
    suspend fun others(): Long = locked { foreign().sumOf { dir -> dir.walk().filter { it.isFile }.sumOf { it.length() } } }

    suspend fun removeOthers() = locked {
        val gone = foreign()
        remember(gone.mapNotNull(::read))
        gone.forEach { it.deleteRecursively() }
    }

    private fun foreign() = folders().filter { dir -> entries.values.none { it.record.dir == dir } }

    suspend fun pause(ids: Collection<UUID>) = change(ids) { if (it.step == Step.WAITING) it.copy(step = Step.PAUSED) else it }

    /** Goes on with titles that were paused or did not come. */
    suspend fun resume(ids: Collection<UUID>) = change(ids) { if (it.step == Step.READY) it else it.copy(step = Step.WAITING, trouble = null) }

    suspend fun remove(ids: Collection<UUID>) {
        val gone = locked { ids.mapNotNull { entries.remove(it)?.record }.also { remember(it); publish() } }
        withContext(Dispatchers.IO) { gone.forEach { it.dir.deleteRecursively() } }
    }

    /** True while there is something to bring. */
    suspend fun pending(): Boolean = next() != null

    /** Puts a title at the end of the line. Without a [root] it goes to the first place there is. */
    internal suspend fun add(dto: BaseItemDto, user: UUID, source: String, bytes: Long, root: File? = null) = locked {
        if (user != owner || dto.id in entries) return@locked
        val places = roots()
        val place = places.find { it == root } ?: places.first()
        val dir = File(place, dto.id.toString())
        // What is left there belongs to another user, or to nobody.
        dir.deleteRecursively()
        if (!dir.mkdirs()) throw java.io.IOException("No room for downloads")
        File(place, ".nomedia").createNewFile()
        File(dir, ITEM).put(ApiSerializer.json.encodeToString(BaseItemDto.serializer(), dto))
        val data = dto.userData
        val last = entries.values.maxOfOrNull { it.record.added } ?: 0
        val record = Record(
            dir, dto, user, source, bytes, added = maxOf(System.currentTimeMillis(), last + 1),
            positionMs = data?.playbackPositionTicks?.let(Segments::ticksToMs) ?: 0, played = data?.played == true,
        )
        record.write()
        put(record)
        publish()
    }

    internal suspend fun record(id: UUID): Record? = locked { entries[id]?.record }

    /** The next thing to do: the title that waits longest, or one that is here but still lacks something around it. */
    internal suspend fun next(): Record? = locked {
        val all = entries.values.map { it.record }
        all.firstOrNull { it.step == Step.WAITING } ?: all.firstOrNull { it.step == Step.READY && it.tries in 1 until TRIES }
    }

    internal suspend fun records(): List<Record> = locked { entries.values.map { it.record } }

    internal suspend fun change(id: UUID, edit: (Record) -> Record) = change(listOf(id), edit)

    private suspend fun change(ids: Collection<UUID>, edit: (Record) -> Record) = locked {
        ids.forEach { id ->
            val old = entries[id]?.record ?: return@forEach
            val new = edit(old)
            if (new === old) return@forEach
            new.write()
            put(new)
        }
        publish()
    }

    internal suspend fun progress(id: UUID, done: Long) = locked {
        val e = entries[id] ?: return@locked
        entries[id] = Entry(e.record, e.shown.copy(done = done))
        publish()
    }

    // ---- What was watched ----

    /** Notes how far the viewer got with a kept title. [known] when the server has it from someone else already. */
    internal suspend fun watched(id: UUID, positionMs: Long, played: Boolean? = null, known: Boolean = false) = locked {
        val e = entries[id] ?: return@locked
        val seen = if (played != null) positionMs to played else place(positionMs, e.shown.item.runtimeMs)
        val new = e.record.copy(positionMs = seen.first, played = seen.second, seen = if (known) null else System.currentTimeMillis())
        new.writeSeen()
        entries[id] = Entry(new, e.shown.copy(item = e.shown.item.copy(positionMs = new.positionMs, played = new.played)))
        publish()
    }

    /** The server knows now what was watched here. */
    internal suspend fun told(id: UUID) = locked {
        val e = entries[id]?.takeIf { it.record.seen != null } ?: return@locked
        val new = e.record.copy(seen = null)
        new.writeSeen()
        entries[id] = Entry(new, e.shown)
    }

    private val notes get() = File(roots().last(), NOTES)

    private fun allNotes(): List<Note> = runCatching {
        val all = JSONArray(notes.takeIf { it.isFile }?.readText() ?: "[]")
        (0 until all.length()).map { i -> all.getJSONObject(i).let { Note(UUID.fromString(it.getString("id")), UUID.fromString(it.getString("user")), it.getLong("position"), it.getBoolean("played"), it.getLong("seen")) } }
    }.getOrDefault(emptyList())

    private fun write(all: List<Note>) {
        if (all.isEmpty()) return notes.delete().let { }
        notes.parentFile?.mkdirs()
        notes.put(JSONArray(all.map { JSONObject().put("id", it.id.toString()).put("user", it.user.toString()).put("position", it.positionMs).put("played", it.played).put("seen", it.seen) }).toString())
    }

    /** Keeps what the server does not know of titles whose folders are about to go. */
    private fun remember(records: List<Record>) {
        val new = records.mapNotNull { r -> r.seen?.let { Note(r.id, r.user, r.positionMs, r.played, it) } }
        if (new.isNotEmpty()) write(allNotes().filter { old -> new.none { it.id == old.id && it.user == old.user } } + new)
    }

    internal suspend fun untold(): List<Note> = locked { allNotes().filter { it.user == owner } }

    internal suspend fun forget(note: Note) = locked { write(allNotes() - note) }

    // ---- What the kept titles know when the server is away ----

    /** A kept title, or the series of a kept episode. */
    internal suspend fun item(id: UUID): Item? = locked { entries[id]?.shown?.item ?: seriesOf(id) }

    private fun seriesOf(id: UUID): Item? {
        val kept = entries.values.filter { it.shown.item.seriesId == id }
        val one = kept.firstOrNull() ?: return null
        val dto = kept.firstNotNullOfOrNull { e -> e.record.series.takeIf { it.isFile }?.let { runCatching { dto(it) }.getOrNull() } }
        val known = dto?.let(show) ?: Item(id, one.shown.item.seriesName.orEmpty(), ItemKind.SERIES)
        val all = kept.map { it.shown.item }
        return known.copy(
            posterUrl = all.firstNotNullOfOrNull { it.posterUrl }, thumbUrl = all.firstNotNullOfOrNull { it.backdropUrl },
            backdropUrl = all.firstNotNullOfOrNull { it.backdropUrl }, logoUrl = all.firstNotNullOfOrNull { it.logoUrl },
            played = all.all { it.played }, unplayedCount = all.count { !it.played },
            // The server is needed for these.
            localTrailers = 0, extras = 0,
        )
    }

    /** What is here to watch, the newest first. */
    private fun here(): List<Item> = entries.values.filter { it.record.step == Step.READY }.map { it.shown.item }.asReversed()

    private fun episodesOf(series: UUID): List<Item> = here().filter { it.seriesId == series }.sortedWith(compareBy({ it.parentIndex ?: Int.MAX_VALUE }, { it.index ?: Int.MAX_VALUE }))

    internal suspend fun episodes(series: UUID, season: UUID? = null): List<Item> = locked { episodesOf(series).filter { season == null || it.seasonId == season } }

    /** Films as they are, and each series in place of its episodes. */
    internal suspend fun titles(): List<Item> = locked { here().mapNotNull { if (it.kind == ItemKind.EPISODE) it.seriesId?.let(::seriesOf) else it }.distinctBy { it.id } }

    /** What was begun and not finished, then the next episode of each series that was begun. */
    internal suspend fun begun(): List<Item> = locked {
        val open = here().filter { it.positionMs > 0 && !it.played }
        val next = here().mapNotNull { it.seriesId }.distinct().filter { id -> open.none { it.seriesId == id } }.mapNotNull { id ->
            val all = episodesOf(id)
            all.drop(all.indexOfLast { it.played } + 1).firstOrNull().takeIf { all.any { it.played } }
        }
        open + next
    }

    internal suspend fun seasons(series: UUID): List<Item> {
        val all = episodes(series)
        val names = locked { entries.values.associate { it.record.dto.seasonId to it.record.dto.seasonName } }
        return all.groupBy { it.seasonId }.mapNotNull { (id, episodes) ->
            Item(
                id ?: return@mapNotNull null, names[id].orEmpty(), ItemKind.SEASON, seriesId = series, index = episodes.first().parentIndex,
                posterUrl = episodes.first().posterUrl, played = episodes.all { it.played }, childCount = episodes.size,
            )
        }
    }

    /** The episode [step] places from [episode], if it is kept and nothing is missing between them. */
    internal suspend fun beside(episode: Item, step: Int): Item? {
        val all = episodes(episode.seriesId ?: return null)
        val at = all.indexOfFirst { it.id == episode.id }.takeIf { it >= 0 } ?: return null
        val other = all.getOrNull(at + step) ?: return null
        val (first, second) = if (step > 0) episode to other else other to episode
        val adjoining = if (first.parentIndex == second.parentIndex) second.index == first.index?.plus(1)
        else second.index == 1 && second.parentIndex == first.parentIndex?.plus(1)
        return other.takeIf { adjoining }
    }

    // ---- The folders ----

    private fun put(r: Record) {
        entries[r.id] = Entry(r, r.shown())
    }

    private fun publish() {
        _list.value = entries.values.map { it.shown }
    }

    private fun Record.shown(): Download {
        val item = show(dto)
        fun here(kind: Picture) = picture(kind).takeIf { it.isFile }?.let(::address)
        val backdrop = here(Picture.BACKDROP) ?: item.backdropUrl
        return Download(
            item.copy(
                posterUrl = here(Picture.POSTER) ?: item.posterUrl,
                thumbUrl = here(Picture.THUMB) ?: if (item.thumbUrl == item.backdropUrl) backdrop else item.thumbUrl,
                backdropUrl = backdrop,
                logoUrl = here(Picture.LOGO) ?: item.logoUrl,
                positionMs = positionMs,
                played = played,
            ),
            source, bytes, if (step == Step.READY) video.length() else part.length(), step, trouble, added,
        )
    }

    private fun read(dir: File): Record? {
        val title = File(dir, TITLE)
        if (!title.isFile) {
            // Left over from a title that was removed, or that the app was stopped in the middle of adding.
            dir.deleteRecursively()
            return null
        }
        return runCatching {
            val o = JSONObject(title.readText())
            val seen = File(dir, SEEN).takeIf { it.isFile }?.let { JSONObject(it.readText()) } ?: JSONObject()
            val parts = o.optJSONArray("segments") ?: JSONArray()
            Record(
                dir, dto(File(dir, ITEM)), UUID.fromString(o.getString("user")), o.getString("source"), o.getLong("bytes"), o.getLong("added"),
                Step.valueOf(o.getString("step")), o.optString("trouble").takeIf { it.isNotEmpty() }?.let(Trouble::valueOf), o.optString("stamp").takeIf { it.isNotEmpty() },
                (0 until parts.length()).map { i -> parts.getJSONArray(i).let { Segment(SegmentType.valueOf(it.getString(0)), it.getLong(1), it.getLong(2)) } },
                o.optInt("tries"), seen.optLong("position"), seen.optBoolean("played"), seen.optLong("seen").takeIf { it > 0 },
            )
        }.getOrNull()
    }

    private fun Record.write() {
        writeSeen()
        val parts = JSONArray()
        segments.forEach { parts.put(JSONArray().put(it.type.name).put(it.startMs).put(it.endMs)) }
        val o = JSONObject().put("user", user.toString()).put("source", source).put("bytes", bytes).put("added", added).put("step", step.name)
            .put("trouble", trouble?.name).put("stamp", stamp).put("segments", parts).put("tries", tries)
        File(dir, TITLE).put(o.toString())
    }

    private fun Record.writeSeen() = File(dir, SEEN).put(JSONObject().put("position", positionMs).put("played", played).put("seen", seen).toString())

    internal companion object {
        /** How often something around the video that did not come is asked for before it is given up. */
        const val TRIES = 3
        private const val ITEM = "item.json"
        private const val TITLE = "title.json"
        private const val SEEN = "seen.json"
        private const val NOTES = "notes.json"

        fun address(file: File) = "file://${file.path}"

        fun dto(file: File): BaseItemDto = ApiSerializer.json.decodeFromString(BaseItemDto.serializer(), file.readText())

        /** Written beside the old one and then put in its place: a power cut leaves one of the two whole. */
        fun File.put(text: String) {
            val fresh = File(path + ".new")
            fresh.writeText(text)
            if (!fresh.renameTo(this)) throw java.io.IOException("Cannot write $name")
        }

        /** What Jellyfin makes of a position: the first minutes do not count as started, the last ones count as seen. */
        fun place(positionMs: Long, runtimeMs: Long?): Pair<Long, Boolean> {
            val part = if (runtimeMs != null && runtimeMs > 0) positionMs.toDouble() / runtimeMs else return positionMs to false
            return if (part > 0.9) 0L to true else (if (part < 0.05) 0L else positionMs) to false
        }
    }
}
