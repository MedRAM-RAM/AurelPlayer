package com.medram.aurelplayer.core

import android.util.Base64
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.libraryStructureApi
import org.jellyfin.sdk.api.client.extensions.localizationApi
import org.jellyfin.sdk.api.client.extensions.scheduledTaskApi
import org.jellyfin.sdk.api.client.extensions.sessionApi
import org.jellyfin.sdk.api.client.extensions.subtitleApi
import org.jellyfin.sdk.api.client.extensions.systemApi
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.model.api.CollectionTypeOptions
import org.jellyfin.sdk.model.api.LogLevel
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.api.TaskCompletionStatus
import org.jellyfin.sdk.model.api.TaskState
import org.jellyfin.sdk.model.api.UpdateLibraryOptionsDto
import org.jellyfin.sdk.model.api.UpdateUserPassword
import org.jellyfin.sdk.model.api.UploadSubtitleDto
import org.jellyfin.sdk.model.api.VirtualFolderInfo

// ---- Running the server ----

/** The server itself and how much it holds. */
data class Office(val name: String, val version: String, val waitsForRestart: Boolean, val mayRestart: Boolean, val films: Int, val series: Int, val episodes: Int)

/** Someone who watches right now. */
data class Watcher(val id: String, val user: String, val device: String, val item: Item, val positionMs: Long, val paused: Boolean, val converted: Boolean)

/** Work the server does by itself at set times, or at once when it is told to. */
data class Chore(val id: String, val name: String, val detail: String?, val group: String?, val running: Boolean, val percent: Int?, val last: Long?, val failed: Boolean)

/** Something that happened on the server. */
data class Happening(val id: Long, val name: String, val detail: String?, val at: Long, val bad: Boolean)

suspend fun JellyfinClient.office(): Office = io {
    val info = api.systemApi.getSystemInfo().content
    val counts = api.libraryApi.getItemCounts().content
    Office(info.serverName.orEmpty(), info.version.orEmpty(), info.hasPendingRestart, session?.isAurelLink == false, counts.movieCount, counts.seriesCount, counts.episodeCount)
}

suspend fun JellyfinClient.watchers(): List<Watcher> = io {
    api.sessionApi.getSessions(activeWithinSeconds = 960).content.mapNotNull { s ->
        val item = s.nowPlayingItem ?: return@mapNotNull null
        Watcher(
            s.id ?: return@mapNotNull null, s.userName.orEmpty(), s.deviceName ?: s.client.orEmpty(), map(item),
            Segments.ticksToMs(s.playState?.positionTicks ?: 0), s.playState?.isPaused == true, s.playState?.playMethod == PlayMethod.TRANSCODE,
        )
    }
}

suspend fun JellyfinClient.chores(): List<Chore> = io {
    api.scheduledTaskApi.getTasks(isHidden = false).content.mapNotNull { t ->
        val last = t.lastExecutionResult
        Chore(
            t.id ?: return@mapNotNull null, t.name.orEmpty(), t.description?.ifBlank { null }, t.category, t.state != TaskState.IDLE, t.currentProgressPercentage?.toInt(),
            last?.endTimeUtc?.millis(), last?.status == TaskCompletionStatus.FAILED,
        )
    }.sortedWith(compareBy({ !it.running }, { it.group }, { it.name }))
}

suspend fun JellyfinClient.start(chore: Chore) = io { api.scheduledTaskApi.startTask(chore.id); Unit }

suspend fun JellyfinClient.stop(chore: Chore) = io { api.scheduledTaskApi.stopTask(chore.id); Unit }

suspend fun JellyfinClient.happenings(limit: Int = 12): List<Happening> = io {
    api.systemApi.getLogEntries(startIndex = 0, limit = limit).content.items.map {
        Happening(it.id, it.name, (it.shortOverview ?: it.overview)?.ifBlank { null }, it.date.millis(), it.severity == LogLevel.ERROR || it.severity == LogLevel.CRITICAL)
    }
}

/** Has the server look for new files in every library. */
suspend fun JellyfinClient.scan() = io { api.libraryApi.refreshLibrary(); Unit }

suspend fun JellyfinClient.restart() = io(retry = false) { api.systemApi.restartApplication(); Unit }

// ---- Pictures along the timeline ----

