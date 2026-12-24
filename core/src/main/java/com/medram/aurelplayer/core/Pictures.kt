package com.medram.aurelplayer.core

import android.util.Base64
import java.util.UUID
import org.jellyfin.sdk.api.client.extensions.imageApi
import org.jellyfin.sdk.api.client.extensions.remoteImageApi
import org.jellyfin.sdk.model.FileInfo
import org.jellyfin.sdk.model.api.ImageType

/** The pictures a title can have. Of a [BACKDROP] it can have several. */
enum class PictureKind(internal val api: ImageType, val ratio: Float) {
    POSTER(ImageType.PRIMARY, 2f / 3f), BACKDROP(ImageType.BACKDROP, 16f / 9f), LOGO(ImageType.LOGO, 16f / 9f), THUMB(ImageType.THUMB, 16f / 9f),
    BANNER(ImageType.BANNER, 5.4f), ART(ImageType.ART, 16f / 9f), DISC(ImageType.DISC, 1f),
}

/** One the title has; [index] counts its backdrops. */
data class OwnPicture(val kind: PictureKind, val index: Int, val url: String, val width: Int?, val height: Int?)

/** One the server's sources offer. [preview] is a small version of [url]. */
data class OtherPicture(val url: String, val preview: String, val source: String?, val width: Int?, val height: Int?, val language: String?)

suspend fun JellyfinClient.pictures(id: UUID): List<OwnPicture> = io {
    api.imageApi.getItemImageInfos(id).content.mapNotNull { p ->
        val kind = PictureKind.entries.firstOrNull { it.api == p.imageType } ?: return@mapNotNull null
        val index = p.imageIndex ?: 0
        val url = api.createUrl(
            if (index > 0) "/Items/$id/Images/${p.imageType.serialName}/$index" else "/Items/$id/Images/${p.imageType.serialName}",
            queryParameters = mapOf("maxWidth" to 640, "tag" to p.imageTag, "quality" to 90),
        )
        OwnPicture(kind, index, url, p.width, p.height)
    }.sortedWith(compareBy({ it.kind }, { it.index }))
}

/** Pictures of one [kind] from the server's sources, those in the title's own language or of [everyLanguage]. */
suspend fun JellyfinClient.offers(id: UUID, kind: PictureKind, everyLanguage: Boolean, limit: Int = 60): List<OtherPicture> = patiently { api ->
    api.remoteImageApi.getRemoteImages(itemId = id, type = kind.api, startIndex = 0, limit = limit, includeAllLanguages = everyLanguage).content.images.orEmpty().mapNotNull {
        val url = it.url ?: return@mapNotNull null
        OtherPicture(url, it.thumbnailUrl ?: preview(url)!!, it.providerName, it.width, it.height, it.language)
    }.distinctBy { it.url }
}

/** TMDB names its largest version. For a look at it a small one is enough. */
internal fun preview(url: String?): String? = url?.replace("image.tmdb.org/t/p/original/", "image.tmdb.org/t/p/w342/")

suspend fun JellyfinClient.take(id: UUID, kind: PictureKind, offer: OtherPicture) = patiently { api ->
    api.remoteImageApi.downloadRemoteImage(itemId = id, type = kind.api, imageUrl = offer.url)
    Unit
}

/** Gives the title a picture from this device. */
suspend fun JellyfinClient.put(id: UUID, kind: PictureKind, bytes: ByteArray, type: String) = patiently { api ->
    api.imageApi.setItemImage(itemId = id, imageType = kind.api, data = encoded(bytes, type))
    Unit
}

suspend fun JellyfinClient.remove(id: UUID, picture: OwnPicture) = io(retry = false) {
    if (picture.kind == PictureKind.BACKDROP) api.imageApi.deleteItemImageByIndex(id, picture.kind.api, picture.index)
    else api.imageApi.deleteItemImage(id, picture.kind.api)
    Unit
}

/** Gives the signed-in person a picture from this device, or takes it away. */
suspend fun JellyfinClient.putFace(bytes: ByteArray?, type: String = "") = io(retry = false) {
    if (bytes == null) api.imageApi.deleteUserImage(userId) else api.imageApi.postUserImage(userId, encoded(bytes, type))
    Unit
}

/** Jellyfin takes pictures as Base64, under the type they have without it. */
private fun encoded(bytes: ByteArray, type: String) = FileInfo(Base64.encode(bytes, Base64.NO_WRAP), type)
