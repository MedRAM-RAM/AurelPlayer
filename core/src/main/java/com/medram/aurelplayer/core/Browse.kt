package com.medram.aurelplayer.core

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import org.jellyfin.sdk.api.client.extensions.filterApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.movieApi
import org.jellyfin.sdk.api.client.extensions.personApi
import org.jellyfin.sdk.api.client.extensions.showApi
import org.jellyfin.sdk.api.client.extensions.suggestionApi
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.api.client.extensions.userDataApi
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemFilter as ApiFilter
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.NameValuePair
import org.jellyfin.sdk.model.api.RecommendationType
import org.jellyfin.sdk.model.api.SeriesStatus
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.SyncPlayUserAccessType
import org.jellyfin.sdk.model.api.UpdateUserItemDataDto
import org.jellyfin.sdk.model.api.request.GetItemCollectionsRequest
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import org.jellyfin.sdk.model.api.request.GetMovieRecommendationsRequest
import org.jellyfin.sdk.model.api.request.GetPersonsRequest
import org.jellyfin.sdk.model.api.request.GetQueryFiltersRequest
import org.jellyfin.sdk.model.api.request.GetSuggestionsRequest
import org.jellyfin.sdk.model.api.request.GetUpcomingEpisodesRequest

/** The server's titles as pages ask for them. */
private val titles = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES)

/** One page of what [q] describes. */
suspend fun JellyfinClient.page(q: Query, start: Int = 0, limit: Int = 60, search: String? = null, kinds: List<BaseItemKind>? = null): Page = io {
    val narrow = q.narrow
    // Anything but a plain listing looks through every folder below the library, where only whole titles are of use.
    val deep = q.deep || narrow.count > 0 || q.genre != null || q.studio != null || q.person != null
    val status = buildList {
        if (Trait.CONTINUING in narrow.traits) add(SeriesStatus.CONTINUING)
        if (Trait.ENDED in narrow.traits) add(SeriesStatus.ENDED)
    }
    val r = api.libraryApi.getItems(
        GetItemsRequest(
            userId = userId,
            parentId = q.parent,
            recursive = deep || q.parent == null || search != null || q.filter == ItemFilter.FAVORITES || kinds != null,
            searchTerm = search,
            sortBy = listOf(ItemSortBy.fromName(q.sort.api), ItemSortBy.SORT_NAME),
            sortOrder = listOf(if (q.ascending) SortOrder.ASCENDING else SortOrder.DESCENDING),
            filters = when (q.filter) {
                ItemFilter.ALL -> null
                ItemFilter.PLAYED -> listOf(ApiFilter.IS_PLAYED)
                ItemFilter.UNPLAYED -> listOf(ApiFilter.IS_UNPLAYED)
                ItemFilter.FAVORITES -> listOf(ApiFilter.IS_FAVORITE)
            },
            includeItemTypes = kinds ?: when {
                search != null || q.filter == ItemFilter.FAVORITES -> titles + BaseItemKind.EPISODE
                deep -> titles
                else -> null
            },
            nameStartsWith = narrow.letter?.takeIf { it != Narrow.OTHER },
            nameLessThan = "A".takeIf { narrow.letter == Narrow.OTHER },
            genres = q.genre?.let(::listOf) ?: narrow.genres.ifEmpty { null },
            years = narrow.years.ifEmpty { null },
            officialRatings = narrow.ratings.ifEmpty { null },
            audioLanguages = narrow.audio.ifEmpty { null },
            subtitleLanguages = narrow.subtitles.ifEmpty { null },
            is4k = true.takeIf { Trait.UHD in narrow.traits },
            hasSubtitles = true.takeIf { Trait.SUBTITLED in narrow.traits },
            seriesStatus = status.ifEmpty { null },
            studios = q.studio?.let(::listOf),
            personIds = q.person?.let(::listOf),
            fields = fields,
            enableUserData = true,
            startIndex = start,
            limit = limit,
            enableTotalRecordCount = true,
        ),
    ).content
    Page(r.items.map(::map), r.totalRecordCount)
}