/** The task that makes them, by the name Jellyfin gives it on every server. */
private const val SEEK_PICTURES = "RefreshTrickplayImages"

private val VirtualFolderInfo.isFilmed: Boolean
    get() = collectionType == null || collectionType == CollectionTypeOptions.MOVIES || collectionType == CollectionTypeOptions.TVSHOWS || collectionType == CollectionTypeOptions.HOMEVIDEOS || collectionType == CollectionTypeOptions.MIXED

/** Whether the server makes the small pictures that are shown while seeking, in every library of films and series. */
suspend fun JellyfinClient.makesSeekPictures(): Boolean = io {
    api.libraryStructureApi.getVirtualFolders().content.filter { it.isFilmed && it.libraryOptions != null }.let { all -> all.isNotEmpty() && all.all { it.libraryOptions!!.enableTrickplayImageExtraction } }
}

/** Has the server make them or not. It starts at once with the titles it has; those that come later follow every night. */
suspend fun JellyfinClient.makeSeekPictures(on: Boolean) = io {
    api.libraryStructureApi.getVirtualFolders().content.filter { it.isFilmed }.forEach { folder ->
        val options = folder.libraryOptions ?: return@forEach
        val id = folder.itemId ?: return@forEach
        if (options.enableTrickplayImageExtraction != on) api.libraryStructureApi.updateLibraryOptions(UpdateLibraryOptionsDto(id = idOf(id), libraryOptions = options.copy(enableTrickplayImageExtraction = on)))
    }
    val task = api.scheduledTaskApi.getTasks().content.firstOrNull { it.key == SEEK_PICTURES }
    task?.id?.let { if (on) api.scheduledTaskApi.startTask(it) else if (task.state == TaskState.RUNNING) api.scheduledTaskApi.stopTask(it) }
    Unit
}

/** Jellyfin writes the ids of files and libraries without the dashes. */
fun idOf(text: String): UUID = UUID.fromString(if ('-' in text) text else text.replaceFirst(Regex("(.{8})(.{4})(.{4})(.{4})(.{12})"), "$1-$2-$3-$4-$5"))

private fun LocalDateTime.millis(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

// ---- The account ----

/** What the account keeps on the server for every app. */
data class Habitat(val showMissing: Boolean, val hideWatched: Boolean)

suspend fun JellyfinClient.habitat(): Habitat? = io { api.userApi.getCurrentUser().content.configuration?.let { Habitat(it.displayMissingEpisodes, it.hidePlayedInLatest) } }

suspend fun JellyfinClient.keep(habitat: Habitat) = io {
    val me = api.userApi.getCurrentUser().content
    me.configuration?.let { api.userApi.updateUserConfiguration(userId = me.id, data = it.copy(displayMissingEpisodes = habitat.showMissing, hidePlayedInLatest = habitat.hideWatched)) }
    Unit
}

/** Gives the account another password. The server refuses when [old] is wrong. */
suspend fun JellyfinClient.changePassword(old: String, new: String) = io(retry = false) {
    api.userApi.updateUserPassword(userId = userId, data = UpdateUserPassword(currentPw = old, newPw = new, resetPassword = false))
    Unit
}

// ---- Subtitle files ----

/** The languages the server knows, as pairs of the code it searches with and the name. */
suspend fun JellyfinClient.languages(): List<Pair<String, String>> = io {
    api.localizationApi.getCultures().content.mapNotNull { c -> c.threeLetterIsoLanguageName?.let { it to c.displayName } }.distinctBy { it.first }
}

/** Puts a subtitle file of this device beside the video. [format] is the ending of its name. */
suspend fun JellyfinClient.addSubtitle(id: UUID, bytes: ByteArray, format: String, language: String, forced: Boolean, hearingImpaired: Boolean) = io(retry = false) {
    api.subtitleApi.uploadSubtitle(id, UploadSubtitleDto(language = language, format = format, isForced = forced, isHearingImpaired = hearingImpaired, data = Base64.encodeToString(bytes, Base64.NO_WRAP)))
    Unit
}

/** Deletes the file of an external subtitle on the server. */
suspend fun JellyfinClient.deleteSubtitle(id: UUID, index: Int) = io(retry = false) {
    api.subtitleApi.deleteSubtitle(id, index)
    Unit
}
