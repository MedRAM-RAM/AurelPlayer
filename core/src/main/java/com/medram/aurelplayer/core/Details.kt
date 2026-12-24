package com.medram.aurelplayer.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import org.jellyfin.sdk.api.client.extensions.itemLookupApi
import org.jellyfin.sdk.api.client.extensions.itemUpdateApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.videoApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.BaseItemPerson
import org.jellyfin.sdk.model.api.BoxSetInfo
import org.jellyfin.sdk.model.api.BoxSetInfoRemoteSearchQuery
import org.jellyfin.sdk.model.api.MetadataRefreshMode
import org.jellyfin.sdk.model.api.MovieInfo
import org.jellyfin.sdk.model.api.MovieInfoRemoteSearchQuery
import org.jellyfin.sdk.model.api.NameGuidPair
import org.jellyfin.sdk.model.api.PersonKind
import org.jellyfin.sdk.model.api.PersonLookupInfo
import org.jellyfin.sdk.model.api.PersonLookupInfoRemoteSearchQuery
import org.jellyfin.sdk.model.api.RemoteSearchResult
import org.jellyfin.sdk.model.api.SeriesInfo
import org.jellyfin.sdk.model.api.SeriesInfoRemoteSearchQuery
import org.jellyfin.sdk.model.api.request.RefreshItemRequest

/** Someone in a title as its details name them. */
data class Credit(val name: String, val role: String?, val part: Part) {
    enum class Part(internal val api: PersonKind) {
        ACTOR(PersonKind.ACTOR), GUEST(PersonKind.GUEST_STAR), DIRECTOR(PersonKind.DIRECTOR), WRITER(PersonKind.WRITER), CREATOR(PersonKind.CREATOR),
        PRODUCER(PersonKind.PRODUCER), COMPOSER(PersonKind.COMPOSER), OTHER(PersonKind.UNKNOWN),
    }
}

/** What the server says about a title and lets an administrator change. Days are counted from 1970. */
data class Details(
    val name: String = "",
    val original: String? = null,
    val sortName: String? = null,
    val tagline: String? = null,
    val overview: String? = null,
    val year: Int? = null,
    val released: Long? = null,
    val ended: Long? = null,
    val rating: Float? = null,
    val critics: Float? = null,
    val officialRating: String? = null,
    val customRating: String? = null,
    val season: Int? = null,
    val number: Int? = null,
    /** "Continuing", "Ended" or "Unreleased", for a series. */
    val status: String? = null,
    val genres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val studios: List<String> = emptyList(),
    val people: List<Credit> = emptyList(),
    /** Its ids on other sites, by the name the server has for each. */
    val ids: Map<String, String> = emptyMap(),
    /** Where the server looks for details and pictures; null leaves it to the library. */
    val language: String? = null,
    val country: String? = null,
    /** The server leaves everything as it is when it looks for details again. */
    val locked: Boolean = false,
)

/** [details] with what can be chosen for them. Names and languages are pairs of what is stored and what is shown. */
class Editable internal constructor(
    val kind: ItemKind, val details: Details, val ratings: List<String>, val sites: List<Pair<String, String>>, val languages: List<Pair<String, String>>, val countries: List<Pair<String, String>>,
    internal val whole: BaseItemDto,
)

suspend fun JellyfinClient.editable(id: UUID): Editable = io {
    val item = api.libraryApi.getItem(itemId = id, userId = userId).content
    val known = api.itemUpdateApi.getMetadataEditorInfo(id).content
    Editable(
        kind = map(item).kind,
        details = Details(
            name = item.name.orEmpty(), original = item.originalTitle, sortName = item.forcedSortName, tagline = item.taglines?.firstOrNull(), overview = item.overview,
            year = item.productionYear, released = item.premiereDate?.epochDay(), ended = item.endDate?.epochDay(), rating = item.communityRating, critics = item.criticRating,
            officialRating = item.officialRating, customRating = item.customRating, season = item.parentIndexNumber, number = item.indexNumber, status = item.status,
            genres = item.genres.orEmpty(), tags = item.tags.orEmpty(), studios = item.studios.orEmpty().mapNotNull { it.name },
            people = item.people.orEmpty().map(::credit), ids = item.providerIds.orEmpty().mapNotNull { (site, value) -> value?.takeIf(String::isNotBlank)?.let { site to it } }.toMap(),
            language = item.preferredMetadataLanguage?.ifBlank { null }, country = item.preferredMetadataCountryCode?.ifBlank { null }, locked = item.lockData == true,
        ),
        ratings = known.parentalRatingOptions.mapNotNull { it.name },
        sites = known.externalIdInfos.map { it.key to it.name }.distinctBy { it.first },
        languages = known.cultures.map { it.twoLetterIsoLanguageName to it.displayName },
        countries = known.countries.mapNotNull { c -> c.twoLetterIsoRegionName?.let { it to (c.displayName ?: it) } },
        whole = item,
    )
}

private fun credit(p: BaseItemPerson) = Credit(p.name.orEmpty(), p.role?.ifBlank { null }, Credit.Part.entries.firstOrNull { it.api == p.type } ?: Credit.Part.OTHER)