/** What [parent] can be narrowed by. Languages come from another call; without its answer the rest is still of use. */
suspend fun JellyfinClient.choices(parent: UUID?): Choices = io {
    val known = api.filterApi.getQueryFiltersLegacy(userId = userId, parentId = parent, includeItemTypes = titles).content
    val languages = runCatching {
        api.filterApi.getQueryFilters(GetQueryFiltersRequest(userId = userId, parentId = parent, includeItemTypes = titles, recursive = true)).content
    }.getOrNull()
    fun pairs(from: List<NameValuePair>?) = from.orEmpty().mapNotNull { p -> p.value?.takeIf { it.isNotBlank() }?.let { it to (p.name ?: it) } }
    Choices(
        genres = known.genres.orEmpty().sorted(),
        decades = known.years.orEmpty().map { it - it.mod(10) }.distinct().sortedDescending(),
        ratings = known.officialRatings.orEmpty().sorted(),
        audio = pairs(languages?.audioLanguages),
        subtitles = pairs(languages?.subtitleLanguages),
    )
}

/** What lies in a collection, in the collection's own order. */
suspend fun JellyfinClient.inside(parent: UUID): List<Item> = io {
    api.libraryApi.getItems(GetItemsRequest(userId = userId, parentId = parent, fields = fields, enableUserData = true)).content.items.map(::map)
}

/** The titles to play for something that is not one itself. */
suspend fun JellyfinClient.titlesOf(item: Item): List<Item> = when (item.kind) {
    ItemKind.SERIES -> episodes(item.id, null)
    ItemKind.PLAYLIST -> playlist(item.id)
    ItemKind.ALBUM, ItemKind.ARTIST -> songsOf(item)
    else -> inside(item.id)
}.filter { it.isPlayable }

/** What to play for [item], which may stand for many titles, from the one that comes next: the first not seen yet. */
suspend fun JellyfinClient.unfold(item: Item): List<Item> {
    if (item.isPlayable) return listOf(item)
    val titles = titlesOf(item)
    // Nobody goes on with an album where it was left weeks ago.
    if (titles.firstOrNull()?.kind == ItemKind.SONG) return titles
    return titles.drop(titles.indexOfFirst { !it.played }.coerceAtLeast(0))
}

/** The collections a title belongs to. */
suspend fun JellyfinClient.collectionsOf(id: UUID): List<Item> = io {
    api.libraryApi.getItemCollections(GetItemCollectionsRequest(itemId = id, userId = userId, fields = fields)).content.items.map(::map)
}

suspend fun JellyfinClient.extras(id: UUID): List<Item> = io { api.libraryApi.getSpecialFeatures(itemId = id, userId = userId).content.map(::map) }

suspend fun JellyfinClient.trailers(id: UUID): List<Item> = io { api.libraryApi.getLocalTrailers(itemId = id, userId = userId).content.map(::map) }

suspend fun JellyfinClient.people(search: String, limit: Int = 12): List<Item> = io {
    api.personApi.getPersons(GetPersonsRequest(userId = userId, searchTerm = search, limit = limit, enableImages = true)).content.items.map(::map)
}

/** Titles the server suggests to this user. */
suspend fun JellyfinClient.suggestions(limit: Int = 16): List<Item> = io {
    api.suggestionApi.getSuggestions(GetSuggestionsRequest(userId = userId, type = titles, limit = limit)).content.items.map(::map)
}

/** Films recommended for what this user watched or liked, each row with its reason. */
suspend fun JellyfinClient.because(rows: Int = 2, limit: Int = 14): List<Because> = io {
    api.movieApi.getMovieRecommendations(GetMovieRecommendationsRequest(userId = userId, fields = fields, categoryLimit = rows, itemLimit = limit)).content.mapNotNull {
        val reason = when (it.recommendationType) {
            RecommendationType.SIMILAR_TO_RECENTLY_PLAYED -> Reason.WATCHED
            RecommendationType.SIMILAR_TO_LIKED_ITEM -> Reason.LIKED
            RecommendationType.HAS_DIRECTOR_FROM_RECENTLY_PLAYED, RecommendationType.HAS_LIKED_DIRECTOR -> Reason.DIRECTOR
            RecommendationType.HAS_ACTOR_FROM_RECENTLY_PLAYED, RecommendationType.HAS_LIKED_ACTOR -> Reason.ACTOR
        }
        val name = it.baselineItemName?.takeIf(String::isNotBlank) ?: return@mapNotNull null
        Because(reason, name, it.items.orEmpty().map(::map))
    }.filter { it.items.isNotEmpty() }
}

/** Episodes that come out soon. */
suspend fun JellyfinClient.upcoming(limit: Int = 24): List<Item> = io {
    // Only the next one of each series: the others stand on its page.
    api.showApi.getUpcomingEpisodes(GetUpcomingEpisodesRequest(userId = userId, limit = limit * 3, fields = fields, enableUserData = true)).content.items.map(::map)
        .distinctBy { it.seriesId ?: it.id }.take(limit)
}

/** Takes a started title off "continue watching": it counts as not started again. */
suspend fun JellyfinClient.forget(id: UUID) = io {
    api.userDataApi.updateItemUserData(itemId = id, userId = userId, data = UpdateUserItemDataDto(playbackPositionTicks = 0))
    Unit
}

/** What the signed-in user may do. An Aurel link never deletes: its gateway refuses to. */
suspend fun JellyfinClient.rights(): Rights = io {
    val policy = api.userApi.getCurrentUser().content.policy ?: return@io Rights()
    Rights(
        admin = policy.isAdministrator,
        collections = policy.isAdministrator || policy.enableCollectionManagement,
        delete = session?.isAurelLink == false,
        download = policy.enableContentDownloading,
        joinGroups = policy.syncPlayAccess != SyncPlayUserAccessType.NONE,
        openGroups = policy.syncPlayAccess == SyncPlayUserAccessType.CREATE_AND_JOIN_GROUPS,
    )
}

/** What the server shows before a film, as a cinema does; it has some only when its owner set them up. */
suspend fun JellyfinClient.intros(item: UUID): List<UUID> = io { api.libraryApi.getIntros(item, userId).content.items.map { it.id } }

/** The day of a date the server gives without a time zone of its own: it means midnight UTC. */
internal fun LocalDateTime.epochDay(zone: ZoneId = ZoneId.systemDefault()): Long =
    atZone(zone).withZoneSameInstant(ZoneOffset.UTC).toLocalDate().toEpochDay()

/** The titles with these ids, in this order; one that is gone is left out. */
suspend fun JellyfinClient.items(ids: List<UUID>): List<Item> = io {
    // Long lists are asked for in parts: every id stands in the address.
    val found = ids.distinct().chunked(50).flatMap { part ->
        api.libraryApi.getItems(GetItemsRequest(userId = userId, ids = part, fields = fields, enableUserData = true)).content.items.map(::map)
    }.associateBy { it.id }
    ids.mapNotNull(found::get)
}

/** Titles of [q] to play one after the other, in no order. */
suspend fun JellyfinClient.shuffled(q: Query, limit: Int = 100): List<Item> {
    val any = q.copy(sort = SortBy.RANDOM)
    val playable = page(any, limit = limit, kinds = listOf(BaseItemKind.MOVIE, BaseItemKind.EPISODE, BaseItemKind.VIDEO)).items
    // Genres and ratings stand on a series, not on its episodes: then one series is drawn and its episodes are mixed.
    return playable.ifEmpty { page(any, limit = 1).items.firstOrNull()?.let { episodes(it.id, null).shuffled() }.orEmpty() }.filter { it.isPlayable }
}