/** Puts [now] in the place of what [before] was read with. The server takes a title as a whole, so everything else goes back as it came. */
suspend fun JellyfinClient.save(before: Editable, now: Details) = io(retry = false) {
    val item = before.whole
    val was = before.details
    fun String?.text() = this?.trim()?.ifEmpty { null }
    val known = item.people.orEmpty()
    api.itemUpdateApi.updateItem(
        item.id,
        item.copy(
            name = now.name.trim(), originalTitle = now.original.text(), forcedSortName = now.sortName.text(), overview = now.overview.text(),
            taglines = if (now.tagline == was.tagline) item.taglines else listOfNotNull(now.tagline.text()),
            productionYear = now.year, premiereDate = if (now.released == was.released) item.premiereDate else now.released?.midnight(), endDate = if (now.ended == was.ended) item.endDate else now.ended?.midnight(),
            communityRating = now.rating, criticRating = now.critics, officialRating = now.officialRating.text(), customRating = now.customRating.text(),
            parentIndexNumber = now.season, indexNumber = now.number, status = now.status, genres = now.genres, tags = now.tags,
            studios = now.studios.map { name -> item.studios?.firstOrNull { it.name == name } ?: NameGuidPair(name = name, id = UUID(0, 0)) },
            people = now.people.map { one -> known.firstOrNull { credit(it) == one } ?: BaseItemPerson(name = one.name, id = UUID(0, 0), role = one.role, type = one.part.api) },
            providerIds = now.ids, preferredMetadataLanguage = now.language.orEmpty(), preferredMetadataCountryCode = now.country.orEmpty(), lockData = now.locked,
        ),
    )
    Unit
}

/** Midnight UTC of a day, on this device's clock. The way back from [epochDay]. */
private fun Long.midnight(): LocalDateTime = LocalDate.ofEpochDay(this).atStartOfDay(ZoneOffset.UTC).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()

// ---- Which title it is ----

/** A title the server's sources know, which a file may turn out to be. */
class Match internal constructor(val name: String, val year: Int?, val overview: String?, val picture: String?, val source: String?, internal val whole: RemoteSearchResult)

/** The kinds of title the server can look for again under another name. */
val ItemKind.isKnownElsewhere: Boolean get() = this == ItemKind.MOVIE || this == ItemKind.SERIES || this == ItemKind.COLLECTION || this == ItemKind.PERSON

/** Titles of this [kind] that [name], [year] and [ids] may mean. An id is enough by itself. */
suspend fun JellyfinClient.matches(id: UUID, kind: ItemKind, name: String?, year: Int?, ids: Map<String, String>): List<Match> = patiently { api ->
    val lookup = api.itemLookupApi
    when (kind) {
        ItemKind.MOVIE -> lookup.getMovieRemoteSearchResults(MovieInfoRemoteSearchQuery(searchInfo = MovieInfo(name = name, year = year, providerIds = ids, isAutomated = false), itemId = id, includeDisabledProviders = true))
        ItemKind.SERIES -> lookup.getSeriesRemoteSearchResults(SeriesInfoRemoteSearchQuery(searchInfo = SeriesInfo(name = name, year = year, providerIds = ids, isAutomated = false), itemId = id, includeDisabledProviders = true))
        ItemKind.COLLECTION -> lookup.getBoxSetRemoteSearchResults(BoxSetInfoRemoteSearchQuery(searchInfo = BoxSetInfo(name = name, year = year, providerIds = ids, isAutomated = false), itemId = id, includeDisabledProviders = true))
        else -> lookup.getPersonRemoteSearchResults(PersonLookupInfoRemoteSearchQuery(searchInfo = PersonLookupInfo(name = name, year = year, providerIds = ids, isAutomated = false), itemId = id, includeDisabledProviders = true))
    }.content.map { Match(it.name.orEmpty(), it.productionYear, it.overview, preview(it.imageUrl), it.searchProviderName, it) }
}

/** Says that the title [id] is [match], and has the server fetch everything about it anew, with its [pictures] or without. */
suspend fun JellyfinClient.take(id: UUID, match: Match, pictures: Boolean) = patiently { api ->
    api.itemLookupApi.applySearchCriteria(itemId = id, replaceAllImages = pictures, data = match.whole)
    Unit
}

// ---- Looking for it again ----

/** What the server looks for again. */
enum class Refresh {
    /** New files of a library. */
    FILES,
    /** Details and pictures that are missing. */
    MISSING,
    /** All details, in the place of those it has. */
    DETAILS,
    /** All details and all pictures. */
    ALL,
}

suspend fun JellyfinClient.refresh(id: UUID, what: Refresh = Refresh.MISSING) = io {
    val mode = if (what == Refresh.FILES) MetadataRefreshMode.DEFAULT else MetadataRefreshMode.FULL_REFRESH
    api.libraryApi.refreshItem(
        RefreshItemRequest(itemId = id, metadataRefreshMode = mode, imageRefreshMode = mode, replaceAllMetadata = what == Refresh.DETAILS || what == Refresh.ALL, replaceAllImages = what == Refresh.ALL),
    )
    Unit
}

/** Takes the files of a title apart: each becomes a title of its own again. */
suspend fun JellyfinClient.split(id: UUID) = io {
    api.videoApi.deleteAlternateSources(id)
    Unit
}

/** The other titles that stand for the same film: the same id on another site. */
suspend fun JellyfinClient.twins(item: Item): List<Item> {
    val imdb = item.imdb ?: return emptyList()
    return items(null, search = item.name, limit = 20, kinds = listOf(BaseItemKind.MOVIE)).items.filter { it.id != item.id }.map { item(it.id) }.filter { it.imdb == imdb }
}

/** Makes one title of several, which then has all their files. */
suspend fun JellyfinClient.join(ids: List<UUID>) = io {
    api.videoApi.mergeVersions(ids)
    Unit
}
